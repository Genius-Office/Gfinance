package com.example.domain.importer

import com.example.data.local.AccountEntity
import com.example.data.local.CustomCategoryEntity
import com.example.data.local.TransactionEntity
import com.example.domain.CategoryRegistry
import com.example.domain.CurrencyService
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToLong

/**
 * Interactive Reconciliation, Validation, Duplicate Detection, and Commit-Preview engine.
 *
 * Guarantees:
 * - Expense & Income category trees are strictly isolated (never cross-matched).
 * - Subcategories are reconciled within their resolved parent category & type.
 * - O(1) hash-bucket duplicate detection scales smoothly to 15,000+ transactions.
 * - Zero database writes occur here; everything operates on immutable drafts & state.
 */
object ImportReconciliationEngine {

    /**
     * Collects all available existing categories for a given type ("EXPENSE" or "INCOME"),
     * merging built-in CategoryRegistry categories with user CustomCategoryEntity rows.
     */
    fun getExistingCategoryTree(
        type: String,
        customCategories: List<CustomCategoryEntity>
    ): Map<String, List<String>> {
        val isIncome = type.equals("INCOME", ignoreCase = true)
        val builtIn = if (isIncome) CategoryRegistry.incomeCategories else CategoryRegistry.expenseCategories
        val merged = linkedMapOf<String, MutableList<String>>()

        builtIn.forEach { (cat, subs) ->
            merged[cat] = subs.toMutableList()
        }

        customCategories
            .filter { it.type.equals(if (isIncome) "INCOME" else "EXPENSE", ignoreCase = true) }
            .forEach { custom ->
                val cleanName = ImportNormalizer.cleanDisplayName(custom.name)
                if (cleanName.isBlank()) return@forEach
                val existingKey = merged.keys.firstOrNull { it.equals(cleanName, ignoreCase = true) } ?: cleanName
                val list = merged.getOrPut(existingKey) { mutableListOf() }
                custom.subcategoriesCsv.split(",")
                    .map { ImportNormalizer.cleanDisplayName(it) }
                    .filter { it.isNotBlank() }
                    .forEach { sub ->
                        if (list.none { it.equals(sub, ignoreCase = true) }) list.add(sub)
                    }
            }

        return merged
    }

