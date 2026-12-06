package dev.yidy.mikva.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.yidy.mikva.data.format.PlaceFormatter
import dev.yidy.mikva.data.hours.WeeklyHoursDraft
import dev.yidy.mikva.data.model.Place
import dev.yidy.mikva.data.submit.MinyanDraft
import dev.yidy.mikva.data.submit.MinyanScheduleBuilder

data class UpdateHoursUiState(
    val place: Place,
    val draft: WeeklyHoursDraft,
    val note: String = "",
    val submitting: Boolean = false,
    val errorMessage: String? = null,
    val submittedSuccessfully: Boolean = false,
)

data class UpdateMinyanimUiState(
    val place: Place,
    val drafts: List<MinyanDraft>,
    val note: String = "",
    val submitting: Boolean = false,
    val errorMessage: String? = null,
    val submittedSuccessfully: Boolean = false,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UpdateHoursScreen(
    uiState: UpdateHoursUiState,
    isHebrew: Boolean,
    onBack: () -> Unit,
    onDraftChange: (WeeklyHoursDraft) -> Unit,
    onNoteChange: (String) -> Unit,
    onSubmit: () -> Unit,
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = if (isHebrew) "עדכון שעות פעילות" else "Update hours",
                        fontWeight = FontWeight.Bold,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack, enabled = !uiState.submitting) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = if (isHebrew) "חזרה" else "Back",
                        )
                    }
                },
            )
        }
    ) { innerPadding ->
        if (uiState.submittedSuccessfully) {
            SuggestionSuccessContent(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                isHebrew = isHebrew,
                onDone = onBack,
            )
            return@Scaffold
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            PlaceContextHeader(place = uiState.place, isHebrew = isHebrew)

            val existingRaw = PlaceFormatter.formatHours(uiState.place.hoursOfOperation, isHebrew)
            if (!existingRaw.isNullOrBlank()) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = if (isHebrew) "שעות קיימות במערכת" else "Currently listed hours",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                        )
                        Text(
                            text = existingRaw,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                        )
                    }
                }
            }

            HoursEditor(
                value = uiState.draft,
                enabled = !uiState.submitting,
                isHebrew = isHebrew,
                onChange = onDraftChange,
            )

            OutlinedTextField(
                value = uiState.note,
                onValueChange = { onNoteChange(it.take(300)) },
                label = { Text(if (isHebrew) "הערה למנהל (אופציונלי)" else "Note for admin (optional)") },
                placeholder = {
                    Text(if (isHebrew) "למשל שעות קיץ / חורף..." else "e.g. Summer hours, phone confirmed...")
                },
                enabled = !uiState.submitting,
                minLines = 2,
                modifier = Modifier.fillMaxWidth(),
            )

            if (!uiState.errorMessage.isNullOrBlank()) {
                ErrorBanner(uiState.errorMessage)
            }

            Button(
                onClick = onSubmit,
                enabled = !uiState.submitting,
                modifier = Modifier.fillMaxWidth(),
            ) {
                if (uiState.submitting) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary,
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(if (isHebrew) "שולח..." else "Submitting...")
                } else {
                    Text(if (isHebrew) "שליחת עדכון שעות" else "Submit hours")
                }
            }

            Spacer(Modifier.height(16.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UpdateMinyanimScreen(
    uiState: UpdateMinyanimUiState,
    isHebrew: Boolean,
    onBack: () -> Unit,
    onDraftsChange: (List<MinyanDraft>) -> Unit,
    onNoteChange: (String) -> Unit,
    onSubmit: () -> Unit,
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = if (isHebrew) "עדכון זמני מניינים" else "Update minyan times",
                        fontWeight = FontWeight.Bold,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack, enabled = !uiState.submitting) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = if (isHebrew) "חזרה" else "Back",
                        )
                    }
                },
            )
        }
    ) { innerPadding ->
        if (uiState.submittedSuccessfully) {
            SuggestionSuccessContent(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                isHebrew = isHebrew,
                onDone = onBack,
            )
            return@Scaffold
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            PlaceContextHeader(place = uiState.place, isHebrew = isHebrew)

            MinyanEditor(
                value = uiState.drafts,
                enabled = !uiState.submitting,
                isHebrew = isHebrew,
                onChange = onDraftsChange,
            )

            OutlinedTextField(
                value = uiState.note,
                onValueChange = { onNoteChange(it.take(MinyanScheduleBuilder.MAX_NOTE_LENGTH)) },
                label = { Text(if (isHebrew) "הערה למנהל (אופציונלי)" else "Note for admin (optional)") },
                placeholder = {
                    Text(if (isHebrew) "למשל עודכן מלוח המודעות בבית הכנסת" else "e.g. Updated from the shul bulletin board")
                },
                enabled = !uiState.submitting,
                minLines = 2,
                modifier = Modifier.fillMaxWidth(),
            )

            if (!uiState.errorMessage.isNullOrBlank()) {
                ErrorBanner(uiState.errorMessage)
            }

            Button(
                onClick = onSubmit,
                enabled = !uiState.submitting,
                modifier = Modifier.fillMaxWidth(),
            ) {
                if (uiState.submitting) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary,
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(if (isHebrew) "שולח..." else "Submitting...")
                } else {
                    Text(if (isHebrew) "שליחת זמני מניינים" else "Submit minyan times")
                }
            }

            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun PlaceContextHeader(place: Place, isHebrew: Boolean) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = place.displayName(isHebrew).ifBlank { place.address.orEmpty() },
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
        )
        place.address?.takeIf { it.isNotBlank() }?.let { addr ->
            Text(
                text = addr,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun ErrorBanner(message: String) {
    Surface(
        color = MaterialTheme.colorScheme.errorContainer,
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onErrorContainer,
            modifier = Modifier.padding(14.dp),
        )
    }
}

@Composable
private fun SuggestionSuccessContent(
    modifier: Modifier,
    isHebrew: Boolean,
    onDone: () -> Unit,
) {
    Box(
        modifier = modifier.padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Icon(
                    imageVector = Icons.Filled.CheckCircle,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(56.dp),
                )
                Text(
                    text = if (isHebrew) {
                        "תודה! מנהל יבדוק את זה."
                    } else {
                        "Thanks! An admin will check it."
                    },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(Modifier.height(4.dp))
                Button(
                    onClick = onDone,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(if (isHebrew) "סיום" else "Done")
                }
            }
        }
    }
}
