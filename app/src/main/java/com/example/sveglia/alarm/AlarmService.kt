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
import android.os.IBinder
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.core.app.NotificationCompat
import com.example.sveglia.R
import com.example.sveglia.SvegliaApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class AlarmService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var mediaPlayer: MediaPlayer? = null
    private var vibrator: Vibrator? = null
    private var currentAlarmId: Long = -1L
    private var currentHour: Int = 0
    private var currentMinute: Int = 0
    private var currentLabel: String = ""

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START_ALARM -> {
                currentAlarmId = intent.getLongExtra(AlarmReceiver.EXTRA_ALARM_ID, -1L)
                currentHour = intent.getIntExtra(AlarmReceiver.EXTRA_ALARM_HOUR, 0)
                currentMinute = intent.getIntExtra(AlarmReceiver.EXTRA_ALARM_MINUTE, 0)
                currentLabel = intent.getStringExtra(AlarmReceiver.EXTRA_ALARM_LABEL).orEmpty()

                createNotificationChannel()
                val initialNotification = buildAlarmNotification(
                    alarmId = currentAlarmId,
                    hour = currentHour,
                    minute = currentMinute,
                    label = currentLabel,
                    requiresBarcode = true
                )
                startForeground(
                    NOTIFICATION_ID,
                    initialNotification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
                )
                startAlarmSoundAndVibration()

                serviceScope.launch {
                    val repo = (application as SvegliaApplication).appContainer.alarmRepository
                    val hasRegisteredBarcode = !repo.getRegisteredBarcode().isNullOrBlank()
                    val updatedNotification = buildAlarmNotification(
                        alarmId = currentAlarmId,
                        hour = currentHour,
                        minute = currentMinute,
                        label = currentLabel,
                        requiresBarcode = hasRegisteredBarcode
                    )
                    getSystemService(NotificationManager::class.java)
                        ?.notify(NOTIFICATION_ID, updatedNotification)
                }
            }

            ACTION_DISMISS_ALARM -> {
                val alarmId = intent.getLongExtra(AlarmReceiver.EXTRA_ALARM_ID, currentAlarmId)
                val scannedCode = intent.getStringExtra(EXTRA_SCANNED_BARCODE)
                serviceScope.launch {
                    val repo = (application as SvegliaApplication).appContainer.alarmRepository
                    val registeredBarcode = repo.getRegisteredBarcode()
                    val isAllowed = registeredBarcode.isNullOrBlank() ||
                        (!scannedCode.isNullOrBlank() && scannedCode.trim() == registeredBarcode)
                    if (isAllowed) {
                        stopAlarmAndFinish {
                            if (alarmId != -1L) {
                                repo.disableAlarmAfterRing(alarmId)
                            }
                        }
                    }
                }
            }

            ACTION_SNOOZE_ALARM -> {
                val alarmId = intent.getLongExtra(AlarmReceiver.EXTRA_ALARM_ID, currentAlarmId)
                stopAlarmAndFinish {
                    if (alarmId != -1L) {
                        val repo = (application as SvegliaApplication).appContainer.alarmRepository
                        repo.snoozeAlarm(alarmId, SNOOZE_MINUTES)
                    }
                }
            }
        }
        return START_NOT_STICKY
    }

    private fun stopAlarmAndFinish(onBackgroundWork: suspend () -> Unit) {
        stopSoundAndVibration()
        sendBroadcast(
            Intent(ACTION_ALARM_STOPPED).apply {
                setPackage(packageName)
            }
        )
        serviceScope.launch {
            try {
                onBackgroundWork()
            } finally {
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }
    }

    private fun startAlarmSoundAndVibration() {
        stopSoundAndVibration()

        val alarmUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)

        if (alarmUri != null) {
            runCatching {
                mediaPlayer = MediaPlayer().apply {
                    setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_ALARM)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build()
                    )
                    setDataSource(applicationContext, alarmUri)
                    isLooping = true
                    prepare()
                    start()
                }
            }
        }

        val vibratorManager = getSystemService(VibratorManager::class.java)
        vibrator = vibratorManager?.defaultVibrator?.also { vib ->
            if (vib.hasVibrator()) {
                val pattern = longArrayOf(0L, 600L, 400L)
                vib.vibrate(VibrationEffect.createWaveform(pattern, 0))
            }
        }
    }

    private fun stopSoundAndVibration() {
        runCatching {
            mediaPlayer?.apply {
                if (isPlaying) stop()
                release()
            }
        }
        mediaPlayer = null
        runCatching { vibrator?.cancel() }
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
        requiresBarcode: Boolean
    ): Notification {
        val formattedTime = "%02d:%02d".format(hour, minute)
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

        val dismissPendingIntent = if (requiresBarcode) {
            fullScreenPendingIntent
        } else {
            val dismissIntent = Intent(this, AlarmService::class.java).apply {
                action = ACTION_DISMISS_ALARM
                putExtra(AlarmReceiver.EXTRA_ALARM_ID, alarmId)
            }
            PendingIntent.getService(
                this,
                REQUEST_CODE_DISMISS,
                dismissIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }

        val snoozeIntent = Intent(this, AlarmService::class.java).apply {
            action = ACTION_SNOOZE_ALARM
            putExtra(AlarmReceiver.EXTRA_ALARM_ID, alarmId)
        }
        val snoozePendingIntent = PendingIntent.getService(
            this,
            REQUEST_CODE_SNOOZE,
            snoozeIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val dismissActionTitle = if (requiresBarcode) {
            getString(R.string.action_scan_to_dismiss)
        } else {
            getString(R.string.action_dismiss)
        }

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle(title)
            .setContentText(getString(R.string.alarm_ringing_notification_text, formattedTime))
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setAutoCancel(false)
            .setContentIntent(fullScreenPendingIntent)
            .setFullScreenIntent(fullScreenPendingIntent, true)
            .addAction(
                0,
                dismissActionTitle,
                dismissPendingIntent
            )
            .addAction(
                0,
                getString(R.string.action_snooze),
                snoozePendingIntent
            )
            .build()
    }

    override fun onDestroy() {
        stopSoundAndVibration()
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        const val ACTION_START_ALARM = "com.example.sveglia.ACTION_START_ALARM"
        const val ACTION_DISMISS_ALARM = "com.example.sveglia.ACTION_DISMISS_ALARM"
        const val ACTION_SNOOZE_ALARM = "com.example.sveglia.ACTION_SNOOZE_ALARM"
        const val ACTION_ALARM_STOPPED = "com.example.sveglia.ACTION_ALARM_STOPPED"
        const val EXTRA_SCANNED_BARCODE = "com.example.sveglia.EXTRA_SCANNED_BARCODE"

        private const val CHANNEL_ID = "sveglia_alarm_channel"
        private const val NOTIFICATION_ID = 1001
        private const val REQUEST_CODE_FULL_SCREEN = 2001
        private const val REQUEST_CODE_DISMISS = 2002
        private const val REQUEST_CODE_SNOOZE = 2003
        private const val SNOOZE_MINUTES = 5
    }
}
