package com.getter

import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.getter.browser.BrowserDnsProxy
import com.getter.core.DefaultBrowser
import com.getter.core.AppIcon
import com.getter.core.AppIntegrityGuard
import com.getter.core.DownloadManagerCore
import com.getter.core.FileSafetyScanner
import com.getter.core.I18n
import com.getter.core.MdmFileUtils
import com.getter.core.MemoryRelief
import com.getter.core.UserPreferencesManager
import com.getter.core.tr
import com.getter.media.MediaRuntime
import com.getter.service.DownloadForegroundService
import com.getter.torrent.TorrentEngineManager
import com.getter.torrent.TorrentFileHelper
import com.getter.ui.GetterAppShell
import com.getter.ui.screens.IncomingPage
import com.getter.ui.IncomingTorrentRequest
import com.getter.ui.NotificationCancelRequest
import com.getter.ui.PreFlightRequest
import com.getter.ui.theme.GetterTheme
import com.getter.ui.theme.LocalTransferCardSize
import com.getter.ui.theme.parseHexColor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class AppActivity : ComponentActivity() {
    companion object {
        /** A page that was put on the home screen. */
        const val ACTION_OPEN_PAGE = "com.getter.action.OPEN_PAGE"
    }

    private val _pendingSharedPreFlight = MutableStateFlow<PreFlightRequest?>(null)
    private val _pendingTorrentRequest = MutableStateFlow<IncomingTorrentRequest?>(null)
    private val _pendingPage = MutableStateFlow<IncomingPage?>(null)
    private val _pendingCancelRequest = MutableStateFlow<NotificationCancelRequest?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val integrityVerdict = AppIntegrityGuard.verify(applicationContext)
        UserPreferencesManager.init(applicationContext)
        I18n.init(applicationContext)
        I18n.onSystemLocaleChanged(applicationContext)

        FileSafetyScanner.init(applicationContext)
        DownloadManagerCore.init(applicationContext)
        TorrentEngineManager.init(applicationContext)
        MemoryRelief.listen(applicationContext)
        com.getter.media.MediaPreferences.init(this)

        // On first launch the setup checklist asks for notifications together with everything else.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && UserPreferencesManager.backgroundOnboardingShown.value) {
            if (checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 101)
            }
        }

        // Android gives the old intent again when it brings the app back after closing it, and when the
        // app is opened from the recent apps. That link was dealt with the first time.
        val fromRecents = intent != null && intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0
        if (savedInstanceState == null && !fromRecents) handleIncomingSharedIntent(intent)

        // It starts the web engine, which takes time. That can wait until Getter is on the screen, unless a page opens at once.
        val mayOpenPage = savedInstanceState != null || _pendingPage.value != null
        if (mayOpenPage) BrowserDnsProxy.start(beforeFirstPage = true)

        enableEdgeToEdge()
        setContent {
            LaunchedEffect(Unit) {
                repeat(2) { withFrameNanos { } }
                BrowserDnsProxy.start()
            }
            val themeChoice by UserPreferencesManager.themeChoice.collectAsStateWithLifecycle()
            val fontChoice by UserPreferencesManager.fontFamily.collectAsStateWithLifecycle()
            val transferCardSize by UserPreferencesManager.transferCardSize.collectAsStateWithLifecycle()
            val customThemePrimaryHex by UserPreferencesManager.customThemePrimaryHex.collectAsStateWithLifecycle()
            val customPrimaryColor = remember(customThemePrimaryHex) { parseHexColor(customThemePrimaryHex) }
            val pendingShared by _pendingSharedPreFlight.asStateFlow().collectAsStateWithLifecycle()
            val pendingTorrent by _pendingTorrentRequest.asStateFlow().collectAsStateWithLifecycle()
            val pendingPage by _pendingPage.asStateFlow().collectAsStateWithLifecycle()
            val pendingCancel by _pendingCancelRequest.asStateFlow().collectAsStateWithLifecycle()

            GetterTheme(
                theme = themeChoice.active(isSystemInDarkTheme()),
                fontChoice = fontChoice,
                customPrimary = customPrimaryColor
            ) {
                var showUnofficialNotice by rememberSaveable { mutableStateOf(!integrityVerdict.isTrusted) }
                CompositionLocalProvider(LocalTransferCardSize provides transferCardSize) {
                    GetterAppShell(
                        fontChoice = fontChoice,
                        incomingSharedRequest = pendingShared,
                        onConsumeSharedRequest = { _pendingSharedPreFlight.value = null },
                        incomingTorrentRequest = pendingTorrent,
                        onConsumeTorrentRequest = { _pendingTorrentRequest.value = null },
                        incomingPage = pendingPage,
                        onConsumePage = { _pendingPage.value = null },
                        incomingCancelRequest = pendingCancel,
                        onConsumeCancelRequest = { _pendingCancelRequest.value = null }
                    )
                }
                if (showUnofficialNotice) {
                    AlertDialog(
                        onDismissRequest = { showUnofficialNotice = false },
                        title = { Text(tr("Unofficial build")) },
                        text = {
                            Text(
                                tr("This copy of Getter wasn't signed with the official Getter key. That's fine if you built it yourself. If you got it from somewhere else, it may have been changed, so install the official version from the Getter releases page instead.")
                            )
                        },
                        confirmButton = {
                            Button(onClick = { showUnofficialNotice = false }) {
                                Text(tr("Got it"))
                            }
                        }
                    )
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        MediaRuntime.checkForUpdateAfterOpening(applicationContext)
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) {
            lifecycleScope.launch(Dispatchers.IO) { AppIcon.sync(applicationContext) }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIncomingSharedIntent(intent)
    }

    private fun handleIncomingSharedIntent(intent: Intent?) {
        if (intent == null) return
        when (intent.action) {
            DownloadForegroundService.ACTION_CONFIRM_CANCEL -> {
                val ids = (intent.getStringArrayListExtra(DownloadForegroundService.EXTRA_TASK_IDS)
                    ?: arrayListOf())
                    .ifEmpty {
                        listOfNotNull(
                            intent.getStringExtra(DownloadForegroundService.EXTRA_TASK_ID)
                                ?.takeIf { !it.startsWith("torrent:") }
                        )
                    }
                if (ids.isNotEmpty()) {
                    _pendingCancelRequest.value = NotificationCancelRequest(ids)
                }
                intent.action = null
            }
            Intent.ACTION_VIEW -> {
                val uri = intent.data ?: return
                val uriStr = uri.toString()
                val mime = intent.type.orEmpty()
                when {
                    uri.scheme.equals("magnet", ignoreCase = true) || TorrentFileHelper.isMagnetUri(uriStr) -> {
                        _pendingTorrentRequest.value = IncomingTorrentRequest(magnetOrUrl = uriStr)
                    }
                    mime.equals("application/x-bittorrent", ignoreCase = true) ||
                        uri.scheme.equals("content", ignoreCase = true) ||
                        uri.scheme.equals("file", ignoreCase = true) ||
                        uriStr.endsWith(".torrent", ignoreCase = true) -> {
                        if (uri.scheme.equals("http", true) || uri.scheme.equals("https", true)) {
                            _pendingTorrentRequest.value = IncomingTorrentRequest(magnetOrUrl = uriStr)
                        } else {
                            _pendingTorrentRequest.value = IncomingTorrentRequest(contentUri = uri)
                        }
                    }
                    uri.scheme.equals("http", ignoreCase = true) || uri.scheme.equals("https", ignoreCase = true) -> {
                        if (DefaultBrowser.isEntry(intent.component) && !MdmFileUtils.isDirectDownloadableUrl(uriStr)) {
                            _pendingPage.value = IncomingPage(uriStr)
                        } else {
                            _pendingSharedPreFlight.value = PreFlightRequest(url = uriStr)
                        }
                    }
                }
            }
            ACTION_OPEN_PAGE -> {
                val page = intent.dataString?.takeIf { it.startsWith("https://", true) || it.startsWith("http://", true) } ?: return
                _pendingPage.value = IncomingPage(page, isFromHomeScreen = true)
            }
            Intent.ACTION_SEND -> {
                if (intent.type == "text/plain") {
                    val sharedText = intent.getStringExtra(Intent.EXTRA_TEXT)
                    val sharedSubject = intent.getStringExtra(Intent.EXTRA_SUBJECT)?.takeIf { it.isNotBlank() }
                    val magnet = TorrentFileHelper.extractMagnetFromText(sharedText)
                    if (!magnet.isNullOrBlank()) {
                        _pendingTorrentRequest.value = IncomingTorrentRequest(magnetOrUrl = magnet)
                        return
                    }
                    val candidateUrl = MdmFileUtils.extractAllHttpUrlsFromText(sharedText).firstOrNull()
                        ?: MdmFileUtils.extractCandidateHttpUrlFromText(sharedText)
                    if (!candidateUrl.isNullOrBlank()) {
                        if (TorrentFileHelper.isTorrentUrl(candidateUrl)) {
                            _pendingTorrentRequest.value = IncomingTorrentRequest(magnetOrUrl = candidateUrl)
                        } else {
                            _pendingSharedPreFlight.value = PreFlightRequest(
                                url = candidateUrl,
                                suggestedName = sharedSubject
                            )
                        }
                    }
                }
            }
        }
    }
}
