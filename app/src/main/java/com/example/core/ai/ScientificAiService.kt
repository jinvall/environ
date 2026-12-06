package com.example.core.ai

import android.util.Log
import com.example.core.dsp.SpectrumResult
import com.example.core.model.AnomalyRecord
import com.example.core.model.AudioMetrics
import com.example.core.model.CorrelationRecord
import com.example.core.model.EnvironmentMetrics
import com.example.core.model.MagneticMetrics
import com.example.core.model.OrientationState
import com.example.core.model.SensorDescriptor
import com.example.core.settings.AiProviderType
import com.example.core.settings.AppSettings
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

data class ScientificContextSnapshot(
    val timestampMs: Long,
    val profileName: String,
    val orientation: OrientationState,
    val magnetic: MagneticMetrics,
    val environment: EnvironmentMetrics,
    val audio: AudioMetrics,
    val accelSpectrum: SpectrumResult?,
    val sensors: List<SensorDescriptor>,
    val anomalies: List<AnomalyRecord>,
    val correlations: List<CorrelationRecord>
)

sealed interface AiResponseChunk {
    data class Streaming(val partialText: String) : AiResponseChunk
    data class Completed(val fullText: String, val providerUsed: String) : AiResponseChunk
    data class Error(val message: String) : AiResponseChunk
}

/**
 * Modular, provider-independent Scientific Investigation Analyst.
 * Always provides a zero-network deterministic offline engine; optionally connects
 * to Firebase AI Logic (Gemini) or a user-configured HTTP provider ONLY when
 * explicit user consent is granted.
 */
