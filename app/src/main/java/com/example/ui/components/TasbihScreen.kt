package com.example.ui.components

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.HapticFeedbackConstants
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Vibration
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.prayer.PrayerFormatters
import com.example.data.tasbih.TasbihCatalog
import com.example.data.tasbih.TasbihDayBar
import com.example.data.tasbih.TasbihTickAudioHelper
import com.example.ui.theme.AmiriFontFamily
import com.example.viewmodel.TasbihUiState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TasbihScreen(
  uiState: TasbihUiState,
  onBack: () -> Unit,
  onTapIncrement: () -> Unit,
  onUndoLastTap: () -> Unit,
  onResetCounter: () -> Unit,
  onSelectPreset: (Int) -> Unit,
  onSelectCustomPhrase: (String) -> Unit,
  onSelectTarget: (Int) -> Unit,
  onHapticEnabledChange: (Boolean) -> Unit,
  onSoundEnabledChange: (Boolean) -> Unit,
  onKeepScreenOnChange: (Boolean) -> Unit,
  modifier: Modifier = Modifier,
) {
  BackHandler { onBack() }

  val context = LocalContext.current
  val view = LocalView.current
  val haptic = LocalHapticFeedback.current
  val reduceAnimations = rememberShouldReduceAnimations()

  var showResetDialog by remember { mutableStateOf(false) }
  var showCustomPhraseDialog by remember { mutableStateOf(false) }
  var showCustomTargetDialog by remember { mutableStateOf(false) }
  var showTargetReachedBanner by remember { mutableStateOf(false) }

  val pulseScale = remember { Animatable(1f) }
  var lastHandledTargetEventId by remember { mutableStateOf(uiState.targetCompletedEventId) }

  LaunchedEffect(uiState.targetCompletedEventId) {
    val eventId = uiState.targetCompletedEventId
    if (eventId > 0L && eventId != lastHandledTargetEventId) {
      lastHandledTargetEventId = eventId
      showTargetReachedBanner = true
      if (uiState.hapticEnabled) {
        triggerStrongTargetVibration(context, view)
      }
      if (uiState.soundEnabled) {
        TasbihTickAudioHelper.playSoftTick(isTargetReached = true)
      }
      if (!reduceAnimations) {
        pulseScale.snapTo(1f)
        pulseScale.animateTo(
          targetValue = 1.07f,
          animationSpec = tween(durationMillis = 150, easing = FastOutSlowInEasing),
        )
        pulseScale.animateTo(
          targetValue = 1f,
          animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
        )
      }
      kotlinx.coroutines.delay(1800L)
      showTargetReachedBanner = false
    }
  }

  val animatedProgress by animateFloatAsState(
    targetValue = uiState.cycleProgressFraction,
    animationSpec = tween(
      durationMillis = qabasatDurationMs(220, reduceAnimations),
      easing = FastOutSlowInEasing,
    ),
    label = "tasbihProgress",
  )

  CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
    Scaffold(
      modifier = modifier
        .fillMaxSize()
        .testTag("tasbih_screen"),
      containerColor = MaterialTheme.colorScheme.background,
      contentWindowInsets = WindowInsets(0, 0, 0, 0),
      topBar = {
        CenterAlignedTopAppBar(
          title = {
            Text(
              text = "المسبحة الإلكترونية",
              style = MaterialTheme.typography.titleLarge.copy(
                fontFamily = AmiriFontFamily,
                fontWeight = FontWeight.Bold,
              ),
            )
          },
          navigationIcon = {
            IconButton(
              onClick = onBack,
              modifier = Modifier
                .minimumInteractiveComponentSize()
                .testTag("tasbih_back_btn"),
            ) {
              Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = "رجوع",
              )
            }
          },
          actions = {
            IconButton(
              onClick = onUndoLastTap,
              enabled = uiState.canUndo,
              modifier = Modifier
                .minimumInteractiveComponentSize()
                .testTag("tasbih_undo_btn"),
            ) {
              Icon(
                imageVector = Icons.AutoMirrored.Filled.Undo,
                contentDescription = "تراجع عن آخر تسبيحة",
              )
            }
            IconButton(
              onClick = { showResetDialog = true },
              enabled = uiState.count > 0,
              modifier = Modifier
                .minimumInteractiveComponentSize()
                .testTag("tasbih_reset_btn"),
            ) {
              Icon(
                imageVector = Icons.Filled.Refresh,
                contentDescription = "تصفير العداد",
              )
            }
          },
          colors = TopAppBarDefaults.centerAlignedTopAppBarColors(
            containerColor = MaterialTheme.colorScheme.background,
            titleContentColor = MaterialTheme.colorScheme.primary,
          ),
          modifier = Modifier.windowInsetsPadding(WindowInsets.statusBars),
        )
      },
    ) { innerPadding ->
      Box(
        modifier = Modifier
          .fillMaxSize()
          .padding(innerPadding)
          .windowInsetsPadding(WindowInsets.navigationBars),
        contentAlignment = Alignment.TopCenter,
      ) {
        Column(
          modifier = Modifier
            .widthIn(max = 640.dp)
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 10.dp),
          verticalArrangement = Arrangement.spacedBy(14.dp),
          horizontalAlignment = Alignment.CenterHorizontally,
        ) {
          // Preset & custom dhikr chips
          Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            Text(
              text = "الذكر",
              style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
              color = MaterialTheme.colorScheme.primary,
            )
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
              horizontalArrangement = Arrangement.spacedBy(8.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              TasbihCatalog.presets.forEachIndexed { idx, preset ->
                val isSelected = uiState.selectedPresetIndex == idx
                FilterChip(
                  selected = isSelected,
                  onClick = { onSelectPreset(idx) },
                  label = { Text(preset.textAr) },
                  colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.18f),
                  ),
                  modifier = Modifier
                    .heightIn(min = 42.dp)
                    .testTag("tasbih_preset_${preset.id}"),
                )
              }
              FilterChip(
                selected = uiState.isCustomPhraseSelected,
                onClick = { showCustomPhraseDialog = true },
                leadingIcon = {
                  Icon(
                    imageVector = Icons.Filled.Edit,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                  )
                },
                label = {
                  Text(
                    if (uiState.isCustomPhraseSelected && uiState.customPhrase.isNotBlank()) {
                      uiState.customPhrase
                    } else {
                      "مخصص"
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                },
                modifier = Modifier
                  .heightIn(min = 42.dp)
                  .testTag("tasbih_phrase_custom"),
              )
            }
          }

          // Target chips
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text(
              text = "الهدف:",
              style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            TasbihCatalog.presetTargets.forEach { presetTarget ->
              FilterChip(
                selected = uiState.target == presetTarget,
                onClick = { onSelectTarget(presetTarget) },
                label = { Text(PrayerFormatters.toArabicIndicDigits(presetTarget)) },
                modifier = Modifier
                  .heightIn(min = 40.dp)
                  .testTag("tasbih_target_$presetTarget"),
              )
            }
            val isCustomTarget = uiState.target !in TasbihCatalog.presetTargets
            FilterChip(
              selected = isCustomTarget,
              onClick = { showCustomTargetDialog = true },
              label = {
                Text(
                  if (isCustomTarget) {
                    "مخصص (${PrayerFormatters.toArabicIndicDigits(uiState.target)})"
                  } else {
                    "مخصص"
                  },
                )
              },
              modifier = Modifier
                .heightIn(min = 40.dp)
                .testTag("tasbih_target_custom"),
            )
          }

          // Central round tap area with animated circular progress ring
          Box(
            modifier = Modifier
              .padding(vertical = 4.dp)
              .size(248.dp)
              .graphicsLayer {
                scaleX = pulseScale.value
                scaleY = pulseScale.value
              },
            contentAlignment = Alignment.Center,
          ) {
            val ringTrackColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
            val ringActiveColor = MaterialTheme.colorScheme.primary
            val ringGoldColor = MaterialTheme.colorScheme.tertiary

            Canvas(modifier = Modifier.fillMaxSize()) {
              val strokePx = 12.dp.toPx()
              val diameter = size.minDimension - strokePx
              val topLeft = Offset((size.width - diameter) / 2f, (size.height - diameter) / 2f)
              val arcSize = Size(diameter, diameter)

              drawArc(
                color = ringTrackColor,
                startAngle = -90f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = strokePx, cap = StrokeCap.Round),
              )

              val sweep = (animatedProgress.coerceIn(0f, 1f)) * 360f
              if (sweep > 0.5f) {
                drawArc(
                  brush = Brush.sweepGradient(
                    colors = listOf(ringActiveColor, ringGoldColor, ringActiveColor),
                  ),
                  startAngle = -90f,
                  sweepAngle = sweep,
                  useCenter = false,
                  topLeft = topLeft,
                  size = arcSize,
                  style = Stroke(width = strokePx, cap = StrokeCap.Round),
                )
              }
            }

            Surface(
              shape = CircleShape,
              color = MaterialTheme.colorScheme.surface,
              tonalElevation = 3.dp,
              shadowElevation = 4.dp,
              border = BorderStroke(
                width = 1.dp,
                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.25f),
              ),
              modifier = Modifier
                .size(210.dp)
                .clip(CircleShape)
                .clickable {
                  val nextCount = uiState.count + 1
                  val hitsTarget = uiState.target > 0 && nextCount % uiState.target == 0
                  if (!hitsTarget) {
                    if (uiState.hapticEnabled) {
                      runCatching {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                      }
                    }
                    if (uiState.soundEnabled) {
                      TasbihTickAudioHelper.playSoftTick(isTargetReached = false)
                    }
                  }
                  onTapIncrement()
                }
                .testTag("tasbih_tap_button"),
            ) {
              Column(
                modifier = Modifier
                  .fillMaxSize()
                  .padding(horizontal = 18.dp, vertical = 14.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
              ) {
                Text(
                  text = uiState.activePhraseAr,
                  style = MaterialTheme.typography.titleMedium.copy(
                    fontFamily = AmiriFontFamily,
                    fontWeight = FontWeight.Bold,
                  ),
                  color = MaterialTheme.colorScheme.primary,
                  textAlign = TextAlign.Center,
                  maxLines = 2,
                  overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                  text = PrayerFormatters.toArabicIndicDigits(uiState.count),
                  style = MaterialTheme.typography.displayMedium.copy(
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 46.sp,
                  ),
                  color = MaterialTheme.colorScheme.onSurface,
                  modifier = Modifier.testTag("tasbih_count_text"),
                )
                Spacer(Modifier.height(4.dp))
                Text(
                  text = if (uiState.completedCycles > 0) {
                    "الهدف ${PrayerFormatters.toArabicIndicDigits(uiState.target)} • الدورة ${PrayerFormatters.toArabicIndicDigits(uiState.completedCycles)}"
                  } else {
                    "الهدف ${PrayerFormatters.toArabicIndicDigits(uiState.target)}"
                  },
                  style = MaterialTheme.typography.labelMedium,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            }
          }

          AnimatedVisibility(
            visible = showTargetReachedBanner,
            enter = fadeIn(animationSpec = tween(qabasatDurationMs(220, reduceAnimations))),
            exit = fadeOut(animationSpec = tween(qabasatDurationMs(260, reduceAnimations))),
          ) {
            Surface(
              shape = RoundedCornerShape(16.dp),
              color = MaterialTheme.colorScheme.primary.copy(alpha = 0.15f),
              border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
            ) {
              Text(
                text = "ما شاء الله! أتممت ${PrayerFormatters.toArabicIndicDigits(uiState.target)} تسبيحة",
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
              )
            }
          }

          // Quick toggles card (haptic, sound OFF by default, keep screen awake)
          Card(
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Column(
              modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 6.dp),
            ) {
              TasbihToggleRow(
                icon = Icons.Filled.Vibration,
                title = "الاهتزاز",
                checked = uiState.hapticEnabled,
                onCheckedChange = onHapticEnabledChange,
                testTag = "tasbih_haptic_switch",
              )
              TasbihToggleRow(
                icon = if (uiState.soundEnabled) Icons.AutoMirrored.Filled.VolumeUp else Icons.AutoMirrored.Filled.VolumeOff,
                title = "صوت نقرة ناعمة",
                checked = uiState.soundEnabled,
                onCheckedChange = onSoundEnabledChange,
                testTag = "tasbih_sound_switch",
              )
              TasbihToggleRow(
                icon = Icons.Filled.LightMode,
                title = "إبقاء الشاشة مضيئة",
                checked = uiState.keepScreenOn,
                onCheckedChange = onKeepScreenOnChange,
                testTag = "tasbih_keep_screen_switch",
              )
            }
          }

          // Daily stats + 7-day Canvas bar chart
          Card(
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(defaultElevation = 1.5.dp),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Column(
              modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
              verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                  Text(
                    text = "إحصائيات التسبيح",
                    style = MaterialTheme.typography.titleSmall.copy(
                      fontFamily = AmiriFontFamily,
                      fontWeight = FontWeight.Bold,
                    ),
                    color = MaterialTheme.colorScheme.primary,
                  )
                  Text(
                    text = "آخر ٧ أيام",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }

                Surface(
                  shape = RoundedCornerShape(14.dp),
                  color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                ) {
                  Column(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                  ) {
                    Text(
                      text = "اليوم",
                      style = MaterialTheme.typography.labelSmall,
                      color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                    Text(
                      text = PrayerFormatters.toArabicIndicDigits(uiState.todayCount),
                      style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                      color = MaterialTheme.colorScheme.primary,
                      modifier = Modifier.testTag("tasbih_today_total"),
                    )
                  }
                }
              }

              TasbihSevenDayChart(
                bars = uiState.sevenDayBars,
                modifier = Modifier
                  .fillMaxWidth()
                  .testTag("tasbih_weekly_chart"),
              )
            }
          }

          Spacer(Modifier.height(10.dp))
        }
      }
    }
  }

  if (showResetDialog) {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
      AlertDialog(
        onDismissRequest = { showResetDialog = false },
        title = { Text("تصفير العداد") },
        text = { Text("هل تريد تصفير العداد الحالي؟ ستبقى إحصائياتك اليومية محفوظة.") },
        confirmButton = {
          Button(
            onClick = {
              onResetCounter()
              showResetDialog = false
            },
            modifier = Modifier
              .heightIn(min = 48.dp)
              .testTag("tasbih_reset_confirm_btn"),
          ) {
            Text("تصفير")
          }
        },
        dismissButton = {
          TextButton(
            onClick = { showResetDialog = false },
            modifier = Modifier.heightIn(min = 48.dp),
          ) {
            Text("إلغاء")
          }
        },
      )
    }
  }

  if (showCustomPhraseDialog) {
    TasbihCustomPhraseDialog(
      initialText = uiState.customPhrase,
      onDismiss = { showCustomPhraseDialog = false },
      onSave = { phrase ->
        onSelectCustomPhrase(phrase)
        showCustomPhraseDialog = false
      },
    )
  }

  if (showCustomTargetDialog) {
    TasbihCustomTargetDialog(
      initialTarget = uiState.target,
      onDismiss = { showCustomTargetDialog = false },
      onSave = { target ->
        onSelectTarget(target)
        showCustomTargetDialog = false
      },
    )
  }
}

