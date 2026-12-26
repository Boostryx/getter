package com.getter.ui.search

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalBottomSheetProperties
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.getter.core.SystemFileIntegration
import com.getter.core.tr
import com.getter.search.SearchSourceId
import com.getter.search.added.AddedSource
import com.getter.search.added.AddedSources
import com.getter.search.added.NoSource
import com.getter.search.added.SiteList
import com.getter.search.added.SourceCheck

/** The window where people see, add and remove their own sources, with a short guide. Shows nothing while it is closed. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SourcesSheet(model: SourcesModel, onOpenPage: (String) -> Unit) {
    val checks: HumanChecks = viewModel()
    HumanCheckWindow(checks)
    val page = model.page ?: return
    val openSiteFiles = {
        model.close()
        onOpenPage(SiteList.PAGE)
    }
    ModalBottomSheet(
        onDismissRequest = model::close,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        properties = ModalBottomSheetProperties(shouldDismissOnBackPress = !model.canGoBack),
        modifier = Modifier.statusBarsPadding()
    ) {
        BackHandler(enabled = model.canGoBack) { model.back() }
        if (page == SourcesPage.SITES) {
            // Long, so it scrolls by itself.
            SitePicker(model, checks, openSiteFiles)
            return@ModalBottomSheet
        }
        Column(
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .windowInsetsPadding(WindowInsets.navigationBars.only(WindowInsetsSides.Bottom))
                .padding(bottom = 16.dp)
        ) {
            when (page) {
                SourcesPage.LIST -> {
                    PageTitle(model, tr("Search Sources"))
                    SourcesList(model)
                }
                SourcesPage.GUIDE -> Guide(model)
                SourcesPage.ADD -> AddSource(model, checks)
                SourcesPage.SITES -> Unit
            }
        }
    }
}

@Composable
internal fun PageTitle(model: SourcesModel, title: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (model.canGoBack) {
            IconButton(onClick = model::back, modifier = Modifier.offset(x = (-12).dp)) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = tr("Back")) }
        }
        Text(
            title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold,
            modifier = if (model.canGoBack) Modifier.offset(x = (-8).dp) else Modifier
        )
    }
}

// ---- The list -------------------------------------------------------------------------------------------------------

/** Also shown inside the Settings card, so it has no title of its own. */
@Composable
internal fun ColumnScope.SourcesList(model: SourcesModel) {
    val added by AddedSources.items.collectAsStateWithLifecycle()
    if (added.isEmpty()) {
        Quiet(tr("Add torrent sites, or your own Jackett or Prowlarr. Their results then show up in Search."), maxLines = 5)
    } else {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { added.forEach { SourceRow(model, it) } }
    }
    Button(
        onClick = { if (model.page == null) model.open(SourcesPage.ADD) else model.goTo(SourcesPage.ADD) },
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)
    ) {
        Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.padding(end = 8.dp))
        Text(tr("Add a source"))
    }
    TextButton(
        onClick = { if (model.page == null) model.open(SourcesPage.GUIDE) else model.goTo(SourcesPage.GUIDE) },
        modifier = Modifier.align(Alignment.CenterHorizontally)
    ) { Text(tr("How it works")) }
    val builtIn = remember { SearchSourceId.entries.map { it.displayName }.distinct().joinToString(", ") }
    Quiet(tr("Built in: {0}", builtIn), maxLines = 4)
}

@Composable
private fun SourceRow(model: SourcesModel, source: AddedSource) {
    val context = LocalContext.current
    var menuOpen by remember { mutableStateOf(false) }
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 14.dp, top = 6.dp, bottom = 6.dp)) {
            Icon(if (source.isServer) Icons.Filled.Dns else Icons.Filled.Hub, contentDescription = null, tint = source.category.color)
            Column(modifier = Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text(source.displayName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Quiet(source.address.ifEmpty { source.link }.substringAfter("://").removePrefix("www.").substringBefore('/'))
            }
            if (source.key in model.updating) CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.padding(end = 12.dp).size(20.dp))
            Switch(
                checked = source.isOn,
                onCheckedChange = { model.setOn(source, it) },
                modifier = Modifier.semantics { contentDescription = tr("Search {0}", source.displayName) }
            )
            Box {
                IconButton(onClick = { menuOpen = true }) {
                    Icon(Icons.Filled.MoreVert, contentDescription = tr("More options for {0}", source.displayName))
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    if (!source.isServer && source.link.isNotEmpty()) {
                        DropdownMenuItem(text = { Text(tr("Share Link")) }, onClick = {
                            menuOpen = false
                            SystemFileIntegration.shareWebUrl(context, source.displayName, source.link)
                        })
                        DropdownMenuItem(text = { Text(tr("Get newest version")) }, onClick = {
                            menuOpen = false
                            model.update(source) { done ->
                                val text = if (done) tr("{0} is up to date", source.displayName) else tr("Couldn't update {0}", source.displayName)
                                Toast.makeText(context, text, Toast.LENGTH_SHORT).show()
                            }
                        })
                    }
                    DropdownMenuItem(text = { Text(tr("Remove")) }, onClick = {
                        menuOpen = false
                        model.remove(source)
                    })
                }
            }
        }
    }
}

