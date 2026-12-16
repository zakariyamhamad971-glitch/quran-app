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
import com.example.data.prayer.AdhanBackgroundRepository
import com.example.data.prayer.AdhanSoundRepository
import com.example.data.prefs.ReaderPreferences
import kotlinx.coroutines.CancellationException
import java.io.File
import java.util.concurrent.TimeUnit

class AdhanAssetDownloadWorker(
  appContext: Context,
  workerParams: WorkerParameters,
) : CoroutineWorker(appContext, workerParams) {

  companion object {
    const val UNIQUE_WORK_NAME = "qabasat_adhan_asset_downloads"

    fun enqueue(context: Context, replaceIfIdle: Boolean = false) {
      val appCtx = context.applicationContext
      val constraints = Constraints.Builder()
        .setRequiredNetworkType(NetworkType.CONNECTED)
        .build()
      val request = OneTimeWorkRequestBuilder<AdhanAssetDownloadWorker>()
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

    fun cleanupPartFiles(context: Context, task: AdhanAssetTask) {
      val appCtx = context.applicationContext
      when (task.kind) {
        AdhanAssetKind.ADHAN_AUDIO -> {
          val repo = AdhanSoundRepository(appCtx)
          val mainFile = repo.getLocalMuezzinAudioFile(task.id)
          File(mainFile.parentFile, "${mainFile.name}.part").delete()
          task.parseFajrRecording()?.let { fajrRec ->
            val fajrFile = repo.getLocalMuezzinAudioFile(fajrRec.id)
            File(fajrFile.parentFile, "${fajrFile.name}.part").delete()
          }
        }
        AdhanAssetKind.ADHAN_BACKGROUND -> {
          val opt = task.parseBackgroundOption()
          if (opt != null) {
            File(appCtx.filesDir, "adhan_bg/online_${opt.id}.jpg.part").delete()
          }
        }
      }
    }
  }

  override suspend fun doWork(): Result {
    val store = AdhanAssetDownloadStore.getInstance(applicationContext)
    val soundRepo = AdhanSoundRepository(applicationContext)
    val bgRepo = AdhanBackgroundRepository(applicationContext)
    val prefs = ReaderPreferences(applicationContext)
    var shouldRetry = false

    try {
      while (!isStopped) {
        val task = store.nextRunnableTask() ?: break

        runCatching {
          setForeground(
            DownloadNotificationHelper.createAdhanAssetForegroundInfo(
              context = applicationContext,
              itemId = task.id,
              title = task.displayName,
              progressPercent = task.progressPercent,
              downloadedBytes = task.downloadedBytes,
              totalBytes = task.totalBytes,
              waitingForNetwork = false,
            ),
          )
        }

        store.markRunning(task.id)
        var lastNotifyMs = 0L

        try {
          when (task.kind) {
            AdhanAssetKind.ADHAN_AUDIO -> {
              val recording = task.parseRecording() ?: error("بيانات صوت الأذان غير صالحة")
              val mainRes = soundRepo.downloadRecording(
                recording = recording,
                isStillRunnable = { !isStopped && store.isRunnable(task.id) },
                onProgress = { written, total ->
                  store.updateProgress(task.id, written, total)
                  val now = System.currentTimeMillis()
                  val pct = if (total > 0L) ((written * 100L) / total).toInt().coerceIn(0, 100) else 0
                  if (now - lastNotifyMs >= 300L || (total > 0L && written >= total)) {
                    lastNotifyMs = now
                    DownloadNotificationHelper.notifyAdhanAssetUpdate(
                      context = applicationContext,
                      itemId = task.id,
                      title = task.displayName,
                      progressPercent = pct,
                      downloadedBytes = written,
                      totalBytes = total,
                      waitingForNetwork = false,
                    )
                  }
                },
              )
              val mainFile = mainRes.getOrThrow()

              val fajrRec = task.parseFajrRecording()
              if (fajrRec != null && !soundRepo.isMuezzinDownloaded(fajrRec.id)) {
                soundRepo.downloadRecording(
                  recording = fajrRec,
                  isStillRunnable = { !isStopped && store.isRunnable(task.id) },
                ).getOrNull()
              }

              if (!store.isRunnable(task.id)) continue
              store.markCompleted(task.id, mainFile.absolutePath)
              DownloadNotificationHelper.showAdhanAssetCompleted(applicationContext, task.displayName)
            }

            AdhanAssetKind.ADHAN_BACKGROUND -> {
              val option = task.parseBackgroundOption() ?: error("بيانات الخلفية غير صالحة")
              val bgRes = bgRepo.downloadOnlineBackground(
                option = option,
                isStillRunnable = { !isStopped && store.isRunnable(task.id) },
                onProgress = { written, total ->
                  store.updateProgress(task.id, written, total)
                  val now = System.currentTimeMillis()
                  val pct = if (total > 0L) ((written * 100L) / total).toInt().coerceIn(0, 100) else 0
                  if (now - lastNotifyMs >= 300L || (total > 0L && written >= total)) {
                    lastNotifyMs = now
                    DownloadNotificationHelper.notifyAdhanAssetUpdate(
                      context = applicationContext,
                      itemId = task.id,
                      title = task.displayName,
                      progressPercent = pct,
                      downloadedBytes = written,
                      totalBytes = total,
                      waitingForNetwork = false,
                    )
                  }
                },
              )
              val (localPath, label) = bgRes.getOrThrow()
              if (!store.isRunnable(task.id)) continue
              if (task.autoApply) {
                runCatching { prefs.setAdhanBackground(localPath, label) }
              }
              store.markCompleted(task.id, localPath)
              DownloadNotificationHelper.showAdhanAssetCompleted(applicationContext, label)
            }
          }
        } catch (_: CancellationException) {
          if (isStopped && store.isRunnable(task.id)) {
            shouldRetry = true
          }
          break
        } catch (t: Throwable) {
          if (!store.isRunnable(task.id)) continue
          if (TafsirDownloadWorker.isTransientNetworkFailure(t)) {
            store.markWaitingForNetwork(task.id)
            val latest = store.getTask(task.id) ?: task
            DownloadNotificationHelper.notifyAdhanAssetUpdate(
              context = applicationContext,
              itemId = task.id,
              title = latest.displayName,
              progressPercent = latest.progressPercent,
              downloadedBytes = latest.downloadedBytes,
              totalBytes = latest.totalBytes,
              waitingForNetwork = true,
            )
            shouldRetry = true
            break
          } else {
            val friendly = t.message?.takeIf { it.isNotBlank() } ?: "تعذّر تنزيل الملف"
            store.markFailed(task.id, friendly)
            DownloadNotificationHelper.showAdhanAssetFailed(
              context = applicationContext,
              itemId = task.id,
              title = task.displayName,
              errorMessage = friendly,
            )
          }
        }
      }
    } finally {
      if (!shouldRetry && !store.hasRunnableTasks()) {
        DownloadNotificationHelper.cancelAdhanAssetNotification(applicationContext)
      }
    }

    return if (shouldRetry || (isStopped && store.hasRunnableTasks())) {
      Result.retry()
    } else {
      Result.success()
    }
  }
}
