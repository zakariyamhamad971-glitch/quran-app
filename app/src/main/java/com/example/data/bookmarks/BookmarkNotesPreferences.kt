package com.example.data.bookmarks

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject

private val Context.bookmarkNotesDataStore: DataStore<Preferences> by preferencesDataStore(
  name = "qabasat_bookmark_notes_prefs",
  corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
)

class BookmarkNotesPreferences(private val context: Context) {

  private object Keys {
    val ENTRIES_JSON = stringPreferencesKey("bookmark_notes_entries_json")
  }

  val entriesFlow: Flow<List<BookmarkNoteEntry>> = context.bookmarkNotesDataStore.data.map { prefs ->
    decodeEntries(prefs[Keys.ENTRIES_JSON])
  }

  suspend fun upsertEntry(entry: BookmarkNoteEntry) {
    context.bookmarkNotesDataStore.edit { prefs ->
      val current = decodeEntries(prefs[Keys.ENTRIES_JSON]).toMutableList()
      val existingIdx = current.indexOfFirst { it.id == entry.id }
      if (existingIdx >= 0) {
        val existing = current[existingIdx]
        current[existingIdx] = entry.copy(
          createdEpochMs = existing.createdEpochMs,
        )
      } else {
        current += entry
      }
      prefs[Keys.ENTRIES_JSON] = encodeEntries(sortEntries(current))
    }
  }

  suspend fun updateNoteAndColor(
    id: String,
    noteText: String,
    colorTag: BookmarkColorTag,
    updatedAtEpochMs: Long = System.currentTimeMillis(),
  ) {
    val trimmed = noteText.trim()
    context.bookmarkNotesDataStore.edit { prefs ->
      val current = decodeEntries(prefs[Keys.ENTRIES_JSON]).toMutableList()
      val idx = current.indexOfFirst { it.id == id }
      if (idx >= 0) {
        current[idx] = current[idx].copy(
          noteText = trimmed,
          colorTag = colorTag,
          updatedEpochMs = updatedAtEpochMs,
        )
        prefs[Keys.ENTRIES_JSON] = encodeEntries(sortEntries(current))
      }
    }
  }

  suspend fun deleteEntryById(id: String): BookmarkNoteEntry? {
    var removed: BookmarkNoteEntry? = null
    context.bookmarkNotesDataStore.edit { prefs ->
      val current = decodeEntries(prefs[Keys.ENTRIES_JSON]).toMutableList()
      val idx = current.indexOfFirst { it.id == id }
      if (idx >= 0) {
        removed = current.removeAt(idx)
        prefs[Keys.ENTRIES_JSON] = encodeEntries(sortEntries(current))
      }
    }
    return removed
  }

  suspend fun restoreEntry(entry: BookmarkNoteEntry) {
    context.bookmarkNotesDataStore.edit { prefs ->
      val current = decodeEntries(prefs[Keys.ENTRIES_JSON]).toMutableList()
      val idx = current.indexOfFirst { it.id == entry.id }
      if (idx >= 0) {
        current[idx] = entry
      } else {
        current += entry
      }
      prefs[Keys.ENTRIES_JSON] = encodeEntries(sortEntries(current))
    }
  }

  suspend fun resetForTest() {
    context.bookmarkNotesDataStore.edit { it.clear() }
  }

  companion object {
    internal fun sortEntries(entries: List<BookmarkNoteEntry>): List<BookmarkNoteEntry> {
      return entries.sortedByDescending { it.updatedEpochMs }
    }

    internal fun encodeEntries(entries: List<BookmarkNoteEntry>): String {
      val arr = JSONArray()
      for (entry in entries) {
        arr.put(
          JSONObject().apply {
            put("id", entry.id)
            put("surahId", entry.surahId)
            put("surahNameAr", entry.surahNameAr)
            put("ayahNumber", entry.ayahNumber)
            put("pageNumber", entry.pageNumber)
            put("mushafKey", entry.mushafKey)
            put("mushafId", entry.mushafId)
            put("mushafIsPdf", entry.mushafIsPdf)
            put("mushafLabel", entry.mushafLabel)
            put("createdEpochMs", entry.createdEpochMs)
            put("updatedEpochMs", entry.updatedEpochMs)
            put("noteText", entry.noteText)
            put("colorTag", entry.colorTag.id)
          },
        )
      }
      return arr.toString()
    }

    internal fun decodeEntries(raw: String?): List<BookmarkNoteEntry> {
      if (raw.isNullOrBlank()) return emptyList()
      return runCatching {
        val arr = JSONArray(raw)
        val out = ArrayList<BookmarkNoteEntry>(arr.length())
        for (i in 0 until arr.length()) {
          val obj = arr.optJSONObject(i) ?: continue
          val id = obj.optString("id", "").takeIf { it.isNotBlank() } ?: continue
          val created = obj.optLong("createdEpochMs", 0L).coerceAtLeast(0L)
          val updated = obj.optLong("updatedEpochMs", created).coerceAtLeast(created)
          out += BookmarkNoteEntry(
            id = id,
            surahId = obj.optInt("surahId", 0).coerceAtLeast(0),
            surahNameAr = obj.optString("surahNameAr", ""),
            ayahNumber = obj.optInt("ayahNumber", 0).coerceAtLeast(0),
            pageNumber = obj.optInt("pageNumber", 1).coerceAtLeast(1),
            mushafKey = obj.optString("mushafKey", ""),
            mushafId = obj.optString("mushafId", ""),
            mushafIsPdf = obj.optBoolean("mushafIsPdf", false),
            mushafLabel = obj.optString("mushafLabel", ""),
            createdEpochMs = created,
            updatedEpochMs = updated,
            noteText = obj.optString("noteText", ""),
            colorTag = BookmarkColorTag.fromId(obj.optString("colorTag", "")),
          )
        }
        sortEntries(out)
      }.getOrDefault(emptyList())
    }
  }
}
