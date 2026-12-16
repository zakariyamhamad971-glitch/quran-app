package com.example.update

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.SystemClock
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.data.downloads.DownloadNotificationHelper
import com.example.data.downloads.TafsirDownloadWorker
import com.example.data.quran.QuranApiClient
import kotlinx.coroutines.CancellationException
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit

class AppUpdateDownloadWorker(
  appContext: Context,
  workerParams: WorkerParameters,
) : CoroutineWorker(appContext, workerParams) {

  companion object {
    const val UNIQUE_WORK_NAME = "qabasat_app_update_download"
    private const val PREFS_NAME = "qabasat_update_prefs"
    private const val KEY_PENDING_APK_PATH = "pending_apk_path"
    private const val KEY_PENDING_BUILD = "pending_apk_build"
    private const val KEY_AWAITING_PERMISSION = "awaiting_install_permission"

    fun enqueue(context: Context, replaceIfIdle: Boolean = false) {
      val appCtx = context.applicationContext
      val constraints = Constraints.Builder()
        .setRequiredNetworkType(NetworkType.CONNECTED)
        .build()
      val request = OneTimeWorkRequestBuilder<AppUpdateDownloadWorker>()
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

    fun cleanupPartFiles(context: Context) {
      val updatesDir = File(context.applicationContext.filesDir, "updates")
      updatesDir.listFiles()?.forEach { f ->
        if (f.name.endsWith(".part")) {
          runCatching { f.delete() }
        }
      }
    }

    internal fun parseContentRangeTotal(contentRange: String?): Long {
      if (contentRange.isNullOrBlank()) return -1L
      val totalPart = contentRange.substringAfter('/', "").trim()
      return if (totalPart == "*") -1L else totalPart.toLongOrNull() ?: -1L
    }

    internal fun defaultApkValidator(context: Context, apkFile: File): Boolean {
      if (!apkFile.exists() || !apkFile.isFile || apkFile.length() < 1024L) return false
      if (!AppUpdateManager.hasZipMagicHeader(apkFile)) return false
      return try {
        val pm = context.packageManager
        val pkgInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
          pm.getPackageArchiveInfo(apkFile.absolutePath, PackageManager.PackageInfoFlags.of(0L))
        } else {
          @Suppress("DEPRECATION")
          pm.getPackageArchiveInfo(apkFile.absolutePath, 0)
        }
        pkgInfo != null && pkgInfo.packageName == context.packageName
      } catch (_: Exception) {
        false
      }
    }

    internal fun executeDownloadSync(
      updatesDir: File,
      task: PersistedAppUpdateTask,
      isStillRunnable: () -> Boolean,
      onProgress: (downloadedBytes: Long, totalBytes: Long, progressPercent: Int) -> Unit,
      httpClient: OkHttpClient = QuranApiClient.okHttpClient,
      apkValidator: (File) -> Boolean,
    ): File {
      if (!updatesDir.exists()) updatesDir.mkdirs()

      val targetFile = File(updatesDir, task.targetFileName)
      val tempFile = File(updatesDir, "${task.targetFileName}.part")

      // Clean unrelated stale update files while preserving active target/temp
      updatesDir.listFiles()?.forEach { old ->
        if (old.name != targetFile.name && old.name != tempFile.name) {
          runCatching { old.delete() }
        }
      }

      if (targetFile.exists() && apkValidator(targetFile)) {
        val len = targetFile.length()
        onProgress(len, len, 100)
        return targetFile
      }
      if (targetFile.exists()) runCatching { targetFile.delete() }

      downloadWithRangeResume(
        apkUrl = task.apkUrl,
        tempFile = tempFile,
        isStillRunnable = isStillRunnable,
        onProgress = onProgress,
        httpClient = httpClient,
        allowRetryOn416 = true,
      )

      if (!isStillRunnable()) {
        throw CancellationException("App update download paused or stopped")
      }

      if (!tempFile.exists() || tempFile.length() < 1024L) {
        runCatching { tempFile.delete() }
        throw IllegalStateException("اكتمل تنزيل التحديث بشكل غير مكتمل، يرجى المحاولة مرة أخرى")
      }

      if (!tempFile.renameTo(targetFile) || !apkValidator(targetFile)) {
        runCatching { tempFile.delete() }
        runCatching { targetFile.delete() }
        throw IllegalStateException("ملف التحديث تالف أو غير صالح للتثبيت")
      }

      val finalLen = targetFile.length()
      onProgress(finalLen, finalLen, 100)
      return targetFile
    }

    private fun downloadWithRangeResume(
      apkUrl: String,
      tempFile: File,
      isStillRunnable: () -> Boolean,
      onProgress: (downloadedBytes: Long, totalBytes: Long, progressPercent: Int) -> Unit,
      httpClient: OkHttpClient,
      allowRetryOn416: Boolean,
    ) {
      if (!isStillRunnable()) throw CancellationException("App update download paused or stopped")

      val existingBytes = if (tempFile.exists()) tempFile.length() else 0L
      val shouldResume = existingBytes > 0L

      val reqBuilder = Request.Builder()
        .url(apkUrl)
        .header("Accept", "application/octet-stream")
        .header("User-Agent", "Qabasat-Android")
      if (shouldResume) {
        reqBuilder.header("Range", "bytes=$existingBytes-")
      }

      httpClient.newCall(reqBuilder.build()).execute().use { response ->
        if (response.code == 416 && shouldResume && allowRetryOn416) {
          runCatching { tempFile.delete() }
          downloadWithRangeResume(
            apkUrl = apkUrl,
            tempFile = tempFile,
            isStillRunnable = isStillRunnable,
            onProgress = onProgress,
            httpClient = httpClient,
            allowRetryOn416 = false,
          )
          return
        }
        if (!response.isSuccessful && response.code != 206) {
          throw IllegalStateException("HTTP ${response.code}")
        }

        val body = response.body ?: throw IllegalStateException("Empty APK body")
        val isAppend = response.code == 206 && shouldResume
        val baseOffset = if (isAppend) existingBytes else 0L
        val bodyLen = body.contentLength()
        val expectedTotalBytes = when {
          isAppend -> {
            val rangeTotal = parseContentRangeTotal(response.header("Content-Range"))
            when {
              rangeTotal > 0L -> rangeTotal
              bodyLen > 0L -> baseOffset + bodyLen
              else -> -1L
            }
          }
          bodyLen > 0L -> bodyLen
          else -> -1L
        }

        var downloaded = baseOffset
        var lastEmitMs = 0L
        var lastPercent = -1
        val initialPct = if (expectedTotalBytes > 0L) {
          ((downloaded * 100L) / expectedTotalBytes).toInt().coerceIn(0, 99)
        } else {
          0
        }
        onProgress(downloaded, expectedTotalBytes, initialPct)

        body.byteStream().use { input ->
          FileOutputStream(tempFile, isAppend).use { output ->
            val buffer = ByteArray(16 * 1024)
            while (true) {
              if (!isStillRunnable()) {
                output.flush()
                throw CancellationException("App update download paused or stopped")
              }
              val read = input.read(buffer)
              if (read == -1) break
              output.write(buffer, 0, read)
              downloaded += read

              val now = SystemClock.elapsedRealtime()
              val pct = if (expectedTotalBytes > 0L) {
                ((downloaded * 100L) / expectedTotalBytes).toInt().coerceIn(0, 99)
              } else {
                -1
              }
              if ((pct >= 0 && pct != lastPercent && now - lastEmitMs >= 80L) ||
                now - lastEmitMs >= 200L
              ) {
                lastEmitMs = now
                if (pct >= 0) lastPercent = pct
                onProgress(downloaded, expectedTotalBytes, pct)
              }
            }
            output.flush()
          }
        }

        if (expectedTotalBytes > 0L && downloaded < expectedTotalBytes) {
          throw java.io.IOException("Incomplete APK download: $downloaded / $expectedTotalBytes")
        }
      }
    }
  }

  override suspend fun doWork(): Result {
    val store = AppUpdateDownloadStore.getInstance(applicationContext)
    val task = store.currentTask() ?: return Result.success()
    if (!task.isRunnable) return Result.success()

    runCatching {
      setForeground(
        DownloadNotificationHelper.createAppUpdateForegroundInfo(
          context = applicationContext,
          title = "تحديث قبسات (${task.fileName})",
          progressPercent = task.progressPercent,
          downloadedBytes = task.downloadedBytes,
          totalBytes = task.totalBytes,
          waitingForNetwork = false,
        ),
      )
    }

    store.markRunning()
    var lastNotifyMs = 0L
    var shouldRetry = false

    try {
      val updatesDir = File(applicationContext.filesDir, "updates")
      val apkFile = executeDownloadSync(
        updatesDir = updatesDir,
        task = task,
        isStillRunnable = { !isStopped && store.isRunnable(task.remoteBuildNumber) },
        onProgress = { downloadedBytes, totalBytes, pct ->
          store.updateProgress(
            downloadedBytes = downloadedBytes,
            totalBytes = totalBytes,
            progressPercent = pct,
          )
          val now = System.currentTimeMillis()
          if (now - lastNotifyMs >= 300L || pct >= 99) {
            lastNotifyMs = now
            DownloadNotificationHelper.notifyAppUpdateProgress(
              context = applicationContext,
              title = "تحديث قبسات (${task.fileName})",
              progressPercent = pct,
              downloadedBytes = downloadedBytes,
              totalBytes = totalBytes,
              waitingForNetwork = false,
            )
          }
        },
        apkValidator = { file -> defaultApkValidator(applicationContext, file) },
      )

      if (!store.isRunnable(task.remoteBuildNumber)) {
        return Result.success()
      }

      applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        .edit()
        .putString(KEY_PENDING_APK_PATH, apkFile.absolutePath)
        .putInt(KEY_PENDING_BUILD, task.remoteBuildNumber)
        .putBoolean(KEY_AWAITING_PERMISSION, false)
        .apply()

      store.markCompleted(apkFile.absolutePath, apkFile.length())
      DownloadNotificationHelper.showAppUpdateCompleted(
        context = applicationContext,
        title = "تحديث قبسات جاهز للتثبيت",
        apkPath = apkFile.absolutePath,
      )
    } catch (_: CancellationException) {
      if (isStopped && store.isRunnable(task.remoteBuildNumber)) {
        shouldRetry = true
      }
    } catch (t: Throwable) {
      if (!store.isRunnable(task.remoteBuildNumber)) {
        return Result.success()
      }
      if (TafsirDownloadWorker.isTransientNetworkFailure(t)) {
        store.markWaitingForNetwork()
        val latest = store.currentTask() ?: task
        DownloadNotificationHelper.notifyAppUpdateProgress(
          context = applicationContext,
          title = "تحديث قبسات (${latest.fileName})",
          progressPercent = latest.progressPercent,
          downloadedBytes = latest.downloadedBytes,
          totalBytes = latest.totalBytes,
          waitingForNetwork = true,
        )
        shouldRetry = true
      } else {
        val friendly = t.message?.takeIf { it.isNotBlank() } ?: "فشل تحميل التحديث"
        store.markFailed(friendly)
        DownloadNotificationHelper.showAppUpdateFailed(
          context = applicationContext,
          title = "تحديث قبسات",
          errorMessage = friendly,
        )
      }
    } finally {
      if (!shouldRetry && !store.hasRunnableTask()) {
        DownloadNotificationHelper.cancelAppUpdateNotification(applicationContext)
      }
    }

    return if (shouldRetry || (isStopped && store.hasRunnableTask())) {
      Result.retry()
    } else {
      Result.success()
    }
  }
}
