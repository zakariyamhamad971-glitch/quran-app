package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.downloads.TafsirDownloadQueueStore
import com.example.data.quran.InsightRegistryProvider
import com.example.data.quran.InsightSourceType
import com.example.data.quran.TafsirRegistryRepository
import com.example.data.quran.TafsirVerifiedArabicOverrides
import com.example.data.storage.StorageTarget
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class TafsirOverridesAndNoTransliterationTest {

  private val sampleProvider = InsightRegistryProvider(
    id = "spa5k_tafsir_api",
    nameAr = "مكتبة التفاسير والترجمات (spa5k/tafsir_api)",
    language = "multi",
    type = InsightSourceType.TAFSIR,
    editionsUrl = "https://cdn.jsdelivr.net/gh/spa5k/tafsir_api@main/tafsir/editions.json",
    urlPattern = "https://cdn.jsdelivr.net/gh/spa5k/tafsir_api@main/tafsir/{edition}/{surah}.json",
    version = "1.0.0",
    license = "MIT",
    attribution = "spa5k/tafsir_api",
  )

  @Test
  fun resourceNumberExtraction_handlesValidAndNonNumericUrls() {
    assertEquals("250", TafsirVerifiedArabicOverrides.extractResourceNumber("https://qul.tarteel.ai/resources/tafsir/250"))
    assertEquals("251", TafsirVerifiedArabicOverrides.extractResourceNumber("https://qul.tarteel.ai/resources/tafsir/251/"))
    assertEquals("498", TafsirVerifiedArabicOverrides.extractResourceNumber("https://qul.tarteel.ai/resources/tafsir/498?v=1"))
    assertNull(TafsirVerifiedArabicOverrides.extractResourceNumber("https://quran.com/"))
    assertNull(TafsirVerifiedArabicOverrides.extractResourceNumber("https://github.com/yamanamr/quran-tafsir-jami-wajiz"))
    assertNull(TafsirVerifiedArabicOverrides.extractResourceNumber(""))
  }

  @Test
  fun parseEditionsJson_appliesVerifiedNumberedAndUnnumberedOverrides_andPreservesRawMeta() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    try {
      val repo = TafsirRegistryRepository(context, scope)
      val arr = JSONArray().apply {
        put(
          JSONObject().apply {
            put("slug", "asseraj-fi-bayan-gharib-alquran")
            put("name", "Asseraj fi Bayan Gharib AlQuran")
            put("author_name", "Asseraj fi Bayan Gharib AlQuran")
            put("language_name", "arabic")
            put("source", "https://qul.tarteel.ai/resources/tafsir/250")
          },
        )
        put(
          JSONObject().apply {
            put("slug", "english-mokhtasar")
            put("name", "English Al-Mukhtasar")
            put("author_name", "Tafsir Center for Quranic Studies")
            put("language_name", "english")
            put("source", "https://qul.tarteel.ai/resources/tafsir/266")
          },
        )
        put(
          JSONObject().apply {
            put("slug", "tagalog-mokhtasar")
            put("name", "Filipino (Tagalog) Al-Mukhtasar in interpreting the Noble Quran")
            put("author_name", "Filipino (Tagalog) Al-Mukhtasar in interpreting the Noble Quran")
            put("language_name", "tagalog")
            put("source", "https://qul.tarteel.ai/resources/tafsir/254")
          },
        )
        put(
          JSONObject().apply {
            put("slug", "malayalam-mokhtasar")
            put("name", "Malayalam Abridged Explanation of the Quran")
            put("author_name", "Malayalam Abridged Explanation of the Quran")
            put("language_name", "malayalam")
            put("source", "https://qul.tarteel.ai/resources/tafsir/256")
          },
        )
        put(
          JSONObject().apply {
            put("slug", "kyrgyz-mokhtasar")
            put("name", "Kyrgyz Mokhtasar")
            put("author_name", "Kyrgyz Mokhtasar")
            put("language_name", "kyrgyz")
            put("source", "https://qul.tarteel.ai/resources/tafsir/536")
          },
        )
        put(
          JSONObject().apply {
            put("slug", "tafsir-al-razi")
            put("name", "Tafsir Al-Razi")
            put("author_name", "Tafsir Al-Razi")
            put("language_name", "arabic")
            put("source", "https://qul.tarteel.ai/resources/tafsir/488")
          },
        )
        put(
          JSONObject().apply {
            put("slug", "ar-tafseer-tanwir-al-miqbas")
            put("name", "Tafseer Tanwir al-Miqbas")
            put("author_name", "Tanweer")
            put("language_name", "arabic")
            put("source", "https://quran.com/")
          },
        )
        put(
          JSONObject().apply {
            put("slug", "en-tafsir-ibn-abbas")
            put("name", "Tanw\u00eer al-Miqb\u00e2s min Tafs\u00eer Ibn \u2018Abb\u00e2s")
            put("author_name", "Tanw\u00eer al-Miqb\u00e2s min Tafs\u00eer Ibn \u2018Abb\u00e2s")
            put("language_name", "english")
            put("source", "https://www.altafsir.com/")
          },
        )
        put(
          JSONObject().apply {
            put("slug", "ar-tafsir-al-jami-al-wajiz")
            put("name", "Tafsir Al-Jami' Al-Wajiz")
            put("author_name", "Dr. Ayman Fathih Al-Amer")
            put("language_name", "arabic")
            put("source", "https://github.com/yamanamr/quran-tafsir-jami-wajiz")
          },
        )
      }

      val parsed = repo.parseEditionsJson(arr.toString(), sampleProvider).associateBy { it.slug }

      assertEquals("السراج في بيان غريب القرآن", parsed["asseraj-fi-bayan-gharib-alquran"]?.nameAr)
      assertEquals("Asseraj fi Bayan Gharib AlQuran", parsed["asseraj-fi-bayan-gharib-alquran"]?.originalName)
      assertEquals("https://qul.tarteel.ai/resources/tafsir/250", parsed["asseraj-fi-bayan-gharib-alquran"]?.sourceName)

      assertEquals(
        "المختصر في تفسير القرآن الكريم – الإنجليزية (مركز تفسير للدراسات القرآنية)",
        parsed["english-mokhtasar"]?.nameAr,
      )
      assertEquals("Tafsir Center for Quranic Studies", parsed["english-mokhtasar"]?.authorName)

      assertEquals("التاغالوغية", parsed["tagalog-mokhtasar"]?.languageLabelAr)
      assertEquals("المختصر في تفسير القرآن الكريم – التاغالوغية", parsed["tagalog-mokhtasar"]?.nameAr)
      assertEquals("الملايالامية", parsed["malayalam-mokhtasar"]?.languageLabelAr)
      assertEquals("القرغيزية", parsed["kyrgyz-mokhtasar"]?.languageLabelAr)

      val razi = parsed["tafsir-al-razi"]!!
      assertEquals("تفسير الرازي", razi.nameAr)
      assertEquals("Tafsir Al-Razi", razi.originalName)
      assertEquals("Tafsir Al-Razi", razi.authorName)
      assertEquals("https://qul.tarteel.ai/resources/tafsir/488", razi.sourceName)

      assertEquals("تنوير المقباس من تفسير ابن عباس", parsed["ar-tafseer-tanwir-al-miqbas"]?.nameAr)
      assertEquals("Tanweer", parsed["ar-tafseer-tanwir-al-miqbas"]?.authorName)
      assertEquals("تنوير المقباس من تفسير ابن عباس", parsed["en-tafsir-ibn-abbas"]?.nameAr)
      assertEquals("التفسير الجامع الوجيز", parsed["ar-tafsir-al-jami-al-wajiz"]?.nameAr)
      assertEquals("Dr. Ayman Fathih Al-Amer", parsed["ar-tafsir-al-jami-al-wajiz"]?.authorName)

      // Search must match BOTH Arabic override and original English name
      val searchable = TafsirRegistryRepository.normalizeSearchText(
        "${razi.nameAr} ${razi.originalName} ${razi.authorName} ${razi.sourceName}",
      )
      assertTrue(searchable.contains(TafsirRegistryRepository.normalizeSearchText("الرازي")))
      assertTrue(searchable.contains(TafsirRegistryRepository.normalizeSearchText("Al-Razi")))
    } finally {
      scope.cancel()
    }
  }

  @Test
  fun parseEditionsJson_appliesNoArabicOverrideToResourcesOutsideTable() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    try {
      val repo = TafsirRegistryRepository(context, scope)
      val arr = JSONArray().apply {
        // Explicit "Not touched" numbered items in editions.json: 490, 521, 563
        put(
          JSONObject().apply {
            put("slug", "tafsir-makhi")
            put("name", "Tafsir Makhi")
            put("author_name", "Tafsir Makhi")
            put("language_name", "arabic")
            put("source", "https://qul.tarteel.ai/resources/tafsir/490")
          },
        )
        put(
          JSONObject().apply {
            put("slug", "al-qira-at-al-mawsoo-ah-al-qur-aniyyah")
            put("name", "Al Qira'at Al Mawsoo'ah Al Qur'aniyyah")
            put("author_name", "Al Qira'at Al Mawsoo'ah Al Qur'aniyyah")
            put("language_name", "arabic")
            put("source", "https://qul.tarteel.ai/resources/tafsir/521")
          },
        )
        put(
          JSONObject().apply {
            put("slug", "ayah-dependency-graphs")
            put("name", "Ayah Dependency Graphs")
            put("author_name", "Ayah Dependency Graphs")
            put("language_name", "arabic")
            put("source", "https://qul.tarteel.ai/resources/tafsir/563")
          },
        )
        // Unknown numbered resource ID outside table
        put(
          JSONObject().apply {
            put("slug", "custom-unknown-999")
            put("name", "Unlisted External Tafsir")
            put("author_name", "External Author")
            put("language_name", "korean")
            put("source", "https://qul.tarteel.ai/resources/tafsir/999")
          },
        )
        // Unnumbered resource with mismatched language (table only maps quran.com + Tafsir Ibn Kathir + urdu)
        put(
          JSONObject().apply {
            put("slug", "en-quran-com-kathir-outside")
            put("name", "Tafsir Ibn Kathir")
            put("author_name", "Hafiz Ibn Kathir")
            put("language_name", "english")
            put("source", "https://quran.com/")
          },
        )
        // Unnumbered resource with unlisted name
        put(
          JSONObject().apply {
            put("slug", "altafsir-unlisted")
            put("name", "Unlisted Altafsir Commentary")
            put("author_name", "Unlisted Author")
            put("language_name", "english")
            put("source", "https://www.altafsir.com/")
          },
        )
      }

      val parsed = repo.parseEditionsJson(arr.toString(), sampleProvider).associateBy { it.slug }

      assertEquals("Tafsir Makhi", parsed["tafsir-makhi"]?.nameAr)
      assertEquals("Al Qira'at Al Mawsoo'ah Al Qur'aniyyah", parsed["al-qira-at-al-mawsoo-ah-al-qur-aniyyah"]?.nameAr)
      assertEquals("Ayah Dependency Graphs", parsed["ayah-dependency-graphs"]?.nameAr)
      assertEquals("Unlisted External Tafsir", parsed["custom-unknown-999"]?.nameAr)
      assertEquals("External Author", parsed["custom-unknown-999"]?.authorName)
      assertEquals("الكورية", parsed["custom-unknown-999"]?.languageLabelAr)
      assertEquals("Tafsir Ibn Kathir", parsed["en-quran-com-kathir-outside"]?.nameAr)
      assertEquals("Unlisted Altafsir Commentary", parsed["altafsir-unlisted"]?.nameAr)

      assertNull(
        TafsirVerifiedArabicOverrides.findOverrideName(
          sourceUrl = "https://qul.tarteel.ai/resources/tafsir/490",
          originalName = "Tafsir Makhi",
          languageKey = "arabic",
        ),
      )
      assertNull(
        TafsirVerifiedArabicOverrides.findOverrideName(
          sourceUrl = "https://quran.com/",
          originalName = "Tafsir Ibn Kathir",
          languageKey = "english",
        ),
      )
    } finally {
      scope.cancel()
    }
  }

  @Test
  fun queueStore_restoresVerifiedOverrideAndOriginalNameWithoutTransliteration() {
    val root = kotlin.io.path.createTempDirectory("tafsir_override_store_").toFile()
    try {
      val store1 = TafsirDownloadQueueStore(root)
      val edition = com.example.data.quran.TafsirEditionInfo(
        id = "ar-tafsir-as-saadi",
        providerId = "spa5k_tafsir_api",
        slug = "ar-tafsir-as-saadi",
        nameAr = "تفسير السعدي (الشيخ عبد الرحمن السعدي)",
        authorName = "Tafsir As-Saadi",
        languageKey = "arabic",
        languageLabelAr = "العربية",
        type = InsightSourceType.TAFSIR,
        urlPattern = "https://example.invalid/{edition}/{surah}.json",
        version = "1.0.0",
        license = "MIT",
        attribution = "spa5k",
        sourceName = "https://qul.tarteel.ai/resources/tafsir/308",
        originalName = "Tafsir As-Saadi",
      )
      store1.enqueueOrResume(edition, forceUpdateAllSurahs = false, target = StorageTarget.INTERNAL_DEFAULT)

      val store2 = TafsirDownloadQueueStore(root)
      val restored = store2.getTask("ar-tafsir-as-saadi")?.edition
      assertEquals("تفسير السعدي (الشيخ عبد الرحمن السعدي)", restored?.nameAr)
      assertEquals("Tafsir As-Saadi", restored?.originalName)
      assertEquals("https://qul.tarteel.ai/resources/tafsir/308", restored?.sourceName)
    } finally {
      root.deleteRecursively()
    }
  }
}
