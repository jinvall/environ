package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.interpretation.ScientificInterpreter
import com.example.core.model.EvidenceCategory
import com.example.core.model.SensorCategory
import com.example.core.model.SensorStatus
import com.example.core.sensor.SignalChannel
import com.example.ui.EnvironViewModel
import com.example.ui.charts.ChartSeries
import com.example.ui.charts.CompassVectorDial
import com.example.ui.charts.FixedMetricRow
import com.example.ui.charts.InstrumentCard
import com.example.ui.charts.MultiChannelWaveformChart
import com.example.ui.charts.ScientificExplanationBlock
import com.example.ui.charts.SpectrumPlotChart
import com.example.ui.theme.AlertCoral
import com.example.ui.theme.AxisXColor
import com.example.ui.theme.AxisYColor
import com.example.ui.theme.AxisZColor
import com.example.ui.theme.MagneticAmber
import com.example.ui.theme.MonoReadoutLarge
import com.example.ui.theme.MonoReadoutMedium
import com.example.ui.theme.MonoReadoutSmall
import com.example.ui.theme.NominalGreen
import com.example.ui.theme.TelemetryCyan
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SensorInventoryScreen(vm: EnvironViewModel) {
    val context = LocalContext.current
    val sensors by vm.sensors.collectAsStateWithLifecycle()
    val disabledIds by vm.disabledSensorIds.collectAsStateWithLifecycle()
    val cap = remember(sensors) { vm.getCapabilityReport() }

    var hasMicPerm by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        )
    }
    val micPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasMicPerm = granted
        vm.sensorManager.discoverSensors()
        if (granted) vm.startAudioCapture()
    }

    var searchQuery by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf<SensorCategory?>(null) }
    var expandedId by remember { mutableStateOf<String?>(null) }

    val filtered = remember(sensors, searchQuery, selectedCategory) {
        sensors.filter { s ->
            (selectedCategory == null || s.category == selectedCategory) &&
                (searchQuery.isBlank() ||
                    s.name.contains(searchQuery, ignoreCase = true) ||
                    s.vendor.contains(searchQuery, ignoreCase = true) ||
                    s.typeName.contains(searchQuery, ignoreCase = true))
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("sensor_inventory_list"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            InstrumentCard(
                title = "Device Capability Report (${cap.totalSensors} Sensors)",
                evidence = EvidenceCategory.MEASURED,
                accentColor = TelemetryCyan
            ) {
                Text(
                    text = "Can Observe: " + listOfNotNull(
                        "Acceleration".takeIf { cap.hasAccelerometer },
                        "Angular Rate".takeIf { cap.hasGyroscope },
                        "Magnetic Flux".takeIf { cap.hasMagnetometer },
                        "Barometric Pressure".takeIf { cap.hasBarometer },
                        "Illuminance".takeIf { cap.hasLight },
                        "Proximity".takeIf { cap.hasProximity },
                        "Humidity".takeIf { cap.hasHumidity },
                        "Ambient Temp".takeIf { cap.hasAmbientTemp },
                        "Step Counter".takeIf { cap.hasStepCounter },
                        "Microphone (${cap.microphoneCount})".takeIf { cap.hasMicrophone }
                    ).joinToString(", ").ifBlank { "Limited inertial hardware" },
                    style = MaterialTheme.typography.bodySmall,
                    color = NominalGreen
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Unavailable Internally: " + listOfNotNull(
                        "Barometer".takeIf { !cap.hasBarometer },
                        "Ambient Humidity".takeIf { !cap.hasHumidity },
                        "Ambient Thermometer".takeIf { !cap.hasAmbientTemp },
                        "Magnetometer".takeIf { !cap.hasMagnetometer },
                        "Hardware Microphone".takeIf { !cap.hasMicrophone },
                        "RF Spectrum / Air Quality / Gas / Radiation (require external hardware)"
                    ).joinToString(", "),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted
                )
            }
        }

        item {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = "Search sensors") },
                placeholder = { Text("Search by sensor name, vendor, or type...") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("inventory_search_input")
            )
            Spacer(Modifier.height(8.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterChip(
                    selected = selectedCategory == null,
                    onClick = { selectedCategory = null },
                    label = { Text("All (${sensors.size})", maxLines = 1, softWrap = false) }
                )
                listOf(
                    SensorCategory.MOTION,
                    SensorCategory.MAGNETIC,
                    SensorCategory.ENVIRONMENTAL,
                    SensorCategory.AUDIO,
                    SensorCategory.OTHER
                ).forEach { cat ->
                    FilterChip(
                        selected = selectedCategory == cat,
                        onClick = { selectedCategory = if (selectedCategory == cat) null else cat },
                        label = { Text(cat.label, maxLines = 1, softWrap = false) }
                    )
                }
            }
        }

        items(filtered, key = { it.id }) { s ->
            val isExpanded = expandedId == s.id
            val isEnabled = s.id !in disabledIds
            InstrumentCard(
                title = s.name,
                evidence = EvidenceCategory.MEASURED,
                accentColor = when (s.status) {
                    SensorStatus.ACTIVE -> NominalGreen
                    SensorStatus.ERROR -> AlertCoral
                    else -> TextMuted
                },
                trailing = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Switch(
                            checked = isEnabled,
                            onCheckedChange = { vm.toggleSensorEnabled(s.id) }
                        )
                        IconButton(onClick = { expandedId = if (isExpanded) null else s.id }) {
                            Icon(
                                if (isExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                contentDescription = "Toggle sensor metadata"
                            )
                        }
                    }
                }
            ) {
                val isMicSensor = s.permissionRequired == Manifest.permission.RECORD_AUDIO
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 20.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${s.typeName} • ${s.status.label}",
                        style = MonoReadoutSmall,
                        color = TelemetryCyan,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 8.dp)
                    )
                    Text(
                        text = if (s.effectiveHz > 0.1f) "${"%.1f".format(s.effectiveHz)} Hz" else s.reportingMode,
                        style = MonoReadoutSmall,
                        color = TextSecondary,
                        maxLines = 1,
                        softWrap = false
                    )
                }
                Spacer(Modifier.height(4.dp))
                if (s.latestValues.isNotEmpty()) {
                    val valueSummary = if (s.category == SensorCategory.AUDIO && s.latestValues.size >= 3) {
                        "${"%.1f".format(s.latestValues[0])} dBFS • ${"%.0f".format(s.latestValues[1])} Hz • ${"%.1f".format(s.latestValues[2])} dBA*"
                    } else {
                        s.latestValues.joinToString(", ") { "%.3f".format(it) } + " ${s.unit}"
                    }
                    Text(
                        text = valueSummary,
                        style = MonoReadoutMedium,
                        color = TextPrimary,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.defaultMinSize(minHeight = 24.dp)
                    )
                } else if (isMicSensor && !hasMicPerm) {
                    Button(
                        onClick = { micPermLauncher.launch(Manifest.permission.RECORD_AUDIO) },
                        modifier = Modifier.testTag("inventory_grant_mic_button")
                    ) {
                        Text("Grant Mic Permission", maxLines = 1, softWrap = false)
                    }
                } else {
                    Text(
                        text = if (isMicSensor) "Mic Ready — toggle switch for PCM/dBFS" else "Awaiting event (${s.reportingMode})",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextMuted,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.defaultMinSize(minHeight = 24.dp)
                    )
                }

                if (s.healthIssues.isNotEmpty()) {
                    Text(
                        text = "Health: ${s.healthIssues.joinToString("; ")}",
                        style = MonoReadoutSmall,
                        color = MagneticAmber,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                AnimatedVisibility(visible = isExpanded) {
                    Column(modifier = Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        FixedMetricRow("Vendor / Version", "${s.vendor} (v${s.version})")
                        FixedMetricRow("Power Draw", "${s.powerMa} mA")
                        FixedMetricRow("Range / Resolution", "±${s.maxRange} ${s.unit} / ${s.resolution}")
                        FixedMetricRow("Max Rate / Calibration", "${"%.0f".format(s.maxSupportedHz)} Hz • ${s.calibrationStatus}")
                        FixedMetricRow("WakeUp / Dynamic", "${s.isWakeUp} / ${s.isDynamic}")
                        FixedMetricRow("Jitter / Dropped", "${"%.2f".format(s.jitterMs)} ms / ${s.droppedSamples}", valueColor = TextMuted)
                        if (s.historyPreview.size >= 2) {
                            Spacer(Modifier.height(4.dp))
                            MultiChannelWaveformChart(
                                series = listOf(ChartSeries("Magnitude", TelemetryCyan, s.historyPreview)),
                                unit = s.unit
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun MotionLabScreen(vm: EnvironViewModel) {
    val context = LocalContext.current
    val orientation by vm.orientation.collectAsStateWithLifecycle()
    val metrology by vm.metrology.collectAsStateWithLifecycle()
    val stepCount by vm.stepCount.collectAsStateWithLifecycle()
    val lastSigMotion by vm.lastSignificantMotionMs.collectAsStateWithLifecycle()
    val freqState by vm.frequencyState.collectAsStateWithLifecycle()
    val vibReport by vm.vibrationReport.collectAsStateWithLifecycle()
    val audio by vm.audio.collectAsStateWithLifecycle()

    var hasMicPerm by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        )
    }
    val micPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasMicPerm = granted
        vm.sensorManager.discoverSensors()
        if (granted) vm.startAudioCapture()
    }

    val accX = vm.sensorManager.getChannelSamples(SignalChannel.ACCEL_X, 96).toList()
    val accY = vm.sensorManager.getChannelSamples(SignalChannel.ACCEL_Y, 96).toList()
    val accZ = vm.sensorManager.getChannelSamples(SignalChannel.ACCEL_Z, 96).toList()
    val gyrX = vm.sensorManager.getChannelSamples(SignalChannel.GYRO_X, 96).toList()
    val gyrY = vm.sensorManager.getChannelSamples(SignalChannel.GYRO_Y, 96).toList()
    val gyrZ = vm.sensorManager.getChannelSamples(SignalChannel.GYRO_Z, 96).toList()

    val explanation = remember(orientation, freqState.spectrum) {
        ScientificInterpreter.explainOrientationAndMotion(orientation, freqState.spectrum)
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("motion_lab_screen"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            VibrationDiscriminationCard(
                report = vibReport,
                micCapturing = audio.isCapturing,
                hasMicPermission = hasMicPerm,
                onEnableMic = {
                    if (hasMicPerm) vm.startAudioCapture()
                    else micPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
                }
            )
        }
        item {
            InstrumentCard(
                title = "3-Axis Accelerometer Waveform",
                evidence = EvidenceCategory.MEASURED,
                accentColor = TelemetryCyan
            ) {
                MultiChannelWaveformChart(
                    series = listOf(
                        ChartSeries("X", AxisXColor, accX),
                        ChartSeries("Y", AxisYColor, accY),
                        ChartSeries("Z", AxisZColor, accZ)
                    ),
                    unit = "m/s²"
                )
            }
        }

        item {
            InstrumentCard(
                title = "3-Axis Gyroscope Angular Rate",
                evidence = EvidenceCategory.MEASURED,
                accentColor = NominalGreen
            ) {
                MultiChannelWaveformChart(
                    series = listOf(
                        ChartSeries("ωx", AxisXColor, gyrX),
                        ChartSeries("ωy", AxisYColor, gyrY),
                        ChartSeries("ωz", AxisZColor, gyrZ)
                    ),
                    unit = "rad/s"
                )
            }
        }

        item {
            InstrumentCard(
                title = "Motion Detectors & Kinematics",
                evidence = EvidenceCategory.MEASURED,
                accentColor = TelemetryCyan
            ) {
                FixedMetricRow(
                    label = "Linear Acceleration |a_lin|",
                    value = "${"%.3f".format(orientation.linearAccelDevice.magnitude())} m/s²",
                    valueColor = TextPrimary
                )
                FixedMetricRow(
                    label = "Gravity Vector |g|",
                    value = "${"%.3f".format(orientation.gravityDevice.magnitude())} m/s²",
                    valueColor = NominalGreen
                )
                FixedMetricRow(
                    label = "Step Counter",
                    value = stepCount?.toString() ?: "Unavailable",
                    valueColor = TextSecondary
                )
                FixedMetricRow(
                    label = "Step Cadence",
                    value = "${"%.0f".format(metrology.stepCadenceSpm)} spm",
                    valueColor = TextSecondary
                )
                FixedMetricRow(
                    label = "Significant Motion",
                    value = if (lastSigMotion != null) "Triggered" else "Idle",
                    valueColor = if (lastSigMotion != null) MagneticAmber else TextMuted
                )
            }
        }

        item {
            InstrumentCard(
                title = "Kinematics Metrology & ISO Vibration",
                evidence = EvidenceCategory.DERIVED,
                accentColor = MagneticAmber
            ) {
                FixedMetricRow("Jerk |da/dt|", "${"%.2f".format(metrology.jerkMagMs3)} m/s³", TextPrimary)
                FixedMetricRow("Peak |a_lin|", "${"%.2f".format(metrology.peakAccelMs2)} m/s²", TextPrimary)
                FixedMetricRow(
                    "ISO Vibration RMS",
                    "${"%.2f".format(metrology.vibrationVelocityMmS)} mm/s (${metrology.isoVibrationClass})",
                    MagneticAmber
                )
                FixedMetricRow("Tilt from Vertical", "${"%.1f".format(metrology.tiltFromVerticalDeg)}°", TelemetryCyan)
                FixedMetricRow("Gravity Deviation Δ|g|", "${"%+.3f".format(metrology.gravityDeviationMs2)} m/s²", TelemetryCyan)
                FixedMetricRow("Allan σ_A Accel", "${"%.4f".format(metrology.accelAllanDeviation)} m/s²", TextSecondary)
                FixedMetricRow("Allan σ_A Gyro", "${"%.5f".format(metrology.gyroAllanDeviation)} rad/s", TextSecondary)
                FixedMetricRow(
                    "Foldable Hinge Angle",
                    metrology.hingeAngleDeg?.let { "${"%.1f".format(it)}°" } ?: "Not present",
                    if (metrology.hingeAngleDeg != null) NominalGreen else TextMuted
                )
                FixedMetricRow(
                    "Factory Accel Bias",
                    metrology.hardwareAccelBiasMs2?.let { b ->
                        "(${"%.3f".format(b.x)}, ${"%.3f".format(b.y)}, ${"%.3f".format(b.z)})"
                    } ?: "Not exposed",
                    TextMuted
                )
                FixedMetricRow(
                    "Factory Gyro Drift",
                    metrology.hardwareGyroDriftRadS?.let { d ->
                        "(${"%.4f".format(d.x)}, ${"%.4f".format(d.y)}, ${"%.4f".format(d.z)})"
                    } ?: "Not exposed",
                    TextMuted
                )
            }
        }

        item {
            ScientificExplanationBlock(explanation)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MagneticLabScreen(vm: EnvironViewModel) {
    val mag by vm.magnetic.collectAsStateWithLifecycle()
    val metrology by vm.metrology.collectAsStateWithLifecycle()
    val orientation by vm.orientation.collectAsStateWithLifecycle()
    val isCalibrating by vm.isCalibratingMag.collectAsStateWithLifecycle()

    val bx = vm.sensorManager.getChannelSamples(SignalChannel.MAG_X, 96).toList()
    val by = vm.sensorManager.getChannelSamples(SignalChannel.MAG_Y, 96).toList()
    val bz = vm.sensorManager.getChannelSamples(SignalChannel.MAG_Z, 96).toList()
    val bTot = vm.sensorManager.getChannelSamples(SignalChannel.MAG_TOTAL, 96)

    val magSpectrum = remember(bTot) {
        if (bTot.size >= 32) {
            com.example.core.dsp.DspEngine.analyzeSpectrum(
                bTot,
                vm.sensorManager.getChannelRateHz(SignalChannel.MAG_TOTAL)
            )
        } else null
    }

    val explanation = remember(mag) { ScientificInterpreter.explainMagnetic(mag) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("magnetic_lab_screen"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            InstrumentCard(
                title = "Magnetic Flux Density (Bx, By, Bz, |B|)",
                evidence = if (mag.available) EvidenceCategory.MEASURED else EvidenceCategory.UNKNOWN,
                accentColor = MagneticAmber
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = if (mag.available) "${"%.2f".format(mag.totalMagnitudeUt)} µT" else "Unavailable",
                            style = MonoReadoutLarge,
                            color = MagneticAmber,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "Heading ${"%.0f".format(orientation.headingDeg)}° • Dip ${"%.1f".format(mag.inclinationDeg)}°",
                            style = MonoReadoutSmall,
                            color = TelemetryCyan,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "Δ|B| ${"%+.2f".format(mag.orientationIndependentDeltaUt)} µT • AC ${(mag.acHumRatio * 100f).toInt()}%",
                            style = MonoReadoutSmall,
                            color = TextSecondary,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    CompassVectorDial(
                        headingDeg = orientation.headingDeg,
                        inclinationDeg = mag.inclinationDeg,
                        magnitudeUt = mag.totalMagnitudeUt,
                        modifier = Modifier.size(104.dp)
                    )
                }
                Spacer(Modifier.height(8.dp))
                FixedMetricRow(
                    label = "Components (Bx, By, Bz)",
                    value = "${"%.1f".format(mag.bxUt)}, ${"%.1f".format(mag.byUt)}, ${"%.1f".format(mag.bzUt)} µT",
                    valueColor = TextPrimary
                )
                FixedMetricRow(
                    label = "Horizontal / Vertical",
                    value = "${"%.1f".format(mag.horizontalUt)} / ${"%.1f".format(mag.verticalUt)} µT",
                    valueColor = TextSecondary
                )
                FixedMetricRow(
                    label = "Baseline / Noise σ",
                    value = "${"%.2f".format(mag.baselineUt)} µT / ${"%.2f".format(mag.noiseStdUt)}",
                    valueColor = TextSecondary
                )
                FixedMetricRow(
                    label = "Flux Gradient / Allan σ_A",
                    value = "${"%.2f".format(mag.spatialGradientUtPerSec)} µT/s • ${"%.3f".format(metrology.magAllanDeviation)} µT",
                    valueColor = TextSecondary
                )
                FixedMetricRow(
                    label = "WMM Reference",
                    value = if (mag.expectedEarthFieldUt != null && mag.earthFieldResidualUt != null) {
                        "${"%.1f".format(mag.expectedEarthFieldUt)} µT (${"%+.1f".format(mag.earthFieldResidualUt)})"
                    } else {
                        "Need GNSS fix"
                    },
                    valueColor = NominalGreen
                )
                FixedMetricRow(
                    label = "System Hard-Iron Bias",
                    value = mag.systemIronBiasUt?.let { b ->
                        "(${"%.1f".format(b.x)}, ${"%.1f".format(b.y)}, ${"%.1f".format(b.z)}) µT"
                    } ?: "Not exposed",
                    valueColor = TextMuted
                )
            }
        }

        item {
            InstrumentCard(
                title = "Hard/Soft-Iron Calibration & Baseline",
                evidence = EvidenceCategory.DERIVED,
                accentColor = MagneticAmber
            ) {
                FixedMetricRow(
                    label = "Calibration Quality",
                    value = mag.calibrationQuality,
                    valueColor = if (mag.isCalibratedApplied) NominalGreen else MagneticAmber
                )
                if (isCalibrating) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Move phone slowly in a 3D Figure-8 pattern across all orientations to sample min/max ellipsoid bounds.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TelemetryCyan
                    )
                    Spacer(Modifier.height(6.dp))
                    LinearProgressIndicator(
                        progress = { mag.calibrationCoverage },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                Spacer(Modifier.height(8.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Button(
                        onClick = { vm.toggleMagneticCalibration() },
                        colors = ButtonDefaults.buttonColors(containerColor = if (isCalibrating) NominalGreen else MagneticAmber),
                        modifier = Modifier.testTag("mag_calibrate_button")
                    ) {
                        Text(if (isCalibrating) "Apply Calibration" else "Figure-8 Calibrate", maxLines = 1, softWrap = false)
                    }
                    OutlinedButton(
                        onClick = { vm.resetMagneticBaseline() },
                        modifier = Modifier.testTag("mag_reset_baseline_button")
                    ) {
                        Text("Zero Baseline", maxLines = 1, softWrap = false)
                    }
                }
                FixedMetricRow(
                    label = "Applied Hard-Iron Offset",
                    value = if (mag.isCalibratedApplied) {
                        "(${"%.1f".format(mag.hardIronOffsetUt.x)}, ${"%.1f".format(mag.hardIronOffsetUt.y)}, ${"%.1f".format(mag.hardIronOffsetUt.z)}) µT"
                    } else {
                        "None"
                    },
                    valueColor = TextMuted
                )
            }
        }

        item {
            InstrumentCard(
                title = "3-Axis & Total Flux Time Series",
                evidence = EvidenceCategory.MEASURED,
                accentColor = MagneticAmber
            ) {
                MultiChannelWaveformChart(
                    series = listOf(
                        ChartSeries("Bx", AxisXColor, bx),
                        ChartSeries("By", AxisYColor, by),
                        ChartSeries("Bz", AxisZColor, bz),
                        ChartSeries("|B|", MagneticAmber, bTot.takeLast(96))
                    ),
                    unit = "µT"
                )
            }
        }

        item {
            InstrumentCard(
                title = "Magnetic Field Frequency Spectrum",
                evidence = EvidenceCategory.DERIVED,
                accentColor = MagneticAmber
            ) {
                SpectrumPlotChart(spectrum = magSpectrum, unit = "µT", accentColor = MagneticAmber)
                Spacer(Modifier.height(6.dp))
                Text(
                    "Note: Smartphone magnetometers measure low-frequency magnetic flux (µT), NOT radio-frequency (RF) transmissions.",
                    style = MaterialTheme.typography.bodySmall,
                    color = AlertCoral
                )
            }
        }

        item {
            ScientificExplanationBlock(explanation)
        }
    }
}
