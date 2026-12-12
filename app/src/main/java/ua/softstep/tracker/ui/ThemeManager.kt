package ua.softstep.tracker.ui

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.drawable.ClipDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.os.Build
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsetsController
import android.widget.CompoundButton
import android.widget.EditText
import android.widget.ProgressBar
import android.widget.Switch
import android.widget.TextView
import ua.softstep.tracker.R

enum class ThemeMode(val code: String) {
    DARK("DARK"),
    AMOLED("AMOLED"),
    LIGHT("LIGHT"),
    SYSTEM("SYSTEM");

    val labelUa: String
        get() = when (this) {
            DARK -> I18n.tr("Темна", "Dark", "Ciemny", "Dunkel", "Oscuro", "Escuro")
            AMOLED -> "AMOLED"
            LIGHT -> I18n.tr("Світла", "Light", "Jasny", "Hell", "Claro", "Claro")
            SYSTEM -> I18n.tr("Авто", "Auto", "Auto", "Auto", "Auto", "Auto")
        }

    companion object {
        fun fromCode(code: String?): ThemeMode =
            values().find { it.code == code } ?: DARK
    }
}

enum class AccentPalette(
    val code: String,
    val labelUa: String,
    val darkAccent: Int,
    val darkSoft: Int,
    val darkBorder: Int,
    val darkOnAccent: Int,
    val lightAccent: Int,
    val lightSoft: Int,
    val lightBorder: Int,
    val lightOnAccent: Int
) {
    MINT(
        code = "MINT",
        labelUa = "М’ята",
        darkAccent = Color.parseColor("#4FD1A5"),
        darkSoft = Color.parseColor("#162B28"),
        darkBorder = Color.parseColor("#2A594E"),
        darkOnAccent = Color.parseColor("#0D1B17"),
        lightAccent = Color.parseColor("#2E7D63"),
        lightSoft = Color.parseColor("#E5F3EE"),
        lightBorder = Color.parseColor("#B4D9CB"),
        lightOnAccent = Color.parseColor("#FFFFFF")
    ),
    OCEAN(
        code = "OCEAN",
        labelUa = "Океан",
        darkAccent = Color.parseColor("#63B3ED"),
        darkSoft = Color.parseColor("#162636"),
        darkBorder = Color.parseColor("#2B4F70"),
        darkOnAccent = Color.parseColor("#0C1924"),
        lightAccent = Color.parseColor("#2B74B3"),
        lightSoft = Color.parseColor("#E6F1FA"),
        lightBorder = Color.parseColor("#B2D2EC"),
        lightOnAccent = Color.parseColor("#FFFFFF")
    ),
    LAVENDER(
        code = "LAVENDER",
        labelUa = "Лаванда",
        darkAccent = Color.parseColor("#B095FA"),
        darkSoft = Color.parseColor("#221C35"),
        darkBorder = Color.parseColor("#493C73"),
        darkOnAccent = Color.parseColor("#140E26"),
        lightAccent = Color.parseColor("#6B52B5"),
        lightSoft = Color.parseColor("#EFEBF9"),
        lightBorder = Color.parseColor("#C9BBE9"),
        lightOnAccent = Color.parseColor("#FFFFFF")
    ),
    TERRACOTTA(
        code = "TERRACOTTA",
        labelUa = "Теракота",
        darkAccent = Color.parseColor("#F0987E"),
        darkSoft = Color.parseColor("#31201C"),
        darkBorder = Color.parseColor("#694136"),
        darkOnAccent = Color.parseColor("#24110C"),
        lightAccent = Color.parseColor("#BD5F46"),
        lightSoft = Color.parseColor("#FBECE7"),
        lightBorder = Color.parseColor("#E6BFB3"),
        lightOnAccent = Color.parseColor("#FFFFFF")
    ),
    AMBER(
        code = "AMBER",
        labelUa = "Бурштин",
        darkAccent = Color.parseColor("#EBB85E"),
        darkSoft = Color.parseColor("#2E2517"),
        darkBorder = Color.parseColor("#634D28"),
        darkOnAccent = Color.parseColor("#211708"),
        lightAccent = Color.parseColor("#A8731E"),
        lightSoft = Color.parseColor("#F9F1E1"),
        lightBorder = Color.parseColor("#E3CB9F"),
        lightOnAccent = Color.parseColor("#FFFFFF")
    ),
    SAGE(
        code = "SAGE",
        labelUa = "Шавлія",
        darkAccent = Color.parseColor("#8BC48E"),
        darkSoft = Color.parseColor("#1B2A1E"),
        darkBorder = Color.parseColor("#395B3E"),
        darkOnAccent = Color.parseColor("#0F1D11"),
        lightAccent = Color.parseColor("#4A7A52"),
        lightSoft = Color.parseColor("#EAF2EB"),
        lightBorder = Color.parseColor("#BDD4C0"),
        lightOnAccent = Color.parseColor("#FFFFFF")
    );

    fun localizedLabel(): String = when (this) {
        MINT -> I18n.tr("М’ята", "Mint", "Mięta", "Minze", "Menta", "Menta")
        OCEAN -> I18n.tr("Океан", "Ocean", "Ocean", "Ozean", "Océano", "Oceano")
        LAVENDER -> I18n.tr("Лаванда", "Lavender", "Lawenda", "Lavendel", "Lavanda", "Lavanda")
        TERRACOTTA -> I18n.tr("Теракота", "Terracotta", "Terakota", "Terrakotta", "Terracota", "Terracota")
        AMBER -> I18n.tr("Бурштин", "Amber", "Bursztyn", "Bernstein", "Ámbar", "Âmbar")
        SAGE -> I18n.tr("Шавлія", "Sage", "Szałwia", "Salbei", "Salvia", "Sálvia")
    }

    companion object {
        fun fromCode(code: String?): AccentPalette =
            values().find { it.code == code } ?: MINT
    }
}

