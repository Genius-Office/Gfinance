package com.example

import com.example.data.local.TransactionEntity
import com.example.domain.SmsCategoryCatalog
import com.example.domain.SmsExpenseClassification
import com.example.domain.SmsExpenseClassificationKey
import com.example.domain.SmsOwnAccount
import com.example.domain.SmsParseAction
import com.example.domain.SmsRecentTransaction
import com.example.domain.SmsSensorConfig
import com.example.domain.SmsTransactionParser
import com.example.domain.TariffProvider
import com.example.domain.TariffSchedule
import com.example.domain.TariffTier
import com.example.domain.TransferRail
import com.example.domain.starter.StarterCatalog
import org.junit.Assert.*
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

/**
 * Unit & acceptance test suite for the "Detector upgrade from real messages"
 * specification (Pages 8–11), covering priority order, LUKU & loan formulas,
 * dual-SMS merges in either arrival order, Add tariffs, Expense classification,
 * TID timestamps, day-first dates, inayoishia account matching, and unknown-format review.
 */
class SmsRealMessagesUpgradeTest {

    private val eatTz = TimeZone.getTimeZone("Africa/Dar_es_Salaam")

    private val catalog = SmsCategoryCatalog(
        expenseGroups = mapOf(
            "Food & Beverages" to listOf("Groceries", "Outings"),
            "Transport" to listOf("Daladala", "Car Fuel"),
            "Airtime & Internet" to listOf("Airtime", "Internet Bundles"),
            "Home & Utilities" to listOf("Rent", "Electricity", "Water"),
            "Government" to listOf("Traffic Fines", "Taxes"),
            "Debt Repayment" to listOf("Mobile Loan", "Bank Loan"),
            "Transaction Fees" to listOf("M-Pesa Fees"),
            "Others" to emptyList()
        ),
        incomeGroups = mapOf(
            "Primary Income" to listOf("Salary"),
            "Loan" to listOf("Mobile Loan", "Bank Loan"),
            "Others" to emptyList()
        )
    )

    private val ownAccounts = listOf(
        SmsOwnAccount(
            id = 1L, name = "M-Pesa (Vodacom)", type = "CHECKING", group = "Mobile Money", currency = "TZS",
            phoneNumbers = listOf("0755000111", "255755000111"), senderIds = listOf("M-PESA", "MPESA", "SONGESHA"),
            sourceId = StarterCatalog.ID_ACC_MPESA
        ),
        SmsOwnAccount(
            id = 2L, name = "HaloPesa", type = "CHECKING", group = "Mobile Money", currency = "TZS",
            phoneNumbers = listOf("0622000222"), senderIds = listOf("HALOPESA", "HALO PESA"),
            sourceId = StarterCatalog.ID_ACC_HALOPESA
        ),
        SmsOwnAccount(
            id = 3L, name = "Airtel Money", type = "CHECKING", group = "Mobile Money", currency = "TZS",
            phoneNumbers = listOf("0788000333"), senderIds = listOf("AIRTELMONEY", "AIRTEL MONEY", "AIRTEL"),
            sourceId = StarterCatalog.ID_ACC_AIRTEL
        ),
        SmsOwnAccount(
            id = 4L, name = "NMB", type = "BANK", group = "Banks", currency = "TZS",
            accountNumbers = listOf("20110044829", "4829"), senderIds = listOf("NMB", "NMB BANK"),
            sourceId = StarterCatalog.ID_ACC_NMB
        ),
        SmsOwnAccount(
            id = 5L, name = "Cash in Hand", type = "CASH", group = "Cash", currency = "TZS",
            sourceId = StarterCatalog.ID_ACC_CASH
        )
    )

    private val sampleTariffs = listOf(
        TariffSchedule(
            id = TransferRail.CRDB_TO_CASH_ATM.id,
            provider = TariffProvider.CRDB,
            rail = TransferRail.CRDB_TO_CASH_ATM,
            title = "Bank ATM Withdrawal",
            effectiveNote = "Test schedule",
            tiers = listOf(
                TariffTier(id = "t1", fromAmount = 1_000.0, toAmount = 500_000.0, fee = 2_000.0, governmentLevy = 300.0)
            )
        ),
        TariffSchedule(
            id = TransferRail.VODACOM_TO_CASH.id,
            provider = TariffProvider.VODACOM,
            rail = TransferRail.VODACOM_TO_CASH,
            title = "M-Pesa Cash Out",
            effectiveNote = "Test schedule",
            tiers = listOf(
                TariffTier(id = "t2", fromAmount = 1_000.0, toAmount = 200_000.0, fee = 1_500.0, governmentLevy = 145.0)
            )
        )
    )

