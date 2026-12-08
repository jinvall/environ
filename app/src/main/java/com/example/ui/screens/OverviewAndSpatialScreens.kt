package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.QueryStats
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Science
import androidx.compose.material.icons.filled.Sensors
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Warning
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.math.Quat
import com.example.core.model.EvidenceCategory
import com.example.core.model.FusionAlgorithm
import com.example.ui.EnvironSection
import com.example.ui.EnvironViewModel
import com.example.ui.charts.EvidenceBadge
import com.example.ui.charts.FixedMetricRow
import com.example.ui.charts.InstrumentCard
import com.example.ui.charts.SeverityBadge
import com.example.ui.spatial.SpatialPhone3DView
import com.example.ui.spatial.SpatialRenderConfig
import com.example.ui.theme.AcousticViolet
import com.example.ui.theme.AlertCoral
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
fun OverviewScreen(
    vm: EnvironViewModel,
    onNavigate: (EnvironSection) -> Unit
) {
    val isObserving by vm.isObserving.collectAsStateWithLifecycle()
    val orientation by vm.orientation.collectAsStateWithLifecycle()
    val magnetic by vm.magnetic.collectAsStateWithLifecycle()
    val environment by vm.environment.collectAsStateWithLifecycle()
    val sensors by vm.sensors.collectAsStateWithLifecycle()
    val anomalies by vm.anomalies.collectAsStateWithLifecycle()
    val timeline by vm.timelineEvents.collectAsStateWithLifecycle()
    val narrative by vm.latestNarrative.collectAsStateWithLifecycle()
    val freqState by vm.frequencyState.collectAsStateWithLifecycle()
    val activeSessionId by vm.activeSessionId.collectAsStateWithLifecycle()
    val audio by vm.audio.collectAsStateWithLifecycle()
    val metrology by vm.metrology.collectAsStateWithLifecycle()
    val analytics by vm.analyticsSnapshot.collectAsStateWithLifecycle()
    val vibReport by vm.vibrationReport.collectAsStateWithLifecycle()
    val gridEst by vm.gridSourceEstimate.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()

    var narrativeExpanded by remember { mutableStateOf(false) }
    var quickQuestion by remember { mutableStateOf("") }

    val activeSensorCount = sensors.count { it.latestValues.isNotEmpty() }
    val healthIssuesCount = sensors.sumOf { it.healthIssues.size }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("overview_list"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 1. Observation Status & Quick Controls
        item {
            InstrumentCard(
                title = "Observatory Status • ${settings.activeProfileName}",
                evidence = EvidenceCategory.MEASURED,
                accentColor = if (isObserving) NominalGreen else MagneticAmber
            ) {
                Text(
                    text = if (isObserving) "LIVE ACQUISITION ACTIVE" else "ACQUISITION PAUSED",
                    style = MonoReadoutMedium,
                    color = if (isObserving) NominalGreen else MagneticAmber,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${activeSensorCount}/${sensors.size} sensors active • ${settings.samplingMode.label}",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (activeSessionId != null) "Recording Session #$activeSessionId" else "Standby — not recording to disk",
                    style = MonoReadoutSmall,
                    color = if (activeSessionId != null) AlertCoral else TextMuted,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = { vm.toggleLiveObservation() },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("toggle_observation_button"),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (isObserving) MagneticAmber else NominalGreen
                        )
                    ) {
                        Icon(
                            if (isObserving) Icons.Default.Pause else Icons.Default.PlayArrow,
                            contentDescription = if (isObserving) "Pause observation" else "Resume observation",
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(if (isObserving) "Pause" else "Start", maxLines = 1, softWrap = false)
                    }
                    OutlinedButton(
                        onClick = {
                            if (activeSessionId == null) vm.startSession("Quick Observation", "")
                            else vm.stopSession()
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("quick_session_button")
                    ) {
                        Icon(
                            if (activeSessionId == null) Icons.Default.FiberManualRecord else Icons.Default.Stop,
                            contentDescription = "Record session",
                            tint = AlertCoral,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(if (activeSessionId == null) "Rec Session" else "Stop Rec", maxLines = 1, softWrap = false)
                    }
                }
            }
        }

        // 2. Interactive 3D Phone Preview + Orientation Readout
        item {
            InstrumentCard(
                title = "3D Spatial Pose & Force Vectors",
                evidence = orientation.evidenceCategory,
                accentColor = TelemetryCyan,
                trailing = {
                    AssistChip(
                        onClick = { onNavigate(EnvironSection.SPATIAL) },
                        label = { Text("Expand 3D") },
                        modifier = Modifier.testTag("expand_3d_button")
                    )
                }
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(210.dp)
                ) {
                    SpatialPhone3DView(
                        orientation = orientation,
                        config = SpatialRenderConfig(
                            showDeviceAxes = true,
                            showGravityVector = true,
                            showMagneticVector = true,
                            showLinearAccelVector = true,
                            showCompassRing = true,
                            showMotionTrails = true
                        ),
                        modifier = Modifier.fillMaxSize()
                    )
                    Surface(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(8.dp),
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(
                            text = "P:${"%.0f".format(orientation.pitchDeg)}° R:${"%.0f".format(orientation.rollDeg)}° H:${"%.0f".format(orientation.headingDeg)}°",
                            style = MonoReadoutSmall,
                            color = TelemetryCyan,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "${orientation.sourceLabel} • Confidence ${(orientation.confidence * 100).toInt()}%",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        // 3. Natural-Language Environmental Intelligence Narrative
        item {
            val nar = narrative
            InstrumentCard(
                title = "Environmental Intelligence Narrative",
                evidence = nar?.evidenceCategory ?: EvidenceCategory.DERIVED,
                accentColor = TelemetryCyan,
                trailing = {
                    IconButton(
                        onClick = { narrativeExpanded = !narrativeExpanded },
                        modifier = Modifier.testTag("expand_narrative_button")
                    ) {
                        Icon(
                            if (narrativeExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                            contentDescription = "Toggle narrative details"
                        )
                    }
                }
            ) {
                if (nar == null) {
                    Text(
                        "Initializing environmental narrative...",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary,
                        maxLines = 2
                    )
                } else {
                    Text(
                        text = nar.headline,
                        style = MaterialTheme.typography.titleMedium,
                        color = TelemetryCyan,
                        maxLines = if (narrativeExpanded) Int.MAX_VALUE else 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = nar.observation,
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextPrimary,
                        maxLines = if (narrativeExpanded) Int.MAX_VALUE else 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = nar.interpretation,
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                        maxLines = if (narrativeExpanded) Int.MAX_VALUE else 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    AnimatedVisibility(visible = narrativeExpanded) {
                        Column(modifier = Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("Evidence: ${nar.evidence}", style = MonoReadoutSmall, color = NominalGreen)
                            Text("Confidence: ${(nar.confidence * 100).toInt()}%", style = MonoReadoutSmall, color = MagneticAmber)
                            Text("Alternatives: ${nar.alternatives.joinToString("; ")}", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                            Text("Limitations: ${nar.limitations.joinToString("; ")}", style = MaterialTheme.typography.bodySmall, color = TextMuted)
                        }
                    }
                }
            }
        }

        // 4. Key Telemetry Grid (Fixed height cards & non-wrapping tabular lines)
        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                InstrumentCard(
                    title = "Motion",
                    evidence = EvidenceCategory.MEASURED,
                    accentColor = TelemetryCyan,
                    modifier = Modifier
                        .weight(1f)
                        .height(140.dp),
                    trailing = {
                        IconButton(onClick = { onNavigate(EnvironSection.MOTION) }) {
                            Icon(Icons.Default.Sensors, contentDescription = "Open Motion Lab", tint = TelemetryCyan)
                        }
                    }
                ) {
                    Text(
                        text = "${"%.2f".format(orientation.linearAccelDevice.magnitude())} m/s²",
                        style = MonoReadoutMedium,
                        color = TextPrimary,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = "|ω| ${"%.2f".format(orientation.angularVelocityRadS.magnitude())} rad/s",
                        style = MonoReadoutSmall,
                        color = TextSecondary,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                InstrumentCard(
                    title = "Magnetic",
                    evidence = if (magnetic.available) EvidenceCategory.MEASURED else EvidenceCategory.UNKNOWN,
                    accentColor = MagneticAmber,
                    modifier = Modifier
                        .weight(1f)
                        .height(140.dp),
                    trailing = {
                        IconButton(onClick = { onNavigate(EnvironSection.MAGNETIC) }) {
                            Icon(Icons.Default.Explore, contentDescription = "Open Magnetic Lab", tint = MagneticAmber)
                        }
                    }
                ) {
                    Text(
                        text = if (magnetic.available) "${"%.1f".format(magnetic.totalMagnitudeUt)} µT" else "N/A",
                        style = MonoReadoutMedium,
                        color = if (magnetic.available) MagneticAmber else TextMuted,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = if (magnetic.available) "Δ ${"%+.1f".format(magnetic.orientationIndependentDeltaUt)} µT" else "No sensor",
                        style = MonoReadoutSmall,
                        color = TextSecondary,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                InstrumentCard(
                    title = "Frequency",
                    evidence = EvidenceCategory.DERIVED,
                    accentColor = AcousticViolet,
                    modifier = Modifier
                        .weight(1f)
                        .height(140.dp),
                    trailing = {
                        IconButton(onClick = { onNavigate(EnvironSection.FREQUENCY) }) {
                            Icon(Icons.Default.GraphicEq, contentDescription = "Open Frequency Lab", tint = AcousticViolet)
                        }
                    }
                ) {
                    val spec = freqState.spectrum
                    Text(
                        text = if (spec != null) "${"%.1f".format(spec.dominantFrequencyHz)} Hz" else "-- Hz",
                        style = MonoReadoutMedium,
                        color = AcousticViolet,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = if (spec != null) "Nyquist ${"%.0f".format(spec.nyquistHz)} Hz" else "Collecting...",
                        style = MonoReadoutSmall,
                        color = TextSecondary,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                InstrumentCard(
                    title = "Environment",
                    evidence = EvidenceCategory.MEASURED,
                    accentColor = NominalGreen,
                    modifier = Modifier
                        .weight(1f)
                        .height(140.dp),
                    trailing = {
                        IconButton(onClick = { onNavigate(EnvironSection.ENVIRONMENT) }) {
                            Icon(Icons.Default.CameraAlt, contentDescription = "Open Environment", tint = NominalGreen)
                        }
                    }
                ) {
                    Text(
                        text = environment.pressureHpa?.let { "${"%.1f".format(it)} hPa" }
                            ?: environment.illuminanceLux?.let { "${"%.0f".format(it)} lx" }
                            ?: "Thermal Only",
                        style = MonoReadoutMedium,
                        color = NominalGreen,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = environment.illuminanceLux?.let { "Light ${"%.0f".format(it)} lx" }
                            ?: "Bat ${"%.1f".format(environment.batteryTempC ?: 0f)}°C",
                        style = MonoReadoutSmall,
                        color = TextSecondary,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        // 4b. Microphone Acoustic Sensor & Analytics Suite Summary
        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                InstrumentCard(
                    title = "Microphone",
                    evidence = if (audio.isCapturing) EvidenceCategory.MEASURED else EvidenceCategory.UNKNOWN,
                    accentColor = AlertCoral,
                    modifier = Modifier
                        .weight(1f)
                        .height(140.dp),
                    trailing = {
                        IconButton(onClick = { onNavigate(EnvironSection.AUDIO) }) {
                            Icon(Icons.Default.Mic, contentDescription = "Open Audio Lab", tint = AlertCoral)
                        }
                    }
                ) {
                    Text(
                        text = if (audio.isCapturing) "${"%.1f".format(audio.relativeDbFs)} dBFS" else "Standby",
                        style = MonoReadoutMedium,
                        color = if (audio.isCapturing) AlertCoral else TextMuted,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = if (audio.isCapturing) {
                            "${"%.1f".format(audio.weightedDbaApprox)} dBA* • ${"%.0f".format(audio.dominantFrequencyHz)} Hz"
                        } else "${audio.hardwareMicCount} mic(s) ready",
                        style = MonoReadoutSmall,
                        color = TextSecondary,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                InstrumentCard(
                    title = "Analytics",
                    evidence = EvidenceCategory.DERIVED,
                    accentColor = TelemetryCyan,
                    modifier = Modifier
                        .weight(1f)
                        .height(140.dp),
                    trailing = {
                        IconButton(
                            onClick = { onNavigate(EnvironSection.ANALYTICS) },
                            modifier = Modifier.testTag("open_analytics_chip")
                        ) {
                            Icon(Icons.Default.QueryStats, contentDescription = "Open Analytics Suite", tint = TelemetryCyan)
                        }
                    }
                ) {
                    Text(
                        text = "${"%.0f".format(analytics.stationarityIndexPct)}% Stable",
                        style = MonoReadoutMedium,
                        color = TelemetryCyan,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = "Vib ${"%.2f".format(metrology.vibrationVelocityMmS)} mm/s • ${analytics.channelStats.size}ch",
                        style = MonoReadoutSmall,
                        color = TextSecondary,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        // 4c. Vibration Origin & Spatial Grid Survey Quick Summary
        item {
            InstrumentCard(
                title = "Vibration Origin & Spatial Grid Survey",
                evidence = EvidenceCategory.INFERRED,
                accentColor = MagneticAmber,
                trailing = {
                    AssistChip(
                        onClick = { onNavigate(EnvironSection.GRID_SURVEY) },
                        leadingIcon = { Icon(Icons.Default.GridOn, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        label = { Text("Grid Map", maxLines = 1, softWrap = false) },
                        modifier = Modifier.testTag("open_grid_survey_chip")
                    )
                }
            ) {
                FixedMetricRow(
                    label = "Vibration / Origin",
                    value = "${vibReport.stateLevel.label} • ${vibReport.originClass.label}",
                    valueColor = TelemetryCyan
                )
                FixedMetricRow(
                    label = "AC Microvib RMS / Vel",
                    value = "${"%.4f".format(vibReport.linearAcRmsMs2)} m/s² | ${"%.2f".format(vibReport.vibrationVelocityMmS)} mm/s",
                    valueColor = TextSecondary
                )
                FixedMetricRow(
                    label = "Grid Source Localization",
                    value = gridEst?.let { e ->
                        if (e.estimatedXMeters != null && e.estimatedYMeters != null && e.sampledCellCount >= 2) {
                            "(${"%.2f".format(e.estimatedXMeters)}, ${"%.2f".format(e.estimatedYMeters)}m) ${e.inferredSourceType}"
                        } else {
                            "${e.sampledCellCount}/${e.totalCellCount} cells recorded"
                        }
                    } ?: "Ready",
                    valueColor = NominalGreen
                )
                Spacer(Modifier.height(6.dp))
                OutlinedButton(
                    onClick = { onNavigate(EnvironSection.EXPERIMENTS) },
                    modifier = Modifier.fillMaxWidth().testTag("open_experiments_button")
                ) {
                    Icon(Icons.Default.Science, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Open Physics & Custom Experiments Lab", maxLines = 1, softWrap = false)
                }
            }
        }

        // 5. Sensor Health & Active Anomalies
        item {
            InstrumentCard(
                title = "Sensor Health & Active Anomalies",
                evidence = EvidenceCategory.DERIVED,
                accentColor = if (anomalies.isNotEmpty() || healthIssuesCount > 0) MagneticAmber else NominalGreen,
                trailing = {
                    AssistChip(
                        onClick = { onNavigate(EnvironSection.ANOMALIES) },
                        label = { Text("Inspect (${anomalies.size})", maxLines = 1, softWrap = false) },
                        modifier = Modifier.testTag("open_anomalies_button")
                    )
                }
            ) {
                FixedMetricRow("Sensor Health Alerts", "$healthIssuesCount", valueColor = if (healthIssuesCount > 0) MagneticAmber else NominalGreen)
                FixedMetricRow("Microphone Stream", if (audio.isCapturing) "ACTIVE" else "Idle", valueColor = if (audio.isCapturing) AlertCoral else TextMuted)
                Spacer(Modifier.height(6.dp))
                if (anomalies.isEmpty()) {
                    Text("No active statistical deviations beyond configured threshold.", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                } else {
                    anomalies.take(3).forEach { a ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 3.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                Text(a.sensorName, style = MaterialTheme.typography.bodyMedium, color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    "${"%.2f".format(a.peakValue)} ${a.unit} (${"%.1f".format(a.deviationScore)}σ)",
                                    style = MonoReadoutSmall,
                                    color = TextSecondary,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            SeverityBadge(a.severity)
                        }
                    }
                }
            }
        }

        // 6. Recent Events + Quick AI Question
        item {
            InstrumentCard(
                title = "Ask Scientific Analyst",
                evidence = EvidenceCategory.INFERRED,
                accentColor = TelemetryCyan,
                trailing = {
                    IconButton(onClick = { onNavigate(EnvironSection.TIMELINE) }) {
                        Icon(Icons.Default.Psychology, contentDescription = "Open Analyst & Timeline", tint = TelemetryCyan)
                    }
                }
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = quickQuestion,
                        onValueChange = { quickQuestion = it },
                        placeholder = { Text("What changed in the environment?") },
                        singleLine = true,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("overview_ai_input")
                    )
                    Button(
                        onClick = {
                            if (quickQuestion.isNotBlank()) {
                                vm.askAiAnalyst(quickQuestion)
                                quickQuestion = ""
                                onNavigate(EnvironSection.TIMELINE)
                            }
                        },
                        modifier = Modifier.testTag("overview_ai_send_button")
                    ) {
                        Text("Ask")
                    }
                }
                Spacer(Modifier.height(8.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("What changed?", "Why did magnetic field fluctuate?", "Explain frequencies").forEach { prompt ->
                        AssistChip(
                            onClick = {
                                vm.askAiAnalyst(prompt)
                                onNavigate(EnvironSection.TIMELINE)
                            },
                            label = { Text(prompt) }
                        )
                    }
                }
                if (timeline.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    Text("Latest Event: ${timeline.first().title} — ${timeline.first().detail}", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun Spatial3DScreen(vm: EnvironViewModel) {
    val orientation by vm.orientation.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()

    var showAxes by remember { mutableStateOf(true) }
    var showGravity by remember { mutableStateOf(true) }
    var showMagnetic by remember { mutableStateOf(true) }
    var showLinearAccel by remember { mutableStateOf(true) }
    var showCompass by remember { mutableStateOf(true) }
    var showTrails by remember { mutableStateOf(true) }
    var orthoMode by remember { mutableStateOf(false) }
    var frozen by remember { mutableStateOf(false) }
    var comparisonQuat by remember { mutableStateOf<Quat?>(null) }
    var resetToken by remember { mutableIntStateOf(0) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("spatial_3d_screen"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            InstrumentCard(
                title = "Real-Time 3D Spatial Observatory",
                evidence = EvidenceCategory.DERIVED,
                accentColor = TelemetryCyan,
                trailing = {
                    IconButton(
                        onClick = { resetToken++ },
                        modifier = Modifier.testTag("reset_camera_button")
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = "Reset 3D camera")
                    }
                }
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(330.dp)
                ) {
                    SpatialPhone3DView(
                        orientation = orientation,
                        config = SpatialRenderConfig(
                            showDeviceAxes = showAxes,
                            showGravityVector = showGravity,
                            showMagneticVector = showMagnetic,
                            showLinearAccelVector = showLinearAccel,
                            showCompassRing = showCompass,
                            showMotionTrails = showTrails,
                            orthographicMode = orthoMode,
                            freezeFrame = frozen,
                            comparisonQuat = comparisonQuat,
                            cameraResetToken = resetToken
                        ),
                        modifier = Modifier.fillMaxSize()
                    )
                    Surface(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(8.dp),
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(
                            text = "1-finger drag: Orbit • Pinch: Zoom • ${if (orthoMode) "Orthographic" else "Perspective"}",
                            style = MonoReadoutSmall,
                            color = TextSecondary,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(selected = showAxes, onClick = { showAxes = !showAxes }, label = { Text("Axes XYZ") })
                    FilterChip(selected = showGravity, onClick = { showGravity = !showGravity }, label = { Text("Gravity") })
                    FilterChip(selected = showMagnetic, onClick = { showMagnetic = !showMagnetic }, label = { Text("Magnetic") })
                    FilterChip(selected = showLinearAccel, onClick = { showLinearAccel = !showLinearAccel }, label = { Text("Accel") })
                    FilterChip(selected = showCompass, onClick = { showCompass = !showCompass }, label = { Text("Compass") })
                    FilterChip(selected = showTrails, onClick = { showTrails = !showTrails }, label = { Text("Trails") })
                    FilterChip(selected = orthoMode, onClick = { orthoMode = !orthoMode }, label = { Text("Ortho") })
                    FilterChip(selected = frozen, onClick = { frozen = !frozen }, label = { Text(if (frozen) "Frozen" else "Freeze") })
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = {
                            comparisonQuat = if (comparisonQuat == null) orientation.quaternion else null
                        },
                        modifier = Modifier.testTag("compare_pose_button")
                    ) {
                        Text(if (comparisonQuat == null) "Pin Ghost Pose" else "Clear Ghost")
                    }
                    OutlinedButton(
                        onClick = { vm.sensorManager.fusionEngine.resetDeadReckoning() },
                        modifier = Modifier.testTag("reset_dr_button")
                    ) {
                        Text("Zero Displacement")
                    }
                }
            }
        }

        item {
            InstrumentCard(
                title = "Sensor Fusion & Coordinate Readout (Device -> World ENU)",
                evidence = EvidenceCategory.DERIVED,
                accentColor = TelemetryCyan
            ) {
                FixedMetricRow(
                    label = "Pitch / Roll / Yaw",
                    value = "${"%.1f".format(orientation.pitchDeg)}° / ${"%.1f".format(orientation.rollDeg)}° / ${"%.1f".format(orientation.yawDeg)}°",
                    valueColor = TextPrimary
                )
                FixedMetricRow(
                    label = "Compass Heading & Inclination",
                    value = "${"%.1f".format(orientation.headingDeg)}° | ${"%.1f".format(orientation.magneticInclinationDeg)}°" +
                        (orientation.magneticDeclinationDeg?.let { " (${"%+.1f".format(it)}°)" } ?: ""),
                    valueColor = MagneticAmber
                )
                FixedMetricRow(
                    label = "World Gravity (ENU m/s²)",
                    value = "${"%.2f".format(orientation.gravityWorld.x)}, ${"%.2f".format(orientation.gravityWorld.y)}, ${"%.2f".format(orientation.gravityWorld.z)}",
                    valueColor = NominalGreen
                )
                FixedMetricRow(
                    label = "World Linear Accel (m/s²)",
                    value = "${"%.2f".format(orientation.linearAccelWorld.x)}, ${"%.2f".format(orientation.linearAccelWorld.y)}, ${"%.2f".format(orientation.linearAccelWorld.z)}",
                    valueColor = TelemetryCyan
                )
                FixedMetricRow(
                    label = "Angular Rate ω (rad/s)",
                    value = "${"%.2f".format(orientation.angularVelocityRadS.x)}, ${"%.2f".format(orientation.angularVelocityRadS.y)}, ${"%.2f".format(orientation.angularVelocityRadS.z)}",
                    valueColor = TextSecondary
                )
                FixedMetricRow(
                    label = "Est. Gyro Bias (rad/s)",
                    value = "${"%.3f".format(orientation.gyroBiasRadS.x)}, ${"%.3f".format(orientation.gyroBiasRadS.y)}, ${"%.3f".format(orientation.gyroBiasRadS.z)}",
                    valueColor = TextMuted
                )
                Spacer(Modifier.height(8.dp))
                Text("Fusion Algorithm:", style = MaterialTheme.typography.labelMedium, color = TextSecondary)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    FusionAlgorithm.entries.forEach { algo ->
                        FilterChip(
                            selected = settings.fusionAlgorithm == algo,
                            onClick = { vm.setFusionAlgorithm(algo) },
                            label = { Text(algo.label) }
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Limitation: Single-point observations cannot reconstruct an external 3D vector field; arrows show vectors measured at the device location only.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted
                )
            }
        }
    }
}
