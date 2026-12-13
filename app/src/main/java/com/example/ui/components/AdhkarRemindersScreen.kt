package com.example.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.NightsStay
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.adhkar.AdhkarRemindersState
import com.example.data.prayer.AdhanNotificationHelper
import com.example.data.prayer.PrayerFormatters
import com.example.data.prayer.PrayerType
import com.example.ui.theme.AmiriFontFamily
import com.example.viewmodel.AdhkarRemindersUiState

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AdhkarRemindersScreen(
  uiState: AdhkarRemindersUiState,
  onBack: () -> Unit,
  onAfterPrayerEnabledChange: (Boolean) -> Unit,
  onToggleAfterPrayer: (PrayerType) -> Unit,
  onAfterPrayerDelayChange: (Int) -> Unit,
  onMorningEnabledChange: (Boolean) -> Unit,
  onMorningDelayChange: (Int) -> Unit,
  onEveningEnabledChange: (Boolean) -> Unit,
  onEveningDelayChange: (Int) -> Unit,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  val canNotify = AdhanNotificationHelper.canPostNotifications(context)
  val requestNotificationPermission = rememberNotificationPermissionRequester()
  val reminders = uiState.reminders

  BackHandler { onBack() }

  Scaffold(
    modifier = modifier
      .fillMaxSize()
      .testTag("adhkar_reminders_screen"),
    containerColor = MaterialTheme.colorScheme.background,
    contentWindowInsets = WindowInsets(0, 0, 0, 0),
    topBar = {
      CenterAlignedTopAppBar(
        title = {
          Text(
            text = "تنبيهات الأذكار",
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
              .testTag("adhkar_reminders_back_btn"),
          ) {
            Icon(
              imageVector = Icons.AutoMirrored.Filled.ArrowBack,
              contentDescription = "رجوع",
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
      LazyColumn(
        modifier = Modifier
          .widthIn(max = 600.dp)
          .fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
      ) {
        if (!canNotify) {
          item {
            Card(
              shape = RoundedCornerShape(18.dp),
              colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.65f),
              ),
              modifier = Modifier.fillMaxWidth(),
            ) {
              Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
              ) {
                Text(
                  text = "الإشعارات غير مفعّلة",
                  style = MaterialTheme.typography.titleMedium,
                  fontWeight = FontWeight.Bold,
                  color = MaterialTheme.colorScheme.onErrorContainer,
                )
                Text(
                  text = "اسمح بالإشعارات لتصلك تنبيهات أذكار الصباح والمساء وما بعد الصلاة في مواعيدها.",
                  style = MaterialTheme.typography.bodyMedium,
                  color = MaterialTheme.colorScheme.onErrorContainer,
                )
                Button(
                  onClick = requestNotificationPermission,
                  shape = RoundedCornerShape(12.dp),
                  modifier = Modifier.minimumInteractiveComponentSize(),
                ) {
                  Text("تفعيل الإشعارات")
                }
              }
            }
          }
        }

        if (!uiState.hasLocation) {
          item {
            Surface(
              shape = RoundedCornerShape(16.dp),
              color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f),
              border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)),
              modifier = Modifier.fillMaxWidth(),
            ) {
              Row(
                modifier = Modifier.padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
              ) {
                Icon(
                  imageVector = Icons.Outlined.Info,
                  contentDescription = null,
                  tint = MaterialTheme.colorScheme.primary,
                )
                Text(
                  text = "تُحسب مواعيد التنبيهات تلقائيًا حسب موقعك في صفحة مواقيت الصلاة. يرجى تحديد الموقع لتشغيل التنبيهات.",
                  style = MaterialTheme.typography.bodyMedium,
                  color = MaterialTheme.colorScheme.onSurface,
                )
              }
            }
          }
        }

        // 1) After-Prayer Adhkar Reminder
        item {
          ReminderSectionCard(
            icon = Icons.Filled.NotificationsActive,
            title = "الأذكار بعد السلام من الصلاة",
            subtitle = "تذكير يفتح أذكار ما بعد الصلاة مباشرة",
            checked = reminders.afterPrayerEnabled,
            onCheckedChange = onAfterPrayerEnabledChange,
            switchTestTag = "switch_after_prayer_adhkar",
          ) {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
              Text(
                text = "الصلوات المفعّلة",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
              )
              FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                AdhkarRemindersState.FARD_PRAYERS.forEach { prayer ->
                  val selected = reminders.isPrayerEnabled(prayer)
                  FilterChip(
                    selected = selected,
                    onClick = { onToggleAfterPrayer(prayer) },
                    label = {
                      Text(
                        text = prayer.arabicName,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                      )
                    },
                    colors = FilterChipDefaults.filterChipColors(
                      selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                      selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    ),
                    modifier = Modifier.testTag("after_prayer_chip_${prayer.key}"),
                  )
                }
              }

              DelaySelectorBlock(
                label = "التذكير بعد الأذان بـ",
                minutes = reminders.afterPrayerDelayMinutes,
                minMinutes = 1,
                maxMinutes = 60,
                presets = AdhkarRemindersState.PRESET_AFTER_PRAYER_DELAYS,
                onMinutesChange = onAfterPrayerDelayChange,
                testTagPrefix = "after_prayer_delay",
              )
            }
          }
        }

        // 2) Morning Adhkar Reminder
        item {
          ReminderSectionCard(
            icon = Icons.Filled.WbSunny,
            title = "أذكار الصباح",
            subtitle = buildString {
              append("تذكير يومي بعد صلاة الفجر")
              val preview = uiState.morningPreviewTimeAr
              if (preview != null) {
                append(" • اليوم قرابة $preview")
              }
            },
            checked = reminders.morningEnabled,
            onCheckedChange = onMorningEnabledChange,
            switchTestTag = "switch_morning_adhkar",
          ) {
            DelaySelectorBlock(
              label = "بعد صلاة الفجر بـ",
              minutes = reminders.morningDelayMinutes,
              minMinutes = 0,
              maxMinutes = 180,
              presets = AdhkarRemindersState.PRESET_MORNING_EVENING_DELAYS,
              onMinutesChange = onMorningDelayChange,
              testTagPrefix = "morning_delay",
            )
          }
        }

        // 3) Evening Adhkar Reminder
        item {
          ReminderSectionCard(
            icon = Icons.Filled.NightsStay,
            title = "أذكار المساء",
            subtitle = buildString {
              append("تذكير يومي بعد صلاة العصر")
              val preview = uiState.eveningPreviewTimeAr
              if (preview != null) {
                append(" • اليوم قرابة $preview")
              }
            },
            checked = reminders.eveningEnabled,
            onCheckedChange = onEveningEnabledChange,
            switchTestTag = "switch_evening_adhkar",
          ) {
            DelaySelectorBlock(
              label = "بعد صلاة العصر بـ",
              minutes = reminders.eveningDelayMinutes,
              minMinutes = 0,
              maxMinutes = 180,
              presets = AdhkarRemindersState.PRESET_MORNING_EVENING_DELAYS,
              onMinutesChange = onEveningDelayChange,
              testTagPrefix = "evening_delay",
            )
          }
        }

        item {
          Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.38f),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Row(
              modifier = Modifier.padding(14.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
              Icon(
                imageVector = Icons.Outlined.NotificationsActive,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp),
              )
              Text(
                text = "عند الضغط على الإشعار ستفتح صفحة الذكر المناسبة مباشرة، وتُحدّث المواعيد تلقائيًا كل يوم.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }
          Spacer(Modifier.height(12.dp))
        }
      }
    }
  }
}

