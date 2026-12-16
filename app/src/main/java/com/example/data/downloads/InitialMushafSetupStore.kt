package com.example.data.downloads

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject
import java.io.File

data class PersistedInitialSetupTask(
  val isScanningCache: Boolean = true,
  val isDownloading: Boolean = false,
  val madinahCompleted: Int = 0,
  val madinahTotal: Int = 1211,
  val tajweedCompleted: Int = 0,
  val tajweedTotal: Int = 604,
  val includeTajweedFallback: Boolean = false,
  val paused: Boolean = false,
  val waitingForNetwork: Boolean = false,
  val completed: Boolean = false,
  val errorMessage: String? = null,
  val updatedAtMs: Long = System.currentTimeMillis(),
) {
  val isRunnable: Boolean
    get() = !completed && !paused && errorMessage == null

  val overallPercent: Int
    get() {
      val total = (madinahTotal + tajweedTotal).coerceAtLeast(1)
      val done = (madinahCompleted + tajweedCompleted).coerceIn(0, total)
      return ((done * 100L) / total).toInt().coerceIn(0, 100)
    }

  fun toJson(): JSONObject = JSONObject().apply {
    put("isScanningCache", isScanningCache)
    put("isDownloading", isDownloading)
    put("madinahCompleted", madinahCompleted)
    put("madinahTotal", madinahTotal)
    put("tajweedCompleted", tajweedCompleted)
    put("tajweedTotal", tajweedTotal)
    put("includeTajweedFallback", includeTajweedFallback)
    put("paused", paused)
    put("waitingForNetwork", waitingForNetwork)
    put("completed", completed)
    if (!errorMessage.isNullOrBlank()) put("errorMessage", errorMessage)
    put("updatedAtMs", updatedAtMs)
  }

  companion object {
    fun fromJson(obj: JSONObject?): PersistedInitialSetupTask? {
      obj ?: return null
      return PersistedInitialSetupTask(
        isScanningCache = false,
        isDownloading = false,
        madinahCompleted = obj.optInt("madinahCompleted", 0).coerceAtLeast(0),
        madinahTotal = obj.optInt("madinahTotal", 1211).coerceAtLeast(1),
        tajweedCompleted = obj.optInt("tajweedCompleted", 0).coerceAtLeast(0),
        tajweedTotal = obj.optInt("tajweedTotal", 604).coerceAtLeast(1),
        includeTajweedFallback = obj.optBoolean("includeTajweedFallback", false),
        paused = obj.optBoolean("paused", false),
        waitingForNetwork = obj.optBoolean("waitingForNetwork", false),
        completed = obj.optBoolean("completed", false),
        errorMessage = obj.optString("errorMessage").takeIf { it.isNotBlank() },
        updatedAtMs = obj.optLong("updatedAtMs", System.currentTimeMillis()),
      )
    }
  }
}

