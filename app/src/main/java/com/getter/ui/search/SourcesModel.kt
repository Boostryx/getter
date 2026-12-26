package com.getter.ui.search

import android.app.Application
import android.net.Uri
import android.provider.OpenableColumns
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.getter.search.SearchSession
import com.getter.search.added.AddedSource
import com.getter.search.added.AddedSources
import com.getter.search.added.NoSource
import com.getter.search.added.SourceCheck
import com.getter.search.added.SourceChecker
import com.getter.search.readAll
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class SourcesPage { LIST, GUIDE, ADD }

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

    fun open(first: SourcesPage) {
        before = emptyList()
        page = first
        viewModelScope.launch(Dispatchers.IO) { AddedSources.load(getApplication()) }
    }

    fun goTo(next: SourcesPage) {
        if (page == SourcesPage.LIST) reset()
        before = before + listOfNotNull(page)
        page = next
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
        run { SourceChecker.checkLink(link, apiKey) }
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
            if (text == null) SourceCheck.No(NoSource.UNREADABLE) else SourceChecker.checkFile(text, link = "")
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
            withContext(Dispatchers.IO) { AddedSources.add(getApplication(), candidate.source, candidate.siteFile) }
            SearchSession.searchAlso(getApplication(), candidate.source)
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
