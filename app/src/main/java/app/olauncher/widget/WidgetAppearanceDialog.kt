package app.olauncher.widget

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.LayoutInflater
import android.view.View
import android.widget.LinearLayout
import android.widget.SeekBar
import app.olauncher.R
import app.olauncher.databinding.DialogWidgetAppearanceBinding
import app.olauncher.helper.OlDialog
import app.olauncher.helper.createDialog
import app.olauncher.helper.dpToPx
import app.olauncher.helper.getColorFromAttr
import kotlin.math.roundToInt

data class WidgetAppearanceDraft(
    val cornerRadiusDp: Int,
    val borderEnabled: Boolean,
    val borderColor: Int,
    val borderThicknessDp: Int,
)

object WidgetAppearanceDialog {

    private val BORDER_COLORS = intArrayOf(
        0xFFFFFFFF.toInt(),
        0xFFB0BEC5.toInt(),
        0xFF78909C.toInt(),
        0xFF1F1F1F.toInt(),
        0xFFFFB74D.toInt(),
        0xFFE57373.toInt(),
        0xFF64B5F6.toInt(),
        0xFF81C784.toInt(),
    )

    fun show(
        context: Context,
        layoutInflater: LayoutInflater,
        item: HomeWidgetItem,
        onPreview: (WidgetAppearanceDraft) -> Unit,
        onApply: (WidgetAppearanceDraft) -> Unit,
        onReset: () -> Unit,
        onCancel: () -> Unit,
    ): OlDialog {
        var appearanceBinding: DialogWidgetAppearanceBinding? = null
        var committed = false
        var draft = WidgetAppearanceDraft(
            cornerRadiusDp = item.cornerRadiusDp.coerceIn(0, HomeWidgetItem.MAX_CORNER_RADIUS_DP),
            borderEnabled = item.borderEnabled,
            borderColor = item.borderColor,
            borderThicknessDp = item.borderThicknessDp.coerceIn(
                HomeWidgetItem.MIN_BORDER_THICKNESS_DP,
                HomeWidgetItem.MAX_BORDER_THICKNESS_DP
            ),
        )

        val dialog = context.createDialog(
            title = R.string.widget_appearance_title,
            action = R.string.apply,
            neutral = R.string.widget_appearance_reset,
            onNeutral = {
                committed = true
                onReset()
            },
            onAction = {
                committed = true
                onApply(draft)
            },
        ) { container ->
            DialogWidgetAppearanceBinding.inflate(layoutInflater, container, false)
                .also { appearanceBinding = it }
                .root
        }

        val binding = appearanceBinding ?: return dialog
        binding.previewWidgetLabel.text = item.label.ifBlank { context.getString(R.string.widget_appearance_title) }

        val swatchViews = mutableListOf<Pair<Int, View>>()
        val swatchSizePx = 28.dpToPx()
        val swatchMarginPx = 6.dpToPx()
        val selectedRingColor = context.getColorFromAttr(R.attr.primaryColor)
        val previewFillColor = Color.argb(
            32,
            Color.red(selectedRingColor),
            Color.green(selectedRingColor),
            Color.blue(selectedRingColor),
        )

        fun updateSwatchSelections() {
            val density = context.resources.displayMetrics.density
            swatchViews.forEach { (color, view) ->
                val isSelected = color == draft.borderColor
                val ringColor = if (isSelected) selectedRingColor else Color.argb(90, 128, 128, 128)
                val ringWidth = ((if (isSelected) 2.5f else 1f) * density).roundToInt()
                view.background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(color)
                    setStroke(ringWidth, ringColor)
                }
            }
        }

        fun updatePreviewAndNotify(emitPreview: Boolean) {
            val density = context.resources.displayMetrics.density
            binding.tvCornerRadiusValue.text = "${draft.cornerRadiusDp}dp"
            binding.tvBorderThicknessValue.text = "${draft.borderThicknessDp}dp"
            binding.borderOptionsGroup.alpha = if (draft.borderEnabled) 1f else 0.42f
            binding.seekBorderThickness.isEnabled = draft.borderEnabled

            binding.previewWidgetCard.background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = draft.cornerRadiusDp * density
                setColor(previewFillColor)
                if (draft.borderEnabled) {
                    setStroke(
                        (draft.borderThicknessDp * density).roundToInt().coerceAtLeast(1),
                        draft.borderColor,
                    )
                }
            }
            updateSwatchSelections()
            if (emitPreview) {
                onPreview(draft)
            }
        }

        BORDER_COLORS.forEach { color ->
            val swatch = View(context).apply {
                layoutParams = LinearLayout.LayoutParams(swatchSizePx, swatchSizePx).apply {
                    marginEnd = swatchMarginPx
                }
                contentDescription = context.getString(R.string.widget_border_color)
                setOnClickListener {
                    if (!draft.borderEnabled) {
                        draft = draft.copy(borderEnabled = true)
                        binding.switchBorderEnabled.isChecked = true
                    }
                    draft = draft.copy(borderColor = color)
                    updatePreviewAndNotify(emitPreview = true)
                }
            }
            swatchViews.add(color to swatch)
            binding.colorSwatchRow.addView(swatch)
        }

        binding.seekCornerRadius.max = HomeWidgetItem.MAX_CORNER_RADIUS_DP
        binding.seekCornerRadius.progress = draft.cornerRadiusDp
        binding.seekCornerRadius.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                if (!fromUser) return
                draft = draft.copy(cornerRadiusDp = progress.coerceIn(0, HomeWidgetItem.MAX_CORNER_RADIUS_DP))
                updatePreviewAndNotify(emitPreview = true)
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
            override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
        })

        binding.switchBorderEnabled.isChecked = draft.borderEnabled
        binding.switchBorderEnabled.setOnCheckedChangeListener { _, isChecked ->
            draft = draft.copy(borderEnabled = isChecked)
            updatePreviewAndNotify(emitPreview = true)
        }

        val thicknessSpan = HomeWidgetItem.MAX_BORDER_THICKNESS_DP - HomeWidgetItem.MIN_BORDER_THICKNESS_DP
        binding.seekBorderThickness.max = thicknessSpan
        binding.seekBorderThickness.progress = (draft.borderThicknessDp - HomeWidgetItem.MIN_BORDER_THICKNESS_DP)
            .coerceIn(0, thicknessSpan)
        binding.seekBorderThickness.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                if (!fromUser) return
                draft = draft.copy(
                    borderThicknessDp = (HomeWidgetItem.MIN_BORDER_THICKNESS_DP + progress)
                        .coerceIn(HomeWidgetItem.MIN_BORDER_THICKNESS_DP, HomeWidgetItem.MAX_BORDER_THICKNESS_DP)
                )
                updatePreviewAndNotify(emitPreview = true)
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
            override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
        })

        dialog.setOnDismissListener {
            if (!committed) {
                onCancel()
            }
        }

        updatePreviewAndNotify(emitPreview = false)
        dialog.showRespectingStatusBar()
        return dialog
    }
}
