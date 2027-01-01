package com.example.domain.catalog

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.AttachMoney
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.BusinessCenter
import androidx.compose.material.icons.filled.CardGiftcard
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.CreditCard
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.Flight
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LocalAtm
import androidx.compose.material.icons.filled.LocalCafe
import androidx.compose.material.icons.filled.LocalHospital
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.Pets
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.filled.Savings
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.ShoppingBag
import androidx.compose.material.icons.filled.Smartphone
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Store
import androidx.compose.material.icons.filled.Subscriptions
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.filled.Work
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import com.example.data.local.AccountEntity
import com.example.data.local.BudgetEntity
import com.example.data.local.CustomCategoryEntity
import com.example.data.local.GoalEntity
import com.example.data.local.NextExpenseEntity
import com.example.data.local.TransactionEntity
import com.example.domain.DataEntryConfig
import com.example.domain.SmsSensorConfig
import com.example.domain.WidgetConfig
import java.util.Locale

data class CatalogIconOption(
    val key: String,
    val label: String,
    val icon: ImageVector
)

data class CatalogVisualMetadata(
    val iconKey: String = "",
    val colorHex: String = "",
    val isHidden: Boolean = false
)

enum class AccountSortMode(val id: String, val label: String) {
    MY_ORDER("MY_ORDER", "My order"),
    NAME_AZ("NAME_AZ", "Name A to Z"),
    MOST_USED("MOST_USED", "Most used"),
    LAST_USED("LAST_USED", "Last used"),
    HIGHEST_BALANCE("HIGHEST_BALANCE", "Highest balance");

    companion object {
        fun fromId(raw: String?): AccountSortMode {
            if (raw.isNullOrBlank()) return MY_ORDER
            return entries.firstOrNull { it.id.equals(raw.trim(), ignoreCase = true) } ?: MY_ORDER
        }
    }
}

enum class AffectedLinkPolicy {
    REASSIGN,
    REMOVE
}

data class CatalogCategoryItem(
    val name: String,
    val type: String, // "EXPENSE" or "INCOME"
    val iconKey: String,
    val colorHex: String,
    val isHidden: Boolean,
    val isCustom: Boolean,
    val isProtectedOthers: Boolean,
    val isProtectedFees: Boolean,
    val entryCount: Int,
    val subcategories: List<CatalogSubcategoryItem>
)

data class CatalogSubcategoryItem(
    val name: String,
    val parentCategory: String,
    val type: String,
    val iconKey: String,
    val colorHex: String,
    val isHidden: Boolean,
    val entryCount: Int
)

data class DeletionImpactPreview(
    val targetLabel: String,
    val destinationLabel: String,
    val entriesCount: Int = 0,
    val transfersCount: Int = 0,
    val selfTransfersWithDestinationCount: Int = 0,
    val budgetsCount: Int = 0,
    val goalsCount: Int = 0,
    val recurringCount: Int = 0,
    val smsMappingsCount: Int = 0,
    val affectedSubcategoriesCount: Int = 0,
    val openingBalanceToMove: Double = 0.0,
    val currency: String = "TZS"
) {
    val hasSecondaryLinks: Boolean
        get() = budgetsCount > 0 || goalsCount > 0 || recurringCount > 0 || smsMappingsCount > 0
}

data class MergePreview(
    val sourceLabel: String,
    val targetLabel: String,
    val entriesCount: Int = 0,
    val transfersBetweenCount: Int = 0,
    val budgetsCount: Int = 0,
    val goalsCount: Int = 0,
    val recurringCount: Int = 0,
    val subcategoriesToMergeCount: Int = 0,
    val balanceToMove: Double = 0.0,
    val currency: String = "TZS"
)

data class CatalogOperationUndoSnapshot(
    val id: Long = System.nanoTime(),
    val description: String,
    val deletedAccounts: List<AccountEntity> = emptyList(),
    val modifiedAccountsOriginal: List<AccountEntity> = emptyList(),
    val createdAccountIdsToDelete: List<Long> = emptyList(),
    val modifiedTransactionsOriginal: List<TransactionEntity> = emptyList(),
    val deletedBudgets: List<BudgetEntity> = emptyList(),
    val modifiedBudgetsOriginal: List<BudgetEntity> = emptyList(),
    val modifiedGoalsOriginal: List<GoalEntity> = emptyList(),
    val deletedNextExpenses: List<NextExpenseEntity> = emptyList(),
    val modifiedNextExpensesOriginal: List<NextExpenseEntity> = emptyList(),
    val deletedCustomCategories: List<CustomCategoryEntity> = emptyList(),
    val modifiedCustomCategoriesOriginal: List<CustomCategoryEntity> = emptyList(),
    val createdCustomCategoryIdsToDelete: List<Long> = emptyList(),
    val catalogPrefsJsonBefore: String? = null,
    val accountOrderIdsBefore: List<Long>? = null,
    val smsConfigBefore: SmsSensorConfig? = null,
    val widgetConfigBefore: WidgetConfig? = null,
    val dataEntryConfigBefore: DataEntryConfig? = null
)

