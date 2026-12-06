# ENVIRON
**Portable Android Environmental Intelligence, Sensor Fusion, Spatial Awareness & Anomaly Detection Platform**

ENVIRON transforms a standard Android smartphone into a scientific observation instrument. It discovers all accessible hardware sensors at runtime, performs real-time 3D spatial sensor fusion, executes native Kotlin DSP/FFT spectral analysis, detects statistical anomalies against dual profile-scoped baselines, correlates multi-sensor events, and translates physical measurements into transparent natural-language interpretations.

## Core Capabilities
- **Dynamic Hardware Discovery & Health Center**: Enumerates `Sensor.TYPE_ALL` with metadata, jitter, dropped samples, saturation, and stale-reading diagnostics.
- **Interactive 3D Spatial Observatory (OpenGL ES 2.0)**: Real-time smartphone pose driven by Android Rotation Vector, Madgwick 9-DOF/6-DOF AHRS, or Complementary filter with gravity, magnetic, linear acceleration, compass ring, trails, orthographic/perspective camera, and snapshot comparison.
- **Frequency & DSP Laboratory**: Radix-2 Cooley-Tukey FFT, Hann/Hamming/Blackman/Rectangular windows, Biquad Low-Pass/High-Pass/Band-Pass/Notch filters, PSD, harmonics, spectral entropy, Nyquist/aliasing warnings, and STFT waterfall spectrogram.
- **Magnetic Field Laboratory**: 3-axis flux density (µT), inclination, GNSS declination, Figure-8 hard-iron/soft-iron calibration, and orientation-independent anomaly tracking.
- **Audio & Optical Analysis**: Explicit-permission `AudioRecord` PCM capture, FFT, spectrogram, WAV export/replay, plus optional CameraX luminance & McCamy CCT estimation.
- **Offline-First Persistence & Export**: Room/SQLite batched time-series storage, synchronized session playback, and CSV/JSON/WAV/PDF/ZIP export.
- **Privacy & AI Scientific Analyst**: Offline deterministic analyst always active; optional Gemini (Firebase AI Logic) or custom HTTP endpoint strictly gated behind explicit user consent.