// ---- The guide ------------------------------------------------------------------------------------------------------

@Composable
private fun ColumnScope.Guide(model: SourcesModel) {
    val openFile = rememberFilePicker(model)
    PageTitle(model, tr("How sources work"))
    Step(1, tr("A source is a site Getter searches"), tr("Some come with the app. You can add more torrent sites, and Getter searches them together."))
    Step(2, tr("Pick a site from the list"), tr("Tap Add next to it. Getter tries the site, and adds it if it works. None of the sites there needs an account."))
    Step(3, tr("Some sites check that you're human"), tr("Then tap \"Do the check\". It often finishes by itself, and the site remembers it for a while."))
    Step(4, tr("Or bring your own"), tr("Open a site's file from this device, or paste a link to one from anywhere on the web. A link from your own Jackett or Prowlarr works too."))
    Step(5, tr("Choose with care"), tr("Getter doesn't check what these sites offer. Add only sites you trust, and download only what you're allowed to."))
    Button(
        onClick = { model.goTo(SourcesPage.SITES) },
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.padding(top = 4.dp).fillMaxWidth().heightIn(min = 52.dp)
    ) { Text(tr("Show the list of sites")) }
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        WayIn(Icons.Filled.FolderOpen, tr("Open a file"), Modifier.weight(1f)) {
            model.goTo(SourcesPage.ADD)
            openFile()
        }
        WayIn(Icons.Filled.Link, tr("Paste a link"), Modifier.weight(1f)) { model.goTo(SourcesPage.ADD) }
    }
}

@Composable
private fun Step(number: Int, title: String, text: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primaryContainer, contentColor = MaterialTheme.colorScheme.onPrimaryContainer) {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.size(30.dp)) {
                Text(number.toString(), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.weight(1f).padding(top = 4.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Quiet(text, maxLines = 8)
        }
    }
}

// ---- Adding ---------------------------------------------------------------------------------------------------------

@Composable
private fun ColumnScope.AddSource(model: SourcesModel, checks: HumanChecks) {
    val clipboard = LocalClipboardManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val openFile = rememberFilePicker(model)
    val check = model.check
    val isEmpty = model.link.isBlank() && model.fileName == null
    PageTitle(model, tr("Add a source"))
    if (isEmpty) {
        Choice(Icons.Filled.Hub, tr("Pick a site from the list"), tr("The easiest way: torrent sites that need no account, each added with one tap.")) { model.goTo(SourcesPage.SITES) }
        Choice(Icons.Filled.FolderOpen, tr("Open a file"), tr("A site's file on this device. Its name ends in .yml."), openFile)
        Quiet(tr("Or paste any link: to a site's file on the web, or from your own Jackett or Prowlarr."), maxLines = 4)
    }
    OutlinedTextField(
        value = model.fileName ?: model.link,
        onValueChange = model::type,
        readOnly = model.fileName != null,
        singleLine = true,
        label = { Text(if (model.fileName != null) tr("File") else tr("Link")) },
        placeholder = { Text("https://") },
        trailingIcon = {
            if (model.link.isNotEmpty() || model.fileName != null) {
                IconButton(onClick = model::reset) { Icon(Icons.Filled.Clear, contentDescription = tr("Clear")) }
            } else {
                IconButton(onClick = {
                    val copied = clipboard.getText()?.text?.trim().orEmpty()
                    if (copied.isNotEmpty()) {
                        keyboard?.hide()
                        model.checkLink(copied.take(2000))
                    }
                }) { Icon(Icons.Filled.ContentPaste, contentDescription = tr("Paste a link")) }
            }
        },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, autoCorrectEnabled = false, imeAction = ImeAction.Go),
        keyboardActions = KeyboardActions(onGo = {
            keyboard?.hide()
            model.checkLink()
        }),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth()
    )
    if (isEmpty) {
        TextButton(onClick = { model.goTo(SourcesPage.GUIDE) }, modifier = Modifier.align(Alignment.CenterHorizontally)) { Text(tr("How it works")) }
    }
    if (model.wantsKey) {
        if (check is SourceCheck.NeedsKey) {
            Outcome(
                Icons.Filled.Info, if (check.wasWrong) tr("That key isn't right") else tr("This server needs its API key"),
                tr("You find it at the top of Jackett's page, or in Prowlarr under Settings > General.")
            )
        }
        // Stays while the key is tried: taking the selected field away would select the back button.
        OutlinedTextField(
            value = model.apiKey,
            onValueChange = { model.apiKey = it },
            singleLine = true,
            label = { Text(tr("API key")) },
            trailingIcon = {
                // Too long to type, and some phones' password keyboards can't paste.
                IconButton(onClick = {
                    val copied = clipboard.getText()?.text?.trim().orEmpty()
                    if (copied.isNotEmpty()) {
                        keyboard?.hide()
                        model.apiKey = copied.take(200)
                        model.checkLink()
                    }
                }) { Icon(Icons.Filled.ContentPaste, contentDescription = tr("Paste API key")) }
            },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false, imeAction = ImeAction.Go),
            keyboardActions = KeyboardActions(onGo = {
                keyboard?.hide()
                model.checkLink()
            }),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth()
        )
    }
    if (model.isChecking) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.padding(vertical = 8.dp)) {
            CircularProgressIndicator(strokeWidth = 3.dp, modifier = Modifier.size(24.dp))
            Text(tr("Trying it out…"), style = MaterialTheme.typography.bodyLarge)
        }
        return
    }
    when (check) {
        is SourceCheck.Works -> Outcome(Icons.Filled.CheckCircle, tr("It works"), outcomeText(check), isGood = true)
        is SourceCheck.NotNow -> Outcome(Icons.Filled.Info, if (check.page != null) tr("One more step") else tr("Not working right now"), outcomeText(check))
        is SourceCheck.No -> Outcome(Icons.Filled.Info, tr("This can't be added"), outcomeText(check))
        is SourceCheck.NeedsKey, null -> Unit
    }
    val hasSomething = model.link.isNotBlank() || model.fileName != null
    when {
        check is SourceCheck.Works -> MainButton(tr("Add to Search"), onClick = model::add)
        check is SourceCheck.NotNow -> {
            val asked = check.page
            if (asked != null) MainButton(tr("Do the check")) { checks.start(listOf(SiteCheck(check.name, asked)), model::tryAgain) }
            else MainButton(tr("Retry")) { model.tryAgain() }
            TextButton(onClick = model::add, modifier = Modifier.align(Alignment.CenterHorizontally)) { Text(tr("Add Anyway")) }
        }
        check is SourceCheck.NeedsKey -> MainButton(tr("Try it"), enabled = model.apiKey.isNotBlank()) { model.checkLink() }
        check is SourceCheck.No && check.reason in setOf(NoSource.WEBSITE, NoSource.FOLDER, NoSource.UNREADABLE) ->
            MainButton(tr("How it works")) { model.goTo(SourcesPage.GUIDE) }
        check is SourceCheck.No && check.reason in setOf(NoSource.UNREACHABLE, NoSource.SERVER_UNREACHABLE) -> MainButton(tr("Retry")) { model.checkLink() }
        check == null && hasSomething -> MainButton(tr("Try it")) {
            keyboard?.hide()
            model.checkLink()
        }
    }
}

