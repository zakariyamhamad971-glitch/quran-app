package com.example.data.khatma

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.example.data.prayer.AdhanAlarmReceiver
import com.example.data.prayer.AdhanAlarmScheduler
import com.example.data.prayer.AdhanNotificationHelper
import com.example.data.prayer.PrayerFormatters
import com.example.data.prayer.PrayerTimesRepository
import com.example.data.prayer.PrayerType
import com.example.data.prefs.ReaderPreferences
import java.util.Calendar
import java.util.TimeZone

object KhatmaReminderScheduler {
  private const val REQUEST_CODE_BASE = 8000
  private const val MAX_DAY_SLOTS = 3
  private const val WINDOW_MS = 48L * 60L * 60L * 1000L

  fun requestCodeForSlot(daySlot: Int): Int = REQUEST_CODE_BASE + daySlot

  fun collectTriggerTimesForWindow(
    nowMs: Long,
    windowMs: Long = WINDOW_MS,
    plan: KhatmaPlan?,
    records: List<com.example.data.prayer.DailyPrayerTimesRecord>,
  ): List<Pair<Int, Long>> {
    if (plan == null || !plan.reminderEnabled || plan.isCompleted || records.isEmpty()) {
      return emptyList()
    }
    val prayer = if (plan.reminderPrayer == PrayerType.SUNRISE) PrayerType.FAJR else plan.reminderPrayer
    val delayMs = plan.reminderDelayMinutes.coerceIn(0, 180) * 60_000L
    val horizonEnd = nowMs + windowMs
    val out = ArrayList<Pair<Int, Long>>(MAX_DAY_SLOTS)
    records.take(MAX_DAY_SLOTS).forEachIndexed { slot, record ->
      val triggerMs = record.epochFor(prayer) + delayMs
      if (triggerMs > nowMs && triggerMs <= horizonEnd) {
        out += requestCodeForSlot(slot) to triggerMs
      }
    }
    return out
  }

  fun sync(
    context: Context,
    persistedPrayer: ReaderPreferences.PersistedPrayerPreferences,
    khatmaState: PersistedKhatmaState,
    repository: PrayerTimesRepository = PrayerTimesRepository(),
  ) {
    runCatching {
      val appCtx = context.applicationContext
      AdhanNotificationHelper.ensureChannels(appCtx)
      cancelAll(appCtx)

      val plan = khatmaState.activePlan
      val location = persistedPrayer.settings.location
      if (plan == null || !plan.reminderEnabled || plan.isCompleted || location == null) {
        return
      }

      val nowMs = System.currentTimeMillis()
      val tz = TimeZone.getTimeZone(location.timeZoneId)
      val settings = persistedPrayer.settings
      val validCache = persistedPrayer.cachedSchedule?.takeIf { it.cacheKey == settings.cacheKey() }
      val records = (0 until MAX_DAY_SLOTS).map { dayOffset ->
        val cal = Calendar.getInstance(tz).apply {
          timeInMillis = nowMs
          add(Calendar.DAY_OF_YEAR, dayOffset)
        }
        val key = PrayerFormatters.calendarDateKey(cal)
        validCache?.daysByDateKey?.get(key) ?: repository.computeDay(
          location = location,
          method = settings.calculationMethod,
          madhab = settings.asrMadhab,
          highLatitudeRule = settings.highLatitudeRule,
          adjustments = settings.adjustments,
          year = cal.get(Calendar.YEAR),
          month = cal.get(Calendar.MONTH) + 1,
          day = cal.get(Calendar.DAY_OF_MONTH),
        )
      }

      val triggers = collectTriggerTimesForWindow(
        nowMs = nowMs,
        windowMs = WINDOW_MS,
        plan = plan,
        records = records,
      )
      val am = appCtx.getSystemService(AlarmManager::class.java) ?: return
      for ((requestCode, triggerMs) in triggers) {
        val intent = Intent(appCtx, AdhanAlarmReceiver::class.java).apply {
          action = AdhanAlarmReceiver.ACTION_KHATMA_REMINDER
        }
        val pi = PendingIntent.getBroadcast(
          appCtx,
          requestCode,
          intent,
          PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        if (AdhanAlarmScheduler.canScheduleExactAlarmsCompat(appCtx)) {
          runCatching {
            am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerMs, pi)
          }.onFailure {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerMs, pi)
          }
        } else {
          am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerMs, pi)
        }
      }
    }
  }

  fun cancelAll(context: Context) {
    val am = context.getSystemService(AlarmManager::class.java) ?: return
    for (slot in 0 until MAX_DAY_SLOTS) {
      val intent = Intent(context, AdhanAlarmReceiver::class.java).apply {
        action = AdhanAlarmReceiver.ACTION_KHATMA_REMINDER
      }
      val existing = PendingIntent.getBroadcast(
        context,
        requestCodeForSlot(slot),
        intent,
        PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE,
      )
      if (existing != null) {
        am.cancel(existing)
        existing.cancel()
      }
    }
  }
}
