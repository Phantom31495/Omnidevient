package com.zachery.omnidevient.absorb.parity

import kotlin.math.*

/**
 * SENSOR ORGAN CORE — pure computing behind Pulse-class sensor tiles
 * (parity rows O3 Sense-vs-Pulse, N3 Nexus sensor taxonomy).
 * Mechanism reimplemented from first principles / public physics:
 * ISA barometric formula, tilt-compensated compass from gravity +
 * geomagnetic vectors, clinometer, GNSS geodesy, mic RMS -> dB.
 * No Android imports: the Android shell feeds SensorManager /
 * LocationManager / AudioRecord samples in, this computes values.
 * Host-provable only -> PARTIAL until live values proven on S24.
 */
object SensorOrganCore {

    // ---- altimeter (barometric) ----
    /** ISA: h = 44330 * (1 - (p/p0)^(1/5.255)) metres. p,p0 in hPa. */
    fun altitudeMeters(pressureHpa: Double, seaLevelHpa: Double = 1013.25): Double {
        require(pressureHpa > 0 && seaLevelHpa > 0) { "pressure must be positive" }
        return 44330.0 * (1.0 - (pressureHpa / seaLevelHpa).pow(1.0 / 5.255))
    }
    /** Inverse: expected pressure at altitude (for calibration checks). */
    fun pressureHpaAt(altitudeM: Double, seaLevelHpa: Double = 1013.25): Double =
        seaLevelHpa * (1.0 - altitudeM / 44330.0).pow(5.255)
    /** Relative altitude change between two pressures (stair/floor counting). */
    fun deltaAltitudeMeters(fromHpa: Double, toHpa: Double): Double =
        altitudeMeters(toHpa) - altitudeMeters(fromHpa)

    data class Vec3(val x: Double, val y: Double, val z: Double) {
        fun norm() = sqrt(x * x + y * y + z * z)
        fun normalized(): Vec3 { val n = norm(); require(n > 1e-9) { "zero vector" }; return Vec3(x / n, y / n, z / n) }
        fun cross(o: Vec3) = Vec3(y * o.z - z * o.y, z * o.x - x * o.z, x * o.y - y * o.x)
        fun dot(o: Vec3) = x * o.x + y * o.y + z * o.z
    }

    /**
     * Tilt-compensated magnetic azimuth (degrees, 0=N, 90=E) from
     * accelerometer (gravity, m/s^2, device frame) + magnetometer (uT).
     * Same math Android SensorManager.getRotationMatrix+getOrientation
     * performs: H = E x A, M = A x H, azimuth = atan2(Hy, My).
     * Returns null in free-fall / near magnetic pole (degenerate).
     */
    fun compassAzimuthDeg(accel: Vec3, mag: Vec3): Double? {
        if (accel.norm() < 0.1 * 9.81) return null // free fall: no gravity reference
        val a = accel.normalized()
        val hRaw = mag.cross(a)
        if (hRaw.norm() < 0.1) return null // field parallel to gravity
        val h = hRaw.normalized()
        val m = a.cross(h)
        var deg = Math.toDegrees(atan2(h.y, m.y))
        if (deg < 0) deg += 360.0
        return deg
    }
    /** True heading = magnetic + declination (east positive), wrapped. */
    fun trueHeadingDeg(magneticDeg: Double, declinationDeg: Double): Double =
        ((magneticDeg + declinationDeg) % 360.0 + 360.0) % 360.0
    fun cardinal(deg: Double): String {
        val names = arrayOf("N","NNE","NE","ENE","E","ESE","SE","SSE","S","SSW","SW","WSW","W","WNW","NW","NNW")
        return names[(((deg % 360.0) + 360.0) % 360.0 / 22.5).roundToInt() % 16]
    }
    /** Magnetic field strength uT + inclination from horizontal. */
    fun fieldStrengthUt(mag: Vec3) = mag.norm()
    fun inclinationDeg(accel: Vec3, mag: Vec3): Double? {
        if (accel.norm() < 1e-9 || mag.norm() < 1e-9) return null
        // angle between field and horizontal plane: 90 - angle(field, up)
        val up = accel.normalized() // accel at rest points up (reaction)
        val cos = (mag.normalized().dot(up)).coerceIn(-1.0, 1.0)
        return 90.0 - Math.toDegrees(acos(cos))
    }

    // ---- clinometer ----
    data class Tilt(val pitchDeg: Double, val rollDeg: Double, val slopePercent: Double)
    /** Pitch (fore-aft) / roll (side) from gravity vector; slope = tan(pitch). */
    fun clinometer(accel: Vec3): Tilt {
        val a = accel.normalized()
        val pitch = Math.toDegrees(atan2(-a.y, sqrt(a.x * a.x + a.z * a.z)))
        val roll = Math.toDegrees(atan2(a.x, a.z))
        return Tilt(pitch, roll, tan(Math.toRadians(pitch)) * 100.0)
    }
    /** Angle of device plane from horizontal, 0=flat face-up. */
    fun levelErrorDeg(accel: Vec3): Double {
        val a = accel.normalized()
        return Math.toDegrees(acos(a.z.coerceIn(-1.0, 1.0)))
    }
    fun isLevel(accel: Vec3, toleranceDeg: Double = 0.5) = levelErrorDeg(accel) <= toleranceDeg

