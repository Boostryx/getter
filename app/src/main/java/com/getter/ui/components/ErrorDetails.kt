package com.getter.ui.components

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.getter.core.DownloadProblem
import com.getter.core.DownloadStatus
import com.getter.core.DownloadTask
import com.getter.core.ErrorNotices
import com.getter.core.FailureLog
import com.getter.core.SystemFileIntegration
import com.getter.core.isPartMissing
import com.getter.core.isRefused
import com.getter.core.loginSite
import com.getter.core.tr
import com.getter.core.trDynamic
import com.getter.torrent.TorrentTask

/** A problem as it is shown. [reason] and [advice] are in the user's language, [report] is for the developer. */
internal class ShownProblem(val title: String, val reason: String, val advice: String?, val report: () -> String)

private class ProblemAction(val label: String, val run: () -> Unit)

/** The short text about a problem on a card. A tap shows all of it. */
@Composable
internal fun ProblemText(text: String, maxLines: Int, isEnabled: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .clickable(enabled = isEnabled, onClickLabel = tr("Error details"), onClick = onClick)
            .padding(vertical = 4.dp)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
            maxLines = maxLines,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false)
        )
        Spacer(Modifier.width(6.dp))
        Icon(Icons.Outlined.Info, contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(16.dp))
    }
}

@Composable
internal fun DownloadProblemText(task: DownloadTask, text: String, maxLines: Int, isEnabled: Boolean, onRetry: () -> Unit, onRefresh: () -> Unit) {
    var isOpen by rememberSaveable(task.id) { mutableStateOf(false) }
    ProblemText(text, maxLines, isEnabled, onClick = { isOpen = true })
    if (isOpen) DownloadProblemWindow(task, onRetry, onRefresh, onDismiss = { isOpen = false })
}

@Composable
private fun DownloadProblemWindow(task: DownloadTask, onRetry: () -> Unit, onRefresh: () -> Unit, onDismiss: () -> Unit) {
    val action = when {
        isPartMissing(task) -> null
        task.loginSite != null -> ProblemAction(tr("Sign in"), onRefresh)
        task.isRefused -> ProblemAction(tr("Open page"), onRefresh)
        task.status == DownloadStatus.NEEDS_REFRESH -> ProblemAction(tr("Refresh Address"), onRefresh)
        task.status == DownloadStatus.FAILED -> ProblemAction(tr("Retry"), onRetry)
        else -> null
    }
    ProblemWindow(problemOf(task), action, onDismiss)
}

internal fun refusedText(task: DownloadTask): String = trDynamic(DownloadProblem.reasonOf(task.errorCode ?: 403))

@Composable
private fun problemOf(task: DownloadTask): ShownProblem {
    val context = LocalContext.current
    val said = task.errorMessage.orEmpty()
    val isExpired = task.status == DownloadStatus.NEEDS_REFRESH
    return ShownProblem(
        title = when {
            task.loginSite != null -> tr("Login needed")
            isExpired && !task.isRefused -> tr("Download link expired")
            else -> tr("Download failed")
        },
        reason = if (task.isRefused) refusedText(task) else trDynamic(said).ifBlank { tr("Download failed") },
        advice = when {
            task.loginSite != null || task.isRefused -> null
            isExpired -> tr("Links like this only work for a while. Getter opens the page again to get a new one.")
            else -> DownloadProblem.adviceFor(said)?.let { trDynamic(it) }
        },
        report = { FailureLog.reportOf(context, task, said) }
    )
}

/** The same on the page with all details of a download, with everything visible at once. */
@Composable
internal fun DownloadProblemCard(task: DownloadTask, onRetry: () -> Unit, onRefresh: () -> Unit) {
    var isOpen by rememberSaveable(task.id) { mutableStateOf(false) }
    val problem = problemOf(task)
    Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 4.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(problem.reason, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
            problem.advice?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            TextButton(onClick = { isOpen = true }, modifier = Modifier.align(Alignment.End)) { Text(tr("Error details"), maxLines = 1) }
        }
    }
    if (isOpen) DownloadProblemWindow(task, onRetry, onRefresh, onDismiss = { isOpen = false })
}

@Composable
internal fun TorrentProblemText(task: TorrentTask, maxLines: Int, isEnabled: Boolean, onRetry: () -> Unit) {
    var isOpen by rememberSaveable(task.infoHash) { mutableStateOf(false) }
    val said = task.errorMessage.orEmpty()
    ProblemText(trDynamic(said), maxLines, isEnabled, onClick = { isOpen = true })
    if (isOpen) {
        ProblemWindow(
            ShownProblem(tr("Torrent error"), trDynamic(said), DownloadProblem.adviceFor(said)?.let { trDynamic(it) }) { FailureLog.report(said, about = "torrent") },
            ProblemAction(tr("Retry"), onRetry),
            onDismiss = { isOpen = false }
        )
    }
}

/** For messages that don't fit into the short ones at the bottom of the screen. */
@Composable
internal fun ErrorNoticeWindow() {
    val message = ErrorNotices.opened.collectAsStateWithLifecycle().value ?: return
    ProblemWindow(ShownProblem(tr("Something went wrong"), message, advice = null) { FailureLog.report(message) }, action = null, onDismiss = ErrorNotices::close)
}

@Composable
private fun ProblemWindow(problem: ShownProblem, action: ProblemAction?, onDismiss: () -> Unit) {
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
        modifier = Modifier.fillMaxWidth(0.92f).widthIn(max = 520.dp),
        icon = { Icon(Icons.Filled.WarningAmber, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
        title = { Text(problem.title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()).animateContentSize(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                SelectionContainer {
                    Text(problem.reason, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
                }
                problem.advice?.let { advice ->
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(tr("What you can do"), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                        Text(advice, style = MaterialTheme.typography.bodyMedium)
                    }
                }
                TechnicalDetails(problem.report)
            }
        },
        confirmButton = {
            if (action == null) {
                TextButton(onClick = onDismiss) { Text(tr("Close"), maxLines = 1) }
            } else {
                Button(onClick = {
                    onDismiss()
                    action.run()
                }) { Text(action.label, maxLines = 1) }
            }
        },
        dismissButton = {
            Row {
                TextButton(onClick = { SystemFileIntegration.copyToClipboard(context, tr("Error details"), problem.report()) }) {
                    Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(tr("Copy"), maxLines = 1)
                }
                if (action != null) TextButton(onClick = onDismiss) { Text(tr("Close"), maxLines = 1) }
            }
        }
    )
}

/** Exactly what "Copy" copies, so nobody has to guess what they send. */
@Composable
private fun TechnicalDetails(report: () -> String) {
    var isOpen by rememberSaveable { mutableStateOf(false) }
    Column {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable { isOpen = !isOpen }.heightIn(min = 40.dp)
        ) {
            Text(
                tr("Technical details"),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f)
            )
            Icon(if (isOpen) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (isOpen) {
            val text = remember { report() }
            SelectionContainer {
                Text(
                    text,
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Normal),
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest).padding(12.dp)
                )
            }
        }
    }
}
