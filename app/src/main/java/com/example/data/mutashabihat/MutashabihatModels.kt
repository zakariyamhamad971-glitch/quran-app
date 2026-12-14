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
data class WordRange(
  val fromWord: Int,
  val toWord: Int,
)

@Immutable
data class SharedPhraseOccurrence(
  val phraseId: String,
  val rangesInCurrentAyah: List<WordRange>,
  val rangesInSimilarAyah: List<WordRange>,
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
  val sharedPhrases: List<SharedPhraseOccurrence>,
)

@Immutable
data class MutashabihatResult(
  val currentVerseKey: String,
  val surahId: Int,
  val ayahNumber: Int,
  val surahName: String,
  val currentPageNumber: Int,
  val currentAyahText: String,
  val similarAyahs: List<SimilarAyahEntry>,
  val previousAyah: AyahCoord?,
  val nextAyah: AyahCoord?,
)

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
    val navigationDirection: Int = 0, // +1 = next, -1 = previous, 0 = initial
  ) : MutashabihatUiState

  @Immutable
  data class Error(
    val surahId: Int,
    val ayahNumber: Int,
    val message: String,
  ) : MutashabihatUiState
}
