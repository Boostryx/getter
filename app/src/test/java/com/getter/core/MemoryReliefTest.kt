package com.getter.core

import android.content.ComponentCallbacks2
import org.junit.Assert.assertEquals
import org.junit.Test

class MemoryReliefTest {
    @Suppress("DEPRECATION")
    @Test
    fun `gives memory back when the phone is short of it, not when the app is only left`() {
        val before = MemoryRelief.calls.value
        MemoryRelief.onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN)
        MemoryRelief.onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_BACKGROUND)
        MemoryRelief.onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_RUNNING_MODERATE)
        assertEquals(before, MemoryRelief.calls.value)
        MemoryRelief.onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW)
        MemoryRelief.onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_COMPLETE)
        assertEquals(before + 2, MemoryRelief.calls.value)
    }
}
