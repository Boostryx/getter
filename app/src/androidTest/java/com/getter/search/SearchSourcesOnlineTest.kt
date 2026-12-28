package com.getter.search

import android.content.Context
import android.os.Bundle
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.getter.core.NetworkConnectionFactory
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Asks the real sites, so it needs the internet. Run it before a release: a site that moved its files
 * still answers searches, and only the downloads fail.
 */
@RunWith(AndroidJUnit4::class)
class SearchSourcesOnlineTest {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun everySourceFindsFilesThatExist() {
        val queries = mapOf(
            SearchSourceId.F_DROID to "calculator", SearchSourceId.GITHUB to "termux", SearchSourceId.OPEN_LIBRARY to "sherlock holmes",
            SearchSourceId.ARCHIVE_BOOKS to "chess", SearchSourceId.ARXIV to "black holes", SearchSourceId.YOUTUBE to "big buck bunny",
            SearchSourceId.ARCHIVE_VIDEOS to "moon landing", SearchSourceId.SOUNDCLOUD to "piano", SearchSourceId.ARCHIVE_MUSIC to "piano",
            SearchSourceId.COMMONS_SOUNDS to "bird", SearchSourceId.COMMONS_PICTURES to "lighthouse",
            SearchSourceId.ARCHIVE_TORRENTS to "music", SearchSourceId.FOSS_TORRENTS to "ubuntu"
        )
        val reports = runBlocking { queries.map { (source, query) -> async { source to check(source, query) } }.awaitAll() }
        val text = reports.joinToString("\n", prefix = "\n") { (source, report) -> "$source: ${report ?: "ok"}" }
        InstrumentationRegistry.getInstrumentation().sendStatus(0, Bundle().apply { putString("stream", text) })
        assertTrue(text, reports.all { it.second == null })
    }

    /** What is wrong with a source, or null. One that only says it was asked too often is not broken. */
    private suspend fun check(source: SearchSourceId, query: String): String? {
        val results = try {
            SearchSession.ask(context, source, query)
        } catch (e: SearchException) {
            return if (e.problem == SearchProblem.BUSY) null else "search failed, ${e.problem}"
        }
        if (results.isEmpty()) return "found nothing"
        if (source.needsVideoTools) return null
        val tried = results.take(3)
        val problems = tried.mapNotNull { result ->
            val files = try {
                SearchSession.filesOf(context, result)
            } catch (e: SearchException) {
                return@mapNotNull "${result.title}: no files, ${e.problem}"
            }
            val file = files.firstOrNull() ?: return@mapNotNull "${result.title}: no files"
            val answer = SearchHttp.request { answerOf(file.url) }
            if (answer in 200..299 || answer == 429) null else "${file.url} answers $answer"
        }
        // Some projects and items really have no file to offer.
        return problems.takeIf { it.size == tried.size }?.joinToString("; ")
    }

    private fun answerOf(url: String): Int {
        val conn = NetworkConnectionFactory.openFollowingRedirects(
            rawUrl = url,
            method = "GET",
            rangeHeader = "bytes=0-99",
            cookies = null,
            userAgent = NetworkConnectionFactory.APP_USER_AGENT,
            refererUrl = null,
            readTimeoutMs = 20_000
        )
        return try {
            conn.responseCode
        } finally {
            conn.disconnect()
        }
    }
}
