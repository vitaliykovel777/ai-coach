package ua.softstep.tracker.ui

import android.app.Activity
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.WindowInsets
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/**
 * Required by Android Health Connect to display permission usage rationale & privacy policy.
 */
class HealthPrivacyActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeManager.applyActivityTheme(this)
        super.onCreate(savedInstanceState)

        val c = ThemeManager.resolve(this)
        val pad = UiHelpers.dp(this, 22)

        val root = ScrollView(this).apply {
            setBackgroundColor(c.canvas)
            isFillViewport = true
            setOnApplyWindowInsetsListener { v, insets ->
                if (Build.VERSION.SDK_INT >= 30) {
                    val bars = insets.getInsets(WindowInsets.Type.systemBars())
                    v.setPadding(bars.left, bars.top, bars.right, bars.bottom)
                }
                insets
            }
        }

        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad, pad, pad)
        }

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = ThemeManager.cardBg(this@HealthPrivacyActivity, c)
            val cp = UiHelpers.dp(this@HealthPrivacyActivity, 20)
            setPadding(cp, cp, cp, cp)
        }

        card.addView(TextView(this).apply {
            text = "HEALTH CONNECT · ПРИВАТНІСТЬ"
            textSize = 11f
            setTypeface(typeface, Typeface.BOLD)
            letterSpacing = 0.06f
            setTextColor(c.accent)
        })

        card.addView(TextView(this).apply {
            text = "AI Тренер (AI Coach)"
            textSize = 22f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(c.textPrimary)
            setPadding(0, UiHelpers.dp(this@HealthPrivacyActivity, 4), 0, UiHelpers.dp(this@HealthPrivacyActivity, 12))
        })

        card.addView(TextView(this).apply {
            text = "Додаток працює повністю офлайн і не має серверів, акаунтів чи реклами.\n\n" +
                "Доступ до Health Connect використовується виключно на вашому пристрої для:\n" +
                "• запису завершених тренувань (назва вправи, підходи, тривалість);\n" +
                "• за вашим окремим бажанням — запису приблизних активних калорій;\n" +
                "• читання вашої останньої ваги (лише для точнішого розрахунку калорій).\n\n" +
                "Жодні дані нікуди не передаються і можуть бути відкликані в будь-який момент у налаштуваннях Health Connect."
            textSize = 14f
            setTextColor(c.textSecondary)
            setLineSpacing(UiHelpers.dp(this@HealthPrivacyActivity, 3).toFloat(), 1f)
        })

        card.addView(TextView(this).apply {
            text = "Зрозуміло"
            textSize = 14f
            setTypeface(typeface, Typeface.BOLD)
            gravity = Gravity.CENTER
            background = ThemeManager.pillPrimaryBg(this@HealthPrivacyActivity, c)
            setTextColor(c.onAccent)
            setPadding(0, UiHelpers.dp(this@HealthPrivacyActivity, 12), 0, UiHelpers.dp(this@HealthPrivacyActivity, 12))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = UiHelpers.dp(this@HealthPrivacyActivity, 20)
            }
            setOnClickListener { finish() }
        })

        content.addView(card)
        root.addView(content)
        setContentView(root)
    }
}
