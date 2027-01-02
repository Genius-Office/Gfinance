package com.example.domain

import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.ConcurrentHashMap
import java.util.regex.Pattern
import kotlin.math.abs

/**
 * Pure Kotlin, strictly on-device financial SMS rule engine for GFinance.
 *
 * - Sends zero data to any server or AI service.
 * - Treats SMS body strictly as untrusted data (never executes embedded instructions).
 * - Never invents missing values; records best understanding and sets needsCheck=true when unsure.
 */
object SmsTransactionParser {

    private val eatTimeZone: TimeZone = TimeZone.getTimeZone("Africa/Dar_es_Salaam")
    private val wholeWordPatternCache = ConcurrentHashMap<String, Pattern>()
    private const val TEN_MINUTES_MS = 10L * 60L * 1000L
    private const val SIXTY_MINUTES_MS = 60L * 60L * 1000L
    private const val SEVENTY_TWO_HOURS_MS = 72L * 60L * 60L * 1000L

    private val currencyMap = mapOf(
        "TSH" to "TZS",
        "TZS" to "TZS",
        "KSH" to "KES",
        "KES" to "KES",
        "UGX" to "UGX",
        "USH" to "UGX",
        "RWF" to "RWF",
        "$" to "USD",
        "USD" to "USD",
        "€" to "EUR",
        "EUR" to "EUR",
        "£" to "GBP",
        "GBP" to "GBP",
        "CAD" to "CAD",
        "AUD" to "AUD",
        "INR" to "INR",
        "₹" to "INR",
        "ZAR" to "ZAR",
        "R" to "ZAR",
        "NGN" to "NGN",
        "₦" to "NGN"
    )

    // Non-transaction / failure / advert / OTP cues
    private val failedKeywords = listOf(
        "haijafanikiwa", "imeshindikana", "salio halitoshi", "imerejeshwa", "haijatimia",
        "failed", "insufficient", "cancelled", "canceled", "declined", "unsuccessful",
        "rejected", "not completed", "could not be completed", "transaction error",
        "insufficient funds", "insufficient balance", "invalid pin", "wrong pin"
    )

    private val otpKeywords = listOf(
        "otp", "one time password", "one-time password", "verification code",
        "security code", "namba ya siri", "usimpe mtu", "do not share this code",
        "never share your pin", "your pin is", "passcode", "auth code"
    )

    private val advertKeywords = listOf(
        "% off", "discount", "special offer", "promo code", "win big", "you won",
        "you have won", "lottery", "shinda ", "zawadi ya", "unsubscribe",
        "click here", "buy now", "shop now", "limited time offer", "flash sale",
        "mega sale", "jackpot", "bahati nasibu", "piga *147*", "tuma neno",
        "jiunge na", "ofa maalum"
    )

    private val paymentRequestKeywords = listOf(
        "payment request", "please pay", "kindly pay", "tafadhali lipa",
        "you have been requested", "omba malipo", "requesting payment",
        "reminder: your bill", "invoice due", "please settle"
    )

    private val strongConfirmationWords = listOf(
        "confirmed", "successful", "imethibitishwa", "umefanikiwa", "kimetolewa",
        "umepokea", "umewekewa", "umetuma", "ulizotuma", "umelipa", "umenunua",
        "umetoa", "umeweka", "kimewekwa", "imewekwa", "wekwa", "mkopo umetolewa",
        "has received", "you have received", "you have sent",
        "you have paid", "has been credited", "has been debited", "acct credited",
        "withdrawn", "withdrew", "withdraw", "deposited", "bought", "debited",
        "buy bundle", "kifurushi", "songesha", "luku"
    )

    private val feeKeywords = listOf("total fee", "fee", "vat", "government levy", "ada", "makato", "tozo ya serikali", "charge")
    private val govtTriggerWords = listOf(
        "malipo ya serikali", "gepg", "control number", "namba ya malipo",
        "luku", "tanesco", "dawasa", "tra", "faini", "traffic", "polisi", "leseni"
    )

    private val foodGroceriesClues = listOf("food", "chakula", "supermarket", "butcher", "bucha", "bakery", "market", "soko", "grocery", "groceries", "shoppers")
    private val eatingOutClues = listOf("restaurant", "hotel", "cafe", "grill", "kitchen", "mgahawa", "pizza", "chips", "bar", "bistro", "coffee", "burger", "kfc", "starbucks", "diner")
    private val carWashClues = listOf("car wash", "carwash", "auto spa", "osha magari")
    private val fuelTransportClues = listOf("petrol", "filling station", "oil", "energies", "parking", "uber", "bolt", "fuel", "mafuta", "shell", "puma", "total", "taxi", "toll")
    private val airtimeDataClues = listOf("bundle", "airtime", "vocha", "kifurushi")
    private val healthClues = listOf("pharmacy", "duka la dawa", "hospital", "clinic", "dispensary", "dawa", "afya", "medical", "dentist")

    private val providerTokens = listOf(
        "M-PESA" to listOf("m-pesa", "mpesa", "vodacom"),
        "Mixx by Yas" to listOf("mixx by yas", "mixxbyyas", "mixx", "tigopesa", "tigo pesa", "tigo-pesa", "yas"),
        "Airtel Money" to listOf("airtel money", "airtelmoney", "airtel"),
        "HaloPesa" to listOf("halopesa", "halo pesa", "halotel"),
        "Selcom" to listOf("selcom", "selcompay", "selcompesa", "selcom pesa", "selcom lipa"),
        "AzamPesa" to listOf("azampesa", "azam pesa"),
        "CRDB" to listOf("crdb", "simbanking"),
        "NMB" to listOf("nmb"),
        "NBC" to listOf("nbc"),
        "Equity" to listOf("equity"),
        "KCB" to listOf("kcb"),
        "Stanbic" to listOf("stanbic"),
        "Absa" to listOf("absa"),
        "M-KOBA" to listOf("m-koba", "mkoba"),
        "TTCL Pesa" to listOf("ttcl pesa", "ttcl"),
        "TPB" to listOf("tpb")
    )

    private val gatewayTokens = listOf("tips-crdb", "tips-selcom", "m-koba", "mkoba")

    private val trailingPromoRegex = Regex(
        """(?i)(?:\.|!|\n)\s*(?:furahia|tembelea|pakua|download|kwa maelezo|need help|follow us|tuma neno|piga\s+\*|dial\s+\*|t&c|terms apply|enjoy\s+\d|get up to|visit\s+www|http[s]?://|www\.).*$""",
        setOf(RegexOption.DOT_MATCHES_ALL)
    )

    private val phoneNumberRegex = Regex("""(?<!\d)(?:\+?255|0)[67]\d{8}(?!\d)""")
    private val maskedAccountRegex = Regex("""(?i)(?:account|a/c|acct|acc)\s*(?:number|no\.?)?\s*[:#]?\s*([0-9][0-9*]{5,20})""")
    private val accountEndingRegex = Regex("""(?i)(?:inayoishia(?:\s+na)?|ending(?:\s+with|\s+in)?|a/c\s*\*+|acct\s*\*+)\s*[:#*]?\s*(\d{3,10})""")
    private val payNumberRegex = Regex("""(?i)\b(?:TL|LIPA|METER|NAMBA YA MALIPO|CONTROL NUMBER|WAKALA)\s*[:#]?\s*([A-Z0-9-]{4,20})""")
    private val vehiclePlateFineRegex = Regex("""(?i)\bT\s?\d{3}\s?[A-Z]{3}\b""")
    private val tidTimestampRegex = Regex("""\b[A-Z]{2}(\d{2})(\d{2})(\d{2})\.(\d{2})(\d{2})\b""")
    private val ussdCodeRegex = Regex("""\*\d+(?:\*\d+)*#""")
    private val kwhRegex = Regex("""(?i)(\d+(?:\.\d+)?)\s*k?wh\b""")
    private val lukuTokenRegex = Regex("""(?i)\btoken\s*[:#-]?\s*([0-9][0-9\s-]{8,28})""")
    private val lukuMeterRegex = Regex("""(?i)\b(?:meter|mita)\s*(?:no\.?|number|#|:)?\s*([0-9]{6,15})""")

    private val currencyAmountPrefixPattern = Pattern.compile(
        """(?i)([\$€£¥₹₦]|TZS|TSH|KES|KSH|UGX|USH|RWF|USD|EUR|GBP|CAD|AUD|INR|ZAR|NGN)\s*([0-9]{1,3}(?:,[0-9]{3})*(?:\.[0-9]{1,2})?|[0-9]+(?:\.[0-9]{1,2})?)"""
    )
    private val currencyAmountSuffixPattern = Pattern.compile(
        """(?i)([0-9]{1,3}(?:,[0-9]{3})*(?:\.[0-9]{1,2})?|[0-9]+(?:\.[0-9]{1,2})?)\s*(/=|[\$€£¥₹₦]|TZS|TSH|KES|KSH|UGX|USH|RWF|USD|EUR|GBP|CAD|AUD|INR|ZAR|NGN)\b"""
    )

