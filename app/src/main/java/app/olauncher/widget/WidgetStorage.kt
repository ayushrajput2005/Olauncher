package app.olauncher.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import androidx.core.content.edit
import org.json.JSONArray
import org.json.JSONObject

class WidgetStorage(context: Context) {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun loadOrInitializeWidgets(): List<HomeWidgetItem> {
        if (!prefs.getBoolean(KEY_INITIALIZED, false)) {
            val defaults = WidgetLayoutCalculator.defaultWidgets()
            saveWidgets(defaults)
            prefs.edit { putBoolean(KEY_INITIALIZED, true) }
            return defaults
        }
        val raw = prefs.getString(KEY_WIDGETS_JSON, null) ?: return emptyList()
        return deserializeWidgets(raw)
    }

    fun saveWidgets(items: List<HomeWidgetItem>) {
        val json = serializeWidgets(items)
        prefs.edit {
            putString(KEY_WIDGETS_JSON, json)
            putBoolean(KEY_INITIALIZED, true)
        }
    }

    fun resetToDefault(): List<HomeWidgetItem> {
        val defaults = WidgetLayoutCalculator.defaultWidgets()
        saveWidgets(defaults)
        return defaults
    }

    companion object {
        private const val PREFS_NAME = "app.olauncher.widgets"
        private const val KEY_INITIALIZED = "WIDGETS_INITIALIZED"
        private const val KEY_WIDGETS_JSON = "WIDGETS_JSON"

        fun serializeWidgets(items: List<HomeWidgetItem>): String {
            val array = JSONArray()
            for (item in items) {
                val obj = JSONObject().apply {
                    put("id", item.id)
                    put("type", item.type.name)
                    put("xFraction", item.xFraction.toDouble())
                    put("yFraction", item.yFraction.toDouble())
                    put("widthFraction", item.widthFraction.toDouble())
                    put("heightFraction", item.heightFraction.toDouble())
                    put("col", item.col)
                    put("row", item.row)
                    put("colSpan", item.colSpan)
                    put("rowSpan", item.rowSpan)
                    put("appWidgetId", item.appWidgetId)
                    put("providerPackage", item.providerPackage)
                    put("providerClass", item.providerClass)
                    put("label", item.label)
                    put("minResizeWidthDp", item.minResizeWidthDp)
                    put("minResizeHeightDp", item.minResizeHeightDp)
                    put("maxResizeWidthDp", item.maxResizeWidthDp)
                    put("maxResizeHeightDp", item.maxResizeHeightDp)
                    put("resizeMode", item.resizeMode)
                    put("cornerRadiusDp", item.cornerRadiusDp)
                    put("borderEnabled", item.borderEnabled)
                    put("borderColor", item.borderColor)
                    put("borderThicknessDp", item.borderThicknessDp)
                }
                array.put(obj)
            }
            return array.toString()
        }

        fun deserializeWidgets(json: String): List<HomeWidgetItem> {
            val result = mutableListOf<HomeWidgetItem>()
            try {
                val array = JSONArray(json)
                for (i in 0 until array.length()) {
                    val obj = array.optJSONObject(i) ?: continue
                    val id = obj.optString("id")
                    val typeName = obj.optString("type")
                    val type = runCatching { WidgetType.valueOf(typeName) }.getOrNull() ?: continue
                    if (id.isBlank()) continue
                    result.add(
                        HomeWidgetItem(
                            id = id,
                            type = type,
                            xFraction = obj.optDouble("xFraction", 0.0).toFloat().coerceIn(0f, 1f),
                            yFraction = obj.optDouble("yFraction", 0.0).toFloat().coerceIn(0f, 1f),
                            widthFraction = obj.optDouble("widthFraction", 0.5).toFloat().coerceIn(0.05f, 1f),
                            heightFraction = obj.optDouble("heightFraction", 0.25).toFloat().coerceIn(0.05f, 1f),
                            col = obj.optInt("col", 0).coerceAtLeast(0),
                            row = obj.optInt("row", 0).coerceAtLeast(0),
                            colSpan = obj.optInt("colSpan", 2).coerceAtLeast(1),
                            rowSpan = obj.optInt("rowSpan", 2).coerceAtLeast(1),
                            appWidgetId = obj.optInt("appWidgetId", AppWidgetManager.INVALID_APPWIDGET_ID),
                            providerPackage = obj.optString("providerPackage", ""),
                            providerClass = obj.optString("providerClass", ""),
                            label = obj.optString("label", ""),
                            minResizeWidthDp = obj.optInt("minResizeWidthDp", 0),
                            minResizeHeightDp = obj.optInt("minResizeHeightDp", 0),
                            maxResizeWidthDp = obj.optInt("maxResizeWidthDp", 0),
                            maxResizeHeightDp = obj.optInt("maxResizeHeightDp", 0),
                            resizeMode = obj.optInt("resizeMode", HomeWidgetItem.RESIZE_BOTH_COMPAT),
                            cornerRadiusDp = HomeWidgetItem.coerceCornerRadiusDp(
                                obj.optInt("cornerRadiusDp", 0)
                            ),
                            borderEnabled = obj.optBoolean("borderEnabled", false),
                            borderColor = obj.optInt("borderColor", HomeWidgetItem.DEFAULT_BORDER_COLOR),
                            borderThicknessDp = HomeWidgetItem.coerceBorderThicknessDp(
                                obj.optInt("borderThicknessDp", HomeWidgetItem.DEFAULT_BORDER_THICKNESS_DP)
                            ),
                        )
                    )
                }
            } catch (_: Exception) {
                return emptyList()
            }
            return result
        }
    }
}
