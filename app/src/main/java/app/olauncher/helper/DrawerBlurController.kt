package app.olauncher.helper

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.RenderEffect
import android.graphics.Shader
import android.os.Build
import android.view.View
import android.view.Window
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import androidx.core.view.isVisible

/**
 * Pure transition and blur helpers plus runtime controller that restores the original
 * Olauncher home/widget fade-out on drawer open while animating optional background blur
 * behind the sharp app drawer without per-frame bitmap allocations.
 */
object DrawerBlurCalculator {

    const val MAX_BLUR_RADIUS_DP = 16f
    const val MIN_RENDER_EFFECT_RADIUS_PX = 1f
    const val BLUR_SCRIM_ALPHA_WITH_EFFECT = 0.24f
    const val BLUR_SCRIM_ALPHA_FALLBACK = 0.62f
    const val HOME_TRANSLATE_FRACTION = 0.01f

    fun supportsRenderEffectBlur(sdkInt: Int = Build.VERSION.SDK_INT): Boolean {
        return sdkInt >= Build.VERSION_CODES.S
    }

    fun computeHomeContentAlpha(fraction: Float): Float {
        return (1f - fraction.coerceIn(0f, 1f))
    }

    fun computeHomeTranslationY(fraction: Float, containerHeightPx: Int): Float {
        if (containerHeightPx <= 0) return 0f
        return -containerHeightPx * HOME_TRANSLATE_FRACTION * fraction.coerceIn(0f, 1f)
    }

    fun computeBlurRadiusPx(
        fraction: Float,
        blurEnabled: Boolean,
        reduceMotion: Boolean,
        supportsRenderEffect: Boolean,
        maxRadiusPx: Float,
    ): Float {
        if (!blurEnabled || reduceMotion || !supportsRenderEffect || maxRadiusPx <= 0f) {
            return 0f
        }
        val clampedFraction = fraction.coerceIn(0f, 1f)
        val radius = maxRadiusPx * clampedFraction
        return if (radius < MIN_RENDER_EFFECT_RADIUS_PX) 0f else radius
    }

    fun computeScrimAlpha(
        fraction: Float,
        blurEnabled: Boolean,
        supportsRenderEffect: Boolean,
    ): Float {
        if (!blurEnabled) return 0f
        val clampedFraction = fraction.coerceIn(0f, 1f)
        val maxAlpha = if (supportsRenderEffect) {
            BLUR_SCRIM_ALPHA_WITH_EFFECT
        } else {
            BLUR_SCRIM_ALPHA_FALLBACK
        }
        return maxAlpha * clampedFraction
    }
}

