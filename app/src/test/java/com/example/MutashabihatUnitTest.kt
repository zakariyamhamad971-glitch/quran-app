package com.example

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.example.data.integrity.VerifiedDiskCache
import com.example.data.mutashabihat.MutashabihatIndex
import com.example.data.mutashabihat.MutashabihatRepository
import com.example.data.mutashabihat.MutashabihatTextHighlighter
import com.example.data.mutashabihat.WordRange
import com.example.data.quran.QuranWordSearchNormalizer
import com.example.data.quran.SurahMeta
import com.example.data.quran.VerseDto
import com.example.data.quran.WordDto
import com.example.ui.components.formatMutashabihatStatusLine
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MutashabihatUnitTest {

  private lateinit var app: Application
  private lateinit var phrasesRaw: String
  private lateinit var phraseVersesRaw: String

  private val sampleSurahs = listOf(
    SurahMeta(1, "الفاتحة", 5, 7, false, 1, 1, true),
    SurahMeta(2, "البقرة", 87, 286, true, 2, 49, false),
    SurahMeta(113, "الفلق", 20, 5, true, 604, 604, true),
    SurahMeta(114, "الناس", 21, 6, true, 604, 604, true),
  )

  private val verse2_23 = VerseDto(
    id = 30,
    verse_key = "2:23",
    page_number = 4,
    juz_number = 1,
    hizb_number = 1,
    text_uthmani = "وَإِن كُنتُمْ فِى رَيْبٍ مِّمَّا نَزَّلْنَا عَلَىٰ عَبْدِنَا فَأْتُوا۟ بِسُورَةٍ مِّن مِّثْلِهِۦ وَٱدْعُوا۟ شُهَدَآءَكُم مِّن دُونِ ٱللَّهِ إِن كُنتُمْ صَـٰدِقِينَ",
  )

  private val verse2_107 = VerseDto(
    id = 114,
    verse_key = "2:107",
    page_number = 17,
    juz_number = 1,
    hizb_number = 2,
    text_uthmani = "أَلَمْ تَعْلَمْ أَنَّ ٱللَّهَ لَهُۥ مُلْكُ ٱلسَّمَـٰوَٰتِ وَٱلْأَرْضِ ۗ وَمَا لَكُم مِّن دُونِ ٱللَّهِ مِن وَلِىٍّ وَلَا نَصِيرٍ",
  )

  private val verse29_17 = VerseDto(
    id = 3357,
    verse_key = "29:17",
    page_number = 398,
    juz_number = 20,
    hizb_number = 40,
    text_uthmani = "إِنَّمَا تَعْبُدُونَ مِن دُونِ ٱللَّهِ أَوْثَـٰنًا وَتَخْلُقُونَ إِفْكًا ۚ إِنَّ ٱلَّذِينَ تَعْبُدُونَ مِن دُونِ ٱللَّهِ لَا يَمْلِكُونَ لَكُمْ رِزْقًا فَٱبْتَغُوا۟ عِندَ ٱللَّهِ ٱلرِّزْقَ وَٱعْبُدُوهُ وَٱشْكُرُوا۟ لَهُۥٓ ۖ إِلَيْهِ تُرْجَعُونَ",
  )

  private val verse2_255 = VerseDto(
    id = 262,
    verse_key = "2:255",
    page_number = 42,
    juz_number = 3,
    hizb_number = 5,
    text_uthmani = "ٱللَّهُ لَآ إِلَـٰهَ إِلَّا هُوَ ٱلْحَىُّ ٱلْقَيُّومُ ۚ لَا تَأْخُذُهُۥ سِنَةٌ وَلَا نَوْمٌ ۚ لَّهُۥ مَا فِى ٱلسَّمَـٰوَٰتِ وَمَا فِى ٱلْأَرْضِ ۗ مَن ذَا ٱلَّذِى يَشْفَعُ عِندَهُۥٓ إِلَّا بِإِذْنِهِۦ ۚ يَعْلَمُ مَا بَيْنَ أَيْدِيهِمْ وَمَا خَلْفَهُمْ ۖ وَلَا يُحِيطُونَ بِشَىْءٍ مِّنْ عِلْمِهِۦٓ إِلَّا بِمَا شَآءَ ۚ وَسِعَ كُرْسِيُّهُ ٱلسَّمَـٰوَٰتِ وَٱلْأَرْضَ ۖ وَلَا يَـُٔودُهُۥ حِفْظُهُمَا ۚ وَهُوَ ٱلْعَلِىُّ ٱلْعَظِيمُ",
  )

  private val verse2_181 = VerseDto(
    id = 188,
    verse_key = "2:181",
    page_number = 27,
    juz_number = 2,
    hizb_number = 3,
    text_uthmani = "فَمَنۢ بَدَّلَهُۥ بَعْدَ مَا سَمِعَهُۥ فَإِنَّمَآ إِثْمُهُۥ عَلَى ٱلَّذِينَ يُبَدِّلُونَهُۥٓ ۚ إِنَّ ٱللَّهَ سَمِيعٌ عَلِيمٌ",
    words = listOf(
      WordDto(1, 1, "word", 27, 1, text_uthmani = "فَمَنۢ"),
      WordDto(2, 2, "word", 27, 1, text_uthmani = "بَدَّلَهُۥ"),
      WordDto(3, 3, "word", 27, 1, text_uthmani = "بَعْدَ مَا"),
      WordDto(4, 4, "word", 27, 1, text_uthmani = "سَمِعَهُۥ"),
      WordDto(5, 5, "word", 27, 1, text_uthmani = "فَإِنَّمَآ"),
      WordDto(6, 6, "word", 27, 1, text_uthmani = "إِثْمُهُۥ"),
      WordDto(7, 7, "word", 27, 1, text_uthmani = "عَلَى"),
      WordDto(8, 8, "word", 27, 1, text_uthmani = "ٱلَّذِينَ"),
      WordDto(9, 9, "word", 27, 1, text_uthmani = "يُبَدِّلُونَهُۥٓ ۚ"),
      WordDto(10, 10, "word", 27, 1, text_uthmani = "إِنَّ"),
      WordDto(11, 11, "word", 27, 1, text_uthmani = "ٱللَّهَ"),
      WordDto(12, 12, "word", 27, 1, text_uthmani = "سَمِيعٌ"),
      WordDto(13, 13, "word", 27, 1, text_uthmani = "عَلِيمٌۭ"),
    ),
  )

  @Before
  fun setUp() {
    app = ApplicationProvider.getApplicationContext()
    phrasesRaw = app.assets.open(MutashabihatRepository.ASSET_PHRASES_PATH)
      .bufferedReader(Charsets.UTF_8).use { it.readText() }
    phraseVersesRaw = app.assets.open(MutashabihatRepository.ASSET_PHRASE_VERSES_PATH)
      .bufferedReader(Charsets.UTF_8).use { it.readText() }
  }

  @Test
  fun bundledAssets_haveExactExpectedByteSizesAndKeyCounts() {
    val phrasesBytes = app.assets.open(MutashabihatRepository.ASSET_PHRASES_PATH).use { it.readBytes() }
    val pvBytes = app.assets.open(MutashabihatRepository.ASSET_PHRASE_VERSES_PATH).use { it.readBytes() }
    assertEquals(133_899, phrasesBytes.size)
    assertEquals(41_256, pvBytes.size)

    val index = MutashabihatIndex.fromRawJson(
      phrasesJson = phrasesRaw,
      phraseVersesJson = phraseVersesRaw,
      verses = emptyList(),
      surahs = sampleSurahs,
    )
    assertEquals(814, index.totalPhrasesCount)
    assertEquals(2_232, index.totalIndexedVersesCount)
  }

  @Test
  fun wordRangeCheck_2_23_words15To17_equalsMinDoonAllah() {
    val extracted = MutashabihatTextHighlighter.extractWordsText(
      ayahText = verse2_23.text_uthmani!!,
      fromWord = 15,
      toWord = 17,
    )
    assertEquals("مِّن دُونِ ٱللَّهِ", extracted)
    assertEquals("من دون الله", QuranWordSearchNormalizer.normalizeKey(extracted))
  }

  @Test
  fun wordRangeCheck_waqfMarksAndMergedWordsRemainExact() {
    // 2:255 phrase 16251 = [14, 19] -> "مَا فِى ٱلسَّمَـٰوَٰتِ وَمَا فِى ٱلْأَرْضِ"
    val extracted255 = MutashabihatTextHighlighter.extractWordsText(
      ayahText = verse2_255.text_uthmani!!,
      fromWord = 14,
      toWord = 19,
    )
    assertEquals("ما فى السموت وما فى الأرض", QuranWordSearchNormalizer.normalizeKey(extracted255))

    // 2:181 phrase 15774 = [10, 13] -> "إِنَّ ٱللَّهَ سَمِيعٌ عَلِيمٌ"
    val extracted181 = MutashabihatTextHighlighter.extractWordsText(
      ayahText = verse2_181.text_uthmani!!,
      fromWord = 10,
      toWord = 13,
      apiWords = verse2_181.words,
    )
    assertEquals("إن الله سميع عليم", QuranWordSearchNormalizer.normalizeKey(extracted181))
  }

  @Test
  fun orderingAndCountAndMerging_2_23_isSortedBySurahThenAyahWithUniqueEntries() {
    val index = MutashabihatIndex.fromRawJson(
      phrasesJson = phrasesRaw,
      phraseVersesJson = phraseVersesRaw,
      verses = listOf(verse2_23, verse2_107, verse29_17),
      surahs = sampleSurahs,
    )
    val result = index.query(surahId = 2, ayahNumber = 23)

    // Current ayah itself must not appear in similarAyahs
    assertTrue(result.similarAyahs.none { it.verseKey == "2:23" })
    // All entries unique
    assertEquals(result.similarAyahs.map { it.verseKey }.distinct().size, result.similarAyahs.size)
    // Strict surah ascending then ayah ascending
    val keys = result.similarAyahs.map { it.surahId to it.ayahNumber }
    assertEquals(keys.sortedWith(compareBy({ it.first }, { it.second })), keys)

    // Count & status line match
    assertTrue(result.similarAyahs.isNotEmpty())
    assertEquals(
      "متوفر: ${com.example.data.prayer.PrayerFormatters.toArabicIndicDigits(result.similarAyahs.size)} آية متشابهة",
      formatMutashabihatStatusLine(result.similarAyahs.size),
    )

    // 2:107 shares both phrases 50 and 16379 -> merged into ONE entry with both phrases
    val entry2_107 = result.similarAyahs.firstOrNull { it.verseKey == "2:107" }
    assertNotNull(entry2_107)
    assertEquals(setOf("50", "16379"), entry2_107!!.sharedPhrases.map { it.phraseId }.toSet())
    assertEquals(1, entry2_107.highlightCharRanges.size)
    val range107 = entry2_107.highlightCharRanges.first()
    assertEquals(
      "من دون الله",
      QuranWordSearchNormalizer.normalizeKey(entry2_107.ayahText.substring(range107.first, range107.last + 1)),
    )

    // 29:17 has both phrases (50 at [13,15],[3,5] and 16379 at [12,14]) -> merged into ONE entry
    val entry29_17 = result.similarAyahs.firstOrNull { it.verseKey == "29:17" }
    assertNotNull(entry29_17)
    assertEquals(setOf("50", "16379"), entry29_17!!.sharedPhrases.map { it.phraseId }.toSet())
    assertEquals(2, entry29_17.highlightCharRanges.size)
    val highlightedSnippets = entry29_17.highlightCharRanges.map { r ->
      QuranWordSearchNormalizer.normalizeKey(entry29_17.ayahText.substring(r.first, r.last + 1))
    }
    assertEquals(listOf("من دون الله", "من دون الله لا"), highlightedSnippets)
  }

  @Test
  fun emptyState_ayahWithNoMutashabihat_showsUnavailableStatus() {
    val index = MutashabihatIndex.fromRawJson(
      phrasesJson = phrasesRaw,
      phraseVersesJson = phraseVersesRaw,
      verses = emptyList(),
      surahs = sampleSurahs,
    )
    val res1_1 = index.query(surahId = 1, ayahNumber = 1)
    assertTrue(res1_1.similarAyahs.isEmpty())
    assertEquals(
      "غير متوفر: لا توجد آيات متشابهة لهذه الآية",
      formatMutashabihatStatusLine(res1_1.similarAyahs.size),
    )
  }

  @Test
  fun navigation_crossesSurahBoundariesAndDisablesEndpoints() {
    val index = MutashabihatIndex.fromRawJson(
      phrasesJson = phrasesRaw,
      phraseVersesJson = phraseVersesRaw,
      verses = emptyList(),
      surahs = sampleSurahs,
    )

    // First ayah of Al-Fatiha: no previous, next is 1:2
    val first = index.query(1, 1)
    assertNull(first.previousAyah)
    assertEquals(1, first.nextAyah?.surahId)
    assertEquals(2, first.nextAyah?.ayahNumber)

    // Last ayah of Al-Fatiha (1:7): next crosses to 2:1
    val lastFatiha = index.query(1, 7)
    assertEquals(2, lastFatiha.nextAyah?.surahId)
    assertEquals(1, lastFatiha.nextAyah?.ayahNumber)

    // First ayah of Al-Baqarah (2:1): previous crosses back to 1:7
    val firstBaqarah = index.query(2, 1)
    assertEquals(1, firstBaqarah.previousAyah?.surahId)
    assertEquals(7, firstBaqarah.previousAyah?.ayahNumber)

    // First ayah of An-Nas (114:1): previous crosses back to 113:5
    val firstNas = index.query(114, 1)
    assertEquals(113, firstNas.previousAyah?.surahId)
    assertEquals(5, firstNas.previousAyah?.ayahNumber)

    // Last ayah of An-Nas (114:6): no next
    val lastNas = index.query(114, 6)
    assertEquals(114, lastNas.previousAyah?.surahId)
    assertEquals(5, lastNas.previousAyah?.ayahNumber)
    assertNull(lastNas.nextAyah)
  }

  @Test
  fun repository_buildsLazilyInMemoryWithoutNetwork() = runBlocking {
    val repo = MutashabihatRepository(app, VerifiedDiskCache(app))
    assertNull(repo.getCachedIndexOrNull())

    val first = repo.ensureIndexReady(fallbackSurahs = sampleSurahs).getOrThrow()
    val second = repo.ensureIndexReady(fallbackSurahs = sampleSurahs).getOrThrow()
    assertSame(first, second)
    assertEquals(814, first.totalPhrasesCount)
    assertEquals(2_232, first.totalIndexedVersesCount)
  }
}
