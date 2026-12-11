package com.offline.reminder

import com.offline.reminder.data.ReminderEntity
import java.time.*

object RecurrenceEngine {
    fun nextOccurrence(reminder: ReminderEntity, afterMillis: Long): Long? {
        if (!reminder.active) return null
        val base = Instant.ofEpochMilli(afterMillis).atZone(ZoneId.of(reminder.timezone)).toLocalDateTime()

        val candidate = when (reminder.recurrenceType) {
            "DAILY" -> base.plusDays(reminder.interval.toLong())
            "WEEKLY" -> base.plusWeeks(reminder.interval.toLong())
            "MONTHLY" -> base.plusMonths(reminder.interval.toLong())
            "YEARLY" -> base.plusYears(reminder.interval.toLong())
            "CUSTOM_DAYS" -> base.plusDays(reminder.interval.toLong())
            "CUSTOM_WEEKS" -> base.plusWeeks(reminder.interval.toLong())
            "CUSTOM_MONTHS" -> base.plusMonths(reminder.interval.toLong())
            else -> return null
        }

        reminder.repeatUntil?.let { if (candidate.atZone(ZoneId.of(reminder.timezone)).toInstant().toEpochMilli() > it) return null }
        reminder.maxOccurrences?.let { if (reminder.occurrenceCount + 1 >= it) return null }
        return candidate.atZone(ZoneId.of(reminder.timezone)).toInstant().toEpochMilli()
    }

    fun occurrencesInRange(reminder: ReminderEntity, rangeStart: Long, rangeEnd: Long): List<Long> {
        if (!reminder.active || rangeEnd < rangeStart) return emptyList()
        val occurrences = mutableListOf<Long>()
        var current = reminder.scheduledAt
        var guard = 0
        while (guard < 3660) {
            if (current in rangeStart until rangeEnd) occurrences.add(current)
            if (current >= rangeEnd) break
            val next = nextOccurrence(reminder, current) ?: break
            if (next <= current) break
            current = next
            guard++
        }
        return occurrences
    }

    fun missedSince(reminder: ReminderEntity, now: Long): Boolean = reminder.active && !reminder.completed && reminder.scheduledAt < now
}
