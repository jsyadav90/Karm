package com.offline.reminder

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ManualTimeTest {
    @Test fun twelveHourTimeParsesAmAndPm() {
        assertEquals(23 to 45, parseManualTime("11:45 PM", false))
        assertEquals(0 to 5, parseManualTime("12:05 AM", false))
    }

    @Test fun twentyFourHourTimeParses() {
        assertEquals(23 to 45, parseManualTime("23:45", true))
        assertEquals(0 to 5, parseManualTime("00:05", true))
    }

    @Test fun invalidManualTimeIsRejected() {
        assertNull(parseManualTime("25:00", true))
        assertNull(parseManualTime("13:00 PM", false))
        assertNull(parseManualTime("not a time", false))
    }

    @Test fun pastScheduleIsRejected() {
        assertEquals(false, isFutureSchedule(1_000L, 1_001L))
        assertEquals(false, isFutureSchedule(1_000L, 1_000L))
        assertEquals(true, isFutureSchedule(1_001L, 1_000L))
    }
}
