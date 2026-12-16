package com.example.data.downloads

import android.content.Context
import com.example.data.quran.InsightSourceType
import com.example.data.quran.TafsirDownloadState
import com.example.data.quran.TafsirEditionInfo
import com.example.data.quran.TafsirVerifiedArabicOverrides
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

data class TafsirDownloadTask(
  val edition: TafsirEditionInfo,
  val forceUpdateAllSurahs: Boolean = false,
  val target: StorageTarget = StorageTarget.INTERNAL_DEFAULT,
  val updatedSurahs: Set<Int> = emptySet(),
  val paused: Boolean = false,
  val waitingForNetwork: Boolean = false,
  val completedSurahs: Int = 0,
  val downloadedBytes: Long = 0L,
  val errorMessage: String? = null,
  val updatedAtMs: Long = System.currentTimeMillis(),
) {
  fun toUiState(): TafsirDownloadState = TafsirDownloadState(
    editionId = edition.id,
    isDownloading = !paused && errorMessage == null,
    isPaused = paused,
    isWaitingForNetwork = waitingForNetwork && !paused,
    isUpdating = forceUpdateAllSurahs,
    completedSurahs = completedSurahs.coerceIn(0, 114),
    totalSurahs = 114,
    downloadedBytes = downloadedBytes.coerceAtLeast(0L),
    errorMessage = errorMessage,
  )

  fun toJson(): JSONObject = JSONObject().apply {
    put(
      "edition",
      JSONObject().apply {
        put("id", edition.id)
        put("providerId", edition.providerId)
        put("slug", edition.slug)
        put("nameAr", edition.nameAr)
        put("originalName", edition.originalName)
        put("authorName", edition.authorName)
        put("languageKey", edition.languageKey)
        put("languageLabelAr", edition.languageLabelAr)
        put("type", edition.type.key)
        put("urlPattern", edition.urlPattern)
        put("version", edition.version)
        put("license", edition.license)
        put("attribution", edition.attribution)
        put("sourceName", edition.sourceName)
      },
    )
    put("forceUpdateAllSurahs", forceUpdateAllSurahs)
    put("target", target.toJson())
    put("updatedSurahs", JSONArray(updatedSurahs.sorted()))
    put("paused", paused)
    put("waitingForNetwork", waitingForNetwork)
    put("completedSurahs", completedSurahs)
    put("downloadedBytes", downloadedBytes)
    if (!errorMessage.isNullOrBlank()) {
      put("errorMessage", errorMessage)
    }
    put("updatedAtMs", updatedAtMs)
  }

  companion object {
    fun fromJson(obj: JSONObject?): TafsirDownloadTask? {
      obj ?: return null
      val ed = obj.optJSONObject("edition") ?: return null
      val id = ed.optString("id").trim()
      val slug = ed.optString("slug").trim()
      if (id.isBlank() || slug.isBlank()) return null
      val updatedArr = obj.optJSONArray("updatedSurahs")
      val updated = buildSet {
        if (updatedArr != null) {
          for (i in 0 until updatedArr.length()) {
            val s = updatedArr.optInt(i, -1)
            if (s in 1..114) add(s)
          }
        }
      }
      val sourceName = ed.optString("sourceName", "")
      val langKey = ed.optString("languageKey", "arabic")
      val rawNameAr = ed.optString("nameAr", slug)
      val originalName = ed.optString("originalName").ifBlank { rawNameAr }
      val resolvedNameAr = TafsirVerifiedArabicOverrides.findOverrideName(sourceName, originalName, langKey) ?: originalName
      val edition = TafsirEditionInfo(
        id = id,
        providerId = ed.optString("providerId", "spa5k_tafsir_api"),
        slug = slug,
        nameAr = resolvedNameAr,
        authorName = ed.optString("authorName", ""),
        languageKey = langKey,
        languageLabelAr = ed.optString("languageLabelAr", "العربية"),
        type = InsightSourceType.fromKey(ed.optString("type", "tafsir")),
        urlPattern = ed.optString(
          "urlPattern",
          "https://cdn.jsdelivr.net/gh/spa5k/tafsir_api@main/tafsir/{edition}/{surah}.json",
        ),
        version = ed.optString("version", "1.0.0"),
        license = ed.optString("license", ""),
        attribution = ed.optString("attribution", ""),
        sourceName = sourceName,
        originalName = originalName,
      )
      return TafsirDownloadTask(
        edition = edition,
        forceUpdateAllSurahs = obj.optBoolean("forceUpdateAllSurahs", false),
        target = StorageTarget.fromJson(obj.optJSONObject("target")),
        updatedSurahs = updated,
        paused = obj.optBoolean("paused", false),
        waitingForNetwork = obj.optBoolean("waitingForNetwork", false),
        completedSurahs = obj.optInt("completedSurahs", 0).coerceIn(0, 114),
        downloadedBytes = obj.optLong("downloadedBytes", 0L).coerceAtLeast(0L),
        errorMessage = obj.optString("errorMessage").takeIf { it.isNotBlank() },
        updatedAtMs = obj.optLong("updatedAtMs", System.currentTimeMillis()),
      )
    }
  }
}

