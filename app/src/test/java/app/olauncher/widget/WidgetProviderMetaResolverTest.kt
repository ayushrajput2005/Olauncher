package app.olauncher.widget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetProviderMetaResolverTest {

    @Test
    fun `targetCellWidth and targetCellHeight override dp-based default spans`() {
        val meta = WidgetProviderMetaResolver.fromValues(
            minWidthDp = 120,
            minHeightDp = 120,
            minResizeWidthDp = 100,
            minResizeHeightDp = 80,
            maxResizeWidthDp = 400,
            maxResizeHeightDp = 300,
            resizeMode = HomeWidgetItem.RESIZE_BOTH_COMPAT,
            targetCellWidth = 3,
            targetCellHeight = 2,
            gridColumns = 4,
            gridRows = 8,
        )
        assertEquals(3, meta.defaultColSpan)
        assertEquals(2, meta.defaultRowSpan)
        assertEquals(100, meta.minResizeWidthDp)
        assertEquals(80, meta.minResizeHeightDp)
        assertEquals(400, meta.maxResizeWidthDp)
        assertEquals(300, meta.maxResizeHeightDp)
    }

    @Test
    fun `missing minResize falls back to safe minWidth and minHeight`() {
        val meta = WidgetProviderMetaResolver.fromValues(
            minWidthDp = 180,
            minHeightDp = 110,
            minResizeWidthDp = 0,
            minResizeHeightDp = 0,
            maxResizeWidthDp = 0,
            maxResizeHeightDp = 0,
            resizeMode = HomeWidgetItem.RESIZE_HORIZONTAL_COMPAT,
            targetCellWidth = 0,
            targetCellHeight = 0,
            gridColumns = 4,
            gridRows = 8,
        )
        assertEquals(180, meta.minResizeWidthDp)
        assertEquals(110, meta.minResizeHeightDp)
        assertEquals(3, meta.defaultColSpan)
        assertEquals(2, meta.defaultRowSpan)

        val item = HomeWidgetItem(
            id = "w1",
            type = WidgetType.ANDROID_WIDGET,
            xFraction = 0f,
            yFraction = 0f,
            widthFraction = 0.5f,
            heightFraction = 0.25f,
            resizeMode = meta.resizeMode,
        )
        assertTrue(WidgetLayoutCalculator.canResizeHorizontally(item))
        assertFalse(WidgetLayoutCalculator.canResizeVertically(item))
    }
}
