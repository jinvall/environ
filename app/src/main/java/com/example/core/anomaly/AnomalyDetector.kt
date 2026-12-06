package com.example.core.anomaly

import com.example.core.database.BaselineEntity
import com.example.core.dsp.SpectrumResult
import com.example.core.model.AnomalyRecord
import com.example.core.model.AnomalySeverity
import com.example.core.model.EvidenceCategory
import com.example.core.model.SensorCategory
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * Dual short-term / long-term baseline state for a single sensor channel.
 * Short-term adapts slowly only when readings are within nominal bounds;
 * long-term preserves environmental reference so persistent anomalies remain visible.
 */
data class ChannelBaseline(
    val sensorKey: String,
    var longTermMean: Float = 0f,
    var longTermM2: Float = 0f,
    var shortTermEwma: Float = 0f,
    var sampleCount: Long = 0L,
    var isFrozen: Boolean = false,
    var phCumulative: Float = 0f,
    var phMin: Float = 0f
) {
    val longTermStd: Float
        get() = if (sampleCount > 1) sqrt((longTermM2 / (sampleCount - 1)).coerceAtLeast(1e-6f)) else 1f
}

/**
 * Lightweight multivariate Isolation Forest over 4D environmental feature vectors
 * [accelMag, gyroMag, magTotalUt, lux].
 */
class LightweightIsolationForest(private val numTrees: Int = 16, private val maxDepth: Int = 6) {
    private data class Node(
        val featureIdx: Int = 0,
        val splitVal: Float = 0f,
        val left: Node? = null,
        val right: Node? = null,
        val size: Int = 0
    )

    private var trees: List<Node> = emptyList()
    private var sampleSize: Int = 0

    fun fit(samples: List<FloatArray>, seed: Long = 42L) {
        if (samples.size < 12) return
        val rng = Random(seed)
        val subSize = minOf(64, samples.size)
        sampleSize = subSize
        trees = List(numTrees) {
            val subset = List(subSize) { samples[rng.nextInt(samples.size)] }
            buildTree(subset, 0, rng)
        }
    }

    fun isTrained(): Boolean = trees.isNotEmpty() && sampleSize > 4

    fun anomalyScore(point: FloatArray): Float {
        if (!isTrained()) return 0f
        val avgPath = trees.map { pathLength(point, it, 0) }.average()
        val cN = averagePathUnSuccessful(sampleSize)
        return (2.0.pow(-avgPath / cN)).toFloat().coerceIn(0f, 1f)
    }

    private fun buildTree(data: List<FloatArray>, depth: Int, rng: Random): Node {
        if (depth >= maxDepth || data.size <= 2) return Node(size = data.size)
        val dims = data[0].size
        val feat = rng.nextInt(dims)
        var minV = Float.MAX_VALUE
        var maxV = -Float.MAX_VALUE
        for (row in data) {
            if (row[feat] < minV) minV = row[feat]
            if (row[feat] > maxV) maxV = row[feat]
        }
        if (maxV - minV < 1e-6f) return Node(size = data.size)
        val split = minV + rng.nextFloat() * (maxV - minV)
        val leftData = data.filter { it[feat] < split }
        val rightData = data.filter { it[feat] >= split }
        if (leftData.isEmpty() || rightData.isEmpty()) return Node(size = data.size)
        return Node(
            featureIdx = feat,
            splitVal = split,
            left = buildTree(leftData, depth + 1, rng),
            right = buildTree(rightData, depth + 1, rng),
            size = data.size
        )
    }

    private fun pathLength(x: FloatArray, node: Node, depth: Int): Double {
        if (node.left == null || node.right == null) {
            return depth + if (node.size > 1) averagePathUnSuccessful(node.size) else 0.0
        }
        return if (x[node.featureIdx] < node.splitVal) {
            pathLength(x, node.left, depth + 1)
        } else {
            pathLength(x, node.right, depth + 1)
        }
    }

    private fun averagePathUnSuccessful(n: Int): Double {
        if (n <= 1) return 1.0
        val h = ln((n - 1).toDouble()) + 0.5772156649
        return 2.0 * h - (2.0 * (n - 1).toDouble() / n)
    }
}

/**
 * Multi-method Anomaly Detection Engine:
 * - Rolling Z-score & Welford long-term baseline
 * - Median Absolute Deviation (MAD)
 * - EWMA trend deviation
 * - Page-Hinkley change-point detection
 * - Multivariate Isolation Forest
 * - Spectral entropy / tonal spike detection
 */
class AnomalyDetector {
    private val baselines = mutableMapOf<String, ChannelBaseline>()
    private val historyWindows = mutableMapOf<String, ArrayDeque<Float>>()
    private val multivariateTrainingBuffer = ArrayDeque<FloatArray>(128)
    private val isolationForest = LightweightIsolationForest()
    private val lastAnomalyTime = mutableMapOf<String, Long>()

    var zScoreThreshold: Float = 2.8f