    /**
     * Parses an incoming SMS message strictly on-device according to the GFinance rule engine.
     */
    fun parseSms(
        senderAddress: String,
        smsBody: String,
        config: SmsSensorConfig,
        fallbackCurrency: String = "TZS",
        ownAccounts: List<SmsOwnAccount> = emptyList(),
        recentTransactions: List<SmsRecentTransaction> = emptyList(),
        categoryCatalog: SmsCategoryCatalog? = null,
        receivedAtMillis: Long = System.currentTimeMillis(),
        tariffSchedules: List<TariffSchedule> = emptyList()
    ): SmsDetectionResult {
        val cleanSender = senderAddress.trim()
        val rawText = smsBody.trim()
        val lowerSender = cleanSender.lowercase(Locale.ROOT)

        // 0. Master enable / blank check
        if (!config.isEnabled) {
            return ignored(cleanSender, "SMS sensor is currently deactivated in Settings")
        }
        if (rawText.isBlank()) {
            return ignored(cleanSender, "Empty SMS message")
        }

        // Strip trailing promo footer (keep core transaction data only)
        val text = stripTrailingPromo(rawText)
        val lowerText = text.lowercase(Locale.ROOT)

        // 1A. Filter adverts, OTPs, balance enquiries, payment requests, and failed/cancelled transactions
        if (containsAnyPhrase(lowerText, failedKeywords)) {
            return ignored(cleanSender, "Ignored failed, cancelled, or insufficient-balance message")
        }

        val hasStrongConfirmation = containsAnyPhrase(lowerText, strongConfirmationWords)
        if (containsAnyPhrase(lowerText, otpKeywords) && !hasStrongConfirmation) {
            return ignored(cleanSender, "Ignored OTP or verification code message")
        }

        if (containsAnyPhrase(lowerText, advertKeywords) && !hasStrongConfirmation) {
            return ignored(cleanSender, "Ignored promotional or advert message")
        }

        if (containsAnyPhrase(lowerText, paymentRequestKeywords) && !hasStrongConfirmation) {
            return ignored(cleanSender, "Ignored payment request or invoice reminder")
        }

        val looksLikeBalanceOnly = (
            lowerText.contains("your balance is") ||
                lowerText.contains("salio lako ni") ||
                lowerText.contains("available balance is") ||
                lowerText.contains("salio linalopatikana")
            ) && !hasStrongConfirmation
        if (looksLikeBalanceOnly) {
            return ignored(cleanSender, "Ignored balance enquiry message")
        }

        // 1B. Sender whitelist filter
        val isKnownSender = isSenderAllowed(lowerSender, config.allowedSenders)
        if (config.filterBySenders && !isKnownSender) {
            return ignored(cleanSender, "Sender '$cleanSender' is not in the allowed trusted senders list")
        }

        var unknownProviderFlag = false
        val detectedProvider = detectProvider(cleanSender, text)
        if (!config.filterBySenders && !isKnownSender && looksLikeFinancialProvider(cleanSender, lowerText, detectedProvider)) {
            unknownProviderFlag = true
        }

        // 1C. Custom Must-Contain Keywords filter
        if (config.customRequiredKeywords.isNotEmpty()) {
            val matchesRequired = config.customRequiredKeywords.any { kw ->
                lowerText.contains(kw.trim().lowercase(Locale.ROOT))
            }
            if (!matchesRequired) {
                return ignored(cleanSender, "Message does not contain any of the required trigger keywords")
            }
        }

        // 1D. Detect message type signals in strict real-message priority order (Page 8):
        // 1. Loan received -> 2. Loan repayment -> 3. LUKU -> 4. Bundle/Airtime -> 5. Withdrawal -> 6. Deposit -> 7. Other
        val isLoanRepayment = isLoanRepaymentMessage(lowerText)
        val isLoanReceived = !isLoanRepayment && isLoanReceivedMessage(lowerText)
        val isLuku = !isLoanReceived && !isLoanRepayment && isLukuMessage(lowerText)
        val isLukuTokenNotice = isLuku && isLukuTokenNoticeMessage(lowerText)
        val isBundleOrAirtime = !isLoanReceived && !isLoanRepayment && !isLuku && isBundleOrAirtimeMessage(lowerText)
        val isFollowUpCollection = lowerText.contains("kimetolewa") || containsWholeWord(lowerText, "collected")
        val isRecipientConfirmation = Regex("""(?i)\b[A-Za-z][A-Za-z\s.'-]{2,45}?\s+has\s+received\b""").containsMatchIn(text)
        val hasWithdrawCue = !isLoanReceived && !isLoanRepayment && !isLuku && !isBundleOrAirtime && isWithdrawalMessage(lowerText)
        val hasDepositCue = !isLoanReceived && !isLoanRepayment && !isLuku && !isBundleOrAirtime && !hasWithdrawCue && isDepositMessage(lowerText)
        val hasIncomeCue = isMoneyInMessage(lowerText, config.incomeKeywords) || isRecipientConfirmation
        val hasExpenseCue = isMoneyOutMessage(lowerText, config.expenseKeywords)

        val hasRecognizedTypeCue = isLoanReceived || isLoanRepayment || isLuku || isBundleOrAirtime ||
            hasWithdrawCue || hasDepositCue || hasIncomeCue || hasExpenseCue || isFollowUpCollection

        // 2. EXTRACT FIELDS (separating fee/levy/balance/salio la deni/non-money codes from amount!)
        val referenceCode = extractReferenceCode(text)
        val feeExtraction = extractFee(text, fallbackCurrency)
        val balanceAfter = extractBalance(text)
        val textWithoutFeeAndBalance = removeFeeAndBalanceSpans(text)
        val nonFeeLower = textWithoutFeeAndBalance.lowercase(Locale.ROOT)
        val amountPair = if (isLoanReceived) {
            extractLoanMainAmountAndCurrency(textWithoutFeeAndBalance, text, fallbackCurrency)
        } else {
            extractMainAmountAndCurrency(textWithoutFeeAndBalance, text, fallbackCurrency)
        }
        val amount = amountPair.first
        val currency = amountPair.second

        if (!hasRecognizedTypeCue && !hasStrongConfirmation) {
            // Unknown format from a financial/allowed sender that still carries an amount or financial ref:
            // keep for review instead of silently guessing as income or expense!
            val looksFinancialUnknown = amount > 0.0 && (isKnownSender || referenceCode.isNotBlank() ||
                looksLikeFinancialProvider(cleanSender, lowerText, detectedProvider))
            if (looksFinancialUnknown && !config.filterByKeywords) {
                // Keep for review below
            } else if (looksFinancialUnknown && (referenceCode.isNotBlank() || detectedProvider.isNotBlank() && isKnownSender)) {
                val parsedDateUnknown = extractDateMillis(text, referenceCode, receivedAtMillis)
                val ownAccUnknown = matchOwnAccount(cleanSender, detectedProvider, extractOwnAccountNumberMention(text), ownAccounts, config)
                return SmsDetectionResult(
                    isMatched = true,
                    reason = "Unknown SMS format kept for user review",
                    senderAddress = cleanSender,
                    action = SmsParseAction.ADD,
                    type = "EXPENSE",
                    amount = amount,
                    fee = feeExtraction.totalFee,
                    currency = currency,
                    balanceAfter = balanceAfter,
                    category = "Others",
                    note = "Unknown SMS format",
                    referenceCode = referenceCode,
                    provider = detectedProvider,
                    fromAccountId = ownAccUnknown?.id,
                    cleanTitle = "Review SMS ($cleanSender)",
                    dateMillis = parsedDateUnknown,
                    confidence = 0.45,
                    needsCheck = true,
                    checkNote = "Unknown SMS format — please verify type, account, and category",
                    feeExplicitlyStated = feeExtraction.feeExplicitlyStated,
                    isUnknownFormatForReview = true
                )
            } else if (config.filterByKeywords) {
                return ignored(cleanSender, "Message does not match any transaction action keywords (income or expense)")
            }
        }

        if (amount <= 0.0) {
            return ignored(cleanSender, "Could not identify a valid transaction monetary amount in SMS")
        }

        if (config.minAmountThreshold > 0.0 && amount < config.minAmountThreshold) {
            return ignored(cleanSender, "Amount $amount is below configured threshold of ${config.minAmountThreshold}")
        }

        val parsedDateMillis = extractDateMillis(text, referenceCode, receivedAtMillis)
        val ownAccountNumberInMsg = extractOwnAccountNumberMention(text)
        val rawCounterparty = extractCounterpartyInfo(textWithoutFeeAndBalance, text, hasWithdrawCue, hasDepositCue, isFollowUpCollection, isRecipientConfirmation, (hasIncomeCue && !hasExpenseCue) || isLoanReceived, ownAccountNumberInMsg)

        // Determine preliminary direction before duplicate/merge/transfer checks
        val preliminaryDirection = when {
            isLoanReceived -> "IN"
            isLoanRepayment -> "OUT"
            isLuku -> "OUT"
            isBundleOrAirtime -> "OUT"
            isFollowUpCollection -> "OUT"
            isRecipientConfirmation -> "OUT"
            hasWithdrawCue -> "WITHDRAW"
            hasDepositCue -> "DEPOSIT"
            hasIncomeCue && !hasExpenseCue -> "IN"
            hasExpenseCue && !hasIncomeCue -> "OUT"
            hasIncomeCue && hasExpenseCue -> {
                val idxIn = firstMatchIndex(lowerText, listOf("umepokea", "you have received", "has been credited", "received", "credited", "umewekewa"))
                val idxOut = firstMatchIndex(lowerText, listOf("umetuma", "ulizotuma", "umelipa", "umenunua", "sent to", "you have sent", "you have paid", "bought", "debited", "kwenda"))
                if (idxIn in 0 until (if (idxOut >= 0) idxOut else Int.MAX_VALUE)) "IN" else "OUT"
            }
            else -> "UNKNOWN"
        }

        // Match own account representing THIS SMS's wallet/bank (SMS sender ID + account ending `inayoishia` decide the exact account)
        val matchedOwnAccount = matchOwnAccount(
            sender = cleanSender,
            provider = detectedProvider,
            mentionedAccountNumber = ownAccountNumberInMsg,
            ownAccounts = ownAccounts,
            config = config
        )

        // Look up other own account referenced by counterparty number or name
        // IMPORTANT (Page 9): For LUKU and bundles, the meter number or user's own phone number in the text NEVER makes it a transfer!
        val allowOwnTransferMatch = !isLoanReceived && !isLoanRepayment && !isLuku && !isBundleOrAirtime
        val otherOwnAccountByNumber = if (allowOwnTransferMatch) {
            findOwnAccountByNumber(rawCounterparty.number, ownAccounts)
                ?.takeIf { matchedOwnAccount == null || it.id != matchedOwnAccount.id }
                ?: if (rawCounterparty.number.isNotBlank() && matchedOwnAccount != null && accountMatchesNumber(matchedOwnAccount, rawCounterparty.number)) {
                    matchedOwnAccount
                } else null
        } else null

        val matchesUserName = allowOwnTransferMatch && rawCounterparty.name.isNotBlank() && matchesAnyUserName(rawCounterparty.name, config.userNames)
        val otherOwnAccountByProviderName = if (matchesUserName && otherOwnAccountByNumber == null) {
            val viaProvider = extractViaProvider(text)
            if (viaProvider.isNotBlank()) {
                ownAccounts.firstOrNull { acc ->
                    (matchedOwnAccount == null || acc.id != matchedOwnAccount.id) &&
                        accountMatchesSenderOrProvider(acc, viaProvider)
                }
            } else null
        } else null

        // Determine if own account match turns this into a transfer
        val isOwnNumberTransfer = allowOwnTransferMatch && otherOwnAccountByNumber != null
        val isUserNameTransfer = allowOwnTransferMatch && matchesUserName
        val cashAccount = findCashAccount(ownAccounts)

        // Prepare flags, loan details, and notes
        var needsCheck = unknownProviderFlag
        val checkReasons = mutableListOf<String>()
        if (unknownProviderFlag) {
            checkReasons.add("Unknown sender '$cleanSender' looks like a provider")
        }
        var confidence = if (unknownProviderFlag) 0.70 else 0.90
        var finalType: String
        var finalCategory = "Others"
        var finalSubcategory = ""
        var finalNote = ""
        var fromAccountId: Long? = null
        var toAccountId: Long? = null
        var possibleDuplicateOf: Long? = null
        var effectiveFee = feeExtraction.totalFee
        var isFeeEstimated = false
        var loanPrincipalAmount = 0.0
        var loanChargeAmount = 0.0
        var loanRepaymentDueAmount = 0.0
        var isUnknownFormatForReview = false

        val expenseGroupsList = categoryCatalog?.expenseGroups?.keys?.toList() ?: defaultExpenseCatalogGroups()
        val incomeGroupsList = categoryCatalog?.incomeGroups?.keys?.toList() ?: defaultIncomeCatalogGroups()

        // STRICT PRIORITY CLASSIFICATION (Page 8 table — First Match Wins!)
        when {
            // ORDER 1: Loan received (Income / Loan, excluded from earnings; NEVER recorded as a deposit; never estimate fee!)
            isLoanReceived -> {
                finalType = "INCOME"
                toAccountId = matchedOwnAccount?.id
                finalCategory = resolveLoanIncomeCategory(incomeGroupsList)
                finalSubcategory = when {
                    lowerText.contains("songesha") -> "Songesha"
                    detectedProvider.isNotBlank() -> detectedProvider
                    else -> "Mobile Loan"
                }
                effectiveFee = 0.0 // Never record or estimate transfer fee on a loan receipt
                val loanInfo = extractLoanDetails(text, amount)
                loanPrincipalAmount = loanInfo.principalAmount
                loanChargeAmount = loanInfo.chargeAmount
                loanRepaymentDueAmount = loanInfo.repaymentDueAmount
                finalNote = loanInfo.note
                confidence = if (unknownProviderFlag) 0.75 else 0.94
                if (!unknownProviderFlag) needsCheck = false
            }
            // ORDER 2: Loan repayment (Debt Repayment expense)
            isLoanRepayment -> {
                finalType = "EXPENSE"
                fromAccountId = matchedOwnAccount?.id
                val overridden = resolveConfiguredExpenseClassification(SmsExpenseClassificationKey.LOAN_CHARGES, config, categoryCatalog)
                if (overridden != null && config.expenseClassifications.containsKey(SmsExpenseClassificationKey.LOAN_CHARGES.id)) {
                    finalCategory = overridden.first
                    finalSubcategory = overridden.second
                } else {
                    finalCategory = resolveDebtRepaymentCategory(expenseGroupsList)
                    finalSubcategory = if (lowerText.contains("songesha")) "Songesha" else "Loan Repayment"
                }
                val remDebt = extractRemainingDebt(text)
                finalNote = buildString {
                    append("Debt repayment")
                    if (lowerText.contains("songesha")) append(" (Songesha)")
                    append(" — anything above open principal is a loan charge")
                    if (remDebt != null) append("; remaining debt: ${String.format(Locale.US, "%,.2f", remDebt)}")
                }
                confidence = if (unknownProviderFlag) 0.75 else 0.93
                if (!unknownProviderFlag) needsCheck = false
            }
            // ORDER 3: LUKU / Electricity (with cost = total / 1.22 breakdown; meter/own phone NEVER makes it a transfer)
            isLuku -> {
                finalType = "EXPENSE"
                fromAccountId = matchedOwnAccount?.id
                val (cat, sub) = resolveConfiguredOrDefaultExpense(
                    key = SmsExpenseClassificationKey.ELECTRICITY,
                    config = config,
                    categoryCatalog = categoryCatalog,
                    fallbackResolver = { resolveUtilitiesOrGovernmentGroup("Electricity", expenseGroupsList) to "Electricity" }
                )
                finalCategory = cat
                finalSubcategory = sub
                finalNote = buildLukuNote(text, amount)
                confidence = if (unknownProviderFlag) 0.75 else 0.95
                if (!unknownProviderFlag) needsCheck = false
            }
            // ORDER 4: Bundle / Airtime (own phone NEVER makes it a transfer)
            isBundleOrAirtime -> {
                finalType = "EXPENSE"
                fromAccountId = matchedOwnAccount?.id
                val isAirtimeOnly = (containsWholeWord(lowerText, "airtime") || containsWholeWord(lowerText, "vocha") || lowerText.contains("muda wa maongezi")) &&
                    !lowerText.contains("bundle") && !lowerText.contains("kifurushi") && !lowerText.contains("internet") && !lowerText.contains("data")
                val classKey = if (isAirtimeOnly) SmsExpenseClassificationKey.AIRTIME else SmsExpenseClassificationKey.INTERNET_BUNDLES
                val (cat, sub) = resolveConfiguredOrDefaultExpense(
                    key = classKey,
                    config = config,
                    categoryCatalog = categoryCatalog,
                    fallbackResolver = {
                        val grp = resolveAirtimeInternetCategory(expenseGroupsList)
                        grp to if (isAirtimeOnly) "Airtime" else "Internet Bundles"
                    }
                )
                finalCategory = cat
                finalSubcategory = sub
                finalNote = if (isAirtimeOnly) "Airtime" else "Internet bundle"
                confidence = if (unknownProviderFlag) 0.75 else 0.94
                if (!unknownProviderFlag) needsCheck = false
            }
            // ORDER 5: Withdrawal (Transfer to Cash)
            hasWithdrawCue -> {
                finalType = "TRANSFER"
                fromAccountId = matchedOwnAccount?.id
                toAccountId = cashAccount?.id
                finalCategory = "Transfers"
                finalSubcategory = "Cash Withdrawal"
                finalNote = if (rawCounterparty.name.isNotBlank()) "Withdrawal (${rawCounterparty.name})" else "Cash withdrawal"
                if (cashAccount == null) {
                    needsCheck = true
                    confidence = minOf(confidence, 0.75)
                    checkReasons.add("No Cash account found for withdrawal")
                }
            }
            // ORDER 6: Deposit (Transfer from Cash, ALWAYS fee = 0, NEVER estimate tariff fees!)
            hasDepositCue -> {
                finalType = "TRANSFER"
                fromAccountId = cashAccount?.id
                toAccountId = matchedOwnAccount?.id
                finalCategory = "Transfers"
                finalSubcategory = "Cash Deposit"
                effectiveFee = 0.0
                val hasOtherPersonSource = rawCounterparty.name.isNotBlank() &&
                    !matchesUserName &&
                    !isProviderOrGenericName(rawCounterparty.name) &&
                    !rawCounterparty.name.contains("wakala", ignoreCase = true) &&
                    !rawCounterparty.name.contains("agent", ignoreCase = true) &&
                    !rawCounterparty.name.contains("atm", ignoreCase = true)
                if (hasOtherPersonSource) {
                    needsCheck = true
                    confidence = minOf(confidence, 0.70)
                    checkReasons.add("Deposit shows another person (${rawCounterparty.name}) as source")
                }
                if (cashAccount == null) {
                    needsCheck = true
                    confidence = minOf(confidence, 0.75)
                    checkReasons.add("No Cash account found for deposit")
                }
                finalNote = if (rawCounterparty.name.isNotBlank()) "Deposit (${rawCounterparty.name})" else "Cash deposit"
            }
            // ORDER 7: Other (Own-account transfer, follow-up, government/utility, INCOME_SOURCES, MERCHANT_MEMORY, payee clues, else Others)
            isOwnNumberTransfer || isUserNameTransfer -> {
                finalType = "TRANSFER"
                finalCategory = "Transfers"
                finalSubcategory = "Own Account Transfer"
                val otherAcc = otherOwnAccountByNumber ?: otherOwnAccountByProviderName
                if (preliminaryDirection == "IN") {
                    fromAccountId = otherAcc?.id
                    toAccountId = matchedOwnAccount?.id
                } else {
                    fromAccountId = matchedOwnAccount?.id
                    toAccountId = otherAcc?.id
                }
                if (isUserNameTransfer && !isOwnNumberTransfer) {
                    needsCheck = true
                    confidence = minOf(confidence, 0.72)
                    checkReasons.add("Name matches yours; verify number (possible namesake)")
                }
                finalNote = "Own account transfer"
            }
            isFollowUpCollection -> {
                finalType = if (isOwnNumberTransfer) "TRANSFER" else "EXPENSE"
                fromAccountId = matchedOwnAccount?.id
                finalCategory = if (finalType == "TRANSFER") "Transfers" else "Others"
                finalNote = "Collection notice"
                needsCheck = true
                confidence = minOf(confidence, 0.75)
                checkReasons.add("Follow-up collection notice — verify linked send")
            }
            preliminaryDirection == "UNKNOWN" -> {
                // Unknown message format — keep for review instead of guessing as income or expense!
                finalType = "EXPENSE"
                fromAccountId = matchedOwnAccount?.id
                finalCategory = "Others"
                finalNote = "Unknown SMS format"
                needsCheck = true
                isUnknownFormatForReview = true
                confidence = 0.45
                checkReasons.add("Unknown SMS format — review before saving")
            }
            preliminaryDirection == "IN" -> {
                val isGatewayOrNoSender = rawCounterparty.name.isBlank() ||
                    gatewayTokens.any { lowerText.contains(it) } ||
                    isProviderOrGenericName(rawCounterparty.name)
                finalType = "INCOME"
                toAccountId = matchedOwnAccount?.id

                val matchedIncomeSource = findMatchingIncomeSource(rawCounterparty.name, text, config)
                if (matchedIncomeSource != null && !isGatewayOrNoSender) {
                    val mappedGroup = config.incomeSourceGroups[matchedIncomeSource]
                        ?: config.incomeSourceGroups.entries.firstOrNull { it.key.equals(matchedIncomeSource, ignoreCase = true) }?.value
                    finalCategory = resolveExistingGroup(
                        requested = mappedGroup,
                        availableGroups = incomeGroupsList,
                        fallback = "Others"
                    )
                    confidence = maxOf(confidence, 0.95)
                    if (!unknownProviderFlag) needsCheck = false
                } else {
                    val guessedIncome = if (!isGatewayOrNoSender) {
                        resolveIncomeGroupFromMeaning(rawCounterparty.name, nonFeeLower, categoryCatalog)
                    } else null
                    finalCategory = guessedIncome ?: "Others"
                    needsCheck = true
                    confidence = minOf(confidence, 0.70)
                    if (isGatewayOrNoSender) {
                        checkReasons.add("Check source — may be own money, transfer, or loan")
                    } else {
                        checkReasons.add("Check income source (${rawCounterparty.name})")
                    }
                }
            }
            else -> {
                // OUT: Expense
                finalType = "EXPENSE"
                fromAccountId = matchedOwnAccount?.id

                val govtMatch = detectGovernmentOrUtility(nonFeeLower, textWithoutFeeAndBalance)
                if (govtMatch != null) {
                    val classKey = when (govtMatch.serviceNote) {
                        "Electricity" -> SmsExpenseClassificationKey.ELECTRICITY
                        "Water" -> SmsExpenseClassificationKey.WATER
                        else -> SmsExpenseClassificationKey.GOVERNMENT_PAYMENTS
                    }
                    val (cat, sub) = resolveConfiguredOrDefaultExpense(
                        key = classKey,
                        config = config,
                        categoryCatalog = categoryCatalog,
                        fallbackResolver = { resolveUtilitiesOrGovernmentGroup(govtMatch.serviceNote, expenseGroupsList) to govtMatch.serviceNote }
                    )
                    finalCategory = cat
                    finalSubcategory = sub
                    finalNote = govtMatch.serviceNote
                    confidence = if (unknownProviderFlag) 0.75 else 0.95
                    if (!unknownProviderFlag) needsCheck = false
                } else {
                    val memoryGroup = lookupMerchantMemory(rawCounterparty.name, config.merchantMemory)
                    if (memoryGroup != null) {
                        val validGroup = resolveExistingGroup(memoryGroup, expenseGroupsList, "Others")
                        finalCategory = validGroup
                        confidence = if (unknownProviderFlag) 0.75 else 0.93
                        if (!unknownProviderFlag) needsCheck = false
                    } else {
                        val meaningGroup = resolveExpenseGroupFromMeaning(
                            payeeName = rawCounterparty.name,
                            nonFeeLowerText = nonFeeLower,
                            expenseGroups = expenseGroupsList
                        )
                        if (meaningGroup != null) {
                            finalCategory = meaningGroup
                            confidence = if (unknownProviderFlag) 0.75 else 0.90
                            if (!unknownProviderFlag) needsCheck = false
                        } else {
                            finalCategory = "Others"
                            needsCheck = true
                            confidence = minOf(confidence, 0.65)
                            val shortMerchant = extractShortMerchantLabel(rawCounterparty.name)
                            if (looksLikePersonName(rawCounterparty.name)) {
                                val firstName = rawCounterparty.name.trim().split(Regex("\\s+")).firstOrNull().orEmpty()
                                checkReasons.add("Check what this payment to $firstName was for")
                            } else if (shortMerchant.isNotBlank()) {
                                checkReasons.add("Check what was bought at $shortMerchant")
                            } else {
                                checkReasons.add("Check what this payment was for")
                            }
                        }
                    }
                }
            }
        }

        // ADD TARIFFS (Page 10):
        // - When ON, and a payment, transfer, or withdrawal states NO fee (!feeExplicitlyStated),
        //   estimate from TransferTariffMatcher and mark Estimated with a red flag (or flag if no tariff matches).
        // - A fee stated in the message ALWAYS wins (including 0!).
        // - NEVER estimate fees for deposits or loans or LUKU token-only notices.
        val isEligibleForTariffEstimation = config.estimateFeesFromTariffs &&
            !feeExtraction.feeExplicitlyStated &&
            !isLoanReceived &&
            !hasDepositCue &&
            !isLukuTokenNotice &&
            !isUnknownFormatForReview &&
            (finalType == "EXPENSE" || finalType == "TRANSFER")

        if (isEligibleForTariffEstimation) {
            val fromOwnAcc = ownAccounts.firstOrNull { it.id == fromAccountId } ?: matchedOwnAccount
            val toOwnAcc = ownAccounts.firstOrNull { it.id == toAccountId }
            val estimatedMatch = estimateFeeFromTariffs(
                schedules = tariffSchedules,
                fromOwnAccount = fromOwnAcc,
                toOwnAccount = toOwnAcc,
                isWithdrawal = hasWithdrawCue,
                amount = amount
            )
            if (estimatedMatch != null && estimatedMatch.totalFee > 0.0) {
                effectiveFee = round2(estimatedMatch.totalFee)
                isFeeEstimated = true
                needsCheck = true
                checkReasons.add("Estimated fee from tariff (${estimatedMatch.schedule.rail.shortTitle})")
            } else {
                effectiveFee = 0.0
                needsCheck = true
                checkReasons.add("No matching tariff found — verify fee")
            }
        }

        // Balance reconciliation check (also verifies whether VAT is already inside fee!)
        val balanceCheck = evaluateBalanceCheck(
            ownAccountId = matchedOwnAccount?.id,
            type = finalType,
            direction = preliminaryDirection,
            amount = amount,
            feeExtraction = feeExtraction.copy(totalFee = effectiveFee),
            balanceAfter = balanceAfter,
            dateMillis = parsedDateMillis,
            recentTransactions = recentTransactions
        )
        effectiveFee = balanceCheck.resolvedFee
        val balanceGap = balanceCheck.balanceGap
        if (balanceGap != null && abs(balanceGap) > 0.01) {
            needsCheck = true
            checkReasons.add("Balance gap of ${String.format(Locale.US, "%.2f", balanceGap)} — a message may be missing")
        }

        // 3. DUPLICATE & LINKED MESSAGE CHECK (last 72h — incl. Airtel dual loan SMS & LUKU token+payment merge!)
        val recentWindow = recentTransactions.filter {
            abs(parsedDateMillis - it.dateMillis) <= SEVENTY_TWO_HOURS_MS
        }
        val dupOutcome = checkDuplicatesAndLinks(
            referenceCode = referenceCode,
            provider = detectedProvider,
            ownAccountId = matchedOwnAccount?.id,
            type = finalType,
            direction = preliminaryDirection,
            amount = amount,
            fee = effectiveFee,
            currency = currency,
            balanceAfter = balanceAfter,
            counterpartyName = rawCounterparty.name,
            counterpartyNumber = rawCounterparty.number,
            dateMillis = parsedDateMillis,
            isFollowUpCollection = isFollowUpCollection,
            isRecipientConfirmation = isRecipientConfirmation,
            isOwnTransfer = isOwnNumberTransfer || isUserNameTransfer,
            isLoanReceived = isLoanReceived,
            isLuku = isLuku,
            isLukuTokenNotice = isLukuTokenNotice,
            fromAccountId = fromAccountId,
            toAccountId = toAccountId,
            recentWindow = recentWindow
        )

        var action = dupOutcome.action
        val mergeWithId = dupOutcome.mergeWithId
        if (dupOutcome.possibleDuplicateOf != null) {
            possibleDuplicateOf = dupOutcome.possibleDuplicateOf
            needsCheck = true
            confidence = minOf(confidence, 0.70)
            checkReasons.add("Possible duplicate of #${dupOutcome.possibleDuplicateOf}")
        }
        if (dupOutcome.mergedType != null) {
            finalType = dupOutcome.mergedType
            if (finalType == "TRANSFER") {
                finalCategory = "Transfers"
                if (finalSubcategory.isBlank()) finalSubcategory = "Own Account Transfer"
            }
        }
        if (dupOutcome.mergedFromAccountId != null) fromAccountId = dupOutcome.mergedFromAccountId
        if (dupOutcome.mergedToAccountId != null) toAccountId = dupOutcome.mergedToAccountId

        val finalCounterpartyName = if (dupOutcome.mergedCounterpartyName.isNotBlank()) {
            dupOutcome.mergedCounterpartyName
        } else {
            rawCounterparty.name
        }
        val finalCounterpartyNumber = if (dupOutcome.mergedCounterpartyNumber.isNotBlank()) {
            dupOutcome.mergedCounterpartyNumber
        } else {
            rawCounterparty.number
        }

        // Enforce confidence < 0.85 -> needsCheck = true
        if (confidence < 0.85) {
            needsCheck = true
        }
        val finalCheckNote = if (needsCheck) checkReasons.distinct().joinToString("; ") else ""

        // Clean title without inventing values
        val cleanTitle = buildCleanTitle(
            type = finalType,
            counterpartyName = finalCounterpartyName,
            counterpartyNumber = finalCounterpartyNumber,
            provider = detectedProvider,
            note = finalNote,
            senderAddress = cleanSender
        )

        val reason = when (action) {
            SmsParseAction.IGNORE -> dupOutcome.reason.ifBlank { "Duplicate transaction ID $referenceCode" }
            SmsParseAction.MERGE -> dupOutcome.reason.ifBlank { "Merged with existing transaction #$mergeWithId" }
            SmsParseAction.ADD -> "Parsed $finalType from $cleanSender"
        }

        return SmsDetectionResult(
            isMatched = action != SmsParseAction.IGNORE,
            reason = reason,
            senderAddress = cleanSender,
            action = action,
            mergeWithId = mergeWithId,
            possibleDuplicateOf = possibleDuplicateOf,
            type = finalType,
            amount = amount,
            fee = effectiveFee,
            currency = currency,
            balanceAfter = balanceAfter,
            balanceGap = balanceGap,
            counterpartyName = finalCounterpartyName,
            counterpartyNumber = finalCounterpartyNumber,
            category = finalCategory,
            subcategory = finalSubcategory,
            note = finalNote,
            referenceCode = referenceCode,
            provider = detectedProvider,
            fromAccountId = fromAccountId,
            toAccountId = toAccountId,
            cleanTitle = cleanTitle,
            dateMillis = parsedDateMillis,
            confidence = confidence,
            needsCheck = needsCheck,
            checkNote = finalCheckNote,
            isFeeEstimated = isFeeEstimated,
            feeExplicitlyStated = feeExtraction.feeExplicitlyStated,
            loanPrincipalAmount = loanPrincipalAmount,
            loanChargeAmount = loanChargeAmount,
            loanRepaymentDueAmount = loanRepaymentDueAmount,
            isUnknownFormatForReview = isUnknownFormatForReview
        )
    }

