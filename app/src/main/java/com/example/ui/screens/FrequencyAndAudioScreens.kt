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
import com.example.ui.theme.MonoReadoutMedium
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
                            label = { Text(ch.label) }
                        )
                    }
                }

                Spacer(Modifier.height(8.dp))
                Text("FFT Window Function:", style = MaterialTheme.typography.labelMedium, color = TextSecondary)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    WindowType.entries.forEach { win ->
                        FilterChip(
                            selected = freqState.windowType == win,
                            onClick = { vm.setWindowType(win) },
                            label = { Text(win.label) }
                        )
                    }
                }

                Spacer(Modifier.height(8.dp))
                Text("Biquad Filter (${freqState.filterType.label}):", style = MaterialTheme.typography.labelMedium, color = TextSecondary)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterType.entries.forEach { ft ->
                        FilterChip(
                            selected = freqState.filterType == ft,
                            onClick = { vm.setFrequencyFilter(ft, freqState.filterCutoffHz, freqState.filterCutoffHighHz) },
                            label = { Text(ft.label) }
                        )
                    }
                }
                if (freqState.filterType != FilterType.NONE) {
                    val maxCutoff = ((spec?.nyquistHz ?: 25f) * 0.9f).coerceAtLeast(5f)
                    Text("Cutoff: ${"%.1f".format(freqState.filterCutoffHz)} Hz", style = MonoReadoutSmall, color = AcousticViolet)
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
                if (spec != null) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "Fs=${"%.1f".format(spec.effectiveSampleRateHz)} Hz | Nyquist=${"%.1f".format(spec.nyquistHz)} Hz | Δf=${"%.2f".format(spec.frequencyResolutionHz)} Hz",
                        style = MonoReadoutSmall,
                        color = TelemetryCyan
                    )
                    Text(
                        text = "RMS=${"%.3f".format(spec.rms)} | Centroid=${"%.1f".format(spec.spectralCentroidHz)} Hz | BW=${"%.1f".format(spec.spectralBandwidthHz)} Hz | Entropy=${"%.2f".format(spec.spectralEntropy)}",
                        style = MonoReadoutSmall,
                        color = TextSecondary
                    )
                    if (spec.aliasingRisk) {
                        Text(
                            text = "Aliasing Caution: Strong spectral energy near Nyquist limit (${"%.1f".format(spec.nyquistHz)} Hz). Raise sampling mode if hardware supports it.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MagneticAmber
                        )
                    }
                }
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
                if (spec == null || spec.peaks.isEmpty()) {
                    Text("No significant narrowband spectral peaks above noise floor.", style = MaterialTheme.typography.bodySmall, color = TextMuted)
                } else {
                    spec.peaks.forEachIndexed { idx, pk ->
                        Text(
                            "#${idx + 1}: ${"%.2f".format(pk.frequencyHz)} Hz — Amp ${"%.4f".format(pk.magnitude)} ${freqState.selectedChannel.unit} (${"%.1f".format(pk.psdDb)} dB)",
                            style = MonoReadoutSmall,
                            color = TextPrimary
                        )
                    }
                    if (spec.harmonics.isNotEmpty()) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "Harmonics: ${spec.harmonics.joinToString(" | ") { "${it.order}x=${"%.1f".format(it.frequencyHz)} Hz" }}",
                            style = MonoReadoutSmall,
                            color = MagneticAmber
                        )
                    }
                }
            }
        }
    }
}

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
                            text = if (audio.isRecordingWav) "MICROPHONE ACTIVE • SAVING WAV FILE" else "MICROPHONE ACTIVE • LIVE ACOUSTIC ANALYSIS",
                            style = MonoReadoutSmall,
                            color = AlertCoral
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
                        Text("Grant Microphone Permission")
                    }
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { if (audio.isCapturing) vm.stopAudioCapture() else vm.startAudioCapture() },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (audio.isCapturing) AlertCoral else NominalGreen
                            ),
                            modifier = Modifier.testTag("toggle_audio_capture_button")
                        ) {
                            Icon(if (audio.isCapturing) Icons.Default.MicOff else Icons.Default.Mic, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text(if (audio.isCapturing) "Stop Analysis" else "Start Live Mic")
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
                                Text(if (audio.isRecordingWav) "Save WAV" else "Rec WAV")
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "${"%.1f".format(audio.relativeDbFs)} dBFS | Peak ${"%.1f".format(audio.dominantFrequencyHz)} Hz",
                        style = MonoReadoutLarge,
                        color = AcousticViolet
                    )
                    Text(
                        text = "Weighted: ${"%.1f".format(audio.weightedDbaApprox)} dBA* / ${"%.1f".format(audio.weightedDbcApprox)} dBC* | Crest Factor: ${"%.1f".format(audio.crestFactorDb)} dB",
                        style = MonoReadoutSmall,
                        color = TelemetryCyan
                    )
                    Text(
                        text = "ZCR: ${"%.0f".format(audio.zeroCrossingRateHz)} Hz | Flatness: ${"%.2f".format(audio.spectralFlatness)} | Roll-off: ${"%.0f".format(audio.spectralRollOffHz)} Hz | THD: ${"%.1f".format(audio.thdPercent)}%",
                        style = MonoReadoutSmall,
                        color = TextPrimary
                    )
                    Text(
                        text = "Classification: ${audio.classification} | Harmonics: ${audio.harmonicCount} | Fs: ${audio.sampleRateHz} Hz",
                        style = MonoReadoutSmall,
                        color = TextSecondary
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Mic Hardware (${audio.hardwareMicCount}): ${audio.hardwareMicSummary}",
                        style = MonoReadoutSmall,
                        color = TextMuted
                    )
                }
            }
        }

        item {
            InstrumentCard(
                title = "ISO 9-Band Octave Energy Analyzer (31.5 Hz – 8 kHz)",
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
                            Column(modifier = Modifier.weight(1f)) {
                                Text(clip.fileName, style = MonoReadoutSmall, color = TextPrimary)
                                Text("${clip.durationMs / 1000f}s @ ${clip.sampleRateHz} Hz", style = MonoReadoutSmall, color = TextMuted)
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
