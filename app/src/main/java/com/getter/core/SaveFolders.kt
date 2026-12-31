package com.getter.core

import java.io.File
import org.json.JSONException
import org.json.JSONObject

/** A folder that files are saved in. [path] is null when Android doesn't tell it, [treeUri] is the permission from the folder picker. */
data class SaveFolder(val path: String?, val treeUri: String?)

/** Where a download goes: into [inside] of [folder], such as "Video/My playlist". Empty for the folder itself. */
data class SavePlace(val folder: SaveFolder, val inside: String = "") {
    val directory: File? get() = folder.path?.let { if (inside.isEmpty()) File(it) else File(it, inside) }

    fun subfolder(name: String) = copy(inside = if (inside.isEmpty()) name else "$inside/$name")
}

/** Decides where files go: into the user's own folder for their type, else into the type's folder in the save folder. */
object SaveFolders {
    fun main() = SaveFolder(UserPreferencesManager.downloadDirectory.value, UserPreferencesManager.downloadDirectoryTreeUri.value)

    fun placeFor(category: DownloadCategory): SavePlace = placeFor(category, UserPreferencesManager.categoryFolders.value, main())

    internal fun placeFor(category: DownloadCategory, own: Map<DownloadCategory, SaveFolder>, main: SaveFolder): SavePlace =
        own[category]?.let { SavePlace(it) } ?: SavePlace(main, category.folderName)

    /** Where [task] goes again when it is downloaded once more, although its finished file was moved out of reach. */
    internal fun placeOfFinished(task: DownloadTask): SavePlace {
        val usual = placeFor(task.category)
        val tree = task.destinationTreeUri?.ifBlank { null }
        return when {
            tree == usual.folder.treeUri?.ifBlank { null } -> usual
            tree == null -> SavePlace(SaveFolder(UserPreferencesManager.defaultDownloadDirPath(), null), task.category.folderName)
            else -> SavePlace(SaveFolder(null, tree))
        }
    }

    fun encode(folders: Map<DownloadCategory, SaveFolder>): String? = if (folders.isEmpty()) null else JSONObject().apply {
        folders.forEach { (category, folder) -> put(category.name, JSONObject().put("path", folder.path).put("tree", folder.treeUri)) }
    }.toString()

    fun decode(text: String?): Map<DownloadCategory, SaveFolder> {
        if (text.isNullOrBlank()) return emptyMap()
        val json = try {
            JSONObject(text)
        } catch (e: JSONException) {
            return emptyMap()
        }
        fun JSONObject.text(key: String) = if (isNull(key)) null else optString(key).ifBlank { null }
        return DownloadCategory.entries.mapNotNull { category ->
            val saved = json.optJSONObject(category.name) ?: return@mapNotNull null
            SaveFolder(saved.text("path"), saved.text("tree")).takeIf { it.path != null || it.treeUri != null }?.let { category to it }
        }.toMap()
    }

    /** The folders between [root] and [file], such as "Video/My playlist". */
    internal fun foldersBetween(root: File, file: File): String =
        file.parentFile?.takeIf { it.startsWith(root) }?.relativeTo(root)?.invariantSeparatorsPath.orEmpty()
}
