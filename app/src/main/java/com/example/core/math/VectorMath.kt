package com.example.core.math

import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

data class Vec3(val x: Float, val y: Float, val z: Float) {
    fun magnitude(): Float = sqrt(x * x + y * y + z * z)

    fun magnitudeSq(): Float = x * x + y * y + z * z

    fun normalized(): Vec3 {
        val m = magnitude()
        return if (m > 1e-6f) Vec3(x / m, y / m, z / m) else ZERO
    }

    operator fun plus(other: Vec3) = Vec3(x + other.x, y + other.y, z + other.z)
    operator fun minus(other: Vec3) = Vec3(x - other.x, y - other.y, z - other.z)
    operator fun times(scalar: Float) = Vec3(x * scalar, y * scalar, z * scalar)

    fun dot(other: Vec3): Float = x * other.x + y * other.y + z * other.z

    fun cross(other: Vec3): Vec3 = Vec3(
        y * other.z - z * other.y,
        z * other.x - x * other.z,
        x * other.y - y * other.x
    )

    fun angleToDeg(other: Vec3): Float {
        val denom = magnitude() * other.magnitude()
        if (denom < 1e-6f) return 0f
        val cosTheta = (dot(other) / denom).coerceIn(-1f, 1f)
        return Math.toDegrees(acos(cosTheta.toDouble())).toFloat()
    }

    companion object {
        val ZERO = Vec3(0f, 0f, 0f)
    }
}

/**
 * Unit quaternion representing rotation from Device frame to World (ENU) frame.
 */
data class Quat(val w: Float, val x: Float, val y: Float, val z: Float) {
    fun normalized(): Quat {
        val n = sqrt(w * w + x * x + y * y + z * z)
        return if (n > 1e-6f) Quat(w / n, x / n, y / n, z / n) else IDENTITY
    }

    fun conjugate(): Quat = Quat(w, -x, -y, -z)

    operator fun times(q: Quat): Quat = Quat(
        w * q.w - x * q.x - y * q.y - z * q.z,
        w * q.x + x * q.w + y * q.z - z * q.y,
        w * q.y - x * q.z + y * q.w + z * q.x,
        w * q.z + x * q.y - y * q.x + z * q.w
    )

    fun rotate(v: Vec3): Vec3 {
        val qv = Quat(0f, v.x, v.y, v.z)
        val res = this * qv * conjugate()
        return Vec3(res.x, res.y, res.z)
    }

    /**
     * Converts quaternion to column-major 4x4 OpenGL model matrix.
     */
    fun toOpenGlMatrix4(): FloatArray {
        val q = normalized()
        val xx = q.x * q.x
        val yy = q.y * q.y
        val zz = q.z * q.z
        val xy = q.x * q.y
        val xz = q.x * q.z
        val yz = q.y * q.z
        val wx = q.w * q.x
        val wy = q.w * q.y
        val wz = q.w * q.z

        return floatArrayOf(
            1f - 2f * (yy + zz), 2f * (xy + wz), 2f * (xz - wy), 0f,
            2f * (xy - wz), 1f - 2f * (xx + zz), 2f * (yz + wx), 0f,
            2f * (xz + wy), 2f * (yz - wx), 1f - 2f * (xx + yy), 0f,
            0f, 0f, 0f, 1f
        )
    }

    /**
     * Returns Triple(pitchDeg, rollDeg, yawDeg) following aerospace/Android conventions.
     */
    fun toEulerDeg(): Triple<Float, Float, Float> {
        val q = normalized()
        // Roll (x-axis rotation)
        val sinrCosp = 2f * (q.w * q.x + q.y * q.z)
        val cosrCosp = 1f - 2f * (q.x * q.x + q.y * q.y)
        val roll = atan2(sinrCosp.toDouble(), cosrCosp.toDouble())

        // Pitch (y-axis rotation)
        val sinp = 2f * (q.w * q.y - q.z * q.x)
        val pitch = if (kotlin.math.abs(sinp) >= 1f) {
            kotlin.math.PI / 2 * if (sinp >= 0) 1 else -1
        } else {
            asin(sinp.toDouble())
        }

        // Yaw (z-axis rotation)
        val sinyCosp = 2f * (q.w * q.z + q.x * q.y)
        val cosyCosp = 1f - 2f * (q.y * q.y + q.z * q.z)
        val yaw = atan2(sinyCosp.toDouble(), cosyCosp.toDouble())

        return Triple(
            Math.toDegrees(pitch).toFloat(),
            Math.toDegrees(roll).toFloat(),
            Math.toDegrees(yaw).toFloat()
        )
    }

    companion object {
        val IDENTITY = Quat(1f, 0f, 0f, 0f)

        fun fromRotationVector(rv: FloatArray): Quat {
            if (rv.size >= 4) {
                return Quat(rv[3], rv[0], rv[1], rv[2]).normalized()
            }
            if (rv.size == 3) {
                val x = rv[0]
                val y = rv[1]
                val z = rv[2]
                val sq = x * x + y * y + z * z
                val w = if (sq < 1f) sqrt(1f - sq) else 0f
                return Quat(w, x, y, z).normalized()
            }
            return IDENTITY
        }

        fun fromAxisAngle(axis: Vec3, angleRad: Float): Quat {
            val half = angleRad * 0.5f
            val s = sin(half.toDouble()).toFloat()
            val c = cos(half.toDouble()).toFloat()
            val n = axis.normalized()
            return Quat(c, n.x * s, n.y * s, n.z * s).normalized()
        }
    }
}

/**
 * Coordinate transformations and geomagnetic calibration utilities.
 */
object CoordinateFrames {
    /**
     * Transforms a vector from Android Device coordinates (+X right, +Y up, +Z out of screen)
     * into World ENU coordinates (+X East, +Y North, +Z Up) using device-to-world quaternion.
     */
    fun deviceToWorld(deviceVec: Vec3, deviceToWorldQuat: Quat): Vec3 =
        deviceToWorldQuat.rotate(deviceVec)

    /**
     * Computes magnetic heading in [0, 360) degrees relative to magnetic north from world magnetic vector.
     */
    fun computeMagneticHeadingDeg(worldMagUt: Vec3): Float {
        // In ENU: East = +X, North = +Y. Azimuth clockwise from North = atan2(East, North).
        val azRad = atan2(worldMagUt.x.toDouble(), worldMagUt.y.toDouble())
        val deg = Math.toDegrees(azRad).toFloat()
        return ((deg % 360f) + 360f) % 360f
    }

    /**
     * Computes magnetic inclination (dip angle) in degrees relative to horizontal plane.
     * Positive means vector points downward into Earth (Northern Hemisphere).
     */
    fun computeMagneticInclinationDeg(worldMagUt: Vec3): Float {
        val horizontal = sqrt(worldMagUt.x * worldMagUt.x + worldMagUt.y * worldMagUt.y)
        if (horizontal < 1e-6f && kotlin.math.abs(worldMagUt.z) < 1e-6f) return 0f
        return Math.toDegrees(atan2((-worldMagUt.z).toDouble(), horizontal.toDouble())).toFloat()
    }

    /**
     * Applies hard-iron offset subtraction and diagonal soft-iron scale correction.
     */
    fun applyMagneticCalibration(
        rawUt: Vec3,
        hardIronOffsetUt: Vec3,
        softIronScale: Vec3 = Vec3(1f, 1f, 1f)
    ): Vec3 {
        val centered = rawUt - hardIronOffsetUt
        return Vec3(
            centered.x * softIronScale.x,
            centered.y * softIronScale.y,
            centered.z * softIronScale.z
        )
    }
}
