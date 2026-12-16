package com.example.ui.components

import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.OfflinePin
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.downloads.UnifiedDownloadKind
import com.example.data.downloads.UnifiedDownloadPayloadCodec
import com.example.data.downloads.UnifiedDownloadQueueStore
import com.example.data.downloads.UnifiedDownloadStatus
import com.example.data.pdf.ColorsGuideParser
import com.example.data.pdf.PdfMushafEntry
import com.example.data.pdf.PdfMushafTransferState
import com.example.data.quran.MushafDownloadState
import com.example.data.quran.MushafItem
import com.example.data.quran.MushafRegistry
import com.example.data.storage.StorageCategory
import com.example.data.storage.StorageSettingsUiState
import com.example.data.storage.StorageTarget
import com.example.ui.theme.AmiriFontFamily
import java.util.Locale

internal data class PdfMushafsFlatSections(
  val legacyEntries: List<PdfMushafEntry>,
  val tayyibahEntries: List<PdfMushafEntry>,
  val combinedEntries: List<PdfMushafEntry>,
) {
  val totalCount: Int
    get() = legacyEntries.size + tayyibahEntries.size + combinedEntries.size
}

internal fun partitionPdfMushafsFlat(entries: List<PdfMushafEntry>): PdfMushafsFlatSections {
  val sorted = entries.sortedBy { it.order }
  val legacy = ArrayList<PdfMushafEntry>(sorted.size)
  val tayyibah = ArrayList<PdfMushafEntry>()
  val combined = ArrayList<PdfMushafEntry>()
  for (entry in sorted) {
    val numericId = entry.id.trim().toIntOrNull()
    when {
      entry.isCombined || (numericId != null && numericId in 27..30) -> combined.add(entry)
      entry.isVariant || (numericId != null && numericId in 21..26) -> tayyibah.add(entry)
      else -> legacy.add(entry)
    }
  }
  return PdfMushafsFlatSections(
    legacyEntries = legacy,
    tayyibahEntries = tayyibah,
    combinedEntries = combined,
  )
}

