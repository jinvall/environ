package com.example.core.analytics

import com.example.core.dsp.DspEngine
import com.example.core.dsp.WindowType
import com.example.core.model.CustomExperimentConfig
import com.example.core.model.ExperimentAnalysisMode
import com.example.core.model.ExperimentMetricReadout
import com.example.core.model.ExperimentSamplePoint
import com.example.core.model.WaveformType
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sqrt
import kotlin.math.tan

data class AutocorrelationResult(
    val periodSec: Float,
    val frequencyHz: Float,
    val confidence: Float,
    val curve: List<Float>
)

data class DopplerResult(
    val peakFreqHz: Float,
    val deltaHz: Float,
    val radialVelocityMs: Float
)

data class PendulumResult(
    val periodSec: Float,
    val frequencyHz: Float,
    val gravityMs2: Float,
    val errorFromStdPct: Float,
    val cycleCount: Int
)

data class SpringResult(
    val frequencyHz: Float,
    val periodSec: Float,
    val dampingRatio: Float,
    val springConstantNm: Float,
    val peakCount: Int
)

data class LinearRegressionResult(
    val slope: Float,
    val intercept: Float,
    val rSquared: Float
)

data class CustomAnalysisResult(
    val derivedSeries: List<Float>,
    val xyPoints: List<Pair<Float, Float>>,
    val regression: LinearRegressionResult?,
    val eventTimestampsSec: List<Float>,
    val metrics: List<ExperimentMetricReadout>,
    val headline: String
)

/**
 * Pure scientific physics & custom-experiment processing engine replicating phyphox analysis modules.
 */
object PhysicsExperimentEngine {

    /**
     * Normalized time-domain autocorrelation R(tau)/R(0) for periodic motion & pitch detection.
     */
    fun computeNormalizedAutocorrelation(
        samples: FloatArray,
        sampleRateHz: Float,
        minFreqHz: Float = 0.25f,
        maxFreqHz: Float = 2000f
    ): AutocorrelationResult? {
        if (samples.size < 16 || sampleRateHz <= 0f) return null
        val n = samples.size
        val mean = samples.average().toFloat()
        val centered = FloatArray(n) { samples[it] - mean }

        var r0 = 0.0
        for (i in 0 until n) r0 += centered[i] * centered[i]
        if (r0 < 1e-8) return null

        val minLag = max(2, (sampleRateHz / maxFreqHz.coerceAtLeast(0.1f)).toInt())
        val maxLag = minOf(n / 2, (sampleRateHz / minFreqHz.coerceAtLeast(0.05f)).toInt())
        if (maxLag <= minLag) return null

        val rNorm = FloatArray(maxLag + 1)
        rNorm[0] = 1f
        for (lag in 1..maxLag) {
            var sum = 0.0
            val count = n - lag
            for (i in 0 until count) {
                sum += centered[i] * centered[i + lag]
            }
            // Scale by unbiased factor for fair comparison across lags
            val scale = n.toDouble() / max(1, count)
            rNorm[lag] = ((sum / r0) * scale).toFloat().coerceIn(-1f, 1f)
        }

        // Skip first negative crossing or trough so we don't pick lag=minLag on slow decay
        var startSearch = minLag
        while (startSearch < maxLag - 1 && rNorm[startSearch] > 0.2f && rNorm[startSearch] > rNorm[startSearch - 1]) {
            startSearch++
        }
        // Actually wait for trough below 0.35 or local minimum before first true positive peak
        var passedZeroOrTrough = false
        for (lag in minLag until maxLag) {
            if (rNorm[lag] <= 0.15f) passedZeroOrTrough = true
            if (passedZeroOrTrough && rNorm[lag] > 0.25f) {
                startSearch = lag
                break
            }
        }

        var bestLag = -1
        var bestVal = -1f
        for (lag in max(minLag, startSearch) until maxLag) {
            if (rNorm[lag] > bestVal && rNorm[lag] >= rNorm[lag - 1] && rNorm[lag] >= rNorm[lag + 1]) {
                bestVal = rNorm[lag]
                bestLag = lag
            }
        }
        if (bestLag < 0) {
            // fallback argmax beyond minLag
            for (lag in minLag..maxLag) {
                if (rNorm[lag] > bestVal) {
                    bestVal = rNorm[lag]
                    bestLag = lag
                }
            }
        }
        if (bestLag <= 0) return null

        // Parabolic sub-sample refinement
        val refinedLag = if (bestLag in 1 until maxLag) {
            val y1 = rNorm[bestLag - 1]
            val y2 = rNorm[bestLag]
            val y3 = rNorm[bestLag + 1]
            val denom = 2f * (2f * y2 - y1 - y3)
            val delta = if (abs(denom) > 1e-6f) ((y3 - y1) / denom).coerceIn(-0.5f, 0.5f) else 0f
            bestLag + delta
        } else {
            bestLag.toFloat()
        }

        val periodSec = refinedLag / sampleRateHz
        val freqHz = if (periodSec > 1e-5f) 1f / periodSec else 0f
        val curveStart = max(0, minLag - 1)
        return AutocorrelationResult(
            periodSec = periodSec,
            frequencyHz = freqHz,
            confidence = bestVal.coerceIn(0f, 1f),
            curve = rNorm.slice(curveStart..maxLag)
        )
    }

