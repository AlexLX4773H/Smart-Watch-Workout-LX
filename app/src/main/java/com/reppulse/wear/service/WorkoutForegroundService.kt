package com.reppulse.wear.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.PowerManager
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import androidx.wear.ongoing.OngoingActivity
import androidx.wear.ongoing.Status
import com.reppulse.wear.MainActivity
import com.reppulse.wear.R
import com.reppulse.wear.RepPulseApplication
import com.reppulse.wear.data.preferences.UserSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Keeps IMU rep tracking and rest timers alive when the wrist drops or screen dims.
 * Strictly binds hardware sensors and partial WakeLock ONLY while [WorkoutPhase.ACTIVE_SET]
 * is active, releasing both immediately on RESTING, PAUSED, WORKOUT_COMPLETE, or destroy.
 */
class WorkoutForegroundService : LifecycleService() {

    private var wakeLock: PowerManager.WakeLock? = null
    private var sensorCollectionJob: Job? = null
    private var isForegroundStarted = false
    private var lastNotificationSummary: String? = null

    private val notificationManager by lazy {
        getSystemService(NotificationManager::class.java)
    }

    override fun onCreate() {
        super.onCreate()
        ensureNotificationChannel()

        val container = (application as RepPulseApplication).container
        val engine = container.workoutEngine

        val powerManager = getSystemService(PowerManager::class.java)
        wakeLock = powerManager.newWakeLock(
            PowerManager.PARTIAL_WAKE_LOCK,
            "RepPulseWear::WorkoutSensorWakeLock",
        ).apply {
            setReferenceCounted(false)
        }

        lifecycleScope.launch {
            combine(
                engine.state.map {
                    StatusKey(
                        phase = it.phase,
                        summary = buildStatusSummary(it),
                    )
                }.distinctUntilChanged(),
                container.settingsRepository.settings
                    .map { it.effectiveSimulatedSensors }
                    .distinctUntilChanged(),
            ) { key, simulated ->
                key to simulated
            }.collect { (key, _) ->
                val settings = container.settingsRepository.latestSnapshot()
                handlePhaseChange(key.phase, settings, engine.state.value)
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        if (intent?.action == ACTION_STOP) {
            stopWorkoutService()
            return START_NOT_STICKY
        }

        val state = (application as RepPulseApplication).container.workoutEngine.state.value
        promoteForeground(state)
        if (!state.isSessionOngoing) {
            stopWorkoutService()
        }
        return START_NOT_STICKY
    }

    private fun handlePhaseChange(
        phase: WorkoutPhase,
        settings: UserSettings,
        state: WorkoutState,
    ) {
        when (phase) {
            WorkoutPhase.ACTIVE_SET -> {
                acquireWakeLock()
                startSensorCollection(settings)
                promoteForeground(state)
            }

            WorkoutPhase.PAUSED,
            WorkoutPhase.RESTING,
            WorkoutPhase.WAITING_TO_START_SET,
            -> {
                releaseWakeLock()
                stopSensorCollection()
                if (isForegroundStarted) {
                    updateNotificationIfChanged(state)
                }
            }

            WorkoutPhase.WORKOUT_COMPLETE,
            WorkoutPhase.IDLE,
            -> {
                stopWorkoutService()
            }
        }
    }

    private fun startSensorCollection(settings: UserSettings) {
        if (sensorCollectionJob?.isActive == true) return
        val container = (application as RepPulseApplication).container
        val source = container.sensorSource(settings)
        sensorCollectionJob = lifecycleScope.launch(Dispatchers.Default) {
            source.sampleFlow().collect { sample ->
                container.workoutEngine.onSensorSample(sample)
            }
        }
    }

    private fun stopSensorCollection() {
        sensorCollectionJob?.cancel()
        sensorCollectionJob = null
    }

    private fun acquireWakeLock() {
        val lock = wakeLock ?: return
        if (!lock.isHeld) {
            runCatching { lock.acquire(30 * 60 * 1000L) }
        }
    }

    private fun releaseWakeLock() {
        val lock = wakeLock ?: return
        if (lock.isHeld) {
            runCatching { lock.release() }
        }
    }

    private fun promoteForeground(state: WorkoutState) {
        val summary = buildStatusSummary(state)
        if (!isForegroundStarted) {
            val notification = buildOngoingNotification(state, summary)
            val started = runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    startForeground(
                        NOTIFICATION_ID,
                        notification,
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_HEALTH,
                    )
                } else {
                    startForeground(NOTIFICATION_ID, notification)
                }
            }
            if (started.isSuccess) {
                isForegroundStarted = true
                lastNotificationSummary = summary
            } else {
                Log.e(TAG, "Failed to start foreground health service", started.exceptionOrNull())
                runCatching {
                    startForeground(NOTIFICATION_ID, notification)
                    isForegroundStarted = true
                    lastNotificationSummary = summary
                }
            }
        } else {
            updateNotificationIfChanged(state, summary)
        }
    }

