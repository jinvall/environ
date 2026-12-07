package com.example.core.sensor

import android.Manifest
import android.annotation.SuppressLint
import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.hardware.GeomagneticField
import android.location.GnssStatus
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import android.os.BatteryManager
import android.os.Build
import android.os.Looper
import android.os.PowerManager
import android.telephony.TelephonyManager
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.core.content.ContextCompat
import com.example.core.dsp.DspEngine
import com.example.core.dsp.SpectrumResult
import com.example.core.dsp.WindowType
import com.example.core.model.AudioMetrics
import com.example.core.model.OctaveBandLevel
import com.example.core.model.OpticalMetrics
import com.example.core.model.PositionMetrics
import com.example.core.model.TelemetryMetrics
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.sqrt

/**
 * GNSS & Network Positioning manager using native Android LocationManager + GnssStatus.
 */
class LocationPositioningManager(private val context: Context) {
    private val locationManager = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager

    private val _position = MutableStateFlow(PositionMetrics())
    val position: StateFlow<PositionMetrics> = _position.asStateFlow()

    private var active = false
    private var gnssCallback: GnssStatus.Callback? = null

    private val locationListener = LocationListener { loc ->
        updateFromLocation(loc)
    }

    fun hasLocationPermission(): Boolean {
        val fine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        return fine || coarse
    }

    @SuppressLint("MissingPermission")
    fun start() {
        val permitted = hasLocationPermission()
        _position.value = _position.value.copy(hasPermission = permitted)
        if (!permitted || active) return

        runCatching {
            if (locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
                locationManager.requestLocationUpdates(LocationManager.GPS_PROVIDER, 2000L, 1f, locationListener, Looper.getMainLooper())
            }
            if (locationManager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) {
                locationManager.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, 4000L, 5f, locationListener, Looper.getMainLooper())
            }
            val lastGps = locationManager.getLastKnownLocation(LocationManager.GPS_PROVIDER)
            val lastNet = locationManager.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
            (lastGps ?: lastNet)?.let { updateFromLocation(it) }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                val cb = object : GnssStatus.Callback() {
                    override fun onSatelliteStatusChanged(status: GnssStatus) {
                        var used = 0
                        var cn0Sum = 0f
                        var minCn0 = Float.MAX_VALUE
                        var maxCn0 = 0f
                        val constellations = mutableMapOf<String, Int>()
                        val count = status.satelliteCount
                        for (i in 0 until count) {
                            if (status.usedInFix(i)) used++
                            val cn0 = status.getCn0DbHz(i)
                            cn0Sum += cn0
                            if (cn0 > 0f && cn0 < minCn0) minCn0 = cn0
                            if (cn0 > maxCn0) maxCn0 = cn0
                            val cName = when (status.getConstellationType(i)) {
                                GnssStatus.CONSTELLATION_GPS -> "GPS"
                                GnssStatus.CONSTELLATION_GLONASS -> "GLONASS"
                                GnssStatus.CONSTELLATION_GALILEO -> "Galileo"
                                GnssStatus.CONSTELLATION_BEIDOU -> "BeiDou"
                                GnssStatus.CONSTELLATION_QZSS -> "QZSS"
                                GnssStatus.CONSTELLATION_SBAS -> "SBAS"
                                GnssStatus.CONSTELLATION_IRNSS -> "NavIC"
                                else -> "Other"
                            }
                            constellations[cName] = (constellations[cName] ?: 0) + 1
                        }
                        val meanCn0 = if (count > 0) cn0Sum / count else 0f
                        _position.value = _position.value.copy(
                            visibleSatellites = count,
                            usedSatellites = used,
                            meanCn0DbHz = meanCn0,
                            maxCn0DbHz = maxCn0,
                            minCn0DbHz = if (minCn0 == Float.MAX_VALUE) 0f else minCn0,
                            constellationCounts = constellations
                        )
                    }
                }
                gnssCallback = cb
                locationManager.registerGnssStatusCallback(cb, android.os.Handler(Looper.getMainLooper()))
            }
            active = true
            _position.value = _position.value.copy(isEnabled = true)
        }
    }

    fun stop() {
        if (!active) return
        runCatching { locationManager.removeUpdates(locationListener) }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            gnssCallback?.let { runCatching { locationManager.unregisterGnssStatusCallback(it) } }
        }
        active = false
        _position.value = _position.value.copy(isEnabled = false)
    }

    private fun updateFromLocation(loc: Location) {
        val src = when (loc.provider) {
            LocationManager.GPS_PROVIDER -> "GNSS/GPS Derived"
            LocationManager.NETWORK_PROVIDER -> "Network-Assisted"
            else -> loc.provider ?: "System Location"
        }
        val vertAcc = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && loc.hasVerticalAccuracy()) {
            loc.verticalAccuracyMeters
        } else null

        val geomag = GeomagneticField(
            loc.latitude.toFloat(),
            loc.longitude.toFloat(),
            loc.altitude.toFloat(),
            loc.time
        )
        val conf = when {
            loc.hasAccuracy() && loc.accuracy <= 10f -> "High (±${"%.1f".format(loc.accuracy)} m)"
            loc.hasAccuracy() && loc.accuracy <= 35f -> "Moderate (±${"%.1f".format(loc.accuracy)} m)"
            loc.hasAccuracy() -> "Low (±${"%.0f".format(loc.accuracy)} m)"
            else -> "Unknown"
        }
        _position.value = _position.value.copy(
            hasPermission = true,
            sourceType = src,
            latitude = loc.latitude,
            longitude = loc.longitude,
            altitudeM = if (loc.hasAltitude()) loc.altitude else null,
            speedMs = if (loc.hasSpeed()) loc.speed else null,
            bearingDeg = if (loc.hasBearing()) loc.bearing else null,
            horizontalAccuracyM = if (loc.hasAccuracy()) loc.accuracy else null,
            verticalAccuracyM = vertAcc,
            confidenceLabel = conf,
            lastFixMs = loc.time
        )
        // fieldStrength in GeomagneticField is nanotesla -> convert to microtesla (/ 1000f)
        onGeomagneticReferenceUpdated?.invoke(geomag.declination, geomag.fieldStrength / 1000f, geomag.inclination)
    }

    var onGeomagneticReferenceUpdated: ((declinationDeg: Float, fieldStrengthUt: Float, inclinationDeg: Float) -> Unit)? = null
}

