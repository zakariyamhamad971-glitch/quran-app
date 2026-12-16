package com.example.data.downloads

import android.content.Context
import com.example.data.audio.AudioCacheManager
import com.example.data.audio.AudioRepository
import com.example.data.audio.LowStorageException
import com.example.data.audio.PermanentHttpException
import com.example.data.integrity.VerifiedDiskCache
import com.example.data.pdf.PdfMushafRepository
import com.example.data.prayer.AdhanBackgroundRepository
import com.example.data.prayer.AdhanSoundRepository
import com.example.data.prefs.ReaderPreferences
import com.example.data.quran.MushafDownloadManager
import com.example.data.quran.MushafRegistry
import com.example.data.quran.PageFontManager
import com.example.data.quran.QuranApiClient
import com.example.data.quran.QuranRepository
import com.example.data.quran.TafsirRegistryRepository
import com.example.data.storage.InsufficientStorageSpaceException
import com.example.data.storage.SegmentedHttpStatusException
import com.example.data.storage.StorageCategory
import com.example.data.storage.StorageLocationManager
import com.example.data.storage.StorageUnavailableException
import com.example.widget.PrayerWidgetUpdater
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import java.io.File
import java.io.IOException
import java.io.InterruptedIOException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException

/**
 * Executes a single [UnifiedDownloadItem] of any [UnifiedDownloadKind], reusing existing repositories,
 * persistent `.part` files, and ETag/Last-Modified validation, while reporting speed and byte progress
 * back to [UnifiedDownloadQueueStore].
 */
