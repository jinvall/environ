package com.example.core.model

import com.example.core.math.Quat
import com.example.core.math.Vec3

enum class EvidenceCategory(val label: String) {
    MEASURED("MEASURED"),
    DERIVED("DERIVED"),
    INFERRED("INFERRED"),
    UNKNOWN("UNKNOWN")
}

enum class SensorStatus(val label: String) {
    ACTIVE("Active"),
    AVAILABLE("Available"),
    UNAVAILABLE("Unavailable"),
    PERMISSION_REQUIRED("Permission Required"),
    UNSUPPORTED("Unsupported"),
    TEMPORARILY_UNAVAILABLE("Temporarily Unavailable"),
    ERROR("Error")
}

enum class SensorCategory(val label: String) {
    MOTION("Motion"),
    MAGNETIC("Magnetic"),
    ENVIRONMENTAL("Environmental"),
    POSITIONING("Positioning"),
    AUDIO("Audio"),
    OPTICAL("Optical"),
    TELEMETRY("System Telemetry"),
    EXTERNAL("External Hardware"),
    OTHER("Other")
}

enum class SamplingMode(
    val label: String,
    val delayUs: Int,
    val maxReportLatencyUs: Int,
    val impactSummary: String
) {
    LOW_POWER(
        label = "Low-Power (~5 Hz)",
        delayUs = 200_000,
        maxReportLatencyUs = 400_000,
        impactSummary = "Minimal battery and CPU load; suitable for long atmospheric/ambient logging."
    ),
    BALANCED(
        label = "Balanced (~50 Hz)",
        delayUs = 20_000,
        maxReportLatencyUs = 50_000,
        impactSummary = "Moderate power usage; supports smooth 3D orientation and 25 Hz Nyquist vibration tracking."
    ),
    HIGH_RESOLUTION(
        label = "High-Resolution (~100-200 Hz)",
        delayUs = 5_000,
        maxReportLatencyUs = 0,
        impactSummary = "Higher CPU and battery draw; maximizes hardware sensor bandwidth for FFT and transient capture."
    ),
    CUSTOM(
        label = "Custom Rate",
        delayUs = 20_000,
        maxReportLatencyUs = 20_000,
        impactSummary = "User-defined sampling interval bounded by sensor minDelay."
    )
}

enum class AnomalySeverity(val label: String) {
    INFO("INFO"),
    NOTICE("NOTICE"),
    WARNING("WARNING"),
    CRITICAL("CRITICAL")
}

enum class FusionAlgorithm(val label: String) {
    ANDROID_ROTATION_VECTOR("Android Rotation Vector + Gyro Aid"),
    MADGWICK_MARG("Madgwick 9-DOF MARG"),
    MADGWICK_IMU("Madgwick 6-DOF IMU"),
    COMPLEMENTARY("Complementary Filter")
}

data class SensorDescriptor(
    val id: String,
    val sensorType: Int,
    val name: String,
    val vendor: String,
    val typeName: String,
    val category: SensorCategory,
    val version: Int,
    val resolution: Float,
    val maxRange: Float,
    val powerMa: Float,
    val minDelayUs: Int,
    val maxDelayUs: Int,
    val reportingMode: String,
    val isWakeUp: Boolean,
    val isDynamic: Boolean,
    val unit: String,
    val permissionRequired: String? = null,
    val status: SensorStatus = SensorStatus.AVAILABLE,
    val accuracy: Int = 0,
    val lastTimestampNs: Long = 0L,
    val lastWallTimeMs: Long = 0L,
    val effectiveHz: Float = 0f,
    val jitterMs: Float = 0f,
    val droppedSamples: Int = 0,
    val healthIssues: List<String> = emptyList(),
    val latestValues: List<Float> = emptyList(),
    val historyPreview: List<Float> = emptyList(),
    val calibrationStatus: String = "Nominal"
) {
    val maxSupportedHz: Float
        get() = if (minDelayUs > 0) 1_000_000f / minDelayUs else 0f
}

