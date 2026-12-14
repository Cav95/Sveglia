package com.example.sveglia

import com.example.sveglia.data.model.Alarm
import com.example.sveglia.data.model.AlarmSaveResult
import com.example.sveglia.data.repository.AlarmRepository
import com.example.sveglia.ui.main.AlarmUiEvent
import com.example.sveglia.ui.main.AlarmViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import java.time.LocalTime

@OptIn(ExperimentalCoroutinesApi::class)
class AlarmViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `saveAlarm persists alarm clears label and emits Saved event`() = runTest(testDispatcher) {
        val repository = FakeAlarmRepository()
        val viewModel = AlarmViewModel(
            alarmRepository = repository,
            initialTime = LocalTime.of(7, 30)
        )

        val collectedEvents = mutableListOf<AlarmUiEvent>()
        val collectJob = launch {
            viewModel.events.collect { collectedEvents.add(it) }
        }
        val stateJob = launch {
            viewModel.uiState.collect {}
        }

        viewModel.onTimeChanged(8, 15)
        viewModel.onLabelChanged("Riunione")
        viewModel.saveAlarm()
        advanceUntilIdle()

        val state = viewModel.uiState.first()
        assertEquals(1, state.alarms.size)
        assertEquals("08:15", state.alarms.first().formattedTime())
        assertEquals("Riunione", state.alarms.first().label)
        assertEquals("", state.labelInput)
        assertEquals(listOf(AlarmUiEvent.Saved("08:15")), collectedEvents)

        collectJob.cancel()
        stateJob.cancel()
    }

    @Test
    fun `uiState is loading until storage emits`() = runTest(testDispatcher) {
        val viewModel = AlarmViewModel(
            alarmRepository = FakeAlarmRepository(),
            initialTime = LocalTime.of(7, 30)
        )
        assertEquals(true, viewModel.uiState.value.isLoading)

        val stateJob = launch {
            viewModel.uiState.collect {}
        }
        advanceUntilIdle()

        assertEquals(false, viewModel.uiState.value.isLoading)
        stateJob.cancel()
    }

    @Test
    fun `saveRegisteredBarcode updates uiState and emits BarcodeSaved event`() = runTest(testDispatcher) {
        val repository = FakeAlarmRepository()
        val viewModel = AlarmViewModel(
            alarmRepository = repository,
            initialTime = LocalTime.of(7, 30)
        )

        val collectedEvents = mutableListOf<AlarmUiEvent>()
        val collectJob = launch {
            viewModel.events.collect { collectedEvents.add(it) }
        }
        val stateJob = launch {
            viewModel.uiState.collect {}
        }

        viewModel.saveRegisteredBarcode("  8001234567890  ")
        advanceUntilIdle()

        assertEquals("8001234567890", viewModel.uiState.first().registeredBarcode)
        assertEquals(listOf(AlarmUiEvent.BarcodeSaved("8001234567890")), collectedEvents)

        viewModel.clearRegisteredBarcode()
        advanceUntilIdle()

        assertEquals(null, viewModel.uiState.first().registeredBarcode)
        assertEquals(
            listOf(
                AlarmUiEvent.BarcodeSaved("8001234567890"),
                AlarmUiEvent.BarcodeCleared
            ),
            collectedEvents
        )

        collectJob.cancel()
        stateJob.cancel()
    }

    private class FakeAlarmRepository : AlarmRepository {
        private val items = MutableStateFlow<List<Alarm>>(emptyList())
        private val barcodeFlow = MutableStateFlow<String?>(null)
        private var nextId = 1L

        override val alarms: Flow<List<Alarm>> = items
        override val registeredBarcode: Flow<String?> = barcodeFlow

        override fun canScheduleExactAlarms(): Boolean = true

        override suspend fun createAndScheduleAlarm(
            hour: Int,
            minute: Int,
            label: String
        ): AlarmSaveResult {
            val alarm = Alarm(
                id = nextId++,
                hour = hour,
                minute = minute,
                label = label.trim(),
                isEnabled = true,
                triggerAtMillis = 1_000_000L
            )
            items.value = items.value + alarm
            return AlarmSaveResult.Success(alarm)
        }

        override suspend fun setAlarmEnabled(alarmId: Long, enabled: Boolean): AlarmSaveResult? {
            val current = items.value.firstOrNull { it.id == alarmId } ?: return null
            val updated = current.copy(
                isEnabled = enabled,
                triggerAtMillis = if (enabled) 1_000_000L else 0L
            )
            items.value = items.value.map { if (it.id == alarmId) updated else it }
            return AlarmSaveResult.Success(updated)
        }

        override suspend fun updateAlarm(alarm: Alarm): AlarmSaveResult =
            AlarmSaveResult.Success(alarm)

        override suspend fun deleteAlarm(alarmId: Long) {
            items.value = items.value.filterNot { it.id == alarmId }
        }

        override suspend fun disableAlarmAfterRing(alarmId: Long) = Unit

        override suspend fun snoozeAlarm(alarmId: Long, delayMinutes: Int): Long? = null

        override suspend fun rescheduleEnabledAlarms() = Unit

        override suspend fun getRegisteredBarcode(): String? = barcodeFlow.value

        override suspend fun saveRegisteredBarcode(barcode: String?) {
            barcodeFlow.value = barcode?.trim()?.takeIf { it.isNotEmpty() }
        }

        override suspend fun isBarcodeMatching(scannedCode: String): Boolean {
            val expected = barcodeFlow.value ?: return true
            return scannedCode.trim() == expected
        }
    }
}
