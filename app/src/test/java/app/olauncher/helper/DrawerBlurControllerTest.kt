package app.olauncher.helper

import android.os.Build
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DrawerBlurControllerTest {

    @Test
    fun supportsRenderEffectBlur_gatedAtApi31() {
        assertFalse(DrawerBlurCalculator.supportsRenderEffectBlur(Build.VERSION_CODES.N))
        assertFalse(DrawerBlurCalculator.supportsRenderEffectBlur(Build.VERSION_CODES.R))
        assertTrue(DrawerBlurCalculator.supportsRenderEffectBlur(Build.VERSION_CODES.S))
        assertTrue(DrawerBlurCalculator.supportsRenderEffectBlur(35))
    }

    @Test
    fun computeBlurRadiusPx_returnsZeroWhenDisabledOrUnsupportedOrTiny() {
        assertEquals(
            0f,
            DrawerBlurCalculator.computeBlurRadiusPx(
                fraction = 1f,
                blurEnabled = false,
                reduceMotion = false,
                supportsRenderEffect = true,
                maxRadiusPx = 32f,
            ),
            0.001f,
        )
        assertEquals(
            0f,
            DrawerBlurCalculator.computeBlurRadiusPx(
                fraction = 1f,
                blurEnabled = true,
                reduceMotion = true,
                supportsRenderEffect = true,
                maxRadiusPx = 32f,
            ),
            0.001f,
        )
        assertEquals(
            0f,
            DrawerBlurCalculator.computeBlurRadiusPx(
                fraction = 1f,
                blurEnabled = true,
                reduceMotion = false,
                supportsRenderEffect = false,
                maxRadiusPx = 32f,
            ),
            0.001f,
        )
        assertEquals(
            0f,
            DrawerBlurCalculator.computeBlurRadiusPx(
                fraction = 0.01f,
                blurEnabled = true,
                reduceMotion = false,
                supportsRenderEffect = true,
                maxRadiusPx = 32f,
            ),
            0.001f,
        )
    }

    @Test
    fun computeBlurRadiusPx_scalesSmoothlyWhenEnabled() {
        assertEquals(
            16f,
            DrawerBlurCalculator.computeBlurRadiusPx(
                fraction = 0.5f,
                blurEnabled = true,
                reduceMotion = false,
                supportsRenderEffect = true,
                maxRadiusPx = 32f,
            ),
            0.001f,
        )
        assertEquals(
            32f,
            DrawerBlurCalculator.computeBlurRadiusPx(
                fraction = 1.5f,
                blurEnabled = true,
                reduceMotion = false,
                supportsRenderEffect = true,
                maxRadiusPx = 32f,
            ),
            0.001f,
        )
    }

    @Test
    fun computeScrimAlpha_providesFallbackDimBelowApi31AndSubtleVeilAbove() {
        assertEquals(
            0f,
            DrawerBlurCalculator.computeScrimAlpha(
                fraction = 1f,
                blurEnabled = false,
                supportsRenderEffect = false,
            ),
            0.001f,
        )
        assertEquals(
            DrawerBlurCalculator.BLUR_SCRIM_ALPHA_WITH_EFFECT,
            DrawerBlurCalculator.computeScrimAlpha(
                fraction = 1f,
                blurEnabled = true,
                supportsRenderEffect = true,
            ),
            0.001f,
        )
        assertEquals(
            DrawerBlurCalculator.BLUR_SCRIM_ALPHA_FALLBACK,
            DrawerBlurCalculator.computeScrimAlpha(
                fraction = 1f,
                blurEnabled = true,
                supportsRenderEffect = false,
            ),
            0.001f,
        )
    }

    @Test
    fun computeHomeContentAlpha_fadesOutCompletelyAsDrawerOpens() {
        assertEquals(1f, DrawerBlurCalculator.computeHomeContentAlpha(0f), 0.001f)
        assertEquals(0.5f, DrawerBlurCalculator.computeHomeContentAlpha(0.5f), 0.001f)
        assertEquals(0f, DrawerBlurCalculator.computeHomeContentAlpha(1f), 0.001f)
    }

    @Test
    fun computeHomeTranslationY_translatesUpByOnePercentMatchingOriginalSlideOutTop() {
        assertEquals(0f, DrawerBlurCalculator.computeHomeTranslationY(0f, 2400), 0.001f)
        assertEquals(-24f, DrawerBlurCalculator.computeHomeTranslationY(1f, 2400), 0.001f)
    }
}
