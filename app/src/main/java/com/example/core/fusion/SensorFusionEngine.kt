package com.example.core.fusion

import com.example.core.math.CoordinateFrames
import com.example.core.math.Quat
import com.example.core.math.Vec3
import com.example.core.model.EvidenceCategory
import com.example.core.model.FusionAlgorithm
import com.example.core.model.OrientationState
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Multi-sensor orientation & spatial state fusion engine.
 * Supports Android fused rotation vector as primary when available,
 * and falls back to Madgwick MARG / IMU and Complementary filters.
 */
class SensorFusionEngine {
    private var qMadgwick: Quat = Quat.IDENTITY
    private var qComplementary: Quat = Quat.IDENTITY
    private var gyroBias: Vec3 = Vec3.ZERO
    private var velocityWorld: Vec3 = Vec3.ZERO
    private var positionWorld: Vec3 = Vec3.ZERO
    private var lastUpdateNs: Long = 0L

    private val madgwickBeta = 0.045f
    private val complementaryAlpha = 0.96f

    @Synchronized
    fun reset() {
        qMadgwick = Quat.IDENTITY
        qComplementary = Quat.IDENTITY
        gyroBias = Vec3.ZERO
        velocityWorld = Vec3.ZERO
        positionWorld = Vec3.ZERO
        lastUpdateNs = 0L
    }

    @Synchronized
    fun resetDeadReckoning() {
        velocityWorld = Vec3.ZERO
        positionWorld = Vec3.ZERO
    }

