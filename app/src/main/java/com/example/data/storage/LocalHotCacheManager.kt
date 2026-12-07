package com.example.data.storage

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import kotlin.coroutines.coroutineContext

data class HotCacheEntry(
  val cacheKey: String,
  val relativeFileName: String,
  val category: StorageCategory,
  val itemId: String,
  val sizeBytes: Long,
  val checksumSha256: String? = null,
  val lastAccessedMs: Long = System.currentTimeMillis(),
) {
  fun toJson(): JSONObject = JSONObject().apply {
    put("cacheKey", cacheKey)
    put("relativeFileName", relativeFileName)
    put("category", category.key)
    put("itemId", itemId)
    put("sizeBytes", sizeBytes)
    if (!checksumSha256.isNullOrBlank()) put("checksumSha256", checksumSha256)
    put("lastAccessedMs", lastAccessedMs)
  }

  companion object {
    fun fromJson(obj: JSONObject?): HotCacheEntry? {
      if (obj == null) return null
      val key = obj.optString("cacheKey", "")
      val rel = obj.optString("relativeFileName", "")
      val cat = StorageCategory.fromKey(obj.optString("category")) ?: return null
      val itemId = obj.optString("itemId", "")
      val size = obj.optLong("sizeBytes", -1L)
      if (key.isBlank() || rel.isBlank() || itemId.isBlank() || size <= 0L) return null
      return HotCacheEntry(
        cacheKey = key,
        relativeFileName = rel,
        category = cat,
        itemId = itemId,
        sizeBytes = size,
        checksumSha256 = obj.optString("checksumSha256").takeIf { it.isNotBlank() },
        lastAccessedMs = obj.optLong("lastAccessedMs", 0L),
      )
    }
  }
}

object HotCacheEvictionPlanner {
  /**
   * Computes which LRU entries should be evicted so that remaining entries + [incomingBytes]
   * stay within [maxBytes], while preserving any [protectedKeys].
   */
  fun planEvictions(
    entries: List<HotCacheEntry>,
    maxBytes: Long,
    incomingBytes: Long,
    protectedKeys: Set<String> = emptySet(),
  ): List<HotCacheEntry> {
    if (maxBytes <= 0L) return entries.filterNot { it.cacheKey in protectedKeys }
    var total = entries.sumOf { it.sizeBytes.coerceAtLeast(0L) }
    val targetLimit = (maxBytes - incomingBytes.coerceAtLeast(0L)).coerceAtLeast(0L)
    if (total <= targetLimit) return emptyList()

    val sorted = entries
      .filterNot { it.cacheKey in protectedKeys }
      .sortedBy { it.lastAccessedMs }

    val toEvict = ArrayList<HotCacheEntry>()
    for (entry in sorted) {
      if (total <= targetLimit) break
      toEvict.add(entry)
      total -= entry.sizeBytes.coerceAtLeast(0L)
    }
    return toEvict
  }
}

/**
 * Bounded internal LRU cache ("النسخة المحلية السريعة") for recently opened external SD/SAF
 * PDF mushafs and reciter audio files. Keeps originals untouched and serves PdfRenderer / ExoPlayer
 * strictly from fast internal storage.
 */
class LocalHotCacheManager private constructor(context: Context) {
  private val appContext = context.applicationContext
  private val cacheRoot = File(appContext.filesDir, "hot_cache").apply { mkdirs() }
  private val indexFile = File(cacheRoot, "hot_cache_index.json")
  private val mutex = Mutex()

  private val entries = LinkedHashMap<String, HotCacheEntry>()

  private val _usageBytes = MutableStateFlow(0L)
  val usageBytes: StateFlow<Long> = _usageBytes.asStateFlow()

  private val _maxBytes = MutableStateFlow(DEFAULT_MAX_BYTES)
  val maxBytes: StateFlow<Long> = _maxBytes.asStateFlow()

  @Volatile
  private var indexLoaded = false

