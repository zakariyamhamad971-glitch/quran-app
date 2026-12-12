package com.example.viewmodel

import android.app.Application
import androidx.compose.runtime.Immutable
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.adhkar.AdhkarCatalog
import com.example.data.adhkar.AdhkarCategory
import com.example.data.adhkar.AdhkarItem
import com.example.data.adhkar.AdhkarPeriod
import com.example.data.adhkar.AdhkarPreferences
import com.example.data.adhkar.AdhkarRepository
import com.example.data.adhkar.AdhkarSearchHit
import com.example.data.adhkar.AdhkarSearchNormalizer
import com.example.data.adhkar.AdhkarSettingsState
import com.example.data.adhkar.CategoryProgressSummary
import com.example.data.adhkar.GroupProgressSummary
import com.example.data.adhkar.PersistedAdhkarState
import com.example.data.prayer.DailyPrayerTimesRecord
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Calendar

@Immutable
data class FavoriteDhikrEntry(
  val category: AdhkarCategory,
  val item: AdhkarItem,
)

@Immutable
data class AdhkarUiState(
  val isLoading: Boolean = false,
  val isRefreshing: Boolean = false,
  val errorMessage: String? = null,
  val catalog: AdhkarCatalog? = null,
  val userCategories: List<AdhkarCategory> = emptyList(),
  val persisted: PersistedAdhkarState = PersistedAdhkarState(),
  val searchQuery: String = "",
  val searchHits: List<AdhkarSearchHit> = emptyList(),
  val isSearching: Boolean = false,
  val categoryProgress: Map<String, CategoryProgressSummary> = emptyMap(),
  val groupProgress: Map<String, GroupProgressSummary> = emptyMap(),
  val favoriteCategories: List<AdhkarCategory> = emptyList(),
  val favoriteItems: List<FavoriteDhikrEntry> = emptyList(),
  val lastOpenedCategory: AdhkarCategory? = null,
  val morningCategory: AdhkarCategory? = null,
  val eveningCategory: AdhkarCategory? = null,
) {
  val settings: AdhkarSettingsState get() = persisted.settings
  val hasEnglishContent: Boolean get() = catalog?.hasEnglishContent == true

  fun findCategoryById(categoryId: String): AdhkarCategory? {
    return catalog?.findVisibleCategory(categoryId)
      ?: userCategories.firstOrNull { it.id == categoryId }
  }

  fun categoriesForGroup(groupId: String): List<AdhkarCategory> {
    return catalog?.visibleCategories?.filter { it.groupId == groupId }.orEmpty()
  }

  fun effectiveTargetFor(item: AdhkarItem): Int {
    if (item.isInfoOnly) return 0
    return persisted.customTargetsByItemId[item.id]?.coerceIn(1, 9999)
      ?: item.defaultTargetCount
  }

  fun isCustomTargetFor(item: AdhkarItem): Boolean {
    return !item.isInfoOnly && persisted.customTargetsByItemId.containsKey(item.id)
  }

  fun completedTapsFor(itemId: String): Int {
    return (persisted.completedTapsByItemId[itemId] ?: 0).coerceAtLeast(0)
  }

  fun remainingCountFor(item: AdhkarItem): Int {
    if (item.isInfoOnly) return 0
    val target = effectiveTargetFor(item)
    val done = completedTapsFor(item.id)
    return (target - done).coerceAtLeast(0)
  }

  fun isItemCompleted(item: AdhkarItem): Boolean {
    return !item.isInfoOnly && remainingCountFor(item) == 0
  }
}

