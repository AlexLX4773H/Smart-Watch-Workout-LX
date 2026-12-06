package com.reppulse.wear.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.wear.compose.material3.AlertDialog
import androidx.wear.compose.material3.AlertDialogDefaults
import androidx.wear.compose.material3.CircularProgressIndicator
import androidx.wear.compose.material3.FilledIconButton
import androidx.wear.compose.material3.FilledTonalButton
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.IconButtonDefaults
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ProgressIndicatorDefaults
import androidx.wear.compose.material3.Text
import androidx.wear.tooling.preview.devices.WearDevices
import com.reppulse.wear.AppContainer
import com.reppulse.wear.R
import com.reppulse.wear.data.preferences.UserSettings
import com.reppulse.wear.sensor.RepDetectionUpdate
import com.reppulse.wear.sensor.RepPhase
import com.reppulse.wear.service.WorkoutForegroundService
import com.reppulse.wear.service.WorkoutPhase
import com.reppulse.wear.service.WorkoutState
import com.reppulse.wear.ui.theme.RepPulseTheme

@Composable
fun ActiveWorkoutScreen(
    templateId: Long,
    container: AppContainer,
    onWorkoutFinished: (sessionId: Long) -> Unit,
    onExitCancelled: () -> Unit,
) {
    val context = LocalContext.current
    val engine = container.workoutEngine
    val state by engine.state.collectAsStateWithLifecycle()
    val settings by container.settingsRepository.settings.collectAsStateWithLifecycle(initialValue = UserSettings())
    val debugTelemetry by engine.debugTelemetry.collectAsStateWithLifecycle()
    var showEndConfirm by remember { mutableStateOf(false) }

    LaunchedEffect(templateId) {
        val current = engine.state.value
        if (!current.isSessionOngoing || (templateId > 0L && current.templateId != templateId)) {
            val template = container.workoutRepository.getTemplate(templateId)
            if (template != null && template.totalSets > 0) {
                engine.startWorkout(template)
                WorkoutForegroundService.start(context)
            } else {
                onExitCancelled()
            }
        }
    }

    LaunchedEffect(state.phase, state.savedSessionId) {
        if (state.phase == WorkoutPhase.WORKOUT_COMPLETE) {
            val sessionId = state.savedSessionId
            if (sessionId != null) {
                WorkoutForegroundService.stop(context)
                engine.resetToIdle()
                onWorkoutFinished(sessionId)
            }
        }
    }

    if (state.phase == WorkoutPhase.RESTING || state.phase == WorkoutPhase.WAITING_TO_START_SET) {
        RestTimerScreen(
            state = state,
            onAdjustRest = { engine.adjustRestSeconds(it) },
            onSkipRest = { engine.skipRest() },
            onBeginNextSet = { engine.beginNextSet() },
        )
        return
    }

    ActiveWorkoutContent(
        state = state,
        showDebugOverlay = settings.sensorDebugOverlay,
        debugTelemetry = if (settings.sensorDebugOverlay) debugTelemetry else null,
        onManualAdjustRep = { engine.manualAdjustRep(it) },
        onTogglePause = {
            if (state.phase == WorkoutPhase.PAUSED) {
                engine.resumeWorkout()
            } else {
                engine.pauseWorkout()
            }
        },
        onEndSetEarly = { engine.endSetEarly() },
        onRequestFinish = { showEndConfirm = true },
    )

    AlertDialog(
        visible = showEndConfirm,
        onDismissRequest = { showEndConfirm = false },
        title = { Text("End Workout?") },
        text = { Text("Save completed sets and finish now?") },
        confirmButton = {
            AlertDialogDefaults.ConfirmButton(
                onClick = {
                    showEndConfirm = false
                    engine.finishWorkoutNow()
                },
            )
        },
        dismissButton = {
            AlertDialogDefaults.DismissButton(
                onClick = { showEndConfirm = false },
            )
        },
    )
}

