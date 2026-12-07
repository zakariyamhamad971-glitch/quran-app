package com.example.data.storage

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadSegmentPlannerTest {

  @Test
  fun `chooseSegmentCount returns 1 when range unsupported or below threshold`() {
    assertEquals(1, DownloadSegmentPlanner.chooseSegmentCount(50L * 1024L * 1024L, acceptRanges = false))
    assertEquals(1, DownloadSegmentPlanner.chooseSegmentCount(1024L * 1024L, acceptRanges = true))
    assertEquals(1, DownloadSegmentPlanner.chooseSegmentCount(-1L, acceptRanges = true))
  }

  @Test
  fun `chooseSegmentCount splits large range-capable files into 4 to 8 segments`() {
    assertEquals(4, DownloadSegmentPlanner.chooseSegmentCount(5L * 1024L * 1024L, acceptRanges = true))
    assertEquals(6, DownloadSegmentPlanner.chooseSegmentCount(20L * 1024L * 1024L, acceptRanges = true))
    assertEquals(8, DownloadSegmentPlanner.chooseSegmentCount(80L * 1024L * 1024L, acceptRanges = true))
  }

  @Test
  fun `planSegments covers exact byte range contiguously without gaps or overlaps`() {
    val total = 45_123_457L
    val segments = DownloadSegmentPlanner.planSegments(totalBytes = total, acceptRanges = true)
    assertEquals(8, segments.size)
    assertEquals(0L, segments.first().startByte)
    assertEquals(total - 1L, segments.last().endByte)

    var sumLen = 0L
    for (i in segments.indices) {
      val seg = segments[i]
      assertEquals(i, seg.index)
      if (i > 0) {
        assertEquals(segments[i - 1].endByte + 1L, seg.startByte)
      }
      sumLen += seg.totalLength
    }
    assertEquals(total, sumLen)
  }

  @Test
  fun `adjustResumeByte offsets correctly and clamps completed segments`() {
    val segments = DownloadSegmentPlanner.planSegments(
      totalBytes = 8_000_003L,
      acceptRanges = true,
      existingDownloadedByIndex = mapOf(
        0 to 500_000L,
        1 to 10_000_000L, // larger than segment length -> clamped to complete
      ),
    )
    assertEquals(4, segments.size)
    assertEquals(segments[0].startByte + 500_000L, DownloadSegmentPlanner.adjustResumeByte(segments[0]))
    assertTrue(segments[1].isComplete)
    assertEquals(segments[1].endByte + 1L, DownloadSegmentPlanner.adjustResumeByte(segments[1]))
  }
}