    /**
     * Acoustic Doppler velocity estimate: v = c * (f - f0) / f0 (positive = approaching).
     */
    fun computeDoppler(
        peakFreqHz: Float,
        baseFreqHz: Float,
        speedOfSoundMs: Float = 343.2f
    ): DopplerResult {
        val f0 = baseFreqHz.coerceAtLeast(10f)
        val delta = peakFreqHz - f0
        val v = speedOfSoundMs * (delta / f0)
        return DopplerResult(peakFreqHz, delta, v)
    }

    /**
     * Simple pendulum empirical gravity estimate g = 4 * pi^2 * L / T^2 using rising zero-crossings
     * with autocorrelation verification.
     */
    fun analyzePendulum(
        points: List<ExperimentSamplePoint>,
        lengthMeters: Float
    ): PendulumResult? {
        if (points.size < 16 || lengthMeters <= 0.01f) return null
        val values = points.map { it.valA }
        val mean = values.average().toFloat()
        val centered = values.map { it - mean }

        // Detect rising zero-crossings with hysteresis
        val amp = (centered.maxOrNull() ?: 0f) - (centered.minOrNull() ?: 0f)
        if (amp < 0.02f) return null
        val hyst = amp * 0.12f
        val crossings = mutableListOf<Float>()
        var armed = centered.first() < -hyst
        for (i in 1 until points.size) {
            val prev = centered[i - 1]
            val cur = centered[i]
            if (!armed && cur < -hyst) {
                armed = true
            } else if (armed && prev < 0f && cur >= 0f) {
                val frac = if (abs(cur - prev) > 1e-5f) (-prev / (cur - prev)).coerceIn(0f, 1f) else 0f
                val tCross = points[i - 1].tSec + frac * (points[i].tSec - points[i - 1].tSec)
                if (crossings.isEmpty() || (tCross - crossings.last()) > 0.25f) {
                    crossings.add(tCross)
                    armed = false
                }
            }
        }

        val periodSec: Float
        val cycles: Int
        if (crossings.size >= 2) {
            val periods = (1 until crossings.size).map { crossings[it] - crossings[it - 1] }.filter { it in 0.2f..15f }
            if (periods.isEmpty()) return null
            periodSec = periods.average().toFloat()
            cycles = periods.size
        } else {
            // Fallback to autocorrelation over elapsed span
            val dtTotal = (points.last().tSec - points.first().tSec).coerceAtLeast(0.1f)
            val fs = (points.size - 1) / dtTotal
            val auto = computeNormalizedAutocorrelation(centered.toFloatArray(), fs, minFreqHz = 0.15f, maxFreqHz = 4.5f)
                ?: return null
            periodSec = auto.periodSec
            cycles = 1
        }
        if (periodSec <= 0.15f) return null
        val freq = 1f / periodSec
        val g = (4.0 * PI * PI * lengthMeters / (periodSec * periodSec)).toFloat()
        val errPct = abs(g - 9.80665f) / 9.80665f * 100f
        return PendulumResult(periodSec, freq, g, errPct, cycles)
    }

