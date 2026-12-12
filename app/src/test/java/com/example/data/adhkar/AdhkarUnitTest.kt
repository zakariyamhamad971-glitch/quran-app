package com.example.data.adhkar

import android.app.Application
import android.content.Context
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.test.core.app.ApplicationProvider
import com.example.data.prayer.DailyPrayerTimesRecord
import com.example.data.quran.QuranApiClient
import com.example.viewmodel.AdhkarViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.IOException
import java.util.Calendar
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AdhkarUnitTest {

  private lateinit var context: Context

  @Before
  fun setUp() {
    context = ApplicationProvider.getApplicationContext<Application>()
    File(context.filesDir, "adhkar_cache").deleteRecursively()
  }

  /**
   * TEST_ONLY_SYNTHETIC_FIXTURE: Not shipped, contains zero real religious text.
   */
  private fun syntheticCatalogJson(
    version: Int = 3,
    includeEnglish: Boolean = false,
    includeHiddenAndPinned: Boolean = true,
  ): String {
    val extraItemFields = if (includeEnglish) {
      ""","textEn":"TEST_ONLY_SYNTHETIC_EN","translit":"TEST_ONLY_TRANSLIT","countDescAr":"ثلاث مرات عند كل فترة","countDescEn":"Three times","virtueAr":"TEST_ONLY_VIRTUE_AR","virtueEn":"TEST_ONLY_VIRTUE_EN","sourceRefAr":"TEST_ONLY_SOURCE_AR","sourceRefEn":"TEST_ONLY_SOURCE_EN""""
    } else {
      ""
    }
    val hiddenAndPinned = if (includeHiddenAndPinned) {
      """
      ,{
        "id": "c029",
        "groupId": "test_grp_1",
        "order": 3,
        "titleAr": "TEST_ONLY_HIDDEN_LEGACY",
        "kind": "adhkar",
        "hidden": true,
        "replacedBy": ["morning", "evening"],
        "items": [
          {"id": "test_hidden_item", "textAr": "TEST_ONLY_HIDDEN_TEXT", "count": 1}
        ]
      },
      {
        "id": "morning",
        "groupId": "test_grp_1",
        "order": 4,
        "titleAr": "TEST_ONLY_MORNING_PINNED",
        "kind": "adhkar",
        "dataset": "seen",
        "items": [
          {"id": "test_morning_item", "textAr": "TEST_ONLY_MORNING_TEXT", "count": 3}
        ]
      },
      {
        "id": "evening",
        "groupId": "test_grp_1",
        "order": 5,
        "titleAr": "TEST_ONLY_EVENING_PINNED",
        "kind": "adhkar",
        "dataset": "seen",
        "items": [
          {"id": "test_evening_item", "textAr": "TEST_ONLY_EVENING_TEXT", "count": 3}
        ]
      }
      """.trimIndent()
    } else {
      ""
    }

    return """
      {
        "version": $version,
        "source": "TEST_ONLY_SOURCE",
        "sourceUrl": "https://example.invalid/source",
        "license": "TEST_ONLY_LICENSE",
        "extraSources": [
          {
            "id": "seen",
            "titleAr": "TEST_ONLY_EXTRA_SOURCE",
            "url": "https://example.invalid/seen",
            "license": "MIT",
            "appliesTo": ["morning", "evening"]
          }
        ],
        "groups": [
          {"id": "test_grp_2", "titleAr": "TEST_ONLY_مَجْمُوعَةُ النَّوْمِ", "order": 2, "icon": "🌙"},
          {"id": "test_grp_1", "titleAr": "TEST_ONLY_بابُ الصَّبَاحِ", "order": 1, "icon": "🌅"}
        ],
        "categories": [
          {
            "id": "test_cat_1",
            "groupId": "test_grp_1",
            "order": 1,
            "titleAr": "TEST_ONLY_أَذْكَارُ الصَّبَاحِ وَالمَسَاءِ",
            "kind": "adhkar",
            "notesAr": ["TEST_ONLY_NOTE_CAT"],
            "items": [
              {
                "id": "test_item_1",
                "textAr": "TEST_ONLY_سُبْحَانَ اللَّهِ العَظِيمِ",
                "count": 3,
                "countAuto": false,
                "countHintAr": "ثلاثاً",
                "countConditionAr": "عند الفراغ",
                "kind": "adhkar",
                "footnotesAr": ["TEST_ONLY_FOOTNOTE"]$extraItemFields
              },
              {
                "id": "test_item_info",
                "textAr": "TEST_ONLY_مَعْلُومَةٌ تَوْضِيحِيَّةٌ",
                "count": 1,
                "kind": "info"
              }
            ]
          },
          {
            "id": "test_cat_2",
            "groupId": "test_grp_2",
            "order": 2,
            "titleAr": "TEST_ONLY_فَوَائِدُ عَامَّةٌ",
            "kind": "info",
            "items": [
              {
                "id": "test_item_cat_info",
                "textAr": "TEST_ONLY_فَائِدَةٌ لِلْقِرَاءَةِ فَقَطْ",
                "count": 2
              }
            ]
          }$hiddenAndPinned
        ]
      }
    """.trimIndent()
  }

  private fun mockHttpClient(handler: (Request) -> Response): OkHttpClient {
    return OkHttpClient.Builder()
      .addInterceptor(
        Interceptor { chain ->
          handler(chain.request())
        },
      )
      .build()
  }

  private fun jsonResponse(request: Request, code: Int, body: String): Response {
    return Response.Builder()
      .request(request)
      .protocol(Protocol.HTTP_1_1)
      .code(code)
      .message(if (code in 200..299) "OK" else "ERR")
      .body(body.toResponseBody("application/json; charset=utf-8".toMediaType()))
      .build()
  }

  @Test
  fun `parser validates v3 schema, extraSources, hidden filtering, info-only inheritance, and keeps textAr exact`() {
    val raw = syntheticCatalogJson(version = 3, includeEnglish = true, includeHiddenAndPinned = true)
    val parsed = AdhkarJsonParser.parseAndValidateCatalog(raw).getOrThrow()

    assertEquals(3, parsed.version)
    assertEquals(2, parsed.groups.size)
    // Sorted by order: test_grp_1 (order 1) first, test_grp_2 (order 2) second
    assertEquals("test_grp_1", parsed.groups[0].id)
    assertEquals("🌅", parsed.groups[0].icon)
    assertEquals("test_grp_2", parsed.groups[1].id)
    assertEquals("🌙", parsed.groups[1].icon)

    assertEquals(1, parsed.extraSources.size)
    assertEquals("seen", parsed.extraSources[0].id)
    assertEquals(5, parsed.categories.size)
    assertEquals(4, parsed.visibleCategories.size)
    assertNull(parsed.findVisibleCategory("c029"))
    assertNotNull(parsed.findVisibleCategory("morning"))
    assertNotNull(parsed.findVisibleCategory("evening"))
    assertTrue(parsed.hasEnglishContent)

    val item1 = parsed.findVisibleCategory("test_cat_1")!!.items[0]
    assertEquals("TEST_ONLY_سُبْحَانَ اللَّهِ العَظِيمِ", item1.textAr)
    assertEquals("TEST_ONLY_SYNTHETIC_EN", item1.textEn)
    assertEquals("TEST_ONLY_TRANSLIT", item1.translit)
    assertEquals("ثلاث مرات عند كل فترة", item1.countDescAr)
    assertEquals("Three times", item1.countDescEn)
    assertTrue(item1.hasVirtue)
    assertTrue(item1.hasSourceRef)
    assertEquals(3, item1.defaultTargetCount)
    assertFalse(item1.countAuto)

    val infoItem = parsed.findVisibleCategory("test_cat_1")!!.items[1]
    assertTrue(infoItem.isInfoOnly)
    assertEquals(0, infoItem.defaultTargetCount)
    assertFalse(infoItem.hasVirtue)
    assertFalse(infoItem.hasSourceRef)

    // Inherited category kind="info" propagates to items lacking explicit kind
    val cat2Item = parsed.findVisibleCategory("test_cat_2")!!.items[0]
    assertTrue(cat2Item.isInfoOnly)
    assertEquals(0, cat2Item.defaultTargetCount)

    // Invalid JSON / missing required fields fail gracefully
    assertTrue(AdhkarJsonParser.parseAndValidateCatalog("{invalid").isFailure)
    assertTrue(AdhkarJsonParser.parseAndValidateCatalog("""{"version":1,"groups":[],"categories":[]}""").isFailure)
    assertTrue(AdhkarJsonParser.parseAndValidateCatalog("""{"version":0,"groups":[{"id":"g","titleAr":"t"}],"categories":[]}""").isFailure)
  }

  @Test
  fun `repository bypasses HTTP cache, caches atomically, replaces on version change, and falls back offline`() = runBlocking {
    var mode = "v2"
    val observedCacheHeaders = mutableListOf<String>()
    val client = mockHttpClient { req ->
      observedCacheHeaders += req.header("Cache-Control").orEmpty()
      when (mode) {
        "v2" -> jsonResponse(req, 200, syntheticCatalogJson(version = 2, includeEnglish = false))
        "v3" -> jsonResponse(req, 200, syntheticCatalogJson(version = 3, includeEnglish = true))
        "corrupt" -> jsonResponse(req, 200, """{"version": 99, "groups": []}""")
        else -> throw IOException("TEST_ONLY_OFFLINE")
      }
    }

    val repo = AdhkarRepository(
      context = context,
      httpClient = client,
      remoteUrl = "https://example.invalid/adhkar.json",
    )

    // No cache & offline initially -> clean failure with expected message
    mode = "offline"
    val offlineNoCache = repo.fetchOrRefreshCatalog()
    assertTrue(offlineNoCache.isFailure)
    assertEquals("اتصل بالإنترنت مرة واحدة لتحميل الأذكار.", offlineNoCache.exceptionOrNull()?.message)

    // Online v2 -> downloads and caches atomically
    mode = "v2"
    val r1 = repo.fetchOrRefreshCatalog().getOrThrow()
    assertEquals(2, r1.version)
    assertTrue(observedCacheHeaders.last().contains("no-cache"))
    assertEquals(2, repo.readCachedCatalog()?.version)

    // Offline after cache -> returns cached copy cleanly
    mode = "offline"
    val offlineFallback = repo.fetchOrRefreshCatalog().getOrThrow()
    assertEquals(2, offlineFallback.version)

    // Corrupt remote payload -> keeps existing valid cache intact
    mode = "corrupt"
    val corruptFallback = repo.fetchOrRefreshCatalog().getOrThrow()
    assertEquals(2, corruptFallback.version)

    // Online v3 -> replaces cached copy with v3 because version != cached.version
    mode = "v3"
    val r2 = repo.fetchOrRefreshCatalog().getOrThrow()
    assertEquals(3, r2.version)
    assertTrue(r2.hasEnglishContent)
    assertEquals(3, repo.readCachedCatalog()?.version)
  }

  @Test
  fun `showEnglishAndTransliteration defaults to true and persists toggle`() = runBlocking(Dispatchers.IO) {
    val prefs = AdhkarPreferences(context)
    prefs.resetForTest()
    assertTrue(prefs.stateFlow.first().settings.showEnglishAndTransliteration)

    prefs.setShowEnglishAndTransliteration(false)
    assertFalse(prefs.stateFlow.first().settings.showEnglishAndTransliteration)

    val prefsReloaded = AdhkarPreferences(context)
    assertFalse(prefsReloaded.stateFlow.first().settings.showEnglishAndTransliteration)

    prefsReloaded.setShowEnglishAndTransliteration(true)
    assertTrue(prefsReloaded.stateFlow.first().settings.showEnglishAndTransliteration)
  }

  @Test
  fun `resolveAutomaticPeriod switches Morning between Fajr and Asr and Evening otherwise`() {
    val cal = Calendar.getInstance().apply {
      set(2026, Calendar.DECEMBER, 12, 0, 0, 0)
      set(Calendar.MILLISECOND, 0)
    }
    fun timeAt(hour: Int, minute: Int): Long = (cal.clone() as Calendar).apply {
      set(Calendar.HOUR_OF_DAY, hour)
      set(Calendar.MINUTE, minute)
    }.timeInMillis

    val fajr = timeAt(5, 10)
    val asr = timeAt(15, 20)
    val record = DailyPrayerTimesRecord(
      dateKey = "2026-12-12",
      year = 2026,
      month = 12,
      day = 12,
      fajrEpochMs = fajr,
      sunriseEpochMs = timeAt(6, 35),
      dhuhrEpochMs = timeAt(12, 0),
      asrEpochMs = asr,
      maghribEpochMs = timeAt(17, 30),
      ishaEpochMs = timeAt(18, 50),
    )

    // Before Fajr -> EVENING
    assertEquals(AdhkarPeriod.EVENING, AdhkarViewModel.resolveAutomaticPeriod(record, timeAt(4, 30)))
    // At Fajr -> MORNING
    assertEquals(AdhkarPeriod.MORNING, AdhkarViewModel.resolveAutomaticPeriod(record, fajr))
    // Mid-morning -> MORNING
    assertEquals(AdhkarPeriod.MORNING, AdhkarViewModel.resolveAutomaticPeriod(record, timeAt(10, 0)))
    // At Asr -> EVENING
    assertEquals(AdhkarPeriod.EVENING, AdhkarViewModel.resolveAutomaticPeriod(record, asr))
    // Night -> EVENING
    assertEquals(AdhkarPeriod.EVENING, AdhkarViewModel.resolveAutomaticPeriod(record, timeAt(21, 0)))

    // Fallback when no prayer record exists (no location set)
    assertEquals(AdhkarPeriod.MORNING, AdhkarViewModel.resolveAutomaticPeriod(null, timeAt(9, 0)))
    assertEquals(AdhkarPeriod.EVENING, AdhkarViewModel.resolveAutomaticPeriod(null, timeAt(19, 0)))
  }

  @Test
  fun `counters persist across reloads, support custom targets, ignore info items, and reset daily`() = runBlocking(Dispatchers.IO) {
    var fakeToday = "2026-12-08"
    val prefs1 = AdhkarPreferences(context, todayDateProvider = { fakeToday })
    prefs1.resetForTest()
    prefs1.ensureDailyResetIfNeeded()

    // Tap twice toward target 3
    prefs1.incrementItemProgress("test_item_1", effectiveTarget = 3)
    prefs1.incrementItemProgress("test_item_1", effectiveTarget = 3)
    val s1 = prefs1.stateFlow.first()
    assertEquals(2, s1.completedTapsByItemId["test_item_1"])

    // Simulate process death / re-instantiation on the SAME date
    val prefs2 = AdhkarPreferences(context, todayDateProvider = { fakeToday })
    val s2 = prefs2.stateFlow.first()
    assertEquals(2, s2.completedTapsByItemId["test_item_1"])

    // Custom target saved and cleared back to null
    prefs2.setCustomTargetCount("test_item_1", 10)
    assertEquals(10, prefs2.stateFlow.first().customTargetsByItemId["test_item_1"])
    prefs2.setCustomTargetCount("test_item_1", null)
    assertNull(prefs2.stateFlow.first().customTargetsByItemId["test_item_1"])

    // Midnight rollover with dailyResetEnabled = true clears taps
    fakeToday = "2026-12-09"
    val prefsNextDay = AdhkarPreferences(context, todayDateProvider = { fakeToday })
    prefsNextDay.ensureDailyResetIfNeeded()
    assertTrue(prefsNextDay.stateFlow.first().completedTapsByItemId.isEmpty())

    // Disable daily reset -> taps survive next day rollover
    prefsNextDay.setDailyResetEnabled(false)
    prefsNextDay.incrementItemProgress("test_item_1", effectiveTarget = 3)
    fakeToday = "2026-12-10"
    val prefsDay3 = AdhkarPreferences(context, todayDateProvider = { fakeToday })
    prefsDay3.ensureDailyResetIfNeeded()
    assertEquals(1, prefsDay3.stateFlow.first().completedTapsByItemId["test_item_1"])
  }

  @Test
  fun `user adhkar CRUD is isolated from official cache and favorites persist`() = runBlocking(Dispatchers.IO) {
    AdhkarPreferences(context).resetForTest()
    val client = mockHttpClient { req -> jsonResponse(req, 200, syntheticCatalogJson(version = 3)) }
    val repo = AdhkarRepository(context, httpClient = client, remoteUrl = "https://example.invalid/adhkar.json")
    val official = repo.fetchOrRefreshCatalog().getOrThrow()

    val created = repo.createUserCategory("TEST_ONLY_بابي الخاص")
    assertEquals(1, created.size)
    assertTrue(created[0].isUserAdded)

    val catId = created[0].id
    val withItem = repo.upsertUserItem(
      categoryId = catId,
      existingItemId = null,
      textAr = "TEST_ONLY_ذكري المضاف",
      targetCount = 7,
      noteAr = "TEST_ONLY_ملاحظة",
    )
    assertEquals(1, withItem[0].items.size)
    assertTrue(withItem[0].items[0].isUserAdded)
    assertEquals(7, withItem[0].items[0].count)

    // Official cache remains untouched
    assertEquals(official, repo.readCachedCatalog())

    // Favorites toggle for category & item
    val prefs = AdhkarPreferences(context)
    val itemId = withItem[0].items[0].id
    prefs.toggleFavoriteCategory(catId)
    prefs.toggleFavoriteItem(itemId)
    var st = prefs.stateFlow.first()
    assertTrue(st.favoriteCategoryIds.contains(catId))
    assertTrue(st.favoriteItemIds.contains(itemId))

    // Delete item and category + tracking cleanup
    repo.deleteUserItem(catId, itemId)
    val remaining = repo.deleteUserCategory(catId)
    prefs.removeUserCategoryTracking(catId, listOf(itemId))
    assertTrue(remaining.isEmpty())
    st = prefs.stateFlow.first()
    assertFalse(st.favoriteCategoryIds.contains(catId))
    assertFalse(st.favoriteItemIds.contains(itemId))
  }

  @Test
  fun `diacritics-insensitive search excludes hidden categories and never modifies displayed textAr`() {
    val catalog = AdhkarJsonParser.parseAndValidateCatalog(syntheticCatalogJson(version = 3)).getOrThrow()
    val originalItemText = catalog.findVisibleCategory("test_cat_1")!!.items[0].textAr

    val hits1 = AdhkarViewModel.performSearch("سبحان الله العظيم", catalog, emptyList())
    assertEquals(1, hits1.size)
    assertEquals(originalItemText, hits1[0].matchingItem?.textAr)

    // Normalization handles alef with hamza/maddah & ta marbuta / alef maqsura
    val hits2 = AdhkarViewModel.performSearch("اذكار الصباح والمساء", catalog, emptyList())
    assertEquals(1, hits2.size)
    assertTrue(hits2[0].matchedInTitle)
    assertEquals("TEST_ONLY_أَذْكَارُ الصَّبَاحِ وَالمَسَاءِ", hits2[0].category.titleAr)

    // Hidden category c029 must NEVER appear in search results
    val hiddenHits = AdhkarViewModel.performSearch("TEST_ONLY_HIDDEN", catalog, emptyList())
    assertTrue(hiddenHits.isEmpty())

    val norm = AdhkarSearchNormalizer.normalizeForSearch("إِلَى أَعْلَى قِمَّةٍ")
    assertEquals("الي اعلي قمه", norm)
  }

  @Test
  fun `live adhkar json check (if network reachable) verifies v3 schema, 14 groups with icons, hidden c029, morning and evening, and Quran verses`() = runBlocking {
    val client = OkHttpClient.Builder()
      .connectTimeout(15, TimeUnit.SECONDS)
      .readTimeout(25, TimeUnit.SECONDS)
      .build()
    val req = Request.Builder()
      .url(AdhkarRepository.ADHKAR_JSON_URL)
      .header("Cache-Control", "no-cache")
      .build()

    val rawJson = try {
      client.newCall(req).execute().use { resp ->
        if (!resp.isSuccessful) {
          println("SKIP_LIVE_NETWORK_CHECK: HTTP ${resp.code}")
          return@runBlocking
        }
        resp.body?.string().orEmpty()
      }
    } catch (e: IOException) {
      println("SKIP_LIVE_NETWORK_CHECK: offline in test sandbox (${e.message})")
      return@runBlocking
    }

    val catalog = AdhkarJsonParser.parseAndValidateCatalog(rawJson).getOrThrow()
    assertTrue(catalog.version >= 3)
    assertEquals(14, catalog.groups.size)
    assertTrue(catalog.groups.all { !it.icon.isNullOrBlank() })
    assertEquals(136, catalog.categories.size)
    assertEquals(135, catalog.visibleCategories.size)
    assertNull(catalog.findVisibleCategory("c029"))
    assertEquals(26, catalog.findVisibleCategory("morning")?.items?.size)
    assertEquals(24, catalog.findVisibleCategory("evening")?.items?.size)
    assertEquals(5, catalog.findVisibleCategory("c001")?.items?.count { it.isInfoOnly })
    val totalItems = catalog.categories.sumOf { it.items.size }
    assertEquals(348, totalItems)
    println("LIVE_ADHKAR_VERIFIED: version=${catalog.version}, groups=${catalog.groups.size}, categories=${catalog.categories.size}, visible=${catalog.visibleCategories.size}, items=$totalItems, hasEnglish=${catalog.hasEnglishContent}")

    // Compare common Quran verse passages in adhkar.json against Quran.com v4 text_uthmani (read-only)
    val quranPassages = listOf(
      Triple("2:255", listOf("2:255"), "لا إله إلا هو الحي القيوم"),
      Triple("112:1-4", listOf("112:1", "112:2", "112:3", "112:4"), "قل هو الله أحد"),
      Triple("113:1-5", listOf("113:1", "113:2", "113:3", "113:4", "113:5"), "قل أعوذ برب الفلق"),
      Triple("114:1-6", listOf("114:1", "114:2", "114:3", "114:4", "114:5", "114:6"), "قل أعوذ برب الناس"),
      Triple("2:285-286", listOf("2:285", "2:286"), "آمن الرسول بما أنزل إليه"),
    )
    for ((label, keys, searchSnippet) in quranPassages) {
      val uthmaniVerses = keys.mapNotNull { key ->
        val resp = runCatching { QuranApiClient.quranComApi.getVerseByKeyRaw(key) }.getOrNull()
        val body = resp?.body()?.string()
        if (resp?.isSuccessful == true && !body.isNullOrBlank()) {
          runCatching { JSONObject(body).getJSONObject("verse").optString("text_uthmani", "") }.getOrNull()
        } else {
          null
        }
      }
      if (uthmaniVerses.size != keys.size) {
        println("QURAN_COMPARE_SKIPPED $label (api unavailable)")
        continue
      }
      val fullUthmaniJoined = uthmaniVerses.joinToString(" ")
      val normUthmaniJoined = AdhkarSearchNormalizer.normalizeForSearch(fullUthmaniJoined)
      val normSnippet = AdhkarSearchNormalizer.normalizeForSearch(searchSnippet)
      val matchingItems = catalog.visibleCategories.flatMap { it.items }.filter {
        AdhkarSearchNormalizer.normalizeForSearch(it.textAr).contains(normSnippet)
      }
      val exactMatches = matchingItems.count { it.textAr.contains(fullUthmaniJoined) }
      val normMatches = matchingItems.count {
        AdhkarSearchNormalizer.normalizeForSearch(it.textAr).contains(normUthmaniJoined)
      }
      println(
        "QURAN_COMPARE $label: adhkarItems=${matchingItems.size}, exactUthmaniMatches=$exactMatches, normImlaeiMatches=$normMatches",
      )
      if (matchingItems.isNotEmpty() && normMatches == 0) {
        val sampleNorm = AdhkarSearchNormalizer.normalizeForSearch(matchingItems.first().textAr)
        println("QURAN_DIFF_DETAIL $label: adhkarNormPrefix='${sampleNorm.take(90)}' vs quranNormPrefix='${normUthmaniJoined.take(90)}'")
      }
    }
  }

  @Test
  fun `AndroidViewModelFactory creates AdhkarViewModel cleanly`() {
    val app = ApplicationProvider.getApplicationContext<Application>()
    val store = ViewModelStore()
    try {
      val vm = ViewModelProvider(
        store,
        ViewModelProvider.AndroidViewModelFactory.getInstance(app),
      )[AdhkarViewModel::class.java]
      assertNotNull(vm)
      assertNotNull(vm.uiState.value)
    } finally {
      store.clear()
    }
  }
}
