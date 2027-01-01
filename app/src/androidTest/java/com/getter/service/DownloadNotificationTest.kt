package com.getter.service

import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.getter.core.DownloadManagerCore
import com.getter.core.DownloadStatus
import com.getter.core.TestFile
import com.getter.core.TestFileServer
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.After
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** What the download notification shows once nothing runs anymore. Needs a phone, tablet or emulator, but no internet. */
@RunWith(AndroidJUnit4::class)
class DownloadNotificationTest {
    private lateinit var context: Context
    private lateinit var server: TestFileServer
    private lateinit var folder: File
    private val taskIds = CopyOnWriteArrayList<String>()

    @Before
    fun setUp() {
        context = InstrumentationRegistry.getInstrumentation().targetContext
        DownloadManagerCore.init(context)
        runBlocking { DownloadManagerCore.awaitTaskListLoaded() }
        folder = File(context.getExternalFilesDir(null), "notification-test").apply { mkdirs() }
        server = TestFileServer()
    }

    @After
    fun tearDown() {
        runBlocking { taskIds.forEach { DownloadManagerCore.deleteDownloadSuspend(it, deleteFileFromDisk = true) } }
        server.close()
        folder.deleteRecursively()
    }

    @Test
    fun aFinishedDownloadIsGoneAtOnce() {
        download("quick.bin", 300_000)
        assertNull(soon { it == null })
    }

    @Test
    fun besideAPausedDownloadAFinishedOneIsGoneAtOnce() {
        add("waiting.bin", 300_000, start = false)
        download("beside.bin", 300_000)
        val left = soon { it != null && "waiting.bin" in it }
        assertTrue("$left", left != null && "waiting.bin" in left && "ongoing" !in left)
    }

    @Test
    fun aDeletedDownloadLeavesNothing() {
        val id = add("waiting.bin", 300_000, start = false)
        ForegroundServiceLauncher.start(context, DownloadForegroundService.ACTION_SYNC_STATE)
        Thread.sleep(300)
        assertTrue("${afterTheServiceStopped()}", "waiting.bin" in afterTheServiceStopped().orEmpty())
        runBlocking { DownloadManagerCore.deleteDownloadSuspend(id, deleteFileFromDisk = true) }
        assertNull(soon { it == null })
    }

    @Test
    fun lookingForWorkLeavesNothingBehind() {
        add("waiting.bin", 300_000, start = false)
        val left = (1..15).map {
            ForegroundServiceLauncher.start(context, DownloadForegroundService.ACTION_SYNC_STATE)
            Thread.sleep(150)
            afterTheServiceStopped()
        }
        assertTrue("$left", left.all { it != null && "Checking" !in it && "ongoing" !in it })
    }

    /** What is shown once [isRight], or else after two seconds. */
    private fun soon(isRight: (String?) -> Boolean): String? {
        // The service may only be starting now.
        Thread.sleep(300)
        repeat(34) {
            if (isRight(notification())) return notification()
            Thread.sleep(50)
        }
        return notification()
    }

    private fun afterTheServiceStopped(): String? {
        val stopped = runBlocking { withTimeoutOrNull(12_000) { while (DownloadForegroundService.isRunning) delay(50); true } }
        // Android shows and removes notifications a little later.
        Thread.sleep(700)
        val shown = notification()
        return if (stopped == null) "service still runs: $shown" else shown
    }

    private fun notification(): String? =
        (context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).activeNotifications
            .firstOrNull { it.id == DownloadForegroundService.NOTIFICATION_ID }
            ?.let { shown ->
                val extras = shown.notification.extras
                "${extras.getCharSequence(Notification.EXTRA_TITLE)}: ${extras.getCharSequence(Notification.EXTRA_TEXT)}" +
                    if (shown.isOngoing) " (ongoing)" else ""
            }

    private fun download(name: String, size: Long) {
        val id = add(name, size, start = true)
        val done = runBlocking {
            withTimeoutOrNull(20_000) {
                while (DownloadManagerCore.getTaskById(id)?.status != DownloadStatus.COMPLETED) delay(20)
                true
            }
        }
        assertTrue("$name didn't finish", done == true)
    }

    private fun add(name: String, size: Long, start: Boolean): String = DownloadManagerCore.enqueueDownload(
        url = server.add(name, TestFile(size = size)),
        customTitle = name,
        threads = 2,
        startImmediately = start,
        customDirectoryPath = folder.absolutePath
    ).also { taskIds += it }
}
