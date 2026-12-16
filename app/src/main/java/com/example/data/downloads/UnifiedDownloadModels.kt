package com.example.data.downloads

import androidx.compose.runtime.Immutable
import com.example.data.storage.StorageTarget
import org.json.JSONArray
import org.json.JSONObject

enum class UnifiedDownloadKind(val key: String, val labelAr: String) {
  TAFSIR("tafsir", "تفسير / ترجمة"),
  RECITER("reciter", "مصحف مرتل (قارئ)"),
  AUDIO_SURAH("audio_surah", "سورة صوتية"),
  TEXT_MUSHAF("text_mushaf", "مصحف نصي"),
  PDF_MUSHAF("pdf_mushaf", "مصحف روايات"),
  ADHAN_AUDIO("adhan_audio", "صوت مؤذن"),
  ADHAN_BACKGROUND("adhan_bg", "خلفية أذان");

  companion object {
    fun fromKey(key: String?): UnifiedDownloadKind =
      entries.firstOrNull { it.key == key } ?: PDF_MUSHAF
  }
}

enum class UnifiedDownloadStatus(
  val key: String,
  val labelAr: String,
  val isTerminal: Boolean,
  val isUnfinishedWork: Boolean,
) {
  QUEUED("queued", "في الانتظار", isTerminal = false, isUnfinishedWork = true),
  DOWNLOADING("downloading", "جارٍ", isTerminal = false, isUnfinishedWork = true),
  WAITING_FOR_NETWORK("waiting_network", "في انتظار الاتصال", isTerminal = false, isUnfinishedWork = true),
  WAITING_FOR_WIFI("waiting_wifi", "في انتظار الواي فاي", isTerminal = false, isUnfinishedWork = true),
  PAUSED("paused", "متوقف", isTerminal = false, isUnfinishedWork = false),
  FAILED("failed", "فشل", isTerminal = true, isUnfinishedWork = false),
  COMPLETED("completed", "اكتمل", isTerminal = true, isUnfinishedWork = false);

  companion object {
    fun fromKey(key: String?): UnifiedDownloadStatus =
      entries.firstOrNull { it.key == key } ?: QUEUED
  }
}

