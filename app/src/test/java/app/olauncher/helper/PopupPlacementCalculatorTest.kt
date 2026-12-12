package app.olauncher.helper

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PopupPlacementCalculatorTest {

    @Test
    fun `opens downward when space below anchor is sufficient`() {
        val placement = PopupPlacementCalculator.compute(
            anchorLeft = 600,
            anchorTop = 400,
            anchorRight = 980,
            anchorBottom = 480,
            popupWidth = 320,
            popupHeight = 360,
            usableLeft = 20,
            usableTop = 80,
            usableRight = 1060,
            usableBottom = 2250,
            alignEnd = true,
        )
        assertFalse(placement.openUpward)
        assertEquals(480, placement.y)
        assertEquals(980 - 320, placement.x)
        assertEquals(360, placement.height)
    }

    @Test
    fun `opens upward above anchor when near three-button navigation bar`() {
        // Anchor is near y=1950, nav bar starts at usableBottom=2250 (below=250 < popupHeight=360)
        val placement = PopupPlacementCalculator.compute(
            anchorLeft = 720,
            anchorTop = 1920,
            anchorRight = 1000,
            anchorBottom = 2000,
            popupWidth = 320,
            popupHeight = 360,
            usableLeft = 20,
            usableTop = 80,
            usableRight = 1060,
            usableBottom = 2250,
            alignEnd = true,
        )
        assertTrue(placement.openUpward)
        assertEquals(1920 - 360, placement.y)
        assertTrue(placement.y + placement.height <= 2250)
    }

    @Test
    fun `clamps start-aligned popup away from left screen edge`() {
        val placement = PopupPlacementCalculator.compute(
            anchorLeft = 4,
            anchorTop = 60,
            anchorRight = 140,
            anchorBottom = 140,
            popupWidth = 420,
            popupHeight = 400,
            usableLeft = 24,
            usableTop = 80,
            usableRight = 1056,
            usableBottom = 2250,
            alignEnd = false,
        )
        assertEquals(24, placement.x)
        assertTrue(placement.y >= 80)
    }
}
