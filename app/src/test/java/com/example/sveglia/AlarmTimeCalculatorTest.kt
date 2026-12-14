package com.example.sveglia

import com.example.sveglia.data.model.AlarmTimeCalculator
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.DayOfWeek
import java.time.ZoneId
import java.time.ZonedDateTime

class AlarmTimeCalculatorTest {

    private val zone = ZoneId.of("Europe/Rome")

    @Test
    fun `schedules same day when target time is later than now`() {
        val now = ZonedDateTime.of(2026, 5, 10, 8, 15, 0, 0, zone)
        val triggerMillis = AlarmTimeCalculator.computeNextTriggerMillis(
            hour = 9,
            minute = 30,
            nowMillis = now.toInstant().toEpochMilli(),
            zoneId = zone
        )

        val expected = ZonedDateTime.of(2026, 5, 10, 9, 30, 0, 0, zone)
        assertEquals(expected.toInstant().toEpochMilli(), triggerMillis)
    }

    @Test
    fun `schedules next day when target time already passed today`() {
        val now = ZonedDateTime.of(2026, 5, 10, 10, 0, 0, 0, zone)
        val triggerMillis = AlarmTimeCalculator.computeNextTriggerMillis(
            hour = 7,
            minute = 30,
            nowMillis = now.toInstant().toEpochMilli(),
            zoneId = zone
        )

        val expected = ZonedDateTime.of(2026, 5, 11, 7, 30, 0, 0, zone)
        assertEquals(expected.toInstant().toEpochMilli(), triggerMillis)
    }

    @Test
    fun `schedules next day when target matches current minute`() {
        val now = ZonedDateTime.of(2026, 5, 10, 7, 30, 0, 0, zone)
        val triggerMillis = AlarmTimeCalculator.computeNextTriggerMillis(
            hour = 7,
            minute = 30,
            nowMillis = now.toInstant().toEpochMilli(),
            zoneId = zone
        )

        val expected = ZonedDateTime.of(2026, 5, 11, 7, 30, 0, 0, zone)
        assertEquals(expected.toInstant().toEpochMilli(), triggerMillis)
    }

    @Test
    fun `repeating alarm skips to the next selected weekday`() {
        // 2026-05-10 is a Sunday.
        val now = ZonedDateTime.of(2026, 5, 10, 8, 0, 0, 0, zone)
        val triggerMillis = AlarmTimeCalculator.computeNextTriggerMillis(
            hour = 7,
            minute = 0,
            repeatDays = setOf(DayOfWeek.WEDNESDAY, DayOfWeek.FRIDAY),
            nowMillis = now.toInstant().toEpochMilli(),
            zoneId = zone
        )

        val expected = ZonedDateTime.of(2026, 5, 13, 7, 0, 0, 0, zone)
        assertEquals(expected.toInstant().toEpochMilli(), triggerMillis)
    }

    @Test
    fun `repeating alarm on a single day already passed today goes to next week`() {
        // 2026-05-11 is a Monday.
        val now = ZonedDateTime.of(2026, 5, 11, 9, 0, 0, 0, zone)
        val triggerMillis = AlarmTimeCalculator.computeNextTriggerMillis(
            hour = 7,
            minute = 0,
            repeatDays = setOf(DayOfWeek.MONDAY),
            nowMillis = now.toInstant().toEpochMilli(),
            zoneId = zone
        )

        val expected = ZonedDateTime.of(2026, 5, 18, 7, 0, 0, 0, zone)
        assertEquals(expected.toInstant().toEpochMilli(), triggerMillis)
    }
}
