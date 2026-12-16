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
import com.example.data.prefs.ReaderPreferences
import com.example.data.quran.TafsirRegistryRepository
import com.example.data.storage.InsufficientStorageSpaceException
import com.example.data.storage.SegmentedHttpStatusException
import com.example.data.storage.StorageLocationManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import java.io.InterruptedIOException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLException

/**
 * WorkManager foreground worker (`foregroundServiceType="dataSync"`) that persistently downloads
 * Tafsir & Translations across backgrounding, Activity closure, swiping from recents, screen off,
 * network drops, and device restarts.
 */
class TafsirDownloadWorker(
  appContext: Context,
  workerParams: WorkerParameters,
) : CoroutineWorker(appContext, workerParams) {

  companion object {
    const val UNIQUE_WORK_NAME = "qabasat_tafsir_downloads"

    fun enqueue(context: Context, replaceIfIdle: Boolean = false) {
      val appCtx = context.applicationContext
      val constraints = Constraints.Builder()
        .setRequiredNetworkType(NetworkType.CONNECTED)
        .build()
      val request = OneTimeWorkRequestBuilder<TafsirDownloadWorker>()
        .setConstraints(constraints)
        .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15L, TimeUnit.SECONDS)
        .build()
      val policy = if (replaceIfIdle) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP
      runCatching {
        WorkManager.getInstance(appCtx).enqueueUniqueWork(
          UNIQUE_WORK_NAME,
          policy,
          request,
        )
      }
    }

    internal fun isTransientNetworkFailure(t: Throwable): Boolean {
      var cur: Throwable? = t
      while (cur != null) {
        when (cur) {
          is UnknownHostException,
          is ConnectException,
          is NoRouteToHostException,
          is SocketTimeoutException,
          is SocketException,
          is InterruptedIOException,
          is SSLException -> return true
          is SegmentedHttpStatusException -> if (cur.statusCode >= 500 || cur.statusCode == 429) return true
        }
        val msg = cur.message.orEmpty()
        if (msg.contains("HTTP 5") || msg.contains("HTTP 429")) return true
        cur = cur.cause
      }
      return false
    }
  }

  override suspend fun doWork(): Result {
    val store = TafsirDownloadQueueStore.getInstance(applicationContext)
    val workerScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val storageManager = StorageLocationManager.getInstance(applicationContext)
    val repo = TafsirRegistryRepository(
      context = applicationContext,
      scope = workerScope,
      storageManager = storageManager,
    )
    val prefs = ReaderPreferences(applicationContext)
    var shouldRetry = false

    try {
      while (!isStopped) {
        val task = store.nextRunnableTask() ?: break
        val edition = task.edition

        runCatching {
          setForeground(
            DownloadNotificationHelper.createTafsirForegroundInfo(
              context = applicationContext,
              editionId = edition.id,
              title = edition.nameAr,
              completedSurahs = task.completedSurahs,
              totalSurahs = 114,
              downloadedBytes = task.downloadedBytes,
              waitingForNetwork = false,
            ),
          )
        }

        store.markRunning(
          editionId = edition.id,
          completedSurahs = task.completedSurahs,
          downloadedBytes = task.downloadedBytes,
        )

        var lastProgressCompleted = task.completedSurahs
        var lastProgressBytes = task.downloadedBytes
        var lastNotifyMs = 0L

        try {
          repo.executePersistedDownloadTask(
            task = task,
            isStillRunnable = { !isStopped && store.isRunnable(edition.id) },
            onProgress = { completedSurahs, downloadedBytes, updatedSurahs ->
              lastProgressCompleted = completedSurahs
              lastProgressBytes = downloadedBytes
              store.updateProgress(
                editionId = edition.id,
                completedSurahs = completedSurahs,
                downloadedBytes = downloadedBytes,
                updatedSurahs = updatedSurahs,
              )
              val now = System.currentTimeMillis()
              if (now - lastNotifyMs >= 300L || completedSurahs >= 114) {
                lastNotifyMs = now
                DownloadNotificationHelper.notifyTafsirUpdate(
                  context = applicationContext,
                  editionId = edition.id,
                  title = edition.nameAr,
                  completedSurahs = completedSurahs,
                  totalSurahs = 114,
                  downloadedBytes = downloadedBytes,
                  waitingForNetwork = false,
                )
              }
            },
          )

          if (!store.isRunnable(edition.id)) {
            // Paused or canceled right as surah finished
            continue
          }

          runCatching { prefs.setTafsirEditionChecked(edition.id, true) }
          store.markCompleted(edition.id)
          DownloadNotificationHelper.showTafsirCompleted(applicationContext, edition.nameAr)
        } catch (cancel: CancellationException) {
          // Worker stopped by OS or user pause/cancel; state in store already reflects pause/cancel or runnable
          if (isStopped && store.isRunnable(edition.id)) {
            shouldRetry = true
          }
          break
        } catch (t: Throwable) {
          if (!store.isRunnable(edition.id)) {
            continue
          }
          if (isTransientNetworkFailure(t)) {
            store.markWaitingForNetwork(
              editionId = edition.id,
              completedSurahs = lastProgressCompleted,
              downloadedBytes = lastProgressBytes,
            )
            DownloadNotificationHelper.notifyTafsirUpdate(
              context = applicationContext,
              editionId = edition.id,
              title = edition.nameAr,
              completedSurahs = lastProgressCompleted,
              totalSurahs = 114,
              downloadedBytes = lastProgressBytes,
              waitingForNetwork = true,
            )
            shouldRetry = true
            break
          } else {
            val friendly = when (t) {
              is InsufficientStorageSpaceException -> t.message ?: "المساحة غير كافية على وحدة التخزين"
              else -> t.message ?: "تعذر إكمال التحميل، يمكنك الاستكمال لاحقاً"
            }
            store.markFailed(
              editionId = edition.id,
              completedSurahs = lastProgressCompleted,
              downloadedBytes = lastProgressBytes,
              errorMessage = friendly,
            )
            DownloadNotificationHelper.showTafsirFailed(
              context = applicationContext,
              editionId = edition.id,
              title = edition.nameAr,
              errorMessage = friendly,
            )
          }
        }
      }
    } finally {
      if (!shouldRetry && !store.hasRunnableTasks()) {
        DownloadNotificationHelper.cancelTafsirNotification(applicationContext)
      }
      workerScope.cancel()
    }

    return if (shouldRetry || (isStopped && store.hasRunnableTasks())) {
      Result.retry()
    } else {
      Result.success()
    }
  }
}