    // ==================== Helpers ====================

    private fun ignored(sender: String, reason: String) = SmsDetectionResult(
        isMatched = false,
        reason = reason,
        senderAddress = sender,
        action = SmsParseAction.IGNORE
    )

    private fun stripTrailingPromo(text: String): String {
        val cleaned = trailingPromoRegex.replace(text, "").trim()
        return cleaned.ifBlank { text }
    }

    private fun isSenderAllowed(lowerSender: String, allowedSenders: List<String>): Boolean {
        if (lowerSender.isBlank()) return false
        return allowedSenders.any { allowed ->
            val cleanAllowed = allowed.trim().lowercase(Locale.ROOT)
            cleanAllowed.isNotBlank() && (lowerSender.contains(cleanAllowed) || cleanAllowed.contains(lowerSender))
        }
    }

    private fun looksLikeFinancialProvider(sender: String, lowerText: String, detectedProvider: String): Boolean {
        if (detectedProvider.isNotBlank() && !detectedProvider.equals(sender, ignoreCase = true)) return true
        val hints = listOf("bank", "pesa", "money", "selcom", "mixx", "pay", "wallet", "crdb", "nmb", "nbc", "koba")
        if (hints.any { sender.lowercase(Locale.ROOT).contains(it) }) return true
        return (lowerText.contains("txn id") || lowerText.contains("tnx") || lowerText.contains("ref:") || lowerText.contains("risiti") || lowerText.contains("confirmed")) &&
            (lowerText.contains("tzs") || lowerText.contains("tsh") || lowerText.contains("ksh") || lowerText.contains("usd"))
    }

    private fun detectProvider(sender: String, text: String): String {
        val lowerSender = sender.lowercase(Locale.ROOT)
        for ((name, tokens) in providerTokens) {
            if (tokens.any { lowerSender.contains(it) }) return name
        }
        val lowerText = text.lowercase(Locale.ROOT)
        for ((name, tokens) in providerTokens) {
            if (tokens.any { lowerText.contains(it) }) return name
        }
        return sender.trim()
    }

    private fun extractViaProvider(text: String): String {
        val m = Pattern.compile("""(?i)\bvia\s+([A-Za-z0-9\s-]{2,25}?)(?:\s+at|\s+on|\s+ref|\.|,|$)""").matcher(text)
        return if (m.find()) m.group(1)?.trim().orEmpty() else ""
    }

    private fun containsAnyPhrase(lowerText: String, phrases: List<String>): Boolean {
        return phrases.any { phrase -> lowerText.contains(phrase.trim().lowercase(Locale.ROOT)) }
    }

    private fun containsWholeWord(lowerText: String, word: String): Boolean {
        val key = word.trim().lowercase(Locale.ROOT)
        if (key.isEmpty()) return false
        val cached = wholeWordPatternCache[key] ?: Pattern.compile(
            """(?<!\p{L})${Pattern.quote(key)}(?!\p{L})"""
        ).also { compiled ->
            wholeWordPatternCache.putIfAbsent(key, compiled)
        }
        return cached.matcher(lowerText).find()
    }

    private fun firstMatchIndex(lowerText: String, phrases: List<String>): Int {
        var best = -1
        for (p in phrases) {
            val idx = lowerText.indexOf(p)
            if (idx >= 0 && (best == -1 || idx < best)) best = idx
        }
        return best
    }

    private fun isLoanRepaymentMessage(lowerText: String): Boolean {
        val hasDeniPay = Regex("""(?i)\b(?:umelipa|lipa|kulipa)\b.{0,40}\b(?:deni|mkopo|songesha|kamilisha|nivushe|timiza)\b""").containsMatchIn(lowerText)
        val hasDeniDeduct = lowerText.contains("makato ya deni") ||
            lowerText.contains("loan repayment") ||
            lowerText.contains("repaid loan") ||
            (containsWholeWord(lowerText, "umelipa") && containsWholeWord(lowerText, "songesha"))
        return hasDeniPay || hasDeniDeduct
    }

    private fun isLoanReceivedMessage(lowerText: String): Boolean {
        if (lowerText.contains("umepokea mkopo") ||
            lowerText.contains("mkopo umetolewa") ||
            (lowerText.contains("mkopo wako") && lowerText.contains("umefanikiwa")) ||
            (lowerText.contains("nyongeza") && lowerText.contains("songesha"))
        ) return true
        if (containsWholeWord(lowerText, "songesha") && !isLoanRepaymentMessage(lowerText)) return true
        if ((containsWholeWord(lowerText, "mkopo") || containsWholeWord(lowerText, "loan")) &&
            (lowerText.contains("paid in") || lowerText.contains("umepokea") || lowerText.contains("umewekewa") ||
                lowerText.contains("imewekwa") || lowerText.contains("credited") || lowerText.contains("disbursed") ||
                lowerText.contains("approved") || lowerText.contains("repay") || lowerText.contains("due ") ||
                lowerText.contains("umetolewa") || lowerText.contains("received"))
        ) return true
        return false
    }

