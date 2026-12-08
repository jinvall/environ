package com.example.core.sensor

import android.Manifest
import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.hardware.TriggerEvent
import android.hardware.TriggerEventListener
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.MicrophoneInfo
import android.os.Build
import com.example.core.dsp.DspEngine
import com.example.core.fusion.SensorFusionEngine
import com.example.core.math.CoordinateFrames
import com.example.core.math.Vec3
import com.example.core.model.AdvancedSensorMetrology
import com.example.core.model.AudioMetrics
import com.example.core.model.EnvironmentMetrics
import com.example.core.model.FusionAlgorithm
import com.example.core.model.MagneticMetrics
import com.example.core.model.OrientationState
import com.example.core.model.SamplingMode
import com.example.core.model.SensorCategory
import com.example.core.model.SensorDescriptor
import com.example.core.model.SensorStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * Bounded circular float buffer for high-frequency time-series capture without unbounded allocations.
 */
class FloatRingBuffer(val capacity: Int) {
    private val buffer = FloatArray(capacity)
    private var head = 0
    private var count = 0

    @Synchronized
    fun push(value: Float) {
        buffer[head] = value
        head = (head + 1) % capacity
        if (count < capacity) count++
    }

    @Synchronized
    fun snapshot(limit: Int = capacity): FloatArray {
        val n = minOf(count, limit)
        val out = FloatArray(n)
        val start = (head - n + capacity) % capacity
        for (i in 0 until n) {
            out[i] = buffer[(start + i) % capacity]
        }
        return out
    }

    @Synchronized
    fun size(): Int = count

    @Synchronized
    fun clear() {
        head = 0
        count = 0
    }
}

enum class SignalChannel(val label: String, val unit: String) {
    ACCEL_X("Accelerometer X", "m/s²"),
    ACCEL_Y("Accelerometer Y", "m/s²"),
    ACCEL_Z("Accelerometer Z", "m/s²"),
    ACCEL_MAG("Accelerometer |a|", "m/s²"),
    LINEAR_ACCEL_MAG("Linear Accel |a_lin|", "m/s²"),
    JERK_MAG("Jerk |da/dt|", "m/s³"),
    GYRO_X("Gyroscope X", "rad/s"),
    GYRO_Y("Gyroscope Y", "rad/s"),
    GYRO_Z("Gyroscope Z", "rad/s"),
    GYRO_MAG("Gyroscope |ω|", "rad/s"),
    MAG_X("Magnetometer Bx", "µT"),
    MAG_Y("Magnetometer By", "µT"),
    MAG_Z("Magnetometer Bz", "µT"),
    MAG_TOTAL("Magnetometer |B|", "µT"),
    PRESSURE("Barometric Pressure", "hPa"),
    LUX("Ambient Light", "lx"),
    MICROPHONE_DBFS("Microphone Level", "dBFS"),
    MICROPHONE_PCM("Microphone PCM", "norm")
}

/**
 * Discovers all hardware/virtual sensors via SensorManager.getSensorList(Sensor.TYPE_ALL)
 * plus physical hardware microphones via AudioManager, acquires real timestamped readings,
 * monitors sensor health, extracts uncalibrated biases, computes hard/soft-iron magnetic
 * calibration, kinematics metrology, and drives real-time sensor fusion.
 */
class SensorAcquisitionManager(private val context: Context) : SensorEventListener {
    private val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    val fusionEngine = SensorFusionEngine()

    private val discoveredSensors = mutableListOf<Sensor>()
    private val sensorMetaMap = ConcurrentHashMap<String, SensorDescriptor>()
    private val channelBuffers = ConcurrentHashMap<SignalChannel, FloatRingBuffer>().apply {
        SignalChannel.entries.forEach { put(it, FloatRingBuffer(1024)) }
    }
    private val perSensorHistory = ConcurrentHashMap<String, FloatRingBuffer>()
    private val lastTimestampMap = ConcurrentHashMap<String, Long>()
    private val lastDtMsMap = ConcurrentHashMap<String, Float>()
    private val jitterMap = ConcurrentHashMap<String, Float>()
    private val droppedMap = ConcurrentHashMap<String, Int>()
    private val pressureHistory = mutableListOf<Pair<Long, Float>>()

    // Latest raw vectors
    @Volatile private var latestAccel: Vec3? = null
    @Volatile private var latestGyro: Vec3? = null
    @Volatile private var latestGravity: Vec3? = null
    @Volatile private var latestLinearAccel: Vec3? = null
    @Volatile private var latestMagRaw: Vec3? = null
    @Volatile private var latestMagAccuracy: Int = SensorManager.SENSOR_STATUS_UNRELIABLE
    @Volatile private var latestRotationVector: FloatArray? = null
    @Volatile private var latestRotationAccuracy: Int = 0
    @Volatile private var latestPressureHpa: Float? = null
    @Volatile private var latestLux: Float? = null
    @Volatile private var latestProximityCm: Float? = null
    @Volatile private var latestHumidityPct: Float? = null
    @Volatile private var latestAmbientTempC: Float? = null
    @Volatile private var latestStepCounter: Float? = null
    @Volatile private var latestSignificantMotionTimeMs: Long? = null
    @Volatile private var latestHingeAngleDeg: Float? = null

    // Hardware factory calibration biases from uncalibrated sensors
    @Volatile private var hwGyroDriftBias: Vec3? = null
    @Volatile private var hwMagIronBias: Vec3? = null
    @Volatile private var hwAccelBias: Vec3? = null

    // Advanced kinematics / vibration / metrology trackers
    @Volatile private var prevAccelVec: Vec3? = null
    @Volatile private var prevAccelNs: Long = 0L
    @Volatile private var vibVelVec = Vec3.ZERO
    @Volatile private var prevLinAccelNs: Long = 0L
    @Volatile private var peakAccelWindow = 0f
    private val stepTimestampsMs = ArrayDeque<Long>(32)
    @Volatile private var prevMagTotalUt: Float? = null
    @Volatile private var prevMagTimeMs: Long = 0L

    // Magnetic calibration state (Figure-8 min/max hard-iron + diagonal soft-iron)
    @Volatile private var isCalibratingMag = false
    private var magMin = Vec3(Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE)
    private var magMax = Vec3(-Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE)
    private var magHardIronOffset = Vec3.ZERO
    private var magSoftIronScale = Vec3(1f, 1f, 1f)
    private var magCalibrationApplied = false
    private var magBaselineUt = 48.0f
    private var magLongTermBaselineUt = 48.0f
    private var magDeclinationDeg: Float? = null
    private var expectedEarthFieldUt: Float? = null
    private var expectedInclinationDeg: Float? = null

    // Discovered hardware microphone keys
    private val microphoneSensorKeys = mutableListOf<String>()

    private var activeSamplingMode: SamplingMode = SamplingMode.BALANCED
    private var activeCustomDelayUs: Int = 20_000
    private var activeFusionAlgorithm: FusionAlgorithm = FusionAlgorithm.ANDROID_ROTATION_VECTOR
    private var isListening = false
    private var disabledSensorIds: Set<String> = emptySet()

    private val _sensors = MutableStateFlow<List<SensorDescriptor>>(emptyList())
    val sensors: StateFlow<List<SensorDescriptor>> = _sensors.asStateFlow()

    private val _orientation = MutableStateFlow(OrientationState())
    val orientation: StateFlow<OrientationState> = _orientation.asStateFlow()

