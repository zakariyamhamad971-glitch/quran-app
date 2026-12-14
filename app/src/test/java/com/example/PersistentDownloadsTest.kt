package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.audio.AudioCacheManager
import com.example.data.audio.AudioDownloadManager
import com.example.data.audio.NetworkMonitor
import com.example.data.audio.ReciterMatchStatus
import com.example.data.audio.SurahDownloadStatus
import com.example.data.audio.VerifiedReciter
import com.example.data.downloads.MushafContentDownloadStore
import com.example.data.downloads.MushafQueueKind
import com.example.data.downloads.TafsirDownloadQueueStore
import com.example.data.downloads.TafsirDownloadWorker
import com.example.data.pdf.PdfMushafEntry
import com.example.data.quran.InsightSourceType
import com.example.data.quran.TafsirEditionInfo
import com.example.data.quran.TafsirRegistryRepository
import com.example.data.storage.StorageTarget
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.nio.file.Files

@RunWith(RobolectricTestRunner::class)
class PersistentDownloadsTest {

  private fun sampleEdition(slug: String = "ar-test-tafsir"): TafsirEditionInfo = TafsirEditionInfo(
    id = slug,
    providerId = "spa5k_tafsir_api",
    slug = slug,
    nameAr = "تفسير تجريبي",
    authorName = "مؤلف",
    languageKey = "arabic",
    languageLabelAr = "العربية",
    type = InsightSourceType.TAFSIR,
    urlPattern = "https://example.invalid/tafsir/{edition}/{surah}.json",
    version = "1.0.0",
    license = "Public",
    attribution = "test",
    sourceName = "test",
  )

  @Test
  fun tafsirQueueStore_persistsAcrossRestartPauseResumeCancelAndNetworkWait() {
    val root = Files.createTempDirectory("tafsir_store_test").toFile()
    try {
      val store1 = TafsirDownloadQueueStore(root)
      val edition = sampleEdition("ar-sample-1")
      store1.enqueueOrResume(
        edition = edition,
        forceUpdateAllSurahs = false,
        target = StorageTarget.INTERNAL_DEFAULT,
        initialCompletedSurahs = 12,
        initialDownloadedBytes = 4096L,
      )
      store1.updateProgress(edition.id, completedSurahs = 45, downloadedBytes = 90000L, persistNow = true)
      store1.pause(edition.id)

      // Recreate store to simulate app close / device reboot
      val store2 = TafsirDownloadQueueStore(root)
      val restoredState = store2.downloadStates.value[edition.id]
      assertNotNull(restoredState)
      assertTrue(restoredState!!.isPaused)
      assertFalse(restoredState.isDownloading)
      assertEquals(45, restoredState.completedSurahs)
      assertEquals(90000L, restoredState.downloadedBytes)
      assertFalse(store2.hasRunnableTasks())

      // Resume -> must keep progress 45 and become runnable again
      store2.enqueueOrResume(
        edition = edition,
        forceUpdateAllSurahs = false,
        target = StorageTarget.INTERNAL_DEFAULT,
      )
      val resumed = store2.downloadStates.value[edition.id]!!
      assertTrue(resumed.isDownloading)
      assertFalse(resumed.isPaused)
      assertEquals(45, resumed.completedSurahs)
      assertTrue(store2.hasRunnableTasks())

      // Network loss -> marks waitingForNetwork cleanly
      store2.markWaitingForNetwork(edition.id, completedSurahs = 46, downloadedBytes = 92000L)
      val waiting = store2.downloadStates.value[edition.id]!!
      assertTrue(waiting.isWaitingForNetwork)
      assertEquals(46, waiting.completedSurahs)

      // Cancel removes task from persisted queue
      store2.cancel(edition.id)
      val store3 = TafsirDownloadQueueStore(root)
      assertNull(store3.downloadStates.value[edition.id])
      assertFalse(store3.hasRunnableTasks())
    } finally {
      root.deleteRecursively()
    }
  }

