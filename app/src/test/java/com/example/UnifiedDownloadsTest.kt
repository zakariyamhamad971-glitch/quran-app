package com.example

import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.data.audio.AudioCacheManager
import com.example.data.audio.ReciterMatchStatus
import com.example.data.audio.VerifiedReciter
import com.example.data.downloads.AdaptiveDownloadController
import com.example.data.downloads.DownloadNotificationHelper
import com.example.data.downloads.DownloadPreferences
import com.example.data.downloads.DownloadSpaceAndPolicyPlanner
import com.example.data.downloads.DownloadWatchdogWorker
import com.example.data.downloads.DownloadsRecoveryReceiver
import com.example.data.downloads.NetworkPolicySnapshot
import com.example.data.downloads.PlannedDownloadCandidate
import com.example.data.downloads.UnifiedDownloadExecutor
import com.example.data.downloads.UnifiedDownloadItem
import com.example.data.downloads.UnifiedDownloadKind
import com.example.data.downloads.UnifiedDownloadPayloadCodec
import com.example.data.downloads.UnifiedDownloadQueueStore
import com.example.data.downloads.UnifiedDownloadStatus
import com.example.data.downloads.UnifiedDownloadWorker
import com.example.data.downloads.UnifiedHttpTransfer
import com.example.data.downloads.UnifiedQueueSummary
import com.example.data.prayer.OnlineAdhanBackgroundOption
import com.example.data.storage.StorageCategory
import com.example.data.storage.StorageTarget
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.nio.file.Files
import java.util.UUID
import java.util.concurrent.Executors

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class UnifiedDownloadsTest {

  private lateinit var context: Context

  @Before
  fun setUp() {
    context = ApplicationProvider.getApplicationContext()
    runCatching {
      WorkManager.initialize(context, Configuration.Builder().build())
    }
    // Ensure singleton unified store is clean before each test
    val store = UnifiedDownloadQueueStore.getInstance(context)
    store.cancelAll()
    store.clearCompleted()
    store.getAllItems().forEach { store.cancelItem(it.id) }
    DownloadPreferences.getInstance(context).setAllowMobileDataDownloads(true)
  }

  @After
  fun tearDown() {
    val store = UnifiedDownloadQueueStore.getInstance(context)
    store.cancelAll()
    store.clearCompleted()
    store.getAllItems().forEach { store.cancelItem(it.id) }
    DownloadWatchdogWorker.cancel(context)
    runCatching { WorkManager.getInstance(context).cancelAllWork() }
  }

  @Test
  fun queueStore_fifoAndAntiStarvationPrioritizeSmallItemBehindHugeBatch() {
    val root = Files.createTempDirectory("unified_fifo_test").toFile()
    try {
      val store = UnifiedDownloadQueueStore(root)
      val huge1 = UnifiedDownloadItem(
        id = "pdf_mushaf:1",
        kind = UnifiedDownloadKind.PDF_MUSHAF,
        titleAr = "مصحف كبير ١",
        expectedBytes = 120L * 1024L * 1024L,
      )
      val huge2 = UnifiedDownloadItem(
        id = "pdf_mushaf:2",
        kind = UnifiedDownloadKind.PDF_MUSHAF,
        titleAr = "مصحف كبير ٢",
        expectedBytes = 90L * 1024L * 1024L,
      )
      val huge3 = UnifiedDownloadItem(
        id = "pdf_mushaf:3",
        kind = UnifiedDownloadKind.PDF_MUSHAF,
        titleAr = "مصحف كبير ٣",
        expectedBytes = 85L * 1024L * 1024L,
      )
      val small = UnifiedDownloadItem(
        id = "adhan_audio:a1",
        kind = UnifiedDownloadKind.ADHAN_AUDIO,
        titleAr = "أذان صغير",
        expectedBytes = 150_000L,
      )

      store.enqueueBatch(listOf(huge1, huge2, huge3, small))
      val batch = store.selectNextDispatchBatch(
        maxSlots = AdaptiveDownloadController.DEFAULT_MAX_CONCURRENCY,
        inFlightIds = emptySet(),
        isOnline = true,
        isUnmeteredWifi = true,
        allowCellularAutoResume = true,
      )

      assertEquals(3, batch.size)
      assertEquals("pdf_mushaf:1", batch[0].id)
      assertEquals("pdf_mushaf:2", batch[1].id)
      assertEquals("adhan_audio:a1", batch[2].id)
    } finally {
      root.deleteRecursively()
    }
  }

  @Test
  fun adaptiveController_degrades3To2To1AndStepsBackUp1To2To3() {
    val controller = AdaptiveDownloadController()
    assertEquals(3, controller.currentConcurrency)
    assertFalse(controller.isDegraded)

    // 1st failure: still 3, backoff 1500ms
    val f1 = controller.recordTransientFailure()
    assertEquals(3, f1.first)
    assertFalse(f1.second)
    assertEquals(1_500L, f1.third)

    // 2nd failure: steps down to 2, backoff 3000ms
    val f2 = controller.recordTransientFailure()
    assertEquals(2, f2.first)
    assertTrue(f2.second)
    assertEquals(3_000L, f2.third)

    // 3rd failure: steps down to 1, backoff 6000ms
    val f3 = controller.recordTransientFailure()
    assertEquals(1, f3.first)
    assertTrue(f3.second)
    assertEquals(6_000L, f3.third)

    // 4th failure: stays clamped at min 1, backoff keeps growing exponentially
    val f4 = controller.recordTransientFailure()
    assertEquals(1, f4.first)
    assertEquals(12_000L, f4.third)

    // 3 consecutive successes -> steps up 1 -> 2
    assertEquals(1, controller.recordSuccess().first)
    assertEquals(1, controller.recordSuccess().first)
    val upTo2 = controller.recordSuccess()
    assertEquals(2, upTo2.first)
    assertTrue(upTo2.second)

    // 3 more consecutive successes -> steps up 2 -> 3
    assertEquals(2, controller.recordSuccess().first)
    assertEquals(2, controller.recordSuccess().first)
    val upTo3 = controller.recordSuccess()
    assertEquals(3, upTo3.first)
    assertFalse(upTo3.second)
  }

  @Test
  fun httpTransfer_sendsRangeAndIfRange_restartsOn200AndResumesOn206() = runBlocking {
    val tempDir = Files.createTempDirectory("unified_http_test").toFile()
    try {
      val payload = ByteArray(2048) { idx -> ((idx * 7 + 3) % 251).toByte() }
      val splitAt = 640
      val partFile = File(tempDir, "sample.bin.part")
      val metaFile = File(tempDir, "sample.bin.part.meta")

      // Seed existing partial + matching metadata
      partFile.writeBytes(payload.copyOfRange(0, splitAt))
      metaFile.writeText(
        """{"url":"https://example.invalid/file.bin","etag":"\"v1-tag\"","lastModified":"Wed, 01 Jan 2025 00:00:00 GMT"}""",
        Charsets.UTF_8,
      )

      var sentRange: String? = null
      var sentIfRange: String? = null
      val client206 = OkHttpClient.Builder()
        .addInterceptor { chain ->
          val req = chain.request()
          sentRange = req.header("Range")
          sentIfRange = req.header("If-Range")
          Response.Builder()
            .request(req)
            .protocol(Protocol.HTTP_1_1)
            .code(206)
            .message("Partial Content")
            .header("Content-Range", "bytes $splitAt-${payload.size - 1}/${payload.size}")
            .header("ETag", "\"v1-tag\"")
            .body(payload.copyOfRange(splitAt, payload.size).toResponseBody("application/octet-stream".toMediaType()))
            .build()
        }
        .build()

      val res206 = UnifiedHttpTransfer.downloadToPartFile(
        url = "https://example.invalid/file.bin",
        partFile = partFile,
        httpClient = client206,
      )
      assertEquals("bytes=$splitAt-", sentRange)
      assertEquals("\"v1-tag\"", sentIfRange)
      assertEquals(payload.size.toLong(), res206.totalBytes)
      assertTrue(payload.contentEquals(partFile.readBytes()))

      // Now test server changing content & returning 200 OK instead of 206 -> restarts that file cleanly from byte 0
      val newPayload = ByteArray(1024) { idx -> ((idx + 11) % 200).toByte() }
      partFile.writeBytes(ByteArray(300) { 99 })
      metaFile.writeText(
        """{"url":"https://example.invalid/file2.bin","etag":"\"old-etag\"","lastModified":""}""",
        Charsets.UTF_8,
      )

      var sawIfRangeForFile2: String? = null
      val client200 = OkHttpClient.Builder()
        .addInterceptor { chain ->
          val req = chain.request()
          sawIfRangeForFile2 = req.header("If-Range")
          Response.Builder()
            .request(req)
            .protocol(Protocol.HTTP_1_1)
            .code(200)
            .message("OK")
            .header("ETag", "\"new-etag\"")
            .body(newPayload.toResponseBody("application/octet-stream".toMediaType()))
            .build()
        }
        .build()

      val res200 = UnifiedHttpTransfer.downloadToPartFile(
        url = "https://example.invalid/file2.bin",
        partFile = partFile,
        httpClient = client200,
      )
      assertEquals("\"old-etag\"", sawIfRangeForFile2)
      assertEquals(newPayload.size.toLong(), res200.totalBytes)
      assertEquals("\"new-etag\"", res200.etag)
      assertTrue(newPayload.contentEquals(partFile.readBytes()))
    } finally {
      tempDir.deleteRecursively()
    }
  }

  @Test
  fun wholeReciterExecution_tracksAggregatedSubItemsAndResumesSkippingCachedSurahs() = runBlocking {
    val root = Files.createTempDirectory("unified_reciter_exec").toFile()
    val cacheManager = AudioCacheManager.getInstance(context)
    cacheManager.getAudioRootDir().deleteRecursively()
    cacheManager.refreshDownloadedKeys(force = true)

    try {
      val store = UnifiedDownloadQueueStore(root)
      val reciter = VerifiedReciter(
        orderIndex = 1,
        requestedName = "الشيخ تجريبي",
        reciterId = 55,
        displayName = "الشيخ تجريبي",
        moshafId = 1,
        moshafName = "حفص",
        serverUrl = "https://example.invalid/reciter/",
        availableSurahs = setOf(1, 2, 3),
        status = ReciterMatchStatus.VERIFIED,
        statusNote = "",
        riwayaName = "حفص عن عاصم",
        riwayaId = 1,
        hasAyahTiming = false,
      )

      // Pre-cache valid surah 1 (> 1024 bytes minimum MP3 threshold in AudioCacheManager)
      val preCached = cacheManager.audioFile(reciter.key, 1)
      preCached.parentFile?.mkdirs()
      preCached.writeBytes(ByteArray(2048) { 5 })
      cacheManager.refreshDownloadedKeys(force = true)

      val item = UnifiedDownloadPayloadCodec.buildReciterItem(reciter, StorageTarget.INTERNAL_DEFAULT)
      store.enqueueBatch(listOf(item))
      val running = store.markRunning(item.id)!!

      val requestedUrls = mutableListOf<String>()
      val mp3Bytes = ByteArray(2048) { idx -> (idx % 120 + 1).toByte() }
      val httpClient = OkHttpClient.Builder()
        .addInterceptor { chain ->
          val req = chain.request()
          synchronized(requestedUrls) { requestedUrls += req.url.toString() }
          Response.Builder()
            .request(req)
            .protocol(Protocol.HTTP_1_1)
            .code(200)
            .message("OK")
            .body(mp3Bytes.toResponseBody("audio/mpeg".toMediaType()))
            .build()
        }
        .build()

      val executor = UnifiedDownloadExecutor(context, store)
      executor.executeItem(running, httpClient, isWorkerStopped = { false })

      val completed = store.getItem(item.id)!!
      assertEquals(UnifiedDownloadStatus.COMPLETED, completed.status)
      assertEquals(3, completed.completedSubItems)
      assertEquals(3, completed.totalSubItems)
      assertTrue(completed.completedSubKeys.containsAll(setOf("1", "2", "3")))
      assertEquals(6144L, completed.downloadedBytes)

      // Surah 1 was skipped; only surahs 2 and 3 hit the network (each may make HEAD probe + GET)
      assertFalse(requestedUrls.any { it.endsWith("/001.mp3") })
      assertEquals(
        setOf("https://example.invalid/reciter/002.mp3", "https://example.invalid/reciter/003.mp3"),
        requestedUrls.toSet(),
      )
    } finally {
      cacheManager.getAudioRootDir().deleteRecursively()
      root.deleteRecursively()
    }
  }

  @Test
  fun isolatedPermanentFailure_marksFailedWithoutBreakingSiblingItems() = runBlocking {
    val root = Files.createTempDirectory("unified_isolation_test").toFile()
    val bgDir = File(context.filesDir, "adhan_bg")
    bgDir.deleteRecursively()
    try {
      val store = UnifiedDownloadQueueStore(root)
      val goodOption = OnlineAdhanBackgroundOption(
        id = "bg_ok",
        titleAr = "مسجد صالح",
        thumbUrl = "https://example.invalid/ok.jpg",
        fullUrl = "https://example.invalid/ok_full.jpg",
        attribution = "Wiki",
      )
      val badOption = OnlineAdhanBackgroundOption(
        id = "bg_missing",
        titleAr = "مسجد مفقود",
        thumbUrl = "https://example.invalid/missing.jpg",
        fullUrl = "https://example.invalid/missing_full.jpg",
        attribution = "Wiki",
      )
      val goodItem = UnifiedDownloadPayloadCodec.buildAdhanBackgroundItem(goodOption)
      val badItem = UnifiedDownloadPayloadCodec.buildAdhanBackgroundItem(badOption)
      store.enqueueBatch(listOf(badItem, goodItem))

      val jpegBytes = ByteArray(1536) { 42 }
      val client = OkHttpClient.Builder()
        .addInterceptor { chain ->
          val req = chain.request()
          if (req.url.toString().contains("missing")) {
            Response.Builder()
              .request(req)
              .protocol(Protocol.HTTP_1_1)
              .code(404)
              .message("Not Found")
              .body(ByteArray(0).toResponseBody(null))
              .build()
          } else {
            Response.Builder()
              .request(req)
              .protocol(Protocol.HTTP_1_1)
              .code(200)
              .message("OK")
              .body(jpegBytes.toResponseBody("image/jpeg".toMediaType()))
              .build()
          }
        }
        .build()

      val executor = UnifiedDownloadExecutor(context, store)

      // Execute bad item -> throws permanent 404, store marks only badItem as FAILED
      val runBad = store.markRunning(badItem.id)!!
      val badErr = runCatching { executor.executeItem(runBad, client) { false } }.exceptionOrNull()
      assertNotNull(badErr)
      assertTrue(UnifiedDownloadExecutor.isPermanentFailure(badErr!!))
      store.markFailed(badItem.id, "غير متوفر (404)")

      // Sibling item still executes & completes independently
      val runGood = store.markRunning(goodItem.id)!!
      executor.executeItem(runGood, client) { false }

      assertEquals(UnifiedDownloadStatus.FAILED, store.getItem(badItem.id)?.status)
      assertEquals(UnifiedDownloadStatus.COMPLETED, store.getItem(goodItem.id)?.status)
    } finally {
      bgDir.deleteRecursively()
      root.deleteRecursively()
    }
  }

  @Test
  fun transientNetworkFailure_transitionsToWaitingForNetworkAndAutoPromotesToQueued() = runBlocking {
    val root = Files.createTempDirectory("unified_transient_test").toFile()
    try {
      val store = UnifiedDownloadQueueStore(root)
      val opt = OnlineAdhanBackgroundOption(
        id = "bg_flaky",
        titleAr = "مسجد متقطع",
        thumbUrl = "https://example.invalid/flaky.jpg",
        fullUrl = "https://example.invalid/flaky_full.jpg",
        attribution = "Wiki",
      )
      val item = UnifiedDownloadPayloadCodec.buildAdhanBackgroundItem(opt)
      store.enqueueBatch(listOf(item))
      val running = store.markRunning(item.id)!!

      val offlineClient = OkHttpClient.Builder()
        .addInterceptor { _ -> throw UnknownHostException("network lost") }
        .build()
      val executor = UnifiedDownloadExecutor(context, store)

      val err = runCatching { executor.executeItem(running, offlineClient) { false } }.exceptionOrNull()
      assertNotNull(err)
      assertTrue(UnifiedDownloadExecutor.isTransientNetworkFailure(err!!))
      assertFalse(UnifiedDownloadExecutor.isPermanentFailure(err))

      store.markWaitingForNetwork(item.id)
      val waiting = store.getItem(item.id)!!
      assertEquals(UnifiedDownloadStatus.WAITING_FOR_NETWORK, waiting.status)
      assertEquals(1, waiting.retryCount)
      assertTrue(store.hasUnfinishedWork())

      // Connectivity restored -> promote back to QUEUED
      assertTrue(store.promoteWaitingForNetworkToQueued())
      assertEquals(UnifiedDownloadStatus.QUEUED, store.getItem(item.id)?.status)
    } finally {
      root.deleteRecursively()
    }
  }

  @Test
  fun spaceAndPolicyPlanner_computesSubsetFitAndEnforcesCellular200MbPolicy() = runBlocking {
    val c1 = PlannedDownloadCandidate("id_1", "مصحف ١", knownBytes = 40L * 1024L * 1024L, category = StorageCategory.PDF_MUSHAFS)
    val c2 = PlannedDownloadCandidate("id_2", "مصحف ٢", knownBytes = 50L * 1024L * 1024L, category = StorageCategory.PDF_MUSHAFS)
    val c3 = PlannedDownloadCandidate("id_3", "مصحف ٣", knownBytes = 150L * 1024L * 1024L, category = StorageCategory.PDF_MUSHAFS)

    // Free = 100 MB (minus 4 MB headroom = 96 MB -> c1 + c2 = 90 MB fit, c3 = 150 MB exceeds)
    val spacePlan = DownloadSpaceAndPolicyPlanner.evaluateSpaceFit(
      candidates = listOf(c1, c2, c3),
      freeBytes = 100L * 1024L * 1024L,
    )
    assertTrue(spacePlan.storageAvailable)
    assertTrue(spacePlan.hasInsufficientSpace)
    assertEquals(listOf("id_1", "id_2"), spacePlan.fittingIds)
    assertEquals(listOf("id_3"), spacePlan.exceedingIds)

    // Unknown sizes never invented
    assertEquals(
      "الحجم غير معروف",
      DownloadSpaceAndPolicyPlanner.formatSelectionSizeLabel(listOf(-1L, -1L)),
    )

    // Cellular > 200 MB warning check with default allowMobileData = true
    val prefs = DownloadPreferences.getInstance(context)
    prefs.setAllowMobileDataDownloads(true)
    val decision = DownloadSpaceAndPolicyPlanner.planSpaceAndPolicy(
      context = context,
      candidates = listOf(c1, c2, c3), // 240 MB total > 200 MB
      downloadPreferences = prefs,
      networkOverride = NetworkPolicySnapshot(isOnline = true, isUnmeteredWifi = false),
    )
    assertTrue(decision.allowMobileDataSetting)
    assertFalse(decision.mobileDataDisabledOnCellular)
    assertTrue(decision.requiresMeteredConfirmation)

    // When mobile data setting is toggled OFF, metered connections flag mobileDataDisabledOnCellular
    prefs.setAllowMobileDataDownloads(false)
    val blockedDecision = DownloadSpaceAndPolicyPlanner.planSpaceAndPolicy(
      context = context,
      candidates = listOf(c1),
      downloadPreferences = prefs,
      networkOverride = NetworkPolicySnapshot(isOnline = true, isUnmeteredWifi = false),
    )
    assertTrue(blockedDecision.mobileDataDisabledOnCellular)
    assertTrue(blockedDecision.requiresMeteredConfirmation)
  }

  @Test
  fun queueStore_persistsAcrossRestartAndNormalizesInterruptedRunningToQueued() {
    val root = Files.createTempDirectory("unified_persist_test").toFile()
    try {
      val store1 = UnifiedDownloadQueueStore(root)
      val item1 = UnifiedDownloadItem(
        id = "tafsir:ar-saadi",
        kind = UnifiedDownloadKind.TAFSIR,
        titleAr = "تفسير السعدي",
        expectedBytes = -1L,
        totalSubItems = 114,
      )
      val item2 = UnifiedDownloadItem(
        id = "adhan_audio:rec_2",
        kind = UnifiedDownloadKind.ADHAN_AUDIO,
        titleAr = "أذان الحرم",
        expectedBytes = 320_000L,
      )
      store1.enqueueBatch(listOf(item1, item2))
      store1.markRunning(item1.id)
      store1.updateProgress(
        id = item1.id,
        downloadedBytes = 12_345L,
        completedSubItems = 18,
        totalSubItems = 114,
        completedSubKeys = (1..18).map { it.toString() }.toSet(),
        forcePersist = true,
      )
      store1.pauseItem(item2.id)

      // Recreate fresh store instance pointing to same root (simulates reboot / process death / update)
      val store2 = UnifiedDownloadQueueStore(root)
      val restored1 = store2.getItem(item1.id)!!
      val restored2 = store2.getItem(item2.id)!!

      // Interrupted DOWNLOADING item must normalize to QUEUED with all progress preserved
      assertEquals(UnifiedDownloadStatus.QUEUED, restored1.status)
      assertEquals(12_345L, restored1.downloadedBytes)
      assertEquals(18, restored1.completedSubItems)
      assertEquals(18, restored1.completedSubKeys.size)

      // Explicitly PAUSED item remains PAUSED
      assertEquals(UnifiedDownloadStatus.PAUSED, restored2.status)
      assertTrue(store2.hasUnfinishedWork())
    } finally {
      root.deleteRecursively()
    }
  }

  @Test
  fun recoveryReceiver_schedulesUnifiedWorkOnBootPackageReplacedAndStorageOk() {
    val store = UnifiedDownloadQueueStore.getInstance(context)
    store.enqueueBatch(
      listOf(
        UnifiedDownloadItem(
          id = "adhan_bg:recovery_test",
          kind = UnifiedDownloadKind.ADHAN_BACKGROUND,
          titleAr = "خلفية استرداد",
        ),
      ),
    )

    val receiver = DownloadsRecoveryReceiver()
    listOf(
      Intent.ACTION_BOOT_COMPLETED,
      Intent.ACTION_MY_PACKAGE_REPLACED,
      Intent.ACTION_DEVICE_STORAGE_OK,
    ).forEach { actionName ->
      WorkManager.getInstance(context).cancelAllWork().result.get()
      receiver.onReceive(context, Intent(actionName))
      // Allow goAsync background coroutine a brief window to enqueue work
      val deadline = System.currentTimeMillis() + 3_000L
      var found = false
      while (System.currentTimeMillis() < deadline && !found) {
        val unifiedInfos = WorkManager.getInstance(context)
          .getWorkInfosForUniqueWork(UnifiedDownloadWorker.UNIQUE_WORK_NAME)
          .get()
        val watchdogInfos = WorkManager.getInstance(context)
          .getWorkInfosForUniqueWork(DownloadWatchdogWorker.UNIQUE_WATCHDOG_NAME)
          .get()
        if (unifiedInfos.isNotEmpty() || watchdogInfos.isNotEmpty()) {
          found = true
        } else {
          Thread.sleep(25L)
        }
      }
      assertTrue("Expected WorkManager rescheduling on $actionName", found)
    }
  }

  @Test
  fun watchdogWorker_reschedulesPendingWorkAndCancelsWatchdogWhenQueueEmpty() = runBlocking {
    val store = UnifiedDownloadQueueStore.getInstance(context)
    val item = UnifiedDownloadItem(
      id = "adhan_bg:watchdog_test",
      kind = UnifiedDownloadKind.ADHAN_BACKGROUND,
      titleAr = "خلفية المراقبة",
    )
    store.enqueueBatch(listOf(item))

    // Construct DownloadWatchdogWorker via Configuration's WorkerFactory
    val workerFactory = WorkManager.getInstance(context).configuration.workerFactory
    val params = WorkerParameters(
      UUID.randomUUID(),
      androidx.work.Data.EMPTY,
      emptyList(),
      WorkerParameters.RuntimeExtras(),
      1,
      0,
      Executors.newSingleThreadExecutor(),
      kotlinx.coroutines.Dispatchers.Default,
      androidx.work.impl.utils.taskexecutor.WorkManagerTaskExecutor(Executors.newSingleThreadExecutor()),
      workerFactory,
      object : androidx.work.ProgressUpdater {
        override fun updateProgress(context: Context, id: UUID, data: androidx.work.Data) =
          androidx.work.impl.utils.futures.SettableFuture.create<Void?>().apply { set(null) }
      },
      object : androidx.work.ForegroundUpdater {
        override fun setForegroundAsync(context: Context, id: UUID, foregroundInfo: androidx.work.ForegroundInfo) =
          androidx.work.impl.utils.futures.SettableFuture.create<Void?>().apply { set(null) }
      },
    )

    val worker = DownloadWatchdogWorker(context, params)
    val res1 = worker.doWork()
    assertEquals(androidx.work.ListenableWorker.Result.success(), res1)

    val scheduledInfos = WorkManager.getInstance(context)
      .getWorkInfosForUniqueWork(UnifiedDownloadWorker.UNIQUE_WORK_NAME)
      .get()
    assertTrue(scheduledInfos.any { it.state == WorkInfo.State.ENQUEUED || it.state == WorkInfo.State.RUNNING })

    // Clear queue -> watchdog cancels itself cleanly
    store.cancelItem(item.id)
    val res2 = worker.doWork()
    assertEquals(androidx.work.ListenableWorker.Result.success(), res2)
    val watchdogAfterClear = WorkManager.getInstance(context)
      .getWorkInfosForUniqueWork(DownloadWatchdogWorker.UNIQUE_WATCHDOG_NAME)
      .get()
    assertTrue(watchdogAfterClear.isEmpty() || watchdogAfterClear.all { it.state == WorkInfo.State.CANCELLED })
  }

  @Test
  fun unifiedNotifications_buildProgressWithCountAndSummaryCompletionNotification() {
    val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    val summary = UnifiedQueueSummary(
      totalCount = 5,
      activeCount = 2,
      queuedCount = 1,
      completedCount = 2,
      totalInBatchCount = 5,
      currentDisplayIndex = 3,
      overallPercent = 48,
      totalSpeedBytesPerSec = 512_000L,
      currentForegroundTitle = "مصحف حفص",
    )

    val fgInfo = DownloadNotificationHelper.createUnifiedQueueForegroundInfo(context, summary)
    val notif = fgInfo.notification
    assertEquals(DownloadNotificationHelper.UNIFIED_QUEUE_NOTIFICATION_ID, fgInfo.notificationId)
    assertEquals("تحميل 3 من 5", notif.extras.getString(Notification.EXTRA_TITLE))
    val text = notif.extras.getString(Notification.EXTRA_TEXT).orEmpty()
    assertTrue(text.contains("مصحف حفص"))
    assertTrue(text.contains("48%"))
    assertEquals("إيقاف الكل", notif.actions[0].title.toString())
    assertEquals("إلغاء الكل", notif.actions[1].title.toString())

    val unifiedDestination = shadowOf(notif.contentIntent).savedIntent
    assertEquals(
      MainActivity.DEST_DOWNLOADS_MANAGER,
      unifiedDestination.getStringExtra(MainActivity.EXTRA_APP_DESTINATION),
    )

    DownloadNotificationHelper.showUnifiedQueueSummaryCompletion(
      context = context,
      completedCount = 4,
      failedCount = 1,
    )
    val postedSummary = shadowOf(nm).getNotification(DownloadNotificationHelper.UNIFIED_COMPLETE_NOTIFICATION_ID)
    assertNotNull(postedSummary)
    assertEquals("اكتمل التحميل", postedSummary!!.extras.getString(Notification.EXTRA_TITLE))
    val summaryText = postedSummary.extras.getString(Notification.EXTRA_TEXT).orEmpty()
    assertTrue(summaryText.contains("4"))
    assertTrue(summaryText.contains("1"))
  }

  @Test
  fun executionTimeoutOrServerError_detectedAsTransientNeverPermanent() {
    assertTrue(UnifiedDownloadExecutor.isTransientNetworkFailure(SocketTimeoutException("timed out")))
    assertTrue(UnifiedDownloadExecutor.isTransientNetworkFailure(IOException("HTTP 503")))
    assertFalse(UnifiedDownloadExecutor.isPermanentFailure(SocketTimeoutException("timed out")))
  }
}
