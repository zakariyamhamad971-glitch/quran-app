package com.example.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.NotificationsOff
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.khatma.DailyWirdSlice
import com.example.data.khatma.KhatmaCalculator
import com.example.data.khatma.KhatmaCompletionSummary
import com.example.data.khatma.KhatmaPlan
import com.example.data.prayer.PrayerFormatters
import com.example.data.prayer.PrayerType
import com.example.ui.theme.AmiriFontFamily
import com.example.ui.theme.QabasatDeepGreen
import com.example.ui.theme.QabasatGold
import com.example.ui.theme.QabasatNightGold
import com.example.ui.theme.QabasatNightGreen
import com.example.viewmodel.KhatmaUiState

private enum class KhatmaSubPage {
  MAIN,
  SETUP,
}

@Composable
fun KhatmaScreen(
  uiState: KhatmaUiState,
  onBack: () -> Unit,
  onStartDailyWirdReader: (KhatmaPlan, Int) -> Unit,
  onMarkWirdDone: () -> Unit,
  onApplyCatchUpSpread: () -> Unit,
  onApplyCatchUpExtend: () -> Unit,
  onSavePlan: (
    durationDays: Int,
    startDateKey: String,
    startFromCurrentPosition: Boolean,
    reminderEnabled: Boolean,
    reminderPrayer: PrayerType,
    reminderDelayMinutes: Int,
  ) -> Unit,
  onDeletePlan: () -> Unit,
  onDismissCelebration: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val reduceAnimations = rememberShouldReduceAnimations()
  var subPage by rememberSaveable { mutableStateOf(KhatmaSubPage.MAIN) }

  BackHandler(enabled = subPage == KhatmaSubPage.SETUP) {
    subPage = KhatmaSubPage.MAIN
  }
  BackHandler(enabled = subPage == KhatmaSubPage.MAIN) {
    onBack()
  }

  AnimatedContent(
    targetState = subPage,
    transitionSpec = {
      if (reduceAnimations) {
        fadeIn(tween(0)) togetherWith fadeOut(tween(0))
      } else {
        fadeIn(tween(260, easing = FastOutSlowInEasing)) togetherWith
          fadeOut(tween(220, easing = FastOutSlowInEasing))
      }
    },
    label = "khatma_subpage_transition",
    modifier = modifier.fillMaxSize(),
  ) { page ->
    when (page) {
      KhatmaSubPage.MAIN -> {
        KhatmaMainPage(
          uiState = uiState,
          reduceAnimations = reduceAnimations,
          onBack = onBack,
          onOpenSetup = { subPage = KhatmaSubPage.SETUP },
          onStartDailyWirdReader = onStartDailyWirdReader,
          onMarkWirdDone = onMarkWirdDone,
          onApplyCatchUpSpread = onApplyCatchUpSpread,
          onApplyCatchUpExtend = onApplyCatchUpExtend,
          onDismissCelebration = onDismissCelebration,
        )
      }
      KhatmaSubPage.SETUP -> {
        KhatmaSetupPage(
          uiState = uiState,
          onBack = { subPage = KhatmaSubPage.MAIN },
          onSavePlan = { duration, startDateKey, fromCurrent, remEnabled, remPrayer, remDelay ->
            onSavePlan(duration, startDateKey, fromCurrent, remEnabled, remPrayer, remDelay)
            subPage = KhatmaSubPage.MAIN
          },
          onDeletePlan = {
            onDeletePlan()
            subPage = KhatmaSubPage.MAIN
          },
        )
      }
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun KhatmaMainPage(
  uiState: KhatmaUiState,
  reduceAnimations: Boolean,
  onBack: () -> Unit,
  onOpenSetup: () -> Unit,
  onStartDailyWirdReader: (KhatmaPlan, Int) -> Unit,
  onMarkWirdDone: () -> Unit,
  onApplyCatchUpSpread: () -> Unit,
  onApplyCatchUpExtend: () -> Unit,
  onDismissCelebration: () -> Unit,
) {
  val plan = uiState.activePlan
  val wird = uiState.dailyWird
  val celebration = uiState.completionSummary

  Scaffold(
    modifier = Modifier
      .fillMaxSize()
      .testTag("khatma_main_screen"),
    containerColor = MaterialTheme.colorScheme.background,
    contentWindowInsets = WindowInsets(0, 0, 0, 0),
    topBar = {
      CenterAlignedTopAppBar(
        title = {
          Text(
            text = "ختمتي",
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
              .testTag("khatma_back_button"),
          ) {
            Icon(
              imageVector = Icons.AutoMirrored.Filled.ArrowBack,
              contentDescription = "رجوع",
            )
          }
        },
        actions = {
          if (plan != null && celebration == null) {
            IconButton(
              onClick = onOpenSetup,
              modifier = Modifier
                .minimumInteractiveComponentSize()
                .testTag("khatma_edit_button"),
            ) {
              Icon(
                imageVector = Icons.Filled.Edit,
                contentDescription = "تعديل الختمة",
              )
            }
          }
        },
        colors = TopAppBarDefaults.centerAlignedTopAppBarColors(
          containerColor = MaterialTheme.colorScheme.surface,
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
      when {
        celebration != null -> {
          KhatmaCelebrationContent(
            summary = celebration,
            reduceAnimations = reduceAnimations,
            onStartNewKhatma = onOpenSetup,
            onDismissCelebration = onDismissCelebration,
          )
        }
        plan == null || wird == null -> {
          KhatmaEmptyContent(
            mushafLabel = uiState.activeMushaf.mushafLabel,
            totalPages = uiState.activeMushaf.totalPages,
            completedKhatmasCount = uiState.completedKhatmasCount,
            onStartNewKhatma = onOpenSetup,
          )
        }
        else -> {
          KhatmaDashboardContent(
            plan = plan,
            wird = wird,
            verseSummaryText = uiState.verseRangeSummary.displayTextAr,
            reduceAnimations = reduceAnimations,
            onStartDailyWirdReader = { onStartDailyWirdReader(plan, wird.startPage) },
            onMarkWirdDone = onMarkWirdDone,
            onApplyCatchUpSpread = onApplyCatchUpSpread,
            onApplyCatchUpExtend = onApplyCatchUpExtend,
            onOpenSetup = onOpenSetup,
          )
        }
      }
    }
  }
}

@Composable
private fun KhatmaEmptyContent(
  mushafLabel: String,
  totalPages: Int,
  completedKhatmasCount: Int,
  onStartNewKhatma: () -> Unit,
) {
  Column(
    modifier = Modifier
      .fillMaxSize()
      .widthIn(max = 560.dp)
      .padding(horizontal = 24.dp, vertical = 28.dp),
    verticalArrangement = Arrangement.Center,
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    Surface(
      shape = CircleShape,
      color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
      modifier = Modifier.size(96.dp),
    ) {
      Box(contentAlignment = Alignment.Center) {
        Icon(
          imageVector = Icons.AutoMirrored.Filled.MenuBook,
          contentDescription = null,
          tint = MaterialTheme.colorScheme.primary,
          modifier = Modifier.size(44.dp),
        )
      }
    }

    Spacer(Modifier.height(22.dp))

    Text(
      text = "ابدأ ختمة جديدة للقرآن الكريم",
      style = MaterialTheme.typography.headlineSmall.copy(
        fontFamily = AmiriFontFamily,
        fontWeight = FontWeight.Bold,
      ),
      textAlign = TextAlign.Center,
      color = MaterialTheme.colorScheme.onBackground,
    )

    Spacer(Modifier.height(10.dp))

    Text(
      text = "حدّد مدة الختمة وسنحسب وردك اليومي تلقائيًا وفق صفحات المصحف المختار مع متابعة تقدمك وتنبيه يومي اختياري.",
      style = MaterialTheme.typography.bodyMedium,
      textAlign = TextAlign.Center,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )

    Spacer(Modifier.height(18.dp))

    Surface(
      shape = RoundedCornerShape(16.dp),
      color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
      border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)),
    ) {
      Text(
        text = "$mushafLabel • ${PrayerFormatters.toArabicIndicDigits(totalPages)} صفحة",
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
      )
    }

    if (completedKhatmasCount > 0) {
      Spacer(Modifier.height(12.dp))
      Text(
        text = "الختمات المتممة سابقًا: ${PrayerFormatters.toArabicIndicDigits(completedKhatmasCount)}",
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.secondary,
        fontWeight = FontWeight.SemiBold,
      )
    }

    Spacer(Modifier.height(28.dp))

    Button(
      onClick = onStartNewKhatma,
      shape = RoundedCornerShape(16.dp),
      modifier = Modifier
        .fillMaxWidth()
        .height(54.dp)
        .testTag("khatma_create_button"),
    ) {
      Text(
        text = "ابدأ ختمة جديدة",
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold,
      )
    }
  }
}

@Composable
private fun KhatmaDashboardContent(
  plan: KhatmaPlan,
  wird: DailyWirdSlice,
  verseSummaryText: String,
  reduceAnimations: Boolean,
  onStartDailyWirdReader: () -> Unit,
  onMarkWirdDone: () -> Unit,
  onApplyCatchUpSpread: () -> Unit,
  onApplyCatchUpExtend: () -> Unit,
  onOpenSetup: () -> Unit,
) {
  val animatedFraction by animateFloatAsState(
    targetValue = plan.progressFraction,
    animationSpec = tween(durationMillis = qabasatDurationMs(550, reduceAnimations), easing = FastOutSlowInEasing),
    label = "khatma_ring_progress",
  )
  val percentInt = (plan.progressFraction * 100f).toInt().coerceIn(0, 100)
  val primaryColor = MaterialTheme.colorScheme.primary
  val trackColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.22f)

  LazyColumn(
    modifier = Modifier
      .fillMaxSize()
      .widthIn(max = 640.dp),
    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
    verticalArrangement = Arrangement.spacedBy(16.dp),
  ) {
    // 1. Progress Hero Card
    item(key = "progress_hero") {
      Card(
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.22f)),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
      ) {
        Column(
          modifier = Modifier
            .fillMaxWidth()
            .padding(20.dp),
          horizontalAlignment = Alignment.CenterHorizontally,
        ) {
          Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.size(144.dp),
          ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
              val strokePx = 12.dp.toPx()
              drawArc(
                color = trackColor,
                startAngle = -90f,
                sweepAngle = 360f,
                useCenter = false,
                style = Stroke(width = strokePx, cap = StrokeCap.Round),
              )
              drawArc(
                color = primaryColor,
                startAngle = -90f,
                sweepAngle = 360f * animatedFraction,
                useCenter = false,
                style = Stroke(width = strokePx, cap = StrokeCap.Round),
              )
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
              Text(
                text = "${PrayerFormatters.toArabicIndicDigits(percentInt)}٪",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = primaryColor,
              )
              Text(
                text = "${PrayerFormatters.toArabicIndicDigits(plan.pagesCompletedCount)} / ${PrayerFormatters.toArabicIndicDigits(plan.totalPlannedPages)}",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }

          Spacer(Modifier.height(14.dp))

          Text(
            text = plan.mushafLabel,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )

          Spacer(Modifier.height(14.dp))

          LinearProgressIndicator(
            progress = { animatedFraction },
            modifier = Modifier
              .fillMaxWidth()
              .height(6.dp)
              .clip(RoundedCornerShape(3.dp)),
            color = primaryColor,
            trackColor = trackColor,
          )

          Spacer(Modifier.height(16.dp))

          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            KhatmaStatChip(
              icon = Icons.Outlined.Schedule,
              label = "المتبقي",
              value = "${PrayerFormatters.toArabicIndicDigits(wird.remainingDays)} يوم",
              modifier = Modifier.weight(1f),
            )
            KhatmaStatChip(
              icon = Icons.Filled.LocalFireDepartment,
              label = "الاستمرار",
              value = "${PrayerFormatters.toArabicIndicDigits(plan.streakDays)} يوم",
              modifier = Modifier.weight(1f),
            )
            KhatmaStatChip(
              icon = Icons.Outlined.CalendarToday,
              label = "الختم المتوقع",
              value = KhatmaCalculator.formatDateArabic(wird.scheduledEndDateKey)
                .substringAfter("، "),
              modifier = Modifier.weight(1.25f),
            )
          }
        }
      }
    }

    // 2. Missed Days Catch-up Prompt (when behind schedule)
    if (wird.missedDaysInfo != null) {
      val missed = wird.missedDaysInfo
      item(key = "missed_days") {
        Card(
          shape = RoundedCornerShape(20.dp),
          colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.72f),
          ),
          border = BorderStroke(1.dp, QabasatGold.copy(alpha = 0.45f)),
          modifier = Modifier.testTag("khatma_catchup_card"),
        ) {
          Column(
            modifier = Modifier
              .fillMaxWidth()
              .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Text(
              text = "تأخرت عن الخطة بنحو ${PrayerFormatters.toArabicIndicDigits(missed.missedDaysCount)} أيام (${PrayerFormatters.toArabicIndicDigits(missed.pagesBehind)} صفحة)",
              style = MaterialTheme.typography.titleSmall,
              fontWeight = FontWeight.Bold,
              color = MaterialTheme.colorScheme.onSecondaryContainer,
            )
            Text(
              text = "يمكنك توزيع الصفحات المتبقية على الأيام الباقية أو تمديد تاريخ الختم بهدوء.",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              FilledTonalButton(
                onClick = onApplyCatchUpSpread,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                  .weight(1f)
                  .minimumInteractiveComponentSize()
                  .testTag("khatma_catchup_spread_button"),
              ) {
                Text(
                  text = "توزيع (${PrayerFormatters.toArabicIndicDigits(missed.pagesPerDayIfSpread)} ص/يوم)",
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                  style = MaterialTheme.typography.labelLarge,
                )
              }
              OutlinedButton(
                onClick = onApplyCatchUpExtend,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                  .weight(1f)
                  .minimumInteractiveComponentSize()
                  .testTag("khatma_catchup_extend_button"),
              ) {
                Text(
                  text = "تمديد الموعد",
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                  style = MaterialTheme.typography.labelLarge,
                )
              }
            }
          }
        }
      }
    }

    // 3. Today's Wird Card (Main Action)
    item(key = "today_wird") {
      val cardBg = if (wird.isCompletedToday) {
        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
      } else {
        MaterialTheme.colorScheme.surface
      }
      Card(
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = cardBg),
        border = BorderStroke(
          width = 1.5.dp,
          color = MaterialTheme.colorScheme.primary.copy(alpha = if (wird.isCompletedToday) 0.55f else 0.35f),
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 3.dp),
      ) {
        Column(
          modifier = Modifier
            .fillMaxWidth()
            .padding(20.dp),
          verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Surface(
              shape = RoundedCornerShape(12.dp),
              color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
            ) {
              Text(
                text = if (wird.isBeforeStartDate) {
                  "يبدأ في ${KhatmaCalculator.formatDateArabic(plan.startDateKey).substringAfter("، ")}"
                } else {
                  "ورد اليوم • اليوم ${PrayerFormatters.toArabicIndicDigits(wird.dayNumber)} من ${PrayerFormatters.toArabicIndicDigits(wird.totalDays)}"
                },
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
              )
            }

            if (wird.isCompletedToday) {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
              ) {
                Icon(
                  imageVector = Icons.Filled.CheckCircle,
                  contentDescription = null,
                  tint = MaterialTheme.colorScheme.primary,
                  modifier = Modifier.size(20.dp),
                )
                Text(
                  text = "مكتمل",
                  style = MaterialTheme.typography.labelLarge,
                  fontWeight = FontWeight.Bold,
                  color = MaterialTheme.colorScheme.primary,
                )
              }
            }
          }

          val pageRangeText = if (wird.startPage == wird.endPage) {
            "صفحة ${PrayerFormatters.toArabicIndicDigits(wird.startPage)}"
          } else {
            "من صفحة ${PrayerFormatters.toArabicIndicDigits(wird.startPage)} إلى صفحة ${PrayerFormatters.toArabicIndicDigits(wird.endPage)}"
          }
          Text(
            text = pageRangeText,
            style = MaterialTheme.typography.headlineSmall.copy(
              fontFamily = AmiriFontFamily,
              fontWeight = FontWeight.Bold,
            ),
            color = MaterialTheme.colorScheme.onSurface,
          )

          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Text(
              text = "${PrayerFormatters.toArabicIndicDigits(wird.pageCount)} صفحة",
              style = MaterialTheme.typography.bodyMedium,
              fontWeight = FontWeight.SemiBold,
              color = MaterialTheme.colorScheme.primary,
            )
            if (verseSummaryText.isNotBlank()) {
              Text(
                text = "•  $verseSummaryText",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
              )
            }
          }

          Spacer(Modifier.height(2.dp))

          Button(
            onClick = onStartDailyWirdReader,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
              .fillMaxWidth()
              .height(54.dp)
              .testTag("khatma_start_wird_button"),
          ) {
            Icon(
              imageVector = Icons.AutoMirrored.Filled.MenuBook,
              contentDescription = null,
              modifier = Modifier.size(20.dp),
            )
            Spacer(Modifier.width(8.dp))
            Text(
              text = "ابدأ ورد اليوم",
              style = MaterialTheme.typography.titleMedium,
              fontWeight = FontWeight.Bold,
            )
          }

          if (!wird.isCompletedToday) {
            FilledTonalButton(
              onClick = onMarkWirdDone,
              shape = RoundedCornerShape(14.dp),
              modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("khatma_mark_done_button"),
            ) {
              Icon(
                imageVector = Icons.Filled.Check,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
              )
              Spacer(Modifier.width(6.dp))
              Text(
                text = "تم",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
              )
            }
          }
        }
      }
    }

    // 4. Daily Reminder Summary Row
    item(key = "reminder_row") {
      Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.2f)),
        modifier = Modifier
          .fillMaxWidth()
          .clip(RoundedCornerShape(18.dp))
          .clickable(onClick = onOpenSetup)
          .testTag("khatma_reminder_summary_card"),
      ) {
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 14.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          Icon(
            imageVector = if (plan.reminderEnabled) Icons.Filled.NotificationsActive else Icons.Outlined.NotificationsOff,
            contentDescription = null,
            tint = if (plan.reminderEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
          )
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = "تذكير الورد اليومي",
              style = MaterialTheme.typography.titleSmall,
              fontWeight = FontWeight.SemiBold,
              color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
              text = if (plan.reminderEnabled) {
                "بعد صلاة ${plan.reminderPrayer.arabicName} بـ ${PrayerFormatters.toArabicIndicDigits(plan.reminderDelayMinutes)} دقيقة"
              } else {
                "غير مفعّل • اضغط للتفعيل"
              },
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          Icon(
            imageVector = Icons.Filled.Edit,
            contentDescription = "تعديل",
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp),
          )
        }
      }
    }
  }
}

