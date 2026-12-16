package com.example.viewmodel

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Typeface
import android.os.Build
import androidx.compose.runtime.Immutable
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.StartupStabilityManager
import com.example.data.downloads.DownloadNotificationHelper
import com.example.data.downloads.DownloadPreferences
import com.example.data.downloads.UnifiedDownloadExecutor
import com.example.data.downloads.UnifiedDownloadItem
import com.example.data.downloads.UnifiedDownloadKind
import com.example.data.downloads.UnifiedDownloadQueueStore
import com.example.data.downloads.UnifiedDownloadWorker
import com.example.data.downloads.UnifiedQueueSummary
import com.example.data.audio.AudioBatchUiSummary
import com.example.data.audio.AudioDownloadManager
import com.example.data.audio.AudioRepository
import com.example.data.audio.Mp3QuranRiwayaInfo
import com.example.data.audio.RecitationRange
import com.example.data.audio.ReciterMoshafStyle
import com.example.data.audio.ReciterStorageSummary
import com.example.data.audio.SurahTransferState
import com.example.data.audio.VerifiedReciter
import com.example.data.integrity.AssetHashStatus
import com.example.data.integrity.VerifiedDiskCache
import com.example.data.mutashabihat.MenuMutashabihatState
import com.example.data.mutashabihat.MutashabihatIndex
import com.example.data.mutashabihat.MutashabihatRepository
import com.example.data.mutashabihat.MutashabihatResult
import com.example.data.mutashabihat.MutashabihatUiState
import com.example.data.pdf.ColorsGuideParser
import com.example.data.pdf.PdfMushafEntry
import com.example.data.pdf.PdfMushafRepository
import com.example.data.pdf.PdfMushafTransferState
import com.example.data.pdf.PdfOpenSource
import com.example.data.pdf.PdfRendererBridge
import com.example.data.pdf.RiwayaColorGuideSection
import com.example.data.storage.LocalHotCacheManager
import com.example.data.storage.StorageCategory
import com.example.data.storage.StorageLocationManager
import com.example.data.storage.StorageSettingsUiState
import com.example.data.storage.StorageTarget
import com.example.data.storage.StorageUnavailableException
import com.example.data.prayer.AdhanSoundRepository
import com.example.data.prefs.AyahBookmark
import com.example.data.prefs.BackgroundTheme
import com.example.data.prefs.CachedGlobalFontSizes
import com.example.data.prefs.ExtendedPdfPageSizeMode
import com.example.data.prefs.PageViewMode
import com.example.data.prefs.PersistedReaderState
import com.example.data.prefs.ReaderPreferences
import com.example.data.prefs.SavedOtherRiwayaChoice
import com.example.data.quran.CreditSourceInfo
import com.example.data.quran.DownloadedTafsirEdition
import com.example.data.quran.GlobalFontSizingProgress
import com.example.data.quran.GlobalMushafFontSizer
import com.example.data.quran.JuzMeta
import com.example.data.quran.JuzQuarterMeta
import com.example.data.quran.MushafDownloadManager
import com.example.data.quran.MushafEdition
import com.example.data.quran.MushafItem
import com.example.data.quran.MushafOfflineSetupManager
import com.example.data.quran.MushafRegistry
import com.example.data.quran.MushafSetupState
import com.example.data.quran.PageFontManager
import com.example.data.quran.QuranRepository
import com.example.data.quran.QuranWordSearchNormalizer
import com.example.data.quran.QuranWordSearchResult
import com.example.data.quran.SurahMeta
import com.example.data.quran.TafsirCatalogUiState
import com.example.data.quran.TafsirDownloadState
import com.example.data.quran.TafsirEditionInfo
import com.example.data.quran.TafsirRegistryRepository
import com.example.data.quran.TajweedRenderPath
import com.example.data.quran.TajweedRuleInfo
import com.example.data.quran.VerseInsightsData
import com.example.data.quran.VerseInsightsRepository
import com.example.player.AudioMiniUiState
import com.example.player.AudioPlaybackUiState
import com.example.player.PlaybackController
import com.example.ui.components.MushafPageBitmapRenderer
import com.example.ui.components.PageRenderSpec
import com.example.ui.components.RenderedMushafPage
import com.example.update.AppUpdateManager
import com.example.update.AppUpdateState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.yield
import kotlin.math.roundToInt

@Immutable
sealed interface PageLoadState {
  @Immutable
  data object Loading : PageLoadState

  @Immutable
  data class Ready(
    val renderedPage: RenderedMushafPage,
    val effectiveDark: Boolean,
    val edition: MushafEdition,
  ) : PageLoadState

  @Immutable
  data class Error(val message: String) : PageLoadState
}

@Immutable
sealed interface VerseInsightsUiState {
  @Immutable
  data object Hidden : VerseInsightsUiState

  @Immutable
  data class Loading(val verseKey: String, val surahName: String, val ayahNumber: Int) : VerseInsightsUiState

  @Immutable
  data class Ready(
    val insights: VerseInsightsData,
    val surahName: String,
    val pageTypeface: Typeface?,
  ) : VerseInsightsUiState

  @Immutable
  data class Error(val verseKey: String, val message: String) : VerseInsightsUiState
}

data class ReaderUiState(
  val currentPage: Int = 1,
  val mushafEdition: MushafEdition = MushafEdition.MADINAH_1421,
  val isDarkMode: Boolean = false,
  val backgroundTheme: BackgroundTheme = BackgroundTheme.WHITE,
  val pageViewMode: PageViewMode = PageViewMode.AUTO,
  val extendedPdfPageSizeMode: ExtendedPdfPageSizeMode = ExtendedPdfPageSizeMode.FIT_WIDTH,
  val bookmarks: List<Int> = emptyList(),
  val ayahBookmarks: List<AyahBookmark> = emptyList(),
  val surahs: List<SurahMeta> = emptyList(),
  val juzs: List<JuzMeta> = emptyList(),
  val juzsLoading: Boolean = false,
  val juzQuarters: List<JuzQuarterMeta> = emptyList(),
  val juzQuartersLoading: Boolean = false,
  val primaryReciters: List<VerifiedReciter> = emptyList(),
  val additionalReciters: List<VerifiedReciter> = emptyList(),
  val recitersLoading: Boolean = true,
  val recitersError: String? = null,
  val tajweedRules: List<TajweedRuleInfo> = emptyList(),
  val colorsGuideSections: List<RiwayaColorGuideSection> = emptyList(),
  val colorsGuideLoading: Boolean = false,
  val colorsGuideError: String? = null,
  val credits: List<CreditSourceInfo> = emptyList(),
  val assetHashes: List<AssetHashStatus> = emptyList(),
  val selectedVerseKeys: List<String> = emptyList(),
  val lastSelectedVerseKey: String? = null,
  val metadataError: String? = null,
  val activeMushafIsPdf: Boolean = false,
  val activePdfMushafId: String? = null,
  val pdfMushafs: List<PdfMushafEntry> = emptyList(),
  val pdfManifestLoading: Boolean = false,
  val pdfManifestError: String? = null,
  val tajweedRenderPathLabel: String = TajweedRenderPath.QCF_V4_COLR.displayAr,
  val androidApiLevelText: String = "API ${Build.VERSION.SDK_INT} (Android ${Build.VERSION.RELEASE})",
  val recentPages: List<Int> = emptyList(),
  val tafsirFontSizeSp: Float = 18f,
  val isListeningOtherRiwaya: Boolean = false,
  val activeOtherRiwayaName: String? = null,
) {
  val activePdfEntry: PdfMushafEntry?
    get() {
      val activeId = ColorsGuideParser.normalizeId(activePdfMushafId)
      if (!activeMushafIsPdf || activeId.isEmpty()) return null
      return pdfMushafs.firstOrNull { ColorsGuideParser.normalizeId(it.id) == activeId }
    }

  val activeMushafTotalPages: Int
    get() = if (activeMushafIsPdf) {
      activePdfEntry?.pages?.coerceAtLeast(1) ?: 604
    } else {
      604
    }

  val suppressMadinahMetadataForActivePdf: Boolean
    get() = activeMushafIsPdf && activePdfEntry?.isExtendedQiraatMushaf == true

  val activeMushafHasPageToAyahMapping: Boolean
    get() = !activeMushafIsPdf || (!suppressMadinahMetadataForActivePdf && activePdfEntry?.pages == 604)

  val mushafHasOwnReciters: Boolean
    get() = !activeMushafIsPdf || (activePdfEntry?.apiRiwayaIds?.isNotEmpty() == true) || primaryReciters.isNotEmpty()

  val activePageNumberOffset: Int
    get() = if (activeMushafIsPdf) activePdfEntry?.effectivePageNumberOffset ?: 0 else 0

  val hideIndexSurahList: Boolean
    get() = suppressMadinahMetadataForActivePdf && activePdfEntry?.hasValidSurahStartPages() != true

  val effectiveIndexSurahs: List<SurahMeta>
    get() = when {
      !suppressMadinahMetadataForActivePdf -> surahs
      hideIndexSurahList -> emptyList()
      else -> {
        val entry = activePdfEntry ?: return emptyList()
        surahs.map { s ->
          s.copy(startPage = entry.surahStartPageOrNull(s.id) ?: 1)
        }
      }
    }
}

@Immutable
data class QuranWordSearchUiState(
  val query: String = "",
  val isSubstringMode: Boolean = false,
  val isFullResultsMode: Boolean = false,
  val isLoading: Boolean = false,
  val isIndexWarming: Boolean = false,
  val errorMessage: String? = null,
  val result: QuranWordSearchResult? = null,
  val collapsedSurahIds: Set<Int> = emptySet(),
  val visibleResultLimit: Int = 40,
)

@Immutable
data class DownloadableRecitersUiState(
  val reciters: List<VerifiedReciter> = emptyList(),
  val isLoading: Boolean = false,
  val errorMessage: String? = null,
)

@Immutable
data class OtherRiwayaChooserUiState(
  val isVisible: Boolean = false,
  val availableRiwayat: List<Mp3QuranRiwayaInfo> = emptyList(),
  val riwayatLoading: Boolean = false,
  val riwayatError: String? = null,
  val selectedRiwaya: Mp3QuranRiwayaInfo? = null,
  val reciters: List<VerifiedReciter> = emptyList(),
  val recitersLoading: Boolean = false,
  val recitersError: String? = null,
)

class QabasatViewModel(application: Application) : AndroidViewModel(application) {
  companion object {
    private const val SINGLE_PAGE_CACHE_LIMIT = 8
    private const val TWO_PAGE_CACHE_LIMIT = 12
  }

  private val diskCache = VerifiedDiskCache(application)
  private val fontManager = PageFontManager(diskCache)
  private val quranRepository = QuranRepository(application, diskCache, fontManager)
  private val mutashabihatRepository = MutashabihatRepository(application, diskCache)
  private val verseInsightsRepository = VerseInsightsRepository(diskCache)
  private val audioRepository = AudioRepository(application, diskCache)
  private val audioDownloadManager = AudioDownloadManager.getInstance(application)
  private val audioCacheManager = audioDownloadManager.cacheManager
  private val storageLocationManager = StorageLocationManager.getInstance(application)
  private val localHotCacheManager = LocalHotCacheManager.getInstance(application)
  private val unifiedDownloadQueueStore = UnifiedDownloadQueueStore.getInstance(application)
  private val downloadPreferences = DownloadPreferences.getInstance(application)
  val unifiedDownloadItems: StateFlow<List<UnifiedDownloadItem>> = unifiedDownloadQueueStore.itemsState
  val unifiedQueueSummary: StateFlow<UnifiedQueueSummary> = unifiedDownloadQueueStore.summaryState
  val allowMobileDataDownloadsState: StateFlow<Boolean> = downloadPreferences.allowMobileDataDownloads
  val storageState: StateFlow<StorageSettingsUiState> = storageLocationManager.state
  val hotCacheUsageBytes: StateFlow<Long> = localHotCacheManager.usageBytes

  private val preferences = ReaderPreferences(application)
  private val pageBitmapRenderer = MushafPageBitmapRenderer(application)
  private val globalFontSizer = GlobalMushafFontSizer(quranRepository, fontManager, pageBitmapRenderer)
  private val pdfMushafRepository = PdfMushafRepository(
    context = application,
    scope = viewModelScope,
    storageManager = storageLocationManager,
  )
  private val pdfRendererBridge = PdfRendererBridge(
    context = application,
    storageManager = storageLocationManager,
  )
  private val tafsirRegistryRepository = TafsirRegistryRepository(
    context = application,
    scope = viewModelScope,
    storageManager = storageLocationManager,
  )

  val playbackController = PlaybackController(
    context = application,
    audioRepository = audioRepository,
    audioCacheManager = audioCacheManager,
    preferences = preferences,
    scope = viewModelScope,
  )

  private val appUpdateManager = AppUpdateManager(
    context = application,
    scope = viewModelScope,
  )
  private val setupManager = MushafOfflineSetupManager(
    diskCache = diskCache,
    quranRepository = quranRepository,
    fontManager = fontManager,
    scope = viewModelScope,
    context = application,
  )

  val mushafDownloadManager = MushafDownloadManager(
    diskCache = diskCache,
    quranRepository = quranRepository,
    fontManager = fontManager,
    scope = viewModelScope,
    storageManager = storageLocationManager,
    appContext = application,
  )

  val tafsirCatalogState: StateFlow<TafsirCatalogUiState> = tafsirRegistryRepository.catalogState
  val tafsirDownloadStates: StateFlow<Map<String, TafsirDownloadState>> = tafsirRegistryRepository.downloadStates
  val checkedTafsirEditionIdsState: StateFlow<Set<String>> = preferences.stateFlow
    .map { it.checkedTafsirEditionIds }
    .distinctUntilChanged()
    .stateIn(viewModelScope, SharingStarted.Eagerly, emptySet())

  val downloadedMushafIdsState: StateFlow<Set<String>> = preferences.stateFlow
    .map { it.downloadedMushafIds }
    .distinctUntilChanged()
    .stateIn(viewModelScope, SharingStarted.Eagerly, emptySet())

  val activeMushafIdState: StateFlow<String> = preferences.stateFlow
    .map { it.activeMushafId }
    .distinctUntilChanged()
    .stateIn(viewModelScope, SharingStarted.Eagerly, "madinah_1421")

  val betaChannelEnabledState: StateFlow<Boolean> = preferences.stateFlow
    .map { it.betaChannelEnabled }
    .distinctUntilChanged()
    .stateIn(viewModelScope, SharingStarted.Eagerly, false)

  val betaChannelUnlockedState: StateFlow<Boolean> = preferences.stateFlow
    .map { it.betaChannelUnlocked || it.betaChannelEnabled }
    .distinctUntilChanged()
    .stateIn(viewModelScope, SharingStarted.Eagerly, false)

  val activeMushafIsPdfState: StateFlow<Boolean> = preferences.stateFlow
    .map { it.activeMushafIsPdf }
    .distinctUntilChanged()
    .stateIn(viewModelScope, SharingStarted.Eagerly, false)

  val hasPromptedNotificationPermissionState: StateFlow<Boolean?> = preferences.stateFlow
    .map<_, Boolean?> { it.hasPromptedNotificationPermission }
    .distinctUntilChanged()
    .stateIn(viewModelScope, SharingStarted.Eagerly, null)

  val hotCacheMaxBytesState: StateFlow<Long> = preferences.stateFlow
    .map { it.hotCacheMaxBytes }
    .distinctUntilChanged()
    .stateIn(viewModelScope, SharingStarted.Eagerly, ReaderPreferences.HOT_CACHE_1_GB)

  val pdfTransferStates: StateFlow<Map<String, PdfMushafTransferState>> = pdfMushafRepository.transferStates
  val offlinePdfIds: StateFlow<Set<String>> = pdfMushafRepository.offlineDownloadedIds
  val localOrCachedPdfIds: StateFlow<Set<String>> = pdfMushafRepository.localOrCachedIds

  val setupState: StateFlow<MushafSetupState> = setupManager.state

  private val _uiState = MutableStateFlow(ReaderUiState())
  val uiState: StateFlow<ReaderUiState> = _uiState.asStateFlow()

  // Isolated page states so adjacent page loading & LRU eviction never recompose root/chrome/index
  private val _pagesState = MutableStateFlow<Map<Int, PageLoadState>>(emptyMap())
  val pagesState: StateFlow<Map<Int, PageLoadState>> = _pagesState.asStateFlow()

  // Isolated verse insights state so opening/loading tafsir never recomposes the Mushaf pager
  private val _verseInsightsState = MutableStateFlow<VerseInsightsUiState>(VerseInsightsUiState.Hidden)
  val verseInsightsState: StateFlow<VerseInsightsUiState> = _verseInsightsState.asStateFlow()

  // Isolated Mutashabihat state built lazily on first open
  private val _mutashabihatState = MutableStateFlow<MutashabihatUiState>(MutashabihatUiState.Hidden)
  val mutashabihatState: StateFlow<MutashabihatUiState> = _mutashabihatState.asStateFlow()

  private val _menuMutashabihatState = MutableStateFlow<MenuMutashabihatState>(MenuMutashabihatState.Hidden)
  val menuMutashabihatState: StateFlow<MenuMutashabihatState> = _menuMutashabihatState.asStateFlow()

  val tafsirFontSizeSpState: StateFlow<Float> = preferences.stateFlow
    .map { it.tafsirFontSizeSp }
    .distinctUntilChanged()
    .stateIn(viewModelScope, SharingStarted.Eagerly, 18f)

  // Isolated word search state so typing/scrolling search results never recomposes reader/chrome
  private val _wordSearchState = MutableStateFlow(QuranWordSearchUiState())
  val wordSearchState: StateFlow<QuranWordSearchUiState> = _wordSearchState.asStateFlow()

  private val _fontSizingProgress = MutableStateFlow<GlobalFontSizingProgress?>(null)
  val fontSizingProgress: StateFlow<GlobalFontSizingProgress?> = _fontSizingProgress.asStateFlow()

  val themeStateFlow: StateFlow<Pair<BackgroundTheme, Boolean>> = _uiState
    .map { it.backgroundTheme to it.isDarkMode }
    .distinctUntilChanged()
    .stateIn(viewModelScope, SharingStarted.Eagerly, BackgroundTheme.WHITE to false)

  val selectedVerseKeysFlow: StateFlow<Set<String>> = _uiState
    .map { it.selectedVerseKeys.toSet() }
    .distinctUntilChanged()
    .stateIn(viewModelScope, SharingStarted.Eagerly, emptySet())

