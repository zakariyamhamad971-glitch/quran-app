package com.example

import com.example.data.pdf.ColorsGuideParser
import com.example.data.pdf.PdfManifestParser
import com.example.data.pdf.PdfMushafRepository
import com.example.ui.components.partitionPdfMushafsFlat
import com.example.viewmodel.ReaderUiState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.IOException

class ExtendedMushafsAndColorGuideTest {

  private fun sampleManifestJson(): String = """
    [
      {
        "id": 2,
        "order": 2,
        "file": "02_warsh.pdf",
        "thumb": "thumbs/02.png",
        "titleAr": "رواية ورش عن نافع",
        "riwayaAr": "ورش عن نافع",
        "pages": 604,
        "sizeMB": 95.4,
        "apiRiwayaIds": [2]
      },
      {
        "id": 7,
        "order": 7,
        "file": "07_bazzi.pdf",
        "thumb": "thumbs/07.png",
        "titleAr": "رواية البزي عن ابن كثير",
        "riwayaAr": "البزي عن ابن كثير",
        "pages": 604,
        "sizeMB": 92.0,
        "apiRiwayaIds": [7]
      },
      {
        "id": 8,
        "order": 8,
        "file": "08_qunbul.pdf",
        "thumb": "thumbs/08.png",
        "titleAr": "رواية قنبل عن ابن كثير",
        "riwayaAr": "قنبل عن ابن كثير",
        "pages": 604,
        "sizeMB": 91.5,
        "apiRiwayaIds": [8]
      },
      {
        "id": 9,
        "order": 9,
        "file": "09_hafs.pdf",
        "thumb": "thumbs/09.png",
        "titleAr": "رواية حفص عن عاصم",
        "riwayaAr": "حفص عن عاصم",
        "pages": 604,
        "sizeMB": 88.0,
        "apiRiwayaIds": [1]
      },
      {
        "id": 21,
        "order": 21,
        "kind": "variant",
        "parentIds": [9],
        "sourceAr": "من الطيبة",
        "creditAr": "إعداد مجمع الملك فهد",
        "file": "21_hafs_tayyibah.pdf",
        "titleAr": "حفص من الطيبة",
        "riwayaAr": "حفص عن عاصم (من الطيبة)",
        "pages": 603,
        "sizeMB": 84.2,
        "apiRiwayaIds": []
      },
      {
        "id": 22,
        "order": 22,
        "kind": "variant",
        "parentIds": [9],
        "sourceAr": "من الشاطبية",
        "file": "22_hafs_shatibiyyah.pdf",
        "titleAr": "حفص من الشاطبية",
        "riwayaAr": "حفص عن عاصم (من الشاطبية)",
        "pages": 604,
        "sizeMB": 85.1,
        "apiRiwayaIds": [1]
      },
      {
        "id": 23,
        "order": 23,
        "kind": "variant",
        "parentIds": [7, 8],
        "sourceAr": "ابن كثير من الشاطبية",
        "file": "23_ibn_kathir.pdf",
        "titleAr": "البزي وقنبل معاً",
        "riwayaAr": "قراءة ابن كثير",
        "pages": 603,
        "sizeMB": 90.0,
        "apiRiwayaIds": []
      },
      {
        "id": 24,
        "order": 24,
        "kind": "variant",
        "parentIds": [2],
        "sourceAr": "الأصبهاني من التجريد",
        "file": "24_warsh_asbahani.pdf",
        "titleAr": "ورش من طريق الأصبهاني",
        "riwayaAr": "الأصبهاني عن ورش",
        "pages": 604,
        "sizeMB": 86.0,
        "apiRiwayaIds": []
      },
      {
        "id": 27,
        "order": 27,
        "kind": "combined",
        "creditAr": "دار المعرفة",
        "file": "27_ashab_1.pdf",
        "titleAr": "مصحف القراءات المتواترة - الجزء الجامع",
        "riwayaAr": "أصحاب التوسط",
        "pages": 603,
        "sizeMB": 102.5,
        "apiRiwayaIds": []
      },
      {
        "id": 28,
        "order": 28,
        "kind": "combined",
        "file": "28_ashab_2.pdf",
        "titleAr": "مصحف الأصحاب بالهامش",
        "riwayaAr": "مصحف الأصحاب",
        "pages": 604,
        "sizeMB": 98.0,
        "apiRiwayaIds": []
      }
    ]
  """.trimIndent()

