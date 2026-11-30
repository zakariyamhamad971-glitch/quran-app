package com.example.ui.components

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SensorsOff
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.prayer.PrayerFormatters
import com.example.data.prayer.QiblaAccuracyLevel
import com.example.data.prayer.QiblaTurnDirection
import com.example.ui.theme.AmiriFontFamily
import com.example.ui.theme.QabasatNightGold
import com.example.viewmodel.QiblaViewModel
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

private val QiblaSurfaceDark = Color(0xFF101318)
private val QiblaBezelDark = Color(0xFF222730)
private val QiblaAccentLavender = Color(0xFF8C88E8)
private val QiblaAlignedGreen = Color(0xFF4CAF50)
private val QiblaAccuracyMedium = Color(0xFFFFA726)
private val QiblaAccuracyLow = Color(0xFFEF5350)

@Composable
fun QiblaScreen(
  viewModel: QiblaViewModel,
  onBack: () -> Unit,
  applyBottomNavInsets: Boolean = false,
  modifier: Modifier = Modifier,
) {
  val uiState by viewModel.uiState.collectAsStateWithLifecycle()
  val context = LocalContext.current
  val lifecycleOwner = LocalLifecycleOwner.current
  val haptic = LocalHapticFeedback.current

  DisposableEffect(lifecycleOwner, context) {
    viewModel.startCompass(context)
    val observer = LifecycleEventObserver { _, event ->
      when (event) {
        Lifecycle.Event.ON_RESUME -> viewModel.startCompass(context)
        Lifecycle.Event.ON_PAUSE -> viewModel.stopCompass()
        else -> Unit
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose {
      lifecycleOwner.lifecycle.removeObserver(observer)
      viewModel.stopCompass()
    }
  }

  val locationPermissionLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.RequestMultiplePermissions(),
  ) { perms ->
    val granted = perms[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
      perms[Manifest.permission.ACCESS_COARSE_LOCATION] == true
    if (granted) {
      viewModel.refreshLocationFromGps()
    }
  }

  var previousAligned by remember { mutableStateOf(false) }
  LaunchedEffect(uiState.isAligned, uiState.hasCompassSensor, uiState.smoothedHeadingDeg) {
    val activeAligned = uiState.isAligned && uiState.hasCompassSensor && uiState.smoothedHeadingDeg != null
    if (activeAligned && !previousAligned) {
      haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
    }
    previousAligned = activeAligned
  }

  // Track continuous unwrapped angle so dial rotation never snaps across 0°/360°
  var unwrappedDialDeg by remember { mutableFloatStateOf(0f) }
  val targetDialAngle = -(uiState.smoothedHeadingDeg?.toFloat() ?: 0f)
  LaunchedEffect(targetDialAngle) {
    var diff = (targetDialAngle - unwrappedDialDeg) % 360f
    if (diff > 180f) diff -= 360f
    if (diff < -180f) diff += 360f
    unwrappedDialDeg += diff
  }
  val animatedDialAngle by animateFloatAsState(
    targetValue = unwrappedDialDeg,
    animationSpec = spring(
      dampingRatio = Spring.DampingRatioNoBouncy,
      stiffness = Spring.StiffnessMediumLow,
    ),
    label = "qibla_dial_rotation",
  )

  val ringGlowColor by animateColorAsState(
    targetValue = if (uiState.isAligned && uiState.hasCompassSensor) {
      QiblaAlignedGreen
    } else {
      QiblaAccentLavender
    },
    animationSpec = tween(durationMillis = 280),
    label = "qibla_alignment_glow",
  )

  val accuracyColor = when (uiState.accuracyLevel) {
    QiblaAccuracyLevel.HIGH -> QiblaAlignedGreen
    QiblaAccuracyLevel.MEDIUM -> QiblaAccuracyMedium
    QiblaAccuracyLevel.LOW -> QiblaAccuracyLow
    QiblaAccuracyLevel.NO_SENSOR -> Color(0xFF9E9E9E)
  }

  CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
    Box(
      modifier = modifier
        .fillMaxSize()
        .background(
          Brush.verticalGradient(
            listOf(
              QiblaSurfaceDark,
              Color(0xFF151922),
              Color(0xFF0E1117),
            ),
          ),
        )
        .testTag("qibla_screen_root"),
    ) {
      Column(
        modifier = Modifier
          .fillMaxSize()
          .windowInsetsPadding(WindowInsets.statusBars)
          .padding(horizontal = 16.dp, vertical = 8.dp),
      ) {
        // Header: Back arrow (Start/Right in RTL), Centered "القبلة", Info (i) icon (End/Left)
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          IconButton(
            onClick = onBack,
            modifier = Modifier
              .minimumInteractiveComponentSize()
              .testTag("qibla_back_button"),
          ) {
            Icon(
              imageVector = Icons.AutoMirrored.Filled.ArrowBack,
              contentDescription = "العودة",
              tint = QiblaAccentLavender,
            )
          }

          Text(
            text = "القبلة",
            style = MaterialTheme.typography.headlineSmall.copy(
              fontFamily = AmiriFontFamily,
              fontWeight = FontWeight.Bold,
              fontSize = 24.sp,
            ),
            color = Color.White,
          )

          IconButton(
            onClick = viewModel::openAboutDialog,
            modifier = Modifier
              .minimumInteractiveComponentSize()
              .testTag("qibla_info_button"),
          ) {
            Icon(
              imageVector = Icons.Outlined.Info,
              contentDescription = "عن القبلة",
              tint = QiblaAccentLavender,
            )
          }
        }

        // Subtitle row: Governorate / city on Start (Right), Accuracy badge on End (Left)
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp, vertical = 4.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Surface(
            shape = RoundedCornerShape(50),
            color = Color.White.copy(alpha = 0.08f),
            modifier = Modifier
              .weight(1f, fill = false)
              .heightIn(min = 48.dp)
              .clip(RoundedCornerShape(50))
              .clickable {
                if (uiState.hasLocationPermission) {
                  viewModel.refreshLocationFromGps()
                } else {
                  locationPermissionLauncher.launch(
                    arrayOf(
                      Manifest.permission.ACCESS_FINE_LOCATION,
                      Manifest.permission.ACCESS_COARSE_LOCATION,
                    ),
                  )
                }
              }
              .testTag("qibla_location_badge"),
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              Icon(
                imageVector = if (uiState.hasLocationPermission) Icons.Filled.MyLocation else Icons.Filled.LocationOn,
                contentDescription = null,
                tint = QabasatNightGold,
                modifier = Modifier.size(16.dp),
              )
              Column {
                Text(
                  text = uiState.cityName,
                  style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                  color = Color.White,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
                if (uiState.isApproximateLocation) {
                  Text(
                    text = "موقع تقريبي (بدون GPS حي)",
                    style = MaterialTheme.typography.labelSmall,
                    color = QabasatNightGold.copy(alpha = 0.9f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                }
              }
            }
          }

          Spacer(Modifier.width(8.dp))

          Surface(
            shape = RoundedCornerShape(50),
            color = accuracyColor.copy(alpha = 0.16f),
            border = BorderStroke(1.dp, accuracyColor.copy(alpha = 0.48f)),
            modifier = Modifier
              .heightIn(min = 48.dp)
              .clip(RoundedCornerShape(50))
              .clickable(onClick = viewModel::openCalibrationDialog)
              .testTag("qibla_accuracy_badge"),
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              Icon(
                imageVector = Icons.Filled.Explore,
                contentDescription = null,
                tint = accuracyColor,
                modifier = Modifier.size(17.dp),
              )
              Text(
                text = "مستوى الدقة: ${uiState.accuracyLevel.arabicLabel}",
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                color = accuracyColor,
                maxLines = 1,
              )
            }
          }
        }

        // Warnings / sensor banners
        if (!uiState.hasCompassSensor) {
          Surface(
            shape = RoundedCornerShape(14.dp),
            color = Color(0xFF2B1C1E),
            border = BorderStroke(1.dp, QiblaAccuracyLow.copy(alpha = 0.5f)),
            modifier = Modifier
              .fillMaxWidth()
              .padding(top = 6.dp),
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Icon(
                imageVector = Icons.Filled.SensorsOff,
                contentDescription = null,
                tint = QiblaAccuracyLow,
              )
              Text(
                text = "مستشعر البوصلة غير متوفر في هذا الجهاز — نعرض زاوية القبلة بالدرجات من الشمال الحقيقي",
                style = MaterialTheme.typography.bodySmall,
                color = Color.White.copy(alpha = 0.92f),
              )
            }
          }
        } else if (uiState.hasMagneticInterference) {
          Surface(
            shape = RoundedCornerShape(14.dp),
            color = Color(0xFF2B2114),
            border = BorderStroke(1.dp, QiblaAccuracyMedium.copy(alpha = 0.55f)),
            modifier = Modifier
              .fillMaxWidth()
              .padding(top = 6.dp),
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Icon(
                imageVector = Icons.Filled.WarningAmber,
                contentDescription = null,
                tint = QiblaAccuracyMedium,
                modifier = Modifier.size(18.dp),
              )
              Text(
                text = "يوجد تداخل مغناطيسي قريب — أبعد الجهاز عن الحافظات المغناطيسية والمعادن",
                style = MaterialTheme.typography.labelMedium,
                color = Color(0xFFFFE0B2),
              )
            }
          }
        } else if (uiState.needsFlatHoldWarning) {
          Surface(
            shape = RoundedCornerShape(14.dp),
            color = Color.White.copy(alpha = 0.08f),
            modifier = Modifier
              .fillMaxWidth()
              .padding(top = 6.dp),
          ) {
            Text(
              text = "امسك الجهاز بشكل أفقي مسطّح للحصول على أدق قراءة",
              style = MaterialTheme.typography.labelMedium,
              color = QabasatNightGold,
              textAlign = TextAlign.Center,
              modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 7.dp),
            )
          }
        }

        // Center compass area (~80% of smaller screen dimension)
        BoxWithConstraints(
          modifier = Modifier
            .fillMaxWidth()
            .weight(1f),
          contentAlignment = Alignment.Center,
        ) {
          val compassSize = (minOf(maxWidth, maxHeight) * 0.80f).coerceIn(210.dp, 380.dp)
          QiblaCompassDial(
            dialRotationDeg = animatedDialAngle,
            qiblaBearingDeg = uiState.qiblaBearingDeg.toFloat(),
            isAligned = uiState.isAligned && uiState.hasCompassSensor && uiState.smoothedHeadingDeg != null,
            ringGlowColor = ringGlowColor,
            hasSensor = uiState.hasCompassSensor,
            modifier = Modifier
              .size(compassSize)
              .testTag("qibla_compass_canvas"),
          )
        }

        // Guidance & telemetry footer
        val bearingRounded = uiState.qiblaBearingDeg.roundToInt()
        val distanceRounded = uiState.distanceKm.roundToInt()
        val deltaAbs = kotlin.math.abs(uiState.signedDeltaDeg).roundToInt()

        Column(
          modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = if (applyBottomNavInsets) 12.dp else 6.dp),
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          if (uiState.hasCompassSensor && uiState.smoothedHeadingDeg != null) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.Center,
              modifier = Modifier.fillMaxWidth(),
            ) {
              when (uiState.turnDirection) {
                QiblaTurnDirection.TURN_RIGHT -> {
                  Icon(
                    imageVector = Icons.Filled.ChevronRight,
                    contentDescription = null,
                    tint = QiblaAccentLavender,
                    modifier = Modifier.size(28.dp),
                  )
                  Spacer(Modifier.width(6.dp))
                  Text(
                    text = "حرّك الهاتف إلى اليمين (${PrayerFormatters.toArabicIndicDigits(deltaAbs)}°)",
                    style = MaterialTheme.typography.titleLarge.copy(
                      fontFamily = AmiriFontFamily,
                      fontWeight = FontWeight.Bold,
                    ),
                    color = Color.White,
                    modifier = Modifier.testTag("qibla_guidance_text"),
                  )
                }
                QiblaTurnDirection.TURN_LEFT -> {
                  Text(
                    text = "حرّك الهاتف إلى اليسار (${PrayerFormatters.toArabicIndicDigits(deltaAbs)}°)",
                    style = MaterialTheme.typography.titleLarge.copy(
                      fontFamily = AmiriFontFamily,
                      fontWeight = FontWeight.Bold,
                    ),
                    color = Color.White,
                    modifier = Modifier.testTag("qibla_guidance_text"),
                  )
                  Spacer(Modifier.width(6.dp))
                  Icon(
                    imageVector = Icons.Filled.ChevronLeft,
                    contentDescription = null,
                    tint = QiblaAccentLavender,
                    modifier = Modifier.size(28.dp),
                  )
                }
                QiblaTurnDirection.ALIGNED -> {
                  Icon(
                    imageVector = Icons.Filled.CheckCircle,
                    contentDescription = null,
                    tint = QiblaAlignedGreen,
                    modifier = Modifier.size(24.dp),
                  )
                  Spacer(Modifier.width(8.dp))
                  Text(
                    text = "أنت متجه نحو القبلة",
                    style = MaterialTheme.typography.titleLarge.copy(
                      fontFamily = AmiriFontFamily,
                      fontWeight = FontWeight.Bold,
                    ),
                    color = QiblaAlignedGreen,
                    modifier = Modifier.testTag("qibla_guidance_text"),
                  )
                }
              }
            }
          }

          Surface(
            shape = RoundedCornerShape(16.dp),
            color = Color.White.copy(alpha = 0.08f),
            modifier = Modifier.widthIn(max = 520.dp),
          ) {
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
              horizontalArrangement = Arrangement.SpaceEvenly,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                  text = "زاوية القبلة",
                  style = MaterialTheme.typography.labelSmall,
                  color = Color.White.copy(alpha = 0.7f),
                )
                Text(
                  text = "${PrayerFormatters.toArabicIndicDigits(bearingRounded)}° من الشمال",
                  style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                  color = QabasatNightGold,
                )
              }
              Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                  text = "المسافة إلى الكعبة",
                  style = MaterialTheme.typography.labelSmall,
                  color = Color.White.copy(alpha = 0.7f),
                )
                Text(
                  text = "${PrayerFormatters.toArabicIndicDigits(distanceRounded)} كم",
                  style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                  color = Color.White,
                )
              }
            }
          }

          if (uiState.hasCompassSensor) {
            FilledTonalButton(
              onClick = viewModel::openCalibrationDialog,
              shape = RoundedCornerShape(12.dp),
              colors = ButtonDefaults.filledTonalButtonColors(
                containerColor = QiblaAccentLavender.copy(alpha = 0.2f),
                contentColor = QiblaAccentLavender,
              ),
              modifier = Modifier
                .heightIn(min = 48.dp)
                .testTag("qibla_calibrate_button"),
            ) {
              Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(Modifier.width(6.dp))
              Text("معايرة البوصلة")
            }
          }
        }
      }
    }
  }

  if (uiState.showCalibrationDialog) {
    QiblaCalibrationDialog(onDismiss = viewModel::dismissCalibrationDialog)
  }

  if (uiState.showAboutDialog) {
    QiblaAboutDialog(
      cityName = uiState.cityName,
      bearingDeg = uiState.qiblaBearingDeg,
      distanceKm = uiState.distanceKm,
      declinationDeg = uiState.magneticDeclinationDeg,
      onDismiss = viewModel::dismissAboutDialog,
    )
  }
}

