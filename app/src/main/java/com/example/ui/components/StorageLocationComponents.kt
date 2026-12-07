package com.example.ui.components

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.DriveFileMove
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.SdStorage
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.prefs.ReaderPreferences
import com.example.data.storage.SdVolumeInfo
import com.example.data.storage.StorageCategory
import com.example.data.storage.StorageHealthInfo
import com.example.data.storage.StoragePathSafety
import com.example.data.storage.StorageSettingsUiState
import com.example.data.storage.StorageTarget
import com.example.data.storage.StorageTargetKind
import com.example.data.storage.TransferStatus

/**
 * Reusable SAF tree folder picker that automatically checks for risky folder names
 * (Downloads / التنزيلات / cache / temp) and requires explicit user confirmation before applying.
 */
@Composable
fun rememberSafTreePickerLauncher(
  isRiskyUri: (Uri) -> Boolean,
  onConfirmedUri: (Uri) -> Unit,
): () -> Unit {
  var pendingRiskyUri by remember { mutableStateOf<Uri?>(null) }

  val launcher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.OpenDocumentTree(),
  ) { pickedUri ->
    if (pickedUri != null) {
      if (isRiskyUri(pickedUri)) {
        pendingRiskyUri = pickedUri
      } else {
        onConfirmedUri(pickedUri)
      }
    }
  }

  if (pendingRiskyUri != null) {
    val riskyUri = pendingRiskyUri!!
    AlertDialog(
      onDismissRequest = { pendingRiskyUri = null },
      icon = {
        Icon(
          imageVector = Icons.Filled.WarningAmber,
          contentDescription = null,
          tint = MaterialTheme.colorScheme.error,
        )
      },
      title = { Text("تنبيه حول المجلد المختار") },
      text = {
        Text(stringResource(R.string.storage_download_folder_warning))
      },
      confirmButton = {
        TextButton(
          onClick = {
            pendingRiskyUri = null
            onConfirmedUri(riskyUri)
          },
          modifier = Modifier.testTag("saf_risky_folder_confirm"),
        ) {
          Text("استخدم هذا المجلد")
        }
      },
      dismissButton = {
        TextButton(
          onClick = { pendingRiskyUri = null },
          modifier = Modifier.testTag("saf_risky_folder_cancel"),
        ) {
          Text("اختيار مجلد آخر")
        }
      },
    )
  }

  return remember(launcher) {
    { launcher.launch(null) }
  }
}

