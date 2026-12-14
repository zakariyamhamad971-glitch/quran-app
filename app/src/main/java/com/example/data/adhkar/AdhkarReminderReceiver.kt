package com.example.data.adhkar

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.StartupStabilityManager
import com.example.data.prayer.AdhanNotificationHelper
import com.example.data.prayer.PrayerType
import com.example.data.prefs.ReaderPreferences
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class AdhkarReminderReceiver : BroadcastReceiver() {
  override fun onReceive(context: Context, intent: Intent?) {
    if (intent?.action != ACTION_ADHKAR_REMINDER) return
    val pendingResult = goAsync()
    val appCtx = context.applicationContext

    CoroutineScope(Dispatchers.IO).launch {
      try {
        val kind = AdhkarReminderType.fromKey(
          intent.getStringExtra(AdhkarNotificationHelper.EXTRA_ADHKAR_REMINDER_KIND),
        )
        val prayerType = PrayerType.entries.firstOrNull {
          it.key == intent.getStringExtra(AdhanNotificationHelper.EXTRA_PRAYER_KEY)
        }
        val scheduledTriggerMs = intent.getLongExtra(
          AdhkarNotificationHelper.EXTRA_TRIGGER_EPOCH_MS,
          -1L,
        )
        val isStale = AdhkarReminderScheduler.isStaleTrigger(
          scheduledTriggerMs = scheduledTriggerMs,
          nowMs = System.currentTimeMillis(),
        )
        val remindersState = AdhkarReminderPreferences(appCtx).readOnce()
        val shouldFire = !isStale && when (kind) {
          AdhkarReminderType.MORNING -> remindersState.morningEnabled
          AdhkarReminderType.EVENING -> remindersState.eveningEnabled
          AdhkarReminderType.SLEEP -> remindersState.sleepEnabled
          AdhkarReminderType.AFTER_PRAYER ->
            remindersState.afterPrayerEnabled &&
              (prayerType == null || remindersState.isPrayerEnabled(prayerType))
          null -> false
        }
        if (shouldFire && kind != null) {
          val cachedCatalog = runCatching {
            AdhkarRepository(appCtx).readCachedCatalog()
          }.getOrNull()
          val categoryId = AdhkarReminderCategoryResolver.resolveCategoryId(
            type = kind,
            catalog = cachedCatalog,
          )
          AdhkarNotificationHelper.showAdhkarReminderNotification(
            context = appCtx,
            reminderType = kind,
            categoryId = categoryId,
            prayerType = prayerType,
          )
        }

        val persisted = ReaderPreferences(appCtx).readPrayerPreferencesOnce()
        AdhkarReminderScheduler.sync(
          context = appCtx,
          persistedPrayer = persisted,
          remindersState = remindersState,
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

  companion object {
    const val ACTION_ADHKAR_REMINDER = "com.example.data.adhkar.ACTION_ADHKAR_REMINDER"
  }
}
