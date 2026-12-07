package com.example.data.storage

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.coroutineContext

data class SegmentedDownloadResult(
  val file: File,
  val sizeBytes: Long,
  val sha256Hex: String,
  val segmentCountUsed: Int,
)

class SegmentedHttpStatusException(
  val statusCode: Int,
  message: String,
) : IOException(message)

/**
 * Downloads remote resources to fast internal staging using segmented parallel HTTP Range
 * downloads (4-8 concurrent ranges when `Accept-Ranges: bytes` is advertised for files >= 2 MB),
 * automatic single-stream fallback, resume support, throttled progress reporting (~250 ms),
 * and single-pass on-the-fly SHA-256 verification without re-reading completed files.
 */
class SegmentedDownloadEngine(
  private val httpClient: OkHttpClient,
  private val progressThrottleMs: Long = DEFAULT_PROGRESS_THROTTLE_MS,
) {
  companion object {
    const val DEFAULT_PROGRESS_THROTTLE_MS = 250L
    private const val STREAM_BUFFER_BYTES = 256 * 1024
    private const val SEGMENT_BUFFER_BYTES = 128 * 1024
    private const val ASSEMBLE_BUFFER_BYTES = 1024 * 1024

    fun sha256HexFromDigest(digest: MessageDigest): String {
      val bytes = digest.digest()
      val sb = StringBuilder(bytes.size * 2)
      for (b in bytes) {
        val v = b.toInt() and 0xFF
        if (v < 16) sb.append('0')
        sb.append(v.toString(16))
      }
      return sb.toString()
    }
  }

  private data class ProbeResult(
    val totalBytes: Long,
    val acceptRanges: Boolean,
    val contentType: String,
  )

  suspend fun downloadToStaging(
    url: String,
    stagingFile: File,
    expectedMinBytes: Long = 1L,
    requirePdfMagicHeader: Boolean = false,
    expectedContentTypeCheck: ((String) -> Boolean)? = null,
    onProgress: ((downloadedBytes: Long, totalBytes: Long) -> Unit)? = null,
  ): SegmentedDownloadResult = withContext(Dispatchers.IO) {
    stagingFile.parentFile?.mkdirs()

    val probe = probeRemoteMetadata(url)
    if (probe != null && expectedContentTypeCheck != null && probe.contentType.isNotBlank()) {
      if (!expectedContentTypeCheck(probe.contentType)) {
        throw SegmentedHttpStatusException(200, "نوع الملف غير متوافق")
      }
    }

    val totalKnown = probe?.totalBytes ?: -1L
    val segCount = DownloadSegmentPlanner.chooseSegmentCount(
      totalBytes = totalKnown,
      acceptRanges = probe?.acceptRanges == true,
    )

    if (segCount > 1 && totalKnown > 0L) {
      downloadSegmentedParallel(
        url = url,
        stagingFile = stagingFile,
        totalBytes = totalKnown,
        requirePdfMagicHeader = requirePdfMagicHeader,
        onProgress = onProgress,
      )
    } else {
      downloadSingleStream(
        url = url,
        stagingFile = stagingFile,
        expectedMinBytes = expectedMinBytes,
        requirePdfMagicHeader = requirePdfMagicHeader,
        expectedContentTypeCheck = expectedContentTypeCheck,
        onProgress = onProgress,
      )
    }
  }

  private fun probeRemoteMetadata(url: String): ProbeResult? {
    val req = Request.Builder().url(url).head().build()
    return runCatching {
      httpClient.newCall(req).execute().use { resp ->
        if (resp.code in listOf(403, 404, 410)) {
          throw SegmentedHttpStatusException(resp.code, "الملف غير متوفر على الخادم (${resp.code})")
        }
        if (!resp.isSuccessful) return@use null
        val len = resp.header("Content-Length")?.trim()?.toLongOrNull() ?: -1L
        val acceptRanges = resp.header("Accept-Ranges")
          ?.trim()
          ?.lowercase(Locale.ROOT)
          ?.contains("bytes") == true
        val contentType = resp.header("Content-Type").orEmpty()
        ProbeResult(totalBytes = len, acceptRanges = acceptRanges, contentType = contentType)
      }
    }.getOrElse { err ->
      if (err is SegmentedHttpStatusException) throw err
      null
    }
  }

  private suspend fun downloadSegmentedParallel(
    url: String,
    stagingFile: File,
    totalBytes: Long,
    requirePdfMagicHeader: Boolean,
    onProgress: ((Long, Long) -> Unit)?,
  ): SegmentedDownloadResult {
    val segDir = File(stagingFile.parentFile, "${stagingFile.name}.segs")
    val metaFile = File(segDir, "meta.json")
    val partFile = File(stagingFile.parentFile, "${stagingFile.name}.part")
    if (partFile.exists()) partFile.delete()

    val sameMeta = segDir.isDirectory && runCatching {
      val obj = JSONObject(metaFile.readText(Charsets.UTF_8))
      obj.optString("url") == url && obj.optLong("totalBytes", -1L) == totalBytes
    }.getOrDefault(false)

    if (!sameMeta && segDir.exists()) {
      segDir.deleteRecursively()
    }
    segDir.mkdirs()
    if (!sameMeta) {
      metaFile.writeText(
        JSONObject().apply {
          put("url", url)
          put("totalBytes", totalBytes)
        }.toString(),
        Charsets.UTF_8,
      )
    }

    val initialPlan = DownloadSegmentPlanner.planSegments(totalBytes = totalBytes, acceptRanges = true)
    val existingByIndex = HashMap<Int, Long>(initialPlan.size)
    var initialTotalDownloaded = 0L
    for (seg in initialPlan) {
      val sf = File(segDir, "seg_${seg.index}.part")
      val len = if (sf.exists() && sf.isFile) sf.length().coerceIn(0L, seg.totalLength) else 0L
      if (sf.exists() && sf.length() > seg.totalLength) {
        sf.delete()
        existingByIndex[seg.index] = 0L
      } else {
        existingByIndex[seg.index] = len
        initialTotalDownloaded += len
      }
    }

    val segments = DownloadSegmentPlanner.planSegments(
      totalBytes = totalBytes,
      acceptRanges = true,
      existingDownloadedByIndex = existingByIndex,
    )

    val globalDownloaded = AtomicLong(initialTotalDownloaded)
    val lastReportMs = AtomicLong(0L)

    fun maybeReportProgress(force: Boolean = false) {
      if (onProgress == null) return
      val now = System.currentTimeMillis()
      val prev = lastReportMs.get()
      if (force || now - prev >= progressThrottleMs) {
        if (force || lastReportMs.compareAndSet(prev, now)) {
          onProgress(globalDownloaded.get().coerceAtMost(totalBytes), totalBytes)
        }
      }
    }

    maybeReportProgress(force = true)

    try {
      coroutineScope {
        segments.map { seg ->
          async(Dispatchers.IO) {
            if (seg.isComplete) return@async
            val segPartFile = File(segDir, "seg_${seg.index}.part")
            val resumeStart = DownloadSegmentPlanner.adjustResumeByte(seg)
            val req = Request.Builder()
              .url(url)
              .header("Range", "bytes=$resumeStart-${seg.endByte}")
              .build()

            httpClient.newCall(req).execute().use { resp ->
              coroutineContext.ensureActive()
              if (resp.code in listOf(403, 404, 410)) {
                throw SegmentedHttpStatusException(resp.code, "الملف غير متوفر على الخادم (${resp.code})")
              }
              if (resp.code != 206 && !(resumeStart == 0L && resp.isSuccessful)) {
                throw IOException("فشل تحميل الجزء ${seg.index} (HTTP ${resp.code})")
              }
              val body = resp.body ?: throw IOException("استجابة فارغة للجزء ${seg.index}")
              val isAppend = resp.code == 206 && seg.downloadedBytes > 0L
              if (!isAppend && segPartFile.exists()) {
                val dropped = segPartFile.length()
                segPartFile.delete()
                if (dropped > 0L) globalDownloaded.addAndGet(-dropped)
              }

              val expectedSegRemaining = if (isAppend) seg.totalLength - seg.downloadedBytes else seg.totalLength
              var segWritten = 0L
              body.byteStream().use { input ->
                FileOutputStream(segPartFile, isAppend).use { output ->
                  val buf = ByteArray(SEGMENT_BUFFER_BYTES)
                  while (true) {
                    coroutineContext.ensureActive()
                    val r = input.read(buf)
                    if (r <= 0) break
                    output.write(buf, 0, r)
                    segWritten += r
                    globalDownloaded.addAndGet(r.toLong())
                    maybeReportProgress(force = false)
                  }
                  output.flush()
                }
              }
              if (segWritten != expectedSegRemaining) {
                throw IOException("حجم الجزء ${seg.index} غير مكتمل ($segWritten/$expectedSegRemaining)")
              }
            }
          }
        }.awaitAll()
      }
    } catch (e: CancellationException) {
      throw e
    } catch (e: SegmentedHttpStatusException) {
      segDir.deleteRecursively()
      throw e
    }

    coroutineContext.ensureActive()
    maybeReportProgress(force = true)

    // Single sequential assembly pass: copy each segment sequentially via FileInputStream -> FileOutputStream
    // while computing SHA-256 on-the-fly so no extra full-file read pass is needed.
    val digest = MessageDigest.getInstance("SHA-256")
    var assembledBytes = 0L
    val magicBuf = ByteArray(5)
    var magicCount = 0

    try {
      FileOutputStream(partFile).use { output ->
        val buf = ByteArray(ASSEMBLE_BUFFER_BYTES)
        for (seg in segments) {
          coroutineContext.ensureActive()
          val segFile = File(segDir, "seg_${seg.index}.part")
          if (!segFile.exists() || segFile.length() != seg.totalLength) {
            throw IOException("الجزء ${seg.index} مفقود أو ناقص أثناء التجميع")
          }
          FileInputStream(segFile).use { input ->
            while (true) {
              coroutineContext.ensureActive()
              val r = input.read(buf)
              if (r <= 0) break
              output.write(buf, 0, r)
              digest.update(buf, 0, r)
              if (requirePdfMagicHeader && magicCount < 5) {
                val copyLen = minOf(5 - magicCount, r)
                System.arraycopy(buf, 0, magicBuf, magicCount, copyLen)
                magicCount += copyLen
              }
              assembledBytes += r
            }
          }
        }
        output.flush()
        runCatching { output.fd.sync() }
      }
    } catch (e: Throwable) {
      partFile.delete()
      throw e
    }

    if (assembledBytes != totalBytes) {
      partFile.delete()
      throw IOException("اكتمل التجميع بحجم غير مطابق ($assembledBytes/$totalBytes)")
    }
    if (requirePdfMagicHeader && !isPdfMagicBytes(magicBuf, magicCount)) {
      partFile.delete()
      segDir.deleteRecursively()
      throw IOException("تعذر التحقق من سلامة ملف المصحف")
    }

    if (stagingFile.exists()) stagingFile.delete()
    if (!partFile.renameTo(stagingFile)) {
      partFile.copyTo(stagingFile, overwrite = true)
      partFile.delete()
    }
    segDir.deleteRecursively()

    val shaHex = sha256HexFromDigest(digest)
    return SegmentedDownloadResult(
      file = stagingFile,
      sizeBytes = assembledBytes,
      sha256Hex = shaHex,
      segmentCountUsed = segments.size,
    )
  }

  private suspend fun downloadSingleStream(
    url: String,
    stagingFile: File,
    expectedMinBytes: Long,
    requirePdfMagicHeader: Boolean,
    expectedContentTypeCheck: ((String) -> Boolean)?,
    onProgress: ((Long, Long) -> Unit)?,
  ): SegmentedDownloadResult {
    val partFile = File(stagingFile.parentFile, "${stagingFile.name}.part")
    val existingLen = if (partFile.exists() && partFile.isFile) partFile.length() else 0L

    val reqBuilder = Request.Builder().url(url)
    if (existingLen > 0L) {
      reqBuilder.header("Range", "bytes=$existingLen-")
    }

    return httpClient.newCall(reqBuilder.build()).execute().use { resp ->
      coroutineContext.ensureActive()
      if (resp.code == 416 && existingLen > 0L) {
        partFile.delete()
        throw IOException("إعادة ضبط نطاق التحميل المؤقت")
      }
      if (resp.code in listOf(403, 404, 410)) {
        partFile.delete()
        throw SegmentedHttpStatusException(resp.code, "الملف غير متوفر على الخادم (${resp.code})")
      }
      if (!resp.isSuccessful) {
        throw IOException("تعذر التنزيل من الخادم (HTTP ${resp.code})")
      }
      val contentType = resp.header("Content-Type").orEmpty()
      if (expectedContentTypeCheck != null && contentType.isNotBlank() && !expectedContentTypeCheck(contentType)) {
        partFile.delete()
        throw SegmentedHttpStatusException(resp.code, "نوع الملف غير متوافق")
      }

      val body = resp.body ?: throw IOException("البيانات المستلمة فارغة")
      val isResuming = resp.code == 206 && existingLen > 0L &&
        resp.header("Content-Range")?.trim()?.startsWith("bytes $existingLen-") == true

      val bodyLen = body.contentLength()
      val totalBytes = if (isResuming) {
        resp.header("Content-Range")
          ?.substringAfter("/")
          ?.trim()
          ?.toLongOrNull()
          ?: if (bodyLen > 0L) existingLen + bodyLen else -1L
      } else {
        bodyLen
      }

      if (!isResuming && partFile.exists()) {
        partFile.delete()
      }

      val digest = MessageDigest.getInstance("SHA-256")
      val magicBuf = ByteArray(5)
      var magicCount = 0

      // If resuming from an existing prefix, feed prefix once into digest & magic header check
      if (isResuming && existingLen > 0L) {
        val buf = ByteArray(STREAM_BUFFER_BYTES)
        FileInputStream(partFile).use { existingInp ->
          while (true) {
            coroutineContext.ensureActive()
            val r = existingInp.read(buf)
            if (r <= 0) break
            digest.update(buf, 0, r)
            if (requirePdfMagicHeader && magicCount < 5) {
              val copyLen = minOf(5 - magicCount, r)
              System.arraycopy(buf, 0, magicBuf, magicCount, copyLen)
              magicCount += copyLen
            }
          }
        }
      }

      var downloaded = if (isResuming) existingLen else 0L
      var lastReportMs = 0L
      onProgress?.invoke(downloaded, totalBytes)

      body.byteStream().use { input ->
        FileOutputStream(partFile, isResuming).use { output ->
          val buf = ByteArray(STREAM_BUFFER_BYTES)
          while (true) {
            coroutineContext.ensureActive()
            val r = input.read(buf)
            if (r <= 0) break
            output.write(buf, 0, r)
            digest.update(buf, 0, r)
            if (requirePdfMagicHeader && magicCount < 5) {
              val copyLen = minOf(5 - magicCount, r)
              System.arraycopy(buf, 0, magicBuf, magicCount, copyLen)
              magicCount += copyLen
            }
            downloaded += r
            val now = System.currentTimeMillis()
            if (now - lastReportMs >= progressThrottleMs) {
              lastReportMs = now
              onProgress?.invoke(downloaded, totalBytes)
            }
          }
          output.flush()
          runCatching { output.fd.sync() }
        }
      }

      onProgress?.invoke(downloaded, if (totalBytes > 0L) totalBytes else downloaded)

      if (downloaded < expectedMinBytes || (totalBytes > 0L && downloaded != totalBytes)) {
        partFile.delete()
        throw IOException("اكتمل التنزيل بحجم غير مكتمل ($downloaded/$totalBytes)")
      }
      if (requirePdfMagicHeader && !isPdfMagicBytes(magicBuf, magicCount)) {
        partFile.delete()
        throw IOException("تعذر التحقق من سلامة ملف المصحف")
      }

      if (stagingFile.exists()) stagingFile.delete()
      if (!partFile.renameTo(stagingFile)) {
        partFile.copyTo(stagingFile, overwrite = true)
        partFile.delete()
      }

      SegmentedDownloadResult(
        file = stagingFile,
        sizeBytes = downloaded,
        sha256Hex = sha256HexFromDigest(digest),
        segmentCountUsed = 1,
      )
    }
  }

  private fun isPdfMagicBytes(buf: ByteArray, count: Int): Boolean {
    return count >= 5 &&
      buf[0] == '%'.code.toByte() &&
      buf[1] == 'P'.code.toByte() &&
      buf[2] == 'D'.code.toByte() &&
      buf[3] == 'F'.code.toByte() &&
      buf[4] == '-'.code.toByte()
  }
}
