package com.example

import com.example.data.pdf.PdfMushafEntry
import com.example.data.prayer.AsrMadhab
import com.example.data.prayer.OfflineCityCatalog
import com.example.data.prayer.PrayerCalculationMethod
import com.example.data.prayer.PrayerFormatters
import com.example.data.prayer.PrayerMinuteAdjustments
import com.example.data.prayer.PrayerSettingsState
import com.example.data.prayer.PrayerTimesRepository
import com.example.data.prayer.PrayerType
import com.example.data.prefs.PersistedReaderState
import com.example.data.prefs.ReaderPreferences
import com.example.data.quran.SurahMeta
import com.example.widget.PrayerWidgetLastReadState
import com.example.widget.PrayerWidgetPrayerState
import com.example.widget.PrayerWidgetSizeClass
import com.example.widget.PrayerWidgetStateResolver
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class PrayerWidgetStateTest {

  private val repository = PrayerTimesRepository()
  private val cairo = OfflineCityCatalog.cities.first { it.id == "cairo" }.toSavedLocation()

  private fun extendedEntry(
    id: String = "21",
    pages: Int = 603,
    offset: Int = 1,
  ) = PdfMushafEntry(
    id = id,
    order = 21,
    file = "${id}_sample.pdf",
    thumb = "",
    titleAr = "حفص من الطيبة",
    riwayaAr = "حفص عن عاصم (من الطيبة)",
    pages = pages,
    sizeMB = 84.0,
    apiRiwayaIds = emptyList(),
    kind = "variant",
    parentIds = listOf("9"),
    sourceAr = "من الطيبة",
    pageNumberOffset = offset,
  )

  private fun standardPdfEntry(id: String = "9") = PdfMushafEntry(
    id = id,
    order = 9,
    file = "09_hafs.pdf",
    thumb = "thumbs/09.png",
    titleAr = "رواية حفص عن عاصم",
    riwayaAr = "حفص عن عاصم",
    pages = 604,
    sizeMB = 88.0,
    apiRiwayaIds = listOf(1),
  )

  private fun sampleSurahs(): List<SurahMeta> = listOf(
    SurahMeta(
      id = 1,
      nameArabic = "الفاتحة",
      revelationOrder = 5,
      versesCount = 7,
      bismillahPre = false,
      startPage = 1,
      endPage = 1,
      makki = true,
    ),
    SurahMeta(
      id = 18,
      nameArabic = "الكهف",
      revelationOrder = 69,
      versesCount = 110,
      bismillahPre = true,
      startPage = 293,
      endPage = 304,
      makki = true,
    ),
  )

  @Test
  fun resolvePrayerState_returnsMissingLocation_whenLocationIsNull() {
    val prefs = ReaderPreferences.PersistedPrayerPreferences(
      settings = PrayerSettingsState(location = null),
    )
    val state = PrayerWidgetStateResolver.resolvePrayerState(prefs, nowEpochMs = 1_760_000_000_000L)
    assertTrue(state is PrayerWidgetPrayerState.MissingLocation)
    assertEquals(
      "اضبط الموقع من التطبيق",
      (state as PrayerWidgetPrayerState.MissingLocation).message,
    )
  }

  @Test
  fun resolvePrayerState_reuses30DayCache_andMatchesAppFormatAndRollover() = kotlinx.coroutines.runBlocking {
    val settings = PrayerSettingsState(
      location = cairo,
      calculationMethod = PrayerCalculationMethod.EGYPTIAN,
      asrMadhab = AsrMadhab.HANAFI,
      adjustments = PrayerMinuteAdjustments(asr = 3),
    )
    val tz = TimeZone.getTimeZone(cairo.timeZoneId)
    val cal = Calendar.getInstance(tz).apply {
      set(2026, Calendar.NOVEMBER, 26, 10, 0, 0)
      set(Calendar.MILLISECOND, 0)
    }
    val schedule = repository.compute30DaySchedule(settings, nowEpochMs = cal.timeInMillis)!!
    val todayRec = schedule.daysByDateKey["2026-11-26"]!!
    val tomorrowRec = schedule.daysByDateKey["2026-11-27"]!!

    val prefs = ReaderPreferences.PersistedPrayerPreferences(
      settings = settings,
      cachedSchedule = schedule,
    )

    // Mid-day: right after Dhuhr -> next prayer is Asr today
    val midDayNow = todayRec.dhuhrEpochMs + 60_000L
    val readyMid = PrayerWidgetStateResolver.resolvePrayerState(
      prayerPrefs = prefs,
      nowEpochMs = midDayNow,
      repository = repository,
      hijriDateFormatter = { y, m, d, _ -> "$y-$m-$d هـ" },
    ) as PrayerWidgetPrayerState.Ready

    assertEquals(PrayerType.ASR, readyMid.prayerType)
    assertEquals("العصر", readyMid.prayerName)
    assertEquals("الصلاة القادمة", readyMid.nextLabel)
    assertFalse(readyMid.isTomorrow)
    assertEquals(todayRec.asrEpochMs, readyMid.targetEpochMs)
    assertEquals(todayRec.asrEpochMs - midDayNow, readyMid.remainingMs)
    assertEquals(
      PrayerFormatters.formatTime12hArabic(todayRec.asrEpochMs, cairo.timeZoneId),
      readyMid.timeText,
    )
    assertEquals("2026-11-26 هـ", readyMid.hijriDateText)
    assertEquals(
      PrayerFormatters.formatGregorianDateArabic(2026, 11, 26, cairo.timeZoneId),
      readyMid.gregorianDateText,
    )

    // After Isha -> rolls over to tomorrow's Fajr
    val afterIshaNow = todayRec.ishaEpochMs + 120_000L
    val readyNight = PrayerWidgetStateResolver.resolvePrayerState(
      prayerPrefs = prefs,
      nowEpochMs = afterIshaNow,
      repository = repository,
    ) as PrayerWidgetPrayerState.Ready

    assertEquals(PrayerType.FAJR, readyNight.prayerType)
    assertEquals("الفجر", readyNight.prayerName)
    assertEquals("الصلاة القادمة (غداً)", readyNight.nextLabel)
    assertTrue(readyNight.isTomorrow)
    assertEquals(tomorrowRec.fajrEpochMs, readyNight.targetEpochMs)
    assertFalse(readyNight.isDaytime)
  }

  @Test
  fun resolveLastReadState_showsStartReading_whenNothingDownloadedOrUnread() {
    val noMushafState = PersistedReaderState(
      downloadedMushafIds = emptySet(),
      activeMushafIsPdf = false,
      lastPage = 10,
      recentPages = listOf(10),
    )
    assertTrue(
      PrayerWidgetStateResolver.resolveLastReadState(
        readerState = noMushafState,
        pdfManifest = emptyList(),
        localPdfIds = emptySet(),
        surahs = sampleSurahs(),
      ) is PrayerWidgetLastReadState.StartReading,
    )

    val downloadedButUnread = PersistedReaderState(
      downloadedMushafIds = setOf("madinah_1421"),
      activeMushafId = "madinah_1421",
      lastPage = 1,
      recentPages = emptyList(),
    )
    val unreadResult = PrayerWidgetStateResolver.resolveLastReadState(
      readerState = downloadedButUnread,
      pdfManifest = emptyList(),
      localPdfIds = emptySet(),
      surahs = sampleSurahs(),
    )
    assertTrue(unreadResult is PrayerWidgetLastReadState.StartReading)
    assertEquals("ابدأ القراءة", (unreadResult as PrayerWidgetLastReadState.StartReading).label)
  }

  @Test
  fun resolveLastReadState_appliesPageNumberOffset_forExtendedQiraatMushaf() {
    val entry21 = extendedEntry(id = "21", pages = 603, offset = 1)
    val readerState = PersistedReaderState(
      activeMushafIsPdf = true,
      activePdfMushafId = "21",
      lastPage = 10,
      recentPages = listOf(10),
    )

    val result = PrayerWidgetStateResolver.resolveLastReadState(
      readerState = readerState,
      pdfManifest = listOf(standardPdfEntry(), entry21),
      localPdfIds = setOf("21"),
      surahs = sampleSurahs(),
    ) as PrayerWidgetLastReadState.Resume

    assertTrue(result.isPdf)
    assertEquals("21", result.mushafId)
    assertEquals(10, result.pageIndex)
    assertEquals(11, result.displayPageNumber)
    assertEquals("حفص عن عاصم (من الطيبة)", result.mushafName)
    assertEquals("آخر قراءة: صفحة ١١", result.subtitle)
  }

  @Test
  fun resolveLastReadState_showsSurahAndPage_forMadinahAndLegacyPdfMushafs() {
    val madinahState = PersistedReaderState(
      downloadedMushafIds = setOf("madinah_1421"),
      activeMushafId = "madinah_1421",
      activeMushafIsPdf = false,
      lastPage = 293,
      recentPages = listOf(293),
    )

    val madinahRes = PrayerWidgetStateResolver.resolveLastReadState(
      readerState = madinahState,
      pdfManifest = emptyList(),
      localPdfIds = emptySet(),
      surahs = sampleSurahs(),
    ) as PrayerWidgetLastReadState.Resume

    assertFalse(madinahRes.isPdf)
    assertEquals("madinah_1421", madinahRes.mushafId)
    assertEquals(293, madinahRes.pageIndex)
    assertEquals("مصحف المدينة ١٤٢١", madinahRes.mushafName)
    assertEquals("آخر قراءة: سورة الكهف • ص ٢٩٣", madinahRes.subtitle)

    val legacyPdfState = PersistedReaderState(
      activeMushafIsPdf = true,
      activePdfMushafId = "9",
      lastPage = 295,
      recentPages = listOf(295),
    )
    val legacyPdfRes = PrayerWidgetStateResolver.resolveLastReadState(
      readerState = legacyPdfState,
      pdfManifest = listOf(standardPdfEntry()),
      localPdfIds = setOf("9"),
      surahs = sampleSurahs(),
    ) as PrayerWidgetLastReadState.Resume

    assertTrue(legacyPdfRes.isPdf)
    assertEquals("9", legacyPdfRes.mushafId)
    assertEquals(295, legacyPdfRes.pageIndex)
    assertEquals("حفص عن عاصم", legacyPdfRes.mushafName)
    assertEquals("آخر قراءة: سورة الكهف • ص ٢٩٥", legacyPdfRes.subtitle)
  }

  @Test
  fun classifyWidgetSize_picksSmallAndMediumAndGregorianThreshold() {
    assertEquals(
      PrayerWidgetSizeClass.SMALL to false,
      PrayerWidgetStateResolver.classifyWidgetSize(minWidthDp = 150, minHeightDp = 90),
    )
    assertEquals(
      PrayerWidgetSizeClass.SMALL to false,
      PrayerWidgetStateResolver.classifyWidgetSize(minWidthDp = 250, minHeightDp = 95),
    )
    assertEquals(
      PrayerWidgetSizeClass.MEDIUM to false,
      PrayerWidgetStateResolver.classifyWidgetSize(minWidthDp = 210, minHeightDp = 120),
    )
    assertEquals(
      PrayerWidgetSizeClass.MEDIUM to true,
      PrayerWidgetStateResolver.classifyWidgetSize(minWidthDp = 320, minHeightDp = 140),
    )
  }
}
