package com.example.sveglia.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.sveglia.data.model.Alarm
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException

private val Context.alarmDataStore: DataStore<Preferences> by preferencesDataStore(name = "alarms_prefs")

interface AlarmLocalDataSource {
    val alarmsFlow: Flow<List<Alarm>>
    val registeredBarcodeFlow: Flow<String?>
    suspend fun getAllAlarms(): List<Alarm>
    suspend fun getAlarmById(alarmId: Long): Alarm?
    suspend fun upsertAlarm(alarm: Alarm)
    suspend fun deleteAlarm(alarmId: Long)
    suspend fun getRegisteredBarcode(): String?
    suspend fun saveRegisteredBarcode(barcode: String?)
}

class DataStoreAlarmLocalDataSource(
    private val context: Context
) : AlarmLocalDataSource {

    private val dataFlow = context.alarmDataStore.data
        .catch { exception ->
            if (exception is IOException) {
                emit(emptyPreferences())
            } else {
                throw exception
            }
        }

    override val alarmsFlow: Flow<List<Alarm>> = dataFlow
        .map { preferences ->
            val rawJson = preferences[KEY_ALARMS_JSON].orEmpty()
            decodeAlarms(rawJson)
                .sortedWith(compareBy<Alarm> { it.hour }.thenBy { it.minute }.thenBy { it.id })
        }

    override val registeredBarcodeFlow: Flow<String?> = dataFlow
        .map { preferences ->
            preferences[KEY_REGISTERED_BARCODE]?.takeIf { it.isNotBlank() }
        }

    override suspend fun getAllAlarms(): List<Alarm> = alarmsFlow.first()

    override suspend fun getAlarmById(alarmId: Long): Alarm? =
        getAllAlarms().firstOrNull { it.id == alarmId }

    override suspend fun getRegisteredBarcode(): String? = registeredBarcodeFlow.first()

    override suspend fun saveRegisteredBarcode(barcode: String?) {
        val normalized = barcode?.trim()?.takeIf { it.isNotEmpty() }
        context.alarmDataStore.edit { preferences ->
            if (normalized == null) {
                preferences.remove(KEY_REGISTERED_BARCODE)
            } else {
                preferences[KEY_REGISTERED_BARCODE] = normalized
            }
        }
    }

    override suspend fun upsertAlarm(alarm: Alarm) {
        context.alarmDataStore.edit { preferences ->
            val current = decodeAlarms(preferences[KEY_ALARMS_JSON].orEmpty()).toMutableList()
            val index = current.indexOfFirst { it.id == alarm.id }
            if (index >= 0) {
                current[index] = alarm
            } else {
                current.add(alarm)
            }
            preferences[KEY_ALARMS_JSON] = encodeAlarms(current)
        }
    }

    override suspend fun deleteAlarm(alarmId: Long) {
        context.alarmDataStore.edit { preferences ->
            val current = decodeAlarms(preferences[KEY_ALARMS_JSON].orEmpty())
                .filterNot { it.id == alarmId }
            preferences[KEY_ALARMS_JSON] = encodeAlarms(current)
        }
    }

    private fun encodeAlarms(alarms: List<Alarm>): String {
        val jsonArray = JSONArray()
        alarms.forEach { alarm ->
            val item = JSONObject().apply {
                put(FIELD_ID, alarm.id)
                put(FIELD_HOUR, alarm.hour)
                put(FIELD_MINUTE, alarm.minute)
                put(FIELD_LABEL, alarm.label)
                put(FIELD_ENABLED, alarm.isEnabled)
                put(FIELD_TRIGGER_MILLIS, alarm.triggerAtMillis)
            }
            jsonArray.put(item)
        }
        return jsonArray.toString()
    }

    private fun decodeAlarms(rawJson: String): List<Alarm> {
        if (rawJson.isBlank()) return emptyList()
        return runCatching {
            val jsonArray = JSONArray(rawJson)
            buildList(jsonArray.length()) {
                for (i in 0 until jsonArray.length()) {
                    val obj = jsonArray.getJSONObject(i)
                    val hour = obj.getInt(FIELD_HOUR).coerceIn(0, 23)
                    val minute = obj.getInt(FIELD_MINUTE).coerceIn(0, 59)
                    add(
                        Alarm(
                            id = obj.getLong(FIELD_ID),
                            hour = hour,
                            minute = minute,
                            label = obj.optString(FIELD_LABEL, ""),
                            isEnabled = obj.optBoolean(FIELD_ENABLED, true),
                            triggerAtMillis = obj.optLong(FIELD_TRIGGER_MILLIS, 0L)
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private companion object {
        val KEY_ALARMS_JSON = stringPreferencesKey("alarms_json")
        val KEY_REGISTERED_BARCODE = stringPreferencesKey("registered_barcode")
        const val FIELD_ID = "id"
        const val FIELD_HOUR = "hour"
        const val FIELD_MINUTE = "minute"
        const val FIELD_LABEL = "label"
        const val FIELD_ENABLED = "isEnabled"
        const val FIELD_TRIGGER_MILLIS = "triggerAtMillis"
    }
}
