# Testing & Validation Guide

## Automated Test Suites (`app/src/test/java/com/example/`)
1. `ScientificEnginesTest.kt`:
   - Quaternion & ENU coordinate frame rotation magnitude/orthogonality verification
   - Hard-iron magnetic ellipsoid calibration & magnitude
   - Radix-2 FFT peak & harmonic accuracy on synthetic 10 Hz + 20 Hz signals
   - Biquad Low-Pass IIR attenuation verification
   - Madgwick 6-DOF convergence under stationary gravity
   - Anomaly detector spike detection & baseline preservation
   - 4D Isolation Forest outlier scoring vs normal cluster
   - Lagged cross-correlation lag recovery
2. `ExampleRobolectricTest.kt`:
   - Application branding verification (`Environ`)
   - In-memory Room `EnvironDatabase` profile seeding and session persistence

Run via: `gradle :app:testDebugUnitTest`
