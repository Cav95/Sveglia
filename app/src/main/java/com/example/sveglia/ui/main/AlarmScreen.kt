package com.example.sveglia.ui.main

import android.content.res.Resources
import android.text.format.DateFormat
import androidx.activity.compose.rememberLauncherForActivityResult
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.sveglia.R
import com.example.sveglia.data.model.Alarm
import com.example.sveglia.data.model.DismissCode
import com.example.sveglia.data.model.DismissCodeType
import com.example.sveglia.scanner.NfcStatus
import com.example.sveglia.scanner.NfcTagReaderEffect
import com.example.sveglia.scanner.openNfcSettings
import com.example.sveglia.scanner.rememberNfcStatus
import com.example.sveglia.ui.permissions.AppPermissionsState
import com.example.sveglia.ui.theme.SvegliaTheme
import com.example.sveglia.util.AlarmTimeFormatter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.withContext
import java.time.DayOfWeek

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
    permissions: AppPermissionsState,
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current
    val resources = LocalResources.current
    /** Which kind of dismiss code is being registered right now, if any. */
    var registeringCodeType by rememberSaveable { mutableStateOf<DismissCodeType?>(null) }
    val nfcStatus = rememberNfcStatus()

    LaunchedEffect(viewModel, resources) {
        viewModel.events.collectLatest { event ->
            val message = event.toMessage(resources) { hour, minute ->
                AlarmTimeFormatter.formatTime(context, hour, minute)
            }
            snackbarHostState.showSnackbar(message)
        }
    }

    val ringtonePicker = rememberLauncherForActivityResult(PickAlarmRingtone()) { picked ->
        if (picked != null) viewModel.onRingtonePicked(picked.uri?.toString())
    }
    val ringtoneName by produceState<String?>(initialValue = null, uiState.ringtoneUri) {
        value = uiState.ringtoneUri?.let { uri ->
            withContext(Dispatchers.IO) { ringtoneTitle(context, uri.toUri()) }
        }
    }

    NfcTagReaderEffect(
        enabled = registeringCodeType == DismissCodeType.NFC && nfcStatus == NfcStatus.ENABLED,
        onTagRead = { code ->
            viewModel.saveRegisteredCode(code)
            registeringCodeType = null
        }
    )

    when (registeringCodeType) {
        DismissCodeType.BARCODE -> BarcodeScannerOverlay(
            onCodeScanned = { raw ->
                DismissCode.barcode(raw)?.let(viewModel::saveRegisteredCode)
                registeringCodeType = null
            },
            onClose = { registeringCodeType = null },
            modifier = modifier
        )
        DismissCodeType.NFC -> NfcTagPrompt(
            title = stringResource(R.string.nfc_register_title),
            nfcStatus = nfcStatus,
            errorMessage = null,
            onClose = { registeringCodeType = null },
            onOpenNfcSettings = context::openNfcSettings,
            modifier = modifier
        )
        null -> AlarmScreen(
            uiState = uiState,
            snackbarHostState = snackbarHostState,
            missingPermissions = buildMissingPermissionBanners(
                permissions = permissions,
                // The camera is not needed when an NFC tag is used to dismiss alarms.
                needsCamera = uiState.registeredCode?.type != DismissCodeType.NFC
            ),
            ringtoneName = ringtoneName,
            nfcStatus = nfcStatus,
            onScanBarcode = {
                permissions.requestCameraPermission(
                    onGranted = { registeringCodeType = DismissCodeType.BARCODE }
                )
            },
            onReadNfcTag = { registeringCodeType = DismissCodeType.NFC },
            onChangeRingtone = { ringtonePicker.launch(uiState.ringtoneUri?.toUri()) },
            onTimeChanged = viewModel::onTimeChanged,
            onRepeatDayToggled = viewModel::onRepeatDayToggled,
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
    ringtoneName: String?,
    nfcStatus: NfcStatus,
    onScanBarcode: () -> Unit,
    onReadNfcTag: () -> Unit,
    onChangeRingtone: () -> Unit,
    onTimeChanged: (Int, Int) -> Unit,
    onRepeatDayToggled: (DayOfWeek) -> Unit,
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
        is24Hour = DateFormat.is24HourFormat(LocalContext.current)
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

            item(key = "dismiss_code_config_card") {
                DismissCodeConfigCard(
                    registeredCode = uiState.registeredCode,
                    nfcStatus = nfcStatus,
                    onScanBarcode = onScanBarcode,
                    onReadNfcTag = onReadNfcTag
                )
            }

            item(key = "ringtone_card") {
                RingtoneCard(
                    ringtoneName = ringtoneName,
                    onChangeRingtone = onChangeRingtone
                )
            }

            item(key = "alarm_creator") {
                AlarmCreatorCard(
                    uiState = uiState,
                    timePickerState = timePickerState,
                    onRepeatDayToggled = onRepeatDayToggled,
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
    permissions: AppPermissionsState,
    needsCamera: Boolean
): List<PermissionBannerItem> = buildList {
    if (!permissions.hasNotificationPermission) {
        add(
            PermissionBannerItem(
                key = "notification_permission_banner",
                icon = Icons.Rounded.NotificationsActive,
                titleRes = R.string.notification_permission_banner_title,
                bodyRes = R.string.notification_permission_banner_body,
                actionLabelRes = R.string.grant_permission_button,
                onAction = permissions::requestNotificationPermission
            )
        )
    }
    if (needsCamera && !permissions.hasCameraPermission) {
        add(
            PermissionBannerItem(
                key = "camera_permission_banner",
                icon = Icons.Rounded.CameraAlt,
                titleRes = R.string.camera_permission_banner_title,
                bodyRes = R.string.camera_permission_banner_body,
                actionLabelRes = R.string.grant_permission_button,
                onAction = { permissions.requestCameraPermission() }
            )
        )
    }
    if (!permissions.hasExactAlarmPermission) {
        add(
            PermissionBannerItem(
                key = "exact_alarm_permission_banner",
                icon = Icons.Rounded.Schedule,
                titleRes = R.string.exact_alarm_permission_banner_title,
                bodyRes = R.string.exact_alarm_permission_banner_body,
                actionLabelRes = R.string.open_settings_button,
                onAction = permissions::openExactAlarmSettings
            )
        )
    }
    if (!permissions.hasFullScreenIntentPermission) {
        add(
            PermissionBannerItem(
                key = "fullscreen_permission_banner",
                icon = Icons.Rounded.Fullscreen,
                titleRes = R.string.fullscreen_permission_banner_title,
                bodyRes = R.string.fullscreen_permission_banner_body,
                actionLabelRes = R.string.open_settings_button,
                onAction = permissions::openFullScreenIntentSettings
            )
        )
    }
}

private fun AlarmUiEvent.toMessage(
    resources: Resources,
    formatTime: (hour: Int, minute: Int) -> String
): String = when (this) {
    is AlarmUiEvent.Saved -> resources.getString(R.string.alarm_saved_message, formatTime(hour, minute))
    is AlarmUiEvent.Enabled -> resources.getString(R.string.alarm_enabled_message, formatTime(hour, minute))
    AlarmUiEvent.Disabled -> resources.getString(R.string.alarm_disabled_message)
    AlarmUiEvent.Deleted -> resources.getString(R.string.alarm_deleted_message)
    is AlarmUiEvent.CodeSaved -> when (code.type) {
        DismissCodeType.BARCODE -> resources.getString(R.string.barcode_saved_message, code.value)
        DismissCodeType.NFC -> resources.getString(R.string.nfc_saved_message, code.value)
    }
    AlarmUiEvent.RingtoneSaved -> resources.getString(R.string.ringtone_saved_message)
    AlarmUiEvent.Error -> resources.getString(R.string.error_generic_message)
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
                        triggerAtMillis = 1_000_000L,
                        repeatDays = setOf(
                            DayOfWeek.MONDAY,
                            DayOfWeek.TUESDAY,
                            DayOfWeek.WEDNESDAY,
                            DayOfWeek.THURSDAY,
                            DayOfWeek.FRIDAY
                        )
                    ),
                    Alarm(
                        id = 2L,
                        hour = 9,
                        minute = 0,
                        label = "Palestra",
                        isEnabled = false
                    )
                ),
                registeredCode = DismissCode.barcode("8001234567890"),
                selectedHour = 7,
                selectedMinute = 30,
                selectedRepeatDays = setOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY),
                useKeyboardTimeInput = true
            ),
            snackbarHostState = remember { SnackbarHostState() },
            missingPermissions = emptyList(),
            ringtoneName = null,
            nfcStatus = NfcStatus.ENABLED,
            onScanBarcode = {},
            onReadNfcTag = {},
            onChangeRingtone = {},
            onTimeChanged = { _, _ -> },
            onRepeatDayToggled = {},
            onLabelChanged = {},
            onToggleTimeInputMode = {},
            onSaveAlarm = { _, _ -> },
            onToggleAlarm = { _, _ -> },
            onDeleteAlarm = {}
        )
    }
}
