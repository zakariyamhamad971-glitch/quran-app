package com.example.viewmodel

import android.app.Application
import androidx.compose.runtime.Immutable
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.adhkar.AdhkarReminderPreferences
import com.example.data.adhkar.AdhkarReminderScheduler
import com.example.data.adhkar.AdhkarRemindersState
import com.example.data.prayer.PrayerFormatters
import com.example.data.prayer.PrayerTimesRepository
import com.example.data.prayer.PrayerType
import com.example.data.prefs.ReaderPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Calendar
import java.util.TimeZone

@Immutable
data class AdhkarRemindersUiState(
  val isLoaded: Boolean = false,
  val reminders: AdhkarRemindersState = AdhkarRemindersState(),
  val hasLocation: Boolean = false,
  val locationName: String? = null,
  val morningPreviewTimeAr: String? = null,
  val eveningPreviewTimeAr: String? = null,
  val sleepPreviewTimeAr: String = "١٠:٠٠ م",
)

class AdhkarRemindersViewModel @JvmOverloads constructor(
  application: Application,
  private val reminderPrefs: AdhkarReminderPreferences = AdhkarReminderPreferences(application),
  private val readerPrefs: ReaderPreferences = ReaderPreferences(application),
  private val repository: PrayerTimesRepository = PrayerTimesRepository(),
  private val nowEpochProvider: () -> Long = { System.currentTimeMillis() },
) : AndroidViewModel(application) {

  val uiState: StateFlow<AdhkarRemindersUiState> = combine(
    reminderPrefs.stateFlow,
    readerPrefs.prayerStateFlow,
  ) { reminders, persistedPrayer ->
    val location = persistedPrayer.settings.location
    val nowMs = nowEpochProvider()
    var morningTime: String? = null
    var eveningTime: String? = null

    if (location != null) {
      val tz = TimeZone.getTimeZone(location.timeZoneId)
      val cal = Calendar.getInstance(tz).apply { timeInMillis = nowMs }
      val dateKey = PrayerFormatters.calendarDateKey(cal)
      val validCache = persistedPrayer.cachedSchedule?.takeIf {
        it.cacheKey == persistedPrayer.settings.cacheKey()
      }
      val todayRec = validCache?.daysByDateKey?.get(dateKey) ?: repository.computeDay(
        location = location,
        method = persistedPrayer.settings.calculationMethod,
        madhab = persistedPrayer.settings.asrMadhab,
        highLatitudeRule = persistedPrayer.settings.highLatitudeRule,
        adjustments = persistedPrayer.settings.adjustments,
        year = cal.get(Calendar.YEAR),
        month = cal.get(Calendar.MONTH) + 1,
        day = cal.get(Calendar.DAY_OF_MONTH),
      )
      morningTime = PrayerFormatters.formatTime12hArabic(
        todayRec.fajrEpochMs + reminders.morningDelayMinutes * 60_000L,
        location.timeZoneId,
      )
      eveningTime = PrayerFormatters.formatTime12hArabic(
        todayRec.asrEpochMs + reminders.eveningDelayMinutes * 60_000L,
        location.timeZoneId,
      )
    }

    val localTz = TimeZone.getDefault()
    val sleepCal = Calendar.getInstance(localTz).apply {
      timeInMillis = nowMs
      set(Calendar.HOUR_OF_DAY, reminders.sleepHour.coerceIn(0, 23))
      set(Calendar.MINUTE, reminders.sleepMinute.coerceIn(0, 59))
      set(Calendar.SECOND, 0)
      set(Calendar.MILLISECOND, 0)
    }
    val sleepTime = PrayerFormatters.formatTime12hArabic(sleepCal.timeInMillis, localTz.id)

    AdhkarRemindersUiState(
      isLoaded = true,
      reminders = reminders,
      hasLocation = location != null,
      locationName = location?.cityOnlyOrNull(),
      morningPreviewTimeAr = morningTime,
      eveningPreviewTimeAr = eveningTime,
      sleepPreviewTimeAr = sleepTime,
    )
  }.stateIn(
    scope = viewModelScope,
    started = SharingStarted.Eagerly,
    initialValue = AdhkarRemindersUiState(),
  )

  fun setAfterPrayerEnabled(enabled: Boolean) {
    updateAndSync { it.copy(afterPrayerEnabled = enabled) }
  }

  fun togglePrayerForAfterPrayer(prayerType: PrayerType) {
    if (prayerType == PrayerType.SUNRISE) return
    updateAndSync { current ->
      val currentMap = current.afterPrayerEnabledMap.toMutableMap()
      val prev = currentMap[prayerType] ?: true
      currentMap[prayerType] = !prev
      current.copy(afterPrayerEnabledMap = currentMap)
    }
  }

  fun setAfterPrayerDelayMinutes(minutes: Int) {
    updateAndSync { it.copy(afterPrayerDelayMinutes = minutes.coerceIn(1, 60)) }
  }

  fun setMorningEnabled(enabled: Boolean) {
    updateAndSync { it.copy(morningEnabled = enabled) }
  }

  fun setMorningDelayMinutes(minutes: Int) {
    updateAndSync { it.copy(morningDelayMinutes = minutes.coerceIn(0, 180)) }
  }

  fun setEveningEnabled(enabled: Boolean) {
    updateAndSync { it.copy(eveningEnabled = enabled) }
  }

  fun setEveningDelayMinutes(minutes: Int) {
    updateAndSync { it.copy(eveningDelayMinutes = minutes.coerceIn(0, 180)) }
  }

  fun setSleepEnabled(enabled: Boolean) {
    updateAndSync { it.copy(sleepEnabled = enabled) }
  }

  fun setSleepTime(hour: Int, minute: Int) {
    updateAndSync {
      it.copy(
        sleepHour = hour.coerceIn(0, 23),
        sleepMinute = minute.coerceIn(0, 59),
      )
    }
  }

  fun dismissPermissionPrompt() {
    viewModelScope.launch {
      withContext(Dispatchers.IO) {
        reminderPrefs.updateState { it.copy(permissionPromptDismissed = true) }
      }
    }
  }

  private val syncMutex = kotlinx.coroutines.sync.Mutex()

  private fun updateAndSync(transform: (AdhkarRemindersState) -> AdhkarRemindersState) {
    viewModelScope.launch {
      withContext(Dispatchers.IO) {
        syncMutex.lock()
        try {
          val next = reminderPrefs.updateState(transform)
          val persistedPrayer = readerPrefs.readPrayerPreferencesOnce()
          AdhkarReminderScheduler.sync(
            context = getApplication(),
            persistedPrayer = persistedPrayer,
            remindersState = next,
            repository = repository,
          )
        } finally {
          syncMutex.unlock()
        }
      }
    }
  }
}
