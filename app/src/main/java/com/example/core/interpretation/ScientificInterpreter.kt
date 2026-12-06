package com.example.core.interpretation

import com.example.core.dsp.SpectrumResult
import com.example.core.model.AnomalyRecord
import com.example.core.model.AudioMetrics
import com.example.core.model.CorrelationRecord
import com.example.core.model.EnvironmentMetrics
import com.example.core.model.EvidenceCategory
import com.example.core.model.MagneticMetrics
import com.example.core.model.NarrativeItem
import com.example.core.model.OrientationState
import com.example.core.model.ScientificExplanation
import kotlin.math.abs

/**
 * Translates raw and fused sensor telemetry into transparent 10-point scientific
 * explanations and event-driven environmental narrative reports.
 */
object ScientificInterpreter {

    fun explainOrientationAndMotion(
        orientation: OrientationState,
        accelSpectrum: SpectrumResult?
    ): ScientificExplanation {
        val gMag = orientation.gravityDevice.magnitude()
        val linMag = orientation.linearAccelDevice.magnitude()
        val gyroMag = orientation.angularVelocityRadS.magnitude()
        val isMoving = linMag > 0.35f || gyroMag > 0.12f
        val domHz = accelSpectrum?.dominantFrequencyHz ?: 0f

        val currentText = buildString {
            append("Pitch ${"%.1f".format(orientation.pitchDeg)}°, Roll ${"%.1f".format(orientation.rollDeg)}°, ")
            append("Yaw ${"%.1f".format(orientation.yawDeg)}° | ")
            append("|a_lin|=${"%.2f".format(linMag)} m/s², |ω|=${"%.2f".format(gyroMag)} rad/s")
        }

        val significance = when {
            linMag > 2.5f || gyroMag > 1.2f -> "High dynamic motion or rotation detected."
            isMoving -> "Moderate movement or vibration above stationary noise floor."
            domHz > 1f && (accelSpectrum?.dominantMagnitude ?: 0f) > 0.08f ->
                "Gravity-dominated signal with periodic oscillation near ${"%.1f".format(domHz)} Hz."
            else -> "Gravity-dominated stationary state (|g|=${"%.2f".format(gMag)} m/s²)."
        }

        return ScientificExplanation(
            sensorName = "Inertial Motion Suite (Accel + Gyro + Fusion)",
            whatMeasured = "Linear acceleration (gravity + inertial force) and 3-axis angular velocity.",
            physicalQuantity = "Specific force (m/s²), angular rate (rad/s), and 3D attitude",
            currentValueText = currentText,
            unit = "m/s², rad/s, deg",
            baselineText = "Stationary Earth gravity ≈ 9.81 m/s²; linear accel ≈ 0.00 m/s²; angular rate ≈ 0.00 rad/s.",
            hasChanged = isMoving,
            changeSignificance = significance,
            plausibleCauses = if (isMoving) {
                listOf("Physical handling or relocation of the device", "Surface vibration or mechanical oscillation", "MEMS thermal/bias drift")
            } else {
                listOf("Device resting on a stable surface", "Micro-seismic or building floor noise within sensor floor")
            },
            supportingSensors = listOf("Accelerometer", "Gyroscope", "Gravity", "Rotation Vector"),
            uncertainties = listOf(
                "Dead-reckoning translation drifts rapidly over seconds due to double integration of acceleration.",
                "Gyroscope bias estimation updates only during stationary periods."
            ),
            evidenceCategory = EvidenceCategory.DERIVED
        )
    }

    fun explainMagnetic(mag: MagneticMetrics): ScientificExplanation {
        if (!mag.available) {
            return ScientificExplanation(
                sensorName = "3-Axis Magnetometer",
                whatMeasured = "Ambient magnetic flux density",
                physicalQuantity = "Magnetic flux density B",
                currentValueText = "Unavailable",
                unit = "µT",
                baselineText = "Typical Earth geomagnetic field: 25–65 µT",
                hasChanged = false,
                changeSignificance = "No magnetometer hardware reported by Android SensorManager.",
                plausibleCauses = emptyList(),
                supportingSensors = emptyList(),
                uncertainties = listOf("Measurement impossible without magnetometer hardware."),
                evidenceCategory = EvidenceCategory.UNKNOWN
            )
        }
        val delta = mag.orientationIndependentDeltaUt
        val changed = abs(delta) > 4.0f
        return ScientificExplanation(
            sensorName = "3-Axis Magnetometer",
            whatMeasured = "Total and directional magnetic flux density (Bx, By, Bz).",
            physicalQuantity = "Magnetic flux density B = sqrt(Bx² + By² + Bz²)",
            currentValueText = "|B|=${"%.2f".format(mag.totalMagnitudeUt)} µT (Bx=${"%.1f".format(mag.bxUt)}, By=${"%.1f".format(mag.byUt)}, Bz=${"%.1f".format(mag.bzUt)})",
            unit = "µT",
            baselineText = "Established baseline ${"%.2f".format(mag.baselineUt)} µT (Earth typical 25–65 µT).",
            hasChanged = changed,
            changeSignificance = if (changed) {
                "Magnitude shifted by ${"%+.2f".format(delta)} µT relative to long-term baseline (orientation-independent scalar check)."
            } else {
                "Within ${"%.2f".format(abs(delta))} µT of established baseline."
            },
            plausibleCauses = listOf(
                "Permanent magnets, speakers, or magnetic phone cases",
                "Ferromagnetic steel structures or furniture",
                "DC/low-frequency current in nearby wiring, motors, transformers, or power supplies",
                "Incomplete hard-iron calibration during device rotation"
            ),
            supportingSensors = listOf("Rotation Vector (for world-frame projection)", "Accelerometer / Gyroscope (to separate rotation from external field changes)"),
            uncertainties = listOf(
                "A phone magnetometer measures DC/low-frequency magnetic flux only — it cannot measure RF transmissions or uniquely identify the physical source.",
                "Calibration status: ${mag.calibrationQuality}."
            ),
            evidenceCategory = EvidenceCategory.MEASURED
        )
    }

