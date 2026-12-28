package com.example

import com.example.data.local.NextExpenseEntity
import com.example.domain.NextExpenseOrganizer
import com.example.ui.NextExpenseSortOption
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NextExpenseOrganizerTest {

    @Test
    fun filtersBySingleGroupAndDiscoversCustomGroups() {
        val expenses = listOf(
            NextExpenseEntity(id = 1, title = "School Tuition", amount = 450000.0, expenseGroup = "Family"),
            NextExpenseEntity(id = 2, title = "Cloud Certification", amount = 150000.0, expenseGroup = "Career"),
            NextExpenseEntity(id = 3, title = "Birthday Dinner", amount = 80000.0, expenseGroup = "Social Life"),
            NextExpenseEntity(id = 4, title = "Dental Checkup", amount = 65000.0, expenseGroup = "Health"),
            NextExpenseEntity(id = 5, title = "Weekend Safari", amount = 320000.0, expenseGroup = "Travel")
        )

        val groups = NextExpenseOrganizer.availableFilterGroups(expenses)
        assertTrue(groups.contains(NextExpenseOrganizer.FILTER_ALL))
        assertTrue(groups.contains("Family"))
        assertTrue(groups.contains("Career"))
        assertTrue(groups.contains("Social Life"))
        assertTrue(groups.contains("Health"))
        assertTrue(groups.contains("Travel"))

        assertEquals(5, NextExpenseOrganizer.filterByGroup(expenses, "ALL").size)

        val careerOnly = NextExpenseOrganizer.filterByGroup(expenses, "career")
        assertEquals(1, careerOnly.size)
        assertEquals("Cloud Certification", careerOnly.first().title)

        val travelOnly = NextExpenseOrganizer.filterByGroup(expenses, "Travel")
        assertEquals(1, travelOnly.size)
        assertEquals("Weekend Safari", travelOnly.first().title)
    }

    @Test
    fun sortsByAmountLetterEntryUpNextAndRelated() {
        val e1 = NextExpenseEntity(
            id = 1,
            title = "Zebra Club",
            amount = 200.0,
            category = "Leisure",
            expenseGroup = "Social Life",
            recurrenceType = "MONTHLY",
            nextDueDateMillis = 3000L,
            createdAtMillis = 100L
        )
        val e2 = NextExpenseEntity(
            id = 2,
            title = "Alpha Clinic",
            amount = 900.0,
            category = "Health",
            expenseGroup = "Health",
            recurrenceType = "NO_MONTHS",
            nextDueDateMillis = 1000L,
            createdAtMillis = 300L
        )
        val e3 = NextExpenseEntity(
            id = 3,
            title = "Middle Course",
            amount = 500.0,
            category = "Education",
            expenseGroup = "Career",
            recurrenceType = "CUSTOMIZABLE",
            nextDueDateMillis = 2000L,
            createdAtMillis = 200L
        )
        val list = listOf(e1, e2, e3)

        // Up Next
        assertEquals(listOf(2L, 3L, 1L), NextExpenseOrganizer.sortExpenses(list, NextExpenseSortOption.UP_NEXT).map { it.id })
        assertEquals(listOf(1L, 3L, 2L), NextExpenseOrganizer.sortExpenses(list, NextExpenseSortOption.FURTHEST_DUE).map { it.id })

        // Amount
        assertEquals(listOf(2L, 3L, 1L), NextExpenseOrganizer.sortExpenses(list, NextExpenseSortOption.AMOUNT_DESC).map { it.id })
        assertEquals(listOf(1L, 3L, 2L), NextExpenseOrganizer.sortExpenses(list, NextExpenseSortOption.AMOUNT_ASC).map { it.id })

        // Letter
        assertEquals(listOf(2L, 3L, 1L), NextExpenseOrganizer.sortExpenses(list, NextExpenseSortOption.LETTER_AZ).map { it.id })
        assertEquals(listOf(1L, 3L, 2L), NextExpenseOrganizer.sortExpenses(list, NextExpenseSortOption.LETTER_ZA).map { it.id })

        // Entry
        assertEquals(listOf(2L, 3L, 1L), NextExpenseOrganizer.sortExpenses(list, NextExpenseSortOption.ENTRY_NEWEST).map { it.id })
        assertEquals(listOf(1L, 3L, 2L), NextExpenseOrganizer.sortExpenses(list, NextExpenseSortOption.ENTRY_OLDEST).map { it.id })

        // Related (Group & Category: Career -> Health -> Social Life)
        assertEquals(listOf(3L, 2L, 1L), NextExpenseOrganizer.sortExpenses(list, NextExpenseSortOption.RELATED_GROUP).map { it.id })
        // Related (Recurrence: CUSTOMIZABLE -> MONTHLY -> NO_MONTHS)
        assertEquals(listOf(3L, 1L, 2L), NextExpenseOrganizer.sortExpenses(list, NextExpenseSortOption.RELATED_RECURRENCE).map { it.id })
    }
}
