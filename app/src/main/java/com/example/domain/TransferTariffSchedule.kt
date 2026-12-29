package com.example.domain

import com.example.data.local.AccountEntity
import java.util.Locale
import java.util.UUID
import kotlin.math.roundToLong

enum class TariffProvider(val id: String, val displayName: String, val shortName: String) {
    VODACOM("vodacom", "Vodacom M-Pesa (Networks)", "Vodacom"),
    CRDB("crdb", "CRDB Bank (Banks)", "CRDB")
}

enum class TransferCategory(val id: String, val label: String) {
    BANK("bank", "Banks"),
    MOBILE("mobile", "To Mobile"),
    CASH("cash", "To Cash")
}

enum class TransferRail(
    val id: String,
    val provider: TariffProvider,
    val category: TransferCategory,
    val title: String,
    val shortTitle: String
) {
    VODACOM_SAME_NETWORK(
        "vodacom_same_network",
        TariffProvider.VODACOM,
        TransferCategory.MOBILE,
        "M-Pesa → M-Pesa (Registered)",
        "M-Pesa → M-Pesa"
    ),
    VODACOM_OTHER_NETWORK(
        "vodacom_other_network",
        TariffProvider.VODACOM,
        TransferCategory.MOBILE,
        "M-Pesa → Other Networks",
        "M-Pesa → Other Net"
    ),
    VODACOM_OUTSIDE_WALLET(
        "vodacom_outside_wallet",
        TariffProvider.VODACOM,
        TransferCategory.MOBILE,
        "M-Pesa → Outside Network Wallets",
        "Outside Wallet"
    ),
    VODACOM_TO_BANK(
        "vodacom_to_bank",
        TariffProvider.VODACOM,
        TransferCategory.BANK,
        "M-Pesa → Bank",
        "M-Pesa → Bank"
    ),
    VODACOM_TO_CASH(
        "vodacom_to_cash",
        TariffProvider.VODACOM,
        TransferCategory.CASH,
        "M-Pesa → Cash Withdrawal (Agent/ATM)",
        "M-Pesa Cash Out"
    ),
    CRDB_TO_CRDB(
        "crdb_to_crdb",
        TariffProvider.CRDB,
        TransferCategory.BANK,
        "CRDB → CRDB (Internal)",
        "CRDB → CRDB"
    ),
    CRDB_TO_OTHER_BANK(
        "crdb_to_other_bank",
        TariffProvider.CRDB,
        TransferCategory.BANK,
        "CRDB → Other Banks (TISS)",
        "CRDB → Bank (TISS)"
    ),
    CRDB_TO_MOBILE(
        "crdb_to_mobile",
        TariffProvider.CRDB,
        TransferCategory.MOBILE,
        "CRDB SimBanking → Mobile Networks",
        "CRDB → Mobile"
    ),
    CRDB_TO_CASH_ATM(
        "crdb_to_cash_atm",
        TariffProvider.CRDB,
        TransferCategory.CASH,
        "CRDB → Cash Withdrawal (ATM)",
        "CRDB ATM Cash"
    ),
    CRDB_TO_CASH_OTC_SAVINGS(
        "crdb_to_cash_otc_savings",
        TariffProvider.CRDB,
        TransferCategory.CASH,
        "CRDB → Cash Over Counter (Savings)",
        "CRDB OTC Savings"
    ),
    CRDB_TO_CASH_OTC_CURRENT(
        "crdb_to_cash_otc_current",
        TariffProvider.CRDB,
        TransferCategory.CASH,
        "CRDB → Cash Over Counter (Current)",
        "CRDB OTC Current"
    )
}

