package com.getter.ui.browser

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.getter.core.tr
import com.getter.search.added.SourceChecker

// Copy / Share / Edit for the page's address, and Paste & Go when the clipboard holds one.
@Composable
internal fun OmniboxQuickActions(
    pageUrl: String?,
    showPasteAndGo: Boolean,
    onCopy: (String) -> Unit,
    onShare: (String) -> Unit,
    onEdit: (String) -> Unit,
    onPasteAndGo: () -> Unit
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 12.dp, vertical = 4.dp)
    ) {
        if (showPasteAndGo) {
            AssistChip(
                onClick = onPasteAndGo,
                label = { Text(tr("Paste & Go"), maxLines = 1) },
                leadingIcon = { Icon(Icons.Default.ContentPaste, contentDescription = null, modifier = Modifier.size(16.dp)) },
                colors = AssistChipDefaults.assistChipColors(
                    containerColor = MaterialTheme.colorScheme.secondaryContainer
                )
            )
        }
        if (pageUrl != null) {
            AssistChip(
                onClick = { onCopy(pageUrl) },
                label = { Text(tr("Copy URL"), maxLines = 1) },
                leadingIcon = { Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp)) }
            )
            AssistChip(
                onClick = { onShare(pageUrl) },
                label = { Text(tr("Share URL"), maxLines = 1) },
                leadingIcon = { Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp)) }
            )
            AssistChip(
                onClick = { onEdit(pageUrl) },
                label = { Text(tr("Edit URL"), maxLines = 1) },
                leadingIcon = { Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(16.dp)) }
            )
        }
    }
}

@Composable
internal fun BlockedOpenPill(
    notice: BlockedOpenNotice?,
    onAllow: (BlockedOpenNotice) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    // Keeps the last notice on screen while the exit animation runs.
    var shown by remember { mutableStateOf(notice) }
    if (notice != null) shown = notice
    AnimatedVisibility(
        visible = notice != null,
        enter = fadeIn() + slideInVertically(initialOffsetY = { it / 2 }),
        exit = fadeOut() + slideOutVertically(targetOffsetY = { it / 2 }),
        modifier = modifier
    ) {
        val current = shown ?: return@AnimatedVisibility
        val host = parseHostName(current.url)
        // Follows the selected app theme (surface, outline and accent), like Getter's other cards.
        val colors = MaterialTheme.colorScheme
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = colors.surfaceContainerHighest,
            contentColor = colors.onSurface,
            border = BorderStroke(1.dp, colors.outline),
            shadowElevation = 6.dp,
            modifier = Modifier.widthIn(max = 480.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(start = 14.dp, end = 4.dp, top = 4.dp, bottom = 4.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Security,
                    contentDescription = null,
                    tint = colors.primary,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f, fill = false)) {
                    Text(
                        text = if (current.kind == BlockedOpenKind.NAVIGATION) tr("Link blocked") else tr("Popup blocked"),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (host.isNotBlank()) {
                        Text(
                            text = host,
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Spacer(modifier = Modifier.width(4.dp))
                TextButton(
                    onClick = { onAllow(current) },
                    colors = ButtonDefaults.textButtonColors(contentColor = colors.primary),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp)
                ) {
                    Text(tr("Allow once"), maxLines = 1, softWrap = false, fontWeight = FontWeight.SemiBold)
                }
                IconButton(onClick = onDismiss, modifier = Modifier.size(36.dp)) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = tr("Dismiss"),
                        tint = colors.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

/** Helps on Jackett's pages on GitHub: what to do in the folder with all sites, and a button on the page of one. */
@Composable
internal fun AddToSearchHelp(url: String, visible: Boolean, onAdd: () -> Unit, onShowList: () -> Unit, modifier: Modifier = Modifier) {
    var isHidden by rememberSaveable { mutableStateOf(false) }
    Box(contentAlignment = Alignment.BottomCenter, modifier = modifier) {
        AddToSearchButton(visible && SourceChecker.isSiteFileLink(url), onAdd)
        AnimatedVisibility(
            visible = visible && !isHidden && SourceChecker.isSiteFolderLink(url),
            enter = fadeIn() + slideInVertically(initialOffsetY = { it / 2 }),
            exit = fadeOut() + slideOutVertically(targetOffsetY = { it / 2 })
        ) {
            Surface(
                shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh, shadowElevation = 6.dp,
                modifier = Modifier.widthIn(max = 480.dp)
            ) {
                Column(modifier = Modifier.padding(start = 16.dp, top = 6.dp, end = 4.dp, bottom = 6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            tr("Tap a site here, then \"Add to Search\" on its page."), style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = { isHidden = true }) { Icon(Icons.Default.Close, contentDescription = tr("Hide")) }
                    }
                    TextButton(onClick = onShowList, modifier = Modifier.offset(x = (-12).dp)) { Text(tr("Show the easy list instead")) }
                }
            }
        }
    }
}

/** Over the page of a site's file, so that nobody has to copy its link. */
@Composable
private fun AddToSearchButton(visible: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn() + slideInVertically(initialOffsetY = { it / 2 }),
        exit = fadeOut() + slideOutVertically(targetOffsetY = { it / 2 }),
        modifier = modifier
    ) {
        ExtendedFloatingActionButton(
            onClick = onClick,
            // This kind of button is read out by its icon.
            icon = { Icon(Icons.Default.Add, contentDescription = tr("Add to Search")) },
            text = { Text(tr("Add to Search"), maxLines = 1) },
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary
        )
    }
}