    /**
     * Harmonic spring oscillator analyzer: natural frequency f0, logarithmic decrement damping ratio zeta,
     * and stiffness k = m * (2 * pi * f0)^2.
     */
    fun analyzeSpringOscillator(
        points: List<ExperimentSamplePoint>,
        massKg: Float
    ): SpringResult? {
        if (points.size < 16 || massKg <= 0.001f) return null
        val dtTotal = (points.last().tSec - points.first().tSec).coerceAtLeast(0.1f)
        val fs = (points.size - 1) / dtTotal
        val mean = points.map { it.valA }.average().toFloat()
        val centered = FloatArray(points.size) { points[it].valA - mean }

        // Local positive peaks above 15% of max excursion
        val maxAbs = centered.maxOfOrNull { abs(it) } ?: 0f
        if (maxAbs < 0.04f) return null
        val minPeak = maxAbs * 0.15f
        val peakTimes = mutableListOf<Float>()
        val peakVals = mutableListOf<Float>()
        for (i in 1 until centered.lastIndex) {
            val v = centered[i]
            if (v > minPeak && v >= centered[i - 1] && v > centered[i + 1]) {
                if (peakTimes.isEmpty() || points[i].tSec - peakTimes.last() > 0.12f) {
                    peakTimes.add(points[i].tSec)
                    peakVals.add(v)
                }
            }
        }

        val freqHz: Float
        val periodSec: Float
        if (peakTimes.size >= 3) {
            val diffs = (1 until peakTimes.size).map { peakTimes[it] - peakTimes[it - 1] }.filter { it in 0.08f..10f }
            if (diffs.isNotEmpty()) {
                periodSec = diffs.average().toFloat()
                freqHz = 1f / periodSec
            } else {
                val auto = computeNormalizedAutocorrelation(centered, fs, 0.2f, 15f) ?: return null
                periodSec = auto.periodSec
                freqHz = auto.frequencyHz
            }
        } else {
            val spec = DspEngine.analyzeSpectrum(centered, fs, WindowType.HANN)
            if (spec.dominantFrequencyHz < 0.15f) return null
            freqHz = spec.dominantFrequencyHz
            periodSec = 1f / freqHz
        }

        // Logarithmic decrement over first vs later positive peaks
        var zeta = 0f
        if (peakVals.size >= 3 && peakVals.first() > peakVals.last() && peakVals.last() > 1e-4f) {
            val spanN = (peakVals.size - 1).toFloat()
            val delta = ln(peakVals.first() / peakVals.last()) / spanN
            if (delta > 0f) {
                zeta = (delta / sqrt((4.0 * PI * PI).toFloat() + delta * delta)).coerceIn(0f, 1f)
            }
        }

        val omega = (2.0 * PI * freqHz).toFloat()
        val k = massKg * omega * omega
        return SpringResult(freqHz, periodSec, zeta, k, peakVals.size)
    }

    /**
     * Ordinary least squares regression for Y vs X + R^2.
     */
    fun linearRegression(points: List<Pair<Float, Float>>): LinearRegressionResult? {
        if (points.size < 3) return null
        val n = points.size.toDouble()
        var sx = 0.0; var sy = 0.0; var sxx = 0.0; var sxy = 0.0; var syy = 0.0
        for ((x, y) in points) {
            sx += x; sy += y
            sxx += x * x; sxy += x * y; syy += y * y
        }
        val denomX = n * sxx - sx * sx
        if (abs(denomX) < 1e-9) return null
        val slope = (n * sxy - sx * sy) / denomX
        val intercept = (sy - slope * sx) / n
        val denomY = n * syy - sy * sy
        val rSq = if (denomY > 1e-9) {
            val r = (n * sxy - sx * sy) / sqrt(denomX * denomY)
            (r * r).coerceIn(0.0, 1.0)
        } else 0.0
        return LinearRegressionResult(slope.toFloat(), intercept.toFloat(), rSq.toFloat())
    }

    /**
     * Barometric hypsometric height relative to reference pressure P0 (hPa).
     */
    fun barometricDeltaHeightMeters(pressureHpa: Float, refPressureHpa: Float): Float {
        if (pressureHpa <= 10f || refPressureHpa <= 10f) return 0f
        return (44330.0 * (1.0 - (pressureHpa / refPressureHpa).toDouble().pow(0.190294957))).toFloat()
    }