    private fun isLukuMessage(lowerText: String): Boolean {
        if (containsWholeWord(lowerText, "luku") || containsWholeWord(lowerText, "tanesco")) return true
        val hasTokenAndKwh = containsWholeWord(lowerText, "token") && (kwhRegex.containsMatchIn(lowerText) || containsWholeWord(lowerText, "units"))
        val hasMeterAndKwh = (containsWholeWord(lowerText, "meter") || containsWholeWord(lowerText, "mita")) &&
            (kwhRegex.containsMatchIn(lowerText) || containsWholeWord(lowerText, "token") || containsWholeWord(lowerText, "umeme"))
        return hasTokenAndKwh || hasMeterAndKwh
    }

    private fun isLukuTokenNoticeMessage(lowerText: String): Boolean {
        val hasTokenOrKwh = containsWholeWord(lowerText, "token") || kwhRegex.containsMatchIn(lowerText) ||
            Regex("""(?i)\btotal\s*[:=]?\s*[0-9]""").containsMatchIn(lowerText)
        val hasPaymentVerb = lowerText.contains("bought luku") || lowerText.contains("sent to") ||
            lowerText.contains("you have paid") || lowerText.contains("umelipa") || lowerText.contains("umetuma") ||
            lowerText.contains("to luku")
        return hasTokenOrKwh && !hasPaymentVerb
    }

    private fun isBundleOrAirtimeMessage(lowerText: String): Boolean {
        return lowerText.contains("buy bundle") ||
            containsWholeWord(lowerText, "kifurushi") ||
            lowerText.contains("internet bundle") ||
            lowerText.contains("data bundle") ||
            (containsWholeWord(lowerText, "bundle") && (containsWholeWord(lowerText, "bought") || containsWholeWord(lowerText, "umenunua") || containsWholeWord(lowerText, "buy") || containsWholeWord(lowerText, "paid"))) ||
            (containsWholeWord(lowerText, "airtime") && (containsWholeWord(lowerText, "bought") || containsWholeWord(lowerText, "umenunua") || containsWholeWord(lowerText, "recharged") || containsWholeWord(lowerText, "topup") || containsWholeWord(lowerText, "paid"))) ||
            containsWholeWord(lowerText, "vocha") ||
            lowerText.contains("muda wa maongezi")
    }

    private fun isWithdrawalMessage(lowerText: String): Boolean {
        // Whole-word matching ONLY (never matches "toa" inside another word!)
        return containsWholeWord(lowerText, "withdrawn") ||
            containsWholeWord(lowerText, "withdrew") ||
            containsWholeWord(lowerText, "withdraw") ||
            lowerText.contains("cash out") ||
            lowerText.contains("cashout") ||
            containsWholeWord(lowerText, "umetoa") ||
            containsWholeWord(lowerText, "kutoa") ||
            lowerText.contains("kwa wakala") ||
            containsWholeWord(lowerText, "atm")
    }

    private fun isDepositMessage(lowerText: String): Boolean {
        return containsWholeWord(lowerText, "deposited") ||
            lowerText.contains("cash in") ||
            lowerText.contains("cashin") ||
            containsWholeWord(lowerText, "umeweka") ||
            containsWholeWord(lowerText, "kuweka") ||
            containsWholeWord(lowerText, "kimewekwa") ||
            containsWholeWord(lowerText, "imewekwa") ||
            containsWholeWord(lowerText, "wekwa")
    }

    private fun isMoneyInMessage(lowerText: String, configuredIncomeKeywords: List<String>): Boolean {
        val builtIn = listOf("you have received", "received", "has been credited", "credited", "umepokea", "umewekewa", "ingizo", "salary", "refund", "cashback")
        if (builtIn.any { lowerText.contains(it) }) return true
        return configuredIncomeKeywords.any { kw ->
            val clean = kw.trim().lowercase(Locale.ROOT)
            clean.isNotBlank() && clean !in listOf("deposit", "deposited", "cash in", "umeweka", "kuweka", "kimewekwa", "imewekwa", "wekwa") && lowerText.contains(clean)
        }
    }

    private fun isMoneyOutMessage(lowerText: String, configuredExpenseKeywords: List<String>): Boolean {
        val builtIn = listOf("sent to", "you have sent", "you have paid", "bought", "umetuma", "ulizotuma", "umelipa", "umenunua", "kwenda", "debited", "spent", "paid to", "purchase")
        if (builtIn.any { lowerText.contains(it) }) return true
        return configuredExpenseKeywords.any { kw ->
            val clean = kw.trim().lowercase(Locale.ROOT)
            clean.isNotBlank() && clean !in listOf("withdrawn", "withdrew", "withdraw", "cash out", "kutoa", "umetoa") && lowerText.contains(clean)
        }
    }

    // ==================== Fee / Balance / Amount Extraction ====================

    private data class FeeExtraction(
        val totalFee: Double = 0.0,
        val baseFeeWithoutVat: Double? = null,
        val hasSeparateVat: Boolean = false,
        val feeExplicitlyStated: Boolean = false
    )

    private fun extractFee(text: String, fallbackCurrency: String): FeeExtraction {
        // 1. Total fee Tsh1,000.00 (...) -> authoritative, don't double-count breakdown inside parentheses
        val totalFeeMatcher = Pattern.compile(
            """(?i)\btotal\s+(?:fee|charges?)\s*(?:is|:)?\s*(?:(?:TZS|TSH|KES|KSH|UGX|USD|EUR|GBP|[\$€£])\s*)?([0-9][0-9,]*(?:\.[0-9]{1,2})?)"""
        ).matcher(text)
        if (totalFeeMatcher.find()) {
            val total = totalFeeMatcher.group(1)?.replace(",", "")?.toDoubleOrNull() ?: 0.0
            return FeeExtraction(totalFee = total, baseFeeWithoutVat = total, hasSeparateVat = false, feeExplicitlyStated = true)
        }

        // Remove parenthetical breakdowns after total fee or unrelated brackets
        val feePattern = Pattern.compile(
            """(?i)\b(?:fees?|ada|makato)\s*(?:is|ni|:)?\s*(?:(?:TZS|TSH|KES|KSH|UGX|USD|EUR|GBP|[\$€£])\s*)?([0-9][0-9,]*(?:\.[0-9]{1,2})?)"""
        )
        val vatPattern = Pattern.compile(
            """(?i)\b(?:vat|kodi ya ongezeko)\s*(?:is|ni|:)?\s*(?:(?:TZS|TSH|KES|KSH|UGX|USD|EUR|GBP|[\$€£])\s*)?([0-9][0-9,]*(?:\.[0-9]{1,2})?)"""
        )
        val levyPattern = Pattern.compile(
            """(?i)\b(?:government\s+levy|tozo\s+ya\s+serikali|tozo|levy)\s*(?:is|ni|:)?\s*(?:(?:TZS|TSH|KES|KSH|UGX|USD|EUR|GBP|[\$€£])\s*)?([0-9][0-9,]*(?:\.[0-9]{1,2})?)"""
        )
        // Also support explicit "fees 1,300 + 102" shorthand
        val sumFeeMatcher = Pattern.compile(
            """(?i)\b(?:fees?|makato|ada)\s*(?:is|ni|:)?\s*(?:(?:TZS|TSH)\s*)?([0-9][0-9,]*(?:\.[0-9]{1,2})?)\s*\+\s*(?:(?:TZS|TSH|levy|tozo|vat)\s*)*([0-9][0-9,]*(?:\.[0-9]{1,2})?)"""
        ).matcher(text)
        if (sumFeeMatcher.find()) {
            val f1 = sumFeeMatcher.group(1)?.replace(",", "")?.toDoubleOrNull() ?: 0.0
            val f2 = sumFeeMatcher.group(2)?.replace(",", "")?.toDoubleOrNull() ?: 0.0
            return FeeExtraction(
                totalFee = round2(f1 + f2),
                baseFeeWithoutVat = f1,
                hasSeparateVat = false,
                feeExplicitlyStated = true
            )
        }

        // Ignore LUKU VAT/EWURA/REA breakdown lines (part of LUKU total, NOT a separate transaction fee!)
        val feeScanText = if (isLukuMessage(text.lowercase(Locale.ROOT))) {
            text.replace(Regex("""(?i)\b(?:vat|ewura|rea)\s*[:=]?\s*(?:(?:TZS|TSH)\s*)?[0-9][0-9,]*(?:\.[0-9]{1,2})?"""), " ")
        } else text

        var baseFee: Double? = null
        val fm = feePattern.matcher(feeScanText)
        if (fm.find()) baseFee = fm.group(1)?.replace(",", "")?.toDoubleOrNull()

        var vat: Double? = null
        val vm = vatPattern.matcher(feeScanText)
        if (vm.find()) vat = vm.group(1)?.replace(",", "")?.toDoubleOrNull()

        var levy: Double? = null
        val lm = levyPattern.matcher(feeScanText)
        if (lm.find()) levy = lm.group(1)?.replace(",", "")?.toDoubleOrNull()

        if (baseFee == null && vat == null && levy == null) {
            return FeeExtraction(0.0, null, false, feeExplicitlyStated = false)
        }

        val combined = (baseFee ?: 0.0) + (vat ?: 0.0) + (levy ?: 0.0)
        return FeeExtraction(
            totalFee = round2(combined),
            baseFeeWithoutVat = baseFee,
            hasSeparateVat = vat != null && vat > 0.0,
            feeExplicitlyStated = true
        )
    }

    private fun extractBalance(text: String): Double? {
        // Ignore "Salio la deni" (remaining debt, NOT wallet balance!)
        val withoutDebtBal = text.replace(
            Regex("""(?i)\bsalio\s+la\s+deni\s*(?:lako)?\s*(?:ni|:)?\s*(?:(?:TZS|TSH)\s*)?[0-9][0-9,]*(?:\.[0-9]{1,2})?(?:\s*(?:TZS|TSH|/=))?"""),
            " "
        )
        val balancePatterns = listOf(
            Pattern.compile("""(?i)\b(?:new\s+(?:[a-z-]+\s+)?balance|current\s+balance|available\s+balance|salio(?:\s+lako)?\s+jipya(?:\s+ni)?|salio(?:\s+lako)?(?:\s+ni)?|balance|bal)\s*(?:is|:)?\s*(?:(?:TZS|TSH|KES|KSH|UGX|USD|EUR|GBP|[\$€£])\s*)?([0-9][0-9,]*(?:\.[0-9]{1,2})?)"""),
            Pattern.compile("""(?i)\b(?:new\s+(?:[a-z-]+\s+)?balance|salio(?:\s+lako)?\s+jipya(?:\s+ni)?|salio(?:\s+lako)?(?:\s+ni)?|balance|bal)\s*(?:is|:)?\s*([0-9][0-9,]*(?:\.[0-9]{1,2})?)\s*(?:TZS|TSH|KES|KSH|UGX|USD|EUR|GBP|/=)""")
        )
        for (p in balancePatterns) {
            val m = p.matcher(withoutDebtBal)
            if (m.find()) {
                val bal = m.group(1)?.replace(",", "")?.toDoubleOrNull()
                if (bal != null && bal >= 0.0) return bal
            }
        }
        return null
    }

    private fun removeFeeAndBalanceSpans(text: String): String {
        var cleaned = text
        // Remove USSD codes like *150*00#
        cleaned = ussdCodeRegex.replace(cleaned, " ")
        // Remove KWH units, meter numbers, till numbers, token codes (never money!)
        cleaned = cleaned.replace(Regex("""(?i)\b[0-9][0-9,]*(?:\.[0-9]+)?\s*k?wh\b"""), " ")
        cleaned = cleaned.replace(Regex("""(?i)\btoken\s*[:#-]?\s*[0-9][0-9\s-]{6,28}"""), " ")
        cleaned = cleaned.replace(Regex("""(?i)\b(?:meter|mita|till)\s*(?:no\.?|number|#|:)?\s*[0-9]{4,16}"""), " ")
        // Remove Salio la deni (remaining debt)
        cleaned = cleaned.replace(Regex("""(?i)\bsalio\s+la\s+deni\s*(?:lako)?\s*(?:ni|:)?\s*(?:(?:TZS|TSH)\s*)?[0-9][0-9,]*(?:\.[0-9]{1,2})?(?:\s*(?:TZS|TSH|/=))?"""), " ")
        // Remove parenthetical fee breakdowns like "(M-Pesa fee Tsh1,000.00 + Government levy Tsh0.00)"
        cleaned = cleaned.replace(Regex("""\([^)]*(?:fee|levy|vat|ada|tozo|makato)[^)]*\)""", RegexOption.IGNORE_CASE), " ")
        // Remove Total fee ... clause
        cleaned = cleaned.replace(Regex("""(?i)\btotal\s+(?:fee|charges?)\s*(?:is|ni|:)?\s*(?:(?:TZS|TSH|KES|KSH|UGX|USD|EUR|GBP|[\$€£])\s*)?[0-9][0-9,]*(?:\.[0-9]{1,2})?(?:\s*(?:TZS|TSH|KES|KSH|UGX|USD|EUR|GBP|/=))?\.?"""), " ")
        // Remove Fee + Levy sum shorthand like "fees 1,300 + 102"
        cleaned = cleaned.replace(Regex("""(?i)\b(?:fees?|makato|ada)\s*(?:is|ni|:)?\s*(?:(?:TZS|TSH)\s*)?[0-9][0-9,]*(?:\.[0-9]{1,2})?\s*\+\s*(?:(?:TZS|TSH|levy|tozo|vat)\s*)*[0-9][0-9,]*(?:\.[0-9]{1,2})?"""), " ")
        // Remove Fee / VAT / Government levy / Ada / Makato / Tozo spans
        cleaned = cleaned.replace(Regex("""(?i)\b(?:fees?|vat|government\s+levy|tozo\s+ya\s+serikali|tozo|ada|makato|levy|ewura|rea)\s*(?:is|ni|:)?\s*(?:(?:TZS|TSH|KES|KSH|UGX|USD|EUR|GBP|[\$€£])\s*)?[0-9][0-9,]*(?:\.[0-9]{1,2})?(?:\s*(?:TZS|TSH|KES|KSH|UGX|USD|EUR|GBP|/=))?\.?"""), " ")
        // Remove Balance / Salio spans
        cleaned = cleaned.replace(Regex("""(?i)\b(?:new\s+(?:[a-z-]+\s+)?balance|current\s+balance|available\s+balance|salio(?:\s+lako)?\s+jipya(?:\s+ni)?|salio(?:\s+lako)?(?:\s+ni)?|balance|bal)\s*(?:is|:)?\s*(?:(?:TZS|TSH|KES|KSH|UGX|USD|EUR|GBP|[\$€£])\s*)?[0-9][0-9,]*(?:\.[0-9]{1,2})?(?:\s*(?:TZS|TSH|KES|KSH|UGX|USD|EUR|GBP|/=))?\.?"""), " ")
        return cleaned.replace(Regex("""\s+"""), " ").trim()
    }

