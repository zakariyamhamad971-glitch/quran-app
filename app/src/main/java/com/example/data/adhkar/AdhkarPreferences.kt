package com.example.data.adhkar

import android.content.Context
import androidx.compose.runtime.Immutable
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val Context.adhkarDataStore by preferencesDataStore(
  name = "qabasat_adhkar_prefs",
  corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
)

@Immutable
data class PersistedAdhkarState(
  val settings: AdhkarSettingsState = AdhkarSettingsState(),
  val lastOpenedCategoryId: String? = null,
  val favoriteCategoryIds: Set<String> = emptySet(),
  val favoriteItemIds: Set<String> = emptySet(),
  val customTargetsByItemId: Map<String, Int> = emptyMap(),
  val progressDateKey: String = "",
  val completedTapsByItemId: Map<String, Int> = emptyMap(),
)

class AdhkarPreferences(
  private val context: Context,
  private val todayDateProvider: () -> String = { currentLocalDateKey() },
) {
  companion object {
    fun currentLocalDateKey(nowMs: Long = System.currentTimeMillis()): String {
      return SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(nowMs))
    }
  }

  private object Keys {
    val FONT_SIZE_SP = floatPreferencesKey("adhkar_font_size_sp")
    val HAPTIC_ON_TAP = booleanPreferencesKey("adhkar_haptic_on_tap")
    val AUTO_ADVANCE = booleanPreferencesKey("adhkar_auto_advance")
    val DAILY_RESET = booleanPreferencesKey("adhkar_daily_reset")
    val KEEP_SCREEN_ON = booleanPreferencesKey("adhkar_keep_screen_on")
    val DISPLAY_LANGUAGE = stringPreferencesKey("adhkar_display_language")
    val LIST_VIEW_MODE = booleanPreferencesKey("adhkar_list_view_mode")
    val LAST_OPENED_CATEGORY_ID = stringPreferencesKey("adhkar_last_opened_category_id")
    val FAVORITE_CATEGORY_IDS = stringSetPreferencesKey("adhkar_favorite_category_ids")
    val FAVORITE_ITEM_IDS = stringSetPreferencesKey("adhkar_favorite_item_ids")
    val CUSTOM_TARGETS_JSON = stringPreferencesKey("adhkar_custom_targets_json")
    val PROGRESS_DATE_KEY = stringPreferencesKey("adhkar_progress_date_key")
    val COMPLETED_TAPS_JSON = stringPreferencesKey("adhkar_completed_taps_json")
  }

  private inline fun <reified T> Preferences.safeGet(key: Preferences.Key<T>): T? =
    runCatching { this[key] }.getOrNull()

  val stateFlow: Flow<PersistedAdhkarState> = context.adhkarDataStore.data
    .catch { emit(emptyPreferences()) }
    .map { prefs ->
      val dailyReset = prefs.safeGet(Keys.DAILY_RESET) ?: true
      val savedDate = prefs.safeGet(Keys.PROGRESS_DATE_KEY).orEmpty()
      val today = todayDateProvider()
      val rawCompleted = decodeIntMap(prefs.safeGet(Keys.COMPLETED_TAPS_JSON))
      val effectiveCompleted = if (dailyReset && savedDate.isNotBlank() && savedDate != today) {
        emptyMap()
      } else {
        rawCompleted
      }

      val lang = prefs.safeGet(Keys.DISPLAY_LANGUAGE)?.let { name ->
        runCatching { AdhkarDisplayLanguage.valueOf(name) }.getOrNull()
      } ?: AdhkarDisplayLanguage.ARABIC_ONLY

      PersistedAdhkarState(
        settings = AdhkarSettingsState(
          fontSizeSp = (prefs.safeGet(Keys.FONT_SIZE_SP) ?: 22f).coerceIn(16f, 36f),
          hapticOnTap = prefs.safeGet(Keys.HAPTIC_ON_TAP) ?: true,
          autoAdvanceOnComplete = prefs.safeGet(Keys.AUTO_ADVANCE) ?: true,
          dailyResetEnabled = dailyReset,
          keepScreenOn = prefs.safeGet(Keys.KEEP_SCREEN_ON) ?: true,
          displayLanguage = lang,
          isListViewMode = prefs.safeGet(Keys.LIST_VIEW_MODE) ?: false,
        ),
        lastOpenedCategoryId = prefs.safeGet(Keys.LAST_OPENED_CATEGORY_ID)?.takeIf { it.isNotBlank() },
        favoriteCategoryIds = prefs.safeGet(Keys.FAVORITE_CATEGORY_IDS) ?: emptySet(),
        favoriteItemIds = prefs.safeGet(Keys.FAVORITE_ITEM_IDS) ?: emptySet(),
        customTargetsByItemId = decodeIntMap(prefs.safeGet(Keys.CUSTOM_TARGETS_JSON)),
        progressDateKey = if (dailyReset && savedDate != today) today else savedDate.ifBlank { today },
        completedTapsByItemId = effectiveCompleted,
      )
    }

  suspend fun ensureDailyResetIfNeeded() {
    val today = todayDateProvider()
    context.adhkarDataStore.edit { prefs ->
      val dailyReset = prefs.safeGet(Keys.DAILY_RESET) ?: true
      val savedDate = prefs.safeGet(Keys.PROGRESS_DATE_KEY).orEmpty()
      if (dailyReset && savedDate != today) {
        if (savedDate.isNotBlank()) {
          prefs.remove(Keys.COMPLETED_TAPS_JSON)
        }
        prefs[Keys.PROGRESS_DATE_KEY] = today
      } else if (savedDate.isBlank()) {
        prefs[Keys.PROGRESS_DATE_KEY] = today
      }
    }
  }

  suspend fun setLastOpenedCategory(categoryId: String) {
    context.adhkarDataStore.edit { prefs ->
      prefs[Keys.LAST_OPENED_CATEGORY_ID] = categoryId
    }
  }

  suspend fun incrementItemProgress(itemId: String, effectiveTarget: Int) {
    val today = todayDateProvider()
    context.adhkarDataStore.edit { prefs ->
      val dailyReset = prefs.safeGet(Keys.DAILY_RESET) ?: true
      val savedDate = prefs.safeGet(Keys.PROGRESS_DATE_KEY).orEmpty()
      val map = if (dailyReset && savedDate.isNotBlank() && savedDate != today) {
        mutableMapOf()
      } else {
        decodeIntMap(prefs.safeGet(Keys.COMPLETED_TAPS_JSON)).toMutableMap()
      }
      val cur = (map[itemId] ?: 0).coerceAtLeast(0)
      if (cur < effectiveTarget) {
        map[itemId] = cur + 1
      }
      prefs[Keys.PROGRESS_DATE_KEY] = today
      prefs[Keys.COMPLETED_TAPS_JSON] = encodeIntMap(map)
    }
  }

  suspend fun resetItemProgress(itemId: String) {
    val today = todayDateProvider()
    context.adhkarDataStore.edit { prefs ->
      val dailyReset = prefs.safeGet(Keys.DAILY_RESET) ?: true
      val savedDate = prefs.safeGet(Keys.PROGRESS_DATE_KEY).orEmpty()
      val map = if (dailyReset && savedDate.isNotBlank() && savedDate != today) {
        mutableMapOf()
      } else {
        decodeIntMap(prefs.safeGet(Keys.COMPLETED_TAPS_JSON)).toMutableMap()
      }
      map.remove(itemId)
      prefs[Keys.PROGRESS_DATE_KEY] = today
      prefs[Keys.COMPLETED_TAPS_JSON] = encodeIntMap(map)
    }
  }

  suspend fun resetCategoryProgress(itemIds: Collection<String>) {
    val today = todayDateProvider()
    context.adhkarDataStore.edit { prefs ->
      val map = decodeIntMap(prefs.safeGet(Keys.COMPLETED_TAPS_JSON)).toMutableMap()
      itemIds.forEach { map.remove(it) }
      prefs[Keys.PROGRESS_DATE_KEY] = today
      prefs[Keys.COMPLETED_TAPS_JSON] = encodeIntMap(map)
    }
  }

  suspend fun setCustomTargetCount(itemId: String, target: Int?) {
    context.adhkarDataStore.edit { prefs ->
      val map = decodeIntMap(prefs.safeGet(Keys.CUSTOM_TARGETS_JSON)).toMutableMap()
      if (target == null) {
        map.remove(itemId)
      } else {
        map[itemId] = target.coerceIn(1, 9999)
      }
      prefs[Keys.CUSTOM_TARGETS_JSON] = encodeIntMap(map)
    }
  }

  suspend fun toggleFavoriteCategory(categoryId: String) {
    context.adhkarDataStore.edit { prefs ->
      val cur = prefs.safeGet(Keys.FAVORITE_CATEGORY_IDS)?.toMutableSet() ?: mutableSetOf()
      if (!cur.add(categoryId)) cur.remove(categoryId)
      prefs[Keys.FAVORITE_CATEGORY_IDS] = cur
    }
  }

  suspend fun toggleFavoriteItem(itemId: String) {
    context.adhkarDataStore.edit { prefs ->
      val cur = prefs.safeGet(Keys.FAVORITE_ITEM_IDS)?.toMutableSet() ?: mutableSetOf()
      if (!cur.add(itemId)) cur.remove(itemId)
      prefs[Keys.FAVORITE_ITEM_IDS] = cur
    }
  }

  suspend fun setFontSizeSp(sizeSp: Float) {
    context.adhkarDataStore.edit { it[Keys.FONT_SIZE_SP] = sizeSp.coerceIn(16f, 36f) }
  }

  suspend fun setHapticOnTap(enabled: Boolean) {
    context.adhkarDataStore.edit { it[Keys.HAPTIC_ON_TAP] = enabled }
  }

  suspend fun setAutoAdvanceOnComplete(enabled: Boolean) {
    context.adhkarDataStore.edit { it[Keys.AUTO_ADVANCE] = enabled }
  }

  suspend fun setDailyResetEnabled(enabled: Boolean) {
    val today = todayDateProvider()
    context.adhkarDataStore.edit { prefs ->
      prefs[Keys.DAILY_RESET] = enabled
      prefs[Keys.PROGRESS_DATE_KEY] = today
    }
  }

  suspend fun setKeepScreenOn(enabled: Boolean) {
    context.adhkarDataStore.edit { it[Keys.KEEP_SCREEN_ON] = enabled }
  }

  suspend fun setDisplayLanguage(language: AdhkarDisplayLanguage) {
    context.adhkarDataStore.edit { it[Keys.DISPLAY_LANGUAGE] = language.name }
  }

  suspend fun setListViewMode(isList: Boolean) {
    context.adhkarDataStore.edit { it[Keys.LIST_VIEW_MODE] = isList }
  }

  suspend fun removeUserCategoryTracking(categoryId: String, itemIds: List<String>) {
    context.adhkarDataStore.edit { prefs ->
      val favCats = prefs.safeGet(Keys.FAVORITE_CATEGORY_IDS)?.toMutableSet()
      if (favCats != null && favCats.remove(categoryId)) {
        prefs[Keys.FAVORITE_CATEGORY_IDS] = favCats
      }
      if (prefs.safeGet(Keys.LAST_OPENED_CATEGORY_ID) == categoryId) {
        prefs.remove(Keys.LAST_OPENED_CATEGORY_ID)
      }
      if (itemIds.isNotEmpty()) {
        val favItems = prefs.safeGet(Keys.FAVORITE_ITEM_IDS)?.toMutableSet()
        if (favItems != null) {
          itemIds.forEach { favItems.remove(it) }
          prefs[Keys.FAVORITE_ITEM_IDS] = favItems
        }
        val customTargets = decodeIntMap(prefs.safeGet(Keys.CUSTOM_TARGETS_JSON)).toMutableMap()
        itemIds.forEach { customTargets.remove(it) }
        prefs[Keys.CUSTOM_TARGETS_JSON] = encodeIntMap(customTargets)

        val completed = decodeIntMap(prefs.safeGet(Keys.COMPLETED_TAPS_JSON)).toMutableMap()
        itemIds.forEach { completed.remove(it) }
        prefs[Keys.COMPLETED_TAPS_JSON] = encodeIntMap(completed)
      }
    }
  }

  suspend fun resetForTest() {
    context.adhkarDataStore.edit { it.clear() }
  }

  private fun decodeIntMap(raw: String?): Map<String, Int> {
    if (raw.isNullOrBlank()) return emptyMap()
    return runCatching {
      val obj = JSONObject(raw)
      val out = LinkedHashMap<String, Int>(obj.length())
      val keys = obj.keys()
      while (keys.hasNext()) {
        val k = keys.next()
        val v = obj.optInt(k, -1)
        if (k.isNotBlank() && v >= 0) out[k] = v
      }
      out
    }.getOrDefault(emptyMap())
  }

  private fun encodeIntMap(map: Map<String, Int>): String {
    val obj = JSONObject()
    map.forEach { (k, v) -> obj.put(k, v) }
    return obj.toString()
  }
}
