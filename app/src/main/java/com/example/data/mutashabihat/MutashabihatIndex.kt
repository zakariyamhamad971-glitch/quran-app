package com.example.data.mutashabihat

import com.example.data.quran.SurahMeta
import com.example.data.quran.VerseDto
import org.json.JSONObject

class MutashabihatIndex internal constructor(
  private val phraseVerses: Map<String, List<String>>,
  private val phrases: Map<String, Map<String, List<WordRange>>>,
  private val versesByKey: Map<String, VerseDto>,
  private val surahsById: Map<Int, SurahMeta>,
) {
  private val orderedSurahIds: List<Int> = surahsById.keys.sorted()

  val totalPhrasesCount: Int
    get() = phrases.size

  val totalIndexedVersesCount: Int
    get() = phraseVerses.size

  fun query(
    surahId: Int,
    ayahNumber: Int,
  ): MutashabihatResult {
    val currentKey = "$surahId:$ayahNumber"
    val currentDto = versesByKey[currentKey]
    val currentText = currentDto?.let(::extractExactUthmaniText).orEmpty()
    val currentSurahName = surahsById[surahId]?.nameArabic?.takeIf { it.isNotBlank() }
      ?: "سورة $surahId"
    val currentPage = currentDto?.page_number?.takeIf { it in 1..604 }
      ?: surahsById[surahId]?.startPage?.takeIf { it in 1..604 }
      ?: 1

    val phraseIds = phraseVerses[currentKey].orEmpty()
    val mergedByOtherKey = LinkedHashMap<String, MutableList<SharedPhraseOccurrence>>()

    for (pid in phraseIds) {
      val ayahMap = phrases[pid] ?: continue
      val currentRanges = ayahMap[currentKey].orEmpty()
      for ((otherKey, otherRanges) in ayahMap) {
        if (otherKey == currentKey) continue
        val bucket = mergedByOtherKey.getOrPut(otherKey) { ArrayList(2) }
        bucket += SharedPhraseOccurrence(
          phraseId = pid,
          rangesInCurrentAyah = currentRanges,
          rangesInSimilarAyah = otherRanges,
        )
      }
    }

    val similarList = ArrayList<SimilarAyahEntry>(mergedByOtherKey.size)
    for ((otherKey, sharedList) in mergedByOtherKey) {
      val coord = parseVerseKey(otherKey) ?: continue
      val otherDto = versesByKey[otherKey]
      val otherText = otherDto?.let(::extractExactUthmaniText).orEmpty()
      val otherSurahName = surahsById[coord.surahId]?.nameArabic?.takeIf { it.isNotBlank() }
        ?: "سورة ${coord.surahId}"
      val otherPage = otherDto?.page_number?.takeIf { it in 1..604 }
        ?: surahsById[coord.surahId]?.startPage?.takeIf { it in 1..604 }
        ?: 1
      val allWordRanges = ArrayList<WordRange>(sharedList.size * 2)
      for (shared in sharedList) {
        allWordRanges.addAll(shared.rangesInSimilarAyah)
      }
      val charRanges = if (otherText.isNotEmpty() && allWordRanges.isNotEmpty()) {
        MutashabihatTextHighlighter.resolveHighlightCharRanges(
          ayahText = otherText,
          wordRanges = allWordRanges,
          apiWords = otherDto?.words.orEmpty(),
        )
      } else {
        emptyList()
      }
      similarList += SimilarAyahEntry(
        verseKey = otherKey,
        surahId = coord.surahId,
        ayahNumber = coord.ayahNumber,
        surahName = otherSurahName,
        pageNumber = otherPage,
        ayahText = otherText,
        highlightCharRanges = charRanges,
        sharedPhrases = sharedList,
      )
    }

    similarList.sortWith(compareBy<SimilarAyahEntry> { it.surahId }.thenBy { it.ayahNumber })

    return MutashabihatResult(
      currentVerseKey = currentKey,
      surahId = surahId,
      ayahNumber = ayahNumber,
      surahName = currentSurahName,
      currentPageNumber = currentPage,
      currentAyahText = currentText,
      similarAyahs = similarList,
      previousAyah = computePreviousAyah(surahId, ayahNumber),
      nextAyah = computeNextAyah(surahId, ayahNumber),
    )
  }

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
    val prefix = "$surahId:"
    var maxAyah = 0
    for (k in versesByKey.keys) {
      if (k.startsWith(prefix)) {
        val a = k.substring(prefix.length).toIntOrNull() ?: continue
        if (a > maxAyah) maxAyah = a
      }
    }
    return maxAyah.takeIf { it > 0 }
  }

  fun hasVerseLoaded(verseKey: String): Boolean = versesByKey.containsKey(verseKey)

  companion object {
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

    fun fromRawJson(
      phrasesJson: String,
      phraseVersesJson: String,
      verses: List<VerseDto>,
      surahs: List<SurahMeta>,
    ): MutashabihatIndex {
      val parsedPhraseVerses = parsePhraseVersesJson(phraseVersesJson)
      val parsedPhrases = parsePhrasesJson(phrasesJson)
      val versesMap = LinkedHashMap<String, VerseDto>(verses.size.coerceAtLeast(16))
      for (v in verses) {
        versesMap.putIfAbsent(v.verse_key, v)
      }
      val surahsMap = LinkedHashMap<Int, SurahMeta>(surahs.size.coerceAtLeast(16))
      for (s in surahs) {
        surahsMap[s.id] = s
      }
      return MutashabihatIndex(
        phraseVerses = parsedPhraseVerses,
        phrases = parsedPhrases,
        versesByKey = versesMap,
        surahsById = surahsMap,
      )
    }

    internal fun parsePhraseVersesJson(raw: String): Map<String, List<String>> {
      val root = JSONObject(raw)
      val map = HashMap<String, List<String>>(root.length())
      val keys = root.keys()
      while (keys.hasNext()) {
        val vk = keys.next()
        val arr = root.optJSONArray(vk) ?: continue
        val ids = ArrayList<String>(arr.length())
        for (i in 0 until arr.length()) {
          val idStr = arr.opt(i)?.toString()?.trim().orEmpty()
          if (idStr.isNotEmpty()) ids += idStr
        }
        if (ids.isNotEmpty()) {
          map[vk] = ids
        }
      }
      return map
    }

    internal fun parsePhrasesJson(raw: String): Map<String, Map<String, List<WordRange>>> {
      val root = JSONObject(raw)
      val map = HashMap<String, Map<String, List<WordRange>>>(root.length())
      val keys = root.keys()
      while (keys.hasNext()) {
        val pid = keys.next()
        val obj = root.optJSONObject(pid) ?: continue
        val ayahObj = obj.optJSONObject("ayah") ?: continue
        val ayahMap = HashMap<String, List<WordRange>>(ayahObj.length())
        val ayahKeys = ayahObj.keys()
        while (ayahKeys.hasNext()) {
          val vk = ayahKeys.next()
          val rangesArr = ayahObj.optJSONArray(vk) ?: continue
          val wordRanges = ArrayList<WordRange>(rangesArr.length())
          for (i in 0 until rangesArr.length()) {
            val pair = rangesArr.optJSONArray(i) ?: continue
            if (pair.length() < 2) continue
            val fromW = pair.optInt(0, -1)
            val toW = pair.optInt(1, -1)
            if (fromW >= 1 && toW >= fromW) {
              wordRanges += WordRange(fromWord = fromW, toWord = toW)
            }
          }
          if (wordRanges.isNotEmpty()) {
            ayahMap[vk] = wordRanges
          }
        }
        map[pid] = ayahMap
      }
      return map
    }
  }
}