@Composable
private fun rememberFilePicker(model: SourcesModel): () -> Unit {
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) model.checkFile(uri) }
    return { picker.launch(arrayOf("*/*")) }
}

@Composable
private fun Choice(icon: ImageVector, title: String, text: String, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.padding(16.dp)) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Column(verticalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Quiet(text, maxLines = 4)
            }
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
internal fun WayIn(icon: ImageVector, text: String, modifier: Modifier, onClick: () -> Unit) {
    OutlinedButton(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
        modifier = modifier.heightIn(min = 52.dp)
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.padding(end = 8.dp).size(20.dp))
        Text(text, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
internal fun MainButton(text: String, enabled: Boolean = true, onClick: () -> Unit) {
    Button(onClick = onClick, enabled = enabled, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) { Text(text) }
}

@Composable
private fun Outcome(icon: ImageVector, title: String, text: String, isGood: Boolean = false) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = if (isGood) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
        // Read out when it appears, as nothing else says that the check is over.
        modifier = Modifier.fillMaxWidth().semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(16.dp)) {
            Icon(icon, contentDescription = null, tint = if (isGood) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(text, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

internal fun outcomeText(check: SourceCheck): String = when (check) {
    is SourceCheck.Works -> tr("{0} gave {1} results.", check.name, check.found)
    is SourceCheck.NotNow ->
        check.problem?.let { problemText(check.name, isAdded = true, it) } ?: tr("{0} answered, but Getter found no results. Its file may be out of date.", check.name)
    is SourceCheck.No -> check.reason.text()
    is SourceCheck.NeedsKey -> tr("This server needs its API key")
}

private fun NoSource.text(): String = when (this) {
    NoSource.NOT_A_LINK -> tr("That's not a link. A link starts with https:// or http://.")
    NoSource.UNREACHABLE -> tr("Couldn't open this link. Check the link and your connection.")
    NoSource.SERVER_UNREACHABLE -> tr("The server didn't answer. Check that it's running, on the same network, and open to other devices.")
    NoSource.WEBSITE -> tr("That's a website. Getter needs the site's file, which tells it how to search there.")
    NoSource.FOLDER -> tr("That's a folder. Open the file of one site in it, and copy the link of that page.")
    NoSource.STREMIO -> tr("Stremio add-ons don't work in Getter yet.")
    NoSource.ACCOUNT -> tr("This site is for members, and Getter can't sign in to it. You can still search it through Jackett or Prowlarr.")
    NoSource.THIS_PHONE -> tr("This address means this device itself. Use your computer's address instead, such as 192.168.1.5.")
    NoSource.UNREADABLE -> tr("Getter can't read this file. Is it the file of a torrent site?")
}