@Composable
private fun QiblaCompassDial(
  dialRotationDeg: Float,
  qiblaBearingDeg: Float,
  isAligned: Boolean,
  ringGlowColor: Color,
  hasSensor: Boolean,
  modifier: Modifier = Modifier,
) {
  val northPaint = remember {
    android.graphics.Paint().apply {
      isAntiAlias = true
      textAlign = android.graphics.Paint.Align.CENTER
      isFakeBoldText = true
    }
  }
  val cardinalPaint = remember {
    android.graphics.Paint().apply {
      isAntiAlias = true
      textAlign = android.graphics.Paint.Align.CENTER
      isFakeBoldText = true
    }
  }

  Canvas(modifier = modifier) {
    val cx = size.width / 2f
    val cy = size.height / 2f
    val radius = (minOf(size.width, size.height) / 2f) * 0.88f

    // Outer ambient glow
    drawCircle(
      brush = Brush.radialGradient(
        colors = listOf(
          ringGlowColor.copy(alpha = if (isAligned) 0.40f else 0.20f),
          ringGlowColor.copy(alpha = 0.04f),
          Color.Transparent,
        ),
        center = Offset(cx, cy),
        radius = radius * 1.18f,
      ),
      radius = radius * 1.18f,
      center = Offset(cx, cy),
    )

    // Compass disk body
    drawCircle(
      brush = Brush.radialGradient(
        colors = listOf(Color(0xFF2D313B), QiblaBezelDark, Color(0xFF191C23)),
        center = Offset(cx, cy),
        radius = radius,
      ),
      radius = radius,
      center = Offset(cx, cy),
    )

    // Bezel rim highlight (glows emerald when aligned within ±1°)
    drawCircle(
      color = if (isAligned) QiblaAlignedGreen else Color.White.copy(alpha = 0.22f),
      radius = radius,
      center = Offset(cx, cy),
      style = Stroke(width = if (isAligned) 5.dp.toPx() else 2.dp.toPx()),
    )

    val effectiveRotation = if (hasSensor) dialRotationDeg else 0f

    rotate(degrees = effectiveRotation, pivot = Offset(cx, cy)) {
      // Tick marks around the rim (every 5°, stronger every 10° and 30°)
      for (deg in 0 until 360 step 5) {
        val isMajor = deg % 30 == 0
        val isTen = deg % 10 == 0
        val outerR = radius - 6.dp.toPx()
        val innerR = when {
          isMajor -> outerR - 13.dp.toPx()
          isTen -> outerR - 8.dp.toPx()
          else -> outerR - 4.5.dp.toPx()
        }
        val rad = Math.toRadians((deg - 90).toDouble())
        val start = Offset(cx + (cos(rad) * innerR).toFloat(), cy + (sin(rad) * innerR).toFloat())
        val end = Offset(cx + (cos(rad) * outerR).toFloat(), cy + (sin(rad) * outerR).toFloat())
        drawLine(
          color = when {
            deg == 0 -> QiblaAlignedGreen
            isMajor -> Color.White.copy(alpha = 0.72f)
            isTen -> Color.White.copy(alpha = 0.42f)
            else -> Color.White.copy(alpha = 0.22f)
          },
          start = start,
          end = end,
          strokeWidth = if (isMajor) 2.2.dp.toPx() else 1.2.dp.toPx(),
          cap = StrokeCap.Round,
        )
      }

      // Cardinal letters N, E, S, W inside rim
      val labelR = radius - 26.dp.toPx()
      val cardinals = listOf(0 to "N", 90 to "E", 180 to "S", 270 to "W")
      cardinals.forEach { (deg, label) ->
        val rad = Math.toRadians((deg - 90).toDouble())
        val lx = cx + (cos(rad) * labelR).toFloat()
        val ly = cy + (sin(rad) * labelR).toFloat()
        val paint = if (deg == 0) {
          northPaint.apply {
            color = android.graphics.Color.parseColor("#66BB6A")
            textSize = 16.sp.toPx()
          }
        } else {
          cardinalPaint.apply {
            color = android.graphics.Color.argb(190, 230, 234, 242)
            textSize = 13.sp.toPx()
          }
        }
        drawContext.canvas.nativeCanvas.drawText(
          label,
          lx,
          ly - (paint.descent() + paint.ascent()) / 2f,
          paint,
        )
      }

      // Qibla ray & Kaaba badge on ring at qiblaBearingDeg
      val qiblaRad = Math.toRadians((qiblaBearingDeg - 90f).toDouble())
      val rayEndR = radius - 14.dp.toPx()
      val rayEnd = Offset(
        cx + (cos(qiblaRad) * rayEndR).toFloat(),
        cy + (sin(qiblaRad) * rayEndR).toFloat(),
      )
      drawLine(
        brush = Brush.linearGradient(
          colors = listOf(
            Color.Transparent,
            (if (isAligned) QiblaAlignedGreen else QabasatNightGold).copy(alpha = 0.85f),
          ),
          start = Offset(cx, cy),
          end = rayEnd,
        ),
        start = Offset(cx, cy),
        end = rayEnd,
        strokeWidth = 3.dp.toPx(),
        cap = StrokeCap.Round,
      )

      // Kaaba icon placed directly on outer ring at Qibla azimuth
      val kaabaCenter = Offset(
        cx + (cos(qiblaRad) * radius).toFloat(),
        cy + (sin(qiblaRad) * radius).toFloat(),
      )
      drawKaabaBadge(center = kaabaCenter, badgeRadius = 15.dp.toPx(), isAligned = isAligned)
    }

    // Top fixed phone alignment notch at 12 o'clock
    drawLine(
      color = if (isAligned) QiblaAlignedGreen else Color.White.copy(alpha = 0.85f),
      start = Offset(cx, cy - radius - 10.dp.toPx()),
      end = Offset(cx, cy - radius + 6.dp.toPx()),
      strokeWidth = 3.dp.toPx(),
      cap = StrokeCap.Round,
    )

    // Center 8-pointed Islamic geometric star (Rub el Hizb: two overlapping rotated squares — NEVER 6-pointed)
    val starRadius = radius * 0.27f
    val starAccent = if (isAligned) QiblaAlignedGreen else QiblaAccentLavender
    drawEightPointedIslamicStar(
      center = Offset(cx, cy),
      squareHalfSize = starRadius,
      fillColor = Color(0xFF39404F),
      strokeColor = starAccent.copy(alpha = 0.85f),
    )

    // Directional needle aligned to phone forward heading / center ornament
    val needleLength = starRadius * 1.25f
    val needlePath = Path().apply {
      moveTo(cx, cy - needleLength)
      lineTo(cx + 6.dp.toPx(), cy)
      lineTo(cx, cy + needleLength * 0.55f)
      lineTo(cx - 6.dp.toPx(), cy)
      close()
    }
    drawPath(
      path = needlePath,
      color = starAccent,
    )

    // Small center Kaaba glyph inside the 8-pointed star
    drawKaabaBadge(
      center = Offset(cx, cy),
      badgeRadius = 11.dp.toPx(),
      isAligned = isAligned,
      drawOuterCircle = false,
    )
  }
}

