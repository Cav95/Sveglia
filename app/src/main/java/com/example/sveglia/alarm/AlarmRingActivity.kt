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
import androidx.compose.material.icons.rounded.Nfc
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
import com.example.sveglia.data.model.DismissCode
import com.example.sveglia.data.model.DismissCodeType
import com.example.sveglia.data.model.enforceable
import com.example.sveglia.scanner.BarcodeScannerScreen
import com.example.sveglia.scanner.NfcStatus
import com.example.sveglia.scanner.NfcTagReaderEffect
import com.example.sveglia.scanner.openNfcSettings
import com.example.sveglia.scanner.rememberNfcStatus
import com.example.sveglia.SvegliaApplication
import com.example.sveglia.ui.theme.SvegliaTheme

class AlarmRingActivity : ComponentActivity() {

    private sealed interface RegisteredCodeState {
        data object Loading : RegisteredCodeState
        data class Ready(val code: DismissCode?) : RegisteredCodeState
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
                    alarmRepository.registeredCode.collect { code ->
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
                var verifiedScannedCode by remember { mutableStateOf<DismissCode?>(null) }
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

                val nfcStatus = rememberNfcStatus()
                val requiredCode = (registeredCodeState as? RegisteredCodeState.Ready)?.code
                    .enforceable(nfcSupported = nfcStatus != NfcStatus.UNSUPPORTED)
                val isLoadingCode = registeredCodeState is RegisteredCodeState.Loading
                val isDismissEnabled = !isLoadingCode && (requiredCode == null || verifiedScannedCode != null)

                fun onCodePresented(presented: DismissCode) {
                    if (requiredCode == null || presented == requiredCode) {
                        verifiedScannedCode = presented
                        scanErrorCode = null
                        isScannerOpen = false
                    } else {
                        scanErrorCode = presented.value
                    }
                }

                // With an NFC tag registered, the tag can be tapped as soon as the alarm shows.
                NfcTagReaderEffect(
                    enabled = requiredCode?.type == DismissCodeType.NFC &&
                        verifiedScannedCode == null &&
                        nfcStatus == NfcStatus.ENABLED,
                    onTagRead = ::onCodePresented
                )

                if (isScannerOpen) {
                    BackHandler {
                        isScannerOpen = false
                    }
                    Box(modifier = Modifier.fillMaxSize()) {
                        BarcodeScannerScreen(
                            onCodeScanned = { scanned ->
                                DismissCode.barcode(scanned)?.let(::onCodePresented)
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
                        requiredCodeType = requiredCode?.type,
                        nfcStatus = nfcStatus,
                        mismatchCode = scanErrorCode,
                        canSnooze = canSnooze,
                        isCodeVerified = verifiedScannedCode != null,
                        isDismissEnabled = isDismissEnabled,
                        onDismiss = {
                            if (isDismissEnabled) {
                                sendServiceAction(
                                    action = AlarmService.ACTION_DISMISS_ALARM,
                                    alarmId = alarmId,
                                    scannedCode = verifiedScannedCode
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
                        },
                        onOpenNfcSettings = { openNfcSettings() }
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
        scannedCode: DismissCode? = null
    ) {
        val intent = Intent(this, AlarmService::class.java).apply {
            this.action = action
            putExtra(AlarmReceiver.EXTRA_ALARM_ID, alarmId)
            if (scannedCode != null) {
                putExtra(AlarmService.EXTRA_SCANNED_CODE, scannedCode.value)
                putExtra(AlarmService.EXTRA_SCANNED_CODE_TYPE, scannedCode.type.name)
            }
        }
        startService(intent)
    }
}

@Composable
fun AlarmRingScreen(
    formattedTime: String,
    label: String,
    /** Kind of code needed to dismiss, or null if the alarm can be dismissed directly. */
    requiredCodeType: DismissCodeType?,
    nfcStatus: NfcStatus,
    /** Last presented code that did not match the registered one. */
    mismatchCode: String?,
    canSnooze: Boolean,
    isCodeVerified: Boolean,
    isDismissEnabled: Boolean,
    onDismiss: () -> Unit,
    onSnooze: () -> Unit,
    onOpenCamera: () -> Unit,
    onOpenNfcSettings: () -> Unit,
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

                if (requiredCodeType != null) {
                    Spacer(modifier = Modifier.height(24.dp))
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = if (isCodeVerified) {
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
                            val contentColor = if (isCodeVerified) {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            } else {
                                MaterialTheme.colorScheme.onSecondaryContainer
                            }
                            Icon(
                                imageVector = when {
                                    isCodeVerified -> Icons.Rounded.CheckCircle
                                    requiredCodeType == DismissCodeType.NFC -> Icons.Rounded.Nfc
                                    else -> Icons.Rounded.QrCodeScanner
                                },
                                contentDescription = null,
                                tint = contentColor
                            )
                            Text(
                                text = stringResource(
                                    when {
                                        isCodeVerified -> R.string.alarm_ring_scan_verified
                                        requiredCodeType == DismissCodeType.BARCODE ->
                                            R.string.alarm_ring_scan_required
                                        nfcStatus == NfcStatus.ENABLED -> R.string.alarm_ring_nfc_required
                                        else -> R.string.alarm_ring_nfc_disabled
                                    }
                                ),
                                style = MaterialTheme.typography.bodyMedium,
                                color = contentColor
                            )
                        }
                    }
                }

                if (!isCodeVerified && mismatchCode != null && requiredCodeType == DismissCodeType.NFC) {
                    Spacer(modifier = Modifier.height(12.dp))
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.errorContainer,
                            contentColor = MaterialTheme.colorScheme.onErrorContainer
                        )
                    ) {
                        Text(
                            text = stringResource(R.string.alarm_ring_nfc_mismatch, mismatchCode),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                }
            }

            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                val showBarcodeButton = requiredCodeType == DismissCodeType.BARCODE && !isCodeVerified
                val showNfcSettingsButton = requiredCodeType == DismissCodeType.NFC &&
                    !isCodeVerified &&
                    nfcStatus == NfcStatus.DISABLED
                if (showBarcodeButton || showNfcSettingsButton) {
                    Button(
                        onClick = if (showBarcodeButton) onOpenCamera else onOpenNfcSettings,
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
                            imageVector = if (showBarcodeButton) Icons.Rounded.QrCodeScanner else Icons.Rounded.Nfc,
                            contentDescription = null,
                            modifier = Modifier.padding(end = 8.dp)
                        )
                        Text(
                            text = stringResource(
                                if (showBarcodeButton) {
                                    R.string.alarm_ring_scan_button
                                } else {
                                    R.string.nfc_open_settings_button
                                }
                            ),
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
            requiredCodeType = DismissCodeType.NFC,
            nfcStatus = NfcStatus.ENABLED,
            mismatchCode = null,
            canSnooze = true,
            isCodeVerified = false,
            isDismissEnabled = false,
            onDismiss = {},
            onSnooze = {},
            onOpenCamera = {},
            onOpenNfcSettings = {}
        )
    }
}
