package com.example.update

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject
import java.io.File

data class PersistedAppUpdateTask(
  val remoteBuildNumber: Int,
  val apkUrl: String,
  val fileName: String,
  val targetFileName: String,
  val downloadedBytes: Long = 0L,
  val totalBytes: Long = -1L,
  val progressPercent: Int = 0,
  val paused: Boolean = false,
  val waitingForNetwork: Boolean = false,
  val isRunning: Boolean = false,
  val completedApkPath: String? = null,
  val errorMessage: String? = null,
  val updatedAtMs: Long = System.currentTimeMillis(),
) {
  val isRunnable: Boolean
    get() = !paused && errorMessage == null && completedApkPath == null

  fun toJson(): JSONObject = JSONObject().apply {
    put("remoteBuildNumber", remoteBuildNumber)
    put("apkUrl", apkUrl)
    put("fileName", fileName)
    put("targetFileName", targetFileName)
    put("downloadedBytes", downloadedBytes)
    put("totalBytes", totalBytes)
    put("progressPercent", progressPercent)
    put("paused", paused)
    put("waitingForNetwork", waitingForNetwork)
    put("isRunning", isRunning)
    if (!completedApkPath.isNullOrBlank()) put("completedApkPath", completedApkPath)
    if (!errorMessage.isNullOrBlank()) put("errorMessage", errorMessage)
    put("updatedAtMs", updatedAtMs)
  }

  companion object {
    fun fromJson(obj: JSONObject?): PersistedAppUpdateTask? {
      obj ?: return null
      val build = obj.optInt("remoteBuildNumber", 0)
      val url = obj.optString("apkUrl").trim()
      val target = obj.optString("targetFileName").trim()
      if (build <= 0 || url.isBlank() || target.isBlank()) return null
      return PersistedAppUpdateTask(
        remoteBuildNumber = build,
        apkUrl = url,
        fileName = obj.optString("fileName", "qabasat-update.apk").ifBlank { "qabasat-update.apk" },
        targetFileName = target,
        downloadedBytes = obj.optLong("downloadedBytes", 0L).coerceAtLeast(0L),
        totalBytes = obj.optLong("totalBytes", -1L),
        progressPercent = obj.optInt("progressPercent", 0).coerceIn(-1, 100),
        paused = obj.optBoolean("paused", false),
        waitingForNetwork = obj.optBoolean("waitingForNetwork", false),
        isRunning = false, // Process restarted until worker sets running
        completedApkPath = obj.optString("completedApkPath").takeIf { it.isNotBlank() },
        errorMessage = obj.optString("errorMessage").takeIf { it.isNotBlank() },
        updatedAtMs = obj.optLong("updatedAtMs", System.currentTimeMillis()),
      )
    }
  }
}

