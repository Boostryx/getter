package com.getter.search

import android.content.Context
import com.getter.media.MediaRuntime
import com.yausername.youtubedl_android.YoutubeDLRequest
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

/** Searches with the video tool that also downloads from these sites. */
private object YtdlpSearch {
    private const val COUNT = 20
    private const val TIMEOUT_MS = 45_000L

    /** [site] is yt-dlp's name for the search, such as "ytsearch". */
    suspend fun ask(context: Context, site: String, query: String): List<JSONObject> {
        val request = YoutubeDLRequest("$site$COUNT:$query")
        request.addOption("--dump-single-json")
        // Only the list: reading each video would take minutes on a phone.
        request.addOption("--flat-playlist")
        MediaRuntime.applyNetworkOptions(request)
        val answer = try {
            withTimeout(TIMEOUT_MS) { MediaRuntime.runYtdlp(context, request, "search-" + UUID.randomUUID()) }.out
        } catch (e: TimeoutCancellationException) {
            throw SearchException(SearchProblem.FAILED, e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            throw SearchException(ytdlpProblem(e.message), e)
        }
        val start = answer.indexOf('{')
        if (start < 0) throw SearchException(SearchProblem.FAILED)
        return entriesOf(answer.substring(start))
    }
}

internal fun ytdlpProblem(message: String?): SearchProblem {
    val text = message.orEmpty()
    return when {
        text.contains("429") || text.contains("not a bot", true) -> SearchProblem.BUSY
        text.contains("resolve", true) || text.contains("unreachable", true) -> SearchProblem.OFFLINE
        else -> SearchProblem.FAILED
    }
}

private fun entriesOf(json: String): List<JSONObject> = JSONObject(json).optJSONArray("entries").objects()

internal object YouTubeSource {
    suspend fun search(context: Context, query: String): List<SearchResult> = read(YtdlpSearch.ask(context, "ytsearch", query))

    internal fun parseSearch(json: String): List<SearchResult> = read(entriesOf(json))

    private fun read(videos: List<JSONObject>): List<SearchResult> =
        videos.mapNotNull { video ->
            val id = video.text("id") ?: return@mapNotNull null
            // Channels and playlists can be among the answers; only videos have a length. Live streams have none.
            val seconds = video.optDouble("duration", 0.0).takeIf { it > 0 }?.toInt() ?: return@mapNotNull null
            SearchResult(
                source = SearchSourceId.YOUTUBE,
                sourceKey = id,
                title = video.text("title") ?: return@mapNotNull null,
                subtitle = (video.text("channel") ?: video.text("uploader")).orEmpty(),
                imageUrl = "https://i.ytimg.com/vi/$id/mqdefault.jpg",
                pageUrl = "https://www.youtube.com/watch?v=$id",
                durationSeconds = seconds
            )
        }
}

/** Songs and sets from SoundCloud. */
internal object SoundCloudSource {
    suspend fun search(context: Context, query: String): List<SearchResult> = read(YtdlpSearch.ask(context, "scsearch", query))

    internal fun parseSearch(json: String): List<SearchResult> = read(entriesOf(json))

    private fun read(tracks: List<JSONObject>): List<SearchResult> =
        tracks.mapNotNull { track ->
            val page = track.text("webpage_url") ?: track.text("url") ?: return@mapNotNull null
            SearchResult(
                source = SearchSourceId.SOUNDCLOUD,
                sourceKey = track.text("id") ?: page,
                title = track.text("title") ?: return@mapNotNull null,
                subtitle = track.text("uploader").orEmpty(),
                imageUrl = track.optJSONArray("thumbnails").objects().let { images ->
                    (images.firstOrNull { it.optInt("width") >= 300 } ?: images.lastOrNull())?.text("url")
                },
                pageUrl = page,
                durationSeconds = track.optDouble("duration", 0.0).takeIf { it > 0 }?.toInt(),
                freeMark = track.text("license")?.let { licence ->
                    when {
                        licence.startsWith("cc-") -> FreeMark.FREE_TO_SHARE
                        licence == "no-rights-reserved" -> FreeMark.NOT_IN_COPYRIGHT
                        else -> null
                    }
                }
            )
        }
}
