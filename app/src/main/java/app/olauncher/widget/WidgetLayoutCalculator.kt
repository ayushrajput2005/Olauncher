package app.olauncher.widget

import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

data class PixelRect(
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int,
) {
    val width: Int get() = (right - left).coerceAtLeast(0)
    val height: Int get() = (bottom - top).coerceAtLeast(0)

    fun intersects(other: PixelRect): Boolean {
        return left < other.right && right > other.left && top < other.bottom && bottom > other.top
    }
}

data class GridSpec(
    val columns: Int,
    val rows: Int,
)

data class GridBounds(
    val col: Int,
    val row: Int,
    val colSpan: Int,
    val rowSpan: Int,
) {
    fun intersects(other: GridBounds): Boolean {
        return col < other.col + other.colSpan &&
            col + colSpan > other.col &&
            row < other.row + other.rowSpan &&
            row + rowSpan > other.row
    }
}

/**
 * Pure layout, grid-snapping, collision detection, and resize-constraint calculator.
 * Operates on canvas dimensions and density so all logic is independent of Android Views
 * and unit-testable on the JVM.
 */
object WidgetLayoutCalculator {

    const val MIN_WIDGET_WIDTH_DP = 72
    const val MIN_WIDGET_HEIGHT_DP = 56

    fun computeGridSpec(widthPx: Int, heightPx: Int, density: Float): GridSpec {
        if (widthPx <= 0 || heightPx <= 0 || density <= 0f) return GridSpec(4, 8)
        val widthDp = widthPx / density
        val heightDp = heightPx / density
        val columns = when {
            widthDp >= 840f -> 8
            widthDp >= 600f -> 6
            else -> 4
        }
        val rows = floor(heightDp / 88f).toInt().coerceIn(5, 10)
        return GridSpec(columns = columns, rows = rows)
    }

    fun defaultWidgets(): List<HomeWidgetItem> {
        return listOf(
            HomeWidgetItem(
                id = HomeWidgetItem.DEFAULT_CLOCK_ID,
                type = WidgetType.OLAUNCHER_CLOCK,
                xFraction = 0.02f,
                yFraction = 0.02f,
                widthFraction = 0.96f,
                heightFraction = 0.20f,
                col = 0,
                row = 0,
                colSpan = 4,
                rowSpan = 2,
                label = "Clock",
            ),
            HomeWidgetItem(
                id = HomeWidgetItem.DEFAULT_HOME_APPS_ID,
                type = WidgetType.OLAUNCHER_HOME_APPS,
                xFraction = 0.02f,
                yFraction = 0.24f,
                widthFraction = 0.96f,
                heightFraction = 0.62f,
                col = 0,
                row = 2,
                colSpan = 4,
                rowSpan = 5,
                label = "Home Apps",
            ),
        )
    }

    fun resolveRect(
        item: HomeWidgetItem,
        canvasWidth: Int,
        canvasHeight: Int,
        density: Float,
        gridEnabled: Boolean,
        gridSpec: GridSpec = computeGridSpec(canvasWidth, heightPx = canvasHeight, density = density),
    ): PixelRect {
        if (canvasWidth <= 0 || canvasHeight <= 0) return PixelRect(0, 0, 0, 0)
        val minW = minWidthPx(item, density).coerceAtMost(canvasWidth)
        val minH = minHeightPx(item, density).coerceAtMost(canvasHeight)

        return if (gridEnabled) {
            val cellW = canvasWidth.toFloat() / gridSpec.columns
            val cellH = canvasHeight.toFloat() / gridSpec.rows
            val spanC = item.colSpan.coerceIn(1, gridSpec.columns)
            val spanR = item.rowSpan.coerceIn(1, gridSpec.rows)
            val c = item.col.coerceIn(0, (gridSpec.columns - spanC).coerceAtLeast(0))
            val r = item.row.coerceIn(0, (gridSpec.rows - spanR).coerceAtLeast(0))
            val left = (c * cellW).roundToInt()
            val top = (r * cellH).roundToInt()
            val right = ((c + spanC) * cellW).roundToInt().coerceAtLeast(left + minW).coerceAtMost(canvasWidth)
            val bottom = ((r + spanR) * cellH).roundToInt().coerceAtLeast(top + minH).coerceAtMost(canvasHeight)
            PixelRect(left, top, right, bottom)
        } else {
            val w = (item.widthFraction * canvasWidth).roundToInt().coerceIn(minW, canvasWidth)
            val h = (item.heightFraction * canvasHeight).roundToInt().coerceIn(minH, canvasHeight)
            val left = (item.xFraction * canvasWidth).roundToInt().coerceIn(0, (canvasWidth - w).coerceAtLeast(0))
            val top = (item.yFraction * canvasHeight).roundToInt().coerceIn(0, (canvasHeight - h).coerceAtLeast(0))
            PixelRect(left, top, left + w, top + h)
        }
    }

