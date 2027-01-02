package com.example.domain.starter

import com.example.data.local.AccountEntity
import com.example.data.local.TransactionEntity
import com.example.domain.AppLanguage
import java.util.Locale

/**
 * Single source of truth for GFinance's Tanzanian starter setup.
 *
 * Every default account, account group, expense category, expense sub-category,
 * income category, and income sub-category has a FIXED immutable ID so translating
 * between English and Kiswahili or renaming never breaks historical records,
 * SMS matching, imports, or backups.
 */
object StarterCatalog {

    const val CATALOG_VERSION = 2

    const val ID_ACC_CASH = "starter_acc_cash"
    const val ID_ACC_MPESA = "starter_acc_mpesa"
    const val ID_ACC_MIXX = "starter_acc_mixx"
    const val ID_ACC_AIRTEL = "starter_acc_airtel"
    const val ID_ACC_HALOPESA = "starter_acc_halopesa"
    const val ID_ACC_NMB = "starter_acc_nmb"
    const val ID_ACC_CRDB = "starter_acc_crdb"
    const val ID_ACC_SAVINGS = "starter_acc_savings"
    const val ID_ACC_KIBUBU = "starter_acc_kibubu"
    const val ID_ACC_UTT = "starter_acc_utt"
    const val ID_ACC_DSE = "starter_acc_dse"
    const val ID_ACC_MGODI = "starter_acc_mgodi"
    const val ID_ACC_OTHERS = "starter_acc_others"

    const val ID_CAT_EXP_FEES = "starter_exp_transaction_fees"
    const val ID_CAT_EXP_OTHERS = "starter_exp_others"
    const val ID_CAT_INC_LOAN = "starter_inc_loan"
    const val ID_CAT_INC_OTHERS = "starter_inc_others"
    const val ID_SUB_INC_LOAN_REPAID = "starter_sub_inc_loan_repaid"

    data class BilingualLabel(
        val id: String,
        val en: String,
        val sw: String
    ) {
        fun forLanguage(language: AppLanguage): String =
            if (language == AppLanguage.SWAHILI) sw else en

        fun matchesDefaultName(raw: String): Boolean {
            val norm = normalize(raw)
            return norm == normalize(en) || norm == normalize(sw)
        }
    }

    data class StarterAccountSpec(
        val id: String,
        val nameEn: String,
        val nameSw: String,
        val groupId: String,
        val groupEn: String,
        val groupSw: String,
        val type: String,
        val currency: String = "TZS",
        val iconKey: String,
        val colorHex: String,
        val smsSenderIdsCsv: String = "",
        val matchAliases: List<String> = emptyList(),
        val isProtectedOthers: Boolean = false
    ) {
        fun nameFor(language: AppLanguage): String =
            if (language == AppLanguage.SWAHILI) nameSw else nameEn

        fun groupFor(language: AppLanguage): String =
            if (language == AppLanguage.SWAHILI) groupSw else groupEn

        fun isDefaultName(raw: String): Boolean {
            val norm = normalize(raw)
            if (norm == normalize(nameEn) || norm == normalize(nameSw)) return true
            if (id == ID_ACC_CASH && (norm == "fedha mkononi" || norm == "pesa taslimu")) return true
            return false
        }

        fun allMatchTokens(): List<String> =
            (listOf(nameEn, nameSw) + matchAliases + smsSenderIdsCsv.split(","))
                .map { it.trim() }
                .filter { it.isNotBlank() }
                .distinctBy { normalize(it) }
    }

    data class StarterCategorySpec(
        val id: String,
        val type: String, // "EXPENSE" or "INCOME"
        val nameEn: String,
        val nameSw: String,
        val iconKey: String,
        val colorHex: String,
        val subcategories: List<BilingualLabel>,
        val isProtectedOthers: Boolean = false,
        val isProtectedFees: Boolean = false,
        val isNonEarningsIncome: Boolean = false
    ) {
        fun nameFor(language: AppLanguage): String =
            if (language == AppLanguage.SWAHILI) nameSw else nameEn

        fun isDefaultName(raw: String): Boolean {
            val norm = normalize(raw)
            if (norm == normalize(nameEn) || norm == normalize(nameSw)) return true
            if (id == ID_ACC_CASH && (norm == "fedha mkononi" || norm == "pesa taslimu")) return true
            return false
        }
    }

    fun normalize(raw: String): String =
        raw.trim().replace(Regex("\\s+"), " ").lowercase(Locale.ROOT)

