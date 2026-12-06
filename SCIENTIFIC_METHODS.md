# Scientific Methods & Mathematical Reference

## 1. Coordinate Conventions
- **Android Device Frame**: `+X` right, `+Y` up along screen, `+Z` out of screen face.
- **World Frame (ENU)**: `+X` East, `+Y` Magnetic/True North, `+Z` Up (anti-parallel to gravity).
- Transformations use unit quaternion rotation `v_world = q * v_device * q^-1`.

## 2. Sensor Fusion
- **Primary**: Android `TYPE_ROTATION_VECTOR` with stationary gyroscope bias adaptation.
- **Fallback**: Madgwick gradient-descent AHRS (9-DOF MARG with magnetic plausibility gating `15..110 µT`, or 6-DOF IMU) and Complementary filter (`alpha = 0.96`).

## 3. Magnetic Calculations
- Magnitude: `|B| = sqrt(Bx^2 + By^2 + Bz^2)` in microtesla (µT).
- Hard-iron offset: `O = (B_max + B_min) / 2` sampled during Figure-8 sweep.
- Diagonal soft-iron scaling: `S_i = avg_span / span_i`.
- Inclination: `atan2(-B_world_z, sqrt(B_world_x^2 + B_world_y^2))`.

## 4. Digital Signal Processing
- **Windowing**: Hann, Hamming, Blackman, Rectangular with coherent gain normalization (`2 / sum(w)`).
- **FFT**: Iterative Radix-2 Cooley-Tukey FFT (`N = 2^k`). Frequency resolution `Δf = Fs / N`, Nyquist `F_nyq = Fs / 2`.
- **Filtering**: Direct-form IIR Biquad filters (Low-Pass, High-Pass, Band-Pass, Notch).
- **Spectral Metrics**: Centroid, Bandwidth, Normalized Shannon Spectral Entropy, Harmonic search (`2x..5x`), Aliasing edge-energy check (`>= 0.85 * Nyquist`).

## 5. Anomaly & Correlation Methodology
- **Anomaly Detection**: Welford long-term mean/std Z-score, Median Absolute Deviation (`0.6745 * |x - med| / MAD`), Page-Hinkley cumulative change-point test, 16-tree 4D Isolation Forest, and narrowband spectral entropy trigger.
- **Baseline Integrity**: Baselines freeze updates during strong anomalies (`>= 0.85 * threshold`) or manual freeze.
- **Correlation**: Pearson `r`, lagged normalized cross-correlation, frequency-domain peak coincidence, and temporal anomaly clustering. Correlation never asserts causation.