  @Test
  fun tafsirRangeDownloader_skipsExistingFilesAndResumesPartialViaHttpRange() = runBlocking {
    val ctx = ApplicationProvider.getApplicationContext<Context>()
    val edition = sampleEdition("range-test-edition")
    val editionDir = File(ctx.filesDir, "tafsir_editions/${edition.slug}")
    editionDir.deleteRecursively()
    editionDir.mkdirs()

    val validJson = """{"ayahs":[{"ayah":1,"surah":2,"text":"نص تجريبي"}]}"""
    val partPrefix = validJson.substring(0, 15).toByteArray(Charsets.UTF_8)
    val partRemaining = validJson.substring(15).toByteArray(Charsets.UTF_8)

    // Pre-mark surah 1 and surah 3..114 as already downloaded; leave surah 2 partial (.part)
    for (s in 1..114) {
      if (s == 2) continue
      File(editionDir, "surah_$s.json").writeText("""{"ayahs":[{"ayah":1,"surah":$s,"text":"ok"}]}""")
    }
    val partFile = File(editionDir, "surah_2.json.part")
    partFile.writeBytes(partPrefix)

    val requestedSurahs = mutableListOf<String>()
    var sawExpectedRangeHeader = false

    val client = OkHttpClient.Builder()
      .addInterceptor { chain ->
        val req = chain.request()
        requestedSurahs += req.url.toString()
        val range = req.header("Range")
        if (range == "bytes=${partPrefix.size}-") {
          sawExpectedRangeHeader = true
          Response.Builder()
            .request(req)
            .protocol(Protocol.HTTP_1_1)
            .code(206)
            .message("Partial Content")
            .header("Content-Range", "bytes ${partPrefix.size}-${validJson.length - 1}/${validJson.length}")
            .body(partRemaining.toResponseBody("application/json".toMediaType()))
            .build()
        } else {
          Response.Builder()
            .request(req)
            .protocol(Protocol.HTTP_1_1)
            .code(200)
            .message("OK")
            .body(validJson.toResponseBody("application/json".toMediaType()))
            .build()
        }
      }
      .build()

    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    try {
      val repo = TafsirRegistryRepository(ctx, scope, storageManager = null)
      val store = TafsirDownloadQueueStore.getInstance(ctx)
      val task = store.enqueueOrResume(
        edition = edition,
        forceUpdateAllSurahs = false,
        target = StorageTarget.INTERNAL_DEFAULT,
      )
      var finalCompleted = 0
      repo.executePersistedDownloadTask(
        task = task,
        isStillRunnable = { true },
        onProgress = { c, _, _ -> finalCompleted = c },
        httpClient = client,
      )

      // Must ONLY request surah 2 (never re-download the 113 completed files!)
      assertEquals(1, requestedSurahs.size)
      assertTrue(requestedSurahs.first().endsWith("/2.json"))
      assertTrue("Expected Range header for .part resume", sawExpectedRangeHeader)
      assertEquals(114, finalCompleted)
      assertFalse(partFile.exists())
      assertEquals("نص تجريبي", repo.readAyahTextOffline(edition.slug, 2, 1))
    } finally {
      TafsirDownloadQueueStore.getInstance(ctx).cancel(edition.id)
      scope.cancel()
      editionDir.deleteRecursively()
    }
  }

