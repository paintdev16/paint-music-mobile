package com.example.paintmusic.feature.player

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class AudioOptionRowsTest {
    @Test
    fun regularWidthShowsEveryOptionWithoutHorizontalScrolling() {
        assertEquals(listOf(5, 5), audioOptionRows(count = 10, width = 344, cellWidth = 64))
        assertEquals(listOf(5), audioOptionRows(count = 5, width = 344, cellWidth = 54))
    }

    @Test
    fun narrowWidthAndLargerLabelsWrapIntoBalancedRows() {
        assertEquals(listOf(4, 3, 3), audioOptionRows(count = 10, width = 280, cellWidth = 64))
        assertEquals(listOf(3, 2), audioOptionRows(count = 5, width = 344, cellWidth = 96))
        assertEquals(listOf(1, 1), audioOptionRows(count = 2, width = 90, cellWidth = 100))
    }

    @Test
    fun everyOptionRemainsReachableAtIntermediateWidths() {
        for (width in 0..640) {
            val rows = audioOptionRows(count = 10, width = width, cellWidth = 64)
            assertEquals(10, rows.sum())
            assertTrue(rows.all { it in 1..5 && (it == 1 || it * 64 <= width) })
        }
    }
}
