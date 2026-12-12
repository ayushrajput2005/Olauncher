package app.olauncher.widget

import kotlin.math.min

data class ClockTypographyFit(
    val clockSizePx: Float,
    val dateSizePx: Float,
)

/**
 * Pure sizing calculator for [OlauncherClockWidgetView] so time and date scale responsively
 * across small, wide, tall, date-only, and repeatedly resized bounds without overflowing.
 */
object ClockTypographyCalculator {

    fun compute(
        innerWidthPx: Int,
        innerHeightPx: Int,
        baseClockSizePx: Float,
        baseDateSizePx: Float,
        showClock: Boolean,
        showDate: Boolean,
        sampleClockWidthAtBasePx: Float,
        sampleDateWidthAtBasePx: Float,
        minClockSizePx: Float,
        maxClockSizePx: Float,
        minDateSizePx: Float,
        maxDateSizePx: Float,
    ): ClockTypographyFit {
        if (innerWidthPx <= 0 || innerHeightPx <= 0) {
            return ClockTypographyFit(baseClockSizePx, baseDateSizePx)
        }
        val availW = innerWidthPx.toFloat()
        val availH = innerHeightPx.toFloat()

        val clockSize: Float = if (!showClock) {
            baseClockSizePx
        } else {
            val heightFraction = if (showDate) 0.54f else 0.78f
            val maxByHeight = availH * heightFraction
            val widthRatio = if (sampleClockWidthAtBasePx > 0f) {
                (availW * 0.94f) / sampleClockWidthAtBasePx
            } else {
                1f
            }
            val maxByWidth = baseClockSizePx * widthRatio
            min(maxByHeight, min(maxByWidth, maxClockSizePx))
                .coerceAtLeast(min(minClockSizePx, availH * 0.5f))
        }

        val dateSize: Float = if (!showDate) {
            baseDateSizePx
        } else {
            val maxHeightForDate = if (showClock) {
                (availH - clockSize * 1.15f).coerceAtLeast(minDateSizePx) * 0.78f
            } else {
                availH * 0.56f
            }
            val proportionalDate = if (showClock) {
                clockSize * (baseDateSizePx / baseClockSizePx.coerceAtLeast(1f))
            } else {
                baseDateSizePx * 1.15f
            }
            val widthRatio = if (sampleDateWidthAtBasePx > 0f) {
                (availW * 0.94f) / sampleDateWidthAtBasePx
            } else {
                1f
            }
            val maxByWidth = baseDateSizePx * widthRatio
            min(min(proportionalDate, maxHeightForDate), min(maxByWidth, maxDateSizePx))
                .coerceAtLeast(min(minDateSizePx, maxHeightForDate))
        }

        return ClockTypographyFit(
            clockSizePx = clockSize,
            dateSizePx = dateSize,
        )
    }
}
