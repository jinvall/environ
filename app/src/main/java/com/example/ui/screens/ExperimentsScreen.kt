package com.example.ui.screens

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Science
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.model.ActiveExperimentState
import com.example.core.model.BuiltinExperimentType
import com.example.core.model.CustomExperimentConfig
import com.example.core.model.EvidenceCategory
import com.example.core.model.ExperimentAnalysisMode
import com.example.core.model.ExperimentCategory
import com.example.core.model.ExperimentRunStatus
import com.example.core.model.StopwatchPhase
import com.example.core.model.WaveformType
import com.example.core.sensor.SignalChannel
import com.example.ui.EnvironViewModel
import com.example.ui.charts.ChartSeries
import com.example.ui.charts.FixedMetricCell
import com.example.ui.charts.FixedMetricRow
import com.example.ui.charts.InstrumentCard
import com.example.ui.charts.MultiChannelWaveformChart
import com.example.ui.charts.PhaseScatterChart
import com.example.ui.theme.AcousticViolet
import com.example.ui.theme.AlertCoral
import com.example.ui.theme.MagneticAmber
import com.example.ui.theme.MonoReadoutMedium
import com.example.ui.theme.MonoReadoutSmall
import com.example.ui.theme.NominalGreen
import com.example.ui.theme.TelemetryCyan
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ExperimentsScreen(vm: EnvironViewModel) {
    val activeExp by vm.activeExperiment.collectAsStateWithLifecycle()
    val customExps by vm.customExperiments.collectAsStateWithLifecycle()
    val savedRuns by vm.experimentRuns.collectAsStateWithLifecycle()
    val toneState by vm.toneGeneratorState.collectAsStateWithLifecycle()
    val audio by vm.audio.collectAsStateWithLifecycle()
    val lastExport by vm.lastExportResult.collectAsStateWithLifecycle()

    var showRunnerTab by remember { mutableStateOf(false) }
    var selectedCategory by remember { mutableStateOf<ExperimentCategory?>(null) }
    var editingCustom by remember { mutableStateOf<CustomExperimentConfig?>(null) }
    var showCustomBuilder by remember { mutableStateOf(false) }
    var showImportDialog by remember { mutableStateOf(false) }
    var importJsonText by remember { mutableStateOf("") }

    val listState = rememberLazyListState()
    LaunchedEffect(showRunnerTab) {
        listState.scrollToItem(0)
    }

    val coroutineScope = rememberCoroutineScope()
    val micPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) vm.startAudioCapture()
    }

    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .testTag("experiments_screen"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 1. Header & Mode Switch (Library vs Runner)
        item {
            InstrumentCard(
                title = "Physics & Custom Experiments Lab",
                evidence = EvidenceCategory.DERIVED,
                accentColor = TelemetryCyan,
                trailing = {
                    AssistChip(
                        onClick = {
                            editingCustom = null
                            showCustomBuilder = true
                        },
                        leadingIcon = { Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        label = { Text("New Custom", maxLines = 1, softWrap = false) },
                        modifier = Modifier.testTag("create_custom_experiment_button")
                    )
                }
            ) {
                if (!showRunnerTab) {
                    Text(
                        text = "Real-time phyphox-style physics modules powered by hardware IMU, magnetometer, barometer, optical & audio streams.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                    Spacer(Modifier.height(8.dp))
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = !showRunnerTab,
                        onClick = { showRunnerTab = false },
                        leadingIcon = { Icon(Icons.Default.Science, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        label = { Text("Library (${BuiltinExperimentType.entries.size + customExps.size})", maxLines = 1, softWrap = false) },
                        modifier = Modifier.weight(1f).testTag("experiments_library_tab")
                    )
                    FilterChip(
                        selected = showRunnerTab,
                        onClick = { showRunnerTab = true },
                        leadingIcon = { Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        label = { Text("Runner: ${activeExp.activeTitle.take(14)}", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) },
                        modifier = Modifier.weight(1f).testTag("experiments_runner_tab")
                    )
                }
            }
        }

        if (!showRunnerTab) {
            // Category filter strip
            item {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    FilterChip(
                        selected = selectedCategory == null,
                        onClick = { selectedCategory = null },
                        label = { Text("All", maxLines = 1, softWrap = false) }
                    )
                    ExperimentCategory.entries.forEach { cat ->
                        FilterChip(
                            selected = selectedCategory == cat,
                            onClick = { selectedCategory = cat },
                            label = { Text(cat.label, maxLines = 1, softWrap = false) }
                        )
                    }
                }
            }

            // Custom Experiments Section
            if (selectedCategory == null || selectedCategory == ExperimentCategory.CUSTOM) {
                item {
                    InstrumentCard(
                        title = "Custom Experiments (${customExps.size})",
                        evidence = EvidenceCategory.MEASURED,
                        accentColor = AcousticViolet,
                        trailing = {
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                IconButton(
                                    onClick = { showImportDialog = true },
                                    modifier = Modifier.testTag("import_custom_json_button")
                                ) {
                                    Icon(Icons.Default.FileUpload, contentDescription = "Import Custom Experiment JSON", tint = TelemetryCyan)
                                }
                            }
                        }
                    ) {
                        if (customExps.isEmpty()) {
                            Text(
                                text = "No custom experiments yet. Tap 'New Custom' to wire sensors, transforms, thresholds & audio tones.",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary
                            )
                        } else {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                customExps.forEach { cfg ->
                                    Surface(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                vm.selectCustomExperiment(cfg)
                                                showRunnerTab = true
                                            }
                                            .testTag("custom_exp_card_${cfg.id}"),
                                        shape = RoundedCornerShape(8.dp),
                                        color = MaterialTheme.colorScheme.surface,
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(10.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                                Text(
                                                    text = cfg.name,
                                                    style = MaterialTheme.typography.titleSmall,
                                                    color = AcousticViolet,
                                                    maxLines = 1,
                                                    softWrap = false,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Text(
                                                    text = "${cfg.analysisMode.label} • ${cfg.channelAName}" +
                                                        (cfg.channelBName?.let { " vs $it" } ?: ""),
                                                    style = MonoReadoutSmall,
                                                    color = TextSecondary,
                                                    maxLines = 1,
                                                    softWrap = false,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                IconButton(onClick = {
                                                    editingCustom = cfg
                                                    showCustomBuilder = true
                                                }) {
                                                    Icon(Icons.Default.Edit, contentDescription = "Edit custom experiment", tint = TextSecondary, modifier = Modifier.size(18.dp))
                                                }
                                                IconButton(onClick = {
                                                    vm.saveCustomExperimentConfig(cfg.copy(id = 0L, name = "${cfg.name} Copy"))
                                                }) {
                                                    Icon(Icons.Default.ContentCopy, contentDescription = "Duplicate custom experiment", tint = TextSecondary, modifier = Modifier.size(18.dp))
                                                }
                                                IconButton(onClick = { vm.exportCustomExperimentDefinition(cfg) }) {
                                                    Icon(Icons.Default.Download, contentDescription = "Export JSON", tint = TelemetryCyan, modifier = Modifier.size(18.dp))
                                                }
                                                IconButton(onClick = { vm.deleteCustomExperiment(cfg.id) }) {
                                                    Icon(Icons.Default.Delete, contentDescription = "Delete custom experiment", tint = AlertCoral, modifier = Modifier.size(18.dp))
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Built-in Phyphox Presets
            val visiblePresets = BuiltinExperimentType.entries.filter {
                selectedCategory == null || it.category == selectedCategory
            }
            if (visiblePresets.isNotEmpty()) {
                item {
                    Text(
                        text = "BUILT-IN PHYSICS EXPERIMENTS (${visiblePresets.size})",
                        style = MaterialTheme.typography.titleSmall,
                        color = TelemetryCyan,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }
                items(visiblePresets, key = { it.id }) { preset ->
                    val accent = categoryColor(preset.category)
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                vm.selectBuiltinExperiment(preset)
                                showRunnerTab = true
                            }
                            .testTag("builtin_exp_${preset.id}"),
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                Text(
                                    text = preset.title,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = accent,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = preset.subtitle,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextSecondary,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${preset.category.label} • ${preset.formulaHint}",
                                    style = MonoReadoutSmall,
                                    color = TextMuted,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Icon(
                                Icons.Default.PlayArrow,
                                contentDescription = "Open ${preset.title}",
                                tint = accent
                            )
                        }
                    }
                }
            }
        } else {
            // ACTIVE EXPERIMENT RUNNER
            item {
                InstrumentCard(
                    title = activeExp.activeTitle,
                    evidence = EvidenceCategory.DERIVED,
                    accentColor = when (activeExp.status) {
                        ExperimentRunStatus.RUNNING -> NominalGreen
                        ExperimentRunStatus.COUNTDOWN -> MagneticAmber
                        ExperimentRunStatus.PAUSED -> AlertCoral
                        else -> TelemetryCyan
                    }
                ) {
                    Text(
                        text = activeExp.activeSubtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                    Spacer(Modifier.height(6.dp))
                    FixedMetricRow(
                        label = "State / Timer",
                        value = when (activeExp.status) {
                            ExperimentRunStatus.COUNTDOWN -> "Arming ${"%.1f".format(activeExp.countdownRemainingSec)}s"
                            else -> "${activeExp.status.label} • ${"%.2f".format(activeExp.elapsedSec)}s (${activeExp.samples.size} pts)"
                        },
                        valueColor = if (activeExp.status == ExperimentRunStatus.RUNNING) NominalGreen else TelemetryCyan
                    )
                    Text(
                        text = activeExp.statusDetail,
                        style = MonoReadoutSmall,
                        color = MagneticAmber,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(10.dp))

                    // Primary Transport Controls
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val isRunningOrCountdown = activeExp.status == ExperimentRunStatus.RUNNING ||
                            activeExp.status == ExperimentRunStatus.COUNTDOWN
                        Button(
                            onClick = {
                                if (isRunningOrCountdown) vm.pauseExperiment() else vm.startOrResumeExperiment()
                            },
                            modifier = Modifier.weight(1f).testTag("experiment_play_pause_button"),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (isRunningOrCountdown) MagneticAmber else NominalGreen
                            )
                        ) {
                            Icon(
                                if (isRunningOrCountdown) Icons.Default.Pause else Icons.Default.PlayArrow,
                                contentDescription = if (isRunningOrCountdown) "Pause experiment" else "Start experiment",
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = when {
                                    isRunningOrCountdown -> "Pause"
                                    activeExp.status == ExperimentRunStatus.PAUSED -> "Resume"
                                    else -> "Start"
                                },
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                        OutlinedButton(
                            onClick = { vm.stopExperimentRun(keepSamples = false) },
                            modifier = Modifier.weight(1f).testTag("experiment_clear_button")
                        ) {
                            Icon(Icons.Default.Refresh, contentDescription = "Clear experiment", modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Clear", maxLines = 1, softWrap = false)
                        }
                    }

                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = { vm.saveActiveExperimentRunToHistory() },
                            enabled = activeExp.samples.isNotEmpty(),
                            modifier = Modifier.weight(1f).testTag("experiment_save_run_button")
                        ) {
                            Icon(Icons.Default.Save, contentDescription = "Save run", modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Save Run", maxLines = 1, softWrap = false)
                        }
                        OutlinedButton(
                            onClick = { vm.exportActiveExperimentCsv() },
                            enabled = activeExp.samples.isNotEmpty(),
                            modifier = Modifier.weight(1f).testTag("experiment_export_csv_button")
                        ) {
                            Icon(Icons.Default.Download, contentDescription = "Export CSV", modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Export CSV", maxLines = 1, softWrap = false)
                        }
                    }

                    if (lastExport != null) {
                        Spacer(Modifier.height(6.dp))
                        AssistChip(
                            onClick = { vm.shareLastExport() },
                            leadingIcon = { Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp)) },
                            label = { Text("Share ${lastExport?.file?.name}", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) }
                        )
                    }

                    Spacer(Modifier.height(8.dp))
                    Text("Start Delay & Capture Window:", style = MaterialTheme.typography.labelMedium, color = TextSecondary)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        listOf(0, 3, 5, 10).forEach { d ->
                            FilterChip(
                                selected = activeExp.startDelaySec == d,
                                onClick = { vm.setExperimentTiming(d, activeExp.targetDurationSec) },
                                leadingIcon = { Icon(Icons.Default.Timer, contentDescription = null, modifier = Modifier.size(14.dp)) },
                                label = { Text(if (d == 0) "0s delay" else "${d}s delay", maxLines = 1, softWrap = false) }
                            )
                        }
                        listOf(0, 5, 10, 30).forEach { dur ->
                            FilterChip(
                                selected = activeExp.targetDurationSec == dur,
                                onClick = { vm.setExperimentTiming(activeExp.startDelaySec, dur) },
                                label = { Text(if (dur == 0) "Continuous" else "${dur}s run", maxLines = 1, softWrap = false) }
                            )
                        }
                    }
                }
            }

            // Mic Permission prompt if needed
            val needsMic = (activeExp.selectedBuiltin?.requiresMic == true) ||
                (activeExp.selectedCustom?.channelAName?.startsWith("MICROPHONE") == true) ||
                (activeExp.selectedCustom?.channelBName?.startsWith("MICROPHONE") == true)
            if (needsMic && !audio.isCapturing) {
                item {
                    InstrumentCard(
                        title = "Acoustic Sensor Activation Required",
                        evidence = EvidenceCategory.UNKNOWN,
                        accentColor = AlertCoral
                    ) {
                        Button(
                            onClick = {
                                if (audio.hasPermission) vm.startAudioCapture()
                                else micPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            },
                            modifier = Modifier.fillMaxWidth().testTag("experiment_enable_mic_button")
                        ) {
                            Icon(Icons.Default.Mic, contentDescription = "Enable Microphone", modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (audio.hasPermission) "Start Live Microphone Capture" else "Grant & Start Microphone", maxLines = 1, softWrap = false)
                        }
                    }
                }
            }

            // Experiment-specific Parameters & Tools Card
            item {
                ExperimentParametersCard(
                    activeExp = activeExp,
                    toneState = toneState,
                    vm = vm,
                    onToggleTone = {
                        if (toneState.isPlaying) vm.toneGenerator.stop()
                        else vm.toneGenerator.start(coroutineScope)
                    }
                )
            }

            // Live Scorecard Grid (strict non-wrapping cells)
            item {
                InstrumentCard(
                    title = "Derived Physics Readouts",
                    evidence = EvidenceCategory.DERIVED,
                    accentColor = NominalGreen,
                    modifier = Modifier.testTag("experiment_scorecard_card")
                ) {
                    val items = activeExp.metrics
                    if (items.isEmpty()) {
                        Text(
                            text = "Start experiment to calculate physical quantities.",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextMuted
                        )
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            items.chunked(2).forEach { pair ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    pair.forEach { m ->
                                        FixedMetricCell(
                                            label = m.label,
                                            value = "${m.value} ${m.unit}".trim(),
                                            valueColor = TelemetryCyan,
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }
            }

            // Real-Time Graphs Card
            item {
                InstrumentCard(
                    title = "Experiment Plots & Graphs",
                    evidence = EvidenceCategory.MEASURED,
                    accentColor = AcousticViolet,
                    modifier = Modifier.testTag("experiment_plots_card")
                ) {
                    val useScatter = activeExp.selectedBuiltin == BuiltinExperimentType.CENTRIPETAL_ACCEL ||
                        activeExp.selectedCustom?.analysisMode == ExperimentAnalysisMode.XY_SCATTER_REGRESSION

                    if (useScatter) {
                        PhaseScatterChart(
                            points = activeExp.xyPoints,
                            slope = activeExp.regressionSlope,
                            intercept = activeExp.regressionIntercept,
                            labelA = if (activeExp.selectedCustom != null) activeExp.selectedCustom!!.channelAName else "ω² (rad/s)²",
                            labelB = if (activeExp.selectedCustom != null) (activeExp.selectedCustom!!.channelBName ?: "Y") else "|a_lin| m/s²"
                        )
                        Spacer(Modifier.height(10.dp))
                    }

                    val chartSeries = buildList {
                        if (activeExp.primarySeries.size >= 2) {
                            add(ChartSeries("Primary", TelemetryCyan, activeExp.primarySeries))
                        }
                        if (activeExp.secondarySeries.size >= 2) {
                            add(ChartSeries("Secondary", MagneticAmber, activeExp.secondarySeries))
                        }
                    }
                    MultiChannelWaveformChart(
                        series = chartSeries,
                        unit = activeExp.selectedCustom?.unitLabel ?: "units"
                    )

                    if (activeExp.derivedCurve.size >= 4) {
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = if (activeExp.selectedBuiltin == BuiltinExperimentType.AUDIO_AUTOCORRELATION ||
                                activeExp.selectedCustom?.analysisMode == ExperimentAnalysisMode.PERIOD_AUTOCORRELATION
                            ) "Normalized Autocorrelation R(τ)" else "Processed / Derived Output",
                            style = MaterialTheme.typography.labelMedium,
                            color = NominalGreen
                        )
                        Spacer(Modifier.height(4.dp))
                        MultiChannelWaveformChart(
                            series = listOf(ChartSeries("Derived", NominalGreen, activeExp.derivedCurve)),
                            unit = activeExp.selectedCustom?.unitLabel ?: "norm"
                        )
                    }
                }
            }
        }

        // Saved Experiment Runs Archive
        item {
            InstrumentCard(
                title = "Saved Experiment Runs (${savedRuns.size})",
                evidence = EvidenceCategory.MEASURED,
                accentColor = TelemetryCyan
            ) {
                if (savedRuns.isEmpty()) {
                    Text(
                        text = "No experiment runs archived yet. Capture an experiment and tap 'Save Run'.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextMuted
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        savedRuns.take(10).forEach { run ->
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                        Text(
                                            text = run.experimentName + if (run.isCustom) " (Custom)" else "",
                                            style = MaterialTheme.typography.titleSmall,
                                            color = TextPrimary,
                                            maxLines = 1,
                                            softWrap = false,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "${"%.1f".format(run.durationSec)}s • ${run.sampleCount} pts • ${run.metricsPipe}",
                                            style = MonoReadoutSmall,
                                            color = TextSecondary,
                                            maxLines = 1,
                                            softWrap = false,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    IconButton(onClick = { vm.deleteExperimentRun(run.id) }) {
                                        Icon(Icons.Default.Delete, contentDescription = "Delete run", tint = AlertCoral, modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCustomBuilder) {
        CustomExperimentBuilderDialog(
            initial = editingCustom,
            onDismiss = { showCustomBuilder = false },
            onSave = { config ->
                vm.saveCustomExperimentConfig(config)
                showCustomBuilder = false
                showRunnerTab = true
            }
        )
    }

    if (showImportDialog) {
        AlertDialog(
            onDismissRequest = { showImportDialog = false },
            title = { Text("Import Custom Experiment JSON") },
            text = {
                OutlinedTextField(
                    value = importJsonText,
                    onValueChange = { importJsonText = it },
                    label = { Text("Paste experiment JSON definition") },
                    minLines = 4,
                    maxLines = 8,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(onClick = {
                    if (vm.importCustomExperimentJson(importJsonText)) {
                        importJsonText = ""
                        showImportDialog = false
                        showRunnerTab = true
                    }
                }) { Text("Import & Open") }
            },
            dismissButton = {
                TextButton(onClick = { showImportDialog = false }) { Text("Cancel") }
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ExperimentParametersCard(
    activeExp: ActiveExperimentState,
    toneState: com.example.core.model.ToneGeneratorState,
    vm: EnvironViewModel,
    onToggleTone: () -> Unit
) {
    val builtin = activeExp.selectedBuiltin
    if (builtin == null) {
        val custom = activeExp.selectedCustom ?: return
        InstrumentCard(
            title = "Custom Pipeline Parameters",
            evidence = EvidenceCategory.DERIVED,
            accentColor = AcousticViolet
        ) {
            FixedMetricRow("Channel A", custom.channelAName, valueColor = TelemetryCyan)
            FixedMetricRow("Channel B", custom.channelBName ?: "None", valueColor = MagneticAmber)
            FixedMetricRow("Analysis Mode", custom.analysisMode.label, valueColor = NominalGreen)
            FixedMetricRow("Calibration", "y = ${custom.gain}x ${"%+.2f".format(custom.offset)} (${custom.unitLabel})", valueColor = TextSecondary)
            if (custom.toneEnabled) {
                FixedMetricRow("Audio Stimulus", "${custom.toneWaveform.label} @ ${custom.toneFreqHz.toInt()} Hz", valueColor = AcousticViolet)
            }
        }
        return
    }

    InstrumentCard(
        title = "Experiment Controls & Calibration",
        evidence = EvidenceCategory.DERIVED,
        accentColor = MagneticAmber
    ) {
        when (builtin) {
            BuiltinExperimentType.PENDULUM -> {
                FixedMetricRow("Pendulum Length L", "${"%.2f".format(activeExp.pendulumLengthM)} m", valueColor = TelemetryCyan)
                Slider(
                    value = activeExp.pendulumLengthM,
                    onValueChange = { vm.updateExperimentParameters(pendulumLengthM = it) },
                    valueRange = 0.1f..3.0f
                )
                Text("Suspend or swing phone gently on a known length L to measure period T and g = 4π²L/T².", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
            }

            BuiltinExperimentType.SPRING_OSCILLATOR -> {
                FixedMetricRow("Suspended Mass m", "${"%.2f".format(activeExp.springMassKg)} kg", valueColor = TelemetryCyan)
                Slider(
                    value = activeExp.springMassKg,
                    onValueChange = { vm.updateExperimentParameters(springMassKg = it) },
                    valueRange = 0.05f..2.5f
                )
                Text("Attach device to spring/elastic band and oscillate vertically to solve f₀, ζ, and stiffness k.", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
            }

            BuiltinExperimentType.DOPPLER_EFFECT -> {
                FixedMetricRow("Emitted Base Freq f₀", "${"%.0f".format(activeExp.dopplerBaseFreqHz)} Hz", valueColor = TelemetryCyan)
                Slider(
                    value = activeExp.dopplerBaseFreqHz,
                    onValueChange = { vm.updateExperimentParameters(dopplerBaseFreqHz = it) },
                    valueRange = 200f..5000f
                )
                Text("Tracks acoustic FFT peak relative to base tone f₀. Optionally run a moving sound source.", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
            }

            BuiltinExperimentType.ACOUSTIC_STOPWATCH -> {
                FixedMetricRow("Trigger Threshold", "${"%.0f".format(activeExp.acousticThresholdDbFs)} dBFS", valueColor = AlertCoral)
                Slider(
                    value = activeExp.acousticThresholdDbFs,
                    onValueChange = { vm.updateExperimentParameters(acousticThresholdDbFs = it) },
                    valueRange = -50f..-5f
                )
                FixedMetricRow("Stopwatch Phase", activeExp.stopwatchPhase.label, valueColor = TelemetryCyan)
                Spacer(Modifier.height(6.dp))
                OutlinedButton(
                    onClick = { vm.resetAcousticStopwatch() },
                    modifier = Modifier.fillMaxWidth().testTag("reset_stopwatch_button")
                ) {
                    Text("Re-Arm Acoustic Trigger", maxLines = 1, softWrap = false)
                }
            }

            BuiltinExperimentType.TONE_AND_CHIRP_GEN -> {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    WaveformType.entries.forEach { wf ->
                        FilterChip(
                            selected = toneState.waveform == wf,
                            onClick = { vm.toneGenerator.updateConfig(waveform = wf) },
                            label = { Text(wf.label, maxLines = 1, softWrap = false) }
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                FixedMetricRow("Frequency", "${"%.0f".format(toneState.frequencyHz)} Hz", valueColor = TelemetryCyan)
                Slider(
                    value = toneState.frequencyHz,
                    onValueChange = { vm.toneGenerator.updateConfig(frequencyHz = it) },
                    valueRange = 50f..6000f
                )
                if (toneState.waveform == WaveformType.CHIRP) {
                    FixedMetricRow("Chirp Sweep End", "${"%.0f".format(toneState.sweepEndHz)} Hz", valueColor = MagneticAmber)
                    Slider(
                        value = toneState.sweepEndHz,
                        onValueChange = { vm.toneGenerator.updateConfig(sweepEndHz = it) },
                        valueRange = 100f..8000f
                    )
                }
                FixedMetricRow("Output Gain", "${(toneState.amplitude * 100).toInt()}%", valueColor = NominalGreen)
                Slider(
                    value = toneState.amplitude,
                    onValueChange = { vm.toneGenerator.updateConfig(amplitude = it) },
                    valueRange = 0.05f..1.0f
                )
                Button(
                    onClick = onToggleTone,
                    modifier = Modifier.fillMaxWidth().testTag("tone_generator_toggle_button"),
                    colors = ButtonDefaults.buttonColors(containerColor = if (toneState.isPlaying) AlertCoral else NominalGreen)
                ) {
                    Icon(Icons.AutoMirrored.Filled.VolumeUp, contentDescription = "Toggle audio generator", modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (toneState.isPlaying) "Stop Audio Signal" else "Play Audio Signal", maxLines = 1, softWrap = false)
                }
            }

            BuiltinExperimentType.INCLINATION_CLINOMETER -> {
                FixedMetricRow("Zero Offset", "P:${"%+.1f".format(activeExp.clinometerZeroPitchDeg)}° R:${"%+.1f".format(activeExp.clinometerZeroRollDeg)}°")
                Spacer(Modifier.height(6.dp))
                Button(
                    onClick = { vm.zeroClinometerReference() },
                    modifier = Modifier.fillMaxWidth().testTag("zero_clinometer_button")
                ) {
                    Text("Set Current Angle as 0.0° Reference", maxLines = 1, softWrap = false)
                }
            }

            BuiltinExperimentType.MAGNETIC_OPTICAL_GATE -> {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = !activeExp.gateUseOptical,
                        onClick = { vm.updateExperimentParameters(gateUseOptical = false, gateThresholdValue = 65f) },
                        label = { Text("Magnetic (µT)", maxLines = 1, softWrap = false) },
                        modifier = Modifier.weight(1f)
                    )
                    FilterChip(
                        selected = activeExp.gateUseOptical,
                        onClick = { vm.updateExperimentParameters(gateUseOptical = true, gateThresholdValue = 120f) },
                        label = { Text("Optical (lx)", maxLines = 1, softWrap = false) },
                        modifier = Modifier.weight(1f)
                    )
                }
                Spacer(Modifier.height(6.dp))
                val unit = if (activeExp.gateUseOptical) "lx" else "µT"
                FixedMetricRow("Gate Threshold", "${"%.0f".format(activeExp.gateThresholdValue)} $unit", valueColor = MagneticAmber)
                Slider(
                    value = activeExp.gateThresholdValue,
                    onValueChange = { vm.updateExperimentParameters(gateThresholdValue = it) },
                    valueRange = if (activeExp.gateUseOptical) 10f..1500f else 30f..350f
                )
            }

            BuiltinExperimentType.AUDIO_AUTOCORRELATION -> {
                Text("Tracks fundamental frequency f₀ & cycle period T even on complex harmonic voices/instruments.", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
            }

            BuiltinExperimentType.CENTRIPETAL_ACCEL -> {
                Text("Place phone on a rotating turntable or swing smoothly; slope of |a| vs ω² yields effective radius r (m).", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
            }

            BuiltinExperimentType.ELEVATOR_VERTICAL -> {
                Text("Barometer baseline is zeroed at experiment Start to track floor elevation Δh and vertical velocity v_z.", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CustomExperimentBuilderDialog(
    initial: CustomExperimentConfig?,
    onDismiss: () -> Unit,
    onSave: (CustomExperimentConfig) -> Unit
) {
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var description by remember { mutableStateOf(initial?.description ?: "") }
    var unitLabel by remember { mutableStateOf(initial?.unitLabel ?: "m/s²") }
    var selectedChannelA by remember {
        mutableStateOf(
            runCatching { SignalChannel.valueOf(initial?.channelAName ?: "LINEAR_ACCEL_MAG") }
                .getOrDefault(SignalChannel.LINEAR_ACCEL_MAG)
        )
    }
    var selectedChannelB by remember {
        mutableStateOf(
            initial?.channelBName?.let { n -> runCatching { SignalChannel.valueOf(n) }.getOrNull() }
        )
    }
    var analysisMode by remember { mutableStateOf(initial?.analysisMode ?: ExperimentAnalysisMode.RAW_TIME_SERIES) }
    var gainText by remember { mutableStateOf((initial?.gain ?: 1f).toString()) }
    var offsetText by remember { mutableStateOf((initial?.offset ?: 0f).toString()) }
    var thresholdText by remember { mutableStateOf((initial?.threshold ?: 1.5f).toString()) }
    var delaySec by remember { mutableIntStateOf(initial?.startDelaySec ?: 0) }
    var durationSec by remember { mutableIntStateOf(initial?.durationSec ?: 0) }
    var toneEnabled by remember { mutableStateOf(initial?.toneEnabled ?: false) }
    var toneFreqHz by remember { mutableFloatStateOf(initial?.toneFreqHz ?: 440f) }

    val commonChannels = listOf(
        SignalChannel.LINEAR_ACCEL_MAG,
        SignalChannel.ACCEL_MAG,
        SignalChannel.ACCEL_X,
        SignalChannel.ACCEL_Y,
        SignalChannel.ACCEL_Z,
        SignalChannel.GYRO_MAG,
        SignalChannel.MAG_TOTAL,
        SignalChannel.PRESSURE,
        SignalChannel.LUX,
        SignalChannel.MICROPHONE_DBFS
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "Create Custom Experiment" else "Edit Custom Experiment") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Experiment Name") },
                    placeholder = { Text("e.g., Resonance Sweep") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("custom_exp_name_input")
                )
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("Notes / Hypothesis") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Text("Primary Sensor Channel A:", style = MaterialTheme.typography.labelMedium, color = TelemetryCyan)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    commonChannels.forEach { ch ->
                        FilterChip(
                            selected = selectedChannelA == ch,
                            onClick = {
                                selectedChannelA = ch
                                unitLabel = ch.unit
                            },
                            label = { Text(ch.label.substringBefore(" ("), maxLines = 1, softWrap = false) }
                        )
                    }
                }
                Text("Optional Channel B (for X-Y Scatter):", style = MaterialTheme.typography.labelMedium, color = MagneticAmber)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    FilterChip(
                        selected = selectedChannelB == null,
                        onClick = { selectedChannelB = null },
                        label = { Text("None", maxLines = 1, softWrap = false) }
                    )
                    listOf(SignalChannel.LINEAR_ACCEL_MAG, SignalChannel.GYRO_MAG, SignalChannel.MAG_TOTAL, SignalChannel.PRESSURE, SignalChannel.LUX).forEach { ch ->
                        FilterChip(
                            selected = selectedChannelB == ch,
                            onClick = { selectedChannelB = ch },
                            label = { Text(ch.label.substringBefore(" ("), maxLines = 1, softWrap = false) }
                        )
                    }
                }
                Text("Analysis & Physics Pipeline:", style = MaterialTheme.typography.labelMedium, color = NominalGreen)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    ExperimentAnalysisMode.entries.forEach { mode ->
                        FilterChip(
                            selected = analysisMode == mode,
                            onClick = { analysisMode = mode },
                            label = { Text(mode.label, maxLines = 1, softWrap = false) }
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(
                        value = unitLabel,
                        onValueChange = { unitLabel = it },
                        label = { Text("Unit") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = gainText,
                        onValueChange = { gainText = it },
                        label = { Text("Gain") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = offsetText,
                        onValueChange = { offsetText = it },
                        label = { Text("Offset") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                if (analysisMode == ExperimentAnalysisMode.THRESHOLD_EVENT_COUNTER) {
                    OutlinedTextField(
                        value = thresholdText,
                        onValueChange = { thresholdText = it },
                        label = { Text("Trigger Threshold ($unitLabel)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Play Audio Tone Stimulus", style = MaterialTheme.typography.bodySmall)
                    Switch(checked = toneEnabled, onCheckedChange = { toneEnabled = it })
                }
                if (toneEnabled) {
                    Text("Tone Frequency: ${toneFreqHz.toInt()} Hz", style = MonoReadoutSmall, color = AcousticViolet)
                    Slider(
                        value = toneFreqHz,
                        onValueChange = { toneFreqHz = it },
                        valueRange = 80f..4000f
                    )
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    listOf(0, 3, 5).forEach { d ->
                        FilterChip(
                            selected = delaySec == d,
                            onClick = { delaySec = d },
                            label = { Text("${d}s delay", maxLines = 1, softWrap = false) }
                        )
                    }
                    listOf(0, 10, 30).forEach { dur ->
                        FilterChip(
                            selected = durationSec == dur,
                            onClick = { durationSec = dur },
                            label = { Text(if (dur == 0) "Continuous" else "${dur}s", maxLines = 1, softWrap = false) }
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val cfg = CustomExperimentConfig(
                        id = initial?.id ?: 0L,
                        name = name.trim().ifBlank { "My Custom Experiment" },
                        description = description.trim(),
                        categoryLabel = "Custom",
                        channelAName = selectedChannelA.name,
                        channelBName = selectedChannelB?.name,
                        analysisMode = analysisMode,
                        unitLabel = unitLabel.ifBlank { selectedChannelA.unit },
                        gain = gainText.toFloatOrNull() ?: 1f,
                        offset = offsetText.toFloatOrNull() ?: 0f,
                        startDelaySec = delaySec,
                        durationSec = durationSec,
                        threshold = thresholdText.toFloatOrNull() ?: 1.0f,
                        toneEnabled = toneEnabled,
                        toneFreqHz = toneFreqHz,
                        toneWaveform = WaveformType.SINE,
                        createdAtMs = initial?.createdAtMs ?: System.currentTimeMillis(),
                        updatedAtMs = System.currentTimeMillis()
                    )
                    onSave(cfg)
                },
                modifier = Modifier.testTag("save_custom_experiment_button")
            ) {
                Text("Save & Open")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

private fun categoryColor(cat: ExperimentCategory): Color = when (cat) {
    ExperimentCategory.ACOUSTICS -> AcousticViolet
    ExperimentCategory.MECHANICS -> TelemetryCyan
    ExperimentCategory.FIELDS_OPTICS -> MagneticAmber
    ExperimentCategory.TOOLS -> NominalGreen
    ExperimentCategory.CUSTOM -> AlertCoral
}
