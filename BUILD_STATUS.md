# Build & Verification Status

## Build Configuration
- **Application ID**: `com.aistudio.environ.obsxqm`
- **Namespace**: `com.example`
- **SDK Levels**: `compileSdk = 36` (minorApiLevel 1), `targetSdk = 36`, `minSdk = 24`
- **Language / UI**: Kotlin + Jetpack Compose (Material 3)
- **Local Persistence**: Room (`EnvironDatabase` v1) + Jetpack DataStore (`SettingsRepository`)
- **Cloud AI Integration**: Firebase AI Logic (`Firebase.ai` + Firebase App Check) gated behind explicit opt-in consent, alongside an always-available offline deterministic scientific analyst

## Compilation Status
- **`compile_applet`**: **PASSED** (`Build succeeded - the applet is compiled`)
- **KSP / Room Schema & Codegen**: **PASSED**

## Test Execution Summary (`gradle :app:testDebugUnitTest`)
- **Total Tests Executed**: **12**
- **Passed**: **12** (0 failed, 0 errors, 0 skipped)

### Breakdown by Test Suite
1. **`com.example.ScientificEnginesTest`** (8/8 passed):
   - Vector & quaternion rotation magnitude preservation
   - Hard-iron magnetic calibration offset centering
   - Radix-2 FFT peak detection & 2nd harmonic detection on 10 Hz + 20 Hz test signal
   - Biquad low-pass IIR filter attenuation
   - Madgwick 6-DOF sensor fusion convergence
   - Anomaly detector spike flagging & baseline preservation
   - 4D `LightweightIsolationForest` outlier scoring
   - `CorrelationEngine` lagged cross-correlation peak detection
2. **`com.example.ExampleRobolectricTest`** (3/3 passed, SDK 36):
   - Application string resource verification (`Environ`)
   - In-memory Room database profile initialization & session persistence
   - Jetpack Compose `EnvironRootApp` UI render & primary tab navigation smoke test (`Overview` -> `Magnetic Lab` -> `Anomalies`)
3. **`com.example.ExampleUnitTest`** (1/1 passed):
   - Baseline JVM unit test sanity check

## Environment Notes
- Hardware sensor telemetry (`SensorManager`), GNSS satellite status (`GnssStatus`), `AudioRecord`, CameraX optical metrics, USB OTG, and BLE scanning require physical Android device hardware to produce live readings; on devices or emulators missing specific sensors, those channels explicitly report `Unavailable` rather than fabricating data.
