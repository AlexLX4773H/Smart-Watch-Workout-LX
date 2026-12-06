package com.reppulse.wear.ui.screens

import android.app.RemoteInput
import android.view.inputmethod.EditorInfo
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.KeyboardVoice
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Tune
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
import androidx.wear.input.RemoteInputIntentHelper
import androidx.wear.input.wearableExtender
import com.reppulse.wear.data.db.ExerciseBlock
import com.reppulse.wear.data.db.ExerciseBlockWithSets
import com.reppulse.wear.data.db.SetPlan
import com.reppulse.wear.data.repository.RepSchemePreset
import com.reppulse.wear.data.repository.WorkoutRepository
import com.reppulse.wear.sensor.MotionProfileType
import com.reppulse.wear.ui.components.SetTargetPickerOverlay
import kotlinx.coroutines.launch

private const val REMOTE_INPUT_NAME_KEY = "reppulse_name_input"

private sealed interface RenameTarget {
    data object Routine : RenameTarget
    data class Exercise(val block: ExerciseBlock) : RenameTarget
}

private val QuickRoutineNames = listOf(
    "Push Day",
    "Pull Day",
    "Upper Pyramid",
    "Full Body",
    "Arm Blaster",
    "Home Bodyweight",
)

private val QuickExerciseNames = listOf(
    "Push-ups",
    "Dumbbell Curls",
    "Hammer Curls",
    "Squats",
    "Shoulder Press",
    "Lateral Raises",
    "Pull-ups",
)

