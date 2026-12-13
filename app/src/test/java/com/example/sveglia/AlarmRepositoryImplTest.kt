package com.example.sveglia

import com.example.sveglia.data.local.AlarmLocalDataSource
import com.example.sveglia.data.model.Alarm
import com.example.sveglia.data.model.AlarmSaveResult
import com.example.sveglia.data.repository.AlarmRepositoryImpl
import com.example.sveglia.data.scheduler.AlarmScheduler
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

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

    private class FakeAlarmLocalDataSource : AlarmLocalDataSource {
        private val items = MutableStateFlow<List<Alarm>>(emptyList())
        private val barcodeFlow = MutableStateFlow<String?>(null)
        override val alarmsFlow: Flow<List<Alarm>> = items
        override val registeredBarcodeFlow: Flow<String?> = barcodeFlow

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
