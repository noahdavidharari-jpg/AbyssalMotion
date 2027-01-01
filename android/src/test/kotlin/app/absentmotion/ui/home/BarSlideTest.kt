package app.absentmotion.ui.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BarSlideTest {
    private fun at(x: Float, tools: Boolean = true, rtl: Boolean = false) = BarSlide.tab(x, 400f, tools, rtl)

    @Test fun eachQuarterMapsToItsTabInBarOrder() = assertEquals(listOf<Int?>(0, 3, 1, 2), listOf(50f, 150f, 250f, 350f).map { at(it) })

    @Test fun slidingPastTheEndsKeepsTheEdgeTab() {
        assertEquals(0, at(-80f))
        assertEquals(2, at(900f))
    }

    @Test fun withoutToolsThreeTabsShareTheBar() = assertEquals(listOf<Int?>(0, 3, 1), listOf(60f, 200f, 380f).map { at(it, tools = false) })

    @Test fun rightToLeftMirrorsTheBar() = assertEquals(listOf<Int?>(2, 1, 3, 0), listOf(50f, 150f, 250f, 350f).map { at(it, rtl = true) })

    @Test fun anEmptyBarPicksNothing() = assertNull(BarSlide.tab(10f, 0f, tools = true, rtl = false))
}
