package com.getter.media

import java.net.URI
import java.util.Locale

/**
 * Decides what happens when the user picks a video in "Download video" while a video download
 * whose link expired is waiting to be refreshed.
 */
object MediaRefreshPolicy {
    enum class Action {
        /** Not the download being refreshed (another site, or not a video download): start a new one. */
        NEW_DOWNLOAD,

        /** Same video in the same quality and format: keep what was downloaded and carry on. */
        RESUME,

        /** Same page but a different quality or format: start that download again with the new choice. */
        RESTART
    }

    fun decide(
        taskMode: String?,
        taskContainer: String?,
        source: MediaSourceRef?,
        taskRefererUrl: String?,
        pickedPageUrl: String,
        format: MediaFormat,
        pickedContainer: String,
        pickedClip: MediaClip? = null
    ): Action {
        if (!MediaDownloadMode.isMedia(taskMode)) return Action.NEW_DOWNLOAD
        val taskPage = source?.pageUrl?.takeIf { it.isNotBlank() } ?: taskRefererUrl
        if (taskPage.isNullOrBlank() || !sameSite(taskPage, pickedPageUrl)) return Action.NEW_DOWNLOAD

        val sameMode = format.mode == taskMode
        val sameKind = source == null || format.isAudioOnly == source.audioOnly
        val sameHeight = source == null || source.height <= 0 || format.height == source.height
        val sameSelector = taskMode != MediaDownloadMode.YTDLP ||
            (source?.selector != null && format.ytdlpSelector == source.selector)
        val sameContainer = taskContainer.isNullOrBlank() ||
            taskContainer.equals(pickedContainer.ifBlank { format.ext }, ignoreCase = true)
        val sameSounds = source == null || (source.sounds.map { it.key } == format.pickedSounds.map { it.key } &&
            (source.soundKey == null || source.soundKey == format.sound?.key))
        val sameClip = source == null || (source.clip?.isSamePartAs(pickedClip) ?: (pickedClip == null))
        return if (sameClip && sameSounds && sameMode && sameKind && sameHeight && sameSelector && sameContainer) Action.RESUME else Action.RESTART
    }

    /** Same site, ignoring "www." and "m." and allowing a subdomain of the other (video.site.com, site.com). */
    fun sameSite(a: String, b: String): Boolean {
        val ha = siteHost(a) ?: return false
        val hb = siteHost(b) ?: return false
        return ha == hb || ha.endsWith(".$hb") || hb.endsWith(".$ha")
    }

    private fun siteHost(url: String): String? {
        val host = runCatching { URI(url.trim()).host }.getOrNull()?.lowercase(Locale.ROOT)?.trimEnd('.')
            ?: return null
        if (host.isBlank()) return null
        return host.removePrefix("www.").removePrefix("m.")
    }
}
