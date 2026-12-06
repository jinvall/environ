package com.example.core.dsp

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

enum class WindowType(val label: String) {
    HANN("Hann"),
    HAMMING("Hamming"),
    BLACKMAN("Blackman"),
    RECTANGULAR("Rectangular")
}

enum class FilterType(val label: String) {
    NONE("Bypass"),
    LOW_PASS("Low-Pass"),
    HIGH_PASS("High-Pass"),
    BAND_PASS("Band-Pass"),
    NOTCH("Notch")
}

data class SpectralPeak(
    val frequencyHz: Float,
    val magnitude: Float,
    val psdDb: Float
)

data class HarmonicMatch(
    val order: Int,
    val frequencyHz: Float,
    val magnitude: Float
)

data class SpectrumResult(
    val frequenciesHz: FloatArray,
    val magnitudes: FloatArray,
    val psdDb: FloatArray,
    val rms: Float,
    val peakAmplitude: Float,
    val dominantFrequencyHz: Float,
    val dominantMagnitude: Float,
    val peaks: List<SpectralPeak>,
    val harmonics: List<HarmonicMatch>,
    val spectralCentroidHz: Float,
    val spectralBandwidthHz: Float,
    val spectralEntropy: Float,
    val effectiveSampleRateHz: Float,
    val nyquistHz: Float,
    val frequencyResolutionHz: Float,
    val aliasingRisk: Boolean
)

/**
 * Pure Kotlin DSP engine: windowing, Radix-2 Cooley-Tukey FFT, PSD,
 * Biquad IIR filtering, peak & harmonic analysis, and spectral descriptors.
 */
object DspEngine {

    fun windowCoefficients(size: Int, type: WindowType): FloatArray {
        if (size <= 1) return FloatArray(size) { 1f }
        val denom = (size - 1).toDouble()
        return FloatArray(size) { n ->
            when (type) {
                WindowType.RECTANGULAR -> 1f
                WindowType.HANN -> (0.5 * (1.0 - cos(2.0 * PI * n / denom))).toFloat()
                WindowType.HAMMING -> (0.54 - 0.46 * cos(2.0 * PI * n / denom)).toFloat()
                WindowType.BLACKMAN -> (
                    0.42 - 0.5 * cos(2.0 * PI * n / denom) + 0.08 * cos(4.0 * PI * n / denom)
                ).toFloat()
            }
        }
    }

    /**
     * In-place iterative Radix-2 Cooley-Tukey FFT. Length must be a power of 2.
     */
    fun fftInPlace(real: DoubleArray, imag: DoubleArray) {
        val n = real.size
        require(n > 0 && (n and (n - 1)) == 0) { "FFT size must be a power of 2, got $n" }
        require(imag.size == n) { "Real and imag arrays must have identical length" }

        // Bit-reversal permutation
        var j = 0
        for (i in 1 until n) {
            var bit = n shr 1
            while (j and bit != 0) {
                j = j xor bit
                bit = bit shr 1
            }
            j = j xor bit
            if (i < j) {
                val tr = real[i]; real[i] = real[j]; real[j] = tr
                val ti = imag[i]; imag[i] = imag[j]; imag[j] = ti
            }
        }

        // Cooley-Tukey butterfly stages
        var len = 2
        while (len <= n) {
            val halfLen = len shr 1
            val angleStep = -2.0 * PI / len
            val wLenR = cos(angleStep)
            val wLenI = sin(angleStep)
            var i = 0
            while (i < n) {
                var wR = 1.0
                var wI = 0.0
                for (k in 0 until halfLen) {
                    val idx1 = i + k
                    val idx2 = idx1 + halfLen
                    val uR = real[idx1]
                    val uI = imag[idx1]
                    val vR = real[idx2] * wR - imag[idx2] * wI
                    val vI = real[idx2] * wI + imag[idx2] * wR
                    real[idx1] = uR + vR
                    imag[idx1] = uI + vI
                    real[idx2] = uR - vR
                    imag[idx2] = uI - vI
                    val nextWR = wR * wLenR - wI * wLenI
                    wI = wR * wLenI + wI * wLenR
                    wR = nextWR
                }
                i += len
            }
            len = len shl 1
        }
    }

