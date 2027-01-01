package com.getter.browser

import com.getter.media.MediaExtractor
import com.getter.media.MediaItem
import com.getter.media.MediaSniffer
import com.getter.media.SniffedMedia
import com.getter.media.StreamKind
import kotlin.math.abs

/** Makes one entry for each video or song out of the many streams that a page loads for it. */
object PageStreams {
    /** [item] is what was read from [media]. Without it, it is being read, or couldn't be when [hasFailed]. */
    class Stream(val media: SniffedMedia, val item: MediaItem? = null, val hasFailed: Boolean = false, val isGuess: Boolean = false)

    /** Streams that are only written somewhere on the page. */
    fun guesses(scanned: List<GrabbedItem>, pageUrl: String, pageTitle: String): List<SniffedMedia> = scanned.filter { it.isStream }.mapNotNull { found ->
        val kind = MediaSniffer.classify(found.url, null)?.takeIf { it != StreamKind.PROGRESSIVE } ?: return@mapNotNull null
        SniffedMedia(found.url, kind, pageUrl, pageTitle, mapOf("Referer" to pageUrl), null)
    }

    /** The newest first. */
    fun entries(streams: List<Stream>): List<GrabbedItem> {
        fun nameOf(stream: Stream) = stream.media.name.ifBlank { stream.media.pageTitle }
        val (known, unknown) = streams.partition { it.item != null }
        // A list of qualities names all of them, so those that the player loaded by themselves are the same video.
        val parts = known.flatMap { stream -> stream.item!!.formats.filter { it.source == "hls-master" } }
            .flatMap { listOfNotNull(it.url, it.audioUrl) }.mapTo(HashSet()) { MediaSniffer.dedupeKey(it) }
        val whole = known.filter { it.media.key !in parts }
        val entries = ArrayList<Stream>()
        for (stream in whole.filter { it.item!!.formats.isNotEmpty() }) {
            val i = entries.indexOfFirst { nameOf(it) == nameOf(stream) && isOtherQuality(it.item!!, stream.item!!) }
            if (i < 0) entries += stream else entries[i] = Stream(entries[i].media, together(entries[i].item!!, stream.item!!))
        }
        val names = entries.mapTo(HashSet()) { nameOf(it) }
        // Nothing can be had of these, so they only count when there is nothing better.
        entries += whole.filter { it.item!!.formats.isEmpty() && nameOf(it) !in names }.distinctBy { nameOf(it) }
        entries.mapTo(names) { nameOf(it) }
        entries += unknown.filter { !it.isGuess && nameOf(it) !in names }.groupBy { nameOf(it) }.values.map { same -> same.firstOrNull { !it.hasFailed } ?: same.first() }
        return entries.sortedByDescending { it.media.detectedAt }.map(::entryOf)
    }

    /** Some players only load the list of the quality that they play, and another one later. */
    private fun isOtherQuality(a: MediaItem, b: MediaItem): Boolean =
        !a.isLive && !b.isLive && a.audioFormats.isEmpty() && b.audioFormats.isEmpty() && a.durationSec > 0 && abs(a.durationSec - b.durationSec) < 2

    private fun together(a: MediaItem, b: MediaItem): MediaItem = a.copy(formats = MediaExtractor.sortFormats(a.formats + b.formats))

    private fun entryOf(stream: Stream): GrabbedItem {
        val media = stream.media
        val item = stream.item?.let { read -> if (media.name.isBlank()) read else read.copy(title = media.name, song = media.song, thumbnailUrl = media.song?.coverUrl) }
        val isSound = if (item != null && item.formats.isNotEmpty()) item.videoFormats.isEmpty() else media.song?.artist != null
        return GrabbedItem(
            url = media.url,
            title = item?.title ?: media.name.ifBlank { media.pageTitle.ifBlank { media.url } },
            type = if (isSound) GrabType.MUSIC else GrabType.VIDEO,
            isStream = true,
            durationSec = item?.durationSec ?: 0.0,
            isNamed = media.name.isNotBlank(),
            headers = media.headers,
            media = item,
            pictureUrl = item?.thumbnailUrl ?: media.song?.coverUrl
        )
    }

    /** What the video tools found on the site itself. */
    fun entriesOf(found: List<MediaItem>): List<GrabbedItem> = found.mapIndexed { i, item ->
        GrabbedItem(
            url = item.pageUrl,
            title = item.title,
            type = if (item.videoFormats.isEmpty() && item.formats.isNotEmpty()) GrabType.MUSIC else GrabType.VIDEO,
            isStream = true,
            durationSec = item.durationSec,
            isNamed = true,
            media = item,
            pictureUrl = item.thumbnailUrl,
            id = "site $i ${item.pageUrl}"
        )
    }
}