    private fun extractMainAmountAndCurrency(cleanedNoFeeNoBal: String, fullText: String, fallbackCurrency: String): Pair<Double, String> {
        // Explicit "TOTAL 2,000.00" (common in LUKU token receipts)
        val totalMatcher = Pattern.compile("""(?i)\btotal\s*[:=]?\s*(?:(?:TZS|TSH)\s*)?([0-9][0-9,]*(?:\.[0-9]{1,2})?)""").matcher(cleanedNoFeeNoBal)
        if (totalMatcher.find()) {
            val amt = totalMatcher.group(1)?.replace(",", "")?.toDoubleOrNull() ?: 0.0
            if (amt > 0.0) return amt to fallbackCurrency
        }

        val m1 = currencyAmountPrefixPattern.matcher(cleanedNoFeeNoBal)
        if (m1.find()) {
            val currToken = m1.group(1)?.uppercase(Locale.ROOT)?.trim() ?: fallbackCurrency
            val curr = currencyMap[currToken] ?: fallbackCurrency
            val amt = m1.group(2)?.replace(",", "")?.toDoubleOrNull() ?: 0.0
            if (amt > 0.0) return amt to curr
        }

        val m2 = currencyAmountSuffixPattern.matcher(cleanedNoFeeNoBal)
        if (m2.find()) {
            val amt = m2.group(1)?.replace(",", "")?.toDoubleOrNull() ?: 0.0
            val token = m2.group(2)?.uppercase(Locale.ROOT)?.trim() ?: ""
            val curr = if (token == "/=") "TZS" else (currencyMap[token] ?: fallbackCurrency)
            if (amt > 0.0) return amt to curr
        }

        // Verb-anchored plain numeric amounts (e.g. "Umetoa 100,000", "Withdrew 12,000", "Withdraw 105,000", "Buy Bundle 500", "Umelipa 8,535", "30,000 kimewekwa")
        val verbBeforeAmt = Pattern.compile(
            """(?i)\b(?:umetoa|withdrew|withdraw|withdrawn|umelipa|umetuma|umepokea|umeweka|buy\s+bundle|kifurushi|songesha|luku|mkopo(?:\s+umetolewa)?|loan)\s*[:=]?\s*([0-9][0-9,]*(?:\.[0-9]{1,2})?)\b"""
        ).matcher(cleanedNoFeeNoBal)
        if (verbBeforeAmt.find()) {
            val amt = verbBeforeAmt.group(1)?.replace(",", "")?.toDoubleOrNull() ?: 0.0
            if (amt > 0.0) return amt to fallbackCurrency
        }

        val amtBeforeVerb = Pattern.compile(
            """(?i)\b([0-9][0-9,]*(?:\.[0-9]{1,2})?)\s+(?:kimewekwa|imewekwa|wekwa|to\s+luku)\b"""
        ).matcher(cleanedNoFeeNoBal)
        if (amtBeforeVerb.find()) {
            val amt = amtBeforeVerb.group(1)?.replace(",", "")?.toDoubleOrNull() ?: 0.0
            if (amt > 0.0) return amt to fallbackCurrency
        }

        // Fallback: look for amount/kiasi explicitly (NEVER balance!)
        val m3 = Pattern.compile("""(?i)\b(?:amount|kiasi(?:\s+cha)?)\s*[:=]?\s*([0-9][0-9,]*(?:\.[0-9]{1,2})?)""").matcher(cleanedNoFeeNoBal)
        if (m3.find()) {
            val amt = m3.group(1)?.replace(",", "")?.toDoubleOrNull() ?: 0.0
            if (amt > 0.0) return amt to fallbackCurrency
        }

        // Last resort: check currency hint in full text if cleaned had none (still excluding balance!)
        val currHint = if (fullText.contains("TZS", true) || fullText.contains("TSH", true)) "TZS"
        else if (fullText.contains("KSH", true) || fullText.contains("KES", true)) "KES"
        else fallbackCurrency
        return 0.0 to currHint
    }

    // ==================== Reference / Date / Counterparty ====================

    private fun extractReferenceCode(text: String): String {
        val patterns = listOf(
            // Leading M-Pesa / HaloPesa style: "AAA111 Confirmed." or "AAA333 Imethibitishwa."
            Pattern.compile("""^\s*([A-Z0-9-]{5,18})\s+(?:Confirmed|Imethibitishwa|SUCCESSFUL|Umefanikiwa)""", Pattern.CASE_INSENSITIVE),
            // Explicit labels including Risiti namba, Txn ID, Tnx, Transaction ID, REF, Kumbukumbu
            Pattern.compile("""(?i)\b(?:txn\s*id|txnid|transaction\s*id|trans\s*id|tnx|ref|reference|kumbukumbu(?:\s+namba)?|risiti(?:\s+namba)?|muamala(?:\s+id|\s+namba)?)\s*[:#]?\s*([A-Za-z0-9][A-Za-z0-9_-]{3,22})"""),
            // Standalone P8xxxxxxxx style mobile money refs
            Pattern.compile("""\b(P8[A-Z0-9]{6,14})\b""")
        )
        for (p in patterns) {
            val m = p.matcher(text)
            if (m.find()) {
                val candidate = m.group(1)?.trim()?.trimEnd('.', ',', ':') ?: ""
                if (candidate.isNotBlank() &&
                    !candidate.equals("umefanikiwa", ignoreCase = true) &&
                    !candidate.equals("confirmed", ignoreCase = true) &&
                    !candidate.equals("successful", ignoreCase = true) &&
                    !candidate.equals("namba", ignoreCase = true) &&
                    !candidate.equals("id", ignoreCase = true)
                ) {
                    return candidate
                }
            }
        }
        return ""
    }

    private fun extractDateMillis(text: String, referenceCode: String, receivedAtMillis: Long): Long {
        // 1. yyyy-MM-dd[T ]HH:mm[:ss]
        val isoMatcher = Pattern.compile("""\b(\d{4}-\d{2}-\d{2})[T\s](\d{2}:\d{2}(?::\d{2})?)\b""").matcher(text)
        if (isoMatcher.find()) {
            val dtStr = "${isoMatcher.group(1)} ${isoMatcher.group(2)}"
            val fmt = if (isoMatcher.group(2)!!.count { it == ':' } == 2) "yyyy-MM-dd HH:mm:ss" else "yyyy-MM-dd HH:mm"
            parseWithEat(dtStr, fmt)?.let { return it }
        }
        // 2. dd/MM/yyyy or dd-MM-yyyy [at|saa] HH:mm[:ss] [am/pm] (day first!)
        val dmy4Matcher = Pattern.compile("""(?i)\b(\d{1,2}[/-]\d{1,2}[/-]\d{4})\s*(?:(?:at|saa)\s+)?(\d{1,2}:\d{2}(?::\d{2})?(?:\s*[ap]m)?)\b""").matcher(text)
        if (dmy4Matcher.find()) {
            val datePart = dmy4Matcher.group(1)!!.replace('-', '/')
            val timePart = dmy4Matcher.group(2)!!.replace(Regex("""\s+"""), " ").uppercase(Locale.US)
            val hasAmPm = timePart.endsWith("AM") || timePart.endsWith("PM")
            val hasSec = timePart.count { it == ':' } == 2
            val fmt = when {
                hasAmPm && hasSec -> "d/M/yyyy h:mm:ss a"
                hasAmPm -> "d/M/yyyy h:mm a"
                hasSec -> "d/M/yyyy H:mm:ss"
                else -> "d/M/yyyy H:mm"
            }
            parseWithEat("$datePart $timePart", fmt)?.let { return it }
        }
        // 3. dd/MM/yy or dd-MM-yy [at|saa] HH:mm[:ss] [am/pm] (day first!)
        val dmy2Matcher = Pattern.compile("""(?i)\b(\d{1,2}[/-]\d{1,2}[/-]\d{2})\s*(?:(?:at|saa)\s+)?(\d{1,2}:\d{2}(?::\d{2})?(?:\s*[ap]m)?)\b""").matcher(text)
        if (dmy2Matcher.find()) {
            val datePart = dmy2Matcher.group(1)!!.replace('-', '/')
            val timePart = dmy2Matcher.group(2)!!.replace(Regex("""\s+"""), " ").uppercase(Locale.US)
            val hasAmPm = timePart.endsWith("AM") || timePart.endsWith("PM")
            val fmt = if (hasAmPm) "d/M/yy h:mm a" else "d/M/yy H:mm"
            parseWithEat("$datePart $timePart", fmt)?.let { return it }
        }
        // 4. Date only: yyyy-MM-dd or dd/MM/yyyy or dd-MM-yyyy or dd/MM/yy (ignoring "due 06/12/2025" future due dates!)
        val textWithoutDueDate = text.replace(Regex("""(?i)\b(?:due|tarehe\s+ya\s+mwisho|kabla\s+ya)\s+\d{1,2}[/-]\d{1,2}[/-]\d{2,4}\b"""), " ")
        val dateOnlyIso = Pattern.compile("""\b(\d{4}-\d{2}-\d{2})\b""").matcher(textWithoutDueDate)
        if (dateOnlyIso.find()) parseWithEat(dateOnlyIso.group(1)!!, "yyyy-MM-dd")?.let { return it }

        val dateOnlyDmy4 = Pattern.compile("""\b(\d{1,2}[/-]\d{1,2}[/-]\d{4})\b""").matcher(textWithoutDueDate)
        if (dateOnlyDmy4.find()) parseWithEat(dateOnlyDmy4.group(1)!!.replace('-', '/'), "d/M/yyyy")?.let { return it }

        val dateOnlyDmy2 = Pattern.compile("""\b(\d{1,2}[/-]\d{1,2}[/-]\d{2})\b""").matcher(textWithoutDueDate)
        if (dateOnlyDmy2.find()) parseWithEat(dateOnlyDmy2.group(1)!!.replace('-', '/'), "d/M/yy")?.let { return it }

        // 5. Fallback: TID embedded timestamp like CO251129.0742 -> 2025-11-29 07:42 EAT
        val tidMatch = tidTimestampRegex.find(referenceCode) ?: tidTimestampRegex.find(text)
        if (tidMatch != null) {
            val yy = tidMatch.groupValues[1].toIntOrNull()
            val mm = tidMatch.groupValues[2].toIntOrNull()
            val dd = tidMatch.groupValues[3].toIntOrNull()
            val hh = tidMatch.groupValues[4].toIntOrNull()
            val min = tidMatch.groupValues[5].toIntOrNull()
            if (yy != null && mm != null && dd != null && hh != null && min != null &&
                mm in 1..12 && dd in 1..31 && hh in 0..23 && min in 0..59
            ) {
                val cal = java.util.Calendar.getInstance(eatTimeZone).apply {
                    set(2000 + yy, mm - 1, dd, hh, min, 0)
                    set(java.util.Calendar.MILLISECOND, 0)
                }
                return cal.timeInMillis
            }
        }

        return receivedAtMillis
    }

    private fun parseWithEat(dateStr: String, pattern: String): Long? {
        return try {
            val sdf = SimpleDateFormat(pattern, Locale.US).apply {
                timeZone = eatTimeZone
                isLenient = false
            }
            sdf.parse(dateStr)?.time
        } catch (_: Exception) {
            null
        }
    }

    private fun extractOwnAccountNumberMention(text: String): String {
        // 1. Account ending (e.g., "akaunti inayoishia na 4829", "ending with 4829", "A/C *4829")
        val endingMatch = accountEndingRegex.find(text)
        if (endingMatch != null) {
            val digits = endingMatch.groupValues.getOrNull(1)?.trim().orEmpty()
            if (digits.length >= 3) return "*$digits"
        }
        // 2. Full or masked account number ("in your account number: 0100********200")
        for (match in maskedAccountRegex.findAll(text)) {
            val num = match.groupValues.getOrNull(1)?.trim().orEmpty()
            val contextBefore = text.substring(0, match.range.first).lowercase(Locale.ROOT)
            if (contextBefore.contains("your") || contextBefore.contains("in your") || contextBefore.contains("account number") || contextBefore.contains("akaunti yako")) {
                return num
            }
        }
        return ""
    }

    private data class CounterpartyInfo(val name: String, val number: String)

