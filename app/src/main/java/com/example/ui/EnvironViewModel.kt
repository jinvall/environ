package com.example.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.ai.AiResponseChunk
import com.example.core.ai.ScientificAiService
import com.example.core.ai.ScientificContextSnapshot
import com.example.core.analytics.AnalyticsEngine
import com.example.core.analytics.GridSourceLocalizer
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
import com.example.core.model.AdvancedSensorMetrology
import com.example.core.model.AiAnalysisMessage
import com.example.core.model.AnalyticsSnapshot
import com.example.core.model.AnomalyRecord
import com.example.core.model.AnomalySeverity
import com.example.core.model.AudioMetrics
import com.example.core.model.CorrelationRecord
import com.example.core.model.EnvironmentMetrics
import com.example.core.model.EnvironmentalProfile
import com.example.core.model.EvidenceCategory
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
import com.example.core.model.TelemetryMetrics
import com.example.core.model.TimelineEvent
import com.example.core.model.VibrationAnalysisReport
import com.example.core.model.VibrationOriginClass
import com.example.core.model.VibrationStateLevel
import com.example.core.sensor.AudioCaptureEngine
import com.example.core.sensor.DeviceCapabilityReport
import com.example.core.sensor.DeviceTelemetryMonitor
import com.example.core.sensor.LocationPositioningManager
import com.example.core.sensor.OpticalCameraAnalyzer
import com.example.core.sensor.SensorAcquisitionManager
import com.example.core.sensor.SignalChannel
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
import kotlin.math.abs

enum class EnvironSection(val route: String, val title: String) {
    OVERVIEW("overview", "Overview"),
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

    private val sampleBatchBuffer = mutableListOf<SamplePointEntity>()
    private val freqSpectrogramFrames = ArrayDeque<FloatArray>(36)
    private var lastNarrativeTimeMs = 0L
    private var lastNarrativeHeadline = ""
    private var playbackJob: Job? = null
    private var weatherJob: Job? = null
    private var gridCaptureJob: Job? = null

    init {
        locationManager.onGeomagneticReferenceUpdated = { dec, fieldUt, inc ->
            sensorManager.setGeomagneticReference(dec, fieldUt, inc)
        }
        audioEngine.onAudioFrame = { aud, pcm ->
            sensorManager.pushAudioTelemetry(aud, pcm)
        }
        viewModelScope.launch {
            repository.ensureBuiltInProfiles()
            val defaultGridId = repository.ensureDefaultGridSurvey()
            if (_selectedGridSurveyId.value == null) {
                _selectedGridSurveyId.value = defaultGridId
            }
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
        gridCaptureJob?.cancel()
        sensorManager.stopAcquisition()
        telemetryMonitor.stop()
        locationManager.stop()
        audioEngine.stopCapture()
        hardwareRegistry.stopBleScan()
        super.onCleared()
    }
}