class DrawerBlurController(
    private val context: Context,
    private val window: Window,
    private val backgroundView: View,
    private val scrimView: View,
    private val drawerContainer: View,
) {
    private var animator: ValueAnimator? = null
    private var currentFraction: Float = 0f

    fun show(blurEnabled: Boolean) {
        animator?.cancel()
        val reduceMotion = context.isEinkDisplay() || context.isSystemAnimationsDisabled()
        val maxRadiusPx = (DrawerBlurCalculator.MAX_BLUR_RADIUS_DP * context.resources.displayMetrics.density)
            .coerceIn(12f, 48f)
        val supportsRenderEffect = DrawerBlurCalculator.supportsRenderEffectBlur()

        drawerContainer.isVisible = true
        scrimView.isVisible = blurEnabled

        if (reduceMotion) {
            currentFraction = 1f
            drawerContainer.alpha = 1f
            drawerContainer.translationY = 0f
            applyFraction(
                fraction = 1f,
                blurEnabled = blurEnabled,
                reduceMotion = true,
                supportsRenderEffect = supportsRenderEffect,
                maxRadiusPx = maxRadiusPx,
            )
            return
        }

        val slideDistancePx = 28f * context.resources.displayMetrics.density
        val startFraction = currentFraction.coerceIn(0f, 1f)
        animator = ValueAnimator.ofFloat(startFraction, 1f).apply {
            duration = ANIMATION_DURATION_MS
            interpolator = DecelerateInterpolator()
            addUpdateListener { anim ->
                val f = anim.animatedValue as Float
                currentFraction = f
                drawerContainer.alpha = f
                drawerContainer.translationY = (1f - f) * slideDistancePx
                applyFraction(
                    fraction = f,
                    blurEnabled = blurEnabled,
                    reduceMotion = false,
                    supportsRenderEffect = supportsRenderEffect,
                    maxRadiusPx = maxRadiusPx,
                )
            }
            start()
        }
    }

    fun hide(
        blurEnabled: Boolean,
        immediate: Boolean = false,
        onHidden: () -> Unit,
    ) {
        animator?.cancel()
        val reduceMotion = immediate || context.isEinkDisplay() || context.isSystemAnimationsDisabled()
        if (reduceMotion || currentFraction <= 0f) {
            clearEffects()
            onHidden()
            return
        }

        val maxRadiusPx = (DrawerBlurCalculator.MAX_BLUR_RADIUS_DP * context.resources.displayMetrics.density)
            .coerceIn(12f, 48f)
        val supportsRenderEffect = DrawerBlurCalculator.supportsRenderEffectBlur()
        val slideDistancePx = 28f * context.resources.displayMetrics.density
        var finished = false

        animator = ValueAnimator.ofFloat(currentFraction.coerceIn(0f, 1f), 0f).apply {
            duration = CLOSE_DURATION_MS
            interpolator = DecelerateInterpolator()
            addUpdateListener { anim ->
                val f = anim.animatedValue as Float
                currentFraction = f
                drawerContainer.alpha = f
                drawerContainer.translationY = (1f - f) * slideDistancePx
                applyFraction(
                    fraction = f,
                    blurEnabled = blurEnabled,
                    reduceMotion = false,
                    supportsRenderEffect = supportsRenderEffect,
                    maxRadiusPx = maxRadiusPx,
                )
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationCancel(animation: Animator) {
                    finished = true
                    clearEffects()
                    onHidden()
                }

                override fun onAnimationEnd(animation: Animator) {
                    if (!finished) {
                        finished = true
                        clearEffects()
                        onHidden()
                    }
                }
            })
            start()
        }
    }

    fun clearEffects() {
        animator?.cancel()
        animator = null
        currentFraction = 0f
        backgroundView.alpha = 1f
        backgroundView.translationY = 0f
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            backgroundView.setRenderEffect(null)
            runCatching {
                window.clearFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
                if (window.attributes.blurBehindRadius != 0) {
                    window.attributes = window.attributes.apply { blurBehindRadius = 0 }
                }
            }
        }
        scrimView.alpha = 0f
        scrimView.isVisible = false
        drawerContainer.alpha = 1f
        drawerContainer.translationY = 0f
        drawerContainer.isVisible = false
    }

    private fun applyFraction(
        fraction: Float,
        blurEnabled: Boolean,
        reduceMotion: Boolean,
        supportsRenderEffect: Boolean,
        maxRadiusPx: Float,
    ) {
        val homeAlpha = DrawerBlurCalculator.computeHomeContentAlpha(fraction)
        backgroundView.alpha = homeAlpha
        backgroundView.translationY = if (reduceMotion) {
            0f
        } else {
            DrawerBlurCalculator.computeHomeTranslationY(fraction, backgroundView.height)
        }

        val radius = DrawerBlurCalculator.computeBlurRadiusPx(
            fraction = fraction,
            blurEnabled = blurEnabled,
            reduceMotion = reduceMotion,
            supportsRenderEffect = supportsRenderEffect,
            maxRadiusPx = maxRadiusPx,
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            // Only apply RenderEffect while the home screen is still visible in the fade.
            val effect = if (homeAlpha > 0f && radius >= DrawerBlurCalculator.MIN_RENDER_EFFECT_RADIUS_PX) {
                RenderEffect.createBlurEffect(radius, radius, Shader.TileMode.CLAMP)
            } else {
                null
            }
            backgroundView.setRenderEffect(effect)
            val crossWindowSupported = runCatching {
                val wm = context.getSystemService(WindowManager::class.java)
                wm?.isCrossWindowBlurEnabled == true
            }.getOrDefault(false)
            if (crossWindowSupported) {
                val targetBlurBehind = radius.toInt()
                runCatching {
                    if (targetBlurBehind > 0) {
                        window.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
                    } else {
                        window.clearFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
                    }
                    if (window.attributes.blurBehindRadius != targetBlurBehind) {
                        window.attributes = window.attributes.apply { blurBehindRadius = targetBlurBehind }
                    }
                }
            }
        }
        val scrimAlpha = DrawerBlurCalculator.computeScrimAlpha(
            fraction = fraction,
            blurEnabled = blurEnabled,
            supportsRenderEffect = supportsRenderEffect,
        )
        scrimView.isVisible = scrimAlpha > 0f
        scrimView.alpha = scrimAlpha
    }

    companion object {
        private const val ANIMATION_DURATION_MS = 180L
        private const val CLOSE_DURATION_MS = 150L
    }
}