/**
 * Draws an authentic 8-pointed Islamic star (Rub el Hizb) composed strictly of two
 * concentric squares at 0° and 45°. Never draws a 6-pointed star.
 */
private fun DrawScope.drawEightPointedIslamicStar(
  center: Offset,
  squareHalfSize: Float,
  fillColor: Color,
  strokeColor: Color,
) {
  val side = squareHalfSize * 1.42f
  val topLeft = Offset(center.x - side / 2f, center.y - side / 2f)
  val rectSize = Size(side, side)
  val radius = CornerRadius(4.dp.toPx(), 4.dp.toPx())

  // Square 1 (0 deg)
  drawRoundRect(
    color = fillColor,
    topLeft = topLeft,
    size = rectSize,
    cornerRadius = radius,
  )
  drawRoundRect(
    color = strokeColor,
    topLeft = topLeft,
    size = rectSize,
    cornerRadius = radius,
    style = Stroke(width = 1.8.dp.toPx()),
  )

  // Square 2 (45 deg) -> forms an 8-pointed geometric Islamic star
  rotate(degrees = 45f, pivot = center) {
    drawRoundRect(
      color = fillColor.copy(alpha = 0.94f),
      topLeft = topLeft,
      size = rectSize,
      cornerRadius = radius,
    )
    drawRoundRect(
      color = strokeColor,
      topLeft = topLeft,
      size = rectSize,
      cornerRadius = radius,
      style = Stroke(width = 1.8.dp.toPx()),
    )
  }
}

