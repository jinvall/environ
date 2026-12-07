package com.example.ui.screens

import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.model.EvidenceCategory
import com.example.core.sensor.SignalChannel
import com.example.ui.EnvironViewModel
import com.example.ui.charts.CoherenceSpectrumChart
import com.example.ui.charts.CorrelationHeatmapChart
import com.example.ui.charts.CorrelogramChart
import com.example.ui.charts.FixedMetricCell
import com.example.ui.charts.FixedMetricRow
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
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    FixedMetricCell(
                        label = "Stationarity",
                        value = "${"%.0f".format(snapshot.stationarityIndexPct)}%",
                        valueColor = NominalGreen,
                        modifier = Modifier.weight(1f)
                    )
                    FixedMetricCell(
                        label = "ISO Vibration",
                        value = "${"%.2f".format(snapshot.vibrationSeverityMmS)} mm/s",
                        valueColor = TelemetryCyan,
                        modifier = Modifier.weight(1f)
                    )
                }
                Spacer(Modifier.height(8.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    FixedMetricCell(
                        label = "Acoustic (A-wt)",
                        value = snapshot.acousticComfortDbA?.let { "${"%.1f".format(it)} dBA*" } ?: "Mic Idle",
                        valueColor = AcousticViolet,
                        modifier = Modifier.weight(1f)
                    )
                    FixedMetricCell(
                        label = "WMM |B| Residual",
                        value = magnetic.earthFieldResidualUt?.let { "${"%+.1f".format(it)} µT" } ?: "Need GNSS",
                        valueColor = MagneticAmber,
                        modifier = Modifier.weight(1f)
                    )
                }
                Spacer(Modifier.height(6.dp))
                FixedMetricRow("ISO Class", metrology.isoVibrationClass, valueColor = TextSecondary)
                FixedMetricRow(
                    label = "Jerk & Tilt",
                    value = "${"%.2f".format(metrology.jerkMagMs3)} m/s³ | ${"%.1f".format(metrology.tiltFromVerticalDeg)}°",
                    valueColor = TextSecondary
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
                    Text(
                        "Awaiting live samples on ${selectedChannel.label}...",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                } else {
                    FixedMetricRow(
                        label = "${selectedStats.label} (${selectedStats.distributionShape})",
                        value = "N=${selectedStats.sampleCount} @ ${"%.1f".format(selectedStats.sampleRateHz)} Hz",
                        valueColor = TelemetryCyan
                    )
                    Spacer(Modifier.height(4.dp))
                    FixedMetricRow("Mean / Median", "${"%.3f".format(selectedStats.mean)} / ${"%.3f".format(selectedStats.median)} ${selectedStats.unit}")
                    FixedMetricRow("Min .. Max", "${"%.3f".format(selectedStats.min)} .. ${"%.3f".format(selectedStats.max)} ${selectedStats.unit}", valueColor = TextSecondary)
                    FixedMetricRow("P5 .. P95 / IQR", "${"%.3f".format(selectedStats.p5)}..${"%.3f".format(selectedStats.p95)} / ${"%.3f".format(selectedStats.iqr)}", valueColor = TextSecondary)
                    FixedMetricRow("StdDev σ / MAD", "${"%.4f".format(selectedStats.stdDev)} / ${"%.4f".format(selectedStats.mad)}", valueColor = TextSecondary)
                    FixedMetricRow("SNR / Crest Factor", "${"%.1f".format(selectedStats.snrDb)} dB / ${"%.2f".format(selectedStats.crestFactor)}", valueColor = MagneticAmber)
                    FixedMetricRow("Skewness / Kurtosis", "${"%+.2f".format(selectedStats.skewness)} / ${"%+.2f".format(selectedStats.excessKurtosis)}", valueColor = MagneticAmber)
                    FixedMetricRow("Allan σ_A / Drift", "${"%.4f".format(selectedStats.allanDeviation)} / ${"%+.4f".format(selectedStats.linearDriftPerSec)} /s", valueColor = NominalGreen)
                    FixedMetricRow("Stationarity Score", "${"%.0f".format(selectedStats.stationarityScore)}%", valueColor = NominalGreen)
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
                    FixedMetricRow("Pearson r / R²", "${"%+.3f".format(pw.pearsonR)} / ${"%.3f".format(pw.rSquared)}", valueColor = TelemetryCyan)
                    FixedMetricRow("Peak Lag Cross-Corr", "${"%+.3f".format(pw.peakCrossCorr)} (@ lag ${pw.bestLagSamples})", valueColor = TelemetryCyan)
                    FixedMetricRow("Linear Regression Fit", "y = ${"%.3f".format(pw.slope)}x + ${"%.3f".format(pw.intercept)}", valueColor = MagneticAmber)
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
                Spacer(Modifier.height(6.dp))
                FixedMetricRow(
                    label = "Level (dBFS / dBA* / dBC*)",
                    value = if (audio.isCapturing) "${"%.1f".format(audio.relativeDbFs)} / ${"%.1f".format(audio.weightedDbaApprox)} / ${"%.1f".format(audio.weightedDbcApprox)}" else "Mic Idle",
                    valueColor = if (audio.isCapturing) AcousticViolet else TextMuted
                )
                FixedMetricRow(
                    label = "Crest / ZCR / THD",
                    value = if (audio.isCapturing) "${"%.1f".format(audio.crestFactorDb)} dB | ${"%.0f".format(audio.zeroCrossingRateHz)} Hz | ${"%.1f".format(audio.thdPercent)}%" else "--",
                    valueColor = TextSecondary
                )
                FixedMetricRow(
                    label = "Flatness / 85% Roll-Off",
                    value = if (audio.isCapturing) "${"%.2f".format(audio.spectralFlatness)} | ${"%.0f".format(audio.spectralRollOffHz)} Hz" else "--",
                    valueColor = TextSecondary
                )
                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                Text("Allan Stability & Factory Uncalibrated Biases", style = MaterialTheme.typography.labelMedium, color = TelemetryCyan)
                FixedMetricRow("Allan σ_A Accel / Gyro", "${"%.4f".format(metrology.accelAllanDeviation)} m/s² | ${"%.5f".format(metrology.gyroAllanDeviation)} rad/s")
                FixedMetricRow("Allan σ_A Mag", "${"%.3f".format(metrology.magAllanDeviation)} µT")
                FixedMetricRow(
                    label = "HW Gyro Drift Bias (rad/s)",
                    value = metrology.hardwareGyroDriftRadS?.let { "${"%.3f".format(it.x)}, ${"%.3f".format(it.y)}, ${"%.3f".format(it.z)}" } ?: "Not exposed",
                    valueColor = TextSecondary
                )
                FixedMetricRow(
                    label = "HW Mag Iron Bias (µT)",
                    value = magnetic.systemIronBiasUt?.let { "${"%.1f".format(it.x)}, ${"%.1f".format(it.y)}, ${"%.1f".format(it.z)}" } ?: "Not exposed",
                    valueColor = TextSecondary
                )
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
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Channel", style = MaterialTheme.typography.labelSmall, color = TextMuted, maxLines = 1, softWrap = false, modifier = Modifier.width(136.dp))
                            Text("Mean", style = MaterialTheme.typography.labelSmall, color = TextMuted, maxLines = 1, softWrap = false, textAlign = TextAlign.End, modifier = Modifier.width(76.dp))
                            Text("StdDev", style = MaterialTheme.typography.labelSmall, color = TextMuted, maxLines = 1, softWrap = false, textAlign = TextAlign.End, modifier = Modifier.width(76.dp))
                            Text("SNR", style = MaterialTheme.typography.labelSmall, color = TextMuted, maxLines = 1, softWrap = false, textAlign = TextAlign.End, modifier = Modifier.width(72.dp))
                        }
                        HorizontalDivider()
                        snapshot.channelStats.forEach { st ->
                            Row(
                                modifier = Modifier.height(24.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = st.label,
                                    style = MonoReadoutSmall,
                                    color = TextPrimary,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.width(136.dp)
                                )
                                Text(
                                    text = "%.2f".format(st.mean),
                                    style = MonoReadoutSmall,
                                    color = TelemetryCyan,
                                    maxLines = 1,
                                    softWrap = false,
                                    textAlign = TextAlign.End,
                                    modifier = Modifier.width(76.dp)
                                )
                                Text(
                                    text = "%.2f".format(st.stdDev),
                                    style = MonoReadoutSmall,
                                    color = MagneticAmber,
                                    maxLines = 1,
                                    softWrap = false,
                                    textAlign = TextAlign.End,
                                    modifier = Modifier.width(76.dp)
                                )
                                Text(
                                    text = "${"%.0f".format(st.snrDb)} dB",
                                    style = MonoReadoutSmall,
                                    color = NominalGreen,
                                    maxLines = 1,
                                    softWrap = false,
                                    textAlign = TextAlign.End,
                                    modifier = Modifier.width(72.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
