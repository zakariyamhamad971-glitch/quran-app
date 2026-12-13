package com.example.data.tasbih

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONObject

private val Context.tasbihDataStore: DataStore<Preferences> by preferencesDataStore(
  name = "qabasat_tasbih_prefs",
  corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
)

class TasbihPreferences(private val context: Context) {

  private object Keys {
    val SELECTED_PRESET_INDEX = intPreferencesKey("tasbih_selected_preset_index")
    val CUSTOM_PHRASE = stringPreferencesKey("tasbih_custom_phrase")
    val COUNT = intPreferencesKey("tasbih_count")
    val TARGET = intPreferencesKey("tasbih_target")
    val HAPTIC_ENABLED = booleanPreferencesKey("tasbih_haptic_enabled")
    val SOUND_ENABLED = booleanPreferencesKey("tasbih_sound_enabled")
    val KEEP_SCREEN_ON = booleanPreferencesKey("tasbih_keep_screen_on")
    val DAILY_COUNTS_JSON = stringPreferencesKey("tasbih_daily_counts_json")
  }

  val stateFlow: Flow<TasbihPersistedState> = context.tasbihDataStore.data.map { prefs ->
    val rawPresetIdx = prefs[Keys.SELECTED_PRESET_INDEX] ?: 0
    val safePresetIdx = if (rawPresetIdx == TasbihPersistedState.CUSTOM_PRESET_INDEX) {
      TasbihPersistedState.CUSTOM_PRESET_INDEX
    } else {
      rawPresetIdx.coerceIn(0, TasbihCatalog.presets.lastIndex)
    }
    TasbihPersistedState(
      selectedPresetIndex = safePresetIdx,
      customPhrase = prefs[Keys.CUSTOM_PHRASE].orEmpty(),
      count = (prefs[Keys.COUNT] ?: 0).coerceAtLeast(0),
      target = (prefs[Keys.TARGET] ?: 33).coerceIn(TasbihCatalog.MIN_TARGET, TasbihCatalog.MAX_TARGET),
      hapticEnabled = prefs[Keys.HAPTIC_ENABLED] ?: true,
      soundEnabled = prefs[Keys.SOUND_ENABLED] ?: false,
      keepScreenOn = prefs[Keys.KEEP_SCREEN_ON] ?: false,
      dailyCountsByDateKey = decodeDailyCounts(prefs[Keys.DAILY_COUNTS_JSON]),
    )
  }

  suspend fun saveState(state: TasbihPersistedState) {
    val trimmedHistory = trimHistory(state.dailyCountsByDateKey)
    context.tasbihDataStore.edit { prefs ->
      prefs[Keys.SELECTED_PRESET_INDEX] = state.selectedPresetIndex
      prefs[Keys.CUSTOM_PHRASE] = state.customPhrase
      prefs[Keys.COUNT] = state.count.coerceAtLeast(0)
      prefs[Keys.TARGET] = state.target.coerceIn(TasbihCatalog.MIN_TARGET, TasbihCatalog.MAX_TARGET)
      prefs[Keys.HAPTIC_ENABLED] = state.hapticEnabled
      prefs[Keys.SOUND_ENABLED] = state.soundEnabled
      prefs[Keys.KEEP_SCREEN_ON] = state.keepScreenOn
      prefs[Keys.DAILY_COUNTS_JSON] = encodeDailyCounts(trimmedHistory)
    }
  }

  suspend fun resetForTest() {
    context.tasbihDataStore.edit { it.clear() }
  }

  companion object {
    private const val MAX_RETAINED_DAYS = 45

    internal fun trimHistory(map: Map<String, Int>): Map<String, Int> {
      val cleaned = map.entries
        .filter { it.key.isNotBlank() && it.value > 0 }
        .sortedBy { it.key }
      val kept = if (cleaned.size > MAX_RETAINED_DAYS) {
        cleaned.takeLast(MAX_RETAINED_DAYS)
      } else {
        cleaned
      }
      return linkedMapOf<String, Int>().apply {
        for (entry in kept) {
          put(entry.key, entry.value)
        }
      }
    }

    internal fun encodeDailyCounts(map: Map<String, Int>): String {
      val obj = JSONObject()
      for ((dateKey, value) in map) {
        if (dateKey.isNotBlank() && value > 0) {
          obj.put(dateKey, value)
        }
      }
      return obj.toString()
    }

    internal fun decodeDailyCounts(raw: String?): Map<String, Int> {
      if (raw.isNullOrBlank()) return emptyMap()
      return runCatching {
        val obj = JSONObject(raw)
        val out = LinkedHashMap<String, Int>()
        val keys = obj.keys()
        while (keys.hasNext()) {
          val k = keys.next()
          val v = obj.optInt(k, 0)
          if (k.isNotBlank() && v > 0) {
            out[k] = v
          }
        }
        out
      }.getOrDefault(emptyMap())
    }
  }
}
