package com.example.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.OfflinePin
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.audio.AudioRepository
import com.example.data.audio.Mp3QuranRiwayaInfo
import com.example.data.audio.RecitationRange
import com.example.data.audio.ReciterMatchStatus
import com.example.data.audio.ReciterMoshafStyle
import com.example.data.audio.ReciterStorageSummary
import com.example.data.audio.VerifiedReciter
import com.example.data.quran.SurahMeta
import com.example.ui.theme.AmiriFontFamily
import com.example.viewmodel.OtherRiwayaChooserUiState

enum class AudioPickerSheetMode {
  RECITERS_ONLY,
  AYAH_RANGE_ONLY,
  COMBINED,
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ReciterPickerSheet(
  primaryReciters: List<VerifiedReciter>,
  additionalReciters: List<VerifiedReciter>,
  activeReciter: VerifiedReciter?,
  currentSurahId: Int,
  activeRange: RecitationRange?,
  surahs: List<SurahMeta>,
  isLoading: Boolean,
  errorMessage: String?,
  onSelectReciter: (VerifiedReciter) -> Unit,
  onPlayFromAyah: (surahId: Int, ayahNumber: Int) -> Unit,
  onPlayRange: (RecitationRange) -> Unit,
  onClearRange: () -> Unit,
  onDismiss: () -> Unit,
  mode: AudioPickerSheetMode = AudioPickerSheetMode.COMBINED,
  isPdfMode: Boolean = false,
  onRetryLoad: (() -> Unit)? = null,
  onSelectReciterStyle: (VerifiedReciter, ReciterMoshafStyle) -> Unit = { r, s ->
    onSelectReciter(r.withSelectedStyle(s))
  },
  onOpenReciterDownloads: ((VerifiedReciter) -> Unit)? = null,
  reciterSummaries: Map<String, ReciterStorageSummary> = emptyMap(),
  isListeningOtherRiwaya: Boolean = false,
  activeOtherRiwayaName: String? = null,
  mushafHasOwnReciters: Boolean = true,
  onOpenOtherRiwaya: (() -> Unit)? = null,
  onReturnToMushafReciter: (() -> Unit)? = null,
) {
  BackHandler(onBack = onDismiss)
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  var showAllCatalog by remember { mutableStateOf(false) }
  var searchQuery by remember { mutableStateOf("") }
  val timingSupported = activeReciter == null || !activeReciter.isPdfModeReciter || activeReciter.hasAyahTiming

  val surahsById = remember(surahs) { surahs.associateBy { it.id } }
  var startSurahId by remember(activeRange, currentSurahId) {
    mutableIntStateOf(activeRange?.startSurah ?: currentSurahId)
  }
  var startAyahText by remember(activeRange) {
    mutableStateOf((activeRange?.startAyah ?: 1).toString())
  }
  var endSurahId by remember(activeRange, currentSurahId) {
    mutableIntStateOf(activeRange?.endSurah ?: currentSurahId)
  }
  var endAyahText by remember(activeRange, currentSurahId, surahs) {
    val maxAyah = surahsById[activeRange?.endSurah ?: currentSurahId]?.versesCount ?: 7
    mutableStateOf((activeRange?.endAyah ?: maxAyah).toString())
  }
  var loopRange by remember(activeRange) {
    mutableStateOf(activeRange?.loop ?: false)
  }

  var pickingStartSurah by remember { mutableStateOf(false) }
  var pickingEndSurah by remember { mutableStateOf(false) }
  var pickingStartAyah by remember { mutableStateOf(false) }
  var pickingEndAyah by remember { mutableStateOf(false) }

  val startMaxAyah = surahsById[startSurahId]?.versesCount ?: 286
  val endMaxAyah = surahsById[endSurahId]?.versesCount ?: 286

  val filteredPrimary = remember(primaryReciters, searchQuery) {
    if (searchQuery.isBlank()) primaryReciters
    else primaryReciters.filter { AudioRepository.matchesReciterSearchQuery(it.displayName, searchQuery) }
  }
  val filteredAll = remember(primaryReciters, additionalReciters, searchQuery) {
    val combined = primaryReciters + additionalReciters
    if (searchQuery.isBlank()) combined
    else combined.filter { AudioRepository.matchesReciterSearchQuery(it.displayName, searchQuery) }
  }
  val displayed = remember(filteredPrimary, filteredAll, showAllCatalog) {
    if (showAllCatalog) filteredAll else filteredPrimary
  }

  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = sheetState,
    containerColor = MaterialTheme.colorScheme.surface,
  ) {
    val sheetHeightModifier = if (mode == AudioPickerSheetMode.AYAH_RANGE_ONLY) {
      Modifier
        .fillMaxWidth()
        .padding(horizontal = 16.dp)
        .padding(bottom = 24.dp)
    } else {
      Modifier
        .fillMaxWidth()
        .fillMaxHeight(0.92f)
        .padding(horizontal = 16.dp)
    }
    Column(
      modifier = sheetHeightModifier,
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = when (mode) {
              AudioPickerSheetMode.RECITERS_ONLY -> "القرّاء"
              AudioPickerSheetMode.AYAH_RANGE_ONLY -> "تحديد الآيات"
              AudioPickerSheetMode.COMBINED -> "القراء ونطاق الآيات والسور"
            },
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.primary,
          )
          Text(
            text = when (mode) {
              AudioPickerSheetMode.RECITERS_ONLY -> "اختر القارئ للتلاوة الصوتية"
              AudioPickerSheetMode.AYAH_RANGE_ONLY -> "حدد سورة وآية البداية والنهاية"
              AudioPickerSheetMode.COMBINED -> "اختر القارئ وحدد سورة وآية البداية والنهاية"
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        IconButton(onClick = onDismiss) {
          Icon(Icons.Filled.Close, contentDescription = "إغلاق")
        }
      }
      Spacer(Modifier.height(8.dp))

      if (isListeningOtherRiwaya && activeReciter != null && mode != AudioPickerSheetMode.AYAH_RANGE_ONLY) {
        val riwayaLabel = activeOtherRiwayaName?.takeIf { it.isNotBlank() }
          ?: activeReciter.riwayaName.ifBlank { "حفص عن عاصم" }
        Surface(
          shape = RoundedCornerShape(12.dp),
          color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f),
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.3f)),
          modifier = Modifier
            .fillMaxWidth()
            .testTag("other_riwaya_active_banner"),
        ) {
          Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            Text(
              text = "تستمع بقراءة: $riwayaLabel – ${activeReciter.displayName}",
              style = MaterialTheme.typography.labelLarge,
              color = MaterialTheme.colorScheme.onPrimaryContainer,
              maxLines = 2,
              overflow = TextOverflow.Ellipsis,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              if (onOpenOtherRiwaya != null) {
                OutlinedButton(
                  onClick = onOpenOtherRiwaya,
                  contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                  modifier = Modifier.testTag("change_other_riwaya_button"),
                ) {
                  Text("قراءة أخرى", style = MaterialTheme.typography.labelMedium)
                }
              }
              if (mushafHasOwnReciters && onReturnToMushafReciter != null) {
                Button(
                  onClick = onReturnToMushafReciter,
                  contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                  modifier = Modifier.testTag("return_to_mushaf_reciter_button"),
                ) {
                  Text("العودة لقارئ المصحف", style = MaterialTheme.typography.labelMedium)
                }
              }
            }
          }
        }
        Spacer(Modifier.height(8.dp))
      }

      if (mode != AudioPickerSheetMode.AYAH_RANGE_ONLY) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            placeholder = { Text("ابحث عن قارئ...") },
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
            trailingIcon = if (searchQuery.isNotEmpty()) {
              {
                IconButton(onClick = { searchQuery = "" }) {
                  Icon(Icons.Filled.Close, contentDescription = "مسح البحث")
                }
              }
            } else {
              null
            },
            singleLine = true,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier
              .weight(1f)
              .testTag("reciters_search_input"),
          )
          if (mushafHasOwnReciters && !isListeningOtherRiwaya && onOpenOtherRiwaya != null) {
            OutlinedButton(
              onClick = onOpenOtherRiwaya,
              shape = RoundedCornerShape(12.dp),
              contentPadding = PaddingValues(horizontal = 10.dp, vertical = 12.dp),
              modifier = Modifier
                .minimumInteractiveComponentSize()
                .testTag("open_other_riwaya_entry_button"),
            ) {
              Text("قراءة أخرى", maxLines = 1)
            }
          }
        }
        Spacer(Modifier.height(8.dp))
      }

      if (mode != AudioPickerSheetMode.RECITERS_ONLY) {
        // Range selection: Where recitation starts & ends
        Surface(
          shape = RoundedCornerShape(14.dp),
          color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
          modifier = Modifier.fillMaxWidth(),
        ) {
        Column(modifier = Modifier.padding(12.dp)) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text(
              text = "تحديد البداية والنهاية (من آية إلى آية)",
              style = MaterialTheme.typography.titleSmall,
              color = MaterialTheme.colorScheme.primary,
            )
            if (activeRange != null) {
              TextButton(
                onClick = onClearRange,
                modifier = Modifier.testTag("clear_recitation_range"),
              ) {
                Text("إلغاء النطاق")
              }
            }
          }

          Spacer(Modifier.height(8.dp))

          // Start Surah + Start Ayah
          RangeEndpointRow(
            label = "البداية:",
            surah = surahsById[startSurahId],
            surahId = startSurahId,
            ayahText = startAyahText,
            maxAyah = startMaxAyah,
            ayahInputTag = "range_start_ayah_input",
            enabled = timingSupported,
            onOpenSurahPicker = { pickingStartSurah = true },
            onOpenAyahGrid = { pickingStartAyah = true },
            onAyahTextChange = { startAyahText = it },
            onDecrementAyah = {
              val cur = (startAyahText.toIntOrNull() ?: 1).coerceIn(1, startMaxAyah)
              startAyahText = (cur - 1).coerceAtLeast(1).toString()
            },
            onIncrementAyah = {
              val cur = (startAyahText.toIntOrNull() ?: 1).coerceIn(1, startMaxAyah)
              startAyahText = (cur + 1).coerceAtMost(startMaxAyah).toString()
            },
          )

          Spacer(Modifier.height(8.dp))

          // End Surah + End Ayah
          RangeEndpointRow(
            label = "النهاية:",
            surah = surahsById[endSurahId],
            surahId = endSurahId,
            ayahText = endAyahText,
            maxAyah = endMaxAyah,
            ayahInputTag = "range_end_ayah_input",
            enabled = timingSupported,
            onOpenSurahPicker = { pickingEndSurah = true },
            onOpenAyahGrid = { pickingEndAyah = true },
            onAyahTextChange = { endAyahText = it },
            onDecrementAyah = {
              val cur = (endAyahText.toIntOrNull() ?: endMaxAyah).coerceIn(1, endMaxAyah)
              endAyahText = (cur - 1).coerceAtLeast(1).toString()
            },
            onIncrementAyah = {
              val cur = (endAyahText.toIntOrNull() ?: endMaxAyah).coerceIn(1, endMaxAyah)
              endAyahText = (cur + 1).coerceAtMost(endMaxAyah).toString()
            },
          )

          Spacer(Modifier.height(8.dp))

          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
              Icon(
                imageVector = Icons.Filled.Repeat,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp),
              )
              Spacer(Modifier.width(6.dp))
              Text("تكرار النطاق", style = MaterialTheme.typography.bodyMedium)
              Spacer(Modifier.width(6.dp))
              Switch(
                checked = loopRange,
                onCheckedChange = { if (timingSupported) loopRange = it },
                enabled = timingSupported,
                modifier = Modifier.testTag("range_loop_switch"),
              )
            }
          }

          Spacer(Modifier.height(6.dp))

          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            OutlinedButton(
              onClick = {
                val sAyah = (startAyahText.toIntOrNull() ?: 1).coerceIn(1, startMaxAyah)
                onPlayFromAyah(startSurahId, sAyah)
                onDismiss()
              },
              enabled = timingSupported,
              modifier = Modifier
                .weight(1f)
                .testTag("play_from_start_ayah_button"),
            ) {
              Text("ابدأ من البداية فقط", maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Button(
              onClick = {
                val sAyah = (startAyahText.toIntOrNull() ?: 1).coerceIn(1, startMaxAyah)
                val eAyah = (endAyahText.toIntOrNull() ?: endMaxAyah).coerceIn(1, endMaxAyah)
                onPlayRange(
                  RecitationRange(
                    startSurah = startSurahId,
                    startAyah = sAyah,
                    endSurah = endSurahId,
                    endAyah = eAyah,
                    loop = loopRange,
                  ),
                )
                onDismiss()
              },
              enabled = timingSupported,
              modifier = Modifier
                .weight(1.1f)
                .testTag("play_selected_range_button"),
            ) {
              Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(Modifier.width(4.dp))
              Text("تشغيل من - إلى", maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
          }
        }
      }
      }

      if (mode != AudioPickerSheetMode.AYAH_RANGE_ONLY) {
        if (mode == AudioPickerSheetMode.COMBINED) {
          Spacer(Modifier.height(10.dp))
        }

        if (!isPdfMode) {
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
              selected = !showAllCatalog,
              onClick = { showAllCatalog = false },
              label = { Text("القائمة المعتمدة (${filteredPrimary.size})") },
              modifier = Modifier.testTag("reciters_tab_primary"),
            )
            if (additionalReciters.isNotEmpty()) {
              FilterChip(
                selected = showAllCatalog,
                onClick = { showAllCatalog = true },
                label = { Text("جميع القراء (${filteredAll.size})") },
                modifier = Modifier.testTag("reciters_tab_all"),
              )
            }
          }
          Spacer(Modifier.height(6.dp))
        }

        when {
          isLoading -> {
            Box(
              modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
              contentAlignment = Alignment.Center,
            ) {
              CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
            }
          }

          errorMessage != null -> {
            Box(
              modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
              contentAlignment = Alignment.Center,
            ) {
              Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
              ) {
                Text(
                  text = errorMessage,
                  style = MaterialTheme.typography.bodyMedium,
                  color = MaterialTheme.colorScheme.error,
                  textAlign = TextAlign.Center,
                )
                if (onRetryLoad != null) {
                  OutlinedButton(onClick = onRetryLoad) {
                    Text("إعادة المحاولة")
                  }
                }
              }
            }
          }

          displayed.isEmpty() -> {
            Box(
              modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
              contentAlignment = Alignment.Center,
            ) {
              Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
              ) {
                Text(
                  text = if (searchQuery.isNotBlank()) {
                    "لا توجد نتائج مطابقة للبحث"
                  } else {
                    "لا يوجد قارئ متاح لهذه الرواية حاليًا"
                  },
                  style = MaterialTheme.typography.bodyMedium,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                  textAlign = TextAlign.Center,
                )
                if (searchQuery.isNotBlank()) {
                  TextButton(onClick = { searchQuery = "" }) {
                    Text("مسح البحث")
                  }
                } else if (onOpenOtherRiwaya != null) {
                  Button(
                    onClick = onOpenOtherRiwaya,
                    modifier = Modifier.testTag("listen_other_riwaya_empty_button"),
                  ) {
                    Icon(Icons.Filled.GraphicEq, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("الاستماع بقراءة أخرى")
                  }
                }
              }
            }
          }

          else -> {
            LazyColumn(
              modifier = Modifier.weight(1f),
              contentPadding = PaddingValues(bottom = 24.dp),
            ) {
              items(displayed, key = { "${it.orderIndex}_${it.reciterId ?: it.key}" }, contentType = { "reciter_row" }) { reciter ->
                val isSelected = activeReciter?.reciterId != null &&
                  activeReciter.reciterId == reciter.reciterId &&
                  activeReciter.riwayaId == reciter.riwayaId &&
                  reciter.isPlayable
                ReciterPickerRow(
                  reciter = reciter,
                  isSelected = isSelected,
                  downloadedSurahsCount = reciterSummaries[reciter.key]?.downloadedCount ?: 0,
                  onSelectReciter = onSelectReciter,
                  onSelectReciterStyle = onSelectReciterStyle,
                  onOpenReciterDownloads = onOpenReciterDownloads,
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
              }
            }
          }
        }
      }
    }
  }

  if (pickingStartSurah) {
    SearchableSurahPickerDialog(
      title = "اختر سورة البداية",
      surahs = surahs,
      selectedSurahId = startSurahId,
      onSelect = { s ->
        startSurahId = s.id
        startAyahText = "1"
        if (endSurahId < s.id) {
          endSurahId = s.id
          endAyahText = s.versesCount.toString()
        }
        pickingStartSurah = false
      },
      onDismiss = { pickingStartSurah = false },
    )
  }

  if (pickingEndSurah) {
    SearchableSurahPickerDialog(
      title = "اختر سورة النهاية",
      surahs = surahs,
      selectedSurahId = endSurahId,
      onSelect = { s ->
        endSurahId = s.id
        endAyahText = s.versesCount.toString()
        pickingEndSurah = false
      },
      onDismiss = { pickingEndSurah = false },
    )
  }

  if (pickingStartAyah) {
    AyahGridPickerDialog(
      title = "اختر آية البداية — ${surahsById[startSurahId]?.nameArabic ?: ""}",
      versesCount = startMaxAyah,
      selectedAyah = (startAyahText.toIntOrNull() ?: 1).coerceIn(1, startMaxAyah),
      onSelect = { ayah ->
        startAyahText = ayah.toString()
        if (endSurahId == startSurahId && (endAyahText.toIntOrNull() ?: 1) < ayah) {
          endAyahText = endMaxAyah.toString()
        }
        pickingStartAyah = false
      },
      onDismiss = { pickingStartAyah = false },
    )
  }

  if (pickingEndAyah) {
    AyahGridPickerDialog(
      title = "اختر آية النهاية — ${surahsById[endSurahId]?.nameArabic ?: ""}",
      versesCount = endMaxAyah,
      selectedAyah = (endAyahText.toIntOrNull() ?: endMaxAyah).coerceIn(1, endMaxAyah),
      onSelect = { ayah ->
        endAyahText = ayah.toString()
        pickingEndAyah = false
      },
      onDismiss = { pickingEndAyah = false },
    )
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ReciterPickerRow(
  reciter: VerifiedReciter,
  isSelected: Boolean,
  downloadedSurahsCount: Int,
  onSelectReciter: (VerifiedReciter) -> Unit,
  onSelectReciterStyle: (VerifiedReciter, ReciterMoshafStyle) -> Unit,
  onOpenReciterDownloads: ((VerifiedReciter) -> Unit)? = null,
) {
  val enabled = reciter.isPlayable
  val isUntimedPdf = reciter.isPdfModeReciter && !reciter.hasAyahTiming
  Column(
    modifier = Modifier
      .fillMaxWidth()
      .alpha(if (enabled) 1f else 0.52f)
      .clickable(enabled = enabled) {
        onSelectReciter(reciter)
      }
      .padding(horizontal = 8.dp, vertical = 8.dp)
      .testTag("reciter_row_${reciter.orderIndex}"),
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .heightIn(min = 42.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Column(modifier = Modifier.weight(1f)) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          Text(
            text = reciter.displayName,
            style = MaterialTheme.typography.titleSmall,
            color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
          )
          if (downloadedSurahsCount > 0) {
            Surface(
              shape = RoundedCornerShape(8.dp),
              color = MaterialTheme.colorScheme.secondaryContainer,
            ) {
              Row(
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp),
              ) {
                Icon(
                  imageVector = Icons.Filled.OfflinePin,
                  contentDescription = null,
                  tint = MaterialTheme.colorScheme.primary,
                  modifier = Modifier.size(12.dp),
                )
                Text(
                  text = "$downloadedSurahsCount سورة",
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.onSecondaryContainer,
                )
              }
            }
          }
        }
        if (isUntimedPdf) {
          val subMeta = buildString {
            if (reciter.riwayaName.isNotBlank()) append("${reciter.riwayaName} • ")
            append("${reciter.availableSurahs.size} سورة")
          }
          Text(
            text = subMeta,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          Text(
            text = "تلاوة سورة كاملة (بدون تحديد آيات)",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.secondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        } else {
          Text(
            text = reciter.statusNote,
            style = MaterialTheme.typography.labelSmall,
            color = if (reciter.status == ReciterMatchStatus.VERIFIED) {
              MaterialTheme.colorScheme.onSurfaceVariant
            } else {
              MaterialTheme.colorScheme.error
            },
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }

      Spacer(Modifier.width(8.dp))

      if (enabled && onOpenReciterDownloads != null) {
        IconButton(
          onClick = { onOpenReciterDownloads(reciter) },
          modifier = Modifier
            .minimumInteractiveComponentSize()
            .testTag("reciter_picker_download_${reciter.orderIndex}"),
        ) {
          Icon(
            imageVector = Icons.Filled.Download,
            contentDescription = "تحميل سور ${reciter.displayName}",
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(20.dp),
          )
        }
      }

      if (isSelected) {
        Surface(
          shape = RoundedCornerShape(10.dp),
          color = MaterialTheme.colorScheme.primaryContainer,
        ) {
          Icon(
            imageVector = Icons.Filled.Check,
            contentDescription = "القارئ المختار",
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier
              .padding(5.dp)
              .size(16.dp),
          )
        }
      } else if (!enabled) {
        Icon(
          imageVector = Icons.Filled.ErrorOutline,
          contentDescription = "غير متاح",
          tint = MaterialTheme.colorScheme.error,
          modifier = Modifier.size(18.dp),
        )
      }
    }

    val stylesToShow = reciter.availableStyles.filter { it.moshafName.isNotBlank() }
    if (enabled && stylesToShow.isNotEmpty()) {
      Spacer(Modifier.height(4.dp))
      FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
      ) {
        stylesToShow.forEach { style ->
          val isStyleSelected = reciter.moshafId == style.moshafId
          FilterChip(
            selected = isStyleSelected,
            onClick = {
              if (stylesToShow.size > 1) {
                onSelectReciterStyle(reciter, style)
              } else {
                onSelectReciter(reciter)
              }
            },
            label = {
              Text(
                text = style.moshafName,
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            },
            modifier = Modifier.testTag("reciter_style_${reciter.reciterId}_${style.moshafId}"),
          )
        }
      }
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OtherRiwayaChooserSheet(
  state: OtherRiwayaChooserUiState,
  activeReciter: VerifiedReciter?,
  reciterSummaries: Map<String, ReciterStorageSummary>,
  onRetryRiwayat: () -> Unit,
  onSelectRiwaya: (Mp3QuranRiwayaInfo) -> Unit,
  onRetryReciters: () -> Unit,
  onBackToRiwayat: () -> Unit,
  onSelectReciter: (VerifiedReciter) -> Unit,
  onSelectReciterStyle: (VerifiedReciter, ReciterMoshafStyle) -> Unit,
  onOpenReciterDownloads: (VerifiedReciter) -> Unit,
  onDismiss: () -> Unit,
) {
  val selectedRiwaya = state.selectedRiwaya
  BackHandler {
    if (selectedRiwaya != null) {
      onBackToRiwayat()
    } else {
      onDismiss()
    }
  }

  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  var riwayaQuery by remember { mutableStateOf("") }
  var reciterQuery by remember(selectedRiwaya?.id) { mutableStateOf("") }

  val filteredRiwayat = remember(state.availableRiwayat, riwayaQuery) {
    if (riwayaQuery.isBlank()) {
      state.availableRiwayat
    } else {
      state.availableRiwayat.filter { AudioRepository.matchesReciterSearchQuery(it.name, riwayaQuery) }
    }
  }

  val filteredReciters = remember(state.reciters, reciterQuery) {
    if (reciterQuery.isBlank()) {
      state.reciters
    } else {
      state.reciters.filter { AudioRepository.matchesReciterSearchQuery(it.displayName, reciterQuery) }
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
        .fillMaxHeight(0.9f)
        .padding(horizontal = 16.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Row(
          modifier = Modifier.weight(1f),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          if (selectedRiwaya != null) {
            IconButton(
              onClick = onBackToRiwayat,
              modifier = Modifier
                .minimumInteractiveComponentSize()
                .testTag("other_riwaya_back_button"),
            ) {
              Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = "رجوع للروايات",
                tint = MaterialTheme.colorScheme.primary,
              )
            }
          }
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = if (selectedRiwaya == null) {
                "الاستماع بقراءة أخرى"
              } else {
                selectedRiwaya.name
              },
              style = MaterialTheme.typography.titleLarge,
              color = MaterialTheme.colorScheme.primary,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
            Text(
              text = if (selectedRiwaya == null) {
                "اختر الرواية أولاً دون تغيير المصحف المفتوح"
              } else {
                "اختر القارئ من رواية ${selectedRiwaya.name}"
              },
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }
        IconButton(onClick = onDismiss) {
          Icon(Icons.Filled.Close, contentDescription = "إغلاق")
        }
      }

      Spacer(Modifier.height(8.dp))

      if (selectedRiwaya == null) {
        OutlinedTextField(
          value = riwayaQuery,
          onValueChange = { riwayaQuery = it },
          placeholder = { Text("ابحث عن رواية...") },
          leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
          trailingIcon = if (riwayaQuery.isNotEmpty()) {
            {
              IconButton(onClick = { riwayaQuery = "" }) {
                Icon(Icons.Filled.Close, contentDescription = "مسح البحث")
              }
            }
          } else {
            null
          },
          singleLine = true,
          shape = RoundedCornerShape(12.dp),
          modifier = Modifier
            .fillMaxWidth()
            .testTag("other_riwaya_search_input"),
        )
        Spacer(Modifier.height(8.dp))

        when {
          state.riwayatLoading -> {
            Box(
              modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
              contentAlignment = Alignment.Center,
            ) {
              CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
            }
          }

          state.riwayatError != null -> {
            Box(
              modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
              contentAlignment = Alignment.Center,
            ) {
              Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
              ) {
                Text(
                  text = state.riwayatError,
                  style = MaterialTheme.typography.bodyMedium,
                  color = MaterialTheme.colorScheme.error,
                  textAlign = TextAlign.Center,
                )
                OutlinedButton(onClick = onRetryRiwayat) {
                  Text("إعادة المحاولة")
                }
              }
            }
          }

          filteredRiwayat.isEmpty() -> {
            Box(
              modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
              contentAlignment = Alignment.Center,
            ) {
              Text(
                text = if (riwayaQuery.isNotBlank()) "لا توجد روايات مطابقة للبحث" else "لا توجد روايات متاحة حاليًا",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }

          else -> {
            LazyColumn(
              modifier = Modifier.weight(1f),
              contentPadding = PaddingValues(bottom = 24.dp),
            ) {
              items(filteredRiwayat, key = { it.id }) { item ->
                val isCurrentRiwaya = activeReciter?.riwayaId == item.id
                Row(
                  modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { onSelectRiwaya(item) }
                    .padding(horizontal = 10.dp, vertical = 14.dp)
                    .testTag("other_riwaya_item_${item.id}"),
                  horizontalArrangement = Arrangement.SpaceBetween,
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  Text(
                    text = item.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = if (isCurrentRiwaya) FontWeight.Bold else FontWeight.Normal,
                    color = if (isCurrentRiwaya) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                  )
                  if (isCurrentRiwaya) {
                    Icon(
                      imageVector = Icons.Filled.Check,
                      contentDescription = "الرواية الحالية",
                      tint = MaterialTheme.colorScheme.primary,
                      modifier = Modifier.size(18.dp),
                    )
                  }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
              }
            }
          }
        }
      } else {
        OutlinedTextField(
          value = reciterQuery,
          onValueChange = { reciterQuery = it },
          placeholder = { Text("ابحث عن قارئ...") },
          leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
          trailingIcon = if (reciterQuery.isNotEmpty()) {
            {
              IconButton(onClick = { reciterQuery = "" }) {
                Icon(Icons.Filled.Close, contentDescription = "مسح البحث")
              }
            }
          } else {
            null
          },
          singleLine = true,
          shape = RoundedCornerShape(12.dp),
          modifier = Modifier
            .fillMaxWidth()
            .testTag("other_riwaya_reciter_search_input"),
        )
        Spacer(Modifier.height(8.dp))

        when {
          state.recitersLoading -> {
            Box(
              modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
              contentAlignment = Alignment.Center,
            ) {
              CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
            }
          }

          state.recitersError != null -> {
            Box(
              modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
              contentAlignment = Alignment.Center,
            ) {
              Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
              ) {
                Text(
                  text = state.recitersError,
                  style = MaterialTheme.typography.bodyMedium,
                  color = MaterialTheme.colorScheme.error,
                  textAlign = TextAlign.Center,
                )
                OutlinedButton(onClick = onRetryReciters) {
                  Text("إعادة المحاولة")
                }
              }
            }
          }

          filteredReciters.isEmpty() -> {
            Box(
              modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
              contentAlignment = Alignment.Center,
            ) {
              Text(
                text = if (reciterQuery.isNotBlank()) "لا توجد نتائج مطابقة" else "لا يوجد قراء لهذه الرواية",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }

          else -> {
            LazyColumn(
              modifier = Modifier.weight(1f),
              contentPadding = PaddingValues(bottom = 24.dp),
            ) {
              items(filteredReciters, key = { "${it.orderIndex}_${it.reciterId ?: it.key}" }) { reciter ->
                val isSelected = activeReciter?.reciterId != null &&
                  activeReciter.reciterId == reciter.reciterId &&
                  activeReciter.riwayaId == reciter.riwayaId &&
                  reciter.isPlayable
                ReciterPickerRow(
                  reciter = reciter,
                  isSelected = isSelected,
                  downloadedSurahsCount = reciterSummaries[reciter.key]?.downloadedCount ?: 0,
                  onSelectReciter = onSelectReciter,
                  onSelectReciterStyle = onSelectReciterStyle,
                  onOpenReciterDownloads = onOpenReciterDownloads,
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
              }
            }
          }
        }
      }
    }
  }
}

@Composable
internal fun RangeEndpointRow(
  label: String,
  surah: SurahMeta?,
  surahId: Int,
  ayahText: String,
  maxAyah: Int,
  ayahInputTag: String,
  enabled: Boolean = true,
  onOpenSurahPicker: () -> Unit,
  onOpenAyahGrid: () -> Unit,
  onAyahTextChange: (String) -> Unit,
  onDecrementAyah: () -> Unit,
  onIncrementAyah: () -> Unit,
) {
  Column(modifier = Modifier.fillMaxWidth()) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Text(
        text = label,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.width(46.dp),
      )

      OutlinedButton(
        onClick = onOpenSurahPicker,
        enabled = enabled,
        shape = RoundedCornerShape(10.dp),
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
        modifier = Modifier.weight(1.25f),
      ) {
        Text(
          text = surah?.let { "${it.id}. ${it.nameArabic}" } ?: "سورة $surahId",
          style = MaterialTheme.typography.bodyMedium.copy(fontFamily = AmiriFontFamily),
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.weight(1f),
        )
        Icon(Icons.Filled.ArrowDropDown, contentDescription = null, modifier = Modifier.size(18.dp))
      }

      // Ayah picker & stepper
      Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)),
        modifier = Modifier.weight(1.05f),
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
          modifier = Modifier.padding(horizontal = 2.dp),
        ) {
          IconButton(onClick = onDecrementAyah, enabled = enabled, modifier = Modifier.size(32.dp)) {
            Icon(Icons.Filled.Remove, contentDescription = "إنقاص رقم الآية", modifier = Modifier.size(16.dp))
          }
          Text(
            text = "آية ${ayahText.ifBlank { "1" }}",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier
              .clip(RoundedCornerShape(6.dp))
              .clickable(enabled = enabled, onClick = onOpenAyahGrid)
              .padding(horizontal = 6.dp, vertical = 6.dp),
          )
          IconButton(onClick = onIncrementAyah, enabled = enabled, modifier = Modifier.size(32.dp)) {
            Icon(Icons.Filled.Add, contentDescription = "زيادة رقم الآية", modifier = Modifier.size(16.dp))
          }
        }
      }
    }

    Spacer(Modifier.height(4.dp))
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(start = 54.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      OutlinedTextField(
        value = ayahText,
        onValueChange = { v -> onAyahTextChange(v.filter { it.isDigit() }) },
        enabled = enabled,
        label = { Text("أو اكتب رقم الآية (١-$maxAyah)") },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        modifier = Modifier
          .weight(1f)
          .testTag(ayahInputTag),
      )
      TextButton(onClick = onOpenAyahGrid, enabled = enabled) {
        Text("قائمة الآيات")
      }
    }
  }
}

@Composable
internal fun SearchableSurahPickerDialog(
  title: String,
  surahs: List<SurahMeta>,
  selectedSurahId: Int,
  onSelect: (SurahMeta) -> Unit,
  onDismiss: () -> Unit,
) {
  var query by remember { mutableStateOf("") }
  val filtered = remember(surahs, query) {
    val q = query.trim()
    if (q.isBlank()) {
      surahs
    } else {
      surahs.filter { s ->
        s.nameArabic.contains(q, ignoreCase = true) || s.id.toString() == q
      }
    }
  }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(title, style = MaterialTheme.typography.titleMedium) },
    text = {
      Column(modifier = Modifier.fillMaxWidth()) {
        OutlinedTextField(
          value = query,
          onValueChange = { query = it },
          placeholder = { Text("ابحث باسم السورة أو رقمها") },
          leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
          singleLine = true,
          modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(8.dp))
        LazyColumn(modifier = Modifier.heightIn(max = 320.dp)) {
          items(filtered, key = { it.id }, contentType = { "surah_picker_row" }) { surah ->
            val selected = surah.id == selectedSurahId
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .clickable { onSelect(surah) }
                .padding(horizontal = 8.dp, vertical = 10.dp),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Text(
                text = "${surah.id}. سورة ${surah.nameArabic}",
                style = MaterialTheme.typography.titleSmall.copy(fontFamily = AmiriFontFamily),
                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
              )
              Text(
                text = "${surah.versesCount} آية",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))
          }
        }
      }
    },
    confirmButton = {
      TextButton(onClick = onDismiss) {
        Text("إلغاء")
      }
    },
  )
}

@Composable
internal fun AyahGridPickerDialog(
  title: String,
  versesCount: Int,
  selectedAyah: Int,
  onSelect: (Int) -> Unit,
  onDismiss: () -> Unit,
) {
  val ayahs = remember(versesCount) { (1..versesCount.coerceAtLeast(1)).toList() }
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(title, style = MaterialTheme.typography.titleMedium) },
    text = {
      LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 54.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier
          .fillMaxWidth()
          .heightIn(max = 320.dp),
      ) {
        items(ayahs, key = { it }, contentType = { "ayah_grid_cell" }) { num ->
          val isSelected = num == selectedAyah
          Surface(
            shape = RoundedCornerShape(10.dp),
            color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
            modifier = Modifier
              .clip(RoundedCornerShape(10.dp))
              .clickable { onSelect(num) },
          ) {
            Text(
              text = num.toString(),
              textAlign = TextAlign.Center,
              style = MaterialTheme.typography.labelLarge,
              color = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
              modifier = Modifier.padding(vertical = 10.dp),
            )
          }
        }
      }
    },
    confirmButton = {
      TextButton(onClick = onDismiss) {
        Text("إغلاق")
      }
    },
  )
}
