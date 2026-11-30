package com.example.data.prayer

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Lightweight foreground service that maintains the persistent prayer countdown notification.
 * Does NOT contain any ticking loop; native Chronometer in RemoteViews handles all live updates.
 */
class PrayerCountdownForegroundService : Service() {
  private val serviceScope = CoroutineScope(Dispatchers.IO + SupervisorJob())

  override fun onBind(intent: Intent?): IBinder? = null

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    val action = intent?.action ?: ACTION_START_OR_UPDATE
    if (action == ACTION_STOP) {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
        stopForeground(STOP_FOREGROUND_REMOVE)
      } else {
        @Suppress("DEPRECATION")
        stopForeground(true)
      }
      stopSelf()
      return START_NOT_STICKY
    }

    val cached = AdhanNotificationHelper.latestCountdownNotification
    if (cached != null) {
      promoteToForeground(cached)
    }

    serviceScope.launch {
      val notification = AdhanNotificationHelper.buildPersistentCountdownNotification(this@PrayerCountdownForegroundService)
      if (notification != null) {
        promoteToForeground(notification)
      } else {
        if (cached != null) {
          if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(STOP_FOREGROUND_REMOVE)
          } else {
            @Suppress("DEPRECATION")
            stopForeground(true)
          }
        }
        stopSelf()
      }
    }

    return START_STICKY
  }

  private fun promoteToForeground(notification: android.app.Notification) {
    try {
      if (Build.VERSION.SDK_INT >= 34) {
        startForeground(
          AdhanNotificationHelper.NOTIFICATION_ID_PRAYER_COUNTDOWN,
          notification,
          ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
        )
      } else {
        startForeground(
          AdhanNotificationHelper.NOTIFICATION_ID_PRAYER_COUNTDOWN,
          notification,
        )
      }
    } catch (_: Exception) {
      // Fallback if background start restriction is encountered
    }
  }

  override fun onDestroy() {
    super.onDestroy()
    serviceScope.cancel()
  }

  companion object {
    const val ACTION_START_OR_UPDATE = "com.example.prayer.START_COUNTDOWN_SERVICE"
    const val ACTION_STOP = "com.example.prayer.STOP_COUNTDOWN_SERVICE"

    fun startOrUpdate(context: Context) {
      val intent = Intent(context, PrayerCountdownForegroundService::class.java).apply {
        action = ACTION_START_OR_UPDATE
      }
      try {
        ContextCompat.startForegroundService(context, intent)
      } catch (_: Exception) {
        // Fallback if background execution is restricted
      }
    }

    fun stop(context: Context) {
      val intent = Intent(context, PrayerCountdownForegroundService::class.java).apply {
        action = ACTION_STOP
      }
      try {
        context.startService(intent)
      } catch (_: Exception) {
      }
    }
  }
}
