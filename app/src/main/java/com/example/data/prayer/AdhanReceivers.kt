package com.example.data.prayer

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import com.example.StartupStabilityManager
import com.example.data.prefs.ReaderPreferences
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class AdhanAlarmReceiver : BroadcastReceiver() {
  override fun onReceive(context: Context, intent: Intent?) {
    val action = intent?.action ?: return
    val pendingResult = goAsync()
    val appCtx = context.applicationContext

    CoroutineScope(Dispatchers.IO).launch {
      try {
        val prefs = ReaderPreferences(appCtx)
        val persisted = prefs.readPrayerPreferencesOnce()

        if (action == ACTION_PRAYER_ALARM) {
          val prayerKey = intent.getStringExtra(AdhanNotificationHelper.EXTRA_PRAYER_KEY).orEmpty()
          val prayerType = PrayerType.entries.firstOrNull { it.key == prayerKey }
          val dateKey = intent.getStringExtra(AdhanNotificationHelper.EXTRA_DATE_KEY).orEmpty()
          val timeText = intent.getStringExtra(AdhanNotificationHelper.EXTRA_PRAYER_TIME_TEXT).orEmpty()
          val locationName = intent.getStringExtra(AdhanNotificationHelper.EXTRA_LOCATION_NAME)
            ?: persisted.settings.location?.cityOnlyOrNull().orEmpty()

          if (prayerType != null && persisted.adhanSettings.alarmsEnabled) {
            val cfg = persisted.adhanSettings.configFor(prayerType)
            if (cfg.mode != PrayerAlarmMode.SILENT) {
              AdhanPlaybackService.startPrayerAlarm(
                context = appCtx,
                prayerType = prayerType,
                dateKey = dateKey,
                timeText = timeText,
                locationName = locationName,
                config = cfg,
                volumePercent = persisted.adhanSettings.adhanVolumePercent,
                vibrateEnabled = persisted.adhanSettings.vibrateOnAdhan,
                shortAlertOnly = persisted.adhanSettings.shortAlertOnly,
                audioChannel = persisted.adhanSettings.audioChannel,
                minVolumeGuardEnabled = persisted.adhanSettings.minVolumeGuardEnabled,
              )
            }
          }
        } else if (action == ACTION_PRE_ADHAN_REMINDER) {
          val prayerKey = intent.getStringExtra(AdhanNotificationHelper.EXTRA_PRAYER_KEY).orEmpty()
          val prayerType = PrayerType.entries.firstOrNull { it.key == prayerKey }
          val timeText = intent.getStringExtra(AdhanNotificationHelper.EXTRA_PRAYER_TIME_TEXT).orEmpty()
          val locationName = intent.getStringExtra(AdhanNotificationHelper.EXTRA_LOCATION_NAME)
            ?: persisted.settings.location?.cityOnlyOrNull().orEmpty()
          val minutesBefore = intent.getIntExtra(
            AdhanAlarmScheduler.EXTRA_MINUTES_BEFORE,
            persisted.adhanSettings.preAdhanMinutes,
          )
          if (prayerType != null && persisted.adhanSettings.alarmsEnabled && minutesBefore > 0) {
            AdhanNotificationHelper.showPreAdhanNotification(
              context = appCtx,
              prayerType = prayerType,
              minutesBefore = minutesBefore,
              timeText = timeText,
              locationName = locationName,
            )
          }
        } else if (action == ACTION_IQAMA_ALARM) {
          val prayerKey = intent.getStringExtra(AdhanNotificationHelper.EXTRA_PRAYER_KEY).orEmpty()
          val prayerType = PrayerType.entries.firstOrNull { it.key == prayerKey }
          val dateKey = intent.getStringExtra(AdhanNotificationHelper.EXTRA_DATE_KEY).orEmpty()
          val timeText = intent.getStringExtra(AdhanNotificationHelper.EXTRA_PRAYER_TIME_TEXT).orEmpty()
          val locationName = intent.getStringExtra(AdhanNotificationHelper.EXTRA_LOCATION_NAME)
            ?: persisted.settings.location?.cityOnlyOrNull().orEmpty()
          if (prayerType != null && prayerType != PrayerType.SUNRISE) {
            val iqamaCfg = persisted.adhanSettings.iqamaFor(prayerType)
            if (iqamaCfg.enabled) {
              AdhanPlaybackService.startIqamaAlarm(
                context = appCtx,
                prayerType = prayerType,
                dateKey = dateKey,
                timeText = timeText,
                locationName = locationName,
                iqamaConfig = iqamaCfg,
                volumePercent = persisted.adhanSettings.adhanVolumePercent,
                vibrateEnabled = persisted.adhanSettings.vibrateOnAdhan,
                audioChannel = persisted.adhanSettings.audioChannel,
                minVolumeGuardEnabled = persisted.adhanSettings.minVolumeGuardEnabled,
              )
            }
          }
        } else if (action == ACTION_KHATMA_REMINDER) {
          val khatmaState = com.example.data.khatma.KhatmaPreferences(appCtx).readOnce()
          val plan = khatmaState.activePlan
          if (plan != null && plan.reminderEnabled && !plan.isCompleted) {
            val todayKey = com.example.data.khatma.KhatmaCalculator.currentLocalDateKey()
            val wird = com.example.data.khatma.KhatmaCalculator.computeDailyWird(plan, todayKey)
            if (!wird.isCompletedToday) {
              AdhanNotificationHelper.showKhatmaReminderNotification(
                context = appCtx,
                startPage = wird.startPage,
                endPage = wird.endPage,
              )
            }
          }
        } else if (action == ACTION_ADHKAR_REMINDER) {
          val kind = com.example.data.adhkar.AdhkarReminderType.fromKey(
            intent.getStringExtra(AdhanNotificationHelper.EXTRA_ADHKAR_REMINDER_KIND),
          )
          val prayerType = PrayerType.entries.firstOrNull {
            it.key == intent.getStringExtra(AdhanNotificationHelper.EXTRA_PRAYER_KEY)
          }
          val remindersState = com.example.data.adhkar.AdhkarReminderPreferences(appCtx).readOnce()
          val shouldFire = when (kind) {
            com.example.data.adhkar.AdhkarReminderType.MORNING -> remindersState.morningEnabled
            com.example.data.adhkar.AdhkarReminderType.EVENING -> remindersState.eveningEnabled
            com.example.data.adhkar.AdhkarReminderType.AFTER_PRAYER ->
              remindersState.afterPrayerEnabled &&
                (prayerType == null || remindersState.isPrayerEnabled(prayerType))
            null -> false
          }
          if (shouldFire && kind != null) {
            val cachedCatalog = runCatching {
              com.example.data.adhkar.AdhkarRepository(appCtx).readCachedCatalog()
            }.getOrNull()
            val categoryId = com.example.data.adhkar.AdhkarReminderCategoryResolver.resolveCategoryId(
              type = kind,
              catalog = cachedCatalog,
            )
            AdhanNotificationHelper.showAdhkarReminderNotification(
              context = appCtx,
              reminderType = kind,
              categoryId = categoryId,
              prayerType = prayerType,
            )
          }
        }

        // Refresh persistent countdown notification + top-up next 48h alarms
        AdhanAlarmScheduler.syncFromPreferences(appCtx, persisted)
      } catch (e: CancellationException) {
        throw e
      } catch (t: Throwable) {
        runCatching { StartupStabilityManager.recordCrash(appCtx, Thread.currentThread().name, t) }
      } finally {
        pendingResult.finish()
      }
    }
  }

  companion object {
    const val ACTION_PRAYER_ALARM = "com.example.data.prayer.ACTION_PRAYER_ALARM"
    const val ACTION_PRE_ADHAN_REMINDER = "com.example.data.prayer.ACTION_PRE_ADHAN_REMINDER"
    const val ACTION_IQAMA_ALARM = "com.example.data.prayer.ACTION_IQAMA_ALARM"
    const val ACTION_REFRESH_COUNTDOWN = "com.example.data.prayer.ACTION_REFRESH_COUNTDOWN"
    const val ACTION_KHATMA_REMINDER = "com.example.data.khatma.ACTION_KHATMA_REMINDER"
    const val ACTION_ADHKAR_REMINDER = "com.example.data.adhkar.ACTION_ADHKAR_REMINDER"
  }
}