@Composable
fun MushafsManagerScreen(
  downloadedTextMushafIds: Set<String>,
  activeTextMushafId: String,
  activeMushafIsPdf: Boolean,
  activePdfMushafId: String?,
  textDownloadStates: Map<String, MushafDownloadState>,
  pdfMushafs: List<PdfMushafEntry>,
  pdfManifestLoading: Boolean,
  pdfManifestError: String?,
  pdfTransferStates: Map<String, PdfMushafTransferState>,
  offlinePdfIds: Set<String>,
  localOrCachedPdfIds: Set<String> = emptySet(),
  onLoadThumbnail: suspend (PdfMushafEntry) -> Bitmap?,
  onRefreshManifest: () -> Unit,
  onSelectTextMushaf: (String) -> Unit,
  onStartTextDownload: (MushafItem) -> Unit,
  onCancelTextDownload: (String) -> Unit,
  onRemoveTextMushaf: (String) -> Unit,
  onSelectPdfMushaf: (PdfMushafEntry) -> Unit,
  onDownloadPdfMushaf: (PdfMushafEntry) -> Unit,
  onCancelPdfTransfer: (String) -> Unit,
  onDeletePdfMushaf: (PdfMushafEntry) -> Unit,
  onForceUpdatePdfMushaf: (PdfMushafEntry) -> Unit = {},
  onClose: () -> Unit,
  onOpenDownloadsManager: (() -> Unit)? = null,
  storageState: StorageSettingsUiState = StorageSettingsUiState(),
  onDownloadPdfMushafToTarget: ((PdfMushafEntry, StorageTarget?) -> Unit)? = null,
  onForceUpdatePdfMushafToTarget: ((PdfMushafEntry, StorageTarget?) -> Unit)? = null,
  onSetPdfCategoryStorageTarget: (StorageTarget?) -> Unit = {},
  onIsRiskySafUri: (Uri) -> Boolean = { false },
  onRegisterSafUri: (Uri) -> StorageTarget = { StorageTarget.INTERNAL_DEFAULT },
  onRefreshStorageHealth: () -> Unit = {},
) {
  BackHandler(onBack = onClose)
  LaunchedEffect(Unit) {
    onRefreshStorageHealth()
  }
  val context = LocalContext.current
  val appCtx = remember(context) { context.applicationContext }
  val unifiedStore = remember(appCtx) { UnifiedDownloadQueueStore.getInstance(appCtx) }
  val unifiedItems by unifiedStore.itemsState.collectAsStateWithLifecycle()
  val unifiedTextById = remember(unifiedItems) {
    unifiedItems
      .filter { it.kind == UnifiedDownloadKind.TEXT_MUSHAF }
      .associateBy { it.id.removePrefix("${UnifiedDownloadKind.TEXT_MUSHAF.key}:") }
  }
  val unifiedPdfById = remember(unifiedItems) {
    unifiedItems
      .filter { it.kind == UnifiedDownloadKind.PDF_MUSHAF }
      .associateBy { it.id.removePrefix("${UnifiedDownloadKind.PDF_MUSHAF.key}:") }
  }

  var deleteWarningMessage by remember { mutableStateOf<String?>(null) }
  var selectedPdfTargetOverride by remember { mutableStateOf<StorageTarget?>(null) }
  var showUnavailableReselectPicker by remember { mutableStateOf(false) }
  var isSelectionMode by rememberSaveable { mutableStateOf(false) }
  val selectedTextIds = remember { mutableStateMapOf<String, Boolean>() }
  val selectedPdfIds = remember { mutableStateMapOf<String, Boolean>() }
  val coordinator = rememberUnifiedBatchCoordinator {
    isSelectionMode = false
    selectedTextIds.clear()
    selectedPdfIds.clear()
  }
  val launchReselectSaf = rememberSafTreePickerLauncher(
    isRiskyUri = onIsRiskySafUri,
    onConfirmedUri = { uri ->
      val target = onRegisterSafUri(uri)
      selectedPdfTargetOverride = target
      onSetPdfCategoryStorageTarget(target)
    },
  )
  val flatSections = remember(pdfMushafs) { partitionPdfMushafsFlat(pdfMushafs) }
  val allPdfEntries = remember(flatSections) {
    flatSections.legacyEntries + flatSections.tayyibahEntries + flatSections.combinedEntries
  }
  val selectableTextMushafs = remember(downloadedTextMushafIds, textDownloadStates, unifiedTextById) {
    MushafRegistry.allMushafs.filter { item ->
      val isDownloaded = downloadedTextMushafIds.contains(item.id)
      val state = textDownloadStates[item.id]
      val uStatus = unifiedTextById[item.id]?.status
      !isDownloaded && state?.isDownloading != true && (uStatus == null || uStatus == UnifiedDownloadStatus.FAILED)
    }
  }
  val selectablePdfEntries = remember(allPdfEntries, offlinePdfIds, pdfTransferStates, unifiedPdfById) {
    allPdfEntries.filter { entry ->
      val isOffline = offlinePdfIds.contains(entry.id)
      val tr = pdfTransferStates[entry.id]
      val uStatus = unifiedPdfById[entry.id]?.status
      !isOffline && tr?.isBusy != true && (uStatus == null || uStatus == UnifiedDownloadStatus.FAILED)
    }
  }
  val selectedTextItems = remember(selectableTextMushafs, selectedTextIds.toMap()) {
    selectableTextMushafs.filter { selectedTextIds[it.id] == true }
  }
  val selectedPdfItems = remember(selectablePdfEntries, selectedPdfIds.toMap()) {
    selectablePdfEntries.filter { selectedPdfIds[it.id] == true }
  }
  val totalSelectableCount = selectableTextMushafs.size + selectablePdfEntries.size
  val totalSelectedCount = selectedTextItems.size + selectedPdfItems.size
  val normalizedActivePdfId = remember(activePdfMushafId) {
    ColorsGuideParser.normalizeId(activePdfMushafId)
  }

  if (deleteWarningMessage != null) {
    AlertDialog(
      onDismissRequest = { deleteWarningMessage = null },
      title = { Text("تنبيه") },
      text = { Text(deleteWarningMessage.orEmpty()) },
      confirmButton = {
        TextButton(onClick = { deleteWarningMessage = null }) {
          Text("حسناً")
        }
      },
    )
  }

  Surface(
    modifier = Modifier
      .fillMaxSize()
      .testTag("mushafs_manager_screen"),
    color = MaterialTheme.colorScheme.background,
  ) {
    Column(modifier = Modifier.fillMaxSize()) {
      // Top bar
      Surface(
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 2.dp,
        modifier = Modifier
          .fillMaxWidth()
          .windowInsetsPadding(WindowInsets.statusBars),
      ) {
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 6.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(
              onClick = onClose,
              modifier = Modifier
                .minimumInteractiveComponentSize()
                .testTag("mushafs_manager_back"),
            ) {
              Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = "رجوع",
                tint = MaterialTheme.colorScheme.primary,
              )
            }
            Spacer(Modifier.width(4.dp))
            Text(
              text = "المصاحف",
              style = MaterialTheme.typography.titleLarge.copy(fontFamily = AmiriFontFamily),
              color = MaterialTheme.colorScheme.primary,
            )
          }
          Row(verticalAlignment = Alignment.CenterVertically) {
            if (totalSelectableCount > 0 || isSelectionMode) {
              TextButton(
                onClick = {
                  if (isSelectionMode) {
                    isSelectionMode = false
                    selectedTextIds.clear()
                    selectedPdfIds.clear()
                  } else {
                    isSelectionMode = true
                  }
                },
                modifier = Modifier
                  .minimumInteractiveComponentSize()
                  .testTag("mushafs_multi_select_toggle"),
              ) {
                Icon(
                  imageVector = if (isSelectionMode) Icons.Filled.Close else Icons.Filled.SelectAll,
                  contentDescription = null,
                  modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(4.dp))
                Text(if (isSelectionMode) "إلغاء التحديد" else "تحديد متعدد")
              }
            }
            if (onOpenDownloadsManager != null) {
              TextButton(
                onClick = onOpenDownloadsManager,
                modifier = Modifier
                  .minimumInteractiveComponentSize()
                  .testTag("mushafs_open_downloads_button"),
              ) {
                Icon(Icons.Filled.CloudDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text("التحميلات")
              }
            }
            IconButton(
              onClick = onRefreshManifest,
              enabled = !pdfManifestLoading,
              modifier = Modifier
                .minimumInteractiveComponentSize()
                .testTag("mushafs_manager_refresh"),
            ) {
              Icon(
                imageVector = Icons.Filled.Refresh,
                contentDescription = "تحديث قائمة المصاحف",
                tint = MaterialTheme.colorScheme.primary,
              )
            }
          }
        }
      }

      HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))

      DownloadEnqueuedBanner(
        message = coordinator.enqueuedBannerMessage,
        onOpenDownloadsManager = onOpenDownloadsManager,
        onDismiss = { coordinator.enqueuedBannerMessage = null },
      )

      Box(
        modifier = Modifier
          .fillMaxWidth()
          .weight(1f),
        contentAlignment = Alignment.TopCenter,
      ) {
        LazyColumn(
          modifier = Modifier
            .widthIn(max = 840.dp)
            .fillMaxSize(),
          contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 12.dp, bottom = 28.dp),
          verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          // Top guidance note
          item(key = "pdf_guidance_note", contentType = "info_note") {
            Surface(
              shape = RoundedCornerShape(14.dp),
              color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
              border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)),
              modifier = Modifier.fillMaxWidth(),
            ) {
              Column(
                modifier = Modifier
                  .fillMaxWidth()
                  .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
              ) {
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                  Icon(
                    imageVector = Icons.Filled.Info,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp),
                  )
                  Text(
                    text = "للتفسير والترجمة والإعراب استخدم المصحف العادي",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                  )
                }
                Text(
                  text = "تستمر التحميلات في الخلفية وبعد إغلاق التطبيق أو إعادة تشغيل الجهاز. ملاحظة: اختيار «إيقاف إجباري» من إعدادات النظام يوقف جميع مهام الخلفية مؤقتاً حتى تفتح التطبيق مرة أخرى.",
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f),
                )
              }
            }
          }

          // Section 1: Standard Text Mushafs
          item(key = "section_text_mushafs", contentType = "section_header") {
            Text(
              text = "المصاحف النصية (مع التفسير والإعراب والتفاعل مع الآيات)",
              style = MaterialTheme.typography.titleMedium,
              color = MaterialTheme.colorScheme.primary,
              modifier = Modifier.padding(top = 4.dp),
            )
          }

          items(
            items = MushafRegistry.allMushafs,
            key = { "text_${it.id}" },
            contentType = { "text_mushaf_card" },
          ) { item ->
            val isDownloaded = downloadedTextMushafIds.contains(item.id)
            val isActive = !activeMushafIsPdf && activeTextMushafId == item.id
            val state = textDownloadStates[item.id] ?: MushafDownloadState(mushafId = item.id)
            val unifiedItem = unifiedTextById[item.id]
            val uStatus = unifiedItem?.status
            val isSelectable = !isDownloaded && !state.isDownloading && (uStatus == null || uStatus == UnifiedDownloadStatus.FAILED)
            val isChecked = selectedTextIds[item.id] == true

            TextMushafManagerCard(
              item = item,
              isDownloaded = isDownloaded,
              isActive = isActive,
              state = state,
              unifiedStatus = uStatus,
              unifiedProgressPercent = unifiedItem?.progressPercent ?: 0,
              isSelectionMode = isSelectionMode,
              isSelected = isChecked,
              isSelectable = isSelectable,
              onToggleSelected = {
                if (isSelectable) selectedTextIds[item.id] = !isChecked
              },
              onSelect = { onSelectTextMushaf(item.id) },
              onDownload = { onStartTextDownload(item) },
              onCancel = { onCancelTextDownload(item.id) },
              onRemove = {
                if (downloadedTextMushafIds.size <= 1) {
                  deleteWarningMessage = "يجب الاحتفاظ بمصحف نصي واحد على الأقل داخل التطبيق."
                } else {
                  onRemoveTextMushaf(item.id)
                }
              },
            )
          }

          // Section 2: PDF Mushafs (19 Qira'at / Riwayat + expandable variants)
          item(key = "section_pdf_mushafs", contentType = "section_header") {
            Column(
              modifier = Modifier.padding(top = 6.dp),
              verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
              Text(
                text = "مصاحف القراءات والروايات",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary,
              )
              DownloadTargetChooserRow(
                category = StorageCategory.PDF_MUSHAFS,
                storageState = storageState,
                selectedTargetOverride = selectedPdfTargetOverride,
                onSelectTargetOverride = { chosen ->
                  selectedPdfTargetOverride = chosen
                  if (chosen != null) {
                    onSetPdfCategoryStorageTarget(chosen)
                  }
                },
                onIsRiskySafUri = onIsRiskySafUri,
                onRegisterSafUri = onRegisterSafUri,
              )
              val pdfUnavailable = !storageState.isCategoryAvailable(StorageCategory.PDF_MUSHAFS) ||
                storageState.unavailableItemsByCategory[StorageCategory.PDF_MUSHAFS].orEmpty().isNotEmpty()
              if (pdfUnavailable) {
                UnavailableStorageNoticeBanner(
                  onReselectFolder = { showUnavailableReselectPicker = true },
                  onRetryDownload = onRefreshManifest,
                )
              }
            }
          }

          if (pdfManifestLoading && pdfMushafs.isEmpty()) {
            item(key = "pdf_loading", contentType = "loading") {
              Box(
                modifier = Modifier
                  .fillMaxWidth()
                  .padding(vertical = 28.dp),
                contentAlignment = Alignment.Center,
              ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                  CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                  Spacer(Modifier.height(10.dp))
                  Text(
                    text = "جاري تحميل قائمة المصاحف...",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
              }
            }
          } else if (pdfManifestError != null && pdfMushafs.isEmpty()) {
            item(key = "pdf_error", contentType = "error") {
              Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.35f),
                modifier = Modifier.fillMaxWidth(),
              ) {
                Column(
                  modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                  horizontalAlignment = Alignment.CenterHorizontally,
                  verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                  Text(
                    text = pdfManifestError,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                    textAlign = TextAlign.Center,
                  )
                  OutlinedButton(onClick = onRefreshManifest) {
                    Text("إعادة المحاولة")
                  }
                }
              }
            }
          } else {
            items(
              items = flatSections.legacyEntries,
              key = { "pdf_${it.id}" },
              contentType = { "pdf_mushaf_card" },
            ) { entry ->
              val normEntryId = ColorsGuideParser.normalizeId(entry.id)
              val isActive = activeMushafIsPdf && normalizedActivePdfId == normEntryId
              val isOffline = offlinePdfIds.contains(entry.id)
              val hasLocalOrCachedFile = isOffline || localOrCachedPdfIds.contains(entry.id)
              val transferState = pdfTransferStates[entry.id] ?: PdfMushafTransferState(mushafId = entry.id)
              val unifiedItem = unifiedPdfById[entry.id]
              val uStatus = unifiedItem?.status
              val isSelectable = !isOffline && !transferState.isBusy && (uStatus == null || uStatus == UnifiedDownloadStatus.FAILED)
              val isChecked = selectedPdfIds[entry.id] == true

              PdfMushafWideCard(
                entry = entry,
                isActive = isActive,
                isOfflineDownloaded = isOffline,
                hasLocalOrCachedFile = hasLocalOrCachedFile,
                transferState = transferState,
                unifiedStatus = uStatus,
                unifiedProgressPercent = unifiedItem?.progressPercent ?: 0,
                isSelectionMode = isSelectionMode,
                isSelected = isChecked,
                isSelectable = isSelectable,
                onToggleSelected = {
                  if (isSelectable) selectedPdfIds[entry.id] = !isChecked
                },
                preferTitleArPrimary = false,
                onLoadThumbnail = onLoadThumbnail,
                onSelect = { onSelectPdfMushaf(entry) },
                onDownload = {
                  onDownloadPdfMushafToTarget?.invoke(entry, selectedPdfTargetOverride)
                    ?: onDownloadPdfMushaf(entry)
                },
                onCancel = { onCancelPdfTransfer(entry.id) },
                onDelete = { onDeletePdfMushaf(entry) },
                onForceUpdate = {
                  onForceUpdatePdfMushafToTarget?.invoke(entry, selectedPdfTargetOverride)
                    ?: onForceUpdatePdfMushaf(entry)
                },
              )
            }

            if (flatSections.tayyibahEntries.isNotEmpty()) {
              item(key = "section_tayyibah_mushafs", contentType = "section_divider") {
                PdfMushafsSectionDivider(
                  title = "من طيبة النشر",
                  testTag = "section_tayyibah_mushafs",
                )
              }

              items(
                items = flatSections.tayyibahEntries,
                key = { "pdf_tayyibah_${it.id}" },
                contentType = { "pdf_mushaf_card" },
              ) { entry ->
                val normEntryId = ColorsGuideParser.normalizeId(entry.id)
                val isActive = activeMushafIsPdf && normalizedActivePdfId == normEntryId
                val isOffline = offlinePdfIds.contains(entry.id)
                val hasLocalOrCachedFile = isOffline || localOrCachedPdfIds.contains(entry.id)
                val transferState = pdfTransferStates[entry.id] ?: PdfMushafTransferState(mushafId = entry.id)
                val unifiedItem = unifiedPdfById[entry.id]
                val uStatus = unifiedItem?.status
                val isSelectable = !isOffline && !transferState.isBusy && (uStatus == null || uStatus == UnifiedDownloadStatus.FAILED)
                val isChecked = selectedPdfIds[entry.id] == true

                PdfMushafWideCard(
                  entry = entry,
                  isActive = isActive,
                  isOfflineDownloaded = isOffline,
                  hasLocalOrCachedFile = hasLocalOrCachedFile,
                  transferState = transferState,
                  unifiedStatus = uStatus,
                  unifiedProgressPercent = unifiedItem?.progressPercent ?: 0,
                  isSelectionMode = isSelectionMode,
                  isSelected = isChecked,
                  isSelectable = isSelectable,
                  onToggleSelected = {
                    if (isSelectable) selectedPdfIds[entry.id] = !isChecked
                  },
                  preferTitleArPrimary = true,
                  onLoadThumbnail = onLoadThumbnail,
                  onSelect = { onSelectPdfMushaf(entry) },
                  onDownload = {
                    onDownloadPdfMushafToTarget?.invoke(entry, selectedPdfTargetOverride)
                      ?: onDownloadPdfMushaf(entry)
                  },
                  onCancel = { onCancelPdfTransfer(entry.id) },
                  onDelete = { onDeletePdfMushaf(entry) },
                  onForceUpdate = {
                    onForceUpdatePdfMushafToTarget?.invoke(entry, selectedPdfTargetOverride)
                      ?: onForceUpdatePdfMushaf(entry)
                  },
                )
              }
            }

            if (flatSections.combinedEntries.isNotEmpty()) {
              item(key = "section_combined_mushafs", contentType = "section_divider") {
                PdfMushafsSectionDivider(
                  title = "مصاحف الأصحاب",
                  testTag = "section_combined_mushafs",
                )
              }

              items(
                items = flatSections.combinedEntries,
                key = { "pdf_combined_${it.id}" },
                contentType = { "pdf_combined_card" },
              ) { entry ->
                val normEntryId = ColorsGuideParser.normalizeId(entry.id)
                val isActive = activeMushafIsPdf && normalizedActivePdfId == normEntryId
                val isOffline = offlinePdfIds.contains(entry.id)
                val hasLocalOrCachedFile = isOffline || localOrCachedPdfIds.contains(entry.id)
                val transferState = pdfTransferStates[entry.id] ?: PdfMushafTransferState(mushafId = entry.id)
                val unifiedItem = unifiedPdfById[entry.id]
                val uStatus = unifiedItem?.status
                val isSelectable = !isOffline && !transferState.isBusy && (uStatus == null || uStatus == UnifiedDownloadStatus.FAILED)
                val isChecked = selectedPdfIds[entry.id] == true

                PdfMushafWideCard(
                  entry = entry,
                  isActive = isActive,
                  isOfflineDownloaded = isOffline,
                  hasLocalOrCachedFile = hasLocalOrCachedFile,
                  transferState = transferState,
                  unifiedStatus = uStatus,
                  unifiedProgressPercent = unifiedItem?.progressPercent ?: 0,
                  isSelectionMode = isSelectionMode,
                  isSelected = isChecked,
                  isSelectable = isSelectable,
                  onToggleSelected = {
                    if (isSelectable) selectedPdfIds[entry.id] = !isChecked
                  },
                  preferTitleArPrimary = true,
                  onLoadThumbnail = onLoadThumbnail,
                  onSelect = { onSelectPdfMushaf(entry) },
                  onDownload = {
                    onDownloadPdfMushafToTarget?.invoke(entry, selectedPdfTargetOverride)
                      ?: onDownloadPdfMushaf(entry)
                  },
                  onCancel = { onCancelPdfTransfer(entry.id) },
                  onDelete = { onDeletePdfMushaf(entry) },
                  onForceUpdate = {
                    onForceUpdatePdfMushafToTarget?.invoke(entry, selectedPdfTargetOverride)
                      ?: onForceUpdatePdfMushaf(entry)
                  },
                )
              }
            }
          }

          item(key = "bottom_nav_spacer", contentType = "spacer") {
            if (isSelectionMode) {
              Spacer(Modifier.height(92.dp))
            } else {
              Spacer(Modifier.windowInsetsPadding(WindowInsets.navigationBars))
            }
          }
        }
      }

      if (isSelectionMode) {
        val knownSizes = remember(selectedTextItems, selectedPdfItems) {
          selectedTextItems.map { item ->
            if (item.sizeMb > 0.0) (item.sizeMb * 1024.0 * 1024.0).toLong() else -1L
          } + selectedPdfItems.map { entry ->
            if (entry.sizeMB > 0.0) (entry.sizeMB * 1024.0 * 1024.0).toLong() else -1L
          }
        }
        DownloadSelectionBottomBar(
          selectedCount = totalSelectedCount,
          allSelectableCount = totalSelectableCount,
          totalKnownSizes = knownSizes,
          onToggleSelectAll = {
            val allSel = totalSelectableCount > 0 && totalSelectedCount >= totalSelectableCount
            if (allSel) {
              selectedTextIds.clear()
              selectedPdfIds.clear()
            } else {
              selectableTextMushafs.forEach { selectedTextIds[it.id] = true }
              selectablePdfEntries.forEach { selectedPdfIds[it.id] = true }
            }
          },
          onClearSelection = {
            isSelectionMode = false
            selectedTextIds.clear()
            selectedPdfIds.clear()
          },
          onConfirmDownload = {
            val pdfTarget = selectedPdfTargetOverride ?: storageState.effectiveTarget(StorageCategory.PDF_MUSHAFS)
            val batch = selectedTextItems.map { UnifiedDownloadPayloadCodec.buildTextMushafItem(it) } +
              selectedPdfItems.map { UnifiedDownloadPayloadCodec.buildPdfMushafItem(it, pdfTarget) }
            coordinator.submitBatch(batch)
          },
        )
      }
    }
  }

  UnifiedBatchCoordinatorDialogs(
    coordinator = coordinator,
    onOpenDownloadsManager = onOpenDownloadsManager,
  )

  if (showUnavailableReselectPicker) {
    val current = selectedPdfTargetOverride ?: storageState.effectiveTarget(StorageCategory.PDF_MUSHAFS)
    StorageTargetPickerDialog(
      title = "أعد اختيار مكان التحميل (المصاحف)",
      currentTarget = current,
      globalTarget = storageState.globalTarget,
      allowUseGlobalOption = true,
      isUsingGlobal = selectedPdfTargetOverride == null && storageState.categoryOverrides[StorageCategory.PDF_MUSHAFS] == null,
      sdVolumes = storageState.sdVolumes,
      internalFreeBytes = storageState.globalHealth.takeIf { it.target.kind == com.example.data.storage.StorageTargetKind.INTERNAL }?.freeBytes ?: -1L,
      onSelectInternal = {
        selectedPdfTargetOverride = StorageTarget.INTERNAL_DEFAULT
        onSetPdfCategoryStorageTarget(StorageTarget.INTERNAL_DEFAULT)
      },
      onSelectUseGlobal = {
        selectedPdfTargetOverride = null
        onSetPdfCategoryStorageTarget(null)
      },
      onSelectSdVolume = { vol ->
        val t = vol.toTarget()
        selectedPdfTargetOverride = t
        onSetPdfCategoryStorageTarget(t)
      },
      onLaunchSafPicker = launchReselectSaf,
      onDismiss = { showUnavailableReselectPicker = false },
    )
  }
}

