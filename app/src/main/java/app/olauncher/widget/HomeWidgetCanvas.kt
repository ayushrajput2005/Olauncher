package app.olauncher.widget

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.util.AttributeSet
import android.view.View
import android.widget.FrameLayout
import app.olauncher.R
import app.olauncher.helper.dpToPx
import app.olauncher.helper.getColorFromAttr
import kotlin.math.roundToInt

class HomeWidgetCanvas @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : FrameLayout(context, attrs) {

    interface Listener {
        fun onEditModeChanged(isEditMode: Boolean, selectedItem: HomeWidgetItem?)
        fun onWidgetsChanged(items: List<HomeWidgetItem>)
        fun onWidgetResized(item: HomeWidgetItem, widthDp: Int, heightDp: Int)
        fun onCreateWidgetView(item: HomeWidgetItem): View
        fun onUnconsumedSwipeLeft()
        fun onUnconsumedSwipeRight()
        fun onUnconsumedSwipeUp()
        fun onUnconsumedSwipeDown()
        fun onUnconsumedDoubleTap()
        fun onUnconsumedTap(downRawX: Float, downRawY: Float, upRawX: Float, upRawY: Float, multiTouch: Boolean)
    }

    private var listener: Listener? = null
    private var items: MutableList<HomeWidgetItem> = mutableListOf()
    private val framesById = mutableMapOf<String, WidgetHostFrame>()
    private var gridEnabled: Boolean = true
    private var isEditMode: Boolean = false
    private var selectedWidgetId: String? = null

    private var dragStartRawX = 0f
    private var dragStartRawY = 0f
    private var dragStartRect = PixelRect(0, 0, 0, 0)
    private var activeResizeEdge = ResizeEdge.NONE
    private var currentPreviewRect: PixelRect? = null

