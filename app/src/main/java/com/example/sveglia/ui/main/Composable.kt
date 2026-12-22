package com.example.sveglia.ui.main

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccessTime
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.AlarmAdd
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Nfc
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimeInput
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.sveglia.R
import com.example.sveglia.scanner.BarcodeScannerScreen
import com.example.sveglia.data.model.Alarm
import com.example.sveglia.data.model.DismissCode
import com.example.sveglia.data.model.DismissCodeType
import com.example.sveglia.scanner.NfcStatus
import com.example.sveglia.util.AlarmTimeFormatter
import com.example.sveglia.util.formatAlarmTime
import java.time.DayOfWeek
import java.time.Instant
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale

@Composable
fun BarcodeScannerOverlay(
    onCodeScanned: (String) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onClose)
    Box(modifier = modifier.fillMaxSize()) {
        BarcodeScannerScreen(onCodeScanned = onCodeScanned)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color.Black.copy(alpha = 0.55f))
                .safeDrawingPadding()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onClose) {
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
}

@Composable
private fun SectionCard(
    modifier: Modifier = Modifier,
    horizontalAlignment: Alignment.Horizontal = Alignment.Start,
    verticalArrangement: Arrangement.Vertical = Arrangement.Top,
    content: @Composable ColumnScope.() -> Unit
) {
    ElevatedCard(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            horizontalAlignment = horizontalAlignment,
            verticalArrangement = verticalArrangement,
            content = content
        )
    }
}

@Composable
private fun ButtonLabel(
    icon: ImageVector,
    text: String
) {
    Icon(
        imageVector = icon,
        contentDescription = null
    )
    Spacer(modifier = Modifier.width(8.dp))
    Text(text = text)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AlarmCreatorCard(
    uiState: AlarmUiState,
    timePickerState: TimePickerState,
    onRepeatDayToggled: (DayOfWeek) -> Unit,
    onLabelChanged: (String) -> Unit,
    onToggleTimeInputMode: () -> Unit,
    onSaveAlarm: () -> Unit
) {
    SectionCard(horizontalAlignment = Alignment.CenterHorizontally) {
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

        RepeatDaysSelector(
            selectedDays = uiState.selectedRepeatDays,
            onDayToggled = onRepeatDayToggled
        )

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
            onClick = onSaveAlarm,
            enabled = !uiState.isSaving,
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
        ) {
            ButtonLabel(
                icon = Icons.Rounded.AlarmAdd,
                text = stringResource(R.string.save_alarm_button)
            )
        }
    }
}

@Composable
fun NextAlarmBanner(nextAlarm: Alarm?) {
    val isActive = nextAlarm != null
    val containerColor = if (isActive) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        MaterialTheme.colorScheme.surfaceVariant
    }
    val contentColor = if (isActive) {
        MaterialTheme.colorScheme.onPrimaryContainer
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = containerColor)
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
                tint = contentColor
            )
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                text = if (nextAlarm != null) {
                    // Uses the real trigger time, so a snoozed alarm shows its snooze time.
                    val trigger = Instant.ofEpochMilli(nextAlarm.triggerAtMillis).atZone(ZoneId.systemDefault())
                    stringResource(R.string.next_alarm_banner, formatAlarmTime(trigger.hour, trigger.minute))
                } else {
                    stringResource(R.string.no_active_alarm_banner)
                },
                style = MaterialTheme.typography.titleSmall,
                color = contentColor
            )
        }
    }
}

@Composable
fun PermissionBannerCard(banner: PermissionBannerItem) {
    OutlinedCard(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = banner.icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(banner.titleRes),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = stringResource(banner.bodyRes),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            TextButton(onClick = banner.onAction) {
                Text(text = stringResource(banner.actionLabelRes))
            }
        }
    }
}

