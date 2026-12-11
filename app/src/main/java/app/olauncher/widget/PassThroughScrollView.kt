package app.olauncher.widget

import android.content.Context
import android.util.AttributeSet
import android.view.MotionEvent
import android.widget.ScrollView

/**
 * ScrollView that passes touch events through to parent gesture handlers when its content
 * fits within its viewport and does not need scrolling.
 */
class PassThroughScrollView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : ScrollView(context, attrs, defStyleAttr) {

    private fun canScroll(): Boolean = canScrollVertically(-1) || canScrollVertically(1)

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        if (!canScroll()) return false
        return super.onInterceptTouchEvent(ev)
    }

    override fun onTouchEvent(ev: MotionEvent): Boolean {
        if (!canScroll()) return false
        return super.onTouchEvent(ev)
    }
}
