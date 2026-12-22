package com.example.sveglia.data.repository

import com.example.sveglia.data.local.AlarmLocalDataSource
import com.example.sveglia.data.model.Alarm
import com.example.sveglia.data.model.AlarmPolicy
import com.example.sveglia.data.model.AlarmSaveResult
import com.example.sveglia.data.model.AlarmTimeCalculator
import com.example.sveglia.data.model.DismissCode
import com.example.sveglia.data.model.enforceable
import com.example.sveglia.data.scheduler.AlarmScheduler
import kotlinx.coroutines.flow.Flow
import java.time.DayOfWeek

interface AlarmRepository {
    val alarms: Flow<List<Alarm>>
    val registeredCode: Flow<DismissCode?>
    val ringtoneUri: Flow<String?>
    fun canScheduleExactAlarms(): Boolean
    suspend fun getAlarm(alarmId: Long): Alarm?
    suspend fun createAndScheduleAlarm(
        hour: Int,
        minute: Int,
        label: String,
        repeatDays: Set<DayOfWeek> = emptySet()
    ): AlarmSaveResult
    suspend fun setAlarmEnabled(alarmId: Long, enabled: Boolean): AlarmSaveResult?
    suspend fun updateAlarm(alarm: Alarm): AlarmSaveResult
    suspend fun deleteAlarm(alarmId: Long)

    /** Called when a ringing alarm is dismissed: repeating alarms move to their next day, others turn off. */
    suspend fun onAlarmDismissed(alarmId: Long)

    /**
     * Postpones a ringing alarm. Returns the new trigger time, or null if the alarm does not
     * exist or has already been snoozed [AlarmPolicy.MAX_SNOOZES] times.
     */
    suspend fun snoozeAlarm(alarmId: Long, delayMinutes: Int = AlarmPolicy.SNOOZE_MINUTES): Long?
    suspend fun rescheduleEnabledAlarms()
    suspend fun getRegisteredCode(): DismissCode?

    /** Registers [code] (barcode or NFC tag) as the only dismiss code; null removes it. */
    suspend fun saveRegisteredCode(code: DismissCode?)

    /**
     * True if [scannedCode] may dismiss an alarm: it matches the registered code (same type and
     * value), or no code is required. A registered NFC tag is not required when
     * [nfcSupported] is false, so the alarm can still be turned off.
     */
    suspend fun isCodeMatching(scannedCode: DismissCode?, nfcSupported: Boolean): Boolean
    suspend fun getRingtoneUri(): String?
    suspend fun saveRingtoneUri(uri: String?)
}

