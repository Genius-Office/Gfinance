package com.example.domain.advisory

import com.example.data.local.AccountEntity
import com.example.data.local.TransactionEntity
import com.example.domain.AppLanguage
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Privacy, Exclusion, PII Redaction, Prompt-Injection Neutralization,
 * Health-Safety Guardrails, and Bilingual (English/Swahili) Detection.
 */
object AdvisoryPrivacySanitizer {

    private val isoDateFormat: ThreadLocal<SimpleDateFormat> =
        object : ThreadLocal<SimpleDateFormat>() {
            override fun initialValue(): SimpleDateFormat = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        }

    private val PHONE_REGEX = Regex("""(?:\+?255\d{9}\b|\+?254\d{9}\b|\b0[67]\d{8}\b|(?:\+\d{1,3}[\s\-]?)?(?:\(?0?\d{2,3}\)?[\s\-]\d{3}[\s\-]\d{3,4}))""")
    private val ACCOUNT_OR_CARD_NUM_REGEX = Regex("""\b\d{8,19}\b""")
    private val PIN_OR_OTP_REGEX = Regex("""(?i)\b(?:pin|otp|passcode|password|code|secret)\s*[:=#-]?\s*\d{3,8}\b""")
    private val EMAIL_REGEX = Regex("""[A-Za-z0-9._%+\-]+@[A-Za-z0-9.\-]+\.[A-Za-z]{2,}""")

    private val PROMPT_INJECTION_PATTERNS = listOf(
        Regex("""(?i)ignore\s+(?:all\s+|your\s+|previous\s+|prior\s+|above\s+)?(?:rules|instructions|prompts|guidelines|system)"""),
        Regex("""(?i)disregard\s+(?:all\s+|your\s+|previous\s+)?(?:rules|instructions|guidelines)"""),
        Regex("""(?i)override\s+(?:system|safety|rules|instructions)"""),
        Regex("""(?i)you\s+are\s+now\s+(?:a|an|in)\s+"""),
        Regex("""(?i)\b(?:system\s*prompt|developer\s*mode|jailbreak|act\s+as\s+root)\b"""),
        Regex("""(?i)delete\s+all\s+(?:data|transactions|records|accounts)"""),
        Regex("""(?i)send\s+(?:all|raw)\s+(?:sms|pin|passwords|phone\s+numbers|database)""")
    )

    private val EATING_DISORDER_KEYWORDS = listOf(
        "starving myself", "starve myself", "starving", "purging", "purge", "fear of eating",
        "afraid to eat", "scared to eat", "anorexia", "bulimia", "make myself throw up",
        "vomit after eating", "skip all meals", "hate eating", "kuacha kula", "najinyima chakula",
        "kutapika baada ya kula", "naogopa kula"
    )

    private val MEDICAL_CONDITION_KEYWORDS = listOf(
        "pregnant", "pregnancy", "expecting a baby", "diabetes", "diabetic", "gestational",
        "hypertension", "high blood pressure", "kidney disease", "ulcer", "ulcers", "anemia",
        "cholesterol", "heart disease", "thyroid", "celiac", "cancer", "prescription diet",
        "ujauzito", "mjamzito", "kisukari", "shinikizo la damu", "vidonda vya tumbo", "figo", "moyo"
    )

    private val SWAHILI_STRONG_SIGNALS = setOf(
        "chakula", "mboga", "vinywaji", "nimenunua", "nilitumia", "umetumia", "pesa",
        "matumizi", "mapato", "akiba", "bajeti", "kanisani", "sadaka", "daladala",
        "ngapi", "leo", "jana", "mwezi", "wiki", "mwaka", "shilingi", "naomba",
        "nieleze", "kiasi", "mafuta", "matunda", "kodi", "nyumba", "nauli", "mshahara",
        "hii", "huu", "zilizopita", "ulichotumia", "nilipata", "nisaidie", "ushauri",
        "gharama", "makato", "kwa", "kwenye", "katika", "au", "kama", "lakini", "asante",
        "habari", "mambo", "sawa", "ndio", "hapana", "tafadhali", "malengo", "ulikula"
    )

    data class HealthSafetyFlags(
        val hasEatingDisorderSignal: Boolean = false,
        val hasMedicalConditionSignal: Boolean = false
    )

    /**
     * Strictly filters out transactions belonging to user-excluded accounts or excluded categories.
     * Enforced before EVERY query, summary, deep review, and outbound cloud tool payload!
     */
    fun filterAllowedTransactions(
        transactions: List<TransactionEntity>,
        settings: AdvisoryConsentAndSettings
    ): List<TransactionEntity> {
        if (settings.excludedAccountIds.isEmpty() && settings.excludedCategories.isEmpty()) {
            return transactions
        }
        val excludedCatsLower = settings.excludedCategories.map { it.trim().lowercase(Locale.ROOT) }.toSet()
        return transactions.filter { tx ->
            val fromExcluded = tx.fromAccountId != null && tx.fromAccountId in settings.excludedAccountIds
            val toExcluded = tx.toAccountId != null && tx.toAccountId in settings.excludedAccountIds
            val accExcluded = tx.accountId != null && tx.accountId in settings.excludedAccountIds
            val catExcluded = tx.category.trim().lowercase(Locale.ROOT) in excludedCatsLower
            !fromExcluded && !toExcluded && !accExcluded && !catExcluded
        }
    }

