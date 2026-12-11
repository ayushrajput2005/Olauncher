package app.olauncher.widget

import android.content.Context
import android.content.pm.LauncherApps
import android.os.Build
import android.util.AttributeSet
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import app.olauncher.R
import app.olauncher.data.Prefs
import app.olauncher.helper.getUserHandleFromString
import app.olauncher.helper.isPackageInstalled
import app.olauncher.listener.ViewSwipeTouchListener

class OlauncherHomeAppsWidgetView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : FrameLayout(context, attrs) {

    interface Listener {
        fun onHomeAppClicked(location: Int)
        fun onHomeAppEditRequested(location: Int)
        fun onSwipeLeft()
        fun onSwipeRight()
        fun onSwipeUp()
        fun onSwipeDown()
    }

    private val homeAppsLayout: LinearLayout
    private val appViews: List<TextView>
    private var listener: Listener? = null
    private var editMode = false

    init {
        LayoutInflater.from(context).inflate(R.layout.widget_olauncher_home_apps, this, true)
        homeAppsLayout = findViewById(R.id.homeAppsLayout)
        appViews = listOf(
            findViewById(R.id.homeApp1),
            findViewById(R.id.homeApp2),
            findViewById(R.id.homeApp3),
            findViewById(R.id.homeApp4),
            findViewById(R.id.homeApp5),
            findViewById(R.id.homeApp6),
            findViewById(R.id.homeApp7),
            findViewById(R.id.homeApp8),
        )
        appViews.forEachIndexed { index, textView ->
            val location = index + 1
            textView.setOnTouchListener(object : ViewSwipeTouchListener(context, textView) {
                override fun onSwipeLeft() {
                    if (!editMode) listener?.onSwipeLeft()
                }

                override fun onSwipeRight() {
                    if (!editMode) listener?.onSwipeRight()
                }

                override fun onSwipeUp() {
                    if (!editMode) listener?.onSwipeUp()
                }

                override fun onSwipeDown() {
                    if (!editMode) listener?.onSwipeDown()
                }

                override fun onClick(view: View) {
                    if (editMode) listener?.onHomeAppEditRequested(location)
                    else listener?.onHomeAppClicked(location)
                }
            })
            textView.setOnClickListener {
                if (editMode) listener?.onHomeAppEditRequested(location)
                else listener?.onHomeAppClicked(location)
            }
        }
    }

    fun setListener(listener: Listener?) {
        this.listener = listener
    }

    fun setEditMode(isEditMode: Boolean) {
        this.editMode = isEditMode
    }

    fun updateAlignment(prefs: Prefs) {
        val horizontalGravity = prefs.homeAlignment
        val verticalGravity = if (prefs.homeBottomAlignment) Gravity.BOTTOM else Gravity.CENTER_VERTICAL
        homeAppsLayout.gravity = horizontalGravity or verticalGravity
        appViews.forEach { it.gravity = horizontalGravity }
    }

    fun bind(prefs: Prefs, appCountUpdated: Boolean) {
        updateAlignment(prefs)
        if (appCountUpdated) {
            appViews.forEach { it.visibility = View.GONE }
        }
        val count = prefs.homeAppsNum.coerceIn(0, appViews.size)
        for (i in appViews.indices) {
            val location = i + 1
            val tv = appViews[i]
            if (location > count) {
                tv.visibility = View.GONE
                continue
            }
            tv.visibility = View.VISIBLE
            val ok = setHomeAppText(
                textView = tv,
                appName = prefs.getAppName(location),
                packageName = prefs.getAppPackage(location),
                userString = prefs.getAppUser(location),
                isShortcut = prefs.getIsShortcut(location),
                shortcutId = prefs.getShortcutId(location),
            )
            if (!ok) {
                // Keep slot state clean if app/shortcut was uninstalled
                when (location) {
                    1 -> { prefs.appName1 = ""; prefs.appPackage1 = "" }
                    2 -> { prefs.appName2 = ""; prefs.appPackage2 = "" }
                    3 -> { prefs.appName3 = ""; prefs.appPackage3 = "" }
                    4 -> { prefs.appName4 = ""; prefs.appPackage4 = "" }
                    5 -> { prefs.appName5 = ""; prefs.appPackage5 = "" }
                    6 -> { prefs.appName6 = ""; prefs.appPackage6 = "" }
                    7 -> { prefs.appName7 = ""; prefs.appPackage7 = "" }
                    8 -> { prefs.appName8 = ""; prefs.appPackage8 = "" }
                }
            }
        }
    }

    private fun setHomeAppText(
        textView: TextView,
        appName: String,
        packageName: String,
        userString: String,
        isShortcut: Boolean,
        shortcutId: String?,
    ): Boolean {
        val userHandle = getUserHandleFromString(context, userString)
        if (isShortcut && Build.VERSION.SDK_INT >= Build.VERSION_CODES.N_MR1) {
            val launcherApps = context.getSystemService(Context.LAUNCHER_APPS_SERVICE) as LauncherApps
            val query = LauncherApps.ShortcutQuery().apply {
                setPackage(packageName)
                setQueryFlags(LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED)
            }
            return try {
                val shortcuts = launcherApps.getShortcuts(query, userHandle)
                if (shortcuts?.any { it.id == shortcutId } == true) {
                    textView.text = appName
                    true
                } else {
                    textView.text = ""
                    false
                }
            } catch (e: Exception) {
                e.printStackTrace()
                textView.text = ""
                false
            }
        }
        if (isPackageInstalled(context, packageName, userString)) {
            textView.text = appName
            return true
        }
        textView.text = ""
        return false
    }
}
