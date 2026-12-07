package com.example.data.storage

enum class TransferStatus(val key: String) {
  NONE("none"),
  STAGED("staged"),
  TRANSFERRING("transferring"),
  COMPLETED("completed"),
  FAILED("failed"),
  ;

  companion object {
    fun fromKey(key: String?): TransferStatus =
      entries.firstOrNull { it.key == key } ?: COMPLETED
  }
}

/**
 * Pure state-transition rules for staging -> external target transfers.
 * Guarantees staging files remain available for reading/playback until target copy
 * is verified AND hot cache has its own independent copy (or does not rely on staging).
 */
object StagingTransferStateMachine {
  fun isUsableLocally(status: TransferStatus): Boolean =
    status == TransferStatus.STAGED ||
      status == TransferStatus.TRANSFERRING ||
      status == TransferStatus.FAILED ||
      status == TransferStatus.COMPLETED

  fun needsBackgroundTransfer(status: TransferStatus, hasStagingFile: Boolean): Boolean =
    hasStagingFile && (status == TransferStatus.STAGED || status == TransferStatus.TRANSFERRING || status == TransferStatus.FAILED)

  fun canDeleteStagingFile(
    transferStatus: TransferStatus,
    targetVerified: Boolean,
    hotCacheDependsOnStaging: Boolean,
  ): Boolean {
    if (transferStatus != TransferStatus.COMPLETED) return false
    if (!targetVerified) return false
    if (hotCacheDependsOnStaging) return false
    return true
  }
}
