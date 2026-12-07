package com.example.ui.charts

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.dsp.SpectrumResult
import com.example.core.model.AnomalySeverity
import com.example.core.model.CorrelationMatrixData
import com.example.core.model.EvidenceCategory
import com.example.core.model.HistogramBin
import com.example.core.model.OctaveBandLevel
import com.example.core.model.ScientificExplanation
import com.example.ui.theme.AcousticViolet
import com.example.ui.theme.AlertCoral
import com.example.ui.theme.BezelBorder
import com.example.ui.theme.InstrumentSlate
import com.example.ui.theme.MagneticAmber
import com.example.ui.theme.MonoReadoutSmall
import com.example.ui.theme.NominalGreen
import com.example.ui.theme.NoticeSky
import com.example.ui.theme.TelemetryCyan
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

@Composable
fun InstrumentCard(
    title: String,
    modifier: Modifier = Modifier,
    evidence: EvidenceCategory? = null,
    accentColor: Color = TelemetryCyan,
    trailing: @Composable (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxWidth().padding(14.dp)) {
            val isNarrow = maxWidth < 230.dp
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .width(3.dp)
                                .height(16.dp)
                                .background(accentColor, RoundedCornerShape(2.dp))
                        )
                        Spacer(Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = title.uppercase(),
                                style = MaterialTheme.typography.titleSmall,
                                color = TextPrimary,
                                maxLines = if (isNarrow) 1 else 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (evidence != null && (isNarrow || trailing != null)) {
                                Spacer(Modifier.height(3.dp))
                                EvidenceBadge(evidence)
                            }
                        }
                    }
                    if (!isNarrow && evidence != null && trailing == null) {
                        EvidenceBadge(evidence)
                    } else if (trailing != null) {
                        Box(contentAlignment = Alignment.CenterEnd) {
                            trailing()
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                content()
            }
        }
    }
}

@Composable
fun FixedMetricRow(
    label: String,
    value: String,
    valueColor: Color = TextPrimary,
    labelColor: Color = TextSecondary,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 20.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = labelColor,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .weight(1f)
                .padding(end = 8.dp)
        )
        Text(
            text = value,
            style = MonoReadoutSmall,
            color = valueColor,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.End
        )
    }
}

