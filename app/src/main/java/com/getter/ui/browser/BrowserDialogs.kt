package com.getter.ui.browser

import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.getter.core.BrowserSearchEngine
import com.getter.core.MdmFileUtils
import com.getter.core.UserPreferencesManager
import com.getter.core.tr

private val TEXT_ZOOM_PRESETS = listOf(75, 90, 100, 115, 130, 150)

@Composable
internal fun BrowserTextZoomDialog(
    textZoom: Int,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("Text Size")) },
        text = {
            Column {
                TEXT_ZOOM_PRESETS.forEach { percent ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .selectable(
                                selected = textZoom == percent,
                                onClick = {
                                    UserPreferencesManager.setBrowserTextZoom(percent)
                                    onDismiss()
                                }
                            )
                            .padding(vertical = 4.dp)
                    ) {
                        RadioButton(selected = textZoom == percent, onClick = null)
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(
                            text = "$percent%",
                            style = MaterialTheme.typography.bodyLarge.copy(
                                fontSize = MaterialTheme.typography.bodyLarge.fontSize * (percent / 100f)
                            )
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(tr("Close")) }
        }
    )
}

@Composable
internal fun SearchEngineDialog(
    searchEngine: BrowserSearchEngine,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("Search Engine")) },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.verticalScroll(rememberScrollState())
            ) {
                BrowserSearchEngine.entries.forEach { engine ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable {
                                UserPreferencesManager.setBrowserSearchEngine(engine)
                                onDismiss()
                                Toast.makeText(context, tr("Search set to {0}", engine.displayName), Toast.LENGTH_SHORT).show()
                            }
                            .padding(horizontal = 8.dp, vertical = 10.dp)
                    ) {
                        RadioButton(
                            selected = searchEngine == engine,
                            onClick = null
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(engine.displayName, style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(tr("Close"))
            }
        }
    )
}

/** The site's certificate isn't trusted. */
@Composable
internal fun SslErrorDialog(
    prompt: SslErrorPrompt,
    onGoBack: () -> Unit,
    onProceed: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onGoBack,
        icon = {
            Icon(Icons.Default.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.error)
        },
        title = { Text(tr("Connection not private")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = prompt.host,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(prompt.reason, style = MaterialTheme.typography.bodyMedium)
                Text(
                    text = tr("Someone could be trying to read what you send to this site. Only continue for your own devices, like a router or NAS."),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            Button(onClick = onGoBack) { Text(tr("Go Back (Recommended)")) }
        },
        dismissButton = {
            TextButton(
                onClick = onProceed,
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
            ) { Text(tr("Proceed anyway (unsafe)")) }
        }
    )
}

/** A site or router asking for a username and password. */
@Composable
internal fun HttpAuthDialog(
    prompt: HttpAuthPrompt,
    onCancel: () -> Unit,
    onSubmit: (user: String, password: String) -> Unit
) {
    var authUser by remember(prompt) { mutableStateOf("") }
    var authPassword by remember(prompt) { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onCancel,
        icon = { Icon(Icons.Default.Lock, contentDescription = null) },
        title = { Text(tr("Sign in")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = if (prompt.realm.isNotBlank()) {
                        tr("{0} asks for a username and password ({1}).", prompt.host, prompt.realm)
                    } else {
                        tr("{0} asks for a username and password.", prompt.host)
                    },
                    style = MaterialTheme.typography.bodyMedium
                )
                if (prompt.isRetry) {
                    Text(
                        text = tr("Wrong username or password. Try again."),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
                OutlinedTextField(
                    value = authUser,
                    onValueChange = { authUser = it },
                    label = { Text(tr("Username")) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Email,
                        imeAction = ImeAction.Next
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = authPassword,
                    onValueChange = { authPassword = it },
                    label = { Text(tr("Password")) },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Password,
                        imeAction = ImeAction.Done
                    ),
                    keyboardActions = KeyboardActions(onDone = { onSubmit(authUser, authPassword) }),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(onClick = { onSubmit(authUser, authPassword) }) { Text(tr("Sign In")) }
        },
        dismissButton = {
            TextButton(onClick = onCancel) { Text(tr("Cancel")) }
        }
    )
}

@Composable
internal fun SitePermissionDialog(
    prompt: SitePermissionPrompt,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = {
            onDismiss()
            prompt.onDeny()
        },
        title = { Text(tr("Allow {0} to use your {1}?", prompt.host.ifBlank { tr("this site") }, prompt.what)) },
        text = {
            Text(
                tr("Only allow this for sites you trust. You can still say no and keep using the page."),
                style = MaterialTheme.typography.bodyMedium
            )
        },
        confirmButton = {
            Button(
                onClick = {
                    onDismiss()
                    prompt.onAllow()
                }
            ) { Text(tr("Allow")) }
        },
        dismissButton = {
            TextButton(
                onClick = {
                    onDismiss()
                    prompt.onDeny()
                }
            ) { Text(tr("Don't allow")) }
        }
    )
}

@Composable
internal fun ExternalAppDialog(
    prompt: ExternalAppPrompt,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null) },
        title = {
            Text(
                if (prompt.appLabel.isNullOrBlank()) tr("Open in another app?")
                else tr("Open in {0}?", prompt.appLabel)
            )
        },
        text = {
            Text(
                text = if (prompt.sourceHost.isNotBlank()) {
                    tr("{0} wants to open a link outside Getter.", prompt.sourceHost)
                } else {
                    tr("This page wants to open a link outside Getter.")
                },
                style = MaterialTheme.typography.bodyMedium
            )
        },
        confirmButton = {
            Button(
                onClick = {
                    onDismiss()
                    try {
                        context.startActivity(prompt.intent)
                    } catch (_: Exception) {
                        Toast.makeText(context, tr("No installed app can open this link"), Toast.LENGTH_SHORT).show()
                    }
                }
            ) { Text(tr("Open")) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(tr("Cancel")) }
        }
    )
}