    /**
     * Builds the complete interactive ReconciliationState from parsed document + existing ledger state
     * + remembered user mappings.
     */
    fun buildReconciliationState(
        document: ParsedImportDocument,
        existingAccounts: List<AccountEntity>,
        existingCustomCategories: List<CustomCategoryEntity>,
        rememberedAccountMappings: Map<String, Long> = emptyMap(),
        rememberedCategoryMappings: Map<String, String> = emptyMap(),
        defaultCurrency: String = "TZS"
    ): ReconciliationState {
        val drafts = document.drafts.filter { !it.isSampleRow }

        // 1. Reconcile Accounts (combine explicit sourceAccounts + all accounts referenced in drafts)
        val accountHintsByKey = linkedMapOf<String, SourceAccountHint>()
        document.sourceAccounts.forEach { hint ->
            val key = ImportNormalizer.canonicalKey(hint.name)
            if (key.isNotBlank() && key !in accountHintsByKey) {
                accountHintsByKey[key] = hint
            }
        }

        val accountUsageCount = mutableMapOf<String, Int>()
        val accountDisplayName = linkedMapOf<String, String>()
        val accountCurrencySeen = mutableMapOf<String, String>()

        fun registerAccountRef(rawName: String, currency: String) {
            val clean = ImportNormalizer.cleanDisplayName(rawName)
            if (clean.isBlank()) return
            val key = ImportNormalizer.canonicalKey(clean)
            accountUsageCount[key] = (accountUsageCount[key] ?: 0) + 1
            accountDisplayName.putIfAbsent(key, clean)
            accountCurrencySeen.putIfAbsent(key, currency)
        }

        drafts.forEach { d ->
            registerAccountRef(d.sourceAccountName, d.currency)
            if (d.type == "TRANSFER" && d.sourceToAccountName.isNotBlank()) {
                registerAccountRef(d.sourceToAccountName, d.currency)
            }
        }

        // Only include accounts that either appear in transactions OR were explicitly listed in sourceAccounts
        val allAccountKeys = (accountDisplayName.keys + accountHintsByKey.keys).distinct()
        val reconciledAccounts = allAccountKeys
            .filter { key -> (accountUsageCount[key] ?: 0) > 0 || document.sourceAccounts.size <= 40 }
            .map { key ->
                val hint = accountHintsByKey[key]
                val displayName = accountDisplayName[key] ?: hint?.name ?: key
                val count = accountUsageCount[key] ?: 0
                val curr = ImportNormalizer.normalizeCurrency(
                    hint?.currency?.ifBlank { null } ?: accountCurrencySeen[key],
                    defaultCurrency
                )
                val (infType, infGroup) = if (hint != null) {
                    hint.type to hint.group
                } else {
                    ImportNormalizer.inferAccountClassification(displayName)
                }

                // Check remembered mapping first, then score existing accounts
                val rememberedId = rememberedAccountMappings[key]
                val rememberedAcc = rememberedId?.let { id -> existingAccounts.firstOrNull { it.id == id } }

                var bestAcc: AccountEntity? = rememberedAcc
                var bestScore = if (rememberedAcc != null) 98 else 0
                var bestReason = if (rememberedAcc != null) "Remembered from previous import" else ""

                if (bestAcc == null) {
                    for (existing in existingAccounts) {
                        var (nameScore, nameReason) = ImportNormalizer.nameSimilarityScore(displayName, existing.name)
                        // Also match fixed starter account IDs (English/Swahili defaults & carrier aliases)
                        // so imports still resolve after renaming or language translation!
                        val starterAliases = com.example.domain.starter.StarterCatalog.aliasesForAccountSourceId(existing.sourceId)
                        for (alias in starterAliases) {
                            val (aliasScore, _) = ImportNormalizer.nameSimilarityScore(displayName, alias)
                            val cappedAliasScore = if (aliasScore >= 95) 94 else aliasScore
                            if (cappedAliasScore > nameScore) {
                                nameScore = cappedAliasScore
                                nameReason = "Matched starter account (${existing.name})"
                            }
                        }
                        if (nameScore == 0) continue
                        var score = nameScore
                        // Respect currency compatibility: penalize currency mismatch so we never auto-merge conflicting currencies!
                        val sameCurrency = existing.currency.equals(curr, ignoreCase = true)
                        if (!sameCurrency) score = (score - 25).coerceAtLeast(0)
                        if (score > bestScore) {
                            bestScore = score
                            bestAcc = existing
                            bestReason = if (sameCurrency) nameReason else "$nameReason (different currency: ${existing.currency})"
                        }
                    }
                }

                val autoUseExisting = bestAcc != null && bestScore >= 85 && bestAcc.currency.equals(curr, ignoreCase = true)

                AccountReconciliationItem(
                    sourceKey = key,
                    sourceName = displayName,
                    sourceCurrency = curr,
                    inferredType = infType,
                    inferredGroup = infGroup,
                    sourceDescription = hint?.description.orEmpty(),
                    transactionCount = count,
                    suggestedExistingAccountId = if (bestScore >= 65) bestAcc?.id else null,
                    suggestedExistingAccountName = if (bestScore >= 65) bestAcc?.name else null,
                    matchConfidence = bestScore,
                    matchReason = bestReason,
                    action = if (autoUseExisting) AccountReconciliationAction.USE_EXISTING else AccountReconciliationAction.CREATE_NEW,
                    selectedExistingAccountId = if (autoUseExisting) bestAcc?.id else null,
                    newAccountName = displayName,
                    newAccountType = infType,
                    newAccountGroup = infGroup,
                    newAccountCurrency = curr,
                    newAccountOpeningBalance = 0.0
                )
            }
            .sortedByDescending { it.transactionCount }

        // 2. Reconcile Categories & Subcategories (Strictly isolated: EXPENSE vs INCOME!)
        val expenseTree = getExistingCategoryTree("EXPENSE", existingCustomCategories)
        val incomeTree = getExistingCategoryTree("INCOME", existingCustomCategories)

        val (expenseCats, expenseSubs) = buildCategoryAndSubcategoryItems(
            type = "EXPENSE",
            drafts = drafts.filter { it.type == "EXPENSE" },
            existingTree = expenseTree,
            rememberedCategoryMappings = rememberedCategoryMappings
        )

        val (incomeCats, incomeSubs) = buildCategoryAndSubcategoryItems(
            type = "INCOME",
            drafts = drafts.filter { it.type == "INCOME" },
            existingTree = incomeTree,
            rememberedCategoryMappings = rememberedCategoryMappings
        )

        // 3. Reconcile Currencies
        val currencyCounts = mutableMapOf<String, Int>()
        drafts.forEach { d ->
            val code = d.currency.uppercase(Locale.ROOT)
            currencyCounts[code] = (currencyCounts[code] ?: 0) + 1
        }
        val currencies = currencyCounts.entries
            .sortedByDescending { it.value }
            .map { (code, count) ->
                CurrencyReconciliationItem(
                    sourceCode = code,
                    normalizedCode = ImportNormalizer.normalizeCurrency(code, defaultCurrency),
                    transactionCount = count,
                    wasAliased = false
                )
            }

        return ReconciliationState(
            accounts = reconciledAccounts,
            expenseCategories = expenseCats,
            incomeCategories = incomeCats,
            expenseSubcategories = expenseSubs,
            incomeSubcategories = incomeSubs,
            currencies = currencies
        )
    }

