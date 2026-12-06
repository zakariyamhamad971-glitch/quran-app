package com.example.widget

import com.example.data.pdf.ColorsGuideParser
import com.example.data.pdf.PdfMushafEntry
import com.example.data.prayer.DailyPrayerTimesRecord
import com.example.data.prayer.PrayerFormatters
import com.example.data.prayer.PrayerTimesRepository
import com.example.data.prayer.PrayerType
import com.example.data.prefs.PersistedReaderState
import com.example.data.prefs.ReaderPreferences
import com.example.data.quran.MushafRegistry
import com.example.data.quran.SurahMeta
import java.util.Calendar
import java.util.TimeZone

enum class PrayerWidgetSizeClass {
  SMALL,
  MEDIUM,
}

sealed interface PrayerWidgetPrayerState {
  data class Ready(
    val prayerType: PrayerType,
    val prayerName: String,
    val nextLabel: String,
    val timeText: String,
    val targetEpochMs: Long,
    val remainingMs: Long,
    val hijriDateText: String,
    val gregorianDateText: String,
    val locationLabel: String?,
    val isTomorrow: Boolean,
    val isDaytime: Boolean,
  ) : PrayerWidgetPrayerState

  data class MissingLocation(
    val message: String = MSG_SET_LOCATION,
  ) : PrayerWidgetPrayerState

  companion object {
    const val MSG_SET_LOCATION = "اضبط الموقع من التطبيق"
  }
}

sealed interface PrayerWidgetLastReadState {
  data class Resume(
    val mushafName: String,
    val subtitle: String,
    val isPdf: Boolean,
    val mushafId: String,
    val pageIndex: Int,
    val displayPageNumber: Int,
  ) : PrayerWidgetLastReadState

  data class StartReading(
    val label: String = LABEL_START_READING,
  ) : PrayerWidgetLastReadState

  companion object {
    const val LABEL_START_READING = "ابدأ القراءة"
  }
}

data class PrayerWidgetUiState(
  val prayerState: PrayerWidgetPrayerState,
  val lastReadState: PrayerWidgetLastReadState,
  val sizeClass: PrayerWidgetSizeClass,
  val showGregorianDate: Boolean,
)

object PrayerWidgetStateResolver {

  fun classifyWidgetSize(minWidthDp: Int, minHeightDp: Int): Pair<PrayerWidgetSizeClass, Boolean> {
    if (minWidthDp <= 0 && minHeightDp <= 0) {
      return PrayerWidgetSizeClass.MEDIUM to true
    }
    val sizeClass = if (minWidthDp < 200 || minHeightDp < 105) {
      PrayerWidgetSizeClass.SMALL
    } else {
      PrayerWidgetSizeClass.MEDIUM
    }
    val showGregorian = sizeClass == PrayerWidgetSizeClass.MEDIUM && minWidthDp >= 230 && minHeightDp >= 115
    return sizeClass to showGregorian
  }

  fun resolveWidgetState(
    prayerPrefs: ReaderPreferences.PersistedPrayerPreferences,
    readerState: PersistedReaderState,
    pdfManifest: List<PdfMushafEntry>,
    localPdfIds: Set<String>,
    surahs: List<SurahMeta>,
    minWidthDp: Int,
    minHeightDp: Int,
    nowEpochMs: Long = System.currentTimeMillis(),
    repository: PrayerTimesRepository = PrayerTimesRepository(),
    hijriDateFormatter: (Int, Int, Int, String) -> String = { y, m, d, tz ->
      runCatching { PrayerFormatters.formatHijriDateArabic(y, m, d, tz) }.getOrDefault("")
    },
  ): PrayerWidgetUiState {
    val (sizeClass, showGregorian) = classifyWidgetSize(minWidthDp, minHeightDp)
    val prayerState = resolvePrayerState(
      prayerPrefs = prayerPrefs,
      nowEpochMs = nowEpochMs,
      repository = repository,
      hijriDateFormatter = hijriDateFormatter,
    )
    val lastReadState = resolveLastReadState(
      readerState = readerState,
      pdfManifest = pdfManifest,
      localPdfIds = localPdfIds,
      surahs = surahs,
    )
    return PrayerWidgetUiState(
      prayerState = prayerState,
      lastReadState = lastReadState,
      sizeClass = sizeClass,
      showGregorianDate = showGregorian,
    )
  }

