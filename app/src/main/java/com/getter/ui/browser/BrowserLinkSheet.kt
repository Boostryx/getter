package com.getter.ui.browser

import android.webkit.WebView
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.getter.browser.BrowserTab
import com.getter.browser.TabManager
import com.getter.core.DownloadManagerCore
import com.getter.core.isVideoLink
import com.getter.core.SystemFileIntegration
import com.getter.core.browserFileName
import com.getter.core.tr
import com.getter.ui.components.AdaptiveButtonRow

/** What to do with a link or image after a long press on a page. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BrowserLinkSheet(
    target: LongPressTarget,
    activeTab: BrowserTab,
    tabManager: TabManager,
    currentWebView: () -> WebView?,
    defaultMobileUa: String,
    onStartDownload: (BrowserDownload) -> Unit,
    onFindVideo: (BrowserDownload) -> Unit,
    saveDataDownload: (runner: WebView, url: String, contentDispositionName: String?, pageUrl: String) -> Unit,
    saveBlobDownload: (
        runnerTabId: String,
        runner: WebView,
        url: String,
        contentDispositionName: String?,
        mimeHint: String?,
        pageUrl: String
    ) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val linkSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val linkUrl = target.linkUrl
    val imageUrl = target.imageUrl
    val imageIsWeb = imageUrl != null && isHttpUrl(imageUrl)

    fun download(url: String) {
        val cookieStr = cookieManagerForTab(activeTab.isIncognito, currentWebView())
            .getCookie(url).orEmpty()
        val mime = guessMimeFromUrl(url)
        val guessedName = browserFileName(url, null, mime)
        val ua = currentWebView()?.settings?.userAgentString ?: defaultMobileUa
        val link = BrowserDownload(url, guessedName, cookieStr, ua, activeTab.url, activeTab.isIncognito)
        // The page of a video isn't a file, so its videos are looked up right away.
        if (DownloadManagerCore.isVideoLink(url)) onFindVideo(link) else onStartDownload(link)
    }

    fun openInNewTab(url: String, incognito: Boolean) {
        tabManager.openTab(
            url = url,
            isIncognito = incognito,
            desktopMode = activeTab.desktopMode,
            selectImmediately = true,
            parentTabId = activeTab.id
        )
    }

    // One tap: straight into the download queue, no Pre-Flight dialog.
    fun saveImageNow(url: String) {
        val runner = currentWebView()
        when {
            url.startsWith("data:", ignoreCase = true) -> runner?.let { saveDataDownload(it, url, null, activeTab.url) }
            url.startsWith("blob:", ignoreCase = true) -> runner?.let {
                saveBlobDownload(activeTab.id, it, url, null, null, activeTab.url)
            }
            else -> {
                val cookieStr = cookieManagerForTab(activeTab.isIncognito, runner).getCookie(url)
                val ua = runner?.settings?.userAgentString ?: defaultMobileUa
                val started = runCatching {
                    DownloadManagerCore.enqueueDownload(
                        url = url,
                        customTitle = null,
                        cookies = cookieStr?.ifBlank { null },
                        userAgent = ua,
                        refererUrl = activeTab.url.takeIf { isHttpUrl(it) },
                        context = context
                    )
                }.isSuccess
                Toast.makeText(
                    context,
                    if (started) tr("Saving image…") else tr("Couldn't save this image"),
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = linkSheetState
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 10.dp)
        ) {
            if (linkUrl != null) {
                Text(
                    text = parseHostName(linkUrl).ifBlank { tr("Link Actions") },
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = linkUrl,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(4.dp))
                // Side by side when both labels fit, otherwise one above the other: never cut off.
                AdaptiveButtonRow(modifier = Modifier.fillMaxWidth()) {
                    FilledTonalButton(
                        onClick = {
                            onDismiss()
                            openInNewTab(linkUrl, incognito = activeTab.isIncognito)
                        },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)
                    ) {
                        Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(tr("New Tab"), maxLines = 1, softWrap = false)
                    }
                    OutlinedButton(
                        onClick = {
                            onDismiss()
                            openInNewTab(linkUrl, incognito = true)
                        },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)
                    ) {
                        Icon(Icons.Default.VisibilityOff, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(tr("Incognito"), maxLines = 1, softWrap = false)
                    }
                }
                Button(
                    onClick = {
                        onDismiss()
                        download(linkUrl)
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(tr("Download with Getter"), maxLines = 1, softWrap = false)
                }
                // Side by side when both labels fit, otherwise one above the other: never cut off.
                AdaptiveButtonRow(modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = {
                            onDismiss()
                            SystemFileIntegration.copyToClipboard(context, tr("Link"), linkUrl)
                        },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)
                    ) {
                        Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(tr("Copy Link"), maxLines = 1, softWrap = false)
                    }
                    OutlinedButton(
                        onClick = {
                            onDismiss()
                            SystemFileIntegration.shareWebUrl(context, "", linkUrl)
                        },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)
                    ) {
                        Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(tr("Share"), maxLines = 1, softWrap = false)
                    }
                }
            }

            if (linkUrl != null && imageUrl != null) {
                HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))
            }

            if (imageUrl != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.Image,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = tr("Image"),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                if (imageIsWeb) {
                    Text(
                        text = imageUrl,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
                Button(
                    onClick = {
                        onDismiss()
                        saveImageNow(imageUrl)
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(tr("Save Image"), maxLines = 1, softWrap = false)
                }
                if (imageIsWeb) {
                    AdaptiveButtonRow(modifier = Modifier.fillMaxWidth()) {
                        FilledTonalButton(
                            onClick = {
                                onDismiss()
                                openInNewTab(imageUrl, incognito = activeTab.isIncognito)
                            },
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)
                        ) {
                            Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(tr("Open Image"), maxLines = 1, softWrap = false)
                        }
                        OutlinedButton(
                            onClick = {
                                onDismiss()
                                SystemFileIntegration.copyToClipboard(context, tr("Image URL"), imageUrl)
                            },
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)
                        ) {
                            Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(tr("Copy Image URL"), maxLines = 1, softWrap = false)
                        }
                    }
                    OutlinedButton(
                        onClick = {
                            onDismiss()
                            download(imageUrl)
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(tr("Download with Getter"), maxLines = 1, softWrap = false)
                    }
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
        }
    }
}