  companion object {
    const val DEFAULT_MAX_BYTES = 1024L * 1024L * 1024L // 1 GB
    private const val IO_BUFFER_BYTES = 512 * 1024
    private const val SAF_COPY_TIMEOUT_MS = 180_000L

    @Volatile
    private var instance: LocalHotCacheManager? = null

    fun getInstance(context: Context): LocalHotCacheManager {
      return instance ?: synchronized(this) {
        instance ?: LocalHotCacheManager(context).also { instance = it }
      }
    }

    fun buildKey(category: StorageCategory, itemId: String): String =
      "${category.key}:$itemId"
  }

  private fun relativeFileName(category: StorageCategory, itemId: String): String {
    val safeId = itemId.replace(Regex("[^a-zA-Z0-9._-]"), "_")
    return when (category) {
      StorageCategory.PDF_MUSHAFS -> "pdf/$safeId.pdf"
      StorageCategory.RECITERS -> "audio/$safeId.mp3"
      StorageCategory.TAFSIR -> "tafsir/$safeId.json"
    }
  }

  private fun ensureLoadedLocked() {
    if (indexLoaded) return
    indexLoaded = true
    if (!indexFile.exists() || indexFile.length() <= 0L) {
      _usageBytes.value = 0L
      return
    }
    runCatching {
      val arr = JSONArray(indexFile.readText(Charsets.UTF_8))
      var total = 0L
      for (i in 0 until arr.length()) {
        val e = HotCacheEntry.fromJson(arr.optJSONObject(i)) ?: continue
        val f = File(cacheRoot, e.relativeFileName)
        if (f.exists() && f.isFile && f.length() > 0L) {
          val normalized = if (f.length() != e.sizeBytes) e.copy(sizeBytes = f.length()) else e
          entries[normalized.cacheKey] = normalized
          total += normalized.sizeBytes
        }
      }
      _usageBytes.value = total
    }.onFailure {
      entries.clear()
      _usageBytes.value = 0L
    }
  }

  private fun persistIndexLocked() {
    val arr = JSONArray()
    var total = 0L
    for (entry in entries.values) {
      arr.put(entry.toJson())
      total += entry.sizeBytes.coerceAtLeast(0L)
    }
    val tmp = File(cacheRoot, "hot_cache_index.json.tmp")
    tmp.writeText(arr.toString(), Charsets.UTF_8)
    if (!tmp.renameTo(indexFile)) {
      indexFile.writeText(arr.toString(), Charsets.UTF_8)
      tmp.delete()
    }
    _usageBytes.value = total
  }

  suspend fun refreshUsageAsync() = withContext(Dispatchers.IO) {
    mutex.withLock {
      ensureLoadedLocked()
      persistIndexLocked()
    }
  }

  suspend fun setMaxBytes(newMaxBytes: Long) = withContext(Dispatchers.IO) {
    val clamped = newMaxBytes.coerceAtLeast(64L * 1024L * 1024L)
    _maxBytes.value = clamped
    mutex.withLock {
      ensureLoadedLocked()
      evictForIncomingLocked(incomingBytes = 0L, protectedKeys = emptySet(), maxBytes = clamped)
      persistIndexLocked()
    }
  }

  suspend fun getValidCachedFile(
    category: StorageCategory,
    itemId: String,
    validator: (File) -> Boolean = { it.exists() && it.length() > 0L },
  ): File? = withContext(Dispatchers.IO) {
    mutex.withLock {
      ensureLoadedLocked()
      val key = buildKey(category, itemId)
      val entry = entries[key] ?: return@withLock null
      val f = File(cacheRoot, entry.relativeFileName)
      if (!validator(f)) {
        runCatching { f.delete() }
        entries.remove(key)
        persistIndexLocked()
        return@withLock null
      }
      entries[key] = entry.copy(lastAccessedMs = System.currentTimeMillis())
      persistIndexLocked()
      f
    }
  }