    /**
     * Evaluates any CustomExperimentConfig over recorded samples cleanly and deterministically.
     */
    fun evaluateCustomExperiment(
        config: CustomExperimentConfig,
        samples: List<ExperimentSamplePoint>
    ): CustomAnalysisResult {
        if (samples.isEmpty()) {
            return CustomAnalysisResult(
                derivedSeries = emptyList(),
                xyPoints = emptyList(),
                regression = null,
                eventTimestampsSec = emptyList(),
                metrics = listOf(ExperimentMetricReadout("Status", "Waiting", "")),
                headline = "No samples captured yet"
            )
        }

        val scaledA = samples.map { config.gain * it.valA + config.offset }
        val scaledB = samples.mapNotNull { it.valB }
        val latest = scaledA.last()
        val minVal = scaledA.minOrNull() ?: latest
        val maxVal = scaledA.maxOrNull() ?: latest
        val meanVal = scaledA.average().toFloat()
        val rmsVal = sqrt(scaledA.map { it * it }.average()).toFloat()
        val unit = config.unitLabel

        return when (config.analysisMode) {
            ExperimentAnalysisMode.RAW_TIME_SERIES -> {
                CustomAnalysisResult(
                    derivedSeries = scaledA,
                    xyPoints = emptyList(),
                    regression = null,
                    eventTimestampsSec = emptyList(),
                    metrics = listOf(
                        ExperimentMetricReadout("Latest", "%.3f".format(latest), unit),
                        ExperimentMetricReadout("Mean", "%.3f".format(meanVal), unit),
                        ExperimentMetricReadout("RMS", "%.3f".format(rmsVal), unit),
                        ExperimentMetricReadout("Min / Max", "${"%.2f".format(minVal)} / ${"%.2f".format(maxVal)}", unit)
                    ),
                    headline = "${"%.3f".format(latest)} $unit (μ=${"%.3f".format(meanVal)} $unit)"
                )
            }

            ExperimentAnalysisMode.DELTA_FROM_ZERO -> {
                val base = scaledA.first()
                val deltas = scaledA.map { it - base }
                val curDelta = deltas.last()
                val maxExcursion = deltas.maxByOrNull { abs(it) } ?: 0f
                CustomAnalysisResult(
                    derivedSeries = deltas,
                    xyPoints = emptyList(),
                    regression = null,
                    eventTimestampsSec = emptyList(),
                    metrics = listOf(
                        ExperimentMetricReadout("Delta Δ", "%+.3f".format(curDelta), unit),
                        ExperimentMetricReadout("Zero Base", "%.3f".format(base), unit),
                        ExperimentMetricReadout("Max |Δ|", "%.3f".format(abs(maxExcursion)), unit),
                        ExperimentMetricReadout("Samples", "${samples.size}", "")
                    ),
                    headline = "Δ = ${"%+.3f".format(curDelta)} $unit from zero (${"%.2f".format(base)})"
                )
            }

            ExperimentAnalysisMode.DERIVATIVE_DX_DT -> {
                val deriv = mutableListOf(0f)
                for (i in 1 until samples.size) {
                    val dt = (samples[i].tSec - samples[i - 1].tSec).coerceAtLeast(1e-3f)
                    deriv.add((scaledA[i] - scaledA[i - 1]) / dt)
                }
                val curD = deriv.last()
                val peakD = deriv.maxOfOrNull { abs(it) } ?: 0f
                CustomAnalysisResult(
                    derivedSeries = deriv,
                    xyPoints = emptyList(),
                    regression = null,
                    eventTimestampsSec = emptyList(),
                    metrics = listOf(
                        ExperimentMetricReadout("dx/dt", "%.3f".format(curD), "$unit/s"),
                        ExperimentMetricReadout("Peak |dx/dt|", "%.3f".format(peakD), "$unit/s"),
                        ExperimentMetricReadout("Latest x", "%.3f".format(latest), unit),
                        ExperimentMetricReadout("Samples", "${samples.size}", "")
                    ),
                    headline = "Rate = ${"%.3f".format(curD)} $unit/s (Peak ${"%.2f".format(peakD)})"
                )
            }

            ExperimentAnalysisMode.INTEGRAL_CUMULATIVE -> {
                val integral = mutableListOf(0f)
                var acc = 0f
                for (i in 1 until samples.size) {
                    val dt = (samples[i].tSec - samples[i - 1].tSec).coerceAtLeast(0f)
                    acc += 0.5f * (scaledA[i - 1] + scaledA[i]) * dt
                    integral.add(acc)
                }
                CustomAnalysisResult(
                    derivedSeries = integral,
                    xyPoints = emptyList(),
                    regression = null,
                    eventTimestampsSec = emptyList(),
                    metrics = listOf(
                        ExperimentMetricReadout("∫ x dt", "%.3f".format(acc), "$unit·s"),
                        ExperimentMetricReadout("Instant x", "%.3f".format(latest), unit),
                        ExperimentMetricReadout("Mean x", "%.3f".format(meanVal), unit),
                        ExperimentMetricReadout("Duration", "%.2f".format(samples.last().tSec), "s")
                    ),
                    headline = "Cumulative ∫x dt = ${"%.3f".format(acc)} $unit·s"
                )
            }

            ExperimentAnalysisMode.THRESHOLD_EVENT_COUNTER -> {
                val thresh = config.threshold
                val events = mutableListOf<Float>()
                var below = scaledA.first() < thresh
                for (i in 1 until samples.size) {
                    val v = scaledA[i]
                    if (below && v >= thresh) {
                        val t = samples[i].tSec
                        if (events.isEmpty() || t - events.last() > 0.08f) {
                            events.add(t)
                        }
                        below = false
                    } else if (!below && v < thresh * 0.92f) {
                        below = true
                    }
                }
                val periods = (1 until events.size).map { events[it] - events[it - 1] }
                val avgPeriod = if (periods.isNotEmpty()) periods.average().toFloat() else 0f
                val rateHz = if (avgPeriod > 1e-4f) 1f / avgPeriod else 0f
                val rpm = rateHz * 60f
                CustomAnalysisResult(
                    derivedSeries = scaledA,
                    xyPoints = emptyList(),
                    regression = null,
                    eventTimestampsSec = events,
                    metrics = listOf(
                        ExperimentMetricReadout("Events", "${events.size}", "hits"),
                        ExperimentMetricReadout("Period T", if (avgPeriod > 0f) "%.3f".format(avgPeriod) else "--", "s"),
                        ExperimentMetricReadout("Rate", if (rateHz > 0f) "%.2f".format(rateHz) else "--", "Hz"),
                        ExperimentMetricReadout("RPM", if (rpm > 0f) "%.1f".format(rpm) else "--", "RPM")
                    ),
                    headline = "${events.size} triggers • ${if (rpm > 0f) "${"%.1f".format(rpm)} RPM" else "awaiting 2nd trigger"}"
                )
            }

            ExperimentAnalysisMode.FFT_DOMINANT_FREQ -> {
                val dtTotal = (samples.last().tSec - samples.first().tSec).coerceAtLeast(0.1f)
                val fs = if (samples.size >= 4) (samples.size - 1) / dtTotal else 20f
                val spec = if (scaledA.size >= 8) DspEngine.analyzeSpectrum(scaledA.toFloatArray(), fs, WindowType.HANN) else null
                CustomAnalysisResult(
                    derivedSeries = spec?.magnitudes?.toList() ?: scaledA,
                    xyPoints = emptyList(),
                    regression = null,
                    eventTimestampsSec = emptyList(),
                    metrics = listOf(
                        ExperimentMetricReadout("Dom Freq", spec?.let { "%.2f".format(it.dominantFrequencyHz) } ?: "--", "Hz"),
                        ExperimentMetricReadout("Peak Mag", spec?.let { "%.3f".format(it.dominantMagnitude) } ?: "--", unit),
                        ExperimentMetricReadout("Fs / Nyq", "${"%.1f".format(fs)} / ${"%.1f".format(fs / 2f)}", "Hz"),
                        ExperimentMetricReadout("Harmonics", "${spec?.harmonics?.size ?: 0}", "")
                    ),
                    headline = "Dominant f₀ = ${spec?.let { "%.2f Hz".format(it.dominantFrequencyHz) } ?: "collecting..."}"
                )
            }

            ExperimentAnalysisMode.PERIOD_AUTOCORRELATION -> {
                val dtTotal = (samples.last().tSec - samples.first().tSec).coerceAtLeast(0.1f)
                val fs = if (samples.size >= 4) (samples.size - 1) / dtTotal else 20f
                val auto = computeNormalizedAutocorrelation(scaledA.toFloatArray(), fs, minFreqHz = 0.2f, maxFreqHz = fs * 0.45f)
                CustomAnalysisResult(
                    derivedSeries = auto?.curve ?: scaledA,
                    xyPoints = emptyList(),
                    regression = null,
                    eventTimestampsSec = emptyList(),
                    metrics = listOf(
                        ExperimentMetricReadout("Period T", auto?.let { "%.3f".format(it.periodSec) } ?: "--", "s"),
                        ExperimentMetricReadout("Frequency", auto?.let { "%.2f".format(it.frequencyHz) } ?: "--", "Hz"),
                        ExperimentMetricReadout("Confidence R", auto?.let { "${(it.confidence * 100).toInt()}%" } ?: "--", ""),
                        ExperimentMetricReadout("Latest", "%.3f".format(latest), unit)
                    ),
                    headline = auto?.let { "Period T = ${"%.3f".format(it.periodSec)} s (${"%.2f".format(it.frequencyHz)} Hz)" } ?: "Collecting cyclic frames..."
                )
            }

            ExperimentAnalysisMode.XY_SCATTER_REGRESSION -> {
                val pairs = samples.mapNotNull { pt ->
                    val b = pt.valB ?: return@mapNotNull null
                    (config.gain * pt.valA + config.offset) to b
                }
                val reg = linearRegression(pairs)
                CustomAnalysisResult(
                    derivedSeries = scaledA,
                    xyPoints = pairs,
                    regression = reg,
                    eventTimestampsSec = emptyList(),
                    metrics = listOf(
                        ExperimentMetricReadout("Slope m", reg?.let { "%.4f".format(it.slope) } ?: "--", ""),
                        ExperimentMetricReadout("Intercept b", reg?.let { "%.3f".format(it.intercept) } ?: "--", ""),
                        ExperimentMetricReadout("Fit R²", reg?.let { "%.3f".format(it.rSquared) } ?: "--", ""),
                        ExperimentMetricReadout("Pairs", "${pairs.size}", "pts")
                    ),
                    headline = reg?.let { "y = ${"%.3f".format(it.slope)}x ${"%+.2f".format(it.intercept)} (R²=${"%.3f".format(it.rSquared)})" }
                        ?: "Select Channel B for X-Y scatter fit"
                )
            }

            ExperimentAnalysisMode.PEAK_ENVELOPE_DAMPING -> {
                val spr = analyzeSpringOscillator(samples, massKg = 1f)
                CustomAnalysisResult(
                    derivedSeries = scaledA,
                    xyPoints = emptyList(),
                    regression = null,
                    eventTimestampsSec = emptyList(),
                    metrics = listOf(
                        ExperimentMetricReadout("Freq f₀", spr?.let { "%.2f".format(it.frequencyHz) } ?: "--", "Hz"),
                        ExperimentMetricReadout("Period T", spr?.let { "%.3f".format(it.periodSec) } ?: "--", "s"),
                        ExperimentMetricReadout("Damping ζ", spr?.let { "%.4f".format(it.dampingRatio) } ?: "--", ""),
                        ExperimentMetricReadout("Peaks", "${spr?.peakCount ?: 0}", "")
                    ),
                    headline = spr?.let { "f₀=${"%.2f".format(it.frequencyHz)} Hz, ζ=${"%.4f".format(it.dampingRatio)}" }
                        ?: "Collecting oscillation cycles..."
                )
            }
        }
    }

