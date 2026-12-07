package com.example.data.storage

data class DownloadSegment(
  val index: Int,
  val startByte: Long,
  val endByte: Long,
  val downloadedBytes: Long = 0L,
) {
  val totalLength: Long
    get() = (endByte - startByte + 1L).coerceAtLeast(0L)

  val nextByteOffset: Long
    get() = (startByte + downloadedBytes).coerceAtMost(endByte + 1L)

  val isComplete: Boolean
    get() = downloadedBytes >= totalLength
}

object DownloadSegmentPlanner {
  const val DEFAULT_SEGMENT_THRESHOLD_BYTES: Long = 2L * 1024L * 1024L // 2 MB
  const val MIN_SEGMENTS = 4
  const val MID_SEGMENTS = 6
  const val MAX_SEGMENTS = 8

  fun chooseSegmentCount(
    totalBytes: Long,
    acceptRanges: Boolean,
    thresholdBytes: Long = DEFAULT_SEGMENT_THRESHOLD_BYTES,
  ): Int {
    if (!acceptRanges || totalBytes < thresholdBytes) return 1
    return when {
      totalBytes >= 40L * 1024L * 1024L -> MAX_SEGMENTS
      totalBytes >= 12L * 1024L * 1024L -> MID_SEGMENTS
      else -> MIN_SEGMENTS
    }
  }

  fun planSegments(
    totalBytes: Long,
    acceptRanges: Boolean,
    existingDownloadedByIndex: Map<Int, Long> = emptyMap(),
    thresholdBytes: Long = DEFAULT_SEGMENT_THRESHOLD_BYTES,
  ): List<DownloadSegment> {
    if (totalBytes <= 0L) return emptyList()
    val count = chooseSegmentCount(
      totalBytes = totalBytes,
      acceptRanges = acceptRanges,
      thresholdBytes = thresholdBytes,
    )
    if (count <= 1) {
      val existing = (existingDownloadedByIndex[0] ?: 0L).coerceIn(0L, totalBytes)
      return listOf(
        DownloadSegment(
          index = 0,
          startByte = 0L,
          endByte = totalBytes - 1L,
          downloadedBytes = existing,
        ),
      )
    }

    val chunkSize = totalBytes / count
    val remainder = totalBytes % count
    val segments = ArrayList<DownloadSegment>(count)
    var cursor = 0L
    for (idx in 0 until count) {
      val extra = if (idx < remainder) 1L else 0L
      val len = chunkSize + extra
      val start = cursor
      val end = cursor + len - 1L
      val existing = (existingDownloadedByIndex[idx] ?: 0L).coerceIn(0L, len)
      segments.add(
        DownloadSegment(
          index = idx,
          startByte = start,
          endByte = end,
          downloadedBytes = existing,
        ),
      )
      cursor = end + 1L
    }
    return segments
  }

  fun adjustResumeByte(segment: DownloadSegment): Long = segment.nextByteOffset
}
