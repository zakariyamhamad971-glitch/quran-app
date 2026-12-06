package com.example.data.audio

import android.content.Context
import android.os.StatFs
import androidx.compose.runtime.Immutable
import com.example.data.integrity.Sha256Integrity
import com.example.data.quran.QuranApiClient
import com.example.data.storage.InsufficientStorageSpaceException
import com.example.data.storage.ResolvedStorageFile
import com.example.data.storage.StorageCategory
import com.example.data.storage.StorageLocationManager
import com.example.data.storage.StorageTarget
import com.example.data.storage.StorageTargetKind
import com.example.data.storage.StorageUnavailableException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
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

  private val downloadClient: OkHttpClient = QuranApiClient.okHttpClient.newBuilder()
    .connectTimeout(25, TimeUnit.SECONDS)
    .readTimeout(45, TimeUnit.SECONDS)
    .writeTimeout(30, TimeUnit.SECONDS)
    .build()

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
    val file = File(File(audioRoot, reciterKey), "${padSurahId(surahId)}.mp3")
    if (file.exists() && file.length() > 1024L) return true
    if (storageManager != null) {
      val sdDirs = storageManager.detectRemovableSdVolumes()
      for (vol in sdDirs) {
        val sdFile = File(File(File(vol.rootDirPath, StorageCategory.RECITERS.subDirName), reciterKey), "${padSurahId(surahId)}.mp3")
        if (sdFile.exists() && sdFile.length() > 1024L) return true
      }
      val itemKey = StorageLocationManager.buildItemKey(StorageCategory.RECITERS, key)
      val loc = storageManager.state.value.itemLocations[itemKey]
      val unavailable = storageManager.state.value.unavailableItemsByCategory[StorageCategory.RECITERS].orEmpty()
      if (loc != null && !unavailable.contains(itemKey) && _downloadedKeys.value.contains(key)) {
        return true
      }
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

      if (storageManager != null) {
        val resolved = storageManager.findExistingItem(
          category = StorageCategory.RECITERS,
          itemId = key,
          relativePath = relPath,
          validator = { f -> validateLocalPair(f) },
          safValidator = { _, size -> size > 1024L },
        )
        if (resolved != null) return@withContext resolved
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
      val tmp = tempAudioFile(reciterKey, surahId)
      val existingTmpLen = if (tmp.exists() && tmp.isFile) tmp.length() else 0L

      val reqBuilder = Request.Builder().url(url)
      if (existingTmpLen > 0L) {
        reqBuilder.header("Range", "bytes=$existingTmpLen-")
      }
      val call = downloadClient.newCall(reqBuilder.build())

      val finalFile = call.execute().use { resp ->
        coroutineContext.ensureActive()

        if (resp.code == 416 && existingTmpLen > 0L) {
          tmp.delete()
          throw IOException("إعادة ضبط نطاق التحميل المؤقت")
        }
        if (resp.code in listOf(403, 404, 410)) {
          tmp.delete()
          throw PermanentHttpException(resp.code, "ملف السورة غير متوفر على الخادم (${resp.code})")
        }
        if (!resp.isSuccessful) {
          throw IOException("تعذر تحميل السورة (${resp.code})")
        }

        val body = resp.body ?: throw IOException("الملف الصوتي فارغ")
        val contentType = resp.header("Content-Type").orEmpty()
        if (contentType.isNotBlank() &&
          !contentType.contains("audio", ignoreCase = true) &&
          !contentType.contains("octet-stream", ignoreCase = true)
        ) {
          tmp.delete()
          throw PermanentHttpException(resp.code, "نوع الملف غير صالح للصوتيات")
        }

        val isResumingPartial = resp.code == 206 && existingTmpLen > 0L &&
          resp.header("Content-Range")?.trim()?.startsWith("bytes $existingTmpLen-") == true

        val bodyLen = body.contentLength()
        val expectedTotalBytes = if (isResumingPartial) {
          resp.header("Content-Range")
            ?.substringAfter("/")
            ?.trim()
            ?.toLongOrNull()
            ?: if (bodyLen > 0L) existingTmpLen + bodyLen else -1L
        } else {
          bodyLen
        }

        val remainingNeeded = when {
          expectedTotalBytes > 0L && isResumingPartial -> (expectedTotalBytes - existingTmpLen).coerceAtLeast(0L)
          expectedTotalBytes > 0L -> expectedTotalBytes
          else -> 0L
        }
        val availNow = availableStorageBytes()
        if (availNow < MIN_FREE_STORAGE_BYTES ||
          (remainingNeeded > 0L && availNow < remainingNeeded + SAFETY_HEADROOM_BYTES)
        ) {
          throw LowStorageException("مساحة التخزين منخفضة، تعذر إكمال التحميل")
        }
        if (storageManager != null && chosenTarget.kind != StorageTargetKind.INTERNAL && remainingNeeded > 0L) {
          val extCheck = storageManager.ensureFreeSpace(chosenTarget, StorageCategory.RECITERS, remainingNeeded)
          if (extCheck.isFailure) {
            val err = extCheck.exceptionOrNull()
            when (err) {
              is StorageUnavailableException -> throw err
              is InsufficientStorageSpaceException -> throw LowStorageException(err.message ?: "مساحة التخزين منخفضة")
              else -> throw LowStorageException(err?.message ?: "مساحة التخزين منخفضة، تعذر إكمال التحميل")
            }
          }
        }

        if (!isResumingPartial && tmp.exists()) {
          tmp.delete()
        }

        var copied = if (isResumingPartial) existingTmpLen else 0L
        var lastReportedProgress = if (expectedTotalBytes > 0L && copied > 0L) {
          (copied.toFloat() / expectedTotalBytes.toFloat()).coerceIn(0.01f, 0.99f)
        } else {
          0.01f
        }
        updateProgress(key, lastReportedProgress)
        onProgress?.invoke(lastReportedProgress)

        try {
          body.byteStream().use { input ->
            FileOutputStream(tmp, isResumingPartial).use { output ->
              val buf = ByteArray(16 * 1024)
              while (true) {
                coroutineContext.ensureActive()
                val read = input.read(buf)
                if (read <= 0) break
                output.write(buf, 0, read)
                copied += read
                if (expectedTotalBytes > 0L) {
                  val pct = (copied.toFloat() / expectedTotalBytes.toFloat()).coerceIn(0.01f, 0.99f)
                  if (pct - lastReportedProgress >= 0.03f) {
                    lastReportedProgress = pct
                    updateProgress(key, pct)
                    onProgress?.invoke(pct)
                  }
                }
              }
              output.flush()
            }
          }
        } catch (cancel: CancellationException) {
          throw cancel
        } catch (io: IOException) {
          val msg = io.message.orEmpty()
          if (msg.contains("ENOSPC", ignoreCase = true) ||
            msg.contains("No space left", ignoreCase = true) ||
            availableStorageBytes() < MIN_FREE_STORAGE_BYTES
          ) {
            throw LowStorageException("مساحة التخزين منخفضة، تعذر إكمال التحميل")
          }
          throw io
        }

        coroutineContext.ensureActive()

        if (copied <= 1024L || (expectedTotalBytes > 0L && copied < expectedTotalBytes)) {
          tmp.delete()
          throw IOException("حجم الملف الصوتي غير مكتمل")
        }

        val hash = Sha256Integrity.sha256Hex(tmp)
        val relPath = "$reciterKey/${padSurahId(surahId)}.mp3"
        val resultFile: File = if (chosenTarget.kind == StorageTargetKind.INTERNAL || storageManager == null) {
          val shaOut = shaFile(reciterKey, surahId)
          val shaTmp = File(shaOut.parentFile, "${shaOut.name}.tmp")
          shaTmp.writeText(hash)
          if (shaOut.exists()) shaOut.delete()
          if (!shaTmp.renameTo(shaOut)) {
            shaOut.writeText(hash)
            shaTmp.delete()
          }

          if (dest.exists()) dest.delete()
          if (!tmp.renameTo(dest)) {
            tmp.copyTo(dest, overwrite = true)
            tmp.delete()
          }
          storageManager?.recordItemLocation(
            category = StorageCategory.RECITERS,
            itemId = key,
            target = StorageTarget.INTERNAL_DEFAULT,
            relativePath = relPath,
            safDocumentUri = null,
          )
          dest
        } else {
          val written = storageManager.writeFromLocalSourceToTarget(
            sourceFile = tmp,
            category = StorageCategory.RECITERS,
            itemId = key,
            relativePath = relPath,
            target = chosenTarget,
            mimeType = "audio/mpeg",
          ).getOrThrow()
          tmp.delete()
          if (written is ResolvedStorageFile.LocalFile) {
            runCatching {
              File(written.file.parentFile, "${written.file.name}.sha256").writeText(hash)
            }
            written.file
          } else {
            dest
          }
        }

        _downloadedKeys.update { it + key }
        recomputeReciterSummary(reciterKey)
        clearProgress(key)
        resultFile
      }

      Result.success(finalFile)
    } catch (cancel: CancellationException) {
      clearProgress(key)
      throw cancel
    } catch (t: Throwable) {
      clearProgress(key)
      Result.failure(t)
    }
  }

  suspend fun deleteTempFile(reciterKey: String, surahId: Int) = withContext(Dispatchers.IO) {
    File(File(audioRoot, reciterKey), "${padSurahId(surahId)}.mp3.tmp").delete()
  }

  suspend fun deleteCachedSurah(reciterKey: String, surahId: Int) = withContext(Dispatchers.IO) {
    val key = cacheKey(reciterKey, surahId)
    val relPath = "$reciterKey/${padSurahId(surahId)}.mp3"
    File(File(audioRoot, reciterKey), "${padSurahId(surahId)}.mp3").delete()
    File(File(audioRoot, reciterKey), "${padSurahId(surahId)}.mp3.sha256").delete()
    File(File(audioRoot, reciterKey), "${padSurahId(surahId)}.mp3.tmp").delete()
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
    if (storageManager != null) {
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
