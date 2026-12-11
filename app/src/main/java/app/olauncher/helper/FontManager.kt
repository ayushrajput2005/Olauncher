package app.olauncher.helper

import android.appwidget.AppWidgetHostView
import android.content.Context
import android.graphics.Typeface
import android.os.Build
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.annotation.FontRes
import androidx.annotation.StringRes
import androidx.core.content.res.ResourcesCompat
import app.olauncher.R
import app.olauncher.data.Prefs
import java.io.File
import java.util.concurrent.ConcurrentHashMap

enum class FontCategory(@StringRes val labelRes: Int) {
    DEFAULT(R.string.font_category_default),
    MODERN_SANS(R.string.font_category_modern_sans),
    MINIMALIST_SANS(R.string.font_category_minimalist_sans),
    MONOSPACE(R.string.font_category_monospace),
    SERIF(R.string.font_category_serif),
    ROUNDED(R.string.font_category_rounded),
    CONDENSED(R.string.font_category_condensed),
    DISPLAY(R.string.font_category_display),
}

data class LauncherFont(
    val id: String,
    val displayName: String,
    val category: FontCategory,
    @FontRes val regularResId: Int = 0,
    @FontRes val boldResId: Int = 0,
)

object FontManager {

    const val DEFAULT_FONT_ID = "default"

    val catalog: List<LauncherFont> = listOf(
        LauncherFont(
            id = DEFAULT_FONT_ID,
            displayName = "System Default",
            category = FontCategory.DEFAULT,
        ),
        LauncherFont(
            id = "roboto",
            displayName = "Roboto",
            category = FontCategory.MODERN_SANS,
            regularResId = R.font.roboto_regular,
            boldResId = R.font.roboto_bold,
        ),
        LauncherFont(
            id = "inter",
            displayName = "Inter",
            category = FontCategory.MODERN_SANS,
            regularResId = R.font.inter_regular,
        ),
        LauncherFont(
            id = "noto_sans",
            displayName = "Noto Sans",
            category = FontCategory.MINIMALIST_SANS,
            regularResId = R.font.noto_sans_regular,
        ),
        LauncherFont(
            id = "jetbrains_mono",
            displayName = "JetBrains Mono",
            category = FontCategory.MONOSPACE,
            regularResId = R.font.jetbrains_mono_regular,
            boldResId = R.font.jetbrains_mono_bold,
        ),
        LauncherFont(
            id = "ibm_plex_mono",
            displayName = "IBM Plex Mono",
            category = FontCategory.MONOSPACE,
            regularResId = R.font.ibm_plex_mono_regular,
            boldResId = R.font.ibm_plex_mono_bold,
        ),
        LauncherFont(
            id = "fira_code",
            displayName = "Fira Code",
            category = FontCategory.MONOSPACE,
            regularResId = R.font.fira_code_regular,
        ),
        LauncherFont(
            id = "space_mono",
            displayName = "Space Mono",
            category = FontCategory.MONOSPACE,
            regularResId = R.font.space_mono_regular,
            boldResId = R.font.space_mono_bold,
        ),
        LauncherFont(
            id = "lora",
            displayName = "Lora",
            category = FontCategory.SERIF,
            regularResId = R.font.lora_regular,
        ),
        LauncherFont(
            id = "nunito",
            displayName = "Nunito",
            category = FontCategory.ROUNDED,
            regularResId = R.font.nunito_regular,
        ),
        LauncherFont(
            id = "roboto_condensed",
            displayName = "Roboto Condensed",
            category = FontCategory.CONDENSED,
            regularResId = R.font.roboto_condensed_regular,
        ),
        LauncherFont(
            id = "space_grotesk",
            displayName = "Space Grotesk",
            category = FontCategory.DISPLAY,
            regularResId = R.font.space_grotesk_regular,
        ),
    )

    private val typefaceCache = ConcurrentHashMap<String, Typeface>()

    fun findById(fontId: String): LauncherFont {
        return catalog.firstOrNull { it.id == fontId } ?: catalog.first()
    }