    private fun buildCategoryAndSubcategoryItems(
        type: String,
        drafts: List<ImportTransactionDraft>,
        existingTree: Map<String, List<String>>,
        rememberedCategoryMappings: Map<String, String>
    ): Pair<List<CategoryReconciliationItem>, List<SubcategoryReconciliationItem>> {
        val catCount = mutableMapOf<String, Int>()
        val catDisplay = linkedMapOf<String, String>()

        val subCount = mutableMapOf<String, Int>()
        val subMeta = linkedMapOf<String, Triple<String, String, String>>() // key -> (subDisplay, parentKey, parentDisplay)

        drafts.forEach { d ->
            val cName = ImportNormalizer.cleanDisplayName(d.sourceCategoryName)
            if (cName.isBlank()) return@forEach
            val cKey = ImportNormalizer.canonicalKey(cName)
            catCount[cKey] = (catCount[cKey] ?: 0) + 1
            catDisplay.putIfAbsent(cKey, cName)

            val sName = ImportNormalizer.cleanDisplayName(d.sourceSubcategoryName)
            if (sName.isNotBlank()) {
                val sKey = "$type|$cKey|${ImportNormalizer.canonicalKey(sName)}"
                subCount[sKey] = (subCount[sKey] ?: 0) + 1
                subMeta.putIfAbsent(sKey, Triple(sName, cKey, catDisplay[cKey] ?: cName))
            }
        }

        val existingCatNames = existingTree.keys.toList()
        val categoryItems = catDisplay.entries.map { (cKey, displayName) ->
            val memKey = "$type|$cKey"
            val rememberedName = rememberedCategoryMappings[memKey]
                ?.takeIf { mem -> existingCatNames.any { it.equals(mem, ignoreCase = true) } }

            var bestName: String? = rememberedName
            var bestScore = if (rememberedName != null) 98 else 0
            var bestReason = if (rememberedName != null) "Remembered from previous import" else ""

            if (bestName == null) {
                for (existingName in existingCatNames) {
                    val (score, reason) = ImportNormalizer.nameSimilarityScore(displayName, existingName)
                    if (score > bestScore) {
                        bestScore = score
                        bestName = existingName
                        bestReason = reason
                    }
                }
            }

            val autoUseExisting = bestName != null && bestScore >= 85
            CategoryReconciliationItem(
                sourceKey = cKey,
                sourceName = displayName,
                categoryType = type,
                transactionCount = catCount[cKey] ?: 0,
                suggestedExistingCategoryName = if (bestScore >= 65) bestName else null,
                matchConfidence = bestScore,
                matchReason = bestReason,
                action = if (autoUseExisting) CategoryReconciliationAction.USE_EXISTING else CategoryReconciliationAction.CREATE_NEW,
                selectedExistingCategoryName = if (autoUseExisting) bestName else null,
                newCategoryName = displayName
            )
        }.sortedByDescending { it.transactionCount }

        val catItemByKey = categoryItems.associateBy { it.sourceKey }

        val subcategoryItems = subMeta.entries.map { (sKey, triple) ->
            val (subDisplay, parentKey, parentDisplay) = triple
            val parentItem = catItemByKey[parentKey]
            val resolvedParentName = when (parentItem?.action) {
                CategoryReconciliationAction.USE_EXISTING -> parentItem.selectedExistingCategoryName ?: parentDisplay
                CategoryReconciliationAction.CREATE_NEW -> parentItem.newCategoryName.ifBlank { parentDisplay }
                else -> parentDisplay
            }
            val candidateSubs = existingTree.entries
                .firstOrNull { it.key.equals(resolvedParentName, ignoreCase = true) }
                ?.value
                .orEmpty()

            var bestSub: String? = null
            var bestScore = 0
            for (existingSub in candidateSubs) {
                val (score, _) = ImportNormalizer.nameSimilarityScore(subDisplay, existingSub)
                if (score > bestScore) {
                    bestScore = score
                    bestSub = existingSub
                }
            }

            val autoUseExisting = bestSub != null && bestScore >= 85
            SubcategoryReconciliationItem(
                sourceKey = sKey,
                sourceName = subDisplay,
                parentSourceKey = parentKey,
                parentSourceName = parentDisplay,
                categoryType = type,
                transactionCount = subCount[sKey] ?: 0,
                suggestedExistingSubcategoryName = if (bestScore >= 65) bestSub else null,
                matchConfidence = bestScore,
                action = if (autoUseExisting) CategoryReconciliationAction.USE_EXISTING else CategoryReconciliationAction.CREATE_NEW,
                selectedExistingSubcategoryName = if (autoUseExisting) bestSub else null,
                newSubcategoryName = subDisplay
            )
        }.sortedByDescending { it.transactionCount }

        return categoryItems to subcategoryItems
    }

