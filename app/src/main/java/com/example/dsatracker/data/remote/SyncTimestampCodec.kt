package com.example.dsatracker.data.remote

import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

/**
 * Min-SDK 24 safe UTC ISO-8601 / PostgreSQL TIMESTAMPTZ parser and formatter.
 * Supports fractional seconds of arbitrary precision (e.g. microseconds from PostgreSQL)
 * as well as Z and +/-HH:MM timezone offsets.
 */
object SyncTimestampCodec {

    private val ISO_REGEX = Regex(
        """^(\d{4})-(\d{2})-(\d{2})[T ](\d{2}):(\d{2}):(\d{2})(?:\.(\d+))?(Z|[+-]\d{2}(?::?\d{2})?)?$""",
    )

    fun parseIsoToEpochMillis(iso: String?): Long? {
        val raw = iso?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val match = ISO_REGEX.matchEntire(raw) ?: return null

        val year = match.groupValues[1].toIntOrNull() ?: return null
        val month = match.groupValues[2].toIntOrNull() ?: return null
        val day = match.groupValues[3].toIntOrNull() ?: return null
        val hour = match.groupValues[4].toIntOrNull() ?: return null
        val minute = match.groupValues[5].toIntOrNull() ?: return null
        val second = match.groupValues[6].toIntOrNull() ?: return null
        if (month !in 1..12 || day !in 1..31 || hour !in 0..23 || minute !in 0..59 || second !in 0..59) {
            return null
        }

        val fraction = match.groupValues[7]
        val millis = when {
            fraction.isEmpty() -> 0
            fraction.length >= 3 -> fraction.substring(0, 3).toIntOrNull() ?: 0
            fraction.length == 2 -> (fraction.toIntOrNull() ?: 0) * 10
            else -> (fraction.toIntOrNull() ?: 0) * 100
        }

        val tzRaw = match.groupValues[8]
        val offsetMillis = parseOffsetMillis(tzRaw) ?: return null

        val calendar = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            isLenient = false
            clear()
            set(Calendar.YEAR, year)
            set(Calendar.MONTH, month - 1)
            set(Calendar.DAY_OF_MONTH, day)
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, second)
            set(Calendar.MILLISECOND, millis)
        }
        return runCatching { calendar.timeInMillis - offsetMillis }.getOrNull()
    }

    fun epochMillisToUtcIso(epochMillis: Long): String {
        val calendar = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            timeInMillis = epochMillis
        }
        return String.format(
            Locale.US,
            "%04d-%02d-%02dT%02d:%02d:%02d.%03dZ",
            calendar.get(Calendar.YEAR),
            calendar.get(Calendar.MONTH) + 1,
            calendar.get(Calendar.DAY_OF_MONTH),
            calendar.get(Calendar.HOUR_OF_DAY),
            calendar.get(Calendar.MINUTE),
            calendar.get(Calendar.SECOND),
            calendar.get(Calendar.MILLISECOND),
        )
    }

    private fun parseOffsetMillis(tzRaw: String): Long? {
        if (tzRaw.isEmpty() || tzRaw == "Z") return 0L
        val sign = when (tzRaw[0]) {
            '+' -> 1L
            '-' -> -1L
            else -> return null
        }
        val cleaned = tzRaw.substring(1).replace(":", "")
        val hours: Int
        val minutes: Int
        when (cleaned.length) {
            2 -> {
                hours = cleaned.toIntOrNull() ?: return null
                minutes = 0
            }
            4 -> {
                hours = cleaned.substring(0, 2).toIntOrNull() ?: return null
                minutes = cleaned.substring(2, 4).toIntOrNull() ?: return null
            }
            else -> return null
        }
        if (hours !in 0..23 || minutes !in 0..59) return null
        return sign * ((hours * 60L + minutes) * 60_000L)
    }
}
