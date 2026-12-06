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
import com.reppulse.wear.data.db.WorkoutSessionWithLogs
import com.reppulse.wear.data.repository.WorkoutRepository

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

    val columnState = rememberTransformingLazyColumnState()
    val transformationSpec = rememberTransformationSpec()

    ScreenScaffold(scrollState = columnState) { contentPadding ->
        TransformingLazyColumn(
            state = columnState,
            contentPadding = contentPadding,
        ) {
            val loaded = sessionWithLogs
            if (loaded == null) {
                item {
                    ListHeader(modifier = Modifier.fillMaxWidth()) {
                        Text("Saving Summary...")
                    }
                }
            } else {
                val mins = loaded.durationSeconds / 60L
                val secs = loaded.durationSeconds % 60L

                item {
                    ListHeader(modifier = Modifier.fillMaxWidth()) {
                        Text("Workout Complete")
                    }
                }

                item {
                    TitleCard(
                        onClick = {},
                        enabled = false,
                        title = { Text(loaded.session.templateName) },
                        subtitle = {
                            Text(
                                "${loaded.session.totalRepsCompleted} total reps • ${mins}m ${secs}s",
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
                    items = loaded.loggedSets,
                    key = { it.id },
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