    // =========================================================================
    // STAGE 5: VALIDATION & FAST O(1) BUCKET DUPLICATE DETECTION
    // =========================================================================

    private data class DupBucketKey(
        val dayBucket: Long,
        val amountCents: Long,
        val type: String
    )

    fun validateAndDetectDuplicates(
        drafts: List<ImportTransactionDraft>,
        reconciliation: ReconciliationState,
        existingTransactions: List<TransactionEntity>,
        existingAccounts: List<AccountEntity>
    ): List<ImportTransactionDraft> {
        val accReconByKey = reconciliation.accounts.associateBy { it.sourceKey }
        val expCatReconByKey = reconciliation.expenseCategories.associateBy { it.sourceKey }
        val incCatReconByKey = reconciliation.incomeCategories.associateBy { it.sourceKey }

        // Index existing transactions for O(1) duplicate lookup
        val existingByRef = mutableMapOf<String, TransactionEntity>()
        val existingBySourceId = mutableMapOf<String, TransactionEntity>()
        val existingBuckets = HashMap<DupBucketKey, MutableList<TransactionEntity>>(existingTransactions.size)

        existingTransactions.forEach { tx ->
            if (tx.referenceCode.isNotBlank()) existingByRef[tx.referenceCode.trim().lowercase(Locale.ROOT)] = tx
            if (!tx.sourceId.isNullOrBlank()) existingBySourceId[tx.sourceId.trim().lowercase(Locale.ROOT)] = tx
            val key = DupBucketKey(
                dayBucket = tx.dateMillis / 86_400_000L,
                amountCents = (abs(tx.amount) * 100.0).roundToLong(),
                type = tx.type.uppercase(Locale.ROOT)
            )
            existingBuckets.getOrPut(key) { mutableListOf() }.add(tx)
        }

        val existingAccountNamesById = existingAccounts.associate { it.id to it.name }

        // Track within-file identical signatures so repeated identical rows in same file are flagged gently
        val seenInFileKeys = HashSet<String>(drafts.size)

        return drafts.map { draft ->
            val issues = mutableListOf<ValidationIssue>()
            var dupStatus = DuplicateStatus.NEW
            var dupSummary: String? = null

            if (draft.isSampleRow) {
                issues.add(
                    ValidationIssue(
                        ValidationSeverity.INFO,
                        "SAMPLE_ROW",
                        "Template sample row — automatically excluded."
                    )
                )
                return@map draft.copy(
                    issues = issues,
                    duplicateStatus = DuplicateStatus.NEW,
                    duplicateMatchSummary = null,
                    isIncluded = false
                )
            }

            // 1. Date validation
            if (!draft.hasValidDate) {
                issues.add(
                    ValidationIssue(
                        ValidationSeverity.BLOCKING_ERROR,
                        "INVALID_DATE",
                        "Could not parse date '${draft.rawDateText}'."
                    )
                )
            }

            // 2. Amount validation
            when {
                draft.amount.isNaN() || draft.amount.isInfinite() || draft.amount < 0.0 -> {
                    issues.add(
                        ValidationIssue(
                            ValidationSeverity.BLOCKING_ERROR,
                            "INVALID_AMOUNT",
                            "Amount must be a valid non-negative number."
                        )
                    )
                }
                draft.amount == 0.0 -> {
                    issues.add(
                        ValidationIssue(
                            ValidationSeverity.WARNING,
                            "ZERO_AMOUNT",
                            "Zero-amount entry (milestone/journal note). Excluded by default; toggle to include."
                        )
                    )
                }
            }

            // 3. Account reconciliation check
            val srcAccKey = ImportNormalizer.canonicalKey(draft.sourceAccountName)
            val srcAccRecon = accReconByKey[srcAccKey]
            val resolvedAccountId: Long? = draft.overrideAccountId ?: when (srcAccRecon?.action) {
                AccountReconciliationAction.USE_EXISTING -> srcAccRecon.selectedExistingAccountId
                else -> null
            }
            val accountSkipped = draft.overrideAccountId == null && srcAccRecon?.action == AccountReconciliationAction.SKIP

            if (draft.overrideAccountId == null && srcAccKey.isBlank()) {
                issues.add(
                    ValidationIssue(
                        ValidationSeverity.BLOCKING_ERROR,
                        "MISSING_ACCOUNT",
                        "Row has no source account. Assign an account in Preview or skip this row."
                    )
                )
            } else if (draft.overrideAccountId == null &&
                srcAccRecon?.action == AccountReconciliationAction.USE_EXISTING &&
                srcAccRecon.selectedExistingAccountId == null
            ) {
                issues.add(
                    ValidationIssue(
                        ValidationSeverity.BLOCKING_ERROR,
                        "UNSELECTED_ACCOUNT",
                        "Account '${draft.sourceAccountName}' is set to Use Existing, but no target account is selected."
                    )
                )
            }

            // 4. Transfer destination validation
            var destSkipped = false
            if (draft.type == "TRANSFER") {
                val dstAccKey = ImportNormalizer.canonicalKey(draft.sourceToAccountName)
                val dstAccRecon = accReconByKey[dstAccKey]
                destSkipped = draft.overrideToAccountId == null && dstAccRecon?.action == AccountReconciliationAction.SKIP
                if (draft.overrideToAccountId == null && dstAccKey.isBlank()) {
                    issues.add(
                        ValidationIssue(
                            ValidationSeverity.BLOCKING_ERROR,
                            "MISSING_TRANSFER_DEST",
                            "Transfer is missing a destination account."
                        )
                    )
                } else {
                    val resolvedDstId = draft.overrideToAccountId ?: if (dstAccRecon?.action == AccountReconciliationAction.USE_EXISTING) {
                        dstAccRecon.selectedExistingAccountId
                    } else null
                    val sameExisting = resolvedAccountId != null && resolvedAccountId == resolvedDstId
                    val sameNewKey = resolvedAccountId == null && resolvedDstId == null && srcAccKey.isNotBlank() && srcAccKey == dstAccKey
                    if (sameExisting || sameNewKey) {
                        issues.add(
                            ValidationIssue(
                                ValidationSeverity.BLOCKING_ERROR,
                                "SAME_TRANSFER_ACCOUNTS",
                                "Transfer source and destination resolve to the same account."
                            )
                        )
                    }
                }
            }

            // 5. Category reconciliation check (skipped category excludes row)
            val catKey = ImportNormalizer.canonicalKey(draft.sourceCategoryName)
            val catRecon = when (draft.type) {
                "INCOME" -> incCatReconByKey[catKey]
                "EXPENSE" -> expCatReconByKey[catKey]
                else -> null
            }
            val categorySkipped = draft.overrideCategoryName == null && catRecon?.action == CategoryReconciliationAction.SKIP

            if (draft.type == "ADJUSTMENT") {
                issues.add(
                    ValidationIssue(
                        ValidationSeverity.WARNING,
                        "BALANCE_ADJUSTMENT",
                        "Balance adjustment ('Compensational Difference'). Excluded by default; toggle to include."
                    )
                )
            }

            // 6. Duplicate detection against existing ledger
            val refNorm = draft.referenceCode.trim().lowercase(Locale.ROOT)
            val uidNorm = draft.sourceUid?.trim()?.lowercase(Locale.ROOT).orEmpty()

            val exactMatch = when {
                uidNorm.isNotBlank() && existingBySourceId.containsKey(uidNorm) -> existingBySourceId[uidNorm]
                refNorm.isNotBlank() && existingByRef.containsKey(refNorm) -> existingByRef[refNorm]
                else -> null
            }

            if (exactMatch != null) {
                dupStatus = DuplicateStatus.CONFIRMED_DUPLICATE
                dupSummary = "Matches existing '${exactMatch.title}' (same reference/source ID)"
                issues.add(
                    ValidationIssue(
                        ValidationSeverity.WARNING,
                        "CONFIRMED_DUPLICATE",
                        dupSummary
                    )
                )
            } else if (draft.amount > 0.0 && draft.hasValidDate) {
                val bKey = DupBucketKey(
                    dayBucket = draft.dateMillis / 86_400_000L,
                    amountCents = (abs(draft.amount) * 100.0).roundToLong(),
                    type = draft.type.uppercase(Locale.ROOT)
                )
                val candidates = existingBuckets[bKey]
                val probable = candidates?.firstOrNull { ex ->
                    val sameAccount = resolvedAccountId == null ||
                        ex.fromAccountId == resolvedAccountId ||
                        ex.toAccountId == resolvedAccountId ||
                        ex.accountId == resolvedAccountId
                    val titleSimilar = ex.title.equals(draft.title, ignoreCase = true) ||
                        ImportNormalizer.fuzzyComparisonKey(ex.title) == ImportNormalizer.fuzzyComparisonKey(draft.title)
                    val catSimilar = ex.category.equals(draft.sourceCategoryName, ignoreCase = true)
                    sameAccount && (titleSimilar || catSimilar)
                }
                if (probable != null) {
                    dupStatus = DuplicateStatus.POSSIBLE_DUPLICATE
                    val accLabel = probable.fromAccountId?.let { existingAccountNamesById[it] } ?: ""
                    dupSummary = "Similar to existing '${probable.title}'${if (accLabel.isNotBlank()) " ($accLabel)" else ""}"
                    issues.add(
                        ValidationIssue(
                            ValidationSeverity.WARNING,
                            "POSSIBLE_DUPLICATE",
                            dupSummary
                        )
                    )
                } else {
                    // Check exact duplicate row inside same file (only when reference/uid or exact timestamp+title+amount match)
                    val fileSig = "${draft.dateMillis}|${(draft.amount * 100).roundToLong()}|${draft.type}|$srcAccKey|${draft.title.lowercase(Locale.ROOT)}"
                    if (!seenInFileKeys.add(fileSig)) {
                        dupStatus = DuplicateStatus.POSSIBLE_DUPLICATE
                        dupSummary = "Identical row appears more than once in this file"
                        issues.add(
                            ValidationIssue(
                                ValidationSeverity.INFO,
                                "IN_FILE_REPEAT",
                                dupSummary
                            )
                        )
                    }
                }
            }

            val hasBlocking = issues.any { it.severity == ValidationSeverity.BLOCKING_ERROR }
            val shouldInclude = when {
                accountSkipped || destSkipped || categorySkipped -> false
                hasBlocking -> false
                dupStatus == DuplicateStatus.CONFIRMED_DUPLICATE -> false
                else -> draft.isIncluded
            }

            draft.copy(
                issues = issues,
                duplicateStatus = dupStatus,
                duplicateMatchSummary = dupSummary,
                isIncluded = shouldInclude
            )
        }
    }

