package app.olauncher.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.Context
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.UserManager
import android.text.Editable
import android.text.TextWatcher
import android.util.LruCache
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.core.view.isVisible
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import app.olauncher.R
import app.olauncher.databinding.DialogWidgetPickerBinding
import app.olauncher.helper.FontManager
import app.olauncher.helper.OlDialog
import app.olauncher.helper.appLabelMatches
import app.olauncher.helper.createDialog
import app.olauncher.helper.isPrivateSpaceProfile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class WidgetPickerEntry(
    val providerInfo: AppWidgetProviderInfo,
    val cacheKey: String,
    val appLabel: String,
    val widgetLabel: String,
    val sizeSummary: String,
)

object WidgetPickerDialog {

    internal fun isHomeScreenWidgetCategory(widgetCategory: Int): Boolean {
        return widgetCategory == 0 ||
            (widgetCategory and AppWidgetProviderInfo.WIDGET_CATEGORY_HOME_SCREEN) != 0
    }

    fun show(
        context: Context,
        layoutInflater: LayoutInflater,
        scope: CoroutineScope,
        gridSpec: GridSpec,
        onSelected: (AppWidgetProviderInfo) -> Unit,
    ): OlDialog {
        var pickerBinding: DialogWidgetPickerBinding? = null
        val dialog = context.createDialog(
            title = R.string.widget_pick_android,
            action = R.string.close,
        ) { container ->
            DialogWidgetPickerBinding.inflate(layoutInflater, container, false)
                .also { pickerBinding = it }
                .root
        }

        val binding = pickerBinding ?: return dialog
        var allEntries: List<WidgetPickerEntry> = emptyList()
        val adapter = WidgetPickerAdapter(scope) { entry ->
            dialog.dismiss()
            onSelected(entry.providerInfo)
        }
        binding.widgetPickerRecycler.layoutManager = LinearLayoutManager(context)
        binding.widgetPickerRecycler.setHasFixedSize(true)
        binding.widgetPickerRecycler.setItemViewCacheSize(24)
        binding.widgetPickerRecycler.adapter = adapter
        binding.widgetPickerRecycler.itemAnimator = null

        binding.widgetPickerSearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                val query = s?.toString().orEmpty().trim()
                val filtered = if (query.isEmpty()) {
                    allEntries
                } else {
                    allEntries.filter {
                        appLabelMatches(it.widgetLabel, query) || appLabelMatches(it.appLabel, query)
                    }
                }
                adapter.submit(filtered)
                binding.widgetPickerEmpty.isVisible = filtered.isEmpty()
            }
        })

        dialog.showRespectingStatusBar()

        scope.launch {
            val entries = withContext(Dispatchers.IO) {
                loadWidgetEntries(context, gridSpec)
            }
            if (dialog.isShowing) {
                allEntries = entries
                adapter.submit(entries)
                binding.widgetPickerEmpty.isVisible = entries.isEmpty()
            }
        }

        return dialog
    }

    private fun loadWidgetEntries(context: Context, gridSpec: GridSpec): List<WidgetPickerEntry> {
        val manager = AppWidgetManager.getInstance(context)
        val pm = context.packageManager
        val density = context.resources.displayMetrics.density

        val providers = mutableListOf<AppWidgetProviderInfo>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val userManager = context.getSystemService(Context.USER_SERVICE) as UserManager
            for (profile in userManager.userProfiles) {
                if (isPrivateSpaceProfile(context, profile)) continue
                runCatching {
                    providers.addAll(manager.getInstalledProvidersForProfile(profile))
                }
            }
        } else {
            runCatching { providers.addAll(manager.installedProviders) }
        }

        val appLabelCache = HashMap<String, String>()
        val entries = mutableListOf<WidgetPickerEntry>()
        for (info in providers) {
            val component = info.provider ?: continue
            if (!isHomeScreenWidgetCategory(info.widgetCategory)) {
                continue
            }
            val pkg = component.packageName
            val appLabel = appLabelCache.getOrPut(pkg) {
                runCatching {
                    val appInfo = pm.getApplicationInfo(pkg, 0)
                    pm.getApplicationLabel(appInfo).toString()
                }.getOrDefault(pkg)
            }
            val widgetLabel = runCatching { info.loadLabel(pm) }.getOrDefault("").ifBlank { appLabel }
            val meta = WidgetProviderMetaResolver.resolve(info, density, gridSpec)
            entries.add(
                WidgetPickerEntry(
                    providerInfo = info,
                    cacheKey = "${component.flattenToShortString()}|${info.profile}",
                    appLabel = appLabel,
                    widgetLabel = widgetLabel,
                    sizeSummary = "$appLabel • ${meta.defaultColSpan}×${meta.defaultRowSpan}",
                )
            )
        }
        return entries.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { "${it.appLabel} ${it.widgetLabel}" })
    }

    private class WidgetPickerAdapter(
        private val scope: CoroutineScope,
        private val onClick: (WidgetPickerEntry) -> Unit,
    ) : RecyclerView.Adapter<WidgetPickerAdapter.ViewHolder>() {

        private val items = mutableListOf<WidgetPickerEntry>()
        private val previewCache = LruCache<String, Drawable>(48)

        fun submit(newItems: List<WidgetPickerEntry>) {
            items.clear()
            items.addAll(newItems)
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
            val view = LayoutInflater.from(parent.context)
                .inflate(R.layout.item_widget_picker, parent, false)
            FontManager.applyFontFromPrefs(view)
            return ViewHolder(view)
        }

        override fun getItemCount(): Int = items.size

        override fun onBindViewHolder(holder: ViewHolder, position: Int) {
            holder.bind(items[position], previewCache, scope, onClick)
        }

        class ViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
            private val icon: ImageView = itemView.findViewById(R.id.widgetPreviewIcon)
            private val label: TextView = itemView.findViewById(R.id.widgetPickerLabel)
            private val appName: TextView = itemView.findViewById(R.id.widgetPickerAppName)
            private var boundKey: String? = null

            fun bind(
                entry: WidgetPickerEntry,
                cache: LruCache<String, Drawable>,
                scope: CoroutineScope,
                onClick: (WidgetPickerEntry) -> Unit,
            ) {
                boundKey = entry.cacheKey
                label.text = entry.widgetLabel
                appName.text = entry.sizeSummary
                itemView.setOnClickListener { onClick(entry) }

                val cached = cache.get(entry.cacheKey)
                if (cached != null) {
                    icon.setImageDrawable(cached)
                    icon.isVisible = true
                    return
                }

                icon.setImageDrawable(null)
                icon.isVisible = true
                val ctx = itemView.context.applicationContext
                val key = entry.cacheKey
                scope.launch {
                    val drawable = withContext(Dispatchers.IO) {
                        val dpi = ctx.resources.displayMetrics.densityDpi
                        runCatching {
                            entry.providerInfo.loadPreviewImage(ctx, dpi)
                                ?: entry.providerInfo.loadIcon(ctx, dpi)
                        }.getOrNull()
                    }
                    if (drawable != null) {
                        cache.put(key, drawable)
                    }
                    if (boundKey == key) {
                        icon.setImageDrawable(drawable)
                        icon.isVisible = drawable != null
                    }
                }
            }
        }
    }
}
