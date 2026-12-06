package com.example.ui.charts

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.unit.dp
import com.example.core.dsp.SpectrumResult
import com.example.core.model.AnomalySeverity
import com.example.core.model.EvidenceCategory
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
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .width(3.dp)
                            .height(16.dp)
                            .background(accentColor, RoundedCornerShape(2.dp))
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = title.uppercase(),
                        style = MaterialTheme.typography.titleSmall,
                        color = TextPrimary
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (evidence != null) {
                        EvidenceBadge(evidence)
                        Spacer(Modifier.width(6.dp))
                    }
                    if (trailing != null) trailing()
                }
            }
            Spacer(Modifier.height(10.dp))
            content()
        }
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
                .height(130.dp)
                .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(8.dp)),
            contentAlignment = Alignment.Center
        ) {
            Text("Waiting for live samples ($unit)...", style = MaterialTheme.typography.bodySmall, color = TextMuted)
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
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                nonEmpty.forEach { s ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(8.dp).background(s.color, RoundedCornerShape(2.dp)))
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = "${s.label}: ${"%.2f".format(s.values.last())}",
                            style = MonoReadoutSmall,
                            color = TextSecondary
                        )
                    }
                }
            }
            Text(
                text = "${"%.1f".format(minVal)}..${"%.1f".format(maxVal)} $unit",
                style = MonoReadoutSmall,
                color = TextMuted
            )
        }
        Spacer(Modifier.height(6.dp))
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(125.dp)
                .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(8.dp))
        ) {
            val w = size.width
            val h = size.height
            // Grid lines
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
                .height(140.dp)
                .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(8.dp)),
            contentAlignment = Alignment.Center
        ) {
            Text("Collecting samples for FFT spectrum...", style = MaterialTheme.typography.bodySmall, color = TextMuted)
        }
        return
    }
    val mags = spectrum.magnitudes
    val maxMag = max(1e-4f, spectrum.dominantMagnitude * 1.15f)
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                "Peak: ${"%.2f".format(spectrum.dominantFrequencyHz)} Hz (${"%.3f".format(spectrum.dominantMagnitude)} $unit)",
                style = MonoReadoutSmall,
                color = accentColor
            )
            Text(
                "Nyquist: ${"%.1f".format(spectrum.nyquistHz)} Hz | Δf=${"%.2f".format(spectrum.frequencyResolutionHz)} Hz",
                style = MonoReadoutSmall,
                color = TextMuted
            )
        }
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

            // Highlight top peaks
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
                .height(120.dp)
                .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(8.dp)),
            contentAlignment = Alignment.Center
        ) {
            Text("Waiting for STFT spectrogram frames...", style = MaterialTheme.typography.bodySmall, color = TextMuted)
        }
        return
    }
    Column(modifier = modifier.fillMaxWidth()) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("0 Hz -> ${"%.0f".format(nyquistHz)} Hz", style = MonoReadoutSmall, color = TextMuted)
            Text("${slices.size} STFT frames", style = MonoReadoutSmall, color = TextMuted)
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