    /**
     * Resolves final effective category & subcategory names for a draft using ReconciliationState + per-row overrides.
     */
    fun resolveFinalCategoryAndSubcategory(
        draft: ImportTransactionDraft,
        reconciliation: ReconciliationState
    ): Pair<String, String> {
        if (draft.type == "TRANSFER") return "Transfers & Movements" to "Internal Account Transfer"
        if (draft.type == "ADJUSTMENT") return "Balance Adjustment" to ""

        val isIncome = draft.type == "INCOME"
        val catList = if (isIncome) reconciliation.incomeCategories else reconciliation.expenseCategories
        val subList = if (isIncome) reconciliation.incomeSubcategories else reconciliation.expenseSubcategories

        val catKey = ImportNormalizer.canonicalKey(draft.sourceCategoryName)
        val catItem = catList.firstOrNull { it.sourceKey == catKey }

        val finalCat = draft.overrideCategoryName?.takeIf { it.isNotBlank() } ?: when (catItem?.action) {
            CategoryReconciliationAction.USE_EXISTING -> catItem.selectedExistingCategoryName?.ifBlank { null }
                ?: catItem.newCategoryName.ifBlank { if (isIncome) "Other Income" else "Other Expenses" }
            CategoryReconciliationAction.CREATE_NEW -> catItem.newCategoryName.ifBlank {
                if (isIncome) "Other Income" else "Other Expenses"
            }
            CategoryReconciliationAction.UNASSIGNED -> if (isIncome) "Other Income" else "Other Expenses"
            CategoryReconciliationAction.SKIP -> ""
            null -> draft.sourceCategoryName.ifBlank { if (isIncome) "Other Income" else "Other Expenses" }
        }

        val subKey = "${if (isIncome) "INCOME" else "EXPENSE"}|$catKey|${ImportNormalizer.canonicalKey(draft.sourceSubcategoryName)}"
        val subItem = subList.firstOrNull { it.sourceKey == subKey }

        val finalSub = draft.overrideSubcategoryName ?: when (subItem?.action) {
            CategoryReconciliationAction.USE_EXISTING -> subItem.selectedExistingSubcategoryName.orEmpty()
            CategoryReconciliationAction.CREATE_NEW -> subItem.newSubcategoryName
            CategoryReconciliationAction.UNASSIGNED, CategoryReconciliationAction.SKIP -> ""
            null -> draft.sourceSubcategoryName
        }

        return finalCat to finalSub
    }

