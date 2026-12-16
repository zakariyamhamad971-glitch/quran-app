package com.example.data.audio

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.data.downloads.AudioQueueResumeWorker
import com.example.data.downloads.DownloadControlReceiver
import com.example.data.downloads.DownloadNotificationHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

class AudioDownloadService : Service() {

  private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
  private var observerJob: Job? = null
  private lateinit var notificationManager: NotificationManager
  private var isForegroundActive = false

  override fun onCreate() {
    super.onCreate()
    notificationManager = getSystemService(NotificationManager::class.java)
    ensureNotificationChannel(this)
    observeDownloads()
  }

  override fun onBind(intent: Intent?): IBinder? = null

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    if (intent?.action == ACTION_CANCEL_ALL) {
      AudioDownloadManager.getInstance(applicationContext).cancelAll()
      stopForegroundCompat()
      stopSelf()
      return START_NOT_STICKY
    }
    if (intent?.action == ACTION_PAUSE_ALL) {
      AudioDownloadManager.getInstance(applicationContext).pauseAll()
      stopForegroundCompat()
      stopSelf()
      return START_NOT_STICKY
    }

    val summary = AudioDownloadManager.getInstance(applicationContext).batchSummary.value
    promoteToForeground(buildForegroundNotification(this, summary))
    if (!summary.hasWork) {
      stopForegroundCompat()
      stopSelf()
    }
    return START_STICKY
  }

  override fun onTimeout(startId: Int, fgsType: Int) {
    if (AudioDownloadManager.hasPersistedRunnableQueue(applicationContext)) {
      AudioQueueResumeWorker.enqueue(applicationContext)
    }
    stopForegroundCompat()
    stopSelf(startId)
    super.onTimeout(startId, fgsType)
  }

  private fun observeDownloads() {
    observerJob?.cancel()
    observerJob = serviceScope.launch {
      val manager = AudioDownloadManager.getInstance(applicationContext)
      manager.batchSummary.collectLatest { summary ->
        if (!summary.hasWork) {
          stopForegroundCompat()
          stopSelf()
        } else {
          val notification = buildForegroundNotification(this@AudioDownloadService, summary)
          if (!isForegroundActive) {
            promoteToForeground(notification)
          } else {
            runCatching { notificationManager.notify(NOTIFICATION_ID, notification) }
          }
        }
      }
    }
  }

  private fun promoteToForeground(notification: Notification) {
    runCatching {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        startForeground(
          NOTIFICATION_ID,
          notification,
          ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
        )
      } else {
        startForeground(NOTIFICATION_ID, notification)
      }
      isForegroundActive = true
    }
  }

  private fun stopForegroundCompat() {
    if (isForegroundActive) {
      runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
      isForegroundActive = false
    }
    runCatching { notificationManager.cancel(NOTIFICATION_ID) }
  }

  override fun onDestroy() {
    observerJob?.cancel()
    serviceScope.cancel()
    stopForegroundCompat()
    super.onDestroy()
  }

  companion object {
    private const val CHANNEL_ID = DownloadNotificationHelper.CHANNEL_AUDIO_DOWNLOADS
    private const val NOTIFICATION_ID = DownloadNotificationHelper.AUDIO_NOTIFICATION_ID
    const val NOTIFICATION_ID_PUBLIC = NOTIFICATION_ID
    private const val ACTION_CANCEL_ALL = "com.example.data.audio.ACTION_CANCEL_ALL"
    private const val ACTION_PAUSE_ALL = "com.example.data.audio.ACTION_PAUSE_ALL"

    fun start(context: Context) {
      val appCtx = context.applicationContext
      AudioQueueResumeWorker.enqueue(appCtx)
      val intent = Intent(appCtx, AudioDownloadService::class.java)
      runCatching {
        ContextCompat.startForegroundService(appCtx, intent)
      }
    }

    fun ensureNotificationChannel(context: Context) {
      DownloadNotificationHelper.ensureAudioProgressChannel(context)
    }

    fun buildForegroundNotification(
      context: Context,
      summary: AudioBatchUiSummary,
    ): Notification {
      ensureNotificationChannel(context)
      val contentIntent = DownloadNotificationHelper.destinationContentIntent(
        context = context,
        destination = MainActivity.DEST_RECITER_DOWNLOADS,
        requestCode = 103,
      )

      val pausePendingIntent = PendingIntent.getBroadcast(
        context,
        2,
        Intent(context, DownloadControlReceiver::class.java).setAction(DownloadControlReceiver.ACTION_PAUSE_AUDIO),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
      )

      val resumePendingIntent = PendingIntent.getBroadcast(
        context,
        3,
        Intent(context, DownloadControlReceiver::class.java).setAction(DownloadControlReceiver.ACTION_RESUME_AUDIO),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
      )

      val cancelPendingIntent = PendingIntent.getBroadcast(
        context,
        1,
        Intent(context, DownloadControlReceiver::class.java).setAction(DownloadControlReceiver.ACTION_CANCEL_AUDIO),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
      )

      val title = when {
        summary.currentReciterName.isNotBlank() -> summary.currentReciterName
        summary.pausedOffline -> "تحميل التلاوات متوقف مؤقتاً"
        else -> "تحميل التلاوات"
      }

      val text = when {
        summary.pausedOffline ->
          "${DownloadNotificationHelper.WAITING_FOR_NETWORK_TEXT} • ${summary.currentSurahName.ifBlank { "استئناف تلقائي" }} (${summary.overallProgressPercent}%)"
        summary.totalInRunCount > 1 ->
          "${summary.currentSurahName} • ${summary.completedInRunCount} من ${summary.totalInRunCount} (${summary.overallProgressPercent}%)"
        summary.currentSurahName.isNotBlank() ->
          "${summary.currentSurahName} (${summary.overallProgressPercent}%)"
        else -> "جاري تحميل التلاوة (${summary.overallProgressPercent}%)"
      }

      val builder = NotificationCompat.Builder(context, CHANNEL_ID)
        .setContentTitle(title)
        .setContentText(text)
        .setSmallIcon(R.drawable.ic_adhan_notification)
        .setColor(DownloadNotificationHelper.NOTIFICATION_ACCENT_COLOR)
        .setSubText(context.getString(R.string.app_name))
        .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
        .setContentIntent(contentIntent)
        .setOngoing(true)
        .setOnlyAlertOnce(true)
        .setProgress(100, summary.overallProgressPercent.coerceIn(0, 100), summary.pausedOffline)

      if (summary.pausedOffline) {
        builder.addAction(
          android.R.drawable.ic_media_play,
          "استئناف",
          resumePendingIntent,
        )
      } else {
        builder.addAction(
          android.R.drawable.ic_media_pause,
          "إيقاف مؤقت",
          pausePendingIntent,
        )
      }
      builder.addAction(
        android.R.drawable.ic_menu_close_clear_cancel,
        "إلغاء",
        cancelPendingIntent,
      )

      return builder.build()
    }
  }
}