data class OrientationState(
    val quaternion: Quat = Quat.IDENTITY,
    val pitchDeg: Float = 0f,
    val rollDeg: Float = 0f,
    val yawDeg: Float = 0f,
    val headingDeg: Float = 0f,
    val magneticInclinationDeg: Float = 0f,
    val magneticDeclinationDeg: Float? = null,
    val confidence: Float = 0f,
    val calibrationQuality: String = "Uncalibrated",
    val sourceLabel: String = "Waiting for motion sensors",
    val algorithm: FusionAlgorithm = FusionAlgorithm.MADGWICK_IMU,
    val evidenceCategory: EvidenceCategory = EvidenceCategory.DERIVED,
    val angularVelocityRadS: Vec3 = Vec3.ZERO,
    val linearAccelDevice: Vec3 = Vec3.ZERO,
    val gravityDevice: Vec3 = Vec3.ZERO,
    val magneticDeviceUt: Vec3 = Vec3.ZERO,
    val linearAccelWorld: Vec3 = Vec3.ZERO,
    val gravityWorld: Vec3 = Vec3.ZERO,
    val magneticWorldUt: Vec3 = Vec3.ZERO,
    val deadReckoningMeters: Vec3 = Vec3.ZERO,
    val gyroBiasRadS: Vec3 = Vec3.ZERO,
    val timestampMs: Long = 0L
)

data class ScientificExplanation(
    val sensorName: String,
    val whatMeasured: String,
    val physicalQuantity: String,
    val currentValueText: String,
    val unit: String,
    val baselineText: String,
    val hasChanged: Boolean,
    val changeSignificance: String,
    val plausibleCauses: List<String>,
    val supportingSensors: List<String>,
    val uncertainties: List<String>,
    val evidenceCategory: EvidenceCategory
)

data class AnomalyRecord(
    val id: String,
    val sessionId: Long?,
    val sensorName: String,
    val sensorCategory: SensorCategory,
    val severity: AnomalySeverity,
    val startTimeMs: Long,
    val endTimeMs: Long,
    val peakValue: Float,
    val baselineValue: Float,
    val deviationScore: Float,
    val unit: String,
    val algorithm: String,
    val confidence: Float,
    val correlatedSensors: List<String>,
    val possibleExplanations: List<String>,
    val suggestedFollowUp: String,
    val evidenceCategory: EvidenceCategory = EvidenceCategory.DERIVED
) {
    val durationMs: Long get() = (endTimeMs - startTimeMs).coerceAtLeast(0L)
}

data class CorrelationRecord(
    val id: String,
    val timestampMs: Long,
    val sensorA: String,
    val sensorB: String,
    val pearsonR: Float,
    val crossCorrPeak: Float,
    val lagSamples: Int,
    val spectralOverlapHz: Float?,
    val confidence: Float,
    val summary: String,
    val alternativeExplanations: List<String>,
    val evidenceCategory: EvidenceCategory = EvidenceCategory.INFERRED
)

data class TimelineEvent(
    val id: String,
    val timestampMs: Long,
    val type: String,
    val sensorName: String,
    val severity: AnomalySeverity,
    val title: String,
    val detail: String,
    val evidenceCategory: EvidenceCategory,
    val sessionId: Long? = null
)

data class NarrativeItem(
    val id: String,
    val timestampMs: Long,
    val headline: String,
    val observation: String,
    val evidence: String,
    val interpretation: String,
    val confidence: Float,
    val alternatives: List<String>,
    val limitations: List<String>,
    val evidenceCategory: EvidenceCategory
)

data class EnvironmentalProfile(
    val id: Long = 0L,
    val name: String,
    val description: String,
    val isBuiltIn: Boolean = false,
    val createdAtMs: Long = System.currentTimeMillis()
)

data class ObservationSessionSummary(
    val id: Long,
    val name: String,
    val profileName: String,
    val notes: String,
    val startedAtMs: Long,
    val endedAtMs: Long?,
    val isPaused: Boolean,
    val samplingMode: SamplingMode,
    val sampleCount: Int,
    val anomalyCount: Int,
    val correlationCount: Int
)

data class PlaybackFrame(
    val timestampMs: Long,
    val orientation: OrientationState,
    val accelMagnitude: Float,
    val gyroMagnitude: Float,
    val magneticMagnitudeUt: Float,
    val pressureHpa: Float?,
    val lux: Float?,
    val dominantHz: Float,
    val narrativeHeadline: String?
)

