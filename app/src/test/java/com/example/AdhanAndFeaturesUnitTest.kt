package com.example

import android.net.Uri
import com.example.data.audio.AudioRepository
import com.example.data.audio.Mp3QuranMoshafInfo
import com.example.data.audio.Mp3QuranRiwayaReciterEntry
import com.example.data.audio.Mp3QuranRiwayatParser
import com.example.data.prayer.AdhanAlarmScheduler
import com.example.data.prayer.AdhanSettingsState
import com.example.data.prayer.DailyPrayerTimesRecord
import com.example.data.prayer.KiwifuAdhanParser
import com.example.data.prayer.KiwifuRemoteFile
import com.example.data.prayer.PrayerAlarmConfig
import com.example.data.prayer.PrayerAlarmMode
import com.example.data.prayer.PrayerType
import com.example.data.quran.InsightRegistryProvider
import com.example.data.quran.InsightSourceType
import com.example.data.quran.TafsirRegistryRepository
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows
import java.io.ByteArrayInputStream
import java.io.File

@RunWith(RobolectricTestRunner::class)
class AdhanAndFeaturesUnitTest {

  @Test
  fun adhanSettings_defaultsSunriseSilent_andRoundTripsConfigJson() {
    val defaults = AdhanSettingsState()
    assertTrue(defaults.alarmsEnabled)
    assertTrue(defaults.persistentCountdownEnabled)
    assertEquals(PrayerAlarmMode.SYSTEM_DEFAULT, defaults.configFor(PrayerType.FAJR).mode)
    assertEquals(PrayerAlarmMode.SYSTEM_DEFAULT, defaults.configFor(PrayerType.DHUHR).mode)
    assertEquals(PrayerAlarmMode.SILENT, defaults.configFor(PrayerType.SUNRISE).mode)

    val custom = defaults
      .withPrayerConfig(
        PrayerType.FAJR,
        PrayerAlarmConfig(
          mode = PrayerAlarmMode.CUSTOM_URI,
          customUri = "content://com.example.docs/adhan_fajr.mp3",
          customDisplayName = "أذان الفجر",
        ),
      )
      .withPrayerConfig(
        PrayerType.ASR,
        PrayerAlarmConfig(mode = PrayerAlarmMode.SILENT),
      )

    val encoded = AdhanSettingsState.encodeConfigsJson(custom.perPrayerConfig)
    val decoded = AdhanSettingsState.decodeConfigsJson(encoded)

    assertEquals(PrayerAlarmMode.CUSTOM_URI, decoded[PrayerType.FAJR]?.mode)
    assertEquals("content://com.example.docs/adhan_fajr.mp3", decoded[PrayerType.FAJR]?.customUri)
    assertEquals("أذان الفجر", decoded[PrayerType.FAJR]?.customDisplayName)
    assertEquals(PrayerAlarmMode.SILENT, decoded[PrayerType.ASR]?.mode)
    assertEquals(PrayerAlarmMode.SYSTEM_DEFAULT, decoded[PrayerType.MAGHRIB]?.mode)
  }

  @Test
  fun collectAlarmsForWindow_filtersPastSilentAndBeyond48h() {
    val nowMs = 1_000_000_000L
    val hourMs = 3_600_000L
    val day0 = DailyPrayerTimesRecord(
      dateKey = "2026-11-27",
      year = 2026,
      month = 11,
      day = 27,
      fajrEpochMs = nowMs - 2 * hourMs, // past
      sunriseEpochMs = nowMs + 1 * hourMs, // future but silent by default
      dhuhrEpochMs = nowMs + 4 * hourMs,
      asrEpochMs = nowMs + 7 * hourMs,
      maghribEpochMs = nowMs + 10 * hourMs,
      ishaEpochMs = nowMs + 12 * hourMs,
    )
    val day2OutOfHorizon = DailyPrayerTimesRecord(
      dateKey = "2026-11-29",
      year = 2026,
      month = 11,
      day = 29,
      fajrEpochMs = nowMs + 47 * hourMs, // inside 48h
      sunriseEpochMs = nowMs + 48 * hourMs + 1_000L,
      dhuhrEpochMs = nowMs + 52 * hourMs, // outside 48h
      asrEpochMs = nowMs + 55 * hourMs,
      maghribEpochMs = nowMs + 58 * hourMs,
      ishaEpochMs = nowMs + 60 * hourMs,
    )

    val settings = AdhanSettingsState()
    val scheduled = AdhanAlarmScheduler.collectAlarmsForWindow(
      nowMs = nowMs,
      windowMs = 48L * hourMs,
      dailyRecords = listOf(day0, day2OutOfHorizon),
      adhanSettings = settings,
    )

    // Expected: dhuhr, asr, maghrib, isha from day0 + fajr from day2 = 5 alarms
    assertEquals(5, scheduled.size)
    assertEquals(
      listOf(PrayerType.DHUHR, PrayerType.ASR, PrayerType.MAGHRIB, PrayerType.ISHA, PrayerType.FAJR),
      scheduled.map { it.prayerType },
    )
    assertTrue(scheduled.zipWithNext().all { (a, b) -> a.triggerEpochMs < b.triggerEpochMs })

    // When master alarms toggle is off, nothing should be scheduled
    val disabled = AdhanAlarmScheduler.collectAlarmsForWindow(
      nowMs = nowMs,
      windowMs = 48L * hourMs,
      dailyRecords = listOf(day0, day2OutOfHorizon),
      adhanSettings = settings.copy(alarmsEnabled = false),
    )
    assertTrue(disabled.isEmpty())
  }