class ScientificAiService {
    private val httpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(35, TimeUnit.SECONDS)
            .build()
    }

    private val systemPromptText = """
        You are ENVIRON's Scientific Instrumentation Analyst.
        Strict scientific rules:
        1. Reference ONLY the actual measurements, sensors, timestamps, and units provided in the telemetry snapshot.
        2. Explicitly label statements as MEASURED, DERIVED, INFERRED, or UNKNOWN.
        3. Never fabricate readings or claim definitive physical source identification (e.g., never say a magnetic spike is definitely a specific device; list plausible physical explanations and uncertainty).
        4. Note measurement limitations (e.g., magnetometer != RF spectrum; battery temp != room temp; correlation != causation).
        5. Keep answers concise, structured, and understandable to non-physicists without losing precision.
    """.trimIndent()

    private fun createGeminiModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            },
            systemInstruction = content { text(systemPromptText) }
        )

    private val primaryGemini by lazy {
        createGeminiModel("gemini-4-hydrogen", ThinkingLevel.LOW)
    }

    private val fallbackGemini by lazy {
        createGeminiModel("gemini-3.5-flash-lite", ThinkingLevel.MINIMAL)
    }

    fun analyzeQuestion(
        question: String,
        snapshot: ScientificContextSnapshot,
        settings: AppSettings
    ): Flow<AiResponseChunk> = flow {
        val provider = settings.aiProvider
        if (provider == AiProviderType.OFFLINE_DETERMINISTIC || !settings.cloudAiConsentGranted) {
            val offline = buildOfflineAnalysis(question, snapshot)
            val note = if (provider != AiProviderType.OFFLINE_DETERMINISTIC && !settings.cloudAiConsentGranted) {
                "[Cloud transmission paused: explicit consent not enabled in Settings. Using Offline Deterministic Engine.]\n\n"
            } else ""
            emit(AiResponseChunk.Completed(note + offline, "Offline Deterministic Engine"))
            return@flow
        }

        val structuredContext = formatTelemetryPrompt(question, snapshot)

        when (provider) {
            AiProviderType.FIREBASE_GEMINI -> {
                try {
                    val resultText = runWithGeminiFallback { model ->
                        val sb = StringBuilder()
                        model.generateContentStream(structuredContext).collect { chunk ->
                            val delta = chunk.text
                            if (!delta.isNullOrEmpty()) {
                                sb.append(delta)
                                emit(AiResponseChunk.Streaming(sb.toString()))
                            }
                        }
                        sb.toString()
                    }
                    if (resultText.isNotBlank()) {
                        emit(AiResponseChunk.Completed(resultText, "Gemini (Firebase AI Logic)"))
                    } else {
                        emit(AiResponseChunk.Error("Gemini returned an empty response."))
                    }
                } catch (e: TimeoutCancellationException) {
                    Log.e(TAG, "Gemini AI request timed out", e)
                    emit(AiResponseChunk.Error("Cloud AI request timed out. Switch to Offline Deterministic Engine or retry."))
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.e(TAG, "Gemini AI request failed", e)
                    emit(AiResponseChunk.Error(e.localizedMessage ?: "Firebase AI request failed."))
                }
            }
            AiProviderType.CUSTOM_HTTP -> {
                val endpoint = settings.customAiEndpoint.trim()
                if (endpoint.isEmpty()) {
                    emit(AiResponseChunk.Error("Custom AI endpoint URL is not configured in Settings."))
                    return@flow
                }
                try {
                    val reply = callCustomEndpoint(
                        endpoint = endpoint,
                        apiKey = settings.customAiApiKey.trim(),
                        model = settings.customAiModel.trim().ifBlank { "gpt-4o-mini" },
                        prompt = structuredContext
                    )
                    emit(AiResponseChunk.Completed(reply, "Custom Provider"))
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.e(TAG, "Custom AI provider failed", e)
                    emit(AiResponseChunk.Error(e.localizedMessage ?: "Custom AI request failed."))
                }
            }
            AiProviderType.OFFLINE_DETERMINISTIC -> {
                emit(AiResponseChunk.Completed(buildOfflineAnalysis(question, snapshot), "Offline Deterministic Engine"))
            }
        }
    }

    private suspend fun <T> runWithGeminiFallback(
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(25_000L) { block(primaryGemini) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary Gemini model timed out; falling back to gemini-3.5-flash-lite", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) throw e
            Log.w(TAG, "Primary Gemini model transient error; falling back", e)
        }
        return withTimeout(35_000L) { block(fallbackGemini) }
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val msg = e.message.orEmpty().lowercase()
            if ("app check" in msg || Regex("\\b(?:400|401|403)\\b").containsMatchIn(msg)) return false
            return Regex("\\b(?:429|503|504)\\b").containsMatchIn(msg) ||
                listOf("unavailable", "overloaded", "high demand", "quota", "rate limit", "too many requests").any { it in msg }
        }
        return false
    }

    private suspend fun callCustomEndpoint(
        endpoint: String,
        apiKey: String,
        model: String,
        prompt: String
    ): String = withContext(Dispatchers.IO) {
        val payload = JSONObject().apply {
            put("model", model)
            put("messages", JSONArray().apply {
                put(JSONObject().put("role", "system").put("content", systemPromptText))
                put(JSONObject().put("role", "user").put("content", prompt))
            })
        }
        val reqBuilder = Request.Builder()
            .url(endpoint)
            .post(payload.toString().toRequestBody("application/json".toMediaType()))
        if (apiKey.isNotEmpty()) {
            reqBuilder.addHeader("Authorization", "Bearer $apiKey")
        }
        httpClient.newCall(reqBuilder.build()).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) error("HTTP ${resp.code}: ${body.take(180)}")
            val json = JSONObject(body)
            json.getJSONArray("choices")
                .getJSONObject(0)
                .getJSONObject("message")
                .getString("content")
        }
    }

    fun buildOfflineAnalysis(question: String, s: ScientificContextSnapshot): String {
        val q = question.lowercase(Locale.US)
        val ts = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date(s.timestampMs))
        val sb = StringBuilder()
        sb.append("Deterministic Scientific Analysis @ $ts (Profile: ${s.profileName})\n\n")

        when {
            "magnetic" in q || "magnet" in q || "flux" in q -> {
                if (!s.magnetic.available) {
                    sb.append("[UNKNOWN] No magnetometer sensor is active or present on this hardware.\n")
                } else {
                    sb.append("[MEASURED] Magnetometer reads |B| = ${"%.2f".format(s.magnetic.totalMagnitudeUt)} µT ")
                    sb.append("(Bx=${"%.1f".format(s.magnetic.bxUt)}, By=${"%.1f".format(s.magnetic.byUt)}, Bz=${"%.1f".format(s.magnetic.bzUt)} µT).\n")
                    sb.append("[DERIVED] Long-term baseline is ${"%.2f".format(s.magnetic.baselineUt)} µT; orientation-independent delta is ${"%+.2f".format(s.magnetic.orientationIndependentDeltaUt)} µT.\n")
                    sb.append("[INFERRED] Possible causes for fluctuations include nearby permanent magnets, speakers, ferromagnetic structures, motors, or DC/low-frequency current in wiring.\n")
                    sb.append("Limitation: A magnetometer does not measure RF transmissions and cannot uniquely identify a source.")
                }
            }
            "frequency" in q || "hz" in q || "vibration" in q || "oscillation" in q || "audio" in q -> {
                val spec = s.accelSpectrum
                if (spec != null) {
                    sb.append("[DERIVED] Accelerometer FFT (Fs=${"%.1f".format(spec.effectiveSampleRateHz)} Hz, Nyquist=${"%.1f".format(spec.nyquistHz)} Hz, Δf=${"%.2f".format(spec.frequencyResolutionHz)} Hz): ")
                    sb.append("dominant peak at ${"%.2f".format(spec.dominantFrequencyHz)} Hz (amp ${"%.3f".format(spec.dominantMagnitude)} m/s²), spectral entropy ${"%.2f".format(spec.spectralEntropy)}.\n")
                    if (spec.harmonics.isNotEmpty()) {
                        sb.append("Harmonics detected at: ${spec.harmonics.joinToString { "${it.order}x=${"%.1f".format(it.frequencyHz)} Hz" }}.\n")
                    }
                }
                if (s.audio.isCapturing) {
                    sb.append("[MEASURED/DERIVED] Microphone RMS ${"%.1f".format(s.audio.relativeDbFs)} dBFS, dominant ${"%.1f".format(s.audio.dominantFrequencyHz)} Hz (${s.audio.classification}).\n")
                } else {
                    sb.append("[UNKNOWN] Microphone capture is inactive; enable Audio Lab to inspect acoustic frequencies.\n")
                }
                sb.append("[INFERRED] Periodic components may reflect mechanical vibration, motors, structural resonance, or acoustic tones. Signals above Nyquist (${"%.1f".format(spec?.nyquistHz ?: 0f)} Hz) could alias.")
            }
            "relat" in q || "correlat" in q || "both" in q -> {
                if (s.correlations.isEmpty()) {
                    sb.append("[DERIVED] No statistically significant cross-sensor correlations are currently active.\n")
                } else {
                    s.correlations.take(3).forEach { c ->
                        sb.append("[INFERRED] ${c.sensorA} ↔ ${c.sensorB} (conf ${(c.confidence * 100).toInt()}%, lag ${c.lagSamples} samples): ${c.summary}\n")
                        sb.append("Alternatives: ${c.alternativeExplanations.joinToString("; ")}.\n\n")
                    }
                }
                sb.append("Rule: Statistical correlation does not prove a common causal source.")
            }
            "unusual" in q || "anomal" in q || "chang" in q -> {
                if (s.anomalies.isEmpty()) {
                    sb.append("[DERIVED] No active statistical anomalies exceed the threshold. All monitored sensors remain near their ${s.profileName} baselines.\n")
                } else {
                    sb.append("[DERIVED] ${s.anomalies.size} recent anomaly events recorded:\n")
                    s.anomalies.take(4).forEach { a ->
                        sb.append("• [${a.severity.label}] ${a.sensorName}: peak ${"%.2f".format(a.peakValue)} ${a.unit} vs baseline ${"%.2f".format(a.baselineValue)} ${a.unit} (${"%.1f".format(a.deviationScore)}σ via ${a.algorithm}).\n")
                    }
                }
                sb.append("\n[MEASURED] Orientation: pitch ${"%.1f".format(s.orientation.pitchDeg)}°, roll ${"%.1f".format(s.orientation.rollDeg)}°, |a_lin|=${"%.2f".format(s.orientation.linearAccelDevice.magnitude())} m/s².")
            }
            else -> {
                sb.append("[MEASURED] Active hardware sensors: ${s.sensors.count { it.latestValues.isNotEmpty() }} of ${s.sensors.size} discovered.\n")
                sb.append("[DERIVED] Orientation (${s.orientation.sourceLabel}): pitch ${"%.1f".format(s.orientation.pitchDeg)}°, roll ${"%.1f".format(s.orientation.rollDeg)}°, heading ${"%.0f".format(s.orientation.headingDeg)}° (conf ${(s.orientation.confidence * 100).toInt()}%).\n")
                if (s.magnetic.available) {
                    sb.append("[MEASURED] Magnetic flux |B|=${"%.2f".format(s.magnetic.totalMagnitudeUt)} µT (Δ=${"%+.2f".format(s.magnetic.orientationIndependentDeltaUt)} µT vs baseline).\n")
                }
                s.environment.pressureHpa?.let {
                    sb.append("[MEASURED] Barometer ${"%.2f".format(it)} hPa (${s.environment.pressureTrendLabel}).\n")
                }
                s.environment.illuminanceLux?.let {
                    sb.append("[MEASURED] Ambient light ${"%.1f".format(it)} lx.\n")
                }
                if (s.anomalies.isNotEmpty()) {
                    sb.append("[DERIVED] Latest anomaly: ${s.anomalies.first().sensorName} (${s.anomalies.first().severity.label}).\n")
                }
                sb.append("\nAdditional measurements that could help: enable Audio Lab for acoustic spectrum correlation or GNSS Positioning for local geomagnetic declination.")
            }
        }
        return sb.toString().trim()
    }

    private fun formatTelemetryPrompt(question: String, s: ScientificContextSnapshot): String {
        val ts = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date(s.timestampMs))
        return buildString {
            appendLine("Question: $question")
            appendLine("Snapshot Timestamp: $ts | Profile: ${s.profileName}")
            appendLine("Orientation (${s.orientation.sourceLabel}, conf ${(s.orientation.confidence * 100).toInt()}%): pitch=${"%.1f".format(s.orientation.pitchDeg)}°, roll=${"%.1f".format(s.orientation.rollDeg)}°, yaw=${"%.1f".format(s.orientation.yawDeg)}°, heading=${"%.1f".format(s.orientation.headingDeg)}°")
            appendLine("Motion: |a_lin|=${"%.3f".format(s.orientation.linearAccelDevice.magnitude())} m/s², |g|=${"%.3f".format(s.orientation.gravityDevice.magnitude())} m/s², |ω|=${"%.3f".format(s.orientation.angularVelocityRadS.magnitude())} rad/s")
            appendLine("Magnetometer: available=${s.magnetic.available}, |B|=${"%.2f".format(s.magnetic.totalMagnitudeUt)} µT, baseline=${"%.2f".format(s.magnetic.baselineUt)} µT, delta=${"%+.2f".format(s.magnetic.orientationIndependentDeltaUt)} µT, cal=${s.magnetic.calibrationQuality}")
            appendLine("Environment: pressure=${s.environment.pressureHpa ?: "unavailable"} hPa (${s.environment.pressureTrendLabel}), lux=${s.environment.illuminanceLux ?: "unavailable"}, ambientTemp=${s.environment.ambientTempC ?: "unavailable"}°C, batteryTemp=${s.environment.batteryTempC ?: "unavailable"}°C")
            s.accelSpectrum?.let {
                appendLine("Accel FFT: Fs=${"%.1f".format(it.effectiveSampleRateHz)} Hz, Nyquist=${"%.1f".format(it.nyquistHz)} Hz, dominant=${"%.2f".format(it.dominantFrequencyHz)} Hz, entropy=${"%.2f".format(it.spectralEntropy)}")
            }
            appendLine("Audio: capturing=${s.audio.isCapturing}, rmsDb=${"%.1f".format(s.audio.relativeDbFs)} dBFS, domHz=${"%.1f".format(s.audio.dominantFrequencyHz)} Hz, class=${s.audio.classification}")
            appendLine("Recent Anomalies (${s.anomalies.size}): ${s.anomalies.take(5).joinToString(" | ") { "${it.sensorName} ${it.severity.label} peak=${"%.2f".format(it.peakValue)}${it.unit} base=${"%.2f".format(it.baselineValue)} (${it.algorithm})" }}")
            appendLine("Recent Correlations (${s.correlations.size}): ${s.correlations.take(3).joinToString(" | ") { "${it.sensorA}<->${it.sensorB} conf=${"%.2f".format(it.confidence)}: ${it.summary}" }}")
        }
    }

    companion object {
        private const val TAG = "ScientificAiService"
    }
}
