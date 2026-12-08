package com.example.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.ai.AiResponseChunk
import com.example.core.ai.ScientificAiService
import com.example.core.ai.ScientificContextSnapshot
import com.example.core.analytics.AnalyticsEngine
import com.example.core.analytics.GridSourceLocalizer
import com.example.core.analytics.PhysicsExperimentEngine
import com.example.core.analytics.VibrationClassifier
import com.example.core.anomaly.AnomalyDetector
import com.example.core.correlation.CorrelationEngine
import com.example.core.database.AudioClipEntity
import com.example.core.database.EnvironDatabase
import com.example.core.database.ObservationRepository
import com.example.core.database.SamplePointEntity
import com.example.core.dsp.DspEngine
import com.example.core.dsp.FilterType
import com.example.core.dsp.SpectrumResult
import com.example.core.dsp.WindowType
import com.example.core.export.ExportResult
import com.example.core.export.SessionExporter
import com.example.core.hardware.ExternalHardwareRegistry
import com.example.core.interpretation.ScientificInterpreter
import com.example.core.math.Quat
import com.example.core.model.ActiveExperimentState
import com.example.core.model.AdvancedSensorMetrology
import com.example.core.model.AiAnalysisMessage
import com.example.core.model.AnalyticsSnapshot
import com.example.core.model.AnomalyRecord
import com.example.core.model.AnomalySeverity
import com.example.core.model.AudioMetrics
import com.example.core.model.BuiltinExperimentType
import com.example.core.model.CorrelationRecord
import com.example.core.model.CustomExperimentConfig
import com.example.core.model.EnvironmentMetrics
import com.example.core.model.EnvironmentalProfile
import com.example.core.model.EvidenceCategory
import com.example.core.model.ExperimentMetricReadout
import com.example.core.model.ExperimentRunStatus
import com.example.core.model.ExperimentRunSummary
import com.example.core.model.ExperimentSamplePoint
import com.example.core.model.GridCellReading
import com.example.core.model.GridPlotMetric
import com.example.core.model.GridSourceEstimate
import com.example.core.model.GridSurveyConfig
import com.example.core.model.MagneticMetrics
import com.example.core.model.NarrativeItem
import com.example.core.model.ObservationSessionSummary
import com.example.core.model.OpticalMetrics
import com.example.core.model.OrientationState
import com.example.core.model.PerformanceDiagnostics
import com.example.core.model.PlaybackFrame
import com.example.core.model.PositionMetrics
import com.example.core.model.SamplingMode
import com.example.core.model.SavedAudioClip
import com.example.core.model.SensorCategory
import com.example.core.model.SensorDescriptor
import com.example.core.model.StopwatchPhase
import com.example.core.model.TelemetryMetrics
import com.example.core.model.TimelineEvent
import com.example.core.model.ToneGeneratorState
import com.example.core.model.VibrationAnalysisReport
import com.example.core.model.VibrationOriginClass
import com.example.core.model.VibrationStateLevel
import com.example.core.model.WaveformType
import com.example.core.sensor.AudioCaptureEngine
import com.example.core.sensor.DeviceCapabilityReport
import com.example.core.sensor.DeviceTelemetryMonitor
import com.example.core.sensor.LocationPositioningManager
import com.example.core.sensor.OpticalCameraAnalyzer
import com.example.core.sensor.SensorAcquisitionManager
import com.example.core.sensor.SignalChannel
import com.example.core.sensor.ToneGeneratorEngine
import com.example.core.settings.AppSettings
import com.example.core.settings.SettingsRepository
import com.example.service.EnvironObservationService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sqrt

enum class EnvironSection(val route: String, val title: String) {
    OVERVIEW("overview", "Overview"),
    EXPERIMENTS("experiments", "Experiments"),
    SPATIAL("spatial", "Spatial 3D"),
    ANALYTICS("analytics", "Analytics Suite"),
    INVENTORY("inventory", "Sensor Inventory"),
    GRID_SURVEY("grid_survey", "Grid Survey"),
    MOTION("motion", "Motion Lab"),
    MAGNETIC("magnetic", "Magnetic Lab"),
    FREQUENCY("frequency", "Frequency Lab"),
    AUDIO("audio", "Audio Lab"),
    ENVIRONMENT("environment", "Environment"),
    ANOMALIES("anomalies", "Anomalies"),
    TIMELINE("timeline", "Event Timeline"),
    SESSIONS("sessions", "Sessions"),
    HARDWARE("hardware", "External Hardware"),
    REPORTS("reports", "Reports"),
    SETTINGS("settings", "Settings")
}

data class FrequencyLabState(
    val selectedChannel: SignalChannel = SignalChannel.ACCEL_MAG,
    val windowType: WindowType = WindowType.HANN,
    val filterType: FilterType = FilterType.NONE,
    val filterCutoffHz: Float = 10f,
    val filterCutoffHighHz: Float = 25f,
    val timeSeries: FloatArray = FloatArray(0),
    val filteredSeries: FloatArray = FloatArray(0),
    val spectrum: SpectrumResult? = null,
    val spectrogram: List<FloatArray> = emptyList()
)

data class PlaybackState(
    val sessionId: Long? = null,
    val sessionName: String = "",
    val frames: List<PlaybackFrame> = emptyList(),
    val currentIndex: Int = 0,
    val isPlaying: Boolean = false,
    val speedMultiplier: Float = 1f
) {
    val currentFrame: PlaybackFrame? get() = frames.getOrNull(currentIndex)
}

class EnvironViewModel(application: Application) : AndroidViewModel(application) {
    private val appContext = application.applicationContext
    private val db = EnvironDatabase.getInstance(appContext)
    val repository = ObservationRepository(db)
    val settingsRepository = SettingsRepository(appContext)
    val sensorManager = SensorAcquisitionManager(appContext)
    val locationManager = LocationPositioningManager(appContext)
    val telemetryMonitor = DeviceTelemetryMonitor(appContext)
    val audioEngine = AudioCaptureEngine(appContext)
    val toneGenerator = ToneGeneratorEngine()
    val opticalAnalyzer = OpticalCameraAnalyzer(appContext)
    val hardwareRegistry = ExternalHardwareRegistry(appContext)
    val exporter = SessionExporter(appContext, repository)
    val anomalyDetector = AnomalyDetector()
    private val aiService = ScientificAiService()

