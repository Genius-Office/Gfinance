package com.example.domain

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Utility for calculating countdown days and dates according to the
 * user's phone local time zone (TimeZone.getDefault()).
 *
 * Ensures day transitions at midnight strictly change the countdown
 * by 1 calendar day based on the user's device clock, including across DST transitions.
 */
object DateCountdownUtil {

    private const val MILLIS_PER_DAY = 86_400_000.0

    /**
     * Calculates the exact integer difference in calendar days between today (at midnight)
     * and the target due date (at midnight) in the user's device time zone.
     *
     * Returns:
     *  > 0 : Days remaining until due date (e.g. 5 means 5 days left)
     *  == 0: Due today
     *  < 0 : Overdue by abs(result) days (e.g. -2 means 2 days overdue)
     *  null: If targetMillis is null
     */
    fun calculateDaysRemaining(targetMillis: Long?, referenceTimeMillis: Long = System.currentTimeMillis()): Int? {
        if (targetMillis == null) return null
        val tz = TimeZone.getDefault()

        val todayCal = Calendar.getInstance(tz).apply {
            timeInMillis = referenceTimeMillis
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }

        val targetCal = Calendar.getInstance(tz).apply {
            timeInMillis = targetMillis
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }

        val diffMillis = targetCal.timeInMillis - todayCal.timeInMillis
        val roundedDays = Math.round(diffMillis.toDouble() / MILLIS_PER_DAY)
        return roundedDays.coerceIn(Int.MIN_VALUE.toLong(), Int.MAX_VALUE.toLong()).toInt()
    }

    /**
     * Generates a user-friendly countdown badge string based on the local time zone.
     * E.g. "5 days left", "Due today!", "2 days overdue"
     */
    fun formatCountdownLabel(targetMillis: Long?, referenceTimeMillis: Long = System.currentTimeMillis()): String {
        val days = calculateDaysRemaining(targetMillis, referenceTimeMillis) ?: return "No deadline"
        return when {
            days > 1 -> "$days days left"
            days == 1 -> "1 day left (Tomorrow)"
            days == 0 -> "Due today!"
            days == -1 -> "Overdue by 1 day"
            else -> "Overdue by ${kotlin.math.abs(days.toLong())} days"
        }
    }

    /**
     * Formats deadline date string in the user's local time zone.
     */
    fun formatDeadline(targetMillis: Long?, pattern: String = "MMM dd, yyyy"): String {
        if (targetMillis == null) return "No deadline"
        val sdf = SimpleDateFormat(pattern, Locale.US).apply {
            timeZone = TimeZone.getDefault()
        }
        return sdf.format(Date(targetMillis))
    }
}
