package com.reppulse.wear.feedback

import android.content.Context
import android.media.AudioAttributes
import android.os.Build
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

/**
 * Emits distinct tactile waveforms on Wear OS watches while safely guarding devices
 * that lack a vibrator or discrete amplitude control.
 */
class HapticFeedbackManager(context: Context) {

    private val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val manager = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
        manager?.defaultVibrator
    } else {
        @Suppress("DEPRECATION")
        context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
    }

    private val hasVibrator: Boolean = vibrator?.hasVibrator() == true
    private val hasAmplitudeControl: Boolean = vibrator?.hasAmplitudeControl() == true

    fun trigger(event: FeedbackEvent) {
        val v = vibrator ?: return
        if (!hasVibrator) return

        val effect = when (event) {
            is FeedbackEvent.RepCounted -> oneShot(40L, 160)
            is FeedbackEvent.HalfwayCompleted -> waveform(
                timings = longArrayOf(0, 60, 60, 60),
                amplitudes = intArrayOf(0, 220, 0, 220),
            )
            is FeedbackEvent.FinalRepWarning -> oneShot(55L, 210)
            is FeedbackEvent.SetCompleted -> waveform(
                timings = longArrayOf(0, 120, 70, 120, 70, 220),
                amplitudes = intArrayOf(0, 255, 0, 255, 0, 255),
            )
            FeedbackEvent.Rest10sWarning -> oneShot(80L, 150)
            is FeedbackEvent.RestCountdown -> oneShot(50L, 200)
            is FeedbackEvent.RestCompleteGo -> waveform(
                timings = longArrayOf(0, 200, 80, 200),
                amplitudes = intArrayOf(0, 255, 0, 255),
            )
            is FeedbackEvent.WorkoutComplete -> waveform(
                timings = longArrayOf(0, 140, 60, 140, 60, 280),
                amplitudes = intArrayOf(0, 220, 0, 255, 0, 255),
            )
        }
        vibrateSafely(v, effect)
    }

    fun testPulse() {
        trigger(FeedbackEvent.HalfwayCompleted(currentRep = 5, targetReps = 10))
    }

    private fun oneShot(durationMs: Long, amplitude: Int): VibrationEffect {
        val safeAmp = if (hasAmplitudeControl) amplitude.coerceIn(1, 255) else VibrationEffect.DEFAULT_AMPLITUDE
        return VibrationEffect.createOneShot(durationMs, safeAmp)
    }

    private fun waveform(timings: LongArray, amplitudes: IntArray): VibrationEffect {
        return if (hasAmplitudeControl) {
            VibrationEffect.createWaveform(timings, amplitudes, -1)
        } else {
            VibrationEffect.createWaveform(timings, -1)
        }
    }

    private fun vibrateSafely(v: Vibrator, effect: VibrationEffect) {
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val attrs = VibrationAttributes.Builder()
                    .setUsage(VibrationAttributes.USAGE_ALARM)
                    .build()
                v.vibrate(effect, attrs)
            } else {
                @Suppress("DEPRECATION")
                val attrs = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
                @Suppress("DEPRECATION")
                v.vibrate(effect, attrs)
            }
        }
    }
}