@Composable
private fun TextMushafManagerCard(
  item: MushafItem,
  isDownloaded: Boolean,
  isActive: Boolean,
  state: MushafDownloadState,
  onSelect: () -> Unit,
  onDownload: () -> Unit,
  onCancel: () -> Unit,
  onRemove: () -> Unit,
  unifiedStatus: UnifiedDownloadStatus? = null,
  unifiedProgressPercent: Int = 0,
  isSelectionMode: Boolean = false,
  isSelected: Boolean = false,
  isSelectable: Boolean = true,
  onToggleSelected: () -> Unit = {},
) {
  Surface(
    shape = RoundedCornerShape(14.dp),
    color = if (isSelectionMode && isSelected) {
      MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
    } else {
      MaterialTheme.colorScheme.surface
    },
    tonalElevation = 2.dp,
    border = BorderStroke(
      width = if (isActive || (isSelectionMode && isSelected)) 2.dp else 1.dp,
      color = if (isActive || (isSelectionMode && isSelected)) {
        MaterialTheme.colorScheme.primary
      } else {
        MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
      },
    ),
    modifier = Modifier
      .fillMaxWidth()
      .then(
        when {
          isSelectionMode && isSelectable -> Modifier.clickable(onClick = onToggleSelected)
          isDownloaded -> Modifier.clickable(onClick = onSelect)
          else -> Modifier
        },
      )
      .testTag("text_mushaf_card_${item.id}"),
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(14.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        if (isSelectionMode) {
          Checkbox(
            checked = isSelected,
            onCheckedChange = { if (isSelectable) onToggleSelected() },
            enabled = isSelectable,
            modifier = Modifier
              .minimumInteractiveComponentSize()
              .testTag("text_mushaf_checkbox_${item.id}"),
          )
          Spacer(Modifier.width(4.dp))
        }
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = item.title,
            style = MaterialTheme.typography.titleMedium.copy(fontFamily = AmiriFontFamily),
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
          )
          Text(
            text = "${item.subtitle} • ${"%.1f".format(Locale.US, item.sizeMb)} ميجابايت",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          if (unifiedStatus != null && !unifiedStatus.isTerminal) {
            Text(
              text = "${unifiedStatus.labelAr} (${unifiedProgressPercent}%)",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.primary,
            )
          }
        }
        if (isDownloaded) {
          IconButton(
            onClick = onRemove,
            modifier = Modifier.minimumInteractiveComponentSize(),
          ) {
            Icon(
              imageVector = Icons.Filled.Delete,
              contentDescription = "حذف المصحف",
              tint = MaterialTheme.colorScheme.error.copy(alpha = 0.85f),
            )
          }
        }
      }

      if (state.isDownloading) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text(
              text = "جاري التنزيل (${state.progress.percent}%)",
              style = MaterialTheme.typography.labelMedium,
              color = MaterialTheme.colorScheme.primary,
            )
            TextButton(onClick = onCancel) {
              Text("إلغاء")
            }
          }
          LinearProgressIndicator(
            progress = { (state.progress.percent / 100f).coerceIn(0f, 1f) },
            modifier = Modifier
              .fillMaxWidth()
              .height(6.dp)
              .clip(RoundedCornerShape(999.dp)),
          )
        }
      } else if (isDownloaded) {
        Button(
          onClick = onSelect,
          colors = if (isActive) {
            ButtonDefaults.buttonColors(
              containerColor = MaterialTheme.colorScheme.primaryContainer,
              contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            )
          } else {
            ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
          },
          shape = RoundedCornerShape(10.dp),
          modifier = Modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .testTag("select_text_mushaf_${item.id}"),
        ) {
          if (isActive) {
            Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text("المصحف النشط")
          } else {
            Text("اختيار المصحف")
          }
        }
      } else {
        Button(
          onClick = onDownload,
          shape = RoundedCornerShape(10.dp),
          modifier = Modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize(),
        ) {
          Icon(Icons.Filled.CloudDownload, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(Modifier.width(6.dp))
          Text("تنزيل المصحف")
        }
      }
    }
  }
}

