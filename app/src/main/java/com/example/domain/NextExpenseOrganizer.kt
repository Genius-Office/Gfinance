package com.example.domain

import com.example.data.local.NextExpenseEntity
import com.example.ui.NextExpenseSortOption
import java.util.Locale

/**
 * Pure domain helper for categorizing Upcoming ("Next") Expenses into life/expense groups,
 * filtering by a single group, and sorting according to Amount, Letter, Entry, Up Next, or Related.
 */
object NextExpenseOrganizer {

    const val FILTER_ALL = "ALL"
    const val DEFAULT_GROUP = "Family"

    val PRESET_GROUPS = listOf(
        "Family",
        "Career",
        "Social Life",
        "Health",
        "Home & Bills",
        "Personal",
        "Related"
    )

    val CORE_FILTER_GROUPS = listOf(
        "Family",
        "Career",
        "Social Life",
        "Health"
    )

    fun normalizeGroup(group: String?): String {
        val trimmed = group?.trim().orEmpty()
        return if (trimmed.isEmpty()) DEFAULT_GROUP else trimmed
    }

    /**
     * Returns an ordered, case-insensitively deduplicated list of filterable groups:
     * "ALL" first, followed by core presets (Family, Career, Social Life, Health),
     * plus any other preset/custom groups present in the user's expenses.
     */
    fun availableFilterGroups(expenses: List<NextExpenseEntity>): List<String> {
        val seenLower = linkedSetOf<String>()
        val result = mutableListOf(FILTER_ALL)

        CORE_FILTER_GROUPS.forEach { preset ->
            val key = preset.lowercase(Locale.ROOT)
            if (seenLower.add(key)) {
                result.add(preset)
            }
        }

        expenses.forEach { item ->
            val normalized = normalizeGroup(item.expenseGroup)
            val key = normalized.lowercase(Locale.ROOT)
            if (seenLower.add(key)) {
                result.add(normalized)
            }
        }

        return result
    }

    fun filterByGroup(
        expenses: List<NextExpenseEntity>,
        selectedGroup: String
    ): List<NextExpenseEntity> {
        val normalizedFilter = selectedGroup.trim()
        if (normalizedFilter.isEmpty() || normalizedFilter.equals(FILTER_ALL, ignoreCase = true)) {
            return expenses
        }
        return expenses.filter { item ->
            normalizeGroup(item.expenseGroup).equals(normalizedFilter, ignoreCase = true)
        }
    }

    fun sortExpenses(
        expenses: List<NextExpenseEntity>,
        sortOption: NextExpenseSortOption
    ): List<NextExpenseEntity> {
        return when (sortOption) {
            NextExpenseSortOption.UP_NEXT -> expenses.sortedWith(
                compareBy<NextExpenseEntity> { it.nextDueDateMillis }
                    .thenByDescending { it.amount }
            )
            NextExpenseSortOption.FURTHEST_DUE -> expenses.sortedWith(
                compareByDescending<NextExpenseEntity> { it.nextDueDateMillis }
                    .thenByDescending { it.amount }
            )
            NextExpenseSortOption.AMOUNT_DESC -> expenses.sortedWith(
                compareByDescending<NextExpenseEntity> { it.amount }
                    .thenBy { it.nextDueDateMillis }
            )
            NextExpenseSortOption.AMOUNT_ASC -> expenses.sortedWith(
                compareBy<NextExpenseEntity> { it.amount }
                    .thenBy { it.nextDueDateMillis }
            )
            NextExpenseSortOption.LETTER_AZ -> expenses.sortedWith(
                compareBy<NextExpenseEntity> { it.title.trim().lowercase(Locale.ROOT) }
                    .thenBy { it.nextDueDateMillis }
            )
            NextExpenseSortOption.LETTER_ZA -> expenses.sortedWith(
                compareByDescending<NextExpenseEntity> { it.title.trim().lowercase(Locale.ROOT) }
                    .thenBy { it.nextDueDateMillis }
            )
            NextExpenseSortOption.ENTRY_NEWEST -> expenses.sortedWith(
                compareByDescending<NextExpenseEntity> { it.createdAtMillis }
                    .thenByDescending { it.id }
            )
            NextExpenseSortOption.ENTRY_OLDEST -> expenses.sortedWith(
                compareBy<NextExpenseEntity> { it.createdAtMillis }
                    .thenBy { it.id }
            )
            NextExpenseSortOption.RELATED_GROUP -> expenses.sortedWith(
                compareBy<NextExpenseEntity>(
                    { normalizeGroup(it.expenseGroup).lowercase(Locale.ROOT) },
                    { it.category.trim().lowercase(Locale.ROOT) },
                    { it.nextDueDateMillis }
                )
            )
            NextExpenseSortOption.RELATED_RECURRENCE -> expenses.sortedWith(
                compareBy<NextExpenseEntity>(
                    { it.recurrenceType.uppercase(Locale.ROOT) },
                    { it.customIntervalDays },
                    { normalizeGroup(it.expenseGroup).lowercase(Locale.ROOT) },
                    { it.nextDueDateMillis }
                )
            )
        }
    }

    /**
     * Infers a sensible default group from an expense category when creating plans
     * outside the explicit group selector (e.g. recurring transaction quick-add).
     */
    fun inferGroupFromCategory(category: String): String {
        val cat = category.lowercase(Locale.ROOT)
        return when {
            cat.contains("health") || cat.contains("medical") || cat.contains("care") || cat.contains("fitness") -> "Health"
            cat.contains("work") || cat.contains("business") || cat.contains("career") || cat.contains("education") -> "Career"
            cat.contains("entertain") || cat.contains("leisure") || cat.contains("social") || cat.contains("dining") || cat.contains("gift") -> "Social Life"
            cat.contains("home") || cat.contains("util") || cat.contains("family") || cat.contains("grocer") || cat.contains("food") -> "Family"
            else -> DEFAULT_GROUP
        }
    }
}
