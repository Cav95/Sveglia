package com.example.sveglia.alarm

import android.Manifest
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AlarmOn
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Snooze
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.sveglia.R
import com.example.sveglia.data.model.AlarmPolicy
import com.example.sveglia.util.formatAlarmTime
import kotlinx.coroutines.flow.map
import com.example.sveglia.scanner.BarcodeScannerScreen
import com.example.sveglia.SvegliaApplication
import com.example.sveglia.ui.theme.SvegliaTheme

class AlarmRingActivity : ComponentActivity() {

    private sealed interface RegisteredCodeState {
        data object Loading : RegisteredCodeState
        data class Ready(val code: String?) : RegisteredCodeState
    }

    private val stopReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == AlarmService.ACTION_ALARM_STOPPED) {
                finish()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setShowWhenLocked(true)
        setTurnScreenOn(true)
        getSystemService(KeyguardManager::class.java)?.requestDismissKeyguard(this, null)

        val alarmId = intent.getLongExtra(AlarmReceiver.EXTRA_ALARM_ID, -1L)
        val hour = intent.getIntExtra(AlarmReceiver.EXTRA_ALARM_HOUR, 0)
        val minute = intent.getIntExtra(AlarmReceiver.EXTRA_ALARM_MINUTE, 0)
        val label = intent.getStringExtra(AlarmReceiver.EXTRA_ALARM_LABEL).orEmpty()
        val alarmRepository = (application as SvegliaApplication).appContainer.alarmRepository

        ContextCompat.registerReceiver(
            this,
            stopReceiver,
            IntentFilter(AlarmService.ACTION_ALARM_STOPPED),
            ContextCompat.RECEIVER_NOT_EXPORTED
        )

        setContent {
            SvegliaTheme {
                val registeredCodeState by produceState<RegisteredCodeState>(
                    initialValue = RegisteredCodeState.Loading,
                    key1 = alarmRepository
                ) {
                    alarmRepository.registeredBarcode.collect { code ->
                        value = RegisteredCodeState.Ready(code)
                    }
                }

                // Unknown/deleted alarm: no snooze, so it can only be stopped by dismissing it.
                val canSnooze by produceState(initialValue = false, key1 = alarmRepository) {
                    alarmRepository.alarms
                        .map { alarms -> alarms.firstOrNull { it.id == alarmId }?.canSnooze == true }
                        .collect { value = it }
                }

                var isScannerOpen by remember { mutableStateOf(false) }
                var verifiedScannedCode by remember { mutableStateOf<String?>(null) }
                var scanErrorCode by remember { mutableStateOf<String?>(null) }
                var showCameraRationaleDialog by remember { mutableStateOf(false) }
                var hasCameraPermission by remember { mutableStateOf(checkCameraPermission()) }

                val lifecycleOwner = LocalLifecycleOwner.current
                DisposableEffect(lifecycleOwner) {
                    val observer = LifecycleEventObserver { _, event ->
                        if (event == Lifecycle.Event.ON_RESUME) {
                            hasCameraPermission = checkCameraPermission()
                        }
                    }
                    lifecycleOwner.lifecycle.addObserver(observer)
                    onDispose {
                        lifecycleOwner.lifecycle.removeObserver(observer)
                    }
                }

                val cameraPermissionLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.RequestPermission()
                ) { granted ->
                    hasCameraPermission = granted
                    if (granted) {
                        scanErrorCode = null
                        isScannerOpen = true
                    } else {
                        showCameraRationaleDialog = true
                    }
                }

                val readyCode = (registeredCodeState as? RegisteredCodeState.Ready)?.code
                val isLoadingCode = registeredCodeState is RegisteredCodeState.Loading
                val requiresBarcode = !readyCode.isNullOrBlank()
                val isDismissEnabled = !isLoadingCode && (!requiresBarcode || verifiedScannedCode != null)

                if (isScannerOpen) {
                    BackHandler {
                        isScannerOpen = false
                    }
                    Box(modifier = Modifier.fillMaxSize()) {
                        BarcodeScannerScreen(
                            onCodeScanned = { scanned ->
                                val expected = readyCode?.trim()
                                val normalized = scanned.trim()
                                if (expected.isNullOrBlank() || normalized == expected) {
                                    verifiedScannedCode = normalized
                                    scanErrorCode = null
                                    isScannerOpen = false
                                } else {
                                    scanErrorCode = normalized
                                }
                            }
                        )

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(Color.Black.copy(alpha = 0.55f))
                                .safeDrawingPadding()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(onClick = { isScannerOpen = false }) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = stringResource(R.string.barcode_scanner_close_cd),
                                    tint = Color.White
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.barcode_scanner_dismiss_title),
                                style = MaterialTheme.typography.titleMedium,
                                color = Color.White
                            )
                        }

                        scanErrorCode?.let { wrongCode ->
                            Card(
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .fillMaxWidth()
                                    .safeDrawingPadding()
                                    .padding(16.dp),
                                colors = CardDefaults.cardColors(
                                    containerColor = MaterialTheme.colorScheme.errorContainer,
                                    contentColor = MaterialTheme.colorScheme.onErrorContainer
                                )
                            ) {
                                Text(
                                    text = stringResource(R.string.alarm_ring_scan_mismatch, wrongCode),
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier.padding(16.dp)
                                )
                            }
                        }
                    }
                } else {
                    AlarmRingScreen(
                        formattedTime = formatAlarmTime(hour, minute),
                        label = label,
                        requiresBarcode = requiresBarcode,
                        canSnooze = canSnooze,
                        isBarcodeVerified = verifiedScannedCode != null,
                        isDismissEnabled = isDismissEnabled,
                        onDismiss = {
                            if (isDismissEnabled) {
                                sendServiceAction(
                                    action = AlarmService.ACTION_DISMISS_ALARM,
                                    alarmId = alarmId,
                                    scannedBarcode = verifiedScannedCode
                                )
                                finish()
                            }
                        },
                        onSnooze = {
                            sendServiceAction(AlarmService.ACTION_SNOOZE_ALARM, alarmId)
                            finish()
                        },
                        onOpenCamera = {
                            if (checkCameraPermission()) {
                                hasCameraPermission = true
                                scanErrorCode = null
                                isScannerOpen = true
                            } else {
                                cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                            }
                        }
                    )
                }

                if (showCameraRationaleDialog) {
                    AlertDialog(
                        onDismissRequest = { showCameraRationaleDialog = false },
                        title = { Text(stringResource(R.string.camera_permission_dialog_title)) },
                        text = { Text(stringResource(R.string.camera_permission_dialog_body)) },
                        confirmButton = {
                            TextButton(
                                onClick = {
                                    showCameraRationaleDialog = false
                                    if (shouldShowRequestPermissionRationale(Manifest.permission.CAMERA)) {
                                        cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                                    } else {
                                        openAppSettings()
                                    }
                                }
                            ) {
                                Text(
                                    text = if (shouldShowRequestPermissionRationale(Manifest.permission.CAMERA)) {
                                        stringResource(R.string.grant_permission_button)
                                    } else {
                                        stringResource(R.string.open_settings_button)
                                    }
                                )
                            }
                        },
                        dismissButton = {
                            TextButton(onClick = { showCameraRationaleDialog = false }) {
                                Text(stringResource(R.string.action_cancel))
                            }
                        }
                    )
                }
            }
        }
    }

    override fun onDestroy() {
        unregisterReceiver(stopReceiver)
        super.onDestroy()
    }

    private fun checkCameraPermission(): Boolean =
        ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED

    private fun openAppSettings() {
        val intent = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.fromParts("package", packageName, null)
        )
        startActivity(intent)
    }

    private fun sendServiceAction(
        action: String,
        alarmId: Long,
        scannedBarcode: String? = null
    ) {
        val intent = Intent(this, AlarmService::class.java).apply {
            this.action = action
            putExtra(AlarmReceiver.EXTRA_ALARM_ID, alarmId)
            if (scannedBarcode != null) {
                putExtra(AlarmService.EXTRA_SCANNED_BARCODE, scannedBarcode)
            }
        }
        startService(intent)
    }
}

