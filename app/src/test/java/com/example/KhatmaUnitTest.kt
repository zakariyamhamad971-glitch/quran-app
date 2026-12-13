package com.example

import android.app.Application
import android.os.Looper
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.test.core.app.ApplicationProvider
import com.example.data.khatma.KhatmaCalculator
import com.example.data.khatma.KhatmaPlan
import com.example.data.khatma.KhatmaPreferences
import com.example.data.khatma.KhatmaReminderScheduler
import com.example.data.prayer.DailyPrayerTimesRecord
import com.example.data.prayer.PrayerType
import com.example.data.prefs.ReaderPreferences
import com.example.data.quran.SurahMeta
import com.example.viewmodel.KhatmaActiveMushafInfo
import com.example.viewmodel.KhatmaViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class KhatmaUnitTest {

  private lateinit var app: Application
  private lateinit var khatmaPrefs: KhatmaPreferences
  private lateinit var readerPrefs: ReaderPreferences
  private lateinit var vmStore: ViewModelStore

  @Before
  fun setUp() {
    app = ApplicationProvider.getApplicationContext()
    khatmaPrefs = KhatmaPreferences(app)
    readerPrefs = ReaderPreferences(app)
    vmStore = ViewModelStore()
    runBlocking(Dispatchers.IO) {
      khatmaPrefs.resetForTest()
    }
  }

  @After
  fun tearDown() {
    vmStore.clear()
    runBlocking(Dispatchers.IO) {
      khatmaPrefs.resetForTest()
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
  fun androidViewModelFactory_createsKhatmaViewModelCleanly() {
    val vm = ViewModelProvider(
      vmStore,
      ViewModelProvider.AndroidViewModelFactory.getInstance(app),
    )[KhatmaViewModel::class.java]
    assertNotNull(vm)
    assertNotNull(vm.uiState.value)
  }

  @Test
  fun dailyWird_adaptsToActiveMushafPageCount_both604AndCustomLength() {
    val standardPlan = KhatmaPlan(
      mushafKey = "text:madinah_1421",
      mushafId = "madinah_1421",
      mushafIsPdf = false,
      mushafLabel = "مصحف المدينة",
      totalPages = 604,
      startPage = 1,
      completedUpToPage = 0,
      durationDays = 30,
      startDateKey = "2026-12-01",
      anchorDateKey = "2026-12-01",
      anchorCompletedUpToPage = 0,
    )
    val day1Std = KhatmaCalculator.computeDailyWird(standardPlan, "2026-12-01")
    assertEquals(1, day1Std.startPage)
    assertEquals(21, day1Std.endPage)
    assertEquals(21, day1Std.pageCount)
    assertNull(day1Std.missedDaysInfo)

    // Custom 420-page mushaf (verifies totalPages is never hardcoded to 604)
    val customPlan = KhatmaPlan(
      mushafKey = "pdf:custom_qiraat",
      mushafId = "custom_qiraat",
      mushafIsPdf = true,
      mushafLabel = "مصحف مخصص",
      totalPages = 420,
      startPage = 21,
      completedUpToPage = 20,
      durationDays = 10,
      startDateKey = "2026-12-01",
      anchorDateKey = "2026-12-01",
      anchorCompletedUpToPage = 20,
    )
    val day1Custom = KhatmaCalculator.computeDailyWird(customPlan, "2026-12-01")
    assertEquals(21, day1Custom.startPage)
    assertEquals(60, day1Custom.endPage)
    assertEquals(40, day1Custom.pageCount)
  }

  @Test
  fun missedDays_spreadAndExtend_adjustScheduleProperly() {
    val plan = KhatmaPlan(
      mushafKey = "text:madinah_1421",
      mushafId = "madinah_1421",
      mushafIsPdf = false,
      mushafLabel = "مصحف المدينة",
      totalPages = 604,
      startPage = 1,
      completedUpToPage = 21,
      durationDays = 30,
      startDateKey = "2026-12-01",
      anchorDateKey = "2026-12-01",
      anchorCompletedUpToPage = 0,
    )

    val day5Slice = KhatmaCalculator.computeDailyWird(plan, "2026-12-05")
    assertNotNull(day5Slice.missedDaysInfo)
    assertTrue((day5Slice.missedDaysInfo?.pagesBehind ?: 0) > 0)

    val spreadPlan = KhatmaCalculator.applyCatchUpSpread(plan, "2026-12-05")
    val afterSpread = KhatmaCalculator.computeDailyWird(spreadPlan, "2026-12-05")
    assertNull(afterSpread.missedDaysInfo)
    assertEquals(plan.durationDays, spreadPlan.durationDays)

    val extendedPlan = KhatmaCalculator.applyCatchUpExtend(plan, "2026-12-05")
    assertTrue(extendedPlan.durationDays > plan.durationDays)
    val afterExtend = KhatmaCalculator.computeDailyWird(extendedPlan, "2026-12-05")
    assertNull(afterExtend.missedDaysInfo)
  }

  @Test
  fun streak_countsConsecutiveDaysUpToTodayOrYesterday() {
    val dates = setOf("2026-12-03", "2026-12-04", "2026-12-05")
    assertEquals(3, KhatmaCalculator.computeStreak(dates, "2026-12-05"))
    assertEquals(3, KhatmaCalculator.computeStreak(dates, "2026-12-06"))
    assertEquals(0, KhatmaCalculator.computeStreak(dates, "2026-12-07"))
  }

  @Test
  fun reminderScheduler_collectsExactPrayerPlusDelayTimestamps() {
    val record = DailyPrayerTimesRecord(
      dateKey = "2026-12-05",
      year = 2026,
      month = 12,
      day = 5,
      fajrEpochMs = 1_000_000L,
      sunriseEpochMs = 2_000_000L,
      dhuhrEpochMs = 3_000_000L,
      asrEpochMs = 4_000_000L,
      maghribEpochMs = 5_000_000L,
      ishaEpochMs = 6_000_000L,
    )
    val plan = KhatmaPlan(
      mushafKey = "text:madinah_1421",
      mushafId = "madinah_1421",
      mushafIsPdf = false,
      mushafLabel = "مصحف المدينة",
      totalPages = 604,
      durationDays = 30,
      startDateKey = "2026-12-05",
      reminderEnabled = true,
      reminderPrayer = PrayerType.MAGHRIB,
      reminderDelayMinutes = 15,
    )
    val triggers = KhatmaReminderScheduler.collectTriggerTimesForWindow(
      nowMs = 4_500_000L,
      windowMs = 48L * 60L * 60L * 1000L,
      plan = plan,
      records = listOf(record),
    )
    assertEquals(1, triggers.size)
    assertEquals(KhatmaReminderScheduler.requestCodeForSlot(0), triggers[0].first)
    assertEquals(5_000_000L + 15 * 60_000L, triggers[0].second)
  }

  @Test
  fun viewModel_autoCompletesDailyWirdAndCelebratesKhatmaCompletion() {
    var fixedDate = "2026-12-05"
    val vm = KhatmaViewModel(
      application = app,
      khatmaPreferences = khatmaPrefs,
      readerPreferences = readerPrefs,
      todayDateProvider = { fixedDate },
    )

    val surahs = listOf(
      SurahMeta(id = 1, nameArabic = "الفاتحة", revelationOrder = 5, versesCount = 7, bismillahPre = true, startPage = 1, endPage = 1, makki = true),
      SurahMeta(id = 2, nameArabic = "البقرة", revelationOrder = 87, versesCount = 286, bismillahPre = true, startPage = 2, endPage = 49, makki = false),
      SurahMeta(id = 114, nameArabic = "الناس", revelationOrder = 21, versesCount = 6, bismillahPre = true, startPage = 420, endPage = 420, makki = true),
    )
    vm.syncActiveMushaf(
      KhatmaActiveMushafInfo(
        mushafKey = "pdf:test_qiraat",
        mushafId = "test_qiraat",
        mushafIsPdf = true,
        mushafLabel = "مصحف اختبار",
        totalPages = 420,
        currentPage = 1,
        hasPageToAyahMapping = false,
        surahs = surahs,
      ),
    )

    vm.createOrUpdateKhatma(
      durationDays = 2,
      startDateKey = fixedDate,
      startFromCurrentPosition = false,
      reminderEnabled = false,
      reminderPrayer = PrayerType.FAJR,
      reminderDelayMinutes = 15,
    )

    pumpMainUntil { vm.uiState.value.activePlan != null }

    val initialSlice = vm.uiState.value.dailyWird!!
    assertEquals(1, initialSlice.startPage)
    assertEquals(210, initialSlice.endPage)
    assertFalse(initialSlice.isCompletedToday)

    vm.onReaderPageVisited(
      mushafKey = "pdf:test_qiraat",
      page = 210,
      isReaderVisible = true,
    )

    pumpMainUntil { vm.uiState.value.dailyWird?.isCompletedToday == true }
    assertEquals(210, vm.uiState.value.activePlan?.completedUpToPage)
    assertEquals(1, vm.uiState.value.activePlan?.streakDays)

    fixedDate = "2026-12-06"
    vm.onReaderPageVisited(
      mushafKey = "pdf:test_qiraat",
      page = 420,
      isReaderVisible = true,
    )

    pumpMainUntil { vm.uiState.value.completionSummary != null }
    val persisted = runBlocking(Dispatchers.IO) { khatmaPrefs.stateFlow.first() }
    assertEquals(1, persisted.completedKhatmasCount)
    assertNotNull(persisted.completionSummary)
    assertNull(persisted.activePlan)
  }
}
