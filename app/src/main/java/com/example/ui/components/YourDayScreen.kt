package com.example.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Mosque
import androidx.compose.material.icons.filled.NightsStay
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.RadioButtonChecked
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.adhkar.AdhkarPeriod
import com.example.data.adhkar.AdhkarReminderCategoryResolver
import com.example.data.adhkar.AdhkarReminderType
import com.example.data.khatma.DailyWirdSlice
import com.example.data.khatma.KhatmaPlan
import com.example.data.prayer.PrayerFormatters
import com.example.ui.theme.AmiriFontFamily
import com.example.ui.theme.QabasatDeepGreen
import com.example.ui.theme.QabasatGoldSoft
import com.example.ui.theme.QabasatNightGold
import com.example.viewmodel.AdhkarUiState
import com.example.viewmodel.AdhkarViewModel
import com.example.viewmodel.KhatmaUiState
import com.example.viewmodel.PrayerTimesUiState
import com.example.viewmodel.QiblaUiState
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun YourDayScreen(
  prayerUiState: PrayerTimesUiState,
  khatmaUiState: KhatmaUiState,
  adhkarUiState: AdhkarUiState,
  qiblaUiState: QiblaUiState,
  isDarkTheme: Boolean,
  applyBottomNavInsets: Boolean,
  onOpenPrayers: () -> Unit,
  onStartDailyWird: (KhatmaPlan, Int) -> Unit,
  onOpenKhatma: () -> Unit,
  onOpenCurrentAdhkar: (String) -> Unit,
  onOpenQibla: () -> Unit,
  onOpenAdhkarReminders: () -> Unit,
  onOpenBookmarks: (() -> Unit)? = null,
  onOpenTasbih: (() -> Unit)? = null,
  modifier: Modifier = Modifier,
) {
  val reduceAnimations = rememberShouldReduceAnimations()
  var cardsVisible by remember { mutableStateOf(reduceAnimations) }
  LaunchedEffect(Unit) {
    cardsVisible = true
  }

  val autoPeriod = remember(prayerUiState.todayRecord) {
    AdhkarViewModel.resolveAutomaticPeriod(prayerUiState.todayRecord)
  }
  val currentAdhkarCategoryId = remember(autoPeriod, adhkarUiState.catalog, adhkarUiState.morningCategory, adhkarUiState.eveningCategory) {
    when (autoPeriod) {
      AdhkarPeriod.MORNING -> {
        adhkarUiState.morningCategory?.id
          ?: AdhkarReminderCategoryResolver.resolveCategoryId(
            type = AdhkarReminderType.MORNING,
            catalog = adhkarUiState.catalog,
          )
      }
      AdhkarPeriod.EVENING -> {
        adhkarUiState.eveningCategory?.id
          ?: AdhkarReminderCategoryResolver.resolveCategoryId(
            type = AdhkarReminderType.EVENING,
            catalog = adhkarUiState.catalog,
          )
      }
    }
  }
  val currentAdhkarCategory = remember(currentAdhkarCategoryId, adhkarUiState) {
    adhkarUiState.findCategoryById(currentAdhkarCategoryId)
      ?: if (autoPeriod == AdhkarPeriod.MORNING) adhkarUiState.morningCategory else adhkarUiState.eveningCategory
  }
  val currentAdhkarProgress = adhkarUiState.categoryProgress[currentAdhkarCategoryId]

  CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
    Box(
      modifier = modifier
        .fillMaxSize()
        .testTag("your_day_screen"),
    ) {
      IslamicAmbientBackground(isDarkTheme = isDarkTheme)

      Box(
        modifier = Modifier
          .fillMaxSize()
          .windowInsetsPadding(WindowInsets.statusBars)
          .let { if (applyBottomNavInsets) it.windowInsetsPadding(WindowInsets.navigationBars) else it },
        contentAlignment = Alignment.TopCenter,
      ) {
        Column(
          modifier = Modifier
            .widthIn(max = 640.dp)
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 14.dp),
          verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
          YourDayHeader(
            hijriDateText = prayerUiState.hijriDateText,
            gregorianDateText = prayerUiState.gregorianDateText,
            cityName = prayerUiState.settings.location?.resolvedLabel()?.takeIf { it.isNotBlank() }
              ?: qiblaUiState.cityName,
          )

          StaggeredDayCard(visible = cardsVisible, index = 0, reduceAnimations = reduceAnimations) {
            YourDayNextPrayerCard(
              prayerUiState = prayerUiState,
              isDarkTheme = isDarkTheme,
              onClick = onOpenPrayers,
            )
          }

          StaggeredDayCard(visible = cardsVisible, index = 1, reduceAnimations = reduceAnimations) {
            YourDayKhatmaCard(
              khatmaUiState = khatmaUiState,
              onStartWird = onStartDailyWird,
              onOpenKhatma = onOpenKhatma,
            )
          }

          StaggeredDayCard(visible = cardsVisible, index = 2, reduceAnimations = reduceAnimations) {
            YourDayCurrentAdhkarCard(
              autoPeriod = autoPeriod,
              categoryTitle = currentAdhkarCategory?.titleAr
                ?: if (autoPeriod == AdhkarPeriod.MORNING) "أذكار الصباح" else "أذكار المساء",
              completedItems = currentAdhkarProgress?.completedItems ?: 0,
              totalItems = currentAdhkarProgress?.totalCountableItems
                ?: currentAdhkarCategory?.items?.size
                ?: 0,
              isCompleted = currentAdhkarProgress?.isCompleted == true,
              onOpen = { onOpenCurrentAdhkar(currentAdhkarCategoryId) },
            )
          }

          StaggeredDayCard(visible = cardsVisible, index = 3, reduceAnimations = reduceAnimations) {
            YourDayQiblaCard(
              qiblaUiState = qiblaUiState,
              isDarkTheme = isDarkTheme,
              onOpenQibla = onOpenQibla,
            )
          }

          StaggeredDayCard(visible = cardsVisible, index = 4, reduceAnimations = reduceAnimations) {
            YourDayQuickToolsSection(
              onOpenAdhkarReminders = onOpenAdhkarReminders,
              onOpenBookmarks = onOpenBookmarks,
              onOpenTasbih = onOpenTasbih,
            )
          }

          Spacer(Modifier.height(10.dp))
        }
      }
    }
  }
}

