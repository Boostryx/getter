package com.getter.ui.components

import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.getter.core.DownloadManagerCore
import com.getter.core.DownloadTask
import com.getter.core.SiteLogin
import com.getter.core.SiteLogins
import com.getter.core.loginSite
import com.getter.core.tr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** "https://nas.example:8443" is shown as "nas.example:8443"; an unencrypted site keeps its "http://". */
private fun shownSite(site: String): String = site.removePrefix("https://")

/** A site or server asking for a user name and password. */
@Composable
internal fun SignInDialog(
    /** Null when it isn't known exactly which address asks; the login can't be saved then. */
    site: String?,
    name: String,
    isRetry: Boolean,
    canSave: Boolean,
    onCancel: () -> Unit,
    onSubmit: (user: String, password: String, save: Boolean) -> Unit,
    realm: String = ""
) {
    val known = remember(site) { site?.let(SiteLogins::find) }
    var user by rememberSaveable(site) { mutableStateOf(known?.user.orEmpty()) }
    // Not kept when the screen turns: a saved screen state can end up on the disk.
    var password by remember(site) { mutableStateOf("") }
    var save by rememberSaveable(site) { mutableStateOf(true) }
    val submit = { if (user.isNotBlank()) onSubmit(user.trim(), password, canSave && save) }
    AlertDialog(
        onDismissRequest = onCancel,
        icon = { Icon(Icons.Default.Lock, contentDescription = null) },
        title = { Text(tr("Sign in")) },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.verticalScroll(rememberScrollState())
            ) {
                Text(
                    text = if (realm.isNotBlank()) {
                        tr("{0} asks for a username and password ({1}).", name, realm)
                    } else {
                        tr("{0} asks for a username and password.", name)
                    },
                    style = MaterialTheme.typography.bodyMedium
                )
                if (isRetry) {
                    Text(
                        text = tr("Wrong username or password. Try again."),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
                LoginFields(user, { user = it }, password, { password = it }, submit)
                if (canSave) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .toggleable(value = save, role = Role.Checkbox, onValueChange = { save = it })
                            .padding(vertical = 6.dp)
                    ) {
                        Checkbox(checked = save, onCheckedChange = null)
                        Text(tr("Save this login"), style = MaterialTheme.typography.bodyMedium)
                    }
                }
                if (site != null) UnencryptedNote(site)
            }
        },
        confirmButton = { Button(onClick = submit, enabled = user.isNotBlank()) { Text(tr("Sign In")) } },
        dismissButton = { TextButton(onClick = onCancel) { Text(tr("Cancel")) } }
    )
}

@Composable
private fun LoginFields(
    user: String,
    onUser: (String) -> Unit,
    password: String,
    onPassword: (String) -> Unit,
    onDone: () -> Unit
) {
    OutlinedTextField(
        value = user,
        onValueChange = onUser,
        label = { Text(tr("Username")) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Email, imeAction = ImeAction.Next),
        modifier = Modifier.fillMaxWidth()
    )
    OutlinedTextField(
        value = password,
        onValueChange = onPassword,
        label = { Text(tr("Password")) },
        singleLine = true,
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { onDone() }),
        modifier = Modifier.fillMaxWidth()
    )
}

@Composable
private fun UnencryptedNote(site: String) {
    if (!site.startsWith("http://")) return
    Text(
        text = tr("This site isn't encrypted (http). Others on the same network could read the password."),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.error
    )
}

/** Keeps a login that was just entered, and says so when the phone couldn't store it. */
internal fun keepLogin(context: Context, login: SiteLogin, save: Boolean) {
    if (!SiteLogins.put(login, save)) {
        Toast.makeText(context, tr("This phone couldn't save the login. It works until you close Getter."), Toast.LENGTH_LONG).show()
    }
}

/** In the window for a new download, when its site wants a login first. */
@Composable
internal fun LoginNeededCard(site: String, onSignedIn: () -> Unit) {
    val context = LocalContext.current
    var signingIn by rememberSaveable(site) { mutableStateOf(false) }
    val wasRefused = remember(site) { SiteLogins.find(site) != null }
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
        ) {
            Icon(Icons.Default.Lock, contentDescription = null, modifier = Modifier.size(18.dp))
            Text(
                text = if (wasRefused) {
                    tr("Wrong username or password. Try again.")
                } else {
                    tr("{0} asks for a username and password.", shownSite(site))
                },
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.weight(1f)
            )
            Button(onClick = { signingIn = true }) { Text(tr("Sign in"), maxLines = 1, softWrap = false) }
        }
    }
    if (signingIn) {
        SignInDialog(
            site = site,
            name = shownSite(site),
            isRetry = wasRefused,
            canSave = true,
            onCancel = { signingIn = false },
            onSubmit = { user, password, save ->
                signingIn = false
                keepLogin(context, SiteLogin(site, user, password), save)
                onSignedIn()
            }
        )
    }
}

