package com.example.viewmodel

import android.app.Application
import androidx.compose.runtime.Immutable
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.khatma.DailyWirdSlice
import com.example.data.khatma.KhatmaCalculator
import com.example.data.khatma.KhatmaCompletionSummary
import com.example.data.khatma.KhatmaPlan
import com.example.data.khatma.KhatmaPreferences
import com.example.data.khatma.KhatmaReminderScheduler
import com.example.data.khatma.PersistedKhatmaState
import com.example.data.khatma.WirdVerseRangeSummary
import com.example.data.prayer.PrayerType
import com.example.data.prefs.ReaderPreferences
import com.example.data.quran.SurahMeta
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Immutable
data class KhatmaActiveMushafInfo(
  val mushafKey: String = "text:madinah_1421",
  val mushafId: String = "madinah_1421",
  val mushafIsPdf: Boolean = false,
  val mushafLabel: String = "مصحف المدينة ١٤٢١",
  val totalPages: Int = 604,
  val currentPage: Int = 1,
  val hasPageToAyahMapping: Boolean = true,
  val surahs: List<SurahMeta> = emptyList(),
)

@Immutable
data class KhatmaUiState(
  val isLoaded: Boolean = false,
  val activePlan: KhatmaPlan? = null,
  val dailyWird: DailyWirdSlice? = null,
  val verseRangeSummary: WirdVerseRangeSummary = WirdVerseRangeSummary(),
  val completedKhatmasCount: Int = 0,
  val completionSummary: KhatmaCompletionSummary? = null,
  val activeMushaf: KhatmaActiveMushafInfo = KhatmaActiveMushafInfo(),
  val autoCompletedEventId: Long = 0L,
  val lastAutoCompletedEndPage: Int? = null,
)

