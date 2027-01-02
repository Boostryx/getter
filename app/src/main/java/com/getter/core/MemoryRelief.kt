package com.getter.core

import android.content.ComponentCallbacks2
import android.content.Context
import android.content.res.Configuration
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** Tells the app when the phone runs out of memory, so it gives back what it can build again instead of being closed. */
object MemoryRelief : ComponentCallbacks2 {
    private val _calls = MutableStateFlow(0)
    private var isListening = false

    /** Goes up by one each time. */
    val calls: StateFlow<Int> = _calls.asStateFlow()

    fun listen(context: Context) {
        if (isListening) return
        isListening = true
        context.applicationContext.registerComponentCallbacks(this)
    }

    /** Not when the app was only left, as it should be as quick as before when it is opened again. */
    @Suppress("DEPRECATION")
    internal fun isShort(level: Int): Boolean = when (level) {
        ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW, ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL,
        ComponentCallbacks2.TRIM_MEMORY_MODERATE, ComponentCallbacks2.TRIM_MEMORY_COMPLETE -> true
        else -> false
    }

    override fun onTrimMemory(level: Int) {
        if (isShort(level)) _calls.update { it + 1 }
    }

    override fun onConfigurationChanged(newConfig: Configuration) = Unit

    @Deprecated("Deprecated in Java")
    override fun onLowMemory() = _calls.update { it + 1 }
}
