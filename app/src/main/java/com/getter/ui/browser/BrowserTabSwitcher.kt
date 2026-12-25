package com.getter.ui.browser

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxState
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.getter.browser.BrowserTab
import com.getter.core.tr
import com.getter.ui.components.AdaptiveButtonRow
import com.getter.ui.components.AutoFitText

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TabSwitcherOverlay(
    tabs: List<BrowserTab>,
    activeTabId: String,
    thumbnails: Map<String, ImageBitmap>,
    showIncognito: Boolean,
    onShowIncognitoChange: (Boolean) -> Unit,
    onSelectTab: (String) -> Unit,
    onCloseTab: (String) -> Unit,
    onNewTab: (Boolean) -> Unit,
    onCloseAll: (incognitoOnly: Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    val normalTabs = tabs.filterNot { it.isIncognito }
    val incognitoTabs = tabs.filter { it.isIncognito }
    val shownTabs = if (showIncognito) incognitoTabs else normalTabs

    Surface(
        color = MaterialTheme.colorScheme.background,
        modifier = Modifier.fillMaxSize()
    ) {
      BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        // Phones get a compact grid, several cards at once like the tablet layout; a short landscape
        // screen gets wide cards so a whole row fits above the buttons.
        val compactWidth = maxWidth < 600.dp
        val shortHeight = maxHeight < 480.dp
        val outerPadding = if (compactWidth || shortHeight) 12.dp else 16.dp
        val cellMinWidth = when {
            compactWidth -> 132.dp
            shortHeight -> 140.dp
            else -> 160.dp
        }
        val cardSpacing = if (compactWidth || shortHeight) 10.dp else 12.dp
        val thumbnailAspect = when {
            shortHeight -> 1.6f
            compactWidth -> 0.95f
            else -> 0.9f
        }
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))
                .padding(outerPadding)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(if (compactWidth) 8.dp else 12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                SingleChoiceSegmentedButtonRow(modifier = Modifier.weight(1f)) {
                    SegmentedButton(
                        selected = !showIncognito,
                        onClick = { onShowIncognitoChange(false) },
                        shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                        icon = {}
                    ) {
                        AutoFitText(tr("Tabs ({0})", normalTabs.size))
                    }
                    SegmentedButton(
                        selected = showIncognito,
                        onClick = { onShowIncognitoChange(true) },
                        shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                        icon = {}
                    ) {
                        AutoFitText(tr("Incognito ({0})", incognitoTabs.size))
                    }
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Default.Close, contentDescription = tr("Close"))
                }
            }

            Spacer(modifier = Modifier.height(if (shortHeight) 8.dp else 12.dp))

            if (shownTabs.isEmpty()) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            imageVector = if (showIncognito) Icons.Default.VisibilityOff else Icons.Default.Language,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(40.dp)
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = if (showIncognito) tr("No Incognito tabs") else tr("No open tabs"),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                // Opens on the tab being shown, like Chrome, even when it is far down a long grid.
                val gridState = rememberLazyGridState(
                    initialFirstVisibleItemIndex = shownTabs.indexOfFirst { it.id == activeTabId }.coerceAtLeast(0)
                )
                LazyVerticalGrid(
                    state = gridState,
                    columns = GridCells.Adaptive(cellMinWidth),
                    horizontalArrangement = Arrangement.spacedBy(cardSpacing),
                    verticalArrangement = Arrangement.spacedBy(cardSpacing),
                    contentPadding = PaddingValues(bottom = if (shortHeight) 8.dp else 16.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    items(shownTabs, key = { it.id }) { tab ->
                        // Not saveable on purpose: a tab brought back with "Undo" has the same key and
                        // must come back in place, not in its swiped-away position.
                        val density = LocalDensity.current
                        val latestOnCloseTab by rememberUpdatedState(onCloseTab)
                        val dismissState = remember(tab.id) {
                            SwipeToDismissBoxState(
                                initialValue = SwipeToDismissBoxValue.Settled,
                                density = density,
                                confirmValueChange = { value ->
                                    if (value != SwipeToDismissBoxValue.Settled) {
                                        latestOnCloseTab(tab.id)
                                        true
                                    } else {
                                        false
                                    }
                                },
                                positionalThreshold = { distance -> distance * 0.4f }
                            )
                        }
                        SwipeToDismissBox(
                            state = dismissState,
                            backgroundContent = {},
                            modifier = Modifier.animateItem()
                        ) {
                            TabCard(
                                tab = tab,
                                isSelected = tab.id == activeTabId,
                                thumbnail = thumbnails[tab.id],
                                thumbnailAspect = thumbnailAspect,
                                onSelect = { onSelectTab(tab.id) },
                                onClose = { onCloseTab(tab.id) }
                            )
                        }
                    }
                }
            }

            // Side by side when both labels fit, otherwise stacked: long translations are never cut off.
            AdaptiveButtonRow(
                spacing = 10.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Button(
                    onClick = { onNewTab(showIncognito) },
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = if (shortHeight) 6.dp else 10.dp)
                ) {
                    Icon(
                        imageVector = if (showIncognito) Icons.Default.VisibilityOff else Icons.Default.Add,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        if (showIncognito) tr("New Incognito Tab") else tr("New Tab"),
                        maxLines = 1,
                        softWrap = false
                    )
                }

                if (shownTabs.isNotEmpty()) {
                    OutlinedButton(
                        onClick = { onCloseAll(showIncognito) },
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = if (shortHeight) 6.dp else 10.dp)
                    ) {
                        Text(
                            if (showIncognito) tr("Close Incognito Tabs") else tr("Close All"),
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }
        }
      }
    }
}

