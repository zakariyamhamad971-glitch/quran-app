package com.example

import android.app.Application
import android.os.Looper
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.test.core.app.ApplicationProvider
import com.example.data.tasbih.TasbihCatalog
import com.example.data.tasbih.TasbihDayBar
import com.example.data.tasbih.TasbihPreferences
import com.example.ui.components.TasbihScreen
import com.example.ui.theme.QabasatTheme
import com.example.viewmodel.TasbihUiState
import com.example.viewmodel.TasbihViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
class TasbihUnitTest {

  @get:Rule
  val composeTestRule = createComposeRule()

  private lateinit var app: Application
  private lateinit var prefs: TasbihPreferences
  private lateinit var vmStore: ViewModelStore

  @Before
  fun setUp() {
    app = ApplicationProvider.getApplicationContext()
    prefs = TasbihPreferences(app)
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
  fun factoryCreatesTasbihViewModel_withSoundOffByDefault() {
    val vm = ViewModelProvider(
      vmStore,
      ViewModelProvider.AndroidViewModelFactory.getInstance(app),
    )[TasbihViewModel::class.java]
    assertNotNull(vm)
    pumpMainUntil { vm.uiState.value.isLoaded }

    val state = vm.uiState.value
    assertFalse(state.soundEnabled)
    assertTrue(state.hapticEnabled)
    assertFalse(state.keepScreenOn)
    assertEquals(33, state.target)
    assertEquals(7, state.sevenDayBars.size)
  }

  @Test
  fun tasbihViewModel_countsUndoResetTargetAndPersistsStats() {
    val fixedToday = "2026-04-10"
    val vm = TasbihViewModel(
      application = app,
      preferences = prefs,
      todayDateProvider = { fixedToday },
    )
    pumpMainUntil { vm.uiState.value.isLoaded }

    vm.setTarget(3)
    vm.tapIncrement()
    vm.tapIncrement()
    assertEquals(2, vm.uiState.value.count)
    assertEquals(2, vm.uiState.value.todayCount)
    assertEquals(0L, vm.uiState.value.targetCompletedEventId)

    vm.tapIncrement()
    assertEquals(3, vm.uiState.value.count)
    assertEquals(3, vm.uiState.value.todayCount)
    assertEquals(1f, vm.uiState.value.cycleProgressFraction, 0.001f)
    assertEquals(1L, vm.uiState.value.targetCompletedEventId)

    // Undo decrements both session count and today's total
    vm.undoLastTap()
    assertEquals(2, vm.uiState.value.count)
    assertEquals(2, vm.uiState.value.todayCount)

    // Reset clears session counter while keeping daily stats intact
    vm.resetCounter()
    assertEquals(0, vm.uiState.value.count)
    assertEquals(2, vm.uiState.value.todayCount)
    assertEquals(2, vm.uiState.value.sevenDayBars.last().count)
    assertTrue(vm.uiState.value.sevenDayBars.last().isToday)

    // Custom phrase + preset switch
    vm.selectCustomPhrase("سبحان الله وبحمده")
    assertTrue(vm.uiState.value.isCustomPhraseSelected)
    assertEquals("سبحان الله وبحمده", vm.uiState.value.activePhraseAr)

    vm.selectPreset(1)
    assertEquals(TasbihCatalog.presets[1].textAr, vm.uiState.value.activePhraseAr)

    // Verify DataStore persistence finished cleanly
    pumpMainUntil {
      val persisted = runBlocking(Dispatchers.IO) { prefs.stateFlow.first() }
      persisted.target == 3 &&
        persisted.dailyCountsByDateKey[fixedToday] == 2 &&
        persisted.selectedPresetIndex == 1
    }
  }

  @Test
  fun tasbihScreen_rendersTapResetDialogChartAndDefaultSoundOff() {
    var tappedCount = 0
    var undoCount = 0
    var resetConfirmed = false
    var savedCustomPhrase: String? = null

    val sampleBars = listOf(
      TasbihDayBar("2026-04-04", "سبت", 10, false),
      TasbihDayBar("2026-04-05", "أحد", 33, false),
      TasbihDayBar("2026-04-06", "إثنين", 0, false),
      TasbihDayBar("2026-04-07", "ثلاثاء", 66, false),
      TasbihDayBar("2026-04-08", "أربعاء", 12, false),
      TasbihDayBar("2026-04-09", "خميس", 99, false),
      TasbihDayBar("2026-04-10", "جمعة", 15, true),
    )

    composeTestRule.setContent {
      QabasatTheme(darkTheme = false) {
        TasbihScreen(
          uiState = TasbihUiState(
            isLoaded = true,
            count = 15,
            target = 33,
            hapticEnabled = true,
            soundEnabled = false,
            keepScreenOn = false,
            todayCount = 15,
            weeklyTotalCount = 235,
            sevenDayBars = sampleBars,
            canUndo = true,
          ),
          onBack = {},
          onTapIncrement = { tappedCount++ },
          onUndoLastTap = { undoCount++ },
          onResetCounter = { resetConfirmed = true },
          onSelectPreset = {},
          onSelectCustomPhrase = { savedCustomPhrase = it },
          onSelectTarget = {},
          onHapticEnabledChange = {},
          onSoundEnabledChange = {},
          onKeepScreenOnChange = {},
        )
      }
    }

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("tasbih_screen").assertIsDisplayed()
    composeTestRule.onNodeWithTag("tasbih_tap_button").assertIsDisplayed().performClick()
    assertEquals(1, tappedCount)

    composeTestRule.onNodeWithTag("tasbih_undo_btn").performClick()
    assertEquals(1, undoCount)

    composeTestRule.onNodeWithTag("tasbih_phrase_custom").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("tasbih_custom_phrase_input").performTextInput("لا حول ولا قوة إلا بالله")
    composeTestRule.onNodeWithTag("tasbih_custom_phrase_save_btn").performClick()
    composeTestRule.waitForIdle()
    assertEquals("لا حول ولا قوة إلا بالله", savedCustomPhrase)

    composeTestRule.onNodeWithTag("tasbih_sound_switch").performScrollTo().assertIsOff()
    composeTestRule.onNodeWithTag("tasbih_weekly_chart").performScrollTo().assertIsDisplayed()

    composeTestRule.onNodeWithTag("tasbih_reset_btn").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("tasbih_reset_confirm_btn").performClick()
    assertTrue(resetConfirmed)
  }
}