  private val versePageHints = java.util.concurrent.ConcurrentHashMap<String, Int>()
  private val verseCodeV2Hints = java.util.concurrent.ConcurrentHashMap<String, String>()

  val updateState: StateFlow<AppUpdateState> = appUpdateManager.state
  val audioState: StateFlow<AudioPlaybackUiState> = playbackController.uiState

  // Isolated audio slices so frequent positionMs ticks never recompose Mushaf pages, Index, or MiniBar
  val activePlayingVerseKeyFlow: StateFlow<String?> = playbackController.uiState
    .map { it.activePlayingVerseKey }
    .distinctUntilChanged()
    .stateIn(viewModelScope, SharingStarted.Eagerly, null)

  val isAudioPlayingFlow: StateFlow<Boolean> = playbackController.uiState
    .map { it.isPlaying }
    .distinctUntilChanged()
    .stateIn(viewModelScope, SharingStarted.Eagerly, false)

  val isAudioSessionActiveFlow: StateFlow<Boolean> = playbackController.uiState
    .map { it.isPlaying || it.isBuffering || it.durationMs > 0L || it.activePlayingVerseKey != null }
    .distinctUntilChanged()
    .stateIn(viewModelScope, SharingStarted.Eagerly, false)

  val miniAudioStateFlow: StateFlow<AudioMiniUiState> = playbackController.uiState
    .map { s ->
      AudioMiniUiState(
        isActive = s.isPlaying || s.isBuffering || s.durationMs > 0L || s.activePlayingVerseKey != null,
        isPlaying = s.isPlaying,
        isBuffering = s.isBuffering,
        currentSurahId = s.currentSurahId,
        currentSurahName = s.currentSurahName,
        reciterName = s.currentReciter?.displayName ?: "اختر القارئ",
      )
    }
    .distinctUntilChanged()
    .stateIn(viewModelScope, SharingStarted.Eagerly, AudioMiniUiState())

  val activeReciterFlow: StateFlow<VerifiedReciter?> = playbackController.uiState
    .map { it.currentReciter }
    .distinctUntilChanged()
    .stateIn(viewModelScope, SharingStarted.Eagerly, null)

  val downloadedAudioKeys: StateFlow<Set<String>> = audioCacheManager.downloadedKeys
  val audioDownloadProgress: StateFlow<Map<String, Float>> = audioCacheManager.downloadProgress
  val audioTransferStates: StateFlow<Map<String, SurahTransferState>> = audioDownloadManager.transferStates
  val audioReciterSummaries: StateFlow<Map<String, ReciterStorageSummary>> = audioDownloadManager.reciterSummaries
  val audioBatchSummary: StateFlow<AudioBatchUiSummary> = audioDownloadManager.batchSummary

  private val _downloadableRecitersState = MutableStateFlow(DownloadableRecitersUiState())
  val downloadableRecitersState: StateFlow<DownloadableRecitersUiState> = _downloadableRecitersState.asStateFlow()
  private var downloadableRecitersJob: Job? = null

  private val _otherRiwayaChooserState = MutableStateFlow(OtherRiwayaChooserUiState())
  val otherRiwayaChooserState: StateFlow<OtherRiwayaChooserUiState> = _otherRiwayaChooserState.asStateFlow()
  private var otherRiwayatJob: Job? = null
  private var otherRiwayaRecitersJob: Job? = null

  private val pageJobs = mutableMapOf<Int, Job>()
  private val pageJobVisiblePriority = mutableMapOf<Int, Boolean>()
  private val pageLruOrder = ArrayDeque<Int>()
  private var prefetchJob: Job? = null
  @Volatile
  private var activeRenderSpec = PageRenderSpec()
  @Volatile
  private var cachedSurahsById: Map<Int, SurahMeta> = emptyMap()
  private var measuredWidthPx: Int = 0
  private var measuredHeightPx: Int = 0
  private var measuredDensity: Float = 0f
  private var measuredFontScale: Float = 1f
  private var measuredIsTwoPageMode: Boolean = false
  private val activePdfFileKeys = java.util.concurrent.ConcurrentHashMap<String, String>()
  private val globalFontSizeCache = java.util.concurrent.ConcurrentHashMap<String, CachedGlobalFontSizes>()
  private val fontSizingFailedKeys = java.util.Collections.synchronizedSet(HashSet<String>())
  private var fontSizingJob: Job? = null
  private var activeFontSizingKey: String? = null
  private var searchJob: Job? = null
  private var indexWarmupJob: Job? = null
  private var hasReaderActivated: Boolean = false
  private var juzsLoaded: Boolean = false
  private var juzsJob: Job? = null
  private var juzQuartersLoaded: Boolean = false
  private var juzQuartersJob: Job? = null
  private var tajweedLegendLoaded: Boolean = false
  private var tajweedLegendJob: Job? = null
  private var colorsGuideLoaded: Boolean = false
  private var colorsGuideJob: Job? = null
  private var creditsLoaded: Boolean = false
  private var creditsJob: Job? = null
  private var recitersJob: Job? = null
  private var pdfManifestJob: Job? = null
  private var bootstrapJob: Job? = null
  private var hasAttemptedManifestNetworkRefresh: Boolean = false

  init {
    bootstrap()
    viewModelScope.launch {
      localHotCacheManager.refreshUsageAsync()
      hotCacheMaxBytesState.collect { maxBytes ->
        localHotCacheManager.setMaxBytes(maxBytes)
      }
    }
    viewModelScope.launch {
      unifiedDownloadQueueStore.completedEvents.collect { completed ->
        when (completed.kind) {
          UnifiedDownloadKind.TAFSIR -> tafsirRegistryRepository.refreshLocalDownloadsSnapshot()
          UnifiedDownloadKind.RECITER, UnifiedDownloadKind.AUDIO_SURAH ->
            audioCacheManager.refreshDownloadedKeys(force = true)
          UnifiedDownloadKind.PDF_MUSHAF -> pdfMushafRepository.refreshOfflineDownloadedIds()
          UnifiedDownloadKind.TEXT_MUSHAF -> Unit
          UnifiedDownloadKind.ADHAN_AUDIO, UnifiedDownloadKind.ADHAN_BACKGROUND -> Unit
        }
      }
    }
  }

  private fun ensurePlaybackConnected() {
    playbackController.connect(
      onSurahEnded = { playbackController.nextSurah() },
      onActiveVerseChanged = { verseKey ->
        if (verseKey != null) {
          followPlayingVersePage(verseKey)
        }
      },
      onAutoDownloadSurah = { reciter, surahId, preferredUrl ->
        val url = preferredUrl ?: audioRepository.buildSurahMp3Url(reciter, surahId)
        if (!url.isNullOrBlank()) {
          val surahName = cachedSurahsById[surahId]?.nameArabic
            ?: _uiState.value.surahs.firstOrNull { it.id == surahId }?.nameArabic.orEmpty()
          audioDownloadManager.enqueueAutoDownloadOnPlay(
            reciter = reciter,
            surahId = surahId,
            surahName = surahName,
            url = url,
          )
        }
      },
    )
  }

  private fun followPlayingVersePage(verseKey: String) {
    if (!_uiState.value.activeMushafHasPageToAyahMapping) return
    val pagesMap = _pagesState.value
    val currentPageNum = _uiState.value.currentPage
    val loadedCurrent = pagesMap[currentPageNum]
    if (loadedCurrent is PageLoadState.Ready &&
      loadedCurrent.renderedPage.verseHighlightRects.containsKey(verseKey)
    ) {
      return
    }
    val cachedTargetPage = pagesMap.entries.firstOrNull { (_, state) ->
      state is PageLoadState.Ready && state.renderedPage.verseHighlightRects.containsKey(verseKey)
    }?.key
    if (cachedTargetPage != null && cachedTargetPage != currentPageNum) {
      jumpToPage(cachedTargetPage)
      return
    }
    viewModelScope.launch {
      val page = quranRepository.getVersePageNumber(verseKey)
      if (page != null && page != _uiState.value.currentPage && _uiState.value.activeMushafHasPageToAyahMapping) {
        jumpToPage(page)
      }
    }
  }

  private fun computeGlobalFontCacheKey(spec: PageRenderSpec): Pair<String, Boolean>? {
    if (spec.isPdfMode || !spec.isValid) return null
    val needsTagFallback =
      spec.edition == MushafEdition.TAJWEED_V4 &&
        fontManager.currentTajweedRenderPathOrDefault() != TajweedRenderPath.QCF_V4_COLR
    val sizingEdition = if (spec.edition == MushafEdition.TAJWEED_V4 && !needsTagFallback) {
      MushafEdition.MADINAH_1421
    } else {
      spec.edition
    }
    val fontVersion = fontManager.fontVersionFor(sizingEdition, needsTagFallback)
    val metrics = pageBitmapRenderer.computeTextBodyMetrics(spec)
    val key = GlobalMushafFontSizer.buildCacheKey(
      edition = sizingEdition,
      fontVersion = fontVersion,
      layoutVersion = QuranRepository.LAYOUT_CACHE_VERSION,
      safeWidthPx = metrics.safeWidthPx,
      bodySlotHeightPx = metrics.bodySlotHeightPx,
      spec = spec,
    )
    return key to needsTagFallback
  }

  private fun rebuildRenderSpec(): PageRenderSpec {
    val st = _uiState.value
    val pdfId = if (st.activeMushafIsPdf) st.activePdfMushafId else null
    val isExtDirect = st.suppressMadinahMetadataForActivePdf
    val baseSpec = PageRenderSpec(
      widthPx = measuredWidthPx,
      heightPx = measuredHeightPx,
      density = measuredDensity,
      fontScale = measuredFontScale,
      edition = st.mushafEdition,
      isDarkTheme = st.isDarkMode,
      backgroundTheme = st.backgroundTheme,
      isTwoPageMode = if (isExtDirect) false else measuredIsTwoPageMode,
      pdfMushafId = pdfId,
      pdfFileKey = pdfId?.let { activePdfFileKeys[it] },
      hideHeaderMetadata = isExtDirect,
      pageNumberOffset = st.activePageNumberOffset,
      isExtendedDirectPdf = isExtDirect,
      extendedPdfPageSizeMode = if (isExtDirect) st.extendedPdfPageSizeMode else ExtendedPdfPageSizeMode.FIT_WIDTH,
    )
    val cacheKey = computeGlobalFontCacheKey(baseSpec)?.first ?: return baseSpec
    val cachedSizes = globalFontSizeCache[cacheKey] ?: return baseSpec
    return baseSpec.copy(
      globalIntroFontSp = cachedSizes.introSp,
      globalBodyFontSp = cachedSizes.bodySp,
    )
  }

  fun updatePageRenderSpec(
    widthPx: Int,
    heightPx: Int,
    density: Float,
    fontScale: Float,
    isTwoPageMode: Boolean = false,
  ) {
    if (widthPx <= 32 || heightPx <= 32 || density <= 0f) return
    val sizeChanged = widthPx != measuredWidthPx ||
      heightPx != measuredHeightPx ||
      density != measuredDensity ||
      fontScale != measuredFontScale ||
      isTwoPageMode != measuredIsTwoPageMode
    if (!sizeChanged && activeRenderSpec.isValid) return

    measuredWidthPx = widthPx
    measuredHeightPx = heightPx
    measuredDensity = density
    measuredFontScale = fontScale
    measuredIsTwoPageMode = isTwoPageMode

    val nextSpec = rebuildRenderSpec()
    if (nextSpec == activeRenderSpec) return
    onRenderSpecUpdated(nextSpec)
  }

  private fun onRenderSpecUpdated(nextSpec: PageRenderSpec) {
    activeRenderSpec = nextSpec
    clearCachedPages()
    _pagesState.value = emptyMap()
    if (hasReaderActivated && nextSpec.isValid) {
      loadPageWindow(_uiState.value.currentPage, nextSpec)
    }
    ensureGlobalFontSizesIfNeeded(nextSpec)
  }

  private fun ensureGlobalFontSizesIfNeeded(spec: PageRenderSpec) {
    if (spec.isPdfMode || !spec.isValid) {
      if (fontSizingJob?.isActive == true) {
        fontSizingJob?.cancel()
        fontSizingJob = null
        activeFontSizingKey = null
        _fontSizingProgress.value = null
      }
      return
    }
    if (spec.globalIntroFontSp != null && spec.globalBodyFontSp != null) {
      if (fontSizingJob?.isActive == true) {
        fontSizingJob?.cancel()
        fontSizingJob = null
        activeFontSizingKey = null
      }
      _fontSizingProgress.value = null
      return
    }
    val keyPair = computeGlobalFontCacheKey(spec) ?: return
    val (cacheKey, needsTagFallback) = keyPair
    globalFontSizeCache[cacheKey]?.let {
      val upgraded = rebuildRenderSpec()
      if (upgraded != activeRenderSpec && upgraded.globalIntroFontSp != null && upgraded.globalBodyFontSp != null) {
        onRenderSpecUpdated(upgraded)
      }
      return
    }
    if (fontSizingFailedKeys.contains(cacheKey)) return
    if (activeFontSizingKey == cacheKey && fontSizingJob?.isActive == true) return

    fontSizingJob?.cancel()
    activeFontSizingKey = cacheKey
    val mushafId = MushafRegistry.getByEdition(spec.edition).id
    val sizingEdition = if (spec.edition == MushafEdition.TAJWEED_V4 && !needsTagFallback) {
      MushafEdition.MADINAH_1421
    } else {
      spec.edition
    }
    val sizingSpec = if (sizingEdition == spec.edition) spec else spec.copy(edition = sizingEdition)
    val fontVersion = fontManager.fontVersionFor(sizingEdition, needsTagFallback)
    fontSizingJob = viewModelScope.launch {
      _fontSizingProgress.value = GlobalFontSizingProgress(
        mushafId = mushafId,
        completedPages = 0,
        totalPages = 604,
      )
      try {
        val result = globalFontSizer.computeGlobalFontSizes(
          spec = sizingSpec,
          usesTagFallbackTajweed = needsTagFallback,
          fontVersion = fontVersion,
          onProgress = { completed, total ->
            if (activeFontSizingKey == cacheKey) {
              _fontSizingProgress.value = GlobalFontSizingProgress(
                mushafId = mushafId,
                completedPages = completed,
                totalPages = total,
              )
            }
          },
        )
        if (result.measuredPagesCount > 0 && result.allPagesMeasured) {
          val entry = CachedGlobalFontSizes(introSp = result.introSp, bodySp = result.bodySp)
          globalFontSizeCache[cacheKey] = entry
          preferences.saveGlobalFontSizes(cacheKey, result.introSp, result.bodySp)
          val updatedSpec = rebuildRenderSpec()
          if (updatedSpec != activeRenderSpec && computeGlobalFontCacheKey(updatedSpec)?.first == cacheKey) {
            onRenderSpecUpdated(updatedSpec)
          }
        } else {
          fontSizingFailedKeys.add(cacheKey)
        }
      } catch (e: CancellationException) {
        throw e
      } catch (_: Exception) {
        fontSizingFailedKeys.add(cacheKey)
      } finally {
        if (activeFontSizingKey == cacheKey) {
          activeFontSizingKey = null
          _fontSizingProgress.value = null
        }
      }
    }
  }

  private fun bootstrap() {
    bootstrapJob = viewModelScope.launch {
      StartupStabilityManager.setStage(getApplication(), StartupStabilityManager.STAGE_DATASTORE)
      preferences.clearDerivedPreferencesIfRequested(getApplication())
      val saved: PersistedReaderState = preferences.stateFlow.first()
      StartupStabilityManager.setStage(getApplication(), StartupStabilityManager.STAGE_REPOSITORY)
      val cachedManifest = runCatching { pdfMushafRepository.readCachedManifestOrEmpty() }.getOrDefault(emptyList())
      val cachedGuide = runCatching { pdfMushafRepository.readCachedColorsGuideOrNull() }.getOrNull()
      val orderedCachedSections = if (cachedGuide != null) {
        runCatching { ColorsGuideParser.orderSectionsByManifest(cachedGuide.riwayat, cachedManifest) }.getOrDefault(emptyList())
      } else {
        emptyList()
      }

      if (saved.layoutCacheVersion < QuranRepository.LAYOUT_CACHE_VERSION) {
        quranRepository.clearInMemoryPageCache()
        pageBitmapRenderer.clearAll()
        globalFontSizeCache.clear()
        fontSizingFailedKeys.clear()
        preferences.clearGlobalFontSizes()
        preferences.setLayoutCacheVersion(QuranRepository.LAYOUT_CACHE_VERSION)
      } else {
        globalFontSizeCache.putAll(saved.globalFontSizes)
      }

      val bootTotalPages = if (saved.activeMushafIsPdf) {
        val normActivePdfId = ColorsGuideParser.normalizeId(saved.activePdfMushafId)
        cachedManifest.firstOrNull { ColorsGuideParser.normalizeId(it.id) == normActivePdfId }
          ?.pages
          ?.coerceAtLeast(1)
          ?: 604
      } else {
        604
      }

      _uiState.update {
        it.copy(
          currentPage = saved.lastPage.coerceIn(1, bootTotalPages),
          mushafEdition = saved.mushafEdition,
          isDarkMode = saved.isDarkMode,
          backgroundTheme = saved.backgroundTheme,
          pageViewMode = saved.pageViewMode,
          extendedPdfPageSizeMode = saved.extendedPdfPageSizeMode,
          bookmarks = saved.bookmarks,
          ayahBookmarks = saved.ayahBookmarks,
          recentPages = saved.recentPages,
          tafsirFontSizeSp = saved.tafsirFontSizeSp,
          activeMushafIsPdf = saved.activeMushafIsPdf,
          activePdfMushafId = saved.activePdfMushafId,
          pdfMushafs = cachedManifest,
          colorsGuideSections = orderedCachedSections,
          tajweedRenderPathLabel = fontManager.currentTajweedRenderPathOrDefault().displayAr,
        )
      }
      val bootSpec = rebuildRenderSpec()
      if (bootSpec != activeRenderSpec) {
        onRenderSpecUpdated(bootSpec)
      } else {
        activeRenderSpec = bootSpec
        ensureGlobalFontSizesIfNeeded(bootSpec)
      }

      // Probe real COLRv1/COLR color support in background without blocking startup
      viewModelScope.launch {
        val detectedPath = fontManager.resolveTajweedRenderPath(allowNetworkFetch = true)
        _uiState.update { it.copy(tajweedRenderPathLabel = detectedPath.displayAr) }
        val stNow = _uiState.value
        if (!stNow.activeMushafIsPdf && stNow.mushafEdition == MushafEdition.TAJWEED_V4) {
          val refreshedSpec = rebuildRenderSpec()
          if (refreshedSpec != activeRenderSpec || detectedPath != TajweedRenderPath.QCF_V4_COLR) {
            onRenderSpecUpdated(refreshedSpec)
          }
        }
      }

      launch {
        preferences.stateFlow.collect { pref ->
          for ((k, v) in pref.globalFontSizes) {
            globalFontSizeCache.putIfAbsent(k, v)
          }
          val prev = _uiState.value
          val themeOrSizeChanged = (prev.isDarkMode != pref.isDarkMode) ||
            (prev.backgroundTheme != pref.backgroundTheme) ||
            (prev.extendedPdfPageSizeMode != pref.extendedPdfPageSizeMode)
          _uiState.update {
            it.copy(
              bookmarks = pref.bookmarks,
              ayahBookmarks = pref.ayahBookmarks,
              recentPages = pref.recentPages,
              tafsirFontSizeSp = pref.tafsirFontSizeSp,
              isDarkMode = pref.isDarkMode,
              backgroundTheme = pref.backgroundTheme,
              pageViewMode = pref.pageViewMode,
              extendedPdfPageSizeMode = pref.extendedPdfPageSizeMode,
            )
          }
          if (themeOrSizeChanged) {
            val nextSpec = rebuildRenderSpec()
            if (nextSpec != activeRenderSpec) {
              onRenderSpecUpdated(nextSpec)
            }
          }
        }
      }

      finishPostSetupBootstrap(saved)
    }
  }