/**
 * Monitors battery, thermal status, memory pressure, and network/radio metadata.
 */
class DeviceTelemetryMonitor(private val context: Context) {
    private val _telemetry = MutableStateFlow(TelemetryMetrics())
    val telemetry: StateFlow<TelemetryMetrics> = _telemetry.asStateFlow()

    private var job: Job? = null

    fun start(scope: CoroutineScope) {
        if (job?.isActive == true) return
        job = scope.launch(Dispatchers.IO) {
            while (isActive) {
                sampleOnce()
                delay(2500L)
            }
        }
    }

    fun stop() {
        job?.cancel()
        job = null
    }

    @Suppress("DEPRECATION")
    fun sampleOnce() {
        val batteryIntent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = batteryIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val pct = if (level >= 0 && scale > 0) (level * 100) / scale else -1
        val voltage = batteryIntent?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0) ?: 0
        val tempTenths = batteryIntent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0
        val status = batteryIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL

        val bm = context.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
        val currentUa = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW)

        val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        val thermalCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) pm.currentThermalStatus else 0
        val thermalLabel = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            when (thermalCode) {
                PowerManager.THERMAL_STATUS_NONE -> "Nominal"
                PowerManager.THERMAL_STATUS_LIGHT -> "Light Throttling"
                PowerManager.THERMAL_STATUS_MODERATE -> "Moderate Thermal Load"
                PowerManager.THERMAL_STATUS_SEVERE -> "Severe Thermal Load"
                PowerManager.THERMAL_STATUS_CRITICAL -> "Critical Thermal"
                PowerManager.THERMAL_STATUS_EMERGENCY -> "Emergency"
                else -> "Code $thermalCode"
            }
        } else "API < 29"

        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        am.getMemoryInfo(memInfo)
        val totalMb = memInfo.totalMem / (1024L * 1024L)
        val availMb = memInfo.availMem / (1024L * 1024L)

        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val caps = cm.getNetworkCapabilities(cm.activeNetwork)
        val netTransport = when {
            caps == null -> "Offline"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Cellular"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
            else -> "Other Network"
        }

        val wm = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
        val wifiInfo = runCatching { wm.connectionInfo }.getOrNull()
        val rssi = wifiInfo?.rssi?.takeIf { it in -120..-1 }
        val linkSpeed = wifiInfo?.linkSpeed?.takeIf { it > 0 }
        val freq = wifiInfo?.frequency?.takeIf { it > 0 }

        val tm = context.getSystemService(Context.TELEPHONY_SERVICE) as TelephonyManager
        val cellLevel = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            runCatching { tm.signalStrength?.level }.getOrNull()
        } else null

        val cpuZones = readCpuThermalZones()

        _telemetry.value = TelemetryMetrics(
            batteryPct = pct,
            batteryVoltageMv = voltage,
            batteryCurrentUa = currentUa,
            batteryTempC = tempTenths / 10f,
            isCharging = isCharging,
            thermalStatusCode = thermalCode,
            thermalStatusLabel = thermalLabel,
            memoryUsedMb = (totalMb - availMb).coerceAtLeast(0L),
            memoryTotalMb = totalMb,
            memoryLow = memInfo.lowMemory,
            networkTransport = netTransport,
            wifiRssiDbm = rssi,
            wifiLinkSpeedMbps = linkSpeed,
            wifiFreqMhz = freq,
            cellularSignalLevel = cellLevel,
            cpuThermalZonesC = cpuZones
        )
    }

    private fun readCpuThermalZones(): List<Pair<String, Float>> {
        val list = mutableListOf<Pair<String, Float>>()
        for (i in 0..8) {
            runCatching {
                val typeFile = File("/sys/class/thermal/thermal_zone$i/type")
                val tempFile = File("/sys/class/thermal/thermal_zone$i/temp")
                if (typeFile.exists() && tempFile.exists()) {
                    val label = typeFile.readText().trim()
                    val raw = tempFile.readText().trim().toFloatOrNull() ?: return@runCatching
                    val c = if (raw > 1000f) raw / 1000f else raw
                    if (c in -10f..125f) {
                        list.add(label to c)
                    }
                }
            }
        }
        return list.take(4)
    }
}

