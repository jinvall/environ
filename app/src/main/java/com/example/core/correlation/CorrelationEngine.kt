package com.example.core.correlation

import com.example.core.dsp.SpectrumResult
import com.example.core.model.AnomalyRecord
import com.example.core.model.CorrelationRecord
import com.example.core.model.EvidenceCategory
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Multi-sensor correlation engine:
 * - Pearson correlation
 * - Lagged cross-correlation
 * - Frequency-domain peak coincidence
 * - Temporal anomaly clustering
 * Always distinguishes correlation from causation.
 */
object CorrelationEngine {

    fun pearsonCorrelation(a: FloatArray, b: FloatArray): Float {
        val n = minOf(a.size, b.size)
        if (n < 6) return 0f
        val sliceA = if (a.size > n) a.copyOfRange(a.size - n, a.size) else a
        val sliceB = if (b.size > n) b.copyOfRange(b.size - n, b.size) else b

        val meanA = sliceA.average()
        val meanB = sliceB.average()
        var num = 0.0
        var denA = 0.0
        var denB = 0.0
        for (i in 0 until n) {
            val da = sliceA[i] - meanA
            val db = sliceB[i] - meanB
            num += da * db
            denA += da * da
            denB += db * db
        }
        val denom = sqrt(denA * denB)
        return if (denom < 1e-9) 0f else (num / denom).toFloat().coerceIn(-1f, 1f)
    }

    /**
     * Computes maximum normalized cross-correlation and sample lag within [-maxLag, +maxLag].
     */
    fun crossCorrelationPeak(a: FloatArray, b: FloatArray, maxLag: Int = 8): Pair<Float, Int> {
        val n = minOf(a.size, b.size)
        if (n < maxLag * 2 + 4) return pearsonCorrelation(a, b) to 0
        val sa = if (a.size > n) a.copyOfRange(a.size - n, a.size) else a
        val sb = if (b.size > n) b.copyOfRange(b.size - n, b.size) else b

        val meanA = sa.average()
        val meanB = sb.average()
        var stdA = 0.0
        var stdB = 0.0
        for (i in 0 until n) {
            stdA += (sa[i] - meanA) * (sa[i] - meanA)
            stdB += (sb[i] - meanB) * (sb[i] - meanB)
        }
        val denom = sqrt(stdA * stdB)
        if (denom < 1e-9) return 0f to 0

        var bestCorr = 0f
        var bestLag = 0
        for (lag in -maxLag..maxLag) {
            var sum = 0.0
            for (i in 0 until n) {
                val j = i + lag
                if (j in 0 until n) {
                    sum += (sa[i] - meanA) * (sb[j] - meanB)
                }
            }
            val r = (sum / denom).toFloat().coerceIn(-1f, 1f)
            if (abs(r) > abs(bestCorr)) {
                bestCorr = r
                bestLag = lag
            }
        }
        return bestCorr to bestLag
    }

