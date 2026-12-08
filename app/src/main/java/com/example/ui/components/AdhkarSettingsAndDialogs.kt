package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BrightnessHigh
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.Vibration
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.adhkar.AdhkarCatalog
import com.example.data.adhkar.AdhkarDisplayLanguage
import com.example.data.adhkar.AdhkarItem
import com.example.data.adhkar.AdhkarSettingsState
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdhkarSettingsSheet(
  settings: AdhkarSettingsState,
  hasEnglishContent: Boolean,
  catalog: AdhkarCatalog?,
  onFontSizeChange: (Float) -> Unit,
  onHapticChange: (Boolean) -> Unit,
  onAutoAdvanceChange: (Boolean) -> Unit,
  onDailyResetChange: (Boolean) -> Unit,
  onKeepScreenOnChange: (Boolean) -> Unit,
  onDisplayLanguageChange: (AdhkarDisplayLanguage) -> Unit,
  onDismiss: () -> Unit,
) {
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = sheetState,
    containerColor = MaterialTheme.colorScheme.surface,
  ) {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .verticalScroll(rememberScrollState())
          .padding(horizontal = 18.dp)
          .padding(bottom = 28.dp)
          .testTag("adhkar_settings_sheet"),
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = "إعدادات الأذكار",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary,
          )
          IconButton(
            onClick = onDismiss,
            modifier = Modifier
              .minimumInteractiveComponentSize()
              .testTag("adhkar_settings_close"),
          ) {
            Icon(Icons.Filled.Close, contentDescription = "إغلاق")
          }
        }

        // Arabic text font size
        Surface(
          shape = RoundedCornerShape(14.dp),
          color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                  imageVector = Icons.Filled.TextFields,
                  contentDescription = null,
                  tint = MaterialTheme.colorScheme.primary,
                  modifier = Modifier.size(20.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                  text = "حجم الخط العربي",
                  style = MaterialTheme.typography.titleMedium,
                )
              }
              Text(
                text = "${settings.fontSizeSp.roundToInt()} ن",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.testTag("adhkar_font_size_value"),
              )
            }
            Slider(
              value = settings.fontSizeSp,
              onValueChange = onFontSizeChange,
              valueRange = 16f..36f,
              steps = 9,
              modifier = Modifier
                .fillMaxWidth()
                .testTag("adhkar_font_size_slider"),
            )
          }
        }

        AdhkarSwitchRow(
          icon = Icons.Filled.Vibration,
          title = "اهتزاز خفيف عند التسبيح",
          subtitle = "استجابة لمسية لطيفة مع كل ضغطة على العدّاد",
          checked = settings.hapticOnTap,
          onCheckedChange = onHapticChange,
          testTag = "adhkar_setting_haptic",
        )

        AdhkarSwitchRow(
          icon = Icons.Filled.SkipNext,
          title = "الانتقال التلقائي للذكر التالي",
          subtitle = "فتح الذكر التالي تلقائيًا بعد إكمال العدّاد في عرض البطاقات",
          checked = settings.autoAdvanceOnComplete,
          onCheckedChange = onAutoAdvanceChange,
          testTag = "adhkar_setting_auto_advance",
        )

        AdhkarSwitchRow(
          icon = Icons.Filled.RestartAlt,
          title = "تصفير العدّادات يوميًا",
          subtitle = "إعادة ضبط الإنجاز تلقائيًا عند منتصف الليل لبداية يوم جديد",
          checked = settings.dailyResetEnabled,
          onCheckedChange = onDailyResetChange,
          testTag = "adhkar_setting_daily_reset",
        )

        AdhkarSwitchRow(
          icon = Icons.Filled.BrightnessHigh,
          title = "إبقاء الشاشة مضاءة في الأذكار",
          subtitle = "يمنع انطفاء الشاشة أثناء قراءة الأذكار فقط ويعود للوضع الطبيعي عند المغادرة",
          checked = settings.keepScreenOn,
          onCheckedChange = onKeepScreenOnChange,
          testTag = "adhkar_setting_keep_screen_on",
        )

        // Language selector ONLY shown when loaded data actually contains textEn
        if (hasEnglishContent) {
          Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
            modifier = Modifier
              .fillMaxWidth()
              .testTag("adhkar_setting_language_card"),
          ) {
            Column(
              modifier = Modifier.padding(14.dp),
              verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                  imageVector = Icons.Filled.Language,
                  contentDescription = null,
                  tint = MaterialTheme.colorScheme.primary,
                  modifier = Modifier.size(20.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                  text = "لغة العرض",
                  style = MaterialTheme.typography.titleMedium,
                )
              }
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                AdhkarDisplayLanguage.entries.forEach { lang ->
                  val selected = settings.displayLanguage == lang
                  Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (selected) {
                      MaterialTheme.colorScheme.primaryContainer
                    } else {
                      MaterialTheme.colorScheme.surface
                    },
                    border = BorderStroke(
                      width = if (selected) 1.5.dp else 1.dp,
                      color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.5f),
                    ),
                    modifier = Modifier
                      .weight(1f)
                      .heightIn(min = 48.dp)
                      .clip(RoundedCornerShape(10.dp))
                      .clickable { onDisplayLanguageChange(lang) }
                      .testTag("adhkar_lang_${lang.name}"),
                  ) {
                    Box(
                      contentAlignment = Alignment.Center,
                      modifier = Modifier.padding(horizontal = 6.dp, vertical = 10.dp),
                    ) {
                      Text(
                        text = lang.labelAr,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface,
                      )
                    }
                  }
                }
              }
            }
          }
        }

        if (catalog != null && (catalog.source.isNotBlank() || catalog.sourceUrl.isNotBlank() || catalog.license.isNotBlank())) {
          HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
          Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
            modifier = Modifier
              .fillMaxWidth()
              .testTag("adhkar_source_info_card"),
          ) {
            Column(
              modifier = Modifier.padding(14.dp),
              verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
              Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                  imageVector = Icons.Filled.Info,
                  contentDescription = null,
                  tint = MaterialTheme.colorScheme.primary,
                  modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                  text = "مصدر بيانات الأذكار والترخيص",
                  style = MaterialTheme.typography.titleSmall,
                  fontWeight = FontWeight.Bold,
                  color = MaterialTheme.colorScheme.primary,
                )
              }
              if (catalog.source.isNotBlank()) {
                Text(
                  text = "المصدر: ${catalog.source}",
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurface,
                )
              }
              if (catalog.license.isNotBlank()) {
                Text(
                  text = "الترخيص: ${catalog.license}",
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
              if (catalog.sourceUrl.isNotBlank()) {
                Text(
                  text = catalog.sourceUrl,
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.primary,
                )
              }
            }
          }
        }
      }
    }
  }
}

