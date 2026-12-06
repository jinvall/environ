package com.example.core.settings

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.core.dsp.WindowType
import com.example.core.model.FusionAlgorithm
import com.example.core.model.SamplingMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "environ_settings")

enum class AiProviderType(val label: String) {
    OFFLINE_DETERMINISTIC("Offline Deterministic Engine"),
    FIREBASE_GEMINI("Gemini via Firebase AI Logic (Opt-In)"),
    CUSTOM_HTTP("Custom Provider Endpoint (Opt-In)")
}

data class AppSettings(
    val samplingMode: SamplingMode = SamplingMode.BALANCED,
    val customDelayMs: Int = 20,
    val activeProfileName: String = "Indoor Room",
    val fusionAlgorithm: FusionAlgorithm = FusionAlgorithm.ANDROID_ROTATION_VECTOR,
    val fftWindow: WindowType = WindowType.HANN,
    val fftSize: Int = 256,
    val anomalyZThreshold: Float = 2.8f,
    val audioSampleRateHz: Int = 44100,
    val darkTheme: Boolean = true,
    val highContrastReadouts: Boolean = false,
    val backgroundMonitoringEnabled: Boolean = false,
    val aiProvider: AiProviderType = AiProviderType.OFFLINE_DETERMINISTIC,
    val cloudAiConsentGranted: Boolean = false,
    val customAiEndpoint: String = "",
    val customAiModel: String = "",
    val customAiApiKey: String = "",
    val externalWeatherEnabled: Boolean = false,
    val retentionDays: Int = 30,
    val narrativeRefreshSec: Int = 10
)

class SettingsRepository(private val context: Context) {
    private object Keys {
        val SAMPLING_MODE = stringPreferencesKey("sampling_mode")
        val CUSTOM_DELAY_MS = intPreferencesKey("custom_delay_ms")
        val ACTIVE_PROFILE = stringPreferencesKey("active_profile")
        val FUSION_ALGO = stringPreferencesKey("fusion_algo")
        val FFT_WINDOW = stringPreferencesKey("fft_window")
        val FFT_SIZE = intPreferencesKey("fft_size")
        val ANOMALY_Z = floatPreferencesKey("anomaly_z")
        val AUDIO_RATE = intPreferencesKey("audio_rate")
        val DARK_THEME = booleanPreferencesKey("dark_theme")
        val HIGH_CONTRAST = booleanPreferencesKey("high_contrast")
        val BG_MONITORING = booleanPreferencesKey("bg_monitoring")
        val AI_PROVIDER = stringPreferencesKey("ai_provider")
        val CLOUD_AI_CONSENT = booleanPreferencesKey("cloud_ai_consent")
        val CUSTOM_AI_ENDPOINT = stringPreferencesKey("custom_ai_endpoint")
        val CUSTOM_AI_MODEL = stringPreferencesKey("custom_ai_model")
        val CUSTOM_AI_KEY = stringPreferencesKey("custom_ai_key")
        val EXTERNAL_WEATHER = booleanPreferencesKey("external_weather")
        val RETENTION_DAYS = intPreferencesKey("retention_days")
        val NARRATIVE_REFRESH_SEC = intPreferencesKey("narrative_refresh_sec")
    }

    val settingsFlow: Flow<AppSettings> = context.dataStore.data.map { prefs ->
        AppSettings(
            samplingMode = prefs[Keys.SAMPLING_MODE]?.let { runCatching { SamplingMode.valueOf(it) }.getOrNull() } ?: SamplingMode.BALANCED,
            customDelayMs = prefs[Keys.CUSTOM_DELAY_MS] ?: 20,
            activeProfileName = prefs[Keys.ACTIVE_PROFILE] ?: "Indoor Room",
            fusionAlgorithm = prefs[Keys.FUSION_ALGO]?.let { runCatching { FusionAlgorithm.valueOf(it) }.getOrNull() } ?: FusionAlgorithm.ANDROID_ROTATION_VECTOR,
            fftWindow = prefs[Keys.FFT_WINDOW]?.let { runCatching { WindowType.valueOf(it) }.getOrNull() } ?: WindowType.HANN,
            fftSize = prefs[Keys.FFT_SIZE] ?: 256,
            anomalyZThreshold = prefs[Keys.ANOMALY_Z] ?: 2.8f,
            audioSampleRateHz = prefs[Keys.AUDIO_RATE] ?: 44100,
            darkTheme = prefs[Keys.DARK_THEME] ?: true,
            highContrastReadouts = prefs[Keys.HIGH_CONTRAST] ?: false,
            backgroundMonitoringEnabled = prefs[Keys.BG_MONITORING] ?: false,
            aiProvider = prefs[Keys.AI_PROVIDER]?.let { runCatching { AiProviderType.valueOf(it) }.getOrNull() } ?: AiProviderType.OFFLINE_DETERMINISTIC,
            cloudAiConsentGranted = prefs[Keys.CLOUD_AI_CONSENT] ?: false,
            customAiEndpoint = prefs[Keys.CUSTOM_AI_ENDPOINT] ?: "",
            customAiModel = prefs[Keys.CUSTOM_AI_MODEL] ?: "",
            customAiApiKey = prefs[Keys.CUSTOM_AI_KEY] ?: "",
            externalWeatherEnabled = prefs[Keys.EXTERNAL_WEATHER] ?: false,
            retentionDays = prefs[Keys.RETENTION_DAYS] ?: 30,
            narrativeRefreshSec = prefs[Keys.NARRATIVE_REFRESH_SEC] ?: 10
        )
    }

