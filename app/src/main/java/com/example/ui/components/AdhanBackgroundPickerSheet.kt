package com.example.ui.components

import android.graphics.BitmapFactory
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Mosque
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.work.WorkManager
import com.example.data.downloads.AdhanAssetDownloadStore
import com.example.data.downloads.AdhanAssetDownloadWorker
import com.example.data.downloads.AdhanAssetKind
import com.example.data.downloads.DownloadNotificationHelper
import com.example.data.downloads.UnifiedDownloadKind
import com.example.data.downloads.UnifiedDownloadPayloadCodec
import com.example.data.downloads.UnifiedDownloadQueueStore
import com.example.data.downloads.UnifiedDownloadStatus
import com.example.data.prayer.AdhanBackgroundRepository
import com.example.data.prayer.OnlineAdhanBackgroundOption
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdhanBackgroundPickerSheet(
  currentPath: String?,
  currentLabel: String?,
  onSelectBackground: (path: String?, label: String?) -> Unit,
  onDismiss: () -> Unit,
  onOpenDownloadsManager: (() -> Unit)? = null,
) {
  BackHandler(onBack = onDismiss)
  val context = LocalContext.current
  val appCtx = remember(context) { context.applicationContext }
  val scope = rememberCoroutineScope()
  val repo = remember(appCtx) { AdhanBackgroundRepository(appCtx) }
  val assetStore = remember(appCtx) { AdhanAssetDownloadStore.getInstance(appCtx) }
  val assetTasks by assetStore.tasksState.collectAsStateWithLifecycle()
  val unifiedStore = remember(appCtx) { UnifiedDownloadQueueStore.getInstance(appCtx) }
  val unifiedItems by unifiedStore.itemsState.collectAsStateWithLifecycle()
  val unifiedBgById = remember(unifiedItems) {
    unifiedItems
      .filter { it.kind == UnifiedDownloadKind.ADHAN_BACKGROUND }
      .associateBy { it.id.removePrefix("${UnifiedDownloadKind.ADHAN_BACKGROUND.key}:") }
  }
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

  var onlineOptions by remember { mutableStateOf<List<OnlineAdhanBackgroundOption>>(emptyList()) }
  var isLoadingOnline by remember { mutableStateOf(true) }
  var statusError by remember { mutableStateOf<String?>(null) }
  var isSelectionMode by rememberSaveable { mutableStateOf(false) }
  val selectedOptionIds = remember { mutableStateMapOf<String, Boolean>() }
  val coordinator = rememberUnifiedBatchCoordinator {
    isSelectionMode = false
    selectedOptionIds.clear()
  }

  fun loadOnline() {
    isLoadingOnline = true
    statusError = null
    scope.launch {
      val res = repo.fetchOnlineMosqueBackgrounds()
      isLoadingOnline = false
      res.onSuccess { onlineOptions = it }
        .onFailure { statusError = it.message ?: "تعذر تحميل قائمة الخلفيات" }
    }
  }

  LaunchedEffect(Unit) {
    loadOnline()
  }

  LaunchedEffect(assetStore) {
    assetStore.completedEvents.collect { ev ->
      if (ev.task.kind == AdhanAssetKind.ADHAN_BACKGROUND) {
        val label = ev.task.displayName
        onSelectBackground(ev.localPath, label)
        onDismiss()
      }
    }
  }

  // Zero-permission Android Photo Picker (compliant with Google Play policy)
  val photoPickerLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.PickVisualMedia(),
  ) { uri ->
    if (uri != null) {
      scope.launch {
        val saved = withContext(Dispatchers.IO) { repo.savePickedImage(uri) }
        saved.onSuccess { (path, label) ->
          onSelectBackground(path, label)
          onDismiss()
        }.onFailure { err ->
          statusError = err.message ?: "تعذر حفظ الصورة المختارة"
        }
      }
    }
  }

  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = sheetState,
    containerColor = MaterialTheme.colorScheme.surface,
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 16.dp)
        .padding(bottom = 24.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = "خلفية شاشة الأذان",
            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.primary,
          )
          Text(
            text = "الخلفية الحالية: ${currentLabel?.takeIf { it.isNotBlank() } ?: "خلفية قبسات الافتراضية"}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
          if (onOpenDownloadsManager != null) {
            TextButton(
              onClick = onOpenDownloadsManager,
              modifier = Modifier
                .minimumInteractiveComponentSize()
                .testTag("adhan_bg_open_downloads_button"),
            ) {
              Icon(Icons.Filled.CloudDownload, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(Modifier.width(4.dp))
              Text("التحميلات")
            }
          }
          IconButton(onClick = onDismiss, modifier = Modifier.size(48.dp)) {
            Icon(Icons.Filled.Close, contentDescription = "إغلاق")
          }
        }
      }

      DownloadEnqueuedBanner(
        message = coordinator.enqueuedBannerMessage,
        onOpenDownloadsManager = onOpenDownloadsManager?.let { openFn ->
          {
            onDismiss()
            openFn()
          }
        },
        onDismiss = { coordinator.enqueuedBannerMessage = null },
      )

      // Preview of currently selected local image if any
      val currentBitmap = remember(currentPath) {
        currentPath?.takeIf { it.isNotBlank() }?.let { p ->
          val f = File(p)
          if (f.exists()) runCatching { BitmapFactory.decodeFile(p)?.asImageBitmap() }.getOrNull() else null
        }
      }
      if (currentBitmap != null) {
        Box(
          modifier = Modifier
            .fillMaxWidth()
            .height(110.dp)
            .clip(RoundedCornerShape(14.dp)),
        ) {
          Image(
            bitmap = currentBitmap,
            contentDescription = "معاينة الخلفية الحالية",
            contentScale = ContentScale.Crop,
            modifier = Modifier.matchParentSize(),
          )
          Box(
            modifier = Modifier
              .matchParentSize()
              .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.25f)),
          )
        }
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Button(
          onClick = {
            photoPickerLauncher.launch(
              PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
            )
          },
          shape = RoundedCornerShape(12.dp),
          modifier = Modifier
            .weight(1f)
            .heightIn(min = 48.dp)
            .testTag("adhan_bg_pick_gallery_button"),
        ) {
          Icon(Icons.Filled.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(Modifier.width(6.dp))
          Text("من المعرض", maxLines = 1)
        }

        OutlinedButton(
          onClick = {
            onSelectBackground(null, null)
            onDismiss()
          },
          shape = RoundedCornerShape(12.dp),
          modifier = Modifier
            .weight(1f)
            .heightIn(min = 48.dp)
            .testTag("adhan_bg_reset_default_button"),
        ) {
          Icon(Icons.Filled.Image, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(Modifier.width(6.dp))
          Text("الافتراضية", maxLines = 1)
        }
      }

      if (!statusError.isNullOrBlank()) {
        Surface(
          shape = RoundedCornerShape(10.dp),
          color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.7f),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Row(
            modifier = Modifier.padding(10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text(
              text = statusError.orEmpty(),
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onErrorContainer,
              modifier = Modifier.weight(1f),
            )
            IconButton(onClick = { loadOnline() }, modifier = Modifier.size(48.dp)) {
              Icon(Icons.Filled.Refresh, contentDescription = "إعادة المحاولة")
            }
          }
        }
      }

      val selectableOptions = remember(onlineOptions, unifiedBgById, assetTasks) {
        onlineOptions.filter { option ->
          val f = File(appCtx.filesDir, "adhan_bg/online_${option.id}.jpg")
          val cached = f.exists() && f.length() >= 1024L
          val task = assetTasks["bg_${option.id}"]
          val uStatus = unifiedBgById[option.id]?.status
          !cached && task == null && (uStatus == null || uStatus == UnifiedDownloadStatus.FAILED)
        }
      }
      val selectedOptions = remember(selectableOptions, selectedOptionIds.toMap()) {
        selectableOptions.filter { selectedOptionIds[it.id] == true }
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = "خلفيات مساجد إسلامية (تنزيل في الخلفية للاستخدام دون اتصال)",
          style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
          color = MaterialTheme.colorScheme.primary,
          modifier = Modifier.weight(1f),
        )
        if (selectableOptions.isNotEmpty() || isSelectionMode) {
          TextButton(
            onClick = {
              if (isSelectionMode) {
                isSelectionMode = false
                selectedOptionIds.clear()
              } else {
                isSelectionMode = true
              }
            },
            modifier = Modifier
              .minimumInteractiveComponentSize()
              .testTag("adhan_bg_multi_select_toggle"),
          ) {
            Icon(
              imageVector = if (isSelectionMode) Icons.Filled.Close else Icons.Filled.SelectAll,
              contentDescription = null,
              modifier = Modifier.size(16.dp),
            )
            Spacer(Modifier.width(4.dp))
            Text(if (isSelectionMode) "إلغاء التحديد" else "تحديد متعدد")
          }
        }
      }
      Text(
        text = "تستمر التحميلات في الخلفية مع إشعار مستمر، إلا إذا تم اختيار «إيقاف إجباري» من إعدادات النظام.",
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )

      if (isLoadingOnline) {
        Box(
          modifier = Modifier
            .fillMaxWidth()
            .height(140.dp),
          contentAlignment = Alignment.Center,
        ) {
          CircularProgressIndicator(modifier = Modifier.size(32.dp))
        }
      } else {
        LazyColumn(
          modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = 260.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          items(onlineOptions, key = { it.id }) { option ->
            val taskKey = "bg_${option.id}"
            val task = assetTasks[taskKey]
            val unifiedItem = unifiedBgById[option.id]
            val uStatus = unifiedItem?.status
            val localCached = remember(option.id, task, uStatus) {
              val f = File(appCtx.filesDir, "adhan_bg/online_${option.id}.jpg")
              f.exists() && f.length() >= 1024L
            }
            val isSelectable = !localCached && task == null && (uStatus == null || uStatus == UnifiedDownloadStatus.FAILED)
            val isChecked = selectedOptionIds[option.id] == true
            val isSelected = currentLabel == option.titleAr
            Surface(
              shape = RoundedCornerShape(12.dp),
              color = if (isSelectionMode && isChecked) {
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f)
              } else if (isSelected) {
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
              } else {
                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
              },
              border = BorderStroke(
                width = if (isSelected || (isSelectionMode && isChecked)) 1.5.dp else 1.dp,
                color = if (isSelected || (isSelectionMode && isChecked)) {
                  MaterialTheme.colorScheme.primary
                } else {
                  MaterialTheme.colorScheme.outline.copy(alpha = 0.2f)
                },
              ),
              modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .clickable(
                  enabled = if (isSelectionMode) {
                    isSelectable
                  } else {
                    task == null || task.paused || task.errorMessage != null
                  },
                ) {
                  if (isSelectionMode) {
                    if (isSelectable) selectedOptionIds[option.id] = !isChecked
                  } else {
                    statusError = null
                    val cachedFile = File(appCtx.filesDir, "adhan_bg/online_${option.id}.jpg")
                    if (cachedFile.exists() && cachedFile.length() >= 1024L) {
                      onSelectBackground(cachedFile.absolutePath, option.titleAr)
                      onDismiss()
                    } else {
                      assetStore.enqueueBackground(option, autoApply = true)
                      AdhanAssetDownloadWorker.enqueue(appCtx)
                    }
                  }
                },
            ) {
              Column(
                modifier = Modifier
                  .fillMaxWidth()
                  .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
              ) {
                Row(
                  modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 44.dp),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                  Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f),
                  ) {
                    if (isSelectionMode) {
                      Checkbox(
                        checked = isChecked,
                        onCheckedChange = { if (isSelectable) selectedOptionIds[option.id] = !isChecked },
                        enabled = isSelectable,
                        modifier = Modifier
                          .minimumInteractiveComponentSize()
                          .testTag("adhan_bg_checkbox_${option.id}"),
                      )
                      Spacer(Modifier.width(4.dp))
                    }
                    Icon(
                      imageVector = Icons.Filled.Mosque,
                      contentDescription = null,
                      tint = MaterialTheme.colorScheme.primary,
                      modifier = Modifier.size(22.dp),
                    )
                    Spacer(Modifier.width(10.dp))
                    Column {
                      Text(
                        text = option.titleAr,
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface,
                      )
                      Text(
                        text = when {
                          task?.errorMessage != null -> task.errorMessage
                          task?.paused == true -> "متوقف مؤقتاً (${task.progressPercent}%)"
                          task?.waitingForNetwork == true -> "في انتظار الاتصال (${task.progressPercent}%)"
                          task != null -> "جاري التنزيل (${task.progressPercent}%)"
                          uStatus != null && !uStatus.isTerminal -> "${uStatus.labelAr} (${unifiedItem.progressPercent}%)"
                          uStatus == UnifiedDownloadStatus.FAILED -> "فشل: ${unifiedItem.failureReason.ifBlank { "تعذر التنزيل" }}"
                          localCached -> "محفوظ محلياً • ${option.attribution}"
                          else -> option.attribution
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = if (task?.errorMessage != null || uStatus == UnifiedDownloadStatus.FAILED) {
                          MaterialTheme.colorScheme.error
                        } else {
                          MaterialTheme.colorScheme.onSurfaceVariant
                        },
                      )
                    }
                  }
                  when {
                    (task != null && task.isRunnable) || uStatus == UnifiedDownloadStatus.DOWNLOADING ->
                      CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
                    isSelected -> Icon(
                      imageVector = Icons.Filled.CheckCircle,
                      contentDescription = "محددة",
                      tint = MaterialTheme.colorScheme.primary,
                    )
                    else -> Icon(
                      imageVector = Icons.Filled.Download,
                      contentDescription = "تنزيل وتطبيق",
                      tint = MaterialTheme.colorScheme.primary,
                    )
                  }
                }
                if (task != null) {
                  if (task.totalBytes > 0L) {
                    LinearProgressIndicator(
                      progress = { (task.progressPercent / 100f).coerceIn(0f, 1f) },
                      modifier = Modifier.fillMaxWidth(),
                    )
                  } else if (task.isRunnable) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                  }
                  Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                  ) {
                    if (task.paused || task.errorMessage != null) {
                      TextButton(
                        onClick = {
                          assetStore.resume(task.id)
                          AdhanAssetDownloadWorker.enqueue(appCtx)
                        },
                      ) {
                        Text("استئناف")
                      }
                    } else {
                      TextButton(
                        onClick = {
                          val pausedTask = assetStore.pause(task.id)
                          if (!assetStore.hasRunnableTasks()) {
                            runCatching {
                              WorkManager.getInstance(appCtx).cancelUniqueWork(AdhanAssetDownloadWorker.UNIQUE_WORK_NAME)
                            }
                            if (pausedTask != null) {
                              DownloadNotificationHelper.notifyAdhanAssetUpdate(
                                context = appCtx,
                                itemId = pausedTask.id,
                                title = pausedTask.displayName,
                                progressPercent = pausedTask.progressPercent,
                                downloadedBytes = pausedTask.downloadedBytes,
                                totalBytes = pausedTask.totalBytes,
                                waitingForNetwork = false,
                                paused = true,
                              )
                            }
                          }
                        },
                      ) {
                        Text("إيقاف مؤقت")
                      }
                    }
                    TextButton(
                      onClick = {
                        assetStore.cancel(task.id)?.let { removed ->
                          AdhanAssetDownloadWorker.cleanupPartFiles(appCtx, removed)
                        }
                        if (!assetStore.hasRunnableTasks()) {
                          runCatching {
                            WorkManager.getInstance(appCtx).cancelUniqueWork(AdhanAssetDownloadWorker.UNIQUE_WORK_NAME)
                          }
                          DownloadNotificationHelper.cancelAdhanAssetNotification(appCtx)
                        }
                      },
                    ) {
                      Text("إلغاء", color = MaterialTheme.colorScheme.error)
                    }
                  }
                }
              }
            }
          }
        }
      }

      if (isSelectionMode) {
        DownloadSelectionBottomBar(
          selectedCount = selectedOptions.size,
          allSelectableCount = selectableOptions.size,
          totalKnownSizes = List(selectedOptions.size) { -1L },
          applyNavBarPadding = false,
          onToggleSelectAll = {
            val allSel = selectableOptions.isNotEmpty() && selectedOptions.size >= selectableOptions.size
            if (allSel) {
              selectedOptionIds.clear()
            } else {
              selectableOptions.forEach { selectedOptionIds[it.id] = true }
            }
          },
          onClearSelection = {
            isSelectionMode = false
            selectedOptionIds.clear()
          },
          onConfirmDownload = {
            val batch = selectedOptions.map { option ->
              UnifiedDownloadPayloadCodec.buildAdhanBackgroundItem(option)
            }
            coordinator.submitBatch(batch)
          },
        )
      }
    }
  }

  UnifiedBatchCoordinatorDialogs(
    coordinator = coordinator,
    onOpenDownloadsManager = onOpenDownloadsManager?.let { openFn ->
      {
        onDismiss()
        openFn()
      }
    },
  )
}

