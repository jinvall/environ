package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BluetoothSearching
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Usb
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.model.EvidenceCategory
import com.example.core.model.SamplingMode
import com.example.core.settings.AiProviderType
import com.example.ui.EnvironViewModel
import com.example.ui.charts.FixedMetricRow
import com.example.ui.charts.InstrumentCard
import com.example.ui.spatial.SpatialPhone3DView
import com.example.ui.spatial.SpatialRenderConfig
import com.example.ui.theme.AlertCoral
import com.example.ui.theme.MagneticAmber
import com.example.ui.theme.MonoReadoutMedium
import com.example.ui.theme.MonoReadoutSmall
import com.example.ui.theme.NominalGreen
import com.example.ui.theme.TelemetryCyan
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SessionsScreen(vm: EnvironViewModel) {
    val sessions by vm.sessions.collectAsStateWithLifecycle()
    val activeId by vm.activeSessionId.collectAsStateWithLifecycle()
    val isPaused by vm.activeSessionPaused.collectAsStateWithLifecycle()
    val playback by vm.playbackState.collectAsStateWithLifecycle()

    var sessionName by remember { mutableStateOf("") }
    var sessionNotes by remember { mutableStateOf("") }
    var compareIds by remember { mutableStateOf<Pair<Long?, Long?>>(null to null) }
    val fmt = remember { SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("sessions_screen"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            InstrumentCard(
                title = "Observation Session Control",
                evidence = EvidenceCategory.MEASURED,
                accentColor = if (activeId != null) AlertCoral else NominalGreen
            ) {
                if (activeId == null) {
                    OutlinedTextField(
                        value = sessionName,
                        onValueChange = { sessionName = it },
                        placeholder = { Text("Session name (e.g. Lab Baseline #1)") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("session_name_input")
                    )
                    Spacer(Modifier.height(6.dp))
                    OutlinedTextField(
                        value = sessionNotes,
                        onValueChange = { sessionNotes = it },
                        placeholder = { Text("Optional observation notes...") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                    Button(
                        onClick = {
                            vm.startSession(sessionName, sessionNotes)
                            sessionName = ""
                            sessionNotes = ""
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = NominalGreen),
                        modifier = Modifier.testTag("start_session_button")
                    ) {
                        Icon(Icons.Default.FiberManualRecord, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("Start Recording Session", maxLines = 1, softWrap = false)
                    }
                } else {
                    Text(
                        "Recording Session #$activeId (${if (isPaused) "PAUSED" else "ACTIVE"})",
                        style = MonoReadoutMedium,
                        color = AlertCoral,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(8.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Button(onClick = { vm.togglePauseSession() }, modifier = Modifier.testTag("pause_session_button")) {
                            Icon(if (isPaused) Icons.Default.PlayArrow else Icons.Default.Pause, contentDescription = null)
                            Spacer(Modifier.width(4.dp))
                            Text(if (isPaused) "Resume" else "Pause", maxLines = 1, softWrap = false)
                        }
                        Button(
                            onClick = { vm.stopSession() },
                            colors = ButtonDefaults.buttonColors(containerColor = AlertCoral),
                            modifier = Modifier.testTag("stop_session_button")
                        ) {
                            Icon(Icons.Default.Stop, contentDescription = null)
                            Spacer(Modifier.width(4.dp))
                            Text("Stop & Save", maxLines = 1, softWrap = false)
                        }
                    }
                }
            }
        }

        if (playback.frames.isNotEmpty()) {
            val frame = playback.currentFrame
            item {
                InstrumentCard(
                    title = "Synchronized Playback: ${playback.sessionName}",
                    evidence = EvidenceCategory.MEASURED,
                    accentColor = TelemetryCyan
                ) {
                    if (frame != null) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(200.dp)
                        ) {
                            SpatialPhone3DView(
                                orientation = frame.orientation,
                                config = SpatialRenderConfig(showMotionTrails = false),
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                        FixedMetricRow(
                            label = "Frame",
                            value = "${playback.currentIndex + 1}/${playback.frames.size} (${fmt.format(Date(frame.timestampMs)).takeLast(8)})",
                            valueColor = TelemetryCyan
                        )
                        FixedMetricRow(
                            label = "Pitch / Roll",
                            value = "${"%.1f".format(frame.orientation.pitchDeg)}° / ${"%.1f".format(frame.orientation.rollDeg)}°",
                            valueColor = TextPrimary
                        )
                        FixedMetricRow(
                            label = "|a| / |B| / Peak",
                            value = "${"%.2f".format(frame.accelMagnitude)} • ${"%.1f".format(frame.magneticMagnitudeUt)} µT • ${"%.1f".format(frame.dominantHz)} Hz",
                            valueColor = TextSecondary
                        )
                    }
                    Slider(
                        value = playback.currentIndex.toFloat(),
                        onValueChange = { vm.scrubPlayback(it.toInt()) },
                        valueRange = 0f..(playback.frames.lastIndex.coerceAtLeast(1)).toFloat()
                    )
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Button(onClick = { vm.togglePlaybackPlaying() }, modifier = Modifier.testTag("playback_toggle_button")) {
                            Icon(if (playback.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow, contentDescription = null)
                            Spacer(Modifier.width(4.dp))
                            Text(if (playback.isPlaying) "Pause" else "Play", maxLines = 1, softWrap = false)
                        }
                        listOf(0.5f, 1f, 2f, 4f).forEach { spd ->
                            FilterChip(
                                selected = playback.speedMultiplier == spd,
                                onClick = { vm.setPlaybackSpeed(spd) },
                                label = { Text("${spd}x", maxLines = 1, softWrap = false) }
                            )
                        }
                    }
                }
            }
        }

        val sA = sessions.firstOrNull { it.id == compareIds.first }
        val sB = sessions.firstOrNull { it.id == compareIds.second }
        if (sA != null && sB != null) {
            item {
                InstrumentCard(
                    title = "Session Comparison",
                    evidence = EvidenceCategory.DERIVED,
                    accentColor = MagneticAmber,
                    trailing = { OutlinedButton(onClick = { compareIds = null to null }) { Text("Clear", maxLines = 1, softWrap = false) } }
                ) {
                    FixedMetricRow("A: ${sA.name} (${sA.profileName})", "${sA.sampleCount} smp / ${sA.anomalyCount} anom", TelemetryCyan)
                    FixedMetricRow("B: ${sB.name} (${sB.profileName})", "${sB.sampleCount} smp / ${sB.anomalyCount} anom", MagneticAmber)
                    FixedMetricRow("Delta (B - A)", "${sB.sampleCount - sA.sampleCount} smp / ${sB.anomalyCount - sA.anomalyCount} anom", TextPrimary)
                }
            }
        }

        items(sessions, key = { it.id }) { sess ->
            InstrumentCard(
                title = sess.name,
                evidence = EvidenceCategory.MEASURED,
                accentColor = if (sess.endedAtMs == null) AlertCoral else TelemetryCyan,
                trailing = {
                    IconButton(onClick = { vm.deleteSession(sess.id) }) {
                        Icon(Icons.Default.Delete, contentDescription = "Delete session", tint = AlertCoral)
                    }
                }
            ) {
                FixedMetricRow("Profile / Mode", "${sess.profileName} • ${sess.samplingMode.label}", TelemetryCyan)
                FixedMetricRow("Started", fmt.format(Date(sess.startedAtMs)), TextSecondary)
                FixedMetricRow("Samples / Anomalies", "${sess.sampleCount} / ${sess.anomalyCount}", TextSecondary)
                if (sess.notes.isNotBlank()) {
                    Spacer(Modifier.height(2.dp))
                    Text(sess.notes, style = MaterialTheme.typography.bodySmall, color = TextPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                Spacer(Modifier.height(6.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(onClick = { vm.loadSessionPlayback(sess) }, modifier = Modifier.testTag("replay_session_${sess.id}")) {
                        Text("Replay", maxLines = 1, softWrap = false)
                    }
                    OutlinedButton(
                        onClick = {
                            compareIds = if (compareIds.first == null) sess.id to null else compareIds.first to sess.id
                        }
                    ) {
                        Text(if (compareIds.first == sess.id) "Pinned A" else "Compare", maxLines = 1, softWrap = false)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ExternalHardwareScreen(vm: EnvironViewModel) {
    val context = LocalContext.current
    val devices by vm.externalDevices.collectAsStateWithLifecycle()
    val isScanningBle by vm.isScanningBle.collectAsStateWithLifecycle()
    val statusMsg by vm.hardwareStatusMessage.collectAsStateWithLifecycle()

    var hasBlePerms by remember { mutableStateOf(vm.hardwareRegistry.hasBleScanPermission()) }
    val blePermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { map ->
        hasBlePerms = map.values.all { it }
        if (hasBlePerms) vm.hardwareRegistry.startBleScan()
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("external_hardware_screen"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            InstrumentCard(
                title = "External Instrumentation & RF Architecture",
                evidence = EvidenceCategory.UNKNOWN,
                accentColor = TelemetryCyan
            ) {
                Text(statusMsg, style = MonoReadoutSmall, color = TelemetryCyan)
                Spacer(Modifier.height(8.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Button(
                        onClick = { vm.hardwareRegistry.scanUsbDevices() },
                        modifier = Modifier.testTag("scan_usb_button")
                    ) {
                        Icon(Icons.Default.Usb, contentDescription = null)
                        Spacer(Modifier.width(4.dp))
                        Text("Scan USB OTG", maxLines = 1, softWrap = false)
                    }
                    OutlinedButton(
                        onClick = {
                            if (isScanningBle) {
                                vm.hardwareRegistry.stopBleScan()
                            } else if (hasBlePerms || Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
                                vm.hardwareRegistry.startBleScan()
                            } else {
                                blePermLauncher.launch(arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT))
                            }
                        },
                        modifier = Modifier.testTag("scan_ble_button")
                    ) {
                        Icon(Icons.Default.BluetoothSearching, contentDescription = null)
                        Spacer(Modifier.width(4.dp))
                        Text(if (isScanningBle) "Stop BLE" else "Scan BLE", maxLines = 1, softWrap = false)
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    "ENVIRON distinguishes built-in low-frequency magnetic flux (µT), acoustic signals, and Wi-Fi/Cellular metadata from genuine external RF spectrum analyzers, SDR receivers, thermal cameras, air quality, and radiation hardware. No simulated external hardware is ever shown.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted
                )
            }
        }

        item {
            InstrumentCard(
                title = "Discovered External Hardware (${devices.size})",
                evidence = EvidenceCategory.MEASURED,
                accentColor = NominalGreen
            ) {
                if (devices.isEmpty()) {
                    Text("No compatible USB OTG or BLE instruments detected yet.", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                } else {
                    devices.forEach { d ->
                        Text("${d.name} (${d.transport})", style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                        FixedMetricRow("Type / Units", "${d.capabilityType} (${d.units})", TelemetryCyan)
                        Text(d.latestReadingText, style = MonoReadoutSmall, color = TextSecondary)
                        Text(d.limitations, style = MaterialTheme.typography.bodySmall, color = TextMuted)
                        Spacer(Modifier.height(8.dp))
                    }
                }
            }
        }

        item {
            InstrumentCard(
                title = "Registered Hardware Plugin Adapters (${vm.hardwareRegistry.plugins.size})",
                accentColor = MagneticAmber
            ) {
                vm.hardwareRegistry.plugins.forEach { plugin ->
                    Text(plugin.capabilityName, style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                    FixedMetricRow("Transports / Units", "${plugin.supportedTransports.joinToString()} • ${plugin.units}", TelemetryCyan)
                    Text(plugin.limitations, style = MaterialTheme.typography.bodySmall, color = TextMuted)
                    Spacer(Modifier.height(6.dp))
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ReportsAndDiagnosticsScreen(vm: EnvironViewModel) {
    val sessions by vm.sessions.collectAsStateWithLifecycle()
    val diagnostics by vm.diagnostics.collectAsStateWithLifecycle()
    val lastExport by vm.lastExportResult.collectAsStateWithLifecycle()

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("reports_screen"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            InstrumentCard(
                title = "Performance & Diagnostic Center",
                evidence = EvidenceCategory.MEASURED,
                accentColor = TelemetryCyan
            ) {
                FixedMetricRow("App Heap Used", "${"%.1f".format(diagnostics.appMemoryMb)} / ${"%.0f".format(diagnostics.maxHeapMb)} MB", TextPrimary)
                FixedMetricRow("Active Sensors", "${diagnostics.activeSensorCount}", TelemetryCyan)
                FixedMetricRow("Aggregate Rate", "${"%.1f".format(diagnostics.aggregateSampleRateHz)} Hz", TelemetryCyan)
                FixedMetricRow("Processing Latency", "${"%.2f".format(diagnostics.processingLatencyMs)} ms", TextSecondary)
                FixedMetricRow("Dropped Samples", "${diagnostics.droppedSamplesTotal}", TextSecondary)
                FixedMetricRow("DB Queue / Service", "${diagnostics.dbWriteQueueDepth} / ${if (diagnostics.foregroundServiceRunning) "Running" else "Off"}", TextSecondary)
                FixedMetricRow("Thermal / Sampling", "${diagnostics.thermalState} • ${diagnostics.samplingMode.label}", MagneticAmber)
            }
        }

        lastExport?.let { res ->
            item {
                InstrumentCard(
                    title = "Latest Export Ready",
                    evidence = EvidenceCategory.DERIVED,
                    accentColor = NominalGreen,
                    trailing = {
                        Button(onClick = { vm.shareLastExport() }, modifier = Modifier.testTag("share_export_button")) {
                            Icon(Icons.Default.Share, contentDescription = null)
                            Spacer(Modifier.width(4.dp))
                            Text("Share", maxLines = 1, softWrap = false)
                        }
                    }
                ) {
                    FixedMetricRow(res.formatLabel, "${res.file.name} (${res.byteCount} B)", NominalGreen)
                }
            }
        }

        item {
            InstrumentCard(
                title = "Export Observation Sessions",
                evidence = EvidenceCategory.DERIVED,
                accentColor = MagneticAmber
            ) {
                if (sessions.isEmpty()) {
                    Text("Record an observation session in Sessions or Overview to export CSV, JSON, PDF reports, or ZIP packages.", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                } else {
                    sessions.forEach { sess ->
                        Text("${sess.name} (${sess.sampleCount} frames)", style = MaterialTheme.typography.titleSmall, color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Spacer(Modifier.height(4.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf("CSV", "JSON", "PDF", "ZIP").forEach { fmt ->
                                OutlinedButton(
                                    onClick = { vm.exportSession(sess.id, fmt) },
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                    modifier = Modifier.testTag("export_${fmt.lowercase()}_${sess.id}")
                                ) {
                                    Icon(Icons.Default.Download, contentDescription = null)
                                    Spacer(Modifier.width(4.dp))
                                    Text(fmt, maxLines = 1, softWrap = false)
                                }
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(vm: EnvironViewModel) {
    val context = LocalContext.current
    val settings by vm.settings.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var showWipeConfirm by remember { mutableStateOf(false) }

    val notifLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) vm.toggleBackgroundService(true)
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("settings_screen"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            InstrumentCard(title = "Sampling & Battery Impact", accentColor = TelemetryCyan) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    SamplingMode.entries.forEach { mode ->
                        FilterChip(
                            selected = settings.samplingMode == mode,
                            onClick = {
                                scope.launch { vm.settingsRepository.update { it.copy(samplingMode = mode) } }
                            },
                            label = { Text(mode.label, maxLines = 1, softWrap = false) }
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text(settings.samplingMode.impactSummary, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                        Text("Background Foreground Monitoring", style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
                        Text("Shows persistent notification while a session is active.", style = MaterialTheme.typography.bodySmall, color = TextMuted)
                    }
                    Switch(
                        checked = settings.backgroundMonitoringEnabled,
                        onCheckedChange = { enable ->
                            if (enable && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                            ) {
                                notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            } else {
                                vm.toggleBackgroundService(enable)
                            }
                        }
                    )
                }
            }
        }

        item {
            InstrumentCard(title = "Anomaly & DSP Sensitivity", accentColor = MagneticAmber) {
                FixedMetricRow("Anomaly Z-Score Threshold", "${"%.1f".format(settings.anomalyZThreshold)}σ", MagneticAmber)
                Slider(
                    value = settings.anomalyZThreshold,
                    onValueChange = { z -> scope.launch { vm.settingsRepository.update { it.copy(anomalyZThreshold = z) } } },
                    valueRange = 1.8f..4.5f
                )
                FixedMetricRow("Audio Sample Rate", "${settings.audioSampleRateHz} Hz", TextSecondary)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(16000, 22050, 44100).forEach { rate ->
                        FilterChip(
                            selected = settings.audioSampleRateHz == rate,
                            onClick = { scope.launch { vm.settingsRepository.update { it.copy(audioSampleRateHz = rate) } } },
                            label = { Text("${rate / 1000} kHz", maxLines = 1, softWrap = false) }
                        )
                    }
                }
            }
        }

        item {
            InstrumentCard(title = "AI Scientific Provider & Privacy Consent", accentColor = TelemetryCyan) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    AiProviderType.entries.forEach { p ->
                        FilterChip(
                            selected = settings.aiProvider == p,
                            onClick = { scope.launch { vm.settingsRepository.update { it.copy(aiProvider = p) } } },
                            label = { Text(p.label, maxLines = 1, softWrap = false) }
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                        Text("Explicit Cloud AI Consent", style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
                        Text("Required before sending structured telemetry summaries to Gemini or custom endpoint.", style = MaterialTheme.typography.bodySmall, color = TextMuted)
                    }
                    Switch(
                        checked = settings.cloudAiConsentGranted,
                        onCheckedChange = { c -> scope.launch { vm.settingsRepository.update { it.copy(cloudAiConsentGranted = c) } } }
                    )
                }
                if (settings.aiProvider == AiProviderType.CUSTOM_HTTP) {
                    Spacer(Modifier.height(6.dp))
                    OutlinedTextField(
                        value = settings.customAiEndpoint,
                        onValueChange = { u -> scope.launch { vm.settingsRepository.update { it.copy(customAiEndpoint = u) } } },
                        label = { Text("Endpoint URL") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = settings.customAiModel,
                        onValueChange = { m -> scope.launch { vm.settingsRepository.update { it.copy(customAiModel = m) } } },
                        label = { Text("Model ID") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        item {
            InstrumentCard(title = "Appearance, External Reference & Data Governance", accentColor = NominalGreen) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Dark Observatory Theme", style = MaterialTheme.typography.bodyMedium, color = TextPrimary, modifier = Modifier.weight(1f).padding(end = 8.dp))
                    Switch(
                        checked = settings.darkTheme,
                        onCheckedChange = { d -> scope.launch { vm.settingsRepository.update { it.copy(darkTheme = d) } } }
                    )
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                        Text("External Open-Meteo Pressure Reference", style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
                        Text("Fetches regional surface pressure when Location is active.", style = MaterialTheme.typography.bodySmall, color = TextMuted)
                    }
                    Switch(
                        checked = settings.externalWeatherEnabled,
                        onCheckedChange = { e -> scope.launch { vm.settingsRepository.update { it.copy(externalWeatherEnabled = e) } } }
                    )
                }
                Spacer(Modifier.height(8.dp))
                FixedMetricRow("Retention Policy", "${settings.retentionDays} days", TextSecondary)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(7, 30, 90, 365).forEach { days ->
                        FilterChip(
                            selected = settings.retentionDays == days,
                            onClick = { scope.launch { vm.settingsRepository.update { it.copy(retentionDays = days) } } },
                            label = { Text("${days}d", maxLines = 1, softWrap = false) }
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(
                        onClick = { vm.restoreDefaultSettings() },
                        modifier = Modifier.testTag("restore_defaults_button")
                    ) {
                        Text("Restore Defaults", maxLines = 1, softWrap = false)
                    }
                    Button(
                        onClick = { showWipeConfirm = true },
                        colors = ButtonDefaults.buttonColors(containerColor = AlertCoral),
                        modifier = Modifier.testTag("wipe_data_button")
                    ) {
                        Text("Delete All Data", maxLines = 1, softWrap = false)
                    }
                }
            }
        }
    }

    if (showWipeConfirm) {
        AlertDialog(
            onDismissRequest = { showWipeConfirm = false },
            title = { Text("Delete All Local Observations?") },
            text = { Text("This permanently deletes all recorded sessions, sensor batches, anomalies, narratives, and timeline logs.") },
            confirmButton = {
                TextButton(onClick = {
                    vm.wipeAllLocalData()
                    showWipeConfirm = false
                }) { Text("Delete", color = AlertCoral) }
            },
            dismissButton = {
                TextButton(onClick = { showWipeConfirm = false }) { Text("Cancel") }
            }
        )
    }
}