    private fun extractCounterpartyInfo(
        cleanedText: String,
        fullText: String,
        isWithdraw: Boolean,
        isDeposit: Boolean,
        isCollection: Boolean,
        isRecipientConfirmation: Boolean,
        isMoneyIn: Boolean,
        ownAccountNumberInMsg: String
    ): CounterpartyInfo {
        var name = ""
        var number = ""

        // 1. Recipient confirmation: "AAA222 Confirmed. NEEMA PAUL SHAO has received Tsh 230000"
        if (isRecipientConfirmation) {
            val m = Pattern.compile("""(?i)(?:confirmed|imethibitishwa|successful)?[.\s]*([A-Za-z][A-Za-z\s.'-]{2,45}?)\s+has\s+received""").matcher(cleanedText)
            if (m.find()) {
                name = cleanDisplayName(m.group(1))
            }
        }

        // 2. Collection notice: "ulizotuma kwenda kwa 255700000001 kimetolewa"
        if (isCollection) {
            val numM = phoneNumberRegex.find(fullText)
            if (numM != null) number = numM.value
        }

        // 3. Withdrawal: "Umetoa Tsh50,000 kwa wakala 123456"
        if (isWithdraw && name.isBlank()) {
            val m = Pattern.compile("""(?i)(?:kwa\s+wakala|agent|atm)\s*[:#]?\s*([A-Za-z0-9\s-]{2,35}?)(?:\s+on|\s+at|\s+ada|\s+fee|\.|$)""").matcher(cleanedText)
            if (m.find()) {
                val raw = m.group(1)?.trim().orEmpty()
                if (raw.all { it.isDigit() || it == '-' }) {
                    number = raw
                    name = "Wakala $raw"
                } else {
                    name = cleanDisplayName(raw)
                }
            }
        }

        // 4. Number - Name pattern: "sent to 255700111222 - PETER JOHN MUSSA on ..."
        if (name.isBlank()) {
            val numDashName = Pattern.compile(
                """(?i)(?:sent to|paid to|umetuma kwa|kwenda kwa|kwenda|from|kutoka kwa)\s*(\+?\d{7,15})\s*[-–]\s*([A-Za-z][A-Za-z\s.'-]{2,45}?)(?=\s+(?:on|at|tarehe|via|ref|txn|tnx|risiti|fee|ada|bal|balance)\b|\.|,|$)"""
            ).matcher(cleanedText)
            if (numDashName.find()) {
                number = numDashName.group(1)?.trim().orEmpty()
                name = cleanDisplayName(numDashName.group(2))
            }
        }

        // 5. Name (Number) pattern: "from ASHA BAKARI (255700000001) via M-Pesa"
        if (name.isBlank()) {
            val nameParenNum = Pattern.compile(
                """(?i)(?:from|kutoka kwa|kutoka|sent to|paid to|to|kwa)\s+([A-Za-z][A-Za-z\s.'-]{2,45}?)\s*\((\+?\d{7,15})\)"""
            ).matcher(cleanedText)
            if (nameParenNum.find()) {
                name = cleanDisplayName(nameParenNum.group(1))
                number = nameParenNum.group(2)?.trim().orEmpty()
            }
        }

        // 6. TIPS-Mixx By Yas for account 0700333444
        if (name.isBlank()) {
            val tipsPattern = Pattern.compile(
                """(?i)(?:sent to|to|kwenda)\s+(TIPS-[A-Za-z0-9][A-Za-z0-9\s-]{0,30}?)\s+(?:for\s+account|acc(?:ount)?)\s*[:#]?\s*(\+?\d{6,16})"""
            ).matcher(cleanedText)
            if (tipsPattern.find()) {
                name = cleanDisplayName(tipsPattern.group(1))
                number = tipsPattern.group(2)?.trim().orEmpty()
            }
        }

        // 7. Generic OUT patterns: "sent to LIPA JAYONE TL 5673202", "kwenda LIPA SAMPLESHOP 35000000", "paid TZS 18,000 to MAMA NTILIE RESTAURANT"
        if (name.isBlank() && (!isMoneyIn || isDeposit)) {
            val outPatterns = listOf(
                Pattern.compile("""(?i)(?:sent to|paid to|transferred to|transfer to|umetuma kwa|kwenda kwa|kwenda|umelipa kwa|spent at|purchase at|charge at|\bat)\s+([A-Za-z0-9][A-Za-z0-9\s&'.\-]{1,45}?)(?=\s+(?:on|at|via|ref|txn|tnx|risiti|bal|balance|tarehe|fee|ada|vat|meter|for\s+meter)\b|\.|,|$)"""),
                Pattern.compile("""(?i)\bto\s+([A-Za-z][A-Za-z0-9\s&'.\-]{1,45}?)(?=\s+(?:on|at|via|ref|txn|tnx|risiti|bal|balance|tarehe|fee|ada)\b|\.|,|$)""")
            )
            for (p in outPatterns) {
                val m = p.matcher(cleanedText)
                if (m.find()) {
                    val candidate = m.group(1)?.trim().orEmpty()
                    // Split trailing TL/account number if attached (e.g. "LIPA JAYONE TL 5673202" or "LIPA SAMPLESHOP 35000000")
                    val tlSplit = Regex("""(?i)^(.+?)\s+(?:TL\s+)?(\d{5,15})$""").find(candidate)
                    if (tlSplit != null) {
                        name = cleanDisplayName(tlSplit.groupValues[1])
                        if (number.isBlank()) number = tlSplit.groupValues[2]
                    } else if (!candidate.lowercase(Locale.ROOT).startsWith("your account") &&
                        !candidate.lowercase(Locale.ROOT).startsWith("account ")
                    ) {
                        name = cleanDisplayName(candidate)
                    }
                    if (name.isNotBlank()) break
                }
            }
        }

        // 8. Generic IN patterns (careful NOT to pick up "in your account number: 0100****200"!)
        if (name.isBlank() && isMoneyIn && !isDeposit) {
            val inPatterns = listOf(
                Pattern.compile("""(?i)(?:received\s+(?:[A-Za-z0-9$,.]{1,20}(?:\s+[A-Za-z0-9$,.]{1,20}){0,4}\s+)?from|from|kutoka kwa|kutoka|paid by|credited by)\s+([A-Za-z][A-Za-z0-9\s&'.\-]{1,45}?)(?=\s*\(|\s+(?:on|at|via|ref|txn|tnx|risiti|bal|balance|tarehe|for)\b|\.|,|$)""")
            )
            for (p in inPatterns) {
                val m = p.matcher(cleanedText)
                if (m.find()) {
                    val candidate = m.group(1)?.trim().orEmpty()
                    if (!candidate.lowercase(Locale.ROOT).startsWith("your ")) {
                        name = cleanDisplayName(candidate)
                        if (name.isNotBlank()) break
                    }
                }
            }
        }

        // Extract standalone phone number if still empty (ignoring own account number mentioned as recipient)
        if (number.isBlank()) {
            val ph = phoneNumberRegex.find(fullText)
            if (ph != null && ph.value != ownAccountNumberInMsg) {
                number = ph.value
            }
        }
        if (number.isBlank()) {
            val pm = payNumberRegex.find(fullText)
            if (pm != null && pm.groupValues[1] != ownAccountNumberInMsg) {
                number = pm.groupValues[1]
            }
        }

        // Clean trailing digits out of name if captured
        val trailingPhone = Regex("""\s+(\+?\d{7,15})$""").find(name)
        if (trailingPhone != null) {
            if (number.isBlank()) number = trailingPhone.groupValues[1]
            name = name.removeSuffix(trailingPhone.value).trim()
        }

        return CounterpartyInfo(name = name, number = number)
    }

    private fun cleanDisplayName(raw: String?): String {
        if (raw.isNullOrBlank()) return ""
        val cleaned = raw
            .replace(Regex("""(?i)\b(ksh|tzs|tsh|usd|eur|bal|balance|confirmed|imethibitishwa|successful|umefanikiwa|ref|txn|tnx|risiti)\b.*"""), "")
            .replace(Regex("""\s+"""), " ")
            .trim()
            .trimStart('-', ':', '.', ',')
            .trimEnd('-', ':', '.', ',')
        if (cleaned.length < 2) return ""
        return cleaned.split(" ")
            .filter { it.isNotBlank() }
            .joinToString(" ") { word ->
                if (word.startsWith("TIPS-", ignoreCase = true)) {
                    "TIPS-" + word.substring(5)
                } else {
                    word.lowercase(Locale.ROOT).replaceFirstChar {
                        if (it.isLowerCase()) it.titlecase(Locale.ROOT) else it.toString()
                    }
                }
            }
    }

    // ==================== Own Account & Name Matching ====================

    private fun normalizeDigits(raw: String): String {
        val digits = raw.filter { it.isDigit() }
        return when {
            digits.startsWith("255") && digits.length >= 12 -> "0" + digits.substring(3)
            else -> digits
        }
    }

    private fun accountMatchesNumber(account: SmsOwnAccount, candidateRaw: String): Boolean {
        if (candidateRaw.isBlank()) return false
        val normCandidate = normalizeDigits(candidateRaw)
        val rawLower = candidateRaw.lowercase(Locale.ROOT).replace(" ", "")
        val allAccNums = account.phoneNumbers + account.accountNumbers
        return allAccNums.any { stored ->
            val storedTrim = stored.trim()
            if (storedTrim.isBlank()) return@any false
            val normStored = normalizeDigits(storedTrim)
            val storedLower = storedTrim.lowercase(Locale.ROOT).replace(" ", "")
            if (storedLower == rawLower) return@any true
            if (normStored.length >= 6 && normCandidate.length >= 6 && normStored == normCandidate) return@any true
            // Support account ending match e.g. "*4829" (from `inayoishia na 4829` or `A/C *4829`)
            if (rawLower.startsWith("*")) {
                val suffix = rawLower.trimStart('*').filter { it.isDigit() }
                if (suffix.length >= 3 && normStored.endsWith(suffix)) {
                    return@any true
                }
            }
            // Support masked account matching e.g. 0100********200 against 0100123456200
            if (rawLower.contains("*")) {
                val parts = rawLower.split(Regex("""\*+""")).filter { it.isNotBlank() }
                if (parts.size == 2 && normStored.startsWith(parts[0]) && normStored.endsWith(parts[1])) {
                    return@any true
                }
            }
            false
        }
    }

    private fun accountMatchesSenderOrProvider(account: SmsOwnAccount, senderOrProvider: String): Boolean {
        val target = senderOrProvider.trim().lowercase(Locale.ROOT)
        if (target.isBlank()) return false
        val fixedStarterAliases = com.example.domain.starter.StarterCatalog.aliasesForAccountSourceId(account.sourceId)
        val combinedSenderTokens = (account.senderIds + fixedStarterAliases).distinct()
        if (combinedSenderTokens.any {
                val s = it.trim().lowercase(Locale.ROOT)
                s.isNotBlank() && (target.contains(s) || s.contains(target))
            }
        ) return true
        val accName = account.name.lowercase(Locale.ROOT)
        val targetClean = target.replace("-", "").replace(" ", "")
        val accClean = accName.replace("-", "").replace(" ", "")
        return accName.contains(target) || target.contains(accName) ||
            (targetClean.length >= 3 && (accClean.contains(targetClean) || targetClean.contains(accClean)))
    }

    private fun matchOwnAccount(
        sender: String,
        provider: String,
        mentionedAccountNumber: String,
        ownAccounts: List<SmsOwnAccount>,
        config: SmsSensorConfig
    ): SmsOwnAccount? {
        if (ownAccounts.isEmpty()) return null

        // 1. Attached phone/account number mentioned as the user's own account in SMS
        if (mentionedAccountNumber.isNotBlank()) {
            ownAccounts.firstOrNull { accountMatchesNumber(it, mentionedAccountNumber) }?.let { return it }
        }
        // 2. Attached SMS sender IDs on each account
        ownAccounts.firstOrNull { acc ->
            acc.senderIds.any { sid ->
                val s = sid.trim().lowercase(Locale.ROOT)
                s.isNotBlank() && (sender.lowercase(Locale.ROOT).contains(s) || provider.lowercase(Locale.ROOT).contains(s))
            }
        }?.let { return it }
        // 3. Account name matching sender/provider (when autoMatchSenderToAccount is enabled)
        if (config.autoMatchSenderToAccount) {
            ownAccounts.firstOrNull { accountMatchesSenderOrProvider(it, sender) }?.let { return it }
            if (provider.isNotBlank()) {
                ownAccounts.firstOrNull { accountMatchesSenderOrProvider(it, provider) }?.let { return it }
            }
        }
        // 4. Default SMS Account
        if (config.defaultAccountId > 0L) {
            ownAccounts.firstOrNull { it.id == config.defaultAccountId }?.let { return it }
        }
        return ownAccounts.firstOrNull()
    }

    private fun findOwnAccountByNumber(number: String, ownAccounts: List<SmsOwnAccount>): SmsOwnAccount? {
        if (number.isBlank()) return null
        return ownAccounts.firstOrNull { accountMatchesNumber(it, number) }
    }

    private fun findCashAccount(ownAccounts: List<SmsOwnAccount>): SmsOwnAccount? {
        return ownAccounts.firstOrNull {
            it.sourceId == com.example.domain.starter.StarterCatalog.ID_ACC_CASH ||
                it.type.equals("CASH", ignoreCase = true) ||
                it.group.equals("Cash", ignoreCase = true) ||
                it.group.equals("Taslimu", ignoreCase = true) ||
                it.name.equals("Cash", ignoreCase = true) ||
                it.name.equals("Pesa Mkononi", ignoreCase = true) ||
                it.name.equals("Fedha Mkononi", ignoreCase = true) ||
                it.name.equals("Pesa Taslimu", ignoreCase = true)
        } ?: ownAccounts.firstOrNull {
            it.name.contains("cash", ignoreCase = true) || it.name.contains("mkononi", ignoreCase = true)
        }
    }

    /**
     * Matches counterparty name against USER_NAMES ignoring case and missing middle name,
     * requiring BOTH first and last name to match.
     */
    fun matchesAnyUserName(candidateName: String, userNames: List<String>): Boolean {
        if (candidateName.isBlank() || userNames.isEmpty()) return false
        val candTokens = tokenizeName(candidateName)
        if (candTokens.size < 2) return false
        val candFirst = candTokens.first()
        val candLast = candTokens.last()

        return userNames.any { stored ->
            val storedTokens = tokenizeName(stored)
            storedTokens.size >= 2 && storedTokens.first() == candFirst && storedTokens.last() == candLast
        }
    }

    private fun tokenizeName(name: String): List<String> {
        return name.lowercase(Locale.ROOT)
            .replace(Regex("""[^a-z\s]"""), " ")
            .split(Regex("""\s+"""))
            .filter { it.isNotBlank() }
    }

    private fun looksLikePersonName(name: String): Boolean {
        val tokens = name.trim().split(Regex("""\s+""")).filter { it.isNotBlank() }
        if (tokens.size < 2) return false
        val upper = name.uppercase(Locale.ROOT)
        if (upper.startsWith("LIPA ") || upper.startsWith("TIPS-") || upper.contains("SHOP") ||
            upper.contains("LTD") || upper.contains("INC") || upper.contains("CORP") ||
            upper.contains("STORE") || upper.contains("PHARMACY") || upper.contains("MART")
        ) return false
        return tokens.all { it.all { ch -> ch.isLetter() || ch == '\'' || ch == '-' || ch == '.' } }
    }

    private fun isProviderOrGenericName(name: String): Boolean {
        val lower = name.trim().lowercase(Locale.ROOT)
        if (lower.isBlank()) return true
        if (gatewayTokens.any { lower.contains(it) }) return true
        val generic = listOf("crdb", "nmb", "nbc", "m-pesa", "mpesa", "halopesa", "tigopesa", "mixx", "selcom", "airtel", "bank", "customer", "mteja")
        return generic.any { lower == it }
    }

    private fun extractShortMerchantLabel(name: String): String {
        if (name.isBlank()) return ""
        val cleaned = name.replace(Regex("""(?i)^lipa\s+"""), "").trim()
        return cleaned.uppercase(Locale.ROOT)
    }

    // ==================== Duplicate & Linked Messages ====================

    private data class DuplicateCheckOutcome(
        val action: SmsParseAction,
        val mergeWithId: Long? = null,
        val possibleDuplicateOf: Long? = null,
        val reason: String = "",
        val mergedType: String? = null,
        val mergedFromAccountId: Long? = null,
        val mergedToAccountId: Long? = null,
        val mergedCounterpartyName: String = "",
        val mergedCounterpartyNumber: String = ""
    )