data class ThemeColors(
    val isDark: Boolean,
    val isAmoled: Boolean,
    val canvas: Int,
    val surface: Int,
    val surfaceSubtle: Int,
    val border: Int,
    val textPrimary: Int,
    val textSecondary: Int,
    val textMuted: Int,
    val accent: Int,
    val accentSoft: Int,
    val accentBorder: Int,
    val onAccent: Int,
    val easyAccent: Int,
    val easySoft: Int,
    val easyBorder: Int,
    val missedAccent: Int,
    val missedSoft: Int,
    val restBg: Int,
    val restText: Int,
    val optionalSoft: Int,
    val optionalText: Int,
    val progressTrack: Int
)

object ThemeManager {
    private const val PREFS_NAME = "softstep_theme_prefs"
    private const val KEY_THEME_MODE = "theme_mode"
    private const val KEY_ACCENT = "accent_palette"

    fun getThemeMode(context: Context): ThemeMode {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return ThemeMode.fromCode(prefs.getString(KEY_THEME_MODE, ThemeMode.DARK.code))
    }

    fun setThemeMode(context: Context, mode: ThemeMode) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_THEME_MODE, mode.code)
            .apply()
    }

    fun getAccent(context: Context): AccentPalette {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return AccentPalette.fromCode(prefs.getString(KEY_ACCENT, AccentPalette.MINT.code))
    }

    fun setAccent(context: Context, palette: AccentPalette) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_ACCENT, palette.code)
            .apply()
    }

    fun resolve(context: Context): ThemeColors {
        val mode = getThemeMode(context)
        val palette = getAccent(context)

        val systemDark = (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES

        val effectiveDark = when (mode) {
            ThemeMode.DARK, ThemeMode.AMOLED -> true
            ThemeMode.LIGHT -> false
            ThemeMode.SYSTEM -> systemDark
        }
        val isAmoled = mode == ThemeMode.AMOLED

        return if (effectiveDark) {
            ThemeColors(
                isDark = true,
                isAmoled = isAmoled,
                canvas = if (isAmoled) Color.parseColor("#040608") else Color.parseColor("#11161C"),
                surface = if (isAmoled) Color.parseColor("#10141A") else Color.parseColor("#1A222B"),
                surfaceSubtle = if (isAmoled) Color.parseColor("#181E26") else Color.parseColor("#222C37"),
                border = if (isAmoled) Color.parseColor("#232C36") else Color.parseColor("#2C3846"),
                textPrimary = Color.parseColor("#EDF2F7"),
                textSecondary = Color.parseColor("#9BA9B8"),
                textMuted = Color.parseColor("#6D7D8E"),
                accent = palette.darkAccent,
                accentSoft = palette.darkSoft,
                accentBorder = palette.darkBorder,
                onAccent = palette.darkOnAccent,
                easyAccent = Color.parseColor("#F0B35A"),
                easySoft = Color.parseColor("#2A2218"),
                easyBorder = Color.parseColor("#5C4624"),
                missedAccent = Color.parseColor("#E67E7E"),
                missedSoft = Color.parseColor("#2D1C1F"),
                restBg = if (isAmoled) Color.parseColor("#141920") else Color.parseColor("#1D252E"),
                restText = Color.parseColor("#7C8B9B"),
                optionalSoft = Color.parseColor("#192534"),
                optionalText = Color.parseColor("#82B4F5"),
                progressTrack = if (isAmoled) Color.parseColor("#1E2630") else Color.parseColor("#25303C")
            )
        } else {
            ThemeColors(
                isDark = false,
                isAmoled = false,
                canvas = Color.parseColor("#F6F5F0"),
                surface = Color.parseColor("#FFFFFF"),
                surfaceSubtle = Color.parseColor("#F0EFE8"),
                border = Color.parseColor("#E4E2D8"),
                textPrimary = Color.parseColor("#1F2925"),
                textSecondary = Color.parseColor("#5B6863"),
                textMuted = Color.parseColor("#8A9590"),
                accent = palette.lightAccent,
                accentSoft = palette.lightSoft,
                accentBorder = palette.lightBorder,
                onAccent = palette.lightOnAccent,
                easyAccent = Color.parseColor("#B27527"),
                easySoft = Color.parseColor("#FBF3E4"),
                easyBorder = Color.parseColor("#E8D0A3"),
                missedAccent = Color.parseColor("#B85E56"),
                missedSoft = Color.parseColor("#FAECEB"),
                restBg = Color.parseColor("#EBECE8"),
                restText = Color.parseColor("#747E7A"),
                optionalSoft = Color.parseColor("#EEF1F5"),
                optionalText = Color.parseColor("#4D6178"),
                progressTrack = Color.parseColor("#E4E2D8")
            )
        }
    }

    fun applyActivityTheme(activity: Activity) {
        val c = resolve(activity)
        activity.setTheme(if (c.isDark) R.style.Theme_SoftStep else R.style.Theme_SoftStep_Light)
        @Suppress("DEPRECATION")
        activity.window.statusBarColor = c.canvas
        @Suppress("DEPRECATION")
        activity.window.navigationBarColor = c.surface
        applySystemBarAppearance(activity, c.isDark)
    }

    fun applySystemBarAppearance(activity: Activity, isDark: Boolean) {
        val decor = activity.window.decorView
        if (Build.VERSION.SDK_INT >= 30) {
            decor.post {
                val controller = activity.window.insetsController ?: return@post
                val flags = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or
                    WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
                controller.setSystemBarsAppearance(if (isDark) 0 else flags, flags)
            }
        } else {
            @Suppress("DEPRECATION")
            val vis = decor.systemUiVisibility
            @Suppress("DEPRECATION")
            decor.systemUiVisibility = if (isDark) {
                vis and View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR.inv()
            } else {
                vis or View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
            }
        }
    }

    fun cardBg(context: Context, c: ThemeColors = resolve(context)): Drawable =
        UiHelpers.roundedBg(c.surface, UiHelpers.dp(context, 16).toFloat(), c.border, UiHelpers.dp(context, 1))

    fun cardDoneBg(context: Context, c: ThemeColors = resolve(context)): Drawable =
        UiHelpers.roundedBg(c.accentSoft, UiHelpers.dp(context, 16).toFloat(), c.accentBorder, UiHelpers.dp(context, 1))

    fun cardEasyBg(context: Context, c: ThemeColors = resolve(context)): Drawable =
        UiHelpers.roundedBg(c.easySoft, UiHelpers.dp(context, 16).toFloat(), c.easyBorder, UiHelpers.dp(context, 1))

    fun pillPrimaryBg(context: Context, c: ThemeColors = resolve(context)): Drawable =
        UiHelpers.roundedBg(c.accent, UiHelpers.dp(context, 12).toFloat())

    fun pillOutlineBg(context: Context, c: ThemeColors = resolve(context)): Drawable =
        UiHelpers.roundedBg(c.surfaceSubtle, UiHelpers.dp(context, 12).toFloat(), c.border, UiHelpers.dp(context, 1))

    fun pillDoneBg(context: Context, c: ThemeColors = resolve(context)): Drawable =
        UiHelpers.roundedBg(c.accentSoft, UiHelpers.dp(context, 12).toFloat(), c.accentBorder, UiHelpers.dp(context, 1))

    fun pillEasyBg(context: Context, c: ThemeColors = resolve(context)): Drawable =
        UiHelpers.roundedBg(c.easySoft, UiHelpers.dp(context, 12).toFloat(), c.easyBorder, UiHelpers.dp(context, 1))

    fun inputBg(context: Context, c: ThemeColors = resolve(context)): Drawable =
        UiHelpers.roundedBg(c.surfaceSubtle, UiHelpers.dp(context, 10).toFloat(), c.border, UiHelpers.dp(context, 1))

    fun navBarBg(context: Context, c: ThemeColors = resolve(context)): Drawable {
        val topLine = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            setColor(c.border)
        }
        val fill = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            setColor(c.surface)
        }
        return LayerDrawable(arrayOf(topLine, fill)).apply {
            setLayerInset(1, 0, UiHelpers.dp(context, 1), 0, 0)
        }
    }

    fun applyProgressBar(bar: ProgressBar, c: ThemeColors) {
        val current = bar.progress
        bar.progressTintList = ColorStateList.valueOf(c.accent)
        bar.progressBackgroundTintList = ColorStateList.valueOf(c.progressTrack)
        bar.progress = 0
        bar.progress = current
    }

    fun tintCompoundButton(button: CompoundButton, c: ThemeColors) {
        val states = arrayOf(
            intArrayOf(android.R.attr.state_checked),
            intArrayOf(-android.R.attr.state_checked)
        )
        val colors = intArrayOf(c.accent, c.textMuted)
        button.buttonTintList = ColorStateList(states, colors)
        button.setTextColor(c.textPrimary)
    }

    fun tintSwitch(sw: Switch, c: ThemeColors) {
        val states = arrayOf(
            intArrayOf(android.R.attr.state_checked),
            intArrayOf(-android.R.attr.state_checked)
        )
        sw.thumbTintList = ColorStateList(states, intArrayOf(c.accent, c.textMuted))
        sw.trackTintList = ColorStateList(states, intArrayOf(c.accentBorder, c.border))
        sw.setTextColor(c.textPrimary)
    }

    fun styleDialog(dialog: AlertDialog, c: ThemeColors) {
        dialog.window?.setBackgroundDrawable(
            UiHelpers.roundedBg(c.surface, UiHelpers.dp(dialog.context, 20).toFloat(), c.border, UiHelpers.dp(dialog.context, 1))
        )
        dialog.getButton(AlertDialog.BUTTON_POSITIVE)?.setTextColor(c.accent)
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE)?.setTextColor(c.textSecondary)
        dialog.getButton(AlertDialog.BUTTON_NEUTRAL)?.setTextColor(c.missedAccent)
    }

    fun styleStaticLabels(root: View, c: ThemeColors) {
        if (root is ViewGroup) {
            for (i in 0 until root.childCount) {
                styleStaticLabels(root.getChildAt(i), c)
            }
        } else if (root is TextView && root !is EditText && root !is CompoundButton) {
            if (!root.isClickable) {
                root.setTextColor(c.textSecondary)
            }
        }
    }

    fun progressDrawable(context: Context, c: ThemeColors = resolve(context)): Drawable {
        val radius = UiHelpers.dp(context, 6).toFloat()
        val bg = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = radius
            setColor(c.progressTrack)
        }
        val fg = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = radius
            setColor(c.accent)
        }
        val clip = ClipDrawable(fg, Gravity.START, ClipDrawable.HORIZONTAL)
        return LayerDrawable(arrayOf(bg, clip)).apply {
            setId(0, android.R.id.background)
            setId(1, android.R.id.progress)
        }
    }
}
