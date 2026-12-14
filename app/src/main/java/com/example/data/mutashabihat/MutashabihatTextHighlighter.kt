package com.example.data.mutashabihat

import com.example.data.quran.WordDto

/**
 * Maps 1-based inclusive QUL word ranges [fromWord, toWord] onto exact character ranges
 * inside the app's official Uthmani ayah text without modifying the Quran text.
 */
object MutashabihatTextHighlighter {
  private val WHITESPACE_REGEX = Regex("\\s+")

  private data class CharToken(
    val start: Int,
    val endExclusive: Int,
    val text: String,
  )

  private fun isArabicLetter(ch: Char): Boolean {
    val code = ch.code
    return (code in 0x0621..0x064A) || code == 0x0671
  }

  private fun tokenizeWordTokens(text: String): List<CharToken> {
    if (text.isEmpty()) return emptyList()
    val result = ArrayList<CharToken>(16)
    val n = text.length
    var i = 0
    while (i < n) {
      while (i < n && text[i].isWhitespace()) i++
      if (i >= n) break
      val start = i
      while (i < n && !text[i].isWhitespace()) i++
      val end = i
      var hasLetter = false
      for (pos in start until end) {
        if (isArabicLetter(text[pos])) {
          hasLetter = true
          break
        }
      }
      if (hasLetter) {
        result += CharToken(
          start = start,
          endExclusive = end,
          text = text.substring(start, end),
        )
      }
    }
    return result
  }

  /**
   * Computes a 0-based list where index (wordPos - 1) gives the [IntRange] of characters
   * in [ayahText] corresponding to 1-based word [wordPos].
   *
   * When [apiWords] (from Quran.com `VerseDto.words`) are available, each non-end `WordDto`
   * is aligned in order against letter-bearing tokens of [ayahText] so multi-part tokens
   * (such as `2:181` "بَعْدَ مَا") and separated waqf marks (such as `2:255` "ۚ") remain exact.
   */
  fun computeWordCharRanges(
    ayahText: String,
    apiWords: List<WordDto> = emptyList(),
  ): List<IntRange> {
    if (ayahText.isBlank()) return emptyList()
    val letterTokens = tokenizeWordTokens(ayahText)
    if (letterTokens.isEmpty()) return emptyList()

    val nonEndWords = apiWords
      .filter { !it.char_type_name.equals("end", ignoreCase = true) }
      .sortedBy { it.position }

    if (nonEndWords.isEmpty()) {
      return letterTokens.map { it.start until it.endExclusive }
    }

    val expectedTokenCounts = nonEndWords.map { dto ->
      val raw = dto.text_uthmani.orEmpty().trim()
      if (raw.isEmpty()) {
        1
      } else {
        raw.split(WHITESPACE_REGEX).count { part ->
          part.any(::isArabicLetter)
        }.coerceAtLeast(1)
      }
    }

    if (expectedTokenCounts.sum() != letterTokens.size) {
      return letterTokens.map { it.start until it.endExclusive }
    }

    val aligned = ArrayList<IntRange>(nonEndWords.size)
    var tokenCursor = 0
    for (spanCount in expectedTokenCounts) {
      val firstTok = letterTokens[tokenCursor]
      val lastTok = letterTokens[tokenCursor + spanCount - 1]
      aligned += firstTok.start until lastTok.endExclusive
      tokenCursor += spanCount
    }
    return aligned
  }

  fun resolveHighlightCharRanges(
    ayahText: String,
    wordRanges: List<WordRange>,
    apiWords: List<WordDto> = emptyList(),
  ): List<IntRange> {
    if (ayahText.isBlank() || wordRanges.isEmpty()) return emptyList()
    val mappedWords = computeWordCharRanges(ayahText, apiWords)
    if (mappedWords.isEmpty()) return emptyList()

    val rawCharRanges = ArrayList<IntRange>(wordRanges.size)
    val wordCount = mappedWords.size
    for (wr in wordRanges) {
      val fromIdx = (wr.fromWord.coerceAtMost(wr.toWord) - 1).coerceIn(0, wordCount - 1)
      val toIdx = (wr.toWord.coerceAtLeast(wr.fromWord) - 1).coerceIn(fromIdx, wordCount - 1)
      val charStart = mappedWords[fromIdx].first
      val charEndInclusive = mappedWords[toIdx].last
      if (charStart <= charEndInclusive) {
        rawCharRanges += charStart..charEndInclusive
      }
    }
    return mergeCharRanges(rawCharRanges)
  }

  fun mergeCharRanges(ranges: List<IntRange>): List<IntRange> {
    if (ranges.size <= 1) return ranges
    val sorted = ranges.sortedWith(compareBy<IntRange> { it.first }.thenBy { it.last })
    val merged = ArrayList<IntRange>(sorted.size)
    var current = sorted[0]
    for (i in 1 until sorted.size) {
      val next = sorted[i]
      if (next.first <= current.last + 1) {
        current = current.first..maxOf(current.last, next.last)
      } else {
        merged += current
        current = next
      }
    }
    merged += current
    return merged
  }

  fun extractWordsText(
    ayahText: String,
    fromWord: Int,
    toWord: Int,
    apiWords: List<WordDto> = emptyList(),
  ): String {
    val ranges = resolveHighlightCharRanges(
      ayahText = ayahText,
      wordRanges = listOf(WordRange(fromWord, toWord)),
      apiWords = apiWords,
    )
    if (ranges.isEmpty()) return ""
    val r = ranges.first()
    return ayahText.substring(r.first, r.last + 1)
  }
}
