package ua.softstep.tracker.ui

import android.app.Activity
import android.content.Context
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
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(LocaleManager.wrapContext(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        LocaleManager.sync(this)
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
            text = I18n.tr(
                "HEALTH CONNECT · ПРИВАТНІСТЬ",
                "HEALTH CONNECT · PRIVACY",
                "HEALTH CONNECT · PRYWATNOŚĆ",
                "HEALTH CONNECT · DATENSCHUTZ",
                "HEALTH CONNECT · PRIVACIDAD",
                "HEALTH CONNECT · PRIVACIDADE"
            )
            textSize = 11f
            setTypeface(typeface, Typeface.BOLD)
            letterSpacing = 0.06f
            setTextColor(c.accent)
        })

        card.addView(TextView(this).apply {
            text = getString(ua.softstep.tracker.R.string.app_name)
            textSize = 22f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(c.textPrimary)
            setPadding(0, UiHelpers.dp(this@HealthPrivacyActivity, 4), 0, UiHelpers.dp(this@HealthPrivacyActivity, 12))
        })

        card.addView(TextView(this).apply {
            text = I18n.tr(
                "Додаток працює повністю офлайн і не має серверів, акаунтів чи реклами.\n\n" +
                    "Доступ до Health Connect використовується виключно на вашому пристрої для:\n" +
                    "• запису завершених тренувань (назва вправи, підходи, тривалість);\n" +
                    "• за вашим окремим бажанням — запису приблизних активних калорій;\n" +
                    "• читання вашої останньої ваги (лише для точнішого розрахунку калорій).\n\n" +
                    "Жодні дані нікуди не передаються і можуть бути відкликані в будь-який момент у налаштуваннях Health Connect.",
                "This app works fully offline with no servers, accounts, or ads.\n\n" +
                    "Health Connect access is used exclusively on your device to:\n" +
                    "• write completed workouts (exercise name, sets, duration);\n" +
                    "• optionally write estimated active calories;\n" +
                    "• read your latest body weight (only to estimate calories more accurately).\n\n" +
                    "No data is ever sent to third parties, and permissions can be revoked anytime in Health Connect settings.",
                "Aplikacja działa w pełni offline, bez serwerów, kont i reklam.\n\n" +
                    "Dostęp do Health Connect służy wyłącznie lokalnie na urządzeniu do:\n" +
                    "• zapisywania ukończonych treningów (nazwa, serie, czas trwania);\n" +
                    "• opcjonalnego zapisu szacowanych aktywnych kalorii;\n" +
                    "• odczytu ostatniej masy ciała (tylko do dokładniejszego wyliczania kalorii).\n\n" +
                    "Żadne dane nie są nigdzie wysyłane, a uprawnienia można cofnąć w dowolnym momencie w Health Connect.",
                "Diese App funktioniert komplett offline ohne Server, Konten oder Werbung.\n\n" +
                    "Der Zugriff auf Health Connect wird ausschließlich lokal auf deinem Gerät genutzt für:\n" +
                    "• Schreiben abgeschlossener Trainings (Übung, Sätze, Dauer);\n" +
                    "• optionales Schreiben geschätzter aktiver Kalorien;\n" +
                    "• Lesen deines letzten Körpergewichts (nur für genauere Kalorienschätzung).\n\n" +
                    "Keine Daten werden weitergegeben und Rechte können jederzeit in Health Connect widerrufen werden.",
                "Esta app funciona totalmente sin conexión, sin servidores, cuentas ni anuncios.\n\n" +
                    "El acceso a Health Connect se usa únicamente en tu dispositivo para:\n" +
                    "• guardar entrenamientos completados (ejercicio, series, duración);\n" +
                    "• guardar opcionalmente calorías activas estimadas;\n" +
                    "• leer tu último peso corporal (solo para calcular mejor las calorías).\n\n" +
                    "Ningún dato se envía a terceros y puedes revocar permisos en cualquier momento desde Health Connect.",
                "Este app funciona totalmente offline, sem servidores, contas ou anúncios.\n\n" +
                    "O acesso ao Health Connect é usado apenas no seu dispositivo para:\n" +
                    "• gravar treinos concluídos (exercício, séries, duração);\n" +
                    "• gravar opcionalmente calorias ativas estimadas;\n" +
                    "• ler seu peso corporal mais recente (apenas para estimar calorias com mais precisão).\n\n" +
                    "Nenhum dado é enviado a terceiros e você pode revogar permissões a qualquer momento no Health Connect."
            )
            textSize = 14f
            setTextColor(c.textSecondary)
            setLineSpacing(UiHelpers.dp(this@HealthPrivacyActivity, 3).toFloat(), 1f)
        })

        card.addView(TextView(this).apply {
            text = I18n.tr("Зрозуміло", "Got it", "Rozumiem", "Verstanden", "Entendido", "Entendi")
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