@Composable
internal fun WebSaveDialog(
    prompt: WebSavePrompt,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = {
            onDismiss()
            prompt.onCancel()
        },
        icon = { Icon(Icons.Default.Download, contentDescription = null) },
        title = { Text(tr("Save file?")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = prompt.fileName,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
                val details = listOfNotNull(
                    prompt.sizeBytes.takeIf { it >= 0L }?.let { MdmFileUtils.formatByteCount(it) },
                    prompt.sourceHost.takeIf { it.isNotBlank() }?.let { tr("from {0}", it) }
                ).joinToString(" · ")
                if (details.isNotEmpty()) {
                    Text(
                        text = details,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onDismiss()
                    prompt.onSave()
                }
            ) { Text(tr("Save")) }
        },
        dismissButton = {
            TextButton(
                onClick = {
                    onDismiss()
                    prompt.onCancel()
                }
            ) { Text(tr("Cancel")) }
        }
    )
}

/** A page's own alert, confirm or prompt box. */
@Composable
internal fun BrowserJsDialog(
    dialog: BrowserJsDialogState,
    onDismiss: () -> Unit
) {
    var promptInput by remember(dialog) { mutableStateOf(dialog.defaultValue) }
    AlertDialog(
        onDismissRequest = {
            dialog.jsResult?.cancel()
            dialog.jsPromptResult?.cancel()
            onDismiss()
        },
        title = { Text(dialog.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.verticalScroll(rememberScrollState())
            ) {
                if (dialog.message.isNotBlank()) {
                    Text(dialog.message, style = MaterialTheme.typography.bodyMedium)
                }
                if (dialog.kind == BrowserJsDialogKind.PROMPT) {
                    OutlinedTextField(
                        value = promptInput,
                        onValueChange = { promptInput = it },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    when (dialog.kind) {
                        BrowserJsDialogKind.ALERT, BrowserJsDialogKind.CONFIRM -> dialog.jsResult?.confirm()
                        BrowserJsDialogKind.PROMPT -> dialog.jsPromptResult?.confirm(promptInput)
                    }
                    onDismiss()
                }
            ) {
                Text(tr("OK"))
            }
        },
        dismissButton = {
            if (dialog.kind != BrowserJsDialogKind.ALERT) {
                TextButton(
                    onClick = {
                        dialog.jsResult?.cancel()
                        dialog.jsPromptResult?.cancel()
                        onDismiss()
                    }
                ) {
                    Text(tr("Cancel"))
                }
            }
        }
    )
}
