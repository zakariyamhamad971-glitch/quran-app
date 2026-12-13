package com.example.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material3.AlertDialog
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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.example.data.bookmarks.BookmarkColorTag
import com.example.data.bookmarks.BookmarkNoteEntry
import com.example.data.prayer.PrayerFormatters
import com.example.ui.theme.AmiriFontFamily
import com.example.viewmodel.BookmarksNotesUiState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BookmarksNotesScreen(
  uiState: BookmarksNotesUiState,
  onBack: () -> Unit,
  onSearchQueryChange: (String) -> Unit,
  onSelectColorFilter: (BookmarkColorTag?) -> Unit,
  onOpenBookmark: (BookmarkNoteEntry) -> Unit,
  onUpdateBookmarkNote: (id: String, noteText: String, colorTag: BookmarkColorTag) -> Unit,
  onDeleteBookmarkWithUndo: (BookmarkNoteEntry) -> Unit,
  onUndoDelete: () -> Unit,
  onClearPendingUndo: () -> Unit,
  modifier: Modifier = Modifier,
) {
  BackHandler { onBack() }

  val snackbarHostState = remember { SnackbarHostState() }
  var editingEntry by remember { mutableStateOf<BookmarkNoteEntry?>(null) }

  LaunchedEffect(uiState.undoEventId) {
    val eventId = uiState.undoEventId
    val deleted = uiState.pendingUndoEntry
    if (eventId > 0L && deleted != null) {
      snackbarHostState.currentSnackbarData?.dismiss()
      val result = snackbarHostState.showSnackbar(
        message = "تم حذف العلامة",
        actionLabel = "تراجع",
        duration = SnackbarDuration.Short,
      )
      if (result == SnackbarResult.ActionPerformed) {
        onUndoDelete()
      } else {
        onClearPendingUndo()
      }
    }
  }

  CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
    Scaffold(
      modifier = modifier
        .fillMaxSize()
        .testTag("bookmarks_notes_screen"),
      containerColor = MaterialTheme.colorScheme.background,
      contentWindowInsets = WindowInsets(0, 0, 0, 0),
      snackbarHost = {
        SnackbarHost(
          hostState = snackbarHostState,
          modifier = Modifier.windowInsetsPadding(WindowInsets.navigationBars),
        )
      },
      topBar = {
        CenterAlignedTopAppBar(
          title = {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
              Text(
                text = "علاماتي وملاحظاتي",
                style = MaterialTheme.typography.titleLarge.copy(
                  fontFamily = AmiriFontFamily,
                  fontWeight = FontWeight.Bold,
                ),
              )
              if (uiState.allEntries.isNotEmpty()) {
                Text(
                  text = "${PrayerFormatters.toArabicIndicDigits(uiState.allEntries.size)} علامة",
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            }
          },
          navigationIcon = {
            IconButton(
              onClick = onBack,
              modifier = Modifier
                .minimumInteractiveComponentSize()
                .testTag("bookmarks_back_btn"),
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
        Column(
          modifier = Modifier
            .widthIn(max = 640.dp)
            .fillMaxSize(),
        ) {
          OutlinedTextField(
            value = uiState.searchQuery,
            onValueChange = onSearchQueryChange,
            placeholder = { Text("ابحث في الملاحظات أو السور...") },
            leadingIcon = {
              Icon(
                imageVector = Icons.Filled.Search,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
              )
            },
            trailingIcon = {
              if (uiState.searchQuery.isNotEmpty()) {
                IconButton(
                  onClick = { onSearchQueryChange("") },
                  modifier = Modifier.minimumInteractiveComponentSize(),
                ) {
                  Icon(
                    imageVector = Icons.Filled.Clear,
                    contentDescription = "مسح البحث",
                  )
                }
              }
            },
            singleLine = true,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 16.dp, vertical = 6.dp)
              .testTag("bookmarks_search_input"),
          )

          Row(
            modifier = Modifier
              .fillMaxWidth()
              .horizontalScroll(rememberScrollState())
              .padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            FilterChip(
              selected = uiState.selectedColorFilter == null,
              onClick = { onSelectColorFilter(null) },
              label = { Text("الكل") },
              modifier = Modifier
                .heightIn(min = 40.dp)
                .testTag("bookmarks_filter_all"),
            )
            BookmarkColorTag.entries.forEach { tag ->
              val tagColor = Color(tag.colorArgb)
              val isSelected = uiState.selectedColorFilter == tag
              FilterChip(
                selected = isSelected,
                onClick = { onSelectColorFilter(tag) },
                leadingIcon = {
                  Box(
                    modifier = Modifier
                      .size(12.dp)
                      .clip(CircleShape)
                      .background(tagColor),
                  )
                },
                label = { Text(tag.labelAr) },
                colors = FilterChipDefaults.filterChipColors(
                  selectedContainerColor = tagColor.copy(alpha = 0.18f),
                ),
                modifier = Modifier
                  .heightIn(min = 40.dp)
                  .testTag("bookmarks_filter_${tag.id}"),
              )
            }
          }

          if (uiState.filteredEntries.isEmpty()) {
            Box(
              modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
              contentAlignment = Alignment.Center,
            ) {
              Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
              ) {
                Surface(
                  shape = CircleShape,
                  color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f),
                  modifier = Modifier.size(64.dp),
                ) {
                  Box(contentAlignment = Alignment.Center) {
                    Icon(
                      imageVector = Icons.Outlined.BookmarkBorder,
                      contentDescription = null,
                      tint = MaterialTheme.colorScheme.primary,
                      modifier = Modifier.size(30.dp),
                    )
                  }
                }
                Text(
                  text = if (uiState.allEntries.isEmpty()) {
                    "لا توجد علامات أو ملاحظات محفوظة بعد"
                  } else {
                    "لا توجد نتائج مطابقة للبحث"
                  },
                  style = MaterialTheme.typography.titleMedium.copy(
                    fontFamily = AmiriFontFamily,
                    fontWeight = FontWeight.Bold,
                  ),
                  textAlign = TextAlign.Center,
                )
                Text(
                  text = if (uiState.allEntries.isEmpty()) {
                    "أثناء القراءة، اضغط مطولاً على أي آية أو استخدم زر العلامة في الشريط العلوي لحفظ علامة أو ملاحظة."
                  } else {
                    "جرّب تغيير نص البحث أو إزالة فلتر اللون."
                  },
                  style = MaterialTheme.typography.bodyMedium,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                  textAlign = TextAlign.Center,
                )
              }
            }
          } else {
            LazyColumn(
              modifier = Modifier.fillMaxSize(),
              contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
              verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
              items(
                items = uiState.filteredEntries,
                key = { it.id },
              ) { entry ->
                val snippet = entry.verseKey?.let { uiState.verseSnippetsByKey[it] }
                BookmarkNoteCard(
                  entry = entry,
                  verseSnippet = snippet,
                  onClick = { onOpenBookmark(entry) },
                  onEdit = { editingEntry = entry },
                  onDelete = { onDeleteBookmarkWithUndo(entry) },
                )
              }
            }
          }
        }
      }
    }
  }

  editingEntry?.let { entry ->
    val title = formatBookmarkLocationTitle(entry)
    BookmarkNoteEditorDialog(
      title = title,
      subtitle = entry.mushafLabel,
      initialNoteText = entry.noteText,
      initialColorTag = entry.colorTag,
      confirmButtonLabel = "حفظ التعديل",
      onDismiss = { editingEntry = null },
      onSave = { noteText, colorTag ->
        onUpdateBookmarkNote(entry.id, noteText, colorTag)
        editingEntry = null
      },
    )
  }
}

