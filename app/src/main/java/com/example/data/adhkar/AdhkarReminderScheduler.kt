package com.example.data.adhkar

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.example.data.prayer.AdhanAlarmScheduler
import com.example.data.prayer.AdhanNotificationHelper
import com.example.data.prayer.DailyPrayerTimesRecord
import com.example.data.prayer.PrayerFormatters
import com.example.data.prayer.PrayerTimesRepository
import com.example.data.prayer.PrayerType
import com.example.data.prefs.ReaderPreferences
import java.util.Calendar
import java.util.TimeZone

object AdhkarReminderScheduler {
  private const val MAX_DAY_SLOTS = 3
  private const val WINDOW_MS = 48L * 60L * 60L * 1000L

  private const val REQUEST_CODE_MORNING_BASE = 8200
  private const val REQUEST_CODE_EVENING_BASE = 8220
  private const val REQUEST_CODE_AFTER_PRAYER_BASE = 8240
  private const val REQUEST_CODE_SLEEP_BASE = 8280
  const val MAX_DELIVERY_DELAY_MS = 5L * 60L * 1000L

  fun morningRequestCode(daySlot: Int): Int = REQUEST_CODE_MORNING_BASE + daySlot
  fun eveningRequestCode(daySlot: Int): Int = REQUEST_CODE_EVENING_BASE + daySlot
  fun sleepRequestCode(daySlot: Int): Int = REQUEST_CODE_SLEEP_BASE + daySlot
  fun afterPrayerRequestCode(daySlot: Int, prayerType: PrayerType): Int =
    REQUEST_CODE_AFTER_PRAYER_BASE + (daySlot * 8) + prayerType.ordinal

  fun isStaleTrigger(
    scheduledTriggerMs: Long,
    nowMs: Long,
    maxDelayMs: Long = MAX_DELIVERY_DELAY_MS,
  ): Boolean {
    if (scheduledTriggerMs <= 0L) return false
    return (nowMs - scheduledTriggerMs) > maxDelayMs
  }

  fun collectAlarmsForWindow(
    nowMs: Long,
    windowMs: Long = WINDOW_MS,
    state: AdhkarRemindersState,
    records: List<DailyPrayerTimesRecord>,
    catalog: AdhkarCatalog? = null,
    localTimeZone: TimeZone = TimeZone.getDefault(),
  ): List<ScheduledAdhkarReminder> {
    if (!state.hasAnyEnabled) return emptyList()
    val horizonEnd = nowMs + windowMs
    val out = ArrayList<ScheduledAdhkarReminder>((records.size * 7) + MAX_DAY_SLOTS)

    val morningCat = AdhkarReminderCategoryResolver.resolveCategoryId(AdhkarReminderType.MORNING, catalog)
    val eveningCat = AdhkarReminderCategoryResolver.resolveCategoryId(AdhkarReminderType.EVENING, catalog)
    val sleepCat = AdhkarReminderCategoryResolver.resolveCategoryId(AdhkarReminderType.SLEEP, catalog)
    val afterPrayerCat = AdhkarReminderCategoryResolver.resolveCategoryId(AdhkarReminderType.AFTER_PRAYER, catalog)

    if (records.isNotEmpty() && state.hasPrayerBasedEnabled) {
      records.take(MAX_DAY_SLOTS).forEachIndexed { slot, record ->
        if (state.morningEnabled) {
          val triggerMs = record.fajrEpochMs + state.morningDelayMinutes.coerceIn(0, 180) * 60_000L
          if (triggerMs > nowMs && triggerMs <= horizonEnd) {
            out += ScheduledAdhkarReminder(
              requestCode = morningRequestCode(slot),
              reminderType = AdhkarReminderType.MORNING,
              categoryId = morningCat,
              prayerType = PrayerType.FAJR,
              dateKey = record.dateKey,
              triggerEpochMs = triggerMs,
            )
          }
        }

        if (state.eveningEnabled) {
          val triggerMs = record.asrEpochMs + state.eveningDelayMinutes.coerceIn(0, 180) * 60_000L
          if (triggerMs > nowMs && triggerMs <= horizonEnd) {
            out += ScheduledAdhkarReminder(
              requestCode = eveningRequestCode(slot),
              reminderType = AdhkarReminderType.EVENING,
              categoryId = eveningCat,
              prayerType = PrayerType.ASR,
              dateKey = record.dateKey,
              triggerEpochMs = triggerMs,
            )
          }
        }

        if (state.afterPrayerEnabled) {
          val delayMs = state.afterPrayerDelayMinutes.coerceIn(1, 60) * 60_000L
          for (prayer in AdhkarRemindersState.FARD_PRAYERS) {
            if (!state.isPrayerEnabled(prayer)) continue
            val triggerMs = record.epochFor(prayer) + delayMs
            if (triggerMs > nowMs && triggerMs <= horizonEnd) {
              out += ScheduledAdhkarReminder(
                requestCode = afterPrayerRequestCode(slot, prayer),
                reminderType = AdhkarReminderType.AFTER_PRAYER,
                categoryId = afterPrayerCat,
                prayerType = prayer,
                dateKey = record.dateKey,
                triggerEpochMs = triggerMs,
              )
            }
          }
        }
      }
    }

    if (state.sleepEnabled) {
      val targetHour = state.sleepHour.coerceIn(0, 23)
      val targetMinute = state.sleepMinute.coerceIn(0, 59)
      for (dayOffset in 0 until MAX_DAY_SLOTS) {
        val cal = Calendar.getInstance(localTimeZone).apply {
          timeInMillis = nowMs
          add(Calendar.DAY_OF_YEAR, dayOffset)
          set(Calendar.HOUR_OF_DAY, targetHour)
          set(Calendar.MINUTE, targetMinute)
          set(Calendar.SECOND, 0)
          set(Calendar.MILLISECOND, 0)
        }
        val triggerMs = cal.timeInMillis
        if (triggerMs > nowMs && triggerMs <= horizonEnd) {
          out += ScheduledAdhkarReminder(
            requestCode = sleepRequestCode(dayOffset),
            reminderType = AdhkarReminderType.SLEEP,
            categoryId = sleepCat,
            prayerType = null,
            dateKey = PrayerFormatters.calendarDateKey(cal),
            triggerEpochMs = triggerMs,
          )
        }
      }
    }

    return out.sortedBy { it.triggerEpochMs }
  }