    // ---- GNSS geodesy ----
    data class Fix(val latDeg: Double, val lonDeg: Double, val altM: Double,
                   val accuracyM: Float, val speedMps: Float, val bearingDeg: Float, val atMs: Long)
    fun haversineMeters(a: Fix, b: Fix): Double {
        val r = 6371000.0
        val dLat = Math.toRadians(b.latDeg - a.latDeg)
        val dLon = Math.toRadians(b.lonDeg - a.lonDeg)
        val s = sin(dLat / 2).pow(2) + cos(Math.toRadians(a.latDeg)) * cos(Math.toRadians(b.latDeg)) * sin(dLon / 2).pow(2)
        return 2 * r * asin(sqrt(s))
    }
    fun initialBearingDeg(a: Fix, b: Fix): Double {
        val dLon = Math.toRadians(b.lonDeg - a.lonDeg)
        val y = sin(dLon) * cos(Math.toRadians(b.latDeg))
        val x = cos(Math.toRadians(a.latDeg)) * sin(Math.toRadians(b.latDeg)) -
            sin(Math.toRadians(a.latDeg)) * cos(Math.toRadians(b.latDeg)) * cos(dLon)
        return trueHeadingDeg(Math.toDegrees(atan2(y, x)), 0.0)
    }
    enum class FixQuality { NO_FIX, STALE, COARSE, GOOD, PRECISE }
    fun fixQuality(fix: Fix?, nowMs: Long, maxAgeMs: Long = 10_000): FixQuality = when {
        fix == null -> FixQuality.NO_FIX
        nowMs - fix.atMs > maxAgeMs -> FixQuality.STALE
        fix.accuracyM <= 5f -> FixQuality.PRECISE
        fix.accuracyM <= 20f -> FixQuality.GOOD
        else -> FixQuality.COARSE
    }
    /** Reject teleporting fixes: implied speed above plausible cap. */
    fun plausibleMove(prev: Fix, next: Fix, maxSpeedMps: Double = 120.0): Boolean {
        val dt = (next.atMs - prev.atMs) / 1000.0
        if (dt <= 0) return false
        val slack = prev.accuracyM + next.accuracyM
        return (haversineMeters(prev, next) - slack) / dt <= maxSpeedMps
    }

    // ---- sound meter ----
    /** dBFS from RMS of normalized samples; -inf floor at -120. */
    fun dbFs(rms: Double): Double = if (rms <= 0.0) -120.0 else max(-120.0, 20.0 * log10(rms))
    fun rmsOf(samples: DoubleArray): Double {
        if (samples.isEmpty()) return 0.0
        return sqrt(samples.sumOf { it * it } / samples.size)
    }
    fun peakOf(samples: DoubleArray): Double = samples.maxOfOrNull { abs(it) } ?: 0.0
    /** Approx SPL: dBFS + calibration offset (device-mic dependent, stated). */
    fun approxSplDb(rms: Double, calibrationOffsetDb: Double = 90.0) = dbFs(rms) + calibrationOffsetDb
    fun loudnessLabel(splDb: Double): String = when {
        splDb < 30 -> "quiet room"; splDb < 50 -> "conversation (soft)"
        splDb < 70 -> "conversation"; splDb < 85 -> "loud street"
        splDb < 100 -> "hearing risk over hours"; else -> "hearing risk now"
    }

    // ---- smoothing / step + floor helpers ----
    /** Exponential low-pass; alpha in (0,1], 1 = raw. */
    class LowPass(private val alpha: Double) {
        init { require(alpha in 0.0..1.0 && alpha > 0) }
        private var value: Double? = null
        fun add(sample: Double): Double {
            value = value?.let { it + alpha * (sample - it) } ?: sample
            return value!!
        }
        fun reset() { value = null }
    }
    /** Circular mean of headings (359 + 1 -> 0, not 180). */
    fun circularMeanDeg(headings: List<Double>): Double? {
        if (headings.isEmpty()) return null
        val s = headings.sumOf { sin(Math.toRadians(it)) }
        val c = headings.sumOf { cos(Math.toRadians(it)) }
        if (abs(s) < 1e-12 && abs(c) < 1e-12) return null
        return trueHeadingDeg(Math.toDegrees(atan2(s, c)), 0.0)
    }
    /** Battery gate: sensor tile sampling plan by visibility. */
    enum class SampleRate(val hz: Int) { OFF(0), TILE_GLANCE(1), RADIAL_OPEN(10), FULLSCREEN(30) }
    fun sampleRate(tileVisible: Boolean, radialOpen: Boolean, fullscreen: Boolean): SampleRate = when {
        fullscreen -> SampleRate.FULLSCREEN
        radialOpen -> SampleRate.RADIAL_OPEN
        tileVisible -> SampleRate.TILE_GLANCE
        else -> SampleRate.OFF
    }
}
