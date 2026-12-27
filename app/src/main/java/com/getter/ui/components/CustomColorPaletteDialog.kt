package com.getter.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.getter.core.tr
import com.getter.ui.theme.parseHexColor

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CustomColorPaletteDialog(
    initialHex: String,
    initialIsDark: Boolean,
    onDismiss: () -> Unit,
    onApply: (hex: String, isDark: Boolean) -> Unit,
    /** Off when the colour is for a theme that has to be light or dark. */
    canChooseBrightness: Boolean = true
) {
    var selectedHex by remember { mutableStateOf(initialHex.uppercase()) }
    var isDark by remember { mutableStateOf(initialIsDark) }
    var hexInputText by remember { mutableStateOf(initialHex.removePrefix("#").uppercase()) }
    var hexError by remember { mutableStateOf(false) }

    val presetColors = remember {
        listOf(
            "#00E5FF",
            "#8B5CF6",
            "#EC4899",
            "#F97316",
            "#10B981",
            "#F59E0B",
            "#0284C7",
            "#84CC16",
            "#EF4444",
            "#AB47BC",
            "#6366F1",
            "#14B8A6",
            "#F43F5E",
            "#EAB308",
            "#06B6D4",
            "#D946EF"
        )
    }

    val previewColor = remember(selectedHex) { parseHexColor(selectedHex) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Palette,
                    contentDescription = null,
                    tint = previewColor
                )
                Text(
                    text = tr("Custom Color Palette"),
                    style = MaterialTheme.typography.titleLarge
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                if (canChooseBrightness) {
                    Text(
                        text = tr("Base Theme Mode"),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = isDark,
                            onClick = { isDark = true },
                            label = { Text(tr("Dark (OLED)")) },
                            leadingIcon = if (isDark) {
                                { Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
                            } else null,
                            modifier = Modifier.weight(1f)
                        )
                        FilterChip(
                            selected = !isDark,
                            onClick = { isDark = false },
                            label = { Text(tr("Light")) },
                            leadingIcon = if (!isDark) {
                                { Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
                            } else null,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                Text(
                    text = tr("Preset Accents"),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    presetColors.forEach { hex ->
                        val color = parseHexColor(hex)
                        val isCurrent = selectedHex.equals(hex, ignoreCase = true)
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(color)
                                .border(
                                    width = if (isCurrent) 2.5.dp else 1.dp,
                                    color = if (isCurrent) Color.White else Color.Transparent,
                                    shape = CircleShape
                                )
                                .clickable {
                                    selectedHex = hex.uppercase()
                                    hexInputText = hex.removePrefix("#").uppercase()
                                    hexError = false
                                }
                        ) {
                            if (isCurrent) {
                                Icon(
                                    imageVector = Icons.Default.Check,
                                    contentDescription = tr("Selected"),
                                    tint = Color.White,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }

                Text(
                    text = tr("Custom Hex Color"),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    OutlinedTextField(
                        value = hexInputText,
                        onValueChange = { input ->
                            val filtered = input.filter { it.isLetterOrDigit() }.take(6).uppercase()
                            hexInputText = filtered
                            if (filtered.length == 6) {
                                selectedHex = "#$filtered"
                                hexError = false
                            } else {
                                hexError = filtered.isNotEmpty() && filtered.length < 6
                            }
                        },
                        label = { Text(tr("Hex Code")) },
                        prefix = { Text("#") },
                        isError = hexError,
                        supportingText = if (hexError) {
                            { Text(tr("Enter a 6-digit hex code (e.g. 00E5FF)")) }
                        } else null,
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(previewColor)
                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(12.dp))
                    )
                }

                Text(
                    text = tr("Live Theme Preview"),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (isDark) Color(0xFF10151C) else Color(0xFFF1F5F9),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = tr("Sample Card"),
                                style = MaterialTheme.typography.titleMedium,
                                color = if (isDark) Color(0xFFF0F6FC) else Color(0xFF0F172A)
                            )
                            Surface(
                                shape = CircleShape,
                                color = previewColor.copy(alpha = 0.2f)
                            ) {
                                Text(
                                    text = tr("Active"),
                                    color = previewColor,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                        }
                        Button(
                            onClick = {},
                            colors = ButtonDefaults.buttonColors(
                                containerColor = previewColor,
                                contentColor = Color.White
                            ),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(tr("Primary Button Preview"))
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val finalHex = if (selectedHex.startsWith("#")) selectedHex else "#$selectedHex"
                    onApply(finalHex, isDark)
                    onDismiss()
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = previewColor,
                    contentColor = Color.White
                )
            ) {
                Text(tr("Apply Palette"))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(tr("Cancel"))
            }
        }
    )
}
