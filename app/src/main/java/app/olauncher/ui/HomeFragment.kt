package app.olauncher.ui

import android.app.Activity
import android.app.admin.DevicePolicyManager
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.os.Process
import android.util.Log
import android.view.Gravity
import android.view.LayoutInflater
import android.view.Menu
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.RequiresApi
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.bundleOf
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.view.setPadding
import androidx.lifecycle.Observer
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import app.olauncher.MainViewModel
import app.olauncher.R
import app.olauncher.data.AppModel
import app.olauncher.data.Constants
import app.olauncher.data.Prefs
import app.olauncher.databinding.FragmentHomeBinding
import app.olauncher.helper.FontManager
import app.olauncher.helper.HotCorner
import app.olauncher.helper.HotCornerDetector
import app.olauncher.helper.HotCornerInsets
import app.olauncher.helper.OlDialog
import app.olauncher.helper.appUsagePermissionGranted
import app.olauncher.helper.dpToPx
import app.olauncher.helper.expandNotificationDrawer
import app.olauncher.helper.getChangedAppTheme
import app.olauncher.helper.getColorFromAttr
import app.olauncher.helper.getUserHandleFromString
import app.olauncher.helper.isSystemApp
import app.olauncher.helper.openAlarmApp
import app.olauncher.helper.openAppInfo
import app.olauncher.helper.openCalendar
import app.olauncher.helper.openCameraApp
import app.olauncher.helper.openDialerApp
import app.olauncher.helper.setPlainWallpaperByTheme
import app.olauncher.helper.showPopupMenu
import app.olauncher.helper.showToast
import app.olauncher.helper.uninstall
import app.olauncher.listener.OnSwipeTouchListener
import app.olauncher.widget.HomeWidgetCanvas
import app.olauncher.widget.HomeWidgetItem
import app.olauncher.widget.OlauncherAppListWidgetView
import app.olauncher.widget.OlauncherAppWidgetHost
import app.olauncher.widget.OlauncherClockWidgetView
import app.olauncher.widget.OlauncherHomeAppsWidgetView
import app.olauncher.widget.WidgetAppearanceDialog
import app.olauncher.widget.WidgetLayoutCalculator
import app.olauncher.widget.WidgetPickerDialog
import app.olauncher.widget.WidgetProviderMetaResolver
import app.olauncher.widget.WidgetStorage
import app.olauncher.widget.WidgetType
import java.util.UUID
import kotlin.math.roundToInt

class HomeFragment : BaseFragment(), View.OnClickListener, View.OnLongClickListener {

    private lateinit var prefs: Prefs
    private lateinit var viewModel: MainViewModel
    private lateinit var deviceManager: DevicePolicyManager
    private lateinit var widgetStorage: WidgetStorage
    private lateinit var appWidgetManager: AppWidgetManager
    private lateinit var widgetHostContext: Context
    private lateinit var appWidgetHost: OlauncherAppWidgetHost

    private var _binding: FragmentHomeBinding? = null
    private val binding get() = _binding!!
    private lateinit var hotCornerDetector: HotCornerDetector
    private var hotCornerInsets = HotCornerInsets()
    private val mainLayoutLocation = IntArray(2)
    private var widgetPickerDialog: OlDialog? = null
    private var widgetAppearanceDialog: OlDialog? = null

    private var cachedApps: List<AppModel> = emptyList()
    private var cachedPrivateSpaceAvailable: Boolean = false
    private var cachedPrivateSpaceLocked: Boolean = true
    private var cachedPrivateSpaceApps: List<AppModel> = emptyList()

    private val bindWidgetLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val widgetId = viewModel.pendingAppWidgetId
        val provider = viewModel.pendingWidgetProvider
        if (result.resultCode == Activity.RESULT_OK && widgetId != AppWidgetManager.INVALID_APPWIDGET_ID && provider != null) {
            startWidgetConfigurationIfNeeded(widgetId, provider)
        } else {
            if (result.resultCode != Activity.RESULT_CANCELED) {
                requireContext().showToast(R.string.widget_bind_denied)
            }
            Log.w(TAG, "ACTION_APPWIDGET_BIND did not succeed (resultCode=${result.resultCode}, widgetId=$widgetId)")
            cleanupPendingWidget()
        }
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentHomeBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        prefs = Prefs(requireContext())
        widgetStorage = WidgetStorage(requireContext())
        viewModel = activity?.run {
            ViewModelProvider(this)[MainViewModel::class.java]
        } ?: throw Exception("Invalid Activity")

        deviceManager = context?.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
        widgetStorage = WidgetStorage(requireContext())
        appWidgetManager = AppWidgetManager.getInstance(requireContext().applicationContext)
        widgetHostContext = OlauncherAppWidgetHost.createHostContext(requireContext())
        appWidgetHost = (activity as? app.olauncher.MainActivity)?.getOrCreateWidgetHost()
            ?: OlauncherAppWidgetHost(widgetHostContext)
        val (cornerW, cornerH) = Constants.HotCornerSize.dimensionsDp(prefs.hotCornerSize)
        hotCornerDetector = HotCornerDetector(
            zoneWidthPx = cornerW.dpToPx(),
            zoneHeightPx = cornerH.dpToPx(),
            touchSlopPx = maxOf(ViewConfiguration.get(requireContext()).scaledTouchSlop * 3, 24.dpToPx()),
        )