@Composable
private fun BookmarkNoteCard(
  entry: BookmarkNoteEntry,
  verseSnippet: String?,
  onClick: () -> Unit,
  onEdit: () -> Unit,
  onDelete: () -> Unit,
) {
  val accentColor = Color(entry.colorTag.colorArgb)
  val formattedDate = remember(entry.updatedEpochMs) {
    SimpleDateFormat("d MMMM yyyy", Locale.forLanguageTag("ar")).format(Date(entry.updatedEpochMs))
  }

  Card(
    shape = RoundedCornerShape(18.dp),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(1.dp, accentColor.copy(alpha = 0.45f)),
    elevation = CardDefaults.cardElevation(defaultElevation = 1.5.dp),
    modifier = Modifier
      .fillMaxWidth()
      .clip(RoundedCornerShape(18.dp))
      .clickable(onClick = onClick)
      .testTag("bookmark_note_card_${entry.id}"),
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
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          modifier = Modifier.weight(1f),
        ) {
          Box(
            modifier = Modifier
              .size(12.dp)
              .clip(CircleShape)
              .background(accentColor),
          )
          Icon(
            imageVector = Icons.Filled.Bookmark,
            contentDescription = null,
            tint = accentColor,
            modifier = Modifier.size(18.dp),
          )
          Text(
            text = formatBookmarkLocationTitle(entry),
            style = MaterialTheme.typography.titleMedium.copy(
              fontFamily = AmiriFontFamily,
              fontWeight = FontWeight.Bold,
            ),
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
          IconButton(
            onClick = onEdit,
            modifier = Modifier
              .minimumInteractiveComponentSize()
              .testTag("bookmark_edit_${entry.id}"),
          ) {
            Icon(
              imageVector = Icons.Filled.Edit,
              contentDescription = "تعديل الملاحظة",
              tint = MaterialTheme.colorScheme.primary,
              modifier = Modifier.size(19.dp),
            )
          }
          IconButton(
            onClick = onDelete,
            modifier = Modifier
              .minimumInteractiveComponentSize()
              .testTag("bookmark_delete_${entry.id}"),
          ) {
            Icon(
              imageVector = Icons.Filled.DeleteOutline,
              contentDescription = "حذف العلامة",
              tint = MaterialTheme.colorScheme.error,
              modifier = Modifier.size(19.dp),
            )
          }
        }
      }

      if (!verseSnippet.isNullOrBlank()) {
        Surface(
          shape = RoundedCornerShape(12.dp),
          color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Text(
            text = "﴿$verseSnippet﴾",
            style = MaterialTheme.typography.bodyLarge.copy(fontFamily = AmiriFontFamily),
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
          )
        }
      }

      if (entry.noteText.isNotBlank()) {
        Text(
          text = entry.noteText,
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurface,
          maxLines = 4,
          overflow = TextOverflow.Ellipsis,
        )
      }

      HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.14f))

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = "${entry.mushafLabel} • ص ${PrayerFormatters.toArabicIndicDigits(entry.pageNumber)}",
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.primary,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(8.dp))
        Text(
          text = formattedDate,
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }
  }
}

