package com.example.data.adhkar

import androidx.compose.runtime.Immutable
import com.example.data.prayer.PrayerType

enum class AdhkarReminderType(
  val key: String,
  val defaultCategoryId: String,
  val titleAr: String,
) {
  MORNING(
    key = "morning",
    defaultCategoryId = "morning",
    titleAr = "أذكار الصباح",
  ),
  EVENING(
    key = "evening",
    defaultCategoryId = "evening",
    titleAr = "أذكار المساء",
  ),
  SLEEP(
    key = "sleep",
    defaultCategoryId = "c030",
    titleAr = "أذكار النوم",
  ),
  AFTER_PRAYER(
    key = "after_prayer",
    defaultCategoryId = "c027",
    titleAr = "أذكار بعد السلام من الصلاة",
  ),
  ;

  companion object {
    const val AFTER_PRAYER_CATEGORY_ID = "c027"
    const val SLEEP_CATEGORY_ID = "c030"

    fun fromKey(key: String?): AdhkarReminderType? =
      entries.firstOrNull { it.key == key }
  }
}

@Immutable
data class AdhkarRemindersState(
  val afterPrayerEnabled: Boolean = false,
  val afterPrayerEnabledMap: Map<PrayerType, Boolean> = defaultAfterPrayerMap(),
  val afterPrayerDelayMinutes: Int = 10,
  val morningEnabled: Boolean = true,
  val morningDelayMinutes: Int = 30,
  val eveningEnabled: Boolean = true,
  val eveningDelayMinutes: Int = 20,
  val sleepEnabled: Boolean = true,
  val sleepHour: Int = 22,
  val sleepMinute: Int = 0,
  val permissionPromptDismissed: Boolean = false,
) {
  fun isPrayerEnabled(prayerType: PrayerType): Boolean {
    if (prayerType == PrayerType.SUNRISE) return false
    return afterPrayerEnabledMap[prayerType] ?: true
  }

  val hasPrayerBasedEnabled: Boolean
    get() = morningEnabled ||
      eveningEnabled ||
      (afterPrayerEnabled && FARD_PRAYERS.any { isPrayerEnabled(it) })

  val hasAnyEnabled: Boolean
    get() = hasPrayerBasedEnabled || sleepEnabled

  companion object {
    val FARD_PRAYERS: List<PrayerType> = listOf(
      PrayerType.FAJR,
      PrayerType.DHUHR,
      PrayerType.ASR,
      PrayerType.MAGHRIB,
      PrayerType.ISHA,
    )

    val PRESET_AFTER_PRAYER_DELAYS = listOf(5, 10, 15, 20, 30)
    val PRESET_MORNING_EVENING_DELAYS = listOf(10, 15, 20, 30, 45, 60)
    val PRESET_SLEEP_TIMES: List<Pair<Int, Int>> = listOf(
      21 to 0,
      21 to 30,
      22 to 0,
      22 to 30,
      23 to 0,
    )

    fun defaultAfterPrayerMap(): Map<PrayerType, Boolean> =
      FARD_PRAYERS.associateWith { true }
  }
}

@Immutable
data class ScheduledAdhkarReminder(
  val requestCode: Int,
  val reminderType: AdhkarReminderType,
  val categoryId: String,
  val prayerType: PrayerType?,
  val dateKey: String,
  val triggerEpochMs: Long,
)

object AdhkarReminderCategoryResolver {
  fun resolveCategoryId(
    type: AdhkarReminderType,
    catalog: AdhkarCatalog? = null,
  ): String {
    val cats = catalog?.visibleCategories.orEmpty()
    return when (type) {
      AdhkarReminderType.MORNING ->
        cats.firstOrNull { it.id == "morning" || it.titleAr.contains("أذكار الصباح") }?.id ?: "morning"
      AdhkarReminderType.EVENING ->
        cats.firstOrNull { it.id == "evening" || it.titleAr.contains("أذكار المساء") }?.id ?: "evening"
      AdhkarReminderType.SLEEP ->
        cats.firstOrNull { it.id == AdhkarReminderType.SLEEP_CATEGORY_ID }?.id
          ?: cats.firstOrNull { it.titleAr.contains("أذكار النوم") }?.id
          ?: AdhkarReminderType.SLEEP_CATEGORY_ID
      AdhkarReminderType.AFTER_PRAYER ->
        cats.firstOrNull {
          it.id == AdhkarReminderType.AFTER_PRAYER_CATEGORY_ID ||
            it.titleAr.contains("بعد السلام")
        }?.id ?: AdhkarReminderType.AFTER_PRAYER_CATEGORY_ID
    }
  }
}