/**
 * Live Microphone AudioRecord engine with FFT spectrum, spectrogram slices,
 * transient/periodicity detection, and WAV recording/playback.
 */
class AudioCaptureEngine(private val context: Context) {
    private val _audio = MutableStateFlow(AudioMetrics())
    val audio: StateFlow<AudioMetrics> = _audio.asStateFlow()

    private val _audioSpectrum = MutableStateFlow<SpectrumResult?>(null)
    val audioSpectrum: StateFlow<SpectrumResult?> = _audioSpectrum.asStateFlow()

    private val _spectrogramHistory = MutableStateFlow<List<FloatArray>>(emptyList())
    val spectrogramHistory: StateFlow<List<FloatArray>> = _spectrogramHistory.asStateFlow()

    var onAudioFrame: ((AudioMetrics, FloatArray) -> Unit)? = null

    private var captureJob: Job? = null
    private var playbackJob: Job? = null
    private var audioRecord: AudioRecord? = null

    @Volatile private var wavOutStream: BufferedOutputStream? = null
    @Volatile private var wavFile: File? = null
    @Volatile private var wavBytesWritten: Int = 0
    @Volatile private var wavStartTimeMs: Long = 0L
    @Volatile private var activeSampleRate = 44100

    private var prevRms = 0f

    init {
        refreshHardwareMicSummary()
    }