@Composable
fun AlarmRingScreen(
    formattedTime: String,
    label: String,
    requiresBarcode: Boolean,
    canSnooze: Boolean,
    isBarcodeVerified: Boolean,
    isDismissEnabled: Boolean,
    onDismiss: () -> Unit,
    onSnooze: () -> Unit,
    onOpenCamera: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Spacer(modifier = Modifier.height(24.dp))

            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(
                    imageVector = Icons.Rounded.AlarmOn,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(72.dp)
                )
                Spacer(modifier = Modifier.height(24.dp))
                Text(
                    text = formattedTime,
                    style = MaterialTheme.typography.displayLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = label.ifBlank { stringResource(R.string.alarm_ringing_default_title) },
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )

                if (requiresBarcode) {
                    Spacer(modifier = Modifier.height(24.dp))
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = if (isBarcodeVerified) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.secondaryContainer
                            }
                        )
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = if (isBarcodeVerified) {
                                    Icons.Rounded.CheckCircle
                                } else {
                                    Icons.Rounded.QrCodeScanner
                                },
                                contentDescription = null,
                                tint = if (isBarcodeVerified) {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onSecondaryContainer
                                }
                            )
                            Text(
                                text = if (isBarcodeVerified) {
                                    stringResource(R.string.alarm_ring_scan_verified)
                                } else {
                                    stringResource(R.string.alarm_ring_scan_required)
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (isBarcodeVerified) {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onSecondaryContainer
                                }
                            )
                        }
                    }
                }
            }

            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (requiresBarcode && !isBarcodeVerified) {
                    Button(
                        onClick = onOpenCamera,
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(56.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.QrCodeScanner,
                            contentDescription = null,
                            modifier = Modifier.padding(end = 8.dp)
                        )
                        Text(
                            text = stringResource(R.string.alarm_ring_scan_button),
                            maxLines = 1
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (canSnooze) OutlinedButton(
                        onClick = onSnooze,
                        contentPadding = PaddingValues(horizontal = 12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(56.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Snooze,
                            contentDescription = null,
                            modifier = Modifier.padding(end = 6.dp)
                        )
                        Text(
                            text = stringResource(R.string.action_snooze, AlarmPolicy.SNOOZE_MINUTES),
                            maxLines = 1
                        )
                    }

                    Button(
                        onClick = onDismiss,
                        enabled = isDismissEnabled,
                        contentPadding = PaddingValues(horizontal = 12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.error,
                            contentColor = MaterialTheme.colorScheme.onError
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .height(56.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = null,
                            modifier = Modifier.padding(end = 6.dp)
                        )
                        Text(
                            text = stringResource(R.string.action_dismiss),
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun AlarmRingScreenPreview() {
    SvegliaTheme {
        AlarmRingScreen(
            formattedTime = "07:30",
            label = "Sveglia lavoro",
            requiresBarcode = true,
            canSnooze = true,
            isBarcodeVerified = false,
            isDismissEnabled = false,
            onDismiss = {},
            onSnooze = {},
            onOpenCamera = {}
        )
    }
}
