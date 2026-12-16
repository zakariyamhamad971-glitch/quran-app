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
import com.example.R
import com.example.StartupStabilityManager
import com.example.data.audio.AudioDownloadManager
import com.example.data.quran.TafsirRegistryRepository
import com.example.update.AppUpdateDownloadStore
import com.example.update.AppUpdateDownloadWorker
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

object DownloadNotificationHelper {
  const val CHANNEL_TAFSIR_DOWNLOADS = "qabasat_tafsir_downloads"
  const val CHANNEL_MUSHAF_DOWNLOADS = "qabasat_mushaf_downloads"
  const val CHANNEL_AUDIO_DOWNLOADS = "qabasat_audio_downloads"
  const val CHANNEL_UPDATE_DOWNLOADS = "qabasat_update_downloads"
  const val CHANNEL_SETUP_DOWNLOADS = "qabasat_setup_downloads"
  const val CHANNEL_ADHAN_ASSET_DOWNLOADS = "qabasat_adhan_asset_downloads"
  const val CHANNEL_UNIFIED_DOWNLOADS = "qabasat_unified_downloads"
  const val CHANNEL_DOWNLOAD_ALERTS = "qabasat_download_alerts"

  const val TAFSIR_NOTIFICATION_ID = 8501
  const val TAFSIR_COMPLETE_NOTIFICATION_ID = 8502
  const val MUSHAF_NOTIFICATION_ID = 8511
  const val MUSHAF_COMPLETE_NOTIFICATION_ID = 8512
  const val AUDIO_NOTIFICATION_ID = 1002
  const val AUDIO_COMPLETE_NOTIFICATION_ID = 8522
  const val APP_UPDATE_NOTIFICATION_ID = 8531
  const val APP_UPDATE_COMPLETE_NOTIFICATION_ID = 8532
  const val SETUP_NOTIFICATION_ID = 8541
  const val SETUP_COMPLETE_NOTIFICATION_ID = 8542
  const val ADHAN_ASSET_NOTIFICATION_ID = 8551
  const val ADHAN_ASSET_COMPLETE_NOTIFICATION_ID = 8552
  const val UNIFIED_QUEUE_NOTIFICATION_ID = 8561
  const val UNIFIED_COMPLETE_NOTIFICATION_ID = 8562

  const val NOTIFICATION_ACCENT_COLOR = 0xFF0F6B50.toInt()
  const val WAITING_FOR_NETWORK_TEXT = "في انتظار الاتصال"
  const val WAITING_FOR_NETWORK_AUTO_RESUME_TEXT = "في انتظار الاتصال — سيستأنف التحميل تلقائياً"

  private fun notificationManager(context: Context): NotificationManager =
    context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

