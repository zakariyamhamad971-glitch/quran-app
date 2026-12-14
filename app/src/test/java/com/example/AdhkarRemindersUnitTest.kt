package com.example

import android.app.AlarmManager
import android.app.Application
import android.app.NotificationManager
import android.content.Intent
import android.os.Looper
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.test.core.app.ApplicationProvider
import com.example.data.adhkar.AdhkarCatalog
import com.example.data.adhkar.AdhkarCategory
import com.example.data.adhkar.AdhkarNotificationHelper
import com.example.data.adhkar.AdhkarReminderCategoryResolver
import com.example.data.adhkar.AdhkarReminderPreferences
import com.example.data.adhkar.AdhkarReminderScheduler
import com.example.data.adhkar.AdhkarReminderType
import com.example.data.adhkar.AdhkarRemindersState
import com.example.data.prayer.DailyPrayerTimesRecord
import com.example.data.prayer.PrayerType
import com.example.data.prefs.ReaderPreferences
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
import java.util.Calendar
import java.util.TimeZone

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
  fun androidViewModelFactory_createsAdhkarRemindersViewModelWithRequiredDefaults() {
    val vm = ViewModelProvider(
      vmStore,
      ViewModelProvider.AndroidViewModelFactory.getInstance(app),
    )[AdhkarRemindersViewModel::class.java]
    assertNotNull(vm)
    pumpMainUntil { vm.uiState.value.isLoaded }
    val rem = vm.uiState.value.reminders
    assertTrue(rem.morningEnabled)
    assertEquals(30, rem.morningDelayMinutes)
    assertTrue(rem.eveningEnabled)
    assertEquals(20, rem.eveningDelayMinutes)
    assertTrue(rem.sleepEnabled)
    assertEquals(22, rem.sleepHour)
    assertEquals(0, rem.sleepMinute)
    assertFalse(rem.afterPrayerEnabled)
  }

  @Test
  fun categoryResolver_resolvesMorningEveningSleepC030AndAfterPrayerC027() {
    assertEquals("morning", AdhkarReminderCategoryResolver.resolveCategoryId(AdhkarReminderType.MORNING, null))
    assertEquals("evening", AdhkarReminderCategoryResolver.resolveCategoryId(AdhkarReminderType.EVENING, null))
    assertEquals("c030", AdhkarReminderCategoryResolver.resolveCategoryId(AdhkarReminderType.SLEEP, null))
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
        AdhkarCategory(
          id = "c030",
          groupId = "g2",
          order = 2,
          titleAr = "أذكار النوم",
          items = emptyList(),
        ),
      ),
    )
    assertEquals("c027", AdhkarReminderCategoryResolver.resolveCategoryId(AdhkarReminderType.AFTER_PRAYER, catalog))
    assertEquals("c030", AdhkarReminderCategoryResolver.resolveCategoryId(AdhkarReminderType.SLEEP, catalog))
  }

  @Test
  fun scheduler_computesFajrPlus30AsrPlus20AndSleep2200WithDefaults() {
    val riyadhTz = TimeZone.getTimeZone("Asia/Riyadh")
    val dayCal = Calendar.getInstance(riyadhTz).apply {
      set(2026, Calendar.DECEMBER, 5, 0, 0, 0)
      set(Calendar.MILLISECOND, 0)
    }
    val dayStartMs = dayCal.timeInMillis
    val fajrMs = dayStartMs + (5 * 60L * 60_000L) // 05:00
    val asrMs = dayStartMs + (15 * 60L * 60_000L) // 15:00
    val record = DailyPrayerTimesRecord(
      dateKey = "2026-12-05",
      year = 2026,
      month = 12,
      day = 5,
      fajrEpochMs = fajrMs,
      sunriseEpochMs = dayStartMs + (6 * 60L * 60_000L),
      dhuhrEpochMs = dayStartMs + (12 * 60L * 60_000L),
      asrEpochMs = asrMs,
      maghribEpochMs = dayStartMs + (17 * 60L * 60_000L),
      ishaEpochMs = dayStartMs + (19 * 60L * 60_000L),
    )

    val defaultState = AdhkarRemindersState() // Morning=30m, Evening=20m, Sleep=22:00
    val scheduled = AdhkarReminderScheduler.collectAlarmsForWindow(
      nowMs = dayStartMs + (4 * 60L * 60_000L), // 04:00
      windowMs = 23L * 60L * 60L * 1000L, // same day window up to 03:00 next day
      state = defaultState,
      records = listOf(record),
      localTimeZone = riyadhTz,
    )

    assertEquals(3, scheduled.size)
    assertEquals(AdhkarReminderType.MORNING, scheduled[0].reminderType)
    assertEquals("morning", scheduled[0].categoryId)
    assertEquals(fajrMs + 30 * 60_000L, scheduled[0].triggerEpochMs)

    assertEquals(AdhkarReminderType.EVENING, scheduled[1].reminderType)
    assertEquals("evening", scheduled[1].categoryId)
    assertEquals(asrMs + 20 * 60_000L, scheduled[1].triggerEpochMs)

    assertEquals(AdhkarReminderType.SLEEP, scheduled[2].reminderType)
    assertEquals("c030", scheduled[2].categoryId)
    assertEquals(dayStartMs + (22 * 60L * 60_000L), scheduled[2].triggerEpochMs)
  }

  @Test
  fun scheduler_plansSleepReminderAt2200InTwoDifferentTimezones() {
    val state = AdhkarRemindersState(
      morningEnabled = false,
      eveningEnabled = false,
      afterPrayerEnabled = false,
      sleepEnabled = true,
      sleepHour = 22,
      sleepMinute = 0,
    )

    // 1) Asia/Riyadh (UTC+3)
    val tzRiyadh = TimeZone.getTimeZone("Asia/Riyadh")
    val nowRiyadh = Calendar.getInstance(tzRiyadh).apply {
      set(2026, Calendar.DECEMBER, 5, 10, 0, 0)
      set(Calendar.MILLISECOND, 0)
    }.timeInMillis
    val riyadhAlarms = AdhkarReminderScheduler.collectAlarmsForWindow(
      nowMs = nowRiyadh,
      windowMs = 24L * 60L * 60L * 1000L,
      state = state,
      records = emptyList(),
      localTimeZone = tzRiyadh,
    )
    assertEquals(1, riyadhAlarms.size)
    val calRiyadh = Calendar.getInstance(tzRiyadh).apply { timeInMillis = riyadhAlarms[0].triggerEpochMs }
    assertEquals(22, calRiyadh.get(Calendar.HOUR_OF_DAY))
    assertEquals(0, calRiyadh.get(Calendar.MINUTE))

    // 2) America/New_York (UTC-5)
    val tzNewYork = TimeZone.getTimeZone("America/New_York")
    val nowNewYork = Calendar.getInstance(tzNewYork).apply {
      set(2026, Calendar.DECEMBER, 5, 10, 0, 0)
      set(Calendar.MILLISECOND, 0)
    }.timeInMillis
    val nyAlarms = AdhkarReminderScheduler.collectAlarmsForWindow(
      nowMs = nowNewYork,
      windowMs = 24L * 60L * 60L * 1000L,
      state = state,
      records = emptyList(),
      localTimeZone = tzNewYork,
    )
    assertEquals(1, nyAlarms.size)
    val calNy = Calendar.getInstance(tzNewYork).apply { timeInMillis = nyAlarms[0].triggerEpochMs }
    assertEquals(22, calNy.get(Calendar.HOUR_OF_DAY))
    assertEquals(0, calNy.get(Calendar.MINUTE))

    // Two distinct wall-clock timezones produce distinct UTC instants for 22:00 local time (8h apart in Dec).
    assertEquals(8L * 60L * 60L * 1000L, nyAlarms[0].triggerEpochMs - riyadhAlarms[0].triggerEpochMs)
  }

  @Test
  fun scheduler_reschedulesSleepReminderWhenDeviceTimezoneChanges() {
    val originalTz = TimeZone.getDefault()
    val alarmManager = app.getSystemService(AlarmManager::class.java)
    val shadowAm = Shadows.shadowOf(alarmManager)
    val sleepOnlyState = AdhkarRemindersState(
      morningEnabled = false,
      eveningEnabled = false,
      afterPrayerEnabled = false,
      sleepEnabled = true,
      sleepHour = 22,
      sleepMinute = 0,
    )
    val persistedPrayer = ReaderPreferences.PersistedPrayerPreferences()

    try {
      TimeZone.setDefault(TimeZone.getTimeZone("Asia/Riyadh"))
      AdhkarReminderScheduler.sync(app, persistedPrayer, sleepOnlyState)
      val firstSleepAlarm = shadowAm.scheduledAlarms.firstOrNull { scheduled ->
        val intent = Shadows.shadowOf(scheduled.operation).savedIntent
        intent.getStringExtra(AdhkarNotificationHelper.EXTRA_ADHKAR_REMINDER_KIND) == AdhkarReminderType.SLEEP.key
      }
      assertNotNull(firstSleepAlarm)
      val riyadhTriggerMs = firstSleepAlarm!!.triggerAtTime
      val riyadhCal = Calendar.getInstance(TimeZone.getTimeZone("Asia/Riyadh")).apply {
        timeInMillis = riyadhTriggerMs
      }
      assertEquals(22, riyadhCal.get(Calendar.HOUR_OF_DAY))
      assertEquals(0, riyadhCal.get(Calendar.MINUTE))

      // Simulate device traveling to Europe/London and rescheduling via boot/timezone sync
      TimeZone.setDefault(TimeZone.getTimeZone("Europe/London"))
      AdhkarReminderScheduler.sync(app, persistedPrayer, sleepOnlyState)
      val updatedSleepAlarm = shadowAm.scheduledAlarms.firstOrNull { scheduled ->
        val intent = Shadows.shadowOf(scheduled.operation).savedIntent
        intent.getStringExtra(AdhkarNotificationHelper.EXTRA_ADHKAR_REMINDER_KIND) == AdhkarReminderType.SLEEP.key
      }
      assertNotNull(updatedSleepAlarm)
      val londonTriggerMs = updatedSleepAlarm!!.triggerAtTime
      val londonCal = Calendar.getInstance(TimeZone.getTimeZone("Europe/London")).apply {
        timeInMillis = londonTriggerMs
      }
      assertEquals(22, londonCal.get(Calendar.HOUR_OF_DAY))
      assertEquals(0, londonCal.get(Calendar.MINUTE))
      assertTrue(londonTriggerMs != riyadhTriggerMs)
    } finally {
      TimeZone.setDefault(originalTz)
      AdhkarReminderScheduler.cancelAll(app)
    }
  }

  @Test
  fun scheduler_skipsPastTimesAndRejectsStaleReminders() {
    val tz = TimeZone.getTimeZone("Asia/Riyadh")
    val day0Cal = Calendar.getInstance(tz).apply {
      set(2026, Calendar.DECEMBER, 5, 0, 0, 0)
      set(Calendar.MILLISECOND, 0)
    }
    val day0Start = day0Cal.timeInMillis
    val day1Start = day0Start + 24L * 60L * 60_000L

    val day0Rec = DailyPrayerTimesRecord(
      dateKey = "2026-12-05",
      year = 2026,
      month = 12,
      day = 5,
      fajrEpochMs = day0Start + 5L * 3_600_000L,
      sunriseEpochMs = day0Start + 6L * 3_600_000L,
      dhuhrEpochMs = day0Start + 12L * 3_600_000L,
      asrEpochMs = day0Start + 15L * 3_600_000L,
      maghribEpochMs = day0Start + 17L * 3_600_000L,
      ishaEpochMs = day0Start + 19L * 3_600_000L,
    )
    val day1Rec = DailyPrayerTimesRecord(
      dateKey = "2026-12-06",
      year = 2026,
      month = 12,
      day = 6,
      fajrEpochMs = day1Start + 5L * 3_600_000L,
      sunriseEpochMs = day1Start + 6L * 3_600_000L,
      dhuhrEpochMs = day1Start + 12L * 3_600_000L,
      asrEpochMs = day1Start + 15L * 3_600_000L,
      maghribEpochMs = day1Start + 17L * 3_600_000L,
      ishaEpochMs = day1Start + 19L * 3_600_000L,
    )

    // Boot / sync at 12:00 noon on day 0 -> day 0 Morning (05:30) already passed!
    val noonMs = day0Start + 12L * 3_600_000L
    val alarms = AdhkarReminderScheduler.collectAlarmsForWindow(
      nowMs = noonMs,
      windowMs = 48L * 60L * 60_000L,
      state = AdhkarRemindersState(),
      records = listOf(day0Rec, day1Rec),
      localTimeZone = tz,
    )

    // No alarm is scheduled in the past
    assertTrue(alarms.all { it.triggerEpochMs > noonMs })
    // Next Morning reminder must be day 1 at Fajr + 30m, never day 0
    val nextMorning = alarms.first { it.reminderType == AdhkarReminderType.MORNING }
    assertEquals("2026-12-06", nextMorning.dateKey)
    assertEquals(day1Rec.fajrEpochMs + 30 * 60_000L, nextMorning.triggerEpochMs)

    // Stale trigger check: firing 2 hours after scheduled time -> stale (rejected)
    assertTrue(
      AdhkarReminderScheduler.isStaleTrigger(
        scheduledTriggerMs = day0Rec.fajrEpochMs + 30 * 60_000L,
        nowMs = noonMs,
      ),
    )
    // Within small tolerance (1 minute) -> allowed to fire
    assertFalse(
      AdhkarReminderScheduler.isStaleTrigger(
        scheduledTriggerMs = noonMs - 60_000L,
        nowMs = noonMs,
      ),
    )
  }

  @Test
  fun notificationHelper_usesDedicatedAdhkarChannelAndOpensC030ForSleep() {
    Shadows.shadowOf(app).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
    AdhkarNotificationHelper.ensureChannel(app)
    val nm = app.getSystemService(NotificationManager::class.java)
    val adhkarChannel = nm.getNotificationChannel(AdhkarNotificationHelper.CHANNEL_ADHKAR_REMINDERS)
    assertNotNull(adhkarChannel)

    AdhkarNotificationHelper.showAdhkarReminderNotification(
      context = app,
      reminderType = AdhkarReminderType.SLEEP,
      categoryId = AdhkarReminderType.SLEEP_CATEGORY_ID,
      prayerType = null,
    )
    val shadowNm = Shadows.shadowOf(nm)
    val posted = shadowNm.getNotification(AdhkarNotificationHelper.NOTIFICATION_ID_ADHKAR_SLEEP)
    assertNotNull(posted)
    assertEquals(AdhkarNotificationHelper.CHANNEL_ADHKAR_REMINDERS, posted.channelId)
    val contentIntent: Intent = Shadows.shadowOf(posted.contentIntent).savedIntent
    assertEquals(MainActivity.DEST_ADHKAR_CATEGORY, contentIntent.getStringExtra(MainActivity.EXTRA_APP_DESTINATION))
    assertEquals("c030", contentIntent.getStringExtra(MainActivity.EXTRA_ADHKAR_CATEGORY_ID))
  }

  @Test
  fun viewModel_persistsSwitchesSleepTimeAndPrayerToggles() {
    val vm = ViewModelProvider(
      vmStore,
      ViewModelProvider.AndroidViewModelFactory.getInstance(app),
    )[AdhkarRemindersViewModel::class.java]
    pumpMainUntil { vm.uiState.value.isLoaded }

    vm.setMorningDelayMinutes(45)
    vm.setAfterPrayerEnabled(true)
    vm.togglePrayerForAfterPrayer(PrayerType.FAJR)
    vm.setAfterPrayerDelayMinutes(15)
    vm.setSleepTime(22, 30)

    pumpMainUntil {
      val r = vm.uiState.value.reminders
      r.morningEnabled &&
        r.morningDelayMinutes == 45 &&
        r.afterPrayerEnabled &&
        !r.isPrayerEnabled(PrayerType.FAJR) &&
        r.afterPrayerDelayMinutes == 15 &&
        r.sleepEnabled &&
        r.sleepHour == 22 &&
        r.sleepMinute == 30
    }

    val persisted = runBlocking(Dispatchers.IO) { prefs.stateFlow.first() }
    assertTrue(persisted.morningEnabled)
    assertEquals(45, persisted.morningDelayMinutes)
    assertTrue(persisted.afterPrayerEnabled)
    assertFalse(persisted.isPrayerEnabled(PrayerType.FAJR))
    assertTrue(persisted.isPrayerEnabled(PrayerType.DHUHR))
    assertTrue(persisted.sleepEnabled)
    assertEquals(22, persisted.sleepHour)
    assertEquals(30, persisted.sleepMinute)
  }
}
