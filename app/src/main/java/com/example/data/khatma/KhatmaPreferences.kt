package com.example.data.khatma

import android.content.Context
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.prayer.PrayerType
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject

private val Context.khatmaDataStore by preferencesDataStore(
  name = "qabasat_khatma_prefs",
  corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
)

class KhatmaPreferences(
  private val context: Context,
  private val todayDateProvider: () -> String = { KhatmaCalculator.currentLocalDateKey() },
  private val nowEpochProvider: () -> Long = { System.currentTimeMillis() },
) {
  private object Keys {
    val ACTIVE_PLAN_JSON = stringPreferencesKey("khatma_active_plan_json")
    val COMPLETED_COUNT = intPreferencesKey("khatma_completed_count")
    val COMPLETION_SUMMARY_JSON = stringPreferencesKey("khatma_completion_summary_json")
  }

  private inline fun <reified T> Preferences.safeGet(key: Preferences.Key<T>): T? =
    runCatching { this[key] }.getOrNull()

  val stateFlow: Flow<PersistedKhatmaState> = context.khatmaDataStore.data
    .catch { emit(emptyPreferences()) }
    .map { prefs ->
      PersistedKhatmaState(
        activePlan = decodePlan(prefs.safeGet(Keys.ACTIVE_PLAN_JSON)),
        completedKhatmasCount = (prefs.safeGet(Keys.COMPLETED_COUNT) ?: 0).coerceAtLeast(0),
        completionSummary = decodeSummary(prefs.safeGet(Keys.COMPLETION_SUMMARY_JSON)),
      )
    }

  suspend fun readOnce(): PersistedKhatmaState = stateFlow.first()

  suspend fun savePlan(plan: KhatmaPlan) {
    context.khatmaDataStore.edit { prefs ->
      prefs[Keys.ACTIVE_PLAN_JSON] = encodePlan(plan)
      prefs.remove(Keys.COMPLETION_SUMMARY_JSON)
    }
  }

  suspend fun markWirdCompleted(
    wirdStartPage: Int,
    wirdEndPage: Int,
    todayDateKey: String = todayDateProvider(),
    nowEpochMs: Long = nowEpochProvider(),
  ): KhatmaPlan? {
    var updatedPlan: KhatmaPlan? = null
    context.khatmaDataStore.edit { prefs ->
      val current = decodePlan(prefs.safeGet(Keys.ACTIVE_PLAN_JSON)) ?: return@edit
      val safeTotal = current.totalPages.coerceAtLeast(1)
      val nextCompletedPage = maxOf(current.completedUpToPage, wirdEndPage).coerceIn(0, safeTotal)
      val nextCompletedDates = current.completedDateKeys + todayDateKey
      val nextStreak = KhatmaCalculator.computeStreak(nextCompletedDates, todayDateKey)
      val finishedNow = !current.isCompleted && nextCompletedPage >= safeTotal

      val nextPlan = current.copy(
        completedUpToPage = nextCompletedPage,
        lastCompletedDateKey = todayDateKey,
        lastWirdStartPage = wirdStartPage.coerceIn(1, safeTotal),
        lastWirdEndPage = nextCompletedPage.coerceIn(1, safeTotal),
        completedDateKeys = nextCompletedDates,
        streakDays = nextStreak,
        isCompleted = finishedNow || current.isCompleted,
        completedAtEpochMs = if (finishedNow) nowEpochMs else current.completedAtEpochMs,
      )
      updatedPlan = nextPlan

      if (finishedNow) {
        val nextCount = (prefs.safeGet(Keys.COMPLETED_COUNT) ?: 0) + 1
        val daysTaken = (KhatmaCalculator.daysBetween(current.startDateKey, todayDateKey) + 1)
          .coerceAtLeast(nextCompletedDates.size.coerceAtLeast(1))
        val summary = KhatmaCompletionSummary(
          mushafLabel = current.mushafLabel,
          totalPages = safeTotal,
          daysTaken = daysTaken,
          completedAtEpochMs = nowEpochMs,
          totalKhatmasCount = nextCount,
        )
        prefs[Keys.COMPLETED_COUNT] = nextCount
        prefs[Keys.COMPLETION_SUMMARY_JSON] = encodeSummary(summary)
        prefs.remove(Keys.ACTIVE_PLAN_JSON)
      } else {
        prefs[Keys.ACTIVE_PLAN_JSON] = encodePlan(nextPlan)
      }
    }
    return updatedPlan
  }

  suspend fun applyCatchUpSpread(todayDateKey: String = todayDateProvider()) {
    context.khatmaDataStore.edit { prefs ->
      val current = decodePlan(prefs.safeGet(Keys.ACTIVE_PLAN_JSON)) ?: return@edit
      val adjusted = KhatmaCalculator.applyCatchUpSpread(current, todayDateKey)
      prefs[Keys.ACTIVE_PLAN_JSON] = encodePlan(adjusted)
    }
  }

  suspend fun applyCatchUpExtend(todayDateKey: String = todayDateProvider()) {
    context.khatmaDataStore.edit { prefs ->
      val current = decodePlan(prefs.safeGet(Keys.ACTIVE_PLAN_JSON)) ?: return@edit
      val adjusted = KhatmaCalculator.applyCatchUpExtend(current, todayDateKey)
      prefs[Keys.ACTIVE_PLAN_JSON] = encodePlan(adjusted)
    }
  }

  suspend fun deleteActivePlan() {
    context.khatmaDataStore.edit { prefs ->
      prefs.remove(Keys.ACTIVE_PLAN_JSON)
    }
  }

  suspend fun dismissCompletionCelebration() {
    context.khatmaDataStore.edit { prefs ->
      prefs.remove(Keys.COMPLETION_SUMMARY_JSON)
    }
  }

  @androidx.annotation.VisibleForTesting
  internal suspend fun resetForTest() {
    context.khatmaDataStore.edit { it.clear() }
  }

  private fun encodePlan(plan: KhatmaPlan): String {
    return JSONObject().apply {
      put("id", plan.id)
      put("mushafKey", plan.mushafKey)
      put("mushafId", plan.mushafId)
      put("mushafIsPdf", plan.mushafIsPdf)
      put("mushafLabel", plan.mushafLabel)
      put("totalPages", plan.totalPages)
      put("startPage", plan.startPage)
      put("completedUpToPage", plan.completedUpToPage)
      put("durationDays", plan.durationDays)
      put("startDateKey", plan.startDateKey)
      put("anchorDateKey", plan.anchorDateKey)
      put("anchorCompletedUpToPage", plan.anchorCompletedUpToPage)
      plan.lastCompletedDateKey?.let { put("lastCompletedDateKey", it) }
      plan.lastWirdStartPage?.let { put("lastWirdStartPage", it) }
      plan.lastWirdEndPage?.let { put("lastWirdEndPage", it) }
      put("completedDateKeys", JSONArray(plan.completedDateKeys.toList()))
      put("streakDays", plan.streakDays)
      put("isCompleted", plan.isCompleted)
      plan.completedAtEpochMs?.let { put("completedAtEpochMs", it) }
      put("reminderEnabled", plan.reminderEnabled)
      put("reminderPrayer", plan.reminderPrayer.key)
      put("reminderDelayMinutes", plan.reminderDelayMinutes)
    }.toString()
  }

  private fun decodePlan(raw: String?): KhatmaPlan? {
    if (raw.isNullOrBlank()) return null
    return runCatching {
      val obj = JSONObject(raw)
      val totalPages = obj.optInt("totalPages", 604).coerceAtLeast(1)
      val startPage = obj.optInt("startPage", 1).coerceIn(1, totalPages)
      val startDateKey = obj.optString("startDateKey", "").ifBlank {
        KhatmaCalculator.currentLocalDateKey()
      }
      val prayerKey = obj.optString("reminderPrayer", PrayerType.FAJR.key)
      val prayer = PrayerType.entries.firstOrNull { it.key == prayerKey && it != PrayerType.SUNRISE }
        ?: PrayerType.FAJR
      val datesArr = obj.optJSONArray("completedDateKeys")
      val dateSet = LinkedHashSet<String>()
      if (datesArr != null) {
        for (i in 0 until datesArr.length()) {
          val k = datesArr.optString(i, "").trim()
          if (k.isNotEmpty()) dateSet.add(k)
        }
      }
      val anchorDateKey = obj.optString("anchorDateKey", startDateKey).ifBlank { startDateKey }
      val anchorCompleted = obj.optInt("anchorCompletedUpToPage", (startPage - 1).coerceAtLeast(0))
        .coerceIn(0, totalPages)
      KhatmaPlan(
        id = obj.optString("id", "active_khatma").ifBlank { "active_khatma" },
        mushafKey = obj.optString("mushafKey", "text:madinah_1421"),
        mushafId = obj.optString("mushafId", "madinah_1421"),
        mushafIsPdf = obj.optBoolean("mushafIsPdf", false),
        mushafLabel = obj.optString("mushafLabel", "مصحف المدينة ١٤٢١"),
        totalPages = totalPages,
        startPage = startPage,
        completedUpToPage = obj.optInt("completedUpToPage", startPage - 1).coerceIn(0, totalPages),
        durationDays = obj.optInt("durationDays", 30).coerceAtLeast(1),
        startDateKey = startDateKey,
        anchorDateKey = anchorDateKey,
        anchorCompletedUpToPage = anchorCompleted,
        lastCompletedDateKey = obj.optString("lastCompletedDateKey", "").takeIf { it.isNotBlank() },
        lastWirdStartPage = obj.optInt("lastWirdStartPage", -1).takeIf { it > 0 },
        lastWirdEndPage = obj.optInt("lastWirdEndPage", -1).takeIf { it > 0 },
        completedDateKeys = dateSet,
        streakDays = obj.optInt("streakDays", 0).coerceAtLeast(0),
        isCompleted = obj.optBoolean("isCompleted", false),
        completedAtEpochMs = obj.optLong("completedAtEpochMs", -1L).takeIf { it > 0L },
        reminderEnabled = obj.optBoolean("reminderEnabled", false),
        reminderPrayer = prayer,
        reminderDelayMinutes = obj.optInt("reminderDelayMinutes", 15).coerceIn(0, 180),
      )
    }.getOrNull()
  }

  private fun encodeSummary(summary: KhatmaCompletionSummary): String {
    return JSONObject().apply {
      put("mushafLabel", summary.mushafLabel)
      put("totalPages", summary.totalPages)
      put("daysTaken", summary.daysTaken)
      put("completedAtEpochMs", summary.completedAtEpochMs)
      put("totalKhatmasCount", summary.totalKhatmasCount)
    }.toString()
  }

  private fun decodeSummary(raw: String?): KhatmaCompletionSummary? {
    if (raw.isNullOrBlank()) return null
    return runCatching {
      val obj = JSONObject(raw)
      KhatmaCompletionSummary(
        mushafLabel = obj.optString("mushafLabel", "المصحف"),
        totalPages = obj.optInt("totalPages", 604).coerceAtLeast(1),
        daysTaken = obj.optInt("daysTaken", 1).coerceAtLeast(1),
        completedAtEpochMs = obj.optLong("completedAtEpochMs", 0L),
        totalKhatmasCount = obj.optInt("totalKhatmasCount", 1).coerceAtLeast(1),
      )
    }.getOrNull()
  }
}
