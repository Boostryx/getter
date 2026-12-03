package com.getter.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.getter.core.TransferPriority

/** Small "High" / "Low" chip for a download or torrent card. Shows nothing for Normal. */
@Composable
fun PriorityBadge(priority: TransferPriority, modifier: Modifier = Modifier) {
    if (priority == TransferPriority.NORMAL) return
    val isHigh = priority == TransferPriority.HIGH
    Surface(
        color = if (isHigh) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerHighest
        },
        shape = RoundedCornerShape(8.dp),
        modifier = modifier
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp),
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
        ) {
            val tint = if (isHigh) {
                MaterialTheme.colorScheme.onPrimaryContainer
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            }
            Icon(
                imageVector = if (isHigh) Icons.Filled.ArrowUpward else Icons.Filled.ArrowDownward,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(12.dp)
            )
            Text(
                text = priority.label,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = tint,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}

/** Low / Normal / High selector for the details sheets. */
@Composable
fun PrioritySelector(
    current: TransferPriority,
    onChange: (TransferPriority) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = modifier.fillMaxWidth()) {
        Column {
            Text(
                text = "Priority",
                style = MaterialTheme.typography.titleSmall
            )
            Text(
                text = "More or less speed when several run at once",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        val options = listOf(TransferPriority.LOW, TransferPriority.NORMAL, TransferPriority.HIGH)
        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            options.forEachIndexed { index, option ->
                SegmentedButton(
                    selected = current == option,
                    onClick = { if (current != option) onChange(option) },
                    shape = SegmentedButtonDefaults.itemShape(index = index, count = options.size),
                    label = { Text(option.label, maxLines = 1, softWrap = false) }
                )
            }
        }
    }
}

/** Picks a priority for several selected items at once. [current] is pre-selected when they all share it. */
@Composable
fun PriorityPickerDialog(
    itemCount: Int,
    current: TransferPriority?,
    onDismiss: () -> Unit,
    onPick: (TransferPriority) -> Unit
) {
    var choice by remember { mutableStateOf(current ?: TransferPriority.NORMAL) }
    val options = listOf(
        TransferPriority.HIGH to "Gets more speed",
        TransferPriority.NORMAL to "Shares speed equally",
        TransferPriority.LOW to "Gets less speed"
    )
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (itemCount == 1) "Priority" else "Priority for $itemCount items") },
        text = {
            Column(modifier = Modifier.selectableGroup()) {
                options.forEach { (option, hint) ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(role = Role.RadioButton) { choice = option }
                            .padding(vertical = 4.dp)
                    ) {
                        RadioButton(selected = choice == option, onClick = null)
                        Column(modifier = Modifier.padding(start = 12.dp)) {
                            Text(option.label, style = MaterialTheme.typography.bodyLarge)
                            Text(
                                text = hint,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onPick(choice) }) { Text("Set", maxLines = 1, softWrap = false) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel", maxLines = 1, softWrap = false) }
        }
    )
}
