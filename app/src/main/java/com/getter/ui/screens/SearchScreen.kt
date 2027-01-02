package com.getter.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.getter.core.tr
import com.getter.search.RecentSearches
import com.getter.search.SearchCategory
import com.getter.search.SearchFile
import com.getter.search.SearchFilter
import com.getter.search.SearchResult
import com.getter.search.SearchSession
import com.getter.search.SearchState
import com.getter.search.added.AddedSources
import com.getter.ui.navigation.WhenTabIsShown
import com.getter.ui.search.AppTile
import com.getter.ui.search.BookTile
import com.getter.ui.search.HiddenByFilters
import com.getter.ui.search.HumanChecks
import com.getter.ui.search.MusicTile
import com.getter.ui.search.PictureTile
import com.getter.ui.search.Placeholder
import com.getter.ui.search.Quiet
import com.getter.ui.search.ResultRow
import com.getter.ui.search.SHORT_SCREEN
import com.getter.ui.search.SQUARE_TILE
import com.getter.ui.search.SearchDetails
import com.getter.ui.search.SearchField
import com.getter.ui.search.SearchFilterRow
import com.getter.ui.search.SourcesModel
import com.getter.ui.search.SourcesPage
import com.getter.ui.search.StayAtStart
import com.getter.ui.search.TORRENT_CARD
import com.getter.ui.search.VideoTile
import com.getter.ui.search.checksOf
import com.getter.ui.search.color
import com.getter.ui.search.icon
import com.getter.ui.search.label
import com.getter.ui.search.noneAnswered
import com.getter.ui.search.problemsOf
import java.util.Calendar
import kotlinx.coroutines.launch

/** What the Search tab asks the rest of the app to do. */
class SearchActions(
    /** Starts a download; false when the user has to look at it first, such as a file they already have. */
    val download: (SearchFile) -> Boolean,
    val chooseVideoQuality: (pageUrl: String) -> Unit,
    val openPage: (String) -> Unit,
    val searchWeb: (String) -> Unit
)

