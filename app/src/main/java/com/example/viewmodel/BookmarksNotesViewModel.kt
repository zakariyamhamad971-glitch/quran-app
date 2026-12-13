package com.example.viewmodel

import android.app.Application
import androidx.compose.runtime.Immutable
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.adhkar.AdhkarSearchNormalizer
import com.example.data.bookmarks.BookmarkColorTag
import com.example.data.bookmarks.BookmarkNoteEntry
import com.example.data.bookmarks.BookmarkNotesPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

@Immutable
data class BookmarksNotesUiState(
  val isLoaded: Boolean = false,
  val allEntries: List<BookmarkNoteEntry> = emptyList(),
  val filteredEntries: List<BookmarkNoteEntry> = emptyList(),
  val searchQuery: String = "",
  val selectedColorFilter: BookmarkColorTag? = null,
  val verseSnippetsByKey: Map<String, String> = emptyMap(),
  val pendingUndoEntry: BookmarkNoteEntry? = null,
  val undoEventId: Long = 0L,
)

class BookmarksNotesViewModel @JvmOverloads constructor(
  application: Application,
  private val preferences: BookmarkNotesPreferences = BookmarkNotesPreferences(application),
) : AndroidViewModel(application) {

  private val searchQueryState = MutableStateFlow("")
  private val colorFilterState = MutableStateFlow<BookmarkColorTag?>(null)
  private val verseSnippetsState = MutableStateFlow<Map<String, String>>(emptyMap())
  private val pendingUndoEntryState = MutableStateFlow<BookmarkNoteEntry?>(null)
  private val undoEventIdState = MutableStateFlow(0L)
  private val prefsMutex = Mutex()
  private val attemptedSnippetKeys = HashSet<String>()
  private var verseSnippetProvider: (suspend (String, Int) -> String?)? = null

  private val filtersFlow = combine(searchQueryState, colorFilterState) { q, color -> q to color }
  private val undoFlow = combine(pendingUndoEntryState, undoEventIdState) { entry, id -> entry to id }

  val uiState: StateFlow<BookmarksNotesUiState> = combine(
    preferences.entriesFlow,
    filtersFlow,
    verseSnippetsState,
    undoFlow,
  ) { entries, (query, colorFilter), snippets, (pendingUndo, undoId) ->
    val filtered = filterEntries(
      entries = entries,
      rawQuery = query,
      colorFilter = colorFilter,
      snippetsByKey = snippets,
    )
    BookmarksNotesUiState(
      isLoaded = true,
      allEntries = entries,
      filteredEntries = filtered,
      searchQuery = query,
      selectedColorFilter = colorFilter,
      verseSnippetsByKey = snippets,
      pendingUndoEntry = pendingUndo,
      undoEventId = undoId,
    )
  }.stateIn(
    scope = viewModelScope,
    started = SharingStarted.Eagerly,
    initialValue = BookmarksNotesUiState(),
  )

  init {
    viewModelScope.launch {
      preferences.entriesFlow.collect { entries ->
        loadMissingSnippets(entries)
      }
    }
  }

  fun attachVerseSnippetProvider(provider: suspend (verseKey: String, hintPageNumber: Int) -> String?) {
    verseSnippetProvider = provider
    val current = uiState.value.allEntries
    if (current.isNotEmpty()) {
      viewModelScope.launch {
        loadMissingSnippets(current)
      }
    }
  }

  private suspend fun loadMissingSnippets(entries: List<BookmarkNoteEntry>) {
    val provider = verseSnippetProvider ?: return
    val toLoad = entries.mapNotNull { entry ->
      val key = entry.verseKey ?: return@mapNotNull null
      if (attemptedSnippetKeys.contains(key) || verseSnippetsState.value.containsKey(key)) {
        null
      } else {
        key to entry.pageNumber
      }
    }.distinctBy { it.first }
    if (toLoad.isEmpty()) return

    val loaded = withContext(Dispatchers.IO) {
      val map = LinkedHashMap<String, String>()
      for ((key, page) in toLoad) {
        attemptedSnippetKeys.add(key)
        val text = runCatching { provider(key, page) }.getOrNull()?.trim()
        if (!text.isNullOrBlank()) {
          map[key] = text
        }
      }
      map
    }
    if (loaded.isNotEmpty()) {
      verseSnippetsState.update { it + loaded }
    }
  }

  fun setSearchQuery(query: String) {
    searchQueryState.value = query
  }

  fun setColorFilter(color: BookmarkColorTag?) {
    colorFilterState.value = if (colorFilterState.value == color) null else color
  }

  fun findExistingEntry(
    mushafKey: String,
    surahId: Int,
    ayahNumber: Int,
    pageNumber: Int,
  ): BookmarkNoteEntry? {
    val id = BookmarkNoteEntry.buildDeterministicId(
      mushafKey = mushafKey,
      surahId = surahId,
      ayahNumber = ayahNumber,
      pageNumber = pageNumber,
    )
    return uiState.value.allEntries.firstOrNull { it.id == id }
  }

  fun saveBookmarkNote(
    surahId: Int,
    surahNameAr: String,
    ayahNumber: Int,
    pageNumber: Int,
    mushafKey: String,
    mushafId: String,
    mushafIsPdf: Boolean,
    mushafLabel: String,
    noteText: String,
    colorTag: BookmarkColorTag,
    nowEpochMs: Long = System.currentTimeMillis(),
  ) {
    val id = BookmarkNoteEntry.buildDeterministicId(
      mushafKey = mushafKey,
      surahId = surahId,
      ayahNumber = ayahNumber,
      pageNumber = pageNumber,
    )
    val entry = BookmarkNoteEntry(
      id = id,
      surahId = surahId,
      surahNameAr = surahNameAr,
      ayahNumber = ayahNumber,
      pageNumber = pageNumber,
      mushafKey = mushafKey,
      mushafId = mushafId,
      mushafIsPdf = mushafIsPdf,
      mushafLabel = mushafLabel,
      createdEpochMs = nowEpochMs,
      updatedEpochMs = nowEpochMs,
      noteText = noteText.trim(),
      colorTag = colorTag,
    )
    viewModelScope.launch {
      prefsMutex.withLock {
        preferences.upsertEntry(entry)
      }
    }
  }

  fun updateEntryNoteAndColor(
    id: String,
    noteText: String,
    colorTag: BookmarkColorTag,
  ) {
    viewModelScope.launch {
      prefsMutex.withLock {
        preferences.updateNoteAndColor(
          id = id,
          noteText = noteText,
          colorTag = colorTag,
        )
      }
    }
  }

  fun deleteEntryWithUndo(entry: BookmarkNoteEntry) {
    viewModelScope.launch {
      val removed = prefsMutex.withLock {
        preferences.deleteEntryById(entry.id)
      } ?: entry
      pendingUndoEntryState.value = removed
      undoEventIdState.update { it + 1L }
    }
  }

  fun undoLastDelete() {
    val toRestore = pendingUndoEntryState.value ?: return
    pendingUndoEntryState.value = null
    viewModelScope.launch {
      prefsMutex.withLock {
        preferences.restoreEntry(toRestore)
      }
    }
  }

  fun clearPendingUndo() {
    pendingUndoEntryState.value = null
  }

  companion object {
    internal fun filterEntries(
      entries: List<BookmarkNoteEntry>,
      rawQuery: String,
      colorFilter: BookmarkColorTag?,
      snippetsByKey: Map<String, String> = emptyMap(),
    ): List<BookmarkNoteEntry> {
      val normQuery = AdhkarSearchNormalizer.normalizeForSearch(rawQuery)
      return entries.filter { entry ->
        if (colorFilter != null && entry.colorTag != colorFilter) {
          return@filter false
        }
        if (normQuery.isEmpty()) return@filter true

        val noteMatch = AdhkarSearchNormalizer.normalizeForSearch(entry.noteText).contains(normQuery)
        val surahMatch = AdhkarSearchNormalizer.normalizeForSearch(entry.surahNameAr).contains(normQuery)
        val mushafMatch = AdhkarSearchNormalizer.normalizeForSearch(entry.mushafLabel).contains(normQuery)
        val snippetMatch = entry.verseKey?.let { key ->
          snippetsByKey[key]?.let { AdhkarSearchNormalizer.normalizeForSearch(it).contains(normQuery) }
        } == true
        val numberMatch = entry.pageNumber.toString().contains(rawQuery.trim()) ||
          (entry.ayahNumber > 0 && entry.ayahNumber.toString().contains(rawQuery.trim()))

        noteMatch || surahMatch || mushafMatch || snippetMatch || numberMatch
      }
    }
  }
}
