package com.example.core.analytics

import com.example.core.correlation.CorrelationEngine
import com.example.core.dsp.DspEngine
import com.example.core.model.AnalyticsSnapshot
import com.example.core.model.ChannelDescriptiveStats
import com.example.core.model.CorrelationMatrixData
import com.example.core.model.HistogramBin
import com.example.core.model.PairwiseCoherenceResult
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * High-precision scientific analytics engine providing:
 * - Full distribution & higher-order moments (skewness, excess kurtosis, percentiles, MAD, IQR)
 * - SNR, crest factor, Allan deviation, linear drift regression, stationarity index
 * - N x N cross-sensor Pearson correlation matrix
 * - Pairwise lagged correlogram, linear regression fit, phase scatter, & Welch spectral coherence
 * - Empirical distribution histograms
 */
object AnalyticsEngine {

    fun computeChannelStats(
        channelKey: String,
        label: String,
        unit: String,
        samples: FloatArray,
        sampleRateHz: Float
    ): ChannelDescriptiveStats? {
        if (samples.size < 4) return null
        val n = samples.size
        val safeFs = sampleRateHz.coerceAtLeast(1f)
        val sorted = samples.sorted()
        val minVal = sorted.first()
        val maxVal = sorted.last()
        val median = percentileSorted(sorted, 0.50f)
        val p5 = percentileSorted(sorted, 0.05f)
        val p25 = percentileSorted(sorted, 0.25f)
        val p75 = percentileSorted(sorted, 0.75f)
        val p95 = percentileSorted(sorted, 0.95f)
        val iqr = (p75 - p25).coerceAtLeast(0f)

        var sum = 0.0
        for (v in samples) sum += v
        val mean = (sum / n).toFloat()

        var m2 = 0.0
        var m3 = 0.0
        var m4 = 0.0
        var maxAbsCentered = 0f
        for (v in samples) {
            val d = (v - mean).toDouble()
            val d2 = d * d
            m2 += d2
            m3 += d2 * d
            m4 += d2 * d2
            val ad = abs(v - mean)
            if (ad > maxAbsCentered) maxAbsCentered = ad
        }
        val variance = (m2 / n).coerceAtLeast(1e-12)
        val stdDev = sqrt(variance).toFloat()
        val skewness = if (stdDev > 1e-5f) ((m3 / n) / (variance * stdDev)).toFloat() else 0f
        val excessKurtosis = if (stdDev > 1e-5f) (((m4 / n) / (variance * variance)) - 3.0).toFloat() else 0f

        val absDevs = samples.map { abs(it - median) }.sorted()
        val mad = percentileSorted(absDevs, 0.50f)

        val rmsCentered = stdDev
        val crest = if (rmsCentered > 1e-6f) maxAbsCentered / rmsCentered else 1f
        val peakToPeak = maxVal - minVal

        // SNR: ratio of signal mean/RMS energy vs noise-floor MAD
        val noiseSigma = max(mad * 1.4826f, 1e-5f)
        val signalMag = max(abs(mean), rmsCentered)
        val snrDb = (20.0 * log10((signalMag / noiseSigma).toDouble().coerceAtLeast(1e-3))).toFloat()

        // Linear drift slope (least-squares slope over sample time t = i / Fs)
        val linearSlopePerSec = computeLinearSlope(samples, safeFs)
        val allanDev = DspEngine.computeAllanDeviation(samples, clusterSize = max(2, min(8, n / 8)))

        // Stationarity score comparing first-half vs second-half mean & std
        val half = n / 2
        val firstHalf = samples.copyOfRange(0, half)
        val secondHalf = samples.copyOfRange(half, n)
        val mean1 = firstHalf.average().toFloat()
        val mean2 = secondHalf.average().toFloat()
        val shiftSigma = abs(mean2 - mean1) / max(stdDev, 1e-4f)
        val stationarity = (100f - shiftSigma * 28f).coerceIn(0f, 100f)

        val shape = when {
            excessKurtosis > 1.8f -> "Heavy-Tailed / Impulsive"
            excessKurtosis < -1.0f -> "Platykurtic / Flat-Bimodal"
            skewness > 0.75f -> "Right-Skewed"
            skewness < -0.75f -> "Left-Skewed"
            else -> "Approximately Gaussian"
        }

        return ChannelDescriptiveStats(
            channelKey = channelKey,
            label = label,
            unit = unit,
            sampleCount = n,
            sampleRateHz = safeFs,
            min = minVal,
            max = maxVal,
            mean = mean,
            median = median,
            p5 = p5,
            p95 = p95,
            iqr = iqr,
            stdDev = stdDev,
            mad = mad,
            skewness = skewness,
            excessKurtosis = excessKurtosis,
            crestFactor = crest,
            peakToPeak = peakToPeak,
            snrDb = snrDb,
            allanDeviation = allanDev,
            linearDriftPerSec = linearSlopePerSec,
            stationarityScore = stationarity,
            distributionShape = shape
        )
    }

    fun computeCorrelationMatrix(channels: List<Pair<String, FloatArray>>): CorrelationMatrixData {
        val active = channels.filter { it.second.size >= 8 }
        if (active.isEmpty()) return CorrelationMatrixData(emptyList(), emptyList())
        val labels = active.map { it.first }
        val n = active.size
        val matrix = List(n) { i ->
            List(n) { j ->
                if (i == j) 1f else CorrelationEngine.pearsonCorrelation(active[i].second, active[j].second)
            }
        }
        return CorrelationMatrixData(labels, matrix)
    }

