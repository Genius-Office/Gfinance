package com.example.domain.reset

import com.example.data.local.AccountDao
import com.example.data.local.AccountEntity
import com.example.data.local.AllocationBucketDao
import com.example.data.local.AllocationBucketEntity
import com.example.data.local.AllocationGroupDao
import com.example.data.local.AllocationGroupEntity
import com.example.data.local.AllocationSubdivisionDao
import com.example.data.local.AllocationSubdivisionEntity
import com.example.domain.AppLanguage
import com.example.domain.CategoryRegistry
import com.example.domain.LanguageService
import com.example.domain.starter.StarterCatalog
import java.util.Locale

/**
 * Controlled, versioned catalog of GFinance's essential default workspace data.
 *
 * Delegates to [StarterCatalog] so fresh installations and Fresh-Start resets share
 * one exact set of 13 zero-balance Tanzanian starter accounts with fixed immutable IDs.
 */
object DefaultWorkspaceCatalog {

    const val CATALOG_VERSION = StarterCatalog.CATALOG_VERSION

    data class DefaultAccountSpec(
        val id: String,
        val name: String,
        val type: String,
        val group: String,
        val currency: String,
        val colorHex: String,
        val iconKey: String,
        val smsSenderIdsCsv: String,
        val description: String
    )

    val defaultAccountSpecs: List<DefaultAccountSpec> = StarterCatalog.defaultAccounts.map { s ->
        DefaultAccountSpec(
            id = s.id,
            name = s.nameEn,
            type = s.type,
            group = s.groupEn,
            currency = s.currency,
            colorHex = s.colorHex,
            iconKey = s.iconKey,
            smsSenderIdsCsv = s.smsSenderIdsCsv,
            description = if (s.isProtectedOthers) "Protected fallback account" else ""
        )
    }

    fun isDefaultAccount(account: AccountEntity): Boolean {
        return StarterCatalog.isStarterAccount(account)
    }

    fun totalBuiltInCategoryCount(): Int {
        return CategoryRegistry.expenseCategories.size +
            CategoryRegistry.incomeCategories.size +
            CategoryRegistry.otherCategories.size
    }

    fun totalBuiltInSubcategoryCount(): Int {
        return CategoryRegistry.expenseCategories.values.sumOf { it.size } +
            CategoryRegistry.incomeCategories.values.sumOf { it.size } +
            CategoryRegistry.otherCategories.values.sumOf { it.size }
    }

    /**
     * Ensures exactly one clean copy of each default account exists.
     * - Existing matching default accounts are updated in-place to clean default metadata & 0.0 opening balance
     *   (or recomputed balance if [recomputedBalancesById] supplies one for surviving transactions).
     * - Duplicate default accounts (if any) are removed safely.
     * - Missing default accounts are inserted once.
     */
    suspend fun ensureCleanDefaultAccounts(
        accountDao: AccountDao,
        baseCurrency: String = "TZS",
        preservedAccountIds: Set<Long> = emptySet(),
        recomputedBalancesById: Map<Long, Double> = emptyMap(),
        nowMillis: Long = System.currentTimeMillis(),
        language: AppLanguage = LanguageService.currentLanguage.value
    ): List<AccountEntity> {
        val current = accountDao.getAllAccountsList()
        val keptDefaults = mutableMapOf<String, AccountEntity>()

        for (spec in StarterCatalog.defaultAccounts) {
            val localizedName = spec.nameFor(language)
            val localizedGroup = spec.groupFor(language)
            val matches = current.filter { acc ->
                acc.sourceId == spec.id || spec.isDefaultName(acc.name)
            }
            if (matches.isNotEmpty()) {
                val primary = matches.firstOrNull { it.id in preservedAccountIds } ?: matches.first()
                // Remove accidental duplicates of the same default account unless referenced
                matches.forEach { dup ->
                    if (dup.id != primary.id && dup.id !in preservedAccountIds) {
                        accountDao.deleteAccount(dup)
                    }
                }
                val newBalance = recomputedBalancesById[primary.id] ?: 0.0
                val cleaned = primary.copy(
                    name = localizedName,
                    type = spec.type,
                    group = localizedGroup,
                    currency = primary.currency.ifBlank { baseCurrency },
                    currencyId = primary.currency.ifBlank { baseCurrency },
                    initialBalance = 0.0,
                    openingBalance = 0.0,
                    currentBalance = newBalance,
                    colorHex = spec.colorHex,
                    icon = spec.iconKey,
                    isHidden = false,
                    isActive = true,
                    isExcludedFromWealth = false,
                    description = if (spec.isProtectedOthers) "Protected fallback account" else "",
                    sourceId = spec.id,
                    phoneNumbersCsv = "",
                    accountNumbersCsv = "",
                    smsSenderIdsCsv = spec.smsSenderIdsCsv,
                    updatedAt = nowMillis
                )
                accountDao.updateAccount(cleaned)
                keptDefaults[spec.id] = cleaned
            } else {
                val fresh = AccountEntity(
                    name = localizedName,
                    type = spec.type,
                    group = localizedGroup,
                    currency = baseCurrency.ifBlank { spec.currency },
                    currencyId = baseCurrency.ifBlank { spec.currency },
                    initialBalance = 0.0,
                    openingBalance = 0.0,
                    currentBalance = 0.0,
                    colorHex = spec.colorHex,
                    icon = spec.iconKey,
                    isHidden = false,
                    isActive = true,
                    isExcludedFromWealth = false,
                    description = if (spec.isProtectedOthers) "Protected fallback account" else "",
                    sourceId = spec.id,
                    smsSenderIdsCsv = spec.smsSenderIdsCsv,
                    createdAt = nowMillis,
                    updatedAt = nowMillis
                )
                val insertedId = accountDao.insertAccount(fresh)
                keptDefaults[spec.id] = fresh.copy(id = insertedId)
            }
        }
        return accountDao.getAllAccountsList()
    }

