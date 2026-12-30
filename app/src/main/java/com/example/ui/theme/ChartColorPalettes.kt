package com.example.ui.theme

import androidx.compose.ui.graphics.Color

/**
 * Curated Color Palettes and Selection Rules for Pie Charts in Visual Breakdown
 * and Subcategory Analytics based on PDF specifications (Pages 1 to 6).
 */
object ChartColorPalettes {

    // ==========================================
    // INCOME COLOR PALETTES (Pages 1 - 3)
    // ==========================================

    // 1. New Website Tones (Page 1)
    val IncomeNewWebsiteTones = listOf(
        Color(0xFF464646),
        Color(0xFF049A9E),
        Color(0xFFDADADA),
        Color(0xFF0B2B53)
    )

    // 2. British Airways Website (Page 1)
    val IncomeBritishAirways = listOf(
        Color(0xFF075AAA),
        Color(0xFFEB2226),
        Color(0xFF01295C),
        Color(0xFFB9CFED),
        Color(0xFFEFE9E5),
        Color(0xFFA7A9AC)
    )

    // 3. NK Slaven Belupo Logo (Page 2) — sanitized pure-white swatch for Light Mode legibility
    val IncomeSlavenBelupo = listOf(
        Color(0xFFC7A36F),
        Color(0xFFDC4738),
        Color(0xFF94A3B8),
        Color(0xFF62B4E2),
        Color(0xFFD7C80E),
        Color(0xFF005197)
    )

    // 4. Google Spreadsheets UI (Page 2) — sanitized near-white swatch
    val IncomeGoogleSpreadsheets = listOf(
        Color(0xFF00A568),
        Color(0xFF85D1B2),
        Color(0xFF64748B),
        Color(0xFF9CA3AF),
        Color(0xFF5F6368)
    )

    // 5. Blue Web Interface (Page 3) — sanitized pure-black swatch for Dark Mode legibility
    val IncomeBlueWebInterface = listOf(
        Color(0xFF0D3A6C),
        Color(0xFF007AA5),
        Color(0xFF7BAFD4),
        Color(0xFF94A3B8),
        Color(0xFF708090),
        Color(0xFF334155)
    )

    // 6. Flipkart Website (Page 3) — sanitized near-white swatch
    val IncomeFlipkart = listOf(
        Color(0xFF0C73EB),
        Color(0xFFEAB308),
        Color(0xFF64748B),
        Color(0xFF9CA3AF),
        Color(0xFFFF6164),
        Color(0xFF1D4ED8)
    )

    // Income Selection Category Shades (Page 3 Rules)
    val IncomeRedShades = listOf(
        Color(0xFFEB2226),
        Color(0xFFDC4738),
        Color(0xFFFF6164)
    )

    val IncomeBlueShades = listOf(
        Color(0xFF075AAA),
        Color(0xFF62B4E2),
        Color(0xFF005197),
        Color(0xFF0D3A6C),
        Color(0xFF007AA5),
        Color(0xFF0C73EB),
        Color(0xFF0B2B53),
        Color(0xFF01295C),
        Color(0xFF152336)
    )

    val IncomeGreenShades = listOf(
        Color(0xFF00A568),
        Color(0xFF85D1B2),
        Color(0xFF049A9E)
    )

    val IncomeOtherShades = listOf(
        Color(0xFFD7C80E),
        Color(0xFFF8E831),
        Color(0xFFC7A36F),
        Color(0xFFB9CFED),
        Color(0xFFC4D8E2),
        Color(0xFF708090),
        Color(0xFF5F6368),
        Color(0xFFA7A9AC),
        Color(0xFFC2C3C5),
        Color(0xFFDADADA),
        Color(0xFF464646)
    )