data class MagneticMetrics(
    val bxUt: Float = 0f,
    val byUt: Float = 0f,
    val bzUt: Float = 0f,
    val totalMagnitudeUt: Float = 0f,
    val horizontalUt: Float = 0f,
    val verticalUt: Float = 0f,
    val inclinationDeg: Float = 0f,
    val declinationDeg: Float? = null,
    val expectedEarthFieldUt: Float? = null,
    val expectedInclinationDeg: Float? = null,
    val earthFieldResidualUt: Float? = null,
    val acHumRatio: Float = 0f,
    val spatialGradientUtPerSec: Float = 0f,
    val baselineUt: Float = 48.0f,
    val shortTermDeltaUt: Float = 0f,
    val longTermDeltaUt: Float = 0f,
    val orientationIndependentDeltaUt: Float = 0f,
    val noiseStdUt: Float = 0f,
    val calibrationQuality: String = "Uncalibrated",
    val calibrationCoverage: Float = 0f,
    val hardIronOffsetUt: Vec3 = Vec3.ZERO,
    val systemIronBiasUt: Vec3? = null,
    val isCalibratedApplied: Boolean = false,
    val available: Boolean = false
)

data class EnvironmentMetrics(
    val pressureHpa: Float? = null,
    val pressureTrendHpaPerHour: Float? = null,
    val pressureTrendLabel: String = "Insufficient baseline",
    val barometricAltitudeM: Float? = null,
    val variometerMs: Float? = null,
    val isaAirDensityKgM3: Float? = null,
    val illuminanceLux: Float? = null,
    val luxVariance: Float = 0f,
    val luxFlickerModulationPct: Float = 0f,
    val proximityCm: Float? = null,
    val relativeHumidityPct: Float? = null,
    val ambientTempC: Float? = null,
    val dewPointC: Float? = null,
    val batteryTempC: Float? = null,
    val thermalStatusLabel: String = "Nominal",
    val externalWeatherSummary: String? = null,
    val externalPressureHpa: Float? = null,
    val externalTimestampMs: Long? = null
)

data class PositionMetrics(
    val hasPermission: Boolean = false,
    val isEnabled: Boolean = false,
    val sourceType: String = "Unavailable",
    val latitude: Double? = null,
    val longitude: Double? = null,
    val altitudeM: Double? = null,
    val speedMs: Float? = null,
    val bearingDeg: Float? = null,
    val horizontalAccuracyM: Float? = null,
    val verticalAccuracyM: Float? = null,
    val visibleSatellites: Int = 0,
    val usedSatellites: Int = 0,
    val meanCn0DbHz: Float = 0f,
    val maxCn0DbHz: Float = 0f,
    val minCn0DbHz: Float = 0f,
    val constellationCounts: Map<String, Int> = emptyMap(),
    val confidenceLabel: String = "Unknown",
    val deadReckoningDeltaM: Vec3 = Vec3.ZERO,
    val lastFixMs: Long? = null
)

data class TelemetryMetrics(
    val batteryPct: Int = -1,
    val batteryVoltageMv: Int = 0,
    val batteryCurrentUa: Int = 0,
    val batteryTempC: Float = 0f,
    val isCharging: Boolean = false,
    val thermalStatusCode: Int = 0,
    val thermalStatusLabel: String = "Unknown",
    val memoryUsedMb: Long = 0L,
    val memoryTotalMb: Long = 0L,
    val memoryLow: Boolean = false,
    val networkTransport: String = "None",
    val wifiRssiDbm: Int? = null,
    val wifiLinkSpeedMbps: Int? = null,
    val wifiFreqMhz: Int? = null,
    val cellularSignalLevel: Int? = null,
    val cpuThermalZonesC: List<Pair<String, Float>> = emptyList()
)

data class OctaveBandLevel(
    val centerHz: Float,
    val label: String,
    val levelDb: Float
)