    /**
     * Restores exactly one clean set of GFinance's default 50/30/20 allocation buckets,
     * hierarchical allocation groups, and subdivisions.
     */
    suspend fun restoreDefaultAllocationTemplates(
        bucketDao: AllocationBucketDao,
        groupDao: AllocationGroupDao,
        subdivisionDao: AllocationSubdivisionDao
    ) {
        bucketDao.clearAll()
        bucketDao.insertBuckets(
            listOf(
                AllocationBucketEntity(
                    name = "Living Needs & Essentials",
                    mode = "PERCENTAGE",
                    value = 50.0,
                    notes = "Rent, groceries, utilities, transit"
                ),
                AllocationBucketEntity(
                    name = "Personal & Lifestyle Wants",
                    mode = "PERCENTAGE",
                    value = 30.0,
                    notes = "Dining, leisure, apparel, self-care"
                ),
                AllocationBucketEntity(
                    name = "Wealth & Savings Acceleration",
                    mode = "PERCENTAGE",
                    value = 20.0,
                    notes = "Investments, emergency vault, goals"
                )
            )
        )

        subdivisionDao.deleteAllSubdivisions()
        groupDao.deleteAllGroups()

        val groupNeedsId = groupDao.insertGroup(
            AllocationGroupEntity(
                name = "Living Needs & Essentials",
                targetPercentage = 50.0,
                colorHex = "#047857",
                notes = "Fixed essentials, housing, nutrition & transit"
            )
        )
        val groupWantsId = groupDao.insertGroup(
            AllocationGroupEntity(
                name = "Personal & Lifestyle Wants",
                targetPercentage = 30.0,
                colorHex = "#1E3A8A",
                notes = "Discretionary lifestyle, dining & recreation"
            )
        )

        subdivisionDao.insertSubdivisions(
            listOf(
                AllocationSubdivisionEntity(
                    groupId = groupNeedsId,
                    name = "Rent & Housing",
                    percentageOfGroup = 50.0,
                    notes = "Primary residence lease & insurance"
                ),
                AllocationSubdivisionEntity(
                    groupId = groupNeedsId,
                    name = "Groceries & Supermarket",
                    percentageOfGroup = 30.0,
                    notes = "Weekly fresh food & household essentials"
                ),
                AllocationSubdivisionEntity(
                    groupId = groupNeedsId,
                    name = "Utilities, Transit & Healthcare",
                    percentageOfGroup = 20.0,
                    notes = "Electricity, internet, fuel & medicine"
                ),
                AllocationSubdivisionEntity(
                    groupId = groupWantsId,
                    name = "Dining Out & Coffee",
                    percentageOfGroup = 40.0,
                    notes = "Social dining, specialty cafes & treats"
                ),
                AllocationSubdivisionEntity(
                    groupId = groupWantsId,
                    name = "Entertainment & Subscriptions",
                    percentageOfGroup = 30.0,
                    notes = "Cinema, streaming platforms & events"
                ),
                AllocationSubdivisionEntity(
                    groupId = groupWantsId,
                    name = "Shopping & Personal Care",
                    percentageOfGroup = 30.0,
                    notes = "Wardrobe, grooming & wellness"
                )
            )
        )
    }
}
