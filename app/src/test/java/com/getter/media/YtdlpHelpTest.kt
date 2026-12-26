package com.getter.media

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.IOException

class YtdlpHelpTest {
    @get:Rule
    val folder = TemporaryFolder()

    @Test
    fun onlyTheNewestPlayersAreKept() {
        val files = (1..5).map { n -> folder.newFile("player$n").apply { setLastModified(n * 100_000L) } }
        assertEquals(listOf("player2", "player1"), YtdlpFiles.oldPlayers(files.shuffled()).map { it.name })
        assertTrue(YtdlpFiles.oldPlayers(files.take(3)).isEmpty())
    }

    @Test
    fun printedTextIsUnpacked() {
        assertEquals("{\"a\":\"\\n\"}", WebViewScripts.printedText(""""{\"printed\":\"{\\\"a\\\":\\\"\\\\n\\\"}\",\"error\":null}""""))
    }

    @Test
    fun aScriptWithoutAnAnswerFailsWithItsError() {
        val error = assertThrows(IOException::class.java) {
            WebViewScripts.printedText(""""{\"printed\":\"\",\"error\":\"Uncaught found 0 n function possibilities\"}"""")
        }
        assertEquals("Uncaught found 0 n function possibilities", error.message)
        assertThrows(IOException::class.java) { WebViewScripts.printedText("null") }
        assertThrows(IOException::class.java) { WebViewScripts.printedText(""""{\"printed\":\"\",\"error\":null}"""") }
    }
}
