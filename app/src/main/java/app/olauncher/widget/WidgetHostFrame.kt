package app.olauncher.widget

import android.content.Context
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.RectF
import android.view.GestureDetector
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewOutlineProvider
import android.widget.FrameLayout
import app.olauncher.R
import app.olauncher.data.Constants
import app.olauncher.helper.dpToPx
import app.olauncher.helper.getColorFromAttr
import kotlin.math.abs

enum class ResizeEdge {
    NONE,
    LEFT,
    TOP,
    RIGHT,
    BOTTOM,
    TOP_LEFT,
    TOP_RIGHT,
    BOTTOM_LEFT,
    BOTTOM_RIGHT,
}

class WidgetHostFrame(
    context: Context,
    val widgetId: String,
    val contentView: View,
) : FrameLayout(context) {

    interface Callbacks {
        fun onWidgetLongPressed(frame: WidgetHostFrame, rawX: Float, rawY: Float)
        fun onWidgetSelectedInEdit(frame: WidgetHostFrame)
        fun onWidgetDragStart(frame: WidgetHostFrame, rawX: Float, rawY: Float, resizeEdge: ResizeEdge)
        fun onWidgetDragMove(frame: WidgetHostFrame, rawX: Float, rawY: Float)
        fun onWidgetDragEnd(frame: WidgetHostFrame)
        fun onUnconsumedSwipeLeft()
        fun onUnconsumedSwipeRight()
        fun onUnconsumedSwipeUp()
        fun onUnconsumedSwipeDown()
        fun onUnconsumedDoubleTap()
        fun onUnconsumedTap(downRawX: Float, downRawY: Float, upRawX: Float, upRawY: Float, multiTouch: Boolean)
    }

    var callbacks: Callbacks? = null
    var isEditMode: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }
    var isSelectedInEdit: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }
    var allowHorizontalResize: Boolean = true
    var allowVerticalResize: Boolean = true

    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private val handleHitRadiusPx = 22.dpToPx().toFloat()
    private val handleDrawRadiusPx = 6.dpToPx().toFloat()
    private val borderInsetPx = 6.dpToPx().toFloat()

    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.5f * resources.displayMetrics.density
        pathEffect = DashPathEffect(floatArrayOf(12f, 8f), 0f)
    }
    private val selectedBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2f * resources.displayMetrics.density
    }
    private val handleFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val handleStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.5f * resources.displayMetrics.density
    }
    private val customBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }
    private val rectF = RectF()
    private val customBorderRectF = RectF()
    private val contentContainer = FrameLayout(context).apply {
        clipChildren = false
        clipToPadding = false
    }

    private var cornerRadiusDp: Int = 0
    private var borderEnabled: Boolean = false
    private var borderColor: Int = HomeWidgetItem.DEFAULT_BORDER_COLOR
    private var borderThicknessDp: Int = HomeWidgetItem.DEFAULT_BORDER_THICKNESS_DP

    private var downRawX = 0f
    private var downRawY = 0f
    private var maxPointerCount = 1
    private var activeDrag = false
    private var longPressTriggered = false
    private var pendingLongPress = false
    private var fallbackGestureHandled = false

    private val longPressRunnable = Runnable {
        if (!pendingLongPress || isEditMode) return@Runnable
        pendingLongPress = false
        longPressTriggered = true
        activeDrag = true
        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        cancelChildTouches()
        callbacks?.onWidgetLongPressed(this, downRawX, downRawY)
    }

    private val fallbackGestureDetector = GestureDetector(
        context,
        object : GestureDetector.SimpleOnGestureListener() {
            private val SWIPE_THRESHOLD = 100
            private val SWIPE_VELOCITY_THRESHOLD = 100

            override fun onDown(e: MotionEvent): Boolean = true

            override fun onDoubleTap(e: MotionEvent): Boolean {
                fallbackGestureHandled = true
                cancelPendingLongPress()
                callbacks?.onUnconsumedDoubleTap()
                return true
            }

            override fun onSingleTapUp(e: MotionEvent): Boolean {
                fallbackGestureHandled = true
                if (!longPressTriggered && !activeDrag && !isEditMode) {
                    callbacks?.onUnconsumedTap(
                        downRawX = downRawX,
                        downRawY = downRawY,
                        upRawX = e.rawX,
                        upRawY = e.rawY,
                        multiTouch = maxPointerCount > 1,
                    )
                }
                return super.onSingleTapUp(e)
            }

            override fun onFling(
                e1: MotionEvent?,
                e2: MotionEvent,
                velocityX: Float,
                velocityY: Float,
            ): Boolean {
                val diffY = e2.y - (e1?.y ?: 0f)
                val diffX = e2.x - (e1?.x ?: 0f)
                if (abs(diffX) > abs(diffY)) {
                    if (abs(diffX) > SWIPE_THRESHOLD && abs(velocityX) > SWIPE_VELOCITY_THRESHOLD) {
                        fallbackGestureHandled = true
                        if (diffX > 0) callbacks?.onUnconsumedSwipeRight() else callbacks?.onUnconsumedSwipeLeft()
                        return true
                    }
                } else {
                    if (abs(diffY) > SWIPE_THRESHOLD && abs(velocityY) > SWIPE_VELOCITY_THRESHOLD) {
                        fallbackGestureHandled = true
                        if (diffY < 0) callbacks?.onUnconsumedSwipeUp() else callbacks?.onUnconsumedSwipeDown()
                        return true
                    }
                }
                return false
            }
        }
    )

    init {
        setWillNotDraw(false)
        clipChildren = true
        clipToPadding = true
        val primaryColor = context.getColorFromAttr(R.attr.primaryColor)
        val inverseColor = context.getColorFromAttr(R.attr.primaryInverseColor)
        borderPaint.color = context.getColorFromAttr(R.attr.primaryColorTrans50)
        selectedBorderPaint.color = primaryColor
        handleFillPaint.color = primaryColor
        handleStrokePaint.color = inverseColor

        contentContainer.addView(
            contentView,
            LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
        )
        addView(
            contentContainer,
            LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
        )
    }

    fun applyAppearance(item: HomeWidgetItem) {
        val coercedRadius = item.cornerRadiusDp.coerceIn(0, HomeWidgetItem.MAX_CORNER_RADIUS_DP)
        val coercedThickness = item.borderThicknessDp.coerceIn(
            HomeWidgetItem.MIN_BORDER_THICKNESS_DP,
            HomeWidgetItem.MAX_BORDER_THICKNESS_DP
        )
        if (cornerRadiusDp == coercedRadius &&
            borderEnabled == item.borderEnabled &&
            borderColor == item.borderColor &&
            borderThicknessDp == coercedThickness
        ) {
            return
        }
        cornerRadiusDp = coercedRadius
        borderEnabled = item.borderEnabled
        borderColor = item.borderColor
        borderThicknessDp = coercedThickness
        updateContentClipping()
        invalidate()
    }

    private fun updateContentClipping() {
        val radiusPx = cornerRadiusDp * resources.displayMetrics.density
        if (radiusPx > 0f) {
            contentContainer.clipChildren = true
            contentContainer.clipToPadding = true
            contentContainer.outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(view: View, outline: Outline) {
                    val maxRadius = minOf(view.width, view.height) / 2f
                    outline.setRoundRect(
                        0,
                        0,
                        view.width,
                        view.height,
                        radiusPx.coerceAtMost(maxRadius)
                    )
                }
            }
            contentContainer.clipToOutline = true
        } else {
            contentContainer.clipChildren = false
            contentContainer.clipToPadding = false
            contentContainer.clipToOutline = false
            contentContainer.outlineProvider = null
        }
        contentContainer.invalidateOutline()
    }

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        if (isEditMode) {
            return true
        }
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downRawX = ev.rawX
                downRawY = ev.rawY
                maxPointerCount = ev.pointerCount
                longPressTriggered = false
                activeDrag = false
                pendingLongPress = true
                removeCallbacks(longPressRunnable)
                postDelayed(longPressRunnable, Constants.LONG_PRESS_DELAY_MS)
                return false
            }

            MotionEvent.ACTION_MOVE -> {
                if (ev.pointerCount > maxPointerCount) {
                    maxPointerCount = ev.pointerCount
                }
                if (longPressTriggered) {
                    return true
                }
                if (pendingLongPress && (abs(ev.rawX - downRawX) > touchSlop || abs(ev.rawY - downRawY) > touchSlop)) {
                    cancelPendingLongPress()
                }
                return false
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                cancelPendingLongPress()
                return false
            }
        }
        return false
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (isEditMode) {
            return handleEditTouch(event)
        }
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downRawX = event.rawX
                downRawY = event.rawY
                maxPointerCount = event.pointerCount
                longPressTriggered = false
                activeDrag = false
                fallbackGestureHandled = false
                pendingLongPress = true
                removeCallbacks(longPressRunnable)
                postDelayed(longPressRunnable, Constants.LONG_PRESS_DELAY_MS)
                fallbackGestureDetector.onTouchEvent(event)
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                if (event.pointerCount > maxPointerCount) {
                    maxPointerCount = event.pointerCount
                }
                if (longPressTriggered && activeDrag) {
                    callbacks?.onWidgetDragMove(this, event.rawX, event.rawY)
                    return true
                }
                if (pendingLongPress && (abs(event.rawX - downRawX) > touchSlop || abs(event.rawY - downRawY) > touchSlop)) {
                    cancelPendingLongPress()
                }
                fallbackGestureDetector.onTouchEvent(event)
                return true
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                cancelPendingLongPress()
                if (longPressTriggered && activeDrag) {
                    activeDrag = false
                    longPressTriggered = false
                    callbacks?.onWidgetDragEnd(this)
                    return true
                }
                fallbackGestureDetector.onTouchEvent(event)
                if (event.actionMasked == MotionEvent.ACTION_UP && !fallbackGestureHandled && !isEditMode) {
                    callbacks?.onUnconsumedTap(
                        downRawX = downRawX,
                        downRawY = downRawY,
                        upRawX = event.rawX,
                        upRawY = event.rawY,
                        multiTouch = maxPointerCount > 1,
                    )
                }
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    private fun handleEditTouch(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downRawX = event.rawX
                downRawY = event.rawY
                activeDrag = false
                callbacks?.onWidgetSelectedInEdit(this)
                val edge = if (isSelectedInEdit) hitTestResizeHandle(event.x, event.y) else ResizeEdge.NONE
                callbacks?.onWidgetDragStart(this, event.rawX, event.rawY, edge)
                activeDrag = true
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                if (activeDrag) {
                    callbacks?.onWidgetDragMove(this, event.rawX, event.rawY)
                }
                return true
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (activeDrag) {
                    activeDrag = false
                    callbacks?.onWidgetDragEnd(this)
                }
                return true
            }
        }
        return true
    }

    private fun hitTestResizeHandle(localX: Float, localY: Float): ResizeEdge {
        if (!allowHorizontalResize && !allowVerticalResize) return ResizeEdge.NONE
        val w = width.toFloat()
        val h = height.toFloat()
        val r = handleHitRadiusPx
        if (allowHorizontalResize && allowVerticalResize) {
            when {
                localX <= r && localY <= r -> return ResizeEdge.TOP_LEFT
                localX >= w - r && localY <= r -> return ResizeEdge.TOP_RIGHT
                localX <= r && localY >= h - r -> return ResizeEdge.BOTTOM_LEFT
                localX >= w - r && localY >= h - r -> return ResizeEdge.BOTTOM_RIGHT
            }
        }
        if (allowHorizontalResize) {
            val midY = h / 2f
            if (abs(localY - midY) <= r) {
                if (localX <= r) return ResizeEdge.LEFT
                if (localX >= w - r) return ResizeEdge.RIGHT
            }
        }
        if (allowVerticalResize) {
            val midX = w / 2f
            if (abs(localX - midX) <= r) {
                if (localY <= r) return ResizeEdge.TOP
                if (localY >= h - r) return ResizeEdge.BOTTOM
            }
        }
        return ResizeEdge.NONE
    }

    private fun cancelPendingLongPress() {
        pendingLongPress = false
        removeCallbacks(longPressRunnable)
    }

    private fun cancelChildTouches() {
        val now = android.os.SystemClock.uptimeMillis()
        val cancelEvent = MotionEvent.obtain(now, now, MotionEvent.ACTION_CANCEL, 0f, 0f, 0)
        for (i in 0 until childCount) {
            getChildAt(i).dispatchTouchEvent(cancelEvent)
        }
        cancelEvent.recycle()
    }

    override fun onDetachedFromWindow() {
        cancelPendingLongPress()
        super.onDetachedFromWindow()
    }

    override fun dispatchDraw(canvas: Canvas) {
        super.dispatchDraw(canvas)
        if (borderEnabled && width > 0 && height > 0) {
            val density = resources.displayMetrics.density
            val strokePx = (borderThicknessDp * density).coerceAtLeast(1f)
            val halfStroke = strokePx / 2f
            val maxRadius = minOf(width, height) / 2f
            val outerRadiusPx = (cornerRadiusDp * density).coerceAtMost(maxRadius)
            val strokeRadius = (outerRadiusPx - halfStroke).coerceAtLeast(0f)
            customBorderPaint.color = borderColor
            customBorderPaint.strokeWidth = strokePx
            customBorderRectF.set(
                halfStroke,
                halfStroke,
                width - halfStroke,
                height - halfStroke,
            )
            if (strokeRadius > 0f) {
                canvas.drawRoundRect(customBorderRectF, strokeRadius, strokeRadius, customBorderPaint)
            } else {
                canvas.drawRect(customBorderRectF, customBorderPaint)
            }
        }
        if (!isEditMode || width <= 0 || height <= 0) return

        rectF.set(
            borderInsetPx,
            borderInsetPx,
            width - borderInsetPx,
            height - borderInsetPx,
        )
        val radius = 12.dpToPx().toFloat()
        canvas.drawRoundRect(
            rectF,
            radius,
            radius,
            if (isSelectedInEdit) selectedBorderPaint else borderPaint,
        )

        if (isSelectedInEdit && (allowHorizontalResize || allowVerticalResize)) {
            val handles = mutableListOf<Pair<Float, Float>>()
            if (allowHorizontalResize && allowVerticalResize) {
                handles.add(rectF.left to rectF.top)
                handles.add(rectF.right to rectF.top)
                handles.add(rectF.left to rectF.bottom)
                handles.add(rectF.right to rectF.bottom)
            }
            if (allowHorizontalResize) {
                handles.add(rectF.left to rectF.centerY())
                handles.add(rectF.right to rectF.centerY())
            }
            if (allowVerticalResize) {
                handles.add(rectF.centerX() to rectF.top)
                handles.add(rectF.centerX() to rectF.bottom)
            }
            for ((cx, cy) in handles) {
                canvas.drawCircle(cx, cy, handleDrawRadiusPx, handleFillPaint)
                canvas.drawCircle(cx, cy, handleDrawRadiusPx, handleStrokePaint)
            }
        }
    }
}
