package com.getter.core

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class FileSafetyScannerTest {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val folder = File(context.cacheDir, "safety-test").apply { mkdirs() }
    private val hash = "f".repeat(40)

    @After
    fun cleanUp() {
        folder.deleteRecursively()
        FileSafetyScanner.removeReport(FileSafetyScanner.torrentKey(hash))
    }

    @Test
    fun aDangerousFileIsReportedAmongManyHarmlessWarnings() = runBlocking {
        repeat(40) { File(folder, "tool$it.exe").writeText("nothing") }
        // A program that calls itself a video.
        File(folder, "film.mp4").writeBytes(byteArrayOf(0x7F, 0x45, 0x4C, 0x46) + ByteArray(100))

        FileSafetyScanner.scanTorrentAsync(context, hash, folder.path, "safety-test", folder.listFiles().orEmpty().map { it.path })
        val report = withTimeout(20_000) {
            FileSafetyScanner.scanReports.first { it[FileSafetyScanner.torrentKey(hash)]?.verdict.let { v -> v != null && v != SafetyVerdict.SCANNING } }
        }.getValue(FileSafetyScanner.torrentKey(hash))

        assertEquals(SafetyVerdict.DANGEROUS, report.verdict)
        assertEquals("film.mp4", report.findings.first().fileName)
        assertTrue("${report.findings.size}", report.findings.size <= 25)
    }
}
