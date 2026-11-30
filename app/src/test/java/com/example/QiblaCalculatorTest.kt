package com.example

import com.example.data.prayer.CircularAngleSmoother
import com.example.data.prayer.QiblaCalculator
import com.example.data.prayer.QiblaTurnDirection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class QiblaCalculatorTest {

  @Test
  fun calculateQiblaBearing_knownCities_matchGreatCircleAzimuth() {
    // Cairo (30.0444 N, 31.2357 E) -> ~136° SE
    val cairoBearing = QiblaCalculator.calculateQiblaBearingDegrees(30.0444, 31.2357)
    assertEquals(136.1, cairoBearing, 1.0)

    // Alexandria (31.2001 N, 29.9187 E) -> ~135° SE
    val alexBearing = QiblaCalculator.calculateQiblaBearingDegrees(31.2001, 29.9187)
    assertEquals(135.4, alexBearing, 1.0)

    // Mansoura / Dakahlia (31.0409 N, 31.3785 E) -> ~139.8° SE
    val dakahliaBearing = QiblaCalculator.calculateQiblaBearingDegrees(31.0409, 31.3785)
    assertEquals(139.8, dakahliaBearing, 0.5)

    // Aswan (24.0889 N, 32.8998 E) -> ~111.3° ESE
    val aswanBearing = QiblaCalculator.calculateQiblaBearingDegrees(24.0889, 32.8998)
    assertEquals(111.3, aswanBearing, 0.5)

    // Kaaba exact coordinate returns 0° safely
    val atKaaba = QiblaCalculator.calculateQiblaBearingDegrees(
      QiblaCalculator.KAABA_LATITUDE_DEG,
      QiblaCalculator.KAABA_LONGITUDE_DEG,
    )
    assertEquals(0.0, atKaaba, 0.001)
  }

  @Test
  fun calculateDistanceKm_knownCities_matchHaversineDistance() {
    // Cairo to Kaaba ~1285 km
    val cairoKm = QiblaCalculator.calculateDistanceKm(30.0444, 31.2357)
    assertEquals(1286.0, cairoKm, 15.0)

    // At Kaaba -> 0 km
    val kaabaKm = QiblaCalculator.calculateDistanceKm(
      QiblaCalculator.KAABA_LATITUDE_DEG,
      QiblaCalculator.KAABA_LONGITUDE_DEG,
    )
    assertEquals(0.0, kaabaKm, 0.01)
  }

  @Test
  fun signedDeltaAndAlignment_withinPlusMinusOneDegree() {
    assertEquals(0.8, QiblaCalculator.signedAngleDeltaDegrees(136.8, 136.0), 0.001)
    assertTrue(QiblaCalculator.isAlignedToQibla(0.8))
    assertEquals(QiblaTurnDirection.ALIGNED, QiblaCalculator.resolveTurnDirection(0.8))

    assertEquals(-0.9, QiblaCalculator.signedAngleDeltaDegrees(135.1, 136.0), 0.001)
    assertTrue(QiblaCalculator.isAlignedToQibla(-0.9))

    assertFalse(QiblaCalculator.isAlignedToQibla(1.5))
    assertEquals(QiblaTurnDirection.TURN_RIGHT, QiblaCalculator.resolveTurnDirection(15.0))
    assertEquals(QiblaTurnDirection.TURN_LEFT, QiblaCalculator.resolveTurnDirection(-15.0))

    // Wrap-around delta across 358° -> 2° is +4°, never -356°
    assertEquals(4.0, QiblaCalculator.signedAngleDeltaDegrees(2.0, 358.0), 0.001)
    // Wrap-around delta across 2° -> 358° is -4°
    assertEquals(-4.0, QiblaCalculator.signedAngleDeltaDegrees(358.0, 2.0), 0.001)
  }

  @Test
  fun circularAngleSmoother_crossesZeroBoundaryWithoutJumpingTo180() {
    val smoother = CircularAngleSmoother(alpha = 0.25)
    val first = smoother.update(358.0)
    assertEquals(358.0, first, 0.01)

    val second = smoother.update(2.0)
    // Must stay near 358..360 or 0..2, never near 180
    val distFromZero = kotlin.math.min(second, 360.0 - second)
    assertTrue("Expected smoothed angle near 0°, got $second", distFromZero <= 3.0)
  }
}