  fun hasValidCachedEntryFast(category: StorageCategory, itemId: String): Boolean {
    val key = buildKey(category, itemId)
    val rel = relativeFileName(category, itemId)
    val f = File(cacheRoot, rel)
    return entries.containsKey(key) && f.exists() && f.length() > 0L
  }

  suspend fun putOrTouchFromLocalFile(
    category: StorageCategory,
    itemId: String,
    sourceFile: File,
    checksumSha256: String? = null,
  ): Result<File> = withContext(Dispatchers.IO) {
    runCatching {
      if (!sourceFile.exists() || !sourceFile.isFile || sourceFile.length() <= 0L) {
        throw IOException("الملف المصدر للنسخة المحلية غير صالح")
      }
      val srcLen = sourceFile.length()
      val key = buildKey(category, itemId)
      val rel = relativeFileName(category, itemId)

      mutex.withLock {
        ensureLoadedLocked()
        val destFile = File(cacheRoot, rel)
        destFile.parentFile?.mkdirs()

        // Reuse existing valid hot-cache copy if size matches
        val existing = entries[key]
        if (existing != null &&
          destFile.exists() &&
          destFile.length() == srcLen &&
          (checksumSha256 == null || existing.checksumSha256 == checksumSha256)
        ) {
          entries[key] = existing.copy(lastAccessedMs = System.currentTimeMillis())
          persistIndexLocked()
          return@runCatching destFile
        }

        val budget = _maxBytes.value
        evictForIncomingLocked(incomingBytes = srcLen, protectedKeys = setOf(key), maxBytes = budget)

        val part = File(destFile.parentFile, "${destFile.name}.part")
        if (part.exists()) part.delete()
        copyFileFast(sourceFile, part)
        if (part.length() != srcLen) {
          part.delete()
          throw IOException("حجم النسخة المحلية غير مكتمل")
        }
        if (destFile.exists()) destFile.delete()
        if (!part.renameTo(destFile)) {
          part.copyTo(destFile, overwrite = true)
          part.delete()
        }

        entries[key] = HotCacheEntry(
          cacheKey = key,
          relativeFileName = rel,
          category = category,
          itemId = itemId,
          sizeBytes = srcLen,
          checksumSha256 = checksumSha256,
          lastAccessedMs = System.currentTimeMillis(),
        )
        persistIndexLocked()
        destFile
      }
    }
  }

  suspend fun materializeSafUri(
    category: StorageCategory,
    itemId: String,
    safUri: Uri,
    expectedSizeBytes: Long,
    requirePdfHeader: Boolean = false,
  ): Result<File> = withContext(Dispatchers.IO) {
    runCatching {
      val key = buildKey(category, itemId)
      val rel = relativeFileName(category, itemId)

      mutex.withLock {
        ensureLoadedLocked()
        val destFile = File(cacheRoot, rel)
        destFile.parentFile?.mkdirs()

        if (destFile.exists() &&
          destFile.length() > 1024L &&
          (expectedSizeBytes <= 0L || destFile.length() == expectedSizeBytes) &&
          (!requirePdfHeader || hasPdfHeader(destFile))
        ) {
          val existing = entries[key]
          entries[key] = (existing ?: HotCacheEntry(
            cacheKey = key,
            relativeFileName = rel,
            category = category,
            itemId = itemId,
            sizeBytes = destFile.length(),
          )).copy(lastAccessedMs = System.currentTimeMillis())
          persistIndexLocked()
          return@runCatching destFile
        }

        val budget = _maxBytes.value
        if (expectedSizeBytes > 0L) {
          evictForIncomingLocked(incomingBytes = expectedSizeBytes, protectedKeys = setOf(key), maxBytes = budget)
        }

        val part = File(destFile.parentFile, "${destFile.name}.part")
        if (part.exists()) part.delete()

        withTimeout(SAF_COPY_TIMEOUT_MS) {
          appContext.contentResolver.openInputStream(safUri)?.use { input ->
            FileOutputStream(part).use { output ->
              val buf = ByteArray(IO_BUFFER_BYTES)
              while (true) {
                coroutineContext.ensureActive()
                val r = input.read(buf)
                if (r <= 0) break
                output.write(buf, 0, r)
              }
              output.flush()
            }
          } ?: throw StorageUnavailableException("غير متاح – وصّل الذاكرة أو اختر المجلد من جديد")
        }

        val actualLen = part.length()
        if (actualLen <= 1024L ||
          (expectedSizeBytes > 0L && actualLen != expectedSizeBytes) ||
          (requirePdfHeader && !hasPdfHeader(part))
        ) {
          part.delete()
          throw IOException("ملف النسخة المحلية من الذاكرة الخارجية غير صالح")
        }

        if (destFile.exists()) destFile.delete()
        if (!part.renameTo(destFile)) {
          part.copyTo(destFile, overwrite = true)
          part.delete()
        }

        entries[key] = HotCacheEntry(
          cacheKey = key,
          relativeFileName = rel,
          category = category,
          itemId = itemId,
          sizeBytes = actualLen,
          lastAccessedMs = System.currentTimeMillis(),
        )
        persistIndexLocked()
        destFile
      }
    }
  }

