# Sensor Capabilities & Hardware Matrix

ENVIRON performs runtime discovery using `SensorManager.getSensorList(Sensor.TYPE_ALL)` and builds the UI dynamically around the device's actual sensors:
- **Motion**: Accelerometer, Linear Acceleration, Gyroscope, Gravity, Rotation Vector, Game Rotation Vector, Geomagnetic Rotation Vector, Significant Motion, Step Detector/Counter, Tilt/Motion/Stationary detectors, Vendor motion types.
- **Magnetic**: 3-Axis Magnetometer (calibrated & uncalibrated).
- **Environmental**: Barometer (`TYPE_PRESSURE`), Ambient Light (`TYPE_LIGHT`), Proximity (`TYPE_PROXIMITY`), Relative Humidity (`TYPE_RELATIVE_HUMIDITY`), Ambient Temperature (`TYPE_AMBIENT_TEMPERATURE`).
- **Positioning**: `LocationManager` + `GnssStatus` (GNSS vs Network distinction, satellite count, C/N0, `GeomagneticField` declination).
- **Audio & Optical**: `AudioRecord` PCM microphone capture (with explicit `RECORD_AUDIO`) and optional CameraX `ImageAnalysis` (with explicit `CAMERA`).
- **Device Telemetry**: `BatteryManager`, `PowerManager.ThermalStatus`, `/sys/class/thermal`, `ActivityManager.MemoryInfo`, `WifiManager`/`ConnectivityManager`/`TelephonyManager` metadata.