private fun DrawScope.drawKaabaBadge(
  center: Offset,
  badgeRadius: Float,
  isAligned: Boolean,
  drawOuterCircle: Boolean = true,
) {
  if (drawOuterCircle) {
    drawCircle(
      color = if (isAligned) QiblaAlignedGreen else Color(0xFF141820),
      radius = badgeRadius,
      center = center,
    )
    drawCircle(
      color = QabasatNightGold,
      radius = badgeRadius,
      center = center,
      style = Stroke(width = 1.6.dp.toPx()),
    )
  }
  val boxSide = badgeRadius * 1.08f
  val left = center.x - boxSide / 2f
  val top = center.y - boxSide / 2f
  // Black Kaaba body
  drawRoundRect(
    color = Color(0xFF161616),
    topLeft = Offset(left, top),
    size = Size(boxSide, boxSide),
    cornerRadius = CornerRadius(2.5.dp.toPx(), 2.5.dp.toPx()),
  )
  // Kiswah golden belt
  drawRect(
    color = QabasatNightGold,
    topLeft = Offset(left, top + boxSide * 0.25f),
    size = Size(boxSide, boxSide * 0.17f),
  )
  // Subtle Kaaba border
  drawRoundRect(
    color = Color.White.copy(alpha = 0.72f),
    topLeft = Offset(left, top),
    size = Size(boxSide, boxSide),
    cornerRadius = CornerRadius(2.5.dp.toPx(), 2.5.dp.toPx()),
    style = Stroke(width = 1.dp.toPx()),
  )
}

