package com.example.data.downloads

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.StartupStabilityManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Dedicated BroadcastReceiver for automatic download recovery on:
 * - Device reboot (`BOOT_COMPLETED`, `QUICKBOOT_POWERON`)
 * - App updates (`MY_PACKAGE_REPLACED`)
 * - Storage space becoming available again (`ACTION_DEVICE_STORAGE_OK`)
 * Kept completely separate from `AdhanReceivers.kt`.
 */
class DownloadsRecoveryReceiver : BroadcastReceiver() {
  override fun onReceive(context: Context, intent: Intent?) {
    val action = intent?.action ?: return
    val supported = action == Intent.ACTION_BOOT_COMPLETED ||
      action == "android.intent.action.QUICKBOOT_POWERON" ||
      action == Intent.ACTION_MY_PACKAGE_REPLACED ||
      action == Intent.ACTION_DEVICE_STORAGE_OK
    if (!supported) return

    val pendingResult = goAsync()
    val appCtx = context.applicationContext
    CoroutineScope(Dispatchers.IO).launch {
      try {
        PersistentDownloadsBootScheduler.reschedulePendingDownloads(appCtx)
      } catch (e: CancellationException) {
        throw e
      } catch (t: Throwable) {
        runCatching { StartupStabilityManager.recordCrash(appCtx, Thread.currentThread().name, t) }
      } finally {
        runCatching { pendingResult?.finish() }
      }
    }
  }
}
