package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.example.data.adhkar.AdhkarCatalog
import com.example.data.adhkar.AdhkarCategory
import com.example.data.adhkar.AdhkarItem
import com.example.data.adhkar.AdhkarPeriod
import com.example.data.khatma.DailyWirdSlice
import com.example.data.khatma.KhatmaPlan
import com.example.data.khatma.WirdVerseRangeSummary
import com.example.data.prayer.DailyPrayerTimesRecord
import com.example.data.prayer.NextPrayerTarget
import com.example.data.prayer.PrayerType
import com.example.ui.components.YourDayScreen
import com.example.ui.navigation.AppSection
import com.example.ui.theme.QabasatTheme
import com.example.viewmodel.AdhkarUiState
import com.example.viewmodel.AdhkarViewModel
import com.example.viewmodel.KhatmaUiState
import com.example.viewmodel.PrayerTimesUiState
import com.example.viewmodel.QiblaUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class YourDayUnitTest {

  @get:Rule
  val composeTestRule = createComposeRule()

  @Test
  fun appSectionRegistry_containsYourDayTab() {
    val yourDay = AppSection.entries.firstOrNull { it == AppSection.YOUR_DAY }
    assertEquals("يومك", yourDay?.labelAr)
    assertEquals("nav_tab_your_day", yourDay?.testTag)
  }

  @Test
  fun yourDayScreen_rendersAllCoreCardsAndFiresActions() {
    var prayersOpened = false
    var khatmaOpened = false
    var openedAdhkarCatId: String? = null
    var qiblaOpened = false
    var remindersOpened = false

    val now = System.currentTimeMillis()
    val todayRecord = DailyPrayerTimesRecord(
      dateKey = "2026-12-12",
      year = 2026,
      month = 12,
      day = 12,
      fajrEpochMs = now - 3_600_000L,
      sunriseEpochMs = now - 2_400_000L,
      dhuhrEpochMs = now + 3_600_000L,
      asrEpochMs = now + 7_200_000L,
      maghribEpochMs = now + 10_800_000L,
      ishaEpochMs = now + 14_400_000L,
    )
    val expectedPeriod = AdhkarViewModel.resolveAutomaticPeriod(todayRecord, now)
    assertEquals(AdhkarPeriod.MORNING, expectedPeriod)

    val morningCat = AdhkarCategory(
      id = "morning",
      groupId = "g1",
      order = 1,
      titleAr = "أذكار الصباح",
      items = listOf(
        AdhkarItem(id = "m1", textAr = "TEST_MORNING_DHIKR", count = 1),
      ),
    )

    val prayerUi = PrayerTimesUiState(
      todayRecord = todayRecord,
      nextPrayer = NextPrayerTarget(
        prayerType = PrayerType.DHUHR,
        targetEpochMs = now + 3_600_000L,
        isTomorrow = false,
      ),
      gregorianDateText = "١٢ ديسمبر ٢٠٢٦",
      hijriDateText = "٢ رجب ١٤٤٨",
    )

    val adhkarUi = AdhkarUiState(
      isLoading = false,
      catalog = AdhkarCatalog(
        version = 3,
        source = "TEST",
        sourceUrl = "https://example.invalid",
        license = "MIT",
        groups = emptyList(),
        categories = listOf(morningCat),
      ),
      morningCategory = morningCat,
    )

    composeTestRule.setContent {
      QabasatTheme(darkTheme = false) {
        YourDayScreen(
          prayerUiState = prayerUi,
          khatmaUiState = KhatmaUiState(isLoaded = true, activePlan = null),
          adhkarUiState = adhkarUi,
          qiblaUiState = QiblaUiState(cityName = "مكة المكرمة", qiblaBearingDeg = 136.0, distanceKm = 1200.0),
          isDarkTheme = false,
          applyBottomNavInsets = false,
          onOpenPrayers = { prayersOpened = true },
          onStartDailyWird = { _, _ -> },
          onOpenKhatma = { khatmaOpened = true },
          onOpenCurrentAdhkar = { openedAdhkarCatId = it },
          onOpenQibla = { qiblaOpened = true },
          onOpenAdhkarReminders = { remindersOpened = true },
        )
      }
    }

    composeTestRule.onNodeWithTag("your_day_screen").assertIsDisplayed()
    composeTestRule.onNodeWithTag("your_day_prayer_card").assertIsDisplayed().performClick()
    assertTrue(prayersOpened)

    composeTestRule.onNodeWithTag("your_day_khatma_create_btn").performScrollTo().assertIsDisplayed().performClick()
    assertTrue(khatmaOpened)

    composeTestRule.onNodeWithTag("your_day_adhkar_open_btn").performScrollTo().assertIsDisplayed().performClick()
    assertEquals("morning", openedAdhkarCatId)

    composeTestRule.onNodeWithTag("your_day_qibla_open_btn").performScrollTo().assertIsDisplayed().performClick()
    assertTrue(qiblaOpened)

    composeTestRule.onNodeWithTag("your_day_adhkar_reminders_btn").performScrollTo().assertIsDisplayed().performClick()
    assertTrue(remindersOpened)
  }

  @Test
  fun yourDayScreen_activeKhatma_showsStartAndPlanButtons() {
    var startedPage: Int? = null
    val plan = KhatmaPlan(
      id = "k1",
      mushafKey = "text:madinah_1421",
      mushafId = "madinah_1421",
      mushafIsPdf = false,
      mushafLabel = "مصحف المدينة ١٤٢١",
      totalPages = 604,
      startPage = 1,
      completedUpToPage = 20,
      durationDays = 30,
      startDateKey = "2026-12-12",
    )
    val wird = DailyWirdSlice(
      startPage = 21,
      endPage = 40,
      pageCount = 20,
      dayNumber = 2,
      totalDays = 30,
      remainingDays = 29,
      scheduledEndDateKey = "2027-01-10",
      isCompletedToday = false,
      isBeforeStartDate = false,
    )

    composeTestRule.setContent {
      QabasatTheme(darkTheme = true) {
        YourDayScreen(
          prayerUiState = PrayerTimesUiState(),
          khatmaUiState = KhatmaUiState(
            isLoaded = true,
            activePlan = plan,
            dailyWird = wird,
            verseRangeSummary = WirdVerseRangeSummary(displayTextAr = "البقرة ١٤٢ — ٢٥٢"),
          ),
          adhkarUiState = AdhkarUiState(isLoading = false),
          qiblaUiState = QiblaUiState(),
          isDarkTheme = true,
          applyBottomNavInsets = false,
          onOpenPrayers = {},
          onStartDailyWird = { _, page -> startedPage = page },
          onOpenKhatma = {},
          onOpenCurrentAdhkar = {},
          onOpenQibla = {},
          onOpenAdhkarReminders = {},
        )
      }
    }

    composeTestRule.onNodeWithTag("your_day_khatma_start_btn").performScrollTo().assertIsDisplayed().performClick()
    assertEquals(21, startedPage)
    composeTestRule.onNodeWithTag("your_day_khatma_open_btn").performScrollTo().assertIsDisplayed()
    composeTestRule.onNodeWithText("مصحف المدينة ١٤٢١").assertIsDisplayed()
  }
}
