package com.getter.browser

import android.app.ApplicationExitInfo
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PageCrashGuardTest {
    @After
    fun forgetEverything() = PageCrashGuard.keepOnly(emptySet())

    @Test
    fun crashesAreThePagesFault() {
        listOf(
            null,
            ApplicationExitInfo.REASON_CRASH,
            ApplicationExitInfo.REASON_CRASH_NATIVE,
            ApplicationExitInfo.REASON_ANR,
            ApplicationExitInfo.REASON_SIGNALED,
            ApplicationExitInfo.REASON_LOW_MEMORY
        ).forEach { assertTrue("$it", PageCrashGuard.canBeThePagesFault(it)) }
    }

    @Test
    fun closingAndUpdatesAreNot() {
        listOf(
            ApplicationExitInfo.REASON_USER_REQUESTED,
            ApplicationExitInfo.REASON_USER_STOPPED,
            ApplicationExitInfo.REASON_PERMISSION_CHANGE,
            ApplicationExitInfo.REASON_DEPENDENCY_DIED
        ).forEach { assertFalse("$it", PageCrashGuard.canBeThePagesFault(it)) }
    }

    @Test
    fun aPageMayCrashOnceButNotInCircles() {
        PageCrashGuard.pageCrashed("a", 1_000)
        assertFalse(PageCrashGuard.isHeld("a"))
        PageCrashGuard.pageCrashed("b", 2_000)
        assertFalse(PageCrashGuard.isHeld("b"))
        PageCrashGuard.pageCrashed("a", 200_000)
        assertFalse("long after the first time", PageCrashGuard.isHeld("a"))
        PageCrashGuard.pageCrashed("a", 210_000)
        assertTrue(PageCrashGuard.isHeld("a"))
        PageCrashGuard.release("a")
        assertFalse(PageCrashGuard.isHeld("a"))
    }

    @Test
    fun closedTabsAreForgotten() {
        PageCrashGuard.hold("a")
        PageCrashGuard.hold("b")
        PageCrashGuard.keepOnly(setOf("b", "c"))
        assertEquals(setOf("b"), PageCrashGuard.heldTabs.value)
    }
}