    // =========================================================================
    // 1. DEFAULT ACCOUNTS (All start at 0.0 balance)
    // =========================================================================

    val defaultAccounts: List<StarterAccountSpec> = listOf(
        // Cash / Taslimu
        StarterAccountSpec(
            id = ID_ACC_CASH,
            nameEn = "Cash in Hand",
            nameSw = "Pesa Mkononi",
            groupId = "starter_grp_cash",
            groupEn = "Cash",
            groupSw = "Taslimu",
            type = "CASH",
            iconKey = "cash",
            colorHex = "#475569",
            matchAliases = listOf("Cash", "Cash Wallet", "Physical Cash Wallet", "Taslimu", "Pesa Mkononi", "Fedha Mkononi", "Pesa Taslimu")
        ),
        // Mobile Money / Pesa za Simu
        StarterAccountSpec(
            id = ID_ACC_MPESA,
            nameEn = "M-Pesa (Vodacom)",
            nameSw = "M-Pesa (Vodacom)",
            groupId = "starter_grp_mobile_money",
            groupEn = "Mobile Money",
            groupSw = "Pesa za Simu",
            type = "CHECKING",
            iconKey = "mobile",
            colorHex = "#DC2626",
            smsSenderIdsCsv = "M-PESA,VODACOM",
            matchAliases = listOf("M-Pesa", "MPESA", "Vodacom", "Vodacom M-Pesa")
        ),
        StarterAccountSpec(
            id = ID_ACC_MIXX,
            nameEn = "Mixx by Yas",
            nameSw = "Mixx by Yas",
            groupId = "starter_grp_mobile_money",
            groupEn = "Mobile Money",
            groupSw = "Pesa za Simu",
            type = "CHECKING",
            iconKey = "mobile",
            colorHex = "#1E3A8A",
            smsSenderIdsCsv = "MIXX,MIXX BY YAS,YAS,TIGO PESA",
            matchAliases = listOf("Mixx", "Yas", "Tigo Pesa", "TigoPesa", "Mixx by Yas")
        ),
        StarterAccountSpec(
            id = ID_ACC_AIRTEL,
            nameEn = "Airtel Money",
            nameSw = "Airtel Money",
            groupId = "starter_grp_mobile_money",
            groupEn = "Mobile Money",
            groupSw = "Pesa za Simu",
            type = "CHECKING",
            iconKey = "mobile",
            colorHex = "#B91C1C",
            smsSenderIdsCsv = "AIRTEL,AIRTEL MONEY,AIRTELMONEY",
            matchAliases = listOf("Airtel", "Airtel Money", "AirtelMoney")
        ),
        StarterAccountSpec(
            id = ID_ACC_HALOPESA,
            nameEn = "HaloPesa",
            nameSw = "HaloPesa",
            groupId = "starter_grp_mobile_money",
            groupEn = "Mobile Money",
            groupSw = "Pesa za Simu",
            type = "CHECKING",
            iconKey = "mobile",
            colorHex = "#EA580C",
            smsSenderIdsCsv = "HALOPESA,HALOTEL",
            matchAliases = listOf("HaloPesa", "Halotel")
        ),
        // Banks / Benki
        StarterAccountSpec(
            id = ID_ACC_NMB,
            nameEn = "NMB",
            nameSw = "NMB",
            groupId = "starter_grp_banks",
            groupEn = "Banks",
            groupSw = "Benki",
            type = "CHECKING",
            iconKey = "bank",
            colorHex = "#0284C7",
            smsSenderIdsCsv = "NMB,NMB BANK",
            matchAliases = listOf("NMB", "NMB Bank", "NMB Mobile")
        ),
        StarterAccountSpec(
            id = ID_ACC_CRDB,
            nameEn = "CRDB",
            nameSw = "CRDB",
            groupId = "starter_grp_banks",
            groupEn = "Banks",
            groupSw = "Benki",
            type = "CHECKING",
            iconKey = "bank",
            colorHex = "#047857",
            smsSenderIdsCsv = "CRDB,CRDB BANK",
            matchAliases = listOf("CRDB", "CRDB Bank", "SimBanking")
        ),
        // Savings and Investment / Akiba na Uwekezaji
        StarterAccountSpec(
            id = ID_ACC_SAVINGS,
            nameEn = "Savings",
            nameSw = "Akiba",
            groupId = "starter_grp_savings_inv",
            groupEn = "Savings and Investment",
            groupSw = "Akiba na Uwekezaji",
            type = "SAVINGS",
            iconKey = "savings",
            colorHex = "#059669",
            matchAliases = listOf("Savings", "Akiba", "Savings Account")
        ),
        StarterAccountSpec(
            id = ID_ACC_KIBUBU,
            nameEn = "Kibubu",
            nameSw = "Kibubu",
            groupId = "starter_grp_savings_inv",
            groupEn = "Savings and Investment",
            groupSw = "Akiba na Uwekezaji",
            type = "SAVINGS",
            iconKey = "savings",
            colorHex = "#D97706",
            matchAliases = listOf("Kibubu", "Kibubu Box")
        ),
        StarterAccountSpec(
            id = ID_ACC_UTT,
            nameEn = "UTT",
            nameSw = "UTT",
            groupId = "starter_grp_savings_inv",
            groupEn = "Savings and Investment",
            groupSw = "Akiba na Uwekezaji",
            type = "INVESTMENT",
            iconKey = "invest",
            colorHex = "#7C3AED",
            matchAliases = listOf("UTT", "UTT AMIS", "Umoja Fund")
        ),
        StarterAccountSpec(
            id = ID_ACC_DSE,
            nameEn = "DSE (Soko la Hisa)",
            nameSw = "DSE (Soko la Hisa)",
            groupId = "starter_grp_savings_inv",
            groupEn = "Savings and Investment",
            groupSw = "Akiba na Uwekezaji",
            type = "INVESTMENT",
            iconKey = "invest",
            colorHex = "#4F46E5",
            matchAliases = listOf("DSE", "Soko la Hisa", "DSE Stocks")
        ),
        StarterAccountSpec(
            id = ID_ACC_MGODI,
            nameEn = "Mgodi",
            nameSw = "Mgodi",
            groupId = "starter_grp_savings_inv",
            groupEn = "Savings and Investment",
            groupSw = "Akiba na Uwekezaji",
            type = "SAVINGS",
            iconKey = "savings",
            colorHex = "#0891B2",
            matchAliases = listOf("Mgodi", "Mgodi Savings")
        ),
        // Protected Fallback Account
        StarterAccountSpec(
            id = ID_ACC_OTHERS,
            nameEn = "Others",
            nameSw = "Nyingine",
            groupId = "starter_grp_other",
            groupEn = "Other",
            groupSw = "Nyingine",
            type = "CASH",
            iconKey = "other",
            colorHex = "#334155",
            matchAliases = listOf("Others", "Nyingine"),
            isProtectedOthers = true
        )
    )

