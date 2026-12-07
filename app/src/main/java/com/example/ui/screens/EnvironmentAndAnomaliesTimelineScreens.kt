package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.interpretation.ScientificInterpreter
import com.example.core.model.AnomalyRecord
import com.example.core.model.AnomalySeverity
import com.example.core.model.EvidenceCategory
import com.example.core.sensor.SignalChannel
import com.example.ui.EnvironViewModel
import com.example.ui.charts.ChartSeries
import com.example.ui.charts.FixedMetricRow
import com.example.ui.charts.InstrumentCard
import com.example.ui.charts.MultiChannelWaveformChart
import com.example.ui.charts.ScientificExplanationBlock
import com.example.ui.charts.SeverityBadge
import com.example.ui.theme.AlertCoral
import com.example.ui.theme.MagneticAmber
import com.example.ui.theme.MonoReadoutSmall
import com.example.ui.theme.NominalGreen
import com.example.ui.theme.TelemetryCyan
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EnvironmentLabScreen(vm: EnvironViewModel) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val env by vm.environment.collectAsStateWithLifecycle()
    val pos by vm.position.collectAsStateWithLifecycle()
    val tel by vm.telemetry.collectAsStateWithLifecycle()
    val optical by vm.optical.collectAsStateWithLifecycle()

    var opticalEnabled by remember { mutableStateOf(false) }
    var hasLocationPerm by remember { mutableStateOf(vm.locationManager.hasLocationPermission()) }
    var hasCameraPerm by remember { mutableStateOf(vm.opticalAnalyzer.hasCameraPermission()) }

    val locationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { map ->
        hasLocationPerm = map.values.any { it }
        if (hasLocationPerm) vm.locationManager.start()
    }

    val cameraLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCameraPerm = granted
        if (granted) opticalEnabled = true
    }

    DisposableEffect(opticalEnabled, hasCameraPerm) {
        var cameraProvider: ProcessCameraProvider? = null
        val executor = Executors.newSingleThreadExecutor()
        if (opticalEnabled && hasCameraPerm) {
            val future = ProcessCameraProvider.getInstance(context)
            future.addListener({
                runCatching {
                    val provider = future.get()
                    cameraProvider = provider
                    val analysis = ImageAnalysis.Builder()
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .build()
                        .also { it.setAnalyzer(executor, vm.opticalAnalyzer) }
                    provider.unbindAll()
                    provider.bindToLifecycle(lifecycleOwner, CameraSelector.DEFAULT_BACK_CAMERA, analysis)
                    vm.opticalAnalyzer.setActive(true)
                }
            }, ContextCompat.getMainExecutor(context))
        } else {
            vm.opticalAnalyzer.setActive(false)
        }
        onDispose {
            runCatching { cameraProvider?.unbindAll() }
            vm.opticalAnalyzer.setActive(false)
            executor.shutdown()
        }
    }

    val pressureHist = vm.sensorManager.getChannelSamples(SignalChannel.PRESSURE, 72).toList()
    val luxHist = vm.sensorManager.getChannelSamples(SignalChannel.LUX, 72).toList()
    val explanation = remember(env) { ScientificInterpreter.explainEnvironment(env) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("environment_lab_screen"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (optical.isActive) {
            item {
                Surface(color = TelemetryCyan.copy(alpha = 0.16f), shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
                    Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.CameraAlt, contentDescription = "Camera active", tint = TelemetryCyan)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "CAMERA OPTICAL ACTIVE (In-memory only)",
                            style = MonoReadoutSmall,
                            color = TelemetryCyan,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        item {
            InstrumentCard(
                title = "Atmospheric & Ambient Conditions",
                evidence = EvidenceCategory.MEASURED,
                accentColor = NominalGreen
            ) {
                FixedMetricRow(
                    label = "Barometric Pressure",
                    value = env.pressureHpa?.let { "${"%.2f".format(it)} hPa" } ?: "No barometer",
                    valueColor = TextPrimary
                )
                FixedMetricRow(
                    label = "ISA Pressure Altitude",
                    value = env.barometricAltitudeM?.let { "${"%.1f".format(it)} m" } ?: "--",
                    valueColor = TelemetryCyan
                )
                FixedMetricRow(
                    label = "Variometer / Air Density",
                    value = if (env.variometerMs != null || env.isaAirDensityKgM3 != null) {
                        "${env.variometerMs?.let { "%+.2f m/s".format(it) } ?: "--"} • ${env.isaAirDensityKgM3?.let { "%.3f kg/m³".format(it) } ?: "--"}"
                    } else {
                        "--"
                    },
                    valueColor = TelemetryCyan
                )
                FixedMetricRow(
                    label = "Barometric Trend",
                    value = env.pressureTrendLabel,
                    valueColor = TextSecondary
                )
                FixedMetricRow(
                    label = "Ambient Light",
                    value = env.illuminanceLux?.let { "${"%.1f".format(it)} lx" } ?: "Unavailable",
                    valueColor = TextPrimary
                )
                FixedMetricRow(
                    label = "Lux Variance / Flicker",
                    value = if (env.illuminanceLux != null) "${"%.1f".format(env.luxVariance)} / ${"%.1f".format(env.luxFlickerModulationPct)}%" else "--",
                    valueColor = TextSecondary
                )
                FixedMetricRow(
                    label = "Proximity / Humidity",
                    value = "${env.proximityCm?.let { "%.1f cm".format(it) } ?: "--"} / ${env.relativeHumidityPct?.let { "%.1f%%".format(it) } ?: "--"}",
                    valueColor = TextSecondary
                )
                FixedMetricRow(
                    label = "Ambient Air Temp",
                    value = env.ambientTempC?.let { "${"%.1f".format(it)} °C" } ?: "Not on phone",
                    valueColor = if (env.ambientTempC != null) NominalGreen else TextMuted
                )
                FixedMetricRow(
                    label = "Magnus Dew Point",
                    value = env.dewPointC?.let { "${"%.1f".format(it)} °C" } ?: "--",
                    valueColor = TextSecondary
                )
                FixedMetricRow(
                    label = "External Reference",
                    value = env.externalWeatherSummary ?: "None",
                    valueColor = MagneticAmber
                )
            }
        }

        if (pressureHist.size >= 2 || luxHist.size >= 2) {
            item {
                InstrumentCard(
                    title = "Pressure & Illuminance Trends",
                    evidence = EvidenceCategory.MEASURED,
                    accentColor = NominalGreen
                ) {
                    if (pressureHist.size >= 2) {
                        MultiChannelWaveformChart(series = listOf(ChartSeries("Pressure", NominalGreen, pressureHist)), unit = "hPa")
                        Spacer(Modifier.height(8.dp))
                    }
                    if (luxHist.size >= 2) {
                        MultiChannelWaveformChart(series = listOf(ChartSeries("Light", MagneticAmber, luxHist)), unit = "lx")
                    }
                }
            }
        }

        item {
            InstrumentCard(
                title = "Internal Device & Network Telemetry",
                evidence = EvidenceCategory.MEASURED,
                accentColor = MagneticAmber
            ) {
                FixedMetricRow(
                    label = "Battery Level / Voltage",
                    value = "${tel.batteryPct}% (${tel.batteryVoltageMv} mV)",
                    valueColor = MagneticAmber
                )
                FixedMetricRow(
                    label = "Battery Current / Temp",
                    value = "${tel.batteryCurrentUa / 1000} mA / ${"%.1f".format(tel.batteryTempC)} °C",
                    valueColor = MagneticAmber
                )
                FixedMetricRow(
                    label = "Thermal Status",
                    value = tel.thermalStatusLabel,
                    valueColor = TextSecondary
                )
                FixedMetricRow(
                    label = "Device Memory",
                    value = "${tel.memoryUsedMb} / ${tel.memoryTotalMb} MB",
                    valueColor = TextSecondary
                )
                FixedMetricRow(
                    label = "Thermal Zones",
                    value = if (tel.cpuThermalZonesC.isNotEmpty()) {
                        tel.cpuThermalZonesC.take(2).joinToString(" ") { "${it.first}=${"%.1f".format(it.second)}°C" }
                    } else {
                        "Not exposed"
                    },
                    valueColor = TextMuted
                )
                FixedMetricRow(
                    label = "Network Transport",
                    value = tel.networkTransport,
                    valueColor = TelemetryCyan
                )
                FixedMetricRow(
                    label = "Wi-Fi RSSI / Link",
                    value = tel.wifiRssiDbm?.let { "$it dBm (${tel.wifiFreqMhz ?: 0} MHz)" } ?: "N/A",
                    valueColor = TelemetryCyan
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    "Caution: Internal battery/CPU temperatures do NOT measure room temperature. Wi-Fi/Cellular RSSI is link metadata, not an RF spectrum scan.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted
                )
            }
        }

        item {
            InstrumentCard(
                title = "GNSS / Network Positioning & Satellites",
                evidence = if (pos.latitude != null) EvidenceCategory.MEASURED else EvidenceCategory.UNKNOWN,
                accentColor = TelemetryCyan
            ) {
                if (!hasLocationPerm) {
                    Text("Grant Location permission for GNSS satellite diagnostics, altitude, speed, and NOAA/IGRF geomagnetic declination.", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                    Spacer(Modifier.height(6.dp))
                    Button(
                        onClick = {
                            locationLauncher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
                        },
                        modifier = Modifier.testTag("grant_location_button")
                    ) {
                        Icon(Icons.Default.LocationOn, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("Enable Positioning", maxLines = 1, softWrap = false)
                    }
                } else {
                    FixedMetricRow("Source / Confidence", "${pos.sourceType} (${pos.confidenceLabel})", TelemetryCyan)
                    FixedMetricRow(
                        label = "Coordinates",
                        value = if (pos.latitude != null && pos.longitude != null) {
                            "${"%.4f".format(pos.latitude)}, ${"%.4f".format(pos.longitude)}"
                        } else {
                            "Waiting for fix"
                        },
                        valueColor = if (pos.latitude != null) TextPrimary else TextMuted
                    )
                    FixedMetricRow(
                        label = "GNSS Altitude",
                        value = pos.altitudeM?.let { "${"%.1f".format(it)} m" } ?: "--",
                        valueColor = TextPrimary
                    )
                    FixedMetricRow(
                        label = "Satellites (Used/Visible)",
                        value = "${pos.usedSatellites} / ${pos.visibleSatellites}",
                        valueColor = TextSecondary
                    )
                    FixedMetricRow(
                        label = "C/N₀ (Mean / Min–Max)",
                        value = "${"%.1f".format(pos.meanCn0DbHz)} (${"%.0f".format(pos.minCn0DbHz)}–${"%.0f".format(pos.maxCn0DbHz)}) dB-Hz",
                        valueColor = TextSecondary
                    )
                    FixedMetricRow(
                        label = "Constellations",
                        value = if (pos.constellationCounts.isNotEmpty()) {
                            pos.constellationCounts.entries.joinToString(" ") { "${it.key}:${it.value}" }
                        } else {
                            "Pending"
                        },
                        valueColor = NominalGreen
                    )
                }
            }
        }

        item {
            InstrumentCard(
                title = "Camera Optical & Luminance Analysis",
                evidence = if (optical.isActive) EvidenceCategory.DERIVED else EvidenceCategory.UNKNOWN,
                accentColor = TelemetryCyan
            ) {
                if (!hasCameraPerm) {
                    Button(
                        onClick = { cameraLauncher.launch(Manifest.permission.CAMERA) },
                        modifier = Modifier.testTag("grant_camera_button")
                    ) {
                        Icon(Icons.Default.CameraAlt, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("Enable Camera Optical Lab", maxLines = 1, softWrap = false)
                    }
                } else {
                    Button(
                        onClick = { opticalEnabled = !opticalEnabled },
                        colors = ButtonDefaults.buttonColors(containerColor = if (opticalEnabled) AlertCoral else TelemetryCyan),
                        modifier = Modifier.testTag("toggle_optical_button")
                    ) {
                        Text(if (opticalEnabled) "Stop Optical Sampling" else "Start Optical Sampling", maxLines = 1, softWrap = false)
                    }
                }
                Spacer(Modifier.height(6.dp))
                FixedMetricRow(
                    label = "Mean Luminance",
                    value = if (optical.isActive) "${"%.1f".format(optical.meanLuma)} / 255" else "--",
                    valueColor = TextPrimary
                )
                FixedMetricRow(
                    label = "Est. CCT / Motion",
                    value = if (optical.isActive) {
                        "${optical.estimatedCctKelvin?.let { "${it.toInt()} K" } ?: "--"} / ${(optical.motionScore * 100).toInt()}%"
                    } else {
                        "--"
                    },
                    valueColor = TelemetryCyan
                )
                Text(
                    text = if (optical.isActive) optical.flickerWarning else "Standard RGB camera analysis is NOT thermal imaging.",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (optical.isActive) MagneticAmber else TextMuted,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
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
fun AnomaliesScreen(vm: EnvironViewModel) {
    val anomalies by vm.anomalies.collectAsStateWithLifecycle()
    val correlations by vm.correlations.collectAsStateWithLifecycle()
    val profiles by vm.profiles.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val baselinesFrozen by vm.baselinesFrozen.collectAsStateWithLifecycle()

    var selectedSeverity by remember { mutableStateOf<AnomalySeverity?>(null) }
    var inspectedAnomaly by remember { mutableStateOf<AnomalyRecord?>(null) }
    var newProfileName by remember { mutableStateOf("") }

    val filtered = remember(anomalies, selectedSeverity) {
        anomalies.filter { selectedSeverity == null || it.severity == selectedSeverity }
    }
    val fmt = remember { SimpleDateFormat("HH:mm:ss", Locale.US) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("anomalies_screen"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            InstrumentCard(
                title = "Environmental Profiles & Baselines",
                evidence = EvidenceCategory.DERIVED,
                accentColor = TelemetryCyan
            ) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    profiles.forEach { p ->
                        FilterChip(
                            selected = settings.activeProfileName == p.name,
                            onClick = { vm.selectProfile(p.name) },
                            label = { Text(p.name, maxLines = 1, softWrap = false) },
                            trailingIcon = if (!p.isBuiltIn) {
                                {
                                    IconButton(onClick = { vm.deleteCustomProfile(p.id) }) {
                                        Icon(Icons.Default.Delete, contentDescription = "Delete profile")
                                    }
                                }
                            } else null
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = newProfileName,
                        onValueChange = { newProfileName = it },
                        placeholder = { Text("New custom profile...") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        onClick = {
                            if (newProfileName.isNotBlank()) {
                                vm.createProfile(newProfileName, "Custom environmental baseline profile")
                                vm.selectProfile(newProfileName.trim())
                                newProfileName = ""
                            }
                        },
                        modifier = Modifier.testTag("create_profile_button")
                    ) {
                        Icon(Icons.Default.Add, contentDescription = "Add profile")
                    }
                }
                Spacer(Modifier.height(8.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(onClick = { vm.toggleFreezeBaselines() }, modifier = Modifier.testTag("freeze_baselines_button")) {
                        Text(if (baselinesFrozen) "Unfreeze Baselines" else "Freeze Baselines", maxLines = 1, softWrap = false)
                    }
                    OutlinedButton(onClick = { vm.resetBaselines() }, modifier = Modifier.testTag("reset_baselines_button")) {
                        Text("Reset Baselines", maxLines = 1, softWrap = false)
                    }
                }
            }
        }

        item {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterChip(
                    selected = selectedSeverity == null,
                    onClick = { selectedSeverity = null },
                    label = { Text("All (${anomalies.size})", maxLines = 1, softWrap = false) }
                )
                AnomalySeverity.entries.forEach { sev ->
                    FilterChip(
                        selected = selectedSeverity == sev,
                        onClick = { selectedSeverity = if (selectedSeverity == sev) null else sev },
                        label = { Text(sev.label, maxLines = 1, softWrap = false) }
                    )
                }
            }
        }

        inspectedAnomaly?.let { a ->
            item {
                InstrumentCard(
                    title = "Anomaly: ${a.sensorName}",
                    evidence = a.evidenceCategory,
                    accentColor = AlertCoral,
                    trailing = {
                        OutlinedButton(onClick = { inspectedAnomaly = null }) { Text("Close", maxLines = 1, softWrap = false) }
                    }
                ) {
                    SeverityBadge(a.severity)
                    Spacer(Modifier.height(6.dp))
                    FixedMetricRow("Algorithm", a.algorithm, TelemetryCyan)
                    FixedMetricRow("Peak / Baseline", "${"%.3f".format(a.peakValue)} / ${"%.3f".format(a.baselineValue)} ${a.unit}", TextPrimary)
                    FixedMetricRow("Deviation / Confidence", "${"%.2f".format(a.deviationScore)}σ • ${(a.confidence * 100).toInt()}%", TextSecondary)
                    FixedMetricRow("Timestamp", fmt.format(Date(a.startTimeMs)), TextMuted)
                    Spacer(Modifier.height(6.dp))
                    Text("Plausible Explanations:", style = MaterialTheme.typography.labelMedium, color = MagneticAmber)
                    a.possibleExplanations.forEach { Text("• $it", style = MaterialTheme.typography.bodySmall, color = TextSecondary) }
                    Spacer(Modifier.height(4.dp))
                    Text("Follow-Up: ${a.suggestedFollowUp}", style = MaterialTheme.typography.bodySmall, color = NominalGreen)
                }
            }
        }

        if (filtered.isEmpty()) {
            item {
                InstrumentCard(title = "Anomaly Log", accentColor = NominalGreen) {
                    Text("No statistical anomalies recorded for the current filter.", style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                }
            }
        } else {
            items(filtered, key = { it.id }) { a ->
                InstrumentCard(
                    title = "${a.sensorName} • ${fmt.format(Date(a.startTimeMs))}",
                    evidence = a.evidenceCategory,
                    accentColor = if (a.severity == AnomalySeverity.CRITICAL || a.severity == AnomalySeverity.WARNING) AlertCoral else MagneticAmber,
                    trailing = { SeverityBadge(a.severity) }
                ) {
                    FixedMetricRow(
                        label = "Peak vs Baseline",
                        value = "${"%.2f".format(a.peakValue)} / ${"%.2f".format(a.baselineValue)} ${a.unit}",
                        valueColor = TextPrimary
                    )
                    FixedMetricRow(
                        label = "Deviation / Method",
                        value = "${"%.1f".format(a.deviationScore)}σ • ${a.algorithm}",
                        valueColor = TextMuted
                    )
                    Spacer(Modifier.height(6.dp))
                    OutlinedButton(onClick = { inspectedAnomaly = a }) {
                        Text("Inspect Findings", maxLines = 1, softWrap = false)
                    }
                }
            }
        }

        if (correlations.isNotEmpty()) {
            item {
                InstrumentCard(
                    title = "Recent Multi-Sensor Correlations (${correlations.size})",
                    evidence = EvidenceCategory.INFERRED,
                    accentColor = TelemetryCyan
                ) {
                    correlations.take(5).forEach { c ->
                        FixedMetricRow("${c.sensorA} ↔ ${c.sensorB}", "${(c.confidence * 100).toInt()}%", TelemetryCyan)
                        Text(c.summary, style = MaterialTheme.typography.bodySmall, color = TextPrimary)
                        Text("Note: Correlation does not prove causation.", style = MaterialTheme.typography.bodySmall, color = TextMuted)
                        Spacer(Modifier.height(6.dp))
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TimelineAndAnalystScreen(vm: EnvironViewModel) {
    val events by vm.timelineEvents.collectAsStateWithLifecycle()
    val aiMessages by vm.aiMessages.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()

    var searchQuery by remember { mutableStateOf("") }
    var annotationText by remember { mutableStateOf("") }
    var aiQuestion by remember { mutableStateOf("") }

    val fmt = remember { SimpleDateFormat("HH:mm:ss", Locale.US) }
    val filteredEvents = remember(events, searchQuery) {
        events.filter {
            searchQuery.isBlank() ||
                it.title.contains(searchQuery, ignoreCase = true) ||
                it.detail.contains(searchQuery, ignoreCase = true) ||
                it.sensorName.contains(searchQuery, ignoreCase = true)
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("timeline_analyst_screen"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            InstrumentCard(
                title = "AI Scientific Investigation (${settings.aiProvider.label})",
                evidence = EvidenceCategory.INFERRED,
                accentColor = TelemetryCyan
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = aiQuestion,
                        onValueChange = { aiQuestion = it },
                        placeholder = { Text("Ask about readings, frequencies, or events...") },
                        singleLine = true,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("ai_question_input")
                    )
                    Button(
                        onClick = {
                            if (aiQuestion.isNotBlank()) {
                                vm.askAiAnalyst(aiQuestion)
                                aiQuestion = ""
                            }
                        },
                        modifier = Modifier.testTag("ai_send_button")
                    ) {
                        Icon(Icons.Default.Psychology, contentDescription = null)
                        Spacer(Modifier.width(4.dp))
                        Text("Analyze", maxLines = 1, softWrap = false)
                    }
                }
                Spacer(Modifier.height(8.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(
                        "What changed in the environment?",
                        "Why did the magnetic field fluctuate?",
                        "What could explain this frequency?",
                        "Are recent events related?",
                        "What is unusual about the latest readings?"
                    ).forEach { q ->
                        AssistChip(onClick = { vm.askAiAnalyst(q) }, label = { Text(q, maxLines = 1, overflow = TextOverflow.Ellipsis) })
                    }
                }
                if (aiMessages.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    aiMessages.takeLast(4).forEach { msg ->
                        Surface(
                            color = if (msg.isUser) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.25f) else MaterialTheme.colorScheme.surface,
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp)
                        ) {
                            Column(modifier = Modifier.padding(10.dp)) {
                                Text(
                                    "${if (msg.isUser) "OBSERVER" else msg.providerLabel} • ${fmt.format(Date(msg.timestampMs))}",
                                    style = MonoReadoutSmall,
                                    color = if (msg.isError) AlertCoral else TelemetryCyan,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    msg.content,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (msg.isError) AlertCoral else TextPrimary
                                )
                            }
                        }
                    }
                }
            }
        }

        item {
            InstrumentCard(
                title = "Unified Event Timeline (${filteredEvents.size})",
                evidence = EvidenceCategory.MEASURED,
                accentColor = MagneticAmber
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = annotationText,
                        onValueChange = { annotationText = it },
                        placeholder = { Text("Add timestamped observer note...") },
                        singleLine = true,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("annotation_input")
                    )
                    Button(
                        onClick = {
                            if (annotationText.isNotBlank()) {
                                vm.addUserAnnotation(annotationText)
                                annotationText = ""
                            }
                        },
                        modifier = Modifier.testTag("add_annotation_button")
                    ) {
                        Text("Log", maxLines = 1, softWrap = false)
                    }
                }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    placeholder = { Text("Filter timeline events...") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        items(filteredEvents.take(60), key = { it.id }) { ev ->
            InstrumentCard(
                title = "${ev.type} • ${fmt.format(Date(ev.timestampMs))}",
                evidence = ev.evidenceCategory,
                accentColor = TelemetryCyan,
                trailing = { SeverityBadge(ev.severity) }
            ) {
                Text(ev.title, style = MaterialTheme.typography.titleSmall, color = TextPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(ev.detail, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
            }
        }
    }
}
