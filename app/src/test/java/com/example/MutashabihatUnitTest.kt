package com.example

import android.app.Application
import androidx.compose.ui.graphics.Color
import androidx.core.content.res.ResourcesCompat
import androidx.test.core.app.ApplicationProvider
import com.example.data.integrity.Sha256Integrity
import com.example.data.integrity.VerifiedDiskCache
import com.example.data.mutashabihat.MutashabihatIndex
import com.example.data.mutashabihat.MutashabihatRepository
import com.example.data.mutashabihat.MutashabihatTextHighlighter
import com.example.data.quran.SurahMeta
import com.example.data.quran.VerseDto
import com.example.ui.components.buildMutashabihatHighlightedText
import com.example.ui.components.formatMutashabihatMenuLabel
import com.example.ui.components.formatMutashabihatStatusLine
import com.example.ui.components.resolveMutashabihatQuranFontFamily
import com.example.ui.theme.AmiriFontFamily
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MutashabihatUnitTest {

  private lateinit var app: Application

  private val sampleSurahs = listOf(
    SurahMeta(1, "الفاتحة", 5, 7, false, 1, 1, true),
    SurahMeta(2, "البقرة", 87, 286, true, 2, 49, false),
    SurahMeta(3, "آل عمران", 89, 200, true, 50, 76, false),
    SurahMeta(11, "هود", 52, 123, true, 221, 235, true),
    SurahMeta(27, "النمل", 48, 93, true, 377, 385, true),
    SurahMeta(29, "العنكبوت", 85, 69, true, 396, 404, true),
    SurahMeta(30, "الروم", 84, 60, true, 404, 410, true),
    SurahMeta(31, "لقمان", 57, 34, true, 411, 414, true),
    SurahMeta(32, "السجدة", 75, 30, true, 415, 417, true),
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
  private val verse3_1 = VerseDto(294, "3:1", 50, 3, 5, text_uthmani = "الٓمٓ")
  private val verse7_1 = VerseDto(955, "7:1", 151, 8, 16, text_uthmani = "الٓمٓصٓ")
  private val verse29_1 = VerseDto(3341, "29:1", 396, 20, 40, text_uthmani = "الٓمٓ")
  private val verse30_1 = VerseDto(3410, "30:1", 404, 21, 41, text_uthmani = "الٓمٓ")
  private val verse31_1 = VerseDto(3470, "31:1", 411, 21, 41, text_uthmani = "الٓمٓ")
  private val verse32_1 = VerseDto(3504, "32:1", 415, 21, 42, text_uthmani = "الٓمٓ")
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
  fun singleWordAyah2_1_matchesAllFiveOccurrencesWithDefaultChipAndMenuCountIs5() {
    val index = MutashabihatIndex.fromVerses(
      verses = basmalahCorpus + listOf(verse3_1, verse7_1, verse29_1, verse30_1, verse31_1, verse32_1),
      surahs = sampleSurahs,
    )

    // Default chip (minConsecutiveWords = 2) clamps effectiveMin = min(2, 1) = 1
    val resDefault = index.query(2, 1)
    assertEquals(
      listOf("3:1", "29:1", "30:1", "31:1", "32:1"),
      resDefault.similarAyahs.map { it.verseKey },
    )
    assertTrue(resDefault.similarAyahs.none { it.verseKey == "2:1" })
    assertEquals(5, index.countDefaultMatches(2, 1))
    assertEquals("المتشابهات • ٥ آية", formatMutashabihatMenuLabel(index.countDefaultMatches(2, 1)))

    // Even with min=5 chip on 1-word ayah, effectiveMin = 1
    val resMin5 = index.query(2, 1, minConsecutiveWords = 5)
    assertEquals(
      listOf("3:1", "29:1", "30:1", "31:1", "32:1"),
      resMin5.similarAyahs.map { it.verseKey },
    )
  }

  @Test
  fun minWordsFilter_clampsToAyahWordCountAndNarrowsLongerAyahs() {
    val longA = VerseDto(7001, "10:1", 208, 11, 21, text_uthmani = "إِنَّا أَنزَلْنَا إِلَيْكَ ٱلْكِتَابَ بِٱلْحَقِّ لِتَحْكُمَ")
    val longB = VerseDto(7002, "10:2", 208, 11, 21, text_uthmani = "وَقَدْ أَنزَلْنَا إِلَيْكَ ٱلْكِتَابَ بِٱلْحَقِّ فَٱحْكُمْ")
    val index = MutashabihatIndex.fromVerses(basmalahCorpus + listOf(longA, longB), sampleSurahs)

    // 2-word ayah (1:3) with 5-word chip behaves as 2 words: effectiveMin = min(5, 2) = 2
    val twoWordWith5 = index.query(1, 3, minConsecutiveWords = 5)
    assertEquals(5, twoWordWith5.minConsecutiveWords)
    assertEquals(
      listOf("1:1", "2:163", "27:30", "41:2", "59:22"),
      twoWordWith5.similarAyahs.map { it.verseKey },
    )

    // 4-word ayah (1:1): min 2 vs min 3 vs min 4 (clamped from 5 -> 4)
    val min2 = index.query(1, 1, minConsecutiveWords = 2)
    val min3 = index.query(1, 1, minConsecutiveWords = 3)
    val min4 = index.query(1, 1, minConsecutiveWords = 4)
    assertEquals(listOf("1:3", "2:163", "11:41", "27:30", "41:2", "59:22"), min2.similarAyahs.map { it.verseKey })
    assertEquals(listOf("27:30"), min3.similarAyahs.map { it.verseKey })
    assertEquals(listOf("27:30"), min4.similarAyahs.map { it.verseKey })

    // 6-word ayah (10:1) shares 4 consecutive words with 10:2, so min 4 matches and min 5 excludes it
    assertEquals(listOf("10:2"), index.query(10, 1, minConsecutiveWords = 4).similarAyahs.map { it.verseKey })
    assertTrue(index.query(10, 1, minConsecutiveWords = 5).similarAyahs.isEmpty())

    // 1-word chip ("كلمة فأكثر") on 1:1 includes single-word matches too
    val min1 = index.query(1, 1, minConsecutiveWords = 1)
    assertTrue(min1.similarAyahs.any { it.verseKey == "1:3" })
    assertTrue(min1.similarAyahs.any { it.verseKey == "11:41" })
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

  @Test
  fun amiriQuranFont_isBundledAndVerifiedInManifestAndLoadsCleanly() {
    val expectedSha = "e2a47644762d16bdfb6d33e0d8db8c6ff30beae84150ef5a705316bbd829455c"
    val fontFile = listOf(
      File("src/main/res/font/amiri_quran.ttf"),
      File("app/src/main/res/font/amiri_quran.ttf"),
    ).firstOrNull { it.exists() } ?: error("Missing res/font/amiri_quran.ttf")
    assertEquals(136_920L, fontFile.length())
    assertEquals(expectedSha, Sha256Integrity.sha256Hex(fontFile))

    val manifestJson = app.assets.open("quran/manifest.sha256.json").bufferedReader().use { it.readText() }
    val files = JSONObject(manifestJson).getJSONArray("files")
    var manifestSha: String? = null
    for (i in 0 until files.length()) {
      val obj = files.getJSONObject(i)
      if (obj.getString("path") == "res/font/amiri_quran.ttf") {
        manifestSha = obj.getString("sha256")
      }
    }
    assertEquals(expectedSha, manifestSha)

    val loadedTypeface = ResourcesCompat.getFont(app, R.font.amiri_quran)
    assertNotNull(loadedTypeface)
    assertNotEquals(AmiriFontFamily, resolveMutashabihatQuranFontFamily(app))
  }

  @Test
  fun highlighting_preservesWholeWordsAndAlifLamMimWithoutFontWeightBreak() {
    val text = verse2_1.text_uthmani!!
    val tokens = MutashabihatTextHighlighter.tokenizeWords(text)
    assertEquals(1, tokens.size)
    assertEquals(0 until text.length, tokens.first().charRange)

    val annotated = buildMutashabihatHighlightedText(
      text = text,
      ranges = listOf(tokens.first().charRange),
      highlightBg = Color(0x331B5E20),
      highlightColor = Color(0xFF1B5E20),
    )
    assertEquals(text, annotated.text)
    assertEquals(1, annotated.spanStyles.size)
    val span = annotated.spanStyles.first()
    assertEquals(0, span.start)
    assertEquals(text.length, span.end)
    assertNull(span.item.fontWeight)
  }
}
