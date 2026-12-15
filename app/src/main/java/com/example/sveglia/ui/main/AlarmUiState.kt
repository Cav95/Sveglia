package com.example.sveglia.ui.main

import com.example.sveglia.data.model.Alarm
import com.example.sveglia.data.model.DismissCode
import java.time.DayOfWeek

data class AlarmUiState(
    val alarms: List<Alarm> = emptyList(),
    /** Barcode or NFC tag needed to dismiss alarms; null means alarms are dismissed normally. */
    val registeredCode: DismissCode? = null,
    /** Chosen alarm sound; null means the system default alarm sound. */
    val ringtoneUri: String? = null,
    val selectedHour: Int = 7,
    val selectedMinute: Int = 30,
    val selectedRepeatDays: Set<DayOfWeek> = emptySet(),
    val labelInput: String = "",
    val useKeyboardTimeInput: Boolean = false,
    val isSaving: Boolean = false,
    /** True until the first alarms/dismiss code values have been read from storage. */
    val isLoading: Boolean = false
) {
    val nextActiveAlarm: Alarm?
        get() = alarms
            .filter { it.isEnabled && it.triggerAtMillis > 0L }
            .minByOrNull { it.triggerAtMillis }
}

sealed interface AlarmUiEvent {
    data class Saved(val hour: Int, val minute: Int) : AlarmUiEvent
    data class Enabled(val hour: Int, val minute: Int) : AlarmUiEvent
    data object Disabled : AlarmUiEvent
    data object Deleted : AlarmUiEvent
    data class CodeSaved(val code: DismissCode) : AlarmUiEvent
    data object RingtoneSaved : AlarmUiEvent
    data object Error : AlarmUiEvent
}