@Composable
private fun QiblaCalibrationDialog(
  onDismiss: () -> Unit,
) {
  val infiniteTransition = rememberInfiniteTransition(label = "figure_eight_calib")
  val phase by infiniteTransition.animateFloat(
    initialValue = 0f,
    targetValue = (2.0 * PI).toFloat(),
    animationSpec = infiniteRepeatable(
      animation = tween(durationMillis = 3200, easing = LinearEasing),
      repeatMode = RepeatMode.Restart,
    ),
    label = "figure_eight_phase",
  )

  AlertDialog(
    onDismissRequest = onDismiss,
    containerColor = Color(0xFF23252C),
    titleContentColor = Color.White,
    textContentColor = Color(0xFFDCE1EC),
    title = {
      Text(
        text = "معايرة البوصلة",
        style = MaterialTheme.typography.titleLarge.copy(
          fontFamily = AmiriFontFamily,
          fontWeight = FontWeight.Bold,
        ),
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth(),
      )
    },
    text = {
      Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Surface(
          shape = RoundedCornerShape(16.dp),
          color = Color(0xFF16181F),
          border = BorderStroke(1.dp, QiblaAccentLavender.copy(alpha = 0.35f)),
          modifier = Modifier
            .fillMaxWidth()
            .height(170.dp),
        ) {
          Canvas(modifier = Modifier.fillMaxSize().padding(18.dp)) {
            val cx = size.width / 2f
            val cy = size.height / 2f
            val a = size.width * 0.38f

            val path = Path()
            val steps = 120
            for (i in 0..steps) {
              val t = (i.toDouble() / steps.toDouble()) * 2.0 * PI
              val denom = 1.0 + sin(t) * sin(t)
              val x = cx + (a * cos(t) / denom).toFloat()
              val y = cy + (a * sin(t) * cos(t) / denom).toFloat()
              if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            path.close()

            drawPath(
              path = path,
              color = QiblaAccentLavender.copy(alpha = 0.45f),
              style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round),
            )

            // Moving phone & glowing beacon along the figure-8 path
            val tCur = phase.toDouble()
            val denomCur = 1.0 + sin(tCur) * sin(tCur)
            val px = cx + (a * cos(tCur) / denomCur).toFloat()
            val py = cy + (a * sin(tCur) * cos(tCur) / denomCur).toFloat()

            drawCircle(
              color = QiblaAccentLavender.copy(alpha = 0.35f),
              radius = 18.dp.toPx(),
              center = Offset(px, py),
            )
            // Tilted mini phone silhouette following figure-8
            val tiltDeg = (sin(tCur) * 24.0).toFloat()
            rotate(degrees = tiltDeg, pivot = Offset(px, py)) {
              drawRoundRect(
                color = QabasatNightGold,
                topLeft = Offset(px - 9.dp.toPx(), py - 15.dp.toPx()),
                size = Size(18.dp.toPx(), 30.dp.toPx()),
                cornerRadius = CornerRadius(3.5.dp.toPx(), 3.5.dp.toPx()),
              )
              drawRoundRect(
                color = Color(0xFF16181F),
                topLeft = Offset(px - 6.5.dp.toPx(), py - 11.dp.toPx()),
                size = Size(13.dp.toPx(), 22.dp.toPx()),
                cornerRadius = CornerRadius(1.5.dp.toPx(), 1.5.dp.toPx()),
              )
            }
          }
        }

        Text(
          text = "امسك الجهاز بالشكل الصحيح ثم حركه في حركة ثمانية عدة مرات",
          style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
          textAlign = TextAlign.Center,
          color = Color.White,
        )
      }
    },
    confirmButton = {
      Button(
        onClick = onDismiss,
        colors = ButtonDefaults.buttonColors(
          containerColor = QiblaAccentLavender,
          contentColor = Color(0xFF121318),
        ),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier
          .fillMaxWidth()
          .heightIn(min = 48.dp)
          .testTag("qibla_calibration_close_button"),
      ) {
        Text("إغلاق", style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold))
      }
    },
  )
}

