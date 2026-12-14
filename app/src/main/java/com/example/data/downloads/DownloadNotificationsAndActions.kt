package com.example.data.downloads

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.ForegroundInfo
import androidx.work.WorkManager
import com.example.MainActivity
import com.example.StartupStabilityManager
import com.example.data.audio.AudioDownloadManager
import com.example.data.quran.TafsirRegistryRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

object DownloadNotificationHelper {
  const val CHANNEL_TAFSIR_DOWNLOADS = "qabasat_tafsir_downloads"
  const val CHANNEL_MUSHAF_DOWNLOADS = "qabasat_mushaf_downloads"

  const val TAFSIR_NOTIFICATION_ID = 8501
  const val TAFSIR_COMPLETE_NOTIFICATION_ID = 8502
  const val MUSHAF_NOTIFICATION_ID = 8511
  const val MUSHAF_COMPLETE_NOTIFICATION_ID = 8512

  private fun ensureChannel(
    context: Context,
    channelId: String,
    channelName: String,
    channelDescription: String,
  ): NotificationManager {
    val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      val ch = NotificationChannel(channelId, channelName, NotificationManager.IMPORTANCE_LOW).apply {
        description = channelDescription
        setShowBadge(false)
      }
      nm.createNotificationChannel(ch)
    }
    return nm
  }

  private fun mainContentIntent(context: Context): PendingIntent {
    val intent = Intent(context, MainActivity::class.java).apply {
      flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
    }
    return PendingIntent.getActivity(
      context,
      100,
      intent,
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
  }

  fun createTafsirForegroundInfo(
    context: Context,
    editionId: String,
    title: String,
    completedSurahs: Int,
    totalSurahs: Int,
    downloadedBytes: Long,
    waitingForNetwork: Boolean = false,
  ): ForegroundInfo {
    ensureChannel(
      context = context,
      channelId = CHANNEL_TAFSIR_DOWNLOADS,
      channelName = "تحميل التفاسير والترجمات",
      channelDescription = "إظهار تقدم تنزيل التفاسير والترجمات في الخلفية",
    )

    val pauseIntent = Intent(context, DownloadControlReceiver::class.java).apply {
      action = DownloadControlReceiver.ACTION_PAUSE_TAFSIR
      putExtra(DownloadControlReceiver.EXTRA_ITEM_ID, editionId)
    }
    val pausePi = PendingIntent.getBroadcast(
      context,
      201,
      pauseIntent,
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    val cancelIntent = Intent(context, DownloadControlReceiver::class.java).apply {
      action = DownloadControlReceiver.ACTION_CANCEL_TAFSIR
      putExtra(DownloadControlReceiver.EXTRA_ITEM_ID, editionId)
    }
    val cancelPi = PendingIntent.getBroadcast(
      context,
      202,
      cancelIntent,
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    val pct = if (totalSurahs > 0) ((completedSurahs * 100) / totalSurahs).coerceIn(0, 100) else 0
    val contentText = if (waitingForNetwork) {
      "بانتظار الإنترنت للاستئناف تلقائياً • $completedSurahs/$totalSurahs"
    } else {
      "$completedSurahs / $totalSurahs سورة ($pct%) • ${TafsirRegistryRepository.formatBytesAr(downloadedBytes)}"
    }

    val notification = NotificationCompat.Builder(context, CHANNEL_TAFSIR_DOWNLOADS)
      .setContentTitle(title)
      .setContentText(contentText)
      .setSmallIcon(android.R.drawable.stat_sys_download)
      .setContentIntent(mainContentIntent(context))
      .setOngoing(true)
      .setOnlyAlertOnce(true)
      .setProgress(totalSurahs.coerceAtLeast(1), completedSurahs.coerceIn(0, totalSurahs), waitingForNetwork)
      .addAction(
        android.R.drawable.ic_media_pause,
        "إيقاف مؤقت",
        pausePi,
      )
      .addAction(
        android.R.drawable.ic_menu_close_clear_cancel,
        "إلغاء",
        cancelPi,
      )
      .build()

    return wrapForegroundInfo(TAFSIR_NOTIFICATION_ID, notification)
  }

  fun notifyTafsirUpdate(
    context: Context,
    editionId: String,
    title: String,
    completedSurahs: Int,
    totalSurahs: Int,
    downloadedBytes: Long,
    waitingForNetwork: Boolean = false,
  ) {
    val nm = ensureChannel(
      context = context,
      channelId = CHANNEL_TAFSIR_DOWNLOADS,
      channelName = "تحميل التفاسير والترجمات",
      channelDescription = "إظهار تقدم تنزيل التفاسير والترجمات في الخلفية",
    )
    val info = createTafsirForegroundInfo(
      context = context,
      editionId = editionId,
      title = title,
      completedSurahs = completedSurahs,
      totalSurahs = totalSurahs,
      downloadedBytes = downloadedBytes,
      waitingForNetwork = waitingForNetwork,
    )
    runCatching { nm.notify(TAFSIR_NOTIFICATION_ID, info.notification) }
  }

  fun showTafsirCompleted(context: Context, title: String) {
    val nm = ensureChannel(
      context = context,
      channelId = CHANNEL_TAFSIR_DOWNLOADS,
      channelName = "تحميل التفاسير والترجمات",
      channelDescription = "إظهار تقدم تنزيل التفاسير والترجمات في الخلفية",
    )
    val notification = NotificationCompat.Builder(context, CHANNEL_TAFSIR_DOWNLOADS)
      .setContentTitle("اكتمل التحميل")
      .setContentText(title)
      .setSmallIcon(android.R.drawable.stat_sys_download_done)
      .setContentIntent(mainContentIntent(context))
      .setAutoCancel(true)
      .build()
    runCatching { nm.notify(TAFSIR_COMPLETE_NOTIFICATION_ID, notification) }
  }

  fun cancelTafsirNotification(context: Context) {
    val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    runCatching { nm.cancel(TAFSIR_NOTIFICATION_ID) }
  }

  fun createMushafForegroundInfo(
    context: Context,
    mushafId: String,
    title: String,
    progressPercent: Int,
    detailText: String,
    waitingForNetwork: Boolean = false,
  ): ForegroundInfo {
    ensureChannel(
      context = context,
      channelId = CHANNEL_MUSHAF_DOWNLOADS,
      channelName = "تحميل المصاحف",
      channelDescription = "إظهار تقدم تنزيل المصاحف في الخلفية",
    )

    val pauseIntent = Intent(context, DownloadControlReceiver::class.java).apply {
      action = DownloadControlReceiver.ACTION_PAUSE_MUSHAF
      putExtra(DownloadControlReceiver.EXTRA_ITEM_ID, mushafId)
    }
    val pausePi = PendingIntent.getBroadcast(
      context,
      211,
      pauseIntent,
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    val cancelIntent = Intent(context, DownloadControlReceiver::class.java).apply {
      action = DownloadControlReceiver.ACTION_CANCEL_MUSHAF
      putExtra(DownloadControlReceiver.EXTRA_ITEM_ID, mushafId)
    }
    val cancelPi = PendingIntent.getBroadcast(
      context,
      212,
      cancelIntent,
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    val notification = NotificationCompat.Builder(context, CHANNEL_MUSHAF_DOWNLOADS)
      .setContentTitle(title)
      .setContentText(if (waitingForNetwork) "بانتظار الإنترنت للاستئناف تلقائياً" else detailText)
      .setSmallIcon(android.R.drawable.stat_sys_download)
      .setContentIntent(mainContentIntent(context))
      .setOngoing(true)
      .setOnlyAlertOnce(true)
      .setProgress(100, progressPercent.coerceIn(0, 100), waitingForNetwork)
      .addAction(
        android.R.drawable.ic_media_pause,
        "إيقاف مؤقت",
        pausePi,
      )
      .addAction(
        android.R.drawable.ic_menu_close_clear_cancel,
        "إلغاء",
        cancelPi,
      )
      .build()

    return wrapForegroundInfo(MUSHAF_NOTIFICATION_ID, notification)
  }

  fun notifyMushafUpdate(
    context: Context,
    mushafId: String,
    title: String,
    progressPercent: Int,
    detailText: String,
    waitingForNetwork: Boolean = false,
  ) {
    val nm = ensureChannel(
      context = context,
      channelId = CHANNEL_MUSHAF_DOWNLOADS,
      channelName = "تحميل المصاحف",
      channelDescription = "إظهار تقدم تنزيل المصاحف في الخلفية",
    )
    val info = createMushafForegroundInfo(
      context = context,
      mushafId = mushafId,
      title = title,
      progressPercent = progressPercent,
      detailText = detailText,
      waitingForNetwork = waitingForNetwork,
    )
    runCatching { nm.notify(MUSHAF_NOTIFICATION_ID, info.notification) }
  }

  fun showMushafCompleted(context: Context, title: String) {
    val nm = ensureChannel(
      context = context,
      channelId = CHANNEL_MUSHAF_DOWNLOADS,
      channelName = "تحميل المصاحف",
      channelDescription = "إظهار تقدم تنزيل المصاحف في الخلفية",
    )
    val notification = NotificationCompat.Builder(context, CHANNEL_MUSHAF_DOWNLOADS)
      .setContentTitle("اكتمل تنزيل المصحف")
      .setContentText(title)
      .setSmallIcon(android.R.drawable.stat_sys_download_done)
      .setContentIntent(mainContentIntent(context))
      .setAutoCancel(true)
      .build()
    runCatching { nm.notify(MUSHAF_COMPLETE_NOTIFICATION_ID, notification) }
  }

  fun cancelMushafNotification(context: Context) {
    val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    runCatching { nm.cancel(MUSHAF_NOTIFICATION_ID) }
  }

  fun wrapForegroundInfo(notificationId: Int, notification: Notification): ForegroundInfo {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
      ForegroundInfo(
        notificationId,
        notification,
        ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
      )
    } else {
      ForegroundInfo(notificationId, notification)
    }
  }
}

class DownloadControlReceiver : BroadcastReceiver() {
  override fun onReceive(context: Context, intent: Intent?) {
    val action = intent?.action ?: return
    val itemId = intent.getStringExtra(EXTRA_ITEM_ID).orEmpty()
    val pendingResult = goAsync()
    val appCtx = context.applicationContext

    CoroutineScope(Dispatchers.IO).launch {
      try {
        when (action) {
          ACTION_PAUSE_TAFSIR -> {
            val store = TafsirDownloadQueueStore.getInstance(appCtx)
            if (itemId.isNotBlank()) store.pause(itemId) else store.pauseAllActive()
            if (!store.hasRunnableTasks()) {
              WorkManager.getInstance(appCtx).cancelUniqueWork(TafsirDownloadWorker.UNIQUE_WORK_NAME)
              DownloadNotificationHelper.cancelTafsirNotification(appCtx)
            }
          }
          ACTION_CANCEL_TAFSIR -> {
            val store = TafsirDownloadQueueStore.getInstance(appCtx)
            val removed = if (itemId.isNotBlank()) listOfNotNull(store.cancel(itemId)) else store.cancelAll()
            removed.forEach { task ->
              TafsirRegistryRepository.cleanupPartFilesForSlug(appCtx, task.edition.slug)
            }
            if (!store.hasRunnableTasks()) {
              WorkManager.getInstance(appCtx).cancelUniqueWork(TafsirDownloadWorker.UNIQUE_WORK_NAME)
              DownloadNotificationHelper.cancelTafsirNotification(appCtx)
            }
          }
          ACTION_PAUSE_MUSHAF -> {
            val store = MushafContentDownloadStore.getInstance(appCtx)
            if (itemId.isNotBlank()) store.pause(itemId) else store.pauseAllActive()
            if (!store.hasRunnableTasks()) {
              WorkManager.getInstance(appCtx).cancelUniqueWork(MushafContentDownloadWorker.UNIQUE_WORK_NAME)
              DownloadNotificationHelper.cancelMushafNotification(appCtx)
            }
          }
          ACTION_CANCEL_MUSHAF -> {
            val store = MushafContentDownloadStore.getInstance(appCtx)
            val removed = if (itemId.isNotBlank()) listOfNotNull(store.cancel(itemId)) else store.cancelAll()
            if (removed.isNotEmpty() || itemId.isNotBlank()) {
              val targetIds = if (itemId.isNotBlank()) listOf(itemId) else removed.map { it.id }
              targetIds.forEach { id ->
                MushafContentDownloadWorker.cleanupTempForCanceledId(appCtx, id)
              }
            }
            if (!store.hasRunnableTasks()) {
              WorkManager.getInstance(appCtx).cancelUniqueWork(MushafContentDownloadWorker.UNIQUE_WORK_NAME)
              DownloadNotificationHelper.cancelMushafNotification(appCtx)
            }
          }
          ACTION_PAUSE_AUDIO -> {
            AudioDownloadManager.getInstance(appCtx).pauseAll()
            WorkManager.getInstance(appCtx).cancelUniqueWork(AudioQueueResumeWorker.UNIQUE_WORK_NAME)
          }
          ACTION_RESUME_AUDIO -> {
            AudioDownloadManager.getInstance(appCtx).resumePaused()
          }
          ACTION_CANCEL_AUDIO -> {
            AudioDownloadManager.getInstance(appCtx).cancelAll()
            WorkManager.getInstance(appCtx).cancelUniqueWork(AudioQueueResumeWorker.UNIQUE_WORK_NAME)
          }
        }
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
    const val EXTRA_ITEM_ID = "item_id"
    const val ACTION_PAUSE_TAFSIR = "com.example.downloads.ACTION_PAUSE_TAFSIR"
    const val ACTION_CANCEL_TAFSIR = "com.example.downloads.ACTION_CANCEL_TAFSIR"
    const val ACTION_PAUSE_MUSHAF = "com.example.downloads.ACTION_PAUSE_MUSHAF"
    const val ACTION_CANCEL_MUSHAF = "com.example.downloads.ACTION_CANCEL_MUSHAF"
    const val ACTION_PAUSE_AUDIO = "com.example.downloads.ACTION_PAUSE_AUDIO"
    const val ACTION_RESUME_AUDIO = "com.example.downloads.ACTION_RESUME_AUDIO"
    const val ACTION_CANCEL_AUDIO = "com.example.downloads.ACTION_CANCEL_AUDIO"
  }
}
