package com.example.data.adhkar

import android.content.Context
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.adhkarRemindersDataStore by preferencesDataStore(
  name = "qabasat_adhkar_reminders_prefs",
  corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
)

class AdhkarReminderPreferences(private val context: Context) {

  private object Keys {
    val AFTER_PRAYER_ENABLED = booleanPreferencesKey("adhkar_rem_after_prayer_enabled")
    val AFTER_PRAYER_KEYS = stringSetPreferencesKey("adhkar_rem_after_prayer_keys")
    val AFTER_PRAYER_DELAY = intPreferencesKey("adhkar_rem_after_prayer_delay")
    val MORNING_ENABLED = booleanPreferencesKey("adhkar_rem_morning_enabled")
    val MORNING_DELAY = intPreferencesKey("adhkar_rem_morning_delay")
    val EVENING_ENABLED = booleanPreferencesKey("adhkar_rem_evening_enabled")
    val EVENING_DELAY = intPreferencesKey("adhkar_rem_evening_delay")
    val SLEEP_ENABLED = booleanPreferencesKey("adhkar_rem_sleep_enabled")
    val SLEEP_HOUR = intPreferencesKey("adhkar_rem_sleep_hour")
    val SLEEP_MINUTE = intPreferencesKey("adhkar_rem_sleep_minute")
    val PERMISSION_PROMPT_DISMISSED = booleanPreferencesKey("adhkar_rem_perm_prompt_dismissed")
  }

  private inline fun <reified T> Preferences.safeGet(key: Preferences.Key<T>): T? =
    runCatching { this[key] }.getOrNull()

  val stateFlow: Flow<AdhkarRemindersState> = context.adhkarRemindersDataStore.data
    .catch { emit(emptyPreferences()) }
    .map { prefs -> decodeFromPreferences(prefs) }

  suspend fun readOnce(): AdhkarRemindersState = stateFlow.first()

  suspend fun saveState(state: AdhkarRemindersState) {
    val sanitized = sanitize(state)
    context.adhkarRemindersDataStore.edit { prefs ->
      writeToPreferences(prefs, sanitized)
    }
  }

  suspend fun updateState(transform: (AdhkarRemindersState) -> AdhkarRemindersState): AdhkarRemindersState {
    var updated = AdhkarRemindersState()
    context.adhkarRemindersDataStore.edit { prefs ->
      val current = decodeFromPreferences(prefs)
      updated = sanitize(transform(current))
      writeToPreferences(prefs, updated)
    }
    return updated
  }

  suspend fun resetForTest() {
    context.adhkarRemindersDataStore.edit { it.clear() }
  }

  private fun sanitize(state: AdhkarRemindersState): AdhkarRemindersState =
    state.copy(
      afterPrayerDelayMinutes = state.afterPrayerDelayMinutes.coerceIn(1, 60),
      morningDelayMinutes = state.morningDelayMinutes.coerceIn(0, 180),
      eveningDelayMinutes = state.eveningDelayMinutes.coerceIn(0, 180),
      sleepHour = state.sleepHour.coerceIn(0, 23),
      sleepMinute = state.sleepMinute.coerceIn(0, 59),
    )

  private fun decodeFromPreferences(prefs: Preferences): AdhkarRemindersState {
    val enabledSet = prefs.safeGet(Keys.AFTER_PRAYER_KEYS)
    val map = if (enabledSet == null) {
      AdhkarRemindersState.defaultAfterPrayerMap()
    } else {
      AdhkarRemindersState.FARD_PRAYERS.associateWith { enabledSet.contains(it.key) }
    }
    return AdhkarRemindersState(
      afterPrayerEnabled = prefs.safeGet(Keys.AFTER_PRAYER_ENABLED) ?: false,
      afterPrayerEnabledMap = map,
      afterPrayerDelayMinutes = (prefs.safeGet(Keys.AFTER_PRAYER_DELAY) ?: 10).coerceIn(1, 60),
      morningEnabled = prefs.safeGet(Keys.MORNING_ENABLED) ?: true,
      morningDelayMinutes = (prefs.safeGet(Keys.MORNING_DELAY) ?: 30).coerceIn(0, 180),
      eveningEnabled = prefs.safeGet(Keys.EVENING_ENABLED) ?: true,
      eveningDelayMinutes = (prefs.safeGet(Keys.EVENING_DELAY) ?: 20).coerceIn(0, 180),
      sleepEnabled = prefs.safeGet(Keys.SLEEP_ENABLED) ?: true,
      sleepHour = (prefs.safeGet(Keys.SLEEP_HOUR) ?: 22).coerceIn(0, 23),
      sleepMinute = (prefs.safeGet(Keys.SLEEP_MINUTE) ?: 0).coerceIn(0, 59),
      permissionPromptDismissed = prefs.safeGet(Keys.PERMISSION_PROMPT_DISMISSED) ?: false,
    )
  }

  private fun writeToPreferences(
    prefs: MutablePreferences,
    sanitized: AdhkarRemindersState,
  ) {
    val enabledKeys = AdhkarRemindersState.FARD_PRAYERS
      .filter { sanitized.isPrayerEnabled(it) }
      .mapTo(HashSet()) { it.key }
    prefs[Keys.AFTER_PRAYER_ENABLED] = sanitized.afterPrayerEnabled
    prefs[Keys.AFTER_PRAYER_KEYS] = enabledKeys
    prefs[Keys.AFTER_PRAYER_DELAY] = sanitized.afterPrayerDelayMinutes
    prefs[Keys.MORNING_ENABLED] = sanitized.morningEnabled
    prefs[Keys.MORNING_DELAY] = sanitized.morningDelayMinutes
    prefs[Keys.EVENING_ENABLED] = sanitized.eveningEnabled
    prefs[Keys.EVENING_DELAY] = sanitized.eveningDelayMinutes
    prefs[Keys.SLEEP_ENABLED] = sanitized.sleepEnabled
    prefs[Keys.SLEEP_HOUR] = sanitized.sleepHour
    prefs[Keys.SLEEP_MINUTE] = sanitized.sleepMinute
    prefs[Keys.PERMISSION_PROMPT_DISMISSED] = sanitized.permissionPromptDismissed
  }
}