@Composable
private fun PdfMushafsSectionDivider(
  title: String,
  testTag: String,
) {
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .padding(top = 6.dp, bottom = 2.dp)
      .testTag(testTag),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    HorizontalDivider(
      modifier = Modifier.weight(1f),
      color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f),
    )
    Text(
      text = title,
      style = MaterialTheme.typography.labelMedium,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      textAlign = TextAlign.Center,
    )
    HorizontalDivider(
      modifier = Modifier.weight(1f),
      color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f),
    )
  }
}

@Composable
private fun PdfMushafWideCard(
  entry: PdfMushafEntry,
  isActive: Boolean,
  isOfflineDownloaded: Boolean,
  hasLocalOrCachedFile: Boolean,
  transferState: PdfMushafTransferState,
  preferTitleArPrimary: Boolean = false,
  onLoadThumbnail: suspend (PdfMushafEntry) -> Bitmap?,
  onSelect: () -> Unit,
  onDownload: () -> Unit,
  onCancel: () -> Unit,
  onDelete: () -> Unit,
  onForceUpdate: () -> Unit,
  unifiedStatus: UnifiedDownloadStatus? = null,
  unifiedProgressPercent: Int = 0,
  isSelectionMode: Boolean = false,
  isSelected: Boolean = false,
  isSelectable: Boolean = true,
  onToggleSelected: () -> Unit = {},
) {
  var thumbBitmap by remember(entry.id, entry.thumb) { mutableStateOf<Bitmap?>(null) }
  LaunchedEffect(entry.id, entry.thumb) {
    thumbBitmap = onLoadThumbnail(entry)
  }

  val primaryHeading = if (preferTitleArPrimary) {
    entry.titleAr.ifBlank { entry.riwayaAr }
  } else {
    entry.riwayaAr.ifBlank { entry.titleAr }
  }
  val secondarySubtitle = if (preferTitleArPrimary) {
    null
  } else {
    entry.titleAr.takeIf { it.isNotBlank() && it != primaryHeading }
  }

  Surface(
    shape = RoundedCornerShape(14.dp),
    color = if (isSelectionMode && isSelected) {
      MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
    } else {
      MaterialTheme.colorScheme.surface
    },
    tonalElevation = 2.dp,
    border = BorderStroke(
      width = if (isActive || (isSelectionMode && isSelected)) 2.dp else 1.dp,
      color = if (isActive || (isSelectionMode && isSelected)) {
        MaterialTheme.colorScheme.primary
      } else {
        MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
      },
    ),
    modifier = Modifier
      .fillMaxWidth()
      .clip(RoundedCornerShape(14.dp))
      .clickable(
        enabled = if (isSelectionMode) isSelectable else !transferState.isBusy,
        onClick = { if (isSelectionMode) onToggleSelected() else onSelect() },
      )
      .testTag("pdf_mushaf_card_${entry.id}"),
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(12.dp),
      horizontalArrangement = Arrangement.spacedBy(12.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      if (isSelectionMode) {
        Checkbox(
          checked = isSelected,
          onCheckedChange = { if (isSelectable) onToggleSelected() },
          enabled = isSelectable,
          modifier = Modifier
            .minimumInteractiveComponentSize()
            .testTag("pdf_mushaf_checkbox_${entry.id}"),
        )
      }
      // Compact page thumbnail on the side with clean 3-4 line placeholder when thumb is empty/loading
      Surface(
        shape = RoundedCornerShape(8.dp),
        color = Color(0xFFFAF6EC),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
        modifier = Modifier.size(width = 66.dp, height = 98.dp),
      ) {
        val loadedThumb = thumbBitmap
        if (loadedThumb != null) {
          Image(
            bitmap = loadedThumb.asImageBitmap(),
            contentDescription = primaryHeading,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
          )
        } else {
          // Placeholder with 3-4 lines near the top representing a Mushaf page
          Column(
            modifier = Modifier
              .fillMaxSize()
              .padding(horizontal = 8.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            repeat(4) { idx ->
              Box(
                modifier = Modifier
                  .fillMaxWidth(if (idx == 0) 0.72f else if (idx == 3) 0.85f else 1f)
                  .height(3.dp)
                  .clip(RoundedCornerShape(2.dp))
                  .background(Color(0xFF12403C).copy(alpha = 0.28f)),
              )
            }
          }
        }
      }

      Column(
        modifier = Modifier.weight(1f),
        verticalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        Text(
          text = primaryHeading,
          style = MaterialTheme.typography.titleMedium.copy(fontFamily = AmiriFontFamily),
          fontWeight = FontWeight.Bold,
          color = MaterialTheme.colorScheme.onSurface,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
        )

        if (secondarySubtitle != null) {
          Text(
            text = secondarySubtitle,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
          )
        }

        if (!entry.creditAr.isNullOrBlank()) {
          Text(
            text = entry.creditAr,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
          )
        }

        Text(
          text = "${entry.pages} صفحة • ${"%.1f".format(Locale.US, entry.sizeMB)} ميجابايت",
          style = MaterialTheme.typography.labelMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            modifier = Modifier.weight(1f),
          ) {
            Icon(
              imageVector = if (isOfflineDownloaded) Icons.Filled.OfflinePin else Icons.Filled.Public,
              contentDescription = null,
              tint = if (isOfflineDownloaded) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondary,
              modifier = Modifier.size(15.dp),
            )
            Text(
              text = when {
                isOfflineDownloaded -> "محمّل - يعمل بدون إنترنت"
                unifiedStatus != null && !unifiedStatus.isTerminal -> "${unifiedStatus.labelAr} (${unifiedProgressPercent}%)"
                unifiedStatus == UnifiedDownloadStatus.FAILED -> "فشل التحميل"
                else -> "أونلاين"
              },
              style = MaterialTheme.typography.labelSmall,
              fontWeight = FontWeight.Medium,
              color = when {
                unifiedStatus == UnifiedDownloadStatus.FAILED -> MaterialTheme.colorScheme.error
                isOfflineDownloaded || (unifiedStatus != null && !unifiedStatus.isTerminal) -> MaterialTheme.colorScheme.primary
                else -> MaterialTheme.colorScheme.secondary
              },
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }

          if (hasLocalOrCachedFile && !transferState.isBusy) {
            TextButton(
              onClick = onForceUpdate,
              contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
              modifier = Modifier
                .minimumInteractiveComponentSize()
                .testTag("force_update_pdf_${entry.id}"),
            ) {
              Icon(
                imageVector = Icons.Filled.Refresh,
                contentDescription = null,
                modifier = Modifier.size(14.dp),
              )
              Spacer(Modifier.width(3.dp))
              Text("تحديث الملف", style = MaterialTheme.typography.labelSmall, maxLines = 1)
            }
          }
        }

        if (transferState.errorMessage != null) {
          Text(
            text = transferState.errorMessage,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.error,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
          )
        }

        if (transferState.isBusy) {
          Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Text(
                text = if (transferState.isDownloadingOffline) {
                  "جاري التنزيل (${transferState.progressPercent}%)"
                } else {
                  "جاري التحميل للفتح (${transferState.progressPercent}%)"
                },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
              )
              TextButton(
                onClick = onCancel,
                modifier = Modifier.minimumInteractiveComponentSize(),
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
              ) {
                Text("إلغاء", style = MaterialTheme.typography.labelSmall)
              }
            }
            LinearProgressIndicator(
              progress = { (transferState.progressPercent / 100f).coerceIn(0f, 1f) },
              modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(999.dp)),
            )
          }
        } else {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Button(
              onClick = onSelect,
              colors = if (isActive) {
                ButtonDefaults.buttonColors(
                  containerColor = MaterialTheme.colorScheme.primaryContainer,
                  contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                )
              } else {
                ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
              },
              shape = RoundedCornerShape(10.dp),
              contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
              modifier = Modifier
                .weight(1f)
                .minimumInteractiveComponentSize()
                .testTag("select_pdf_mushaf_${entry.id}"),
            ) {
              if (isActive) {
                Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("المصحف النشط", maxLines = 1, overflow = TextOverflow.Ellipsis)
              } else {
                Text("اختيار المصحف", maxLines = 1, overflow = TextOverflow.Ellipsis)
              }
            }

            if (isOfflineDownloaded) {
              OutlinedButton(
                onClick = onDelete,
                shape = RoundedCornerShape(10.dp),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                modifier = Modifier
                  .minimumInteractiveComponentSize()
                  .testTag("delete_pdf_mushaf_${entry.id}"),
              ) {
                Icon(
                  imageVector = Icons.Filled.Delete,
                  contentDescription = "حذف المصحف",
                  tint = MaterialTheme.colorScheme.error,
                  modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.width(4.dp))
                Text("حذف", color = MaterialTheme.colorScheme.error, maxLines = 1)
              }
            } else {
              OutlinedButton(
                onClick = onDownload,
                shape = RoundedCornerShape(10.dp),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                modifier = Modifier
                  .minimumInteractiveComponentSize()
                  .testTag("download_pdf_mushaf_${entry.id}"),
              ) {
                Icon(
                  imageVector = Icons.Filled.CloudDownload,
                  contentDescription = "تنزيل المصحف",
                  modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.width(4.dp))
                Text("تنزيل", maxLines = 1)
              }
            }
          }
        }
      }
    }
  }
}
