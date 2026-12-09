package ua.softstep.tracker.health

import android.app.Activity
import android.content.Context
import android.os.Build
import ua.softstep.tracker.model.AppData
import ua.softstep.tracker.model.DailyExerciseEntry
import ua.softstep.tracker.model.Exercise
import java.time.LocalDate

object HealthConnectSync {
    private const val PREFS_NAME = "softstep_hc_prefs"
    private const val KEY_ENABLED = "hc_enabled"
    private const val KEY_INCLUDE_CALORIES = "hc_include_calories"
    private const val KEY_WEIGHT_KG = "hc_weight_kg"
    private const val KEY_LAST_SYNC = "hc_last_sync"
    private const val KEY_WEIGHT_FROM_HC = "hc_weight_from_hc"
    private const val KEY_HISTORY_PROMPTED = "hc_history_prompted"

    fun isSupported(): Boolean = Build.VERSION.SDK_INT >= 34

    fun isEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_ENABLED, false)

    fun setEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_ENABLED, enabled)
            .apply()
    }

    fun isIncludeCalories(context: Context): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_INCLUDE_CALORIES, false)

    fun setIncludeCalories(context: Context, include: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_INCLUDE_CALORIES, include)
            .apply()
    }

    fun getWeightKg(context: Context): Float =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getFloat(KEY_WEIGHT_KG, 75f)

    fun setWeightKg(context: Context, kg: Float, fromHealthConnect: Boolean = false) {
        val safe = kg.coerceIn(30f, 250f)
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putFloat(KEY_WEIGHT_KG, safe)
            .putBoolean(KEY_WEIGHT_FROM_HC, fromHealthConnect)
            .apply()
    }

    fun isWeightFromHealthConnect(context: Context): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_WEIGHT_FROM_HC, false)

    fun getLastSyncInfo(context: Context): String =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_LAST_SYNC, "") ?: ""

    internal fun setLastSyncInfo(context: Context, info: String) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_LAST_SYNC, info)
            .apply()
    }

    fun hasPromptedHistorySync(context: Context): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_HISTORY_PROMPTED, false)

    fun setPromptedHistorySync(context: Context, prompted: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_HISTORY_PROMPTED, prompted)
            .apply()
    }

    fun countCompletedHistoryEntries(data: AppData): Int {
        var total = 0
        for (record in data.history.values) {
            total += record.entries.values.count { it.isCompleted }
        }
        return total
    }

    fun syncAllHistory(
        context: Context,
        data: AppData,
        onFinished: (syncedExercises: Int, errorMessage: String?) -> Unit
    ) {
        if (!isSupported()) {
            onFinished(0, "Health Connect доступний на Android 14+")
            return
        }
        HealthConnectApi34Helper.syncAllHistory(context.applicationContext, data, onFinished)
    }

    fun hasExerciseWritePermission(context: Context): Boolean {
        if (!isSupported()) return false
        return HealthConnectApi34Helper.hasExerciseWritePermission(context)
    }

    fun hasCaloriesWritePermission(context: Context): Boolean {
        if (!isSupported()) return false
        return HealthConnectApi34Helper.hasCaloriesWritePermission(context)
    }

    fun hasWeightReadPermission(context: Context): Boolean {
        if (!isSupported()) return false
        return HealthConnectApi34Helper.hasWeightReadPermission(context)
    }

    fun requestPermissions(activity: Activity, requestCode: Int) {
        if (!isSupported()) return
        HealthConnectApi34Helper.requestPermissions(activity, requestCode)
    }

    fun openHealthConnectSettings(activity: Activity) {
        if (!isSupported()) return
        HealthConnectApi34Helper.openHealthConnectSettings(activity)
    }

    fun refreshWeightFromHealthConnect(context: Context, onUpdated: ((Float?) -> Unit)? = null) {
        if (!isSupported()) {
            onUpdated?.invoke(null)
            return
        }
        HealthConnectApi34Helper.refreshWeightFromHealthConnect(context, onUpdated)
    }

    fun syncCompletedExercise(
        context: Context,
        exercise: Exercise,
        entry: DailyExerciseEntry,
        date: LocalDate
    ) {
        if (!isSupported() || !isEnabled(context)) return
        if (!entry.isCompleted) return
        HealthConnectApi34Helper.syncCompletedExercise(context.applicationContext, exercise, entry, date)
    }

    fun deleteSyncedExercise(
        context: Context,
        exerciseId: String,
        date: LocalDate
    ) {
        if (!isSupported() || !isEnabled(context)) return
        HealthConnectApi34Helper.deleteSyncedExercise(context.applicationContext, exerciseId, date)
    }
}
