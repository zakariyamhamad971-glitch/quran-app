package com.example.data.pdf

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import com.example.data.downloads.DownloadNotificationHelper
import com.example.data.downloads.MushafContentDownloadStore
import com.example.data.downloads.MushafContentDownloadWorker
import com.example.data.downloads.MushafQueueKind
import com.example.data.quran.QuranApiClient
import com.example.data.storage.InsufficientStorageSpaceException
import com.example.data.storage.LocalHotCacheManager
import com.example.data.storage.ResolvedStorageFile
import com.example.data.storage.SegmentedDownloadEngine
import com.example.data.storage.StagingTransferStateMachine
import com.example.data.storage.StorageCategory
import com.example.data.storage.StorageLocationManager
import com.example.data.storage.StorageStagingTransferWorker
import com.example.data.storage.StorageTarget
import com.example.data.storage.StorageTargetKind
import com.example.data.storage.StorageUnavailableException
import com.example.data.storage.TransferStatus
import androidx.work.WorkManager
import com.squareup.moshi.JsonReader
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.CacheControl
import okhttp3.OkHttpClient
import okhttp3.Request
import okio.Buffer
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.ConcurrentHashMap
import javax.net.ssl.SSLException

sealed interface PdfOpenSource {
  val cacheKeyPrefix: String
  val fileLength: Long
  val lastModified: Long

  data class LocalFile(val file: File) : PdfOpenSource {
    override val cacheKeyPrefix: String get() = file.absolutePath
    override val fileLength: Long get() = file.length()
    override val lastModified: Long get() = file.lastModified()
  }

  data class SafUri(
    val mushafId: String,
    val uri: Uri,
    val sizeBytes: Long,
  ) : PdfOpenSource {
    override val cacheKeyPrefix: String get() = "saf:$uri"
    override val fileLength: Long get() = sizeBytes
    override val lastModified: Long get() = 0L
  }
}

object PdfManifestParser {
  private fun JsonReader.nextStringOrNull(): String? {
    return when (peek()) {
      JsonReader.Token.NULL -> {
        nextNull<Unit>()
        null
      }
      JsonReader.Token.STRING, JsonReader.Token.NUMBER -> nextString().trim()
      JsonReader.Token.BOOLEAN -> nextBoolean().toString()
      else -> {
        skipValue()
        null
      }
    }
  }

  private fun JsonReader.nextIntOrNull(): Int? {
    val s = nextStringOrNull() ?: return null
    return s.toIntOrNull() ?: s.toDoubleOrNull()?.toInt()
  }

  private fun JsonReader.nextDoubleOrNull(): Double? {
    val s = nextStringOrNull() ?: return null
    return s.toDoubleOrNull()
  }

  fun parseManifestJson(rawJson: String): List<PdfMushafEntry> {
    val out = ArrayList<PdfMushafEntry>()
    JsonReader.of(Buffer().writeUtf8(rawJson)).use { reader ->
      reader.isLenient = true
      when (reader.peek()) {
        JsonReader.Token.BEGIN_ARRAY -> readEntriesArray(reader, out)
        JsonReader.Token.BEGIN_OBJECT -> {
          var parsedArray = false
          reader.beginObject()
          while (reader.hasNext()) {
            reader.nextName()
            if (!parsedArray && reader.peek() == JsonReader.Token.BEGIN_ARRAY) {
              parsedArray = true
              readEntriesArray(reader, out)
            } else {
              reader.skipValue()
            }
          }
          reader.endObject()
        }
        else -> throw IllegalStateException("تنسيق ملف المصاحف غير صالح")
      }
    }
    return out.sortedBy { it.order }
  }

  private fun readEntriesArray(reader: JsonReader, out: MutableList<PdfMushafEntry>) {
    reader.beginArray()
    while (reader.hasNext()) {
      if (reader.peek() != JsonReader.Token.BEGIN_OBJECT) {
        reader.skipValue()
        continue
      }
      var id = ""
      var order = Int.MAX_VALUE
      var file = ""
      var thumb = ""
      var titleAr = ""
      var riwayaAr = ""
      var pages = 604
      var sizeMB = 0.0
      val apiRiwayaIds = mutableListOf<Int>()
      var cropLeftPt = 0f
      var cropRightPt = 0f
      var kind: String? = null
      val parentIds = mutableListOf<String>()
      var sourceAr: String? = null
      var creditAr: String? = null
      var pageNumberOffset = 0
      val surahStartPages = mutableListOf<Int>()

      reader.beginObject()
      while (reader.hasNext()) {
        when (reader.nextName()) {
          "id" -> id = ColorsGuideParser.normalizeId(reader.nextStringOrNull())
          "order" -> order = reader.nextIntOrNull() ?: Int.MAX_VALUE
          "file" -> file = reader.nextStringOrNull().orEmpty()
          "thumb" -> thumb = reader.nextStringOrNull().orEmpty()
          "titleAr" -> titleAr = reader.nextStringOrNull().orEmpty()
          "riwayaAr" -> riwayaAr = reader.nextStringOrNull().orEmpty()
          "pages" -> pages = (reader.nextIntOrNull() ?: 604).coerceAtLeast(1)
          "sizeMB" -> sizeMB = reader.nextDoubleOrNull() ?: 0.0
          "cropLeftPt" -> cropLeftPt = reader.nextDoubleOrNull()?.toFloat() ?: 0f
          "cropRightPt" -> cropRightPt = reader.nextDoubleOrNull()?.toFloat() ?: 0f
          "kind" -> kind = reader.nextStringOrNull()?.takeIf { it.isNotBlank() }
          "sourceAr" -> sourceAr = reader.nextStringOrNull()?.takeIf { it.isNotBlank() }
          "creditAr" -> creditAr = reader.nextStringOrNull()?.takeIf { it.isNotBlank() }
          "pageNumberOffset" -> pageNumberOffset = reader.nextIntOrNull() ?: 0
          "surahStartPages" -> {
            if (reader.peek() == JsonReader.Token.BEGIN_ARRAY) {
              reader.beginArray()
              while (reader.hasNext()) {
                val p = reader.nextIntOrNull()
                if (p != null) surahStartPages += p
              }
              reader.endArray()
            } else {
              reader.skipValue()
            }
          }
          "parentIds" -> {
            if (reader.peek() == JsonReader.Token.BEGIN_ARRAY) {
              reader.beginArray()
              while (reader.hasNext()) {
                val pId = ColorsGuideParser.normalizeId(reader.nextStringOrNull())
                if (pId.isNotEmpty() && pId !in parentIds) {
                  parentIds += pId
                }
              }
              reader.endArray()
            } else {
              reader.skipValue()
            }
          }
          "apiRiwayaIds" -> {
            if (reader.peek() == JsonReader.Token.BEGIN_ARRAY) {
              reader.beginArray()
              while (reader.hasNext()) {
                val rId = reader.nextIntOrNull()
                if (rId != null) apiRiwayaIds += rId
              }
              reader.endArray()
            } else {
              reader.skipValue()
            }
          }
          else -> reader.skipValue()
        }
      }
      reader.endObject()

      if (id.isNotBlank() && file.isNotBlank()) {
        out += PdfMushafEntry(
          id = id,
          order = order,
          file = file.trimStart('/'),
          thumb = thumb.trimStart('/'),
          titleAr = titleAr.ifBlank { riwayaAr },
          riwayaAr = riwayaAr.ifBlank { titleAr },
          pages = pages,
          sizeMB = sizeMB,
          apiRiwayaIds = apiRiwayaIds,
          cropLeftPt = cropLeftPt,
          cropRightPt = cropRightPt,
          kind = kind,
          parentIds = parentIds,
          sourceAr = sourceAr,
          creditAr = creditAr,
          pageNumberOffset = pageNumberOffset,
          surahStartPages = surahStartPages,
        )
      }
    }
    reader.endArray()
  }

