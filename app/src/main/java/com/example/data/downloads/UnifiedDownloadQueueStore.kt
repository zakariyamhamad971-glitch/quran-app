package com.example.data.downloads

import android.content.Context
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

class UnifiedDownloadQueueStore constructor(
  private val rootDir: File,
) {
  companion object {
    private const val STORE_FILE_NAME = "unified_download_queue.json"
    private const val UI_THROTTLE_MS = 260L
    private const val DISK_PROGRESS_FLUSH_MS = 2_000L
    private const val HUGE_ITEM_BYTES = 50L * 1024L * 1024L
    private const val SMALL_OR_MEDIUM_MAX_BYTES = 20L * 1024L * 1024L

    @Volatile
    private var instance: UnifiedDownloadQueueStore? = null

    fun getInstance(context: Context): UnifiedDownloadQueueStore {
      return instance ?: synchronized(this) {
        instance ?: UnifiedDownloadQueueStore(context.applicationContext.filesDir).also {
          instance = it
        }
      }
    }
  }

  private val queueFile = File(rootDir, STORE_FILE_NAME)
  private val lock = Any()

  private val itemsById = LinkedHashMap<String, UnifiedDownloadItem>()

  private val _itemsState = MutableStateFlow<List<UnifiedDownloadItem>>(emptyList())
  val itemsState: StateFlow<List<UnifiedDownloadItem>> = _itemsState.asStateFlow()

  private val _summaryState = MutableStateFlow(UnifiedQueueSummary())
  val summaryState: StateFlow<UnifiedQueueSummary> = _summaryState.asStateFlow()

  private val _completedEvents = MutableSharedFlow<UnifiedDownloadItem>(extraBufferCapacity = 32)
  val completedEvents: SharedFlow<UnifiedDownloadItem> = _completedEvents.asSharedFlow()

  private var currentMaxConcurrency: Int = 3
  private var adaptiveDegraded: Boolean = false
  private var lastUiEmitMs: Long = 0L
  private var lastDiskProgressFlushMs: Long = 0L

  init {
    rootDir.mkdirs()
    loadFromDiskLocked()
    emitStatesLocked(forceUi = true)
  }

  private fun loadFromDiskLocked() {
    if (!queueFile.exists() || queueFile.length() == 0L) return
    val raw = runCatching { queueFile.readText(Charsets.UTF_8) }.getOrNull() ?: return
    val obj = runCatching { JSONObject(raw) }.getOrNull() ?: return
    val arr = obj.optJSONArray("items") ?: return
    val now = System.currentTimeMillis()
    for (i in 0 until arr.length()) {
      val parsed = UnifiedDownloadItem.fromJson(arr.optJSONObject(i)) ?: continue
      // Normalize any interrupted DOWNLOADING entry on process startup back to QUEUED so it resumes cleanly
      val normalized = if (parsed.status == UnifiedDownloadStatus.DOWNLOADING) {
        parsed.copy(
          status = UnifiedDownloadStatus.QUEUED,
          speedBytesPerSec = 0L,
          updatedAtMs = now,
        )
      } else {
        parsed.copy(speedBytesPerSec = 0L)
      }
      itemsById[normalized.id] = normalized
    }
  }

  private fun persistLocked() {
    runCatching {
      rootDir.mkdirs()
      val arr = JSONArray()
      itemsById.values.forEach { arr.put(it.toJson()) }
      val rootObj = JSONObject().apply {
        put("version", 1)
        put("items", arr)
      }
      val tmp = File(rootDir, "$STORE_FILE_NAME.tmp")
      tmp.writeText(rootObj.toString(), Charsets.UTF_8)
      if (!tmp.renameTo(queueFile)) {
        queueFile.writeText(rootObj.toString(), Charsets.UTF_8)
        tmp.delete()
      }
    }
  }

  private fun emitStatesLocked(forceUi: Boolean) {
    val now = System.currentTimeMillis()
    if (!forceUi && now - lastUiEmitMs < UI_THROTTLE_MS) return
    lastUiEmitMs = now
    val list = itemsById.values.sortedWith(
      compareBy<UnifiedDownloadItem>(
        {
          when (it.status) {
            UnifiedDownloadStatus.DOWNLOADING -> 0
            UnifiedDownloadStatus.QUEUED -> 1
            UnifiedDownloadStatus.WAITING_FOR_NETWORK -> 2
            UnifiedDownloadStatus.WAITING_FOR_WIFI -> 3
            UnifiedDownloadStatus.PAUSED -> 4
            UnifiedDownloadStatus.FAILED -> 5
            UnifiedDownloadStatus.COMPLETED -> 6
          }
        },
        { it.createdAtMs },
        { it.id },
      ),
    )
    _itemsState.value = list
    _summaryState.value = computeSummaryLocked(list)
  }

  private fun computeSummaryLocked(list: List<UnifiedDownloadItem>): UnifiedQueueSummary {
    var active = 0
    var queued = 0
    var waitNet = 0
    var waitWifi = 0
    var paused = 0
    var failed = 0
    var completed = 0
    var totalSpeed = 0L
    var totalDownloaded = 0L
    var totalExpectedKnown = 0L
    var allExpectedKnown = true
    var activeBatchProgressSum = 0f
    var activeBatchCount = 0
    var firstActiveTitle = ""

    for (item in list) {
      when (item.status) {
        UnifiedDownloadStatus.DOWNLOADING -> {
          active++
          totalSpeed += item.speedBytesPerSec
          if (firstActiveTitle.isBlank()) firstActiveTitle = item.titleAr
        }
        UnifiedDownloadStatus.QUEUED -> queued++
        UnifiedDownloadStatus.WAITING_FOR_NETWORK -> waitNet++
        UnifiedDownloadStatus.WAITING_FOR_WIFI -> waitWifi++
        UnifiedDownloadStatus.PAUSED -> paused++
        UnifiedDownloadStatus.FAILED -> failed++
        UnifiedDownloadStatus.COMPLETED -> completed++
      }

      if (item.status != UnifiedDownloadStatus.FAILED) {
        activeBatchCount++
        activeBatchProgressSum += if (item.status == UnifiedDownloadStatus.COMPLETED) 1f else item.progressFraction
        totalDownloaded += item.downloadedBytes
        if (item.expectedBytes > 0L) {
          totalExpectedKnown += item.expectedBytes
        } else {
          allExpectedKnown = false
        }
      }
    }

    val unfinished = active + queued + waitNet + waitWifi
    val batchCount = if (unfinished > 0) (unfinished + completed) else list.size
    val overallPct = when {
      activeBatchCount == 0 -> 0
      totalExpectedKnown > 0L && allExpectedKnown ->
        ((totalDownloaded * 100L) / totalExpectedKnown).toInt().coerceIn(0, 100)
      else -> ((activeBatchProgressSum / activeBatchCount.toFloat()) * 100f).toInt().coerceIn(0, 100)
    }

    val displayIndex = when {
      batchCount == 0 -> 0
      unfinished > 0 -> (completed + active.coerceAtLeast(if (queued > 0) 1 else 0)).coerceIn(1, batchCount)
      else -> completed.coerceAtMost(batchCount)
    }

    return UnifiedQueueSummary(
      totalCount = list.size,
      activeCount = active,
      queuedCount = queued,
      waitingNetworkCount = waitNet,
      waitingWifiCount = waitWifi,
      pausedCount = paused,
      failedCount = failed,
      completedCount = completed,
      totalInBatchCount = batchCount,
      currentDisplayIndex = displayIndex,
      overallPercent = overallPct,
      downloadedBytesTotal = totalDownloaded,
      expectedBytesTotal = if (totalExpectedKnown > 0L) totalExpectedKnown else -1L,
      totalSpeedBytesPerSec = totalSpeed,
      currentMaxConcurrency = currentMaxConcurrency,
      adaptiveDegraded = adaptiveDegraded,
      currentForegroundTitle = firstActiveTitle.ifBlank {
        list.firstOrNull { it.status.isUnfinishedWork }?.titleAr.orEmpty()
      },
    )
  }

  fun setAdaptiveState(maxConcurrency: Int, degraded: Boolean) {
    synchronized(lock) {
      val clamped = maxConcurrency.coerceIn(1, 3)
      if (currentMaxConcurrency == clamped && adaptiveDegraded == degraded) return
      currentMaxConcurrency = clamped
      adaptiveDegraded = degraded
      emitStatesLocked(forceUi = true)
    }
  }

  fun getItem(id: String): UnifiedDownloadItem? = synchronized(lock) { itemsById[id] }

  fun getAllItems(): List<UnifiedDownloadItem> = synchronized(lock) { itemsById.values.toList() }

  fun enqueueBatch(
    items: List<UnifiedDownloadItem>,
    wifiOnly: Boolean = false,
  ): List<UnifiedDownloadItem> = synchronized(lock) {
    val now = System.currentTimeMillis()
    val enqueued = ArrayList<UnifiedDownloadItem>(items.size)
    val initialStatus = if (wifiOnly) UnifiedDownloadStatus.WAITING_FOR_WIFI else UnifiedDownloadStatus.QUEUED

    items.forEachIndexed { idx, raw ->
      val existing = itemsById[raw.id]
      if (existing != null && (existing.status == UnifiedDownloadStatus.DOWNLOADING || existing.status == UnifiedDownloadStatus.QUEUED)) {
        enqueued += existing
        return@forEachIndexed
      }
      val itemToStore = if (existing != null && !existing.status.isTerminal) {
        existing.copy(
          status = initialStatus,
          target = raw.target,
          url = raw.url.ifBlank { existing.url },
          expectedBytes = if (raw.expectedBytes > 0L) raw.expectedBytes else existing.expectedBytes,
          payloadJson = raw.payloadJson.ifBlank { existing.payloadJson },
          failureReason = "",
          speedBytesPerSec = 0L,
          updatedAtMs = now + idx,
        )
      } else {
        raw.copy(
          status = initialStatus,
          downloadedBytes = 0L,
          speedBytesPerSec = 0L,
          completedSubItems = 0,
          completedSubKeys = emptySet(),
          retryCount = 0,
          checksumFailureCount = 0,
          failureReason = "",
          createdAtMs = now + idx,
          updatedAtMs = now + idx,
        )
      }
      itemsById[itemToStore.id] = itemToStore
      enqueued += itemToStore
    }

    persistLocked()
    emitStatesLocked(forceUi = true)
    enqueued
  }

  fun isItemRunnable(id: String): Boolean = synchronized(lock) {
    val st = itemsById[id]?.status ?: return false
    st == UnifiedDownloadStatus.QUEUED || st == UnifiedDownloadStatus.DOWNLOADING
  }

  fun hasUnfinishedWork(): Boolean = synchronized(lock) {
    itemsById.values.any { it.status.isUnfinishedWork }
  }

  fun hasRunnableOrNetworkWaitingWork(): Boolean = synchronized(lock) {
    itemsById.values.any {
      it.status == UnifiedDownloadStatus.QUEUED ||
        it.status == UnifiedDownloadStatus.DOWNLOADING ||
        it.status == UnifiedDownloadStatus.WAITING_FOR_NETWORK
    }
  }

  fun hasWifiOnlyWaitingWork(): Boolean = synchronized(lock) {
    itemsById.values.any { it.status == UnifiedDownloadStatus.WAITING_FOR_WIFI }
  }

  /**
   * Selects up to [maxSlots] runnable items in FIFO order while preventing small/medium
   * downloads from being starved behind huge multi-dozen-MB items.
   */
  fun selectNextDispatchBatch(
    maxSlots: Int,
    inFlightIds: Set<String>,
    isOnline: Boolean,
    isUnmeteredWifi: Boolean,
    allowCellularAutoResume: Boolean,
  ): List<UnifiedDownloadItem> = synchronized(lock) {
    if (maxSlots <= 0) return emptyList()
    val candidates = itemsById.values
      .asSequence()
      .filter { item ->
        if (item.id in inFlightIds) return@filter false
        when (item.status) {
          UnifiedDownloadStatus.QUEUED -> {
            isOnline && (isUnmeteredWifi || allowCellularAutoResume || item.retryCount == 0)
          }
          UnifiedDownloadStatus.WAITING_FOR_NETWORK -> {
            isOnline && (isUnmeteredWifi || allowCellularAutoResume)
          }
          UnifiedDownloadStatus.WAITING_FOR_WIFI -> {
            isOnline && isUnmeteredWifi
          }
          UnifiedDownloadStatus.DOWNLOADING -> false
          UnifiedDownloadStatus.PAUSED,
          UnifiedDownloadStatus.FAILED,
          UnifiedDownloadStatus.COMPLETED -> false
        }
      }
      .sortedWith(compareBy({ it.createdAtMs }, { it.id }))
      .toList()

    if (candidates.size <= maxSlots) return candidates

    val picked = candidates.take(maxSlots).toMutableList()
    val remaining = candidates.drop(maxSlots)

    fun isHuge(item: UnifiedDownloadItem): Boolean =
      item.expectedBytes >= HUGE_ITEM_BYTES ||
        (item.expectedBytes <= 0L && (item.kind == UnifiedDownloadKind.PDF_MUSHAF || item.kind == UnifiedDownloadKind.RECITER))

    fun isSmallOrMedium(item: UnifiedDownloadItem): Boolean =
      item.expectedBytes in 1L until SMALL_OR_MEDIUM_MAX_BYTES ||
        item.kind == UnifiedDownloadKind.ADHAN_AUDIO ||
        item.kind == UnifiedDownloadKind.ADHAN_BACKGROUND ||
        item.kind == UnifiedDownloadKind.AUDIO_SURAH ||
        item.kind == UnifiedDownloadKind.TAFSIR

    if (maxSlots >= 2 && picked.all { isHuge(it) }) {
      val smallCandidate = remaining.firstOrNull { isSmallOrMedium(it) }
      if (smallCandidate != null) {
        picked[picked.lastIndex] = smallCandidate
      }
    }
    return picked
  }

  fun markRunning(id: String): UnifiedDownloadItem? = synchronized(lock) {
    val cur = itemsById[id] ?: return null
    if (cur.status == UnifiedDownloadStatus.PAUSED || cur.status == UnifiedDownloadStatus.COMPLETED || cur.status == UnifiedDownloadStatus.FAILED) {
      return null
    }
    val next = cur.copy(
      status = UnifiedDownloadStatus.DOWNLOADING,
      failureReason = "",
      updatedAtMs = System.currentTimeMillis(),
    )
    itemsById[id] = next
    persistLocked()
    emitStatesLocked(forceUi = true)
    next
  }

  fun updateProgress(
    id: String,
    downloadedBytes: Long,
    expectedBytes: Long = -1L,
    speedBytesPerSec: Long = 0L,
    completedSubItems: Int? = null,
    totalSubItems: Int? = null,
    completedSubKeys: Set<String>? = null,
    etag: String? = null,
    lastModified: String? = null,
    forcePersist: Boolean = false,
  ) = synchronized(lock) {
    val cur = itemsById[id] ?: return
    if (cur.status == UnifiedDownloadStatus.PAUSED || cur.status == UnifiedDownloadStatus.COMPLETED) return

    val now = System.currentTimeMillis()
    val next = cur.copy(
      downloadedBytes = downloadedBytes.coerceAtLeast(cur.downloadedBytes),
      expectedBytes = if (expectedBytes > 0L) expectedBytes else cur.expectedBytes,
      speedBytesPerSec = speedBytesPerSec.coerceAtLeast(0L),
      completedSubItems = completedSubItems ?: cur.completedSubItems,
      totalSubItems = totalSubItems ?: cur.totalSubItems,
      completedSubKeys = completedSubKeys ?: cur.completedSubKeys,
      etag = etag?.takeIf { it.isNotBlank() } ?: cur.etag,
      lastModified = lastModified?.takeIf { it.isNotBlank() } ?: cur.lastModified,
      updatedAtMs = now,
    )
    itemsById[id] = next

    if (forcePersist || now - lastDiskProgressFlushMs >= DISK_PROGRESS_FLUSH_MS) {
      lastDiskProgressFlushMs = now
      persistLocked()
    }
    emitStatesLocked(forceUi = false)
  }

  fun markCompleted(
    id: String,
    finalBytes: Long = -1L,
    completedSubItems: Int? = null,
  ): UnifiedDownloadItem? = synchronized(lock) {
    val cur = itemsById[id] ?: return null
    val resolvedBytes = when {
      finalBytes > 0L -> finalBytes
      cur.expectedBytes > 0L -> cur.expectedBytes
      else -> cur.downloadedBytes
    }
    val done = cur.copy(
      status = UnifiedDownloadStatus.COMPLETED,
      downloadedBytes = resolvedBytes,
      expectedBytes = if (resolvedBytes > 0L) resolvedBytes else cur.expectedBytes,
      speedBytesPerSec = 0L,
      completedSubItems = completedSubItems ?: if (cur.totalSubItems > 0) cur.totalSubItems else cur.completedSubItems,
      failureReason = "",
      updatedAtMs = System.currentTimeMillis(),
    )
    itemsById[id] = done
    persistLocked()
    emitStatesLocked(forceUi = true)
    _completedEvents.tryEmit(done)
    done
  }

  fun markWaitingForNetwork(
    id: String,
    reason: String = "بانتظار عودة الاتصال",
    incrementRetry: Boolean = true,
  ) = synchronized(lock) {
    val cur = itemsById[id] ?: return
    if (cur.status == UnifiedDownloadStatus.PAUSED || cur.status == UnifiedDownloadStatus.COMPLETED || cur.status == UnifiedDownloadStatus.FAILED) return
    itemsById[id] = cur.copy(
      status = UnifiedDownloadStatus.WAITING_FOR_NETWORK,
      speedBytesPerSec = 0L,
      retryCount = if (incrementRetry) cur.retryCount + 1 else cur.retryCount,
      failureReason = reason,
      updatedAtMs = System.currentTimeMillis(),
    )
    persistLocked()
    emitStatesLocked(forceUi = true)
  }

  fun markAllRunningOrQueuedWaitingForNetwork() = synchronized(lock) {
    val now = System.currentTimeMillis()
    var changed = false
    for ((id, item) in itemsById) {
      if (item.status == UnifiedDownloadStatus.DOWNLOADING || item.status == UnifiedDownloadStatus.QUEUED) {
        itemsById[id] = item.copy(
          status = UnifiedDownloadStatus.WAITING_FOR_NETWORK,
          speedBytesPerSec = 0L,
          failureReason = "بانتظار عودة الاتصال",
          updatedAtMs = now,
        )
        changed = true
      }
    }
    if (changed) {
      persistLocked()
      emitStatesLocked(forceUi = true)
    }
  }

  fun markWaitingForWifi(id: String) = synchronized(lock) {
    val cur = itemsById[id] ?: return
    if (cur.status == UnifiedDownloadStatus.COMPLETED || cur.status == UnifiedDownloadStatus.FAILED) return
    itemsById[id] = cur.copy(
      status = UnifiedDownloadStatus.WAITING_FOR_WIFI,
      speedBytesPerSec = 0L,
      failureReason = "في انتظار شبكة واي فاي غير محدودة",
      updatedAtMs = System.currentTimeMillis(),
    )
    persistLocked()
    emitStatesLocked(forceUi = true)
  }

  fun markRequeuedAfterPauseOrStop(id: String) = synchronized(lock) {
    val cur = itemsById[id] ?: return
    if (cur.status == UnifiedDownloadStatus.DOWNLOADING) {
      itemsById[id] = cur.copy(
        status = UnifiedDownloadStatus.QUEUED,
        speedBytesPerSec = 0L,
        updatedAtMs = System.currentTimeMillis(),
      )
      persistLocked()
      emitStatesLocked(forceUi = true)
    }
  }

  fun incrementChecksumFailure(id: String): Int = synchronized(lock) {
    val cur = itemsById[id] ?: return 0
    val nextCount = cur.checksumFailureCount + 1
    itemsById[id] = cur.copy(
      checksumFailureCount = nextCount,
      updatedAtMs = System.currentTimeMillis(),
    )
    persistLocked()
    emitStatesLocked(forceUi = true)
    nextCount
  }

  fun markFailed(id: String, reason: String) = synchronized(lock) {
    val cur = itemsById[id] ?: return
    itemsById[id] = cur.copy(
      status = UnifiedDownloadStatus.FAILED,
      speedBytesPerSec = 0L,
      failureReason = reason.ifBlank { "تعذّر إكمال التحميل" },
      updatedAtMs = System.currentTimeMillis(),
    )
    persistLocked()
    emitStatesLocked(forceUi = true)
  }

  fun pauseItem(id: String): UnifiedDownloadItem? = synchronized(lock) {
    val cur = itemsById[id] ?: return null
    if (cur.status.isTerminal) return cur
    val next = cur.copy(
      status = UnifiedDownloadStatus.PAUSED,
      speedBytesPerSec = 0L,
      updatedAtMs = System.currentTimeMillis(),
    )
    itemsById[id] = next
    persistLocked()
    emitStatesLocked(forceUi = true)
    next
  }

  fun resumeItem(id: String): UnifiedDownloadItem? = synchronized(lock) {
    val cur = itemsById[id] ?: return null
    if (cur.status == UnifiedDownloadStatus.COMPLETED) return cur
    val next = cur.copy(
      status = UnifiedDownloadStatus.QUEUED,
      failureReason = "",
      checksumFailureCount = if (cur.status == UnifiedDownloadStatus.FAILED) 0 else cur.checksumFailureCount,
      updatedAtMs = System.currentTimeMillis(),
    )
    itemsById[id] = next
    persistLocked()
    emitStatesLocked(forceUi = true)
    next
  }

  fun retryItem(id: String): UnifiedDownloadItem? = resumeItem(id)

  fun cancelItem(id: String): UnifiedDownloadItem? = synchronized(lock) {
    val removed = itemsById.remove(id)
    if (removed != null) {
      persistLocked()
      emitStatesLocked(forceUi = true)
    }
    removed
  }

  fun pauseAll() = synchronized(lock) {
    val now = System.currentTimeMillis()
    var changed = false
    for ((id, item) in itemsById) {
      if (item.status.isUnfinishedWork) {
        itemsById[id] = item.copy(
          status = UnifiedDownloadStatus.PAUSED,
          speedBytesPerSec = 0L,
          updatedAtMs = now,
        )
        changed = true
      }
    }
    if (changed) {
      persistLocked()
      emitStatesLocked(forceUi = true)
    }
  }

  fun resumeAll() = synchronized(lock) {
    val now = System.currentTimeMillis()
    var changed = false
    for ((id, item) in itemsById) {
      if (item.status == UnifiedDownloadStatus.PAUSED ||
        item.status == UnifiedDownloadStatus.WAITING_FOR_NETWORK ||
        item.status == UnifiedDownloadStatus.WAITING_FOR_WIFI
      ) {
        itemsById[id] = item.copy(
          status = UnifiedDownloadStatus.QUEUED,
          failureReason = "",
          updatedAtMs = now,
        )
        changed = true
      }
    }
    if (changed) {
      persistLocked()
      emitStatesLocked(forceUi = true)
    }
  }

  fun retryAllFailed() = synchronized(lock) {
    val now = System.currentTimeMillis()
    var changed = false
    for ((id, item) in itemsById) {
      if (item.status == UnifiedDownloadStatus.FAILED) {
        itemsById[id] = item.copy(
          status = UnifiedDownloadStatus.QUEUED,
          failureReason = "",
          checksumFailureCount = 0,
          updatedAtMs = now,
        )
        changed = true
      }
    }
    if (changed) {
      persistLocked()
      emitStatesLocked(forceUi = true)
    }
  }

  fun cancelAll(): List<UnifiedDownloadItem> = synchronized(lock) {
    val removed = itemsById.values.filter { !it.status.isTerminal }
    if (removed.isNotEmpty()) {
      removed.forEach { itemsById.remove(it.id) }
      persistLocked()
      emitStatesLocked(forceUi = true)
    }
    removed
  }

  fun clearCompleted() = synchronized(lock) {
    val removed = itemsById.values.filter { it.status == UnifiedDownloadStatus.COMPLETED }.map { it.id }
    if (removed.isNotEmpty()) {
      removed.forEach { itemsById.remove(it) }
      persistLocked()
      emitStatesLocked(forceUi = true)
    }
  }

  fun promoteWaitingForNetworkToQueued(): Boolean = synchronized(lock) {
    val now = System.currentTimeMillis()
    var changed = false
    for ((id, item) in itemsById) {
      if (item.status == UnifiedDownloadStatus.WAITING_FOR_NETWORK) {
        itemsById[id] = item.copy(
          status = UnifiedDownloadStatus.QUEUED,
          failureReason = "",
          updatedAtMs = now,
        )
        changed = true
      }
    }
    if (changed) {
      persistLocked()
      emitStatesLocked(forceUi = true)
    }
    changed
  }

  fun promoteWaitingForWifiToQueued(): Boolean = synchronized(lock) {
    val now = System.currentTimeMillis()
    var changed = false
    for ((id, item) in itemsById) {
      if (item.status == UnifiedDownloadStatus.WAITING_FOR_WIFI) {
        itemsById[id] = item.copy(
          status = UnifiedDownloadStatus.QUEUED,
          failureReason = "",
          updatedAtMs = now,
        )
        changed = true
      }
    }
    if (changed) {
      persistLocked()
      emitStatesLocked(forceUi = true)
    }
    changed
  }

  fun flushProgressToDisk() = synchronized(lock) {
    persistLocked()
    emitStatesLocked(forceUi = true)
  }
}
