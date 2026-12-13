package app.olauncher.helper

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HotCornerDetectorTest {

    private val width = 1080
    private val height = 2400
    private val zoneW = 144
    private val zoneH = 128
    private val slop = 16
    private val insets = HotCornerInsets(left = 0, top = 80, right = 0, bottom = 96)

    @Test
    fun `tap inside bottom-left zone triggers BOTTOM_LEFT`() {
        val detector = HotCornerDetector(zoneW, zoneH, slop)
        detector.onTouchDown(60f, 2250f, width, height, insets)
        detector.onTouchMove(65f, 2254f, 1)
        val result = detector.resolveTap(66f, 2255f, width, height, insets)
        assertEquals(HotCorner.BOTTOM_LEFT, result)
    }

    @Test
    fun `tap inside bottom-right zone triggers BOTTOM_RIGHT`() {
        val detector = HotCornerDetector(zoneW, zoneH, slop)
        detector.onTouchDown(1020f, 2280f, width, height, insets)
        val result = detector.resolveTap(1024f, 2282f, width, height, insets)
        assertEquals(HotCorner.BOTTOM_RIGHT, result)
    }

    @Test
    fun `tap in bottom center or above zone returns null`() {
        val detector = HotCornerDetector(zoneW, zoneH, slop)
        detector.onTouchDown(540f, 2250f, width, height, insets)
        assertNull(detector.resolveTap(540f, 2250f, width, height, insets))

        detector.onTouchDown(50f, 2100f, width, height, insets)
        assertNull(detector.resolveTap(50f, 2100f, width, height, insets))
    }

    @Test
    fun `swipe starting in corner exceeding touch slop does not trigger`() {
        val detector = HotCornerDetector(zoneW, zoneH, slop)
        detector.onTouchDown(50f, 2250f, width, height, insets)
        detector.onTouchMove(120f, 2250f, 1)
        assertNull(detector.resolveTap(120f, 2250f, width, height, insets))
    }

    @Test
    fun `multi-touch gesture in corner does not trigger`() {
        val detector = HotCornerDetector(zoneW, zoneH, slop)
        detector.onTouchDown(50f, 2250f, width, height, insets)
        detector.onTouchMove(52f, 2250f, 2)
        assertNull(detector.resolveTap(52f, 2250f, width, height, insets))
    }

    @Test
    fun `cancelled touch does not trigger`() {
        val detector = HotCornerDetector(zoneW, zoneH, slop)
        detector.onTouchDown(50f, 2250f, width, height, insets)
        detector.onTouchCancel()
        assertNull(detector.resolveTap(50f, 2250f, width, height, insets))
    }

    @Test
    fun `side insets shift corner detection inward`() {
        val landscapeInsets = HotCornerInsets(left = 60, top = 0, right = 60, bottom = 48)
        val detector = HotCornerDetector(zoneW, zoneH, slop)
        detector.onTouchDown(180f, 2300f, width, height, landscapeInsets)
        assertEquals(HotCorner.BOTTOM_LEFT, detector.resolveTap(180f, 2300f, width, height, landscapeInsets))

        detector.onTouchDown(900f, 2300f, width, height, landscapeInsets)
        assertEquals(HotCorner.BOTTOM_RIGHT, detector.resolveTap(900f, 2300f, width, height, landscapeInsets))
    }

    @Test
    fun `gesture navigation insets expand reachable corner above gesture pill`() {
        // 420dpi (2.625px/dp) Medium zone = 104x92dp -> 273x242px, tapSlop = 24dp -> 63px
        val detector = HotCornerDetector(zoneWidthPx = 273, zoneHeightPx = 242, touchSlopPx = 63)
        val gestureInsets = HotCornerInsets(
            left = 0,
            top = 80,
            right = 0,
            bottom = 63,
            gestureLeft = 63,
            gestureRight = 63,
            gestureBottom = 84,
        )
        // Top of gesture-safe corner: 2400 - 84 - 242 = 2074; comfortable thumb tap inside non-edge region: (240, 2140)
        detector.onTouchDown(240f, 2140f, width, height, gestureInsets)
        assertEquals(HotCorner.BOTTOM_LEFT, detector.resolveTap(260f, 2158f, width, height, gestureInsets))

        // Bottom-right tap with slight thumb drift within 24dp Euclidean slop
        detector.onTouchDown(840f, 2160f, width, height, gestureInsets)
        assertEquals(HotCorner.BOTTOM_RIGHT, detector.resolveTap(820f, 2145f, width, height, gestureInsets))

        // Dead center remains untouched
        detector.onTouchDown(540f, 2200f, width, height, gestureInsets)
        assertNull(detector.resolveTap(540f, 2200f, width, height, gestureInsets))
    }

    @Test
    fun `three-button navigation insets anchor corner strictly above nav bar`() {
        val detector = HotCornerDetector(zoneWidthPx = 273, zoneHeightPx = 242, touchSlopPx = 63)
        val threeButtonInsets = HotCornerInsets(
            left = 0,
            top = 80,
            right = 0,
            bottom = 126,
            gestureLeft = 0,
            gestureRight = 0,
            gestureBottom = 0,
            tappableBottom = 126,
            mandatoryBottom = 126,
        )
        // Strictly above 126px nav bar (maxY = 2274)
        detector.onTouchDown(120f, 2150f, width, height, threeButtonInsets)
        assertEquals(HotCorner.BOTTOM_LEFT, detector.resolveTap(124f, 2154f, width, height, threeButtonInsets))

        // Inside 3-button nav bar area (y > 2274) must NOT trigger
        detector.onTouchDown(120f, 2320f, width, height, threeButtonInsets)
        assertNull(detector.resolveTap(120f, 2320f, width, height, threeButtonInsets))
    }

    @Test
    fun `resolveUnconsumedTap accepts valid child-forwarded corner tap and rejects drag or multitouch`() {
        val detector = HotCornerDetector(zoneWidthPx = 273, zoneHeightPx = 242, touchSlopPx = 63)
        assertEquals(
            HotCorner.BOTTOM_LEFT,
            detector.resolveUnconsumedTap(100f, 2200f, 118f, 2215f, false, width, height, insets),
        )
        assertNull(
            detector.resolveUnconsumedTap(100f, 2200f, 180f, 2200f, false, width, height, insets),
        )
        assertNull(
            detector.resolveUnconsumedTap(100f, 2200f, 105f, 2202f, true, width, height, insets),
        )
    }

    @Test
    fun `updateZoneDimensions changes hit zone size immediately`() {
        val detector = HotCornerDetector(zoneWidthPx = 144, zoneHeightPx = 128, touchSlopPx = 63)
        assertNull(detector.hitTest(240f, 2140f, width, height, insets))
        detector.updateZoneDimensions(widthPx = 273, heightPx = 242)
        assertEquals(HotCorner.BOTTOM_LEFT, detector.hitTest(240f, 2140f, width, height, insets))
    }

    @Test
    fun `tappableBottom excludes nav bar even if OEM reports non-zero side gesture insets`() {
        val detector = HotCornerDetector(zoneWidthPx = 336, zoneHeightPx = 304, touchSlopPx = 84)
        val oemThreeButtonInsets = HotCornerInsets(
            left = 0,
            top = 80,
            right = 0,
            bottom = 126,
            gestureLeft = 42,
            gestureRight = 42,
            gestureBottom = 126,
            tappableBottom = 126,
            mandatoryBottom = 126,
        )
        // Strictly above 126px tappable nav bar
        detector.onTouchDown(200f, 2100f, width, height, oemThreeButtonInsets)
        assertEquals(HotCorner.BOTTOM_LEFT, detector.resolveTap(210f, 2105f, width, height, oemThreeButtonInsets))

        // Inside 3-button nav bar must still be rejected
        detector.onTouchDown(200f, 2330f, width, height, oemThreeButtonInsets)
        assertNull(detector.resolveTap(200f, 2330f, width, height, oemThreeButtonInsets))
    }

    @Test
    fun `extra large gesture zone reaches comfortably inward and upward without invading center`() {
        // 176x160dp @ 2.625px/dp = 462x420px
        val detector = HotCornerDetector(zoneWidthPx = 462, zoneHeightPx = 420, touchSlopPx = 84)
        val gestureInsets = HotCornerInsets(
            left = 0,
            top = 80,
            right = 0,
            bottom = 63,
            gestureLeft = 63,
            gestureRight = 63,
            gestureBottom = 84,
        )
        assertEquals(HotCorner.BOTTOM_LEFT, detector.hitTest(350f, 1950f, width, height, gestureInsets))
        assertEquals(HotCorner.BOTTOM_RIGHT, detector.hitTest(760f, 1950f, width, height, gestureInsets))
        assertNull(detector.hitTest(540f, 2000f, width, height, gestureInsets))
    }
}