@Composable
fun StorageTargetPickerDialog(
  title: String,
  currentTarget: StorageTarget,
  globalTarget: StorageTarget,
  allowUseGlobalOption: Boolean,
  isUsingGlobal: Boolean,
  sdVolumes: List<SdVolumeInfo>,
  internalFreeBytes: Long,
  onSelectInternal: () -> Unit,
  onSelectUseGlobal: () -> Unit = {},
  onSelectSdVolume: (SdVolumeInfo) -> Unit,
  onLaunchSafPicker: () -> Unit,
  onDismiss: () -> Unit,
) {
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(title) },
    text = {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        if (allowUseGlobalOption) {
          StoragePickerOptionCard(
            icon = Icons.Filled.Storage,
            title = "استخدام الإعداد العام",
            subtitle = globalTarget.displayLabel,
            selected = isUsingGlobal,
            onClick = {
              onSelectUseGlobal()
              onDismiss()
            },
            testTag = "storage_option_use_global",
          )
        }

        val freeInternalText = if (internalFreeBytes >= 0L) {
          "المساحة المتاحة: ${StoragePathSafety.formatBytesArabic(internalFreeBytes)}"
        } else {
          "ذاكرة التطبيق الخاصة (سريعة ودائمة)"
        }
        StoragePickerOptionCard(
          icon = Icons.Filled.PhoneAndroid,
          title = stringResource(R.string.storage_internal_label),
          subtitle = freeInternalText,
          selected = !isUsingGlobal && currentTarget.kind == StorageTargetKind.INTERNAL,
          onClick = {
            onSelectInternal()
            onDismiss()
          },
          testTag = "storage_option_internal",
        )

        sdVolumes.forEachIndexed { idx, vol ->
          val freeText = if (vol.freeBytes >= 0L) {
            "المساحة المتاحة: ${StoragePathSafety.formatBytesArabic(vol.freeBytes)}"
          } else {
            "تخزين خاص بالتطبيق على بطاقة SD"
          }
          StoragePickerOptionCard(
            icon = Icons.Filled.SdStorage,
            title = vol.label,
            subtitle = if (vol.isWritable) freeText else "غير متاح للكتابة حالياً",
            selected = !isUsingGlobal &&
              currentTarget.kind == StorageTargetKind.SD_APP &&
              currentTarget.pathOrUri == vol.rootDirPath,
            enabled = vol.isWritable,
            onClick = {
              onSelectSdVolume(vol)
              onDismiss()
            },
            testTag = "storage_option_sd_$idx",
          )
        }

        val isSafSelected = !isUsingGlobal && currentTarget.kind == StorageTargetKind.SAF_TREE
        StoragePickerOptionCard(
          icon = Icons.Filled.CreateNewFolder,
          title = "اختيار مجلد (SD / USB / هارد)",
          subtitle = if (isSafSelected) {
            "المجلد الحالي: ${currentTarget.displayLabel}"
          } else {
            stringResource(R.string.storage_saf_label)
          },
          selected = isSafSelected,
          onClick = {
            onDismiss()
            onLaunchSafPicker()
          },
          testTag = "storage_option_saf_folder",
        )
      }
    },
    confirmButton = {
      TextButton(onClick = onDismiss) {
        Text("إغلاق")
      }
    },
  )
}

@Composable
private fun StoragePickerOptionCard(
  icon: androidx.compose.ui.graphics.vector.ImageVector,
  title: String,
  subtitle: String,
  selected: Boolean,
  enabled: Boolean = true,
  onClick: () -> Unit,
  testTag: String,
) {
  Surface(
    shape = RoundedCornerShape(12.dp),
    color = if (selected) {
      MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
    } else {
      MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
    },
    border = BorderStroke(
      width = if (selected) 1.5.dp else 1.dp,
      color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.3f),
    ),
    modifier = Modifier
      .fillMaxWidth()
      .clip(RoundedCornerShape(12.dp))
      .clickable(enabled = enabled, onClick = onClick)
      .testTag(testTag),
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 12.dp, vertical = 10.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Icon(
        imageVector = icon,
        contentDescription = null,
        tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.size(22.dp),
      )
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = title,
          style = MaterialTheme.typography.titleSmall,
          fontWeight = FontWeight.SemiBold,
          color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
          text = subtitle,
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
        )
      }
      if (selected) {
        Icon(
          imageVector = Icons.Filled.Check,
          contentDescription = "محدد",
          tint = MaterialTheme.colorScheme.primary,
          modifier = Modifier.size(18.dp),
        )
      }
    }
  }
}

/**
 * Compact bar placed inside every download screen/dialog showing:
 * "التحميل على: <target>" + free space + quick "تغيير" chooser + inline unavailable notice.
 */
