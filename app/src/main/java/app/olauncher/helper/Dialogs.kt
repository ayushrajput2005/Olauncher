package app.olauncher.helper

import android.content.Context
import android.graphics.Color
import android.graphics.Rect
import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.LayoutInflater
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.ScrollView
import android.widget.TextView
import androidx.annotation.DrawableRes
import androidx.annotation.MenuRes
import androidx.annotation.StringRes
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.widget.PopupMenu
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import app.olauncher.R
import app.olauncher.data.Prefs
import app.olauncher.databinding.DialogBaseBinding

/**
 * Pure popup placement calculator keeping popup menus inside usable display bounds
 * (above navigation bars / cutouts) and flipping upward when room below is insufficient.
 */
internal data class PopupPlacement(
    val x: Int,
    val y: Int,
    val width: Int,
    val height: Int,
    val openUpward: Boolean,
)

internal object PopupPlacementCalculator {
    fun compute(
        anchorLeft: Int,
        anchorTop: Int,
        anchorRight: Int,
        anchorBottom: Int,
        popupWidth: Int,
        popupHeight: Int,
        usableLeft: Int,
        usableTop: Int,
        usableRight: Int,
        usableBottom: Int,
        alignEnd: Boolean,
        isRtl: Boolean = false,
    ): PopupPlacement {
        val availW = (usableRight - usableLeft).coerceAtLeast(1)
        val availH = (usableBottom - usableTop).coerceAtLeast(1)
        val clampedW = popupWidth.coerceIn(1, availW)
        val clampedH = popupHeight.coerceIn(1, availH)

        val spaceBelow = (usableBottom - anchorBottom).coerceAtLeast(0)
        val spaceAbove = (anchorTop - usableTop).coerceAtLeast(0)

        val openUpward: Boolean
        val finalH: Int
        val y: Int
        if (spaceBelow >= clampedH) {
            openUpward = false
            finalH = clampedH
            y = anchorBottom.coerceIn(usableTop, (usableBottom - finalH).coerceAtLeast(usableTop))
        } else if (spaceAbove >= clampedH) {
            openUpward = true
            finalH = clampedH
            y = (anchorTop - finalH).coerceIn(usableTop, (usableBottom - finalH).coerceAtLeast(usableTop))
        } else if (spaceAbove > spaceBelow) {
            openUpward = true
            finalH = spaceAbove.coerceAtLeast(1)
            y = (anchorTop - finalH).coerceAtLeast(usableTop)
        } else {
            openUpward = false
            finalH = spaceBelow.coerceAtLeast(1)
            y = anchorBottom.coerceIn(usableTop, (usableBottom - finalH).coerceAtLeast(usableTop))
        }

        val alignRightSide = if (isRtl) !alignEnd else alignEnd
        val desiredX = if (alignRightSide) anchorRight - clampedW else anchorLeft
        val x = desiredX.coerceIn(usableLeft, (usableRight - clampedW).coerceAtLeast(usableLeft))

        return PopupPlacement(
            x = x,
            y = y,
            width = clampedW,
            height = finalH,
            openUpward = openUpward,
        )
    }
}

/**
 * Shows an inset-aware popup menu anchored to this view, staying completely inside usable
 * screen bounds (opening upward when near the bottom nav bar or gesture area).
 * [configure] can add or tweak items before the menu is shown.
 */