@Composable
private fun StaggeredDayCard(
  visible: Boolean,
  index: Int,
  reduceAnimations: Boolean,
  content: @Composable () -> Unit,
) {
  if (reduceAnimations) {
    content()
    return
  }
  val delayMs = (index * 45).coerceAtMost(240)
  val progress by animateFloatAsState(
    targetValue = if (visible) 1f else 0f,
    animationSpec = tween(durationMillis = 280, delayMillis = delayMs, easing = FastOutSlowInEasing),
    label = "your_day_card_$index",
  )
  val maxShiftPx = with(LocalDensity.current) { 14.dp.toPx() }
  Box(
    modifier = Modifier.graphicsLayer {
      alpha = progress
      translationY = (1f - progress) * maxShiftPx
    },
  ) {
    content()
  }
}

@Composable
private fun YourDayHeader(
  hijriDateText: String,
  gregorianDateText: String,
  cityName: String,
) {
  Column(
    modifier = Modifier
      .fillMaxWidth()
      .padding(horizontal = 4.dp, vertical = 2.dp),
    verticalArrangement = Arrangement.spacedBy(4.dp),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Text(
        text = "يومك",
        style = MaterialTheme.typography.headlineMedium.copy(
          fontFamily = AmiriFontFamily,
          fontWeight = FontWeight.Bold,
        ),
        color = MaterialTheme.colorScheme.primary,
      )
      if (cityName.isNotBlank()) {
        Surface(
          shape = RoundedCornerShape(50),
          color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
          ) {
            Icon(
              imageVector = Icons.Filled.LocationOn,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.primary,
              modifier = Modifier.size(14.dp),
            )
            Text(
              text = cityName,
              style = MaterialTheme.typography.labelMedium,
              color = MaterialTheme.colorScheme.onPrimaryContainer,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }
      }
    }

    if (hijriDateText.isNotBlank() || gregorianDateText.isNotBlank()) {
      Text(
        text = listOf(hijriDateText, gregorianDateText)
          .filter { it.isNotBlank() }
          .joinToString(" • "),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

@Composable
private fun YourDayNextPrayerCard(
  prayerUiState: PrayerTimesUiState,
  isDarkTheme: Boolean,
  onClick: () -> Unit,
) {
  val heroBg = if (isDarkTheme) Color(0xFF143530) else QabasatDeepGreen
  val goldAccent = if (isDarkTheme) QabasatNightGold else QabasatGoldSoft
  val nextPrayer = prayerUiState.nextPrayer
  val timeZoneId = prayerUiState.settings.location?.timeZoneId
    ?: java.util.TimeZone.getDefault().id

  Surface(
    shape = RoundedCornerShape(20.dp),
    color = heroBg,
    shadowElevation = 3.dp,
    modifier = Modifier
      .fillMaxWidth()
      .clip(RoundedCornerShape(20.dp))
      .clickable(onClick = onClick)
      .testTag("your_day_prayer_card"),
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Icon(
            imageVector = Icons.Filled.Mosque,
            contentDescription = null,
            tint = goldAccent,
            modifier = Modifier.size(20.dp),
          )
          Text(
            text = if (nextPrayer?.isTomorrow == true) "الصلاة القادمة (غداً)" else "الصلاة القادمة",
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
            color = Color.White.copy(alpha = 0.88f),
          )
        }
        Icon(
          imageVector = Icons.AutoMirrored.Filled.ArrowForward,
          contentDescription = "عرض المواقيت",
          tint = goldAccent,
          modifier = Modifier.size(20.dp),
        )
      }

      HorizontalDivider(color = Color.White.copy(alpha = 0.14f))

      if (nextPrayer != null) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = nextPrayer.prayerType.arabicName,
              style = MaterialTheme.typography.headlineSmall.copy(
                fontFamily = AmiriFontFamily,
                fontWeight = FontWeight.Bold,
              ),
              color = Color.White,
            )
            Text(
              text = PrayerFormatters.formatTime12hArabic(nextPrayer.targetEpochMs, timeZoneId),
              style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
              color = goldAccent,
            )
          }

          Column(horizontalAlignment = Alignment.End) {
            Text(
              text = "المتبقي",
              style = MaterialTheme.typography.labelSmall,
              color = Color.White.copy(alpha = 0.74f),
            )
            YourDayCountdownText(
              targetEpochMs = nextPrayer.targetEpochMs,
              color = goldAccent,
            )
          }
        }
      } else {
        Text(
          text = "افتح المواقيت لتحديد موقعك وحساب أوقات الصلاة",
          style = MaterialTheme.typography.bodyMedium,
          color = Color.White.copy(alpha = 0.9f),
        )
      }
    }
  }
}

