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
}