fun View.showPopupMenu(
    @MenuRes menuRes: Int = 0,
    gravity: Int = Gravity.END,
    configure: (Menu) -> Unit = {},
    onItemClick: (MenuItem) -> Unit,
): PopupWindow {
    val modelPopup = PopupMenu(context, this)
    if (menuRes != 0) modelPopup.menuInflater.inflate(menuRes, modelPopup.menu)
    configure(modelPopup.menu)

    val visibleItems = mutableListOf<MenuItem>()
    for (i in 0 until modelPopup.menu.size()) {
        val item = modelPopup.menu.getItem(i)
        if (item.isVisible) visibleItems.add(item)
    }

    val density = resources.displayMetrics.density
    val cornerPadV = (6 * density).toInt()
    val itemPadH = (16 * density).toInt()
    val itemPadV = (10 * density).toInt()
    val edgeMargin = (8 * density).toInt()
    val minWidth = (160 * density).toInt()
    val maxWidthCap = (280 * density).toInt()

    val itemContainer = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(0, cornerPadV, 0, cornerPadV)
    }

    val scrollView = ScrollView(context).apply {
        overScrollMode = View.OVER_SCROLL_NEVER
        isVerticalScrollBarEnabled = false
        addView(
            itemContainer,
            ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT),
        )
    }

    val cardContainer = FrameLayout(context).apply {
        setBackgroundResource(R.drawable.rounded_primary_gradient)
        elevation = 8f * density
        addView(
            scrollView,
            ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT),
        )
    }

    val popupWindow = PopupWindow(
        cardContainer,
        ViewGroup.LayoutParams.WRAP_CONTENT,
        ViewGroup.LayoutParams.WRAP_CONTENT,
        true,
    ).apply {
        isOutsideTouchable = true
        setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        elevation = 8f * density
    }

    val selectableBg = TypedValue()
    context.theme.resolveAttribute(android.R.attr.selectableItemBackground, selectableBg, true)
    val textColor = context.getColorFromAttr(R.attr.primaryColor)
    val dimTextColor = context.getColorFromAttr(R.attr.primaryColorTrans50)
    val textSizePx = runCatching { resources.getDimension(R.dimen.text_small) }.getOrDefault(16f * density)

    for (menuItem in visibleItems) {
        val tv = TextView(context).apply {
            text = menuItem.title
            setTextSize(TypedValue.COMPLEX_UNIT_PX, textSizePx)
            setTextColor(if (menuItem.isEnabled) textColor else dimTextColor)
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            isSingleLine = true
            ellipsize = TextUtils.TruncateAt.END
            setPadding(itemPadH, itemPadV, itemPadH, itemPadV)
            if (selectableBg.resourceId != 0) {
                setBackgroundResource(selectableBg.resourceId)
            }
            isEnabled = menuItem.isEnabled
            isClickable = menuItem.isEnabled
            isFocusable = menuItem.isEnabled
            setOnClickListener {
                popupWindow.dismiss()
                onItemClick(menuItem)
            }
        }
        itemContainer.addView(
            tv,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT),
        )
    }

    FontManager.applyFontFromPrefs(cardContainer)

    val usableRect = computeUsableWindowRect(this, edgeMargin)
    val maxAvailW = usableRect.width().coerceAtMost(maxWidthCap).coerceAtLeast(120)
    cardContainer.measure(
        View.MeasureSpec.makeMeasureSpec(maxAvailW, View.MeasureSpec.AT_MOST),
        View.MeasureSpec.makeMeasureSpec(usableRect.height().coerceAtLeast(1), View.MeasureSpec.AT_MOST),
    )
    val desiredW = cardContainer.measuredWidth.coerceIn(minWidth.coerceAtMost(maxAvailW), maxAvailW)
    cardContainer.measure(
        View.MeasureSpec.makeMeasureSpec(desiredW, View.MeasureSpec.EXACTLY),
        View.MeasureSpec.makeMeasureSpec(usableRect.height().coerceAtLeast(1), View.MeasureSpec.AT_MOST),
    )
    val desiredH = cardContainer.measuredHeight.coerceAtLeast(1)

    val anchorPos = IntArray(2)
    getLocationOnScreen(anchorPos)
    val anchorLeft = anchorPos[0]
    val anchorTop = anchorPos[1]
    val anchorRight = anchorLeft + width
    val anchorBottom = anchorTop + height

    val isRtl = layoutDirection == View.LAYOUT_DIRECTION_RTL
    val absGravity = Gravity.getAbsoluteGravity(gravity, layoutDirection)
    val alignEnd = (absGravity and Gravity.HORIZONTAL_GRAVITY_MASK) == Gravity.RIGHT

    val placement = PopupPlacementCalculator.compute(
        anchorLeft = anchorLeft,
        anchorTop = anchorTop,
        anchorRight = anchorRight,
        anchorBottom = anchorBottom,
        popupWidth = desiredW,
        popupHeight = desiredH,
        usableLeft = usableRect.left,
        usableTop = usableRect.top,
        usableRight = usableRect.right,
        usableBottom = usableRect.bottom,
        alignEnd = alignEnd,
        isRtl = isRtl,
    )

    popupWindow.width = placement.width
    popupWindow.height = placement.height
    popupWindow.isClippingEnabled = true
    popupWindow.showAtLocation(rootView, Gravity.NO_GRAVITY, placement.x, placement.y)

    if (!context.isSystemAnimationsDisabled() && !context.isEinkDisplay()) {
        cardContainer.pivotX = if (alignEnd) placement.width.toFloat() else 0f
        cardContainer.pivotY = if (placement.openUpward) placement.height.toFloat() else 0f
        cardContainer.alpha = 0f
        cardContainer.scaleX = 0.94f
        cardContainer.scaleY = 0.90f
        cardContainer.animate()
            .alpha(1f)
            .scaleX(1f)
            .scaleY(1f)
            .setDuration(140L)
            .setInterpolator(DecelerateInterpolator())
            .start()
    }

    return popupWindow
}

