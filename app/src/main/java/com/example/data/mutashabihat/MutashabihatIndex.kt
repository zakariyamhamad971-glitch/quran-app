package com.example.data.mutashabihat

import com.example.data.quran.SurahMeta
import com.example.data.quran.VerseDto
import java.util.Arrays

class MutashabihatIndex private constructor(
  private val verseKeys: Array<String>,
  private val surahIds: IntArray,
  private val ayahNums: IntArray,
  private val pageNums: IntArray,
  private val texts: Array<String>,
  private val ayahWordIds: Array<IntArray>,
  private val tokenStarts: Array<IntArray>,
  private val tokenEnds: Array<IntArray>,
  private val currentTokensByAyah: Array<List<AyahWordToken>>,
  private val verseKeyToIdx: Map<String, Int>,
  private val surahsById: Map<Int, SurahMeta>,
  private val orderedSurahIds: List<Int>,
  private val wordToAyahs: Map<Int, IntArray>,
  private val bigramToAyahs: Map<Long, IntArray>,
  val vocabularySize: Int,
) {
  val totalIndexedVersesCount: Int
    get() = verseKeys.size

  val totalBigramsCount: Int
    get() = bigramToAyahs.size

  fun hasVerseLoaded(verseKey: String): Boolean = verseKeyToIdx.containsKey(verseKey)

  fun countDefaultMatches(
    surahId: Int,
    ayahNumber: Int,
    minWords: Int = MutashabihatResult.DEFAULT_MIN_CONSECUTIVE_WORDS,
  ): Int {
    val curIdx = verseKeyToIdx["$surahId:$ayahNumber"] ?: return 0
    val curWords = ayahWordIds[curIdx]
    if (curWords.isEmpty()) return 0
    val effectiveMin = minOf(minWords.coerceIn(1, 10), curWords.size)

    if (effectiveMin == 1) {
      if (curWords.size == 1) {
        val posting = wordToAyahs[curWords[0]] ?: return 0
        return if (Arrays.binarySearch(posting, curIdx) >= 0) {
          (posting.size - 1).coerceAtLeast(0)
        } else {
          posting.size
        }
      }
      return collectUnigramCandidateIndices(curIdx, curWords).size
    }

    if (effectiveMin == 2 && curWords.size == 2) {
      val posting = bigramToAyahs[packBigram(curWords[0], curWords[1])] ?: return 0
      return if (Arrays.binarySearch(posting, curIdx) >= 0) {
        (posting.size - 1).coerceAtLeast(0)
      } else {
        posting.size
      }
    }

    val candidates = collectBigramCandidateIndices(curIdx, curWords)
    if (candidates.isEmpty()) return 0
    if (effectiveMin == 2) return candidates.size

    var count = 0
    for (otherIdx in candidates) {
      val runs = MutashabihatTextHighlighter.findMaximalSharedTokenRuns(
        sourceWordIds = curWords,
        targetWordIds = ayahWordIds[otherIdx],
        minRunLength = effectiveMin,
      )
      if (runs.isNotEmpty()) count++
    }
    return count
  }

  fun query(
    surahId: Int,
    ayahNumber: Int,
    minConsecutiveWords: Int = MutashabihatResult.DEFAULT_MIN_CONSECUTIVE_WORDS,
    selectedWordRange: IntRange? = null,
  ): MutashabihatResult {
    val currentKey = "$surahId:$ayahNumber"
    val curIdx = verseKeyToIdx[currentKey]
    val currentSurahName = surahName(surahId)

    if (curIdx == null) {
      return MutashabihatResult(
        currentVerseKey = currentKey,
        surahId = surahId,
        ayahNumber = ayahNumber,
        surahName = currentSurahName,
        currentPageNumber = surahsById[surahId]?.startPage?.takeIf { it in 1..604 } ?: 1,
        currentAyahText = "",
        currentWordTokens = emptyList(),
        selectedWordRange = null,
        selectedPhraseDisplay = "",
        minConsecutiveWords = minConsecutiveWords.coerceIn(1, 5),
        similarAyahs = emptyList(),
        previousAyah = computePreviousAyah(surahId, ayahNumber),
        nextAyah = computeNextAyah(surahId, ayahNumber),
      )
    }

    val currentText = texts[curIdx]
    val curWords = ayahWordIds[curIdx]
    val curTokens = currentTokensByAyah[curIdx]
    val currentPage = pageNums[curIdx]
    val chosenMin = minConsecutiveWords.coerceIn(1, 5)

    if (selectedWordRange != null && curTokens.isNotEmpty()) {
      val maxTok = curTokens.lastIndex
      val fromTok = selectedWordRange.first.coerceIn(0, maxTok)
      val toTok = selectedWordRange.last.coerceIn(fromTok, maxTok)
      val validRange = fromTok..toTok
      val phraseWordIds = curWords.copyOfRange(fromTok, toTok + 1)
      val charStart = tokenStarts[curIdx][fromTok]
      val charEnd = tokenEnds[curIdx][toTok]
      val selectedDisplay = if (charStart in currentText.indices && charEnd in charStart until currentText.length) {
        currentText.substring(charStart, charEnd + 1)
      } else {
        ""
      }

      val matches = findExactPhraseMatches(phraseWordIds)
      return MutashabihatResult(
        currentVerseKey = currentKey,
        surahId = surahId,
        ayahNumber = ayahNumber,
        surahName = currentSurahName,
        currentPageNumber = currentPage,
        currentAyahText = currentText,
        currentWordTokens = curTokens,
        selectedWordRange = validRange,
        selectedPhraseDisplay = selectedDisplay,
        minConsecutiveWords = chosenMin,
        similarAyahs = matches,
        previousAyah = computePreviousAyah(surahId, ayahNumber),
        nextAyah = computeNextAyah(surahId, ayahNumber),
      )
    }

    if (curWords.isEmpty()) {
      return MutashabihatResult(
        currentVerseKey = currentKey,
        surahId = surahId,
        ayahNumber = ayahNumber,
        surahName = currentSurahName,
        currentPageNumber = currentPage,
        currentAyahText = currentText,
        currentWordTokens = curTokens,
        selectedWordRange = null,
        selectedPhraseDisplay = "",
        minConsecutiveWords = chosenMin,
        similarAyahs = emptyList(),
        previousAyah = computePreviousAyah(surahId, ayahNumber),
        nextAyah = computeNextAyah(surahId, ayahNumber),
      )
    }

    val effectiveMin = minOf(chosenMin, curWords.size)
    val candidates = if (effectiveMin == 1) {
      collectUnigramCandidateIndices(curIdx, curWords)
    } else {
      collectBigramCandidateIndices(curIdx, curWords)
    }
    val similarList = ArrayList<SimilarAyahEntry>(candidates.size.coerceAtMost(256))
    for (otherIdx in candidates) {
      val runs = MutashabihatTextHighlighter.findMaximalSharedTokenRuns(
        sourceWordIds = curWords,
        targetWordIds = ayahWordIds[otherIdx],
        minRunLength = effectiveMin,
      )
      if (runs.isEmpty()) continue
      val charRanges = MutashabihatTextHighlighter.tokenRunsToMergedCharRanges(
        tokenRuns = runs,
        tokenStarts = tokenStarts[otherIdx],
        tokenEnds = tokenEnds[otherIdx],
      )
      similarList += buildEntry(otherIdx, charRanges)
    }

    return MutashabihatResult(
      currentVerseKey = currentKey,
      surahId = surahId,
      ayahNumber = ayahNumber,
      surahName = currentSurahName,
      currentPageNumber = currentPage,
      currentAyahText = currentText,
      currentWordTokens = curTokens,
      selectedWordRange = null,
      selectedPhraseDisplay = "",
      minConsecutiveWords = chosenMin,
      similarAyahs = similarList,
      previousAyah = computePreviousAyah(surahId, ayahNumber),
      nextAyah = computeNextAyah(surahId, ayahNumber),
    )
  }

  private fun collectUnigramCandidateIndices(curIdx: Int, curWords: IntArray): IntArray {
    if (curWords.isEmpty()) return IntArray(0)
    if (curWords.size == 1) {
      val posting = wordToAyahs[curWords[0]] ?: return IntArray(0)
      val selfPos = Arrays.binarySearch(posting, curIdx)
      if (selfPos < 0) return posting
      if (posting.size <= 1) return IntArray(0)
      val filtered = IntArray(posting.size - 1)
      if (selfPos > 0) System.arraycopy(posting, 0, filtered, 0, selfPos)
      if (selfPos < posting.size - 1) {
        System.arraycopy(posting, selfPos + 1, filtered, selfPos, posting.size - selfPos - 1)
      }
      return filtered
    }

    val seen = BooleanArray(verseKeys.size)
    var count = 0
    for (w in curWords) {
      val posting = wordToAyahs[w] ?: continue
      for (idx in posting) {
        if (idx != curIdx && !seen[idx]) {
          seen[idx] = true
          count++
        }
      }
    }
    if (count == 0) return IntArray(0)
    val sorted = IntArray(count)
    var k = 0
    for (idx in seen.indices) {
      if (seen[idx]) sorted[k++] = idx
    }
    return sorted
  }

  private fun collectBigramCandidateIndices(curIdx: Int, curWords: IntArray): IntArray {
    if (curWords.size < 2) return IntArray(0)
    if (curWords.size == 2) {
      val posting = bigramToAyahs[packBigram(curWords[0], curWords[1])] ?: return IntArray(0)
      val selfPos = Arrays.binarySearch(posting, curIdx)
      if (selfPos < 0) return posting
      if (posting.size <= 1) return IntArray(0)
      val filtered = IntArray(posting.size - 1)
      if (selfPos > 0) System.arraycopy(posting, 0, filtered, 0, selfPos)
      if (selfPos < posting.size - 1) {
        System.arraycopy(posting, selfPos + 1, filtered, selfPos, posting.size - selfPos - 1)
      }
      return filtered
    }

    val seen = HashSet<Int>(32)
    for (i in 0 until curWords.size - 1) {
      val posting = bigramToAyahs[packBigram(curWords[i], curWords[i + 1])] ?: continue
      for (idx in posting) {
        if (idx != curIdx) {
          seen.add(idx)
        }
      }
    }
    if (seen.isEmpty()) return IntArray(0)
    val sorted = IntArray(seen.size)
    var k = 0
    for (idx in seen) {
      sorted[k++] = idx
    }
    sorted.sort()
    return sorted
  }

  private fun findExactPhraseMatches(phraseWordIds: IntArray): List<SimilarAyahEntry> {
    if (phraseWordIds.isEmpty()) return emptyList()

    val candidatePosting: IntArray? = if (phraseWordIds.size == 1) {
      wordToAyahs[phraseWordIds[0]]
    } else {
      var bestBigramPosting: IntArray? = null
      for (i in 0 until phraseWordIds.size - 1) {
        val posting = bigramToAyahs[packBigram(phraseWordIds[i], phraseWordIds[i + 1])]
        if (posting == null || posting.isEmpty()) {
          return emptyList()
        }
        if (bestBigramPosting == null || posting.size < bestBigramPosting.size) {
          bestBigramPosting = posting
        }
      }
      bestBigramPosting
    }

    if (candidatePosting == null || candidatePosting.isEmpty()) return emptyList()

    val results = ArrayList<SimilarAyahEntry>(candidatePosting.size)
    for (ayahIdx in candidatePosting) {
      val targetWords = ayahWordIds[ayahIdx]
      val tokenRuns = MutashabihatTextHighlighter.findExactPhraseTokenRanges(
        phraseWordIds = phraseWordIds,
        targetWordIds = targetWords,
      )
      if (tokenRuns.isEmpty()) continue
      val charRanges = MutashabihatTextHighlighter.tokenRunsToMergedCharRanges(
        tokenRuns = tokenRuns,
        tokenStarts = tokenStarts[ayahIdx],
        tokenEnds = tokenEnds[ayahIdx],
      )
      results += buildEntry(ayahIdx, charRanges)
    }
    return results
  }

  private fun buildEntry(ayahIdx: Int, highlightCharRanges: List<IntRange>): SimilarAyahEntry {
    val sId = surahIds[ayahIdx]
    return SimilarAyahEntry(
      verseKey = verseKeys[ayahIdx],
      surahId = sId,
      ayahNumber = ayahNums[ayahIdx],
      surahName = surahName(sId),
      pageNumber = pageNums[ayahIdx],
      ayahText = texts[ayahIdx],
      highlightCharRanges = highlightCharRanges,
    )
  }

  private fun surahName(surahId: Int): String =
    surahsById[surahId]?.nameArabic?.takeIf { it.isNotBlank() } ?: "سورة $surahId"

  fun computePreviousAyah(surahId: Int, ayahNumber: Int): AyahCoord? {
    if (surahId <= 1 && ayahNumber <= 1) return null
    if (ayahNumber > 1) return AyahCoord(surahId = surahId, ayahNumber = ayahNumber - 1)
    val prevSurahId = orderedSurahIds.lastOrNull { it < surahId } ?: (surahId - 1).takeIf { it >= 1 } ?: return null
    val prevVersesCount = surahsById[prevSurahId]?.versesCount?.takeIf { it >= 1 }
      ?: highestAyahInSurah(prevSurahId)
      ?: return null
    return AyahCoord(surahId = prevSurahId, ayahNumber = prevVersesCount)
  }

  fun computeNextAyah(surahId: Int, ayahNumber: Int): AyahCoord? {
    val maxSurah = orderedSurahIds.lastOrNull() ?: 114
    val curVersesCount = surahsById[surahId]?.versesCount?.takeIf { it >= 1 }
      ?: highestAyahInSurah(surahId)
      ?: ayahNumber
    if (ayahNumber < curVersesCount) {
      return AyahCoord(surahId = surahId, ayahNumber = ayahNumber + 1)
    }
    if (surahId >= maxSurah) return null
    val nextSurahId = orderedSurahIds.firstOrNull { it > surahId } ?: (surahId + 1).takeIf { it <= 114 } ?: return null
    return AyahCoord(surahId = nextSurahId, ayahNumber = 1)
  }

  private fun highestAyahInSurah(surahId: Int): Int? {
    var maxAyah = 0
    for (i in surahIds.indices) {
      if (surahIds[i] == surahId && ayahNums[i] > maxAyah) {
        maxAyah = ayahNums[i]
      }
    }
    return maxAyah.takeIf { it > 0 }
  }

  companion object {
    private class MutableIntList(initialCapacity: Int = 4) {
      private var data = IntArray(initialCapacity)
      private var size = 0

      fun addUniqueSorted(value: Int) {
        if (size > 0 && data[size - 1] == value) return
        if (size == data.size) {
          data = data.copyOf(data.size * 2)
        }
        data[size++] = value
      }

      fun toIntArray(): IntArray = data.copyOf(size)
    }

    private fun packBigram(w1: Int, w2: Int): Long =
      (w1.toLong() shl 32) or (w2.toLong() and 0xFFFFFFFFL)

    fun parseVerseKey(verseKey: String): AyahCoord? {
      val colonIdx = verseKey.indexOf(':')
      if (colonIdx <= 0) return null
      val s = verseKey.substring(0, colonIdx).toIntOrNull() ?: return null
      val a = verseKey.substring(colonIdx + 1).toIntOrNull() ?: return null
      if (s !in 1..114 || a < 1) return null
      return AyahCoord(surahId = s, ayahNumber = a)
    }

    internal fun extractExactUthmaniText(verse: VerseDto): String {
      val direct = verse.text_uthmani?.trim().orEmpty()
      if (direct.isNotBlank()) return direct
      return verse.words
        .filter { !it.char_type_name.equals("end", ignoreCase = true) }
        .mapNotNull { it.text_uthmani?.trim()?.takeIf { t -> t.isNotBlank() } }
        .joinToString(" ")
    }

    fun fromVerses(
      verses: List<VerseDto>,
      surahs: List<SurahMeta>,
    ): MutashabihatIndex {
      val surahsMap = LinkedHashMap<Int, SurahMeta>(surahs.size.coerceAtLeast(16))
      for (s in surahs) {
        surahsMap[s.id] = s
      }
      val orderedSurahIds = surahsMap.keys.sorted()

      data class ParsedVerse(
        val key: String,
        val surahId: Int,
        val ayahNumber: Int,
        val pageNumber: Int,
        val text: String,
      )

      val deduped = LinkedHashMap<String, ParsedVerse>(verses.size.coerceAtLeast(16))
      for (v in verses) {
        val coord = parseVerseKey(v.verse_key) ?: continue
        if (deduped.containsKey(coord.verseKey)) continue
        val text = extractExactUthmaniText(v)
        val page = v.page_number.takeIf { it in 1..604 }
          ?: surahsMap[coord.surahId]?.startPage?.takeIf { it in 1..604 }
          ?: 1
        deduped[coord.verseKey] = ParsedVerse(
          key = coord.verseKey,
          surahId = coord.surahId,
          ayahNumber = coord.ayahNumber,
          pageNumber = page,
          text = text,
        )
      }

      val sortedVerses = deduped.values.sortedWith(
        compareBy<ParsedVerse> { it.surahId }.thenBy { it.ayahNumber },
      )

      val n = sortedVerses.size
      val verseKeys = Array(n) { "" }
      val surahIds = IntArray(n)
      val ayahNums = IntArray(n)
      val pageNums = IntArray(n)
      val texts = Array(n) { "" }
      val ayahWordIds = Array(n) { IntArray(0) }
      val tokenStarts = Array(n) { IntArray(0) }
      val tokenEnds = Array(n) { IntArray(0) }
      val currentTokensByAyah = Array<List<AyahWordToken>>(n) { emptyList() }
      val verseKeyToIdx = HashMap<String, Int>((n * 4) / 3 + 16)

      val vocab = HashMap<String, Int>(20_000)
      val wordBuilders = HashMap<Int, MutableIntList>(20_000)
      val bigramBuilders = HashMap<Long, MutableIntList>(60_000)

      for (idx in 0 until n) {
        val pv = sortedVerses[idx]
        verseKeys[idx] = pv.key
        surahIds[idx] = pv.surahId
        ayahNums[idx] = pv.ayahNumber
        pageNums[idx] = pv.pageNumber
        texts[idx] = pv.text
        verseKeyToIdx[pv.key] = idx

        val spans = MutashabihatTextHighlighter.tokenizeWords(pv.text)
        val m = spans.size
        val wIds = IntArray(m)
        val starts = IntArray(m)
        val ends = IntArray(m)
        val tokList = ArrayList<AyahWordToken>(m)

        for (t in 0 until m) {
          val span = spans[t]
          val wId = vocab.getOrPut(span.normalized) { vocab.size }
          wIds[t] = wId
          starts[t] = span.charRange.first
          ends[t] = span.charRange.last
          tokList += AyahWordToken(
            index = t,
            wordId = wId,
            normalized = span.normalized,
            charRange = span.charRange,
          )
          wordBuilders.getOrPut(wId) { MutableIntList(4) }.addUniqueSorted(idx)
          if (t > 0) {
            val bigramKey = packBigram(wIds[t - 1], wId)
            bigramBuilders.getOrPut(bigramKey) { MutableIntList(2) }.addUniqueSorted(idx)
          }
        }

        ayahWordIds[idx] = wIds
        tokenStarts[idx] = starts
        tokenEnds[idx] = ends
        currentTokensByAyah[idx] = tokList
      }

      val wordToAyahs = HashMap<Int, IntArray>((wordBuilders.size * 4) / 3 + 16)
      for ((wId, list) in wordBuilders) {
        wordToAyahs[wId] = list.toIntArray()
      }

      val bigramToAyahs = HashMap<Long, IntArray>((bigramBuilders.size * 4) / 3 + 16)
      for ((bgKey, list) in bigramBuilders) {
        bigramToAyahs[bgKey] = list.toIntArray()
      }

      return MutashabihatIndex(
        verseKeys = verseKeys,
        surahIds = surahIds,
        ayahNums = ayahNums,
        pageNums = pageNums,
        texts = texts,
        ayahWordIds = ayahWordIds,
        tokenStarts = tokenStarts,
        tokenEnds = tokenEnds,
        currentTokensByAyah = currentTokensByAyah,
        verseKeyToIdx = verseKeyToIdx,
        surahsById = surahsMap,
        orderedSurahIds = orderedSurahIds,
        wordToAyahs = wordToAyahs,
        bigramToAyahs = bigramToAyahs,
        vocabularySize = vocab.size,
      )
    }
  }
}