        setupWidgetCanvas()
        applyWindowInsets()
        initObservers()
        initSwipeTouchListener()
        initClickListeners()
    }

    override fun onStart() {
        super.onStart()
        runCatching { appWidgetHost.startListening() }
    }

    override fun onResume() {
        super.onResume()
        val persisted = widgetStorage.loadOrInitializeWidgets()
        if (persisted != binding.widgetCanvas.getItems()) {
            binding.widgetCanvas.setWidgets(persisted)
        }
        binding.widgetCanvas.setGridEnabled(prefs.widgetGridEnabled)
        val (cornerW, cornerH) = Constants.HotCornerSize.dimensionsDp(prefs.hotCornerSize)
        hotCornerDetector.updateZoneDimensions(cornerW.dpToPx(), cornerH.dpToPx())
        ViewCompat.getRootWindowInsets(binding.mainLayout)?.let { updateWindowInsets(it) }
        ViewCompat.requestApplyInsets(binding.mainLayout)
        populateHomeScreen(false)
        FontManager.applyFontFromPrefs(binding.root)
        viewModel.isOlauncherDefault()
        if (prefs.showStatusBar) showStatusBar()
        else hideStatusBar()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        _binding?.mainLayout?.let { root ->
            ViewCompat.getRootWindowInsets(root)?.let { updateWindowInsets(it) }
            ViewCompat.requestApplyInsets(root)
        }
    }

    override fun onStop() {
        runCatching { appWidgetHost.stopListening() }
        super.onStop()
    }

    private fun applyWindowInsets() {
        ViewCompat.setOnApplyWindowInsetsListener(binding.mainLayout) { _, windowInsets ->
            updateWindowInsets(windowInsets)
            windowInsets
        }
        ViewCompat.requestApplyInsets(binding.mainLayout)
    }

    private fun updateWindowInsets(windowInsets: WindowInsetsCompat) {
        val root = _binding ?: return
        val bars = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars())
        val cutout = windowInsets.getInsets(WindowInsetsCompat.Type.displayCutout())
        val gestures = windowInsets.getInsets(WindowInsetsCompat.Type.systemGestures())
        val mandatory = windowInsets.getInsets(WindowInsetsCompat.Type.mandatorySystemGestures())
        val tappable = windowInsets.getInsets(WindowInsetsCompat.Type.tappableElement())

        var navLeft = maxOf(bars.left, cutout.left)
        val safeTop = maxOf(bars.top, cutout.top)
        var navRight = maxOf(bars.right, cutout.right)
        var navBottom = maxOf(bars.bottom, cutout.bottom)
        var tappableBottom = tappable.bottom
        val mandatoryBottom = mandatory.bottom

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val wm = context?.getSystemService(WindowManager::class.java)
            val metrics = wm?.currentWindowMetrics
            if (metrics != null) {
                val navIgnoring = metrics.windowInsets.getInsetsIgnoringVisibility(
                    WindowInsets.Type.navigationBars() or WindowInsets.Type.displayCutout()
                )
                val tapIgnoring = metrics.windowInsets.getInsetsIgnoringVisibility(
                    WindowInsets.Type.tappableElement()
                )
                navLeft = maxOf(navLeft, navIgnoring.left)
                navRight = maxOf(navRight, navIgnoring.right)
                navBottom = maxOf(navBottom, navIgnoring.bottom)
                tappableBottom = maxOf(tappableBottom, tapIgnoring.bottom)
            }
        }

        hotCornerInsets = HotCornerInsets(
            left = navLeft,
            top = safeTop,
            right = navRight,
            bottom = navBottom,
            gestureLeft = gestures.left,
            gestureRight = gestures.right,
            gestureBottom = gestures.bottom,
            tappableBottom = tappableBottom,
            mandatoryBottom = mandatoryBottom,
        )
        root.widgetCanvas.setPadding(
            navLeft + 8.dpToPx(),
            safeTop + 16.dpToPx(),
            navRight + 8.dpToPx(),
            maxOf(navBottom, tappableBottom) + 16.dpToPx(),
        )
        (root.editModeBar.layoutParams as? FrameLayout.LayoutParams)?.let { lp ->
            lp.topMargin = safeTop + 8.dpToPx()
            root.editModeBar.layoutParams = lp
        }
    }

    private fun setupWidgetCanvas() {
        binding.widgetCanvas.setGridEnabled(prefs.widgetGridEnabled)
        binding.widgetCanvas.setListener(object : HomeWidgetCanvas.Listener {
            override fun onEditModeChanged(isEditMode: Boolean, selectedItem: HomeWidgetItem?) {
                if (viewModel.isWidgetEditMode.value != isEditMode) {
                    viewModel.isWidgetEditMode.value = isEditMode
                }
                updateEditModeUi(isEditMode, selectedItem)
            }

            override fun onWidgetsChanged(items: List<HomeWidgetItem>) {
                widgetStorage.saveWidgets(items)
            }

            override fun onWidgetResized(item: HomeWidgetItem, widthDp: Int, heightDp: Int) {
                if (item.type == WidgetType.ANDROID_WIDGET) {
                    val hostView = binding.widgetCanvas.getWidgetView(item.id) as? AppWidgetHostView
                    if (hostView != null) {
                        WidgetProviderMetaResolver.applySizeOptions(hostView, widthDp, heightDp)
                    }
                }
            }

            override fun onCreateWidgetView(item: HomeWidgetItem): View {
                return createWidgetView(item)
            }

            override fun onUnconsumedSwipeLeft() = openSwipeLeftApp()
            override fun onUnconsumedSwipeRight() = openSwipeRightApp()
            override fun onUnconsumedSwipeUp() = showAppList(Constants.FLAG_LAUNCH_APP)
            override fun onUnconsumedSwipeDown() = expandNotificationDrawer(requireContext())
            override fun onUnconsumedDoubleTap() = performScreenLock()
            override fun onUnconsumedTap(
                downRawX: Float,
                downRawY: Float,
                upRawX: Float,
                upRawY: Float,
                multiTouch: Boolean,
            ) {
                val root = _binding?.mainLayout ?: return
                root.getLocationOnScreen(mainLayoutLocation)
                val ox = mainLayoutLocation[0].toFloat()
                val oy = mainLayoutLocation[1].toFloat()
                val corner = hotCornerDetector.resolveUnconsumedTap(
                    downX = downRawX - ox,
                    downY = downRawY - oy,
                    upX = upRawX - ox,
                    upY = upRawY - oy,
                    pointerCountExceeded = multiTouch,
                    width = root.width,
                    height = root.height,
                    insets = hotCornerInsets,
                )
                if (corner != null && isHotCornerConfiguredAndEnabled(corner)) {
                    openHotCornerApp(corner)
                }
            }
        })
        binding.widgetCanvas.setWidgets(widgetStorage.loadOrInitializeWidgets())
    }

    private fun createWidgetView(item: HomeWidgetItem): View {
        return when (item.type) {
            WidgetType.OLAUNCHER_CLOCK -> OlauncherClockWidgetView(requireContext()).apply {
                setListener(object : OlauncherClockWidgetView.Listener {
                    override fun onClockClicked() = openClockApp()
                    override fun onDateClicked() = openCalendarApp()
                    override fun onSwipeLeft() = openSwipeLeftApp()
                    override fun onSwipeRight() = openSwipeRightApp()
                    override fun onSwipeUp() = showAppList(Constants.FLAG_LAUNCH_APP)
                    override fun onSwipeDown() = expandNotificationDrawer(requireContext())
                })
                bind(prefs, binding.widgetCanvas.isWidgetEditMode())
                FontManager.applyFontFromPrefs(this)
            }

            WidgetType.OLAUNCHER_HOME_APPS -> OlauncherHomeAppsWidgetView(requireContext()).apply {
                setListener(object : OlauncherHomeAppsWidgetView.Listener {
                    override fun onHomeAppClicked(location: Int) = homeAppClicked(location)
                    override fun onHomeAppEditRequested(location: Int) {
                        val hasApp = prefs.getAppName(location).isNotEmpty()
                        showAppList(location, hasApp, true)
                    }

                    override fun onSwipeLeft() = openSwipeLeftApp()
                    override fun onSwipeRight() = openSwipeRightApp()
                    override fun onSwipeUp() = showAppList(Constants.FLAG_LAUNCH_APP)
                    override fun onSwipeDown() = expandNotificationDrawer(requireContext())
                })
                setEditMode(binding.widgetCanvas.isWidgetEditMode())
                bind(prefs, false)
                FontManager.applyFontFromPrefs(this)
            }

            WidgetType.OLAUNCHER_APP_LIST -> OlauncherAppListWidgetView(requireContext()).apply {
                setListener(
                    object : OlauncherAppListWidgetView.Listener {
                        override fun onAppLaunchRequested(appModel: AppModel) {
                            viewModel.selectedApp(appModel, Constants.FLAG_LAUNCH_APP)
                        }

                        override fun onAppInfoRequested(appModel: AppModel) {
                            openAppInfo(requireContext(), appModel.user, appModel.appPackage)
                        }

                        override fun onAppDeleteRequested(appModel: AppModel) {
                            when (appModel) {
                                is AppModel.PrivateSpaceHeader -> Unit
                                is AppModel.PinnedShortcut -> Unit
                                is AppModel.App -> {
                                    if (appModel.user != Process.myUserHandle()) {
                                        openAppInfo(requireContext(), appModel.user, appModel.appPackage)
                                    } else if (requireContext().isSystemApp(appModel.appPackage, appModel.user)) {
                                        requireContext().showToast(getString(R.string.system_app_cannot_delete))
                                        openAppInfo(requireContext(), appModel.user, appModel.appPackage)
                                    } else {
                                        requireContext().uninstall(appModel.appPackage)
                                    }
                                }
                            }
                            viewModel.getAppList()
                        }

                        override fun onAppHideRequested(appModel: AppModel) {
                            if (appModel is AppModel.PinnedShortcut) {
                                requireContext().showToast("Hiding pinned shortcuts is not supported")
                                return
                            }
                            val newSet = prefs.hiddenApps.toMutableSet()
                            newSet.add(appModel.appPackage + "|" + appModel.user.toString())
                            prefs.hiddenApps = newSet
                            viewModel.getAppList()
                            viewModel.getHiddenApps()
                        }

                        override fun onAppRenameRequested(appModel: AppModel, newName: String) {
                            val identifier = when (appModel) {
                                is AppModel.PinnedShortcut -> appModel.identity
                                is AppModel.App -> appModel.appPackage
                                else -> return
                            }
                            prefs.setAppRenameLabel(identifier, newName)
                            viewModel.getAppList()
                        }

                        override fun onPrivateSpaceToggleRequested() {
                            viewModel.togglePrivateSpaceLock()
                        }

                        override fun onPrivateSpaceSettingsRequested() {
                            viewModel.openPrivateSpaceSettings()
                        }
                    },
                    prefs,
                )
                setEditMode(binding.widgetCanvas.isWidgetEditMode())
                updateApps(
                    prefs = prefs,
                    apps = cachedApps,
                    privateSpaceAvailable = cachedPrivateSpaceAvailable,
                    privateSpaceLocked = cachedPrivateSpaceLocked,
                    privateSpaceApps = cachedPrivateSpaceApps,
                )
                FontManager.applyFontFromPrefs(this)
            }

            WidgetType.ANDROID_WIDGET -> createAndroidWidgetView(item)
        }
    }

    private fun createAndroidWidgetView(item: HomeWidgetItem): View {
        val info = if (item.appWidgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
            runCatching { appWidgetManager.getAppWidgetInfo(item.appWidgetId) }.getOrNull()
        } else {
            null
        }
        if (info == null) {
            val labelText = item.label.ifBlank { getString(R.string.widget_type_android) }
            val message = if (item.providerPackage.isNotBlank()) {
                getString(R.string.widget_unavailable_detail, "$labelText (${item.providerPackage})")
            } else {
                getString(R.string.widget_unavailable)
            }
            Log.w(TAG, "Provider info null for widgetId=${item.appWidgetId}, pkg=${item.providerPackage}")
            return TextView(requireContext()).apply {
                text = message
                gravity = Gravity.CENTER
                textSize = 12f
                setTextColor(requireContext().getColorFromAttr(R.attr.primaryColorTrans80))
                setBackgroundResource(R.drawable.rounded_rect_shade_color)
                setPadding(12.dpToPx())
            }
        }
        return try {
            appWidgetHost.createView(widgetHostContext, item.appWidgetId, info).apply {
                post {
                    val density = resources.displayMetrics.density
                    val wDp = (width / density).roundToInt()
                    val hDp = (height / density).roundToInt()
                    if (wDp > 0 && hDp > 0) {
                        WidgetProviderMetaResolver.applySizeOptions(this, wDp, hDp)
                    }
                }
            }
        } catch (t: Throwable) {
            Log.e(TAG, "Error creating AppWidgetHostView for ${info.provider}", t)
            TextView(requireContext()).apply {
                text = getString(R.string.widget_load_error_detail, item.label.ifBlank { info.provider.shortClassName }, info.provider.packageName)
                gravity = Gravity.CENTER
                textSize = 12f
                setTextColor(requireContext().getColorFromAttr(R.attr.primaryColorTrans80))
                setBackgroundResource(R.drawable.rounded_rect_shade_color)
                setPadding(12.dpToPx())
            }
        }
    }

    private fun updateEditModeUi(isEditMode: Boolean, selectedItem: HomeWidgetItem?) {
        binding.editModeBar.isVisible = isEditMode
        binding.btnToggleGrid.text = getString(
            if (prefs.widgetGridEnabled) R.string.widget_grid_on else R.string.widget_grid_off
        )
        binding.btnRemoveWidget.isVisible = isEditMode && selectedItem != null
        val canConfigureAndroid = selectedItem?.type == WidgetType.ANDROID_WIDGET &&
            selectedItem.appWidgetId != AppWidgetManager.INVALID_APPWIDGET_ID &&
            appWidgetManager.getAppWidgetInfo(selectedItem.appWidgetId)?.configure != null
        binding.btnWidgetAction.text = getString(
            if (canConfigureAndroid) R.string.widget_reconfigure else R.string.widget_configure
        )
        binding.btnWidgetAction.isVisible = isEditMode && (
            selectedItem?.type == WidgetType.OLAUNCHER_CLOCK ||
                selectedItem?.type == WidgetType.OLAUNCHER_HOME_APPS ||
                canConfigureAndroid
            )
        binding.btnWidgetStyle.isVisible = isEditMode && selectedItem != null
        binding.widgetCanvas.findViewsByType(WidgetType.OLAUNCHER_CLOCK).forEach { view ->
            (view as? OlauncherClockWidgetView)?.bind(prefs, isEditMode)
        }
        binding.widgetCanvas.findViewsByType(WidgetType.OLAUNCHER_HOME_APPS).forEach { view ->
            (view as? OlauncherHomeAppsWidgetView)?.setEditMode(isEditMode)
        }
        binding.widgetCanvas.findViewsByType(WidgetType.OLAUNCHER_APP_LIST).forEach { view ->
            (view as? OlauncherAppListWidgetView)?.setEditMode(isEditMode)
        }
    }

    override fun onClick(view: View) {
        when (view.id) {
            R.id.lock -> {}
            R.id.setDefaultLauncher -> viewModel.resetLauncherLiveData.call()
            R.id.tvScreenTime -> openScreenTimeDigitalWellbeing()
            R.id.btnDoneEdit -> binding.widgetCanvas.exitEditMode()
            R.id.btnToggleGrid -> {
                prefs.widgetGridEnabled = !prefs.widgetGridEnabled
                binding.widgetCanvas.setGridEnabled(prefs.widgetGridEnabled)
                binding.btnToggleGrid.text = getString(
                    if (prefs.widgetGridEnabled) R.string.widget_grid_on else R.string.widget_grid_off
                )
            }
            R.id.btnRemoveWidget -> {
                val removed = binding.widgetCanvas.removeSelectedWidget()
                if (removed?.type == WidgetType.ANDROID_WIDGET && removed.appWidgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
                    WidgetProviderMetaResolver.clearSizeCache(removed.appWidgetId)
                    runCatching { appWidgetHost.deleteAppWidgetId(removed.appWidgetId) }
                }
            }
            R.id.btnAddWidget -> showAddWidgetMenu(view)
            R.id.btnWidgetAction -> showSelectedWidgetConfigMenu(view)
            R.id.btnWidgetStyle -> showSelectedWidgetAppearanceDialog()
        }
    }

    private fun showAddWidgetMenu(anchor: View) {
        anchor.showPopupMenu(
            gravity = Gravity.START,
            configure = { menu ->
                menu.add(Menu.NONE, 1, 1, R.string.widget_type_clock)
                menu.add(Menu.NONE, 2, 2, R.string.widget_type_home_apps)
                menu.add(Menu.NONE, 3, 3, R.string.widget_type_app_list)
                menu.add(Menu.NONE, 4, 4, R.string.widget_type_android)
                menu.add(Menu.NONE, 5, 5, R.string.widget_reset_layout)
            }
        ) { item ->
            when (item.itemId) {
                1 -> addOlauncherWidget(WidgetType.OLAUNCHER_CLOCK, colSpan = 4, rowSpan = 2, label = getString(R.string.widget_type_clock))
                2 -> addOlauncherWidget(WidgetType.OLAUNCHER_HOME_APPS, colSpan = 4, rowSpan = 4, label = getString(R.string.widget_type_home_apps))
                3 -> addOlauncherWidget(WidgetType.OLAUNCHER_APP_LIST, colSpan = 4, rowSpan = 5, label = getString(R.string.widget_type_app_list))
                4 -> openAndroidWidgetPicker()
                5 -> {
                    binding.widgetCanvas.getItems().forEach { existing ->
                        if (existing.type == WidgetType.ANDROID_WIDGET && existing.appWidgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
                            WidgetProviderMetaResolver.clearSizeCache(existing.appWidgetId)
                            runCatching { appWidgetHost.deleteAppWidgetId(existing.appWidgetId) }
                        }
                    }
                    val defaults = widgetStorage.resetToDefault()
                    binding.widgetCanvas.setWidgets(defaults)
                    binding.widgetCanvas.enterEditMode(defaults.firstOrNull()?.id)
                }
            }
        }
    }

    private fun showSelectedWidgetAppearanceDialog() {
        val original = binding.widgetCanvas.getSelectedItem() ?: return
        widgetAppearanceDialog?.dismiss()
        widgetAppearanceDialog = WidgetAppearanceDialog.show(
            context = requireContext(),
            layoutInflater = layoutInflater,
            item = original,
            onPreview = { draft ->
                binding.widgetCanvas.updateWidgetAppearance(
                    widgetId = original.id,
                    cornerRadiusDp = draft.cornerRadiusDp,
                    borderEnabled = draft.borderEnabled,
                    borderColor = draft.borderColor,
                    borderThicknessDp = draft.borderThicknessDp,
                    persist = false,
                )
            },
            onApply = { draft ->
                binding.widgetCanvas.updateWidgetAppearance(
                    widgetId = original.id,
                    cornerRadiusDp = draft.cornerRadiusDp,
                    borderEnabled = draft.borderEnabled,
                    borderColor = draft.borderColor,
                    borderThicknessDp = draft.borderThicknessDp,
                    persist = true,
                )
            },
            onReset = {
                val defaults = original.withDefaultAppearance()
                binding.widgetCanvas.updateWidgetAppearance(
                    widgetId = original.id,
                    cornerRadiusDp = defaults.cornerRadiusDp,
                    borderEnabled = defaults.borderEnabled,
                    borderColor = defaults.borderColor,
                    borderThicknessDp = defaults.borderThicknessDp,
                    persist = true,
                )
            },
            onCancel = {
                binding.widgetCanvas.updateWidgetAppearance(
                    widgetId = original.id,
                    cornerRadiusDp = original.cornerRadiusDp,
                    borderEnabled = original.borderEnabled,
                    borderColor = original.borderColor,
                    borderThicknessDp = original.borderThicknessDp,
                    persist = false,
                )
            },
        )
    }

    private fun openAndroidWidgetPicker() {
        val w = binding.widgetCanvas.width.coerceAtLeast(1080)
        val h = binding.widgetCanvas.height.coerceAtLeast(1920)
        val gridSpec = WidgetLayoutCalculator.computeGridSpec(w, h, resources.displayMetrics.density)
        widgetPickerDialog?.dismiss()
        widgetPickerDialog = WidgetPickerDialog.show(
            context = requireContext(),
            layoutInflater = layoutInflater,
            scope = viewLifecycleOwner.lifecycleScope,
            gridSpec = gridSpec,
        ) { providerInfo ->
            beginBindAndroidWidget(providerInfo)
        }
    }

    private fun beginBindAndroidWidget(providerInfo: AppWidgetProviderInfo) {
        val appWidgetId = appWidgetHost.allocateAppWidgetId()
        viewModel.pendingAppWidgetId = appWidgetId
        viewModel.pendingWidgetProvider = providerInfo
        viewModel.pendingWidgetReconfigureOnly = false

        val bound = try {
            appWidgetManager.bindAppWidgetIdIfAllowed(
                appWidgetId,
                providerInfo.profile,
                providerInfo.provider,
                null,
            )
        } catch (t: Throwable) {
            Log.e(TAG, "bindAppWidgetIdIfAllowed threw for ${providerInfo.provider}", t)
            false
        }

        if (bound) {
            startWidgetConfigurationIfNeeded(appWidgetId, providerInfo)
        } else {
            val intent = Intent(AppWidgetManager.ACTION_APPWIDGET_BIND).apply {
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, providerInfo.provider)
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER_PROFILE, providerInfo.profile)
            }
            try {
                bindWidgetLauncher.launch(intent)
            } catch (e: Exception) {
                Log.e(TAG, "Failed to launch ACTION_APPWIDGET_BIND for ${providerInfo.provider}", e)
                cleanupPendingWidget()
                requireContext().showToast(R.string.widget_add_failed)
            }
        }
    }

    private fun startWidgetConfigurationIfNeeded(appWidgetId: Int, providerInfo: AppWidgetProviderInfo) {
        val hasConfig = providerInfo.configure != null
        val isOptional = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            (providerInfo.widgetFeatures and AppWidgetProviderInfo.WIDGET_FEATURE_CONFIGURATION_OPTIONAL) != 0
        if (!hasConfig || isOptional) {
            finalizeAndroidWidget(appWidgetId, providerInfo)
            return
        }
        launchWidgetConfigureActivity(appWidgetId, reconfigureOnly = false)
    }

    private fun launchWidgetConfigureActivity(appWidgetId: Int, reconfigureOnly: Boolean) {
        viewModel.pendingAppWidgetId = appWidgetId
        viewModel.pendingWidgetReconfigureOnly = reconfigureOnly
        try {
            appWidgetHost.startAppWidgetConfigureActivityForResult(
                requireActivity(),
                appWidgetId,
                0,
                Constants.REQUEST_CODE_CONFIGURE_WIDGET,
                null,
            )
        } catch (e: Exception) {
            Log.e(TAG, "Failed to launch widget config activity for widgetId=$appWidgetId", e)
            if (!reconfigureOnly) cleanupPendingWidget()
            requireContext().showToast(R.string.widget_configure_failed)
        }
    }

    private fun finalizeAndroidWidget(appWidgetId: Int, providerInfo: AppWidgetProviderInfo) {
        val density = resources.displayMetrics.density
        val w = binding.widgetCanvas.width.coerceAtLeast(1080)
        val h = binding.widgetCanvas.height.coerceAtLeast(1920)
        val gridSpec = WidgetLayoutCalculator.computeGridSpec(w, h, density)
        val meta = WidgetProviderMetaResolver.resolve(providerInfo, density, gridSpec)
        val label = runCatching { providerInfo.loadLabel(requireContext().packageManager) }.getOrDefault("")
        val item = HomeWidgetItem(
            id = UUID.randomUUID().toString(),
            type = WidgetType.ANDROID_WIDGET,
            xFraction = 0.04f,
            yFraction = 0.08f,
            widthFraction = 0.92f,
            heightFraction = 0.30f,
            colSpan = meta.defaultColSpan,
            rowSpan = meta.defaultRowSpan,
            appWidgetId = appWidgetId,
            providerPackage = providerInfo.provider?.packageName.orEmpty(),
            providerClass = providerInfo.provider?.className.orEmpty(),
            label = label,
            minResizeWidthDp = meta.minResizeWidthDp,
            minResizeHeightDp = meta.minResizeHeightDp,
            maxResizeWidthDp = meta.maxResizeWidthDp,
            maxResizeHeightDp = meta.maxResizeHeightDp,
            resizeMode = meta.resizeMode,
        )
        clearPendingWidgetRefs()
        binding.widgetCanvas.addWidget(item)
    }

    private fun cleanupPendingWidget() {
        val widgetId = viewModel.pendingAppWidgetId
        if (widgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
            runCatching { appWidgetHost.deleteAppWidgetId(widgetId) }
        }
        clearPendingWidgetRefs()
    }

    private fun clearPendingWidgetRefs() {
        viewModel.pendingAppWidgetId = AppWidgetManager.INVALID_APPWIDGET_ID
        viewModel.pendingWidgetProvider = null
        viewModel.pendingWidgetReconfigureOnly = false
    }

    private fun addOlauncherWidget(type: WidgetType, colSpan: Int, rowSpan: Int, label: String) {
        val item = HomeWidgetItem(
            id = UUID.randomUUID().toString(),
            type = type,
            xFraction = 0.04f,
            yFraction = 0.08f,
            widthFraction = 0.92f,
            heightFraction = 0.35f,
            colSpan = colSpan,
            rowSpan = rowSpan,
            label = label,
        )
        binding.widgetCanvas.addWidget(item)
    }

    private fun showSelectedWidgetConfigMenu(anchor: View) {
        val selected = binding.widgetCanvas.getSelectedItem() ?: return
        when (selected.type) {
            WidgetType.OLAUNCHER_CLOCK -> {
                anchor.showPopupMenu(
                    gravity = Gravity.START,
                    configure = { menu ->
                        menu.add(Menu.NONE, 1, 1, R.string.widget_clock_app)
                        menu.add(Menu.NONE, 2, 2, R.string.widget_calendar_app)
                    }
                ) { menuItem ->
                    when (menuItem.itemId) {
                        1 -> {
                            prefs.clockAppPackage = ""
                            prefs.clockAppClassName = ""
                            prefs.clockAppUser = ""
                            showAppList(Constants.FLAG_SET_CLOCK_APP)
                        }

                        2 -> {
                            prefs.calendarAppPackage = ""
                            prefs.calendarAppClassName = ""
                            prefs.calendarAppUser = ""
                            showAppList(Constants.FLAG_SET_CALENDAR_APP)
                        }
                    }
                }
            }

            WidgetType.OLAUNCHER_HOME_APPS -> {
                val count = prefs.homeAppsNum.coerceIn(1, 8)
                anchor.showPopupMenu(
                    gravity = Gravity.START,
                    configure = { menu ->
                        for (i in 1..count) {
                            val current = prefs.getAppName(i).ifBlank { getString(R.string.widget_home_app_slot, i) }
                            menu.add(Menu.NONE, i, i, current)
                        }
                    }
                ) { menuItem ->
                    val slot = menuItem.itemId
                    val hasName = prefs.getAppName(slot).isNotEmpty()
                    showAppList(slot, hasName, true)
                }
            }

            WidgetType.ANDROID_WIDGET -> {
                if (selected.appWidgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
                    launchWidgetConfigureActivity(selected.appWidgetId, reconfigureOnly = true)
                }
            }

            else -> Unit
        }
    }

    private fun openClockApp() {
        if (prefs.clockAppPackage.isBlank())
            openAlarmApp(requireContext())
        else
            launchApp(
                "Clock",
                prefs.clockAppPackage,
                prefs.clockAppClassName,
                prefs.clockAppUser
            )
    }

    private fun openCalendarApp() {
        if (prefs.calendarAppPackage.isBlank())
            openCalendar(requireContext())
        else
            launchApp(
                "Calendar",
                prefs.calendarAppPackage,
                prefs.calendarAppClassName,
                prefs.calendarAppUser
            )
    }

    override fun onLongClick(view: View): Boolean {
        when (view.id) {
            R.id.tvScreenTime -> {
                showAppList(Constants.FLAG_SET_SCREEN_TIME_APP)
                prefs.screenTimeAppPackage = ""
                prefs.screenTimeAppClassName = ""
                prefs.screenTimeAppUser = ""
            }

            R.id.setDefaultLauncher -> {
                prefs.hideSetDefaultLauncher = true
                binding.setDefaultLauncher.visibility = View.GONE
                if (viewModel.isOlauncherDefault.value != true) {
                    requireContext().showToast(R.string.set_as_default_launcher)
                    findNavController().navigate(R.id.action_mainFragment_to_settingsFragment)
                }
            }
        }
        return true
    }

    private fun initObservers() {
        if (prefs.firstSettingsOpen) {
            binding.firstRunTips.visibility = View.VISIBLE
            binding.setDefaultLauncher.visibility = View.GONE
        } else binding.firstRunTips.visibility = View.GONE

        viewModel.refreshHome.observe(viewLifecycleOwner) {
            populateHomeScreen(it)
        }
        viewModel.isOlauncherDefault.observe(viewLifecycleOwner, Observer {
            if (it != true) {
                if (prefs.dailyWallpaper && prefs.appTheme == AppCompatDelegate.MODE_NIGHT_YES) {
                    prefs.dailyWallpaper = false
                    viewModel.cancelWallpaperWorker()
                }
                prefs.homeBottomAlignment = false
                setHomeAlignment()
            }
            if (binding.firstRunTips.isVisible) return@Observer
            binding.setDefaultLauncher.isVisible = it.not() && prefs.hideSetDefaultLauncher.not()
        })
        viewModel.homeAppAlignment.observe(viewLifecycleOwner) {
            setHomeAlignment(it)
        }
        viewModel.toggleDateTime.observe(viewLifecycleOwner) {
            populateDateTime()
        }
        viewModel.screenTimeValue.observe(viewLifecycleOwner) {
            it?.let { binding.tvScreenTime.text = it }
        }
        viewModel.isWidgetEditMode.observe(viewLifecycleOwner) { editMode ->
            if (!editMode && binding.widgetCanvas.isWidgetEditMode()) {
                binding.widgetCanvas.exitEditMode()
            }
        }
        viewModel.openWidgetEditMode.observe(viewLifecycleOwner) {
            binding.widgetCanvas.enterEditMode()
        }
        viewModel.widgetConfigureResult.observe(viewLifecycleOwner) { resultCode ->
            val widgetId = viewModel.pendingAppWidgetId
            val provider = viewModel.pendingWidgetProvider
            val reconfigureOnly = viewModel.pendingWidgetReconfigureOnly
            if (reconfigureOnly) {
                clearPendingWidgetRefs()
            } else if (resultCode == Activity.RESULT_OK && widgetId != AppWidgetManager.INVALID_APPWIDGET_ID && provider != null) {
                finalizeAndroidWidget(widgetId, provider)
            } else {
                cleanupPendingWidget()
            }
        }
        viewModel.appList.observe(viewLifecycleOwner) { apps ->
            cachedApps = apps ?: emptyList()
            refreshAppListWidgets()
        }
        viewModel.privateSpaceAvailable.observe(viewLifecycleOwner) { available ->
            cachedPrivateSpaceAvailable = available
            refreshAppListWidgets()
        }
        viewModel.privateSpaceLocked.observe(viewLifecycleOwner) { locked ->
            cachedPrivateSpaceLocked = locked
            refreshAppListWidgets()
        }
        viewModel.privateSpaceApps.observe(viewLifecycleOwner) { apps ->
            cachedPrivateSpaceApps = apps ?: emptyList()
            refreshAppListWidgets()
        }
    }

    private fun refreshAppListWidgets() {
        binding.widgetCanvas.findViewsByType(WidgetType.OLAUNCHER_APP_LIST).forEach { view ->
            (view as? OlauncherAppListWidgetView)?.updateApps(
                prefs = prefs,
                apps = cachedApps,
                privateSpaceAvailable = cachedPrivateSpaceAvailable,
                privateSpaceLocked = cachedPrivateSpaceLocked,
                privateSpaceApps = cachedPrivateSpaceApps,
            )
        }
    }

    private fun initSwipeTouchListener() {
        binding.mainLayout.setOnTouchListener(getSwipeGestureListener(requireContext()))
    }

    private fun initClickListeners() {
        binding.lock.setOnClickListener(this)
        binding.setDefaultLauncher.setOnClickListener(this)
        binding.setDefaultLauncher.setOnLongClickListener(this)
        binding.tvScreenTime.setOnClickListener(this)
        binding.tvScreenTime.setOnLongClickListener(this)
        binding.btnAddWidget.setOnClickListener(this)
        binding.btnToggleGrid.setOnClickListener(this)
        binding.btnWidgetAction.setOnClickListener(this)
        binding.btnWidgetStyle.setOnClickListener(this)
        binding.btnRemoveWidget.setOnClickListener(this)
        binding.btnDoneEdit.setOnClickListener(this)
    }

    private fun setHomeAlignment(horizontalGravity: Int = prefs.homeAlignment) {
        prefs.homeAlignment = horizontalGravity
        binding.widgetCanvas.findViewsByType(WidgetType.OLAUNCHER_CLOCK).forEach { view ->
            (view as? OlauncherClockWidgetView)?.bind(prefs, binding.widgetCanvas.isWidgetEditMode())
        }
        binding.widgetCanvas.findViewsByType(WidgetType.OLAUNCHER_HOME_APPS).forEach { view ->
            (view as? OlauncherHomeAppsWidgetView)?.updateAlignment(prefs)
        }
    }

    private fun populateDateTime() {
        binding.widgetCanvas.findViewsByType(WidgetType.OLAUNCHER_CLOCK).forEach { view ->
            (view as? OlauncherClockWidgetView)?.bind(prefs, binding.widgetCanvas.isWidgetEditMode())
        }
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun populateScreenTime() {
        if (requireContext().appUsagePermissionGranted().not()) return

        viewModel.getTodaysScreenTime()
        binding.tvScreenTime.visibility = View.VISIBLE

        val isLandscape = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        val horizontalMargin = if (isLandscape) 64.dpToPx() else 10.dpToPx()
        val marginTop = if (isLandscape) {
            if (prefs.dateTimeVisibility == Constants.DateTime.DATE_ONLY) 36.dpToPx() else 56.dpToPx()
        } else {
            if (prefs.dateTimeVisibility == Constants.DateTime.DATE_ONLY) 45.dpToPx() else 72.dpToPx()
        }
        val params = FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.WRAP_CONTENT,
            FrameLayout.LayoutParams.WRAP_CONTENT
        ).apply {
            topMargin = marginTop
            marginStart = horizontalMargin
            marginEnd = horizontalMargin
            gravity = if (prefs.homeAlignment == Gravity.END) Gravity.START else Gravity.END
        }
        binding.tvScreenTime.layoutParams = params
        binding.tvScreenTime.setPadding(10.dpToPx())
    }

    private fun populateHomeScreen(appCountUpdated: Boolean) {
        populateDateTime()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
            populateScreenTime()
        binding.widgetCanvas.findViewsByType(WidgetType.OLAUNCHER_HOME_APPS).forEach { view ->
            (view as? OlauncherHomeAppsWidgetView)?.bind(prefs, appCountUpdated)
        }
    }

    private fun launchAppOrShortcut(
        appName: String,
        packageName: String,
        activityClassName: String?,
        shortcutId: String?,
        isShortcut: Boolean,
        userString: String,
        fallback: (() -> Unit)? = null,
    ) {
        if (appName.isEmpty()) {
            showLongPressToast()
            return
        }
        if (isShortcut && !shortcutId.isNullOrEmpty()) {
            launchShortcut(
                packageName = packageName,
                shortcutId = shortcutId,
                shortcutLabel = appName,
                userString = userString
            )
        } else if (packageName.isNotEmpty()) {
            launchApp(
                appName = appName,
                packageName = packageName,
                activityClassName = activityClassName,
                userString = userString
            )
        } else {
            fallback?.invoke()
        }
    }

    private fun launchShortcut(shortcutId: String, packageName: String, shortcutLabel: String, userString: String) {
        viewModel.selectedApp(
            AppModel.PinnedShortcut(
                shortcutId = shortcutId,
                appLabel = shortcutLabel,
                user = getUserHandleFromString(requireContext(), userString),
                key = null,
                appPackage = packageName,
                isNew = false,
            ),
            Constants.FLAG_LAUNCH_APP
        )
    }

    private fun launchApp(appName: String, packageName: String, activityClassName: String?, userString: String) {
        viewModel.selectedApp(
            AppModel.App(
                appLabel = appName,
                key = null,
                appPackage = packageName,
                activityClassName = activityClassName,
                isNew = false,
                user = getUserHandleFromString(requireContext(), userString)
            ),
            Constants.FLAG_LAUNCH_APP
        )
    }

    private fun homeAppClicked(location: Int) {
        launchAppOrShortcut(
            appName = prefs.getAppName(location),
            packageName = prefs.getAppPackage(location),
            activityClassName = prefs.getAppActivityClassName(location),
            shortcutId = prefs.getShortcutId(location),
            isShortcut = prefs.getIsShortcut(location),
            userString = prefs.getAppUser(location)
        )
    }

    private fun openSwipeRightApp() {
        if (!prefs.swipeRightEnabled) return
        launchAppOrShortcut(
            appName = prefs.appNameSwipeRight,
            packageName = prefs.appPackageSwipeRight,
            activityClassName = prefs.appActivityClassNameRight,
            shortcutId = prefs.shortcutIdSwipeRight,
            isShortcut = prefs.isShortcutSwipeRight,
            userString = prefs.appUserSwipeRight,
            fallback = { openDialerApp(requireContext()) }
        )
    }

    private fun openSwipeLeftApp() {
        if (!prefs.swipeLeftEnabled) return
        launchAppOrShortcut(
            appName = prefs.appNameSwipeLeft,
            packageName = prefs.appPackageSwipeLeft,
            activityClassName = prefs.appActivityClassNameSwipeLeft,
            shortcutId = prefs.shortcutIdSwipeLeft,
            isShortcut = prefs.isShortcutSwipeLeft,
            userString = prefs.appUserSwipeLeft,
            fallback = { openCameraApp(requireContext()) }
        )
    }

    private fun showAppList(flag: Int, rename: Boolean = false, includeHiddenApps: Boolean = false) {
        viewModel.getAppList(includeHiddenApps)
        if (flag == Constants.FLAG_LAUNCH_APP && !rename && !includeHiddenApps) {
            viewModel.openAppDrawer.call()
            return
        }
        try {
            findNavController().navigate(
                R.id.action_mainFragment_to_appListFragment,
                bundleOf(
                    Constants.Key.FLAG to flag,
                    Constants.Key.RENAME to rename
                )
            )
        } catch (e: Exception) {
            findNavController().navigate(
                R.id.appListFragment,
                bundleOf(
                    Constants.Key.FLAG to flag,
                    Constants.Key.RENAME to rename
                )
            )
            e.printStackTrace()
        }
    }

    private fun performScreenLock() {
        if (!prefs.lockModeOn) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P)
            binding.lock.performClick()
        else
            lockPhone()
    }

    private fun lockPhone() {
        requireActivity().runOnUiThread {
            try {
                deviceManager.lockNow()
            } catch (e: SecurityException) {
                requireContext().showToast(getString(R.string.please_turn_on_double_tap_to_unlock), Toast.LENGTH_LONG)
                findNavController().navigate(R.id.action_mainFragment_to_settingsFragment)
            } catch (e: Exception) {
                requireContext().showToast(getString(R.string.launcher_failed_to_lock_device), Toast.LENGTH_LONG)
                prefs.lockModeOn = false
            }
        }
    }

    private fun showStatusBar() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R)
            requireActivity().window.insetsController?.show(WindowInsets.Type.statusBars())
        else
            @Suppress("DEPRECATION", "InlinedApi")
            requireActivity().window.decorView.apply {
                systemUiVisibility = View.SYSTEM_UI_FLAG_LAYOUT_STABLE or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
            }
    }

    private fun hideStatusBar() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R)
            requireActivity().window.insetsController?.hide(WindowInsets.Type.statusBars())
        else {
            @Suppress("DEPRECATION")
            requireActivity().window.decorView.apply {
                systemUiVisibility = View.SYSTEM_UI_FLAG_IMMERSIVE or View.SYSTEM_UI_FLAG_FULLSCREEN
            }
        }
    }

    private fun changeAppTheme() {
        if (prefs.dailyWallpaper.not()) return
        val changedAppTheme = getChangedAppTheme(requireContext(), prefs.appTheme)
        prefs.appTheme = changedAppTheme
        if (prefs.dailyWallpaper) {
            setPlainWallpaperByTheme(requireContext(), changedAppTheme)
            viewModel.setWallpaperWorker()
        }
        requireActivity().recreate()
    }

    private fun openScreenTimeDigitalWellbeing() {
        if (prefs.screenTimeAppPackage.isNotBlank()) {
            launchApp(
                "Screen Time",
                prefs.screenTimeAppPackage,
                prefs.screenTimeAppClassName,
                prefs.screenTimeAppUser
            )
            return
        }
        val intent = Intent()
        try {
            intent.setClassName(
                Constants.DIGITAL_WELLBEING_PACKAGE_NAME,
                Constants.DIGITAL_WELLBEING_ACTIVITY
            )
            startActivity(intent)
        } catch (e: Exception) {
            e.printStackTrace()
            try {
                intent.setClassName(
                    Constants.DIGITAL_WELLBEING_SAMSUNG_PACKAGE_NAME,
                    Constants.DIGITAL_WELLBEING_SAMSUNG_ACTIVITY
                )
                startActivity(intent)
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    private fun showLongPressToast() = requireContext().showToast(getString(R.string.long_press_to_select_app))

    private fun isHotCornerConfiguredAndEnabled(corner: HotCorner): Boolean {
        return when (corner) {
            HotCorner.BOTTOM_LEFT -> prefs.hotCornerLeftEnabled && prefs.hotCornerLeftPackage.isNotBlank()
            HotCorner.BOTTOM_RIGHT -> prefs.hotCornerRightEnabled && prefs.hotCornerRightPackage.isNotBlank()
        }
    }

    private fun openHotCornerApp(corner: HotCorner) {
        when (corner) {
            HotCorner.BOTTOM_LEFT -> {
                if (!prefs.hotCornerLeftEnabled || prefs.hotCornerLeftPackage.isBlank()) return
                launchAppOrShortcut(
                    appName = prefs.hotCornerLeftName.ifBlank { prefs.hotCornerLeftPackage },
                    packageName = prefs.hotCornerLeftPackage,
                    activityClassName = prefs.hotCornerLeftClassName,
                    shortcutId = prefs.hotCornerLeftShortcutId,
                    isShortcut = prefs.hotCornerLeftIsShortcut,
                    userString = prefs.hotCornerLeftUser,
                )
            }

            HotCorner.BOTTOM_RIGHT -> {
                if (!prefs.hotCornerRightEnabled || prefs.hotCornerRightPackage.isBlank()) return
                launchAppOrShortcut(
                    appName = prefs.hotCornerRightName.ifBlank { prefs.hotCornerRightPackage },
                    packageName = prefs.hotCornerRightPackage,
                    activityClassName = prefs.hotCornerRightClassName,
                    shortcutId = prefs.hotCornerRightShortcutId,
                    isShortcut = prefs.hotCornerRightIsShortcut,
                    userString = prefs.hotCornerRightUser,
                )
            }
        }
    }

    private fun getSwipeGestureListener(context: Context): View.OnTouchListener {
        return object : OnSwipeTouchListener(context) {
            private var pendingHotCornerForConfirmedTap: HotCorner? = null

            override fun onTouchEvent(view: View, motionEvent: MotionEvent) {
                if (binding.widgetCanvas.isWidgetEditMode()) {
                    pendingHotCornerForConfirmedTap = null
                    hotCornerDetector.onTouchCancel()
                    return
                }
                when (motionEvent.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        pendingHotCornerForConfirmedTap = null
                        hotCornerDetector.onTouchDown(
                            motionEvent.x,
                            motionEvent.y,
                            view.width,
                            view.height,
                            hotCornerInsets,
                        )
                    }

                    MotionEvent.ACTION_MOVE -> {
                        hotCornerDetector.onTouchMove(
                            motionEvent.x,
                            motionEvent.y,
                            motionEvent.pointerCount,
                        )
                    }

                    MotionEvent.ACTION_CANCEL -> {
                        pendingHotCornerForConfirmedTap = null
                        hotCornerDetector.onTouchCancel()
                    }
                }
            }

            override fun onSwipeLeft() {
                pendingHotCornerForConfirmedTap = null
                hotCornerDetector.onTouchCancel()
                super.onSwipeLeft()
                if (!binding.widgetCanvas.isWidgetEditMode()) openSwipeLeftApp()
            }

            override fun onSwipeRight() {
                pendingHotCornerForConfirmedTap = null
                hotCornerDetector.onTouchCancel()
                super.onSwipeRight()
                if (!binding.widgetCanvas.isWidgetEditMode()) openSwipeRightApp()
            }

            override fun onSwipeUp() {
                pendingHotCornerForConfirmedTap = null
                hotCornerDetector.onTouchCancel()
                super.onSwipeUp()
                if (!binding.widgetCanvas.isWidgetEditMode()) showAppList(Constants.FLAG_LAUNCH_APP)
            }

            override fun onSwipeDown() {
                pendingHotCornerForConfirmedTap = null
                hotCornerDetector.onTouchCancel()
                super.onSwipeDown()
                if (!binding.widgetCanvas.isWidgetEditMode()) expandNotificationDrawer(requireContext())
            }

            override fun onLongClick() {
                pendingHotCornerForConfirmedTap = null
                hotCornerDetector.onTouchCancel()
                super.onLongClick()
                if (binding.widgetCanvas.isWidgetEditMode()) return
                try {
                    findNavController().navigate(R.id.action_mainFragment_to_settingsFragment)
                    viewModel.firstOpen(false)
                } catch (e: Exception) {
                    e.printStackTrace()
                }
            }

            override fun onDoubleClick() {
                pendingHotCornerForConfirmedTap = null
                hotCornerDetector.onTouchCancel()
                super.onDoubleClick()
                if (!binding.widgetCanvas.isWidgetEditMode()) performScreenLock()
            }

            override fun onSingleTapUpEvent(e: MotionEvent) {
                if (binding.widgetCanvas.isWidgetEditMode()) {
                    pendingHotCornerForConfirmedTap = null
                    binding.widgetCanvas.exitEditMode()
                    return
                }
                val root = _binding?.mainLayout ?: return
                val corner = hotCornerDetector.resolveTap(
                    e.x,
                    e.y,
                    root.width,
                    root.height,
                    hotCornerInsets,
                )
                if (corner != null && isHotCornerConfiguredAndEnabled(corner)) {
                    pendingHotCornerForConfirmedTap = null
                    openHotCornerApp(corner)
                    return
                }
                pendingHotCornerForConfirmedTap = null
                onClick()
            }

            override fun onTouchUpUnconsumed(motionEvent: MotionEvent) {
                if (binding.widgetCanvas.isWidgetEditMode()) {
                    hotCornerDetector.onTouchCancel()
                    return
                }
                val root = _binding?.mainLayout ?: return
                val corner = hotCornerDetector.resolveTap(
                    motionEvent.x,
                    motionEvent.y,
                    root.width,
                    root.height,
                    hotCornerInsets,
                )
                if (corner != null && isHotCornerConfiguredAndEnabled(corner)) {
                    openHotCornerApp(corner)
                }
            }

            override fun onSingleTapConfirmedEvent(e: MotionEvent) {
                val corner = pendingHotCornerForConfirmedTap ?: return
                pendingHotCornerForConfirmedTap = null
                openHotCornerApp(corner)
            }

            override fun onClick() {
                super.onClick()
                viewModel.checkForMessages.call()
            }
        }
    }

    override fun onDestroyView() {
        widgetPickerDialog?.dismiss()
        widgetPickerDialog = null
        widgetAppearanceDialog?.dismiss()
        widgetAppearanceDialog = null
        super.onDestroyView()
        _binding = null
    }

    companion object {
        private const val TAG = "BOlauncherWidget"
    }
}