    fun refreshHardwareMicSummary() {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        val perm = hasRecordPermission()
        var count = 0
        var summary = "No microphone reported"
        if (am != null) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val mics = runCatching { am.microphones }.getOrNull().orEmpty()
                if (mics.isNotEmpty()) {
                    count = mics.size
                    summary = "$count hardware mic(s): ${mics.first().description.ifBlank { "Internal Array" }}"
                }
            }
            if (count == 0) {
                val inputs = runCatching { am.getDevices(AudioManager.GET_DEVICES_INPUTS) }.getOrNull().orEmpty()
                    .filter { it.type == AudioDeviceInfo.TYPE_BUILTIN_MIC || it.type == AudioDeviceInfo.TYPE_USB_DEVICE }
                if (inputs.isNotEmpty()) {
                    count = inputs.size
                    summary = "$count input audio device(s): ${inputs.first().productName}"
                }
            }
        }
        if (count == 0 && context.packageManager.hasSystemFeature(PackageManager.FEATURE_MICROPHONE)) {
            count = 1
            summary = "1 Primary System Microphone"
        }
        _audio.value = _audio.value.copy(
            hasPermission = perm,
            hardwareMicCount = count,
            hardwareMicSummary = summary
        )
    }

    fun hasRecordPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission")
    fun startCapture(scope: CoroutineScope, sampleRateHz: Int = 44100, windowType: WindowType = WindowType.HANN) {
        val permitted = hasRecordPermission()
        _audio.value = _audio.value.copy(hasPermission = permitted)
        if (!permitted || captureJob?.isActive == true) return

        activeSampleRate = sampleRateHz
        val minBuf = AudioRecord.getMinBufferSize(
            sampleRateHz,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(4096)

        val record = runCatching {
            AudioRecord(
                MediaRecorder.AudioSource.MIC,
                sampleRateHz,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                minBuf * 2
            )
        }.getOrNull() ?: return

        if (record.state != AudioRecord.STATE_INITIALIZED) {
            record.release()
            return
        }

        audioRecord = record
        record.startRecording()
        _audio.value = _audio.value.copy(
            hasPermission = true,
            isCapturing = true,
            sampleRateHz = sampleRateHz
        )

        captureJob = scope.launch(Dispatchers.IO) {
            val shortBuf = ShortArray(2048)
            val byteBuf = ByteArray(shortBuf.size * 2)
            val specList = ArrayDeque<FloatArray>(48)

            while (isActive) {
                val read = record.read(shortBuf, 0, shortBuf.size)
                if (read > 0) {
                    // Write to WAV if active
                    wavOutStream?.let { out ->
                        var idx = 0
                        for (i in 0 until read) {
                            val s = shortBuf[i].toInt()
                            byteBuf[idx++] = (s and 0xFF).toByte()
                            byteBuf[idx++] = ((s shr 8) and 0xFF).toByte()
                        }
                        out.write(byteBuf, 0, read * 2)
                        wavBytesWritten += read * 2
                    }

                    val floats = FloatArray(read) { shortBuf[it] / 32768f }
                    var sumSq = 0.0
                    var peak = 0f
                    var zeroCrossings = 0
                    for (i in 0 until read) {
                        val v = floats[i]
                        sumSq += v * v
                        val av = abs(v)
                        if (av > peak) peak = av
                        if (i > 0 && ((floats[i - 1] >= 0f && v < 0f) || (floats[i - 1] < 0f && v >= 0f))) {
                            zeroCrossings++
                        }
                    }
                    val rms = sqrt(sumSq / read).toFloat()
                    val dbFs = (20.0 * log10(max(rms.toDouble(), 1e-5))).toFloat()
                    val crestDb = (20.0 * log10(max(peak.toDouble() / max(rms.toDouble(), 1e-6), 1.0))).toFloat()
                    val zcrHz = (zeroCrossings * sampleRateHz) / (2f * read)

                    val transient = rms > max(0.03f, prevRms * 2.8f)
                    prevRms = prevRms * 0.8f + rms * 0.2f

                    val spec = DspEngine.analyzeSpectrum(floats, sampleRateHz.toFloat(), windowType)
                    _audioSpectrum.value = spec

                    val desc = DspEngine.analyzeAcousticDescriptors(spec)
                    val dba = (dbFs + desc.aWeightedDeltaDb).coerceIn(-105f, 10f)
                    val dbc = (dbFs + desc.cWeightedDeltaDb).coerceIn(-105f, 10f)
                    val octaves = desc.octaveBands.map { (fc, db) ->
                        val lbl = if (fc >= 1000f) "${(fc / 1000f).toInt()}k" else "${fc.toInt()}"
                        OctaveBandLevel(fc, lbl, db)
                    }

                    // Downsample spectrum into 64 bins for waterfall display
                    val bins = 64
                    val step = max(1, spec.psdDb.size / bins)
                    val slice = FloatArray(bins) { b ->
                        val start = b * step
                        val end = minOf(spec.psdDb.size, start + step)
                        var maxDb = -90f
                        for (k in start until end) {
                            if (spec.psdDb[k] > maxDb) maxDb = spec.psdDb[k]
                        }
                        maxDb
                    }
                    if (specList.size >= 40) specList.removeFirst()
                    specList.addLast(slice)
                    _spectrogramHistory.value = specList.toList()

                    val tonalRatio = if (spec.rms > 1e-4f) spec.dominantMagnitude / spec.rms else 0f
                    val periodic = tonalRatio > 0.35f && spec.dominantFrequencyHz > 20f
                    val classification = when {
                        transient -> "Sudden Acoustic Transient (Crest ${"%.1f".format(crestDb)} dB)"
                        periodic && spec.dominantFrequencyHz < 120f -> "Low-Frequency Rumble / Hum"
                        periodic && spec.harmonics.isNotEmpty() -> "Periodic Tonal + Harmonics (THD ${"%.1f".format(desc.thdPercent)}%)"
                        periodic -> "Continuous Narrowband Tone"
                        rms > 0.02f && desc.spectralFlatness > 0.55f -> "Broadband White/Pink Noise"
                        rms > 0.02f -> "Broadband Acoustic Field"
                        else -> "Quiet Ambient Floor"
                    }

                    // Downsample waveform to 96 points for UI
                    val waveStep = max(1, floats.size / 96)
                    val wave = List(minOf(96, floats.size)) { i -> floats[i * waveStep] }

                    val updated = _audio.value.copy(
                        rmsAmplitude = rms,
                        peakAmplitude = peak,
                        relativeDbFs = dbFs,
                        weightedDbaApprox = dba,
                        weightedDbcApprox = dbc,
                        crestFactorDb = crestDb,
                        zeroCrossingRateHz = zcrHz,
                        spectralFlatness = desc.spectralFlatness,
                        spectralRollOffHz = desc.spectralRollOffHz,
                        thdPercent = desc.thdPercent,
                        dominantFrequencyHz = spec.dominantFrequencyHz,
                        harmonicCount = spec.harmonics.size,
                        transientDetected = transient,
                        periodicDetected = periodic,
                        classification = classification,
                        octaveBands = octaves,
                        waveform = wave
                    )
                    _audio.value = updated
                    onAudioFrame?.invoke(updated, floats)
                }
            }
        }
    }

    fun stopCapture() {
        stopWavRecording()
        captureJob?.cancel()
        captureJob = null
        runCatching {
            audioRecord?.stop()
            audioRecord?.release()
        }
        audioRecord = null
        val stopped = _audio.value.copy(isCapturing = false, classification = "Idle")
        _audio.value = stopped
        onAudioFrame?.invoke(stopped, FloatArray(0))
    }

    fun startWavRecording(sessionId: Long?): File? {
        if (!_audio.value.isCapturing || wavOutStream != null) return null
        val dir = File(context.filesDir, "audio").apply { mkdirs() }
        val file = File(dir, "environ_audio_${System.currentTimeMillis()}.wav")
        val out = BufferedOutputStream(FileOutputStream(file))
        // Placeholder 44-byte WAV header
        out.write(ByteArray(44))
        wavFile = file
        wavOutStream = out
        wavBytesWritten = 0
        wavStartTimeMs = System.currentTimeMillis()
        _audio.value = _audio.value.copy(isRecordingWav = true, activeRecordingPath = file.absolutePath)
        return file
    }

    fun stopWavRecording(): Triple<File, Long, Int>? {
        val out = wavOutStream ?: return null
        val file = wavFile ?: return null
        wavOutStream = null
        wavFile = null
        runCatching {
            out.flush()
            out.close()
            writeWavHeader(file, activeSampleRate, wavBytesWritten)
        }
        val duration = System.currentTimeMillis() - wavStartTimeMs
        _audio.value = _audio.value.copy(isRecordingWav = false, activeRecordingPath = null)
        return Triple(file, duration, activeSampleRate)
    }

    fun playWavFile(scope: CoroutineScope, filePath: String) {
        playbackJob?.cancel()
        playbackJob = scope.launch(Dispatchers.IO) {
            val file = File(filePath)
            if (!file.exists()) return@launch
            val bytes = file.readBytes()
            if (bytes.size <= 44) return@launch
            val sampleRate = ByteBuffer.wrap(bytes, 24, 4).order(ByteOrder.LITTLE_ENDIAN).int.coerceIn(8000, 48000)
            val minBuf = AudioTrack.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(4096)
            val track = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(sampleRate)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setBufferSizeInBytes(minBuf)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()
            track.play()
            var offset = 44
            while (isActive && offset < bytes.size) {
                val len = minOf(4096, bytes.size - offset)
                track.write(bytes, offset, len)
                offset += len
            }
            runCatching {
                track.stop()
                track.release()
            }
        }
    }

    private fun writeWavHeader(file: File, sampleRate: Int, pcmByteCount: Int) {
        val raf = RandomAccessFile(file, "rw")
        raf.seek(0)
        val totalDataLen = pcmByteCount + 36
        val byteRate = sampleRate * 2
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
        header.put("RIFF".toByteArray())
        header.putInt(totalDataLen)
        header.put("WAVE".toByteArray())
        header.put("fmt ".toByteArray())
        header.putInt(16) // PCM chunk size
        header.putShort(1) // PCM format
        header.putShort(1) // Mono
        header.putInt(sampleRate)
        header.putInt(byteRate)
        header.putShort(2) // Block align
        header.putShort(16) // Bits per sample
        header.put("data".toByteArray())
        header.putInt(pcmByteCount)
        raf.write(header.array())
        raf.close()
    }
}