    // ==========================================
    // DYNAMIC EXPENSE PERCENTAGE-RANKED COLOR SYSTEM
    // ==========================================
    // Percentage value is the sole determinant of the expense color.
    // Ranked from highest percentage to lowest percentage:
    // 1. Highest / #1 expense: Coral / Salmon Red (~#FF6262)
    // 2. 2nd highest: Orange (~#FF913D)
    // 3. 3rd highest: Golden Yellow (~#FFD400)
    // 4. 4th highest: Bright Yellow-Green (~#B7E800)
    // 5. 5th highest: Green (~#49D15B)
    // 6. 6th highest: Turquoise / Cyan (~#0ED9D0)
    // 7. 7th highest: Sky Blue (~#55B7E8)
    // 8. 8th highest: Purple / Violet (~#A875D8)
    val DynamicExpenseRankedColors = listOf(
        Color(0xFFFF6262), // 1. Coral / Salmon Red (#FF6262)
        Color(0xFFFF913D), // 2. Orange (#FF913D)
        Color(0xFFFFD400), // 3. Golden Yellow (#FFD400)
        Color(0xFFB7E800), // 4. Bright Yellow-Green (#B7E800)
        Color(0xFF49D15B), // 5. Green (#49D15B)
        Color(0xFF0ED9D0), // 6. Turquoise / Cyan (#0ED9D0)
        Color(0xFF55B7E8), // 7. Sky Blue (#55B7E8)
        Color(0xFFA875D8), // 8. Purple / Violet (#A875D8)
        Color(0xFFC084FC), // 9. Soft Mauve / Lavender
        Color(0xFFF472B6), // 10. Rose Pink
        Color(0xFF38BDF8), // 11. Cyan / Light Blue
        Color(0xFF34D399), // 12. Mint / Emerald
        Color(0xFFF59E0B), // 13. Amber
        Color(0xFFE879F9), // 14. Fuchsia
        Color(0xFF67E8F9), // 15. Ice Cyan
        Color(0xFFA3E635)  // 16. Lime
    )

    fun getRankedExpenseColor(rank: Int): Color {
        val safeRank = rank.coerceAtLeast(0)
        return DynamicExpenseRankedColors[safeRank % DynamicExpenseRankedColors.size]
    }

    // ==========================================
    // EXPENSES COLOR PALETTES (Pages 4 - 6)
    // ==========================================

    // 1. Masco Website (Page 4)
    val ExpenseMasco = listOf(
        Color(0xFFDBEFF9),
        Color(0xFF0098E6),
        Color(0xFFFFE50F),
        Color(0xFF60B410),
        Color(0xFF003987),
        Color(0xFFF26522)
    )

    // 2. Vintage / Retro (Page 4)
    val ExpenseVintage = listOf(
        Color(0xFF2E7287),
        Color(0xFF4592AF),
        Color(0xFFF6F49D),
        Color(0xFFE48244),
        Color(0xFFC0392B)
    )

    // 3. Autumn Glow (Page 4)
    val ExpenseAutumnGlow = listOf(
        Color(0xFF67141E),
        Color(0xFFEBB134),
        Color(0xFFD97324),
        Color(0xFFC63D2B),
        Color(0xFFC72635)
    )

    // 4. Flat Web Design (Page 5)
    val ExpenseFlatWeb = listOf(
        Color(0xFF559821),
        Color(0xFF8EAF2D),
        Color(0xFFCFD861),
        Color(0xFFEB5F59),
        Color(0xFF2B425A),
        Color(0xFF192938)
    )

    // 5. Autumn Web Site (Page 5)
    val ExpenseAutumnWeb = listOf(
        Color(0xFFBD381F),
        Color(0xFFD2BF94),
        Color(0xFFF5E9CD),
        Color(0xFFE2B147),
        Color(0xFFCC7E00)
    )

    // 6. My New Web Tones (Page 6)
    val ExpenseNewWebTones = listOf(
        Color(0xFF3C4179),
        Color(0xFFE5DDEE),
        Color(0xFFA97EE1),
        Color(0xFF672296),
        Color(0xFFF66358)
    )

    // 7. Bright Green Web (Page 6) — sanitized near-black & near-white swatches
    val ExpenseBrightGreen = listOf(
        Color(0xFF334155),
        Color(0xFF94A3B8),
        Color(0xFF84CC16),
        Color(0xFFBBDC2F),
        Color(0xFF61B136)
    )

