package com.example.sveglia.ui.main

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccessTime
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.AlarmAdd
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimeInput
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.sveglia.R
import com.example.sveglia.Scanner.BarcodeScannerScreen
import com.example.sveglia.data.model.Alarm
import com.example.sveglia.ui.theme.SvegliaTheme
import kotlinx.coroutines.flow.collectLatest

@Composable
fun AlarmRoute(
    viewModel: AlarmViewModel,
    hasNotificationPermission: Boolean,
    onRequestNotificationPermission: () -> Unit,
    hasCameraPermission: Boolean,
    onRequestCameraPermission: () -> Unit,
    hasExactAlarmPermission: Boolean,
    onRequestExactAlarmPermission: () -> Unit,
    hasFullScreenIntentPermission: Boolean,
    onRequestFullScreenIntentPermission: () -> Unit,
    isBarcodeScannerOpen: Boolean,
    onOpenBarcodeScanner: () -> Unit,
    onCloseBarcodeScanner: () -> Unit,
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current

    LaunchedEffect(viewModel, context) {
        viewModel.events.collectLatest { event ->
            val message = when (event) {
                is AlarmUiEvent.Saved ->
                    context.getString(R.string.alarm_saved_message, event.formattedTime)
                is AlarmUiEvent.Enabled ->
                    context.getString(R.string.alarm_enabled_message, event.formattedTime)
                AlarmUiEvent.Disabled ->
                    context.getString(R.string.alarm_disabled_message)
                AlarmUiEvent.Deleted ->
                    context.getString(R.string.alarm_deleted_message)
                is AlarmUiEvent.BarcodeSaved ->
                    context.getString(R.string.barcode_saved_message, event.code)
                AlarmUiEvent.BarcodeCleared ->
                    context.getString(R.string.barcode_cleared_message)
            }
            snackbarHostState.showSnackbar(message)
        }
    }

    if (isBarcodeScannerOpen) {
        BackHandler(onBack = onCloseBarcodeScanner)
        Box(modifier = modifier.fillMaxSize()) {
            BarcodeScannerScreen(
                onCodeScanned = { code ->
                    viewModel.saveRegisteredBarcode(code)
                    onCloseBarcodeScanner()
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
                IconButton(onClick = onCloseBarcodeScanner) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.barcode_scanner_close_cd),
                        tint = Color.White
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.barcode_scanner_register_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = Color.White
                )
            }
        }
    } else {
        AlarmScreen(
            uiState = uiState,
            snackbarHostState = snackbarHostState,
            hasNotificationPermission = hasNotificationPermission,
            onRequestNotificationPermission = onRequestNotificationPermission,
            hasCameraPermission = hasCameraPermission,
            onRequestCameraPermission = onRequestCameraPermission,
            hasExactAlarmPermission = hasExactAlarmPermission,
            onRequestExactAlarmPermission = onRequestExactAlarmPermission,
            hasFullScreenIntentPermission = hasFullScreenIntentPermission,
            onRequestFullScreenIntentPermission = onRequestFullScreenIntentPermission,
            onScanOrUpdateBarcode = onOpenBarcodeScanner,
            onClearBarcode = viewModel::clearRegisteredBarcode,
            onTimeChanged = viewModel::onTimeChanged,
            onLabelChanged = viewModel::onLabelChanged,
            onToggleTimeInputMode = viewModel::onToggleTimeInputMode,
            onSaveAlarm = viewModel::saveAlarm,
            onToggleAlarm = viewModel::setAlarmEnabled,
            onDeleteAlarm = viewModel::deleteAlarm,
            modifier = modifier
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AlarmScreen(
    uiState: AlarmUiState,
    snackbarHostState: SnackbarHostState,
    hasNotificationPermission: Boolean,
    onRequestNotificationPermission: () -> Unit,
    hasCameraPermission: Boolean,
    onRequestCameraPermission: () -> Unit,
    hasExactAlarmPermission: Boolean,
    onRequestExactAlarmPermission: () -> Unit,
    hasFullScreenIntentPermission: Boolean,
    onRequestFullScreenIntentPermission: () -> Unit,
    onScanOrUpdateBarcode: () -> Unit,
    onClearBarcode: () -> Unit,
    onTimeChanged: (Int, Int) -> Unit,
    onLabelChanged: (String) -> Unit,
    onToggleTimeInputMode: () -> Unit,
    onSaveAlarm: (Int, Int) -> Unit,
    onToggleAlarm: (Long, Boolean) -> Unit,
    onDeleteAlarm: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    val timePickerState = rememberTimePickerState(
        initialHour = uiState.selectedHour,
        initialMinute = uiState.selectedMinute,
        is24Hour = true
    )

    LaunchedEffect(timePickerState) {
        snapshotFlow { timePickerState.hour to timePickerState.minute }
            .collectLatest { time ->
                onTimeChanged(time.first, time.second)
            }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.screen_title),
                        fontWeight = FontWeight.SemiBold
                    )
                }
            )
        },
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .consumeWindowInsets(innerPadding),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = innerPadding.calculateTopPadding() + 8.dp,
                bottom = innerPadding.calculateBottomPadding() + 24.dp
            ),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item(key = "next_alarm_banner") {
                NextAlarmBanner(nextAlarm = uiState.nextActiveAlarm)
            }

            if (!hasNotificationPermission) {
                item(key = "notification_permission_banner") {
                    PermissionBannerCard(
                        icon = Icons.Rounded.NotificationsActive,
                        title = stringResource(R.string.notification_permission_banner_title),
                        body = stringResource(R.string.notification_permission_banner_body),
                        actionLabel = stringResource(R.string.grant_permission_button),
                        onActionClick = onRequestNotificationPermission
                    )
                }
            }

            if (!hasCameraPermission) {
                item(key = "camera_permission_banner") {
                    PermissionBannerCard(
                        icon = Icons.Rounded.CameraAlt,
                        title = stringResource(R.string.camera_permission_banner_title),
                        body = stringResource(R.string.camera_permission_banner_body),
                        actionLabel = stringResource(R.string.grant_permission_button),
                        onActionClick = onRequestCameraPermission
                    )
                }
            }

            if (!hasExactAlarmPermission) {
                item(key = "exact_alarm_permission_banner") {
                    PermissionBannerCard(
                        icon = Icons.Rounded.Schedule,
                        title = stringResource(R.string.exact_alarm_permission_banner_title),
                        body = stringResource(R.string.exact_alarm_permission_banner_body),
                        actionLabel = stringResource(R.string.open_settings_button),
                        onActionClick = onRequestExactAlarmPermission
                    )
                }
            }

            if (!hasFullScreenIntentPermission) {
                item(key = "fullscreen_permission_banner") {
                    PermissionBannerCard(
                        icon = Icons.Rounded.Fullscreen,
                        title = stringResource(R.string.fullscreen_permission_banner_title),
                        body = stringResource(R.string.fullscreen_permission_banner_body),
                        actionLabel = stringResource(R.string.open_settings_button),
                        onActionClick = onRequestFullScreenIntentPermission
                    )
                }
            }

            item(key = "barcode_config_card") {
                BarcodeConfigCard(
                    registeredBarcode = uiState.registeredBarcode,
                    onScanOrUpdate = onScanOrUpdateBarcode,
                    onClear = onClearBarcode
                )
            }

            item(key = "alarm_creator") {
                ElevatedCard(
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = stringResource(R.string.set_alarm_section_title),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            IconButton(onClick = onToggleTimeInputMode) {
                                Icon(
                                    imageVector = if (uiState.useKeyboardTimeInput) {
                                        Icons.Rounded.AccessTime
                                    } else {
                                        Icons.Rounded.Keyboard
                                    },
                                    contentDescription = stringResource(R.string.switch_time_input_cd)
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        if (uiState.useKeyboardTimeInput) {
                            TimeInput(state = timePickerState)
                        } else {
                            TimePicker(state = timePickerState)
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        OutlinedTextField(
                            value = uiState.labelInput,
                            onValueChange = onLabelChanged,
                            label = { Text(stringResource(R.string.alarm_label_hint)) },
                            placeholder = { Text(stringResource(R.string.alarm_label_placeholder)) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )

                        Spacer(modifier = Modifier.height(16.dp))

                        Button(
                            onClick = {
                                onSaveAlarm(timePickerState.hour, timePickerState.minute)
                            },
                            enabled = !uiState.isSaving,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AlarmAdd,
                                contentDescription = null
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(text = stringResource(R.string.save_alarm_button))
                        }
                    }
                }
            }

            item(key = "saved_alarms_header") {
                Text(
                    text = stringResource(R.string.saved_alarms_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }

            if (uiState.alarms.isEmpty()) {
                item(key = "empty_alarms") {
                    EmptyAlarmsCard()
                }
            } else {
                items(
                    items = uiState.alarms,
                    key = { alarm -> alarm.id }
                ) { alarm ->
                    AlarmItemCard(
                        alarm = alarm,
                        onToggle = { enabled -> onToggleAlarm(alarm.id, enabled) },
                        onDelete = { onDeleteAlarm(alarm.id) }
                    )
                }
            }
        }
    }
}

@Composable
private fun NextAlarmBanner(nextAlarm: Alarm?) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = if (nextAlarm != null) {
                MaterialTheme.colorScheme.primaryContainer
            } else {
                MaterialTheme.colorScheme.surfaceVariant
            }
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Rounded.Alarm,
                contentDescription = null,
                tint = if (nextAlarm != null) {
                    MaterialTheme.colorScheme.onPrimaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                }
            )
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                text = if (nextAlarm != null) {
                    stringResource(R.string.next_alarm_banner, nextAlarm.formattedTime())
                } else {
                    stringResource(R.string.no_active_alarm_banner)
                },
                style = MaterialTheme.typography.titleSmall,
                color = if (nextAlarm != null) {
                    MaterialTheme.colorScheme.onPrimaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                }
            )
        }
    }
}

