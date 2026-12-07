package com.example.dsatracker.domain.model

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

/**
 * Single local calendar day inside the daily activity heatmap window.
 * Counts are derived strictly from authentic [UserProgress] rows where
 * [UserProgress.status] == [ProblemStatus.DONE] and [UserProgress.updatedAtMillis] > 0.
 */
data class ActivityHeatmapCell(
    val dateKey: String,
    val displayDate: String,
    val count: Int,
    val intensityLevel: Int, // 0..4
    val isToday: Boolean,
    val isFuture: Boolean,
)

/**
 * Sunday-to-Saturday column in the activity heatmap grid.
 */
data class ActivityHeatmapWeek(
    val weekIndex: Int,
    val monthLabel: String?,
    val days: List<ActivityHeatmapCell>,
)

/**
 * Highest-output single calendar day observed in the user's real progress records.
 */
data class ActivityBestDay(
    val dateKey: String,
    val displayDate: String,
    val count: Int,
)

/**
 * Complete daily consistency and heatmap summary for a single user.
 * When no Done records exist, all numeric counters are 0 and [bestDay] is null.
 */
data class ActivityConsistencySummary(
    val weeks: List<ActivityHeatmapWeek>,
    val currentStreakDays: Int,
    val longestStreakDays: Int,
    val totalActiveDays: Int,
    val activeDaysInWindow: Int,
    val solvedInWindow: Int,
    val solvedLast7Days: Int,
    val solvedToday: Int,
    val bestDay: ActivityBestDay?,
    val windowWeeks: Int,
) {
    val hasActivity: Boolean get() = totalActiveDays > 0

    companion object {
        val EMPTY = ActivityConsistencySummary(
            weeks = emptyList(),
            currentStreakDays = 0,
            longestStreakDays = 0,
            totalActiveDays = 0,
            activeDaysInWindow = 0,
            solvedInWindow = 0,
            solvedLast7Days = 0,
            solvedToday = 0,
            bestDay = null,
            windowWeeks = 16,
        )
    }
}

/**
 * Pure domain calculator for real daily DSA solving activity & streak consistency.
 *
 * Guarantees:
 * - Zero dummy or fabricated activity entries.
 * - Counts only authentic [ProblemStatus.DONE] records with a valid timestamp (> 0).
 * - Uses local calendar dates (respecting [timeZone]) so midnight boundaries match the user's clock.
 * - Active streak continues if the user solved at least 1 problem today OR yesterday.
 * - Longest streak spans all recorded Done dates, even outside the displayed heatmap window.
 */
object ActivityConsistencyCalculator {

    private const val ONE_DAY_MS = 86_400_000L

    fun compute(
        userProgress: List<UserProgress>,
        weeksToShow: Int = 16,
        nowMillis: Long = System.currentTimeMillis(),
        timeZone: TimeZone = TimeZone.getDefault(),
        locale: Locale = Locale.US,
    ): ActivityConsistencySummary {
        val safeWeeks = weeksToShow.coerceIn(4, 52)
        val dayKeyFormat = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
            this.timeZone = timeZone
        }
        val displayDateFormat = SimpleDateFormat("MMM d, yyyy", locale).apply {
            this.timeZone = timeZone
        }
        val monthFormat = SimpleDateFormat("MMM", locale).apply {
            this.timeZone = timeZone
        }

        val countsByDay = HashMap<String, Int>()
        val dayEpochByKey = HashMap<String, Long>()

        for (entry in userProgress) {
            if (entry.status != ProblemStatus.DONE) continue
            if (entry.updatedAtMillis <= 0L) continue
            val cal = calendarAtStartOfDay(entry.updatedAtMillis, timeZone)
            val key = dayKeyFormat.format(cal.time)
            countsByDay[key] = (countsByDay[key] ?: 0) + 1
            dayEpochByKey.putIfAbsent(key, cal.timeInMillis)
        }

        val todayCal = calendarAtStartOfDay(nowMillis, timeZone)
        val todayKey = dayKeyFormat.format(todayCal.time)
        val todayEpoch = todayCal.timeInMillis

        // Align end of grid to Saturday of the current week (Calendar.SATURDAY = 7)
        val gridEndCal = (todayCal.clone() as Calendar).apply {
            val dayOfWeek = get(Calendar.DAY_OF_WEEK) // Sunday=1 .. Saturday=7
            add(Calendar.DAY_OF_YEAR, Calendar.SATURDAY - dayOfWeek)
        }
        // Start of grid is Sunday of the first week in the window
        val gridStartCal = (gridEndCal.clone() as Calendar).apply {
            add(Calendar.DAY_OF_YEAR, -(safeWeeks * 7 - 1))
        }

        val windowDays = mutableListOf<Pair<Calendar, Int>>()
        var maxCountInWindow = 0
        var solvedInWindow = 0
        var activeDaysInWindow = 0

        val cursor = gridStartCal.clone() as Calendar
        repeat(safeWeeks * 7) {
            val cellCal = cursor.clone() as Calendar
            val key = dayKeyFormat.format(cellCal.time)
            val isFuture = cellCal.timeInMillis > todayEpoch
            val count = if (isFuture) 0 else (countsByDay[key] ?: 0)
            if (count > 0) {
                solvedInWindow += count
                activeDaysInWindow += 1
                if (count > maxCountInWindow) maxCountInWindow = count
            }
            windowDays += cellCal to count
            cursor.add(Calendar.DAY_OF_YEAR, 1)
        }

