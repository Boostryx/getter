package com.getter.ui.browser

import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import org.junit.Assert.assertEquals
import org.junit.Test

class NextToBarTest {
    private val place = NextToBar(gap = 10, margin = 20)
    private val window = IntSize(1000, 2000)
    private val menu = IntSize(400, 1500)

    @Test
    fun theMenuTouchesTheBarItBelongsTo() {
        val low = IntRect(880, 1900, 980, 2000)
        assertEquals(IntOffset(580, 390), place.calculatePosition(low, window, LayoutDirection.Ltr, menu))
        val high = IntRect(880, 50, 980, 150)
        assertEquals(IntOffset(580, 160), place.calculatePosition(high, window, LayoutDirection.Ltr, menu))
        val left = IntRect(0, 1900, 100, 2000)
        assertEquals(IntOffset(20, 390), place.calculatePosition(left, window, LayoutDirection.Rtl, menu))
    }
}
