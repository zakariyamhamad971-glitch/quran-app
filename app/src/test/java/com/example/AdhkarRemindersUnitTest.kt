package com.example

import android.app.Application
import android.os.Looper
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.test.core.app.ApplicationProvider
import com.example.data.adhkar.AdhkarCatalog
import com.example.data.adhkar.AdhkarCategory
import com.example.data.adhkar.AdhkarReminderCategoryResolver
import com.example.data.adhkar.AdhkarReminderPreferences
import com.example.data.adhkar.AdhkarReminderScheduler
import com.example.data.adhkar.AdhkarReminderType
import com.example.data.adhkar.AdhkarRemindersState
import com.example.data.prayer.DailyPrayerTimesRecord
import com.example.data.prayer.PrayerType
import com.example.viewmodel.AdhkarRemindersViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AdhkarRemindersUnitTest {

  private lateinit var app: Application
  private lateinit var prefs: AdhkarReminderPreferences
  private lateinit var vmStore: ViewModelStore

  @Before
  fun setUp() {
    app = ApplicationProvider.getApplicationContext()
    prefs = AdhkarReminderPreferences(app)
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
  fun androidViewModelFactory_createsAdhkarRemindersViewModelCleanly() {
    val vm = ViewModelProvider(
      vmStore,
      ViewModelProvider.AndroidViewModelFactory.getInstance(app),
    )[AdhkarRemindersViewModel::class.java]
    assertNotNull(vm)
    pumpMainUntil { vm.uiState.value.isLoaded }
    assertFalse(vm.uiState.value.reminders.morningEnabled)
    assertFalse(vm.uiState.value.reminders.eveningEnabled)
    assertFalse(vm.uiState.value.reminders.afterPrayerEnabled)
  }

  @Test
  fun categoryResolver_resolvesMorningEveningAndAfterPrayerC027() {
    assertEquals("morning", AdhkarReminderCategoryResolver.resolveCategoryId(AdhkarReminderType.MORNING, null))
    assertEquals("evening", AdhkarReminderCategoryResolver.resolveCategoryId(AdhkarReminderType.EVENING, null))
    assertEquals("c027", AdhkarReminderCategoryResolver.resolveCategoryId(AdhkarReminderType.AFTER_PRAYER, null))

    val catalog = AdhkarCatalog(
      version = 3,
      source = "TEST",
      sourceUrl = "https://example.invalid",
      license = "MIT",
      groups = emptyList(),
      categories = listOf(
        AdhkarCategory(
          id = "c027",
          groupId = "g1",
          order = 1,
          titleAr = "الأذكار بعد السلام من الصلاة",
          items = emptyList(),
        ),
      ),
    )
    assertEquals("c027", AdhkarReminderCategoryResolver.resolveCategoryId(AdhkarReminderType.AFTER_PRAYER, catalog))
  }

  @Test
  fun scheduler_plansMorningEveningAndSelectedAfterPrayerAlarmsCorrectly() {
    val record = DailyPrayerTimesRecord(
      dateKey = "2026-12-05",
      year = 2026,
      month = 12,
      day = 5,
      fajrEpochMs = 10_000_000L,
      sunriseEpochMs = 11_000_000L,
      dhuhrEpochMs = 20_000_000L,
      asrEpochMs = 30_000_000L,
      maghribEpochMs = 40_000_000L,
      ishaEpochMs = 50_000_000L,
    )
    val state = AdhkarRemindersState(
      afterPrayerEnabled = true,
      afterPrayerEnabledMap = mapOf(
        PrayerType.FAJR to false,
        PrayerType.DHUHR to true,
        PrayerType.ASR to false,
        PrayerType.MAGHRIB to true,
        PrayerType.ISHA to false,
      ),
      afterPrayerDelayMinutes = 10,
      morningEnabled = true,
      morningDelayMinutes = 25,
      eveningEnabled = true,
      eveningDelayMinutes = 15,
    )

    val scheduled = AdhkarReminderScheduler.collectAlarmsForWindow(
      nowMs = 9_000_000L,
      windowMs = 48L * 60L * 60L * 1000L,
      state = state,
      records = listOf(record),
    )

    assertEquals(4, scheduled.size)
    // 1. Morning: Fajr + 25m
    assertEquals(AdhkarReminderType.MORNING, scheduled[0].reminderType)
    assertEquals("morning", scheduled[0].categoryId)
    assertEquals(10_000_000L + 25 * 60_000L, scheduled[0].triggerEpochMs)

    // 2. After Dhuhr: Dhuhr + 10m
    assertEquals(AdhkarReminderType.AFTER_PRAYER, scheduled[1].reminderType)
    assertEquals(PrayerType.DHUHR, scheduled[1].prayerType)
    assertEquals("c027", scheduled[1].categoryId)
    assertEquals(20_000_000L + 10 * 60_000L, scheduled[1].triggerEpochMs)

    // 3. Evening: Asr + 15m
    assertEquals(AdhkarReminderType.EVENING, scheduled[2].reminderType)
    assertEquals("evening", scheduled[2].categoryId)
    assertEquals(30_000_000L + 15 * 60_000L, scheduled[2].triggerEpochMs)

    // 4. After Maghrib: Maghrib + 10m
    assertEquals(AdhkarReminderType.AFTER_PRAYER, scheduled[3].reminderType)
    assertEquals(PrayerType.MAGHRIB, scheduled[3].prayerType)
    assertEquals(40_000_000L + 10 * 60_000L, scheduled[3].triggerEpochMs)
  }

  @Test
  fun viewModel_persistsSwitchesAndPrayerToggles() {
    val vm = ViewModelProvider(
      vmStore,
      ViewModelProvider.AndroidViewModelFactory.getInstance(app),
    )[AdhkarRemindersViewModel::class.java]
    pumpMainUntil { vm.uiState.value.isLoaded }

    vm.setMorningEnabled(true)
    vm.setMorningDelayMinutes(30)
    vm.setAfterPrayerEnabled(true)
    vm.togglePrayerForAfterPrayer(PrayerType.FAJR)
    vm.setAfterPrayerDelayMinutes(15)

    pumpMainUntil {
      val r = vm.uiState.value.reminders
      r.morningEnabled &&
        r.morningDelayMinutes == 30 &&
        r.afterPrayerEnabled &&
        !r.isPrayerEnabled(PrayerType.FAJR) &&
        r.afterPrayerDelayMinutes == 15
    }

    val persisted = runBlocking(Dispatchers.IO) { prefs.stateFlow.first() }
    assertTrue(persisted.morningEnabled)
    assertEquals(30, persisted.morningDelayMinutes)
    assertTrue(persisted.afterPrayerEnabled)
    assertFalse(persisted.isPrayerEnabled(PrayerType.FAJR))
    assertTrue(persisted.isPrayerEnabled(PrayerType.DHUHR))
  }
}
