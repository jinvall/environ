# Known Limitations & Scientific Boundaries

1. **Magnetometer vs RF**: Built-in smartphone magnetometers sample DC and low-frequency magnetic flux (µT), not radio-frequency transmissions. Genuine RF spectrum analysis requires compatible external SDR/RF hardware via USB OTG or Wi-Fi gateway.
2. **Internal vs Ambient Temperature**: Battery and CPU thermal zones reflect device self-heating and cannot be used as room ambient temperature. Only `Sensor.TYPE_AMBIENT_TEMPERATURE` (if present) or external probes measure ambient air temperature.
3. **Single-Point Spatial Observation**: One smartphone cannot reconstruct a true 3D spatial field away from the device or localize an unknown emitter without multi-point measurements.
4. **Dead Reckoning Drift**: Double integration of linear acceleration accumulates quadratic drift; ENVIRON damps velocity/position estimates and labels them `DERIVED` with high uncertainty.
5. **Optical Flicker**: Standard smartphone camera rolling shutter and auto-exposure constrain high-frequency (100/120+ Hz) optical flicker measurement.
6. **Air Quality / Gas / Radiation / Thermal Imaging**: Standard smartphones lack these sensors; dedicated `ExternalSensorPlugin` interfaces are provided without fabricated data.
7. **Background Acquisition**: Android OS background power limits may throttle high-rate sampling when screen is off despite Foreground Service usage.
