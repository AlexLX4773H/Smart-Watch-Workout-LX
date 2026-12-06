package com.reppulse.wear.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.material3.FilledIconButton
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.IconButton
import androidx.wear.compose.material3.IconButtonDefaults
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Picker
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.rememberPickerState

/**
 * Full-screen Wear OS rotary-bezel picker overlay for tuning a single set's rep target and rest timer.
 * Tapping either column switches bezel focus to that wheel.
 */
@Composable
fun SetTargetPickerOverlay(
    setNumber: Int,
    initialReps: Int,
    initialRestSeconds: Int,
    canDelete: Boolean,
    onSave: (targetReps: Int, restSeconds: Int) -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
) {
    val repOptions = remember { (1..50).toList() }
    val restOptions = remember { (0..180 step 5).toList() }

    val initialRepIdx = remember(initialReps) {
        repOptions.indexOf(initialReps.coerceIn(1, 50)).coerceAtLeast(0)
    }
    val initialRestIdx = remember(initialRestSeconds) {
        val snapped = ((initialRestSeconds + 2) / 5 * 5).coerceIn(0, 180)
        restOptions.indexOf(snapped).coerceAtLeast(0)
    }

    val repsPickerState = rememberPickerState(
        initialNumberOfOptions = repOptions.size,
        initiallySelectedIndex = initialRepIdx,
        shouldRepeatOptions = false,
    )
    val restPickerState = rememberPickerState(
        initialNumberOfOptions = restOptions.size,
        initiallySelectedIndex = initialRestIdx,
        shouldRepeatOptions = false,
    )

    var activeColumn by remember { mutableIntStateOf(0) }
    val repsFocusRequester = remember { FocusRequester() }
    val restFocusRequester = remember { FocusRequester() }

    LaunchedEffect(activeColumn) {
        if (activeColumn == 0) {
            repsFocusRequester.requestFocus()
        } else {
            restFocusRequester.requestFocus()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(horizontal = 12.dp, vertical = 18.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "Set $setNumber Target",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PickerColumn(
                    label = "REPS",
                    isActive = activeColumn == 0,
                    onActivate = { activeColumn = 0 },
                    modifier = Modifier.weight(1f),
                ) {
                    Picker(
                        state = repsPickerState,
                        contentDescription = { "${repOptions[repsPickerState.selectedOptionIndex]} reps" },
                        modifier = Modifier
                            .height(84.dp)
                            .fillMaxWidth()
                            .focusRequester(repsFocusRequester),
                        verticalSpacing = 4.dp,
                    ) { index ->
                        val selected = index == repsPickerState.selectedOptionIndex
                        Text(
                            text = repOptions[index].toString(),
                            style = TextStyle(
                                fontSize = if (selected) 24.sp else 16.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                fontFeatureSettings = "tnum",
                            ),
                            color = if (selected) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                            },
                        )
                    }
                }

                Spacer(modifier = Modifier.width(6.dp))

                PickerColumn(
                    label = "REST",
                    isActive = activeColumn == 1,
                    onActivate = { activeColumn = 1 },
                    modifier = Modifier.weight(1f),
                ) {
                    Picker(
                        state = restPickerState,
                        contentDescription = { "${restOptions[restPickerState.selectedOptionIndex]} seconds rest" },
                        modifier = Modifier
                            .height(84.dp)
                            .fillMaxWidth()
                            .focusRequester(restFocusRequester),
                        verticalSpacing = 4.dp,
                    ) { index ->
                        val selected = index == restPickerState.selectedOptionIndex
                        val seconds = restOptions[index]
                        Text(
                            text = if (seconds == 0) "0s" else "${seconds}s",
                            style = TextStyle(
                                fontSize = if (selected) 22.sp else 15.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                fontFeatureSettings = "tnum",
                            ),
                            color = if (selected) {
                                MaterialTheme.colorScheme.secondary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                            },
                        )
                    }
                }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.size(38.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Cancel",
                    )
                }

                if (canDelete) {
                    IconButton(
                        onClick = onDelete,
                        colors = IconButtonDefaults.iconButtonColors(
                            contentColor = MaterialTheme.colorScheme.error,
                        ),
                        modifier = Modifier.size(38.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Delete,
                            contentDescription = "Delete set",
                        )
                    }
                }

                FilledIconButton(
                    onClick = {
                        onSave(
                            repOptions[repsPickerState.selectedOptionIndex],
                            restOptions[restPickerState.selectedOptionIndex],
                        )
                    },
                    modifier = Modifier.size(42.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = "Save set target",
                    )
                }
            }
        }
    }
}

@Composable
private fun PickerColumn(
    label: String,
    isActive: Boolean,
    onActivate: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(
                if (isActive) {
                    MaterialTheme.colorScheme.surfaceContainerHigh
                } else {
                    Color.Transparent
                }
            )
            .clickable(onClick = onActivate)
            .padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = if (isActive) {
                MaterialTheme.colorScheme.onSurface
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
        )
        content()
    }
}
