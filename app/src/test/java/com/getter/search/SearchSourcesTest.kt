package com.getter.search

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchSourcesTest {
    private val phone = listOf("arm64-v8a", "armeabi-v7a", "armeabi")
    private val vlc = result(SearchSourceId.F_DROID, "org.videolan.vlc", "VLC")

    @Test
    fun fdroidAppsAreRead() {
        val apps = FDroidSource.parseSearch(
            """{"apps": [
              {"name": "Chess Clock", "summary": "A timer", "icon": "https://example.org/i.png", "url": "https://f-droid.org/en/packages/com.chess.clock"},
              {"name": "No address", "summary": ""}
            ]}"""
        )
        assertEquals(listOf("com.chess.clock"), apps.map { it.sourceKey })
        assertEquals("A timer", apps.single().subtitle)
        assertTrue(FDroidSource.parseSearch("""{"apps": []}""").isEmpty())
    }

    @Test
    fun fdroidFileFitsTheProcessorNotTheSuggestedOne() {
        val page = "<ul>" + version("3.7.2", 8, "x86_64") + version("3.7.2", 6, "arm64-v8a") +
            version("3.7.2", 5, "armeabi-v7a") + version("3.7.1", 2, "arm64-v8a") + "</ul>"
        val file = FDroidSource.parseVersions(page, vlc, phone).single()
        assertEquals("https://f-droid.org/repo/org.videolan.vlc_6.apk", file.url)
        assertEquals("VLC 3.7.2.apk", file.fileName)
        assertEquals((41.5 * 1024 * 1024).toLong(), file.sizeBytes)
        assertEquals("https://f-droid.org/repo/org.videolan.vlc_8.apk", FDroidSource.parseVersions(page, vlc, listOf("x86_64")).single().url)
        assertEquals("https://f-droid.org/repo/org.videolan.vlc_5.apk", FDroidSource.parseVersions(page, vlc, listOf("armeabi-v7a")).single().url)
    }

    @Test
    fun fdroidFileWithoutNativeCodeFitsEverything() {
        val page = version("1.2.2", 28, null) + version("1.2.0", 26, null)
        assertEquals("https://f-droid.org/repo/org.videolan.vlc_28.apk", FDroidSource.parseVersions(page, vlc, phone).single().url)
        assertTrue(FDroidSource.parseVersions(version("1.0", 1, "x86"), vlc, phone).isEmpty())
        assertTrue(FDroidSource.parseVersions("<html></html>", vlc, phone).isEmpty())
    }

    @Test
    fun githubTakesTheNewestReleaseWithAppFiles() {
        val json = """[
          {"prerelease": true, "assets": [{"name": "app-beta.apk", "browser_download_url": "https://x/beta", "size": 1}]},
          {"prerelease": false, "assets": [{"name": "source.zip", "browser_download_url": "https://x/zip", "size": 1}]},
          {"prerelease": false, "assets": [
            {"name": "app-x86_64.apk", "browser_download_url": "https://x/x86", "size": 4},
            {"name": "app-universal.apk", "browser_download_url": "https://x/uni", "size": 9},
            {"name": "app-armeabi-v7a.apk", "browser_download_url": "https://x/v7", "size": 5},
            {"name": "app-arm64-v8a.apk", "browser_download_url": "https://x/v8", "size": 6}
          ]}
        ]"""
        val files = GitHubSource.parseReleases(json, result(SearchSourceId.GITHUB, "a/b", "b"), phone)
        assertEquals(listOf("https://x/v8", "https://x/v7", "https://x/uni"), files.map { it.url })
        assertTrue(GitHubSource.parseReleases("[]", vlc, phone).isEmpty())
    }

    @Test
    fun processorIsReadFromTheFileName() {
        assertEquals(0, GitHubSource.abiRank("app-arm64-v8a-release.apk", phone))
        assertEquals(1, GitHubSource.abiRank("App_armv7.apk", phone))
        assertEquals(phone.size, GitHubSource.abiRank("app-release.apk", phone))
        assertNull(GitHubSource.abiRank("app-x86_64.apk", phone))
        assertNull(GitHubSource.abiRank("app-x86.apk", phone))
        assertEquals(0, GitHubSource.abiRank("app-x86_64.apk", listOf("x86_64", "x86")))
    }

    @Test
    fun openLibraryBooksKeepTheirFreeCopyFirst() {
        val book = OpenLibrarySource.parseSearch(
            """{"docs": [
              {"key": "/works/OL1W", "title": "Chess fundamentals", "author_name": ["J. R. Capablanca"], "first_publish_year": 1921,
               "cover_i": 7313798, "ia": ["chessfundamental0000capa", "chessfundamental00capa"]},
              {"key": "/works/OL2W", "title": "No copy"}
            ]}"""
        ).single()
        assertEquals(listOf("chessfundamental00capa", "chessfundamental0000capa"), book.archiveIds)
        assertEquals("https://covers.openlibrary.org/b/id/7313798-M.jpg", book.imageUrl)
        assertEquals("https://openlibrary.org/works/OL1W", book.pageUrl)
        assertEquals(1921, book.year)
    }

    @Test
    fun archiveItemsMayHaveSingleValuesOrLists() {
        val items = ArchiveOrg.parseSearch(
            """{"response": {"docs": [
              {"identifier": "a", "title": ["Chess", "Second title"], "creator": ["One", "Two"], "year": 1925, "runtime": "9:56"},
              {"identifier": "b", "title": "Chess", "creator": "One", "licenseurl": "http://creativecommons.org/licenses/by/3.0/"},
              {"identifier": "c", "title": "Chess", "licenseurl": "http://rightsstatements.org/vocab/InC/1.0/", "year": "2020"},
              {"identifier": "d", "title": "Chess", "possible-copyright-status": "NOT_IN_COPYRIGHT"}
            ]}}""",
            SearchSourceId.ARCHIVE_VIDEOS
        )
        assertEquals("Chess", items[0].title)
        assertEquals("One", items[0].subtitle)
        assertEquals(596, items[0].durationSeconds)
        // Old, but nobody says it's free: it may come first, without a claim about copyright.
        assertNull(items[0].freeMark)
        assertEquals(listOf(true, true, false, true), items.map { it.isFree })
        assertEquals(listOf(null, FreeMark.FREE_TO_SHARE, null, FreeMark.NOT_IN_COPYRIGHT), items.map { it.freeMark })
    }

    @Test
    fun archiveSearchKeepsOnlyWords() {
        assertEquals("title:(big AND buck AND bunny)", ArchiveOrg.titleQuery("Big Buck Bunny"))
        assertEquals("title:(a AND b)", ArchiveOrg.titleQuery("a\") OR (b:*".replace("OR", "")))
        assertEquals("title:(or)", ArchiveOrg.titleQuery("OR"))
        assertEquals("title:(\"\")", ArchiveOrg.titleQuery("!!!"))
    }

    @Test
    fun runtimes() {
        assertEquals(3723, ArchiveOrg.secondsOf("1:02:03"))
        assertEquals(596, ArchiveOrg.secondsOf("00:09:56.5"))
        assertNull(ArchiveOrg.secondsOf("about an hour"))
        assertNull(ArchiveOrg.secondsOf("596"))
    }

    @Test
    fun bookFilesLeaveOutLockedAndLesserCopies() {
        val book = result(SearchSourceId.ARCHIVE_BOOKS, "chess book", "Chess Fundamentals")
        val files = ArchiveOrg.parseFiles(
            """{"metadata": {}, "files": [
              {"name": "chess book.pdf", "format": "Text PDF", "size": "12000000"},
              {"name": "chess book_bw.pdf", "format": "Grayscale PDF", "size": "9000000"},
              {"name": "chess book.epub", "format": "EPUB", "size": "2600000"},
              {"name": "chess book_lcp.epub", "format": "LCP Encrypted EPUB", "size": "1"},
              {"name": "secret.pdf", "format": "Text PDF", "private": "true"},
              {"name": "chess book_djvu.txt", "format": "DjVuTXT"}
            ]}""", "chess book", book
        )
        assertEquals(listOf("EPUB", "PDF"), files.map { it.label })
        assertEquals(listOf("Chess Fundamentals.epub", "Chess Fundamentals.pdf"), files.map { it.fileName })
        assertEquals("https://archive.org/download/chess%20book/chess%20book.epub", files.first().url)
        assertEquals(2_600_000L, files.first().sizeBytes)
    }

    @Test
    fun lentBooksHaveNoFiles() {
        val json = """{"metadata": {"access-restricted-item": "true"}, "files": [{"name": "a.pdf", "format": "Text PDF"}]}"""
        assertTrue(ArchiveOrg.parseFiles(json, "a", result(SearchSourceId.ARCHIVE_BOOKS, "a", "A")).isEmpty())
    }

    @Test
    fun aSetOfVideosKeepsTheNamesOfItsParts() {
        val item = result(SearchSourceId.ARCHIVE_VIDEOS, "show", "The Show")
        val files = ArchiveOrg.parseFiles(
            """{"files": [
              {"name": "season/Part 2.mkv", "size": "9", "height": "1080"},
              {"name": "season/Part 1.mkv", "size": "9", "height": "1080"},
              {"name": "season/Part 1.mp4", "original": "season/Part 1.mkv", "size": "5", "height": "480"}
            ]}""", "show", item
        )
        assertEquals(listOf("Part 1.mp4", "Part 1.mkv", "Part 2.mkv"), files.map { it.fileName })
        assertEquals("https://archive.org/download/show/season/Part%202.mkv", files.last().url)
        assertEquals(listOf("480p MP4", "1080p MKV", "1080p MKV"), files.map { it.label })
        assertEquals("Part 2", files.last().detail)
    }

    @Test
    fun copiesOfOneVideoTakeItsTitle() {
        val files = ArchiveOrg.parseFiles(
            """{"files": [
              {"name": "Content/bunny_720p.avi", "original": "bunny.torrent", "size": "300", "height": "720"},
              {"name": "Content/bunny_720p.mp4", "original": "Content/bunny_720p.avi", "size": "60", "height": "360"}
            ]}""", "bunny", result(SearchSourceId.ARCHIVE_VIDEOS, "bunny", "Big Buck Bunny")
        )
        assertEquals(listOf("Big Buck Bunny.mp4", "Big Buck Bunny.avi"), files.map { it.fileName })
        assertEquals(listOf("", ""), files.map { it.detail })
    }

    @Test
    fun youtubeListsOnlyVideos() {
        val videos = YouTubeSource.parseSearch(
            """{"entries": [
              {"id": "abc", "title": "How to play", "duration": 190.0, "channel": "Chess"},
              {"id": "UC1", "title": "A channel", "duration": null},
              {"id": "live", "title": "Live now"}
            ]}"""
        )
        assertEquals(listOf("abc"), videos.map { it.sourceKey })
        assertEquals(190, videos.single().durationSeconds)
        assertEquals("https://www.youtube.com/watch?v=abc", videos.single().pageUrl)
    }

    @Test
    fun aBusySourceIsNotCalledBlocked() {
        assertEquals(SearchProblem.BUSY, SearchHttp.problemFor(403, "0"))
        assertEquals(SearchProblem.BUSY, SearchHttp.problemFor(429, null))
        assertEquals(SearchProblem.BLOCKED, SearchHttp.problemFor(403, "7"))
        assertEquals(SearchProblem.FAILED, SearchHttp.problemFor(500, null))
    }

    @Test
    fun recentSearchesAreShortAndUnique() {
        assertEquals(listOf("Chess", "ubuntu"), RecentSearches.withNewest(listOf("ubuntu", "chess"), "Chess"))
        assertEquals(8, RecentSearches.withNewest((1..8).map { "$it" }, "new").size)
        assertFalse("8" in RecentSearches.withNewest((1..8).map { "$it" }, "new"))
    }

    private fun version(name: String, code: Int, abi: String?) = """
        <li class="package-version" id="latest">
            <b>Version $name</b> ($code)
            <p class="package-version-nativecode">${abi?.let { "<code class=\"package-nativecode\">$it</code>" }.orEmpty()}</p>
            <a href="https://f-droid.org/repo/org.videolan.vlc_${code}_src.tar.gz">this source tarball</a>
            <p class="package-version-download"><b><a href="https://f-droid.org/repo/org.videolan.vlc_$code.apk">Download APK</a>
            </b>
            41.5 MiB <a href="https://f-droid.org/repo/org.videolan.vlc_$code.apk.asc">PGP Signature</a></p>
        </li>"""
}

internal fun result(
    source: SearchSourceId,
    key: String,
    title: String,
    subtitle: String = "",
    freeMark: FreeMark? = null,
    archiveIds: List<String> = emptyList()
) = SearchResult(source = source, sourceKey = key, title = title, subtitle = subtitle, pageUrl = "https://example.org/$key", freeMark = freeMark, archiveIds = archiveIds)
