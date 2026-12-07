package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Place
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.model.EvidenceCategory
import com.example.core.model.GridCellReading
import com.example.core.model.GridPlotMetric
import com.example.core.model.GridSourceEstimate
import com.example.core.model.GridSurveyConfig
import com.example.core.model.VibrationAnalysisReport
import com.example.core.model.VibrationOriginClass
import com.example.core.model.VibrationStateLevel
import com.example.ui.EnvironViewModel
import com.example.ui.charts.FixedMetricCell
import com.example.ui.charts.FixedMetricRow
import com.example.ui.charts.InstrumentCard
import com.example.ui.theme.AcousticViolet
import com.example.ui.theme.AlertCoral
import com.example.ui.theme.BezelBorder
import com.example.ui.theme.MagneticAmber
import com.example.ui.theme.MonoReadoutMedium
import com.example.ui.theme.MonoReadoutSmall
import com.example.ui.theme.NominalGreen
import com.example.ui.theme.TelemetryCyan
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GridSurveyScreen(vm: EnvironViewModel) {
    val context = LocalContext.current
    val surveys by vm.gridSurveys.collectAsStateWithLifecycle()
    val activeSurvey by vm.selectedGridSurvey.collectAsStateWithLifecycle()
    val cells by vm.selectedGridCells.collectAsStateWithLifecycle()
    val estimate by vm.gridSourceEstimate.collectAsStateWithLifecycle()
    val selectedCoord by vm.selectedGridCellCoord.collectAsStateWithLifecycle()
    val isCapturingCell by vm.isCapturingGridCell.collectAsStateWithLifecycle()
    val captureProgress by vm.gridCaptureProgress.collectAsStateWithLifecycle()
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

    var showCreateDialog by remember { mutableStateOf(false) }

    val selectedCellReading = remember(cells, selectedCoord) {
        cells.firstOrNull { it.row == selectedCoord.first && it.col == selectedCoord.second }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("grid_survey_screen"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 1. Configurable Grid Selector & Geometry Header
        item {
            InstrumentCard(
                title = "Configurable Spatial Survey Grid",
                evidence = EvidenceCategory.MEASURED,
                accentColor = TelemetryCyan,
                trailing = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = { showCreateDialog = true },
                            modifier = Modifier.testTag("create_grid_button")
                        ) {
                            Icon(Icons.Default.Add, contentDescription = "Create new configurable grid", tint = TelemetryCyan)
                        }
                        if (activeSurvey != null) {
                            IconButton(
                                onClick = { vm.exportCurrentGridCsv() },
                                modifier = Modifier.testTag("export_grid_csv_button")
                            ) {
                                Icon(Icons.Default.Download, contentDescription = "Export Grid CSV", tint = NominalGreen)
                            }
                        }
                    }
                }
            ) {
                if (surveys.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        surveys.forEach { s ->
                            FilterChip(
                                selected = activeSurvey?.id == s.id,
                                onClick = { vm.selectGridSurvey(s.id) },
                                label = {
                                    Text(
                                        "${s.name} (${s.rows}×${s.cols})",
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            )
                        }
                    }
                }
                val cur = activeSurvey
                if (cur != null) {
                    Spacer(Modifier.height(6.dp))
                    FixedMetricRow(
                        label = "Grid Geometry & Persisted Cells",
                        value = "${cur.rows}×${cur.cols} @ ${"%.2f".format(cur.cellSpacingMeters)}m | ${cells.size}/${cur.rows * cur.cols}",
                        valueColor = TelemetryCyan
                    )
                    Spacer(Modifier.height(6.dp))
                    Text("Plotted Sensor Layer:", style = MaterialTheme.typography.labelSmall, color = TextMuted)
                    Spacer(Modifier.height(4.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        GridPlotMetric.entries.forEach { metric ->
                            FilterChip(
                                selected = cur.activeMetric == metric,
                                onClick = { vm.setGridPlotMetric(metric) },
                                label = { Text(metric.label, maxLines = 1, softWrap = false) }
                            )
                        }
                    }
                }
            }
        }

        // 2. Interactive 2D Heatmap & Gradient Source Canvas
        val curSurvey = activeSurvey
        if (curSurvey != null) {
            item {
                InstrumentCard(
                    title = "Spatial Sensor Plot (${curSurvey.activeMetric.label})",
                    evidence = EvidenceCategory.DERIVED,
                    accentColor = MagneticAmber
                ) {
                    SpatialGridHeatmapCanvas(
                        survey = curSurvey,
                        cells = cells,
                        estimate = estimate,
                        selectedCoord = selectedCoord,
                        onSelectCell = { r, c -> vm.selectGridCell(r, c) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(260.dp)
                            .testTag("grid_heatmap_canvas")
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Tap cell to target • Arrows: field gradient • Crosshair: est. source",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextMuted,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            // 4. Target Cell Recorder & Saved Reading Inspector
            item {
                val (selR, selC) = selectedCoord
                val posX = selC * curSurvey.cellSpacingMeters
                val posY = selR * curSurvey.cellSpacingMeters
                InstrumentCard(
                    title = "Location Recorder • Cell R${selR + 1},C${selC + 1}",
                    evidence = EvidenceCategory.MEASURED,
                    accentColor = NominalGreen,
                    trailing = {
                        if (selectedCellReading != null) {
                            IconButton(onClick = { vm.clearGridCell(selR, selC) }) {
                                Icon(Icons.Default.Clear, contentDescription = "Clear cell", tint = AlertCoral)
                            }
                        }
                    }
                ) {
                    FixedMetricRow(
                        label = "Physical Coordinates (X, Y)",
                        value = "(${"%.2f".format(posX)} m, ${"%.2f".format(posY)} m)",
                        valueColor = TelemetryCyan
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = { vm.captureGridCell(selR, selC, dwellMs = 1500L) },
                            enabled = !isCapturingCell,
                            colors = ButtonDefaults.buttonColors(containerColor = NominalGreen),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("capture_cell_dwell_button")
                        ) {
                            Icon(Icons.Default.Place, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(
                                if (isCapturingCell) "Sampling..." else "Record 1.5s Avg",
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        OutlinedButton(
                            onClick = { vm.captureGridCell(selR, selC, dwellMs = 0L) },
                            enabled = !isCapturingCell,
                            modifier = Modifier.testTag("capture_cell_snap_button")
                        ) {
                            Text("Snap", maxLines = 1, softWrap = false)
                        }
                    }
                    // Fixed height progress bar slot prevents layout bounce during capture
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        if (isCapturingCell) {
                            LinearProgressIndicator(
                                progress = { captureProgress },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }

                    HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))
                    if (selectedCellReading == null) {
                        Text(
                            "No reading persisted at R${selR + 1},C${selC + 1} yet. Place device at this location and tap Record.",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextMuted
                        )
                    } else {
                        FixedMetricRow(
                            "Vib / Microvib State",
                            "${selectedCellReading.vibrationState.label} • ${selectedCellReading.originClass.label}",
                            valueColor = originColor(selectedCellReading.originClass)
                        )
                        FixedMetricRow(
                            "Vib Vel / Micro AC",
                            "${"%.2f".format(selectedCellReading.vibrationMmS)} mm/s | ${"%.4f".format(selectedCellReading.microVibrationAcMs2)} m/s²",
                            valueColor = TelemetryCyan
                        )
                        FixedMetricRow(
                            "Acoustic / Peak Hz",
                            selectedCellReading.acousticDbFs?.let { "${"%.1f".format(it)} dBFS @ ${"%.0f".format(selectedCellReading.acousticDomHz)} Hz" }
                                ?: "Mic Off during capture",
                            valueColor = AcousticViolet
                        )
                        FixedMetricRow(
                            "Magnetic Δ|B| / Lux",
                            "${"%+.2f".format(selectedCellReading.magDeltaUt)} µT | ${selectedCellReading.lux?.let { "${"%.0f".format(it)} lx" } ?: "N/A"}",
                            valueColor = MagneticAmber
                        )
                    }
                }
            }

            // 4. Live Vibration / Microvibration & Mechanical vs Acoustic Origin Card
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

            // 5. Persisted Anomaly Source Determination Report
            item {
                val est = estimate
                InstrumentCard(
                    title = "Persisted Anomaly Source Determination",
                    evidence = EvidenceCategory.INFERRED,
                    accentColor = AlertCoral,
                    trailing = {
                        if (surveys.size > 1) {
                            IconButton(onClick = { vm.deleteGridSurvey(curSurvey.id) }) {
                                Icon(Icons.Default.Delete, contentDescription = "Delete survey grid", tint = AlertCoral)
                            }
                        }
                    }
                ) {
                    if (est == null) {
                        Text("Initializing spatial model...", style = MaterialTheme.typography.bodySmall, color = TextMuted)
                    } else {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            FixedMetricCell(
                                label = "Est. Source (X, Y)",
                                value = if (est.estimatedXMeters != null && est.estimatedYMeters != null) {
                                    "${"%.2f".format(est.estimatedXMeters)}, ${"%.2f".format(est.estimatedYMeters)} m"
                                } else "--",
                                valueColor = AlertCoral,
                                modifier = Modifier.weight(1f)
                            )
                            FixedMetricCell(
                                label = "Peak Grid Cell",
                                value = if (est.peakRow != null && est.peakCol != null) {
                                    "R${est.peakRow + 1},C${est.peakCol + 1} (${"%.2f".format(est.peakValue)})"
                                } else "--",
                                valueColor = MagneticAmber,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                        FixedMetricRow(
                            label = "Likely Anomaly Source",
                            value = est.inferredSourceType,
                            valueColor = originColor(est.dominantOriginClass)
                        )
                        FixedMetricRow(
                            label = "Focus / Confidence",
                            value = "${(est.localizationFocusScore * 100).toInt()}% focus • ${(est.confidence * 100).toInt()}% conf",
                            valueColor = TelemetryCyan
                        )
                        FixedMetricRow(
                            label = "Baseline (p25)",
                            value = "${"%.2f".format(est.baselineValue)} ${est.metric.unit}",
                            valueColor = TextSecondary
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(est.explanation, style = MaterialTheme.typography.bodySmall, color = TextPrimary)
                        if (est.rankedSuspectCells.isNotEmpty()) {
                            Spacer(Modifier.height(6.dp))
                            Text("Top Suspect Locations:", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                            est.rankedSuspectCells.forEachIndexed { idx, cell ->
                                FixedMetricRow(
                                    label = "#${idx + 1} R${cell.row + 1},C${cell.col + 1} (${cell.originClass.label})",
                                    value = "${"%.2f".format(cell.metricValue(est.metric) ?: 0f)} ${est.metric.unit}",
                                    valueColor = if (idx == 0) AlertCoral else TextSecondary
                                )
                            }
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(est.methodologyNote, style = MaterialTheme.typography.bodySmall, color = TextMuted)
                    }
                }
            }
        }
    }

    if (showCreateDialog) {
        CreateGridSurveyDialog(
            onDismiss = { showCreateDialog = false },
            onCreate = { name, r, c, spacing ->
                vm.createGridSurvey(name, r, c, spacing)
                showCreateDialog = false
            }
        )
    }
}

@Composable
fun VibrationDiscriminationCard(
    report: VibrationAnalysisReport,
    micCapturing: Boolean,
    hasMicPermission: Boolean,
    onEnableMic: () -> Unit,
    modifier: Modifier = Modifier
) {
    val stateColor = when (report.stateLevel) {
        VibrationStateLevel.QUIET -> NominalGreen
        VibrationStateLevel.MICROVIBRATION -> MagneticAmber
        VibrationStateLevel.VIBRATION -> AlertCoral
    }
    val originCol = originColor(report.originClass)

    InstrumentCard(
        title = "Vibration & Origin Discrimination",
        evidence = EvidenceCategory.DERIVED,
        accentColor = stateColor,
        modifier = modifier.testTag("vibration_discrimination_card"),
        trailing = {
            if (!micCapturing) {
                OutlinedButton(
                    onClick = onEnableMic,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    modifier = Modifier.testTag("vib_enable_mic_button")
                ) {
                    Icon(Icons.Default.Mic, contentDescription = null, modifier = Modifier.size(14.dp), tint = AcousticViolet)
                    Spacer(Modifier.width(4.dp))
                    Text(if (hasMicPermission) "Start Mic" else "Mic Perm", maxLines = 1, softWrap = false)
                }
            }
        }
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            FixedMetricCell(
                label = "Excitation State",
                value = report.stateLevel.label,
                valueColor = stateColor,
                modifier = Modifier.weight(1f)
            )
            FixedMetricCell(
                label = "Derived Origin",
                value = report.originClass.label,
                valueColor = originCol,
                modifier = Modifier.weight(1f)
            )
        }
        Spacer(Modifier.height(6.dp))
        FixedMetricRow(
            label = "AC Lin RMS / Peak",
            value = "${"%.4f".format(report.linearAcRmsMs2)} / ${"%.3f".format(report.peakAcAccelMs2)} m/s²",
            valueColor = TelemetryCyan
        )
        FixedMetricRow(
            label = "Vib Vel / Gyro AC",
            value = "${"%.2f".format(report.vibrationVelocityMmS)} mm/s | ${"%.4f".format(report.gyroAcRmsRadS)} rad/s",
            valueColor = TextSecondary
        )
        FixedMetricRow(
            label = "Mech vs Acoustic Score",
            value = "${(report.mechanicalScore * 100).toInt()}% Mech | ${(report.acousticScore * 100).toInt()}% Acous",
            valueColor = originCol
        )
        FixedMetricRow(
            label = "Accel-Mic Coupling",
            value = if (micCapturing) {
                "r=${"%+.2f".format(report.accelMicCorrelation)} • C²=${"%.2f".format(report.accelMicCoherencePeak)} • ${"%.1f".format(report.acousticDbFs)} dBFS"
            } else "Mic Inactive",
            valueColor = if (micCapturing) AcousticViolet else TextMuted
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = report.summary,
            style = MaterialTheme.typography.bodySmall,
            color = TextPrimary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun SpatialGridHeatmapCanvas(
    survey: GridSurveyConfig,
    cells: List<GridCellReading>,
    estimate: GridSourceEstimate?,
    selectedCoord: Pair<Int, Int>,
    onSelectCell: (Int, Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val textMeasurer = rememberTextMeasurer()
    val metric = survey.activeMetric
    val cellMap = remember(cells) {
        cells.associateBy { it.row to it.col }
    }
    val vals = remember(cells, metric) {
        cells.mapNotNull { it.metricValue(metric) }
    }
    val minVal = remember(vals) { vals.minOrNull() ?: 0f }
    val maxVal = remember(vals, minVal) { max(minVal + 1e-4f, vals.maxOrNull() ?: 1f) }
    val span = (maxVal - minVal).coerceAtLeast(1e-4f)

    Canvas(
        modifier = modifier
            .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(10.dp))
            .pointerInput(survey.rows, survey.cols) {
                detectTapGestures { offset ->
                    val pad = 12f
                    val gridW = (size.width - pad * 2).coerceAtLeast(1f)
                    val gridH = (size.height - pad * 2).coerceAtLeast(1f)
                    val col = (((offset.x - pad) / gridW) * survey.cols).toInt().coerceIn(0, survey.cols - 1)
                    val row = (((offset.y - pad) / gridH) * survey.rows).toInt().coerceIn(0, survey.rows - 1)
                    onSelectCell(row, col)
                }
            }
    ) {
        val pad = 12f
        val gridW = (size.width - pad * 2).coerceAtLeast(1f)
        val gridH = (size.height - pad * 2).coerceAtLeast(1f)
        val cellW = gridW / survey.cols
        val cellH = gridH / survey.rows
        val gap = 4f

        for (r in 0 until survey.rows) {
            for (c in 0 until survey.cols) {
                val left = pad + c * cellW + gap * 0.5f
                val top = pad + r * cellH + gap * 0.5f
                val cw = (cellW - gap).coerceAtLeast(8f)
                val ch = (cellH - gap).coerceAtLeast(8f)

                val reading = cellMap[r to c]
                val metricVal = reading?.metricValue(metric)

                if (metricVal != null) {
                    val norm = ((metricVal - minVal) / span).coerceIn(0f, 1f)
                    drawRoundRect(
                        color = gridHeatColor(norm),
                        topLeft = Offset(left, top),
                        size = Size(cw, ch),
                        cornerRadius = CornerRadius(6f, 6f)
                    )
                } else {
                    drawRoundRect(
                        color = BezelBorder.copy(alpha = 0.22f),
                        topLeft = Offset(left, top),
                        size = Size(cw, ch),
                        cornerRadius = CornerRadius(6f, 6f)
                    )
                    drawRoundRect(
                        color = BezelBorder.copy(alpha = 0.65f),
                        topLeft = Offset(left, top),
                        size = Size(cw, ch),
                        cornerRadius = CornerRadius(6f, 6f),
                        style = Stroke(width = 1.2f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f)))
                    )
                }

                // Selected cell highlight
                if (r == selectedCoord.first && c == selectedCoord.second) {
                    drawRoundRect(
                        color = TelemetryCyan,
                        topLeft = Offset(left, top),
                        size = Size(cw, ch),
                        cornerRadius = CornerRadius(6f, 6f),
                        style = Stroke(width = 3.2f)
                    )
                }

                // Compact cell label & value inside cell when sufficiently large
                if (cw >= 38f && ch >= 28f) {
                    val labelTxt = if (metricVal != null) "%.1f".format(metricVal) else "${r + 1},${c + 1}"
                    val measured = textMeasurer.measure(
                        text = labelTxt,
                        style = TextStyle(
                            color = if (metricVal != null) TextPrimary else TextMuted,
                            fontSize = if (survey.cols <= 6) 11.sp else 9.sp
                        )
                    )
                    drawText(
                        textLayoutResult = measured,
                        topLeft = Offset(
                            left + (cw - measured.size.width) * 0.5f,
                            top + (ch - measured.size.height) * 0.5f
                        )
                    )
                }
            }
        }

        // Draw gradient arrows pointing up-gradient
        estimate?.gradientVectors?.forEach { vec ->
            val cx = pad + (vec.col + 0.5f) * cellW
            val cy = pad + (vec.row + 0.5f) * cellH
            val arrowLen = minOf(cellW, cellH) * 0.34f * vec.magnitude.coerceIn(0.35f, 1f)
            val ex = cx + vec.dx * arrowLen
            val ey = cy + vec.dy * arrowLen
            drawLine(
                color = Color.White.copy(alpha = 0.85f),
                start = Offset(cx, cy),
                end = Offset(ex, ey),
                strokeWidth = 2.2f,
                cap = StrokeCap.Round
            )
            val angle = atan2((ey - cy).toDouble(), (ex - cx).toDouble())
            val headLen = 7f
            val h1 = Offset(
                (ex - headLen * cos(angle - PI / 6)).toFloat(),
                (ey - headLen * sin(angle - PI / 6)).toFloat()
            )
            val h2 = Offset(
                (ex - headLen * cos(angle + PI / 6)).toFloat(),
                (ey - headLen * sin(angle + PI / 6)).toFloat()
            )
            drawLine(Color.White.copy(alpha = 0.85f), Offset(ex, ey), h1, strokeWidth = 2f)
            drawLine(Color.White.copy(alpha = 0.85f), Offset(ex, ey), h2, strokeWidth = 2f)
        }

        // Draw Estimated Anomaly Source Crosshair
        val estR = estimate?.estimatedRow
        val estC = estimate?.estimatedCol
        if (estR != null && estC != null && (estimate.sampledCellCount >= 2)) {
            val sx = pad + (estC + 0.5f) * cellW
            val sy = pad + (estR + 0.5f) * cellH
            drawCircle(
                color = AlertCoral.copy(alpha = 0.32f),
                radius = minOf(cellW, cellH) * 0.38f,
                center = Offset(sx, sy)
            )
            drawCircle(
                color = AlertCoral,
                radius = 7f,
                center = Offset(sx, sy),
                style = Stroke(width = 2.5f)
            )
            drawLine(AlertCoral, Offset(sx - 12f, sy), Offset(sx + 12f, sy), strokeWidth = 2.2f)
            drawLine(AlertCoral, Offset(sx, sy - 12f), Offset(sx, sy + 12f), strokeWidth = 2.2f)
        }
    }
}

@Composable
private fun CreateGridSurveyDialog(
    onDismiss: () -> Unit,
    onCreate: (name: String, rows: Int, cols: Int, spacingM: Float) -> Unit
) {
    var name by remember { mutableStateOf("Survey Grid") }
    var rows by remember { mutableIntStateOf(4) }
    var cols by remember { mutableIntStateOf(4) }
    var spacing by remember { mutableFloatStateOf(0.5f) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Configure New Survey Grid") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Survey Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Text("Rows: $rows", style = MonoReadoutSmall, color = TelemetryCyan)
                Slider(
                    value = rows.toFloat(),
                    onValueChange = { rows = it.toInt().coerceIn(2, 10) },
                    valueRange = 2f..10f,
                    steps = 7
                )
                Text("Columns: $cols", style = MonoReadoutSmall, color = TelemetryCyan)
                Slider(
                    value = cols.toFloat(),
                    onValueChange = { cols = it.toInt().coerceIn(2, 10) },
                    valueRange = 2f..10f,
                    steps = 7
                )
                Text("Cell Spacing: ${"%.2f".format(spacing)} m", style = MonoReadoutSmall, color = MagneticAmber)
                Slider(
                    value = spacing,
                    onValueChange = { spacing = it },
                    valueRange = 0.2f..5.0f
                )
            }
        },
        confirmButton = {
            Button(onClick = { onCreate(name, rows, cols, spacing) }) {
                Text("Create Grid")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

private fun gridHeatColor(t: Float): Color {
    return when {
        t < 0.35f -> Color(0.10f, 0.42f + t * 0.8f, 0.52f, 0.82f)
        t < 0.70f -> Color(0.25f + (t - 0.35f) * 1.9f, 0.72f, 0.28f, 0.88f)
        else -> Color(0.95f, 0.65f - (t - 0.70f) * 1.5f, 0.18f, 0.94f)
    }
}

private fun originColor(origin: VibrationOriginClass): Color = when (origin) {
    VibrationOriginClass.NONE -> NominalGreen
    VibrationOriginClass.MECHANICAL -> MagneticAmber
    VibrationOriginClass.ACOUSTICALLY_DERIVED -> AcousticViolet
    VibrationOriginClass.MIXED_COUPLED -> AlertCoral
    VibrationOriginClass.UNVERIFIED_MIC_OFF -> TelemetryCyan
}