  fun resolvePrayerState(
    prayerPrefs: ReaderPreferences.PersistedPrayerPreferences,
    nowEpochMs: Long = System.currentTimeMillis(),
    repository: PrayerTimesRepository = PrayerTimesRepository(),
    hijriDateFormatter: (Int, Int, Int, String) -> String = { y, m, d, tz ->
      runCatching { PrayerFormatters.formatHijriDateArabic(y, m, d, tz) }.getOrDefault("")
    },
  ): PrayerWidgetPrayerState {
    val settings = prayerPrefs.settings
    val location = settings.location ?: return PrayerWidgetPrayerState.MissingLocation()

    return runCatching {
      val tz = TimeZone.getTimeZone(location.timeZoneId)
      val todayCal = Calendar.getInstance(tz).apply { timeInMillis = nowEpochMs }
      val tomorrowCal = (todayCal.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, 1) }

      val todayKey = PrayerFormatters.calendarDateKey(todayCal)
      val tomorrowKey = PrayerFormatters.calendarDateKey(tomorrowCal)

      val validCache = prayerPrefs.cachedSchedule?.takeIf { it.cacheKey == settings.cacheKey() }
      val todayRec: DailyPrayerTimesRecord = validCache?.daysByDateKey?.get(todayKey)
        ?: repository.computeDay(
          location = location,
          method = settings.calculationMethod,
          madhab = settings.asrMadhab,
          highLatitudeRule = settings.highLatitudeRule,
          adjustments = settings.adjustments,
          year = todayCal.get(Calendar.YEAR),
          month = todayCal.get(Calendar.MONTH) + 1,
          day = todayCal.get(Calendar.DAY_OF_MONTH),
        )
      val tomorrowRec: DailyPrayerTimesRecord = validCache?.daysByDateKey?.get(tomorrowKey)
        ?: repository.computeDay(
          location = location,
          method = settings.calculationMethod,
          madhab = settings.asrMadhab,
          highLatitudeRule = settings.highLatitudeRule,
          adjustments = settings.adjustments,
          year = tomorrowCal.get(Calendar.YEAR),
          month = tomorrowCal.get(Calendar.MONTH) + 1,
          day = tomorrowCal.get(Calendar.DAY_OF_MONTH),
        )

      val nextTarget = repository.resolveNextPrayer(
        todayRecord = todayRec,
        tomorrowRecord = tomorrowRec,
        nowEpochMs = nowEpochMs,
      ) ?: return@runCatching PrayerWidgetPrayerState.MissingLocation()

      val year = todayCal.get(Calendar.YEAR)
      val month = todayCal.get(Calendar.MONTH) + 1
      val day = todayCal.get(Calendar.DAY_OF_MONTH)

      val nextLabel = if (nextTarget.isTomorrow) {
        "الصلاة القادمة (غداً)"
      } else {
        "الصلاة القادمة"
      }

      PrayerWidgetPrayerState.Ready(
        prayerType = nextTarget.prayerType,
        prayerName = nextTarget.prayerType.arabicName,
        nextLabel = nextLabel,
        timeText = PrayerFormatters.formatTime12hArabic(nextTarget.targetEpochMs, location.timeZoneId),
        targetEpochMs = nextTarget.targetEpochMs,
        remainingMs = (nextTarget.targetEpochMs - nowEpochMs).coerceAtLeast(0L),
        hijriDateText = hijriDateFormatter(year, month, day, location.timeZoneId),
        gregorianDateText = PrayerFormatters.formatGregorianDateArabic(year, month, day, location.timeZoneId),
        locationLabel = location.cityOnlyOrNull(),
        isTomorrow = nextTarget.isTomorrow,
        isDaytime = repository.isDaytime(todayRec, nowEpochMs),
      )
    }.getOrElse {
      PrayerWidgetPrayerState.MissingLocation()
    }
  }

  fun resolveLastReadState(
    readerState: PersistedReaderState,
    pdfManifest: List<PdfMushafEntry>,
    localPdfIds: Set<String>,
    surahs: List<SurahMeta>,
  ): PrayerWidgetLastReadState {
    val normLocalPdfIds = localPdfIds.map { ColorsGuideParser.normalizeId(it) }.toHashSet()
    val normActivePdfId = ColorsGuideParser.normalizeId(readerState.activePdfMushafId)
    val hasActivePdfOnDisk = readerState.activeMushafIsPdf &&
      normActivePdfId.isNotEmpty() &&
      normLocalPdfIds.contains(normActivePdfId)

    val hasAnyDownloadedMushaf = readerState.downloadedMushafIds.isNotEmpty() ||
      normLocalPdfIds.isNotEmpty() ||
      hasActivePdfOnDisk

    val hasReadYet = readerState.recentPages.isNotEmpty() || readerState.lastPage > 1
    if (!hasAnyDownloadedMushaf || !hasReadYet) {
      return PrayerWidgetLastReadState.StartReading()
    }

    if (readerState.activeMushafIsPdf && !readerState.activePdfMushafId.isNullOrBlank()) {
      val entry = pdfManifest.firstOrNull { ColorsGuideParser.normalizeId(it.id) == normActivePdfId }
      val pdfAvailable = hasActivePdfOnDisk || (entry != null && normLocalPdfIds.contains(ColorsGuideParser.normalizeId(entry.id)))
      if (pdfAvailable) {
        val totalPages = entry?.pages?.coerceAtLeast(1) ?: 604
        val pageIndex = readerState.lastPage.coerceIn(1, totalPages)
        val isExtended = entry?.isExtendedQiraatMushaf == true
        val displayPage = if (isExtended) entry.displayPageNumber(pageIndex) else pageIndex
        val mushafName = entry?.riwayaAr?.takeIf { it.isNotBlank() }
          ?: entry?.titleAr?.takeIf { it.isNotBlank() }
          ?: "مصحف الروايات"
        val surahName = if (!isExtended) {
          surahs.firstOrNull { pageIndex in it.startPage..it.endPage }?.nameArabic
        } else {
          null
        }
        val subtitle = formatLastReadSubtitle(surahName = surahName, displayPageNumber = displayPage)
        return PrayerWidgetLastReadState.Resume(
          mushafName = mushafName,
          subtitle = subtitle,
          isPdf = true,
          mushafId = entry?.id ?: readerState.activePdfMushafId,
          pageIndex = pageIndex,
          displayPageNumber = displayPage,
        )
      }
    }

    if (readerState.downloadedMushafIds.isNotEmpty()) {
      val targetTextId = if (readerState.downloadedMushafIds.contains(readerState.activeMushafId)) {
        readerState.activeMushafId
      } else {
        readerState.downloadedMushafIds.first()
      }
      val item = MushafRegistry.getById(targetTextId)
      val pageIndex = readerState.lastPage.coerceIn(1, 604)
      val surahName = surahs.firstOrNull { pageIndex in it.startPage..it.endPage }?.nameArabic
      val subtitle = formatLastReadSubtitle(surahName = surahName, displayPageNumber = pageIndex)
      return PrayerWidgetLastReadState.Resume(
        mushafName = item.title,
        subtitle = subtitle,
        isPdf = false,
        mushafId = item.id,
        pageIndex = pageIndex,
        displayPageNumber = pageIndex,
      )
    }

    val fallbackPdfId = localPdfIds.firstOrNull() ?: return PrayerWidgetLastReadState.StartReading()
    val normFallbackId = ColorsGuideParser.normalizeId(fallbackPdfId)
    val entry = pdfManifest.firstOrNull { ColorsGuideParser.normalizeId(it.id) == normFallbackId }
    val totalPages = entry?.pages?.coerceAtLeast(1) ?: 604
    val pageIndex = readerState.lastPage.coerceIn(1, totalPages)
    val isExtended = entry?.isExtendedQiraatMushaf == true
    val displayPage = if (isExtended) entry.displayPageNumber(pageIndex) else pageIndex
    val mushafName = entry?.riwayaAr?.takeIf { it.isNotBlank() }
      ?: entry?.titleAr?.takeIf { it.isNotBlank() }
      ?: "مصحف الروايات"
    val surahName = if (!isExtended) {
      surahs.firstOrNull { pageIndex in it.startPage..it.endPage }?.nameArabic
    } else {
      null
    }
    return PrayerWidgetLastReadState.Resume(
      mushafName = mushafName,
      subtitle = formatLastReadSubtitle(surahName = surahName, displayPageNumber = displayPage),
      isPdf = true,
      mushafId = entry?.id ?: fallbackPdfId,
      pageIndex = pageIndex,
      displayPageNumber = displayPage,
    )
  }

  fun formatLastReadSubtitle(surahName: String?, displayPageNumber: Int): String {
    val pageStr = PrayerFormatters.toArabicIndicDigits(displayPageNumber.coerceAtLeast(1))
    return if (!surahName.isNullOrBlank()) {
      "آخر قراءة: سورة $surahName • ص $pageStr"
    } else {
      "آخر قراءة: صفحة $pageStr"
    }
  }
}