    fun analyzeSpectrum(
        samples: FloatArray,
        sampleRateHz: Float,
        windowType: WindowType = WindowType.HANN,
        removeDc: Boolean = true
    ): SpectrumResult {
        val safeRate = sampleRateHz.coerceAtLeast(1f)
        val n = highestPowerOfTwo(samples.size.coerceAtLeast(16)).coerceIn(16, 4096)
        val slice = if (samples.size >= n) {
            samples.copyOfRange(samples.size - n, samples.size)
        } else {
            FloatArray(n).also { dst ->
                samples.copyInto(dst, destinationOffset = n - samples.size)
            }
        }

        val mean = if (removeDc) slice.average().toFloat() else 0f
        var sumSq = 0.0
        var peakAmp = 0f
        val win = windowCoefficients(n, windowType)
        var winSum = 0.0
        val real = DoubleArray(n)
        val imag = DoubleArray(n)

        for (i in 0 until n) {
            val centered = slice[i] - mean
            sumSq += centered * centered
            val absC = kotlin.math.abs(centered)
            if (absC > peakAmp) peakAmp = absC
            val w = win[i].toDouble()
            winSum += w
            real[i] = centered * w
        }

        val rms = sqrt(sumSq / n).toFloat()
        fftInPlace(real, imag)

        val bins = n / 2
        val df = safeRate / n
        val nyquist = safeRate / 2f
        val normFactor = if (winSum > 1e-9) 2.0 / winSum else 2.0 / n

        val freqs = FloatArray(bins)
        val mags = FloatArray(bins)
        val psdDb = FloatArray(bins)

        var powerSum = 0.0
        var weightedFreqSum = 0.0
        var dominantIdx = 1.coerceAtMost(bins - 1)
        var dominantMag = 0f

        for (k in 0 until bins) {
            freqs[k] = k * df
            val mag = (sqrt(real[k] * real[k] + imag[k] * imag[k]) * normFactor).toFloat()
            val correctedMag = if (k == 0) mag * 0.5f else mag
            mags[k] = correctedMag
            val power = (correctedMag * correctedMag).toDouble()
            psdDb[k] = (10.0 * log10(max(power, 1e-12))).toFloat()
            if (k >= 1) {
                powerSum += power
                weightedFreqSum += freqs[k] * power
                if (correctedMag > dominantMag) {
                    dominantMag = correctedMag
                    dominantIdx = k
                }
            }
        }

        val centroid = if (powerSum > 1e-12) (weightedFreqSum / powerSum).toFloat() else 0f
        var bwSum = 0.0
        var entropy = 0.0
        val logBins = ln(max(bins - 1, 2).toDouble())
        if (powerSum > 1e-12) {
            for (k in 1 until bins) {
                val p = (mags[k] * mags[k]) / powerSum
                val diff = freqs[k] - centroid
                bwSum += diff * diff * p
                if (p > 1e-12) {
                    entropy -= p * ln(p)
                }
            }
        }
        val bandwidth = sqrt(bwSum).toFloat()
        val normEntropy = (entropy / logBins).toFloat().coerceIn(0f, 1f)

        // Peak detection (local maxima above noise floor)
        val sortedMags = mags.drop(1).sorted()
        val medianMag = if (sortedMags.isNotEmpty()) sortedMags[sortedMags.size / 2] else 0f
        val peakThreshold = max(medianMag * 2.5f, dominantMag * 0.15f)
        val peaks = mutableListOf<SpectralPeak>()
        for (k in 1 until bins - 1) {
            if (mags[k] > mags[k - 1] && mags[k] >= mags[k + 1] && mags[k] > peakThreshold) {
                peaks.add(SpectralPeak(freqs[k], mags[k], psdDb[k]))
            }
        }
        val topPeaks = peaks.sortedByDescending { it.magnitude }.take(6)

        val domFreq = freqs.getOrElse(dominantIdx) { 0f }
        val harmonics = if (domFreq > df * 1.5f && dominantMag > peakThreshold) {
            (2..5).mapNotNull { order ->
                val target = domFreq * order
                if (target >= nyquist) return@mapNotNull null
                val bin = (target / df).toInt().coerceIn(1, bins - 1)
                val localMaxBin = ((bin - 1).coerceAtLeast(1)..(bin + 1).coerceAtMost(bins - 1))
                    .maxByOrNull { mags[it] } ?: bin
                if (mags[localMaxBin] > peakThreshold * 0.5f) {
                    HarmonicMatch(order, freqs[localMaxBin], mags[localMaxBin])
                } else null
            }
        } else emptyList()

        // Aliasing indicator: significant energy near top 15% of Nyquist band
        val edgeStart = (bins * 0.85f).toInt().coerceIn(1, bins - 1)
        val edgeEnergy = (edgeStart until bins).maxOfOrNull { mags[it] } ?: 0f
        val aliasingRisk = dominantMag > 1e-4f && edgeEnergy > dominantMag * 0.45f

        return SpectrumResult(
            frequenciesHz = freqs,
            magnitudes = mags,
            psdDb = psdDb,
            rms = rms,
            peakAmplitude = peakAmp,
            dominantFrequencyHz = domFreq,
            dominantMagnitude = dominantMag,
            peaks = topPeaks,
            harmonics = harmonics,
            spectralCentroidHz = centroid,
            spectralBandwidthHz = bandwidth,
            spectralEntropy = normEntropy,
            effectiveSampleRateHz = safeRate,
            nyquistHz = nyquist,
            frequencyResolutionHz = df,
            aliasingRisk = aliasingRisk
        )
    }

