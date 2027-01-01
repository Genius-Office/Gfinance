package com.example.ui

import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import com.example.data.local.AppDatabase
import com.example.data.local.TransactionEntity
import com.example.data.repository.FinanceRepository
import com.example.domain.CurrencyService
import com.example.domain.DataEntryPreferences
import com.example.domain.LanguageService
import com.example.domain.QuickEntryFilterEngine
import com.example.domain.QuickEntryPreferences
import com.example.domain.TransferTariffMatcher
import com.example.domain.TransferTariffPreferences
import com.example.domain.WidgetPreferences
import com.example.domain.catalog.AccountsCategoriesManager
import com.example.domain.catalog.CatalogPreferencesStore
import com.example.domain.security.AppLockManager
import com.example.ui.screens.QuickEntryDialog
import com.example.ui.screens.security.AppLockScreen
import com.example.ui.theme.MyApplicationTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs

/**
 * Dedicated Home Screen Widget Quick Entry overlay Activity.
 *
 * - Runs in an isolated task affinity so tapping the Home Screen Widget opens Quick Entry
 *   even when GFinance is already running, and closing returns the user cleanly to where they were.
 * - Applies AppLockManager security settings identically to MainActivity.
 * - Reads live accounts, categories, sub-categories, sort order, Quick Entry visibility settings,
 *   tariffs, and language directly from the shared on-device Room DB & preference stores.
 * - Saves with full normal-form rules: atomic balance updates, tariff fees, duplicate check, and
 *   last-used picker syncing.
 */
class QuickEntryActivity : FragmentActivity() {

    private val isSaving = AtomicBoolean(false)
    private val refreshTick = mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        AppLockManager.init(this)
        CurrencyService.initialize(this)
        LanguageService.initialize(this)
        applyPrivacyScreenFlag(AppLockManager.privacyScreenEnabledFlow.value)
        enableEdgeToEdge()

        val database = AppDatabase.getDatabase(this)
        val catalogPrefs = CatalogPreferencesStore(this)
        val catalogManager = AccountsCategoriesManager(this, database, catalogPrefs)

