package app.olauncher.widget

import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.util.SizeF
import android.view.Gravity
import android.view.View
import android.widget.TextView
import app.olauncher.R
import app.olauncher.helper.getColorFromAttr
import kotlin.math.ceil

class OlauncherAppWidgetHostView(context: Context) : AppWidgetHostView(context) {
    override fun getErrorView(): View {
        val info = appWidgetInfo
        val providerLabel = info?.let {
            runCatching { it.loadLabel(context.packageManager) }.getOrNull()
        }?.takeIf { it.isNotBlank() }
        val pkg = info?.provider?.packageName
        val message = when {
            providerLabel != null && pkg != null ->
                context.getString(R.string.widget_load_error_detail, providerLabel, pkg)
            providerLabel != null ->
                context.getString(R.string.widget_load_error_named, providerLabel)
            else -> context.getString(R.string.widget_load_error)
        }
        return TextView(context).apply {
            text = message
            gravity = Gravity.CENTER
            textSize = 12f
            val isNight = (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
            val attrColor = context.getColorFromAttr(R.attr.primaryColorTrans80)
            setTextColor(if (attrColor != 0) attrColor else if (isNight) 0xCCFFFFFF.toInt() else 0xCC000000.toInt())
            setBackgroundResource(R.drawable.rounded_rect_shade_color)
            val pad = (12 * resources.displayMetrics.density).toInt()
            setPadding(pad, pad, pad, pad)
        }
    }
}

class OlauncherAppWidgetHost(
    context: Context,
    hostId: Int = HOST_ID,
) : AppWidgetHost(context, hostId) {

    override fun onCreateView(
        context: Context,
        appWidgetId: Int,
        appWidget: AppWidgetProviderInfo?,
    ): AppWidgetHostView {
        return OlauncherAppWidgetHostView(context)
    }

    companion object {
        const val HOST_ID = 0x4F4C5748 // "OLWH"

        /**
         * Creates a non-AppCompat Context backed by ApplicationContext (keeping the active
         * day/night uiMode) so third-party RemoteViews inflate framework widgets rather than
         * AppCompatViewInflater subclasses that fail RemoteViews reflection checks.
         */
        fun createHostContext(context: Context): Context {
            val appContext = context.applicationContext
            val currentNight = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
            val hostConfig = Configuration(appContext.resources.configuration).apply {
                uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or currentNight
            }
            return appContext.createConfigurationContext(hostConfig)
        }
    }
}

data class WidgetProviderMeta(
    val minWidthDp: Int,
    val minHeightDp: Int,
    val minResizeWidthDp: Int,
    val minResizeHeightDp: Int,
    val maxResizeWidthDp: Int,
    val maxResizeHeightDp: Int,
    val resizeMode: Int,
    val defaultColSpan: Int,
    val defaultRowSpan: Int,
)

object WidgetProviderMetaResolver {

    fun fromValues(
        minWidthDp: Int,
        minHeightDp: Int,
        minResizeWidthDp: Int,
        minResizeHeightDp: Int,
        maxResizeWidthDp: Int,
        maxResizeHeightDp: Int,
        resizeMode: Int,
        targetCellWidth: Int,
        targetCellHeight: Int,
        gridColumns: Int,
        gridRows: Int,
    ): WidgetProviderMeta {
        val safeMinW = minWidthDp.coerceAtLeast(WidgetLayoutCalculator.MIN_WIDGET_WIDTH_DP)
        val safeMinH = minHeightDp.coerceAtLeast(WidgetLayoutCalculator.MIN_WIDGET_HEIGHT_DP)
        val effectiveMinResizeW = when {
            minResizeWidthDp > 0 -> minResizeWidthDp.coerceAtLeast(48)
            else -> safeMinW
        }
        val effectiveMinResizeH = when {
            minResizeHeightDp > 0 -> minResizeHeightDp.coerceAtLeast(48)
            else -> safeMinH
        }
        val colSpan = if (targetCellWidth > 0) {
            targetCellWidth
        } else {
            ceil(safeMinW / 80f).toInt()
        }.coerceIn(1, gridColumns)
        val rowSpan = if (targetCellHeight > 0) {
            targetCellHeight
        } else {
            ceil(safeMinH / 88f).toInt()
        }.coerceIn(1, gridRows)

        return WidgetProviderMeta(
            minWidthDp = safeMinW,
            minHeightDp = safeMinH,
            minResizeWidthDp = effectiveMinResizeW,
            minResizeHeightDp = effectiveMinResizeH,
            maxResizeWidthDp = maxResizeWidthDp.coerceAtLeast(0),
            maxResizeHeightDp = maxResizeHeightDp.coerceAtLeast(0),
            resizeMode = resizeMode,
            defaultColSpan = colSpan,
            defaultRowSpan = rowSpan,
        )
    }

    fun resolve(
        info: AppWidgetProviderInfo,
        density: Float,
        gridSpec: GridSpec,
    ): WidgetProviderMeta {
        val safeDensity = density.coerceAtLeast(1f)
        val minWidthDp = (info.minWidth / safeDensity).toInt()
        val minHeightDp = (info.minHeight / safeDensity).toInt()
        val minResizeWidthDp = (info.minResizeWidth / safeDensity).toInt()
        val minResizeHeightDp = (info.minResizeHeight / safeDensity).toInt()
        val maxResizeWidthDp = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            (info.maxResizeWidth / safeDensity).toInt()
        } else {
            0
        }
        val maxResizeHeightDp = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            (info.maxResizeHeight / safeDensity).toInt()
        } else {
            0
        }
        val targetCellW = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) info.targetCellWidth else 0
        val targetCellH = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) info.targetCellHeight else 0

        return fromValues(
            minWidthDp = minWidthDp,
            minHeightDp = minHeightDp,
            minResizeWidthDp = minResizeWidthDp,
            minResizeHeightDp = minResizeHeightDp,
            maxResizeWidthDp = maxResizeWidthDp,
            maxResizeHeightDp = maxResizeHeightDp,
            resizeMode = info.resizeMode,
            targetCellWidth = targetCellW,
            targetCellHeight = targetCellH,
            gridColumns = gridSpec.columns,
            gridRows = gridSpec.rows,
        )
    }

    private val appliedSizeDpCache = mutableMapOf<Int, Pair<Int, Int>>()

    fun clearSizeCache(appWidgetId: Int) {
        appliedSizeDpCache.remove(appWidgetId)
    }

    fun clearAllSizeCache() {
        appliedSizeDpCache.clear()
    }

    @Suppress("DEPRECATION")
    fun applySizeOptions(hostView: AppWidgetHostView, widthDp: Int, heightDp: Int, force: Boolean = false) {
        val safeW = widthDp.coerceAtLeast(48)
        val safeH = heightDp.coerceAtLeast(48)
        val widgetId = hostView.appWidgetId
        val sizePair = safeW to safeH
        if (!force && widgetId != AppWidgetManager.INVALID_APPWIDGET_ID && appliedSizeDpCache[widgetId] == sizePair) {
            return
        }
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                hostView.updateAppWidgetSize(
                    Bundle(),
                    listOf(SizeF(safeW.toFloat(), safeH.toFloat())),
                )
            } else {
                hostView.updateAppWidgetSize(Bundle(), safeW, safeH, safeW, safeH)
            }
            if (widgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
                appliedSizeDpCache[widgetId] = sizePair
            }
        } catch (_: Exception) {
        }
    }
}
