package com.reppulse.wear.ui.screens

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.FilledTonalButton
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.Slider
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.SwitchButton
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.lazy.rememberTransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight
import com.reppulse.wear.BuildConfig
import com.reppulse.wear.data.preferences.UserSettings
import com.reppulse.wear.data.preferences.UserSettingsRepository
import com.reppulse.wear.feedback.FeedbackCoordinator
import com.reppulse.wear.sensor.SensitivityLevel
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@Composable
fun SettingsScreen(
    settingsRepository: UserSettingsRepository,
    feedbackCoordinator: FeedbackCoordinator,
) {
    val settings by settingsRepository.settings.collectAsStateWithLifecycle(initialValue = UserSettings())
    val scope = rememberCoroutineScope()

    val columnState = rememberTransformingLazyColumnState()
    val transformationSpec = rememberTransformationSpec()

    ScreenScaffold(scrollState = columnState) { contentPadding ->
        TransformingLazyColumn(
            state = columnState,
            contentPadding = contentPadding,
        ) {
            item {
                ListHeader(modifier = Modifier.fillMaxWidth()) {
                    Text("Settings")
                }
            }

            item {
                SwitchButton(
                    checked = settings.hapticsEnabled,
                    onCheckedChange = { scope.launch { settingsRepository.setHapticsEnabled(it) } },
                    transformation = SurfaceTransformation(transformationSpec),
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, transformationSpec),
                    label = { Text("Haptics") },
                    secondaryLabel = { Text("Wrist vibration cues") },
                )
            }

            item {
                SwitchButton(
                    checked = settings.speakerTonesEnabled,
                    onCheckedChange = { scope.launch { settingsRepository.setSpeakerTonesEnabled(it) } },
                    transformation = SurfaceTransformation(transformationSpec),
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, transformationSpec),
                    label = { Text("Speaker Chimes") },
                    secondaryLabel = { Text("Low-latency audio pips") },
                )
            }

            item {
                SwitchButton(
                    checked = settings.ttsEnabled,
                    onCheckedChange = { scope.launch { settingsRepository.setTtsEnabled(it) } },
                    transformation = SurfaceTransformation(transformationSpec),
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, transformationSpec),
                    label = { Text("Voice Callouts") },
                    secondaryLabel = { Text("Halfway, rest & final 3") },
                )
            }

            item {
                SwitchButton(
                    checked = settings.countEveryRepTts,
                    enabled = settings.ttsEnabled,
                    onCheckedChange = { scope.launch { settingsRepository.setCountEveryRepTts(it) } },
                    transformation = SurfaceTransformation(transformationSpec),
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, transformationSpec),
                    label = { Text("Speak Every Rep") },
                    secondaryLabel = { Text("TTS announces 1, 2, 3...") },
                )
            }

            item {
                ListHeader(modifier = Modifier.fillMaxWidth()) {
                    Text("Speaker Volume (${(settings.speakerVolume * 100).roundToInt()}%)")
                }
            }

            item {
                Slider(
                    value = settings.speakerVolume,
                    onValueChange = { vol ->
                        scope.launch { settingsRepository.setSpeakerVolume(vol) }
                    },
                    steps = 7,
                    valueRange = 0.2f..1.0f,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            item {
                FilledTonalButton(
                    onClick = { feedbackCoordinator.testHaptic() },
                    transformation = SurfaceTransformation(transformationSpec),
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, transformationSpec),
                    icon = {
                        Icon(
                            imageVector = Icons.Rounded.Vibration,
                            contentDescription = null,
                            modifier = Modifier.size(ButtonDefaults.IconSize),
                        )
                    },
                    label = { Text("Test Haptic") },
                )
            }

            item {
                FilledTonalButton(
                    onClick = { feedbackCoordinator.testSpeaker() },
                    transformation = SurfaceTransformation(transformationSpec),
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, transformationSpec),
                    icon = {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.VolumeUp,
                            contentDescription = null,
                            modifier = Modifier.size(ButtonDefaults.IconSize),
                        )
                    },
                    label = { Text("Test Speaker") },
                )
            }

            item {
                ListHeader(modifier = Modifier.fillMaxWidth()) {
                    Text("Workout & Sensors")
                }
            }

            item {
                FilledTonalButton(
                    onClick = {
                        val entries = SensitivityLevel.entries
                        val next = entries[(entries.indexOf(settings.sensitivity) + 1) % entries.size]
                        scope.launch { settingsRepository.setSensitivity(next) }
                    },
                    transformation = SurfaceTransformation(transformationSpec),
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, transformationSpec),
                    icon = {
                        Icon(
                            imageVector = Icons.Rounded.GraphicEq,
                            contentDescription = null,
                            modifier = Modifier.size(ButtonDefaults.IconSize),
                        )
                    },
                    label = { Text("Sensitivity") },
                    secondaryLabel = {
                        Text(
                            settings.sensitivity.displayName,
                            color = MaterialTheme.colorScheme.secondary,
                        )
                    },
                )
            }

            item {
                SwitchButton(
                    checked = settings.autoAdvanceAfterRest,
                    onCheckedChange = { scope.launch { settingsRepository.setAutoAdvanceAfterRest(it) } },
                    transformation = SurfaceTransformation(transformationSpec),
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, transformationSpec),
                    label = { Text("Auto-Start Next Set") },
                    secondaryLabel = { Text("Start automatically after rest") },
                )
            }

            item {
                SwitchButton(
                    checked = settings.sensorDebugOverlay,
                    onCheckedChange = { scope.launch { settingsRepository.setSensorDebugOverlay(it) } },
                    transformation = SurfaceTransformation(transformationSpec),
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, transformationSpec),
                    label = { Text("Sensor Debug Overlay") },
                    secondaryLabel = { Text("Live IMU signal & threshold") },
                )
            }

            if (BuildConfig.DEBUG) {
                item {
                    SwitchButton(
                        checked = settings.useSimulatedSensors,
                        onCheckedChange = { scope.launch { settingsRepository.setUseSimulatedSensors(it) } },
                        transformation = SurfaceTransformation(transformationSpec),
                        modifier = Modifier
                            .fillMaxWidth()
                            .transformedHeight(this, transformationSpec),
                        icon = {
                            Icon(
                                imageVector = Icons.Rounded.BugReport,
                                contentDescription = null,
                                modifier = Modifier.size(ButtonDefaults.IconSize),
                            )
                        },
                        label = { Text("Simulated Sensors") },
                        secondaryLabel = { Text("Debug only: synthetic reps") },
                    )
                }
            }
        }
    }
}
