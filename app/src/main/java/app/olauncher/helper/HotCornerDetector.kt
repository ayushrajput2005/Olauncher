package app.olauncher.helper

import kotlin.math.abs

enum class HotCorner {
    BOTTOM_LEFT,
    BOTTOM_RIGHT,
}

data class HotCornerInsets(
    val left: Int = 0,
    val top: Int = 0,
    val right: Int = 0,
    val bottom: Int = 0,
)

/**
 * Pure geometry and touch-arbitration helper for bottom-left and bottom-right hot corners.
 * Accounts for system bar / gesture insets and enforces touch-slop + same-zone release rules
 * so swipes, widget interactions, and accidental drags never trigger a corner launch.
 */
class HotCornerDetector(
    private val zoneWidthPx: Int,
    private val zoneHeightPx: Int,
    private val touchSlopPx: Int,
) {
    private var activeDownCorner: HotCorner? = null
    private var downX: Float = 0f
    private var downY: Float = 0f
    private var pointerCountExceeded = false
    private var movedBeyondSlop = false

    fun onTouchDown(
        x: Float,
        y: Float,
        width: Int,
        height: Int,
        insets: HotCornerInsets,
    ): HotCorner? {
        pointerCountExceeded = false
        movedBeyondSlop = false
        downX = x
        downY = y
        activeDownCorner = hitTest(x, y, width, height, insets)
        return activeDownCorner
    }

    fun onTouchMove(x: Float, y: Float, pointerCount: Int) {
        if (pointerCount > 1) {
            pointerCountExceeded = true
        }
        if (abs(x - downX) > touchSlopPx || abs(y - downY) > touchSlopPx) {
            movedBeyondSlop = true
        }
    }

    fun onTouchCancel() {
        activeDownCorner = null
        pointerCountExceeded = false
        movedBeyondSlop = false
    }

    /**
     * Returns the matched [HotCorner] if both pointer-down and pointer-up landed inside
     * the same corner zone without exceeding touch slop or becoming multi-touch.
     */
    fun resolveTap(
        upX: Float,
        upY: Float,
        width: Int,
        height: Int,
        insets: HotCornerInsets,
    ): HotCorner? {
        val downCorner = activeDownCorner ?: return null
        val valid = !pointerCountExceeded &&
            !movedBeyondSlop &&
            abs(upX - downX) <= touchSlopPx &&
            abs(upY - downY) <= touchSlopPx
        activeDownCorner = null
        if (!valid) return null
        val upCorner = hitTest(upX, upY, width, height, insets)
        return if (upCorner == downCorner) downCorner else null
    }

    fun hitTest(
        x: Float,
        y: Float,
        width: Int,
        height: Int,
        insets: HotCornerInsets,
    ): HotCorner? {
        if (width <= 0 || height <= 0 || zoneWidthPx <= 0 || zoneHeightPx <= 0) return null
        val topBound = (height - insets.bottom - zoneHeightPx).coerceAtLeast(0).toFloat()
        if (y < topBound || y > height.toFloat()) return null

        val leftMaxX = (insets.left + zoneWidthPx).coerceAtMost(width / 2).toFloat()
        val rightMinX = (width - insets.right - zoneWidthPx).coerceAtLeast(width / 2).toFloat()

        return when {
            x >= 0f && x <= leftMaxX -> HotCorner.BOTTOM_LEFT
            x >= rightMinX && x <= width.toFloat() -> HotCorner.BOTTOM_RIGHT
            else -> null
        }
    }
}
