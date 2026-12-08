package com.example.core.sensor

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import com.example.core.model.ToneGeneratorState
import com.example.core.model.WaveformType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.random.Random

/**
 * Continuous phase-coherent audio signal synthesizer built on Android AudioTrack (MODE_STREAM).
 * Supports Sine, Square, Triangle, Sawtooth, White Noise, and Linear Frequency Chirp sweep
 * for acoustic physics experiments (Doppler, Resonance, Standing Waves, Acoustic Stimulus).
 */
class ToneGeneratorEngine {
    private val _state = MutableStateFlow(ToneGeneratorState())
    val state: StateFlow<ToneGeneratorState> = _state.asStateFlow()

    private var job: Job? = null
    private var audioTrack: AudioTrack? = null

    fun updateConfig(
        waveform: WaveformType? = null,
        frequencyHz: Float? = null,
        sweepEndHz: Float? = null,
        sweepPeriodSec: Float? = null,
        amplitude: Float? = null
    ) {
        val cur = _state.value
        _state.value = cur.copy(
            waveform = waveform ?: cur.waveform,
            frequencyHz = (frequencyHz ?: cur.frequencyHz).coerceIn(20f, 18000f),
            sweepEndHz = (sweepEndHz ?: cur.sweepEndHz).coerceIn(20f, 18000f),
            sweepPeriodSec = (sweepPeriodSec ?: cur.sweepPeriodSec).coerceIn(0.5f, 30f),
            amplitude = (amplitude ?: cur.amplitude).coerceIn(0f, 1f)
        )
    }

    fun start(scope: CoroutineScope) {
        if (job?.isActive == true) return
        val sr = _state.value.sampleRateHz
        val minBuf = AudioTrack.getMinBufferSize(
            sr,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(4096)

        val track = runCatching {
            AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(sr)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setBufferSizeInBytes(minBuf)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()
        }.getOrNull() ?: return

        if (track.state != AudioTrack.STATE_INITIALIZED) {
            runCatching { track.release() }
            return
        }

        audioTrack = track
        runCatching { track.play() }
        _state.value = _state.value.copy(isPlaying = true)

        job = scope.launch(Dispatchers.IO) {
            val chunkSize = 1024
            val buffer = ShortArray(chunkSize)
            var phase = 0.0 // normalized cycle [0, 1)
            var chirpElapsed = 0.0
            val twoPi = 2.0 * PI
            val dt = 1.0 / sr

            while (isActive) {
                val cfg = _state.value
                val amp = (cfg.amplitude * 28000f).toDouble()
                val baseFreq = cfg.frequencyHz.toDouble()
                val sweepEnd = cfg.sweepEndHz.toDouble()
                val sweepDur = cfg.sweepPeriodSec.toDouble().coerceAtLeast(0.5)

                for (i in 0 until chunkSize) {
                    val instFreq = if (cfg.waveform == WaveformType.CHIRP) {
                        val frac = (chirpElapsed % sweepDur) / sweepDur
                        chirpElapsed += dt
                        baseFreq + (sweepEnd - baseFreq) * frac
                    } else {
                        baseFreq
                    }
                    phase = (phase + instFreq * dt) % 1.0

                    val rawNorm = when (cfg.waveform) {
                        WaveformType.SINE, WaveformType.CHIRP -> sin(twoPi * phase)
                        WaveformType.SQUARE -> if (phase < 0.5) 1.0 else -1.0
                        WaveformType.TRIANGLE -> 1.0 - 4.0 * abs(phase - 0.5)
                        WaveformType.SAWTOOTH -> 2.0 * phase - 1.0
                        WaveformType.WHITE_NOISE -> Random.nextDouble(-1.0, 1.0)
                    }
                    buffer[i] = (rawNorm * amp).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
                }
                val written = runCatching { track.write(buffer, 0, chunkSize) }.getOrDefault(-1)
                if (written < 0) break
            }
        }
    }

    fun stop() {
        job?.cancel()
        job = null
        runCatching {
            audioTrack?.pause()
            audioTrack?.flush()
            audioTrack?.stop()
            audioTrack?.release()
        }
        audioTrack = null
        _state.value = _state.value.copy(isPlaying = false)
    }
}