    @Synchronized
    fun update(
        timestampNs: Long,
        wallTimeMs: Long,
        accelDevice: Vec3?,
        gyroDevice: Vec3?,
        magCalibratedUt: Vec3?,
        gravityDevice: Vec3?,
        linearAccelDevice: Vec3?,
        rotationVector: FloatArray?,
        rotationVectorAccuracy: Int,
        magCalibrationQuality: String,
        magneticDeclinationDeg: Float?,
        preferredAlgorithm: FusionAlgorithm
    ): OrientationState {
        val dt = if (lastUpdateNs == 0L || timestampNs <= lastUpdateNs) {
            0.02f
        } else {
            ((timestampNs - lastUpdateNs) / 1_000_000_000.0).toFloat().coerceIn(0.001f, 0.2f)
        }
        lastUpdateNs = timestampNs

        val rawGyro = gyroDevice ?: Vec3.ZERO
        val rawAccel = accelDevice ?: gravityDevice ?: Vec3(0f, 0f, 9.80665f)

        // Stationary bias estimation: if gyro magnitude is small and accel is near 1g, adapt bias slowly
        val accelMag = rawAccel.magnitude()
        val isStationary = rawGyro.magnitude() < 0.035f && abs(accelMag - 9.80665f) < 0.35f
        if (isStationary && gyroDevice != null) {
            gyroBias = gyroBias * 0.98f + rawGyro * 0.02f
        }
        val unbiasedGyro = rawGyro - gyroBias

        // Update Madgwick filter
        val magPlausible = magCalibratedUt != null && magCalibratedUt.magnitude() in 15f..110f
        qMadgwick = if (magPlausible && magCalibratedUt != null && preferredAlgorithm != FusionAlgorithm.MADGWICK_IMU) {
            madgwickUpdate9Dof(qMadgwick, unbiasedGyro, rawAccel, magCalibratedUt, dt)
        } else {
            madgwickUpdate6Dof(qMadgwick, unbiasedGyro, rawAccel, dt)
        }

        // Update Complementary filter
        qComplementary = complementaryUpdate(qComplementary, unbiasedGyro, rawAccel, dt)

        // Select active quaternion based on preference & hardware availability
        val (activeQuat, usedAlgo, sourceDesc) = when {
            preferredAlgorithm == FusionAlgorithm.ANDROID_ROTATION_VECTOR && rotationVector != null -> {
                Triple(
                    Quat.fromRotationVector(rotationVector),
                    FusionAlgorithm.ANDROID_ROTATION_VECTOR,
                    "Android TYPE_ROTATION_VECTOR fused with gyro bias tracking"
                )
            }
            preferredAlgorithm == FusionAlgorithm.COMPLEMENTARY -> {
                Triple(
                    qComplementary,
                    FusionAlgorithm.COMPLEMENTARY,
                    "Complementary gyro/accel filter"
                )
            }
            preferredAlgorithm == FusionAlgorithm.MADGWICK_IMU || !magPlausible -> {
                Triple(
                    qMadgwick,
                    FusionAlgorithm.MADGWICK_IMU,
                    "Madgwick 6-DOF IMU filter (accel + gyro)"
                )
            }
            else -> {
                Triple(
                    qMadgwick,
                    FusionAlgorithm.MADGWICK_MARG,
                    "Madgwick 9-DOF MARG filter (accel + gyro + mag)"
                )
            }
        }

        val (pitchDeg, rollDeg, yawDeg) = activeQuat.toEulerDeg()
        val gDevice = gravityDevice ?: activeQuat.conjugate().rotate(Vec3(0f, 0f, 9.80665f))
        val linDevice = linearAccelDevice ?: (rawAccel - gDevice)
        val linWorld = CoordinateFrames.deviceToWorld(linDevice, activeQuat)
        val gravWorld = CoordinateFrames.deviceToWorld(gDevice, activeQuat)
        val magDevice = magCalibratedUt ?: Vec3.ZERO
        val magWorld = CoordinateFrames.deviceToWorld(magDevice, activeQuat)

        // Damped short-window inertial displacement estimate (explicitly high-drift derived estimate)
        val dampedLin = if (linWorld.magnitude() < 0.12f) Vec3.ZERO else linWorld
        velocityWorld = (velocityWorld + dampedLin * dt) * 0.90f
        positionWorld = (positionWorld + velocityWorld * dt) * 0.985f

        // Compute heading (adjusted for declination if GNSS provided it)
        val magHeading = if (magDevice.magnitude() > 5f) {
            val rawHeading = CoordinateFrames.computeMagneticHeadingDeg(magWorld)
            val decl = magneticDeclinationDeg ?: 0f
            (((rawHeading + decl) % 360f) + 360f) % 360f
        } else {
            (((-yawDeg) % 360f) + 360f) % 360f
        }
        val inclination = CoordinateFrames.computeMagneticInclinationDeg(magWorld)

        // Confidence estimation
        var confidence = 0.5f
        if (rotationVector != null) confidence += 0.2f
        if (gyroDevice != null) confidence += 0.15f
        if (magPlausible) confidence += 0.15f
        if (rotationVectorAccuracy == 1) confidence -= 0.15f
        if (abs(accelMag - 9.80665f) > 3.0f) confidence -= 0.1f

        return OrientationState(
            quaternion = activeQuat,
            pitchDeg = pitchDeg,
            rollDeg = rollDeg,
            yawDeg = yawDeg,
            headingDeg = magHeading,
            magneticInclinationDeg = inclination,
            magneticDeclinationDeg = magneticDeclinationDeg,
            confidence = confidence.coerceIn(0.1f, 0.99f),
            calibrationQuality = magCalibrationQuality,
            sourceLabel = sourceDesc,
            algorithm = usedAlgo,
            evidenceCategory = EvidenceCategory.DERIVED,
            angularVelocityRadS = unbiasedGyro,
            linearAccelDevice = linDevice,
            gravityDevice = gDevice,
            magneticDeviceUt = magDevice,
            linearAccelWorld = linWorld,
            gravityWorld = gravWorld,
            magneticWorldUt = magWorld,
            deadReckoningMeters = positionWorld,
            gyroBiasRadS = gyroBias,
            timestampMs = wallTimeMs
        )
    }