  suspend fun removeEntry(category: StorageCategory, itemId: String) = withContext(Dispatchers.IO) {
    val key = buildKey(category, itemId)
    mutex.withLock {
      ensureLoadedLocked()
      val removed = entries.remove(key)
      val rel = removed?.relativeFileName ?: relativeFileName(category, itemId)
      runCatching { File(cacheRoot, rel).delete() }
      runCatching { File(cacheRoot, "$rel.part").delete() }
      persistIndexLocked()
    }
  }

  /**
   * Deletes ONLY cached copies inside `filesDir/hot_cache/` and resets usage to 0.
   * NEVER deletes downloaded originals on internal/SD/SAF storage or Madinah/Tajweed/Adhan files.
   */
  suspend fun clearAllCachedCopies() = withContext(Dispatchers.IO) {
    mutex.withLock {
      entries.clear()
      cacheRoot.listFiles()?.forEach { child ->
        if (child.isDirectory) child.deleteRecursively() else child.delete()
      }
      _usageBytes.value = 0L
      persistIndexLocked()
    }
  }

  private fun evictForIncomingLocked(
    incomingBytes: Long,
    protectedKeys: Set<String>,
    maxBytes: Long,
  ) {
    val toEvict = HotCacheEvictionPlanner.planEvictions(
      entries = entries.values.toList(),
      maxBytes = maxBytes,
      incomingBytes = incomingBytes,
      protectedKeys = protectedKeys,
    )
    for (victim in toEvict) {
      entries.remove(victim.cacheKey)
      runCatching { File(cacheRoot, victim.relativeFileName).delete() }
    }
  }

  private suspend fun copyFileFast(src: File, dst: File) {
    val total = src.length()
    FileInputStream(src).channel.use { inCh ->
      FileOutputStream(dst).channel.use { outCh ->
        var pos = 0L
        while (pos < total) {
          coroutineContext.ensureActive()
          val transferred = inCh.transferTo(pos, minOf(4L * 1024L * 1024L, total - pos), outCh)
          if (transferred <= 0L) break
          pos += transferred
        }
        outCh.force(false)
      }
    }
  }

  private fun hasPdfHeader(file: File): Boolean {
    if (!file.exists() || !file.isFile || file.length() < 5L) return false
    return runCatching {
      FileInputStream(file).use { input ->
        val buf = ByteArray(5)
        input.read(buf) == 5 &&
          buf[0] == '%'.code.toByte() &&
          buf[1] == 'P'.code.toByte() &&
          buf[2] == 'D'.code.toByte() &&
          buf[3] == 'F'.code.toByte() &&
          buf[4] == '-'.code.toByte()
      }
    }.getOrDefault(false)
  }
}