  private suspend fun finishPostSetupBootstrap(saved: PersistedReaderState) {
    // First screen only needs Surah index; defer playback binding, downloaded keys scan & reciters until after first draw.
    val surahsRes = quranRepository.getSurahs()
    val surahs = surahsRes.getOrDefault(emptyList())
    if (surahs.isNotEmpty()) {
      cachedSurahsById = surahs.associateBy { it.id }
    }

    _uiState.update {
      it.copy(
        surahs = surahs,
        metadataError = if (surahsRes.isFailure) "تعذر تحميل بيانات السور" else null,
      )
    }

    // Yield so Compose can commit the first frame of the Surah index before background init runs.
    yield()

    if (surahs.isNotEmpty()) {
      playbackController.updateSurahNames(surahs.associate { it.id to it.nameArabic })
    }
    ensurePlaybackConnected()
    viewModelScope.launch {
      storageLocationManager.refreshHealthAndVolumes()
      pdfMushafRepository.refreshOfflineDownloadedIds()
      audioCacheManager.refreshDownloadedKeys()
    }

    // Always re-fetch manifest.json and colors_guide.json when the app opens (with offline cache fallback)
    // so new mushafs/fields are never hidden behind a stale cached copy.
    viewModelScope.launch {
      val currentList = _uiState.value.pdfMushafs
      if (currentList.isNotEmpty()) {
        pruneAndRedownloadStalePdfFiles(currentList)
      }
      coroutineScope {
        val manifestDeferred = async { pdfMushafRepository.fetchManifest(forceRefresh = true) }
        val guideDeferred = async { pdfMushafRepository.fetchColorsGuide() }

        val manifestRes = manifestDeferred.await()
        val guideRes = guideDeferred.await()

        manifestRes.onSuccess { list ->
          hasAttemptedManifestNetworkRefresh = true
          var clampedAfterManifest: Int? = null
          var updatedTotalPages = 604
          _uiState.update { st ->
            val updatedState = st.copy(
              pdfMushafs = list,
              pdfManifestError = null,
              colorsGuideSections = ColorsGuideParser.orderSectionsByManifest(
                sections = st.colorsGuideSections,
                manifest = list,
              ),
            )
            val totalPages = updatedState.activeMushafTotalPages
            updatedTotalPages = totalPages
            val clamped = updatedState.currentPage.coerceIn(1, totalPages)
            if (clamped != updatedState.currentPage) {
              clampedAfterManifest = clamped
            }
            updatedState.copy(currentPage = clamped)
          }
          clampedAfterManifest?.let { clamped ->
            preferences.saveLastPage(clamped, updatedTotalPages)
          }
          val refreshedSpec = rebuildRenderSpec()
          if (refreshedSpec != activeRenderSpec) {
            onRenderSpecUpdated(refreshedSpec)
          }
          pruneAndRedownloadStalePdfFiles(list)
        }

        guideRes.onSuccess { guide ->
          colorsGuideLoaded = true
          _uiState.update { st ->
            val ordered = ColorsGuideParser.orderSectionsByManifest(guide.riwayat, st.pdfMushafs)
            st.copy(
              colorsGuideSections = ordered,
              colorsGuideError = null,
            )
          }
        }
      }
    }

    loadReciters(saved)
    appUpdateManager.checkForUpdatesInBackground(saved.betaChannelEnabled)
  }

  fun startMushafDownload(item: MushafItem) {
    mushafDownloadManager.startDownload(item) {
      fontSizingFailedKeys.clear()
      if (_uiState.value.surahs.isEmpty()) {
        quranRepository.getSurahs().onSuccess { surahs ->
          if (surahs.isNotEmpty()) {
            cachedSurahsById = surahs.associateBy { it.id }
            playbackController.updateSurahNames(surahs.associate { it.id to it.nameArabic })
            _uiState.update { it.copy(surahs = surahs, metadataError = null) }
          }
        }
      }
      preferences.addDownloadedMushaf(item.id)
      preferences.setActiveTextMushaf(item.id, item.edition)
      val wasPdf = _uiState.value.activeMushafIsPdf
      val prevEdition = _uiState.value.mushafEdition
      _uiState.update {
        it.copy(
          mushafEdition = item.edition,
          activeMushafIsPdf = false,
          currentPage = it.currentPage.coerceIn(1, 604),
        )
      }
      val nextSpec = rebuildRenderSpec()
      onRenderSpecUpdated(nextSpec)
      if (wasPdf || prevEdition != item.edition) {
        reloadRecitersForCurrentState(forceRefresh = false)
      }
      com.example.widget.PrayerWidgetUpdater.requestRefresh(getApplication())
    }
  }

  fun cancelMushafDownload(id: String) {
    mushafDownloadManager.cancelDownload(id)
  }

  fun markNotificationPermissionPrompted() {
    viewModelScope.launch {
      preferences.markNotificationPermissionPrompted()
    }
  }

  fun selectActiveMushaf(id: String) {
    val item = MushafRegistry.getById(id)
    viewModelScope.launch {
      fontSizingFailedKeys.clear()
      val wasPdf = _uiState.value.activeMushafIsPdf
      val prevEdition = _uiState.value.mushafEdition
      preferences.setActiveTextMushaf(item.id, item.edition)
      _uiState.update {
        it.copy(
          mushafEdition = item.edition,
          activeMushafIsPdf = false,
          currentPage = it.currentPage.coerceIn(1, 604),
        )
      }
      val nextSpec = rebuildRenderSpec()
      onRenderSpecUpdated(nextSpec)
      if (wasPdf || prevEdition != item.edition) {
        reloadRecitersForCurrentState(forceRefresh = false)
      }
      com.example.widget.PrayerWidgetUpdater.requestRefresh(getApplication())
    }
  }

  fun removeMushaf(id: String) {
    viewModelScope.launch {
      val downloaded = preferences.stateFlow.first().downloadedMushafIds
      if (downloaded.size <= 1 || !downloaded.contains(id)) return@launch

      preferences.removeDownloadedMushaf(id)
      if (id == "tajweed_v4") {
        diskCache.deleteTajweedCacheFiles()
        mushafDownloadManager.resetState("tajweed_v4")
      }
      val persistedAfter = preferences.stateFlow.first()
      val nextItem = MushafRegistry.getById(persistedAfter.activeMushafId)
      _uiState.update { st ->
        if (st.activeMushafIsPdf) {
          st.copy(mushafEdition = if (id == "tajweed_v4" && st.mushafEdition == MushafEdition.TAJWEED_V4) MushafEdition.MADINAH_1421 else st.mushafEdition)
        } else {
          st.copy(mushafEdition = nextItem.edition)
        }
      }
      val nextSpec = rebuildRenderSpec()
      onRenderSpecUpdated(nextSpec)
      com.example.widget.PrayerWidgetUpdater.requestRefresh(getApplication())
    }
  }

  fun loadPdfManifest(forceRefresh: Boolean = false) {
    if (pdfManifestJob?.isActive == true && !forceRefresh) return
    pdfManifestJob?.cancel()
    pdfManifestJob = viewModelScope.launch {
      val cached = pdfMushafRepository.readCachedManifestOrEmpty()
      if (cached.isNotEmpty() && _uiState.value.pdfMushafs.isEmpty()) {
        _uiState.update { it.copy(pdfMushafs = cached) }
      }
      if (!forceRefresh && hasAttemptedManifestNetworkRefresh && _uiState.value.pdfMushafs.isNotEmpty()) {
        _uiState.update { it.copy(pdfManifestLoading = false, pdfManifestError = null) }
        pruneAndRedownloadStalePdfFiles(_uiState.value.pdfMushafs)
        return@launch
      }
      if (_uiState.value.pdfMushafs.isEmpty()) {
        _uiState.update { it.copy(pdfManifestLoading = true, pdfManifestError = null) }
      } else {
        _uiState.update { it.copy(pdfManifestError = null) }
      }
      val res = pdfMushafRepository.fetchManifest(forceRefresh = forceRefresh)
      res.onSuccess { list ->
        hasAttemptedManifestNetworkRefresh = true
        _uiState.update {
          val updated = it.copy(
            pdfMushafs = list,
            pdfManifestLoading = false,
            pdfManifestError = null,
            colorsGuideSections = ColorsGuideParser.orderSectionsByManifest(
              sections = it.colorsGuideSections,
              manifest = list,
            ),
          )
          val totalPages = updated.activeMushafTotalPages
          updated.copy(currentPage = updated.currentPage.coerceIn(1, totalPages))
        }
        val refreshedSpec = rebuildRenderSpec()
        if (refreshedSpec != activeRenderSpec) {
          onRenderSpecUpdated(refreshedSpec)
        }
        pruneAndRedownloadStalePdfFiles(list)
      }.onFailure {
        _uiState.update {
          it.copy(
            pdfManifestLoading = false,
            pdfManifestError = if (it.pdfMushafs.isEmpty()) "تعذر تحميل قائمة المصاحف" else null,
          )
        }
      }
    }
  }

  private suspend fun pruneAndRedownloadStalePdfFiles(entries: List<PdfMushafEntry>) {
    if (entries.isEmpty()) return
    val staleOffline = pdfMushafRepository.pruneStaleFilesAndCollectRedownloadEntries(
      entries = entries,
      onBeforeDelete = { staleId ->
        activePdfFileKeys.remove(staleId)
        pdfRendererBridge.closeIfMatches(staleId)
        if (_uiState.value.activeMushafIsPdf && _uiState.value.activePdfMushafId == staleId) {
          activeRenderSpec = rebuildRenderSpec()
          clearCachedPages()
          _pagesState.value = emptyMap()
          pageBitmapRenderer.clearAll()
        }
      },
    )
    for (entry in staleOffline) {
      pdfMushafRepository.startOfflineDownload(entry) {
        if (_uiState.value.activeMushafIsPdf &&
          _uiState.value.activePdfMushafId == entry.id &&
          hasReaderActivated &&
          activeRenderSpec.isValid
        ) {
          loadPageWindow(_uiState.value.currentPage, activeRenderSpec)
        }
      }
    }
    val activePdfId = _uiState.value.activePdfMushafId
    val activeEntry = if (_uiState.value.activeMushafIsPdf && activePdfId != null) {
      entries.firstOrNull { it.id == activePdfId }
    } else {
      null
    }
    if (activeEntry != null &&
      staleOffline.none { it.id == activeEntry.id } &&
      hasReaderActivated &&
      activeRenderSpec.isValid &&
      _pagesState.value.isEmpty()
    ) {
      loadPageWindow(_uiState.value.currentPage, activeRenderSpec)
    }
  }

  suspend fun loadPdfThumbnail(entry: PdfMushafEntry): Bitmap? =
    pdfMushafRepository.loadThumbnail(entry)

  fun downloadPdfMushafOffline(entry: PdfMushafEntry, targetOverride: StorageTarget? = null) {
    pdfMushafRepository.startOfflineDownload(entry, targetOverride = targetOverride) {
      com.example.widget.PrayerWidgetUpdater.requestRefresh(getApplication())
    }
  }

  fun forceUpdatePdfMushaf(entry: PdfMushafEntry, targetOverride: StorageTarget? = null) {
    viewModelScope.launch {
      pdfMushafRepository.forceRedownloadOffline(
        entry = entry,
        targetOverride = targetOverride,
        onBeforeDelete = {
          activePdfFileKeys.remove(entry.id)
          pdfRendererBridge.closeIfMatches(entry.id)
          if (_uiState.value.activeMushafIsPdf && _uiState.value.activePdfMushafId == entry.id) {
            activeRenderSpec = rebuildRenderSpec()
            clearCachedPages()
            _pagesState.value = emptyMap()
            pageBitmapRenderer.clearAll()
          }
        },
        onCompleted = {
          if (_uiState.value.activeMushafIsPdf &&
            _uiState.value.activePdfMushafId == entry.id &&
            hasReaderActivated &&
            activeRenderSpec.isValid
          ) {
            loadPageWindow(_uiState.value.currentPage, activeRenderSpec)
          }
        },
      )
    }
  }

  fun cancelPdfTransfer(mushafId: String) {
    pdfMushafRepository.cancelTransfer(mushafId)
  }

  fun deletePdfMushafOffline(entry: PdfMushafEntry) {
    viewModelScope.launch {
      activePdfFileKeys.remove(entry.id)
      pdfRendererBridge.closeIfMatches(entry.id)
      pdfMushafRepository.deleteOfflinePdf(entry.id)
      if (_uiState.value.activeMushafIsPdf && _uiState.value.activePdfMushafId == entry.id) {
        activeRenderSpec = rebuildRenderSpec()
      }
      com.example.widget.PrayerWidgetUpdater.requestRefresh(getApplication())
    }
  }

  fun selectPdfMushaf(entry: PdfMushafEntry) {
    clearVerseSelection()
    viewModelScope.launch {
      preferences.setActivePdfMushaf(entry.id)
      val targetTotalPages = entry.pages.coerceAtLeast(1)
      val clampedPage = _uiState.value.currentPage.coerceIn(1, targetTotalPages)
      if (clampedPage != _uiState.value.currentPage) {
        preferences.saveLastPage(clampedPage, targetTotalPages)
      }
      _uiState.update { st ->
        val updatedManifest = if (st.pdfMushafs.any { it.id == entry.id }) st.pdfMushafs else (st.pdfMushafs + entry).sortedBy { it.order }
        st.copy(
          activeMushafIsPdf = true,
          activePdfMushafId = entry.id,
          currentPage = clampedPage,
          pdfMushafs = updatedManifest,
        )
      }
      onRenderSpecUpdated(rebuildRenderSpec())
      reloadRecitersForCurrentState(forceRefresh = false)
      com.example.widget.PrayerWidgetUpdater.requestRefresh(getApplication())
    }
  }

  suspend fun openFromWidget(
    isPdf: Boolean,
    mushafId: String?,
    pageIndex: Int,
  ): Boolean {
    bootstrapJob?.join()
    val saved = preferences.stateFlow.first()
    val manifest = _uiState.value.pdfMushafs.ifEmpty {
      runCatching { pdfMushafRepository.readCachedManifestOrEmpty() }.getOrDefault(emptyList())
    }

    if (isPdf && !mushafId.isNullOrBlank()) {
      val normTargetId = ColorsGuideParser.normalizeId(mushafId)
      val entry = manifest.firstOrNull { ColorsGuideParser.normalizeId(it.id) == normTargetId }
      val existingSource = entry?.let { pdfMushafRepository.findExistingOfflineSource(it.id) }
        ?: pdfMushafRepository.findExistingOfflineSource(normTargetId)
        ?: pdfMushafRepository.getLocalOrCachedPdfFile(normTargetId)?.let { PdfOpenSource.LocalFile(it) }
      if (existingSource != null) {
        val resolvedId = entry?.id ?: normTargetId
        val wasPdf = _uiState.value.activeMushafIsPdf
        val prevPdfId = _uiState.value.activePdfMushafId
        if (!saved.activeMushafIsPdf || ColorsGuideParser.normalizeId(saved.activePdfMushafId) != ColorsGuideParser.normalizeId(resolvedId)) {
          preferences.setActivePdfMushaf(resolvedId)
        }
        val totalPages = entry?.pages?.coerceAtLeast(1) ?: 604
        val clamped = pageIndex.coerceIn(1, totalPages)
        preferences.saveLastPage(clamped, totalPages)
        preferences.saveRecentPage(clamped, totalPages)
        _uiState.update { st ->
          st.copy(
            activeMushafIsPdf = true,
            activePdfMushafId = resolvedId,
            currentPage = clamped,
            pdfMushafs = if (st.pdfMushafs.isEmpty()) manifest else st.pdfMushafs,
          )
        }
        hasReaderActivated = true
        val nextSpec = rebuildRenderSpec()
        if (nextSpec != activeRenderSpec) {
          onRenderSpecUpdated(nextSpec)
        } else if (nextSpec.isValid) {
          loadPageWindow(clamped, nextSpec)
        }
        if (!wasPdf || ColorsGuideParser.normalizeId(prevPdfId) != ColorsGuideParser.normalizeId(resolvedId)) {
          reloadRecitersForCurrentState(forceRefresh = false)
        }
        com.example.widget.PrayerWidgetUpdater.requestRefresh(getApplication())
        return true
      }
    }

    val downloadedTextIds = saved.downloadedMushafIds
    val targetTextId = when {
      !isPdf && !mushafId.isNullOrBlank() && downloadedTextIds.contains(mushafId) -> mushafId
      !isPdf && downloadedTextIds.contains(saved.activeMushafId) -> saved.activeMushafId
      !isPdf -> downloadedTextIds.firstOrNull()
      else -> null
    }
    if (targetTextId != null) {
      val item = MushafRegistry.getById(targetTextId)
      val wasPdf = _uiState.value.activeMushafIsPdf
      if (saved.activeMushafIsPdf || saved.activeMushafId != item.id) {
        preferences.setActiveTextMushaf(item.id, item.edition)
      }
      val clamped = pageIndex.coerceIn(1, 604)
      preferences.saveLastPage(clamped, 604)
      preferences.saveRecentPage(clamped, 604)
      _uiState.update { st ->
        st.copy(
          mushafEdition = item.edition,
          activeMushafIsPdf = false,
          currentPage = clamped,
        )
      }
      hasReaderActivated = true
      val nextSpec = rebuildRenderSpec()
      if (nextSpec != activeRenderSpec) {
        onRenderSpecUpdated(nextSpec)
      } else if (nextSpec.isValid) {
        loadPageWindow(clamped, nextSpec)
      }
      if (wasPdf) {
        reloadRecitersForCurrentState(forceRefresh = false)
      }
      com.example.widget.PrayerWidgetUpdater.requestRefresh(getApplication())
      return true
    }

    return false
  }

