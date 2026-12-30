package com.example.ui

import android.os.Bundle
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import com.example.data.local.AppDatabase
import com.example.data.local.TransactionEntity
import com.example.data.repository.FinanceRepository
import com.example.domain.CurrencyService
import com.example.domain.DataEntryPreferences
import com.example.domain.WidgetPreferences
import com.example.domain.security.AppLockManager
import com.example.ui.screens.QuickEntryDialog
import com.example.ui.screens.security.AppLockScreen
import com.example.ui.theme.MyApplicationTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicBoolean

class QuickEntryActivity : FragmentActivity() {

    private val isSaving = AtomicBoolean(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        AppLockManager.init(this)
        CurrencyService.initialize(this)
        applyPrivacyScreenFlag(AppLockManager.privacyScreenEnabledFlow.value)
        enableEdgeToEdge()

        val widgetPrefs = WidgetPreferences(this)
        val widgetConfig = widgetPrefs.loadConfig()
        val dataEntryConfig = DataEntryPreferences.load(this)
        val database = AppDatabase.getDatabase(this)

        setContent {
            MyApplicationTheme {
                val isAppLocked by AppLockManager.isAppLocked.collectAsState()
                val isPrivacyEnabled by AppLockManager.privacyScreenEnabledFlow.collectAsState()

                LaunchedEffect(isPrivacyEnabled) {
                    applyPrivacyScreenFlag(isPrivacyEnabled)
                }

                if (AppLockManager.isAppLockEnabled && isAppLocked) {
                    AppLockScreen(
                        activity = this@QuickEntryActivity,
                        onUnlocked = {
                            AppLockManager.unlock()
                        }
                    )
                } else {
                    val accounts by database.accountDao().getAllAccounts().collectAsState(initial = emptyList())
                    val baseCurrency by CurrencyService.baseCurrency.collectAsState()

                    QuickEntryDialog(
                        widgetConfig = widgetConfig,
                        accounts = accounts,
                        baseCurrency = baseCurrency,
                        dataEntryConfig = dataEntryConfig,
                        onSave = { amount, type, title, category, subcategory, fromAccountId, toAccountId, note, description, dateMillis ->
                            saveTransaction(
                                database = database,
                                amount = amount,
                                type = type,
                                title = title,
                                category = category,
                                subcategory = subcategory,
                                fromAccountId = fromAccountId,
                                toAccountId = toAccountId,
                                note = note,
                                description = description,
                                dateMillis = dateMillis,
                                baseCurrency = baseCurrency
                            )
                        },
                        onDismiss = {
                            finish()
                        }
                    )
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        AppLockManager.onAppForegrounded()
    }

    override fun onStop() {
        super.onStop()
        AppLockManager.onAppBackgrounded()
    }

    private fun applyPrivacyScreenFlag(enabled: Boolean) {
        if (enabled) {
            window.setFlags(
                WindowManager.LayoutParams.FLAG_SECURE,
                WindowManager.LayoutParams.FLAG_SECURE
            )
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }

    private fun saveTransaction(
        database: AppDatabase,
        amount: Double,
        type: String,
        title: String,
        category: String,
        subcategory: String,
        fromAccountId: Long?,
        toAccountId: Long?,
        note: String,
        description: String,
        dateMillis: Long,
        baseCurrency: String
    ) {
        if (!isSaving.compareAndSet(false, true)) return

        lifecycleScope.launch(Dispatchers.IO) {
            try {
                // Refresh latest account balances on IO before saving
                val freshAccounts = database.accountDao().getAllAccountsList()
                val fromAcc = freshAccounts.find { it.id == fromAccountId } ?: freshAccounts.firstOrNull()
                val toAcc = if (type == "TRANSFER") freshAccounts.find { it.id == toAccountId } else null

                if (type == "TRANSFER") {
                    if (fromAcc == null || toAcc == null) {
                        isSaving.set(false)
                        withContext(Dispatchers.Main) {
                            Toast.makeText(
                                this@QuickEntryActivity,
                                "Please select both source and destination accounts",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                        return@launch
                    }
                    if (fromAcc.id == toAcc.id) {
                        isSaving.set(false)
                        withContext(Dispatchers.Main) {
                            Toast.makeText(
                                this@QuickEntryActivity,
                                "Cannot transfer to the same account",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                        return@launch
                    }
                }

                val txCurrency = fromAcc?.currency ?: baseCurrency

                val combinedNotes = when {
                    note.isNotBlank() && description.isNotBlank() -> "$note • $description"
                    note.isNotBlank() -> note
                    else -> description
                }

                val finalTitle = title.ifBlank {
                    if (type == "TRANSFER" && fromAcc != null && toAcc != null) {
                        "Transfer: ${fromAcc.name} → ${toAcc.name}"
                    } else {
                        description.ifBlank { note.ifBlank { category } }
                    }
                }

                val transaction = TransactionEntity(
                    title = finalTitle,
                    amount = amount,
                    currency = txCurrency,
                    type = type,
                    category = category,
                    subcategory = subcategory,
                    dateMillis = dateMillis,
                    notes = combinedNotes,
                    fromAccountId = if (type == "EXPENSE" || type == "TRANSFER") fromAcc?.id else null,
                    toAccountId = if (type == "INCOME") fromAcc?.id else if (type == "TRANSFER") toAcc?.id else null
                )

                val repository = FinanceRepository(database)
                withContext(Dispatchers.IO + NonCancellable) {
                    repository.recordTransactionWithFeeAtomically(
                        parent = transaction,
                        feeAmount = 0.0
                    )
                }

                withContext(Dispatchers.Main) {
                    val formatted = CurrencyService.formatDisplayAmount(amount, txCurrency)
                    val msg = if (type == "TRANSFER") {
                        "Transfer: $formatted from ${fromAcc?.name} to ${toAcc?.name}"
                    } else {
                        "Entry recorded: $formatted in $category!"
                    }
                    Toast.makeText(this@QuickEntryActivity, msg, Toast.LENGTH_SHORT).show()
                    finish()
                }
            } catch (e: Exception) {
                isSaving.set(false)
                withContext(Dispatchers.Main) {
                    Toast.makeText(
                        this@QuickEntryActivity,
                        "Failed to save: ${e.localizedMessage}",
                        Toast.LENGTH_LONG
                    ).show()
                    finish()
                }
            }
        }
    }
}
