package com.getter.search

import android.content.Context
import com.getter.search.added.AddedSource
import com.getter.search.added.AddedSources
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class SearchState(
    /** What was searched for; empty before the first search. */
    val query: String = "",
    val results: List<SearchResult> = emptyList(),
    val sources: Map<SearchSource, SourceState> = emptyMap()
) {
    val answered: Int get() = sources.values.count { it != SourceState.Loading }
    val isSearching: Boolean get() = answered < sources.size

    fun of(category: SearchCategory): List<SearchResult> = results.filter { it.category == category }
    fun isSearching(category: SearchCategory): Boolean =
        sources.any { it.key.category == category && it.value == SourceState.Loading }
}

/** The current search. Kept outside the screen, so it carries on and stays while another tab is open. */
object SearchSession {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val lock = Any()
    private var job: Job? = null
    private var answers = HashMap<SearchSource, List<SearchResult>>()

    private val _state = MutableStateFlow(SearchState())
    val state: StateFlow<SearchState> = _state.asStateFlow()

    fun search(context: Context, rawQuery: String) {
        val query = rawQuery.trim().replace(Regex("""\s+"""), " ")
        if (query.isEmpty()) return
        val app = context.applicationContext
        RecentSearches.add(app, query)
        AddedSources.load(app)
        start(app, query, SearchSourceId.entries.filterNot { it.isBackup } + AddedSources.items.value.filter { it.isOn }, keep = false)
        scope.launch { AddedSources.updateOld(app) }
    }

    /** Asks only the sources that gave no answer. */
    fun retryProblems(context: Context) {
        val current = _state.value
        val failed = current.sources.filterValues { it is SourceState.Problem }.keys.toList()
        if (failed.isNotEmpty() && !current.isSearching) start(context.applicationContext, current.query, failed, keep = true)
    }

    /** Asks more [sources] for what is being shown, such as one that was just added. */
    fun searchAlso(context: Context, sources: List<SearchSource>) {
        val current = _state.value
        if (current.query.isEmpty() || sources.isEmpty()) return
        // Those that haven't answered yet start again with them.
        val loading = current.sources.filterValues { it == SourceState.Loading }.keys
        start(context.applicationContext, current.query, (sources + loading).distinct(), keep = true)
    }

    fun clear() {
        synchronized(lock) {
            job?.cancel()
            job = null
            answers = HashMap()
            _state.value = SearchState()
        }
    }

    private fun start(app: Context, query: String, sources: List<SearchSource>, keep: Boolean) = synchronized(lock) {
        job?.cancel()
        // A new map each time: an answer that arrives late for an older search then lands in the old one.
        val collected = if (keep) HashMap(answers) else HashMap()
        answers = collected
        _state.update { old ->
            val loading = sources.associateWith { SourceState.Loading }
            if (keep) old.copy(sources = old.sources + loading) else SearchState(query = query, sources = loading)
        }
        job = scope.launch {
            for (source in sources) launch {
                val answer = try {
                    Result.success(ask(app, source, query))
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Result.failure(e)
                }
                synchronized(lock) {
                    if (answers !== collected) return@launch
                    answer.onSuccess { collected[source] = it }
                    val outcome = answer.fold(
                        onSuccess = { SourceState.Done(it.size) },
                        onFailure = { SourceState.Problem((it as? SearchException)?.problem ?: SearchProblem.FAILED, (it as? SearchException)?.page) }
                    )
                    val merged = mergeResults(query, collected)
                    _state.update { it.copy(results = merged, sources = it.sources + (source to outcome)) }
                }
            }
        }
    }

    internal suspend fun ask(app: Context, source: SearchSource, query: String): List<SearchResult> = when (source) {
        is AddedSource -> AddedSources.search(app, source, query)
        SearchSourceId.F_DROID -> FDroidSource.search(query)
        SearchSourceId.GITHUB -> GitHubSource.search(query)
        SearchSourceId.OPEN_LIBRARY -> OpenLibrarySource.search(query)
        SearchSourceId.ARCHIVE_BOOKS -> ArchiveBooksSource.search(query)
        SearchSourceId.YOUTUBE -> YouTubeSource.search(app, query)
        SearchSourceId.ARCHIVE_VIDEOS -> ArchiveVideosSource.search(query)
        SearchSourceId.ARXIV -> ArxivSource.search(query)
        SearchSourceId.SOUNDCLOUD -> SoundCloudSource.search(app, query)
        SearchSourceId.ARCHIVE_MUSIC -> ArchiveMusicSource.search(query)
        SearchSourceId.COMMONS_SOUNDS -> CommonsSource.sounds(query)
        SearchSourceId.COMMONS_PICTURES -> picturesOf(query)
        SearchSourceId.OPENVERSE -> OpenverseSource.search(query)
        SearchSourceId.ARCHIVE_TORRENTS -> ArchiveTorrentsSource.search(query)
        SearchSourceId.FOSS_TORRENTS -> FossTorrentsSource.search(app, query)
        else -> emptyList()
    }

    private suspend fun picturesOf(query: String): List<SearchResult> = try {
        CommonsSource.pictures(query)
    } catch (e: SearchException) {
        try {
            OpenverseSource.search(query)
        } catch (_: SearchException) {
            throw e
        }
    }

    /** The files of a result, best first. Pages for the video tools have none here: they go to the quality picker. */
    suspend fun filesOf(context: Context, result: SearchResult): List<SearchFile> = if (result.files.isNotEmpty()) result.files else when (result.source) {
        SearchSourceId.F_DROID -> FDroidSource.files(result)
        SearchSourceId.GITHUB -> GitHubSource.files(result)
        SearchSourceId.OPEN_LIBRARY, SearchSourceId.ARCHIVE_BOOKS, SearchSourceId.ARCHIVE_VIDEOS,
        SearchSourceId.ARCHIVE_MUSIC -> ArchiveOrg.files(result)
        is AddedSource -> AddedSources.filesOf(context.applicationContext, result)
        else -> emptyList()
    }
}
