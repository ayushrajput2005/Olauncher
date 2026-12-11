package app.olauncher.ui

import android.app.admin.DevicePolicyManager
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.os.Process
import android.view.Gravity
import android.view.LayoutInflater
import android.view.Menu
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.WindowInsets
import android.widget.FrameLayout
import android.widget.Toast
import androidx.annotation.RequiresApi
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.bundleOf
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.view.setPadding
import androidx.lifecycle.Observer
import androidx.lifecycle.ViewModelProvider
import androidx.navigation.fragment.findNavController
import app.olauncher.MainViewModel
import app.olauncher.R
import app.olauncher.data.AppModel
import app.olauncher.data.Constants
import app.olauncher.data.Prefs
import app.olauncher.databinding.FragmentHomeBinding
import app.olauncher.helper.HotCorner
import app.olauncher.helper.HotCornerDetector
import app.olauncher.helper.HotCornerInsets
import app.olauncher.helper.appUsagePermissionGranted
import app.olauncher.helper.dpToPx
import app.olauncher.helper.expandNotificationDrawer
import app.olauncher.helper.getChangedAppTheme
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
import app.olauncher.widget.OlauncherClockWidgetView
import app.olauncher.widget.OlauncherHomeAppsWidgetView
import app.olauncher.widget.WidgetStorage
import app.olauncher.widget.WidgetType
import java.util.UUID

class HomeFragment : BaseFragment(), View.OnClickListener, View.OnLongClickListener {

    private lateinit var prefs: Prefs
    private lateinit var viewModel: MainViewModel
    private lateinit var deviceManager: DevicePolicyManager
    private lateinit var widgetStorage: WidgetStorage

    private var _binding: FragmentHomeBinding? = null
    private val binding get() = _binding!!
    private lateinit var hotCornerDetector: HotCornerDetector
    private var hotCornerInsets = HotCornerInsets()

    private var cachedApps: List<AppModel> = emptyList()
    private var cachedPrivateSpaceAvailable: Boolean = false
    private var cachedPrivateSpaceLocked: Boolean = true
    private var cachedPrivateSpaceApps: List<AppModel> = emptyList()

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
        hotCornerDetector = HotCornerDetector(
            zoneWidthPx = 72.dpToPx(),
            zoneHeightPx = 64.dpToPx(),
            touchSlopPx = ViewConfiguration.get(requireContext()).scaledTouchSlop,
        )

        setupWidgetCanvas()
        applyWindowInsets()
        initObservers()
        initSwipeTouchListener()
        initClickListeners()
    }

    override fun onResume() {
        super.onResume()
        binding.widgetCanvas.setGridEnabled(prefs.widgetGridEnabled)
        populateHomeScreen(false)
        viewModel.isOlauncherDefault()
        if (prefs.showStatusBar) showStatusBar()
        else hideStatusBar()
    }

    private fun applyWindowInsets() {
        ViewCompat.setOnApplyWindowInsetsListener(binding.mainLayout) { _, windowInsets ->
            val bars = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars())
            hotCornerInsets = HotCornerInsets(
                left = bars.left,
                top = bars.top,
                right = bars.right,
                bottom = bars.bottom,
            )
            binding.widgetCanvas.setPadding(
                bars.left + 8.dpToPx(),
                bars.top + 16.dpToPx(),
                bars.right + 8.dpToPx(),
                bars.bottom + 16.dpToPx(),
            )
            (binding.editModeBar.layoutParams as? FrameLayout.LayoutParams)?.let { lp ->
                lp.bottomMargin = bars.bottom + 16.dpToPx()
                binding.editModeBar.layoutParams = lp
            }
            windowInsets
        }
        ViewCompat.requestApplyInsets(binding.mainLayout)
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
                // Native AppWidgetHostView resize handling added with Android widgets support
            }

            override fun onCreateWidgetView(item: HomeWidgetItem): View {
                return createWidgetView(item)
            }

            override fun onUnconsumedSwipeLeft() = openSwipeLeftApp()
            override fun onUnconsumedSwipeRight() = openSwipeRightApp()
            override fun onUnconsumedSwipeUp() = showAppList(Constants.FLAG_LAUNCH_APP)
            override fun onUnconsumedSwipeDown() = expandNotificationDrawer(requireContext())
            override fun onUnconsumedDoubleTap() = performScreenLock()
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
            }

            WidgetType.ANDROID_WIDGET -> View(requireContext())
        }
    }

    private fun updateEditModeUi(isEditMode: Boolean, selectedItem: HomeWidgetItem?) {
        binding.editModeBar.isVisible = isEditMode
        binding.btnToggleGrid.text = getString(
            if (prefs.widgetGridEnabled) R.string.widget_grid_on else R.string.widget_grid_off
        )
        binding.btnRemoveWidget.isVisible = isEditMode && selectedItem != null
        binding.btnWidgetAction.isVisible = isEditMode && (
            selectedItem?.type == WidgetType.OLAUNCHER_CLOCK ||
                selectedItem?.type == WidgetType.OLAUNCHER_HOME_APPS
            )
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
                binding.widgetCanvas.removeSelectedWidget()
            }
            R.id.btnAddWidget -> showAddWidgetMenu(view)
            R.id.btnWidgetAction -> showSelectedWidgetConfigMenu(view)
        }
    }

    private fun showAddWidgetMenu(anchor: View) {
        anchor.showPopupMenu(
            configure = { menu ->
                menu.add(Menu.NONE, 1, 1, R.string.widget_type_clock)
                menu.add(Menu.NONE, 2, 2, R.string.widget_type_home_apps)
                menu.add(Menu.NONE, 3, 3, R.string.widget_type_app_list)
                menu.add(Menu.NONE, 4, 4, R.string.widget_reset_layout)
            }
        ) { item ->
            when (item.itemId) {
                1 -> addOlauncherWidget(WidgetType.OLAUNCHER_CLOCK, colSpan = 4, rowSpan = 2, label = getString(R.string.widget_type_clock))
                2 -> addOlauncherWidget(WidgetType.OLAUNCHER_HOME_APPS, colSpan = 4, rowSpan = 4, label = getString(R.string.widget_type_home_apps))
                3 -> addOlauncherWidget(WidgetType.OLAUNCHER_APP_LIST, colSpan = 4, rowSpan = 5, label = getString(R.string.widget_type_app_list))
                4 -> {
                    val defaults = widgetStorage.resetToDefault()
                    binding.widgetCanvas.setWidgets(defaults)
                    binding.widgetCanvas.enterEditMode(defaults.firstOrNull()?.id)
                }
            }
        }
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
                    if (prefs.lockModeOn) {
                        pendingHotCornerForConfirmedTap = corner
                    } else {
                        openHotCornerApp(corner)
                    }
                    return
                }
                pendingHotCornerForConfirmedTap = null
                onClick()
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
        super.onDestroyView()
        _binding = null
    }
}