@Immutable
data class UnifiedDownloadItem(
  val id: String,
  val kind: UnifiedDownloadKind,
  val titleAr: String,
  val subtitleAr: String = "",
  val url: String = "",
  val target: StorageTarget = StorageTarget.INTERNAL_DEFAULT,
  val status: UnifiedDownloadStatus = UnifiedDownloadStatus.QUEUED,
  val downloadedBytes: Long = 0L,
  /** -1L means unknown size; never fabricated. */
  val expectedBytes: Long = -1L,
  val speedBytesPerSec: Long = 0L,
  val completedSubItems: Int = 0,
  val totalSubItems: Int = 0,
  val completedSubKeys: Set<String> = emptySet(),
  val etag: String = "",
  val lastModified: String = "",
  val retryCount: Int = 0,
  val checksumFailureCount: Int = 0,
  val failureReason: String = "",
  val payloadJson: String = "",
  val createdAtMs: Long = System.currentTimeMillis(),
  val updatedAtMs: Long = System.currentTimeMillis(),
) {
  val progressFraction: Float
    get() = when {
      status == UnifiedDownloadStatus.COMPLETED -> 1f
      expectedBytes > 0L -> (downloadedBytes.toFloat() / expectedBytes.toFloat()).coerceIn(0f, 1f)
      totalSubItems > 0 -> (completedSubItems.toFloat() / totalSubItems.toFloat()).coerceIn(0f, 1f)
      else -> 0f
    }

  val progressPercent: Int
    get() = (progressFraction * 100f).toInt().coerceIn(0, 100)

  fun toJson(): JSONObject = JSONObject().apply {
    put("id", id)
    put("kind", kind.key)
    put("titleAr", titleAr)
    put("subtitleAr", subtitleAr)
    put("url", url)
    put("target", target.toJson())
    put("status", status.key)
    put("downloadedBytes", downloadedBytes)
    put("expectedBytes", expectedBytes)
    put("speedBytesPerSec", speedBytesPerSec)
    put("completedSubItems", completedSubItems)
    put("totalSubItems", totalSubItems)
    put("completedSubKeys", JSONArray().apply { completedSubKeys.sorted().forEach { put(it) } })
    put("etag", etag)
    put("lastModified", lastModified)
    put("retryCount", retryCount)
    put("checksumFailureCount", checksumFailureCount)
    put("failureReason", failureReason)
    put("payloadJson", payloadJson)
    put("createdAtMs", createdAtMs)
    put("updatedAtMs", updatedAtMs)
  }

  companion object {
    fun buildId(kind: UnifiedDownloadKind, rawId: String): String = "${kind.key}:$rawId"

    fun fromJson(obj: JSONObject?): UnifiedDownloadItem? {
      if (obj == null) return null
      val id = obj.optString("id", "").trim()
      if (id.isEmpty()) return null
      val subArr = obj.optJSONArray("completedSubKeys")
      val subSet = LinkedHashSet<String>()
      if (subArr != null) {
        for (i in 0 until subArr.length()) {
          val k = subArr.optString(i, "")
          if (k.isNotBlank()) subSet.add(k)
        }
      }
      return UnifiedDownloadItem(
        id = id,
        kind = UnifiedDownloadKind.fromKey(obj.optString("kind")),
        titleAr = obj.optString("titleAr", id),
        subtitleAr = obj.optString("subtitleAr", ""),
        url = obj.optString("url", ""),
        target = StorageTarget.fromJson(obj.optJSONObject("target")),
        status = UnifiedDownloadStatus.fromKey(obj.optString("status")),
        downloadedBytes = obj.optLong("downloadedBytes", 0L).coerceAtLeast(0L),
        expectedBytes = obj.optLong("expectedBytes", -1L),
        speedBytesPerSec = obj.optLong("speedBytesPerSec", 0L).coerceAtLeast(0L),
        completedSubItems = obj.optInt("completedSubItems", 0).coerceAtLeast(0),
        totalSubItems = obj.optInt("totalSubItems", 0).coerceAtLeast(0),
        completedSubKeys = subSet,
        etag = obj.optString("etag", ""),
        lastModified = obj.optString("lastModified", ""),
        retryCount = obj.optInt("retryCount", 0).coerceAtLeast(0),
        checksumFailureCount = obj.optInt("checksumFailureCount", 0).coerceAtLeast(0),
        failureReason = obj.optString("failureReason", ""),
        payloadJson = obj.optString("payloadJson", ""),
        createdAtMs = obj.optLong("createdAtMs", System.currentTimeMillis()),
        updatedAtMs = obj.optLong("updatedAtMs", System.currentTimeMillis()),
      )
    }
  }
}

@Immutable
data class UnifiedQueueSummary(
  val totalCount: Int = 0,
  val activeCount: Int = 0,
  val queuedCount: Int = 0,
  val waitingNetworkCount: Int = 0,
  val waitingWifiCount: Int = 0,
  val pausedCount: Int = 0,
  val failedCount: Int = 0,
  val completedCount: Int = 0,
  val totalInBatchCount: Int = 0,
  val currentDisplayIndex: Int = 0,
  val overallPercent: Int = 0,
  val downloadedBytesTotal: Long = 0L,
  val expectedBytesTotal: Long = -1L,
  val totalSpeedBytesPerSec: Long = 0L,
  val currentMaxConcurrency: Int = 3,
  val adaptiveDegraded: Boolean = false,
  val currentForegroundTitle: String = "",
) {
  val hasRunnableOrWaitingWork: Boolean
    get() = activeCount > 0 || queuedCount > 0 || waitingNetworkCount > 0 || waitingWifiCount > 0

  val hasAnyActiveOrPausedOrWaiting: Boolean
    get() = hasRunnableOrWaitingWork || pausedCount > 0
}