@Composable
fun FixedMetricCell(
    label: String,
    value: String,
    valueColor: Color = TextPrimary,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = TextMuted,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = value,
            style = MonoReadoutSmall,
            color = valueColor,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun EvidenceBadge(category: EvidenceCategory) {
    val color = when (category) {
        EvidenceCategory.MEASURED -> NominalGreen
        EvidenceCategory.DERIVED -> TelemetryCyan
        EvidenceCategory.INFERRED -> MagneticAmber
        EvidenceCategory.UNKNOWN -> TextMuted
    }
    Surface(
        shape = RoundedCornerShape(4.dp),
        color = color.copy(alpha = 0.16f),
        border = BorderStroke(0.75.dp, color.copy(alpha = 0.6f))
    ) {
        Text(
            text = category.label,
            style = MaterialTheme.typography.labelSmall,
            color = color,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
        )
    }
}

@Composable
fun SeverityBadge(severity: AnomalySeverity) {
    val color = when (severity) {
        AnomalySeverity.INFO -> NoticeSky
        AnomalySeverity.NOTICE -> TelemetryCyan
        AnomalySeverity.WARNING -> MagneticAmber
        AnomalySeverity.CRITICAL -> AlertCoral
    }
    Surface(
        shape = RoundedCornerShape(4.dp),
        color = color.copy(alpha = 0.18f),
        border = BorderStroke(0.75.dp, color.copy(alpha = 0.7f))
    ) {
        Text(
            text = severity.label,
            style = MaterialTheme.typography.labelSmall,
            color = color,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
        )
    }
}

data class ChartSeries(
    val label: String,
    val color: Color,
    val values: List<Float>
)

@Composable
fun MultiChannelWaveformChart(
    series: List<ChartSeries>,
    unit: String,
    modifier: Modifier = Modifier
) {
    val nonEmpty = series.filter { it.values.size >= 2 }
    if (nonEmpty.isEmpty()) {
        Box(
            modifier = modifier
                .fillMaxWidth()
                .height(171.dp)
                .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(8.dp)),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "Waiting for live samples ($unit)...",
                style = MaterialTheme.typography.bodySmall,
                color = TextMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        return
    }

    var minVal = Float.MAX_VALUE
    var maxVal = -Float.MAX_VALUE
    nonEmpty.forEach { s ->
        s.values.forEach { v ->
            if (v < minVal) minVal = v
            if (v > maxVal) maxVal = v
        }
    }
    if (maxVal - minVal < 1e-4f) {
        minVal -= 0.5f; maxVal += 0.5f
    }
    val span = (maxVal - minVal).coerceAtLeast(1e-4f)

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(20.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            nonEmpty.forEach { s ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Box(Modifier.size(8.dp).background(s.color, RoundedCornerShape(2.dp)))
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = "${s.label}:${"%.2f".format(s.values.last())}",
                        style = MonoReadoutSmall,
                        color = TextSecondary,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
        Text(
            text = "Span ${"%.2f".format(minVal)} .. ${"%.2f".format(maxVal)} $unit",
            style = MonoReadoutSmall,
            color = TextMuted,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .fillMaxWidth()
                .height(18.dp)
        )
        Spacer(Modifier.height(8.dp))
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(125.dp)
                .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(8.dp))
        ) {
            val w = size.width
            val h = size.height
            for (g in 1..3) {
                val gy = h * g / 4f
                drawLine(BezelBorder, Offset(0f, gy), Offset(w, gy), strokeWidth = 1f)
            }
            nonEmpty.forEach { s ->
                val pts = s.values
                val path = Path()
                val n = pts.size
                pts.forEachIndexed { idx, v ->
                    val x = w * idx / max(1, n - 1).toFloat()
                    val normY = ((v - minVal) / span).coerceIn(0f, 1f)
                    val y = h - normY * (h - 12f) - 6f
                    if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                drawPath(path, color = s.color, style = Stroke(width = 2.5f, cap = StrokeCap.Round))
            }
        }
    }
}

@Composable
fun SpectrumPlotChart(
    spectrum: SpectrumResult?,
    unit: String,
    accentColor: Color = AcousticViolet,
    modifier: Modifier = Modifier
) {
    if (spectrum == null || spectrum.magnitudes.size < 4) {
        Box(
            modifier = modifier
                .fillMaxWidth()
                .height(177.dp)
                .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(8.dp)),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "Collecting samples for FFT spectrum...",
                style = MaterialTheme.typography.bodySmall,
                color = TextMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        return
    }
    val mags = spectrum.magnitudes
    val maxMag = max(1e-4f, spectrum.dominantMagnitude * 1.15f)
    Column(modifier = modifier.fillMaxWidth()) {
        Text(
            text = "Peak: ${"%.2f".format(spectrum.dominantFrequencyHz)} Hz (${"%.3f".format(spectrum.dominantMagnitude)} $unit)",
            style = MonoReadoutSmall,
            color = accentColor,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .fillMaxWidth()
                .height(18.dp)
        )
        Text(
            text = "Nyquist: ${"%.1f".format(spectrum.nyquistHz)} Hz | Δf=${"%.2f".format(spectrum.frequencyResolutionHz)} Hz",
            style = MonoReadoutSmall,
            color = TextMuted,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .fillMaxWidth()
                .height(18.dp)
        )
        Spacer(Modifier.height(6.dp))
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(135.dp)
                .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(8.dp))
        ) {
            val w = size.width
            val h = size.height
            for (g in 1..3) {
                val gy = h * g / 4f
                drawLine(BezelBorder, Offset(0f, gy), Offset(w, gy), strokeWidth = 1f)
            }
            val bins = mags.size
            val barW = max(1.5f, w / max(1, bins - 1))
            val path = Path()
            for (k in 1 until bins) {
                val x = w * k / max(1, bins - 1).toFloat()
                val y = h - (mags[k] / maxMag).coerceIn(0f, 1f) * (h - 10f) - 4f
                if (k == 1) path.moveTo(x, y) else path.lineTo(x, y)
                drawLine(accentColor.copy(alpha = 0.45f), Offset(x, h), Offset(x, y), strokeWidth = barW * 0.7f)
            }
            drawPath(path, color = accentColor, style = Stroke(width = 2.2f))

            spectrum.peaks.take(3).forEach { pk ->
                val x = w * (pk.frequencyHz / max(0.1f, spectrum.nyquistHz)).coerceIn(0f, 1f)
                val y = h - (pk.magnitude / maxMag).coerceIn(0f, 1f) * (h - 10f) - 4f
                drawCircle(MagneticAmber, radius = 5f, center = Offset(x, y))
            }
        }
    }
}

