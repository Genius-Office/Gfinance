package com.example.domain

import com.example.data.local.TransactionEntity
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

data class DailyDayBucket(
    val year: Int,
    val month: Int,
    val dayOfMonth: Int,
    val firstDateMillis: Long,
    val entries: List<TransactionEntity>,
    val income: Double,
    val expense: Double
) {
    val dateKey: Triple<Int, Int, Int> get() = Triple(year, month, dayOfMonth)
}

data class DailyWeekSection(
    val weekIndexInMonth: Int,
    val label: String,
    val income: Double,
    val expense: Double,
    val days: List<DailyDayBucket>
) {
    val net: Double get() = income - expense
}

data class RecordsTotalsSummary(
    val income: Double,
    val expense: Double,
    val net: Double
)

/**
 * Pure date-filtering, midnight rollover, summary, and weekly-grouping helper
 * for the Records screen's Today and Daily (whole-month) views.
 */
object RecordsViewHelper {

    fun dayKeyOf(millis: Long): Triple<Int, Int, Int> {
        val cal = Calendar.getInstance().apply { timeInMillis = millis }
        return Triple(
            cal.get(Calendar.YEAR),
            cal.get(Calendar.MONTH),
            cal.get(Calendar.DAY_OF_MONTH)
        )
    }

    /**
     * Computes milliseconds remaining until the next local midnight (+250ms safety buffer)
     * so the Today view refreshes automatically when the clock crosses 00:00.
     */
    fun millisUntilNextMidnight(nowMillis: Long = System.currentTimeMillis()): Long {
        val nextMidnight = Calendar.getInstance().apply {
            timeInMillis = nowMillis
            add(Calendar.DAY_OF_YEAR, 1)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        return (nextMidnight - nowMillis + 250L).coerceAtLeast(1_000L)
    }

    /**
     * Returns only transactions occurring on the calendar day of [todayMillis], sorted newest first.
     * Transfers are included in the returned list (and excluded from income/expense totals).
     */
    fun filterForToday(
        transactions: List<TransactionEntity>,
        todayMillis: Long = System.currentTimeMillis()
    ): List<TransactionEntity> {
        val target = dayKeyOf(todayMillis)
        val cal = Calendar.getInstance()
        return transactions
            .filter { tx ->
                cal.timeInMillis = tx.dateMillis
                cal.get(Calendar.YEAR) == target.first &&
                    cal.get(Calendar.MONTH) == target.second &&
                    cal.get(Calendar.DAY_OF_MONTH) == target.third
            }
            .sortedByDescending { it.dateMillis }
    }

    /**
     * Returns all transactions occurring in [year] and 0-based [month], sorted newest first.
     */
    fun filterForMonth(
        transactions: List<TransactionEntity>,
        year: Int,
        month: Int
    ): List<TransactionEntity> {
        val cal = Calendar.getInstance()
        return transactions
            .filter { tx ->
                cal.timeInMillis = tx.dateMillis
                cal.get(Calendar.YEAR) == year && cal.get(Calendar.MONTH) == month
            }
            .sortedByDescending { it.dateMillis }
    }

    /**
     * Computes Income, Expenses, and Net totals in [baseCurrency].
     * Transfers (and internal savings/investment movements) are excluded from Income & Expenses.
     */
    fun computeTotals(
        transactions: List<TransactionEntity>,
        baseCurrency: String
    ): RecordsTotalsSummary {
        var inc = 0.0
        var exp = 0.0
        transactions.forEach { tx ->
            val converted = CurrencyService.convert(tx.amount, tx.currency, baseCurrency)
            when {
                tx.type.equals("INCOME", ignoreCase = true) -> inc += converted
                !tx.type.equals("TRANSFER", ignoreCase = true) &&
                    tx.type !in listOf("INVESTMENT", "SAVINGS_TRANSFER", "GOAL_CONTRIBUTION") -> exp += converted
            }
        }
        return RecordsTotalsSummary(income = inc, expense = exp, net = inc - exp)
    }

    /**
     * Groups a month's transactions into week sections (Monday-start ISO weeks clipped to the month),
     * ordered newest week first and newest day first inside each week, with weekly and daily totals.
     */
    fun buildDailyMonthSections(
        monthTransactions: List<TransactionEntity>,
        baseCurrency: String
    ): List<DailyWeekSection> {
        if (monthTransactions.isEmpty()) return emptyList()
        val cal = Calendar.getInstance().apply { firstDayOfWeek = Calendar.MONDAY }

        val groupedByDay = monthTransactions
            .sortedByDescending { it.dateMillis }
            .groupBy { tx ->
                cal.timeInMillis = tx.dateMillis
                Triple(cal.get(Calendar.YEAR), cal.get(Calendar.MONTH), cal.get(Calendar.DAY_OF_MONTH))
            }

        val dayBuckets = groupedByDay.entries
            .map { (key, items) ->
                val totals = computeTotals(items, baseCurrency)
                DailyDayBucket(
                    year = key.first,
                    month = key.second,
                    dayOfMonth = key.third,
                    firstDateMillis = items.first().dateMillis,
                    entries = items,
                    income = totals.income,
                    expense = totals.expense
                )
            }
            .sortedWith(
                compareByDescending<DailyDayBucket> { it.year }
                    .thenByDescending { it.month }
                    .thenByDescending { it.dayOfMonth }
            )

        // Group days into Monday-based weeks of month (newest week first)
        val weekBuckets = linkedMapOf<Int, MutableList<DailyDayBucket>>()
        dayBuckets.forEach { bucket ->
            cal.firstDayOfWeek = Calendar.MONDAY
            cal.set(bucket.year, bucket.month, bucket.dayOfMonth, 12, 0, 0)
            val weekOfMonth = cal.get(Calendar.WEEK_OF_MONTH)
            weekBuckets.getOrPut(weekOfMonth) { mutableListOf() }.add(bucket)
        }

        val shortDayMonthFmt = SimpleDateFormat("d MMM", Locale.US)

        return weekBuckets.entries
            .sortedByDescending { it.key }
            .map { (weekIdx, daysInWeek) ->
                val sample = daysInWeek.first()
                val weekCal = Calendar.getInstance().apply {
                    firstDayOfWeek = Calendar.MONDAY
                    set(sample.year, sample.month, sample.dayOfMonth, 12, 0, 0)
                }
                val monthMaxDay = weekCal.getActualMaximum(Calendar.DAY_OF_MONTH)
                val mondayCal = (weekCal.clone() as Calendar).apply {
                    set(Calendar.DAY_OF_WEEK, Calendar.MONDAY)
                }
                val sundayCal = (mondayCal.clone() as Calendar).apply {
                    add(Calendar.DAY_OF_YEAR, 6)
                }
                // Clip week range display to the selected month
                val startDay = if (mondayCal.get(Calendar.MONTH) == sample.month) mondayCal.get(Calendar.DAY_OF_MONTH) else 1
                val endDay = if (sundayCal.get(Calendar.MONTH) == sample.month) sundayCal.get(Calendar.DAY_OF_MONTH) else monthMaxDay

                val startDate = Calendar.getInstance().apply { set(sample.year, sample.month, startDay) }.time
                val endDate = Calendar.getInstance().apply { set(sample.year, sample.month, endDay) }.time
                val label = if (startDay == endDay) {
                    "Week $weekIdx · ${shortDayMonthFmt.format(startDate)}"
                } else {
                    "Week $weekIdx · ${shortDayMonthFmt.format(startDate)} – ${shortDayMonthFmt.format(endDate)}"
                }

                DailyWeekSection(
                    weekIndexInMonth = weekIdx,
                    label = label,
                    income = daysInWeek.sumOf { it.income },
                    expense = daysInWeek.sumOf { it.expense },
                    days = daysInWeek
                )
            }
    }
}