@Composable
private fun YourDayCountdownText(
  targetEpochMs: Long,
  color: Color,
) {
  var remainingMs by remember(targetEpochMs) {
    mutableLongStateOf((targetEpochMs - System.currentTimeMillis()).coerceAtLeast(0L))
  }
  LaunchedEffect(targetEpochMs) {
    while (isActive) {
      val now = System.currentTimeMillis()
      remainingMs = (targetEpochMs - now).coerceAtLeast(0L)
      val sleepMs = (1000L - (now % 1000L)).coerceIn(200L, 1000L)
      delay(sleepMs)
    }
  }
  Text(
    text = PrayerFormatters.formatCountdownHmsArabic(remainingMs),
    style = MaterialTheme.typography.titleLarge.copy(
      fontWeight = FontWeight.Bold,
      fontSize = 20.sp,
    ),
    color = color,
    maxLines = 1,
    modifier = Modifier.testTag("your_day_prayer_countdown"),
  )
}

@Composable
private fun YourDayKhatmaCard(
  khatmaUiState: KhatmaUiState,
  onStartWird: (KhatmaPlan, Int) -> Unit,
  onOpenKhatma: () -> Unit,
) {
  val plan = khatmaUiState.activePlan
  val wird: DailyWirdSlice? = khatmaUiState.dailyWird
  val verseSummary = khatmaUiState.verseRangeSummary

  Card(
    shape = RoundedCornerShape(20.dp),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.95f)),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.22f)),
    elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
    modifier = Modifier
      .fillMaxWidth()
      .testTag("your_day_khatma_card"),
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.primaryContainer,
            modifier = Modifier.size(38.dp),
          ) {
            Box(contentAlignment = Alignment.Center) {
              Icon(
                imageVector = Icons.AutoMirrored.Filled.MenuBook,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp),
              )
            }
          }
          Column {
            Text(
              text = "وردك اليومي",
              style = MaterialTheme.typography.titleMedium.copy(
                fontFamily = AmiriFontFamily,
                fontWeight = FontWeight.Bold,
              ),
              color = MaterialTheme.colorScheme.onSurface,
            )
            if (plan != null) {
              Text(
                text = plan.mushafLabel,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
          }
        }

        if (wird?.isCompletedToday == true) {
          Surface(
            shape = RoundedCornerShape(50),
            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
              Icon(
                imageVector = Icons.Filled.CheckCircle,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(16.dp),
              )
              Text(
                text = "تم اليوم",
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.primary,
              )
            }
          }
        }
      }

      if (plan != null && wird != null) {
        val pageRangeLabel = "من ص ${PrayerFormatters.toArabicIndicDigits(wird.startPage)} إلى ص ${PrayerFormatters.toArabicIndicDigits(wird.endPage)}"
        val detailLabel = listOfNotNull(
          pageRangeLabel,
          verseSummary.displayTextAr.takeIf { it.isNotBlank() },
        ).joinToString(" • ")

        Text(
          text = detailLabel,
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurface,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
        )

        val progress = plan.progressFraction.coerceIn(0f, 1f)
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
          LinearProgressIndicator(
            progress = { progress },
            modifier = Modifier
              .fillMaxWidth()
              .height(7.dp)
              .clip(RoundedCornerShape(50)),
          )
          Text(
            text = "تقدم الختمة ${PrayerFormatters.toArabicIndicDigits((progress * 100f).roundToInt())}٪",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          Button(
            onClick = { onStartWird(plan, wird.startPage) },
            modifier = Modifier
              .weight(1f)
              .heightIn(min = 48.dp)
              .testTag("your_day_khatma_start_btn"),
          ) {
            Text(
              text = if (wird.isCompletedToday) "قراءة إضافية" else "ابدأ",
              maxLines = 1,
            )
          }
          OutlinedButton(
            onClick = onOpenKhatma,
            modifier = Modifier
              .weight(1f)
              .heightIn(min = 48.dp)
              .testTag("your_day_khatma_open_btn"),
          ) {
            Text("ختمتي", maxLines = 1)
          }
        }
      } else {
        Text(
          text = "أنشئ خطة ختمة يومية بسيطة وسيتابع التطبيق تقدمك تلقائياً مع قراءتك.",
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Button(
          onClick = onOpenKhatma,
          modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .testTag("your_day_khatma_create_btn"),
        ) {
          Text("ابدأ ختمة")
        }
      }
    }
  }
}