data class CatalogOperationResult(
    val success: Boolean,
    val message: String,
    val undoSnapshot: CatalogOperationUndoSnapshot? = null
)

object CatalogPalette {
    val colorOptions: List<String> = listOf(
        "#1E3A8A",
        "#047857",
        "#D97706",
        "#DC2626",
        "#7C3AED",
        "#0891B2",
        "#DB2777",
        "#4F46E5",
        "#059669",
        "#EA580C",
        "#0284C7",
        "#65A30D",
        "#9333EA",
        "#B91C1C",
        "#334155",
        "#0F766E"
    )

    val accountIcons: List<CatalogIconOption> = listOf(
        CatalogIconOption("wallet", "Wallet", Icons.Filled.AccountBalanceWallet),
        CatalogIconOption("bank", "Bank", Icons.Filled.AccountBalance),
        CatalogIconOption("mobile", "Mobile Money", Icons.Filled.Smartphone),
        CatalogIconOption("cash", "Cash", Icons.Filled.LocalAtm),
        CatalogIconOption("savings", "Savings", Icons.Filled.Savings),
        CatalogIconOption("card", "Card", Icons.Filled.CreditCard),
        CatalogIconOption("invest", "Investments", Icons.AutoMirrored.Filled.TrendingUp),
        CatalogIconOption("business", "Business", Icons.Filled.Store),
        CatalogIconOption("work", "Salary", Icons.Filled.Work),
        CatalogIconOption("payments", "Payments", Icons.Filled.Payments),
        CatalogIconOption("global", "Foreign", Icons.Filled.Public),
        CatalogIconOption("other", "Other", Icons.Filled.Category)
    )

    val categoryIcons: List<CatalogIconOption> = listOf(
        CatalogIconOption("food", "Food", Icons.Filled.Restaurant),
        CatalogIconOption("coffee", "Coffee", Icons.Filled.LocalCafe),
        CatalogIconOption("home", "Home", Icons.Filled.Home),
        CatalogIconOption("utilities", "Utilities", Icons.Filled.Bolt),
        CatalogIconOption("wifi", "Internet", Icons.Filled.Wifi),
        CatalogIconOption("transport", "Transport", Icons.Filled.DirectionsCar),
        CatalogIconOption("shopping", "Shopping", Icons.Filled.ShoppingBag),
        CatalogIconOption("health", "Health", Icons.Filled.LocalHospital),
        CatalogIconOption("fitness", "Fitness", Icons.Filled.FitnessCenter),
        CatalogIconOption("entertainment", "Leisure", Icons.Filled.Movie),
        CatalogIconOption("subscriptions", "Digital", Icons.Filled.Subscriptions),
        CatalogIconOption("travel", "Travel", Icons.Filled.Flight),
        CatalogIconOption("education", "Education", Icons.Filled.School),
        CatalogIconOption("gifts", "Gifts", Icons.Filled.CardGiftcard),
        CatalogIconOption("fees", "Fees", Icons.AutoMirrored.Filled.ReceiptLong),
        CatalogIconOption("salary", "Salary", Icons.Filled.AttachMoney),
        CatalogIconOption("bonus", "Bonus", Icons.Filled.Star),
        CatalogIconOption("side_hustle", "Business", Icons.Filled.BusinessCenter),
        CatalogIconOption("savings", "Savings", Icons.Filled.Savings),
        CatalogIconOption("pets", "Pets", Icons.Filled.Pets),
        CatalogIconOption("tools", "Maintenance", Icons.Filled.Build),
        CatalogIconOption("phone", "Phone", Icons.Filled.PhoneAndroid),
        CatalogIconOption("favorite", "Personal", Icons.Filled.Favorite),
        CatalogIconOption("other", "Other", Icons.Filled.Category)
    )

    private val allIconsByKey: Map<String, ImageVector> =
        (accountIcons + categoryIcons).associate { it.key to it.icon }

    fun iconForKey(key: String, fallback: ImageVector = Icons.Filled.Category): ImageVector {
        val clean = key.trim().lowercase(Locale.ROOT)
        return allIconsByKey[clean] ?: fallback
    }