@Composable
private fun KhatmaStatChip(
  icon: androidx.compose.ui.graphics.vector.ImageVector,
  label: String,
  value: String,
  modifier: Modifier = Modifier,
) {
  Surface(
    shape = RoundedCornerShape(14.dp),
    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
    modifier = modifier,
  ) {
    Column(
      modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
      Icon(
        imageVector = icon,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.primary,
        modifier = Modifier.size(18.dp),
      )
      Text(
        text = value,
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.onSurface,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      Text(
        text = label,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
      )
    }
  }
}

@Composable
private fun KhatmaCelebrationContent(
  summary: KhatmaCompletionSummary,
  reduceAnimations: Boolean,
  onStartNewKhatma: () -> Unit,
  onDismissCelebration: () -> Unit,
) {
  val pulseScale = if (reduceAnimations) {
    1f
  } else {
    val transition = rememberInfiniteTransition(label = "celebration_pulse")
    val anim by transition.animateFloat(
      initialValue = 0.96f,
      targetValue = 1.05f,
      animationSpec = infiniteRepeatable(
        animation = tween(1400, easing = FastOutSlowInEasing),
        repeatMode = RepeatMode.Reverse,
      ),
      label = "celebration_scale",
    )
    anim
  }

  Column(
    modifier = Modifier
      .fillMaxSize()
      .widthIn(max = 560.dp)
      .padding(horizontal = 24.dp, vertical = 28.dp)
      .testTag("khatma_celebration_screen"),
    verticalArrangement = Arrangement.Center,
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    Surface(
      shape = CircleShape,
      color = QabasatGold.copy(alpha = 0.16f),
      border = BorderStroke(2.dp, QabasatGold.copy(alpha = 0.55f)),
      modifier = Modifier
        .size(116.dp)
        .scale(pulseScale),
    ) {
      Box(contentAlignment = Alignment.Center) {
        Icon(
          imageVector = Icons.Filled.AutoAwesome,
          contentDescription = null,
          tint = QabasatGold,
          modifier = Modifier.size(52.dp),
        )
      }
    }

    Spacer(Modifier.height(24.dp))

    Text(
      text = "مبارك لك إتمام الختمة",
      style = MaterialTheme.typography.headlineMedium.copy(
        fontFamily = AmiriFontFamily,
        fontWeight = FontWeight.Bold,
      ),
      textAlign = TextAlign.Center,
      color = MaterialTheme.colorScheme.primary,
    )

    Spacer(Modifier.height(8.dp))

    Text(
      text = "الحمد لله الذي بنعمته تتم الصالحات، تقبّل الله منك وجعل القرآن ربيع قلبك.",
      style = MaterialTheme.typography.bodyLarge,
      textAlign = TextAlign.Center,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )

    Spacer(Modifier.height(22.dp))

    Card(
      shape = RoundedCornerShape(20.dp),
      colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
      border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.22f)),
      modifier = Modifier.fillMaxWidth(),
    ) {
      Column(
        modifier = Modifier.padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        CelebrationSummaryRow(
          label = "المصحف",
          value = summary.mushafLabel,
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.14f))
        CelebrationSummaryRow(
          label = "الصفحات المقروءة",
          value = "${PrayerFormatters.toArabicIndicDigits(summary.totalPages)} صفحة",
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.14f))
        CelebrationSummaryRow(
          label = "المدة",
          value = "${PrayerFormatters.toArabicIndicDigits(summary.daysTaken)} يوم",
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.14f))
        CelebrationSummaryRow(
          label = "مجموع الختمات",
          value = PrayerFormatters.toArabicIndicDigits(summary.totalKhatmasCount),
        )
      }
    }

    Spacer(Modifier.height(26.dp))

    Button(
      onClick = onStartNewKhatma,
      shape = RoundedCornerShape(16.dp),
      modifier = Modifier
        .fillMaxWidth()
        .height(54.dp)
        .testTag("khatma_celebration_new_button"),
    ) {
      Text(
        text = "ابدأ ختمة جديدة",
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold,
      )
    }

    Spacer(Modifier.height(10.dp))

    TextButton(
      onClick = onDismissCelebration,
      modifier = Modifier.minimumInteractiveComponentSize(),
    ) {
      Text(
        text = "العودة",
        style = MaterialTheme.typography.labelLarge,
      )
    }
  }
}

