package ua.softstep.tracker.notification

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import ua.softstep.tracker.widget.TodayWidgetProvider

class BootAndDateReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            Intent.ACTION_DATE_CHANGED,
            ReminderScheduler.ACTION_MIDNIGHT_WIDGET_REFRESH -> {
                ReminderScheduler.rescheduleAll(context)
                TodayWidgetProvider.requestUpdate(context)
            }
        }
    }
}