    fun applyBiquadFilter(
        samples: FloatArray,
        sampleRateHz: Float,
        filterType: FilterType,
        cutoffHz: Float,
        cutoffHighHz: Float = cutoffHz * 2f,
        q: Float = 0.707f
    ): FloatArray {
        if (filterType == FilterType.NONE || samples.isEmpty() || sampleRateHz <= 2f) return samples
        val safeFs = sampleRateHz
        val nyq = safeFs * 0.48f
        val fc = cutoffHz.coerceIn(0.1f, nyq)
        return when (filterType) {
            FilterType.LOW_PASS -> biquadLowPass(samples, safeFs, fc, q)
            FilterType.HIGH_PASS -> biquadHighPass(samples, safeFs, fc, q)
            FilterType.BAND_PASS -> {
                val low = fc
                val high = cutoffHighHz.coerceIn(low + 0.2f, nyq)
                biquadLowPass(biquadHighPass(samples, safeFs, low, q), safeFs, high, q)
            }
            FilterType.NOTCH -> biquadNotch(samples, safeFs, fc, q.coerceAtLeast(2f))
            FilterType.NONE -> samples
        }
    }

    private fun biquadLowPass(x: FloatArray, fs: Float, fc: Float, q: Float): FloatArray {
        val w0 = 2.0 * PI * fc / fs
        val alpha = sin(w0) / (2.0 * q)
        val cosW0 = cos(w0)
        val b0 = (1.0 - cosW0) / 2.0
        val b1 = 1.0 - cosW0
        val b2 = b0
        val a0 = 1.0 + alpha
        val a1 = -2.0 * cosW0
        val a2 = 1.0 - alpha
        return runBiquad(x, b0 / a0, b1 / a0, b2 / a0, a1 / a0, a2 / a0)
    }

    private fun biquadHighPass(x: FloatArray, fs: Float, fc: Float, q: Float): FloatArray {
        val w0 = 2.0 * PI * fc / fs
        val alpha = sin(w0) / (2.0 * q)
        val cosW0 = cos(w0)
        val b0 = (1.0 + cosW0) / 2.0
        val b1 = -(1.0 + cosW0)
        val b2 = b0
        val a0 = 1.0 + alpha
        val a1 = -2.0 * cosW0
        val a2 = 1.0 - alpha
        return runBiquad(x, b0 / a0, b1 / a0, b2 / a0, a1 / a0, a2 / a0)
    }

    private fun biquadNotch(x: FloatArray, fs: Float, fc: Float, q: Float): FloatArray {
        val w0 = 2.0 * PI * fc / fs
        val alpha = sin(w0) / (2.0 * q)
        val cosW0 = cos(w0)
        val b0 = 1.0
        val b1 = -2.0 * cosW0
        val b2 = 1.0
        val a0 = 1.0 + alpha
        val a1 = -2.0 * cosW0
        val a2 = 1.0 - alpha
        return runBiquad(x, b0 / a0, b1 / a0, b2 / a0, a1 / a0, a2 / a0)
    }

    private fun runBiquad(
        x: FloatArray,
        b0: Double,
        b1: Double,
        b2: Double,
        a1: Double,
        a2: Double
    ): FloatArray {
        val y = FloatArray(x.size)
        var x1 = 0.0
        var x2 = 0.0
        var y1 = 0.0
        var y2 = 0.0
        for (i in x.indices) {
            val xi = x[i].toDouble()
            val yi = b0 * xi + b1 * x1 + b2 * x2 - a1 * y1 - a2 * y2
            y[i] = yi.toFloat()
            x2 = x1; x1 = xi
            y2 = y1; y1 = yi
        }
        return y
    }

    private fun highestPowerOfTwo(v: Int): Int {
        var p = 1
        while (p * 2 <= v) p *= 2
        return p
    }
}