data class TariffTier(
    val id: String = UUID.randomUUID().toString(),
    val fromAmount: Double,
    val toAmount: Double?, // null means "and above"
    val fee: Double,
    val governmentLevy: Double = 0.0,
    val percentageRate: Double = 0.0,
    val maxFee: Double? = null
) {
    fun matches(amount: Double): Boolean {
        if (amount < fromAmount) return false
        return toAmount == null || amount <= toAmount
    }

    fun totalCost(amount: Double): Double {
        if (percentageRate > 0.0) {
            val pctFee = (amount * (percentageRate / 100.0))
            val computed = fee + pctFee
            val capped = maxFee?.let { minOf(computed, it) } ?: computed
            return ((capped + governmentLevy) * 100.0).roundToLong() / 100.0
        }
        return ((fee + governmentLevy) * 100.0).roundToLong() / 100.0
    }

    fun rangeLabel(currencySymbol: String = "TSh"): String {
        val fromText = formatWhole(fromAmount)
        return if (toAmount == null) {
            "> $currencySymbol $fromText & above"
        } else {
            "$currencySymbol $fromText – ${formatWhole(toAmount)}"
        }
    }

    fun rangeShortLabel(): String {
        val fromText = formatWhole(fromAmount)
        return if (toAmount == null) {
            "${fromText}+"
        } else {
            "$fromText – ${formatWhole(toAmount)}"
        }
    }

    private fun formatWhole(value: Double): String {
        return if (value % 1.0 == 0.0) {
            String.format(Locale.US, "%,.0f", value)
        } else {
            String.format(Locale.US, "%,.2f", value)
        }
    }
}

data class TariffSchedule(
    val id: String,
    val provider: TariffProvider,
    val rail: TransferRail,
    val title: String,
    val effectiveNote: String,
    val tiers: List<TariffTier>,
    val extraNotes: String = ""
) {
    fun findTierForAmount(amount: Double): TariffTier? {
        if (amount <= 0.0) return null
        val sorted = tiers.sortedBy { it.fromAmount }
        return sorted.firstOrNull { it.matches(amount) }
    }
}

data class TariffMatchResult(
    val schedule: TariffSchedule,
    val tier: TariffTier,
    val amount: Double,
    val baseFee: Double,
    val levy: Double,
    val totalFee: Double,
    val isRecommendedRoute: Boolean = false
) {
    val breakdownText: String
        get() = when {
            tier.percentageRate > 0.0 && tier.maxFee != null ->
                "${tier.percentageRate}% (max ${String.format(Locale.US, "%,.0f", tier.maxFee)})"
            tier.percentageRate > 0.0 ->
                "${String.format(Locale.US, "%,.0f", baseFee)} + ${tier.percentageRate}%"
            levy > 0.0 ->
                "Fee ${String.format(Locale.US, "%,.0f", baseFee)} + Levy ${String.format(Locale.US, "%,.0f", levy)}"
            totalFee == 0.0 -> "Free"
            else -> "VAT / Tariff Inclusive"
        }
}

object TransferTariffMatcher {

    private val bankKeywords = listOf(
        "bank", "crdb", "nmb", "nbc", "absa", "stanbic", "equity", "exim",
        "dtb", "azania", "pbz", "kcb", "tcbb", "tcb", "barclays", "checking", "savings"
    )
    private val mobileKeywords = listOf(
        "m-pesa", "mpesa", "vodacom", "voda", "airtel", "tigo", "mixx", "yas",
        "halopesa", "halo", "tpesa", "t-pesa", "ezypesa", "mobile", "network", "mno", "wallet"
    )
    private val vodacomKeywords = listOf("m-pesa", "mpesa", "vodacom", "voda")
    private val crdbKeywords = listOf("crdb", "simbanking", "tembocard")
    private val cashKeywords = listOf("cash", "physical", "hand", "atm", "pocket")

    private fun isCash(acc: AccountEntity?): Boolean {
        if (acc == null) return false
        val hay = "${acc.name} ${acc.group} ${acc.type}".lowercase(Locale.US)
        return cashKeywords.any { hay.contains(it) } || acc.type.equals("CASH", ignoreCase = true)
    }

    private fun isMobile(acc: AccountEntity?): Boolean {
        if (acc == null) return false
        val hay = "${acc.name} ${acc.group} ${acc.type}".lowercase(Locale.US)
        return mobileKeywords.any { hay.contains(it) } && !hay.contains("bank")
    }