    private val _magnetic = MutableStateFlow(MagneticMetrics())
    val magnetic: StateFlow<MagneticMetrics> = _magnetic.asStateFlow()

    private val _environment = MutableStateFlow(EnvironmentMetrics())
    val environment: StateFlow<EnvironmentMetrics> = _environment.asStateFlow()

    private val _metrology = MutableStateFlow(AdvancedSensorMetrology())
    val metrology: StateFlow<AdvancedSensorMetrology> = _metrology.asStateFlow()

    private val _isCalibrating = MutableStateFlow(false)
    val isCalibrating: StateFlow<Boolean> = _isCalibrating.asStateFlow()

    private val _stepCount = MutableStateFlow<Int?>(null)
    val stepCount: StateFlow<Int?> = _stepCount.asStateFlow()

    private val _lastSignificantMotionMs = MutableStateFlow<Long?>(null)
    val lastSignificantMotionMs: StateFlow<Long?> = _lastSignificantMotionMs.asStateFlow()

    private val _lastProcessingLatencyMs = MutableStateFlow(0f)
    val lastProcessingLatencyMs: StateFlow<Float> = _lastProcessingLatencyMs.asStateFlow()

    init {
        discoverSensors()
    }

    fun discoverSensors() {
        discoveredSensors.clear()
        val all = sensorManager.getSensorList(Sensor.TYPE_ALL)
        discoveredSensors.addAll(all)
        all.forEach { sensor ->
            val key = sensorKey(sensor)
            perSensorHistory.putIfAbsent(key, FloatRingBuffer(120))
            val existing = sensorMetaMap[key]
            sensorMetaMap[key] = SensorDescriptor(
                id = key,
                sensorType = sensor.type,
                name = sensor.name,
                vendor = sensor.vendor,
                typeName = resolveTypeName(sensor),
                category = resolveCategory(sensor.type),
                version = sensor.version,
                resolution = sensor.resolution,
                maxRange = sensor.maximumRange,
                powerMa = sensor.power,
                minDelayUs = sensor.minDelay,
                maxDelayUs = sensor.maxDelay,
                reportingMode = resolveReportingMode(sensor.reportingMode),
                isWakeUp = sensor.isWakeUpSensor,
                isDynamic = Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && sensor.isDynamicSensor,
                unit = resolveUnit(sensor.type),
                status = existing?.status ?: SensorStatus.AVAILABLE,
                accuracy = existing?.accuracy ?: 0,
                latestValues = existing?.latestValues ?: emptyList(),
                historyPreview = existing?.historyPreview ?: emptyList()
            )
        }
        discoverMicrophones()
        publishInventorySnapshot()
    }

    private fun discoverMicrophones() {
        microphoneSensorKeys.clear()
        val am = audioManager ?: return
        val hasMicPerm = androidx.core.content.ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == android.content.pm.PackageManager.PERMISSION_GRANTED

        val addedAny = mutableListOf<String>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            runCatching {
                am.microphones.forEachIndexed { idx, mic ->
                    val key = "mic_hw_${mic.id}_${mic.address}"
                    addedAny.add(key)
                    perSensorHistory.putIfAbsent(key, FloatRingBuffer(120))
                    val existing = sensorMetaMap[key]
                    val dirLabel = when (mic.directionality) {
                        MicrophoneInfo.DIRECTIONALITY_OMNI -> "Omnidirectional"
                        MicrophoneInfo.DIRECTIONALITY_BI_DIRECTIONAL -> "Bidirectional"
                        MicrophoneInfo.DIRECTIONALITY_CARDIOID -> "Cardioid"
                        MicrophoneInfo.DIRECTIONALITY_HYPER_CARDIOID -> "Hyper-Cardioid"
                        MicrophoneInfo.DIRECTIONALITY_SUPER_CARDIOID -> "Super-Cardioid"
                        else -> "Unspecified"
                    }
                    val maxSpl = if (mic.maxSpl != MicrophoneInfo.SPL_UNKNOWN) mic.maxSpl else 120f
                    val res = if (mic.sensitivity != MicrophoneInfo.SENSITIVITY_UNKNOWN) mic.sensitivity else 0.0001f
                    sensorMetaMap[key] = SensorDescriptor(
                        id = key,
                        sensorType = -1000 - idx,
                        name = "${mic.description.ifBlank { "Hardware Microphone #${idx + 1}" }} ($dirLabel)",
                        vendor = "Android Audio HAL (${mic.address.ifBlank { "internal" }})",
                        typeName = "Acoustic Microphone",
                        category = SensorCategory.AUDIO,
                        version = mic.indexInTheGroup.coerceAtLeast(1),
                        resolution = res,
                        maxRange = maxSpl,
                        powerMa = 1.8f,
                        minDelayUs = 22,
                        maxDelayUs = 125,
                        reportingMode = "Continuous PCM",
                        isWakeUp = false,
                        isDynamic = false,
                        unit = "dBFS",
                        permissionRequired = Manifest.permission.RECORD_AUDIO,
                        status = existing?.status ?: if (hasMicPerm) SensorStatus.AVAILABLE else SensorStatus.PERMISSION_REQUIRED,
                        accuracy = SensorManager.SENSOR_STATUS_ACCURACY_HIGH,
                        effectiveHz = existing?.effectiveHz ?: 0f,
                        latestValues = existing?.latestValues ?: emptyList(),
                        historyPreview = existing?.historyPreview ?: emptyList(),
                        calibrationStatus = if (mic.sensitivity != MicrophoneInfo.SENSITIVITY_UNKNOWN) {
                            "Factory ${"%.1f".format(mic.sensitivity)} dBFS/Pa"
                        } else "Unreferenced dBFS"
                    )
                }
            }
        }

