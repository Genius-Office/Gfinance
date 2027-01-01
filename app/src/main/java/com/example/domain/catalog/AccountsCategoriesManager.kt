package com.example.domain.catalog

import android.content.Context
import androidx.room.withTransaction
import com.example.data.local.AccountEntity
import com.example.data.local.AppDatabase
import com.example.data.local.BudgetEntity
import com.example.data.local.CustomCategoryEntity
import com.example.data.local.GoalEntity
import com.example.data.local.NextExpenseEntity
import com.example.data.local.TransactionEntity
import com.example.domain.AppLanguage
import com.example.domain.CategoryRegistry
import com.example.domain.CurrencyService
import com.example.domain.DataEntryPreferences
import com.example.domain.LanguageService
import com.example.domain.SmsSensorPreferences
import com.example.domain.TransactionFeeHelper
import com.example.domain.WidgetPreferences
import com.example.domain.starter.StarterCatalog
import java.util.Locale

/**
 * Coordinates all Accounts & Categories management operations with strict validation,
 * zero-data-loss atomic Room transactions, full Undo snapshots, and protected system items.
 */
class AccountsCategoriesManager(
    context: Context,
    private val database: AppDatabase,
    val prefsStore: CatalogPreferencesStore = CatalogPreferencesStore(context)
) {
    private val appContext: Context = context.applicationContext ?: context
    private val accountDao = database.accountDao()
    private val transactionDao = database.transactionDao()
    private val budgetDao = database.budgetDao()
    private val goalDao = database.goalDao()
    private val nextExpenseDao = database.nextExpenseDao()
    private val customCategoryDao = database.customCategoryDao()

    companion object {
        const val OTHERS_NAME = "Others"

        fun normalize(raw: String): String = CatalogPreferencesStore.normalizeKey(raw)
        fun cleanName(raw: String): String = CatalogPreferencesStore.cleanDisplayName(raw)

        fun isProtectedOthersName(name: String): Boolean =
            StarterCatalog.isProtectedOthersName(name)

        fun isProtectedOthersAccount(account: AccountEntity): Boolean =
            account.sourceId == StarterCatalog.ID_ACC_OTHERS || isProtectedOthersName(account.name)

        fun isProtectedOthersCategory(name: String, type: String): Boolean =
            isProtectedOthersName(name)

        fun isProtectedTransactionFeesCategory(name: String, type: String): Boolean =
            type.equals("EXPENSE", ignoreCase = true) &&
                StarterCatalog.isProtectedTransactionFeesName(name)
    }

    // =========================================================================
    // CATALOG ASSEMBLY & ORDERING
    // =========================================================================

    /**
     * Orders accounts according to [sortMode] (defaults to persisted [AccountSortMode]):
     * - MY_ORDER: uses saved manual IDs first, falling back to saved account names across backup/restore.
     * - NAME_AZ: case-insensitive alphabetical order.
     * - MOST_USED: descending count of real transactions involving the account.
     * - LAST_USED: descending timestamp of most recent real transaction involving the account.
     * - HIGHEST_BALANCE: descending balance converted to [baseCurrency].
     *
     * Switching sort modes NEVER modifies or deletes the user's saved manual order.
     */
    fun orderAccounts(
        rawAccounts: List<AccountEntity>,
        orderIds: List<Long> = prefsStore.loadState().accountOrderIds,
        orderNames: List<String> = prefsStore.loadState().accountOrderNames,
        sortMode: AccountSortMode = prefsStore.loadState().accountSortMode,
        transactions: List<TransactionEntity> = emptyList(),
        baseCurrency: String = "TZS"
    ): List<AccountEntity> {
        val idIndex = orderIds.withIndex().associate { it.value to it.index }
        val nameIndex = orderNames.withIndex().associate { normalize(it.value) to it.index }

        fun manualCompare(a: AccountEntity, b: AccountEntity): Int {
            val ia = idIndex[a.id] ?: nameIndex[normalize(a.name)] ?: Int.MAX_VALUE
            val ib = idIndex[b.id] ?: nameIndex[normalize(b.name)] ?: Int.MAX_VALUE
            return if (ia != ib) ia.compareTo(ib) else a.id.compareTo(b.id)
        }

        return when (sortMode) {
            AccountSortMode.MY_ORDER -> {
                if (orderIds.isEmpty() && orderNames.isEmpty()) rawAccounts
                else rawAccounts.sortedWith(Comparator { a, b -> manualCompare(a, b) })
            }
            AccountSortMode.NAME_AZ -> {
                rawAccounts.sortedWith(
                    compareBy<AccountEntity> { it.name.trim().lowercase(Locale.ROOT) }
                        .thenComparator { a, b -> manualCompare(a, b) }
                )
            }
            AccountSortMode.MOST_USED -> {
                val (counts, latest) = com.example.domain.PickerRankingEngine.computeAccountUsageStats(transactions)
                rawAccounts.sortedWith(
                    compareByDescending<AccountEntity> { counts[it.id] ?: 0 }
                        .thenByDescending { latest[it.id] ?: Long.MIN_VALUE }
                        .thenComparator { a, b -> manualCompare(a, b) }
                )
            }
            AccountSortMode.LAST_USED -> {
                val (_, latest) = com.example.domain.PickerRankingEngine.computeAccountUsageStats(transactions)
                rawAccounts.sortedWith(
                    compareByDescending<AccountEntity> { latest[it.id] ?: Long.MIN_VALUE }
                        .thenComparator { a, b -> manualCompare(a, b) }
                )
            }
            AccountSortMode.HIGHEST_BALANCE -> {
                rawAccounts.sortedWith(
                    compareByDescending<AccountEntity> {
                        CurrencyService.convert(it.currentBalance, it.currency, baseCurrency)
                    }.thenComparator { a, b -> manualCompare(a, b) }
                )
            }
        }
    }

    /**
     * Builds the complete, ordered list of categories and sub-categories for [type] ("EXPENSE" or "INCOME"),
     * combining built-in defaults (excluding deleted standards), custom categories, saved icons/colours/hidden flags,
     * and exact transaction counts.
     */
    fun buildCategoriesList(
        type: String,
        customCategories: List<CustomCategoryEntity>,
        transactions: List<TransactionEntity>,
        includeHidden: Boolean = true,
        language: AppLanguage = LanguageService.currentLanguage.value
    ): List<CatalogCategoryItem> {
        val upperType = if (type.equals("INCOME", ignoreCase = true)) "INCOME" else "EXPENSE"
        val state = prefsStore.loadState()

        val builtInMap = if (upperType == "INCOME") {
            CategoryRegistry.incomeCategories
        } else {
            CategoryRegistry.expenseCategories
        }

        // Canonical map: normalizedName -> (displayName, isCustom, mutableListOf(subcategories))
        data class MutableCat(
            var displayName: String,
            var isCustom: Boolean,
            val subs: LinkedHashMap<String, String> = linkedMapOf()
        )

        val merged = linkedMapOf<String, MutableCat>()

        // 1. Add built-ins that were not explicitly deleted
        builtInMap.forEach { (catName, defaultSubs) ->
            val catKey = CatalogPreferencesStore.categoryKey(upperType, catName)
            if (catKey !in state.deletedStandardCategories || isProtectedTransactionFeesCategory(catName, upperType)) {
                val norm = normalize(catName)
                val entry = merged.getOrPut(norm) { MutableCat(catName, isCustom = false) }
                defaultSubs.forEach { sub ->
                    val subKey = CatalogPreferencesStore.subcategoryKey(upperType, catName, sub)
                    if (subKey !in state.deletedStandardSubcategories) {
                        entry.subs.putIfAbsent(normalize(sub), sub)
                    }
                }
            }
        }

        // 2. Merge custom categories from Room
        customCategories
            .filter { it.type.equals(upperType, ignoreCase = true) }
            .forEach { cc ->
                val clean = cleanName(cc.name)
                if (clean.isBlank()) return@forEach
                val norm = normalize(clean)
                val entry = merged.getOrPut(norm) { MutableCat(clean, isCustom = true) }
                entry.displayName = clean
                cc.subcategoriesCsv.split(",")
                    .map { cleanName(it) }
                    .filter { it.isNotBlank() }
                    .forEach { sub ->
                        val subKey = CatalogPreferencesStore.subcategoryKey(upperType, clean, sub)
                        if (subKey !in state.deletedStandardSubcategories) {
                            entry.subs[normalize(sub)] = sub
                        }
                    }
            }

        // 3. Always ensure protected "Others" category is present so users see it and can use it
        val othersNorm = normalize(OTHERS_NAME)
        if (!merged.containsKey(othersNorm)) {
            merged[othersNorm] = MutableCat(OTHERS_NAME, isCustom = false)
        }

        // 4. Count entries per category and per subcategory
        val matchingTxs = transactions.filter { tx ->
            if (upperType == "INCOME") tx.type.equals("INCOME", ignoreCase = true)
            else tx.type.equals("EXPENSE", ignoreCase = true)
        }
        val catCounts = HashMap<String, Int>()
        val subCounts = HashMap<String, Int>()
        matchingTxs.forEach { tx ->
            val cn = normalize(tx.category)
            catCounts[cn] = (catCounts[cn] ?: 0) + 1
            if (tx.subcategory.isNotBlank()) {
                val key = "$cn|${normalize(tx.subcategory)}"
                subCounts[key] = (subCounts[key] ?: 0) + 1
            }
        }

        // 5. Sort categories by saved order
        val savedOrder = if (upperType == "INCOME") state.incomeCategoryOrder else state.expenseCategoryOrder
        val savedOrderMap = savedOrder.withIndex().associate { normalize(it.value) to it.index }
        val sortedNormKeys = merged.keys.sortedWith(Comparator { k1, k2 ->
            val i1 = savedOrderMap[k1] ?: Int.MAX_VALUE
            val i2 = savedOrderMap[k2] ?: Int.MAX_VALUE
            if (i1 != i2) i1.compareTo(i2) else 0
        })

        // 6. Materialize CatalogCategoryItem list
        val result = mutableListOf<CatalogCategoryItem>()
        sortedNormKeys.forEach { normCat ->
            val mc = merged[normCat] ?: return@forEach
            val catKey = CatalogPreferencesStore.categoryKey(upperType, mc.displayName)
            val meta = state.categoryMeta[catKey] ?: CatalogVisualMetadata()
            val isHidden = meta.isHidden && !isProtectedOthersCategory(mc.displayName, upperType)
            if (!includeHidden && isHidden) return@forEach

            val iconKey = meta.iconKey.ifBlank { CatalogPalette.defaultCategoryIconKey(mc.displayName, upperType) }
            val colorHex = meta.colorHex.ifBlank { CatalogPalette.defaultCategoryColorHex(mc.displayName, upperType) }

            val subOrderList = state.subcategoryOrders[catKey].orEmpty()
            val subOrderMap = subOrderList.withIndex().associate { normalize(it.value) to it.index }
            val sortedSubNorms = mc.subs.keys.sortedWith(Comparator { s1, s2 ->
                val i1 = subOrderMap[s1] ?: Int.MAX_VALUE
                val i2 = subOrderMap[s2] ?: Int.MAX_VALUE
                if (i1 != i2) i1.compareTo(i2) else 0
            })

            val subItems = sortedSubNorms.mapNotNull { normSub ->
                val subName = mc.subs[normSub] ?: return@mapNotNull null
                val subMetaKey = CatalogPreferencesStore.subcategoryKey(upperType, mc.displayName, subName)
                val subMeta = state.subcategoryMeta[subMetaKey] ?: CatalogVisualMetadata()
                if (!includeHidden && subMeta.isHidden) return@mapNotNull null
                val localizedSubName = StarterCatalog.displaySubcategoryName(
                    parentName = mc.displayName,
                    type = upperType,
                    rawSubName = subName,
                    language = language,
                    userRenamedIds = state.userRenamedStarterIds
                )
                CatalogSubcategoryItem(
                    name = localizedSubName,
                    parentCategory = StarterCatalog.displayCategoryName(
                        rawName = mc.displayName,
                        type = upperType,
                        language = language,
                        userRenamedIds = state.userRenamedStarterIds
                    ),
                    type = upperType,
                    iconKey = subMeta.iconKey.ifBlank { iconKey },
                    colorHex = subMeta.colorHex.ifBlank { colorHex },
                    isHidden = subMeta.isHidden,
                    entryCount = subCounts["$normCat|$normSub"] ?: 0
                )
            }

            val localizedCatName = StarterCatalog.displayCategoryName(
                rawName = mc.displayName,
                type = upperType,
                language = language,
                userRenamedIds = state.userRenamedStarterIds
            )
            result.add(
                CatalogCategoryItem(
                    name = localizedCatName,
                    type = upperType,
                    iconKey = iconKey,
                    colorHex = colorHex,
                    isHidden = isHidden,
                    isCustom = mc.isCustom,
                    isProtectedOthers = isProtectedOthersCategory(mc.displayName, upperType),
                    isProtectedFees = isProtectedTransactionFeesCategory(mc.displayName, upperType),
                    entryCount = catCounts[normCat] ?: 0,
                    subcategories = subItems
                )
            )
        }
        return result
    }

    // =========================================================================
    // VALIDATION HELPERS
    // =========================================================================

    fun validateAccountName(
        rawName: String,
        existingAccounts: List<AccountEntity>,
        excludeAccountId: Long? = null
    ): String? {
        val cleaned = cleanName(rawName)
        if (cleaned.isBlank()) return "Account name cannot be empty."
        val norm = normalize(cleaned)
        val duplicate = existingAccounts.any { acc ->
            acc.id != excludeAccountId && normalize(acc.name) == norm
        }
        if (duplicate) return "An account named '$cleaned' already exists."
        return null
    }

    fun validateCategoryName(
        rawName: String,
        type: String,
        existingCategories: List<CatalogCategoryItem>,
        excludeCategoryName: String? = null
    ): String? {
        val cleaned = cleanName(rawName)
        if (cleaned.isBlank()) return "Category name cannot be empty."
        val norm = normalize(cleaned)
        val excludeNorm = excludeCategoryName?.let { normalize(it) }
        val duplicate = existingCategories.any { cat ->
            cat.type.equals(type, ignoreCase = true) &&
                normalize(cat.name) == norm &&
                normalize(cat.name) != excludeNorm
        }
        if (duplicate) return "A category named '$cleaned' already exists."
        return null
    }

    fun validateSubcategoryName(
        rawName: String,
        existingSubcategories: List<String>,
        excludeSubcategoryName: String? = null
    ): String? {
        val cleaned = cleanName(rawName)
        if (cleaned.isBlank()) return "Sub-category name cannot be empty."
        val norm = normalize(cleaned)
        val excludeNorm = excludeSubcategoryName?.let { normalize(it) }
        val duplicate = existingSubcategories.any { sub ->
            normalize(sub) == norm && normalize(sub) != excludeNorm
        }
        if (duplicate) return "A sub-category named '$cleaned' already exists here."
        return null
    }

    // =========================================================================
    // EDIT / RENAME OPERATIONS
    // =========================================================================

    suspend fun createAccount(
        name: String,
        type: String,
        group: String,
        currency: String,
        initialBalance: Double,
        iconKey: String,
        colorHex: String
    ): CatalogOperationResult {
        val cleaned = cleanName(name)
        val allAccounts = accountDao.getAllAccountsList()
        validateAccountName(cleaned, allAccounts)?.let { err ->
            return CatalogOperationResult(false, err)
        }
        val now = System.currentTimeMillis()
        val insertedId = accountDao.insertAccount(
            AccountEntity(
                name = cleaned,
                type = type.ifBlank { "CHECKING" },
                group = group.ifBlank { "Banks" },
                currency = currency.ifBlank { "TZS" },
                initialBalance = initialBalance,
                openingBalance = initialBalance,
                currentBalance = initialBalance,
                icon = iconKey.ifBlank { "wallet" },
                colorHex = colorHex.ifBlank { "#1E3A8A" },
                createdAt = now,
                updatedAt = now
            )
        )
        // Append to saved order if a custom order exists
        val state = prefsStore.loadState()
        if (state.accountOrderIds.isNotEmpty() || state.accountOrderNames.isNotEmpty()) {
            prefsStore.setAccountOrder(
                ids = state.accountOrderIds + insertedId,
                names = state.accountOrderNames + cleaned
            )
        }
        return CatalogOperationResult(true, "Account '$cleaned' created.")
    }

    /**
     * Renames and updates visual styling of an account.
     * - Blocks empty or duplicate names (ignoring case & extra spaces).
     * - Blocks renaming the protected `Others` account (icon & colour remain editable).
     * - Automatically renames the linked fee sub-category (`"<Old> Fees"` → `"<New> Fees"`).
     * - Keeps SMS sender IDs, phone numbers, import sourceId, and tariff mappings intact.
     */
    suspend fun editAccount(
        accountId: Long,
        newName: String,
        iconKey: String,
        colorHex: String,
        newGroup: String? = null,
        newType: String? = null
    ): CatalogOperationResult {
        val cleaned = cleanName(newName)
        val allAccounts = accountDao.getAllAccountsList()
        val existing = allAccounts.firstOrNull { it.id == accountId }
            ?: return CatalogOperationResult(false, "Account not found.")

        val nameChanged = normalize(existing.name) != normalize(cleaned)
        if (isProtectedOthersAccount(existing) && nameChanged) {
            return CatalogOperationResult(false, "The 'Others' account cannot be renamed.")
        }

        validateAccountName(cleaned, allAccounts, excludeAccountId = accountId)?.let { err ->
            return CatalogOperationResult(false, err)
        }

        val oldName = existing.name
        val oldFeeSub = TransactionFeeHelper.feeSubcategoryForAccount(oldName)
        val newFeeSub = TransactionFeeHelper.feeSubcategoryForAccount(cleaned)
        val renameFeeSub = nameChanged && !oldFeeSub.equals(newFeeSub, ignoreCase = true)

        database.withTransaction {
            val updatedAccount = existing.copy(
                name = cleaned,
                icon = iconKey.ifBlank { existing.icon },
                colorHex = colorHex.ifBlank { existing.colorHex },
                group = newGroup?.takeIf { it.isNotBlank() } ?: existing.group,
                type = newType?.takeIf { it.isNotBlank() } ?: existing.type,
                updatedAt = System.currentTimeMillis()
            )
            accountDao.updateAccount(updatedAccount)

            if (renameFeeSub) {
                // 1. Update "Transaction Fees" custom category subcategory list
                val feeCats = customCategoryDao.getAllCategoriesList().filter {
                    it.type.equals("EXPENSE", ignoreCase = true) &&
                        normalize(it.name) == normalize(CategoryRegistry.TRANSACTION_FEE_CATEGORY)
                }
                feeCats.forEach { fc ->
                    val subs = fc.subcategoriesCsv.split(",").map { cleanName(it) }.filter { it.isNotBlank() }
                    if (subs.any { normalize(it) == normalize(oldFeeSub) }) {
                        val remapped = subs.map { s ->
                            if (normalize(s) == normalize(oldFeeSub)) newFeeSub else s
                        }.distinctBy { normalize(it) }
                        customCategoryDao.updateCategory(fc.copy(subcategoriesCsv = remapped.joinToString(", ")))
                    }
                }

                // 2. Update fee transactions referencing oldFeeSub
                val allTxs = transactionDao.getAllTransactionsList()
                allTxs.filter { tx ->
                    (tx.category.equals(CategoryRegistry.TRANSACTION_FEE_CATEGORY, ignoreCase = true) ||
                        tx.category.equals(TransactionFeeHelper.LEGACY_TRANSACTION_FEE_CATEGORY, ignoreCase = true)) &&
                        normalize(tx.subcategory) == normalize(oldFeeSub)
                }.forEach { tx ->
                    transactionDao.updateTransaction(
                        tx.copy(subcategory = newFeeSub, updatedAt = System.currentTimeMillis())
                    )
                }

                // 3. Update budgets & recurring entries referencing oldFeeSub
                budgetDao.getAllBudgetsList().filter { b ->
                    normalize(b.category) == normalize(CategoryRegistry.TRANSACTION_FEE_CATEGORY) &&
                        normalize(b.subcategory) == normalize(oldFeeSub)
                }.forEach { b ->
                    budgetDao.updateBudget(b.copy(subcategory = newFeeSub))
                }

                nextExpenseDao.getAllNextExpensesList().filter { ne ->
                    normalize(ne.category) == normalize(CategoryRegistry.TRANSACTION_FEE_CATEGORY) &&
                        normalize(ne.subcategory) == normalize(oldFeeSub)
                }.forEach { ne ->
                    nextExpenseDao.updateNextExpense(ne.copy(subcategory = newFeeSub))
                }
            }
        }

        // Update CatalogPreferencesStore (accountOrderNames + fee subcategory metadata/order + userRenamedStarterIds)
        val starterSpec = StarterCatalog.findAccountSpec(existing)
        val fixedStarterId = existing.sourceId ?: starterSpec?.id
        prefsStore.updateState {
            val updatedOrderNames = accountOrderNames.map { n ->
                if (normalize(n) == normalize(oldName)) cleaned else n
            }
            var nextSubOrders = subcategoryOrders
            var nextSubMeta = subcategoryMeta
            if (renameFeeSub) {
                val feeCatKey = CatalogPreferencesStore.categoryKey("EXPENSE", CategoryRegistry.TRANSACTION_FEE_CATEGORY)
                val existingSubOrder = subcategoryOrders[feeCatKey]
                if (existingSubOrder != null) {
                    nextSubOrders = nextSubOrders + (feeCatKey to existingSubOrder.map { s ->
                        if (normalize(s) == normalize(oldFeeSub)) newFeeSub else s
                    }.distinctBy { normalize(it) })
                }
                val oldSubMetaKey = CatalogPreferencesStore.subcategoryKey("EXPENSE", CategoryRegistry.TRANSACTION_FEE_CATEGORY, oldFeeSub)
                val newSubMetaKey = CatalogPreferencesStore.subcategoryKey("EXPENSE", CategoryRegistry.TRANSACTION_FEE_CATEGORY, newFeeSub)
                val oldMeta = subcategoryMeta[oldSubMetaKey]
                if (oldMeta != null) {
                    nextSubMeta = (nextSubMeta - oldSubMetaKey) + (newSubMetaKey to oldMeta)
                }
            }
            val nextRenamedIds = if (nameChanged && !fixedStarterId.isNullOrBlank()) {
                userRenamedStarterIds + fixedStarterId
            } else {
                userRenamedStarterIds
            }
            copy(
                accountOrderNames = updatedOrderNames,
                subcategoryOrders = nextSubOrders,
                subcategoryMeta = nextSubMeta,
                userRenamedStarterIds = nextRenamedIds
            )
        }

        // Keep SMS & Widget defaultAccountName in sync (ID stays identical so links remain intact)
        if (nameChanged) {
            val smsPrefs = SmsSensorPreferences(appContext)
            val smsCfg = smsPrefs.loadConfig()
            if (smsCfg.defaultAccountId == accountId) {
                smsPrefs.saveConfig(smsCfg.copy(defaultAccountName = cleaned))
            }
            val widgetPrefs = WidgetPreferences(appContext)
            val widgetCfg = widgetPrefs.loadConfig()
            if (widgetCfg.defaultAccountId == accountId) {
                widgetPrefs.saveConfig(widgetCfg.copy(defaultAccountName = cleaned))
            }
        }

        return CatalogOperationResult(
            true,
            if (renameFeeSub) "Renamed '$oldName' to '$cleaned' (fee sub-category updated)."
            else "Account '$cleaned' updated."
        )
    }

    suspend fun createCategory(
        name: String,
        type: String,
        iconKey: String,
        colorHex: String,
        subcategories: List<String> = emptyList()
    ): CatalogOperationResult {
        val upperType = if (type.equals("INCOME", ignoreCase = true)) "INCOME" else "EXPENSE"
        val cleaned = cleanName(name)
        val existing = buildCategoriesList(
            type = upperType,
            customCategories = customCategoryDao.getAllCategoriesList(),
            transactions = emptyList(),
            includeHidden = true
        )
        validateCategoryName(cleaned, upperType, existing)?.let { err ->
            return CatalogOperationResult(false, err)
        }
        val cleanedSubs = subcategories.map { cleanName(it) }.filter { it.isNotBlank() }.distinctBy { normalize(it) }
        customCategoryDao.insertCategory(
            CustomCategoryEntity(
                name = cleaned,
                type = upperType,
                subcategoriesCsv = cleanedSubs.joinToString(", ")
            )
        )
        prefsStore.updateState {
            val key = CatalogPreferencesStore.categoryKey(upperType, cleaned)
            val meta = CatalogVisualMetadata(
                iconKey = iconKey.ifBlank { CatalogPalette.defaultCategoryIconKey(cleaned, upperType) },
                colorHex = colorHex.ifBlank { CatalogPalette.defaultCategoryColorHex(cleaned, upperType) },
                isHidden = false
            )
            val nextDeleted = deletedStandardCategories - key
            val nextExpOrder = if (upperType == "EXPENSE" && expenseCategoryOrder.isNotEmpty() &&
                expenseCategoryOrder.none { normalize(it) == normalize(cleaned) }
            ) expenseCategoryOrder + cleaned else expenseCategoryOrder
            val nextIncOrder = if (upperType == "INCOME" && incomeCategoryOrder.isNotEmpty() &&
                incomeCategoryOrder.none { normalize(it) == normalize(cleaned) }
            ) incomeCategoryOrder + cleaned else incomeCategoryOrder

            copy(
                categoryMeta = categoryMeta + (key to meta),
                deletedStandardCategories = nextDeleted,
                expenseCategoryOrder = nextExpOrder,
                incomeCategoryOrder = nextIncOrder
            )
        }
        return CatalogOperationResult(true, "Category '$cleaned' created.")
    }

    /**
     * Renames and/or updates icon & colour of a category.
     * Propagates rename atomically to all existing transactions, budgets, recurring entries,
     * SMS merchant memory, widget defaults, data entry defaults, and saved sort order.
     */
    suspend fun editCategory(
        oldName: String,
        type: String,
        newName: String,
        iconKey: String,
        colorHex: String
    ): CatalogOperationResult {
        val upperType = if (type.equals("INCOME", ignoreCase = true)) "INCOME" else "EXPENSE"
        val cleanedNew = cleanName(newName)
        val cleanedOld = cleanName(oldName)
        val nameChanged = normalize(cleanedOld) != normalize(cleanedNew)

        if (isProtectedOthersCategory(cleanedOld, upperType) && nameChanged) {
            return CatalogOperationResult(false, "The 'Others' category cannot be renamed.")
        }
        if (isProtectedTransactionFeesCategory(cleanedOld, upperType) && nameChanged) {
            return CatalogOperationResult(false, "'Transaction Fees' cannot be renamed while fee tracking uses it.")
        }

        val currentCats = buildCategoriesList(
            type = upperType,
            customCategories = customCategoryDao.getAllCategoriesList(),
            transactions = emptyList(),
            includeHidden = true
        )
        validateCategoryName(cleanedNew, upperType, currentCats, excludeCategoryName = cleanedOld)?.let { err ->
            return CatalogOperationResult(false, err)
        }

        val targetItem = currentCats.firstOrNull { normalize(it.name) == normalize(cleanedOld) }
        val existingSubNames = targetItem?.subcategories?.map { it.name }.orEmpty()

        val builtInNames = if (upperType == "INCOME") CategoryRegistry.incomeCategories.keys else CategoryRegistry.expenseCategories.keys
        val wasBuiltIn = builtInNames.any { normalize(it) == normalize(cleanedOld) }

        database.withTransaction {
            if (nameChanged) {
                // 1. Persist renamed category in custom_categories with all current subcategories
                val allCustom = customCategoryDao.getAllCategoriesList()
                val existingCustom = allCustom.firstOrNull {
                    it.type.equals(upperType, ignoreCase = true) && normalize(it.name) == normalize(cleanedOld)
                }
                if (existingCustom != null) {
                    val mergedSubs = (existingSubNames + existingCustom.subcategoriesCsv.split(",").map { cleanName(it) })
                        .filter { it.isNotBlank() }
                        .distinctBy { normalize(it) }
                    customCategoryDao.updateCategory(
                        existingCustom.copy(
                            name = cleanedNew,
                            subcategoriesCsv = mergedSubs.joinToString(", ")
                        )
                    )
                } else {
                    customCategoryDao.insertCategory(
                        CustomCategoryEntity(
                            name = cleanedNew,
                            type = upperType,
                            subcategoriesCsv = existingSubNames.joinToString(", ")
                        )
                    )
                }

                // 2. Update all matching transactions
                transactionDao.getAllTransactionsList().filter { tx ->
                    val typeMatches = if (upperType == "INCOME") {
                        tx.type.equals("INCOME", ignoreCase = true)
                    } else {
                        tx.type.equals("EXPENSE", ignoreCase = true)
                    }
                    typeMatches && normalize(tx.category) == normalize(cleanedOld)
                }.forEach { tx ->
                    transactionDao.updateTransaction(
                        tx.copy(category = cleanedNew, updatedAt = System.currentTimeMillis())
                    )
                }

                // 3. Update budgets & recurring entries
                if (upperType == "EXPENSE") {
                    budgetDao.getAllBudgetsList().filter { normalize(it.category) == normalize(cleanedOld) }
                        .forEach { b -> budgetDao.updateBudget(b.copy(category = cleanedNew)) }

                    nextExpenseDao.getAllNextExpensesList().filter { normalize(it.category) == normalize(cleanedOld) }
                        .forEach { ne -> nextExpenseDao.updateNextExpense(ne.copy(category = cleanedNew)) }
                }
            }
        }

        // Update CatalogPreferencesStore
        val oldKey = CatalogPreferencesStore.categoryKey(upperType, cleanedOld)
        val newKey = CatalogPreferencesStore.categoryKey(upperType, cleanedNew)
        prefsStore.updateState {
            val prevMeta = categoryMeta[oldKey] ?: CatalogVisualMetadata()
            val updatedMeta = prevMeta.copy(
                iconKey = iconKey.ifBlank { prevMeta.iconKey },
                colorHex = colorHex.ifBlank { prevMeta.colorHex }
            )
            val nextCatMeta = (categoryMeta - oldKey) + (newKey to updatedMeta)

            var nextSubOrders = subcategoryOrders
            var nextSubMeta = subcategoryMeta
            var nextDeletedCats = deletedStandardCategories
            var nextExpOrder = expenseCategoryOrder
            var nextIncOrder = incomeCategoryOrder

            if (nameChanged) {
                if (wasBuiltIn) {
                    nextDeletedCats = nextDeletedCats + oldKey
                }
                nextDeletedCats = nextDeletedCats - newKey

                if (upperType == "EXPENSE") {
                    nextExpOrder = expenseCategoryOrder.map { c ->
                        if (normalize(c) == normalize(cleanedOld)) cleanedNew else c
                    }
                } else {
                    nextIncOrder = incomeCategoryOrder.map { c ->
                        if (normalize(c) == normalize(cleanedOld)) cleanedNew else c
                    }
                }

                subcategoryOrders[oldKey]?.let { subList ->
                    nextSubOrders = (nextSubOrders - oldKey) + (newKey to subList)
                }

                val prefixOld = "$oldKey|"
                val updatedSubMetaMap = linkedMapOf<String, CatalogVisualMetadata>()
                subcategoryMeta.forEach { (k, v) ->
                    if (k.startsWith(prefixOld)) {
                        val subPart = k.removePrefix(prefixOld)
                        updatedSubMetaMap["$newKey|$subPart"] = v
                    } else {
                        updatedSubMetaMap[k] = v
                    }
                }
                nextSubMeta = updatedSubMetaMap
            }

            val catSpec = StarterCatalog.findCategorySpec(cleanedOld, upperType)
            val nextRenamedIds = if (nameChanged && catSpec != null) {
                userRenamedStarterIds + catSpec.id
            } else {
                userRenamedStarterIds
            }

            copy(
                categoryMeta = nextCatMeta,
                subcategoryOrders = nextSubOrders,
                subcategoryMeta = nextSubMeta,
                deletedStandardCategories = nextDeletedCats,
                expenseCategoryOrder = nextExpOrder,
                incomeCategoryOrder = nextIncOrder,
                userRenamedStarterIds = nextRenamedIds
            )
        }

        // Keep SMS merchant memory, Widget defaults & DataEntryConfig in sync
        if (nameChanged) {
            val smsPrefs = SmsSensorPreferences(appContext)
            val smsCfg = smsPrefs.loadConfig()
            val updatedMerchantMemory = smsCfg.merchantMemory.mapValues { (_, v) ->
                if (normalize(v) == normalize(cleanedOld)) cleanedNew else v
            }
            val updatedIncomeGroups = smsCfg.incomeSourceGroups.mapValues { (_, v) ->
                if (normalize(v) == normalize(cleanedOld)) cleanedNew else v
            }
            if (updatedMerchantMemory != smsCfg.merchantMemory || updatedIncomeGroups != smsCfg.incomeSourceGroups) {
                smsPrefs.saveConfig(
                    smsCfg.copy(
                        merchantMemory = updatedMerchantMemory,
                        incomeSourceGroups = updatedIncomeGroups
                    )
                )
            }

            val widgetPrefs = WidgetPreferences(appContext)
            val widgetCfg = widgetPrefs.loadConfig()
            if (normalize(widgetCfg.defaultCategoryName) == normalize(cleanedOld)) {
                widgetPrefs.saveConfig(widgetCfg.copy(defaultCategoryName = cleanedNew))
            }

            val entryCfg = DataEntryPreferences.load(appContext)
            val newDefaultCat = if (normalize(entryCfg.defaultCategory) == normalize(cleanedOld)) cleanedNew else entryCfg.defaultCategory
            val newLastCat = if (normalize(entryCfg.lastUsedCategory) == normalize(cleanedOld)) cleanedNew else entryCfg.lastUsedCategory
            if (newDefaultCat != entryCfg.defaultCategory || newLastCat != entryCfg.lastUsedCategory) {
                DataEntryPreferences.save(
                    appContext,
                    entryCfg.copy(defaultCategory = newDefaultCat, lastUsedCategory = newLastCat)
                )
            }
        }

        return CatalogOperationResult(
            true,
            if (nameChanged) "Renamed '$cleanedOld' to '$cleanedNew' across all entries."
            else "Category '$cleanedNew' updated."
        )
    }

    suspend fun addSubcategory(
        parentCategory: String,
        type: String,
        subcategoryName: String,
        iconKey: String = "",
        colorHex: String = ""
    ): CatalogOperationResult {
        val upperType = if (type.equals("INCOME", ignoreCase = true)) "INCOME" else "EXPENSE"
        val cleanedParent = cleanName(parentCategory)
        val cleanedSub = cleanName(subcategoryName)
        val currentCats = buildCategoriesList(
            type = upperType,
            customCategories = customCategoryDao.getAllCategoriesList(),
            transactions = emptyList(),
            includeHidden = true
        )
        val parentItem = currentCats.firstOrNull { normalize(it.name) == normalize(cleanedParent) }
            ?: return CatalogOperationResult(false, "Parent category '$cleanedParent' not found.")

        validateSubcategoryName(cleanedSub, parentItem.subcategories.map { it.name })?.let { err ->
            return CatalogOperationResult(false, err)
        }

        database.withTransaction {
            val allCustom = customCategoryDao.getAllCategoriesList()
            val existing = allCustom.firstOrNull {
                it.type.equals(upperType, ignoreCase = true) && normalize(it.name) == normalize(cleanedParent)
            }
            val mergedSubs = (parentItem.subcategories.map { it.name } + cleanedSub)
                .distinctBy { normalize(it) }
            if (existing != null) {
                customCategoryDao.updateCategory(existing.copy(subcategoriesCsv = mergedSubs.joinToString(", ")))
            } else {
                customCategoryDao.insertCategory(
                    CustomCategoryEntity(
                        name = cleanedParent,
                        type = upperType,
                        subcategoriesCsv = mergedSubs.joinToString(", ")
                    )
                )
            }
        }

        val catKey = CatalogPreferencesStore.categoryKey(upperType, cleanedParent)
        val subKey = CatalogPreferencesStore.subcategoryKey(upperType, cleanedParent, cleanedSub)
        prefsStore.updateState {
            val existingOrder = subcategoryOrders[catKey].orEmpty()
            val nextOrders = if (existingOrder.isNotEmpty() && existingOrder.none { normalize(it) == normalize(cleanedSub) }) {
                subcategoryOrders + (catKey to (existingOrder + cleanedSub))
            } else subcategoryOrders
            val nextMeta = if (iconKey.isNotBlank() || colorHex.isNotBlank()) {
                subcategoryMeta + (subKey to CatalogVisualMetadata(iconKey = iconKey, colorHex = colorHex, isHidden = false))
            } else subcategoryMeta
            copy(
                subcategoryOrders = nextOrders,
                subcategoryMeta = nextMeta,
                deletedStandardSubcategories = deletedStandardSubcategories - subKey
            )
        }
        return CatalogOperationResult(true, "Sub-category '$cleanedSub' added under '$cleanedParent'.")
    }

    suspend fun editSubcategory(
        parentCategory: String,
        type: String,
        oldSubName: String,
        newSubName: String,
        iconKey: String,
        colorHex: String
    ): CatalogOperationResult {
        val upperType = if (type.equals("INCOME", ignoreCase = true)) "INCOME" else "EXPENSE"
        val cleanedParent = cleanName(parentCategory)
        val cleanedOld = cleanName(oldSubName)
        val cleanedNew = cleanName(newSubName)
        val nameChanged = normalize(cleanedOld) != normalize(cleanedNew)

        val currentCats = buildCategoriesList(
            type = upperType,
            customCategories = customCategoryDao.getAllCategoriesList(),
            transactions = emptyList(),
            includeHidden = true
        )
        val parentItem = currentCats.firstOrNull { normalize(it.name) == normalize(cleanedParent) }
            ?: return CatalogOperationResult(false, "Parent category not found.")

        validateSubcategoryName(cleanedNew, parentItem.subcategories.map { it.name }, excludeSubcategoryName = cleanedOld)?.let { err ->
            return CatalogOperationResult(false, err)
        }

        val builtInSubs = CategoryRegistry.getDefaultSubcategories(cleanedParent)
        val wasBuiltInSub = builtInSubs.any { normalize(it) == normalize(cleanedOld) }

        database.withTransaction {
            if (nameChanged) {
                val allCustom = customCategoryDao.getAllCategoriesList()
                val existingCustom = allCustom.firstOrNull {
                    it.type.equals(upperType, ignoreCase = true) && normalize(it.name) == normalize(cleanedParent)
                }
                val updatedSubs = parentItem.subcategories.map { s ->
                    if (normalize(s.name) == normalize(cleanedOld)) cleanedNew else s.name
                }.distinctBy { normalize(it) }
                if (existingCustom != null) {
                    customCategoryDao.updateCategory(existingCustom.copy(subcategoriesCsv = updatedSubs.joinToString(", ")))
                } else {
                    customCategoryDao.insertCategory(
                        CustomCategoryEntity(
                            name = cleanedParent,
                            type = upperType,
                            subcategoriesCsv = updatedSubs.joinToString(", ")
                        )
                    )
                }

                // Update transactions, budgets, recurring entries
                transactionDao.getAllTransactionsList().filter { tx ->
                    val typeMatches = if (upperType == "INCOME") tx.type.equals("INCOME", ignoreCase = true)
                    else tx.type.equals("EXPENSE", ignoreCase = true)
                    typeMatches &&
                        normalize(tx.category) == normalize(cleanedParent) &&
                        normalize(tx.subcategory) == normalize(cleanedOld)
                }.forEach { tx ->
                    transactionDao.updateTransaction(
                        tx.copy(subcategory = cleanedNew, updatedAt = System.currentTimeMillis())
                    )
                }

                if (upperType == "EXPENSE") {
                    budgetDao.getAllBudgetsList().filter { b ->
                        normalize(b.category) == normalize(cleanedParent) &&
                            normalize(b.subcategory) == normalize(cleanedOld)
                    }.forEach { b -> budgetDao.updateBudget(b.copy(subcategory = cleanedNew)) }

                    nextExpenseDao.getAllNextExpensesList().filter { ne ->
                        normalize(ne.category) == normalize(cleanedParent) &&
                            normalize(ne.subcategory) == normalize(cleanedOld)
                    }.forEach { ne -> nextExpenseDao.updateNextExpense(ne.copy(subcategory = cleanedNew)) }
                }
            }
        }

        val catKey = CatalogPreferencesStore.categoryKey(upperType, cleanedParent)
        val oldSubKey = CatalogPreferencesStore.subcategoryKey(upperType, cleanedParent, cleanedOld)
        val newSubKey = CatalogPreferencesStore.subcategoryKey(upperType, cleanedParent, cleanedNew)
        prefsStore.updateState {
            val prevMeta = subcategoryMeta[oldSubKey] ?: CatalogVisualMetadata()
            val updatedMeta = prevMeta.copy(
                iconKey = iconKey.ifBlank { prevMeta.iconKey },
                colorHex = colorHex.ifBlank { prevMeta.colorHex }
            )
            var nextSubOrders = subcategoryOrders
            var nextDeletedSubs = deletedStandardSubcategories
            if (nameChanged) {
                if (wasBuiltInSub) nextDeletedSubs = nextDeletedSubs + oldSubKey
                nextDeletedSubs = nextDeletedSubs - newSubKey
                subcategoryOrders[catKey]?.let { list ->
                    nextSubOrders = nextSubOrders + (catKey to list.map { s ->
                        if (normalize(s) == normalize(cleanedOld)) cleanedNew else s
                    }.distinctBy { normalize(it) })
                }
            }
            copy(
                subcategoryMeta = (subcategoryMeta - oldSubKey) + (newSubKey to updatedMeta),
                subcategoryOrders = nextSubOrders,
                deletedStandardSubcategories = nextDeletedSubs
            )
        }

        if (nameChanged) {
            val entryCfg = DataEntryPreferences.load(appContext)
            if (normalize(entryCfg.lastUsedCategory) == normalize(cleanedParent) &&
                normalize(entryCfg.lastUsedSubcategory) == normalize(cleanedOld)
            ) {
                DataEntryPreferences.save(appContext, entryCfg.copy(lastUsedSubcategory = cleanedNew))
            }
        }

        return CatalogOperationResult(
            true,
            if (nameChanged) "Renamed sub-category '$cleanedOld' to '$cleanedNew'."
            else "Sub-category '$cleanedNew' updated."
        )
    }

    /**
     * Moves a sub-category from [fromCategory] to [toCategory] (same type), updating all
     * matching transactions, budgets, recurring entries, and metadata atomically.
     */
    suspend fun moveSubcategoryToCategory(
        fromCategory: String,
        toCategory: String,
        type: String,
        subName: String
    ): CatalogOperationResult {
        val upperType = if (type.equals("INCOME", ignoreCase = true)) "INCOME" else "EXPENSE"
        val cleanFrom = cleanName(fromCategory)
        val cleanTo = cleanName(toCategory)
        val cleanSub = cleanName(subName)

        if (normalize(cleanFrom) == normalize(cleanTo)) {
            return CatalogOperationResult(false, "Sub-category is already under '$cleanTo'.")
        }

        val currentCats = buildCategoriesList(
            type = upperType,
            customCategories = customCategoryDao.getAllCategoriesList(),
            transactions = emptyList(),
            includeHidden = true
        )
        val fromItem = currentCats.firstOrNull { normalize(it.name) == normalize(cleanFrom) }
            ?: return CatalogOperationResult(false, "Source category not found.")
        val toItem = currentCats.firstOrNull { normalize(it.name) == normalize(cleanTo) }
            ?: return CatalogOperationResult(false, "Destination category not found.")

        if (toItem.subcategories.any { normalize(it.name) == normalize(cleanSub) }) {
            return CatalogOperationResult(false, "'$cleanTo' already has a sub-category named '$cleanSub'.")
        }

        val wasBuiltInSub = CategoryRegistry.getDefaultSubcategories(cleanFrom)
            .any { normalize(it) == normalize(cleanSub) }

        database.withTransaction {
            val allCustom = customCategoryDao.getAllCategoriesList()

            // Remove from source custom category
            val fromCustom = allCustom.firstOrNull {
                it.type.equals(upperType, ignoreCase = true) && normalize(it.name) == normalize(cleanFrom)
            }
            val remainingFromSubs = fromItem.subcategories
                .map { it.name }
                .filterNot { normalize(it) == normalize(cleanSub) }
            if (fromCustom != null) {
                customCategoryDao.updateCategory(fromCustom.copy(subcategoriesCsv = remainingFromSubs.joinToString(", ")))
            } else {
                customCategoryDao.insertCategory(
                    CustomCategoryEntity(
                        name = cleanFrom,
                        type = upperType,
                        subcategoriesCsv = remainingFromSubs.joinToString(", ")
                    )
                )
            }

            // Add to destination custom category
            val toCustom = allCustom.firstOrNull {
                it.type.equals(upperType, ignoreCase = true) && normalize(it.name) == normalize(cleanTo)
            }
            val updatedToSubs = (toItem.subcategories.map { it.name } + cleanSub).distinctBy { normalize(it) }
            if (toCustom != null) {
                customCategoryDao.updateCategory(toCustom.copy(subcategoriesCsv = updatedToSubs.joinToString(", ")))
            } else {
                customCategoryDao.insertCategory(
                    CustomCategoryEntity(
                        name = cleanTo,
                        type = upperType,
                        subcategoriesCsv = updatedToSubs.joinToString(", ")
                    )
                )
            }

            // Move transactions, budgets, recurring entries
            transactionDao.getAllTransactionsList().filter { tx ->
                val typeMatches = if (upperType == "INCOME") tx.type.equals("INCOME", ignoreCase = true)
                else tx.type.equals("EXPENSE", ignoreCase = true)
                typeMatches &&
                    normalize(tx.category) == normalize(cleanFrom) &&
                    normalize(tx.subcategory) == normalize(cleanSub)
            }.forEach { tx ->
                transactionDao.updateTransaction(
                    tx.copy(category = cleanTo, updatedAt = System.currentTimeMillis())
                )
            }

            if (upperType == "EXPENSE") {
                budgetDao.getAllBudgetsList().filter { b ->
                    normalize(b.category) == normalize(cleanFrom) &&
                        normalize(b.subcategory) == normalize(cleanSub)
                }.forEach { b -> budgetDao.updateBudget(b.copy(category = cleanTo)) }

                nextExpenseDao.getAllNextExpensesList().filter { ne ->
                    normalize(ne.category) == normalize(cleanFrom) &&
                        normalize(ne.subcategory) == normalize(cleanSub)
                }.forEach { ne -> nextExpenseDao.updateNextExpense(ne.copy(category = cleanTo)) }
            }
        }

        val fromCatKey = CatalogPreferencesStore.categoryKey(upperType, cleanFrom)
        val toCatKey = CatalogPreferencesStore.categoryKey(upperType, cleanTo)
        val oldSubKey = CatalogPreferencesStore.subcategoryKey(upperType, cleanFrom, cleanSub)
        val newSubKey = CatalogPreferencesStore.subcategoryKey(upperType, cleanTo, cleanSub)
        prefsStore.updateState {
            val movedMeta = subcategoryMeta[oldSubKey]
            val nextSubMeta = if (movedMeta != null) (subcategoryMeta - oldSubKey) + (newSubKey to movedMeta)
            else subcategoryMeta - oldSubKey

            val nextOrders = subcategoryOrders.toMutableMap()
            nextOrders[fromCatKey]?.let { list ->
                nextOrders[fromCatKey] = list.filterNot { normalize(it) == normalize(cleanSub) }
            }
            nextOrders[toCatKey]?.let { list ->
                if (list.none { normalize(it) == normalize(cleanSub) }) {
                    nextOrders[toCatKey] = list + cleanSub
                }
            }
            val nextDeleted = if (wasBuiltInSub) deletedStandardSubcategories + oldSubKey else deletedStandardSubcategories
            copy(
                subcategoryMeta = nextSubMeta,
                subcategoryOrders = nextOrders,
                deletedStandardSubcategories = nextDeleted - newSubKey
            )
        }

        return CatalogOperationResult(true, "Moved '$cleanSub' from '$cleanFrom' to '$cleanTo'.")
    }

    // =========================================================================
    // IMPACT PREVIEWS (DELETE & MERGE)
    // =========================================================================

    suspend fun previewAccountDeletion(accountId: Long): DeletionImpactPreview? {
        val allAccounts = accountDao.getAllAccountsList()
        val acc = allAccounts.firstOrNull { it.id == accountId } ?: return null
        val others = allAccounts.firstOrNull { isProtectedOthersAccount(it) }
        val allTxs = transactionDao.getAllTransactionsList()
        val affectedTxs = allTxs.filter {
            it.fromAccountId == accountId || it.toAccountId == accountId || it.accountId == accountId
        }
        val transfers = affectedTxs.filter { it.type.equals("TRANSFER", ignoreCase = true) }
        val selfTransfersWithOthers = if (others != null) {
            transfers.count { tx ->
                (tx.fromAccountId == accountId && tx.toAccountId == others.id) ||
                    (tx.toAccountId == accountId && tx.fromAccountId == others.id)
            }
        } else 0
        val goalsCount = goalDao.getGoalsByAccountId(accountId).size

        val smsCfg = SmsSensorPreferences(appContext).loadConfig()
        var smsLinks = 0
        if (smsCfg.defaultAccountId == accountId) smsLinks++
        if (acc.smsSenderIdsCsv.isNotBlank()) smsLinks += acc.smsSenderIdsCsv.split(",").count { it.isNotBlank() }
        if (acc.phoneNumbersCsv.isNotBlank()) smsLinks += acc.phoneNumbersCsv.split(",").count { it.isNotBlank() }
        if (acc.accountNumbersCsv.isNotBlank()) smsLinks += acc.accountNumbersCsv.split(",").count { it.isNotBlank() }

        return DeletionImpactPreview(
            targetLabel = acc.name,
            destinationLabel = "$OTHERS_NAME account",
            entriesCount = affectedTxs.size,
            transfersCount = transfers.size,
            selfTransfersWithDestinationCount = selfTransfersWithOthers,
            budgetsCount = 0,
            goalsCount = goalsCount,
            recurringCount = 0,
            smsMappingsCount = smsLinks,
            openingBalanceToMove = acc.initialBalance,
            currency = acc.currency
        )
    }

    suspend fun previewCategoryDeletion(categoryName: String, type: String): DeletionImpactPreview {
        val upperType = if (type.equals("INCOME", ignoreCase = true)) "INCOME" else "EXPENSE"
        val cleanCat = cleanName(categoryName)
        val allTxs = transactionDao.getAllTransactionsList()
        val affectedTxs = allTxs.filter { tx ->
            val typeMatches = if (upperType == "INCOME") tx.type.equals("INCOME", ignoreCase = true)
            else tx.type.equals("EXPENSE", ignoreCase = true)
            typeMatches && normalize(tx.category) == normalize(cleanCat)
        }
        val budgetsCount = if (upperType == "EXPENSE") {
            budgetDao.getAllBudgetsList().count { normalize(it.category) == normalize(cleanCat) }
        } else 0
        val recurringCount = if (upperType == "EXPENSE") {
            nextExpenseDao.getAllNextExpensesList().count { normalize(it.category) == normalize(cleanCat) }
        } else 0
        val smsCfg = SmsSensorPreferences(appContext).loadConfig()
        val smsMappingsCount = smsCfg.merchantMemory.values.count { normalize(it) == normalize(cleanCat) } +
            smsCfg.incomeSourceGroups.values.count { normalize(it) == normalize(cleanCat) }

        val cats = buildCategoriesList(upperType, customCategoryDao.getAllCategoriesList(), emptyList(), includeHidden = true)
        val subCount = cats.firstOrNull { normalize(it.name) == normalize(cleanCat) }?.subcategories?.size ?: 0

        return DeletionImpactPreview(
            targetLabel = cleanCat,
            destinationLabel = "$OTHERS_NAME (${if (upperType == "INCOME") "Income" else "Expense"})",
            entriesCount = affectedTxs.size,
            budgetsCount = budgetsCount,
            goalsCount = 0,
            recurringCount = recurringCount,
            smsMappingsCount = smsMappingsCount,
            affectedSubcategoriesCount = subCount
        )
    }

    suspend fun previewSubcategoryDeletion(
        parentCategory: String,
        type: String,
        subName: String
    ): DeletionImpactPreview {
        val upperType = if (type.equals("INCOME", ignoreCase = true)) "INCOME" else "EXPENSE"
        val cleanParent = cleanName(parentCategory)
        val cleanSub = cleanName(subName)
        val allTxs = transactionDao.getAllTransactionsList()
        val affectedTxs = allTxs.filter { tx ->
            val typeMatches = if (upperType == "INCOME") tx.type.equals("INCOME", ignoreCase = true)
            else tx.type.equals("EXPENSE", ignoreCase = true)
            typeMatches &&
                normalize(tx.category) == normalize(cleanParent) &&
                normalize(tx.subcategory) == normalize(cleanSub)
        }
        val budgetsCount = if (upperType == "EXPENSE") {
            budgetDao.getAllBudgetsList().count {
                normalize(it.category) == normalize(cleanParent) && normalize(it.subcategory) == normalize(cleanSub)
            }
        } else 0
        val recurringCount = if (upperType == "EXPENSE") {
            nextExpenseDao.getAllNextExpensesList().count {
                normalize(it.category) == normalize(cleanParent) && normalize(it.subcategory) == normalize(cleanSub)
            }
        } else 0

        return DeletionImpactPreview(
            targetLabel = "$cleanParent › $cleanSub",
            destinationLabel = "$cleanParent (no sub-category)",
            entriesCount = affectedTxs.size,
            budgetsCount = budgetsCount,
            recurringCount = recurringCount
        )
    }

    suspend fun previewAccountMerge(sourceId: Long, targetId: Long): MergePreview? {
        if (sourceId == targetId) return null
        val source = accountDao.getAccountById(sourceId) ?: return null
        val target = accountDao.getAccountById(targetId) ?: return null
        val allTxs = transactionDao.getAllTransactionsList()
        val affected = allTxs.filter {
            it.fromAccountId == sourceId || it.toAccountId == sourceId || it.accountId == sourceId
        }
        val between = affected.count { tx ->
            tx.type.equals("TRANSFER", ignoreCase = true) &&
                ((tx.fromAccountId == sourceId && tx.toAccountId == targetId) ||
                    (tx.toAccountId == sourceId && tx.fromAccountId == targetId))
        }
        val goalsCount = goalDao.getGoalsByAccountId(sourceId).size
        return MergePreview(
            sourceLabel = source.name,
            targetLabel = target.name,
            entriesCount = affected.size,
            transfersBetweenCount = between,
            goalsCount = goalsCount,
            balanceToMove = source.currentBalance,
            currency = source.currency
        )
    }

    suspend fun previewCategoryMerge(sourceName: String, targetName: String, type: String): MergePreview? {
        val upperType = if (type.equals("INCOME", ignoreCase = true)) "INCOME" else "EXPENSE"
        val cleanSource = cleanName(sourceName)
        val cleanTarget = cleanName(targetName)
        if (normalize(cleanSource) == normalize(cleanTarget)) return null
        val allTxs = transactionDao.getAllTransactionsList()
        val affected = allTxs.count { tx ->
            val typeMatches = if (upperType == "INCOME") tx.type.equals("INCOME", ignoreCase = true)
            else tx.type.equals("EXPENSE", ignoreCase = true)
            typeMatches && normalize(tx.category) == normalize(cleanSource)
        }
        val budgets = if (upperType == "EXPENSE") {
            budgetDao.getAllBudgetsList().count { normalize(it.category) == normalize(cleanSource) }
        } else 0
        val recurring = if (upperType == "EXPENSE") {
            nextExpenseDao.getAllNextExpensesList().count { normalize(it.category) == normalize(cleanSource) }
        } else 0
        val cats = buildCategoriesList(upperType, customCategoryDao.getAllCategoriesList(), emptyList(), includeHidden = true)
        val subCount = cats.firstOrNull { normalize(it.name) == normalize(cleanSource) }?.subcategories?.size ?: 0
        return MergePreview(
            sourceLabel = cleanSource,
            targetLabel = cleanTarget,
            entriesCount = affected,
            budgetsCount = budgets,
            recurringCount = recurring,
            subcategoriesToMergeCount = subCount
        )
    }

    // =========================================================================
    // ATOMIC DELETE & MERGE OPERATIONS (SINGLE TRANSACTION + FULL UNDO)
    // =========================================================================

    private fun computeAccountNetFromTransactions(account: AccountEntity, txs: List<TransactionEntity>): Double {
        fun conv(amount: Double, txCurrency: String): Double =
            if (txCurrency.equals(account.currency, ignoreCase = true)) amount
            else CurrencyService.convert(amount, txCurrency, account.currency)

        var net = 0.0
        txs.forEach { tx ->
            when (tx.type.uppercase(Locale.ROOT)) {
                "INCOME" -> {
                    if (tx.toAccountId == account.id || (tx.toAccountId == null && tx.fromAccountId == account.id)) {
                        net += conv(tx.amount, tx.currency)
                    }
                }
                "EXPENSE" -> {
                    if (tx.fromAccountId == account.id || (tx.fromAccountId == null && tx.toAccountId == account.id)) {
                        net -= conv(tx.amount + tx.transferRateOrFee, tx.currency)
                    }
                }
                "TRANSFER" -> {
                    if (tx.toAccountId == account.id) {
                        net += conv(tx.amount, tx.currency)
                    }
                    if (tx.fromAccountId == account.id) {
                        net -= conv(tx.amount + tx.transferRateOrFee, tx.currency)
                    }
                }
            }
        }
        return net
    }

    private fun mergeCsvTokens(a: String, b: String): String {
        return (a.split(",") + b.split(","))
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .distinctBy { it.lowercase(Locale.ROOT) }
            .joinToString(",")
    }

    /**
     * Deletes an account atomically:
     * - Blocks deleting the protected `Others` account.
     * - Creates `Others` account if missing.
     * - Moves opening balance (and any manual balance adjustment) + all entries to `Others`
     *   so overall total wealth across all accounts remains 100% unchanged.
     * - Preserves transfer history (including transfers between deleted account & `Others`
     *   which become zero-net self-transfers on `Others`).
     * - Reassigns or removes goals & SMS mappings according to [policy].
     * - Returns a full [CatalogOperationUndoSnapshot] to reverse everything in one tap.
     */
    suspend fun deleteAccountAtomically(
        accountId: Long,
        policy: AffectedLinkPolicy = AffectedLinkPolicy.REASSIGN
    ): CatalogOperationResult {
        val account = accountDao.getAccountById(accountId)
            ?: return CatalogOperationResult(false, "Account not found.")
        if (isProtectedOthersAccount(account)) {
            return CatalogOperationResult(false, "The 'Others' account is protected and cannot be deleted.")
        }
        return transferAccountAndDeleteAtomically(
            sourceId = accountId,
            explicitTargetId = null,
            policy = policy,
            operationLabel = "Deleted '${account.name}' (moved entries to $OTHERS_NAME)"
        )
    }

    /**
     * Merges [sourceId] into [targetId] atomically with full Undo.
     */
    suspend fun mergeAccountsAtomically(
        sourceId: Long,
        targetId: Long
    ): CatalogOperationResult {
        if (sourceId == targetId) return CatalogOperationResult(false, "Select two different accounts to merge.")
        val source = accountDao.getAccountById(sourceId) ?: return CatalogOperationResult(false, "Source account not found.")
        val target = accountDao.getAccountById(targetId) ?: return CatalogOperationResult(false, "Target account not found.")
        if (isProtectedOthersAccount(source)) {
            return CatalogOperationResult(false, "The 'Others' account cannot be merged away.")
        }
        return transferAccountAndDeleteAtomically(
            sourceId = sourceId,
            explicitTargetId = targetId,
            policy = AffectedLinkPolicy.REASSIGN,
            operationLabel = "Merged '${source.name}' into '${target.name}'"
        )
    }

    private suspend fun transferAccountAndDeleteAtomically(
        sourceId: Long,
        explicitTargetId: Long?,
        policy: AffectedLinkPolicy,
        operationLabel: String
    ): CatalogOperationResult {
        val prefsBeforeJson = prefsStore.exportJsonString()
        val accountOrderBefore = prefsStore.loadState().accountOrderIds
        val smsPrefs = SmsSensorPreferences(appContext)
        val smsBefore = smsPrefs.loadConfig()
        val widgetPrefs = WidgetPreferences(appContext)
        val widgetBefore = widgetPrefs.loadConfig()
        val dataEntryBefore = DataEntryPreferences.load(appContext)

        var snapshot: CatalogOperationUndoSnapshot? = null
        var destAccountName = OTHERS_NAME
        var destAccountId = 0L

        database.withTransaction {
            val allAccounts = accountDao.getAllAccountsList()
            val source = allAccounts.firstOrNull { it.id == sourceId }
                ?: throw IllegalStateException("Source account not found")

            val createdIds = mutableListOf<Long>()
            val existingTarget = if (explicitTargetId != null) {
                allAccounts.firstOrNull { it.id == explicitTargetId }
                    ?: throw IllegalStateException("Target account not found")
            } else {
                allAccounts.firstOrNull { isProtectedOthersAccount(it) }
            }

            val targetBefore: AccountEntity
            val targetWasCreated: Boolean
            if (existingTarget != null) {
                targetBefore = existingTarget
                targetWasCreated = false
            } else {
                val now = System.currentTimeMillis()
                val newOthers = AccountEntity(
                    name = OTHERS_NAME,
                    type = "CASH",
                    group = "Other",
                    currency = source.currency,
                    initialBalance = 0.0,
                    openingBalance = 0.0,
                    currentBalance = 0.0,
                    colorHex = "#334155",
                    icon = "other",
                    description = "System fallback account for archived or deleted accounts",
                    createdAt = now,
                    updatedAt = now
                )
                val insertedId = accountDao.insertAccount(newOthers)
                createdIds.add(insertedId)
                targetBefore = newOthers.copy(id = insertedId)
                targetWasCreated = true
            }
            destAccountId = targetBefore.id
            destAccountName = targetBefore.name

            val allTxsBefore = transactionDao.getAllTransactionsList()

            // Calculate any manual balance drift on source & target before reassignment so total wealth is 100% invariant
            val sourceNetTxBefore = computeAccountNetFromTransactions(source, allTxsBefore)
            val sourceEffectiveOpening = source.currentBalance - sourceNetTxBefore
            val targetNetTxBefore = computeAccountNetFromTransactions(targetBefore, allTxsBefore)
            val targetEffectiveOpening = targetBefore.currentBalance - targetNetTxBefore

            val sourceOpeningInTargetCurr = if (source.currency.equals(targetBefore.currency, ignoreCase = true)) {
                sourceEffectiveOpening
            } else {
                CurrencyService.convert(sourceEffectiveOpening, source.currency, targetBefore.currency)
            }
            val sourceRawInitialInTargetCurr = if (source.currency.equals(targetBefore.currency, ignoreCase = true)) {
                source.initialBalance
            } else {
                CurrencyService.convert(source.initialBalance, source.currency, targetBefore.currency)
            }

            val modifiedTxsOriginal = mutableListOf<TransactionEntity>()
            val allTxsAfter = allTxsBefore.map { tx ->
                val touchesSource = tx.fromAccountId == source.id ||
                    tx.toAccountId == source.id ||
                    tx.accountId == source.id
                if (!touchesSource) {
                    tx
                } else {
                    modifiedTxsOriginal.add(tx)
                    val newFrom = if (tx.fromAccountId == source.id) targetBefore.id else tx.fromAccountId
                    val newTo = if (tx.toAccountId == source.id) targetBefore.id else tx.toAccountId
                    val newAcc = if (tx.accountId == source.id) targetBefore.id else tx.accountId
                    val updated = tx.copy(
                        fromAccountId = newFrom,
                        toAccountId = newTo,
                        accountId = newAcc,
                        updatedAt = System.currentTimeMillis()
                    )
                    transactionDao.updateTransaction(updated)
                    updated
                }
            }

            // Recompute target's exact balance:
            // New effective opening = targetEffectiveOpening + sourceOpeningInTargetCurr
            // New net from transactions = computeAccountNetFromTransactions(target, allTxsAfter)
            // Notice: any transfer between source & target now has from==target & to==target -> net contribution 0!
            // So target.currentBalance == targetBefore.currentBalance + convert(source.currentBalance) — ZERO wealth drift!
            val targetNetTxAfter = computeAccountNetFromTransactions(targetBefore, allTxsAfter)
            val newTargetInitial = targetBefore.initialBalance + sourceRawInitialInTargetCurr
            val newTargetBalance = targetEffectiveOpening + sourceOpeningInTargetCurr + targetNetTxAfter

            val updatedTarget = targetBefore.copy(
                initialBalance = newTargetInitial,
                openingBalance = newTargetInitial,
                currentBalance = newTargetBalance,
                phoneNumbersCsv = if (policy == AffectedLinkPolicy.REASSIGN) mergeCsvTokens(targetBefore.phoneNumbersCsv, source.phoneNumbersCsv) else targetBefore.phoneNumbersCsv,
                accountNumbersCsv = if (policy == AffectedLinkPolicy.REASSIGN) mergeCsvTokens(targetBefore.accountNumbersCsv, source.accountNumbersCsv) else targetBefore.accountNumbersCsv,
                smsSenderIdsCsv = if (policy == AffectedLinkPolicy.REASSIGN) mergeCsvTokens(targetBefore.smsSenderIdsCsv, source.smsSenderIdsCsv) else targetBefore.smsSenderIdsCsv,
                updatedAt = System.currentTimeMillis()
            )
            accountDao.updateAccount(updatedTarget)

            // Goals linked to source account
            val affectedGoals = goalDao.getGoalsByAccountId(source.id)
            affectedGoals.forEach { g ->
                val nextLinkedId = if (policy == AffectedLinkPolicy.REASSIGN) targetBefore.id else null
                goalDao.updateGoal(g.copy(linkedAccountId = nextLinkedId))
            }

            // Finally delete source account
            accountDao.deleteAccount(source)

            snapshot = CatalogOperationUndoSnapshot(
                description = operationLabel,
                deletedAccounts = listOf(source),
                modifiedAccountsOriginal = if (targetWasCreated) emptyList() else listOf(targetBefore),
                createdAccountIdsToDelete = createdIds,
                modifiedTransactionsOriginal = modifiedTxsOriginal,
                modifiedGoalsOriginal = affectedGoals,
                catalogPrefsJsonBefore = prefsBeforeJson,
                accountOrderIdsBefore = accountOrderBefore,
                smsConfigBefore = smsBefore,
                widgetConfigBefore = widgetBefore,
                dataEntryConfigBefore = dataEntryBefore
            )
        }

        // Update preferences outside DB transaction
        prefsStore.updateState {
            copy(
                accountOrderIds = accountOrderIds.filterNot { it == sourceId },
                accountOrderNames = accountOrderNames.filterNot {
                    val deletedName = snapshot?.deletedAccounts?.firstOrNull()?.name ?: ""
                    normalize(it) == normalize(deletedName)
                }
            )
        }

        if (smsBefore.defaultAccountId == sourceId) {
            if (policy == AffectedLinkPolicy.REASSIGN) {
                smsPrefs.saveConfig(smsBefore.copy(defaultAccountId = destAccountId, defaultAccountName = destAccountName))
            } else {
                smsPrefs.saveConfig(smsBefore.copy(defaultAccountId = 0L, defaultAccountName = "Auto Detect / Default"))
            }
        }
        if (widgetBefore.defaultAccountId == sourceId) {
            if (policy == AffectedLinkPolicy.REASSIGN) {
                widgetPrefs.saveConfig(widgetBefore.copy(defaultAccountId = destAccountId, defaultAccountName = destAccountName))
            } else {
                widgetPrefs.saveConfig(widgetBefore.copy(defaultAccountId = 0L, defaultAccountName = "Default Account"))
            }
        }
        if (dataEntryBefore.defaultAccountId == sourceId || dataEntryBefore.lastUsedAccountId == sourceId) {
            val replacementId = if (policy == AffectedLinkPolicy.REASSIGN) destAccountId else 0L
            DataEntryPreferences.save(
                appContext,
                dataEntryBefore.copy(
                    defaultAccountId = if (dataEntryBefore.defaultAccountId == sourceId) replacementId else dataEntryBefore.defaultAccountId,
                    lastUsedAccountId = if (dataEntryBefore.lastUsedAccountId == sourceId) replacementId else dataEntryBefore.lastUsedAccountId
                )
            )
        }

        return CatalogOperationResult(
            success = true,
            message = operationLabel,
            undoSnapshot = snapshot
        )
    }

    /**
     * Deletes an expense or income category (and all its sub-categories) atomically:
     * - Blocks deleting `Others` or `Transaction Fees`.
     * - Moves every matching entry to the matching `Others` category with empty sub-category.
     * - Reassigns or removes affected budgets, recurring entries, and SMS mappings per [policy].
     * - Returns a full [CatalogOperationUndoSnapshot] for 1-tap Undo.
     */
    suspend fun deleteCategoryAtomically(
        categoryName: String,
        type: String,
        policy: AffectedLinkPolicy = AffectedLinkPolicy.REASSIGN
    ): CatalogOperationResult {
        val upperType = if (type.equals("INCOME", ignoreCase = true)) "INCOME" else "EXPENSE"
        val cleanCat = cleanName(categoryName)
        if (isProtectedOthersCategory(cleanCat, upperType)) {
            return CatalogOperationResult(false, "The 'Others' category is protected and cannot be deleted.")
        }
        if (isProtectedTransactionFeesCategory(cleanCat, upperType)) {
            return CatalogOperationResult(false, "'Transaction Fees' is protected while fee recording uses it.")
        }
        return reassignCategoryAndDeleteAtomically(
            sourceName = cleanCat,
            targetName = OTHERS_NAME,
            type = upperType,
            clearSubcategoryOnMove = true,
            mergeSubcategoriesIntoTarget = false,
            policy = policy,
            operationLabel = "Deleted '$cleanCat' (entries moved to $OTHERS_NAME)"
        )
    }

    /**
     * Merges [sourceName] into [targetName] (same type) atomically with full Undo.
     */
    suspend fun mergeCategoriesAtomically(
        sourceName: String,
        targetName: String,
        type: String
    ): CatalogOperationResult {
        val upperType = if (type.equals("INCOME", ignoreCase = true)) "INCOME" else "EXPENSE"
        val cleanSource = cleanName(sourceName)
        val cleanTarget = cleanName(targetName)
        if (normalize(cleanSource) == normalize(cleanTarget)) {
            return CatalogOperationResult(false, "Select two different categories to merge.")
        }
        if (isProtectedOthersCategory(cleanSource, upperType)) {
            return CatalogOperationResult(false, "The 'Others' category cannot be merged away.")
        }
        if (isProtectedTransactionFeesCategory(cleanSource, upperType)) {
            return CatalogOperationResult(false, "'Transaction Fees' cannot be merged away while fee recording uses it.")
        }
        return reassignCategoryAndDeleteAtomically(
            sourceName = cleanSource,
            targetName = cleanTarget,
            type = upperType,
            clearSubcategoryOnMove = false,
            mergeSubcategoriesIntoTarget = true,
            policy = AffectedLinkPolicy.REASSIGN,
            operationLabel = "Merged '$cleanSource' into '$cleanTarget'"
        )
    }

    private suspend fun reassignCategoryAndDeleteAtomically(
        sourceName: String,
        targetName: String,
        type: String,
        clearSubcategoryOnMove: Boolean,
        mergeSubcategoriesIntoTarget: Boolean,
        policy: AffectedLinkPolicy,
        operationLabel: String
    ): CatalogOperationResult {
        val upperType = if (type.equals("INCOME", ignoreCase = true)) "INCOME" else "EXPENSE"
        val prefsBeforeJson = prefsStore.exportJsonString()
        val smsPrefs = SmsSensorPreferences(appContext)
        val smsBefore = smsPrefs.loadConfig()
        val widgetPrefs = WidgetPreferences(appContext)
        val widgetBefore = widgetPrefs.loadConfig()
        val dataEntryBefore = DataEntryPreferences.load(appContext)

        val currentCats = buildCategoriesList(upperType, customCategoryDao.getAllCategoriesList(), emptyList(), includeHidden = true)
        val sourceSubs = currentCats.firstOrNull { normalize(it.name) == normalize(sourceName) }
            ?.subcategories?.map { it.name }.orEmpty()
        val targetSubs = currentCats.firstOrNull { normalize(it.name) == normalize(targetName) }
            ?.subcategories?.map { it.name }.orEmpty()

        val builtInNames = if (upperType == "INCOME") CategoryRegistry.incomeCategories.keys else CategoryRegistry.expenseCategories.keys
        val sourceWasBuiltIn = builtInNames.any { normalize(it) == normalize(sourceName) }

        var snapshot: CatalogOperationUndoSnapshot? = null

        database.withTransaction {
            val allCustom = customCategoryDao.getAllCategoriesList()
            val deletedCustomCats = mutableListOf<CustomCategoryEntity>()
            val modifiedCustomCatsOriginal = mutableListOf<CustomCategoryEntity>()
            val createdCustomCatIds = mutableListOf<Long>()

            // Ensure target category exists in custom_categories (always ensures "Others" exists when deleting)
            val targetCustom = allCustom.firstOrNull {
                it.type.equals(upperType, ignoreCase = true) && normalize(it.name) == normalize(targetName)
            }
            if (mergeSubcategoriesIntoTarget) {
                val combinedSubs = (targetSubs + sourceSubs).distinctBy { normalize(it) }
                if (targetCustom != null) {
                    modifiedCustomCatsOriginal.add(targetCustom)
                    customCategoryDao.updateCategory(targetCustom.copy(subcategoriesCsv = combinedSubs.joinToString(", ")))
                } else {
                    val newId = customCategoryDao.insertCategory(
                        CustomCategoryEntity(
                            name = targetName,
                            type = upperType,
                            subcategoriesCsv = combinedSubs.joinToString(", ")
                        )
                    )
                    createdCustomCatIds.add(newId)
                }
            } else if (isProtectedOthersName(targetName) && targetCustom == null) {
                val newId = customCategoryDao.insertCategory(
                    CustomCategoryEntity(name = OTHERS_NAME, type = upperType, subcategoriesCsv = "")
                )
                createdCustomCatIds.add(newId)
            }

            // Delete source CustomCategoryEntity rows if present
            allCustom.filter {
                it.type.equals(upperType, ignoreCase = true) && normalize(it.name) == normalize(sourceName)
            }.forEach { cc ->
                deletedCustomCats.add(cc)
                customCategoryDao.deleteCategory(cc)
            }

            // Move transactions
            val modifiedTxsOriginal = mutableListOf<TransactionEntity>()
            transactionDao.getAllTransactionsList().filter { tx ->
                val typeMatches = if (upperType == "INCOME") tx.type.equals("INCOME", ignoreCase = true)
                else tx.type.equals("EXPENSE", ignoreCase = true)
                typeMatches && normalize(tx.category) == normalize(sourceName)
            }.forEach { tx ->
                modifiedTxsOriginal.add(tx)
                transactionDao.updateTransaction(
                    tx.copy(
                        category = targetName,
                        subcategory = if (clearSubcategoryOnMove) "" else tx.subcategory,
                        updatedAt = System.currentTimeMillis()
                    )
                )
            }

            // Budgets & recurring entries (EXPENSE)
            val deletedBudgets = mutableListOf<BudgetEntity>()
            val modifiedBudgetsOriginal = mutableListOf<BudgetEntity>()
            val deletedNextExpenses = mutableListOf<NextExpenseEntity>()
            val modifiedNextExpensesOriginal = mutableListOf<NextExpenseEntity>()

            if (upperType == "EXPENSE") {
                budgetDao.getAllBudgetsList().filter { normalize(it.category) == normalize(sourceName) }.forEach { b ->
                    if (policy == AffectedLinkPolicy.REASSIGN) {
                        modifiedBudgetsOriginal.add(b)
                        budgetDao.updateBudget(
                            b.copy(
                                category = targetName,
                                subcategory = if (clearSubcategoryOnMove) "" else b.subcategory
                            )
                        )
                    } else {
                        deletedBudgets.add(b)
                        budgetDao.deleteBudget(b)
                    }
                }

                nextExpenseDao.getAllNextExpensesList().filter { normalize(it.category) == normalize(sourceName) }.forEach { ne ->
                    if (policy == AffectedLinkPolicy.REASSIGN) {
                        modifiedNextExpensesOriginal.add(ne)
                        nextExpenseDao.updateNextExpense(
                            ne.copy(
                                category = targetName,
                                subcategory = if (clearSubcategoryOnMove) "" else ne.subcategory
                            )
                        )
                    } else {
                        deletedNextExpenses.add(ne)
                        nextExpenseDao.deleteNextExpense(ne)
                    }
                }
            }

            snapshot = CatalogOperationUndoSnapshot(
                description = operationLabel,
                modifiedTransactionsOriginal = modifiedTxsOriginal,
                deletedBudgets = deletedBudgets,
                modifiedBudgetsOriginal = modifiedBudgetsOriginal,
                deletedNextExpenses = deletedNextExpenses,
                modifiedNextExpensesOriginal = modifiedNextExpensesOriginal,
                deletedCustomCategories = deletedCustomCats,
                modifiedCustomCategoriesOriginal = modifiedCustomCatsOriginal,
                createdCustomCategoryIdsToDelete = createdCustomCatIds,
                catalogPrefsJsonBefore = prefsBeforeJson,
                smsConfigBefore = smsBefore,
                widgetConfigBefore = widgetBefore,
                dataEntryConfigBefore = dataEntryBefore
            )
        }

        // Update CatalogPreferencesStore
        val sourceCatKey = CatalogPreferencesStore.categoryKey(upperType, sourceName)
        val targetCatKey = CatalogPreferencesStore.categoryKey(upperType, targetName)
        prefsStore.updateState {
            val nextDeletedCats = if (sourceWasBuiltIn) deletedStandardCategories + sourceCatKey else deletedStandardCategories
            val nextExpOrder = if (upperType == "EXPENSE") {
                expenseCategoryOrder.filterNot { normalize(it) == normalize(sourceName) }
            } else expenseCategoryOrder
            val nextIncOrder = if (upperType == "INCOME") {
                incomeCategoryOrder.filterNot { normalize(it) == normalize(sourceName) }
            } else incomeCategoryOrder

            val nextSubMeta = linkedMapOf<String, CatalogVisualMetadata>()
            val sourcePrefix = "$sourceCatKey|"
            subcategoryMeta.forEach { (k, v) ->
                if (k.startsWith(sourcePrefix)) {
                    if (mergeSubcategoriesIntoTarget) {
                        val subPart = k.removePrefix(sourcePrefix)
                        nextSubMeta.putIfAbsent("$targetCatKey|$subPart", v)
                    }
                } else {
                    nextSubMeta[k] = v
                }
            }
            copy(
                expenseCategoryOrder = nextExpOrder,
                incomeCategoryOrder = nextIncOrder,
                categoryMeta = categoryMeta - sourceCatKey,
                subcategoryOrders = subcategoryOrders - sourceCatKey,
                subcategoryMeta = nextSubMeta,
                deletedStandardCategories = nextDeletedCats - targetCatKey
            )
        }

        // Update SMS, Widget & DataEntryConfig
        val updatedMerchantMemory = if (policy == AffectedLinkPolicy.REASSIGN) {
            smsBefore.merchantMemory.mapValues { (_, v) ->
                if (normalize(v) == normalize(sourceName)) targetName else v
            }
        } else {
            smsBefore.merchantMemory.filterValues { normalize(it) != normalize(sourceName) }
        }
        val updatedIncomeGroups = if (policy == AffectedLinkPolicy.REASSIGN) {
            smsBefore.incomeSourceGroups.mapValues { (_, v) ->
                if (normalize(v) == normalize(sourceName)) targetName else v
            }
        } else {
            smsBefore.incomeSourceGroups.filterValues { normalize(it) != normalize(sourceName) }
        }
        if (updatedMerchantMemory != smsBefore.merchantMemory || updatedIncomeGroups != smsBefore.incomeSourceGroups) {
            smsPrefs.saveConfig(
                smsBefore.copy(
                    merchantMemory = updatedMerchantMemory,
                    incomeSourceGroups = updatedIncomeGroups
                )
            )
        }
        if (normalize(widgetBefore.defaultCategoryName) == normalize(sourceName)) {
            widgetPrefs.saveConfig(widgetBefore.copy(defaultCategoryName = targetName))
        }
        if (normalize(dataEntryBefore.defaultCategory) == normalize(sourceName) ||
            normalize(dataEntryBefore.lastUsedCategory) == normalize(sourceName)
        ) {
            DataEntryPreferences.save(
                appContext,
                dataEntryBefore.copy(
                    defaultCategory = if (normalize(dataEntryBefore.defaultCategory) == normalize(sourceName)) targetName else dataEntryBefore.defaultCategory,
                    lastUsedCategory = if (normalize(dataEntryBefore.lastUsedCategory) == normalize(sourceName)) targetName else dataEntryBefore.lastUsedCategory,
                    lastUsedSubcategory = if (clearSubcategoryOnMove && normalize(dataEntryBefore.lastUsedCategory) == normalize(sourceName)) "" else dataEntryBefore.lastUsedSubcategory
                )
            )
        }

        return CatalogOperationResult(true, operationLabel, undoSnapshot = snapshot)
    }

    /**
     * Deletes a single sub-category atomically, moving all its entries to its parent category
     * with no sub-category (`""`) and returning a full [CatalogOperationUndoSnapshot].
     */
    suspend fun deleteSubcategoryAtomically(
        parentCategory: String,
        type: String,
        subName: String,
        policy: AffectedLinkPolicy = AffectedLinkPolicy.REASSIGN
    ): CatalogOperationResult {
        val upperType = if (type.equals("INCOME", ignoreCase = true)) "INCOME" else "EXPENSE"
        val cleanParent = cleanName(parentCategory)
        val cleanSub = cleanName(subName)
        val prefsBeforeJson = prefsStore.exportJsonString()
        val dataEntryBefore = DataEntryPreferences.load(appContext)

        val currentCats = buildCategoriesList(upperType, customCategoryDao.getAllCategoriesList(), emptyList(), includeHidden = true)
        val parentItem = currentCats.firstOrNull { normalize(it.name) == normalize(cleanParent) }
            ?: return CatalogOperationResult(false, "Parent category not found.")

        val wasBuiltInSub = CategoryRegistry.getDefaultSubcategories(cleanParent)
            .any { normalize(it) == normalize(cleanSub) }

        var snapshot: CatalogOperationUndoSnapshot? = null

        database.withTransaction {
            val allCustom = customCategoryDao.getAllCategoriesList()
            val modifiedCustomOriginal = mutableListOf<CustomCategoryEntity>()
            val createdCustomIds = mutableListOf<Long>()

            val remainingSubs = parentItem.subcategories
                .map { it.name }
                .filterNot { normalize(it) == normalize(cleanSub) }

            val existingCustom = allCustom.firstOrNull {
                it.type.equals(upperType, ignoreCase = true) && normalize(it.name) == normalize(cleanParent)
            }
            if (existingCustom != null) {
                modifiedCustomOriginal.add(existingCustom)
                customCategoryDao.updateCategory(existingCustom.copy(subcategoriesCsv = remainingSubs.joinToString(", ")))
            } else {
                val newId = customCategoryDao.insertCategory(
                    CustomCategoryEntity(
                        name = cleanParent,
                        type = upperType,
                        subcategoriesCsv = remainingSubs.joinToString(", ")
                    )
                )
                createdCustomIds.add(newId)
            }

            // Move matching transactions to parent with subcategory = ""
            val modifiedTxsOriginal = mutableListOf<TransactionEntity>()
            transactionDao.getAllTransactionsList().filter { tx ->
                val typeMatches = if (upperType == "INCOME") tx.type.equals("INCOME", ignoreCase = true)
                else tx.type.equals("EXPENSE", ignoreCase = true)
                typeMatches &&
                    normalize(tx.category) == normalize(cleanParent) &&
                    normalize(tx.subcategory) == normalize(cleanSub)
            }.forEach { tx ->
                modifiedTxsOriginal.add(tx)
                transactionDao.updateTransaction(
                    tx.copy(subcategory = "", updatedAt = System.currentTimeMillis())
                )
            }

            val deletedBudgets = mutableListOf<BudgetEntity>()
            val modifiedBudgetsOriginal = mutableListOf<BudgetEntity>()
            val deletedNextExpenses = mutableListOf<NextExpenseEntity>()
            val modifiedNextExpensesOriginal = mutableListOf<NextExpenseEntity>()

            if (upperType == "EXPENSE") {
                budgetDao.getAllBudgetsList().filter { b ->
                    normalize(b.category) == normalize(cleanParent) &&
                        normalize(b.subcategory) == normalize(cleanSub)
                }.forEach { b ->
                    if (policy == AffectedLinkPolicy.REASSIGN) {
                        modifiedBudgetsOriginal.add(b)
                        budgetDao.updateBudget(b.copy(subcategory = ""))
                    } else {
                        deletedBudgets.add(b)
                        budgetDao.deleteBudget(b)
                    }
                }

                nextExpenseDao.getAllNextExpensesList().filter { ne ->
                    normalize(ne.category) == normalize(cleanParent) &&
                        normalize(ne.subcategory) == normalize(cleanSub)
                }.forEach { ne ->
                    if (policy == AffectedLinkPolicy.REASSIGN) {
                        modifiedNextExpensesOriginal.add(ne)
                        nextExpenseDao.updateNextExpense(ne.copy(subcategory = ""))
                    } else {
                        deletedNextExpenses.add(ne)
                        nextExpenseDao.deleteNextExpense(ne)
                    }
                }
            }

            snapshot = CatalogOperationUndoSnapshot(
                description = "Deleted sub-category '$cleanSub' (entries kept under '$cleanParent')",
                modifiedTransactionsOriginal = modifiedTxsOriginal,
                deletedBudgets = deletedBudgets,
                modifiedBudgetsOriginal = modifiedBudgetsOriginal,
                deletedNextExpenses = deletedNextExpenses,
                modifiedNextExpensesOriginal = modifiedNextExpensesOriginal,
                modifiedCustomCategoriesOriginal = modifiedCustomOriginal,
                createdCustomCategoryIdsToDelete = createdCustomIds,
                catalogPrefsJsonBefore = prefsBeforeJson,
                dataEntryConfigBefore = dataEntryBefore
            )
        }

        val catKey = CatalogPreferencesStore.categoryKey(upperType, cleanParent)
        val subKey = CatalogPreferencesStore.subcategoryKey(upperType, cleanParent, cleanSub)
        prefsStore.updateState {
            val nextOrders = subcategoryOrders.toMutableMap()
            nextOrders[catKey]?.let { list ->
                nextOrders[catKey] = list.filterNot { normalize(it) == normalize(cleanSub) }
            }
            copy(
                subcategoryMeta = subcategoryMeta - subKey,
                subcategoryOrders = nextOrders,
                deletedStandardSubcategories = if (wasBuiltInSub) deletedStandardSubcategories + subKey else deletedStandardSubcategories
            )
        }

        if (normalize(dataEntryBefore.lastUsedCategory) == normalize(cleanParent) &&
            normalize(dataEntryBefore.lastUsedSubcategory) == normalize(cleanSub)
        ) {
            DataEntryPreferences.save(appContext, dataEntryBefore.copy(lastUsedSubcategory = ""))
        }

        return CatalogOperationResult(
            true,
            "Deleted sub-category '$cleanSub' (entries kept under '$cleanParent').",
            undoSnapshot = snapshot
        )
    }

    /**
     * Atomically undoes any Delete or Merge operation using its [CatalogOperationUndoSnapshot],
     * restoring deleted accounts/categories, original balances, transactions, budgets, goals,
     * recurring entries, SMS mappings, and sort preferences in ONE database transaction.
     */
    suspend fun undoCatalogOperation(snapshot: CatalogOperationUndoSnapshot): CatalogOperationResult {
        database.withTransaction {
            // 1. Delete any auto-created accounts (e.g. freshly created Others)
            snapshot.createdAccountIdsToDelete.forEach { id ->
                accountDao.getAccountById(id)?.let { accountDao.deleteAccount(it) }
            }
            // 2. Re-insert deleted accounts & restore modified accounts (including exact balances)
            snapshot.deletedAccounts.forEach { acc ->
                accountDao.insertAccount(acc)
            }
            snapshot.modifiedAccountsOriginal.forEach { acc ->
                accountDao.updateAccount(acc)
            }

            // 3. Restore transactions to their exact pre-operation state
            snapshot.modifiedTransactionsOriginal.forEach { tx ->
                transactionDao.updateTransaction(tx)
            }

            // 4. Restore budgets
            snapshot.deletedBudgets.forEach { b -> budgetDao.insertBudget(b) }
            snapshot.modifiedBudgetsOriginal.forEach { b -> budgetDao.updateBudget(b) }

            // 5. Restore goals
            snapshot.modifiedGoalsOriginal.forEach { g -> goalDao.updateGoal(g) }

            // 6. Restore recurring entries
            snapshot.deletedNextExpenses.forEach { ne -> nextExpenseDao.insertNextExpense(ne) }
            snapshot.modifiedNextExpensesOriginal.forEach { ne -> nextExpenseDao.updateNextExpense(ne) }

            // 7. Restore custom categories
            snapshot.createdCustomCategoryIdsToDelete.forEach { id ->
                customCategoryDao.getAllCategoriesList().firstOrNull { it.id == id }?.let {
                    customCategoryDao.deleteCategory(it)
                }
            }
            snapshot.deletedCustomCategories.forEach { cc -> customCategoryDao.insertCategory(cc) }
            snapshot.modifiedCustomCategoriesOriginal.forEach { cc -> customCategoryDao.updateCategory(cc) }
        }

        // Restore preferences stores
        snapshot.catalogPrefsJsonBefore?.let { prefsStore.restoreJsonString(it) }
        snapshot.smsConfigBefore?.let { SmsSensorPreferences(appContext).saveConfig(it) }
        snapshot.widgetConfigBefore?.let { WidgetPreferences(appContext).saveConfig(it) }
        snapshot.dataEntryConfigBefore?.let { DataEntryPreferences.save(appContext, it) }

        return CatalogOperationResult(true, "Undone: ${snapshot.description}")
    }
}
