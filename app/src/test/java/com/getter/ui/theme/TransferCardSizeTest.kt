package com.getter.ui.theme

import org.junit.Assert.assertEquals
import org.junit.Test

class TransferCardSizeTest {

    @Test
    fun mediumKeepsTheOriginalColumnRule() {
        for (width in 240..2000) {
            val expected = if (width >= 640) 2 else 1
            assertEquals("width $width", expected, TransferCardSize.MEDIUM.columnsFor(width))
        }
    }

    @Test
    fun smallFitsMoreColumnsAndLargeFewer() {
        // Phones in portrait always get one column.
        for (size in TransferCardSize.entries) {
            assertEquals(1, size.columnsFor(360))
            assertEquals(1, size.columnsFor(411))
        }
        // 711dp is a tablet in portrait, 1138dp the same tablet in landscape.
        assertEquals(2, TransferCardSize.SMALL.columnsFor(711))
        assertEquals(2, TransferCardSize.MEDIUM.columnsFor(711))
        assertEquals(1, TransferCardSize.LARGE.columnsFor(711))
        assertEquals(3, TransferCardSize.SMALL.columnsFor(1138))
        assertEquals(2, TransferCardSize.MEDIUM.columnsFor(1138))
        assertEquals(2, TransferCardSize.LARGE.columnsFor(1138))
    }

    @Test
    fun columnsNeverDropAsTheScreenWidens() {
        for (size in TransferCardSize.entries) {
            var previous = 1
            for (width in 240..2000) {
                val columns = size.columnsFor(width)
                assert(columns >= previous) { "$size at $width" }
                previous = columns
            }
        }
    }

    @Test
    fun unknownStoredValueFallsBackToMedium() {
        assertEquals(TransferCardSize.MEDIUM, TransferCardSize.fromName(null))
        assertEquals(TransferCardSize.MEDIUM, TransferCardSize.fromName("HUGE"))
        assertEquals(TransferCardSize.SMALL, TransferCardSize.fromName("small"))
        assertEquals(TransferCardSize.LARGE, TransferCardSize.fromName("LARGE"))
    }
}
