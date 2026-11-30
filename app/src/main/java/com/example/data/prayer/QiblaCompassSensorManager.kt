package com.example.data.prayer

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.view.Surface
import android.view.WindowManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.abs
import kotlin.math.sqrt

enum class QiblaAccuracyLevel(val arabicLabel: String) {
  LOW("منخفضة"),
  MEDIUM("متوسطة"),
  HIGH("عالية"),
  NO_SENSOR("غير متاح"),
}

data class QiblaSensorReading(
  val magneticHeadingDeg: Float? = null,
  val accuracyLevel: QiblaAccuracyLevel = QiblaAccuracyLevel.LOW,
  val hasMagneticInterference: Boolean = false,
  val needsFlatHoldWarning: Boolean = false,
  val hasCompassSensor: Boolean = true,
  val fieldStrengthMicroTesla: Float? = null,
)

class QiblaCompassSensorManager : SensorEventListener {

  private var sensorManager: SensorManager? = null
  private var displayContext: Context? = null

  private var rotationSensor: Sensor? = null
  private var geomagneticRotationSensor: Sensor? = null
  private var accelSensor: Sensor? = null
  private var magnetSensor: Sensor? = null

  private var usingFallbackAccelMag = false
  private var hasAccelSample = false
  private var hasMagSample = false
  private val accelValues = FloatArray(3)
  private val magnetValues = FloatArray(3)
  private val rotationMatrix = FloatArray(9)
  private val remappedMatrix = FloatArray(9)
  private val orientationAngles = FloatArray(3)

  private val _readings = MutableStateFlow(QiblaSensorReading())
  val readings: StateFlow<QiblaSensorReading> = _readings.asStateFlow()

  private var magnetAccuracy: Int = SensorManager.SENSOR_STATUS_ACCURACY_LOW
  private var rotationAccuracy: Int = SensorManager.SENSOR_STATUS_ACCURACY_LOW
  private var hasMagneticInterference = false
  private var lastFieldStrengthUt: Float? = null

  fun start(context: Context) {
    stop()
    val appCtx = context.applicationContext
    displayContext = context
    val sm = appCtx.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
    sensorManager = sm
    if (sm == null) {
      _readings.value = QiblaSensorReading(
        hasCompassSensor = false,
        accuracyLevel = QiblaAccuracyLevel.NO_SENSOR,
      )
      return
    }

    rotationSensor = sm.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
    geomagneticRotationSensor = if (rotationSensor == null) {
      sm.getDefaultSensor(Sensor.TYPE_GEOMAGNETIC_ROTATION_VECTOR)
    } else {
      null
    }
    magnetSensor = sm.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD)
    accelSensor = if (rotationSensor == null && geomagneticRotationSensor == null) {
      sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    } else {
      null
    }