data class AudioMetrics(
    val hasPermission: Boolean = false,
    val isCapturing: Boolean = false,
    val isEnabledInInventory: Boolean = true,
    val isRecordingWav: Boolean = false,
    val activeRecordingPath: String? = null,
    val sampleRateHz: Int = 44100,
    val hardwareMicCount: Int = 0,
    val hardwareMicSummary: String = "Checking audio hardware...",
    val rmsAmplitude: Float = 0f,
    val peakAmplitude: Float = 0f,
    val relativeDbFs: Float = -96f,
    val weightedDbaApprox: Float = -96f,
    val weightedDbcApprox: Float = -96f,
    val crestFactorDb: Float = 0f,
    val zeroCrossingRateHz: Float = 0f,
    val spectralFlatness: Float = 0f,
    val spectralRollOffHz: Float = 0f,
    val thdPercent: Float = 0f,
    val dominantFrequencyHz: Float = 0f,
    val harmonicCount: Int = 0,
    val transientDetected: Boolean = false,
    val periodicDetected: Boolean = false,
    val classification: String = "Idle",
    val octaveBands: List<OctaveBandLevel> = emptyList(),
    val waveform: List<Float> = emptyList(),
    val savedClips: List<SavedAudioClip> = emptyList()
)

data class SavedAudioClip(
    val id: Long,
    val fileName: String,
    val filePath: String,
    val durationMs: Long,
    val sampleRateHz: Int,
    val createdAtMs: Long,
    val sessionId: Long?
)

data class OpticalMetrics(
    val hasPermission: Boolean = false,
    val isActive: Boolean = false,
    val meanLuma: Float = 0f,
    val lumaDelta: Float = 0f,
    val estimatedCctKelvin: Float? = null,
    val redRatio: Float = 0f,
    val greenRatio: Float = 0f,
    val blueRatio: Float = 0f,
    val frameIntervalMs: Float = 0f,
    val effectiveFps: Float = 0f,
    val motionScore: Float = 0f,
    val flickerWarning: String = "Standard camera rolling shutter & auto-exposure limit flicker accuracy.",
    val frameHistoryLuma: List<Float> = emptyList()
)

data class AdvancedSensorMetrology(
    val jerkMagMs3: Float = 0f,
    val peakAccelMs2: Float = 0f,
    val vibrationVelocityMmS: Float = 0f,
    val isoVibrationClass: String = "Calm (<0.7 mm/s)",
    val rotationalEnergyProxy: Float = 0f,
    val stepCadenceSpm: Float = 0f,
    val tiltFromVerticalDeg: Float = 0f,
    val gravityDeviationMs2: Float = 0f,
    val hardwareGyroDriftRadS: Vec3? = null,
    val hardwareAccelBiasMs2: Vec3? = null,
    val accelAllanDeviation: Float = 0f,
    val gyroAllanDeviation: Float = 0f,
    val magAllanDeviation: Float = 0f,
    val hingeAngleDeg: Float? = null
)

data class ChannelDescriptiveStats(
    val channelKey: String,
    val label: String,
    val unit: String,
    val sampleCount: Int,
    val sampleRateHz: Float,
    val min: Float,
    val max: Float,
    val mean: Float,
    val median: Float,
    val p5: Float,
    val p95: Float,
    val iqr: Float,
    val stdDev: Float,
    val mad: Float,
    val skewness: Float,
    val excessKurtosis: Float,
    val crestFactor: Float,
    val peakToPeak: Float,
    val snrDb: Float,
    val allanDeviation: Float,
    val linearDriftPerSec: Float,
    val stationarityScore: Float,
    val distributionShape: String
)

data class CorrelationMatrixData(
    val labels: List<String>,
    val matrix: List<List<Float>>
)

data class PairwiseCoherenceResult(
    val channelALabel: String,
    val channelBLabel: String,
    val pearsonR: Float,
    val rSquared: Float,
    val slope: Float,
    val intercept: Float,
    val peakCrossCorr: Float,
    val bestLagSamples: Int,
    val lagCorrelations: List<Pair<Int, Float>>,
    val scatterPoints: List<Pair<Float, Float>>,
    val coherenceFrequenciesHz: List<Float>,
    val coherenceValues: List<Float>,
    val peakCoherenceFreqHz: Float?,
    val peakCoherenceValue: Float
)

data class HistogramBin(
    val startVal: Float,
    val endVal: Float,
    val count: Int,
    val fraction: Float
)

