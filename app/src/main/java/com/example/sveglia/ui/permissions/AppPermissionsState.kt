package com.example.sveglia.ui.permissions

import android.Manifest
import android.app.Activity
import android.app.NotificationManager
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner

/**
 * Tracks the runtime permissions and special app accesses the alarm needs, and knows how to
 * request each of them. Values are refreshed every time the screen resumes, so changes made
 * in system settings are picked up.
 */
@Stable
class AppPermissionsState internal constructor(
    private val activity: Activity,
    private val canScheduleExactAlarms: () -> Boolean,
    hasAskedNotificationPermission: MutableState<Boolean>,
    hasAskedCameraPermission: MutableState<Boolean>
) {
    var hasNotificationPermission by mutableStateOf(false)
        private set
    var hasCameraPermission by mutableStateOf(false)
        private set
    var hasExactAlarmPermission by mutableStateOf(false)
        private set
    var hasFullScreenIntentPermission by mutableStateOf(false)
        private set

    private var hasAskedNotificationPermission by hasAskedNotificationPermission
    private var hasAskedCameraPermission by hasAskedCameraPermission
    private var onCameraGranted: (() -> Unit)? = null

    internal lateinit var notificationLauncher: ActivityResultLauncher<String>
    internal lateinit var cameraLauncher: ActivityResultLauncher<String>

    init {
        refresh()
    }

    fun refresh() {
        hasNotificationPermission = isGranted(Manifest.permission.POST_NOTIFICATIONS)
        hasCameraPermission = isGranted(Manifest.permission.CAMERA)
        hasExactAlarmPermission = canScheduleExactAlarms()
        hasFullScreenIntentPermission = canUseFullScreenIntent()
    }

    fun requestNotificationPermission() {
        if (!hasAskedNotificationPermission || shouldShowRationale(Manifest.permission.POST_NOTIFICATIONS)) {
            hasAskedNotificationPermission = true
            notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            openAppSettings()
        }
    }

    /** Asks for the camera if needed; [onGranted] runs once access is (or already was) granted. */
    fun requestCameraPermission(onGranted: () -> Unit = {}) {
        if (isGranted(Manifest.permission.CAMERA)) {
            hasCameraPermission = true
            onGranted()
            return
        }
        if (!hasAskedCameraPermission || shouldShowRationale(Manifest.permission.CAMERA)) {
            hasAskedCameraPermission = true
            onCameraGranted = onGranted
            cameraLauncher.launch(Manifest.permission.CAMERA)
        } else {
            openAppSettings()
        }
    }

    fun openExactAlarmSettings() {
        openSettings(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM)
    }

    fun openFullScreenIntentSettings() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            openSettings(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT)
        }
    }

    internal fun onNotificationPermissionResult(granted: Boolean) {
        hasNotificationPermission = granted
    }

    internal fun onCameraPermissionResult(granted: Boolean) {
        hasCameraPermission = granted
        val callback = onCameraGranted
        onCameraGranted = null
        if (granted) callback?.invoke()
    }

    private fun isGranted(permission: String): Boolean =
        ContextCompat.checkSelfPermission(activity, permission) == PackageManager.PERMISSION_GRANTED

    private fun shouldShowRationale(permission: String): Boolean =
        ActivityCompat.shouldShowRequestPermissionRationale(activity, permission)

    private fun canUseFullScreenIntent(): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            activity.getSystemService(NotificationManager::class.java)?.canUseFullScreenIntent() ?: true
        } else {
            true
        }

    private fun openSettings(action: String) {
        val intent = Intent(action, packageUri())
        try {
            activity.startActivity(intent)
        } catch (e: android.content.ActivityNotFoundException) {
            openAppSettings()
        }
    }

    private fun openAppSettings() {
        activity.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, packageUri()))
    }

    private fun packageUri(): Uri = Uri.fromParts("package", activity.packageName, null)
}

@Composable
fun rememberAppPermissionsState(canScheduleExactAlarms: () -> Boolean): AppPermissionsState {
    val activity = checkNotNull(LocalActivity.current) { "AppPermissionsState needs an Activity" }
    val hasAskedNotification = rememberSaveable { mutableStateOf(false) }
    val hasAskedCamera = rememberSaveable { mutableStateOf(false) }

    val state = remember(activity) {
        AppPermissionsState(activity, canScheduleExactAlarms, hasAskedNotification, hasAskedCamera)
    }
    state.notificationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
        state::onNotificationPermissionResult
    )
    state.cameraLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
        state::onCameraPermissionResult
    )

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, state) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) state.refresh()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    return state
}
