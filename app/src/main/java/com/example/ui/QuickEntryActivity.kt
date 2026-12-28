package com.example.ui

import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.*
import androidx.lifecycle.lifecycleScope
import com.example.data.local.AccountEntity
import com.example.data.local.AppDatabase
import com.example.data.local.TransactionEntity
import com.example.domain.CurrencyService
import com.example.domain.WidgetPreferences
import com.example.ui.screens.QuickEntryDialog
import com.example.ui.theme.MyApplicationTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class QuickEntryActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val widgetPrefs = WidgetPreferences(this)
        val widgetConfig = widgetPrefs.loadConfig()
        val database = AppDatabase.getDatabase(this)

        setContent {
            MyApplicationTheme {
                val accounts by database.accountDao().getAllAccounts().collectAsState(initial = emptyList())
                val baseCurrency by CurrencyService.baseCurrency.collectAsState()

                QuickEntryDialog(
                    widgetConfig = widgetConfig,
                    accounts = accounts,
                    baseCurrency = baseCurrency,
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
                            baseCurrency = baseCurrency,
                            accounts = accounts
                        )
                    },
                    onDismiss = {
                        finish()
                    }
                )
            }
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
        baseCurrency: String,
        accounts: List<AccountEntity>
    ) {
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val fromAcc = accounts.find { it.id == fromAccountId } ?: accounts.firstOrNull()
                val toAcc = if (type == "TRANSFER") accounts.find { it.id == toAccountId } else null
                val currency = fromAcc?.currency ?: baseCurrency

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
                    currency = currency,
                    type = type,
                    category = category,
                    subcategory = subcategory,
                    dateMillis = dateMillis,
                    notes = combinedNotes,
                    fromAccountId = if (type == "EXPENSE" || type == "TRANSFER") fromAcc?.id else null,
                    toAccountId = if (type == "INCOME") fromAcc?.id else if (type == "TRANSFER") toAcc?.id else null
                )

                database.transactionDao().insertTransaction(transaction)

                // Update account balances
                when (type) {
                    "EXPENSE" -> {
                        if (fromAcc != null) {
                            database.accountDao().updateBalance(fromAcc.id, fromAcc.currentBalance - amount)
                        }
                    }
                    "INCOME" -> {
                        if (fromAcc != null) {
                            database.accountDao().updateBalance(fromAcc.id, fromAcc.currentBalance + amount)
                        }
                    }
                    "TRANSFER" -> {
                        if (fromAcc != null) {
                            database.accountDao().updateBalance(fromAcc.id, fromAcc.currentBalance - amount)
                        }
                        if (toAcc != null) {
                            database.accountDao().updateBalance(toAcc.id, toAcc.currentBalance + amount)
                        }
                    }
                }

                withContext(Dispatchers.Main) {
                    val formatted = CurrencyService.formatDisplayAmount(amount, currency)
                    val msg = if (type == "TRANSFER") {
                        "Transfer: $formatted from ${fromAcc?.name} to ${toAcc?.name}"
                    } else {
                        "Entry recorded: $formatted in $category!"
                    }
                    Toast.makeText(this@QuickEntryActivity, msg, Toast.LENGTH_SHORT).show()
                    finish()
                }
            } catch (e: Exception) {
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