@Composable
fun SpectrogramWaterfallChart(
    slices: List<FloatArray>,
    nyquistHz: Float,
    modifier: Modifier = Modifier
) {
    if (slices.isEmpty()) {
        Box(
            modifier = modifier
                .fillMaxWidth()
                .height(142.dp)
                .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(8.dp)),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "Waiting for STFT spectrogram frames...",
                style = MaterialTheme.typography.bodySmall,
                color = TextMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        return
    }
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(18.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "0 Hz -> ${"%.0f".format(nyquistHz)} Hz",
                style = MonoReadoutSmall,
                color = TextMuted,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = "${slices.size} STFT frames",
                style = MonoReadoutSmall,
                color = TextMuted,
                maxLines = 1,
                softWrap = false,
                textAlign = TextAlign.End
            )
        }
        Spacer(Modifier.height(4.dp))
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(120.dp)
                .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(8.dp))
        ) {
            val cols = slices.size
            val rows = slices.first().size
            val cellW = size.width / max(1, cols)
            val cellH = size.height / max(1, rows)
            for (c in 0 until cols) {
                val frame = slices[c]
                for (r in 0 until rows) {
                    val db = frame[r]
                    val norm = ((db + 85f) / 70f).coerceIn(0f, 1f)
                    val color = spectrogramColor(norm)
                    val y = size.height - (r + 1) * cellH
                    drawRect(
                        color = color,
                        topLeft = Offset(c * cellW, y),
                        size = Size(cellW + 0.5f, cellH + 0.5f)
                    )
                }
            }
        }
    }
}

private fun spectrogramColor(t: Float): Color {
    return when {
        t < 0.25f -> Color(0.03f, 0.06f + t * 0.4f, 0.14f + t * 1.4f, 1f)
        t < 0.55f -> Color(0.08f, 0.25f + (t - 0.25f) * 1.8f, 0.55f + (t - 0.25f) * 1.1f, 1f)
        t < 0.80f -> Color(0.2f + (t - 0.55f) * 2.8f, 0.8f, 0.85f - (t - 0.55f) * 2.4f, 1f)
        else -> Color(0.95f, 0.65f + (t - 0.8f) * 1.4f, 0.15f, 1f)
    }
}

@Composable
fun CompassVectorDial(
    headingDeg: Float,
    inclinationDeg: Float,
    magnitudeUt: Float,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.size(128.dp)) {
        val cx = size.width / 2f
        val cy = size.height / 2f
        val r = min(cx, cy) - 8f
        drawCircle(BezelBorder, radius = r, center = Offset(cx, cy), style = Stroke(width = 2f))
        drawCircle(TelemetryCyan.copy(alpha = 0.15f), radius = r * 0.65f, center = Offset(cx, cy), style = Stroke(width = 1.5f))

        // North marker
        drawLine(AlertCoral, Offset(cx, cy - r), Offset(cx, cy - r + 10f), strokeWidth = 3f)

        // Needle rotated by heading
        val rad = Math.toRadians((headingDeg - 90.0))
        val tipX = cx + (r * 0.82f * cos(rad)).toFloat()
        val tipY = cy + (r * 0.82f * sin(rad)).toFloat()
        drawLine(MagneticAmber, Offset(cx, cy), Offset(tipX, tipY), strokeWidth = 4f, cap = StrokeCap.Round)
        drawCircle(TelemetryCyan, radius = 5f, center = Offset(cx, cy))
    }
}