        if (addedAny.isEmpty()) {
            val inputs = runCatching { am.getDevices(AudioManager.GET_DEVICES_INPUTS) }.getOrNull().orEmpty()
                .filter { it.type == AudioDeviceInfo.TYPE_BUILTIN_MIC || it.type == AudioDeviceInfo.TYPE_USB_DEVICE || it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET }
            if (inputs.isNotEmpty()) {
                inputs.forEachIndexed { idx, dev ->
                    val key = "mic_dev_${dev.id}"
                    addedAny.add(key)
                    perSensorHistory.putIfAbsent(key, FloatRingBuffer(120))
                    val existing = sensorMetaMap[key]
                    val maxRate = dev.sampleRates.maxOrNull() ?: 48000
                    sensorMetaMap[key] = SensorDescriptor(
                        id = key,
                        sensorType = -1000 - idx,
                        name = "${dev.productName} Microphone",
                        vendor = "Android AudioDeviceInfo",
                        typeName = "Acoustic Microphone",
                        category = SensorCategory.AUDIO,
                        version = 1,
                        resolution = 1f / 32768f,
                        maxRange = 0f,
                        powerMa = 1.8f,
                        minDelayUs = (1_000_000 / maxRate).coerceAtLeast(20),
                        maxDelayUs = 125,
                        reportingMode = "Continuous PCM",
                        isWakeUp = false,
                        isDynamic = dev.type == AudioDeviceInfo.TYPE_USB_DEVICE,
                        unit = "dBFS",
                        permissionRequired = Manifest.permission.RECORD_AUDIO,
                        status = existing?.status ?: if (hasMicPerm) SensorStatus.AVAILABLE else SensorStatus.PERMISSION_REQUIRED,
                        accuracy = SensorManager.SENSOR_STATUS_ACCURACY_MEDIUM,
                        effectiveHz = existing?.effectiveHz ?: 0f,
                        latestValues = existing?.latestValues ?: emptyList(),
                        historyPreview = existing?.historyPreview ?: emptyList(),
                        calibrationStatus = "Rates up to $maxRate Hz"
                    )
                }
            } else {
                val hasFeature = context.packageManager.hasSystemFeature(android.content.pm.PackageManager.FEATURE_MICROPHONE)
                if (hasFeature) {
                    val key = "mic_primary_default"
                    addedAny.add(key)
                    perSensorHistory.putIfAbsent(key, FloatRingBuffer(120))
                    val existing = sensorMetaMap[key]
                    sensorMetaMap[key] = SensorDescriptor(
                        id = key,
                        sensorType = -1000,
                        name = "Primary Acoustic Microphone",
                        vendor = "System Audio HAL",
                        typeName = "Acoustic Microphone",
                        category = SensorCategory.AUDIO,
                        version = 1,
                        resolution = 1f / 32768f,
                        maxRange = 0f,
                        powerMa = 1.8f,
                        minDelayUs = 22,
                        maxDelayUs = 125,
                        reportingMode = "Continuous PCM",
                        isWakeUp = false,
                        isDynamic = false,
                        unit = "dBFS",
                        permissionRequired = Manifest.permission.RECORD_AUDIO,
                        status = existing?.status ?: if (hasMicPerm) SensorStatus.AVAILABLE else SensorStatus.PERMISSION_REQUIRED,
                        accuracy = SensorManager.SENSOR_STATUS_ACCURACY_MEDIUM,
                        effectiveHz = existing?.effectiveHz ?: 0f,
                        latestValues = existing?.latestValues ?: emptyList(),
                        historyPreview = existing?.historyPreview ?: emptyList(),
                        calibrationStatus = "PCM 16-bit Relative dBFS"
                    )
                }
            }
        }
        microphoneSensorKeys.addAll(addedAny)
    }

    /**
     * Feeds live AudioCaptureEngine frames into SensorInventory descriptors and unified DSP SignalChannels.
     */
    fun pushAudioTelemetry(audio: AudioMetrics, pcmSamples: FloatArray) {
        channelBuffers[SignalChannel.MICROPHONE_DBFS]?.push(audio.relativeDbFs)
        for (i in pcmSamples.indices step maxOf(1, pcmSamples.size / 128)) {
            channelBuffers[SignalChannel.MICROPHONE_PCM]?.push(pcmSamples[i])
        }
        val nowMs = System.currentTimeMillis()
        if (microphoneSensorKeys.isEmpty()) discoverMicrophones()
        microphoneSensorKeys.forEach { key ->
            perSensorHistory[key]?.push(audio.relativeDbFs)
            sensorMetaMap[key]?.let { existing ->
                val status = when {
                    !audio.hasPermission -> SensorStatus.PERMISSION_REQUIRED
                    audio.isCapturing -> SensorStatus.ACTIVE
                    key in disabledSensorIds -> SensorStatus.UNAVAILABLE
                    else -> SensorStatus.AVAILABLE
                }
                val issues = mutableListOf<String>()
                if (audio.isCapturing && audio.peakAmplitude >= 0.98f) {
                    issues.add("Acoustic PCM clipping detected (≥ 0 dBFS)")
                }
                sensorMetaMap[key] = existing.copy(
                    status = status,
                    lastWallTimeMs = if (audio.isCapturing) nowMs else existing.lastWallTimeMs,
                    effectiveHz = if (audio.isCapturing) audio.sampleRateHz.toFloat() else 0f,
                    healthIssues = issues,
                    latestValues = if (audio.isCapturing) {
                        listOf(audio.relativeDbFs, audio.dominantFrequencyHz, audio.weightedDbaApprox)
                    } else emptyList(),
                    historyPreview = perSensorHistory[key]?.snapshot(48)?.toList() ?: emptyList()
                )
            }
        }
        if (System.currentTimeMillis() - lastSnapshotPublishMs > 150L) {
            publishInventorySnapshot()
        }
    }

    @Synchronized
    fun startAcquisition(
        mode: SamplingMode = activeSamplingMode,
        customDelayMs: Int = 20,
        fusionAlgorithm: FusionAlgorithm = activeFusionAlgorithm,
        disabledIds: Set<String> = disabledSensorIds
    ) {
        activeSamplingMode = mode
        activeCustomDelayUs = (customDelayMs * 1000).coerceAtLeast(2_000)
        activeFusionAlgorithm = fusionAlgorithm
        disabledSensorIds = disabledIds

        if (isListening) {
            sensorManager.unregisterListener(this)
        }

        val targetDelayUs = if (mode == SamplingMode.CUSTOM) activeCustomDelayUs else mode.delayUs
        val maxLatencyUs = if (mode == SamplingMode.CUSTOM) activeCustomDelayUs else mode.maxReportLatencyUs

        discoveredSensors.forEach { sensor ->
            val key = sensorKey(sensor)
            if (key in disabledSensorIds) {
                sensorMetaMap[key] = sensorMetaMap[key]?.copy(status = SensorStatus.UNAVAILABLE) ?: return@forEach
                return@forEach
            }
            if (sensor.reportingMode == Sensor.REPORTING_MODE_ONE_SHOT) {
                if (sensor.type == Sensor.TYPE_SIGNIFICANT_MOTION) {
                    sensorManager.requestTriggerSensor(object : TriggerEventListener() {
                        override fun onTrigger(event: TriggerEvent?) {
                            _lastSignificantMotionMs.value = System.currentTimeMillis()
                            latestSignificantMotionTimeMs = _lastSignificantMotionMs.value
                        }
                    }, sensor)
                    sensorMetaMap[key] = sensorMetaMap[key]?.copy(status = SensorStatus.ACTIVE) ?: return@forEach
                }
                return@forEach
            }
            // Register standard & vendor continuous/on-change sensors
            val effectiveDelay = if (sensor.minDelay > 0) maxOf(targetDelayUs, sensor.minDelay) else targetDelayUs
            val ok = runCatching {
                sensorManager.registerListener(this, sensor, effectiveDelay, maxLatencyUs)
            }.getOrDefault(false)
            sensorMetaMap[key] = sensorMetaMap[key]?.copy(
                status = if (ok) SensorStatus.ACTIVE else SensorStatus.ERROR
            ) ?: return@forEach
        }
        isListening = true
        publishInventorySnapshot()
    }

    @Synchronized
    fun stopAcquisition() {
        if (!isListening) return
        sensorManager.unregisterListener(this)
        isListening = false
        sensorMetaMap.keys.forEach { key ->
            val current = sensorMetaMap[key] ?: return@forEach
            if (current.status == SensorStatus.ACTIVE) {
                sensorMetaMap[key] = current.copy(status = SensorStatus.AVAILABLE)
            }
        }
        publishInventorySnapshot()
    }

    fun updateSamplingConfig(mode: SamplingMode, customDelayMs: Int, fusion: FusionAlgorithm, disabledIds: Set<String>) {
        val needsRestart = isListening && (mode != activeSamplingMode || customDelayMs * 1000 != activeCustomDelayUs || disabledIds != disabledSensorIds)
        activeSamplingMode = mode
        activeCustomDelayUs = (customDelayMs * 1000).coerceAtLeast(2_000)
        activeFusionAlgorithm = fusion
        disabledSensorIds = disabledIds
        if (needsRestart) {
            startAcquisition(mode, customDelayMs, fusion, disabledIds)
        }
    }

    fun startMagneticCalibration() {
        magMin = Vec3(Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE)
        magMax = Vec3(-Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE)
        isCalibratingMag = true
        _isCalibrating.value = true
    }

    fun finishMagneticCalibration() {
        isCalibratingMag = false
        _isCalibrating.value = false
        if (magMin.x < magMax.x && magMin.y < magMax.y && magMin.z < magMax.z) {
            magHardIronOffset = Vec3(
                (magMax.x + magMin.x) * 0.5f,
                (magMax.y + magMin.y) * 0.5f,
                (magMax.z + magMin.z) * 0.5f
            )
            val spanX = (magMax.x - magMin.x) * 0.5f
            val spanY = (magMax.y - magMin.y) * 0.5f
            val spanZ = (magMax.z - magMin.z) * 0.5f
            val avgSpan = (spanX + spanY + spanZ) / 3f
            if (avgSpan > 5f && spanX > 2f && spanY > 2f && spanZ > 2f) {
                magSoftIronScale = Vec3(
                    (avgSpan / spanX).coerceIn(0.6f, 1.5f),
                    (avgSpan / spanY).coerceIn(0.6f, 1.5f),
                    (avgSpan / spanZ).coerceIn(0.6f, 1.5f)
                )
            }
            magCalibrationApplied = true
        }
    }

    fun resetMagneticCalibration() {
        isCalibratingMag = false
        _isCalibrating.value = false
        magHardIronOffset = Vec3.ZERO
        magSoftIronScale = Vec3(1f, 1f, 1f)
        magCalibrationApplied = false
    }

    fun resetMagneticBaseline() {
        val current = _magnetic.value.totalMagnitudeUt
        if (current > 1f) {
            magBaselineUt = current
            magLongTermBaselineUt = current
        }
    }

    fun setGeomagneticReference(
        declinationDeg: Float?,
        expectedFieldUt: Float? = expectedEarthFieldUt,
        expectedInclinationDeg: Float? = this.expectedInclinationDeg
    ) {
        magDeclinationDeg = declinationDeg
        this.expectedEarthFieldUt = expectedFieldUt
        this.expectedInclinationDeg = expectedInclinationDeg
    }

    fun getChannelSamples(channel: SignalChannel, limit: Int = 512): FloatArray =
        channelBuffers[channel]?.snapshot(limit) ?: FloatArray(0)

    fun getLatestChannelValue(channel: SignalChannel): Float? =
        channelBuffers[channel]?.snapshot(1)?.firstOrNull()

    fun getChannelRateHz(channel: SignalChannel): Float {
        if (channel == SignalChannel.MICROPHONE_PCM) {
            return sensorMetaMap.values.firstOrNull { it.category == SensorCategory.AUDIO && it.effectiveHz > 100f }?.effectiveHz ?: 44100f
        }
        if (channel == SignalChannel.MICROPHONE_DBFS) {
            return 21.5f // ~2048 samples @ 44.1 kHz
        }
        val targetType = when (channel) {
            SignalChannel.ACCEL_X, SignalChannel.ACCEL_Y, SignalChannel.ACCEL_Z, SignalChannel.ACCEL_MAG, SignalChannel.JERK_MAG -> Sensor.TYPE_ACCELEROMETER
            SignalChannel.LINEAR_ACCEL_MAG -> Sensor.TYPE_LINEAR_ACCELERATION
            SignalChannel.GYRO_X, SignalChannel.GYRO_Y, SignalChannel.GYRO_Z, SignalChannel.GYRO_MAG -> Sensor.TYPE_GYROSCOPE
            SignalChannel.MAG_X, SignalChannel.MAG_Y, SignalChannel.MAG_Z, SignalChannel.MAG_TOTAL -> Sensor.TYPE_MAGNETIC_FIELD
            SignalChannel.PRESSURE -> Sensor.TYPE_PRESSURE
            SignalChannel.LUX -> Sensor.TYPE_LIGHT
            SignalChannel.MICROPHONE_DBFS, SignalChannel.MICROPHONE_PCM -> Sensor.TYPE_ALL
        }
        val match = sensorMetaMap.values.firstOrNull { it.sensorType == targetType && it.effectiveHz > 0.1f }
        if (match != null) return match.effectiveHz
        val delayUs = if (activeSamplingMode == SamplingMode.CUSTOM) activeCustomDelayUs else activeSamplingMode.delayUs
        return (1_000_000f / delayUs).coerceIn(1f, 200f)
    }

    fun getTotalDroppedSamples(): Int = droppedMap.values.sum()

    fun getAggregateSampleRateHz(): Float =
        sensorMetaMap.values.filter { it.status == SensorStatus.ACTIVE }.sumOf { it.effectiveHz.toDouble() }.toFloat()

    fun getCapabilitySummary(): DeviceCapabilityReport {
        val types = discoveredSensors.map { it.type }.toSet()
        return DeviceCapabilityReport(
            totalSensors = discoveredSensors.size + microphoneSensorKeys.size,
            hasAccelerometer = Sensor.TYPE_ACCELEROMETER in types,
            hasGyroscope = Sensor.TYPE_GYROSCOPE in types,
            hasMagnetometer = Sensor.TYPE_MAGNETIC_FIELD in types,
            hasBarometer = Sensor.TYPE_PRESSURE in types,
            hasLight = Sensor.TYPE_LIGHT in types,
            hasProximity = Sensor.TYPE_PROXIMITY in types,
            hasHumidity = Sensor.TYPE_RELATIVE_HUMIDITY in types,
            hasAmbientTemp = Sensor.TYPE_AMBIENT_TEMPERATURE in types,
            hasRotationVector = Sensor.TYPE_ROTATION_VECTOR in types,
            hasStepCounter = Sensor.TYPE_STEP_COUNTER in types,
            hasMicrophone = microphoneSensorKeys.isNotEmpty(),
            microphoneCount = microphoneSensorKeys.size
        )
    }

    fun refreshHealthChecks() {
        val now = System.currentTimeMillis()
        sensorMetaMap.forEach { (key, desc) ->
            if (desc.status == SensorStatus.ACTIVE && desc.lastWallTimeMs > 0L) {
                val ageMs = now - desc.lastWallTimeMs
                val issues = desc.healthIssues.toMutableList()
                if (ageMs > 5_000L && desc.reportingMode == "Continuous") {
                    if ("Stale readings (${ageMs / 1000}s)" !in issues) {
                        issues.add("Stale readings (no samples for ${ageMs / 1000}s)")
                    }
                    sensorMetaMap[key] = desc.copy(healthIssues = issues.take(4))
                }
            }
        }
        publishInventorySnapshot()
    }

    override fun onSensorChanged(event: SensorEvent) {
        val startNs = System.nanoTime()
        val nowMs = System.currentTimeMillis()
        val sensor = event.sensor
        val key = sensorKey(sensor)

        // Timing & Health tracking
        val prevTs = lastTimestampMap[key]
        var effHz = sensorMetaMap[key]?.effectiveHz ?: 0f
        var jitter = jitterMap[key] ?: 0f
        if (prevTs != null && event.timestamp > prevTs) {
            val dtMs = (event.timestamp - prevTs) / 1_000_000f
            if (dtMs in 0.5f..5000f) {
                val instantHz = 1000f / dtMs
                effHz = if (effHz <= 0f) instantHz else effHz * 0.85f + instantHz * 0.15f
                val prevDt = lastDtMsMap[key] ?: dtMs
                val diff = abs(dtMs - prevDt)
                jitter = jitter * 0.85f + diff * 0.15f
                if (dtMs > prevDt * 3.5f && prevDt > 2f && dtMs > 60f) {
                    droppedMap[key] = (droppedMap[key] ?: 0) + 1
                }
                lastDtMsMap[key] = dtMs
                jitterMap[key] = jitter
            }
        }
        lastTimestampMap[key] = event.timestamp

        val vals = event.values.toList()
        val primaryVal = when {
            vals.size >= 3 && (sensor.type == Sensor.TYPE_ACCELEROMETER ||
                sensor.type == Sensor.TYPE_GYROSCOPE ||
                sensor.type == Sensor.TYPE_MAGNETIC_FIELD ||
                sensor.type == Sensor.TYPE_LINEAR_ACCELERATION ||
                sensor.type == Sensor.TYPE_GRAVITY) ->
                sqrt(vals[0] * vals[0] + vals[1] * vals[1] + vals[2] * vals[2])
            vals.isNotEmpty() -> vals[0]
            else -> 0f
        }
        perSensorHistory[key]?.push(primaryVal)

        val issues = mutableListOf<String>()
        if (event.accuracy == SensorManager.SENSOR_STATUS_UNRELIABLE) {
            issues.add("Accuracy unreliable — calibration recommended")
        }
        if (sensor.maximumRange > 0f && vals.any { abs(it) >= sensor.maximumRange * 0.98f }) {
            issues.add("Signal near hardware saturation (${sensor.maximumRange})")
        }
        if (jitter > 25f) {
            issues.add("Irregular timestamp jitter (${"%.1f".format(jitter)} ms)")
        }
        if (vals.size >= 3 && vals[0] == 0f && vals[1] == 0f && vals[2] == 0f &&
            (sensor.type == Sensor.TYPE_ACCELEROMETER || sensor.type == Sensor.TYPE_MAGNETIC_FIELD)
        ) {
            issues.add("Unexpected all-zero vector")
        }

        sensorMetaMap[key]?.let { existing ->
            sensorMetaMap[key] = existing.copy(
                status = SensorStatus.ACTIVE,
                accuracy = event.accuracy,
                lastTimestampNs = event.timestamp,
                lastWallTimeMs = nowMs,
                effectiveHz = effHz,
                jitterMs = jitter,
                droppedSamples = droppedMap[key] ?: 0,
                healthIssues = issues,
                latestValues = vals,
                historyPreview = perSensorHistory[key]?.snapshot(48)?.toList() ?: emptyList(),
                calibrationStatus = accuracyLabel(event.accuracy)
            )
        }

        when (sensor.type) {
            Sensor.TYPE_ACCELEROMETER -> {
                val v = Vec3(event.values[0], event.values[1], event.values[2])
                latestAccel = v
                channelBuffers[SignalChannel.ACCEL_X]?.push(v.x)
                channelBuffers[SignalChannel.ACCEL_Y]?.push(v.y)
                channelBuffers[SignalChannel.ACCEL_Z]?.push(v.z)
                val aMag = v.magnitude()
                channelBuffers[SignalChannel.ACCEL_MAG]?.push(aMag)

                // Compute mechanical Jerk |da/dt|
                val prevA = prevAccelVec
                if (prevA != null && prevAccelNs > 0L && event.timestamp > prevAccelNs) {
                    val dtSec = ((event.timestamp - prevAccelNs) / 1_000_000_000f).coerceIn(0.002f, 0.5f)
                    val jerkMag = (v - prevA).magnitude() / dtSec
                    channelBuffers[SignalChannel.JERK_MAG]?.push(jerkMag)
                    updateMetrologyFromAccel(v, aMag, jerkMag)
                }
                prevAccelVec = v
                prevAccelNs = event.timestamp
                updateFusion(event.timestamp, nowMs)
            }
            Sensor.TYPE_ACCELEROMETER_UNCALIBRATED -> {
                if (event.values.size >= 6) {
                    hwAccelBias = Vec3(event.values[3], event.values[4], event.values[5])
                }
            }
            Sensor.TYPE_LINEAR_ACCELERATION -> {
                val v = Vec3(event.values[0], event.values[1], event.values[2])
                latestLinearAccel = v
                val linMag = v.magnitude()
                channelBuffers[SignalChannel.LINEAR_ACCEL_MAG]?.push(linMag)
                if (prevLinAccelNs > 0L && event.timestamp > prevLinAccelNs) {
                    val dt = ((event.timestamp - prevLinAccelNs) / 1_000_000_000f).coerceIn(0.002f, 0.25f)
                    // High-pass leaky integration for vibration velocity (m/s -> mm/s)
                    vibVelVec = vibVelVec * 0.92f + v * dt
                    if (linMag > peakAccelWindow) peakAccelWindow = linMag else peakAccelWindow *= 0.985f
                    updateMetrologyVibration(vibVelVec.magnitude() * 1000f, peakAccelWindow)
                }
                prevLinAccelNs = event.timestamp
            }
            Sensor.TYPE_GRAVITY -> {
                latestGravity = Vec3(event.values[0], event.values[1], event.values[2])
            }
            Sensor.TYPE_GYROSCOPE -> {
                val v = Vec3(event.values[0], event.values[1], event.values[2])
                latestGyro = v
                channelBuffers[SignalChannel.GYRO_X]?.push(v.x)
                channelBuffers[SignalChannel.GYRO_Y]?.push(v.y)
                channelBuffers[SignalChannel.GYRO_Z]?.push(v.z)
                channelBuffers[SignalChannel.GYRO_MAG]?.push(v.magnitude())
                if (latestAccel == null) updateFusion(event.timestamp, nowMs)
            }
            Sensor.TYPE_GYROSCOPE_UNCALIBRATED -> {
                if (event.values.size >= 6) {
                    hwGyroDriftBias = Vec3(event.values[3], event.values[4], event.values[5])
                }
            }
            Sensor.TYPE_ROTATION_VECTOR, Sensor.TYPE_GAME_ROTATION_VECTOR -> {
                if (sensor.type == Sensor.TYPE_ROTATION_VECTOR || latestRotationVector == null) {
                    latestRotationVector = event.values.copyOf()
                    latestRotationAccuracy = event.accuracy
                    if (latestAccel == null) updateFusion(event.timestamp, nowMs)
                }
            }
            Sensor.TYPE_MAGNETIC_FIELD -> {
                val raw = Vec3(event.values[0], event.values[1], event.values[2])
                latestMagRaw = raw
                latestMagAccuracy = event.accuracy
                processMagnetic(raw, nowMs)
            }
            Sensor.TYPE_MAGNETIC_FIELD_UNCALIBRATED -> {
                if (event.values.size >= 6) {
                    hwMagIronBias = Vec3(event.values[3], event.values[4], event.values[5])
                }
            }
            Sensor.TYPE_PRESSURE -> {
                val hpa = event.values[0]
                latestPressureHpa = hpa
                channelBuffers[SignalChannel.PRESSURE]?.push(hpa)
                synchronized(pressureHistory) {
                    pressureHistory.add(nowMs to hpa)
                    val cutoff = nowMs - 3_600_000L
                    while (pressureHistory.size > 360 || (pressureHistory.isNotEmpty() && pressureHistory.first().first < cutoff)) {
                        pressureHistory.removeAt(0)
                    }
                }
                publishEnvironment()
            }
            Sensor.TYPE_LIGHT -> {
                val lux = event.values[0]
                latestLux = lux
                channelBuffers[SignalChannel.LUX]?.push(lux)
                publishEnvironment()
            }
            Sensor.TYPE_PROXIMITY -> {
                latestProximityCm = event.values[0]
                publishEnvironment()
            }
            Sensor.TYPE_RELATIVE_HUMIDITY -> {
                latestHumidityPct = event.values[0]
                publishEnvironment()
            }
            Sensor.TYPE_AMBIENT_TEMPERATURE -> {
                latestAmbientTempC = event.values[0]
                publishEnvironment()
            }
            Sensor.TYPE_STEP_COUNTER -> {
                latestStepCounter = event.values[0]
                _stepCount.value = event.values[0].toInt()
            }
            Sensor.TYPE_STEP_DETECTOR -> {
                synchronized(stepTimestampsMs) {
                    stepTimestampsMs.addLast(nowMs)
                    while (stepTimestampsMs.size > 20 || (stepTimestampsMs.isNotEmpty() && nowMs - stepTimestampsMs.first() > 20_000L)) {
                        stepTimestampsMs.removeFirst()
                    }
                }
            }
            Sensor.TYPE_HINGE_ANGLE -> {
                latestHingeAngleDeg = event.values.firstOrNull()
            }
        }

        val elapsedMs = (System.nanoTime() - startNs) / 1_000_000f
        _lastProcessingLatencyMs.value = _lastProcessingLatencyMs.value * 0.9f + elapsedMs * 0.1f
        if (System.currentTimeMillis() - lastSnapshotPublishMs > 120L) {
            publishInventorySnapshot()
        }
    }

    override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) {
        val key = sensorKey(sensor)
        sensorMetaMap[key]?.let {
            sensorMetaMap[key] = it.copy(
                accuracy = accuracy,
                calibrationStatus = accuracyLabel(accuracy)
            )
        }
        if (sensor.type == Sensor.TYPE_MAGNETIC_FIELD) {
            latestMagAccuracy = accuracy
        }
    }

    private var lastSnapshotPublishMs = 0L

    private fun publishInventorySnapshot() {
        lastSnapshotPublishMs = System.currentTimeMillis()
        _sensors.value = sensorMetaMap.values.sortedWith(
            compareBy<SensorDescriptor> { it.category.ordinal }.thenBy { it.name }
        )
    }

    private fun updateMetrologyFromAccel(accel: Vec3, accelMag: Float, jerkMag: Float) {
        val tiltRad = atan2(sqrt(accel.x * accel.x + accel.y * accel.y).toDouble(), abs(accel.z).toDouble())
        val tiltDeg = (tiltRad * 180.0 / PI).toFloat()
        val wMag = latestGyro?.magnitude() ?: 0f
        val cadenceSpm = synchronized(stepTimestampsMs) {
            if (stepTimestampsMs.size >= 2) {
                val spanMin = (stepTimestampsMs.last() - stepTimestampsMs.first()) / 60_000f
                if (spanMin > 0.01f) ((stepTimestampsMs.size - 1) / spanMin).coerceIn(0f, 240f) else 0f
            } else 0f
        }
        val accSnap = channelBuffers[SignalChannel.ACCEL_MAG]?.snapshot(48) ?: FloatArray(0)
        val gyrSnap = channelBuffers[SignalChannel.GYRO_MAG]?.snapshot(48) ?: FloatArray(0)
        val magSnap = channelBuffers[SignalChannel.MAG_TOTAL]?.snapshot(48) ?: FloatArray(0)

        _metrology.value = _metrology.value.copy(
            jerkMagMs3 = jerkMag,
            rotationalEnergyProxy = 0.5f * wMag * wMag,
            stepCadenceSpm = cadenceSpm,
            tiltFromVerticalDeg = tiltDeg,
            gravityDeviationMs2 = accelMag - SensorManager.GRAVITY_EARTH,
            hardwareGyroDriftRadS = hwGyroDriftBias,
            hardwareAccelBiasMs2 = hwAccelBias,
            accelAllanDeviation = DspEngine.computeAllanDeviation(accSnap, 4),
            gyroAllanDeviation = DspEngine.computeAllanDeviation(gyrSnap, 4),
            magAllanDeviation = DspEngine.computeAllanDeviation(magSnap, 4),
            hingeAngleDeg = latestHingeAngleDeg
        )
    }

    private fun updateMetrologyVibration(vibMmS: Float, peakAccel: Float) {
        val isoClass = when {
            vibMmS < 0.71f -> "ISO Zone A: Calm (<0.71 mm/s)"
            vibMmS < 1.80f -> "ISO Zone B: Light Vibration"
            vibMmS < 4.50f -> "ISO Zone C: Elevated Vibration"
            else -> "ISO Zone D: High Mechanical Excitation"
        }
        _metrology.value = _metrology.value.copy(
            peakAccelMs2 = peakAccel,
            vibrationVelocityMmS = vibMmS,
            isoVibrationClass = isoClass
        )
    }

    private fun processMagnetic(raw: Vec3, nowMs: Long) {
        if (isCalibratingMag) {
            magMin = Vec3(minOf(magMin.x, raw.x), minOf(magMin.y, raw.y), minOf(magMin.z, raw.z))
            magMax = Vec3(maxOf(magMax.x, raw.x), maxOf(magMax.y, raw.y), maxOf(magMax.z, raw.z))
        }
        val calibrated = if (magCalibrationApplied) {
            CoordinateFrames.applyMagneticCalibration(raw, magHardIronOffset, magSoftIronScale)
        } else {
            raw
        }
        val magTotal = calibrated.magnitude()
        channelBuffers[SignalChannel.MAG_X]?.push(calibrated.x)
        channelBuffers[SignalChannel.MAG_Y]?.push(calibrated.y)
        channelBuffers[SignalChannel.MAG_Z]?.push(calibrated.z)
        channelBuffers[SignalChannel.MAG_TOTAL]?.push(magTotal)

        val gradient = if (prevMagTotalUt != null && prevMagTimeMs > 0L && nowMs > prevMagTimeMs) {
            val dtSec = ((nowMs - prevMagTimeMs) / 1000f).coerceAtLeast(0.005f)
            abs(magTotal - prevMagTotalUt!!) / dtSec
        } else 0f
        prevMagTotalUt = magTotal
        prevMagTimeMs = nowMs

        if (magBaselineUt <= 1f) {
            magBaselineUt = magTotal
            magLongTermBaselineUt = magTotal
        } else {
            if (abs(magTotal - magBaselineUt) < 8f) {
                magBaselineUt = magBaselineUt * 0.995f + magTotal * 0.005f
            }
            magLongTermBaselineUt = magLongTermBaselineUt * 0.9992f + magTotal * 0.0008f
        }

        val recent = channelBuffers[SignalChannel.MAG_TOTAL]?.snapshot(64) ?: floatArrayOf(magTotal)
        val meanRecent = recent.average().toFloat()
        val stdRecent = sqrt(recent.map { (it - meanRecent) * (it - meanRecent) }.average()).toFloat()

        // Measure AC magnetic fluctuation ratio (non-DC spectral energy vs baseline)
        val acHumRatio = if (recent.size >= 32) {
            val spec = DspEngine.analyzeSpectrum(recent, getChannelRateHz(SignalChannel.MAG_TOTAL))
            (spec.dominantMagnitude / maxOf(magTotal, 1f)).coerceIn(0f, 1f)
        } else 0f

        val orient = _orientation.value
        val worldMag = CoordinateFrames.deviceToWorld(calibrated, orient.quaternion)
        val horiz = sqrt(worldMag.x * worldMag.x + worldMag.y * worldMag.y)
        val inc = CoordinateFrames.computeMagneticInclinationDeg(worldMag)

        val spanCoverage = if (magMin.x < magMax.x) {
            val sx = (magMax.x - magMin.x).coerceAtMost(90f)
            val sy = (magMax.y - magMin.y).coerceAtMost(90f)
            val sz = (magMax.z - magMin.z).coerceAtMost(90f)
            ((sx + sy + sz) / 270f).coerceIn(0f, 1f)
        } else if (magCalibrationApplied) 1f else 0f

        val calQuality = when {
            magCalibrationApplied -> "Calibrated (Hard/Soft-Iron)"
            latestMagAccuracy >= SensorManager.SENSOR_STATUS_ACCURACY_HIGH -> "High (System)"
            latestMagAccuracy == SensorManager.SENSOR_STATUS_ACCURACY_MEDIUM -> "Medium"
            latestMagAccuracy == SensorManager.SENSOR_STATUS_ACCURACY_LOW -> "Low — Calibration Needed"
            else -> "Unreliable — Figure-8 Recommended"
        }

        _magnetic.value = MagneticMetrics(
            bxUt = calibrated.x,
            byUt = calibrated.y,
            bzUt = calibrated.z,
            totalMagnitudeUt = magTotal,
            horizontalUt = horiz,
            verticalUt = worldMag.z,
            inclinationDeg = inc,
            declinationDeg = magDeclinationDeg,
            expectedEarthFieldUt = expectedEarthFieldUt,
            expectedInclinationDeg = expectedInclinationDeg,
            earthFieldResidualUt = expectedEarthFieldUt?.let { magTotal - it },
            acHumRatio = acHumRatio,
            spatialGradientUtPerSec = gradient,
            baselineUt = magLongTermBaselineUt,
            shortTermDeltaUt = magTotal - magBaselineUt,
            longTermDeltaUt = magTotal - magLongTermBaselineUt,
            orientationIndependentDeltaUt = magTotal - magLongTermBaselineUt,
            noiseStdUt = stdRecent,
            calibrationQuality = calQuality,
            calibrationCoverage = spanCoverage,
            hardIronOffsetUt = magHardIronOffset,
            systemIronBiasUt = hwMagIronBias,
            isCalibratedApplied = magCalibrationApplied,
            available = true
        )
    }

    private fun updateFusion(timestampNs: Long, wallMs: Long) {
        val calMag = latestMagRaw?.let {
            if (magCalibrationApplied) {
                CoordinateFrames.applyMagneticCalibration(it, magHardIronOffset, magSoftIronScale)
            } else it
        }
        val state = fusionEngine.update(
            timestampNs = timestampNs,
            wallTimeMs = wallMs,
            accelDevice = latestAccel,
            gyroDevice = latestGyro,
            magCalibratedUt = calMag,
            gravityDevice = latestGravity,
            linearAccelDevice = latestLinearAccel,
            rotationVector = latestRotationVector,
            rotationVectorAccuracy = latestRotationAccuracy,
            magCalibrationQuality = _magnetic.value.calibrationQuality,
            magneticDeclinationDeg = magDeclinationDeg,
            preferredAlgorithm = activeFusionAlgorithm
        )
        _orientation.value = state
    }

    private fun publishEnvironment() {
        val p = latestPressureHpa
        val alt = p?.let { SensorManager.getAltitude(SensorManager.PRESSURE_STANDARD_ATMOSPHERE, it) }
        var trendRate: Float? = null
        var trendLabel = "Insufficient history"
        var variometerMs: Float? = null
        synchronized(pressureHistory) {
            if (pressureHistory.size >= 4) {
                val first = pressureHistory.first()
                val last = pressureHistory.last()
                val dtHours = (last.first - first.first) / 3_600_000f
                if (dtHours > 0.002f) {
                    val rate = (last.second - first.second) / dtHours
                    trendRate = rate
                    trendLabel = when {
                        rate > 1.0f -> "Rising (+${"%.2f".format(rate)} hPa/h)"
                        rate < -1.0f -> "Falling (${"%.2f".format(rate)} hPa/h)"
                        else -> "Steady (${"%.2f".format(rate)} hPa/h)"
                    }
                }
                // Short-window variometer (vertical climb/sink velocity m/s from recent pressure altitude)
                val recentWindow = pressureHistory.takeLast(8)
                if (recentWindow.size >= 3) {
                    val dtSec = (recentWindow.last().first - recentWindow.first().first) / 1000f
                    if (dtSec in 0.5f..60f) {
                        val altStart = SensorManager.getAltitude(SensorManager.PRESSURE_STANDARD_ATMOSPHERE, recentWindow.first().second)
                        val altEnd = SensorManager.getAltitude(SensorManager.PRESSURE_STANDARD_ATMOSPHERE, recentWindow.last().second)
                        variometerMs = (altEnd - altStart) / dtSec
                    }
                }
            }
        }
        val luxSnap = channelBuffers[SignalChannel.LUX]?.snapshot(32) ?: FloatArray(0)
        val luxVar = if (luxSnap.size >= 2) {
            val mean = luxSnap.average().toFloat()
            luxSnap.map { (it - mean) * (it - mean) }.average().toFloat()
        } else 0f
        val luxFlickerPct = if (luxSnap.size >= 4) {
            val minL = luxSnap.minOrNull() ?: 0f
            val maxL = luxSnap.maxOrNull() ?: 0f
            val sumL = maxL + minL
            if (sumL > 1f) ((maxL - minL) / sumL * 100f).coerceIn(0f, 100f) else 0f
        } else 0f

        // ISA Air Density kg/m^3 = P(Pa) / (R_specific * T_kelvin)
        val tempKelvin = (latestAmbientTempC ?: 15f) + 273.15f
        val airDensity = p?.let { (it * 100f) / (287.058f * tempKelvin) }

        // Magnus-Tetens Dew Point when both ambient temperature & relative humidity are measured
        val dewPoint = if (latestAmbientTempC != null && latestHumidityPct != null && latestHumidityPct!! > 0.5f) {
            val t = latestAmbientTempC!!
            val rh = latestHumidityPct!!.coerceIn(1f, 100f)
            val a = 17.625f
            val b = 243.04f
            val alpha = ln(rh / 100f) + (a * t) / (b + t)
            (b * alpha) / (a - alpha)
        } else null

        _environment.value = _environment.value.copy(
            pressureHpa = p,
            pressureTrendHpaPerHour = trendRate,
            pressureTrendLabel = trendLabel,
            barometricAltitudeM = alt,
            variometerMs = variometerMs,
            isaAirDensityKgM3 = airDensity,
            illuminanceLux = latestLux,
            luxVariance = luxVar,
            luxFlickerModulationPct = luxFlickerPct,
            proximityCm = latestProximityCm,
            relativeHumidityPct = latestHumidityPct,
            ambientTempC = latestAmbientTempC,
            dewPointC = dewPoint
        )
    }

    fun updateDeviceThermalOverlay(batteryTempC: Float, thermalLabel: String) {
        _environment.value = _environment.value.copy(
            batteryTempC = batteryTempC,
            thermalStatusLabel = thermalLabel
        )
    }

    fun updateExternalWeather(summary: String?, externalPressureHpa: Float?, timestampMs: Long?) {
        _environment.value = _environment.value.copy(
            externalWeatherSummary = summary,
            externalPressureHpa = externalPressureHpa,
            externalTimestampMs = timestampMs
        )
    }

    private fun sensorKey(sensor: Sensor): String = "${sensor.type}:${sensor.name}:${sensor.vendor}"

    private fun accuracyLabel(accuracy: Int): String = when (accuracy) {
        SensorManager.SENSOR_STATUS_ACCURACY_HIGH -> "High"
        SensorManager.SENSOR_STATUS_ACCURACY_MEDIUM -> "Medium"
        SensorManager.SENSOR_STATUS_ACCURACY_LOW -> "Low"
        SensorManager.SENSOR_STATUS_UNRELIABLE -> "Unreliable"
        else -> "No Contact"
    }

    private fun resolveReportingMode(mode: Int): String = when (mode) {
        Sensor.REPORTING_MODE_CONTINUOUS -> "Continuous"
        Sensor.REPORTING_MODE_ON_CHANGE -> "On-Change"
        Sensor.REPORTING_MODE_ONE_SHOT -> "One-Shot"
        Sensor.REPORTING_MODE_SPECIAL_TRIGGER -> "Special Trigger"
        else -> "Unknown ($mode)"
    }

    private fun resolveTypeName(sensor: Sensor): String = when (sensor.type) {
        Sensor.TYPE_ACCELEROMETER -> "Accelerometer"
        Sensor.TYPE_MAGNETIC_FIELD -> "Magnetometer"
        Sensor.TYPE_GYROSCOPE -> "Gyroscope"
        Sensor.TYPE_LIGHT -> "Ambient Light"
        Sensor.TYPE_PRESSURE -> "Barometer"
        Sensor.TYPE_PROXIMITY -> "Proximity"
        Sensor.TYPE_GRAVITY -> "Gravity"
        Sensor.TYPE_LINEAR_ACCELERATION -> "Linear Acceleration"
        Sensor.TYPE_ROTATION_VECTOR -> "Rotation Vector"
        Sensor.TYPE_RELATIVE_HUMIDITY -> "Relative Humidity"
        Sensor.TYPE_AMBIENT_TEMPERATURE -> "Ambient Temperature"
        Sensor.TYPE_MAGNETIC_FIELD_UNCALIBRATED -> "Uncalibrated Magnetometer"
        Sensor.TYPE_GAME_ROTATION_VECTOR -> "Game Rotation Vector"
        Sensor.TYPE_GYROSCOPE_UNCALIBRATED -> "Uncalibrated Gyroscope"
        Sensor.TYPE_SIGNIFICANT_MOTION -> "Significant Motion"
        Sensor.TYPE_STEP_DETECTOR -> "Step Detector"
        Sensor.TYPE_STEP_COUNTER -> "Step Counter"
        Sensor.TYPE_GEOMAGNETIC_ROTATION_VECTOR -> "Geomagnetic Rotation Vector"
        Sensor.TYPE_ACCELEROMETER_UNCALIBRATED -> "Uncalibrated Accelerometer"
        Sensor.TYPE_HINGE_ANGLE -> "Hinge Angle"
        22 -> "Tilt Detector"
        29 -> "Stationary Detect"
        30 -> "Motion Detect"
        else -> if (sensor.type >= Sensor.TYPE_DEVICE_PRIVATE_BASE) {
            "Vendor (${sensor.stringType.substringAfterLast('.')})"
        } else {
            sensor.stringType.substringAfterLast('.').ifBlank { "Type ${sensor.type}" }
        }
    }

    private fun resolveCategory(type: Int): SensorCategory = when (type) {
        Sensor.TYPE_ACCELEROMETER, Sensor.TYPE_ACCELEROMETER_UNCALIBRATED,
        Sensor.TYPE_GYROSCOPE, Sensor.TYPE_GYROSCOPE_UNCALIBRATED,
        Sensor.TYPE_GRAVITY, Sensor.TYPE_LINEAR_ACCELERATION,
        Sensor.TYPE_ROTATION_VECTOR, Sensor.TYPE_GAME_ROTATION_VECTOR,
        Sensor.TYPE_GEOMAGNETIC_ROTATION_VECTOR, Sensor.TYPE_SIGNIFICANT_MOTION,
        Sensor.TYPE_STEP_DETECTOR, Sensor.TYPE_STEP_COUNTER,
        Sensor.TYPE_HINGE_ANGLE, 22, 29, 30 -> SensorCategory.MOTION
        Sensor.TYPE_MAGNETIC_FIELD, Sensor.TYPE_MAGNETIC_FIELD_UNCALIBRATED -> SensorCategory.MAGNETIC
        Sensor.TYPE_LIGHT, Sensor.TYPE_PRESSURE, Sensor.TYPE_PROXIMITY,
        Sensor.TYPE_RELATIVE_HUMIDITY, Sensor.TYPE_AMBIENT_TEMPERATURE -> SensorCategory.ENVIRONMENTAL
        else -> SensorCategory.OTHER
    }

    private fun resolveUnit(type: Int): String = when (type) {
        Sensor.TYPE_ACCELEROMETER, Sensor.TYPE_ACCELEROMETER_UNCALIBRATED,
        Sensor.TYPE_GRAVITY, Sensor.TYPE_LINEAR_ACCELERATION -> "m/s²"
        Sensor.TYPE_GYROSCOPE, Sensor.TYPE_GYROSCOPE_UNCALIBRATED -> "rad/s"
        Sensor.TYPE_MAGNETIC_FIELD, Sensor.TYPE_MAGNETIC_FIELD_UNCALIBRATED -> "µT"
        Sensor.TYPE_LIGHT -> "lx"
        Sensor.TYPE_PRESSURE -> "hPa"
        Sensor.TYPE_PROXIMITY -> "cm"
        Sensor.TYPE_RELATIVE_HUMIDITY -> "%"
        Sensor.TYPE_AMBIENT_TEMPERATURE -> "°C"
        Sensor.TYPE_STEP_COUNTER, Sensor.TYPE_STEP_DETECTOR -> "steps"
        Sensor.TYPE_ROTATION_VECTOR, Sensor.TYPE_GAME_ROTATION_VECTOR,
        Sensor.TYPE_GEOMAGNETIC_ROTATION_VECTOR -> "quat"
        Sensor.TYPE_HINGE_ANGLE -> "deg"
        else -> "units"
    }
}

data class DeviceCapabilityReport(
    val totalSensors: Int,
    val hasAccelerometer: Boolean,
    val hasGyroscope: Boolean,
    val hasMagnetometer: Boolean,
    val hasBarometer: Boolean,
    val hasLight: Boolean,
    val hasProximity: Boolean,
    val hasHumidity: Boolean,
    val hasAmbientTemp: Boolean,
    val hasRotationVector: Boolean,
    val hasStepCounter: Boolean,
    val hasMicrophone: Boolean = false,
    val microphoneCount: Int = 0
)
