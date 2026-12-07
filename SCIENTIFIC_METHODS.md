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
- **Anomaly Detection**: Welford long-term mean/std Z-score, Median Absolute Deviation (`0.6745 * |x - med| / MAD`), Page-Hinkley cumulative change-point test, 16-tree 4D Isolation Forest, narrowband spectral entropy trigger, and acoustic `mic_dbfs` burst monitoring.
- **Baseline Integrity**: Baselines freeze updates during strong anomalies (`>= 0.85 * threshold`) or manual freeze.
- **Correlation**: Pearson `r`, lagged normalized cross-correlation, frequency-domain peak coincidence, and temporal anomaly clustering. Correlation never asserts causation.

## 6. Analytics Suite & Metrology
- **Distribution & Higher-Order Moments**: Min/Max, Mean, Median, P5, P95, IQR, Standard Deviation, MAD, Sample Skewness, Excess Kurtosis, Crest Factor, SNR (`20 * log10(signal / (1.4826 * MAD))`), OLS Linear Drift Slope (`unit/s`), Stationarity Score (`0..100%`), and Overlapping Allan Deviation (`σ_A`).
- **Multivariate Coherence & Phase Scatter**: `N x N` cross-channel Pearson heatmap, lagged cross-correlation correlogram (`[-12, +12]` samples), linear regression slope/`R²`, and Welch overlapping-window magnitude-squared spectral coherence `C_xy(f) = |P_xy(f)|^2 / (P_xx(f) * P_yy(f))`.
- **Acoustic Descriptors**: IEC 61672 A- and C-weighting curves (`dBA*`/`dBC*`), ZCR (Hz), Wiener Spectral Flatness, 85% Spectral Roll-Off (Hz), THD (%), and 9-band ISO octave levels (`31.5 Hz` – `8 kHz`).
- **Kinematics & Atmospheric Metrology**: 3D mechanical jerk `|da/dt|`, leaky-integrated ISO 10816 vibration velocity (`mm/s`), ISA barometric variometer (`m/s`), ISA air density `ρ = P / (R * T)`, and Magnus-Tetens dew point (`°C`).