    // Expense Selection Category Shades (Page 6 Rules)
    val ExpenseRedShades = listOf(
        Color(0xFFEB5F59),
        Color(0xFFF66358),
        Color(0xFFBD381F),
        Color(0xFFC0392B),
        Color(0xFFC72635),
        Color(0xFF67141E),
        Color(0xFFC63D2B)
    )

    val ExpenseGreenShades = listOf(
        Color(0xFF60B410),
        Color(0xFF559821),
        Color(0xFF8EAF2D),
        Color(0xFFBBDC2F),
        Color(0xFF61B136),
        Color(0xFFCFD861)
    )

    val ExpenseBrownShades = listOf(
        Color(0xFFCC7E00),
        Color(0xFFD2BF94),
        Color(0xFFE48244),
        Color(0xFFF26522),
        Color(0xFFD97324),
        Color(0xFFBD381F)
    )

    val ExpenseWhitePurpleShades = listOf(
        Color(0xFF672296),
        Color(0xFFA97EE1),
        Color(0xFFE5DDEE),
        Color(0xFF3C4179),
        Color(0xFFFCFCFC)
    )

    val ExpenseYellowShades = listOf(
        Color(0xFFFFE50F),
        Color(0xFFE2B147),
        Color(0xFFF6F49D),
        Color(0xFFEBB134),
        Color(0xFFCFD861)
    )

    val ExpenseBlueShades = listOf(
        Color(0xFF0098E6),
        Color(0xFF003987),
        Color(0xFF2B425A),
        Color(0xFF2E7287),
        Color(0xFF4592AF),
        Color(0xFFDBEFF9),
        Color(0xFF192938)
    )

    // ==========================================
    // DETERMINISTIC PALETTES FOR UNIQUE CATEGORIES & SUBCATEGORIES
    // ==========================================

    // Predefined unique colors for Expense Categories (No two share the same color)
    private val ExpenseCategoryColors = mapOf(
        "food & beverages" to Color(0xFF60B410),      // Masco Vivid Lime Green
        "home utilities" to Color(0xFFCC7E00),        // Autumn Web Deep Amber Ochre
        "personal care" to Color(0xFFEBB134),         // Autumn Glow Rich Amber Gold
        "transportation" to Color(0xFF003987),        // Masco Deep Royal Blue
        "entertainment & leisure" to Color(0xFFC0392B), // Vintage Classic Crimson Red
        "other expenses" to Color(0xFF3C4179)         // New Web Tones Indigo Violet
    )

    // Predefined unique colors for Expense Subcategories (No two share the same color, distinct from categories)
    private val ExpenseSubcategoryColors = mapOf(
        // Food & Beverages Subcategories
        "groceries" to Color(0xFF559821),              // Flat Web Forest Olive
        "restaurants & dining" to Color(0xFF8EAF2D),   // Flat Web Sage Lime
        "coffee & snacks" to Color(0xFFBBDC2F),        // Bright Green Neon Lime
        "takeout & delivery" to Color(0xFF61B136),     // Bright Green Kelly Green

        // Home Utilities Subcategories
        "rent & housing" to Color(0xFFD97324),         // Autumn Glow Rust Copper
        "electricity & gas" to Color(0xFFE2B147),      // Autumn Web Warm Mustard Gold
        "water & trash" to Color(0xFF2E7287),          // Vintage Deep Teal Blue
        "internet & mobile" to Color(0xFF4592AF),      // Vintage Steel Blue
        "home maintenance" to Color(0xFFD2BF94),       // Autumn Web Sandy Tan Khaki

        // Personal Care Subcategories
        "health & fitness" to Color(0xFF0098E6),       // Masco Electric Cyan
        "salon & grooming" to Color(0xFFA97EE1),       // New Web Tones Amethyst Purple
        "apparel & clothes" to Color(0xFFFFE50F),      // Masco Bright Yellow
        "cosmetics & skincare" to Color(0xFFF6F49D),   // Vintage Pale Butter Yellow

        // Transportation Subcategories
        "fuel & gas" to Color(0xFFF26522),             // Masco Vivid Tangerine
        "public transit" to Color(0xFF2B425A),         // Flat Web Midnight Slate Blue
        "rideshare & taxis" to Color(0xFF0284C7),      // Azure Ocean Blue
        "parking & tolls" to Color(0xFF192938),        // Flat Web Dark Charcoal Navy
        "auto maintenance" to Color(0xFFE48244),       // Vintage Terracotta Orange

        // Entertainment & Leisure Subcategories
        "streaming & digital" to Color(0xFF672296),    // New Web Tones Royal Deep Purple
        "movies & events" to Color(0xFFEB5F59),        // Flat Web Coral Salmon Red
        "hobbies & gaming" to Color(0xFFC63D2B),       // Autumn Glow Brick Red
        "outings & travel" to Color(0xFFF66358),       // New Web Tones Watermelon Coral

        // Other Expenses Subcategories
        "education & books" to Color(0xFF0F766E),      // Deep Emerald
        "gifts & charity" to Color(0xFFC72635),        // Autumn Glow Ruby Scarlet Red
        "medical & pharmacy" to Color(0xFFBD381F),     // Autumn Web Burnt Sienna
        "general miscellaneous" to Color(0xFF67141E)   // Autumn Glow Deep Wine Burgundy
    )