data class AnalyticsSnapshot(
    val generatedAtMs: Long = 0L,
    val channelStats: List<ChannelDescriptiveStats> = emptyList(),
    val correlationMatrix: CorrelationMatrixData = CorrelationMatrixData(emptyList(), emptyList()),
    val selectedHistogram: List<HistogramBin> = emptyList(),
    val pairwiseCoherence: PairwiseCoherenceResult? = null,
    val stationarityIndexPct: Float = 100f,
    val vibrationSeverityMmS: Float = 0f,
    val acousticComfortDbA: Float? = null,
    val geomagneticAnomalyScore: Float? = null
)

data class ExternalDeviceDescriptor(
    val id: String,
    val name: String,
    val transport: String,
    val capabilityType: String,
    val addressOrPort: String,
    val isConnected: Boolean,
    val units: String,
    val calibrationStatus: String,
    val limitations: String,
    val latestReadingText: String = "No data stream"
)

data class PerformanceDiagnostics(
    val appMemoryMb: Float = 0f,
    val maxHeapMb: Float = 0f,
    val activeSensorCount: Int = 0,
    val aggregateSampleRateHz: Float = 0f,
    val processingLatencyMs: Float = 0f,
    val droppedSamplesTotal: Int = 0,
    val dbWriteQueueDepth: Int = 0,
    val foregroundServiceRunning: Boolean = false,
    val samplingMode: SamplingMode = SamplingMode.BALANCED,
    val thermalState: String = "Nominal"
)

data class AiAnalysisMessage(
    val id: String,
    val isUser: Boolean,
    val timestampMs: Long,
    val providerLabel: String,
    val content: String,
    val isStreaming: Boolean = false,
    val isError: Boolean = false
)

enum class VibrationStateLevel(val label: String) {
    QUIET("Quiet / Baseline"),
    MICROVIBRATION("Microvibration"),
    VIBRATION("Macro Vibration")
}

enum class VibrationOriginClass(val label: String) {
    NONE("No Excitation"),
    MECHANICAL("Mechanically Derived"),
    ACOUSTICALLY_DERIVED("Acoustically Derived"),
    MIXED_COUPLED("Mixed Coupled"),
    UNVERIFIED_MIC_OFF("Motion Only (Mic Off)")
}

data class VibrationAnalysisReport(
    val timestampMs: Long = 0L,
    val stateLevel: VibrationStateLevel = VibrationStateLevel.QUIET,
    val originClass: VibrationOriginClass = VibrationOriginClass.NONE,
    val linearAcRmsMs2: Float = 0f,
    val peakAcAccelMs2: Float = 0f,
    val vibrationVelocityMmS: Float = 0f,
    val gyroAcRmsRadS: Float = 0f,
    val jerkRmsMs3: Float = 0f,
    val dominantVibHz: Float = 0f,
    val vibSpectralSnrDb: Float = 0f,
    val micCapturing: Boolean = false,
    val acousticDbFs: Float = -96f,
    val lowBandAcousticDb: Float = -90f,
    val acousticDominantHz: Float = 0f,
    val accelMicCorrelation: Float = 0f,
    val accelMicCoherencePeak: Float = 0f,
    val mechanicalScore: Float = 0f,
    val acousticScore: Float = 0f,
    val confidence: Float = 0f,
    val summary: String = "Nominal stationary noise floor.",
    val evidencePoints: List<String> = emptyList(),
    val physicalLimitation: String = "MEMS accelerometers typically sample at 50–200 Hz (Nyquist 25–100 Hz); acoustic coupling checks require active microphone capture."
)

enum class GridPlotMetric(val label: String, val unit: String) {
    COMPOSITE_ANOMALY("Anomaly Index", "idx"),
    VIBRATION_VELOCITY("Vib Velocity", "mm/s"),
    MICROVIBRATION_RMS("Microvib AC", "m/s²"),
    ACOUSTIC_DBFS("Acoustic", "dBFS"),
    MAGNETIC_DELTA("Mag |ΔB|", "µT"),
    ILLUMINANCE_LUX("Light", "lx")
}

data class GridSurveyConfig(
    val id: Long = 0L,
    val name: String,
    val rows: Int,
    val cols: Int,
    val cellSpacingMeters: Float,
    val activeMetric: GridPlotMetric = GridPlotMetric.COMPOSITE_ANOMALY,
    val createdAtMs: Long = 0L,
    val updatedAtMs: Long = 0L,
    val notes: String = ""
)

