package com.nixeo.ritm

import org.junit.Assert.assertEquals
import org.junit.Test

class TabSlideTest {
    /** Резкий рывок к краю уводил положение за крайнюю вкладку, и приложение падало. */
    @Test
    fun neverLeavesTheBar() {
        assertEquals(listOf(0), TabSlide.pagesAt(-0.4f, 4))
        assertEquals(listOf(4), TabSlide.pagesAt(4.3f, 4))
        assertEquals(listOf(1, 2), TabSlide.pagesAt(1.5f, 4))
        assertEquals(listOf(2), TabSlide.pagesAt(2f, 4))
        val slide = TabSlide(0)
        assertEquals(0f, slide.pos.lowerBound)
        assertEquals(Tabs.order.lastIndex.toFloat(), slide.pos.upperBound)
    }
}