@Composable
fun RoutineEditorScreen(
    templateId: Long,
    repository: WorkoutRepository,
    onStartWorkout: (Long) -> Unit,
    onCalibrateExercise: (Long) -> Unit,
    onRoutineDeleted: () -> Unit,
) {
    val routine by repository.observeTemplate(templateId)
        .collectAsStateWithLifecycle(initialValue = null)
    val scope = rememberCoroutineScope()

    var editingSet by remember { mutableStateOf<Pair<ExerciseBlockWithSets, SetPlan>?>(null) }
    var schemePickerForExercise by remember { mutableStateOf<ExerciseBlockWithSets?>(null) }
    var renameTarget by remember { mutableStateOf<RenameTarget?>(null) }
    var showAddExerciseMenu by remember { mutableStateOf(false) }
    var showDeleteRoutineConfirm by remember { mutableStateOf(false) }

    val remoteInputLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        val entered = result.data?.let { data ->
            RemoteInput.getResultsFromIntent(data)?.getCharSequence(REMOTE_INPUT_NAME_KEY)?.toString()?.trim()
        }
        val activeTarget = renameTarget
        val currentRoutine = routine
        if (!entered.isNullOrBlank() && activeTarget != null && currentRoutine != null) {
            scope.launch {
                when (activeTarget) {
                    RenameTarget.Routine -> repository.renameRoutine(currentRoutine.template, entered)
                    is RenameTarget.Exercise -> repository.renameExercise(activeTarget.block, entered)
                }
            }
        }
        renameTarget = null
    }

    val columnState = rememberTransformingLazyColumnState()
    val transformationSpec = rememberTransformationSpec()

    val currentRoutine = routine
    if (currentRoutine == null) {
        ScreenScaffold(scrollState = columnState) { contentPadding ->
            TransformingLazyColumn(state = columnState, contentPadding = contentPadding) {
                item {
                    ListHeader { Text("Loading Routine...") }
                }
            }
        }
        return
    }

    val activeSetEdit = editingSet
    if (activeSetEdit != null) {
        val (block, setPlan) = activeSetEdit
        SetTargetPickerOverlay(
            setNumber = setPlan.setNumber,
            initialReps = setPlan.targetReps,
            initialRestSeconds = setPlan.restAfterSeconds,
            canDelete = block.sets.size > 1,
            onSave = { reps, rest ->
                scope.launch {
                    repository.updateSetPlan(
                        setPlan.copy(targetReps = reps, restAfterSeconds = rest)
                    )
                    editingSet = null
                }
            },
            onDelete = {
                scope.launch {
                    repository.deleteSetFromExercise(block.exercise.id, setPlan.id)
                    editingSet = null
                }
            },
            onDismiss = { editingSet = null },
        )
        return
    }

    ScreenScaffold(scrollState = columnState) { contentPadding ->
        TransformingLazyColumn(
            state = columnState,
            contentPadding = contentPadding,
        ) {
            item {
                ListHeader(modifier = Modifier.fillMaxWidth()) {
                    Text(currentRoutine.template.name)
                }
            }

            item {
                Button(
                    onClick = { onStartWorkout(currentRoutine.template.id) },
                    enabled = currentRoutine.totalSets > 0,
                    transformation = SurfaceTransformation(transformationSpec),
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, transformationSpec),
                    icon = {
                        Icon(
                            imageVector = Icons.Rounded.PlayArrow,
                            contentDescription = null,
                            modifier = Modifier.size(ButtonDefaults.IconSize),
                        )
                    },
                    label = { Text("Start Workout") },
                    secondaryLabel = {
                        Text("${currentRoutine.totalSets} sets • ${currentRoutine.totalTargetReps} reps")
                    },
                )
            }

            item {
                FilledTonalButton(
                    onClick = { renameTarget = RenameTarget.Routine },
                    transformation = SurfaceTransformation(transformationSpec),
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, transformationSpec),
                    icon = {
                        Icon(
                            imageVector = Icons.Rounded.Edit,
                            contentDescription = null,
                            modifier = Modifier.size(ButtonDefaults.IconSize),
                        )
                    },
                    label = { Text("Rename Routine") },
                )
            }

            items(
                items = currentRoutine.sortedExercises,
                key = { it.exercise.id },
            ) { block ->
                val sortedSets = block.sortedSets
                TitleCard(
                    onClick = { schemePickerForExercise = block },
                    title = { Text(block.exercise.name) },
                    subtitle = {
                        val calibrated = if (block.exercise.customThreshold != null) " • Calibrated" else ""
                        Text("${block.exercise.motionProfile.displayName}$calibrated")
                    },
                    transformation = SurfaceTransformation(transformationSpec),
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, transformationSpec),
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        sortedSets.forEach { setPlan ->
                            val restLabel = if (setPlan.restAfterSeconds > 0) "${setPlan.restAfterSeconds}s rest" else "No rest"
                            FilledTonalButton(
                                onClick = { editingSet = block to setPlan },
                                modifier = Modifier.fillMaxWidth(),
                                label = {
                                    Text("Set ${setPlan.setNumber}: ${setPlan.targetReps} reps")
                                },
                                secondaryLabel = { Text(restLabel) },
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            FilledTonalButton(
                                onClick = {
                                    scope.launch {
                                        repository.addSetToExercise(block.exercise.id)
                                    }
                                },
                                modifier = Modifier.weight(1f),
                                label = { Text("+ Set") },
                            )
                            FilledTonalButton(
                                onClick = { schemePickerForExercise = block },
                                modifier = Modifier.weight(1f),
                                label = { Text("Scheme") },
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            FilledTonalButton(
                                onClick = { onCalibrateExercise(block.exercise.id) },
                                modifier = Modifier.weight(1f),
                                icon = {
                                    Icon(
                                        imageVector = Icons.Rounded.Tune,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                    )
                                },
                                label = { Text("Calibrate") },
                            )
                            FilledTonalButton(
                                onClick = { renameTarget = RenameTarget.Exercise(block.exercise) },
                                label = {
                                    Icon(
                                        imageVector = Icons.Rounded.Edit,
                                        contentDescription = "Rename exercise",
                                        modifier = Modifier.size(16.dp),
                                    )
                                },
                            )
                            if (currentRoutine.exercises.size > 1) {
                                FilledTonalButton(
                                    onClick = {
                                        scope.launch {
                                            repository.deleteExercise(block.exercise.id)
                                        }
                                    },
                                    colors = ButtonDefaults.filledTonalButtonColors(
                                        contentColor = MaterialTheme.colorScheme.error,
                                    ),
                                    label = {
                                        Icon(
                                            imageVector = Icons.Rounded.Delete,
                                            contentDescription = "Remove exercise",
                                            modifier = Modifier.size(16.dp),
                                        )
                                    },
                                )
                            }
                        }
                    }
                }
            }

            item {
                FilledTonalButton(
                    onClick = { showAddExerciseMenu = true },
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
                    label = { Text("Add Exercise") },
                )
            }

            item {
                FilledTonalButton(
                    onClick = { showDeleteRoutineConfirm = true },
                    colors = ButtonDefaults.filledTonalButtonColors(
                        contentColor = MaterialTheme.colorScheme.error,
                    ),
                    transformation = SurfaceTransformation(transformationSpec),
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, transformationSpec),
                    icon = {
                        Icon(
                            imageVector = Icons.Rounded.Delete,
                            contentDescription = null,
                            modifier = Modifier.size(ButtonDefaults.IconSize),
                        )
                    },
                    label = { Text("Delete Routine") },
                )
            }
        }
    }

    val activeRename = renameTarget
    if (activeRename != null) {
        val isRoutine = activeRename is RenameTarget.Routine
        val titleText = if (isRoutine) "Rename Routine" else "Rename Exercise"
        val presets = if (isRoutine) QuickRoutineNames else QuickExerciseNames

        AlertDialog(
            visible = true,
            onDismissRequest = { renameTarget = null },
            title = { Text(titleText) },
            confirmButton = {
                AlertDialogDefaults.DismissButton(
                    onClick = { renameTarget = null },
                )
            },
            content = {
                item {
                    Button(
                        onClick = {
                            runCatching {
                                val intent = RemoteInputIntentHelper.createActionRemoteInputIntent()
                                val remoteInputs = listOf(
                                    RemoteInput.Builder(REMOTE_INPUT_NAME_KEY)
                                        .setLabel(titleText)
                                        .wearableExtender {
                                            setEmojisAllowed(false)
                                            setInputActionType(EditorInfo.IME_ACTION_DONE)
                                        }
                                        .build()
                                )
                                RemoteInputIntentHelper.putRemoteInputsExtra(intent, remoteInputs)
                                remoteInputLauncher.launch(intent)
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        icon = {
                            Icon(
                                imageVector = Icons.Rounded.KeyboardVoice,
                                contentDescription = null,
                                modifier = Modifier.size(ButtonDefaults.IconSize),
                            )
                        },
                        label = { Text("Voice / Keyboard") },
                    )
                }
                items(presets) { presetName ->
                    FilledTonalButton(
                        onClick = {
                            scope.launch {
                                when (activeRename) {
                                    RenameTarget.Routine -> repository.renameRoutine(currentRoutine.template, presetName)
                                    is RenameTarget.Exercise -> repository.renameExercise(activeRename.block, presetName)
                                }
                                renameTarget = null
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text(presetName) },
                    )
                }
            },
        )
    }

    val targetExercise = schemePickerForExercise
    if (targetExercise != null) {
        AlertDialog(
            visible = true,
            onDismissRequest = { schemePickerForExercise = null },
            title = { Text("Quick Scheme") },
            confirmButton = {
                AlertDialogDefaults.DismissButton(
                    onClick = { schemePickerForExercise = null },
                )
            },
            content = {
                items(RepSchemePreset.entries) { preset ->
                    FilledTonalButton(
                        onClick = {
                            scope.launch {
                                repository.applySchemePreset(targetExercise.exercise.id, preset)
                                schemePickerForExercise = null
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text(preset.label) },
                        secondaryLabel = { Text(preset.description) },
                    )
                }
            },
        )
    }

    if (showAddExerciseMenu) {
        AlertDialog(
            visible = true,
            onDismissRequest = { showAddExerciseMenu = false },
            title = { Text("Add Exercise") },
            confirmButton = {
                AlertDialogDefaults.DismissButton(
                    onClick = { showAddExerciseMenu = false },
                )
            },
            content = {
                items(MotionProfileType.entries) { profile ->
                    FilledTonalButton(
                        onClick = {
                            scope.launch {
                                repository.addExerciseToRoutine(
                                    templateId = currentRoutine.template.id,
                                    profile = profile,
                                )
                                showAddExerciseMenu = false
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text(profile.displayName) },
                    )
                }
            },
        )
    }

    AlertDialog(
        visible = showDeleteRoutineConfirm,
        onDismissRequest = { showDeleteRoutineConfirm = false },
        title = { Text("Delete Routine?") },
        text = { Text("Remove ${currentRoutine.template.name} from the watch?") },
        confirmButton = {
            AlertDialogDefaults.ConfirmButton(
                onClick = {
                    scope.launch {
                        repository.deleteRoutine(currentRoutine.template.id)
                        showDeleteRoutineConfirm = false
                        onRoutineDeleted()
                    }
                },
            )
        },
        dismissButton = {
            AlertDialogDefaults.DismissButton(
                onClick = { showDeleteRoutineConfirm = false },
            )
        },
    )
}