  fun retryOfflineSetup() {
    // Retained for backward compatibility
  }

  private fun currentTotalPages(): Int = _uiState.value.activeMushafTotalPages

  fun ensureCurrentPageLoaded() {
    hasReaderActivated = true
    val totalPages = currentTotalPages()
    val current = _uiState.value.currentPage.coerceIn(1, totalPages)
    if (current != _uiState.value.currentPage) {
      _uiState.update { it.copy(currentPage = current) }
    }
    viewModelScope.launch {
      preferences.saveRecentPage(current, totalPages)
      com.example.widget.PrayerWidgetUpdater.requestRefresh(getApplication())
    }
    val spec = activeRenderSpec
    if (spec.isValid) {
      loadPageWindow(current, spec)
    }
  }

  fun ensureJuzsLoaded() {
    if (!juzsLoaded && juzsJob?.isActive != true) {
      juzsJob = viewModelScope.launch {
        _uiState.update { it.copy(juzsLoading = true) }
        val juzsRes = quranRepository.getJuzs()
        val juzs = juzsRes.getOrDefault(emptyList())
        if (juzs.isNotEmpty()) {
          juzsLoaded = true
        }
        _uiState.update { it.copy(juzs = juzs, juzsLoading = false) }
      }
    }
    if (!juzQuartersLoaded && juzQuartersJob?.isActive != true) {
      juzQuartersJob = viewModelScope.launch {
        _uiState.update { it.copy(juzQuartersLoading = true) }
        val quartersRes = quranRepository.getJuzQuarters()
        val quarters = quartersRes.getOrDefault(emptyList())
        if (quarters.isNotEmpty()) {
          juzQuartersLoaded = true
        }
        _uiState.update { it.copy(juzQuarters = quarters, juzQuartersLoading = false) }
      }
    }
  }

  fun ensureTajweedLegendLoaded() {
    if (!tajweedLegendLoaded && tajweedLegendJob?.isActive != true) {
      tajweedLegendJob = viewModelScope.launch {
        val legend = quranRepository.loadTajweedLegend()
        if (legend.isNotEmpty()) {
          tajweedLegendLoaded = true
        }
        _uiState.update { it.copy(tajweedRules = legend) }
      }
    }
    ensureColorsGuideLoaded(forceRefresh = false)
  }

  fun retryColorsGuide() {
    ensureColorsGuideLoaded(forceRefresh = true)
  }

  fun ensureColorsGuideLoaded(forceRefresh: Boolean = false) {
    if (!forceRefresh && (colorsGuideLoaded || colorsGuideJob?.isActive == true)) return
    if (forceRefresh) {
      colorsGuideJob?.cancel()
    }
    colorsGuideJob = viewModelScope.launch {
      val cachedManifest = _uiState.value.pdfMushafs.ifEmpty {
        pdfMushafRepository.readCachedManifestOrEmpty()
      }
      val cachedGuide = pdfMushafRepository.readCachedColorsGuideOrNull()
      if (cachedGuide != null && _uiState.value.colorsGuideSections.isEmpty()) {
        val orderedCached = ColorsGuideParser.orderSectionsByManifest(cachedGuide.riwayat, cachedManifest)
        _uiState.update {
          it.copy(
            pdfMushafs = if (it.pdfMushafs.isEmpty()) cachedManifest else it.pdfMushafs,
            colorsGuideSections = orderedCached,
            colorsGuideError = null,
          )
        }
      }

      if (forceRefresh || _uiState.value.colorsGuideSections.isEmpty()) {
        _uiState.update { it.copy(colorsGuideLoading = true, colorsGuideError = null) }
      }

      coroutineScope {
        val manifestDeferred = if (_uiState.value.pdfMushafs.isEmpty() || forceRefresh) {
          async { pdfMushafRepository.fetchManifest(forceRefresh = forceRefresh) }
        } else {
          null
        }
        val guideDeferred = async { pdfMushafRepository.fetchColorsGuide() }

        val manifestRes = manifestDeferred?.await()
        val guideRes = guideDeferred.await()

        val effectiveManifest = manifestRes?.getOrNull()
          ?.takeIf { it.isNotEmpty() }
          ?: _uiState.value.pdfMushafs.ifEmpty { cachedManifest }

        guideRes.onSuccess { guide ->
          val ordered = ColorsGuideParser.orderSectionsByManifest(guide.riwayat, effectiveManifest)
          colorsGuideLoaded = true
          _uiState.update {
            it.copy(
              pdfMushafs = effectiveManifest,
              colorsGuideSections = ordered,
              colorsGuideLoading = false,
              colorsGuideError = null,
            )
          }
        }.onFailure {
          _uiState.update { st ->
            val hasFallback = st.colorsGuideSections.isNotEmpty()
            st.copy(
              pdfMushafs = effectiveManifest,
              colorsGuideLoading = false,
              colorsGuideError = if (hasFallback) null else "تعذر تحميل دليل الألوان، تحقق من الاتصال",
            )
          }
        }
      }
    }
  }

  fun ensureCreditsLoaded(forceRefresh: Boolean = false) {
    if (!forceRefresh && creditsLoaded) {
      viewModelScope.launch {
        val updatedAdhan = AdhanSoundRepository(getApplication()).loadAdhanCredits()
        _uiState.update { state ->
          val nonAdhan = state.credits.filterNot { it.id == "batoulapps_adhan2" || it.id == "adhan_sounds_registry" }
          state.copy(credits = nonAdhan + updatedAdhan)
        }
      }
      return
    }
    if (!forceRefresh && creditsJob?.isActive == true) return
    creditsJob?.cancel()
    creditsJob = viewModelScope.launch {
      coroutineScope {
        val hashesDeferred = async { quranRepository.verifyBundledAssets() }
        val creditsDeferred = async { quranRepository.loadCredits() }
        val tafsirCreditsDeferred = async { tafsirRegistryRepository.loadCreditsForAbout() }
        val adhanCreditsDeferred = async { AdhanSoundRepository(getApplication()).loadAdhanCredits() }
        val hashes = hashesDeferred.await()
        val credits = creditsDeferred.await() +
          tafsirCreditsDeferred.await() +
          adhanCreditsDeferred.await()
        creditsLoaded = true
        _uiState.update {
          it.copy(
            assetHashes = hashes,
            credits = credits,
          )
        }
      }
    }
  }

  private fun loadReciters(saved: PersistedReaderState) {
    loadRecitersForCurrentMode(
      selectedReciterKey = saved.selectedReciterKey,
      lastSurahId = saved.lastSurahId,
      lastPositionMs = saved.lastPositionMs,
      playbackSpeed = saved.playbackSpeed,
      forceRefresh = false,
    )
  }

  private fun reloadRecitersForCurrentState(forceRefresh: Boolean) {
    viewModelScope.launch {
      val saved = preferences.stateFlow.first()
      loadRecitersForCurrentMode(
        selectedReciterKey = saved.selectedReciterKey,
        lastSurahId = saved.lastSurahId,
        lastPositionMs = saved.lastPositionMs,
        playbackSpeed = saved.playbackSpeed,
        forceRefresh = forceRefresh,
      )
    }
  }

  fun retryLoadReciters() {
    reloadRecitersForCurrentState(forceRefresh = true)
  }

  private fun applyPreferredStyles(
    reciters: List<VerifiedReciter>,
    preferredByReciterId: Map<Int, Int>,
  ): List<VerifiedReciter> {
    if (preferredByReciterId.isEmpty()) return reciters
    return reciters.map { rec ->
      val rId = rec.reciterId ?: return@map rec
      val prefMoshafId = preferredByReciterId[rId] ?: return@map rec
      val matchingStyle = rec.availableStyles.firstOrNull { it.moshafId == prefMoshafId }
      if (matchingStyle != null && matchingStyle.moshafId != rec.moshafId) {
        rec.withSelectedStyle(matchingStyle)
      } else {
        rec
      }
    }
  }

  private fun findRestoredReciter(
    allPlayable: List<VerifiedReciter>,
    selectedReciterKey: String?,
  ): VerifiedReciter? {
    if (selectedReciterKey != null) {
      allPlayable.firstOrNull { it.key == selectedReciterKey }?.let { return it }
      val reciterIdFromKey = selectedReciterKey.substringBefore("_").toIntOrNull()
      if (reciterIdFromKey != null) {
        allPlayable.firstOrNull { it.reciterId == reciterIdFromKey }?.let { return it }
      }
    }
    return allPlayable.firstOrNull()
  }

  private fun currentMushafAudioKey(snapshot: ReaderUiState = _uiState.value): String {
    val textId = MushafRegistry.getByEdition(snapshot.mushafEdition).id
    return ReaderPreferences.mushafAudioKey(
      activeMushafIsPdf = snapshot.activeMushafIsPdf,
      activePdfMushafId = snapshot.activePdfMushafId,
      activeTextMushafId = textId,
    )
  }

  private fun loadRecitersForCurrentMode(
    selectedReciterKey: String?,
    lastSurahId: Int,
    lastPositionMs: Long,
    playbackSpeed: Float,
    forceRefresh: Boolean,
  ) {
    recitersJob?.cancel()
    recitersJob = viewModelScope.launch {
      val savedState = preferences.stateFlow.first()
      val preferredByReciterId = savedState.reciterPreferredMoshafIds
      val snapshot = _uiState.value
      val mushafKey = currentMushafAudioKey(snapshot)
      val savedOtherChoice = savedState.savedOtherRiwayaByMushaf[mushafKey]

      suspend fun tryResolveSavedOtherReciter(): VerifiedReciter? {
        val choice = savedOtherChoice ?: return null
        val res = audioRepository.getRecitersForOtherRiwaya(
          riwayaId = choice.riwayaId,
          riwayaName = choice.riwayaName,
          forceRefresh = false,
        )
        val rawList = res.getOrNull().orEmpty()
        val list = applyPreferredStyles(rawList, preferredByReciterId)
        val playable = list.filter { it.isPlayable }
        val matched = playable.firstOrNull { it.key == choice.reciterKey }
          ?: choice.reciterId?.let { rId -> playable.firstOrNull { it.reciterId == rId } }
          ?: return null
        val styled = choice.moshafId?.let { mId ->
          matched.availableStyles.firstOrNull { it.moshafId == mId }?.let { matched.withSelectedStyle(it) }
        } ?: matched
        return if (styled.riwayaName.isBlank() && choice.riwayaName.isNotBlank()) {
          styled.copy(riwayaName = choice.riwayaName)
        } else {
          styled
        }
      }

      if (snapshot.activeMushafIsPdf) {
        val targetPdfId = snapshot.activePdfMushafId
        var pdfEntry = snapshot.pdfMushafs.firstOrNull { it.id == targetPdfId }
        if (pdfEntry == null && targetPdfId != null) {
          val fetched = pdfMushafRepository.fetchManifest(forceRefresh = false).getOrNull().orEmpty()
          if (fetched.isNotEmpty()) {
            _uiState.update { it.copy(pdfMushafs = fetched) }
            pdfEntry = fetched.firstOrNull { it.id == targetPdfId }
          }
        }
        val riwayaIds = pdfEntry?.apiRiwayaIds.orEmpty()
        if (riwayaIds.isEmpty()) {
          _uiState.update {
            it.copy(
              primaryReciters = emptyList(),
              additionalReciters = emptyList(),
              recitersLoading = savedOtherChoice != null,
              recitersError = null,
            )
          }
          if (savedOtherChoice != null) {
            val resolvedOther = tryResolveSavedOtherReciter()
            if (_uiState.value.activeMushafIsPdf != true || _uiState.value.activePdfMushafId != targetPdfId) {
              return@launch
            }
            if (resolvedOther != null) {
              _uiState.update {
                it.copy(
                  recitersLoading = false,
                  isListeningOtherRiwaya = true,
                  activeOtherRiwayaName = resolvedOther.riwayaName.ifBlank { savedOtherChoice.riwayaName },
                )
              }
              val current = audioState.value.currentReciter
              if (current?.key != resolvedOther.key || current.riwayaId != resolvedOther.riwayaId || current.hasAyahTiming != resolvedOther.hasAyahTiming) {
                playbackController.restoreSelectionWithoutPlaying(
                  reciter = resolvedOther,
                  surahId = lastSurahId,
                  positionMs = lastPositionMs,
                  speed = playbackSpeed,
                )
              }
            } else {
              _uiState.update {
                it.copy(
                  recitersLoading = false,
                  isListeningOtherRiwaya = true,
                  activeOtherRiwayaName = savedOtherChoice.riwayaName,
                )
              }
            }
          } else {
            _uiState.update {
              it.copy(
                recitersLoading = false,
                isListeningOtherRiwaya = false,
                activeOtherRiwayaName = null,
              )
            }
            if (audioState.value.currentReciter != null) {
              playbackController.clearReciterSelection()
            }
          }
          return@launch
        }

        _uiState.update { it.copy(recitersLoading = true, recitersError = null) }
        val res = audioRepository.getPdfModeRecitersCatalog(riwayaIds, forceRefresh = forceRefresh)
        if (_uiState.value.activeMushafIsPdf != true || _uiState.value.activePdfMushafId != targetPdfId) {
          return@launch
        }
        val rawList = res.getOrNull()
        val resolvedOther = tryResolveSavedOtherReciter()
        if (_uiState.value.activeMushafIsPdf != true || _uiState.value.activePdfMushafId != targetPdfId) {
          return@launch
        }
        if (rawList != null || resolvedOther != null) {
          val list = rawList?.let { applyPreferredStyles(it, preferredByReciterId) }.orEmpty()
          _uiState.update {
            it.copy(
              primaryReciters = list,
              additionalReciters = emptyList(),
              recitersLoading = false,
              recitersError = null,
              isListeningOtherRiwaya = resolvedOther != null,
              activeOtherRiwayaName = resolvedOther?.riwayaName?.ifBlank { savedOtherChoice?.riwayaName },
            )
          }
          val targetReciter = resolvedOther ?: findRestoredReciter(list.filter { it.isPlayable }, selectedReciterKey)
          val current = audioState.value.currentReciter
          if (targetReciter != null) {
            if (current?.key != targetReciter.key || current.riwayaId != targetReciter.riwayaId || current.hasAyahTiming != targetReciter.hasAyahTiming) {
              playbackController.restoreSelectionWithoutPlaying(
                reciter = targetReciter,
                surahId = lastSurahId,
                positionMs = lastPositionMs,
                speed = playbackSpeed,
              )
            }
          } else if (current != null) {
            playbackController.clearReciterSelection()
          }
        } else {
          _uiState.update {
            it.copy(
              primaryReciters = emptyList(),
              additionalReciters = emptyList(),
              recitersLoading = false,
              recitersError = "تعذر تحميل قائمة القراء",
              isListeningOtherRiwaya = false,
              activeOtherRiwayaName = null,
            )
          }
        }
      } else {
        _uiState.update { it.copy(recitersLoading = true, recitersError = null) }
        val res = audioRepository.getVerifiedRecitersCatalog()
        if (_uiState.value.activeMushafIsPdf) return@launch
        val resolvedOther = tryResolveSavedOtherReciter()
        if (_uiState.value.activeMushafIsPdf) return@launch
        res.onSuccess { (rawPrimary, rawAdditional) ->
          val primary = applyPreferredStyles(rawPrimary, preferredByReciterId)
          val additional = applyPreferredStyles(rawAdditional, preferredByReciterId)
          _uiState.update {
            it.copy(
              primaryReciters = primary,
              additionalReciters = additional,
              recitersLoading = false,
              recitersError = null,
              isListeningOtherRiwaya = resolvedOther != null,
              activeOtherRiwayaName = resolvedOther?.riwayaName?.ifBlank { savedOtherChoice?.riwayaName },
            )
          }
          val allPlayable = (primary + additional).filter { it.isPlayable }
          val targetReciter = resolvedOther ?: findRestoredReciter(allPlayable, selectedReciterKey)
          if (targetReciter != null) {
            val current = audioState.value.currentReciter
            if (current == null ||
              current.key != targetReciter.key ||
              current.riwayaId != targetReciter.riwayaId ||
              current.isPdfModeReciter != targetReciter.isPdfModeReciter
            ) {
              playbackController.restoreSelectionWithoutPlaying(
                reciter = targetReciter,
                surahId = lastSurahId,
                positionMs = lastPositionMs,
                speed = playbackSpeed,
              )
            }
          }
        }.onFailure {
          _uiState.update {
            it.copy(
              recitersLoading = false,
              recitersError = "تعذر تحميل قائمة القراء",
            )
          }
        }
      }
    }
  }

  fun retryBootstrap() {
    if (setupManager.state.value !is MushafSetupState.Completed) {
      retryOfflineSetup()
      return
    }
    viewModelScope.launch {
      val saved = preferences.stateFlow.first()
      finishPostSetupBootstrap(saved)
    }
  }

  fun onPageChanged(page: Int) {
    val totalPages = currentTotalPages()
    val clamped = page.coerceIn(1, totalPages)
    hasReaderActivated = true
    val spec = activeRenderSpec
    val currentState = _pagesState.value[clamped]
    val isFullReady = currentState is PageLoadState.Ready && !currentState.renderedPage.isPreview
    if (!spec.isTwoPageMode && clamped == _uiState.value.currentPage && isFullReady) {
      return
    }
    _uiState.update { it.copy(currentPage = clamped) }
    viewModelScope.launch {
      preferences.saveLastPage(clamped, totalPages)
      preferences.saveRecentPage(clamped, totalPages)
      com.example.widget.PrayerWidgetUpdater.requestRefresh(getApplication())
    }
    if (spec.isValid) {
      loadPageWindow(clamped, spec)
    }
  }

