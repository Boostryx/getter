package com.getter.torrent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** Deleting a torrent may only remove the torrent's own files from the shared download folder. */
class TorrentFileCleanerTest {

    @get:Rule
    val temp = TemporaryFolder()

    private lateinit var root: File

    @Before
    fun setUp() {
        root = File(temp.root, "Download/Getter")
        put("Music/my-song.mp3")
        put("Video/holiday.mp4")
    }

    private fun put(path: String, base: File = root) = File(base, path).apply {
        parentFile!!.mkdirs()
        writeText("x")
    }

    private fun left(): List<String> = temp.root.walkTopDown().filter { it.isFile }
        .map { it.relativeTo(temp.root).invariantSeparatorsPath }.sorted().toList()

    private val userFiles = listOf("Download/Getter/Music/my-song.mp3", "Download/Getter/Video/holiday.mp4")

    @Test
    fun removesAnOrdinaryTorrentAndItsEmptyFolders() {
        put("Sintel/subs/en.srt")
        put("Sintel/Sintel.mp4")
        assertEquals(2, TorrentFileCleaner.deleteFiles(root, listOf("Sintel/subs/en.srt", "Sintel/Sintel.mp4")))
        assertEquals(userFiles, left())
        assertTrue(!File(root, "Sintel").exists())
    }

    @Test
    fun keepsOtherFilesInAFolderWithTheSameName() {
        put("Music/album-track.mp3")
        TorrentFileCleaner.deleteFiles(root, listOf("Music/album-track.mp3"))
        assertEquals(userFiles, left())
    }

    @Test
    fun namesOfWholeFoldersDeleteNothing() {
        listOf("Video", ".", "", "..", "Music/", "/", "Music/..").forEach {
            assertEquals(it, 0, TorrentFileCleaner.deleteFiles(root, listOf(it)))
        }
        assertEquals(userFiles, left())
    }

    @Test
    fun neverLeavesTheSaveFolder() {
        put("Download/private.txt", temp.root)
        put("Download/Getter2/other.txt", temp.root)
        TorrentFileCleaner.deleteFiles(root, listOf("../private.txt", "../Getter2/other.txt", "Music/../../private.txt"))
        assertEquals((userFiles + listOf("Download/Getter2/other.txt", "Download/private.txt")).sorted(), left())
    }

    @Test
    fun theSaveFolderItselfStays() {
        val empty = File(temp.root, "Empty").apply { mkdirs() }
        put("only.bin", empty)
        TorrentFileCleaner.deleteFiles(empty, listOf("only.bin"))
        assertTrue(empty.isDirectory)
    }
}