    private fun checkDuplicatesAndLinks(
        referenceCode: String,
        provider: String,
        ownAccountId: Long?,
        type: String,
        direction: String,
        amount: Double,
        fee: Double,
        currency: String,
        balanceAfter: Double?,
        counterpartyName: String,
        counterpartyNumber: String,
        dateMillis: Long,
        isFollowUpCollection: Boolean,
        isRecipientConfirmation: Boolean,
        isOwnTransfer: Boolean,
        isLoanReceived: Boolean,
        isLuku: Boolean,
        isLukuTokenNotice: Boolean,
        fromAccountId: Long?,
        toAccountId: Long?,
        recentWindow: List<SmsRecentTransaction>
    ): DuplicateCheckOutcome {
        if (recentWindow.isEmpty()) return DuplicateCheckOutcome(SmsParseAction.ADD)

        // 0A. Two loan messages for the SAME loan (e.g. Airtel loan 18,400 + Mkopo Umetolewa 18,400) -> ONE loan in EITHER arrival order!
        if (isLoanReceived) {
            val existingLoan = recentWindow.firstOrNull { tx ->
                tx.type.equals("INCOME", ignoreCase = true) &&
                    (tx.category.equals("Loan", ignoreCase = true) || tx.category.equals("Mkopo", ignoreCase = true)) &&
                    abs(tx.amount - amount) < 0.01 &&
                    tx.currency.equals(currency, ignoreCase = true) &&
                    abs(dateMillis - tx.dateMillis) <= SIXTY_MINUTES_MS
            }
            if (existingLoan != null) {
                return DuplicateCheckOutcome(
                    action = SmsParseAction.MERGE,
                    mergeWithId = existingLoan.id,
                    reason = "Merged duplicate loan notification into one loan (#${existingLoan.id})",
                    mergedType = "INCOME",
                    mergedToAccountId = existingLoan.toAccountId ?: toAccountId,
                    mergedCounterpartyName = counterpartyName.ifBlank { existingLoan.counterpartyName }
                )
            }
        }

        // 0B. LUKU token SMS + LUKU payment SMS for the same purchase -> ONE Electricity expense in EITHER arrival order!
        if (isLuku) {
            val existingLuku = recentWindow.firstOrNull { tx ->
                val txIsLuku = tx.notes.contains("Electricity", ignoreCase = true) ||
                    tx.notes.contains("LUKU", ignoreCase = true) ||
                    tx.title.contains("Electricity", ignoreCase = true) ||
                    tx.title.contains("LUKU", ignoreCase = true) ||
                    tx.subcategory.equals("Electricity", ignoreCase = true)
                val existingWasTokenNotice = tx.rawText.lowercase(Locale.ROOT).let { isLukuTokenNoticeMessage(it) }
                // Merge ONLY when one side is a token notice and the other is a payment message (two separate payment SMS with distinct TIDs stay two records!)
                val complementaryPair = (isLukuTokenNotice && !existingWasTokenNotice) || (!isLukuTokenNotice && existingWasTokenNotice)
                txIsLuku && complementaryPair &&
                    abs(tx.amount - amount) < 0.01 &&
                    tx.currency.equals(currency, ignoreCase = true) &&
                    abs(dateMillis - tx.dateMillis) <= SIXTY_MINUTES_MS
            }
            if (existingLuku != null) {
                return DuplicateCheckOutcome(
                    action = SmsParseAction.MERGE,
                    mergeWithId = existingLuku.id,
                    reason = "Merged LUKU token & payment into one Electricity expense (#${existingLuku.id})",
                    mergedType = "EXPENSE",
                    mergedFromAccountId = existingLuku.fromAccountId ?: fromAccountId
                )
            }
        }

        // 1. Same transaction ID (even if wording differs!)
        if (referenceCode.isNotBlank()) {
            val sameId = recentWindow.firstOrNull {
                it.referenceCode.isNotBlank() && it.referenceCode.equals(referenceCode, ignoreCase = true)
            }
            if (sameId != null) {
                val addsName = counterpartyName.isNotBlank() &&
                    (sameId.counterpartyName.isBlank() || sameId.counterpartyName.startsWith("TIPS-", true) || isRecipientConfirmation)
                val addsNumber = counterpartyNumber.isNotBlank() && sameId.counterpartyNumber.isBlank()
                val addsFee = fee > 0.0 && sameId.fee <= 0.0
                val addsBalance = balanceAfter != null && sameId.balanceAfter == null
                val upgradesToTransfer = type == "TRANSFER" && !sameId.type.equals("TRANSFER", ignoreCase = true)

                if (addsName || addsNumber || addsFee || addsBalance || upgradesToTransfer) {
                    val mergedName = if (addsName) counterpartyName else sameId.counterpartyName
                    val mergedNum = if (addsNumber) counterpartyNumber else sameId.counterpartyNumber
                    val mergedType = if (upgradesToTransfer) "TRANSFER" else sameId.type
                    return DuplicateCheckOutcome(
                        action = SmsParseAction.MERGE,
                        mergeWithId = sameId.id,
                        reason = "Merged extra details into transaction #$referenceCode",
                        mergedType = mergedType,
                        mergedFromAccountId = fromAccountId ?: sameId.fromAccountId,
                        mergedToAccountId = toAccountId ?: sameId.toAccountId,
                        mergedCounterpartyName = mergedName,
                        mergedCounterpartyNumber = mergedNum
                    )
                }
                return DuplicateCheckOutcome(
                    action = SmsParseAction.IGNORE,
                    mergeWithId = sameId.id,
                    reason = "Duplicate transaction ID $referenceCode"
                )
            }
        }

        // 2. Follow-up notice (kimetolewa / collected) or recipient confirmation matching an earlier send
        if (isFollowUpCollection || isRecipientConfirmation) {
            val earlier = recentWindow.firstOrNull { tx ->
                abs(tx.amount - amount) < 0.01 &&
                    tx.currency.equals(currency, ignoreCase = true) &&
                    (
                        (counterpartyNumber.isNotBlank() && tx.counterpartyNumber.isNotBlank() &&
                            normalizeDigits(counterpartyNumber) == normalizeDigits(tx.counterpartyNumber)) ||
                            (counterpartyName.isNotBlank() && tx.counterpartyName.isNotBlank() &&
                                tx.counterpartyName.equals(counterpartyName, ignoreCase = true)) ||
                            tx.type.equals("EXPENSE", ignoreCase = true) ||
                            tx.type.equals("TRANSFER", ignoreCase = true)
                        )
            }
            if (earlier != null) {
                val turnsIntoTransfer = isOwnTransfer || earlier.type.equals("TRANSFER", ignoreCase = true)
                return DuplicateCheckOutcome(
                    action = SmsParseAction.MERGE,
                    mergeWithId = earlier.id,
                    reason = if (isFollowUpCollection) "Collection notice linked to #${earlier.id}" else "Recipient confirmation linked to #${earlier.id}",
                    mergedType = if (turnsIntoTransfer) "TRANSFER" else earlier.type,
                    mergedFromAccountId = earlier.fromAccountId ?: fromAccountId,
                    mergedToAccountId = toAccountId ?: earlier.toAccountId,
                    mergedCounterpartyName = counterpartyName.ifBlank { earlier.counterpartyName },
                    mergedCounterpartyNumber = counterpartyNumber.ifBlank { earlier.counterpartyNumber }
                )
            }
        }

        // 3. Same amount, different IDs
        val sameAmountCandidates = recentWindow.filter {
            abs(it.amount - amount) < 0.01 && it.currency.equals(currency, ignoreCase = true)
        }
        for (existing in sameAmountCandidates) {
            val timeDiff = abs(dateMillis - existing.dateMillis)
            val sameProvider = provider.isNotBlank() && existing.provider.isNotBlank() &&
                provider.equals(existing.provider, ignoreCase = true)
            val sameAccount = ownAccountId != null && (existing.fromAccountId == ownAccountId || existing.toAccountId == ownAccountId)
            val differentRef = referenceCode.isNotBlank() && existing.referenceCode.isNotBlank() &&
                !referenceCode.equals(existing.referenceCode, ignoreCase = true)

            // Different IDs from the SAME provider on the SAME account are SEPARATE payments (e.g., two LUKU purchases of 2,000)
            if (differentRef && sameProvider && sameAccount) {
                continue
            }

            // Different providers within 10 minutes pointing to each other (own accounts, matching names/numbers, or opposite sides)
            val oppositeSides = (direction == "IN" && (existing.type.equals("EXPENSE", true) || (existing.type.equals("TRANSFER", true) && existing.toAccountId == null))) ||
                (direction == "OUT" && (existing.type.equals("INCOME", true) || (existing.type.equals("TRANSFER", true) && existing.fromAccountId == null)))
            val matchingNumbers = counterpartyNumber.isNotBlank() && existing.counterpartyNumber.isNotBlank() &&
                normalizeDigits(counterpartyNumber) == normalizeDigits(existing.counterpartyNumber)
            val cLower = counterpartyName.trim().lowercase(Locale.ROOT)
            val eLower = existing.counterpartyName.trim().lowercase(Locale.ROOT)
            val matchingNames = cLower.isNotBlank() && eLower.isNotBlank() && (
                cLower == eLower ||
                    (eLower.length >= 4 && cLower.contains(eLower)) ||
                    (cLower.length >= 4 && eLower.contains(cLower))
                )
            val mentionsExistingProvider = existing.provider.isNotBlank() &&
                cLower.contains(existing.provider.lowercase(Locale.ROOT))
            val linkedTransfer = isOwnTransfer || existing.type.equals("TRANSFER", true) || matchingNumbers || matchingNames || mentionsExistingProvider

            if (!sameProvider && timeDiff <= TEN_MINUTES_MS && oppositeSides && linkedTransfer) {
                val resolvedFrom = if (direction == "IN") existing.fromAccountId ?: fromAccountId else fromAccountId ?: existing.fromAccountId
                val resolvedTo = if (direction == "IN") toAccountId ?: existing.toAccountId else existing.toAccountId ?: toAccountId
                return DuplicateCheckOutcome(
                    action = SmsParseAction.MERGE,
                    mergeWithId = existing.id,
                    reason = "Merged matching transfer across providers",
                    mergedType = "TRANSFER",
                    mergedFromAccountId = resolvedFrom,
                    mergedToAccountId = resolvedTo,
                    mergedCounterpartyName = counterpartyName.ifBlank { existing.counterpartyName },
                    mergedCounterpartyNumber = counterpartyNumber.ifBlank { existing.counterpartyNumber }
                )
            }

            // Unclear link close in time or 10–60 minutes apart -> ADD with red flag & possibleDuplicateOf
            if (!sameProvider && timeDiff <= SIXTY_MINUTES_MS) {
                return DuplicateCheckOutcome(
                    action = SmsParseAction.ADD,
                    possibleDuplicateOf = existing.id,
                    reason = "Possible duplicate of #${existing.id}"
                )
            }
        }

        // 4. Group Recording total match: if an outgoing SMS matches the sum of recent entries
        // sharing a non-blank groupId on the same account/currency within the time window,
        // flag it red as a possible duplicate rather than counting it twice silently.
        if (direction == "OUT") {
            val grouped = recentWindow
                .filter { tx ->
                    !tx.groupId.isNullOrBlank() &&
                        tx.type.equals("EXPENSE", ignoreCase = true) &&
                        tx.currency.equals(currency, ignoreCase = true) &&
                        abs(dateMillis - tx.dateMillis) <= SIXTY_MINUTES_MS &&
                        (ownAccountId == null || tx.fromAccountId == null || tx.fromAccountId == ownAccountId)
                }
                .groupBy { it.groupId!! }

            for ((_, members) in grouped) {
                if (members.size < 2) continue
                val groupSum = members.sumOf { it.amount }
                if (abs(groupSum - amount) < 0.01) {
                    val anchor = members.first()
                    return DuplicateCheckOutcome(
                        action = SmsParseAction.ADD,
                        possibleDuplicateOf = anchor.id,
                        reason = "Matches total of ${members.size} grouped entries"
                    )
                }
            }
        }

        return DuplicateCheckOutcome(SmsParseAction.ADD)
    }

    // ==================== Balance Check ====================

    private data class BalanceCheckOutcome(val resolvedFee: Double, val balanceGap: Double?)

    private fun evaluateBalanceCheck(
        ownAccountId: Long?,
        type: String,
        direction: String,
        amount: Double,
        feeExtraction: FeeExtraction,
        balanceAfter: Double?,
        dateMillis: Long,
        recentTransactions: List<SmsRecentTransaction>
    ): BalanceCheckOutcome {
        if (balanceAfter == null || ownAccountId == null) {
            return BalanceCheckOutcome(feeExtraction.totalFee, null)
        }
        val prevTx = recentTransactions
            .filter {
                it.balanceAfter != null &&
                    it.dateMillis <= dateMillis &&
                    (it.fromAccountId == ownAccountId || it.toAccountId == ownAccountId)
            }
            .maxByOrNull { it.dateMillis } ?: return BalanceCheckOutcome(feeExtraction.totalFee, null)

        val prevBal = prevTx.balanceAfter ?: return BalanceCheckOutcome(feeExtraction.totalFee, null)
        val isIncoming = type.equals("INCOME", true) || (type.equals("TRANSFER", true) && direction == "IN")

        val expectedWithTotalFee = if (isIncoming) {
            prevBal + amount
        } else {
            prevBal - amount - feeExtraction.totalFee
        }
        if (abs(expectedWithTotalFee - balanceAfter) <= 0.05) {
            return BalanceCheckOutcome(feeExtraction.totalFee, null)
        }

        // If Fee and VAT were listed separately, check whether VAT was already inside the fee
        if (!isIncoming && feeExtraction.hasSeparateVat && feeExtraction.baseFeeWithoutVat != null) {
            val expectedBaseOnly = prevBal - amount - feeExtraction.baseFeeWithoutVat
            if (abs(expectedBaseOnly - balanceAfter) <= 0.05) {
                return BalanceCheckOutcome(feeExtraction.baseFeeWithoutVat, null)
            }
        }

        return BalanceCheckOutcome(feeExtraction.totalFee, round2(balanceAfter - expectedWithTotalFee))
    }

    // ==================== Categories / Gov / Income / Expense ====================

    private data class GovtUtilityMatch(val serviceNote: String)

    private fun detectGovernmentOrUtility(nonFeeLower: String, nonFeeRaw: String): GovtUtilityMatch? {
        val hasGovtTrigger = govtTriggerWords.any { containsWholeWord(nonFeeLower, it) || nonFeeLower.contains(it) }
        val hasVehicleFine = vehiclePlateFineRegex.containsMatchIn(nonFeeRaw) &&
            (nonFeeLower.contains("fine") || nonFeeLower.contains("faini") || nonFeeLower.contains("traffic") || nonFeeLower.contains("polisi"))
        if (!hasGovtTrigger && !hasVehicleFine) return null

        val serviceNote = when {
            containsWholeWord(nonFeeLower, "luku") ||
                containsWholeWord(nonFeeLower, "tanesco") ||
                containsWholeWord(nonFeeLower, "meter") ||
                containsWholeWord(nonFeeLower, "umeme") -> "Electricity"
            containsWholeWord(nonFeeLower, "dawasa") ||
                containsWholeWord(nonFeeLower, "maji") -> "Water"
            containsWholeWord(nonFeeLower, "traffic") ||
                containsWholeWord(nonFeeLower, "faini") ||
                containsWholeWord(nonFeeLower, "polisi") ||
                hasVehicleFine -> "Traffic"
            containsWholeWord(nonFeeLower, "tra") ||
                containsWholeWord(nonFeeLower, "kodi") ||
                containsWholeWord(nonFeeLower, "leseni") -> "Tax and licences"
            else -> "Other government"
        }
        return GovtUtilityMatch(serviceNote)
    }

    private fun resolveUtilitiesOrGovernmentGroup(serviceNote: String, expenseGroups: List<String>): String {
        val targetHints = if (serviceNote == "Electricity" || serviceNote == "Water") {
            listOf("utilities", "utility", "home utilities", "bills", "government")
        } else {
            listOf("government", "taxes", "tax", "fines", "utilities", "home utilities", "bills")
        }
        for (hint in targetHints) {
            expenseGroups.firstOrNull { it.lowercase(Locale.ROOT).contains(hint) }?.let { return it }
        }
        return "Others"
    }

    private fun findMatchingIncomeSource(counterpartyName: String, text: String, config: SmsSensorConfig): String? {
        if (config.incomeSources.isEmpty()) return null
        val lowerCp = counterpartyName.lowercase(Locale.ROOT)
        val lowerText = text.lowercase(Locale.ROOT)
        return config.incomeSources.firstOrNull { src ->
            val s = src.trim().lowercase(Locale.ROOT)
            s.isNotBlank() && (lowerCp.contains(s) || containsWholeWord(lowerText, s))
        }
    }

    private fun resolveIncomeGroupFromMeaning(name: String, nonFeeLower: String, catalog: SmsCategoryCatalog?): String? {
        val incomeGroups = catalog?.incomeGroups?.keys?.toList() ?: defaultIncomeCatalogGroups()
        val combined = "${name.lowercase(Locale.ROOT)} $nonFeeLower"
        return when {
            containsAnyWholeWord(combined, listOf("salary", "mshahara", "payroll", "wage")) ->
                incomeGroups.firstOrNull { it.contains("salary", true) }
            containsAnyWholeWord(combined, listOf("bonus", "posho", "allowance", "commission")) ->
                incomeGroups.firstOrNull { it.contains("bonus", true) }
            containsAnyWholeWord(combined, listOf("dividend", "interest", "rental", "rent")) ->
                incomeGroups.firstOrNull { it.contains("other income", true) || it.contains("invest", true) }
            else -> null
        }
    }

