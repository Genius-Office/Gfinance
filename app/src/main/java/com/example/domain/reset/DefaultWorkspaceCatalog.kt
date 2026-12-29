package com.example.domain.reset

import com.example.data.local.AccountDao
import com.example.data.local.AccountEntity
import com.example.data.local.AllocationBucketDao
import com.example.data.local.AllocationBucketEntity
import com.example.data.local.AllocationGroupDao
import com.example.data.local.AllocationGroupEntity
import com.example.data.local.AllocationSubdivisionDao
import com.example.data.local.AllocationSubdivisionEntity
import com.example.domain.CategoryRegistry
import java.util.Locale

/**
 * Controlled, versioned catalog of GFinance's essential default workspace data.
 *
 * Guarantees that resetting Accounts, Budgets/Allocations, or Custom Categories
 * leaves exactly ONE clean, non-duplicated set of default records without broken
 * parent-child links or stale balances.
 */
object DefaultWorkspaceCatalog {

    const val CATALOG_VERSION = 1

    data class DefaultAccountSpec(
        val name: String,
        val type: String,
        val group: String,
        val currency: String,
        val colorHex: String,
        val description: String
    )

    val defaultAccountSpecs: List<DefaultAccountSpec> = listOf(
        DefaultAccountSpec(
            name = "CRDB Main Checking",
            type = "CHECKING",
            group = "Banks",
            currency = "TZS",
            colorHex = "#1E3A8A",
            description = "Default bank checking account"
        ),
        DefaultAccountSpec(
            name = "NMB Savings Vault",
            type = "SAVINGS",
            group = "Savings",
            currency = "TZS",
            colorHex = "#047857",
            description = "Default savings account"
        ),
        DefaultAccountSpec(
            name = "M-Pesa / Tigo Pesa Wallet",
            type = "CASH",
            group = "Mobile Money",
            currency = "TZS",
            colorHex = "#D97706",
            description = "Default mobile money wallet"
        ),
        DefaultAccountSpec(
            name = "DSE Index Investment Portfolio",
            type = "INVESTMENT",
            group = "Investments",
            currency = "TZS",
            colorHex = "#3B82F6",
            description = "Default investment portfolio"
        ),
        DefaultAccountSpec(
            name = "Physical Cash Wallet",
            type = "CASH",
            group = "Cash",
            currency = "TZS",
            colorHex = "#475569",
            description = "Default physical cash wallet"
        )
    )

    private val defaultAccountNamesLower: Set<String> =
        defaultAccountSpecs.map { it.name.lowercase(Locale.ROOT) }.toSet()

    fun isDefaultAccount(account: AccountEntity): Boolean {
        return account.name.trim().lowercase(Locale.ROOT) in defaultAccountNamesLower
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
        nowMillis: Long = System.currentTimeMillis()
    ): List<AccountEntity> {
        val current = accountDao.getAllAccountsList()
        val keptDefaults = mutableMapOf<String, AccountEntity>()

        for (spec in defaultAccountSpecs) {
            val key = spec.name.lowercase(Locale.ROOT)
            val matches = current.filter { it.name.trim().lowercase(Locale.ROOT) == key }
            if (matches.isNotEmpty()) {
                val primary = matches.firstOrNull { it.id in preservedAccountIds } ?: matches.first()
                // Remove accidental duplicates of the same default account unless referenced
                matches.dropWhile { it.id == primary.id }.forEach { dup ->
                    if (dup.id != primary.id && dup.id !in preservedAccountIds) {
                        accountDao.deleteAccount(dup)
                    }
                }
                val newBalance = recomputedBalancesById[primary.id] ?: 0.0
                val cleaned = primary.copy(
                    name = spec.name,
                    type = spec.type,
                    group = spec.group,
                    currency = primary.currency.ifBlank { baseCurrency },
                    currencyId = primary.currency.ifBlank { baseCurrency },
                    initialBalance = 0.0,
                    openingBalance = 0.0,
                    currentBalance = newBalance,
                    colorHex = spec.colorHex,
                    isHidden = false,
                    isActive = true,
                    isExcludedFromWealth = false,
                    description = spec.description,
                    phoneNumbersCsv = "",
                    accountNumbersCsv = "",
                    smsSenderIdsCsv = "",
                    updatedAt = nowMillis
                )
                accountDao.updateAccount(cleaned)
                keptDefaults[key] = cleaned
            } else {
                val fresh = AccountEntity(
                    name = spec.name,
                    type = spec.type,
                    group = spec.group,
                    currency = baseCurrency.ifBlank { spec.currency },
                    currencyId = baseCurrency.ifBlank { spec.currency },
                    initialBalance = 0.0,
                    openingBalance = 0.0,
                    currentBalance = 0.0,
                    colorHex = spec.colorHex,
                    isHidden = false,
                    isActive = true,
                    isExcludedFromWealth = false,
                    description = spec.description,
                    createdAt = nowMillis,
                    updatedAt = nowMillis
                )
                val insertedId = accountDao.insertAccount(fresh)
                keptDefaults[key] = fresh.copy(id = insertedId)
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
