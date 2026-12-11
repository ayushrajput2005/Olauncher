package app.olauncher.widget

import android.content.Context
import android.text.Editable
import android.text.TextWatcher
import android.util.AttributeSet
import android.view.LayoutInflater
import android.view.inputmethod.EditorInfo
import android.widget.FrameLayout
import androidx.appcompat.widget.AppCompatEditText
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import app.olauncher.R
import app.olauncher.data.AppModel
import app.olauncher.data.Constants
import app.olauncher.data.Prefs
import app.olauncher.helper.hideKeyboard
import app.olauncher.ui.AppDrawerAdapter

class OlauncherAppListWidgetView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : FrameLayout(context, attrs) {

    interface Listener {
        fun onAppLaunchRequested(appModel: AppModel)
        fun onAppInfoRequested(appModel: AppModel)
        fun onAppDeleteRequested(appModel: AppModel)
        fun onAppHideRequested(appModel: AppModel)
        fun onAppRenameRequested(appModel: AppModel, newName: String)
        fun onPrivateSpaceToggleRequested()
        fun onPrivateSpaceSettingsRequested()
    }

    private val searchInput: AppCompatEditText
    private val recyclerView: RecyclerView
    private var adapter: AppDrawerAdapter? = null
    private var listener: Listener? = null
    private var currentApps: List<AppModel> = emptyList()

    init {
        LayoutInflater.from(context).inflate(R.layout.widget_olauncher_app_list, this, true)
        searchInput = findViewById(R.id.widgetSearchInput)
        recyclerView = findViewById(R.id.widgetAppRecyclerView)
        recyclerView.layoutManager = LinearLayoutManager(context)
        recyclerView.itemAnimator = null

        searchInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                adapter?.allowAutoLaunch = false
                adapter?.filter?.filter(s?.toString().orEmpty())
            }
        })
        searchInput.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH || actionId == EditorInfo.IME_ACTION_DONE) {
                adapter?.launchFirstInList()
                searchInput.hideKeyboard()
                true
            } else {
                false
            }
        }
    }

    fun setListener(listener: Listener?, prefs: Prefs) {
        this.listener = listener
        ensureAdapter(prefs)
    }

    fun updateApps(
        prefs: Prefs,
        apps: List<AppModel>,
        privateSpaceAvailable: Boolean,
        privateSpaceLocked: Boolean,
        privateSpaceApps: List<AppModel>,
    ) {
        ensureAdapter(prefs)
        val combined = apps.toMutableList()
        if (privateSpaceAvailable) {
            combined.add(AppModel.PrivateSpaceHeader(isLocked = privateSpaceLocked))
            if (!privateSpaceLocked) {
                combined.addAll(privateSpaceApps)
            }
        }
        currentApps = combined
        adapter?.setAppList(combined)
        val query = searchInput.text?.toString().orEmpty()
        if (query.isNotEmpty()) {
            adapter?.allowAutoLaunch = false
            adapter?.filter?.filter(query)
        }
    }

    fun setEditMode(isEditMode: Boolean) {
        searchInput.isEnabled = !isEditMode
        recyclerView.isEnabled = !isEditMode
        if (isEditMode) {
            searchInput.hideKeyboard()
        }
    }

    private fun ensureAdapter(prefs: Prefs) {
        if (adapter != null) return
        val newAdapter = AppDrawerAdapter(
            flag = Constants.FLAG_LAUNCH_APP,
            appLabelGravity = prefs.appLabelAlignment,
            appClickListener = { app ->
                searchInput.setText("")
                searchInput.hideKeyboard()
                listener?.onAppLaunchRequested(app)
            },
            appInfoListener = { app -> listener?.onAppInfoRequested(app) },
            appDeleteListener = { app -> listener?.onAppDeleteRequested(app) },
            appHideListener = { app, _ -> listener?.onAppHideRequested(app) },
            appRenameListener = { app, name -> listener?.onAppRenameRequested(app, name) },
            privateSpaceToggleListener = { listener?.onPrivateSpaceToggleRequested() },
            privateSpaceSettingsListener = { listener?.onPrivateSpaceSettingsRequested() },
        )
        newAdapter.allowAutoLaunch = false
        adapter = newAdapter
        recyclerView.adapter = newAdapter
        if (currentApps.isNotEmpty()) {
            newAdapter.setAppList(currentApps.toMutableList())
        }
    }
}
