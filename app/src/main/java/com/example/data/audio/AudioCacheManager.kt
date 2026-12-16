package com.example.data.audio

import android.content.Context
import android.os.StatFs
import androidx.compose.runtime.Immutable
import com.example.data.integrity.Sha256Integrity
import com.example.data.quran.QuranApiClient
import com.example.data.storage.InsufficientStorageSpaceException
import com.example.data.storage.LocalHotCacheManager
import com.example.data.storage.ResolvedStorageFile
import com.example.data.storage.SegmentedDownloadEngine
import com.example.data.storage.SegmentedHttpStatusException
import com.example.data.storage.StagingTransferStateMachine
import com.example.data.storage.StorageCategory
import com.example.data.storage.StorageLocationManager
import com.example.data.storage.StorageStagingTransferWorker
import com.example.data.storage.StorageTarget
import com.example.data.storage.StorageTargetKind
import com.example.data.storage.StorageUnavailableException
import com.example.data.storage.TransferStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.coroutineContext

@Immutable
data class ReciterStorageSummary(
  val downloadedSurahs: Set<Int> = emptySet(),
  val totalBytes: Long = 0L,
) {
  val downloadedCount: Int get() = downloadedSurahs.size
}

class LowStorageException(message: String) : IOException(message)

class PermanentHttpException(val statusCode: Int, message: String) : IOException(message)

