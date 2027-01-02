package com.getter.ui.browser

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.getter.browser.FilterListProblem
import com.getter.browser.FilterListState
import com.getter.browser.FilterLists
import com.getter.core.UserPreferencesManager
import com.getter.core.tr
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** For a site that a strong list breaks. Only there while such a list is on. */
@Composable
internal fun GentleSiteSwitch(host: String, save: Boolean, onChanged: () -> Unit) {
    val items by FilterLists.items.collectAsStateWithLifecycle()
    val gentleHosts by UserPreferencesManager.browserGentleHosts.collectAsStateWithLifecycle()
    val strong = items.filter { it.isOn && !it.list.isGentle }
    if (strong.isEmpty()) return
    val isGentle = isHostWhitelisted(host, gentleHosts)
    val haptic = LocalHapticFeedback.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 14.dp)
            .toggleable(value = isGentle, role = Role.Switch) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                UserPreferencesManager.setHostGentle(host, it, save)
                onChanged()
            }
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(tr("Site or download not working?"), style = MaterialTheme.typography.titleSmall)
            Text(
                text = tr("Turns off {0} on this site. Pop-ups and common ads stay blocked.", strong.joinToString(", ") { it.list.name }),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(checked = isGentle, onCheckedChange = null)
    }
}

/** In the shield window: which filter lists are on. Opens the lists. */
@Composable
internal fun FilterListsCard() {
    val items by FilterLists.items.collectAsStateWithLifecycle()
    var isOpen by rememberSaveable { mutableStateOf(false) }
    val on = items.filter { it.isOn }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .clickable { isOpen = true }
                .padding(horizontal = 14.dp, vertical = 12.dp)
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(tr("Ad & Tracker Filter Lists"), style = MaterialTheme.typography.titleSmall)
                Text(
                    text = if (on.isEmpty()) tr("Built-in rules active") else on.joinToString(", ") { it.list.name },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (on.any { it.isUpdating }) {
                CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
            } else {
                Icon(
                    Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
    if (isOpen) FilterListsSheet(items, onDismiss = { isOpen = false })
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FilterListsSheet(items: List<FilterListState>, onDismiss: () -> Unit) {
    var isAdding by rememberSaveable { mutableStateOf(false) }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 24.dp, vertical = 12.dp)
        ) {
            Text(tr("Ad & Tracker Filter Lists"), style = MaterialTheme.typography.titleLarge)
            Text(
                text = tr("Getter's own rules are always on. Lists add many more domains; each one is a download of about 1 to 2 MB and stays up to date by itself on Wi-Fi."),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp, bottom = 8.dp)
            )
            items.filter { !it.list.isAdded }.forEach { ListRow(it) }
            val added = items.filter { it.list.isAdded }
            if (added.isNotEmpty()) {
                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                Text(tr("Your lists"), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                added.forEach { ListRow(it) }
            }
            OutlinedButton(
                onClick = { isAdding = true },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp)
            ) {
                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Text(tr("Add your own list"), modifier = Modifier.padding(start = 8.dp))
            }
            if (items.any { it.isOn }) {
                OutlinedButton(
                    onClick = { FilterLists.updateAll() },
                    enabled = items.none { it.isUpdating },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text(tr("Update Filters"), modifier = Modifier.padding(start = 8.dp))
                }
            }
        }
    }
    if (isAdding) AddListDialog(onDismiss = { isAdding = false })
}

@Composable
private fun ListRow(item: FilterListState) {
    val list = item.list
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(value = item.isOn, role = Role.Switch) { FilterLists.setOn(list.id, it) }
            .padding(vertical = 8.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(list.name, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (!list.isAdded) {
                Text(tr(list.about), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (item.isOn) {
                Text(
                    text = status(item),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (item.problem != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                )
            }
        }
        if (list.isAdded) {
            IconButton(onClick = { FilterLists.remove(list.id) }) {
                Icon(Icons.Default.Delete, contentDescription = tr("Remove"), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        // The same width in both cases, so the text doesn't move.
        Box(contentAlignment = Alignment.Center, modifier = Modifier.widthIn(min = 52.dp)) {
            if (item.isUpdating) {
                CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(22.dp))
            } else {
                Switch(checked = item.isOn, onCheckedChange = null)
            }
        }
    }
}

private fun status(item: FilterListState): String = when {
    item.isUpdating -> tr("Updating…")
    item.problem == FilterListProblem.NO_CONNECTION -> tr("Couldn't download this list. Check your connection and try again.")
    item.problem == FilterListProblem.WEB_PAGE -> tr("This link opens a web page. Copy the link of the list's text file instead, often called \"Raw\".")
    item.problem == FilterListProblem.NO_DOMAINS -> tr("Getter found no domains to block in this file.")
    item.updatedAt == 0L -> tr("Not downloaded yet")
    else -> tr(
        "{0} domains · {1}",
        NumberFormat.getIntegerInstance().format(item.domains),
        tr("Updated {0}", SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()).format(Date(item.updatedAt)))
    )
}

@Composable
private fun AddListDialog(onDismiss: () -> Unit) {
    var link by rememberSaveable { mutableStateOf("") }
    var isWrong by rememberSaveable { mutableStateOf(false) }
    val add = { if (FilterLists.add(link)) onDismiss() else isWrong = true }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("Add your own list")) },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.verticalScroll(rememberScrollState())
            ) {
                Text(
                    tr("Paste the link to a filter list, for example one from HaGeZi. Domain lists, hosts files and AdGuard lists work. Getter blocks whole domains and skips rules that only hide parts of a page."),
                    style = MaterialTheme.typography.bodyMedium
                )
                OutlinedTextField(
                    value = link,
                    onValueChange = {
                        link = it
                        isWrong = false
                    },
                    label = { Text(tr("Link to the list")) },
                    isError = isWrong,
                    supportingText = if (isWrong) {
                        { Text(tr("This isn't a web address")) }
                    } else null,
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        autoCorrectEnabled = false,
                        keyboardType = KeyboardType.Uri,
                        imeAction = ImeAction.Done
                    ),
                    keyboardActions = KeyboardActions(onDone = { add() }),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = { Button(onClick = add, enabled = link.isNotBlank()) { Text(tr("Add")) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Cancel")) } }
    )
}
