package com.example.receiver

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Telephony
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.R
import com.example.data.local.AppDatabase
import com.example.data.local.TransactionEntity
import com.example.domain.CurrencyService
import com.example.domain.SmsDetectionResult
import com.example.domain.SmsSensorPreferences
import com.example.domain.SmsTransactionParser
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlin.math.abs

class SmsAutoDetectionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return

        val appContext = context.applicationContext
        CurrencyService.initialize(appContext)

        val prefs = SmsSensorPreferences(appContext)
        val config = prefs.loadConfig()
        if (!config.isEnabled) return

        val messages = Telephony.Sms.Intents.getMessagesFromIntent(intent) ?: return
        if (messages.isEmpty()) return

        val fullBodyBuilder = StringBuilder()
        var sender = ""

        for (sms in messages) {
            fullBodyBuilder.append(sms.displayMessageBody ?: "")
            if (sender.isBlank()) {
                sender = sms.displayOriginatingAddress ?: ""
            }
        }

        val fullBody = fullBodyBuilder.toString()
        if (fullBody.isBlank()) return

        val baseCurrency = CurrencyService.baseCurrency.value
        val detectionResult = SmsTransactionParser.parseSms(
            senderAddress = sender,
            smsBody = fullBody,
            config = config,
            fallbackCurrency = baseCurrency
        )

        if (!detectionResult.isMatched) return

        // If directAutoAdd is disabled, do NOT write to DB directly — fire a Review & Save notification
        if (!config.directAutoAdd) {
            showReviewNotification(appContext, detectionResult, fullBody)
            return
        }

        val pendingResult = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val database = AppDatabase.getDatabase(appContext)
                val accounts = database.accountDao().getAllAccountsList()

                // Match account: either auto-match from sender name or user configured default
                var targetAccount = if (config.autoMatchSenderToAccount) {
                    accounts.find { acc ->
                        val accNameLower = acc.name.lowercase()
                        val senderLower = sender.lowercase()
                        accNameLower.contains(senderLower) || senderLower.contains(accNameLower)
                    }
                } else null

                if (targetAccount == null && config.defaultAccountId > 0) {
                    targetAccount = accounts.find { it.id == config.defaultAccountId }
                }
                if (targetAccount == null) {
                    targetAccount = accounts.firstOrNull()
                }

                val finalCurrency = targetAccount?.currency ?: detectionResult.currency
                val convertedAmount = if (targetAccount != null &&
                    !detectionResult.currency.equals(targetAccount.currency, ignoreCase = true)
                ) {
                    CurrencyService.convert(
                        detectionResult.amount,
                        detectionResult.currency,
                        targetAccount.currency
                    )
                } else {
                    detectionResult.amount
                }

                val conversionNote = if (!detectionResult.currency.equals(finalCurrency, ignoreCase = true)) {
                    " (Converted from ${CurrencyService.format(detectionResult.amount, detectionResult.currency)})"
                } else {
                    ""
                }

                val tx = TransactionEntity(
                    title = detectionResult.cleanTitle,
                    amount = convertedAmount,
                    currency = finalCurrency,
                    type = detectionResult.type,
                    category = detectionResult.category,
                    subcategory = if (detectionResult.counterpartyName.isNotBlank()) detectionResult.counterpartyName else "SMS Feed",
                    dateMillis = detectionResult.dateMillis,
                    notes = "Auto-detected from SMS: $sender. Ref: ${detectionResult.referenceCode}$conversionNote".trim(),
                    rawSharedText = fullBody,
                    isAutoParsed = true,
                    fromAccountId = if (detectionResult.type == "EXPENSE") targetAccount?.id else null,
                    toAccountId = if (detectionResult.type == "INCOME") targetAccount?.id else null
                )

                val insertedId = database.transactionDao().insertTransaction(tx)

                // Update account balance using converted amount in account currency
                if (targetAccount != null) {
                    val newBal = if (detectionResult.type == "EXPENSE") {
                        targetAccount.currentBalance - convertedAmount
                    } else {
                        targetAccount.currentBalance + convertedAmount
                    }
                    database.accountDao().updateBalance(targetAccount.id, newBal)
                }

                // Post system notification if enabled using the real insertedId
                if (config.notifyOnDetection) {
                    showNotification(appContext, detectionResult, insertedId, convertedAmount, finalCurrency)
                }
            } catch (e: Exception) {
                e.printStackTrace()
            } finally {
                pendingResult.finish()
            }
        }
    }

    private fun ensureChannel(notificationManager: NotificationManager): String {
        val channelId = "gfinance_auto_sms_feed"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                channelId,
                "GFinance Auto SMS Entries",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Notifications when financial transactions are automatically detected from SMS"
                enableVibration(true)
            }
            notificationManager.createNotificationChannel(channel)
        }
        return channelId
    }

    private fun showReviewNotification(
        context: Context,
        result: SmsDetectionResult,
        rawSmsBody: String
    ) {
        try {
            val notificationManager =
                context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            val channelId = ensureChannel(notificationManager)

            val notificationId = 2001 + (abs(rawSmsBody.hashCode()) % 500)

            // Carry raw SMS text via standard ACTION_SEND + EXTRA_TEXT so MainActivity opens AutoParseDialog
            val reviewIntent = Intent(context, MainActivity::class.java).apply {
                action = Intent.ACTION_SEND
                type = "text/plain"
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(Intent.EXTRA_TEXT, rawSmsBody)
                putExtra("SMS_REVIEW_RAW_TEXT", rawSmsBody)
                putExtra("OPEN_SCREEN", "auto_parse")
            }

            val reviewPendingIntent = PendingIntent.getActivity(
                context,
                notificationId,
                reviewIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val formattedAmount = CurrencyService.format(result.amount, result.currency)
            val actionWord = if (result.type == "INCOME") "Received" else "Spent"

            val notification = NotificationCompat.Builder(context, channelId)
                .setSmallIcon(R.drawable.ic_stat_gfinance)
                .setContentTitle("SMS Transaction Detected: $actionWord $formattedAmount")
                .setContentText("${result.cleanTitle} (${result.category}) — Tap to Review & Save")
                .setStyle(
                    NotificationCompat.BigTextStyle().bigText(
                        "Detected $actionWord of $formattedAmount (${result.counterpartyName.ifBlank { result.senderAddress }}).\nCategory: ${result.category}\nTap 'Review & Save' to verify before adding to your ledger."
                    )
                )
                .setContentIntent(reviewPendingIntent)
                .addAction(
                    R.drawable.ic_stat_gfinance,
                    "Review & Save",
                    reviewPendingIntent
                )
                .setAutoCancel(true)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .build()

            notificationManager.notify(notificationId, notification)
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun showNotification(
        context: Context,
        result: SmsDetectionResult,
        insertedId: Long,
        displayAmount: Double = result.amount,
        displayCurrency: String = result.currency
    ) {
        try {
            val notificationManager =
                context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            val channelId = ensureChannel(notificationManager)

            val notificationId = (1001L + (abs(insertedId) % 500L)).toInt()

            val launchIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra("OPEN_SCREEN", "transactions")
                putExtra("HIGHLIGHT_TX_ID", insertedId)
            }

            val pendingIntent = PendingIntent.getActivity(
                context,
                notificationId,
                launchIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val formattedAmount = CurrencyService.format(displayAmount, displayCurrency)
            val actionWord = if (result.type == "INCOME") "Received" else "Spent"

            val notification = NotificationCompat.Builder(context, channelId)
                .setSmallIcon(R.drawable.ic_stat_gfinance)
                .setContentTitle("Auto Entry: $actionWord $formattedAmount")
                .setContentText("${result.cleanTitle} (${result.category}) — Tap to review or correct")
                .setStyle(
                    NotificationCompat.BigTextStyle().bigText(
                        "Recorded $actionWord of $formattedAmount to ${result.counterpartyName.ifBlank { result.senderAddress }}.\nCategory: ${result.category}\nTap to correct or add details."
                    )
                )
                .setContentIntent(pendingIntent)
                .setAutoCancel(true)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .build()

            notificationManager.notify(notificationId, notification)
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }
}