    private fun isVodacom(acc: AccountEntity?): Boolean {
        if (acc == null) return false
        val hay = "${acc.name} ${acc.group} ${acc.smsSenderIdsCsv}".lowercase(Locale.US)
        return vodacomKeywords.any { hay.contains(it) }
    }

    private fun isCrdb(acc: AccountEntity?): Boolean {
        if (acc == null) return false
        val hay = "${acc.name} ${acc.group} ${acc.smsSenderIdsCsv}".lowercase(Locale.US)
        return crdbKeywords.any { hay.contains(it) }
    }

    private fun isBank(acc: AccountEntity?): Boolean {
        if (acc == null) return false
        if (isCash(acc)) return false
        if (isMobile(acc)) return false
        val hay = "${acc.name} ${acc.group} ${acc.type}".lowercase(Locale.US)
        return bankKeywords.any { hay.contains(it) } || acc.type.equals("CHECKING", ignoreCase = true)
    }

    fun detectPreferredRails(fromAccount: AccountEntity?, toAccount: AccountEntity?): List<TransferRail> {
        val fromMobile = isMobile(fromAccount)
        val fromBank = isBank(fromAccount)
        val toCash = isCash(toAccount)
        val toMobile = isMobile(toAccount)
        val toBank = isBank(toAccount)

        return when {
            fromMobile && toCash -> listOf(TransferRail.VODACOM_TO_CASH)
            fromMobile && toBank -> listOf(TransferRail.VODACOM_TO_BANK)
            fromMobile && toMobile -> {
                if (isVodacom(fromAccount) && isVodacom(toAccount)) {
                    listOf(TransferRail.VODACOM_SAME_NETWORK, TransferRail.VODACOM_OTHER_NETWORK)
                } else {
                    listOf(TransferRail.VODACOM_OTHER_NETWORK, TransferRail.VODACOM_SAME_NETWORK)
                }
            }
            fromBank && toCash -> listOf(
                TransferRail.CRDB_TO_CASH_ATM,
                TransferRail.CRDB_TO_CASH_OTC_SAVINGS,
                TransferRail.CRDB_TO_CASH_OTC_CURRENT
            )
            fromBank && toMobile -> listOf(TransferRail.CRDB_TO_MOBILE)
            fromBank && toBank -> {
                if (isCrdb(fromAccount) && isCrdb(toAccount)) {
                    listOf(TransferRail.CRDB_TO_CRDB, TransferRail.CRDB_TO_OTHER_BANK)
                } else {
                    listOf(TransferRail.CRDB_TO_OTHER_BANK, TransferRail.CRDB_TO_CRDB)
                }
            }
            fromMobile -> listOf(
                TransferRail.VODACOM_SAME_NETWORK,
                TransferRail.VODACOM_OTHER_NETWORK,
                TransferRail.VODACOM_TO_BANK,
                TransferRail.VODACOM_TO_CASH
            )
            fromBank -> listOf(
                TransferRail.CRDB_TO_OTHER_BANK,
                TransferRail.CRDB_TO_MOBILE,
                TransferRail.CRDB_TO_CASH_ATM
            )
            toMobile -> listOf(TransferRail.VODACOM_SAME_NETWORK, TransferRail.CRDB_TO_MOBILE)
            toBank -> listOf(TransferRail.VODACOM_TO_BANK, TransferRail.CRDB_TO_OTHER_BANK)
            toCash -> listOf(TransferRail.VODACOM_TO_CASH, TransferRail.CRDB_TO_CASH_ATM)
            else -> listOf(
                TransferRail.VODACOM_SAME_NETWORK,
                TransferRail.VODACOM_TO_BANK,
                TransferRail.CRDB_TO_MOBILE,
                TransferRail.CRDB_TO_OTHER_BANK
            )
        }
    }