@Composable
private fun PermissionBannerCard(
    icon: ImageVector,
    title: String,
    body: String,
    actionLabel: String,
    onActionClick: () -> Unit
) {
    OutlinedCard(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = body,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            TextButton(onClick = onActionClick) {
                Text(text = actionLabel)
            }
        }
    }
}

@Composable
private fun BarcodeConfigCard(
    registeredBarcode: String?,
    onScanOrUpdate: () -> Unit,
    onClear: () -> Unit
) {
    ElevatedCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.QrCodeScanner,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = stringResource(R.string.barcode_section_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
            }

            Text(
                text = if (!registeredBarcode.isNullOrBlank()) {
                    stringResource(R.string.barcode_registered_label, registeredBarcode)
                } else {
                    stringResource(R.string.barcode_not_registered_label)
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilledTonalButton(
                    onClick = onScanOrUpdate,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.QrCodeScanner,
                        contentDescription = null
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (!registeredBarcode.isNullOrBlank()) {
                            stringResource(R.string.barcode_update_button)
                        } else {
                            stringResource(R.string.barcode_register_button)
                        }
                    )
                }

                if (!registeredBarcode.isNullOrBlank()) {
                    OutlinedButton(onClick = onClear) {
                        Text(text = stringResource(R.string.barcode_clear_button))
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyAlarmsCard() {
    OutlinedCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = stringResource(R.string.no_alarms_title),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Medium
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = stringResource(R.string.no_alarms_subtitle),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun AlarmItemCard(
    alarm: Alarm,
    onToggle: (Boolean) -> Unit,
    onDelete: () -> Unit
) {
    ElevatedCard(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = alarm.formattedTime(),
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    color = if (alarm.isEnabled) {
                        MaterialTheme.colorScheme.onSurface
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    }
                )
                val subtitle = if (alarm.label.isNotBlank()) {
                    alarm.label
                } else if (alarm.isEnabled) {
                    stringResource(R.string.alarm_active_status)
                } else {
                    stringResource(R.string.alarm_inactive_status)
                }
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Switch(
                checked = alarm.isEnabled,
                onCheckedChange = onToggle
            )

            IconButton(onClick = onDelete) {
                Icon(
                    imageVector = Icons.Rounded.DeleteOutline,
                    contentDescription = stringResource(R.string.delete_alarm_cd)
                )
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun AlarmScreenPreview() {
    SvegliaTheme(dynamicColor = false) {
        AlarmScreen(
            uiState = AlarmUiState(
                alarms = listOf(
                    Alarm(
                        id = 1L,
                        hour = 7,
                        minute = 30,
                        label = "Lavoro",
                        isEnabled = true,
                        triggerAtMillis = 1_000_000L
                    ),
                    Alarm(
                        id = 2L,
                        hour = 9,
                        minute = 0,
                        label = "Palestra",
                        isEnabled = false
                    )
                ),
                registeredBarcode = "8001234567890",
                selectedHour = 7,
                selectedMinute = 30,
                useKeyboardTimeInput = true
            ),
            snackbarHostState = remember { SnackbarHostState() },
            hasNotificationPermission = true,
            onRequestNotificationPermission = {},
            hasCameraPermission = true,
            onRequestCameraPermission = {},
            hasExactAlarmPermission = true,
            onRequestExactAlarmPermission = {},
            hasFullScreenIntentPermission = true,
            onRequestFullScreenIntentPermission = {},
            onScanOrUpdateBarcode = {},
            onClearBarcode = {},
            onTimeChanged = { _, _ -> },
            onLabelChanged = {},
            onToggleTimeInputMode = {},
            onSaveAlarm = { _, _ -> },
            onToggleAlarm = { _, _ -> },
            onDeleteAlarm = {}
        )
    }
}
