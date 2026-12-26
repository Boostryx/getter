package com.getter.search

import android.content.Context
import com.getter.media.MediaRuntime
import com.yausername.youtubedl_android.YoutubeDLRequest
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

/** YouTube, searched with the video tool that also downloads from it. */
internal object YouTubeSource {
    private const val COUNT = 20
    private const val TIMEOUT_MS = 45_000L

    suspend fun search(context: Context, query: String): List<SearchResult> {
        val request = YoutubeDLRequest("ytsearch$COUNT:$query")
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
            throw SearchException(problemFor(e.message), e)
        }
        val start = answer.indexOf('{')
        if (start < 0) throw SearchException(SearchProblem.FAILED)
        return parseSearch(answer.substring(start))
    }

    internal fun problemFor(message: String?): SearchProblem {
        val text = message.orEmpty()
        return when {
            text.contains("429") || text.contains("not a bot", true) -> SearchProblem.BUSY
            text.contains("resolve", true) || text.contains("unreachable", true) -> SearchProblem.OFFLINE
            else -> SearchProblem.FAILED
        }
    }

    internal fun parseSearch(json: String): List<SearchResult> =
        JSONObject(json).optJSONArray("entries").objects().mapNotNull { video ->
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