data class GridCellReading(
    val id: Long = 0L,
    val surveyId: Long,
    val row: Int,
    val col: Int,
    val capturedAtMs: Long,
    val sampleCount: Int,
    val vibrationMmS: Float,
    val microVibrationAcMs2: Float,
    val vibrationDomHz: Float,
    val vibrationState: VibrationStateLevel,
    val originClass: VibrationOriginClass,
    val mechanicalScore: Float,
    val acousticScore: Float,
    val acousticDbFs: Float?,
    val acousticDomHz: Float,
    val magTotalUt: Float,
    val magDeltaUt: Float,
    val lux: Float?,
    val pressureHpa: Float?,
    val compositeAnomalyScore: Float,
    val note: String = ""
) {
    fun metricValue(metric: GridPlotMetric): Float? = when (metric) {
        GridPlotMetric.COMPOSITE_ANOMALY -> compositeAnomalyScore
        GridPlotMetric.VIBRATION_VELOCITY -> vibrationMmS
        GridPlotMetric.MICROVIBRATION_RMS -> microVibrationAcMs2
        GridPlotMetric.ACOUSTIC_DBFS -> acousticDbFs
        GridPlotMetric.MAGNETIC_DELTA -> kotlin.math.abs(magDeltaUt)
        GridPlotMetric.ILLUMINANCE_LUX -> lux
    }
}

data class GridGradientVector(
    val row: Int,
    val col: Int,
    val dx: Float,
    val dy: Float,
    val magnitude: Float
)

data class GridSourceEstimate(
    val surveyId: Long,
    val metric: GridPlotMetric,
    val sampledCellCount: Int,
    val totalCellCount: Int,
    val baselineValue: Float,
    val peakValue: Float,
    val peakRow: Int?,
    val peakCol: Int?,
    val estimatedRow: Float?,
    val estimatedCol: Float?,
    val estimatedXMeters: Float?,
    val estimatedYMeters: Float?,
    val localizationFocusScore: Float,
    val inferredSourceType: String,
    val dominantOriginClass: VibrationOriginClass,
    val confidence: Float,
    val gradientVectors: List<GridGradientVector>,
    val rankedSuspectCells: List<GridCellReading>,
    val explanation: String,
    val methodologyNote: String
)

enum class ExperimentCategory(val label: String) {
    ACOUSTICS("Acoustics & Waves"),
    MECHANICS("Mechanics & Kinematics"),
    FIELDS_OPTICS("Fields & Optics"),
    TOOLS("Signal Generators"),
    CUSTOM("Custom Experiments")
}