    // =========================================================================
    // 2. EXPENSE CATEGORIES (Most used first)
    // =========================================================================

    val defaultExpenseCategories: List<StarterCategorySpec> = listOf(
        StarterCategorySpec(
            id = "starter_exp_food",
            type = "EXPENSE",
            nameEn = "Food & Beverages",
            nameSw = "Chakula na Vinywaji",
            iconKey = "food",
            colorHex = "#EA580C",
            subcategories = listOf(
                BilingualLabel("starter_sub_exp_groceries", "Groceries", "Mahitaji ya Nyumbani"),
                BilingualLabel("starter_sub_exp_home_meals", "Home Meals", "Chakula cha Nyumbani"),
                BilingualLabel("starter_sub_exp_at_work", "At Work", "Chakula Kazini"),
                BilingualLabel("starter_sub_exp_drinks", "Drinks", "Vinywaji"),
                BilingualLabel("starter_sub_exp_outings", "Outings", "Mtoko")
            )
        ),
        StarterCategorySpec(
            id = "starter_exp_transport",
            type = "EXPENSE",
            nameEn = "Transport",
            nameSw = "Usafiri",
            iconKey = "transport",
            colorHex = "#4F46E5",
            subcategories = listOf(
                BilingualLabel("starter_sub_exp_daladala", "Daladala", "Daladala"),
                BilingualLabel("starter_sub_exp_bodaboda", "Bodaboda", "Bodaboda"),
                BilingualLabel("starter_sub_exp_bajaj", "Bajaj", "Bajaj"),
                BilingualLabel("starter_sub_exp_car_fuel", "Car Fuel", "Mafuta ya Gari"),
                BilingualLabel("starter_sub_exp_car_maint", "Car Maintenance", "Matengenezo ya Gari")
            )
        ),
        StarterCategorySpec(
            id = "starter_exp_airtime",
            type = "EXPENSE",
            nameEn = "Airtime & Internet",
            nameSw = "Vocha na Intaneti",
            iconKey = "wifi",
            colorHex = "#0891B2",
            subcategories = listOf(
                BilingualLabel("starter_sub_exp_airtime", "Airtime", "Muda wa Maongezi"),
                BilingualLabel("starter_sub_exp_bundles", "Internet Bundles", "Vifurushi vya Intaneti"),
                BilingualLabel("starter_sub_exp_wifi", "Home Wi-Fi", "Wi-Fi ya Nyumbani")
            )
        ),
        StarterCategorySpec(
            id = "starter_exp_home_utilities",
            type = "EXPENSE",
            nameEn = "Home & Utilities",
            nameSw = "Nyumba na Huduma",
            iconKey = "home",
            colorHex = "#0284C7",
            subcategories = listOf(
                BilingualLabel("starter_sub_exp_rent", "Rent", "Kodi ya Nyumba"),
                BilingualLabel("starter_sub_exp_luku", "LUKU", "Umeme"),
                BilingualLabel("starter_sub_exp_water", "Water", "Maji"),
                BilingualLabel("starter_sub_exp_gas", "Cooking Gas", "Gesi"),
                BilingualLabel("starter_sub_exp_repairs", "Repairs", "Matengenezo")
            )
        ),
        StarterCategorySpec(
            id = "starter_exp_family_friends",
            type = "EXPENSE",
            nameEn = "Family & Friends",
            nameSw = "Familia na Marafiki",
            iconKey = "favorite",
            colorHex = "#DB2777",
            subcategories = listOf(
                BilingualLabel("starter_sub_exp_support", "Support", "Msaada"),
                BilingualLabel("starter_sub_exp_gifts", "Gifts", "Zawadi"),
                BilingualLabel("starter_sub_exp_loan_given", "Loan Given", "Mkopo Uliotoa"),
                BilingualLabel("starter_sub_exp_contributions", "Contributions", "Michango")
            )
        ),
        StarterCategorySpec(
            id = "starter_exp_health",
            type = "EXPENSE",
            nameEn = "Health",
            nameSw = "Afya",
            iconKey = "health",
            colorHex = "#DC2626",
            subcategories = listOf(
                BilingualLabel("starter_sub_exp_medicine", "Medicine", "Dawa"),
                BilingualLabel("starter_sub_exp_hospital", "Hospital", "Hospital"),
                BilingualLabel("starter_sub_exp_insurance", "Insurance", "Bima")
            )
        ),
        StarterCategorySpec(
            id = "starter_exp_education",
            type = "EXPENSE",
            nameEn = "Education",
            nameSw = "Elimu",
            iconKey = "education",
            colorHex = "#7C3AED",
            subcategories = listOf(
                BilingualLabel("starter_sub_exp_school_fees", "School Fees", "Ada"),
                BilingualLabel("starter_sub_exp_books", "Books and Supplies", "Vitabu na Vifaa")
            )
        ),
        StarterCategorySpec(
            id = "starter_exp_personal",
            type = "EXPENSE",
            nameEn = "Personal",
            nameSw = "Binafsi",
            iconKey = "shopping",
            colorHex = "#9333EA",
            subcategories = listOf(
                BilingualLabel("starter_sub_exp_clothing", "Clothing", "Mavazi"),
                BilingualLabel("starter_sub_exp_salon", "Salon and Barber", "Saluni na Kinyozi"),
                BilingualLabel("starter_sub_exp_toiletries", "Toiletries", "Vifaa vya Usafi")
            )
        ),
        StarterCategorySpec(
            id = "starter_exp_offerings",
            type = "EXPENSE",
            nameEn = "Offerings",
            nameSw = "Sadaka",
            iconKey = "gifts",
            colorHex = "#047857",
            subcategories = listOf(
                BilingualLabel("starter_sub_exp_sunday", "Sunday Service", "Ibada ya Jumapili"),
                BilingualLabel("starter_sub_exp_friday", "Friday Worship", "Ibada ya Ijumaa"),
                BilingualLabel("starter_sub_exp_need", "People in Need", "Wahitaji"),
                BilingualLabel("starter_sub_exp_charity", "Charity", "Hisani")
            )
        ),
        StarterCategorySpec(
            id = "starter_exp_government",
            type = "EXPENSE",
            nameEn = "Government",
            nameSw = "Malipo ya Serikali",
            iconKey = "tools",
            colorHex = "#0F766E",
            subcategories = listOf(
                BilingualLabel("starter_sub_exp_taxes", "Taxes", "Kodi"),
                BilingualLabel("starter_sub_exp_fines", "Traffic Fines", "Faini za Barabarani"),
                BilingualLabel("starter_sub_exp_licences", "Licences", "Leseni")
            )
        ),
        StarterCategorySpec(
            id = "starter_exp_debt_repayment",
            type = "EXPENSE",
            nameEn = "Debt Repayment",
            nameSw = "Kulipa Madeni",
            iconKey = "card",
            colorHex = "#B91C1C",
            subcategories = listOf(
                BilingualLabel("starter_sub_exp_debt_bank", "Bank", "Benki"),
                BilingualLabel("starter_sub_exp_debt_mobile", "Mobile Loan", "Mkopo wa Simu"),
                BilingualLabel("starter_sub_exp_debt_person", "Person", "Mtu")
            )
        ),
        StarterCategorySpec(
            id = ID_CAT_EXP_FEES,
            type = "EXPENSE",
            nameEn = "Transaction Fees",
            nameSw = "Makato ya Miamala",
            iconKey = "fees",
            colorHex = "#D97706",
            subcategories = listOf(
                BilingualLabel("starter_sub_exp_fee_transfer", "Transfer Fee", "Ada ya Uhamisho"),
                BilingualLabel("starter_sub_exp_fee_payment", "Payment Fee", "Ada ya Malipo"),
                BilingualLabel("starter_sub_exp_fee_atm", "ATM & Cash Out Fee", "Ada ya Kutoa Pesa"),
                BilingualLabel("starter_sub_exp_fee_levy", "Government Levy", "Tozo ya Serikali")
            ),
            isProtectedFees = true
        ),
        StarterCategorySpec(
            id = ID_CAT_EXP_OTHERS,
            type = "EXPENSE",
            nameEn = "Others",
            nameSw = "Nyingine",
            iconKey = "other",
            colorHex = "#334155",
            subcategories = emptyList(),
            isProtectedOthers = true
        )
    )

