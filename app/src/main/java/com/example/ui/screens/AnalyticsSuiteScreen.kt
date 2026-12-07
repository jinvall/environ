package com.example.ui.screens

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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.model.EvidenceCategory
import com.example.core.sensor.SignalChannel
import com.example.ui.EnvironViewModel
import com.example.ui.charts.CoherenceSpectrumChart
import com.example.ui.charts.CorrelationHeatmapChart
import com.example.ui.charts.CorrelogramChart
import com.example.ui.charts.HistogramDistributionChart
import com.example.ui.charts.InstrumentCard
import com.example.ui.charts.OctaveBandBarChart
import com.example.ui.charts.PhaseScatterChart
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
fun AnalyticsSuiteScreen(vm: EnvironViewModel) {
    val snapshot by vm.analyticsSnapshot.collectAsStateWithLifecycle()
    val selectedChannel by vm.selectedAnalyticsChannel.collectAsStateWithLifecycle()
    val coherencePair by vm.coherencePair.collectAsStateWithLifecycle()
    val metrology by vm.metrology.collectAsStateWithLifecycle()
    val audio by vm.audio.collectAsStateWithLifecycle()
    val magnetic by vm.magnetic.collectAsStateWithLifecycle()

    val analyticsChannels = listOf(
        SignalChannel.ACCEL_MAG,
        SignalChannel.LINEAR_ACCEL_MAG,
        SignalChannel.JERK_MAG,
        SignalChannel.GYRO_MAG,
        SignalChannel.MAG_TOTAL,
        SignalChannel.PRESSURE,
        SignalChannel.LUX,
        SignalChannel.MICROPHONE_DBFS
    )

    val selectedStats = snapshot.channelStats.firstOrNull { it.channelKey == selectedChannel.name }
        ?: snapshot.channelStats.firstOrNull()

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("analytics_suite_screen"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 1. Executive Metrology Scorecard
        item {
            InstrumentCard(
                title = "Scientific Metrology Scorecard",
                evidence = EvidenceCategory.DERIVED,
                accentColor = TelemetryCyan,
                trailing = {
                    Button(
                        onClick = { vm.exportAnalyticsSnapshot() },
                        modifier = Modifier.testTag("export_analytics_button")
                    ) {
                        Icon(Icons.Default.Download, contentDescription = null)
                        Spacer(Modifier.width(4.dp))
                        Text("CSV")
                    }
                }
            ) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Stationarity", style = MaterialTheme.typography.labelSmall, color = TextMuted)
                        Text("${"%.0f".format(snapshot.stationarityIndexPct)}%", style = MonoReadoutLarge, color = NominalGreen)
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text("ISO Vibration", style = MaterialTheme.typography.labelSmall, color = TextMuted)
                        Text("${"%.2f".format(snapshot.vibrationSeverityMmS)} mm/s", style = MonoReadoutLarge, color = TelemetryCyan)
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Acoustic (A-wt)", style = MaterialTheme.typography.labelSmall, color = TextMuted)
                        Text(
                            snapshot.acousticComfortDbA?.let { "${"%.1f".format(it)} dBA*" } ?: "Mic Idle",
                            style = MonoReadoutMedium,
                            color = AcousticViolet
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text("WMM |B| Residual", style = MaterialTheme.typography.labelSmall, color = TextMuted)
                        Text(
                            magnetic.earthFieldResidualUt?.let { "${"%+.1f".format(it)} µT" } ?: "Need GNSS",
                            style = MonoReadoutMedium,
                            color = MagneticAmber
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "${metrology.isoVibrationClass} • Jerk ${"%.2f".format(metrology.jerkMagMs3)} m/s³ • Tilt ${"%.1f".format(metrology.tiltFromVerticalDeg)}°",
                    style = MonoReadoutSmall,
                    color = TextSecondary
                )
            }
        }

        // 2. N x N Cross-Sensor Correlation Matrix Heatmap
        item {
            InstrumentCard(
                title = "N × N Cross-Sensor Correlation Matrix (Pearson r)",
                evidence = EvidenceCategory.INFERRED,
                accentColor = NominalGreen
            ) {
                CorrelationHeatmapChart(data = snapshot.correlationMatrix)
                Spacer(Modifier.height(6.dp))
                Text(
                    "Green = positive co-variation, Coral = inverse variation. Always verify physical independence; correlation ≠ causation.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted
                )
            }
        }

        // 3. Distribution & Higher-Order Moments Explorer
        item {
            InstrumentCard(
                title = "Distribution & Higher-Order Moments",
                evidence = EvidenceCategory.DERIVED,
                accentColor = TelemetryCyan
            ) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    analyticsChannels.forEach { ch ->
                        FilterChip(
                            selected = selectedChannel == ch,
                            onClick = { vm.setAnalyticsChannel(ch) },
                            label = { Text(ch.label.substringBefore(" (")) }
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                HistogramDistributionChart(
                    bins = snapshot.selectedHistogram,
                    unit = selectedChannel.unit,
                    accentColor = TelemetryCyan
                )
                Spacer(Modifier.height(8.dp))
                if (selectedStats == null) {
                    Text("Awaiting live samples on ${selectedChannel.label}...", style = MaterialTheme.typography.bodySmall, color = TextMuted)
                } else {
                    Text(
                        "${selectedStats.label} (N=${selectedStats.sampleCount}, Fs=${"%.1f".format(selectedStats.sampleRateHz)} Hz) — ${selectedStats.distributionShape}",
                        style = MonoReadoutSmall,
                        color = TelemetryCyan
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Mean: ${"%.3f".format(selectedStats.mean)} | Median: ${"%.3f".format(selectedStats.median)} | IQR: ${"%.3f".format(selectedStats.iqr)} ${selectedStats.unit}",
                        style = MonoReadoutSmall,
                        color = TextPrimary
                    )
                    Text(
                        "Min/Max: ${"%.3f".format(selectedStats.min)} .. ${"%.3f".format(selectedStats.max)} | P5..P95: ${"%.3f".format(selectedStats.p5)} .. ${"%.3f".format(selectedStats.p95)}",
                        style = MonoReadoutSmall,
                        color = TextSecondary
                    )
                    Text(
                        "StdDev σ: ${"%.4f".format(selectedStats.stdDev)} | MAD: ${"%.4f".format(selectedStats.mad)} | SNR: ${"%.1f".format(selectedStats.snrDb)} dB",
                        style = MonoReadoutSmall,
                        color = TextSecondary
                    )
                    Text(
                        "Skewness: ${"%+.2f".format(selectedStats.skewness)} | Excess Kurtosis: ${"%+.2f".format(selectedStats.excessKurtosis)} | Crest: ${"%.2f".format(selectedStats.crestFactor)}",
                        style = MonoReadoutSmall,
                        color = MagneticAmber
                    )
                    Text(
                        "Allan Dev: ${"%.4f".format(selectedStats.allanDeviation)} | Drift: ${"%+.4f".format(selectedStats.linearDriftPerSec)} ${selectedStats.unit}/s | Stationarity: ${"%.0f".format(selectedStats.stationarityScore)}%",
                        style = MonoReadoutSmall,
                        color = NominalGreen
                    )
                }
            }
        }

        // 4. Pairwise Coherence, Correlogram & Regression Phase Portrait
        item {
            InstrumentCard(
                title = "Pairwise Coherence, Lag & Regression Fit",
                evidence = EvidenceCategory.INFERRED,
                accentColor = AcousticViolet
            ) {
                Text("Channel X:", style = MaterialTheme.typography.labelSmall, color = TextMuted)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(
                        SignalChannel.ACCEL_MAG,
                        SignalChannel.LINEAR_ACCEL_MAG,
                        SignalChannel.GYRO_MAG,
                        SignalChannel.MAG_TOTAL,
                        SignalChannel.MICROPHONE_DBFS
                    ).forEach { ch ->
                        FilterChip(
                            selected = coherencePair.first == ch,
                            onClick = { vm.setCoherencePair(ch, coherencePair.second) },
                            label = { Text(ch.label.substringBefore(" ")) }
                        )
                    }
                }
                Spacer(Modifier.height(4.dp))
                Text("Channel Y:", style = MaterialTheme.typography.labelSmall, color = TextMuted)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(
                        SignalChannel.MAG_TOTAL,
                        SignalChannel.GYRO_MAG,
                        SignalChannel.ACCEL_MAG,
                        SignalChannel.LUX,
                        SignalChannel.MICROPHONE_DBFS
                    ).forEach { ch ->
                        FilterChip(
                            selected = coherencePair.second == ch,
                            onClick = { vm.setCoherencePair(coherencePair.first, ch) },
                            label = { Text(ch.label.substringBefore(" ")) }
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                val pw = snapshot.pairwiseCoherence
                if (pw == null) {
                    Text("Collect >= 16 samples on both channels to compute regression, lag correlogram, and Welch spectral coherence.", style = MaterialTheme.typography.bodySmall, color = TextMuted)
                } else {
                    Text(
                        "Pearson r = ${"%+.3f".format(pw.pearsonR)} | R² = ${"%.3f".format(pw.rSquared)} | Peak Lag r = ${"%+.3f".format(pw.peakCrossCorr)} (@ lag ${pw.bestLagSamples})",
                        style = MonoReadoutSmall,
                        color = TelemetryCyan
                    )
                    Text(
                        "Linear Fit: y = ${"%.3f".format(pw.slope)}·x + ${"%.3f".format(pw.intercept)}",
                        style = MonoReadoutSmall,
                        color = MagneticAmber
                    )
                    Spacer(Modifier.height(8.dp))
                    PhaseScatterChart(
                        points = pw.scatterPoints,
                        slope = pw.slope,
                        intercept = pw.intercept,
                        labelA = pw.channelALabel,
                        labelB = pw.channelBLabel
                    )
                    Spacer(Modifier.height(8.dp))
                    Text("Lagged Cross-Correlation Correlogram", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                    CorrelogramChart(lags = pw.lagCorrelations, bestLag = pw.bestLagSamples)
                    Spacer(Modifier.height(8.dp))
                    Text("Welch Magnitude-Squared Spectral Coherence C²(f)", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                    CoherenceSpectrumChart(
                        freqs = pw.coherenceFrequenciesHz,
                        values = pw.coherenceValues,
                        peakFreqHz = pw.peakCoherenceFreqHz,
                        peakVal = pw.peakCoherenceValue
                    )
                }
            }
        }

        // 5. ISO Acoustic Octave Bands & Hardware Bias Telemetry
        item {
            InstrumentCard(
                title = "ISO Octave Acoustic Energy & Hardware Biases",
                evidence = EvidenceCategory.DERIVED,
                accentColor = AcousticViolet
            ) {
                OctaveBandBarChart(bands = audio.octaveBands, accentColor = AcousticViolet)
                if (audio.isCapturing) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "dBFS: ${"%.1f".format(audio.relativeDbFs)} | dBA*: ${"%.1f".format(audio.weightedDbaApprox)} | dBC*: ${"%.1f".format(audio.weightedDbcApprox)} | Crest: ${"%.1f".format(audio.crestFactorDb)} dB",
                        style = MonoReadoutSmall,
                        color = AcousticViolet
                    )
                    Text(
                        "ZCR: ${"%.0f".format(audio.zeroCrossingRateHz)} Hz | Flatness: ${"%.2f".format(audio.spectralFlatness)} | Roll-off: ${"%.0f".format(audio.spectralRollOffHz)} Hz | THD: ${"%.1f".format(audio.thdPercent)}%",
                        style = MonoReadoutSmall,
                        color = TextSecondary
                    )
                }
                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                Text("Allan Stability & Factory Uncalibrated Biases", style = MaterialTheme.typography.labelMedium, color = TelemetryCyan)
                Text(
                    "Allan Dev -> Accel: ${"%.4f".format(metrology.accelAllanDeviation)} m/s² | Gyro: ${"%.5f".format(metrology.gyroAllanDeviation)} rad/s | Mag: ${"%.3f".format(metrology.magAllanDeviation)} µT",
                    style = MonoReadoutSmall,
                    color = TextPrimary
                )
                metrology.hardwareGyroDriftRadS?.let { gBias ->
                    Text(
                        "HW Gyro Drift Bias: (${"%.4f".format(gBias.x)}, ${"%.4f".format(gBias.y)}, ${"%.4f".format(gBias.z)}) rad/s",
                        style = MonoReadoutSmall,
                        color = TextSecondary
                    )
                }
                magnetic.systemIronBiasUt?.let { mBias ->
                    Text(
                        "HW Mag Iron Bias: (${"%.1f".format(mBias.x)}, ${"%.1f".format(mBias.y)}, ${"%.1f".format(mBias.z)}) µT",
                        style = MonoReadoutSmall,
                        color = TextSecondary
                    )
                }
            }
        }

        // 6. Active Channel Summary Table
        if (snapshot.channelStats.isNotEmpty()) {
            item {
                InstrumentCard(
                    title = "Multi-Channel Telemetry Table (${snapshot.channelStats.size} Channels)",
                    evidence = EvidenceCategory.DERIVED,
                    accentColor = NominalGreen
                ) {
                    snapshot.channelStats.forEach { st ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 3.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(st.label.take(18), style = MonoReadoutSmall, color = TextPrimary, modifier = Modifier.weight(1.2f))
                            Text("μ=${"%.2f".format(st.mean)}", style = MonoReadoutSmall, color = TelemetryCyan, modifier = Modifier.weight(0.9f))
                            Text("σ=${"%.2f".format(st.stdDev)}", style = MonoReadoutSmall, color = MagneticAmber, modifier = Modifier.weight(0.8f))
                            Text("SNR ${"%.0f".format(st.snrDb)}dB", style = MonoReadoutSmall, color = NominalGreen, modifier = Modifier.weight(0.8f))
                        }
                    }
                }
            }
        }
    }
}
