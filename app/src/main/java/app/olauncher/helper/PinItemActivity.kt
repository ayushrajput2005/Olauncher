package app.olauncher.helper

import android.appwidget.AppWidgetManager
import android.content.pm.LauncherApps
import android.os.Build
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import app.olauncher.R
import app.olauncher.widget.HomeWidgetItem
import app.olauncher.widget.OlauncherAppWidgetHost
import app.olauncher.widget.WidgetLayoutCalculator
import app.olauncher.widget.WidgetProviderMetaResolver
import app.olauncher.widget.WidgetStorage
import app.olauncher.widget.WidgetType
import java.util.UUID

class PinItemActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        window.setBackgroundDrawable(null)

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            showToast(R.string.pin_action_not_supported)
            finish()
            return
        }

        val launcherApps = getSystemService(LauncherApps::class.java)
        val pinItemRequest = launcherApps.getPinItemRequest(intent)

        when (pinItemRequest != null) {
            true -> handleRequestType(pinItemRequest)
            false -> showToast(R.string.invalid_pin_request)
        }

        finish()
    }

    private fun handleRequestType(pinItemRequest: LauncherApps.PinItemRequest) {
        when (pinItemRequest.requestType) {
            LauncherApps.PinItemRequest.REQUEST_TYPE_SHORTCUT ->
                handleShortcutRequest(pinItemRequest)

            LauncherApps.PinItemRequest.REQUEST_TYPE_APPWIDGET ->
                handleAppWidgetRequest(pinItemRequest)

            else -> showToast(R.string.pin_action_not_supported)
        }
    }

    private fun handleShortcutRequest(pinItemRequest: LauncherApps.PinItemRequest) {
        val shortcutInfo = pinItemRequest.shortcutInfo
        if (shortcutInfo != null) {
            val success = runCatching { pinItemRequest.accept() }.getOrDefault(false)
            val message = when (success) {
                true -> R.string.shortcut_pinned
                false -> R.string.shortcut_pin_failed
            }
            showToast(message)
        } else {
            showToast(R.string.invalid_shortcut)
        }
    }

    private fun handleAppWidgetRequest(pinItemRequest: LauncherApps.PinItemRequest) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            showToast(R.string.widgets_not_supported)
            return
        }
        val providerInfo = pinItemRequest.getAppWidgetProviderInfo(this)
        if (providerInfo == null) {
            showToast(R.string.widget_add_failed)
            return
        }
        val host = OlauncherAppWidgetHost(applicationContext)
        val appWidgetId = host.allocateAppWidgetId()
        val extras = Bundle().apply {
            putInt(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
        }
        val accepted = runCatching { pinItemRequest.accept(extras) }.getOrDefault(false)
        if (!accepted) {
            host.deleteAppWidgetId(appWidgetId)
            showToast(R.string.widget_add_failed)
            return
        }

        val storage = WidgetStorage(applicationContext)
        val current = storage.loadOrInitializeWidgets().toMutableList()
        val (screenW, screenH) = getScreenDimensions(applicationContext)
        val density = resources.displayMetrics.density
        val gridSpec = WidgetLayoutCalculator.computeGridSpec(screenW, screenH, density)
        val meta = WidgetProviderMetaResolver.resolve(providerInfo, density, gridSpec)
        val placement = WidgetLayoutCalculator.findPlacementForNewWidget(
            desiredColSpan = meta.defaultColSpan,
            desiredRowSpan = meta.defaultRowSpan,
            existing = current,
            gridSpec = gridSpec,
        )
        val cellW = 1f / gridSpec.columns
        val cellH = 1f / gridSpec.rows
        val newItem = HomeWidgetItem(
            id = UUID.randomUUID().toString(),
            type = WidgetType.ANDROID_WIDGET,
            xFraction = placement.col * cellW,
            yFraction = placement.row * cellH,
            widthFraction = placement.colSpan * cellW,
            heightFraction = placement.rowSpan * cellH,
            col = placement.col,
            row = placement.row,
            colSpan = placement.colSpan,
            rowSpan = placement.rowSpan,
            appWidgetId = appWidgetId,
            providerPackage = providerInfo.provider?.packageName.orEmpty(),
            providerClass = providerInfo.provider?.className.orEmpty(),
            label = runCatching { providerInfo.loadLabel(packageManager) }.getOrDefault(""),
            minResizeWidthDp = meta.minResizeWidthDp,
            minResizeHeightDp = meta.minResizeHeightDp,
            maxResizeWidthDp = meta.maxResizeWidthDp,
            maxResizeHeightDp = meta.maxResizeHeightDp,
            resizeMode = meta.resizeMode,
        )
        current.add(newItem)
        storage.saveWidgets(current)
        showToast(R.string.widget_added)
    }
}