    private fun eatMillis(year: Int, month1: Int, day: Int, hour: Int = 10, min: Int = 0): Long =
        Calendar.getInstance(eatTz).apply {
            set(year, month1 - 1, day, hour, min, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

    // 1. NMB Umetoa 100,000 + inayoishia account ending + Add tariffs ON vs OFF (Extra test 4)
    @Test
    fun nmb_withdrawal_with_inayoishia_and_add_tariffs_on_vs_off() {
        val sms = "Ndugu mteja, Umetoa TZS 100,000 kutoka akaunti inayoishia na 4829 tarehe 17-03-2026."
        val cfgOn = SmsSensorConfig(isEnabled = true, estimateFeesFromTariffs = true)
        val resOn = SmsTransactionParser.parseSms(
            senderAddress = "NMB",
            smsBody = sms,
            config = cfgOn,
            ownAccounts = ownAccounts,
            categoryCatalog = catalog,
            tariffSchedules = sampleTariffs
        )
        assertTrue(resOn.isMatched)
        assertEquals("TRANSFER", resOn.type)
        assertEquals(4L, resOn.fromAccountId)
        assertEquals(5L, resOn.toAccountId)
        assertEquals(100_000.0, resOn.amount, 0.01)
        assertEquals(2_300.0, resOn.fee, 0.01)
        assertTrue("Estimated tariff fee must be flagged as estimated", resOn.isFeeEstimated)
        assertTrue("Estimated tariff fee must raise a red flag", resOn.needsCheck)
        assertTrue(resOn.checkNote.contains("Estimated", ignoreCase = true))

        // Extra Test 4: Turning Add tariffs OFF adds NO estimated fees!
        val cfgOff = SmsSensorConfig(isEnabled = true, estimateFeesFromTariffs = false)
        val resOff = SmsTransactionParser.parseSms(
            senderAddress = "NMB",
            smsBody = sms,
            config = cfgOff,
            ownAccounts = ownAccounts,
            categoryCatalog = catalog,
            tariffSchedules = sampleTariffs
        )
        assertEquals(0.0, resOff.fee, 0.01)
        assertFalse(resOff.isFeeEstimated)
    }

    // 2. Agent Umetoa 17,500 or 3,500, Makato 0 -> stated 0 ALWAYS wins even with Add tariffs ON
    @Test
    fun agent_withdrawal_with_makato_zero_never_estimated() {
        val sms = "Confirmed. Umetoa 17,500.00 Tsh kwa wakala 445566. Makato 0. Salio Tsh 42,500."
        val res = SmsTransactionParser.parseSms(
            senderAddress = "M-PESA",
            smsBody = sms,
            config = SmsSensorConfig(isEnabled = true, estimateFeesFromTariffs = true),
            ownAccounts = ownAccounts,
            categoryCatalog = catalog,
            tariffSchedules = sampleTariffs
        )
        assertTrue(res.isMatched)
        assertEquals("TRANSFER", res.type)
        assertEquals(1L, res.fromAccountId)
        assertEquals(5L, res.toAccountId)
        assertEquals(17_500.0, res.amount, 0.01)
        assertEquals("Stated Makato 0 must ALWAYS win over tariffs", 0.0, res.fee, 0.01)
        assertTrue(res.feeExplicitlyStated)
        assertFalse(res.isFeeEstimated)
    }

    // 3. HaloPesa Withdrew 12,000 (fees 1,300 + 102 = 1,402) & M-Pesa Withdraw 105,000 / 19,000
    @Test
    fun halopesa_and_mpesa_withdrawals_extract_exact_fees_and_totals() {
        val haloSms = "HP88122 Confirmed. Withdrew TZS 12,000. Fee 1,300, Levy 102. New balance TZS 5,598."
        val haloRes = SmsTransactionParser.parseSms("HALOPESA", haloSms, SmsSensorConfig(), ownAccounts = ownAccounts, categoryCatalog = catalog)
        assertEquals("TRANSFER", haloRes.type)
        assertEquals(2L, haloRes.fromAccountId)
        assertEquals(5L, haloRes.toAccountId)
        assertEquals(12_000.0, haloRes.amount, 0.01)
        assertEquals(1_402.0, haloRes.fee, 0.01)

        val mpesa105 = "MP99001 Confirmed. Withdraw Tsh105,000.00 at agent 12345. Total fee Tsh4,357.00 (Fee Tsh3,500 + Government levy Tsh857). New balance Tsh20,643."
        val r105 = SmsTransactionParser.parseSms("M-PESA", mpesa105, SmsSensorConfig(), ownAccounts = ownAccounts, categoryCatalog = catalog)
        assertEquals("TRANSFER", r105.type)
        assertEquals(105_000.0, r105.amount, 0.01)
        assertEquals(4_357.0, r105.fee, 0.01)
        assertEquals(109_357.0, r105.amount + r105.fee, 0.01)

        val mpesa19 = "MP99002 Confirmed. Withdraw Tsh19,000.00. Fee Tsh1,645.00."
        val r19 = SmsTransactionParser.parseSms("M-PESA", mpesa19, SmsSensorConfig(), ownAccounts = ownAccounts, categoryCatalog = catalog)
        assertEquals("TRANSFER", r19.type)
        assertEquals(19_000.0, r19.amount, 0.01)
        assertEquals(1_645.0, r19.fee, 0.01)
        assertEquals(20_645.0, r19.amount + r19.fee, 0.01)
    }

    // 4. NMB 30,000 / 27,500 kimewekwa -> Cash to NMB deposit, fee ALWAYS 0 (never estimated!)
    @Test
    fun nmb_kimewekwa_is_deposit_cash_to_nmb_with_zero_fee() {
        val sms = "Ndugu mteja, kiasi cha TZS 30,000 kimewekwa kwenye akaunti inayoishia na 4829 tarehe 21/09/2026."
        val res = SmsTransactionParser.parseSms(
            senderAddress = "NMB",
            smsBody = sms,
            config = SmsSensorConfig(isEnabled = true, estimateFeesFromTariffs = true),
            ownAccounts = ownAccounts,
            categoryCatalog = catalog,
            tariffSchedules = sampleTariffs
        )
        assertEquals("TRANSFER", res.type)
        assertEquals(5L, res.fromAccountId)
        assertEquals(4L, res.toAccountId)
        assertEquals(30_000.0, res.amount, 0.01)
        assertEquals(0.0, res.fee, 0.01)
        assertFalse("Must never estimate fees for deposits", res.isFeeEstimated)
    }

    // 5. Extra Test 1: Two Airtel loan messages create ONE loan in EITHER arrival order
    @Test
    fun extraTest1_twoAirtelLoanMessagesCreateOneLoanInEitherArrivalOrder() {
        val ts = eatMillis(2025, 11, 29, 10, 0)
        val msgA = "Airtel loan 18,400 credited. Due 06/12/2025, repay 21,344."
        val msgB = "Mkopo Umetolewa TZS 18,400. Tarehe ya mwisho 06/12/2025, kulipa 21,344."

        // Order A -> B
        val resA = SmsTransactionParser.parseSms("AIRTEL MONEY", msgA, SmsSensorConfig(), ownAccounts = ownAccounts, categoryCatalog = catalog, receivedAtMillis = ts)
        assertEquals(SmsParseAction.ADD, resA.action)
        assertEquals("INCOME", resA.type)
        assertEquals("Loan", resA.category)
        assertEquals(18_400.0, resA.amount, 0.01)
        assertEquals(21_344.0, resA.loanRepaymentDueAmount, 0.01)
        assertEquals(2_944.0, resA.loanChargeAmount, 0.01)
        assertTrue(resA.note.contains("06/12/2025"))

        val existingFromA = SmsRecentTransaction(
            id = 501L, type = resA.type, amount = resA.amount, currency = resA.currency,
            dateMillis = resA.dateMillis, provider = resA.provider, toAccountId = resA.toAccountId,
            category = resA.category, subcategory = resA.subcategory, rawText = msgA
        )
        val resBSecond = SmsTransactionParser.parseSms(
            "AIRTEL MONEY", msgB, SmsSensorConfig(), ownAccounts = ownAccounts,
            recentTransactions = listOf(existingFromA), categoryCatalog = catalog, receivedAtMillis = ts + 60_000L
        )
        assertEquals("Second Airtel loan SMS must MERGE into first", SmsParseAction.MERGE, resBSecond.action)
        assertEquals(501L, resBSecond.mergeWithId)

        // Reverse Order B -> A
        val resBFirst = SmsTransactionParser.parseSms("AIRTEL MONEY", msgB, SmsSensorConfig(), ownAccounts = ownAccounts, categoryCatalog = catalog, receivedAtMillis = ts)
        assertEquals(SmsParseAction.ADD, resBFirst.action)
        assertEquals("Loan", resBFirst.category)
        assertEquals(2_944.0, resBFirst.loanChargeAmount, 0.01)

        val existingFromB = SmsRecentTransaction(
            id = 502L, type = resBFirst.type, amount = resBFirst.amount, currency = resBFirst.currency,
            dateMillis = resBFirst.dateMillis, provider = resBFirst.provider, toAccountId = resBFirst.toAccountId,
            category = resBFirst.category, subcategory = resBFirst.subcategory, rawText = msgB
        )
        val resASecond = SmsTransactionParser.parseSms(
            "AIRTEL MONEY", msgA, SmsSensorConfig(), ownAccounts = ownAccounts,
            recentTransactions = listOf(existingFromB), categoryCatalog = catalog, receivedAtMillis = ts + 60_000L
        )
        assertEquals("Reverse arrival order must also MERGE into one loan", SmsParseAction.MERGE, resASecond.action)
        assertEquals(502L, resASecond.mergeWithId)
    }

    // 6. Extra Test 3: M-Pesa loan 54,000 (43,740 paid in) is NOT a deposit + Songesha exact fees + Umelipa 8,535 repayment
    @Test
    fun extraTest3_mpesaLoanNotRecordedAsDepositAndSongeshaLoansAndRepayment() {
        val mpesaLoanSms = "Imethibitishwa. Umepokea mkopo TZS 54,000, kiasi cha 43,740 paid in (imewekwa kwenye akaunti yako ya M-Pesa)."
        val loanRes = SmsTransactionParser.parseSms("M-PESA", mpesaLoanSms, SmsSensorConfig(estimateFeesFromTariffs = true), ownAccounts = ownAccounts, categoryCatalog = catalog, tariffSchedules = sampleTariffs)
        assertEquals("Loan credited to M-Pesa must be INCOME/Loan, NEVER TRANSFER deposit", "INCOME", loanRes.type)
        assertEquals("Loan", loanRes.category)
        assertEquals("Balance must rise by 43,740 paid in", 43_740.0, loanRes.amount, 0.01)
        assertEquals(54_000.0, loanRes.loanPrincipalAmount, 0.01)
        assertEquals(10_260.0, loanRes.loanChargeAmount, 0.01)
        assertEquals(0.0, loanRes.fee, 0.01)
        assertTrue(
            "Loan income must be excluded from earnings",
            StarterCatalog.isNonEarningsIncome(TransactionEntity(title = loanRes.cleanTitle, amount = loanRes.amount, type = loanRes.type, category = loanRes.category))
        )

        val songesha1 = "Imethibitishwa. Umepokea nyongeza ya Songesha TZS 2,935. Application fee 176, loan fee 117 per day."
        val s1 = SmsTransactionParser.parseSms("SONGESHA", songesha1, SmsSensorConfig(), ownAccounts = ownAccounts, categoryCatalog = catalog)
        assertEquals("INCOME", s1.type)
        assertEquals("Loan", s1.category)
        assertEquals(2_935.0, s1.amount, 0.01)
        assertTrue(s1.note.contains("application fee 176"))
        assertTrue(s1.note.contains("loan fee 117 per day"))

        val songesha2 = "Imethibitishwa. Umepokea nyongeza ya Songesha TZS 3,455. Application fee 214, loan fee 135 per day."
        val s2 = SmsTransactionParser.parseSms("SONGESHA", songesha2, SmsSensorConfig(), ownAccounts = ownAccounts, categoryCatalog = catalog)
        assertEquals(3_455.0, s2.amount, 0.01)
        assertTrue(s2.note.contains("application fee 214"))
        assertTrue(s2.note.contains("loan fee 135 per day"))

        val repaySms = "Imethibitishwa. Umelipa Tsh 8,535 kulipa deni la Songesha. Salio la deni ni Tsh 14,200."
        val repay = SmsTransactionParser.parseSms("M-PESA", repaySms, SmsSensorConfig(), ownAccounts = ownAccounts, categoryCatalog = catalog)
        assertEquals("EXPENSE", repay.type)
        assertEquals("Debt Repayment", repay.category)
        assertEquals("Must pick 8,535 paid, NEVER Salio la deni 14,200", 8_535.0, repay.amount, 0.01)
    }

    // 7. Extra Test 2: LUKU token + payment create ONE expense in either order + 1.22 breakdown + M-Pesa 10,000 to LUKU fee 200
    @Test
    fun extraTest2_lukuTokenAndPaymentMergeInEitherOrderWithBreakdownAndOwnPhoneNeverTransfer() {
        val ts = eatMillis(2026, 12, 27, 9, 0)
        val tokenSms = "LUKU Token: 1234-5678-9012-3456-7890 Meter 24000000000 5.6 KWH TOTAL 2,000.00. VAT 295.08 EWURA 16.39 REA 49.18."
        val paySms = "MP77711 Confirmed. Bought LUKU 2,000 TZS for meter 24000000000 via 0755000111. Fee: 0 TZS."

        // Token first -> Payment second
        val rToken = SmsTransactionParser.parseSms("LUKU", tokenSms, SmsSensorConfig(), ownAccounts = ownAccounts, categoryCatalog = catalog, receivedAtMillis = ts)
        assertEquals("EXPENSE", rToken.type)
        assertEquals("Home & Utilities", rToken.category)
        assertEquals("Electricity", rToken.subcategory)
        assertEquals(2_000.0, rToken.amount, 0.01)
        assertTrue("LUKU note must include cost = 2000/1.22 = 1639.34", rToken.note.contains("1639.34"))
        assertTrue("LUKU note must include units KWH", rToken.note.contains("5.6 KWH"))
        assertTrue("LUKU note must include token", rToken.note.contains("1234-5678"))

        val existingToken = SmsRecentTransaction(
            id = 601L, type = rToken.type, amount = rToken.amount, currency = rToken.currency,
            dateMillis = rToken.dateMillis, title = rToken.cleanTitle, notes = rToken.note,
            category = rToken.category, subcategory = rToken.subcategory, rawText = tokenSms
        )
        val rPaySecond = SmsTransactionParser.parseSms(
            "M-PESA", paySms, SmsSensorConfig(), ownAccounts = ownAccounts,
            recentTransactions = listOf(existingToken), categoryCatalog = catalog, receivedAtMillis = ts + 30_000L
        )
        assertEquals("LUKU payment + token must merge into ONE expense", SmsParseAction.MERGE, rPaySecond.action)
        assertEquals(601L, rPaySecond.mergeWithId)

        // Reverse: Payment first -> Token second
        val rPayFirst = SmsTransactionParser.parseSms("M-PESA", paySms, SmsSensorConfig(), ownAccounts = ownAccounts, categoryCatalog = catalog, receivedAtMillis = ts)
        assertEquals("EXPENSE", rPayFirst.type) // Own phone 0755000111 in LUKU SMS did NOT turn it into a transfer!
        val existingPay = SmsRecentTransaction(
            id = 602L, type = rPayFirst.type, amount = rPayFirst.amount, currency = rPayFirst.currency,
            dateMillis = rPayFirst.dateMillis, title = rPayFirst.cleanTitle, notes = rPayFirst.note,
            category = rPayFirst.category, subcategory = rPayFirst.subcategory, rawText = paySms
        )
        val rTokenSecond = SmsTransactionParser.parseSms(
            "LUKU", tokenSms, SmsSensorConfig(), ownAccounts = ownAccounts,
            recentTransactions = listOf(existingPay), categoryCatalog = catalog, receivedAtMillis = ts + 30_000L
        )
        assertEquals(SmsParseAction.MERGE, rTokenSecond.action)
        assertEquals(602L, rTokenSecond.mergeWithId)

        // M-Pesa 10,000 to LUKU, fee 200
        val luku10k = "MP88811 Confirmed. Paid TZS 10,000 to LUKU meter 24000000000. Fee TZS 200."
        val r10k = SmsTransactionParser.parseSms("M-PESA", luku10k, SmsSensorConfig(), ownAccounts = ownAccounts, categoryCatalog = catalog)
        assertEquals("EXPENSE", r10k.type)
        assertEquals("Home & Utilities", r10k.category)
        assertEquals(10_000.0, r10k.amount, 0.01)
        assertEquals(200.0, r10k.fee, 0.01)
    }

    // 8. Buy Bundle 500 with own phone + Expense classification override + TID timestamp & whole-word toa
    @Test
    fun buyBundle_expenseClassificationOverride_tidDate_and_wholeWordToa() {
        val bundleSms = "CO251129.0742 Confirmed. Buy Bundle 500 TZS for 0755000111. Fee: 0 TZS."
        val bundleRes = SmsTransactionParser.parseSms("M-PESA", bundleSms, SmsSensorConfig(), ownAccounts = ownAccounts, categoryCatalog = catalog)
        assertEquals("EXPENSE", bundleRes.type)
        assertEquals("Airtime & Internet", bundleRes.category)
        assertEquals("Internet Bundles", bundleRes.subcategory)
        assertEquals(500.0, bundleRes.amount, 0.01)
        assertEquals(0.0, bundleRes.fee, 0.01)

        // Verify TID timestamp fallback CO251129.0742 -> 2025-11-29 07:42 EAT!
        val expectedTidMillis = eatMillis(2025, 11, 29, 7, 42)
        assertEquals(expectedTidMillis, bundleRes.dateMillis)

        // Expense classification override takes priority over default category!
        val customCfg = SmsSensorConfig(
            expenseClassifications = mapOf(
                SmsExpenseClassificationKey.INTERNET_BUNDLES.id to SmsExpenseClassification("Others", "Custom Data")
            )
        )
        val overridden = SmsTransactionParser.parseSms("M-PESA", bundleSms, customCfg, ownAccounts = ownAccounts, categoryCatalog = catalog)
        assertEquals("Others", overridden.category)
        assertEquals("Custom Data", overridden.subcategory)

        // Whole-word "toa" check: "Mtoa huduma" must NOT trigger Withdrawal!
        val nonWithdrawSms = "MP71222 Confirmed. Paid TZS 5,000 to Mtoa Huduma Shop on 7/6/26."
        val nonWd = SmsTransactionParser.parseSms("M-PESA", nonWithdrawSms, SmsSensorConfig(), ownAccounts = ownAccounts, categoryCatalog = catalog)
        assertEquals("Word containing 'toa' must NOT trigger withdrawal", "EXPENSE", nonWd.type)
    }

    // 9. Extra Test 5: Unknown SMS format is kept for review, NOT guessed as green income or expense
    @Test
    fun extraTest5_unknownSmsFormatIsKeptForReviewNotGuessed() {
        val unknownSms = "NMB Notice REF: UNK991122 TZS 45,000.00 CODE 88112."
        val res = SmsTransactionParser.parseSms(
            senderAddress = "NMB",
            smsBody = unknownSms,
            config = SmsSensorConfig(isEnabled = true, filterBySenders = true, filterByKeywords = true),
            ownAccounts = ownAccounts,
            categoryCatalog = catalog
        )
        assertTrue("Unknown financial SMS from allowed sender should be kept for review", res.isMatched)
        assertTrue("Must set isUnknownFormatForReview = true", res.isUnknownFormatForReview)
        assertTrue("Must raise a red flag for user review", res.needsCheck)
        assertTrue("Confidence must be low (< 0.85)", res.confidence < 0.85)
    }
}