class AdhanBootRescheduleReceiver : BroadcastReceiver() {
  override fun onReceive(context: Context, intent: Intent?) {
    val action = intent?.action ?: return
    if (action != Intent.ACTION_BOOT_COMPLETED &&
      action != Intent.ACTION_TIME_CHANGED &&
      action != Intent.ACTION_TIMEZONE_CHANGED &&
      action != Intent.ACTION_DATE_CHANGED &&
      action != Intent.ACTION_MY_PACKAGE_REPLACED
    ) {
      return
    }
    val pendingResult = goAsync()
    val appCtx = context.applicationContext

    CoroutineScope(Dispatchers.IO).launch {
      try {
        val prefs = ReaderPreferences(appCtx)
        val repository = PrayerTimesRepository()
        val persisted = prefs.readPrayerPreferencesOnce()
        val loc = persisted.settings.location
        val updatedSchedule = if (loc != null) {
          repository.compute30DaySchedule(persisted.settings)?.also {
            prefs.saveCachedPrayerSchedule(it)
          } ?: persisted.cachedSchedule
        } else {
          persisted.cachedSchedule
        }
        AdhanAlarmScheduler.syncFromPreferences(
          context = appCtx,
          persisted = persisted.copy(cachedSchedule = updatedSchedule),
          repository = repository,
        )
      } catch (e: CancellationException) {
        throw e
      } catch (t: Throwable) {
        runCatching { StartupStabilityManager.recordCrash(appCtx, Thread.currentThread().name, t) }
      } finally {
        pendingResult.finish()
      }
    }
  }
}

