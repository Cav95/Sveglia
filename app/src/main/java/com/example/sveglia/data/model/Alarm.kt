package com.example.sveglia.data.model

import java.time.DayOfWeek
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * Rappresenta una sveglia configurata dall'utente.
 *
 * @property repeatDays giorni in cui la sveglia si ripete; vuoto = suona una sola volta.
 * @property snoozeCount quante volte la sveglia corrente è stata posticipata. Se > 0,
 * [triggerAtMillis] è l'orario del posticipo e non l'orario normale della sveglia.
 */
data class Alarm(
    val id: Long,
    val hour: Int,
    val minute: Int,
    val label: String = "",
    val isEnabled: Boolean = true,
    val triggerAtMillis: Long = 0L,
    val repeatDays: Set<DayOfWeek> = emptySet(),
    val snoozeCount: Int = 0
) {
    init {
        require(hour in 0..23) { "hour must be in 0..23, was $hour" }
        require(minute in 0..59) { "minute must be in 0..59, was $minute" }
        require(snoozeCount >= 0) { "snoozeCount must be >= 0, was $snoozeCount" }
    }

    val isRepeating: Boolean get() = repeatDays.isNotEmpty()

    val isSnoozed: Boolean get() = snoozeCount > 0

    val canSnooze: Boolean get() = snoozeCount < AlarmPolicy.MAX_SNOOZES
}

/**
 * Regole comuni per il comportamento delle sveglie.
 */
object AlarmPolicy {
    const val SNOOZE_MINUTES = 5
    const val MAX_SNOOZES = 3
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
     * Se [repeatDays] non è vuoto, considera solo quei giorni della settimana.
     */
    fun computeNextTriggerMillis(
        hour: Int,
        minute: Int,
        repeatDays: Set<DayOfWeek> = emptySet(),
        nowMillis: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault()
    ): Long {
        val now = ZonedDateTime.ofInstant(Instant.ofEpochMilli(nowMillis), zoneId)
        val today = now.toLocalDate()
        // 8 giorni: oggi (se l'orario è già passato) fino allo stesso giorno della settimana prossima.
        for (offset in 0L..7L) {
            val candidate = ZonedDateTime.of(
                today.plusDays(offset).atTime(hour, minute),
                zoneId
            )
            val dayMatches = repeatDays.isEmpty() || candidate.dayOfWeek in repeatDays
            if (dayMatches && candidate.isAfter(now)) {
                return candidate.toInstant().toEpochMilli()
            }
        }
        error("No trigger found for $hour:$minute on $repeatDays")
    }
}
