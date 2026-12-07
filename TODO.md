# TODO & Implementation Tracking

## Completed Tasks
- [x] Foundation: Gradle config, unique `applicationId`, dark observatory theme, local Google Fonts, custom adaptive launcher icon
- [x] Dynamic sensor discovery (`Sensor.TYPE_ALL`) and sensor health center
- [x] Math, coordinate frame transforms, and Madgwick/Complementary sensor fusion
- [x] Real-time OpenGL ES 2.0 interactive 3D smartphone & vector visualization
- [x] Radix-2 FFT, windowing, Biquad IIR filtering, PSD, harmonics, and STFT spectrogram
- [x] Magnetic Lab with Figure-8 hard/soft-iron calibration and anomaly detection
- [x] Multi-algorithm anomaly detection (Z-score, MAD, EWMA, Page-Hinkley, Isolation Forest) & profile baselines
- [x] Multi-sensor correlation engine and 10-point scientific interpretation + narrative engine
- [x] Audio Lab (`AudioRecord`, live FFT/spectrogram, WAV recording & playback)
- [x] Environment Lab (Barometer, Light, GNSS satellites, Device thermal telemetry, CameraX optical analysis)
- [x] Room persistence, Observation Sessions, Synchronized Playback, CSV/JSON/WAV/PDF/ZIP exports
- [x] Offline deterministic AI analyst + opt-in Firebase AI Logic (Gemini) & Custom HTTP provider
- [x] External hardware plugin architecture with real USB OTG & BLE scanning
- [x] Hardware microphone discovery in Sensor Inventory (`AudioManager`), live `MICROPHONE_PCM`/`MICROPHONE_DBFS` signal channels, IEC A/C weighting, THD, flatness, roll-off, and 9-band ISO octave analyzer
- [x] Full Analytics Suite (`AnalyticsEngine`, `AnalyticsSuiteScreen`): descriptive/higher-order moments, Allan Deviation, ISO vibration velocity, WMM geomagnetic residual, NxN correlation heatmap, correlogram, phase scatter (`R²`), Welch coherence, empirical histogram, and CSV export
- [x] Automated scientific unit tests and Robolectric UI/database/microphone tests (16/16 passing)

## Remaining / Future Extensions
- [ ] Protocol-specific GATT parsers for individual third-party commercial BLE environmental meters
- [ ] Multi-device synchronized observation networking