    fun minWidthPx(item: HomeWidgetItem, density: Float): Int {
        val baseDp = when (item.type) {
            WidgetType.OLAUNCHER_CLOCK -> 160
            WidgetType.OLAUNCHER_HOME_APPS -> 140
            WidgetType.OLAUNCHER_APP_LIST -> 160
            WidgetType.ANDROID_WIDGET -> {
                if (item.minResizeWidthDp > 0) item.minResizeWidthDp else MIN_WIDGET_WIDTH_DP
            }
        }
        return (baseDp * density).roundToInt().coerceAtLeast(1)
    }

    fun minHeightPx(item: HomeWidgetItem, density: Float): Int {
        val baseDp = when (item.type) {
            WidgetType.OLAUNCHER_CLOCK -> 88
            WidgetType.OLAUNCHER_HOME_APPS -> 112
            WidgetType.OLAUNCHER_APP_LIST -> 160
            WidgetType.ANDROID_WIDGET -> {
                if (item.minResizeHeightDp > 0) item.minResizeHeightDp else MIN_WIDGET_HEIGHT_DP
            }
        }
        return (baseDp * density).roundToInt().coerceAtLeast(1)
    }

    fun maxWidthPx(item: HomeWidgetItem, canvasWidth: Int, density: Float): Int {
        if (item.type == WidgetType.ANDROID_WIDGET && item.maxResizeWidthDp > 0) {
            return min(canvasWidth, (item.maxResizeWidthDp * density).roundToInt())
        }
        return canvasWidth
    }

    fun maxHeightPx(item: HomeWidgetItem, canvasHeight: Int, density: Float): Int {
        if (item.type == WidgetType.ANDROID_WIDGET && item.maxResizeHeightDp > 0) {
            return min(canvasHeight, (item.maxResizeHeightDp * density).roundToInt())
        }
        return canvasHeight
    }

    fun canResizeHorizontally(item: HomeWidgetItem): Boolean {
        return item.type != WidgetType.ANDROID_WIDGET ||
            (item.resizeMode and HomeWidgetItem.RESIZE_HORIZONTAL_COMPAT) != 0
    }

    fun canResizeVertically(item: HomeWidgetItem): Boolean {
        return item.type != WidgetType.ANDROID_WIDGET ||
            (item.resizeMode and HomeWidgetItem.RESIZE_VERTICAL_COMPAT) != 0
    }