    /**
     * Quick helper for inclination total tilt & percent grade: grade% = 100 * tan(totalTiltDeg).
     */
    fun computeTotalSlopeAndGrade(relPitchDeg: Float, relRollDeg: Float): Pair<Float, Float> {
        val totalDeg = sqrt(relPitchDeg * relPitchDeg + relRollDeg * relRollDeg)
        val clampedRad = Math.toRadians(totalDeg.coerceIn(0f, 89f).toDouble())
        val gradePct = (100.0 * tan(clampedRad)).toFloat()
        return totalDeg to gradePct
    }

    private fun escapeJson(s: String): String =
        s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n")

    fun toJsonString(config: CustomExperimentConfig): String = buildString {
        appendLine("{")
        appendLine("  \"schema\": \"environ-phyphox-custom-v1\",")
        appendLine("  \"name\": \"${escapeJson(config.name)}\",")
        appendLine("  \"description\": \"${escapeJson(config.description)}\",")
        appendLine("  \"category\": \"${escapeJson(config.categoryLabel)}\",")
        appendLine("  \"channelA\": \"${escapeJson(config.channelAName)}\",")
        appendLine("  \"channelB\": ${config.channelBName?.let { "\"${escapeJson(it)}\"" } ?: "null"},")
        appendLine("  \"analysisMode\": \"${config.analysisMode.name}\",")
        appendLine("  \"unit\": \"${escapeJson(config.unitLabel)}\",")
        appendLine("  \"gain\": ${config.gain},")
        appendLine("  \"offset\": ${config.offset},")
        appendLine("  \"startDelaySec\": ${config.startDelaySec},")
        appendLine("  \"durationSec\": ${config.durationSec},")
        appendLine("  \"threshold\": ${config.threshold},")
        appendLine("  \"toneEnabled\": ${config.toneEnabled},")
        appendLine("  \"toneFreqHz\": ${config.toneFreqHz},")
        appendLine("  \"toneWaveform\": \"${config.toneWaveform.name}\"")
        append("}")
    }

    fun fromJsonString(jsonText: String): CustomExperimentConfig? = runCatching {
        val trimmed = jsonText.trim()
        if (!trimmed.startsWith("{") || !trimmed.endsWith("}")) return null

        fun strVal(key: String): String? {
            val regex = Regex("\"$key\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"")
            return regex.find(trimmed)?.groupValues?.get(1)
                ?.replace("\\\"", "\"")
                ?.replace("\\\\", "\\")
                ?.replace("\\n", "\n")
        }

        fun numVal(key: String): Float? {
            val regex = Regex("\"$key\"\\s*:\\s*(-?\\d+(?:\\.\\d+)?)")
            return regex.find(trimmed)?.groupValues?.get(1)?.toFloatOrNull()
        }

        fun boolVal(key: String): Boolean? {
            val regex = Regex("\"$key\"\\s*:\\s*(true|false)")
            return regex.find(trimmed)?.groupValues?.get(1)?.toBooleanStrictOrNull()
        }

        val parsedName = strVal("name") ?: return null
        CustomExperimentConfig(
            name = parsedName.ifBlank { "Imported Experiment" },
            description = strVal("description").orEmpty(),
            categoryLabel = strVal("category")?.ifBlank { "Custom" } ?: "Custom",
            channelAName = strVal("channelA")?.ifBlank { "LINEAR_ACCEL_MAG" } ?: "LINEAR_ACCEL_MAG",
            channelBName = strVal("channelB")?.takeIf { it.isNotBlank() },
            analysisMode = runCatching { ExperimentAnalysisMode.valueOf(strVal("analysisMode").orEmpty()) }
                .getOrDefault(ExperimentAnalysisMode.RAW_TIME_SERIES),
            unitLabel = strVal("unit")?.ifBlank { "u" } ?: "u",
            gain = numVal("gain") ?: 1f,
            offset = numVal("offset") ?: 0f,
            startDelaySec = (numVal("startDelaySec")?.toInt() ?: 0).coerceIn(0, 30),
            durationSec = (numVal("durationSec")?.toInt() ?: 0).coerceIn(0, 600),
            threshold = numVal("threshold") ?: 1f,
            toneEnabled = boolVal("toneEnabled") ?: false,
            toneFreqHz = (numVal("toneFreqHz") ?: 440f).coerceIn(20f, 18000f),
            toneWaveform = runCatching { WaveformType.valueOf(strVal("toneWaveform").orEmpty()) }
                .getOrDefault(WaveformType.SINE)
        )
    }.getOrNull()
}