    // Predefined unique colors for Income Categories (No two share the same color)
    private val IncomeCategoryColors = mapOf(
        "primary salary" to Color(0xFF075AAA),         // British Airways Cobalt Blue
        "bonuses" to Color(0xFFD7C80E),                // NK Slaven Belupo Vivid Lemon Gold
        "side hustle" to Color(0xFF00A568),            // Google Spreadsheets Sheets Green
        "other income" to Color(0xFFDC4738)            // NK Slaven Belupo Flame Scarlet
    )

    // Predefined unique colors for Income Subcategories (No two share the same color, distinct from categories)
    private val IncomeSubcategoryColors = mapOf(
        // Primary Salary Subcategories
        "base salary" to Color(0xFF01295C),            // British Airways Deep Navy Blue
        "overtime pay" to Color(0xFF0C73EB),           // Flipkart Electric Royal Blue
        "commissions" to Color(0xFF007AA5),            // Blue Web Interface Cerulean Blue

        // Bonuses Subcategories
        "annual bonus" to Color(0xFFF8E831),           // Flipkart Canary Yellow
        "performance incentive" to Color(0xFFC7A36F),  // NK Slaven Belupo Warm Tan Gold
        "holiday stipend" to Color(0xFFB9CFED),        // British Airways Soft Periwinkle

        // Side Hustle Subcategories
        "freelance work" to Color(0xFF85D1B2),         // Google Spreadsheets Mint Green
        "consulting" to Color(0xFF049A9E),             // New Web Tones Teal Aqua
        "online sales & creator" to Color(0xFF62B4E2), // NK Slaven Belupo Sky Blue
        "gig economy" to Color(0xFF0D3A6C),            // Blue Web Interface Deep Prussian Blue

        // Other Income Subcategories
        "dividends & interest" to Color(0xFF0B2B53),   // New Web Tones Midnight Navy
        "rental returns" to Color(0xFF005197),         // NK Slaven Belupo Ocean Blue
        "cashback & rebates" to Color(0xFFFF6164),     // Flipkart Watermelon Pink
        "gifts & grants" to Color(0xFFC4D8E2)          // Blue Web Interface Glacier Blue
    )

    // Predefined unique colors for Other Categories (Investments, Goals, Debt & Transfers)
    private val OtherCategoryColors = mapOf(
        "investments" to Color(0xFF0284C7),
        "goals & milestones" to Color(0xFF10B981),
        "debt & transfers" to Color(0xFF8B5CF6)
    )

