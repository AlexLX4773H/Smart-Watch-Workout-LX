package com.reppulse.wear.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.FitnessCenter
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.AlertDialog
import androidx.wear.compose.material3.AlertDialogDefaults
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.FilledTonalButton
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.TitleCard
import androidx.wear.compose.material3.lazy.rememberTransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight
import com.reppulse.wear.data.db.WorkoutSessionWithLogs
import com.reppulse.wear.data.repository.WorkoutRepository
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date

@Composable
fun HistoryScreen(
    repository: WorkoutRepository,
    onOpenSession: (sessionId: Long) -> Unit,
) {
    val sessions by repository.observeAllSessions().collectAsStateWithLifecycle(initialValue = emptyList())
    val scope = rememberCoroutineScope()
    var showClearConfirm by remember { mutableStateOf(false) }

    val columnState = rememberTransformingLazyColumnState()
    val transformationSpec = rememberTransformationSpec()
    val dateFormatter = remember { DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT) }

    ScreenScaffold(scrollState = columnState) { contentPadding ->
        TransformingLazyColumn(
            state = columnState,
            contentPadding = contentPadding,
        ) {
            item {
                ListHeader(modifier = Modifier.fillMaxWidth()) {
                    Text("Workout History")
                }
            }

            if (sessions.isEmpty()) {
                item {
                    TitleCard(
                        onClick = {},
                        enabled = false,
                        title = { Text("No workouts logged yet") },
                        subtitle = { Text("Complete a routine to track sets and reps here.") },
                        transformation = SurfaceTransformation(transformationSpec),
                        modifier = Modifier
                            .fillMaxWidth()
                            .transformedHeight(this, transformationSpec),
                    )
                }
            } else {
                items(
                    items = sessions,
                    key = { it.session.id },
                ) { item: WorkoutSessionWithLogs ->
                    val mins = item.durationSeconds / 60L
                    val secs = item.durationSeconds % 60L
                    val whenLabel = dateFormatter.format(Date(item.session.endedAt))

                    TitleCard(
                        onClick = { onOpenSession(item.session.id) },
                        title = { Text(item.session.templateName) },
                        time = { Text(whenLabel) },
                        subtitle = {
                            Text(
                                "${item.session.totalRepsCompleted} reps • ${item.loggedSets.size} sets • ${mins}m ${secs}s",
                                color = MaterialTheme.colorScheme.primary,
                            )
                        },
                        transformation = SurfaceTransformation(transformationSpec),
                        modifier = Modifier
                            .fillMaxWidth()
                            .transformedHeight(this, transformationSpec),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            FilledTonalButton(
                                onClick = { onOpenSession(item.session.id) },
                                modifier = Modifier.weight(1f),
                                icon = {
                                    Icon(
                                        imageVector = Icons.Rounded.FitnessCenter,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                    )
                                },
                                label = { Text("Details") },
                            )
                            FilledTonalButton(
                                onClick = {
                                    scope.launch { repository.deleteSession(item.session.id) }
                                },
                                colors = ButtonDefaults.filledTonalButtonColors(
                                    contentColor = MaterialTheme.colorScheme.error,
                                ),
                                label = {
                                    Icon(
                                        imageVector = Icons.Rounded.Delete,
                                        contentDescription = "Delete session",
                                        modifier = Modifier.size(16.dp),
                                    )
                                },
                            )
                        }
                    }
                }

                item {
                    FilledTonalButton(
                        onClick = { showClearConfirm = true },
                        colors = ButtonDefaults.filledTonalButtonColors(
                            contentColor = MaterialTheme.colorScheme.error,
                        ),
                        transformation = SurfaceTransformation(transformationSpec),
                        modifier = Modifier
                            .fillMaxWidth()
                            .transformedHeight(this, transformationSpec),
                        icon = {
                            Icon(
                                imageVector = Icons.Rounded.DeleteSweep,
                                contentDescription = null,
                                modifier = Modifier.size(ButtonDefaults.IconSize),
                            )
                        },
                        label = { Text("Clear History") },
                    )
                }
            }
        }
    }

    AlertDialog(
        visible = showClearConfirm,
        onDismissRequest = { showClearConfirm = false },
        title = { Text("Clear History?") },
        text = { Text("Delete all ${sessions.size} saved workout logs?") },
        confirmButton = {
            AlertDialogDefaults.ConfirmButton(
                onClick = {
                    scope.launch {
                        repository.clearHistory()
                        showClearConfirm = false
                    }
                },
            )
        },
        dismissButton = {
            AlertDialogDefaults.DismissButton(
                onClick = { showClearConfirm = false },
            )
        },
    )
}
