package com.example.domain

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.ui.graphics.vector.ImageVector

enum class WidgetIconCategory(val title: String) {
    FINANCE("Finance"),
    LIFESTYLE("Lifestyle")
}

data class WidgetIconItem(
    val id: String,
    val name: String,
    val category: WidgetIconCategory,
    val icon: ImageVector,
    val description: String
)

enum class WidgetGreenColor(val id: String, val displayName: String, val hexColor: Long, val containerColor: Long) {
    FOREST_GREEN("forest_green", "Forest Green (Classic)", 0xFF1B5E20, 0xFF2E7D32),
    EMERALD("emerald", "Emerald Green (Vibrant)", 0xFF2E7D32, 0xFF388E3C),
    NEON_MINT("neon_mint", "Mint Green (Bright)", 0xFF00C853, 0xFF00E676),
    DEEP_JADE("deep_jade", "Deep Jade (Subtle)", 0xFF004D40, 0xFF00695C)
}

enum class WidgetButtonSize(val id: String, val displayName: String, val sizeDp: Int) {
    COMPACT("compact", "Compact (48dp)", 48),
    STANDARD("standard", "Standard (56dp)", 56),
    LARGE("large", "Large (64dp)", 64)
}

data class WidgetConfig(
    val isEnabled: Boolean = true,
    val showInAppFloatingButton: Boolean = true,
    val transparencyPercent: Int = 90, // 20% to 100% opacity
    val selectedIconId: String = "plus",
    val colorTheme: WidgetGreenColor = WidgetGreenColor.FOREST_GREEN,
    val buttonSize: WidgetButtonSize = WidgetButtonSize.STANDARD,
    val defaultAccountId: Long = 0L,
    val defaultAccountName: String = "Default Account",
    val defaultCategoryId: Long = 0L,
    val defaultCategoryName: String = "General",
    val defaultEntryType: String = "EXPENSE", // "EXPENSE" or "INCOME"
    val showQuickAmountPresets: Boolean = true,
    val enableHapticFeedback: Boolean = true,
    val defaultNote: String = "Daily Expense",
    val useDefaultNote: Boolean = false
) {
    val alphaFloat: Float
        get() = (transparencyPercent.coerceIn(20, 100) / 100f)
}

object WidgetIconRegistry {
    val allIcons: List<WidgetIconItem> = listOf(
        // Finance Icons
        WidgetIconItem("plus", "Quick Add (+)", WidgetIconCategory.FINANCE, Icons.Default.Add, "Universal quick addition"),
        WidgetIconItem("paid", "Cash & Paid ($)", WidgetIconCategory.FINANCE, Icons.Default.Paid, "Direct payment and cash transactions"),
        WidgetIconItem("wallet", "Wallet", WidgetIconCategory.FINANCE, Icons.Default.AccountBalanceWallet, "Personal wallet balance"),
        WidgetIconItem("receipt", "Expense Receipt", WidgetIconCategory.FINANCE, Icons.Default.ReceiptLong, "Bills, invoices, and expense slips"),
        WidgetIconItem("savings", "Piggy Bank / Savings", WidgetIconCategory.FINANCE, Icons.Default.Savings, "Emergency fund & personal savings"),
        WidgetIconItem("bank", "Bank Account", WidgetIconCategory.FINANCE, Icons.Default.AccountBalance, "Commercial bank transfers & checking"),
        WidgetIconItem("growth", "Growth & Income", WidgetIconCategory.FINANCE, Icons.Default.TrendingUp, "Salary, investment returns & gains"),
        WidgetIconItem("card", "Credit Card", WidgetIconCategory.FINANCE, Icons.Default.CreditCard, "Card payments & credit charges"),
        WidgetIconItem("money", "Currency / Coin", WidgetIconCategory.FINANCE, Icons.Default.MonetizationOn, "Physical currency and coins"),

        // Lifestyle Icons
        WidgetIconItem("shopping", "Shopping & Retail", WidgetIconCategory.LIFESTYLE, Icons.Default.ShoppingBag, "Clothing, gadgets & department stores"),
        WidgetIconItem("dining", "Restaurant & Dining", WidgetIconCategory.LIFESTYLE, Icons.Default.Restaurant, "Eating out, cafes & dinners"),
        WidgetIconItem("coffee", "Coffee & Snacks", WidgetIconCategory.LIFESTYLE, Icons.Default.LocalCafe, "Morning coffee, breakfast & bakeries"),
        WidgetIconItem("car", "Car & Fuel", WidgetIconCategory.LIFESTYLE, Icons.Default.DirectionsCar, "Gas, parking, rideshares & repairs"),
        WidgetIconItem("flight", "Travel & Vacation", WidgetIconCategory.LIFESTYLE, Icons.Default.Flight, "Airfare, hotels & holiday trips"),
        WidgetIconItem("fitness", "Gym & Fitness", WidgetIconCategory.LIFESTYLE, Icons.Default.FitnessCenter, "Gym subscriptions, sports & supplements"),
        WidgetIconItem("home", "Housing & Rent", WidgetIconCategory.LIFESTYLE, Icons.Default.Home, "Apartment rent, utilities & home care"),
        WidgetIconItem("gaming", "Gaming & Entertainment", WidgetIconCategory.LIFESTYLE, Icons.Default.SportsEsports, "Video games, streaming & movies"),
        WidgetIconItem("grocery", "Groceries & Market", WidgetIconCategory.LIFESTYLE, Icons.Default.LocalGroceryStore, "Weekly grocery stock & supermarkets"),
        WidgetIconItem("fastfood", "Fast Food & Takeout", WidgetIconCategory.LIFESTYLE, Icons.Default.Fastfood, "Quick bites, pizza & delivery")
    )

    fun getIconById(id: String): WidgetIconItem {
        return allIcons.find { it.id.equals(id, ignoreCase = true) } ?: allIcons.first()
    }
}
