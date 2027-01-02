package com.getter.ui.components

import androidx.compose.ui.platform.LocalContext
import android.widget.Toast
import android.net.Uri
import android.content.Intent
import android.os.Build
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.getter.BuildConfig
import com.getter.core.AppUpdateManager
import com.getter.core.AppUpdateRelease
import com.getter.core.AppUpdateState
import com.getter.core.MdmFileUtils
import com.getter.core.SupporterManager.SOURCE_CODE_URL
import com.getter.core.UserPreferencesManager
import com.getter.core.tr
import com.getter.core.trDynamic
import com.getter.ui.screens.SettingsQuickSwitchRow
import kotlin.math.roundToInt

@Composable
internal fun AboutUpdatesSettingsCard(
    autoCheckAppUpdates: Boolean,
    onAutoCheckAppUpdatesChange: (Boolean) -> Unit,
    appUpdateState: AppUpdateState,
    lastAppUpdateCheckAtMs: Long,
    onCheckNow: () -> Unit,
    onOpenUpdateDialog: () -> Unit
) {
    val hasAvailableOrDownload = appUpdateState is AppUpdateState.Available ||
        appUpdateState is AppUpdateState.Downloading ||
        appUpdateState is AppUpdateState.ReadyToInstall

    val lastCheckedLabel = remember(lastAppUpdateCheckAtMs, appUpdateState) {
        when (appUpdateState) {
            is AppUpdateState.Checking -> tr("Contacting update server…")
            is AppUpdateState.UpToDate -> tr("Up to date (v{0})", BuildConfig.VERSION_NAME)
            is AppUpdateState.Available -> tr("Update available: v{0}", appUpdateState.release.versionName)
            is AppUpdateState.Downloading -> tr("Downloading v{0}…", appUpdateState.release.versionName)
            is AppUpdateState.ReadyToInstall -> tr("Downloaded v{0} — ready to install", appUpdateState.release.versionName)
            is AppUpdateState.Error -> trDynamic(appUpdateState.message)
            AppUpdateState.Idle -> {
                if (!AppUpdateManager.isUpdateFeedConfigured()) {
                    tr("Update feed URL not configured in build yet")
                } else if (lastAppUpdateCheckAtMs > 0L) {
                    val fmt = java.text.DateFormat.getDateTimeInstance(
                        java.text.DateFormat.SHORT,
                        java.text.DateFormat.SHORT
                    )
                    tr("Last checked: {0}", fmt.format(java.util.Date(lastAppUpdateCheckAtMs)))
                } else {
                    tr("Never checked yet")
                }
            }
        }
    }

    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = tr("Getter v{0}", BuildConfig.VERSION_NAME),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = tr("Build {0} · {1}", BuildConfig.VERSION_CODE, AppUpdateManager.primaryDeviceAbi()),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = MaterialTheme.colorScheme.primaryContainer
                ) {
                    Text(
                        text = if (BuildConfig.DEBUG) tr("Debug") else tr("Release"),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            SettingsQuickSwitchRow(
                title = tr("Auto-check for updates"),
                subtitle = tr("Check quietly once a day when app opens"),
                checked = autoCheckAppUpdates,
                onCheckedChange = onAutoCheckAppUpdatesChange
            )

            Text(
                text = lastCheckedLabel,
                style = MaterialTheme.typography.bodySmall,
                color = when (appUpdateState) {
                    is AppUpdateState.Error -> MaterialTheme.colorScheme.error
                    is AppUpdateState.Available,
                    is AppUpdateState.ReadyToInstall -> MaterialTheme.colorScheme.primary
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                }
            )

            com.getter.ui.components.AdaptiveButtonRow(
                modifier = Modifier.fillMaxWidth(),
                spacing = 10.dp
            ) {
                FilledTonalButton(
                    onClick = onCheckNow,
                    enabled = appUpdateState !is AppUpdateState.Checking &&
                        appUpdateState !is AppUpdateState.Downloading
                ) {
                    Text(
                        text = if (appUpdateState is AppUpdateState.Checking) tr("Checking…") else tr("Check for Updates"),
                        maxLines = 1,
                        softWrap = false
                    )
                }

                if (hasAvailableOrDownload) {
                    Button(
                        onClick = onOpenUpdateDialog
                    ) {
                        Text(
                            text = if (appUpdateState is AppUpdateState.ReadyToInstall) tr("Install Now") else tr("View Update"),
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            SourceAndLicense()

            val showSupportCard by UserPreferencesManager.showSupportCard.collectAsStateWithLifecycle()
            SettingsQuickSwitchRow(
                title = tr("Show the support card"),
                subtitle = tr("The card about supporting Getter at the top of the settings"),
                checked = showSupportCard,
                onCheckedChange = UserPreferencesManager::setShowSupportCard
            )

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = tr("Open-Source Credits"),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = tr("Getter is built using these open-source libraries:"),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                val credits = remember {
                    listOf(
                        "libtorrent4j" to tr("BitTorrent & magnet engine (MIT)"),
                        "Jetpack Compose, Room & WebKit" to tr("Android UI, storage & browser (Apache-2.0)"),
                        "Kotlin Coroutines" to tr("Concurrency & background work (Apache-2.0)"),
                        "yt-dlp" to tr("Finds videos and qualities on supported sites (Unlicense)"),
                        "youtubedl-android" to tr("Runs yt-dlp and FFmpeg on Android (GPL-3.0)"),
                        "FFmpeg" to tr("Joins video and audio, converts to MP3 (LGPL-2.1+ / GPL)"),
                        "jsoup & SnakeYAML Engine" to tr("Read the pages and site files of added search sources (MIT / Apache-2.0)"),
                        "Mister Download Manager" to tr("Link capture & file types, adapted (GPL-3.0-or-later)"),
                        "Barlow, Chakra Petch, JetBrains Mono, Montserrat, Orbitron, Poppins & Space Grotesk" to tr("App fonts (SIL Open Font License 1.1)")
                    )
                }
                credits.forEach { (name, role) ->
                    Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                        Text(
                            text = name,
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = role,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

/** Where to get the source code, and what Getter's license allows. */
@Composable
private fun SourceAndLicense() {
    val context = LocalContext.current
    fun open(url: String) {
        runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }.onFailure {
            Toast.makeText(context, tr("Unable to open browser"), Toast.LENGTH_SHORT).show()
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = tr("Free and Open Source"),
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface
        )
        Text(
            text = tr("Getter is free software under the GNU General Public License v3.0. You can use, study, change and share it. It comes without any warranty."),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        AdaptiveButtonRow(modifier = Modifier.fillMaxWidth(), spacing = 10.dp) {
            FilledTonalButton(onClick = { open(SOURCE_CODE_URL) }) {
                Text(text = tr("Source Code"), maxLines = 1, softWrap = false)
            }
            FilledTonalButton(onClick = { open("$SOURCE_CODE_URL/blob/main/LICENSE") }) {
                Text(text = tr("License"), maxLines = 1, softWrap = false)
            }
        }
    }
}

@Composable
internal fun AppUpdateDialog(
    updateState: AppUpdateState,
    onDismiss: () -> Unit,
    onStartDownload: (AppUpdateRelease) -> Unit,
    onInstallApk: (java.io.File) -> Unit,
    onOpenInBrowser: (String) -> Unit,
    onSkipRelease: (AppUpdateRelease) -> Unit
) {
    val release = when (updateState) {
        is AppUpdateState.Available -> updateState.release
        is AppUpdateState.Downloading -> updateState.release
        is AppUpdateState.ReadyToInstall -> updateState.release
        is AppUpdateState.Error -> updateState.lastRelease
        else -> null
    } ?: return

    val isDownloading = updateState is AppUpdateState.Downloading
    val isReady = updateState is AppUpdateState.ReadyToInstall
    val isError = updateState is AppUpdateState.Error

    AlertDialog(
        onDismissRequest = { if (!isDownloading && !release.mandatory) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false),
        modifier = Modifier
            .fillMaxWidth(0.92f)
            .widthIn(max = 520.dp),
        icon = {
            Icon(
                imageVector = Icons.Default.SystemUpdate,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
        },
        title = {
            Text(
                text = when {
                    isReady -> tr("Getter v{0} Ready", release.versionName)
                    isDownloading -> tr("Downloading v{0}…", release.versionName)
                    else -> tr("Update Available: v{0}", release.versionName)
                }
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = tr("Installed: v{0} → New: v{1}", BuildConfig.VERSION_NAME, release.versionName),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary
                )

                if (release.changelog.isNotBlank()) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 180.dp)
                    ) {
                        Column(
                            modifier = Modifier
                                .padding(12.dp)
                                .verticalScroll(rememberScrollState())
                        ) {
                            Text(
                                text = release.changelog,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }

                if (updateState is AppUpdateState.Downloading) {
                    val fraction = updateState.progressFraction
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (fraction >= 0f) {
                            LinearProgressIndicator(
                                progress = { fraction },
                                modifier = Modifier.fillMaxWidth()
                            )
                        } else {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        }
                        val dlText = MdmFileUtils.formatByteCount(updateState.downloadedBytes)
                        val totalText = if (updateState.totalBytes > 0L) {
                            MdmFileUtils.formatByteCount(updateState.totalBytes)
                        } else {
                            "…"
                        }
                        val pctText = if (fraction >= 0f) " (${(fraction * 100f).roundToInt()}%)" else ""
                        Text(
                            text = "$dlText / $totalText$pctText",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                if (isReady) {
                    Text(
                        text = tr("APK verified cleanly. Tap Install APK to upgrade Getter (all downloads & settings remain intact)."),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                if (updateState is AppUpdateState.Error) {
                    Text(
                        text = trDynamic(updateState.message),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            when (updateState) {
                is AppUpdateState.ReadyToInstall -> {
                    Button(onClick = { onInstallApk(updateState.apkFile) }) {
                        Text(tr("Install APK"), maxLines = 1, softWrap = false)
                    }
                }
                is AppUpdateState.Downloading -> {
                    Button(onClick = {}, enabled = false) {
                        Text(tr("Downloading…"), maxLines = 1, softWrap = false)
                    }
                }
                else -> {
                    Button(onClick = { onStartDownload(release) }) {
                        Text(if (isError) tr("Retry Download") else tr("Update Now"), maxLines = 1, softWrap = false)
                    }
                }
            }
        },
        dismissButton = {
            if (!isDownloading) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    val fallbackUrl = release.releasePageUrl ?: release.apkUrl
                    if (fallbackUrl.isNotBlank()) {
                        TextButton(onClick = { onOpenInBrowser(fallbackUrl) }) {
                            Text(tr("Browser"), maxLines = 1, softWrap = false)
                        }
                    }
                    if (!release.mandatory) {
                        TextButton(onClick = { onSkipRelease(release) }) {
                            Text(tr("Skip"), maxLines = 1, softWrap = false)
                        }
                        TextButton(onClick = onDismiss) {
                            Text(tr("Later"), maxLines = 1, softWrap = false)
                        }
                    }
                }
            }
        }
    )
}