  @Test
  fun mushafContentDownloadStore_persistsExtendedAndTextTasksAcrossRestart() {
    val root = Files.createTempDirectory("mushaf_store_test").toFile()
    try {
      val store1 = MushafContentDownloadStore(root)
      val entry = PdfMushafEntry(
        id = "21",
        order = 1,
        file = "mushaf21.pdf",
        thumb = "mushaf21.jpg",
        titleAr = "مصحف حفص",
        riwayaAr = "حفص",
        pages = 603,
        sizeMB = 42.0,
        apiRiwayaIds = listOf(1),
      )
      store1.enqueueExtended(entry, StorageTarget.INTERNAL_DEFAULT)
      store1.updateExtendedProgress("21", progressPercent = 58, downloadedBytes = 25_000_000L, totalBytes = 42_000_000L)
      store1.enqueueText("madinah_1421", "مصحف المدينة")
      store1.pause("21")

      val store2 = MushafContentDownloadStore(root)
      val pdfState = store2.pdfTransferStates.value["21"]
      assertNotNull(pdfState)
      assertFalse(pdfState!!.isDownloadingOffline) // paused
      assertEquals(58, pdfState.progressPercent)

      val textTask = store2.nextRunnableTask()
      assertNotNull(textTask)
      assertEquals(MushafQueueKind.TEXT_MUSHAF, textTask!!.kind)
      assertEquals("madinah_1421", textTask.id)
      assertNotNull(store2.pdfTransferStates.value["21"])
    } finally {
      root.deleteRecursively()
    }
  }

  @Test
  fun audioDownloadManager_pauseAllPreservesQueueAndResumesCleanly() = runBlocking {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val cacheManager = AudioCacheManager(context)
    cacheManager.getAudioRootDir().deleteRecursively()
    cacheManager.refreshDownloadedKeys(force = true)

    val netMonitor = object : NetworkMonitor {
      override val isOnline: StateFlow<Boolean> = MutableStateFlow(true)
      override fun currentOnline(): Boolean = true
    }
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    var canComplete = false
    val manager = AudioDownloadManager(
      appContext = context,
      cacheManager = cacheManager,
      networkMonitor = netMonitor,
      scope = scope,
      onStartForegroundService = {},
      downloadExecutor = { item, _ ->
        while (!canComplete) delay(30)
        val f = cacheManager.audioFile(item.reciterKey, item.surahId)
        f.parentFile?.mkdirs()
        f.writeBytes(ByteArray(2048) { 7 })
        cacheManager.refreshDownloadedKeys(force = true)
        Result.success(f)
      },
    )

    try {
      val reciter = VerifiedReciter(
        orderIndex = 1,
        requestedName = "قارئ",
        reciterId = 1,
        displayName = "قارئ",
        moshafId = 1,
        moshafName = "حفص",
        serverUrl = "https://example.invalid/",
        availableSurahs = setOf(1),
        status = ReciterMatchStatus.VERIFIED,
        statusNote = "",
        riwayaName = "حفص",
        riwayaId = 1,
        hasAyahTiming = false,
      )
      manager.enqueueSingleSurah(reciter, 1, "الفاتحة", "https://example.invalid/001.mp3")
      val waitEnqueued = System.currentTimeMillis() + 2_000L
      while (manager.transferStates.value["${reciter.key}_001"] == null && System.currentTimeMillis() < waitEnqueued) {
        delay(20)
      }

      manager.pauseAll()
      val waitPaused = System.currentTimeMillis() + 2_000L
      while (manager.transferStates.value["${reciter.key}_001"]?.status != SurahDownloadStatus.PAUSED_OFFLINE &&
        System.currentTimeMillis() < waitPaused
      ) {
        delay(20)
      }
      assertFalse(AudioDownloadManager.hasPersistedRunnableQueue(context))

      canComplete = true
      manager.resumePaused()
      val waitDone = System.currentTimeMillis() + 3_000L
      while (!cacheManager.isSurahCachedQuick(reciter.key, 1) && System.currentTimeMillis() < waitDone) {
        delay(20)
      }
      assertTrue(cacheManager.isSurahCachedQuick(reciter.key, 1))
    } finally {
      scope.cancel()
      cacheManager.getAudioRootDir().deleteRecursively()
    }
  }

  @Test
  fun workerTransientNetworkDetection_identifiesConnectivityAndTimeoutErrors() {
    assertTrue(TafsirDownloadWorker.isTransientNetworkFailure(UnknownHostException("offline")))
    assertTrue(TafsirDownloadWorker.isTransientNetworkFailure(SocketTimeoutException("timeout")))
    assertFalse(TafsirDownloadWorker.isTransientNetworkFailure(IllegalArgumentException("bad json")))
  }
}
