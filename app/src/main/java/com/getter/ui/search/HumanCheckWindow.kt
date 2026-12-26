package com.getter.ui.search

import android.webkit.WebView
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.ViewModel
import com.getter.core.tr
import com.getter.search.added.SiteAsker
import com.getter.search.added.SiteBrowser

/** A site that shows its results only after a check that a person is there. [page] is where it does it. */
internal data class SiteCheck(val name: String, val page: String)

/** The checks to go through, one after another. */
internal class HumanChecks : ViewModel() {
    var waiting by mutableStateOf(emptyList<SiteCheck>())
        private set

    /** The first of [waiting] can't be opened. */
    var isUnreachable by mutableStateOf(false)
        private set
    private var hasPassed = false
    private var whenPassed: () -> Unit = {}

    /** [whenPassed] is called at the end, when at least one check was passed. */
    fun start(checks: List<SiteCheck>, whenPassed: () -> Unit) {
        hasPassed = false
        isUnreachable = false
        this.whenPassed = whenPassed
        waiting = checks
    }

    fun onAnswer(check: SiteCheck, isPassed: Boolean) {
        if (waiting.firstOrNull() != check) return
        if (isPassed) {
            SiteAsker.onChecked(check.page)
            hasPassed = true
            next()
        } else {
            isUnreachable = true
        }
    }

    fun next() {
        isUnreachable = false
        waiting = waiting.drop(1)
        if (waiting.isEmpty()) finish()
    }

    fun stop() {
        waiting = emptyList()
        finish()
    }

    private fun finish() {
        if (hasPassed) whenPassed()
        hasPassed = false
        whenPassed = {}
    }
}

/** Shows a site's own check. It often finishes by itself, and the window then closes. Shows nothing without a check. */
@Composable
internal fun HumanCheckWindow(checks: HumanChecks) {
    val check = checks.waiting.firstOrNull() ?: return
    Dialog(onDismissRequest = checks::stop, properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = false)) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier.padding(16.dp).widthIn(max = 560.dp).fillMaxWidth().fillMaxHeight(0.8f).heightIn(max = 720.dp)
        ) {
            Column(modifier = Modifier.padding(top = 20.dp)) {
                Text(
                    tr("Check from {0}", check.name),
                    style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 20.dp)
                )
                Quiet(
                    if (checks.isUnreachable) tr("Couldn't reach {0}. It may be down, or blocked on your network.", check.name)
                    else tr("The site wants to see that you're human. Wait a moment, and do what it asks if it needs a tap. This window then closes by itself."),
                    Modifier.padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 12.dp), maxLines = 6
                )
                if (!checks.isUnreachable) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    if (!checks.isUnreachable) key(check) { CheckPage(check) { checks.onAnswer(check, it) } }
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)
                ) {
                    if (checks.waiting.size > 1) {
                        TextButton(onClick = checks::stop) { Text(tr("Cancel")) }
                        Button(onClick = checks::next) { Text(tr("Next site ({0} left)", checks.waiting.size - 1)) }
                    } else {
                        TextButton(onClick = checks::stop) { Text(tr("Close")) }
                    }
                }
            }
        }
    }
}

@Composable
private fun CheckPage(check: SiteCheck, onAnswer: (Boolean) -> Unit) {
    AndroidView(
        factory = { context -> SiteBrowser.checkView(context, check.page, onAnswer).apply { loadUrl(check.page) } },
        onRelease = WebView::destroy,
        modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(0.dp))
    )
}
