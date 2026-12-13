package com.example.sveglia.ui.main

import android.content.res.Resources
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.sveglia.R
import com.example.sveglia.data.model.Alarm
import com.example.sveglia.ui.theme.SvegliaTheme
import kotlinx.coroutines.flow.collectLatest

@Immutable
data class PermissionBannerItem(
    val key: String,
    val icon: ImageVector,
    @StringRes val titleRes: Int,
    @StringRes val bodyRes: Int,
    @StringRes val actionLabelRes: Int,
    val onAction: () -> Unit
)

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
    val resources = LocalResources.current

    LaunchedEffect(viewModel, resources) {
        viewModel.events.collectLatest { event ->
            snackbarHostState.showSnackbar(event.toMessage(resources))
        }
    }

    if (isBarcodeScannerOpen) {
        BarcodeScannerOverlay(
            onCodeScanned = { code ->
                viewModel.saveRegisteredBarcode(code)
                onCloseBarcodeScanner()
            },
            onClose = onCloseBarcodeScanner,
            modifier = modifier
        )
    } else {
        val missingPermissions = buildMissingPermissionBanners(
            hasNotificationPermission = hasNotificationPermission,
            onRequestNotificationPermission = onRequestNotificationPermission,
            hasCameraPermission = hasCameraPermission,
            onRequestCameraPermission = onRequestCameraPermission,
            hasExactAlarmPermission = hasExactAlarmPermission,
            onRequestExactAlarmPermission = onRequestExactAlarmPermission,
            hasFullScreenIntentPermission = hasFullScreenIntentPermission,
            onRequestFullScreenIntentPermission = onRequestFullScreenIntentPermission
        )

        AlarmScreen(
            uiState = uiState,
            snackbarHostState = snackbarHostState,
            missingPermissions = missingPermissions,
            onScanOrUpdateBarcode = onOpenBarcodeScanner,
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
    missingPermissions: List<PermissionBannerItem>,
    onScanOrUpdateBarcode: () -> Unit,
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

            items(
                items = missingPermissions,
                key = { it.key }
            ) { banner ->
                PermissionBannerCard(banner = banner)
            }

            item(key = "barcode_config_card") {
                BarcodeConfigCard(
                    registeredBarcode = uiState.registeredBarcode,
                    onScanOrUpdate = onScanOrUpdateBarcode
                )
            }

            item(key = "alarm_creator") {
                AlarmCreatorCard(
                    uiState = uiState,
                    timePickerState = timePickerState,
                    onLabelChanged = onLabelChanged,
                    onToggleTimeInputMode = onToggleTimeInputMode,
                    onSaveAlarm = {
                        onSaveAlarm(timePickerState.hour, timePickerState.minute)
                    }
                )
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

private fun buildMissingPermissionBanners(
    hasNotificationPermission: Boolean,
    onRequestNotificationPermission: () -> Unit,
    hasCameraPermission: Boolean,
    onRequestCameraPermission: () -> Unit,
    hasExactAlarmPermission: Boolean,
    onRequestExactAlarmPermission: () -> Unit,
    hasFullScreenIntentPermission: Boolean,
    onRequestFullScreenIntentPermission: () -> Unit
): List<PermissionBannerItem> = buildList {
    if (!hasNotificationPermission) {
        add(
            PermissionBannerItem(
                key = "notification_permission_banner",
                icon = Icons.Rounded.NotificationsActive,
                titleRes = R.string.notification_permission_banner_title,
                bodyRes = R.string.notification_permission_banner_body,
                actionLabelRes = R.string.grant_permission_button,
                onAction = onRequestNotificationPermission
            )
        )
    }
    if (!hasCameraPermission) {
        add(
            PermissionBannerItem(
                key = "camera_permission_banner",
                icon = Icons.Rounded.CameraAlt,
                titleRes = R.string.camera_permission_banner_title,
                bodyRes = R.string.camera_permission_banner_body,
                actionLabelRes = R.string.grant_permission_button,
                onAction = onRequestCameraPermission
            )
        )
    }
    if (!hasExactAlarmPermission) {
        add(
            PermissionBannerItem(
                key = "exact_alarm_permission_banner",
                icon = Icons.Rounded.Schedule,
                titleRes = R.string.exact_alarm_permission_banner_title,
                bodyRes = R.string.exact_alarm_permission_banner_body,
                actionLabelRes = R.string.open_settings_button,
                onAction = onRequestExactAlarmPermission
            )
        )
    }
    if (!hasFullScreenIntentPermission) {
        add(
            PermissionBannerItem(
                key = "fullscreen_permission_banner",
                icon = Icons.Rounded.Fullscreen,
                titleRes = R.string.fullscreen_permission_banner_title,
                bodyRes = R.string.fullscreen_permission_banner_body,
                actionLabelRes = R.string.open_settings_button,
                onAction = onRequestFullScreenIntentPermission
            )
        )
    }
}

private fun AlarmUiEvent.toMessage(resources: Resources): String = when (this) {
    is AlarmUiEvent.Saved -> resources.getString(R.string.alarm_saved_message, formattedTime)
    is AlarmUiEvent.Enabled -> resources.getString(R.string.alarm_enabled_message, formattedTime)
    AlarmUiEvent.Disabled -> resources.getString(R.string.alarm_disabled_message)
    AlarmUiEvent.Deleted -> resources.getString(R.string.alarm_deleted_message)
    is AlarmUiEvent.BarcodeSaved -> resources.getString(R.string.barcode_saved_message, code)
    AlarmUiEvent.BarcodeCleared -> resources.getString(R.string.barcode_cleared_message)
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
            missingPermissions = emptyList(),
            onScanOrUpdateBarcode = {},
            onTimeChanged = { _, _ -> },
            onLabelChanged = {},
            onToggleTimeInputMode = {},
            onSaveAlarm = { _, _ -> },
            onToggleAlarm = { _, _ -> },
            onDeleteAlarm = {}
        )
    }
}