@Composable
fun DownloadTargetChooserRow(
  category: StorageCategory,
  storageState: StorageSettingsUiState,
  selectedTargetOverride: StorageTarget?,
  onSelectTargetOverride: (StorageTarget?) -> Unit,
  onIsRiskySafUri: (Uri) -> Boolean,
  onRegisterSafUri: (Uri) -> StorageTarget,
  modifier: Modifier = Modifier,
) {
  var showPicker by remember { mutableStateOf(false) }
  val launchSaf = rememberSafTreePickerLauncher(
    isRiskyUri = onIsRiskySafUri,
    onConfirmedUri = { uri ->
      val target = onRegisterSafUri(uri)
      onSelectTargetOverride(target)
    },
  )

  val effectiveTarget = selectedTargetOverride ?: storageState.effectiveTarget(category)
  val categoryHealth = storageState.healthByCategory[category]
  val isAvailable = if (selectedTargetOverride != null) {
    if (selectedTargetOverride.kind == StorageTargetKind.INTERNAL) true
    else if (selectedTargetOverride.storageId == categoryHealth?.target?.storageId) categoryHealth.isAvailable
    else true
  } else {
    categoryHealth?.isAvailable ?: true
  }

  val freeBytes = when {
    selectedTargetOverride == null -> categoryHealth?.freeBytes ?: -1L
    selectedTargetOverride.kind == StorageTargetKind.INTERNAL -> storageState.globalHealth.takeIf {
      it.target.kind == StorageTargetKind.INTERNAL
    }?.freeBytes ?: -1L
    selectedTargetOverride.kind == StorageTargetKind.SD_APP -> storageState.sdVolumes.firstOrNull {
      it.rootDirPath == selectedTargetOverride.pathOrUri
    }?.freeBytes ?: -1L
    else -> -1L
  }

  Surface(
    shape = RoundedCornerShape(12.dp),
    color = if (isAvailable) {
      MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
    } else {
      MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.65f)
    },
    border = BorderStroke(
      width = 1.dp,
      color = if (isAvailable) {
        MaterialTheme.colorScheme.outline.copy(alpha = 0.28f)
      } else {
        MaterialTheme.colorScheme.error.copy(alpha = 0.45f)
      },
    ),
    modifier = modifier
      .fillMaxWidth()
      .testTag("download_target_chooser_${category.key}"),
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 12.dp, vertical = 8.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.weight(1f),
      ) {
        Icon(
          imageVector = if (isAvailable) Icons.Filled.FolderOpen else Icons.Filled.WarningAmber,
          contentDescription = null,
          tint = if (isAvailable) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
          modifier = Modifier.size(18.dp),
        )
        Column {
          Text(
            text = "التحميل على: ${effectiveTarget.displayLabel}",
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = if (isAvailable) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onErrorContainer,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          val subText = when {
            !isAvailable -> stringResource(R.string.storage_unavailable_status)
            freeBytes >= 0L -> "المتاح: ${StoragePathSafety.formatBytesArabic(freeBytes)}"
            else -> "متصل"
          }
          Text(
            text = subText,
            style = MaterialTheme.typography.labelSmall,
            color = if (isAvailable) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }

      TextButton(
        onClick = { showPicker = true },
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
        modifier = Modifier
          .minimumInteractiveComponentSize()
          .testTag("download_target_change_${category.key}"),
      ) {
        Text(if (isAvailable) "تغيير" else "أعد الاختيار")
      }
    }
  }

  if (showPicker) {
    StorageTargetPickerDialog(
      title = "مكان التحميل (${category.titleAr})",
      currentTarget = effectiveTarget,
      globalTarget = storageState.globalTarget,
      allowUseGlobalOption = selectedTargetOverride != null,
      isUsingGlobal = selectedTargetOverride == null,
      sdVolumes = storageState.sdVolumes,
      internalFreeBytes = storageState.globalHealth.takeIf {
        it.target.kind == StorageTargetKind.INTERNAL
      }?.freeBytes ?: -1L,
      onSelectInternal = { onSelectTargetOverride(StorageTarget.INTERNAL_DEFAULT) },
      onSelectUseGlobal = { onSelectTargetOverride(null) },
      onSelectSdVolume = { vol -> onSelectTargetOverride(vol.toTarget()) },
      onLaunchSafPicker = launchSaf,
      onDismiss = { showPicker = false },
    )
  }
}

