package com.example.sveglia.ui.main

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.sveglia.data.model.AlarmSaveResult
import com.example.sveglia.data.repository.AlarmRepository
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
import java.time.LocalTime

class AlarmViewModel(
    private val alarmRepository: AlarmRepository,
    initialTime: LocalTime = LocalTime.now().plusMinutes(1)
) : ViewModel() {

    private data class DraftState(
        val selectedHour: Int,
        val selectedMinute: Int,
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
        alarmRepository.registeredBarcode,
        draftState
    ) { alarms, registeredBarcode, draft ->
        AlarmUiState(
            alarms = alarms,
            registeredBarcode = registeredBarcode,
            selectedHour = draft.selectedHour,
            selectedMinute = draft.selectedMinute,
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

    fun onToggleTimeInputMode() {
        draftState.update { it.copy(useKeyboardTimeInput = !it.useKeyboardTimeInput) }
    }

    fun saveAlarm(hour: Int = draftState.value.selectedHour, minute: Int = draftState.value.selectedMinute) {
        if (draftState.value.isSaving) return
        val label = draftState.value.labelInput
        draftState.update { it.copy(isSaving = true) }
        viewModelScope.launch {
            try {
                when (val result = alarmRepository.createAndScheduleAlarm(hour, minute, label)) {
                    is AlarmSaveResult.Success -> {
                        draftState.update { it.copy(labelInput = "", isSaving = false) }
                        _events.emit(AlarmUiEvent.Saved(result.alarm.formattedTime()))
                    }
                }
            } finally {
                draftState.update { it.copy(isSaving = false) }
            }
        }
    }

    fun setAlarmEnabled(alarmId: Long, enabled: Boolean) {
        viewModelScope.launch {
            val result = alarmRepository.setAlarmEnabled(alarmId, enabled)
            if (result is AlarmSaveResult.Success) {
                if (enabled) {
                    _events.emit(AlarmUiEvent.Enabled(result.alarm.formattedTime()))
                } else {
                    _events.emit(AlarmUiEvent.Disabled)
                }
            }
        }
    }

    fun deleteAlarm(alarmId: Long) {
        viewModelScope.launch {
            alarmRepository.deleteAlarm(alarmId)
            _events.emit(AlarmUiEvent.Deleted)
        }
    }

    fun saveRegisteredBarcode(code: String) {
        val normalized = code.trim()
        if (normalized.isEmpty()) return
        viewModelScope.launch {
            alarmRepository.saveRegisteredBarcode(normalized)
            _events.emit(AlarmUiEvent.BarcodeSaved(normalized))
        }
    }

    fun clearRegisteredBarcode() {
        viewModelScope.launch {
            alarmRepository.saveRegisteredBarcode(null)
            _events.emit(AlarmUiEvent.BarcodeCleared)
        }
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