  fun jumpToPage(page: Int) {
    val totalPages = currentTotalPages()
    val clamped = page.coerceIn(1, totalPages)
    hasReaderActivated = true
    _uiState.update { it.copy(currentPage = clamped) }
    viewModelScope.launch {
      preferences.saveLastPage(clamped, totalPages)
      preferences.saveRecentPage(clamped, totalPages)
      com.example.widget.PrayerWidgetUpdater.requestRefresh(getApplication())
    }
    val spec = activeRenderSpec
    if (spec.isValid) {
      loadPageWindow(clamped, spec)
    }
  }

  fun jumpToVerse(verseKey: String, pageNumber: Int) {
    versePageHints[verseKey] = pageNumber
    _uiState.update {
      it.copy(
        selectedVerseKeys = listOf(verseKey),
        lastSelectedVerseKey = verseKey,
      )
    }
    jumpToPage(pageNumber)
  }

  fun setMushafEdition(edition: MushafEdition) {
    val wasPdf = _uiState.value.activeMushafIsPdf
    val prevEdition = _uiState.value.mushafEdition
    if (!wasPdf && edition == prevEdition) return
    val item = MushafRegistry.getByEdition(edition)
    _uiState.update { it.copy(mushafEdition = edition, activeMushafIsPdf = false) }
    viewModelScope.launch {
      preferences.setMushafEdition(edition)
      if (preferences.stateFlow.first().downloadedMushafIds.contains(item.id)) {
        preferences.setActiveTextMushaf(item.id, edition)
      }
      com.example.widget.PrayerWidgetUpdater.requestRefresh(getApplication())
    }
    val nextSpec = rebuildRenderSpec()
    if (nextSpec != activeRenderSpec) {
      onRenderSpecUpdated(nextSpec)
    }
    if (wasPdf || prevEdition != edition) {
      reloadRecitersForCurrentState(forceRefresh = false)
    }
  }

  fun toggleDarkMode() {
    val nextDark = !_uiState.value.isDarkMode
    val nextBg = if (nextDark) BackgroundTheme.BLACK else BackgroundTheme.WHITE
    applyThemeChange(nextDark, nextBg)
    viewModelScope.launch { preferences.setDarkMode(nextDark) }
  }

  fun setBackgroundTheme(theme: BackgroundTheme) {
    val nextDark = theme == BackgroundTheme.BLACK
    applyThemeChange(nextDark, theme)
    viewModelScope.launch { preferences.setBackgroundTheme(theme) }
  }

  fun setPageViewMode(mode: PageViewMode) {
    _uiState.update { it.copy(pageViewMode = mode) }
    viewModelScope.launch { preferences.setPageViewMode(mode) }
  }

  fun setExtendedPdfPageSizeMode(mode: ExtendedPdfPageSizeMode) {
    if (_uiState.value.extendedPdfPageSizeMode == mode) return
    _uiState.update { it.copy(extendedPdfPageSizeMode = mode) }
    viewModelScope.launch { preferences.setExtendedPdfPageSizeMode(mode) }
    val nextSpec = rebuildRenderSpec()
    if (nextSpec != activeRenderSpec) {
      onRenderSpecUpdated(nextSpec)
    }
  }

  private fun applyThemeChange(nextDark: Boolean, nextBg: BackgroundTheme) {
    val state = _uiState.value
    val changed = (state.isDarkMode != nextDark) || (state.backgroundTheme != nextBg)
    _uiState.update {
      it.copy(
        isDarkMode = nextDark,
        backgroundTheme = nextBg,
      )
    }
    if (changed) {
      val nextSpec = rebuildRenderSpec()
      if (nextSpec != activeRenderSpec) {
        onRenderSpecUpdated(nextSpec)
      }
    }
  }

  fun toggleBookmark(page: Int) {
    viewModelScope.launch { preferences.toggleBookmark(page) }
  }

  fun removeBookmark(page: Int) {
    viewModelScope.launch { preferences.removeBookmark(page) }
  }

  fun removeAyahBookmark(surahId: Int, ayahNumber: Int) {
    viewModelScope.launch { preferences.removeAyahBookmark(surahId, ayahNumber) }
  }

  fun retryPage(page: Int) {
    hasReaderActivated = true
    val spec = activeRenderSpec
    if (spec.isValid) {
      loadSinglePage(page, spec, forceReload = true, isVisiblePriority = true)
    }
  }

  fun warmUpWordSearchIndex() {
    if (indexWarmupJob?.isActive == true) return
    indexWarmupJob = viewModelScope.launch {
      _wordSearchState.update { it.copy(isIndexWarming = true) }
      quranRepository.warmUpWordSearchIndex()
      _wordSearchState.update { it.copy(isIndexWarming = false) }
    }
  }

  fun onWordSearchQueryChanged(query: String) {
    searchJob?.cancel()
    val norm = QuranWordSearchNormalizer.normalizeKey(query.trim())
    _wordSearchState.update {
      it.copy(
        query = query,
        isFullResultsMode = false,
        collapsedSurahIds = emptySet(),
        visibleResultLimit = 40,
        errorMessage = null,
        isLoading = norm.isNotEmpty(),
        result = if (norm.isEmpty()) null else it.result,
      )
    }
    if (norm.isEmpty()) return

    val isSubstring = _wordSearchState.value.isSubstringMode
    searchJob = viewModelScope.launch {
      delay(300L)
      executeWordSearch(query = query, isSubstring = isSubstring, fullMode = false)
    }
  }

  fun setWordSearchSubstringMode(enabled: Boolean) {
    searchJob?.cancel()
    val current = _wordSearchState.value
    val norm = QuranWordSearchNormalizer.normalizeKey(current.query.trim())
    _wordSearchState.update {
      it.copy(
        isSubstringMode = enabled,
        collapsedSurahIds = emptySet(),
        visibleResultLimit = 40,
        errorMessage = null,
        isLoading = norm.isNotEmpty(),
      )
    }
    if (norm.isEmpty()) return

    searchJob = viewModelScope.launch {
      executeWordSearch(
        query = current.query,
        isSubstring = enabled,
        fullMode = current.isFullResultsMode,
      )
    }
  }

  fun submitWordSearchFullResults() {
    searchJob?.cancel()
    val current = _wordSearchState.value
    val norm = QuranWordSearchNormalizer.normalizeKey(current.query.trim())
    if (norm.isEmpty()) {
      _wordSearchState.update {
        it.copy(
          isFullResultsMode = true,
          isLoading = false,
          errorMessage = null,
          result = null,
        )
      }
      return
    }

    val alreadyHasExact = current.result != null &&
      current.result.query == current.query &&
      current.result.isSubstringMode == current.isSubstringMode
    if (alreadyHasExact) {
      _wordSearchState.update {
        it.copy(
          isFullResultsMode = true,
          isLoading = false,
          errorMessage = null,
          collapsedSurahIds = emptySet(),
          visibleResultLimit = 40,
        )
      }
      return
    }

    _wordSearchState.update {
      it.copy(
        isFullResultsMode = true,
        isLoading = true,
        errorMessage = null,
        collapsedSurahIds = emptySet(),
        visibleResultLimit = 40,
      )
    }
    searchJob = viewModelScope.launch {
      executeWordSearch(
        query = current.query,
        isSubstring = current.isSubstringMode,
        fullMode = true,
      )
    }
  }

  fun toggleWordSearchSurahCollapsed(surahId: Int) {
    _wordSearchState.update { st ->
      val next = st.collapsedSurahIds.toMutableSet()
      if (!next.add(surahId)) {
        next.remove(surahId)
      }
      st.copy(collapsedSurahIds = next)
    }
  }

  fun loadMoreWordSearchResults() {
    _wordSearchState.update { st ->
      val max = st.result?.totalMatchingAyahs ?: return@update st
      if (st.visibleResultLimit >= max) return@update st
      st.copy(visibleResultLimit = (st.visibleResultLimit + 40).coerceAtMost(max))
    }
  }

  fun retryWordSearch() {
    val current = _wordSearchState.value
    if (QuranWordSearchNormalizer.normalizeKey(current.query.trim()).isEmpty()) return
    searchJob?.cancel()
    _wordSearchState.update { it.copy(isLoading = true, errorMessage = null) }
    searchJob = viewModelScope.launch {
      executeWordSearch(
        query = current.query,
        isSubstring = current.isSubstringMode,
        fullMode = current.isFullResultsMode,
      )
    }
  }

  fun clearWordSearch() {
    searchJob?.cancel()
    _wordSearchState.value = QuranWordSearchUiState()
  }

  private suspend fun executeWordSearch(
    query: String,
    isSubstring: Boolean,
    fullMode: Boolean,
  ) {
    val res = quranRepository.searchQuranWords(
      query = query,
      isSubstring = isSubstring,
    )
    res.onSuccess { searchResult ->
      _wordSearchState.update { st ->
        if (st.query != query || st.isSubstringMode != isSubstring) {
          st
        } else {
          st.copy(
            isFullResultsMode = fullMode || st.isFullResultsMode,
            isLoading = false,
            errorMessage = null,
            result = searchResult,
          )
        }
      }
    }.onFailure { err ->
      if (err is CancellationException) throw err
      _wordSearchState.update { st ->
        if (st.query != query || st.isSubstringMode != isSubstring) {
          st
        } else {
          st.copy(
            isLoading = false,
            errorMessage = "تعذر البحث في القرآن الكريم",
            result = null,
          )
        }
      }
    }
  }

  private fun clearCachedPages() {
    prefetchJob?.cancel()
    prefetchJob = null
    pageJobs.values.forEach { it.cancel() }
    pageJobs.clear()
    pageJobVisiblePriority.clear()
    pageLruOrder.clear()
  }

  private fun retainPageWindowLru(
    orderedTargets: List<Int>,
    maxRetained: Int,
  ): Set<Int> {
    for (p in orderedTargets.asReversed()) {
      pageLruOrder.remove(p)
      pageLruOrder.addLast(p)
    }
    while (pageLruOrder.size > maxRetained) {
      val evicted = pageLruOrder.removeFirst()
      pageJobs.remove(evicted)?.cancel()
      pageJobVisiblePriority.remove(evicted)
    }
    return pageLruOrder.toSet()
  }

  private fun loadPageWindow(
    centerPage: Int,
    spec: PageRenderSpec,
  ) {
    if (!spec.isValid) return
    prefetchJob?.cancel()

    val totalPages = currentTotalPages()
    val visiblePages = if (spec.isTwoPageMode) {
      val rightPage = (((centerPage - 1) / 2) * 2 + 1).coerceIn(1, totalPages)
      val leftPage = (rightPage + 1).coerceAtMost(totalPages)
      listOf(rightPage, leftPage).distinct()
    } else {
      listOf(centerPage.coerceIn(1, totalPages))
    }

    val prefetchPages = if (spec.isTwoPageMode) {
      val rightPage = visiblePages.first()
      listOf(
        rightPage + 2,
        rightPage + 3,
        rightPage + 4,
        rightPage + 5,
        rightPage - 1,
        rightPage - 2,
        rightPage - 3,
        rightPage - 4,
      ).filter { it in 1..totalPages && it !in visiblePages }
    } else {
      listOf(
        centerPage + 1,
        centerPage + 2,
        centerPage - 1,
      ).filter { it in 1..totalPages && it !in visiblePages }
    }

    val allTargets = visiblePages + prefetchPages
    val maxRetained = if (spec.isTwoPageMode) TWO_PAGE_CACHE_LIMIT else SINGLE_PAGE_CACHE_LIMIT
    val retainedKeys = retainPageWindowLru(allTargets, maxRetained)

    // Cancel any active prefetch jobs for pages not in the new visible/prefetch window
    val iter = pageJobs.entries.iterator()
    while (iter.hasNext()) {
      val entry = iter.next()
      val p = entry.key
      if (p !in allTargets) {
        if (pageJobVisiblePriority[p] != true) {
          entry.value.cancel()
          iter.remove()
          pageJobVisiblePriority.remove(p)
        }
      }
    }

    _pagesState.update { currentMap ->
      val pruned = currentMap.filterKeys { it in retainedKeys }
      if (pruned.size == currentMap.size) currentMap else pruned
    }

    val visibleJobs = visiblePages.mapNotNull { p ->
      loadSinglePage(p, spec, forceReload = false, isVisiblePriority = true)
    }

    if (prefetchPages.isNotEmpty()) {
      prefetchJob = viewModelScope.launch {
        visibleJobs.forEach { it.join() }
        for (p in prefetchPages) {
          if (activeRenderSpec != spec || !pageLruOrder.contains(p)) break
          val job = loadSinglePage(p, spec, forceReload = false, isVisiblePriority = false)
          if (spec.isPdfMode) {
            job?.join()
          }
        }
      }
    }
  }

  private fun pdfSourceKey(entryId: String, source: PdfOpenSource): String = when (source) {
    is PdfOpenSource.LocalFile -> "${source.file.absolutePath}|${source.file.length()}|${source.file.lastModified()}"
    is PdfOpenSource.SafUri -> "saf:$entryId:${source.uri}|${source.sizeBytes}"
  }

  private suspend fun renderPdfBitmapWithRecovery(
    entry: PdfMushafEntry,
    initialSource: PdfOpenSource,
    page: Int,
    bodyW: Int,
    isTwoPageMode: Boolean,
    scaleMultiplier: Float,
    isVisiblePriority: Boolean,
    applyVerticalTrim: Boolean = false,
  ): Pair<PdfOpenSource, com.example.data.pdf.PdfRenderedPageBitmap> {
    var activeSource = initialSource
    try {
      val bmp = pdfRendererBridge.renderPage(
        mushafId = entry.id,
        source = activeSource,
        pageNumber = page,
        onScreenWidthPx = bodyW,
        cropLeftPt = entry.cropLeftPt,
        cropRightPt = entry.cropRightPt,
        isTwoPageMode = isTwoPageMode,
        scaleMultiplier = scaleMultiplier,
        isVisiblePriority = isVisiblePriority,
        applyVerticalTrim = applyVerticalTrim,
      )
      return activeSource to bmp
    } catch (e: CancellationException) {
      throw e
    } catch (e: StorageUnavailableException) {
      throw e
    } catch (_: Exception) {
      // Automatic recovery step 1: close open renderer & retry once on the same source
      pdfRendererBridge.closeIfMatches(entry.id)
      try {
        val retryBmp = pdfRendererBridge.renderPage(
          mushafId = entry.id,
          source = activeSource,
          pageNumber = page,
          onScreenWidthPx = bodyW,
          cropLeftPt = entry.cropLeftPt,
          cropRightPt = entry.cropRightPt,
          isTwoPageMode = isTwoPageMode,
          scaleMultiplier = scaleMultiplier,
          isVisiblePriority = isVisiblePriority,
          applyVerticalTrim = applyVerticalTrim,
        )
        return activeSource to retryBmp
      } catch (e2: CancellationException) {
        throw e2
      } catch (e2: StorageUnavailableException) {
        throw e2
      } catch (_: Exception) {
        // Never wipe external SAF files or re-download blindly when it's a SAF permission/connection issue
        if (activeSource is PdfOpenSource.SafUri) {
          throw StorageUnavailableException("غير متاح – وصّل الذاكرة أو اختر المجلد من جديد")
        }
        // Automatic recovery step 2: delete local file, re-download once, and re-open cleanly
        val redownloadedFile = pdfMushafRepository.invalidateAndRedownloadForReader(
          entry = entry,
          onBeforeDelete = {
            activePdfFileKeys.remove(entry.id)
            pdfRendererBridge.closeIfMatches(entry.id)
          },
        ).getOrThrow()
        activeSource = PdfOpenSource.LocalFile(redownloadedFile)
        val redownloadedBmp = pdfRendererBridge.renderPage(
          mushafId = entry.id,
          source = activeSource,
          pageNumber = page,
          onScreenWidthPx = bodyW,
          cropLeftPt = entry.cropLeftPt,
          cropRightPt = entry.cropRightPt,
          isTwoPageMode = isTwoPageMode,
          scaleMultiplier = scaleMultiplier,
          isVisiblePriority = isVisiblePriority,
          applyVerticalTrim = applyVerticalTrim,
        )
        return activeSource to redownloadedBmp
      }
    }
  }