@Composable
private fun TasbihToggleRow(
  icon: ImageVector,
  title: String,
  checked: Boolean,
  onCheckedChange: (Boolean) -> Unit,
  testTag: String,
) {
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .heightIn(min = 48.dp)
      .clickable { onCheckedChange(!checked) }
      .padding(vertical = 4.dp),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Row(
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Icon(
        imageVector = icon,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.primary,
        modifier = Modifier.size(20.dp),
      )
      Text(
        text = title,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurface,
      )
    }
    Switch(
      checked = checked,
      onCheckedChange = onCheckedChange,
      modifier = Modifier.testTag(testTag),
    )
  }
}

@Composable
private fun TasbihSevenDayChart(
  bars: List<TasbihDayBar>,
  modifier: Modifier = Modifier,
) {
  val primaryColor = MaterialTheme.colorScheme.primary
  val mutedColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)
  val baselineColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)
  val maxCount = remember(bars) { (bars.maxOfOrNull { it.count } ?: 0).coerceAtLeast(1) }

  Column(
    modifier = modifier,
    verticalArrangement = Arrangement.spacedBy(6.dp),
  ) {
    Canvas(
      modifier = Modifier
        .fillMaxWidth()
        .height(104.dp),
    ) {
      if (bars.isEmpty()) return@Canvas
      val slotWidth = size.width / bars.size.toFloat()
      val barWidth = (slotWidth * 0.44f).coerceIn(12.dp.toPx(), 28.dp.toPx())
      val chartBottom = size.height - 4.dp.toPx()
      val maxBarHeight = (size.height - 14.dp.toPx()).coerceAtLeast(12.dp.toPx())

      drawLine(
        color = baselineColor,
        start = Offset(0f, chartBottom),
        end = Offset(size.width, chartBottom),
        strokeWidth = 1.dp.toPx(),
      )

      bars.forEachIndexed { index, bar ->
        val centerX = slotWidth * index + slotWidth / 2f
        val leftX = centerX - barWidth / 2f
        val ratio = (bar.count.toFloat() / maxCount.toFloat()).coerceIn(0f, 1f)
        val barHeight = if (bar.count > 0) {
          (ratio * maxBarHeight).coerceAtLeast(8.dp.toPx())
        } else {
          4.dp.toPx()
        }
        drawRoundRect(
          color = if (bar.isToday) primaryColor else mutedColor,
          topLeft = Offset(leftX, chartBottom - barHeight),
          size = Size(barWidth, barHeight),
          cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx()),
        )
      }
    }

    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      bars.forEach { bar ->
        Column(
          modifier = Modifier.weight(1f),
          horizontalAlignment = Alignment.CenterHorizontally,
        ) {
          Text(
            text = PrayerFormatters.toArabicIndicDigits(bar.count),
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
            color = if (bar.isToday) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
          )
          Text(
            text = bar.dayShortLabelAr,
            style = MaterialTheme.typography.labelSmall.copy(
              fontSize = 10.sp,
              fontWeight = if (bar.isToday) FontWeight.Bold else FontWeight.Normal,
            ),
            color = if (bar.isToday) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
          )
        }
      }
    }
  }
}

