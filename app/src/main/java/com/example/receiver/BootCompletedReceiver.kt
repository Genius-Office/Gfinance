package com.example.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.domain.EntryReminderPreferences

/**
 * Re-schedules persisted AlarmManager entry reminders after a device reboot
 * or app package upgrade so reminders never silently stop firing.
 */
class BootCompletedReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action == Intent.ACTION_BOOT_COMPLETED ||
            action == Intent.ACTION_MY_PACKAGE_REPLACED ||
            action == "android.intent.action.QUICKBOOT_POWERON"
        ) {
            val prefs = EntryReminderPreferences(context.applicationContext)
            if (prefs.loadConfig().isEnabled) {
                prefs.scheduleReminder()
            }
        }
    }
}