    // =========================================================================
    // 3. INCOME CATEGORIES
    // =========================================================================

    val defaultIncomeCategories: List<StarterCategorySpec> = listOf(
        StarterCategorySpec(
            id = "starter_inc_primary",
            type = "INCOME",
            nameEn = "Primary Income",
            nameSw = "Kipato Kikuu",
            iconKey = "salary",
            colorHex = "#047857",
            subcategories = listOf(
                BilingualLabel("starter_sub_inc_salary", "Salary", "Mshahara"),
                BilingualLabel("starter_sub_inc_bonus", "Bonus", "Bonasi"),
                BilingualLabel("starter_sub_inc_overtime", "Overtime", "Malipo ya Ziada")
            )
        ),
        StarterCategorySpec(
            id = "starter_inc_side_business",
            type = "INCOME",
            nameEn = "Side Business",
            nameSw = "Biashara ya Ziada",
            iconKey = "side_hustle",
            colorHex = "#0891B2",
            subcategories = listOf(
                BilingualLabel("starter_sub_inc_profit", "Profit", "Faida"),
                BilingualLabel("starter_sub_inc_casual", "Casual Work", "Vibarua"),
                BilingualLabel("starter_sub_inc_farming", "Farming", "Kilimo")
            )
        ),
        StarterCategorySpec(
            id = "starter_inc_other",
            type = "INCOME",
            nameEn = "Other Income",
            nameSw = "Mapato Mengine",
            iconKey = "bonus",
            colorHex = "#059669",
            subcategories = listOf(
                BilingualLabel("starter_sub_inc_family", "Family Support", "Msaada wa Familia"),
                BilingualLabel("starter_sub_inc_gifts", "Gifts", "Zawadi"),
                BilingualLabel("starter_sub_inc_rental", "Rental", "Pango"),
                BilingualLabel("starter_sub_inc_interest", "Interest and Dividends", "Riba na Gawio"),
                BilingualLabel(ID_SUB_INC_LOAN_REPAID, "Loan Repaid to Me", "Mkopo Uliorejeshwa")
            )
        ),
        StarterCategorySpec(
            id = ID_CAT_INC_LOAN,
            type = "INCOME",
            nameEn = "Loan",
            nameSw = "Mkopo",
            iconKey = "card",
            colorHex = "#D97706",
            subcategories = listOf(
                BilingualLabel("starter_sub_inc_loan_bank", "Bank", "Benki"),
                BilingualLabel("starter_sub_inc_loan_mobile", "Mobile Loan", "Mkopo wa Simu"),
                BilingualLabel("starter_sub_inc_loan_person", "Person", "Mtu")
            ),
            isNonEarningsIncome = true
        ),
        StarterCategorySpec(
            id = ID_CAT_INC_OTHERS,
            type = "INCOME",
            nameEn = "Others",
            nameSw = "Nyingine",
            iconKey = "other",
            colorHex = "#334155",
            subcategories = emptyList(),
            isProtectedOthers = true
        )
    )

