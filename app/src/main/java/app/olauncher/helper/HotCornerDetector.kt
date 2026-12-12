package app.olauncher.helper

import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

enum class HotCorner {
    BOTTOM_LEFT,
    BOTTOM_RIGHT,
}

data class HotCornerInsets(
    val left: Int = 0,
    val top: Int = 0,
    val right: Int = 0,
    val bottom: Int = 0,
    val gestureLeft: Int = 0,
    val gestureRight: Int = 0,
    val gestureBottom: Int = 0,
    val tappableBottom: Int = 0,
    val mandatoryBottom: Int = 0,
) {
    /**
     * Three-button navigation reserves a solid tappable bar at the bottom without side-edge
     * swipe gesture regions.
     */
    fun isThreeButtonNav(): Boolean {
        return tappableBottom > 0 && gestureLeft == 0 && gestureRight == 0
    }
}

/**
 * Pure geometry and touch-arbitration helper for bottom-left and bottom-right hot corners.
 * Accounts for system bar, display cutout, tappable nav bar, and gesture navigation insets,
 * enforcing Euclidean touch-slop + same-zone release rules so swipes, scrolling, and drags
 * never trigger a corner launch.
 */
class HotCornerDetector(
    private var zoneWidthPx: Int,
    private var zoneHeightPx: Int,
    private val touchSlopPx: Int,
) {
    private var activeDownCorner: HotCorner? = null
    private var downX: Float = 0f
    private var downY: Float = 0f
    private var pointerCountExceeded = false
    private var movedBeyondSlop = false

    fun updateZoneDimensions(widthPx: Int, heightPx: Int) {
        zoneWidthPx = widthPx
        zoneHeightPx = heightPx
    }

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
        if (!isWithinTapSlop(downX, downY, x, y)) {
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
            isWithinTapSlop(downX, downY, upX, upY)
        activeDownCorner = null
        if (!valid) return null
        val upCorner = hitTest(upX, upY, width, height, insets)
        return if (upCorner == downCorner) downCorner else null
    }

    /**
     * Resolves a tap forwarded from a non-consuming child widget frame without mutating
     * the root detector's ongoing touch sequence.
     */
    fun resolveUnconsumedTap(
        downX: Float,
        downY: Float,
        upX: Float,
        upY: Float,
        pointerCountExceeded: Boolean,
        width: Int,
        height: Int,
        insets: HotCornerInsets,
    ): HotCorner? {
        if (pointerCountExceeded || !isWithinTapSlop(downX, downY, upX, upY)) return null
        val downCorner = hitTest(downX, downY, width, height, insets) ?: return null
        val upCorner = hitTest(upX, upY, width, height, insets) ?: return null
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

        val maxSideFraction = (width * 0.45f).toInt()
        val isThreeButton = insets.isThreeButtonNav()

        val effectiveW: Int
        val effectiveH: Int
        val topBound: Float
        val maxY: Float
        val effectiveLeftOffset: Int
        val effectiveRightOffset: Int

        if (isThreeButton) {
            // In 3-button nav, the bottom bar is owned by Android buttons (Back/Home/Recents).
            // Position the hitbox strictly ABOVE the navigation bar and extend slightly inward/upward
            // so users can comfortably tap without grazing Android nav controls.
            val navBarHeight = max(insets.bottom, max(insets.tappableBottom, insets.mandatoryBottom))
            effectiveW = (zoneWidthPx * 1.15f).roundToInt()
            effectiveH = (zoneHeightPx * 1.12f).roundToInt()
            maxY = (height - navBarHeight).coerceAtLeast(0).toFloat()
            topBound = (maxY - effectiveH).coerceAtLeast(0f)
            effectiveLeftOffset = insets.left
            effectiveRightOffset = insets.right
        } else {
            // In gesture navigation, anchor above the bottom gesture/pill region while still allowing
            // delivered taps down to the lower edge, and shift slightly inward from edge-back strips.
            val effectiveBottom = max(insets.bottom, max(insets.gestureBottom, insets.mandatoryBottom))
            effectiveW = zoneWidthPx
            effectiveH = zoneHeightPx
            maxY = height.toFloat()
            topBound = (height - effectiveBottom - effectiveH).coerceAtLeast(0).toFloat()
            effectiveLeftOffset = max(insets.left, insets.gestureLeft / 2)
            effectiveRightOffset = max(insets.right, insets.gestureRight / 2)
        }

        if (y < topBound || y > maxY) return null

        val leftMaxX = min(effectiveLeftOffset + effectiveW, maxSideFraction).toFloat()
        val rightMinX = max(width - effectiveRightOffset - effectiveW, width - maxSideFraction).toFloat()

        return when {
            x >= 0f && x <= leftMaxX -> HotCorner.BOTTOM_LEFT
            x >= rightMinX && x <= width.toFloat() -> HotCorner.BOTTOM_RIGHT
            else -> null
        }
    }

    private fun isWithinTapSlop(x1: Float, y1: Float, x2: Float, y2: Float): Boolean {
        val dx = x2 - x1
        val dy = y2 - y1
        val limit = touchSlopPx.toLong()
        return (dx * dx + dy * dy) <= (limit * limit).toFloat()
    }
}
