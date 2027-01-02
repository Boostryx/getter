package com.getter.core

import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import com.getter.BuildConfig
import com.getter.media.MediaHttp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * The technical side of why a download failed, for people who report a problem. It gets posted in public, so it has no
 * links, no file names and no sign-ins, only the name of the site.
 */
internal object FailureLog {
    private const val MOST_KEPT = 80
    private const val LONGEST = 1_500
    private val LINK = Regex("""\b([a-z][a-z0-9+.-]*://)(?:[^\s/@"'<>]*@)?([^\s/?#"'<>]+)[^\s"'<>]*""", RegexOption.IGNORE_CASE)
    private val MAGNET = Regex("""magnet:\?\S*""", RegexOption.IGNORE_CASE)
    private val QUERY = Regex("""\S*[?&][\w.-]+=\S*""")
    /** The video tools start with "[youtube] dQw4w9WgXcQ: ". */
    private val VIDEO_ID = Regex("""(\[[\w:.+-]+]) [^\s:]+:""")
    /** Messages put the names of files in quotes, which differ by language. */
    private val QUOTED = Regex("[“„«「『][^”“»」』\\n]*[”“»」』]")
    private val FILE = Regex("""(?<![\w:/])/(?:storage|sdcard|mnt|data)/.*?(?=: |\n|$)""")

    private fun entries(context: Context): SharedPreferences = context.getSharedPreferences("getter_failures", Context.MODE_PRIVATE)

    /** [reason] is what the card says. The details only belong to that one, not to a later problem. */
    fun record(context: Context, task: DownloadTask, reason: String, error: Throwable) {
        val kept = entries(context)
        val edit = kept.edit()
        if (kept.all.size >= MOST_KEPT) {
            kept.all.entries.sortedBy { it.value.toString() }.take(kept.all.size - MOST_KEPT + 1).forEach { edit.remove(it.key) }
        }
        edit.putString(task.id, "${System.currentTimeMillis()}\n$reason\n\n${describe(error)}").apply()
    }

    fun forget(context: Context, ids: Collection<String>) {
        entries(context).edit().apply { ids.forEach { remove(it) } }.apply()
    }

    internal fun describe(error: Throwable): String =
        generateSequence(error) { it.cause?.takeIf { cause -> cause !== it } }.take(5)
            .joinToString("\nCaused by ") { "${it.javaClass.simpleName}: ${withoutPrivate(it.message.orEmpty().trim())}" }
            .take(LONGEST)

    internal fun withoutPrivate(text: String): String =
        text.replace(MAGNET, "magnet:…").replace(LINK) { it.groupValues[1] + it.groupValues[2] + "/…" }.replace(FILE, "<file>").replace(QUOTED, "<file>")
            .replace(QUERY, "…").replace(VIDEO_ID) { it.groupValues[1] + ":" }

    /** What gets copied for the download [task]. */
    fun reportOf(context: Context, task: DownloadTask, reason: String): String {
        val kept = entries(context).getString(task.id, null)
        val time = kept?.substringBefore('\n')?.toLongOrNull()
        val details = kept?.substringAfter('\n', "")?.takeIf { it.startsWith(reason + "\n\n") }?.substring(reason.length + 2)
        // Names of files are made from the title.
        val names = listOf(task.title, task.title.substringBeforeLast('.')).filter { it.length > 3 }
        return names.fold(report(
            reason,
            site = MediaHttp.hostOf(task.url),
            about = listOfNotNull(
                task.downloadMode?.takeIf { it.isNotBlank() },
                "${MdmFileUtils.formatByteCount(task.downloadedBytes)} of ${if (task.totalBytes > 0) MdmFileUtils.formatByteCount(task.totalBytes) else "unknown size"}"
            ).joinToString(" · "),
            time = time.takeIf { details != null },
            details = details
        )) { text, name -> text.replace(name, "<file>") }
    }

    private val phone: String
        get() = if (Build.MODEL.startsWith(Build.MANUFACTURER, ignoreCase = true)) Build.MODEL else "${Build.MANUFACTURER} ${Build.MODEL}"

    fun report(reason: String, site: String? = null, about: String? = null, time: Long? = null, details: String? = null): String = listOfNotNull(
        "Getter ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) · Android ${Build.VERSION.RELEASE} · $phone",
        time?.let { SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.ROOT).format(Date(it)) },
        site?.let { "Site: $it" },
        about,
        "Problem: ${withoutPrivate(reason)}",
        details
    ).joinToString("\n")
}
