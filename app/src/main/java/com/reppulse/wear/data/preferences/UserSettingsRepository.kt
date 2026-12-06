package com.reppulse.wear.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.reppulse.wear.BuildConfig
import com.reppulse.wear.sensor.SensitivityLevel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "reppulse_settings"
)

data class UserSettings(
    val hapticsEnabled: Boolean = true,
    val speakerTonesEnabled: Boolean = true,
    val ttsEnabled: Boolean = true,
    val countEveryRepTts: Boolean = false,
    val speakerVolume: Float = 0.85f,
    val sensitivity: SensitivityLevel = SensitivityLevel.BALANCED,
    val autoAdvanceAfterRest: Boolean = true,
    val sensorDebugOverlay: Boolean = false,
    val useSimulatedSensors: Boolean = false,
) {
    /**
     * Guardrail: fake sensor simulation is strictly disabled in release builds.
     */
    val effectiveSimulatedSensors: Boolean
        get() = BuildConfig.DEBUG && useSimulatedSensors
}

class UserSettingsRepository(
    private val context: Context,
) {
    @Volatile
    private var cachedSettings: UserSettings = UserSettings()

    private object Keys {
        val HAPTICS_ENABLED = booleanPreferencesKey("haptics_enabled")
        val SPEAKER_TONES_ENABLED = booleanPreferencesKey("speaker_tones_enabled")
        val TTS_ENABLED = booleanPreferencesKey("tts_enabled")
        val COUNT_EVERY_REP_TTS = booleanPreferencesKey("count_every_rep_tts")
        val SPEAKER_VOLUME = floatPreferencesKey("speaker_volume")
        val SENSITIVITY = stringPreferencesKey("sensitivity")
        val AUTO_ADVANCE_AFTER_REST = booleanPreferencesKey("auto_advance_after_rest")
        val SENSOR_DEBUG_OVERLAY = booleanPreferencesKey("sensor_debug_overlay")
        val USE_SIMULATED_SENSORS = booleanPreferencesKey("use_simulated_sensors")
    }

    val settings: Flow<UserSettings> = context.settingsDataStore.data.map { prefs ->
        UserSettings(
            hapticsEnabled = prefs[Keys.HAPTICS_ENABLED] ?: true,
            speakerTonesEnabled = prefs[Keys.SPEAKER_TONES_ENABLED] ?: true,
            ttsEnabled = prefs[Keys.TTS_ENABLED] ?: true,
            countEveryRepTts = prefs[Keys.COUNT_EVERY_REP_TTS] ?: false,
            speakerVolume = (prefs[Keys.SPEAKER_VOLUME] ?: 0.85f).coerceIn(0.2f, 1.0f),
            sensitivity = SensitivityLevel.fromNameOrDefault(prefs[Keys.SENSITIVITY]),
            autoAdvanceAfterRest = prefs[Keys.AUTO_ADVANCE_AFTER_REST] ?: true,
            sensorDebugOverlay = prefs[Keys.SENSOR_DEBUG_OVERLAY] ?: false,
            useSimulatedSensors = if (BuildConfig.DEBUG) {
                prefs[Keys.USE_SIMULATED_SENSORS] ?: false
            } else {
                false
            },
        ).also { cachedSettings = it }
    }

    fun latestSnapshot(): UserSettings = cachedSettings

    suspend fun setHapticsEnabled(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.HAPTICS_ENABLED] = enabled }
    }

    suspend fun setSpeakerTonesEnabled(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.SPEAKER_TONES_ENABLED] = enabled }
    }

    suspend fun setTtsEnabled(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.TTS_ENABLED] = enabled }
    }

    suspend fun setCountEveryRepTts(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.COUNT_EVERY_REP_TTS] = enabled }
    }

    suspend fun setSpeakerVolume(volume: Float) {
        context.settingsDataStore.edit { it[Keys.SPEAKER_VOLUME] = volume.coerceIn(0.2f, 1.0f) }
    }

    suspend fun setSensitivity(level: SensitivityLevel) {
        context.settingsDataStore.edit { it[Keys.SENSITIVITY] = level.name }
    }

    suspend fun setAutoAdvanceAfterRest(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.AUTO_ADVANCE_AFTER_REST] = enabled }
    }

    suspend fun setSensorDebugOverlay(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.SENSOR_DEBUG_OVERLAY] = enabled }
    }

    suspend fun setUseSimulatedSensors(enabled: Boolean) {
        if (!BuildConfig.DEBUG) return
        context.settingsDataStore.edit { it[Keys.USE_SIMULATED_SENSORS] = enabled }
    }
}
