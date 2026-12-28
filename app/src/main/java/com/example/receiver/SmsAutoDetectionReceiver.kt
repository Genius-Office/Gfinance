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
import com.example.domain.SmsSensorPreferences
import com.example.domain.SmsTransactionParser
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class SmsAutoDetectionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return

        val prefs = SmsSensorPreferences(context)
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

        if (detectionResult.isMatched) {
            val pendingResult = goAsync()
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    val database = AppDatabase.getDatabase(context)
                    val accounts = database.accountDao().getAllAccountsList()

                    // Match account: either user configured default or auto-match from sender name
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

                    val tx = TransactionEntity(
                        title = detectionResult.cleanTitle,
                        amount = detectionResult.amount,
                        currency = finalCurrency,
                        type = detectionResult.type,
                        category = detectionResult.category,
                        subcategory = if (detectionResult.counterpartyName.isNotBlank()) detectionResult.counterpartyName else "SMS Feed",
                        dateMillis = detectionResult.dateMillis,
                        notes = "Auto-detected from SMS: $sender. Ref: ${detectionResult.referenceCode}".trim(),
                        rawSharedText = fullBody,
                        isAutoParsed = true, // Crucial AUTO marker
                        fromAccountId = if (detectionResult.type == "EXPENSE") targetAccount?.id else null,
                        toAccountId = if (detectionResult.type == "INCOME") targetAccount?.id else null
                    )

                    database.transactionDao().insertTransaction(tx)

                    // Update account balance
                    if (targetAccount != null) {
                        val newBal = if (detectionResult.type == "EXPENSE") {
                            targetAccount.currentBalance - detectionResult.amount
                        } else {
                            targetAccount.currentBalance + detectionResult.amount
                        }
                        database.accountDao().updateBalance(targetAccount.id, newBal)
                    }

                    // Post system notification if enabled
                    if (config.notifyOnDetection) {
                        showNotification(context, detectionResult, tx.id)
                    }
                } catch (e: Exception) {
                    e.printStackTrace()
                } finally {
                    pendingResult.finish()
                }
            }
        }
    }

    private fun showNotification(context: Context, result: com.example.domain.SmsDetectionResult, txId: Long) {
        try {
            val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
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

            val launchIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra("OPEN_SCREEN", "transactions")
                putExtra("HIGHLIGHT_TX_ID", txId)
            }

            val pendingIntent = PendingIntent.getActivity(
                context,
                txId.toInt(),
                launchIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val formattedAmount = CurrencyService.formatDisplayAmount(result.amount, result.currency)
            val actionWord = if (result.type == "INCOME") "Received" else "Spent"

            val notification = NotificationCompat.Builder(context, channelId)
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentTitle("⚡ Auto Entry: $actionWord $formattedAmount")
                .setContentText("${result.cleanTitle} (${result.category}) — Tap to review or correct")
                .setStyle(NotificationCompat.BigTextStyle().bigText(
                    "Recorded $actionWord of $formattedAmount to ${result.counterpartyName.ifBlank { result.senderAddress }}.\nCategory: ${result.category}\nTap to correct or add details."
                ))
                .setContentIntent(pendingIntent)
                .setAutoCancel(true)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .build()

            notificationManager.notify(txId.toInt().coerceAtLeast(1001), notification)
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }
}