/**
 * Optional CameraX optical luminance, RGB color-temperature (McCamy CCT),
 * frame-interval, and coarse optical motion analyzer.
 */
class OpticalCameraAnalyzer(private val context: Context) : ImageAnalysis.Analyzer {
    private val _optical = MutableStateFlow(OpticalMetrics())
    val optical: StateFlow<OpticalMetrics> = _optical.asStateFlow()

    private val lumaHistory = ArrayDeque<Float>(64)
    private var lastFrameNs = 0L
    private var prevLuma = 0f

    fun hasCameraPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED

    fun setActive(active: Boolean) {
        _optical.value = _optical.value.copy(
            hasPermission = hasCameraPermission(),
            isActive = active
        )
    }

    override fun analyze(image: ImageProxy) {
        val nowNs = image.imageInfo.timestamp
        val dtMs = if (lastFrameNs > 0L && nowNs > lastFrameNs) {
            (nowNs - lastFrameNs) / 1_000_000f
        } else 33.3f
        lastFrameNs = nowNs

        val planes = image.planes
        if (planes.isNotEmpty()) {
            val yPlane = planes[0].buffer
            val uPlane = if (planes.size > 1) planes[1].buffer else null
            val vPlane = if (planes.size > 2) planes[2].buffer else null

            val yRemaining = yPlane.remaining()
            val stride = max(1, yRemaining / 256)
            var ySum = 0.0
            var count = 0
            for (i in 0 until yRemaining step stride) {
                ySum += (yPlane.get(i).toInt() and 0xFF)
                count++
            }
            val meanY = if (count > 0) (ySum / count).toFloat() else 0f

            // Estimate approximate RGB & CCT from subsampled YUV420
            var rSum = 0.0; var gSum = 0.0; var bSum = 0.0
            if (uPlane != null && vPlane != null && uPlane.remaining() > 0 && vPlane.remaining() > 0) {
                val uvCount = minOf(64, minOf(uPlane.remaining(), vPlane.remaining()))
                val uvStep = max(1, minOf(uPlane.remaining(), vPlane.remaining()) / uvCount)
                var uvSamples = 0
                for (i in 0 until minOf(uPlane.remaining(), vPlane.remaining()) step uvStep) {
                    val u = (uPlane.get(i).toInt() and 0xFF) - 128f
                    val v = (vPlane.get(i).toInt() and 0xFF) - 128f
                    val r = (meanY + 1.402f * v).coerceIn(0f, 255f)
                    val g = (meanY - 0.344136f * u - 0.714136f * v).coerceIn(0f, 255f)
                    val b = (meanY + 1.772f * u).coerceIn(0f, 255f)
                    rSum += r; gSum += g; bSum += b
                    uvSamples++
                }
                if (uvSamples > 0) {
                    rSum /= uvSamples; gSum /= uvSamples; bSum /= uvSamples
                }
            } else {
                rSum = meanY.toDouble(); gSum = meanY.toDouble(); bSum = meanY.toDouble()
            }

            val totalRgb = (rSum + gSum + bSum).coerceAtLeast(1.0)
            val rRatio = (rSum / totalRgb).toFloat()
            val gRatio = (gSum / totalRgb).toFloat()
            val bRatio = (bSum / totalRgb).toFloat()
            val cct = estimateMcCamyCct(rSum.toFloat(), gSum.toFloat(), bSum.toFloat())

            val lumaDelta = abs(meanY - prevLuma)
            prevLuma = meanY
            if (lumaHistory.size >= 48) lumaHistory.removeFirst()
            lumaHistory.addLast(meanY)

            val fps = if (dtMs > 1f) 1000f / dtMs else 0f
            _optical.value = OpticalMetrics(
                hasPermission = true,
                isActive = true,
                meanLuma = meanY,
                lumaDelta = lumaDelta,
                estimatedCctKelvin = cct,
                redRatio = rRatio,
                greenRatio = gRatio,
                blueRatio = bRatio,
                frameIntervalMs = dtMs,
                effectiveFps = fps,
                motionScore = (lumaDelta / 255f).coerceIn(0f, 1f),
                flickerWarning = "Effective FPS ${"%.1f".format(fps)} Hz (Nyquist ${"%.1f".format(fps / 2f)} Hz). Auto-exposure & rolling shutter prevent exact 50/60/120 Hz flicker measurement.",
                frameHistoryLuma = lumaHistory.toList()
            )
        }
        image.close()
    }

    private fun estimateMcCamyCct(r: Float, g: Float, b: Float): Float? {
        if (r + g + b < 30f) return null
        val rn = r / 255f; val gn = g / 255f; val bn = b / 255f
        val X = 0.4124f * rn + 0.3576f * gn + 0.1805f * bn
        val Y = 0.2126f * rn + 0.7152f * gn + 0.0722f * bn
        val Z = 0.0193f * rn + 0.1192f * gn + 0.9505f * bn
        val sum = X + Y + Z
        if (sum < 1e-4f) return null
        val x = X / sum
        val y = Y / sum
        val n = (x - 0.3320f) / (0.1858f - y).let { if (abs(it) < 1e-4f) 1e-4f else it }
        val cct = 449f * n * n * n + 3525f * n * n + 6823.3f * n + 5520.33f
        return cct.takeIf { it in 1800f..15000f }
    }
}