@Composable
fun UnavailableStorageNoticeBanner(
  message: String = stringResource(R.string.storage_unavailable_status),
  onReselectFolder: () -> Unit,
  onRetryDownload: (() -> Unit)? = null,
  modifier: Modifier = Modifier,
) {
  Surface(
    shape = RoundedCornerShape(12.dp),
    color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.78f),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.45f)),
    modifier = modifier
      .fillMaxWidth()
      .testTag("unavailable_storage_notice_banner"),
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(12.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Icon(
          imageVector = Icons.Filled.WarningAmber,
          contentDescription = null,
          tint = MaterialTheme.colorScheme.error,
          modifier = Modifier.size(20.dp),
        )
        Text(
          text = message,
          style = MaterialTheme.typography.bodySmall,
          fontWeight = FontWeight.Medium,
          color = MaterialTheme.colorScheme.onErrorContainer,
          modifier = Modifier.weight(1f),
        )
      }
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        FilledTonalButton(
          onClick = onReselectFolder,
          modifier = Modifier
            .weight(1f)
            .minimumInteractiveComponentSize()
            .testTag("unavailable_storage_reselect_button"),
        ) {
          Text("أعد الاختيار")
        }
        if (onRetryDownload != null) {
          OutlinedButton(
            onClick = onRetryDownload,
            modifier = Modifier
              .weight(1f)
              .minimumInteractiveComponentSize()
              .testTag("unavailable_storage_retry_button"),
          ) {
            Text("أعد التحميل")
          }
        }
      }
    }
  }
}

/**
 * Full "مكان التحميل" section inside Settings screen:
 * - Global target + health/free space + "تغيير"
 * - Per-category overrides (PDF Mushafs, Reciters, Tafsir)
 * - Optional OFF-by-default switch for external text mushafs with slower-reading warning
 * - Internal-only note for Adhan/Muezzin/Iqama/Updates
 * - "نقل المحتوى الموجود" migration with progress, cancel, and post-verify delete confirmation
 */