@Composable
fun DismissCodeConfigCard(
    registeredCode: DismissCode?,
    nfcStatus: NfcStatus,
    onScanBarcode: () -> Unit,
    onReadNfcTag: () -> Unit
) {
    SectionCard(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = if (registeredCode?.type == DismissCodeType.NFC) {
                    Icons.Rounded.Nfc
                } else {
                    Icons.Rounded.QrCodeScanner
                },
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
            Text(
                text = stringResource(R.string.dismiss_code_section_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
        }

        Text(
            text = when (registeredCode?.type) {
                DismissCodeType.BARCODE ->
                    stringResource(R.string.barcode_registered_label, registeredCode.value)
                DismissCodeType.NFC ->
                    stringResource(R.string.nfc_registered_label, registeredCode.value)
                null -> stringResource(R.string.barcode_not_registered_label)
            },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        if (registeredCode != null) {
            Text(
                text = stringResource(R.string.dismiss_code_replace_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilledTonalButton(
                onClick = onScanBarcode,
                modifier = Modifier.weight(1f)
            ) {
                ButtonLabel(
                    icon = Icons.Rounded.QrCodeScanner,
                    text = stringResource(R.string.barcode_register_button)
                )
            }
            if (nfcStatus != NfcStatus.UNSUPPORTED) {
                FilledTonalButton(
                    onClick = onReadNfcTag,
                    modifier = Modifier.weight(1f)
                ) {
                    ButtonLabel(
                        icon = Icons.Rounded.Nfc,
                        text = stringResource(R.string.nfc_register_button)
                    )
                }
            }
        }
    }
}

/**
 * Full-screen prompt shown while waiting for an NFC tag: asks to tap the tag, or to turn NFC on.
 */
@Composable
fun NfcTagPrompt(
    title: String,
    nfcStatus: NfcStatus,
    errorMessage: String?,
    onClose: () -> Unit,
    onOpenNfcSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onClose)
    Surface(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onClose) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.barcode_scanner_close_cd)
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Text(text = title, style = MaterialTheme.typography.titleMedium)
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Nfc,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(96.dp)
                )
                Text(
                    text = stringResource(
                        if (nfcStatus == NfcStatus.ENABLED) {
                            R.string.nfc_tap_tag_instruction
                        } else {
                            R.string.nfc_disabled_message
                        }
                    ),
                    style = MaterialTheme.typography.bodyLarge,
                    textAlign = TextAlign.Center
                )
                if (nfcStatus == NfcStatus.DISABLED) {
                    Button(onClick = onOpenNfcSettings) {
                        Text(text = stringResource(R.string.nfc_open_settings_button))
                    }
                }
                errorMessage?.let { message ->
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.errorContainer,
                            contentColor = MaterialTheme.colorScheme.onErrorContainer
                        )
                    ) {
                        Text(
                            text = message,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun EmptyAlarmsCard() {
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
fun AlarmItemCard(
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
                    text = formatAlarmTime(alarm.hour, alarm.minute),
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    color = if (alarm.isEnabled) {
                        MaterialTheme.colorScheme.onSurface
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    }
                )
                val statusLabel = stringResource(
                    if (alarm.isEnabled) R.string.alarm_active_status else R.string.alarm_inactive_status
                )
                Text(
                    text = alarm.label.ifBlank { statusLabel },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = repeatSummary(alarm.repeatDays),
                    style = MaterialTheme.typography.bodySmall,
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

@Composable
fun RingtoneCard(
    ringtoneName: String?,
    onChangeRingtone: () -> Unit
) {
    SectionCard(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.MusicNote,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
            Text(
                text = stringResource(R.string.ringtone_section_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
        }

        Text(
            text = ringtoneName ?: stringResource(R.string.ringtone_default),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        FilledTonalButton(
            onClick = onChangeRingtone,
            modifier = Modifier.fillMaxWidth()
        ) {
            ButtonLabel(
                icon = Icons.Rounded.MusicNote,
                text = stringResource(R.string.ringtone_change_button)
            )
        }
    }
}

@Composable
private fun RepeatDaysSelector(
    selectedDays: Set<DayOfWeek>,
    onDayToggled: (DayOfWeek) -> Unit
) {
    val locale = currentLocale()
    val days = remember(locale) { AlarmTimeFormatter.orderedDaysOfWeek(locale) }

    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = stringResource(R.string.repeat_section_title),
            style = MaterialTheme.typography.titleSmall
        )
        Spacer(modifier = Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            days.forEach { day ->
                val isSelected = day in selectedDays
                val fullName = day.getDisplayName(TextStyle.FULL, locale)
                Surface(
                    checked = isSelected,
                    onCheckedChange = { onDayToggled(day) },
                    shape = CircleShape,
                    color = if (isSelected) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.surfaceVariant
                    },
                    contentColor = if (isSelected) {
                        MaterialTheme.colorScheme.onPrimary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier
                        .weight(1f)
                        .aspectRatio(1f)
                        .semantics { contentDescription = fullName }
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = day.getDisplayName(TextStyle.SHORT, locale),
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1
                        )
                    }
                }
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = repeatSummary(selectedDays),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun repeatSummary(days: Set<DayOfWeek>): String = when (days.size) {
    0 -> stringResource(R.string.repeat_once)
    7 -> stringResource(R.string.repeat_every_day)
    else -> AlarmTimeFormatter.formatDays(days, currentLocale())
}

@Composable
private fun currentLocale(): Locale = LocalConfiguration.current.locales[0]
