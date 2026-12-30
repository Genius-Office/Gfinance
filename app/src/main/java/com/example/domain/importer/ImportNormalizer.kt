package com.example.domain.importer

import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Normalization, fuzzy matching, currency aliasing, date ambiguity detection,
 * and number parsing utilities for the Intelligent Financial Import System.
 */
object ImportNormalizer {

    private val threadLocalDateFormats: ThreadLocal<MutableMap<String, SimpleDateFormat>> =
        object : ThreadLocal<MutableMap<String, SimpleDateFormat>>() {
            override fun initialValue(): MutableMap<String, SimpleDateFormat> = HashMap()
        }

    private fun getDateFormatter(pattern: String): SimpleDateFormat {
        val map = threadLocalDateFormats.get()!!
        return map.getOrPut(pattern) {
            SimpleDateFormat(pattern, Locale.US).apply { isLenient = false }
        }
    }

    private val CURRENCY_ALIASES = mapOf(
        "TSH" to "TZS",
        "TSH_TSH" to "TZS",
        "TSHS" to "TZS",
        "TZSH" to "TZS",
        "/=" to "TZS",
        "TZS_TZS" to "TZS",
        "KSH" to "KES",
        "KSHS" to "KES",
        "KES_KES" to "KES",
        "USH" to "UGX",
        "UGX_UGX" to "UGX",
        "$" to "USD",
        "US$" to "USD",
        "USD_USD" to "USD",
        "€" to "EUR",
        "EUR_EUR" to "EUR",
        "£" to "GBP",
        "GBP_GBP" to "GBP",
        "RWF_RWF" to "RWF",
        "ZAR_ZAR" to "ZAR"
    )

    private val KNOWN_CURRENCIES = setOf(
        "TZS", "USD", "EUR", "GBP", "KES", "UGX", "RWF", "ZAR", "NGN", "GHS",
        "INR", "CAD", "AUD", "JPY", "CNY", "AED", "SAR", "CHF", "BIF", "MWK", "ZMW"
    )

    fun normalizeCurrency(raw: String?, fallback: String = "TZS"): String {
        val cleaned = raw?.trim()?.uppercase(Locale.ROOT).orEmpty()
        if (cleaned.isBlank()) return fallback
        CURRENCY_ALIASES[cleaned]?.let { return it }
        // Handle Money Manager composite uids like "USD_USD" or "TSH_TZS"
        if (cleaned.contains("_")) {
            val prefix = cleaned.substringBefore("_")
            CURRENCY_ALIASES[prefix]?.let { return it }
            if (prefix.length == 3 && prefix.all { it.isLetter() }) return prefix
        }
        val lettersOnly = cleaned.replace(Regex("[^A-Z]"), "")
        CURRENCY_ALIASES[lettersOnly]?.let { return it }
        if (lettersOnly.length == 3 && lettersOnly in KNOWN_CURRENCIES) return lettersOnly
        return if (cleaned.length == 3 && cleaned.all { it.isLetter() }) cleaned else fallback
    }

    /**
     * Cleans display text by trimming leading/trailing spaces and collapsing duplicate spaces,
     * while preserving meaningful user labels and punctuation.
     */
    fun cleanDisplayName(raw: String?): String {
        if (raw.isNullOrBlank()) return ""
        return raw.trim().replace(Regex("\\s+"), " ")
    }

    /**
     * Produces a strict canonical key for grouping identical names in an imported file
     * (case-insensitive, collapsed whitespace, stripped trailing dot).
     */
    fun canonicalKey(raw: String?): String {
        val clean = cleanDisplayName(raw).lowercase(Locale.ROOT)
        return clean.trimEnd('.')
    }