@Composable
private fun CelebrationSummaryRow(label: String, value: String) {
  Row(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Text(
      text = label,
      style = MaterialTheme.typography.bodyMedium,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Text(
      text = value,
      style = MaterialTheme.typography.titleSmall,
      fontWeight = FontWeight.Bold,
      color = MaterialTheme.colorScheme.onSurface,
    )
  }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun KhatmaSetupPage(
  uiState: KhatmaUiState,
  onBack: () -> Unit,
  onSavePlan: (
    durationDays: Int,
    startDateKey: String,
    startFromCurrentPosition: Boolean,
    reminderEnabled: Boolean,
    reminderPrayer: PrayerType,
    reminderDelayMinutes: Int,
  ) -> Unit,
  onDeletePlan: () -> Unit,
) {
  val existing = uiState.activePlan
  val isEditing = existing != null
  val activeMushaf = uiState.activeMushaf
  val targetTotalPages = (existing?.totalPages ?: activeMushaf.totalPages).coerceAtLeast(1)
  val targetMushafLabel = existing?.mushafLabel ?: activeMushaf.mushafLabel

  val initialDuration = existing?.durationDays ?: 30
  val isInitialCustom = initialDuration !in KhatmaCalculator.PRESET_DURATIONS

  var durationDays by rememberSaveable { mutableIntStateOf(initialDuration) }
  var isCustomDuration by rememberSaveable { mutableStateOf(isInitialCustom) }
  var customDurationInput by rememberSaveable { mutableStateOf(initialDuration.toString()) }

  val todayKey = remember { KhatmaCalculator.currentLocalDateKey() }
  val initialOffset = remember(existing, todayKey) {
    if (existing != null) KhatmaCalculator.daysBetween(todayKey, existing.startDateKey).coerceIn(-30, 60)
    else 0
  }
  var startDateOffsetDays by rememberSaveable { mutableIntStateOf(initialOffset) }
  val selectedStartDateKey = remember(todayKey, startDateOffsetDays) {
    KhatmaCalculator.addDays(todayKey, startDateOffsetDays)
  }

  var startFromCurrent by rememberSaveable {
    mutableStateOf(existing != null && existing.startPage > 1)
  }
  var reminderEnabled by rememberSaveable { mutableStateOf(existing?.reminderEnabled ?: false) }
  var reminderPrayer by rememberSaveable {
    mutableStateOf(
      existing?.reminderPrayer?.takeIf { it != PrayerType.SUNRISE } ?: PrayerType.FAJR,
    )
  }
  var reminderDelayMinutes by rememberSaveable {
    mutableIntStateOf(existing?.reminderDelayMinutes ?: 15)
  }
  var showDeleteConfirm by remember { mutableStateOf(false) }

  val previewStartPage = if (existing != null) {
    if (startFromCurrent) activeMushaf.currentPage.coerceIn(1, targetTotalPages) else existing.startPage
  } else {
    if (startFromCurrent) activeMushaf.currentPage.coerceIn(1, targetTotalPages) else 1
  }
  val estimatedPagesPerDay = KhatmaCalculator.estimateDailyPages(
    totalPages = targetTotalPages,
    startPage = previewStartPage,
    durationDays = durationDays.coerceIn(1, 365),
  )
  val estimatedEndDateKey = KhatmaCalculator.computeEndDateKey(
    startDateKey = selectedStartDateKey,
    durationDays = durationDays.coerceIn(1, 365),
  )

  Scaffold(
    modifier = Modifier
      .fillMaxSize()
      .testTag("khatma_setup_screen"),
    containerColor = MaterialTheme.colorScheme.background,
    contentWindowInsets = WindowInsets(0, 0, 0, 0),
    topBar = {
      CenterAlignedTopAppBar(
        title = {
          Text(
            text = if (isEditing) "تعديل الختمة" else "ختمة جديدة",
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
              .testTag("khatma_setup_back_button"),
          ) {
            Icon(
              imageVector = Icons.AutoMirrored.Filled.ArrowBack,
              contentDescription = "رجوع",
            )
          }
        },
        actions = {
          if (isEditing) {
            IconButton(
              onClick = { showDeleteConfirm = true },
              modifier = Modifier
                .minimumInteractiveComponentSize()
                .testTag("khatma_delete_button"),
            ) {
              Icon(
                imageVector = Icons.Outlined.DeleteOutline,
                contentDescription = "إلغاء الختمة",
                tint = MaterialTheme.colorScheme.error,
              )
            }
          }
        },
        colors = TopAppBarDefaults.centerAlignedTopAppBarColors(
          containerColor = MaterialTheme.colorScheme.surface,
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
      LazyColumn(
        modifier = Modifier
          .fillMaxSize()
          .widthIn(max = 640.dp),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
      ) {
        // Mushaf context chip
        item(key = "setup_mushaf") {
          Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.2f)),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Text(
                text = targetMushafLabel,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
              Spacer(Modifier.width(8.dp))
              Text(
                text = "${PrayerFormatters.toArabicIndicDigits(targetTotalPages)} صفحة",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
              )
            }
          }
        }

        // 1. Duration
        item(key = "setup_duration") {
          Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
              text = "مدة الختمة",
              style = MaterialTheme.typography.titleMedium,
              fontWeight = FontWeight.Bold,
            )
            FlowRow(
              horizontalArrangement = Arrangement.spacedBy(8.dp),
              verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              KhatmaCalculator.PRESET_DURATIONS.forEach { preset ->
                val selected = !isCustomDuration && durationDays == preset
                FilterChip(
                  selected = selected,
                  onClick = {
                    isCustomDuration = false
                    durationDays = preset
                    customDurationInput = preset.toString()
                  },
                  label = {
                    Text("${PrayerFormatters.toArabicIndicDigits(preset)} يوم")
                  },
                  colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                  ),
                  modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("khatma_duration_$preset"),
                )
              }
              FilterChip(
                selected = isCustomDuration,
                onClick = { isCustomDuration = true },
                label = { Text("مخصص") },
                colors = FilterChipDefaults.filterChipColors(
                  selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                ),
                modifier = Modifier
                  .minimumInteractiveComponentSize()
                  .testTag("khatma_duration_custom"),
              )
            }

            AnimatedVisibility(visible = isCustomDuration) {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.padding(top = 4.dp),
              ) {
                IconButton(
                  onClick = {
                    val next = (durationDays - 1).coerceIn(1, 365)
                    durationDays = next
                    customDurationInput = next.toString()
                  },
                  modifier = Modifier.minimumInteractiveComponentSize(),
                ) {
                  Icon(Icons.Filled.Remove, contentDescription = "إنقاص الأيام")
                }
                OutlinedTextField(
                  value = customDurationInput,
                  onValueChange = { raw ->
                    val filtered = raw.filter { it.isDigit() }.take(3)
                    customDurationInput = filtered
                    filtered.toIntOrNull()?.let { parsed ->
                      durationDays = parsed.coerceIn(1, 365)
                    }
                  },
                  label = { Text("عدد الأيام") },
                  singleLine = true,
                  keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                  modifier = Modifier
                    .weight(1f)
                    .testTag("khatma_custom_days_input"),
                )
                IconButton(
                  onClick = {
                    val next = (durationDays + 1).coerceIn(1, 365)
                    durationDays = next
                    customDurationInput = next.toString()
                  },
                  modifier = Modifier.minimumInteractiveComponentSize(),
                ) {
                  Icon(Icons.Filled.Add, contentDescription = "زيادة الأيام")
                }
              }
            }
          }
        }

        // 2. Start Point
        item(key = "setup_start_point") {
          Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
              text = "نقطة البداية",
              style = MaterialTheme.typography.titleMedium,
              fontWeight = FontWeight.Bold,
            )
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
              SelectableOptionCard(
                title = "من البداية",
                subtitle = "صفحة ${PrayerFormatters.toArabicIndicDigits(1)}",
                selected = !startFromCurrent,
                onClick = { startFromCurrent = false },
                modifier = Modifier
                  .weight(1f)
                  .testTag("khatma_start_beginning"),
              )
              SelectableOptionCard(
                title = "موضعي الحالي",
                subtitle = "صفحة ${PrayerFormatters.toArabicIndicDigits(activeMushaf.currentPage.coerceIn(1, targetTotalPages))}",
                selected = startFromCurrent,
                onClick = { startFromCurrent = true },
                modifier = Modifier
                  .weight(1f)
                  .testTag("khatma_start_current"),
              )
            }
          }
        }

        // 3. Start Date
        item(key = "setup_start_date") {
          Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
              text = "تاريخ البدء",
              style = MaterialTheme.typography.titleMedium,
              fontWeight = FontWeight.Bold,
            )
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(8.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              FilterChip(
                selected = startDateOffsetDays == 0,
                onClick = { startDateOffsetDays = 0 },
                label = { Text("اليوم") },
                modifier = Modifier
                  .minimumInteractiveComponentSize()
                  .testTag("khatma_date_today"),
              )
              FilterChip(
                selected = startDateOffsetDays == 1,
                onClick = { startDateOffsetDays = 1 },
                label = { Text("غدًا") },
                modifier = Modifier
                  .minimumInteractiveComponentSize()
                  .testTag("khatma_date_tomorrow"),
              )
              Spacer(Modifier.weight(1f))
              IconButton(
                onClick = { startDateOffsetDays = (startDateOffsetDays - 1).coerceAtLeast(0) },
                enabled = startDateOffsetDays > 0,
                modifier = Modifier.minimumInteractiveComponentSize(),
              ) {
                Icon(Icons.Filled.Remove, contentDescription = "يوم سابق")
              }
              IconButton(
                onClick = { startDateOffsetDays = (startDateOffsetDays + 1).coerceAtMost(60) },
                modifier = Modifier.minimumInteractiveComponentSize(),
              ) {
                Icon(Icons.Filled.Add, contentDescription = "يوم تالٍ")
              }
            }
            Text(
              text = KhatmaCalculator.formatDateArabic(selectedStartDateKey),
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.primary,
              fontWeight = FontWeight.SemiBold,
            )
          }
        }

        // 4. Live Estimate Card
        item(key = "setup_preview") {
          Card(
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(
              containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
            ),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)),
          ) {
            Column(
              modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
              verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              Text(
                text = "الورد اليومي التقريبي: ${PrayerFormatters.toArabicIndicDigits(estimatedPagesPerDay)} صفحة يوميًا",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
              )
              Text(
                text = "الختم المتوقع: ${KhatmaCalculator.formatDateArabic(estimatedEndDateKey)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }
        }

        // 5. Optional Prayer-based Reminder
        item(key = "setup_reminder") {
          Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.22f)),
          ) {
            Column(
              modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
              verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
              Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
              ) {
                Column(modifier = Modifier.weight(1f)) {
                  Text(
                    text = "تذكير يومي بالورد",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                  )
                  Text(
                    text = "تنبيه اختياري بعد إحدى الصلوات اليومية",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
                Switch(
                  checked = reminderEnabled,
                  onCheckedChange = { reminderEnabled = it },
                  modifier = Modifier.testTag("khatma_reminder_switch"),
                )
              }

              AnimatedVisibility(
                visible = reminderEnabled,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut(),
              ) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                  HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.16f))
                  Text(
                    text = "بعد صلاة:",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                  )
                  FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                  ) {
                    listOf(
                      PrayerType.FAJR,
                      PrayerType.DHUHR,
                      PrayerType.ASR,
                      PrayerType.MAGHRIB,
                      PrayerType.ISHA,
                    ).forEach { prayer ->
                      FilterChip(
                        selected = reminderPrayer == prayer,
                        onClick = { reminderPrayer = prayer },
                        label = { Text(prayer.arabicName) },
                        modifier = Modifier
                          .minimumInteractiveComponentSize()
                          .testTag("khatma_reminder_prayer_${prayer.key}"),
                      )
                    }
                  }

                  Text(
                    text = "المدة بعد الأذان:",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                  )
                  FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                  ) {
                    KhatmaCalculator.PRESET_REMINDER_DELAYS_MINUTES.forEach { mins ->
                      FilterChip(
                        selected = reminderDelayMinutes == mins,
                        onClick = { reminderDelayMinutes = mins },
                        label = { Text("${PrayerFormatters.toArabicIndicDigits(mins)} د") },
                        modifier = Modifier
                          .minimumInteractiveComponentSize()
                          .testTag("khatma_reminder_delay_$mins"),
                      )
                    }
                  }
                }
              }
            }
          }
        }

        // 6. Save CTA
        item(key = "setup_save") {
          Button(
            onClick = {
              onSavePlan(
                durationDays.coerceIn(1, 365),
                selectedStartDateKey,
                startFromCurrent,
                reminderEnabled,
                reminderPrayer,
                reminderDelayMinutes,
              )
            },
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
              .fillMaxWidth()
              .height(54.dp)
              .testTag("khatma_save_button"),
          ) {
            Text(
              text = if (isEditing) "حفظ التعديلات" else "ابدأ الختمة",
              style = MaterialTheme.typography.titleMedium,
              fontWeight = FontWeight.Bold,
            )
          }
        }
      }
    }
  }

  if (showDeleteConfirm) {
    AlertDialog(
      onDismissRequest = { showDeleteConfirm = false },
      title = {
        Text(
          text = "إلغاء الختمة الحالية",
          fontWeight = FontWeight.Bold,
        )
      },
      text = {
        Text("هل تريد حذف خطة الختمة الحالية؟ يمكنك بدء ختمة جديدة في أي وقت.")
      },
      confirmButton = {
        TextButton(
          onClick = {
            showDeleteConfirm = false
            onDeletePlan()
          },
          colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
        ) {
          Text("حذف", fontWeight = FontWeight.Bold)
        }
      },
      dismissButton = {
        TextButton(onClick = { showDeleteConfirm = false }) {
          Text("تراجع")
        }
      },
    )
  }
}

@Composable
private fun SelectableOptionCard(
  title: String,
  subtitle: String,
  selected: Boolean,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val bgColor = if (selected) {
    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)
  } else {
    MaterialTheme.colorScheme.surface
  }
  val borderColor = if (selected) {
    MaterialTheme.colorScheme.primary
  } else {
    MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)
  }
  Surface(
    shape = RoundedCornerShape(16.dp),
    color = bgColor,
    border = BorderStroke(if (selected) 1.5.dp else 1.dp, borderColor),
    modifier = modifier
      .clip(RoundedCornerShape(16.dp))
      .clickable(onClick = onClick)
      .minimumInteractiveComponentSize(),
  ) {
    Column(
      modifier = Modifier.padding(14.dp),
      verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
      Text(
        text = title,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.onSurface,
      )
      Text(
        text = subtitle,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
  }
}