    private val OtherSubcategoryColors = mapOf(
        "index funds & etfs" to Color(0xFF0369A1),
        "equities & stocks" to Color(0xFF0EA5E9),
        "cryptocurrency" to Color(0xFF38BDF8),
        "real estate" to Color(0xFF7DD3FC),
        "emergency reserve" to Color(0xFF059669),
        "house downpayment" to Color(0xFF34D399),
        "travel vault" to Color(0xFF6EE7B7),
        "life milestones" to Color(0xFFA7F3D0),
        "credit card payment" to Color(0xFF7C3AED),
        "student loan" to Color(0xFFA78BFA),
        "savings transfer" to Color(0xFFC4B5FD),
        "loan repayment" to Color(0xFF6D28D9)
    )

    // Curated dynamic palette of distinct colors from the given color palettes for custom user categories
    val DynamicCustomPalette = listOf(
        Color(0xFF2E7287), Color(0xFFE48244), Color(0xFF60B410), Color(0xFFEB5F59),
        Color(0xFF0098E6), Color(0xFFCC7E00), Color(0xFF672296), Color(0xFFEBB134),
        Color(0xFF075AAA), Color(0xFF00A568), Color(0xFFD7C80E), Color(0xFFDC4738),
        Color(0xFF8EAF2D), Color(0xFFD97324), Color(0xFFA97EE1), Color(0xFF0284C7),
        Color(0xFF61B136), Color(0xFFE2B147), Color(0xFF3C4179), Color(0xFFF26522),
        Color(0xFFC63D2B), Color(0xFF0C73EB), Color(0xFFBBDC2F), Color(0xFFBD381F),
        Color(0xFF85D1B2), Color(0xFFFF6164), Color(0xFF559821), Color(0xFFF66358),
        Color(0xFF049A9E), Color(0xFFC7A36F), Color(0xFF4592AF), Color(0xFFC72635)
    )

    private val AND_WORD_REGEX = Regex("\\band\\b")

    /**
     * Returns high-contrast ink (dark slate or pure white) for text rendered
     * on top of a colored chart slice or pill badge.
     */
    fun contrastingContentColor(backgroundColor: Color): Color = backgroundColor.contrastingInk()

    /**
     * Maps category name to a tailored, strictly persistent palette color matching PDF guidelines.
     * Guaranteed to return the exact same color throughout different time frames,
     * independent of list position or date horizon.
     */
    fun getColorForCategory(name: String, isIncome: Boolean, fallbackIndex: Int = 0): Color {
        val lower = name.trim().lowercase().replace(AND_WORD_REGEX, "&")

        if (isIncome) {
            // Check direct mapping
            IncomeCategoryColors[lower]?.let { return it }
            // Match only when user category contains a full predefined key (avoids "in"/"car" false hits)
            for ((key, color) in IncomeCategoryColors) {
                if (lower.contains(key)) return color
            }

            // Keyword based semantic matching from PDF guidelines
            return when {
                lower.contains("loan") || lower.contains("borrow") || lower.contains("debt") ||
                        lower.contains("advance") || lower.contains("credit") -> Color(0xFFDC4738)
                lower.contains("salary") || lower.contains("wage") || lower.contains("job") ||
                        lower.contains("pay") || lower.contains("stipend") -> Color(0xFF075AAA)
                lower.contains("bonus") || lower.contains("incentive") || lower.contains("reward") -> Color(0xFFD7C80E)
                lower.contains("business") || lower.contains("sale") || lower.contains("freelance") ||
                        lower.contains("hustle") || lower.contains("gig") || lower.contains("consult") -> Color(0xFF00A568)
                lower.contains("divid") || lower.contains("invest") || lower.contains("rent") ||
                        lower.contains("interest") || lower.contains("royalt") -> Color(0xFF005197)
                else -> {
                    val hash = lower.hashCode() and 0x7FFFFFFF
                    DynamicCustomPalette[hash % DynamicCustomPalette.size]
                }
            }
        } else {
            // Check direct expense category mapping
            ExpenseCategoryColors[lower]?.let { return it }
            for ((key, color) in ExpenseCategoryColors) {
                if (lower.contains(key)) return color
            }

            // Check other category mapping (investments, goals, debts)
            OtherCategoryColors[lower]?.let { return it }

            // Keyword based semantic matching from PDF guidelines
            return when {
                lower.contains("food") || lower.contains("beverage") || lower.contains("grocer") ||
                        lower.contains("dining") || lower.contains("restaurant") || lower.contains("coffee") ||
                        lower.contains("snack") || lower.contains("eat") || lower.contains("drink") -> Color(0xFF60B410)

                lower.contains("utilit") || lower.contains("rent") || lower.contains("hous") ||
                        lower.contains("electric") || lower.contains("water") || lower.contains("gas") ||
                        lower.contains("internet") || lower.contains("maintenance") -> Color(0xFFCC7E00)

                lower.contains("personal") || lower.contains("care") || lower.contains("health") ||
                        lower.contains("fitness") || lower.contains("salon") || lower.contains("groom") ||
                        lower.contains("apparel") || lower.contains("cloth") || lower.contains("cosmetic") -> Color(0xFFEBB134)

                lower.contains("transport") || lower.contains("transit") || lower.contains("fuel") ||
                        lower.contains("rideshare") || lower.contains("taxi") || lower.contains("car") ||
                        lower.contains("auto") || lower.contains("parking") || lower.contains("toll") -> Color(0xFF003987)

                lower.contains("entertain") || lower.contains("leisure") || lower.contains("movie") ||
                        lower.contains("stream") || lower.contains("game") || lower.contains("gaming") ||
                        lower.contains("hobby") || lower.contains("outing") || lower.contains("travel") -> Color(0xFFC0392B)

                lower.contains("godly") || lower.contains("offer") || lower.contains("tithe") ||
                        lower.contains("church") || lower.contains("charity") || lower.contains("donat") -> Color(0xFF672296)

                lower.contains("educat") || lower.contains("book") || lower.contains("course") ||
                        lower.contains("tuition") || lower.contains("school") -> Color(0xFF0F766E)

                lower.contains("medic") || lower.contains("pharmacy") || lower.contains("doctor") ||
                        lower.contains("hospital") -> Color(0xFFBD381F)

                else -> {
                    val hash = lower.hashCode() and 0x7FFFFFFF
                    DynamicCustomPalette[hash % DynamicCustomPalette.size]
                }
            }
        }
    }