  private fun loadSinglePage(
    page: Int,
    spec: PageRenderSpec,
    forceReload: Boolean,
    isVisiblePriority: Boolean = true,
  ): Job? {
    val totalPages = currentTotalPages()
    if (page !in 1..totalPages || !spec.isValid) return null

    if (!forceReload) {
      val cached = pageBitmapRenderer.getCached(page, spec, isPreview = false)
      if (cached != null) {
        val currentState = _pagesState.value[page]
        if (currentState !is PageLoadState.Ready || currentState.renderedPage !== cached) {
          _pagesState.update {
            it + (page to PageLoadState.Ready(
              renderedPage = cached,
              effectiveDark = spec.effectiveDark,
              edition = spec.edition,
            ))
          }
        }
        return null
      }
      val activeJob = pageJobs[page]
      if (activeJob?.isActive == true) {
        val existingIsVisible = pageJobVisiblePriority[page] == true
        if (!isVisiblePriority || existingIsVisible) {
          return activeJob
        }
      }
    }

    pageJobs[page]?.cancel()
    pageJobVisiblePriority[page] = isVisiblePriority
    val job = viewModelScope.launch {
      _pagesState.update { current ->
        if (current[page] is PageLoadState.Ready && !forceReload) current
        else current + (page to PageLoadState.Loading)
      }

      if (spec.isPdfMode) {
        try {
          val pdfId = spec.pdfMushafId
          var entry = _uiState.value.pdfMushafs.firstOrNull { it.id == pdfId }
            ?: pdfMushafRepository.readCachedManifestOrEmpty().firstOrNull { it.id == pdfId }
          if (entry == null) {
            val fetched = pdfMushafRepository.fetchManifest(forceRefresh = false).getOrNull().orEmpty()
            if (fetched.isNotEmpty()) {
              _uiState.update { it.copy(pdfMushafs = fetched) }
              entry = fetched.firstOrNull { it.id == pdfId }
            }
          }
          if (entry == null) {
            _pagesState.update {
              it + (page to PageLoadState.Error("تعذر العثور على بيانات المصحف المختار"))
            }
            return@launch
          }

          val sourceRes = pdfMushafRepository.ensurePdfSourceReadyForReader(
            entry = entry,
            onBeforeDeleteStale = { staleId ->
              activePdfFileKeys.remove(staleId)
              pdfRendererBridge.closeIfMatches(staleId)
            },
          )
          var pdfSource = sourceRes.getOrElse { err ->
            val msg = if (err is StorageUnavailableException || err.message?.contains("غير متاح") == true) {
              err.message ?: "غير متاح – وصّل الذاكرة أو اختر المجلد من جديد"
            } else {
              err.message?.takeIf { it.isNotBlank() } ?: "تعذر فتح المصحف"
            }
            _pagesState.update {
              it + (page to PageLoadState.Error(msg))
            }
            return@launch
          }

          if (activeRenderSpec != spec || !pageLruOrder.contains(page)) return@launch

          var pdfFileKey = pdfSourceKey(entry.id, pdfSource)
          activePdfFileKeys[entry.id] = pdfFileKey
          val suppressMeta = entry.isExtendedQiraatMushaf
          val pageOffset = entry.effectivePageNumberOffset
          val extPageSizeMode = if (suppressMeta) spec.extendedPdfPageSizeMode else ExtendedPdfPageSizeMode.FIT_WIDTH
          var fileSpec = spec.copy(
            pdfFileKey = pdfFileKey,
            hideHeaderMetadata = suppressMeta,
            pageNumberOffset = pageOffset,
            isExtendedDirectPdf = suppressMeta,
            extendedPdfPageSizeMode = extPageSizeMode,
            isTwoPageMode = if (suppressMeta) false else spec.isTwoPageMode,
          )
          if (!forceReload) {
            pageBitmapRenderer.getCached(page, fileSpec, isPreview = false)?.let { cached ->
              _pagesState.update {
                it + (page to PageLoadState.Ready(
                  renderedPage = cached,
                  effectiveDark = spec.effectiveDark,
                  edition = spec.edition,
                ))
              }
              return@launch
            }
          }

          val headerMeta = if (suppressMeta) null else quranRepository.getExistingPageHeaderMeta(page)
          val (bodyW, _) = pageBitmapRenderer.computePdfBodySizePx(fileSpec, page)
          val targetPdfWidthPx = if (suppressMeta) {
            when (extPageSizeMode) {
              ExtendedPdfPageSizeMode.LARGER ->
                (fileSpec.widthPx * 1.35f).roundToInt().coerceIn(bodyW, PdfRendererBridge.MAX_EXTENDED_SINGLE_PAGE_WIDTH_PX)
              ExtendedPdfPageSizeMode.FIT_WIDTH,
              ExtendedPdfPageSizeMode.FIT_SCREEN ->
                fileSpec.widthPx.coerceIn(64, PdfRendererBridge.MAX_EXTENDED_SINGLE_PAGE_WIDTH_PX)
            }
          } else {
            bodyW
          }
          val surahsMap = cachedSurahsById.ifEmpty {
            quranRepository.getSurahs().getOrDefault(emptyList()).associateBy { it.id }.also {
              if (it.isNotEmpty()) cachedSurahsById = it
            }
          }
          val topSurah = if (suppressMeta) {
            null
          } else {
            val madaniTopSurahId = com.example.data.quran.QulPageLayoutLoader
              .getPageLines(getApplication(), MushafEdition.MADINAH_1421, page)
              .minByOrNull { it.line }
              ?.takeIf { it.type == "surah_name" }
              ?.surah
            madaniTopSurahId?.let { surahsMap[it] }
          }

          val hasFullPdfCached = !forceReload && pdfRendererBridge.getCached(
            mushafId = entry.id,
            source = pdfSource,
            pageNumber = page,
            onScreenWidthPx = targetPdfWidthPx,
            isTwoPageMode = fileSpec.isTwoPageMode,
            scaleMultiplier = 1f,
            applyVerticalTrim = suppressMeta,
          ) != null

          // Progressive stage 1: fast 0.4x preview for visible pages so swipes never stall on spinners
          if (isVisiblePriority && !hasFullPdfCached) {
            val (previewSource, previewPdf) = renderPdfBitmapWithRecovery(
              entry = entry,
              initialSource = pdfSource,
              page = page,
              bodyW = targetPdfWidthPx,
              isTwoPageMode = fileSpec.isTwoPageMode,
              scaleMultiplier = PdfRendererBridge.PREVIEW_SCALE_FACTOR,
              isVisiblePriority = true,
              applyVerticalTrim = suppressMeta,
            )
            val previewKey = pdfSourceKey(entry.id, previewSource)
            if (previewKey != pdfFileKey) {
              pdfSource = previewSource
              pdfFileKey = previewKey
              activePdfFileKeys[entry.id] = pdfFileKey
              fileSpec = fileSpec.copy(pdfFileKey = pdfFileKey)
            }
            if (activeRenderSpec != spec || !pageLruOrder.contains(page)) return@launch

            val previewRendered = pageBitmapRenderer.renderPdfPageOrGet(
              pageNumber = page,
              headerMeta = headerMeta,
              renderedPdf = previewPdf,
              topSurah = topSurah,
              spec = fileSpec,
              surahsById = surahsMap,
              isPreview = true,
            )
            if (activeRenderSpec != spec || !pageLruOrder.contains(page)) return@launch
            _pagesState.update { cur ->
              val existingReady = (cur[page] as? PageLoadState.Ready)?.renderedPage
              if (!forceReload && existingReady != null && !existingReady.isPreview) {
                cur
              } else {
                cur + (page to PageLoadState.Ready(
                  renderedPage = previewRendered,
                  effectiveDark = spec.effectiveDark,
                  edition = spec.edition,
                ))
              }
            }
          }

          // Progressive stage 2 (or direct full stage for cache hits / background prefetch)
          val (resolvedSource, fullPdf) = renderPdfBitmapWithRecovery(
            entry = entry,
            initialSource = pdfSource,
            page = page,
            bodyW = targetPdfWidthPx,
            isTwoPageMode = fileSpec.isTwoPageMode,
            scaleMultiplier = 1f,
            isVisiblePriority = isVisiblePriority,
            applyVerticalTrim = suppressMeta,
          )
          val resolvedKey = pdfSourceKey(entry.id, resolvedSource)
          if (resolvedKey != pdfFileKey) {
            pdfSource = resolvedSource
            pdfFileKey = resolvedKey
            activePdfFileKeys[entry.id] = pdfFileKey
            fileSpec = fileSpec.copy(pdfFileKey = pdfFileKey)
          }

          if (activeRenderSpec != spec || !pageLruOrder.contains(page)) {
            return@launch
          }

          val rendered = pageBitmapRenderer.renderPdfPageOrGet(
            pageNumber = page,
            headerMeta = headerMeta,
            renderedPdf = fullPdf,
            topSurah = topSurah,
            spec = fileSpec,
            surahsById = surahsMap,
            isPreview = false,
          )

          if (activeRenderSpec != spec || !pageLruOrder.contains(page)) return@launch

          _pagesState.update {
            it + (page to PageLoadState.Ready(
              renderedPage = rendered,
              effectiveDark = spec.effectiveDark,
              edition = spec.edition,
            ))
          }
        } catch (e: CancellationException) {
          throw e
        } catch (e: StorageUnavailableException) {
          _pagesState.update {
            it + (page to PageLoadState.Error(e.message ?: "غير متاح – وصّل الذاكرة أو اختر المجلد من جديد"))
          }
        } catch (e: Exception) {
          val msg = if (e.message?.contains("غير متاح") == true) {
            e.message!!
          } else {
            "تعذر فتح المصحف"
          }
          _pagesState.update {
            it + (page to PageLoadState.Error(msg))
          }
        }
        return@launch
      }

      val edition = spec.edition
      val useWhiteInk = spec.effectiveDark
      val resolvedPath = if (edition == MushafEdition.TAJWEED_V4) {
        fontManager.resolveTajweedRenderPath(allowNetworkFetch = true)
      } else {
        TajweedRenderPath.QCF_V4_COLR
      }
      var needsTagFallbackTajweed =
        edition == MushafEdition.TAJWEED_V4 && resolvedPath != TajweedRenderPath.QCF_V4_COLR

      var pageRes = quranRepository.getPage(
        pageNumber = page,
        edition = edition,
        includeTajweedFallback = needsTagFallbackTajweed,
      )
      if (pageRes.isFailure) {
        _pagesState.update {
          it + (page to PageLoadState.Error("تعذر تحميل الصفحة $page"))
        }
        return@launch
      }

      var pageData = pageRes.getOrThrow()
      val fontEdition = if (needsTagFallbackTajweed) MushafEdition.MADINAH_1421 else edition
      var (pageTypeface, basmalahTypeface, endMarkerTypeface) = coroutineScope {
        val pageFontDeferred = async { fontManager.loadPageFont(page, fontEdition, useWhiteInk = useWhiteInk) }
        val basmalahFontDeferred = async { fontManager.loadBasmalahFont(fontEdition, useWhiteInk = useWhiteInk) }
        val endMarkerFontDeferred = if (edition == MushafEdition.TAJWEED_V4) {
          if (needsTagFallbackTajweed) {
            pageFontDeferred
          } else {
            async { fontManager.loadPageFont(page, MushafEdition.MADINAH_1421, useWhiteInk = false) }
          }
        } else {
          null
        }
        Triple(
          pageFontDeferred.await(),
          basmalahFontDeferred.await(),
          endMarkerFontDeferred?.await(),
        )
      }

      if (activeRenderSpec != spec) return@launch
      if (!pageLruOrder.contains(page)) return@launch

      var effectiveRenderPath = resolvedPath
      if (edition == MushafEdition.TAJWEED_V4 && !needsTagFallbackTajweed && pageTypeface == null) {
        // Fallback seamlessly to tag-based Tajweed coloring instead of failing or rendering plain black
        needsTagFallbackTajweed = true
        effectiveRenderPath = TajweedRenderPath.TAG_FALLBACK_FONT_LOAD_FAILED
        pageRes = quranRepository.getPage(
          pageNumber = page,
          edition = edition,
          includeTajweedFallback = true,
        )
        if (pageRes.isSuccess) {
          pageData = pageRes.getOrThrow()
        }
        if (endMarkerTypeface == null) {
          endMarkerTypeface = fontManager.loadPageFont(page, MushafEdition.MADINAH_1421, useWhiteInk = false)
        }
      } else if (pageTypeface == null && !needsTagFallbackTajweed) {
        _pagesState.update {
          it + (page to PageLoadState.Error("تعذر تحميل خط الصفحة العثماني"))
        }
        return@launch
      }

      if (edition == MushafEdition.TAJWEED_V4 && _uiState.value.tajweedRenderPathLabel != effectiveRenderPath.displayAr) {
        _uiState.update { it.copy(tajweedRenderPathLabel = effectiveRenderPath.displayAr) }
      }

      val surahsMap = cachedSurahsById.ifEmpty {
        quranRepository.getSurahs().getOrDefault(emptyList()).associateBy { it.id }.also {
          if (it.isNotEmpty()) cachedSurahsById = it
        }
      }

      val rendered = pageBitmapRenderer.renderOrGet(
        pageData = pageData,
        spec = spec,
        pageTypeface = pageTypeface,
        basmalahTypeface = basmalahTypeface,
        usesTagFallbackTajweed = needsTagFallbackTajweed,
        surahsById = surahsMap,
        endMarkerTypeface = endMarkerTypeface,
      )

      if (activeRenderSpec != spec) return@launch
      if (!pageLruOrder.contains(page)) return@launch

      _pagesState.update {
        it + (page to PageLoadState.Ready(
          renderedPage = rendered,
          effectiveDark = useWhiteInk,
          edition = edition,
        ))
      }
    }
    pageJobs[page] = job
    return job
  }

  private fun parseVerseKeyPair(verseKey: String): Pair<Int, Int>? {
    val parts = verseKey.split(":")
    val surah = parts.getOrNull(0)?.toIntOrNull() ?: return null
    val ayah = parts.getOrNull(1)?.toIntOrNull() ?: return null
    return surah to ayah
  }

  private fun sortVerseKeys(keys: Collection<String>): List<String> {
    return keys.distinct()
      .sortedWith(
        compareBy<String>(
          { parseVerseKeyPair(it)?.first ?: Int.MAX_VALUE },
          { parseVerseKeyPair(it)?.second ?: Int.MAX_VALUE },
        ),
      )
  }

  private fun enumerateVerseRangeInclusive(
    anchorKey: String,
    targetKey: String,
    surahsById: Map<Int, SurahMeta>,
  ): List<String> {
    val a = parseVerseKeyPair(anchorKey) ?: return listOf(targetKey)
    val b = parseVerseKeyPair(targetKey) ?: return listOf(targetKey)
    val (startPair, endPair) = if (a.first < b.first || (a.first == b.first && a.second <= b.second)) {
      a to b
    } else {
      b to a
    }
    val out = ArrayList<String>()
    for (surah in startPair.first..endPair.first) {
      val fromAyah = if (surah == startPair.first) startPair.second else 1
      val maxAyahInSurah = surahsById[surah]?.versesCount
        ?: if (surah == endPair.first) endPair.second else fromAyah
      val toAyah = if (surah == endPair.first) endPair.second else maxAyahInSurah
      for (ayah in fromAyah..toAyah) {
        out.add("$surah:$ayah")
        if (out.size >= 500) return out
      }
    }
    return out
  }

  private fun compareVerseKeys(aKey: String, bKey: String): Int {
    val a = parseVerseKeyPair(aKey) ?: return aKey.compareTo(bKey)
    val b = parseVerseKeyPair(bKey) ?: return aKey.compareTo(bKey)
    val surahCmp = a.first.compareTo(b.first)
    return if (surahCmp != 0) surahCmp else a.second.compareTo(b.second)
  }

  fun onWordTapped(verseKey: String, pageNumber: Int, verseCodeV2Line: String) {
    if (_uiState.value.activeMushafIsPdf) return
    versePageHints[verseKey] = pageNumber
    if (verseCodeV2Line.isNotBlank()) {
      verseCodeV2Hints[verseKey] = verseCodeV2Line
    }
    viewModelScope.launch {
      val surahsMap = cachedSurahsById.ifEmpty {
        quranRepository.getSurahs().getOrDefault(emptyList()).associateBy { it.id }.also {
          if (it.isNotEmpty()) cachedSurahsById = it
        }
      }
      var updatedKeys: List<String> = emptyList()
      _uiState.update { st ->
        val current = st.selectedVerseKeys
        val next = when {
          current.isEmpty() -> listOf(verseKey)
          current.contains(verseKey) -> {
            when {
              current.size == 1 -> emptyList()
              verseKey == current.first() -> current.drop(1)
              verseKey == current.last() -> current.dropLast(1)
              else -> enumerateVerseRangeInclusive(current.first(), verseKey, surahsMap)
            }
          }
          else -> {
            val first = current.first()
            val last = current.last()
            val rangeStart = if (compareVerseKeys(verseKey, first) < 0) verseKey else first
            val rangeEnd = if (compareVerseKeys(verseKey, last) > 0) verseKey else last
            enumerateVerseRangeInclusive(rangeStart, rangeEnd, surahsMap)
          }
        }
        val nextAnchor = if (next.contains(verseKey)) verseKey else next.lastOrNull()
        updatedKeys = next
        st.copy(selectedVerseKeys = next, lastSelectedVerseKey = nextAnchor)
      }
      if (updatedKeys.isEmpty()) {
        _verseInsightsState.value = VerseInsightsUiState.Hidden
      } else if (_verseInsightsState.value !is VerseInsightsUiState.Hidden) {
        openInsightsForSelectedAyahs()
      }
    }
  }

  fun onWordLongPressed(verseKey: String, pageNumber: Int, verseCodeV2Line: String) {
    if (_uiState.value.activeMushafIsPdf) return
    versePageHints[verseKey] = pageNumber
    if (verseCodeV2Line.isNotBlank()) {
      verseCodeV2Hints[verseKey] = verseCodeV2Line
    }
    viewModelScope.launch {
      val surahsMap = cachedSurahsById.ifEmpty {
        quranRepository.getSurahs().getOrDefault(emptyList()).associateBy { it.id }.also {
          if (it.isNotEmpty()) cachedSurahsById = it
        }
      }
      val snapshot = _uiState.value
      val current = snapshot.selectedVerseKeys
      val rangeKeys = if (current.isEmpty()) {
        listOf(verseKey)
      } else {
        val anchor = snapshot.lastSelectedVerseKey ?: current.firstOrNull() ?: verseKey
        enumerateVerseRangeInclusive(anchor, verseKey, surahsMap)
      }
      var updatedKeys: List<String> = emptyList()
      _uiState.update { st ->
        val next = sortVerseKeys(if (current.isEmpty()) rangeKeys else st.selectedVerseKeys + rangeKeys)
        updatedKeys = next
        st.copy(selectedVerseKeys = next, lastSelectedVerseKey = verseKey)
      }
      if (updatedKeys.isNotEmpty() && _verseInsightsState.value !is VerseInsightsUiState.Hidden) {
        openInsightsForSelectedAyahs()
      }
    }
  }

  fun onSelectionHandleDragged(
    isStart: Boolean,
    targetVerseKey: String,
    pageNumber: Int,
    verseCodeV2Line: String,
  ) {
    if (_uiState.value.activeMushafIsPdf) return
    versePageHints[targetVerseKey] = pageNumber
    if (verseCodeV2Line.isNotBlank()) {
      verseCodeV2Hints[targetVerseKey] = verseCodeV2Line
    }
    val surahsMap = cachedSurahsById
    if (surahsMap.isEmpty()) {
      viewModelScope.launch {
        val loaded = quranRepository.getSurahs().getOrDefault(emptyList()).associateBy { it.id }.also {
          if (it.isNotEmpty()) cachedSurahsById = it
        }
        applySelectionHandleRange(isStart, targetVerseKey, loaded)
      }
    } else {
      applySelectionHandleRange(isStart, targetVerseKey, surahsMap)
    }
  }

