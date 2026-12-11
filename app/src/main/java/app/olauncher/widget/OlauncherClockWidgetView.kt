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
        clockView.isVisible = visible && Constants.DateTime.isTimeVisible(prefs.dateTimeVisibility)
        dateView.isVisible = visible && Constants.DateTime.isDateVisible(prefs.dateTimeVisibility)
        hiddenHintView.isVisible = !visible && isEditMode
        dateTimeLayout.gravity = prefs.homeAlignment or Gravity.CENTER_VERTICAL

        val dateFormat = SimpleDateFormat("EEE, d MMM", Locale.getDefault())
        var dateText = dateFormat.format(Date())
        if (!prefs.showStatusBar) {
            val battery = (context.getSystemService(Context.BATTERY_SERVICE) as BatteryManager)
                .getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
            if (battery > 0) {
                dateText = context.getString(R.string.day_battery, dateText, battery)
            }
        }
        dateView.text = dateText.replace(".,", ",")
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (h <= 0 || w <= 0) return
        val density = resources.displayMetrics.density
        val heightDp = h / density
        val widthDp = w / density
        val scale = minOf(
            (heightDp / 136f).coerceIn(0.45f, 1.25f),
            (widthDp / 220f).coerceIn(0.55f, 1.15f),
        )
        clockView.setTextSize(TypedValue.COMPLEX_UNIT_PX, defaultTimeSizePx * scale)
        dateView.setTextSize(TypedValue.COMPLEX_UNIT_PX, defaultDateSizePx * scale.coerceAtLeast(0.75f))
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
