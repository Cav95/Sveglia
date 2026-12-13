package com.example.sveglia.data.model

import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * Rappresenta una sveglia configurata dall'utente.
 */
data class Alarm(
    val id: Long,
    val hour: Int,
    val minute: Int,
    val label: String = "",
    val isEnabled: Boolean = true,
    val triggerAtMillis: Long = 0L
) {
    init {
        require(hour in 0..23) { "L'ora deve essere compresa tra 0 e 23" }
        require(minute in 0..59) { "I minuti devono essere compresi tra 0 e 59" }
    }

    fun formattedTime(): String = "%02d:%02d".format(hour, minute)
}

/**
 * Esito della pianificazione di una sveglia nel sistema.
 */
sealed interface AlarmSaveResult {
    data class Success(val alarm: Alarm, val exactPermissionMissing: Boolean = false) : AlarmSaveResult
}

object AlarmTimeCalculator {
    /**
     * Calcola il prossimo istante (epoch millis) in cui la sveglia deve suonare
     * per l'orario [hour]:[minute] a partire da [nowMillis].
     */
    fun computeNextTriggerMillis(
        hour: Int,
        minute: Int,
        nowMillis: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault()
    ): Long {
        val now = ZonedDateTime.ofInstant(Instant.ofEpochMilli(nowMillis), zoneId)
        var target = now
            .withHour(hour)
            .withMinute(minute)
            .withSecond(0)
            .withNano(0)

        if (!target.isAfter(now)) {
            target = target.plusDays(1)
        }
        return target.toInstant().toEpochMilli()
    }
}
