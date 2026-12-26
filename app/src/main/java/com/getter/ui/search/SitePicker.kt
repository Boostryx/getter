package com.getter.ui.search

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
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
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.getter.core.I18n
import com.getter.core.tr
import com.getter.search.SearchCategory
import com.getter.search.added.AddedSources
import com.getter.search.added.ListedSite
import com.getter.search.added.SiteTopic
import com.getter.search.added.SourceCheck
import java.util.Locale

/** The sites that need no account, each with a button that tries it and adds it. */
@Composable
internal fun SitePicker(model: SourcesModel, checks: HumanChecks, onOpenProject: () -> Unit) {
    val added by AddedSources.items.collectAsStateWithLifecycle()
    val keys = remember(added) { added.map { it.key }.toSet() }
    var words by rememberSaveable { mutableStateOf("") }
    var showsAdult by rememberSaveable { mutableStateOf(false) }
    val state = model.sites
    val all = (state as? SitesState.Ready)?.sites.orEmpty()
    val groups = remember(all, words, showsAdult) { groupsOf(all, words, showsAdult) }
    LazyColumn(
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 16.dp + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()),
        modifier = Modifier.fillMaxWidth().imePadding()
    ) {
        item(key = "title") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                PageTitle(model, tr("Add a site"))
                Quiet(tr("None of these sites needs an account. Tap Add: Getter tries the site, and adds it if it works."), maxLines = 4)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    WayIn(Icons.Filled.Info, tr("How it works"), Modifier.weight(1f)) { model.goTo(SourcesPage.GUIDE) }
                    WayIn(Icons.Filled.Link, tr("File or link"), Modifier.weight(1f)) { model.goTo(SourcesPage.ADD) }
                }
            }
        }
        when (state) {
            is SitesState.Loading -> item(key = "loading") {
                Column(verticalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.heightIn(min = 160.dp).padding(top = 28.dp)) {
                    Text(tr("Getting the list…"), style = MaterialTheme.typography.bodyLarge)
                    LinearProgressIndicator(progress = { state.progress }, modifier = Modifier.fillMaxWidth())
                }
            }
            SitesState.Failed -> item(key = "failed") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(top = 20.dp)) {
                    Text(tr("Couldn't get the list. Check your connection."), style = MaterialTheme.typography.bodyLarge)
                    MainButton(tr("Retry"), onClick = model::loadSites)
                }
            }
            is SitesState.Ready -> {
                item(key = "words") {
                    OutlinedTextField(
                        value = words,
                        onValueChange = { words = it },
                        singleLine = true,
                        label = { Text(tr("Find a site")) },
                        leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                        trailingIcon = {
                            if (words.isNotEmpty()) IconButton(onClick = { words = "" }) { Icon(Icons.Filled.Clear, contentDescription = tr("Clear")) }
                        },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth().padding(top = 12.dp)
                    )
                }
                for ((language, sites) in groups) {
                    item(key = "language:$language") {
                        Text(
                            languageName(language), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 20.dp, bottom = 4.dp).semantics { heading() }
                        )
                    }
                    items(sites, key = { it.id }) { site -> SiteRow(model, checks, site, isAdded = site.key in keys) }
                }
                if (groups.isEmpty()) item(key = "none") { Quiet(tr("No site with this name here."), Modifier.padding(top = 20.dp)) }
            }
        }
        if (state !is SitesState.Loading) item(key = "end") {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 20.dp)) {
                if (state is SitesState.Ready) Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(tr("Show sites for adults"), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                    val name = tr("Show sites for adults")
                    Switch(checked = showsAdult, onCheckedChange = { showsAdult = it }, modifier = Modifier.semantics { contentDescription = name })
                }
                Quiet(tr("The list comes from Jackett, a free project on GitHub."), maxLines = 3)
                Quiet(tr("Getter doesn't check what these sites offer. Add only sites you trust, and download only what you're allowed to."), maxLines = 6)
                TextButton(onClick = onOpenProject) { Text(tr("See all sites on GitHub")) }
            }
        }
    }
}

@Composable
private fun SiteRow(model: SourcesModel, checks: HumanChecks, site: ListedSite, isAdded: Boolean) {
    val outcome = model.outcomes[site.id]
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.heightIn(min = 48.dp)) {
            Column(modifier = Modifier.weight(1f)) {
                Text(site.file.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Quiet(if (site.file.isForAdults) tr("For adults") else topicsText(site.file.topics))
            }
            when {
                site.id in model.trying -> Box(contentAlignment = Alignment.Center, modifier = Modifier.size(48.dp)) {
                    val label = tr("Trying it out…")
                    CircularProgressIndicator(strokeWidth = 2.5.dp, modifier = Modifier.size(24.dp).semantics { contentDescription = label })
                }
                isAdded -> Row(
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }
                ) {
                    Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                    Text(tr("Added"), style = MaterialTheme.typography.labelLarge)
                }
                outcome == null -> {
                    val label = tr("Add {0}", site.file.name)
                    val focus = LocalFocusManager.current
                    FilledTonalButton(
                        onClick = {
                            // Takes the keyboard away, which hides what comes of it.
                            focus.clearFocus()
                            model.addListed(site)
                        },
                        modifier = Modifier.semantics { contentDescription = label }
                    ) { Text(tr("Add")) }
                }
            }
        }
        if (outcome != null && !isAdded) {
            Quiet(outcomeText(outcome), Modifier.semantics { liveRegion = LiveRegionMode.Polite }, maxLines = 4)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val page = (outcome as? SourceCheck.NotNow)?.page
                if (page != null) {
                    FilledTonalButton(onClick = { checks.start(listOf(SiteCheck(site.file.name, page))) { model.addListed(site) } }) { Text(tr("Do the check")) }
                } else {
                    TextButton(onClick = { model.addListed(site) }) { Text(tr("Retry")) }
                }
                if (outcome is SourceCheck.NotNow) TextButton(onClick = { model.addAnyway(site) }) { Text(tr("Add Anyway")) }
            }
        }
    }
}

/** Sites in the app's language come first, then English ones. */
private fun groupsOf(sites: List<ListedSite>, words: String, showsAdult: Boolean): List<Pair<String, List<ListedSite>>> {
    val own = appLocale().language
    return sites
        .filter { (showsAdult || !it.file.isForAdults) && it.file.name.contains(words.trim(), ignoreCase = true) }
        .groupBy { it.file.language.substringBefore('-') }
        .toList()
        .sortedWith(compareBy({ (language, _) -> if (language == own) 0 else if (language == "en") 1 else 2 }, { (language, _) -> languageName(language) }))
}

private fun appLocale(): Locale = Locale.forLanguageTag(I18n.activeLanguage.tag)

private fun languageName(language: String): String {
    val locale = appLocale()
    return Locale.forLanguageTag(language).getDisplayLanguage(locale).replaceFirstChar { it.titlecase(locale) }
}

private fun topicsText(topics: Set<SiteTopic>): String =
    if (topics.isEmpty() || topics.size >= SiteTopic.entries.size - 1) tr("A bit of everything") else topics.joinToString(", ") {
        when (it) {
            SiteTopic.ANIME -> tr("Anime")
            SiteTopic.VIDEOS -> SearchCategory.VIDEOS.label()
            SiteTopic.MUSIC -> SearchCategory.MUSIC.label()
            SiteTopic.BOOKS -> SearchCategory.BOOKS.label()
            SiteTopic.APPS -> SearchCategory.APPS.label()
            SiteTopic.GAMES -> tr("Games")
        }
    }