    /**
     * Madgwick 6-DOF IMU gradient-descent update.
     */
    internal fun madgwickUpdate6Dof(q: Quat, gyro: Vec3, accel: Vec3, dt: Float): Quat {
        var q0 = q.w
        var q1 = q.x
        var q2 = q.y
        var q3 = q.z

        var qDot1 = 0.5f * (-q1 * gyro.x - q2 * gyro.y - q3 * gyro.z)
        var qDot2 = 0.5f * (q0 * gyro.x + q2 * gyro.z - q3 * gyro.y)
        var qDot3 = 0.5f * (q0 * gyro.y - q1 * gyro.z + q3 * gyro.x)
        var qDot4 = 0.5f * (q0 * gyro.z + q1 * gyro.y - q2 * gyro.x)

        val aNorm = accel.magnitude()
        if (aNorm > 1e-4f) {
            val ax = accel.x / aNorm
            val ay = accel.y / aNorm
            val az = accel.z / aNorm

            val _2q0 = 2f * q0
            val _2q1 = 2f * q1
            val _2q2 = 2f * q2
            val _2q3 = 2f * q3
            val _4q0 = 4f * q0
            val _4q1 = 4f * q1
            val _4q2 = 4f * q2
            val _8q1 = 8f * q1
            val _8q2 = 8f * q2
            val q0q0 = q0 * q0
            val q1q1 = q1 * q1
            val q2q2 = q2 * q2
            val q3q3 = q3 * q3

            var s0 = _4q0 * q2q2 + _2q2 * ax + _4q0 * q1q1 - _2q1 * ay
            var s1 = _4q1 * q3q3 - _2q3 * ax + 4f * q0q0 * q1 - _2q0 * ay - _4q1 + _8q1 * q1q1 + _8q1 * q2q2 + _4q1 * az
            var s2 = 4f * q0q0 * q2 + _2q0 * ax + _4q2 * q3q3 - _2q3 * ay - _4q2 + _8q2 * q1q1 + _8q2 * q2q2 + _4q2 * az
            var s3 = 4f * q1q1 * q3 - _2q1 * ax + 4f * q2q2 * q3 - _2q2 * ay

            val sNorm = sqrt(s0 * s0 + s1 * s1 + s2 * s2 + s3 * s3)
            if (sNorm > 1e-6f) {
                s0 /= sNorm
                s1 /= sNorm
                s2 /= sNorm
                s3 /= sNorm
                qDot1 -= madgwickBeta * s0
                qDot2 -= madgwickBeta * s1
                qDot3 -= madgwickBeta * s2
                qDot4 -= madgwickBeta * s3
            }
        }

        q0 += qDot1 * dt
        q1 += qDot2 * dt
        q2 += qDot3 * dt
        q3 += qDot4 * dt
        return Quat(q0, q1, q2, q3).normalized()
    }