class AppUpdateDownloadStore internal constructor(
  filesDir: File,
) {
  companion object {
    private const val QUEUE_FILE_NAME = "app_update_download_queue.json"

    @Volatile
    private var instance: AppUpdateDownloadStore? = null

    fun getInstance(context: Context): AppUpdateDownloadStore {
      return instance ?: synchronized(this) {
        instance ?: AppUpdateDownloadStore(context.applicationContext.filesDir).also { instance = it }
      }
    }
  }

  private val queueFile = File(filesDir, QUEUE_FILE_NAME)
  private val lock = Any()
  private val _taskState = MutableStateFlow<PersistedAppUpdateTask?>(null)
  val taskState: StateFlow<PersistedAppUpdateTask?> = _taskState.asStateFlow()

  private var lastPersistBytes = -1L

  init {
    synchronized(lock) {
      _taskState.value = loadFromDiskLocked()
    }
  }

  fun currentTask(): PersistedAppUpdateTask? = synchronized(lock) { _taskState.value }

  fun hasRunnableTask(): Boolean = synchronized(lock) { _taskState.value?.isRunnable == true }

  fun isRunnable(buildNumber: Int? = null): Boolean = synchronized(lock) {
    val t = _taskState.value ?: return@synchronized false
    t.isRunnable && (buildNumber == null || t.remoteBuildNumber == buildNumber)
  }

  fun enqueue(
    remoteBuildNumber: Int,
    apkUrl: String,
    fileName: String,
    targetFileName: String,
  ): PersistedAppUpdateTask = synchronized(lock) {
    val prev = _taskState.value
    val sameTarget = prev != null && prev.remoteBuildNumber == remoteBuildNumber && prev.targetFileName == targetFileName
    val next = PersistedAppUpdateTask(
      remoteBuildNumber = remoteBuildNumber,
      apkUrl = apkUrl,
      fileName = fileName,
      targetFileName = targetFileName,
      downloadedBytes = if (sameTarget) prev!!.downloadedBytes else 0L,
      totalBytes = if (sameTarget) prev!!.totalBytes else -1L,
      progressPercent = if (sameTarget) prev!!.progressPercent else 0,
      paused = false,
      waitingForNetwork = false,
      isRunning = false,
      completedApkPath = null,
      errorMessage = null,
      updatedAtMs = System.currentTimeMillis(),
    )
    _taskState.value = next
    persistLocked(next)
    next
  }

  fun markRunning() = synchronized(lock) {
    val prev = _taskState.value ?: return@synchronized
    val next = prev.copy(
      paused = false,
      waitingForNetwork = false,
      isRunning = true,
      errorMessage = null,
      updatedAtMs = System.currentTimeMillis(),
    )
    _taskState.value = next
    persistLocked(next)
  }

  fun updateProgress(
    downloadedBytes: Long,
    totalBytes: Long,
    progressPercent: Int,
    persistNow: Boolean = false,
  ) = synchronized(lock) {
    val prev = _taskState.value ?: return@synchronized
    val next = prev.copy(
      downloadedBytes = downloadedBytes,
      totalBytes = totalBytes,
      progressPercent = progressPercent.coerceIn(-1, 100),
      waitingForNetwork = false,
      isRunning = true,
      errorMessage = null,
      updatedAtMs = System.currentTimeMillis(),
    )
    _taskState.value = next
    if (persistNow || downloadedBytes - lastPersistBytes >= 262_144L || progressPercent != prev.progressPercent && progressPercent % 5 == 0) {
      lastPersistBytes = downloadedBytes
      persistLocked(next)
    }
  }

  fun pause(): PersistedAppUpdateTask? = synchronized(lock) {
    val prev = _taskState.value ?: return@synchronized null
    val next = prev.copy(
      paused = true,
      waitingForNetwork = false,
      isRunning = false,
      errorMessage = null,
      updatedAtMs = System.currentTimeMillis(),
    )
    _taskState.value = next
    persistLocked(next)
    next
  }

  fun resume(): PersistedAppUpdateTask? = synchronized(lock) {
    val prev = _taskState.value ?: return@synchronized null
    val next = prev.copy(
      paused = false,
      waitingForNetwork = false,
      isRunning = false,
      errorMessage = null,
      completedApkPath = null,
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
      waitingForNetwork = true,
      isRunning = false,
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
      waitingForNetwork = false,
      isRunning = false,
      errorMessage = message,
      updatedAtMs = System.currentTimeMillis(),
    )
    _taskState.value = next
    persistLocked(next)
  }

  fun markCompleted(apkFilePath: String, totalBytes: Long) = synchronized(lock) {
    val prev = _taskState.value ?: return@synchronized
    val next = prev.copy(
      downloadedBytes = totalBytes,
      totalBytes = totalBytes,
      progressPercent = 100,
      paused = false,
      waitingForNetwork = false,
      isRunning = false,
      completedApkPath = apkFilePath,
      errorMessage = null,
      updatedAtMs = System.currentTimeMillis(),
    )
    _taskState.value = next
    persistLocked(next)
  }

  fun clear(): PersistedAppUpdateTask? = synchronized(lock) {
    val prev = _taskState.value
    _taskState.value = null
    lastPersistBytes = -1L
    persistLocked(null)
    prev
  }

  private fun persistLocked(task: PersistedAppUpdateTask?) {
    runCatching {
      if (task == null) {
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

  private fun loadFromDiskLocked(): PersistedAppUpdateTask? {
    if (!queueFile.exists() || queueFile.length() == 0L) return null
    return runCatching {
      PersistedAppUpdateTask.fromJson(JSONObject(queueFile.readText(Charsets.UTF_8)))
    }.getOrNull()
  }
}