    /**
     * Computes the Stage 7 final pre-commit summary (exact counts, entities to create,
     * and net balance delta per account) before any DB write happens!
     */
    fun computeCommitPreview(
        drafts: List<ImportTransactionDraft>,
        reconciliation: ReconciliationState,
        existingAccounts: List<AccountEntity>
    ): ImportCommitPreview {
        val accById = existingAccounts.associateBy { it.id }
        val accReconByKey = reconciliation.accounts.associateBy { it.sourceKey }

        var expenses = 0
        var income = 0
        var transfers = 0
        var adjustments = 0
        var skipped = 0
        var dupsSkipped = 0
        var blockingErrors = 0
        var warnings = 0

        // accountDisplayName -> (netDelta, currency)
        val balanceImpacts = linkedMapOf<String, Pair<Double, String>>()

        fun resolveAccountDisplayAndCurrency(rawName: String, overrideId: Long?, fallbackCurr: String): Pair<String, String> {
            if (overrideId != null) {
                val acc = accById[overrideId]
                if (acc != null) return acc.name to acc.currency
            }
            val item = accReconByKey[ImportNormalizer.canonicalKey(rawName)]
            return when (item?.action) {
                AccountReconciliationAction.USE_EXISTING -> {
                    val acc = item.selectedExistingAccountId?.let { accById[it] }
                    if (acc != null) acc.name to acc.currency else item.sourceName to item.sourceCurrency
                }
                AccountReconciliationAction.CREATE_NEW -> item.newAccountName.ifBlank { item.sourceName } to item.newAccountCurrency
                else -> rawName.ifBlank { "Unassigned" } to fallbackCurr
            }
        }

        fun addDelta(accName: String, accCurr: String, txAmount: Double, txCurr: String, sign: Double) {
            val converted = if (txCurr.equals(accCurr, ignoreCase = true)) {
                txAmount
            } else {
                CurrencyService.convert(txAmount, txCurr, accCurr)
            }
            val prev = balanceImpacts[accName]?.first ?: 0.0
            balanceImpacts[accName] = (prev + sign * converted) to accCurr
        }

        drafts.forEach { d ->
            if (d.hasBlockingError) blockingErrors++
            if (d.hasWarning) warnings++

            if (!d.isIncluded) {
                skipped++
                if (d.duplicateStatus != DuplicateStatus.NEW) dupsSkipped++
                return@forEach
            }

            when (d.type) {
                "INCOME" -> {
                    income++
                    val (accName, accCurr) = resolveAccountDisplayAndCurrency(d.sourceAccountName, d.overrideAccountId, d.currency)
                    addDelta(accName, accCurr, d.amount, d.currency, +1.0)
                }
                "TRANSFER" -> {
                    transfers++
                    val (fromName, fromCurr) = resolveAccountDisplayAndCurrency(d.sourceAccountName, d.overrideAccountId, d.currency)
                    val (toName, toCurr) = resolveAccountDisplayAndCurrency(d.sourceToAccountName, d.overrideToAccountId, d.currency)
                    addDelta(fromName, fromCurr, d.amount + d.fee, d.currency, -1.0)
                    addDelta(toName, toCurr, d.amount, d.currency, +1.0)
                }
                "ADJUSTMENT" -> {
                    adjustments++
                    val (accName, accCurr) = resolveAccountDisplayAndCurrency(d.sourceAccountName, d.overrideAccountId, d.currency)
                    addDelta(accName, accCurr, d.amount, d.currency, +1.0)
                }
                else -> {
                    expenses++
                    val (accName, accCurr) = resolveAccountDisplayAndCurrency(d.sourceAccountName, d.overrideAccountId, d.currency)
                    addDelta(accName, accCurr, d.amount + d.fee, d.currency, -1.0)
                }
            }
        }

        val accountsToCreate = reconciliation.accounts.filter { it.action == AccountReconciliationAction.CREATE_NEW }
        val accountsToLink = reconciliation.accounts.count { it.action == AccountReconciliationAction.USE_EXISTING && it.selectedExistingAccountId != null }
        val categoriesToCreate = (reconciliation.expenseCategories + reconciliation.incomeCategories)
            .filter { it.action == CategoryReconciliationAction.CREATE_NEW }
        val subcategoriesToCreate = (reconciliation.expenseSubcategories + reconciliation.incomeSubcategories)
            .filter { it.action == CategoryReconciliationAction.CREATE_NEW }

        return ImportCommitPreview(
            totalRead = drafts.size,
            totalIncluded = expenses + income + transfers + adjustments,
            expenseCount = expenses,
            incomeCount = income,
            transferCount = transfers,
            adjustmentCount = adjustments,
            skippedCount = skipped,
            duplicatesSkippedCount = dupsSkipped,
            blockingErrorCount = blockingErrors,
            warningCount = warnings,
            accountsToLink = accountsToLink,
            accountsToCreate = accountsToCreate,
            categoriesToCreate = categoriesToCreate,
            subcategoriesToCreate = subcategoriesToCreate,
            netBalanceImpactByAccount = balanceImpacts
        )
    }
}