    fun evaluateMultiSensorCorrelations(
        timestampMs: Long,
        accelMag: FloatArray,
        gyroMag: FloatArray,
        magTotal: FloatArray,
        lux: FloatArray,
        accelSpectrum: SpectrumResult?,
        audioSpectrum: SpectrumResult?,
        recentAnomalies: List<AnomalyRecord>
    ): List<CorrelationRecord> {
        val results = mutableListOf<CorrelationRecord>()

        // 1. Accel vs Gyro correlation (rotational + translational motion coupling)
        val (rAG, lagAG) = crossCorrelationPeak(accelMag, gyroMag)
        if (abs(rAG) >= 0.55f) {
            results.add(
                CorrelationRecord(
                    id = "corr_ag_$timestampMs",
                    timestampMs = timestampMs,
                    sensorA = "Accelerometer |a|",
                    sensorB = "Gyroscope |ω|",
                    pearsonR = pearsonCorrelation(accelMag, gyroMag),
                    crossCorrPeak = rAG,
                    lagSamples = lagAG,
                    spectralOverlapHz = null,
                    confidence = abs(rAG).coerceIn(0.4f, 0.95f),
                    summary = "Linear acceleration and angular velocity exhibit strong temporal coupling (r=${"%.2f".format(rAG)}).",
                    alternativeExplanations = listOf(
                        "Hand-held movement or physical rotation of the smartphone",
                        "External multi-axis mechanical vibration affecting the chassis"
                    ),
                    evidenceCategory = EvidenceCategory.INFERRED
                )
            )
        }

        // 2. Magnetometer vs Accelerometer/Gyroscope (e.g. phone moved near magnetic source OR vibrating motor)
        val (rAM, lagAM) = crossCorrelationPeak(accelMag, magTotal)
        if (abs(rAM) >= 0.52f) {
            results.add(
                CorrelationRecord(
                    id = "corr_am_$timestampMs",
                    timestampMs = timestampMs,
                    sensorA = "Magnetometer |B|",
                    sensorB = "Accelerometer |a|",
                    pearsonR = pearsonCorrelation(accelMag, magTotal),
                    crossCorrPeak = rAM,
                    lagSamples = lagAM,
                    spectralOverlapHz = null,
                    confidence = abs(rAM).coerceIn(0.4f, 0.92f),
                    summary = "Magnetic field strength varied alongside physical acceleration (r=${"%.2f".format(rAM)}).",
                    alternativeExplanations = listOf(
                        "Moving the device through a spatially non-uniform magnetic field near metal or electronics",
                        "Electromechanical motor/speaker producing both vibration and stray magnetic flux",
                        "Coincidental timing without shared physical cause"
                    ),
                    evidenceCategory = EvidenceCategory.INFERRED
                )
            )
        }

        // 3. Frequency-domain overlap between Acoustic spectrum and Mechanical vibration spectrum
        if (accelSpectrum != null && audioSpectrum != null &&
            accelSpectrum.dominantFrequencyHz > 2f && audioSpectrum.dominantFrequencyHz > 2f &&
            accelSpectrum.dominantMagnitude > 0.03f && audioSpectrum.rms > 0.01f
        ) {
            val fAcc = accelSpectrum.dominantFrequencyHz
            val fAud = audioSpectrum.dominantFrequencyHz
            if (abs(fAcc - fAud) <= maxOf(2.5f, fAcc * 0.08f)) {
                results.add(
                    CorrelationRecord(
                        id = "corr_spec_$timestampMs",
                        timestampMs = timestampMs,
                        sensorA = "Accelerometer Spectrum",
                        sensorB = "Microphone Spectrum",
                        pearsonR = 0f,
                        crossCorrPeak = 0.85f,
                        lagSamples = 0,
                        spectralOverlapHz = (fAcc + fAud) * 0.5f,
                        confidence = 0.78f,
                        summary = "Acoustic signal (${"%.1f".format(fAud)} Hz) and accelerometer vibration (${"%.1f".format(fAcc)} Hz) share a similar periodic frequency.",
                        alternativeExplanations = listOf(
                            "A common vibrating mechanical or acoustic source exciting both air and surface",
                            "Independent tonal sources happening to operate near the same frequency"
                        ),
                        evidenceCategory = EvidenceCategory.INFERRED
                    )
                )
            }
        }

        // 4. Temporal coincidence clustering across recent anomalies (within 5 seconds)
        val recentWindow = recentAnomalies.filter { timestampMs - it.startTimeMs in 0L..5_000L }
        val distinctSensors = recentWindow.map { it.sensorName }.distinct()
        if (distinctSensors.size >= 2 && results.isEmpty()) {
            results.add(
                CorrelationRecord(
                    id = "corr_cluster_$timestampMs",
                    timestampMs = timestampMs,
                    sensorA = distinctSensors[0],
                    sensorB = distinctSensors[1],
                    pearsonR = pearsonCorrelation(accelMag, lux),
                    crossCorrPeak = 0.65f,
                    lagSamples = 0,
                    spectralOverlapHz = null,
                    confidence = 0.62f,
                    summary = "Temporal coincidence: ${distinctSensors.joinToString(" & ")} registered anomalies within 5 seconds.",
                    alternativeExplanations = listOf(
                        "Shared environmental transition (e.g., entering/exiting a space or handling device)",
                        "Independent events occurring close in time"
                    ),
                    evidenceCategory = EvidenceCategory.INFERRED
                )
            )
        }

        return results
    }
}