    fun explainEnvironment(env: EnvironmentMetrics): ScientificExplanation {
        val parts = mutableListOf<String>()
        env.pressureHpa?.let { parts.add("Pressure ${"%.2f".format(it)} hPa (${env.pressureTrendLabel})") }
        env.illuminanceLux?.let { parts.add("Light ${"%.1f".format(it)} lx") }
        env.relativeHumidityPct?.let { parts.add("Humidity ${"%.1f".format(it)}%") }
        env.ambientTempC?.let { parts.add("Ambient Temp ${"%.1f".format(it)}°C") }
        if (parts.isEmpty()) parts.add("No dedicated atmospheric/ambient sensors reporting; only internal thermal telemetry is active.")

        return ScientificExplanation(
            sensorName = "Atmospheric & Ambient Sensors",
            whatMeasured = "Barometric air pressure, optical illuminance, proximity, and ambient temperature/humidity where hardware exists.",
            physicalQuantity = "Pressure (hPa), Illuminance (lx), Distance (cm), Temperature (°C)",
            currentValueText = parts.joinToString(" | "),
            unit = "hPa / lx / °C",
            baselineText = "Standard sea-level pressure 1013.25 hPa; indoor lighting typically 100–500 lx.",
            hasChanged = abs(env.pressureTrendHpaPerHour ?: 0f) > 1.0f || env.luxVariance > 250f,
            changeSignificance = env.pressureTrendLabel,
            plausibleCauses = listOf(
                "Barometric pressure changes reflect altitude changes (~1 hPa per 8.4 m) or synoptic weather shifts.",
                "Illuminance changes reflect shadowing, luminaire switching, or device orientation relative to light sources.",
                "Battery temperature (${env.batteryTempC?.let { "${"%.1f".format(it)}°C" } ?: "N/A"}) reflects internal device self-heating, NOT room temperature."
            ),
            supportingSensors = listOf("Barometer", "Light Sensor", "Proximity", "Battery Thermal Telemetry"),
            uncertainties = listOf(
                "Standard smartphones cannot measure air quality, particulate matter, radiation, or gas concentrations without external sensors.",
                "Barometric altitude assumes ISA sea-level pressure unless calibrated to local weather."
            ),
            evidenceCategory = EvidenceCategory.MEASURED
        )
    }

    fun explainAudio(audio: AudioMetrics): ScientificExplanation {
        return ScientificExplanation(
            sensorName = "Microphone Acoustic Pipeline",
            whatMeasured = "Unweighted PCM audio waveform and Short-Time FFT spectrum.",
            physicalQuantity = "Relative digital amplitude (dBFS), RMS, dominant frequency (Hz)",
            currentValueText = if (audio.isCapturing) {
                "RMS ${"%.1f".format(audio.relativeDbFs)} dBFS | Peak ${"%.1f".format(audio.dominantFrequencyHz)} Hz | ${audio.classification}"
            } else {
                "Capture inactive (microphone permission or user start required)"
            },
            unit = "dBFS / Hz",
            baselineText = "Quiet room digital floor typically -55 to -75 dBFS (uncalibrated).",
            hasChanged = audio.transientDetected || audio.periodicDetected,
            changeSignificance = audio.classification,
            plausibleCauses = listOf(
                "Airborne acoustic waves from voices, HVAC, motors, or electronic hum",
                "Structure-borne vibration transmitted through a desk or hand",
                "Wind or handling noise across microphone port"
            ),
            supportingSensors = listOf("Accelerometer (for structure-borne vibration correlation)"),
            uncertainties = listOf(
                "Consumer phone microphones are uncalibrated; dBFS is relative to ADC full scale, not certified dB SPL.",
                "Signal classification describes spectral shape, not guaranteed identification of the physical sound source."
            ),
            evidenceCategory = if (audio.isCapturing) EvidenceCategory.MEASURED else EvidenceCategory.UNKNOWN
        )
    }

