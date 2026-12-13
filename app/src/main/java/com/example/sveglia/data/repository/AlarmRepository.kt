package com.example.sveglia.data.repository

import com.example.sveglia.data.local.AlarmLocalDataSource
import com.example.sveglia.data.model.Alarm
import com.example.sveglia.data.model.AlarmSaveResult
import com.example.sveglia.data.model.AlarmTimeCalculator
import com.example.sveglia.data.scheduler.AlarmScheduler
import kotlinx.coroutines.flow.Flow

interface AlarmRepository {
    val alarms: Flow<List<Alarm>>
    val registeredBarcode: Flow<String?>
    fun canScheduleExactAlarms(): Boolean
    suspend fun createAndScheduleAlarm(hour: Int, minute: Int, label: String): AlarmSaveResult
    suspend fun setAlarmEnabled(alarmId: Long, enabled: Boolean): AlarmSaveResult?
    suspend fun updateAlarm(alarm: Alarm): AlarmSaveResult
    suspend fun deleteAlarm(alarmId: Long)
    suspend fun disableAlarmAfterRing(alarmId: Long)
    suspend fun snoozeAlarm(alarmId: Long, delayMinutes: Int = 5): Long?
    suspend fun rescheduleEnabledAlarms()
    suspend fun getRegisteredBarcode(): String?
    suspend fun saveRegisteredBarcode(barcode: String?)
    suspend fun isBarcodeMatching(scannedCode: String): Boolean
}

class AlarmRepositoryImpl(
    private val localDataSource: AlarmLocalDataSource,
    private val alarmScheduler: AlarmScheduler,
    private val nowProvider: () -> Long = { System.currentTimeMillis() }
) : AlarmRepository {

    override val alarms: Flow<List<Alarm>> = localDataSource.alarmsFlow
    override val registeredBarcode: Flow<String?> = localDataSource.registeredBarcodeFlow

    override fun canScheduleExactAlarms(): Boolean = alarmScheduler.canScheduleExactAlarms()

    override suspend fun createAndScheduleAlarm(
        hour: Int,
        minute: Int,
        label: String
    ): AlarmSaveResult {
        val now = nowProvider()
        val triggerAtMillis = AlarmTimeCalculator.computeNextTriggerMillis(
            hour = hour,
            minute = minute,
            nowMillis = now
        )
        val alarm = Alarm(
            id = generateAlarmId(now),
            hour = hour,
            minute = minute,
            label = label.trim(),
            isEnabled = true,
            triggerAtMillis = triggerAtMillis
        )
        localDataSource.upsertAlarm(alarm)
        val exactScheduled = alarmScheduler.schedule(alarm, triggerAtMillis)
        return AlarmSaveResult.Success(
            alarm = alarm,
            exactPermissionMissing = !exactScheduled
        )
    }

    override suspend fun setAlarmEnabled(alarmId: Long, enabled: Boolean): AlarmSaveResult? {
        val existing = localDataSource.getAlarmById(alarmId) ?: return null
        return if (enabled) {
            val triggerAtMillis = AlarmTimeCalculator.computeNextTriggerMillis(
                hour = existing.hour,
                minute = existing.minute,
                nowMillis = nowProvider()
            )
            val updated = existing.copy(isEnabled = true, triggerAtMillis = triggerAtMillis)
            localDataSource.upsertAlarm(updated)
            val exactScheduled = alarmScheduler.schedule(updated, triggerAtMillis)
            AlarmSaveResult.Success(
                alarm = updated,
                exactPermissionMissing = !exactScheduled
            )
        } else {
            val updated = existing.copy(isEnabled = false, triggerAtMillis = 0L)
            localDataSource.upsertAlarm(updated)
            alarmScheduler.cancel(alarmId)
            AlarmSaveResult.Success(alarm = updated)
        }
    }

    override suspend fun updateAlarm(alarm: Alarm): AlarmSaveResult {
        val updated = if (alarm.isEnabled) {
            val triggerAtMillis = AlarmTimeCalculator.computeNextTriggerMillis(
                hour = alarm.hour,
                minute = alarm.minute,
                nowMillis = nowProvider()
            )
            alarm.copy(label = alarm.label.trim(), triggerAtMillis = triggerAtMillis)
        } else {
            alarm.copy(label = alarm.label.trim(), triggerAtMillis = 0L)
        }

        localDataSource.upsertAlarm(updated)
        val exactScheduled = if (updated.isEnabled) {
            alarmScheduler.schedule(updated, updated.triggerAtMillis)
        } else {
            alarmScheduler.cancel(updated.id)
            true
        }
        return AlarmSaveResult.Success(
            alarm = updated,
            exactPermissionMissing = updated.isEnabled && !exactScheduled
        )
    }

    override suspend fun deleteAlarm(alarmId: Long) {
        alarmScheduler.cancel(alarmId)
        localDataSource.deleteAlarm(alarmId)
    }

    override suspend fun disableAlarmAfterRing(alarmId: Long) {
        val existing = localDataSource.getAlarmById(alarmId) ?: return
        localDataSource.upsertAlarm(existing.copy(isEnabled = false, triggerAtMillis = 0L))
    }

    override suspend fun snoozeAlarm(alarmId: Long, delayMinutes: Int): Long? {
        val existing = localDataSource.getAlarmById(alarmId) ?: return null
        val triggerAtMillis = nowProvider() + delayMinutes * 60_000L
        val snoozed = existing.copy(isEnabled = true, triggerAtMillis = triggerAtMillis)
        localDataSource.upsertAlarm(snoozed)
        alarmScheduler.schedule(snoozed, triggerAtMillis)
        return triggerAtMillis
    }

    override suspend fun rescheduleEnabledAlarms() {
        val now = nowProvider()
        localDataSource.getAllAlarms()
            .filter { it.isEnabled }
            .forEach { alarm ->
                val triggerAtMillis = AlarmTimeCalculator.computeNextTriggerMillis(
                    hour = alarm.hour,
                    minute = alarm.minute,
                    nowMillis = now
                )
                val refreshed = alarm.copy(triggerAtMillis = triggerAtMillis)
                localDataSource.upsertAlarm(refreshed)
                alarmScheduler.schedule(refreshed, triggerAtMillis)
            }
    }

    override suspend fun getRegisteredBarcode(): String? =
        localDataSource.getRegisteredBarcode()

    override suspend fun saveRegisteredBarcode(barcode: String?) {
        localDataSource.saveRegisteredBarcode(barcode)
    }

    override suspend fun isBarcodeMatching(scannedCode: String): Boolean {
        val registered = localDataSource.getRegisteredBarcode()
        if (registered.isNullOrBlank()) return true
        return scannedCode.trim() == registered
    }

    private fun generateAlarmId(now: Long): Long {
        val randomSuffix = (0..999).random()
        return now * 1000L + randomSuffix
    }
}