    /**
     * Madgwick 9-DOF MARG gradient-descent update.
     */
    internal fun madgwickUpdate9Dof(q: Quat, gyro: Vec3, accel: Vec3, mag: Vec3, dt: Float): Quat {
        val mNorm = mag.magnitude()
        if (mNorm < 1e-4f) return madgwickUpdate6Dof(q, gyro, accel, dt)

        val mx = mag.x / mNorm
        val my = mag.y / mNorm
        val mz = mag.z / mNorm

        val aNorm = accel.magnitude()
        if (aNorm < 1e-4f) return madgwickUpdate6Dof(q, gyro, accel, dt)
        val ax = accel.x / aNorm
        val ay = accel.y / aNorm
        val az = accel.z / aNorm

        var q0 = q.w
        var q1 = q.x
        var q2 = q.y
        var q3 = q.z

        var qDot1 = 0.5f * (-q1 * gyro.x - q2 * gyro.y - q3 * gyro.z)
        var qDot2 = 0.5f * (q0 * gyro.x + q2 * gyro.z - q3 * gyro.y)
        var qDot3 = 0.5f * (q0 * gyro.y - q1 * gyro.z + q3 * gyro.x)
        var qDot4 = 0.5f * (q0 * gyro.z + q1 * gyro.y - q2 * gyro.x)

        val _2q0mx = 2f * q0 * mx
        val _2q0my = 2f * q0 * my
        val _2q0mz = 2f * q0 * mz
        val _2q1mx = 2f * q1 * mx
        val _2q0 = 2f * q0
        val _2q1 = 2f * q1
        val _2q2 = 2f * q2
        val _2q3 = 2f * q3
        val _2q0q2 = 2f * q0 * q2
        val _2q2q3 = 2f * q2 * q3
        val q0q0 = q0 * q0
        val q0q1 = q0 * q1
        val q0q2 = q0 * q2
        val q0q3 = q0 * q3
        val q1q1 = q1 * q1
        val q1q2 = q1 * q2
        val q1q3 = q1 * q3
        val q2q2 = q2 * q2
        val q2q3 = q2 * q3
        val q3q3 = q3 * q3

        val hx = mx * q0q0 - _2q0my * q3 + _2q0mz * q2 + mx * q1q1 + _2q1 * my * q2 + _2q1 * mz * q3 - mx * q2q2 - mx * q3q3
        val hy = _2q0mx * q3 + my * q0q0 - _2q0mz * q1 + _2q1mx * q2 - my * q1q1 + my * q2q2 + _2q2 * mz * q3 - my * q3q3
        val _2bx = sqrt(hx * hx + hy * hy)
        val _2bz = -_2q0mx * q2 + _2q0my * q1 + mz * q0q0 + _2q1mx * q3 - mz * q1q1 + _2q2 * my * q3 - mz * q2q2 + mz * q3q3
        val _4bx = 2f * _2bx
        val _4bz = 2f * _2bz

        var s0 = -_2q2 * (2f * q1q3 - _2q0q2 - ax) + _2q1 * (2f * q0q1 + _2q2q3 - ay) -
            _2bz * q2 * (_2bx * (0.5f - q2q2 - q3q3) + _2bz * (q1q3 - q0q2) - mx) +
            (-_2bx * q3 + _2bz * q1) * (_2bx * (q1q2 - q0q3) + _2bz * (q0q1 + q2q3) - my) +
            _2bx * q2 * (_2bx * (q0q2 + q1q3) + _2bz * (0.5f - q1q1 - q2q2) - mz)
        var s1 = _2q3 * (2f * q1q3 - _2q0q2 - ax) + _2q0 * (2f * q0q1 + _2q2q3 - ay) -
            4f * q1 * (1f - 2f * q1q1 - 2f * q2q2 - az) +
            _2bz * q3 * (_2bx * (0.5f - q2q2 - q3q3) + _2bz * (q1q3 - q0q2) - mx) +
            (_2bx * q2 + _2bz * q0) * (_2bx * (q1q2 - q0q3) + _2bz * (q0q1 + q2q3) - my) +
            (_2bx * q3 - _4bz * q1) * (_2bx * (q0q2 + q1q3) + _2bz * (0.5f - q1q1 - q2q2) - mz)
        var s2 = -_2q0 * (2f * q1q3 - _2q0q2 - ax) + _2q3 * (2f * q0q1 + _2q2q3 - ay) -
            4f * q2 * (1f - 2f * q1q1 - 2f * q2q2 - az) +
            (-_4bx * q2 - _2bz * q0) * (_2bx * (0.5f - q2q2 - q3q3) + _2bz * (q1q3 - q0q2) - mx) +
            (_2bx * q1 + _2bz * q3) * (_2bx * (q1q2 - q0q3) + _2bz * (q0q1 + q2q3) - my) +
            (_2bx * q0 - _4bz * q2) * (_2bx * (q0q2 + q1q3) + _2bz * (0.5f - q1q1 - q2q2) - mz)
        var s3 = _2q1 * (2f * q1q3 - _2q0q2 - ax) + _2q2 * (2f * q0q1 + _2q2q3 - ay) +
            (-_4bx * q3 + _2bz * q1) * (_2bx * (0.5f - q2q2 - q3q3) + _2bz * (q1q3 - q0q2) - mx) +
            (-_2bx * q0 + _2bz * q2) * (_2bx * (q1q2 - q0q3) + _2bz * (q0q1 + q2q3) - my) +
            _2bx * q1 * (_2bx * (q0q2 + q1q3) + _2bz * (0.5f - q1q1 - q2q2) - mz)

        val sNorm = sqrt(s0 * s0 + s1 * s1 + s2 * s2 + s3 * s3)
        if (sNorm > 1e-6f) {
            s0 /= sNorm
            s1 /= sNorm
            s2 /= sNorm
            s3 /= sNorm
            qDot1 -= madgwickBeta * s0
            qDot2 -= madgwickBeta * s1
            qDot3 -= madgwickBeta * s2
            qDot4 -= madgwickBeta * s3
        }

        q0 += qDot1 * dt
        q1 += qDot2 * dt
        q2 += qDot3 * dt
        q3 += qDot4 * dt
        return Quat(q0, q1, q2, q3).normalized()
    }

    private fun complementaryUpdate(q: Quat, gyro: Vec3, accel: Vec3, dt: Float): Quat {
        val omegaMag = gyro.magnitude()
        val qGyro = if (omegaMag > 1e-5f) {
            q * Quat.fromAxisAngle(gyro, omegaMag * dt)
        } else {
            q
        }
        val accNorm = accel.normalized()
        if (accNorm.magnitude() < 0.5f) return qGyro
        val predictedUp = qGyro.conjugate().rotate(Vec3(0f, 0f, 1f))
        val corrAxis = accNorm.cross(predictedUp)
        val corrAngle = accNorm.angleToDeg(predictedUp)
        val corrRad = Math.toRadians((corrAngle * (1f - complementaryAlpha)).toDouble()).toFloat()
        return if (corrAxis.magnitude() > 1e-5f && corrRad > 1e-6f) {
            (qGyro * Quat.fromAxisAngle(corrAxis, corrRad)).normalized()
        } else {
            qGyro
        }
    }
}
