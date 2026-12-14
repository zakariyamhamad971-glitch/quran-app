package com.example.data.mutashabihat

import androidx.compose.runtime.Immutable

@Immutable
data class AyahCoord(
  val surahId: Int,
  val ayahNumber: Int,
) {
  val verseKey: String
    get() = "$surahId:$ayahNumber"
}

@Immutable
data class AyahWordToken(
  val index: Int,
  val wordId: Int,
  val normalized: String,
  val charRange: IntRange,
)

@Immutable
data class SimilarAyahEntry(
  val verseKey: String,
  val surahId: Int,
  val ayahNumber: Int,
  val surahName: String,
  val pageNumber: Int,
  val ayahText: String,
  val highlightCharRanges: List<IntRange>,
)

@Immutable
data class MutashabihatResult(
  val currentVerseKey: String,
  val surahId: Int,
  val ayahNumber: Int,
  val surahName: String,
  val currentPageNumber: Int,
  val currentAyahText: String,
  val currentWordTokens: List<AyahWordToken>,
  val selectedWordRange: IntRange? = null,
  val selectedPhraseDisplay: String = "",
  val minConsecutiveWords: Int = DEFAULT_MIN_CONSECUTIVE_WORDS,
  val similarAyahs: List<SimilarAyahEntry>,
  val previousAyah: AyahCoord?,
  val nextAyah: AyahCoord?,
) {
  companion object {
    const val DEFAULT_MIN_CONSECUTIVE_WORDS = 2
  }
}

@Immutable
sealed interface MenuMutashabihatState {
  @Immutable
  data object Hidden : MenuMutashabihatState

  @Immutable
  data class Loading(val verseKey: String) : MenuMutashabihatState

  @Immutable
  data class Ready(
    val verseKey: String,
    val count: Int,
  ) : MenuMutashabihatState
}

@Immutable
sealed interface MutashabihatUiState {
  @Immutable
  data object Hidden : MutashabihatUiState

  @Immutable
  data class Loading(
    val surahId: Int,
    val ayahNumber: Int,
  ) : MutashabihatUiState

  @Immutable
  data class Ready(
    val result: MutashabihatResult,
    val navigationDirection: Int = 0, // +1 = next, -1 = previous, 0 = initial/filter
  ) : MutashabihatUiState

  @Immutable
  data class Error(
    val surahId: Int,
    val ayahNumber: Int,
    val message: String,
  ) : MutashabihatUiState
}
