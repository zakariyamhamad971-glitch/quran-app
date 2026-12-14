package com.example.data.downloads

import android.content.Context
import com.example.data.audio.AudioDownloadManager

/**
 * Ensures any persisted, non-paused downloads resume automatically after app launch,
 * package replacement, or device reboot.
 */
object PersistentDownloadsBootScheduler {
  fun reschedulePendingDownloads(context: Context) {
    val appCtx = context.applicationContext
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
  }
}
