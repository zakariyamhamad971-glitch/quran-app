package com.example.data.downloads

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.data.audio.LowStorageException
import com.example.data.audio.PermanentHttpException
import com.example.data.quran.QuranApiClient
import com.example.data.storage.InsufficientStorageSpaceException
import com.example.data.storage.SegmentedHttpStatusException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.select
import java.util.concurrent.TimeUnit

/**
 * Unified WorkManager foreground worker (`foregroundServiceType="dataSync"`):
 * - Runs up to 3 downloads concurrently (adaptive 3 -> 2 -> 1 -> 3)
 * - Displays ONE persistent foreground notification for the whole queue
 * - Never gives up on transient network/5xx/429/timeout failures -> WAITING_FOR_NETWORK
 * - Only fails permanently on 404/410, confirmed insufficient storage, or 3+ validation mismatches
 * - Pauses heavy work cleanly and releases wake locks when offline, resuming automatically
 */
class UnifiedDownloadWorker(
  appContext: Context,
  workerParams: WorkerParameters,
) : CoroutineWorker(appContext, workerParams) {

  companion object {
    const val UNIQUE_WORK_NAME = "qabasat_unified_downloads"
    const val UNIQUE_WIFI_WORK_NAME = "qabasat_unified_downloads_wifi"
    private const val PROGRESS_NOTIFY_INTERVAL_MS = 350L

    fun scheduleIfPending(context: Context, replaceIfIdle: Boolean = false) {
      val appCtx = context.applicationContext
      val store = UnifiedDownloadQueueStore.getInstance(appCtx)
      val prefs = DownloadPreferences.getInstance(appCtx)

      if (!store.hasUnfinishedWork()) {
        DownloadWatchdogWorker.cancel(appCtx)
        return
      }

      DownloadWatchdogWorker.schedule(appCtx)

      val hasNetworkWaiting = store.hasRunnableOrNetworkWaitingWork()
      val hasWifiOnly = store.hasWifiOnlyWaitingWork()

      if (hasNetworkWaiting) {
        val netType = if (prefs.isMobileDataAllowed()) NetworkType.CONNECTED else NetworkType.UNMETERED
        val constraints = Constraints.Builder()
          .setRequiredNetworkType(netType)
          .build()
        val req = OneTimeWorkRequestBuilder<UnifiedDownloadWorker>()
          .setConstraints(constraints)
          .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15L, TimeUnit.SECONDS)
          .build()
        runCatching {
          WorkManager.getInstance(appCtx).enqueueUniqueWork(
            UNIQUE_WORK_NAME,
            if (replaceIfIdle) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP,
            req,
          )
        }
      }

      if (hasWifiOnly) {
        val wifiConstraints = Constraints.Builder()
          .setRequiredNetworkType(NetworkType.UNMETERED)
          .build()
        val req = OneTimeWorkRequestBuilder<UnifiedDownloadWorker>()
          .setConstraints(wifiConstraints)
          .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15L, TimeUnit.SECONDS)
          .build()
        runCatching {
          WorkManager.getInstance(appCtx).enqueueUniqueWork(
            UNIQUE_WIFI_WORK_NAME,
            if (replaceIfIdle) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP,
            req,
          )
        }
      }
    }

    /**
     * Enqueues immediate connected work for items explicitly confirmed by user on cellular
     * (e.g., user tapped "تحميل الآن" on >200 MB dialog).
     */
    fun enqueueImmediateConnected(context: Context) {
      val appCtx = context.applicationContext
      DownloadWatchdogWorker.schedule(appCtx)
      val constraints = Constraints.Builder()
        .setRequiredNetworkType(NetworkType.CONNECTED)
        .build()
      val req = OneTimeWorkRequestBuilder<UnifiedDownloadWorker>()
        .setConstraints(constraints)
        .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15L, TimeUnit.SECONDS)
        .build()
      runCatching {
        WorkManager.getInstance(appCtx).enqueueUniqueWork(
          UNIQUE_WORK_NAME,
          ExistingWorkPolicy.KEEP,
          req,
        )
      }
    }
  }

  override suspend fun doWork(): Result {
    val store = UnifiedDownloadQueueStore.getInstance(applicationContext)
    val prefs = DownloadPreferences.getInstance(applicationContext)
    val executor = UnifiedDownloadExecutor(applicationContext, store)
    val adaptive = AdaptiveDownloadController()

    if (!store.hasUnfinishedWork()) {
      DownloadWatchdogWorker.cancel(applicationContext)
      DownloadNotificationHelper.cancelUnifiedQueueNotification(applicationContext)
      return Result.success()
    }

    // Check early offline before raising heavy foreground service if already disconnected
    val initialNet = DownloadPreferences.inspectNetwork(applicationContext)
    if (!initialNet.isOnline) {
      store.markAllRunningOrQueuedWaitingForNetwork()
      DownloadNotificationHelper.notifyUnifiedQueueProgress(
        context = applicationContext,
        summary = store.summaryState.value,
        waitingForNetwork = true,
      )
      DownloadWatchdogWorker.schedule(applicationContext)
      return Result.retry()
    }

    runCatching {
      setForeground(
        DownloadNotificationHelper.createUnifiedQueueForegroundInfo(
          context = applicationContext,
          summary = store.summaryState.value,
        ),
      )
    }

    var shouldRetry = false
    var enteredOfflineWait = false
    var sessionCompletedCount = 0
    var sessionFailedCount = 0
    var backoffUntilMs = 0L

    val inFlight = LinkedHashMap<String, Deferred<Unit>>()

    coroutineScope {
      val notifyTicker = launch(Dispatchers.Default) {
        while (isActive && !isStopped) {
          delay(PROGRESS_NOTIFY_INTERVAL_MS)
          if (store.hasRunnableOrNetworkWaitingWork()) {
            DownloadNotificationHelper.notifyUnifiedQueueProgress(
              context = applicationContext,
              summary = store.summaryState.value,
            )
          }
        }
      }

      try {
        while (!isStopped) {
          val now = System.currentTimeMillis()
          if (backoffUntilMs > now && inFlight.isEmpty()) {
            delay((backoffUntilMs - now).coerceAtMost(5_000L))
          }

          val net = DownloadPreferences.inspectNetwork(applicationContext)
          if (!net.isOnline) {
            inFlight.values.forEach { it.cancel() }
            runCatching { inFlight.values.awaitAll() }
            inFlight.clear()
            store.markAllRunningOrQueuedWaitingForNetwork()
            enteredOfflineWait = true
            shouldRetry = true
            break
          }

          if (net.isUnmeteredWifi && store.hasWifiOnlyWaitingWork()) {
            store.promoteWaitingForWifiToQueued()
          }

          val allowCellularAuto = prefs.isMobileDataAllowed()
          val maxSlots = adaptive.currentConcurrency
          store.setAdaptiveState(maxSlots, adaptive.isDegraded)

          val availableSlots = (maxSlots - inFlight.size).coerceAtLeast(0)
          if (availableSlots > 0) {
            val batch = store.selectNextDispatchBatch(
              maxSlots = availableSlots,
              inFlightIds = inFlight.keys,
              isOnline = net.isOnline,
              isUnmeteredWifi = net.isUnmeteredWifi,
              allowCellularAutoResume = allowCellularAuto,
            )

            for (candidate in batch) {
              val running = store.markRunning(candidate.id) ?: continue
              val job = async(Dispatchers.IO) {
                try {
                  executor.executeItem(
                    item = running,
                    httpClient = QuranApiClient.adaptiveHttpClient(adaptive.degradedLevel),
                    isWorkerStopped = { isStopped },
                  )
                  val (nextMax, degraded) = adaptive.recordSuccess()
                  store.setAdaptiveState(nextMax, degraded)
                  sessionCompletedCount++
                } catch (cancel: CancellationException) {
                  if (isStopped && store.isItemRunnable(running.id)) {
                    store.markRequeuedAfterPauseOrStop(running.id)
                  }
                  throw cancel
                } catch (t: Throwable) {
                  if (!store.isItemRunnable(running.id)) return@async
                  when {
                    UnifiedDownloadExecutor.isPermanentFailure(t) -> {
                      store.markFailed(running.id, friendlyPermanentMessage(t))
                      sessionFailedCount++
                    }
                    UnifiedDownloadExecutor.isValidationFailure(t) -> {
                      val count = store.incrementChecksumFailure(running.id)
                      if (count >= UnifiedDownloadExecutor.MAX_CHECKSUM_RETRIES) {
                        store.markFailed(
                          running.id,
                          "تعذر التحقق من سلامة الملف بعد ${UnifiedDownloadExecutor.MAX_CHECKSUM_RETRIES} محاولات",
                        )
                        sessionFailedCount++
                      } else {
                        val (nextMax, degraded, delayMs) = adaptive.recordTransientFailure()
                        store.setAdaptiveState(nextMax, degraded)
                        backoffUntilMs = System.currentTimeMillis() + delayMs
                        store.markWaitingForNetwork(running.id, "إعادة التحميل للتحقق من سلامة الملف")
                      }
                    }
                    else -> {
                      val (nextMax, degraded, delayMs) = adaptive.recordTransientFailure()
                      store.setAdaptiveState(nextMax, degraded)
                      backoffUntilMs = System.currentTimeMillis() + delayMs
                      store.markWaitingForNetwork(running.id, friendlyTransientMessage(t))
                    }
                  }
                }
              }
              inFlight[running.id] = job
            }
          }

          if (inFlight.isEmpty()) {
            // Check if transient waiting items remain while device IS online -> retry after backoff
            val currentNet = DownloadPreferences.inspectNetwork(applicationContext)
            if (store.hasRunnableOrNetworkWaitingWork() && currentNet.isOnline) {
              if (store.promoteWaitingForNetworkToQueued()) {
                delay(1_000L)
                continue
              }
            }
            break
          }

          // Wait until at least one in-flight job completes before refilling slots
          select<Unit> {
            inFlight.entries.forEach { (itemId, deferred) ->
              deferred.onAwait {
                inFlight.remove(itemId)
              }
            }
          }

          // Clean up any other already-completed jobs in map
          val doneIds = inFlight.filterValues { it.isCompleted }.keys.toList()
          doneIds.forEach { inFlight.remove(it) }
        }
      } catch (_: CancellationException) {
        shouldRetry = isStopped && store.hasUnfinishedWork()
      } finally {
        notifyTicker.cancel()
        store.flushProgressToDisk()
      }
    }

    if (isStopped && store.hasUnfinishedWork()) {
      shouldRetry = true
    }

    return when {
      enteredOfflineWait || shouldRetry -> {
        DownloadNotificationHelper.notifyUnifiedQueueProgress(
          context = applicationContext,
          summary = store.summaryState.value,
          waitingForNetwork = true,
        )
        DownloadWatchdogWorker.schedule(applicationContext)
        Result.retry()
      }
      store.hasWifiOnlyWaitingWork() -> {
        scheduleIfPending(applicationContext)
        DownloadNotificationHelper.notifyUnifiedQueueProgress(
          context = applicationContext,
          summary = store.summaryState.value,
          waitingForWifi = true,
        )
        Result.success()
      }
      else -> {
        if (!store.hasUnfinishedWork()) {
          DownloadWatchdogWorker.cancel(applicationContext)
        }
        if (sessionCompletedCount > 0 || sessionFailedCount > 0) {
          DownloadNotificationHelper.showUnifiedQueueSummaryCompletion(
            context = applicationContext,
            completedCount = sessionCompletedCount,
            failedCount = sessionFailedCount,
          )
        } else if (store.summaryState.value.pausedCount == 0) {
          DownloadNotificationHelper.cancelUnifiedQueueNotification(applicationContext)
        }
        Result.success()
      }
    }
  }

  private fun friendlyPermanentMessage(t: Throwable): String {
    return when (t) {
      is PermanentHttpException -> t.message ?: "الملف غير متوفر على الخادم (${t.statusCode})"
      is SegmentedHttpStatusException -> t.message ?: "الملف غير متوفر على الخادم (${t.statusCode})"
      is InsufficientStorageSpaceException,
      is LowStorageException -> t.message ?: "لا توجد مساحة تخزين كافية"
      else -> t.message?.takeIf { it.isNotBlank() } ?: "تعذّر إكمال التحميل"
    }
  }

  private fun friendlyTransientMessage(t: Throwable): String {
    val msg = t.message.orEmpty()
    return when {
      msg.contains("429") -> "الخادم مزدحم مؤقتاً — سيستأنف التحميل تلقائياً"
      msg.contains("HTTP 5") -> "عطل مؤقت في الخادم — سيستأنف التحميل تلقائياً"
      else -> "في انتظار الاتصال — سيستأنف التحميل تلقائياً"
    }
  }
}