    fun loadBaselines(entities: List<BaselineEntity>) {
        entities.forEach { e ->
            baselines[e.sensorKey] = ChannelBaseline(
                sensorKey = e.sensorKey,
                longTermMean = e.longTermMean,
                longTermM2 = e.longTermStd * e.longTermStd * max(1L, e.sampleCount - 1),
                shortTermEwma = e.shortTermMean,
                sampleCount = e.sampleCount,
                isFrozen = e.isFrozen
            )
        }
    }

    fun exportBaselines(profileName: String): List<BaselineEntity> {
        val now = System.currentTimeMillis()
        return baselines.values.map {
            BaselineEntity(
                key = "$profileName|${it.sensorKey}",
                profileName = profileName,
                sensorKey = it.sensorKey,
                longTermMean = it.longTermMean,
                longTermStd = it.longTermStd,
                shortTermMean = it.shortTermEwma,
                sampleCount = it.sampleCount,
                isFrozen = it.isFrozen,
                updatedAtMs = now
            )
        }
    }

    fun setFrozen(frozen: Boolean) {
        baselines.values.forEach { it.isFrozen = frozen }
    }

    fun resetAll() {
        baselines.clear()
        historyWindows.clear()
        multivariateTrainingBuffer.clear()
        lastAnomalyTime.clear()
    }

    fun getBaselineSnapshot(sensorKey: String): ChannelBaseline? = baselines[sensorKey]

    fun evaluateScalar(
        sensorKey: String,
        sensorName: String,
        category: SensorCategory,
        value: Float,
        unit: String,
        timestampMs: Long,
        sessionId: Long?,
        minSigmaFloor: Float,
        plausibleCauses: List<String>,
        followUp: String
    ): AnomalyRecord? {
        val win = historyWindows.getOrPut(sensorKey) { ArrayDeque(64) }
        if (win.size >= 64) win.removeFirst()
        win.addLast(value)

        val base = baselines.getOrPut(sensorKey) {
            ChannelBaseline(sensorKey = sensorKey, longTermMean = value, shortTermEwma = value, sampleCount = 1)
        }

        // Warmup period (first 15 samples build initial baseline)
        if (base.sampleCount < 15) {
            updateBaselineStats(base, value)
            return null
        }

        val std = max(base.longTermStd, minSigmaFloor)
        val zScore = abs(value - base.longTermMean) / std

        // Robust MAD score on recent window
        val madScore = computeMadZScore(win.toList(), value, minSigmaFloor)

        // Page-Hinkley change point statistic
        val delta = 0.25f * std
        val diff = abs(value - base.shortTermEwma) - delta
        base.phCumulative = (base.phCumulative + diff).coerceAtLeast(0f)
        if (base.phCumulative < base.phMin) base.phMin = base.phCumulative
        val phTest = base.phCumulative - base.phMin

        val combinedScore = max(zScore, madScore * 0.9f)
        val isChangePoint = phTest > std * 6f
        val isAnomaly = combinedScore >= zScoreThreshold || isChangePoint

        // Only update long-term baseline if NOT frozen and NOT a strong anomaly
        if (!base.isFrozen && combinedScore < zScoreThreshold * 0.85f) {
            updateBaselineStats(base, value)
        } else if (!base.isFrozen) {
            // Very slight EWMA drift guard so sustained anomalies remain flagged
            base.shortTermEwma = base.shortTermEwma * 0.995f + value * 0.005f
        }

        if (!isAnomaly) return null

        // Debounce repeated alerts for the same sensor within 6 seconds
        val prevAlert = lastAnomalyTime[sensorKey] ?: 0L
        if (timestampMs - prevAlert < 6_000L) return null
        lastAnomalyTime[sensorKey] = timestampMs

        val severity = when {
            combinedScore >= zScoreThreshold * 2.1f -> AnomalySeverity.CRITICAL
            combinedScore >= zScoreThreshold * 1.45f -> AnomalySeverity.WARNING
            combinedScore >= zScoreThreshold -> AnomalySeverity.NOTICE
            else -> AnomalySeverity.INFO
        }
        val algo = when {
            isChangePoint && zScore < zScoreThreshold -> "Page-Hinkley Change-Point"
            madScore > zScore -> "Median Absolute Deviation (MAD)"
            else -> "Rolling Z-Score + Long-Term Baseline"
        }

        return AnomalyRecord(
            id = "anom_${sensorKey}_${timestampMs}",
            sessionId = sessionId,
            sensorName = sensorName,
            sensorCategory = category,
            severity = severity,
            startTimeMs = timestampMs,
            endTimeMs = timestampMs,
            peakValue = value,
            baselineValue = base.longTermMean,
            deviationScore = combinedScore,
            unit = unit,
            algorithm = algo,
            confidence = (combinedScore / (zScoreThreshold * 2f)).coerceIn(0.45f, 0.97f),
            correlatedSensors = emptyList(),
            possibleExplanations = plausibleCauses,
            suggestedFollowUp = followUp,
            evidenceCategory = EvidenceCategory.DERIVED
        )
    }