/** For a download that stopped because its site wants a login. Goes on with every download waiting for the same one. */
@Composable
internal fun DownloadSignInDialog(task: DownloadTask, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val site = remember(task.id) { task.loginSite }
    if (site == null) {
        LaunchedEffect(task.id) { onDismiss() }
        return
    }
    SignInDialog(
        site = site,
        name = shownSite(site),
        isRetry = remember(site) { SiteLogins.find(site) != null },
        canSave = true,
        onCancel = onDismiss,
        onSubmit = { user, password, save ->
            keepLogin(context, SiteLogin(site, user, password), save)
            DownloadManagerCore.activeDownloads.value
                .filter { it.loginSite == site }
                .forEach { DownloadManagerCore.resumeDownload(it.id) }
            onDismiss()
        }
    )
}

/** The saved logins in Settings. */
@Composable
internal fun SiteLoginsPanel() {
    val context = LocalContext.current
    val logins by SiteLogins.saved.collectAsStateWithLifecycle()
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    var removing by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) { withContext(Dispatchers.IO) { SiteLogins.load() } }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            text = tr("For servers that ask for a username and password, like a home server. If a site has its own login page, sign in there in Getter's browser instead."),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        logins.forEach { login ->
            LoginRow(login, onEdit = { editing = login.site }, onRemove = { removing = login.site })
        }
        OutlinedButton(onClick = { editing = "" }, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
            Text(tr("Add login"), modifier = Modifier.padding(start = 8.dp))
        }
        Text(
            text = tr("Passwords are encrypted on this phone, and each one is only sent to its own site."),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }

    editing?.let { site ->
        LoginEditor(site, onDismiss = { editing = null }) { login ->
            if (site.isNotEmpty() && site != login.site) SiteLogins.remove(site)
            keepLogin(context, login, save = true)
            editing = null
        }
    }
    removing?.let { site ->
        AlertDialog(
            onDismissRequest = { removing = null },
            title = { Text(tr("Remove this login?")) },
            text = { Text(shownSite(site)) },
            confirmButton = {
                Button(onClick = {
                    SiteLogins.remove(site)
                    removing = null
                }) { Text(tr("Remove")) }
            },
            dismissButton = { TextButton(onClick = { removing = null }) { Text(tr("Cancel")) } }
        )
    }
}

@Composable
private fun LoginRow(login: SiteLogin, onEdit: () -> Unit, onRemove: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .clickable(onClick = onEdit)
                .padding(start = 14.dp, top = 6.dp, bottom = 6.dp, end = 4.dp)
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    shownSite(login.site),
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    login.user,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(onClick = onRemove) { Icon(Icons.Default.Delete, contentDescription = tr("Remove")) }
        }
    }
}

/** Adds a login, or changes the one of [oldSite] when that isn't empty. */
@Composable
private fun LoginEditor(oldSite: String, onDismiss: () -> Unit, onSave: (SiteLogin) -> Unit) {
    val old = remember(oldSite) { if (oldSite.isEmpty()) null else SiteLogins.find(oldSite) }
    var address by rememberSaveable(oldSite) { mutableStateOf(shownSite(oldSite)) }
    var user by rememberSaveable(oldSite) { mutableStateOf(old?.user.orEmpty()) }
    var password by remember(oldSite) { mutableStateOf(old?.password.orEmpty()) }
    val site = remember(address) { SiteLogins.siteOf(address) }
    val submit = { if (site != null && user.isNotBlank()) onSave(SiteLogin(site, user.trim(), password)) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (old == null) tr("Add login") else tr("Change login")) },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.verticalScroll(rememberScrollState())
            ) {
                OutlinedTextField(
                    value = address,
                    onValueChange = { address = it },
                    label = { Text(tr("Website address")) },
                    placeholder = { Text("nas.example.com") },
                    supportingText = { Text(tr("Start with http:// if the site isn't encrypted")) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Uri, imeAction = ImeAction.Next),
                    modifier = Modifier.fillMaxWidth()
                )
                LoginFields(user, { user = it }, password, { password = it }, submit)
                if (site != null) UnencryptedNote(site)
            }
        },
        confirmButton = { Button(onClick = submit, enabled = site != null && user.isNotBlank()) { Text(tr("Save")) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Cancel")) } }
    )
}
