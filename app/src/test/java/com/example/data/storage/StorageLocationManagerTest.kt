package com.example.data.storage

import android.content.Context
import android.net.Uri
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
class StorageLocationManagerTest {

  @Test
  fun `risky folder detection catches downloads, temp, cache, trash and allows safe folders`() {
    val riskyNames = listOf(
      "Download",
      "Downloads",
      "primary:Download/Qabasat",
      "تنزيلات",
      "التنزيلات",
      "تنزيل",
      "cache",
      "temp",
      "tmp",
      ".thumbnails",
      "Trash",
    )
    for (name in riskyNames) {
      assertTrue("Expected risky: $name", StoragePathSafety.isRiskyFolderSelection(name, null))
    }

    val safeNames = listOf(
      "Qabasat",
      "primary:Documents/Qabasat",
      "1A2B-3C4D:Books/Quran",
      "مكتبتي/القرآن",
    )
    for (name in safeNames) {
      assertFalse("Expected safe: $name", StoragePathSafety.isRiskyFolderSelection(name, null))
    }

    val riskyUri = Uri.encode("primary:Download")
    assertTrue(StoragePathSafety.isRiskyFolderSelection(null, "content://com.android.externalstorage.documents/tree/$riskyUri"))
  }

  @Test
  fun `category effectiveTarget inherits global and respects explicit override`() {
    val sdTarget = StorageTarget(
      kind = StorageTargetKind.SD_APP,
      pathOrUri = "/storage/sdcard1/Android/data/test/files",
      displayLabel = "مجلد التطبيق على بطاقة SD",
    )
    val safTarget = StorageTarget(
      kind = StorageTargetKind.SAF_TREE,
      pathOrUri = "content://com.android.externalstorage.documents/tree/primary%3AQabasat",
      displayLabel = "الذاكرة الداخلية / Qabasat",
    )

    val state = StorageSettingsUiState(
      globalTarget = sdTarget,
      categoryOverrides = mapOf(
        StorageCategory.PDF_MUSHAFS to safTarget,
        StorageCategory.RECITERS to null,
      ),
    )

    assertEquals(safTarget, state.effectiveTarget(StorageCategory.PDF_MUSHAFS))
    assertEquals(sdTarget, state.effectiveTarget(StorageCategory.RECITERS))
    assertEquals(sdTarget, state.effectiveTarget(StorageCategory.TAFSIR))
    assertFalse(state.allowExternalForTextMushafs)
  }

  @Test
  fun `verifyCopiedFileIntegrity validates exact byte count and PDF header`() {
    assertTrue(
      StorageLocationManager.verifyCopiedFileIntegrity(
        expectedSize = 1024L,
        actualSize = 1024L,
        isPdf = true,
        hasPdfMagicHeader = true,
      ),
    )
    assertFalse(
      StorageLocationManager.verifyCopiedFileIntegrity(
        expectedSize = 1024L,
        actualSize = 1023L,
        isPdf = true,
        hasPdfMagicHeader = true,
      ),
    )
    assertFalse(
      StorageLocationManager.verifyCopiedFileIntegrity(
        expectedSize = 1024L,
        actualSize = 1024L,
        isPdf = true,
        hasPdfMagicHeader = false,
      ),
    )
    assertTrue(
      StorageLocationManager.verifyCopiedFileIntegrity(
        expectedSize = 512L,
        actualSize = 512L,
        isPdf = false,
        hasPdfMagicHeader = false,
      ),
    )
    assertFalse(
      StorageLocationManager.verifyCopiedFileIntegrity(
        expectedSize = 0L,
        actualSize = 0L,
        isPdf = false,
        hasPdfMagicHeader = false,
      ),
    )
  }

  @Test
  fun `internal only directories exclude adhan, muezzin, iqama, and updates`() {
    assertTrue("muezzins" in StorageLocationManager.EXCLUDED_INTERNAL_ONLY_DIRS)
    assertTrue("custom_adhan" in StorageLocationManager.EXCLUDED_INTERNAL_ONLY_DIRS)
    assertTrue("adhan_bg" in StorageLocationManager.EXCLUDED_INTERNAL_ONLY_DIRS)
    assertTrue("updates" in StorageLocationManager.EXCLUDED_INTERNAL_ONLY_DIRS)
  }

  @Test
  fun `writeBytesToTarget, findExistingItem, and deleteItemEverywhere manage internal storage cleanly`() = runBlocking {
    val ctx = ApplicationProvider.getApplicationContext<Context>()
    val manager = StorageLocationManager.getInstance(ctx)
    val itemId = "test_mushaf_999"
    val relPath = "$itemId.pdf"
    val payload = "%PDF-1.7\n%test_payload".encodeToByteArray()

    try {
      manager.setGlobalTarget(StorageTarget.INTERNAL_DEFAULT)
      manager.setCategoryTarget(StorageCategory.PDF_MUSHAFS, null)
      manager.setAllowExternalForTextMushafs(false)

      val freeCheck = manager.ensureFreeSpace(StorageTarget.INTERNAL_DEFAULT, StorageCategory.PDF_MUSHAFS, 1024L)
      assertTrue(freeCheck.isSuccess)

      val written = manager.writeBytesToTarget(
        bytes = payload,
        category = StorageCategory.PDF_MUSHAFS,
        itemId = itemId,
        relativePath = relPath,
        target = StorageTarget.INTERNAL_DEFAULT,
        mimeType = "application/pdf",
      )
      assertTrue(written.isSuccess)

      val resolved = manager.findExistingItem(
        category = StorageCategory.PDF_MUSHAFS,
        itemId = itemId,
        relativePath = relPath,
      )
      assertTrue(resolved is ResolvedStorageFile.LocalFile)
      val file = (resolved as ResolvedStorageFile.LocalFile).file
      assertTrue(file.exists())
      assertEquals(payload.size.toLong(), file.length())

      val tracked = manager.state.value.itemLocations[StorageLocationManager.buildItemKey(StorageCategory.PDF_MUSHAFS, itemId)]
      assertNotNull(tracked)

      manager.deleteItemEverywhere(
        category = StorageCategory.PDF_MUSHAFS,
        itemId = itemId,
        relativePathOrDir = relPath,
        isDirectory = false,
      )

      assertFalse(file.exists())
      val afterDelete = manager.findExistingItem(
        category = StorageCategory.PDF_MUSHAFS,
        itemId = itemId,
        relativePath = relPath,
      )
      assertNull(afterDelete)
      assertNull(manager.state.value.itemLocations[StorageLocationManager.buildItemKey(StorageCategory.PDF_MUSHAFS, itemId)])
    } finally {
      File(manager.internalCategoryDir(StorageCategory.PDF_MUSHAFS), relPath).delete()
    }
  }
}
