package com.getter.ui.screens

import android.app.Application
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.getter.search.SearchCategory
import com.getter.search.SearchException
import com.getter.search.SearchFile
import com.getter.search.SearchFilter
import com.getter.search.SearchProblem
import com.getter.search.SearchResult
import com.getter.search.SearchSession
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.launch

/** What the Search tab shows. A ViewModel, so it is still there after another tab or a turn of the phone. */
class SearchTabModel(app: Application) : AndroidViewModel(app) {
    var text by mutableStateOf("")

    /** Null shows every category together. */
    var category by mutableStateOf<SearchCategory?>(null)
    var opened by mutableStateOf<SearchResult?>(null)

    /** Counts them, to tell one search from the next. */
    var searches by mutableIntStateOf(0)
        private set
    var overview by mutableStateOf(LazyListState())
        private set
    private val filters = mutableStateMapOf<SearchCategory, SearchFilter>()
    private val grids = mutableStateMapOf<SearchCategory, LazyGridState>()

    /** Results whose download was started here, to show a tick. */
    val started = mutableStateListOf<String>()

    /** Results whose file is being looked up after a tap on their download button. */
    val quick = mutableStateListOf<String>()
    private val files = mutableStateMapOf<String, FilesState>()

    fun gridOf(category: SearchCategory): LazyGridState = grids.getOrPut(category) { LazyGridState() }
    fun filterOf(category: SearchCategory): SearchFilter = filters[category] ?: SearchFilter()

    fun setFilter(category: SearchCategory, filter: SearchFilter) {
        filters[category] = filter
    }

    fun filesOf(result: SearchResult): FilesState? = files[result.id]

    fun loadFiles(result: SearchResult) {
        val known = files[result.id]
        if (known is FilesState.Ready || known == FilesState.Loading) return
        viewModelScope.launch { lookUp(result) }
    }

    /** Downloads the only file at once; with several, or none, the result opens instead. */
    fun downloadBest(result: SearchResult, onDownload: (SearchResult, SearchFile) -> Unit) {
        if (result.id in quick) return
        quick.add(result.id)
        viewModelScope.launch {
            val found = files[result.id] as? FilesState.Ready ?: lookUp(result)
            quick.remove(result.id)
            val only = (found as? FilesState.Ready)?.files?.singleOrNull()
            if (only != null) onDownload(result, only) else opened = result
        }
    }

    private suspend fun lookUp(result: SearchResult): FilesState {
        files[result.id] = FilesState.Loading
        val answer = try {
            FilesState.Ready(SearchSession.filesOf(getApplication(), result))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            FilesState.Problem((e as? SearchException)?.problem ?: SearchProblem.FAILED, (e as? SearchException)?.page)
        }
        files[result.id] = answer
        return answer
    }

    fun onNewSearch() {
        opened = null
        searches++
        overview = LazyListState()
        grids.clear()
        // The order is a habit, but a filter for the last search would hide the results of this one.
        filters.keys.toList().forEach { filters[it] = SearchFilter(order = filterOf(it).order) }
        files.clear()
        quick.clear()
        viewModelScope.coroutineContext.cancelChildren()
    }
}

sealed interface FilesState {
    data object Loading : FilesState
    data class Ready(val files: List<SearchFile>) : FilesState
    /** [page] is the one with the check, for [SearchProblem.HUMAN_CHECK]. */
    data class Problem(val problem: SearchProblem, val page: String? = null) : FilesState
}