    fun matchSchedule(
        schedule: TariffSchedule,
        amount: Double,
        isRecommended: Boolean = false
    ): TariffMatchResult? {
        val tier = schedule.findTierForAmount(amount) ?: return null
        val total = tier.totalCost(amount)
        val computedBase = if (tier.percentageRate > 0.0) {
            (total - tier.governmentLevy).coerceAtLeast(0.0)
        } else {
            tier.fee
        }
        return TariffMatchResult(
            schedule = schedule,
            tier = tier,
            amount = amount,
            baseFee = computedBase,
            levy = tier.governmentLevy,
            totalFee = total,
            isRecommendedRoute = isRecommended
        )
    }

    fun detectStrictTransferRails(
        fromAccount: AccountEntity?,
        toAccount: AccountEntity?
    ): List<TransferRail> {
        if (fromAccount == null || toAccount == null) return emptyList()
        val fromMobile = isMobile(fromAccount)
        val fromBank = isBank(fromAccount)
        val toCash = isCash(toAccount)
        val toMobile = isMobile(toAccount)
        val toBank = isBank(toAccount)

        return when {
            fromMobile && toCash -> listOf(TransferRail.VODACOM_TO_CASH)
            fromMobile && toBank -> listOf(TransferRail.VODACOM_TO_BANK)
            fromMobile && toMobile -> {
                if (isVodacom(fromAccount) && isVodacom(toAccount)) {
                    listOf(TransferRail.VODACOM_SAME_NETWORK)
                } else {
                    listOf(TransferRail.VODACOM_OTHER_NETWORK)
                }
            }
            fromBank && toCash -> listOf(
                TransferRail.CRDB_TO_CASH_ATM,
                TransferRail.CRDB_TO_CASH_OTC_SAVINGS,
                TransferRail.CRDB_TO_CASH_OTC_CURRENT
            )
            fromBank && toMobile -> listOf(TransferRail.CRDB_TO_MOBILE)
            fromBank && toBank -> {
                if (isCrdb(fromAccount) && isCrdb(toAccount)) {
                    listOf(TransferRail.CRDB_TO_CRDB)
                } else {
                    listOf(TransferRail.CRDB_TO_OTHER_BANK)
                }
            }
            else -> emptyList()
        }
    }

    /**
     * Strictly matches a tariff fee without guessing.
     * Returns null if account route/payment type cannot be mapped to a known rail or no tier matches [amount].
     */
    fun findBestTariffMatch(
        schedules: List<TariffSchedule>,
        fromAccount: AccountEntity?,
        toAccount: AccountEntity?,
        amount: Double,
        explicitRail: TransferRail? = null
    ): TariffMatchResult? {
        if (amount <= 0.0 || fromAccount == null) return null
        if (explicitRail != null) {
            val schedule = schedules.firstOrNull { it.rail == explicitRail } ?: return null
            return matchSchedule(schedule, amount, isRecommended = true)
        }
        val candidateRails = detectStrictTransferRails(fromAccount, toAccount)
        if (candidateRails.isEmpty()) return null
        val primaryRail = candidateRails.first()
        val primarySchedule = schedules.firstOrNull { it.rail == primaryRail } ?: return null
        return matchSchedule(primarySchedule, amount, isRecommended = true)
    }

    fun suggestForTransfer(
        schedules: List<TariffSchedule>,
        fromAccount: AccountEntity?,
        toAccount: AccountEntity?,
        amount: Double
    ): List<TariffMatchResult> {
        if (amount <= 0.0) return emptyList()
        val preferred = detectPreferredRails(fromAccount, toAccount)
        val recommendedMatches = preferred.mapNotNull { rail ->
            val sched = schedules.firstOrNull { it.rail == rail } ?: return@mapNotNull null
            matchSchedule(sched, amount, isRecommended = true)
        }
        val otherMatches = schedules
            .filter { it.rail !in preferred }
            .mapNotNull { sched -> matchSchedule(sched, amount, isRecommended = false) }
        return recommendedMatches + otherMatches
    }
}

object DefaultTransferTariffs {

