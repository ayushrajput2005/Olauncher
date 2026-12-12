package app.olauncher.widget

import android.content.Context
import android.os.BatteryManager
import android.util.AttributeSet
import android.util.TypedValue
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextClock
import android.widget.TextView
import androidx.core.view.isVisible
import app.olauncher.R
import app.olauncher.data.Constants
import app.olauncher.data.Prefs
import app.olauncher.listener.ViewSwipeTouchListener
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class OlauncherClockWidgetView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : FrameLayout(context, attrs) {

    interface Listener {
        fun onClockClicked()
        fun onDateClicked()
        fun onSwipeLeft()
        fun onSwipeRight()
        fun onSwipeUp()
        fun onSwipeDown()
    }

    private val dateTimeLayout: LinearLayout
    val clockView: TextClock
    val dateView: TextView
    private val hiddenHintView: TextView
    private val defaultTimeSizePx: Float
    private val defaultDateSizePx: Float
    private var listener: Listener? = null

    private var lastFittedW = -1
    private var lastFittedH = -1
    private var lastShowClock = true
    private var lastShowDate = true
    private var lastDateSample = ""

    init {
        LayoutInflater.from(context).inflate(R.layout.widget_olauncher_clock, this, true)
        dateTimeLayout = findViewById(R.id.dateTimeLayout)
        clockView = findViewById(R.id.clock)
        dateView = findViewById(R.id.date)
        hiddenHintView = findViewById(R.id.clockHiddenHint)
        defaultTimeSizePx = resources.getDimension(R.dimen.time_size)
        defaultDateSizePx = resources.getDimension(R.dimen.date_size)

        clockView.setOnTouchListener(createSwipeWrapper(clockView) { listener?.onClockClicked() })
        dateView.setOnTouchListener(createSwipeWrapper(dateView) { listener?.onDateClicked() })
        clockView.setOnClickListener { listener?.onClockClicked() }
        dateView.setOnClickListener { listener?.onDateClicked() }
    }

    fun setListener(listener: Listener?) {
        this.listener = listener
    }

    fun bind(prefs: Prefs, isEditMode: Boolean) {
        val visible = prefs.dateTimeVisibility != Constants.DateTime.OFF
        val showClock = visible && Constants.DateTime.isTimeVisible(prefs.dateTimeVisibility)
        val showDate = visible && Constants.DateTime.isDateVisible(prefs.dateTimeVisibility)
        clockView.isVisible = showClock
        dateView.isVisible = showDate
        hiddenHintView.isVisible = !visible && isEditMode

        val align = prefs.homeAlignment
        dateTimeLayout.gravity = align or Gravity.CENTER_VERTICAL
        clockView.gravity = align
        dateView.gravity = align

        val dateFormat = SimpleDateFormat("EEE, d MMM", Locale.getDefault())
        var dateText = dateFormat.format(Date())
        if (!prefs.showStatusBar) {
            val battery = (context.getSystemService(Context.BATTERY_SERVICE) as BatteryManager)
                .getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
            if (battery > 0) {
                dateText = context.getString(R.string.day_battery, dateText, battery)
            }
        }
        dateText = dateText.replace(".,", ",")
        dateView.text = dateText

        if (lastShowClock != showClock || lastShowDate != showDate || lastDateSample != dateText) {
            lastFittedW = -1
            lastFittedH = -1
            lastShowClock = showClock
            lastShowDate = showDate
            lastDateSample = dateText
            requestLayout()
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val specW = MeasureSpec.getSize(widthMeasureSpec)
        val specH = MeasureSpec.getSize(heightMeasureSpec)
        val modeW = MeasureSpec.getMode(widthMeasureSpec)
        val modeH = MeasureSpec.getMode(heightMeasureSpec)
        if (modeW != MeasureSpec.UNSPECIFIED && modeH != MeasureSpec.UNSPECIFIED && specW > 0 && specH > 0) {
            if (specW != lastFittedW || specH != lastFittedH) {
                lastFittedW = specW
                lastFittedH = specH
                fitTypography(specW, specH)
            }
        }
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
    }

    private fun fitTypography(totalW: Int, totalH: Int) {
        val innerW = (totalW - paddingLeft - paddingRight - dateTimeLayout.paddingLeft - dateTimeLayout.paddingRight).coerceAtLeast(1)
        val innerH = (totalH - paddingTop - paddingBottom - dateTimeLayout.paddingTop - dateTimeLayout.paddingBottom).coerceAtLeast(1)

        val clockPaint = android.graphics.Paint(clockView.paint).apply {
            textSize = defaultTimeSizePx
        }
        val sampleTime = if (clockView.is24HourModeEnabled) "23:59" else "12:59 PM"
        val sampleClockW = clockPaint.measureText(sampleTime)

        val datePaint = android.graphics.Paint(dateView.paint).apply {
            textSize = defaultDateSizePx
        }
        val sampleDateStr = dateView.text?.toString()?.takeIf { it.isNotBlank() } ?: "Wed, 30 Dec, 100%"
        val sampleDateW = datePaint.measureText(sampleDateStr)

        val density = resources.displayMetrics.density
        val fit = ClockTypographyCalculator.compute(
            innerWidthPx = innerW,
            innerHeightPx = innerH,
            baseClockSizePx = defaultTimeSizePx,
            baseDateSizePx = defaultDateSizePx,
            showClock = clockView.isVisible,
            showDate = dateView.isVisible,
            sampleClockWidthAtBasePx = sampleClockW,
            sampleDateWidthAtBasePx = sampleDateW,
            minClockSizePx = 18f * density,
            maxClockSizePx = defaultTimeSizePx * 1.45f,
            minDateSizePx = 11f * density,
            maxDateSizePx = defaultDateSizePx * 1.4f,
        )

        if (kotlin.math.abs(clockView.textSize - fit.clockSizePx) >= 0.5f) {
            clockView.setTextSize(TypedValue.COMPLEX_UNIT_PX, fit.clockSizePx)
        }
        if (kotlin.math.abs(dateView.textSize - fit.dateSizePx) >= 0.5f) {
            dateView.setTextSize(TypedValue.COMPLEX_UNIT_PX, fit.dateSizePx)
        }
    }

    private fun createSwipeWrapper(targetView: View, onTap: () -> Unit): OnTouchListener {
        return object : ViewSwipeTouchListener(context, targetView) {
            override fun onSwipeLeft() {
                listener?.onSwipeLeft()
            }

            override fun onSwipeRight() {
                listener?.onSwipeRight()
            }

            override fun onSwipeUp() {
                listener?.onSwipeUp()
            }

            override fun onSwipeDown() {
                listener?.onSwipeDown()
            }

            override fun onClick(view: View) {
                onTap()
            }
        }
    }
}
