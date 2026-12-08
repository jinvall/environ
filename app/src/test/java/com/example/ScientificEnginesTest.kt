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

    @Test
    fun `analytics engine computes distribution moments, regression and coherence`() {
        val fs = 50f
        val a = FloatArray(128) { i -> (10.0 + 2.0 * sin(2.0 * PI * 5.0 * i / fs)).toFloat() }
        val b = FloatArray(128) { i -> (2.0 * a[i] - 5.0).toFloat() }
        val stats = com.example.core.analytics.AnalyticsEngine.computeChannelStats(
            channelKey = "TEST",
            label = "Test Signal",
            unit = "u",
            samples = a,
            sampleRateHz = fs
        )
        assertNotNull(stats)
        assertEquals(10f, stats!!.mean, 0.25f)
        assertEquals(10f, stats.median, 0.35f)
        assertTrue(stats.p95 > stats.p5)
        assertTrue(stats.stdDev > 1.0f)
        assertTrue(stats.stationarityScore > 80f)

        val coherence = com.example.core.analytics.AnalyticsEngine.computePairwiseCoherence(
            labelA = "Signal A",
            labelB = "Signal B",
            samplesA = a,
            samplesB = b,
            sampleRateHz = fs
        )
        assertNotNull(coherence)
        assertEquals(1f, coherence!!.pearsonR, 0.02f)
        assertEquals(1f, coherence.rSquared, 0.02f)
        assertEquals(2f, coherence.slope, 0.05f)
        assertTrue("Expected strong Welch coherence > 0.85, got ${coherence.peakCoherenceValue}", coherence.peakCoherenceValue > 0.85f)

        val hist = com.example.core.analytics.AnalyticsEngine.computeHistogram(a, binsCount = 8)
        assertEquals(8, hist.size)
        assertEquals(128, hist.sumOf { it.count })
    }

    @Test
    fun `dsp acoustic descriptors compute weighting, thd, flatness and octave bands`() {
        val fs = 44100f
        val n = 1024
        val samples = FloatArray(n) { i ->
            (0.8 * sin(2.0 * PI * 1000.0 * i / fs) + 0.08 * sin(2.0 * PI * 2000.0 * i / fs)).toFloat()
        }
        val spec = DspEngine.analyzeSpectrum(samples, fs, WindowType.HANN)
        val desc = DspEngine.analyzeAcousticDescriptors(spec)
        assertTrue("Expected non-empty octave bands", desc.octaveBands.isNotEmpty())
        assertTrue("Expected THD near 10%, got ${desc.thdPercent}", desc.thdPercent in 4f..20f)
        assertTrue("Expected tonal flatness < 0.3, got ${desc.spectralFlatness}", desc.spectralFlatness < 0.3f)
        assertEquals(0.0, DspEngine.aWeightingDb(1000.0), 0.1)
    }

    @Test
    fun `allan deviation is lower for quiet constant signal than noisy signal`() {
        val quiet = FloatArray(64) { 9.81f }
        val noisy = FloatArray(64) { i -> 9.81f + (2.0 * sin(i * 0.35) + 0.8 * (i % 5 - 2)).toFloat() }
        val adQuiet = DspEngine.computeAllanDeviation(quiet, clusterSize = 4)
        val adNoisy = DspEngine.computeAllanDeviation(noisy, clusterSize = 4)
        assertEquals(0f, adQuiet, 1e-4f)
        assertTrue(adNoisy > adQuiet)
    }

    @Test
    fun `vibration classifier separates quiet baseline, mechanical vibration, and acoustic coupling`() {
        val fs = 100f
        val n = 64
        val quiet = FloatArray(n) { 0.002f * sin(2.0 * PI * 3.0 * it / fs).toFloat() }
        val quietRep = com.example.core.analytics.VibrationClassifier.analyze(
            timestampMs = 1000L,
            linearAccelSamples = quiet,
            accelMagSamples = quiet,
            gyroMagSamples = FloatArray(n) { 0.001f },
            jerkSamples = FloatArray(n) { 0.01f },
            micDbFsSamples = FloatArray(n) { -68f },
            accelSampleRateHz = fs,
            vibrationVelocityMmS = 0.03f,
            audio = com.example.core.model.AudioMetrics(isCapturing = true, relativeDbFs = -68f)
        )
        assertEquals(com.example.core.model.VibrationStateLevel.QUIET, quietRep.stateLevel)
        assertEquals(com.example.core.model.VibrationOriginClass.NONE, quietRep.originClass)

        // Mechanical excitation: strong accel + gyro rocking + quiet microphone
        val mechAcc = FloatArray(n) { i -> 0.45f * sin(2.0 * PI * 14.0 * i / fs).toFloat() }
        val mechGyro = FloatArray(n) { i -> 0.14f * sin(2.0 * PI * 14.0 * i / fs).toFloat() }
        val mechRep = com.example.core.analytics.VibrationClassifier.analyze(
            timestampMs = 2000L,
            linearAccelSamples = mechAcc,
            accelMagSamples = mechAcc,
            gyroMagSamples = mechGyro,
            jerkSamples = FloatArray(n) { 2.1f },
            micDbFsSamples = FloatArray(n) { -62f },
            accelSampleRateHz = fs,
            vibrationVelocityMmS = 1.6f,
            audio = com.example.core.model.AudioMetrics(isCapturing = true, relativeDbFs = -62f)
        )
        assertEquals(com.example.core.model.VibrationStateLevel.VIBRATION, mechRep.stateLevel)
        assertEquals(com.example.core.model.VibrationOriginClass.MECHANICAL, mechRep.originClass)

        // Acoustically-derived microvibration: subtle accel modulation coupled with loud low-frequency acoustic wave and zero gyro rotation
        val envelope = FloatArray(n) { i -> (0.5 + 0.5 * sin(2.0 * PI * 2.0 * i / fs)).toFloat() }
        val acousAcc = FloatArray(n) { i -> 0.055f * envelope[i] * sin(2.0 * PI * 24.0 * i / fs).toFloat() }
        val micWave = FloatArray(n) { i -> -36f + 14f * envelope[i] }
        val acousRep = com.example.core.analytics.VibrationClassifier.analyze(
            timestampMs = 3000L,
            linearAccelSamples = acousAcc,
            accelMagSamples = acousAcc,
            gyroMagSamples = FloatArray(n) { 0.002f },
            jerkSamples = FloatArray(n) { 0.08f },
            micDbFsSamples = micWave,
            accelSampleRateHz = fs,
            vibrationVelocityMmS = 0.25f,
            audio = com.example.core.model.AudioMetrics(
                isCapturing = true,
                relativeDbFs = -22f,
                dominantFrequencyHz = 95f,
                octaveBands = listOf(com.example.core.model.OctaveBandLevel(125f, "125", -18f))
            )
        )
        assertEquals(com.example.core.model.VibrationStateLevel.MICROVIBRATION, acousRep.stateLevel)
        assertEquals(com.example.core.model.VibrationOriginClass.ACOUSTICALLY_DERIVED, acousRep.originClass)
    }

    @Test
    fun `grid source localizer pinpoints injected acoustic hotspot on 4x4 grid`() {
        val survey = com.example.core.model.GridSurveyConfig(
            id = 1L,
            name = "Lab Grid",
            rows = 4,
            cols = 4,
            cellSpacingMeters = 0.5f,
            activeMetric = com.example.core.model.GridPlotMetric.VIBRATION_VELOCITY
        )
        // True hotspot placed at (row = 2, col = 3) -> (x = 1.5 m, y = 1.0 m)
        val cells = mutableListOf<com.example.core.model.GridCellReading>()
        for (r in 0 until 4) {
            for (c in 0 until 4) {
                val distSq = (r - 2) * (r - 2) + (c - 3) * (c - 3)
                val vib = 0.08f + 1.4f / (1f + distSq * 1.8f)
                cells.add(
                    com.example.core.model.GridCellReading(
                        surveyId = 1L,
                        row = r,
                        col = c,
                        capturedAtMs = 1000L,
                        sampleCount = 10,
                        vibrationMmS = vib,
                        microVibrationAcMs2 = vib * 0.06f,
                        vibrationDomHz = 120f,
                        vibrationState = if (distSq <= 1) com.example.core.model.VibrationStateLevel.MICROVIBRATION else com.example.core.model.VibrationStateLevel.QUIET,
                        originClass = if (distSq <= 1) com.example.core.model.VibrationOriginClass.ACOUSTICALLY_DERIVED else com.example.core.model.VibrationOriginClass.NONE,
                        mechanicalScore = 0.15f,
                        acousticScore = if (distSq <= 1) 0.85f else 0.1f,
                        acousticDbFs = if (distSq <= 1) -24f else -65f,
                        acousticDomHz = 120f,
                        magTotalUt = 48f,
                        magDeltaUt = 0.2f,
                        lux = 250f,
                        pressureHpa = 1013f,
                        compositeAnomalyScore = vib * 3f
                    )
                )
            }
        }
        val est = com.example.core.analytics.GridSourceLocalizer.analyzeGrid(survey, cells, com.example.core.model.GridPlotMetric.VIBRATION_VELOCITY)
        assertEquals(2, est.peakRow)
        assertEquals(3, est.peakCol)
        assertTrue((est.estimatedXMeters ?: 0f) > 1.15f)
        assertTrue((est.estimatedYMeters ?: 0f) > 0.70f)
        assertTrue(est.gradientVectors.isNotEmpty())
        assertTrue(est.inferredSourceType.contains("Acoustically-Derived"))
    }

    @Test
    fun `physics experiment engine computes pendulum gravity, doppler velocity, autocorrelation and spring damping`() {
        // 1. Pendulum with known period T = 2.0 s and L = 0.993 m -> g ~ 9.80 m/s^2
        val pendulumPts = (0..120).map { i ->
            val t = i * 0.05f
            val valA = sin(2.0 * PI * t / 2.0).toFloat()
            com.example.core.model.ExperimentSamplePoint(t, valA, 0f, valA)
        }
        val pendRes = com.example.core.analytics.PhysicsExperimentEngine.analyzePendulum(pendulumPts, lengthMeters = 0.993f)
        assertNotNull(pendRes)
        assertEquals(2.0f, pendRes!!.periodSec, 0.08f)
        assertEquals(9.81f, pendRes.gravityMs2, 0.6f)

        // 2. Doppler effect at f0 = 1000 Hz shifted +29.1 Hz -> v ~ 10 m/s
        val dop = com.example.core.analytics.PhysicsExperimentEngine.computeDoppler(peakFreqHz = 1029.1f, baseFreqHz = 1000f, speedOfSoundMs = 343.2f)
        assertEquals(29.1f, dop.deltaHz, 0.1f)
        assertEquals(10.0f, dop.radialVelocityMs, 0.25f)

        // 3. Time-domain normalized autocorrelation on 220 Hz sinusoid
        val sr = 4410f
        val pcm = FloatArray(441) { i -> sin(2.0 * PI * 220.0 * i / sr).toFloat() }
        val auto = com.example.core.analytics.PhysicsExperimentEngine.computeNormalizedAutocorrelation(pcm, sr, minFreqHz = 60f, maxFreqHz = 800f)
        assertNotNull(auto)
        assertEquals(220f, auto!!.frequencyHz, 6f)

        // 4. Damped spring oscillator (f0 = 2.0 Hz, m = 0.5 kg) -> k = 0.5 * (4*pi)^2 ~ 78.96 N/m
        val springPts = (0..160).map { i ->
            val t = i * 0.025f
            val decay = kotlin.math.exp(-0.2 * t)
            val v = (decay * sin(2.0 * PI * 2.0 * t)).toFloat()
            com.example.core.model.ExperimentSamplePoint(t, v, abs(v), v)
        }
        val springRes = com.example.core.analytics.PhysicsExperimentEngine.analyzeSpringOscillator(springPts, massKg = 0.5f)
        assertNotNull(springRes)
        assertEquals(2.0f, springRes!!.frequencyHz, 0.12f)
        assertTrue(springRes.dampingRatio > 0.005f)
        assertEquals(78.96f, springRes.springConstantNm, 10f)
    }

    @Test
    fun `custom experiment threshold event counter computes rpm and json round-trip succeeds`() {
        val cfg = com.example.core.model.CustomExperimentConfig(
            name = "Wheel Tachometer",
            description = "Counts magnetic pulses per rotation",
            channelAName = "MAG_TOTAL",
            analysisMode = com.example.core.model.ExperimentAnalysisMode.THRESHOLD_EVENT_COUNTER,
            unitLabel = "µT",
            threshold = 60f,
            toneEnabled = true,
            toneFreqHz = 520f
        )
        // 1 pulse per 0.5s -> 2 Hz = 120 RPM
        val pts = (0..60).map { i ->
            val t = i * 0.05f
            val cyclePos = (t % 0.5f)
            val signal = if (cyclePos < 0.15f) 85f else 45f
            com.example.core.model.ExperimentSamplePoint(t, signal, null, signal)
        }
        val res = com.example.core.analytics.PhysicsExperimentEngine.evaluateCustomExperiment(cfg, pts)
        assertTrue(res.metrics.any { it.label == "RPM" && it.value.toFloat() in 110f..130f })

        val json = com.example.core.analytics.PhysicsExperimentEngine.toJsonString(cfg)
        val decoded = com.example.core.analytics.PhysicsExperimentEngine.fromJsonString(json)
        assertNotNull(decoded)
        assertEquals("Wheel Tachometer", decoded?.name)
        assertEquals(com.example.core.model.ExperimentAnalysisMode.THRESHOLD_EVENT_COUNTER, decoded?.analysisMode)
        assertEquals(520f, decoded?.toneFreqHz ?: 0f, 0.1f)
    }
}