    private fun lookupMerchantMemory(counterpartyName: String, memory: Map<String, String>): String? {
        if (counterpartyName.isBlank() || memory.isEmpty()) return null
        val norm = normalizeMerchantKey(counterpartyName)
        memory[norm]?.let { return it }
        return memory.entries.firstOrNull { (k, _) ->
            val nk = normalizeMerchantKey(k)
            nk.isNotBlank() && (norm == nk || (nk.length >= 4 && norm.contains(nk)))
        }?.value
    }

    private fun resolveExpenseGroupFromMeaning(
        payeeName: String,
        nonFeeLowerText: String,
        expenseGroups: List<String>
    ): String? {
        val lowerPayee = payeeName.lowercase(Locale.ROOT)
        // Check payee name first (whole-word only!), then fallback to non-fee text for specific merchant words
        fun matchesClue(clues: List<String>): Boolean {
            return clues.any { containsWholeWord(lowerPayee, it) }
        }

        val targetHints = when {
            matchesClue(foodGroceriesClues) -> listOf("food", "grocer", "beverage", "dining")
            matchesClue(eatingOutClues) -> listOf("eating out", "restaurant", "dining", "food", "beverage")
            matchesClue(carWashClues) -> listOf("car", "auto", "transport", "vehicle")
            matchesClue(fuelTransportClues) -> listOf("fuel", "transport", "auto")
            matchesClue(airtimeDataClues) -> listOf("airtime", "data", "internet", "mobile", "utilities", "home utilities")
            matchesClue(healthClues) -> listOf("health", "medical", "pharmacy", "personal care")
            else -> null
        }

        if (targetHints != null) {
            for (hint in targetHints) {
                expenseGroups.firstOrNull { it.lowercase(Locale.ROOT).contains(hint) }?.let { return it }
            }
        }
        return null
    }

    private fun containsAnyWholeWord(lowerText: String, words: List<String>): Boolean {
        return words.any { containsWholeWord(lowerText, it) }
    }

    private fun resolveExistingGroup(requested: String?, availableGroups: List<String>, fallback: String): String {
        if (requested.isNullOrBlank()) return fallback
        availableGroups.firstOrNull { it.equals(requested.trim(), ignoreCase = true) }?.let { return it }
        return fallback
    }

    private fun defaultExpenseCatalogGroups(): List<String> = CategoryRegistry.expenseCategories.keys.toList()
    private fun defaultIncomeCatalogGroups(): List<String> = CategoryRegistry.incomeCategories.keys.toList()

    private fun buildCleanTitle(
        type: String,
        counterpartyName: String,
        counterpartyNumber: String,
        provider: String,
        note: String,
        senderAddress: String
    ): String {
        if (type == "TRANSFER") {
            return when {
                note.isNotBlank() && counterpartyName.isNotBlank() -> "$note: $counterpartyName"
                note.isNotBlank() -> note
                counterpartyName.isNotBlank() -> "Transfer: $counterpartyName"
                counterpartyNumber.isNotBlank() -> "Transfer: $counterpartyNumber"
                else -> "Own Account Transfer"
            }
        }
        if (note in listOf("Electricity", "Water", "Traffic", "Tax and licences", "Other government")) {
            return if (counterpartyName.isNotBlank()) "$note ($counterpartyName)" else note
        }
        val label = counterpartyName.ifBlank { counterpartyNumber }
        if (label.isNotBlank()) {
            return if (type == "INCOME") "From: $label" else "To: $label"
        }
        val src = provider.ifBlank { senderAddress }
        return if (type == "INCOME") "Received via $src" else "Paid via $src"
    }

    fun normalizeMerchantKey(raw: String): String {
        return raw.lowercase(Locale.ROOT)
            .replace(Regex("""^(?:to:|from:|lipa\s+)"""), "")
            .replace(Regex("""[^a-z0-9\s]"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
    }

    // ==================== Loan, LUKU, Expense Classification & Tariff Helpers ====================

    private data class LoanDetails(
        val principalAmount: Double,
        val chargeAmount: Double,
        val repaymentDueAmount: Double,
        val note: String
    )

    private fun extractLoanMainAmountAndCurrency(cleaned: String, fullText: String, fallbackCurrency: String): Pair<Double, String> {
        // When message specifies a paid-in / received amount distinct from principal (e.g. "M-Pesa loan 54,000, 43,740 paid in"),
        // wallet balance rises by the paid-in amount (43,740)!
        val paidInMatcher = Pattern.compile(
            """(?i)(?:([0-9][0-9,]*(?:\.[0-9]{1,2})?)\s*(?:(?:TZS|TSH)\s*)?(?:paid\s+in|credited\s+to\s+account)|(?:paid\s+in|umewekewa|umepokea\s+kiasi\s+cha)\s*(?:(?:TZS|TSH)\s*)?([0-9][0-9,]*(?:\.[0-9]{1,2})?))"""
        ).matcher(fullText)
        if (paidInMatcher.find()) {
            val rawAmt = paidInMatcher.group(1) ?: paidInMatcher.group(2)
            val paidIn = rawAmt?.replace(",", "")?.toDoubleOrNull() ?: 0.0
            if (paidIn > 0.0) return paidIn to fallbackCurrency
        }
        return extractMainAmountAndCurrency(cleaned, fullText, fallbackCurrency)
    }

    private fun extractLoanDetails(text: String, amountReceived: Double): LoanDetails {
        val lower = text.lowercase(Locale.ROOT)
        // Extract borrowed principal ("loan 54,000", "mkopo wa 18,400", "Mkopo Umetolewa 18,400", "Songesha 2,935")
        val principalMatcher = Pattern.compile(
            """(?i)\b(?:loan|mkopo(?:\s+wako|\s+wa|\s+umetolewa)?|songesha|nyongeza(?:\s+ya\s+songesha)?)\s*(?:wa|of|:)?\s*(?:(?:TZS|TSH)\s*)?([0-9][0-9,]*(?:\.[0-9]{1,2})?)"""
        ).matcher(text)
        val principal = if (principalMatcher.find()) {
            principalMatcher.group(1)?.replace(",", "")?.toDoubleOrNull() ?: amountReceived
        } else {
            amountReceived
        }

        // Extract repayment due ("repay 21,344", "kulipa 21,344", "repayment 21,344", "kiasi cha kulipa 21,344")
        val repayMatcher = Pattern.compile(
            """(?i)\b(?:repay(?:ment(?:\s+due)?)?|kulipa|kiasi\s+cha\s+kulipa|jumla\s+ya\s+kulipa)\s*(?:ni|:)?\s*(?:(?:TZS|TSH)\s*)?([0-9][0-9,]*(?:\.[0-9]{1,2})?)"""
        ).matcher(text)
        val repayDue = if (repayMatcher.find()) {
            repayMatcher.group(1)?.replace(",", "")?.toDoubleOrNull() ?: 0.0
        } else 0.0

        // Explicit Songesha / loan fees read directly from message (NEVER apply a fixed percentage!)
        val appFeeMatcher = Pattern.compile(
            """(?i)\b(?:application\s+fee|ada\s+ya\s+maombi)\s*(?:is|ni|:)?\s*(?:(?:TZS|TSH)\s*)?([0-9][0-9,]*(?:\.[0-9]{1,2})?)"""
        ).matcher(text)
        val appFee = if (appFeeMatcher.find()) appFeeMatcher.group(1)?.replace(",", "")?.toDoubleOrNull() else null

        val dailyFeeMatcher = Pattern.compile(
            """(?i)\b(?:loan\s+fee|ada\s+ya\s+mkopo|daily\s+fee)\s*(?:is|ni|:)?\s*(?:(?:TZS|TSH)\s*)?([0-9][0-9,]*(?:\.[0-9]{1,2})?)\s*(?:per\s+day|/\s*day|kwa\s+siku)?"""
        ).matcher(text)
        val dailyFee = if (dailyFeeMatcher.find()) dailyFeeMatcher.group(1)?.replace(",", "")?.toDoubleOrNull() else null

        val dueDateMatcher = Pattern.compile(
            """(?i)\b(?:due|tarehe\s+ya\s+mwisho|kabla\s+ya)\s*(?:on|:)?\s*(\d{1,2}[/-]\d{1,2}[/-]\d{2,4})"""
        ).matcher(text)
        val dueDate = if (dueDateMatcher.find()) dueDateMatcher.group(1)?.trim() else null

        // Exact Page 9 Loan charge formula:
        // When less is paid in than borrowed: charge = loan - amount received.
        // Otherwise (when repayment due is stated): charge = repayment due - amount received.
        val charge = when {
            principal > amountReceived + 0.01 -> round2(principal - amountReceived)
            repayDue > amountReceived + 0.01 -> round2(repayDue - amountReceived)
            else -> 0.0
        }

        val noteParts = mutableListOf<String>()
        noteParts.add(if (lower.contains("songesha")) "Songesha loan (excluded from earnings)" else "Loan received (excluded from earnings)")
        if (principal > amountReceived + 0.01) {
            noteParts.add("Loan ${formatPlainNum(principal)}, paid in ${formatPlainNum(amountReceived)}, charge ${formatPlainNum(charge)}")
        }
        if (dueDate != null) noteParts.add("due $dueDate")
        if (repayDue > 0.0) noteParts.add("repay ${formatPlainNum(repayDue)}")
        if (charge > 0.0 && principal <= amountReceived + 0.01) noteParts.add("charge ${formatPlainNum(charge)}")
        if (appFee != null) noteParts.add("application fee ${formatPlainNum(appFee)}")
        if (dailyFee != null) noteParts.add("loan fee ${formatPlainNum(dailyFee)} per day")

        return LoanDetails(
            principalAmount = principal,
            chargeAmount = charge,
            repaymentDueAmount = repayDue,
            note = noteParts.joinToString("; ")
        )
    }

    private fun extractRemainingDebt(text: String): Double? {
        val m = Pattern.compile(
            """(?i)\bsalio\s+la\s+deni\s*(?:lako)?\s*(?:ni|:)?\s*(?:(?:TZS|TSH)\s*)?([0-9][0-9,]*(?:\.[0-9]{1,2})?)"""
        ).matcher(text)
        return if (m.find()) m.group(1)?.replace(",", "")?.toDoubleOrNull() else null
    }

    /**
     * LUKU formula (Page 9):
     * total = cost + VAT (18% of cost) + EWURA (1%) + REA (3%), so cost = total / 1.22.
     * Records the total once and puts units, token, and breakdown in the note.
     */
    private fun buildLukuNote(text: String, totalAmount: Double): String {
        val cost = round2(totalAmount / 1.22)
        val vat = round2(cost * 0.18)
        val ewura = round2(cost * 0.01)
        val rea = round2(cost * 0.03)
        val units = kwhRegex.find(text)?.groupValues?.getOrNull(1)
        val token = lukuTokenRegex.find(text)?.groupValues?.getOrNull(1)?.trim()
        val meter = lukuMeterRegex.find(text)?.groupValues?.getOrNull(1)?.trim()

        val parts = mutableListOf("Electricity")
        if (!units.isNullOrBlank()) parts.add("$units KWH")
        if (!token.isNullOrBlank()) parts.add("Token: $token")
        if (!meter.isNullOrBlank()) parts.add("Meter: $meter")
        parts.add(
            "Cost ${String.format(Locale.US, "%.2f", cost)} + VAT ${String.format(Locale.US, "%.2f", vat)} + " +
                "EWURA ${String.format(Locale.US, "%.2f", ewura)} + REA ${String.format(Locale.US, "%.2f", rea)}"
        )
        return parts.joinToString(" · ")
    }

    private fun resolveLoanIncomeCategory(incomeGroups: List<String>): String {
        incomeGroups.firstOrNull { it.equals("Loan", ignoreCase = true) || it.equals("Mkopo", ignoreCase = true) }?.let { return it }
        incomeGroups.firstOrNull { it.contains("loan", ignoreCase = true) || it.contains("mkopo", ignoreCase = true) }?.let { return it }
        return "Loan"
    }

    private fun resolveDebtRepaymentCategory(expenseGroups: List<String>): String {
        expenseGroups.firstOrNull { it.equals("Debt Repayment", ignoreCase = true) || it.equals("Malipo ya Madeni", ignoreCase = true) }?.let { return it }
        expenseGroups.firstOrNull { it.contains("debt", ignoreCase = true) || it.contains("deni", ignoreCase = true) }?.let { return it }
        return "Others"
    }

    private fun resolveAirtimeInternetCategory(expenseGroups: List<String>): String {
        val hints = listOf("airtime", "internet", "vocha", "intaneti", "mobile", "utilities")
        for (h in hints) {
            expenseGroups.firstOrNull { it.lowercase(Locale.ROOT).contains(h) }?.let { return it }
        }
        return "Others"
    }

    private fun resolveConfiguredExpenseClassification(
        key: SmsExpenseClassificationKey,
        config: SmsSensorConfig,
        categoryCatalog: SmsCategoryCatalog?
    ): Pair<String, String>? {
        val configured = config.expenseClassifications[key.id] ?: return null
        val available = categoryCatalog?.expenseGroups?.keys?.toList() ?: defaultExpenseCatalogGroups()
        val matchedCat = available.firstOrNull { it.equals(configured.category.trim(), ignoreCase = true) } ?: return null
        return matchedCat to configured.subcategory.trim()
    }

    private fun resolveConfiguredOrDefaultExpense(
        key: SmsExpenseClassificationKey,
        config: SmsSensorConfig,
        categoryCatalog: SmsCategoryCatalog?,
        fallbackResolver: () -> Pair<String, String>
    ): Pair<String, String> {
        resolveConfiguredExpenseClassification(key, config, categoryCatalog)?.let { return it }
        return fallbackResolver()
    }

    private fun estimateFeeFromTariffs(
        schedules: List<TariffSchedule>,
        fromOwnAccount: SmsOwnAccount?,
        toOwnAccount: SmsOwnAccount?,
        isWithdrawal: Boolean,
        amount: Double
    ): TariffMatchResult? {
        if (schedules.isEmpty() || fromOwnAccount == null || amount <= 0.0) return null
        val dummyFrom = com.example.data.local.AccountEntity(
            id = fromOwnAccount.id,
            name = fromOwnAccount.name,
            type = fromOwnAccount.type,
            group = fromOwnAccount.group,
            currency = fromOwnAccount.currency,
            sourceId = fromOwnAccount.sourceId
        )
        val dummyTo = toOwnAccount?.let {
            com.example.data.local.AccountEntity(
                id = it.id,
                name = it.name,
                type = it.type,
                group = it.group,
                currency = it.currency,
                sourceId = it.sourceId
            )
        }
        val inferredRail = when {
            isWithdrawal && dummyFrom.type.equals("BANK", ignoreCase = true) -> TransferRail.CRDB_TO_CASH_ATM
            isWithdrawal -> TransferRail.VODACOM_TO_CASH
            else -> null
        }
        return TransferTariffMatcher.findBestTariffMatch(
            schedules = schedules,
            fromAccount = dummyFrom,
            toAccount = dummyTo,
            amount = amount,
            explicitRail = inferredRail
        )
    }

    private fun formatPlainNum(v: Double): String =
        if (v % 1.0 == 0.0) String.format(Locale.US, "%,.0f", v) else String.format(Locale.US, "%,.2f", v)

    private fun round2(v: Double): Double = kotlin.math.round(v * 100.0) / 100.0
}
