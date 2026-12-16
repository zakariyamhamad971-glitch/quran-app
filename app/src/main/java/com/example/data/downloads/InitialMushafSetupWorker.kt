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
import com.example.data.integrity.VerifiedDiskCache
import com.example.data.prefs.ReaderPreferences
import com.example.data.quran.MushafOfflineSetupManager
import com.example.data.quran.PageFontManager
import com.example.data.quran.QuranRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import java.util.concurrent.TimeUnit

class InitialMushafSetupWorker(
  appContext: Context,
  workerParams: WorkerParameters,
) : CoroutineWorker(appContext, workerParams) {

  companion object {
    const val UNIQUE_WORK_NAME = "qabasat_initial_setup_download"

    fun enqueue(context: Context, replaceIfIdle: Boolean = false) {
      val appCtx = context.applicationContext
      val constraints = Constraints.Builder()
        .setRequiredNetworkType(NetworkType.CONNECTED)
        .build()
      val request = OneTimeWorkRequestBuilder<InitialMushafSetupWorker>()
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
  }

  override suspend fun doWork(): Result {
    val store = InitialMushafSetupStore.getInstance(applicationContext)
    val task = store.currentTask() ?: return Result.success()
    if (!task.isRunnable) return Result.success()

    val workerScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val diskCache = VerifiedDiskCache(applicationContext)
    val fontManager = PageFontManager(diskCache)
    val quranRepo = QuranRepository(applicationContext, diskCache, fontManager)
    val prefs = ReaderPreferences(applicationContext)
    val manager = MushafOfflineSetupManager(
      diskCache = diskCache,
      quranRepository = quranRepo,
      fontManager = fontManager,
      scope = workerScope,
      includeTajweedFallbackOverride = task.includeTajweedFallback,
    )

    runCatching {
      setForeground(
        DownloadNotificationHelper.createSetupForegroundInfo(
          context = applicationContext,
          progressPercent = task.overallPercent,
          detailText = "جاري تجهيز المصحف (${task.overallPercent}%)",
          waitingForNetwork = false,
        ),
      )
    }

    var shouldRetry = false
    var lastNotifyMs = 0L

    try {
      manager.executeSetupSync(
        isStillRunnable = { !isStopped && store.isRunnable() },
        onProgress = { isScanning, madinah, tajweed ->
          store.updateProgress(
            isScanningCache = isScanning,
            madinahCompleted = madinah.completedFiles,
            madinahTotal = madinah.totalFiles,
            tajweedCompleted = tajweed.completedFiles,
            tajweedTotal = tajweed.totalFiles,
          )
          val total = (madinah.totalFiles + tajweed.totalFiles).coerceAtLeast(1)
          val done = (madinah.completedFiles + tajweed.completedFiles).coerceIn(0, total)
          val pct = ((done * 100L) / total).toInt().coerceIn(0, 100)
          val now = System.currentTimeMillis()
          if (now - lastNotifyMs >= 300L || done >= total) {
            lastNotifyMs = now
            DownloadNotificationHelper.notifySetupUpdate(
              context = applicationContext,
              progressPercent = pct,
              detailText = "$done / $total ملف ($pct%)",
              waitingForNetwork = false,
            )
          }
        },
      )

      if (!store.isRunnable()) {
        return Result.success()
      }

      runCatching {
        prefs.addDownloadedMushaf("madinah_1421")
        prefs.addDownloadedMushaf("tajweed_v4")
      }
      store.markCompleted()
      DownloadNotificationHelper.showSetupCompleted(applicationContext)
    } catch (_: CancellationException) {
      if (isStopped && store.isRunnable()) {
        shouldRetry = true
      }
    } catch (t: Throwable) {
      if (!store.isRunnable()) {
        return Result.success()
      }
      if (TafsirDownloadWorker.isTransientNetworkFailure(t)) {
        store.markWaitingForNetwork()
        val latest = store.currentTask() ?: task
        DownloadNotificationHelper.notifySetupUpdate(
          context = applicationContext,
          progressPercent = latest.overallPercent,
          detailText = "في انتظار الاتصال • ${latest.overallPercent}%",
          waitingForNetwork = true,
        )
        shouldRetry = true
      } else {
        val friendly = manager.formatFriendlyError(t)
        store.markFailed(friendly)
        DownloadNotificationHelper.showSetupFailed(applicationContext, friendly)
      }
    } finally {
      if (!shouldRetry && !store.hasRunnableTask()) {
        DownloadNotificationHelper.cancelSetupNotification(applicationContext)
      }
      workerScope.cancel()
    }

    return if (shouldRetry || (isStopped && store.hasRunnableTask())) {
      Result.retry()
    } else {
      Result.success()
    }
  }
}
