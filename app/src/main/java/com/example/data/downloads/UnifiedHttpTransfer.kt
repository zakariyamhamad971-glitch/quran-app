package com.example.data.downloads

import com.example.data.storage.SegmentedHttpStatusException
import kotlinx.coroutines.CancellationException
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.ensureActive

data class HttpTransferResult(
  val totalBytes: Long,
  val sha256Hex: String,
  val etag: String,
  val lastModified: String,
)

class ChecksumValidationException(message: String) : IOException(message)

/**
 * Shared single-stream resumable HTTP transfer helper used for Tafsir JSON, Adhan audio,
 * mosque backgrounds, and small audio files:
 * - Zero redundant HEAD probes (1 round-trip GET + Range)
 * - Stores ETag & Last-Modified in `<partFile>.meta`
 * - Sends `If-Range` on resume so stale partials are restarted cleanly for that single file only
 * - Transparent OkHttp gzip decompression (no unbacked `Accept-Encoding: br` header)
 */
object UnifiedHttpTransfer {
  private const val BUFFER_BYTES = 32 * 1024

  private data class PartMeta(
    val url: String,
    val etag: String,
    val lastModified: String,
  ) {
    fun validatorToken(): String? = etag.takeIf { it.isNotBlank() } ?: lastModified.takeIf { it.isNotBlank() }

    fun matchesRemote(remoteEtag: String, remoteLastModified: String): Boolean {
      if (etag.isNotBlank() && remoteEtag.isNotBlank()) return etag == remoteEtag
      if (lastModified.isNotBlank() && remoteLastModified.isNotBlank()) return lastModified == remoteLastModified
      return true
    }
  }

  private fun metaFileFor(partFile: File): File = File(partFile.parentFile, "${partFile.name}.meta")

  private fun readPartMeta(partFile: File): PartMeta? {
    val mf = metaFileFor(partFile)
    if (!mf.exists() || !mf.isFile) return null
    return runCatching {
      val obj = JSONObject(mf.readText(Charsets.UTF_8))
      PartMeta(
        url = obj.optString("url", ""),
        etag = obj.optString("etag", ""),
        lastModified = obj.optString("lastModified", ""),
      )
    }.getOrNull()
  }

  private fun writePartMeta(partFile: File, url: String, etag: String, lastModified: String) {
    if (url.isBlank() && etag.isBlank() && lastModified.isBlank()) return
    runCatching {
      val mf = metaFileFor(partFile)
      mf.parentFile?.mkdirs()
      mf.writeText(
        JSONObject().apply {
          put("url", url)
          put("etag", etag)
          put("lastModified", lastModified)
        }.toString(),
        Charsets.UTF_8,
      )
    }
  }

  fun cleanupPartMeta(partFile: File) {
    runCatching { metaFileFor(partFile).delete() }
  }

