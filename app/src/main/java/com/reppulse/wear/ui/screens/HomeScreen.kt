package com.reppulse.wear.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.Button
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
import com.reppulse.wear.R
import com.reppulse.wear.data.db.WorkoutTemplateWithExercises
import com.reppulse.wear.data.repository.WorkoutRepository
import com.reppulse.wear.service.WorkoutState
import kotlinx.coroutines.launch

@Composable
fun HomeScreen(
    repository: WorkoutRepository,
    ongoingWorkoutState: WorkoutState,
    onResumeOngoingWorkout: () -> Unit,
    onStartWorkout: (templateId: Long) -> Unit,
    onEditRoutine: (templateId: Long) -> Unit,
    onOpenHistory: () -> Unit,
    onOpenSession: (sessionId: Long) -> Unit,
    onOpenSettings: () -> Unit,
) {
    val templates by repository.observeTemplates().collectAsStateWithLifecycle(initialValue = emptyList())
    val recentSessions by repository.observeRecentSessions(limit = 3).collectAsStateWithLifecycle(initialValue = emptyList())
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        repository.ensureSeeded()
    }

    val columnState = rememberTransformingLazyColumnState()
    val transformationSpec = rememberTransformationSpec()

    ScreenScaffold(scrollState = columnState) { contentPadding ->
        TransformingLazyColumn(
            state = columnState,
            contentPadding = contentPadding,
        ) {
            item {
                ListHeader(modifier = Modifier.fillMaxWidth()) {
                    Text("RepPulse Wear")
                }
            }

            if (ongoingWorkoutState.isSessionOngoing) {
                item {
                    Button(
                        onClick = onResumeOngoingWorkout,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.secondary,
                            contentColor = MaterialTheme.colorScheme.onSecondary,
                        ),
                        transformation = SurfaceTransformation(transformationSpec),
                        modifier = Modifier
                            .fillMaxWidth()
                            .transformedHeight(this, transformationSpec),
                        icon = {
                            Icon(
                                imageVector = Icons.Rounded.PlayArrow,
                                contentDescription = "Resume workout",
                                modifier = Modifier.size(ButtonDefaults.IconSize),
                            )
                        },
                        label = { Text("Resume Active") },
                        secondaryLabel = {
                            Text("${ongoingWorkoutState.currentExerciseName} • ${ongoingWorkoutState.currentRep}/${ongoingWorkoutState.targetReps}")
                        },
                    )
                }
            } else if (templates.isNotEmpty()) {
                val quickStart = templates.first()
                item {
                    Button(
                        onClick = { onStartWorkout(quickStart.template.id) },
                        transformation = SurfaceTransformation(transformationSpec),
                        modifier = Modifier
                            .fillMaxWidth()
                            .transformedHeight(this, transformationSpec),
                        icon = {
                            Icon(
                                imageVector = Icons.Rounded.PlayArrow,
                                contentDescription = "Quick start",
                                modifier = Modifier.size(ButtonDefaults.IconSize),
                            )
                        },
                        label = { Text("Quick Start") },
                        secondaryLabel = { Text(quickStart.template.name) },
                    )
                }
            }

            item {
                ListHeader(modifier = Modifier.fillMaxWidth()) {
                    Text("Routines")
                }
            }

            items(
                items = templates,
                key = { it.template.id },
            ) { item: WorkoutTemplateWithExercises ->
                TitleCard(
                    onClick = { onStartWorkout(item.template.id) },
                    title = { Text(item.template.name) },
                    subtitle = { Text(item.repSummaryPreview()) },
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
                            onClick = { onStartWorkout(item.template.id) },
                            modifier = Modifier.weight(1f),
                            label = { Text("Start") },
                        )
                        FilledTonalButton(
                            onClick = { onEditRoutine(item.template.id) },
                            label = {
                                Row {
                                    Icon(
                                        imageVector = Icons.Rounded.Edit,
                                        contentDescription = "Edit ${item.template.name}",
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Edit")
                                }
                            },
                        )
                    }
                }
            }

            item {
                FilledTonalButton(
                    onClick = {
                        scope.launch {
                            val newId = repository.createEmptyRoutine(
                                name = "Routine ${templates.size + 1}"
                            )
                            onEditRoutine(newId)
                        }
                    },
                    transformation = SurfaceTransformation(transformationSpec),
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, transformationSpec),
                    icon = {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = null,
                            modifier = Modifier.size(ButtonDefaults.IconSize),
                        )
                    },
                    label = { Text("New Routine") },
                )
            }

            if (recentSessions.isNotEmpty()) {
                item {
                    ListHeader(modifier = Modifier.fillMaxWidth()) {
                        Text("Recent Workouts")
                    }
                }
                items(
                    items = recentSessions,
                    key = { "session_${it.session.id}" },
                ) { log ->
                    TitleCard(
                        onClick = { onOpenSession(log.session.id) },
                        title = { Text(log.session.templateName) },
                        subtitle = {
                            Text(
                                "${log.session.totalRepsCompleted} reps • ${log.durationSeconds / 60}m ${log.durationSeconds % 60}s",
                                color = MaterialTheme.colorScheme.secondary,
                            )
                        },
                        transformation = SurfaceTransformation(transformationSpec),
                        modifier = Modifier
                            .fillMaxWidth()
                            .transformedHeight(this, transformationSpec),
                    )
                }
            }

            item {
                FilledTonalButton(
                    onClick = onOpenHistory,
                    transformation = SurfaceTransformation(transformationSpec),
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, transformationSpec),
                    icon = {
                        Icon(
                            painter = painterResource(R.drawable.ic_history),
                            contentDescription = null,
                            modifier = Modifier.size(ButtonDefaults.IconSize),
                        )
                    },
                    label = { Text("Workout History") },
                )
            }

            item {
                FilledTonalButton(
                    onClick = onOpenSettings,
                    transformation = SurfaceTransformation(transformationSpec),
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, transformationSpec),
                    icon = {
                        Icon(
                            imageVector = Icons.Rounded.Settings,
                            contentDescription = null,
                            modifier = Modifier.size(ButtonDefaults.IconSize),
                        )
                    },
                    label = { Text("Settings") },
                )
            }
        }
    }
}
