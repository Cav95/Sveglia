package com.example.sveglia

import android.Manifest
import android.app.NotificationManager
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import android.view.View
import android.view.ViewTreeObserver
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.sveglia.ui.main.AlarmRoute
import com.example.sveglia.ui.main.AlarmViewModel
import com.example.sveglia.ui.theme.SvegliaTheme

class MainActivity : ComponentActivity() {

    private val repository by lazy {
        (application as SvegliaApplication).appContainer.alarmRepository
    }

    private val alarmViewModel: AlarmViewModel by viewModels {
        AlarmViewModel.factory(repository)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setUpSplashScreen()

        setContent {
            SvegliaTheme {
                var hasNotificationPermission by remember {
                    mutableStateOf(checkPermission(Manifest.permission.POST_NOTIFICATIONS))
                }
                var hasCameraPermission by remember {
                    mutableStateOf(checkPermission(Manifest.permission.CAMERA))
                }
                var hasExactAlarmPermission by remember {
                    mutableStateOf(repository.canScheduleExactAlarms())
                }
                var hasFullScreenIntentPermission by remember {
                    mutableStateOf(checkFullScreenIntentPermission())
                }

                var hasAskedNotificationPermission by rememberSaveable { mutableStateOf(false) }
                var hasAskedCameraPermission by rememberSaveable { mutableStateOf(false) }
                var isBarcodeScannerOpen by rememberSaveable { mutableStateOf(false) }
                var pendingOpenScannerAfterCameraGrant by remember { mutableStateOf(false) }

                val lifecycleOwner = LocalLifecycleOwner.current
                DisposableEffect(lifecycleOwner, repository) {
                    val observer = LifecycleEventObserver { _, event ->
                        if (event == Lifecycle.Event.ON_RESUME) {
                            hasNotificationPermission =
                                checkPermission(Manifest.permission.POST_NOTIFICATIONS)
                            hasCameraPermission = checkPermission(Manifest.permission.CAMERA)
                            hasExactAlarmPermission = repository.canScheduleExactAlarms()
                            hasFullScreenIntentPermission = checkFullScreenIntentPermission()
                        }
                    }
                    lifecycleOwner.lifecycle.addObserver(observer)
                    onDispose {
                        lifecycleOwner.lifecycle.removeObserver(observer)
                    }
                }

                val notificationPermissionLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.RequestPermission()
                ) { granted ->
                    hasNotificationPermission = granted
                }

                val cameraPermissionLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.RequestPermission()
                ) { granted ->
                    hasCameraPermission = granted
                    if (granted && pendingOpenScannerAfterCameraGrant) {
                        isBarcodeScannerOpen = true
                    }
                    pendingOpenScannerAfterCameraGrant = false
                }

                fun requestNotificationPermission() {
                    if (!hasAskedNotificationPermission ||
                        shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS)
                    ) {
                        hasAskedNotificationPermission = true
                        notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    } else {
                        openAppSettings()
                    }
                }

                fun requestCameraPermission(openScannerOnGrant: Boolean) {
                    if (checkPermission(Manifest.permission.CAMERA)) {
                        hasCameraPermission = true
                        if (openScannerOnGrant) {
                            isBarcodeScannerOpen = true
                        }
                        return
                    }
                    pendingOpenScannerAfterCameraGrant = openScannerOnGrant
                    if (!hasAskedCameraPermission ||
                        shouldShowRequestPermissionRationale(Manifest.permission.CAMERA)
                    ) {
                        hasAskedCameraPermission = true
                        cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                    } else {
                        pendingOpenScannerAfterCameraGrant = false
                        openAppSettings()
                    }
                }

                AlarmRoute(
                    viewModel = alarmViewModel,
                    hasNotificationPermission = hasNotificationPermission,
                    onRequestNotificationPermission = ::requestNotificationPermission,
                    hasCameraPermission = hasCameraPermission,
                    onRequestCameraPermission = { requestCameraPermission(openScannerOnGrant = false) },
                    hasExactAlarmPermission = hasExactAlarmPermission,
                    onRequestExactAlarmPermission = ::openExactAlarmSettings,
                    hasFullScreenIntentPermission = hasFullScreenIntentPermission,
                    onRequestFullScreenIntentPermission = ::openFullScreenIntentSettings,
                    isBarcodeScannerOpen = isBarcodeScannerOpen,
                    onOpenBarcodeScanner = { requestCameraPermission(openScannerOnGrant = true) },
                    onCloseBarcodeScanner = { isBarcodeScannerOpen = false }
                )
            }
        }
    }

    /**
     * The system splash screen (themed in Theme.Sveglia) is kept on screen until the saved
     * alarms are read from storage, or at most [MAX_SPLASH_DURATION_MS], then fades out.
     */
    private fun setUpSplashScreen() {
        val splashStart = SystemClock.uptimeMillis()
        val content: View = findViewById(android.R.id.content)
        content.viewTreeObserver.addOnPreDrawListener(
            object : ViewTreeObserver.OnPreDrawListener {
                override fun onPreDraw(): Boolean {
                    val timedOut = SystemClock.uptimeMillis() - splashStart >= MAX_SPLASH_DURATION_MS
                    return if (!alarmViewModel.uiState.value.isLoading || timedOut) {
                        content.viewTreeObserver.removeOnPreDrawListener(this)
                        true
                    } else {
                        false
                    }
                }
            }
        )

        splashScreen.setOnExitAnimationListener { splashView ->
            splashView.animate()
                .alpha(0f)
                .setDuration(SPLASH_EXIT_ANIMATION_MS)
                .withEndAction { splashView.remove() }
                .start()
        }
    }

    private fun checkPermission(permission: String): Boolean =
        ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED

    private fun checkFullScreenIntentPermission(): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            getSystemService(NotificationManager::class.java)?.canUseFullScreenIntent() ?: true
        } else {
            true
        }

    private fun openExactAlarmSettings() {
        val intent = Intent(
            Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
            Uri.fromParts("package", packageName, null)
        )
        runCatching { startActivity(intent) }.onFailure { openAppSettings() }
    }

    private fun openFullScreenIntentSettings() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val intent = Intent(
                Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT,
                Uri.fromParts("package", packageName, null)
            )
            runCatching { startActivity(intent) }.onFailure { openAppSettings() }
        }
    }

    private fun openAppSettings() {
        val intent = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.fromParts("package", packageName, null)
        )
        startActivity(intent)
    }

    private companion object {
        const val MAX_SPLASH_DURATION_MS = 1_500L
        const val SPLASH_EXIT_ANIMATION_MS = 300L
    }
}
