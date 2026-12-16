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
import com.example.data.pdf.PdfMushafRepository
import com.example.data.prefs.ReaderPreferences
import com.example.data.quran.MushafDownloadManager
import com.example.data.quran.MushafRegistry
import com.example.data.quran.PageFontManager
import com.example.data.quran.QuranRepository
import com.example.data.storage.InsufficientStorageSpaceException
import com.example.data.storage.StorageLocationManager
import com.example.widget.PrayerWidgetUpdater
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import java.io.File
import java.util.concurrent.TimeUnit

class MushafContentDownloadWorker(
  appContext: Context,
  workerParams: WorkerParameters,
) : CoroutineWorker(appContext, workerParams) {

  companion object {
    const val UNIQUE_WORK_NAME = "qabasat_mushaf_downloads"

    fun enqueue(context: Context, replaceIfIdle: Boolean = false) {
      val appCtx = context.applicationContext
      val constraints = Constraints.Builder()
        .setRequiredNetworkType(NetworkType.CONNECTED)
        .build()
      val request = OneTimeWorkRequestBuilder<MushafContentDownloadWorker>()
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

    fun cleanupTempForCanceledId(context: Context, mushafId: String) {
      val appCtx = context.applicationContext
      val filesDir = appCtx.filesDir
      val cacheDir = appCtx.cacheDir
      File(filesDir, "pdf_mushafs/$mushafId.pdf.part").delete()
      File(cacheDir, "pdf_mushafs/$mushafId.pdf.part").delete()
      val stagingDir = StorageLocationManager.getInstance(appCtx).stagingFileFor(
        com.example.data.storage.StorageCategory.PDF_MUSHAFS,
        "$mushafId.pdf",
      )
      stagingDir.delete()
      File(stagingDir.parentFile, "${stagingDir.name}.part").delete()
      File(stagingDir.parentFile, "${stagingDir.name}.segs").deleteRecursively()
    }
  }

  override suspend fun doWork(): Result {
    val store = MushafContentDownloadStore.getInstance(applicationContext)
    val workerScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val storageManager = StorageLocationManager.getInstance(applicationContext)
    val prefs = ReaderPreferences(applicationContext)
    var shouldRetry = false

    try {
      while (!isStopped) {
        val task = store.nextRunnableTask() ?: break

        runCatching {
          setForeground(
            DownloadNotificationHelper.createMushafForegroundInfo(
              context = applicationContext,
              mushafId = task.id,
              title = task.displayName,
              progressPercent = task.progressPercent,
              detailText = "جاري تنزيل المصحف (${task.progressPercent}%)",
              waitingForNetwork = false,
            ),
          )
        }

        store.markRunning(task.id)
        var lastNotifyMs = 0L

        try {
          when (task.kind) {
            MushafQueueKind.EXTENDED_MUSHAF -> {
              val entry = task.parseExtendedEntry()
                ?: error("بيانات المصحف غير صالحة")
              val pdfRepo = PdfMushafRepository(
                context = applicationContext,
                scope = workerScope,
                storageManager = storageManager,
              )
              pdfRepo.executeOfflineDownloadSync(
                entry = entry,
                targetOverride = task.target,
                isStillRunnable = { !isStopped && store.isRunnable(task.id) },
                onProgress = { pct, downloadedBytes, totalBytes ->
                  store.updateExtendedProgress(
                    id = task.id,
                    progressPercent = pct,
                    downloadedBytes = downloadedBytes,
                    totalBytes = totalBytes,
                  )
                  val now = System.currentTimeMillis()
                  if (now - lastNotifyMs >= 300L || pct >= 99) {
                    lastNotifyMs = now
                    DownloadNotificationHelper.notifyMushafUpdate(
                      context = applicationContext,
                      mushafId = task.id,
                      title = task.displayName,
                      progressPercent = pct,
                      detailText = "جاري تنزيل المصحف ($pct%)",
                      waitingForNetwork = false,
                    )
                  }
                },
              )
              if (!store.isRunnable(task.id)) continue
              store.markCompleted(task.id)
              PrayerWidgetUpdater.requestRefresh(applicationContext)
              DownloadNotificationHelper.showMushafCompleted(applicationContext, task.displayName)
            }

            MushafQueueKind.TEXT_MUSHAF -> {
              val item = MushafRegistry.getById(task.id)
              val diskCache = VerifiedDiskCache(applicationContext)
              val fontManager = PageFontManager(diskCache)
              val quranRepo = QuranRepository(applicationContext, diskCache, fontManager)
              val dlManager = MushafDownloadManager(
                diskCache = diskCache,
                quranRepository = quranRepo,
                fontManager = fontManager,
                scope = workerScope,
                storageManager = storageManager,
                appContext = applicationContext,
              )
              dlManager.executeDownloadSync(
                item = item,
                isStillRunnable = { !isStopped && store.isRunnable(task.id) },
                onProgress = { completed, total ->
                  store.updateTextProgress(
                    id = task.id,
                    completedFiles = completed,
                    totalFiles = total,
                  )
                  val pct = if (total > 0) ((completed * 100) / total).coerceIn(0, 100) else 0
                  val now = System.currentTimeMillis()
                  if (now - lastNotifyMs >= 300L || completed >= total) {
                    lastNotifyMs = now
                    DownloadNotificationHelper.notifyMushafUpdate(
                      context = applicationContext,
                      mushafId = task.id,
                      title = task.displayName,
                      progressPercent = pct,
                      detailText = "$completed / $total ملف ($pct%)",
                      waitingForNetwork = false,
                    )
                  }
                },
              )
              if (!store.isRunnable(task.id)) continue
              runCatching { prefs.addDownloadedMushaf(item.id) }
              store.markCompleted(task.id)
              PrayerWidgetUpdater.requestRefresh(applicationContext)
              DownloadNotificationHelper.showMushafCompleted(applicationContext, task.displayName)
            }
          }
        } catch (cancel: CancellationException) {
          if (isStopped && store.isRunnable(task.id)) {
            shouldRetry = true
          }
          break
        } catch (t: Throwable) {
          if (!store.isRunnable(task.id)) continue
          if (TafsirDownloadWorker.isTransientNetworkFailure(t)) {
            store.markWaitingForNetwork(task.id)
            DownloadNotificationHelper.notifyMushafUpdate(
              context = applicationContext,
              mushafId = task.id,
              title = task.displayName,
              progressPercent = task.progressPercent,
              detailText = "بانتظار الإنترنت للاستئناف تلقائياً",
              waitingForNetwork = true,
            )
            shouldRetry = true
            break
          } else {
            val friendly = when (t) {
              is InsufficientStorageSpaceException -> t.message ?: "لا توجد مساحة كافية للتخزين"
              else -> t.message ?: "تعذر تنزيل المصحف، يمكنك الاستكمال لاحقاً"
            }
            store.markFailed(task.id, friendly)
            DownloadNotificationHelper.showMushafFailed(
              context = applicationContext,
              mushafId = task.id,
              title = task.displayName,
              errorMessage = friendly,
            )
          }
        }
      }
    } finally {
      if (!shouldRetry && !store.hasRunnableTasks()) {
        DownloadNotificationHelper.cancelMushafNotification(applicationContext)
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
