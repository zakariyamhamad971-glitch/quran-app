package com.example.data.adhkar

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.R
import com.example.data.prayer.AdhanNotificationHelper
import com.example.data.prayer.PrayerType

object AdhkarNotificationHelper {
  const val CHANNEL_ADHKAR_REMINDERS = "adhkar_reminders_channel"

  const val NOTIFICATION_ID_ADHKAR_MORNING = 2021
  const val NOTIFICATION_ID_ADHKAR_EVENING = 2022
  const val NOTIFICATION_ID_ADHKAR_AFTER_PRAYER = 2023
  const val NOTIFICATION_ID_ADHKAR_SLEEP = 2024

  const val EXTRA_ADHKAR_REMINDER_KIND = "extra_adhkar_reminder_kind"
  const val EXTRA_TRIGGER_EPOCH_MS = "extra_trigger_epoch_ms"
  private const val NOTIFICATION_ACCENT_COLOR = 0xFF0F6B50.toInt()

  fun ensureChannel(context: Context) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
    val nm = context.getSystemService(NotificationManager::class.java) ?: return
    val adhkarChannel = NotificationChannel(
      CHANNEL_ADHKAR_REMINDERS,
      "تنبيهات الأذكار",
      NotificationManager.IMPORTANCE_DEFAULT,
    ).apply {
      description = "تنبيهات أذكار الصباح والمساء والنوم وما بعد الصلاة"
      enableVibration(true)
      lockscreenVisibility = Notification.VISIBILITY_PUBLIC
    }
    nm.createNotificationChannel(adhkarChannel)
  }

  fun showAdhkarReminderNotification(
    context: Context,
    reminderType: AdhkarReminderType,
    categoryId: String,
    prayerType: PrayerType? = null,
  ) {
    if (!AdhanNotificationHelper.canPostNotifications(context)) return
    ensureChannel(context)
    val nm = context.getSystemService(NotificationManager::class.java) ?: return
    val (notifId, reqCode, title, body) = when (reminderType) {
      AdhkarReminderType.MORNING -> listOf(
        NOTIFICATION_ID_ADHKAR_MORNING,
        9411,
        "حان وقت أذكار الصباح",
        "اضغط لفتح أذكار الصباح",
      )
      AdhkarReminderType.EVENING -> listOf(
        NOTIFICATION_ID_ADHKAR_EVENING,
        9412,
        "حان وقت أذكار المساء",
        "اضغط لفتح أذكار المساء",
      )
      AdhkarReminderType.SLEEP -> listOf(
        NOTIFICATION_ID_ADHKAR_SLEEP,
        9414,
        "حان وقت أذكار النوم",
        "اضغط لفتح أذكار النوم",
      )
      AdhkarReminderType.AFTER_PRAYER -> {
        val prayerLabel = prayerType?.arabicName?.let { "صلاة $it" } ?: "الصلاة"
        listOf(
          NOTIFICATION_ID_ADHKAR_AFTER_PRAYER,
          9413,
          "حان وقت الأذكار بعد السلام من $prayerLabel",
          "اضغط لفتح أذكار ما بعد الصلاة",
        )
      }
    }
    val openIntent = Intent(context, MainActivity::class.java).apply {
      flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
      putExtra(MainActivity.EXTRA_APP_DESTINATION, MainActivity.DEST_ADHKAR_CATEGORY)
      putExtra(MainActivity.EXTRA_ADHKAR_CATEGORY_ID, categoryId)
    }
    val contentPi = PendingIntent.getActivity(
      context,
      reqCode as Int,
      openIntent,
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
    val notif = NotificationCompat.Builder(context, CHANNEL_ADHKAR_REMINDERS)
      .setSmallIcon(R.drawable.ic_adhan_notification)
      .setColor(NOTIFICATION_ACCENT_COLOR)
      .setSubText(context.getString(R.string.app_name))
      .setContentTitle(title as String)
      .setContentText(body as String)
      .setDefaults(NotificationCompat.DEFAULT_ALL)
      .setAutoCancel(true)
      .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
      .setContentIntent(contentPi)
      .build()
    runCatching {
      nm.notify(notifId as Int, notif)
    }
  }
}
