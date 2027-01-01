package com.example.domain

import com.example.data.local.TransactionEntity
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

enum class AnalyticsPeriodKind(val label: String, val shortLabel: String) {
    DAY("Day", "Day"),
    WEEK("Week", "Week"),
    MONTH("Month", "Month"),
    LAST_3_MONTHS("Last 3 months", "3 Months"),
    YEAR("Year", "Year"),
    CUSTOM("Custom", "Custom")
}

/**
 * Single shared time-period & filter state across all Analytics screens
 * (Visual Evaluator, Category Analytics, Sub-category drill-downs, Account Stats, and Account Detail).
 *
 * Guarantees:
 * - Period chosen in the evaluator stays active across every detail screen.
 * - Totals on any detail screen match the exact figure tapped.
 * - Changing the period inside a detail screen updates the shared state so going back shows the new period.
 * - Empty periods stay empty (never silently switch to another period).
 */
data class AnalyticsPeriodState(
    val kind: AnalyticsPeriodKind = AnalyticsPeriodKind.MONTH,
    val anchorMillis: Long = System.currentTimeMillis(),
    val customStartMillis: Long = defaultMonthStartMillis(),
    val customEndMillis: Long = defaultDayEndMillis(),
    val typeFilter: String? = null, // null = All, "INCOME", "EXPENSE"
    val accountFilterId: Long? = null
) {
    /**
     * Exact inclusive [startMillis, endMillis] bounds for the active period.
     */
    fun resolveBounds(): Pair<Long, Long> {
        val anchor = Calendar.getInstance().apply { timeInMillis = anchorMillis }
        return when (kind) {
            AnalyticsPeriodKind.DAY -> {
                val start = (anchor.clone() as Calendar).apply {
                    set(Calendar.HOUR_OF_DAY, 0)
                    set(Calendar.MINUTE, 0)
                    set(Calendar.SECOND, 0)
                    set(Calendar.MILLISECOND, 0)
                }
                val end = (anchor.clone() as Calendar).apply {
                    set(Calendar.HOUR_OF_DAY, 23)
                    set(Calendar.MINUTE, 59)
                    set(Calendar.SECOND, 59)
                    set(Calendar.MILLISECOND, 999)
                }
                start.timeInMillis to end.timeInMillis
            }
            AnalyticsPeriodKind.WEEK -> {
                val start = (anchor.clone() as Calendar).apply {
                    firstDayOfWeek = Calendar.MONDAY
                    set(Calendar.DAY_OF_WEEK, Calendar.MONDAY)
                    set(Calendar.HOUR_OF_DAY, 0)
                    set(Calendar.MINUTE, 0)
                    set(Calendar.SECOND, 0)
                    set(Calendar.MILLISECOND, 0)
                }
                val end = (start.clone() as Calendar).apply {
                    add(Calendar.DAY_OF_MONTH, 6)
                    set(Calendar.HOUR_OF_DAY, 23)
                    set(Calendar.MINUTE, 59)
                    set(Calendar.SECOND, 59)
                    set(Calendar.MILLISECOND, 999)
                }
                start.timeInMillis to end.timeInMillis
            }
            AnalyticsPeriodKind.MONTH -> {
                val start = (anchor.clone() as Calendar).apply {
                    set(Calendar.DAY_OF_MONTH, 1)
                    set(Calendar.HOUR_OF_DAY, 0)
                    set(Calendar.MINUTE, 0)
                    set(Calendar.SECOND, 0)
                    set(Calendar.MILLISECOND, 0)
                }
                val end = (anchor.clone() as Calendar).apply {
                    set(Calendar.DAY_OF_MONTH, getActualMaximum(Calendar.DAY_OF_MONTH))
                    set(Calendar.HOUR_OF_DAY, 23)
                    set(Calendar.MINUTE, 59)
                    set(Calendar.SECOND, 59)
                    set(Calendar.MILLISECOND, 999)
                }
                start.timeInMillis to end.timeInMillis
            }
            AnalyticsPeriodKind.LAST_3_MONTHS -> {
                // Exact 3-month window ending on anchor day, e.g. 2 Oct 2026 to 1 Jan 2027
                val start = (anchor.clone() as Calendar).apply {
                    add(Calendar.MONTH, -3)
                    add(Calendar.DAY_OF_MONTH, 1)
                    set(Calendar.HOUR_OF_DAY, 0)
                    set(Calendar.MINUTE, 0)
                    set(Calendar.SECOND, 0)
                    set(Calendar.MILLISECOND, 0)
                }
                val end = (anchor.clone() as Calendar).apply {
                    set(Calendar.HOUR_OF_DAY, 23)
                    set(Calendar.MINUTE, 59)
                    set(Calendar.SECOND, 59)
                    set(Calendar.MILLISECOND, 999)
                }
                start.timeInMillis to end.timeInMillis
            }
            AnalyticsPeriodKind.YEAR -> {
                val start = (anchor.clone() as Calendar).apply {
                    set(Calendar.MONTH, Calendar.JANUARY)
                    set(Calendar.DAY_OF_MONTH, 1)
                    set(Calendar.HOUR_OF_DAY, 0)
                    set(Calendar.MINUTE, 0)
                    set(Calendar.SECOND, 0)
                    set(Calendar.MILLISECOND, 0)
                }
                val end = (anchor.clone() as Calendar).apply {
                    set(Calendar.MONTH, Calendar.DECEMBER)
                    set(Calendar.DAY_OF_MONTH, 31)
                    set(Calendar.HOUR_OF_DAY, 23)
                    set(Calendar.MINUTE, 59)
                    set(Calendar.SECOND, 59)
                    set(Calendar.MILLISECOND, 999)
                }
                start.timeInMillis to end.timeInMillis
            }
            AnalyticsPeriodKind.CUSTOM -> {
                val minTs = minOf(customStartMillis, customEndMillis)
                val maxTs = maxOf(customStartMillis, customEndMillis)
                val start = Calendar.getInstance().apply {
                    timeInMillis = minTs
                    set(Calendar.HOUR_OF_DAY, 0)
                    set(Calendar.MINUTE, 0)
                    set(Calendar.SECOND, 0)
                    set(Calendar.MILLISECOND, 0)
                }
                val end = Calendar.getInstance().apply {
                    timeInMillis = maxTs
                    set(Calendar.HOUR_OF_DAY, 23)
                    set(Calendar.MINUTE, 59)
                    set(Calendar.SECOND, 59)
                    set(Calendar.MILLISECOND, 999)
                }
                start.timeInMillis to end.timeInMillis
            }
        }
    }

    /**
     * Compact title for top bars, e.g., "Mar 2026", "2 Oct 2026 - 1 Jan 2027", "2026".
     */
    fun compactLabel(): String {
        val (start, end) = resolveBounds()
        val dmy = SimpleDateFormat("d MMM yyyy", Locale.US)
        val monthYear = SimpleDateFormat("MMMM yyyy", Locale.US)
        val yearFmt = SimpleDateFormat("yyyy", Locale.US)
        return when (kind) {
            AnalyticsPeriodKind.DAY -> dmy.format(Date(start))
            AnalyticsPeriodKind.WEEK -> "${dmy.format(Date(start))} – ${dmy.format(Date(end))}"
            AnalyticsPeriodKind.MONTH -> monthYear.format(Date(start))
            AnalyticsPeriodKind.LAST_3_MONTHS -> "${dmy.format(Date(start))} to ${dmy.format(Date(end))}"
            AnalyticsPeriodKind.YEAR -> yearFmt.format(Date(start))
            AnalyticsPeriodKind.CUSTOM -> "${dmy.format(Date(start))} to ${dmy.format(Date(end))}"
        }
    }

    /**
     * Explicit detail-screen banner label, e.g. "Last 3 months: 2 Oct 2026 to 1 Jan 2027".
     */
    fun detailBannerLabel(): String {
        val (start, end) = resolveBounds()
        val dmy = SimpleDateFormat("d MMM yyyy", Locale.US)
        val monthYear = SimpleDateFormat("MMMM yyyy", Locale.US)
        val yearFmt = SimpleDateFormat("yyyy", Locale.US)
        return when (kind) {
            AnalyticsPeriodKind.DAY -> "Day: ${dmy.format(Date(start))}"
            AnalyticsPeriodKind.WEEK -> "Week: ${dmy.format(Date(start))} to ${dmy.format(Date(end))}"
            AnalyticsPeriodKind.MONTH -> "${monthYear.format(Date(start))}: ${dmy.format(Date(start))} to ${dmy.format(Date(end))}"
            AnalyticsPeriodKind.LAST_3_MONTHS -> "Last 3 months: ${dmy.format(Date(start))} to ${dmy.format(Date(end))}"
            AnalyticsPeriodKind.YEAR -> "Year ${yearFmt.format(Date(start))}: ${dmy.format(Date(start))} to ${dmy.format(Date(end))}"
            AnalyticsPeriodKind.CUSTOM -> "Custom: ${dmy.format(Date(start))} to ${dmy.format(Date(end))}"
        }
    }

    fun step(delta: Int): AnalyticsPeriodState {
        if (kind == AnalyticsPeriodKind.CUSTOM) {
            val (s, e) = resolveBounds()
            val spanDays = (((e - s) / 86_400_000L) + 1L).coerceAtLeast(1L)
            val shift = delta.toLong() * spanDays * 86_400_000L
            return copy(customStartMillis = s + shift, customEndMillis = e + shift)
        }
        val cal = Calendar.getInstance().apply { timeInMillis = anchorMillis }
        when (kind) {
            AnalyticsPeriodKind.DAY -> cal.add(Calendar.DAY_OF_MONTH, delta)
            AnalyticsPeriodKind.WEEK -> cal.add(Calendar.WEEK_OF_YEAR, delta)
            AnalyticsPeriodKind.MONTH -> cal.add(Calendar.MONTH, delta)
            AnalyticsPeriodKind.LAST_3_MONTHS -> cal.add(Calendar.MONTH, delta * 3)
            AnalyticsPeriodKind.YEAR -> cal.add(Calendar.YEAR, delta)
            AnalyticsPeriodKind.CUSTOM -> {}
        }
        return copy(anchorMillis = cal.timeInMillis)
    }

    fun filterTransactions(
        transactions: List<TransactionEntity>,
        overrideAccountId: Long? = null,
        overrideTypeFilter: String? = null
    ): List<TransactionEntity> {
        val (start, end) = resolveBounds()
        val effectiveAccountId = overrideAccountId ?: accountFilterId
        val effectiveType = overrideTypeFilter ?: typeFilter
        return transactions.filter { tx ->
            if (tx.dateMillis !in start..end) return@filter false
            if (effectiveAccountId != null) {
                val linked = tx.fromAccountId == effectiveAccountId ||
                    tx.toAccountId == effectiveAccountId ||
                    (tx.fromAccountId == null && tx.toAccountId == null && tx.accountId == effectiveAccountId)
                if (!linked) return@filter false
            }
            if (!effectiveType.isNullOrBlank()) {
                val txType = tx.type.trim().uppercase(Locale.ROOT)
                when (effectiveType.trim().uppercase(Locale.ROOT)) {
                    "INCOME" -> if (txType != "INCOME") return@filter false
                    "EXPENSE" -> if (txType == "INCOME" || txType == "TRANSFER") return@filter false
                }
            }
            true
        }
    }

    companion object {
        private fun defaultMonthStartMillis(): Long = Calendar.getInstance().apply {
            set(Calendar.DAY_OF_MONTH, 1)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        private fun defaultDayEndMillis(): Long = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 23)
            set(Calendar.MINUTE, 59)
            set(Calendar.SECOND, 59)
            set(Calendar.MILLISECOND, 999)
        }.timeInMillis

        fun forExactMonth(year: Int, monthZeroBased: Int, base: AnalyticsPeriodState = AnalyticsPeriodState()): AnalyticsPeriodState {
            val cal = Calendar.getInstance().apply {
                set(Calendar.YEAR, year)
                set(Calendar.MONTH, monthZeroBased)
                set(Calendar.DAY_OF_MONTH, 15)
                set(Calendar.HOUR_OF_DAY, 12)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }
            return base.copy(kind = AnalyticsPeriodKind.MONTH, anchorMillis = cal.timeInMillis)
        }

        fun forExactYear(year: Int, base: AnalyticsPeriodState = AnalyticsPeriodState()): AnalyticsPeriodState {
            val cal = Calendar.getInstance().apply {
                set(Calendar.YEAR, year)
                set(Calendar.MONTH, Calendar.JUNE)
                set(Calendar.DAY_OF_MONTH, 15)
                set(Calendar.HOUR_OF_DAY, 12)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }
            return base.copy(kind = AnalyticsPeriodKind.YEAR, anchorMillis = cal.timeInMillis)
        }

        fun forExactDay(dayMillis: Long, base: AnalyticsPeriodState = AnalyticsPeriodState()): AnalyticsPeriodState {
            return base.copy(kind = AnalyticsPeriodKind.DAY, anchorMillis = dayMillis)
        }
    }
}