    fun snapRectToGrid(
        rect: PixelRect,
        canvasWidth: Int,
        canvasHeight: Int,
        gridSpec: GridSpec,
        minColSpan: Int = 1,
        minRowSpan: Int = 1,
        maxColSpan: Int = gridSpec.columns,
        maxRowSpan: Int = gridSpec.rows,
    ): GridBounds {
        if (canvasWidth <= 0 || canvasHeight <= 0) return GridBounds(0, 0, minColSpan, minRowSpan)
        val cellW = canvasWidth.toFloat() / gridSpec.columns
        val cellH = canvasHeight.toFloat() / gridSpec.rows
        val effectiveMaxC = maxColSpan.coerceIn(minColSpan, gridSpec.columns)
        val effectiveMaxR = maxRowSpan.coerceIn(minRowSpan, gridSpec.rows)
        val spanC = (rect.width / cellW).roundToInt().coerceIn(minColSpan, effectiveMaxC)
        val spanR = (rect.height / cellH).roundToInt().coerceIn(minRowSpan, effectiveMaxR)
        val col = (rect.left / cellW).roundToInt().coerceIn(0, (gridSpec.columns - spanC).coerceAtLeast(0))
        val row = (rect.top / cellH).roundToInt().coerceIn(0, (gridSpec.rows - spanR).coerceAtLeast(0))
        return GridBounds(col = col, row = row, colSpan = spanC, rowSpan = spanR)
    }

    fun minColSpan(item: HomeWidgetItem, canvasWidth: Int, density: Float, gridSpec: GridSpec): Int {
        if (canvasWidth <= 0) return 1
        val cellW = canvasWidth.toFloat() / gridSpec.columns
        return kotlin.math.ceil(minWidthPx(item, density) / cellW).toInt().coerceIn(1, gridSpec.columns)
    }

    fun minRowSpan(item: HomeWidgetItem, canvasHeight: Int, density: Float, gridSpec: GridSpec): Int {
        if (canvasHeight <= 0) return 1
        val cellH = canvasHeight.toFloat() / gridSpec.rows
        return kotlin.math.ceil(minHeightPx(item, density) / cellH).toInt().coerceIn(1, gridSpec.rows)
    }

    fun maxColSpan(item: HomeWidgetItem, canvasWidth: Int, density: Float, gridSpec: GridSpec): Int {
        if (canvasWidth <= 0) return gridSpec.columns
        val cellW = canvasWidth.toFloat() / gridSpec.columns
        return floor(maxWidthPx(item, canvasWidth, density) / cellW).toInt().coerceIn(1, gridSpec.columns)
    }

    fun maxRowSpan(item: HomeWidgetItem, canvasHeight: Int, density: Float, gridSpec: GridSpec): Int {
        if (canvasHeight <= 0) return gridSpec.rows
        val cellH = canvasHeight.toFloat() / gridSpec.rows
        return floor(maxHeightPx(item, canvasHeight, density) / cellH).toInt().coerceIn(1, gridSpec.rows)
    }

    fun clampFreeRect(
        rect: PixelRect,
        item: HomeWidgetItem,
        canvasWidth: Int,
        canvasHeight: Int,
        density: Float,
    ): PixelRect {
        if (canvasWidth <= 0 || canvasHeight <= 0) return PixelRect(0, 0, 0, 0)
        val minW = minWidthPx(item, density).coerceAtMost(canvasWidth)
        val minH = minHeightPx(item, density).coerceAtMost(canvasHeight)
        val maxW = maxWidthPx(item, canvasWidth, density).coerceAtLeast(minW)
        val maxH = maxHeightPx(item, canvasHeight, density).coerceAtLeast(minH)

        val w = rect.width.coerceIn(minW, maxW)
        val h = rect.height.coerceIn(minH, maxH)
        val left = rect.left.coerceIn(0, (canvasWidth - w).coerceAtLeast(0))
        val top = rect.top.coerceIn(0, (canvasHeight - h).coerceAtLeast(0))
        return PixelRect(left, top, left + w, top + h)
    }

    fun hasGridCollision(
        candidate: GridBounds,
        movingId: String,
        allItems: List<HomeWidgetItem>,
    ): Boolean {
        return allItems.any { other ->
            if (other.id == movingId) return@any false
            val otherBounds = GridBounds(other.col, other.row, other.colSpan, other.rowSpan)
            candidate.intersects(otherBounds)
        }
    }

