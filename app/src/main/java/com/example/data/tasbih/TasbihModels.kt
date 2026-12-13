package com.example.data.tasbih

import androidx.compose.runtime.Immutable

@Immutable
data class TasbihPresetPhrase(
  val id: String,
  val textAr: String,
)

@Immutable
data class TasbihDayBar(
  val dateKey: String,
  val dayShortLabelAr: String,
  val count: Int,
  val isToday: Boolean,
)

@Immutable
data class TasbihPersistedState(
  val selectedPresetIndex: Int = 0, // -1 indicates custom phrase mode
  val customPhrase: String = "",
  val count: Int = 0,
  val target: Int = 33,
  val hapticEnabled: Boolean = true,
  val soundEnabled: Boolean = false,
  val keepScreenOn: Boolean = false,
  val dailyCountsByDateKey: Map<String, Int> = emptyMap(),
) {
  val activePhraseAr: String
    get() = if (selectedPresetIndex == CUSTOM_PRESET_INDEX) {
      customPhrase.trim().ifBlank { DEFAULT_CUSTOM_FALLBACK_AR }
    } else {
      TasbihCatalog.presets.getOrElse(selectedPresetIndex) { TasbihCatalog.presets.first() }.textAr
    }

  companion object {
    const val CUSTOM_PRESET_INDEX = -1
    const val DEFAULT_CUSTOM_FALLBACK_AR = "ذِكْر الله"
  }
}

object TasbihCatalog {
  val presets: List<TasbihPresetPhrase> = listOf(
    TasbihPresetPhrase(id = "subhanallah", textAr = "سبحان الله"),
    TasbihPresetPhrase(id = "alhamdulillah", textAr = "الحمد لله"),
    TasbihPresetPhrase(id = "allahuakbar", textAr = "الله أكبر"),
    TasbihPresetPhrase(id = "tahlil", textAr = "لا إله إلا الله"),
    TasbihPresetPhrase(id = "istighfar", textAr = "أستغفر الله"),
    TasbihPresetPhrase(id = "salawat", textAr = "اللهم صل وسلم على نبينا محمد"),
  )

  val presetTargets: List<Int> = listOf(33, 100, 1000)

  const val MIN_TARGET = 1
  const val MAX_TARGET = 100_000
}
