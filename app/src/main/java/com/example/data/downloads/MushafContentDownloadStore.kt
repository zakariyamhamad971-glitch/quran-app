package com.example.data.downloads

import android.content.Context
import com.example.data.pdf.PdfManifestParser
import com.example.data.pdf.PdfMushafEntry
import com.example.data.pdf.PdfMushafTransferState
import com.example.data.quran.EditionDownloadProgress
import com.example.data.quran.MushafDownloadState
import com.example.data.storage.StorageTarget
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

enum class MushafQueueKind(val key: String) {
  TEXT_MUSHAF("text"),
  EXTENDED_MUSHAF("extended");

  companion object {
    fun fromKey(raw: String?): MushafQueueKind =
      entries.firstOrNull { it.key == raw } ?: EXTENDED_MUSHAF
  }
}

data class MushafDownloadTask(
  val id: String,
  val kind: MushafQueueKind,
  val displayName: String,
  val extendedEntryJson: String? = null,
  val target: StorageTarget = StorageTarget.INTERNAL_DEFAULT,
  val paused: Boolean = false,
  val waitingForNetwork: Boolean = false,
  val progressPercent: Int = 0,
  val completedFiles: Int = 0,
  val totalFiles: Int = 0,
  val downloadedBytes: Long = 0L,
  val totalBytes: Long = 0L,
  val errorMessage: String? = null,
  val updatedAtMs: Long = System.currentTimeMillis(),
) {
  fun parseExtendedEntry(): PdfMushafEntry? {
    val raw = extendedEntryJson?.takeIf { it.isNotBlank() } ?: return null
    val wrapped = """{"mushafs":[$raw]}"""
    return runCatching { PdfManifestParser.parseManifestJson(wrapped).firstOrNull() }.getOrNull()
  }

  fun toPdfUiState(): PdfMushafTransferState = PdfMushafTransferState(
    mushafId = id,
    isDownloadingOffline = !paused && errorMessage == null,
    isStreamingOpen = false,
    progressPercent = progressPercent.coerceIn(0, 100),
    downloadedBytes = downloadedBytes,
    totalBytes = totalBytes,
    errorMessage = errorMessage,
  )

  fun toTextUiState(): MushafDownloadState = MushafDownloadState(
    mushafId = id,
    isScanningCache = false,
    isDownloading = !paused && errorMessage == null,
    progress = EditionDownloadProgress(
      totalFiles = totalFiles.coerceAtLeast(0),
      completedFiles = completedFiles.coerceIn(0, totalFiles.coerceAtLeast(0)),
    ),
    errorMessage = errorMessage,
    isCompleted = false,
  )

  fun toJson(): JSONObject = JSONObject().apply {
    put("id", id)
    put("kind", kind.key)
    put("displayName", displayName)
    if (!extendedEntryJson.isNullOrBlank()) {
      put("extendedEntryJson", extendedEntryJson)
    }
    put("target", target.toJson())
    put("paused", paused)
    put("waitingForNetwork", waitingForNetwork)
    put("progressPercent", progressPercent)
    put("completedFiles", completedFiles)
    put("totalFiles", totalFiles)
    put("downloadedBytes", downloadedBytes)
    put("totalBytes", totalBytes)
    if (!errorMessage.isNullOrBlank()) {
      put("errorMessage", errorMessage)
    }
    put("updatedAtMs", updatedAtMs)
  }

  companion object {
    fun serializeExtendedEntry(entry: PdfMushafEntry): String = JSONObject().apply {
      put("id", entry.id)
      put("order", entry.order)
      put("file", entry.file)
      put("thumb", entry.thumb)
      put("titleAr", entry.titleAr)
      put("riwayaAr", entry.riwayaAr)
      put("pages", entry.pages)
      put("sizeMB", entry.sizeMB)
      put("apiRiwayaIds", JSONArray(entry.apiRiwayaIds))
      put("cropLeftPt", entry.cropLeftPt.toDouble())
      put("cropRightPt", entry.cropRightPt.toDouble())
      entry.kind?.let { put("kind", it) }
      if (entry.parentIds.isNotEmpty()) put("parentIds", JSONArray(entry.parentIds))
      entry.sourceAr?.let { put("sourceAr", it) }
      entry.creditAr?.let { put("creditAr", it) }
      put("pageNumberOffset", entry.pageNumberOffset)
      if (entry.surahStartPages.isNotEmpty()) put("surahStartPages", JSONArray(entry.surahStartPages))
    }.toString()

    fun fromJson(obj: JSONObject?): MushafDownloadTask? {
      obj ?: return null
      val id = obj.optString("id").trim()
      if (id.isBlank()) return null
      return MushafDownloadTask(
        id = id,
        kind = MushafQueueKind.fromKey(obj.optString("kind")),
        displayName = obj.optString("displayName", id),
        extendedEntryJson = obj.optString("extendedEntryJson").takeIf { it.isNotBlank() },
        target = StorageTarget.fromJson(obj.optJSONObject("target")),
        paused = obj.optBoolean("paused", false),
        waitingForNetwork = obj.optBoolean("waitingForNetwork", false),
        progressPercent = obj.optInt("progressPercent", 0).coerceIn(0, 100),
        completedFiles = obj.optInt("completedFiles", 0).coerceAtLeast(0),
        totalFiles = obj.optInt("totalFiles", 0).coerceAtLeast(0),
        downloadedBytes = obj.optLong("downloadedBytes", 0L).coerceAtLeast(0L),
        totalBytes = obj.optLong("totalBytes", 0L).coerceAtLeast(0L),
        errorMessage = obj.optString("errorMessage").takeIf { it.isNotBlank() },
        updatedAtMs = obj.optLong("updatedAtMs", System.currentTimeMillis()),
      )
    }
  }
}

