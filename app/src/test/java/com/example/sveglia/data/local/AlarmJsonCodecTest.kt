package com.example.sveglia.data.local

import com.example.sveglia.data.model.Alarm
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek

class AlarmJsonCodecTest {

    @Test
    fun `reads data saved by the previous org_json format`() {
        val legacyJson = """
            [{"id":42,"hour":7,"minute":30,"label":"Lavoro","isEnabled":true,"triggerAtMillis":123}]
        """.trimIndent()

        val alarms = AlarmJsonCodec.decode(legacyJson)

        assertEquals(
            listOf(
                Alarm(
                    id = 42,
                    hour = 7,
                    minute = 30,
                    label = "Lavoro",
                    isEnabled = true,
                    triggerAtMillis = 123
                )
            ),
            alarms
        )
    }

    @Test
    fun `round trips repeat days and snooze count`() {
        val alarm = Alarm(
            id = 1,
            hour = 6,
            minute = 45,
            label = "Palestra",
            isEnabled = true,
            triggerAtMillis = 999,
            repeatDays = setOf(DayOfWeek.MONDAY, DayOfWeek.SUNDAY),
            snoozeCount = 2
        )

        assertEquals(listOf(alarm), AlarmJsonCodec.decode(AlarmJsonCodec.encode(listOf(alarm))))
    }

    @Test
    fun `corrupted data yields an empty list`() {
        assertTrue(AlarmJsonCodec.decode("{not json").isEmpty())
        assertTrue(AlarmJsonCodec.decode("").isEmpty())
    }
}