enum class BuiltinExperimentType(
    val id: String,
    val title: String,
    val subtitle: String,
    val category: ExperimentCategory,
    val formulaHint: String,
    val requiresMic: Boolean = false
) {
    ACOUSTIC_STOPWATCH(
        id = "acoustic_stopwatch",
        title = "Acoustic Stopwatch",
        subtitle = "Trigger start/stop timer on two sound pulses (free-fall g & Δt)",
        category = ExperimentCategory.ACOUSTICS,
        formulaHint = "h = ½ g Δt² | d = c · Δt",
        requiresMic = true
    ),
    AUDIO_AUTOCORRELATION(
        id = "audio_autocorrelation",
        title = "Audio Autocorrelation",
        subtitle = "Time-domain fundamental pitch, period T & harmonicity",
        category = ExperimentCategory.ACOUSTICS,
        formulaHint = "R(τ) = Σ x(t)x(t+τ) / R(0), f₀ = 1/τ_peak",
        requiresMic = true
    ),
    DOPPLER_EFFECT(
        id = "doppler_effect",
        title = "Doppler Effect",
        subtitle = "Measure radial velocity from acoustic frequency shift Δf",
        category = ExperimentCategory.ACOUSTICS,
        formulaHint = "v ≈ c_sound · (f − f₀) / f₀",
        requiresMic = true
    ),
    TONE_AND_CHIRP_GEN(
        id = "tone_generator",
        title = "Tone & Chirp Generator",
        subtitle = "Precision sine, square, triangle, sawtooth, white noise & sweep",
        category = ExperimentCategory.TOOLS,
        formulaHint = "y(t) = A · waveform(2π ∫ f(t) dt)",
        requiresMic = false
    ),
    PENDULUM(
        id = "pendulum",
        title = "Pendulum (Period & g)",
        subtitle = "Measure oscillation period T & compute local gravity g",
        category = ExperimentCategory.MECHANICS,
        formulaHint = "g = 4π² L / T²",
        requiresMic = false
    ),
    SPRING_OSCILLATOR(
        id = "spring_oscillator",
        title = "Spring Oscillator",
        subtitle = "Measure natural f₀, logarithmic damping ζ & spring constant k",
        category = ExperimentCategory.MECHANICS,
        formulaHint = "k = m (2π f₀)², ζ = δ / √(4π² + δ²)",
        requiresMic = false
    ),
    CENTRIPETAL_ACCEL(
        id = "centripetal_accel",
        title = "Centripetal Acceleration",
        subtitle = "Plot |a| vs ω² to regress effective rotation radius r",
        category = ExperimentCategory.MECHANICS,
        formulaHint = "a_c = r · ω² -> slope = r (m)",
        requiresMic = false
    ),
    INCLINATION_CLINOMETER(
        id = "inclination",
        title = "Inclination & Slope",
        subtitle = "2-axis clinometer, % grade & zero-reference spirit level",
        category = ExperimentCategory.MECHANICS,
        formulaHint = "slope% = 100 · tan(θ_total)",
        requiresMic = false
    ),
    ELEVATOR_VERTICAL(
        id = "elevator_vertical",
        title = "Elevator & Free-Fall",
        subtitle = "Barometric Δh, variometer v_z & vertical acceleration trace",
        category = ExperimentCategory.MECHANICS,
        formulaHint = "Δh = −(RT/Mg) ln(P/P₀), v_z = ∫ a_z dt",
        requiresMic = false
    ),
    MAGNETIC_OPTICAL_GATE(
        id = "mag_optical_gate",
        title = "Magnetic / Optical Gate",
        subtitle = "Count threshold pulses to compute RPM, Hz & period T",
        category = ExperimentCategory.FIELDS_OPTICS,
        formulaHint = "RPM = 60 / Δt_pulse",
        requiresMic = false
    )
}

enum class WaveformType(val label: String) {
    SINE("Sine"),
    SQUARE("Square"),
    TRIANGLE("Triangle"),
    SAWTOOTH("Sawtooth"),
    WHITE_NOISE("White Noise"),
    CHIRP("Chirp Sweep")
}

enum class ExperimentAnalysisMode(val label: String, val summary: String) {
    RAW_TIME_SERIES("Raw + Calibrated Trace", "Applies y = gain · x + offset and computes live min/mean/max/RMS."),
    DELTA_FROM_ZERO("Zeroed Delta (Δx)", "Tares baseline at run start to track relative excursions."),
    DERIVATIVE_DX_DT("Rate of Change (dx/dt)", "Computes finite-difference derivative with respect to elapsed time."),
    INTEGRAL_CUMULATIVE("Cumulative Integral", "Trapezoidal integral ∫ y(t) dt over capture duration."),
    THRESHOLD_EVENT_COUNTER("Event Counter & RPM/Hz", "Counts rising crossings past threshold -> period T, Hz & RPM."),
    FFT_DOMINANT_FREQ("FFT Frequency Spectrum", "Extracts dominant frequency, SNR & harmonic structure."),
    PERIOD_AUTOCORRELATION("Autocorrelation Period", "Estimates periodic cycle T & fundamental Hz via R(τ)."),
    XY_SCATTER_REGRESSION("X-Y Regression (B vs A)", "Plots Channel B vs Channel A and fits linear slope & R²."),
    PEAK_ENVELOPE_DAMPING("Oscillation Damping ζ", "Tracks oscillation peaks and logarithmic decrement damping.")
}

enum class ExperimentRunStatus(val label: String) {
    IDLE("Ready"),
    COUNTDOWN("Delay Countdown"),
    RUNNING("Capturing"),
    PAUSED("Paused"),
    COMPLETED("Completed")
}

enum class StopwatchPhase(val label: String) {
    ARMED_WAIT_FIRST("Armed — waiting for 1st sound impulse"),
    TIMING_WAIT_SECOND("Timing — waiting for 2nd sound impulse"),
    CAPTURED("Measured Δt between two impulses")
}

