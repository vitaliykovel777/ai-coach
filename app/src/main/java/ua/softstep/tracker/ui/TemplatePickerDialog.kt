package ua.softstep.tracker.ui

import android.app.AlertDialog
import android.content.Context
import android.graphics.Typeface
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import ua.softstep.tracker.model.DayNamesUa
import ua.softstep.tracker.model.DefaultPlan
import ua.softstep.tracker.model.Exercise

class TemplatePickerDialog(
    private val context: Context,
    private val onSelectTemplate: (Exercise) -> Unit
) {
    fun show() {
        val c = ThemeManager.resolve(context)
        val templates = DefaultPlan.createExercises()

        val scroll = ScrollView(context)
        val list = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            val pad = UiHelpers.dp(context, 16)
            setPadding(pad, UiHelpers.dp(context, 10), pad, pad)
        }

        list.addView(TextView(context).apply {
            text = "Оберіть шаблон — ви зможете одразу налаштувати дні, час і режим першого заміру максимуму."
            textSize = 12f
            setTextColor(c.textSecondary)
            setPadding(0, 0, 0, UiHelpers.dp(context, 12))
        })

        var dialogRef: AlertDialog? = null

        for (tpl in templates) {
            val item = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                background = ThemeManager.pillOutlineBg(context, c)
                val p = UiHelpers.dp(context, 12)
                setPadding(p, p, p, p)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    bottomMargin = UiHelpers.dp(context, 8)
                }

                addView(TextView(context).apply {
                    text = tpl.name
                    textSize = 14f
                    setTypeface(typeface, Typeface.BOLD)
                    setTextColor(c.textPrimary)
                })

                if (tpl.note.isNotBlank()) {
                    addView(TextView(context).apply {
                        text = tpl.note
                        textSize = 11f
                        setTextColor(c.textSecondary)
                        setPadding(0, UiHelpers.dp(context, 2), 0, 0)
                    })
                }

                val meta = "${tpl.type.labelUa} · ${tpl.sets} підх. · Реком.: ${DayNamesUa.formatDaysCompact(tpl.days, tpl.optionalDays)}"
                addView(TextView(context).apply {
                    text = meta
                    textSize = 11f
                    setTextColor(c.accent)
                    setPadding(0, UiHelpers.dp(context, 4), 0, 0)
                })

                setOnClickListener {
                    dialogRef?.dismiss()
                    // Default to first-execution calibration so user measures their own max
                    onSelectTemplate(tpl.copy(needsCalibration = true, directStartValue = null))
                }
            }
            list.addView(item)
        }

        scroll.addView(list)

        val dialog = AlertDialog.Builder(context)
            .setTitle("Бібліотека шаблонів (${templates.size})")
            .setView(scroll)
            .setNegativeButton("Закрити", null)
            .create()
        dialogRef = dialog
        dialog.setOnShowListener { ThemeManager.styleDialog(dialog, c) }
        dialog.show()
    }
}
