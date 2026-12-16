package com.example.data.downloads

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import com.example.data.audio.AudioDownloadManager
import com.example.update.AppUpdateDownloadStore
import com.example.update.AppUpdateDownloadWorker
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Ensures any persisted, non-paused downloads resume automatically after app launch,
 * package replacement, device reboot, or network/Wi-Fi recovery.
 */
object PersistentDownloadsBootScheduler {
  private val callbackRegistered = AtomicBoolean(false)

  fun reschedulePendingDownloads(context: Context) {
    val appCtx = context.applicationContext

    runCatching {
      val unifiedStore = UnifiedDownloadQueueStore.getInstance(appCtx)
      val net = DownloadPreferences.inspectNetwork(appCtx)
      if (net.isOnline) {
        unifiedStore.promoteWaitingForNetworkToQueued()
        if (net.isUnmeteredWifi) {
          unifiedStore.promoteWaitingForWifiToQueued()
        }
      }
      if (unifiedStore.hasUnfinishedWork()) {
        UnifiedDownloadWorker.scheduleIfPending(appCtx)
      } else {
        DownloadWatchdogWorker.cancel(appCtx)
      }
    }

    runCatching {
      val tafsirStore = TafsirDownloadQueueStore.getInstance(appCtx)
      if (tafsirStore.hasRunnableTasks()) {
        TafsirDownloadWorker.enqueue(appCtx)
      }
    }
    runCatching {
      val mushafStore = MushafContentDownloadStore.getInstance(appCtx)
      if (mushafStore.hasRunnableTasks()) {
        MushafContentDownloadWorker.enqueue(appCtx)
      }
    }
    runCatching {
      if (AudioDownloadManager.hasPersistedRunnableQueue(appCtx)) {
        AudioQueueResumeWorker.enqueue(appCtx)
      }
    }
    runCatching {
      val updateStore = AppUpdateDownloadStore.getInstance(appCtx)
      if (updateStore.hasRunnableTask()) {
        AppUpdateDownloadWorker.enqueue(appCtx)
      }
    }
    runCatching {
      val setupStore = InitialMushafSetupStore.getInstance(appCtx)
      if (setupStore.hasRunnableTask()) {
        InitialMushafSetupWorker.enqueue(appCtx)
      }
    }
    runCatching {
      val adhanAssetStore = AdhanAssetDownloadStore.getInstance(appCtx)
      if (adhanAssetStore.hasRunnableTasks()) {
        AdhanAssetDownloadWorker.enqueue(appCtx)
      }
    }
  }

  fun registerConnectivityRecoveryCallback(context: Context) {
    if (!callbackRegistered.compareAndSet(false, true)) return
    val appCtx = context.applicationContext
    val cm = appCtx.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
    runCatching {
      cm.registerDefaultNetworkCallback(
        object : ConnectivityManager.NetworkCallback() {
          override fun onAvailable(network: Network) {
            triggerUnifiedRecovery(appCtx)
          }

          override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
            if (networkCapabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) {
              triggerUnifiedRecovery(appCtx)
            }
          }
        },
      )
    }
  }

  private fun triggerUnifiedRecovery(appCtx: Context) {
    val store = UnifiedDownloadQueueStore.getInstance(appCtx)
    if (!store.hasUnfinishedWork()) return
    val net = DownloadPreferences.inspectNetwork(appCtx)
    if (!net.isOnline) return
    store.promoteWaitingForNetworkToQueued()
    if (net.isUnmeteredWifi) {
      store.promoteWaitingForWifiToQueued()
    }
    UnifiedDownloadWorker.scheduleIfPending(appCtx)
  }
}