data class CustomExperimentConfig(
    val id: Long = 0L,
    val name: String,
    val description: String = "",
    val categoryLabel: String = "Custom",
    val channelAName: String = "LINEAR_ACCEL_MAG",
    val channelBName: String? = null,
    val analysisMode: ExperimentAnalysisMode = ExperimentAnalysisMode.RAW_TIME_SERIES,
    val unitLabel: String = "u",
    val gain: Float = 1f,
    val offset: Float = 0f,
    val startDelaySec: Int = 0,
    val durationSec: Int = 0,
    val threshold: Float = 1.0f,
    val toneEnabled: Boolean = false,
    val toneFreqHz: Float = 440f,
    val toneWaveform: WaveformType = WaveformType.SINE,
    val createdAtMs: Long = 0L,
    val updatedAtMs: Long = 0L
)

data class ExperimentSamplePoint(
    val tSec: Float,
    val valA: Float,
    val valB: Float? = null,
    val derivedVal: Float = valA
)

data class ExperimentMetricReadout(
    val label: String,
    val value: String,
    val unit: String = ""
)

data class ExperimentRunSummary(
    val id: Long = 0L,
    val experimentKey: String,
    val experimentName: String,
    val isCustom: Boolean,
    val startedAtMs: Long,
    val durationSec: Float,
    val sampleCount: Int,
    val summaryHeadline: String,
    val metricsPipe: String,
    val csvData: String = ""
)

data class ToneGeneratorState(
    val isPlaying: Boolean = false,
    val waveform: WaveformType = WaveformType.SINE,
    val frequencyHz: Float = 440f,
    val sweepEndHz: Float = 1200f,
    val sweepPeriodSec: Float = 4f,
    val amplitude: Float = 0.45f,
    val sampleRateHz: Int = 44100
)

data class ActiveExperimentState(
    val selectedBuiltin: BuiltinExperimentType? = BuiltinExperimentType.PENDULUM,
    val selectedCustom: CustomExperimentConfig? = null,
    val status: ExperimentRunStatus = ExperimentRunStatus.IDLE,
    val startDelaySec: Int = 0,
    val targetDurationSec: Int = 0,
    val countdownRemainingSec: Float = 0f,
    val elapsedSec: Float = 0f,
    val startedAtMs: Long = 0L,
    val samples: List<ExperimentSamplePoint> = emptyList(),
    val primarySeries: List<Float> = emptyList(),
    val secondarySeries: List<Float> = emptyList(),
    val derivedCurve: List<Float> = emptyList(),
    val xyPoints: List<Pair<Float, Float>> = emptyList(),
    val regressionSlope: Float = 0f,
    val regressionIntercept: Float = 0f,
    val regressionRSquared: Float = 0f,
    val eventTimestampsSec: List<Float> = emptyList(),
    val metrics: List<ExperimentMetricReadout> = emptyList(),
    val statusDetail: String = "Press Start to capture real-time physics telemetry.",
    // Experiment-specific parameters
    val pendulumLengthM: Float = 0.50f,
    val springMassKg: Float = 0.25f,
    val dopplerBaseFreqHz: Float = 1000f,
    val speedOfSoundMs: Float = 343.2f,
    val acousticThresholdDbFs: Float = -22f,
    val gateUseOptical: Boolean = false,
    val gateThresholdValue: Float = 65f,
    val clinometerZeroPitchDeg: Float = 0f,
    val clinometerZeroRollDeg: Float = 0f,
    val elevatorRefPressureHpa: Float? = null,
    val stopwatchPhase: StopwatchPhase = StopwatchPhase.ARMED_WAIT_FIRST,
    val stopwatchT1Sec: Float? = null,
    val stopwatchT2Sec: Float? = null
) {
    val activeKey: String get() = selectedCustom?.let { "custom_${it.id}" } ?: selectedBuiltin?.id ?: "pendulum"
    val activeTitle: String get() = selectedCustom?.name ?: selectedBuiltin?.title ?: "Pendulum"
    val activeSubtitle: String get() = selectedCustom?.description?.ifBlank { "${selectedCustom.analysisMode.label} (${selectedCustom.channelAName})" }
        ?: selectedBuiltin?.subtitle.orEmpty()
    val isCustom: Boolean get() = selectedCustom != null
}