class AudioCacheManager(
  context: Context,
  private val storageManager: StorageLocationManager? = null,
) {
  private val appContext = context.applicationContext
  private val audioRoot = File(appContext.filesDir, "audio_cache").apply { mkdirs() }
  private val hotCacheManager = LocalHotCacheManager.getInstance(appContext)

  private val downloadClient: OkHttpClient = QuranApiClient.okHttpClient.newBuilder()
    .connectTimeout(25, TimeUnit.SECONDS)
    .readTimeout(45, TimeUnit.SECONDS)
    .writeTimeout(30, TimeUnit.SECONDS)
    .build()

  private val segmentedEngine = SegmentedDownloadEngine(downloadClient)

  private val _downloadProgress = MutableStateFlow<Map<String, Float>>(emptyMap())
  val downloadProgress: StateFlow<Map<String, Float>> = _downloadProgress.asStateFlow()

  private val _downloadedKeys = MutableStateFlow<Set<String>>(emptySet())
  val downloadedKeys: StateFlow<Set<String>> = _downloadedKeys.asStateFlow()

  private val _reciterSummaries = MutableStateFlow<Map<String, ReciterStorageSummary>>(emptyMap())
  val reciterSummaries: StateFlow<Map<String, ReciterStorageSummary>> = _reciterSummaries.asStateFlow()

  @Volatile
  private var keysWarmed: Boolean = false

  companion object {
    const val MIN_FREE_STORAGE_BYTES = 8L * 1024L * 1024L
    const val SAFETY_HEADROOM_BYTES = 2L * 1024L * 1024L

    @Volatile
    private var sharedInstance: AudioCacheManager? = null

    fun getInstance(context: Context): AudioCacheManager {
      return sharedInstance ?: synchronized(this) {
        sharedInstance ?: AudioCacheManager(
          context = context,
          storageManager = StorageLocationManager.getInstance(context),
        ).also { sharedInstance = it }
      }
    }

    fun formatBytesArabic(bytes: Long): String {
      if (bytes <= 0L) return "٠ م.ب"
      val kb = bytes / 1024.0
      val mb = kb / 1024.0
      val gb = mb / 1024.0
      return when {
        gb >= 1.0 -> String.format(java.util.Locale.US, "%.2f ج.ب", gb)
        mb >= 1.0 -> String.format(java.util.Locale.US, "%.1f م.ب", mb)
        else -> String.format(java.util.Locale.US, "%.0f ك.ب", kb.coerceAtLeast(1.0))
      }
    }
  }

  suspend fun refreshDownloadedKeys(force: Boolean = false) {
    if (keysWarmed && !force) return
    val scan = withContext(Dispatchers.IO) { scanAllAudioSources() }
    _downloadedKeys.value = scan.first
    _reciterSummaries.value = scan.second
    keysWarmed = true
  }

  fun cacheKey(reciterKey: String, surahId: Int): String =
    "${reciterKey}_${padSurahId(surahId)}"

  fun padSurahId(surahId: Int): String = when {
    surahId < 10 -> "00$surahId"
    surahId < 100 -> "0$surahId"
    else -> surahId.toString()
  }

  fun getAudioRootDir(): File = audioRoot

  private fun reciterDir(reciterKey: String): File =
    File(audioRoot, reciterKey).apply { mkdirs() }

  fun audioFile(reciterKey: String, surahId: Int): File =
    File(reciterDir(reciterKey), "${padSurahId(surahId)}.mp3")

  fun tempAudioFile(reciterKey: String, surahId: Int): File =
    File(reciterDir(reciterKey), "${padSurahId(surahId)}.mp3.tmp")

  private fun shaFile(reciterKey: String, surahId: Int): File =
    File(reciterDir(reciterKey), "${padSurahId(surahId)}.mp3.sha256")

  fun isSurahCachedQuick(reciterKey: String, surahId: Int): Boolean {
    val key = cacheKey(reciterKey, surahId)
    if (_downloadedKeys.value.contains(key)) return true
    if (hotCacheManager.hasValidCachedEntryFast(StorageCategory.RECITERS, key)) return true
    val itemKey = StorageLocationManager.buildItemKey(StorageCategory.RECITERS, key)
    val loc = storageManager?.state?.value?.itemLocations?.get(itemKey)
    if (loc != null) {
      if (!loc.stagingPath.isNullOrBlank() && StagingTransferStateMachine.isUsableLocally(loc.transferStatus)) {
        return true
      }
      val unavailable = storageManager.state.value.unavailableItemsByCategory[StorageCategory.RECITERS].orEmpty()
      if (!unavailable.contains(itemKey)) return true
    }
    return false
  }

  fun availableStorageBytes(): Long {
    return runCatching {
      val stat = StatFs(audioRoot.absolutePath)
      if (stat.totalBytes <= 0L) Long.MAX_VALUE else stat.availableBytes
    }.getOrElse { Long.MAX_VALUE }
  }

  private fun collectLocalAudioDirs(): List<File> {
    val dirs = mutableListOf(audioRoot)
    storageManager?.detectRemovableSdVolumes()?.forEach { vol ->
      val dir = File(vol.rootDirPath, StorageCategory.RECITERS.subDirName)
      if (dir.exists() && dir.isDirectory) dirs.add(dir)
    }
    return dirs
  }

  private suspend fun scanAllAudioSources(): Pair<Set<String>, Map<String, ReciterStorageSummary>> {
    val keys = mutableSetOf<String>()
    val surahsByReciter = linkedMapOf<String, MutableSet<Int>>()
    val bytesByReciter = linkedMapOf<String, Long>()

    for (root in collectLocalAudioDirs()) {
      root.listFiles()?.forEach { reciterDir ->
        if (reciterDir.isDirectory) {
          val rKey = reciterDir.name
          val surahs = surahsByReciter.getOrPut(rKey) { mutableSetOf() }
          var totalSize = bytesByReciter[rKey] ?: 0L
          reciterDir.listFiles()?.forEach { file ->
            if (file.isFile && file.extension == "mp3" && file.length() > 1024L) {
              val surah = file.nameWithoutExtension.toIntOrNull()
              if (surah != null && surah in 1..114) {
                val key = cacheKey(rKey, surah)
                if (keys.add(key)) {
                  surahs.add(surah)
                  totalSize += file.length()
                }
              }
            }
          }
          if (surahs.isNotEmpty()) {
            bytesByReciter[rKey] = totalSize
          }
        }
      }
    }

    val mgr = storageManager
    if (mgr != null) {
      val st = mgr.state.value
      // Include locally staged external items awaiting background transfer
      for (loc in st.itemLocations.values) {
        if (loc.category != StorageCategory.RECITERS) continue
        val sp = loc.stagingPath ?: continue
        if (!StagingTransferStateMachine.isUsableLocally(loc.transferStatus)) continue
        val stagedFile = File(sp)
        if (!stagedFile.exists() || stagedFile.length() <= 1024L) continue
        val rKey = loc.relativePath.substringBefore('/')
        val surah = loc.relativePath.substringAfterLast('/').removeSuffix(".mp3").toIntOrNull() ?: continue
        if (rKey.isNotBlank() && surah in 1..114) {
          val key = cacheKey(rKey, surah)
          val surahs = surahsByReciter.getOrPut(rKey) { mutableSetOf() }
          if (keys.add(key)) {
            surahs.add(surah)
            bytesByReciter[rKey] = (bytesByReciter[rKey] ?: 0L) + stagedFile.length()
          }
        }
      }

      val safTargets = buildList {
        val eff = st.effectiveTarget(StorageCategory.RECITERS)
        if (eff.kind == StorageTargetKind.SAF_TREE) add(eff)
        if (st.globalTarget.kind == StorageTargetKind.SAF_TREE) add(st.globalTarget)
        st.itemLocations.values
          .filter { it.category == StorageCategory.RECITERS && it.target.kind == StorageTargetKind.SAF_TREE }
          .forEach { add(it.target) }
      }.distinctBy { it.storageId }

      for (target in safTargets) {
        val safMap = runCatching { mgr.scanSafAudioFiles(target) }.getOrDefault(emptyMap())
        for ((rKey, entries) in safMap) {
          val surahs = surahsByReciter.getOrPut(rKey) { mutableSetOf() }
          for ((surah, uri) in entries) {
            val key = cacheKey(rKey, surah)
            if (keys.add(key)) {
              surahs.add(surah)
              mgr.recordItemLocation(
                category = StorageCategory.RECITERS,
                itemId = key,
                target = target,
                relativePath = "$rKey/${padSurahId(surah)}.mp3",
                safDocumentUri = uri.toString(),
              )
            }
          }
        }
      }
    }

    val summaries = linkedMapOf<String, ReciterStorageSummary>()
    for ((rKey, surahs) in surahsByReciter) {
      if (surahs.isNotEmpty()) {
        summaries[rKey] = ReciterStorageSummary(
          downloadedSurahs = surahs,
          totalBytes = bytesByReciter[rKey] ?: 0L,
        )
      }
    }
    return keys to summaries
  }

  private fun recomputeReciterSummary(reciterKey: String) {
    val surahs = mutableSetOf<Int>()
    var totalSize = 0L
    for (root in collectLocalAudioDirs()) {
      val dir = File(root, reciterKey)
      if (!dir.exists() || !dir.isDirectory) continue
      dir.listFiles()?.forEach { file ->
        if (file.isFile && file.extension == "mp3" && file.length() > 1024L) {
          val surah = file.nameWithoutExtension.toIntOrNull()
          if (surah != null && surah in 1..114 && surahs.add(surah)) {
            totalSize += file.length()
          }
        }
      }
    }
    if (storageManager != null) {
      val prefix = "reciters:${reciterKey}_"
      val unavailable = storageManager.state.value.unavailableItemsByCategory[StorageCategory.RECITERS].orEmpty()
      for (loc in storageManager.state.value.itemLocations.values) {
        if (loc.itemKey.startsWith(prefix) &&
          loc.target.kind == StorageTargetKind.SAF_TREE &&
          !unavailable.contains(loc.itemKey)
        ) {
          val s = loc.relativePath.substringAfterLast('/').removeSuffix(".mp3").toIntOrNull()
          if (s != null && s in 1..114) {
            surahs.add(s)
          }
        }
      }
    }
    if (surahs.isEmpty()) {
      _reciterSummaries.update { it - reciterKey }
    } else {
      _reciterSummaries.update {
        it + (reciterKey to ReciterStorageSummary(downloadedSurahs = surahs, totalBytes = totalSize))
      }
    }
  }

  suspend fun getLocalAudioSourceIfValid(reciterKey: String, surahId: Int): ResolvedStorageFile? =
    withContext(Dispatchers.IO) {
      val key = cacheKey(reciterKey, surahId)
      val relPath = "$reciterKey/${padSurahId(surahId)}.mp3"
      val shaRelPath = "$relPath.sha256"

      fun validateLocalPair(mp3: File): Boolean {
        if (!mp3.exists() || mp3.length() <= 1024L) return false
        val localHashFile = File(mp3.parentFile, "${mp3.name}.sha256")
        val internalHashFile = File(audioRoot, shaRelPath)
        val hashF = when {
          localHashFile.exists() -> localHashFile
          internalHashFile.exists() -> internalHashFile
          else -> null
        }
        if (hashF != null) {
          val expected = runCatching { hashF.readText().trim().lowercase() }.getOrNull()
          val actual = runCatching { Sha256Integrity.sha256Hex(mp3) }.getOrNull()
          if (expected != null && actual != null && expected != actual) {
            runCatching { mp3.delete() }
            runCatching { hashF.delete() }
            _downloadedKeys.update { it - key }
            recomputeReciterSummary(reciterKey)
            return false
          }
        }
        return true
      }

      val internalFile = File(audioRoot, relPath)
      if (validateLocalPair(internalFile)) {
        return@withContext ResolvedStorageFile.LocalFile(internalFile, StorageTarget.INTERNAL_DEFAULT)
      }

      // Check fast internal hot cache & active staging copy before hitting slower SD/SAF storage
      hotCacheManager.getValidCachedFile(
        category = StorageCategory.RECITERS,
        itemId = key,
        validator = { it.exists() && it.length() > 1024L },
      )?.let { cachedFile ->
        return@withContext ResolvedStorageFile.LocalFile(cachedFile, StorageTarget.INTERNAL_DEFAULT)
      }

      val tracked = storageManager?.state?.value
        ?.itemLocations
        ?.get(StorageLocationManager.buildItemKey(StorageCategory.RECITERS, key))
      val stagedPath = tracked?.stagingPath
      if (!stagedPath.isNullOrBlank()) {
        val stagedFile = File(stagedPath)
        if (stagedFile.exists() && stagedFile.length() > 1024L) {
          return@withContext ResolvedStorageFile.LocalFile(stagedFile, StorageTarget.INTERNAL_DEFAULT)
        }
      }

      if (storageManager != null) {
        val resolved = storageManager.findExistingItem(
          category = StorageCategory.RECITERS,
          itemId = key,
          relativePath = relPath,
          validator = { f -> validateLocalPair(f) },
          safValidator = { _, size -> size > 1024L },
        )
        when (resolved) {
          is ResolvedStorageFile.LocalFile -> {
            // If external SD file, warm into hot cache so ExoPlayer reads from fast internal storage
            val fastFile = if (resolved.target.kind != StorageTargetKind.INTERNAL) {
              hotCacheManager.putOrTouchFromLocalFile(
                category = StorageCategory.RECITERS,
                itemId = key,
                sourceFile = resolved.file,
              ).getOrNull() ?: resolved.file
            } else {
              resolved.file
            }
            return@withContext ResolvedStorageFile.LocalFile(fastFile, StorageTarget.INTERNAL_DEFAULT)
          }
          is ResolvedStorageFile.SafUri -> {
            val fastFile = hotCacheManager.materializeSafUri(
              category = StorageCategory.RECITERS,
              itemId = key,
              safUri = resolved.uri,
              expectedSizeBytes = resolved.sizeBytes,
              requirePdfHeader = false,
            ).getOrNull()
            if (fastFile != null) {
              return@withContext ResolvedStorageFile.LocalFile(fastFile, StorageTarget.INTERNAL_DEFAULT)
            }
            return@withContext resolved
          }
          null -> Unit
        }
      }
      null
    }

  suspend fun getLocalAudioFileIfValid(reciterKey: String, surahId: Int): File? {
    val resolved = getLocalAudioSourceIfValid(reciterKey, surahId)
    return (resolved as? ResolvedStorageFile.LocalFile)?.file
  }

  suspend fun downloadSurah(
    reciterKey: String,
    surahId: Int,
    url: String,
    targetOverride: StorageTarget? = null,
    onProgress: ((Float) -> Unit)? = null,
    httpClientOverride: OkHttpClient? = null,
    onByteProgress: ((downloadedBytes: Long, totalBytes: Long) -> Unit)? = null,
  ): Result<File> = withContext(Dispatchers.IO) {
    val key = cacheKey(reciterKey, surahId)
    val chosenTarget = targetOverride
      ?: storageManager?.state?.value?.effectiveTarget(StorageCategory.RECITERS)
      ?: StorageTarget.INTERNAL_DEFAULT

    if (storageManager != null) {
      val precheck = storageManager.ensureFreeSpace(chosenTarget, StorageCategory.RECITERS, MIN_FREE_STORAGE_BYTES)
      if (precheck.isFailure) {
        val err = precheck.exceptionOrNull()
        return@withContext Result.failure(
          when (err) {
            is StorageUnavailableException -> err
            is InsufficientStorageSpaceException -> LowStorageException(err.message ?: "مساحة التخزين منخفضة")
            else -> LowStorageException(err?.message ?: "مساحة التخزين منخفضة، تعذر إكمال التحميل")
          },
        )
      }
    } else {
      val availBefore = availableStorageBytes()
      if (availBefore < MIN_FREE_STORAGE_BYTES) {
        return@withContext Result.failure(
          LowStorageException("مساحة التخزين منخفضة، تعذر إكمال التحميل"),
        )
      }
    }

    updateProgress(key, 0.01f)
    onProgress?.invoke(0.01f)

    try {
      val dest = audioFile(reciterKey, surahId)
      val relPath = "$reciterKey/${padSurahId(surahId)}.mp3"
      val stagingFile = storageManager?.stagingFileFor(StorageCategory.RECITERS, relPath)
        ?: File(File(appContext.filesDir, "qabasat_staging/audio_cache"), relPath).apply { parentFile?.mkdirs() }

      val legacyTmp = tempAudioFile(reciterKey, surahId)
      if (legacyTmp.exists() && legacyTmp.isFile && legacyTmp.length() > 0L) {
        val stagingPart = File(stagingFile.parentFile, "${stagingFile.name}.part")
        if (!stagingPart.exists() || legacyTmp.length() > stagingPart.length()) {
          stagingPart.parentFile?.mkdirs()
          if (stagingPart.exists()) stagingPart.delete()
          if (!legacyTmp.renameTo(stagingPart)) {
            legacyTmp.copyTo(stagingPart, overwrite = true)
            legacyTmp.delete()
          }
        } else {
          legacyTmp.delete()
        }
      }

      val activeEngine = if (httpClientOverride != null) {
        SegmentedDownloadEngine(httpClientOverride)
      } else {
        segmentedEngine
      }
      val dlResult = activeEngine.downloadToStaging(
        url = url,
        stagingFile = stagingFile,
        expectedMinBytes = 1025L,
        requirePdfMagicHeader = false,
        expectedContentTypeCheck = { contentType ->
          contentType.contains("audio", ignoreCase = true) ||
            contentType.contains("octet-stream", ignoreCase = true)
        },
        onProgress = { downloaded, total ->
          onByteProgress?.invoke(downloaded, total)
          val pct = if (total > 0L) {
            (downloaded.toFloat() / total.toFloat()).coerceIn(0.01f, 0.99f)
          } else {
            0.05f
          }
          updateProgress(key, pct)
          onProgress?.invoke(pct)
        },
      )

      val hash = dlResult.sha256Hex
      val resultFile: File = if (chosenTarget.kind == StorageTargetKind.INTERNAL || storageManager == null) {
        val shaOut = shaFile(reciterKey, surahId)
        val shaTmp = File(shaOut.parentFile, "${shaOut.name}.tmp")
        shaTmp.writeText(hash)
        if (shaOut.exists()) shaOut.delete()
        if (!shaTmp.renameTo(shaOut)) {
          shaOut.writeText(hash)
          shaTmp.delete()
        }

        dest.parentFile?.mkdirs()
        if (dest.exists()) dest.delete()
        if (!stagingFile.renameTo(dest)) {
          stagingFile.copyTo(dest, overwrite = true)
          stagingFile.delete()
        }
        storageManager?.recordItemLocation(
          category = StorageCategory.RECITERS,
          itemId = key,
          target = StorageTarget.INTERNAL_DEFAULT,
          relativePath = relPath,
          safDocumentUri = null,
          sizeBytes = dlResult.sizeBytes,
          checksumSha256 = hash,
          lastVerifiedAtMs = System.currentTimeMillis(),
          stagingPath = null,
          transferStatus = TransferStatus.COMPLETED,
        )
        dest
      } else {
        // Seed fast hot cache + record STAGED + schedule background WorkManager transfer
        val hotCopy = hotCacheManager.putOrTouchFromLocalFile(
          category = StorageCategory.RECITERS,
          itemId = key,
          sourceFile = stagingFile,
          checksumSha256 = hash,
        ).getOrNull()

        storageManager.recordItemLocation(
          category = StorageCategory.RECITERS,
          itemId = key,
          target = chosenTarget,
          relativePath = relPath,
          safDocumentUri = null,
          sizeBytes = dlResult.sizeBytes,
          checksumSha256 = hash,
          lastVerifiedAtMs = System.currentTimeMillis(),
          stagingPath = stagingFile.absolutePath,
          transferStatus = TransferStatus.STAGED,
        )
        StorageStagingTransferWorker.enqueue(appContext)
        hotCopy ?: stagingFile
      }

      _downloadedKeys.update { it + key }
      recomputeReciterSummary(reciterKey)
      clearProgress(key)
      Result.success(resultFile)
    } catch (cancel: CancellationException) {
      clearProgress(key)
      throw cancel
    } catch (segHttp: SegmentedHttpStatusException) {
      clearProgress(key)
      if (segHttp.statusCode in listOf(403, 404, 410)) {
        Result.failure(PermanentHttpException(segHttp.statusCode, "ملف السورة غير متوفر على الخادم (${segHttp.statusCode})"))
      } else {
        Result.failure(PermanentHttpException(segHttp.statusCode, segHttp.message ?: "نوع الملف غير صالح للصوتيات"))
      }
    } catch (io: IOException) {
      clearProgress(key)
      val msg = io.message.orEmpty()
      if (msg.contains("ENOSPC", ignoreCase = true) ||
        msg.contains("No space left", ignoreCase = true) ||
        availableStorageBytes() < MIN_FREE_STORAGE_BYTES
      ) {
        Result.failure(LowStorageException("مساحة التخزين منخفضة، تعذر إكمال التحميل"))
      } else {
        Result.failure(io)
      }
    } catch (t: Throwable) {
      clearProgress(key)
      Result.failure(t)
    }
  }

  suspend fun deleteTempFile(reciterKey: String, surahId: Int) = withContext(Dispatchers.IO) {
    File(File(audioRoot, reciterKey), "${padSurahId(surahId)}.mp3.tmp").delete()
    val relPath = "$reciterKey/${padSurahId(surahId)}.mp3"
    val staged = storageManager?.stagingFileFor(StorageCategory.RECITERS, relPath)
    if (staged != null) {
      staged.delete()
      File(staged.parentFile, "${staged.name}.part").delete()
      File(staged.parentFile, "${staged.name}.segs").deleteRecursively()
    }
  }

  suspend fun deleteCachedSurah(reciterKey: String, surahId: Int) = withContext(Dispatchers.IO) {
    val key = cacheKey(reciterKey, surahId)
    val relPath = "$reciterKey/${padSurahId(surahId)}.mp3"
    File(File(audioRoot, reciterKey), "${padSurahId(surahId)}.mp3").delete()
    File(File(audioRoot, reciterKey), "${padSurahId(surahId)}.mp3.sha256").delete()
    File(File(audioRoot, reciterKey), "${padSurahId(surahId)}.mp3.tmp").delete()
    hotCacheManager.removeEntry(StorageCategory.RECITERS, key)
    val staged = storageManager?.stagingFileFor(StorageCategory.RECITERS, relPath)
    if (staged != null) {
      staged.delete()
      File(staged.parentFile, "${staged.name}.segs").deleteRecursively()
    }
    storageManager?.deleteItemEverywhere(
      category = StorageCategory.RECITERS,
      itemId = key,
      relativePathOrDir = relPath,
      isDirectory = false,
    )
    storageManager?.deleteItemEverywhere(
      category = StorageCategory.RECITERS,
      itemId = "${key}_sha",
      relativePathOrDir = "$relPath.sha256",
      isDirectory = false,
    )
    _downloadedKeys.update { it - key }
    recomputeReciterSummary(reciterKey)
  }

  suspend fun deleteAllForReciter(reciterKey: String) = withContext(Dispatchers.IO) {
    val dir = File(audioRoot, reciterKey)
    if (dir.exists()) {
      dir.deleteRecursively()
    }
    for (s in 1..114) {
      hotCacheManager.removeEntry(StorageCategory.RECITERS, cacheKey(reciterKey, s))
    }
    if (storageManager != null) {
      File(File(storageManager.stagingRootDir(), StorageCategory.RECITERS.subDirName), reciterKey).deleteRecursively()
      storageManager.deleteItemEverywhere(
        category = StorageCategory.RECITERS,
        itemId = reciterKey,
        relativePathOrDir = reciterKey,
        isDirectory = true,
      )
      val prefixKey = "reciters:${reciterKey}_"
      val trackedIds = storageManager.state.value.itemLocations.keys
        .filter { it.startsWith(prefixKey) }
        .map { it.removePrefix("reciters:") }
      trackedIds.forEach { id -> storageManager.removeItemLocation(StorageCategory.RECITERS, id) }
    }
    val prefix = "${reciterKey}_"
    _downloadedKeys.update { current -> current.filterNot { it.startsWith(prefix) }.toSet() }
    _reciterSummaries.update { it - reciterKey }
  }

  private fun updateProgress(key: String, value: Float) {
    _downloadProgress.update { it + (key to value) }
  }

  private fun clearProgress(key: String) {
    _downloadProgress.update { it - key }
  }
}
