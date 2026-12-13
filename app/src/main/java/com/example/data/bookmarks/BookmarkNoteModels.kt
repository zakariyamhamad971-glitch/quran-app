package com.example.data.bookmarks

import androidx.compose.runtime.Immutable

enum class BookmarkColorTag(
  val id: String,
  val labelAr: String,
  val colorArgb: Long,
) {
  GOLD("gold", "ذهبي", 0xFFD4A843L),
  EMERALD("emerald", "أخضر", 0xFF2E7D5BL),
  BLUE("blue", "أزرق", 0xFF2D6EA8L),
  ROSE("rose", "وردي", 0xFFC25B6BL),
  PURPLE("purple", "بنفسجي", 0xFF7B5EA7L);

  companion object {
    fun fromId(raw: String?): BookmarkColorTag {
      return entries.firstOrNull { it.id == raw } ?: GOLD
    }
  }
}

@Immutable
data class BookmarkNoteEntry(
  val id: String,
  val surahId: Int,
  val surahNameAr: String,
  val ayahNumber: Int,
  val pageNumber: Int,
  val mushafKey: String,
  val mushafId: String,
  val mushafIsPdf: Boolean,
  val mushafLabel: String,
  val createdEpochMs: Long,
  val updatedEpochMs: Long = createdEpochMs,
  val noteText: String = "",
  val colorTag: BookmarkColorTag = BookmarkColorTag.GOLD,
) {
  val hasVerse: Boolean
    get() = surahId > 0 && ayahNumber > 0

  val verseKey: String?
    get() = if (hasVerse) "$surahId:$ayahNumber" else null

  companion object {
    fun buildDeterministicId(
      mushafKey: String,
      surahId: Int,
      ayahNumber: Int,
      pageNumber: Int,
    ): String {
      return if (surahId > 0 && ayahNumber > 0) {
        "ayah|$mushafKey|$surahId|$ayahNumber"
      } else {
        "page|$mushafKey|$pageNumber"
      }
    }
  }
}
