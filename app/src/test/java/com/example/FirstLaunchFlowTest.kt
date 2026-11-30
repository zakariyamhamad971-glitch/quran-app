package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.example.data.prefs.ReaderPreferences
import com.example.data.quran.EditionDownloadProgress
import com.example.data.quran.MushafDownloadState
import com.example.ui.components.MushafSelectorScreen
import com.example.ui.theme.QabasatTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class FirstLaunchFlowTest {

  @get:Rule
  val composeTestRule = createComposeRule()

  @Test
  fun notificationPermissionPromptFlag_defaultsFalse_andPersistsOnceMarked() = runTest {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val prefs = ReaderPreferences(context)
    prefs.resetForTest()

    val initialState = prefs.stateFlow.first()
    assertFalse(initialState.hasPromptedNotificationPermission)
    assertTrue(initialState.downloadedMushafIds.isEmpty())
    assertFalse(initialState.activeMushafIsPdf)

    prefs.markNotificationPermissionPrompted()

    val updatedState = prefs.stateFlow.first()
    assertTrue(updatedState.hasPromptedNotificationPermission)
  }

  @Test
  fun mushafSelectorScreen_displaysFullScreenWithCloseActionAndOfflineError() {
    var closed = false
    var retried = false
    composeTestRule.setContent {
      QabasatTheme {
        MushafSelectorScreen(
          downloadStates = mapOf(
            "madinah_1421" to MushafDownloadState(
              mushafId = "madinah_1421",
              isDownloading = false,
              progress = EditionDownloadProgress(totalFiles = 10, completedFiles = 2),
              errorMessage = "لا يوجد اتصال بالإنترنت. يرجى تفعيل الشبكة والضغط على إعادة المحاولة لاستكمال التحميل من آخر ملف نجح.",
            ),
          ),
          onStartDownload = { retried = true },
          onCancelDownload = {},
          onClose = { closed = true },
        )
      }
    }

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("mushaf_selector_fullscreen").assertIsDisplayed()
    composeTestRule.onNodeWithText("تنزيل المصحف").assertIsDisplayed()
    composeTestRule.onNodeWithText("إعادة المحاولة").assertIsDisplayed()
    composeTestRule.onNodeWithText("إعادة المحاولة").performClick()
    composeTestRule.waitForIdle()
    assertTrue(retried)

    composeTestRule.onNodeWithTag("mushaf_selector_close_button").performClick()
    composeTestRule.waitForIdle()
    assertTrue(closed)
  }
}
