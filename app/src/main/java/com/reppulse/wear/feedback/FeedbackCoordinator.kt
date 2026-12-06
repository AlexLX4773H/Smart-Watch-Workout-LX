package com.reppulse.wear.feedback

import android.content.Context
import com.reppulse.wear.data.preferences.UserSettings
import com.reppulse.wear.data.preferences.UserSettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * Orchestrates watch haptic vibrations, speaker chimes, and optional TTS announcements
 * on a background dispatcher according to [UserSettings].
 */
class FeedbackCoordinator(
    context: Context,
    settingsRepository: UserSettingsRepository,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val haptics = HapticFeedbackManager(context)
    private val audio = AudioFeedbackManager(context)

    private val currentSettings: StateFlow<UserSettings> = settingsRepository.settings.stateIn(
        scope = scope,
        started = SharingStarted.Eagerly,
        initialValue = UserSettings(),
    )

    fun emit(event: FeedbackEvent) {
        val settings = currentSettings.value
        scope.launch {
            if (settings.hapticsEnabled) {
                haptics.trigger(event)
            }
            if (settings.speakerTonesEnabled || settings.ttsEnabled) {
                audio.playEvent(
                    event = event,
                    playChimes = settings.speakerTonesEnabled,
                    speakTts = settings.ttsEnabled,
                    countEveryRepTts = settings.countEveryRepTts,
                    volume = settings.speakerVolume,
                )
            }
        }
    }

    fun testHaptic() {
        scope.launch {
            haptics.testPulse()
        }
    }

    fun testSpeaker() {
        val vol = currentSettings.value.speakerVolume
        scope.launch {
            audio.testSpeaker(vol)
        }
    }

    fun shutdown() {
        audio.shutdown()
    }
}