    // =========================================================================
    // LOOKUPS, TRANSLATION & NON-EARNINGS RULES
    // =========================================================================

    private val accountsById: Map<String, StarterAccountSpec> = defaultAccounts.associateBy { it.id }

    fun findAccountSpecById(sourceId: String?): StarterAccountSpec? =
        sourceId?.let { accountsById[it] }

    fun findAccountSpec(account: AccountEntity): StarterAccountSpec? {
        findAccountSpecById(account.sourceId)?.let { return it }
        return defaultAccounts.firstOrNull { it.isDefaultName(account.name) }
    }

    fun isStarterAccount(account: AccountEntity): Boolean = findAccountSpec(account) != null

    fun aliasesForAccountSourceId(sourceId: String?): List<String> =
        findAccountSpecById(sourceId)?.allMatchTokens().orEmpty()

    fun findCategorySpec(name: String, type: String): StarterCategorySpec? {
        val list = if (type.equals("INCOME", ignoreCase = true)) defaultIncomeCategories else defaultExpenseCategories
        return list.firstOrNull { it.isDefaultName(name) }
    }

    fun findSubcategorySpec(parentName: String, type: String, subName: String): BilingualLabel? {
        val cat = findCategorySpec(parentName, type) ?: return null
        return cat.subcategories.firstOrNull { it.matchesDefaultName(subName) }
    }