@Composable
private fun AdhkarSwitchRow(
  icon: ImageVector,
  title: String,
  subtitle: String,
  checked: Boolean,
  onCheckedChange: (Boolean) -> Unit,
  testTag: String,
) {
  Surface(
    shape = RoundedCornerShape(14.dp),
    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 14.dp, vertical = 10.dp),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Row(
        modifier = Modifier
          .weight(1f)
          .padding(end = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Icon(
          imageVector = icon,
          contentDescription = null,
          tint = MaterialTheme.colorScheme.primary,
          modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.width(10.dp))
        Column {
          Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
          )
          Text(
            text = subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }
      Switch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        modifier = Modifier.testTag(testTag),
      )
    }
  }
}

@Composable
fun EditTargetCountDialog(
  item: AdhkarItem,
  currentTarget: Int,
  isCustomTarget: Boolean,
  onSaveTarget: (Int) -> Unit,
  onResetToDefault: () -> Unit,
  onDismiss: () -> Unit,
) {
  var valueText by remember(item.id, currentTarget) { mutableStateOf(currentTarget.toString()) }
  val parsed = valueText.trim().toIntOrNull()
  val isValid = parsed != null && parsed in 1..9999

  CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
    AlertDialog(
      onDismissRequest = onDismiss,
      title = {
        Text(
          text = "تعديل العدد المستهدف",
          style = MaterialTheme.typography.titleLarge,
          color = MaterialTheme.colorScheme.primary,
        )
      },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
          Text(
            text = "العدد الأصلي في المصدر: ${item.defaultTargetCount}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          OutlinedTextField(
            value = valueText,
            onValueChange = { input ->
              if (input.length <= 4 && input.all { it.isDigit() }) {
                valueText = input
              }
            },
            label = { Text("العدد المطلوب (١ - ٩٩٩٩)") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            isError = !isValid,
            modifier = Modifier
              .fillMaxWidth()
              .testTag("adhkar_edit_target_input"),
          )
          if (isCustomTarget) {
            OutlinedButton(
              onClick = {
                onResetToDefault()
                onDismiss()
              },
              modifier = Modifier
                .fillMaxWidth()
                .testTag("adhkar_reset_target_default_button"),
            ) {
              Text("استعادة العدد الأصلي (${item.defaultTargetCount})")
            }
          }
        }
      },
      confirmButton = {
        Button(
          onClick = {
            if (isValid && parsed != null) {
              onSaveTarget(parsed)
              onDismiss()
            }
          },
          enabled = isValid,
          modifier = Modifier.testTag("adhkar_edit_target_save"),
        ) {
          Text("حفظ")
        }
      },
      dismissButton = {
        TextButton(onClick = onDismiss) {
          Text("إلغاء")
        }
      },
    )
  }
}