    fun computeHistogram(samples: FloatArray, binsCount: Int = 16): List<HistogramBin> {
        if (samples.size < 4 || binsCount < 2) return emptyList()
        val minV = samples.minOrNull() ?: return emptyList()
        val maxV = samples.maxOrNull() ?: return emptyList()
        val span = (maxV - minV).let { if (it < 1e-6f) 1f else it }
        val binW = span / binsCount
        val counts = IntArray(binsCount)
        for (v in samples) {
            val idx = (((v - minV) / span) * binsCount).toInt().coerceIn(0, binsCount - 1)
            counts[idx]++
        }
        val total = samples.size.toFloat()
        return List(binsCount) { i ->
            val start = minV + i * binW
            HistogramBin(
                startVal = start,
                endVal = start + binW,
                count = counts[i],
                fraction = counts[i] / total
            )
        }
    }

    fun computePairwiseCoherence(
        labelA: String,
        labelB: String,
        samplesA: FloatArray,
        samplesB: FloatArray,
        sampleRateHz: Float,
        maxLag: Int = 12
    ): PairwiseCoherenceResult? {
        val n = minOf(samplesA.size, samplesB.size)
        if (n < 16) return null
        val a = if (samplesA.size > n) samplesA.copyOfRange(samplesA.size - n, samplesA.size) else samplesA
        val b = if (samplesB.size > n) samplesB.copyOfRange(samplesB.size - n, samplesB.size) else samplesB

        val meanA = a.average()
        val meanB = b.average()
        var sxx = 0.0
        var syy = 0.0
        var sxy = 0.0
        for (i in 0 until n) {
            val dx = a[i] - meanA
            val dy = b[i] - meanB
            sxx += dx * dx
            syy += dy * dy
            sxy += dx * dy
        }
        val denom = sqrt(sxx * syy)
        val pearson = if (denom > 1e-12) (sxy / denom).toFloat().coerceIn(-1f, 1f) else 0f
        val rSquared = pearson * pearson
        val slope = if (sxx > 1e-12) (sxy / sxx).toFloat() else 0f
        val intercept = (meanB - slope * meanA).toFloat()

        // Full correlogram across [-maxLag, +maxLag]
        val clampedLag = min(maxLag, n / 4).coerceAtLeast(1)
        val lagList = mutableListOf<Pair<Int, Float>>()
        var bestCorr = 0f
        var bestLag = 0
        for (lag in -clampedLag..clampedLag) {
            var sum = 0.0
            for (i in 0 until n) {
                val j = i + lag
                if (j in 0 until n) {
                    sum += (a[i] - meanA) * (b[j] - meanB)
                }
            }
            val r = if (denom > 1e-12) (sum / denom).toFloat().coerceIn(-1f, 1f) else 0f
            lagList.add(lag to r)
            if (abs(r) > abs(bestCorr)) {
                bestCorr = r
                bestLag = lag
            }
        }

        // Subsample up to 80 scatter points for phase portrait
        val step = max(1, n / 80)
        val scatter = mutableListOf<Pair<Float, Float>>()
        for (i in 0 until n step step) {
            scatter.add(a[i] to b[i])
        }

        val (cohFreqs, cohVals, peakPair) = DspEngine.computeSpectralCoherence(a, b, sampleRateHz)

        return PairwiseCoherenceResult(
            channelALabel = labelA,
            channelBLabel = labelB,
            pearsonR = pearson,
            rSquared = rSquared,
            slope = slope,
            intercept = intercept,
            peakCrossCorr = bestCorr,
            bestLagSamples = bestLag,
            lagCorrelations = lagList,
            scatterPoints = scatter,
            coherenceFrequenciesHz = cohFreqs,
            coherenceValues = cohVals,
            peakCoherenceFreqHz = peakPair.first,
            peakCoherenceValue = peakPair.second
        )
    }

    fun buildAnalyticsSnapshot(
        timestampMs: Long,
        stats: List<ChannelDescriptiveStats>,
        matrix: CorrelationMatrixData,
        histogram: List<HistogramBin>,
        pairwise: PairwiseCoherenceResult?,
        vibrationMmS: Float,
        acousticDbA: Float?,
        geomagneticResidualUt: Float?
    ): AnalyticsSnapshot {
        val avgStationarity = if (stats.isNotEmpty()) {
            stats.map { it.stationarityScore }.average().toFloat()
        } else 100f
        return AnalyticsSnapshot(
            generatedAtMs = timestampMs,
            channelStats = stats,
            correlationMatrix = matrix,
            selectedHistogram = histogram,
            pairwiseCoherence = pairwise,
            stationarityIndexPct = avgStationarity,
            vibrationSeverityMmS = vibrationMmS,
            acousticComfortDbA = acousticDbA,
            geomagneticAnomalyScore = geomagneticResidualUt
        )
    }

    private fun computeLinearSlope(samples: FloatArray, sampleRateHz: Float): Float {
        val n = samples.size
        if (n < 3) return 0f
        var sumT = 0.0
        var sumY = 0.0
        for (i in 0 until n) {
            sumT += i / sampleRateHz.toDouble()
            sumY += samples[i]
        }
        val meanT = sumT / n
        val meanY = sumY / n
        var num = 0.0
        var den = 0.0
        for (i in 0 until n) {
            val t = i / sampleRateHz.toDouble()
            val dt = t - meanT
            num += dt * (samples[i] - meanY)
            den += dt * dt
        }
        return if (den > 1e-12) (num / den).toFloat() else 0f
    }

    private fun percentileSorted(sorted: List<Float>, p: Float): Float {
        if (sorted.isEmpty()) return 0f
        val idx = (p.coerceIn(0f, 1f) * (sorted.size - 1))
        val lo = idx.toInt()
        val hi = (lo + 1).coerceAtMost(sorted.lastIndex)
        val frac = idx - lo
        return sorted[lo] * (1f - frac) + sorted[hi] * frac
    }
}
