package com.example.data.adhkar

import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import com.example.ui.components.AdhkarCategoryScreen
import com.example.ui.components.AdhkarHomeScreen
import com.example.ui.components.AdhkarNavState
import com.example.ui.components.AdhkarRoute
import com.example.ui.components.rememberAdhkarNavState
import com.example.ui.theme.QabasatTheme
import com.example.viewmodel.AdhkarUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AdhkarNavigationTest {

  @get:Rule
  val composeTestRule = createAndroidComposeRule<ComponentActivity>()

  /**
   * TEST_ONLY_SYNTHETIC_FIXTURE: Contains zero real religious text.
   */
  private fun syntheticUiState(): AdhkarUiState {
    val morningCat = AdhkarCategory(
      id = "morning",
      groupId = "test_grp",
      order = 1,
      titleAr = "TEST_ONLY_MORNING_CAT",
      items = listOf(
        AdhkarItem(
          id = "m_1",
          textAr = "TEST_ONLY_MORNING_DHIKR_1",
          count = 3,
        ),
      ),
    )
    val eveningCat = AdhkarCategory(
      id = "evening",
      groupId = "test_grp",
      order = 2,
      titleAr = "TEST_ONLY_EVENING_CAT",
      items = listOf(
        AdhkarItem(
          id = "e_1",
          textAr = "TEST_ONLY_EVENING_DHIKR_1",
          count = 3,
        ),
      ),
    )
    val catalog = AdhkarCatalog(
      version = 3,
      source = "TEST_ONLY",
      sourceUrl = "",
      license = "TEST",
      groups = listOf(
        AdhkarGroup(id = "test_grp", titleAr = "TEST_ONLY_GROUP", order = 1),
      ),
      categories = listOf(morningCat, eveningCat),
    )
    return AdhkarUiState(
      catalog = catalog,
      morningCategory = morningCat,
      eveningCategory = eveningCat,
    )
  }

  @Test
  fun `nav state preserves back stack and scroll positions across serialization and restoration`() {
    val state = AdhkarNavState()
    state.updateScrollPosition(AdhkarNavState.SCROLL_KEY_HOME, index = 3, offset = 45)
    state.openGroup("test_grp")
    state.updateScrollPosition(AdhkarNavState.groupScrollKey("test_grp"), index = 2, offset = 110)
    state.openCategory("morning")

    // Simulate rotation / background state save + restore
    val restored = AdhkarNavState.restoreState(state.serializeState())
    assertEquals(
      listOf(
        AdhkarRoute.Home,
        AdhkarRoute.GroupCategories("test_grp"),
        AdhkarRoute.Category("morning", null),
      ),
      restored.backStack,
    )
    assertEquals(3, restored.scrollPositionFor(AdhkarNavState.SCROLL_KEY_HOME).index)
    assertEquals(45, restored.scrollPositionFor(AdhkarNavState.SCROLL_KEY_HOME).offset)
    assertEquals(2, restored.scrollPositionFor(AdhkarNavState.groupScrollKey("test_grp")).index)
    assertEquals(110, restored.scrollPositionFor(AdhkarNavState.groupScrollKey("test_grp")).offset)

    // Pop category -> back to GroupCategories with scroll preserved
    assertTrue(restored.pop())
    assertEquals(AdhkarRoute.GroupCategories("test_grp"), restored.currentRoute)
    assertEquals(2, restored.scrollPositionFor(AdhkarNavState.groupScrollKey("test_grp")).index)
    assertEquals(110, restored.scrollPositionFor(AdhkarNavState.groupScrollKey("test_grp")).offset)

    // Pop group -> back to Home with scroll preserved
    assertTrue(restored.pop())
    assertEquals(AdhkarRoute.Home, restored.currentRoute)
    assertEquals(3, restored.scrollPositionFor(AdhkarNavState.SCROLL_KEY_HOME).index)

    // At Home root -> pop returns false
    assertFalse(restored.pop())
  }

  @Test
  fun `nav state returns to Favorites, UserAdhkar, or Home depending on origin`() {
    val state = AdhkarNavState()

    state.openFavorites()
    state.openCategory("fav_cat", "fav_item")
    assertTrue(state.pop())
    assertEquals(AdhkarRoute.Favorites, state.currentRoute)
    assertTrue(state.pop())
    assertEquals(AdhkarRoute.Home, state.currentRoute)

    state.openUserAdhkar()
    state.openCategory("user_cat")
    assertTrue(state.pop())
    assertEquals(AdhkarRoute.UserAdhkar, state.currentRoute)
    assertTrue(state.pop())
    assertEquals(AdhkarRoute.Home, state.currentRoute)

    state.openCategory("morning")
    assertTrue(state.pop())
    assertEquals(AdhkarRoute.Home, state.currentRoute)
  }

  @Test
  fun `top arrow and system back step back one level at a time from dhikr screen to group list to adhkar home`() {
    val uiState = syntheticUiState()
    var exitedToAppHome by mutableStateOf(false)
    lateinit var navRef: AdhkarNavState

    composeTestRule.setContent {
      QabasatTheme {
        val navState = rememberAdhkarNavState()
        navRef = navState
        BackHandler(enabled = !navState.canPop) {
          exitedToAppHome = true
        }
        val catRoute = navState.currentRoute as? AdhkarRoute.Category
        if (catRoute == null) {
          AdhkarHomeScreen(
            uiState = uiState,
            navState = navState,
            applyBottomNavInsets = false,
            onSearchQueryChanged = {},
            onRetryLoad = {},
            onOpenCategory = { catId, itemId -> navState.openCategory(catId, itemId) },
            onToggleFavoriteCategory = {},
            onToggleFavoriteItem = {},
            onCreateUserCategory = {},
            onRenameUserCategory = { _, _ -> },
            onDeleteUserCategory = {},
            onOpenSettings = {},
          )
        } else {
          val category = uiState.findCategoryById(catRoute.categoryId)!!
          AdhkarCategoryScreen(
            category = category,
            uiState = uiState,
            initialItemId = catRoute.initialItemId,
            onBack = { navState.pop() },
            onOpenSettings = {},
            onFontSizeChange = {},
            onToggleCategoryFavorite = {},
            onToggleListViewMode = {},
            onTapCounter = { _, _ -> },
            onResetItemCounter = {},
            onResetCategoryCounters = {},
            onSetCustomTarget = { _, _ -> },
            onToggleItemFavorite = {},
            onUpsertUserItem = { _, _, _, _ -> },
            onDeleteUserItem = {},
          )
        }
      }
    }

    composeTestRule.waitForIdle()
    // 1. Scroll to and tap group -> opens group's category list
    composeTestRule.onNodeWithTag("adhkar_groups_list")
      .performScrollToNode(hasTestTag("adhkar_group_test_grp"))
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("adhkar_group_test_grp").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("adhkar_categories_list").assertIsDisplayed()

    // 2. Tap Morning category -> opens Dhikr screen
    composeTestRule.onNodeWithTag("adhkar_category_row_morning").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("adhkar_category_screen").assertIsDisplayed()
    composeTestRule.onNodeWithText("TEST_ONLY_MORNING_DHIKR_1").assertIsDisplayed()

    // 3. Tap top arrow back -> goes back ONE step to group category list (NOT Adhkar home)
    composeTestRule.onNodeWithTag("adhkar_category_back").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("adhkar_categories_list").assertIsDisplayed()
    assertEquals(AdhkarRoute.GroupCategories("test_grp"), navRef.currentRoute)
    assertFalse(exitedToAppHome)

    // 4. Tap Evening category from the group list -> opens Evening Dhikr screen
    composeTestRule.onNodeWithTag("adhkar_category_row_evening").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithText("TEST_ONLY_EVENING_DHIKR_1").assertIsDisplayed()

    // 5. System back -> goes back ONE step to group category list
    composeTestRule.runOnUiThread {
      composeTestRule.activity.onBackPressedDispatcher.onBackPressed()
    }
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("adhkar_categories_list").assertIsDisplayed()
    assertEquals(AdhkarRoute.GroupCategories("test_grp"), navRef.currentRoute)
    assertFalse(exitedToAppHome)

    // 6. System back from group category list -> goes back to Adhkar home
    composeTestRule.runOnUiThread {
      composeTestRule.activity.onBackPressedDispatcher.onBackPressed()
    }
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("adhkar_group_test_grp").assertIsDisplayed()
    assertEquals(AdhkarRoute.Home, navRef.currentRoute)
    assertFalse(exitedToAppHome)

    // 7. System back from Adhkar home -> triggers normal outer back behavior
    composeTestRule.runOnUiThread {
      composeTestRule.activity.onBackPressedDispatcher.onBackPressed()
    }
    composeTestRule.waitForIdle()
    assertTrue(exitedToAppHome)
  }

  @Test
  fun `opening pinned card or current adhkar card from adhkar home returns to adhkar home on back`() {
    val uiState = syntheticUiState()

    composeTestRule.setContent {
      QabasatTheme {
        val navState = rememberAdhkarNavState()
        val catRoute = navState.currentRoute as? AdhkarRoute.Category
        if (catRoute == null) {
          AdhkarHomeScreen(
            uiState = uiState,
            navState = navState,
            applyBottomNavInsets = false,
            onSearchQueryChanged = {},
            onRetryLoad = {},
            onOpenCategory = { catId, itemId -> navState.openCategory(catId, itemId) },
            onToggleFavoriteCategory = {},
            onToggleFavoriteItem = {},
            onCreateUserCategory = {},
            onRenameUserCategory = { _, _ -> },
            onDeleteUserCategory = {},
            onOpenSettings = {},
          )
        } else {
          val category = uiState.findCategoryById(catRoute.categoryId)!!
          AdhkarCategoryScreen(
            category = category,
            uiState = uiState,
            initialItemId = catRoute.initialItemId,
            onBack = { navState.pop() },
            onOpenSettings = {},
            onFontSizeChange = {},
            onToggleCategoryFavorite = {},
            onToggleListViewMode = {},
            onTapCounter = { _, _ -> },
            onResetItemCounter = {},
            onResetCategoryCounters = {},
            onSetCustomTarget = { _, _ -> },
            onToggleItemFavorite = {},
            onUpsertUserItem = { _, _, _, _ -> },
            onDeleteUserItem = {},
          )
        }
      }
    }

    composeTestRule.waitForIdle()
    // Open via pinned Morning card
    composeTestRule.onNodeWithTag("adhkar_pinned_morning_card").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("adhkar_category_screen").assertIsDisplayed()

    // Top arrow back -> returns to Adhkar home
    composeTestRule.onNodeWithTag("adhkar_category_back").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("adhkar_pinned_morning_card").assertIsDisplayed()

    // Open via Current Adhkar card
    composeTestRule.onNodeWithTag("adhkar_current_hero_card").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("adhkar_category_screen").assertIsDisplayed()

    // System back -> returns to Adhkar home
    composeTestRule.runOnUiThread {
      composeTestRule.activity.onBackPressedDispatcher.onBackPressed()
    }
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("adhkar_current_hero_card").assertIsDisplayed()
  }
}
