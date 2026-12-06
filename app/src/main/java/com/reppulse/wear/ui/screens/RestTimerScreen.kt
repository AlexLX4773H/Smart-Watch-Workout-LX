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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.CircularProgressIndicator
import androidx.wear.compose.material3.FilledTonalButton
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ProgressIndicatorDefaults
import androidx.wear.compose.material3.Text
import androidx.wear.tooling.preview.devices.WearDevices
import com.reppulse.wear.R
import com.reppulse.wear.service.WorkoutPhase
import com.reppulse.wear.service.WorkoutState
import com.reppulse.wear.ui.theme.RepPulseTheme

@Composable
fun RestTimerScreen(
    state: WorkoutState,
    onAdjustRest: (Int) -> Unit,
    onSkipRest: () -> Unit,
    onBeginNextSet: () -> Unit,
) {
    val isWaitingManualStart = state.phase == WorkoutPhase.WAITING_TO_START_SET
    val total = state.restTotalSeconds.coerceAtLeast(1)
    val fraction = if (isWaitingManualStart) {
        1f
    } else {
        (state.restRemainingSeconds.toFloat() / total.toFloat()).coerceIn(0f, 1f)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentAlignment = Alignment.Center,
    ) {
        CircularProgressIndicator(
            progress = { fraction },
            modifier = Modifier
                .fillMaxSize()
                .padding(6.dp),
            colors = ProgressIndicatorDefaults.colors(
                indicatorColor = if (isWaitingManualStart) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.secondary
                },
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
                text = if (isWaitingManualStart) "READY" else "REST",
                style = MaterialTheme.typography.labelMedium,
                color = if (isWaitingManualStart) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.secondary
                },
                fontWeight = FontWeight.Bold,
            )

            Spacer(modifier = Modifier.height(2.dp))

            if (isWaitingManualStart) {
                Text(
                    text = "${state.targetReps} reps",
                    style = TextStyle(
                        fontSize = 36.sp,
                        fontWeight = FontWeight.ExtraBold,
                        fontFeatureSettings = "tnum",
                    ),
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = "${state.currentExerciseName} • Set ${state.currentSetNumber}/${state.totalSetsInExercise}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                )
                Spacer(modifier = Modifier.height(10.dp))
                Button(
                    onClick = onBeginNextSet,
                    modifier = Modifier.fillMaxWidth(),
                    icon = {
                        Icon(
                            imageVector = Icons.Rounded.PlayArrow,
                            contentDescription = null,
                            modifier = Modifier.size(ButtonDefaults.IconSize),
                        )
                    },
                    label = { Text("Tap to Begin") },
                )
            } else {
                Text(
                    text = "${state.restRemainingSeconds}s",
                    style = TextStyle(
                        fontSize = 46.sp,
                        fontWeight = FontWeight.ExtraBold,
                        fontFeatureSettings = "tnum",
                    ),
                    color = MaterialTheme.colorScheme.onSurface,
                )

                val preview = state.nextSetPreview
                if (preview != null) {
                    Text(
                        text = "Next: $preview",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    FilledTonalButton(
                        onClick = { onAdjustRest(-15) },
                        modifier = Modifier.weight(1f),
                        label = { Text("-15s") },
                    )
                    FilledTonalButton(
                        onClick = { onAdjustRest(15) },
                        modifier = Modifier.weight(1f),
                        label = { Text("+15s") },
                    )
                }

                Spacer(modifier = Modifier.height(6.dp))

                Button(
                    onClick = onSkipRest,
                    modifier = Modifier.fillMaxWidth(),
                    icon = {
                        Icon(
                            painter = painterResource(R.drawable.ic_skip_next),
                            contentDescription = null,
                            modifier = Modifier.size(ButtonDefaults.IconSize),
                        )
                    },
                    label = { Text("Skip Rest") },
                )
            }
        }
    }
}

@Preview(device = WearDevices.SMALL_ROUND, showSystemUi = true)
@Preview(device = WearDevices.LARGE_ROUND, showSystemUi = true)
@Composable
private fun RestTimerPreview() {
    RepPulseTheme {
        RestTimerScreen(
            state = WorkoutState(
                phase = WorkoutPhase.RESTING,
                restRemainingSeconds = 42,
                restTotalSeconds = 60,
                nextSetPreview = "Push-ups • Set 2 • 12 reps",
            ),
            onAdjustRest = {},
            onSkipRest = {},
            onBeginNextSet = {},
        )
    }
}
