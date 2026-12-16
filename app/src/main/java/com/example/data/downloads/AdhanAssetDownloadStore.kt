package com.example.data.downloads

import android.content.Context
import com.example.data.prayer.AdhanRecordingItem
import com.example.data.prayer.OnlineAdhanBackgroundOption
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

enum class AdhanAssetKind(val key: String) {
  ADHAN_AUDIO("adhan_audio"),
  ADHAN_BACKGROUND("adhan_background");

  companion object {
    fun fromKey(raw: String?): AdhanAssetKind =
      entries.firstOrNull { it.key == raw } ?: ADHAN_AUDIO
  }
}

data class AdhanAssetTask(
  val id: String,
  val kind: AdhanAssetKind,
  val displayName: String,
  val payloadJson: String,
  val fajrRecordingJson: String? = null,
  val autoApply: Boolean = false,
  val targetPrayerName: String? = null,
  val downloadedBytes: Long = 0L,
  val totalBytes: Long = 0L,
  val progressPercent: Int = 0,
  val paused: Boolean = false,
  val waitingForNetwork: Boolean = false,
  val errorMessage: String? = null,
  val updatedAtMs: Long = System.currentTimeMillis(),
) {
  val isRunnable: Boolean
    get() = !paused && errorMessage == null

  fun parseRecording(): AdhanRecordingItem? = parseRecordingJson(payloadJson)

  fun parseFajrRecording(): AdhanRecordingItem? = fajrRecordingJson?.let { parseRecordingJson(it) }

  fun parseBackgroundOption(): OnlineAdhanBackgroundOption? = runCatching {
    val o = JSONObject(payloadJson)
    OnlineAdhanBackgroundOption(
      id = o.getString("id"),
      titleAr = o.getString("titleAr"),
      thumbUrl = o.optString("thumbUrl"),
      fullUrl = o.optString("fullUrl"),
      attribution = o.optString("attribution", "Wikimedia Commons"),
    )
  }.getOrNull()

  fun toJson(): JSONObject = JSONObject().apply {
    put("id", id)
    put("kind", kind.key)
    put("displayName", displayName)
    put("payloadJson", payloadJson)
    if (!fajrRecordingJson.isNullOrBlank()) put("fajrRecordingJson", fajrRecordingJson)
    put("autoApply", autoApply)
    if (!targetPrayerName.isNullOrBlank()) put("targetPrayerName", targetPrayerName)
    put("downloadedBytes", downloadedBytes)
    put("totalBytes", totalBytes)
    put("progressPercent", progressPercent)
    put("paused", paused)
    put("waitingForNetwork", waitingForNetwork)
    if (!errorMessage.isNullOrBlank()) put("errorMessage", errorMessage)
    put("updatedAtMs", updatedAtMs)
  }

  companion object {
    fun serializeRecording(item: AdhanRecordingItem): String = JSONObject().apply {
      put("id", item.id)
      put("fileName", item.fileName)
      put("arabicTitle", item.arabicTitle)
      item.recordingNumber?.let { put("recordingNumber", it) }
      put("isFajr", item.isFajr)
      put("isHq", item.isHq)
      item.countryAr?.let { put("countryAr", it) }
      item.placeDetailAr?.let { put("placeDetailAr", it) }
      put("sizeBytes", item.sizeBytes)
      put("primaryUrl", item.primaryUrl)
      put("fallbackUrl", item.fallbackUrl)
    }.toString()

    fun parseRecordingJson(raw: String): AdhanRecordingItem? = runCatching {
      val o = JSONObject(raw)
      AdhanRecordingItem(
        id = o.getString("id"),
        fileName = o.getString("fileName"),
        arabicTitle = o.optString("arabicTitle", o.optString("fileName")),
        recordingNumber = if (o.has("recordingNumber")) o.optInt("recordingNumber") else null,
        isFajr = o.optBoolean("isFajr", false),
        isHq = o.optBoolean("isHq", false),
        countryAr = o.optString("countryAr").takeIf { it.isNotBlank() },
        placeDetailAr = o.optString("placeDetailAr").takeIf { it.isNotBlank() },
        sizeBytes = o.optLong("sizeBytes", 0L),
        primaryUrl = o.getString("primaryUrl"),
        fallbackUrl = o.optString("fallbackUrl", o.getString("primaryUrl")),
      )
    }.getOrNull()

    fun serializeBackgroundOption(opt: OnlineAdhanBackgroundOption): String = JSONObject().apply {
      put("id", opt.id)
      put("titleAr", opt.titleAr)
      put("thumbUrl", opt.thumbUrl)
      put("fullUrl", opt.fullUrl)
      put("attribution", opt.attribution)
    }.toString()

    fun fromJson(obj: JSONObject?): AdhanAssetTask? {
      obj ?: return null
      val id = obj.optString("id").trim()
      val payload = obj.optString("payloadJson")
      if (id.isBlank() || payload.isBlank()) return null
      return AdhanAssetTask(
        id = id,
        kind = AdhanAssetKind.fromKey(obj.optString("kind")),
        displayName = obj.optString("displayName", id),
        payloadJson = payload,
        fajrRecordingJson = obj.optString("fajrRecordingJson").takeIf { it.isNotBlank() },
        autoApply = obj.optBoolean("autoApply", false),
        targetPrayerName = obj.optString("targetPrayerName").takeIf { it.isNotBlank() },
        downloadedBytes = obj.optLong("downloadedBytes", 0L).coerceAtLeast(0L),
        totalBytes = obj.optLong("totalBytes", 0L).coerceAtLeast(0L),
        progressPercent = obj.optInt("progressPercent", 0).coerceIn(0, 100),
        paused = obj.optBoolean("paused", false),
        waitingForNetwork = obj.optBoolean("waitingForNetwork", false),
        errorMessage = obj.optString("errorMessage").takeIf { it.isNotBlank() },
        updatedAtMs = obj.optLong("updatedAtMs", System.currentTimeMillis()),
      )
    }
  }
}

