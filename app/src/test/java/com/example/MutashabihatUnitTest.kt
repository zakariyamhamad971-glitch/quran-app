package com.example

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.example.data.integrity.VerifiedDiskCache
import com.example.data.mutashabihat.MutashabihatIndex
import com.example.data.mutashabihat.MutashabihatRepository
import com.example.data.mutashabihat.MutashabihatTextHighlighter
import com.example.data.quran.SurahMeta
import com.example.data.quran.VerseDto
import com.example.ui.components.formatMutashabihatMenuLabel
import com.example.ui.components.formatMutashabihatStatusLine
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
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

  private val sampleSurahs = listOf(
    SurahMeta(1, "الفاتحة", 5, 7, false, 1, 1, true),
    SurahMeta(2, "البقرة", 87, 286, true, 2, 49, false),
    SurahMeta(11, "هود", 52, 123, true, 221, 235, true),
    SurahMeta(27, "النمل", 48, 93, true, 377, 385, true),
    SurahMeta(41, "فصلت", 61, 54, true, 477, 482, true),
    SurahMeta(59, "الحشر", 101, 24, true, 545, 548, false),
    SurahMeta(113, "الفلق", 20, 5, true, 604, 604, true),
    SurahMeta(114, "الناس", 21, 6, true, 604, 604, true),
  )

  private val verse1_1 = VerseDto(1, "1:1", 1, 1, 1, text_uthmani = "بِسْمِ ٱللَّهِ ٱلرَّحْمَـٰنِ ٱلرَّحِيمِ")
  private val verse1_2 = VerseDto(2, "1:2", 1, 1, 1, text_uthmani = "ٱلْحَمْدُ لِلَّهِ رَبِّ ٱلْعَـٰلَمِينَ")
  private val verse1_3 = VerseDto(3, "1:3", 1, 1, 1, text_uthmani = "ٱلرَّحْمَـٰنِ ٱلرَّحِيمِ")
  private val verse1_7 = VerseDto(7, "1:7", 1, 1, 1, text_uthmani = "صِرَٰطَ ٱلَّذِينَ أَنْعَمْتَ عَلَيْهِمْ غَيْرِ ٱلْمَغْضُوبِ عَلَيْهِمْ وَلَا ٱلضَّآلِّينَ")
  private val verse2_1 = VerseDto(8, "2:1", 2, 1, 1, text_uthmani = "الٓمٓ")
  private val verse2_163 = VerseDto(170, "2:163", 24, 2, 3, text_uthmani = "وَإِلَـٰهُكُمْ إِلَـٰهٌ وَٰحِدٌ ۖ لَّآ إِلَـٰهَ إِلَّا هُوَ ٱلرَّحْمَـٰنُ ٱلرَّحِيمُ")
  private val verse2_181 = VerseDto(188, "2:181", 27, 2, 3, text_uthmani = "فَمَنۢ بَدَّلَهُۥ بَعْدَ مَا سَمِعَهُۥ فَإِنَّمَآ إِثْمُهُۥ عَلَى ٱلَّذِينَ يُبَدِّلُونَهُۥٓ ۚ إِنَّ ٱللَّهَ سَمِيعٌ عَلِيمٌ")
  private val verse2_255 = VerseDto(262, "2:255", 42, 3, 5, text_uthmani = "ٱللَّهُ لَآ إِلَـٰهَ إِلَّا هُوَ ٱلْحَىُّ ٱلْقَيُّومُ ۚ لَا تَأْخُذُهُۥ سِنَةٌ وَلَا نَوْمٌ ۚ لَّهُۥ مَا فِى ٱلسَّمَـٰوَٰتِ وَمَا فِى ٱلْأَرْضِ ۗ")
  private val verse11_41 = VerseDto(1514, "11:41", 226, 12, 23, text_uthmani = "۞ وَقَالَ ٱرْكَبُوا۟ فِيهَا بِسْمِ ٱللَّهِ مَجْر۪ىٰهَا وَمُرْسَىٰهَآ ۚ إِنَّ رَبِّى لَغَفُورٌ رَّحِيمٌ")
  private val verse27_30 = VerseDto(3189, "27:30", 379, 19, 38, text_uthmani = "إِنَّهُۥ مِن سُلَيْمَـٰنَ وَإِنَّهُۥ بِسْمِ ٱللَّهِ ٱلرَّحْمَـٰنِ ٱلرَّحِيمِ")
  private val verse41_2 = VerseDto(4220, "41:2", 477, 24, 48, text_uthmani = "تَنزِيلٌ مِّنَ ٱلرَّحْمَـٰنِ ٱلرَّحِيمِ")
  private val verse59_22 = VerseDto(5148, "59:22", 548, 28, 55, text_uthmani = "هُوَ ٱللَّهُ ٱلَّذِى لَآ إِلَـٰهَ إِلَّا هُوَ ۖ عَـٰلِمُ ٱلْغَيْبِ وَٱلشَّهَـٰدَةِ ۖ هُوَ ٱلرَّحْمَـٰنُ ٱلرَّحِيمُ")
  private val verse59_23_like = VerseDto(9901, "2:10", 3, 1, 1, text_uthmani = "بَعْدَ مَا جَآءَكَ مِنَ ٱلْعِلْمِ")
  private val verse2_23 = VerseDto(
    30,
    "2:23",
    4,
    1,
    1,
    text_uthmani = "وَإِن كُنتُمْ فِى رَيْبٍ مِّمَّا نَزَّلْنَا عَلَىٰ عَبْدِنَا فَأْتُوا۟ بِسُورَةٍ مِّن مِّثْلِهِۦ وَٱدْعُوا۟ شُهَدَآءَكُم مِّن دُونِ ٱللَّهِ إِن كُنتُمْ صَـٰدِقِينَ",
  )

  private val basmalahCorpus = listOf(
    verse1_1, verse1_2, verse1_3, verse1_7, verse2_1, verse2_163,
    verse11_41, verse27_30, verse41_2, verse59_22,
  )

  @Before
  fun setUp() {
    app = ApplicationProvider.getApplicationContext()
  }

  @Test
  fun legacyAssetFiles_remainUntouchedOnDisk() {
    val phrasesBytes = app.assets.open("mutashabihat/phrases.json").use { it.readBytes() }
    val pvBytes = app.assets.open("mutashabihat/phrase_verses.json").use { it.readBytes() }
    assertEquals(133_899, phrasesBytes.size)
    assertEquals(41_256, pvBytes.size)
  }

  @Test
  fun tokenizationAndNormalization_skipsStandaloneWaqfAndRubMarksAndSplitsMergedWords() {
    // 11:41 has standalone rub el-hizb `۞` and waqf `ۚ`
    val tokens1141 = MutashabihatTextHighlighter.tokenizeWords(verse11_41.text_uthmani!!)
    assertEquals(
      listOf("وقال", "اركبوا", "فيها", "بسم", "الله", "مجرىها", "ومرسىها", "إن", "ربى", "لغفور", "رحيم"),
      tokens1141.map { it.normalized },
    )

    // Hamza seats and ya/alef-maqsura remain distinct (أ vs إ vs ء, ي vs ى)
    assertEquals("إن", MutashabihatTextHighlighter.normalizeWord("إِنَّ"))
    assertEquals("أن", MutashabihatTextHighlighter.normalizeWord("أَنْ"))
    assertEquals("على", MutashabihatTextHighlighter.normalizeWord("عَلَىٰ"))
    assertEquals("القيوم", MutashabihatTextHighlighter.normalizeWord("ٱلْقَيُّومُ"))

    // 2:181 "بَعْدَ مَا" tokenizes cleanly as two words ("بعد", "ما")
    val tokens181 = MutashabihatTextHighlighter.tokenizeWords(verse2_181.text_uthmani!!)
    val badIdx = tokens181.indexOfFirst { it.normalized == "بعد" }
    assertTrue(badIdx >= 0)
    assertEquals("ما", tokens181[badIdx + 1].normalized)

    // Matching 2:181 with another ayah containing "بعد ما" highlights "بَعْدَ مَا"
    val idx = MutashabihatIndex.fromVerses(listOf(verse2_181, verse59_23_like), sampleSurahs)
    val res = idx.query(surahId = 2, ayahNumber = 181)
    assertEquals(1, res.similarAyahs.size)
    val hit = res.similarAyahs.first()
    val range = hit.highlightCharRanges.first()
    assertEquals("بَعْدَ مَا", hit.ayahText.substring(range.first, range.last + 1))
  }

  @Test
  fun bigramMatching_matchesBeginningMiddleAndEnd_andExcludesSingleWordMatches() {
    val index = MutashabihatIndex.fromVerses(
      verses = listOf(verse1_1, verse1_2, verse2_23, verse2_255),
      surahs = sampleSurahs,
    )
    // 1:1 shares only single word "ٱلْحَمْدُ"? No, 1:1 has no shared bigram with 1:2, 2:23, or 2:255
    // (1:1 shares "الله" only as a single word with 2:255 / 2:23, which must NOT match in minWords=2)
    val res1_1 = index.query(1, 1, minConsecutiveWords = 2)
    assertTrue(res1_1.similarAyahs.isEmpty())

    // Middle-to-end match test
    val middle = VerseDto(100, "2:20", 4, 1, 1, text_uthmani = "أَوَّلُ ٱلْقَوْلِ بَيْنَ يَدَيْهِ آخِرُهُ")
    val end = VerseDto(101, "2:21", 4, 1, 1, text_uthmani = "مَا كَانَ بَيْنَ يَدَيْهِ")
    val begin = VerseDto(102, "2:22", 4, 1, 1, text_uthmani = "بَيْنَ يَدَيْهِ هُدًى")
    val posIndex = MutashabihatIndex.fromVerses(listOf(middle, end, begin), sampleSurahs)
    val posRes = posIndex.query(2, 20, minConsecutiveWords = 2)
    assertEquals(listOf("2:21", "2:22"), posRes.similarAyahs.map { it.verseKey })
  }

  @Test
  fun ayah1_1_matchesAllExpectedAyahsInOrderAndExcludesSelf() {
    val index = MutashabihatIndex.fromVerses(basmalahCorpus, sampleSurahs)
    val res = index.query(surahId = 1, ayahNumber = 1, minConsecutiveWords = 2)

    // Current ayah 1:1 excluded
    assertTrue(res.similarAyahs.none { it.verseKey == "1:1" })

    // Includes 1:3, 2:163, 27:30, 41:2 plus 11:41 and 59:22 strictly sorted by (surahId, ayahNumber)
    assertEquals(
      listOf("1:3", "2:163", "11:41", "27:30", "41:2", "59:22"),
      res.similarAyahs.map { it.verseKey },
    )
    assertEquals(6, index.countDefaultMatches(1, 1, minWords = 2))

    // Verify 27:30 highlights maximal 4-word run "بِسْمِ ٱللَّهِ ٱلرَّحْمَـٰنِ ٱلرَّحِيمِ"
    val entry27_30 = res.similarAyahs.first { it.verseKey == "27:30" }
    assertEquals(1, entry27_30.highlightCharRanges.size)
    val r27 = entry27_30.highlightCharRanges.first()
    assertEquals(
      "بِسْمِ ٱللَّهِ ٱلرَّحْمَـٰنِ ٱلرَّحِيمِ",
      entry27_30.ayahText.substring(r27.first, r27.last + 1),
    )

    // Verify 11:41 highlights "بِسْمِ ٱللَّهِ"
    val entry11_41 = res.similarAyahs.first { it.verseKey == "11:41" }
    val r11 = entry11_41.highlightCharRanges.first()
    assertEquals(
      "بِسْمِ ٱللَّهِ",
      entry11_41.ayahText.substring(r11.first, r11.last + 1),
    )
  }

  @Test
  fun minWordsFilter_narrowsResultsStrictlyFrom2To5() {
    val index = MutashabihatIndex.fromVerses(basmalahCorpus, sampleSurahs)

    val min2 = index.query(1, 1, minConsecutiveWords = 2)
    val min3 = index.query(1, 1, minConsecutiveWords = 3)
    val min4 = index.query(1, 1, minConsecutiveWords = 4)
    val min5 = index.query(1, 1, minConsecutiveWords = 5)

    assertEquals(listOf("1:3", "2:163", "11:41", "27:30", "41:2", "59:22"), min2.similarAyahs.map { it.verseKey })
    assertEquals(listOf("27:30"), min3.similarAyahs.map { it.verseKey })
    assertEquals(listOf("27:30"), min4.similarAyahs.map { it.verseKey })
    assertTrue(min5.similarAyahs.isEmpty())
  }

  @Test
  fun wordAndPhraseSelection_countsExactAyahsContainingConsecutivePhrase() {
    val index = MutashabihatIndex.fromVerses(basmalahCorpus, sampleSurahs)

    // Select words [0..1] in 1:1 -> "بِسْمِ ٱللَّهِ" (only 1:1, 11:41, 27:30 contain consecutive "بسم الله")
    val phraseRes = index.query(surahId = 1, ayahNumber = 1, selectedWordRange = 0..1)
    assertEquals(listOf("1:1", "11:41", "27:30"), phraseRes.similarAyahs.map { it.verseKey })
    assertEquals("بِسْمِ ٱللَّهِ", phraseRes.selectedPhraseDisplay)
    assertEquals(
      "٣ آية تحتوي على: بِسْمِ ٱللَّهِ",
      formatMutashabihatStatusLine(phraseRes.similarAyahs.size, phraseRes.selectedPhraseDisplay),
    )

    // Select single word [3..3] in 1:1 -> "ٱلرَّحِيمِ" (matches 1:1, 1:3, 2:163, 27:30, 41:2, 59:22)
    val singleWordRes = index.query(surahId = 1, ayahNumber = 1, selectedWordRange = 3..3)
    assertEquals(
      listOf("1:1", "1:3", "2:163", "27:30", "41:2", "59:22"),
      singleWordRes.similarAyahs.map { it.verseKey },
    )
    assertEquals("ٱلرَّحِيمِ", singleWordRes.selectedPhraseDisplay)
  }

  @Test
  fun navigation_crossesSurahBoundariesAndDisablesEndpoints() {
    val index = MutashabihatIndex.fromVerses(
      verses = listOf(verse1_1, verse1_7, verse2_1),
      surahs = sampleSurahs,
    )

    val first = index.query(1, 1)
    assertNull(first.previousAyah)
    assertEquals(1, first.nextAyah?.surahId)
    assertEquals(2, first.nextAyah?.ayahNumber)

    val lastFatiha = index.query(1, 7)
    assertEquals(2, lastFatiha.nextAyah?.surahId)
    assertEquals(1, lastFatiha.nextAyah?.ayahNumber)

    val firstBaqarah = index.query(2, 1)
    assertEquals(1, firstBaqarah.previousAyah?.surahId)
    assertEquals(7, firstBaqarah.previousAyah?.ayahNumber)

    val firstNas = index.query(114, 1)
    assertEquals(113, firstNas.previousAyah?.surahId)
    assertEquals(5, firstNas.previousAyah?.ayahNumber)

    val lastNas = index.query(114, 6)
    assertEquals(114, lastNas.previousAyah?.surahId)
    assertEquals(5, lastNas.previousAyah?.ayahNumber)
    assertNull(lastNas.nextAyah)
  }

  @Test
  fun menuLabel_formatsMatchedCountAndUnavailableState() {
    val index = MutashabihatIndex.fromVerses(basmalahCorpus, sampleSurahs)
    val countWithMatches = index.countDefaultMatches(1, 1, minWords = 2)
    val countWithoutMatches = index.countDefaultMatches(1, 2, minWords = 2)

    assertEquals(6, countWithMatches)
    assertEquals(0, countWithoutMatches)
    assertEquals("المتشابهات • ٦ آية", formatMutashabihatMenuLabel(countWithMatches))
    assertEquals("المتشابهات • غير متوفر", formatMutashabihatMenuLabel(countWithoutMatches))
  }

  @Test
  fun repository_buildsLazilyInMemoryFromVerifiedDiskCacheWithoutNetwork() = runBlocking {
    val cache = VerifiedDiskCache(app)
    val samplePageJson = """
      {
        "verses": [
          {"id": 1, "verse_key": "1:1", "page_number": 1, "juz_number": 1, "hizb_number": 1, "text_uthmani": "بِسْمِ ٱللَّهِ ٱلرَّحْمَـٰنِ ٱلرَّحِيمِ"},
          {"id": 3, "verse_key": "1:3", "page_number": 1, "juz_number": 1, "hizb_number": 1, "text_uthmani": "ٱلرَّحْمَـٰنِ ٱلرَّحِيمِ"}
        ]
      }
    """.trimIndent().toByteArray(Charsets.UTF_8)
    cache.writeVerifiedBytes("api/page_1.json", samplePageJson)

    val repo = MutashabihatRepository(app, cache)
    assertNull(repo.getCachedIndexOrNull())

    val first = repo.ensureIndexReady(fallbackSurahs = sampleSurahs).getOrThrow()
    val second = repo.ensureIndexReady(fallbackSurahs = sampleSurahs).getOrThrow()
    assertSame(first, second)
    assertEquals(2, first.totalIndexedVersesCount)
    assertEquals(listOf("1:3"), first.query(1, 1).similarAyahs.map { it.verseKey })
  }
}
