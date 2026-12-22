package com.example.sveglia.alarm

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.net.toUri
import com.example.sveglia.R
import com.example.sveglia.SvegliaApplication
import com.example.sveglia.data.model.AlarmPolicy
import com.example.sveglia.data.model.DismissCode
import com.example.sveglia.data.model.DismissCodeType
import com.example.sveglia.data.model.enforceable
import com.example.sveglia.data.repository.AlarmRepository
import com.example.sveglia.scanner.isNfcSupported
import com.example.sveglia.util.AlarmTimeFormatter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Plays the alarm in the foreground. It keeps ringing until the alarm is dismissed
 * (with the registered barcode or NFC tag, if any) or snoozed: there is intentionally no timeout.
 */
class AlarmService : Service() {

    private val serviceScope = CoroutineScope(
        SupervisorJob() + Dispatchers.IO + CoroutineExceptionHandler { _, throwable ->
            Log.e(TAG, "Alarm service task failed", throwable)
        }
    )
    private val mainHandler = Handler(Looper.getMainLooper())
    private var mediaPlayer: MediaPlayer? = null
    private var vibrator: Vibrator? = null
    private var volumeRamp: Runnable? = null
    private var currentAlarmId: Long = -1L

    private val repository: AlarmRepository
        get() = (application as SvegliaApplication).appContainer.alarmRepository

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START_ALARM -> startAlarm(intent)
            ACTION_DISMISS_ALARM -> dismissAlarm(intent)
            ACTION_SNOOZE_ALARM -> snoozeAlarm(intent)
        }
        return START_NOT_STICKY
    }

    private fun startAlarm(intent: Intent) {
        val alarmId = intent.getLongExtra(AlarmReceiver.EXTRA_ALARM_ID, -1L)
        val hour = intent.getIntExtra(AlarmReceiver.EXTRA_ALARM_HOUR, 0)
        val minute = intent.getIntExtra(AlarmReceiver.EXTRA_ALARM_MINUTE, 0)
        val label = intent.getStringExtra(AlarmReceiver.EXTRA_ALARM_LABEL).orEmpty()
        currentAlarmId = alarmId

        createNotificationChannel()
        // Must be called right away; the strictest notification is shown until settings load.
        startForeground(
            NOTIFICATION_ID,
            buildAlarmNotification(alarmId, hour, minute, label, requiresCode = true, canSnooze = false),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
        )

        serviceScope.launch {
            val settings = withTimeoutOrNull(SETTINGS_TIMEOUT_MS) { loadRingSettings(alarmId) }
                ?: RingSettings.DEFAULT
            withContext(Dispatchers.Main) {
                if (currentAlarmId != alarmId) return@withContext
                startAlarmSoundAndVibration(settings.ringtoneUri)
                getSystemService(NotificationManager::class.java)?.notify(
                    NOTIFICATION_ID,
                    buildAlarmNotification(
                        alarmId = alarmId,
                        hour = hour,
                        minute = minute,
                        label = label,
                        requiresCode = settings.requiresCode,
                        canSnooze = settings.canSnooze
                    )
                )
            }
        }
    }

    private suspend fun loadRingSettings(alarmId: Long): RingSettings = try {
        RingSettings(
            ringtoneUri = repository.getRingtoneUri()?.toUri(),
            requiresCode = repository.getRegisteredCode().enforceable(isNfcSupported()) != null,
            canSnooze = repository.getAlarm(alarmId)?.canSnooze == true
        )
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.e(TAG, "Unable to load alarm settings, using defaults", e)
        RingSettings.DEFAULT
    }

    private fun dismissAlarm(intent: Intent) {
        val alarmId = intent.getLongExtra(AlarmReceiver.EXTRA_ALARM_ID, currentAlarmId)
        val scannedCode = DismissCodeType.entries
            .firstOrNull { it.name == intent.getStringExtra(EXTRA_SCANNED_CODE_TYPE) }
            ?.let { type -> DismissCode.of(type, intent.getStringExtra(EXTRA_SCANNED_CODE).orEmpty()) }
        serviceScope.launch {
            if (!repository.isCodeMatching(scannedCode, nfcSupported = isNfcSupported())) return@launch
            try {
                if (alarmId != -1L) repository.onAlarmDismissed(alarmId)
            } finally {
                withContext(Dispatchers.Main) { finishAlarm() }
            }
        }
    }

    private fun snoozeAlarm(intent: Intent) {
        val alarmId = intent.getLongExtra(AlarmReceiver.EXTRA_ALARM_ID, currentAlarmId)
        serviceScope.launch {
            // No snoozes left (or unknown alarm): keep ringing until it is dismissed.
            repository.snoozeAlarm(alarmId) ?: return@launch
            withContext(Dispatchers.Main) { finishAlarm() }
        }
    }

    private fun finishAlarm() {
        currentAlarmId = -1L
        stopSoundAndVibration()
        sendBroadcast(
            Intent(ACTION_ALARM_STOPPED).apply {
                setPackage(packageName)
            }
        )
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun startAlarmSoundAndVibration(chosenRingtone: Uri?) {
        stopSoundAndVibration()

        val candidates = listOfNotNull(
            chosenRingtone,
            RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM),
            RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE),
            RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
        ).distinct()
        mediaPlayer = candidates.firstNotNullOfOrNull(::createLoopingPlayer)
        mediaPlayer?.let(::startVolumeRamp) ?: Log.e(TAG, "No playable alarm sound found")

        val vibratorManager = getSystemService(VibratorManager::class.java)
        vibrator = vibratorManager?.defaultVibrator?.also { vib ->
            if (vib.hasVibrator()) {
                val pattern = longArrayOf(0L, 600L, 400L)
                vib.vibrate(VibrationEffect.createWaveform(pattern, 0))
            }
        }
    }

    private fun createLoopingPlayer(uri: Uri): MediaPlayer? {
        val player = MediaPlayer()
        return try {
            player.apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                setDataSource(applicationContext, uri)
                isLooping = true
                prepare()
                start()
            }
        } catch (e: Exception) {
            Log.w(TAG, "Unable to play alarm sound $uri", e)
            player.release()
            null
        }
    }

    /** Raises the volume from [RAMP_START_VOLUME] to full over [RAMP_DURATION_MS]. */
    private fun startVolumeRamp(player: MediaPlayer) {
        val steps = (RAMP_DURATION_MS / RAMP_STEP_MS).toInt()
        var step = 0
        val ramp = object : Runnable {
            override fun run() {
                val volume = RAMP_START_VOLUME + (1f - RAMP_START_VOLUME) * step / steps
                try {
                    player.setVolume(volume, volume)
                } catch (e: IllegalStateException) {
                    return
                }
                if (step++ < steps) mainHandler.postDelayed(this, RAMP_STEP_MS)
            }
        }
        volumeRamp = ramp
        ramp.run()
    }

    private fun stopSoundAndVibration() {
        volumeRamp?.let(mainHandler::removeCallbacks)
        volumeRamp = null
        mediaPlayer?.let { player ->
            try {
                if (player.isPlaying) player.stop()
            } catch (e: IllegalStateException) {
                Log.w(TAG, "Unable to stop alarm sound", e)
            }
            player.release()
        }
        mediaPlayer = null
        vibrator?.cancel()
        vibrator = null
    }

    private fun createNotificationChannel() {
        val manager = getSystemService(NotificationManager::class.java)
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.alarm_channel_name),
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = getString(R.string.alarm_channel_description)
            setSound(null, null)
            enableVibration(false)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }
        manager.createNotificationChannel(channel)
    }

    private fun buildAlarmNotification(
        alarmId: Long,
        hour: Int,
        minute: Int,
        label: String,
        requiresCode: Boolean,
        canSnooze: Boolean
    ): Notification {
        val formattedTime = AlarmTimeFormatter.formatTime(this, hour, minute)
        val title = label.ifBlank { getString(R.string.alarm_ringing_default_title) }

        val fullScreenIntent = Intent(this, AlarmRingActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_NO_USER_ACTION or
                Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(AlarmReceiver.EXTRA_ALARM_ID, alarmId)
            putExtra(AlarmReceiver.EXTRA_ALARM_HOUR, hour)
            putExtra(AlarmReceiver.EXTRA_ALARM_MINUTE, minute)
            putExtra(AlarmReceiver.EXTRA_ALARM_LABEL, label)
        }
        val fullScreenPendingIntent = PendingIntent.getActivity(
            this,
            REQUEST_CODE_FULL_SCREEN,
            fullScreenIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val dismissPendingIntent = if (requiresCode) {
            fullScreenPendingIntent
        } else {
            servicePendingIntent(ACTION_DISMISS_ALARM, alarmId, REQUEST_CODE_DISMISS)
        }
        val dismissActionTitle = if (requiresCode) {
            getString(R.string.action_scan_to_dismiss)
        } else {
            getString(R.string.action_dismiss)
        }

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_alarm)
            .setContentTitle(title)
            .setContentText(getString(R.string.alarm_ringing_notification_text, formattedTime))
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setAutoCancel(false)
            .setContentIntent(fullScreenPendingIntent)
            .setFullScreenIntent(fullScreenPendingIntent, true)
            .addAction(0, dismissActionTitle, dismissPendingIntent)
            .apply {
                if (canSnooze) {
                    addAction(
                        0,
                        getString(R.string.action_snooze, AlarmPolicy.SNOOZE_MINUTES),
                        servicePendingIntent(ACTION_SNOOZE_ALARM, alarmId, REQUEST_CODE_SNOOZE)
                    )
                }
            }
            .build()
    }

    private fun servicePendingIntent(action: String, alarmId: Long, requestCode: Int): PendingIntent =
        PendingIntent.getService(
            this,
            requestCode,
            Intent(this, AlarmService::class.java).apply {
                this.action = action
                putExtra(AlarmReceiver.EXTRA_ALARM_ID, alarmId)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

    override fun onDestroy() {
        stopSoundAndVibration()
        serviceScope.cancel()
        super.onDestroy()
    }

    private data class RingSettings(
        val ringtoneUri: Uri?,
        val requiresCode: Boolean,
        val canSnooze: Boolean
    ) {
        companion object {
            /** Used if storage can't be read in time: default sound, code required, no snooze. */
            val DEFAULT = RingSettings(ringtoneUri = null, requiresCode = true, canSnooze = false)
        }
    }

    companion object {
        const val ACTION_START_ALARM = "com.example.sveglia.ACTION_START_ALARM"
        const val ACTION_DISMISS_ALARM = "com.example.sveglia.ACTION_DISMISS_ALARM"
        const val ACTION_SNOOZE_ALARM = "com.example.sveglia.ACTION_SNOOZE_ALARM"
        const val ACTION_ALARM_STOPPED = "com.example.sveglia.ACTION_ALARM_STOPPED"
        /** Value of the barcode or NFC tag presented to dismiss the alarm. */
        const val EXTRA_SCANNED_CODE = "com.example.sveglia.EXTRA_SCANNED_CODE"
        /** [DismissCodeType] name of [EXTRA_SCANNED_CODE]. */
        const val EXTRA_SCANNED_CODE_TYPE = "com.example.sveglia.EXTRA_SCANNED_CODE_TYPE"

        private const val TAG = "AlarmService"
        private const val CHANNEL_ID = "sveglia_alarm_channel"
        private const val NOTIFICATION_ID = 1001
        private const val REQUEST_CODE_FULL_SCREEN = 2001
        private const val REQUEST_CODE_DISMISS = 2002
        private const val REQUEST_CODE_SNOOZE = 2003
        private const val SETTINGS_TIMEOUT_MS = 2_000L
        private const val RAMP_START_VOLUME = 0.3f
        private const val RAMP_DURATION_MS = 30_000L
        private const val RAMP_STEP_MS = 1_000L
    }
}
