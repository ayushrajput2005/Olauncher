package app.olauncher.widget

import org.junit.Assert.assertTrue
import org.junit.Test

class ClockTypographyCalculatorTest {

    @Test
    fun `small and wide clock bounds keep time and date inside available height`() {
        val fit = ClockTypographyCalculator.compute(
            innerWidthPx = 900,
            innerHeightPx = 180,
            baseClockSizePx = 170f,
            baseDateSizePx = 48f,
            showClock = true,
            showDate = true,
            sampleClockWidthAtBasePx = 420f,
            sampleDateWidthAtBasePx = 310f,
            minClockSizePx = 42f,
            maxClockSizePx = 240f,
            minDateSizePx = 26f,
            maxDateSizePx = 68f,
        )
        assertTrue(fit.clockSizePx in 42f..180f)
        assertTrue(fit.dateSizePx >= 26f)
        assertTrue(fit.clockSizePx + fit.dateSizePx <= 180f)
    }

    @Test
    fun `narrow clock bounds scale down time to avoid wrapping`() {
        val fit = ClockTypographyCalculator.compute(
            innerWidthPx = 260,
            innerHeightPx = 500,
            baseClockSizePx = 170f,
            baseDateSizePx = 48f,
            showClock = true,
            showDate = true,
            sampleClockWidthAtBasePx = 520f, // double available width at base size
            sampleDateWidthAtBasePx = 380f,
            minClockSizePx = 42f,
            maxClockSizePx = 240f,
            minDateSizePx = 24f,
            maxDateSizePx = 68f,
        )
        // Base 170f * (260 * 0.94 / 520) = ~79.9f
        assertTrue(fit.clockSizePx < 90f)
        assertTrue(fit.dateSizePx < 48f)
    }

    @Test
    fun `repeated size cycles produce identical deterministic fit`() {
        val first = ClockTypographyCalculator.compute(
            innerWidthPx = 620,
            innerHeightPx = 320,
            baseClockSizePx = 170f,
            baseDateSizePx = 48f,
            showClock = true,
            showDate = true,
            sampleClockWidthAtBasePx = 420f,
            sampleDateWidthAtBasePx = 310f,
            minClockSizePx = 42f,
            maxClockSizePx = 240f,
            minDateSizePx = 26f,
            maxDateSizePx = 68f,
        )
        val afterSmall = ClockTypographyCalculator.compute(
            innerWidthPx = 300,
            innerHeightPx = 150,
            baseClockSizePx = 170f,
            baseDateSizePx = 48f,
            showClock = true,
            showDate = true,
            sampleClockWidthAtBasePx = 420f,
            sampleDateWidthAtBasePx = 310f,
            minClockSizePx = 42f,
            maxClockSizePx = 240f,
            minDateSizePx = 26f,
            maxDateSizePx = 68f,
        )
        val restored = ClockTypographyCalculator.compute(
            innerWidthPx = 620,
            innerHeightPx = 320,
            baseClockSizePx = 170f,
            baseDateSizePx = 48f,
            showClock = true,
            showDate = true,
            sampleClockWidthAtBasePx = 420f,
            sampleDateWidthAtBasePx = 310f,
            minClockSizePx = 42f,
            maxClockSizePx = 240f,
            minDateSizePx = 26f,
            maxDateSizePx = 68f,
        )
        assertTrue(first == restored)
        assertTrue(afterSmall.clockSizePx < first.clockSizePx)
    }
}