    /**
     * Produces a softened comparison key for fuzzy candidate matching:
     * strips decorative symbols (e.g., π, emojis, punctuation) and normalizes `&` / `and`.
     */
    fun fuzzyComparisonKey(raw: String?): String {
        if (raw.isNullOrBlank()) return ""
        return raw.trim()
            .lowercase(Locale.ROOT)
            .replace("&", " and ")
            .replace("π", "")
            .replace(Regex("[^\\p{L}\\p{N}\\s]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    /**
     * Scores name similarity in 0..100 for candidate reconciliation suggestions.
     */
    fun nameSimilarityScore(source: String, target: String): Pair<Int, String> {
        val cleanSrc = cleanDisplayName(source)
        val cleanTgt = cleanDisplayName(target)
        if (cleanSrc.isBlank() || cleanTgt.isBlank()) return 0 to ""

        if (cleanSrc.equals(cleanTgt, ignoreCase = true)) {
            return 100 to "Exact name match"
        }
        if (canonicalKey(cleanSrc) == canonicalKey(cleanTgt)) {
            return 96 to "Exact match (ignoring punctuation/spacing)"
        }
        val fuzzySrc = fuzzyComparisonKey(cleanSrc)
        val fuzzyTgt = fuzzyComparisonKey(cleanTgt)
        if (fuzzySrc.isNotBlank() && fuzzySrc == fuzzyTgt) {
            return 92 to "Matched after normalizing symbols"
        }

        // Token overlap (Jaccard)
        val srcTokens = fuzzySrc.split(" ").filter { it.length > 1 }.toSet()
        val tgtTokens = fuzzyTgt.split(" ").filter { it.length > 1 }.toSet()
        if (srcTokens.isNotEmpty() && tgtTokens.isNotEmpty()) {
            val intersection = srcTokens.intersect(tgtTokens).size
            val union = srcTokens.union(tgtTokens).size
            val jaccard = intersection.toDouble() / union.toDouble()
            if (jaccard >= 0.75) {
                return (80 + (jaccard * 10).toInt()).coerceAtMost(90) to "Strong word match"
            }
            if (fuzzySrc.length >= 4 && fuzzyTgt.length >= 4 &&
                (fuzzySrc.contains(fuzzyTgt) || fuzzyTgt.contains(fuzzySrc))
            ) {
                return 74 to "Partial name match"
            }
            if (jaccard >= 0.45) {
                return (62 + (jaccard * 20).toInt()).coerceAtMost(78) to "Related name match"
            }
        }

        // Edit distance fallback for minor typos (e.g. "Archievements" vs "Achievements")
        val maxLen = max(fuzzySrc.length, fuzzyTgt.length)
        if (maxLen >= 4) {
            val dist = levenshtein(fuzzySrc, fuzzyTgt)
            val ratio = 1.0 - dist.toDouble() / maxLen.toDouble()
            if (ratio >= 0.78) {
                return (ratio * 90).toInt().coerceIn(65, 86) to "Close spelling match"
            }
        }

        return 0 to ""
    }

    private fun levenshtein(a: String, b: String): Int {
        if (a == b) return 0
        if (a.isEmpty()) return b.length
        if (b.isEmpty()) return a.length
        var prev = IntArray(b.length + 1) { it }
        var curr = IntArray(b.length + 1)
        for (i in 1..a.length) {
            curr[0] = i
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                curr[j] = min(min(curr[j - 1] + 1, prev[j] + 1), prev[j - 1] + cost)
            }
            val tmp = prev
            prev = curr
            curr = tmp
        }
        return prev[b.length]
    }

    /**
     * Infers GFinance account type and group from an account name and optional source group hint.
     */
    fun inferAccountClassification(accountName: String, groupHint: String = ""): Pair<String, String> {
        val combined = "$accountName $groupHint".lowercase(Locale.ROOT)
        return when {
            combined.contains("cash") || combined.contains("pocket") || combined.contains("petty") ->
                "CASH" to "Cash"
            combined.contains("m-pesa") || combined.contains("mpesa") ||
                combined.contains("airtel") || combined.contains("tigo") ||
                combined.contains("halopesa") || combined.contains("halo pesa") ||
                combined.contains("mixx") || combined.contains("yas") ||
                combined.contains("lipa") || combined.contains("mobile") ||
                combined.contains("network") ->
                "CHECKING" to "Mobile Money"
            combined.contains("inv.") || combined.contains("invest") ||
                combined.contains("stock") || combined.contains("dse") ||
                combined.contains("crypto") || combined.contains("utt") ||
                combined.contains("amani") || combined.contains("ujamaa") ||
                combined.contains("bond") ->
                "INVESTMENT" to "Investments"
            combined.contains("sav") || combined.contains("malengo") ||
                combined.contains("kibubu") || combined.contains("god") ||
                combined.contains("m-pawa") || combined.contains("mpawa") ||
                combined.contains("mgodi") || combined.contains("bonus") ||
                combined.contains("emergency") || combined.contains("vault") ->
                "SAVINGS" to "Savings"
            combined.contains("credit") || combined.contains("loan") ->
                "CREDIT" to "Banks"
            else -> "CHECKING" to "Banks"
        }
    }

    /**
     * Parses localized currency/amount strings cleanly, handling US (1,234.56) and EU (1.234,56) formats,
     * currency symbols, parentheses for negatives `(120.00)`, and whitespace.
     */
    fun parseAmount(raw: String?): Double? {
        if (raw.isNullOrBlank()) return null
        var s = raw.trim()
        val isParenthesizedNeg = s.startsWith("(") && s.endsWith(")")
        if (isParenthesizedNeg) {
            s = s.substring(1, s.length - 1).trim()
        }
        // Strip currency text & whitespace while keeping digits, signs, dots, commas
        s = s.replace(Regex("[^0-9.,\\-+]"), "")
        if (s.isBlank() || s == "-" || s == "+" || s == ".") return null

        val lastDot = s.lastIndexOf('.')
        val lastComma = s.lastIndexOf(',')

        val normalized = when {
            lastDot >= 0 && lastComma >= 0 -> {
                if (lastComma > lastDot) {
                    // European: 1.234,56
                    s.replace(".", "").replace(",", ".")
                } else {
                    // US: 1,234.56
                    s.replace(",", "")
                }
            }
            lastComma >= 0 -> {
                val digitsAfter = s.length - lastComma - 1
                val commaCount = s.count { it == ',' }
                if (commaCount == 1 && digitsAfter in 1..2) {
                    // Likely European decimal: 120,50
                    s.replace(",", ".")
                } else {
                    // Thousands separator: 25,000 or 1,000,000
                    s.replace(",", "")
                }
            }
            else -> s
        }

        val parsed = normalized.toDoubleOrNull() ?: return null
        if (parsed.isNaN() || parsed.isInfinite()) return null
        return if (isParenthesizedNeg) -abs(parsed) else parsed
    }

    /**
     * Inspects sample date strings to detect whether day/month order is unambiguous (DMY/MDY)
     * or genuinely ambiguous (all first & second tokens <= 12).
     */
    fun detectDateOrder(sampleDates: List<String>): Pair<DateOrderPreference, Boolean> {
        var sawFirstGt12 = false
        var sawSecondGt12 = false
        var slashOrDashCount = 0
        var isoCount = 0

        val slashRegex = Regex("""^(\d{1,2})[/\-.](\d{1,2})[/\-.](\d{2,4})(?:\s+.*)?$""")
        val isoRegex = Regex("""^(\d{4})[/\-.](\d{1,2})[/\-.](\d{1,2})(?:[T\s].*)?$""")

        for (raw in sampleDates) {
            val s = raw.trim()
            if (s.isBlank()) continue
            if (s.toDoubleOrNull() != null) continue // Epoch millis or Excel serial -> unambiguous
            if (isoRegex.matches(s)) {
                isoCount++
                continue
            }
            val m = slashRegex.matchEntire(s) ?: continue
            slashOrDashCount++
            val p1 = m.groupValues[1].toIntOrNull() ?: continue
            val p2 = m.groupValues[2].toIntOrNull() ?: continue
            if (p1 > 12) sawFirstGt12 = true
            if (p2 > 12) sawSecondGt12 = true
        }

        return when {
            isoCount > 0 && slashOrDashCount == 0 -> DateOrderPreference.YMD to false
            sawFirstGt12 && !sawSecondGt12 -> DateOrderPreference.DMY to false
            sawSecondGt12 && !sawFirstGt12 -> DateOrderPreference.MDY to false
            slashOrDashCount > 0 -> DateOrderPreference.DMY to true // Ambiguous: ask user to confirm!
            else -> DateOrderPreference.AUTO to false
        }
    }

    /**
     * Parses Excel serial dates, Unix epoch timestamps (seconds or millis), ISO dates,
     * and slash/dash dates using the selected [DateOrderPreference].
     */
    fun parseFlexibleDate(
        raw: String?,
        dateOrder: DateOrderPreference = DateOrderPreference.AUTO,
        isDate1904: Boolean = false
    ): Long? {
        val clean = raw?.trim().orEmpty()
        if (clean.isBlank()) return null

        // 1. Numeric epoch millis/seconds or Excel serial date
        val numeric = clean.toDoubleOrNull()
        if (numeric != null && !numeric.isNaN() && !numeric.isInfinite()) {
            val longVal = numeric.toLong()
            if (longVal >= 1_000_000_000_000L && longVal <= 4_102_444_800_000L) {
                // Unix epoch milliseconds (2001 .. 2100)
                return longVal
            }
            if (longVal >= 946_684_800L && longVal <= 4_102_444_800L) {
                // Unix epoch seconds (2000 .. 2100)
                return longVal * 1000L
            }
            if (numeric in 20_000.0..70_000.0) {
                // Excel serial day (1900 epoch: 25569 = 1970-01-01; 1904 epoch: 24107 = 1970-01-01)
                val baseOffset = if (isDate1904) 24107.0 else 25569.0
                val utcMillis = ((numeric - baseOffset) * 86_400_000.0).toLong()
                // Convert Excel's timezone-less serial date to equivalent local wall-clock millis
                val tzOffset = TimeZone.getDefault().getOffset(utcMillis)
                return utcMillis - tzOffset
            }
        }

        // 2. ISO-8601 and standard patterns
        val dmyPatterns = listOf(
            "dd/MM/yyyy HH:mm:ss",
            "dd/MM/yyyy HH:mm",
            "dd/MM/yyyy",
            "dd-MM-yyyy HH:mm:ss",
            "dd-MM-yyyy HH:mm",
            "dd-MM-yyyy",
            "dd.MM.yyyy HH:mm:ss",
            "dd.MM.yyyy"
        )
        val mdyPatterns = listOf(
            "MM/dd/yyyy HH:mm:ss",
            "MM/dd/yyyy HH:mm",
            "MM/dd/yyyy",
            "MM-dd-yyyy HH:mm:ss",
            "MM-dd-yyyy"
        )
        val ymdPatterns = listOf(
            "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
            "yyyy-MM-dd'T'HH:mm:ss'Z'",
            "yyyy-MM-dd'T'HH:mm:ss",
            "yyyy-MM-dd HH:mm:ss",
            "yyyy-MM-dd HH:mm",
            "yyyy-MM-dd",
            "yyyy/MM/dd HH:mm:ss",
            "yyyy/MM/dd HH:mm",
            "yyyy/MM/dd"
        )
        val textPatterns = listOf(
            "dd MMM yyyy HH:mm",
            "dd MMM yyyy",
            "MMM dd, yyyy",
            "MMMM dd, yyyy",
            "dd-MMM-yyyy"
        )

        val orderedPatterns = when (dateOrder) {
            DateOrderPreference.MDY -> ymdPatterns + mdyPatterns + dmyPatterns + textPatterns
            DateOrderPreference.YMD -> ymdPatterns + dmyPatterns + mdyPatterns + textPatterns
            DateOrderPreference.DMY, DateOrderPreference.AUTO -> ymdPatterns + dmyPatterns + mdyPatterns + textPatterns
        }

        for (pattern in orderedPatterns) {
            try {
                val sdf = getDateFormatter(pattern)
                val parsed = sdf.parse(clean)
                if (parsed != null) {
                    val cal = Calendar.getInstance().apply { time = parsed }
                    val year = cal.get(Calendar.YEAR)
                    if (year in 1990..2100) {
                        return parsed.time
                    }
                }
            } catch (_: Exception) {
            }
        }
        return null
    }

    fun computeSha256(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return digest.joinToString("") { "%02x".format(it) }
    }

    fun normalizeTransactionType(rawType: String?, signedAmount: Double? = null): String {
        val t = rawType?.trim()?.lowercase(Locale.ROOT).orEmpty()
        return when {
            t == "transfer-out" || t == "transfer out" || t == "transfer-in" ||
                t == "transfer in" || t.contains("transfer") || t == "savings_transfer" -> "TRANSFER"
            t.contains("inc") || t == "credit" || t == "cr" || t == "deposit" || t == "inflow" -> "INCOME"
            t.contains("exp") || t == "debit" || t == "dr" || t == "withdrawal" || t == "outflow" || t == "investment" -> "EXPENSE"
            t.contains("adjust") || t.contains("compensat") -> "ADJUSTMENT"
            signedAmount != null && signedAmount < 0 -> "EXPENSE"
            else -> "EXPENSE"
        }
    }
}
