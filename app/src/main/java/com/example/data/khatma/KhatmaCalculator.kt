package com.example.data.khatma

import com.example.data.prayer.PrayerFormatters
import com.example.data.quran.SurahMeta
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

object KhatmaCalculator {
  val PRESET_DURATIONS = listOf(7, 10, 15, 30, 60)
  val PRESET_REMINDER_DELAYS_MINUTES = listOf(5, 10, 15, 30, 45, 60)

  fun currentLocalDateKey(
    nowMs: Long = System.currentTimeMillis(),
    timeZone: TimeZone = TimeZone.getDefault(),
  ): String {
    val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
      this.timeZone = timeZone
    }
    return fmt.format(Date(nowMs))
  }

  fun parseDateKeyToUtcNoonCal(dateKey: String): Calendar? {
    val parts = dateKey.trim().split("-")
    if (parts.size != 3) return null
    val y = parts[0].toIntOrNull() ?: return null
    val m = parts[1].toIntOrNull() ?: return null
    val d = parts[2].toIntOrNull() ?: return null
    return Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
      clear()
      set(Calendar.YEAR, y)
      set(Calendar.MONTH, (m - 1).coerceIn(0, 11))
      set(Calendar.DAY_OF_MONTH, d.coerceIn(1, 31))
      set(Calendar.HOUR_OF_DAY, 12)
      set(Calendar.MINUTE, 0)
      set(Calendar.SECOND, 0)
      set(Calendar.MILLISECOND, 0)
    }
  }

  fun addDays(dateKey: String, days: Int): String {
    val cal = parseDateKeyToUtcNoonCal(dateKey) ?: return dateKey
    cal.add(Calendar.DAY_OF_YEAR, days)
    return PrayerFormatters.formatDateKey(
      cal.get(Calendar.YEAR),
      cal.get(Calendar.MONTH) + 1,
      cal.get(Calendar.DAY_OF_MONTH),
    )
  }

  fun daysBetween(fromDateKey: String, toDateKey: String): Int {
    val from = parseDateKeyToUtcNoonCal(fromDateKey) ?: return 0
    val to = parseDateKeyToUtcNoonCal(toDateKey) ?: return 0
    val diffMs = to.timeInMillis - from.timeInMillis
    return (diffMs / 86_400_000.0).roundToInt()
  }

  fun formatDateArabic(dateKey: String, timeZoneId: String = TimeZone.getDefault().id): String {
    val cal = parseDateKeyToUtcNoonCal(dateKey) ?: return dateKey
    return PrayerFormatters.formatGregorianDateArabic(
      year = cal.get(Calendar.YEAR),
      month = cal.get(Calendar.MONTH) + 1,
      day = cal.get(Calendar.DAY_OF_MONTH),
      timeZoneId = timeZoneId,
    )
  }

  fun computeEndDateKey(startDateKey: String, durationDays: Int): String {
    return addDays(startDateKey, (durationDays.coerceAtLeast(1) - 1))
  }

  fun estimateDailyPages(totalPages: Int, startPage: Int, durationDays: Int): Int {
    val remaining = (totalPages.coerceAtLeast(1) - (startPage.coerceIn(1, totalPages.coerceAtLeast(1)) - 1))
      .coerceAtLeast(1)
    return ceil(remaining.toDouble() / durationDays.coerceAtLeast(1)).toInt().coerceAtLeast(1)
  }

  fun computeStreak(completedDateKeys: Set<String>, todayDateKey: String): Int {
    if (completedDateKeys.isEmpty()) return 0
    var cursor = if (completedDateKeys.contains(todayDateKey)) {
      todayDateKey
    } else {
      val yesterday = addDays(todayDateKey, -1)
      if (!completedDateKeys.contains(yesterday)) return 0
      yesterday
    }
    var count = 0
    var guard = 0
    while (completedDateKeys.contains(cursor) && guard < 1000) {
      count++
      cursor = addDays(cursor, -1)
      guard++
    }
    return count
  }

  fun computeDailyWird(plan: KhatmaPlan, todayDateKey: String): DailyWirdSlice {
    val safeTotalPages = plan.totalPages.coerceAtLeast(1)
    val safeDuration = plan.durationDays.coerceAtLeast(1)
    val scheduledEndDateKey = computeEndDateKey(plan.startDateKey, safeDuration)

    val isDoneToday = plan.lastCompletedDateKey == todayDateKey || plan.completedDateKeys.contains(todayDateKey)

    if (plan.isCompleted || plan.completedUpToPage >= safeTotalPages) {
      val start = (plan.lastWirdStartPage ?: safeTotalPages).coerceIn(1, safeTotalPages)
      val end = (plan.lastWirdEndPage ?: safeTotalPages).coerceIn(start, safeTotalPages)
      return DailyWirdSlice(
        startPage = start,
        endPage = end,
        pageCount = (end - start + 1).coerceAtLeast(1),
        dayNumber = safeDuration,
        totalDays = safeDuration,
        remainingDays = 0,
        scheduledEndDateKey = scheduledEndDateKey,
        isCompletedToday = isDoneToday,
        isBeforeStartDate = false,
        missedDaysInfo = null,
      )
    }

    val elapsedFromStart = daysBetween(plan.startDateKey, todayDateKey)
    val isBeforeStart = elapsedFromStart < 0
    val dayNumber = if (isBeforeStart) 1 else (elapsedFromStart + 1).coerceIn(1, safeDuration)
    val remainingDaysRaw = daysBetween(todayDateKey, scheduledEndDateKey) + 1
    val remainingDays = remainingDaysRaw.coerceAtLeast(1)

    if (isDoneToday && plan.lastWirdStartPage != null && plan.lastWirdEndPage != null) {
      val s = plan.lastWirdStartPage.coerceIn(1, safeTotalPages)
      val e = plan.lastWirdEndPage.coerceIn(s, safeTotalPages)
      return DailyWirdSlice(
        startPage = s,
        endPage = e,
        pageCount = (e - s + 1).coerceAtLeast(1),
        dayNumber = dayNumber,
        totalDays = safeDuration,
        remainingDays = (remainingDays - 1).coerceAtLeast(0),
        scheduledEndDateKey = scheduledEndDateKey,
        isCompletedToday = true,
        isBeforeStartDate = isBeforeStart,
        missedDaysInfo = null,
      )
    }

    val nextStartPage = (plan.completedUpToPage + 1).coerceIn(1, safeTotalPages)
    val remainingPages = (safeTotalPages - nextStartPage + 1).coerceAtLeast(1)

    val anchorDaysTotal = (daysBetween(plan.anchorDateKey, scheduledEndDateKey) + 1).coerceAtLeast(1)
    val anchorElapsed = daysBetween(plan.anchorDateKey, todayDateKey).coerceAtLeast(0)
    val anchorRemainingDays = if (isBeforeStart) safeDuration else remainingDays

    val pagesForToday = ceil(remainingPages.toDouble() / anchorRemainingDays.toDouble())
      .toInt()
      .coerceIn(1, remainingPages)
    val todayEndPage = (nextStartPage + pagesForToday - 1).coerceAtMost(safeTotalPages)

    // Detect missed days relative to anchor baseline (anchorDateKey + anchorCompletedUpToPage)
    val anchorBaselinePage = plan.anchorCompletedUpToPage.coerceIn(0, safeTotalPages)
    val anchorPlannedPages = (safeTotalPages - anchorBaselinePage).coerceAtLeast(1)
    val baseDailyPace = ceil(anchorPlannedPages.toDouble() / anchorDaysTotal.toDouble())
      .toInt()
      .coerceAtLeast(1)

    val missedInfo = if (!isBeforeStart && anchorElapsed > 0) {
      val expectedCompletedBeforeToday = if (anchorElapsed >= anchorDaysTotal) {
        safeTotalPages
      } else {
        min(
          safeTotalPages,
          anchorBaselinePage + ((anchorPlannedPages.toLong() * anchorElapsed.toLong()) / anchorDaysTotal.toLong()).toInt(),
        )
      }
      val pagesBehind = (expectedCompletedBeforeToday - plan.completedUpToPage).coerceAtLeast(0)
      if (pagesBehind > 0) {
        val missedDaysCount = max(1, (pagesBehind.toDouble() / baseDailyPace.toDouble()).roundToInt())
        val spreadPagesPerDay = ceil(remainingPages.toDouble() / remainingDays.toDouble())
          .toInt()
          .coerceAtLeast(1)
        val neededDaysAtBasePace = ceil(remainingPages.toDouble() / baseDailyPace.toDouble())
          .toInt()
          .coerceAtLeast(1)
        val extendedEndKey = addDays(todayDateKey, neededDaysAtBasePace - 1)
        val extendedTotalDays = (daysBetween(plan.startDateKey, extendedEndKey) + 1).coerceAtLeast(safeDuration)
        KhatmaMissedDaysInfo(
          missedDaysCount = missedDaysCount,
          pagesBehind = pagesBehind,
          pagesPerDayIfSpread = spreadPagesPerDay,
          extendedTotalDays = extendedTotalDays,
          extendedEndDateKey = extendedEndKey,
        )
      } else {
        null
      }
    } else {
      null
    }

    return DailyWirdSlice(
      startPage = nextStartPage,
      endPage = todayEndPage,
      pageCount = (todayEndPage - nextStartPage + 1).coerceAtLeast(1),
      dayNumber = dayNumber,
      totalDays = safeDuration,
      remainingDays = remainingDays,
      scheduledEndDateKey = scheduledEndDateKey,
      isCompletedToday = false,
      isBeforeStartDate = isBeforeStart,
      missedDaysInfo = missedInfo,
    )
  }

  fun applyCatchUpSpread(plan: KhatmaPlan, todayDateKey: String): KhatmaPlan {
    val safeCompleted = plan.completedUpToPage.coerceIn(0, plan.totalPages)
    return plan.copy(
      anchorDateKey = todayDateKey,
      anchorCompletedUpToPage = safeCompleted,
    )
  }

  fun applyCatchUpExtend(plan: KhatmaPlan, todayDateKey: String): KhatmaPlan {
    val safeTotal = plan.totalPages.coerceAtLeast(1)
    val safeCompleted = plan.completedUpToPage.coerceIn(0, safeTotal)
    val remainingPages = (safeTotal - safeCompleted).coerceAtLeast(1)
    val anchorDaysTotal = (daysBetween(plan.anchorDateKey, computeEndDateKey(plan.startDateKey, plan.durationDays)) + 1)
      .coerceAtLeast(1)
    val anchorPlannedPages = (safeTotal - plan.anchorCompletedUpToPage.coerceIn(0, safeTotal)).coerceAtLeast(1)
    val baseDailyPace = ceil(anchorPlannedPages.toDouble() / anchorDaysTotal.toDouble()).toInt().coerceAtLeast(1)
    val neededDays = ceil(remainingPages.toDouble() / baseDailyPace.toDouble()).toInt().coerceAtLeast(1)
    val extendedEndKey = addDays(todayDateKey, neededDays - 1)
    val newTotalDuration = (daysBetween(plan.startDateKey, extendedEndKey) + 1).coerceAtLeast(plan.durationDays)
    return plan.copy(
      durationDays = newTotalDuration,
      anchorDateKey = todayDateKey,
      anchorCompletedUpToPage = safeCompleted,
    )
  }

  fun resolveSurahRangeFallback(
    startPage: Int,
    endPage: Int,
    surahs: List<SurahMeta>,
    hasPageMapping: Boolean,
  ): WirdVerseRangeSummary {
    if (!hasPageMapping || surahs.isEmpty()) {
      return WirdVerseRangeSummary()
    }
    val startSurah = surahs.lastOrNull { startPage >= it.startPage && startPage <= it.endPage }
      ?: surahs.firstOrNull { it.endPage >= startPage }
      ?: surahs.first()
    val endSurah = surahs.lastOrNull { endPage >= it.startPage && endPage <= it.endPage }
      ?: surahs.lastOrNull { it.startPage <= endPage }
      ?: surahs.last()

    val startName = startSurah.nameArabic.trim()
    val endName = endSurah.nameArabic.trim()
    val display = if (startSurah.id == endSurah.id) {
      "سورة $startName"
    } else {
      "من سورة $startName إلى سورة $endName"
    }
    return WirdVerseRangeSummary(
      startSurahName = startName,
      startAyah = null,
      endSurahName = endName,
      endAyah = null,
      displayTextAr = display,
    )
  }

  fun formatExactVerseRange(
    startVerseKey: String?,
    endVerseKey: String?,
    startPage: Int,
    endPage: Int,
    surahs: List<SurahMeta>,
    hasPageMapping: Boolean,
  ): WirdVerseRangeSummary {
    val fallback = resolveSurahRangeFallback(startPage, endPage, surahs, hasPageMapping)
    if (!hasPageMapping || surahs.isEmpty()) return fallback
    val surahsById = surahs.associateBy { it.id }

    val startParts = startVerseKey?.split(":")
    val startSurahId = startParts?.getOrNull(0)?.toIntOrNull()
    val startAyah = startParts?.getOrNull(1)?.toIntOrNull()

    val endParts = endVerseKey?.split(":")
    val endSurahId = endParts?.getOrNull(0)?.toIntOrNull()
    val endAyah = endParts?.getOrNull(1)?.toIntOrNull()

    if (startSurahId == null && endSurahId == null) return fallback

    val sName = startSurahId?.let { surahsById[it]?.nameArabic } ?: fallback.startSurahName
    val eName = endSurahId?.let { surahsById[it]?.nameArabic } ?: fallback.endSurahName

    val startLabel = buildString {
      if (sName.isNotBlank()) {
        append("سورة ").append(sName)
        if (startAyah != null) {
          append(" (").append(PrayerFormatters.toArabicIndicDigits(startAyah)).append(')')
        }
      }
    }
    val endLabel = buildString {
      if (eName.isNotBlank()) {
        append("سورة ").append(eName)
        if (endAyah != null) {
          append(" (").append(PrayerFormatters.toArabicIndicDigits(endAyah)).append(')')
        }
      }
    }

    val display = when {
      startSurahId != null && startSurahId == endSurahId && startAyah != null && endAyah != null && sName.isNotBlank() ->
        "سورة $sName (${PrayerFormatters.toArabicIndicDigits(startAyah)} - ${PrayerFormatters.toArabicIndicDigits(endAyah)})"
      startLabel.isNotBlank() && endLabel.isNotBlank() ->
        "من $startLabel إلى $endLabel"
      else -> fallback.displayTextAr
    }

    return WirdVerseRangeSummary(
      startSurahName = sName,
      startAyah = startAyah,
      endSurahName = eName,
      endAyah = endAyah,
      displayTextAr = display,
    )
  }
}