  fun hasPdfMagicHeader(file: File): Boolean {
    if (!file.exists() || file.length() < 5L) return false
    return runCatching {
      FileInputStream(file).use { input ->
        val buf = ByteArray(5)
        val read = input.read(buf)
        read == 5 &&
          buf[0] == '%'.code.toByte() &&
          buf[1] == 'P'.code.toByte() &&
          buf[2] == 'D'.code.toByte() &&
          buf[3] == 'F'.code.toByte() &&
          buf[4] == '-'.code.toByte()
      }
    }.getOrDefault(false)
  }

  /**
   * A local file is stale only if it is empty/missing or if the server's HTTP HEAD Content-Length
   * (checked when online) is known (> 0) and differs from the local file byte length.
   * Never compares against rounded manifest sizeMB, and never rejects a valid file offline.
   */
  fun isStaleByRemoteContentLength(
    localBytes: Long,
    remoteContentLength: Long?,
  ): Boolean {
    if (localBytes <= 0L) return true
    if (remoteContentLength == null || remoteContentLength <= 0L) return false
    return remoteContentLength != localBytes
  }
}

object ColorsGuideParser {
  private fun JsonReader.nextRawScalarString(): String? {
    return when (peek()) {
      JsonReader.Token.NULL -> {
        nextNull<Unit>()
        null
      }
      JsonReader.Token.STRING -> nextString().trim()
      JsonReader.Token.NUMBER -> normalizeNumericId(nextString().trim())
      JsonReader.Token.BOOLEAN -> nextBoolean().toString()
      else -> {
        skipValue()
        null
      }
    }
  }

  private fun normalizeNumericId(raw: String): String {
    val asDouble = raw.toDoubleOrNull()
    if (asDouble != null && asDouble == asDouble.toLong().toDouble()) {
      return asDouble.toLong().toString()
    }
    return raw
  }

  fun normalizeId(raw: String?): String {
    val trimmed = raw?.trim().orEmpty()
    if (trimmed.isEmpty()) return ""
    return normalizeNumericId(trimmed)
  }

  fun parseColorsGuideJson(rawJson: String): ColorsGuideData {
    var version = 1
    val sections = ArrayList<RiwayaColorGuideSection>()
    JsonReader.of(Buffer().writeUtf8(rawJson)).use { reader ->
      reader.isLenient = true
      if (reader.peek() != JsonReader.Token.BEGIN_OBJECT) {
        throw IllegalStateException("تنسيق دليل الألوان غير صالح")
      }
      reader.beginObject()
      while (reader.hasNext()) {
        when (reader.nextName()) {
          "version" -> {
            version = reader.nextRawScalarString()?.toIntOrNull() ?: 1
          }
          "riwayat" -> {
            if (reader.peek() == JsonReader.Token.BEGIN_ARRAY) {
              readRiwayatArray(reader, sections)
            } else {
              reader.skipValue()
            }
          }
          else -> reader.skipValue()
        }
      }
      reader.endObject()
    }
    return ColorsGuideData(version = version, riwayat = sections)
  }

  private fun readRiwayatArray(
    reader: JsonReader,
    out: MutableList<RiwayaColorGuideSection>,
  ) {
    reader.beginArray()
    while (reader.hasNext()) {
      if (reader.peek() != JsonReader.Token.BEGIN_OBJECT) {
        reader.skipValue()
        continue
      }
      var id = ""
      var riwayaAr = ""
      val items = ArrayList<RiwayaColorGuideItem>()
      val notesAr = ArrayList<String>()
      var creditAr: String? = null

      reader.beginObject()
      while (reader.hasNext()) {
        when (reader.nextName()) {
          "id" -> id = reader.nextRawScalarString().orEmpty()
          "riwayaAr" -> riwayaAr = reader.nextRawScalarString().orEmpty()
          "creditAr" -> creditAr = reader.nextRawScalarString()?.takeIf { it.isNotBlank() }
          "notesAr" -> {
            if (reader.peek() == JsonReader.Token.BEGIN_ARRAY) {
              reader.beginArray()
              while (reader.hasNext()) {
                val note = reader.nextRawScalarString()
                if (!note.isNullOrBlank()) {
                  notesAr += note
                }
              }
              reader.endArray()
            } else {
              reader.skipValue()
            }
          }
          "items" -> {
            if (reader.peek() == JsonReader.Token.BEGIN_ARRAY) {
              readItemsArray(reader, items)
            } else {
              reader.skipValue()
            }
          }
          else -> reader.skipValue()
        }
      }
      reader.endObject()

      if (riwayaAr.isNotEmpty() || items.isNotEmpty() || notesAr.isNotEmpty()) {
        out += RiwayaColorGuideSection(
          id = id,
          riwayaAr = riwayaAr,
          items = items,
          notesAr = notesAr,
          creditAr = creditAr,
        )
      }
    }
    reader.endArray()
  }

  private fun readItemsArray(
    reader: JsonReader,
    out: MutableList<RiwayaColorGuideItem>,
  ) {
    reader.beginArray()
    while (reader.hasNext()) {
      if (reader.peek() != JsonReader.Token.BEGIN_OBJECT) {
        reader.skipValue()
        continue
      }
      var label = ""
      var color = ""
      var styleRaw = ""
      var descAr: String? = null

      reader.beginObject()
      while (reader.hasNext()) {
        when (reader.nextName()) {
          "label" -> label = reader.nextRawScalarString().orEmpty()
          "color" -> color = reader.nextRawScalarString().orEmpty()
          "style" -> styleRaw = reader.nextRawScalarString().orEmpty()
          "descAr" -> descAr = reader.nextRawScalarString()?.takeIf { it.isNotBlank() }
          else -> reader.skipValue()
        }
      }
      reader.endObject()

      val style = when (styleRaw.trim().lowercase()) {
        "ring" -> ColorSwatchStyle.RING
        else -> ColorSwatchStyle.FILLED
      }
      if (label.isNotEmpty() || color.isNotEmpty()) {
        out += RiwayaColorGuideItem(
          label = label,
          colorHex = color,
          style = style,
          descAr = descAr,
        )
      }
    }
    reader.endArray()
  }