@Composable
private fun YourDayCurrentAdhkarCard(
  autoPeriod: AdhkarPeriod,
  categoryTitle: String,
  completedItems: Int,
  totalItems: Int,
  isCompleted: Boolean,
  onOpen: () -> Unit,
) {
  val isMorning = autoPeriod == AdhkarPeriod.MORNING

  Card(
    shape = RoundedCornerShape(20.dp),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.95f)),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.22f)),
    elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
    modifier = Modifier
      .fillMaxWidth()
      .testTag("your_day_adhkar_card"),
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(10.dp),
          modifier = Modifier.weight(1f),
        ) {
          Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.secondaryContainer,
            modifier = Modifier.size(40.dp),
          ) {
            Box(contentAlignment = Alignment.Center) {
              Icon(
                imageVector = if (isMorning) Icons.Filled.WbSunny else Icons.Filled.NightsStay,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(22.dp),
              )
            }
          }
          Column {
            Text(
              text = categoryTitle,
              style = MaterialTheme.typography.titleMedium.copy(
                fontFamily = AmiriFontFamily,
                fontWeight = FontWeight.Bold,
              ),
              color = MaterialTheme.colorScheme.onSurface,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
            val subtitle = when {
              isCompleted -> "أتممت هذا الباب اليوم ✓"
              totalItems > 0 -> "${PrayerFormatters.toArabicIndicDigits(completedItems)} من ${PrayerFormatters.toArabicIndicDigits(totalItems)} ذكراً"
              else -> if (isMorning) "أذكار الوقت الصباحي" else "أذكار الوقت المسائي"
            }
            Text(
              text = subtitle,
              style = MaterialTheme.typography.bodySmall,
              color = if (isCompleted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }

        FilledTonalButton(
          onClick = onOpen,
          modifier = Modifier
            .heightIn(min = 48.dp)
            .testTag("your_day_adhkar_open_btn"),
        ) {
          Text("افتح")
        }
      }

      if (totalItems > 0) {
        val ratio = (completedItems.toFloat() / totalItems.toFloat()).coerceIn(0f, 1f)
        LinearProgressIndicator(
          progress = { ratio },
          modifier = Modifier
            .fillMaxWidth()
            .height(6.dp)
            .clip(RoundedCornerShape(50)),
        )
      }
    }
  }
}