    val primaryRot = rotationSensor ?: geomagneticRotationSensor
    if (primaryRot != null) {
      usingFallbackAccelMag = false
      sm.registerListener(this, primaryRot, SensorManager.SENSOR_DELAY_UI)
      magnetSensor?.let { mag ->
        sm.registerListener(this, mag, SensorManager.SENSOR_DELAY_UI)
      }
      _readings.value = QiblaSensorReading(
        hasCompassSensor = true,
        accuracyLevel = QiblaAccuracyLevel.MEDIUM,
      )
    } else if (accelSensor != null && magnetSensor != null) {
      usingFallbackAccelMag = true
      sm.registerListener(this, accelSensor, SensorManager.SENSOR_DELAY_UI)
      sm.registerListener(this, magnetSensor, SensorManager.SENSOR_DELAY_UI)
      _readings.value = QiblaSensorReading(
        hasCompassSensor = true,
        accuracyLevel = QiblaAccuracyLevel.MEDIUM,
      )
    } else {
      _readings.value = QiblaSensorReading(
        hasCompassSensor = false,
        accuracyLevel = QiblaAccuracyLevel.NO_SENSOR,
      )
    }
  }

  fun stop() {
    runCatching { sensorManager?.unregisterListener(this) }
    sensorManager = null
    displayContext = null
    hasAccelSample = false
    hasMagSample = false
  }

  override fun onSensorChanged(event: SensorEvent) {
    when (event.sensor.type) {
      Sensor.TYPE_MAGNETIC_FIELD -> {
        System.arraycopy(event.values, 0, magnetValues, 0, minOf(3, event.values.size))
        hasMagSample = true
        val magnitudeUt = sqrt(
          magnetValues[0] * magnetValues[0] +
            magnetValues[1] * magnetValues[1] +
            magnetValues[2] * magnetValues[2],
        )
        lastFieldStrengthUt = magnitudeUt
        // Typical Earth surface field is ~25..65 uT; anomalies indicate magnetic case / metal near sensor
        hasMagneticInterference = magnitudeUt < 22f || magnitudeUt > 72f
        if (usingFallbackAccelMag && hasAccelSample) {
          if (SensorManager.getRotationMatrix(rotationMatrix, null, accelValues, magnetValues)) {
            emitFromRotationMatrix(rotationMatrix)
          }
        } else {
          _readings.value = _readings.value.copy(
            accuracyLevel = effectiveAccuracyLevel(),
            hasMagneticInterference = hasMagneticInterference,
            fieldStrengthMicroTesla = lastFieldStrengthUt,
          )
        }
      }

      Sensor.TYPE_ACCELEROMETER -> {
        System.arraycopy(event.values, 0, accelValues, 0, minOf(3, event.values.size))
        hasAccelSample = true
        if (usingFallbackAccelMag && hasMagSample) {
          if (SensorManager.getRotationMatrix(rotationMatrix, null, accelValues, magnetValues)) {
            emitFromRotationMatrix(rotationMatrix)
          }
        }
      }

      Sensor.TYPE_ROTATION_VECTOR,
      Sensor.TYPE_GEOMAGNETIC_ROTATION_VECTOR,
      -> {
        SensorManager.getRotationMatrixFromVector(rotationMatrix, event.values)
        emitFromRotationMatrix(rotationMatrix)
      }
    }
  }

  override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) {
    when (sensor.type) {
      Sensor.TYPE_MAGNETIC_FIELD -> magnetAccuracy = accuracy
      Sensor.TYPE_ROTATION_VECTOR,
      Sensor.TYPE_GEOMAGNETIC_ROTATION_VECTOR,
      -> rotationAccuracy = accuracy
    }
    _readings.value = _readings.value.copy(
      accuracyLevel = effectiveAccuracyLevel(),
    )
  }

  private fun effectiveAccuracyLevel(): QiblaAccuracyLevel {
    if (hasMagneticInterference) return QiblaAccuracyLevel.LOW
    val worst = if (magnetSensor != null) {
      minOf(magnetAccuracy, rotationAccuracy.takeIf { !usingFallbackAccelMag } ?: magnetAccuracy)
    } else {
      rotationAccuracy
    }
    return when (worst) {
      SensorManager.SENSOR_STATUS_ACCURACY_HIGH -> QiblaAccuracyLevel.HIGH
      SensorManager.SENSOR_STATUS_ACCURACY_MEDIUM -> QiblaAccuracyLevel.MEDIUM
      else -> QiblaAccuracyLevel.LOW
    }
  }

  private fun emitFromRotationMatrix(matrix: FloatArray) {
    val displayRot = currentDisplayRotation()
    val (axisX, axisY) = when (displayRot) {
      Surface.ROTATION_90 -> SensorManager.AXIS_Y to SensorManager.AXIS_MINUS_X
      Surface.ROTATION_180 -> SensorManager.AXIS_MINUS_X to SensorManager.AXIS_MINUS_Y
      Surface.ROTATION_270 -> SensorManager.AXIS_MINUS_Y to SensorManager.AXIS_X
      else -> SensorManager.AXIS_X to SensorManager.AXIS_Y
    }
    val matrixReady = if (axisX == SensorManager.AXIS_X && axisY == SensorManager.AXIS_Y) {
      matrix
    } else {
      SensorManager.remapCoordinateSystem(matrix, axisX, axisY, remappedMatrix)
      remappedMatrix
    }

    SensorManager.getOrientation(matrixReady, orientationAngles)
    val azimuthDeg = QiblaCalculator.normalizeDegrees(Math.toDegrees(orientationAngles[0].toDouble()).toFloat())
    val pitchDeg = Math.toDegrees(orientationAngles[1].toDouble())
    val rollDeg = Math.toDegrees(orientationAngles[2].toDouble())
    val needsFlat = abs(pitchDeg) > 50.0 || abs(rollDeg) > 50.0

    _readings.value = QiblaSensorReading(
      magneticHeadingDeg = azimuthDeg,
      accuracyLevel = effectiveAccuracyLevel(),
      hasMagneticInterference = hasMagneticInterference,
      needsFlatHoldWarning = needsFlat,
      hasCompassSensor = true,
      fieldStrengthMicroTesla = lastFieldStrengthUt,
    )
  }

  private fun currentDisplayRotation(): Int {
    val ctx = displayContext ?: return Surface.ROTATION_0
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
      val r = runCatching { ctx.display?.rotation }.getOrNull()
      if (r != null) return r
    }
    @Suppress("DEPRECATION")
    val wm = ctx.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
    @Suppress("DEPRECATION")
    return wm?.defaultDisplay?.rotation ?: Surface.ROTATION_0
  }
}