@Composable
private fun TabCard(
    tab: BrowserTab,
    isSelected: Boolean,
    thumbnail: ImageBitmap?,
    thumbnailAspect: Float,
    onSelect: () -> Unit,
    onClose: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isSelected) {
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
            } else {
                MaterialTheme.colorScheme.surfaceVariant
            }
        ),
        border = BorderStroke(
            width = if (isSelected) 1.5.dp else 1.dp,
            color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onSelect)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 10.dp, end = 2.dp, top = 4.dp, bottom = 2.dp)
            ) {
                if (tab.favicon != null) {
                    Image(
                        bitmap = tab.favicon.asImageBitmap(),
                        contentDescription = null,
                        modifier = Modifier
                            .size(16.dp)
                            .clip(RoundedCornerShape(4.dp))
                    )
                } else {
                    Icon(
                        imageVector = if (tab.isIncognito) Icons.Default.VisibilityOff else Icons.Default.Language,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp)
                    )
                }
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    // Blank pages keep an English placeholder title; show it in the app's language.
                    text = when (tab.title) {
                        "", "New Tab" -> tr("New Tab")
                        "Incognito Tab" -> tr("Incognito Tab")
                        else -> tab.title
                    },
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                IconButton(
                    onClick = onClose,
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = tr("Close Tab"),
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(thumbnailAspect)
                    .padding(horizontal = 6.dp)
                    .padding(bottom = 6.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.surface)
            ) {
                if (thumbnail != null) {
                    Image(
                        bitmap = thumbnail,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        alignment = Alignment.TopCenter,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    // No preview yet: a card with the site's name.
                    Column(
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(10.dp)
                    ) {
                        Icon(
                            imageVector = if (tab.isIncognito) Icons.Default.VisibilityOff else Icons.Default.Language,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.7f),
                            modifier = Modifier.size(28.dp)
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        // One line that shrinks to fit: a site name never breaks mid-word on a small card.
                        AutoFitText(
                            text = if (BrowserTab.isNewTabUrl(tab.url)) {
                                if (tab.isIncognito) tr("Private Start Page") else tr("Start Page")
                            } else {
                                parseHostName(tab.url).removePrefix("www.").ifBlank { tab.url }
                            },
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                            minFontSize = 10.sp,
                            ellipsizeStart = !BrowserTab.isNewTabUrl(tab.url)
                        )
                    }
                }
                if (isSelected || tab.desktopMode) {
                    Surface(
                        color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondaryContainer,
                        shape = RoundedCornerShape(6.dp),
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(6.dp)
                    ) {
                        Text(
                            text = if (isSelected) tr("ACTIVE") else tr("Desktop"),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
            }
        }
    }
}
