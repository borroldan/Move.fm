package com.borroldan.movefm.work

import java.time.Duration
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Test

class DailyReminderTest {
    private val zone = ZoneId.of("Europe/Budapest")

    private fun at(hour: Int, minute: Int) = ZonedDateTime.of(2026, 12, 19, hour, minute, 0, 0, zone)

    @Test
    fun nextReminderIsLaterTodayOrTomorrow() {
        assertEquals(Duration.ofHours(1), untilNextReminder(at(17, 0), 18 * 60))
        // At the time itself, the next one is tomorrow's.
        assertEquals(Duration.ofHours(24), untilNextReminder(at(18, 0), 18 * 60))
        assertEquals(Duration.ofHours(23), untilNextReminder(at(19, 0), 18 * 60))
        assertEquals(Duration.ofMinutes(30), untilNextReminder(at(23, 45), 15))
    }

    @Test
    fun summerTimeDoesNotMoveTheReminder() {
        // In Budapest the clocks go forward an hour on the night of 28 to 29 March 2026.
        val before = ZonedDateTime.of(2026, 3, 28, 18, 30, 0, 0, zone)
        val delay = untilNextReminder(before, 18 * 60)
        assertEquals(Duration.ofMinutes(22 * 60 + 30), delay)
        assertEquals(LocalTime.of(18, 0), before.plus(delay).toLocalTime())
    }
}