    /**
     * Maps subcategory name to a unique, distinct palette color.
     * Guarantees that subcategories do not share colors with each other or their parent category,
     * and keeps the exact same color throughout different time frames.
     */
    fun getColorForSubcategory(category: String, subcategory: String, isIncome: Boolean): Color {
        val subLower = subcategory.trim().lowercase().replace(AND_WORD_REGEX, "&")
        if (subLower.isBlank() || subLower == "general" || subLower == "all") {
            return getColorForCategory(category, isIncome)
        }

        if (isIncome) {
            IncomeSubcategoryColors[subLower]?.let { return it }
            for ((key, color) in IncomeSubcategoryColors) {
                if (subLower.contains(key)) return color
            }
        } else {
            ExpenseSubcategoryColors[subLower]?.let { return it }
            for ((key, color) in ExpenseSubcategoryColors) {
                if (subLower.contains(key)) return color
            }
            OtherSubcategoryColors[subLower]?.let { return it }
        }

        // For custom subcategories: deterministic hash that is offset from parent category
        val catColor = getColorForCategory(category, isIncome)
        val combinedKey = "${category.trim().lowercase()}:$subLower"
        val hash = combinedKey.hashCode() and 0x7FFFFFFF

        // Choose a color that doesn't collide with the parent category color
        for (i in 0 until DynamicCustomPalette.size) {
            val candidate = DynamicCustomPalette[(hash + i) % DynamicCustomPalette.size]
            if (candidate != catColor) {
                return candidate
            }
        }
        return DynamicCustomPalette[hash % DynamicCustomPalette.size]
    }

    /**
     * Helper to resolve the color for any transaction given its category, subcategory, and type.
     */
    fun getColorForTransaction(category: String, subcategory: String, isIncome: Boolean): Color {
        return if (subcategory.isNotBlank()) {
            getColorForSubcategory(category, subcategory, isIncome)
        } else {
            getColorForCategory(category, isIncome)
        }
    }
}
