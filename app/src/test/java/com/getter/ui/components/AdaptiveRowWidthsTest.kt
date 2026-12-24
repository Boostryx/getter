package com.getter.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AdaptiveRowWidthsTest {

    @Test
    fun equalWidthsWhenEveryLabelFitsItsShare() {
        // 330 px, 10 px gap: 160 px each.
        assertEquals(listOf(160, 160), adaptiveRowWidths(330, 10, listOf(120, 150)))
    }

    @Test
    fun unequalWidthsWhenLabelsOnlyFitTogether() {
        // "New Incognito Tab" style: one label is wider than half, but both fit side by side.
        val widths = adaptiveRowWidths(330, 10, listOf(200, 100))!!
        assertEquals(listOf(210, 110), widths)
        assertEquals(320, widths.sum())
        assertEquals(true, widths[0] >= 200 && widths[1] >= 100)
    }

    @Test
    fun leftoverPixelsAreSharedWithoutLoss() {
        val widths = adaptiveRowWidths(331, 10, listOf(200, 100))!!
        assertEquals(321, widths.sum())
    }

    @Test
    fun stackedWhenTheLabelsDoNotFitTogether() {
        // "Copy Image URL" next to "Open Image" on a narrow phone at a large font size.
        assertNull(adaptiveRowWidths(330, 10, listOf(170, 160)))
    }

    @Test
    fun singleButtonTakesTheWholeRow() {
        assertEquals(listOf(330), adaptiveRowWidths(330, 10, listOf(140)))
    }

    @Test
    fun emptyRowHasNoWidths() {
        assertEquals(emptyList<Int>(), adaptiveRowWidths(330, 10, emptyList()))
    }
}