    fun buildNarrative(
        timestampMs: Long,
        orientation: OrientationState,
        mag: MagneticMetrics,
        env: EnvironmentMetrics,
        audio: AudioMetrics,
        accelSpectrum: SpectrumResult?,
        anomalies: List<AnomalyRecord>,
        correlations: List<CorrelationRecord>
    ): NarrativeItem {
        val linMag = orientation.linearAccelDevice.magnitude()
        val gyroMag = orientation.angularVelocityRadS.magnitude()
        val orientationStable = linMag < 0.25f && gyroMag < 0.08f

        val obsLines = mutableListOf<String>()
        obsLines.add(
            if (orientationStable) {
                "Device orientation is currently stable (pitch ${"%.1f".format(orientation.pitchDeg)}°, roll ${"%.1f".format(orientation.rollDeg)}°)."
            } else {
                "Device is experiencing dynamic motion (|a_lin|=${"%.2f".format(linMag)} m/s², |ω|=${"%.2f".format(gyroMag)} rad/s)."
            }
        )
        obsLines.add("Gravity vector remains consistent at ${"%.2f".format(orientation.gravityDevice.magnitude())} m/s².")

        if (accelSpectrum != null && accelSpectrum.dominantMagnitude > 0.04f && accelSpectrum.dominantFrequencyHz > 1f) {
            obsLines.add("An oscillation near ${"%.1f".format(accelSpectrum.dominantFrequencyHz)} Hz is present in the accelerometer signal.")
        }
        if (mag.available) {
            val magDelta = mag.orientationIndependentDeltaUt
            if (abs(magDelta) > 3.5f) {
                obsLines.add("The magnetometer registers a ${"%+.1f".format(magDelta)} µT deviation from its ${"%.1f".format(mag.baselineUt)} µT baseline.")
            } else {
                obsLines.add("Magnetic flux is steady near ${"%.1f".format(mag.totalMagnitudeUt)} µT (${mag.calibrationQuality}).")
            }
        }
        if (audio.isCapturing && audio.periodicDetected) {
            obsLines.add("The microphone detects a periodic acoustic component near ${"%.1f".format(audio.dominantFrequencyHz)} Hz.")
        }
        env.pressureHpa?.let {
            obsLines.add("Barometric pressure reads ${"%.2f".format(it)} hPa (${env.pressureTrendLabel}).")
        }

        val recentCorr = correlations.firstOrNull { timestampMs - it.timestampMs < 20_000L }
        val recentAnom = anomalies.firstOrNull { timestampMs - it.startTimeMs < 20_000L }

        val headline = when {
            recentAnom != null -> "${recentAnom.severity.label}: ${recentAnom.sensorName} deviation (${"%.1f".format(recentAnom.deviationScore)}σ)"
            recentCorr != null -> "Correlated Activity: ${recentCorr.sensorA} & ${recentCorr.sensorB}"
            !orientationStable -> "Dynamic Motion & Attitude Transition"
            else -> "Nominal Environmental Observation"
        }

        val interpretation = buildString {
            if (recentCorr != null) {
                append(recentCorr.summary)
                append(" Temporal or spectral overlap suggests a possible relationship, though available measurements do not establish a common physical source.")
            } else if (recentAnom != null) {
                append("${recentAnom.sensorName} deviated from its baseline (${recentAnom.algorithm}). ")
                append("Plausible explanations include: ${recentAnom.possibleExplanations.take(2).joinToString("; ")}.")
            } else if (orientationStable) {
                append("Physical forces and ambient fields are within established baselines for the active environmental profile.")
            } else {
                append("Measured inertial changes reflect device movement or vibration.")
            }
        }

        val evidenceSummary = buildString {
            append("Orientation source: ${orientation.sourceLabel} (conf ${(orientation.confidence * 100).toInt()}%). ")
            if (mag.available) append("Mag |B|=${"%.2f".format(mag.totalMagnitudeUt)} µT. ")
            if (accelSpectrum != null) append("Accel Nyquist=${"%.1f".format(accelSpectrum.nyquistHz)} Hz.")
        }

        return NarrativeItem(
            id = "nar_$timestampMs",
            timestampMs = timestampMs,
            headline = headline,
            observation = obsLines.joinToString(" "),
            evidence = evidenceSummary,
            interpretation = interpretation,
            confidence = recentCorr?.confidence ?: recentAnom?.confidence ?: orientation.confidence,
            alternatives = listOf(
                "Normal environmental variation or uncalibrated sensor offset",
                "User handling or proximity to electronics/metal",
                "Hardware sampling jitter or thermal drift"
            ),
            limitations = listOf(
                "Single-point observations cannot reconstruct 3D spatial fields or localize external emitters.",
                "Magnetometer data reflects low-frequency magnetic flux, not RF spectrum."
            ),
            evidenceCategory = if (recentCorr != null || recentAnom != null) EvidenceCategory.INFERRED else EvidenceCategory.DERIVED
        )
    }
}
