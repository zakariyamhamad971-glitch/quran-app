package com.example.data.mutashabihat

/**
 * Pure Kotlin tokenizer, normalizer, and phrase-run matcher operating directly on the app's
 * Uthmani Quran text without modifying the displayed text.
 *
 * Tokenization rules:
 * - Splits by whitespace.
 * - Skips standalone waqf / rub / sajdah marks (tokens containing no Arabic letters such as
 *   `ۚ`, `ۗ`, `ۖ`, `۞`, `۩`, `ۛ`, `ۙ`, `ۘ`, `ۜ`) when counting and matching words, while preserving
 *   their exact positions in the display string.
 * - Merged words separated by a space (e.g., `2:181` "بَعْدَ مَا") are naturally tokenized into
 *   separate consecutive words so matching and range highlighting stay exact.
 *
 * Normalization rules (for matching only):
 * - Strips Arabic tashkeel (`\u064B..\u065F`, including maddah `\u0653` and combining hamza `\u0654`),
 *   dagger alef (`\u0670`), tatweel (`\u0640`), Quranic annotation marks (`\u06D6..\u06ED`), and
 *   Unicode directional/joiner controls.
 * - Converts alef wasla (`ٱ` `\u0671`) to bare alef (`ا` `\u0627`).
 * - Preserves hamza seats (`أ`, `إ`, `ؤ`, `ئ`, `ء`) and ya vs alef-maqsura (`ي` vs `ى`) as distinct
 *   characters to match Quran.com's uniform Uthmani orthography accurately and prevent false matches
 *   such as `أن`/`إن` or `على`/`علي`.
 */
object MutashabihatTextHighlighter {
  data class TokenSpan(
    val charRange: IntRange,
    val normalized: String,
  )

  private fun isArabicLetter(ch: Char): Boolean {
    val code = ch.code
    return (code in 0x0621..0x064A) || code == 0x0671
  }

  fun isStrippedQuranChar(ch: Char): Boolean {
    val code = ch.code
    return code == 0x0640 || // tatweel
      code in 0x064B..0x065F || // harakat, maddah, hamza-above/below, etc.
      code == 0x0670 || // superscript/dagger alef
      code in 0x06D6..0x06ED || // Quranic annotation signs & stop marks
      code == 0x061C || // Arabic letter mark
      code == 0x200C || code == 0x200D || code == 0x200E || code == 0x200F
  }

  fun normalizeWord(rawToken: String): String {
    if (rawToken.isEmpty()) return ""
    val sb = StringBuilder(rawToken.length)
    var hasLetter = false
    for (i in 0 until rawToken.length) {
      val ch = rawToken[i]
      if (isStrippedQuranChar(ch)) continue
      if (ch.isWhitespace()) continue
      val mapped = if (ch == '\u0671') '\u0627' else ch
      if (isArabicLetter(mapped)) {
        hasLetter = true
      }
      sb.append(mapped)
    }
    return if (hasLetter) sb.toString() else ""
  }

  fun tokenizeWords(ayahText: String): List<TokenSpan> {
    if (ayahText.isBlank()) return emptyList()
    val tokens = ArrayList<TokenSpan>(16)
    val n = ayahText.length
    var i = 0
    while (i < n) {
      while (i < n && ayahText[i].isWhitespace()) i++
      if (i >= n) break
      val start = i
      while (i < n && !ayahText[i].isWhitespace()) i++
      val endExclusive = i

      val sb = StringBuilder(endExclusive - start)
      var hasLetter = false
      for (pos in start until endExclusive) {
        val ch = ayahText[pos]
        if (isStrippedQuranChar(ch)) continue
        val mapped = if (ch == '\u0671') '\u0627' else ch
        if (isArabicLetter(mapped)) {
          hasLetter = true
        }
        sb.append(mapped)
      }
      if (hasLetter && sb.isNotEmpty()) {
        tokens += TokenSpan(
          charRange = start until endExclusive,
          normalized = sb.toString(),
        )
      }
    }
    return tokens
  }

  /**
   * Finds every maximal consecutive word run in [targetWordIds] of length >= [minRunLength]
   * that also appears in [sourceWordIds], returning inclusive 0-based token-index ranges in
   * [targetWordIds].
   */
  fun findMaximalSharedTokenRuns(
    sourceWordIds: IntArray,
    targetWordIds: IntArray,
    minRunLength: Int,
  ): List<IntRange> {
    if (minRunLength < 1 || sourceWordIds.size < minRunLength || targetWordIds.size < minRunLength) {
      return emptyList()
    }
    val runs = ArrayList<IntRange>(4)
    val sLen = sourceWordIds.size
    val tLen = targetWordIds.size

    for (ti in 0 until tLen) {
      val tWord = targetWordIds[ti]
      for (si in 0 until sLen) {
        if (sourceWordIds[si] != tWord) continue
        // Only start at the beginning of a maximal match so sub-runs aren't duplicated
        if (si > 0 && ti > 0 && sourceWordIds[si - 1] == targetWordIds[ti - 1]) continue
        var len = 1
        while (ti + len < tLen && si + len < sLen && targetWordIds[ti + len] == sourceWordIds[si + len]) {
          len++
        }
        if (len >= minRunLength) {
          runs += ti..(ti + len - 1)
        }
      }
    }
    return runs
  }

  /**
   * Finds every exact consecutive occurrence of [phraseWordIds] inside [targetWordIds],
   * returning inclusive 0-based token-index ranges in [targetWordIds].
   */
  fun findExactPhraseTokenRanges(
    phraseWordIds: IntArray,
    targetWordIds: IntArray,
  ): List<IntRange> {
    val k = phraseWordIds.size
    if (k == 0 || targetWordIds.size < k) return emptyList()
    val result = ArrayList<IntRange>(2)
    val firstWord = phraseWordIds[0]
    val maxStart = targetWordIds.size - k
    var ti = 0
    while (ti <= maxStart) {
      if (targetWordIds[ti] == firstWord) {
        var matched = true
        for (j in 1 until k) {
          if (targetWordIds[ti + j] != phraseWordIds[j]) {
            matched = false
            break
          }
        }
        if (matched) {
          result += ti..(ti + k - 1)
          ti += k
          continue
        }
      }
      ti++
    }
    return result
  }

  fun tokenRunsToMergedCharRanges(
    tokenRuns: List<IntRange>,
    tokenStarts: IntArray,
    tokenEnds: IntArray,
  ): List<IntRange> {
    if (tokenRuns.isEmpty() || tokenStarts.isEmpty() || tokenStarts.size != tokenEnds.size) {
      return emptyList()
    }
    val raw = ArrayList<IntRange>(tokenRuns.size)
    val maxIdx = tokenStarts.size - 1
    for (run in tokenRuns) {
      val from = run.first.coerceIn(0, maxIdx)
      val to = run.last.coerceIn(from, maxIdx)
      val charStart = tokenStarts[from]
      val charEnd = tokenEnds[to]
      if (charStart <= charEnd) {
        raw += charStart..charEnd
      }
    }
    return mergeCharRanges(raw)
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
}
