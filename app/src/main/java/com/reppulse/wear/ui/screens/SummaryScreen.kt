package com.reppulse.wear.ui.screens

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.TitleCard
import androidx.wear.compose.material3.lazy.rememberTransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight
import androidx.wear.tooling.preview.devices.WearDevices
import com.reppulse.wear.data.db.LoggedSet
import com.reppulse.wear.data.db.WorkoutSession
import com.reppulse.wear.data.db.WorkoutSessionWithLogs
import com.reppulse.wear.data.repository.WorkoutRepository
import com.reppulse.wear.ui.theme.RepPulseTheme

@Composable
fun SummaryScreen(
    sessionId: Long,
    repository: WorkoutRepository,
    onDone: () -> Unit,
) {
    var sessionWithLogs by remember { mutableStateOf<WorkoutSessionWithLogs?>(null) }

    LaunchedEffect(sessionId) {
        sessionWithLogs = repository.getSession(sessionId)
    }

    SummaryContent(
        sessionWithLogs = sessionWithLogs,
        onDone = onDone,
    )
}

@Composable
fun SummaryContent(
    sessionWithLogs: WorkoutSessionWithLogs?,
    onDone: () -> Unit,
) {
    val columnState = rememberTransformingLazyColumnState()
    val transformationSpec = rememberTransformationSpec()

    ScreenScaffold(scrollState = columnState) { contentPadding ->
        TransformingLazyColumn(
            state = columnState,
            contentPadding = contentPadding,
        ) {
            if (sessionWithLogs == null) {
                item {
                    ListHeader(modifier = Modifier.fillMaxWidth()) {
                        Text("Saving Summary...")
                    }
                }
            } else {
                val mins = sessionWithLogs.durationSeconds / 60L
                val secs = sessionWithLogs.durationSeconds % 60L

                item {
                    ListHeader(modifier = Modifier.fillMaxWidth()) {
                        Text("Workout Complete")
                    }
                }

                item {
                    TitleCard(
                        onClick = {},
                        enabled = false,
                        title = { Text(sessionWithLogs.session.templateName) },
                        subtitle = {
                            Text(
                                "${sessionWithLogs.session.totalRepsCompleted} total reps • ${mins}m ${secs}s",
                                color = MaterialTheme.colorScheme.primary,
                            )
                        },
                        transformation = SurfaceTransformation(transformationSpec),
                        modifier = Modifier
                            .fillMaxWidth()
                            .transformedHeight(this, transformationSpec),
                    )
                }

                items(
                    items = sessionWithLogs.loggedSets,
                    key = { "${it.id}_${it.exerciseName}_${it.setNumber}" },
                ) { log ->
                    TitleCard(
                        onClick = {},
                        enabled = false,
                        title = { Text("${log.exerciseName} • Set ${log.setNumber}") },
                        subtitle = {
                            Text(
                                "${log.actualReps} / ${log.targetReps} reps (${log.durationSeconds}s)",
                                color = MaterialTheme.colorScheme.secondary,
                            )
                        },
                        transformation = SurfaceTransformation(transformationSpec),
                        modifier = Modifier
                            .fillMaxWidth()
                            .transformedHeight(this, transformationSpec),
                    )
                }

                item {
                    Button(
                        onClick = onDone,
                        transformation = SurfaceTransformation(transformationSpec),
                        modifier = Modifier
                            .fillMaxWidth()
                            .transformedHeight(this, transformationSpec),
                        icon = {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = null,
                                modifier = Modifier.size(ButtonDefaults.IconSize),
                            )
                        },
                        label = { Text("Done") },
                    )
                }
            }
        }
    }
}

@Preview(device = WearDevices.LARGE_ROUND, showSystemUi = true)
@Composable
private fun SummaryPreview() {
    RepPulseTheme {
        SummaryContent(
            sessionWithLogs = WorkoutSessionWithLogs(
                session = WorkoutSession(
                    id = 1L,
                    templateName = "Upper Body Pyramid",
                    startedAt = 1_000L,
                    endedAt = 601_000L,
                    totalRepsCompleted = 45,
                ),
                loggedSets = listOf(
                    LoggedSet(1L, 1L, "Push-ups", 1, 15, 15, 32),
                    LoggedSet(2L, 1L, "Push-ups", 2, 12, 12, 28),
                    LoggedSet(3L, 1L, "Push-ups", 3, 10, 10, 24),
                    LoggedSet(4L, 1L, "Push-ups", 4, 8, 8, 20),
                ),
            ),
            onDone = {},
        )
    }
}