class UnifiedDownloadExecutor(
  context: Context,
  private val queueStore: UnifiedDownloadQueueStore,
) {
  companion object {
    const val MAX_CHECKSUM_RETRIES = 3

    fun isPermanentFailure(t: Throwable): Boolean {
      var cur: Throwable? = t
      while (cur != null) {
        when (cur) {
          is PermanentHttpException -> if (cur.statusCode in listOf(403, 404, 410)) return true
          is SegmentedHttpStatusException -> if (cur.statusCode in listOf(403, 404, 410)) return true
          is InsufficientStorageSpaceException,
          is LowStorageException -> return true
        }
        val msg = cur.message.orEmpty()
        if (msg.contains("404") || msg.contains("410")) return true
        cur = cur.cause
      }
      return false
    }

    fun isValidationFailure(t: Throwable): Boolean {
      var cur: Throwable? = t
      while (cur != null) {
        if (cur is ChecksumValidationException) return true
        val msg = cur.message.orEmpty()
        if (msg.contains("حجم غير") || msg.contains("سلامة ملف") || msg.contains("غير مكتمل")) return true
        cur = cur.cause
      }
      return false
    }

    fun isTransientNetworkFailure(t: Throwable): Boolean {
      if (isPermanentFailure(t)) return false
      var cur: Throwable? = t
      while (cur != null) {
        when (cur) {
          is UnknownHostException,
          is ConnectException,
          is NoRouteToHostException,
          is SocketTimeoutException,
          is SocketException,
          is InterruptedIOException,
          is SSLException,
          is StorageUnavailableException -> return true
          is SegmentedHttpStatusException -> if (cur.statusCode >= 500 || cur.statusCode == 429) return true
        }
        val msg = cur.message.orEmpty()
        if (msg.contains("HTTP 5") || msg.contains("HTTP 429") || msg.contains("timeout", ignoreCase = true)) {
          return true
        }
        cur = cur.cause
      }
      return false
    }

    fun cleanupPartFilesForCanceledItem(context: Context, item: UnifiedDownloadItem) {
      val appCtx = context.applicationContext
      runCatching {
        when (item.kind) {
          UnifiedDownloadKind.TAFSIR -> {
            val parsed = UnifiedDownloadPayloadCodec.parseTafsirPayload(item.payloadJson)?.first
            TafsirRegistryRepository.cleanupPartFilesForSlug(appCtx, parsed?.slug ?: item.id.removePrefix("tafsir:"))
          }
          UnifiedDownloadKind.PDF_MUSHAF -> {
            val mId = item.id.removePrefix("${UnifiedDownloadKind.PDF_MUSHAF.key}:")
            MushafContentDownloadWorker.cleanupTempForCanceledId(appCtx, mId)
          }
          UnifiedDownloadKind.ADHAN_AUDIO -> {
            val parsed = UnifiedDownloadPayloadCodec.parseAdhanAudioPayload(item.payloadJson)
            if (parsed != null) {
              val repo = AdhanSoundRepository(appCtx)
              val mainF = repo.getLocalMuezzinAudioFile(parsed.first.id)
              File(mainF.parentFile, "${mainF.name}.part").delete()
              UnifiedHttpTransfer.cleanupPartMeta(File(mainF.parentFile, "${mainF.name}.part"))
              parsed.second?.let { fajr ->
                val fFile = repo.getLocalMuezzinAudioFile(fajr.id)
                val pf = File(fFile.parentFile, "${fFile.name}.part")
                pf.delete()
                UnifiedHttpTransfer.cleanupPartMeta(pf)
              }
            }
          }
          UnifiedDownloadKind.ADHAN_BACKGROUND -> {
            val opt = UnifiedDownloadPayloadCodec.parseAdhanBackgroundPayload(item.payloadJson)
            if (opt != null) {
              val pf = File(appCtx.filesDir, "adhan_bg/online_${opt.id}.jpg.part")
              pf.delete()
              UnifiedHttpTransfer.cleanupPartMeta(pf)
            }
          }
          UnifiedDownloadKind.AUDIO_SURAH -> {
            val payload = UnifiedDownloadPayloadCodec.parseAudioSurahPayload(item.payloadJson)
            if (payload != null) {
              val rel = "${payload.reciterKey}/${"%03d".format(payload.surahId)}.mp3"
              val staging = StorageLocationManager.getInstance(appCtx)
                .stagingFileFor(StorageCategory.RECITERS, rel)
              File(staging.parentFile, "${staging.name}.part").delete()
              File(staging.parentFile, "${staging.name}.part.meta").delete()
              File(staging.parentFile, "${staging.name}.segs").deleteRecursively()
            }
          }
          UnifiedDownloadKind.RECITER, UnifiedDownloadKind.TEXT_MUSHAF -> Unit
        }
      }
    }
  }

  private val appContext = context.applicationContext
  private val storageManager = StorageLocationManager.getInstance(appContext)
  private val prefs = ReaderPreferences(appContext)

  private class SpeedTracker(initialBytes: Long) {
    private var prevBytes: Long = initialBytes.coerceAtLeast(0L)
    private var prevTimeMs: Long = System.currentTimeMillis()
    private var smoothedRate: Long = 0L

    fun sample(currentBytes: Long): Long {
      val now = System.currentTimeMillis()
      val dt = now - prevTimeMs
      if (dt < 250L) return smoothedRate
      val delta = (currentBytes - prevBytes).coerceAtLeast(0L)
      val inst = (delta * 1000L) / dt.coerceAtLeast(1L)
      smoothedRate = if (smoothedRate <= 0L) inst else ((smoothedRate * 7L + inst * 3L) / 10L)
      prevBytes = currentBytes
      prevTimeMs = now
      return smoothedRate
    }
  }

  suspend fun executeItem(
    item: UnifiedDownloadItem,
    httpClient: OkHttpClient,
    isWorkerStopped: () -> Boolean,
  ) = withContext(Dispatchers.IO) {
    val isStillRunnable = { !isWorkerStopped() && queueStore.isItemRunnable(item.id) }
    if (!isStillRunnable()) throw CancellationException("Item stopped before start")

    val speed = SpeedTracker(item.downloadedBytes)

    when (item.kind) {
      UnifiedDownloadKind.TAFSIR -> executeTafsir(item, httpClient, isStillRunnable, speed)
      UnifiedDownloadKind.RECITER -> executeWholeReciter(item, httpClient, isStillRunnable, speed)
      UnifiedDownloadKind.AUDIO_SURAH -> executeAudioSurah(item, httpClient, isStillRunnable, speed)
      UnifiedDownloadKind.TEXT_MUSHAF -> executeTextMushaf(item, isStillRunnable, speed)
      UnifiedDownloadKind.PDF_MUSHAF -> executePdfMushaf(item, httpClient, isStillRunnable, speed)
      UnifiedDownloadKind.ADHAN_AUDIO -> executeAdhanAudio(item, httpClient, isStillRunnable, speed)
      UnifiedDownloadKind.ADHAN_BACKGROUND -> executeAdhanBackground(item, httpClient, isStillRunnable, speed)
    }
  }

  private suspend fun executeTafsir(
    item: UnifiedDownloadItem,
    httpClient: OkHttpClient,
    isStillRunnable: () -> Boolean,
    speed: SpeedTracker,
  ) {
    val (edition, forceUpdate) = UnifiedDownloadPayloadCodec.parseTafsirPayload(item.payloadJson)
      ?: throw IllegalStateException("بيانات التفسير غير صالحة")
    val repoScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    try {
      val repo = TafsirRegistryRepository(
        context = appContext,
        scope = repoScope,
        storageManager = storageManager,
      )
      val task = TafsirDownloadTask(
        edition = edition,
        forceUpdateAllSurahs = forceUpdate,
        target = item.target,
        paused = false,
        waitingForNetwork = false,
        completedSurahs = item.completedSubItems,
        downloadedBytes = item.downloadedBytes,
        updatedSurahs = item.completedSubKeys.mapNotNull { it.toIntOrNull() }.toSet(),
      )
      var finalBytes = item.downloadedBytes
      repo.executePersistedDownloadTask(
        task = task,
        isStillRunnable = isStillRunnable,
        onProgress = { completedSurahs, downloadedBytes, updatedSurahs ->
          finalBytes = downloadedBytes
          queueStore.updateProgress(
            id = item.id,
            downloadedBytes = downloadedBytes,
            speedBytesPerSec = speed.sample(downloadedBytes),
            completedSubItems = completedSurahs,
            totalSubItems = 114,
            completedSubKeys = updatedSurahs.map { it.toString() }.toSet(),
          )
        },
        httpClient = httpClient,
      )
      if (!isStillRunnable()) throw CancellationException("Paused or stopped")
      runCatching { prefs.setTafsirEditionChecked(edition.id, true) }
      queueStore.markCompleted(item.id, finalBytes = finalBytes, completedSubItems = 114)
    } finally {
      repoScope.cancel()
    }
  }

  private suspend fun executeWholeReciter(
    item: UnifiedDownloadItem,
    httpClient: OkHttpClient,
    isStillRunnable: () -> Boolean,
    speed: SpeedTracker,
  ) {
    val reciter = UnifiedDownloadPayloadCodec.parseReciterPayload(item.payloadJson)
      ?: throw IllegalStateException("بيانات القارئ غير صالحة")
    val cacheManager = AudioCacheManager.getInstance(appContext)
    val audioRepo = AudioRepository(appContext, VerifiedDiskCache(appContext))
    val allSurahs = reciter.availableSurahs.sorted()
    if (allSurahs.isEmpty()) {
      queueStore.markCompleted(item.id, finalBytes = 0L, completedSubItems = 0)
      return
    }

    cacheManager.refreshDownloadedKeys(force = true)

    val doneKeys = HashSet<String>(item.completedSubKeys)
    var committedBytes = 0L
    val pendingSurahs = ArrayList<Int>(allSurahs.size)
    for (sId in allSurahs) {
      val localFile = cacheManager.getLocalAudioFileIfValid(reciter.key, sId)
      if (localFile != null && localFile.exists()) {
        doneKeys.add(sId.toString())
        committedBytes += localFile.length()
      } else {
        pendingSurahs += sId
      }
    }

    val totalCount = allSurahs.size
    queueStore.updateProgress(
      id = item.id,
      downloadedBytes = committedBytes.coerceAtLeast(item.downloadedBytes),
      speedBytesPerSec = 0L,
      completedSubItems = doneKeys.size,
      totalSubItems = totalCount,
      completedSubKeys = doneKeys.toSet(),
      forcePersist = true,
    )

    if (pendingSurahs.isEmpty()) {
      queueStore.markCompleted(item.id, finalBytes = committedBytes, completedSubItems = totalCount)
      return
    }

    val progressLock = Any()
    val inFlightSurahBytes = HashMap<Int, Long>()
    val semaphore = Semaphore(2)
    var firstFailure: Throwable? = null

    coroutineScope {
      pendingSurahs.map { surahId ->
        async(Dispatchers.IO) {
          semaphore.withPermit {
            coroutineContext.ensureActive()
            if (!isStillRunnable()) throw CancellationException("Paused or stopped")
            val url = audioRepo.buildSurahMp3Url(reciter, surahId) ?: return@withPermit
            val res = cacheManager.downloadSurah(
              reciterKey = reciter.key,
              surahId = surahId,
              url = url,
              targetOverride = item.target,
              httpClientOverride = httpClient,
              onByteProgress = { dl, _ ->
                if (!isStillRunnable()) throw CancellationException("Paused or stopped")
                val (snapshotBytes, doneCount) = synchronized(progressLock) {
                  inFlightSurahBytes[surahId] = dl
                  (committedBytes + inFlightSurahBytes.values.sum()) to doneKeys.size
                }
                queueStore.updateProgress(
                  id = item.id,
                  downloadedBytes = snapshotBytes,
                  speedBytesPerSec = speed.sample(snapshotBytes),
                  completedSubItems = doneCount,
                  totalSubItems = totalCount,
                )
              },
            )
            res.onSuccess { file ->
              val snap = synchronized(progressLock) {
                inFlightSurahBytes.remove(surahId)
                committedBytes += file.length()
                doneKeys.add(surahId.toString())
                Triple(committedBytes, doneKeys.size, doneKeys.toSet())
              }
              queueStore.updateProgress(
                id = item.id,
                downloadedBytes = snap.first,
                speedBytesPerSec = speed.sample(snap.first),
                completedSubItems = snap.second,
                totalSubItems = totalCount,
                completedSubKeys = snap.third,
                forcePersist = true,
              )
            }.onFailure { err ->
              if (err is CancellationException) throw err
              synchronized(inFlightSurahBytes) { inFlightSurahBytes.remove(surahId) }
              if (isTransientNetworkFailure(err)) throw err
              if (firstFailure == null) firstFailure = err
              // Skip single 404 surah cleanly if others succeed unless ALL pending failed with permanent errors
              if (err is PermanentHttpException && err.statusCode == 404) {
                return@onFailure
              }
              throw err
            }
          }
        }
      }.awaitAll()
    }

    if (!isStillRunnable()) throw CancellationException("Paused or stopped")
    if (doneKeys.isEmpty() && firstFailure != null) {
      throw firstFailure!!
    }
    cacheManager.refreshDownloadedKeys(force = true)
    queueStore.markCompleted(item.id, finalBytes = committedBytes, completedSubItems = doneKeys.size.coerceAtLeast(totalCount))
  }

  private suspend fun executeAudioSurah(
    item: UnifiedDownloadItem,
    httpClient: OkHttpClient,
    isStillRunnable: () -> Boolean,
    speed: SpeedTracker,
  ) {
    val payload = UnifiedDownloadPayloadCodec.parseAudioSurahPayload(item.payloadJson)
      ?: throw IllegalStateException("بيانات السورة غير صالحة")
    val cacheManager = AudioCacheManager.getInstance(appContext)
    var finalBytes = item.downloadedBytes
    var finalTotal = item.expectedBytes
    val res = cacheManager.downloadSurah(
      reciterKey = payload.reciterKey,
      surahId = payload.surahId,
      url = payload.url,
      targetOverride = item.target,
      httpClientOverride = httpClient,
      onByteProgress = { dl, total ->
        if (!isStillRunnable()) throw CancellationException("Paused or stopped")
        finalBytes = dl
        if (total > 0L) finalTotal = total
        queueStore.updateProgress(
          id = item.id,
          downloadedBytes = dl,
          expectedBytes = total,
          speedBytesPerSec = speed.sample(dl),
        )
      },
    )
    val outFile = res.getOrThrow()
    if (!isStillRunnable()) throw CancellationException("Paused or stopped")
    cacheManager.refreshDownloadedKeys(force = true)
    queueStore.markCompleted(
      id = item.id,
      finalBytes = outFile.length().takeIf { it > 0L } ?: finalBytes.coerceAtLeast(finalTotal),
      completedSubItems = 1,
    )
  }

  private suspend fun executeTextMushaf(
    item: UnifiedDownloadItem,
    isStillRunnable: () -> Boolean,
    speed: SpeedTracker,
  ) {
    val rawId = item.id.removePrefix("${UnifiedDownloadKind.TEXT_MUSHAF.key}:")
    val mushafItem = MushafRegistry.getById(rawId)
    val dlScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    try {
      val diskCache = VerifiedDiskCache(appContext)
      val fontManager = PageFontManager(diskCache)
      val quranRepo = QuranRepository(appContext, diskCache, fontManager)
      val manager = MushafDownloadManager(
        diskCache = diskCache,
        quranRepository = quranRepo,
        fontManager = fontManager,
        scope = dlScope,
        storageManager = storageManager,
        appContext = appContext,
      )
      manager.executeDownloadSync(
        item = mushafItem,
        isStillRunnable = isStillRunnable,
        onProgress = { completed, total ->
          val estBytes = completed.toLong() * 55L * 1024L
          queueStore.updateProgress(
            id = item.id,
            downloadedBytes = estBytes,
            speedBytesPerSec = speed.sample(estBytes),
            completedSubItems = completed,
            totalSubItems = total,
          )
        },
      )
      if (!isStillRunnable()) throw CancellationException("Paused or stopped")
      runCatching { prefs.addDownloadedMushaf(mushafItem.id) }
      PrayerWidgetUpdater.requestRefresh(appContext)
      queueStore.markCompleted(item.id, completedSubItems = item.totalSubItems.coerceAtLeast(1))
    } finally {
      dlScope.cancel()
    }
  }

  private suspend fun executePdfMushaf(
    item: UnifiedDownloadItem,
    httpClient: OkHttpClient,
    isStillRunnable: () -> Boolean,
    speed: SpeedTracker,
  ) {
    val entry = UnifiedDownloadPayloadCodec.parsePdfMushafPayload(item.payloadJson)
      ?: throw IllegalStateException("بيانات المصحف غير صالحة")
    val repoScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    try {
      val pdfRepo = PdfMushafRepository(
        context = appContext,
        scope = repoScope,
        storageManager = storageManager,
      )
      var finalDownloaded = item.downloadedBytes
      var finalTotal = item.expectedBytes
      pdfRepo.executeOfflineDownloadSync(
        entry = entry,
        targetOverride = item.target,
        isStillRunnable = isStillRunnable,
        httpClientOverride = httpClient,
        onProgress = { _, downloaded, total ->
          finalDownloaded = downloaded
          if (total > 0L) finalTotal = total
          queueStore.updateProgress(
            id = item.id,
            downloadedBytes = downloaded,
            expectedBytes = total,
            speedBytesPerSec = speed.sample(downloaded),
          )
        },
      )
      if (!isStillRunnable()) throw CancellationException("Paused or stopped")
      PrayerWidgetUpdater.requestRefresh(appContext)
      queueStore.markCompleted(
        item.id,
        finalBytes = finalTotal.takeIf { it > 0L } ?: finalDownloaded,
        completedSubItems = 1,
      )
    } finally {
      repoScope.cancel()
    }
  }

  private suspend fun executeAdhanAudio(
    item: UnifiedDownloadItem,
    httpClient: OkHttpClient,
    isStillRunnable: () -> Boolean,
    speed: SpeedTracker,
  ) {
    val (recording, fajrRec) = UnifiedDownloadPayloadCodec.parseAdhanAudioPayload(item.payloadJson)
      ?: throw IllegalStateException("بيانات صوت الأذان غير صالحة")
    val soundRepo = AdhanSoundRepository(appContext)
    var finalTotal = item.expectedBytes
    val mainRes = soundRepo.downloadRecording(
      recording = recording,
      isStillRunnable = isStillRunnable,
      httpClient = httpClient,
      onProgress = { written, total ->
        if (total > 0L) finalTotal = total
        queueStore.updateProgress(
          id = item.id,
          downloadedBytes = written,
          expectedBytes = total,
          speedBytesPerSec = speed.sample(written),
        )
      },
    )
    val mainFile = mainRes.getOrThrow()
    if (fajrRec != null && !soundRepo.isMuezzinDownloaded(fajrRec.id)) {
      soundRepo.downloadRecording(
        recording = fajrRec,
        isStillRunnable = isStillRunnable,
        httpClient = httpClient,
      ).getOrNull()
    }
    if (!isStillRunnable()) throw CancellationException("Paused or stopped")
    queueStore.markCompleted(
      id = item.id,
      finalBytes = mainFile.length().takeIf { it > 0L } ?: finalTotal,
      completedSubItems = 1,
    )
  }

  private suspend fun executeAdhanBackground(
    item: UnifiedDownloadItem,
    httpClient: OkHttpClient,
    isStillRunnable: () -> Boolean,
    speed: SpeedTracker,
  ) {
    val option = UnifiedDownloadPayloadCodec.parseAdhanBackgroundPayload(item.payloadJson)
      ?: throw IllegalStateException("بيانات الخلفية غير صالحة")
    val bgRepo = AdhanBackgroundRepository(appContext)
    var finalTotal = item.expectedBytes
    val res = bgRepo.downloadOnlineBackground(
      option = option,
      isStillRunnable = isStillRunnable,
      httpClient = httpClient,
      onProgress = { written, total ->
        if (total > 0L) finalTotal = total
        queueStore.updateProgress(
          id = item.id,
          downloadedBytes = written,
          expectedBytes = total,
          speedBytesPerSec = speed.sample(written),
        )
      },
    )
    val (localPath, _) = res.getOrThrow()
    if (!isStillRunnable()) throw CancellationException("Paused or stopped")
    val len = File(localPath).length().takeIf { it > 0L } ?: finalTotal
    queueStore.markCompleted(item.id, finalBytes = len, completedSubItems = 1)
  }
}
