# ENVIRON Architecture Overview

## Layered Modular Design
- `core/model`: Domain telemetry models and `EvidenceCategory` taxonomy (`MEASURED`, `DERIVED`, `INFERRED`, `UNKNOWN`).
- `core/math`: `Vec3`, `Quat`, and `CoordinateFrames` (Device frame <-> World ENU transformation, hard/soft-iron calibration).
- `core/fusion`: `SensorFusionEngine` supporting `TYPE_ROTATION_VECTOR`, Madgwick 9-DOF MARG, Madgwick 6-DOF IMU, and Complementary filters with stationary gyro bias tracking.
- `core/dsp`: `DspEngine` implementing window functions, Radix-2 FFT, Biquad IIR filters, harmonic detection, and spectral descriptors.
- `core/sensor`: `SensorAcquisitionManager`, `LocationPositioningManager`, `DeviceTelemetryMonitor`, `AudioCaptureEngine`, and `OpticalCameraAnalyzer`.
- `core/anomaly`: `AnomalyDetector` (Welford Z-score, MAD, EWMA, Page-Hinkley, Isolation Forest, spectral entropy) and dual short/long-term baselines.
- `core/correlation`: `CorrelationEngine` (Pearson, lagged cross-correlation, spectral overlap, temporal clustering).
- `core/interpretation` & `core/ai`: 10-point scientific explanations, event-driven narrative engine, offline deterministic analyst, and opt-in Gemini/Custom AI integration.
- `core/database`: Room `EnvironDatabase` with batched sample transactions and `ObservationRepository`.
- `core/hardware`: Extensible `ExternalSensorPlugin` interfaces with real USB OTG and BLE scanning.
- `core/export`: Native CSV, JSON, WAV, `PdfDocument`, and ZIP observation exporter.
- `ui/`: Jetpack Compose Material 3 dark observatory theme, OpenGL ES 2.0 3D spatial renderer, Compose Canvas charts, and 14 adaptive laboratory screens.
