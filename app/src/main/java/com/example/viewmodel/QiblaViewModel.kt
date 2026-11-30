package com.example.viewmodel

import android.app.Application
import android.content.Context
import androidx.compose.runtime.Immutable
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.prayer.CircularAngleSmoother
import com.example.data.prayer.LocationLookupHelper
import com.example.data.prayer.LocationLookupResult
import com.example.data.prayer.QiblaAccuracyLevel
import com.example.data.prayer.QiblaCalculator
import com.example.data.prayer.QiblaCompassSensorManager
import com.example.data.prayer.QiblaTurnDirection
import com.example.data.prefs.ReaderPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@Immutable
data class QiblaUiState(
  val cityName: String = "القاهرة",
  val latitudeDeg: Double = 30.0444,
  val longitudeDeg: Double = 31.2357,
  val isApproximateLocation: Boolean = true,
  val hasLocationPermission: Boolean = false,
  val isRefreshingLocation: Boolean = false,
  val qiblaBearingDeg: Double = QiblaCalculator.calculateQiblaBearingDegrees(30.0444, 31.2357),
  val distanceKm: Double = QiblaCalculator.calculateDistanceKm(30.0444, 31.2357),
  val magneticDeclinationDeg: Float = 0f,
  val smoothedHeadingDeg: Double? = null,
  val signedDeltaDeg: Double = 0.0,
  val isAligned: Boolean = false,
  val turnDirection: QiblaTurnDirection = QiblaTurnDirection.TURN_RIGHT,
  val accuracyLevel: QiblaAccuracyLevel = QiblaAccuracyLevel.MEDIUM,
  val hasMagneticInterference: Boolean = false,
  val needsFlatHoldWarning: Boolean = false,
  val hasCompassSensor: Boolean = true,
  val showCalibrationDialog: Boolean = false,
  val showAboutDialog: Boolean = false,
)

class QiblaViewModel(application: Application) : AndroidViewModel(application) {
  private val preferences = ReaderPreferences(application)
  private val locationHelper = LocationLookupHelper(application)
  private val sensorManager = QiblaCompassSensorManager()
  private val headingSmoother = CircularAngleSmoother(alpha = 0.18)

  private val _uiState = MutableStateFlow(
    QiblaUiState(
      hasLocationPermission = locationHelper.hasLocationPermission(),
    ),
  )
  val uiState: StateFlow<QiblaUiState> = _uiState.asStateFlow()

  private var autoPromptedLowAccuracy = false

  init {
    observeSavedLocation()
    observeSensorReadings()
  }

  private fun observeSavedLocation() {
    viewModelScope.launch {
      preferences.prayerStateFlow.collectLatest { persisted ->
        val loc = persisted.settings.location
        val lat = loc?.latitude ?: 30.0444
        val lon = loc?.longitude ?: 31.2357
        val label = loc?.resolvedLabel()?.takeIf { it.isNotBlank() } ?: "القاهرة"
        val isApprox = loc == null || loc.isManual
        val bearing = QiblaCalculator.calculateQiblaBearingDegrees(lat, lon)
        val distance = QiblaCalculator.calculateDistanceKm(lat, lon)
        val declination = QiblaCalculator.computeMagneticDeclinationDegrees(lat, lon)

        _uiState.update { current ->
          val heading = current.smoothedHeadingDeg
          val delta = if (heading != null) {
            QiblaCalculator.signedAngleDeltaDegrees(bearing, heading)
          } else {
            0.0
          }
          current.copy(
            cityName = label,
            latitudeDeg = lat,
            longitudeDeg = lon,
            isApproximateLocation = isApprox,
            hasLocationPermission = locationHelper.hasLocationPermission(),
            qiblaBearingDeg = bearing,
            distanceKm = distance,
            magneticDeclinationDeg = declination,
            signedDeltaDeg = delta,
            isAligned = heading != null && QiblaCalculator.isAlignedToQibla(delta),
            turnDirection = QiblaCalculator.resolveTurnDirection(delta),
          )
        }
      }
    }
  }

  private fun observeSensorReadings() {
    viewModelScope.launch {
      sensorManager.readings.collectLatest { reading ->
        _uiState.update { current ->
          val rawMag = reading.magneticHeadingDeg
          val smoothedTrueHeading = if (rawMag != null) {
            val trueDeg = QiblaCalculator.normalizeDegrees(rawMag.toDouble() + current.magneticDeclinationDeg)
            headingSmoother.update(trueDeg)
          } else {
            current.smoothedHeadingDeg
          }
          val delta = if (smoothedTrueHeading != null) {
            QiblaCalculator.signedAngleDeltaDegrees(current.qiblaBearingDeg, smoothedTrueHeading)
          } else {
            0.0
          }
          val aligned = smoothedTrueHeading != null &&
            reading.hasCompassSensor &&
            QiblaCalculator.isAlignedToQibla(delta)

          val shouldAutoShowCalibration = reading.hasCompassSensor &&
            reading.accuracyLevel == QiblaAccuracyLevel.LOW &&
            !autoPromptedLowAccuracy &&
            !current.showCalibrationDialog

          if (shouldAutoShowCalibration) {
            autoPromptedLowAccuracy = true
          }

          current.copy(
            smoothedHeadingDeg = smoothedTrueHeading,
            signedDeltaDeg = delta,
            isAligned = aligned,
            turnDirection = QiblaCalculator.resolveTurnDirection(delta),
            accuracyLevel = reading.accuracyLevel,
            hasMagneticInterference = reading.hasMagneticInterference,
            needsFlatHoldWarning = reading.needsFlatHoldWarning,
            hasCompassSensor = reading.hasCompassSensor,
            showCalibrationDialog = current.showCalibrationDialog || shouldAutoShowCalibration,
          )
        }
      }
    }
  }

  fun startCompass(context: Context) {
    headingSmoother.reset()
    sensorManager.start(context)
    if (locationHelper.hasLocationPermission()) {
      refreshLocationFromGps()
    }
  }

  fun stopCompass() {
    sensorManager.stop()
  }

  fun refreshLocationFromGps() {
    if (_uiState.value.isRefreshingLocation) return
    viewModelScope.launch {
      _uiState.update { it.copy(isRefreshingLocation = true) }
      when (val result = locationHelper.fetchCoarseLocation()) {
        is LocationLookupResult.Success -> {
          preferences.savePrayerLocation(result.location)
          _uiState.update {
            it.copy(
              isRefreshingLocation = false,
              hasLocationPermission = true,
              isApproximateLocation = false,
            )
          }
        }
        LocationLookupResult.PermissionDenied -> {
          _uiState.update {
            it.copy(
              isRefreshingLocation = false,
              hasLocationPermission = false,
            )
          }
        }
        LocationLookupResult.Unavailable -> {
          _uiState.update { it.copy(isRefreshingLocation = false) }
        }
      }
    }
  }

  fun openCalibrationDialog() {
    _uiState.update { it.copy(showCalibrationDialog = true) }
  }

  fun dismissCalibrationDialog() {
    _uiState.update { it.copy(showCalibrationDialog = false) }
  }

  fun openAboutDialog() {
    _uiState.update { it.copy(showAboutDialog = true) }
  }

  fun dismissAboutDialog() {
    _uiState.update { it.copy(showAboutDialog = false) }
  }

  override fun onCleared() {
    sensorManager.stop()
    super.onCleared()
  }
}