class MushafContentDownloadStore internal constructor(
  filesDir: File,
) {
  companion object {
    private const val QUEUE_FILE_NAME = "mushaf_download_queue.json"

    @Volatile
    private var instance: MushafContentDownloadStore? = null

    fun getInstance(context: Context): MushafContentDownloadStore {
      return instance ?: synchronized(this) {
        instance ?: MushafContentDownloadStore(context.applicationContext.filesDir).also { instance = it }
      }
    }
  }

  private val queueFile = File(filesDir, QUEUE_FILE_NAME)
  private val lock = Any()
  private val tasks = LinkedHashMap<String, MushafDownloadTask>()

  private val _pdfTransferStates = MutableStateFlow<Map<String, PdfMushafTransferState>>(emptyMap())
  val pdfTransferStates: StateFlow<Map<String, PdfMushafTransferState>> = _pdfTransferStates.asStateFlow()

  private val _textTransferStates = MutableStateFlow<Map<String, MushafDownloadState>>(emptyMap())
  val textTransferStates: StateFlow<Map<String, MushafDownloadState>> = _textTransferStates.asStateFlow()

  private val _completedIds = MutableSharedFlow<Pair<MushafQueueKind, String>>(extraBufferCapacity = 32)
  val completedIds: SharedFlow<Pair<MushafQueueKind, String>> = _completedIds.asSharedFlow()

  @Volatile
  var activeRunningMushafId: String? = null
    private set

  init {
    synchronized(lock) {
      loadFromDiskLocked()
      publishLocked()
    }
  }

  fun enqueueExtended(
    entry: PdfMushafEntry,
    target: StorageTarget,
  ): MushafDownloadTask = synchronized(lock) {
    val prev = tasks[entry.id]
    val next = MushafDownloadTask(
      id = entry.id,
      kind = MushafQueueKind.EXTENDED_MUSHAF,
      displayName = entry.titleAr.ifBlank { entry.riwayaAr },
      extendedEntryJson = MushafDownloadTask.serializeExtendedEntry(entry),
      target = target,
      paused = false,
      waitingForNetwork = false,
      progressPercent = prev?.progressPercent ?: 0,
      downloadedBytes = prev?.downloadedBytes ?: 0L,
      totalBytes = prev?.totalBytes ?: 0L,
      errorMessage = null,
      updatedAtMs = System.currentTimeMillis(),
    )
    tasks[entry.id] = next
    persistLocked()
    publishLocked()
    next
  }

  fun enqueueText(
    id: String,
    displayName: String,
  ): MushafDownloadTask = synchronized(lock) {
    val prev = tasks[id]
    val next = MushafDownloadTask(
      id = id,
      kind = MushafQueueKind.TEXT_MUSHAF,
      displayName = displayName,
      target = StorageTarget.INTERNAL_DEFAULT,
      paused = false,
      waitingForNetwork = false,
      progressPercent = prev?.progressPercent ?: 0,
      completedFiles = prev?.completedFiles ?: 0,
      totalFiles = prev?.totalFiles ?: 0,
      errorMessage = null,
      updatedAtMs = System.currentTimeMillis(),
    )
    tasks[id] = next
    persistLocked()
    publishLocked()
    next
  }

  fun pause(id: String): MushafDownloadTask? = synchronized(lock) {
    val prev = tasks[id] ?: return@synchronized null
    val updated = prev.copy(
      paused = true,
      waitingForNetwork = false,
      errorMessage = null,
      updatedAtMs = System.currentTimeMillis(),
    )
    tasks[id] = updated
    if (activeRunningMushafId == id) activeRunningMushafId = null
    persistLocked()
    publishLocked()
    updated
  }

  fun pauseAllActive(): List<String> = synchronized(lock) {
    val ids = mutableListOf<String>()
    for ((id, task) in tasks) {
      if (!task.paused && task.errorMessage == null) {
        tasks[id] = task.copy(
          paused = true,
          waitingForNetwork = false,
          errorMessage = null,
          updatedAtMs = System.currentTimeMillis(),
        )
        ids += id
      }
    }
    activeRunningMushafId = null
    if (ids.isNotEmpty()) {
      persistLocked()
      publishLocked()
    }
    ids
  }

  fun resume(id: String): MushafDownloadTask? = synchronized(lock) {
    val prev = tasks[id] ?: return@synchronized null
    val updated = prev.copy(
      paused = false,
      waitingForNetwork = false,
      errorMessage = null,
      updatedAtMs = System.currentTimeMillis(),
    )
    tasks[id] = updated
    persistLocked()
    publishLocked()
    updated
  }

  fun resumeAllPaused(): Int = synchronized(lock) {
    var count = 0
    for ((id, task) in tasks) {
      if (task.paused || task.errorMessage != null) {
        tasks[id] = task.copy(
          paused = false,
          waitingForNetwork = false,
          errorMessage = null,
          updatedAtMs = System.currentTimeMillis(),
        )
        count++
      }
    }
    if (count > 0) {
      persistLocked()
      publishLocked()
    }
    count
  }

  fun getTask(id: String): MushafDownloadTask? = synchronized(lock) { tasks[id] }

  fun cancel(id: String): MushafDownloadTask? = synchronized(lock) {
    val removed = tasks.remove(id)
    if (activeRunningMushafId == id) activeRunningMushafId = null
    persistLocked()
    publishLocked()
    removed
  }

  fun cancelAll(): List<MushafDownloadTask> = synchronized(lock) {
    val removed = tasks.values.toList()
    tasks.clear()
    activeRunningMushafId = null
    persistLocked()
    publishLocked()
    removed
  }

  fun nextRunnableTask(): MushafDownloadTask? = synchronized(lock) {
    tasks.values.firstOrNull { !it.paused && it.errorMessage == null }
  }

  fun hasRunnableTasks(): Boolean = synchronized(lock) {
    tasks.values.any { !it.paused && it.errorMessage == null }
  }

  fun isRunnable(id: String): Boolean = synchronized(lock) {
    val t = tasks[id] ?: return@synchronized false
    !t.paused && t.errorMessage == null
  }

  fun markRunning(id: String) = synchronized(lock) {
    val prev = tasks[id] ?: return@synchronized
    activeRunningMushafId = id
    tasks[id] = prev.copy(
      paused = false,
      waitingForNetwork = false,
      errorMessage = null,
      updatedAtMs = System.currentTimeMillis(),
    )
    persistLocked()
    publishLocked()
  }

  fun updateExtendedProgress(
    id: String,
    progressPercent: Int,
    downloadedBytes: Long,
    totalBytes: Long,
  ) = synchronized(lock) {
    val prev = tasks[id] ?: return@synchronized
    val clampedPct = progressPercent.coerceIn(0, 100)
    val shouldPersist = clampedPct != prev.progressPercent && (clampedPct % 5 == 0 || clampedPct >= 99)
    tasks[id] = prev.copy(
      waitingForNetwork = false,
      progressPercent = clampedPct,
      downloadedBytes = downloadedBytes,
      totalBytes = totalBytes,
      errorMessage = null,
      updatedAtMs = System.currentTimeMillis(),
    )
    if (shouldPersist) {
      persistLocked()
    }
    publishLocked()
  }

  fun updateTextProgress(
    id: String,
    completedFiles: Int,
    totalFiles: Int,
  ) = synchronized(lock) {
    val prev = tasks[id] ?: return@synchronized
    val pct = if (totalFiles > 0) ((completedFiles * 100) / totalFiles).coerceIn(0, 100) else 0
    val shouldPersist = (completedFiles % 10 == 0) || completedFiles >= totalFiles || pct != prev.progressPercent && pct % 10 == 0
    tasks[id] = prev.copy(
      waitingForNetwork = false,
      progressPercent = pct,
      completedFiles = completedFiles,
      totalFiles = totalFiles,
      errorMessage = null,
      updatedAtMs = System.currentTimeMillis(),
    )
    if (shouldPersist) {
      persistLocked()
    }
    publishLocked()
  }

  fun markWaitingForNetwork(id: String) = synchronized(lock) {
    val prev = tasks[id] ?: return@synchronized
    if (activeRunningMushafId == id) activeRunningMushafId = null
    if (prev.paused) return@synchronized
    tasks[id] = prev.copy(
      waitingForNetwork = true,
      errorMessage = null,
      updatedAtMs = System.currentTimeMillis(),
    )
    persistLocked()
    publishLocked()
  }

  fun markFailed(id: String, message: String) = synchronized(lock) {
    val prev = tasks[id] ?: return@synchronized
    if (activeRunningMushafId == id) activeRunningMushafId = null
    if (prev.paused) return@synchronized
    tasks[id] = prev.copy(
      waitingForNetwork = false,
      errorMessage = message,
      updatedAtMs = System.currentTimeMillis(),
    )
    persistLocked()
    publishLocked()
  }

  fun markCompleted(id: String): MushafDownloadTask? {
    val removed = synchronized(lock) {
      val item = tasks.remove(id)
      if (activeRunningMushafId == id) activeRunningMushafId = null
      persistLocked()
      publishLocked()
      item
    }
    if (removed != null) {
      _completedIds.tryEmit(removed.kind to removed.id)
    }
    return removed
  }

  private fun publishLocked() {
    val pdfMap = LinkedHashMap<String, PdfMushafTransferState>()
    val textMap = LinkedHashMap<String, MushafDownloadState>()
    for ((id, task) in tasks) {
      when (task.kind) {
        MushafQueueKind.EXTENDED_MUSHAF -> pdfMap[id] = task.toPdfUiState()
        MushafQueueKind.TEXT_MUSHAF -> textMap[id] = task.toTextUiState()
      }
    }
    _pdfTransferStates.value = pdfMap
    _textTransferStates.value = textMap
  }

  private fun persistLocked() {
    runCatching {
      if (tasks.isEmpty()) {
        if (queueFile.exists()) queueFile.delete()
        return@runCatching
      }
      val arr = JSONArray()
      tasks.values.forEach { arr.put(it.toJson()) }
      queueFile.parentFile?.mkdirs()
      val tmp = File(queueFile.parentFile, "${queueFile.name}.tmp")
      tmp.writeText(arr.toString(), Charsets.UTF_8)
      if (queueFile.exists()) queueFile.delete()
      if (!tmp.renameTo(queueFile)) {
        queueFile.writeText(arr.toString(), Charsets.UTF_8)
        tmp.delete()
      }
    }
  }

  private fun loadFromDiskLocked() {
    if (!queueFile.exists() || queueFile.length() == 0L) return
    runCatching {
      val arr = JSONArray(queueFile.readText(Charsets.UTF_8))
      for (i in 0 until arr.length()) {
        val parsed = MushafDownloadTask.fromJson(arr.optJSONObject(i)) ?: continue
        tasks[parsed.id] = parsed
      }
    }
  }
}
