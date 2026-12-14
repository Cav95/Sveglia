package com.example.sveglia

import com.example.sveglia.data.local.AlarmLocalDataSource
import com.example.sveglia.data.model.Alarm
import com.example.sveglia.data.model.AlarmPolicy
import com.example.sveglia.data.model.AlarmSaveResult
import com.example.sveglia.data.repository.AlarmRepositoryImpl
import com.example.sveglia.data.scheduler.AlarmScheduler
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.ZoneId
import java.time.ZonedDateTime

class AlarmRepositoryImplTest {

    @Test
    fun `createAndScheduleAlarm saves alarm and schedules it`() = runTest {
        val dataSource = FakeAlarmLocalDataSource()
        val scheduler = FakeAlarmScheduler()
        val repository = AlarmRepositoryImpl(
            localDataSource = dataSource,
            alarmScheduler = scheduler,
            nowProvider = { 1_700_000_000_000L }
        )

        val result = repository.createAndScheduleAlarm(hour = 8, minute = 45, label = "  Lavoro  ")
        assertTrue(result is AlarmSaveResult.Success)
        val saved = (result as AlarmSaveResult.Success).alarm

        assertEquals(8, saved.hour)
        assertEquals(45, saved.minute)
        assertEquals("Lavoro", saved.label)
        assertTrue(saved.isEnabled)
        assertEquals(listOf(saved), repository.alarms.first())
        assertEquals(saved.triggerAtMillis, scheduler.scheduledAlarms[saved.id])
    }

    @Test
    fun `disabling and deleting alarm cancels scheduler and updates storage`() = runTest {
        val dataSource = FakeAlarmLocalDataSource()
        val scheduler = FakeAlarmScheduler()
        val repository = AlarmRepositoryImpl(
            localDataSource = dataSource,
            alarmScheduler = scheduler,
            nowProvider = { 1_700_000_000_000L }
        )

        val saved = (repository.createAndScheduleAlarm(7, 0, "Sveglia") as AlarmSaveResult.Success).alarm

        repository.setAlarmEnabled(saved.id, enabled = false)
        assertFalse(repository.alarms.first().single().isEnabled)
        assertTrue(saved.id in scheduler.cancelledIds)

        repository.deleteAlarm(saved.id)
        assertTrue(repository.alarms.first().isEmpty())
    }

    @Test
    fun `saveRegisteredBarcode stores code and verifies matching`() = runTest {
        val dataSource = FakeAlarmLocalDataSource()
        val scheduler = FakeAlarmScheduler()
        val repository = AlarmRepositoryImpl(
            localDataSource = dataSource,
            alarmScheduler = scheduler
        )

        assertTrue(repository.isBarcodeMatching("anything"))

        repository.saveRegisteredBarcode("  123456789  ")
        assertEquals("123456789", repository.getRegisteredBarcode())
        assertEquals("123456789", repository.registeredBarcode.first())
        assertTrue(repository.isBarcodeMatching("123456789"))
        assertFalse(repository.isBarcodeMatching("999999999"))

        repository.saveRegisteredBarcode(null)
        assertEquals(null, repository.getRegisteredBarcode())
        assertTrue(repository.isBarcodeMatching("anything"))
    }

    @Test
    fun `snooze is limited to MAX_SNOOZES and survives a reboot reschedule`() = runTest {
        val dataSource = FakeAlarmLocalDataSource()
        val scheduler = FakeAlarmScheduler()
        var now = 1_700_000_000_000L
        val repository = AlarmRepositoryImpl(dataSource, scheduler, nowProvider = { now })
        val saved = (repository.createAndScheduleAlarm(7, 0, "") as AlarmSaveResult.Success).alarm

        repeat(AlarmPolicy.MAX_SNOOZES) { index ->
            val snoozedAt = repository.snoozeAlarm(saved.id)
            assertEquals(now + AlarmPolicy.SNOOZE_MINUTES * 60_000L, snoozedAt)
            assertEquals(index + 1, repository.getAlarm(saved.id)?.snoozeCount)
        }
        assertNull(repository.snoozeAlarm(saved.id))

        // Reboot before the snooze fires: the snooze time must be kept.
        val snoozeTime = repository.getAlarm(saved.id)!!.triggerAtMillis
        now += 60_000L
        repository.rescheduleEnabledAlarms()
        assertEquals(snoozeTime, scheduler.scheduledAlarms[saved.id])
        assertEquals(snoozeTime, repository.getAlarm(saved.id)?.triggerAtMillis)
    }

