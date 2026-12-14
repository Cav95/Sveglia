package com.example.sveglia.util

import android.content.Context
import android.text.format.DateFormat
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import java.time.DayOfWeek
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.WeekFields
import java.util.Locale

/**
 * Formats alarm times and days following the user's locale and 12/24-hour setting.
 */
object AlarmTimeFormatter {

    fun formatTime(context: Context, hour: Int, minute: Int): String {
        val locale = context.locale()
        val skeleton = if (DateFormat.is24HourFormat(context)) "Hm" else "hm"
        val pattern = DateFormat.getBestDateTimePattern(locale, skeleton)
        return DateTimeFormatter.ofPattern(pattern, locale).format(LocalTime.of(hour, minute))
    }

    /** The 7 days of the week, starting from the locale's first day (e.g. Monday in Italy). */
    fun orderedDaysOfWeek(locale: Locale): List<DayOfWeek> {
        val first = WeekFields.of(locale).firstDayOfWeek
        return (0L until 7L).map { first.plus(it) }
    }

    /** Short day names joined in week order, e.g. "lun, mer, ven". */
    fun formatDays(days: Set<DayOfWeek>, locale: Locale): String =
        orderedDaysOfWeek(locale)
            .filter { it in days }
            .joinToString(", ") { it.getDisplayName(TextStyle.SHORT, locale) }

    private fun Context.locale(): Locale = resources.configuration.locales[0]
}

@Composable
fun formatAlarmTime(hour: Int, minute: Int): String =
    AlarmTimeFormatter.formatTime(LocalContext.current, hour, minute)