    fun findNearestAvailableGridBounds(
        preferred: GridBounds,
        movingId: String,
        allItems: List<HomeWidgetItem>,
        gridSpec: GridSpec,
    ): GridBounds? {
        if (!hasGridCollision(preferred, movingId, allItems)) return preferred
        val spanC = preferred.colSpan.coerceIn(1, gridSpec.columns)
        val spanR = preferred.rowSpan.coerceIn(1, gridSpec.rows)
        var best: GridBounds? = null
        var bestDist = Int.MAX_VALUE
        for (r in 0..(gridSpec.rows - spanR)) {
            for (c in 0..(gridSpec.columns - spanC)) {
                val candidate = GridBounds(c, r, spanC, spanR)
                if (!hasGridCollision(candidate, movingId, allItems)) {
                    val dist = abs(c - preferred.col) + abs(r - preferred.row)
                    if (dist < bestDist) {
                        bestDist = dist
                        best = candidate
                    }
                }
            }
        }
        return best
    }

    fun applyRectToItem(
        item: HomeWidgetItem,
        rect: PixelRect,
        canvasWidth: Int,
        canvasHeight: Int,
        density: Float,
        gridEnabled: Boolean,
        allItems: List<HomeWidgetItem>,
        isResizing: Boolean = false,
    ): HomeWidgetItem {
        if (canvasWidth <= 0 || canvasHeight <= 0) return item
        val gridSpec = computeGridSpec(canvasWidth, canvasHeight, density)
        if (gridEnabled) {
            val minC = minColSpan(item, canvasWidth, density, gridSpec)
            val minR = minRowSpan(item, canvasHeight, density, gridSpec)
            val maxC = maxColSpan(item, canvasWidth, density, gridSpec).coerceAtLeast(minC)
            val maxR = maxRowSpan(item, canvasHeight, density, gridSpec).coerceAtLeast(minR)
            val snapped = snapRectToGrid(rect, canvasWidth, canvasHeight, gridSpec, minC, minR, maxC, maxR)
            val valid = if (isResizing) {
                if (hasGridCollision(snapped, item.id, allItems)) return item else snapped
            } else {
                findNearestAvailableGridBounds(snapped, item.id, allItems, gridSpec) ?: return item
            }
            val cellW = 1f / gridSpec.columns
            val cellH = 1f / gridSpec.rows
            return item.copy(
                col = valid.col,
                row = valid.row,
                colSpan = valid.colSpan,
                rowSpan = valid.rowSpan,
                xFraction = valid.col * cellW,
                yFraction = valid.row * cellH,
                widthFraction = valid.colSpan * cellW,
                heightFraction = valid.rowSpan * cellH,
            )
        } else {
            val clamped = clampFreeRect(rect, item, canvasWidth, canvasHeight, density)
            val snapped = snapRectToGrid(clamped, canvasWidth, canvasHeight, gridSpec)
            return item.copy(
                xFraction = clamped.left.toFloat() / canvasWidth,
                yFraction = clamped.top.toFloat() / canvasHeight,
                widthFraction = clamped.width.toFloat() / canvasWidth,
                heightFraction = clamped.height.toFloat() / canvasHeight,
                col = snapped.col,
                row = snapped.row,
                colSpan = snapped.colSpan,
                rowSpan = snapped.rowSpan,
            )
        }
    }

    fun findPlacementForNewWidget(
        desiredColSpan: Int,
        desiredRowSpan: Int,
        existing: List<HomeWidgetItem>,
        gridSpec: GridSpec,
    ): GridBounds {
        val spanC = desiredColSpan.coerceIn(1, gridSpec.columns)
        val spanR = desiredRowSpan.coerceIn(1, gridSpec.rows)
        for (r in 0..(gridSpec.rows - spanR)) {
            for (c in 0..(gridSpec.columns - spanC)) {
                val candidate = GridBounds(c, r, spanC, spanR)
                if (!hasGridCollision(candidate, movingId = "", allItems = existing)) {
                    return candidate
                }
            }
        }
        return GridBounds(
            col = 0,
            row = max(0, gridSpec.rows - spanR),
            colSpan = spanC,
            rowSpan = spanR,
        )
    }
}
