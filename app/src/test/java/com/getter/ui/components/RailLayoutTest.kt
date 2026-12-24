package com.getter.ui.components

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RailLayoutTest {

    @Test
    fun tabsSpreadOutWithTheHeight() {
        val portrait = railLayout(1040.dp, 4)
        val landscape = railLayout(610.dp, 4)
        assertTrue(portrait.roomy && landscape.roomy)
        assertTrue(portrait.gap > landscape.gap)
        assertEquals(48.dp, portrait.gap)
    }

    @Test
    fun aPhoneOnItsSideGetsSmallerTabs() {
        assertFalse(railLayout(330.dp, 4).roomy)
    }

    @Test
    fun tabsAlwaysFit() {
        for (height in 260..1400 step 10) {
            val layout = railLayout(height.dp, 4)
            val headers = if (layout.roomy) layout.headerHeight * 2 else layout.headerHeight
            assertTrue("$height dp", layout.tabsHeight(4) + headers <= height.dp)
        }
    }
}
