package dev.yidy.mikva.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import dev.yidy.mikva.data.format.PlaceFormatter
import dev.yidy.mikva.data.submit.MinyanDraft
import dev.yidy.mikva.data.submit.MinyanScheduleBuilder
import java.util.UUID

/**
 * Shared shul minyan-times editor matching `src/components/minyanim/MinyanEditor.tsx`.
 * Used on both Add a Place (shul) and Update Minyan Times.
 */
@Composable
fun MinyanEditor(
    value: List<MinyanDraft>,
    enabled: Boolean,
    isHebrew: Boolean,
    onChange: (List<MinyanDraft>) -> Unit,
) {
    var timePickerDraftId by remember { mutableStateOf<String?>(null) }

    val pickerDraft = timePickerDraftId?.let { id -> value.firstOrNull { it.id == id } }
    if (pickerDraft != null) {
        val (h, m) = parseHourMinute(pickerDraft.fixedTime, defaultHour = 7, defaultMinute = 0)
        MikvaTimePickerDialog(
            title = PlaceFormatter.prayerLabel(pickerDraft.prayer, isHebrew),
            initialHour = h,
            initialMinute = m,
            isHebrew = isHebrew,
            onDismiss = { timePickerDraftId = null },
            onConfirm = { picked ->
                onChange(value.map { if (it.id == pickerDraft.id) it.copy(fixedTime = picked) else it })
                timePickerDraftId = null
            },
        )
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (value.isEmpty()) {
            Text(
                text = if (isHebrew) "עדיין לא נוספו זמני מניינים." else "No minyan times listed yet.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        for (draft in value) {
            MinyanDraftCard(
                draft = draft,
                enabled = enabled,
                isHebrew = isHebrew,
                canDuplicate = value.size < MinyanScheduleBuilder.MAX_ROWS,
                onUpdate = { updated ->
                    onChange(value.map { if (it.id == draft.id) updated else it })
                },
                onPickFixedTime = { timePickerDraftId = draft.id },
                onDuplicate = {
                    if (value.size < MinyanScheduleBuilder.MAX_ROWS) {
                        onChange(value + draft.copy(id = UUID.randomUUID().toString()))
                    }
                },
                onDelete = {
                    onChange(value.filterNot { it.id == draft.id })
                },
            )
        }

        OutlinedButton(
            onClick = {
                if (value.size < MinyanScheduleBuilder.MAX_ROWS) {
                    onChange(value + MinyanScheduleBuilder.newDefaultDraft())
                }
            },
            enabled = enabled && value.size < MinyanScheduleBuilder.MAX_ROWS,
        ) {
            Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(if (isHebrew) "הוספת מניין" else "Add minyan")
        }

        Text(
            text = if (isHebrew) {
                "זמנים לפי זמן היום (שקיעה, הנץ וכו׳) מתעדכנים אוטומטית לאורך השנה."
            } else {
                "Zman-based times (shkiah, neitz, etc.) adjust automatically throughout the year."
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MinyanDraftCard(
    draft: MinyanDraft,
    enabled: Boolean,
    isHebrew: Boolean,
    canDuplicate: Boolean,
    onUpdate: (MinyanDraft) -> Unit,
    onPickFixedTime: () -> Unit,
    onDuplicate: () -> Unit,
    onDelete: () -> Unit,
) {
    val problem = MinyanScheduleBuilder.draftProblem(draft)
    var prayerMenuOpen by remember { mutableStateOf(false) }
    var zmanMenuOpen by remember { mutableStateOf(false) }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)),
        border = if (problem != null) BorderStroke(1.5.dp, MaterialTheme.colorScheme.error) else null,
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // Row 1: Prayer selector + Copy + Delete
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Box(modifier = Modifier.weight(1f)) {
                    OutlinedButton(
                        onClick = { prayerMenuOpen = true },
                        enabled = enabled,
                        modifier = Modifier.fillMaxWidth(),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    ) {
                        Text(
                            text = PlaceFormatter.prayerLabel(draft.prayer, isHebrew),
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f),
                        )
                        Icon(Icons.Filled.ArrowDropDown, contentDescription = null)
                    }
                    DropdownMenu(
                        expanded = prayerMenuOpen,
                        onDismissRequest = { prayerMenuOpen = false },
                    ) {
                        for (prayer in MinyanScheduleBuilder.PRAYERS) {
                            DropdownMenuItem(
                                text = { Text(PlaceFormatter.prayerLabel(prayer, isHebrew)) },
                                onClick = {
                                    prayerMenuOpen = false
                                    onUpdate(draft.copy(prayer = prayer))
                                },
                            )
                        }
                    }
                }

                IconButton(
                    onClick = onDuplicate,
                    enabled = enabled && canDuplicate,
                ) {
                    Icon(
                        imageVector = Icons.Filled.ContentCopy,
                        contentDescription = if (isHebrew) "שכפול שורה" else "Duplicate row",
                        modifier = Modifier.size(20.dp),
                    )
                }
                IconButton(
                    onClick = onDelete,
                    enabled = enabled,
                ) {
                    Icon(
                        imageVector = Icons.Filled.Delete,
                        contentDescription = if (isHebrew) "מחיקת שורה" else "Remove row",
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }

            // Row 2: Fixed vs Zman toggle + Time controls
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FilterChip(
                    selected = draft.timeType != "zman",
                    onClick = { onUpdate(draft.copy(timeType = "fixed")) },
                    enabled = enabled,
                    label = { Text(if (isHebrew) "שעה קבועה" else "Fixed time") },
                )
                FilterChip(
                    selected = draft.timeType == "zman",
                    onClick = {
                        onUpdate(
                            draft.copy(
                                timeType = "zman",
                                zman = draft.zman.takeIf { it in MinyanScheduleBuilder.ZMANIM } ?: "sunset",
                            )
                        )
                    },
                    enabled = enabled,
                    label = { Text(if (isHebrew) "לפי זמן היום" else "Zman") },
                )
            }

            if (draft.timeType != "zman") {
                OutlinedButton(
                    onClick = onPickFixedTime,
                    enabled = enabled,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                ) {
                    Icon(Icons.Filled.AccessTime, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = draft.fixedTime.ifBlank { "07:00" },
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            } else {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    OutlinedTextField(
                        value = draft.offsetMinutes.toString(),
                        onValueChange = { raw ->
                            val digits = raw.filter { it.isDigit() }.take(3)
                            val parsed = digits.toIntOrNull()?.coerceIn(0, MinyanScheduleBuilder.MAX_OFFSET_MINUTES) ?: 0
                            onUpdate(draft.copy(offsetMinutes = parsed))
                        },
                        label = { Text(if (isHebrew) "דק׳" else "Min") },
                        singleLine = true,
                        enabled = enabled,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.width(84.dp),
                    )
                    FilterChip(
                        selected = draft.before,
                        onClick = { onUpdate(draft.copy(before = true)) },
                        enabled = enabled,
                        label = { Text(if (isHebrew) "לפני" else "Before") },
                    )
                    FilterChip(
                        selected = !draft.before,
                        onClick = { onUpdate(draft.copy(before = false)) },
                        enabled = enabled,
                        label = { Text(if (isHebrew) "אחרי" else "After") },
                    )
                    Box {
                        OutlinedButton(
                            onClick = { zmanMenuOpen = true },
                            enabled = enabled,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        ) {
                            Text(PlaceFormatter.zmanLabel(draft.zman, isHebrew))
                            Icon(Icons.Filled.ArrowDropDown, contentDescription = null)
                        }
                        DropdownMenu(
                            expanded = zmanMenuOpen,
                            onDismissRequest = { zmanMenuOpen = false },
                        ) {
                            for (zman in MinyanScheduleBuilder.ZMANIM) {
                                DropdownMenuItem(
                                    text = { Text(PlaceFormatter.zmanLabel(zman, isHebrew)) },
                                    onClick = {
                                        zmanMenuOpen = false
                                        onUpdate(draft.copy(zman = zman))
                                    },
                                )
                            }
                        }
                    }
                }
            }

            // Row 3: Days of week chips + Sun-Thu / Sun-Fri presets
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                for (dayIndex in 0..6) {
                    val on = dayIndex in draft.days
                    FilterChip(
                        selected = on,
                        onClick = {
                            val nextDays = if (on) draft.days - dayIndex else draft.days + dayIndex
                            onUpdate(draft.copy(days = nextDays))
                        },
                        enabled = enabled,
                        label = {
                            Text(
                                text = PlaceFormatter.dayShortLabel(dayIndex, isHebrew),
                                style = MaterialTheme.typography.labelSmall,
                            )
                        },
                    )
                }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(
                    onClick = { onUpdate(draft.copy(days = MinyanScheduleBuilder.DAY_PRESET_SUN_THU)) },
                    enabled = enabled,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                ) {
                    Text(if (isHebrew) "א׳–ה׳" else "Sun–Thu", style = MaterialTheme.typography.labelMedium)
                }
                TextButton(
                    onClick = { onUpdate(draft.copy(days = MinyanScheduleBuilder.DAY_PRESET_SUN_FRI)) },
                    enabled = enabled,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                ) {
                    Text(if (isHebrew) "א׳–ו׳" else "Sun–Fri", style = MaterialTheme.typography.labelMedium)
                }
            }

            // Row 4: Optional notes
            OutlinedTextField(
                value = draft.notes,
                onValueChange = { onUpdate(draft.copy(notes = it)) },
                label = { Text(if (isHebrew) "הערות (אופציונלי)" else "Notes (optional)") },
                placeholder = {
                    Text(if (isHebrew) "למשל בית מדרש, אשכנז..." else "e.g. Main shul, Ashkenaz...")
                },
                singleLine = true,
                enabled = enabled,
                modifier = Modifier.fillMaxWidth(),
            )

            if (problem != null) {
                Text(
                    text = MinyanScheduleBuilder.problemMessage(problem, isHebrew),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
    }
}
