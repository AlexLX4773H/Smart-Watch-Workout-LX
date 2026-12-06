package com.reppulse.wear.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavType
import androidx.navigation.navArgument
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.material3.TimeText
import androidx.wear.compose.navigation.SwipeDismissableNavHost
import androidx.wear.compose.navigation.composable
import androidx.wear.compose.navigation.rememberSwipeDismissableNavController
import com.reppulse.wear.AppContainer
import com.reppulse.wear.ui.screens.ActiveWorkoutScreen
import com.reppulse.wear.ui.screens.CalibrationScreen
import com.reppulse.wear.ui.screens.HistoryScreen
import com.reppulse.wear.ui.screens.HomeScreen
import com.reppulse.wear.ui.screens.RoutineEditorScreen
import com.reppulse.wear.ui.screens.SettingsScreen
import com.reppulse.wear.ui.screens.SummaryScreen

object Routes {
    const val HOME = "home"
    const val ROUTINE_EDITOR = "routine_editor/{templateId}"
    const val CALIBRATION = "calibration/{exerciseBlockId}"
    const val ACTIVE_WORKOUT = "active_workout/{templateId}"
    const val SUMMARY = "summary/{sessionId}"
    const val HISTORY = "history"
    const val SETTINGS = "settings"

    fun routineEditor(templateId: Long) = "routine_editor/$templateId"
    fun calibration(exerciseBlockId: Long) = "calibration/$exerciseBlockId"
    fun activeWorkout(templateId: Long) = "active_workout/$templateId"
    fun summary(sessionId: Long) = "summary/$sessionId"
}

@Composable
fun RepPulseNavHost(container: AppContainer) {
    val navController = rememberSwipeDismissableNavController()
    val activeWorkoutState by container.workoutEngine.state.collectAsStateWithLifecycle()

    AppScaffold(
        timeText = { TimeText() },
    ) {
        SwipeDismissableNavHost(
            navController = navController,
            startDestination = Routes.HOME,
        ) {
            composable(Routes.HOME) {
                HomeScreen(
                    repository = container.workoutRepository,
                    ongoingWorkoutState = activeWorkoutState,
                    onResumeOngoingWorkout = {
                        val tid = activeWorkoutState.templateId ?: 0L
                        navController.navigate(Routes.activeWorkout(tid))
                    },
                    onStartWorkout = { templateId ->
                        navController.navigate(Routes.activeWorkout(templateId))
                    },
                    onEditRoutine = { templateId ->
                        navController.navigate(Routes.routineEditor(templateId))
                    },
                    onOpenHistory = {
                        navController.navigate(Routes.HISTORY)
                    },
                    onOpenSession = { sessionId ->
                        navController.navigate(Routes.summary(sessionId))
                    },
                    onOpenSettings = {
                        navController.navigate(Routes.SETTINGS)
                    },
                )
            }

            composable(
                route = Routes.ROUTINE_EDITOR,
                arguments = listOf(navArgument("templateId") { type = NavType.LongType }),
            ) { backStackEntry ->
                val templateId = backStackEntry.arguments?.getLong("templateId") ?: return@composable
                RoutineEditorScreen(
                    templateId = templateId,
                    repository = container.workoutRepository,
                    onStartWorkout = { id ->
                        navController.navigate(Routes.activeWorkout(id))
                    },
                    onCalibrateExercise = { exerciseId ->
                        navController.navigate(Routes.calibration(exerciseId))
                    },
                    onRoutineDeleted = {
                        navController.popBackStack()
                    },
                )
            }

            composable(
                route = Routes.CALIBRATION,
                arguments = listOf(navArgument("exerciseBlockId") { type = NavType.LongType }),
            ) { backStackEntry ->
                val exerciseBlockId = backStackEntry.arguments?.getLong("exerciseBlockId") ?: return@composable
                CalibrationScreen(
                    exerciseBlockId = exerciseBlockId,
                    container = container,
                    onDone = { navController.popBackStack() },
                )
            }

            composable(
                route = Routes.ACTIVE_WORKOUT,
                arguments = listOf(navArgument("templateId") { type = NavType.LongType }),
            ) { backStackEntry ->
                val templateId = backStackEntry.arguments?.getLong("templateId") ?: return@composable
                ActiveWorkoutScreen(
                    templateId = templateId,
                    container = container,
                    onWorkoutFinished = { sessionId ->
                        navController.navigate(Routes.summary(sessionId)) {
                            popUpTo(Routes.HOME) { inclusive = false }
                        }
                    },
                    onExitCancelled = {
                        navController.popBackStack()
                    },
                )
            }

            composable(
                route = Routes.SUMMARY,
                arguments = listOf(navArgument("sessionId") { type = NavType.LongType }),
            ) { backStackEntry ->
                val sessionId = backStackEntry.arguments?.getLong("sessionId") ?: return@composable
                SummaryScreen(
                    sessionId = sessionId,
                    repository = container.workoutRepository,
                    onDone = {
                        navController.popBackStack()
                    },
                )
            }

            composable(Routes.HISTORY) {
                HistoryScreen(
                    repository = container.workoutRepository,
                    onOpenSession = { sessionId ->
                        navController.navigate(Routes.summary(sessionId))
                    },
                )
            }

            composable(Routes.SETTINGS) {
                SettingsScreen(
                    settingsRepository = container.settingsRepository,
                    feedbackCoordinator = container.feedbackCoordinator,
                )
            }
        }
    }
}