  @Test
  fun manifestParser_andGrouping_handleVariantsSharedParentsAndCombinedSections() {
    val parsed = PdfManifestParser.parseManifestJson(sampleManifestJson())
    assertEquals(10, parsed.size)

    val e21 = parsed.first { it.id == "21" }
    assertTrue(e21.isVariant)
    assertFalse(e21.isCombined)
    assertEquals(listOf("9"), e21.parentIds)
    assertEquals("من الطيبة", e21.sourceAr)
    assertEquals("إعداد مجمع الملك فهد", e21.creditAr)
    assertEquals("", e21.thumb)
    assertEquals(603, e21.pages)
    assertTrue(e21.apiRiwayaIds.isEmpty())

    val e27 = parsed.first { it.id == "27" }
    assertTrue(e27.isCombined)
    assertFalse(e27.isVariant)
    assertEquals("دار المعرفة", e27.creditAr)
    assertEquals(603, e27.pages)

    val sections = partitionPdfMushafsFlat(parsed)
    assertEquals(10, sections.totalCount)
    assertEquals(listOf("2", "7", "8", "9"), sections.legacyEntries.map { it.id })
    assertEquals(listOf("21", "22", "23", "24"), sections.tayyibahEntries.map { it.id })
    assertEquals(listOf("27", "28"), sections.combinedEntries.map { it.id })

    assertTrue(sections.legacyEntries.none { it.isExtendedQiraatMushaf })
    assertTrue(sections.tayyibahEntries.all { it.isExtendedQiraatMushaf })
    assertTrue(sections.combinedEntries.all { it.isExtendedQiraatMushaf })
  }

  @Test
  fun colorsGuideParser_parsesNotesDescAndCreditAndOrdersByManifest() {
    val rawColors = """
      {
        "version": 2,
        "riwayat": [
          {
            "id": 27,
            "riwayaAr": "مصحف الأصحاب",
            "notesAr": [
              "ملاحظة أولى عن الترميز اللوني",
              "ملاحظة ثانية للتوضيح"
            ],
            "creditAr": "المصدر: دار الصحابة",
            "items": [
              {
                "label": "الإمالة الكبرى",
                "color": "#1E88E5",
                "style": "filled",
                "descAr": "تُقرأ الألف ممالة إلى الياء الخالصة"
              },
              {
                "label": "الصلة",
                "color": "#43A047",
                "style": "ring"
              }
            ]
          },
          {
            "id": 2,
            "riwayaAr": "ورش عن نافع",
            "items": [
              {
                "label": "المد اللازم",
                "color": "#D32F2F"
              }
            ]
          }
        ]
      }
    """.trimIndent()

    val guide = ColorsGuideParser.parseColorsGuideJson(rawColors)
    assertEquals(2, guide.version)
    assertEquals(2, guide.riwayat.size)

    val manifest = PdfManifestParser.parseManifestJson(sampleManifestJson())
    val ordered = ColorsGuideParser.orderSectionsByManifest(guide.riwayat, manifest)
    assertEquals(listOf("2", "27"), ordered.map { it.id })

    val legacySec = ordered[0]
    assertTrue(legacySec.notesAr.isEmpty())
    assertNull(legacySec.creditAr)
    assertNull(legacySec.items.first().descAr)

    val extSec = ordered[1]
    assertEquals(2, extSec.notesAr.size)
    assertEquals("المصدر: دار الصحابة", extSec.creditAr)
    assertEquals("تُقرأ الألف ممالة إلى الياء الخالصة", extSec.items[0].descAr)
    assertNull(extSec.items[1].descAr)
  }