  private fun applySelectionHandleRange(
    isStart: Boolean,
    targetVerseKey: String,
    surahsMap: Map<Int, SurahMeta>,
  ) {
    var changed = false
    _uiState.update { st ->
      val current = st.selectedVerseKeys
      if (current.isEmpty()) return@update st
      val anchorOther = if (isStart) current.last() else current.first()
      val next = enumerateVerseRangeInclusive(targetVerseKey, anchorOther, surahsMap)
      if (next == current) return@update st
      changed = true
      st.copy(selectedVerseKeys = next, lastSelectedVerseKey = targetVerseKey)
    }
    if (changed && _verseInsightsState.value !is VerseInsightsUiState.Hidden) {
      openInsightsForSelectedAyahs()
    }
  }

  fun clearVerseSelection() {
    _uiState.update { it.copy(selectedVerseKeys = emptyList(), lastSelectedVerseKey = null) }
    _verseInsightsState.value = VerseInsightsUiState.Hidden
  }

  fun ensureTafsirCatalogLoaded(forceRefresh: Boolean = false) {
    viewModelScope.launch {
      tafsirRegistryRepository.ensureCatalogLoaded(forceRefresh = forceRefresh)
    }
  }

  fun startOrResumeTafsirDownload(
    edition: TafsirEditionInfo,
    targetOverride: StorageTarget? = null,
  ) {
    tafsirRegistryRepository.startOrResumeDownload(edition, targetOverride = targetOverride) {
      preferences.setTafsirEditionChecked(edition.id, true)
      if (_verseInsightsState.value !is VerseInsightsUiState.Hidden) {
        openInsightsForSelectedAyahs()
      }
      if (creditsLoaded) {
        ensureCreditsLoaded(forceRefresh = true)
      }
    }
  }

  fun pauseTafsirDownload(editionId: String) {
    tafsirRegistryRepository.pauseDownload(editionId)
  }

  fun cancelTafsirDownload(editionId: String) {
    tafsirRegistryRepository.cancelDownload(editionId)
  }

  fun updateDownloadedTafsir(downloaded: DownloadedTafsirEdition) {
    tafsirRegistryRepository.updateDownloadedEdition(downloaded) {
      if (_verseInsightsState.value !is VerseInsightsUiState.Hidden) {
        openInsightsForSelectedAyahs()
      }
      if (creditsLoaded) {
        ensureCreditsLoaded(forceRefresh = true)
      }
    }
  }

  fun deleteDownloadedTafsir(editionId: String) {
    viewModelScope.launch {
      tafsirRegistryRepository.deleteDownloadedEdition(editionId)
      preferences.setTafsirEditionChecked(editionId, false)
      if (_verseInsightsState.value !is VerseInsightsUiState.Hidden) {
        openInsightsForSelectedAyahs()
      }
      if (creditsLoaded) {
        ensureCreditsLoaded(forceRefresh = true)
      }
    }
  }

  fun toggleTafsirSourceChecked(editionId: String, checked: Boolean) {
    viewModelScope.launch {
      preferences.setTafsirEditionChecked(editionId, checked)
      if (_verseInsightsState.value !is VerseInsightsUiState.Hidden) {
        openInsightsForSelectedAyahs(overrideCheckedIds = if (checked) {
          checkedTafsirEditionIdsState.value + editionId
        } else {
          checkedTafsirEditionIdsState.value - editionId
        })
      }
    }
  }

  fun openInsightsForSelectedAyahs(overrideCheckedIds: Set<String>? = null) {
    val snapshot = _uiState.value
    if (snapshot.activeMushafIsPdf) return
    val orderedKeys = snapshot.selectedVerseKeys
    val primaryKey = orderedKeys.firstOrNull() ?: return
    val parts = parseVerseKeyPair(primaryKey) ?: return
    val surahId = parts.first
    val ayahNumber = parts.second
    val pageNumber = versePageHints[primaryKey] ?: snapshot.currentPage
    val surahName = snapshot.surahs.firstOrNull { it.id == surahId }?.nameArabic.orEmpty()
    val edition = snapshot.mushafEdition
    val useWhiteInk = snapshot.isDarkMode

    if (_verseInsightsState.value is VerseInsightsUiState.Hidden) {
      _verseInsightsState.value = VerseInsightsUiState.Loading(primaryKey, surahName, ayahNumber)
    }

    viewModelScope.launch {
      tafsirRegistryRepository.refreshLocalDownloadsSnapshot()
      val surahsMap = cachedSurahsById.ifEmpty {
        quranRepository.getSurahs().getOrDefault(emptyList()).associateBy { it.id }.also {
          if (it.isNotEmpty()) cachedSurahsById = it
        }
      }
      val pageFont = fontManager.loadPageFont(pageNumber, edition, useWhiteInk = useWhiteInk)
        ?: fontManager.loadPageFont(pageNumber, MushafEdition.MADINAH_1421, useWhiteInk = false)
      val downloaded = tafsirRegistryRepository.catalogState.value.downloadedEditions
      val checkedIds = overrideCheckedIds ?: preferences.stateFlow.first().checkedTafsirEditionIds
      val checkedEditions = downloaded.filter { it.editionId in checkedIds }

      val res = verseInsightsRepository.getMultiVerseInsights(
        orderedVerseKeys = orderedKeys,
        primaryPageNumber = pageNumber,
        surahsById = surahsMap,
        pageHints = versePageHints,
        codeV2Hints = verseCodeV2Hints,
        quranRepository = quranRepository,
        tafsirRegistryRepository = tafsirRegistryRepository,
        checkedEditions = checkedEditions,
      )
      res.onSuccess { insights ->
        _verseInsightsState.value = VerseInsightsUiState.Ready(
          insights = insights,
          surahName = surahName,
          pageTypeface = pageFont,
        )
      }.onFailure {
        _verseInsightsState.value = VerseInsightsUiState.Error(
          verseKey = primaryKey,
          message = "تعذر تحميل التفسير والترجمات",
        )
      }
    }
  }

  fun playFromSelectedAyahs() {
    val firstKey = _uiState.value.selectedVerseKeys.firstOrNull() ?: return
    val (surahId, ayahNumber) = parseVerseKeyPair(firstKey) ?: return
    playFromAyah(surahId, ayahNumber)
  }

  suspend fun toggleBookmarkForSelectedAyahs(): Pair<Boolean, Int> {
    val keys = _uiState.value.selectedVerseKeys
    if (keys.isEmpty()) return false to 0
    val fallbackPage = _uiState.value.currentPage
    val loadedPages = _pagesState.value
    val items = keys.mapNotNull { vk ->
      val (surahId, ayahNum) = parseVerseKeyPair(vk) ?: return@mapNotNull null
      val pageFromLoaded = loadedPages.entries.firstOrNull { (_, state) ->
        state is PageLoadState.Ready && state.renderedPage.verseHighlightRects.containsKey(vk)
      }?.key
      val pageNum = versePageHints[vk]
        ?: pageFromLoaded
        ?: quranRepository.getVersePageNumber(vk)
        ?: fallbackPage
      AyahBookmark(surahId = surahId, ayahNumber = ayahNum, pageNumber = pageNum)
    }
    if (items.isEmpty()) return false to 0
    val added = preferences.toggleAyahBookmarks(items)
    return added to items.size
  }

  suspend fun buildSharePayloadForSelectedAyahs(): Result<Pair<String, String>> {
    val keys = _uiState.value.selectedVerseKeys
    return quranRepository.getExactVersesForShare(
      orderedVerseKeys = keys,
      pageHints = versePageHints,
    )
  }

  suspend fun getCachedPageVerseEndpoints(pageNumber: Int): Pair<String?, String?> =
    quranRepository.getCachedPageVerseEndpoints(pageNumber)

  suspend fun getLocalCachedVerseSnippet(verseKey: String, hintPageNumber: Int?): String? =
    quranRepository.getLocalCachedExactVerseText(verseKey, hintPageNumber)

  fun dismissVerseInsights() {
    _verseInsightsState.value = VerseInsightsUiState.Hidden
  }

  private var mutashabihatJob: Job? = null
  private var menuMutashabihatJob: Job? = null

  fun prepareMenuMutashabihatCount(verseKey: String?) {
    menuMutashabihatJob?.cancel()
    if (verseKey.isNullOrBlank()) {
      _menuMutashabihatState.value = MenuMutashabihatState.Hidden
      return
    }
    val st = _uiState.value
    if (st.activeMushafIsPdf) {
      _menuMutashabihatState.value = MenuMutashabihatState.Hidden
      return
    }
    val activeMushafId = MushafRegistry.getByEdition(st.mushafEdition).id
    if (activeMushafId != "madinah_1421" && activeMushafId != "tajweed_v4") {
      _menuMutashabihatState.value = MenuMutashabihatState.Hidden
      return
    }
    val coord = MutashabihatIndex.parseVerseKey(verseKey)
    if (coord == null) {
      _menuMutashabihatState.value = MenuMutashabihatState.Hidden
      return
    }

    val cached = mutashabihatRepository.getCachedIndexOrNull()
    if (cached != null) {
      val count = cached.countDefaultMatches(
        surahId = coord.surahId,
        ayahNumber = coord.ayahNumber,
        minWords = MutashabihatResult.DEFAULT_MIN_CONSECUTIVE_WORDS,
      )
      _menuMutashabihatState.value = MenuMutashabihatState.Ready(verseKey = verseKey, count = count)
      return
    }

    _menuMutashabihatState.value = MenuMutashabihatState.Loading(verseKey)
    menuMutashabihatJob = viewModelScope.launch {
      mutashabihatRepository.ensureIndexReady(fallbackSurahs = _uiState.value.surahs)
        .onSuccess { index ->
          val count = withContext(Dispatchers.Default) {
            index.countDefaultMatches(
              surahId = coord.surahId,
              ayahNumber = coord.ayahNumber,
              minWords = MutashabihatResult.DEFAULT_MIN_CONSECUTIVE_WORDS,
            )
          }
          _menuMutashabihatState.value = MenuMutashabihatState.Ready(verseKey = verseKey, count = count)
        }
        .onFailure {
          _menuMutashabihatState.value = MenuMutashabihatState.Ready(verseKey = verseKey, count = 0)
        }
    }
  }

  fun openMutashabihatForVerse(verseKey: String) {
    val st = _uiState.value
    if (st.activeMushafIsPdf) return
    val activeMushafId = MushafRegistry.getByEdition(st.mushafEdition).id
    if (activeMushafId != "madinah_1421" && activeMushafId != "tajweed_v4") return
    val coord = MutashabihatIndex.parseVerseKey(verseKey) ?: return

    runMutashabihatQuery(
      surahId = coord.surahId,
      ayahNumber = coord.ayahNumber,
      minWords = MutashabihatResult.DEFAULT_MIN_CONSECUTIVE_WORDS,
      selectedWordRange = null,
      navigationDirection = 0,
      showLoadingWhenCached = false,
    )
  }

  fun navigateMutashabihatTo(surahId: Int, ayahNumber: Int, direction: Int) {
    val currentMin = (_mutashabihatState.value as? MutashabihatUiState.Ready)
      ?.result
      ?.minConsecutiveWords
      ?: MutashabihatResult.DEFAULT_MIN_CONSECUTIVE_WORDS

    runMutashabihatQuery(
      surahId = surahId,
      ayahNumber = ayahNumber,
      minWords = currentMin,
      selectedWordRange = null,
      navigationDirection = direction,
      showLoadingWhenCached = false,
    )
  }

  fun setMutashabihatMinWords(minWords: Int) {
    val ready = _mutashabihatState.value as? MutashabihatUiState.Ready ?: return
    val clamped = minWords.coerceIn(1, 5)
    if (ready.result.minConsecutiveWords == clamped && ready.result.selectedWordRange == null) return
    runMutashabihatQuery(
      surahId = ready.result.surahId,
      ayahNumber = ready.result.ayahNumber,
      minWords = clamped,
      selectedWordRange = null,
      navigationDirection = 0,
      showLoadingWhenCached = false,
    )
  }

  fun onMutashabihatWordTapped(tokenIndex: Int) {
    val ready = _mutashabihatState.value as? MutashabihatUiState.Ready ?: return
    val tokens = ready.result.currentWordTokens
    if (tokenIndex !in tokens.indices) return

    val prevRange = ready.result.selectedWordRange
    val nextRange: IntRange? = when {
      prevRange == null -> tokenIndex..tokenIndex
      prevRange.first == prevRange.last -> {
        if (tokenIndex == prevRange.first) {
          null
        } else {
          minOf(prevRange.first, tokenIndex)..maxOf(prevRange.first, tokenIndex)
        }
      }
      else -> tokenIndex..tokenIndex
    }

    runMutashabihatQuery(
      surahId = ready.result.surahId,
      ayahNumber = ready.result.ayahNumber,
      minWords = ready.result.minConsecutiveWords,
      selectedWordRange = nextRange,
      navigationDirection = 0,
      showLoadingWhenCached = false,
    )
  }

  fun clearMutashabihatWordSelection() {
    val ready = _mutashabihatState.value as? MutashabihatUiState.Ready ?: return
    if (ready.result.selectedWordRange == null) return
    runMutashabihatQuery(
      surahId = ready.result.surahId,
      ayahNumber = ready.result.ayahNumber,
      minWords = ready.result.minConsecutiveWords,
      selectedWordRange = null,
      navigationDirection = 0,
      showLoadingWhenCached = false,
    )
  }

  private fun runMutashabihatQuery(
    surahId: Int,
    ayahNumber: Int,
    minWords: Int,
    selectedWordRange: IntRange?,
    navigationDirection: Int,
    showLoadingWhenCached: Boolean,
  ) {
    mutashabihatJob?.cancel()
    val cached = mutashabihatRepository.getCachedIndexOrNull()
    if (cached == null || showLoadingWhenCached) {
      _mutashabihatState.value = MutashabihatUiState.Loading(surahId, ayahNumber)
    }

    mutashabihatJob = viewModelScope.launch {
      val indexResult = if (cached != null) {
        Result.success(cached)
      } else {
        mutashabihatRepository.ensureIndexReady(fallbackSurahs = _uiState.value.surahs)
      }

      indexResult
        .onSuccess { index ->
          val queryResult = withContext(Dispatchers.Default) {
            index.query(
              surahId = surahId,
              ayahNumber = ayahNumber,
              minConsecutiveWords = minWords,
              selectedWordRange = selectedWordRange,
            )
          }
          _mutashabihatState.value = MutashabihatUiState.Ready(
            result = queryResult,
            navigationDirection = navigationDirection,
          )
        }
        .onFailure {
          _mutashabihatState.value = MutashabihatUiState.Error(
            surahId = surahId,
            ayahNumber = ayahNumber,
            message = "تعذر تحميل بيانات المتشابهات",
          )
        }
    }
  }

  fun dismissMutashabihat() {
    mutashabihatJob?.cancel()
    _mutashabihatState.value = MutashabihatUiState.Hidden
  }

  fun openMutashabihatTargetInReader(verseKey: String, pageNumber: Int) {
    dismissMutashabihat()
    jumpToVerse(verseKey, pageNumber)
  }

  fun setTafsirFontSizeSp(sizeSp: Float) {
    val clamped = sizeSp.coerceIn(18f, 32f)
    viewModelScope.launch {
      preferences.setTafsirFontSizeSp(clamped)
    }
  }

  fun selectReciter(reciter: VerifiedReciter) {
    if (!reciter.isPlayable) return
    val rId = reciter.reciterId
    val mId = reciter.moshafId
    val mushafKey = currentMushafAudioKey()
    _uiState.update {
      it.copy(
        isListeningOtherRiwaya = false,
        activeOtherRiwayaName = null,
      )
    }
    viewModelScope.launch {
      preferences.clearOtherRiwayaChoice(mushafKey)
      if (rId != null && mId != null) {
        preferences.saveReciterPreferredMoshaf(rId, mId)
      }
    }
    ensurePlaybackConnected()
    val currentSurah = audioState.value.currentSurahId
    val surahToPlay = if (reciter.availableSurahs.contains(currentSurah)) {
      currentSurah
    } else {
      reciter.availableSurahs.minOrNull() ?: 1
    }
    playbackController.playSurah(reciter, surahToPlay, 0L, autoPlay = audioState.value.isPlaying)
  }

  fun selectReciterStyle(reciter: VerifiedReciter, style: ReciterMoshafStyle) {
    if (!reciter.isPlayable) return
    val updated = reciter.withSelectedStyle(style)
    _uiState.update { st ->
      fun replaceMatching(list: List<VerifiedReciter>): List<VerifiedReciter> {
        return list.map { item ->
          if (item.reciterId == reciter.reciterId && item.riwayaId == reciter.riwayaId) {
            updated
          } else {
            item
          }
        }
      }
      st.copy(
        primaryReciters = replaceMatching(st.primaryReciters),
        additionalReciters = replaceMatching(st.additionalReciters),
      )
    }
    selectReciter(updated)
  }

  fun openOtherRiwayaChooser() {
    _otherRiwayaChooserState.update {
      it.copy(
        isVisible = true,
        selectedRiwaya = null,
        reciters = emptyList(),
        recitersLoading = false,
        recitersError = null,
      )
    }
    if (_otherRiwayaChooserState.value.availableRiwayat.isEmpty()) {
      loadOtherRiwayatCatalog(forceRefresh = false)
    }
  }

  fun dismissOtherRiwayaChooser() {
    otherRiwayaRecitersJob?.cancel()
    _otherRiwayaChooserState.update {
      it.copy(
        isVisible = false,
        selectedRiwaya = null,
        recitersLoading = false,
        recitersError = null,
      )
    }
  }

  fun loadOtherRiwayatCatalog(forceRefresh: Boolean = false) {
    if (!forceRefresh && otherRiwayatJob?.isActive == true) return
    otherRiwayatJob?.cancel()
    otherRiwayatJob = viewModelScope.launch {
      _otherRiwayaChooserState.update {
        it.copy(
          riwayatLoading = true,
          riwayatError = null,
        )
      }
      val res = audioRepository.getAvailableOtherRiwayat(forceRefresh = forceRefresh)
      res.onSuccess { list ->
        _otherRiwayaChooserState.update {
          it.copy(
            availableRiwayat = list,
            riwayatLoading = false,
            riwayatError = null,
          )
        }
      }.onFailure { err ->
        _otherRiwayaChooserState.update { st ->
          st.copy(
            riwayatLoading = false,
            riwayatError = err.localizedMessage?.takeIf { m -> m.isNotBlank() }
              ?: "تعذر تحميل قائمة القراءات، تحقق من الاتصال بالإنترنت",
          )
        }
      }
    }
  }