  @Test
  fun reciterSearchNormalization_matchesSingleLetterHamzaAndDiacritics() {
    assertTrue(AudioRepository.matchesReciterSearchQuery("مشاري راشد العفاسي", "م"))
    assertTrue(AudioRepository.matchesReciterSearchQuery("مشاري راشد العفاسي", "عفا"))
    assertTrue(AudioRepository.matchesReciterSearchQuery("أحمد بن علي العجمي", "احمد"))
    assertTrue(AudioRepository.matchesReciterSearchQuery("إدريس أبكر", "ادريس ابكر"))
    assertTrue(AudioRepository.matchesReciterSearchQuery("مَـحْـمُـود خَلِيل الحُصَرِي", "محمود خليل"))
    assertTrue(AudioRepository.matchesReciterSearchQuery("خالد القحطاني", "   "))
    assertFalse(AudioRepository.matchesReciterSearchQuery("مشاري راشد العفاسي", "سعد"))
  }

  @Test
  fun buildGroupedVerifiedReciters_preservesAllStylesWithRawMoshafNames() {
    val entriesByRiwaya = mapOf(
      1 to listOf(
        Mp3QuranRiwayaReciterEntry(
          reciterId = 112,
          reciterName = "محمود خليل الحصري",
          riwayaId = 1,
          riwayaName = "حفص عن عاصم",
          moshafList = listOf(
            Mp3QuranMoshafInfo(1121, "المصحف المجود - حفص عن عاصم", "https://server.test/1/", (1..114).toSet()),
            Mp3QuranMoshafInfo(1122, "حفص عن عاصم - مرتل", "https://server.test/2/", (1..114).toSet()),
            Mp3QuranMoshafInfo(1123, "المصحف المعلم - حفص عن عاصم", "https://server.test/3/", (1..114).toSet()),
          ),
        ),
      ),
    )

    val reciters = Mp3QuranRiwayatParser.buildGroupedVerifiedReciters(
      orderedRiwayaIds = listOf(1),
      entriesByRiwayaId = entriesByRiwaya,
      timingReadIds = setOf(1122),
    )

    assertEquals(1, reciters.size)
    val husary = reciters.first()
    assertEquals(112, husary.reciterId)
    assertEquals(3, husary.availableStyles.size)
    assertEquals("حفص عن عاصم - مرتل", husary.moshafName)
    assertEquals(
      setOf("حفص عن عاصم - مرتل", "المصحف المجود - حفص عن عاصم", "المصحف المعلم - حفص عن عاصم"),
      husary.availableStyles.map { it.moshafName }.toSet(),
    )
  }

