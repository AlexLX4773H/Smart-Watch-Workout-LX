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
import androidx.core.app.NotificationCompat
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import androidx.wear.ongoing.OngoingActivity
import androidx.wear.ongoing.Status
import com.reppulse.wear.MainActivity
import com.reppulse.wear.R
import com.reppulse.wear.RepPulseApplication
import com.reppulse.wear.data.preferences.UserSettings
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
                    Triple(it.phase, it.currentExerciseName, "${it.currentRep}/${it.targetReps}")
                }.distinctUntilChanged(),
                container.settingsRepository.settings,
            ) { (phase, _, _), settings ->
                phase to settings
            }.collect { (phase, settings) ->
                handlePhaseChange(phase, settings, engine.state.value)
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
        return START_STICKY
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
                    notificationManager.notify(NOTIFICATION_ID, buildOngoingNotification(state))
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
        sensorCollectionJob = lifecycleScope.launch {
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
        val notification = buildOngoingNotification(state)
        if (!isForegroundStarted) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_HEALTH,
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
            isForegroundStarted = true
        } else {
            notificationManager.notify(NOTIFICATION_ID, notification)
        }
    }

    private fun buildOngoingNotification(state: WorkoutState): Notification {
        val launchIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val statusSummary = when (state.phase) {
            WorkoutPhase.ACTIVE_SET -> "${state.currentExerciseName}: ${state.currentRep}/${state.targetReps}"
            WorkoutPhase.RESTING -> "Rest ${state.restRemainingSeconds}s"
            WorkoutPhase.PAUSED -> "Paused (${state.currentExerciseName})"
            WorkoutPhase.WAITING_TO_START_SET -> "Ready: ${state.currentExerciseName}"
            else -> "Workout active"
        }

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

    companion object {
        private const val CHANNEL_ID = "workout_channel_id"
        private const val NOTIFICATION_ID = 4041
        private const val ACTION_STOP = "com.reppulse.wear.action.STOP_WORKOUT"

        fun start(context: Context) {
            val intent = Intent(context, WorkoutForegroundService::class.java)
            context.startForegroundService(intent)
        }

        fun stop(context: Context) {
            val intent = Intent(context, WorkoutForegroundService::class.java).apply {
                action = ACTION_STOP
            }
            context.startService(intent)
        }
    }
}
