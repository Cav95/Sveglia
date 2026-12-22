package com.example.sveglia.data.local

import android.content.Context
import android.os.UserManager
import android.util.Log
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStoreFile
import com.example.sveglia.data.model.Alarm
import com.example.sveglia.data.model.DismissCode
import com.example.sveglia.data.model.DismissCodeType
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.IOException
import java.time.DayOfWeek

interface AlarmLocalDataSource {
    val alarmsFlow: Flow<List<Alarm>>
    val registeredCodeFlow: Flow<DismissCode?>
    val ringtoneUriFlow: Flow<String?>
    suspend fun getAllAlarms(): List<Alarm>
    suspend fun getAlarmById(alarmId: Long): Alarm?
    suspend fun upsertAlarm(alarm: Alarm)
    suspend fun deleteAlarm(alarmId: Long)
    suspend fun getRegisteredCode(): DismissCode?

    /** Replaces the registered code (barcode or NFC tag); null removes it. */
    suspend fun saveRegisteredCode(code: DismissCode?)
    suspend fun getRingtoneUri(): String?
    suspend fun saveRingtoneUri(uri: String?)
}

class DataStoreAlarmLocalDataSource(
    private val dataStore: DataStore<Preferences>
) : AlarmLocalDataSource {

    private val dataFlow = dataStore.data
        .catch { exception ->
            if (exception is IOException) {
                Log.e(TAG, "Unable to read alarm storage", exception)
                emit(emptyPreferences())
            } else {
                throw exception
            }
        }

    override val alarmsFlow: Flow<List<Alarm>> = dataFlow
        .map { preferences ->
            AlarmJsonCodec.decode(preferences[KEY_ALARMS_JSON].orEmpty())
                .sortedWith(compareBy<Alarm> { it.hour }.thenBy { it.minute }.thenBy { it.id })
        }

    override val registeredCodeFlow: Flow<DismissCode?> = dataFlow
        .map { preferences ->
            val value = preferences[KEY_REGISTERED_CODE_VALUE] ?: return@map null
            // Versions without NFC support stored only barcodes, with no type.
            val type = DismissCodeType.entries
                .firstOrNull { it.name == preferences[KEY_REGISTERED_CODE_TYPE] }
                ?: DismissCodeType.BARCODE
            DismissCode.of(type, value)
        }

    override val ringtoneUriFlow: Flow<String?> = dataFlow
        .map { preferences ->
            preferences[KEY_RINGTONE_URI]?.takeIf { it.isNotBlank() }
        }

    override suspend fun getAllAlarms(): List<Alarm> = alarmsFlow.first()

    override suspend fun getAlarmById(alarmId: Long): Alarm? =
        getAllAlarms().firstOrNull { it.id == alarmId }

    override suspend fun getRegisteredCode(): DismissCode? = registeredCodeFlow.first()

    override suspend fun saveRegisteredCode(code: DismissCode?) {
        // Value and type are written together, so there is always exactly one registered code.
        dataStore.edit { preferences ->
            if (code == null) {
                preferences.remove(KEY_REGISTERED_CODE_VALUE)
                preferences.remove(KEY_REGISTERED_CODE_TYPE)
            } else {
                preferences[KEY_REGISTERED_CODE_VALUE] = code.value
                preferences[KEY_REGISTERED_CODE_TYPE] = code.type.name
            }
        }
    }

    override suspend fun getRingtoneUri(): String? = ringtoneUriFlow.first()

    override suspend fun saveRingtoneUri(uri: String?) {
        saveOptionalString(KEY_RINGTONE_URI, uri)
    }

    override suspend fun upsertAlarm(alarm: Alarm) {
        dataStore.edit { preferences ->
            val current = AlarmJsonCodec.decode(preferences[KEY_ALARMS_JSON].orEmpty()).toMutableList()
            val index = current.indexOfFirst { it.id == alarm.id }
            if (index >= 0) {
                current[index] = alarm
            } else {
                current.add(alarm)
            }
            preferences[KEY_ALARMS_JSON] = AlarmJsonCodec.encode(current)
        }
    }

    override suspend fun deleteAlarm(alarmId: Long) {
        dataStore.edit { preferences ->
            val current = AlarmJsonCodec.decode(preferences[KEY_ALARMS_JSON].orEmpty())
                .filterNot { it.id == alarmId }
            preferences[KEY_ALARMS_JSON] = AlarmJsonCodec.encode(current)
        }
    }

    private suspend fun saveOptionalString(key: Preferences.Key<String>, value: String?) {
        val normalized = value?.trim()?.takeIf { it.isNotEmpty() }
        dataStore.edit { preferences ->
            if (normalized == null) {
                preferences.remove(key)
            } else {
                preferences[key] = normalized
            }
        }
    }

    companion object {
        private const val TAG = "AlarmLocalDataSource"
        private const val DATASTORE_NAME = "alarms_prefs"

        private val KEY_ALARMS_JSON = stringPreferencesKey("alarms_json")
        /** Value of the registered dismiss code; the key name dates from barcode-only versions. */
        private val KEY_REGISTERED_CODE_VALUE = stringPreferencesKey("registered_barcode")
        /** [DismissCodeType] name of the registered code; missing in older data (= barcode). */
        private val KEY_REGISTERED_CODE_TYPE = stringPreferencesKey("registered_code_type")
        private val KEY_RINGTONE_URI = stringPreferencesKey("ringtone_uri")

        /**
         * Creates the app's DataStore in device-protected storage, so alarms can be read and
         * rescheduled after a reboot before the user unlocks the phone (Direct Boot).
         *
         * Must be called only once per process.
         */
        fun createDataStore(context: Context): DataStore<Preferences> {
            val deviceContext = context.createDeviceProtectedStorageContext()
            migrateToDeviceProtectedStorage(context, deviceContext)
            return PreferenceDataStoreFactory.create(
                produceFile = { deviceContext.preferencesDataStoreFile(DATASTORE_NAME) }
            )
        }

        /**
         * Older versions stored data in credential-encrypted storage. That location is only
         * readable once the user has unlocked the device, so the move is skipped while locked
         * and retried on the next process start.
         */
        private fun migrateToDeviceProtectedStorage(context: Context, deviceContext: Context) {
            val userManager = context.getSystemService(UserManager::class.java)
            if (userManager?.isUserUnlocked != true) return

            val legacyFile = context.preferencesDataStoreFile(DATASTORE_NAME)
            val targetFile = deviceContext.preferencesDataStoreFile(DATASTORE_NAME)
            if (!legacyFile.exists() || targetFile.exists()) return

            try {
                targetFile.parentFile?.mkdirs()
                if (!legacyFile.renameTo(targetFile)) {
                    legacyFile.copyTo(targetFile)
                    legacyFile.delete()
                }
            } catch (e: IOException) {
                Log.e(TAG, "Unable to move alarm storage to device-protected storage", e)
            }
        }
    }
}

