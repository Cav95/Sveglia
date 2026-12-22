package com.example.sveglia

import com.example.sveglia.data.model.Alarm
import com.example.sveglia.data.model.AlarmSaveResult
import com.example.sveglia.data.model.DismissCode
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
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Test
import java.io.IOException
import java.time.DayOfWeek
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
        assertEquals(8, state.alarms.first().hour)
        assertEquals(15, state.alarms.first().minute)
        assertEquals("Riunione", state.alarms.first().label)
        assertEquals("", state.labelInput)
        assertEquals(listOf(AlarmUiEvent.Saved(8, 15)), collectedEvents)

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
    fun `saveRegisteredCode updates uiState and emits CodeSaved event`() = runTest(testDispatcher) {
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

        val barcode = DismissCode.barcode("  8001234567890  ")!!
        viewModel.saveRegisteredCode(barcode)
        advanceUntilIdle()

        assertEquals("8001234567890", viewModel.uiState.first().registeredCode?.value)
        assertEquals(listOf(AlarmUiEvent.CodeSaved(barcode)), collectedEvents)

        val tag = DismissCode.nfcTag(byteArrayOf(0x04, 0x11))!!
        viewModel.saveRegisteredCode(tag)
        advanceUntilIdle()

        // Only one code at a time: the NFC tag replaces the barcode.
        assertEquals(tag, viewModel.uiState.first().registeredCode)

        collectJob.cancel()
        stateJob.cancel()
    }

    @Test
    fun `saveAlarm passes selected repeat days and resets them`() = runTest(testDispatcher) {
        val repository = FakeAlarmRepository()
        val viewModel = AlarmViewModel(
            alarmRepository = repository,
            initialTime = LocalTime.of(7, 30)
        )
        val stateJob = launch {
            viewModel.uiState.collect {}
        }

        viewModel.onRepeatDayToggled(DayOfWeek.MONDAY)
        viewModel.onRepeatDayToggled(DayOfWeek.FRIDAY)
        viewModel.onRepeatDayToggled(DayOfWeek.MONDAY)
        advanceUntilIdle()
        assertEquals(setOf(DayOfWeek.FRIDAY), viewModel.uiState.value.selectedRepeatDays)

        viewModel.saveAlarm()
        advanceUntilIdle()

        assertEquals(setOf(DayOfWeek.FRIDAY), viewModel.uiState.value.alarms.single().repeatDays)
        assertEquals(emptySet<DayOfWeek>(), viewModel.uiState.value.selectedRepeatDays)
        stateJob.cancel()
    }

    @Test
    fun `repository failure emits Error event and clears saving state`() = runTest(testDispatcher) {
        val repository = FakeAlarmRepository(failOnSave = true)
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

        viewModel.onLabelChanged("Riunione")
        viewModel.saveAlarm()
        advanceUntilIdle()

        assertEquals(listOf(AlarmUiEvent.Error), collectedEvents)
        assertFalse(viewModel.uiState.value.isSaving)
        assertEquals("Riunione", viewModel.uiState.value.labelInput)

        collectJob.cancel()
        stateJob.cancel()
    }

    @Test
    fun `onRingtonePicked saves uri and emits RingtoneSaved`() = runTest(testDispatcher) {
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

        viewModel.onRingtonePicked("content://media/internal/audio/media/42")
        advanceUntilIdle()

        assertEquals("content://media/internal/audio/media/42", viewModel.uiState.value.ringtoneUri)
        assertEquals(listOf(AlarmUiEvent.RingtoneSaved), collectedEvents)

        collectJob.cancel()
        stateJob.cancel()
    }

    private class FakeAlarmRepository(
        private val failOnSave: Boolean = false
    ) : AlarmRepository {
        private val items = MutableStateFlow<List<Alarm>>(emptyList())
        private val codeFlow = MutableStateFlow<DismissCode?>(null)
        private val ringtoneFlow = MutableStateFlow<String?>(null)
        private var nextId = 1L

        override val alarms: Flow<List<Alarm>> = items
        override val registeredCode: Flow<DismissCode?> = codeFlow
        override val ringtoneUri: Flow<String?> = ringtoneFlow

        override fun canScheduleExactAlarms(): Boolean = true

        override suspend fun getAlarm(alarmId: Long): Alarm? =
            items.value.firstOrNull { it.id == alarmId }

        override suspend fun createAndScheduleAlarm(
            hour: Int,
            minute: Int,
            label: String,
            repeatDays: Set<DayOfWeek>
        ): AlarmSaveResult {
            if (failOnSave) throw IOException("disk full")
            val alarm = Alarm(
                id = nextId++,
                hour = hour,
                minute = minute,
                label = label.trim(),
                isEnabled = true,
                triggerAtMillis = 1_000_000L,
                repeatDays = repeatDays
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

        override suspend fun onAlarmDismissed(alarmId: Long) = Unit

        override suspend fun snoozeAlarm(alarmId: Long, delayMinutes: Int): Long? = null

        override suspend fun rescheduleEnabledAlarms() = Unit

        override suspend fun getRegisteredCode(): DismissCode? = codeFlow.value

        override suspend fun saveRegisteredCode(code: DismissCode?) {
            codeFlow.value = code
        }

        override suspend fun isCodeMatching(scannedCode: DismissCode?, nfcSupported: Boolean): Boolean {
            val expected = codeFlow.value ?: return true
            return scannedCode == expected
        }

        override suspend fun getRingtoneUri(): String? = ringtoneFlow.value

        override suspend fun saveRingtoneUri(uri: String?) {
            ringtoneFlow.value = uri
        }
    }
}