    fun evaluateMultivariate(
        accelMag: Float,
        gyroMag: Float,
        magTotalUt: Float,
        lux: Float,
        timestampMs: Long,
        sessionId: Long?
    ): AnomalyRecord? {
        val vec = floatArrayOf(accelMag, gyroMag, magTotalUt, lux)
        if (multivariateTrainingBuffer.size >= 96) multivariateTrainingBuffer.removeFirst()
        multivariateTrainingBuffer.addLast(vec)

        if (multivariateTrainingBuffer.size >= 48 && (!isolationForest.isTrained() || multivariateTrainingBuffer.size % 32 == 0)) {
            isolationForest.fit(multivariateTrainingBuffer.toList())
        }
        if (!isolationForest.isTrained()) return null

        val score = isolationForest.anomalyScore(vec)
        if (score < 0.68f) return null

        val prev = lastAnomalyTime["multivariate"] ?: 0L
        if (timestampMs - prev < 10_000L) return null
        lastAnomalyTime["multivariate"] = timestampMs

        return AnomalyRecord(
            id = "anom_mv_${timestampMs}",
            sessionId = sessionId,
            sensorName = "Multivariate State (Accel+Gyro+Mag+Light)",
            sensorCategory = SensorCategory.OTHER,
            severity = if (score > 0.78f) AnomalySeverity.WARNING else AnomalySeverity.NOTICE,
            startTimeMs = timestampMs,
            endTimeMs = timestampMs,
            peakValue = score,
            baselineValue = 0.50f,
            deviationScore = (score - 0.5f) * 10f,
            unit = "IF-score",
            algorithm = "Isolation Forest (4-feature ensemble)",
            confidence = score.coerceIn(0.5f, 0.95f),
            correlatedSensors = listOf("Accelerometer", "Gyroscope", "Magnetometer", "Ambient Light"),
            possibleExplanations = listOf(
                "Simultaneous shift across motion, magnetic, and/or optical channels",
                "Device relocation into a different electromagnetic or lighting environment",
                "Proximity to active electromechanical equipment"
            ),
            suggestedFollowUp = "Inspect Event Timeline and Correlation panel to see which channels moved together.",
            evidenceCategory = EvidenceCategory.DERIVED
        )
    }

    fun evaluateSpectrumAnomaly(
        channelLabel: String,
        spectrum: SpectrumResult,
        timestampMs: Long,
        sessionId: Long?
    ): AnomalyRecord? {
        if (spectrum.dominantMagnitude < 0.05f || spectrum.dominantFrequencyHz < 0.5f) return null
        // Low spectral entropy + strong dominant peak indicates coherent periodic oscillation
        if (spectrum.spectralEntropy > 0.55f) return null

        val key = "spec_$channelLabel"
        val prev = lastAnomalyTime[key] ?: 0L
        if (timestampMs - prev < 12_000L) return null
        lastAnomalyTime[key] = timestampMs

        return AnomalyRecord(
            id = "anom_${key}_${timestampMs}",
            sessionId = sessionId,
            sensorName = "$channelLabel Spectrum",
            sensorCategory = SensorCategory.MOTION,
            severity = AnomalySeverity.NOTICE,
            startTimeMs = timestampMs,
            endTimeMs = timestampMs,
            peakValue = spectrum.dominantFrequencyHz,
            baselineValue = spectrum.spectralCentroidHz,
            deviationScore = (1f - spectrum.spectralEntropy) * 5f,
            unit = "Hz",
            algorithm = "Spectral Entropy & Narrowband Peak Detector",
            confidence = (1f - spectrum.spectralEntropy).coerceIn(0.5f, 0.94f),
            correlatedSensors = listOf(channelLabel),
            possibleExplanations = listOf(
                "Coherent periodic oscillation near ${"%.2f".format(spectrum.dominantFrequencyHz)} Hz",
                "Mechanical vibration, motor rotation, or repetitive structural motion",
                if (spectrum.aliasingRisk) "Caution: energy near Nyquist limit (${"%.1f".format(spectrum.nyquistHz)} Hz) may reflect aliasing" else "Within Nyquist bandwidth (${"%.1f".format(spectrum.nyquistHz)} Hz)"
            ),
            suggestedFollowUp = "Check Frequency Lab harmonics and compare with Audio Lab spectrum for acoustic-mechanical overlap.",
            evidenceCategory = EvidenceCategory.DERIVED
        )
    }

    private fun updateBaselineStats(b: ChannelBaseline, x: Float) {
        b.sampleCount++
        val delta = x - b.longTermMean
        b.longTermMean += delta / b.sampleCount
        val delta2 = x - b.longTermMean
        b.longTermM2 += delta * delta2
        b.shortTermEwma = b.shortTermEwma * 0.92f + x * 0.08f
    }

    internal fun computeMadZScore(values: List<Float>, target: Float, minSigma: Float): Float {
        if (values.size < 5) return 0f
        val sorted = values.sorted()
        val median = sorted[sorted.size / 2]
        val deviations = sorted.map { abs(it - median) }.sorted()
        val mad = max(deviations[deviations.size / 2], minSigma * 0.6745f)
        return 0.6745f * abs(target - median) / mad
    }
}
