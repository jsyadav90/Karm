package com.offline.reminder

import com.offline.reminder.data.ReminderEntity
import org.junit.Assert.*
import org.junit.Test
import java.time.*

class RecurrenceEngineTest {
    private fun reminder(type: String, interval: Int = 1, count: Int = 0): ReminderEntity {
        val zone = ZoneId.systemDefault()
        val millis = LocalDateTime.of(2024, 1, 31, 9, 30).atZone(zone).toInstant().toEpochMilli()
        val now = System.currentTimeMillis()
        return ReminderEntity(1, "Test", "", millis, zone.id, recurrenceType = type, interval = interval, occurrenceCount = count, createdAt = now, updatedAt = now)
    }

    @Test fun dailyAddsOneDay() {
        val next = RecurrenceEngine.nextOccurrence(reminder("DAILY"), reminder("DAILY").scheduledAt)
        assertEquals(LocalDate.of(2024, 2, 1), Instant.ofEpochMilli(next!!).atZone(ZoneId.systemDefault()).toLocalDate())
    }

    @Test fun monthlyClampsToFebruary() {
        val next = RecurrenceEngine.nextOccurrence(reminder("MONTHLY"), reminder("MONTHLY").scheduledAt)
        assertEquals(LocalDate.of(2024, 2, 29), Instant.ofEpochMilli(next!!).atZone(ZoneId.systemDefault()).toLocalDate())
    }

    @Test fun leapYearHandled() {
        val next = RecurrenceEngine.nextOccurrence(reminder("YEARLY"), reminder("YEARLY").scheduledAt)
        assertEquals(LocalDate.of(2025, 1, 31), Instant.ofEpochMilli(next!!).atZone(ZoneId.systemDefault()).toLocalDate())
    }

    @Test fun customIntervalUsesRequestedDays() {
        val reminder = reminder("CUSTOM_DAYS", 5)
        val next = RecurrenceEngine.nextOccurrence(reminder, reminder.scheduledAt)
        assertEquals(LocalDate.of(2024, 2, 5), Instant.ofEpochMilli(next!!).atZone(ZoneId.systemDefault()).toLocalDate())
    }

    @Test fun noneHasNoNextOccurrence() {
        assertNull(RecurrenceEngine.nextOccurrence(reminder("NONE"), reminder("NONE").scheduledAt))
    }

    @Test fun calendarRangeIncludesEveryDailyOccurrence() {
        val reminder = reminder("DAILY")
        val zone = ZoneId.systemDefault()
        val start = LocalDate.of(2024, 1, 31).atStartOfDay(zone).toInstant().toEpochMilli()
        val end = LocalDate.of(2024, 2, 6).atStartOfDay(zone).toInstant().toEpochMilli()
        val occurrences = RecurrenceEngine.occurrencesInRange(reminder, start, end)
        assertEquals(6, occurrences.size)
        assertEquals(LocalDate.of(2024, 2, 5), Instant.ofEpochMilli(occurrences.last()).atZone(zone).toLocalDate())
    }
}