private fun formatBookmarkLocationTitle(entry: BookmarkNoteEntry): String {
  val surahLabel = entry.surahNameAr.takeIf { it.isNotBlank() }?.let { "سورة $it" }
  return when {
    surahLabel != null && entry.ayahNumber > 0 ->
      "$surahLabel • آية ${PrayerFormatters.toArabicIndicDigits(entry.ayahNumber)}"
    surahLabel != null ->
      "$surahLabel • ص ${PrayerFormatters.toArabicIndicDigits(entry.pageNumber)}"
    else ->
      "صفحة ${PrayerFormatters.toArabicIndicDigits(entry.pageNumber)}"
  }
}

@Composable
fun BookmarkNoteEditorDialog(
  title: String,
  subtitle: String,
  initialNoteText: String,
  initialColorTag: BookmarkColorTag,
  confirmButtonLabel: String = "حفظ",
  onDismiss: () -> Unit,
  onSave: (noteText: String, colorTag: BookmarkColorTag) -> Unit,
) {
  var noteText by remember(initialNoteText) { mutableStateOf(initialNoteText) }
  var selectedColor by remember(initialColorTag) { mutableStateOf(initialColorTag) }

  CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
    AlertDialog(
      onDismissRequest = onDismiss,
      title = {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
          Text(
            text = title,
            style = MaterialTheme.typography.titleLarge.copy(
              fontFamily = AmiriFontFamily,
              fontWeight = FontWeight.Bold,
            ),
          )
          if (subtitle.isNotBlank()) {
            Text(
              text = subtitle,
              style = MaterialTheme.typography.labelMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      },
      text = {
        Column(
          modifier = Modifier.fillMaxWidth(),
          verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          OutlinedTextField(
            value = noteText,
            onValueChange = { noteText = it },
            label = { Text("ملاحظة (اختياري)") },
            placeholder = { Text("اكتب تأملاً أو ملاحظة...") },
            minLines = 2,
            maxLines = 5,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
              .fillMaxWidth()
              .testTag("bookmark_note_editor_input"),
          )

          Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
              text = "لون العلامة",
              style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(10.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              BookmarkColorTag.entries.forEach { tag ->
                val color = Color(tag.colorArgb)
                val selected = selectedColor == tag
                Box(
                  modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(color)
                    .then(
                      if (selected) {
                        Modifier.border(2.5.dp, MaterialTheme.colorScheme.onSurface, CircleShape)
                      } else {
                        Modifier
                      },
                    )
                    .clickable { selectedColor = tag }
                    .testTag("bookmark_color_option_${tag.id}"),
                  contentAlignment = Alignment.Center,
                ) {
                  if (selected) {
                    Icon(
                      imageVector = Icons.Filled.Check,
                      contentDescription = tag.labelAr,
                      tint = Color.White,
                      modifier = Modifier.size(18.dp),
                    )
                  }
                }
              }
            }
          }
        }
      },
      confirmButton = {
        Button(
          onClick = { onSave(noteText, selectedColor) },
          modifier = Modifier
            .heightIn(min = 48.dp)
            .testTag("bookmark_note_save_btn"),
        ) {
          Text(confirmButtonLabel)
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
