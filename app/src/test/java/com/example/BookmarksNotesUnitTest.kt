package com.example

import android.app.Application
import android.os.Looper
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.test.core.app.ApplicationProvider
import com.example.data.bookmarks.BookmarkColorTag
import com.example.data.bookmarks.BookmarkNoteEntry
import com.example.data.bookmarks.BookmarkNotesPreferences
import com.example.ui.components.BookmarkNoteEditorDialog
import com.example.ui.components.BookmarksNotesScreen
import com.example.ui.theme.QabasatTheme
import com.example.viewmodel.BookmarksNotesUiState
import com.example.viewmodel.BookmarksNotesViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class BookmarksNotesUnitTest {

  @get:Rule
  val composeTestRule = createComposeRule()

  private lateinit var app: Application
  private lateinit var prefs: BookmarkNotesPreferences
  private lateinit var vmStore: ViewModelStore

  @Before
  fun setUp() {
    app = ApplicationProvider.getApplicationContext()
    prefs = BookmarkNotesPreferences(app)
    vmStore = ViewModelStore()
    runBlocking(Dispatchers.IO) {
      prefs.resetForTest()
    }
  }

  @After
  fun tearDown() {
    vmStore.clear()
    runBlocking(Dispatchers.IO) {
      prefs.resetForTest()
    }
  }

  private fun pumpMainUntil(timeoutMs: Long = 5_000L, predicate: () -> Boolean) {
    val deadline = System.currentTimeMillis() + timeoutMs
    while (!predicate() && System.currentTimeMillis() < deadline) {
      Shadows.shadowOf(Looper.getMainLooper()).idle()
      Thread.sleep(15L)
    }
    Shadows.shadowOf(Looper.getMainLooper()).idle()
    assertTrue("Timed out waiting for condition", predicate())
  }

  @Test
  fun viewModel_saveSearchFilterAndUndoDelete() {
    val vm = ViewModelProvider(
      vmStore,
      ViewModelProvider.AndroidViewModelFactory.getInstance(app),
    )[BookmarksNotesViewModel::class.java]
    assertNotNull(vm)
    pumpMainUntil { vm.uiState.value.isLoaded }

    vm.attachVerseSnippetProvider { verseKey, _ ->
      if (verseKey == "2:255") "TEST_VERSE_SNIPPET_2_255" else null
    }

    vm.saveBookmarkNote(
      surahId = 2,
      surahNameAr = "البقرة",
      ayahNumber = 255,
      pageNumber = 42,
      mushafKey = "text:madinah_1421",
      mushafId = "madinah_1421",
      mushafIsPdf = false,
      mushafLabel = "مصحف المدينة ١٤٢١",
      noteText = "آيةُ الكُرْسِيِّ للتدبر",
      colorTag = BookmarkColorTag.EMERALD,
      nowEpochMs = 2000L,
    )
    vm.saveBookmarkNote(
      surahId = 18,
      surahNameAr = "الكهف",
      ayahNumber = 0,
      pageNumber = 293,
      mushafKey = "qiraat:qalun",
      mushafId = "qalun",
      mushafIsPdf = true,
      mushafLabel = "رواية قالون",
      noteText = "قراءة الجمعة",
      colorTag = BookmarkColorTag.BLUE,
      nowEpochMs = 3000L,
    )

    pumpMainUntil {
      vm.uiState.value.allEntries.size == 2 &&
        vm.uiState.value.verseSnippetsByKey["2:255"] == "TEST_VERSE_SNIPPET_2_255"
    }

    // Diacritic-insensitive search on note text
    vm.setSearchQuery("الكرسي")
    pumpMainUntil { vm.uiState.value.filteredEntries.size == 1 }
    assertEquals(255, vm.uiState.value.filteredEntries.first().ayahNumber)

    // Color filter
    vm.setSearchQuery("")
    vm.setColorFilter(BookmarkColorTag.BLUE)
    pumpMainUntil { vm.uiState.value.filteredEntries.size == 1 }
    assertEquals("qalun", vm.uiState.value.filteredEntries.first().mushafId)
    vm.setColorFilter(null)

    // Delete with Undo
    val target = vm.uiState.value.allEntries.first { it.ayahNumber == 255 }
    vm.deleteEntryWithUndo(target)
    pumpMainUntil { vm.uiState.value.allEntries.size == 1 && vm.uiState.value.undoEventId > 0L }

    vm.undoLastDelete()
    pumpMainUntil { vm.uiState.value.allEntries.size == 2 }

    val persisted = runBlocking(Dispatchers.IO) { prefs.entriesFlow.first() }
    assertEquals(2, persisted.size)
  }

  @Test
  fun bookmarksScreen_rendersCardAndTriggersClick() {
    val entry = BookmarkNoteEntry(
      id = "ayah|text:madinah_1421|2|255",
      surahId = 2,
      surahNameAr = "البقرة",
      ayahNumber = 255,
      pageNumber = 42,
      mushafKey = "text:madinah_1421",
      mushafId = "madinah_1421",
      mushafIsPdf = false,
      mushafLabel = "مصحف المدينة ١٤٢١",
      createdEpochMs = 1_700_000_000_000L,
      updatedEpochMs = 1_700_000_000_000L,
      noteText = "ملاحظة اختبارية",
      colorTag = BookmarkColorTag.GOLD,
    )
    var clickedId: String? = null

    composeTestRule.setContent {
      QabasatTheme(darkTheme = false) {
        BookmarksNotesScreen(
          uiState = BookmarksNotesUiState(
            isLoaded = true,
            allEntries = listOf(entry),
            filteredEntries = listOf(entry),
            verseSnippetsByKey = mapOf("2:255" to "TEST_SNIPPET"),
          ),
          onBack = {},
          onSearchQueryChange = {},
          onSelectColorFilter = {},
          onOpenBookmark = { clickedId = it.id },
          onUpdateBookmarkNote = { _, _, _ -> },
          onDeleteBookmarkWithUndo = {},
          onUndoDelete = {},
          onClearPendingUndo = {},
        )
      }
    }

    composeTestRule.onNodeWithTag("bookmarks_notes_screen").assertIsDisplayed()
    composeTestRule.onNodeWithTag("bookmark_note_card_${entry.id}").assertIsDisplayed().performClick()
    assertEquals(entry.id, clickedId)
    composeTestRule.onNodeWithText("ملاحظة اختبارية").assertIsDisplayed()
  }

  @Test
  fun bookmarkNoteEditorDialog_savesNoteAndColor() {
    var savedNote: String? = null
    var savedColor: BookmarkColorTag? = null

    composeTestRule.setContent {
      QabasatTheme(darkTheme = false) {
        BookmarkNoteEditorDialog(
          title = "سورة البقرة",
          subtitle = "مصحف المدينة ١٤٢١",
          initialNoteText = "",
          initialColorTag = BookmarkColorTag.GOLD,
          onDismiss = {},
          onSave = { note, color ->
            savedNote = note
            savedColor = color
          },
        )
      }
    }

    composeTestRule.onNodeWithTag("bookmark_note_editor_input").performTextInput("ملاحظة جديدة")
    composeTestRule.onNodeWithTag("bookmark_color_option_purple").performClick()
    composeTestRule.onNodeWithTag("bookmark_note_save_btn").performClick()
    assertEquals("ملاحظة جديدة", savedNote)
    assertEquals(BookmarkColorTag.PURPLE, savedColor)
  }
}
