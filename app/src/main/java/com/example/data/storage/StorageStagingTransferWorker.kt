package com.example.data.storage

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.R
import com.example.data.integrity.Sha256Integrity
import java.io.File
import java.io.FileInputStream

/**
 * Background WorkManager worker that drains staged files (`qabasat_staging/`) to slower external
 * targets (`SD_APP` or `SAF_TREE`) using 512 KB / FileChannel transfers, verifies integrity,
 * updates the persistent index, and removes staging files only after verification + independent
 * hot-cache residency are confirmed.
 */
class StorageStagingTransferWorker(
  appContext: Context,
  workerParams: WorkerParameters,
) : CoroutineWorker(appContext, workerParams) {

  companion object {
    private const val UNIQUE_WORK_NAME = "qabasat_staging_transfer"
    private const val CHANNEL_ID = "qabasat_storage_transfer"
    private const val NOTIFICATION_ID = 8421

    fun enqueue(context: Context) {
      val request = OneTimeWorkRequestBuilder<StorageStagingTransferWorker>().build()
      WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
        UNIQUE_WORK_NAME,
        ExistingWorkPolicy.REPLACE,
        request,
      )
    }
  }

  override suspend fun doWork(): Result {
    val storageManager = StorageLocationManager.getInstance(applicationContext)
    val hotCache = LocalHotCacheManager.getInstance(applicationContext)

    var hadTransientFailure = false
    val attemptedKeys = HashSet<String>()

    while (!isStopped) {
      val pending = storageManager.state.value.itemLocations.values.filter { loc ->
        loc.itemKey !in attemptedKeys &&
          !loc.stagingPath.isNullOrBlank() &&
          StagingTransferStateMachine.needsBackgroundTransfer(
            status = loc.transferStatus,
            hasStagingFile = File(loc.stagingPath).exists(),
          )
      }
      if (pending.isEmpty()) break

      val current = pending.first()
      attemptedKeys.add(current.itemKey)

      runCatching {
        setForeground(createForegroundInfo(pending.size))
      }

      val stagingFile = File(current.stagingPath!!)
      if (!stagingFile.exists() || stagingFile.length() <= 0L) {
        storageManager.updateItemTransferState(
          itemKey = current.itemKey,
          transferStatus = TransferStatus.FAILED,
        )
        continue
      }

      val itemId = current.itemKey.substringAfter(':', current.itemKey)
      val mimeType = when (current.category) {
        StorageCategory.PDF_MUSHAFS -> "application/pdf"
        StorageCategory.RECITERS -> "audio/mpeg"
        StorageCategory.TAFSIR -> "application/json"
      }

      storageManager.updateItemTransferState(
        itemKey = current.itemKey,
        transferStatus = TransferStatus.TRANSFERRING,
      )

      val writeRes = storageManager.writeFromLocalSourceToTarget(
        sourceFile = stagingFile,
        category = current.category,
        itemId = itemId,
        relativePath = current.relativePath,
        target = current.target,
        mimeType = mimeType,
        checksumSha256 = current.checksumSha256,
      )

      if (writeRes.isFailure) {
        storageManager.updateItemTransferState(
          itemKey = current.itemKey,
          transferStatus = TransferStatus.FAILED,
        )
        hadTransientFailure = true
        continue
      }

      val resolved = writeRes.getOrThrow()
      val isPdf = current.relativePath.endsWith(".pdf", ignoreCase = true)
      val expectedLen = stagingFile.length()
      val targetVerified = verifyTargetIntegrity(
        resolved = resolved,
        expectedSize = expectedLen,
        expectedSha256 = current.checksumSha256,
        isPdf = isPdf,
        storageManager = storageManager,
      )

      if (!targetVerified) {
        storageManager.updateItemTransferState(
          itemKey = current.itemKey,
          transferStatus = TransferStatus.FAILED,
        )
        hadTransientFailure = true
        continue
      }

      // Ensure hot cache holds its own independent copy before deleting staging,
      // and write optional audio .sha256 sidecar on SD_APP if needed.
      if (current.category == StorageCategory.RECITERS &&
        resolved is ResolvedStorageFile.LocalFile &&
        !current.checksumSha256.isNullOrBlank()
      ) {
        runCatching {
          File(resolved.file.parentFile, "${resolved.file.name}.sha256")
            .writeText(current.checksumSha256)
        }
      }

      val hotCacheOk = if (current.category != StorageCategory.TAFSIR) {
        hotCache.putOrTouchFromLocalFile(
          category = current.category,
          itemId = itemId,
          sourceFile = stagingFile,
          checksumSha256 = current.checksumSha256,
        ).isSuccess
      } else {
        true
      }

      val finalUri = (resolved as? ResolvedStorageFile.SafUri)?.uri?.toString()
      storageManager.updateItemTransferState(
        itemKey = current.itemKey,
        transferStatus = TransferStatus.COMPLETED,
        safDocumentUri = finalUri,
        clearStagingPath = true,
        lastVerifiedAtMs = System.currentTimeMillis(),
      )

      val canDelete = StagingTransferStateMachine.canDeleteStagingFile(
        transferStatus = TransferStatus.COMPLETED,
        targetVerified = true,
        hotCacheDependsOnStaging = !hotCacheOk && !hotCache.hasValidCachedEntryFast(current.category, itemId),
      )
      if (canDelete) {
        runCatching { stagingFile.delete() }
      }
    }

    return if (hadTransientFailure && runAttemptCount < 3) {
      Result.retry()
    } else {
      Result.success()
    }
  }

  private suspend fun verifyTargetIntegrity(
    resolved: ResolvedStorageFile,
    expectedSize: Long,
    expectedSha256: String?,
    isPdf: Boolean,
    storageManager: StorageLocationManager,
  ): Boolean {
    return when (resolved) {
      is ResolvedStorageFile.LocalFile -> {
        val f = resolved.file
        val sizeOk = f.exists() && f.length() == expectedSize
        val pdfOk = !isPdf || hasPdfHeader(f)
        val shaOk = expectedSha256.isNullOrBlank() || runCatching {
          Sha256Integrity.sha256Hex(f).equals(expectedSha256, ignoreCase = true)
        }.getOrDefault(false)
        StorageLocationManager.verifyCopiedFileIntegrity(
          expectedSize = expectedSize,
          actualSize = if (sizeOk) f.length() else -1L,
          isPdf = isPdf,
          hasPdfMagicHeader = pdfOk,
        ) && shaOk
      }
      is ResolvedStorageFile.SafUri -> {
        val sizeOk = resolved.sizeBytes == expectedSize
        val pdfOk = !isPdf || storageManager.hasSafPdfMagicHeader(resolved.uri)
        StorageLocationManager.verifyCopiedFileIntegrity(
          expectedSize = expectedSize,
          actualSize = if (sizeOk) resolved.sizeBytes else -1L,
          isPdf = isPdf,
          hasPdfMagicHeader = pdfOk,
        )
      }
    }
  }

  private fun hasPdfHeader(file: File): Boolean {
    if (!file.exists() || !file.isFile || file.length() < 5L) return false
    return runCatching {
      FileInputStream(file).use { inp ->
        val buf = ByteArray(5)
        inp.read(buf) == 5 &&
          buf[0] == '%'.code.toByte() &&
          buf[1] == 'P'.code.toByte() &&
          buf[2] == 'D'.code.toByte() &&
          buf[3] == 'F'.code.toByte() &&
          buf[4] == '-'.code.toByte()
      }
    }.getOrDefault(false)
  }

  private fun createForegroundInfo(pendingCount: Int): ForegroundInfo {
    val nm = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      val channel = NotificationChannel(
        CHANNEL_ID,
        "نقل الملفات في الخلفية",
        NotificationManager.IMPORTANCE_LOW,
      )
      nm.createNotificationChannel(channel)
    }

    val notification = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
      .setContentTitle("جاري نقل الملفات في الخلفية")
      .setContentText("متاح للقراءة والاستماع الآن • متبقي $pendingCount ملف")
      .setSmallIcon(R.drawable.ic_adhan_notification)
      .setColor(0xFF0F6B50.toInt())
      .setSubText(applicationContext.getString(R.string.app_name))
      .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
      .setOngoing(true)
      .setOnlyAlertOnce(true)
      .build()

    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
      ForegroundInfo(
        NOTIFICATION_ID,
        notification,
        ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
      )
    } else {
      ForegroundInfo(NOTIFICATION_ID, notification)
    }
  }
}