@Composable
private fun ReminderSectionCard(
  icon: ImageVector,
  title: String,
  subtitle: String,
  checked: Boolean,
  onCheckedChange: (Boolean) -> Unit,
  switchTestTag: String,
  expandedContent: @Composable () -> Unit,
) {
  Card(
    shape = RoundedCornerShape(22.dp),
    colors = CardDefaults.cardColors(
      containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.48f),
    ),
    border = BorderStroke(
      width = 1.dp,
      color = if (checked) {
        MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
      } else {
        MaterialTheme.colorScheme.outline.copy(alpha = 0.22f)
      },
    ),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(
      modifier = Modifier.padding(18.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Row(
          modifier = Modifier.weight(1f),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          Surface(
            shape = RoundedCornerShape(12.dp),
            color = if (checked) {
              MaterialTheme.colorScheme.primaryContainer
            } else {
              MaterialTheme.colorScheme.surface
            },
            modifier = Modifier.size(44.dp),
          ) {
            Box(contentAlignment = Alignment.Center) {
              Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(22.dp),
              )
            }
          }
          Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
              text = title,
              style = MaterialTheme.typography.titleMedium,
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
        Spacer(Modifier.width(8.dp))
        Switch(
          checked = checked,
          onCheckedChange = onCheckedChange,
          modifier = Modifier.testTag(switchTestTag),
        )
      }

      AnimatedVisibility(
        visible = checked,
        enter = expandVertically() + fadeIn(),
        exit = shrinkVertically() + fadeOut(),
      ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
          HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))
          expandedContent()
        }
      }
    }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DelaySelectorBlock(
  label: String,
  minutes: Int,
  minMinutes: Int,
  maxMinutes: Int,
  presets: List<Int>,
  onMinutesChange: (Int) -> Unit,
  testTagPrefix: String,
) {
  Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Text(
        text = label,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.onSurface,
      )
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        IconButton(
          onClick = { onMinutesChange((minutes - 5).coerceAtLeast(minMinutes)) },
          enabled = minutes > minMinutes,
          modifier = Modifier
            .minimumInteractiveComponentSize()
            .testTag("${testTagPrefix}_minus"),
        ) {
          Icon(Icons.Filled.Remove, contentDescription = "تقليل الدقائق")
        }
        Surface(
          shape = RoundedCornerShape(10.dp),
          color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
        ) {
          Text(
            text = "${PrayerFormatters.toArabicIndicDigits(minutes)} د",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onPrimaryContainer,
            modifier = Modifier
              .padding(horizontal = 12.dp, vertical = 6.dp)
              .testTag("${testTagPrefix}_value"),
          )
        }
        IconButton(
          onClick = { onMinutesChange((minutes + 5).coerceAtMost(maxMinutes)) },
          enabled = minutes < maxMinutes,
          modifier = Modifier
            .minimumInteractiveComponentSize()
            .testTag("${testTagPrefix}_plus"),
        ) {
          Icon(Icons.Filled.Add, contentDescription = "زيادة الدقائق")
        }
      }
    }

    FlowRow(
      horizontalArrangement = Arrangement.spacedBy(8.dp),
      verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      presets.forEach { preset ->
        val selected = minutes == preset
        FilterChip(
          selected = selected,
          onClick = { onMinutesChange(preset) },
          label = { Text("${PrayerFormatters.toArabicIndicDigits(preset)} د") },
          modifier = Modifier.testTag("${testTagPrefix}_preset_$preset"),
        )
      }
    }
  }
}
