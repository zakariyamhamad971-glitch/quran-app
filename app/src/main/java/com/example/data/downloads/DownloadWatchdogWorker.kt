package com.example.data.downloads

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit

/**
 * Periodic WorkManager watchdog (15-minute minimum OS interval) active ONLY while there are
 * unfinished items in the queue. Ensures that even if the system killed background work under
 * battery pressure, downloads automatically kick back in until complete, then cancels itself.
 */
class DownloadWatchdogWorker(
  appContext: Context,
  workerParams: WorkerParameters,
) : CoroutineWorker(appContext, workerParams) {

  companion object {
    const val UNIQUE_WATCHDOG_NAME = "qabasat_downloads_watchdog"

    fun schedule(context: Context) {
      val appCtx = context.applicationContext
      val req = PeriodicWorkRequestBuilder<DownloadWatchdogWorker>(15L, TimeUnit.MINUTES)
        .build()
      runCatching {
        WorkManager.getInstance(appCtx).enqueueUniquePeriodicWork(
          UNIQUE_WATCHDOG_NAME,
          ExistingPeriodicWorkPolicy.KEEP,
          req,
        )
      }
    }

    fun cancel(context: Context) {
      runCatching {
        WorkManager.getInstance(context.applicationContext).cancelUniqueWork(UNIQUE_WATCHDOG_NAME)
      }
    }
  }

  override suspend fun doWork(): Result {
    val appCtx = applicationContext
    val store = UnifiedDownloadQueueStore.getInstance(appCtx)

    val net = DownloadPreferences.inspectNetwork(appCtx)
    if (net.isOnline) {
      store.promoteWaitingForNetworkToQueued()
      if (net.isUnmeteredWifi) {
        store.promoteWaitingForWifiToQueued()
      }
    }

    if (store.hasUnfinishedWork()) {
      UnifiedDownloadWorker.scheduleIfPending(appCtx)
    } else {
      cancel(appCtx)
    }

    // Also keep legacy stores alive if any pending items remain from prior sessions
    PersistentDownloadsBootScheduler.reschedulePendingDownloads(appCtx)

    return Result.success()
  }
}
