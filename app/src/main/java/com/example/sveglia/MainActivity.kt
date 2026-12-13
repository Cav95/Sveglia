package com.example.sveglia

import android.Manifest
import android.app.NotificationManager
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.sveglia.ui.main.AlarmRoute
import com.example.sveglia.ui.main.AlarmViewModel
import com.example.sveglia.ui.theme.SvegliaTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val repository = (application as SvegliaApplication).appContainer.alarmRepository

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

                val alarmViewModel: AlarmViewModel = viewModel(
                    factory = AlarmViewModel.factory(repository)
                )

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
}