  private fun ensureProgressChannel(
    context: Context,
    channelId: String,
    channelName: String,
    channelDescription: String,
  ): NotificationManager {
    val nm = notificationManager(context)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      val ch = NotificationChannel(channelId, channelName, NotificationManager.IMPORTANCE_LOW).apply {
        description = channelDescription
        setSound(null, null)
        enableVibration(false)
        setShowBadge(false)
        lockscreenVisibility = Notification.VISIBILITY_PUBLIC
      }
      nm.createNotificationChannel(ch)
    }
    return nm
  }

  private fun ensureAlertChannel(context: Context): NotificationManager {
    val nm = notificationManager(context)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      val ch = NotificationChannel(
        CHANNEL_DOWNLOAD_ALERTS,
        "اكتمال وتنبيهات التحميل",
        NotificationManager.IMPORTANCE_DEFAULT,
      ).apply {
        description = "تنبيه عند اكتمال التحميل أو تعذّره"
        lockscreenVisibility = Notification.VISIBILITY_PUBLIC
      }
      nm.createNotificationChannel(ch)
    }
    return nm
  }

  internal fun destinationContentIntent(
    context: Context,
    destination: String? = null,
    apkPath: String? = null,
    requestCode: Int = 100,
  ): PendingIntent {
    val intent = Intent(context, MainActivity::class.java).apply {
      flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
      if (!destination.isNullOrBlank()) {
        putExtra(MainActivity.EXTRA_APP_DESTINATION, destination)
      }
      if (!apkPath.isNullOrBlank()) {
        putExtra(MainActivity.EXTRA_UPDATE_APK_PATH, apkPath)
      }
    }
    return PendingIntent.getActivity(
      context,
      requestCode,
      intent,
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
  }

  private fun receiverActionPendingIntent(
    context: Context,
    requestCode: Int,
    action: String,
    itemId: String? = null,
  ): PendingIntent {
    val intent = Intent(context, DownloadControlReceiver::class.java).apply {
      this.action = action
      if (!itemId.isNullOrBlank()) {
        putExtra(DownloadControlReceiver.EXTRA_ITEM_ID, itemId)
      }
    }
    return PendingIntent.getBroadcast(
      context,
      requestCode,
      intent,
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
  }

  private fun baseQabasatBuilder(
    context: Context,
    channelId: String,
    destination: String?,
    requestCode: Int,
    apkPath: String? = null,
  ): NotificationCompat.Builder =
    NotificationCompat.Builder(context, channelId)
      .setSmallIcon(R.drawable.ic_adhan_notification)
      .setColor(NOTIFICATION_ACCENT_COLOR)
      .setSubText(context.getString(R.string.app_name))
      .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
      .setContentIntent(
        destinationContentIntent(
          context = context,
          destination = destination,
          apkPath = apkPath,
          requestCode = requestCode,
        ),
      )

  // -------------------------------------------------------------------------
  // Tafsir & Translations
  // -------------------------------------------------------------------------
  fun createTafsirForegroundInfo(
    context: Context,
    editionId: String,
    title: String,
    completedSurahs: Int,
    totalSurahs: Int,
    downloadedBytes: Long,
    waitingForNetwork: Boolean = false,
    paused: Boolean = false,
  ): ForegroundInfo {
    ensureProgressChannel(
      context = context,
      channelId = CHANNEL_TAFSIR_DOWNLOADS,
      channelName = "تحميل التفاسير والترجمات",
      channelDescription = "إظهار تقدم تنزيل التفاسير والترجمات في الخلفية",
    )

    val pct = if (totalSurahs > 0) ((completedSurahs * 100) / totalSurahs).coerceIn(0, 100) else 0
    val contentText = when {
      paused -> "تم إيقاف التحميل مؤقتاً • $completedSurahs / $totalSurahs سورة ($pct%)"
      waitingForNetwork -> "$WAITING_FOR_NETWORK_TEXT • $completedSurahs / $totalSurahs سورة ($pct%)"
      else -> "$completedSurahs / $totalSurahs سورة ($pct%) • ${TafsirRegistryRepository.formatBytesAr(downloadedBytes)}"
    }

    val builder = baseQabasatBuilder(
      context = context,
      channelId = CHANNEL_TAFSIR_DOWNLOADS,
      destination = MainActivity.DEST_TAFSIR_MANAGER,
      requestCode = 101,
    )
      .setContentTitle(title)
      .setContentText(contentText)
      .setOngoing(!paused)
      .setAutoCancel(false)
      .setOnlyAlertOnce(true)
      .setProgress(totalSurahs.coerceAtLeast(1), completedSurahs.coerceIn(0, totalSurahs), waitingForNetwork)

    if (paused) {
      builder.addAction(
        android.R.drawable.ic_media_play,
        "استئناف",
        receiverActionPendingIntent(context, 203, DownloadControlReceiver.ACTION_RESUME_TAFSIR, editionId),
      )
    } else {
      builder.addAction(
        android.R.drawable.ic_media_pause,
        "إيقاف مؤقت",
        receiverActionPendingIntent(context, 201, DownloadControlReceiver.ACTION_PAUSE_TAFSIR, editionId),
      )
    }
    builder.addAction(
      android.R.drawable.ic_menu_close_clear_cancel,
      "إلغاء",
      receiverActionPendingIntent(context, 202, DownloadControlReceiver.ACTION_CANCEL_TAFSIR, editionId),
    )

    return wrapForegroundInfo(TAFSIR_NOTIFICATION_ID, builder.build())
  }

  fun notifyTafsirUpdate(
    context: Context,
    editionId: String,
    title: String,
    completedSurahs: Int,
    totalSurahs: Int,
    downloadedBytes: Long,
    waitingForNetwork: Boolean = false,
    paused: Boolean = false,
  ) {
    val nm = ensureProgressChannel(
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
      paused = paused,
    )
    runCatching { nm.notify(TAFSIR_NOTIFICATION_ID, info.notification) }
  }

  fun showTafsirCompleted(context: Context, title: String) {
    val nm = ensureAlertChannel(context)
    runCatching { nm.cancel(TAFSIR_NOTIFICATION_ID) }
    val notification = baseQabasatBuilder(
      context = context,
      channelId = CHANNEL_DOWNLOAD_ALERTS,
      destination = MainActivity.DEST_TAFSIR_MANAGER,
      requestCode = 101,
    )
      .setContentTitle("اكتمل التحميل")
      .setContentText(title)
      .setAutoCancel(true)
      .build()
    runCatching { nm.notify(TAFSIR_COMPLETE_NOTIFICATION_ID, notification) }
  }

  fun showTafsirFailed(context: Context, editionId: String, title: String, errorMessage: String) {
    val nm = ensureAlertChannel(context)
    runCatching { nm.cancel(TAFSIR_NOTIFICATION_ID) }
    val notification = baseQabasatBuilder(
      context = context,
      channelId = CHANNEL_DOWNLOAD_ALERTS,
      destination = MainActivity.DEST_TAFSIR_MANAGER,
      requestCode = 101,
    )
      .setContentTitle("تعذّر التحميل")
      .setContentText("$title • $errorMessage")
      .setAutoCancel(true)
      .addAction(
        android.R.drawable.ic_media_play,
        "استئناف",
        receiverActionPendingIntent(context, 203, DownloadControlReceiver.ACTION_RESUME_TAFSIR, editionId),
      )
      .build()
    runCatching { nm.notify(TAFSIR_COMPLETE_NOTIFICATION_ID, notification) }
  }

  fun cancelTafsirNotification(context: Context) {
    runCatching { notificationManager(context).cancel(TAFSIR_NOTIFICATION_ID) }
  }

  // -------------------------------------------------------------------------
  // Text & PDF Mushafs
  // -------------------------------------------------------------------------
  fun createMushafForegroundInfo(
    context: Context,
    mushafId: String,
    title: String,
    progressPercent: Int,
    detailText: String,
    waitingForNetwork: Boolean = false,
    paused: Boolean = false,
  ): ForegroundInfo {
    ensureProgressChannel(
      context = context,
      channelId = CHANNEL_MUSHAF_DOWNLOADS,
      channelName = "تحميل المصاحف",
      channelDescription = "إظهار تقدم تنزيل المصاحف في الخلفية",
    )

    val clampedPct = progressPercent.coerceIn(0, 100)
    val contentText = when {
      paused -> "تم إيقاف التحميل مؤقتاً ($clampedPct%)"
      waitingForNetwork -> "$WAITING_FOR_NETWORK_TEXT • $clampedPct%"
      else -> detailText
    }

    val builder = baseQabasatBuilder(
      context = context,
      channelId = CHANNEL_MUSHAF_DOWNLOADS,
      destination = MainActivity.DEST_MUSHAFS_MANAGER,
      requestCode = 102,
    )
      .setContentTitle(title)
      .setContentText(contentText)
      .setOngoing(!paused)
      .setAutoCancel(false)
      .setOnlyAlertOnce(true)
      .setProgress(100, clampedPct, waitingForNetwork)

    if (paused) {
      builder.addAction(
        android.R.drawable.ic_media_play,
        "استئناف",
        receiverActionPendingIntent(context, 213, DownloadControlReceiver.ACTION_RESUME_MUSHAF, mushafId),
      )
    } else {
      builder.addAction(
        android.R.drawable.ic_media_pause,
        "إيقاف مؤقت",
        receiverActionPendingIntent(context, 211, DownloadControlReceiver.ACTION_PAUSE_MUSHAF, mushafId),
      )
    }
    builder.addAction(
      android.R.drawable.ic_menu_close_clear_cancel,
      "إلغاء",
      receiverActionPendingIntent(context, 212, DownloadControlReceiver.ACTION_CANCEL_MUSHAF, mushafId),
    )

    return wrapForegroundInfo(MUSHAF_NOTIFICATION_ID, builder.build())
  }

  fun notifyMushafUpdate(
    context: Context,
    mushafId: String,
    title: String,
    progressPercent: Int,
    detailText: String,
    waitingForNetwork: Boolean = false,
    paused: Boolean = false,
  ) {
    val nm = ensureProgressChannel(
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
      paused = paused,
    )
    runCatching { nm.notify(MUSHAF_NOTIFICATION_ID, info.notification) }
  }

  fun showMushafCompleted(context: Context, title: String) {
    val nm = ensureAlertChannel(context)
    runCatching { nm.cancel(MUSHAF_NOTIFICATION_ID) }
    val notification = baseQabasatBuilder(
      context = context,
      channelId = CHANNEL_DOWNLOAD_ALERTS,
      destination = MainActivity.DEST_MUSHAFS_MANAGER,
      requestCode = 102,
    )
      .setContentTitle("اكتمل التحميل")
      .setContentText(title)
      .setAutoCancel(true)
      .build()
    runCatching { nm.notify(MUSHAF_COMPLETE_NOTIFICATION_ID, notification) }
  }

  fun showMushafFailed(context: Context, mushafId: String, title: String, errorMessage: String) {
    val nm = ensureAlertChannel(context)
    runCatching { nm.cancel(MUSHAF_NOTIFICATION_ID) }
    val notification = baseQabasatBuilder(
      context = context,
      channelId = CHANNEL_DOWNLOAD_ALERTS,
      destination = MainActivity.DEST_MUSHAFS_MANAGER,
      requestCode = 102,
    )
      .setContentTitle("تعذّر التحميل")
      .setContentText("$title • $errorMessage")
      .setAutoCancel(true)
      .addAction(
        android.R.drawable.ic_media_play,
        "استئناف",
        receiverActionPendingIntent(context, 213, DownloadControlReceiver.ACTION_RESUME_MUSHAF, mushafId),
      )
      .build()
    runCatching { nm.notify(MUSHAF_COMPLETE_NOTIFICATION_ID, notification) }
  }

  fun cancelMushafNotification(context: Context) {
    runCatching { notificationManager(context).cancel(MUSHAF_NOTIFICATION_ID) }
  }

  // -------------------------------------------------------------------------
  // Audio Reciters
  // -------------------------------------------------------------------------
  fun ensureAudioProgressChannel(context: Context): NotificationManager =
    ensureProgressChannel(
      context = context,
      channelId = CHANNEL_AUDIO_DOWNLOADS,
      channelName = "تحميل التلاوات",
      channelDescription = "عرض تقدم تنزيل تلاوات القرآن الكريم",
    )

  fun showAudioCompleted(context: Context, title: String) {
    val nm = ensureAlertChannel(context)
    val notification = baseQabasatBuilder(
      context = context,
      channelId = CHANNEL_DOWNLOAD_ALERTS,
      destination = MainActivity.DEST_RECITER_DOWNLOADS,
      requestCode = 103,
    )
      .setContentTitle("اكتمل التحميل")
      .setContentText(title)
      .setAutoCancel(true)
      .build()
    runCatching { nm.notify(AUDIO_COMPLETE_NOTIFICATION_ID, notification) }
  }

  fun showAudioFailed(context: Context, title: String, errorMessage: String) {
    val nm = ensureAlertChannel(context)
    val notification = baseQabasatBuilder(
      context = context,
      channelId = CHANNEL_DOWNLOAD_ALERTS,
      destination = MainActivity.DEST_RECITER_DOWNLOADS,
      requestCode = 103,
    )
      .setContentTitle("تعذّر التحميل")
      .setContentText("$title • $errorMessage")
      .setAutoCancel(true)
      .addAction(
        android.R.drawable.ic_media_play,
        "استئناف",
        receiverActionPendingIntent(context, 223, DownloadControlReceiver.ACTION_RESUME_AUDIO),
      )
      .build()
    runCatching { nm.notify(AUDIO_COMPLETE_NOTIFICATION_ID, notification) }
  }

  // -------------------------------------------------------------------------
  // App Update APK
  // -------------------------------------------------------------------------
  fun createAppUpdateForegroundInfo(
    context: Context,
    title: String,
    progressPercent: Int,
    downloadedBytes: Long,
    totalBytes: Long,
    waitingForNetwork: Boolean = false,
    paused: Boolean = false,
  ): ForegroundInfo {
    ensureProgressChannel(
      context = context,
      channelId = CHANNEL_UPDATE_DOWNLOADS,
      channelName = "تحميل تحديث التطبيق",
      channelDescription = "إظهار تقدم تنزيل تحديث تطبيق قبسات في الخلفية",
    )

    val indeterminate = progressPercent < 0
    val clampedPct = progressPercent.coerceIn(0, 100)
    val bytesPart = buildString {
      if (downloadedBytes > 0L) {
        append(TafsirRegistryRepository.formatBytesAr(downloadedBytes))
        if (totalBytes > 0L) {
          append(" / ")
          append(TafsirRegistryRepository.formatBytesAr(totalBytes))
        }
      }
    }
    val contentText = when {
      paused -> "تم إيقاف التحميل مؤقتاً${if (progressPercent >= 0) " ($clampedPct%)" else ""}"
      waitingForNetwork -> if (progressPercent >= 0) "$WAITING_FOR_NETWORK_TEXT • $clampedPct%" else WAITING_FOR_NETWORK_TEXT
      progressPercent >= 0 && bytesPart.isNotEmpty() -> "$clampedPct% • $bytesPart"
      progressPercent >= 0 -> "جاري تنزيل التحديث ($clampedPct%)"
      bytesPart.isNotEmpty() -> "جاري تنزيل التحديث • $bytesPart"
      else -> "جاري تنزيل التحديث..."
    }

    val builder = baseQabasatBuilder(
      context = context,
      channelId = CHANNEL_UPDATE_DOWNLOADS,
      destination = MainActivity.DEST_APP_UPDATE_INSTALL,
      requestCode = 104,
    )
      .setContentTitle(title)
      .setContentText(contentText)
      .setOngoing(!paused)
      .setAutoCancel(false)
      .setOnlyAlertOnce(true)
      .setProgress(100, clampedPct, waitingForNetwork || indeterminate)

    if (paused) {
      builder.addAction(
        android.R.drawable.ic_media_play,
        "استئناف",
        receiverActionPendingIntent(context, 233, DownloadControlReceiver.ACTION_RESUME_UPDATE),
      )
    } else {
      builder.addAction(
        android.R.drawable.ic_media_pause,
        "إيقاف مؤقت",
        receiverActionPendingIntent(context, 231, DownloadControlReceiver.ACTION_PAUSE_UPDATE),
      )
    }
    builder.addAction(
      android.R.drawable.ic_menu_close_clear_cancel,
      "إلغاء",
      receiverActionPendingIntent(context, 232, DownloadControlReceiver.ACTION_CANCEL_UPDATE),
    )

    return wrapForegroundInfo(APP_UPDATE_NOTIFICATION_ID, builder.build())
  }

  fun notifyAppUpdateProgress(
    context: Context,
    title: String,
    progressPercent: Int,
    downloadedBytes: Long,
    totalBytes: Long,
    waitingForNetwork: Boolean = false,
    paused: Boolean = false,
  ) {
    val nm = ensureProgressChannel(
      context = context,
      channelId = CHANNEL_UPDATE_DOWNLOADS,
      channelName = "تحميل تحديث التطبيق",
      channelDescription = "إظهار تقدم تنزيل تحديث تطبيق قبسات في الخلفية",
    )
    val info = createAppUpdateForegroundInfo(
      context = context,
      title = title,
      progressPercent = progressPercent,
      downloadedBytes = downloadedBytes,
      totalBytes = totalBytes,
      waitingForNetwork = waitingForNetwork,
      paused = paused,
    )
    runCatching { nm.notify(APP_UPDATE_NOTIFICATION_ID, info.notification) }
  }

  fun showAppUpdateCompleted(
    context: Context,
    title: String,
    apkPath: String,
  ) {
    val nm = ensureAlertChannel(context)
    runCatching { nm.cancel(APP_UPDATE_NOTIFICATION_ID) }
    val notification = baseQabasatBuilder(
      context = context,
      channelId = CHANNEL_DOWNLOAD_ALERTS,
      destination = MainActivity.DEST_APP_UPDATE_INSTALL,
      requestCode = 104,
      apkPath = apkPath,
    )
      .setContentTitle("اكتمل التحميل")
      .setContentText("$title • اضغط لبدء التثبيت")
      .setAutoCancel(true)
      .build()
    runCatching { nm.notify(APP_UPDATE_COMPLETE_NOTIFICATION_ID, notification) }
  }

  fun showAppUpdateFailed(
    context: Context,
    title: String,
    errorMessage: String,
  ) {
    val nm = ensureAlertChannel(context)
    runCatching { nm.cancel(APP_UPDATE_NOTIFICATION_ID) }
    val notification = baseQabasatBuilder(
      context = context,
      channelId = CHANNEL_DOWNLOAD_ALERTS,
      destination = MainActivity.DEST_APP_UPDATE_INSTALL,
      requestCode = 104,
    )
      .setContentTitle("تعذّر التحميل")
      .setContentText("$title • $errorMessage")
      .setAutoCancel(true)
      .addAction(
        android.R.drawable.ic_media_play,
        "استئناف",
        receiverActionPendingIntent(context, 233, DownloadControlReceiver.ACTION_RESUME_UPDATE),
      )
      .build()
    runCatching { nm.notify(APP_UPDATE_COMPLETE_NOTIFICATION_ID, notification) }
  }

  fun cancelAppUpdateNotification(context: Context) {
    runCatching { notificationManager(context).cancel(APP_UPDATE_NOTIFICATION_ID) }
  }

  // -------------------------------------------------------------------------
  // Initial Mushaf Offline Setup
  // -------------------------------------------------------------------------
  fun createSetupForegroundInfo(
    context: Context,
    progressPercent: Int,
    detailText: String,
    waitingForNetwork: Boolean = false,
    paused: Boolean = false,
  ): ForegroundInfo {
    ensureProgressChannel(
      context = context,
      channelId = CHANNEL_SETUP_DOWNLOADS,
      channelName = "تجهيز المصحف",
      channelDescription = "إظهار تقدم تجهيز ملفات المصحف في الخلفية",
    )

    val clampedPct = progressPercent.coerceIn(0, 100)
    val contentText = when {
      paused -> "تم إيقاف التحميل مؤقتاً ($clampedPct%)"
      waitingForNetwork -> "$WAITING_FOR_NETWORK_TEXT • $clampedPct%"
      else -> detailText
    }

    val builder = baseQabasatBuilder(
      context = context,
      channelId = CHANNEL_SETUP_DOWNLOADS,
      destination = MainActivity.DEST_MUSHAF_SETUP,
      requestCode = 105,
    )
      .setContentTitle("تجهيز المصحف")
      .setContentText(contentText)
      .setOngoing(!paused)
      .setAutoCancel(false)
      .setOnlyAlertOnce(true)
      .setProgress(100, clampedPct, waitingForNetwork)

    if (paused) {
      builder.addAction(
        android.R.drawable.ic_media_play,
        "استئناف",
        receiverActionPendingIntent(context, 243, DownloadControlReceiver.ACTION_RESUME_SETUP),
      )
    } else {
      builder.addAction(
        android.R.drawable.ic_media_pause,
        "إيقاف مؤقت",
        receiverActionPendingIntent(context, 241, DownloadControlReceiver.ACTION_PAUSE_SETUP),
      )
    }
    builder.addAction(
      android.R.drawable.ic_menu_close_clear_cancel,
      "إلغاء",
      receiverActionPendingIntent(context, 242, DownloadControlReceiver.ACTION_CANCEL_SETUP),
    )

    return wrapForegroundInfo(SETUP_NOTIFICATION_ID, builder.build())
  }

  fun notifySetupUpdate(
    context: Context,
    progressPercent: Int,
    detailText: String,
    waitingForNetwork: Boolean = false,
    paused: Boolean = false,
  ) {
    val nm = ensureProgressChannel(
      context = context,
      channelId = CHANNEL_SETUP_DOWNLOADS,
      channelName = "تجهيز المصحف",
      channelDescription = "إظهار تقدم تجهيز ملفات المصحف في الخلفية",
    )
    val info = createSetupForegroundInfo(
      context = context,
      progressPercent = progressPercent,
      detailText = detailText,
      waitingForNetwork = waitingForNetwork,
      paused = paused,
    )
    runCatching { nm.notify(SETUP_NOTIFICATION_ID, info.notification) }
  }

  fun showSetupCompleted(context: Context) {
    val nm = ensureAlertChannel(context)
    runCatching { nm.cancel(SETUP_NOTIFICATION_ID) }
    val notification = baseQabasatBuilder(
      context = context,
      channelId = CHANNEL_DOWNLOAD_ALERTS,
      destination = MainActivity.DEST_MUSHAF_SETUP,
      requestCode = 105,
    )
      .setContentTitle("اكتمل التحميل")
      .setContentText("تجهيز المصحف")
      .setAutoCancel(true)
      .build()
    runCatching { nm.notify(SETUP_COMPLETE_NOTIFICATION_ID, notification) }
  }

  fun showSetupFailed(context: Context, errorMessage: String) {
    val nm = ensureAlertChannel(context)
    runCatching { nm.cancel(SETUP_NOTIFICATION_ID) }
    val notification = baseQabasatBuilder(
      context = context,
      channelId = CHANNEL_DOWNLOAD_ALERTS,
      destination = MainActivity.DEST_MUSHAF_SETUP,
      requestCode = 105,
    )
      .setContentTitle("تعذّر التحميل")
      .setContentText("تجهيز المصحف • $errorMessage")
      .setAutoCancel(true)
      .addAction(
        android.R.drawable.ic_media_play,
        "استئناف",
        receiverActionPendingIntent(context, 243, DownloadControlReceiver.ACTION_RESUME_SETUP),
      )
      .build()
    runCatching { nm.notify(SETUP_COMPLETE_NOTIFICATION_ID, notification) }
  }

  fun cancelSetupNotification(context: Context) {
    runCatching { notificationManager(context).cancel(SETUP_NOTIFICATION_ID) }
  }

  // -------------------------------------------------------------------------
  // Adhan Sounds & Mosque Backgrounds
  // -------------------------------------------------------------------------
  fun createAdhanAssetForegroundInfo(
    context: Context,
    itemId: String,
    title: String,
    progressPercent: Int,
    downloadedBytes: Long,
    totalBytes: Long,
    waitingForNetwork: Boolean = false,
    paused: Boolean = false,
  ): ForegroundInfo {
    ensureProgressChannel(
      context = context,
      channelId = CHANNEL_ADHAN_ASSET_DOWNLOADS,
      channelName = "تحميل أصوات وخلفيات الأذان",
      channelDescription = "إظهار تقدم تنزيل أصوات المؤذنين وخلفيات الأذان",
    )

    val indeterminate = totalBytes <= 0L
    val clampedPct = progressPercent.coerceIn(0, 100)
    val contentText = when {
      paused -> "تم إيقاف التحميل مؤقتاً ($clampedPct%)"
      waitingForNetwork -> "$WAITING_FOR_NETWORK_TEXT • $clampedPct%"
      totalBytes > 0L -> "$clampedPct% • ${TafsirRegistryRepository.formatBytesAr(downloadedBytes)}"
      downloadedBytes > 0L -> "جاري التحميل • ${TafsirRegistryRepository.formatBytesAr(downloadedBytes)}"
      else -> "جاري التحميل..."
    }

    val builder = baseQabasatBuilder(
      context = context,
      channelId = CHANNEL_ADHAN_ASSET_DOWNLOADS,
      destination = MainActivity.DEST_ADHAN_SETTINGS,
      requestCode = 106,
    )
      .setContentTitle(title)
      .setContentText(contentText)
      .setOngoing(!paused)
      .setAutoCancel(false)
      .setOnlyAlertOnce(true)
      .setProgress(100, clampedPct, waitingForNetwork || indeterminate)

    if (paused) {
      builder.addAction(
        android.R.drawable.ic_media_play,
        "استئناف",
        receiverActionPendingIntent(context, 253, DownloadControlReceiver.ACTION_RESUME_ADHAN_ASSET, itemId),
      )
    } else {
      builder.addAction(
        android.R.drawable.ic_media_pause,
        "إيقاف مؤقت",
        receiverActionPendingIntent(context, 251, DownloadControlReceiver.ACTION_PAUSE_ADHAN_ASSET, itemId),
      )
    }
    builder.addAction(
      android.R.drawable.ic_menu_close_clear_cancel,
      "إلغاء",
      receiverActionPendingIntent(context, 252, DownloadControlReceiver.ACTION_CANCEL_ADHAN_ASSET, itemId),
    )

    return wrapForegroundInfo(ADHAN_ASSET_NOTIFICATION_ID, builder.build())
  }

  fun notifyAdhanAssetUpdate(
    context: Context,
    itemId: String,
    title: String,
    progressPercent: Int,
    downloadedBytes: Long,
    totalBytes: Long,
    waitingForNetwork: Boolean = false,
    paused: Boolean = false,
  ) {
    val nm = ensureProgressChannel(
      context = context,
      channelId = CHANNEL_ADHAN_ASSET_DOWNLOADS,
      channelName = "تحميل أصوات وخلفيات الأذان",
      channelDescription = "إظهار تقدم تنزيل أصوات المؤذنين وخلفيات الأذان",
    )
    val info = createAdhanAssetForegroundInfo(
      context = context,
      itemId = itemId,
      title = title,
      progressPercent = progressPercent,
      downloadedBytes = downloadedBytes,
      totalBytes = totalBytes,
      waitingForNetwork = waitingForNetwork,
      paused = paused,
    )
    runCatching { nm.notify(ADHAN_ASSET_NOTIFICATION_ID, info.notification) }
  }

  fun showAdhanAssetCompleted(context: Context, title: String) {
    val nm = ensureAlertChannel(context)
    runCatching { nm.cancel(ADHAN_ASSET_NOTIFICATION_ID) }
    val notification = baseQabasatBuilder(
      context = context,
      channelId = CHANNEL_DOWNLOAD_ALERTS,
      destination = MainActivity.DEST_ADHAN_SETTINGS,
      requestCode = 106,
    )
      .setContentTitle("اكتمل التحميل")
      .setContentText(title)
      .setAutoCancel(true)
      .build()
    runCatching { nm.notify(ADHAN_ASSET_COMPLETE_NOTIFICATION_ID, notification) }
  }

  fun showAdhanAssetFailed(context: Context, itemId: String, title: String, errorMessage: String) {
    val nm = ensureAlertChannel(context)
    runCatching { nm.cancel(ADHAN_ASSET_NOTIFICATION_ID) }
    val notification = baseQabasatBuilder(
      context = context,
      channelId = CHANNEL_DOWNLOAD_ALERTS,
      destination = MainActivity.DEST_ADHAN_SETTINGS,
      requestCode = 106,
    )
      .setContentTitle("تعذّر التحميل")
      .setContentText("$title • $errorMessage")
      .setAutoCancel(true)
      .addAction(
        android.R.drawable.ic_media_play,
        "استئناف",
        receiverActionPendingIntent(context, 253, DownloadControlReceiver.ACTION_RESUME_ADHAN_ASSET, itemId),
      )
      .build()
    runCatching { nm.notify(ADHAN_ASSET_COMPLETE_NOTIFICATION_ID, notification) }
  }

  fun cancelAdhanAssetNotification(context: Context) {
    runCatching { notificationManager(context).cancel(ADHAN_ASSET_NOTIFICATION_ID) }
  }

  // -------------------------------------------------------------------------
  // Unified Multi-Select Download Queue
  // -------------------------------------------------------------------------
  fun formatSpeedArabic(bytesPerSec: Long): String {
    if (bytesPerSec <= 0L) return ""
    val kb = bytesPerSec / 1024.0
    val mb = kb / 1024.0
    return when {
      mb >= 1.0 -> String.format(java.util.Locale.US, "%.1f م.ب/ث", mb)
      else -> String.format(java.util.Locale.US, "%.0f ك.ب/ث", kb.coerceAtLeast(1.0))
    }
  }

  fun createUnifiedQueueForegroundInfo(
    context: Context,
    summary: UnifiedQueueSummary,
    waitingForNetwork: Boolean = false,
    waitingForWifi: Boolean = false,
    paused: Boolean = false,
  ): ForegroundInfo {
    ensureProgressChannel(
      context = context,
      channelId = CHANNEL_UNIFIED_DOWNLOADS,
      channelName = "قائمة التحميلات",
      channelDescription = "إظهار تقدم التحميلات المجمّعة في الخلفية",
    )

    val pct = summary.overallPercent.coerceIn(0, 100)
    val total = summary.totalInBatchCount.coerceAtLeast(1)
    val currentIdx = summary.currentDisplayIndex.coerceIn(1, total)
    val title = when {
      waitingForNetwork -> WAITING_FOR_NETWORK_AUTO_RESUME_TEXT
      waitingForWifi -> "في انتظار الواي فاي ($currentIdx من $total)"
      paused -> "التحميل متوقف مؤقتاً ($currentIdx من $total)"
      else -> "تحميل $currentIdx من $total"
    }
    val speedText = formatSpeedArabic(summary.totalSpeedBytesPerSec)
    val contentText = buildString {
      if (summary.currentForegroundTitle.isNotBlank()) {
        append(summary.currentForegroundTitle)
        append(" • ")
      }
      append("$pct%")
      if (speedText.isNotEmpty() && !waitingForNetwork && !waitingForWifi && !paused) {
        append(" • ")
        append(speedText)
      }
    }

    val builder = baseQabasatBuilder(
      context = context,
      channelId = CHANNEL_UNIFIED_DOWNLOADS,
      destination = MainActivity.DEST_DOWNLOADS_MANAGER,
      requestCode = 107,
    )
      .setContentTitle(title)
      .setContentText(contentText)
      .setOngoing(!paused)
      .setAutoCancel(false)
      .setOnlyAlertOnce(true)
      .setProgress(100, pct, waitingForNetwork || waitingForWifi)

    if (paused) {
      builder.addAction(
        android.R.drawable.ic_media_play,
        "استئناف الكل",
        receiverActionPendingIntent(context, 263, DownloadControlReceiver.ACTION_RESUME_ALL_UNIFIED),
      )
    } else {
      builder.addAction(
        android.R.drawable.ic_media_pause,
        "إيقاف الكل",
        receiverActionPendingIntent(context, 261, DownloadControlReceiver.ACTION_PAUSE_ALL_UNIFIED),
      )
    }
    builder.addAction(
      android.R.drawable.ic_menu_close_clear_cancel,
      "إلغاء الكل",
      receiverActionPendingIntent(context, 262, DownloadControlReceiver.ACTION_CANCEL_ALL_UNIFIED),
    )

    return wrapForegroundInfo(UNIFIED_QUEUE_NOTIFICATION_ID, builder.build())
  }

  fun notifyUnifiedQueueProgress(
    context: Context,
    summary: UnifiedQueueSummary,
    waitingForNetwork: Boolean = false,
    waitingForWifi: Boolean = false,
    paused: Boolean = false,
  ) {
    val nm = ensureProgressChannel(
      context = context,
      channelId = CHANNEL_UNIFIED_DOWNLOADS,
      channelName = "قائمة التحميلات",
      channelDescription = "إظهار تقدم التحميلات المجمّعة في الخلفية",
    )
    val info = createUnifiedQueueForegroundInfo(
      context = context,
      summary = summary,
      waitingForNetwork = waitingForNetwork,
      waitingForWifi = waitingForWifi,
      paused = paused,
    )
    runCatching { nm.notify(UNIFIED_QUEUE_NOTIFICATION_ID, info.notification) }
  }

  fun showUnifiedQueueSummaryCompletion(
    context: Context,
    completedCount: Int,
    failedCount: Int,
  ) {
    val nm = ensureAlertChannel(context)
    runCatching { nm.cancel(UNIFIED_QUEUE_NOTIFICATION_ID) }
    val title = if (completedCount > 0) "اكتمل التحميل" else "تعذّر التحميل"
    val body = when {
      completedCount > 0 && failedCount > 0 ->
        "اكتمل تحميل $completedCount عنصر • تعذّر تحميل $failedCount عنصر"
      completedCount > 0 ->
        "اكتمل تحميل $completedCount عنصر"
      else ->
        "تعذّر تحميل $failedCount عنصر"
    }
    val builder = baseQabasatBuilder(
      context = context,
      channelId = CHANNEL_DOWNLOAD_ALERTS,
      destination = MainActivity.DEST_DOWNLOADS_MANAGER,
      requestCode = 107,
    )
      .setContentTitle(title)
      .setContentText(body)
      .setAutoCancel(true)
    if (failedCount > 0) {
      builder.addAction(
        android.R.drawable.ic_media_play,
        "إعادة المحاولة",
        receiverActionPendingIntent(context, 264, DownloadControlReceiver.ACTION_RETRY_FAILED_UNIFIED),
      )
    }
    runCatching { nm.notify(UNIFIED_COMPLETE_NOTIFICATION_ID, builder.build()) }
  }

  fun cancelUnifiedQueueNotification(context: Context) {
    runCatching { notificationManager(context).cancel(UNIFIED_QUEUE_NOTIFICATION_ID) }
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
            val pausedTask = if (itemId.isNotBlank()) store.pause(itemId) else {
              store.pauseAllActive()
              null
            }
            if (!store.hasRunnableTasks()) {
              runCatching { WorkManager.getInstance(appCtx).cancelUniqueWork(TafsirDownloadWorker.UNIQUE_WORK_NAME) }
              if (pausedTask != null) {
                DownloadNotificationHelper.notifyTafsirUpdate(
                  context = appCtx,
                  editionId = pausedTask.edition.id,
                  title = pausedTask.edition.nameAr,
                  completedSurahs = pausedTask.completedSurahs,
                  totalSurahs = 114,
                  downloadedBytes = pausedTask.downloadedBytes,
                  waitingForNetwork = false,
                  paused = true,
                )
              } else {
                DownloadNotificationHelper.cancelTafsirNotification(appCtx)
              }
            }
          }
          ACTION_RESUME_TAFSIR -> {
            val store = TafsirDownloadQueueStore.getInstance(appCtx)
            if (itemId.isNotBlank()) store.resume(itemId) else store.resumeAllPaused()
            if (store.hasRunnableTasks()) {
              TafsirDownloadWorker.enqueue(appCtx)
            }
          }
          ACTION_CANCEL_TAFSIR -> {
            val store = TafsirDownloadQueueStore.getInstance(appCtx)
            val removed = if (itemId.isNotBlank()) listOfNotNull(store.cancel(itemId)) else store.cancelAll()
            removed.forEach { task ->
              TafsirRegistryRepository.cleanupPartFilesForSlug(appCtx, task.edition.slug)
            }
            if (!store.hasRunnableTasks()) {
              runCatching { WorkManager.getInstance(appCtx).cancelUniqueWork(TafsirDownloadWorker.UNIQUE_WORK_NAME) }
              DownloadNotificationHelper.cancelTafsirNotification(appCtx)
            }
          }

          ACTION_PAUSE_MUSHAF -> {
            val store = MushafContentDownloadStore.getInstance(appCtx)
            val pausedTask = if (itemId.isNotBlank()) store.pause(itemId) else {
              store.pauseAllActive()
              null
            }
            if (!store.hasRunnableTasks()) {
              runCatching { WorkManager.getInstance(appCtx).cancelUniqueWork(MushafContentDownloadWorker.UNIQUE_WORK_NAME) }
              if (pausedTask != null) {
                DownloadNotificationHelper.notifyMushafUpdate(
                  context = appCtx,
                  mushafId = pausedTask.id,
                  title = pausedTask.displayName,
                  progressPercent = pausedTask.progressPercent,
                  detailText = "تم إيقاف التحميل مؤقتاً",
                  waitingForNetwork = false,
                  paused = true,
                )
              } else {
                DownloadNotificationHelper.cancelMushafNotification(appCtx)
              }
            }
          }
          ACTION_RESUME_MUSHAF -> {
            val store = MushafContentDownloadStore.getInstance(appCtx)
            if (itemId.isNotBlank()) store.resume(itemId) else store.resumeAllPaused()
            if (store.hasRunnableTasks()) {
              MushafContentDownloadWorker.enqueue(appCtx)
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
              runCatching { WorkManager.getInstance(appCtx).cancelUniqueWork(MushafContentDownloadWorker.UNIQUE_WORK_NAME) }
              DownloadNotificationHelper.cancelMushafNotification(appCtx)
            }
          }

          ACTION_PAUSE_AUDIO -> {
            AudioDownloadManager.getInstance(appCtx).pauseAll()
            runCatching { WorkManager.getInstance(appCtx).cancelUniqueWork(AudioQueueResumeWorker.UNIQUE_WORK_NAME) }
          }
          ACTION_RESUME_AUDIO -> {
            AudioDownloadManager.getInstance(appCtx).resumePaused()
          }
          ACTION_CANCEL_AUDIO -> {
            AudioDownloadManager.getInstance(appCtx).cancelAll()
            runCatching { WorkManager.getInstance(appCtx).cancelUniqueWork(AudioQueueResumeWorker.UNIQUE_WORK_NAME) }
          }

          ACTION_PAUSE_UPDATE -> {
            val store = AppUpdateDownloadStore.getInstance(appCtx)
            val paused = store.pause()
            runCatching { WorkManager.getInstance(appCtx).cancelUniqueWork(AppUpdateDownloadWorker.UNIQUE_WORK_NAME) }
            if (paused != null) {
              DownloadNotificationHelper.notifyAppUpdateProgress(
                context = appCtx,
                title = "تحديث قبسات (${paused.fileName})",
                progressPercent = paused.progressPercent,
                downloadedBytes = paused.downloadedBytes,
                totalBytes = paused.totalBytes,
                waitingForNetwork = false,
                paused = true,
              )
            } else {
              DownloadNotificationHelper.cancelAppUpdateNotification(appCtx)
            }
          }
          ACTION_RESUME_UPDATE -> {
            val store = AppUpdateDownloadStore.getInstance(appCtx)
            store.resume()
            if (store.hasRunnableTask()) {
              AppUpdateDownloadWorker.enqueue(appCtx)
            }
          }
          ACTION_CANCEL_UPDATE -> {
            val store = AppUpdateDownloadStore.getInstance(appCtx)
            store.clear()
            AppUpdateDownloadWorker.cleanupPartFiles(appCtx)
            runCatching { WorkManager.getInstance(appCtx).cancelUniqueWork(AppUpdateDownloadWorker.UNIQUE_WORK_NAME) }
            DownloadNotificationHelper.cancelAppUpdateNotification(appCtx)
          }

          ACTION_PAUSE_SETUP -> {
            val store = InitialMushafSetupStore.getInstance(appCtx)
            val paused = store.pause()
            runCatching { WorkManager.getInstance(appCtx).cancelUniqueWork(InitialMushafSetupWorker.UNIQUE_WORK_NAME) }
            if (paused != null) {
              DownloadNotificationHelper.notifySetupUpdate(
                context = appCtx,
                progressPercent = paused.overallPercent,
                detailText = "تم إيقاف التحميل مؤقتاً",
                waitingForNetwork = false,
                paused = true,
              )
            } else {
              DownloadNotificationHelper.cancelSetupNotification(appCtx)
            }
          }
          ACTION_RESUME_SETUP -> {
            val store = InitialMushafSetupStore.getInstance(appCtx)
            store.resume()
            if (store.hasRunnableTask()) {
              InitialMushafSetupWorker.enqueue(appCtx)
            }
          }
          ACTION_CANCEL_SETUP -> {
            val store = InitialMushafSetupStore.getInstance(appCtx)
            store.clear()
            runCatching { WorkManager.getInstance(appCtx).cancelUniqueWork(InitialMushafSetupWorker.UNIQUE_WORK_NAME) }
            DownloadNotificationHelper.cancelSetupNotification(appCtx)
          }

          ACTION_PAUSE_ADHAN_ASSET -> {
            val store = AdhanAssetDownloadStore.getInstance(appCtx)
            val paused = if (itemId.isNotBlank()) store.pause(itemId) else {
              store.pauseAllActive()
              null
            }
            if (!store.hasRunnableTasks()) {
              runCatching { WorkManager.getInstance(appCtx).cancelUniqueWork(AdhanAssetDownloadWorker.UNIQUE_WORK_NAME) }
              if (paused != null) {
                DownloadNotificationHelper.notifyAdhanAssetUpdate(
                  context = appCtx,
                  itemId = paused.id,
                  title = paused.displayName,
                  progressPercent = paused.progressPercent,
                  downloadedBytes = paused.downloadedBytes,
                  totalBytes = paused.totalBytes,
                  waitingForNetwork = false,
                  paused = true,
                )
              } else {
                DownloadNotificationHelper.cancelAdhanAssetNotification(appCtx)
              }
            }
          }
          ACTION_RESUME_ADHAN_ASSET -> {
            val store = AdhanAssetDownloadStore.getInstance(appCtx)
            if (itemId.isNotBlank()) store.resume(itemId) else store.resumeAllPaused()
            if (store.hasRunnableTasks()) {
              AdhanAssetDownloadWorker.enqueue(appCtx)
            }
          }
          ACTION_CANCEL_ADHAN_ASSET -> {
            val store = AdhanAssetDownloadStore.getInstance(appCtx)
            val removed = if (itemId.isNotBlank()) listOfNotNull(store.cancel(itemId)) else store.cancelAll()
            removed.forEach { task ->
              AdhanAssetDownloadWorker.cleanupPartFiles(appCtx, task)
            }
            if (!store.hasRunnableTasks()) {
              runCatching { WorkManager.getInstance(appCtx).cancelUniqueWork(AdhanAssetDownloadWorker.UNIQUE_WORK_NAME) }
              DownloadNotificationHelper.cancelAdhanAssetNotification(appCtx)
            }
          }

          ACTION_PAUSE_ALL_UNIFIED -> {
            val store = UnifiedDownloadQueueStore.getInstance(appCtx)
            store.pauseAll()
            runCatching { WorkManager.getInstance(appCtx).cancelUniqueWork(UnifiedDownloadWorker.UNIQUE_WORK_NAME) }
            runCatching { WorkManager.getInstance(appCtx).cancelUniqueWork(UnifiedDownloadWorker.UNIQUE_WIFI_WORK_NAME) }
            val summary = store.summaryState.value
            if (summary.pausedCount > 0) {
              DownloadNotificationHelper.notifyUnifiedQueueProgress(appCtx, summary, paused = true)
            } else {
              DownloadNotificationHelper.cancelUnifiedQueueNotification(appCtx)
            }
          }
          ACTION_RESUME_ALL_UNIFIED -> {
            val store = UnifiedDownloadQueueStore.getInstance(appCtx)
            store.resumeAll()
            UnifiedDownloadWorker.scheduleIfPending(appCtx)
          }
          ACTION_CANCEL_ALL_UNIFIED -> {
            val store = UnifiedDownloadQueueStore.getInstance(appCtx)
            val removed = store.cancelAll()
            removed.forEach { UnifiedDownloadExecutor.cleanupPartFilesForCanceledItem(appCtx, it) }
            runCatching { WorkManager.getInstance(appCtx).cancelUniqueWork(UnifiedDownloadWorker.UNIQUE_WORK_NAME) }
            runCatching { WorkManager.getInstance(appCtx).cancelUniqueWork(UnifiedDownloadWorker.UNIQUE_WIFI_WORK_NAME) }
            DownloadWatchdogWorker.cancel(appCtx)
            DownloadNotificationHelper.cancelUnifiedQueueNotification(appCtx)
          }
          ACTION_RETRY_FAILED_UNIFIED -> {
            val store = UnifiedDownloadQueueStore.getInstance(appCtx)
            store.retryAllFailed()
            UnifiedDownloadWorker.scheduleIfPending(appCtx)
          }
        }
      } catch (e: CancellationException) {
        throw e
      } catch (t: Throwable) {
        runCatching { StartupStabilityManager.recordCrash(appCtx, Thread.currentThread().name, t) }
      } finally {
        runCatching { pendingResult?.finish() }
      }
    }
  }

  companion object {
    const val EXTRA_ITEM_ID = "item_id"
    const val ACTION_PAUSE_TAFSIR = "com.example.downloads.ACTION_PAUSE_TAFSIR"
    const val ACTION_RESUME_TAFSIR = "com.example.downloads.ACTION_RESUME_TAFSIR"
    const val ACTION_CANCEL_TAFSIR = "com.example.downloads.ACTION_CANCEL_TAFSIR"
    const val ACTION_PAUSE_MUSHAF = "com.example.downloads.ACTION_PAUSE_MUSHAF"
    const val ACTION_RESUME_MUSHAF = "com.example.downloads.ACTION_RESUME_MUSHAF"
    const val ACTION_CANCEL_MUSHAF = "com.example.downloads.ACTION_CANCEL_MUSHAF"
    const val ACTION_PAUSE_AUDIO = "com.example.downloads.ACTION_PAUSE_AUDIO"
    const val ACTION_RESUME_AUDIO = "com.example.downloads.ACTION_RESUME_AUDIO"
    const val ACTION_CANCEL_AUDIO = "com.example.downloads.ACTION_CANCEL_AUDIO"
    const val ACTION_PAUSE_UPDATE = "com.example.downloads.ACTION_PAUSE_UPDATE"
    const val ACTION_RESUME_UPDATE = "com.example.downloads.ACTION_RESUME_UPDATE"
    const val ACTION_CANCEL_UPDATE = "com.example.downloads.ACTION_CANCEL_UPDATE"
    const val ACTION_PAUSE_SETUP = "com.example.downloads.ACTION_PAUSE_SETUP"
    const val ACTION_RESUME_SETUP = "com.example.downloads.ACTION_RESUME_SETUP"
    const val ACTION_CANCEL_SETUP = "com.example.downloads.ACTION_CANCEL_SETUP"
    const val ACTION_PAUSE_ADHAN_ASSET = "com.example.downloads.ACTION_PAUSE_ADHAN_ASSET"
    const val ACTION_RESUME_ADHAN_ASSET = "com.example.downloads.ACTION_RESUME_ADHAN_ASSET"
    const val ACTION_CANCEL_ADHAN_ASSET = "com.example.downloads.ACTION_CANCEL_ADHAN_ASSET"
    const val ACTION_PAUSE_ALL_UNIFIED = "com.example.downloads.ACTION_PAUSE_ALL_UNIFIED"
    const val ACTION_RESUME_ALL_UNIFIED = "com.example.downloads.ACTION_RESUME_ALL_UNIFIED"
    const val ACTION_CANCEL_ALL_UNIFIED = "com.example.downloads.ACTION_CANCEL_ALL_UNIFIED"
    const val ACTION_RETRY_FAILED_UNIFIED = "com.example.downloads.ACTION_RETRY_FAILED_UNIFIED"
  }
}