class AdhkarViewModel @JvmOverloads constructor(
  application: Application,
  private val repository: AdhkarRepository = AdhkarRepository(application),
  private val preferences: AdhkarPreferences = AdhkarPreferences(application),
) : AndroidViewModel(application) {

  private val catalogState = MutableStateFlow<AdhkarCatalog?>(null)
  private val userCategoriesState = MutableStateFlow<List<AdhkarCategory>>(emptyList())
  private val loadingState = MutableStateFlow(false)
  private val refreshingState = MutableStateFlow(false)
  private val errorState = MutableStateFlow<String?>(null)
  private val searchQueryState = MutableStateFlow("")
  private val searchHitsState = MutableStateFlow<List<AdhkarSearchHit>>(emptyList())
  private val searchingState = MutableStateFlow(false)

  private var startedVersionCheck = false
  private var fetchJob: Job? = null
  private var searchJob: Job? = null

  private data class CoreBundle(
    val catalog: AdhkarCatalog?,
    val userCategories: List<AdhkarCategory>,
    val persisted: PersistedAdhkarState,
    val isLoading: Boolean,
    val isRefreshing: Boolean,
    val error: String?,
  )

  private data class SearchBundle(
    val query: String,
    val hits: List<AdhkarSearchHit>,
    val isSearching: Boolean,
  )

  private val coreFlow = combine(
    combine(catalogState, userCategoriesState, preferences.stateFlow) { catalog, userCats, persisted ->
      Triple(catalog, userCats, persisted)
    },
    combine(loadingState, refreshingState, errorState) { loading, refreshing, err ->
      Triple(loading, refreshing, err)
    },
  ) { left, right ->
    CoreBundle(
      catalog = left.first,
      userCategories = left.second,
      persisted = left.third,
      isLoading = right.first,
      isRefreshing = right.second,
      error = right.third,
    )
  }

  private val searchFlow = combine(
    searchQueryState,
    searchHitsState,
    searchingState,
  ) { q, hits, isSearching ->
    SearchBundle(q, hits, isSearching)
  }

  val uiState: StateFlow<AdhkarUiState> = combine(coreFlow, searchFlow) { core, search ->
    buildUiState(core, search)
  }.stateIn(
    scope = viewModelScope,
    started = SharingStarted.Eagerly,
    initialValue = AdhkarUiState(),
  )

  init {
    viewModelScope.launch {
      preferences.ensureDailyResetIfNeeded()
      val cached = repository.readCachedCatalog()
      if (cached != null) {
        catalogState.value = cached
      }
      userCategoriesState.value = repository.loadUserCategories()
    }
  }

  /**
   * Called once on app startup to check for an updated adhkar.json version in background.
   */
  fun onAppStarted() {
    if (startedVersionCheck) return
    startedVersionCheck = true
    refreshCatalog(forceCheck = false)
  }

  fun onAdhkarSectionOpened() {
    viewModelScope.launch {
      preferences.ensureDailyResetIfNeeded()
    }
    if (!startedVersionCheck || (catalogState.value == null && fetchJob?.isActive != true)) {
      startedVersionCheck = true
      refreshCatalog(forceCheck = true)
    }
  }

  fun onAppResumedInAdhkar() {
    viewModelScope.launch {
      preferences.ensureDailyResetIfNeeded()
    }
  }

  fun retryLoadCatalog() {
    refreshCatalog(forceCheck = true)
  }

  fun refreshCatalog(forceCheck: Boolean = false) {
    if (fetchJob?.isActive == true && !forceCheck) return
    fetchJob?.cancel()
    fetchJob = viewModelScope.launch {
      val hasData = catalogState.value != null
      if (!hasData) {
        loadingState.value = true
      } else {
        refreshingState.value = true
      }
      errorState.value = null

      val cached = catalogState.value ?: repository.readCachedCatalog()?.also {
        catalogState.value = it
        loadingState.value = false
        refreshingState.value = true
      }

      val res = repository.fetchOrRefreshCatalog(forceUpdate = false)
      res.onSuccess { loaded ->
        catalogState.value = loaded
        errorState.value = null
        recomputeSearchIfNeeded()
      }.onFailure { err ->
        if (cached == null && catalogState.value == null) {
          errorState.value = err.message?.takeIf { it.isNotBlank() }
            ?: "اتصل بالإنترنت مرة واحدة لتحميل الأذكار."
        }
      }
      loadingState.value = false
      refreshingState.value = false
    }
  }

  fun updateSearchQuery(query: String) {
    searchQueryState.value = query
    runSearch(query)
  }

  private fun recomputeSearchIfNeeded() {
    val q = searchQueryState.value
    if (q.isNotBlank()) {
      runSearch(q)
    }
  }

  private fun runSearch(rawQuery: String) {
    searchJob?.cancel()
    if (rawQuery.isBlank()) {
      searchHitsState.value = emptyList()
      searchingState.value = false
      return
    }
    searchingState.value = true
    searchJob = viewModelScope.launch {
      val catalog = catalogState.value
      val userCats = userCategoriesState.value
      val hits = withContext(Dispatchers.Default) {
        performSearch(rawQuery, catalog, userCats)
      }
      searchHitsState.value = hits
      searchingState.value = false
    }
  }

  fun markCategoryOpened(categoryId: String) {
    viewModelScope.launch {
      preferences.ensureDailyResetIfNeeded()
      preferences.setLastOpenedCategory(categoryId)
    }
  }

  fun tapItemCounter(item: AdhkarItem, onCompleted: () -> Unit = {}) {
    if (item.isInfoOnly) return
    val state = uiState.value
    val target = state.effectiveTargetFor(item)
    val beforeRemaining = state.remainingCountFor(item)
    if (beforeRemaining <= 0) return

    viewModelScope.launch {
      preferences.incrementItemProgress(item.id, target)
    }
    if (beforeRemaining == 1) {
      onCompleted()
    }
  }

  fun resetItemCounter(itemId: String) {
    viewModelScope.launch {
      preferences.resetItemProgress(itemId)
    }
  }

  fun resetCategoryCounters(category: AdhkarCategory) {
    val ids = category.items.filter { !it.isInfoOnly }.map { it.id }
    if (ids.isEmpty()) return
    viewModelScope.launch {
      preferences.resetCategoryProgress(ids)
    }
  }

  fun setCustomTargetCount(itemId: String, target: Int?) {
    viewModelScope.launch {
      preferences.setCustomTargetCount(itemId, target)
    }
  }

  fun toggleFavoriteCategory(categoryId: String) {
    viewModelScope.launch {
      preferences.toggleFavoriteCategory(categoryId)
    }
  }

  fun toggleFavoriteItem(itemId: String) {
    viewModelScope.launch {
      preferences.toggleFavoriteItem(itemId)
    }
  }

  fun createUserCategory(titleAr: String) {
    viewModelScope.launch {
      userCategoriesState.value = repository.createUserCategory(titleAr)
      recomputeSearchIfNeeded()
    }
  }

  fun renameUserCategory(categoryId: String, newTitleAr: String) {
    viewModelScope.launch {
      userCategoriesState.value = repository.renameUserCategory(categoryId, newTitleAr)
      recomputeSearchIfNeeded()
    }
  }

  fun deleteUserCategory(category: AdhkarCategory) {
    viewModelScope.launch {
      val itemIds = category.items.map { it.id }
      userCategoriesState.value = repository.deleteUserCategory(category.id)
      preferences.removeUserCategoryTracking(category.id, itemIds)
      recomputeSearchIfNeeded()
    }
  }

  fun upsertUserItem(
    categoryId: String,
    existingItemId: String?,
    textAr: String,
    targetCount: Int,
    noteAr: String?,
  ) {
    viewModelScope.launch {
      userCategoriesState.value = repository.upsertUserItem(
        categoryId = categoryId,
        existingItemId = existingItemId,
        textAr = textAr,
        targetCount = targetCount,
        noteAr = noteAr,
      )
      recomputeSearchIfNeeded()
    }
  }

  fun deleteUserItem(categoryId: String, itemId: String) {
    viewModelScope.launch {
      userCategoriesState.value = repository.deleteUserItem(categoryId, itemId)
      preferences.removeUserCategoryTracking("", listOf(itemId))
      recomputeSearchIfNeeded()
    }
  }

  fun setFontSizeSp(sizeSp: Float) {
    viewModelScope.launch { preferences.setFontSizeSp(sizeSp) }
  }

  fun setHapticOnTap(enabled: Boolean) {
    viewModelScope.launch { preferences.setHapticOnTap(enabled) }
  }

  fun setAutoAdvanceOnComplete(enabled: Boolean) {
    viewModelScope.launch { preferences.setAutoAdvanceOnComplete(enabled) }
  }

  fun setDailyResetEnabled(enabled: Boolean) {
    viewModelScope.launch { preferences.setDailyResetEnabled(enabled) }
  }

  fun setKeepScreenOn(enabled: Boolean) {
    viewModelScope.launch { preferences.setKeepScreenOn(enabled) }
  }

  fun setShowEnglishAndTransliteration(enabled: Boolean) {
    viewModelScope.launch { preferences.setShowEnglishAndTransliteration(enabled) }
  }

  fun setListViewMode(isList: Boolean) {
    viewModelScope.launch { preferences.setListViewMode(isList) }
  }

  private fun buildUiState(core: CoreBundle, search: SearchBundle): AdhkarUiState {
    val catalog = core.catalog
    val userCats = core.userCategories
    val persisted = core.persisted
    val visibleCatalogCats = catalog?.visibleCategories.orEmpty()
    val allCategories = visibleCatalogCats + userCats

    val categoryProgress = LinkedHashMap<String, CategoryProgressSummary>(allCategories.size)
    for (cat in allCategories) {
      var totalCountable = 0
      var completedCount = 0
      for (item in cat.items) {
        if (item.isInfoOnly) continue
        totalCountable++
        val target = persisted.customTargetsByItemId[item.id]?.coerceIn(1, 9999)
          ?: item.defaultTargetCount
        val done = (persisted.completedTapsByItemId[item.id] ?: 0).coerceAtLeast(0)
        if (done >= target) {
          completedCount++
        }
      }
      categoryProgress[cat.id] = CategoryProgressSummary(
        completedItems = completedCount,
        totalCountableItems = totalCountable,
      )
    }

    val groupProgress = LinkedHashMap<String, GroupProgressSummary>()
    if (catalog != null) {
      val catsByGroup = visibleCatalogCats.groupBy { it.groupId }
      for (group in catalog.groups) {
        val cats = catsByGroup[group.id].orEmpty()
        var totalItems = 0
        var completedItems = 0
        var completedCats = 0
        for (cat in cats) {
          val summary = categoryProgress[cat.id]
          if (summary != null) {
            totalItems += summary.totalCountableItems
            completedItems += summary.completedItems
            if (summary.isCompleted) completedCats++
          }
        }
        groupProgress[group.id] = GroupProgressSummary(
          categoriesCount = cats.size,
          totalAdhkarItems = totalItems,
          completedAdhkarItems = completedItems,
          completedCategoriesCount = completedCats,
        )
      }
    }

    val favCategories = allCategories.filter { persisted.favoriteCategoryIds.contains(it.id) }
    val favItems = ArrayList<FavoriteDhikrEntry>()
    for (cat in allCategories) {
      for (item in cat.items) {
        if (persisted.favoriteItemIds.contains(item.id)) {
          favItems += FavoriteDhikrEntry(category = cat, item = item)
        }
      }
    }

    val lastOpened = persisted.lastOpenedCategoryId?.let { lastId ->
      allCategories.firstOrNull { it.id == lastId }
    }

    val morningCat = visibleCatalogCats.firstOrNull { it.id == "morning" }
    val eveningCat = visibleCatalogCats.firstOrNull { it.id == "evening" }

    return AdhkarUiState(
      isLoading = core.isLoading,
      isRefreshing = core.isRefreshing,
      errorMessage = core.error,
      catalog = catalog,
      userCategories = userCats,
      persisted = persisted,
      searchQuery = search.query,
      searchHits = search.hits,
      isSearching = search.isSearching,
      categoryProgress = categoryProgress,
      groupProgress = groupProgress,
      favoriteCategories = favCategories,
      favoriteItems = favItems,
      lastOpenedCategory = lastOpened,
      morningCategory = morningCat,
      eveningCategory = eveningCat,
    )
  }

  companion object {
    /**
     * Automatic Morning/Evening switching using the app's existing prayer times:
     * - MORNING: from Fajr until Asr (`fajrEpochMs <= nowEpochMs < asrEpochMs`)
     * - EVENING: from Asr until next Fajr (`nowEpochMs >= asrEpochMs` or `nowEpochMs < fajrEpochMs`)
     * When prayer record is not yet available (no location set), falls back cleanly to local hour 4..14.
     */
    fun resolveAutomaticPeriod(
      todayRecord: DailyPrayerTimesRecord?,
      nowEpochMs: Long = System.currentTimeMillis(),
    ): AdhkarPeriod {
      if (todayRecord != null) {
        val isMorning = nowEpochMs >= todayRecord.fajrEpochMs && nowEpochMs < todayRecord.asrEpochMs
        return if (isMorning) AdhkarPeriod.MORNING else AdhkarPeriod.EVENING
      }
      val cal = Calendar.getInstance().apply { timeInMillis = nowEpochMs }
      val hour = cal.get(Calendar.HOUR_OF_DAY)
      return if (hour in 4..14) AdhkarPeriod.MORNING else AdhkarPeriod.EVENING
    }

    internal fun performSearch(
      rawQuery: String,
      catalog: AdhkarCatalog?,
      userCategories: List<AdhkarCategory>,
    ): List<AdhkarSearchHit> {
      val normQuery = AdhkarSearchNormalizer.normalizeForSearch(rawQuery)
      if (normQuery.isEmpty()) return emptyList()

      val groupTitles = catalog?.groups?.associate { it.id to it.titleAr }.orEmpty()
      val allCategories = (catalog?.visibleCategories.orEmpty()) + userCategories
      val out = ArrayList<AdhkarSearchHit>()

      for (cat in allCategories) {
        val groupTitle = if (cat.isUserAdded) {
          "أذكاري"
        } else {
          groupTitles[cat.groupId].orEmpty()
        }
        val titleMatches = AdhkarSearchNormalizer.normalizeForSearch(cat.titleAr).contains(normQuery)
        var addedItemMatch = false
        for (item in cat.items) {
          val textMatch = AdhkarSearchNormalizer.normalizeForSearch(item.textAr).contains(normQuery) ||
            (!item.textEn.isNullOrBlank() && AdhkarSearchNormalizer.normalizeForSearch(item.textEn).contains(normQuery)) ||
            (!item.translit.isNullOrBlank() && AdhkarSearchNormalizer.normalizeForSearch(item.translit).contains(normQuery))
          if (textMatch) {
            out += AdhkarSearchHit(
              category = cat,
              groupTitleAr = groupTitle,
              matchingItem = item,
              matchedInTitle = titleMatches,
            )
            addedItemMatch = true
          }
        }
        if (titleMatches && !addedItemMatch) {
          out += AdhkarSearchHit(
            category = cat,
            groupTitleAr = groupTitle,
            matchingItem = null,
            matchedInTitle = true,
          )
        }
      }
      return out
    }
  }
}
