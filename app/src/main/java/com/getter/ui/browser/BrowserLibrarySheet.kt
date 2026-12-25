package com.getter.ui.browser

import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.getter.browser.BrowserBookmark
import com.getter.browser.BrowserHistoryEntry
import com.getter.browser.BrowserTab
import com.getter.browser.TabManager
import com.getter.core.SystemFileIntegration
import com.getter.core.tr
import com.getter.ui.components.AutoFitText
import com.getter.ui.components.menuMaxHeight
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** History (tab 0) and bookmarks (tab 1). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BrowserLibrarySheet(
    tabManager: TabManager,
    activeTab: BrowserTab,
    historyEntries: List<BrowserHistoryEntry>,
    bookmarkEntries: List<BrowserBookmark>,
    initialTab: Int,
    onOpenUrl: (String) -> Unit,
    // The id is null for a new bookmark.
    onEditBookmark: (id: String?, title: String, url: String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val historySheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var selectedLibraryTab by remember(initialTab) { mutableIntStateOf(initialTab) }
    var libraryQuery by remember { mutableStateOf("") }
    val cleanQuery = libraryQuery.trim().lowercase(Locale.ROOT)
    val filteredHistory = remember(historyEntries, cleanQuery) {
        if (cleanQuery.isEmpty()) historyEntries
        else historyEntries.filter {
            it.title.lowercase(Locale.ROOT).contains(cleanQuery) ||
                it.url.lowercase(Locale.ROOT).contains(cleanQuery)
        }
    }
    val filteredBookmarks = remember(bookmarkEntries, cleanQuery) {
        if (cleanQuery.isEmpty()) bookmarkEntries
        else bookmarkEntries.filter {
            it.title.lowercase(Locale.ROOT).contains(cleanQuery) ||
                it.url.lowercase(Locale.ROOT).contains(cleanQuery)
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = historySheetState
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = if (selectedLibraryTab == 1) tr("Bookmarks") else tr("History"),
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.weight(1f)
                )
                if (selectedLibraryTab == 0 && historyEntries.isNotEmpty()) {
                    FilledTonalButton(onClick = { tabManager.clearHistory() }) {
                        Icon(Icons.Default.DeleteSweep, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(tr("Clear"), maxLines = 1, softWrap = false)
                    }
                } else if (selectedLibraryTab == 1) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton(
                            onClick = {
                                onEditBookmark(
                                    null,
                                    if (BrowserTab.isNewTabUrl(activeTab.url)) "" else activeTab.title,
                                    if (BrowserTab.isNewTabUrl(activeTab.url)) "" else activeTab.url
                                )
                            }
                        ) {
                            Icon(Icons.Default.BookmarkAdd, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(5.dp))
                            Text(tr("Add"), maxLines = 1, softWrap = false)
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            TabRow(selectedTabIndex = selectedLibraryTab) {
                Tab(
                    selected = selectedLibraryTab == 0,
                    onClick = { selectedLibraryTab = 0 },
                    text = { AutoFitText(tr("History ({0})", historyEntries.size)) }
                )
                Tab(
                    selected = selectedLibraryTab == 1,
                    onClick = { selectedLibraryTab = 1 },
                    text = { AutoFitText(tr("Bookmarks ({0})", bookmarkEntries.size)) }
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            OutlinedTextField(
                value = libraryQuery,
                onValueChange = { libraryQuery = it },
                placeholder = {
                    Text(if (selectedLibraryTab == 1) tr("Search bookmarks…") else tr("Search history…"))
                },
                leadingIcon = {
                    Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(18.dp))
                },
                trailingIcon = {
                    if (libraryQuery.isNotEmpty()) {
                        IconButton(onClick = { libraryQuery = "" }) {
                            Icon(Icons.Default.Clear, contentDescription = tr("Clear search"), modifier = Modifier.size(18.dp))
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(modifier = Modifier.height(10.dp))

            if (selectedLibraryTab == 0) {
                if (filteredHistory.isEmpty()) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 36.dp)
                    ) {
                        Text(
                            text = if (historyEntries.isEmpty()) tr("No browsing history yet") else tr("No matching pages found"),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    val dateFormat = remember { SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()) }
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(bottom = 24.dp),
                        modifier = Modifier.heightIn(max = 420.dp)
                    ) {
                        items(filteredHistory, key = { it.id }) { entry ->
                            Card(
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        onDismiss()
                                        onOpenUrl(entry.url)
                                    }
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp)
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = entry.title,
                                            style = MaterialTheme.typography.titleSmall,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = entry.url,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = dateFormat.format(Date(entry.visitedAt)),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                    IconButton(
                                        onClick = { tabManager.removeHistoryEntry(entry.id) },
                                        modifier = Modifier.size(32.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Delete,
                                            contentDescription = tr("Remove"),
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                if (filteredBookmarks.isEmpty()) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 32.dp)
                    ) {
                        Text(
                            text = if (bookmarkEntries.isEmpty()) {
                                tr("No bookmarks yet. Tap Add or Menu → Bookmark Page to save favorite sites.")
                            } else {
                                tr("No bookmarks match \"{0}\"", libraryQuery)
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                        if (bookmarkEntries.isEmpty()) {
                            FilledTonalButton(
                                onClick = {
                                    onEditBookmark(
                                        null,
                                        if (BrowserTab.isNewTabUrl(activeTab.url)) "" else activeTab.title,
                                        if (BrowserTab.isNewTabUrl(activeTab.url)) "" else activeTab.url
                                    )
                                }
                            ) {
                                Icon(Icons.Default.BookmarkAdd, contentDescription = null, modifier = Modifier.size(17.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(tr("Add First Bookmark"), maxLines = 1, softWrap = false)
                            }
                        }
                    }
                } else {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(bottom = 24.dp),
                        modifier = Modifier.heightIn(max = 420.dp)
                    ) {
                        items(filteredBookmarks, key = { it.id }) { bm ->
                            var itemMenuOpen by remember { mutableStateOf(false) }
                            Card(
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        onDismiss()
                                        onOpenUrl(bm.url)
                                    }
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 10.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Bookmark,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = bm.title,
                                            style = MaterialTheme.typography.titleSmall,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = bm.url,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    IconButton(
                                        onClick = {
                                            onEditBookmark(bm.id, bm.title, bm.url)
                                        },
                                        modifier = Modifier.size(32.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Edit,
                                            contentDescription = tr("Edit Bookmark"),
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                    Box {
                                        IconButton(
                                            onClick = { itemMenuOpen = true },
                                            modifier = Modifier.size(32.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.MoreVert,
                                                contentDescription = tr("Bookmark Options"),
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.size(17.dp)
                                            )
                                        }
                                        DropdownMenu(
                                            modifier = Modifier.heightIn(max = menuMaxHeight()),
                                            expanded = itemMenuOpen,
                                            onDismissRequest = { itemMenuOpen = false }
                                        ) {
                                            DropdownMenuItem(
                                                text = { Text(tr("Open in New Tab")) },
                                                leadingIcon = { Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null) },
                                                onClick = {
                                                    itemMenuOpen = false
                                                    onDismiss()
                                                    tabManager.openTab(url = bm.url, isIncognito = activeTab.isIncognito)
                                                }
                                            )
                                            DropdownMenuItem(
                                                text = { Text(tr("Copy URL")) },
                                                leadingIcon = { Icon(Icons.Default.ContentCopy, contentDescription = null) },
                                                onClick = {
                                                    itemMenuOpen = false
                                                    SystemFileIntegration.copyToClipboard(context, tr("Bookmark link"), bm.url)
                                                }
                                            )
                                            DropdownMenuItem(
                                                text = { Text(tr("Share")) },
                                                leadingIcon = { Icon(Icons.Default.Share, contentDescription = null) },
                                                onClick = {
                                                    itemMenuOpen = false
                                                    SystemFileIntegration.shareWebUrl(context, bm.title, bm.url)
                                                }
                                            )
                                            DropdownMenuItem(
                                                text = { Text(tr("Remove")) },
                                                leadingIcon = { Icon(Icons.Default.Delete, contentDescription = null) },
                                                onClick = {
                                                    itemMenuOpen = false
                                                    tabManager.removeBookmarkById(bm.id)
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Adds a bookmark, or edits the one with [bookmarkId]. */
@Composable
internal fun BookmarkEditorDialog(
    tabManager: TabManager,
    bookmarkId: String?,
    title: String,
    onTitleChange: (String) -> Unit,
    url: String,
    onUrlChange: (String) -> Unit,
    error: String?,
    onErrorChange: (String?) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val isEditing = bookmarkId != null
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (isEditing) tr("Edit Bookmark") else tr("Add Bookmark")) },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.verticalScroll(rememberScrollState())
            ) {
                OutlinedTextField(
                    value = title,
                    onValueChange = onTitleChange,
                    label = { Text(tr("Name")) },
                    placeholder = { Text(tr("e.g. Favorite Site")) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = url,
                    onValueChange = {
                        onUrlChange(it)
                        onErrorChange(null)
                    },
                    label = { Text(tr("Web Address (URL)")) },
                    placeholder = { Text("https://example.com") },
                    isError = error != null,
                    supportingText = error?.let { err -> { Text(err) } },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val saved = if (bookmarkId != null) {
                        tabManager.updateBookmark(bookmarkId, title, url)
                    } else {
                        tabManager.addBookmark(title, url)
                    }
                    if (saved) {
                        onDismiss()
                        Toast.makeText(
                            context,
                            if (isEditing) tr("Bookmark updated") else tr("Saved to Bookmarks"),
                            Toast.LENGTH_SHORT
                        ).show()
                    } else {
                        onErrorChange(tr("Enter a valid website address (e.g. https://example.com)"))
                    }
                }
            ) {
                Text(if (isEditing) tr("Save") else tr("Add"), maxLines = 1, softWrap = false)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(tr("Cancel"), maxLines = 1, softWrap = false)
            }
        }
    )
}
