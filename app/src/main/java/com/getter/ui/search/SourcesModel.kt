package com.getter.ui.search

import android.app.Application
import android.net.Uri
import android.provider.OpenableColumns
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.getter.search.SearchException
import com.getter.search.SearchSession
import com.getter.search.added.AddedSource
import com.getter.search.added.AddedSources
import com.getter.search.added.Candidate
import com.getter.search.added.ListedSite
import com.getter.search.added.NoSource
import com.getter.search.added.SiteList
import com.getter.search.added.SourceCheck
import com.getter.search.added.SourceChecker
import com.getter.search.readAll
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class SourcesPage { LIST, SITES, GUIDE, ADD }

/** The list of sites to choose from. */
internal sealed interface SitesState {
    /** [progress] goes from 0 to 1. */
    data class Loading(val progress: Float) : SitesState
    data class Ready(val sites: List<ListedSite>) : SitesState
    data object Failed : SitesState
}

/** The window for a person's own sources. A ViewModel, so that a check carries on when the phone is turned. */
class SourcesModel(app: Application) : AndroidViewModel(app) {
    /** Null while the window is closed. */
    var page by mutableStateOf<SourcesPage?>(null)
        private set
    private var before = emptyList<SourcesPage>()

    var link by mutableStateOf("")
        private set
    var apiKey by mutableStateOf("")

    /** The server at [link] asked for its key. */
    var wantsKey by mutableStateOf(false)
        private set

    /** The name of the file that was opened, when it isn't a link. */
    var fileName by mutableStateOf<String?>(null)
        private set
    var isChecking by mutableStateOf(false)
        private set
    var check by mutableStateOf<SourceCheck?>(null)
        private set

    /** Sources whose file is being updated. */
    var updating by mutableStateOf(emptySet<String>())
        private set
    private var file: Uri? = null
    private var job: Job? = null

    internal var sites by mutableStateOf<SitesState>(SitesState.Loading(0f))
        private set

    /** Sites from the list that are being tried now. */
    var trying by mutableStateOf(emptySet<String>())
        private set

    /** What came of trying a site from the list that isn't added yet. */
    internal var outcomes by mutableStateOf(emptyMap<String, SourceCheck>())
        private set
    private var sitesJob: Job? = null

    fun open(first: SourcesPage) {
        before = emptyList()
        page = first
        if (first == SourcesPage.SITES) loadSites()
        viewModelScope.launch(Dispatchers.IO) { AddedSources.load(getApplication()) }
    }

    /** Tries the site's file behind [link], or shows the list of sites. */
    fun openFor(link: String?) {
        open(if (link == null) SourcesPage.SITES else SourcesPage.ADD)
        if (link != null) checkLink(link)
    }

    fun goTo(next: SourcesPage) {
        if (page == SourcesPage.LIST) reset()
        before = before + listOfNotNull(page)
        page = next
        if (next == SourcesPage.SITES) loadSites()
    }

    fun loadSites() {
        if (sites is SitesState.Ready || sitesJob?.isActive == true) return
        sites = SitesState.Loading(0f)
        sitesJob = viewModelScope.launch {
            sites = try {
                SitesState.Ready(SiteList.load(getApplication()) { done -> viewModelScope.launch { if (sites is SitesState.Loading) sites = SitesState.Loading(done) } })
            } catch (_: SearchException) {
                SitesState.Failed
            }
        }
    }

    /** Tries a site from the list, and adds it when it works. */
    internal fun addListed(site: ListedSite) {
        if (site.id in trying) return
        trying = trying + site.id
        outcomes = outcomes - site.id
        viewModelScope.launch {
            val answer = withContext(Dispatchers.Default) { SourceChecker.checkFile(getApplication(), site.text, site.link) }
            if (answer is SourceCheck.Works) save(answer.candidate) else outcomes = outcomes + (site.id to answer)
            trying = trying - site.id
        }
    }

    internal fun addAnyway(site: ListedSite) {
        val answer = outcomes[site.id] as? SourceCheck.NotNow ?: return
        viewModelScope.launch {
            save(answer.candidate)
            outcomes = outcomes - site.id
        }
    }

    private suspend fun save(candidate: Candidate) {
        withContext(Dispatchers.IO) { AddedSources.add(getApplication(), candidate.source, candidate.siteFile) }
        SearchSession.searchAlso(getApplication(), listOf(candidate.source))
    }

    val canGoBack: Boolean get() = before.isNotEmpty()

    fun back() {
        page = before.lastOrNull()
        before = before.dropLast(1)
        if (page == null) reset()
    }

    fun close() {
        page = null
        before = emptyList()
        reset()
    }

    fun type(text: String) {
        reset()
        link = text
    }

    fun checkLink(text: String = link) {
        if (text != link) type(text.trim())
        if (link.isBlank()) return
        run { SourceChecker.checkLink(getApplication(), link, apiKey) }
    }

    fun tryAgain() {
        file?.let(::checkFile) ?: checkLink()
    }

    fun checkFile(uri: Uri) {
        reset()
        file = uri
        run {
            val app = getApplication<Application>()
            val text = withContext(Dispatchers.IO) {
                fileName = nameOf(uri)
                try {
                    app.contentResolver.openInputStream(uri)?.readAll(MAX_FILE_BYTES)?.toString(Charsets.UTF_8)
                } catch (_: IOException) {
                    null
                } catch (_: SecurityException) {
                    null
                }
            }
            if (text == null) SourceCheck.No(NoSource.UNREADABLE) else SourceChecker.checkFile(app, text, link = "")
        }
    }

    /** Adds what was checked, and shows it in the list. */
    fun add() {
        val candidate = when (val checked = check) {
            is SourceCheck.Works -> checked.candidate
            is SourceCheck.NotNow -> checked.candidate
            else -> return
        }
        viewModelScope.launch {
            save(candidate)
            reset()
            before = emptyList()
            page = SourcesPage.LIST
        }
    }

    fun setOn(source: AddedSource, isOn: Boolean) = change { AddedSources.setOn(getApplication(), source, isOn) }
    fun remove(source: AddedSource) = change { AddedSources.remove(getApplication(), source) }

    fun update(source: AddedSource, onDone: (Boolean) -> Unit) {
        if (source.key in updating) return
        updating = updating + source.key
        viewModelScope.launch {
            val done = AddedSources.update(getApplication(), source)
            updating = updating - source.key
            onDone(done)
        }
    }

    private fun change(block: () -> Unit) {
        viewModelScope.launch(Dispatchers.IO) { block() }
    }

    private fun run(check: suspend () -> SourceCheck) {
        job?.cancel()
        this.check = null
        isChecking = true
        job = viewModelScope.launch {
            val answer = withContext(Dispatchers.Default) { check() }
            this@SourcesModel.check = answer
            if (answer is SourceCheck.NeedsKey) wantsKey = true
            isChecking = false
        }
    }

    fun reset() {
        job?.cancel()
        isChecking = false
        check = null
        link = ""
        apiKey = ""
        wantsKey = false
        fileName = null
        file = null
    }

    private fun nameOf(uri: Uri): String? =
        getApplication<Application>().contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { if (it.moveToFirst()) it.getString(0) else null }

    private companion object {
        const val MAX_FILE_BYTES = 1024 * 1024
    }
}
