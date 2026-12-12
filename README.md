# AI Coach / AI Тренер

> **EN:** Native offline-first Android workout tracker (pure **Kotlin**, zero cross-platform frameworks) with gentle progression, home screen widgets, Android Health Connect sync, and an optional built-in **Gemini AI Coach**. Available in **6 languages**: English, Українська, Polski, Deutsch, Español, Português.
>
> **UA:** Нативний офлайн Android-додаток на **Kotlin** для персональних тренувань із м’якою, контрольованою прогресією, віджетами, Health Connect та вбудованим ШІ-коучем Gemini. Доступний **6 мовами**: українська, англійська, польська, німецька, іспанська, португальська.

---

## Install on Android / Встановлення

1. Open **[Releases](../../releases)** and download **`ai-coach-release.apk`**.
2. Open the APK on your Android device (Android 8.0+) and allow installation from this source.
3. All data stays **100% locally on your device** — no accounts, no cloud servers, no ads. Internet is only used optionally if you connect your own free Gemini API key.

---

## Key Features (English)

- **6 Languages (v2.0+)**: Auto-follows your system language or switches manually inside **Settings → Appearance** (`Auto`, `Українська`, `English`, `Polski`, `Deutsch`, `Español`, `Português`) — UI, widgets, notifications, and AI Coach responses all adapt automatically.
- **Built-in AI Coach (Gemini API) + JSON Import/Export**:
  - Dedicated **AI Chat** center tab in the bottom navigation bar.
  - Connect your own free **Gemini API key** from Google AI Studio (stored locally only, never exported). Fast free-tier Flash model is auto-selected.
  - Understands your plan, added weights, session notes, and 14-day history — generates complete plans with 1-tap **Apply to app**, creates **daily AI summaries**, and gives **single-exercise tips**.
  - Works 100% offline without an API key, with a 1-tap **Copy AI prompt** for external chatbots + automatic markdown code fence cleanup.
- **Empty Start + Starter Templates (9) + First-Run Max Calibration**:
  - Build your schedule from scratch, pick from 9 exercise templates, or import JSON.
  - First execution can run a comfortable **max test** (manual input or built-in stopwatch) that counts for today and auto-calculates a gentle working target (e.g. 65%).
- **Gentle Controlled Progression & Recovery**:
  - Targets increase by your step (`+1 rep`, `+5 sec`) only after `N` consecutive successful sessions without rollback.
  - **Easy Day / Rollback** softens today's target with zero penalty; plus **Deload Recovery Week** (−25% for 7 days), **Move to tomorrow**, **Skip Day**, and **Multi-day Pause** (with reason, no red missed marks, muted reminders).
- **Full-Screen Workout Session**:
  - **Reverse pyramid sets** (e.g. `12–10–8`), automatic **rest timer** with per-exercise presets (`Off / 60s / 90s / 2m / 2.5m / 3m`) and quick adjustments (`−15s / +30s`), **sound-only cues** (10s, 3-2-1, finish — no voice), optional **added weight (kg)**, **session notes**, **keep screen on**, effort rating (`Easy / Good / Hard`), and **band vibration alerts**.
  - Timed exercises (`SECONDS`) include a large countdown timer that auto-completes the set at `00:00`.
- **Calendar, Charts & Personal Records (PR)**:
  - Monthly calendar with color-coded day statuses + daily drill-down.
  - Native progress charts (target per set & total volume), **Personal Records (PR)**, and **monthly summaries**.
- **2 Native Home Screen Widgets**:
  - **Today's Workouts** (progress bar, added weights, 1-tap launch into any exercise).
  - **Workout Week** (`Mon–Sun` visual strip with completed, easy, missed, and paused days).
- **Android Health Connect (Android 14+)** & **Folder Auto-Backup**:
  - Automatic workout sync (optional active calories by body weight) + full history sync.
  - Automatic JSON backup to a chosen local folder on your device.
- **Themes**: 4 theme modes (**Dark**, **AMOLED**, **Light**, **Auto**) and 6 accent palettes.

---

## Основні можливості (Українською)

- **6 мов інтерфейсу (v2.0+)**: автоматично підлаштовується під мову системи або перемикається вручну в **Налаштуваннях → Оформлення** (`Авто`, `Українська`, `English`, `Polski`, `Deutsch`, `Español`, `Português`) — інтерфейс, віджети, сповіщення та відповіді ШІ-тренера.
- **Вбудований ШІ-чат (Gemini API) + імпорт JSON**: власний безкоштовний API-ключ з Google AI Studio (зберігається локально), автовибір швидкої безкоштовної Flash-моделі, застосування згенерованого плану в 1 дотик, підсумок дня та поради ШІ по окремій вправі. Без ключа додаток працює повністю офлайн із кнопкою «Скопіювати промпт для ШІ».
- **М’яка прогресія без вигорання**: перший замір комфортного максимуму, підвищення норми лише після `N` успішних виконань поспіль, режими **Легкий день / Відкат**, **Deload-тиждень відновлення**, **Перенести на завтра**, **Пропустити день** та **Взяти паузу** на кілька днів із причиною.
- **Повноекранне тренування**: спадні підходи (піраміда), таймер відпочинку із запам’ятовуванням для кожної вправи, звукові сигнали таймера (без голосу), додаткова вага (кг), нотатки до тренування, зворотний таймер із автозарахуванням, вібро-сповіщення на фітнес-браслет.
- **Календар, графіки прогресу, рекорди (PR), 2 нативні віджети** («Сьогодні» + «Тиждень»), **Android Health Connect (Android 14+)**, **автобекап JSON у папку**, **4 теми та 6 акцентних кольорів**.

---

## Project Structure

```text
app/src/main/
├── AndroidManifest.xml
├── java/ua/softstep/tracker/
│   ├── ai/            # Gemini API client & local AI chat history
│   ├── model/         # Exercise models, templates & localized day/month helpers
│   ├── data/          # Local storage, gentle progression, JSON codec, SAF auto-backup
│   ├── health/        # Android Health Connect integration (Android 14+)
│   ├── notification/  # Local reminders & exact alarm scheduler
│   ├── widget/        # Native Today & Week home screen widgets
│   └── ui/            # Screens, dialogs, timers, charts, ThemeManager, LocaleManager
└── res/               # Layouts, vector icons, values / values-{uk,pl,de,es,pt}
```

## Build from Source

### Gradle / Android Studio
```bash
./gradlew assembleDebug assembleRelease
```

### Directly on Android in Termux
With `aapt2`, `kotlinc`, `javac`, `d8`, `zipalign`, `apksigner`, and `~/android-sdk/platforms/android-35/android.jar`:
```bash
./build.sh both
```
Signed APKs are written to `build/outputs/apk/ai-coach-release.apk` and `build/outputs/apk/ai-coach-debug.apk`.