  @Test
  fun tafsirRegistry_parsesEditionsAndMarksIrab() = runTest {
    val context = RuntimeEnvironment.getApplication()
    val repo = TafsirRegistryRepository(context, this)
    val provider = InsightRegistryProvider(
      id = "spa5k_tafsir_api",
      nameAr = "مكتبة التفاسير",
      language = "multi",
      type = InsightSourceType.TAFSIR,
      editionsUrl = "https://cdn.jsdelivr.net/gh/spa5k/tafsir_api@main/tafsir/editions.json",
      urlPattern = "https://cdn.jsdelivr.net/gh/spa5k/tafsir_api@main/tafsir/{edition}/{surah}.json",
      version = "1.0.0",
      license = "Public",
      attribution = "spa5k/tafsir_api",
    )

    val editionsJson = """
      [
        {
          "slug": "ar-tafsir-muyassar",
          "name": "التفسير الميسر",
          "author_name": "مجمع الملك فهد",
          "language_name": "arabic",
          "source": "quran.com"
        },
        {
          "slug": "ar-irab-sample",
          "name": "إعراب القرآن",
          "author_name": "Test",
          "language_name": "arabic",
          "source": "irab"
        },
        {
          "slug": "en-tafisr-ibn-kathir",
          "name": "Tafsir Ibn Kathir",
          "author_name": "Hafiz Ibn Kathir",
          "language_name": "english",
          "source": "quran.com"
        }
      ]
    """.trimIndent()

    val parsed = repo.parseEditionsJson(editionsJson, provider)
    assertEquals(3, parsed.size)
    assertEquals(
      listOf("ar-tafsir-muyassar", "ar-irab-sample", "en-tafisr-ibn-kathir"),
      parsed.map { it.slug },
    )
    assertEquals(InsightSourceType.IRAB, parsed[1].type)
    assertEquals(InsightSourceType.IRAB.labelAr, "إعراب")

    val surahPayload = """
      {
        "ayahs": [
          {"ayah": 1, "surah": 1, "text": "بسم الله تفسير"},
          {"ayah": 2, "surah": 1, "text": "الحمد لله تفسير"}
        ]
      }
    """.trimIndent()
    val ayahs = repo.parseSurahTafsirPayload(surahPayload)
    assertEquals("بسم الله تفسير", ayahs[1])
    assertEquals("الحمد لله تفسير", ayahs[2])
  }

  @Test
  fun adhanSoundRegistry_loadsVerifiedCatalogOrOfflineFallbackAndAttributions() = runTest {
    val context = RuntimeEnvironment.getApplication()
    val repo = com.example.data.prayer.AdhanSoundRepository(context)
    val snapshot = repo.loadRegistry()
    assertTrue(snapshot.sounds.isNotEmpty() || !snapshot.loadError.isNullOrBlank())
    val credits = repo.loadAdhanCredits()
    assertTrue(credits.any { it.id == "batoulapps_adhan2" && it.license.contains("MIT") })
    assertTrue(credits.any { it.id == "adhan_sounds_registry" })
    // Unreadable custom URI safely resolves or returns null/fallback without throwing
    val fallback = repo.resolvePlayableUri(
      PrayerAlarmConfig(
        mode = PrayerAlarmMode.CUSTOM_URI,
        customUri = Uri.parse("content://nonexistent/audio.mp3").toString(),
      ),
    )
    // In Robolectric, default ringtone URI may or may not be populated, just assert no crash
    assertTrue(fallback == null || fallback.toString().isNotEmpty())
  }

  @Test
  fun kiwifuParser_mustafaIsmailFirst_deduplicatesAndDoesNotCrossMerge() {
    val files = listOf(
      KiwifuRemoteFile("Abdul_Rahman_Al_Sudais_(عبد_الرحمن_السديس_-_الحرم_المكي).mp3", 120_000L),
      KiwifuRemoteFile("Mohamed_Siddiq_Al_Minshawi_(محمد_صديق_المنشاوي_-_مصر).mp3", 110_000L),
      KiwifuRemoteFile("Mahmoud_Khalil_Al_Hosary_(محمود_خليل_الحصري_-_مصر).mp3", 115_000L),
      KiwifuRemoteFile("Mustafa_Al_Azzawi_(مصطفى_العزاوي_-_العراق).mp3", 95_000L),
      KiwifuRemoteFile("Ismail_Al_Tamimi_(إسماعيل_التميمي).mp3", 98_000L),
      KiwifuRemoteFile("Mostafa_Ismail_1_-Egypt(أذان_الشيخ_مصطفى_إسماعيل_-_مصر).mp3", 140_000L),
      KiwifuRemoteFile("Mustafa_Ismail_2_Fajr(مصطفي_اسماعيل_-_الفجر).mp3", 150_000L),
      KiwifuRemoteFile("moustafa_esmail_3.mp3", 130_000L),
    )

    val groups = KiwifuAdhanParser.parseListingToGroups(files)
    assertEquals(6, groups.size)

    val first = groups.first()
    assertTrue(first.arabicName.contains("مصطفى") && first.arabicName.contains("إسماعيل"))
    assertEquals(3, first.recordings.size)
    assertTrue(first.hasFajr && first.hasNonFajr)

    // Ensure unrelated مصطفى and إسماعيل stayed separate
    assertTrue(groups.any { it.arabicName == "مصطفى العزاوي" && it.recordings.size == 1 })
    assertTrue(groups.any { it.arabicName == "إسماعيل التميمي" && it.recordings.size == 1 })

    // Verify priority order: مصطفى إسماعيل -> المنشاوي -> الحصري
    assertTrue(groups[1].arabicName.contains("المنشاوي"))
    assertTrue(groups[2].arabicName.contains("الحصري"))

    // Verify exact URL derivation matches real fileName
    val rec1 = first.recordings.first { it.fileName.contains("Mostafa_Ismail_1") }
    assertEquals(
      KiwifuAdhanParser.CDN_BASE_URL + KiwifuAdhanParser.encodeFileNameForUrl(rec1.fileName),
      rec1.primaryUrl,
    )
    assertEquals(
      KiwifuAdhanParser.RAW_BASE_URL + KiwifuAdhanParser.encodeFileNameForUrl(rec1.fileName),
      rec1.fallbackUrl,
    )
  }

