package com.example.data.prayer

import android.hardware.GeomagneticField
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

enum class QiblaTurnDirection {
  ALIGNED,
  TURN_RIGHT,
  TURN_LEFT,
}

object QiblaCalculator {
  const val KAABA_LATITUDE_DEG = 21.422487
  const val KAABA_LONGITUDE_DEG = 39.826206
  private const val EARTH_RADIUS_KM = 6371.0088
  const val QIBLA_ALIGNMENT_THRESHOLD_DEG = 1.0

  fun normalizeDegrees(degrees: Double): Double {
    val mod = degrees % 360.0
    return if (mod < 0.0) mod + 360.0 else mod
  }

  fun normalizeDegrees(degrees: Float): Float {
    val mod = degrees % 360f
    return if (mod < 0f) mod + 360f else mod
  }

  /**
   * Spherical great-circle forward azimuth from (latitudeDeg, longitudeDeg)
   * toward the Kaaba (21.422487° N, 39.826206° E), in degrees clockwise from True North [0, 360).
   */
  fun calculateQiblaBearingDegrees(
    latitudeDeg: Double,
    longitudeDeg: Double,
  ): Double {
    val lat1 = Math.toRadians(latitudeDeg)
    val lon1 = Math.toRadians(longitudeDeg)
    val lat2 = Math.toRadians(KAABA_LATITUDE_DEG)
    val lon2 = Math.toRadians(KAABA_LONGITUDE_DEG)

    if (abs(latitudeDeg - KAABA_LATITUDE_DEG) < 1e-5 &&
      abs(longitudeDeg - KAABA_LONGITUDE_DEG) < 1e-5
    ) {
      return 0.0
    }

    val deltaLon = lon2 - lon1
    val y = sin(deltaLon) * cos(lat2)
    val x = cos(lat1) * sin(lat2) - sin(lat1) * cos(lat2) * cos(deltaLon)
    val rawDeg = Math.toDegrees(atan2(y, x))
    return normalizeDegrees(rawDeg)
  }

  /**
   * Haversine great-circle distance in kilometers from (latitudeDeg, longitudeDeg) to the Kaaba.
   */
  fun calculateDistanceKm(
    latitudeDeg: Double,
    longitudeDeg: Double,
  ): Double {
    val lat1 = Math.toRadians(latitudeDeg)
    val lat2 = Math.toRadians(KAABA_LATITUDE_DEG)
    val dLat = lat2 - lat1
    val dLon = Math.toRadians(KAABA_LONGITUDE_DEG - longitudeDeg)

    val sinHalfLat = sin(dLat / 2.0)
    val sinHalfLon = sin(dLon / 2.0)
    val a = sinHalfLat * sinHalfLat + cos(lat1) * cos(lat2) * sinHalfLon * sinHalfLon
    val c = 2.0 * atan2(sqrt(a), sqrt((1.0 - a).coerceAtLeast(0.0)))
    return EARTH_RADIUS_KM * c
  }

  /**
   * Shortest signed angular delta in (-180.0, 180.0] from [currentHeadingDeg] to [targetBearingDeg].
   * Positive values mean target is clockwise (turn phone right); negative values mean turn left.
   */
  fun signedAngleDeltaDegrees(
    targetBearingDeg: Double,
    currentHeadingDeg: Double,
  ): Double {
    var diff = normalizeDegrees(targetBearingDeg) - normalizeDegrees(currentHeadingDeg)
    if (diff > 180.0) diff -= 360.0
    if (diff <= -180.0) diff += 360.0
    return diff
  }

  fun isAlignedToQibla(
    signedDeltaDeg: Double,
    thresholdDeg: Double = QIBLA_ALIGNMENT_THRESHOLD_DEG,
  ): Boolean = abs(signedDeltaDeg) <= thresholdDeg

  fun resolveTurnDirection(
    signedDeltaDeg: Double,
    thresholdDeg: Double = QIBLA_ALIGNMENT_THRESHOLD_DEG,
  ): QiblaTurnDirection = when {
    isAlignedToQibla(signedDeltaDeg, thresholdDeg) -> QiblaTurnDirection.ALIGNED
    signedDeltaDeg > 0.0 -> QiblaTurnDirection.TURN_RIGHT
    else -> QiblaTurnDirection.TURN_LEFT
  }

  /**
   * Computes offline geomagnetic declination (degrees) at the given coordinates using Android's
   * World Magnetic Model (`GeomagneticField`). Add this to magnetic heading to obtain true heading.
   */
  fun computeMagneticDeclinationDegrees(
    latitudeDeg: Double,
    longitudeDeg: Double,
    altitudeMeters: Double = 0.0,
    timeMillis: Long = System.currentTimeMillis(),
  ): Float {
    return runCatching {
      GeomagneticField(
        latitudeDeg.toFloat(),
        longitudeDeg.toFloat(),
        altitudeMeters.toFloat(),
        timeMillis,
      ).declination
    }.getOrDefault(0f)
  }
}

/**
 * Circular exponential moving average filter using unit circle (cos, sin) decomposition
 * so 359° -> 1° transitions stay completely smooth without wrapping jumps.
 */
class CircularAngleSmoother(
  private val alpha: Double = 0.16,
) {
  private var initialized = false
  private var avgCos = 1.0
  private var avgSin = 0.0

  fun update(rawDegrees: Double): Double {
    val rad = rawDegrees * (PI / 180.0)
    val c = cos(rad)
    val s = sin(rad)
    if (!initialized) {
      avgCos = c
      avgSin = s
      initialized = true
    } else {
      avgCos = avgCos + alpha * (c - avgCos)
      avgSin = avgSin + alpha * (s - avgSin)
      val norm = sqrt(avgCos * avgCos + avgSin * avgSin)
      if (norm > 1e-6) {
        avgCos /= norm
        avgSin /= norm
      }
    }
    return QiblaCalculator.normalizeDegrees(Math.toDegrees(atan2(avgSin, avgCos)))
  }

  fun reset() {
    initialized = false
    avgCos = 1.0
    avgSin = 0.0
  }
}
