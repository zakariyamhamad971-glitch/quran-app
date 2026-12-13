package com.example.data.khatma

import androidx.compose.runtime.Immutable
import com.example.data.prayer.PrayerType

@Immutable
data class KhatmaPlan(
  val id: String = "active_khatma",
  val mushafKey: String,
  val mushafId: String,
  val mushafIsPdf: Boolean,
  val mushafLabel: String,
  val totalPages: Int,
  val startPage: Int = 1,
  val completedUpToPage: Int = 0,
  val durationDays: Int = 30,
  val startDateKey: String,
  val anchorDateKey: String = startDateKey,
  val anchorCompletedUpToPage: Int = (startPage - 1).coerceAtLeast(0),
  val lastCompletedDateKey: String? = null,
  val lastWirdStartPage: Int? = null,
  val lastWirdEndPage: Int? = null,
  val completedDateKeys: Set<String> = emptySet(),
  val streakDays: Int = 0,
  val isCompleted: Boolean = false,
  val completedAtEpochMs: Long? = null,
  val reminderEnabled: Boolean = false,
  val reminderPrayer: PrayerType = PrayerType.FAJR,
  val reminderDelayMinutes: Int = 15,
) {
  val totalPlannedPages: Int
    get() = (totalPages - (startPage - 1)).coerceAtLeast(1)

  val pagesCompletedCount: Int
    get() = (completedUpToPage - (startPage - 1)).coerceIn(0, totalPlannedPages)

  val progressFraction: Float
    get() = (pagesCompletedCount.toFloat() / totalPlannedPages.toFloat()).coerceIn(0f, 1f)
}

@Immutable
data class KhatmaMissedDaysInfo(
  val missedDaysCount: Int,
  val pagesBehind: Int,
  val pagesPerDayIfSpread: Int,
  val extendedTotalDays: Int,
  val extendedEndDateKey: String,
)

@Immutable
data class DailyWirdSlice(
  val startPage: Int,
  val endPage: Int,
  val pageCount: Int,
  val dayNumber: Int,
  val totalDays: Int,
  val remainingDays: Int,
  val scheduledEndDateKey: String,
  val isCompletedToday: Boolean,
  val isBeforeStartDate: Boolean,
  val missedDaysInfo: KhatmaMissedDaysInfo? = null,
)

@Immutable
data class WirdVerseRangeSummary(
  val startSurahName: String = "",
  val startAyah: Int? = null,
  val endSurahName: String = "",
  val endAyah: Int? = null,
  val displayTextAr: String = "",
)

@Immutable
data class KhatmaCompletionSummary(
  val mushafLabel: String,
  val totalPages: Int,
  val daysTaken: Int,
  val completedAtEpochMs: Long,
  val totalKhatmasCount: Int,
)

@Immutable
data class PersistedKhatmaState(
  val activePlan: KhatmaPlan? = null,
  val completedKhatmasCount: Int = 0,
  val completionSummary: KhatmaCompletionSummary? = null,
)