data class AdhanAssetCompletionEvent(
  val task: AdhanAssetTask,
  val localPath: String,
)

class AdhanAssetDownloadStore internal constructor(
  filesDir: File,
) {
  companion object {
    private const val QUEUE_FILE_NAME = "adhan_asset_download_queue.json"

    @Volatile
    private var instance: AdhanAssetDownloadStore? = null

    fun getInstance(context: Context): AdhanAssetDownloadStore {
      return instance ?: synchronized(this) {
        instance ?: AdhanAssetDownloadStore(context.applicationContext.filesDir).also { instance = it }
      }
    }
  }

  private val queueFile = File(filesDir, QUEUE_FILE_NAME)
  private val lock = Any()
  private val tasks = LinkedHashMap<String, AdhanAssetTask>()

  private val _tasksState = MutableStateFlow<Map<String, AdhanAssetTask>>(emptyMap())
  val tasksState: StateFlow<Map<String, AdhanAssetTask>> = _tasksState.asStateFlow()

  private val _completedEvents = MutableSharedFlow<AdhanAssetCompletionEvent>(extraBufferCapacity = 32)
  val completedEvents: SharedFlow<AdhanAssetCompletionEvent> = _completedEvents.asSharedFlow()

  private var lastPersistPct = -1

  init {
    synchronized(lock) {
      loadFromDiskLocked()
      publishLocked()
    }
  }

  fun enqueueAudio(
    recording: AdhanRecordingItem,
    fajrRecording: AdhanRecordingItem? = null,
    autoApply: Boolean = false,
    targetPrayerName: String? = null,
  ): AdhanAssetTask = synchronized(lock) {
    val prev = tasks[recording.id]
    val task = AdhanAssetTask(
      id = recording.id,
      kind = AdhanAssetKind.ADHAN_AUDIO,
      displayName = recording.arabicTitle.ifBlank { recording.fileName },
      payloadJson = AdhanAssetTask.serializeRecording(recording),
      fajrRecordingJson = fajrRecording?.let { AdhanAssetTask.serializeRecording(it) },
      autoApply = autoApply,
      targetPrayerName = targetPrayerName,
      downloadedBytes = prev?.downloadedBytes ?: 0L,
      totalBytes = prev?.totalBytes ?: recording.sizeBytes,
      progressPercent = prev?.progressPercent ?: 0,
      paused = false,
      waitingForNetwork = false,
      errorMessage = null,
      updatedAtMs = System.currentTimeMillis(),
    )
    tasks[recording.id] = task
    persistLocked()
    publishLocked()
    task
  }

  fun enqueueBackground(
    option: OnlineAdhanBackgroundOption,
    autoApply: Boolean = true,
  ): AdhanAssetTask = synchronized(lock) {
    val key = "bg_${option.id}"
    val prev = tasks[key]
    val task = AdhanAssetTask(
      id = key,
      kind = AdhanAssetKind.ADHAN_BACKGROUND,
      displayName = option.titleAr,
      payloadJson = AdhanAssetTask.serializeBackgroundOption(option),
      autoApply = autoApply,
      downloadedBytes = prev?.downloadedBytes ?: 0L,
      totalBytes = prev?.totalBytes ?: 0L,
      progressPercent = prev?.progressPercent ?: 0,
      paused = false,
      waitingForNetwork = false,
      errorMessage = null,
      updatedAtMs = System.currentTimeMillis(),
    )
    tasks[key] = task
    persistLocked()
    publishLocked()
    task
  }

  fun getTask(id: String): AdhanAssetTask? = synchronized(lock) { tasks[id] }

  fun nextRunnableTask(): AdhanAssetTask? = synchronized(lock) {
    tasks.values.firstOrNull { it.isRunnable }
  }

  fun hasRunnableTasks(): Boolean = synchronized(lock) {
    tasks.values.any { it.isRunnable }
  }

  fun isRunnable(id: String): Boolean = synchronized(lock) {
    tasks[id]?.isRunnable == true
  }

  fun markRunning(id: String) = synchronized(lock) {
    val prev = tasks[id] ?: return@synchronized
    tasks[id] = prev.copy(
      paused = false,
      waitingForNetwork = false,
      errorMessage = null,
      updatedAtMs = System.currentTimeMillis(),
    )
    persistLocked()
    publishLocked()
  }

  fun updateProgress(
    id: String,
    downloadedBytes: Long,
    totalBytes: Long,
  ) = synchronized(lock) {
    val prev = tasks[id] ?: return@synchronized
    val pct = if (totalBytes > 0L) ((downloadedBytes * 100L) / totalBytes).toInt().coerceIn(0, 100) else prev.progressPercent
    tasks[id] = prev.copy(
      downloadedBytes = downloadedBytes,
      totalBytes = totalBytes,
      progressPercent = pct,
      waitingForNetwork = false,
      errorMessage = null,
      updatedAtMs = System.currentTimeMillis(),
    )
    if (pct != lastPersistPct && (pct % 10 == 0 || pct >= 99)) {
      lastPersistPct = pct
      persistLocked()
    }
    publishLocked()
  }

  fun pause(id: String): AdhanAssetTask? = synchronized(lock) {
    val prev = tasks[id] ?: return@synchronized null
    val updated = prev.copy(
      paused = true,
      waitingForNetwork = false,
      errorMessage = null,
      updatedAtMs = System.currentTimeMillis(),
    )
    tasks[id] = updated
    persistLocked()
    publishLocked()
    updated
  }

  fun pauseAllActive(): List<String> = synchronized(lock) {
    val ids = mutableListOf<String>()
    for ((id, task) in tasks) {
      if (task.isRunnable) {
        tasks[id] = task.copy(
          paused = true,
          waitingForNetwork = false,
          errorMessage = null,
          updatedAtMs = System.currentTimeMillis(),
        )
        ids += id
      }
    }
    if (ids.isNotEmpty()) {
      persistLocked()
      publishLocked()
    }
    ids
  }

  fun resume(id: String): AdhanAssetTask? = synchronized(lock) {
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

  fun markWaitingForNetwork(id: String) = synchronized(lock) {
    val prev = tasks[id] ?: return@synchronized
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
    if (prev.paused) return@synchronized
    tasks[id] = prev.copy(
      waitingForNetwork = false,
      errorMessage = message,
      updatedAtMs = System.currentTimeMillis(),
    )
    persistLocked()
    publishLocked()
  }

  fun markCompleted(id: String, localPath: String): AdhanAssetTask? {
    val removed = synchronized(lock) {
      val item = tasks.remove(id)
      persistLocked()
      publishLocked()
      item
    }
    if (removed != null) {
      _completedEvents.tryEmit(AdhanAssetCompletionEvent(removed, localPath))
    }
    return removed
  }

  fun cancel(id: String): AdhanAssetTask? = synchronized(lock) {
    val removed = tasks.remove(id)
    persistLocked()
    publishLocked()
    removed
  }

  fun cancelAll(): List<AdhanAssetTask> = synchronized(lock) {
    val removed = tasks.values.toList()
    tasks.clear()
    persistLocked()
    publishLocked()
    removed
  }

  private fun publishLocked() {
    _tasksState.value = LinkedHashMap(tasks)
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
        val parsed = AdhanAssetTask.fromJson(arr.optJSONObject(i)) ?: continue
        tasks[parsed.id] = parsed
      }
    }
  }
}