/**
 * Process-wide persistent store for Tafsir & Translations downloads so transfers survive
 * Activity closure, backgrounding, swiping from recents, and device restarts.
 */
class TafsirDownloadQueueStore internal constructor(
  filesDir: File,
) {
  companion object {
    private const val QUEUE_FILE_NAME = "tafsir_download_queue.json"

    @Volatile
    private var instance: TafsirDownloadQueueStore? = null

    fun getInstance(context: Context): TafsirDownloadQueueStore {
      return instance ?: synchronized(this) {
        instance ?: TafsirDownloadQueueStore(context.applicationContext.filesDir).also { instance = it }
      }
    }
  }

  private val queueFile = File(filesDir, QUEUE_FILE_NAME)
  private val lock = Any()
  private val tasks = LinkedHashMap<String, TafsirDownloadTask>()

  private val _downloadStates = MutableStateFlow<Map<String, TafsirDownloadState>>(emptyMap())
  val downloadStates: StateFlow<Map<String, TafsirDownloadState>> = _downloadStates.asStateFlow()

  private val _completedEvents = MutableSharedFlow<TafsirEditionInfo>(extraBufferCapacity = 32)
  val completedEvents: SharedFlow<TafsirEditionInfo> = _completedEvents.asSharedFlow()

  @Volatile
  var activeRunningEditionId: String? = null
    private set

  init {
    synchronized(lock) {
      loadFromDiskLocked()
      publishLocked()
    }
  }

  fun enqueueOrResume(
    edition: TafsirEditionInfo,
    forceUpdateAllSurahs: Boolean,
    target: StorageTarget,
    initialCompletedSurahs: Int = 0,
    initialDownloadedBytes: Long = 0L,
  ): TafsirDownloadTask = synchronized(lock) {
    val prev = tasks[edition.id]
    val mergedUpdatedSurahs = if (forceUpdateAllSurahs) {
      if (prev != null && prev.forceUpdateAllSurahs) prev.updatedSurahs else emptySet()
    } else {
      emptySet()
    }
    val completed = maxOf(
      initialCompletedSurahs,
      if (forceUpdateAllSurahs) mergedUpdatedSurahs.size else prev?.completedSurahs ?: 0,
    ).coerceIn(0, 114)
    val bytes = maxOf(initialDownloadedBytes, prev?.downloadedBytes ?: 0L).coerceAtLeast(0L)
    val next = TafsirDownloadTask(
      edition = edition,
      forceUpdateAllSurahs = forceUpdateAllSurahs || (prev?.forceUpdateAllSurahs == true && completed < 114),
      target = target,
      updatedSurahs = mergedUpdatedSurahs,
      paused = false,
      waitingForNetwork = false,
      completedSurahs = completed,
      downloadedBytes = bytes,
      errorMessage = null,
      updatedAtMs = System.currentTimeMillis(),
    )
    tasks[edition.id] = next
    persistLocked()
    publishLocked()
    next
  }

  fun pause(editionId: String): TafsirDownloadTask? = synchronized(lock) {
    val prev = tasks[editionId] ?: return@synchronized null
    val updated = prev.copy(
      paused = true,
      waitingForNetwork = false,
      errorMessage = null,
      updatedAtMs = System.currentTimeMillis(),
    )
    tasks[editionId] = updated
    if (activeRunningEditionId == editionId) {
      activeRunningEditionId = null
    }
    persistLocked()
    publishLocked()
    updated
  }

  fun pauseAllActive(): List<String> = synchronized(lock) {
    val pausedIds = mutableListOf<String>()
    for ((id, task) in tasks) {
      if (!task.paused && task.errorMessage == null) {
        tasks[id] = task.copy(
          paused = true,
          waitingForNetwork = false,
          errorMessage = null,
          updatedAtMs = System.currentTimeMillis(),
        )
        pausedIds += id
      }
    }
    activeRunningEditionId = null
    if (pausedIds.isNotEmpty()) {
      persistLocked()
      publishLocked()
    }
    pausedIds
  }

  fun resume(editionId: String): TafsirDownloadTask? = synchronized(lock) {
    val prev = tasks[editionId] ?: return@synchronized null
    val updated = prev.copy(
      paused = false,
      waitingForNetwork = false,
      errorMessage = null,
      updatedAtMs = System.currentTimeMillis(),
    )
    tasks[editionId] = updated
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

  fun cancel(editionId: String): TafsirDownloadTask? = synchronized(lock) {
    val removed = tasks.remove(editionId)
    if (activeRunningEditionId == editionId) {
      activeRunningEditionId = null
    }
    persistLocked()
    publishLocked()
    removed
  }

  fun cancelAll(): List<TafsirDownloadTask> = synchronized(lock) {
    val removed = tasks.values.toList()
    tasks.clear()
    activeRunningEditionId = null
    persistLocked()
    publishLocked()
    removed
  }

  fun getTask(editionId: String): TafsirDownloadTask? = synchronized(lock) {
    tasks[editionId]
  }

  fun isRunnable(editionId: String): Boolean = synchronized(lock) {
    val t = tasks[editionId] ?: return@synchronized false
    !t.paused && t.errorMessage == null
  }

  fun nextRunnableTask(): TafsirDownloadTask? = synchronized(lock) {
    tasks.values.firstOrNull { !it.paused && it.errorMessage == null }
  }

  fun hasRunnableTasks(): Boolean = synchronized(lock) {
    tasks.values.any { !it.paused && it.errorMessage == null }
  }

  fun markRunning(
    editionId: String,
    completedSurahs: Int,
    downloadedBytes: Long,
  ) = synchronized(lock) {
    val prev = tasks[editionId] ?: return@synchronized
    activeRunningEditionId = editionId
    tasks[editionId] = prev.copy(
      paused = false,
      waitingForNetwork = false,
      completedSurahs = completedSurahs.coerceIn(0, 114),
      downloadedBytes = downloadedBytes.coerceAtLeast(0L),
      errorMessage = null,
      updatedAtMs = System.currentTimeMillis(),
    )
    persistLocked()
    publishLocked()
  }

  fun updateProgress(
    editionId: String,
    completedSurahs: Int,
    downloadedBytes: Long,
    updatedSurahs: Set<Int>? = null,
    persistNow: Boolean = false,
  ) = synchronized(lock) {
    val prev = tasks[editionId] ?: return@synchronized
    val next = prev.copy(
      waitingForNetwork = false,
      completedSurahs = completedSurahs.coerceIn(0, 114),
      downloadedBytes = downloadedBytes.coerceAtLeast(0L),
      updatedSurahs = updatedSurahs ?: prev.updatedSurahs,
      errorMessage = null,
      updatedAtMs = System.currentTimeMillis(),
    )
    tasks[editionId] = next
    if (persistNow || completedSurahs % 5 == 0) {
      persistLocked()
    }
    publishLocked()
  }

  fun markWaitingForNetwork(
    editionId: String,
    completedSurahs: Int,
    downloadedBytes: Long,
  ) = synchronized(lock) {
    val prev = tasks[editionId] ?: return@synchronized
    if (activeRunningEditionId == editionId) activeRunningEditionId = null
    if (prev.paused) return@synchronized
    tasks[editionId] = prev.copy(
      waitingForNetwork = true,
      completedSurahs = completedSurahs.coerceIn(0, 114),
      downloadedBytes = downloadedBytes.coerceAtLeast(0L),
      errorMessage = null,
      updatedAtMs = System.currentTimeMillis(),
    )
    persistLocked()
    publishLocked()
  }

  fun markFailed(
    editionId: String,
    completedSurahs: Int,
    downloadedBytes: Long,
    errorMessage: String,
  ) = synchronized(lock) {
    val prev = tasks[editionId] ?: return@synchronized
    if (activeRunningEditionId == editionId) activeRunningEditionId = null
    if (prev.paused) return@synchronized
    tasks[editionId] = prev.copy(
      waitingForNetwork = false,
      completedSurahs = completedSurahs.coerceIn(0, 114),
      downloadedBytes = downloadedBytes.coerceAtLeast(0L),
      errorMessage = errorMessage,
      updatedAtMs = System.currentTimeMillis(),
    )
    persistLocked()
    publishLocked()
  }

  fun markCompleted(editionId: String): TafsirEditionInfo? {
    val finishedEdition = synchronized(lock) {
      val removed = tasks.remove(editionId)
      if (activeRunningEditionId == editionId) activeRunningEditionId = null
      persistLocked()
      publishLocked()
      removed?.edition
    }
    if (finishedEdition != null) {
      _completedEvents.tryEmit(finishedEdition)
    }
    return finishedEdition
  }

  private fun publishLocked() {
    _downloadStates.value = tasks.mapValues { (_, task) -> task.toUiState() }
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
        val parsed = TafsirDownloadTask.fromJson(arr.optJSONObject(i)) ?: continue
        tasks[parsed.edition.id] = parsed
      }
    }
  }
}