@Composable
fun UserAdhkarCategoryDialog(
  initialTitle: String = "",
  isEditing: Boolean = false,
  onSave: (String) -> Unit,
  onDismiss: () -> Unit,
) {
  var title by remember(initialTitle) { mutableStateOf(initialTitle) }
  val isValid = title.trim().isNotEmpty()

  CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
    AlertDialog(
      onDismissRequest = onDismiss,
      title = {
        Text(
          text = if (isEditing) "تعديل اسم الباب" else "إضافة باب أذكار جديد",
          style = MaterialTheme.typography.titleLarge,
          color = MaterialTheme.colorScheme.primary,
        )
      },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text(
            text = "يحفظ على جهازك فقط ويظهر بوسم «من إضافتك»",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          OutlinedTextField(
            value = title,
            onValueChange = { title = it },
            label = { Text("اسم الباب") },
            singleLine = true,
            modifier = Modifier
              .fillMaxWidth()
              .testTag("user_adhkar_category_title_input"),
          )
        }
      },
      confirmButton = {
        Button(
          onClick = {
            if (isValid) {
              onSave(title.trim())
              onDismiss()
            }
          },
          enabled = isValid,
          modifier = Modifier.testTag("user_adhkar_category_save"),
        ) {
          Text("حفظ")
        }
      },
      dismissButton = {
        TextButton(onClick = onDismiss) {
          Text("إلغاء")
        }
      },
    )
  }
}

@Composable
fun UserAdhkarItemDialog(
  initialText: String = "",
  initialCount: Int = 1,
  initialNote: String = "",
  isEditing: Boolean = false,
  onSave: (textAr: String, targetCount: Int, noteAr: String?) -> Unit,
  onDismiss: () -> Unit,
) {
  var textAr by remember(initialText) { mutableStateOf(initialText) }
  var countText by remember(initialCount) { mutableStateOf(initialCount.coerceAtLeast(1).toString()) }
  var noteText by remember(initialNote) { mutableStateOf(initialNote) }

  val parsedCount = countText.trim().toIntOrNull()
  val isValid = textAr.trim().isNotEmpty() && parsedCount != null && parsedCount in 1..9999

  CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
    AlertDialog(
      onDismissRequest = onDismiss,
      title = {
        Text(
          text = if (isEditing) "تعديل الذكر" else "إضافة ذكر جديد",
          style = MaterialTheme.typography.titleLarge,
          color = MaterialTheme.colorScheme.primary,
        )
      },
      text = {
        Column(
          modifier = Modifier.verticalScroll(rememberScrollState()),
          verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          OutlinedTextField(
            value = textAr,
            onValueChange = { textAr = it },
            label = { Text("نص الذكر") },
            minLines = 3,
            maxLines = 6,
            modifier = Modifier
              .fillMaxWidth()
              .testTag("user_adhkar_item_text_input"),
          )
          OutlinedTextField(
            value = countText,
            onValueChange = { input ->
              if (input.length <= 4 && input.all { it.isDigit() }) {
                countText = input
              }
            },
            label = { Text("عدد التكرار المطلوب") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier
              .fillMaxWidth()
              .testTag("user_adhkar_item_count_input"),
          )
          OutlinedTextField(
            value = noteText,
            onValueChange = { noteText = it },
            label = { Text("ملاحظة أو فضل (اختياري)") },
            minLines = 2,
            maxLines = 4,
            modifier = Modifier
              .fillMaxWidth()
              .testTag("user_adhkar_item_note_input"),
          )
        }
      },
      confirmButton = {
        Button(
          onClick = {
            if (isValid && parsedCount != null) {
              onSave(textAr.trim(), parsedCount, noteText.trim().takeIf { it.isNotEmpty() })
              onDismiss()
            }
          },
          enabled = isValid,
          modifier = Modifier.testTag("user_adhkar_item_save"),
        ) {
          Text("حفظ")
        }
      },
      dismissButton = {
        TextButton(onClick = onDismiss) {
          Text("إلغاء")
        }
      },
    )
  }
}
