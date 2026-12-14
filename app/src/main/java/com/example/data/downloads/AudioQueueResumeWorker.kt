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
import com.example.data.audio.AudioDownloadManager
import com.example.data.audio.AudioDownloadService
import java.util.concurrent.TimeUnit

/**
 * Ensures queued audio reciter downloads automatically resume via WorkManager after app swipe,
 * process kill, network interruption, or device reboot.
 */
class AudioQueueResumeWorker(
  appContext: Context,
  workerParams: WorkerParameters,
) : CoroutineWorker(appContext, workerParams) {

  companion object {
    const val UNIQUE_WORK_NAME = "qabasat_audio_downloads"

    fun enqueue(context: Context) {
      val appCtx = context.applicationContext
      val constraints = Constraints.Builder()
        .setRequiredNetworkType(NetworkType.CONNECTED)
        .build()
      val request = OneTimeWorkRequestBuilder<AudioQueueResumeWorker>()
        .setConstraints(constraints)
        .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15L, TimeUnit.SECONDS)
        .build()
      runCatching {
        WorkManager.getInstance(appCtx).enqueueUniqueWork(
          UNIQUE_WORK_NAME,
          ExistingWorkPolicy.KEEP,
          request,
        )
      }
    }
  }

  override suspend fun doWork(): Result {
    val manager = AudioDownloadManager.getInstance(applicationContext)
    if (!AudioDownloadManager.hasPersistedRunnableQueue(applicationContext) &&
      manager.batchSummary.value.let { it.activeCount == 0 && it.queuedCount == 0 }
    ) {
      return Result.success()
    }

    runCatching {
      val notification = AudioDownloadService.buildForegroundNotification(
        context = applicationContext,
        summary = manager.batchSummary.value,
      )
      setForeground(
        DownloadNotificationHelper.wrapForegroundInfo(
          notificationId = AudioDownloadService.NOTIFICATION_ID_PUBLIC,
          notification = notification,
        ),
      )
    }

    val finishedCleanly = manager.awaitQueueDrain(isStoppedCheck = { isStopped })
    return if (finishedCleanly) {
      Result.success()
    } else {
      Result.retry()
    }
  }
}