@Composable
private fun YourDayQiblaCard(
  qiblaUiState: QiblaUiState,
  isDarkTheme: Boolean,
  onOpenQibla: () -> Unit,
) {
  val bearingInt = qiblaUiState.qiblaBearingDeg.roundToInt()
  val distanceInt = qiblaUiState.distanceKm.roundToInt()

  Card(
    shape = RoundedCornerShape(20.dp),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.95f)),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.22f)),
    elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
    modifier = Modifier
      .fillMaxWidth()
      .testTag("your_day_qibla_card"),
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(16.dp),
      horizontalArrangement = Arrangement.spacedBy(12.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      MiniQiblaBearingDial(
        bearingDeg = qiblaUiState.qiblaBearingDeg.toFloat(),
        isDarkTheme = isDarkTheme,
      )

      Column(
        modifier = Modifier.weight(1f),
        verticalArrangement = Arrangement.spacedBy(2.dp),
      ) {
        Text(
          text = "اتجاه القبلة",
          style = MaterialTheme.typography.titleMedium.copy(
            fontFamily = AmiriFontFamily,
            fontWeight = FontWeight.Bold,
          ),
          color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
          text = "${PrayerFormatters.toArabicIndicDigits(bearingInt)}° من الشمال • ${qiblaUiState.cityName}",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        Text(
          text = "المسافة إلى الكعبة: ${PrayerFormatters.toArabicIndicDigits(distanceInt)} كم",
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }

      FilledTonalButton(
        onClick = onOpenQibla,
        modifier = Modifier
          .heightIn(min = 48.dp)
          .testTag("your_day_qibla_open_btn"),
      ) {
        Icon(
          imageVector = Icons.Filled.Explore,
          contentDescription = null,
          modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.width(6.dp))
        Text("البوصلة")
      }
    }
  }
}

@Composable
private fun MiniQiblaBearingDial(
  bearingDeg: Float,
  isDarkTheme: Boolean,
) {
  val ringColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.3f)
  val needleColor = if (isDarkTheme) QabasatNightGold else QabasatDeepGreen
  val bgColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)

  Box(
    modifier = Modifier.size(54.dp),
    contentAlignment = Alignment.Center,
  ) {
    Canvas(modifier = Modifier.fillMaxSize()) {
      val radius = size.minDimension / 2f
      drawCircle(color = bgColor, radius = radius)
      drawCircle(
        color = ringColor,
        radius = radius - 2.dp.toPx(),
        style = Stroke(width = 2.dp.toPx()),
      )
      rotate(degrees = bearingDeg, pivot = center) {
        val tipY = center.y - radius * 0.62f
        val tailY = center.y + radius * 0.42f
        drawLine(
          color = needleColor,
          start = Offset(center.x, tailY),
          end = Offset(center.x, tipY),
          strokeWidth = 2.6.dp.toPx(),
          cap = StrokeCap.Round,
        )
        val arrowPath = Path().apply {
          moveTo(center.x, tipY - 3.dp.toPx())
          lineTo(center.x - 5.dp.toPx(), tipY + 6.dp.toPx())
          lineTo(center.x + 5.dp.toPx(), tipY + 6.dp.toPx())
          close()
        }
        drawPath(arrowPath, color = needleColor)
      }
      drawCircle(color = needleColor, radius = 3.dp.toPx())
    }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun YourDayQuickToolsSection(
  onOpenAdhkarReminders: () -> Unit,
  onOpenBookmarks: (() -> Unit)?,
  onOpenTasbih: (() -> Unit)?,
) {
  Column(
    modifier = Modifier.fillMaxWidth(),
    verticalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    Text(
      text = "وصول سريع",
      style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
      color = MaterialTheme.colorScheme.primary,
      modifier = Modifier.padding(horizontal = 4.dp),
    )

    FlowRow(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(10.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      FilledTonalButton(
        onClick = onOpenAdhkarReminders,
        modifier = Modifier
          .heightIn(min = 48.dp)
          .testTag("your_day_adhkar_reminders_btn"),
      ) {
        Icon(
          imageVector = Icons.Filled.NotificationsActive,
          contentDescription = null,
          modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.width(6.dp))
        Text("تنبيهات الأذكار")
      }

      if (onOpenBookmarks != null) {
        FilledTonalButton(
          onClick = onOpenBookmarks,
          modifier = Modifier
            .heightIn(min = 48.dp)
            .testTag("your_day_bookmarks_btn"),
        ) {
          Icon(
            imageVector = Icons.Filled.Bookmark,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
          )
          Spacer(Modifier.width(6.dp))
          Text("علاماتي")
        }
      }

      if (onOpenTasbih != null) {
        FilledTonalButton(
          onClick = onOpenTasbih,
          modifier = Modifier
            .heightIn(min = 48.dp)
            .testTag("your_day_tasbih_btn"),
        ) {
          Icon(
            imageVector = Icons.Filled.RadioButtonChecked,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
          )
          Spacer(Modifier.width(6.dp))
          Text("المسبحة")
        }
      }
    }
  }
}