private fun computeUsableWindowRect(view: View, edgeMargin: Int): Rect {
    val root = view.rootView
    val rootPos = IntArray(2)
    root.getLocationOnScreen(rootPos)
    val rootLeft = rootPos[0]
    val rootTop = rootPos[1]
    val rootW = root.width.takeIf { it > 0 } ?: view.resources.displayMetrics.widthPixels
    val rootH = root.height.takeIf { it > 0 } ?: view.resources.displayMetrics.heightPixels

    val rootInsets = ViewCompat.getRootWindowInsets(view)
    var leftInset = 0
    var topInset = 0
    var rightInset = 0
    var bottomInset = 0

    if (rootInsets != null) {
        val sys = rootInsets.getInsets(
            WindowInsetsCompat.Type.systemBars() or
                WindowInsetsCompat.Type.displayCutout() or
                WindowInsetsCompat.Type.mandatorySystemGestures() or
                WindowInsetsCompat.Type.tappableElement()
        )
        leftInset = sys.left
        topInset = sys.top
        rightInset = sys.right
        bottomInset = sys.bottom
    }

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        val wm = view.context.getSystemService(WindowManager::class.java)
        val metrics = wm?.currentWindowMetrics
        if (metrics != null) {
            val wi = metrics.windowInsets.getInsetsIgnoringVisibility(
                WindowInsets.Type.navigationBars() or WindowInsets.Type.displayCutout()
            )
            leftInset = maxOf(leftInset, wi.left)
            rightInset = maxOf(rightInset, wi.right)
            bottomInset = maxOf(bottomInset, wi.bottom)
        }
    }

    val safeLeft = (rootLeft + leftInset + edgeMargin).coerceAtMost(rootLeft + rootW / 2)
    val safeTop = (rootTop + topInset + edgeMargin).coerceAtMost(rootTop + rootH / 2)
    val safeRight = (rootLeft + rootW - rightInset - edgeMargin).coerceAtLeast(rootLeft + rootW / 2)
    val safeBottom = (rootTop + rootH - bottomInset - edgeMargin).coerceAtLeast(rootTop + rootH / 2)
    return Rect(safeLeft, safeTop, safeRight, safeBottom)
}

/**
 * App dialog: shows without bringing back a hidden status bar, and blurs the
 * screen behind it on Android 12+, fading blur and dialog out together on dismiss.
 */
class OlDialog(context: Context) : AlertDialog(context) {

    private var blur: WindowBlur? = null

    fun showRespectingStatusBar() {
        val window = window
        if (window == null || Prefs(context).showStatusBar) {
            show()
        } else {
            window.addFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE)
            show()
            window.hideStatusBar()
            window.clearFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE)
        }
        blur = window?.let { WindowBlur(it).apply { fadeIn() } }
    }

    override fun dismiss() {
        val blur = blur ?: return super.dismiss()
        this.blur = null
        blur.fadeOut { super.dismiss() }
    }
}

/**
 * Builds a dialog using the app's own layout: a title row with a close icon,
 * an optional [message] or custom [content], and a text [action] at the end.
 * [content] receives the container so the inflated view keeps its XML margins.
 */
fun Context.createDialog(
    @StringRes title: Int,
    @StringRes action: Int,
    @StringRes message: Int = 0,
    @StringRes neutral: Int = 0,
    @DrawableRes iconRes: Int = 0,
    onNeutral: () -> Unit = {},
    onAction: () -> Unit = {},
    content: ((ViewGroup) -> View)? = null,
): OlDialog {
    val dialog = OlDialog(this)
    val binding = DialogBaseBinding.inflate(LayoutInflater.from(dialog.context))
    binding.tvTitle.setText(title)
    if (iconRes != 0) {
        binding.ivTitleIcon.setImageResource(iconRes)
        binding.ivTitleIcon.isVisible = true
    }
    binding.tvAction.setText(action)
    if (message != 0) {
        binding.tvMessage.setText(message)
        binding.tvMessage.isVisible = true
    }
    if (neutral != 0) {
        binding.tvNeutral.setText(neutral)
        binding.tvNeutral.isVisible = true
    }
    content?.let {
        binding.contentContainer.addView(it(binding.contentContainer))
        binding.contentContainer.isVisible = true
    }
    dialog.setView(binding.root)
    FontManager.applyFontFromPrefs(binding.root)
    binding.ivClose.setOnClickListener { dialog.dismiss() }
    binding.tvNeutral.setOnClickListener {
        onNeutral()
        dialog.dismiss()
    }
    binding.tvAction.setOnClickListener {
        onAction()
        dialog.dismiss()
    }
    return dialog
}

/** Title with a close icon, a message and a single action. */
fun Context.showMessageDialog(
    @StringRes title: Int,
    @StringRes message: Int,
    @StringRes action: Int,
    onAction: () -> Unit,
): OlDialog {
    val dialog = createDialog(title, action, message = message, onAction = onAction)
    dialog.showRespectingStatusBar()
    return dialog
}
