package com.getter.search

import android.os.Build
import org.json.JSONArray
import org.json.JSONObject

/** Apps from F-Droid, whose catalogue holds only free and open source apps. */
internal object FDroidSource {
    suspend fun search(query: String): List<SearchResult> =
        parseSearch(SearchHttp.get("https://search.f-droid.org/api/search_apps?q=${encodeQuery(query)}"))

    suspend fun files(result: SearchResult): List<SearchFile> {
        val page = SearchHttp.get("https://f-droid.org/en/packages/${encodePath(result.sourceKey)}/", accept = "text/html")
        return parseVersions(page, result, Build.SUPPORTED_ABIS.toList())
    }

    internal fun parseSearch(json: String): List<SearchResult> =
        JSONObject(json).optJSONArray("apps").objects().mapNotNull { app ->
            val page = app.text("url") ?: return@mapNotNull null
            SearchResult(
                source = SearchSourceId.F_DROID,
                sourceKey = page.trimEnd('/').substringAfterLast('/'),
                title = app.text("name") ?: return@mapNotNull null,
                subtitle = app.text("summary").orEmpty(),
                imageUrl = app.text("icon"),
                pageUrl = page,
                freeMark = FreeMark.OPEN_SOURCE
            )
        }

    private val versionName = Regex("""<b>Version ([^<]+)</b>""")
    private val nativeCode = Regex("""package-nativecode">([^<]+)<""")
    private val apkLink = Regex("""href="(https://f-droid\.org/repo/[^"]+\.apk)"""")
    private val apkSize = Regex("""</b>\s*([\d.]+)\s*([KMG]iB)""")

    /**
     * The newest version that runs on this phone. An app can have one file per processor, and the one F-Droid
     * marks as suggested is only the newest of those, so the processor is checked here.
     */
    internal fun parseVersions(page: String, result: SearchResult, abis: List<String>): List<SearchFile> {
        val versions = page.split("<li class=\"package-version\"").drop(1).mapNotNull { block ->
            val url = apkLink.find(block)?.groupValues?.get(1) ?: return@mapNotNull null
            Version(
                name = versionName.find(block)?.groupValues?.get(1)?.trim().orEmpty(),
                url = url,
                abis = nativeCode.findAll(block).map { it.groupValues[1].trim() }.toList(),
                size = apkSize.find(block)?.let { bytesOf(it.groupValues[1], it.groupValues[2]) } ?: -1L
            )
        }
        val newest = versions.firstOrNull()?.name
        val fitting = versions.filter { v -> v.abis.isEmpty() || v.abis.any { it in abis } }
        val best = fitting.filter { it.name == newest }.ifEmpty { fitting.take(1) }
            .minByOrNull { v -> v.abis.minOfOrNull { abis.indexOf(it).takeIf { i -> i >= 0 } ?: Int.MAX_VALUE } ?: 0 }
            ?: return emptyList()
        return listOf(
            SearchFile(
                url = best.url,
                fileName = "${result.title} ${best.name}.apk",
                label = "APK",
                detail = best.name,
                sizeBytes = best.size,
                imageUrl = result.imageUrl,
                pageUrl = result.pageUrl
            )
        )
    }

    private class Version(val name: String, val url: String, val abis: List<String>, val size: Long)

    private fun bytesOf(number: String, unit: String): Long {
        val factor = when (unit) {
            "KiB" -> 1024.0
            "MiB" -> 1024.0 * 1024
            else -> 1024.0 * 1024 * 1024
        }
        return ((number.toDoubleOrNull() ?: return -1L) * factor).toLong()
    }
}

/** Android apps on GitHub: projects tagged "android", and the APK files of their latest release. */
internal object GitHubSource {
    suspend fun search(query: String): List<SearchResult> {
        // A few stars keep out homework and abandoned tries, which rarely have an app to download.
        val q = encodeQuery("$query topic:android archived:false stars:>=20")
        return parseSearch(SearchHttp.get("https://api.github.com/search/repositories?q=$q&sort=stars&per_page=20", ACCEPT))
    }

    suspend fun files(result: SearchResult): List<SearchFile> {
        val (owner, repository) = result.sourceKey.split('/', limit = 2).takeIf { it.size == 2 } ?: return emptyList()
        // The list of releases, not "latest": that one is an error for a project without any.
        val url = "https://api.github.com/repos/${encodePath(owner)}/${encodePath(repository)}/releases?per_page=10"
        return parseReleases(SearchHttp.get(url, ACCEPT), result, Build.SUPPORTED_ABIS.toList())
    }

    internal fun parseSearch(json: String): List<SearchResult> =
        JSONObject(json).optJSONArray("items").objects().mapNotNull { repo ->
            val fullName = repo.text("full_name") ?: return@mapNotNull null
            SearchResult(
                source = SearchSourceId.GITHUB,
                sourceKey = fullName,
                title = repo.text("name") ?: fullName.substringAfter('/'),
                subtitle = repo.text("description") ?: fullName,
                // An organisation's picture is usually the app's logo; a person's is their photo.
                imageUrl = repo.optJSONObject("owner")?.takeIf { it.optString("type") == "Organization" }
                    ?.text("avatar_url")?.let { it + (if ('?' in it) "&" else "?") + "s=160" },
                pageUrl = repo.text("html_url") ?: "https://github.com/$fullName",
                freeMark = if (repo.optJSONObject("license") != null) FreeMark.OPEN_SOURCE else null
            )
        }

    /** The APKs of the newest release that has any: the ones for this phone first, other processors left out. */
    internal fun parseReleases(json: String, result: SearchResult, abis: List<String>): List<SearchFile> {
        val releases = JSONArray(json).objects().filterNot { it.optBoolean("draft") }
        val stableFirst = releases.sortedBy { it.optBoolean("prerelease") }
        for (release in stableFirst) {
            val files = release.optJSONArray("assets").objects().mapNotNull { asset ->
                val name = asset.text("name") ?: return@mapNotNull null
                val url = asset.text("browser_download_url") ?: return@mapNotNull null
                if (!name.endsWith(".apk", ignoreCase = true)) return@mapNotNull null
                val rank = abiRank(name, abis) ?: return@mapNotNull null
                rank to SearchFile(
                    url = url,
                    fileName = name,
                    label = "APK",
                    detail = name,
                    sizeBytes = asset.optLong("size", -1L),
                    imageUrl = result.imageUrl,
                    pageUrl = result.pageUrl
                )
            }
            if (files.isNotEmpty()) return files.sortedBy { it.first }.map { it.second }
        }
        return emptyList()
    }

    private val abiWords = listOf(
        "arm64-v8a" to Regex("arm64|aarch64|armv8", RegexOption.IGNORE_CASE),
        "armeabi-v7a" to Regex("armeabi|armv7|arm32|v7a", RegexOption.IGNORE_CASE),
        "x86_64" to Regex("x86[_-]?64|x64|amd64", RegexOption.IGNORE_CASE),
        "x86" to Regex("x86(?![_-]?64)|i686", RegexOption.IGNORE_CASE)
    )

    /** How well a file fits this phone, best is 0; null when it's made for another processor. */
    internal fun abiRank(fileName: String, abis: List<String>): Int? {
        val made = abiWords.filter { it.second.containsMatchIn(fileName) }.map { it.first }
        if (made.isEmpty() || "universal" in fileName.lowercase()) return abis.size
        return made.mapNotNull { abi -> abis.indexOf(abi).takeIf { it >= 0 } }.minOrNull()
    }

    private const val ACCEPT = "application/vnd.github+json"
}