        setContent {
            MyApplicationTheme {
                val isAppLocked by AppLockManager.isAppLocked.collectAsState()
                val isPrivacyEnabled by AppLockManager.privacyScreenEnabledFlow.collectAsState()
                val currentLanguage by LanguageService.currentLanguage.collectAsState()
                val tick = refreshTick.intValue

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
                    val rawAccounts by database.accountDao().getAllAccounts().collectAsState(initial = emptyList())
                    val customCategories by database.customCategoryDao().getAllCategories().collectAsState(initial = emptyList())
                    val allTransactions by database.transactionDao().getAllTransactions().collectAsState(initial = emptyList())
                    val baseCurrency by CurrencyService.baseCurrency.collectAsState()

                    // Reload live preferences whenever activity resumes or receives a new widget tap
                    val widgetConfig = remember(tick) { WidgetPreferences(this@QuickEntryActivity).loadConfig() }
                    val dataEntryConfig = remember(tick) { DataEntryPreferences.load(this@QuickEntryActivity) }
                    val quickEntryConfig = remember(tick) { QuickEntryPreferences.load(this@QuickEntryActivity) }

                    // Live sorted accounts & filtered Quick Entry lists (same source as normal form!)
                    val resolvedAccounts = remember(rawAccounts, allTransactions, baseCurrency, quickEntryConfig, tick) {
                        val catState = catalogPrefs.loadState()
                        val sorted = catalogManager.orderAccounts(
                            rawAccounts = rawAccounts,
                            orderIds = catState.accountOrderIds,
                            orderNames = catState.accountOrderNames,
                            sortMode = catState.accountSortMode,
                            transactions = allTransactions,
                            baseCurrency = baseCurrency
                        )
                        QuickEntryFilterEngine.resolveQuickEntryAccounts(sorted, quickEntryConfig)
                    }

                    val resolvedExpenseCats = remember(customCategories, allTransactions, currentLanguage, quickEntryConfig, tick) {
                        val allExp = catalogManager.buildCategoriesList(
                            type = "EXPENSE",
                            customCategories = customCategories,
                            transactions = allTransactions,
                            includeHidden = true,
                            language = currentLanguage
                        )
                        QuickEntryFilterEngine.resolveQuickEntryCategories("EXPENSE", allExp, quickEntryConfig)
                    }

                    val resolvedIncomeCats = remember(customCategories, allTransactions, currentLanguage, quickEntryConfig, tick) {
                        val allInc = catalogManager.buildCategoriesList(
                            type = "INCOME",
                            customCategories = customCategories,
                            transactions = allTransactions,
                            includeHidden = true,
                            language = currentLanguage
                        )
                        QuickEntryFilterEngine.resolveQuickEntryCategories("INCOME", allInc, quickEntryConfig)
                    }

                    QuickEntryDialog(
                        widgetConfig = widgetConfig,
                        accounts = resolvedAccounts,
                        baseCurrency = baseCurrency,
                        dataEntryConfig = dataEntryConfig,
                        expenseCategories = resolvedExpenseCats,
                        incomeCategories = resolvedIncomeCats,
                        transactions = allTransactions,
                        quickEntryConfig = quickEntryConfig,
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

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        isSaving.set(false)
        refreshTick.intValue++
    }

    override fun onStart() {
        super.onStart()
        AppLockManager.onAppForegrounded()
        refreshTick.intValue++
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
                // Refresh latest accounts & transactions on IO before saving
                val freshAccounts = database.accountDao().getAllAccountsList()
                val fromAcc = freshAccounts.find { it.id == fromAccountId } ?: freshAccounts.firstOrNull { !it.isHidden } ?: freshAccounts.firstOrNull()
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

                // Duplicate safety check (same rules as normal form: same type, amount, account & category within 2 minutes)
                val recentTxs = database.transactionDao().getAllTransactionsList()
                val targetAccId = if (type == "INCOME") fromAcc?.id else fromAcc?.id
                val duplicate = recentTxs.firstOrNull { existing ->
                    existing.type.equals(type, ignoreCase = true) &&
                        abs(existing.amount - amount) < 0.01 &&
                        abs(existing.dateMillis - dateMillis) <= 120_000L &&
                        existing.category.equals(category, ignoreCase = true) &&
                        ((type == "INCOME" && existing.toAccountId == targetAccId) ||
                            (type == "EXPENSE" && existing.fromAccountId == targetAccId) ||
                            (type == "TRANSFER" && existing.fromAccountId == fromAcc?.id && existing.toAccountId == toAcc?.id))
                }
                if (duplicate != null) {
                    isSaving.set(false)
                    withContext(Dispatchers.Main) {
                        Toast.makeText(
                            this@QuickEntryActivity,
                            "Duplicate entry detected (already recorded just now)",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                    return@launch
                }

                // Auto-apply transfer tariff fee when configured (exact same rules as normal form!)
                val tariffPrefs = TransferTariffPreferences(this@QuickEntryActivity)
                val feeSettings = tariffPrefs.loadFeeSettings()
                val resolvedFee = if (type == "TRANSFER" && feeSettings.autoFillFees && fromAcc != null && toAcc != null) {
                    val schedules = tariffPrefs.loadSchedules()
                    TransferTariffMatcher.findBestTariffMatch(
                        schedules = schedules,
                        fromAccount = fromAcc,
                        toAccount = toAcc,
                        amount = amount,
                        explicitRail = null
                    )?.totalFee ?: 0.0
                } else {
                    0.0
                }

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
                    toAccountId = if (type == "INCOME") fromAcc?.id else if (type == "TRANSFER") toAcc?.id else null,
                    transferRateOrFee = resolvedFee
                )

                val repository = FinanceRepository(database)
                withContext(Dispatchers.IO + NonCancellable) {
                    repository.recordTransactionWithFeeAtomically(
                        parent = transaction,
                        feeAmount = resolvedFee
                    )
                    // Sync last-used defaults so pickers reflect this entry immediately
                    val curDe = DataEntryPreferences.load(this@QuickEntryActivity)
                    DataEntryPreferences.save(
                        this@QuickEntryActivity,
                        curDe.copy(
                            lastUsedAccountId = fromAcc?.id ?: curDe.lastUsedAccountId,
                            lastUsedCategory = if (type != "TRANSFER" && category.isNotBlank()) category else curDe.lastUsedCategory,
                            lastUsedSubcategory = if (type != "TRANSFER") subcategory else curDe.lastUsedSubcategory
                        )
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
