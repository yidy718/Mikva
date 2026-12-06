package dev.yidy.mikva.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.yidy.mikva.data.hours.DayHoursDraft
import dev.yidy.mikva.data.hours.Weekday
import dev.yidy.mikva.data.hours.WeeklyHoursDraft
import java.util.Locale

private data class HoursTimePickerTarget(
    val day: Weekday,
    val isOpenField: Boolean,
    val initialHour: Int,
    val initialMinute: Int,
)

/**
 * Reusable Material 3 24-hour time picker dialog returning `"HH:MM"`.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MikvaTimePickerDialog(
    title: String,
    initialHour: Int,
    initialMinute: Int,
    isHebrew: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    val state = rememberTimePickerState(
        initialHour = initialHour.coerceIn(0, 23),
        initialMinute = initialMinute.coerceIn(0, 59),
        is24Hour = true,
    )
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold) },
        text = {
            TimePicker(state = state)
        },
        confirmButton = {
            Button(
                onClick = {
                    val formatted = String.format(Locale.US, "%02d:%02d", state.hour, state.minute)
                    onConfirm(formatted)
                }
            ) {
                Text(if (isHebrew) "אישור" else "OK")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(if (isHebrew) "ביטול" else "Cancel")
            }
        },
    )
}

/**
 * Shared weekly opening-hours editor (Sun..Sat) used on Add a Place and Update Hours.
 * Produces `WeeklyHoursDraft` matching `places.hours_of_operation`.
 */
@Composable
fun HoursEditor(
    value: WeeklyHoursDraft,
    enabled: Boolean,
    isHebrew: Boolean,
    onChange: (WeeklyHoursDraft) -> Unit,
) {
    var lastEditedDay by remember { mutableStateOf<Weekday?>(null) }
    var pickerTarget by remember { mutableStateOf<HoursTimePickerTarget?>(null) }

    val copySourceDay = lastEditedDay?.takeIf { !value.get(it).isEmpty }
        ?: Weekday.WEEKDAYS_SUN_THU.firstOrNull { !value.get(it).isEmpty }
        ?: Weekday.entries.firstOrNull { !value.get(it).isEmpty }

    pickerTarget?.let { target ->
        val dayLabel = target.day.shortLabel(isHebrew)
        val fieldLabel = if (target.isOpenField) {
            if (isHebrew) "פתיחה" else "Open"
        } else {
            if (isHebrew) "סגירה" else "Close"
        }
        MikvaTimePickerDialog(
            title = "$dayLabel · $fieldLabel",
            initialHour = target.initialHour,
            initialMinute = target.initialMinute,
            isHebrew = isHebrew,
            onDismiss = { pickerTarget = null },
            onConfirm = { picked ->
                val prev = value.get(target.day)
                val updated = if (target.isOpenField) {
                    prev.copy(open = picked, closed = false)
                } else {
                    prev.copy(close = picked, closed = false)
                }
                lastEditedDay = target.day
                onChange(value.withDay(target.day, updated))
                pickerTarget = null
            },
        )
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FilledTonalButton(
                onClick = {
                    val src = copySourceDay ?: return@FilledTonalButton
                    onChange(value.copyDayToWeekdays(src))
                },
                enabled = enabled && copySourceDay != null,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
            ) {
                Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(
                    text = if (isHebrew) "העתק לכל ימי החול" else "Copy to all weekdays",
                    style = MaterialTheme.typography.labelLarge,
                )
            }
            if (value.hasAnyHours()) {
                TextButton(
                    onClick = {
                        lastEditedDay = null
                        onChange(WeeklyHoursDraft())
                    },
                    enabled = enabled,
                ) {
                    Text(if (isHebrew) "נקה הכל" else "Clear all")
                }
            }
        }

        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)),
        ) {
            Column {
                Weekday.entries.forEachIndexed { idx, day ->
                    val entry = value.get(day)
                    HoursDayRow(
                        day = day,
                        entry = entry,
                        enabled = enabled,
                        isHebrew = isHebrew,
                        onToggleClosed = { closed ->
                            lastEditedDay = day
                            val next = if (closed) {
                                DayHoursDraft(closed = true)
                            } else {
                                DayHoursDraft(open = entry.open, close = entry.close, closed = false)
                            }
                            onChange(value.withDay(day, next))
                        },
                        onPickOpen = {
                            val (h, m) = parseHourMinute(entry.open, defaultHour = 9, defaultMinute = 0)
                            pickerTarget = HoursTimePickerTarget(day, isOpenField = true, initialHour = h, initialMinute = m)
                        },
                        onPickClose = {
                            val (h, m) = parseHourMinute(entry.close, defaultHour = 17, defaultMinute = 0)
                            pickerTarget = HoursTimePickerTarget(day, isOpenField = false, initialHour = h, initialMinute = m)
                        },
                        onClearDay = {
                            onChange(value.withDay(day, DayHoursDraft()))
                        },
                    )
                    if (idx < Weekday.entries.lastIndex) {
                        HorizontalDivider()
                    }
                }
            }
        }
    }
}

@Composable
private fun HoursDayRow(
    day: Weekday,
    entry: DayHoursDraft,
    enabled: Boolean,
    isHebrew: Boolean,
    onToggleClosed: (Boolean) -> Unit,
    onPickOpen: () -> Unit,
    onPickClose: () -> Unit,
    onClearDay: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text = day.shortLabel(isHebrew),
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.width(52.dp),
        )

        FilterChip(
            selected = entry.closed,
            onClick = { onToggleClosed(!entry.closed) },
            enabled = enabled,
            label = { Text(if (isHebrew) "סגור" else "Closed", style = MaterialTheme.typography.labelMedium) },
        )

        if (!entry.closed) {
            OutlinedButton(
                onClick = onPickOpen,
                enabled = enabled,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                modifier = Modifier.weight(1f),
            ) {
                Icon(Icons.Filled.AccessTime, contentDescription = null, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(4.dp))
                Text(
                    text = entry.open.ifBlank { if (isHebrew) "פתיחה" else "Open" },
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                )
            }
            Text("–", style = MaterialTheme.typography.bodyMedium)
            OutlinedButton(
                onClick = onPickClose,
                enabled = enabled,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                modifier = Modifier.weight(1f),
            ) {
                Icon(Icons.Filled.AccessTime, contentDescription = null, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(4.dp))
                Text(
                    text = entry.close.ifBlank { if (isHebrew) "סגירה" else "Close" },
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                )
            }
        } else {
            Spacer(Modifier.weight(1f))
        }

        if (!entry.isEmpty) {
            IconButton(
                onClick = onClearDay,
                enabled = enabled,
                modifier = Modifier.size(28.dp),
            ) {
                Icon(
                    imageVector = Icons.Filled.Close,
                    contentDescription = if (isHebrew) "נקה יום" else "Clear day",
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}

internal fun parseHourMinute(raw: String, defaultHour: Int, defaultMinute: Int): Pair<Int, Int> {
    val parts = raw.trim().split(":")
    val h = parts.getOrNull(0)?.toIntOrNull()
    val m = parts.getOrNull(1)?.toIntOrNull()
    return if (h != null && m != null && h in 0..23 && m in 0..59) {
        h to m
    } else {
        defaultHour to defaultMinute
    }
}