  fun selectChooserRiwaya(riwaya: Mp3QuranRiwayaInfo, forceRefresh: Boolean = false) {
    otherRiwayaRecitersJob?.cancel()
    _otherRiwayaChooserState.update {
      it.copy(
        selectedRiwaya = riwaya,
        reciters = emptyList(),
        recitersLoading = true,
        recitersError = null,
      )
    }
    otherRiwayaRecitersJob = viewModelScope.launch {
      val preferredByReciterId = preferences.stateFlow.first().reciterPreferredMoshafIds
      val res = audioRepository.getRecitersForOtherRiwaya(
        riwayaId = riwaya.id,
        riwayaName = riwaya.name,
        forceRefresh = forceRefresh,
      )
      if (_otherRiwayaChooserState.value.selectedRiwaya?.id != riwaya.id) return@launch
      res.onSuccess { rawList ->
        val styled = applyPreferredStyles(rawList, preferredByReciterId)
        _otherRiwayaChooserState.update {
          it.copy(
            reciters = styled,
            recitersLoading = false,
            recitersError = null,
          )
        }
      }.onFailure { err ->
        _otherRiwayaChooserState.update {
          it.copy(
            reciters = emptyList(),
            recitersLoading = false,
            recitersError = err.localizedMessage?.takeIf { m -> m.isNotBlank() }
              ?: "تعذر تحميل قراء هذه الرواية، تحقق من الاتصال بالإنترنت",
          )
        }
      }
    }
  }

  fun clearChooserRiwaya() {
    otherRiwayaRecitersJob?.cancel()
    _otherRiwayaChooserState.update {
      it.copy(
        selectedRiwaya = null,
        reciters = emptyList(),
        recitersLoading = false,
        recitersError = null,
      )
    }
  }

  fun selectOtherRiwayaReciter(reciter: VerifiedReciter) {
    if (!reciter.isPlayable) return
    val chosenRiwaya = _otherRiwayaChooserState.value.selectedRiwaya
    val riwayaId = chosenRiwaya?.id ?: reciter.riwayaId ?: 1
    val riwayaName = chosenRiwaya?.name?.takeIf { it.isNotBlank() }
      ?: reciter.riwayaName.ifBlank { "حفص عن عاصم" }
    val effectiveReciter = reciter.copy(
      riwayaId = riwayaId,
      riwayaName = riwayaName,
    )
    val mushafKey = currentMushafAudioKey()
    val rId = effectiveReciter.reciterId
    val mId = effectiveReciter.moshafId
    viewModelScope.launch {
      if (rId != null && mId != null) {
        preferences.saveReciterPreferredMoshaf(rId, mId)
      }
      preferences.saveOtherRiwayaChoice(
        mushafKey = mushafKey,
        choice = SavedOtherRiwayaChoice(
          riwayaId = riwayaId,
          riwayaName = riwayaName,
          reciterKey = effectiveReciter.key,
          reciterId = rId,
          moshafId = mId,
          displayName = effectiveReciter.displayName,
          moshafName = effectiveReciter.moshafName,
        ),
      )
    }
    _uiState.update {
      it.copy(
        isListeningOtherRiwaya = true,
        activeOtherRiwayaName = riwayaName,
      )
    }
    _otherRiwayaChooserState.update {
      it.copy(
        isVisible = false,
        selectedRiwaya = null,
        reciters = emptyList(),
        recitersLoading = false,
        recitersError = null,
      )
    }
    ensurePlaybackConnected()
    val currentSurah = audioState.value.currentSurahId.takeIf { it in 1..114 } ?: 1
    val surahToPlay = if (effectiveReciter.availableSurahs.contains(currentSurah)) {
      currentSurah
    } else {
      effectiveReciter.availableSurahs.minOrNull() ?: 1
    }
    playbackController.playSurah(
      reciter = effectiveReciter,
      surahId = surahToPlay,
      startPositionMs = 0L,
      autoPlay = true,
    )
  }

  fun selectOtherRiwayaReciterStyle(reciter: VerifiedReciter, style: ReciterMoshafStyle) {
    if (!reciter.isPlayable) return
    val updated = reciter.withSelectedStyle(style)
    _otherRiwayaChooserState.update { st ->
      st.copy(
        reciters = st.reciters.map { item ->
          if (item.reciterId == reciter.reciterId && item.riwayaId == reciter.riwayaId) updated else item
        },
      )
    }
    selectOtherRiwayaReciter(updated)
  }

  fun returnToMushafReciter() {
    val snapshot = _uiState.value
    if (!snapshot.mushafHasOwnReciters) return
    val mushafKey = currentMushafAudioKey(snapshot)
    val wasPlaying = audioState.value.isPlaying
    val currentSurah = audioState.value.currentSurahId.takeIf { it in 1..114 } ?: 1
    _uiState.update {
      it.copy(
        isListeningOtherRiwaya = false,
        activeOtherRiwayaName = null,
      )
    }
    viewModelScope.launch {
      preferences.clearOtherRiwayaChoice(mushafKey)
      val saved = preferences.stateFlow.first()
      val ownPlayable = (_uiState.value.primaryReciters + _uiState.value.additionalReciters).filter { it.isPlayable }
      val restored = findRestoredReciter(ownPlayable, saved.selectedReciterKey)
      if (restored != null) {
        ensurePlaybackConnected()
        val surahToPlay = if (restored.availableSurahs.contains(currentSurah)) {
          currentSurah
        } else {
          restored.availableSurahs.minOrNull() ?: 1
        }
        if (wasPlaying) {
          playbackController.playSurah(restored, surahToPlay, 0L, autoPlay = true)
        } else {
          playbackController.restoreSelectionWithoutPlaying(
            reciter = restored,
            surahId = surahToPlay,
            positionMs = 0L,
            speed = audioState.value.playbackSpeed,
          )
        }
      } else {
        reloadRecitersForCurrentState(forceRefresh = false)
      }
    }
  }

  fun playSurah(surahId: Int) {
    ensurePlaybackConnected()
    val reciter = audioState.value.currentReciter
      ?: (_uiState.value.primaryReciters + _uiState.value.additionalReciters).firstOrNull { it.isPlayable }
      ?: return
    playbackController.playSurah(reciter, surahId, 0L, autoPlay = true, clearActiveRange = true)
  }

  fun playAyahRange(range: RecitationRange) {
    ensurePlaybackConnected()
    val startSurah = minOf(range.startSurah, range.endSurah)
    val startAyah = if (range.startSurah <= range.endSurah) {
      if (range.startSurah == range.endSurah) minOf(range.startAyah, range.endAyah) else range.startAyah
    } else {
      range.endAyah
    }
    followPlayingVersePage("$startSurah:$startAyah")
    playbackController.playRange(range)
  }

  fun playSingleAyah(surahId: Int, ayahNumber: Int) {
    ensurePlaybackConnected()
    followPlayingVersePage("$surahId:$ayahNumber")
    playbackController.playFromAyah(surahId, ayahNumber, endAyahNumber = ayahNumber)
  }

  fun playFromAyah(surahId: Int, ayahNumber: Int) {
    ensurePlaybackConnected()
    followPlayingVersePage("$surahId:$ayahNumber")
    playbackController.playFromAyah(surahId, ayahNumber, endAyahNumber = null)
  }

  fun clearAyahRange() {
    playbackController.clearRange()
  }

  fun downloadSurahAudio(surahId: Int) {
    val reciter = audioState.value.currentReciter ?: return
    downloadSingleSurahForReciter(reciter, surahId)
  }

  fun deleteDownloadedSurahAudio(surahId: Int) {
    val reciter = audioState.value.currentReciter ?: return
    deleteSurahForReciter(reciter.key, surahId)
  }

  fun ensureAllDownloadableRecitersLoaded(forceRefresh: Boolean = false) {
    val current = _downloadableRecitersState.value
    if (!forceRefresh && (current.reciters.isNotEmpty() || downloadableRecitersJob?.isActive == true)) {
      return
    }
    downloadableRecitersJob?.cancel()
    downloadableRecitersJob = viewModelScope.launch {
      _downloadableRecitersState.update { it.copy(isLoading = it.reciters.isEmpty(), errorMessage = null) }
      audioCacheManager.refreshDownloadedKeys()
      val fastHafs = audioRepository.getHafsDownloadableRecitersFast().getOrDefault(emptyList())
      if (fastHafs.isNotEmpty()) {
        _downloadableRecitersState.value = DownloadableRecitersUiState(
          reciters = fastHafs,
          isLoading = false,
          errorMessage = null,
        )
      }
      val manifestEntries = _uiState.value.pdfMushafs.ifEmpty {
        pdfMushafRepository.readCachedManifestOrEmpty().ifEmpty {
          pdfMushafRepository.fetchManifest(forceRefresh = false).getOrDefault(emptyList())
        }
      }
      if (_uiState.value.pdfMushafs.isEmpty() && manifestEntries.isNotEmpty()) {
        _uiState.update { it.copy(pdfMushafs = manifestEntries) }
      }
      val manifestRiwayaIds = manifestEntries.flatMap { it.apiRiwayaIds }.distinct()
      val res = audioRepository.getAllDownloadableRecitersCatalog(manifestRiwayaIds)
      res.onSuccess { list ->
        _downloadableRecitersState.value = DownloadableRecitersUiState(
          reciters = list,
          isLoading = false,
          errorMessage = null,
        )
      }.onFailure {
        _downloadableRecitersState.update { st ->
          st.copy(
            isLoading = false,
            errorMessage = if (st.reciters.isEmpty()) "تعذر تحميل قائمة القراء" else null,
          )
        }
      }
    }
  }

  fun downloadSingleSurahForReciter(
    reciter: VerifiedReciter,
    surahId: Int,
    targetOverride: StorageTarget? = null,
  ) {
    val url = audioRepository.buildSurahMp3Url(reciter, surahId) ?: return
    val surahName = cachedSurahsById[surahId]?.nameArabic
      ?: _uiState.value.surahs.firstOrNull { it.id == surahId }?.nameArabic.orEmpty()
    audioDownloadManager.enqueueSingleSurah(
      reciter = reciter,
      surahId = surahId,
      surahName = surahName,
      url = url,
      targetOverride = targetOverride,
    )
  }

  fun cancelSurahDownloadForReciter(reciterKey: String, surahId: Int) {
    audioDownloadManager.cancelSurah(reciterKey, surahId)
  }

  fun downloadAllSurahsForReciter(
    reciter: VerifiedReciter,
    targetOverride: StorageTarget? = null,
  ) {
    val surahNames = cachedSurahsById.mapValues { it.value.nameArabic }
      .ifEmpty { _uiState.value.surahs.associate { it.id to it.nameArabic } }
    audioDownloadManager.enqueueReciterBatch(
      reciter = reciter,
      surahNamesById = surahNames,
      urlBuilder = { r, sId -> audioRepository.buildSurahMp3Url(r, sId) },
      targetOverride = targetOverride,
    )
  }

  fun cancelAllDownloadsForReciter(reciterKey: String) {
    audioDownloadManager.cancelReciter(reciterKey)
  }

  fun deleteSurahForReciter(reciterKey: String, surahId: Int) {
    audioDownloadManager.deleteSurah(reciterKey, surahId)
  }

  fun deleteAllSurahsForReciter(reciterKey: String) {
    audioDownloadManager.deleteAllForReciter(reciterKey)
  }

  fun clearAudioLowStorageMessage() {
    audioDownloadManager.clearLowStorageMessage()
  }

  fun setBetaChannelEnabled(enabled: Boolean) {
    viewModelScope.launch {
      preferences.setBetaChannelEnabled(enabled)
    }
  }

  fun unlockBetaChannel() {
    viewModelScope.launch {
      preferences.setBetaChannelUnlocked(true)
    }
  }

  fun checkForUpdates() {
    appUpdateManager.checkForUpdates(betaChannelEnabledState.value)
  }

  fun downloadUpdate(update: AppUpdateState.UpdateAvailable) {
    appUpdateManager.startDownloadAndInstall(update)
  }

  fun pauseUpdateDownload() {
    appUpdateManager.pauseDownload()
  }

  fun resumeUpdateDownload() {
    appUpdateManager.resumeDownload()
  }

  fun openReadyUpdateInstall(apkPath: String? = null) {
    appUpdateManager.openReadyUpdateInstall(apkPath)
  }

  fun cancelUpdateDownload() {
    appUpdateManager.cancelDownload()
  }

  fun openUnknownSourcesSettings(activity: android.app.Activity? = null, markLaunchedFromAuto: Boolean = false) {
    appUpdateManager.openUnknownSourcesSettings(activity, markLaunchedFromAuto)
  }

  fun resumePendingUpdateInstall() {
    appUpdateManager.resumePendingInstallIfNeeded()
  }

  fun launchApkInstaller(activity: android.app.Activity?, apkFile: java.io.File) {
    appUpdateManager.launchApkInstallerFromUi(activity, apkFile)
  }

  fun dismissUpdateDialog() {
    appUpdateManager.dismiss()
  }

  fun refreshStorageHealth() {
    viewModelScope.launch {
      storageLocationManager.refreshHealthAndVolumes()
      localHotCacheManager.refreshUsageAsync()
      pdfMushafRepository.refreshOfflineDownloadedIds()
      audioCacheManager.refreshDownloadedKeys(force = true)
      tafsirRegistryRepository.refreshLocalDownloadsSnapshot()
    }
  }

  fun setHotCacheMaxBytes(maxBytes: Long) {
    viewModelScope.launch {
      preferences.setHotCacheMaxBytes(maxBytes)
      localHotCacheManager.setMaxBytes(maxBytes)
    }
  }

  fun clearLocalHotCache() {
    viewModelScope.launch {
      localHotCacheManager.clearAllCachedCopies()
      storageLocationManager.cleanupSafPdfTempForMushaf(null)
    }
  }

  fun setGlobalStorageTarget(target: StorageTarget) {
    storageLocationManager.setGlobalTarget(target)
    refreshStorageHealth()
  }

  fun setCategoryStorageTarget(category: StorageCategory, target: StorageTarget?) {
    storageLocationManager.setCategoryTarget(category, target)
    refreshStorageHealth()
  }

  fun setAllowExternalForTextMushafs(allow: Boolean) {
    storageLocationManager.setAllowExternalForTextMushafs(allow)
  }

  fun isRiskySafUri(uri: android.net.Uri): Boolean =
    storageLocationManager.isRiskyFolderUri(uri)

  fun registerSafTreeAndSelect(uri: android.net.Uri, categoryOrNull: StorageCategory?) {
    val target = storageLocationManager.takePersistableSafTreePermission(uri)
    if (categoryOrNull == null) {
      storageLocationManager.setGlobalTarget(target)
    } else {
      storageLocationManager.setCategoryTarget(categoryOrNull, target)
    }
    refreshStorageHealth()
  }

  fun registerSafTreeForTargetCallback(uri: android.net.Uri): StorageTarget {
    val target = storageLocationManager.takePersistableSafTreePermission(uri)
    refreshStorageHealth()
    return target
  }

  fun startMigrateExistingContent(destinationTarget: StorageTarget) {
    viewModelScope.launch {
      storageLocationManager.startMigrateExistingContent(destinationTarget)
      refreshStorageHealth()
    }
  }

  fun cancelStorageMigration() {
    storageLocationManager.cancelMigration()
  }

  fun confirmDeleteMigratedSources() {
    viewModelScope.launch {
      storageLocationManager.confirmDeleteMigratedSources()
      refreshStorageHealth()
    }
  }

  fun keepMigratedSources() {
    storageLocationManager.keepMigratedSources()
  }

  fun dismissStorageMigrationStatus() {
    storageLocationManager.dismissMigrationStatus()
  }

  fun setAllowMobileDataDownloads(allowed: Boolean) {
    downloadPreferences.setAllowMobileDataDownloads(allowed)
    if (unifiedDownloadQueueStore.hasUnfinishedWork()) {
      UnifiedDownloadWorker.scheduleIfPending(getApplication())
    }
  }

  fun pauseUnifiedDownload(id: String) {
    unifiedDownloadQueueStore.pauseItem(id)
    if (!unifiedDownloadQueueStore.hasRunnableOrNetworkWaitingWork()) {
      DownloadNotificationHelper.cancelUnifiedQueueNotification(getApplication())
    }
  }

  fun resumeUnifiedDownload(id: String) {
    unifiedDownloadQueueStore.resumeItem(id)
    UnifiedDownloadWorker.enqueueImmediateConnected(getApplication())
  }

  fun cancelUnifiedDownload(id: String) {
    val removed = unifiedDownloadQueueStore.cancelItem(id)
    if (removed != null) {
      viewModelScope.launch(Dispatchers.IO) {
        UnifiedDownloadExecutor.cleanupPartFilesForCanceledItem(getApplication(), removed)
      }
    }
    if (!unifiedDownloadQueueStore.hasUnfinishedWork()) {
      DownloadNotificationHelper.cancelUnifiedQueueNotification(getApplication())
    }
  }

  fun retryUnifiedDownload(id: String) {
    unifiedDownloadQueueStore.retryItem(id)
    UnifiedDownloadWorker.enqueueImmediateConnected(getApplication())
  }

  fun pauseAllUnifiedDownloads() {
    unifiedDownloadQueueStore.pauseAll()
    DownloadNotificationHelper.cancelUnifiedQueueNotification(getApplication())
  }

  fun resumeAllUnifiedDownloads() {
    unifiedDownloadQueueStore.resumeAll()
    UnifiedDownloadWorker.enqueueImmediateConnected(getApplication())
  }

  fun cancelAllUnifiedDownloads() {
    val removed = unifiedDownloadQueueStore.cancelAll()
    if (removed.isNotEmpty()) {
      viewModelScope.launch(Dispatchers.IO) {
        removed.forEach { UnifiedDownloadExecutor.cleanupPartFilesForCanceledItem(getApplication(), it) }
      }
    }
    DownloadNotificationHelper.cancelUnifiedQueueNotification(getApplication())
  }

  fun clearCompletedUnifiedDownloads() {
    unifiedDownloadQueueStore.clearCompleted()
  }

  fun retryAllFailedUnifiedDownloads() {
    unifiedDownloadQueueStore.retryAllFailed()
    UnifiedDownloadWorker.enqueueImmediateConnected(getApplication())
  }

  override fun onCleared() {
    pdfRendererBridge.closeBlocking()
    appUpdateManager.release()
    playbackController.release()
    super.onCleared()
  }
}
