package com.example.sveglia.ui.main

import com.example.sveglia.data.model.Alarm

data class AlarmUiState(
    val alarms: List<Alarm> = emptyList(),
    val registeredBarcode: String? = null,
    val selectedHour: Int = 7,
    val selectedMinute: Int = 30,
    val labelInput: String = "",
    val useKeyboardTimeInput: Boolean = false,
    val isSaving: Boolean = false,
    /** True until the first alarms/barcode values have been read from storage. */
    val isLoading: Boolean = false
) {
    val nextActiveAlarm: Alarm?
        get() = alarms
            .filter { it.isEnabled && it.triggerAtMillis > 0L }
            .minByOrNull { it.triggerAtMillis }
}

sealed interface AlarmUiEvent {
    data class Saved(val formattedTime: String) : AlarmUiEvent
    data class Enabled(val formattedTime: String) : AlarmUiEvent
    data object Disabled : AlarmUiEvent
    data object Deleted : AlarmUiEvent
    data class BarcodeSaved(val code: String) : AlarmUiEvent
    data object BarcodeCleared : AlarmUiEvent
}
