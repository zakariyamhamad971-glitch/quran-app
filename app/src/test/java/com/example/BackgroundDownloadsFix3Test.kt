package com.example

import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.audio.AudioBatchUiSummary
import com.example.data.audio.AudioDownloadService
import com.example.data.downloads.AdhanAssetDownloadStore
import com.example.data.downloads.AdhanAssetKind
import com.example.data.downloads.DownloadNotificationHelper
import com.example.data.downloads.InitialMushafSetupStore
import com.example.data.downloads.MushafContentDownloadStore
import com.example.data.pdf.PdfMushafEntry
import com.example.data.prayer.AdhanBackgroundRepository
import com.example.data.prayer.AdhanRecordingItem
import com.example.data.prayer.OnlineAdhanBackgroundOption
import com.example.data.storage.StorageTarget
import com.example.update.AppUpdateDownloadStore
import com.example.update.AppUpdateDownloadWorker
import com.example.update.PersistedAppUpdateTask
import kotlinx.coroutines.CancellationException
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
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.nio.file.Files

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class BackgroundDownloadsFix3Test {

  private fun fakeValidZipBytes(totalSize: Int = 2048): ByteArray {
    val bytes = ByteArray(totalSize) { idx -> ((idx % 251) + 1).toByte() }
    bytes[0] = 0x50.toByte()
    bytes[1] = 0x4B.toByte()
    bytes[2] = 0x03.toByte()
    bytes[3] = 0x04.toByte()
    return bytes
  }

  @Test
  fun appUpdateWorker_resumesPartialApkViaHttpRangeAndHandles416Fallback() {
    val updatesDir = Files.createTempDirectory("update_range_test").toFile()
    try {
      val fullApk = fakeValidZipBytes(2048)
      val splitAt = 700
      val targetName = "build-99-qabasat.apk"
      val partFile = File(updatesDir, "$targetName.part")
      partFile.writeBytes(fullApk.copyOfRange(0, splitAt))

      var receivedRange: String? = null
      val rangeClient = OkHttpClient.Builder()
        .addInterceptor { chain ->
          val req = chain.request()
          receivedRange = req.header("Range")
          Response.Builder()
            .request(req)
            .protocol(Protocol.HTTP_1_1)
            .code(206)
            .message("Partial Content")
            .header("Content-Range", "bytes $splitAt-${fullApk.size - 1}/${fullApk.size}")
            .body(fullApk.copyOfRange(splitAt, fullApk.size).toResponseBody("application/vnd.android.package-archive".toMediaType()))
            .build()
        }
        .build()

      val task = PersistedAppUpdateTask(
        remoteBuildNumber = 99,
        apkUrl = "https://example.invalid/qabasat.apk",
        fileName = "qabasat.apk",
        targetFileName = targetName,
      )
      var lastPct = -1
      val result = AppUpdateDownloadWorker.executeDownloadSync(
        updatesDir = updatesDir,
        task = task,
        isStillRunnable = { true },
        onProgress = { _, _, pct -> lastPct = pct },
        httpClient = rangeClient,
        apkValidator = { it.exists() && it.length() == fullApk.size.toLong() },
      )

      assertEquals("bytes=$splitAt-", receivedRange)
      assertEquals(100, lastPct)
      assertTrue(result.exists())
      assertFalse(partFile.exists())
      assertTrue(fullApk.contentEquals(result.readBytes()))

      // Now verify 416 fallback deletes stale oversize .part and retries full download cleanly
      result.delete()
      partFile.writeBytes(ByteArray(5000) { 9 })
      var attemptCount = 0
      val client416 = OkHttpClient.Builder()
        .addInterceptor { chain ->
          val req = chain.request()
          attemptCount++
          if (attemptCount == 1 && req.header("Range") != null) {
            Response.Builder()
              .request(req)
              .protocol(Protocol.HTTP_1_1)
              .code(416)
              .message("Range Not Satisfiable")
              .body(ByteArray(0).toResponseBody(null))
              .build()
          } else {
            Response.Builder()
              .request(req)
              .protocol(Protocol.HTTP_1_1)
              .code(200)
              .message("OK")
              .body(fullApk.toResponseBody("application/vnd.android.package-archive".toMediaType()))
              .build()
          }
        }
        .build()

      val retried = AppUpdateDownloadWorker.executeDownloadSync(
        updatesDir = updatesDir,
        task = task,
        isStillRunnable = { true },
        onProgress = { _, _, _ -> },
        httpClient = client416,
        apkValidator = { it.exists() && it.length() == fullApk.size.toLong() },
      )
      assertEquals(2, attemptCount)
      assertTrue(fullApk.contentEquals(retried.readBytes()))
    } finally {
      updatesDir.deleteRecursively()
    }
  }

  @Test
  fun appUpdateWorker_preservesPartFileWhenPausedOrStopped() {
    val updatesDir = Files.createTempDirectory("update_pause_test").toFile()
    try {
      val payload = fakeValidZipBytes(40_000)
      var calls = 0
      val client = OkHttpClient.Builder()
        .addInterceptor { chain ->
          Response.Builder()
            .request(chain.request())
            .protocol(Protocol.HTTP_1_1)
            .code(200)
            .message("OK")
            .body(payload.toResponseBody("application/octet-stream".toMediaType()))
            .build()
        }
        .build()

      val task = PersistedAppUpdateTask(
        remoteBuildNumber = 100,
        apkUrl = "https://example.invalid/update.apk",
        fileName = "update.apk",
        targetFileName = "build-100-update.apk",
      )

      var caughtCancel = false
      try {
        AppUpdateDownloadWorker.executeDownloadSync(
          updatesDir = updatesDir,
          task = task,
          isStillRunnable = {
            calls++
            calls <= 2 // allow first read chunk, then pause
          },
          onProgress = { _, _, _ -> },
          httpClient = client,
          apkValidator = { true },
        )
      } catch (_: CancellationException) {
        caughtCancel = true
      }

      assertTrue("Expected cancellation when isStillRunnable turns false", caughtCancel)
      val partFile = File(updatesDir, "${task.targetFileName}.part")
      assertTrue("Partial APK must stay preserved on disk for byte-offset resume", partFile.exists() && partFile.length() > 0L)
    } finally {
      updatesDir.deleteRecursively()
    }
  }

  @Test
  fun adhanBackgroundRepository_resumesPartialImageViaHttpRange() = runBlocking {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val bgDir = File(context.filesDir, "adhan_bg")
    bgDir.deleteRecursively()
    bgDir.mkdirs()

    try {
      val fullImg = ByteArray(2048) { idx -> ((idx * 3) % 251).toByte() }
      val prefixLen = 800
      val option = OnlineAdhanBackgroundOption(
        id = "masjid_test",
        titleAr = "مسجد تجريبي",
        thumbUrl = "https://example.invalid/masjid.jpg",
        fullUrl = "https://example.invalid/masjid_full.jpg",
        attribution = "Wikimedia",
      )
      val partFile = File(bgDir, "online_${option.id}.jpg.part")
      partFile.writeBytes(fullImg.copyOfRange(0, prefixLen))

      var rangeHeader: String? = null
      val client = OkHttpClient.Builder()
        .addInterceptor { chain ->
          val req = chain.request()
          rangeHeader = req.header("Range")
          Response.Builder()
            .request(req)
            .protocol(Protocol.HTTP_1_1)
            .code(206)
            .message("Partial Content")
            .header("Content-Range", "bytes $prefixLen-${fullImg.size - 1}/${fullImg.size}")
            .body(fullImg.copyOfRange(prefixLen, fullImg.size).toResponseBody("image/jpeg".toMediaType()))
            .build()
        }
        .build()

      val repo = AdhanBackgroundRepository(context)
      val res = repo.downloadOnlineBackground(
        option = option,
        isStillRunnable = { true },
        httpClient = client,
      )
      assertTrue(res.isSuccess)
      assertEquals("bytes=$prefixLen-", rangeHeader)
      val (path, label) = res.getOrThrow()
      assertEquals("مسجد تجريبي", label)
      val finalFile = File(path)
      assertTrue(finalFile.exists())
      assertFalse(partFile.exists())
      assertTrue(fullImg.contentEquals(finalFile.readBytes()))
    } finally {
      bgDir.deleteRecursively()
    }
  }

  @Test
  fun unifiedNotifications_matchQabasatStyleChannelsActionsAndDeepLinks() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    val appName = context.getString(R.string.app_name)
    assertEquals("قبسات", appName)

    // 1. Tafsir progress + paused + waiting + completed
    val tafsirInfo = DownloadNotificationHelper.createTafsirForegroundInfo(
      context = context,
      editionId = "ar-saadi",
      title = "تفسير السعدي",
      completedSurahs = 30,
      totalSurahs = 114,
      downloadedBytes = 512_000L,
      waitingForNetwork = true,
      paused = false,
    )
    val tafsirNotif = tafsirInfo.notification
    assertEquals(DownloadNotificationHelper.NOTIFICATION_ACCENT_COLOR, tafsirNotif.color)
    assertEquals(Notification.VISIBILITY_PUBLIC, tafsirNotif.visibility)
    assertEquals(appName, tafsirNotif.extras.getString(Notification.EXTRA_SUB_TEXT))
    assertTrue(tafsirNotif.extras.getString(Notification.EXTRA_TEXT).orEmpty().contains("في انتظار الاتصال"))
    assertEquals("إيقاف مؤقت", tafsirNotif.actions[0].title.toString())
    assertEquals("إلغاء", tafsirNotif.actions[1].title.toString())
    val tafsirChannel = nm.getNotificationChannel(DownloadNotificationHelper.CHANNEL_TAFSIR_DOWNLOADS)
    assertNotNull(tafsirChannel)
    assertEquals(NotificationManager.IMPORTANCE_LOW, tafsirChannel.importance)

    // 2. App update completed opens installer deep link with APK path extra + alert channel has sound importance
    val apkPath = "/data/user/0/com.example/files/updates/build-99.apk"
    DownloadNotificationHelper.showAppUpdateCompleted(
      context = context,
      title = "تحديث قبسات جاهز للتثبيت",
      apkPath = apkPath,
    )
    val alertChannel = nm.getNotificationChannel(DownloadNotificationHelper.CHANNEL_DOWNLOAD_ALERTS)
    assertNotNull(alertChannel)
    assertEquals(NotificationManager.IMPORTANCE_DEFAULT, alertChannel.importance)

    val posted = shadowOf(nm).getNotification(DownloadNotificationHelper.APP_UPDATE_COMPLETE_NOTIFICATION_ID)
    assertNotNull(posted)
    assertEquals("اكتمل التحميل", posted!!.extras.getString(Notification.EXTRA_TITLE))
    val launchIntent = shadowOf(posted.contentIntent).savedIntent
    assertEquals(MainActivity.DEST_APP_UPDATE_INSTALL, launchIntent.getStringExtra(MainActivity.EXTRA_APP_DESTINATION))
    assertEquals(apkPath, launchIntent.getStringExtra(MainActivity.EXTRA_UPDATE_APK_PATH))

    // 3. Audio service notification uses unified Qabasat branding + waiting/resume action
    val audioNotif = AudioDownloadService.buildForegroundNotification(
      context = context,
      summary = AudioBatchUiSummary(
        pausedOfflineCount = 1,
        pausedOffline = true,
        currentReciterName = "مشاري العفاسي",
        currentSurahName = "سورة البقرة",
        overallProgressPercent = 42,
      ),
    )
    assertEquals(DownloadNotificationHelper.NOTIFICATION_ACCENT_COLOR, audioNotif.color)
    assertEquals(appName, audioNotif.extras.getString(Notification.EXTRA_SUB_TEXT))
    assertTrue(audioNotif.extras.getString(Notification.EXTRA_TEXT).orEmpty().contains("في انتظار الاتصال"))
    assertEquals("استئناف", audioNotif.actions[0].title.toString())
    assertEquals("إلغاء", audioNotif.actions[1].title.toString())
    val audioTargetIntent = shadowOf(audioNotif.contentIntent).savedIntent
    assertEquals(MainActivity.DEST_RECITER_DOWNLOADS, audioTargetIntent.getStringExtra(MainActivity.EXTRA_APP_DESTINATION))
  }

  @Test
  fun stores_persistAppUpdateAdhanAssetsSetupAndMushafResumeAcrossRestart() {
    val root = Files.createTempDirectory("stores_fix3_test").toFile()
    try {
      // AppUpdateDownloadStore
      val upd1 = AppUpdateDownloadStore(root)
      upd1.enqueue(remoteBuildNumber = 120, apkUrl = "https://example.invalid/u.apk", fileName = "u.apk", targetFileName = "build-120-u.apk")
      upd1.updateProgress(downloadedBytes = 1024L, totalBytes = 4096L, progressPercent = 25, persistNow = true)
      upd1.pause()

      val upd2 = AppUpdateDownloadStore(root)
      assertNotNull(upd2.currentTask())
      assertTrue(upd2.currentTask()!!.paused)
      assertEquals(1024L, upd2.currentTask()!!.downloadedBytes)
      assertFalse(upd2.hasRunnableTask())
      upd2.resume()
      assertTrue(upd2.hasRunnableTask())

      // AdhanAssetDownloadStore
      val adhan1 = AdhanAssetDownloadStore(root)
      val rec = AdhanRecordingItem(
        id = "rec_1",
        fileName = "adhan.mp3",
        arabicTitle = "أذان 1",
        recordingNumber = 1,
        isFajr = false,
        isHq = true,
        countryAr = "مصر",
        placeDetailAr = null,
        sizeBytes = 50000L,
        primaryUrl = "https://example.invalid/adhan.mp3",
        fallbackUrl = "https://example.invalid/adhan.mp3",
      )
      adhan1.enqueueAudio(rec, autoApply = true, targetPrayerName = "الظهر")
      val bg = OnlineAdhanBackgroundOption("mosque1", "المسجد النبوي", "https://example.invalid/t.jpg", "https://example.invalid/f.jpg", "Wiki")
      adhan1.enqueueBackground(bg, autoApply = true)
      adhan1.pause("rec_1")

      val adhan2 = AdhanAssetDownloadStore(root)
      assertEquals(AdhanAssetKind.ADHAN_AUDIO, adhan2.getTask("rec_1")?.kind)
      assertTrue(adhan2.getTask("rec_1")!!.paused)
      assertTrue(adhan2.hasRunnableTasks()) // bg_mosque1 still runnable
      adhan2.resume("rec_1")
      assertFalse(adhan2.getTask("rec_1")!!.paused)

      // InitialMushafSetupStore
      val setup1 = InitialMushafSetupStore(root)
      setup1.enqueue(includeTajweedFallback = true)
      setup1.updateProgress(
        isScanningCache = false,
        madinahCompleted = 400,
        madinahTotal = 1211,
        tajweedCompleted = 100,
        tajweedTotal = 1208,
        persistNow = true,
      )
      setup1.markWaitingForNetwork()

      val setup2 = InitialMushafSetupStore(root)
      assertNotNull(setup2.currentTask())
      assertEquals(400, setup2.currentTask()!!.madinahCompleted)
      assertTrue(setup2.currentTask()!!.waitingForNetwork)
      setup2.markCompleted()
      val setup3 = InitialMushafSetupStore(root)
      assertNull(setup3.currentTask())

      // MushafContentDownloadStore resume
      val mushaf1 = MushafContentDownloadStore(root)
      val entry = PdfMushafEntry("77", 1, "m77.pdf", "m77.jpg", "مصحف", "حفص", 604, 50.0, listOf(1))
      mushaf1.enqueueExtended(entry, StorageTarget.INTERNAL_DEFAULT)
      mushaf1.pause("77")
      assertFalse(mushaf1.hasRunnableTasks())
      val mushaf2 = MushafContentDownloadStore(root)
      assertNotNull(mushaf2.resume("77"))
      assertTrue(mushaf2.hasRunnableTasks())
    } finally {
      root.deleteRecursively()
    }
  }
}
