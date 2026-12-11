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
) {
    companion object {
        const val RESIZE_NONE_COMPAT = 0
        const val RESIZE_HORIZONTAL_COMPAT = 1
        const val RESIZE_VERTICAL_COMPAT = 2
        const val RESIZE_BOTH_COMPAT = 3
        const val DEFAULT_CLOCK_ID = "olauncher_default_clock"
        const val DEFAULT_HOME_APPS_ID = "olauncher_default_home_apps"
    }
}