  fun orderSectionsByManifest(
    sections: List<RiwayaColorGuideSection>,
    manifest: List<PdfMushafEntry>,
  ): List<RiwayaColorGuideSection> {
    if (sections.isEmpty() || manifest.isEmpty()) return sections
    val orderedManifest = manifest.sortedBy { it.order }
    val manifestOrderById = HashMap<String, Int>(orderedManifest.size)
    orderedManifest.forEachIndexed { index, entry ->
      val normId = normalizeId(entry.id)
      if (normId.isNotEmpty() && !manifestOrderById.containsKey(normId)) {
        manifestOrderById[normId] = index
      }
    }
    return sections
      .withIndex()
      .sortedWith(
        compareBy<IndexedValue<RiwayaColorGuideSection>>(
          { manifestOrderById[normalizeId(it.value.id)] ?: Int.MAX_VALUE },
          { it.index },
        ),
      )
      .map { it.value }
  }
}

class PdfMushafRepository private constructor(
  filesDir: File,
  cacheDir: File,
  private val scope: CoroutineScope,
  private val httpClient: OkHttpClient,
  private val storageManager: StorageLocationManager? = null,
  private val appContext: Context? = null,
  private val hotCacheManager: LocalHotCacheManager? = null,
) {
  constructor(
    context: Context,
    scope: CoroutineScope,
    httpClient: OkHttpClient = QuranApiClient.okHttpClient,
    storageManager: StorageLocationManager? = StorageLocationManager.getInstance(context),
  ) : this(
    filesDir = context.filesDir,
    cacheDir = context.cacheDir,
    scope = scope,
    httpClient = httpClient,
    storageManager = storageManager,
    appContext = context.applicationContext,
    hotCacheManager = LocalHotCacheManager.getInstance(context),
  )

  @androidx.annotation.VisibleForTesting
  internal constructor(
    filesDir: File,
    cacheDir: File,
    scope: CoroutineScope,
    httpClient: OkHttpClient = QuranApiClient.okHttpClient,
    @Suppress("UNUSED_PARAMETER") forTesting: Boolean = true,
  ) : this(
    filesDir = filesDir,
    cacheDir = cacheDir,
    scope = scope,
    httpClient = httpClient,
    storageManager = null,
    appContext = null,
    hotCacheManager = null,
  )

  private val persistentDir = File(filesDir, "pdf_mushafs").apply { mkdirs() }
  private val cachePdfDir = File(cacheDir, "pdf_mushafs").apply { mkdirs() }
  private val thumbCacheDir = File(cacheDir, "pdf_thumbs").apply { mkdirs() }
  private val stagingFallbackDir = File(filesDir, "qabasat_staging/pdf_mushafs")
  private val manifestCacheFile = File(persistentDir, "manifest.json")
  private val colorsGuideCacheFile = File(persistentDir, "colors_guide.json")
  private val segmentedEngine = SegmentedDownloadEngine(httpClient)

  private val transferJobs = ConcurrentHashMap<String, Job>()
  private val pendingOfflineCallbacks = ConcurrentHashMap<String, suspend () -> Unit>()
  private val mushafMutexes = ConcurrentHashMap<String, Mutex>()
  private val remoteContentLengthCache = ConcurrentHashMap<String, Long>()
  private val thumbMemoryCache = ConcurrentHashMap<String, Bitmap>()
  @Volatile
  private var lastSafScannedIds: Set<String> = emptySet()
  private val persistentStore: MushafContentDownloadStore? =
    appContext?.let { MushafContentDownloadStore.getInstance(it) }

  private fun mutexFor(mushafId: String): Mutex =
    mushafMutexes.getOrPut(mushafId) { Mutex() }

  private val _transferStates = MutableStateFlow<Map<String, PdfMushafTransferState>>(
    persistentStore?.pdfTransferStates?.value.orEmpty(),
  )
  val transferStates: StateFlow<Map<String, PdfMushafTransferState>> = _transferStates.asStateFlow()

  private val _offlineDownloadedIds = MutableStateFlow<Set<String>>(indexedOfflineIdsFast())
  val offlineDownloadedIds: StateFlow<Set<String>> = _offlineDownloadedIds.asStateFlow()

  private val _localOrCachedIds = MutableStateFlow<Set<String>>(indexedOfflineIdsFast())
  val localOrCachedIds: StateFlow<Set<String>> = _localOrCachedIds.asStateFlow()

  init {
    scope.launch(Dispatchers.IO) {
      refreshOfflineDownloadedIds()
    }
    persistentStore?.let { store ->
      scope.launch(Dispatchers.IO) {
        store.pdfTransferStates.collect { bgMap ->
          _transferStates.update { cur ->
            val streamingOnly = cur.filterValues { it.isStreamingOpen }
            bgMap + streamingOnly
          }
        }
      }
      scope.launch(Dispatchers.IO) {
        store.completedIds.collect { (kind, id) ->
          if (kind == MushafQueueKind.EXTENDED_MUSHAF) {
            refreshFileStateFlows()
            pendingOfflineCallbacks.remove(id)?.invoke()
          }
        }
      }
    }
  }

  private fun offlinePdfFile(id: String): File = File(persistentDir, "$id.pdf")
  private fun cachePdfFile(id: String): File = File(cachePdfDir, "$id.pdf")
  private fun stagingPdfFile(id: String): File =
    storageManager?.stagingFileFor(StorageCategory.PDF_MUSHAFS, "$id.pdf")
      ?: File(stagingFallbackDir, "$id.pdf").apply { parentFile?.mkdirs() }
  private fun thumbFile(id: String): File = File(thumbCacheDir, "$id.img")

  /**
   * Zero-I/O initial seed using only the in-memory `storageManager` index so constructor init
   * never touches disk or SAF providers on the main thread.
   */
  private fun indexedOfflineIdsFast(): Set<String> {
    val storageSnapshot = storageManager?.state?.value ?: return emptySet()
    val unavailableItems = storageSnapshot.unavailableItemsByCategory[StorageCategory.PDF_MUSHAFS].orEmpty()
    val out = HashSet<String>()
    for ((key, loc) in storageSnapshot.itemLocations) {
      if (loc.category != StorageCategory.PDF_MUSHAFS) continue
      val hasStaging = !loc.stagingPath.isNullOrBlank() &&
        StagingTransferStateMachine.isUsableLocally(loc.transferStatus)
      if (hasStaging || !unavailableItems.contains(key)) {
        out += key.removePrefix("${StorageCategory.PDF_MUSHAFS.key}:")
      }
    }
    return out
  }

  private fun scanOfflineDownloadedIds(): Set<String> {
    val out = HashSet<String>()
    val dirs = ArrayList<File>()
    dirs.add(persistentDir)
    storageManager?.detectRemovableSdVolumes()?.forEach { vol ->
      dirs.add(File(File(vol.rootDirPath), StorageCategory.PDF_MUSHAFS.subDirName))
    }
    for (dir in dirs) {
      dir.listFiles()?.forEach { f ->
        if (f.isFile && f.name.endsWith(".pdf") && PdfManifestParser.hasPdfMagicHeader(f)) {
          out += f.name.removeSuffix(".pdf")
        }
      }
    }
    // Include tracked external PDFs (including staged items awaiting background transfer)
    val storageSnapshot = storageManager?.state?.value
    if (storageSnapshot != null) {
      val unavailableItems = storageSnapshot.unavailableItemsByCategory[StorageCategory.PDF_MUSHAFS].orEmpty()
      for ((key, loc) in storageSnapshot.itemLocations) {
        if (loc.category != StorageCategory.PDF_MUSHAFS) continue
        val id = key.removePrefix("${StorageCategory.PDF_MUSHAFS.key}:")
        val stagingOk = !loc.stagingPath.isNullOrBlank() &&
          StagingTransferStateMachine.isUsableLocally(loc.transferStatus) &&
          File(loc.stagingPath).let { it.exists() && PdfManifestParser.hasPdfMagicHeader(it) }
        if (stagingOk || (loc.target.kind == StorageTargetKind.SAF_TREE && !unavailableItems.contains(key))) {
          out += id
        }
      }
    }
    out.addAll(lastSafScannedIds)
    return out
  }

  private fun scanLocalOrCachedIds(): Set<String> {
    val out = scanOfflineDownloadedIds().toHashSet()
    cachePdfDir.listFiles()?.forEach { f ->
      if (f.isFile && f.name.endsWith(".pdf") && PdfManifestParser.hasPdfMagicHeader(f)) {
        out += f.name.removeSuffix(".pdf")
      }
    }
    return out
  }

  private fun refreshFileStateFlows() {
    _offlineDownloadedIds.value = scanOfflineDownloadedIds()
    _localOrCachedIds.value = scanLocalOrCachedIds()
  }

  fun refreshOfflineDownloadedIds() {
    val mgr = storageManager
    scope.launch(Dispatchers.IO) {
      refreshFileStateFlows()
      if (mgr == null) return@launch
      val safTarget = mgr.state.value.effectiveTarget(StorageCategory.PDF_MUSHAFS)
      if (safTarget.kind == StorageTargetKind.SAF_TREE) {
        lastSafScannedIds = mgr.scanSafOfflinePdfIds(safTarget)
        refreshFileStateFlows()
      } else if (lastSafScannedIds.isNotEmpty()) {
        lastSafScannedIds = emptySet()
        refreshFileStateFlows()
      }
    }
  }

  fun isOfflineDownloaded(mushafId: String): Boolean {
    if (_offlineDownloadedIds.value.contains(mushafId)) return true
    return !isLocalFileInvalid(offlinePdfFile(mushafId))
  }

  fun isLocalFileInvalid(file: File): Boolean =
    !file.exists() || file.length() <= 0L || !PdfManifestParser.hasPdfMagicHeader(file)

  private fun fetchRemoteContentLengthOrNull(
    entry: PdfMushafEntry,
    useCached: Boolean = true,
  ): Long? {
    if (useCached) {
      remoteContentLengthCache[entry.id]?.let { return it }
    }
    val url = "$MUSHAF_BASE_URL${entry.file}"
    val req = Request.Builder().url(url).head().build()
    val len = runCatching {
      httpClient.newCall(req).execute().use { resp ->
        if (!resp.isSuccessful) return@use null
        resp.header("Content-Length")?.trim()?.toLongOrNull()?.takeIf { it > 0L }
      }
    }.getOrNull()
    if (len != null && len > 0L) {
      remoteContentLengthCache[entry.id] = len
    }
    return len
  }

  suspend fun isFileStaleOnline(
    file: File,
    entry: PdfMushafEntry,
    forceHeadCheck: Boolean = false,
  ): Boolean = withContext(Dispatchers.IO) {
    if (isLocalFileInvalid(file)) return@withContext true
    val remoteLen = fetchRemoteContentLengthOrNull(entry, useCached = !forceHeadCheck)
    PdfManifestParser.isStaleByRemoteContentLength(file.length(), remoteLen)
  }

  suspend fun pruneStaleFilesAndCollectRedownloadEntries(
    entries: List<PdfMushafEntry>,
    forceHeadCheck: Boolean = false,
    onBeforeDelete: suspend (String) -> Unit = {},
  ): List<PdfMushafEntry> = withContext(Dispatchers.IO) {
    if (entries.isEmpty()) return@withContext emptyList()
    val staleOfflineEntries = ArrayList<PdfMushafEntry>()
    var changed = false

    for (entry in entries) {
      if (transferJobs[entry.id]?.isActive == true) continue
      mutexFor(entry.id).withLock {
        if (transferJobs[entry.id]?.isActive == true) return@withLock
        val offline = offlinePdfFile(entry.id)
        val cached = cachePdfFile(entry.id)
        if (offline.exists() && isFileStaleOnline(offline, entry, forceHeadCheck = forceHeadCheck)) {
          onBeforeDelete(entry.id)
          offline.delete()
          cached.delete()
          staleOfflineEntries += entry
          changed = true
        } else if (cached.exists() && isFileStaleOnline(cached, entry, forceHeadCheck = forceHeadCheck)) {
          onBeforeDelete(entry.id)
          cached.delete()
          changed = true
        }
      }
    }

    if (changed) {
      refreshFileStateFlows()
    }
    staleOfflineEntries
  }

  fun getLocalOrCachedPdfFile(mushafId: String): File? {
    val offline = offlinePdfFile(mushafId)
    if (!isLocalFileInvalid(offline)) return offline
    storageManager?.detectRemovableSdVolumes()?.forEach { vol ->
      val sdFile = File(File(File(vol.rootDirPath), StorageCategory.PDF_MUSHAFS.subDirName), "$mushafId.pdf")
      if (!isLocalFileInvalid(sdFile)) return sdFile
    }
    val cached = cachePdfFile(mushafId)
    if (!isLocalFileInvalid(cached)) return cached
    return null
  }

  suspend fun findExistingOfflineSource(mushafId: String): PdfOpenSource? {
    val mgr = storageManager
    if (mgr != null) {
      val resolved = mgr.findExistingItem(
        category = StorageCategory.PDF_MUSHAFS,
        itemId = mushafId,
        relativePath = "$mushafId.pdf",
        validator = { !isLocalFileInvalid(it) },
        safValidator = { uri, size -> size > 1024L && mgr.hasSafPdfMagicHeader(uri) },
      )
      when (resolved) {
        is ResolvedStorageFile.LocalFile -> return PdfOpenSource.LocalFile(resolved.file)
        is ResolvedStorageFile.SafUri -> return PdfOpenSource.SafUri(mushafId, resolved.uri, resolved.sizeBytes)
        null -> Unit
      }
    } else {
      val offline = offlinePdfFile(mushafId)
      if (!isLocalFileInvalid(offline)) return PdfOpenSource.LocalFile(offline)
    }
    return null
  }

  private fun mapErrorToArabic(error: Throwable, contextLabel: String): String {
    return when (error) {
      is StorageUnavailableException -> error.message ?: "غير متاح – وصّل الذاكرة أو اختر المجلد من جديد"
      is InsufficientStorageSpaceException -> error.message ?: "لا توجد مساحة كافية على موقع التخزين المختار"
      is UnknownHostException, is ConnectException ->
        "لا يوجد اتصال بالإنترنت أثناء $contextLabel"
      is SocketTimeoutException ->
        "انتهت مهلة الاتصال بالخادم أثناء $contextLabel"
      is SSLException ->
        "تعذر تأمين الاتصال بالخادم أثناء $contextLabel"
      else -> "تعذر $contextLabel"
    }
  }

  suspend fun fetchManifest(forceRefresh: Boolean = false): Result<List<PdfMushafEntry>> = withContext(Dispatchers.IO) {
    runCatching {
      val cachedRaw = if (manifestCacheFile.exists() && manifestCacheFile.length() > 0L) {
        runCatching { manifestCacheFile.readText() }.getOrNull()
      } else {
        null
      }

      if (!forceRefresh && !cachedRaw.isNullOrBlank()) {
        // Still try refreshing silently only if needed; or prefer network first and fall back to cache.
      }

      val url = "${MUSHAF_BASE_URL}manifest.json"
      val req = Request.Builder()
        .url(url)
        .cacheControl(CacheControl.FORCE_NETWORK)
        .header("Cache-Control", "no-cache")
        .header("Accept", "application/json")
        .build()
      val fetchedRaw = try {
        httpClient.newCall(req).execute().use { resp ->
          if (!resp.isSuccessful) {
            throw IllegalStateException("تعذر جلب قائمة المصاحف (HTTP ${resp.code})")
          }
          resp.body?.string()?.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("ملف قائمة المصاحف فارغ")
        }
      } catch (e: Exception) {
        if (!cachedRaw.isNullOrBlank()) {
          return@runCatching PdfManifestParser.parseManifestJson(cachedRaw)
        }
        throw IllegalStateException(mapErrorToArabic(e, "جلب قائمة المصاحف"), e)
      }

      val parsed = PdfManifestParser.parseManifestJson(fetchedRaw)
      if (parsed.isEmpty()) {
        if (!cachedRaw.isNullOrBlank()) {
          return@runCatching PdfManifestParser.parseManifestJson(cachedRaw)
        }
        throw IllegalStateException("قائمة المصاحف فارغة")
      }

      val tmp = File(persistentDir, "manifest.json.tmp")
      tmp.writeText(fetchedRaw)
      if (!tmp.renameTo(manifestCacheFile)) {
        manifestCacheFile.writeText(fetchedRaw)
        tmp.delete()
      }
      parsed
    }
  }

  fun readCachedManifestOrEmpty(): List<PdfMushafEntry> {
    if (!manifestCacheFile.exists() || manifestCacheFile.length() == 0L) return emptyList()
    return runCatching {
      PdfManifestParser.parseManifestJson(manifestCacheFile.readText())
    }.getOrElse {
      runCatching { manifestCacheFile.delete() }
      emptyList()
    }
  }

  fun readCachedColorsGuideOrNull(): ColorsGuideData? {
    if (!colorsGuideCacheFile.exists() || colorsGuideCacheFile.length() == 0L) return null
    return runCatching {
      ColorsGuideParser.parseColorsGuideJson(colorsGuideCacheFile.readText())
    }.getOrElse {
      runCatching { colorsGuideCacheFile.delete() }
      null
    }
  }

  suspend fun fetchColorsGuide(): Result<ColorsGuideData> = withContext(Dispatchers.IO) {
    runCatching {
      val cachedData = readCachedColorsGuideOrNull()
      val url = "${MUSHAF_BASE_URL}colors_guide.json"
      val req = Request.Builder()
        .url(url)
        .cacheControl(CacheControl.FORCE_NETWORK)
        .header("Cache-Control", "no-cache")
        .header("Accept", "application/json")
        .build()
      val fetchedRaw = try {
        httpClient.newCall(req).execute().use { resp ->
          if (!resp.isSuccessful) {
            throw IllegalStateException("HTTP ${resp.code}")
          }
          resp.body?.string()?.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("Empty colors_guide.json")
        }
      } catch (e: Exception) {
        if (cachedData != null) {
          return@runCatching cachedData
        }
        throw IllegalStateException("تعذر تحميل دليل الألوان، تحقق من الاتصال", e)
      }

      val parsed = try {
        ColorsGuideParser.parseColorsGuideJson(fetchedRaw)
      } catch (e: Exception) {
        if (cachedData != null) {
          return@runCatching cachedData
        }
        throw IllegalStateException("تعذر تحميل دليل الألوان، تحقق من الاتصال", e)
      }

      val tmp = File(persistentDir, "colors_guide.json.tmp")
      tmp.writeText(fetchedRaw)
      if (!tmp.renameTo(colorsGuideCacheFile)) {
        colorsGuideCacheFile.writeText(fetchedRaw)
        tmp.delete()
      }
      parsed
    }
  }

  suspend fun loadThumbnail(entry: PdfMushafEntry): Bitmap? = withContext(Dispatchers.IO) {
    thumbMemoryCache[entry.id]?.let { return@withContext it }
    if (entry.thumb.isBlank()) return@withContext null

    val localThumb = thumbFile(entry.id)
    if (localThumb.exists() && localThumb.length() > 64L) {
      val decoded = runCatching { decodeSampledThumb(localThumb) }.getOrNull()
      if (decoded != null) {
        thumbMemoryCache[entry.id] = decoded
        return@withContext decoded
      }
      runCatching { localThumb.delete() }
    }

    val url = "$MUSHAF_BASE_URL${entry.thumb}"
    val req = Request.Builder().url(url).build()
    val bytes = runCatching {
      httpClient.newCall(req).execute().use { resp ->
        if (!resp.isSuccessful) return@use null
        resp.body?.bytes()
      }
    }.getOrNull() ?: return@withContext null

    if (bytes.size < 64) return@withContext null
    runCatching {
      val tmp = File(thumbCacheDir, "${entry.id}.img.tmp")
      tmp.writeBytes(bytes)
      if (!tmp.renameTo(localThumb)) {
        localThumb.writeBytes(bytes)
        tmp.delete()
      }
      decodeSampledThumb(localThumb)?.also { bmp ->
        thumbMemoryCache[entry.id] = bmp
      }
    }.getOrNull()
  }

  private fun decodeSampledThumb(file: File): Bitmap? {
    val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.absolutePath, opts)
    if (opts.outWidth <= 0 || opts.outHeight <= 0) return null
    var sample = 1
    while (opts.outWidth / sample > 260 || opts.outHeight / sample > 380) {
      sample *= 2
    }
    val decodeOpts = BitmapFactory.Options().apply {
      inSampleSize = sample
      inPreferredConfig = Bitmap.Config.RGB_565
    }
    return BitmapFactory.decodeFile(file.absolutePath, decodeOpts)
  }

  fun startOfflineDownload(
    entry: PdfMushafEntry,
    targetOverride: StorageTarget? = null,
    onCompleted: suspend () -> Unit = {},
  ) {
    val ctx = appContext
    val store = persistentStore
    if (ctx != null && store != null) {
      pendingOfflineCallbacks[entry.id] = onCompleted
      val chosenTarget = targetOverride
        ?: storageManager?.state?.value?.effectiveTarget(StorageCategory.PDF_MUSHAFS)
        ?: StorageTarget.INTERNAL_DEFAULT
      store.enqueueExtended(entry, chosenTarget)
      MushafContentDownloadWorker.enqueue(ctx)
      return
    }

    if (transferJobs[entry.id]?.isActive == true) return
    val job = scope.launch(Dispatchers.IO) {
      val chosenTarget = targetOverride
        ?: storageManager?.state?.value?.effectiveTarget(StorageCategory.PDF_MUSHAFS)
        ?: StorageTarget.INTERNAL_DEFAULT
      try {
        executeOfflineDownloadSync(
          entry = entry,
          targetOverride = chosenTarget,
          isStillRunnable = { true },
          onProgress = { pct, downloaded, total ->
            updateTransferState(
              PdfMushafTransferState(
                mushafId = entry.id,
                isDownloadingOffline = true,
                progressPercent = pct,
                downloadedBytes = downloaded,
                totalBytes = total,
              ),
            )
          },
        )
        updateTransferState(PdfMushafTransferState(mushafId = entry.id))
        onCompleted()
      } catch (e: CancellationException) {
        updateTransferState(PdfMushafTransferState(mushafId = entry.id))
        throw e
      } catch (e: Exception) {
        updateTransferState(
          PdfMushafTransferState(
            mushafId = entry.id,
            errorMessage = mapErrorToArabic(e, "تنزيل المصحف"),
          ),
        )
      } finally {
        transferJobs.remove(entry.id)
      }
    }
    transferJobs[entry.id] = job
  }

  internal suspend fun executeOfflineDownloadSync(
    entry: PdfMushafEntry,
    targetOverride: StorageTarget? = null,
    isStillRunnable: () -> Boolean = { true },
    onProgress: (progressPercent: Int, downloadedBytes: Long, totalBytes: Long) -> Unit = { _, _, _ -> },
    httpClientOverride: OkHttpClient? = null,
  ) = withContext(Dispatchers.IO) {
    val mgr = storageManager
    val chosenTarget = targetOverride
      ?: mgr?.state?.value?.effectiveTarget(StorageCategory.PDF_MUSHAFS)
      ?: StorageTarget.INTERNAL_DEFAULT
    val estBytes = if (entry.sizeMB > 0.0) (entry.sizeMB * 1024.0 * 1024.0).toLong() else 25L * 1024L * 1024L

    if (mgr != null) {
      mgr.ensureFreeSpace(chosenTarget, StorageCategory.PDF_MUSHAFS, estBytes).getOrThrow()
    }

    val stagingFile = stagingPdfFile(entry.id)
    var verifiedSha256: String? = null
    var verifiedSize = -1L

    mutexFor(entry.id).withLock {
      if (!isStillRunnable()) throw CancellationException("Paused or canceled")

      val cached = cachePdfFile(entry.id)
      if (cached.exists() && isLocalFileInvalid(cached)) {
        cached.delete()
      }
      val hotExisting = hotCacheManager?.getValidCachedFile(
        StorageCategory.PDF_MUSHAFS,
        entry.id,
        validator = { !isLocalFileInvalid(it) },
      )
      val reusableLocal: File? = when {
        hotExisting != null -> hotExisting
        cached.exists() && !isLocalFileInvalid(cached) -> cached
        else -> null
      }

      if (reusableLocal != null) {
        if (mgr != null) {
          mgr.fastLocalCopyFile(reusableLocal, stagingFile, reusableLocal.length())
        } else {
          reusableLocal.copyTo(stagingFile, overwrite = true)
        }
        verifiedSize = stagingFile.length()
        onProgress(99, verifiedSize, verifiedSize)
      } else {
        val url = "$MUSHAF_BASE_URL${entry.file}"
        val estimatedFallback = (entry.sizeMB * 1024.0 * 1024.0).toLong()
        val activeEngine = if (httpClientOverride != null) {
          SegmentedDownloadEngine(httpClientOverride)
        } else {
          segmentedEngine
        }
        val res = activeEngine.downloadToStaging(
          url = url,
          stagingFile = stagingFile,
          expectedMinBytes = 1024L,
          requirePdfMagicHeader = true,
          onProgress = { downloaded, total ->
            if (!isStillRunnable()) {
              throw CancellationException("Paused or canceled")
            }
            val denom = if (total > 0L) total else estimatedFallback
            val pct = if (denom > 0L) {
              ((downloaded * 99L) / denom).toInt().coerceIn(0, 99)
            } else {
              0
            }
            onProgress(pct, downloaded, denom)
          },
        )
        remoteContentLengthCache[entry.id] = res.sizeBytes
        verifiedSha256 = res.sha256Hex
        verifiedSize = res.sizeBytes
      }

      if (!isStillRunnable()) throw CancellationException("Paused or canceled")

      if (chosenTarget.kind == StorageTargetKind.INTERNAL || mgr == null) {
        val internalDest = offlinePdfFile(entry.id)
        internalDest.parentFile?.mkdirs()
        if (internalDest.exists()) internalDest.delete()
        if (!stagingFile.renameTo(internalDest)) {
          stagingFile.copyTo(internalDest, overwrite = true)
          stagingFile.delete()
        }
        mgr?.recordItemLocation(
          category = StorageCategory.PDF_MUSHAFS,
          itemId = entry.id,
          target = StorageTarget.INTERNAL_DEFAULT,
          relativePath = "${entry.id}.pdf",
          safDocumentUri = null,
          sizeBytes = verifiedSize.takeIf { it > 0L } ?: internalDest.length(),
          checksumSha256 = verifiedSha256,
          lastVerifiedAtMs = System.currentTimeMillis(),
          stagingPath = null,
          transferStatus = TransferStatus.COMPLETED,
        )
        refreshFileStateFlows()
      } else {
        hotCacheManager?.putOrTouchFromLocalFile(
          category = StorageCategory.PDF_MUSHAFS,
          itemId = entry.id,
          sourceFile = stagingFile,
          checksumSha256 = verifiedSha256,
        )
        mgr.recordItemLocation(
          category = StorageCategory.PDF_MUSHAFS,
          itemId = entry.id,
          target = chosenTarget,
          relativePath = "${entry.id}.pdf",
          safDocumentUri = null,
          sizeBytes = verifiedSize.takeIf { it > 0L } ?: stagingFile.length(),
          checksumSha256 = verifiedSha256,
          lastVerifiedAtMs = System.currentTimeMillis(),
          stagingPath = stagingFile.absolutePath,
          transferStatus = TransferStatus.STAGED,
        )
        refreshFileStateFlows()
        appContext?.let { ctx ->
          StorageStagingTransferWorker.enqueue(ctx)
        } ?: run {
          mgr.writeFromLocalSourceToTarget(
            sourceFile = stagingFile,
            category = StorageCategory.PDF_MUSHAFS,
            itemId = entry.id,
            relativePath = "${entry.id}.pdf",
            target = chosenTarget,
            mimeType = "application/pdf",
            checksumSha256 = verifiedSha256,
          ).getOrThrow()
          stagingFile.delete()
        }
      }
    }
  }

  suspend fun forceRedownloadOffline(
    entry: PdfMushafEntry,
    targetOverride: StorageTarget? = null,
    onBeforeDelete: suspend () -> Unit = {},
    onCompleted: suspend () -> Unit = {},
  ) {
    withContext(Dispatchers.IO) {
      val prev = transferJobs[entry.id]
      cancelTransfer(entry.id)
      runCatching { prev?.join() }
      mutexFor(entry.id).withLock {
        onBeforeDelete()
        offlinePdfFile(entry.id).delete()
        cachePdfFile(entry.id).delete()
        storageManager?.deleteItemEverywhere(
          category = StorageCategory.PDF_MUSHAFS,
          itemId = entry.id,
          relativePathOrDir = "${entry.id}.pdf",
          isDirectory = false,
        )
        storageManager?.cleanupSafPdfTempForMushaf(entry.id)
        lastSafScannedIds = lastSafScannedIds - entry.id
        remoteContentLengthCache.remove(entry.id)
        refreshFileStateFlows()
      }
    }
    startOfflineDownload(entry, targetOverride = targetOverride, onCompleted = onCompleted)
  }

  suspend fun ensurePdfSourceReadyForReader(
    entry: PdfMushafEntry,
    onBeforeDeleteStale: suspend (String) -> Unit = {},
  ): Result<PdfOpenSource> = withContext(Dispatchers.IO) {
    runCatching {
      transferJobs[entry.id]?.let { inFlight ->
        if (inFlight.isActive) {
          inFlight.join()
        }
      }

      mutexFor(entry.id).withLock {
        transferJobs[entry.id]?.let { inFlight ->
          if (inFlight.isActive) {
            inFlight.join()
          }
        }

        val offline = offlinePdfFile(entry.id)
        var hadInvalidOffline = false
        if (offline.exists()) {
          if (!isLocalFileInvalid(offline)) {
            return@withLock PdfOpenSource.LocalFile(offline)
          }
          onBeforeDeleteStale(entry.id)
          offline.delete()
          hadInvalidOffline = true
          refreshFileStateFlows()
        }

        // Fast internal hot cache or verified staging copy (serves external mushafs instantaneously)
        hotCacheManager?.getValidCachedFile(
          category = StorageCategory.PDF_MUSHAFS,
          itemId = entry.id,
          validator = { !isLocalFileInvalid(it) },
        )?.let { cachedHot ->
          return@withLock PdfOpenSource.LocalFile(cachedHot)
        }

        val trackedEntry = storageManager?.state?.value
          ?.itemLocations
          ?.get(StorageLocationManager.buildItemKey(StorageCategory.PDF_MUSHAFS, entry.id))
        val stagedPath = trackedEntry?.stagingPath
        if (!stagedPath.isNullOrBlank()) {
          val stagedFile = File(stagedPath)
          if (!isLocalFileInvalid(stagedFile)) {
            val hotCopy = hotCacheManager?.putOrTouchFromLocalFile(
              category = StorageCategory.PDF_MUSHAFS,
              itemId = entry.id,
              sourceFile = stagedFile,
              checksumSha256 = trackedEntry.checksumSha256,
            )?.getOrNull()
            return@withLock PdfOpenSource.LocalFile(hotCopy ?: stagedFile)
          }
        }

        // Check SD card & SAF storage locations
        val externalOffline = findExistingOfflineSource(entry.id)
        if (externalOffline != null) {
          return@withLock externalOffline
        }

        // If item was explicitly downloaded to an external location that is currently unplugged/unavailable,
        // surface unavailable error unless a valid stream-cache copy already exists locally.
        val cached = cachePdfFile(entry.id)
        if (cached.exists()) {
          if (!hadInvalidOffline && !isLocalFileInvalid(cached)) {
            return@withLock PdfOpenSource.LocalFile(cached)
          }
          onBeforeDeleteStale(entry.id)
          cached.delete()
          refreshFileStateFlows()
        }

        if (trackedEntry != null && trackedEntry.target.kind != StorageTargetKind.INTERNAL) {
          throw StorageUnavailableException("غير متاح – وصّل الذاكرة أو اختر المجلد من جديد")
        }

        val target = if (hadInvalidOffline) offline else cached
        val estBytes = if (entry.sizeMB > 0.0) (entry.sizeMB * 1024.0 * 1024.0).toLong() else 25L * 1024L * 1024L
        storageManager?.ensureFreeSpace(StorageTarget.INTERNAL_DEFAULT, StorageCategory.PDF_MUSHAFS, estBytes)?.getOrThrow()

        updateTransferState(
          PdfMushafTransferState(
            mushafId = entry.id,
            isDownloadingOffline = hadInvalidOffline,
            isStreamingOpen = !hadInvalidOffline,
            progressPercent = 0,
          ),
        )
        try {
          downloadPdfToTarget(
            entry = entry,
            targetFile = target,
            isOfflineDownload = hadInvalidOffline,
          )
          refreshFileStateFlows()
          updateTransferState(PdfMushafTransferState(mushafId = entry.id))
          PdfOpenSource.LocalFile(target)
        } catch (e: CancellationException) {
          updateTransferState(PdfMushafTransferState(mushafId = entry.id))
          throw e
        } catch (e: Exception) {
          val msg = mapErrorToArabic(e, "فتح المصحف")
          updateTransferState(
            PdfMushafTransferState(
              mushafId = entry.id,
              errorMessage = msg,
            ),
          )
          throw IllegalStateException(msg, e)
        }
      }
    }
  }

  /**
   * Always returns a fast INTERNAL [File] for `PdfRenderer` (from `filesDir/pdf_mushafs`,
   * `filesDir/qabasat_staging`, or `filesDir/hot_cache`). External SD/SAF PDFs are copied
   * asynchronously into the bounded LRU hot cache so slow storage never stalls page flips.
   */
  suspend fun ensurePdfReadyForReader(
    entry: PdfMushafEntry,
    onBeforeDeleteStale: suspend (String) -> Unit = {},
  ): Result<File> = withContext(Dispatchers.IO) {
    ensurePdfSourceReadyForReader(entry, onBeforeDeleteStale).mapCatching { src ->
      when (src) {
        is PdfOpenSource.LocalFile -> {
          val isFastInternal = src.file.absolutePath.startsWith(persistentDir.absolutePath) ||
            src.file.absolutePath.startsWith(cachePdfDir.absolutePath) ||
            src.file.absolutePath.startsWith(stagingFallbackDir.parentFile?.absolutePath ?: "") ||
            src.file.absolutePath.contains("/hot_cache/")
          if (isFastInternal || hotCacheManager == null) {
            src.file
          } else {
            // External SD_APP file: warm into fast internal LRU hot cache
            hotCacheManager.putOrTouchFromLocalFile(
              category = StorageCategory.PDF_MUSHAFS,
              itemId = entry.id,
              sourceFile = src.file,
            ).getOrElse { src.file }
          }
        }
        is PdfOpenSource.SafUri -> {
          val hot = hotCacheManager
          if (hot != null) {
            hot.materializeSafUri(
              category = StorageCategory.PDF_MUSHAFS,
              itemId = entry.id,
              safUri = src.uri,
              expectedSizeBytes = src.sizeBytes,
              requirePdfHeader = true,
            ).getOrThrow()
          } else {
            val mgr = storageManager
              ?: throw StorageUnavailableException("غير متاح – وصّل الذاكرة أو اختر المجلد من جديد")
            mgr.materializeSafPdfToBoundedCache(entry.id, src.uri, src.sizeBytes).getOrThrow()
          }
        }
      }
    }
  }

  suspend fun invalidateAndRedownloadForReader(
    entry: PdfMushafEntry,
    onBeforeDelete: suspend () -> Unit = {},
  ): Result<File> = withContext(Dispatchers.IO) {
    runCatching {
      val prev = transferJobs[entry.id]
      cancelTransfer(entry.id)
      runCatching { prev?.join() }

      mutexFor(entry.id).withLock {
        val offline = offlinePdfFile(entry.id)
        val cached = cachePdfFile(entry.id)
        val preferOfflineTarget = offline.exists()
        onBeforeDelete()
        offline.delete()
        cached.delete()
        File(persistentDir, "${entry.id}.pdf.part").delete()
        File(cachePdfDir, "${entry.id}.pdf.part").delete()
        storageManager?.cleanupSafPdfTempForMushaf(entry.id)
        remoteContentLengthCache.remove(entry.id)
        refreshFileStateFlows()

        val target = if (preferOfflineTarget) offline else cached
        updateTransferState(
          PdfMushafTransferState(
            mushafId = entry.id,
            isDownloadingOffline = preferOfflineTarget,
            isStreamingOpen = !preferOfflineTarget,
            progressPercent = 0,
          ),
        )
        try {
          downloadPdfToTarget(
            entry = entry,
            targetFile = target,
            isOfflineDownload = preferOfflineTarget,
          )
          refreshFileStateFlows()
          updateTransferState(PdfMushafTransferState(mushafId = entry.id))
          target
        } catch (e: CancellationException) {
          updateTransferState(PdfMushafTransferState(mushafId = entry.id))
          throw e
        } catch (e: Exception) {
          val msg = mapErrorToArabic(e, "فتح المصحف")
          updateTransferState(
            PdfMushafTransferState(
              mushafId = entry.id,
              errorMessage = msg,
            ),
          )
          throw IllegalStateException(msg, e)
        }
      }
    }
  }

  private suspend fun downloadPdfToTarget(
    entry: PdfMushafEntry,
    targetFile: File,
    isOfflineDownload: Boolean,
    maxDownloadProgressPercent: Int = 99,
  ): com.example.data.storage.SegmentedDownloadResult = withContext(Dispatchers.IO) {
    val url = "$MUSHAF_BASE_URL${entry.file}"
    val estimatedFallback = (entry.sizeMB * 1024.0 * 1024.0).toLong()
    val res = segmentedEngine.downloadToStaging(
      url = url,
      stagingFile = targetFile,
      expectedMinBytes = 1024L,
      requirePdfMagicHeader = true,
      onProgress = { downloaded, total ->
        val denom = if (total > 0L) total else estimatedFallback
        val pct = if (denom > 0L) {
          ((downloaded * maxDownloadProgressPercent.toLong()) / denom).toInt()
            .coerceIn(0, maxDownloadProgressPercent)
        } else {
          0
        }
        updateTransferState(
          PdfMushafTransferState(
            mushafId = entry.id,
            isDownloadingOffline = isOfflineDownload,
            isStreamingOpen = !isOfflineDownload,
            progressPercent = pct,
            downloadedBytes = downloaded,
            totalBytes = denom,
          ),
        )
      },
    )
    remoteContentLengthCache[entry.id] = res.sizeBytes
    res
  }

  fun pauseOfflineDownload(mushafId: String) {
    persistentStore?.pause(mushafId)
    val ctx = appContext
    if (ctx != null && persistentStore?.hasRunnableTasks() == false) {
      runCatching { WorkManager.getInstance(ctx.applicationContext).cancelUniqueWork(MushafContentDownloadWorker.UNIQUE_WORK_NAME) }
      DownloadNotificationHelper.cancelMushafNotification(ctx)
    }
  }

  fun cancelTransfer(mushafId: String) {
    persistentStore?.cancel(mushafId)
    pendingOfflineCallbacks.remove(mushafId)
    val ctx = appContext
    if (ctx != null && persistentStore?.hasRunnableTasks() == false) {
      runCatching { WorkManager.getInstance(ctx.applicationContext).cancelUniqueWork(MushafContentDownloadWorker.UNIQUE_WORK_NAME) }
      DownloadNotificationHelper.cancelMushafNotification(ctx)
    }
    transferJobs.remove(mushafId)?.cancel()
    File(persistentDir, "$mushafId.pdf.part").delete()
    File(cachePdfDir, "$mushafId.pdf.part").delete()
    File(cachePdfDir, "$mushafId.pdf.safstage").delete()
    File(cachePdfDir, "$mushafId.pdf.safstage.part").delete()
    val staged = stagingPdfFile(mushafId)
    staged.delete()
    File(staged.parentFile, "${staged.name}.part").delete()
    File(staged.parentFile, "${staged.name}.segs").deleteRecursively()
    updateTransferState(PdfMushafTransferState(mushafId = mushafId))
  }

  suspend fun deleteOfflinePdf(mushafId: String) = withContext(Dispatchers.IO) {
    cancelTransfer(mushafId)
    offlinePdfFile(mushafId).delete()
    cachePdfFile(mushafId).delete()
    hotCacheManager?.removeEntry(StorageCategory.PDF_MUSHAFS, mushafId)
    storageManager?.deleteItemEverywhere(
      category = StorageCategory.PDF_MUSHAFS,
      itemId = mushafId,
      relativePathOrDir = "$mushafId.pdf",
      isDirectory = false,
    )
    storageManager?.cleanupSafPdfTempForMushaf(mushafId)
    lastSafScannedIds = lastSafScannedIds - mushafId
    refreshFileStateFlows()
  }

  private fun updateTransferState(state: PdfMushafTransferState) {
    _transferStates.update { it + (state.mushafId to state) }
  }
}