    private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1f * resources.displayMetrics.density
    }
    private val previewFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val previewStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.5f * resources.displayMetrics.density
    }

    init {
        setWillNotDraw(false)
        clipChildren = false
        clipToPadding = false
        gridPaint.color = context.getColorFromAttr(R.attr.primaryColorTrans50)
        gridPaint.alpha = 48
        previewFillPaint.color = context.getColorFromAttr(R.attr.primaryShadeColor)
        previewStrokePaint.color = context.getColorFromAttr(R.attr.primaryColorTrans80)
    }

    fun setListener(listener: Listener?) {
        this.listener = listener
    }

    fun setGridEnabled(enabled: Boolean) {
        if (gridEnabled == enabled) return
        gridEnabled = enabled
        relayoutAllWidgets()
        invalidate()
    }

    fun isGridEnabled(): Boolean = gridEnabled

    fun isWidgetEditMode(): Boolean = isEditMode

    fun getItems(): List<HomeWidgetItem> = items.toList()

    fun getSelectedItem(): HomeWidgetItem? = items.firstOrNull { it.id == selectedWidgetId }

    fun getWidgetView(id: String): View? = framesById[id]?.contentView

    fun findViewsByType(type: WidgetType): List<View> {
        return items.filter { it.type == type }.mapNotNull { framesById[it.id]?.contentView }
    }

    fun setWidgets(newItems: List<HomeWidgetItem>) {
        items = newItems.toMutableList()
        val newIds = newItems.map { it.id }.toSet()
        val toRemove = framesById.keys.filter { it !in newIds }
        toRemove.forEach { id ->
            framesById.remove(id)?.let { removeView(it) }
        }
        for (item in items) {
            val existing = framesById[item.id]
            if (existing == null) {
                val contentView = listener?.onCreateWidgetView(item) ?: View(context)
                val frame = createFrame(item, contentView)
                framesById[item.id] = frame
                addView(frame)
            } else {
                existing.allowHorizontalResize = WidgetLayoutCalculator.canResizeHorizontally(item)
                existing.allowVerticalResize = WidgetLayoutCalculator.canResizeVertically(item)
                existing.applyAppearance(item)
            }
        }
        if (selectedWidgetId != null && selectedWidgetId !in newIds) {
            selectedWidgetId = items.firstOrNull()?.id
        }
        updateFrameModes()
        relayoutAllWidgets()
    }

    private fun contentWidth(): Int = (width - paddingLeft - paddingRight).coerceAtLeast(0)
    private fun contentHeight(): Int = (height - paddingTop - paddingBottom).coerceAtLeast(0)

    fun addWidget(item: HomeWidgetItem) {
        val w = contentWidth()
        val h = contentHeight()
        val density = resources.displayMetrics.density
        val placed = if (w > 0 && h > 0) {
            val gridSpec = WidgetLayoutCalculator.computeGridSpec(w, h, density)
            val placement = WidgetLayoutCalculator.findPlacementForNewWidget(
                desiredColSpan = item.colSpan,
                desiredRowSpan = item.rowSpan,
                existing = items,
                gridSpec = gridSpec,
            )
            val cellW = 1f / gridSpec.columns
            val cellH = 1f / gridSpec.rows
            item.copy(
                col = placement.col,
                row = placement.row,
                colSpan = placement.colSpan,
                rowSpan = placement.rowSpan,
                xFraction = placement.col * cellW,
                yFraction = placement.row * cellH,
                widthFraction = placement.colSpan * cellW,
                heightFraction = placement.rowSpan * cellH,
            )
        } else {
            item
        }
        items.add(placed)
        val contentView = listener?.onCreateWidgetView(placed) ?: View(context)
        val frame = createFrame(placed, contentView)
        framesById[placed.id] = frame
        addView(frame)
        selectedWidgetId = placed.id
        updateFrameModes()
        relayoutAllWidgets()
        listener?.onWidgetsChanged(items.toList())
        listener?.onEditModeChanged(isEditMode, getSelectedItem())
    }

    fun removeSelectedWidget(): HomeWidgetItem? {
        val targetId = selectedWidgetId ?: return null
        return removeWidget(targetId)
    }

    fun removeWidget(id: String): HomeWidgetItem? {
        val idx = items.indexOfFirst { it.id == id }
        if (idx < 0) return null
        val removed = items.removeAt(idx)
        framesById.remove(id)?.let { removeView(it) }
        selectedWidgetId = items.firstOrNull()?.id
        updateFrameModes()
        listener?.onWidgetsChanged(items.toList())
        listener?.onEditModeChanged(isEditMode, getSelectedItem())
        return removed
    }

    fun enterEditMode(selectWidgetId: String? = null) {
        isEditMode = true
        selectedWidgetId = selectWidgetId ?: selectedWidgetId ?: items.firstOrNull()?.id
        updateFrameModes()
        invalidate()
        listener?.onEditModeChanged(true, getSelectedItem())
    }

    fun updateWidgetAppearance(
        widgetId: String,
        cornerRadiusDp: Int,
        borderEnabled: Boolean,
        borderColor: Int,
        borderThicknessDp: Int,
        persist: Boolean = true,
    ): HomeWidgetItem? {
        val index = items.indexOfFirst { it.id == widgetId }
        if (index < 0) return null
        val updated = items[index].copy(
            cornerRadiusDp = cornerRadiusDp.coerceIn(0, HomeWidgetItem.MAX_CORNER_RADIUS_DP),
            borderEnabled = borderEnabled,
            borderColor = borderColor,
            borderThicknessDp = borderThicknessDp.coerceIn(
                HomeWidgetItem.MIN_BORDER_THICKNESS_DP,
                HomeWidgetItem.MAX_BORDER_THICKNESS_DP
            ),
        )
        items[index] = updated
        framesById[widgetId]?.applyAppearance(updated)
        if (persist) {
            listener?.onWidgetsChanged(items.toList())
            listener?.onEditModeChanged(isEditMode, getSelectedItem())
        }
        return updated
    }

    fun exitEditMode() {
        if (!isEditMode) return
        isEditMode = false
        selectedWidgetId = null
        currentPreviewRect = null
        updateFrameModes()
        invalidate()
        listener?.onEditModeChanged(false, null)
    }

    private fun updateFrameModes() {
        for ((id, frame) in framesById) {
            frame.isEditMode = isEditMode
            frame.isSelectedInEdit = isEditMode && id == selectedWidgetId
        }
    }

    private fun createFrame(item: HomeWidgetItem, contentView: View): WidgetHostFrame {
        return WidgetHostFrame(context, item.id, contentView).apply {
            allowHorizontalResize = WidgetLayoutCalculator.canResizeHorizontally(item)
            allowVerticalResize = WidgetLayoutCalculator.canResizeVertically(item)
            applyAppearance(item)
            callbacks = object : WidgetHostFrame.Callbacks {
                override fun onWidgetLongPressed(frame: WidgetHostFrame, rawX: Float, rawY: Float) {
                    enterEditMode(frame.widgetId)
                    beginDrag(frame, rawX, rawY, ResizeEdge.NONE)
                }

                override fun onWidgetSelectedInEdit(frame: WidgetHostFrame) {
                    if (selectedWidgetId != frame.widgetId) {
                        selectedWidgetId = frame.widgetId
                        updateFrameModes()
                        listener?.onEditModeChanged(isEditMode, getSelectedItem())
                    }
                }

                override fun onWidgetDragStart(
                    frame: WidgetHostFrame,
                    rawX: Float,
                    rawY: Float,
                    resizeEdge: ResizeEdge,
                ) {
                    beginDrag(frame, rawX, rawY, resizeEdge)
                }

                override fun onWidgetDragMove(frame: WidgetHostFrame, rawX: Float, rawY: Float) {
                    updateDrag(frame, rawX, rawY)
                }

                override fun onWidgetDragEnd(frame: WidgetHostFrame) {
                    finishDrag(frame)
                }

                override fun onUnconsumedSwipeLeft() {
                    listener?.onUnconsumedSwipeLeft()
                }

                override fun onUnconsumedSwipeRight() {
                    listener?.onUnconsumedSwipeRight()
                }

                override fun onUnconsumedSwipeUp() {
                    listener?.onUnconsumedSwipeUp()
                }

                override fun onUnconsumedSwipeDown() {
                    listener?.onUnconsumedSwipeDown()
                }

                override fun onUnconsumedDoubleTap() {
                    listener?.onUnconsumedDoubleTap()
                }

                override fun onUnconsumedTap(
                    downRawX: Float,
                    downRawY: Float,
                    upRawX: Float,
                    upRawY: Float,
                    multiTouch: Boolean,
                ) {
                    listener?.onUnconsumedTap(downRawX, downRawY, upRawX, upRawY, multiTouch)
                }
            }
        }
    }

    private fun beginDrag(frame: WidgetHostFrame, rawX: Float, rawY: Float, edge: ResizeEdge) {
        dragStartRawX = rawX
        dragStartRawY = rawY
        activeResizeEdge = edge
        val lp = frame.layoutParams as? LayoutParams
        val left = lp?.leftMargin ?: frame.left
        val top = lp?.topMargin ?: frame.top
        val w = if ((lp?.width ?: 0) > 0) lp!!.width else frame.width
        val h = if ((lp?.height ?: 0) > 0) lp!!.height else frame.height
        dragStartRect = PixelRect(left, top, left + w, top + h)
        currentPreviewRect = dragStartRect
        frame.bringToFront()
        invalidate()
    }

    private fun updateDrag(frame: WidgetHostFrame, rawX: Float, rawY: Float) {
        val item = items.firstOrNull { it.id == frame.widgetId } ?: return
        val canvasW = contentWidth()
        val canvasH = contentHeight()
        if (canvasW <= 0 || canvasH <= 0) return
        val density = resources.displayMetrics.density
        val dx = (rawX - dragStartRawX).roundToInt()
        val dy = (rawY - dragStartRawY).roundToInt()

        val candidate = if (activeResizeEdge == ResizeEdge.NONE) {
            PixelRect(
                left = dragStartRect.left + dx,
                top = dragStartRect.top + dy,
                right = dragStartRect.right + dx,
                bottom = dragStartRect.bottom + dy,
            )
        } else {
            computeResizedCandidate(item, dx, dy, canvasW, canvasH, density)
        }

        val isResizing = activeResizeEdge != ResizeEdge.NONE
        val updatedItem = WidgetLayoutCalculator.applyRectToItem(
            item = item,
            rect = candidate,
            canvasWidth = canvasW,
            canvasHeight = canvasH,
            density = density,
            gridEnabled = gridEnabled,
            allItems = items,
            isResizing = isResizing,
        )
        val preview = WidgetLayoutCalculator.resolveRect(
            item = updatedItem,
            canvasWidth = canvasW,
            canvasHeight = canvasH,
            density = density,
            gridEnabled = gridEnabled,
        )
        currentPreviewRect = preview

        if (activeResizeEdge == ResizeEdge.NONE) {
            val clamped = WidgetLayoutCalculator.clampFreeRect(candidate, item, canvasW, canvasH, density)
            frame.translationX = (clamped.left - dragStartRect.left).toFloat()
            frame.translationY = (clamped.top - dragStartRect.top).toFloat()
        } else {
            val clamped = WidgetLayoutCalculator.clampFreeRect(candidate, item, canvasW, canvasH, density)
            applyFrameRect(frame, clamped)
        }
        invalidate()
    }

    private fun computeResizedCandidate(
        item: HomeWidgetItem,
        dx: Int,
        dy: Int,
        canvasW: Int,
        canvasH: Int,
        density: Float,
    ): PixelRect {
        val minW = WidgetLayoutCalculator.minWidthPx(item, density).coerceAtMost(canvasW)
        val minH = WidgetLayoutCalculator.minHeightPx(item, density).coerceAtMost(canvasH)
        val maxW = WidgetLayoutCalculator.maxWidthPx(item, canvasW, density).coerceAtLeast(minW)
        val maxH = WidgetLayoutCalculator.maxHeightPx(item, canvasH, density).coerceAtLeast(minH)

        var l = dragStartRect.left
        var t = dragStartRect.top
        var r = dragStartRect.right
        var b = dragStartRect.bottom

        val allowH = WidgetLayoutCalculator.canResizeHorizontally(item)
        val allowV = WidgetLayoutCalculator.canResizeVertically(item)

        if (allowH) {
            when (activeResizeEdge) {
                ResizeEdge.LEFT, ResizeEdge.TOP_LEFT, ResizeEdge.BOTTOM_LEFT -> {
                    l = (dragStartRect.left + dx).coerceIn((r - maxW).coerceAtLeast(0), r - minW)
                }
                ResizeEdge.RIGHT, ResizeEdge.TOP_RIGHT, ResizeEdge.BOTTOM_RIGHT -> {
                    r = (dragStartRect.right + dx).coerceIn(l + minW, (l + maxW).coerceAtMost(canvasW))
                }
                else -> Unit
            }
        }
        if (allowV) {
            when (activeResizeEdge) {
                ResizeEdge.TOP, ResizeEdge.TOP_LEFT, ResizeEdge.TOP_RIGHT -> {
                    t = (dragStartRect.top + dy).coerceIn((b - maxH).coerceAtLeast(0), b - minH)
                }
                ResizeEdge.BOTTOM, ResizeEdge.BOTTOM_LEFT, ResizeEdge.BOTTOM_RIGHT -> {
                    b = (dragStartRect.bottom + dy).coerceIn(t + minH, (t + maxH).coerceAtMost(canvasH))
                }
                else -> Unit
            }
        }
        return PixelRect(l, t, r, b)
    }

    private fun finishDrag(frame: WidgetHostFrame) {
        val idx = items.indexOfFirst { it.id == frame.widgetId }
        val preview = currentPreviewRect
        currentPreviewRect = null
        frame.translationX = 0f
        frame.translationY = 0f

        val cw = contentWidth()
        val ch = contentHeight()
        if (idx >= 0 && preview != null && cw > 0 && ch > 0) {
            val density = resources.displayMetrics.density
            val isResizing = activeResizeEdge != ResizeEdge.NONE
            val updated = WidgetLayoutCalculator.applyRectToItem(
                item = items[idx],
                rect = preview,
                canvasWidth = cw,
                canvasHeight = ch,
                density = density,
                gridEnabled = gridEnabled,
                allItems = items,
                isResizing = isResizing,
            )
            items[idx] = updated
            val resolved = WidgetLayoutCalculator.resolveRect(
                item = updated,
                canvasWidth = cw,
                canvasHeight = ch,
                density = density,
                gridEnabled = gridEnabled,
            )
            applyFrameRect(frame, resolved)
            if (activeResizeEdge != ResizeEdge.NONE) {
                val widthDp = (resolved.width / density).roundToInt()
                val heightDp = (resolved.height / density).roundToInt()
                listener?.onWidgetResized(updated, widthDp, heightDp)
            }
            listener?.onWidgetsChanged(items.toList())
        } else {
            relayoutAllWidgets()
        }
        activeResizeEdge = ResizeEdge.NONE
        invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w > 0 && h > 0) {
            if (!isInLayout) {
                relayoutAllWidgets()
            } else {
                post { relayoutAllWidgets() }
            }
        }
    }

    fun relayoutAllWidgets() {
        val w = contentWidth()
        val h = contentHeight()
        if (w <= 0 || h <= 0) return
        val density = resources.displayMetrics.density
        val gridSpec = WidgetLayoutCalculator.computeGridSpec(w, h, density)
        for (item in items) {
            val frame = framesById[item.id] ?: continue
            val rect = WidgetLayoutCalculator.resolveRect(
                item = item,
                canvasWidth = w,
                canvasHeight = h,
                density = density,
                gridEnabled = gridEnabled,
                gridSpec = gridSpec,
            )
            val prevLp = frame.layoutParams as? LayoutParams
            val sizeChanged = prevLp == null || prevLp.width != rect.width || prevLp.height != rect.height
            applyFrameRect(frame, rect)
            if (sizeChanged && item.type == WidgetType.ANDROID_WIDGET) {
                listener?.onWidgetResized(
                    item,
                    (rect.width / density).roundToInt(),
                    (rect.height / density).roundToInt(),
                )
            }
        }
    }

    private fun applyFrameRect(frame: WidgetHostFrame, rect: PixelRect) {
        val params = (frame.layoutParams as? LayoutParams) ?: LayoutParams(rect.width, rect.height)
        params.width = rect.width
        params.height = rect.height
        params.leftMargin = rect.left
        params.topMargin = rect.top
        frame.layoutParams = params
    }

    override fun dispatchDraw(canvas: Canvas) {
        val cw = contentWidth()
        val ch = contentHeight()
        val ox = paddingLeft.toFloat()
        val oy = paddingTop.toFloat()
        if (isEditMode && gridEnabled && cw > 0 && ch > 0) {
            val gridSpec = WidgetLayoutCalculator.computeGridSpec(cw, ch, resources.displayMetrics.density)
            val cellW = cw.toFloat() / gridSpec.columns
            val cellH = ch.toFloat() / gridSpec.rows
            for (c in 1 until gridSpec.columns) {
                val x = ox + c * cellW
                canvas.drawLine(x, oy, x, oy + ch, gridPaint)
            }
            for (r in 1 until gridSpec.rows) {
                val y = oy + r * cellH
                canvas.drawLine(ox, y, ox + cw, y, gridPaint)
            }
        }
        currentPreviewRect?.let { rect ->
            val radius = 12.dpToPx().toFloat()
            canvas.drawRoundRect(
                ox + rect.left.toFloat(),
                oy + rect.top.toFloat(),
                ox + rect.right.toFloat(),
                oy + rect.bottom.toFloat(),
                radius,
                radius,
                previewFillPaint,
            )
            canvas.drawRoundRect(
                ox + rect.left.toFloat(),
                oy + rect.top.toFloat(),
                ox + rect.right.toFloat(),
                oy + rect.bottom.toFloat(),
                radius,
                radius,
                previewStrokePaint,
            )
        }
        super.dispatchDraw(canvas)
    }
}
