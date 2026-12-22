package com.example.sveglia.ui.main

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.sveglia.data.model.Alarm
import com.example.sveglia.data.model.AlarmSaveResult
import com.example.sveglia.data.model.DismissCode
import com.example.sveglia.data.repository.AlarmRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.LocalTime

class AlarmViewModel(
    private val alarmRepository: AlarmRepository,
    initialTime: LocalTime = LocalTime.now().plusMinutes(1)
) : ViewModel() {

    private data class DraftState(
        val selectedHour: Int,
        val selectedMinute: Int,
        val selectedRepeatDays: Set<DayOfWeek> = emptySet(),
        val labelInput: String = "",
        val useKeyboardTimeInput: Boolean = false,
        val isSaving: Boolean = false
    )

    private val draftState = MutableStateFlow(
        DraftState(
            selectedHour = initialTime.hour,
            selectedMinute = initialTime.minute
        )
    )

    private val _events = MutableSharedFlow<AlarmUiEvent>(extraBufferCapacity = 4)
    val events: SharedFlow<AlarmUiEvent> = _events.asSharedFlow()

    val uiState: StateFlow<AlarmUiState> = combine(
        alarmRepository.alarms,
        alarmRepository.registeredCode,
        alarmRepository.ringtoneUri,
        draftState
    ) { alarms, registeredCode, ringtoneUri, draft ->
        AlarmUiState(
            alarms = alarms,
            registeredCode = registeredCode,
            ringtoneUri = ringtoneUri,
            selectedHour = draft.selectedHour,
            selectedMinute = draft.selectedMinute,
            selectedRepeatDays = draft.selectedRepeatDays,
            labelInput = draft.labelInput,
            useKeyboardTimeInput = draft.useKeyboardTimeInput,
            isSaving = draft.isSaving
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = AlarmUiState(
            selectedHour = initialTime.hour,
            selectedMinute = initialTime.minute,
            isLoading = true
        )
    )

    fun onTimeChanged(hour: Int, minute: Int) {
        draftState.update {
            it.copy(
                selectedHour = hour.coerceIn(0, 23),
                selectedMinute = minute.coerceIn(0, 59)
            )
        }
    }

    fun onLabelChanged(label: String) {
        draftState.update { it.copy(labelInput = label.take(40)) }
    }

    fun onRepeatDayToggled(day: DayOfWeek) {
        draftState.update { draft ->
            val days = draft.selectedRepeatDays
            draft.copy(selectedRepeatDays = if (day in days) days - day else days + day)
        }
    }

    fun onToggleTimeInputMode() {
        draftState.update { it.copy(useKeyboardTimeInput = !it.useKeyboardTimeInput) }
    }

    fun saveAlarm(hour: Int = draftState.value.selectedHour, minute: Int = draftState.value.selectedMinute) {
        val draft = draftState.value
        if (draft.isSaving) return
        draftState.update { it.copy(isSaving = true) }
        launchSafely(onFinally = { draftState.update { it.copy(isSaving = false) } }) {
            val alarm = alarmRepository.createAndScheduleAlarm(
                hour = hour,
                minute = minute,
                label = draft.labelInput,
                repeatDays = draft.selectedRepeatDays
            ).alarm
            draftState.update { it.copy(labelInput = "", selectedRepeatDays = emptySet()) }
            _events.emit(AlarmUiEvent.Saved(alarm.hour, alarm.minute))
        }
    }

    fun setAlarmEnabled(alarmId: Long, enabled: Boolean) {
        launchSafely {
            val alarm = alarmRepository.setAlarmEnabled(alarmId, enabled)?.alarm ?: return@launchSafely
            if (enabled) {
                _events.emit(AlarmUiEvent.Enabled(alarm.hour, alarm.minute))
            } else {
                _events.emit(AlarmUiEvent.Disabled)
            }
        }
    }

    fun deleteAlarm(alarmId: Long) {
        launchSafely {
            alarmRepository.deleteAlarm(alarmId)
            _events.emit(AlarmUiEvent.Deleted)
        }
    }

    /** Registers [code] as the only dismiss code, replacing any barcode or NFC tag saved before. */
    fun saveRegisteredCode(code: DismissCode) {
        launchSafely {
            alarmRepository.saveRegisteredCode(code)
            _events.emit(AlarmUiEvent.CodeSaved(code))
        }
    }

    /** [uri] null means "use the system default alarm sound". */
    fun onRingtonePicked(uri: String?) {
        launchSafely {
            alarmRepository.saveRingtoneUri(uri)
            _events.emit(AlarmUiEvent.RingtoneSaved)
        }
    }

    /** Runs [block]; a failure is reported to the UI as [AlarmUiEvent.Error] instead of crashing. */
    private fun launchSafely(
        onFinally: () -> Unit = {},
        block: suspend () -> Unit
    ): Job = viewModelScope.launch {
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _events.emit(AlarmUiEvent.Error)
        } finally {
            onFinally()
        }
    }

    private val AlarmSaveResult.alarm: Alarm
        get() = when (this) {
            is AlarmSaveResult.Success -> alarm
        }

    companion object {
        fun factory(alarmRepository: AlarmRepository): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    if (modelClass.isAssignableFrom(AlarmViewModel::class.java)) {
                        return AlarmViewModel(alarmRepository) as T
                    }
                    throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
                }
            }
    }
}