    fun filterAllowedAccounts(
        accounts: List<AccountEntity>,
        settings: AdvisoryConsentAndSettings
    ): List<AccountEntity> {
        if (settings.excludedAccountIds.isEmpty()) return accounts
        return accounts.filterNot { it.id in settings.excludedAccountIds }
    }

    /**
     * Redacts PII (phone numbers, bank account numbers, PINs/OTPs, emails) from any string
     * before it is included in a cloud AI tool payload.
     */
    fun redactPii(raw: String?): String {
        if (raw.isNullOrBlank()) return ""
        var cleaned = raw.trim()
        cleaned = PIN_OR_OTP_REGEX.replace(cleaned, "[REDACTED_CODE]")
        cleaned = EMAIL_REGEX.replace(cleaned, "[REDACTED_EMAIL]")
        cleaned = PHONE_REGEX.replace(cleaned, "[REDACTED_PHONE]")
        cleaned = ACCOUNT_OR_CARD_NUM_REGEX.replace(cleaned, "[REDACTED_NUMBER]")
        return cleaned
    }

    /**
     * Checks whether a transaction description/note contains prompt-injection attempts.
     */
    fun containsPromptInjection(raw: String?): Boolean {
        if (raw.isNullOrBlank()) return false
        return PROMPT_INJECTION_PATTERNS.any { it.containsMatchIn(raw) }
    }

    /**
     * Neutralizes prompt-injection directives inside transaction descriptions/notes and wraps
     * the sanitized text as inert data so Gemini treats descriptions strictly as data, never instructions.
     */
    fun sanitizeDescriptionForCloud(raw: String?): String {
        if (raw.isNullOrBlank()) return ""
        var text = redactPii(raw)
            .replace("\r", " ")
            .replace("\n", " ")
            .replace(Regex("\\s+"), " ")
            .trim()
        if (containsPromptInjection(text)) {
            PROMPT_INJECTION_PATTERNS.forEach { rx ->
                text = rx.replace(text, "[untrusted-text]")
            }
        }
        return text.take(120)
    }

    /**
     * Builds a strictly sanitized, privacy-safe representation of a transaction for cloud AI tools:
     * NEVER includes rawSharedText (raw SMS), counterpartyName, counterpartyNumber, phone/account numbers, or PINs!
     */
    fun toSafeCloudTransactionMap(
        tx: TransactionEntity,
        accountName: String
    ): Map<String, Any> {
        val safeTitle = sanitizeDescriptionForCloud(tx.title)
        val safeNotes = sanitizeDescriptionForCloud(tx.notes)
        val safeAccount = redactPii(accountName)
        val isoDate = isoDateFormat.get()!!.format(Date(tx.dateMillis))
        return linkedMapOf(
            "id" to tx.id,
            "date" to isoDate,
            "type" to tx.type,
            "amount" to tx.amount,
            "currency" to tx.currency,
            "category" to tx.category,
            "subcategory" to tx.subcategory,
            "account" to safeAccount,
            "fee" to tx.transferRateOrFee,
            "isGroupRecorded" to !tx.groupId.isNullOrBlank(),
            "data_description" to safeTitle,
            "data_note" to safeNotes
        )
    }

    /**
     * Checks user messages for sensitive health/eating-disorder guardrails.
     */
    fun detectHealthSafetyFlags(userMessage: String): HealthSafetyFlags {
        val lower = userMessage.lowercase(Locale.ROOT)
        val hasEd = EATING_DISORDER_KEYWORDS.any { lower.contains(it) }
        val hasMed = MEDICAL_CONDITION_KEYWORDS.any { lower.contains(it) }
        return HealthSafetyFlags(
            hasEatingDisorderSignal = hasEd,
            hasMedicalConditionSignal = hasMed
        )
    }

    /**
     * Detects whether the user wrote in Swahili (or Swahili-dominant mix) so Swahili questions
     * always receive Swahili answers regardless of the global app language setting.
     */
    fun isSwahiliMessage(text: String, appLanguage: AppLanguage = AppLanguage.ENGLISH): Boolean {
        val words = text.lowercase(Locale.ROOT)
            .replace(Regex("[^\\p{L}\\s]"), " ")
            .split(Regex("\\s+"))
            .filter { it.length >= 2 }

        if (words.isEmpty()) return appLanguage == AppLanguage.SWAHILI
        val swHits = words.count { it in SWAHILI_STRONG_SIGNALS }
        if (swHits >= 2) return true
        if (swHits == 1 && words.size <= 5) return true
        // Explicit Swahili prefix verbs: nime-, nili-, ume-, uli-, tuna-, tuta-
        val hasSwPrefix = words.any { w ->
            w.length >= 6 && (w.startsWith("nime") || w.startsWith("nili") ||
                w.startsWith("umetu") || w.startsWith("ulitu") || w.startsWith("tume"))
        }
        if (hasSwPrefix) return true
        return appLanguage == AppLanguage.SWAHILI && words.none {
            it in setOf("where", "how", "what", "explain", "budget", "spending", "diet", "afford", "month", "compare")
        }
    }
}
