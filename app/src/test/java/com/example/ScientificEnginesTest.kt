package com.example

import com.example.core.anomaly.AnomalyDetector
import com.example.core.anomaly.LightweightIsolationForest
import com.example.core.correlation.CorrelationEngine
import com.example.core.dsp.DspEngine
import com.example.core.dsp.FilterType
import com.example.core.dsp.WindowType
import com.example.core.fusion.SensorFusionEngine
import com.example.core.math.CoordinateFrames
import com.example.core.math.Quat
import com.example.core.math.Vec3
import com.example.core.model.FusionAlgorithm
import com.example.core.model.SensorCategory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

class ScientificEnginesTest {

    @Test
    fun `vector and quaternion rotation preserves magnitude`() {
        val q = Quat.fromAxisAngle(Vec3(0f, 0f, 1f), (PI / 2.0).toFloat())
        val v = Vec3(1f, 0f, 0f)
        val rotated = q.rotate(v)
        assertEquals(0f, rotated.x, 1e-4f)
        assertEquals(1f, rotated.y, 1e-4f)
        assertEquals(0f, rotated.z, 1e-4f)
        assertEquals(v.magnitude(), rotated.magnitude(), 1e-5f)
    }

    @Test
    fun `hard iron magnetic calibration centers ellipsoid offset`() {
        val offset = Vec3(12f, -8f, 5f)
        val raw = Vec3(32f, -8f, 45f)
        val corrected = CoordinateFrames.applyMagneticCalibration(raw, offset)
        assertEquals(20f, corrected.x, 1e-4f)
        assertEquals(0f, corrected.y, 1e-4f)
        assertEquals(40f, corrected.z, 1e-4f)
        assertEquals(44.7213f, corrected.magnitude(), 1e-2f)
    }

    @Test
    fun `fft detects known 10 Hz sinusoid within frequency resolution`() {
        val fs = 100f
        val n = 256
        val samples = FloatArray(n) { i ->
            (2.0 * sin(2.0 * PI * 10.0 * i / fs) + 0.5 * sin(2.0 * PI * 20.0 * i / fs)).toFloat()
        }
        val spec = DspEngine.analyzeSpectrum(samples, fs, WindowType.HANN)
        assertEquals(50f, spec.nyquistHz, 0.01f)
        assertTrue("Expected dominant ~10 Hz, got ${spec.dominantFrequencyHz}", abs(spec.dominantFrequencyHz - 10f) < 0.8f)
        assertTrue("Expected 2nd harmonic near 20 Hz", spec.harmonics.any { it.order == 2 && abs(it.frequencyHz - 20f) < 1.2f })
    }

    @Test
    fun `biquad low pass filter attenuates high frequency component`() {
        val fs = 100f
        val n = 256
        val samples = FloatArray(n) { i ->
            (sin(2.0 * PI * 2.0 * i / fs) + sin(2.0 * PI * 35.0 * i / fs)).toFloat()
        }
        val filtered = DspEngine.applyBiquadFilter(samples, fs, FilterType.LOW_PASS, cutoffHz = 8f)
        val specBefore = DspEngine.analyzeSpectrum(samples, fs)
        val specAfter = DspEngine.analyzeSpectrum(filtered, fs)
        assertTrue(specAfter.dominantFrequencyHz < 5f)
        assertTrue(specAfter.rms < specBefore.rms)
    }

    @Test
    fun `madgwick 6dof fusion converges toward upright gravity orientation`() {
        val fusion = SensorFusionEngine()
        var ts = 1_000_000_000L
        var state = fusion.update(
            timestampNs = ts,
            wallTimeMs = 1000L,
            accelDevice = Vec3(0f, 0f, 9.81f),
            gyroDevice = Vec3.ZERO,
            magCalibratedUt = null,
            gravityDevice = null,
            linearAccelDevice = null,
            rotationVector = null,
            rotationVectorAccuracy = 0,
            magCalibrationQuality = "Unknown",
            magneticDeclinationDeg = null,
            preferredAlgorithm = FusionAlgorithm.MADGWICK_IMU
        )
        repeat(40) {
            ts += 20_000_000L
            state = fusion.update(
                timestampNs = ts,
                wallTimeMs = 1000L + it * 20L,
                accelDevice = Vec3(0f, 0f, 9.81f),
                gyroDevice = Vec3.ZERO,
                magCalibratedUt = null,
                gravityDevice = null,
                linearAccelDevice = null,
                rotationVector = null,
                rotationVectorAccuracy = 0,
                magCalibrationQuality = "Unknown",
                magneticDeclinationDeg = null,
                preferredAlgorithm = FusionAlgorithm.MADGWICK_IMU
            )
        }
        assertEquals(0f, state.pitchDeg, 2.0f)
        assertEquals(0f, state.rollDeg, 2.0f)
    }

    @Test
    fun `anomaly detector flags injected spike without absorbing it into baseline`() {
        val detector = AnomalyDetector().apply { zScoreThreshold = 2.5f }
        for (i in 0 until 25) {
            val res = detector.evaluateScalar(
                sensorKey = "mag_test",
                sensorName = "Magnetometer",
                category = SensorCategory.MAGNETIC,
                value = 48.0f + (i % 3) * 0.1f,
                unit = "µT",
                timestampMs = 1000L + i * 200L,
                sessionId = null,
                minSigmaFloor = 0.5f,
                plausibleCauses = listOf("Test cause"),
                followUp = "Verify"
            )
            assertNull(res)
        }
        val spike = detector.evaluateScalar(
            sensorKey = "mag_test",
            sensorName = "Magnetometer",
            category = SensorCategory.MAGNETIC,
            value = 95.0f,
            unit = "µT",
            timestampMs = 20_000L,
            sessionId = null,
            minSigmaFloor = 0.5f,
            plausibleCauses = listOf("Test spike"),
            followUp = "Verify"
        )
        assertNotNull(spike)
        assertTrue((spike?.deviationScore ?: 0f) > 5f)
        val baselineAfter = detector.getBaselineSnapshot("mag_test")
        assertTrue((baselineAfter?.longTermMean ?: 99f) < 55f)
    }

    @Test
    fun `isolation forest assigns higher score to outlier than cluster points`() {
        val forest = LightweightIsolationForest(numTrees = 24, maxDepth = 6)
        val normalData = List(60) { i ->
            floatArrayOf(0.1f + (i % 4) * 0.02f, 0.02f, 48f + (i % 3) * 0.2f, 200f)
        }
        forest.fit(normalData)
        val inlierScore = forest.anomalyScore(floatArrayOf(0.12f, 0.02f, 48.2f, 200f))
        val outlierScore = forest.anomalyScore(floatArrayOf(6.5f, 3.2f, 140f, 1500f))
        assertTrue("Expected outlier ($outlierScore) > inlier ($inlierScore)", outlierScore > inlierScore)
    }

    @Test
    fun `correlation engine detects lagged cross correlation`() {
        val a = FloatArray(40) { i -> sin(i * 0.4).toFloat() }
        val b = FloatArray(40) { i -> if (i >= 2) sin((i - 2) * 0.4).toFloat() else 0f }
        val (peakCorr, lag) = CorrelationEngine.crossCorrelationPeak(a, b, maxLag = 5)
        assertTrue("Expected strong positive correlation, got $peakCorr", peakCorr > 0.8f)
        assertEquals(2, lag)
    }
}