@Composable
fun ScientificExplanationBlock(exp: ScientificExplanation) {
    InstrumentCard(
        title = exp.sensorName,
        evidence = exp.evidenceCategory,
        accentColor = TelemetryCyan
    ) {
        Text(exp.whatMeasured, style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
        Spacer(Modifier.height(6.dp))
        Text("Current: ${exp.currentValueText}", style = MonoReadoutSmall, color = TelemetryCyan)
        Text("Baseline: ${exp.baselineText}", style = MonoReadoutSmall, color = TextSecondary)
        Spacer(Modifier.height(6.dp))
        Text(exp.changeSignificance, style = MaterialTheme.typography.bodyMedium, color = if (exp.hasChanged) MagneticAmber else NominalGreen)
        if (exp.plausibleCauses.isNotEmpty()) {
            Spacer(Modifier.height(6.dp))
            Text("Plausible physical conditions:", style = MaterialTheme.typography.labelMedium, color = TextSecondary)
            exp.plausibleCauses.forEach { cause ->
                Text("• $cause", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
            }
        }
        if (exp.uncertainties.isNotEmpty()) {
            Spacer(Modifier.height(4.dp))
            Text("Uncertainty & limits:", style = MaterialTheme.typography.labelMedium, color = TextMuted)
            exp.uncertainties.forEach { u ->
                Text("• $u", style = MaterialTheme.typography.bodySmall, color = TextMuted)
            }
        }
    }
}

@Composable
fun CorrelationHeatmapChart(
    data: CorrelationMatrixData,
    modifier: Modifier = Modifier
) {
    if (data.labels.size < 2) {
        Box(
            modifier = modifier
                .fillMaxWidth()
                .height(150.dp)
                .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(8.dp)),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "Collecting samples across >= 2 sensors for correlation matrix...",
                style = MaterialTheme.typography.bodySmall,
                color = TextMuted,
                modifier = Modifier.padding(horizontal = 12.dp)
            )
        }
        return
    }
    val rowLabelWidth = 68.dp
    val cellWidth = 54.dp
    val cellHeight = 30.dp
    Box(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Spacer(Modifier.width(rowLabelWidth))
                data.labels.forEach { lbl ->
                    Text(
                        text = lbl.take(6),
                        style = MonoReadoutSmall,
                        color = TextSecondary,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.width(cellWidth)
                    )
                }
            }
            data.labels.forEachIndexed { rIdx, rowLabel ->
                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = rowLabel.take(8),
                        style = MonoReadoutSmall,
                        color = TextSecondary,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.width(rowLabelWidth)
                    )
                    data.matrix[rIdx].forEachIndexed { cIdx, rVal ->
                        val bgColor = when {
                            rIdx == cIdx -> TelemetryCyan.copy(alpha = 0.28f)
                            rVal >= 0f -> NominalGreen.copy(alpha = (rVal * 0.72f).coerceIn(0.06f, 0.75f))
                            else -> AlertCoral.copy(alpha = ((-rVal) * 0.72f).coerceIn(0.06f, 0.75f))
                        }
                        Surface(
                            color = bgColor,
                            shape = RoundedCornerShape(4.dp),
                            modifier = Modifier
                                .width(cellWidth)
                                .height(cellHeight)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = "${"%+.2f".format(rVal)}",
                                    style = MonoReadoutSmall,
                                    color = TextPrimary,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun HistogramDistributionChart(
    bins: List<HistogramBin>,
    unit: String,
    accentColor: Color = TelemetryCyan,
    modifier: Modifier = Modifier
) {
    if (bins.isEmpty()) {
        Box(
            modifier = modifier
                .fillMaxWidth()
                .height(142.dp)
                .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(8.dp)),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "Collecting distribution samples ($unit)...",
                style = MaterialTheme.typography.bodySmall,
                color = TextMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        return
    }
    val maxFrac = max(0.05f, bins.maxOf { it.fraction })
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(18.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Min ${"%.2f".format(bins.first().startVal)} $unit",
                style = MonoReadoutSmall,
                color = TextMuted,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = "Max ${"%.2f".format(bins.last().endVal)} $unit",
                style = MonoReadoutSmall,
                color = TextMuted,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.End,
                modifier = Modifier.weight(1f)
            )
        }
        Spacer(Modifier.height(4.dp))
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(120.dp)
                .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(8.dp))
        ) {
            val w = size.width
            val h = size.height
            val bw = w / max(1, bins.size)
            bins.forEachIndexed { idx, b ->
                val barH = (b.fraction / maxFrac).coerceIn(0f, 1f) * (h - 14f)
                drawRect(
                    color = accentColor.copy(alpha = 0.78f),
                    topLeft = Offset(idx * bw + 2f, h - barH - 4f),
                    size = Size((bw - 4f).coerceAtLeast(2f), barH)
                )
            }
        }
    }
}