@Composable
fun ActiveWorkoutContent(
    state: WorkoutState,
    showDebugOverlay: Boolean,
    debugTelemetry: RepDetectionUpdate? = null,
    onManualAdjustRep: (Int) -> Unit,
    onTogglePause: () -> Unit,
    onEndSetEarly: () -> Unit,
    onRequestFinish: () -> Unit,
) {
    val target = state.targetReps.coerceAtLeast(1)
    val progressFraction = (state.currentRep.toFloat() / target.toFloat()).coerceIn(0f, 1f)
    val isPaused = state.phase == WorkoutPhase.PAUSED

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentAlignment = Alignment.Center,
    ) {
        CircularProgressIndicator(
            progress = { progressFraction },
            modifier = Modifier
                .fillMaxSize()
                .padding(6.dp),
            colors = ProgressIndicatorDefaults.colors(
                indicatorColor = if (isPaused) {
                    MaterialTheme.colorScheme.tertiary
                } else {
                    MaterialTheme.colorScheme.primary
                },
                trackColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            ),
            strokeWidth = 6.dp,
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 20.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(
                            when {
                                isPaused -> MaterialTheme.colorScheme.tertiary
                                state.isMotionActive -> MaterialTheme.colorScheme.primary
                                else -> MaterialTheme.colorScheme.surfaceContainerHigh
                            }
                        ),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "Set ${state.currentSetNumber}/${state.totalSetsInExercise}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.secondary,
                )
            }

            Text(
                text = state.currentExerciseName.ifBlank { "Starting..." },
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
            )

            if (showDebugOverlay) {
                val dbg = debugTelemetry
                val debugText = if (dbg != null) {
                    val reason = dbg.rejectedReason?.let { " [$it]" } ?: ""
                    "sig=${"%.2f".format(dbg.signal)} thr=${"%.1f".format(dbg.upperThreshold)} ${dbg.phase.name.take(4)}$reason"
                } else {
                    "IMU awaiting signal..."
                }
                Box(
                    modifier = Modifier
                        .padding(top = 2.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainer)
                        .padding(horizontal = 6.dp, vertical = 1.dp),
                ) {
                    Text(
                        text = debugText,
                        style = TextStyle(fontSize = 9.sp, fontFeatureSettings = "tnum"),
                        color = MaterialTheme.colorScheme.secondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            Spacer(modifier = Modifier.height(2.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FilledIconButton(
                    onClick = { onManualAdjustRep(-1) },
                    enabled = state.currentRep > 0,
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                    ),
                    modifier = Modifier.size(34.dp),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_remove),
                        contentDescription = "Decrease rep",
                        modifier = Modifier.size(18.dp),
                    )
                }

                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        text = state.currentRep.toString(),
                        style = TextStyle(
                            fontSize = 48.sp,
                            fontWeight = FontWeight.ExtraBold,
                            fontFeatureSettings = "tnum",
                        ),
                        color = if (isPaused) {
                            MaterialTheme.colorScheme.tertiary
                        } else {
                            MaterialTheme.colorScheme.primary
                        },
                    )
                    Text(
                        text = "/${state.targetReps}",
                        style = TextStyle(
                            fontSize = 18.sp,
                            fontWeight = FontWeight.SemiBold,
                            fontFeatureSettings = "tnum",
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 8.dp, start = 2.dp),
                    )
                }

                FilledIconButton(
                    onClick = { onManualAdjustRep(+1) },
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                    ),
                    modifier = Modifier.size(34.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = "Add rep",
                        modifier = Modifier.size(18.dp),
                    )
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FilledIconButton(
                    onClick = onTogglePause,
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                    ),
                    modifier = Modifier.size(38.dp),
                ) {
                    if (isPaused) {
                        Icon(
                            imageVector = Icons.Rounded.PlayArrow,
                            contentDescription = "Resume",
                            modifier = Modifier.size(20.dp),
                        )
                    } else {
                        Icon(
                            painter = painterResource(R.drawable.ic_pause),
                            contentDescription = "Pause",
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }

                FilledTonalButton(
                    onClick = onEndSetEarly,
                    label = { Text("End Set") },
                )

                FilledIconButton(
                    onClick = onRequestFinish,
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        contentColor = MaterialTheme.colorScheme.error,
                    ),
                    modifier = Modifier.size(38.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Finish workout",
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
    }
}

@Preview(device = WearDevices.SMALL_ROUND, showSystemUi = true)
@Preview(device = WearDevices.LARGE_ROUND, showSystemUi = true)
@Composable
private fun ActiveWorkoutPreview() {
    RepPulseTheme {
        ActiveWorkoutContent(
            state = WorkoutState(
                phase = WorkoutPhase.ACTIVE_SET,
                currentExerciseName = "Push-ups",
                currentSetNumber = 1,
                totalSetsInExercise = 4,
                currentRep = 9,
                targetReps = 15,
                isMotionActive = true,
            ),
            showDebugOverlay = true,
            debugTelemetry = RepDetectionUpdate(
                signal = 2.84f,
                phase = RepPhase.IN_REP_ASCENT,
                repCount = 9,
                repJustCounted = false,
                currentPeak = 3.1f,
                upperThreshold = 2.4f,
                lowerThreshold = 0.85f,
            ),
            onManualAdjustRep = {},
            onTogglePause = {},
            onEndSetEarly = {},
            onRequestFinish = {},
        )
    }
}