@Composable
fun StorageLocationSettingsSection(
  storageState: StorageSettingsUiState,
  onSetGlobalTarget: (StorageTarget) -> Unit,
  onSetCategoryTarget: (StorageCategory, StorageTarget?) -> Unit,
  onSetAllowExternalForTextMushafs: (Boolean) -> Unit,
  onIsRiskySafUri: (Uri) -> Boolean,
  onRegisterSafTreeAndSelect: (Uri, StorageCategory?) -> Unit,
  onRegisterSafTreeForMigration: (Uri) -> StorageTarget,
  onStartMigrateExistingContent: (StorageTarget) -> Unit,
  onCancelStorageMigration: () -> Unit,
  onConfirmDeleteMigratedSources: () -> Unit,
  onKeepMigratedSources: () -> Unit,
  onDismissStorageMigrationStatus: () -> Unit,
  hotCacheMaxBytes: Long = ReaderPreferences.HOT_CACHE_1_GB,
  hotCacheUsageBytes: Long = 0L,
  onSetHotCacheMaxBytes: (Long) -> Unit = {},
  onClearLocalHotCache: () -> Unit = {},
) {
  var pickerTargetScope by remember { mutableStateOf<StorageCategory?>(null) }
  var showGlobalPicker by remember { mutableStateOf(false) }
  var showMigrationDestPicker by remember { mutableStateOf(false) }
  var showCategoryOverrides by remember { mutableStateOf(false) }
  var showClearHotCacheConfirm by remember { mutableStateOf(false) }

  // Active SAF launcher for either global, category override, or migration destination
  var safPickerPurpose by remember { mutableStateOf<String>("global") }
  val launchSafPicker = rememberSafTreePickerLauncher(
    isRiskyUri = onIsRiskySafUri,
    onConfirmedUri = { uri ->
      when (safPickerPurpose) {
        "global" -> onRegisterSafTreeAndSelect(uri, null)
        "migration" -> {
          val dest = onRegisterSafTreeForMigration(uri)
          onStartMigrateExistingContent(dest)
        }
        else -> {
          val cat = StorageCategory.fromKey(safPickerPurpose)
          onRegisterSafTreeAndSelect(uri, cat)
        }
      }
    },
  )

  val globalHealth: StorageHealthInfo = storageState.globalHealth
  val migration = storageState.migration

  Column(
    modifier = Modifier
      .fillMaxWidth()
      .testTag("settings_storage_location_section"),
    verticalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))

    Text(
      text = stringResource(R.string.storage_location_title),
      style = MaterialTheme.typography.titleMedium,
      color = MaterialTheme.colorScheme.primary,
      fontWeight = FontWeight.Bold,
    )

    // Global storage card
    Surface(
      shape = RoundedCornerShape(14.dp),
      color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
      border = if (!globalHealth.isAvailable) {
        BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f))
      } else null,
      modifier = Modifier.fillMaxWidth(),
    ) {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Icon(
              imageVector = when (storageState.globalTarget.kind) {
                StorageTargetKind.INTERNAL -> Icons.Filled.PhoneAndroid
                StorageTargetKind.SD_APP -> Icons.Filled.SdStorage
                StorageTargetKind.SAF_TREE -> Icons.Filled.FolderOpen
              },
              contentDescription = null,
              tint = if (globalHealth.isAvailable) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
              modifier = Modifier.size(22.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = storageState.globalTarget.displayLabel,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
              )
              val freeText = if (globalHealth.freeBytes >= 0L) {
                " • المتاح: ${StoragePathSafety.formatBytesArabic(globalHealth.freeBytes)}"
              } else ""
              Text(
                text = "${globalHealth.statusMessage}$freeText",
                style = MaterialTheme.typography.bodySmall,
                color = if (globalHealth.isAvailable) {
                  MaterialTheme.colorScheme.onSurfaceVariant
                } else {
                  MaterialTheme.colorScheme.error
                },
              )
            }
          }

          FilledTonalButton(
            onClick = { showGlobalPicker = true },
            modifier = Modifier
              .minimumInteractiveComponentSize()
              .testTag("settings_storage_global_change_button"),
          ) {
            Text(if (globalHealth.isAvailable) "تغيير" else "أعد الاختيار")
          }
        }

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          OutlinedButton(
            onClick = { showCategoryOverrides = !showCategoryOverrides },
            modifier = Modifier
              .weight(1f)
              .minimumInteractiveComponentSize()
              .testTag("settings_storage_toggle_categories_button"),
          ) {
            Text(
              text = if (showCategoryOverrides) "إخفاء تخصيص الفئات" else "تخصيص حسب الفئة",
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }

          OutlinedButton(
            onClick = { showMigrationDestPicker = true },
            enabled = !migration.isRunning,
            modifier = Modifier
              .weight(1f)
              .minimumInteractiveComponentSize()
              .testTag("settings_storage_migrate_button"),
          ) {
            Icon(Icons.Filled.DriveFileMove, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
            Text("نقل المحتوى الموجود", maxLines = 1, overflow = TextOverflow.Ellipsis)
          }
        }
      }
    }

    if (showCategoryOverrides) {
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        StorageCategory.entries.forEach { cat ->
          val overrideTarget = storageState.categoryOverrides[cat]
          val effective = storageState.effectiveTarget(cat)
          val health = storageState.healthByCategory[cat]
          val isAvail = health?.isAvailable ?: true

          Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Column(modifier = Modifier.weight(1f)) {
                Text(
                  text = cat.titleAr,
                  style = MaterialTheme.typography.titleSmall,
                  fontWeight = FontWeight.SemiBold,
                )
                val desc = if (overrideTarget == null) {
                  "الإعداد العام (${effective.displayLabel})"
                } else {
                  overrideTarget.displayLabel
                }
                Text(
                  text = if (isAvail) desc else "$desc • غير متاح",
                  style = MaterialTheme.typography.bodySmall,
                  color = if (isAvail) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
                )
                if (cat == StorageCategory.PDF_MUSHAFS) {
                  Text(
                    text = "ينطبق على مصاحف القراءات والروايات. مصحف المدينة والتجويد في الداخلية افتراضياً.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
                  )
                }
              }
              TextButton(
                onClick = { pickerTargetScope = cat },
                modifier = Modifier
                  .minimumInteractiveComponentSize()
                  .testTag("settings_storage_category_${cat.key}_change"),
              ) {
                Text(if (isAvail) "تغيير" else "أعد الاختيار")
              }
            }
          }
        }
      }
    }

    // Optional OFF-by-default switch for text mushafs (Condition 1)
    Surface(
      shape = RoundedCornerShape(12.dp),
      color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
      modifier = Modifier
        .fillMaxWidth()
        .clip(RoundedCornerShape(12.dp))
        .clickable { onSetAllowExternalForTextMushafs(!storageState.allowExternalForTextMushafs) },
    ) {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = "السماح بالمكان الخارجي لمصحف المدينة والتجويد",
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
          )
          Text(
            text = "مُعطّل افتراضياً — تحذير: القراءة من بطاقات SD البطيئة قد تكون أبطأ من الذاكرة الداخلية.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        Spacer(Modifier.width(8.dp))
        Switch(
          checked = storageState.allowExternalForTextMushafs,
          onCheckedChange = onSetAllowExternalForTextMushafs,
          modifier = Modifier.testTag("settings_storage_allow_external_text_switch"),
        )
      }
    }

    // Fast Local Hot Cache ("النسخة المحلية السريعة") settings card
    val pendingBackgroundCount = remember(storageState.itemLocations) {
      storageState.itemLocations.values.count {
        !it.stagingPath.isNullOrBlank() &&
          (it.transferStatus == TransferStatus.STAGED || it.transferStatus == TransferStatus.TRANSFERRING)
      }
    }
    Surface(
      shape = RoundedCornerShape(12.dp),
      color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
      modifier = Modifier
        .fillMaxWidth()
        .testTag("settings_hot_cache_section"),
    ) {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = "حجم النسخة المحلية السريعة",
              style = MaterialTheme.typography.titleSmall,
              fontWeight = FontWeight.SemiBold,
              color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
              text = "تُحفظ نسخ مؤقتة للفتح والتشغيل الفوري عند استخدام بطاقة SD أو مجلد خارجي • المستخدم: ${StoragePathSafety.formatBytesArabic(hotCacheUsageBytes)}",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }

        if (pendingBackgroundCount > 0) {
          Text(
            text = "جاري نقل $pendingBackgroundCount ملف في الخلفية إلى موقع التخزين المختار — متاح للاستخدام الآن",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary,
          )
        }

        val hotCacheOptions = remember {
          listOf(
            Triple(ReaderPreferences.HOT_CACHE_512_MB, "512 م.ب", "hot_cache_size_512mb"),
            Triple(ReaderPreferences.HOT_CACHE_1_GB, "1 ج.ب", "hot_cache_size_1gb"),
            Triple(ReaderPreferences.HOT_CACHE_2_GB, "2 ج.ب", "hot_cache_size_2gb"),
            Triple(ReaderPreferences.HOT_CACHE_4_GB, "4 ج.ب", "hot_cache_size_4gb"),
          )
        }
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          hotCacheOptions.forEach { (bytesVal, label, tag) ->
            val selected = hotCacheMaxBytes == bytesVal
            Surface(
              shape = RoundedCornerShape(10.dp),
              color = if (selected) {
                MaterialTheme.colorScheme.primaryContainer
              } else {
                MaterialTheme.colorScheme.surface
              },
              border = BorderStroke(
                width = if (selected) 1.5.dp else 1.dp,
                color = if (selected) {
                  MaterialTheme.colorScheme.primary
                } else {
                  MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
                },
              ),
              modifier = Modifier
                .weight(1f)
                .clip(RoundedCornerShape(10.dp))
                .clickable { onSetHotCacheMaxBytes(bytesVal) }
                .testTag(tag),
            ) {
              Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(vertical = 8.dp, horizontal = 4.dp),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
              )
            }
          }
        }

        OutlinedButton(
          onClick = { showClearHotCacheConfirm = true },
          enabled = hotCacheUsageBytes > 0L,
          modifier = Modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .testTag("hot_cache_clear_button"),
        ) {
          Text("مسح النسخ المحلية")
        }
      }
    }

    // Internal-only disclaimer for Adhan/Muezzin/Iqama/Updates (Condition 3)
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 4.dp),
      verticalAlignment = Alignment.Top,
      horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      Icon(
        imageVector = Icons.Filled.Info,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.primary,
        modifier = Modifier
          .padding(top = 2.dp)
          .size(16.dp),
      )
      Text(
        text = stringResource(R.string.storage_adhan_internal_note),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }

    // Active migration progress / status banner
    if (migration.isRunning) {
      Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
        modifier = Modifier
          .fillMaxWidth()
          .testTag("storage_migration_progress_card"),
      ) {
        Column(
          modifier = Modifier
            .fillMaxWidth()
            .padding(12.dp),
          verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text(
              text = "جاري نقل: ${migration.currentItemLabel}",
              style = MaterialTheme.typography.titleSmall,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
              modifier = Modifier.weight(1f),
            )
            Text(
              text = "${migration.completedItems}/${migration.totalItems} (${migration.percent}%)",
              style = MaterialTheme.typography.labelMedium,
              color = MaterialTheme.colorScheme.primary,
            )
          }
          LinearProgressIndicator(
            progress = { (migration.percent / 100f).coerceIn(0f, 1f) },
            modifier = Modifier
              .fillMaxWidth()
              .height(6.dp)
              .clip(RoundedCornerShape(999.dp)),
          )
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text(
              text = "${StoragePathSafety.formatBytesArabic(migration.copiedBytes)} / ${StoragePathSafety.formatBytesArabic(migration.totalBytes)}",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedButton(
              onClick = onCancelStorageMigration,
              modifier = Modifier
                .minimumInteractiveComponentSize()
                .testTag("storage_migration_cancel_button"),
            ) {
              Text("إلغاء")
            }
          }
        }
      }
    } else if (migration.errorMessage != null || migration.completionMessage != null) {
      val isError = migration.errorMessage != null
      Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (isError) {
          MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.65f)
        } else {
          MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
        },
        modifier = Modifier.fillMaxWidth(),
      ) {
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Text(
            text = migration.errorMessage ?: migration.completionMessage.orEmpty(),
            style = MaterialTheme.typography.bodySmall,
            color = if (isError) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onPrimaryContainer,
            modifier = Modifier.weight(1f),
          )
          TextButton(onClick = onDismissStorageMigrationStatus) {
            Text("حسناً")
          }
        }
      }
    }
  }

  if (showGlobalPicker) {
    StorageTargetPickerDialog(
      title = "اختيار مكان التحميل العام",
      currentTarget = storageState.globalTarget,
      globalTarget = storageState.globalTarget,
      allowUseGlobalOption = false,
      isUsingGlobal = false,
      sdVolumes = storageState.sdVolumes,
      internalFreeBytes = globalHealth.takeIf { it.target.kind == StorageTargetKind.INTERNAL }?.freeBytes ?: -1L,
      onSelectInternal = { onSetGlobalTarget(StorageTarget.INTERNAL_DEFAULT) },
      onSelectSdVolume = { vol -> onSetGlobalTarget(vol.toTarget()) },
      onLaunchSafPicker = {
        safPickerPurpose = "global"
        launchSafPicker()
      },
      onDismiss = { showGlobalPicker = false },
    )
  }

  pickerTargetScope?.let { cat ->
    val catOverride = storageState.categoryOverrides[cat]
    StorageTargetPickerDialog(
      title = "مكان التحميل — ${cat.titleAr}",
      currentTarget = storageState.effectiveTarget(cat),
      globalTarget = storageState.globalTarget,
      allowUseGlobalOption = true,
      isUsingGlobal = catOverride == null,
      sdVolumes = storageState.sdVolumes,
      internalFreeBytes = globalHealth.takeIf { it.target.kind == StorageTargetKind.INTERNAL }?.freeBytes ?: -1L,
      onSelectInternal = { onSetCategoryTarget(cat, StorageTarget.INTERNAL_DEFAULT) },
      onSelectUseGlobal = { onSetCategoryTarget(cat, null) },
      onSelectSdVolume = { vol -> onSetCategoryTarget(cat, vol.toTarget()) },
      onLaunchSafPicker = {
        safPickerPurpose = cat.key
        launchSafPicker()
      },
      onDismiss = { pickerTargetScope = null },
    )
  }

  if (showMigrationDestPicker) {
    StorageTargetPickerDialog(
      title = "نقل المحتوى الموجود إلى:",
      currentTarget = storageState.globalTarget,
      globalTarget = storageState.globalTarget,
      allowUseGlobalOption = false,
      isUsingGlobal = false,
      sdVolumes = storageState.sdVolumes,
      internalFreeBytes = globalHealth.takeIf { it.target.kind == StorageTargetKind.INTERNAL }?.freeBytes ?: -1L,
      onSelectInternal = { onStartMigrateExistingContent(StorageTarget.INTERNAL_DEFAULT) },
      onSelectSdVolume = { vol -> onStartMigrateExistingContent(vol.toTarget()) },
      onLaunchSafPicker = {
        safPickerPurpose = "migration"
        launchSafPicker()
      },
      onDismiss = { showMigrationDestPicker = false },
    )
  }

  // Condition 4: Explicit user confirmation before deleting any source files
  if (!migration.isRunning && migration.pendingDeleteItems.isNotEmpty()) {
    AlertDialog(
      onDismissRequest = { /* Require explicit user choice */ },
      title = { Text("تم النسخ والتحقق بنجاح") },
      text = {
        Text(
          "تم نسخ ${migration.pendingDeleteItems.size} ملف والتحقق من سلامتها في الموقع الجديد. هل تريد حذف النسخ القديمة من الموقع السابق لتوفير المساحة، أم الإبقاء عليها؟",
        )
      },
      confirmButton = {
        Button(
          onClick = onConfirmDeleteMigratedSources,
          colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
          modifier = Modifier.testTag("migration_confirm_delete_sources_button"),
        ) {
          Text("حذف النسخ القديمة")
        }
      },
      dismissButton = {
        OutlinedButton(
          onClick = onKeepMigratedSources,
          modifier = Modifier.testTag("migration_keep_sources_button"),
        ) {
          Text("الإبقاء عليها")
        }
      },
    )
  }

  if (showClearHotCacheConfirm) {
    AlertDialog(
      onDismissRequest = { showClearHotCacheConfirm = false },
      title = { Text("مسح النسخ المحلية السريعة") },
      text = {
        Text(
          "سيتم مسح النسخ المؤقتة السريعة فقط لتحرير مساحة من الذاكرة الداخلية. لن تُحذف مصاحفك أو تلاواتك المحملة الأصلية.",
        )
      },
      confirmButton = {
        Button(
          onClick = {
            showClearHotCacheConfirm = false
            onClearLocalHotCache()
          },
          modifier = Modifier.testTag("hot_cache_clear_confirm_button"),
        ) {
          Text("مسح النسخ المحلية")
        }
      },
      dismissButton = {
        TextButton(onClick = { showClearHotCacheConfirm = false }) {
          Text("إلغاء")
        }
      },
    )
  }
}