    private fun vodacomTier(
        idx: Int,
        from: Double,
        to: Double?,
        fee: Double,
        levy: Double = 0.0
    ) = TariffTier(
        id = "voda_${idx}_${from.toLong()}",
        fromAmount = from,
        toAmount = to,
        fee = fee,
        governmentLevy = levy
    )

    private fun crdbTier(
        prefix: String,
        idx: Int,
        from: Double,
        to: Double?,
        fee: Double,
        percentageRate: Double = 0.0,
        maxFee: Double? = null
    ) = TariffTier(
        id = "${prefix}_${idx}_${from.toLong()}",
        fromAmount = from,
        toAmount = to,
        fee = fee,
        percentageRate = percentageRate,
        maxFee = maxFee
    )

    fun allSchedules(): List<TariffSchedule> {
        // Raw rows transcribed directly from Vodacom M-Pesa Transaction Fees (starting 1st July 2023)
        // Tuple: from, to (null = >3,000,000), sameNetwork, otherNetwork, outsideWallet, cashFee, cashLevy, toBank
        data class VodaRow(
            val from: Double,
            val to: Double?,
            val sameNet: Double,
            val otherNet: Double,
            val outsideWallet: Double,
            val cashFee: Double,
            val cashLevy: Double,
            val toBank: Double
        )

        val vodaRows = listOf(
            VodaRow(200.0, 499.0, 15.0, 15.0, 0.0, 80.0, 10.0, 100.0),
            VodaRow(500.0, 999.0, 15.0, 15.0, 0.0, 175.0, 10.0, 100.0),
            VodaRow(1_000.0, 1_999.0, 30.0, 35.0, 375.0, 350.0, 10.0, 100.0),
            VodaRow(2_000.0, 2_999.0, 30.0, 45.0, 375.0, 400.0, 10.0, 200.0),
            VodaRow(3_000.0, 3_999.0, 50.0, 68.0, 650.0, 600.0, 14.0, 200.0),
            VodaRow(4_000.0, 4_999.0, 60.0, 81.0, 710.0, 650.0, 27.0, 400.0),
            VodaRow(5_000.0, 6_999.0, 130.0, 180.0, 1_080.0, 950.0, 54.0, 800.0),
            VodaRow(7_000.0, 9_999.0, 150.0, 180.0, 1_150.0, 1_000.0, 56.0, 800.0),
            VodaRow(10_000.0, 14_999.0, 350.0, 495.0, 1_800.0, 1_450.0, 102.0, 1_200.0),
            VodaRow(15_000.0, 19_999.0, 360.0, 495.0, 2_210.0, 1_450.0, 195.0, 1_200.0),
            VodaRow(20_000.0, 29_999.0, 380.0, 540.0, 2_230.0, 1_850.0, 306.0, 1_800.0),
            VodaRow(30_000.0, 39_999.0, 400.0, 612.0, 2_750.0, 1_850.0, 351.0, 2_400.0),
            VodaRow(40_000.0, 49_999.0, 410.0, 675.0, 3_110.0, 2_350.0, 419.0, 2_400.0),
            VodaRow(50_000.0, 99_999.0, 720.0, 1_125.0, 4_370.0, 2_700.0, 573.0, 2_800.0),
            VodaRow(100_000.0, 199_999.0, 1_000.0, 1_440.0, 6_300.0, 3_650.0, 707.0, 3_600.0),
            VodaRow(200_000.0, 299_999.0, 1_200.0, 1_710.0, 7_700.0, 5_300.0, 821.0, 5_000.0),
            VodaRow(300_000.0, 399_999.0, 1_500.0, 2_070.0, 8_500.0, 6_500.0, 838.0, 6_000.0),
            VodaRow(400_000.0, 499_999.0, 1_500.0, 2_250.0, 9_000.0, 7_000.0, 982.0, 6_000.0),
            VodaRow(500_000.0, 599_999.0, 2_200.0, 2_880.0, 10_200.0, 7_500.0, 1_245.0, 8_000.0),
            VodaRow(600_000.0, 699_999.0, 3_300.0, 3_870.0, 11_300.0, 8_000.0, 1_532.0, 8_000.0),
            VodaRow(700_000.0, 799_999.0, 3_300.0, 3_870.0, 11_300.0, 8_000.0, 1_700.0, 8_000.0),
            VodaRow(800_000.0, 899_999.0, 3_500.0, 3_870.0, 11_500.0, 8_000.0, 1_750.0, 9_000.0),
            VodaRow(900_000.0, 1_000_000.0, 3_500.0, 5_400.0, 11_500.0, 8_000.0, 1_776.0, 9_000.0),
            VodaRow(1_000_001.0, 3_000_000.0, 5_000.0, 5_400.0, 11_500.0, 8_000.0, 1_875.0, 11_100.0),
            VodaRow(3_000_001.0, null, 5_000.0, 5_400.0, 11_500.0, 10_000.0, 2_000.0, 11_100.0)
        )

        val vodacomNote = "Vodacom M-Pesa Tariff (eff. July 2023). No government levy on M-Pesa, other networks, or bank transfers."

        return listOf(
            TariffSchedule(
                id = TransferRail.VODACOM_SAME_NETWORK.id,
                provider = TariffProvider.VODACOM,
                rail = TransferRail.VODACOM_SAME_NETWORK,
                title = TransferRail.VODACOM_SAME_NETWORK.title,
                effectiveNote = vodacomNote,
                tiers = vodaRows.mapIndexed { i, r -> vodacomTier(i, r.from, r.to, r.sameNet) },
                extraNotes = "No government levy applies."
            ),
            TariffSchedule(
                id = TransferRail.VODACOM_OTHER_NETWORK.id,
                provider = TariffProvider.VODACOM,
                rail = TransferRail.VODACOM_OTHER_NETWORK,
                title = TransferRail.VODACOM_OTHER_NETWORK.title,
                effectiveNote = vodacomNote,
                tiers = vodaRows.mapIndexed { i, r -> vodacomTier(i + 100, r.from, r.to, r.otherNet) },
                extraNotes = "No government levy applies."
            ),
            TariffSchedule(
                id = TransferRail.VODACOM_OUTSIDE_WALLET.id,
                provider = TariffProvider.VODACOM,
                rail = TransferRail.VODACOM_OUTSIDE_WALLET,
                title = TransferRail.VODACOM_OUTSIDE_WALLET.title,
                effectiveNote = vodacomNote,
                tiers = vodaRows.mapIndexed { i, r -> vodacomTier(i + 200, r.from, r.to, r.outsideWallet) },
                extraNotes = "Sending outside other network wallets."
            ),
            TariffSchedule(
                id = TransferRail.VODACOM_TO_BANK.id,
                provider = TariffProvider.VODACOM,
                rail = TransferRail.VODACOM_TO_BANK,
                title = TransferRail.VODACOM_TO_BANK.title,
                effectiveNote = vodacomNote,
                tiers = vodaRows.mapIndexed { i, r -> vodacomTier(i + 300, r.from, r.to, r.toBank) },
                extraNotes = "No government levy on M-Pesa ↔ Bank transfers."
            ),
            TariffSchedule(
                id = TransferRail.VODACOM_TO_CASH.id,
                provider = TariffProvider.VODACOM,
                rail = TransferRail.VODACOM_TO_CASH,
                title = TransferRail.VODACOM_TO_CASH.title,
                effectiveNote = vodacomNote,
                tiers = vodaRows.mapIndexed { i, r -> vodacomTier(i + 400, r.from, r.to, r.cashFee, r.cashLevy) },
                extraNotes = "Total = M-Pesa Transaction Fee + Government Levy."
            ),
            // ==================== CRDB BANK (2026 DISCLOSURE) ====================
            TariffSchedule(
                id = TransferRail.CRDB_TO_CRDB.id,
                provider = TariffProvider.CRDB,
                rail = TransferRail.CRDB_TO_CRDB,
                title = TransferRail.CRDB_TO_CRDB.title,
                effectiveNote = "CRDB Bank Minimum Disclosure 2026 (VAT inclusive).",
                tiers = listOf(
                    crdbTier("crdb_int", 0, 1.0, null, 0.0)
                ),
                extraNotes = "Within CRDB transfers (Internet Banking, SimBanking own & 3rd party, Standing Orders) are FREE."
            ),
            TariffSchedule(
                id = TransferRail.CRDB_TO_OTHER_BANK.id,
                provider = TariffProvider.CRDB,
                rail = TransferRail.CRDB_TO_OTHER_BANK,
                title = TransferRail.CRDB_TO_OTHER_BANK.title,
                effectiveNote = "CRDB Bank Minimum Disclosure 2026 — TISS Outward Transfers (VAT inclusive).",
                tiers = listOf(
                    crdbTier("crdb_tiss", 0, 1.0, 10_000_000.0, 2_360.0),
                    crdbTier("crdb_tiss", 1, 10_000_001.0, 30_000_000.0, 5_900.0),
                    crdbTier("crdb_tiss", 2, 30_000_001.0, null, 11_800.0)
                ),
                extraNotes = "Inward TISS: Free. Standing Order to other banks: TSh 17,700. Published sheet labels top TISS band 50,000,001+."
            ),
            TariffSchedule(
                id = TransferRail.CRDB_TO_MOBILE.id,
                provider = TariffProvider.CRDB,
                rail = TransferRail.CRDB_TO_MOBILE,
                title = TransferRail.CRDB_TO_MOBILE.title,
                effectiveNote = "CRDB Bank Minimum Disclosure 2026 — SimBanking Transfer to MNOs (VAT inclusive).",
                tiers = listOf(
                    crdbTier("crdb_mno", 0, 100.0, 999.0, 10.0),
                    crdbTier("crdb_mno", 1, 1_000.0, 1_999.0, 50.0),
                    crdbTier("crdb_mno", 2, 2_000.0, 2_999.0, 100.0),
                    crdbTier("crdb_mno", 3, 3_000.0, 3_999.0, 100.0),
                    crdbTier("crdb_mno", 4, 4_000.0, 4_999.0, 200.0),
                    crdbTier("crdb_mno", 5, 5_000.0, 6_999.0, 400.0),
                    crdbTier("crdb_mno", 6, 7_000.0, 9_999.0, 700.0),
                    crdbTier("crdb_mno", 7, 10_000.0, 29_999.0, 1_200.0),
                    crdbTier("crdb_mno", 8, 30_000.0, 39_999.0, 1_600.0),
                    crdbTier("crdb_mno", 9, 40_000.0, 49_999.0, 2_000.0),
                    crdbTier("crdb_mno", 10, 50_000.0, 99_999.0, 2_500.0),
                    crdbTier("crdb_mno", 11, 100_000.0, 199_999.0, 3_000.0),
                    crdbTier("crdb_mno", 12, 200_000.0, 299_999.0, 4_000.0),
                    crdbTier("crdb_mno", 13, 300_000.0, 399_999.0, 4_500.0),
                    crdbTier("crdb_mno", 14, 400_000.0, 499_999.0, 4_500.0),
                    crdbTier("crdb_mno", 15, 500_000.0, null, 5_000.0)
                ),
                extraNotes = "SimBanking transfers from CRDB to mobile networks (VAT inclusive)."
            ),
            TariffSchedule(
                id = TransferRail.CRDB_TO_CASH_ATM.id,
                provider = TariffProvider.CRDB,
                rail = TransferRail.CRDB_TO_CASH_ATM,
                title = TransferRail.CRDB_TO_CASH_ATM.title,
                effectiveNote = "CRDB Bank Minimum Disclosure 2026 — CRDB ATMs (VAT inclusive).",
                tiers = listOf(
                    crdbTier("crdb_atm", 0, 5_000.0, 19_999.0, 1_200.0),
                    crdbTier("crdb_atm", 1, 20_000.0, 49_999.0, 1_300.0),
                    crdbTier("crdb_atm", 2, 50_000.0, 99_999.0, 1_500.0),
                    crdbTier("crdb_atm", 3, 100_000.0, 199_999.0, 1_600.0),
                    crdbTier("crdb_atm", 4, 200_000.0, 399_999.0, 1_700.0),
                    crdbTier("crdb_atm", 5, 400_000.0, 499_999.0, 2_200.0),
                    crdbTier("crdb_atm", 6, 500_000.0, 599_999.0, 2_500.0),
                    crdbTier("crdb_atm", 7, 600_000.0, 799_999.0, 3_000.0),
                    crdbTier("crdb_atm", 8, 800_000.0, 1_000_000.0, 4_000.0)
                ),
                extraNotes = "Other local banks' ATMs: TSh 4,720 flat. Outside country ATMs: TSh 10,030 + 1%."
            ),
            TariffSchedule(
                id = TransferRail.CRDB_TO_CASH_OTC_SAVINGS.id,
                provider = TariffProvider.CRDB,
                rail = TransferRail.CRDB_TO_CASH_OTC_SAVINGS,
                title = TransferRail.CRDB_TO_CASH_OTC_SAVINGS.title,
                effectiveNote = "CRDB Bank Minimum Disclosure 2026 — Branch Counter Savings (VAT inclusive).",
                tiers = listOf(
                    crdbTier("crdb_otcs", 0, 1.0, 100_000.0, 4_920.0),
                    crdbTier("crdb_otcs", 1, 100_001.0, 500_000.0, 5_700.0),
                    crdbTier("crdb_otcs", 2, 500_001.0, 1_000_000.0, 6_200.0),
                    crdbTier("crdb_otcs", 3, 1_000_001.0, 5_000_000.0, 8_100.0),
                    crdbTier("crdb_otcs", 4, 5_000_001.0, 10_000_000.0, 11_500.0),
                    crdbTier("crdb_otcs", 5, 10_000_001.0, 15_000_000.0, 17_500.0),
                    crdbTier("crdb_otcs", 6, 15_000_001.0, 25_000_000.0, 24_500.0),
                    crdbTier("crdb_otcs", 7, 25_000_001.0, null, 0.0, percentageRate = 0.12, maxFee = 177_000.0)
                ),
                extraNotes = "Above TSh 25M: 0.12% (max TSh 177,000)."
            ),
            TariffSchedule(
                id = TransferRail.CRDB_TO_CASH_OTC_CURRENT.id,
                provider = TariffProvider.CRDB,
                rail = TransferRail.CRDB_TO_CASH_OTC_CURRENT,
                title = TransferRail.CRDB_TO_CASH_OTC_CURRENT.title,
                effectiveNote = "CRDB Bank Minimum Disclosure 2026 — Branch Counter Current (VAT inclusive).",
                tiers = listOf(
                    crdbTier("crdb_otcc", 0, 1.0, 100_000.0, 7_000.0),
                    crdbTier("crdb_otcc", 1, 100_001.0, 500_000.0, 7_500.0),
                    crdbTier("crdb_otcc", 2, 500_001.0, 1_000_000.0, 8_000.0),
                    crdbTier("crdb_otcc", 3, 1_000_001.0, 5_000_000.0, 10_000.0),
                    crdbTier("crdb_otcc", 4, 5_000_001.0, 10_000_000.0, 15_500.0),
                    crdbTier("crdb_otcc", 5, 10_000_001.0, 15_000_000.0, 20_000.0),
                    crdbTier("crdb_otcc", 6, 15_000_001.0, 25_000_000.0, 28_000.0),
                    crdbTier("crdb_otcc", 7, 25_000_001.0, null, 0.0, percentageRate = 0.12, maxFee = 177_000.0)
                ),
                extraNotes = "Above TSh 25M: 0.12% (max TSh 177,000)."
            )
        )
    }
}
