package com.example.receiver

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.R
import com.example.domain.EntryReminderPreferences
import com.example.ui.QuickEntryActivity

/**
 * BroadcastReceiver triggered by AlarmManager to remind the user to record/fill their financial entries.
 */
class EntryReminderReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val prefs = EntryReminderPreferences(context)
        val config = prefs.loadConfig()

        // If reminder is disabled, do not fire notification
        if (!config.isEnabled) return

        // If user already logged entries today and "remind only if no entries today" is active,
        // we can still remind or notify unless they turned on that filter.
        if (config.remindOnlyIfNoEntriesToday && prefs.hasEntriesLoggedToday()) {
            return
        }

        sendReminderNotification(context, config.customMessage)

        // Reschedule next occurrence (e.g. next day)
        prefs.scheduleReminder()
    }

    private fun sendReminderNotification(context: Context, customMessage: String) {
        val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channelId = "daily_entry_reminders_channel"

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                channelId,
                "Daily Entry Reminders",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Reminds you to record and track your daily transactions and financial entries"
                enableVibration(true)
                setShowBadge(true)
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

        val messageText = customMessage.ifBlank {
            "Don't forget to log your income and expenses for today to keep your finances and budget accurate!"
        }

        val notification = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("📝 Time to Log Your Daily Entries!")
            .setContentText(messageText)
            .setStyle(NotificationCompat.BigTextStyle().bigText(
                "$messageText\n\nTap below to quickly record any cash, card, bank, or mobile money transactions."
            ))
            .setContentIntent(mainPendingIntent)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .addAction(
                R.mipmap.ic_launcher,
                "⚡ Quick Entry",
                quickPendingIntent
            )
            .addAction(
                R.mipmap.ic_launcher,
                "Open App",
                mainPendingIntent
            )
            .build()

        notificationManager.notify(7001, notification)
    }
}
