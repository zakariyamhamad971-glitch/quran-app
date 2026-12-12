package com.example.data.adhkar

import androidx.compose.runtime.Immutable

enum class AdhkarPeriod(val labelAr: String, val badgeAr: String) {
  MORNING(labelAr = "أذكار الصباح", badgeAr = "من الفجر حتى العصر"),
  EVENING(labelAr = "أذكار المساء", badgeAr = "من العصر حتى الفجر"),
}

@Immutable
data class AdhkarExtraSource(
  val id: String,
  val titleAr: String,
  val url: String = "",
  val license: String = "",
  val appliesTo: List<String> = emptyList(),
)

@Immutable
data class AdhkarGroup(
  val id: String,
  val titleAr: String,
  val order: Int,
  val icon: String? = null,
)

@Immutable
data class AdhkarItem(
  val id: String,
  val textAr: String,
  val count: Int = 1,
  val countAuto: Boolean = true,
  val countDescAr: String? = null,
  val countDescEn: String? = null,
  val countHintAr: String? = null,
  val countConditionAr: String? = null,
  val virtueAr: String? = null,
  val virtueEn: String? = null,
  val sourceRefAr: String? = null,
  val sourceRefEn: String? = null,
  val kind: String = "adhkar",
  val footnotesAr: List<String> = emptyList(),
  val textEn: String? = null,
  val translit: String? = null,
  val isUserAdded: Boolean = false,
) {
  val isInfoOnly: Boolean
    get() = kind.equals("info", ignoreCase = true)

  val defaultTargetCount: Int
    get() = if (isInfoOnly) 0 else count.coerceAtLeast(1)

  val hasVirtue: Boolean
    get() = !virtueAr.isNullOrBlank() || !virtueEn.isNullOrBlank()

  val hasSourceRef: Boolean
    get() = !sourceRefAr.isNullOrBlank() || !sourceRefEn.isNullOrBlank()
}

@Immutable
data class AdhkarCategory(
  val id: String,
  val groupId: String,
  val order: Int,
  val titleAr: String,
  val kind: String = "adhkar",
  val notesAr: List<String> = emptyList(),
  val dataset: String? = null,
  val hidden: Boolean = false,
  val replacedBy: List<String> = emptyList(),
  val items: List<AdhkarItem> = emptyList(),
  val isUserAdded: Boolean = false,
) {
  val isCategoryInfoOnly: Boolean
    get() = kind.equals("info", ignoreCase = true)

  val countableItemsCount: Int
    get() = items.count { !it.isInfoOnly }
}

@Immutable
data class AdhkarCatalog(
  val version: Int,
  val source: String,
  val sourceUrl: String,
  val license: String,
  val extraSources: List<AdhkarExtraSource> = emptyList(),
  val groups: List<AdhkarGroup>,
  val categories: List<AdhkarCategory>,
) {
  val visibleCategories: List<AdhkarCategory> by lazy(LazyThreadSafetyMode.PUBLICATION) {
    categories.filter { !it.hidden }.sortedBy { it.order }
  }

  val hasEnglishContent: Boolean by lazy(LazyThreadSafetyMode.PUBLICATION) {
    visibleCategories.any { cat -> cat.items.any { !it.textEn.isNullOrBlank() || !it.translit.isNullOrBlank() } }
  }

  fun findVisibleCategory(categoryId: String): AdhkarCategory? {
    return visibleCategories.firstOrNull { it.id == categoryId }
  }
}

@Immutable
data class AdhkarSettingsState(
  val fontSizeSp: Float = 22f,
  val hapticOnTap: Boolean = true,
  val autoAdvanceOnComplete: Boolean = true,
  val dailyResetEnabled: Boolean = true,
  val keepScreenOn: Boolean = true,
  val showEnglishAndTransliteration: Boolean = true,
  val isListViewMode: Boolean = false,
)

@Immutable
data class AdhkarSearchHit(
  val category: AdhkarCategory,
  val groupTitleAr: String,
  val matchingItem: AdhkarItem?,
  val matchedInTitle: Boolean,
)

@Immutable
data class CategoryProgressSummary(
  val completedItems: Int,
  val totalCountableItems: Int,
) {
  val isCompleted: Boolean
    get() = totalCountableItems > 0 && completedItems >= totalCountableItems
}

@Immutable
data class GroupProgressSummary(
  val categoriesCount: Int,
  val totalAdhkarItems: Int,
  val completedAdhkarItems: Int,
  val completedCategoriesCount: Int,
)

/**
 * Normalizes a COPY of text strictly for diacritics-insensitive search matching.
 * Never mutates or replaces displayed religious text.
 */
object AdhkarSearchNormalizer {
  private val WHITESPACE_REGEX = Regex("\\s+")

  fun normalizeForSearch(raw: String): String {
    if (raw.isEmpty()) return ""
    val sb = StringBuilder(raw.length)
    var lastWasSpace = true
    for (i in raw.indices) {
      val ch = raw[i]
      val code = ch.code
      val isDiacriticOrControl =
        code in 0x0610..0x061A ||
          code == 0x061C ||
          code == 0x0640 || // tatweel
          code in 0x064B..0x065F || // harakat / shadda / sukun / maddah
          code == 0x0670 || // superscript alef
          code in 0x06D6..0x06ED || // Quranic marks
          code in 0x200C..0x200F ||
          code == 0xFEFF
      if (isDiacriticOrControl) continue

      if (ch.isWhitespace()) {
        if (!lastWasSpace) {
          sb.append(' ')
          lastWasSpace = true
        }
        continue
      }

      lastWasSpace = false
      val mapped = when (ch) {
        '\u0622', '\u0623', '\u0625', '\u0671' -> '\u0627' // آ أ إ ٱ -> ا
        '\u0649' -> '\u064A' // ى -> ي
        '\u0629' -> '\u0647' // ة -> ه
        '\u0624' -> '\u0648' // ؤ -> و
        '\u0626' -> '\u064A' // ئ -> ي
        else -> ch.lowercaseChar()
      }
      sb.append(mapped)
    }
    return sb.toString().trim().replace(WHITESPACE_REGEX, " ")
  }
}
