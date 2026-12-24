package com.getter.torrent

import java.io.File

/**
 * Deletes a torrent's own files. The save folder is shared with every other download, so nothing that
 * isn't in the torrent's file list is ever touched, whatever the torrent or its folders are called.
 */
internal object TorrentFileCleaner {

    /** Deletes [relativePaths] inside [saveRoot], then the folders that became empty. Returns the number of files deleted. */
    fun deleteFiles(saveRoot: File, relativePaths: List<String>): Int {
        val root = runCatching { saveRoot.canonicalFile }.getOrNull() ?: return 0
        var deleted = 0
        val folders = LinkedHashSet<File>()
        for (path in relativePaths) {
            val target = runCatching { File(root, path.replace('\\', '/')).canonicalFile }.getOrNull() ?: continue
            if (target == root || !target.startsWith(root)) continue
            if (target.isFile && target.delete()) deleted++
            target.parentFile?.let { folders.add(it) }
        }
        folders.forEach { removeEmptyFolders(it, root) }
        return deleted
    }

    /** Removes [folder] and its parents while they are empty, stopping at [root], which always stays. */
    fun removeEmptyFolders(folder: File, root: File) {
        var dir: File? = folder
        while (dir != null && dir != root && dir.startsWith(root)) {
            // File.delete() refuses a folder that still has something in it.
            if (dir.exists() && !dir.delete()) return
            dir = dir.parentFile
        }
    }
}