class AdhanNotificationActionReceiver : BroadcastReceiver() {
  override fun onReceive(context: Context, intent: Intent?) {
    val action = intent?.action ?: return
    val pendingResult = goAsync()
    val appCtx = context.applicationContext

    CoroutineScope(Dispatchers.IO).launch {
      try {
        if (action == ACTION_VOLUME_UP || action == ACTION_VOLUME_DOWN) {
          val persisted = ReaderPreferences(appCtx).readPrayerPreferencesOnce()
          val direction = if (action == ACTION_VOLUME_UP) {
            AudioManager.ADJUST_RAISE
          } else {
            AudioManager.ADJUST_LOWER
          }
          AdhanVolumeController.adjustStreamVolume(
            context = appCtx,
            channel = persisted.adhanSettings.audioChannel,
            direction = direction,
            showUi = true,
          )
          return@launch
        }
        val prayerKey = intent.getStringExtra(AdhanNotificationHelper.EXTRA_PRAYER_KEY).orEmpty()
        val dateKey = intent.getStringExtra(AdhanNotificationHelper.EXTRA_DATE_KEY).orEmpty()
        if (action == ACTION_MARK_PRAYED && prayerKey.isNotBlank() && dateKey.isNotBlank()) {
          ReaderPreferences(appCtx).markPrayerCompleted(dateKey = dateKey, prayerKey = prayerKey)
        }
        AdhanPlaybackService.stopAdhan(appCtx)
      } catch (e: CancellationException) {
        throw e
      } catch (t: Throwable) {
        runCatching { StartupStabilityManager.recordCrash(appCtx, Thread.currentThread().name, t) }
      } finally {
        pendingResult.finish()
      }
    }
  }

  companion object {
    const val ACTION_START_PRAYER = "com.example.data.prayer.NOTIF_START_PRAYER"
    const val ACTION_MARK_PRAYED = "com.example.data.prayer.NOTIF_MARK_PRAYED"
    const val ACTION_DISMISS = "com.example.data.prayer.NOTIF_DISMISS"
    const val ACTION_VOLUME_UP = "com.example.data.prayer.NOTIF_VOLUME_UP"
    const val ACTION_VOLUME_DOWN = "com.example.data.prayer.NOTIF_VOLUME_DOWN"
  }
}
