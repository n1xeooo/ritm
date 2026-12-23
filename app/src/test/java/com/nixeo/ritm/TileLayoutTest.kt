package com.nixeo.ritm

import androidx.compose.ui.geometry.Offset
import org.junit.Assert.assertEquals
import org.junit.Test

class TileLayoutTest {
    private val h = mapOf("a" to 400, "b" to 100, "c" to 200)
    private val abc = listOf("a", "b", "c")
    private fun drag(order: List<String>, id: String, x: Float, y: Float, columns: Int = 1) =
        TileLayout.reorder(order, id, Offset(x, y), h, columns, 100, 10)

    @Test
    fun columnUsesOwnHeights() {
        val s = TileLayout.slots(abc, h, 1, 100, 10)
        assertEquals(listOf(0f, 410f, 520f), abc.map { s.getValue(it).y })
    }

    @Test
    fun swapsAfterNeighbourMiddleAndDoesNotFlicker() {
        assertEquals(abc, drag(abc, "a", 0f, 40f))
        val once = drag(abc, "a", 0f, 70f) // низ 470 — за серединой «b» (460)
        assertEquals(listOf("b", "a", "c"), once)
        assertEquals(once, drag(once, "a", 0f, 70f))
        assertEquals(listOf("c", "a", "b"), drag(abc, "c", 0f, -5f))
    }

    @Test
    fun gridTakesNearestCell() {
        val four = listOf("a", "b", "c", "d")
        val same = four.associateWith { 100 }
        assertEquals(listOf("d", "a", "b", "c"), TileLayout.reorder(four, "d", Offset(5f, 5f), same, 2, 100, 10))
        assertEquals(four, TileLayout.reorder(four, "d", Offset(100f, 100f), same, 2, 100, 10))
    }
}