  @Test
  fun kiwifuParser_searchQueryWithHonorifics_ranksMustafaIsmailFirst() {
    val files = listOf(
      KiwifuRemoteFile("Mustafa_Al_Azzawi_(مصطفى_العزاوي).mp3", 95_000L),
      KiwifuRemoteFile("Mohamed_Refaat_(محمد_رفعت).mp3", 100_000L),
      KiwifuRemoteFile("Mustafa_Ismail_1_(مصطفى_إسماعيل_-_مصر).mp3", 140_000L),
    )
    val groups = KiwifuAdhanParser.parseListingToGroups(files)
    val results = KiwifuAdhanParser.searchAndRankGroups(groups, "أذان الشيخ مصطفى إسماعيل")
    assertEquals(1, results.size)
    assertTrue(results.first().arabicName.contains("مصطفى") && results.first().arabicName.contains("إسماعيل"))
  }

  @Test
  fun persistentCountdownNotification_inflatesCollapsedAndExpandedRemoteViewsWithoutCrash() {
    val context = RuntimeEnvironment.getApplication()
    Shadows.shadowOf(context).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
    val settings = com.example.data.prayer.PrayerSettingsState(
      location = com.example.data.prayer.SavedPrayerLocation(
        latitude = 30.0444,
        longitude = 31.2357,
        displayName = "القاهرة",
        countryCode = "EG",
        timeZoneId = "Africa/Cairo",
        isManual = true,
      ),
    )
    val notification = com.example.data.prayer.AdhanNotificationHelper.buildPersistentCountdownNotification(
      context = context,
      settings = settings,
      adhanSettings = AdhanSettingsState(persistentCountdownEnabled = true),
      cachedSchedule = null,
    )
    val container = android.widget.FrameLayout(context)
    val built = checkNotNull(notification)
    @Suppress("DEPRECATION")
    val collapsed = built.contentView
    @Suppress("DEPRECATION")
    val expanded = built.bigContentView
    assertTrue(collapsed != null && expanded != null)
    val collapsedView = collapsed!!.apply(context, container)
    val expandedView = expanded!!.apply(context, container)
    assertTrue(collapsedView != null && expandedView != null)
  }

  @Test
  fun startupStability_tracksStage_recordsCrash_andPerformsSelectiveRecoveryAfterTwoFailures() {
    val context = RuntimeEnvironment.getApplication()
    File(context.filesDir, StartupStabilityManager.CRASH_FILE_NAME).delete()
    val preservedFontFile = File(context.filesDir, "qabasat_verified_cache/fonts/qcf_test.ttf").apply {
      parentFile?.mkdirs()
      writeText("font-ok")
    }
    val derivedApiCache = File(context.filesDir, "qabasat_verified_cache/api/page_1.json").apply {
      parentFile?.mkdirs()
      writeText("{\"bad\":true}")
    }
    val derivedMushafJson = File(context.filesDir, "pdf_mushafs/manifest.json").apply {
      parentFile?.mkdirs()
      writeText("{corrupt")
    }
    val tempBitmapCache = File(context.cacheDir, "page_bitmap_1.png").apply {
      writeText("tmp")
    }

    // First failed startup
    assertFalse(StartupStabilityManager.onApplicationStart(context))
    StartupStabilityManager.setStage(context, StartupStabilityManager.STAGE_DATASTORE)
    val report = StartupStabilityManager.recordCrash(context, "main", IllegalStateException("Boom on launch"))
    assertTrue(report.contains("StartupStage: ${StartupStabilityManager.STAGE_DATASTORE}"))
    assertTrue(report.contains("IllegalStateException: Boom on launch"))
    assertNotNull(StartupStabilityManager.readLastCrashReport(context))
    assertTrue(StartupStabilityManager.consumePendingCrashReport(context))

    // Second consecutive startup while previous startup was still in progress -> selective recovery
    assertTrue(StartupStabilityManager.onApplicationStart(context))
    assertTrue(StartupStabilityManager.consumePendingDerivedPrefsClear(context))
    assertFalse(derivedApiCache.exists())
    assertFalse(derivedMushafJson.exists())
    assertFalse(tempBitmapCache.exists())
    assertTrue(preservedFontFile.exists())

    // Completing startup resets crash streak so next launch is clean
    StartupStabilityManager.markStartupComplete(context)
    assertFalse(StartupStabilityManager.onApplicationStart(context))
  }