    val settings: StateFlow<AppSettings> = settingsRepository.settingsFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, AppSettings())

    val sensors: StateFlow<List<SensorDescriptor>> = sensorManager.sensors
    val orientation: StateFlow<OrientationState> = sensorManager.orientation
    val magnetic: StateFlow<MagneticMetrics> = sensorManager.magnetic
    val environment: StateFlow<EnvironmentMetrics> = sensorManager.environment
    val metrology: StateFlow<AdvancedSensorMetrology> = sensorManager.metrology
    val position: StateFlow<PositionMetrics> = locationManager.position
    val telemetry: StateFlow<TelemetryMetrics> = telemetryMonitor.telemetry
    val audio: StateFlow<AudioMetrics> = audioEngine.audio
    val audioSpectrum: StateFlow<SpectrumResult?> = audioEngine.audioSpectrum
    val audioSpectrogram: StateFlow<List<FloatArray>> = audioEngine.spectrogramHistory
    val optical: StateFlow<OpticalMetrics> = opticalAnalyzer.optical
    val isCalibratingMag: StateFlow<Boolean> = sensorManager.isCalibrating
    val stepCount: StateFlow<Int?> = sensorManager.stepCount
    val lastSignificantMotionMs: StateFlow<Long?> = sensorManager.lastSignificantMotionMs
    val externalDevices = hardwareRegistry.discoveredDevices
    val isScanningBle = hardwareRegistry.isScanningBle
    val hardwareStatusMessage = hardwareRegistry.statusMessage

    val profiles: StateFlow<List<EnvironmentalProfile>> = repository.profiles
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val sessions: StateFlow<List<ObservationSessionSummary>> = repository.sessions
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val anomalies: StateFlow<List<AnomalyRecord>> = repository.recentAnomalies
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val correlations: StateFlow<List<CorrelationRecord>> = repository.recentCorrelations
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val timelineEvents: StateFlow<List<TimelineEvent>> = repository.recentTimeline
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val narratives: StateFlow<List<NarrativeItem>> = repository.recentNarratives
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val savedAudioClips: StateFlow<List<SavedAudioClip>> = repository.savedAudioClips
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _isObserving = MutableStateFlow(true)
    val isObserving: StateFlow<Boolean> = _isObserving.asStateFlow()

    private val _activeSessionId = MutableStateFlow<Long?>(null)
    val activeSessionId: StateFlow<Long?> = _activeSessionId.asStateFlow()

    private val _activeSessionPaused = MutableStateFlow(false)
    val activeSessionPaused: StateFlow<Boolean> = _activeSessionPaused.asStateFlow()

    private val _frequencyState = MutableStateFlow(FrequencyLabState())
    val frequencyState: StateFlow<FrequencyLabState> = _frequencyState.asStateFlow()

    private val _analyticsSnapshot = MutableStateFlow(AnalyticsSnapshot())
    val analyticsSnapshot: StateFlow<AnalyticsSnapshot> = _analyticsSnapshot.asStateFlow()

    private val _selectedAnalyticsChannel = MutableStateFlow(SignalChannel.ACCEL_MAG)
    val selectedAnalyticsChannel: StateFlow<SignalChannel> = _selectedAnalyticsChannel.asStateFlow()

    private val _coherencePair = MutableStateFlow(SignalChannel.ACCEL_MAG to SignalChannel.MAG_TOTAL)
    val coherencePair: StateFlow<Pair<SignalChannel, SignalChannel>> = _coherencePair.asStateFlow()

    private val _latestNarrative = MutableStateFlow<NarrativeItem?>(null)
    val latestNarrative: StateFlow<NarrativeItem?> = _latestNarrative.asStateFlow()

    private val _diagnostics = MutableStateFlow(PerformanceDiagnostics())
    val diagnostics: StateFlow<PerformanceDiagnostics> = _diagnostics.asStateFlow()

    private val _aiMessages = MutableStateFlow<List<AiAnalysisMessage>>(emptyList())
    val aiMessages: StateFlow<List<AiAnalysisMessage>> = _aiMessages.asStateFlow()

    private val _playbackState = MutableStateFlow(PlaybackState())
    val playbackState: StateFlow<PlaybackState> = _playbackState.asStateFlow()

    private val _lastExportResult = MutableStateFlow<ExportResult?>(null)
    val lastExportResult: StateFlow<ExportResult?> = _lastExportResult.asStateFlow()

    private val _statusBanner = MutableStateFlow<String?>(null)
    val statusBanner: StateFlow<String?> = _statusBanner.asStateFlow()

    private val _baselinesFrozen = MutableStateFlow(false)
    val baselinesFrozen: StateFlow<Boolean> = _baselinesFrozen.asStateFlow()

    private val _disabledSensorIds = MutableStateFlow<Set<String>>(emptySet())
    val disabledSensorIds: StateFlow<Set<String>> = _disabledSensorIds.asStateFlow()

    private val _vibrationReport = MutableStateFlow(VibrationAnalysisReport())
    val vibrationReport: StateFlow<VibrationAnalysisReport> = _vibrationReport.asStateFlow()

    val gridSurveys: StateFlow<List<GridSurveyConfig>> = repository.gridSurveys
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _selectedGridSurveyId = MutableStateFlow<Long?>(null)
    val selectedGridSurveyId: StateFlow<Long?> = _selectedGridSurveyId.asStateFlow()

    val selectedGridSurvey: StateFlow<GridSurveyConfig?> = combine(gridSurveys, _selectedGridSurveyId) { list, id ->
        list.firstOrNull { it.id == id } ?: list.firstOrNull()
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    @OptIn(ExperimentalCoroutinesApi::class)
    val selectedGridCells: StateFlow<List<GridCellReading>> = selectedGridSurvey
        .flatMapLatest { survey ->
            if (survey == null) flowOf(emptyList()) else repository.observeGridCells(survey.id)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val gridSourceEstimate: StateFlow<GridSourceEstimate?> = combine(selectedGridSurvey, selectedGridCells) { survey, cells ->
        survey?.let { GridSourceLocalizer.analyzeGrid(it, cells, it.activeMetric) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    private val _selectedGridCellCoord = MutableStateFlow(0 to 0)
    val selectedGridCellCoord: StateFlow<Pair<Int, Int>> = _selectedGridCellCoord.asStateFlow()

    private val _isCapturingGridCell = MutableStateFlow(false)
    val isCapturingGridCell: StateFlow<Boolean> = _isCapturingGridCell.asStateFlow()

    private val _gridCaptureProgress = MutableStateFlow(0f)
    val gridCaptureProgress: StateFlow<Float> = _gridCaptureProgress.asStateFlow()

    val customExperiments: StateFlow<List<CustomExperimentConfig>> = repository.customExperiments
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val experimentRuns: StateFlow<List<ExperimentRunSummary>> = repository.experimentRuns
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val toneGeneratorState: StateFlow<ToneGeneratorState> = toneGenerator.state

    private val _activeExperiment = MutableStateFlow(ActiveExperimentState())
    val activeExperiment: StateFlow<ActiveExperimentState> = _activeExperiment.asStateFlow()

    private val sampleBatchBuffer = mutableListOf<SamplePointEntity>()
    private val freqSpectrogramFrames = ArrayDeque<FloatArray>(36)
    private var lastNarrativeTimeMs = 0L
    private var lastNarrativeHeadline = ""
    private var playbackJob: Job? = null
    private var weatherJob: Job? = null
    private var gridCaptureJob: Job? = null
    private var experimentJob: Job? = null
    private var experimentSamplesBuffer = mutableListOf<ExperimentSamplePoint>()
    private var lastAudioPcmFrame: FloatArray = FloatArray(0)
    private var lastStopwatchTriggerTimeSec: Float = -10f
    private var gateWasHigh: Boolean = false
    private var elevatorVelocityZ: Float = 0f
    private var elevatorDispZ: Float = 0f

    init {
        locationManager.onGeomagneticReferenceUpdated = { dec, fieldUt, inc ->
            sensorManager.setGeomagneticReference(dec, fieldUt, inc)
        }
        audioEngine.onAudioFrame = { aud, pcm ->
            sensorManager.pushAudioTelemetry(aud, pcm)
            if (pcm.isNotEmpty()) {
                lastAudioPcmFrame = pcm
                handleRealtimeAudioForExperiment(aud)
            }
        }
        viewModelScope.launch {
            repository.ensureBuiltInProfiles()
            val defaultGridId = repository.ensureDefaultGridSurvey()
            if (_selectedGridSurveyId.value == null) {
                _selectedGridSurveyId.value = defaultGridId
            }
            repository.ensureDefaultCustomExperiments()
            val curSettings = settings.value
            anomalyDetector.zScoreThreshold = curSettings.anomalyZThreshold
            val loaded = repository.getBaselines(curSettings.activeProfileName)
            anomalyDetector.loadBaselines(loaded)
            _baselinesFrozen.value = loaded.any { it.isFrozen }
            repository.applyRetentionPolicy(curSettings.retentionDays)
        }

        // Start continuous sensor & telemetry observation
        sensorManager.startAcquisition()
        telemetryMonitor.start(viewModelScope)
        if (locationManager.hasLocationPermission()) {
            locationManager.start()
        }

        // React to settings changes
        viewModelScope.launch {
            settings.collectLatest { cfg ->
                anomalyDetector.zScoreThreshold = cfg.anomalyZThreshold
                sensorManager.updateSamplingConfig(
                    cfg.samplingMode,
                    cfg.customDelayMs,
                    cfg.fusionAlgorithm,
                    _disabledSensorIds.value
                )
                if (cfg.externalWeatherEnabled) {
                    startWeatherPollingIfPermitted()
                } else {
                    weatherJob?.cancel()
                }
            }
        }

        // Main analytics, DSP, anomaly, correlation, narrative & batch persistence loop
        startAnalyticsLoop()
    }

    private fun startAnalyticsLoop() {
        viewModelScope.launch(Dispatchers.Default) {
            var tick = 0
            while (isActive) {
                delay(400L)
                tick++
                val now = System.currentTimeMillis()
                val cfg = settings.value

                // Sync device battery thermal into environment metrics
                val tel = telemetry.value
                sensorManager.updateDeviceThermalOverlay(tel.batteryTempC, tel.thermalStatusLabel)

                if (_isObserving.value) {
                    // 1. Frequency Lab DSP computation off main thread
                    val fState = _frequencyState.value
                    val raw = sensorManager.getChannelSamples(fState.selectedChannel, cfg.fftSize)
                    val fs = sensorManager.getChannelRateHz(fState.selectedChannel)
                    val filtered = DspEngine.applyBiquadFilter(
                        raw,
                        fs,
                        fState.filterType,
                        fState.filterCutoffHz,
                        fState.filterCutoffHighHz
                    )
                    val spec = if (filtered.size >= 16) {
                        DspEngine.analyzeSpectrum(filtered, fs, fState.windowType)
                    } else null

                    if (spec != null) {
                        val bins = 48
                        val step = maxOf(1, spec.psdDb.size / bins)
                        val slice = FloatArray(bins) { b ->
                            val idx = (b * step).coerceIn(0, spec.psdDb.lastIndex)
                            spec.psdDb[idx]
                        }
                        if (freqSpectrogramFrames.size >= 32) freqSpectrogramFrames.removeFirst()
                        freqSpectrogramFrames.addLast(slice)
                    }
                    _frequencyState.value = fState.copy(
                        windowType = cfg.fftWindow,
                        timeSeries = raw,
                        filteredSeries = filtered,
                        spectrum = spec,
                        spectrogram = freqSpectrogramFrames.toList()
                    )

                    // 1b. Vibration / Microvibration & Mechanical vs Acoustic discrimination
                    val linSamples = sensorManager.getChannelSamples(SignalChannel.LINEAR_ACCEL_MAG, 128)
                    val accMagSamples = sensorManager.getChannelSamples(SignalChannel.ACCEL_MAG, 128)
                    val gyroSamples = sensorManager.getChannelSamples(SignalChannel.GYRO_MAG, 128)
                    val jerkSamples = sensorManager.getChannelSamples(SignalChannel.JERK_MAG, 128)
                    val micSamples = sensorManager.getChannelSamples(SignalChannel.MICROPHONE_DBFS, 128)
                    val accelRateHz = sensorManager.getChannelRateHz(
                        if (linSamples.size >= 12) SignalChannel.LINEAR_ACCEL_MAG else SignalChannel.ACCEL_MAG
                    )
                    _vibrationReport.value = VibrationClassifier.analyze(
                        timestampMs = now,
                        linearAccelSamples = linSamples,
                        accelMagSamples = accMagSamples,
                        gyroMagSamples = gyroSamples,
                        jerkSamples = jerkSamples,
                        micDbFsSamples = micSamples,
                        accelSampleRateHz = accelRateHz,
                        vibrationVelocityMmS = metrology.value.vibrationVelocityMmS,
                        audio = audio.value
                    )

                    // 2. Anomaly Detection & Complete Analytics Suite update (every ~800ms)
                    if (tick % 2 == 0) {
                        runAnomalyAndCorrelationChecks(now, spec, cfg)
                        refreshAnalyticsSnapshot(now)
                    }

                    // 3. Batch record to active session (if recording & not paused)
                    val sessId = _activeSessionId.value
                    if (sessId != null && !_activeSessionPaused.value) {
                        val ori = orientation.value
                        val magVal = magnetic.value
                        val envVal = environment.value
                        val audVal = audio.value
                        sampleBatchBuffer.add(
                            SamplePointEntity(
                                sessionId = sessId,
                                timestampMs = now,
                                qw = ori.quaternion.w,
                                qx = ori.quaternion.x,
                                qy = ori.quaternion.y,
                                qz = ori.quaternion.z,
                                pitchDeg = ori.pitchDeg,
                                rollDeg = ori.rollDeg,
                                yawDeg = ori.yawDeg,
                                accelMag = ori.linearAccelDevice.magnitude(),
                                gyroMag = ori.angularVelocityRadS.magnitude(),
                                magBx = magVal.bxUt,
                                magBy = magVal.byUt,
                                magBz = magVal.bzUt,
                                magTotalUt = magVal.totalMagnitudeUt,
                                pressureHpa = envVal.pressureHpa,
                                lux = envVal.illuminanceLux,
                                dominantHz = spec?.dominantFrequencyHz ?: 0f,
                                audioDbFs = if (audVal.isCapturing) audVal.relativeDbFs else null
                            )
                        )
                        if (sampleBatchBuffer.size >= 8) {
                            flushSampleBatch(sessId)
                        }
                    }

                    // 4. Health checks & narrative refresh
                    if (tick % 5 == 0) {
                        sensorManager.refreshHealthChecks()
                        updateDiagnostics()
                    }
                    val refreshMs = cfg.narrativeRefreshSec.coerceIn(4, 60) * 1000L
                    if (now - lastNarrativeTimeMs >= refreshMs || _latestNarrative.value == null) {
                        generateAndStoreNarrative(now, spec)
                    }
                }
            }
        }
    }

    private suspend fun runAnomalyAndCorrelationChecks(
        now: Long,
        accelSpec: SpectrumResult?,
        cfg: AppSettings
    ) {
        val sessId = _activeSessionId.value
        val ori = orientation.value
        val magVal = magnetic.value
        val envVal = environment.value
        val detected = mutableListOf<AnomalyRecord>()

        val linMag = ori.linearAccelDevice.magnitude()
        anomalyDetector.evaluateScalar(
            sensorKey = "accel_lin",
            sensorName = "Linear Acceleration",
            category = SensorCategory.MOTION,
            value = linMag,
            unit = "m/s²",
            timestampMs = now,
            sessionId = sessId,
            minSigmaFloor = 0.25f,
            plausibleCauses = listOf("Physical movement or impact", "Surface vibration", "Handling of the smartphone"),
            followUp = "Inspect Motion Lab waveform and Frequency Lab spectrum."
        )?.let { detected.add(it) }

        val gyroMag = ori.angularVelocityRadS.magnitude()
        anomalyDetector.evaluateScalar(
            sensorKey = "gyro_mag",
            sensorName = "Gyroscope Angular Rate",
            category = SensorCategory.MOTION,
            value = gyroMag,
            unit = "rad/s",
            timestampMs = now,
            sessionId = sessId,
            minSigmaFloor = 0.08f,
            plausibleCauses = listOf("Rotational movement", "Surface tilt or vibration"),
            followUp = "Check 3D Spatial view to observe rotational axis."
        )?.let { detected.add(it) }

        if (magVal.available) {
            anomalyDetector.evaluateScalar(
                sensorKey = "mag_total",
                sensorName = "Magnetometer |B|",
                category = SensorCategory.MAGNETIC,
                value = magVal.totalMagnitudeUt,
                unit = "µT",
                timestampMs = now,
                sessionId = sessId,
                minSigmaFloor = 1.5f,
                plausibleCauses = listOf("Nearby magnet, speaker, or steel object", "Active motor, transformer, or DC wiring", "Changing spatial position near ferromagnetic structure"),
                followUp = "Verify whether delta persists when rotating phone; run Figure-8 calibration if uncalibrated."
            )?.let { detected.add(it) }
        }

        envVal.illuminanceLux?.let { lx ->
            anomalyDetector.evaluateScalar(
                sensorKey = "light_lux",
                sensorName = "Ambient Light",
                category = SensorCategory.ENVIRONMENTAL,
                value = lx,
                unit = "lx",
                timestampMs = now,
                sessionId = sessId,
                minSigmaFloor = 12f,
                plausibleCauses = listOf("Light source switched on/off", "Shadow passing over optical sensor", "Device tilted toward window or luminaire"),
                followUp = "Check Proximity sensor and Environment Lab for coincident optical transitions."
            )?.let { detected.add(it) }
        }

        val audVal = audio.value
        if (audVal.isCapturing) {
            anomalyDetector.evaluateScalar(
                sensorKey = "mic_dbfs",
                sensorName = "Acoustic Microphone Level",
                category = SensorCategory.AUDIO,
                value = audVal.relativeDbFs,
                unit = "dBFS",
                timestampMs = now,
                sessionId = sessId,
                minSigmaFloor = 3.5f,
                plausibleCauses = listOf(
                    "Sudden acoustic impulse or voice/percussive event",
                    "Mechanical fan, motor, or HVAC onset",
                    "Wind turbulence across microphone port"
                ),
                followUp = "Inspect Audio Lab spectrogram & Analytics Suite acoustic-vibration coherence."
            )?.let { detected.add(it) }
        }

        anomalyDetector.evaluateMultivariate(
            accelMag = linMag,
            gyroMag = gyroMag,
            magTotalUt = magVal.totalMagnitudeUt,
            lux = envVal.illuminanceLux ?: 0f,
            timestampMs = now,
            sessionId = sessId
        )?.let { detected.add(it) }

        accelSpec?.let { spec ->
            anomalyDetector.evaluateSpectrumAnomaly(
                channelLabel = _frequencyState.value.selectedChannel.label,
                spectrum = spec,
                timestampMs = now,
                sessionId = sessId
            )?.let { detected.add(it) }
        }

        // Evaluate correlations
        val accHist = sensorManager.getChannelSamples(SignalChannel.ACCEL_MAG, 64)
        val gyrHist = sensorManager.getChannelSamples(SignalChannel.GYRO_MAG, 64)
        val magHist = sensorManager.getChannelSamples(SignalChannel.MAG_TOTAL, 64)
        val luxHist = sensorManager.getChannelSamples(SignalChannel.LUX, 64)
        val newCorrs = CorrelationEngine.evaluateMultiSensorCorrelations(
            timestampMs = now,
            accelMag = accHist,
            gyroMag = gyrHist,
            magTotal = magHist,
            lux = luxHist,
            accelSpectrum = accelSpec,
            audioSpectrum = audioSpectrum.value,
            recentAnomalies = anomalies.value + detected
        )

        withContext(Dispatchers.IO) {
            detected.forEach { a ->
                repository.insertAnomaly(a)
                repository.insertTimelineEvent(
                    TimelineEvent(
                        id = "tl_${a.id}",
                        timestampMs = a.startTimeMs,
                        type = "Anomaly",
                        sensorName = a.sensorName,
                        severity = a.severity,
                        title = "${a.severity.label}: ${a.sensorName}",
                        detail = "Peak ${"%.2f".format(a.peakValue)} ${a.unit} vs baseline ${"%.2f".format(a.baselineValue)} ${a.unit} (${"%.1f".format(a.deviationScore)}σ)",
                        evidenceCategory = EvidenceCategory.DERIVED,
                        sessionId = sessId
                    )
                )
            }
            newCorrs.take(1).forEach { c ->
                repository.insertCorrelation(c, sessId)
                repository.insertTimelineEvent(
                    TimelineEvent(
                        id = "tl_${c.id}",
                        timestampMs = c.timestampMs,
                        type = "Correlation",
                        sensorName = "${c.sensorA} & ${c.sensorB}",
                        severity = AnomalySeverity.INFO,
                        title = "Multi-Sensor Correlation",
                        detail = c.summary,
                        evidenceCategory = EvidenceCategory.INFERRED,
                        sessionId = sessId
                    )
                )
            }
            anomalyDetector.exportBaselines(cfg.activeProfileName).forEach {
                repository.upsertBaseline(it)
            }
        }
    }

    private suspend fun generateAndStoreNarrative(now: Long, accelSpec: SpectrumResult?) {
        val item = ScientificInterpreter.buildNarrative(
            timestampMs = now,
            orientation = orientation.value,
            mag = magnetic.value,
            env = environment.value,
            audio = audio.value,
            accelSpectrum = accelSpec,
            anomalies = anomalies.value,
            correlations = correlations.value
        )
        _latestNarrative.value = item
        if (item.headline != lastNarrativeHeadline || now - lastNarrativeTimeMs >= 20_000L) {
            lastNarrativeHeadline = item.headline
            lastNarrativeTimeMs = now
            withContext(Dispatchers.IO) {
                repository.insertNarrative(item)
            }
        }
    }

    private suspend fun flushSampleBatch(sessionId: Long) {
        val batch = synchronized(sampleBatchBuffer) {
            if (sampleBatchBuffer.isEmpty()) return
            val copy = sampleBatchBuffer.toList()
            sampleBatchBuffer.clear()
            copy
        }
        withContext(Dispatchers.IO) {
            repository.insertSampleBatch(batch)
            repository.getSessionById(sessionId)?.let { sess ->
                repository.updateSession(sess.copy(sampleCount = sess.sampleCount + batch.size))
            }
        }
    }

    private fun updateDiagnostics() {
        val rt = Runtime.getRuntime()
        val usedMb = (rt.totalMemory() - rt.freeMemory()) / (1024f * 1024f)
        val maxMb = rt.maxMemory() / (1024f * 1024f)
        _diagnostics.value = PerformanceDiagnostics(
            appMemoryMb = usedMb,
            maxHeapMb = maxMb,
            activeSensorCount = sensors.value.count { it.effectiveHz > 0f },
            aggregateSampleRateHz = sensorManager.getAggregateSampleRateHz(),
            processingLatencyMs = sensorManager.lastProcessingLatencyMs.value,
            droppedSamplesTotal = sensorManager.getTotalDroppedSamples(),
            dbWriteQueueDepth = repository.getPendingWriteQueueDepth(),
            foregroundServiceRunning = EnvironObservationService.isRunning,
            samplingMode = settings.value.samplingMode,
            thermalState = telemetry.value.thermalStatusLabel
        )
    }

    // --- User Controls ---
    fun toggleLiveObservation() {
        if (_isObserving.value) {
            sensorManager.stopAcquisition()
            _isObserving.value = false
        } else {
            val cfg = settings.value
            sensorManager.startAcquisition(cfg.samplingMode, cfg.customDelayMs, cfg.fusionAlgorithm, _disabledSensorIds.value)
            _isObserving.value = true
        }
    }

    fun toggleSensorEnabled(sensorId: String) {
        if (sensorId.startsWith("mic_")) {
            if (audio.value.isCapturing) {
                stopAudioCapture()
            } else if (audioEngine.hasRecordPermission()) {
                startAudioCapture()
            } else {
                _statusBanner.value = "Grant microphone permission in Audio Lab or Inventory to activate mic sensor."
            }
            return
        }
        val next = _disabledSensorIds.value.toMutableSet()
        if (sensorId in next) next.remove(sensorId) else next.add(sensorId)
        _disabledSensorIds.value = next
        val cfg = settings.value
        if (_isObserving.value) {
            sensorManager.startAcquisition(cfg.samplingMode, cfg.customDelayMs, cfg.fusionAlgorithm, next)
        }
    }

    fun setAnalyticsChannel(channel: SignalChannel) {
        _selectedAnalyticsChannel.value = channel
        refreshAnalyticsSnapshot(System.currentTimeMillis())
    }

    fun setCoherencePair(channelA: SignalChannel, channelB: SignalChannel) {
        _coherencePair.value = channelA to channelB
        refreshAnalyticsSnapshot(System.currentTimeMillis())
    }

    private fun refreshAnalyticsSnapshot(nowMs: Long) {
        val candidateChannels = listOf(
            SignalChannel.ACCEL_MAG,
            SignalChannel.LINEAR_ACCEL_MAG,
            SignalChannel.JERK_MAG,
            SignalChannel.GYRO_MAG,
            SignalChannel.MAG_TOTAL,
            SignalChannel.PRESSURE,
            SignalChannel.LUX,
            SignalChannel.MICROPHONE_DBFS
        )
        val statsList = candidateChannels.mapNotNull { ch ->
            val buf = sensorManager.getChannelSamples(ch, 256)
            if (buf.size < 6) null else {
                AnalyticsEngine.computeChannelStats(
                    channelKey = ch.name,
                    label = ch.label,
                    unit = ch.unit,
                    samples = buf,
                    sampleRateHz = sensorManager.getChannelRateHz(ch)
                )
            }
        }
        val matrixInputs = listOf(
            SignalChannel.ACCEL_MAG,
            SignalChannel.LINEAR_ACCEL_MAG,
            SignalChannel.GYRO_MAG,
            SignalChannel.MAG_TOTAL,
            SignalChannel.LUX,
            SignalChannel.PRESSURE,
            SignalChannel.MICROPHONE_DBFS
        ).mapNotNull { ch ->
            val buf = sensorManager.getChannelSamples(ch, 96)
            if (buf.size >= 8) ch.label.substringBefore(" ") to buf else null
        }
        val matrix = AnalyticsEngine.computeCorrelationMatrix(matrixInputs)

        val selCh = _selectedAnalyticsChannel.value
        val histSamples = sensorManager.getChannelSamples(selCh, 256)
        val histogram = AnalyticsEngine.computeHistogram(histSamples, 16)

        val (chA, chB) = _coherencePair.value
        val sampA = sensorManager.getChannelSamples(chA, 128)
        val sampB = sensorManager.getChannelSamples(chB, 128)
        val pairwise = AnalyticsEngine.computePairwiseCoherence(
            labelA = chA.label,
            labelB = chB.label,
            samplesA = sampA,
            samplesB = sampB,
            sampleRateHz = sensorManager.getChannelRateHz(chA)
        )

        val aud = audio.value
        val mag = magnetic.value
        _analyticsSnapshot.value = AnalyticsEngine.buildAnalyticsSnapshot(
            timestampMs = nowMs,
            stats = statsList,
            matrix = matrix,
            histogram = histogram,
            pairwise = pairwise,
            vibrationMmS = metrology.value.vibrationVelocityMmS,
            acousticDbA = if (aud.isCapturing) aud.weightedDbaApprox else null,
            geomagneticResidualUt = mag.earthFieldResidualUt
        )
    }

    fun exportAnalyticsSnapshot() {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                exporter.exportAnalyticsCsv(_analyticsSnapshot.value)
            }.onSuccess { res ->
                _lastExportResult.value = res
                _statusBanner.value = "Exported Analytics CSV: ${res.file.name} (${res.byteCount} B)"
            }.onFailure { err ->
                _statusBanner.value = "Analytics export failed: ${err.localizedMessage}"
            }
        }
    }

    fun setFrequencyChannel(channel: SignalChannel) {
        freqSpectrogramFrames.clear()
        _frequencyState.value = _frequencyState.value.copy(selectedChannel = channel, spectrogram = emptyList())
    }

    fun setFrequencyFilter(type: FilterType, cutoffHz: Float, cutoffHighHz: Float) {
        _frequencyState.value = _frequencyState.value.copy(
            filterType = type,
            filterCutoffHz = cutoffHz,
            filterCutoffHighHz = cutoffHighHz
        )
    }

    fun setWindowType(windowType: WindowType) {
        viewModelScope.launch {
            settingsRepository.update { it.copy(fftWindow = windowType) }
        }
    }

    fun setFusionAlgorithm(algorithm: com.example.core.model.FusionAlgorithm) {
        viewModelScope.launch {
            settingsRepository.update { it.copy(fusionAlgorithm = algorithm) }
        }
    }

    fun startSession(name: String, notes: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val cfg = settings.value
            val id = repository.createSession(
                name = name.ifBlank { "Observation ${System.currentTimeMillis() / 1000}" },
                profileName = cfg.activeProfileName,
                notes = notes,
                mode = cfg.samplingMode
            )
            _activeSessionId.value = id
            _activeSessionPaused.value = false
            repository.insertTimelineEvent(
                TimelineEvent(
                    id = "sess_start_$id",
                    timestampMs = System.currentTimeMillis(),
                    type = "Session",
                    sensorName = "Observatory",
                    severity = AnomalySeverity.INFO,
                    title = "Session Started",
                    detail = "Recording under profile '${cfg.activeProfileName}' (${cfg.samplingMode.label})",
                    evidenceCategory = EvidenceCategory.MEASURED,
                    sessionId = id
                )
            )
            if (cfg.backgroundMonitoringEnabled) {
                EnvironObservationService.start(appContext, cfg.samplingMode.label)
            }
        }
    }

    fun togglePauseSession() {
        val sessId = _activeSessionId.value ?: return
        val paused = !_activeSessionPaused.value
        _activeSessionPaused.value = paused
        viewModelScope.launch(Dispatchers.IO) {
            repository.getSessionById(sessId)?.let {
                repository.updateSession(it.copy(isPaused = paused))
            }
        }
    }

    fun stopSession() {
        val sessId = _activeSessionId.value ?: return
        viewModelScope.launch(Dispatchers.IO) {
            flushSampleBatch(sessId)
            val anomCount = repository.getAnomaliesForSession(sessId).size
            val corrCount = repository.getCorrelationsForSession(sessId).size
            repository.getSessionById(sessId)?.let {
                repository.updateSession(
                    it.copy(
                        endedAtMs = System.currentTimeMillis(),
                        isPaused = false,
                        anomalyCount = anomCount,
                        correlationCount = corrCount
                    )
                )
            }
            _activeSessionId.value = null
            _activeSessionPaused.value = false
            EnvironObservationService.stop(appContext)
        }
    }

    fun deleteSession(sessionId: Long) {
        viewModelScope.launch(Dispatchers.IO) {
            if (_activeSessionId.value == sessionId) {
                _activeSessionId.value = null
            }
            repository.deleteSession(sessionId)
        }
    }

    fun addUserAnnotation(text: String) {
        if (text.isBlank()) return
        viewModelScope.launch(Dispatchers.IO) {
            repository.insertAnnotation(_activeSessionId.value, text.trim())
        }
    }

    // --- Audio Controls ---
    fun startAudioCapture() {
        audioEngine.refreshHardwareMicSummary()
        audioEngine.startCapture(viewModelScope, settings.value.audioSampleRateHz, settings.value.fftWindow)
        sensorManager.discoverSensors()
    }

    fun stopAudioCapture() = audioEngine.stopCapture()

    fun toggleWavRecording() {
        if (audio.value.isRecordingWav) {
            val res = audioEngine.stopWavRecording() ?: return
            viewModelScope.launch(Dispatchers.IO) {
                repository.insertAudioClip(
                    AudioClipEntity(
                        fileName = res.first.name,
                        filePath = res.first.absolutePath,
                        durationMs = res.second,
                        sampleRateHz = res.third,
                        createdAtMs = System.currentTimeMillis(),
                        sessionId = _activeSessionId.value
                    )
                )
                _statusBanner.value = "Saved WAV recording: ${res.first.name}"
            }
        } else {
            audioEngine.startWavRecording(_activeSessionId.value)
        }
    }

    fun playAudioClip(clip: SavedAudioClip) = audioEngine.playWavFile(viewModelScope, clip.filePath)

    fun deleteAudioClip(clip: SavedAudioClip) {
        viewModelScope.launch(Dispatchers.IO) { repository.deleteAudioClip(clip) }
    }

    // --- Calibration & Baselines ---
    fun toggleMagneticCalibration() {
        if (isCalibratingMag.value) {
            sensorManager.finishMagneticCalibration()
            viewModelScope.launch(Dispatchers.IO) {
                repository.insertTimelineEvent(
                    TimelineEvent(
                        id = "cal_${System.currentTimeMillis()}",
                        timestampMs = System.currentTimeMillis(),
                        type = "Calibration",
                        sensorName = "Magnetometer",
                        severity = AnomalySeverity.INFO,
                        title = "Hard/Soft-Iron Calibration Applied",
                        detail = "Offset ${magnetic.value.hardIronOffsetUt}",
                        evidenceCategory = EvidenceCategory.DERIVED,
                        sessionId = _activeSessionId.value
                    )
                )
            }
        } else {
            sensorManager.startMagneticCalibration()
        }
    }

    fun resetMagneticCalibration() = sensorManager.resetMagneticCalibration()
    fun resetMagneticBaseline() = sensorManager.resetMagneticBaseline()

    fun selectProfile(name: String) {
        viewModelScope.launch {
            settingsRepository.update { it.copy(activeProfileName = name) }
            anomalyDetector.resetAll()
            val loaded = withContext(Dispatchers.IO) { repository.getBaselines(name) }
            anomalyDetector.loadBaselines(loaded)
            _baselinesFrozen.value = loaded.any { it.isFrozen }
        }
    }

    fun createProfile(name: String, description: String) {
        if (name.isBlank()) return
        viewModelScope.launch(Dispatchers.IO) {
            repository.createProfile(name, description)
        }
    }

    fun deleteCustomProfile(id: Long) {
        viewModelScope.launch(Dispatchers.IO) { repository.deleteCustomProfile(id) }
    }

    fun toggleFreezeBaselines() {
        val next = !_baselinesFrozen.value
        _baselinesFrozen.value = next
        anomalyDetector.setFrozen(next)
        viewModelScope.launch(Dispatchers.IO) {
            repository.setBaselinesFrozen(settings.value.activeProfileName, next)
        }
    }

    fun resetBaselines() {
        anomalyDetector.resetAll()
        _baselinesFrozen.value = false
        viewModelScope.launch(Dispatchers.IO) {
            repository.resetBaselines(settings.value.activeProfileName)
        }
    }

    // --- Playback ---
    fun loadSessionPlayback(session: ObservationSessionSummary) {
        playbackJob?.cancel()
        viewModelScope.launch(Dispatchers.IO) {
            val samples = repository.getSamplesForSession(session.id)
            val frames = samples.map { sp ->
                PlaybackFrame(
                    timestampMs = sp.timestampMs,
                    orientation = OrientationState(
                        quaternion = Quat(sp.qw, sp.qx, sp.qy, sp.qz),
                        pitchDeg = sp.pitchDeg,
                        rollDeg = sp.rollDeg,
                        yawDeg = sp.yawDeg,
                        sourceLabel = "Recorded Playback"
                    ),
                    accelMagnitude = sp.accelMag,
                    gyroMagnitude = sp.gyroMag,
                    magneticMagnitudeUt = sp.magTotalUt,
                    pressureHpa = sp.pressureHpa,
                    lux = sp.lux,
                    dominantHz = sp.dominantHz,
                    narrativeHeadline = null
                )
            }
            _playbackState.value = PlaybackState(
                sessionId = session.id,
                sessionName = session.name,
                frames = frames,
                currentIndex = 0,
                isPlaying = false,
                speedMultiplier = 1f
            )
        }
    }

    fun scrubPlayback(index: Int) {
        val pb = _playbackState.value
        if (pb.frames.isEmpty()) return
        _playbackState.value = pb.copy(currentIndex = index.coerceIn(0, pb.frames.lastIndex))
    }

    fun togglePlaybackPlaying() {
        val pb = _playbackState.value
        if (pb.frames.isEmpty()) return
        if (pb.isPlaying) {
            playbackJob?.cancel()
            _playbackState.value = pb.copy(isPlaying = false)
        } else {
            _playbackState.value = pb.copy(isPlaying = true)
            playbackJob = viewModelScope.launch {
                while (isActive && _playbackState.value.isPlaying) {
                    val cur = _playbackState.value
                    val stepDelay = (400f / cur.speedMultiplier).toLong().coerceIn(50L, 1000L)
                    delay(stepDelay)
                    val nextIdx = cur.currentIndex + 1
                    if (nextIdx >= cur.frames.size) {
                        _playbackState.value = cur.copy(currentIndex = 0, isPlaying = false)
                        break
                    } else {
                        _playbackState.value = cur.copy(currentIndex = nextIdx)
                    }
                }
            }
        }
    }

    fun setPlaybackSpeed(speed: Float) {
        _playbackState.value = _playbackState.value.copy(speedMultiplier = speed)
    }

    // --- AI Scientific Investigation ---
    fun askAiAnalyst(question: String) {
        if (question.isBlank()) return
        val now = System.currentTimeMillis()
        val userMsg = AiAnalysisMessage(
            id = "u_$now",
            isUser = true,
            timestampMs = now,
            providerLabel = "Observer",
            content = question.trim()
        )
        val assistantId = "a_${now + 1}"
        val placeholder = AiAnalysisMessage(
            id = assistantId,
            isUser = false,
            timestampMs = now + 1,
            providerLabel = settings.value.aiProvider.label,
            content = "Analyzing telemetry...",
            isStreaming = true
        )
        _aiMessages.value = _aiMessages.value + userMsg + placeholder

        val snapshot = ScientificContextSnapshot(
            timestampMs = now,
            profileName = settings.value.activeProfileName,
            orientation = orientation.value,
            magnetic = magnetic.value,
            environment = environment.value,
            audio = audio.value,
            accelSpectrum = frequencyState.value.spectrum,
            sensors = sensors.value,
            anomalies = anomalies.value,
            correlations = correlations.value
        )

        viewModelScope.launch {
            aiService.analyzeQuestion(question, snapshot, settings.value).collect { chunk ->
                _aiMessages.value = _aiMessages.value.map { msg ->
                    if (msg.id != assistantId) msg else when (chunk) {
                        is AiResponseChunk.Streaming -> msg.copy(content = chunk.partialText, isStreaming = true)
                        is AiResponseChunk.Completed -> msg.copy(
                            content = chunk.fullText,
                            providerLabel = chunk.providerUsed,
                            isStreaming = false,
                            isError = false
                        )
                        is AiResponseChunk.Error -> msg.copy(
                            content = chunk.message,
                            isStreaming = false,
                            isError = true
                        )
                    }
                }
            }
        }
    }

    // --- Export & Weather ---
    fun exportSession(sessionId: Long, format: String) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                when (format) {
                    "CSV" -> exporter.exportCsv(sessionId)
                    "JSON" -> exporter.exportJson(sessionId, sensors.value)
                    "PDF" -> exporter.exportPdfReport(sessionId, sensors.value)
                    else -> exporter.exportZipPackage(sessionId, sensors.value)
                }
            }.onSuccess { res ->
                _lastExportResult.value = res
                _statusBanner.value = "Exported ${res.formatLabel}: ${res.file.name} (${res.byteCount} B)"
            }.onFailure { err ->
                _statusBanner.value = "Export failed: ${err.localizedMessage}"
            }
        }
    }

    fun shareLastExport() {
        val res = _lastExportResult.value ?: return
        val mime = when (res.formatLabel) {
            "CSV" -> "text/csv"
            "JSON" -> "application/json"
            "PDF" -> "application/pdf"
            else -> "application/zip"
        }
        exporter.shareFile(res.file, mime)
    }

    private fun startWeatherPollingIfPermitted() {
        if (weatherJob?.isActive == true) return
        weatherJob = viewModelScope.launch(Dispatchers.IO) {
            val client = OkHttpClient.Builder().connectTimeout(10, TimeUnit.SECONDS).build()
            while (isActive && settings.value.externalWeatherEnabled) {
                val pos = position.value
                if (pos.latitude != null && pos.longitude != null) {
                    runCatching {
                        val url = "https://api.open-meteo.com/v1/forecast?latitude=${pos.latitude}&longitude=${pos.longitude}&current=surface_pressure,temperature_2m,relative_humidity_2m"
                        val req = Request.Builder().url(url).build()
                        client.newCall(req).execute().use { resp ->
                            if (resp.isSuccessful) {
                                val json = JSONObject(resp.body?.string().orEmpty()).getJSONObject("current")
                                val p = json.optDouble("surface_pressure").toFloat()
                                val t = json.optDouble("temperature_2m").toFloat()
                                val h = json.optDouble("relative_humidity_2m").toFloat()
                                sensorManager.updateExternalWeather(
                                    summary = "Open-Meteo Reference: ${"%.1f".format(t)}°C, ${"%.0f".format(h)}% RH, ${"%.1f".format(p)} hPa",
                                    externalPressureHpa = p,
                                    timestampMs = System.currentTimeMillis()
                                )
                            }
                        }
                    }
                }
                delay(300_000L) // 5 minutes
            }
        }
    }

    fun toggleBackgroundService(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.update { it.copy(backgroundMonitoringEnabled = enabled) }
            if (enabled) {
                EnvironObservationService.start(appContext, settings.value.samplingMode.label)
            } else {
                EnvironObservationService.stop(appContext)
            }
        }
    }

    fun wipeAllLocalData() {
        viewModelScope.launch(Dispatchers.IO) {
            repository.wipeAllLocalData()
            anomalyDetector.resetAll()
            val defaultGridId = repository.ensureDefaultGridSurvey()
            _selectedGridSurveyId.value = defaultGridId
            repository.ensureDefaultCustomExperiments()
            _statusBanner.value = "All local observations and logs deleted."
        }
    }

    // --- Configurable Spatial Grid Survey Controls ---
    fun selectGridSurvey(surveyId: Long) {
        _selectedGridSurveyId.value = surveyId
        _selectedGridCellCoord.value = 0 to 0
    }

    fun selectGridCell(row: Int, col: Int) {
        val survey = selectedGridSurvey.value ?: return
        _selectedGridCellCoord.value = row.coerceIn(0, survey.rows - 1) to col.coerceIn(0, survey.cols - 1)
    }

    fun createGridSurvey(name: String, rows: Int, cols: Int, spacingMeters: Float) {
        viewModelScope.launch(Dispatchers.IO) {
            val id = repository.createGridSurvey(
                name = name,
                rows = rows,
                cols = cols,
                cellSpacingMeters = spacingMeters
            )
            _selectedGridSurveyId.value = id
            _selectedGridCellCoord.value = 0 to 0
            _statusBanner.value = "Created ${rows}×${cols} survey grid (${"%.2f".format(spacingMeters)}m spacing)"
        }
    }

    fun deleteGridSurvey(surveyId: Long) {
        viewModelScope.launch(Dispatchers.IO) {
            repository.deleteGridSurvey(surveyId)
            val nextId = if (repository.gridSurveys.let { false }) null else null
            _selectedGridSurveyId.value = nextId
            val ensured = repository.ensureDefaultGridSurvey()
            if (_selectedGridSurveyId.value == null) {
                _selectedGridSurveyId.value = ensured
            }
            _statusBanner.value = "Deleted grid survey."
        }
    }

    fun setGridPlotMetric(metric: GridPlotMetric) {
        val survey = selectedGridSurvey.value ?: return
        viewModelScope.launch(Dispatchers.IO) {
            repository.updateGridActiveMetric(survey.id, metric)
        }
    }

    fun captureGridCell(row: Int, col: Int, dwellMs: Long = 1500L, note: String = "") {
        val survey = selectedGridSurvey.value ?: return
        if (row !in 0 until survey.rows || col !in 0 until survey.cols) return
        gridCaptureJob?.cancel()
        gridCaptureJob = viewModelScope.launch(Dispatchers.Default) {
            _isCapturingGridCell.value = true
            _gridCaptureProgress.value = 0f
            val steps = if (dwellMs <= 0L) 1 else (dwellMs / 150L).toInt().coerceIn(2, 20)

            var vibSum = 0f
            var microAcSum = 0f
            var vibHzSum = 0f
            var vibHzCount = 0
            var mechSum = 0f
            var acousSum = 0f
            var dbfsSum = 0f
            var dbfsCount = 0
            var acousHzSum = 0f
            var acousHzCount = 0
            var magTotSum = 0f
            var magDeltaSum = 0f
            var luxSum = 0f
            var luxCount = 0
            var pressSum = 0f
            var pressCount = 0
            val stateVotes = mutableListOf<VibrationStateLevel>()
            val originVotes = mutableListOf<VibrationOriginClass>()

            for (s in 0 until steps) {
                if (s > 0) delay(150L)
                val vr = vibrationReport.value
                val met = metrology.value
                val aud = audio.value
                val mag = magnetic.value
                val env = environment.value

                vibSum += met.vibrationVelocityMmS
                microAcSum += vr.linearAcRmsMs2
                if (vr.dominantVibHz > 0.5f) {
                    vibHzSum += vr.dominantVibHz
                    vibHzCount++
                }
                mechSum += vr.mechanicalScore
                acousSum += vr.acousticScore
                stateVotes.add(vr.stateLevel)
                originVotes.add(vr.originClass)

                if (aud.isCapturing) {
                    dbfsSum += aud.relativeDbFs
                    dbfsCount++
                    if (aud.dominantFrequencyHz > 5f) {
                        acousHzSum += aud.dominantFrequencyHz
                        acousHzCount++
                    }
                }
                magTotSum += mag.totalMagnitudeUt
                magDeltaSum += mag.orientationIndependentDeltaUt
                env.illuminanceLux?.let { luxSum += it; luxCount++ }
                env.pressureHpa?.let { pressSum += it; pressCount++ }

                _gridCaptureProgress.value = (s + 1).toFloat() / steps
            }

            val avgVib = vibSum / steps
            val avgMicro = microAcSum / steps
            val avgVibHz = if (vibHzCount > 0) vibHzSum / vibHzCount else 0f
            val avgMech = mechSum / steps
            val avgAcous = acousSum / steps
            val avgDbFs = if (dbfsCount > 0) dbfsSum / dbfsCount else null
            val avgAcousHz = if (acousHzCount > 0) acousHzSum / acousHzCount else 0f
            val avgMagTot = magTotSum / steps
            val avgMagDelta = magDeltaSum / steps
            val avgLux = if (luxCount > 0) luxSum / luxCount else null
            val avgPress = if (pressCount > 0) pressSum / pressCount else null

            val domState = stateVotes.groupingBy { it }.eachCount().maxByOrNull { it.value }?.key
                ?: VibrationStateLevel.QUIET
            val domOrigin = originVotes.groupingBy { it }.eachCount().maxByOrNull { it.value }?.key
                ?: VibrationOriginClass.NONE

            // Normalized composite anomaly index combining mechanical, acoustic & magnetic perturbations
            val vibComp = (avgVib / 0.35f) + (avgMicro / 0.03f)
            val acousComp = if (avgDbFs != null) ((avgDbFs + 60f) / 14f).coerceAtLeast(0f) else 0f
            val magComp = abs(avgMagDelta) / 4f
            val composite = (vibComp + acousComp + magComp).coerceAtLeast(0f)

            val reading = GridCellReading(
                surveyId = survey.id,
                row = row,
                col = col,
                capturedAtMs = System.currentTimeMillis(),
                sampleCount = steps,
                vibrationMmS = avgVib,
                microVibrationAcMs2 = avgMicro,
                vibrationDomHz = avgVibHz,
                vibrationState = domState,
                originClass = domOrigin,
                mechanicalScore = avgMech,
                acousticScore = avgAcous,
                acousticDbFs = avgDbFs,
                acousticDomHz = avgAcousHz,
                magTotalUt = avgMagTot,
                magDeltaUt = avgMagDelta,
                lux = avgLux,
                pressureHpa = avgPress,
                compositeAnomalyScore = composite,
                note = note.trim()
            )
            withContext(Dispatchers.IO) {
                repository.upsertGridCellReading(reading)
            }
            _isCapturingGridCell.value = false
            _gridCaptureProgress.value = 0f
            _statusBanner.value = "Recorded R${row + 1},C${col + 1}: ${domState.label} (${domOrigin.label})"
        }
    }

    fun clearGridCell(row: Int, col: Int) {
        val survey = selectedGridSurvey.value ?: return
        viewModelScope.launch(Dispatchers.IO) {
            repository.deleteGridCell(survey.id, row, col)
        }
    }

    fun exportCurrentGridCsv() {
        val survey = selectedGridSurvey.value ?: return
        val cells = selectedGridCells.value
        val est = gridSourceEstimate.value ?: GridSourceLocalizer.analyzeGrid(survey, cells, survey.activeMetric)
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                exporter.exportGridSurveyCsv(survey, cells, est)
            }.onSuccess { res ->
                _lastExportResult.value = res
                _statusBanner.value = "Exported Grid CSV: ${res.file.name} (${res.byteCount} B)"
            }.onFailure { err ->
                _statusBanner.value = "Grid export failed: ${err.localizedMessage}"
            }
        }
    }

    // --- Phyphox Physics Experiments & Custom Experiment Studio ---
    fun selectBuiltinExperiment(type: BuiltinExperimentType) {
        stopExperimentRun(keepSamples = false)
        _activeExperiment.value = _activeExperiment.value.copy(
            selectedBuiltin = type,
            selectedCustom = null,
            status = ExperimentRunStatus.IDLE,
            elapsedSec = 0f,
            countdownRemainingSec = 0f,
            samples = emptyList(),
            primarySeries = emptyList(),
            secondarySeries = emptyList(),
            derivedCurve = emptyList(),
            xyPoints = emptyList(),
            eventTimestampsSec = emptyList(),
            metrics = emptyList(),
            statusDetail = "Ready: ${type.title}. ${type.formulaHint}",
            stopwatchPhase = StopwatchPhase.ARMED_WAIT_FIRST,
            stopwatchT1Sec = null,
            stopwatchT2Sec = null,
            elevatorRefPressureHpa = null
        )
    }

    fun selectCustomExperiment(config: CustomExperimentConfig) {
        stopExperimentRun(keepSamples = false)
        _activeExperiment.value = _activeExperiment.value.copy(
            selectedBuiltin = null,
            selectedCustom = config,
            startDelaySec = config.startDelaySec,
            targetDurationSec = config.durationSec,
            status = ExperimentRunStatus.IDLE,
            elapsedSec = 0f,
            countdownRemainingSec = 0f,
            samples = emptyList(),
            primarySeries = emptyList(),
            secondarySeries = emptyList(),
            derivedCurve = emptyList(),
            xyPoints = emptyList(),
            eventTimestampsSec = emptyList(),
            metrics = emptyList(),
            statusDetail = "Ready: ${config.name} (${config.analysisMode.label})"
        )
    }

    fun setExperimentTiming(startDelaySec: Int, targetDurationSec: Int) {
        _activeExperiment.value = _activeExperiment.value.copy(
            startDelaySec = startDelaySec.coerceIn(0, 30),
            targetDurationSec = targetDurationSec.coerceIn(0, 600)
        )
    }

    fun updateExperimentParameters(
        pendulumLengthM: Float? = null,
        springMassKg: Float? = null,
        dopplerBaseFreqHz: Float? = null,
        acousticThresholdDbFs: Float? = null,
        gateUseOptical: Boolean? = null,
        gateThresholdValue: Float? = null
    ) {
        val cur = _activeExperiment.value
        _activeExperiment.value = cur.copy(
            pendulumLengthM = (pendulumLengthM ?: cur.pendulumLengthM).coerceIn(0.05f, 10f),
            springMassKg = (springMassKg ?: cur.springMassKg).coerceIn(0.01f, 50f),
            dopplerBaseFreqHz = (dopplerBaseFreqHz ?: cur.dopplerBaseFreqHz).coerceIn(50f, 10000f),
            acousticThresholdDbFs = (acousticThresholdDbFs ?: cur.acousticThresholdDbFs).coerceIn(-60f, -2f),
            gateUseOptical = gateUseOptical ?: cur.gateUseOptical,
            gateThresholdValue = (gateThresholdValue ?: cur.gateThresholdValue).coerceIn(1f, 5000f)
        )
    }

    fun zeroClinometerReference() {
        val ori = orientation.value
        _activeExperiment.value = _activeExperiment.value.copy(
            clinometerZeroPitchDeg = ori.pitchDeg,
            clinometerZeroRollDeg = ori.rollDeg
        )
        _statusBanner.value = "Clinometer reference zeroed at current orientation."
    }

    fun resetAcousticStopwatch() {
        lastStopwatchTriggerTimeSec = -10f
        _activeExperiment.value = _activeExperiment.value.copy(
            stopwatchPhase = StopwatchPhase.ARMED_WAIT_FIRST,
            stopwatchT1Sec = null,
            stopwatchT2Sec = null,
            statusDetail = "Armed — clap or make a sharp impulse to start timer."
        )
    }

    fun startOrResumeExperiment() {
        val cur = _activeExperiment.value
        if (cur.status == ExperimentRunStatus.PAUSED) {
            _activeExperiment.value = cur.copy(status = ExperimentRunStatus.RUNNING, statusDetail = "Capturing resumed...")
            launchExperimentLoop(resuming = true)
            return
        }
        if (cur.status == ExperimentRunStatus.RUNNING || cur.status == ExperimentRunStatus.COUNTDOWN) return

        // Reset runtime buffers for fresh capture
        experimentSamplesBuffer.clear()
        gateWasHigh = false
        elevatorVelocityZ = 0f
        elevatorDispZ = 0f
        lastStopwatchTriggerTimeSec = -10f

        val needsMic = cur.selectedBuiltin?.requiresMic == true ||
            (cur.selectedCustom?.channelAName?.startsWith("MICROPHONE") == true) ||
            (cur.selectedCustom?.channelBName?.startsWith("MICROPHONE") == true)
        if (needsMic && !audio.value.isCapturing) {
            if (audioEngine.hasRecordPermission()) {
                startAudioCapture()
            } else {
                _statusBanner.value = "Microphone permission required for acoustic experiments (grant in Audio Lab or Experiments)."
            }
        }

        // Optional built-in tone stimulus on custom experiment
        cur.selectedCustom?.let { custom ->
            if (custom.toneEnabled) {
                toneGenerator.updateConfig(
                    waveform = custom.toneWaveform,
                    frequencyHz = custom.toneFreqHz,
                    amplitude = 0.45f
                )
                toneGenerator.start(viewModelScope)
            }
        }
        if (cur.selectedBuiltin == BuiltinExperimentType.TONE_AND_CHIRP_GEN && !toneGenerator.state.value.isPlaying) {
            toneGenerator.start(viewModelScope)
        }

        _activeExperiment.value = cur.copy(
            status = if (cur.startDelaySec > 0) ExperimentRunStatus.COUNTDOWN else ExperimentRunStatus.RUNNING,
            countdownRemainingSec = cur.startDelaySec.toFloat(),
            elapsedSec = 0f,
            startedAtMs = System.currentTimeMillis(),
            samples = emptyList(),
            primarySeries = emptyList(),
            secondarySeries = emptyList(),
            derivedCurve = emptyList(),
            xyPoints = emptyList(),
            eventTimestampsSec = emptyList(),
            stopwatchPhase = StopwatchPhase.ARMED_WAIT_FIRST,
            stopwatchT1Sec = null,
            stopwatchT2Sec = null,
            elevatorRefPressureHpa = environment.value.pressureHpa,
            statusDetail = if (cur.startDelaySec > 0) "Starting in ${cur.startDelaySec}s..." else "Capturing live sensors..."
        )
        launchExperimentLoop(resuming = false)
    }

    fun pauseExperiment() {
        val cur = _activeExperiment.value
        if (cur.status != ExperimentRunStatus.RUNNING && cur.status != ExperimentRunStatus.COUNTDOWN) return
        experimentJob?.cancel()
        if (cur.selectedCustom?.toneEnabled == true || cur.selectedBuiltin == BuiltinExperimentType.TONE_AND_CHIRP_GEN) {
            toneGenerator.stop()
        }
        _activeExperiment.value = cur.copy(
            status = ExperimentRunStatus.PAUSED,
            statusDetail = "Paused at ${"%.2f".format(cur.elapsedSec)} s (${experimentSamplesBuffer.size} samples)."
        )
    }

    fun stopExperimentRun(keepSamples: Boolean = true) {
        experimentJob?.cancel()
        val cur = _activeExperiment.value
        if (cur.selectedCustom?.toneEnabled == true || cur.selectedBuiltin == BuiltinExperimentType.TONE_AND_CHIRP_GEN) {
            toneGenerator.stop()
        }
        if (keepSamples && experimentSamplesBuffer.isNotEmpty()) {
            _activeExperiment.value = cur.copy(
                status = ExperimentRunStatus.COMPLETED,
                statusDetail = "Captured ${experimentSamplesBuffer.size} frames over ${"%.2f".format(cur.elapsedSec)} s."
            )
        } else {
            experimentSamplesBuffer.clear()
            _activeExperiment.value = cur.copy(
                status = ExperimentRunStatus.IDLE,
                elapsedSec = 0f,
                countdownRemainingSec = 0f,
                samples = emptyList(),
                primarySeries = emptyList(),
                secondarySeries = emptyList(),
                derivedCurve = emptyList(),
                xyPoints = emptyList(),
                eventTimestampsSec = emptyList(),
                metrics = emptyList(),
                stopwatchPhase = StopwatchPhase.ARMED_WAIT_FIRST,
                stopwatchT1Sec = null,
                stopwatchT2Sec = null,
                statusDetail = "Cleared. Press Start to run experiment."
            )
        }
    }

    private fun launchExperimentLoop(resuming: Boolean) {
        experimentJob?.cancel()
        experimentJob = viewModelScope.launch(Dispatchers.Default) {
            var lastTickNs = System.nanoTime()
            if (!resuming) {
                var rem = _activeExperiment.value.countdownRemainingSec
                while (isActive && rem > 0f && _activeExperiment.value.status == ExperimentRunStatus.COUNTDOWN) {
                    delay(100L)
                    rem = (rem - 0.1f).coerceAtLeast(0f)
                    _activeExperiment.value = _activeExperiment.value.copy(
                        countdownRemainingSec = rem,
                        statusDetail = "Arming in ${"%.1f".format(rem)}s..."
                    )
                }
                if (!isActive) return@launch
                _activeExperiment.value = _activeExperiment.value.copy(
                    status = ExperimentRunStatus.RUNNING,
                    countdownRemainingSec = 0f,
                    startedAtMs = System.currentTimeMillis(),
                    elevatorRefPressureHpa = environment.value.pressureHpa,
                    statusDetail = "Capturing live physics stream..."
                )
                lastTickNs = System.nanoTime()
            }

            while (isActive && _activeExperiment.value.status == ExperimentRunStatus.RUNNING) {
                delay(50L) // ~20 Hz UI/experiment telemetry integration rate
                val nowNs = System.nanoTime()
                val dt = ((nowNs - lastTickNs) / 1_000_000_000f).coerceIn(0.01f, 0.25f)
                lastTickNs = nowNs

                val cur = _activeExperiment.value
                val nextElapsed = cur.elapsedSec + dt
                processExperimentStep(cur, nextElapsed, dt)

                if (cur.targetDurationSec > 0 && nextElapsed >= cur.targetDurationSec.toFloat()) {
                    if (cur.selectedCustom?.toneEnabled == true || cur.selectedBuiltin == BuiltinExperimentType.TONE_AND_CHIRP_GEN) {
                        toneGenerator.stop()
                    }
                    _activeExperiment.value = _activeExperiment.value.copy(
                        status = ExperimentRunStatus.COMPLETED,
                        statusDetail = "Timed run finished (${cur.targetDurationSec}s, ${experimentSamplesBuffer.size} samples)."
                    )
                    break
                }
            }
        }
    }

    private fun handleRealtimeAudioForExperiment(aud: AudioMetrics) {
        val cur = _activeExperiment.value
        if (cur.status != ExperimentRunStatus.RUNNING) return
        if (cur.selectedBuiltin != BuiltinExperimentType.ACOUSTIC_STOPWATCH) return
        if (cur.stopwatchPhase == StopwatchPhase.CAPTURED) return

        val elapsed = cur.elapsedSec
        val threshold = cur.acousticThresholdDbFs
        if (aud.relativeDbFs >= threshold && (elapsed - lastStopwatchTriggerTimeSec) > 0.22f) {
            lastStopwatchTriggerTimeSec = elapsed
            when (cur.stopwatchPhase) {
                StopwatchPhase.ARMED_WAIT_FIRST -> {
                    _activeExperiment.value = _activeExperiment.value.copy(
                        stopwatchPhase = StopwatchPhase.TIMING_WAIT_SECOND,
                        stopwatchT1Sec = elapsed,
                        statusDetail = "T1 triggered @ ${"%.3f".format(elapsed)} s — waiting for 2nd impulse..."
                    )
                }
                StopwatchPhase.TIMING_WAIT_SECOND -> {
                    val t1 = cur.stopwatchT1Sec ?: 0f
                    val deltaT = (elapsed - t1).coerceAtLeast(0.001f)
                    val dropH = 0.5f * 9.80665f * deltaT * deltaT
                    val echoD = cur.speedOfSoundMs * deltaT * 0.5f
                    _activeExperiment.value = _activeExperiment.value.copy(
                        stopwatchPhase = StopwatchPhase.CAPTURED,
                        stopwatchT2Sec = elapsed,
                        metrics = listOf(
                            ExperimentMetricReadout("Interval Δt", "%.3f".format(deltaT), "s"),
                            ExperimentMetricReadout("Free-Fall h", "%.2f".format(dropH), "m"),
                            ExperimentMetricReadout("Echo Dist", "%.2f".format(echoD), "m"),
                            ExperimentMetricReadout("Level", "%.1f".format(aud.relativeDbFs), "dBFS")
                        ),
                        statusDetail = "Captured Δt = ${"%.3f".format(deltaT)} s (Free-fall ≈ ${"%.2f".format(dropH)} m)"
                    )
                }
                StopwatchPhase.CAPTURED -> Unit
            }
        }
    }

    private fun processExperimentStep(cur: ActiveExperimentState, elapsedSec: Float, dt: Float) {
        val custom = cur.selectedCustom
        if (custom != null) {
            val chA = runCatching { SignalChannel.valueOf(custom.channelAName) }.getOrDefault(SignalChannel.LINEAR_ACCEL_MAG)
            val chB = custom.channelBName?.let { name -> runCatching { SignalChannel.valueOf(name) }.getOrNull() }
            val valA = sensorManager.getLatestChannelValue(chA) ?: 0f
            val valB = chB?.let { sensorManager.getLatestChannelValue(it) }
            val pt = ExperimentSamplePoint(tSec = elapsedSec, valA = valA, valB = valB, derivedVal = valA)
            if (experimentSamplesBuffer.size >= 1500) experimentSamplesBuffer.removeAt(0)
            experimentSamplesBuffer.add(pt)

            val analysis = PhysicsExperimentEngine.evaluateCustomExperiment(custom, experimentSamplesBuffer)
            val updatedPts = experimentSamplesBuffer.mapIndexed { idx, p ->
                p.copy(derivedVal = analysis.derivedSeries.getOrElse(idx) { p.valA })
            }
            _activeExperiment.value = cur.copy(
                elapsedSec = elapsedSec,
                samples = updatedPts,
                primarySeries = updatedPts.map { it.valA }.takeLast(120),
                secondarySeries = updatedPts.mapNotNull { it.valB }.takeLast(120),
                derivedCurve = analysis.derivedSeries.takeLast(120),
                xyPoints = analysis.xyPoints.takeLast(180),
                regressionSlope = analysis.regression?.slope ?: 0f,
                regressionIntercept = analysis.regression?.intercept ?: 0f,
                regressionRSquared = analysis.regression?.rSquared ?: 0f,
                eventTimestampsSec = analysis.eventTimestampsSec,
                metrics = analysis.metrics,
                statusDetail = analysis.headline
            )
            return
        }

        val builtin = cur.selectedBuiltin ?: return
        val ori = orientation.value
        val aud = audio.value
        val mag = magnetic.value
        val env = environment.value

        when (builtin) {
            BuiltinExperimentType.ACOUSTIC_STOPWATCH -> {
                val lvl = if (aud.isCapturing) aud.relativeDbFs else -96f
                val pt = ExperimentSamplePoint(elapsedSec, lvl, if (aud.isCapturing) aud.dominantFrequencyHz else null, lvl)
                if (experimentSamplesBuffer.size >= 1500) experimentSamplesBuffer.removeAt(0)
                experimentSamplesBuffer.add(pt)
                val t1 = cur.stopwatchT1Sec
                val t2 = cur.stopwatchT2Sec
                val metrics = if (t1 != null && t2 != null) {
                    val deltaT = (t2 - t1).coerceAtLeast(0.001f)
                    listOf(
                        ExperimentMetricReadout("Interval Δt", "%.3f".format(deltaT), "s"),
                        ExperimentMetricReadout("Free-Fall h", "%.2f".format(0.5f * 9.80665f * deltaT * deltaT), "m"),
                        ExperimentMetricReadout("Echo Dist", "%.2f".format(cur.speedOfSoundMs * deltaT * 0.5f), "m"),
                        ExperimentMetricReadout("Live Mic", "%.1f".format(lvl), "dBFS")
                    )
                } else {
                    val runningDt = if (t1 != null) (elapsedSec - t1).coerceAtLeast(0f) else 0f
                    listOf(
                        ExperimentMetricReadout("Phase", if (t1 == null) "Armed" else "Timing", ""),
                        ExperimentMetricReadout("Elapsed Δt", "%.2f".format(runningDt), "s"),
                        ExperimentMetricReadout("Live Mic", "%.1f".format(lvl), "dBFS"),
                        ExperimentMetricReadout("Threshold", "%.0f".format(cur.acousticThresholdDbFs), "dBFS")
                    )
                }
                _activeExperiment.value = cur.copy(
                    elapsedSec = elapsedSec,
                    samples = experimentSamplesBuffer.toList(),
                    primarySeries = experimentSamplesBuffer.map { it.valA }.takeLast(120),
                    metrics = metrics
                )
            }

            BuiltinExperimentType.AUDIO_AUTOCORRELATION -> {
                val pcm = lastAudioPcmFrame
                val auto = if (aud.isCapturing && pcm.size >= 256) {
                    PhysicsExperimentEngine.computeNormalizedAutocorrelation(pcm, aud.sampleRateHz.toFloat(), 55f, 1600f)
                } else null
                val f0 = auto?.frequencyHz ?: aud.dominantFrequencyHz
                val tMs = if (f0 > 10f) 1000f / f0 else 0f
                val pt = ExperimentSamplePoint(elapsedSec, f0, aud.relativeDbFs, auto?.confidence ?: 0f)
                if (experimentSamplesBuffer.size >= 1500) experimentSamplesBuffer.removeAt(0)
                experimentSamplesBuffer.add(pt)
                _activeExperiment.value = cur.copy(
                    elapsedSec = elapsedSec,
                    samples = experimentSamplesBuffer.toList(),
                    primarySeries = if (aud.waveform.isNotEmpty()) aud.waveform else experimentSamplesBuffer.map { it.valA }.takeLast(96),
                    derivedCurve = auto?.curve?.take(96) ?: emptyList(),
                    metrics = listOf(
                        ExperimentMetricReadout("Pitch f₀", "%.1f".format(f0), "Hz"),
                        ExperimentMetricReadout("Period T", "%.2f".format(tMs), "ms"),
                        ExperimentMetricReadout("Periodicity R", "${((auto?.confidence ?: 0f) * 100).toInt()}%", ""),
                        ExperimentMetricReadout("Level", "%.1f".format(aud.relativeDbFs), "dBFS")
                    ),
                    statusDetail = if (aud.isCapturing) "Pitch ${"%.1f".format(f0)} Hz (${"%.2f".format(tMs)} ms cycle)" else "Grant & start Microphone for audio autocorrelation"
                )
            }

            BuiltinExperimentType.DOPPLER_EFFECT -> {
                val peakHz = if (aud.isCapturing) aud.dominantFrequencyHz else 0f
                val dop = PhysicsExperimentEngine.computeDoppler(peakHz, cur.dopplerBaseFreqHz, cur.speedOfSoundMs)
                val pt = ExperimentSamplePoint(elapsedSec, dop.radialVelocityMs, peakHz, dop.deltaHz)
                if (experimentSamplesBuffer.size >= 1500) experimentSamplesBuffer.removeAt(0)
                experimentSamplesBuffer.add(pt)
                _activeExperiment.value = cur.copy(
                    elapsedSec = elapsedSec,
                    samples = experimentSamplesBuffer.toList(),
                    primarySeries = experimentSamplesBuffer.map { it.valA }.takeLast(120),
                    secondarySeries = experimentSamplesBuffer.mapNotNull { it.valB }.takeLast(120),
                    metrics = listOf(
                        ExperimentMetricReadout("Peak Freq", "%.1f".format(peakHz), "Hz"),
                        ExperimentMetricReadout("Shift Δf", "%+.1f".format(dop.deltaHz), "Hz"),
                        ExperimentMetricReadout("Velocity v", "%+.2f".format(dop.radialVelocityMs), "m/s"),
                        ExperimentMetricReadout("Base f₀", "%.0f".format(cur.dopplerBaseFreqHz), "Hz")
                    ),
                    statusDetail = if (aud.isCapturing) "v ≈ ${"%+.2f".format(dop.radialVelocityMs)} m/s relative to ${"%.0f".format(cur.dopplerBaseFreqHz)} Hz" else "Enable mic to track Doppler frequency shift"
                )
            }

            BuiltinExperimentType.TONE_AND_CHIRP_GEN -> {
                val tg = toneGenerator.state.value
                val micPeak = if (aud.isCapturing) aud.dominantFrequencyHz else 0f
                val pt = ExperimentSamplePoint(elapsedSec, tg.frequencyHz, if (aud.isCapturing) aud.relativeDbFs else null, micPeak)
                if (experimentSamplesBuffer.size >= 1500) experimentSamplesBuffer.removeAt(0)
                experimentSamplesBuffer.add(pt)
                _activeExperiment.value = cur.copy(
                    elapsedSec = elapsedSec,
                    samples = experimentSamplesBuffer.toList(),
                    primarySeries = if (aud.isCapturing && aud.waveform.isNotEmpty()) aud.waveform else emptyList(),
                    metrics = listOf(
                        ExperimentMetricReadout("Output", if (tg.isPlaying) "${"%.0f".format(tg.frequencyHz)} Hz" else "Muted", tg.waveform.label),
                        ExperimentMetricReadout("Amplitude", "${(tg.amplitude * 100).toInt()}%", ""),
                        ExperimentMetricReadout("Mic Peak", if (aud.isCapturing) "%.1f".format(micPeak) else "Mic Off", if (aud.isCapturing) "Hz" else ""),
                        ExperimentMetricReadout("Mic Level", if (aud.isCapturing) "%.1f".format(aud.relativeDbFs) else "--", "dBFS")
                    ),
                    statusDetail = "Generator ${if (tg.isPlaying) "ACTIVE @ ${"%.0f".format(tg.frequencyHz)} Hz (${tg.waveform.label})" else "stopped"}"
                )
            }

            BuiltinExperimentType.PENDULUM -> {
                // Track signed angular rate around primary axis or gyroscope + lateral accel
                val gyroZOrMag = if (abs(ori.angularVelocityRadS.z) >= abs(ori.angularVelocityRadS.x)) ori.angularVelocityRadS.z else ori.angularVelocityRadS.x
                val signal = if (abs(gyroZOrMag) > 0.01f) gyroZOrMag else ori.linearAccelDevice.x
                val pt = ExperimentSamplePoint(elapsedSec, signal, ori.pitchDeg, signal)
                if (experimentSamplesBuffer.size >= 1500) experimentSamplesBuffer.removeAt(0)
                experimentSamplesBuffer.add(pt)
                val res = PhysicsExperimentEngine.analyzePendulum(experimentSamplesBuffer, cur.pendulumLengthM)
                _activeExperiment.value = cur.copy(
                    elapsedSec = elapsedSec,
                    samples = experimentSamplesBuffer.toList(),
                    primarySeries = experimentSamplesBuffer.map { it.valA }.takeLast(120),
                    metrics = listOf(
                        ExperimentMetricReadout("Period T", res?.let { "%.3f".format(it.periodSec) } ?: "--", "s"),
                        ExperimentMetricReadout("Gravity g", res?.let { "%.3f".format(it.gravityMs2) } ?: "--", "m/s²"),
                        ExperimentMetricReadout("Freq f", res?.let { "%.3f".format(it.frequencyHz) } ?: "--", "Hz"),
                        ExperimentMetricReadout("Cycles / L", "${res?.cycleCount ?: 0} / ${"%.2f".format(cur.pendulumLengthM)}m", "")
                    ),
                    statusDetail = res?.let {
                        "T=${"%.3f".format(it.periodSec)} s -> g=${"%.2f".format(it.gravityMs2)} m/s² (err ${"%.1f".format(it.errorFromStdPct)}%)"
                    } ?: "Swing or oscillate pendulum to measure period T..."
                )
            }

            BuiltinExperimentType.SPRING_OSCILLATOR -> {
                val ay = ori.linearAccelDevice.y
                val az = ori.linearAccelDevice.z
                val osc = if (abs(ay) >= abs(az)) ay else az
                val pt = ExperimentSamplePoint(elapsedSec, osc, ori.linearAccelDevice.magnitude(), osc)
                if (experimentSamplesBuffer.size >= 1500) experimentSamplesBuffer.removeAt(0)
                experimentSamplesBuffer.add(pt)
                val res = PhysicsExperimentEngine.analyzeSpringOscillator(experimentSamplesBuffer, cur.springMassKg)
                _activeExperiment.value = cur.copy(
                    elapsedSec = elapsedSec,
                    samples = experimentSamplesBuffer.toList(),
                    primarySeries = experimentSamplesBuffer.map { it.valA }.takeLast(120),
                    metrics = listOf(
                        ExperimentMetricReadout("Freq f₀", res?.let { "%.2f".format(it.frequencyHz) } ?: "--", "Hz"),
                        ExperimentMetricReadout("Stiffness k", res?.let { "%.2f".format(it.springConstantNm) } ?: "--", "N/m"),
                        ExperimentMetricReadout("Damping ζ", res?.let { "%.4f".format(it.dampingRatio) } ?: "--", ""),
                        ExperimentMetricReadout("Peaks / m", "${res?.peakCount ?: 0} / ${"%.2f".format(cur.springMassKg)}kg", "")
                    ),
                    statusDetail = res?.let { "k=${"%.2f".format(it.springConstantNm)} N/m, ζ=${"%.4f".format(it.dampingRatio)}" }
                        ?: "Oscillate along phone axis to extract f₀, k & damping ζ..."
                )
            }

            BuiltinExperimentType.CENTRIPETAL_ACCEL -> {
                val omega = ori.angularVelocityRadS.magnitude()
                val omegaSq = omega * omega
                val accelMag = ori.linearAccelDevice.magnitude()
                val pt = ExperimentSamplePoint(elapsedSec, omegaSq, accelMag, omega)
                if (experimentSamplesBuffer.size >= 1500) experimentSamplesBuffer.removeAt(0)
                experimentSamplesBuffer.add(pt)
                val xy = experimentSamplesBuffer.map { it.valA to (it.valB ?: 0f) }.takeLast(180)
                val reg = PhysicsExperimentEngine.linearRegression(xy)
                _activeExperiment.value = cur.copy(
                    elapsedSec = elapsedSec,
                    samples = experimentSamplesBuffer.toList(),
                    primarySeries = experimentSamplesBuffer.mapNotNull { it.valB }.takeLast(120),
                    xyPoints = xy,
                    regressionSlope = reg?.slope ?: 0f,
                    regressionIntercept = reg?.intercept ?: 0f,
                    regressionRSquared = reg?.rSquared ?: 0f,
                    metrics = listOf(
                        ExperimentMetricReadout("Radius r", reg?.let { "%.3f".format(it.slope) } ?: "--", "m"),
                        ExperimentMetricReadout("ω²", "%.2f".format(omegaSq), "(rad/s)²"),
                        ExperimentMetricReadout("|a_lin|", "%.2f".format(accelMag), "m/s²"),
                        ExperimentMetricReadout("Fit R²", reg?.let { "%.3f".format(it.rSquared) } ?: "--", "")
                    ),
                    statusDetail = reg?.let { "Regressed radius r = ${"%.3f".format(it.slope)} m (R² = ${"%.3f".format(it.rSquared)})" }
                        ?: "Rotate device on turntable/swing to regress |a| vs ω²..."
                )
            }

            BuiltinExperimentType.INCLINATION_CLINOMETER -> {
                val relPitch = ori.pitchDeg - cur.clinometerZeroPitchDeg
                val relRoll = ori.rollDeg - cur.clinometerZeroRollDeg
                val (totalDeg, gradePct) = PhysicsExperimentEngine.computeTotalSlopeAndGrade(relPitch, relRoll)
                val pt = ExperimentSamplePoint(elapsedSec, relPitch, relRoll, totalDeg)
                if (experimentSamplesBuffer.size >= 1500) experimentSamplesBuffer.removeAt(0)
                experimentSamplesBuffer.add(pt)
                _activeExperiment.value = cur.copy(
                    elapsedSec = elapsedSec,
                    samples = experimentSamplesBuffer.toList(),
                    primarySeries = experimentSamplesBuffer.map { it.valA }.takeLast(120),
                    secondarySeries = experimentSamplesBuffer.mapNotNull { it.valB }.takeLast(120),
                    metrics = listOf(
                        ExperimentMetricReadout("Total Slope", "%.2f".format(totalDeg), "°"),
                        ExperimentMetricReadout("Grade", "%.1f".format(gradePct), "%"),
                        ExperimentMetricReadout("Rel Pitch", "%+.2f".format(relPitch), "°"),
                        ExperimentMetricReadout("Rel Roll", "%+.2f".format(relRoll), "°")
                    ),
                    statusDetail = "Inclination ${"%.2f".format(totalDeg)}° (${"%.1f".format(gradePct)}% grade)"
                )
            }

            BuiltinExperimentType.ELEVATOR_VERTICAL -> {
                val pNow = env.pressureHpa
                val pRef = cur.elevatorRefPressureHpa ?: pNow
                val deltaH = if (pNow != null && pRef != null) PhysicsExperimentEngine.barometricDeltaHeightMeters(pNow, pRef) else 0f
                val azWorld = ori.linearAccelWorld.z
                elevatorVelocityZ = elevatorVelocityZ * 0.985f + azWorld * dt
                elevatorDispZ += elevatorVelocityZ * dt
                val pt = ExperimentSamplePoint(elapsedSec, deltaH, azWorld, elevatorVelocityZ)
                if (experimentSamplesBuffer.size >= 1500) experimentSamplesBuffer.removeAt(0)
                experimentSamplesBuffer.add(pt)
                _activeExperiment.value = cur.copy(
                    elapsedSec = elapsedSec,
                    elevatorRefPressureHpa = pRef,
                    samples = experimentSamplesBuffer.toList(),
                    primarySeries = experimentSamplesBuffer.map { it.valA }.takeLast(120),
                    secondarySeries = experimentSamplesBuffer.mapNotNull { it.valB }.takeLast(120),
                    metrics = listOf(
                        ExperimentMetricReadout("Baro Δh", "%+.2f".format(deltaH), "m"),
                        ExperimentMetricReadout("Vert a_z", "%+.2f".format(azWorld), "m/s²"),
                        ExperimentMetricReadout("Est v_z", "%+.2f".format(env.variometerMs ?: elevatorVelocityZ), "m/s"),
                        ExperimentMetricReadout("Pressure", pNow?.let { "%.2f".format(it) } ?: "No Baro", "hPa")
                    ),
                    statusDetail = if (pNow != null) "Vertical Δh = ${"%+.2f".format(deltaH)} m (a_z=${"%+.2f".format(azWorld)} m/s²)" else "No barometer — tracking vertical inertial a_z"
                )
            }

            BuiltinExperimentType.MAGNETIC_OPTICAL_GATE -> {
                val valNow = if (cur.gateUseOptical) (env.illuminanceLux ?: 0f) else mag.totalMagnitudeUt
                val unit = if (cur.gateUseOptical) "lx" else "µT"
                val thresh = cur.gateThresholdValue
                val events = cur.eventTimestampsSec.toMutableList()
                val isHigh = valNow >= thresh
                if (!gateWasHigh && isHigh) {
                    if (events.isEmpty() || (elapsedSec - events.last()) > 0.08f) {
                        events.add(elapsedSec)
                    }
                    gateWasHigh = true
                } else if (gateWasHigh && valNow < thresh * 0.92f) {
                    gateWasHigh = false
                }
                val periods = (1 until events.size).map { events[it] - events[it - 1] }
                val avgPeriod = if (periods.isNotEmpty()) periods.average().toFloat() else 0f
                val rpm = if (avgPeriod > 1e-4f) 60f / avgPeriod else 0f
                val pt = ExperimentSamplePoint(elapsedSec, valNow, thresh, rpm)
                if (experimentSamplesBuffer.size >= 1500) experimentSamplesBuffer.removeAt(0)
                experimentSamplesBuffer.add(pt)
                _activeExperiment.value = cur.copy(
                    elapsedSec = elapsedSec,
                    samples = experimentSamplesBuffer.toList(),
                    primarySeries = experimentSamplesBuffer.map { it.valA }.takeLast(120),
                    eventTimestampsSec = events,
                    metrics = listOf(
                        ExperimentMetricReadout("Gate Hits", "${events.size}", ""),
                        ExperimentMetricReadout("RPM", if (rpm > 0f) "%.1f".format(rpm) else "--", "RPM"),
                        ExperimentMetricReadout("Period T", if (avgPeriod > 0f) "%.3f".format(avgPeriod) else "--", "s"),
                        ExperimentMetricReadout("Signal", "%.1f".format(valNow), unit)
                    ),
                    statusDetail = "${if (cur.gateUseOptical) "Optical" else "Magnetic"} Gate: ${events.size} pulses • ${if (rpm > 0f) "${"%.1f".format(rpm)} RPM" else "pass threshold $thresh $unit"}"
                )
            }
        }
    }

    fun saveCustomExperimentConfig(config: CustomExperimentConfig) {
        viewModelScope.launch(Dispatchers.IO) {
            val savedId = repository.saveCustomExperiment(config)
            val loaded = repository.getCustomExperimentById(savedId) ?: config.copy(id = savedId)
            _activeExperiment.value = _activeExperiment.value.copy(
                selectedBuiltin = null,
                selectedCustom = loaded,
                startDelaySec = loaded.startDelaySec,
                targetDurationSec = loaded.durationSec,
                statusDetail = "Saved custom experiment '${loaded.name}'."
            )
            _statusBanner.value = "Saved custom experiment: ${loaded.name}"
        }
    }

    fun deleteCustomExperiment(id: Long) {
        viewModelScope.launch(Dispatchers.IO) {
            repository.deleteCustomExperiment(id)
            if (_activeExperiment.value.selectedCustom?.id == id) {
                selectBuiltinExperiment(BuiltinExperimentType.PENDULUM)
            }
            _statusBanner.value = "Deleted custom experiment."
        }
    }

    fun importCustomExperimentJson(jsonText: String): Boolean {
        val parsed = PhysicsExperimentEngine.fromJsonString(jsonText)
        if (parsed == null) {
            _statusBanner.value = "Invalid custom experiment JSON."
            return false
        }
        saveCustomExperimentConfig(parsed.copy(id = 0L))
        return true
    }

    fun exportCustomExperimentDefinition(config: CustomExperimentConfig) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { exporter.exportCustomExperimentJson(config) }
                .onSuccess { res ->
                    _lastExportResult.value = res
                    _statusBanner.value = "Exported JSON: ${res.file.name}"
                }
                .onFailure { err ->
                    _statusBanner.value = "Export failed: ${err.localizedMessage}"
                }
        }
    }

    fun saveActiveExperimentRunToHistory() {
        val cur = _activeExperiment.value
        val pts = experimentSamplesBuffer.toList().ifEmpty { cur.samples }
        if (pts.isEmpty()) {
            _statusBanner.value = "Capture samples before saving run."
            return
        }
        val csv = buildString {
            appendLine("t_sec,channel_a,channel_b,derived")
            pts.forEach { p ->
                appendLine("${"%.4f".format(p.tSec)},${p.valA},${p.valB ?: ""},${p.derivedVal}")
            }
        }
        val metricsStr = cur.metrics.joinToString(" | ") { "${it.label}: ${it.value} ${it.unit}".trim() }
        val run = ExperimentRunSummary(
            experimentKey = cur.activeKey,
            experimentName = cur.activeTitle,
            isCustom = cur.isCustom,
            startedAtMs = if (cur.startedAtMs > 0L) cur.startedAtMs else System.currentTimeMillis(),
            durationSec = cur.elapsedSec,
            sampleCount = pts.size,
            summaryHeadline = cur.statusDetail,
            metricsPipe = metricsStr,
            csvData = csv
        )
        viewModelScope.launch(Dispatchers.IO) {
            repository.insertExperimentRun(run)
            _statusBanner.value = "Saved experiment run '${cur.activeTitle}' (${pts.size} samples)."
        }
    }

    fun exportActiveExperimentCsv() {
        val cur = _activeExperiment.value
        val pts = experimentSamplesBuffer.toList().ifEmpty { cur.samples }
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { exporter.exportExperimentCsv(cur.activeTitle, cur.statusDetail, pts) }
                .onSuccess { res ->
                    _lastExportResult.value = res
                    _statusBanner.value = "Exported Experiment CSV: ${res.file.name}"
                }
                .onFailure { err ->
                    _statusBanner.value = "Export failed: ${err.localizedMessage}"
                }
        }
    }

    fun deleteExperimentRun(runId: Long) {
        viewModelScope.launch(Dispatchers.IO) { repository.deleteExperimentRun(runId) }
    }

    fun restoreDefaultSettings() {
        viewModelScope.launch {
            settingsRepository.restoreDefaults()
            _statusBanner.value = "Settings restored to factory defaults."
        }
    }

    fun dismissBanner() {
        _statusBanner.value = null
    }

    fun getCapabilityReport(): DeviceCapabilityReport = sensorManager.getCapabilitySummary()

    override fun onCleared() {
        experimentJob?.cancel()
        toneGenerator.stop()
        gridCaptureJob?.cancel()
        sensorManager.stopAcquisition()
        telemetryMonitor.stop()
        locationManager.stop()
        audioEngine.stopCapture()
        hardwareRegistry.stopBleScan()
        super.onCleared()
    }
}