  @Test
  fun repository_refetchesManifestAndColorsGuideBypassingCache_andFallsBackOffline() = runBlocking {
    val root = kotlin.io.path.createTempDirectory("qabasat_ext_mushaf_repo_").toFile()
    val filesDir = File(root, "files").apply { mkdirs() }
    val cacheDir = File(root, "cache").apply { mkdirs() }
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    var manifestBody = sampleManifestJson()
    var colorsBody = """{"version":1,"riwayat":[{"id":9,"riwayaAr":"حفص","items":[{"label":"أحمر","color":"#FF0000"}]}]}"""
    var failNetwork = false
    val seenCacheHeaders = mutableListOf<String?>()

    val client = OkHttpClient.Builder()
      .addInterceptor { chain ->
        val req = chain.request()
        seenCacheHeaders += req.header("Cache-Control")
        if (failNetwork) {
          throw IOException("Simulated offline")
        }
        val body = when {
          req.url.encodedPath.endsWith("manifest.json") -> manifestBody
          req.url.encodedPath.endsWith("colors_guide.json") -> colorsBody
          else -> "{}"
        }
        Response.Builder()
          .request(req)
          .protocol(Protocol.HTTP_1_1)
          .code(200)
          .message("OK")
          .body(body.toResponseBody("application/json".toMediaType()))
          .build()
      }
      .build()

    try {
      val repo = PdfMushafRepository(
        filesDir = filesDir,
        cacheDir = cacheDir,
        scope = scope,
        httpClient = client,
        forTesting = true,
      )

      // 1) Initial fetch writes manifest + colors_guide
      val m1 = repo.fetchManifest(forceRefresh = true)
      val c1 = repo.fetchColorsGuide()
      assertTrue(m1.isSuccess)
      assertTrue(c1.isSuccess)
      assertEquals(10, m1.getOrThrow().size)
      assertEquals(1, c1.getOrThrow().version)
      assertTrue(seenCacheHeaders.isNotEmpty())
      assertTrue(seenCacheHeaders.all { it?.contains("no-cache") == true })

      // 2) Server updates; subsequent call MUST fetch updated copy instead of stale cache
      manifestBody = sampleManifestJson().replace("\"pages\": 603", "\"pages\": 602")
      colorsBody = """{"version":5,"riwayat":[{"id":21,"riwayaAr":"حفص من الطيبة","notesAr":["تنبيه محدث"],"creditAr":"محدث","items":[{"label":"أزرق","color":"#0000FF","descAr":"وصف محدث"}]}]}"""

      val m2 = repo.fetchManifest(forceRefresh = true)
      val c2 = repo.fetchColorsGuide()
      assertTrue(m2.isSuccess)
      assertTrue(c2.isSuccess)
      assertEquals(602, m2.getOrThrow().first { it.id == "21" }.pages)
      assertEquals(5, c2.getOrThrow().version)
      assertEquals("وصف محدث", c2.getOrThrow().riwayat.first().items.first().descAr)

      // 3) Network fails -> offline fallback returns last updated cached files cleanly without crash
      failNetwork = true
      val m3 = repo.fetchManifest(forceRefresh = true)
      val c3 = repo.fetchColorsGuide()
      assertTrue(m3.isSuccess)
      assertTrue(c3.isSuccess)
      assertEquals(602, m3.getOrThrow().first { it.id == "21" }.pages)
      assertEquals(5, c3.getOrThrow().version)
    } finally {
      scope.cancel()
      root.deleteRecursively()
    }
  }

  @Test
  fun activeMushafTotalPages_andClamping_respectPdfPageCountAndKeepMadinah604() {
    val entries = PdfManifestParser.parseManifestJson(sampleManifestJson())

    // 1) Madinah (QCF) always uses 604 even when 603-page PDF mushafs are loaded in manifest
    val madinahState = ReaderUiState(
      activeMushafIsPdf = false,
      activePdfMushafId = "21",
      pdfMushafs = entries,
      androidApiLevelText = "API test",
    )
    assertEquals(604, madinahState.activeMushafTotalPages)
    assertNull(madinahState.activePdfEntry)

    // 2) Active 603-page PDF mushaf resolves 603 and clamps last-read page 604 -> 603
    val pdf603State = ReaderUiState(
      activeMushafIsPdf = true,
      activePdfMushafId = "21",
      pdfMushafs = entries,
      androidApiLevelText = "API test",
    )
    assertEquals(603, pdf603State.activeMushafTotalPages)
    assertEquals(603, 604.coerceIn(1, pdf603State.activeMushafTotalPages))

    // 3) Active PDF not yet present in manifest falls back safely to 604
    val missingEntryState = ReaderUiState(
      activeMushafIsPdf = true,
      activePdfMushafId = "999",
      pdfMushafs = entries,
      androidApiLevelText = "API test",
    )
    assertEquals(604, missingEntryState.activeMushafTotalPages)
  }
}