        val weeks = ArrayList<ActivityHeatmapWeek>(safeWeeks)
        var lastMonthKey: String? = null
        for (weekIdx in 0 until safeWeeks) {
            val weekSlice = windowDays.subList(weekIdx * 7, weekIdx * 7 + 7)
            var monthLabel: String? = null
            for ((cal, _) in weekSlice) {
                val monthKey = "${cal.get(Calendar.YEAR)}-${cal.get(Calendar.MONTH)}"
                if (weekIdx == 0 && monthLabel == null) {
                    monthLabel = monthFormat.format(cal.time)
                    lastMonthKey = monthKey
                    break
                } else if (cal.get(Calendar.DAY_OF_MONTH) == 1 && monthKey != lastMonthKey) {
                    monthLabel = monthFormat.format(cal.time)
                    lastMonthKey = monthKey
                    break
                }
            }

            val cells = weekSlice.map { (cal, count) ->
                val key = dayKeyFormat.format(cal.time)
                val isFuture = cal.timeInMillis > todayEpoch
                ActivityHeatmapCell(
                    dateKey = key,
                    displayDate = displayDateFormat.format(cal.time),
                    count = count,
                    intensityLevel = computeIntensity(count, maxCountInWindow),
                    isToday = key == todayKey,
                    isFuture = isFuture,
                )
            }
            weeks += ActivityHeatmapWeek(
                weekIndex = weekIdx,
                monthLabel = monthLabel,
                days = cells,
            )
        }

        // Solved today & rolling last 7 days (today inclusive back 6 days)
        val solvedToday = countsByDay[todayKey] ?: 0
        var solvedLast7Days = 0
        val rollingCal = todayCal.clone() as Calendar
        repeat(7) {
            val key = dayKeyFormat.format(rollingCal.time)
            solvedLast7Days += countsByDay[key] ?: 0
            rollingCal.add(Calendar.DAY_OF_YEAR, -1)
        }

        // Current streak: anchored at today if solved today, otherwise yesterday
        val yesterdayCal = (todayCal.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, -1) }
        val yesterdayKey = dayKeyFormat.format(yesterdayCal.time)
        var currentStreakDays = 0
        val streakStartCal: Calendar? = when {
            (countsByDay[todayKey] ?: 0) > 0 -> todayCal.clone() as Calendar
            (countsByDay[yesterdayKey] ?: 0) > 0 -> yesterdayCal.clone() as Calendar
            else -> null
        }
        if (streakStartCal != null) {
            while ((countsByDay[dayKeyFormat.format(streakStartCal.time)] ?: 0) > 0) {
                currentStreakDays += 1
                streakStartCal.add(Calendar.DAY_OF_YEAR, -1)
            }
        }

        // All-time longest streak & best day across all valid Done dates
        val activeKeysSorted = countsByDay.entries
            .filter { it.value > 0 }
            .map { it.key }
            .sorted()

        var longestStreakDays = 0
        var runLength = 0
        var prevDayIndex: Long? = null
        var bestDayKey: String? = null
        var bestDayCount = 0

        for (key in activeKeysSorted) {
            val count = countsByDay[key] ?: 0
            if (count > bestDayCount) {
                bestDayCount = count
                bestDayKey = key
            }

            val dayIndex = toUtcDayNumber(key)
            runLength = if (prevDayIndex != null && dayIndex == prevDayIndex + 1L) {
                runLength + 1
            } else {
                1
            }
            if (runLength > longestStreakDays) {
                longestStreakDays = runLength
            }
            prevDayIndex = dayIndex
        }

        val bestDay = bestDayKey?.let { key ->
            val epoch = dayEpochByKey[key]
            val formatted = if (epoch != null) {
                displayDateFormat.format(java.util.Date(epoch))
            } else {
                key
            }
            ActivityBestDay(
                dateKey = key,
                displayDate = formatted,
                count = bestDayCount,
            )
        }

        return ActivityConsistencySummary(
            weeks = weeks,
            currentStreakDays = currentStreakDays,
            longestStreakDays = longestStreakDays,
            totalActiveDays = activeKeysSorted.size,
            activeDaysInWindow = activeDaysInWindow,
            solvedInWindow = solvedInWindow,
            solvedLast7Days = solvedLast7Days,
            solvedToday = solvedToday,
            bestDay = bestDay,
            windowWeeks = safeWeeks,
        )
    }

    private fun calendarAtStartOfDay(timeMillis: Long, timeZone: TimeZone): Calendar {
        return Calendar.getInstance(timeZone).apply {
            timeInMillis = timeMillis
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
    }

    private fun computeIntensity(count: Int, maxCount: Int): Int {
        if (count <= 0 || maxCount <= 0) return 0
        if (maxCount == 1) return 2
        val ratio = count.toDouble() / maxCount.toDouble()
        return when {
            ratio <= 0.25 -> 1
            ratio <= 0.5 -> 2
            ratio <= 0.75 -> 3
            else -> 4
        }
    }

    /**
     * Converts a `yyyy-MM-dd` calendar date string into an exact UTC day ordinal so DST transitions
     * never create false 23h/25h gaps in streak calculation.
     */
    private fun toUtcDayNumber(dateKey: String): Long {
        val parts = dateKey.split('-')
        if (parts.size != 3) return 0L
        val year = parts[0].toIntOrNull() ?: return 0L
        val month = parts[1].toIntOrNull() ?: return 0L
        val day = parts[2].toIntOrNull() ?: return 0L
        val utcCal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            clear()
            set(year, month - 1, day, 0, 0, 0)
        }
        return utcCal.timeInMillis / ONE_DAY_MS
    }
}
