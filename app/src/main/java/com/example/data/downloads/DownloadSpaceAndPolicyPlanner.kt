package com.example.data.downloads

import android.content.Context
import android.os.StatFs
import com.example.data.storage.StorageCategory
import com.example.data.storage.StorageLocationManager
import com.example.data.storage.StoragePathSafety
import com.example.data.storage.StorageTarget
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class PlannedDownloadCandidate(
  val id: String,
  val titleAr: String,
  /** Positive byte size when known from catalog/manifest; -1L when genuinely unknown. */
  val knownBytes: Long = -1L,
  val target: StorageTarget = StorageTarget.INTERNAL_DEFAULT,
  val category: StorageCategory = StorageCategory.PDF_MUSHAFS,
)

data class BatchSpacePlan(
  val storageAvailable: Boolean,
  val freeBytes: Long,
  val totalKnownRequiredBytes: Long,
  val hasUnknownSizeItems: Boolean,
  val fittingIds: List<String>,
  val exceedingIds: List<String>,
  val exceedingTitles: List<String>,
  val errorMessage: String? = null,
) {
  val hasInsufficientSpace: Boolean
    get() = !storageAvailable || exceedingIds.isNotEmpty()
}

data class PreEnqueueDecision(
  val spacePlan: BatchSpacePlan,
  val networkSnapshot: NetworkPolicySnapshot,
  val allowMobileDataSetting: Boolean,
  val requiresMeteredConfirmation: Boolean,
  val mobileDataDisabledOnCellular: Boolean,
)

object DownloadSpaceAndPolicyPlanner {
  private const val HEADROOM_BYTES = 4L * 1024L * 1024L

  /**
   * Formats total known bytes cleanly for multi-select summaries:
   * never invents missing sizes.
   */
  fun formatSelectionSizeLabel(knownSizes: List<Long>): String {
    val knownSum = knownSizes.filter { it > 0L }.sum()
    val hasUnknown = knownSizes.any { it <= 0L }
    return when {
      knownSizes.isEmpty() -> "٠ م.ب"
      knownSum <= 0L -> "الحجم غير معروف"
      hasUnknown -> "${StoragePathSafety.formatBytesArabic(knownSum)} (+ أحجام غير معروفة)"
      else -> StoragePathSafety.formatBytesArabic(knownSum)
    }
  }

  suspend fun planSpaceAndPolicy(
    context: Context,
    candidates: List<PlannedDownloadCandidate>,
    storageManager: StorageLocationManager? = null,
    downloadPreferences: DownloadPreferences = DownloadPreferences.getInstance(context),
    networkOverride: NetworkPolicySnapshot? = null,
  ): PreEnqueueDecision = withContext(Dispatchers.IO) {
    val spacePlan = planFreeSpace(
      context = context,
      candidates = candidates,
      storageManager = storageManager,
    )
    val network = networkOverride ?: DownloadPreferences.inspectNetwork(context)
    val allowMobileData = downloadPreferences.isMobileDataAllowed()
    val totalKnown = spacePlan.totalKnownRequiredBytes

    val mobileDisabledOnCellular = network.isMetered && !allowMobileData
    val needs200MbWarning = network.isMetered &&
      allowMobileData &&
      totalKnown > DownloadPreferences.METERED_WARNING_THRESHOLD_BYTES

    PreEnqueueDecision(
      spacePlan = spacePlan,
      networkSnapshot = network,
      allowMobileDataSetting = allowMobileData,
      requiresMeteredConfirmation = needs200MbWarning || mobileDisabledOnCellular,
      mobileDataDisabledOnCellular = mobileDisabledOnCellular,
    )
  }

  suspend fun planFreeSpace(
    context: Context,
    candidates: List<PlannedDownloadCandidate>,
    storageManager: StorageLocationManager? = null,
  ): BatchSpacePlan = withContext(Dispatchers.IO) {
    if (candidates.isEmpty()) {
      return@withContext BatchSpacePlan(
        storageAvailable = true,
        freeBytes = Long.MAX_VALUE,
        totalKnownRequiredBytes = 0L,
        hasUnknownSizeItems = false,
        fittingIds = emptyList(),
        exceedingIds = emptyList(),
        exceedingTitles = emptyList(),
      )
    }

    val primary = candidates.first()
    val health = if (storageManager != null) {
      storageManager.checkTargetHealth(primary.target, primary.category)
    } else {
      null
    }

    if (health != null && !health.isAvailable) {
      return@withContext BatchSpacePlan(
        storageAvailable = false,
        freeBytes = 0L,
        totalKnownRequiredBytes = candidates.filter { it.knownBytes > 0L }.sumOf { it.knownBytes },
        hasUnknownSizeItems = candidates.any { it.knownBytes <= 0L },
        fittingIds = emptyList(),
        exceedingIds = candidates.map { it.id },
        exceedingTitles = candidates.map { it.titleAr },
        errorMessage = health.statusMessage,
      )
    }

    val freeBytes = health?.freeBytes?.takeIf { it >= 0L } ?: runCatching {
      val stat = StatFs(context.applicationContext.filesDir.absolutePath)
      if (stat.totalBytes <= 0L) Long.MAX_VALUE else stat.availableBytes
    }.getOrElse { Long.MAX_VALUE }

    return@withContext evaluateSpaceFit(candidates, freeBytes)
  }

  fun evaluateSpaceFit(
    candidates: List<PlannedDownloadCandidate>,
    freeBytes: Long,
  ): BatchSpacePlan {
    val totalKnown = candidates.filter { it.knownBytes > 0L }.sumOf { it.knownBytes }
    val hasUnknown = candidates.any { it.knownBytes <= 0L }

    if (freeBytes == Long.MAX_VALUE || freeBytes < 0L) {
      return BatchSpacePlan(
        storageAvailable = true,
        freeBytes = freeBytes,
        totalKnownRequiredBytes = totalKnown,
        hasUnknownSizeItems = hasUnknown,
        fittingIds = candidates.map { it.id },
        exceedingIds = emptyList(),
        exceedingTitles = emptyList(),
      )
    }

    val usableBytes = (freeBytes - HEADROOM_BYTES).coerceAtLeast(0L)
    var remaining = usableBytes
    val fitting = ArrayList<String>(candidates.size)
    val exceeding = ArrayList<String>()
    val exceedingTitles = ArrayList<String>()

    for (c in candidates) {
      if (c.knownBytes <= 0L) {
        if (remaining > 0L) {
          fitting += c.id
        } else {
          exceeding += c.id
          exceedingTitles += c.titleAr
        }
      } else if (c.knownBytes <= remaining) {
        fitting += c.id
        remaining -= c.knownBytes
      } else {
        exceeding += c.id
        exceedingTitles += c.titleAr
      }
    }

    return BatchSpacePlan(
      storageAvailable = true,
      freeBytes = freeBytes,
      totalKnownRequiredBytes = totalKnown,
      hasUnknownSizeItems = hasUnknown,
      fittingIds = fitting,
      exceedingIds = exceeding,
      exceedingTitles = exceedingTitles,
    )
  }
}
