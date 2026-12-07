package com.example.core.analytics

import com.example.core.correlation.CorrelationEngine
import com.example.core.dsp.DspEngine
import com.example.core.dsp.FilterType
import com.example.core.dsp.WindowType
import com.example.core.model.AudioMetrics
import com.example.core.model.VibrationAnalysisReport
import com.example.core.model.VibrationOriginClass
import com.example.core.model.VibrationStateLevel
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.sqrt

/**
 * Discriminates stationary baseline, subtle microvibration, and macro structural vibration,
 * and infers whether excitation is mechanically derived (solid-borne / rotational / contact)
 * or acoustically derived (airborne acoustic pressure waves coupling into the chassis/surface).
 */
object VibrationClassifier {

    fun analyze(
        timestampMs: Long,
        linearAccelSamples: FloatArray,
        accelMagSamples: FloatArray,
        gyroMagSamples: FloatArray,
        jerkSamples: FloatArray,
        micDbFsSamples: FloatArray,
        accelSampleRateHz: Float,
        vibrationVelocityMmS: Float,
        audio: AudioMetrics
    ): VibrationAnalysisReport {
        val motionRaw = if (linearAccelSamples.size >= 12) linearAccelSamples else accelMagSamples
        if (motionRaw.size < 8) {
            return VibrationAnalysisReport(
                timestampMs = timestampMs,
                micCapturing = audio.isCapturing,
                summary = "Collecting inertial samples for microvibration analysis..."
            )
        }

        // Strip DC gravity/offset then apply >2 Hz high-pass filter when sampling rate permits
        val meanMotion = motionRaw.average().toFloat()
        val demeaned = FloatArray(motionRaw.size) { motionRaw[it] - meanMotion }
        val acSignal = if (accelSampleRateHz > 10f && demeaned.size >= 16) {
            DspEngine.applyBiquadFilter(
                samples = demeaned,
                sampleRateHz = accelSampleRateHz,
                filterType = FilterType.HIGH_PASS,
                cutoffHz = 2.0f
            )
        } else {
            demeaned
        }

        val settleOffset = if (acSignal.size > 20) 4 else 0
        var sumSq = 0.0
        var peakAc = 0f
        var count = 0
        for (i in settleOffset until acSignal.size) {
            val v = acSignal[i]
            sumSq += v * v
            val av = abs(v)
            if (av > peakAc) peakAc = av
            count++
        }
        val acRms = if (count > 0) sqrt(sumSq / count).toFloat() else 0f

        val spectrum = if (acSignal.size >= 16) {
            DspEngine.analyzeSpectrum(acSignal, accelSampleRateHz.coerceAtLeast(10f), WindowType.HANN)
        } else null
        val domVibHz = spectrum?.dominantFrequencyHz ?: 0f
        val sortedMags = spectrum?.magnitudes?.drop(1)?.sorted().orEmpty()
        val noiseFloorMag = if (sortedMags.isNotEmpty()) sortedMags[sortedMags.size / 2] else 1e-4f
        val domMag = spectrum?.dominantMagnitude ?: 0f
        val vibSpectralSnrDb = if (domMag > 1e-5f) {
            (20.0 * log10(max(domMag / max(noiseFloorMag, 1e-5f), 1f).toDouble())).toFloat()
        } else 0f

        // AC gyroscope angular rate RMS (strips constant bias)
        val gyroAcRms = if (gyroMagSamples.size >= 8) {
            val gMean = gyroMagSamples.average().toFloat()
            sqrt(gyroMagSamples.map { (it - gMean) * (it - gMean) }.average()).toFloat()
        } else 0f

        val jerkRms = if (jerkSamples.size >= 6) {
            sqrt(jerkSamples.map { it * it }.average()).toFloat()
        } else 0f

        // 1. State level: Quiet vs Microvibration vs Macro Vibration
        val stateLevel = when {
            acRms >= 0.18f || vibrationVelocityMmS >= 0.85f -> VibrationStateLevel.VIBRATION
            acRms >= 0.014f ||
                vibrationVelocityMmS >= 0.11f ||
                (vibSpectralSnrDb >= 14f && acRms >= 0.008f) -> VibrationStateLevel.MICROVIBRATION
            else -> VibrationStateLevel.QUIET
        }

        // 2. Acoustic & Cross-Sensor Coupling features
        val lowBandDb = audio.octaveBands
            .filter { it.centerHz <= 500f }
            .maxOfOrNull { it.levelDb } ?: -90f

        var accelMicCorr = 0f
        var accelMicCoherence = 0f
        if (audio.isCapturing && micDbFsSamples.size >= 12 && acSignal.size >= 12) {
            val nOverlap = minOf(micDbFsSamples.size, acSignal.size, 64)
            val aEnvelope = FloatArray(nOverlap) { idx ->
                val srcIdx = acSignal.size - nOverlap + idx
                abs(acSignal[srcIdx])
            }
            val mSlice = micDbFsSamples.copyOfRange(micDbFsSamples.size - nOverlap, micDbFsSamples.size)
            val (peakLagCorr, _) = CorrelationEngine.crossCorrelationPeak(aEnvelope, mSlice, maxLag = 6)
            accelMicCorr = peakLagCorr
            if (nOverlap >= 32) {
                val (_, _, cohPeak) = DspEngine.computeSpectralCoherence(
                    aEnvelope,
                    mSlice,
                    sampleRateHz = 20f
                )
                accelMicCoherence = cohPeak.second
            }
        }

        // 3. Mechanical vs Acoustic origin scoring
        var mechScore = 0f
        var acousScore = 0f
        val evidence = mutableListOf<String>()

        if (stateLevel == VibrationStateLevel.QUIET) {
            val summary = if (audio.isCapturing) {
                "Stationary floor: AC RMS ${"%.4f".format(acRms)} m/s², mic ${"%.1f".format(audio.relativeDbFs)} dBFS."
            } else {
                "Stationary floor: AC RMS ${"%.4f".format(acRms)} m/s² (enable mic for acoustic check)."
            }
            return VibrationAnalysisReport(
                timestampMs = timestampMs,
                stateLevel = stateLevel,
                originClass = VibrationOriginClass.NONE,
                linearAcRmsMs2 = acRms,
                peakAcAccelMs2 = peakAc,
                vibrationVelocityMmS = vibrationVelocityMmS,
                gyroAcRmsRadS = gyroAcRms,
                jerkRmsMs3 = jerkRms,
                dominantVibHz = domVibHz,
                vibSpectralSnrDb = vibSpectralSnrDb,
                micCapturing = audio.isCapturing,
                acousticDbFs = audio.relativeDbFs,
                lowBandAcousticDb = lowBandDb,
                acousticDominantHz = audio.dominantFrequencyHz,
                accelMicCorrelation = accelMicCorr,
                accelMicCoherencePeak = accelMicCoherence,
                mechanicalScore = 0f,
                acousticScore = 0f,
                confidence = 0.88f,
                summary = summary,
                evidencePoints = listOf("AC acceleration and ISO velocity sit within static MEMS floor.")
            )
        }

        // Mechanical cues
        val gyroComponent = (gyroAcRms / 0.045f).coerceIn(0f, 1f) * 0.38f
        val structuralMotionRatio = if (audio.isCapturing) {
            // High vibration while airborne dBFS remains weak indicates direct solid-borne coupling
            val quietMicBoost = if (audio.relativeDbFs < -46f) 0.40f else if (audio.relativeDbFs < -36f) 0.22f else 0.06f
            quietMicBoost
        } else {
            0.35f
        }
        val jerkComponent = (jerkRms / 1.4f).coerceIn(0f, 1f) * 0.22f
        val tonalLowFreqComponent = if (domVibHz in 1.5f..60f && vibSpectralSnrDb >= 10f && gyroAcRms > 0.008f) 0.16f else 0f
        mechScore = (gyroComponent + structuralMotionRatio + jerkComponent + tonalLowFreqComponent).coerceIn(0f, 1f)

        // Acoustic cues (only meaningful when microphone is capturing)
        if (audio.isCapturing) {
            val splScore = ((audio.relativeDbFs + 58f) / 30f).coerceIn(0f, 1f) * 0.36f
            val lowBandScore = ((lowBandDb + 52f) / 28f).coerceIn(0f, 1f) * 0.26f
            val couplingScore = max(abs(accelMicCorr), accelMicCoherence).coerceIn(0f, 1f) * 0.28f
            val lowGyroAcousticPenaltyBypass = if (gyroAcRms < 0.015f && audio.relativeDbFs > -44f) 0.18f else 0f
            acousScore = (splScore + lowBandScore + couplingScore + lowGyroAcousticPenaltyBypass).coerceIn(0f, 1f)
        }

        val originClass = when {
            !audio.isCapturing -> VibrationOriginClass.UNVERIFIED_MIC_OFF
            acousScore >= 0.52f && mechScore >= 0.52f && abs(acousScore - mechScore) < 0.16f ->
                VibrationOriginClass.MIXED_COUPLED
            acousScore >= mechScore + 0.08f && acousScore >= 0.42f ->
                VibrationOriginClass.ACOUSTICALLY_DERIVED
            else -> VibrationOriginClass.MECHANICAL
        }

        if (gyroAcRms > 0.015f) {
            evidence.add("Rotational coupling |ω_ac|=${"%.3f".format(gyroAcRms)} rad/s supports structural tilt/rocking")
        } else {
            evidence.add("Minimal gyro rotation (${"%.4f".format(gyroAcRms)} rad/s) favors translational/pressure excitation")
        }
        if (domVibHz > 1f) {
            evidence.add("Dominant inertial oscillation @ ${"%.1f".format(domVibHz)} Hz (SNR ${"%.1f".format(vibSpectralSnrDb)} dB)")
        }
        if (audio.isCapturing) {
            evidence.add("Airborne acoustic ${"%.1f".format(audio.relativeDbFs)} dBFS (low-band ${"%.1f".format(lowBandDb)} dB @ ${"%.0f".format(audio.acousticDomOrZero())} Hz)")
            if (abs(accelMicCorr) > 0.3f || accelMicCoherence > 0.35f) {
                evidence.add("Accel-Mic envelope corr=${"%+.2f".format(accelMicCorr)}, coherence C²=${"%.2f".format(accelMicCoherence)}")
            }
        } else {
            evidence.add("Microphone capture is off — acoustic derivation cannot be verified.")
        }

        val confidence = when (originClass) {
            VibrationOriginClass.UNVERIFIED_MIC_OFF -> 0.42f
            VibrationOriginClass.MIXED_COUPLED -> 0.65f
            else -> (0.50f + abs(mechScore - acousScore) * 0.65f).coerceIn(0.45f, 0.94f)
        }

        val summary = when (originClass) {
            VibrationOriginClass.MECHANICAL ->
                "${stateLevel.label} classified as Mechanically Derived (${"%.3f".format(acRms)} m/s² AC, ${"%.2f".format(vibrationVelocityMmS)} mm/s)."
            VibrationOriginClass.ACOUSTICALLY_DERIVED ->
                "${stateLevel.label} classified as Acoustically Derived (${"%.1f".format(audio.relativeDbFs)} dBFS coupled with ${"%.3f".format(acRms)} m/s²)."
            VibrationOriginClass.MIXED_COUPLED ->
                "${stateLevel.label} with both solid-borne mechanical and airborne acoustic signatures."
            VibrationOriginClass.UNVERIFIED_MIC_OFF ->
                "${stateLevel.label} detected (${"%.3f".format(acRms)} m/s² AC); enable microphone to distinguish mechanical vs acoustic."
            VibrationOriginClass.NONE -> "Nominal baseline."
        }

        return VibrationAnalysisReport(
            timestampMs = timestampMs,
            stateLevel = stateLevel,
            originClass = originClass,
            linearAcRmsMs2 = acRms,
            peakAcAccelMs2 = peakAc,
            vibrationVelocityMmS = vibrationVelocityMmS,
            gyroAcRmsRadS = gyroAcRms,
            jerkRmsMs3 = jerkRms,
            dominantVibHz = domVibHz,
            vibSpectralSnrDb = vibSpectralSnrDb,
            micCapturing = audio.isCapturing,
            acousticDbFs = audio.relativeDbFs,
            lowBandAcousticDb = lowBandDb,
            acousticDominantHz = audio.dominantFrequencyHz,
            accelMicCorrelation = accelMicCorr,
            accelMicCoherencePeak = accelMicCoherence,
            mechanicalScore = mechScore,
            acousticScore = acousScore,
            confidence = confidence,
            summary = summary,
            evidencePoints = evidence
        )
    }

    private fun AudioMetrics.acousticDomOrZero(): Float =
        if (dominantFrequencyHz > 0f) dominantFrequencyHz else 0f
}
