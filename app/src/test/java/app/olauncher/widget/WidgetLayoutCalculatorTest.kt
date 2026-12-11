package app.olauncher.widget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetLayoutCalculatorTest {

    @Test
    fun `defaultWidgets contains clock and home apps without grid overlap`() {
        val defaults = WidgetLayoutCalculator.defaultWidgets()
        assertEquals(2, defaults.size)
        val clock = defaults[0]
        val homeApps = defaults[1]
        assertEquals(WidgetType.OLAUNCHER_CLOCK, clock.type)
        assertEquals(WidgetType.OLAUNCHER_HOME_APPS, homeApps.type)

        val clockGrid = GridBounds(clock.col, clock.row, clock.colSpan, clock.rowSpan)
        val homeGrid = GridBounds(homeApps.col, homeApps.row, homeApps.colSpan, homeApps.rowSpan)
        assertFalse(clockGrid.intersects(homeGrid))
    }

    @Test
    fun `computeGridSpec adapts columns and rows to screen dimensions`() {
        val phone = WidgetLayoutCalculator.computeGridSpec(1080, 2200, 3.0f)
        assertEquals(4, phone.columns)
        assertTrue(phone.rows in 5..10)

        val tablet = WidgetLayoutCalculator.computeGridSpec(2400, 1600, 2.0f)
        assertEquals(8, tablet.columns)
        assertTrue(tablet.rows in 5..10)
    }

    @Test
    fun `grid snapping avoids colliding with another widget`() {
        val fixed = HomeWidgetItem(
            id = "fixed",
            type = WidgetType.OLAUNCHER_CLOCK,
            xFraction = 0f,
            yFraction = 0f,
            widthFraction = 1f,
            heightFraction = 0.25f,
            col = 0,
            row = 0,
            colSpan = 4,
            rowSpan = 2,
        )
        val moving = HomeWidgetItem(
            id = "moving",
            type = WidgetType.OLAUNCHER_HOME_APPS,
            xFraction = 0f,
            yFraction = 0.25f,
            widthFraction = 1f,
            heightFraction = 0.25f,
            col = 0,
            row = 2,
            colSpan = 4,
            rowSpan = 2,
        )
        val all = listOf(fixed, moving)
        // Drag moving into row 0 (overlapping fixed)
        val result = WidgetLayoutCalculator.applyRectToItem(
            item = moving,
            rect = PixelRect(0, 0, 1080, 500),
            canvasWidth = 1080,
            canvasHeight = 2000,
            density = 3.0f,
            gridEnabled = true,
            allItems = all,
        )
        val resultBounds = GridBounds(result.col, result.row, result.colSpan, result.rowSpan)
        val fixedBounds = GridBounds(fixed.col, fixed.row, fixed.colSpan, fixed.rowSpan)
        assertFalse(resultBounds.intersects(fixedBounds))
    }

    @Test
    fun `free mode clamps widget inside canvas and respects minimum dimensions`() {
        val item = HomeWidgetItem(
            id = "free",
            type = WidgetType.ANDROID_WIDGET,
            xFraction = 0f,
            yFraction = 0f,
            widthFraction = 0.5f,
            heightFraction = 0.25f,
            minResizeWidthDp = 120,
            minResizeHeightDp = 80,
        )
        val updated = WidgetLayoutCalculator.applyRectToItem(
            item = item,
            rect = PixelRect(-100, 1950, 50, 2200),
            canvasWidth = 1080,
            canvasHeight = 2000,
            density = 2.0f,
            gridEnabled = false,
            allItems = listOf(item),
        )
        val resolved = WidgetLayoutCalculator.resolveRect(
            item = updated,
            canvasWidth = 1080,
            canvasHeight = 2000,
            density = 2.0f,
            gridEnabled = false,
        )
        assertTrue(resolved.left >= 0)
        assertTrue(resolved.top >= 0)
        assertTrue(resolved.right <= 1080)
        assertTrue(resolved.bottom <= 2000)
        assertTrue(resolved.width >= 240)
        assertTrue(resolved.height >= 160)
    }

    @Test
    fun `findPlacementForNewWidget picks open cell`() {
        val grid = GridSpec(4, 8)
        val existing = WidgetLayoutCalculator.defaultWidgets()
        val placement = WidgetLayoutCalculator.findPlacementForNewWidget(2, 1, existing, grid)
        assertNotNull(placement)
        assertEquals(7, placement.row)
    }

    @Test
    fun `grid resize overlapping another widget does not teleport widget`() {
        val topWidget = HomeWidgetItem(
            id = "top",
            type = WidgetType.OLAUNCHER_CLOCK,
            xFraction = 0f,
            yFraction = 0f,
            widthFraction = 1f,
            heightFraction = 0.25f,
            col = 0,
            row = 0,
            colSpan = 4,
            rowSpan = 2,
        )
        val bottomWidget = HomeWidgetItem(
            id = "bottom",
            type = WidgetType.OLAUNCHER_HOME_APPS,
            xFraction = 0f,
            yFraction = 0.25f,
            widthFraction = 1f,
            heightFraction = 0.25f,
            col = 0,
            row = 2,
            colSpan = 4,
            rowSpan = 2,
        )
        // Attempt to resize bottomWidget upward into topWidget's rows
        val resized = WidgetLayoutCalculator.applyRectToItem(
            item = bottomWidget,
            rect = PixelRect(0, 0, 1080, 1000),
            canvasWidth = 1080,
            canvasHeight = 2000,
            density = 3.0f,
            gridEnabled = true,
            allItems = listOf(topWidget, bottomWidget),
            isResizing = true,
        )
        assertEquals(bottomWidget.row, resized.row)
        assertEquals(bottomWidget.rowSpan, resized.rowSpan)
    }

    @Test
    fun `grid mode enforces maxResizeWidthDp and maxResizeHeightDp`() {
        val constrained = HomeWidgetItem(
            id = "c",
            type = WidgetType.ANDROID_WIDGET,
            xFraction = 0f,
            yFraction = 0f,
            widthFraction = 0.5f,
            heightFraction = 0.25f,
            col = 0,
            row = 0,
            colSpan = 2,
            rowSpan = 2,
            minResizeWidthDp = 90,
            minResizeHeightDp = 80,
            maxResizeWidthDp = 180,
            maxResizeHeightDp = 180,
        )
        // Canvas 1080x2000 at 3.0 density => 360dp x 666dp => 4 cols (90dp each) x 7 rows (~95dp each)
        val resized = WidgetLayoutCalculator.applyRectToItem(
            item = constrained,
            rect = PixelRect(0, 0, 1080, 2000),
            canvasWidth = 1080,
            canvasHeight = 2000,
            density = 3.0f,
            gridEnabled = true,
            allItems = listOf(constrained),
            isResizing = true,
        )
        assertTrue(resized.colSpan <= 2)
        assertTrue(resized.rowSpan <= 2)
    }

    @Test
    fun `resize capability flags reflect RESIZE_NONE, HORIZONTAL, VERTICAL, and BOTH`() {
        val base = HomeWidgetItem(
            id = "r",
            type = WidgetType.ANDROID_WIDGET,
            xFraction = 0f,
            yFraction = 0f,
            widthFraction = 0.5f,
            heightFraction = 0.25f,
        )
        val none = base.copy(resizeMode = HomeWidgetItem.RESIZE_NONE_COMPAT)
        assertFalse(WidgetLayoutCalculator.canResizeHorizontally(none))
        assertFalse(WidgetLayoutCalculator.canResizeVertically(none))

        val verticalOnly = base.copy(resizeMode = HomeWidgetItem.RESIZE_VERTICAL_COMPAT)
        assertFalse(WidgetLayoutCalculator.canResizeHorizontally(verticalOnly))
        assertTrue(WidgetLayoutCalculator.canResizeVertically(verticalOnly))

        val both = base.copy(resizeMode = HomeWidgetItem.RESIZE_BOTH_COMPAT)
        assertTrue(WidgetLayoutCalculator.canResizeHorizontally(both))
        assertTrue(WidgetLayoutCalculator.canResizeVertically(both))
    }
}