  suspend fun downloadToPartFile(
    url: String,
    partFile: File,
    httpClient: OkHttpClient,
    userAgent: String? = null,
    expectedMinBytes: Long = 1L,
    expectedTotalHintBytes: Long = -1L,
    expectedContentTypeCheck: ((String) -> Boolean)? = null,
    isStillRunnable: () -> Boolean = { true },
    onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit = { _, _ -> },
  ): HttpTransferResult {
    if (!isStillRunnable()) throw CancellationException("Download stopped")
    partFile.parentFile?.mkdirs()

    val savedMeta = readPartMeta(partFile)
    if (savedMeta != null && savedMeta.url.isNotBlank() && savedMeta.url != url) {
      partFile.delete()
      cleanupPartMeta(partFile)
    }

    val existingBytes = if (partFile.exists() && partFile.isFile) partFile.length() else 0L
    val shouldResume = existingBytes > 0L && (expectedTotalHintBytes <= 0L || existingBytes < expectedTotalHintBytes)

    val reqBuilder = Request.Builder().url(url)
    if (!userAgent.isNullOrBlank()) {
      reqBuilder.header("User-Agent", userAgent)
    }
    if (shouldResume) {
      reqBuilder.header("Range", "bytes=$existingBytes-")
      savedMeta?.validatorToken()?.let { token ->
        reqBuilder.header("If-Range", token)
      }
    }

    return httpClient.newCall(reqBuilder.build()).execute().use { resp ->
      coroutineContext.ensureActive()
      if (!isStillRunnable()) throw CancellationException("Download stopped")

      if (resp.code == 416 && shouldResume) {
        partFile.delete()
        cleanupPartMeta(partFile)
        return downloadToPartFile(
          url = url,
          partFile = partFile,
          httpClient = httpClient,
          userAgent = userAgent,
          expectedMinBytes = expectedMinBytes,
          expectedTotalHintBytes = expectedTotalHintBytes,
          expectedContentTypeCheck = expectedContentTypeCheck,
          isStillRunnable = isStillRunnable,
          onProgress = onProgress,
        )
      }

      if (resp.code in listOf(403, 404, 410)) {
        partFile.delete()
        cleanupPartMeta(partFile)
        throw SegmentedHttpStatusException(resp.code, "الملف غير متوفر على الخادم (HTTP ${resp.code})")
      }
      if (!resp.isSuccessful && resp.code != 206) {
        if (resp.code >= 500 || resp.code == 429) {
          throw SegmentedHttpStatusException(resp.code, "تعذر الاتصال بالخادم (HTTP ${resp.code})")
        }
        throw IOException("فشل التنزيل (HTTP ${resp.code})")
      }

      val contentType = resp.header("Content-Type").orEmpty()
      if (expectedContentTypeCheck != null && contentType.isNotBlank() && !expectedContentTypeCheck(contentType)) {
        partFile.delete()
        cleanupPartMeta(partFile)
        throw SegmentedHttpStatusException(resp.code, "نوع الملف المستلم غير صالح")
      }

      val remoteEtag = resp.header("ETag").orEmpty().trim()
      val remoteLastModified = resp.header("Last-Modified").orEmpty().trim()
      val validatorOk = savedMeta?.matchesRemote(remoteEtag, remoteLastModified) ?: true

      val body = resp.body ?: throw IOException("البيانات المستلمة فارغة")
      val isAppend = resp.code == 206 && shouldResume && validatorOk &&
        (resp.header("Content-Range")?.trim()?.startsWith("bytes $existingBytes-") != false)

      if (!isAppend && partFile.exists()) {
        partFile.delete()
      }
      if (!isAppend || remoteEtag.isNotBlank() || remoteLastModified.isNotBlank()) {
        writePartMeta(partFile, url, remoteEtag, remoteLastModified)
      }

      val baseOffset = if (isAppend) existingBytes else 0L
      val bodyLen = body.contentLength()
      val totalBytes = when {
        isAppend -> resp.header("Content-Range")
          ?.substringAfter("/")
          ?.trim()
          ?.toLongOrNull()
          ?: if (bodyLen > 0L) baseOffset + bodyLen else expectedTotalHintBytes
        bodyLen > 0L -> bodyLen
        expectedTotalHintBytes > 0L -> expectedTotalHintBytes
        else -> -1L
      }

      val digest = MessageDigest.getInstance("SHA-256")
      if (isAppend && baseOffset > 0L && partFile.exists()) {
        partFile.inputStream().use { existingInp ->
          val buf = ByteArray(BUFFER_BYTES)
          while (true) {
            coroutineContext.ensureActive()
            val r = existingInp.read(buf)
            if (r <= 0) break
            digest.update(buf, 0, r)
          }
        }
      }

      var written = baseOffset
      var lastNotifyMs = 0L
      onProgress(written, totalBytes)

      body.byteStream().use { input ->
        FileOutputStream(partFile, isAppend).use { output ->
          val buffer = ByteArray(BUFFER_BYTES)
          while (true) {
            coroutineContext.ensureActive()
            if (!isStillRunnable()) throw CancellationException("Download stopped")
            val read = input.read(buffer)
            if (read == -1) break
            output.write(buffer, 0, read)
            digest.update(buffer, 0, read)
            written += read
            val now = System.currentTimeMillis()
            if (now - lastNotifyMs >= 250L) {
              lastNotifyMs = now
              onProgress(written, totalBytes)
            }
          }
          output.flush()
          runCatching { output.fd.sync() }
        }
      }

      onProgress(written, if (totalBytes > 0L) totalBytes else written)

      if (written < expectedMinBytes || (totalBytes > 0L && written != totalBytes)) {
        partFile.delete()
        cleanupPartMeta(partFile)
        throw ChecksumValidationException("حجم الملف المستلم غير مكتمل ($written/$totalBytes)")
      }

      val hex = digest.digest().joinToString("") { "%02x".format(it) }
      HttpTransferResult(
        totalBytes = written,
        sha256Hex = hex,
        etag = remoteEtag,
        lastModified = remoteLastModified,
      )
    }
  }
}
