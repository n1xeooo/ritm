package com.nixeo.ritm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class ConnectLevelTest {
    @Test
    fun generatedLevelIsTreeCoveringAllCells() {
        for (seed in 0 until 300) {
            for (size in 4..7) {
                val lvl = ConnectLevel.generate(size, Random(seed), maxExits = if (size == 7) 4 else 3)
                val bits = lvl.tiles.sumOf { Integer.bitCount(it) }
                assertEquals("seed $seed size $size: wires", 2 * (size * size - 1), bits)
                assertTrue(lvl.houses.isNotEmpty())
                assertTrue("minMoves", lvl.minMoves > 0)
                assertTrue("source has ${Integer.bitCount(lvl.tiles[lvl.source])} links", Integer.bitCount(lvl.tiles[lvl.source]) >= 1)
            }
        }
    }
}