@Composable
fun CorrelogramChart(
    lags: List<Pair<Int, Float>>,
    bestLag: Int,
    modifier: Modifier = Modifier
) {
    if (lags.isEmpty()) {
        Box(
            modifier = modifier
                .fillMaxWidth()
                .height(110.dp)
                .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(8.dp)),
            contentAlignment = Alignment.Center
        ) {
            Text("Awaiting lag window...", style = MaterialTheme.typography.bodySmall, color = TextMuted)
        }
        return
    }
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(110.dp)
            .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(8.dp))
    ) {
        val w = size.width
        val h = size.height
        val midY = h / 2f
        drawLine(BezelBorder, Offset(0f, midY), Offset(w, midY), strokeWidth = 1.5f)
        val bw = w / max(1, lags.size)
        lags.forEachIndexed { idx, (lag, r) ->
            val x = idx * bw + bw * 0.5f
            val barH = (r * (midY - 8f))
            val color = when {
                lag == bestLag -> MagneticAmber
                r >= 0f -> TelemetryCyan
                else -> AlertCoral
            }
            drawLine(
                color = color,
                start = Offset(x, midY),
                end = Offset(x, midY - barH),
                strokeWidth = (bw * 0.6f).coerceIn(2f, 12f),
                cap = StrokeCap.Round
            )
        }
    }
}

@Composable
fun PhaseScatterChart(
    points: List<Pair<Float, Float>>,
    slope: Float,
    intercept: Float,
    labelA: String,
    labelB: String,
    modifier: Modifier = Modifier
) {
    if (points.size < 4) {
        Box(
            modifier = modifier
                .fillMaxWidth()
                .height(152.dp)
                .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(8.dp)),
            contentAlignment = Alignment.Center
        ) {
            Text("Awaiting scatter samples...", style = MaterialTheme.typography.bodySmall, color = TextMuted)
        }
        return
    }
    val minX = points.minOf { it.first }
    val maxX = points.maxOf { it.first }
    val minY = points.minOf { it.second }
    val maxY = points.maxOf { it.second }
    val spanX = (maxX - minX).coerceAtLeast(1e-4f)
    val spanY = (maxY - minY).coerceAtLeast(1e-4f)

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(18.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "X: $labelA",
                style = MonoReadoutSmall,
                color = TelemetryCyan,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = "Y: $labelB",
                style = MonoReadoutSmall,
                color = MagneticAmber,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.End,
                modifier = Modifier.weight(1f)
            )
        }
        Spacer(Modifier.height(4.dp))
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(130.dp)
                .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(8.dp))
        ) {
            val w = size.width
            val h = size.height
            points.forEach { (px, py) ->
                val x = ((px - minX) / spanX).coerceIn(0f, 1f) * (w - 16f) + 8f
                val y = h - (((py - minY) / spanY).coerceIn(0f, 1f) * (h - 16f) + 8f)
                drawCircle(TelemetryCyan.copy(alpha = 0.72f), radius = 3.5f, center = Offset(x, y))
            }
            val yStartVal = slope * minX + intercept
            val yEndVal = slope * maxX + intercept
            val y1 = h - (((yStartVal - minY) / spanY).coerceIn(0f, 1f) * (h - 16f) + 8f)
            val y2 = h - (((yEndVal - minY) / spanY).coerceIn(0f, 1f) * (h - 16f) + 8f)
            drawLine(MagneticAmber, Offset(8f, y1), Offset(w - 8f, y2), strokeWidth = 2.5f)
        }
    }
}

