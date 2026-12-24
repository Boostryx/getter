package com.getter.ui.components

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RailLayoutTest {

    @Test
    fun tabletsGetLabelsAndSpreadOutWithTheHeight() {
        val portrait = railLayout(1040.dp, 4, 1f)
        val landscape = railLayout(610.dp, 4, 1f)
        assertTrue(portrait.showLabels && landscape.showLabels)
        assertTrue(portrait.gap > landscape.gap)
        assertEquals(56.dp, portrait.gap)
    }

    @Test
    fun aPhoneOnItsSideGetsIconsOnly() {
        assertFalse(railLayout(330.dp, 4, 1f).showLabels)
    }

    @Test
    fun tabsAlwaysFit() {
        for (height in 260..1400 step 10) for (font in listOf(0.85f, 1f, 1.3f, 2f)) {
            val layout = railLayout(height.dp, 4, font)
            val headers = if (layout.showLabels) layout.headerHeight * 2 else layout.headerHeight
            assertTrue("$height dp, font $font", layout.tabsHeight(4) + headers <= height.dp)
        }
    }
}