  fun sync(
    context: Context,
    persistedPrayer: ReaderPreferences.PersistedPrayerPreferences,
    remindersState: AdhkarRemindersState,
    repository: PrayerTimesRepository = PrayerTimesRepository(),
  ) {
    runCatching {
      val appCtx = context.applicationContext
      AdhkarNotificationHelper.ensureChannel(appCtx)
      cancelAll(appCtx)

      if (!remindersState.hasAnyEnabled) {
        return
      }

      val nowMs = System.currentTimeMillis()
      val location = persistedPrayer.settings.location
      val records = if (location != null && remindersState.hasPrayerBasedEnabled) {
        val tz = TimeZone.getTimeZone(location.timeZoneId)
        val settings = persistedPrayer.settings
        val validCache = persistedPrayer.cachedSchedule?.takeIf { it.cacheKey == settings.cacheKey() }
        (0 until MAX_DAY_SLOTS).map { dayOffset ->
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
      } else {
        emptyList()
      }

      val alarms = collectAlarmsForWindow(
        nowMs = nowMs,
        windowMs = WINDOW_MS,
        state = remindersState,
        records = records,
        localTimeZone = TimeZone.getDefault(),
      )
      val am = appCtx.getSystemService(AlarmManager::class.java) ?: return
      for (alarm in alarms) {
        val intent = Intent(appCtx, AdhkarReminderReceiver::class.java).apply {
          action = AdhkarReminderReceiver.ACTION_ADHKAR_REMINDER
          putExtra(AdhkarNotificationHelper.EXTRA_ADHKAR_REMINDER_KIND, alarm.reminderType.key)
          putExtra(AdhanNotificationHelper.EXTRA_PRAYER_KEY, alarm.prayerType?.key.orEmpty())
          putExtra(AdhanNotificationHelper.EXTRA_DATE_KEY, alarm.dateKey)
          putExtra(AdhkarNotificationHelper.EXTRA_TRIGGER_EPOCH_MS, alarm.triggerEpochMs)
        }
        val pi = PendingIntent.getBroadcast(
          appCtx,
          alarm.requestCode,
          intent,
          PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        if (AdhanAlarmScheduler.canScheduleExactAlarmsCompat(appCtx)) {
          runCatching {
            am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, alarm.triggerEpochMs, pi)
          }.onFailure {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, alarm.triggerEpochMs, pi)
          }
        } else {
          am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, alarm.triggerEpochMs, pi)
        }
      }
    }
  }

  fun cancelAll(context: Context) {
    val am = context.getSystemService(AlarmManager::class.java) ?: return
    val allCodes = buildList {
      for (slot in 0 until MAX_DAY_SLOTS) {
        add(morningRequestCode(slot))
        add(eveningRequestCode(slot))
        add(sleepRequestCode(slot))
        for (prayer in AdhkarRemindersState.FARD_PRAYERS) {
          add(afterPrayerRequestCode(slot, prayer))
        }
      }
    }
    for (rc in allCodes) {
      val intent = Intent(context, AdhkarReminderReceiver::class.java).apply {
        action = AdhkarReminderReceiver.ACTION_ADHKAR_REMINDER
      }
      val existing = PendingIntent.getBroadcast(
        context,
        rc,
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