    /**
     * Translates a default category name to [language] unless the user explicitly renamed it.
     */
    fun displayCategoryName(
        rawName: String,
        type: String,
        language: AppLanguage,
        userRenamedIds: Set<String> = emptySet()
    ): String {
        val spec = findCategorySpec(rawName, type) ?: return rawName
        if (spec.id in userRenamedIds) return rawName
        return spec.nameFor(language)
    }

    /**
     * Translates a default sub-category name to [language] unless the user explicitly renamed it.
     */
    fun displaySubcategoryName(
        parentName: String,
        type: String,
        rawSubName: String,
        language: AppLanguage,
        userRenamedIds: Set<String> = emptySet()
    ): String {
        val sub = findSubcategorySpec(parentName, type, rawSubName) ?: return rawSubName
        if (sub.id in userRenamedIds) return rawSubName
        return sub.forLanguage(language)
    }

    /**
     * Borrowed money (`Loan / Mkopo`) and repayments of money you lent
     * (`Loan Repaid to Me / Mkopo Uliorejeshwa`) are NOT earnings and must be excluded
     * from income allocation and savings rate calculations.
     */
    fun isNonEarningsIncome(category: String, subcategory: String = ""): Boolean {
        val normCat = normalize(category)
        val normSub = normalize(subcategory)
        if (normCat == "loan" || normCat == "mkopo") return true
        if (normSub == "loan repaid to me" || normSub == "mkopo uliorejeshwa") return true
        return false
    }

    fun isNonEarningsIncome(tx: TransactionEntity): Boolean =
        tx.type.equals("INCOME", ignoreCase = true) && isNonEarningsIncome(tx.category, tx.subcategory)

    fun isProtectedOthersName(raw: String): Boolean {
        val norm = normalize(raw)
        return norm == "others" || norm == "nyingine"
    }

    fun isProtectedTransactionFeesName(raw: String): Boolean {
        val norm = normalize(raw)
        return norm == "transaction fees" || norm == "makato ya miamala"
    }

    /**
     * Builds fresh zero-balance [AccountEntity] rows for all 13 Tanzanian starter accounts
     * localized to [language] and stamped with their immutable `sourceId` and SMS sender tokens.
     */
    fun createInitialAccountEntities(
        language: AppLanguage = AppLanguage.ENGLISH,
        currency: String = "TZS",
        nowMillis: Long = System.currentTimeMillis()
    ): List<AccountEntity> {
        return defaultAccounts.map { spec ->
            AccountEntity(
                name = spec.nameFor(language),
                type = spec.type,
                group = spec.groupFor(language),
                currency = currency.ifBlank { spec.currency },
                currencyId = currency.ifBlank { spec.currency },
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
        }
    }
}
