package com.example

import com.example.data.pdf.PdfManifestParser
import com.example.data.pdf.PdfRendererBridge
import com.example.data.prefs.ExtendedPdfPageSizeMode
import com.example.data.prefs.PageViewMode
import com.example.data.prefs.PersistedReaderState
import com.example.data.quran.SurahMeta
import com.example.ui.components.IndexTab
import com.example.ui.components.resolveVisibleIndexTabs
import com.example.ui.resolveEffectiveTwoPageMode
import com.example.viewmodel.ReaderUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExtendedMushafsPageBehaviorTest {

  private fun build114Surahs(): List<SurahMeta> =
    (1..114).map { id ->
      val start = (id * 5).coerceIn(1, 604)
      SurahMeta(
        id = id,
        nameArabic = "سورة $id",
        revelationOrder = id,
        versesCount = 10,
        bismillahPre = id != 1 && id != 9,
        startPage = start,
        endPage = (start + 4).coerceIn(1, 604),
        makki = true,
      )
    }

  private fun buildSurahStartPages(overrides: Map<Int, Int> = emptyMap()): List<Int> {
    val pages = MutableList(114) { idx ->
      when (idx + 1) {
        1 -> 1
        2 -> 1
        3 -> 49
        4 -> 76
        89 -> 593
        else -> (idx + 1).coerceIn(1, 603)
      }
    }
    overrides.forEach { (surahId, page) ->
      if (surahId in 1..114) {
        pages[surahId - 1] = page
      }
    }
    return pages
  }

  private fun manifestWithNewFieldsJson(): String {
    val pages21 = buildSurahStartPages().joinToString(",")
    val pages24 = buildSurahStartPages(mapOf(89 to 593)).joinToString(",")
    val pages26 = buildSurahStartPages(mapOf(4 to 77)).joinToString(",")
    return """
      [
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
          "file": "21_hafs_tayyibah.pdf",
          "titleAr": "حفص من الطيبة",
          "riwayaAr": "حفص عن عاصم (من الطيبة)",
          "pages": 603,
          "sizeMB": 84.2,
          "apiRiwayaIds": [],
          "pageNumberOffset": 1,
          "surahStartPages": [$pages21]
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
          "apiRiwayaIds": [],
          "pageNumberOffset": 1,
          "surahStartPages": [$pages24]
        },
        {
          "id": 26,
          "order": 26,
          "kind": "variant",
          "parentIds": [6],
          "sourceAr": "من الطيبة",
          "file": "26_example.pdf",
          "titleAr": "مصحف ٢٦",
          "riwayaAr": "قراءة ٢٦",
          "pages": 603,
          "sizeMB": 85.0,
          "apiRiwayaIds": [],
          "pageNumberOffset": 1,
          "surahStartPages": [$pages26]
        },
        {
          "id": 27,
          "order": 27,
          "kind": "combined",
          "file": "27_ashab_1.pdf",
          "titleAr": "مصحف الأصحاب",
          "riwayaAr": "أصحاب التوسط",
          "pages": 603,
          "sizeMB": 100.0,
          "apiRiwayaIds": [],
          "pageNumberOffset": 1
        }
      ]
    """.trimIndent()
  }

  @Test
  fun manifestParser_parsesPageNumberOffsetAndSurahStartPages_andIgnoresOnLegacyEntries() {
    val entries = PdfManifestParser.parseManifestJson(manifestWithNewFieldsJson())
    val e9 = entries.first { it.id == "9" }
    val e21 = entries.first { it.id == "21" }
    val e24 = entries.first { it.id == "24" }
    val e26 = entries.first { it.id == "26" }
    val e27 = entries.first { it.id == "27" }

    assertEquals(0, e9.effectivePageNumberOffset)
    assertFalse(e9.isExtendedQiraatMushaf)
    assertFalse(e9.hasValidSurahStartPages())

    assertEquals(1, e21.effectivePageNumberOffset)
    assertTrue(e21.hasValidSurahStartPages())
    assertEquals(1, e21.surahStartPageOrNull(1))
    assertEquals(1, e21.surahStartPageOrNull(2))
    assertEquals(49, e21.surahStartPageOrNull(3))
    assertEquals(76, e21.surahStartPageOrNull(4))

    assertEquals(77, e26.surahStartPageOrNull(4))
    assertEquals(593, e24.surahStartPageOrNull(89))

    assertEquals(1, e27.effectivePageNumberOffset)
    assertFalse(e27.hasValidSurahStartPages())
  }

  @Test
  fun pageNumberOffset_convertsDisplayAndTypedInputForExtended_andKeepsLegacyUnchanged() {
    val entries = PdfManifestParser.parseManifestJson(manifestWithNewFieldsJson())
    val e21 = entries.first { it.id == "21" } // pages=603, offset=1 -> printed range 2..604
    val e9 = entries.first { it.id == "9" } // pages=604, offset=0 -> printed range 1..604

    // Extended mushaf display numbers
    assertEquals(2, e21.displayPageNumber(1))
    assertEquals(50, e21.displayPageNumber(49))
    assertEquals(604, e21.displayPageNumber(603))

    // Typed printed number -> 1-based PDF page index
    assertEquals(1, e21.pageIndexFromDisplayNumber(2))
    assertEquals(49, e21.pageIndexFromDisplayNumber(50))
    assertEquals(603, e21.pageIndexFromDisplayNumber(604))
    // Out-of-range inputs rejected
    assertNull(e21.pageIndexFromDisplayNumber(1))
    assertNull(e21.pageIndexFromDisplayNumber(605))

    // Legacy 1..20 keeps identity mapping
    assertEquals(1, e9.displayPageNumber(1))
    assertEquals(604, e9.displayPageNumber(604))
    assertEquals(1, e9.pageIndexFromDisplayNumber(1))
    assertEquals(604, e9.pageIndexFromDisplayNumber(604))
    assertNull(e9.pageIndexFromDisplayNumber(605))
  }

  @Test
  fun readerUiState_usesSurahStartPagesForExtended_andHidesSurahListAndJuzTabAppropriately() {
    val entries = PdfManifestParser.parseManifestJson(manifestWithNewFieldsJson())
    val madinahSurahs = build114Surahs()

    // Extended with valid surahStartPages (id 21) -> uses PDF surahStartPages, NOT Madinah pages; hides Juz tab
    val ext21State = ReaderUiState(
      activeMushafIsPdf = true,
      activePdfMushafId = "21",
      pdfMushafs = entries,
      surahs = madinahSurahs,
    )
    assertTrue(ext21State.suppressMadinahMetadataForActivePdf)
    assertFalse(ext21State.hideIndexSurahList)
    assertEquals(1, ext21State.activePageNumberOffset)
    val effective21 = ext21State.effectiveIndexSurahs
    assertEquals(114, effective21.size)
    assertEquals(1, effective21.first { it.id == 2 }.startPage) // NOT Madinah 2*5=10
    assertEquals(49, effective21.first { it.id == 3 }.startPage)
    assertEquals(listOf(IndexTab.SURAH, IndexTab.BOOKMARKS), resolveVisibleIndexTabs(hideSurahList = ext21State.hideIndexSurahList, hideJuzTab = ext21State.suppressMadinahMetadataForActivePdf))

    // Extended with missing/invalid surahStartPages (id 27) -> hides Surah list & Juz tab; shows only BOOKMARKS
    val ext27State = ReaderUiState(
      activeMushafIsPdf = true,
      activePdfMushafId = "27",
      pdfMushafs = entries,
      surahs = madinahSurahs,
    )
    assertTrue(ext27State.suppressMadinahMetadataForActivePdf)
    assertTrue(ext27State.hideIndexSurahList)
    assertTrue(ext27State.effectiveIndexSurahs.isEmpty())
    assertEquals(listOf(IndexTab.BOOKMARKS), resolveVisibleIndexTabs(hideSurahList = ext27State.hideIndexSurahList, hideJuzTab = ext27State.suppressMadinahMetadataForActivePdf))

    // Legacy PDF (id 9) -> keeps Madinah surah list and all 3 tabs
    val legacy9State = ReaderUiState(
      activeMushafIsPdf = true,
      activePdfMushafId = "9",
      pdfMushafs = entries,
      surahs = madinahSurahs,
    )
    assertFalse(legacy9State.suppressMadinahMetadataForActivePdf)
    assertFalse(legacy9State.hideIndexSurahList)
    assertEquals(0, legacy9State.activePageNumberOffset)
    assertEquals(10, legacy9State.effectiveIndexSurahs.first { it.id == 2 }.startPage)
    assertEquals(listOf(IndexTab.SURAH, IndexTab.JUZ, IndexTab.BOOKMARKS), resolveVisibleIndexTabs(hideSurahList = false, hideJuzTab = false))
  }

  @Test
  fun extendedQiraat_enforcesSinglePageInLandscape_andDefaultsPageSizeToFitWidth() {
    // Extended 21-30 always single-page even in landscape and even if PageViewMode is TWO_PAGES or AUTO
    assertFalse(resolveEffectiveTwoPageMode(PageViewMode.AUTO, isLandscape = true, isExtendedQiraatMushaf = true))
    assertFalse(resolveEffectiveTwoPageMode(PageViewMode.TWO_PAGES, isLandscape = true, isExtendedQiraatMushaf = true))
    assertFalse(resolveEffectiveTwoPageMode(PageViewMode.SINGLE, isLandscape = true, isExtendedQiraatMushaf = true))

    // Legacy 1-20 & Madinah follow landscape / setting as before
    assertTrue(resolveEffectiveTwoPageMode(PageViewMode.AUTO, isLandscape = true, isExtendedQiraatMushaf = false))
    assertFalse(resolveEffectiveTwoPageMode(PageViewMode.AUTO, isLandscape = false, isExtendedQiraatMushaf = false))
    assertTrue(resolveEffectiveTwoPageMode(PageViewMode.TWO_PAGES, isLandscape = false, isExtendedQiraatMushaf = false))

    // Default extended PDF page size mode is FIT_WIDTH ("ملائم للعرض")
    assertEquals(ExtendedPdfPageSizeMode.FIT_WIDTH, PersistedReaderState().extendedPdfPageSizeMode)
    assertEquals(ExtendedPdfPageSizeMode.FIT_WIDTH, ReaderUiState().extendedPdfPageSizeMode)
    assertEquals("ملائم للعرض", ExtendedPdfPageSizeMode.FIT_WIDTH.labelAr)
  }

  @Test
  fun verticalTrimPlan_collapsesMiddleEmptySpaceWhilePreservingBottomPageNumberAndFrame() {
    val width = 300
    val height = 600
    val white = 0xFFFFFFFF.toInt()
    val black = 0xFF000000.toInt()

    // Simulate a half-page with outer vertical frame lines (x=15, x=284), top Quran text (y=40..210),
    // huge blank middle gap (y=211..549), thin bottom horizontal rule (y=552..554),
    // and centered printed page number (y=562..575, x=140..160).
    val rowsShortPage = Array(height) { y ->
      IntArray(width) { x ->
        val isOuterVerticalFrame = (x == 15 || x == 284) && y in 30..555
        val isBodyText = y in 40..210 && x in 45..255
        val isBottomThinRule = y in 552..554 && x in 20..280
        val isBottomPageNumber = y in 562..575 && x in 140..160
        if (isOuterVerticalFrame || isBodyText || isBottomThinRule || isBottomPageNumber) black else white
      }
    }

    val shortPlan = PdfRendererBridge.computeVerticalTrimPlan(width, height) { y, out ->
      System.arraycopy(rowsShortPage[y], 0, out, 0, width)
    }
    assertTrue(shortPlan.hasBottomPageNumber)
    assertTrue(shortPlan.hasCollapsedGap)
    // Top content cuts shortly after y=210 (around 0.35..0.40) and definitely below 0.45
    assertTrue("Expected topSectionEndFraction < 0.45 but was ${shortPlan.topSectionEndFraction}", shortPlan.topSectionEndFraction < 0.45f)
    // Bottom band includes y=562..575
    assertTrue(shortPlan.bottomBandStartFraction > 0.85f)
    assertTrue(shortPlan.bottomBandEndFraction >= 575f / 600f)
    // Total trimmed bitmap fraction is much shorter than full page
    assertTrue("Expected effectiveHeightFraction < 0.50 but was ${shortPlan.effectiveHeightFraction}", shortPlan.effectiveHeightFraction < 0.50f)

    // Full page with text extending down to y=535 should NOT collapse gap
    val rowsFullPage = Array(height) { y ->
      IntArray(width) { x ->
        val isOuterVerticalFrame = (x == 15 || x == 284) && y in 30..555
        val isBodyText = y in 40..535 && x in 45..255
        val isBottomThinRule = y in 552..554 && x in 20..280
        val isBottomPageNumber = y in 562..575 && x in 140..160
        if (isOuterVerticalFrame || isBodyText || isBottomThinRule || isBottomPageNumber) black else white
      }
    }
    val fullPlan = PdfRendererBridge.computeVerticalTrimPlan(width, height) { y, out ->
      System.arraycopy(rowsFullPage[y], 0, out, 0, width)
    }
    assertTrue(fullPlan.hasBottomPageNumber)
    assertFalse(fullPlan.hasCollapsedGap)
  }
}
