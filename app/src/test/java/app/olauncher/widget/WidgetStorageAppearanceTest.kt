package app.olauncher.widget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetStorageAppearanceTest {

    @Test
    fun withAppearance_preservesAndCoercesIndependentPerWidgetValues() {
        val baseClock = HomeWidgetItem(
            id = "clock_1",
            type = WidgetType.OLAUNCHER_CLOCK,
            xFraction = 0.0f,
            yFraction = 0.0f,
            widthFraction = 1.0f,
            heightFraction = 0.25f,
        )
        val baseWidget = HomeWidgetItem(
            id = "android_1",
            type = WidgetType.ANDROID_WIDGET,
            xFraction = 0.0f,
            yFraction = 0.3f,
            widthFraction = 0.5f,
            heightFraction = 0.25f,
            appWidgetId = 42,
        )

        val styledClock = baseClock.withAppearance(
            cornerRadiusDp = 24,
            borderEnabled = true,
            borderColor = 0xFF64B5F6.toInt(),
            borderThicknessDp = 4,
        )

        assertEquals(24, styledClock.cornerRadiusDp)
        assertTrue(styledClock.borderEnabled)
        assertEquals(0xFF64B5F6.toInt(), styledClock.borderColor)
        assertEquals(4, styledClock.borderThicknessDp)
        assertTrue(styledClock.hasCustomAppearance())

        assertEquals(0, baseWidget.cornerRadiusDp)
        assertFalse(baseWidget.borderEnabled)
        assertEquals(HomeWidgetItem.DEFAULT_BORDER_COLOR, baseWidget.borderColor)
        assertEquals(HomeWidgetItem.DEFAULT_BORDER_THICKNESS_DP, baseWidget.borderThicknessDp)
        assertFalse(baseWidget.hasCustomAppearance())
    }

    @Test
    fun coerceAppearance_clampsOutOfRangeCornerRadiusAndBorderThickness() {
        val base = HomeWidgetItem(
            id = "clamped_widget",
            type = WidgetType.ANDROID_WIDGET,
            xFraction = 0.0f,
            yFraction = 0.25f,
            widthFraction = 0.5f,
            heightFraction = 0.25f,
        )

        val upperClamped = base.withAppearance(
            cornerRadiusDp = 999,
            borderEnabled = true,
            borderColor = 0xFFFFB74D.toInt(),
            borderThicknessDp = 99,
        )
        assertEquals(HomeWidgetItem.MAX_CORNER_RADIUS_DP, upperClamped.cornerRadiusDp)
        assertEquals(HomeWidgetItem.MAX_BORDER_THICKNESS_DP, upperClamped.borderThicknessDp)

        val lowerClamped = base.withAppearance(
            cornerRadiusDp = -12,
            borderEnabled = false,
            borderColor = HomeWidgetItem.DEFAULT_BORDER_COLOR,
            borderThicknessDp = -5,
        )
        assertEquals(0, lowerClamped.cornerRadiusDp)
        assertEquals(HomeWidgetItem.MIN_BORDER_THICKNESS_DP, lowerClamped.borderThicknessDp)
    }

    @Test
    fun withDefaultAppearance_resetsAllStyleFieldsWithoutChangingPosition() {
        val styled = HomeWidgetItem(
            id = "custom_1",
            type = WidgetType.ANDROID_WIDGET,
            xFraction = 0.25f,
            yFraction = 0.5f,
            widthFraction = 0.5f,
            heightFraction = 0.25f,
            col = 1,
            row = 3,
            colSpan = 2,
            rowSpan = 2,
            cornerRadiusDp = 18,
            borderEnabled = true,
            borderColor = 0xFFE57373.toInt(),
            borderThicknessDp = 6,
        )

        val reset = styled.withDefaultAppearance()
        assertFalse(reset.hasCustomAppearance())
        assertEquals(0, reset.cornerRadiusDp)
        assertFalse(reset.borderEnabled)
        assertEquals(1, reset.col)
        assertEquals(3, reset.row)
    }
}