  @Test
  fun customAdhans_saveValidateMergeRenameDeleteAndMissingFallback() = runTest {
    val context = RuntimeEnvironment.getApplication()
    val repo = com.example.data.prayer.AdhanSoundRepository(context)
    // Clean previous state if any
    repo.loadCustomAdhans().forEach { repo.deleteCustomAdhan(it.id) }

    // 1) Reject HTML disguised as audio
    val htmlRes = repo.saveCustomAdhanFromStream(
      input = ByteArrayInputStream("<html><body>404</body></html>".toByteArray()),
      originalFileName = "fake.mp3",
      mimeType = "audio/mpeg",
      muezzinName = "الشيخ أحمد",
      note = null,
      scope = com.example.data.prayer.CustomAdhanScope.ALL_PRAYERS,
    )
    assertTrue(htmlRes.isFailure)

    // 2) Valid ID3 MP3 stream succeeds & merges with Kiwifu group
    val validMp3Bytes = ByteArray(1024).apply {
      this[0] = 'I'.code.toByte()
      this[1] = 'D'.code.toByte()
      this[2] = '3'.code.toByte()
    }
    val saveRes = repo.saveCustomAdhanFromStream(
      input = ByteArrayInputStream(validMp3Bytes),
      originalFileName = "my_adhan.mp3",
      mimeType = "audio/mpeg",
      muezzinName = "مصطفى إسماعيل",
      note = "نسخة نادرة",
      scope = com.example.data.prayer.CustomAdhanScope.FAJR_ONLY,
    )
    assertTrue(saveRes.isSuccess)
    val saved = saveRes.getOrThrow()
    assertTrue(saved.id.startsWith(com.example.data.prayer.AdhanSoundRepository.CUSTOM_ADHAN_ID_PREFIX))
    assertTrue(repo.isMuezzinDownloaded(saved.id))

    val kiwifu = KiwifuAdhanParser.parseListingToGroups(
      listOf(KiwifuRemoteFile("Mostafa_Ismail_1_(مصطفى_إسماعيل_-_مصر).mp3", 120_000L)),
    )
    val (customGroups, mergedKiwifu) = repo.mergeCustomAdhansWithGroups(repo.loadCustomAdhans(), kiwifu)
    assertEquals(1, customGroups.size)
    assertEquals(2, mergedKiwifu.first().recordings.size)
    assertEquals(saved.id, mergedKiwifu.first().recordings.first().id)

    // 3) Rename custom adhan
    val renamedRes = repo.renameCustomAdhan(saved.id, "الشيخ مصطفى إسماعيل", "جديد", com.example.data.prayer.CustomAdhanScope.ALL_PRAYERS)
    assertTrue(renamedRes.isSuccess)
    assertEquals("الشيخ مصطفى إسماعيل", repo.loadCustomAdhans().first { it.id == saved.id }.muezzinName)

    // 4) Delete custom adhan and verify missing local file resolves safely without crash
    val cfg = com.example.data.prayer.buildAlarmConfigForMuezzinRecording(customGroups.first(), customGroups.first().recordings.first())
    assertEquals(PrayerAlarmMode.CUSTOM_URI, cfg.mode)
    assertTrue(repo.deleteCustomAdhan(saved.id))
    assertFalse(repo.isMuezzinDownloaded(saved.id))
    val fallbackAfterDelete = repo.resolvePlayableUri(cfg, PrayerType.FAJR)
    assertTrue(fallbackAfterDelete == null || fallbackAfterDelete.toString().isNotEmpty())
  }
}
