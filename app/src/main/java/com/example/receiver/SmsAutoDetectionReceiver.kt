package com.example.receiver

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.provider.Telephony
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.room.withTransaction
import com.example.MainActivity
import com.example.R
import com.example.data.local.AccountEntity
import com.example.data.local.AppDatabase
import com.example.data.local.CustomCategoryEntity
import com.example.data.local.GoalTrendEntity
import com.example.data.local.TransactionEntity
import com.example.domain.CategoryRegistry
import com.example.domain.CurrencyService
import com.example.domain.LanguageService
import com.example.domain.PendingSmsReview
import com.example.domain.SmsCategoryCatalog
import com.example.domain.SmsDetectionResult
import com.example.domain.SmsOwnAccount
import com.example.domain.SmsParseAction
import com.example.domain.SmsRecentTransaction
import com.example.domain.SmsSensorPreferences
import com.example.domain.SmsTransactionParser
import com.example.domain.TransactionFeeHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeout
import java.util.Locale
import kotlin.math.abs

class SmsAutoDetectionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return

        val messages = Telephony.Sms.Intents.getMessagesFromIntent(intent) ?: return
        if (messages.isEmpty()) return

        val fullBodyBuilder = StringBuilder()
        var sender = ""
        var receivedAtMillis = 0L

        for (sms in messages) {
            fullBodyBuilder.append(sms.displayMessageBody ?: "")
            if (sender.isBlank()) {
                sender = sms.displayOriginatingAddress ?: ""
            }
            if (receivedAtMillis == 0L && sms.timestampMillis > 0L) {
                receivedAtMillis = sms.timestampMillis
            }
        }
        if (receivedAtMillis <= 0L) receivedAtMillis = System.currentTimeMillis()

        val fullBody = fullBodyBuilder.toString()
        if (fullBody.isBlank()) return

        val appContext = context.applicationContext ?: context
        val pendingResult = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                withTimeout(BROADCAST_TIMEOUT_MS) {
                    smsProcessingMutex.withLock {
                        CurrencyService.initialize(appContext)
                        LanguageService.initialize(appContext)
                        val prefs = SmsSensorPreferences(appContext)
                        val config = prefs.loadConfig()
                        if (!config.isEnabled) return@withLock

                        val database = AppDatabase.getDatabase(appContext)
                        val accounts = database.accountDao().getAllAccountsList()
                        val customCategories = database.customCategoryDao().getAllCategoriesList()
                        val now = System.currentTimeMillis()
                        val since72h = now - 72L * 60L * 60L * 1000L
                        val recentDbTxs = database.transactionDao().getTransactionsSince(since72h)
                        val pendingReviews = prefs.loadPendingReviews()

                        val ownAccounts = accounts.map { it.toSmsOwnAccount() }
                        val categoryCatalog = buildCategoryCatalog(customCategories)
                        val recentTransactions = buildRecentTransactions(recentDbTxs, pendingReviews)

                        val baseCurrency = CurrencyService.baseCurrency.value
                        val tariffSchedules = com.example.domain.TransferTariffPreferences(appContext).loadSchedules()
                        val detectionResult = SmsTransactionParser.parseSms(
                            senderAddress = sender,
                            smsBody = fullBody,
                            config = config,
                            fallbackCurrency = baseCurrency,
                            ownAccounts = ownAccounts,
                            recentTransactions = recentTransactions,
                            categoryCatalog = categoryCatalog,
                            receivedAtMillis = receivedAtMillis,
                            tariffSchedules = tariffSchedules
                        )

                        if (!detectionResult.isMatched || detectionResult.action == SmsParseAction.IGNORE) {
                            return@withLock
                        }

                        // Review Mode (or Unknown SMS format): do NOT write to ledger directly — store pending review & notify user
                        if (!config.directAutoAdd || detectionResult.isUnknownFormatForReview) {
                            val reviewId = if (detectionResult.action == SmsParseAction.MERGE && detectionResult.mergeWithId != null && detectionResult.mergeWithId < 0L) {
                                detectionResult.mergeWithId
                            } else {
                                -abs(now * 31L + fullBody.hashCode().toLong()).coerceAtLeast(1L)
                            }
                            val existingReview = pendingReviews.find { it.id == reviewId }
                            val combinedRawBody = if (existingReview != null && !existingReview.rawSmsBody.contains(fullBody)) {
                                "${existingReview.rawSmsBody}\n---\n$fullBody"
                            } else fullBody
                            val review = PendingSmsReview(
                                id = reviewId,
                                senderAddress = sender,
                                rawSmsBody = combinedRawBody.take(MAX_RAW_TEXT_LEN),
                                type = detectionResult.type,
                                amount = detectionResult.amount,
                                fee = detectionResult.fee,
                                currency = detectionResult.currency,
                                category = detectionResult.category,
                                subcategory = detectionResult.subcategory,
                                referenceCode = detectionResult.referenceCode.ifBlank { existingReview?.referenceCode ?: "" },
                                provider = detectionResult.provider.ifBlank { existingReview?.provider ?: "" },
                                counterpartyName = detectionResult.counterpartyName.ifBlank { existingReview?.counterpartyName ?: "" },
                                counterpartyNumber = detectionResult.counterpartyNumber.ifBlank { existingReview?.counterpartyNumber ?: "" },
                                fromAccountId = detectionResult.fromAccountId ?: existingReview?.fromAccountId,
                                toAccountId = detectionResult.toAccountId ?: existingReview?.toAccountId,
                                balanceAfter = detectionResult.balanceAfter ?: existingReview?.balanceAfter,
                                balanceGap = detectionResult.balanceGap ?: existingReview?.balanceGap,
                                dateMillis = detectionResult.dateMillis,
                                needsCheck = detectionResult.needsCheck,
                                checkNote = detectionResult.checkNote,
                                note = detectionResult.note.ifBlank { existingReview?.note ?: "" }.take(MAX_NOTES_LEN),
                                title = detectionResult.cleanTitle,
                                confidence = detectionResult.confidence
                            )
                            prefs.upsertPendingReview(review)
                            if (config.notifyOnDetection) {
                                showReviewNotification(appContext, detectionResult, fullBody, sender, receivedAtMillis, reviewId)
                            }
                            return@withLock
                        }

                        // Direct Auto-Add Mode: resolve merge or insert atomically inside database.withTransaction
                        if (detectionResult.action == SmsParseAction.MERGE && detectionResult.mergeWithId != null && detectionResult.mergeWithId > 0L) {
                            val mergedSaved = database.withTransaction {
                                val existing = database.transactionDao().getTransactionById(detectionResult.mergeWithId)
                                    ?: return@withTransaction null

                                val merged = mergeTransaction(appContext, existing, detectionResult, sender, fullBody, accounts)
                                val existingFeeTx = database.transactionDao().getTransactionBySourceId(TransactionFeeHelper.linkedSourceId(existing.id))
                                val mergedTypeUpper = merged.type.uppercase(Locale.ROOT)
                                val feeAccId = merged.fromAccountId ?: merged.toAccountId
                                val shouldSplitMergedFee = merged.transferRateOrFee > 0.0 && feeAccId != null &&
                                    (mergedTypeUpper == "TRANSFER" || mergedTypeUpper == "EXPENSE")
                                val parentMerged = if (shouldSplitMergedFee || mergedTypeUpper == "INCOME") {
                                    merged.copy(transferRateOrFee = 0.0)
                                } else {
                                    merged
                                }

                                // Reverse old transaction (and any linked fee expense) balance effects first
                                applyTransactionBalanceEffect(database, existing, sign = -1.0, reasonPrefix = "Revert for SMS merge")
                                if (existingFeeTx != null) {
                                    applyTransactionBalanceEffect(database, existingFeeTx, sign = -1.0, reasonPrefix = "Revert fee for SMS merge")
                                }

                                database.transactionDao().updateTransaction(parentMerged)
                                applyTransactionBalanceEffect(database, parentMerged, sign = 1.0, reasonPrefix = "Merged SMS update")

                                val mergedFeeAccId = if (shouldSplitMergedFee) feeAccId else null
                                if (mergedFeeAccId != null) {
                                    val fromName = accounts.find { it.id == mergedFeeAccId }?.name.orEmpty()
                                    val toName = parentMerged.toAccountId?.let { id -> accounts.find { it.id == id }?.name }
                                    com.example.data.repository.FinanceRepository(database)
                                        .ensureTransactionFeeCategory(TransactionFeeHelper.feeSubcategoryForAccount(fromName))
                                    val feeTx = TransactionFeeHelper.createLinkedFeeExpense(
                                        parentId = parentMerged.id,
                                        parentTitle = parentMerged.title,
                                        parentType = parentMerged.type,
                                        feeAmount = merged.transferRateOrFee,
                                        currency = parentMerged.currency,
                                        fromAccountId = mergedFeeAccId,
                                        fromAccountName = fromName,
                                        toAccountName = toName,
                                        dateMillis = parentMerged.dateMillis,
                                        isAutoParsed = true
                                    )
                                    val savedFeeTx = if (existingFeeTx != null) {
                                        val updated = feeTx.copy(id = existingFeeTx.id, updatedAt = System.currentTimeMillis())
                                        database.transactionDao().updateTransaction(updated)
                                        updated
                                    } else {
                                        val feeId = database.transactionDao().insertTransaction(feeTx)
                                        feeTx.copy(id = feeId)
                                    }
                                    applyTransactionBalanceEffect(database, savedFeeTx, sign = 1.0, reasonPrefix = "Merged SMS fee")
                                } else if (existingFeeTx != null) {
                                    // Merged fee became 0 or no longer split -> delete orphaned linked fee row
                                    database.transactionDao().deleteTransaction(existingFeeTx)
                                }

                                parentMerged
                            }

                            if (mergedSaved != null) {
                                if (config.notifyOnDetection) {
                                    showNotification(appContext, detectionResult, mergedSaved.id, mergedSaved.amount, mergedSaved.currency, isMerged = true)
                                }
                                return@withLock
                            }
                        }

                        val targetAcc = resolveTargetAccount(accounts, config.defaultAccountId, detectionResult)
                        val finalFromId = when (detectionResult.type.uppercase(Locale.ROOT)) {
                            "INCOME" -> null
                            "TRANSFER" -> detectionResult.fromAccountId ?: targetAcc?.id
                            else -> detectionResult.fromAccountId ?: targetAcc?.id
                        }
                        val finalToId = when (detectionResult.type.uppercase(Locale.ROOT)) {
                            "EXPENSE" -> null
                            "TRANSFER" -> detectionResult.toAccountId
                            else -> detectionResult.toAccountId ?: targetAcc?.id
                        }

                        val primaryAccount = accounts.find { it.id == (finalFromId ?: finalToId) } ?: targetAcc
                        val finalCurrency = primaryAccount?.currency ?: detectionResult.currency
                        val convertedAmount = convertCurrency(detectionResult.amount, detectionResult.currency, finalCurrency)
                        val convertedFee = convertCurrency(detectionResult.fee, detectionResult.currency, finalCurrency)

                        val notes = buildTransactionNotes(appContext, detectionResult, sender, finalCurrency).take(MAX_NOTES_LEN)
                        val sub = when {
                            detectionResult.subcategory.isNotBlank() -> detectionResult.subcategory
                            detectionResult.counterpartyName.isNotBlank() -> detectionResult.counterpartyName
                            else -> "SMS Feed"
                        }

                        val txTypeUpper = detectionResult.type.uppercase(Locale.ROOT)
                        val shouldSplitFee = convertedFee > 0.0 && finalFromId != null &&
                            (txTypeUpper == "TRANSFER" || txTypeUpper == "EXPENSE")

                        val tx = TransactionEntity(
                            title = detectionResult.cleanTitle.ifBlank { detectionResult.counterpartyName.ifBlank { sender } },
                            amount = convertedAmount,
                            currency = finalCurrency,
                            type = txTypeUpper,
                            category = detectionResult.category.ifBlank { "Others" },
                            subcategory = sub,
                            dateMillis = detectionResult.dateMillis,
                            notes = notes,
                            rawSharedText = fullBody.take(MAX_RAW_TEXT_LEN),
                            isAutoParsed = true,
                            fromAccountId = finalFromId,
                            toAccountId = finalToId,
                            accountId = finalFromId ?: finalToId,
                            transferRateOrFee = if (shouldSplitFee) 0.0 else convertedFee,
                            needsCheck = detectionResult.needsCheck,
                            checkNote = detectionResult.checkNote,
                            referenceCode = detectionResult.referenceCode,
                            provider = detectionResult.provider,
                            balanceAfter = detectionResult.balanceAfter,
                            balanceGap = detectionResult.balanceGap,
                            counterpartyName = detectionResult.counterpartyName,
                            counterpartyNumber = detectionResult.counterpartyNumber,
                            possibleDuplicateOf = detectionResult.possibleDuplicateOf,
                            confidence = detectionResult.confidence
                        )

                        val insertedId = database.withTransaction {
                            val newId = database.transactionDao().insertTransaction(tx)
                            applyTransactionBalanceEffect(database, tx.copy(id = newId), sign = 1.0, reasonPrefix = "Auto SMS")

                            val splitFinalFromId = if (shouldSplitFee) finalFromId else null
                            if (splitFinalFromId != null) {
                                val fromName = accounts.find { it.id == splitFinalFromId }?.name.orEmpty()
                                val toName = finalToId?.let { id -> accounts.find { it.id == id }?.name }
                                com.example.data.repository.FinanceRepository(database)
                                    .ensureTransactionFeeCategory(TransactionFeeHelper.feeSubcategoryForAccount(fromName))
                                val feeTx = TransactionFeeHelper.createLinkedFeeExpense(
                                    parentId = newId,
                                    parentTitle = tx.title,
                                    parentType = tx.type,
                                    feeAmount = convertedFee,
                                    currency = finalCurrency,
                                    fromAccountId = splitFinalFromId,
                                    fromAccountName = fromName,
                                    toAccountName = toName,
                                    dateMillis = tx.dateMillis,
                                    isAutoParsed = true
                                )
                                val feeId = database.transactionDao().insertTransaction(feeTx)
                                applyTransactionBalanceEffect(database, feeTx.copy(id = feeId), sign = 1.0, reasonPrefix = "Auto SMS Fee")
                            }
                            newId
                        }

                        if (config.notifyOnDetection) {
                            showNotification(appContext, detectionResult, insertedId, convertedAmount, finalCurrency, isMerged = false)
                        }
                    }
                }
            } catch (e: Exception) {
                e.printStackTrace()
            } finally {
                pendingResult.finish()
            }
        }
    }

    private fun mergeTransaction(
        context: Context,
        existing: TransactionEntity,
        incoming: SmsDetectionResult,
        sender: String,
        rawBody: String,
        accounts: List<AccountEntity>
    ): TransactionEntity {
        val mergedType = when {
            incoming.type.equals("TRANSFER", ignoreCase = true) || existing.type.equals("TRANSFER", ignoreCase = true) -> "TRANSFER"
            else -> existing.type
        }
        val mergedFrom = if (mergedType == "TRANSFER") {
            incoming.fromAccountId ?: existing.fromAccountId
        } else {
            existing.fromAccountId ?: incoming.fromAccountId
        }
        val mergedTo = if (mergedType == "TRANSFER") {
            incoming.toAccountId ?: existing.toAccountId
        } else {
            existing.toAccountId ?: incoming.toAccountId
        }

        val primaryAcc = accounts.find { it.id == (mergedFrom ?: mergedTo) }
        val finalCurrency = primaryAcc?.currency ?: existing.currency
        val incomingFeeConverted = convertCurrency(incoming.fee, incoming.currency, finalCurrency)
        val mergedFee = maxOf(existing.transferRateOrFee, incomingFeeConverted)

        val richerName = if (incoming.counterpartyName.length > existing.counterpartyName.length) {
            incoming.counterpartyName
        } else existing.counterpartyName
        val richerNumber = existing.counterpartyNumber.ifBlank { incoming.counterpartyNumber }
        val mergedRef = existing.referenceCode.ifBlank { incoming.referenceCode }
        val mergedProvider = when {
            existing.provider.isBlank() -> incoming.provider
            incoming.provider.isBlank() || existing.provider.contains(incoming.provider, ignoreCase = true) -> existing.provider
            else -> "${existing.provider} / ${incoming.provider}"
        }
        val mergedRaw = if (existing.rawSharedText.isNullOrBlank()) {
            rawBody
        } else if (existing.rawSharedText.contains(rawBody)) {
            existing.rawSharedText
        } else {
            "${existing.rawSharedText}\n---\n$rawBody"
        }.take(MAX_RAW_TEXT_LEN)

        val mergedLabel = LanguageService.getLocalizedString(context, R.string.notif_sms_merged_label)
        val mergedNote = listOfNotNull(
            existing.notes.takeIf { it.isNotBlank() },
            "$mergedLabel ($sender): ${incoming.note.ifBlank { incoming.reason }}"
        ).joinToString(" | ").take(MAX_NOTES_LEN)

        val accountFallback = LanguageService.getLocalizedString(context, R.string.label_account)
        val localizedTransferPrefix = LanguageService.getLocalizedString(context, R.string.label_transfer_title, "", "")
            .substringBefore(":")
            .trim() + ":"
        val isExistingTransferTitle = existing.title.startsWith("Transfer:") ||
            (localizedTransferPrefix.length > 1 && existing.title.startsWith(localizedTransferPrefix))
        val mergedTitle = if (mergedType == "TRANSFER" && mergedFrom != null && mergedTo != null) {
            val fromName = accounts.find { it.id == mergedFrom }?.name ?: accountFallback
            val toName = accounts.find { it.id == mergedTo }?.name ?: accountFallback
            LanguageService.getLocalizedString(context, R.string.label_transfer_title, fromName, toName)
        } else if (incoming.cleanTitle.length > existing.title.length && !isExistingTransferTitle) {
            incoming.cleanTitle
        } else {
            existing.title
        }

        val mergedCategory = if (mergedType == "TRANSFER" && existing.category.equals("Others", ignoreCase = true)) {
            incoming.category.ifBlank { existing.category }
        } else {
            existing.category
        }

        val mergedNeedsCheck = existing.needsCheck || incoming.needsCheck
        val mergedCheckNote = listOf(existing.checkNote, incoming.checkNote)
            .filter { it.isNotBlank() }
            .distinct()
            .joinToString("; ")

        return existing.copy(
            title = mergedTitle,
            type = mergedType,
            category = mergedCategory,
            fromAccountId = mergedFrom,
            toAccountId = mergedTo,
            accountId = mergedFrom ?: mergedTo,
            transferRateOrFee = mergedFee,
            counterpartyName = richerName,
            counterpartyNumber = richerNumber,
            referenceCode = mergedRef,
            provider = mergedProvider,
            balanceAfter = incoming.balanceAfter ?: existing.balanceAfter,
            balanceGap = incoming.balanceGap ?: existing.balanceGap,
            needsCheck = mergedNeedsCheck,
            checkNote = mergedCheckNote,
            possibleDuplicateOf = incoming.possibleDuplicateOf ?: existing.possibleDuplicateOf,
            confidence = maxOf(existing.confidence, incoming.confidence),
            notes = mergedNote,
            rawSharedText = mergedRaw,
            updatedAt = System.currentTimeMillis()
        )
    }

    private suspend fun applyTransactionBalanceEffect(
        database: AppDatabase,
        tx: TransactionEntity,
        sign: Double, // +1 apply, -1 revert
        reasonPrefix: String
    ) {
        suspend fun adjustAccount(accountId: Long?, txDeltaInTxCurrency: Double, note: String) {
            if (accountId == null) return
            val acc = database.accountDao().getAccountById(accountId) ?: return
            val delta = convertCurrency(txDeltaInTxCurrency, tx.currency, acc.currency) * sign
            if (abs(delta) < 0.0001) return
            database.accountDao().updateBalance(acc.id, acc.currentBalance + delta)

            // Keep linked goals in sync
            val goals = database.goalDao().getGoalsByAccountId(acc.id)
            goals.forEach { goal ->
                val newAmt = (goal.currentAmount + delta).coerceAtLeast(0.0)
                database.goalDao().updateGoal(
                    goal.copy(currentAmount = newAmt, isAchieved = newAmt >= goal.targetAmount)
                )
                database.goalTrendDao().insertTrend(
                    GoalTrendEntity(
                        goalId = goal.id,
                        amountChange = delta,
                        resultingAmount = newAmt,
                        note = "$reasonPrefix: $note",
                        timestampMillis = tx.dateMillis
                    )
                )
            }
        }

        when (tx.type.uppercase(Locale.ROOT)) {
            "INCOME" -> {
                adjustAccount(tx.toAccountId ?: tx.fromAccountId, tx.amount, tx.title)
            }
            "EXPENSE" -> {
                adjustAccount(tx.fromAccountId ?: tx.toAccountId, -(tx.amount + tx.transferRateOrFee), tx.title)
            }
            "TRANSFER" -> {
                adjustAccount(tx.fromAccountId, -(tx.amount + tx.transferRateOrFee), "Transfer out: ${tx.title}")
                adjustAccount(tx.toAccountId, tx.amount, "Transfer in: ${tx.title}")
            }
        }
    }

    private fun resolveTargetAccount(
        accounts: List<AccountEntity>,
        defaultAccountId: Long,
        result: SmsDetectionResult
    ): AccountEntity? {
        val matchedId = result.fromAccountId ?: result.toAccountId
        if (matchedId != null) {
            accounts.find { it.id == matchedId }?.let { return it }
        }
        if (defaultAccountId > 0L) {
            accounts.find { it.id == defaultAccountId }?.let { return it }
        }
        return accounts.firstOrNull()
    }

    private fun convertCurrency(amount: Double, from: String, to: String): Double {
        return if (from.equals(to, ignoreCase = true) || amount == 0.0) {
            amount
        } else {
            CurrencyService.convert(amount, from, to)
        }
    }

    private fun buildTransactionNotes(
        context: Context,
        result: SmsDetectionResult,
        sender: String,
        finalCurrency: String
    ): String {
        val parts = mutableListOf<String>()
        if (result.note.isNotBlank()) parts.add(result.note)
        parts.add("SMS: ${sender.ifBlank { result.provider }}")
        if (result.referenceCode.isNotBlank()) {
            parts.add(LanguageService.getLocalizedString(context, R.string.label_ref_code, result.referenceCode))
        }
        if (result.fee > 0.0) {
            val formattedFee = CurrencyService.format(result.fee, result.currency)
            if (result.isFeeEstimated) {
                val estFeeLabel = LanguageService.getLocalizedString(context, R.string.notif_sms_estimated_fee)
                parts.add("$estFeeLabel: $formattedFee")
            } else {
                parts.add(LanguageService.getLocalizedString(context, R.string.label_fee_amount, formattedFee))
            }
        }
        if (!result.currency.equals(finalCurrency, ignoreCase = true)) {
            parts.add(
                LanguageService.getLocalizedString(
                    context,
                    R.string.records_original_amount,
                    CurrencyService.format(result.amount, result.currency)
                )
            )
        }
        if (result.balanceGap != null && abs(result.balanceGap) > 0.01) {
            parts.add(
                LanguageService.getLocalizedString(
                    context,
                    R.string.records_balance_gap,
                    CurrencyService.format(result.balanceGap, result.currency),
                    ""
                ).trim()
            )
        }
        if (result.checkNote.isNotBlank()) {
            parts.add(LanguageService.getLocalizedString(context, R.string.notif_sms_needs_check_val, result.checkNote))
        }
        return parts.joinToString(" • ")
    }

    private fun ensureChannel(context: Context, notificationManager: NotificationManager): String {
        val channelId = "gfinance_auto_sms_feed"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                channelId,
                LanguageService.getLocalizedString(context, R.string.notif_sms_channel_name),
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = LanguageService.getLocalizedString(context, R.string.sms_listening_sub)
                enableVibration(true)
            }
            notificationManager.createNotificationChannel(channel)
        }
        return channelId
    }

    private fun canPostNotifications(context: Context): Boolean {
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    }

    private fun showReviewNotification(
        context: Context,
        result: SmsDetectionResult,
        rawSmsBody: String,
        sender: String,
        receivedAtMillis: Long,
        reviewId: Long
    ) {
        try {
            if (!canPostNotifications(context)) return
            LanguageService.initialize(context)
            val notificationManager =
                context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            val channelId = ensureChannel(context, notificationManager)
            val notificationId = NOTIF_ID_REVIEW_BASE + ((reviewId.hashCode() and 0x7FFFFFFF) % NOTIF_ID_RANGE)
            val requestCode = REQ_CODE_REVIEW_BASE + ((reviewId.hashCode() and 0x7FFFFFFF) % NOTIF_ID_RANGE)

            val reviewIntent = Intent(context, MainActivity::class.java).apply {
                action = Intent.ACTION_SEND
                type = "text/plain"
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(Intent.EXTRA_TEXT, rawSmsBody.take(MAX_RAW_TEXT_LEN))
                putExtra("SMS_REVIEW_RAW_TEXT", rawSmsBody.take(MAX_RAW_TEXT_LEN))
                putExtra("SMS_REVIEW_SENDER", sender)
                putExtra("SMS_REVIEW_RECEIVED_AT", receivedAtMillis)
                putExtra("SMS_REVIEW_ID", reviewId)
                putExtra("OPEN_SCREEN", "auto_parse")
            }

            val reviewPendingIntent = PendingIntent.getActivity(
                context,
                requestCode,
                reviewIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val formattedAmount = CurrencyService.format(result.amount, result.currency)
            val actionWord = when (result.type.uppercase(Locale.ROOT)) {
                "INCOME" -> LanguageService.getLocalizedString(context, R.string.notif_sms_received)
                "TRANSFER" -> LanguageService.getLocalizedString(context, R.string.notif_sms_transferred)
                else -> LanguageService.getLocalizedString(context, R.string.notif_sms_spent)
            }
            val flagEmoji = if (result.needsCheck) "🔴" else "🟢"
            val accentColor = if (result.needsCheck) Color.parseColor("#DC2626") else Color.parseColor("#16A34A")
            val detailText = buildString {
                append("$flagEmoji $actionWord $formattedAmount")
                if (result.fee > 0) {
                    append(" ")
                    append(
                        LanguageService.getLocalizedString(
                            context,
                            R.string.notif_sms_fee_paren,
                            CurrencyService.format(result.fee, result.currency)
                        )
                    )
                }
                append(" • ${result.counterpartyName.ifBlank { result.senderAddress }}")
                append("\n")
                append(LanguageService.getLocalizedString(context, R.string.acc_detail_category_val, result.category))
                if (result.needsCheck && result.checkNote.isNotBlank()) {
                    append("\n")
                    append(LanguageService.getLocalizedString(context, R.string.notif_sms_needs_check_val, result.checkNote))
                }
                if (result.balanceGap != null && abs(result.balanceGap) > 0.01) {
                    append("\n")
                    append(
                        LanguageService.getLocalizedString(
                            context,
                            R.string.records_balance_gap,
                            CurrencyService.format(result.balanceGap, result.currency),
                            ""
                        ).trim()
                    )
                }
                append("\n")
                append(LanguageService.getLocalizedString(context, R.string.notif_sms_review_prompt))
            }

            val needsCheckSuffix = if (result.needsCheck) {
                " — ${LanguageService.getLocalizedString(context, R.string.label_needs_check)}"
            } else ""

            val notification = NotificationCompat.Builder(context, channelId)
                .setSmallIcon(R.drawable.ic_stat_gfinance)
                .setColor(accentColor)
                .setContentTitle(
                    LanguageService.getLocalizedString(
                        context,
                        R.string.notif_sms_review_title,
                        flagEmoji,
                        actionWord,
                        formattedAmount
                    )
                )
                .setContentText("${result.cleanTitle} (${result.category})$needsCheckSuffix")
                .setStyle(NotificationCompat.BigTextStyle().bigText(detailText))
                .setContentIntent(reviewPendingIntent)
                .addAction(
                    R.drawable.ic_stat_gfinance,
                    LanguageService.getLocalizedString(context, R.string.notif_sms_review_save_btn),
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
        displayCurrency: String = result.currency,
        isMerged: Boolean = false
    ) {
        try {
            if (!canPostNotifications(context)) return
            LanguageService.initialize(context)
            val notificationManager =
                context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            val channelId = ensureChannel(context, notificationManager)
            val offset = (insertedId.hashCode() and 0x7FFFFFFF) % NOTIF_ID_RANGE
            val notificationId = NOTIF_ID_AUTO_BASE + offset
            val requestCode = REQ_CODE_AUTO_BASE + offset

            val launchIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra("OPEN_SCREEN", "transactions")
                putExtra("HIGHLIGHT_TX_ID", insertedId)
            }

            val pendingIntent = PendingIntent.getActivity(
                context,
                requestCode,
                launchIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val formattedAmount = CurrencyService.format(displayAmount, displayCurrency)
            val actionWord = when (result.type.uppercase(Locale.ROOT)) {
                "INCOME" -> LanguageService.getLocalizedString(context, R.string.notif_sms_received)
                "TRANSFER" -> LanguageService.getLocalizedString(context, R.string.notif_sms_transferred)
                else -> LanguageService.getLocalizedString(context, R.string.notif_sms_spent)
            }
            val flagEmoji = if (result.needsCheck) "🔴" else "🟢"
            val accentColor = if (result.needsCheck) Color.parseColor("#DC2626") else Color.parseColor("#16A34A")
            val prefix = LanguageService.getLocalizedString(
                context,
                if (isMerged) R.string.notif_sms_merged_label else R.string.notif_sms_auto_entry_label
            )

            val bodyText = buildString {
                append("$flagEmoji $prefix: $actionWord $formattedAmount (${result.counterpartyName.ifBlank { result.senderAddress }})")
                append("\n")
                append(LanguageService.getLocalizedString(context, R.string.acc_detail_category_val, result.category))
                if (result.fee > 0) {
                    append(" • ")
                    append(
                        LanguageService.getLocalizedString(
                            context,
                            R.string.label_fee_amount,
                            CurrencyService.format(result.fee, result.currency)
                        )
                    )
                }
                if (result.needsCheck && result.checkNote.isNotBlank()) {
                    append("\n")
                    append(LanguageService.getLocalizedString(context, R.string.notif_sms_needs_check_val, result.checkNote))
                }
                if (result.balanceGap != null && abs(result.balanceGap) > 0.01) {
                    append("\n")
                    append(
                        LanguageService.getLocalizedString(
                            context,
                            R.string.records_balance_gap,
                            CurrencyService.format(result.balanceGap, result.currency),
                            ""
                        ).trim()
                    )
                }
                append("\n")
                append(LanguageService.getLocalizedString(context, R.string.notif_sms_tap_review))
            }

            val needsCheckSuffix = if (result.needsCheck) {
                " — ${LanguageService.getLocalizedString(context, R.string.label_needs_check)}"
            } else ""

            val notification = NotificationCompat.Builder(context, channelId)
                .setSmallIcon(R.drawable.ic_stat_gfinance)
                .setColor(accentColor)
                .setContentTitle("$flagEmoji $prefix: $actionWord $formattedAmount")
                .setContentText("${result.cleanTitle} (${result.category})$needsCheckSuffix")
                .setStyle(NotificationCompat.BigTextStyle().bigText(bodyText))
                .setContentIntent(pendingIntent)
                .setAutoCancel(true)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .build()

            notificationManager.notify(notificationId, notification)
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    companion object {
        private const val BROADCAST_TIMEOUT_MS = 8_000L
        private const val MAX_RAW_TEXT_LEN = 4096
        private const val MAX_NOTES_LEN = 1024
        private const val NOTIF_ID_AUTO_BASE = 30_000
        private const val REQ_CODE_AUTO_BASE = 35_000
        private const val NOTIF_ID_REVIEW_BASE = 40_000
        private const val REQ_CODE_REVIEW_BASE = 45_000
        private const val NOTIF_ID_RANGE = 4_000
        private val smsProcessingMutex = Mutex()

        fun AccountEntity.toSmsOwnAccount(): SmsOwnAccount = SmsOwnAccount(
            id = id,
            name = name,
            type = type,
            group = group,
            currency = currency,
            phoneNumbers = phoneNumbersCsv.split(",").map { it.trim() }.filter { it.isNotBlank() },
            accountNumbers = accountNumbersCsv.split(",").map { it.trim() }.filter { it.isNotBlank() },
            senderIds = smsSenderIdsCsv.split(",").map { it.trim() }.filter { it.isNotBlank() },
            currentBalance = currentBalance,
            sourceId = sourceId
        )

        fun buildCategoryCatalog(customCategories: List<CustomCategoryEntity>): SmsCategoryCatalog {
            val exp = LinkedHashMap<String, List<String>>()
            CategoryRegistry.expenseCategories.forEach { (k, v) -> exp[k] = v }
            CategoryRegistry.otherCategories.forEach { (k, v) -> exp.putIfAbsent(k, v) }
            val inc = LinkedHashMap<String, List<String>>()
            CategoryRegistry.incomeCategories.forEach { (k, v) -> inc[k] = v }

            customCategories.forEach { cc ->
                val subs = cc.subcategoriesCsv.split(",").map { it.trim() }.filter { it.isNotBlank() }
                if (cc.type.equals("INCOME", ignoreCase = true)) {
                    inc[cc.name] = ((inc[cc.name] ?: emptyList()) + subs).distinct()
                } else {
                    exp[cc.name] = ((exp[cc.name] ?: emptyList()) + subs).distinct()
                }
            }
            return SmsCategoryCatalog(expenseGroups = exp, incomeGroups = inc)
        }

        fun buildRecentTransactions(
            dbTxs: List<TransactionEntity>,
            pendingReviews: List<PendingSmsReview>
        ): List<SmsRecentTransaction> {
            val fromDb = dbTxs.map { tx ->
                SmsRecentTransaction(
                    id = tx.id,
                    type = tx.type,
                    amount = tx.amount,
                    fee = tx.transferRateOrFee,
                    currency = tx.currency,
                    dateMillis = tx.dateMillis,
                    referenceCode = tx.referenceCode,
                    provider = tx.provider,
                    fromAccountId = tx.fromAccountId,
                    toAccountId = tx.toAccountId,
                    counterpartyName = tx.counterpartyName,
                    counterpartyNumber = tx.counterpartyNumber,
                    balanceAfter = tx.balanceAfter,
                    rawText = tx.rawSharedText ?: "",
                    isPendingReview = false,
                    title = tx.title,
                    notes = tx.notes,
                    groupId = tx.groupId,
                    category = tx.category,
                    subcategory = tx.subcategory
                )
            }
            val fromPending = pendingReviews.map { r ->
                SmsRecentTransaction(
                    id = r.id,
                    type = r.type,
                    amount = r.amount,
                    fee = r.fee,
                    currency = r.currency,
                    dateMillis = r.dateMillis,
                    referenceCode = r.referenceCode,
                    provider = r.provider,
                    fromAccountId = r.fromAccountId,
                    toAccountId = r.toAccountId,
                    counterpartyName = r.counterpartyName,
                    counterpartyNumber = r.counterpartyNumber,
                    balanceAfter = r.balanceAfter,
                    rawText = r.rawSmsBody,
                    isPendingReview = true,
                    title = r.title,
                    notes = r.note,
                    category = r.category,
                    subcategory = r.subcategory
                )
            }
            return fromDb + fromPending
        }
    }
}
