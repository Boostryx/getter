package com.getter.core

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SaveFoldersTest {
    private val main = SaveFolder("/storage/emulated/0/Download/Getter", null)
    private val films = SaveFolder("/storage/1234-5678/Films", "content://tree/films")
    private val own = mapOf(DownloadCategory.VIDEO to films)

    @Test
    fun aTypeWithoutItsOwnFolderGoesIntoTheSaveFolder() {
        val place = SaveFolders.placeFor(DownloadCategory.MUSIC, own, main)
        assertEquals(File("/storage/emulated/0/Download/Getter/Music"), place.directory)
        assertNull(place.folder.treeUri)
    }

    @Test
    fun itsOwnFolderHoldsTheFilesDirectly() {
        val place = SaveFolders.placeFor(DownloadCategory.VIDEO, own, main)
        assertEquals(File("/storage/1234-5678/Films"), place.directory)
        assertEquals("content://tree/films", place.folder.treeUri)
        assertEquals("", place.inside)
    }

    @Test
    fun aPlaylistGetsItsFolderInEither() {
        assertEquals(File("/storage/1234-5678/Films/Trip"), SaveFolders.placeFor(DownloadCategory.VIDEO, own, main).subfolder("Trip").directory)
        assertEquals("Music/Trip", SaveFolders.placeFor(DownloadCategory.MUSIC, own, main).subfolder("Trip").inside)
    }

    @Test
    fun aFolderThatAndroidDoesntLocateHasNoDirectory() {
        assertNull(SavePlace(SaveFolder(null, "content://tree/cloud"), "Video").directory)
    }

    @Test
    fun foldersSurviveSaving() {
        val folders = own + (DownloadCategory.DOCUMENTS to SaveFolder(null, "content://tree/cloud"))
        assertEquals(folders, SaveFolders.decode(SaveFolders.encode(folders)))
        assertNull(SaveFolders.encode(emptyMap()))
    }

    @Test
    fun brokenSettingsAreLeftOut() {
        listOf(null, "", "nonsense", "[]", "{}", """{"VIDEO":5,"OTHER":{"path":"/x"},"MUSIC":{"path":"","tree":null}}""").forEach {
            assertEquals(it, emptyMap<DownloadCategory, SaveFolder>(), SaveFolders.decode(it))
        }
    }

    @Test
    fun aWaitingFileKnowsItsFolders() {
        val root = File("/data/getter/Download")
        assertEquals("Video/Trip", SaveFolders.foldersBetween(root, File(root, "Video/Trip/1.mp4")))
        assertEquals("", SaveFolders.foldersBetween(root, File(root, "1.mp4")))
        assertEquals("", SaveFolders.foldersBetween(root, File("/elsewhere/1.mp4")))
    }
}
