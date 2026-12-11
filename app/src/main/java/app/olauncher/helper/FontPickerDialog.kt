package app.olauncher.helper

import android.content.Context
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.core.view.isVisible
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import app.olauncher.R
import app.olauncher.databinding.DialogFontPickerBinding
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

object FontPickerDialog {

    private sealed class Row {
        data class CategoryHeader(val title: String) : Row()
        data class FontOption(val font: LauncherFont) : Row()
    }

    fun show(
        context: Context,
        layoutInflater: LayoutInflater,
        scope: CoroutineScope,
        selectedFontId: String,
        boldEnabled: Boolean,
        onSelected: (LauncherFont) -> Unit,
    ): OlDialog {
        var pickerBinding: DialogFontPickerBinding? = null
        lateinit var dialog: OlDialog
        dialog = context.createDialog(
            title = R.string.font_select_title,
            action = R.string.close,
            neutral = R.string.font_restore_default,
            onNeutral = {
                onSelected(FontManager.findById(FontManager.DEFAULT_FONT_ID))
            },
        ) { container ->
            DialogFontPickerBinding.inflate(layoutInflater, container, false)
                .also { pickerBinding = it }
                .root
        }

        val rows = buildList {
            FontManager.catalog.groupBy { it.category }.forEach { (category, fonts) ->
                add(Row.CategoryHeader(context.getString(category.labelRes)))
                fonts.forEach { add(Row.FontOption(it)) }
            }
        }

        val binding = pickerBinding ?: return dialog
        val adapter = FontPickerAdapter(
            rows = rows,
            selectedFontId = selectedFontId,
            boldEnabled = boldEnabled,
            onClick = { font ->
                dialog.dismiss()
                onSelected(font)
            },
        )
        binding.fontPickerRecycler.layoutManager = LinearLayoutManager(context)
        binding.fontPickerRecycler.adapter = adapter
        binding.fontPickerRecycler.itemAnimator = null

        dialog.showRespectingStatusBar()

        // Warm cache asynchronously so font preview rendering stays responsive
        scope.launch {
            withContext(Dispatchers.IO) {
                FontManager.catalog.forEach { font ->
                    FontManager.getTypeface(context, font.id, boldEnabled)
                }
            }
            if (dialog.isShowing) {
                adapter.notifyDataSetChanged()
            }
        }

        return dialog
    }

    private class FontPickerAdapter(
        private val rows: List<Row>,
        private val selectedFontId: String,
        private val boldEnabled: Boolean,
        private val onClick: (LauncherFont) -> Unit,
    ) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

        companion object {
            private const val TYPE_HEADER = 0
            private const val TYPE_OPTION = 1
        }

        override fun getItemViewType(position: Int): Int {
            return when (rows[position]) {
                is Row.CategoryHeader -> TYPE_HEADER
                is Row.FontOption -> TYPE_OPTION
            }
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
            val inflater = LayoutInflater.from(parent.context)
            return when (viewType) {
                TYPE_HEADER -> HeaderHolder(inflater.inflate(R.layout.item_font_category, parent, false))
                else -> OptionHolder(inflater.inflate(R.layout.item_font_picker, parent, false))
            }
        }

        override fun getItemCount(): Int = rows.size

        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
            when (val row = rows[position]) {
                is Row.CategoryHeader -> (holder as HeaderHolder).bind(row.title)
                is Row.FontOption -> (holder as OptionHolder).bind(
                    font = row.font,
                    isSelected = row.font.id == selectedFontId,
                    boldEnabled = boldEnabled,
                    onClick = onClick,
                )
            }
        }

        private class HeaderHolder(view: View) : RecyclerView.ViewHolder(view) {
            private val header: TextView = view.findViewById(R.id.fontCategoryHeader)
            fun bind(title: String) {
                header.text = title
            }
        }

        private class OptionHolder(view: View) : RecyclerView.ViewHolder(view) {
            private val nameView: TextView = view.findViewById(R.id.fontItemName)
            private val previewView: TextView = view.findViewById(R.id.fontItemPreview)
            private val checkView: ImageView = view.findViewById(R.id.fontItemSelected)

            fun bind(
                font: LauncherFont,
                isSelected: Boolean,
                boldEnabled: Boolean,
                onClick: (LauncherFont) -> Unit,
            ) {
                nameView.text = if (font.id == FontManager.DEFAULT_FONT_ID) {
                    itemView.context.getString(R.string.font_default)
                } else {
                    font.displayName
                }
                val typeface = FontManager.getTypeface(itemView.context, font.id, boldEnabled)
                nameView.typeface = typeface
                previewView.typeface = typeface
                checkView.isVisible = isSelected
                itemView.setOnClickListener { onClick(font) }
            }
        }
    }
}