    @Test
    fun `expired snooze is replaced by the next regular time on reschedule`() = runTest {
        val dataSource = FakeAlarmLocalDataSource()
        val scheduler = FakeAlarmScheduler()
        var now = 1_700_000_000_000L
        val repository = AlarmRepositoryImpl(dataSource, scheduler, nowProvider = { now })
        val saved = (repository.createAndScheduleAlarm(7, 0, "") as AlarmSaveResult.Success).alarm
        repository.snoozeAlarm(saved.id)

        now += AlarmPolicy.SNOOZE_MINUTES * 60_000L + 1
        repository.rescheduleEnabledAlarms()

        val refreshed = repository.getAlarm(saved.id)!!
        assertEquals(0, refreshed.snoozeCount)
        assertTrue(refreshed.triggerAtMillis > now)
    }

    @Test
    fun `dismissing a repeating alarm schedules its next day`() = runTest {
        val zone = ZoneId.systemDefault()
        // Monday 2026-05-11 07:00, right when the alarm rings.
        val now = ZonedDateTime.of(2026, 5, 11, 7, 0, 0, 0, zone).toInstant().toEpochMilli()
        val dataSource = FakeAlarmLocalDataSource()
        val scheduler = FakeAlarmScheduler()
        val repository = AlarmRepositoryImpl(dataSource, scheduler, nowProvider = { now })
        val saved = (
            repository.createAndScheduleAlarm(
                7, 0, "", repeatDays = setOf(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY)
            ) as AlarmSaveResult.Success
        ).alarm
        repository.snoozeAlarm(saved.id)

        repository.onAlarmDismissed(saved.id)

        val next = repository.getAlarm(saved.id)!!
        val expected = ZonedDateTime.of(2026, 5, 13, 7, 0, 0, 0, zone).toInstant().toEpochMilli()
        assertTrue(next.isEnabled)
        assertEquals(0, next.snoozeCount)
        assertEquals(expected, next.triggerAtMillis)
        assertEquals(expected, scheduler.scheduledAlarms[saved.id])
    }

    @Test
    fun `dismissing a one-time alarm turns it off`() = runTest {
        val repository = AlarmRepositoryImpl(
            FakeAlarmLocalDataSource(),
            FakeAlarmScheduler(),
            nowProvider = { 1_700_000_000_000L }
        )
        val saved = (repository.createAndScheduleAlarm(7, 0, "") as AlarmSaveResult.Success).alarm

        repository.onAlarmDismissed(saved.id)

        val alarm = repository.getAlarm(saved.id)!!
        assertFalse(alarm.isEnabled)
        assertEquals(0L, alarm.triggerAtMillis)
    }

    private class FakeAlarmLocalDataSource : AlarmLocalDataSource {
        private val items = MutableStateFlow<List<Alarm>>(emptyList())
        private val barcodeFlow = MutableStateFlow<String?>(null)
        override val alarmsFlow: Flow<List<Alarm>> = items
        override val registeredBarcodeFlow: Flow<String?> = barcodeFlow
        private val ringtoneFlow = MutableStateFlow<String?>(null)
        override val ringtoneUriFlow: Flow<String?> = ringtoneFlow

        override suspend fun getAllAlarms(): List<Alarm> = items.value

        override suspend fun getAlarmById(alarmId: Long): Alarm? =
            items.value.firstOrNull { it.id == alarmId }

        override suspend fun upsertAlarm(alarm: Alarm) {
            val updated = items.value.filterNot { it.id == alarm.id } + alarm
            items.value = updated.sortedWith(compareBy<Alarm> { it.hour }.thenBy { it.minute })
        }

        override suspend fun deleteAlarm(alarmId: Long) {
            items.value = items.value.filterNot { it.id == alarmId }
        }

        override suspend fun getRegisteredBarcode(): String? = barcodeFlow.value

        override suspend fun saveRegisteredBarcode(barcode: String?) {
            barcodeFlow.value = barcode?.trim()?.takeIf { it.isNotEmpty() }
        }

        override suspend fun getRingtoneUri(): String? = ringtoneFlow.value

        override suspend fun saveRingtoneUri(uri: String?) {
            ringtoneFlow.value = uri
        }
    }

    private class FakeAlarmScheduler : AlarmScheduler {
        val scheduledAlarms = mutableMapOf<Long, Long>()
        val cancelledIds = mutableListOf<Long>()

        override fun canScheduleExactAlarms(): Boolean = true

        override fun schedule(alarm: Alarm, triggerAtMillis: Long): Boolean {
            scheduledAlarms[alarm.id] = triggerAtMillis
            return true
        }

        override fun cancel(alarmId: Long) {
            scheduledAlarms.remove(alarmId)
            cancelledIds.add(alarmId)
        }
    }
}