@Composable
fun CoherenceSpectrumChart(
    freqs: List<Float>,
    values: List<Float>,
    peakFreqHz: Float?,
    peakVal: Float,
    modifier: Modifier = Modifier
) {
    if (freqs.size < 2 || values.size < 2) {
        Box(
            modifier = modifier
                .fillMaxWidth()
                .height(132.dp)
                .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(8.dp)),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "Awaiting multi-segment coherence window...",
                style = MaterialTheme.typography.bodySmall,
                color = TextMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        return
    }
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(18.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Peak C²=${"%.2f".format(peakVal)} @ ${peakFreqHz?.let { "${"%.1f".format(it)} Hz" } ?: "--"}",
                style = MonoReadoutSmall,
                color = AcousticViolet,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = "0..${"%.0f".format(freqs.last())} Hz",
                style = MonoReadoutSmall,
                color = TextMuted,
                maxLines = 1,
                softWrap = false,
                textAlign = TextAlign.End
            )
        }
        Spacer(Modifier.height(4.dp))
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(110.dp)
                .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(8.dp))
        ) {
            val w = size.width
            val h = size.height
            drawLine(BezelBorder, Offset(0f, h * 0.5f), Offset(w, h * 0.5f), strokeWidth = 1f)
            val path = Path()
            values.forEachIndexed { idx, c ->
                val x = w * idx / max(1, values.size - 1).toFloat()
                val y = h - c.coerceIn(0f, 1f) * (h - 12f) - 6f
                if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            drawPath(path, color = AcousticViolet, style = Stroke(width = 2.5f, cap = StrokeCap.Round))
        }
    }
}

@Composable
fun OctaveBandBarChart(
    bands: List<OctaveBandLevel>,
    accentColor: Color = AcousticViolet,
    modifier: Modifier = Modifier
) {
    if (bands.isEmpty()) {
        Box(
            modifier = modifier
                .fillMaxWidth()
                .height(130.dp)
                .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(8.dp)),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "Start live mic to display 9-band ISO octave levels...",
                style = MaterialTheme.typography.bodySmall,
                color = TextMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        return
    }
    Column(modifier = modifier.fillMaxWidth()) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(110.dp)
                .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(8.dp))
        ) {
            val w = size.width
            val h = size.height
            val bw = w / max(1, bands.size)
            bands.forEachIndexed { idx, band ->
                val norm = ((band.levelDb + 90f) / 80f).coerceIn(0.04f, 1f)
                val barH = norm * (h - 12f)
                val color = if (norm > 0.78f) AlertCoral else if (norm > 0.55f) MagneticAmber else accentColor
                drawRect(
                    color = color,
                    topLeft = Offset(idx * bw + 4f, h - barH - 4f),
                    size = Size((bw - 8f).coerceAtLeast(4f), barH)
                )
            }
        }
        Spacer(Modifier.height(4.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            bands.forEach { b ->
                Text(
                    text = b.label,
                    style = MonoReadoutSmall,
                    color = TextMuted,
                    maxLines = 1,
                    softWrap = false,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}
