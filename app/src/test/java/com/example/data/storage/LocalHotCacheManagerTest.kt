package com.example.data.storage

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class LocalHotCacheManagerTest {

  @Test
  fun `HotCacheEvictionPlanner evicts oldest entries until incoming fits and protects active key`() {
    val entries = listOf(
      HotCacheEntry("pdf_mushafs:21", "pdf/21.pdf", StorageCategory.PDF_MUSHAFS, "21", sizeBytes = 400L, lastAccessedMs = 100L),
      HotCacheEntry("pdf_mushafs:22", "pdf/22.pdf", StorageCategory.PDF_MUSHAFS, "22", sizeBytes = 400L, lastAccessedMs = 200L),
      HotCacheEntry("pdf_mushafs:23", "pdf/23.pdf", StorageCategory.PDF_MUSHAFS, "23", sizeBytes = 400L, lastAccessedMs = 300L),
    )

    val evicted = HotCacheEvictionPlanner.planEvictions(
      entries = entries,
      maxBytes = 1000L,
      incomingBytes = 500L,
      protectedKeys = setOf("pdf_mushafs:21"),
    )

    // Entry 21 is protected despite oldest timestamp, so 22 and 23 must be evicted so 400 + 500 <= 1000
    assertEquals(listOf("pdf_mushafs:22", "pdf_mushafs:23"), evicted.map { it.cacheKey })
  }

  @Test
  fun `clearAllCachedCopies deletes ONLY hot cache copies and preserves downloaded originals`() = runBlocking {
    val ctx = ApplicationProvider.getApplicationContext<Context>()
    val hotCache = LocalHotCacheManager.getInstance(ctx)
    hotCache.clearAllCachedCopies()

    // Create simulated originals in internal/SD folders
    val originalPdfDir = File(ctx.filesDir, "pdf_mushafs").apply { mkdirs() }
    val originalPdf = File(originalPdfDir, "test_21.pdf").apply {
      writeBytes("%PDF-1.7\n%test-original-content\n".toByteArray() + ByteArray(2048) { 1 })
    }
    val originalAudioDir = File(ctx.filesDir, "audio_cache/test_reciter").apply { mkdirs() }
    val originalMp3 = File(originalAudioDir, "001.mp3").apply {
      writeBytes(ByteArray(4096) { 2 })
    }

    try {
      val putPdf = hotCache.putOrTouchFromLocalFile(
        category = StorageCategory.PDF_MUSHAFS,
        itemId = "test_21",
        sourceFile = originalPdf,
      ).getOrThrow()
      val putMp3 = hotCache.putOrTouchFromLocalFile(
        category = StorageCategory.RECITERS,
        itemId = "test_reciter_001",
        sourceFile = originalMp3,
      ).getOrThrow()

      assertTrue(putPdf.exists())
      assertTrue(putMp3.exists())
      assertTrue(hotCache.usageBytes.value >= originalPdf.length() + originalMp3.length())
      assertNotNull(hotCache.getValidCachedFile(StorageCategory.PDF_MUSHAFS, "test_21"))

      // Clear hot cache
      hotCache.clearAllCachedCopies()

      // Hot cache copies and usage must be cleared
      assertEquals(0L, hotCache.usageBytes.value)
      assertFalse(putPdf.exists())
      assertFalse(putMp3.exists())
      assertNull(hotCache.getValidCachedFile(StorageCategory.PDF_MUSHAFS, "test_21"))

      // Original downloaded files MUST remain intact
      assertTrue("Original PDF must never be deleted by clearAllCachedCopies", originalPdf.exists())
      assertTrue("Original MP3 must never be deleted by clearAllCachedCopies", originalMp3.exists())
    } finally {
      originalPdf.delete()
      originalMp3.delete()
      hotCache.clearAllCachedCopies()
    }
  }
}
