package app.olauncher.widget

import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetProviderInfo
import android.content.Context
import android.os.Build
import android.os.Bundle
import kotlin.math.ceil

class OlauncherAppWidgetHostView(context: Context) : AppWidgetHostView(context) {
    override fun getErrorView(): android.view.View {
        return android.widget.TextView(context).apply {
            text = context.getString(app.olauncher.R.string.widget_load_error)
            setPadding(16, 16, 16, 16)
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

    @Suppress("DEPRECATION")
    fun applySizeOptions(hostView: AppWidgetHostView, widthDp: Int, heightDp: Int) {
        val safeW = widthDp.coerceAtLeast(48)
        val safeH = heightDp.coerceAtLeast(48)
        try {
            hostView.updateAppWidgetSize(Bundle(), safeW, safeH, safeW, safeH)
        } catch (_: Exception) {
        }
    }
}