    suspend fun update(transform: (AppSettings) -> AppSettings) {
        context.dataStore.edit { prefs ->
            val current = AppSettings(
                samplingMode = prefs[Keys.SAMPLING_MODE]?.let { runCatching { SamplingMode.valueOf(it) }.getOrNull() } ?: SamplingMode.BALANCED,
                customDelayMs = prefs[Keys.CUSTOM_DELAY_MS] ?: 20,
                activeProfileName = prefs[Keys.ACTIVE_PROFILE] ?: "Indoor Room",
                fusionAlgorithm = prefs[Keys.FUSION_ALGO]?.let { runCatching { FusionAlgorithm.valueOf(it) }.getOrNull() } ?: FusionAlgorithm.ANDROID_ROTATION_VECTOR,
                fftWindow = prefs[Keys.FFT_WINDOW]?.let { runCatching { WindowType.valueOf(it) }.getOrNull() } ?: WindowType.HANN,
                fftSize = prefs[Keys.FFT_SIZE] ?: 256,
                anomalyZThreshold = prefs[Keys.ANOMALY_Z] ?: 2.8f,
                audioSampleRateHz = prefs[Keys.AUDIO_RATE] ?: 44100,
                darkTheme = prefs[Keys.DARK_THEME] ?: true,
                highContrastReadouts = prefs[Keys.HIGH_CONTRAST] ?: false,
                backgroundMonitoringEnabled = prefs[Keys.BG_MONITORING] ?: false,
                aiProvider = prefs[Keys.AI_PROVIDER]?.let { runCatching { AiProviderType.valueOf(it) }.getOrNull() } ?: AiProviderType.OFFLINE_DETERMINISTIC,
                cloudAiConsentGranted = prefs[Keys.CLOUD_AI_CONSENT] ?: false,
                customAiEndpoint = prefs[Keys.CUSTOM_AI_ENDPOINT] ?: "",
                customAiModel = prefs[Keys.CUSTOM_AI_MODEL] ?: "",
                customAiApiKey = prefs[Keys.CUSTOM_AI_KEY] ?: "",
                externalWeatherEnabled = prefs[Keys.EXTERNAL_WEATHER] ?: false,
                retentionDays = prefs[Keys.RETENTION_DAYS] ?: 30,
                narrativeRefreshSec = prefs[Keys.NARRATIVE_REFRESH_SEC] ?: 10
            )
            val next = transform(current)
            prefs[Keys.SAMPLING_MODE] = next.samplingMode.name
            prefs[Keys.CUSTOM_DELAY_MS] = next.customDelayMs
            prefs[Keys.ACTIVE_PROFILE] = next.activeProfileName
            prefs[Keys.FUSION_ALGO] = next.fusionAlgorithm.name
            prefs[Keys.FFT_WINDOW] = next.fftWindow.name
            prefs[Keys.FFT_SIZE] = next.fftSize
            prefs[Keys.ANOMALY_Z] = next.anomalyZThreshold
            prefs[Keys.AUDIO_RATE] = next.audioSampleRateHz
            prefs[Keys.DARK_THEME] = next.darkTheme
            prefs[Keys.HIGH_CONTRAST] = next.highContrastReadouts
            prefs[Keys.BG_MONITORING] = next.backgroundMonitoringEnabled
            prefs[Keys.AI_PROVIDER] = next.aiProvider.name
            prefs[Keys.CLOUD_AI_CONSENT] = next.cloudAiConsentGranted
            prefs[Keys.CUSTOM_AI_ENDPOINT] = next.customAiEndpoint
            prefs[Keys.CUSTOM_AI_MODEL] = next.customAiModel
            prefs[Keys.CUSTOM_AI_KEY] = next.customAiApiKey
            prefs[Keys.EXTERNAL_WEATHER] = next.externalWeatherEnabled
            prefs[Keys.RETENTION_DAYS] = next.retentionDays
            prefs[Keys.NARRATIVE_REFRESH_SEC] = next.narrativeRefreshSec
        }
    }

    suspend fun restoreDefaults() {
        context.dataStore.edit { it.clear() }
    }
}
