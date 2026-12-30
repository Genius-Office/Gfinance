package com.example.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.UserManager
import android.util.Log
import com.example.domain.BackupFrequency
import com.example.domain.EntryReminderPreferences
import com.example.domain.backup.BackupSyncScheduler

/**
 * Re-schedules persisted AlarmManager entry reminders and automatic periodic backups
 * after a device reboot or app package upgrade so background schedules never silently stop.
 */
class BootCompletedReceiver : BroadcastReceiver() {

    companion object {
        private const val TAG = "BootCompletedReceiver"
        private const val BACKUP_PREFS_NAME = "unified_backup_system_prefs"
    }

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED &&
            action != Intent.ACTION_MY_PACKAGE_REPLACED &&
            action != "android.intent.action.QUICKBOOT_POWERON"
        ) {
            return
        }

        val appContext = context.applicationContext ?: context

        // Guard against Direct Boot (credential-encrypted storage unavailable before user unlock)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            val userManager = appContext.getSystemService(Context.USER_SERVICE) as? UserManager
            if (userManager != null && !userManager.isUserUnlocked) {
                Log.i(TAG, "User storage still locked (Direct Boot); deferring boot rescheduling.")
                return
            }
        }

        try {
            val prefs = EntryReminderPreferences(appContext)
            if (prefs.loadConfig().isEnabled) {
                prefs.scheduleReminder()
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to reschedule entry reminder on boot: ${e.localizedMessage}")
        }

        try {
            val backupPrefs = appContext.getSharedPreferences(BACKUP_PREFS_NAME, Context.MODE_PRIVATE)
            val autoBackupEnabled = backupPrefs.getBoolean("backup_auto_enabled", true)
            if (autoBackupEnabled) {
                val freqStr = backupPrefs.getString("backup_auto_frequency", BackupFrequency.DAILY.name)
                    ?: BackupFrequency.DAILY.name
                val frequency = try {
                    BackupFrequency.valueOf(freqStr)
                } catch (_: Exception) {
                    BackupFrequency.DAILY
                }
                BackupSyncScheduler.schedulePeriodicBackup(appContext, frequency)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to reschedule periodic backup on boot: ${e.localizedMessage}")
        }
    }
}
