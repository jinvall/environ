# API Compatibility

- **minSdk**: 24 (Android 7.0) with runtime `Build.VERSION.SDK_INT` guards for Android 10 (API 29 `PowerManager.ThermalStatus`), Android 12 (API 31 `BLUETOOTH_SCAN`/`HIGH_SAMPLING_RATE_SENSORS`), Android 13 (API 33 `POST_NOTIFICATIONS`), and Android 14 (API 34 `foregroundServiceType="dataSync"`).
- **targetSdk / compileSdk**: 36.
- **Google Play Compliance**: Uses Android Photo Picker / SAF / app-specific `FileProvider` without broad external storage permissions or prohibited Creator Program permissions.
