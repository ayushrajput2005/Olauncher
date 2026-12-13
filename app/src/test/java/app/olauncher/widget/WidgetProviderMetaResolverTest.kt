package app.olauncher.widget

import android.appwidget.AppWidgetProviderInfo
import app.olauncher.data.Constants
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

    @Test
    fun `home screen widget category filter accepts home widgets and excludes keyguard only`() {
        assertTrue(WidgetPickerDialog.isHomeScreenWidgetCategory(0))
        assertTrue(WidgetPickerDialog.isHomeScreenWidgetCategory(AppWidgetProviderInfo.WIDGET_CATEGORY_HOME_SCREEN))
        assertTrue(
            WidgetPickerDialog.isHomeScreenWidgetCategory(
                AppWidgetProviderInfo.WIDGET_CATEGORY_HOME_SCREEN or AppWidgetProviderInfo.WIDGET_CATEGORY_KEYGUARD
            )
        )
        assertFalse(WidgetPickerDialog.isHomeScreenWidgetCategory(AppWidgetProviderInfo.WIDGET_CATEGORY_KEYGUARD))
    }

    @Test
    fun `hot corner size presets stay within comfortable bounds`() {
        val small = Constants.HotCornerSize.dimensionsDp(Constants.HotCornerSize.SMALL)
        val medium = Constants.HotCornerSize.dimensionsDp(Constants.HotCornerSize.MEDIUM)
        val large = Constants.HotCornerSize.dimensionsDp(Constants.HotCornerSize.LARGE)
        val extraLarge = Constants.HotCornerSize.dimensionsDp(Constants.HotCornerSize.EXTRA_LARGE)
        assertTrue(small.first < medium.first && medium.first < large.first && large.first < extraLarge.first)
        assertTrue(small.second < medium.second && medium.second < large.second && large.second < extraLarge.second)
        assertTrue(small.first >= 100 && small.second >= 92)
        assertTrue(extraLarge.first <= 184 && extraLarge.second <= 168)
    }
}