@Composable
private fun QiblaAboutDialog(
  cityName: String,
  bearingDeg: Double,
  distanceKm: Double,
  declinationDeg: Float,
  onDismiss: () -> Unit,
) {
  AlertDialog(
    onDismissRequest = onDismiss,
    containerColor = Color(0xFF23252C),
    titleContentColor = Color.White,
    textContentColor = Color(0xFFDCE1EC),
    title = {
      Text(
        text = "عن القبلة",
        style = MaterialTheme.typography.titleLarge.copy(
          fontFamily = AmiriFontFamily,
          fontWeight = FontWeight.Bold,
        ),
      )
    },
    text = {
      Column(
        modifier = Modifier.verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Text(
          text = "• تُحسب زاوية القبلة بدقة عالية عبر مسار الدائرة العظمى نحو الكعبة المشرفة دون الحاجة إلى إنترنت.",
          style = MaterialTheme.typography.bodySmall,
        )
        Text(
          text = "• يُطبَّق تصحيح الانحراف المغناطيسي تلقائياً حسب موقعك (${PrayerFormatters.toArabicIndicDigits(declinationDeg.roundToInt())}° في $cityName) لتحويل قراءة البوصلة إلى الشمال الحقيقي.",
          style = MaterialTheme.typography.bodySmall,
        )
        Text(
          text = "• زاوية القبلة الحالية: ${PrayerFormatters.toArabicIndicDigits(bearingDeg.roundToInt())}° • المسافة: ${PrayerFormatters.toArabicIndicDigits(distanceKm.roundToInt())} كم.",
          style = MaterialTheme.typography.bodySmall,
          color = QabasatNightGold,
        )
        Text(
          text = "• إذا كان مؤشر الدقة منخفضاً أو برتقالياً، اضغط على «معايرة البوصلة» وحرّك الهاتف في حركة ثمانية بعيداً عن المعادن.",
          style = MaterialTheme.typography.bodySmall,
        )
      }
    },
    confirmButton = {
      TextButton(
        onClick = onDismiss,
        modifier = Modifier
          .heightIn(min = 48.dp)
          .testTag("qibla_about_close_button"),
      ) {
        Text("حسناً", color = QiblaAccentLavender)
      }
    },
  )
}