class InitialMushafSetupStore internal constructor(
  filesDir: File,
) {
  companion object {
    private const val QUEUE_FILE_NAME = "initial_setup_download_queue.json"

    @Volatile
    private var instance: InitialMushafSetupStore? = null

    fun getInstance(context: Context): InitialMushafSetupStore {
      return instance ?: synchronized(this) {
        instance ?: InitialMushafSetupStore(context.applicationContext.filesDir).also { instance = it }
      }
    }
  }

  private val queueFile = File(filesDir, QUEUE_FILE_NAME)
  private val lock = Any()
  private val _taskState = MutableStateFlow<PersistedInitialSetupTask?>(null)
  val taskState: StateFlow<PersistedInitialSetupTask?> = _taskState.asStateFlow()

  private var lastPersistedDone = -1

  init {
    synchronized(lock) {
      _taskState.value = loadFromDiskLocked()
    }
  }

  fun currentTask(): PersistedInitialSetupTask? = synchronized(lock) { _taskState.value }

  fun hasRunnableTask(): Boolean = synchronized(lock) { _taskState.value?.isRunnable == true }

  fun isRunnable(): Boolean = synchronized(lock) { _taskState.value?.isRunnable == true }

  fun enqueue(includeTajweedFallback: Boolean): PersistedInitialSetupTask = synchronized(lock) {
    val prev = _taskState.value
    val tajweedTotal = if (includeTajweedFallback) 1208 else 604
    val next = PersistedInitialSetupTask(
      isScanningCache = true,
      isDownloading = true,
      madinahCompleted = prev?.madinahCompleted ?: 0,
      madinahTotal = prev?.madinahTotal ?: 1211,
      tajweedCompleted = prev?.tajweedCompleted ?: 0,
      tajweedTotal = tajweedTotal,
      includeTajweedFallback = includeTajweedFallback,
      paused = false,
      waitingForNetwork = false,
      completed = false,
      errorMessage = null,
      updatedAtMs = System.currentTimeMillis(),
    )
    _taskState.value = next
    persistLocked(next)
    next
  }

  fun updateProgress(
    isScanningCache: Boolean,
    madinahCompleted: Int,
    madinahTotal: Int,
    tajweedCompleted: Int,
    tajweedTotal: Int,
    persistNow: Boolean = false,
  ) = synchronized(lock) {
    val prev = _taskState.value ?: return@synchronized
    val totalDone = madinahCompleted + tajweedCompleted
    val next = prev.copy(
      isScanningCache = isScanningCache,
      isDownloading = true,
      madinahCompleted = madinahCompleted,
      madinahTotal = madinahTotal,
      tajweedCompleted = tajweedCompleted,
      tajweedTotal = tajweedTotal,
      waitingForNetwork = false,
      errorMessage = null,
      updatedAtMs = System.currentTimeMillis(),
    )
    _taskState.value = next
    if (persistNow || totalDone - lastPersistedDone >= 15 || totalDone >= madinahTotal + tajweedTotal) {
      lastPersistedDone = totalDone
      persistLocked(next)
    }
  }

  fun pause(): PersistedInitialSetupTask? = synchronized(lock) {
    val prev = _taskState.value ?: return@synchronized null
    val next = prev.copy(
      isScanningCache = false,
      isDownloading = false,
      paused = true,
      waitingForNetwork = false,
      errorMessage = null,
      updatedAtMs = System.currentTimeMillis(),
    )
    _taskState.value = next
    persistLocked(next)
    next
  }

  fun resume(): PersistedInitialSetupTask? = synchronized(lock) {
    val prev = _taskState.value ?: return@synchronized null
    val next = prev.copy(
      isScanningCache = false,
      isDownloading = true,
      paused = false,
      waitingForNetwork = false,
      completed = false,
      errorMessage = null,
      updatedAtMs = System.currentTimeMillis(),
    )
    _taskState.value = next
    persistLocked(next)
    next
  }

  fun markWaitingForNetwork() = synchronized(lock) {
    val prev = _taskState.value ?: return@synchronized
    if (prev.paused) return@synchronized
    val next = prev.copy(
      isScanningCache = false,
      isDownloading = false,
      waitingForNetwork = true,
      errorMessage = null,
      updatedAtMs = System.currentTimeMillis(),
    )
    _taskState.value = next
    persistLocked(next)
  }

  fun markFailed(message: String) = synchronized(lock) {
    val prev = _taskState.value ?: return@synchronized
    if (prev.paused) return@synchronized
    val next = prev.copy(
      isScanningCache = false,
      isDownloading = false,
      waitingForNetwork = false,
      errorMessage = message,
      updatedAtMs = System.currentTimeMillis(),
    )
    _taskState.value = next
    persistLocked(next)
  }

  fun markCompleted() = synchronized(lock) {
    val prev = _taskState.value
    if (prev != null) {
      val next = prev.copy(
        isScanningCache = false,
        isDownloading = false,
        madinahCompleted = prev.madinahTotal,
        tajweedCompleted = prev.tajweedTotal,
        paused = false,
        waitingForNetwork = false,
        completed = true,
        errorMessage = null,
        updatedAtMs = System.currentTimeMillis(),
      )
      _taskState.value = next
    }
    lastPersistedDone = -1
    persistLocked(null)
  }

  fun clear() = synchronized(lock) {
    _taskState.value = null
    lastPersistedDone = -1
    persistLocked(null)
  }

  private fun persistLocked(task: PersistedInitialSetupTask?) {
    runCatching {
      if (task == null || task.completed) {
        if (queueFile.exists()) queueFile.delete()
        return@runCatching
      }
      queueFile.parentFile?.mkdirs()
      val tmp = File(queueFile.parentFile, "${queueFile.name}.tmp")
      tmp.writeText(task.toJson().toString(), Charsets.UTF_8)
      if (queueFile.exists()) queueFile.delete()
      if (!tmp.renameTo(queueFile)) {
        queueFile.writeText(task.toJson().toString(), Charsets.UTF_8)
        tmp.delete()
      }
    }
  }

  private fun loadFromDiskLocked(): PersistedInitialSetupTask? {
    if (!queueFile.exists() || queueFile.length() == 0L) return null
    return runCatching {
      PersistedInitialSetupTask.fromJson(JSONObject(queueFile.readText(Charsets.UTF_8)))
    }.getOrNull()
  }
}