class KhatmaViewModel @JvmOverloads constructor(
  application: Application,
  private val khatmaPreferences: KhatmaPreferences = KhatmaPreferences(application),
  private val readerPreferences: ReaderPreferences = ReaderPreferences(application),
  private val todayDateProvider: () -> String = { KhatmaCalculator.currentLocalDateKey() },
) : AndroidViewModel(application) {

  private val activeMushafState = MutableStateFlow(KhatmaActiveMushafInfo())
  private val verseSummaryState = MutableStateFlow(WirdVerseRangeSummary())
  private val autoCompletedEventIdState = MutableStateFlow(0L)
  private val lastAutoCompletedEndPageState = MutableStateFlow<Int?>(null)
  private val loadedState = MutableStateFlow(false)

  private var verseEndpointsProvider: (suspend (Int) -> Pair<String?, String?>)? = null
  private var verseLookupJob: Job? = null
  private var lastVerseLookupKey: String? = null
  private var lastAutoCompletedKey: String? = null

  val uiState: StateFlow<KhatmaUiState> = combine(
    khatmaPreferences.stateFlow,
    activeMushafState,
    verseSummaryState,
    autoCompletedEventIdState,
    lastAutoCompletedEndPageState,
  ) { persisted, mushaf, verseSummary, autoId, autoEndPage ->
    loadedState.value = true
    val todayKey = todayDateProvider()
    val plan = persisted.activePlan
    val wird = plan?.let { KhatmaCalculator.computeDailyWird(it, todayKey) }
    KhatmaUiState(
      isLoaded = true,
      activePlan = plan,
      dailyWird = wird,
      verseRangeSummary = verseSummary,
      completedKhatmasCount = persisted.completedKhatmasCount,
      completionSummary = persisted.completionSummary,
      activeMushaf = mushaf,
      autoCompletedEventId = autoId,
      lastAutoCompletedEndPage = autoEndPage,
    )
  }.stateIn(
    scope = viewModelScope,
    started = SharingStarted.Eagerly,
    initialValue = KhatmaUiState(),
  )

  init {
    viewModelScope.launch {
      khatmaPreferences.stateFlow.collect { persisted ->
        refreshVerseSummaryIfNeeded(persisted.activePlan, activeMushafState.value)
      }
    }
  }

  fun attachVerseEndpointsProvider(provider: suspend (Int) -> Pair<String?, String?>) {
    verseEndpointsProvider = provider
    refreshVerseSummaryIfNeeded(uiState.value.activePlan, activeMushafState.value)
  }

  fun syncActiveMushaf(info: KhatmaActiveMushafInfo) {
    if (activeMushafState.value == info) return
    activeMushafState.value = info
    refreshVerseSummaryIfNeeded(uiState.value.activePlan, info)
  }

  private fun refreshVerseSummaryIfNeeded(
    plan: KhatmaPlan?,
    mushaf: KhatmaActiveMushafInfo,
  ) {
    if (plan == null) {
      lastVerseLookupKey = null
      verseSummaryState.value = WirdVerseRangeSummary()
      return
    }
    val todayKey = todayDateProvider()
    val wird = KhatmaCalculator.computeDailyWird(plan, todayKey)
    val sameMushaf = plan.mushafKey == mushaf.mushafKey
    val hasMapping = if (sameMushaf) mushaf.hasPageToAyahMapping else (!plan.mushafIsPdf && plan.totalPages == 604)
    val surahs = mushaf.surahs

    val lookupKey = "${wird.startPage}-${wird.endPage}-${plan.mushafKey}-$hasMapping-${surahs.size}"
    if (lookupKey == lastVerseLookupKey && verseSummaryState.value.displayTextAr.isNotBlank()) return
    lastVerseLookupKey = lookupKey

    verseLookupJob?.cancel()
    verseLookupJob = viewModelScope.launch {
      val fallback = KhatmaCalculator.resolveSurahRangeFallback(
        startPage = wird.startPage,
        endPage = wird.endPage,
        surahs = surahs,
        hasPageMapping = hasMapping,
      )
      verseSummaryState.value = fallback

      val provider = verseEndpointsProvider ?: return@launch
      if (!hasMapping || surahs.isEmpty()) return@launch
      val (startPair, endPair) = withContext(Dispatchers.IO) {
        val startFirst = runCatching { provider(wird.startPage).first }.getOrNull()
        val endLast = runCatching { provider(wird.endPage).second }.getOrNull()
        startFirst to endLast
      }
      if (startPair != null || endPair != null) {
        verseSummaryState.value = KhatmaCalculator.formatExactVerseRange(
          startVerseKey = startPair,
          endVerseKey = endPair,
          startPage = wird.startPage,
          endPage = wird.endPage,
          surahs = surahs,
          hasPageMapping = hasMapping,
        )
      }
    }
  }

  fun createOrUpdateKhatma(
    durationDays: Int,
    startDateKey: String,
    startFromCurrentPosition: Boolean,
    reminderEnabled: Boolean,
    reminderPrayer: PrayerType,
    reminderDelayMinutes: Int,
  ) {
    val currentState = uiState.value
    val existing = currentState.activePlan
    val mushaf = activeMushafState.value
    val safeTotalPages = (existing?.totalPages ?: mushaf.totalPages).coerceAtLeast(1)

    val startPage = if (existing != null) {
      if (startFromCurrentPosition) {
        mushaf.currentPage.coerceIn(1, safeTotalPages)
      } else {
        existing.startPage.coerceIn(1, safeTotalPages)
      }
    } else {
      if (startFromCurrentPosition) {
        mushaf.currentPage.coerceIn(1, safeTotalPages)
      } else {
        1
      }
    }

    val completedUpTo = if (existing != null) {
      existing.completedUpToPage.coerceIn(startPage - 1, safeTotalPages)
    } else {
      (startPage - 1).coerceAtLeast(0)
    }

    val plan = if (existing != null) {
      existing.copy(
        startPage = startPage,
        completedUpToPage = completedUpTo,
        durationDays = durationDays.coerceIn(1, 365),
        startDateKey = startDateKey,
        anchorDateKey = startDateKey,
        anchorCompletedUpToPage = completedUpTo,
        reminderEnabled = reminderEnabled,
        reminderPrayer = if (reminderPrayer == PrayerType.SUNRISE) PrayerType.FAJR else reminderPrayer,
        reminderDelayMinutes = reminderDelayMinutes.coerceIn(0, 180),
      )
    } else {
      KhatmaPlan(
        mushafKey = mushaf.mushafKey,
        mushafId = mushaf.mushafId,
        mushafIsPdf = mushaf.mushafIsPdf,
        mushafLabel = mushaf.mushafLabel,
        totalPages = mushaf.totalPages.coerceAtLeast(1),
        startPage = startPage,
        completedUpToPage = completedUpTo,
        durationDays = durationDays.coerceIn(1, 365),
        startDateKey = startDateKey,
        anchorDateKey = startDateKey,
        anchorCompletedUpToPage = completedUpTo,
        reminderEnabled = reminderEnabled,
        reminderPrayer = if (reminderPrayer == PrayerType.SUNRISE) PrayerType.FAJR else reminderPrayer,
        reminderDelayMinutes = reminderDelayMinutes.coerceIn(0, 180),
      )
    }

    viewModelScope.launch {
      khatmaPreferences.savePlan(plan)
      syncReminderAlarms()
    }
  }

  fun markTodayWirdCompleted() {
    val state = uiState.value
    val plan = state.activePlan ?: return
    val wird = state.dailyWird ?: return
    if (wird.isCompletedToday && plan.completedUpToPage >= wird.endPage) return

    val todayKey = todayDateProvider()
    viewModelScope.launch {
      khatmaPreferences.markWirdCompleted(
        wirdStartPage = wird.startPage,
        wirdEndPage = wird.endPage,
        todayDateKey = todayKey,
      )
      syncReminderAlarms()
    }
  }

  fun onReaderPageVisited(
    mushafKey: String,
    page: Int,
    isReaderVisible: Boolean,
  ) {
    if (!isReaderVisible) return
    val state = uiState.value
    val plan = state.activePlan ?: return
    if (plan.isCompleted || plan.mushafKey != mushafKey) return
    val todayKey = todayDateProvider()
    val wird = KhatmaCalculator.computeDailyWird(plan, todayKey)
    if (wird.isCompletedToday || wird.isBeforeStartDate) return
    if (page >= wird.endPage && page >= wird.startPage) {
      val guardKey = "${plan.id}|$todayKey|${wird.endPage}"
      if (lastAutoCompletedKey == guardKey) return
      lastAutoCompletedKey = guardKey
      viewModelScope.launch {
        val updated = khatmaPreferences.markWirdCompleted(
          wirdStartPage = wird.startPage,
          wirdEndPage = wird.endPage,
          todayDateKey = todayKey,
        )
        if (updated != null) {
          lastAutoCompletedEndPageState.value = wird.endPage
          autoCompletedEventIdState.update { it + 1L }
          syncReminderAlarms()
        }
      }
    }
  }

  fun applyCatchUpSpread() {
    val todayKey = todayDateProvider()
    viewModelScope.launch {
      khatmaPreferences.applyCatchUpSpread(todayKey)
      syncReminderAlarms()
    }
  }

  fun applyCatchUpExtend() {
    val todayKey = todayDateProvider()
    viewModelScope.launch {
      khatmaPreferences.applyCatchUpExtend(todayKey)
      syncReminderAlarms()
    }
  }

  fun deleteActivePlan() {
    viewModelScope.launch {
      khatmaPreferences.deleteActivePlan()
      syncReminderAlarms()
    }
  }

  fun dismissCompletionCelebration() {
    viewModelScope.launch {
      khatmaPreferences.dismissCompletionCelebration()
    }
  }

  private suspend fun syncReminderAlarms() {
    withContext(Dispatchers.IO) {
      runCatching {
        val prayerPrefs = readerPreferences.readPrayerPreferencesOnce()
        val khatmaState = khatmaPreferences.readOnce()
        KhatmaReminderScheduler.sync(
          context = getApplication(),
          persistedPrayer = prayerPrefs,
          khatmaState = khatmaState,
        )
      }
    }
  }
}
