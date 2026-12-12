package app.olauncher.widget

import android.appwidget.AppWidgetManager

data class HomeWidgetItem(
    val id: String,
    val type: WidgetType,
    val xFraction: Float,
    val yFraction: Float,
    val widthFraction: Float,
    val heightFraction: Float,
    val col: Int = 0,
    val row: Int = 0,
    val colSpan: Int = 2,
    val rowSpan: Int = 2,
    val appWidgetId: Int = AppWidgetManager.INVALID_APPWIDGET_ID,
    val providerPackage: String = "",
    val providerClass: String = "",
    val label: String = "",
    val minResizeWidthDp: Int = 0,
    val minResizeHeightDp: Int = 0,
    val maxResizeWidthDp: Int = 0,
    val maxResizeHeightDp: Int = 0,
    val resizeMode: Int = RESIZE_BOTH_COMPAT,
    val cornerRadiusDp: Int = 0,
    val borderEnabled: Boolean = false,
    val borderColor: Int = DEFAULT_BORDER_COLOR,
    val borderThicknessDp: Int = DEFAULT_BORDER_THICKNESS_DP,
) {
    fun hasCustomAppearance(): Boolean {
        return cornerRadiusDp != 0 ||
            borderEnabled ||
            borderColor != DEFAULT_BORDER_COLOR ||
            borderThicknessDp != DEFAULT_BORDER_THICKNESS_DP
    }

    fun withDefaultAppearance(): HomeWidgetItem = copy(
        cornerRadiusDp = 0,
        borderEnabled = false,
        borderColor = DEFAULT_BORDER_COLOR,
        borderThicknessDp = DEFAULT_BORDER_THICKNESS_DP,
    )

    fun withAppearance(
        cornerRadiusDp: Int,
        borderEnabled: Boolean,
        borderColor: Int,
        borderThicknessDp: Int,
    ): HomeWidgetItem = copy(
        cornerRadiusDp = coerceCornerRadiusDp(cornerRadiusDp),
        borderEnabled = borderEnabled,
        borderColor = borderColor,
        borderThicknessDp = coerceBorderThicknessDp(borderThicknessDp),
    )

    companion object {
        const val RESIZE_NONE_COMPAT = 0
        const val RESIZE_HORIZONTAL_COMPAT = 1
        const val RESIZE_VERTICAL_COMPAT = 2
        const val RESIZE_BOTH_COMPAT = 3
        const val MAX_CORNER_RADIUS_DP = 40
        const val MIN_BORDER_THICKNESS_DP = 1
        const val MAX_BORDER_THICKNESS_DP = 8
        const val DEFAULT_BORDER_THICKNESS_DP = 2
        const val DEFAULT_BORDER_COLOR = 0xFFFFFFFF.toInt()
        const val DEFAULT_CLOCK_ID = "olauncher_default_clock"
        const val DEFAULT_HOME_APPS_ID = "olauncher_default_home_apps"

        fun coerceCornerRadiusDp(radiusDp: Int): Int {
            return radiusDp.coerceIn(0, MAX_CORNER_RADIUS_DP)
        }

        fun coerceBorderThicknessDp(thicknessDp: Int): Int {
            return thicknessDp.coerceIn(MIN_BORDER_THICKNESS_DP, MAX_BORDER_THICKNESS_DP)
        }
    }
}
