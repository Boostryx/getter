package com.getter.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember

/**
 * Scrolls to an item that was just added at the top of a list. A lazy list stays with the item it
 * showed first, so without this the new one is out of sight above it.
 */
@Composable
internal fun ShowNewItemAtTop(allKeys: List<String>, firstKey: String?, scrollToTop: suspend () -> Unit) {
    val known = remember { allKeys.toHashSet() }
    LaunchedEffect(firstKey) {
        val isNew = firstKey != null && firstKey !in known
        known.addAll(allKeys)
        if (isNew) scrollToTop()
    }
}
