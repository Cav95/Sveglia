package com.example.sveglia.ui.main

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.result.contract.ActivityResultContract

/**
 * Opens the system alarm-sound picker.
 * Input: the currently selected sound (null = default). Output: [PickedRingtone], or null if cancelled.
 */
class PickAlarmRingtone : ActivityResultContract<Uri?, PickedRingtone?>() {

    override fun createIntent(context: Context, input: Uri?): Intent =
        Intent(RingtoneManager.ACTION_RINGTONE_PICKER).apply {
            putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_ALARM)
            putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
            putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false)
            putExtra(RingtoneManager.EXTRA_RINGTONE_DEFAULT_URI, Settings.System.DEFAULT_ALARM_ALERT_URI)
            putExtra(
                RingtoneManager.EXTRA_RINGTONE_EXISTING_URI,
                input ?: Settings.System.DEFAULT_ALARM_ALERT_URI
            )
        }

    override fun parseResult(resultCode: Int, intent: Intent?): PickedRingtone? {
        if (resultCode != Activity.RESULT_OK || intent == null) return null
        val uri = intent.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI, Uri::class.java)
        // Picking "Default" is stored as null so it follows the system setting.
        return PickedRingtone(uri?.takeUnless { it == Settings.System.DEFAULT_ALARM_ALERT_URI })
    }
}

/** [uri] null means the system default alarm sound. */
data class PickedRingtone(val uri: Uri?)

/** Human-readable name of an alarm sound, or null if it can't be resolved. */
fun ringtoneTitle(context: Context, uri: Uri): String? =
    try {
        RingtoneManager.getRingtone(context, uri)?.getTitle(context)
    } catch (e: SecurityException) {
        null
    }
