package com.reppulse.wear

import android.app.Application
import com.reppulse.wear.data.db.AppDatabase
import com.reppulse.wear.data.preferences.UserSettings
import com.reppulse.wear.data.preferences.UserSettingsRepository
import com.reppulse.wear.data.repository.WorkoutRepository
import com.reppulse.wear.feedback.FeedbackCoordinator
import com.reppulse.wear.sensor.SensorSource
import com.reppulse.wear.sensor.SimulatedSensorSource
import com.reppulse.wear.sensor.WatchSensorManager
import com.reppulse.wear.service.WorkoutEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class AppContainer(private val application: Application) {
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val database: AppDatabase by lazy {
        AppDatabase.getInstance(application)
    }

    val workoutRepository: WorkoutRepository by lazy {
        WorkoutRepository(database.workoutDao())
    }

    val settingsRepository: UserSettingsRepository by lazy {
        UserSettingsRepository(application)
    }

    val feedbackCoordinator: FeedbackCoordinator by lazy {
        FeedbackCoordinator(application, settingsRepository)
    }

    val workoutEngine: WorkoutEngine by lazy {
        WorkoutEngine(
            scope = appScope,
            onFeedback = { event -> feedbackCoordinator.emit(event) },
            onSaveSession = { templateId, templateName, startedAt, endedAt, loggedSets ->
                workoutRepository.saveCompletedWorkout(
                    templateId = templateId,
                    templateName = templateName,
                    startedAt = startedAt,
                    endedAt = endedAt,
                    loggedSets = loggedSets,
                )
            },
        )
    }

    init {
        appScope.launch(Dispatchers.IO) {
            workoutRepository.ensureSeeded()
            // Pre-warm feedback chimes & TTS off the main thread so first rep is lag-free
            feedbackCoordinator
        }
        appScope.launch {
            settingsRepository.settings.collect { settings ->
                workoutEngine.updateRuntimePreferences(
                    sensitivity = settings.sensitivity,
                    autoAdvance = settings.autoAdvanceAfterRest,
                    sensorDebugOverlay = settings.sensorDebugOverlay,
                )
            }
        }
    }

    fun sensorSource(settings: UserSettings): SensorSource =
        if (settings.effectiveSimulatedSensors) {
            SimulatedSensorSource()
        } else {
            WatchSensorManager(application)
        }
}

class RepPulseApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}
