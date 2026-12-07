package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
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
import com.example.core.dsp.FilterType
import com.example.core.dsp.WindowType
import com.example.core.interpretation.ScientificInterpreter
import com.example.core.model.EvidenceCategory
import com.example.core.sensor.SignalChannel
import com.example.ui.EnvironViewModel
import com.example.ui.charts.ChartSeries
import com.example.ui.charts.FixedMetricRow
import com.example.ui.charts.InstrumentCard
import com.example.ui.charts.MultiChannelWaveformChart
import com.example.ui.charts.OctaveBandBarChart
import com.example.ui.charts.ScientificExplanationBlock
import com.example.ui.charts.SpectrogramWaterfallChart
import com.example.ui.charts.SpectrumPlotChart
import com.example.ui.theme.AcousticViolet
import com.example.ui.theme.AlertCoral
import com.example.ui.theme.MagneticAmber
import com.example.ui.theme.MonoReadoutLarge
import com.example.ui.theme.MonoReadoutSmall
import com.example.ui.theme.NominalGreen
import com.example.ui.theme.TelemetryCyan
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FrequencyLabScreen(vm: EnvironViewModel) {
    val freqState by vm.frequencyState.collectAsStateWithLifecycle()
    val spec = freqState.spectrum

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("frequency_lab_screen"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            InstrumentCard(
                title = "DSP Channel, Window & IIR Filter",
                evidence = EvidenceCategory.DERIVED,
                accentColor = AcousticViolet
            ) {
                Text("Input Signal Channel:", style = MaterialTheme.typography.labelMedium, color = TextSecondary)
                Spacer(Modifier.height(4.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(
                        SignalChannel.ACCEL_MAG,
                        SignalChannel.ACCEL_X,
                        SignalChannel.ACCEL_Y,
                        SignalChannel.ACCEL_Z,
                        SignalChannel.LINEAR_ACCEL_MAG,
                        SignalChannel.JERK_MAG,
                        SignalChannel.GYRO_MAG,
                        SignalChannel.MAG_TOTAL,
                        SignalChannel.PRESSURE,
                        SignalChannel.LUX,
                        SignalChannel.MICROPHONE_DBFS,
                        SignalChannel.MICROPHONE_PCM
                    ).forEach { ch ->
                        FilterChip(
                            selected = freqState.selectedChannel == ch,
                            onClick = { vm.setFrequencyChannel(ch) },
                            label = { Text(ch.label, maxLines = 1, softWrap = false) }
                        )
                    }
                }

                Spacer(Modifier.height(8.dp))
                Text("FFT Window Function:", style = MaterialTheme.typography.labelMedium, color = TextSecondary)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    WindowType.entries.forEach { win ->
                        FilterChip(
                            selected = freqState.windowType == win,
                            onClick = { vm.setWindowType(win) },
                            label = { Text(win.label, maxLines = 1, softWrap = false) }
                        )
                    }
                }

                Spacer(Modifier.height(8.dp))
                Text("Biquad Filter (${freqState.filterType.label}):", style = MaterialTheme.typography.labelMedium, color = TextSecondary)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterType.entries.forEach { ft ->
                        FilterChip(
                            selected = freqState.filterType == ft,
                            onClick = { vm.setFrequencyFilter(ft, freqState.filterCutoffHz, freqState.filterCutoffHighHz) },
                            label = { Text(ft.label, maxLines = 1, softWrap = false) }
                        )
                    }
                }
                if (freqState.filterType != FilterType.NONE) {
                    val maxCutoff = ((spec?.nyquistHz ?: 25f) * 0.9f).coerceAtLeast(5f)
                    FixedMetricRow("Filter Cutoff", "${"%.1f".format(freqState.filterCutoffHz)} Hz", AcousticViolet)
                    Slider(
                        value = freqState.filterCutoffHz.coerceIn(0.5f, maxCutoff),
                        onValueChange = { vm.setFrequencyFilter(freqState.filterType, it, freqState.filterCutoffHighHz) },
                        valueRange = 0.5f..maxCutoff
                    )
                }
            }
        }

        item {
            InstrumentCard(
                title = "Live FFT Power Spectrum (${freqState.selectedChannel.label})",
                evidence = EvidenceCategory.DERIVED,
                accentColor = AcousticViolet
            ) {
                SpectrumPlotChart(
                    spectrum = spec,
                    unit = freqState.selectedChannel.unit,
                    accentColor = AcousticViolet
                )
                Spacer(Modifier.height(8.dp))
                FixedMetricRow(
                    label = "Sample Rate / Nyquist",
                    value = spec?.let { "${"%.1f".format(it.effectiveSampleRateHz)} / ${"%.1f".format(it.nyquistHz)} Hz" } ?: "-- Hz",
                    valueColor = TelemetryCyan
                )
                FixedMetricRow(
                    label = "Resolution Δf / RMS",
                    value = spec?.let { "${"%.2f".format(it.frequencyResolutionHz)} Hz / ${"%.3f".format(it.rms)}" } ?: "--",
                    valueColor = TextSecondary
                )
                FixedMetricRow(
                    label = "Spectral Centroid / BW",
                    value = spec?.let { "${"%.1f".format(it.spectralCentroidHz)} / ${"%.1f".format(it.spectralBandwidthHz)} Hz" } ?: "--",
                    valueColor = TextSecondary
                )
                FixedMetricRow(
                    label = "Entropy / Aliasing Risk",
                    value = spec?.let {
                        "${"%.2f".format(it.spectralEntropy)} • ${if (it.aliasingRisk) "Near Nyquist" else "Nominal"}"
                    } ?: "--",
                    valueColor = if (spec?.aliasingRisk == true) MagneticAmber else NominalGreen
                )
            }
        }

        item {
            InstrumentCard(
                title = "STFT Spectrogram Waterfall",
                evidence = EvidenceCategory.DERIVED,
                accentColor = AcousticViolet
            ) {
                SpectrogramWaterfallChart(
                    slices = freqState.spectrogram,
                    nyquistHz = spec?.nyquistHz ?: 25f
                )
            }
        }

        item {
            InstrumentCard(
                title = "Time-Domain Signal (Raw vs Filtered)",
                evidence = EvidenceCategory.MEASURED,
                accentColor = TelemetryCyan
            ) {
                MultiChannelWaveformChart(
                    series = listOf(
                        ChartSeries("Raw", TextMuted, freqState.timeSeries.takeLast(96)),
                        ChartSeries("Filtered", TelemetryCyan, freqState.filteredSeries.takeLast(96))
                    ),
                    unit = freqState.selectedChannel.unit
                )
            }
        }

        item {
            InstrumentCard(
                title = "Dominant Peaks & Harmonics",
                evidence = EvidenceCategory.DERIVED,
                accentColor = MagneticAmber
            ) {
                val peaks = spec?.peaks.orEmpty().take(5)
                for (idx in 0 until 5) {
                    val pk = peaks.getOrNull(idx)
                    FixedMetricRow(
                        label = if (pk != null) "Peak #${idx + 1} (${"%.2f".format(pk.frequencyHz)} Hz)" else "Peak #${idx + 1}",
                        value = if (pk != null) "${"%.4f".format(pk.magnitude)} ${freqState.selectedChannel.unit} (${"%.1f".format(pk.psdDb)} dB)" else "--",
                        valueColor = if (pk != null) TextPrimary else TextMuted
                    )
                }
                FixedMetricRow(
                    label = "Detected Harmonics",
                    value = if (spec != null && spec.harmonics.isNotEmpty()) {
                        spec.harmonics.take(3).joinToString(", ") { "${it.order}x=${"%.1f".format(it.frequencyHz)}Hz" }
                    } else {
                        "None"
                    },
                    valueColor = if (spec != null && spec.harmonics.isNotEmpty()) MagneticAmber else TextMuted
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AudioLabScreen(vm: EnvironViewModel) {
    val context = LocalContext.current
    val audio by vm.audio.collectAsStateWithLifecycle()
    val audioSpec by vm.audioSpectrum.collectAsStateWithLifecycle()
    val audioSpectrogram by vm.audioSpectrogram.collectAsStateWithLifecycle()
    val savedClips by vm.savedAudioClips.collectAsStateWithLifecycle()

    var hasPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        )
    }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasPermission = granted
        if (granted) vm.startAudioCapture()
    }

    val explanation = remember(audio) { ScientificInterpreter.explainAudio(audio) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("audio_lab_screen"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (audio.isCapturing) {
            item {
                Surface(
                    color = AlertCoral.copy(alpha = 0.20f),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.Mic, contentDescription = "Microphone Active", tint = AlertCoral)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = if (audio.isRecordingWav) "MICROPHONE ACTIVE • SAVING WAV" else "MICROPHONE ACTIVE • LIVE DSP",
                            style = MonoReadoutSmall,
                            color = AlertCoral,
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
                title = "Acoustic Acquisition Controls",
                evidence = if (audio.isCapturing) EvidenceCategory.MEASURED else EvidenceCategory.UNKNOWN,
                accentColor = if (audio.isCapturing) AlertCoral else AcousticViolet
            ) {
                if (!hasPermission) {
                    Text(
                        "Microphone permission is required for live acoustic waveform, FFT spectrum, spectrogram, and WAV recording.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary
                    )
                    Spacer(Modifier.height(8.dp))
                    Button(
                        onClick = { permissionLauncher.launch(Manifest.permission.RECORD_AUDIO) },
                        modifier = Modifier.testTag("request_mic_permission_button")
                    ) {
                        Icon(Icons.Default.Mic, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("Grant Microphone Permission", maxLines = 1, softWrap = false)
                    }
                } else {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = { if (audio.isCapturing) vm.stopAudioCapture() else vm.startAudioCapture() },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (audio.isCapturing) AlertCoral else NominalGreen
                            ),
                            modifier = Modifier.testTag("toggle_audio_capture_button")
                        ) {
                            Icon(if (audio.isCapturing) Icons.Default.MicOff else Icons.Default.Mic, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text(if (audio.isCapturing) "Stop Analysis" else "Start Live Mic", maxLines = 1, softWrap = false)
                        }
                        if (audio.isCapturing) {
                            OutlinedButton(
                                onClick = { vm.toggleWavRecording() },
                                modifier = Modifier.testTag("toggle_wav_record_button")
                            ) {
                                Icon(
                                    if (audio.isRecordingWav) Icons.Default.Stop else Icons.Default.FiberManualRecord,
                                    contentDescription = null,
                                    tint = AlertCoral,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(4.dp))
                                Text(if (audio.isRecordingWav) "Save WAV" else "Rec WAV", maxLines = 1, softWrap = false)
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${"%.1f".format(audio.relativeDbFs)} dBFS",
                            style = MonoReadoutLarge,
                            color = AcousticViolet,
                            maxLines = 1,
                            softWrap = false
                        )
                        Text(
                            text = "Peak ${"%.1f".format(audio.dominantFrequencyHz)} Hz",
                            style = MonoReadoutSmall,
                            color = TelemetryCyan,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    FixedMetricRow(
                        label = "Weighted dBA* / dBC*",
                        value = "${"%.1f".format(audio.weightedDbaApprox)} / ${"%.1f".format(audio.weightedDbcApprox)}",
                        valueColor = TelemetryCyan
                    )
                    FixedMetricRow(
                        label = "Crest Factor / THD",
                        value = "${"%.1f".format(audio.crestFactorDb)} dB / ${"%.1f".format(audio.thdPercent)}%",
                        valueColor = TextPrimary
                    )
                    FixedMetricRow(
                        label = "ZCR / Flatness",
                        value = "${"%.0f".format(audio.zeroCrossingRateHz)} Hz / ${"%.2f".format(audio.spectralFlatness)}",
                        valueColor = TextPrimary
                    )
                    FixedMetricRow(
                        label = "Spectral Roll-off",
                        value = "${"%.0f".format(audio.spectralRollOffHz)} Hz",
                        valueColor = TextSecondary
                    )
                    FixedMetricRow(
                        label = "Classification / Harmonics",
                        value = "${audio.classification} (${audio.harmonicCount})",
                        valueColor = TextSecondary
                    )
                    FixedMetricRow(
                        label = "Sample Rate",
                        value = "${audio.sampleRateHz} Hz",
                        valueColor = TextSecondary
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Mic Hardware (${audio.hardwareMicCount}): ${audio.hardwareMicSummary}",
                        style = MonoReadoutSmall,
                        color = TextMuted,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        item {
            InstrumentCard(
                title = "ISO 9-Band Octave Energy Analyzer",
                evidence = if (audio.isCapturing) EvidenceCategory.DERIVED else EvidenceCategory.UNKNOWN,
                accentColor = AcousticViolet
            ) {
                OctaveBandBarChart(bands = audio.octaveBands, accentColor = AcousticViolet)
                Spacer(Modifier.height(4.dp))
                Text(
                    "Note: dBA*/dBC* and octave band levels are uncalibrated digital dBFS-referenced estimates unless calibrated against a Class 1/2 SPL reference.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted
                )
            }
        }

        item {
            InstrumentCard(
                title = "Acoustic Waveform & FFT Spectrum",
                evidence = EvidenceCategory.MEASURED,
                accentColor = AcousticViolet
            ) {
                MultiChannelWaveformChart(
                    series = listOf(ChartSeries("PCM", AcousticViolet, audio.waveform)),
                    unit = "norm"
                )
                Spacer(Modifier.height(10.dp))
                SpectrumPlotChart(spectrum = audioSpec, unit = "norm", accentColor = AcousticViolet)
            }
        }

        item {
            InstrumentCard(
                title = "Acoustic Spectrogram",
                evidence = EvidenceCategory.DERIVED,
                accentColor = AcousticViolet
            ) {
                SpectrogramWaterfallChart(
                    slices = audioSpectrogram,
                    nyquistHz = (audio.sampleRateHz / 2f)
                )
            }
        }

        item {
            InstrumentCard(
                title = "Saved WAV Recordings (${savedClips.size})",
                evidence = EvidenceCategory.MEASURED,
                accentColor = TelemetryCyan
            ) {
                if (savedClips.isEmpty()) {
                    Text("No saved WAV clips yet.", style = MaterialTheme.typography.bodySmall, color = TextMuted)
                } else {
                    savedClips.forEach { clip ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                Text(
                                    text = clip.fileName,
                                    style = MonoReadoutSmall,
                                    color = TextPrimary,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${"%.1f".format(clip.durationMs / 1000f)}s @ ${clip.sampleRateHz} Hz",
                                    style = MonoReadoutSmall,
                                    color = TextMuted,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                            IconButton(onClick = { vm.playAudioClip(clip) }) {
                                Icon(Icons.Default.PlayArrow, contentDescription = "Play WAV clip", tint = NominalGreen)
                            }
                            IconButton(onClick = { vm.deleteAudioClip(clip) }) {
                                Icon(Icons.Default.Delete, contentDescription = "Delete WAV clip", tint = AlertCoral)
                            }
                        }
                    }
                }
            }
        }

        item {
            ScientificExplanationBlock(explanation)
        }
    }
}