class AlarmRepositoryImpl(
    private val localDataSource: AlarmLocalDataSource,
    private val alarmScheduler: AlarmScheduler,
    private val nowProvider: () -> Long = { System.currentTimeMillis() }
) : AlarmRepository {

    override val alarms: Flow<List<Alarm>> = localDataSource.alarmsFlow
    override val registeredCode: Flow<DismissCode?> = localDataSource.registeredCodeFlow
    override val ringtoneUri: Flow<String?> = localDataSource.ringtoneUriFlow

    override fun canScheduleExactAlarms(): Boolean = alarmScheduler.canScheduleExactAlarms()

    override suspend fun getAlarm(alarmId: Long): Alarm? = localDataSource.getAlarmById(alarmId)

    override suspend fun createAndScheduleAlarm(
        hour: Int,
        minute: Int,
        label: String,
        repeatDays: Set<DayOfWeek>
    ): AlarmSaveResult {
        val now = nowProvider()
        val alarm = Alarm(
            id = generateAlarmId(now),
            hour = hour,
            minute = minute,
            label = label.trim(),
            isEnabled = true,
            repeatDays = repeatDays
        )
        return scheduleNextOccurrence(alarm, now)
    }

    override suspend fun setAlarmEnabled(alarmId: Long, enabled: Boolean): AlarmSaveResult? {
        val existing = localDataSource.getAlarmById(alarmId) ?: return null
        return if (enabled) {
            scheduleNextOccurrence(existing.copy(isEnabled = true), nowProvider())
        } else {
            AlarmSaveResult.Success(alarm = disable(existing))
        }
    }

    override suspend fun updateAlarm(alarm: Alarm): AlarmSaveResult {
        val trimmed = alarm.copy(label = alarm.label.trim())
        return if (trimmed.isEnabled) {
            scheduleNextOccurrence(trimmed, nowProvider())
        } else {
            AlarmSaveResult.Success(alarm = disable(trimmed))
        }
    }

    override suspend fun deleteAlarm(alarmId: Long) {
        alarmScheduler.cancel(alarmId)
        localDataSource.deleteAlarm(alarmId)
    }

    override suspend fun onAlarmDismissed(alarmId: Long) {
        val existing = localDataSource.getAlarmById(alarmId) ?: return
        if (existing.isRepeating) {
            scheduleNextOccurrence(existing, nowProvider())
        } else {
            disable(existing)
        }
    }

    override suspend fun snoozeAlarm(alarmId: Long, delayMinutes: Int): Long? {
        val existing = localDataSource.getAlarmById(alarmId) ?: return null
        if (!existing.canSnooze) return null
        val triggerAtMillis = nowProvider() + delayMinutes * 60_000L
        val snoozed = existing.copy(
            isEnabled = true,
            triggerAtMillis = triggerAtMillis,
            snoozeCount = existing.snoozeCount + 1
        )
        localDataSource.upsertAlarm(snoozed)
        alarmScheduler.schedule(snoozed, triggerAtMillis)
        return triggerAtMillis
    }

    override suspend fun rescheduleEnabledAlarms() {
        val now = nowProvider()
        localDataSource.getAllAlarms()
            .filter { it.isEnabled }
            .forEach { alarm ->
                if (alarm.isSnoozed && alarm.triggerAtMillis > now) {
                    // Keep a pending snooze: it is an absolute time, not a time of day.
                    alarmScheduler.schedule(alarm, alarm.triggerAtMillis)
                } else {
                    scheduleNextOccurrence(alarm, now)
                }
            }
    }

    override suspend fun getRegisteredCode(): DismissCode? =
        localDataSource.getRegisteredCode()

    override suspend fun saveRegisteredCode(code: DismissCode?) {
        localDataSource.saveRegisteredCode(code)
    }

    override suspend fun isCodeMatching(scannedCode: DismissCode?, nfcSupported: Boolean): Boolean {
        val required = localDataSource.getRegisteredCode().enforceable(nfcSupported) ?: return true
        return scannedCode == required
    }

    override suspend fun getRingtoneUri(): String? = localDataSource.getRingtoneUri()

    override suspend fun saveRingtoneUri(uri: String?) {
        localDataSource.saveRingtoneUri(uri)
    }

    /** Saves [alarm] as enabled at its next regular time (clearing any snooze) and schedules it. */
    private suspend fun scheduleNextOccurrence(alarm: Alarm, now: Long): AlarmSaveResult.Success {
        val triggerAtMillis = AlarmTimeCalculator.computeNextTriggerMillis(
            hour = alarm.hour,
            minute = alarm.minute,
            repeatDays = alarm.repeatDays,
            nowMillis = now
        )
        val scheduled = alarm.copy(
            isEnabled = true,
            triggerAtMillis = triggerAtMillis,
            snoozeCount = 0
        )
        localDataSource.upsertAlarm(scheduled)
        val exactScheduled = alarmScheduler.schedule(scheduled, triggerAtMillis)
        return AlarmSaveResult.Success(
            alarm = scheduled,
            exactPermissionMissing = !exactScheduled
        )
    }

    private suspend fun disable(alarm: Alarm): Alarm {
        val disabled = alarm.copy(isEnabled = false, triggerAtMillis = 0L, snoozeCount = 0)
        localDataSource.upsertAlarm(disabled)
        alarmScheduler.cancel(alarm.id)
        return disabled
    }

    private fun generateAlarmId(now: Long): Long {
        val randomSuffix = (0..999).random()
        return now * 1000L + randomSuffix
    }
}
