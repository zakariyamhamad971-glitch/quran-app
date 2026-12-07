package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.pdf.PdfMushafEntry
import com.example.data.prefs.ReaderPreferences
import com.example.data.prefs.SavedOtherRiwayaChoice
import com.example.viewmodel.ReaderUiState
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class OtherRiwayaLogicTest {

  @Test
  fun `activeMushafHasPageToAyahMapping disables auto page-follow for extended qiraat PDFs and keeps it for Madinah`() {
    val extendedRuways = PdfMushafEntry(
      id = "28",
      order = 28,
      titleAr = "رويس عن يعقوب",
      riwayaAr = "رويس",
      file = "28_ruways.pdf",
      thumb = "",
      pages = 603,
      sizeMB = 150.0,
      apiRiwayaIds = emptyList(),
      kind = "extended",
      pageNumberOffset = 1,
    )
    val madinahPdf = PdfMushafEntry(
      id = "2",
      order = 2,
      titleAr = "شعبة",
      riwayaAr = "شعبة عن عاصم",
      file = "2_shuba.pdf",
      thumb = "thumb.jpg",
      pages = 604,
      sizeMB = 120.0,
      apiRiwayaIds = listOf(2),
      kind = "standard",
    )

    val textState = ReaderUiState(activeMushafIsPdf = false, androidApiLevelText = "API")
    assertTrue(textState.activeMushafHasPageToAyahMapping)
    assertTrue(textState.mushafHasOwnReciters)

    val extendedState = ReaderUiState(
      activeMushafIsPdf = true,
      activePdfMushafId = "28",
      pdfMushafs = listOf(extendedRuways, madinahPdf),
      androidApiLevelText = "API",
    )
    assertFalse(extendedState.activeMushafHasPageToAyahMapping)
    assertFalse(extendedState.mushafHasOwnReciters)

    val shubaState = ReaderUiState(
      activeMushafIsPdf = true,
      activePdfMushafId = "2",
      pdfMushafs = listOf(extendedRuways, madinahPdf),
      androidApiLevelText = "API",
    )
    assertTrue(shubaState.activeMushafHasPageToAyahMapping)
    assertTrue(shubaState.mushafHasOwnReciters)
  }

  @Test
  fun `per-mushaf other riwaya selection and hotCacheMaxBytes persist independently in ReaderPreferences`() = runBlocking {
    val ctx = ApplicationProvider.getApplicationContext<Context>()
    val prefs = ReaderPreferences(ctx)
    prefs.resetForTest()

    val mushafKey28 = ReaderPreferences.mushafAudioKey(
      activeMushafIsPdf = true,
      activePdfMushafId = "28",
      activeTextMushafId = "madinah_1421",
    )
    val mushafKey2 = ReaderPreferences.mushafAudioKey(
      activeMushafIsPdf = true,
      activePdfMushafId = "2",
      activeTextMushafId = "madinah_1421",
    )

    val choiceIbnKathir = SavedOtherRiwayaChoice(
      riwayaId = 7,
      riwayaName = "البزي عن ابن كثير",
      reciterKey = "mp3q_99_77",
      reciterId = 99,
      moshafId = 77,
      displayName = "الشيخ أحمد نعينع",
      moshafName = "البزي عن ابن كثير - مرتل",
    )

    prefs.saveOtherRiwayaChoice(mushafKey28, choiceIbnKathir)
    prefs.setHotCacheMaxBytes(ReaderPreferences.HOT_CACHE_2_GB)

    val loaded = prefs.stateFlow.first()
    assertEquals(choiceIbnKathir, loaded.savedOtherRiwayaByMushaf[mushafKey28])
    assertNull(loaded.savedOtherRiwayaByMushaf[mushafKey2])
    assertEquals(ReaderPreferences.HOT_CACHE_2_GB, loaded.hotCacheMaxBytes)

    // Returning to mushaf's own reciter clears only that mushaf's override
    prefs.clearOtherRiwayaChoice(mushafKey28)
    val afterClear = prefs.stateFlow.first()
    assertNull(afterClear.savedOtherRiwayaByMushaf[mushafKey28])

    prefs.resetForTest()
  }
}