    private fun updateNotificationIfChanged(
        state: WorkoutState,
        summary: String = buildStatusSummary(state),
    ) {
        if (summary == lastNotificationSummary) return
        lastNotificationSummary = summary
        notificationManager.notify(NOTIFICATION_ID, buildOngoingNotification(state, summary))
    }

    private fun buildStatusSummary(state: WorkoutState): String = when (state.phase) {
        WorkoutPhase.ACTIVE_SET -> "${state.currentExerciseName}: ${state.currentRep}/${state.targetReps}"
        WorkoutPhase.RESTING -> "Rest ${state.restRemainingSeconds}s"
        WorkoutPhase.PAUSED -> "Paused (${state.currentExerciseName})"
        WorkoutPhase.WAITING_TO_START_SET -> "Ready: ${state.currentExerciseName}"
        else -> "Workout active"
    }

    private fun buildOngoingNotification(
        state: WorkoutState,
        statusSummary: String,
    ): Notification {
        val launchIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_workout_notification)
            .setContentTitle(state.templateName.ifBlank { getString(R.string.app_name) })
            .setContentText(statusSummary)
            .setContentIntent(pendingIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_WORKOUT)

        val status = Status.Builder()
            .addTemplate("#summary#")
            .addPart("summary", Status.TextPart(statusSummary))
            .build()

        val ongoingActivity = OngoingActivity.Builder(applicationContext, NOTIFICATION_ID, builder)
            .setStaticIcon(R.drawable.ic_workout_notification)
            .setTouchIntent(pendingIntent)
            .setStatus(status)
            .build()
        ongoingActivity.apply(applicationContext)

        return builder.build()
    }

    private fun ensureNotificationChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.workout_channel_name),
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = getString(R.string.workout_channel_description)
            setShowBadge(false)
        }
        notificationManager.createNotificationChannel(channel)
    }

    private fun stopWorkoutService() {
        releaseWakeLock()
        stopSensorCollection()
        lastNotificationSummary = null
        if (isForegroundStarted) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            isForegroundStarted = false
        }
        stopSelf()
    }

    override fun onDestroy() {
        releaseWakeLock()
        stopSensorCollection()
        super.onDestroy()
    }

    private data class StatusKey(
        val phase: WorkoutPhase,
        val summary: String,
    )

    companion object {
        private const val TAG = "WorkoutForegroundSvc"
        private const val CHANNEL_ID = "workout_channel_id"
        private const val NOTIFICATION_ID = 4041
        private const val ACTION_STOP = "com.reppulse.wear.action.STOP_WORKOUT"

        fun start(context: Context) {
            val intent = Intent(context, WorkoutForegroundService::class.java)
            runCatching {
                context.startForegroundService(intent)
            }.onFailure { err ->
                Log.e(TAG, "Could not start foreground workout service", err)
            }
        }

        fun stop(context: Context) {
            val intent = Intent(context, WorkoutForegroundService::class.java).apply {
                action = ACTION_STOP
            }
            runCatching {
                context.startService(intent)
            }
        }
    }
}
