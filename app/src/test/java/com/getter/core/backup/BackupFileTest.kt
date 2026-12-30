package com.getter.core.backup

import com.getter.browser.BrowserBookmark
import com.getter.core.SiteLogin
import com.getter.core.UserPreferencesManager
import com.getter.data.DownloadTaskEntity
import com.getter.data.TorrentTaskEntity
import com.getter.search.added.AddedSource
import java.io.File
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupFileTest {
    private val hash = "a".repeat(40)

    private fun download(id: String = "one", status: String = "COMPLETED", url: String = "https://example.com/a.zip") = DownloadTaskEntity(
        id = id, title = "a.zip", url = url, refererUrl = null, totalBytes = 100, downloadedBytes = 60, status = status,
        category = "ARCHIVE", mimeType = "application/zip", destinationPath = "/storage/emulated/0/Download/Getter/a.zip",
        cookies = "session=secret-cookie", userAgent = "agent", requestedThreads = 8, supportsRanges = true, errorCode = 5,
        errorMessage = "old error", rawResponseHeaders = "Set-Cookie: secret-answer", scheduledStartTime = 9,
        customHeadersJson = """{"Authorization":"secret-header","Origin":"https://example.com"}""", createdAt = 1, updatedAt = 2, groupId = "g", groupName = "My playlist"
    )

    private fun torrent(infoHash: String = hash, status: String = "SEEDING", magnet: String? = "magnet:?xt=urn:btih:$hash") = TorrentTaskEntity(
        infoHash = infoHash, name = "Film", magnetUri = magnet, torrentFilePath = "/data/x.torrent", resumeDataPath = "/data/x.resume",
        savePath = "/storage/emulated/0/Download/Getter", totalSizeBytes = 10, selectedSizeBytes = 10, downloadedBytes = 10,
        uploadedBytes = 3, pieceCount = 1, pieceLength = 10, status = status, sequentialDownload = false,
        selectedFileIndicesCsv = "0,2", errorMessage = null, createdAt = 1, updatedAt = 2
    )

    private fun backup(
        settings: Map<String, Any> = emptyMap(),
        downloads: List<DownloadTaskEntity> = emptyList(),
        torrents: List<BackupTorrent> = emptyList(),
        sources: List<BackupSource> = emptyList(),
        bookmarks: List<BrowserBookmark> = emptyList(),
        logins: List<SiteLogin> = emptyList()
    ) = Backup(1_000, settings, mapOf("container" to "mkv", "preferred_quality" to 720), sources, bookmarks, downloads, torrents, logins)

    private fun again(backup: Backup) = BackupFile.read(BackupFile.write(backup))

    private val server = AddedSource("server:x", "My Jackett", isServer = true, link = "http://192.168.1.5:9117/api", apiKey = "secret-key")
    private val login = SiteLogin("https://nas.example", "secret-name", "secret-password")
    private val site = AddedSource("site:x", "Site", isServer = false, link = "https://example.com/x.yml", isOn = false)

    @Test
    fun `a backup comes back as it was saved`() {
        val settings = mapOf(
            UserPreferencesManager.KEY_WIFI_ONLY to true,
            UserPreferencesManager.KEY_MAX_THREADS to 12,
            UserPreferencesManager.KEY_PROXY_PASSWORD to "secret-proxy",
            UserPreferencesManager.KEY_BROWSER_WHITELISTED_HOSTS to setOf("a.com", "b.com")
        )
        val bookmark = BrowserBookmark("b", "Title", "https://example.com/", 5)
        val result = again(
            backup(
                settings, listOf(download()), listOf(BackupTorrent(torrent(), byteArrayOf(1, -2, 3))),
                listOf(BackupSource(server, null), BackupSource(site, "id: x")), listOf(bookmark), listOf(login)
            )
        )
        assertEquals(settings, result.settings)
        assertEquals(mapOf("container" to "mkv", "preferred_quality" to 720), result.mediaSettings)
        assertEquals(listOf(server, site), result.sources.map { it.source })
        assertEquals("id: x", result.sources[1].siteFile)
        assertEquals(listOf(bookmark), result.bookmarks)
        assertEquals(listOf(login), result.logins)
        // The server's answer, errors and start times belong to the past.
        assertEquals(
            download().copy(errorCode = null, errorMessage = null, rawResponseHeaders = null, scheduledStartTime = null),
            result.downloads.single()
        )
        assertEquals(torrent(status = "COMPLETED").copy(torrentFilePath = null, resumeDataPath = null), result.torrents.single().torrent)
        assertArrayEquals(byteArrayOf(1, -2, 3), result.torrents.single().torrentFile)
    }

    @Test
    fun `passwords, keys and sign-ins can be left out`() {
        val full = backup(
            mapOf(
                UserPreferencesManager.KEY_PROXY_PASSWORD to "secret-proxy",
                UserPreferencesManager.KEY_REAL_DEBRID_KEY to "secret-debrid",
                UserPreferencesManager.KEY_ALL_DEBRID_KEY to "secret-debrid"
            ),
            listOf(download()), sources = listOf(BackupSource(server, null)), logins = listOf(login)
        )
        val text = BackupFile.write(BackupFile.withoutSecrets(full))
        assertFalse(text, text.contains("secret-"))
        val result = BackupFile.read(text)
        assertTrue(result.secretsLeftOut && result.logins.isEmpty())
        assertTrue(BackupFile.withoutSecrets(backup(logins = listOf(login))).secretsLeftOut)
        assertEquals("""{"Origin":"https://example.com"}""", result.downloads.single().customHeadersJson)
        assertFalse(BackupFile.withoutSecrets(backup(downloads = listOf(download()))).secretsLeftOut)
    }

    @Test
    fun `unfinished downloads and torrents come back stopped and from the start`() {
        val result = again(
            backup(
                downloads = listOf(download("a", "DOWNLOADING"), download("b", "FAILED")),
                torrents = listOf(BackupTorrent(torrent(status = "DOWNLOADING"), null))
            )
        )
        result.downloads.forEach {
            assertEquals("PAUSED", it.status)
            assertEquals(0L, it.downloadedBytes)
        }
        assertEquals("PAUSED", result.torrents.single().torrent.status)
        assertEquals(0L, result.torrents.single().torrent.downloadedBytes)
    }

    @Test
    fun `settings of the wrong type or with an unknown name are skipped`() {
        val text = """{"app":"Getter","format":1,"settings":{
            "${UserPreferencesManager.KEY_WIFI_ONLY}":"yes","${UserPreferencesManager.KEY_MAX_THREADS}":true,
            "${UserPreferencesManager.KEY_THEME_STYLE}":3,"${UserPreferencesManager.KEY_NERD_MODE}":true,
            "${UserPreferencesManager.KEY_DAILY_CELLULAR_USED_BYTES}":7,"something":"else"}}"""
        assertEquals(mapOf<String, Any>(UserPreferencesManager.KEY_NERD_MODE to true), BackupFile.read(text).settings)
    }

    @Test
    fun `dangerous or damaged entries are skipped and the rest is kept`() {
        val result = again(
            backup(
                downloads = listOf(download("../x"), download("file", url = "file:///data/x"), download("good")),
                torrents = listOf(
                    BackupTorrent(torrent("../../databases/x"), null),
                    BackupTorrent(torrent("b".repeat(40), magnet = null), null),
                    BackupTorrent(torrent(), null)
                ),
                sources = listOf(BackupSource(server.copy(link = "file:///x"), null), BackupSource(site, null), BackupSource(server, null)),
                bookmarks = listOf(BrowserBookmark("a", "Bad", "javascript:alert(1)", 1), BrowserBookmark("b", "Good", "https://example.com", 1))
            )
        )
        assertEquals(listOf("good"), result.downloads.map { it.id })
        assertEquals(listOf(hash), result.torrents.map { it.torrent.infoHash })
        assertEquals(listOf(server), result.sources.map { it.source })
        assertEquals(listOf("b"), result.bookmarks.map { it.id })
    }

    @Test
    fun `other files are refused, and a newer backup says so`() {
        for (text in listOf("", "hello", "[]", "{}", """{"app":"Other","format":1}""")) {
            assertFalse(assertThrows(BackupException::class.java) { BackupFile.read(text) }.isFromNewerApp)
        }
        assertTrue(assertThrows(BackupException::class.java) { BackupFile.read("""{"app":"Getter","format":2}""") }.isFromNewerApp)
        assertNull(BackupFile.read("""{"app":"Getter","format":1}""").downloads.firstOrNull())
    }

    @Test
    fun `every setting is either in the backup or left out on purpose`() {
        val source = File("src/main/java/com/getter/core/UserPreferencesManager.kt").readText()
        val keys = Regex("""const val KEY_\w+ = "([^"]+)"""").findAll(source).map { it.groupValues[1] }.toSet()
        assertTrue(keys.size > 70)
        assertEquals(emptySet<String>(), keys - BackupSettings.app.keys - BackupSettings.leftOut)
        assertEquals(emptySet<String>(), BackupSettings.app.keys intersect BackupSettings.leftOut)
        assertTrue(BackupSettings.app.keys.containsAll(BackupSettings.secrets + BackupSettings.folder))
    }

    @Test
    fun `each setting is saved with the type it is read with`() {
        val source = File("src/main/java/com/getter/core/UserPreferencesManager.kt").readText()
        val names = Regex("""const val (KEY_\w+) = "([^"]+)"""").findAll(source).associate { it.groupValues[1] to it.groupValues[2] }
        val types = mapOf(
            "Boolean" to SettingType.SWITCH, "Int" to SettingType.NUMBER, "String" to SettingType.TEXT, "StringSet" to SettingType.TEXTS
        )
        val reads = Regex("""shared\.get(\w+)\((KEY_\w+)""").findAll(source).toList()
        assertTrue(reads.size > 70)
        for (read in reads) {
            val key = names.getValue(read.groupValues[2])
            if (key in BackupSettings.app) assertEquals(key, types[read.groupValues[1]], BackupSettings.app[key])
        }
    }
}
