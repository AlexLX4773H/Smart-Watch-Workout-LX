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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.CircularProgressIndicator
import androidx.wear.compose.material3.FilledTonalButton
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ProgressIndicatorDefaults
import androidx.wear.compose.material3.Text
import com.reppulse.wear.AppContainer
import com.reppulse.wear.data.db.ExerciseBlock
import com.reppulse.wear.data.preferences.UserSettings
import com.reppulse.wear.feedback.FeedbackEvent
import com.reppulse.wear.sensor.CalibrationProgress
import com.reppulse.wear.sensor.CalibrationRecorder
import com.reppulse.wear.sensor.CalibrationResult
import kotlinx.coroutines.launch

@Composable
fun CalibrationScreen(
    exerciseBlockId: Long,
    container: AppContainer,
    onDone: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val settings by container.settingsRepository.settings.collectAsStateWithLifecycle(initialValue = UserSettings())

    var block by remember { mutableStateOf<ExerciseBlock?>(null) }
    var isRecording by remember { mutableStateOf(false) }
    var attemptNonce by remember { mutableIntStateOf(0) }
    var progress by remember { mutableStateOf<CalibrationProgress?>(null) }
    var finalResult by remember { mutableStateOf<CalibrationResult?>(null) }

    LaunchedEffect(exerciseBlockId) {
        block = container.workoutRepository.getExerciseBlock(exerciseBlockId)
    }

    LaunchedEffect(isRecording, attemptNonce, block) {
        val currentBlock = block ?: return@LaunchedEffect
        if (!isRecording) return@LaunchedEffect

        val recorder = CalibrationRecorder(currentBlock.motionProfile, targetCalibrationReps = 3)
        finalResult = null
        progress = CalibrationProgress(sampleCount = 0, detectedReps = 0, liveSignal = 0f, isComplete = false)

        var lastRepBeep = 0
        container.sensorSource(settings).sampleFlow().collect { sample ->
            val p = recorder.addSample(sample)
            progress = p
            if (p.detectedReps > lastRepBeep) {
                lastRepBeep = p.detectedReps
                container.feedbackCoordinator.emit(
                    FeedbackEvent.RepCounted(currentRep = p.detectedReps, targetReps = 3)
                )
            }
            if (p.isComplete && p.result != null) {
                finalResult = p.result
                container.feedbackCoordinator.emit(FeedbackEvent.SetCompleted(setNumber = 1, restSeconds = 0))
                isRecording = false
                return@collect
            }
        }
    }

    val currentBlock = block
    if (currentBlock == null) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background),
            contentAlignment = Alignment.Center,
        ) {
            Text("Loading exercise...")
        }
        return
    }

    val detectedReps = progress?.detectedReps ?: 0
    val ringFraction = if (finalResult != null) 1f else (detectedReps.toFloat() / 3f).coerceIn(0f, 1f)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentAlignment = Alignment.Center,
    ) {
        CircularProgressIndicator(
            progress = { ringFraction },
            modifier = Modifier
                .fillMaxSize()
                .padding(6.dp),
            colors = ProgressIndicatorDefaults.colors(
                indicatorColor = MaterialTheme.colorScheme.secondary,
                trackColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            ),
            strokeWidth = 6.dp,
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 24.dp, vertical = 22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Text(
                text = currentBlock.name,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
            )

            Spacer(modifier = Modifier.height(6.dp))

            val result = finalResult
            when {
                result != null -> {
                    Text(
                        text = "Calibrated!",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Axis: ${result.dominantAxis.label} • Thr: ${"%.1f".format(result.upperThreshold)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                    Text(
                        text = "Min rep: ${result.minRepDurationMs}ms",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilledTonalButton(
                            onClick = {
                                attemptNonce += 1
                                isRecording = true
                            },
                            label = { Text("Retry") },
                        )
                        Button(
                            onClick = {
                                scope.launch {
                                    container.workoutRepository.saveExerciseCalibration(
                                        exerciseBlockId = currentBlock.id,
                                        threshold = result.upperThreshold,
                                        minRepMs = result.minRepDurationMs,
                                        dominantAxis = result.dominantAxis.index,
                                    )
                                    onDone()
                                }
                            },
                            icon = {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = null,
                                    modifier = Modifier.size(ButtonDefaults.IconSize),
                                )
                            },
                            label = { Text("Save") },
                        )
                    }
                }

                isRecording -> {
                    Text(
                        text = "$detectedReps / 3",
                        fontSize = 36.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.secondary,
                    )
                    Text(
                        text = "Perform 3 normal reps",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    val liveSignal = progress?.liveSignal ?: 0f
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainer)
                            .padding(horizontal = 8.dp, vertical = 2.dp),
                    ) {
                        Text(
                            text = "Signal ${"%.2f".format(liveSignal)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    FilledTonalButton(
                        onClick = { isRecording = false },
                        label = { Text("Cancel") },
                    )
                }

                else -> {
                    Text(
                        text = "Tap Start, then perform 3 clean reps.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Button(
                        onClick = {
                            attemptNonce += 1
                            isRecording = true
                        },
                        modifier = Modifier.fillMaxWidth(),
                        icon = {
                            Icon(
                                imageVector = Icons.Rounded.PlayArrow,
                                contentDescription = null,
                                modifier = Modifier.size(ButtonDefaults.IconSize),
                            )
                        },
                        label = { Text("Start 3-Rep Calib") },
                    )
                    if (currentBlock.customThreshold != null) {
                        Spacer(modifier = Modifier.height(6.dp))
                        FilledTonalButton(
                            onClick = {
                                scope.launch {
                                    container.workoutRepository.resetExerciseCalibration(currentBlock.id)
                                    onDone()
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                            icon = {
                                Icon(
                                    imageVector = Icons.Rounded.Refresh,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                            },
                            label = { Text("Reset Default") },
                        )
                    }
                }
            }
        }
    }
}