/**
 * JSON format of the saved alarms. Field names match the format used by earlier
 * versions, so existing data is still readable; new fields have defaults.
 */
internal object AlarmJsonCodec {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val listSerializer by lazy { ListSerializer(AlarmDto.serializer()) }

    @Serializable
    private data class AlarmDto(
        @SerialName("id") val id: Long,
        @SerialName("hour") val hour: Int,
        @SerialName("minute") val minute: Int,
        @SerialName("label") val label: String = "",
        @SerialName("isEnabled") val isEnabled: Boolean = true,
        @SerialName("triggerAtMillis") val triggerAtMillis: Long = 0L,
        /** ISO day numbers: 1 = Monday … 7 = Sunday. */
        @SerialName("repeatDays") val repeatDays: List<Int> = emptyList(),
        @SerialName("snoozeCount") val snoozeCount: Int = 0
    )

    fun encode(alarms: List<Alarm>): String =
        json.encodeToString(
            listSerializer,
            alarms.map { alarm ->
                AlarmDto(
                    id = alarm.id,
                    hour = alarm.hour,
                    minute = alarm.minute,
                    label = alarm.label,
                    isEnabled = alarm.isEnabled,
                    triggerAtMillis = alarm.triggerAtMillis,
                    repeatDays = alarm.repeatDays.map { it.value }.sorted(),
                    snoozeCount = alarm.snoozeCount
                )
            }
        )

    /** Returns an empty list (and keeps the app usable) if the stored JSON is unreadable. */
    fun decode(rawJson: String): List<Alarm> {
        if (rawJson.isBlank()) return emptyList()
        val dtos = try {
            json.decodeFromString(listSerializer, rawJson)
        } catch (e: SerializationException) {
            return emptyList()
        } catch (e: IllegalArgumentException) {
            return emptyList()
        }
        return dtos.map { dto ->
            Alarm(
                id = dto.id,
                hour = dto.hour.coerceIn(0, 23),
                minute = dto.minute.coerceIn(0, 59),
                label = dto.label,
                isEnabled = dto.isEnabled,
                triggerAtMillis = dto.triggerAtMillis,
                repeatDays = dto.repeatDays.filter { it in 1..7 }.map(DayOfWeek::of).toSet(),
                snoozeCount = dto.snoozeCount.coerceAtLeast(0)
            )
        }
    }
}
