package com.example.receiver

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.data.local.AppDatabase
import com.example.domain.EntryReminderConfig
import com.example.domain.EntryReminderPreferences
import com.example.domain.LanguageService
import com.example.domain.ReminderFrequency
import com.example.ui.QuickEntryActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import java.util.Calendar

/**
 * BroadcastReceiver triggered by AlarmManager to remind the user to record/fill their financial entries.
 * Uses goAsync() + Dispatchers.IO to avoid main-thread DB ANRs, honors weekend and sound/vibration
 * preferences, and ALWAYS reschedules the next occurrence when enabled.
 */
class EntryReminderReceiver : BroadcastReceiver() {

    companion object {
        private const val REQUEST_CODE_REMINDER = 1001
        private const val BROADCAST_TIMEOUT_MS = 8_000L
        private const val EARLY_FIRE_GUARD_OFFSET_MS = 60_000L
        private const val DEFAULT_LEGACY_REMINDER_MESSAGE = "Don't forget to log your daily financial transactions!"
    }

    override fun onReceive(context: Context, intent: Intent?) {
        val pendingResult = goAsync()
        val appContext = context.applicationContext ?: context
        LanguageService.initialize(appContext)
        val isTestReminder = intent?.getBooleanExtra(
            EntryReminderPreferences.EXTRA_IS_TEST_REMINDER,
            false
        ) == true

        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            val prefs = EntryReminderPreferences(appContext)
            var loadedConfig: EntryReminderConfig? = null
            var shouldReschedule = false
            try {
                withTimeout(BROADCAST_TIMEOUT_MS) {
                    val config = prefs.loadConfig()
                    loadedConfig = config

                    // If reminder is disabled (and not a manual test), do not notify or reschedule
                    if (!config.isEnabled && !isTestReminder) {
                        return@withTimeout
                    }

                    // Never reschedule from a manual instant test reminder
                    shouldReschedule = config.isEnabled && !isTestReminder

                    // Honor weekend reminder toggle & WEEKDAYS frequency (unless manual test or WEEKLY Sunday)
                    if (!isTestReminder && config.frequency != ReminderFrequency.WEEKLY) {
                        val dayOfWeek = Calendar.getInstance().get(Calendar.DAY_OF_WEEK)
                        val isWeekend = dayOfWeek == Calendar.SATURDAY || dayOfWeek == Calendar.SUNDAY
                        if (isWeekend && (!config.enableWeekendReminders || config.frequency == ReminderFrequency.WEEKDAYS)) {
                            return@withTimeout
                        }
                    }

                    // Honor "remind only if no entries logged today" without blocking the main thread
                    if (!isTestReminder && config.remindOnlyIfNoEntriesToday) {
                        val startOfToday = Calendar.getInstance().apply {
                            set(Calendar.HOUR_OF_DAY, 0)
                            set(Calendar.MINUTE, 0)
                            set(Calendar.SECOND, 0)
                            set(Calendar.MILLISECOND, 0)
                        }.timeInMillis

                        val db = AppDatabase.getDatabase(appContext)
                        val hasEntriesToday = db.transactionDao().hasTransactionSince(startOfToday)
                        if (hasEntriesToday) {
                            return@withTimeout
                        }
                    }

                    sendReminderNotification(appContext, config)
                }
            } catch (e: Exception) {
                e.printStackTrace()
            } finally {
                // ALWAYS reschedule the next reminder when enabled (unless this was a test reminder)
                if (shouldReschedule) {
                    try {
                        val config = loadedConfig ?: prefs.loadConfig()
                        rescheduleNextReminder(appContext, prefs, config)
                    } catch (e: Exception) {
                        e.printStackTrace()
                    }
                }
                pendingResult.finish()
            }
        }
    }

    private fun rescheduleNextReminder(
        context: Context,
        prefs: EntryReminderPreferences,
        config: EntryReminderConfig
    ) {
        if (!config.isEnabled) {
            prefs.cancelReminder()
            return
        }
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val intent = Intent(context, EntryReminderReceiver::class.java)
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            REQUEST_CODE_REMINDER,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        // Advance reference clock by +60s to prevent early-fire double triggers
        val triggerAtMillis = prefs.computeNextTriggerMillis(
            config = config,
            nowMillis = System.currentTimeMillis() + EARLY_FIRE_GUARD_OFFSET_MS
        )
        try {
            alarmManager.setAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP,
                triggerAtMillis,
                pendingIntent
            )
        } catch (_: Exception) {
            try {
                alarmManager.set(
                    AlarmManager.RTC_WAKEUP,
                    triggerAtMillis,
                    pendingIntent
                )
            } catch (_: Exception) {}
        }
    }

    private fun sendReminderNotification(context: Context, config: EntryReminderConfig) {
        LanguageService.initialize(context)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        val notificationManager =
            context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return

        val playAlert = config.playSoundAndVibrate
        val channelId = if (playAlert) {
            "daily_entry_reminders_channel_alert"
        } else {
            "daily_entry_reminders_channel_silent"
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = if (playAlert) {
                NotificationChannel(
                    channelId,
                    LanguageService.getLocalizedString(context, R.string.notif_reminder_channel_name),
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = LanguageService.getLocalizedString(context, R.string.notif_reminder_channel_desc)
                    enableVibration(true)
                    setShowBadge(true)
                }
            } else {
                NotificationChannel(
                    channelId,
                    LanguageService.getLocalizedString(context, R.string.notif_reminder_silent_name),
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = LanguageService.getLocalizedString(context, R.string.notif_reminder_silent_desc)
                    enableVibration(false)
                    setSound(null, null)
                    setShowBadge(true)
                }
            }
            notificationManager.createNotificationChannel(channel)
        }

        // Action 1: Open Main App directly to Add Entry
        val mainAppIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra("OPEN_SCREEN", "quick_add")
        }
        val mainPendingIntent = PendingIntent.getActivity(
            context,
            2001,
            mainAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        // Action 2: Quick Floating Dialog Entry
        val quickEntryIntent = Intent(context, QuickEntryActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val quickPendingIntent = PendingIntent.getActivity(
            context,
            2002,
            quickEntryIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val messageText = if (config.customMessage.isBlank() || config.customMessage == DEFAULT_LEGACY_REMINDER_MESSAGE) {
            LanguageService.getLocalizedString(context, R.string.notif_reminder_default_body)
        } else {
            config.customMessage
        }

        val builder = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_stat_gfinance)
            .setContentTitle(LanguageService.getLocalizedString(context, R.string.notif_reminder_title))
            .setContentText(messageText)
            .setStyle(
                NotificationCompat.BigTextStyle().bigText(
                    LanguageService.getLocalizedString(context, R.string.notif_reminder_big_text, messageText)
                )
            )
            .setContentIntent(mainPendingIntent)
            .setAutoCancel(true)
            .setPriority(
                if (playAlert) NotificationCompat.PRIORITY_HIGH else NotificationCompat.PRIORITY_LOW
            )
            .addAction(
                R.drawable.ic_stat_gfinance,
                LanguageService.getLocalizedString(context, R.string.qe_title),
                quickPendingIntent
            )
            .addAction(
                R.drawable.ic_stat_gfinance,
                LanguageService.getLocalizedString(context, R.string.notif_action_open_app),
                mainPendingIntent
            )

        if (!playAlert) {
            builder.setSilent(true)
            builder.setSound(null)
            builder.setVibrate(null)
        }

        notificationManager.notify(7001, builder.build())
    }
}