@Composable
private fun TasbihCustomPhraseDialog(
  initialText: String,
  onDismiss: () -> Unit,
  onSave: (String) -> Unit,
) {
  var phrase by remember(initialText) { mutableStateOf(initialText) }
  CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
    AlertDialog(
      onDismissRequest = onDismiss,
      title = { Text("ذكر مخصص") },
      text = {
        OutlinedTextField(
          value = phrase,
          onValueChange = { phrase = it },
          label = { Text("اكتب الذكر") },
          singleLine = true,
          modifier = Modifier
            .fillMaxWidth()
            .testTag("tasbih_custom_phrase_input"),
        )
      },
      confirmButton = {
        Button(
          onClick = { onSave(phrase) },
          enabled = phrase.trim().isNotEmpty(),
          modifier = Modifier
            .heightIn(min = 48.dp)
            .testTag("tasbih_custom_phrase_save_btn"),
        ) {
          Text("اعتماد")
        }
      },
      dismissButton = {
        TextButton(
          onClick = onDismiss,
          modifier = Modifier.heightIn(min = 48.dp),
        ) {
          Text("إلغاء")
        }
      },
    )
  }
}

@Composable
private fun TasbihCustomTargetDialog(
  initialTarget: Int,
  onDismiss: () -> Unit,
  onSave: (Int) -> Unit,
) {
  var rawValue by remember(initialTarget) { mutableStateOf(initialTarget.toString()) }
  val parsed = rawValue.trim().toIntOrNull()
  val isValid = parsed != null && parsed in TasbihCatalog.MIN_TARGET..TasbihCatalog.MAX_TARGET

  CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
    AlertDialog(
      onDismissRequest = onDismiss,
      title = { Text("هدف مخصص") },
      text = {
        OutlinedTextField(
          value = rawValue,
          onValueChange = { raw -> rawValue = raw.filter { it.isDigit() }.take(6) },
          label = { Text("العدد المطلوب") },
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
          singleLine = true,
          modifier = Modifier
            .fillMaxWidth()
            .testTag("tasbih_custom_target_input"),
        )
      },
      confirmButton = {
        Button(
          onClick = { parsed?.let(onSave) },
          enabled = isValid,
          modifier = Modifier
            .heightIn(min = 48.dp)
            .testTag("tasbih_custom_target_save_btn"),
        ) {
          Text("تعيين")
        }
      },
      dismissButton = {
        TextButton(
          onClick = onDismiss,
          modifier = Modifier.heightIn(min = 48.dp),
        ) {
          Text("إلغاء")
        }
      },
    )
  }
}

private fun triggerStrongTargetVibration(context: Context, view: android.view.View) {
  val vibrated = runCatching {
    val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
      val manager = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
      manager?.defaultVibrator
    } else {
      @Suppress("DEPRECATION")
      context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
    }
    if (vibrator != null && vibrator.hasVibrator()) {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        vibrator.vibrate(VibrationEffect.createOneShot(90L, VibrationEffect.DEFAULT_AMPLITUDE))
      } else {
        @Suppress("DEPRECATION")
        vibrator.vibrate(90L)
      }
      true
    } else {
      false
    }
  }.getOrDefault(false)

  if (!vibrated) {
    runCatching { view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS) }
  }
}