    fun getTypeface(
        context: Context,
        fontId: String,
        bold: Boolean,
        preserveStyleBold: Boolean = false,
    ): Typeface {
        val font = findById(fontId)
        val effectiveBold = bold || preserveStyleBold
        val cacheKey = "${font.id}|${if (bold) "1" else "0"}|${if (preserveStyleBold) "1" else "0"}"
        typefaceCache[cacheKey]?.let { return it }

        val resolved = if (font.id == DEFAULT_FONT_ID || font.regularResId == 0) {
            when {
                preserveStyleBold -> Typeface.create("sans-serif", Typeface.BOLD)
                bold -> Typeface.create("sans-serif", Typeface.NORMAL)
                else -> Typeface.create("sans-serif-light", Typeface.NORMAL)
            }
        } else {
            val appCtx = context.applicationContext
            val targetRes = if (effectiveBold && font.boldResId != 0) font.boldResId else font.regularResId
            val loaded = runCatching { ResourcesCompat.getFont(appCtx, targetRes) }.getOrNull()
            when {
                loaded == null -> Typeface.create("sans-serif", if (preserveStyleBold) Typeface.BOLD else Typeface.NORMAL)
                effectiveBold && font.boldResId == 0 -> makeBold(loaded)
                else -> loaded
            }
        }
        typefaceCache[cacheKey] = resolved
        return resolved
    }

    fun isValidFontHeader(headerBytes: ByteArray): Boolean {
        if (headerBytes.size < 4) return false
        val b0 = headerBytes[0].toInt() and 0xFF
        val b1 = headerBytes[1].toInt() and 0xFF
        val b2 = headerBytes[2].toInt() and 0xFF
        val b3 = headerBytes[3].toInt() and 0xFF
        // TrueType (00 01 00 00), OpenType CFF ('OTTO'), TrueType collection ('ttcf'), Apple TrueType ('true')
        val isTtf = b0 == 0x00 && b1 == 0x01 && b2 == 0x00 && b3 == 0x00
        val isOtf = b0 == 'O'.code && b1 == 'T'.code && b2 == 'T'.code && b3 == 'O'.code
        val isTtc = b0 == 't'.code && b1 == 't'.code && b2 == 'c'.code && b3 == 'f'.code
        val isTrue = b0 == 't'.code && b1 == 'r'.code && b2 == 'u'.code && b3 == 'e'.code
        return isTtf || isOtf || isTtc || isTrue
    }

    fun loadValidatedFontFile(file: File): Typeface? {
        if (!file.exists() || !file.isFile || file.length() < 128L) return null
        return runCatching {
            val header = ByteArray(4)
            file.inputStream().use { input ->
                if (input.read(header) < 4) return null
            }
            if (!isValidFontHeader(header)) return null
            Typeface.createFromFile(file)
        }.getOrNull()
    }

    fun applyFontFromPrefs(root: View?) {
        if (root == null) return
        val prefs = Prefs(root.context)
        val regular = getTypeface(root.context, prefs.customFontId, prefs.boldFont, preserveStyleBold = false)
        val bold = getTypeface(root.context, prefs.customFontId, prefs.boldFont, preserveStyleBold = true)
        applyFontToTree(root, regular, bold)
    }

    /**
     * Recursively applies Olauncher typography to Olauncher-managed Views,
     * explicitly skipping third-party [AppWidgetHostView] subtrees.
     */
    fun applyFontToTree(view: View?, regularTypeface: Typeface, boldTypeface: Typeface) {
        if (view == null || view is AppWidgetHostView) return
        if (view is TextView) {
            val preserveBold = view.typeface?.isBold == true
            val target = if (preserveBold) boldTypeface else regularTypeface
            if (view.typeface != target) {
                view.typeface = target
            }
        }
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                applyFontToTree(view.getChildAt(i), regularTypeface, boldTypeface)
            }
        }
    }

    private fun makeBold(base: Typeface): Typeface {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            Typeface.create(base, 700, false)
        } else {
            Typeface.create(base, Typeface.BOLD)
        }
    }
}