/** Finds apps, books, videos, music, pictures and torrents in one search. */
@Composable
fun SearchScreen(actions: SearchActions) {
    val model: SearchTabModel = viewModel()
    val context = LocalContext.current
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val state by SearchSession.state.collectAsStateWithLifecycle()

    fun search(query: String) {
        if (query.isBlank()) return
        model.text = query.trim()
        model.onNewSearch()
        focus.clearFocus()
        keyboard?.hide()
        SearchSession.search(context, query)
    }

    fun backToStart() {
        SearchSession.clear()
        model.onNewSearch()
        model.text = ""
        model.category = null
    }

    fun open(result: SearchResult) {
        focus.clearFocus()
        if (result.source.needsVideoTools) actions.chooseVideoQuality(result.pageUrl) else model.opened = result
    }

    fun download(result: SearchResult, file: SearchFile) {
        if (actions.download(file) && result.id !in model.started) model.started.add(result.id)
    }

    fun downloadBest(result: SearchResult) {
        if (result.source.needsVideoTools) open(result) else model.downloadBest(result, ::download)
    }

    BackHandler(enabled = state.query.isNotEmpty()) { backToStart() }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val isWide = maxWidth >= 840.dp
        val isShort = maxHeight < SHORT_SCREEN
        val isNarrow = maxWidth < 600.dp
        val side = if (isNarrow) 16.dp else 24.dp
        Row {
            Column(modifier = Modifier.weight(1f).fillMaxHeight()) {
                if (state.query.isEmpty()) {
                    SearchStart(model, side, isShort, isNarrow, onSearch = ::search)
                } else {
                    SearchHeader(model, state, side, isShort, onSearch = { search(model.text) })
                    val category = model.category
                    // A new list for each search. Handing the old one a new scroll position crashes when a keyboard has selected something in it.
                    key(model.searches) {
                        if (category == null) {
                            Overview(model, state, side, onOpen = ::open, onDownload = ::downloadBest, actions = actions)
                        } else {
                            CategoryResults(model, state, category, side, isShort, onOpen = ::open, onDownload = ::downloadBest, actions = actions)
                        }
                    }
                }
            }
            val opened = model.opened
            if (isWide && opened != null) {
                BackHandler { model.opened = null }
                Surface(color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.width(370.dp).fillMaxHeight()) {
                    OpenedResult(model, opened, ::download, actions, Modifier.padding(24.dp))
                }
            }
        }
        val opened = model.opened
        if (!isWide && opened != null) WhenTabIsShown { ResultSheet(model, opened, ::download, actions) }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ResultSheet(model: SearchTabModel, opened: SearchResult, onDownload: (SearchResult, SearchFile) -> Unit, actions: SearchActions) {
    ModalBottomSheet(
        onDismissRequest = { model.opened = null },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.statusBarsPadding()
    ) {
        OpenedResult(
            model, opened, onDownload, actions,
            Modifier.padding(horizontal = 20.dp).windowInsetsPadding(WindowInsets.navigationBars.only(WindowInsetsSides.Bottom)).padding(bottom = 12.dp)
        )
    }
}

@Composable
private fun OpenedResult(
    model: SearchTabModel,
    result: SearchResult,
    onDownload: (SearchResult, SearchFile) -> Unit,
    actions: SearchActions,
    modifier: Modifier
) {
    LaunchedEffect(result.id) { model.loadFiles(result) }
    SearchDetails(
        result = result,
        files = model.filesOf(result),
        started = result.id in model.started,
        onRetry = { model.loadFiles(result) },
        onDownload = { onDownload(result, it) },
        onOpenPage = {
            model.opened = null
            actions.openPage(result.pageUrl)
        },
        modifier = modifier
    )
}

@Composable
private fun SearchStart(model: SearchTabModel, side: Dp, isShort: Boolean, isNarrow: Boolean, onSearch: (String) -> Unit) {
    val context = LocalContext.current
    val recent by RecentSearches.items.collectAsStateWithLifecycle()
    val field = remember { FocusRequester() }
    val sources: SourcesModel = viewModel()
    val added by AddedSources.items.collectAsStateWithLifecycle()
    var showHint by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        RecentSearches.load(context)
        AddedSources.load(context)
        showHint = !AddedSources.isHintHidden(context)
    }
    LazyColumn(contentPadding = PaddingValues(start = side, end = side, top = 16.dp, bottom = 24.dp), modifier = Modifier.fillMaxSize()) {
        if (!isShort) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(tr("Search"), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    IconButton(onClick = { sources.open(SourcesPage.LIST) }) {
                        Icon(Icons.Filled.Tune, contentDescription = tr("Search Sources"), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Spacer(Modifier.height(6.dp))
            }
        }
        item {
            SearchField(
                text = model.text,
                onTextChange = { model.text = it },
                onSearch = { onSearch(model.text) },
                onClear = { model.text = "" },
                modifier = Modifier.fillMaxWidth().focusRequester(field)
            )
            Spacer(Modifier.height(16.dp))
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                SearchCategory.entries.chunked(if (isNarrow) 2 else SearchCategory.entries.size).forEach { categories ->
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        categories.forEach { category ->
                            CategoryTile(category, selected = model.category == category, iconAbove = !isNarrow, modifier = Modifier.weight(1f)) {
                                model.category = if (model.category == category) null else category
                                if (model.text.isNotBlank()) onSearch(model.text) else field.requestFocus()
                            }
                        }
                    }
                }
            }
        }
        if (showHint && added.isEmpty()) {
            item {
                SourcesHint(
                    onOpen = { sources.open(SourcesPage.SITES) },
                    onHide = {
                        AddedSources.hideHint(context)
                        showHint = false
                    },
                    modifier = Modifier.padding(top = 16.dp)
                )
            }
        }
        if (recent.isNotEmpty()) {
            item {
                SectionTitle(tr("Recent"), tr("Clear")) { RecentSearches.clear(context) }
            }
            items(recent) { query ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxWidth().clickable { onSearch(query) }.heightIn(min = 48.dp)
                ) {
                    Icon(Icons.Filled.History, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
                    Text(query, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

/** Tells people that they can add sources, until they have or don't want to know. */
@Composable
private fun SourcesHint(onOpen: () -> Unit, onHide: () -> Unit, modifier: Modifier) {
    Surface(
        onClick = onOpen,
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 16.dp, top = 8.dp, bottom = 8.dp, end = 4.dp)) {
            Icon(Icons.Filled.Extension, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(28.dp))
            Column(modifier = Modifier.weight(1f).padding(horizontal = 14.dp)) {
                Text(tr("Want more results?"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Quiet(tr("Add your own torrent sites"), maxLines = 2)
            }
            IconButton(onClick = onHide) { Icon(Icons.Filled.Clear, contentDescription = tr("Hide"), tint = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }
}

@Composable
private fun CategoryTile(category: SearchCategory, selected: Boolean, iconAbove: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier
    ) {
        val icon = @Composable { Icon(category.icon, contentDescription = null, tint = category.color, modifier = Modifier.size(28.dp)) }
        val name = @Composable { Text(category.label(), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        if (iconAbove) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(vertical = 16.dp, horizontal = 6.dp)
            ) {
                icon()
                name()
            }
        } else {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier.padding(vertical = 18.dp, horizontal = 16.dp)
            ) {
                icon()
                name()
            }
        }
    }
}

@Composable
private fun SearchHeader(model: SearchTabModel, state: SearchState, side: Dp, isShort: Boolean, onSearch: () -> Unit) {
    val field: @Composable (Modifier) -> Unit = { modifier ->
        SearchField(model.text, { model.text = it }, onSearch, onClear = { model.text = "" }, modifier = modifier)
    }
    if (isShort) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(start = side, top = 8.dp)) {
            field(Modifier.width(270.dp))
            CategoryChips(model, Modifier.weight(1f), PaddingValues(end = side))
        }
    } else {
        field(Modifier.fillMaxWidth().padding(start = side, end = side, top = 12.dp))
        CategoryChips(model, Modifier.fillMaxWidth().padding(top = 6.dp), PaddingValues(horizontal = side))
    }
    // Keeps its height when the search ends, so the results don't jump.
    Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxWidth().height(if (isShort) 12.dp else 16.dp).padding(horizontal = side)) {
        if (state.isSearching) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                LinearProgressIndicator(
                    progress = { (state.answered + 0.5f) / state.sources.size },
                    drawStopIndicator = {},
                    modifier = Modifier.weight(1f)
                )
                if (!isShort) Quiet(tr("{0} of {1} sources", state.answered, state.sources.size))
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CategoryChips(model: SearchTabModel, modifier: Modifier, padding: PaddingValues) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = modifier.horizontalScroll(rememberScrollState()).padding(padding)) {
        FilterChip(selected = model.category == null, onClick = { model.category = null }, label = { Text(tr("All"), maxLines = 1) })
        SearchCategory.entries.forEach { category ->
            val selected = model.category == category
            val place = remember { BringIntoViewRequester() }
            // "See all" can choose one that is off the screen.
            LaunchedEffect(selected) { if (selected) place.bringIntoView() }
            FilterChip(
                selected = selected,
                onClick = { model.category = category },
                label = { Text(category.label(), maxLines = 1) },
                modifier = Modifier.bringIntoViewRequester(place)
            )
        }
    }
}

/** A row of results for each category. */
@Composable
private fun Overview(
    model: SearchTabModel,
    state: SearchState,
    side: Dp,
    onOpen: (SearchResult) -> Unit,
    onDownload: (SearchResult) -> Unit,
    actions: SearchActions
) {
    LazyColumn(state = model.overview, contentPadding = PaddingValues(bottom = 24.dp), modifier = Modifier.fillMaxSize()) {
        SearchCategory.entries.forEach { category ->
            val results = state.of(category)
            if (results.isNotEmpty() || state.isSearching(category)) {
                item(key = category) {
                    SectionTitle(category.label(), tr("See all").takeIf { results.isNotEmpty() }, Modifier.padding(horizontal = side)) { model.category = category }
                    CategoryRow(category, results, model, side, onOpen, onDownload)
                }
            }
        }
        item(key = "end") { ListEnd(state, null, actions, Modifier.padding(horizontal = side)) }
    }
}

@Composable
private fun CategoryRow(
    category: SearchCategory,
    results: List<SearchResult>,
    model: SearchTabModel,
    side: Dp,
    onOpen: (SearchResult) -> Unit,
    onDownload: (SearchResult) -> Unit
) {
    val row = rememberLazyListState()
    val shown = remember(results) { results.take(12) }
    StayAtStart(row.interactionSource, shown, { row.firstVisibleItemIndex == 0 }) { row.scrollToItem(0) }
    LazyRow(state = row, contentPadding = PaddingValues(horizontal = side), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        if (shown.isEmpty()) {
            items(4) { Placeholder(category) }
        }
        items(shown, key = { it.id }) { result ->
            val started = result.id in model.started
            when (category) {
                SearchCategory.APPS -> AppTile(result, started) { onOpen(result) }
                SearchCategory.BOOKS -> BookTile(result, started, { onOpen(result) }, Modifier.width(100.dp))
                SearchCategory.VIDEOS -> VideoTile(result, started, { onOpen(result) }, Modifier.width(212.dp))
                SearchCategory.MUSIC -> MusicTile(result, started) { onOpen(result) }
                SearchCategory.PICTURES -> PictureTile(result, started, { onOpen(result) }, Modifier.width(SQUARE_TILE))
                SearchCategory.TORRENTS ->
                    ResultRow(result, started, result.id in model.quick, { onOpen(result) }, { onDownload(result) }, Modifier.width(TORRENT_CARD))
            }
        }
    }
}

@Composable
private fun CategoryResults(
    model: SearchTabModel,
    state: SearchState,
    category: SearchCategory,
    side: Dp,
    isShort: Boolean,
    onOpen: (SearchResult) -> Unit,
    onDownload: (SearchResult) -> Unit,
    actions: SearchActions
) {
    val inRows = category == SearchCategory.APPS || category == SearchCategory.MUSIC || category == SearchCategory.TORRENTS
    val all = remember(state.results, category) { state.of(category) }
    val filter = model.filterOf(category)
    val thisYear = remember { Calendar.getInstance().get(Calendar.YEAR) }
    val results = remember(all, filter, thisYear) { filter.apply(all, thisYear) }
    val grid = model.gridOf(category)
    val scope = rememberCoroutineScope()
    fun change(new: SearchFilter) {
        model.setFilter(category, new)
        scope.launch { grid.scrollToItem(0) }
    }
    StayAtStart(grid.interactionSource, results, { grid.firstVisibleItemIndex == 0 }) { grid.scrollToItem(0) }
    val filterRow: @Composable (PaddingValues) -> Unit = { SearchFilterRow(filter, all, thisYear, it, onChange = ::change) }
    // On a phone held sideways it scrolls away with the results.
    if (!isShort) filterRow(PaddingValues(horizontal = side))
    // Turning the phone puts it above the first result, which the list would otherwise stay at.
    LaunchedEffect(isShort) { if (isShort && grid.firstVisibleItemIndex <= 1) grid.scrollToItem(0) }
    LazyVerticalGrid(
        state = grid,
        columns = GridCells.Adaptive(
            when (category) {
                SearchCategory.APPS, SearchCategory.MUSIC, SearchCategory.TORRENTS -> 300.dp
                SearchCategory.BOOKS -> 96.dp
                SearchCategory.PICTURES -> 150.dp
                SearchCategory.VIDEOS -> 260.dp
            }
        ),
        contentPadding = PaddingValues(start = side, end = side, top = 4.dp, bottom = 24.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(if (inRows) 10.dp else if (category == SearchCategory.PICTURES) 12.dp else 18.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        if (isShort) item(key = "filters", span = { GridItemSpan(maxLineSpan) }) { filterRow(PaddingValues()) }
        if (all.isEmpty() && state.isSearching(category)) {
            items(6) { Placeholder(category) }
        }
        items(results, key = { it.id }) { result ->
            val started = result.id in model.started
            when (category) {
                SearchCategory.APPS, SearchCategory.MUSIC, SearchCategory.TORRENTS ->
                    ResultRow(result, started, result.id in model.quick, { onOpen(result) }, { onDownload(result) })
                SearchCategory.BOOKS -> BookTile(result, started, { onOpen(result) })
                SearchCategory.VIDEOS -> VideoTile(result, started, { onOpen(result) })
                SearchCategory.PICTURES -> PictureTile(result, started, { onOpen(result) })
            }
        }
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column {
                HiddenByFilters(results.size, all.size - results.size, onRemove = { change(filter.copy(chosen = emptyMap())) }, Modifier.padding(top = 12.dp))
                ListEnd(state, category, actions, Modifier)
            }
        }
    }
}

/** What went wrong, if anything, and a way on when the file isn't here. */
@Composable
private fun ListEnd(state: SearchState, category: SearchCategory?, actions: SearchActions, modifier: Modifier) {
    val context = LocalContext.current
    val searching = if (category == null) state.isSearching else state.isSearching(category)
    val found = if (category == null) state.results.isNotEmpty() else state.of(category).isNotEmpty()
    Column(modifier = modifier.fillMaxWidth().padding(top = 20.dp)) {
        if (!searching && !found && noneAnswered(state, category)) {
            Text(tr("Couldn't search"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        } else if (!searching && !found) {
            Text(tr("Nothing found for \"{0}\"", state.query), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Quiet(tr("Try fewer or different words."), Modifier.padding(top = 4.dp), maxLines = 2)
        }
        val problems = problemsOf(state, category)
        problems.forEach { Quiet(it, Modifier.padding(top = 6.dp), maxLines = 3) }
        if (problems.isNotEmpty() && !state.isSearching) {
            val asked = checksOf(state, category)
            if (asked.isNotEmpty()) {
                val checks: HumanChecks = viewModel()
                FilledTonalButton(
                    onClick = { checks.start(asked.values.distinct()) { SearchSession.searchAlso(context, asked.keys.toList()) } },
                    modifier = Modifier.padding(top = 8.dp)
                ) { Text(tr("Do the check")) }
            }
            TextButton(onClick = { SearchSession.retryProblems(context) }) { Text(tr("Retry")) }
        }
        if (category == null || category == SearchCategory.TORRENTS) {
            val sources: SourcesModel = viewModel()
            TextButton(onClick = { sources.open(if (AddedSources.items.value.isEmpty()) SourcesPage.SITES else SourcesPage.LIST) }) {
                Icon(Icons.Filled.Extension, contentDescription = null, modifier = Modifier.padding(end = 8.dp).size(20.dp))
                Text(tr("Add more sources"))
            }
        }
        TextButton(onClick = { actions.searchWeb(state.query) }) {
            Icon(Icons.Filled.Language, contentDescription = null, modifier = Modifier.padding(end = 8.dp).size(20.dp))
            Text(tr("Not here? Search the web"))
        }
    }
}

@Composable
private fun SectionTitle(title: String, action: String?, modifier: Modifier = Modifier, onAction: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = modifier.fillMaxWidth().heightIn(min = 52.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
        if (action != null) TextButton(onClick = onAction) { Text(action) }
    }
}