    fun defaultAccountIconKey(account: AccountEntity): String {
        if (account.icon.isNotBlank() && allIconsByKey.containsKey(account.icon.lowercase(Locale.ROOT))) {
            return account.icon.lowercase(Locale.ROOT)
        }
        val lower = "${account.name} ${account.type} ${account.group}".lowercase(Locale.ROOT)
        return when {
            lower.contains("cash") || lower.contains("hand") -> "cash"
            lower.contains("mpesa") || lower.contains("m-pesa") || lower.contains("halopesa") ||
                lower.contains("airtel") || lower.contains("tigo") || lower.contains("yas") ||
                lower.contains("mobile") || lower.contains("network") -> "mobile"
            lower.contains("saving") || lower.contains("vault") -> "savings"
            lower.contains("invest") || lower.contains("stock") || lower.contains("utt") -> "invest"
            lower.contains("card") || lower.contains("credit") -> "card"
            lower.contains("bank") || lower.contains("crdb") || lower.contains("nmb") || lower.contains("nbc") -> "bank"
            lower.contains("others") -> "other"
            else -> "wallet"
        }
    }

    fun defaultCategoryIconKey(name: String, type: String): String {
        val lower = name.trim().lowercase(Locale.ROOT)
        return when {
            lower.contains("food") || lower.contains("grocer") || lower.contains("dining") || lower.contains("restaurant") -> "food"
            lower.contains("coffee") || lower.contains("snack") -> "coffee"
            lower.contains("home") || lower.contains("rent") || lower.contains("housing") -> "home"
            lower.contains("utilit") || lower.contains("electric") || lower.contains("water") -> "utilities"
            lower.contains("internet") || lower.contains("wifi") -> "wifi"
            lower.contains("transport") || lower.contains("fuel") || lower.contains("car") || lower.contains("taxi") -> "transport"
            lower.contains("shop") || lower.contains("cloth") || lower.contains("apparel") -> "shopping"
            lower.contains("health") || lower.contains("medical") || lower.contains("pharmacy") -> "health"
            lower.contains("fitness") || lower.contains("gym") || lower.contains("personal") -> "fitness"
            lower.contains("entertain") || lower.contains("movie") || lower.contains("leisure") -> "entertainment"
            lower.contains("stream") || lower.contains("subscri") || lower.contains("digital") -> "subscriptions"
            lower.contains("travel") || lower.contains("flight") -> "travel"
            lower.contains("educat") || lower.contains("book") || lower.contains("school") -> "education"
            lower.contains("gift") || lower.contains("charit") -> "gifts"
            lower.contains("fee") || lower.contains("charge") || lower.contains("levy") -> "fees"
            lower.contains("salary") || lower.contains("wage") -> "salary"
            lower.contains("bonus") || lower.contains("incentive") -> "bonus"
            lower.contains("hustle") || lower.contains("freelance") || lower.contains("business") -> "side_hustle"
            lower.contains("saving") || lower.contains("invest") || lower.contains("dividend") -> "savings"
            lower.contains("pet") -> "pets"
            lower.contains("maint") || lower.contains("repair") -> "tools"
            lower.contains("phone") || lower.contains("mobile") || lower.contains("airtime") -> "phone"
            type.equals("INCOME", ignoreCase = true) -> "salary"
            else -> "other"
        }
    }

    fun defaultCategoryColorHex(name: String, type: String): String {
        val lower = name.trim().lowercase(Locale.ROOT)
        return when {
            lower == "others" || lower == "other expenses" || lower == "other income" -> "#334155"
            lower.contains("fee") -> "#D97706"
            lower.contains("food") -> "#EA580C"
            lower.contains("home") || lower.contains("utilit") -> "#0284C7"
            lower.contains("transport") -> "#4F46E5"
            lower.contains("personal") || lower.contains("health") -> "#DB2777"
            lower.contains("entertain") -> "#7C3AED"
            lower.contains("salary") -> "#047857"
            lower.contains("bonus") -> "#059669"
            lower.contains("hustle") -> "#0891B2"
            type.equals("INCOME", ignoreCase = true) -> "#059669"
            else -> {
                val idx = (lower.hashCode() and 0x7FFFFFFF) % colorOptions.size
                colorOptions[idx]
            }
        }
    }

    fun parseColor(hex: String, fallback: Color = Color(0xFF1E3A8A)): Color {
        return try {
            val cleaned = hex.trim().removePrefix("#")
            val parsed = when (cleaned.length) {
                6 -> ("FF$cleaned").toLong(16)
                8 -> cleaned.toLong(16)
                else -> return fallback
            }
            Color(parsed)
        } catch (_: Exception) {
            fallback
        }
    }
}
