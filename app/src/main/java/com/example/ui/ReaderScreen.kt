package com.example.ui

import android.Manifest
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import com.example.R
import com.example.ui.components.FullReciterManagerScreen
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Brightness4
import androidx.compose.material.icons.filled.Brightness7
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ColorLens
import androidx.compose.material.icons.filled.CompareArrows
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.audio.Mp3QuranRiwayaInfo
import com.example.data.audio.RecitationRange
import com.example.data.audio.ReciterMoshafStyle
import com.example.data.audio.ReciterStorageSummary
import com.example.data.audio.VerifiedReciter
import com.example.data.prayer.PrayerAlarmConfig
import com.example.data.prayer.PrayerAlarmMode
import com.example.data.prayer.PrayerType
import com.example.data.prayer.buildAlarmConfigForMuezzinRecording
import com.example.MainActivity
import com.example.data.prefs.BackgroundTheme
import com.example.data.prefs.ExtendedPdfPageSizeMode
import com.example.data.prefs.PageViewMode
import com.example.data.prefs.ReaderPreferences
import com.example.data.quran.MushafDownloadState
import com.example.data.quran.MushafEdition
import com.example.data.quran.MushafRegistry
import com.example.data.quran.SurahMeta
import com.example.player.AudioPlaybackUiState
import com.example.ui.components.AdhanAlarmsManagementSheet
import com.example.ui.components.AdhkarCategoryScreen
import com.example.ui.components.AdhkarHomeScreen
import com.example.ui.components.AdhkarRoute
import com.example.ui.components.AdhkarSettingsSheet
import com.example.ui.components.rememberAdhkarNavState
import com.example.ui.components.AudioPickerSheetMode
import com.example.ui.components.CompactDockedAudioPlayer
import com.example.ui.components.CompactRecitersPopup
import com.example.ui.components.CreditsAndIntegrityDialog
import com.example.ui.components.DownloadsManagerScreen
import com.example.ui.components.FullScreenQuranIndex
import com.example.ui.components.InsightsSourceFilter
import com.example.data.adhkar.AdhkarReminderCategoryResolver
import com.example.data.adhkar.AdhkarReminderType
import com.example.data.bookmarks.BookmarkColorTag
import com.example.data.mutashabihat.MenuMutashabihatState
import com.example.data.mutashabihat.MutashabihatUiState
import com.example.ui.components.AdhkarRemindersScreen
import com.example.ui.components.BookmarkNoteEditorDialog
import com.example.ui.components.BookmarksNotesScreen
import com.example.ui.components.KhatmaScreen
import com.example.ui.components.MuadhinPickerSheet
import com.example.ui.components.MushafPageFrame
import com.example.ui.components.MushafSelectorScreen
import com.example.ui.components.MushafsManagerScreen
import com.example.ui.components.MutashabihatScreen
import com.example.ui.components.formatMutashabihatMenuLabel
import com.example.ui.components.OtherRiwayaChooserSheet
import com.example.ui.components.PageSelectionRootRect
import com.example.ui.components.PlaybackControlSheet
import com.example.ui.components.PrayerHomeScreen
import com.example.ui.components.PrayerSoundConfigSheet
import com.example.ui.components.QiblaScreen
import com.example.ui.components.ReaderBottomAudioButtons
import com.example.ui.components.ReciterDownloadsScreen
import com.example.ui.components.ReciterPickerSheet
import com.example.ui.components.SettingsSheet
import com.example.ui.components.TafsirTranslationsManagerScreen
import com.example.ui.components.TajweedLegendSheet
import com.example.ui.components.TasbihScreen
import com.example.ui.components.VerseInsightsSheet
import com.example.ui.components.YourDayScreen
import com.example.ui.components.qabasatPageEnterTransition
import com.example.ui.components.qabasatPageExitTransition
import com.example.ui.components.rememberNotificationPermissionRequester
import com.example.ui.components.rememberShouldReduceAnimations
import com.example.ui.navigation.AppSection
import com.example.ui.navigation.QabasatBottomNavigationBar
import com.example.ui.navigation.QabasatSideNavigationRail
import com.example.ui.theme.AmiriFontFamily
import com.example.ui.theme.QabasatNightGold
import com.example.update.AppUpdateState
import com.example.viewmodel.AdhkarRemindersViewModel
import com.example.viewmodel.AdhkarViewModel
import com.example.viewmodel.BookmarksNotesViewModel
import com.example.viewmodel.KhatmaActiveMushafInfo
import com.example.viewmodel.KhatmaViewModel
import com.example.viewmodel.OtherRiwayaChooserUiState
import com.example.viewmodel.PageLoadState
import com.example.viewmodel.PrayerTimesViewModel
import com.example.viewmodel.QabasatViewModel
import com.example.viewmodel.QiblaViewModel
import com.example.viewmodel.TasbihViewModel
import com.example.viewmodel.VerseInsightsUiState
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private const val MUSHAF_PAGE_ASPECT_RATIO = 0.62f

private data class ReaderBookmarkNoteDraft(
  val surahId: Int,
  val surahNameAr: String,
  val ayahNumber: Int,
  val pageNumber: Int,
  val mushafKey: String,
  val mushafId: String,
  val mushafIsPdf: Boolean,
  val mushafLabel: String,
  val existingNote: String,
  val existingColor: BookmarkColorTag,
)

private enum class ReaderAudioSheet {
  RECITERS,
  PLAYBACK,
}

private enum class PendingMushafDestination {
  INDEX,
  READER,
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
  is Activity -> this
  is ContextWrapper -> baseContext.findActivity()
  else -> null
}

internal fun resolveEffectiveTwoPageMode(
  pageViewMode: PageViewMode,
  isLandscape: Boolean,
  isExtendedQiraatMushaf: Boolean,
): Boolean {
  if (isExtendedQiraatMushaf) return false
  return when (pageViewMode) {
    PageViewMode.AUTO -> isLandscape
    PageViewMode.SINGLE -> false
    PageViewMode.TWO_PAGES -> true
  }
}

@Composable
fun ReaderScreen(
  viewModel: QabasatViewModel,
  widgetNavRequest: com.example.WidgetNavRequest? = null,
  onConsumeWidgetNavRequest: () -> Unit = {},
) {
  ReaderScreenContent(
    viewModel = viewModel,
    widgetNavRequest = widgetNavRequest,
    onConsumeWidgetNavRequest = onConsumeWidgetNavRequest,
  )
}

@Composable
private fun ReaderScreenContent(
  viewModel: QabasatViewModel,
  widgetNavRequest: com.example.WidgetNavRequest? = null,
  onConsumeWidgetNavRequest: () -> Unit = {},
  prayerViewModel: PrayerTimesViewModel = viewModel(),
  qiblaViewModel: QiblaViewModel = viewModel(),
  adhkarViewModel: AdhkarViewModel = viewModel(),
  khatmaViewModel: KhatmaViewModel = viewModel(),
  adhkarRemindersViewModel: AdhkarRemindersViewModel = viewModel(),
  bookmarksNotesViewModel: BookmarksNotesViewModel = viewModel(),
  tasbihViewModel: TasbihViewModel = viewModel(),
) {
  val uiState by viewModel.uiState.collectAsStateWithLifecycle()
  val adhkarUiState by adhkarViewModel.uiState.collectAsStateWithLifecycle()
  val khatmaUiState by khatmaViewModel.uiState.collectAsStateWithLifecycle()
  val adhkarRemindersUiState by adhkarRemindersViewModel.uiState.collectAsStateWithLifecycle()
  val bookmarksNotesUiState by bookmarksNotesViewModel.uiState.collectAsStateWithLifecycle()
  val tasbihUiState by tasbihViewModel.uiState.collectAsStateWithLifecycle()
  val downloadedKeys by viewModel.downloadedAudioKeys.collectAsStateWithLifecycle()
  val downloadProgress by viewModel.audioDownloadProgress.collectAsStateWithLifecycle()
  val audioReciterSummaries by viewModel.audioReciterSummaries.collectAsStateWithLifecycle()
  val otherRiwayaChooserState by viewModel.otherRiwayaChooserState.collectAsStateWithLifecycle()
  val activeVerseState: State<String?> = viewModel.activePlayingVerseKeyFlow.collectAsStateWithLifecycle()
  val selectedVerseKeysState: State<Set<String>> = viewModel.selectedVerseKeysFlow.collectAsStateWithLifecycle()
  val insightsState by viewModel.verseInsightsState.collectAsStateWithLifecycle()
  val isInsightsOpen = insightsState !is VerseInsightsUiState.Hidden
  val mutashabihatState by viewModel.mutashabihatState.collectAsStateWithLifecycle()
  val isMutashabihatOpen = mutashabihatState !is MutashabihatUiState.Hidden
  val menuMutashabihatState by viewModel.menuMutashabihatState.collectAsStateWithLifecycle()
  val activePlayingVerseKeyProvider = remember(activeVerseState, uiState.activeMushafHasPageToAyahMapping) {
    if (uiState.activeMushafHasPageToAyahMapping) {
      { activeVerseState.value }
    } else {
      { null }
    }
  }
  val selectedVerseKeysProvider = remember(selectedVerseKeysState) { { selectedVerseKeysState.value } }
  val selectedVerseKeys = selectedVerseKeysState.value

  val context = LocalContext.current
  val coroutineScope = rememberCoroutineScope()
  val isDarkTheme = uiState.isDarkMode
  val surahsById = remember(uiState.surahs) { uiState.surahs.associateBy { it.id } }
  val effectiveSurahsById = remember(uiState.effectiveIndexSurahs) {
    uiState.effectiveIndexSurahs.associateBy { it.id }
  }
  val bookmarkSet = remember(uiState.bookmarks) { uiState.bookmarks.toHashSet() }
  val ayahBookmarkKeySet = remember(uiState.ayahBookmarks) {
    uiState.ayahBookmarks.mapTo(HashSet()) { it.verseKey }
  }

  var isHomeOpen by rememberSaveable { mutableStateOf(true) }
  var isYourDayOpen by rememberSaveable { mutableStateOf(false) }
  var openedChildFromYourDay by rememberSaveable { mutableStateOf(false) }
  var isQiblaOpen by rememberSaveable { mutableStateOf(false) }
  var isAdhkarOpen by rememberSaveable { mutableStateOf(false) }
  var isKhatmaOpen by rememberSaveable { mutableStateOf(false) }
  var isAdhkarRemindersOpen by rememberSaveable { mutableStateOf(false) }
  var isBookmarksNotesOpen by rememberSaveable { mutableStateOf(false) }
  var isTasbihOpen by rememberSaveable { mutableStateOf(false) }
  var pendingBookmarkNoteDraft by remember { mutableStateOf<ReaderBookmarkNoteDraft?>(null) }
  val reduceAnimations = rememberShouldReduceAnimations()
  val adhkarNavState = rememberAdhkarNavState()
  val activeAdhkarCategoryRoute = adhkarNavState.currentRoute as? AdhkarRoute.Category
  var showAdhkarSettingsSheet by rememberSaveable { mutableStateOf(false) }
  var isIndexOpen by rememberSaveable { mutableStateOf(false) }
  var hasSelectedSurah by rememberSaveable { mutableStateOf(false) }
  var pendingMushafDestination by rememberSaveable { mutableStateOf<PendingMushafDestination?>(null) }
  val downloadedMushafIds by viewModel.downloadedMushafIdsState.collectAsStateWithLifecycle()
  val activeMushafIsPdf by viewModel.activeMushafIsPdfState.collectAsStateWithLifecycle()
  val offlinePdfIds by viewModel.offlinePdfIds.collectAsStateWithLifecycle()
  val mushafDownloadStates by viewModel.mushafDownloadManager.states.collectAsStateWithLifecycle()
  val hasDownloadedMushaf = downloadedMushafIds.isNotEmpty() || activeMushafIsPdf || offlinePdfIds.isNotEmpty()
  val hasPromptedNotificationPermission by viewModel.hasPromptedNotificationPermissionState.collectAsStateWithLifecycle()

  var isChromeVisible by rememberSaveable { mutableStateOf(true) }
  var isCompactPlayerDocked by rememberSaveable { mutableStateOf(false) }
  var showCompactReciterPopup by remember { mutableStateOf(false) }
  var activeAudioSheet by remember { mutableStateOf<ReaderAudioSheet?>(null) }
  var showSettingsSheet by remember { mutableStateOf(false) }
  var showMushafsManager by rememberSaveable { mutableStateOf(false) }
  var showRecitersManager by rememberSaveable { mutableStateOf(false) }
  var showTafsirManager by rememberSaveable { mutableStateOf(false) }
  var showDownloadsManager by rememberSaveable { mutableStateOf(false) }
  var showAdhanSettingsSheet by rememberSaveable { mutableStateOf(false) }
  var showMuadhinsSheetFromSettings by rememberSaveable { mutableStateOf(false) }
  var muadhinsTargetPrayerFromSettings by rememberSaveable { mutableStateOf<PrayerType?>(null) }
  var editingAdhanPrayer by rememberSaveable { mutableStateOf<PrayerType?>(null) }
  var downloadReciterKey by rememberSaveable { mutableStateOf<String?>(null) }
  var showTajweedLegend by remember { mutableStateOf(false) }
  var showCreditsDialog by remember { mutableStateOf(false) }
  var insightsInitialFilter by remember { mutableStateOf(InsightsSourceFilter.ALL) }
  val requestNotifPermissionIfNeeded = rememberNotificationPermissionRequester()
  val notifPermissionLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.RequestPermission(),
  ) { isGranted ->
    if (isGranted) {
      prayerViewModel.refreshAlarmsAndNotification()
    }
  }

  var rootOriginInWindow by remember { mutableStateOf(Offset.Zero) }
  var sheetTopInRootWindow by remember { mutableStateOf<Float?>(null) }
  val pageSelectionBoundsMap = remember { mutableStateMapOf<Int, PageSelectionRootRect>() }
  LaunchedEffect(selectedVerseKeys) {
    if (selectedVerseKeys.isEmpty()) {
      pageSelectionBoundsMap.clear()
    }
  }

  val isAudioPlaying by viewModel.isAudioPlayingFlow.collectAsStateWithLifecycle()
  LaunchedEffect(isAudioPlaying) {
    if (isAudioPlaying) {
      isCompactPlayerDocked = true
    }
  }
  LaunchedEffect(isChromeVisible, isIndexOpen, isHomeOpen, isYourDayOpen, isQiblaOpen, isAdhkarOpen, isKhatmaOpen, isAdhkarRemindersOpen, isBookmarksNotesOpen, isTasbihOpen) {
    if (!isChromeVisible || isIndexOpen || isHomeOpen || isYourDayOpen || isQiblaOpen || isAdhkarOpen || isKhatmaOpen || isAdhkarRemindersOpen || isBookmarksNotesOpen || isTasbihOpen) {
      showCompactReciterPopup = false
    }
  }
  LaunchedEffect(isAdhkarOpen) {
    if (isAdhkarOpen) {
      adhkarViewModel.onAdhkarSectionOpened()
    }
  }
  LaunchedEffect(isTasbihOpen) {
    if (isTasbihOpen) {
      tasbihViewModel.refreshTodayStats()
    }
  }

  var activeQuarterBannerText by remember { mutableStateOf<String?>(null) }

  val speeds = remember { listOf(0.75f, 1.0f, 1.15f, 1.25f) }
  val onCycleSpeed: (Float) -> Unit = remember(viewModel, speeds) {
    { currentSpeed ->
      val curIdx = speeds.indexOfFirst { kotlin.math.abs(it - currentSpeed) < 0.05f }
      val nextSpeed = speeds[(curIdx + 1) % speeds.size]
      viewModel.playbackController.setSpeed(nextSpeed)
    }
  }
  val onWordTapped: (String, Int, String) -> Unit = remember(viewModel) {
    { key, p, glyphs ->
      if (viewModel.uiState.value.selectedVerseKeys.isNotEmpty()) {
        viewModel.onWordTapped(key, p, glyphs)
      } else {
        isChromeVisible = !isChromeVisible
      }
    }
  }
  val onWordLongPressed: (String, Int, String) -> Unit = remember(viewModel) {
    { key, p, glyphs ->
      viewModel.onWordLongPressed(key, p, glyphs)
    }
  }
  val onSelectionHandleDragged: (Boolean, String, Int, String) -> Unit = remember(viewModel) {
    { isStart, targetKey, p, glyphs ->
      viewModel.onSelectionHandleDragged(isStart, targetKey, p, glyphs)
    }
  }
  val onToggleBookmark: (Int) -> Unit = remember(viewModel) { { p -> viewModel.toggleBookmark(p) } }
  val onRetryPage: (Int) -> Unit = remember(viewModel) { { p -> viewModel.retryPage(p) } }
  val onPageChangedCallback: (Int) -> Unit = remember(viewModel) { { p -> viewModel.onPageChanged(p) } }
  val onNonWordTapped: () -> Unit = remember(viewModel) {
    {
      if (viewModel.uiState.value.selectedVerseKeys.isNotEmpty()) {
        viewModel.clearVerseSelection()
      } else {
        isChromeVisible = !isChromeVisible
      }
    }
  }
  val onSelectionBoundsChanged: (Int, PageSelectionRootRect?) -> Unit = remember {
    { pageNum, rect ->
      if (rect == null) {
        pageSelectionBoundsMap.remove(pageNum)
      } else {
        pageSelectionBoundsMap[pageNum] = rect
      }
    }
  }
  val view = LocalView.current
  val appContext = LocalContext.current.applicationContext
  val lifecycleOwner = LocalLifecycleOwner.current
  var isAppResumed by remember {
    mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
  }
  DisposableEffect(lifecycleOwner) {
    val observer = LifecycleEventObserver { _, event ->
      when (event) {
        Lifecycle.Event.ON_RESUME -> isAppResumed = true
        Lifecycle.Event.ON_PAUSE -> isAppResumed = false
        else -> Unit
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose {
      lifecycleOwner.lifecycle.removeObserver(observer)
    }
  }
  LaunchedEffect(isAppResumed, isAdhkarOpen) {
    if (isAppResumed && isAdhkarOpen) {
      adhkarViewModel.onAppResumedInAdhkar()
    }
  }

  val isQuranScreenVisible =
    !isHomeOpen &&
    !isYourDayOpen &&
    !isQiblaOpen &&
    !isAdhkarOpen &&
    !isKhatmaOpen &&
    !isAdhkarRemindersOpen &&
    !isBookmarksNotesOpen &&
    !isTasbihOpen &&
    !showMushafsManager &&
    !showDownloadsManager &&
    pendingMushafDestination == null &&
    !showSettingsSheet &&
    !showAdhanSettingsSheet &&
    !showMuadhinsSheetFromSettings &&
    editingAdhanPrayer == null &&
    (isIndexOpen || hasDownloadedMushaf)

  val isAdhkarScreenVisible =
    isAdhkarOpen &&
    !isHomeOpen &&
    !isYourDayOpen &&
    !isQiblaOpen &&
    !isKhatmaOpen &&
    !isAdhkarRemindersOpen &&
    !isBookmarksNotesOpen &&
    !isTasbihOpen &&
    !isIndexOpen &&
    !showMushafsManager &&
    !showDownloadsManager &&
    pendingMushafDestination == null &&
    !showSettingsSheet &&
    !showAdhanSettingsSheet &&
    !showMuadhinsSheetFromSettings &&
    editingAdhanPrayer == null &&
    adhkarUiState.settings.keepScreenOn

  val isTasbihScreenVisible =
    isTasbihOpen &&
    !isIndexOpen &&
    !isKhatmaOpen &&
    !isAdhkarRemindersOpen &&
    !isBookmarksNotesOpen &&
    !showMushafsManager &&
    !showDownloadsManager &&
    pendingMushafDestination == null &&
    !showSettingsSheet &&
    !showAdhanSettingsSheet &&
    !showMuadhinsSheetFromSettings &&
    editingAdhanPrayer == null &&
    tasbihUiState.keepScreenOn

  val shouldKeepScreenOn = isAppResumed && (isQuranScreenVisible || isAdhkarScreenVisible || isTasbihScreenVisible)

  val textMushafMeta = remember(uiState.mushafEdition) { MushafRegistry.getByEdition(uiState.mushafEdition) }
  val activeMushafIdResolved = if (uiState.activeMushafIsPdf) {
    uiState.activePdfMushafId.orEmpty()
  } else {
    textMushafMeta.id
  }
  val activeMushafKeyResolved = ReaderPreferences.mushafAudioKey(
    activeMushafIsPdf = uiState.activeMushafIsPdf,
    activePdfMushafId = uiState.activePdfMushafId,
    activeTextMushafId = textMushafMeta.id,
  )
  val activeMushafLabelResolved = if (uiState.activeMushafIsPdf) {
    uiState.activePdfEntry?.riwayaAr?.takeIf { it.isNotBlank() } ?: "مصحف القراءات"
  } else {
    textMushafMeta.title
  }

  LaunchedEffect(Unit) {
    khatmaViewModel.attachVerseEndpointsProvider(viewModel::getCachedPageVerseEndpoints)
    bookmarksNotesViewModel.attachVerseSnippetProvider(viewModel::getLocalCachedVerseSnippet)
  }

  LaunchedEffect(
    activeMushafKeyResolved,
    activeMushafIdResolved,
    uiState.activeMushafIsPdf,
    activeMushafLabelResolved,
    uiState.activeMushafTotalPages,
    uiState.currentPage,
    uiState.activeMushafHasPageToAyahMapping,
    uiState.effectiveIndexSurahs,
  ) {
    khatmaViewModel.syncActiveMushaf(
      KhatmaActiveMushafInfo(
        mushafKey = activeMushafKeyResolved,
        mushafId = activeMushafIdResolved,
        mushafIsPdf = uiState.activeMushafIsPdf,
        mushafLabel = activeMushafLabelResolved,
        totalPages = uiState.activeMushafTotalPages,
        currentPage = uiState.currentPage,
        hasPageToAyahMapping = uiState.activeMushafHasPageToAyahMapping,
        surahs = uiState.effectiveIndexSurahs,
      ),
    )
  }

  val isReaderActuallyVisible =
    isQuranScreenVisible &&
      !isIndexOpen &&
      hasDownloadedMushaf

  LaunchedEffect(activeMushafKeyResolved, uiState.currentPage, isReaderActuallyVisible) {
    khatmaViewModel.onReaderPageVisited(
      mushafKey = activeMushafKeyResolved,
      page = uiState.currentPage,
      isReaderVisible = isReaderActuallyVisible,
    )
  }

  var lastHandledAutoKhatmaEventId by remember { mutableStateOf(0L) }
  LaunchedEffect(khatmaUiState.autoCompletedEventId) {
    val eventId = khatmaUiState.autoCompletedEventId
    if (eventId > 0L && eventId != lastHandledAutoKhatmaEventId) {
      lastHandledAutoKhatmaEventId = eventId
      Toast.makeText(context, "ما شاء الله! أتممت ورد اليوم", Toast.LENGTH_SHORT).show()
    }
  }

  DisposableEffect(view, shouldKeepScreenOn) {
    view.keepScreenOn = shouldKeepScreenOn
    val activity = view.context.findActivity()
    if (shouldKeepScreenOn) {
      activity?.window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    } else {
      activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }
    onDispose {
      view.keepScreenOn = false
      activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }
  }

  LaunchedEffect(Unit) {
    val activity = view.context.findActivity()
    if (activity != null) {
      val controller = WindowCompat.getInsetsController(activity.window, view)
      controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
      controller.hide(WindowInsetsCompat.Type.systemBars())
    }
    prayerViewModel.refreshAlarmsAndNotification()
    adhkarViewModel.onAppStarted()
  }

  LaunchedEffect(hasPromptedNotificationPermission) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
      hasPromptedNotificationPermission == false
    ) {
      viewModel.markNotificationPermissionPrompted()
      val isGranted = ContextCompat.checkSelfPermission(
        appContext,
        Manifest.permission.POST_NOTIFICATIONS,
      ) == PackageManager.PERMISSION_GRANTED
      if (!isGranted) {
        runCatching {
          notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
      }
    }
  }

  LaunchedEffect(pendingMushafDestination, hasDownloadedMushaf) {
    val destination = pendingMushafDestination ?: return@LaunchedEffect
    if (hasDownloadedMushaf) {
      pendingMushafDestination = null
      when (destination) {
        PendingMushafDestination.INDEX -> {
          isYourDayOpen = false
          openedChildFromYourDay = false
          isQiblaOpen = false
          isAdhkarOpen = false
          isKhatmaOpen = false
          isAdhkarRemindersOpen = false
          adhkarNavState.resetToHome()
          isHomeOpen = false
          isIndexOpen = true
        }
        PendingMushafDestination.READER -> {
          hasSelectedSurah = true
          isYourDayOpen = false
          openedChildFromYourDay = false
          isQiblaOpen = false
          isAdhkarOpen = false
          isKhatmaOpen = false
          isAdhkarRemindersOpen = false
          adhkarNavState.resetToHome()
          isHomeOpen = false
          isIndexOpen = false
          viewModel.ensureCurrentPageLoaded()
        }
      }
    }
  }

  LaunchedEffect(widgetNavRequest?.eventId) {
    val req = widgetNavRequest ?: return@LaunchedEffect
    pendingMushafDestination = null
    showSettingsSheet = false
    showMushafsManager = false
    showRecitersManager = false
    showTafsirManager = false
    showDownloadsManager = false
    showAdhanSettingsSheet = false
    showMuadhinsSheetFromSettings = false
    showAdhkarSettingsSheet = false
    editingAdhanPrayer = null
    showCompactReciterPopup = false
    activeAudioSheet = null
    isYourDayOpen = false
    openedChildFromYourDay = false
    isAdhkarOpen = false
    isKhatmaOpen = false
    isAdhkarRemindersOpen = false
    isBookmarksNotesOpen = false
    isTasbihOpen = false
    adhkarNavState.resetToHome()
    when {
      req.appDestination == MainActivity.DEST_KHATMA -> {
        isQiblaOpen = false
        isIndexOpen = false
        isHomeOpen = true
        isKhatmaOpen = true
      }
      req.appDestination == MainActivity.DEST_ADHKAR_CATEGORY -> {
        val rawCatId = req.adhkarCategoryId?.takeIf { it.isNotBlank() }
          ?: AdhkarReminderType.AFTER_PRAYER_CATEGORY_ID
        val resolvedCatId = if (rawCatId == AdhkarReminderType.AFTER_PRAYER_CATEGORY_ID) {
          AdhkarReminderCategoryResolver.resolveCategoryId(
            type = AdhkarReminderType.AFTER_PRAYER,
            catalog = adhkarUiState.catalog,
          )
        } else {
          rawCatId
        }
        isHomeOpen = false
        isQiblaOpen = false
        isIndexOpen = false
        isAdhkarOpen = true
        adhkarViewModel.onAdhkarSectionOpened()
        adhkarViewModel.markCategoryOpened(resolvedCatId)
        adhkarNavState.openCategory(resolvedCatId, null)
      }
      req.appDestination == MainActivity.DEST_TAFSIR_MANAGER -> {
        isQiblaOpen = false
        isIndexOpen = false
        isHomeOpen = true
        showTafsirManager = true
      }
      req.appDestination == MainActivity.DEST_MUSHAFS_MANAGER -> {
        isQiblaOpen = false
        isIndexOpen = false
        isHomeOpen = true
        showMushafsManager = true
      }
      req.appDestination == MainActivity.DEST_RECITER_DOWNLOADS -> {
        isQiblaOpen = false
        isIndexOpen = false
        isHomeOpen = true
        showRecitersManager = true
      }
      req.appDestination == MainActivity.DEST_DOWNLOADS_MANAGER -> {
        isQiblaOpen = false
        isIndexOpen = false
        isHomeOpen = true
        showDownloadsManager = true
      }
      req.appDestination == MainActivity.DEST_ADHAN_SETTINGS -> {
        isQiblaOpen = false
        isIndexOpen = false
        isHomeOpen = true
        showAdhanSettingsSheet = true
      }
      req.appDestination == MainActivity.DEST_APP_UPDATE_INSTALL -> {
        viewModel.openReadyUpdateInstall(req.updateApkPath)
      }
      req.appDestination == MainActivity.DEST_MUSHAF_SETUP -> {
        isQiblaOpen = false
        isIndexOpen = false
        isHomeOpen = true
      }
      !req.openReader -> {
        isQiblaOpen = false
        isIndexOpen = false
        isHomeOpen = true
      }
      else -> {
        val opened = viewModel.openFromWidget(
          isPdf = req.isPdf,
          mushafId = req.mushafId,
          pageIndex = req.pageIndex,
        )
        if (opened) {
          hasSelectedSurah = true
          isQiblaOpen = false
          isHomeOpen = false
          isIndexOpen = false
        } else {
          isQiblaOpen = false
          isIndexOpen = false
          isHomeOpen = true
        }
      }
    }
    onConsumeWidgetNavRequest()
  }

  BackHandler(enabled = isYourDayOpen && !isIndexOpen && !isKhatmaOpen && !isAdhkarRemindersOpen && !isBookmarksNotesOpen && !isTasbihOpen) {
    isYourDayOpen = false
    openedChildFromYourDay = false
    isHomeOpen = true
  }

  BackHandler(enabled = isQiblaOpen && !isIndexOpen && !isKhatmaOpen && !isAdhkarRemindersOpen && !isBookmarksNotesOpen && !isTasbihOpen) {
    isQiblaOpen = false
    if (openedChildFromYourDay) {
      openedChildFromYourDay = false
      isYourDayOpen = true
    } else {
      isHomeOpen = true
    }
  }

  BackHandler(enabled = isAdhkarOpen && !isIndexOpen && !isKhatmaOpen && !isAdhkarRemindersOpen && !isBookmarksNotesOpen && !isTasbihOpen && !adhkarNavState.canPop) {
    isAdhkarOpen = false
    if (openedChildFromYourDay) {
      openedChildFromYourDay = false
      isYourDayOpen = true
    } else {
      isHomeOpen = true
    }
  }

  BackHandler(enabled = !isHomeOpen && !isYourDayOpen && !isQiblaOpen && !isAdhkarOpen && !isKhatmaOpen && !isAdhkarRemindersOpen && !isBookmarksNotesOpen && !isTasbihOpen && !isMutashabihatOpen) {
    when {
      isInsightsOpen -> viewModel.dismissVerseInsights()
      selectedVerseKeys.isNotEmpty() -> viewModel.clearVerseSelection()
      isIndexOpen -> {
        isIndexOpen = false
        isHomeOpen = true
      }
      else -> {
        isChromeVisible = true
        isIndexOpen = true
      }
    }
  }

  BoxWithConstraints(
    modifier = Modifier
      .fillMaxSize()
      .background(MaterialTheme.colorScheme.background)
      .onGloballyPositioned { coords ->
        if (coords.isAttached) {
          rootOriginInWindow = coords.localToRoot(Offset.Zero)
        }
      },
  ) {
    val density = LocalDensity.current
    val rootWidthPx = with(density) { maxWidth.toPx() }
    val rootHeightPx = with(density) { maxHeight.toPx() }
    val isLandscape = maxWidth > maxHeight
    val effectiveTwoPageMode = resolveEffectiveTwoPageMode(
      pageViewMode = uiState.pageViewMode,
      isLandscape = isLandscape,
      isExtendedQiraatMushaf = uiState.suppressMadinahMetadataForActivePdf,
    )

    val activeTotalPages = uiState.activeMushafTotalPages
    val visiblePagesSet = remember(uiState.currentPage, effectiveTwoPageMode, activeTotalPages) {
      if (effectiveTwoPageMode) {
        val rightPage = (((uiState.currentPage - 1) / 2) * 2 + 1).coerceIn(1, activeTotalPages)
        val leftPage = (rightPage + 1).coerceAtMost(activeTotalPages)
        setOf(rightPage, leftPage)
      } else {
        setOf(uiState.currentPage.coerceIn(1, activeTotalPages))
      }
    }

    LaunchedEffect(
      visiblePagesSet,
      isHomeOpen,
      isYourDayOpen,
      isIndexOpen,
      isQiblaOpen,
      isAdhkarOpen,
      isKhatmaOpen,
      isAdhkarRemindersOpen,
      isBookmarksNotesOpen,
      isTasbihOpen,
      uiState.suppressMadinahMetadataForActivePdf,
    ) {
      if (isHomeOpen || isYourDayOpen || isIndexOpen || isQiblaOpen || isAdhkarOpen || isKhatmaOpen || isAdhkarRemindersOpen || isBookmarksNotesOpen || isTasbihOpen || uiState.suppressMadinahMetadataForActivePdf) {
        activeQuarterBannerText = null
        return@LaunchedEffect
      }
      val bannerText = visiblePagesSet.sorted().firstNotNullOfOrNull { p ->
        com.example.data.quran.QuranQuartersCatalog.getQuarterBannerForPage(p)
      }
      if (bannerText != null) {
        activeQuarterBannerText = bannerText
        kotlinx.coroutines.delay(3500L)
        activeQuarterBannerText = null
      } else {
        activeQuarterBannerText = null
      }
    }

    val activeSelectionRectLocal = remember(
      selectedVerseKeys,
      visiblePagesSet,
      pageSelectionBoundsMap.toMap(),
      rootOriginInWindow,
    ) {
      if (selectedVerseKeys.isEmpty()) {
        null
      } else {
        var minL = Float.POSITIVE_INFINITY
        var minT = Float.POSITIVE_INFINITY
        var maxR = Float.NEGATIVE_INFINITY
        var maxB = Float.NEGATIVE_INFINITY
        var any = false
        for ((pageNum, rect) in pageSelectionBoundsMap) {
          if (pageNum !in visiblePagesSet) continue
          if (rect.left < minL) minL = rect.left
          if (rect.top < minT) minT = rect.top
          if (rect.right > maxR) maxR = rect.right
          if (rect.bottom > maxB) maxB = rect.bottom
          any = true
        }
        if (!any) {
          null
        } else {
          PageSelectionRootRect(
            left = minL - rootOriginInWindow.x,
            top = minT - rootOriginInWindow.y,
            right = maxR - rootOriginInWindow.x,
            bottom = maxB - rootOriginInWindow.y,
          )
        }
      }
    }

    val targetPageShiftPx = if (isInsightsOpen && activeSelectionRectLocal != null && sheetTopInRootWindow != null) {
      val sheetTopLocal = sheetTopInRootWindow!! - rootOriginInWindow.y
      val marginPx = with(density) { 14.dp.toPx() }
      val desiredShift = (activeSelectionRectLocal.bottom + marginPx - sheetTopLocal).coerceAtLeast(0f)
      val safeTopPx = with(density) { 12.dp.toPx() }
      val maxSafeShift = (activeSelectionRectLocal.top - safeTopPx).coerceAtLeast(0f)
      minOf(desiredShift, maxSafeShift)
    } else {
      0f
    }
    val animatedPageShiftPx by animateFloatAsState(
      targetValue = targetPageShiftPx,
      animationSpec = tween(durationMillis = 220),
      label = "mushaf_sheet_scroll_shift",
    )

    val openIndexOrDownload: () -> Unit = {
      if (hasDownloadedMushaf) {
        pendingMushafDestination = null
        isYourDayOpen = false
        openedChildFromYourDay = false
        isQiblaOpen = false
        isAdhkarOpen = false
        isKhatmaOpen = false
        isAdhkarRemindersOpen = false
        adhkarNavState.resetToHome()
        isHomeOpen = false
        isIndexOpen = true
      } else {
        pendingMushafDestination = PendingMushafDestination.INDEX
      }
    }
    val openReaderOrDownload: () -> Unit = {
      if (hasDownloadedMushaf) {
        pendingMushafDestination = null
        hasSelectedSurah = true
        isYourDayOpen = false
        openedChildFromYourDay = false
        isQiblaOpen = false
        isAdhkarOpen = false
        isKhatmaOpen = false
        isAdhkarRemindersOpen = false
        adhkarNavState.resetToHome()
        isHomeOpen = false
        isIndexOpen = false
        viewModel.ensureCurrentPageLoaded()
      } else {
        pendingMushafDestination = PendingMushafDestination.READER
      }
    }

    // Main Mushaf page area stays fixed unless shifted upward to keep selected ayahs visible above insights sheet
    if (((!isHomeOpen && !isYourDayOpen && !isIndexOpen && !isQiblaOpen && !isAdhkarOpen && !isKhatmaOpen && !isAdhkarRemindersOpen && !isBookmarksNotesOpen && !isTasbihOpen) || hasSelectedSurah) && hasDownloadedMushaf) {
      androidx.compose.runtime.key(
        uiState.activeMushafIsPdf,
        uiState.activePdfMushafId,
        uiState.mushafEdition,
      ) {
        ReaderPagerHost(
          currentPage = uiState.currentPage,
          totalPages = activeTotalPages,
          effectiveTwoPageMode = effectiveTwoPageMode,
          backgroundTheme = uiState.backgroundTheme,
          bookmarkSet = bookmarkSet,
          isDarkTheme = isDarkTheme,
          isPdfMode = uiState.activeMushafIsPdf,
          isExtendedDirectPdf = uiState.suppressMadinahMetadataForActivePdf,
          pageNumberOffset = uiState.activePageNumberOffset,
          settledAvailWidthDp = maxWidth,
          settledAvailHeightDp = maxHeight.coerceAtLeast(1.dp),
          pagesStateFlow = viewModel.pagesState,
          activePlayingVerseKeyProvider = activePlayingVerseKeyProvider,
          selectedVerseKeysProvider = selectedVerseKeysProvider,
          onUpdateRenderSpec = remember(viewModel) { { w, h, d, fs, twoPage -> viewModel.updatePageRenderSpec(w, h, d, fs, twoPage) } },
          onPageChanged = onPageChangedCallback,
          onToggleBookmark = onToggleBookmark,
          onRetry = onRetryPage,
          onNonWordTapped = onNonWordTapped,
          onWordTapped = onWordTapped,
          onWordLongPressed = onWordLongPressed,
          onSelectionHandleDragged = onSelectionHandleDragged,
          onSelectionBoundsChanged = onSelectionBoundsChanged,
          modifier = Modifier
            .fillMaxSize()
            .clipToBounds()
            .graphicsLayer { translationY = -animatedPageShiftPx },
        )
      }

      // Top overlay bar (slides down from top without shifting the page)
      AnimatedVisibility(
        visible = isChromeVisible && !isIndexOpen && !isHomeOpen && !isYourDayOpen && !isQiblaOpen && !isAdhkarOpen && !isKhatmaOpen && !isAdhkarRemindersOpen && !isBookmarksNotesOpen && !isTasbihOpen,
        enter = slideInVertically(animationSpec = tween(durationMillis = 240)) { -it } +
          fadeIn(animationSpec = tween(durationMillis = 180)),
        exit = slideOutVertically(animationSpec = tween(durationMillis = 220)) { -it } +
          fadeOut(animationSpec = tween(durationMillis = 160)),
        modifier = Modifier.align(Alignment.TopCenter),
      ) {
        QabasatTopBar(
          isDarkTheme = isDarkTheme,
          effectiveTwoPageMode = effectiveTwoPageMode,
          isCompactWidth = maxWidth < 560.dp,
          showPageViewSwitcher = !uiState.suppressMadinahMetadataForActivePdf,
          onSelectPageViewMode = remember(viewModel) { { mode -> viewModel.setPageViewMode(mode) } },
          onOpenIndex = openIndexOrDownload,
          onOpenMushafsManager = remember(viewModel) {
            {
              viewModel.loadPdfManifest()
              showMushafsManager = true
            }
          },
          onAddPageBookmarkNote = {
            val currentPage = uiState.currentPage
            val surahForPage = if (uiState.suppressMadinahMetadataForActivePdf) {
              null
            } else {
              uiState.effectiveIndexSurahs.lastOrNull { s ->
                currentPage in s.startPage..s.endPage
              }
            }
            val surahId = surahForPage?.id ?: 0
            val surahName = surahForPage?.nameArabic.orEmpty()
            val existing = bookmarksNotesViewModel.findExistingEntry(
              mushafKey = activeMushafKeyResolved,
              surahId = surahId,
              ayahNumber = 0,
              pageNumber = currentPage,
            )
            pendingBookmarkNoteDraft = ReaderBookmarkNoteDraft(
              surahId = surahId,
              surahNameAr = surahName,
              ayahNumber = 0,
              pageNumber = currentPage,
              mushafKey = activeMushafKeyResolved,
              mushafId = activeMushafIdResolved,
              mushafIsPdf = uiState.activeMushafIsPdf,
              mushafLabel = activeMushafLabelResolved,
              existingNote = existing?.noteText.orEmpty(),
              existingColor = existing?.colorTag ?: BookmarkColorTag.GOLD,
            )
          },
          onOpenSettings = remember { { showSettingsSheet = true } },
          onOpenTajweedLegend = remember(viewModel) {
            {
              viewModel.ensureTajweedLegendLoaded()
              showTajweedLegend = true
            }
          },
          onToggleTheme = remember(viewModel) { { viewModel.toggleDarkMode() } },
          onOpenCredits = remember(viewModel) {
            {
              viewModel.ensureCreditsLoaded()
              showCreditsDialog = true
            }
          },
        )
      }

      // Bottom audio overlay: docked compact player (plus anchored reciters popup) above the two round buttons
      AnimatedVisibility(
        visible = isChromeVisible && !isIndexOpen && !isHomeOpen && !isYourDayOpen && !isQiblaOpen && !isAdhkarOpen && !isKhatmaOpen && !isAdhkarRemindersOpen && !isBookmarksNotesOpen && !isTasbihOpen,
        enter = slideInVertically(animationSpec = tween(durationMillis = 240)) { it } +
          fadeIn(animationSpec = tween(durationMillis = 180)),
        exit = slideOutVertically(animationSpec = tween(durationMillis = 220)) { it } +
          fadeOut(animationSpec = tween(durationMillis = 160)),
        modifier = Modifier.align(Alignment.BottomCenter),
      ) {
        Column(
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          if (isCompactPlayerDocked) {
            if (showCompactReciterPopup) {
              CompactRecitersPopupHost(
                audioStateFlow = viewModel.audioState,
                primaryReciters = uiState.primaryReciters,
                additionalReciters = uiState.additionalReciters,
                isLoading = uiState.recitersLoading,
                errorMessage = uiState.recitersError,
                isPdfMode = uiState.activeMushafIsPdf,
                isListeningOtherRiwaya = uiState.isListeningOtherRiwaya,
                activeOtherRiwayaName = uiState.activeOtherRiwayaName,
                mushafHasOwnReciters = uiState.mushafHasOwnReciters,
                onOpenOtherRiwaya = remember(viewModel) {
                  {
                    showCompactReciterPopup = false
                    viewModel.openOtherRiwayaChooser()
                  }
                },
                onReturnToMushafReciter = remember(viewModel) { { viewModel.returnToMushafReciter() } },
                onRetryLoad = remember(viewModel) { { viewModel.retryLoadReciters() } },
                onSelectReciter = remember(viewModel) { { reciter -> viewModel.selectReciter(reciter) } },
                onSelectReciterStyle = remember(viewModel) { { reciter, style -> viewModel.selectReciterStyle(reciter, style) } },
                onDismiss = remember { { showCompactReciterPopup = false } },
              )
            }
            CompactDockedAudioPlayerHost(
              audioStateFlow = viewModel.audioState,
              isReciterPopupOpen = showCompactReciterPopup,
              isListeningOtherRiwaya = uiState.isListeningOtherRiwaya,
              activeOtherRiwayaName = uiState.activeOtherRiwayaName,
              mushafHasOwnReciters = uiState.mushafHasOwnReciters,
              onReturnToMushafReciter = remember(viewModel) { { viewModel.returnToMushafReciter() } },
              onToggleReciterPopup = remember { { showCompactReciterPopup = !showCompactReciterPopup } },
              onExpandFullSheet = remember {
                {
                  showCompactReciterPopup = false
                  activeAudioSheet = ReaderAudioSheet.PLAYBACK
                }
              },
              onTogglePlayPause = remember(viewModel) { { viewModel.playbackController.togglePlayPause() } },
              onSeekTo = remember(viewModel) { { pos -> viewModel.playbackController.seekTo(pos) } },
              onSeekDelta = remember(viewModel) { { delta -> viewModel.playbackController.seekByDelta(delta) } },
              onNextSurah = remember(viewModel) { { viewModel.playbackController.nextSurah() } },
              onPrevSurah = remember(viewModel) { { viewModel.playbackController.prevSurah() } },
              onCycleSpeed = onCycleSpeed,
            )
          }
          ReaderBottomAudioButtonsHost(
            audioStateFlow = viewModel.audioState,
            onOpenReciters = remember {
              {
                showCompactReciterPopup = false
                activeAudioSheet = ReaderAudioSheet.RECITERS
              }
            },
            onOpenPlayback = remember {
              {
                showCompactReciterPopup = false
                activeAudioSheet = ReaderAudioSheet.PLAYBACK
              }
            },
          )
        }
      }
    }

    val activeAdhkarCategory = remember(adhkarUiState, activeAdhkarCategoryRoute) {
      activeAdhkarCategoryRoute?.let { route ->
        adhkarUiState.findCategoryById(route.categoryId)
          ?: if (route.categoryId == AdhkarReminderType.AFTER_PRAYER_CATEGORY_ID) {
            adhkarUiState.catalog?.visibleCategories?.firstOrNull { it.titleAr.contains("بعد السلام") }
          } else {
            null
          }
      }
    }

    if ((isHomeOpen || isYourDayOpen || isQiblaOpen || (isAdhkarOpen && activeAdhkarCategoryRoute == null)) && !isIndexOpen) {
      val useSideRail = maxWidth >= 600.dp && maxWidth > maxHeight
      val activeNavSection = when {
        showSettingsSheet -> AppSection.SETTINGS
        showAdhanSettingsSheet -> AppSection.ALARMS
        isYourDayOpen -> AppSection.YOUR_DAY
        isAdhkarOpen -> AppSection.ADHKAR
        isQiblaOpen -> AppSection.QIBLA
        else -> AppSection.PRAYERS
      }
      val onSelectNavSection: (AppSection) -> Unit = { section ->
        when (section) {
          AppSection.PRAYERS -> {
            isYourDayOpen = false
            openedChildFromYourDay = false
            isQiblaOpen = false
            isAdhkarOpen = false
            isKhatmaOpen = false
            isAdhkarRemindersOpen = false
            isBookmarksNotesOpen = false
            isTasbihOpen = false
            adhkarNavState.resetToHome()
            isIndexOpen = false
            isHomeOpen = true
          }
          AppSection.YOUR_DAY -> {
            isHomeOpen = false
            openedChildFromYourDay = false
            isQiblaOpen = false
            isAdhkarOpen = false
            isKhatmaOpen = false
            isAdhkarRemindersOpen = false
            isBookmarksNotesOpen = false
            isTasbihOpen = false
            adhkarNavState.resetToHome()
            isIndexOpen = false
            isYourDayOpen = true
          }
          AppSection.QURAN -> {
            if (hasSelectedSurah) {
              openReaderOrDownload()
            } else {
              openIndexOrDownload()
            }
          }
          AppSection.QIBLA -> {
            isHomeOpen = false
            isYourDayOpen = false
            openedChildFromYourDay = false
            isAdhkarOpen = false
            isKhatmaOpen = false
            isAdhkarRemindersOpen = false
            isBookmarksNotesOpen = false
            isTasbihOpen = false
            adhkarNavState.resetToHome()
            isIndexOpen = false
            isQiblaOpen = true
          }
          AppSection.ADHKAR -> {
            isHomeOpen = false
            isYourDayOpen = false
            openedChildFromYourDay = false
            isQiblaOpen = false
            isKhatmaOpen = false
            isAdhkarRemindersOpen = false
            isBookmarksNotesOpen = false
            isTasbihOpen = false
            isIndexOpen = false
            adhkarNavState.resetToHome()
            isAdhkarOpen = true
          }
          AppSection.ALARMS -> {
            showAdhanSettingsSheet = true
          }
          AppSection.SETTINGS -> {
            showSettingsSheet = true
          }
        }
      }

      val isDarkNavSurface = isQiblaOpen || isDarkTheme
      val onStartYourDayWird: (com.example.data.khatma.KhatmaPlan, Int) -> Unit = { plan, startPage ->
        coroutineScope.launch {
          val opened = viewModel.openFromWidget(
            isPdf = plan.mushafIsPdf,
            mushafId = plan.mushafId,
            pageIndex = startPage,
          )
          if (opened) {
            hasSelectedSurah = true
            isHomeOpen = false
            isYourDayOpen = false
            openedChildFromYourDay = false
            isQiblaOpen = false
            isAdhkarOpen = false
            adhkarNavState.resetToHome()
            isIndexOpen = false
          } else {
            Toast.makeText(
              context,
              "تعذر فتح المصحف المحدد للختمة",
              Toast.LENGTH_SHORT,
            ).show()
          }
        }
      }
      val onOpenYourDayCurrentAdhkar: (String) -> Unit = { catId ->
        openedChildFromYourDay = true
        isYourDayOpen = false
        isHomeOpen = false
        isQiblaOpen = false
        isAdhkarOpen = true
        adhkarNavState.resetToHome()
        adhkarViewModel.onAdhkarSectionOpened()
        adhkarViewModel.markCategoryOpened(catId)
        adhkarNavState.openCategory(catId, null)
      }
      val onBackFromQibla: () -> Unit = {
        isQiblaOpen = false
        if (openedChildFromYourDay) {
          openedChildFromYourDay = false
          isYourDayOpen = true
        } else {
          isHomeOpen = true
        }
      }

      if (useSideRail) {
        Row(modifier = Modifier.fillMaxSize()) {
          QabasatSideNavigationRail(
            selectedSection = activeNavSection,
            isDarkSurface = isDarkNavSurface,
            onSelectSection = onSelectNavSection,
          )
          Box(
            modifier = Modifier
              .weight(1f)
              .fillMaxHeight(),
          ) {
            when {
              isYourDayOpen -> {
                val dayPrayerUiState by prayerViewModel.uiState.collectAsStateWithLifecycle()
                val dayQiblaUiState by qiblaViewModel.uiState.collectAsStateWithLifecycle()
                YourDayScreen(
                  prayerUiState = dayPrayerUiState,
                  khatmaUiState = khatmaUiState,
                  adhkarUiState = adhkarUiState,
                  qiblaUiState = dayQiblaUiState,
                  isDarkTheme = isDarkTheme,
                  applyBottomNavInsets = true,
                  onOpenPrayers = {
                    openedChildFromYourDay = false
                    isYourDayOpen = false
                    isHomeOpen = true
                  },
                  onStartDailyWird = onStartYourDayWird,
                  onOpenKhatma = { isKhatmaOpen = true },
                  onOpenCurrentAdhkar = onOpenYourDayCurrentAdhkar,
                  onOpenQibla = {
                    openedChildFromYourDay = true
                    isYourDayOpen = false
                    isQiblaOpen = true
                  },
                  onOpenAdhkarReminders = { isAdhkarRemindersOpen = true },
                  onOpenBookmarks = { isBookmarksNotesOpen = true },
                  onOpenTasbih = { isTasbihOpen = true },
                )
              }
              isQiblaOpen -> {
                QiblaScreen(
                  viewModel = qiblaViewModel,
                  onBack = onBackFromQibla,
                  applyBottomNavInsets = true,
                )
              }
              isAdhkarOpen -> {
                val adhkarPrayerUiState by prayerViewModel.uiState.collectAsStateWithLifecycle()
                AdhkarHomeScreen(
                  uiState = adhkarUiState,
                  navState = adhkarNavState,
                  todayPrayerRecord = adhkarPrayerUiState.todayRecord,
                  applyBottomNavInsets = true,
                  onSearchQueryChanged = adhkarViewModel::updateSearchQuery,
                  onRetryLoad = adhkarViewModel::retryLoadCatalog,
                  onOpenCategory = { catId, itemId ->
                    adhkarViewModel.markCategoryOpened(catId)
                    adhkarNavState.openCategory(catId, itemId)
                  },
                  onToggleFavoriteCategory = adhkarViewModel::toggleFavoriteCategory,
                  onToggleFavoriteItem = adhkarViewModel::toggleFavoriteItem,
                  onCreateUserCategory = adhkarViewModel::createUserCategory,
                  onRenameUserCategory = adhkarViewModel::renameUserCategory,
                  onDeleteUserCategory = adhkarViewModel::deleteUserCategory,
                  onOpenSettings = { showAdhkarSettingsSheet = true },
                  onOpenTasbih = { isTasbihOpen = true },
                )
              }
              else -> {
                PrayerHomeScreen(
                  prayerViewModel = prayerViewModel,
                  surahs = uiState.surahs,
                  currentPage = uiState.currentPage,
                  pageNumberOffset = uiState.activePageNumberOffset,
                  isDarkTheme = isDarkTheme,
                  hideLastReadSurah = uiState.suppressMadinahMetadataForActivePdf,
                  onToggleTheme = { viewModel.toggleDarkMode() },
                  onOpenMushafIndex = openIndexOrDownload,
                  onResumeReader = openReaderOrDownload,
                  onOpenAppSettings = { showSettingsSheet = true },
                  onOpenQibla = {
                    openedChildFromYourDay = false
                    isHomeOpen = false
                    isQiblaOpen = true
                  },
                  applyBottomNavInsets = true,
                  onOpenDownloadsManager = { showDownloadsManager = true },
                )
              }
            }
          }
        }
      } else {
        Column(modifier = Modifier.fillMaxSize()) {
          Box(
            modifier = Modifier
              .weight(1f)
              .fillMaxWidth(),
          ) {
            when {
              isYourDayOpen -> {
                val dayPrayerUiState by prayerViewModel.uiState.collectAsStateWithLifecycle()
                val dayQiblaUiState by qiblaViewModel.uiState.collectAsStateWithLifecycle()
                YourDayScreen(
                  prayerUiState = dayPrayerUiState,
                  khatmaUiState = khatmaUiState,
                  adhkarUiState = adhkarUiState,
                  qiblaUiState = dayQiblaUiState,
                  isDarkTheme = isDarkTheme,
                  applyBottomNavInsets = false,
                  onOpenPrayers = {
                    openedChildFromYourDay = false
                    isYourDayOpen = false
                    isHomeOpen = true
                  },
                  onStartDailyWird = onStartYourDayWird,
                  onOpenKhatma = { isKhatmaOpen = true },
                  onOpenCurrentAdhkar = onOpenYourDayCurrentAdhkar,
                  onOpenQibla = {
                    openedChildFromYourDay = true
                    isYourDayOpen = false
                    isQiblaOpen = true
                  },
                  onOpenAdhkarReminders = { isAdhkarRemindersOpen = true },
                  onOpenBookmarks = { isBookmarksNotesOpen = true },
                  onOpenTasbih = { isTasbihOpen = true },
                )
              }
              isQiblaOpen -> {
                QiblaScreen(
                  viewModel = qiblaViewModel,
                  onBack = onBackFromQibla,
                  applyBottomNavInsets = false,
                )
              }
              isAdhkarOpen -> {
                val adhkarPrayerUiState by prayerViewModel.uiState.collectAsStateWithLifecycle()
                AdhkarHomeScreen(
                  uiState = adhkarUiState,
                  navState = adhkarNavState,
                  todayPrayerRecord = adhkarPrayerUiState.todayRecord,
                  applyBottomNavInsets = false,
                  onSearchQueryChanged = adhkarViewModel::updateSearchQuery,
                  onRetryLoad = adhkarViewModel::retryLoadCatalog,
                  onOpenCategory = { catId, itemId ->
                    adhkarViewModel.markCategoryOpened(catId)
                    adhkarNavState.openCategory(catId, itemId)
                  },
                  onToggleFavoriteCategory = adhkarViewModel::toggleFavoriteCategory,
                  onToggleFavoriteItem = adhkarViewModel::toggleFavoriteItem,
                  onCreateUserCategory = adhkarViewModel::createUserCategory,
                  onRenameUserCategory = adhkarViewModel::renameUserCategory,
                  onDeleteUserCategory = adhkarViewModel::deleteUserCategory,
                  onOpenSettings = { showAdhkarSettingsSheet = true },
                  onOpenTasbih = { isTasbihOpen = true },
                )
              }
              else -> {
                PrayerHomeScreen(
                  prayerViewModel = prayerViewModel,
                  surahs = uiState.surahs,
                  currentPage = uiState.currentPage,
                  pageNumberOffset = uiState.activePageNumberOffset,
                  isDarkTheme = isDarkTheme,
                  hideLastReadSurah = uiState.suppressMadinahMetadataForActivePdf,
                  onToggleTheme = { viewModel.toggleDarkMode() },
                  onOpenMushafIndex = openIndexOrDownload,
                  onResumeReader = openReaderOrDownload,
                  onOpenAppSettings = { showSettingsSheet = true },
                  onOpenQibla = {
                    openedChildFromYourDay = false
                    isHomeOpen = false
                    isQiblaOpen = true
                  },
                  applyBottomNavInsets = false,
                  onOpenDownloadsManager = { showDownloadsManager = true },
                )
              }
            }
          }
          QabasatBottomNavigationBar(
            selectedSection = activeNavSection,
            isDarkSurface = isDarkNavSurface,
            onSelectSection = onSelectNavSection,
          )
        }
      }
    }

    if (isAdhkarOpen && activeAdhkarCategoryRoute != null && !isIndexOpen) {
      val onPopAdhkarCategoryBack: () -> Unit = {
        if (openedChildFromYourDay && adhkarNavState.backStack.size <= 2) {
          openedChildFromYourDay = false
          isAdhkarOpen = false
          adhkarNavState.resetToHome()
          isYourDayOpen = true
        } else {
          adhkarNavState.pop()
        }
      }
      if (activeAdhkarCategory != null) {
        AdhkarCategoryScreen(
          category = activeAdhkarCategory,
          uiState = adhkarUiState,
          initialItemId = activeAdhkarCategoryRoute.initialItemId,
          onBack = onPopAdhkarCategoryBack,
          onOpenSettings = { showAdhkarSettingsSheet = true },
          onFontSizeChange = adhkarViewModel::setFontSizeSp,
          onToggleCategoryFavorite = adhkarViewModel::toggleFavoriteCategory,
          onToggleListViewMode = adhkarViewModel::setListViewMode,
          onTapCounter = adhkarViewModel::tapItemCounter,
          onResetItemCounter = adhkarViewModel::resetItemCounter,
          onResetCategoryCounters = { adhkarViewModel.resetCategoryCounters(activeAdhkarCategory) },
          onSetCustomTarget = adhkarViewModel::setCustomTargetCount,
          onToggleItemFavorite = adhkarViewModel::toggleFavoriteItem,
          onUpsertUserItem = { existingId, textAr, targetCount, noteAr ->
            adhkarViewModel.upsertUserItem(
              categoryId = activeAdhkarCategory.id,
              existingItemId = existingId,
              textAr = textAr,
              targetCount = targetCount,
              noteAr = noteAr,
            )
          },
          onDeleteUserItem = { itemId ->
            adhkarViewModel.deleteUserItem(activeAdhkarCategory.id, itemId)
          },
        )
      } else {
        BackHandler(onBack = onPopAdhkarCategoryBack)
        LaunchedEffect(activeAdhkarCategoryRoute, adhkarUiState.catalog, adhkarUiState.isLoading) {
          if (adhkarUiState.catalog != null && !adhkarUiState.isLoading) {
            onPopAdhkarCategoryBack()
          }
        }
        Surface(
          color = MaterialTheme.colorScheme.background,
          modifier = Modifier.fillMaxSize(),
        ) {
          Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center,
          ) {
            CircularProgressIndicator()
          }
        }
      }
    }

    if (isIndexOpen) {
      FullScreenQuranIndex(
        surahs = uiState.effectiveIndexSurahs,
        juzs = uiState.juzs,
        juzsLoading = uiState.juzsLoading,
        juzQuarters = uiState.juzQuarters,
        juzQuartersLoading = uiState.juzQuartersLoading,
        bookmarks = uiState.bookmarks,
        ayahBookmarks = uiState.ayahBookmarks,
        recentPages = uiState.recentPages,
        currentPage = uiState.currentPage,
        totalPages = activeTotalPages,
        isDarkTheme = isDarkTheme,
        hidePageMadinahMetadata = uiState.suppressMadinahMetadataForActivePdf,
        hideSurahList = uiState.hideIndexSurahList,
        pageNumberOffset = uiState.activePageNumberOffset,
        activeReciterFlow = viewModel.activeReciterFlow,
        miniAudioStateFlow = viewModel.miniAudioStateFlow,
        audioStateFlow = viewModel.audioState,
        downloadedKeys = downloadedKeys,
        downloadProgress = downloadProgress,
        wordSearchStateFlow = viewModel.wordSearchState,
        metadataError = uiState.metadataError,
        hasActiveReaderPage = hasSelectedSurah,
        onRetryMetadata = { viewModel.retryBootstrap() },
        onSelectJuzTab = { viewModel.ensureJuzsLoaded() },
        onOpenWordSearch = { viewModel.warmUpWordSearchIndex() },
        onWordSearchQueryChanged = { query -> viewModel.onWordSearchQueryChanged(query) },
        onToggleWordSearchSubstring = { enabled -> viewModel.setWordSearchSubstringMode(enabled) },
        onSubmitWordSearchFull = { viewModel.submitWordSearchFullResults() },
        onToggleWordSearchSurahCollapsed = { surahId -> viewModel.toggleWordSearchSurahCollapsed(surahId) },
        onLoadMoreWordSearchResults = { viewModel.loadMoreWordSearchResults() },
        onRetryWordSearch = { viewModel.retryWordSearch() },
        onClearWordSearch = { viewModel.clearWordSearch() },
        onJumpToPage = { page ->
          hasSelectedSurah = true
          isHomeOpen = false
          isIndexOpen = false
          viewModel.jumpToPage(page)
        },
        onJumpToVerse = { key, page ->
          hasSelectedSurah = true
          isHomeOpen = false
          isIndexOpen = false
          viewModel.jumpToVerse(key, page)
        },
        onPlaySurah = { surahId ->
          val targetPage = effectiveSurahsById[surahId]?.startPage ?: uiState.currentPage
          hasSelectedSurah = true
          isHomeOpen = false
          isIndexOpen = false
          viewModel.jumpToPage(targetPage)
          viewModel.playSurah(surahId)
        },
        onDownloadSurah = { surahId ->
          requestNotifPermissionIfNeeded()
          viewModel.downloadSurahAudio(surahId)
        },
        onDeleteDownloadedSurah = { surahId -> viewModel.deleteDownloadedSurahAudio(surahId) },
        onRemoveBookmark = { page -> viewModel.removeBookmark(page) },
        onRemoveAyahBookmark = { surahId, ayahNum -> viewModel.removeAyahBookmark(surahId, ayahNum) },
        onOpenReader = {
          hasSelectedSurah = true
          isHomeOpen = false
          isIndexOpen = false
          viewModel.ensureCurrentPageLoaded()
        },
        onToggleTheme = { viewModel.toggleDarkMode() },
        onOpenSettings = { showSettingsSheet = true },
        onOpenCredits = {
          viewModel.ensureCreditsLoaded()
          showCreditsDialog = true
        },
        onOpenRangePicker = { activeAudioSheet = ReaderAudioSheet.PLAYBACK },
        onTogglePlayPause = { viewModel.playbackController.togglePlayPause() },
        onSeekTo = { pos -> viewModel.playbackController.seekTo(pos) },
        onSeekDelta = { delta -> viewModel.playbackController.seekByDelta(delta) },
        onNextSurah = { viewModel.playbackController.nextSurah() },
        onPrevSurah = { viewModel.playbackController.prevSurah() },
        onCycleSpeed = onCycleSpeed,
        onOpenReciterPicker = { activeAudioSheet = ReaderAudioSheet.RECITERS },
        onBackToHome = {
          isIndexOpen = false
          isHomeOpen = true
        },
        isListeningOtherRiwaya = uiState.isListeningOtherRiwaya,
        activeOtherRiwayaName = uiState.activeOtherRiwayaName,
        mushafHasOwnReciters = uiState.mushafHasOwnReciters,
        onReturnToMushafReciter = { viewModel.returnToMushafReciter() },
      )
    }

    AnimatedVisibility(
      visible = isKhatmaOpen,
      enter = qabasatPageEnterTransition(reduceAnimations),
      exit = qabasatPageExitTransition(reduceAnimations),
    ) {
      KhatmaScreen(
        uiState = khatmaUiState,
        onBack = { isKhatmaOpen = false },
        onStartDailyWirdReader = { plan, startPage ->
          coroutineScope.launch {
            val opened = viewModel.openFromWidget(
              isPdf = plan.mushafIsPdf,
              mushafId = plan.mushafId,
              pageIndex = startPage,
            )
            if (opened) {
              hasSelectedSurah = true
              isHomeOpen = false
              isYourDayOpen = false
              openedChildFromYourDay = false
              isQiblaOpen = false
              isAdhkarOpen = false
              adhkarNavState.resetToHome()
              isIndexOpen = false
              isKhatmaOpen = false
            } else {
              Toast.makeText(
                context,
                "تعذر فتح المصحف المحدد للختمة",
                Toast.LENGTH_SHORT,
              ).show()
            }
          }
        },
        onMarkWirdDone = khatmaViewModel::markTodayWirdCompleted,
        onApplyCatchUpSpread = khatmaViewModel::applyCatchUpSpread,
        onApplyCatchUpExtend = khatmaViewModel::applyCatchUpExtend,
        onSavePlan = khatmaViewModel::createOrUpdateKhatma,
        onDeletePlan = khatmaViewModel::deleteActivePlan,
        onDismissCelebration = khatmaViewModel::dismissCompletionCelebration,
      )
    }

    AnimatedVisibility(
      visible = isAdhkarRemindersOpen,
      enter = qabasatPageEnterTransition(reduceAnimations),
      exit = qabasatPageExitTransition(reduceAnimations),
    ) {
      AdhkarRemindersScreen(
        uiState = adhkarRemindersUiState,
        onBack = { isAdhkarRemindersOpen = false },
        onAfterPrayerEnabledChange = adhkarRemindersViewModel::setAfterPrayerEnabled,
        onToggleAfterPrayer = adhkarRemindersViewModel::togglePrayerForAfterPrayer,
        onAfterPrayerDelayChange = adhkarRemindersViewModel::setAfterPrayerDelayMinutes,
        onMorningEnabledChange = adhkarRemindersViewModel::setMorningEnabled,
        onMorningDelayChange = adhkarRemindersViewModel::setMorningDelayMinutes,
        onEveningEnabledChange = adhkarRemindersViewModel::setEveningEnabled,
        onEveningDelayChange = adhkarRemindersViewModel::setEveningDelayMinutes,
        onSleepEnabledChange = adhkarRemindersViewModel::setSleepEnabled,
        onSleepTimeChange = adhkarRemindersViewModel::setSleepTime,
        onDismissPermissionPrompt = adhkarRemindersViewModel::dismissPermissionPrompt,
      )
    }

    AnimatedVisibility(
      visible = isBookmarksNotesOpen,
      enter = qabasatPageEnterTransition(reduceAnimations),
      exit = qabasatPageExitTransition(reduceAnimations),
    ) {
      BookmarksNotesScreen(
        uiState = bookmarksNotesUiState,
        onBack = { isBookmarksNotesOpen = false },
        onSearchQueryChange = bookmarksNotesViewModel::setSearchQuery,
        onSelectColorFilter = bookmarksNotesViewModel::setColorFilter,
        onOpenBookmark = { entry ->
          coroutineScope.launch {
            val opened = viewModel.openFromWidget(
              isPdf = entry.mushafIsPdf,
              mushafId = entry.mushafId,
              pageIndex = entry.pageNumber,
            )
            if (opened) {
              hasSelectedSurah = true
              isBookmarksNotesOpen = false
              isHomeOpen = false
              isYourDayOpen = false
              openedChildFromYourDay = false
              isQiblaOpen = false
              isAdhkarOpen = false
              adhkarNavState.resetToHome()
              isIndexOpen = false
              if (entry.hasVerse && !entry.mushafIsPdf && entry.verseKey != null) {
                viewModel.jumpToVerse(entry.verseKey!!, entry.pageNumber)
              }
            } else {
              Toast.makeText(
                context,
                "تعذر فتح المصحف المحدد",
                Toast.LENGTH_SHORT,
              ).show()
            }
          }
        },
        onUpdateBookmarkNote = bookmarksNotesViewModel::updateEntryNoteAndColor,
        onDeleteBookmarkWithUndo = bookmarksNotesViewModel::deleteEntryWithUndo,
        onUndoDelete = bookmarksNotesViewModel::undoLastDelete,
        onClearPendingUndo = bookmarksNotesViewModel::clearPendingUndo,
      )
    }

    AnimatedVisibility(
      visible = isTasbihOpen,
      enter = qabasatPageEnterTransition(reduceAnimations),
      exit = qabasatPageExitTransition(reduceAnimations),
    ) {
      TasbihScreen(
        uiState = tasbihUiState,
        onBack = { isTasbihOpen = false },
        onTapIncrement = tasbihViewModel::tapIncrement,
        onUndoLastTap = tasbihViewModel::undoLastTap,
        onResetCounter = tasbihViewModel::resetCounter,
        onSelectPreset = tasbihViewModel::selectPreset,
        onSelectCustomPhrase = tasbihViewModel::selectCustomPhrase,
        onSelectTarget = tasbihViewModel::setTarget,
        onHapticEnabledChange = tasbihViewModel::setHapticEnabled,
        onSoundEnabledChange = tasbihViewModel::setSoundEnabled,
        onKeepScreenOnChange = tasbihViewModel::setKeepScreenOn,
      )
    }

    when (activeAudioSheet) {
      ReaderAudioSheet.RECITERS -> {
        ReaderReciterPickerHost(
          audioStateFlow = viewModel.audioState,
          primaryReciters = uiState.primaryReciters,
          additionalReciters = uiState.additionalReciters,
          surahs = uiState.surahs,
          isLoading = uiState.recitersLoading,
          errorMessage = uiState.recitersError,
          mode = AudioPickerSheetMode.RECITERS_ONLY,
          isPdfMode = uiState.activeMushafIsPdf,
          reciterSummaries = audioReciterSummaries,
          isListeningOtherRiwaya = uiState.isListeningOtherRiwaya,
          activeOtherRiwayaName = uiState.activeOtherRiwayaName,
          mushafHasOwnReciters = uiState.mushafHasOwnReciters,
          onOpenOtherRiwaya = {
            activeAudioSheet = null
            viewModel.openOtherRiwayaChooser()
          },
          onReturnToMushafReciter = { viewModel.returnToMushafReciter() },
          onRetryLoad = { viewModel.retryLoadReciters() },
          onSelectReciter = { reciter -> viewModel.selectReciter(reciter) },
          onSelectReciterStyle = { reciter, style -> viewModel.selectReciterStyle(reciter, style) },
          onPlayFromAyah = { surahId, ayahNum ->
            hasSelectedSurah = true
            isIndexOpen = false
            viewModel.playFromAyah(surahId, ayahNum)
          },
          onPlayRange = { range ->
            hasSelectedSurah = true
            isIndexOpen = false
            viewModel.playAyahRange(range)
          },
          onClearRange = { viewModel.clearAyahRange() },
          onOpenReciterDownloads = { reciter ->
            activeAudioSheet = null
            viewModel.ensureAllDownloadableRecitersLoaded()
            downloadReciterKey = reciter.key
          },
          onDismiss = { activeAudioSheet = null },
        )
      }

      ReaderAudioSheet.PLAYBACK -> {
        val recitersEmptyForRiwaya = uiState.activeMushafIsPdf &&
          !uiState.recitersLoading &&
          uiState.recitersError == null &&
          uiState.primaryReciters.isEmpty()
        ReaderPlaybackSheetHost(
          audioStateFlow = viewModel.audioState,
          surahs = uiState.surahs,
          isPdfMode = uiState.activeMushafIsPdf,
          recitersEmptyForRiwaya = recitersEmptyForRiwaya,
          isListeningOtherRiwaya = uiState.isListeningOtherRiwaya,
          activeOtherRiwayaName = uiState.activeOtherRiwayaName,
          mushafHasOwnReciters = uiState.mushafHasOwnReciters,
          onOpenOtherRiwaya = {
            activeAudioSheet = null
            viewModel.openOtherRiwayaChooser()
          },
          onReturnToMushafReciter = { viewModel.returnToMushafReciter() },
          onTogglePlayPause = remember(viewModel) { { viewModel.playbackController.togglePlayPause() } },
          onSeekTo = remember(viewModel) { { pos -> viewModel.playbackController.seekTo(pos) } },
          onSeekDelta = remember(viewModel) { { delta -> viewModel.playbackController.seekByDelta(delta) } },
          onNextSurah = remember(viewModel) { { viewModel.playbackController.nextSurah() } },
          onPrevSurah = remember(viewModel) { { viewModel.playbackController.prevSurah() } },
          onCycleSpeed = onCycleSpeed,
          onPlayFromAyah = { surahId, ayahNum ->
            hasSelectedSurah = true
            isIndexOpen = false
            viewModel.playFromAyah(surahId, ayahNum)
          },
          onPlayRange = { range ->
            hasSelectedSurah = true
            isIndexOpen = false
            viewModel.playAyahRange(range)
          },
          onClearRange = { viewModel.clearAyahRange() },
          onDismiss = { activeAudioSheet = null },
          onPlaybackStarted = {
            isCompactPlayerDocked = true
            activeAudioSheet = null
          },
        )
      }

      null -> Unit
    }

    if (otherRiwayaChooserState.isVisible) {
      val currentAudioState by viewModel.audioState.collectAsStateWithLifecycle()
      OtherRiwayaChooserSheet(
        state = otherRiwayaChooserState,
        activeReciter = currentAudioState.currentReciter,
        reciterSummaries = audioReciterSummaries,
        onRetryRiwayat = { viewModel.loadOtherRiwayatCatalog(forceRefresh = true) },
        onSelectRiwaya = { riwaya -> viewModel.selectChooserRiwaya(riwaya) },
        onRetryReciters = {
          otherRiwayaChooserState.selectedRiwaya?.let { r ->
            viewModel.selectChooserRiwaya(r, forceRefresh = true)
          }
        },
        onBackToRiwayat = { viewModel.clearChooserRiwaya() },
        onSelectReciter = { reciter ->
          viewModel.selectOtherRiwayaReciter(reciter)
          isCompactPlayerDocked = true
        },
        onSelectReciterStyle = { reciter, style ->
          viewModel.selectOtherRiwayaReciterStyle(reciter, style)
          isCompactPlayerDocked = true
        },
        onOpenReciterDownloads = { reciter ->
          viewModel.dismissOtherRiwayaChooser()
          viewModel.ensureAllDownloadableRecitersLoaded()
          downloadReciterKey = reciter.key
        },
        onDismiss = { viewModel.dismissOtherRiwayaChooser() },
      )
    }

    if (showSettingsSheet) {
      ReaderSettingsHost(
        viewModel = viewModel,
        isDarkMode = isDarkTheme,
        backgroundTheme = uiState.backgroundTheme,
        effectiveTwoPageMode = effectiveTwoPageMode,
        activeMushafEdition = uiState.mushafEdition,
        activeMushafIsPdf = uiState.activeMushafIsPdf,
        activePdfMushafLabel = uiState.activePdfEntry?.riwayaAr,
        isExtendedQiraatMushaf = uiState.suppressMadinahMetadataForActivePdf,
        extendedPdfPageSizeMode = uiState.extendedPdfPageSizeMode,
        onSelectExtendedPdfPageSizeMode = { mode -> viewModel.setExtendedPdfPageSizeMode(mode) },
        onOpenReciterDownloads = { reciter -> downloadReciterKey = reciter.key },
        onOpenReciterManager = {
          viewModel.ensureAllDownloadableRecitersLoaded()
          showRecitersManager = true
        },
        onOpenTafsirManager = {
          viewModel.ensureTafsirCatalogLoaded()
          showTafsirManager = true
        },
        onOpenAdhanSettings = { showAdhanSettingsSheet = true },
        onOpenAdhkarSettings = { showAdhkarSettingsSheet = true },
        onOpenMushafsManager = {
          viewModel.loadPdfManifest()
          showMushafsManager = true
        },
        onOpenDownloadsManager = {
          showSettingsSheet = false
          showDownloadsManager = true
        },
        onOpenTajweedLegend = {
          viewModel.ensureTajweedLegendLoaded()
          showTajweedLegend = true
        },
        onOpenCredits = {
          adhkarViewModel.onAdhkarSectionOpened()
          viewModel.ensureCreditsLoaded()
          showCreditsDialog = true
        },
        onDismiss = { showSettingsSheet = false },
      )
    }

    if (showAdhkarSettingsSheet) {
      AdhkarSettingsSheet(
        settings = adhkarUiState.settings,
        catalog = adhkarUiState.catalog,
        onFontSizeChange = adhkarViewModel::setFontSizeSp,
        onHapticChange = adhkarViewModel::setHapticOnTap,
        onAutoAdvanceChange = adhkarViewModel::setAutoAdvanceOnComplete,
        onDailyResetChange = adhkarViewModel::setDailyResetEnabled,
        onKeepScreenOnChange = adhkarViewModel::setKeepScreenOn,
        onShowEnglishAndTranslitChange = adhkarViewModel::setShowEnglishAndTransliteration,
        onOpenAdhkarReminders = { isAdhkarRemindersOpen = true },
        onDismiss = { showAdhkarSettingsSheet = false },
      )
    }

    if (showAdhanSettingsSheet && !showMuadhinsSheetFromSettings) {
      val prayerUiState by prayerViewModel.uiState.collectAsStateWithLifecycle()
      AdhanAlarmsManagementSheet(
        adhanSettings = prayerUiState.adhanSettings,
        isTestPlaying = prayerUiState.isTestAdhanPlaying,
        onToggleAlarmsEnabled = prayerViewModel::setAdhanAlarmsEnabled,
        onTogglePersistentCountdown = prayerViewModel::setPersistentCountdownEnabled,
        onSelectPreAdhanMinutes = prayerViewModel::setAdhanPreAlertMinutes,
        onChangeVolumePercent = prayerViewModel::setAdhanVolumePercent,
        onSelectAudioChannel = prayerViewModel::setAdhanAudioChannel,
        onToggleMinVolumeGuard = prayerViewModel::setAdhanMinVolumeGuardEnabled,
        onToggleVibrate = prayerViewModel::setAdhanVibrateEnabled,
        onToggleShortAlertOnly = prayerViewModel::setAdhanShortAlertOnly,
        onSelectBackground = prayerViewModel::setAdhanBackground,
        onEditPrayerSound = { editingAdhanPrayer = it },
        onOpenMuadhinLibrary = {
          muadhinsTargetPrayerFromSettings = null
          showMuadhinsSheetFromSettings = true
        },
        onSavePrayerConfig = prayerViewModel::updatePrayerAlarmConfig,
        onApplyMuezzinToAllWithFajr = prayerViewModel::applyMuezzinToAllPrayersWithFajrPreference,
        muezzinNotes = prayerUiState.muezzinNotes,
        recording404Counts = prayerUiState.muezzin404Counts,
        onSaveMuezzinNote = prayerViewModel::saveMuezzinNote,
        onRecord404Failure = prayerViewModel::recordMuezzin404Failure,
        onClear404Failure = prayerViewModel::clearMuezzin404Failure,
        onUpdateIqamaConfig = prayerViewModel::updateIqamaConfig,
        onTestAdhanNow = { prayerViewModel.startTestAdhan10s() },
        onStopTestAdhan = { prayerViewModel.stopTestAdhan() },
        onRepostNotification = prayerViewModel::repostPersistentNotificationNow,
        prayerSettings = prayerUiState.settings,
        onSelectMethod = prayerViewModel::setCalculationMethod,
        onResetMethodToCountryDefault = prayerViewModel::resetMethodToCountryDefault,
        onSelectMadhab = prayerViewModel::setAsrMadhab,
        onSelectHighLatitudeRule = prayerViewModel::setHighLatitudeRule,
        onAdjustMinutes = prayerViewModel::adjustPrayerMinutes,
        onResetAdjustments = prayerViewModel::resetAllAdjustments,
        onDismiss = {
          showAdhanSettingsSheet = false
          prayerViewModel.refreshAlarmsAndNotification()
        },
        onOpenDownloadsManager = { showDownloadsManager = true },
      )
    }

    if (!showMuadhinsSheetFromSettings) {
      editingAdhanPrayer?.let { targetPrayer ->
        val prayerUiState by prayerViewModel.uiState.collectAsStateWithLifecycle()
        PrayerSoundConfigSheet(
          prayerType = targetPrayer,
          currentConfig = prayerUiState.adhanSettings.configFor(targetPrayer),
          isTestPlaying = prayerUiState.isTestAdhanPlaying,
          audioChannel = prayerUiState.adhanSettings.audioChannel,
          muezzinNotes = prayerUiState.muezzinNotes,
          recording404Counts = prayerUiState.muezzin404Counts,
          onSaveMuezzinNote = prayerViewModel::saveMuezzinNote,
          onRecord404Failure = prayerViewModel::recordMuezzin404Failure,
          onClear404Failure = prayerViewModel::clearMuezzin404Failure,
          onOpenMuadhinLibrary = {
            muadhinsTargetPrayerFromSettings = targetPrayer
            showMuadhinsSheetFromSettings = true
          },
          onSaveConfig = { cfg -> prayerViewModel.updatePrayerAlarmConfig(targetPrayer, cfg) },
          onApplyToAllPrayers = { cfg -> prayerViewModel.applyAlarmConfigToAllPrayers(cfg) },
          onApplyMuezzinToAllWithFajr = prayerViewModel::applyMuezzinToAllPrayersWithFajrPreference,
          onTestAdhanNow = { cfg ->
            prayerViewModel.startTestAdhan10s(prayerType = targetPrayer, configOverride = cfg)
          },
          onStopTestAdhan = { prayerViewModel.stopTestAdhan() },
          onDismiss = { editingAdhanPrayer = null },
          onOpenDownloadsManager = { showDownloadsManager = true },
        )
      }
    }

    if (showMuadhinsSheetFromSettings) {
      val prayerUiState by prayerViewModel.uiState.collectAsStateWithLifecycle()
      val selectedIds = remember(prayerUiState.adhanSettings) {
        PrayerType.entries.mapNotNull { t ->
          val cfg = prayerUiState.adhanSettings.configFor(t)
          cfg.muezzinGroupId ?: cfg.muezzinId
        }.toSet()
      }
      MuadhinPickerSheet(
        prayerType = muadhinsTargetPrayerFromSettings,
        currentConfig = muadhinsTargetPrayerFromSettings?.let { prayerUiState.adhanSettings.configFor(it) } ?: PrayerAlarmConfig(),
        selectedMuezzinIds = selectedIds,
        muezzinNotes = prayerUiState.muezzinNotes,
        recording404Counts = prayerUiState.muezzin404Counts,
        onSaveMuezzinNote = prayerViewModel::saveMuezzinNote,
        onRecord404Failure = prayerViewModel::recordMuezzin404Failure,
        onClear404Failure = prayerViewModel::clearMuezzin404Failure,
        onSelectForPrayer = { targetPrayer, group, rec ->
          prayerViewModel.updatePrayerAlarmConfig(
            targetPrayer,
            buildAlarmConfigForMuezzinRecording(group, rec),
          )
        },
        onSelectForAllPrayers = { group, rec ->
          prayerViewModel.applyMuezzinToAllPrayersWithFajrPreference(group, rec)
        },
        onDismiss = {
          showMuadhinsSheetFromSettings = false
          muadhinsTargetPrayerFromSettings = null
        },
        onOpenDownloadsManager = { showDownloadsManager = true },
      )
    }

    if (showMushafsManager) {
      ReaderMushafsManagerHost(
        viewModel = viewModel,
        activeMushafIsPdf = uiState.activeMushafIsPdf,
        activePdfMushafId = uiState.activePdfMushafId,
        pdfMushafs = uiState.pdfMushafs,
        pdfManifestLoading = uiState.pdfManifestLoading,
        pdfManifestError = uiState.pdfManifestError,
        onClose = { showMushafsManager = false },
        onOpenDownloadsManager = { showDownloadsManager = true },
        onMushafActivated = {
          showMushafsManager = false
          hasSelectedSurah = true
          isIndexOpen = false
        },
      )
    }

    if (showRecitersManager || downloadReciterKey != null) {
      ReaderReciterManagerHost(
        viewModel = viewModel,
        surahs = uiState.surahs,
        initialReciterKey = downloadReciterKey,
        onClose = {
          showRecitersManager = false
          downloadReciterKey = null
        },
        onOpenDownloadsManager = { showDownloadsManager = true },
      )
    }

    if (showTajweedLegend) {
      val activePdfEntry = uiState.activePdfEntry
      TajweedLegendSheet(
        rules = uiState.tajweedRules,
        colorsGuideSections = uiState.colorsGuideSections,
        colorsGuideLoading = uiState.colorsGuideLoading,
        colorsGuideError = uiState.colorsGuideError,
        activeMushafIsPdf = uiState.activeMushafIsPdf,
        activePdfMushafId = uiState.activePdfMushafId,
        activePdfRiwayaAr = activePdfEntry?.riwayaAr,
        onRetryColorsGuide = { viewModel.retryColorsGuide() },
        onDismiss = { showTajweedLegend = false },
      )
    }

    if (showCreditsDialog) {
      val adhkarCat = adhkarUiState.catalog
      val extraAdhkarCredits = remember(adhkarCat) {
        val seenExtra = adhkarCat?.extraSources?.firstOrNull {
          it.id.equals("seen", ignoreCase = true) || it.titleAr.contains("Seen", ignoreCase = true)
        }
        listOf(
          com.example.data.quran.CreditSourceInfo(
            id = "adhkar_hisn_almuslim",
            title = "Hisn al-Muslim by Sa'id bin Ali bin Wahf Al-Qahtani (data from github.com/rn0x/hisn_almuslim_json)",
            organization = "حصن المسلم — سعيد بن علي بن وهف القحطاني",
            url = adhkarCat?.sourceUrl?.takeIf { it.isNotBlank() } ?: "https://github.com/rn0x/hisn_almuslim_json",
            license = adhkarCat?.license?.takeIf { it.isNotBlank() } ?: "راجع صفحة المصدر",
            usage = "نصوص الأذكار والأدعية وتخريجاتها",
          ),
          com.example.data.quran.CreditSourceInfo(
            id = "adhkar_seen_arabic",
            title = "Morning & Evening Adhkar database by Seen Arabic (MIT License)",
            organization = "قاعدة أذكار الصباح والمساء — Seen Arabic",
            url = seenExtra?.url?.takeIf { it.isNotBlank() } ?: "https://github.com/Seen-Arabic/Morning-And-Evening-Adhkar-DB",
            license = seenExtra?.license?.takeIf { it.isNotBlank() } ?: "MIT License",
            usage = "أذكار الصباح والمساء والترجمة والنطق الصوتي والفضل والمصادر",
          ),
        )
      }
      CreditsAndIntegrityDialog(
        credits = uiState.credits,
        assetHashes = uiState.assetHashes,
        tajweedRenderPathLabel = uiState.tajweedRenderPathLabel,
        androidApiLevelText = uiState.androidApiLevelText,
        extraAdhkarCredits = extraAdhkarCredits,
        onDismiss = { showCreditsDialog = false },
      )
    }

    if (pendingMushafDestination != null && !hasDownloadedMushaf) {
      val selectorStorageState by viewModel.storageState.collectAsStateWithLifecycle()
      MushafSelectorScreen(
        downloadStates = mushafDownloadStates,
        onStartDownload = remember(viewModel) { { item -> viewModel.startMushafDownload(item) } },
        onCancelDownload = remember(viewModel) { { id -> viewModel.cancelMushafDownload(id) } },
        onClose = { pendingMushafDestination = null },
        storageState = selectorStorageState,
      )
    }

    val isMutashabihatEnabledMushaf = activeMushafIdResolved == "madinah_1421" || activeMushafIdResolved == "tajweed_v4"
    val firstSelectedVerseKey = selectedVerseKeys.firstOrNull()
    val shouldShowSelectionBar = selectedVerseKeys.isNotEmpty() && !isInsightsOpen && !isMutashabihatOpen && !isIndexOpen && !isHomeOpen && !isYourDayOpen && !isQiblaOpen && !isAdhkarOpen && !isKhatmaOpen && !isAdhkarRemindersOpen && !isBookmarksNotesOpen && !isTasbihOpen && !uiState.activeMushafIsPdf
    LaunchedEffect(firstSelectedVerseKey, shouldShowSelectionBar, isMutashabihatEnabledMushaf) {
      if (shouldShowSelectionBar && isMutashabihatEnabledMushaf && firstSelectedVerseKey != null) {
        viewModel.prepareMenuMutashabihatCount(firstSelectedVerseKey)
      } else {
        viewModel.prepareMenuMutashabihatCount(null)
      }
    }

    if (shouldShowSelectionBar) {
      val allSelectedBookmarked = selectedVerseKeys.all { ayahBookmarkKeySet.contains(it) }
      AyahSelectionActionBar(
        selectionRect = activeSelectionRectLocal,
        rootWidthPx = rootWidthPx,
        rootHeightPx = rootHeightPx,
        isTopChromeVisible = isChromeVisible,
        isBookmarked = allSelectedBookmarked,
        showMutashabihat = isMutashabihatEnabledMushaf,
        firstSelectedVerseKey = firstSelectedVerseKey,
        menuMutashabihatState = menuMutashabihatState,
        onPlay = {
          viewModel.playFromSelectedAyahs()
          isCompactPlayerDocked = true
        },
        onOpenTafsir = {
          insightsInitialFilter = InsightsSourceFilter.TAFSIR
          viewModel.openInsightsForSelectedAyahs()
        },
        onOpenTranslation = {
          insightsInitialFilter = InsightsSourceFilter.TRANSLATION
          viewModel.openInsightsForSelectedAyahs()
        },
        onCopy = {
          coroutineScope.launch {
            viewModel.buildSharePayloadForSelectedAyahs()
              .onSuccess { (copyText, _) ->
                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                clipboard?.setPrimaryClip(ClipData.newPlainText("الآية", copyText))
                Toast.makeText(context, "تم نسخ نص الآية", Toast.LENGTH_SHORT).show()
              }
              .onFailure {
                Toast.makeText(context, "تعذر تجهيز نص الآية للنسخ", Toast.LENGTH_SHORT).show()
              }
          }
        },
        onShare = {
          coroutineScope.launch {
            viewModel.buildSharePayloadForSelectedAyahs()
              .onSuccess { (shareText, _) ->
                val sendIntent = Intent(Intent.ACTION_SEND).apply {
                  type = "text/plain"
                  putExtra(Intent.EXTRA_TEXT, shareText)
                }
                context.startActivity(Intent.createChooser(sendIntent, "مشاركة الآية"))
              }
              .onFailure {
                Toast.makeText(context, "تعذر تجهيز نص الآية للمشاركة", Toast.LENGTH_SHORT).show()
              }
          }
        },
        onBookmark = {
          coroutineScope.launch {
            val firstKey = selectedVerseKeys.firstOrNull()
            val (added, _) = viewModel.toggleBookmarkForSelectedAyahs()
            if (added && firstKey != null) {
              val parts = firstKey.split(":")
              val sId = parts.getOrNull(0)?.toIntOrNull() ?: 0
              val aNum = parts.getOrNull(1)?.toIntOrNull() ?: 0
              val sName = surahsById[sId]?.nameArabic.orEmpty()
              val existing = bookmarksNotesViewModel.findExistingEntry(
                mushafKey = activeMushafKeyResolved,
                surahId = sId,
                ayahNumber = aNum,
                pageNumber = uiState.currentPage,
              )
              if (existing == null && sId > 0 && aNum > 0) {
                bookmarksNotesViewModel.saveBookmarkNote(
                  surahId = sId,
                  surahNameAr = sName,
                  ayahNumber = aNum,
                  pageNumber = uiState.currentPage,
                  mushafKey = activeMushafKeyResolved,
                  mushafId = activeMushafIdResolved,
                  mushafIsPdf = uiState.activeMushafIsPdf,
                  mushafLabel = activeMushafLabelResolved,
                  noteText = "",
                  colorTag = BookmarkColorTag.GOLD,
                )
              }
            }
            Toast.makeText(
              context,
              if (added) "تمت إضافة المرجعية" else "تمت إزالة المرجعية",
              Toast.LENGTH_SHORT,
            ).show()
          }
        },
        onAddNote = {
          val firstKey = selectedVerseKeys.firstOrNull() ?: return@AyahSelectionActionBar
          val parts = firstKey.split(":")
          val sId = parts.getOrNull(0)?.toIntOrNull() ?: 0
          val aNum = parts.getOrNull(1)?.toIntOrNull() ?: 0
          val sName = surahsById[sId]?.nameArabic.orEmpty()
          val existing = bookmarksNotesViewModel.findExistingEntry(
            mushafKey = activeMushafKeyResolved,
            surahId = sId,
            ayahNumber = aNum,
            pageNumber = uiState.currentPage,
          )
          pendingBookmarkNoteDraft = ReaderBookmarkNoteDraft(
            surahId = sId,
            surahNameAr = sName,
            ayahNumber = aNum,
            pageNumber = uiState.currentPage,
            mushafKey = activeMushafKeyResolved,
            mushafId = activeMushafIdResolved,
            mushafIsPdf = uiState.activeMushafIsPdf,
            mushafLabel = activeMushafLabelResolved,
            existingNote = existing?.noteText.orEmpty(),
            existingColor = existing?.colorTag ?: BookmarkColorTag.GOLD,
          )
        },
        onOpenMutashabihat = {
          val firstKey = selectedVerseKeys.firstOrNull() ?: return@AyahSelectionActionBar
          viewModel.openMutashabihatForVerse(firstKey)
        },
        onClose = { viewModel.clearVerseSelection() },
      )
    }

    pendingBookmarkNoteDraft?.let { draft ->
      val dialogTitle = when {
        draft.surahNameAr.isNotBlank() && draft.ayahNumber > 0 ->
          "سورة ${draft.surahNameAr} • آية ${com.example.data.prayer.PrayerFormatters.toArabicIndicDigits(draft.ayahNumber)}"
        draft.surahNameAr.isNotBlank() ->
          "سورة ${draft.surahNameAr} • ص ${com.example.data.prayer.PrayerFormatters.toArabicIndicDigits(draft.pageNumber)}"
        else ->
          "صفحة ${com.example.data.prayer.PrayerFormatters.toArabicIndicDigits(draft.pageNumber)}"
      }
      BookmarkNoteEditorDialog(
        title = dialogTitle,
        subtitle = draft.mushafLabel,
        initialNoteText = draft.existingNote,
        initialColorTag = draft.existingColor,
        confirmButtonLabel = "حفظ العلامة",
        onDismiss = { pendingBookmarkNoteDraft = null },
        onSave = { noteText, colorTag ->
          bookmarksNotesViewModel.saveBookmarkNote(
            surahId = draft.surahId,
            surahNameAr = draft.surahNameAr,
            ayahNumber = draft.ayahNumber,
            pageNumber = draft.pageNumber,
            mushafKey = draft.mushafKey,
            mushafId = draft.mushafId,
            mushafIsPdf = draft.mushafIsPdf,
            mushafLabel = draft.mushafLabel,
            noteText = noteText,
            colorTag = colorTag,
          )
          pendingBookmarkNoteDraft = null
          Toast.makeText(context, "تم حفظ العلامة والملاحظة", Toast.LENGTH_SHORT).show()
        },
      )
    }

    AnimatedVisibility(
      visible = activeQuarterBannerText != null && !isHomeOpen && !isYourDayOpen && !isIndexOpen && !isKhatmaOpen && !isAdhkarRemindersOpen && !isBookmarksNotesOpen && !isTasbihOpen,
      enter = fadeIn() + slideInVertically { it / 2 },
      exit = fadeOut() + slideOutVertically { it / 2 },
      modifier = Modifier
        .align(Alignment.BottomCenter)
        .padding(bottom = 72.dp),
    ) {
      Surface(
        shape = RoundedCornerShape(20.dp),
        color = Color(0xFF143833).copy(alpha = 0.95f),
        border = BorderStroke(1.dp, QabasatNightGold.copy(alpha = 0.6f)),
        shadowElevation = 8.dp,
        modifier = Modifier.testTag("quarter_hizb_banner"),
      ) {
        Text(
          text = activeQuarterBannerText.orEmpty(),
          style = MaterialTheme.typography.titleMedium.copy(
            fontFamily = AmiriFontFamily,
            fontWeight = FontWeight.Bold,
          ),
          color = QabasatNightGold,
          modifier = Modifier.padding(horizontal = 22.dp, vertical = 9.dp),
        )
      }
    }

    ReaderVerseInsightsHost(
      verseInsightsStateFlow = viewModel.verseInsightsState,
      tafsirCatalogStateFlow = viewModel.tafsirCatalogState,
      checkedTafsirIdsFlow = viewModel.checkedTafsirEditionIdsState,
      tafsirFontSizeSpFlow = viewModel.tafsirFontSizeSpState,
      surahsById = surahsById,
      initialSourceFilter = insightsInitialFilter,
      onToggleSourceChecked = remember(viewModel) { { id, checked -> viewModel.toggleTafsirSourceChecked(id, checked) } },
      onChangeTafsirFontSizeSp = remember(viewModel) { { sizeSp -> viewModel.setTafsirFontSizeSp(sizeSp) } },
      onOpenTafsirManager = remember(viewModel) {
        {
          viewModel.ensureTafsirCatalogLoaded()
          showTafsirManager = true
        }
      },
      onPlaySingleAyah = remember(viewModel) { { surahId, ayahNum -> viewModel.playSingleAyah(surahId, ayahNum) } },
      onPlayFromAyah = remember(viewModel) { { surahId, ayahNum -> viewModel.playFromAyah(surahId, ayahNum) } },
      onPlayAyahRange = remember(viewModel) { { range -> viewModel.playAyahRange(range) } },
      onOpenRangePicker = remember { { activeAudioSheet = ReaderAudioSheet.PLAYBACK } },
      onDismiss = remember(viewModel) { { viewModel.dismissVerseInsights() } },
      onSheetTopInRootChanged = remember { { top -> sheetTopInRootWindow = top } },
      modifier = Modifier.align(Alignment.BottomCenter),
    )

    if (showTafsirManager) {
      ReaderTafsirManagerHost(
        viewModel = viewModel,
        onClose = { showTafsirManager = false },
        onOpenDownloadsManager = { showDownloadsManager = true },
      )
    }

    if (showDownloadsManager) {
      val unifiedItems by viewModel.unifiedDownloadItems.collectAsStateWithLifecycle()
      val unifiedSummary by viewModel.unifiedQueueSummary.collectAsStateWithLifecycle()
      val allowMobileDataDownloads by viewModel.allowMobileDataDownloadsState.collectAsStateWithLifecycle()
      DownloadsManagerScreen(
        items = unifiedItems,
        summary = unifiedSummary,
        allowMobileDataDownloads = allowMobileDataDownloads,
        onToggleAllowMobileData = viewModel::setAllowMobileDataDownloads,
        onPauseItem = viewModel::pauseUnifiedDownload,
        onResumeItem = viewModel::resumeUnifiedDownload,
        onCancelItem = viewModel::cancelUnifiedDownload,
        onRetryItem = viewModel::retryUnifiedDownload,
        onPauseAll = viewModel::pauseAllUnifiedDownloads,
        onResumeAll = viewModel::resumeAllUnifiedDownloads,
        onCancelAll = viewModel::cancelAllUnifiedDownloads,
        onClearCompleted = viewModel::clearCompletedUnifiedDownloads,
        onRetryAllFailed = viewModel::retryAllFailedUnifiedDownloads,
        onClose = { showDownloadsManager = false },
      )
    }

    AnimatedVisibility(
      visible = isMutashabihatOpen,
      enter = qabasatPageEnterTransition(reduceAnimations),
      exit = qabasatPageExitTransition(reduceAnimations),
    ) {
      MutashabihatScreen(
        uiState = mutashabihatState,
        onBack = remember(viewModel) { { viewModel.dismissMutashabihat() } },
        onNavigateToAyah = remember(viewModel) {
          { sId, aNum, dir -> viewModel.navigateMutashabihatTo(sId, aNum, dir) }
        },
        onSelectMinWords = remember(viewModel) {
          { minW -> viewModel.setMutashabihatMinWords(minW) }
        },
        onTapWord = remember(viewModel) {
          { tokIdx -> viewModel.onMutashabihatWordTapped(tokIdx) }
        },
        onClearWordSelection = remember(viewModel) {
          { viewModel.clearMutashabihatWordSelection() }
        },
        onGoToReaderAyah = remember(viewModel) {
          { vk, page -> viewModel.openMutashabihatTargetInReader(vk, page) }
        },
      )
    }

    AppUpdateDialogHost(viewModel = viewModel)
  }
}

@Composable
private fun AyahSelectionActionBar(
  selectionRect: PageSelectionRootRect?,
  rootWidthPx: Float,
  rootHeightPx: Float,
  isTopChromeVisible: Boolean,
  isBookmarked: Boolean,
  showMutashabihat: Boolean,
  firstSelectedVerseKey: String?,
  menuMutashabihatState: MenuMutashabihatState,
  onPlay: () -> Unit,
  onOpenTafsir: () -> Unit,
  onOpenTranslation: () -> Unit,
  onCopy: () -> Unit,
  onShare: () -> Unit,
  onBookmark: () -> Unit,
  onAddNote: () -> Unit,
  onOpenMutashabihat: () -> Unit,
  onClose: () -> Unit,
) {
  val density = LocalDensity.current
  var barSize by remember { mutableStateOf(IntSize.Zero) }
  val edgePadPx = with(density) { 10.dp.roundToPx() }
  val gapPx = with(density) { 14.dp.roundToPx() }
  val minTopPx = with(density) { if (isTopChromeVisible) 88.dp.roundToPx() else 18.dp.roundToPx() }
  val bottomFallbackPx = with(density) { 86.dp.roundToPx() }

  val offset = if (barSize.width > 0 && barSize.height > 0 && rootWidthPx > 0f && rootHeightPx > 0f) {
    val maxX = (rootWidthPx.roundToInt() - barSize.width - edgePadPx).coerceAtLeast(edgePadPx)
    val maxY = (rootHeightPx.roundToInt() - barSize.height - edgePadPx).coerceAtLeast(minTopPx)
    if (selectionRect != null) {
      val centerX = ((selectionRect.left + selectionRect.right) * 0.5f).roundToInt()
      val x = (centerX - barSize.width / 2).coerceIn(edgePadPx, maxX)
      val aboveY = (selectionRect.top - barSize.height - gapPx).roundToInt()
      val y = if (aboveY >= minTopPx) {
        aboveY.coerceAtMost(maxY)
      } else {
        (selectionRect.bottom + gapPx + with(density) { 18.dp.roundToPx() }).roundToInt().coerceIn(minTopPx, maxY)
      }
      IntOffset(x, y)
    } else {
      val x = ((rootWidthPx.roundToInt() - barSize.width) / 2).coerceIn(edgePadPx, maxX)
      val y = (rootHeightPx.roundToInt() - barSize.height - bottomFallbackPx).coerceIn(minTopPx, maxY)
      IntOffset(x, y)
    }
  } else {
    IntOffset(edgePadPx, minTopPx)
  }

  Surface(
    shape = RoundedCornerShape(26.dp),
    color = MaterialTheme.colorScheme.surface,
    tonalElevation = 6.dp,
    shadowElevation = 10.dp,
    modifier = Modifier
      .offset { offset }
      .onSizeChanged { barSize = it }
      .border(
        width = 1.dp,
        color = MaterialTheme.colorScheme.outline.copy(alpha = 0.28f),
        shape = RoundedCornerShape(26.dp),
      )
      .testTag("ayah_selection_action_bar"),
  ) {
    Row(
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(2.dp),
      modifier = Modifier
        .horizontalScroll(rememberScrollState())
        .padding(horizontal = 8.dp, vertical = 2.dp),
    ) {
      SelectionPillAction(
        icon = Icons.Filled.PlayArrow,
        label = "تلاوة",
        contentDescription = "تشغيل التلاوة",
        onClick = onPlay,
        testTag = "selection_action_play",
      )
      SelectionPillAction(
        icon = Icons.AutoMirrored.Filled.MenuBook,
        label = "تفسير",
        contentDescription = "تفسير الآية",
        onClick = onOpenTafsir,
        testTag = "selection_action_tafsir",
      )
      SelectionPillAction(
        icon = Icons.Filled.Translate,
        label = "ترجمة",
        contentDescription = "ترجمة الآية",
        onClick = onOpenTranslation,
        testTag = "selection_action_translation",
      )
      if (showMutashabihat) {
        val matchingReady = (menuMutashabihatState as? MenuMutashabihatState.Ready)
          ?.takeIf { it.verseKey == firstSelectedVerseKey }
        val mutashabihatLabel = if (matchingReady != null) {
          formatMutashabihatMenuLabel(matchingReady.count)
        } else {
          "المتشابهات"
        }
        SelectionPillAction(
          icon = Icons.Filled.CompareArrows,
          label = mutashabihatLabel,
          contentDescription = mutashabihatLabel,
          isLoading = matchingReady == null,
          onClick = onOpenMutashabihat,
          testTag = "selection_action_mutashabihat",
        )
      }
      SelectionPillAction(
        icon = Icons.Filled.ContentCopy,
        label = "نسخ",
        contentDescription = "نسخ الآية",
        onClick = onCopy,
        testTag = "selection_action_copy",
      )
      IconButton(
        onClick = onShare,
        modifier = Modifier
          .minimumInteractiveComponentSize()
          .testTag("selection_action_share"),
      ) {
        Icon(
          imageVector = Icons.Filled.Share,
          contentDescription = "مشاركة الآية",
          tint = MaterialTheme.colorScheme.primary,
          modifier = Modifier.size(19.dp),
        )
      }
      IconButton(
        onClick = onBookmark,
        modifier = Modifier
          .minimumInteractiveComponentSize()
          .testTag("selection_action_bookmark"),
      ) {
        Icon(
          imageVector = if (isBookmarked) Icons.Filled.Bookmark else Icons.Outlined.BookmarkBorder,
          contentDescription = "إضافة علامة مرجعية",
          tint = if (isBookmarked) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary,
          modifier = Modifier.size(19.dp),
        )
      }
      SelectionPillAction(
        icon = Icons.Filled.EditNote,
        label = "ملاحظة",
        contentDescription = "إضافة ملاحظة أو لون",
        onClick = onAddNote,
        testTag = "selection_action_note",
      )
      IconButton(
        onClick = onClose,
        modifier = Modifier
          .minimumInteractiveComponentSize()
          .testTag("selection_action_close"),
      ) {
        Icon(
          imageVector = Icons.Filled.Close,
          contentDescription = "إلغاء التحديد",
          tint = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.size(19.dp),
        )
      }
    }
  }
}

@Composable
private fun SelectionPillAction(
  icon: androidx.compose.ui.graphics.vector.ImageVector,
  label: String,
  contentDescription: String,
  onClick: () -> Unit,
  testTag: String,
  isLoading: Boolean = false,
) {
  Row(
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(4.dp),
    modifier = Modifier
      .clip(RoundedCornerShape(18.dp))
      .clickable(onClick = onClick)
      .minimumInteractiveComponentSize()
      .padding(horizontal = 8.dp, vertical = 6.dp)
      .testTag(testTag),
  ) {
    Icon(
      imageVector = icon,
      contentDescription = contentDescription,
      tint = MaterialTheme.colorScheme.primary,
      modifier = Modifier.size(18.dp),
    )
    Text(
      text = label,
      style = MaterialTheme.typography.labelMedium,
      fontWeight = FontWeight.SemiBold,
      color = MaterialTheme.colorScheme.onSurface,
      maxLines = 1,
    )
    if (isLoading) {
      CircularProgressIndicator(
        modifier = Modifier
          .size(13.dp)
          .testTag("${testTag}_loading"),
        strokeWidth = 1.6.dp,
        color = MaterialTheme.colorScheme.primary,
      )
    }
  }
}

@Composable
private fun ReaderPagerHost(
  currentPage: Int,
  totalPages: Int,
  effectiveTwoPageMode: Boolean,
  backgroundTheme: BackgroundTheme,
  bookmarkSet: Set<Int>,
  isDarkTheme: Boolean,
  isPdfMode: Boolean,
  isExtendedDirectPdf: Boolean = false,
  pageNumberOffset: Int = 0,
  settledAvailWidthDp: Dp,
  settledAvailHeightDp: Dp,
  pagesStateFlow: StateFlow<Map<Int, PageLoadState>>,
  activePlayingVerseKeyProvider: () -> String?,
  selectedVerseKeysProvider: () -> Set<String>,
  onUpdateRenderSpec: (widthPx: Int, heightPx: Int, density: Float, fontScale: Float, isTwoPageMode: Boolean) -> Unit,
  onPageChanged: (Int) -> Unit,
  onToggleBookmark: (Int) -> Unit,
  onRetry: (Int) -> Unit,
  onNonWordTapped: () -> Unit,
  onWordTapped: (String, Int, String) -> Unit,
  onWordLongPressed: (String, Int, String) -> Unit,
  onSelectionHandleDragged: (Boolean, String, Int, String) -> Unit,
  onSelectionBoundsChanged: (Int, PageSelectionRootRect?) -> Unit,
  modifier: Modifier = Modifier,
) {
  val pages by pagesStateFlow.collectAsStateWithLifecycle()
  val density = LocalDensity.current

  val (settledSlotW, settledSlotH) = remember(
    effectiveTwoPageMode,
    isExtendedDirectPdf,
    settledAvailWidthDp,
    settledAvailHeightDp,
  ) {
    if (effectiveTwoPageMode) {
      (settledAvailWidthDp / 2f).coerceAtLeast(1.dp) to settledAvailHeightDp.coerceAtLeast(1.dp)
    } else if (isExtendedDirectPdf) {
      settledAvailWidthDp.coerceAtLeast(1.dp) to settledAvailHeightDp.coerceAtLeast(1.dp)
    } else if (settledAvailHeightDp > 0.dp && (settledAvailWidthDp / settledAvailHeightDp) > MUSHAF_PAGE_ASPECT_RATIO) {
      (settledAvailHeightDp * MUSHAF_PAGE_ASPECT_RATIO) to settledAvailHeightDp
    } else {
      settledAvailWidthDp to (settledAvailWidthDp / MUSHAF_PAGE_ASPECT_RATIO)
    }
  }
  val bitmapWidthPx = with(density) { settledSlotW.coerceAtLeast(1.dp).roundToPx() }
  val bitmapHeightPx = with(density) { settledSlotH.coerceAtLeast(1.dp).roundToPx() }

  LaunchedEffect(bitmapWidthPx, bitmapHeightPx, density.density, density.fontScale, effectiveTwoPageMode) {
    onUpdateRenderSpec(bitmapWidthPx, bitmapHeightPx, density.density, density.fontScale, effectiveTwoPageMode)
  }

  BoxWithConstraints(modifier = modifier) {
    val availW = maxWidth
    val availH = maxHeight
    val safeTotalPages = totalPages.coerceAtLeast(1)

    if (effectiveTwoPageMode) {
      val spreadCount = ((safeTotalPages + 1) / 2).coerceAtLeast(1)
      val targetSpreadIndex = ((currentPage - 1) / 2).coerceIn(0, spreadCount - 1)
      val spreadPagerState = rememberPagerState(
        initialPage = targetSpreadIndex,
        pageCount = { spreadCount },
      )

      LaunchedEffect(currentPage, spreadCount) {
        val expectedSpread = ((currentPage - 1) / 2).coerceIn(0, spreadCount - 1)
        if (spreadPagerState.currentPage != expectedSpread) {
          spreadPagerState.scrollToPage(expectedSpread)
        }
      }

      LaunchedEffect(spreadPagerState, safeTotalPages) {
        snapshotFlow { spreadPagerState.currentPage }
          .distinctUntilChanged()
          .collect { spreadIdx ->
            val oddPage = ((spreadIdx * 2) + 1).coerceIn(1, safeTotalPages)
            if (currentPage !in oddPage..(oddPage + 1)) {
              onPageChanged(oddPage)
            }
          }
      }

      val onEmptyAreaTapIfNotSwiping: () -> Unit = remember(spreadPagerState, onNonWordTapped) {
        {
          if (!spreadPagerState.isScrollInProgress) {
            onNonWordTapped()
          }
        }
      }

      CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        HorizontalPager(
          state = spreadPagerState,
          beyondViewportPageCount = 1,
          key = { spreadIndex -> spreadIndex },
          modifier = Modifier
            .fillMaxSize()
            .testTag("mushaf_spread_pager"),
        ) { spreadIndex ->
          val rightPage = ((spreadIndex * 2) + 1).coerceIn(1, safeTotalPages)
          val leftPage = (rightPage + 1).coerceAtMost(safeTotalPages)
          val rightState = pages[rightPage]
          val leftState = pages[leftPage]
          Row(
            modifier = Modifier
              .fillMaxSize()
              .pointerInput(onEmptyAreaTapIfNotSwiping) {
                detectTapGestures(onTap = { onEmptyAreaTapIfNotSwiping() })
              },
          ) {
            MushafPageFrame(
              pageNumber = rightPage,
              pageState = rightState,
              backgroundTheme = backgroundTheme,
              isBookmarked = bookmarkSet.contains(rightPage),
              isDarkTheme = isDarkTheme,
              activePlayingVerseKeyProvider = activePlayingVerseKeyProvider,
              selectedVerseKeysProvider = selectedVerseKeysProvider,
              onToggleBookmark = remember(onToggleBookmark, rightPage) { { onToggleBookmark(rightPage) } },
              onRetry = remember(onRetry, rightPage) { { onRetry(rightPage) } },
              onNonWordTapped = onEmptyAreaTapIfNotSwiping,
              onWordTapped = onWordTapped,
              onWordLongPressed = onWordLongPressed,
              onSelectionHandleDragged = onSelectionHandleDragged,
              onSelectionBoundsChanged = onSelectionBoundsChanged,
              isPdfMode = isPdfMode,
              pageNumberOffset = pageNumberOffset,
              modifier = Modifier
                .weight(1f)
                .fillMaxHeight(),
            )
            if (leftPage != rightPage) {
              MushafPageFrame(
                pageNumber = leftPage,
                pageState = leftState,
                backgroundTheme = backgroundTheme,
                isBookmarked = bookmarkSet.contains(leftPage),
                isDarkTheme = isDarkTheme,
                activePlayingVerseKeyProvider = activePlayingVerseKeyProvider,
                selectedVerseKeysProvider = selectedVerseKeysProvider,
                onToggleBookmark = remember(onToggleBookmark, leftPage) { { onToggleBookmark(leftPage) } },
                onRetry = remember(onRetry, leftPage) { { onRetry(leftPage) } },
                onNonWordTapped = onEmptyAreaTapIfNotSwiping,
                onWordTapped = onWordTapped,
                onWordLongPressed = onWordLongPressed,
                onSelectionHandleDragged = onSelectionHandleDragged,
                onSelectionBoundsChanged = onSelectionBoundsChanged,
                isPdfMode = isPdfMode,
                pageNumberOffset = pageNumberOffset,
                modifier = Modifier
                  .weight(1f)
                  .fillMaxHeight(),
              )
            } else {
              Box(
                modifier = Modifier
                  .weight(1f)
                  .fillMaxHeight(),
              )
            }
          }
        }
      }
    } else {
      val singlePagerState = rememberPagerState(
        initialPage = (currentPage - 1).coerceIn(0, safeTotalPages - 1),
        pageCount = { safeTotalPages },
      )

      LaunchedEffect(currentPage, safeTotalPages) {
        val targetIdx = (currentPage - 1).coerceIn(0, safeTotalPages - 1)
        if (singlePagerState.currentPage != targetIdx) {
          singlePagerState.scrollToPage(targetIdx)
        }
      }

      LaunchedEffect(singlePagerState, safeTotalPages) {
        snapshotFlow { singlePagerState.currentPage }
          .distinctUntilChanged()
          .collect { idx ->
            onPageChanged((idx + 1).coerceIn(1, safeTotalPages))
          }
      }

      val onEmptyAreaTapIfNotSwiping: () -> Unit = remember(singlePagerState, onNonWordTapped) {
        {
          if (!singlePagerState.isScrollInProgress) {
            onNonWordTapped()
          }
        }
      }

      val (pageWidth, pageHeight) = remember(availW, availH, isExtendedDirectPdf) {
        if (isExtendedDirectPdf) {
          availW to availH
        } else if (availH > 0.dp && (availW / availH) > MUSHAF_PAGE_ASPECT_RATIO) {
          (availH * MUSHAF_PAGE_ASPECT_RATIO) to availH
        } else {
          availW to (availW / MUSHAF_PAGE_ASPECT_RATIO)
        }
      }

      CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        HorizontalPager(
          state = singlePagerState,
          beyondViewportPageCount = 1,
          key = { pageIdx -> pageIdx + 1 },
          modifier = Modifier
            .fillMaxSize()
            .testTag("mushaf_single_pager"),
        ) { pageIdx ->
          val pageNum = pageIdx + 1
          val pageState = pages[pageNum]
          Box(
            modifier = Modifier
              .fillMaxSize()
              .pointerInput(onEmptyAreaTapIfNotSwiping) {
                detectTapGestures(onTap = { onEmptyAreaTapIfNotSwiping() })
              },
            contentAlignment = Alignment.Center,
          ) {
            MushafPageFrame(
              pageNumber = pageNum,
              pageState = pageState,
              backgroundTheme = backgroundTheme,
              isBookmarked = bookmarkSet.contains(pageNum),
              isDarkTheme = isDarkTheme,
              activePlayingVerseKeyProvider = activePlayingVerseKeyProvider,
              selectedVerseKeysProvider = selectedVerseKeysProvider,
              onToggleBookmark = remember(onToggleBookmark, pageNum) { { onToggleBookmark(pageNum) } },
              onRetry = remember(onRetry, pageNum) { { onRetry(pageNum) } },
              onNonWordTapped = onEmptyAreaTapIfNotSwiping,
              onWordTapped = onWordTapped,
              onWordLongPressed = onWordLongPressed,
              onSelectionHandleDragged = onSelectionHandleDragged,
              onSelectionBoundsChanged = onSelectionBoundsChanged,
              isPdfMode = isPdfMode,
              pageNumberOffset = pageNumberOffset,
              modifier = Modifier.size(width = pageWidth, height = pageHeight),
            )
          }
        }
      }
    }
  }
}

@Composable
private fun ReaderVerseInsightsHost(
  verseInsightsStateFlow: StateFlow<VerseInsightsUiState>,
  tafsirCatalogStateFlow: StateFlow<com.example.data.quran.TafsirCatalogUiState>,
  checkedTafsirIdsFlow: StateFlow<Set<String>>,
  tafsirFontSizeSpFlow: StateFlow<Float>,
  surahsById: Map<Int, SurahMeta>,
  initialSourceFilter: InsightsSourceFilter,
  onToggleSourceChecked: (String, Boolean) -> Unit,
  onChangeTafsirFontSizeSp: (Float) -> Unit,
  onOpenTafsirManager: () -> Unit,
  onPlaySingleAyah: (Int, Int) -> Unit,
  onPlayFromAyah: (Int, Int) -> Unit,
  onPlayAyahRange: (RecitationRange) -> Unit,
  onOpenRangePicker: () -> Unit,
  onDismiss: () -> Unit,
  onSheetTopInRootChanged: (Float?) -> Unit,
  modifier: Modifier = Modifier,
) {
  val state by verseInsightsStateFlow.collectAsStateWithLifecycle()
  val catalog by tafsirCatalogStateFlow.collectAsStateWithLifecycle()
  val checkedIds by checkedTafsirIdsFlow.collectAsStateWithLifecycle()
  val tafsirFontSizeSp by tafsirFontSizeSpFlow.collectAsStateWithLifecycle()
  VerseInsightsSheet(
    state = state,
    surahsById = surahsById,
    downloadedSources = catalog.downloadedEditions,
    checkedEditionIds = checkedIds,
    tafsirFontSizeSp = tafsirFontSizeSp,
    onChangeTafsirFontSizeSp = onChangeTafsirFontSizeSp,
    onToggleSourceChecked = onToggleSourceChecked,
    onOpenTafsirManager = onOpenTafsirManager,
    onPlaySingleAyah = onPlaySingleAyah,
    onPlayFromAyah = onPlayFromAyah,
    onPlayAyahRange = onPlayAyahRange,
    onOpenRangePicker = onOpenRangePicker,
    onDismiss = onDismiss,
    onSheetTopInRootChanged = onSheetTopInRootChanged,
    initialSourceFilter = initialSourceFilter,
    modifier = modifier,
  )
}

@Composable
private fun ReaderTafsirManagerHost(
  viewModel: QabasatViewModel,
  onClose: () -> Unit,
  onOpenDownloadsManager: () -> Unit,
) {
  val catalogState by viewModel.tafsirCatalogState.collectAsStateWithLifecycle()
  val downloadStates by viewModel.tafsirDownloadStates.collectAsStateWithLifecycle()
  val storageState by viewModel.storageState.collectAsStateWithLifecycle()

  LaunchedEffect(Unit) {
    viewModel.ensureTafsirCatalogLoaded(forceRefresh = false)
  }

  TafsirTranslationsManagerScreen(
    catalogState = catalogState,
    downloadStates = downloadStates,
    onRetryLoadCatalog = { viewModel.ensureTafsirCatalogLoaded(forceRefresh = true) },
    onStartOrResumeDownload = { edition -> viewModel.startOrResumeTafsirDownload(edition) },
    onPauseDownload = { editionId -> viewModel.pauseTafsirDownload(editionId) },
    onCancelDownload = { editionId -> viewModel.cancelTafsirDownload(editionId) },
    onUpdateDownloaded = { dl -> viewModel.updateDownloadedTafsir(dl) },
    onDeleteDownloaded = { editionId -> viewModel.deleteDownloadedTafsir(editionId) },
    onClose = onClose,
    onOpenDownloadsManager = onOpenDownloadsManager,
    storageState = storageState,
    onStartOrResumeDownloadToTarget = { edition, target ->
      viewModel.startOrResumeTafsirDownload(edition, targetOverride = target)
    },
    onSetTafsirStorageTarget = { target ->
      viewModel.setCategoryStorageTarget(com.example.data.storage.StorageCategory.TAFSIR, target)
    },
    onIsRiskySafUri = { uri -> viewModel.isRiskySafUri(uri) },
    onRegisterSafUri = { uri -> viewModel.registerSafTreeForTargetCallback(uri) },
    onRefreshStorageHealth = { viewModel.refreshStorageHealth() },
  )
}

@Composable
private fun ReaderSettingsHost(
  viewModel: QabasatViewModel,
  isDarkMode: Boolean,
  backgroundTheme: com.example.data.prefs.BackgroundTheme,
  effectiveTwoPageMode: Boolean,
  activeMushafEdition: MushafEdition,
  activeMushafIsPdf: Boolean,
  activePdfMushafLabel: String?,
  isExtendedQiraatMushaf: Boolean,
  extendedPdfPageSizeMode: ExtendedPdfPageSizeMode,
  onSelectExtendedPdfPageSizeMode: (ExtendedPdfPageSizeMode) -> Unit,
  onOpenReciterDownloads: (VerifiedReciter) -> Unit,
  onOpenReciterManager: () -> Unit,
  onOpenTafsirManager: () -> Unit,
  onOpenAdhanSettings: () -> Unit,
  onOpenAdhkarSettings: () -> Unit,
  onOpenMushafsManager: () -> Unit,
  onOpenDownloadsManager: () -> Unit,
  onOpenTajweedLegend: () -> Unit,
  onOpenCredits: () -> Unit,
  onDismiss: () -> Unit,
) {
  val updateState by viewModel.updateState.collectAsStateWithLifecycle()
  val activeId by viewModel.activeMushafIdState.collectAsStateWithLifecycle()
  val downloadedTextMushafIds by viewModel.downloadedMushafIdsState.collectAsStateWithLifecycle()
  val textDownloadStates by viewModel.mushafDownloadManager.states.collectAsStateWithLifecycle()
  val isBetaChannelUnlocked by viewModel.betaChannelUnlockedState.collectAsStateWithLifecycle()
  val isBetaChannelEnabled by viewModel.betaChannelEnabledState.collectAsStateWithLifecycle()
  val downloadableRecitersState by viewModel.downloadableRecitersState.collectAsStateWithLifecycle()
  val reciterSummaries by viewModel.audioReciterSummaries.collectAsStateWithLifecycle()
  val audioTransferStates by viewModel.audioTransferStates.collectAsStateWithLifecycle()
  val storageState by viewModel.storageState.collectAsStateWithLifecycle()
  val hotCacheMaxBytes by viewModel.hotCacheMaxBytesState.collectAsStateWithLifecycle()
  val hotCacheUsageBytes by viewModel.hotCacheUsageBytes.collectAsStateWithLifecycle()
  val unifiedSummary by viewModel.unifiedQueueSummary.collectAsStateWithLifecycle()

  LaunchedEffect(Unit) {
    viewModel.ensureAllDownloadableRecitersLoaded()
  }

  val activeLabel = if (activeMushafIsPdf) {
    activePdfMushafLabel?.takeIf { it.isNotBlank() } ?: "مصحف الروايات"
  } else {
    MushafRegistry.getById(activeId).title
  }

  val tajweedDownloadState = textDownloadStates["tajweed_v4"]
    ?: MushafDownloadState(mushafId = "tajweed_v4")

  SettingsSheet(
    isDarkMode = isDarkMode,
    backgroundTheme = backgroundTheme,
    effectiveTwoPageMode = effectiveTwoPageMode,
    activeMushafLabel = activeLabel,
    activeMushafIsPdf = activeMushafIsPdf,
    activeTextMushafId = activeId,
    activeMushafEdition = activeMushafEdition,
    downloadedTextMushafIds = downloadedTextMushafIds,
    tajweedDownloadState = tajweedDownloadState,
    onDownloadTajweed = {
      viewModel.startMushafDownload(MushafRegistry.getByEdition(MushafEdition.TAJWEED_V4))
    },
    onCancelTajweedDownload = { viewModel.cancelMushafDownload("tajweed_v4") },
    onDeleteTajweed = { viewModel.removeMushaf("tajweed_v4") },
    onSelectPrimaryMushaf = { edition ->
      viewModel.selectActiveMushaf(MushafRegistry.getByEdition(edition).id)
    },
    downloadableReciters = downloadableRecitersState.reciters,
    downloadableRecitersLoading = downloadableRecitersState.isLoading,
    downloadableRecitersError = downloadableRecitersState.errorMessage,
    reciterSummaries = reciterSummaries,
    audioTransferStates = audioTransferStates,
    onRetryLoadDownloadableReciters = { viewModel.ensureAllDownloadableRecitersLoaded(forceRefresh = true) },
    onOpenReciterDownloads = onOpenReciterDownloads,
    onOpenReciterManager = onOpenReciterManager,
    onOpenTafsirManager = onOpenTafsirManager,
    onOpenAdhanSettings = onOpenAdhanSettings,
    onOpenAdhkarSettings = onOpenAdhkarSettings,
    onOpenMushafsManager = onOpenMushafsManager,
    onOpenDownloadsManager = onOpenDownloadsManager,
    unifiedDownloadsActiveCount = unifiedSummary.activeCount + unifiedSummary.queuedCount,
    onToggleDarkMode = { viewModel.toggleDarkMode() },
    onSelectBackgroundTheme = { theme -> viewModel.setBackgroundTheme(theme) },
    onSelectPageViewMode = { mode -> viewModel.setPageViewMode(mode) },
    isExtendedQiraatMushaf = isExtendedQiraatMushaf,
    extendedPdfPageSizeMode = extendedPdfPageSizeMode,
    onSelectExtendedPdfPageSizeMode = onSelectExtendedPdfPageSizeMode,
    onOpenTajweedLegend = onOpenTajweedLegend,
    onOpenCredits = onOpenCredits,
    onDismiss = onDismiss,
    isCheckingUpdate = updateState is AppUpdateState.Checking,
    onCheckForUpdate = { viewModel.checkForUpdates() },
    isBetaChannelUnlocked = isBetaChannelUnlocked,
    isBetaChannelEnabled = isBetaChannelEnabled,
    onUnlockBetaChannel = { viewModel.unlockBetaChannel() },
    onToggleBetaChannel = { enabled -> viewModel.setBetaChannelEnabled(enabled) },
    storageState = storageState,
    onRefreshStorageHealth = { viewModel.refreshStorageHealth() },
    onSetGlobalStorageTarget = { target -> viewModel.setGlobalStorageTarget(target) },
    onSetCategoryStorageTarget = { cat, target -> viewModel.setCategoryStorageTarget(cat, target) },
    onSetAllowExternalForTextMushafs = { allow -> viewModel.setAllowExternalForTextMushafs(allow) },
    onIsRiskySafUri = { uri -> viewModel.isRiskySafUri(uri) },
    onRegisterSafTreeAndSelect = { uri, cat -> viewModel.registerSafTreeAndSelect(uri, cat) },
    onRegisterSafTreeForMigration = { uri -> viewModel.registerSafTreeForTargetCallback(uri) },
    onStartMigrateExistingContent = { dest -> viewModel.startMigrateExistingContent(dest) },
    onCancelStorageMigration = { viewModel.cancelStorageMigration() },
    onConfirmDeleteMigratedSources = { viewModel.confirmDeleteMigratedSources() },
    onKeepMigratedSources = { viewModel.keepMigratedSources() },
    onDismissStorageMigrationStatus = { viewModel.dismissStorageMigrationStatus() },
    hotCacheMaxBytes = hotCacheMaxBytes,
    hotCacheUsageBytes = hotCacheUsageBytes,
    onSetHotCacheMaxBytes = { bytes -> viewModel.setHotCacheMaxBytes(bytes) },
    onClearLocalHotCache = { viewModel.clearLocalHotCache() },
  )
}

@Composable
private fun ReaderReciterManagerHost(
  viewModel: QabasatViewModel,
  surahs: List<SurahMeta>,
  initialReciterKey: String?,
  onClose: () -> Unit,
  onOpenDownloadsManager: () -> Unit,
) {
  val uiState by viewModel.uiState.collectAsStateWithLifecycle()
  val downloadableRecitersState by viewModel.downloadableRecitersState.collectAsStateWithLifecycle()
  val downloadedKeys by viewModel.downloadedAudioKeys.collectAsStateWithLifecycle()
  val transferStates by viewModel.audioTransferStates.collectAsStateWithLifecycle()
  val reciterSummaries by viewModel.audioReciterSummaries.collectAsStateWithLifecycle()
  val batchSummary by viewModel.audioBatchSummary.collectAsStateWithLifecycle()
  val storageState by viewModel.storageState.collectAsStateWithLifecycle()

  LaunchedEffect(Unit) {
    viewModel.ensureAllDownloadableRecitersLoaded()
  }

  FullReciterManagerScreen(
    allReciters = downloadableRecitersState.reciters,
    pdfMushafs = uiState.pdfMushafs,
    surahs = surahs,
    downloadedKeys = downloadedKeys,
    transferStates = transferStates,
    reciterSummaries = reciterSummaries,
    batchSummary = batchSummary,
    recitersLoading = downloadableRecitersState.isLoading,
    recitersError = downloadableRecitersState.errorMessage,
    onRetryLoadReciters = { viewModel.ensureAllDownloadableRecitersLoaded(forceRefresh = true) },
    onDownloadSurah = { reciter, surahId ->
      viewModel.downloadSingleSurahForReciter(reciter, surahId)
    },
    onCancelSurah = { reciterKey, surahId ->
      viewModel.cancelSurahDownloadForReciter(reciterKey, surahId)
    },
    onDeleteSurah = { reciter, surahId ->
      viewModel.deleteSurahForReciter(reciter.key, surahId)
    },
    onDownloadAll = { reciter ->
      viewModel.downloadAllSurahsForReciter(reciter)
    },
    onCancelAllForReciter = { reciterKey ->
      viewModel.cancelAllDownloadsForReciter(reciterKey)
    },
    onDeleteAllForReciter = { reciter ->
      viewModel.deleteAllSurahsForReciter(reciter.key)
    },
    onDismissLowStorageMessage = {
      viewModel.clearAudioLowStorageMessage()
    },
    onClose = onClose,
    onOpenDownloadsManager = onOpenDownloadsManager,
    initialReciterKey = initialReciterKey,
    storageState = storageState,
    onDownloadSurahToTarget = { reciter, surahId, target ->
      viewModel.downloadSingleSurahForReciter(reciter, surahId, targetOverride = target)
    },
    onDownloadAllToTarget = { reciter, target ->
      viewModel.downloadAllSurahsForReciter(reciter, targetOverride = target)
    },
    onSetRecitersStorageTarget = { target ->
      viewModel.setCategoryStorageTarget(com.example.data.storage.StorageCategory.RECITERS, target)
    },
    onIsRiskySafUri = { uri -> viewModel.isRiskySafUri(uri) },
    onRegisterSafUri = { uri -> viewModel.registerSafTreeForTargetCallback(uri) },
    onRefreshStorageHealth = { viewModel.refreshStorageHealth() },
  )
}

@Composable
private fun ReaderMushafsManagerHost(
  viewModel: QabasatViewModel,
  activeMushafIsPdf: Boolean,
  activePdfMushafId: String?,
  pdfMushafs: List<com.example.data.pdf.PdfMushafEntry>,
  pdfManifestLoading: Boolean,
  pdfManifestError: String?,
  onClose: () -> Unit,
  onOpenDownloadsManager: () -> Unit,
  onMushafActivated: () -> Unit,
) {
  val downloadedTextIds by viewModel.downloadedMushafIdsState.collectAsStateWithLifecycle()
  val activeTextId by viewModel.activeMushafIdState.collectAsStateWithLifecycle()
  val textDownloadStates by viewModel.mushafDownloadManager.states.collectAsStateWithLifecycle()
  val pdfTransferStates by viewModel.pdfTransferStates.collectAsStateWithLifecycle()
  val offlinePdfIds by viewModel.offlinePdfIds.collectAsStateWithLifecycle()
  val localOrCachedPdfIds by viewModel.localOrCachedPdfIds.collectAsStateWithLifecycle()
  val storageState by viewModel.storageState.collectAsStateWithLifecycle()

  MushafsManagerScreen(
    downloadedTextMushafIds = downloadedTextIds,
    activeTextMushafId = activeTextId,
    activeMushafIsPdf = activeMushafIsPdf,
    activePdfMushafId = activePdfMushafId,
    textDownloadStates = textDownloadStates,
    pdfMushafs = pdfMushafs,
    pdfManifestLoading = pdfManifestLoading,
    pdfManifestError = pdfManifestError,
    pdfTransferStates = pdfTransferStates,
    offlinePdfIds = offlinePdfIds,
    localOrCachedPdfIds = localOrCachedPdfIds,
    onLoadThumbnail = { entry -> viewModel.loadPdfThumbnail(entry) },
    onRefreshManifest = { viewModel.loadPdfManifest(forceRefresh = true) },
    onSelectTextMushaf = { id ->
      viewModel.selectActiveMushaf(id)
      onMushafActivated()
    },
    onStartTextDownload = { item -> viewModel.startMushafDownload(item) },
    onCancelTextDownload = { id -> viewModel.cancelMushafDownload(id) },
    onRemoveTextMushaf = { id -> viewModel.removeMushaf(id) },
    onSelectPdfMushaf = { entry ->
      viewModel.selectPdfMushaf(entry)
      onMushafActivated()
    },
    onDownloadPdfMushaf = { entry -> viewModel.downloadPdfMushafOffline(entry) },
    onCancelPdfTransfer = { id -> viewModel.cancelPdfTransfer(id) },
    onDeletePdfMushaf = { entry -> viewModel.deletePdfMushafOffline(entry) },
    onForceUpdatePdfMushaf = { entry -> viewModel.forceUpdatePdfMushaf(entry) },
    onClose = onClose,
    onOpenDownloadsManager = onOpenDownloadsManager,
    storageState = storageState,
    onDownloadPdfMushafToTarget = { entry, target ->
      viewModel.downloadPdfMushafOffline(entry, targetOverride = target)
    },
    onForceUpdatePdfMushafToTarget = { entry, target ->
      viewModel.forceUpdatePdfMushaf(entry, targetOverride = target)
    },
    onSetPdfCategoryStorageTarget = { target ->
      viewModel.setCategoryStorageTarget(com.example.data.storage.StorageCategory.PDF_MUSHAFS, target)
    },
    onIsRiskySafUri = { uri -> viewModel.isRiskySafUri(uri) },
    onRegisterSafUri = { uri -> viewModel.registerSafTreeForTargetCallback(uri) },
    onRefreshStorageHealth = { viewModel.refreshStorageHealth() },
  )
}

@Composable
private fun AppUpdateDialogHost(
  viewModel: QabasatViewModel,
) {
  val updateState by viewModel.updateState.collectAsStateWithLifecycle()
  val lifecycleOwner = LocalLifecycleOwner.current
  val context = LocalContext.current
  val activity = remember(context) { context.findActivity() }

  DisposableEffect(lifecycleOwner, viewModel) {
    val observer = LifecycleEventObserver { _, event ->
      if (event == Lifecycle.Event.ON_RESUME) {
        viewModel.resumePendingUpdateInstall()
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose {
      lifecycleOwner.lifecycle.removeObserver(observer)
    }
  }

  when (val state = updateState) {
    AppUpdateState.Idle, AppUpdateState.Checking -> Unit

    is AppUpdateState.UpdateAvailable -> {
      AlertDialog(
        onDismissRequest = { viewModel.dismissUpdateDialog() },
        text = {
          Text(
            text = "يتوفر تحديث جديد للتطبيق",
            style = MaterialTheme.typography.bodyLarge,
          )
        },
        confirmButton = {
          TextButton(
            onClick = { viewModel.downloadUpdate(state) },
            modifier = Modifier.testTag("update_download_button"),
          ) {
            Text("تحديث")
          }
        },
        dismissButton = {
          TextButton(
            onClick = { viewModel.dismissUpdateDialog() },
            modifier = Modifier.testTag("update_later_button"),
          ) {
            Text("لاحقًا")
          }
        },
      )
    }

    AppUpdateState.UpToDate -> {
      AlertDialog(
        onDismissRequest = { viewModel.dismissUpdateDialog() },
        title = { Text("تحديث التطبيق") },
        text = { Text("أنت على آخر نسخة") },
        confirmButton = {
          TextButton(onClick = { viewModel.dismissUpdateDialog() }) {
            Text("حسناً")
          }
        },
      )
    }

    is AppUpdateState.Downloading -> {
      AlertDialog(
        onDismissRequest = {},
        title = {
          Text(
            text = when {
              state.isPaused -> "تم إيقاف تحميل التحديث مؤقتاً"
              state.waitingForNetwork -> "تحديث التطبيق — في انتظار الاتصال"
              else -> "جاري تحميل التحديث"
            },
          )
        },
        text = {
          Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            val pct = state.progressPercent
            if (pct != null && !state.waitingForNetwork) {
              LinearProgressIndicator(
                progress = { pct / 100f },
                modifier = Modifier
                  .fillMaxWidth()
                  .testTag("update_download_progress_bar"),
              )
              Text(
                text = if (state.isPaused) {
                  "تم إيقاف التحميل مؤقتاً ($pct%)"
                } else {
                  "جاري التنزيل ($pct%)"
                },
              )
            } else {
              LinearProgressIndicator(
                modifier = Modifier
                  .fillMaxWidth()
                  .testTag("update_download_progress_bar"),
              )
              Text(
                text = when {
                  state.waitingForNetwork -> "في انتظار الاتصال بالإنترنت للاستئناف تلقائياً..."
                  else -> "جاري التنزيل..."
                },
              )
            }
            Text(
              text = "يستمر التحميل في الخلفية عبر الإشعار المستمر، ما لم يُختر «إيقاف إجباري» من إعدادات النظام.",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        },
        dismissButton = {
          if (state.isPaused) {
            TextButton(onClick = { viewModel.resumeUpdateDownload() }) {
              Text("استئناف")
            }
          } else {
            TextButton(onClick = { viewModel.pauseUpdateDownload() }) {
              Text("إيقاف مؤقت")
            }
          }
        },
        confirmButton = {
          TextButton(onClick = { viewModel.cancelUpdateDownload() }) {
            Text("إلغاء")
          }
        },
      )
    }

    AppUpdateState.PreparingInstall -> {
      AlertDialog(
        onDismissRequest = {},
        title = { Text("تحديث التطبيق") },
        text = {
          Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            LinearProgressIndicator(
              modifier = Modifier
                .fillMaxWidth()
                .testTag("update_preparing_progress_bar"),
            )
            Text(text = "جارٍ فتح التثبيت...")
          }
        },
        confirmButton = {
          TextButton(onClick = { viewModel.cancelUpdateDownload() }) {
            Text("إلغاء")
          }
        },
      )
    }

    is AppUpdateState.OpeningInstaller -> {
      LaunchedEffect(state) {
        viewModel.launchApkInstaller(activity, state.apkFile)
      }
      AlertDialog(
        onDismissRequest = {},
        title = { Text("تحديث التطبيق") },
        text = {
          Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            LinearProgressIndicator(
              modifier = Modifier
                .fillMaxWidth()
                .testTag("update_opening_progress_bar"),
            )
            Text(text = "جارٍ فتح التثبيت...")
          }
        },
        confirmButton = {},
      )
    }

    is AppUpdateState.NeedsInstallPermission -> {
      if (state.autoLaunchPending) {
        LaunchedEffect(state) {
          viewModel.openUnknownSourcesSettings(activity, markLaunchedFromAuto = true)
        }
      }
      AlertDialog(
        onDismissRequest = { viewModel.dismissUpdateDialog() },
        title = { Text("إذن التثبيت") },
        text = { Text("يرجى السماح بالتثبيت من مصدر غير معروف لإكمال التحديث.") },
        confirmButton = {
          TextButton(onClick = { viewModel.openUnknownSourcesSettings(activity) }) {
            Text("فتح الإعدادات")
          }
        },
        dismissButton = {
          TextButton(onClick = { viewModel.dismissUpdateDialog() }) {
            Text("إلغاء")
          }
        },
      )
    }

    is AppUpdateState.Error -> {
      AlertDialog(
        onDismissRequest = { viewModel.dismissUpdateDialog() },
        title = { Text("تحديث التطبيق") },
        text = { Text(state.message) },
        confirmButton = {
          TextButton(onClick = { viewModel.dismissUpdateDialog() }) {
            Text("حسناً")
          }
        },
      )
    }
  }
}

@Composable
private fun ReaderBottomAudioButtonsHost(
  audioStateFlow: StateFlow<AudioPlaybackUiState>,
  onOpenReciters: () -> Unit,
  onOpenPlayback: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val playIndicator by remember(audioStateFlow) {
    audioStateFlow.map { it.isPlaying to it.isBuffering }.distinctUntilChanged()
  }.collectAsStateWithLifecycle(initialValue = audioStateFlow.value.isPlaying to audioStateFlow.value.isBuffering)

  ReaderBottomAudioButtons(
    isPlaying = playIndicator.first,
    isBuffering = playIndicator.second,
    onOpenReciters = onOpenReciters,
    onOpenPlayback = onOpenPlayback,
    modifier = modifier,
  )
}

@Composable
private fun CompactDockedAudioPlayerHost(
  audioStateFlow: StateFlow<AudioPlaybackUiState>,
  isReciterPopupOpen: Boolean,
  isListeningOtherRiwaya: Boolean,
  activeOtherRiwayaName: String?,
  mushafHasOwnReciters: Boolean,
  onReturnToMushafReciter: () -> Unit,
  onToggleReciterPopup: () -> Unit,
  onExpandFullSheet: () -> Unit,
  onTogglePlayPause: () -> Unit,
  onSeekTo: (Long) -> Unit,
  onSeekDelta: (Long) -> Unit,
  onNextSurah: () -> Unit,
  onPrevSurah: () -> Unit,
  onCycleSpeed: (Float) -> Unit,
  modifier: Modifier = Modifier,
) {
  val audioState by audioStateFlow.collectAsStateWithLifecycle()
  CompactDockedAudioPlayer(
    audioState = audioState,
    isReciterPopupOpen = isReciterPopupOpen,
    onToggleReciterPopup = onToggleReciterPopup,
    onExpandFullSheet = onExpandFullSheet,
    onTogglePlayPause = onTogglePlayPause,
    onSeekTo = onSeekTo,
    onSeekDelta = onSeekDelta,
    onNextSurah = onNextSurah,
    onPrevSurah = onPrevSurah,
    onCycleSpeed = { onCycleSpeed(audioState.playbackSpeed) },
    modifier = modifier,
    isListeningOtherRiwaya = isListeningOtherRiwaya,
    activeOtherRiwayaName = activeOtherRiwayaName,
    mushafHasOwnReciters = mushafHasOwnReciters,
    onReturnToMushafReciter = onReturnToMushafReciter,
  )
}

@Composable
private fun CompactRecitersPopupHost(
  audioStateFlow: StateFlow<AudioPlaybackUiState>,
  primaryReciters: List<VerifiedReciter>,
  additionalReciters: List<VerifiedReciter>,
  isLoading: Boolean,
  errorMessage: String?,
  isPdfMode: Boolean,
  isListeningOtherRiwaya: Boolean,
  activeOtherRiwayaName: String?,
  mushafHasOwnReciters: Boolean,
  onOpenOtherRiwaya: () -> Unit,
  onReturnToMushafReciter: () -> Unit,
  onRetryLoad: () -> Unit,
  onSelectReciter: (VerifiedReciter) -> Unit,
  onSelectReciterStyle: (VerifiedReciter, ReciterMoshafStyle) -> Unit,
  onDismiss: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val activeReciter by remember(audioStateFlow) {
    audioStateFlow.map { it.currentReciter }.distinctUntilChanged()
  }.collectAsStateWithLifecycle(initialValue = audioStateFlow.value.currentReciter)

  CompactRecitersPopup(
    primaryReciters = primaryReciters,
    additionalReciters = additionalReciters,
    activeReciter = activeReciter,
    isLoading = isLoading,
    errorMessage = errorMessage,
    isPdfMode = isPdfMode,
    onRetryLoad = onRetryLoad,
    onSelectReciter = onSelectReciter,
    onDismiss = onDismiss,
    modifier = modifier,
    onSelectReciterStyle = onSelectReciterStyle,
    isListeningOtherRiwaya = isListeningOtherRiwaya,
    activeOtherRiwayaName = activeOtherRiwayaName,
    mushafHasOwnReciters = mushafHasOwnReciters,
    onOpenOtherRiwaya = onOpenOtherRiwaya,
    onReturnToMushafReciter = onReturnToMushafReciter,
  )
}

@Composable
private fun ReaderPlaybackSheetHost(
  audioStateFlow: StateFlow<AudioPlaybackUiState>,
  surahs: List<SurahMeta>,
  isPdfMode: Boolean,
  recitersEmptyForRiwaya: Boolean,
  isListeningOtherRiwaya: Boolean,
  activeOtherRiwayaName: String?,
  mushafHasOwnReciters: Boolean,
  onOpenOtherRiwaya: () -> Unit,
  onReturnToMushafReciter: () -> Unit,
  onTogglePlayPause: () -> Unit,
  onSeekTo: (Long) -> Unit,
  onSeekDelta: (Long) -> Unit,
  onNextSurah: () -> Unit,
  onPrevSurah: () -> Unit,
  onCycleSpeed: (Float) -> Unit,
  onPlayFromAyah: (Int, Int) -> Unit,
  onPlayRange: (RecitationRange) -> Unit,
  onClearRange: () -> Unit,
  onDismiss: () -> Unit,
  onPlaybackStarted: () -> Unit,
) {
  val audioState by audioStateFlow.collectAsStateWithLifecycle()
  PlaybackControlSheet(
    audioState = audioState,
    surahs = surahs,
    onTogglePlayPause = onTogglePlayPause,
    onSeekTo = onSeekTo,
    onSeekDelta = onSeekDelta,
    onNextSurah = onNextSurah,
    onPrevSurah = onPrevSurah,
    onCycleSpeed = { onCycleSpeed(audioState.playbackSpeed) },
    onPlayFromAyah = onPlayFromAyah,
    onPlayRange = onPlayRange,
    onClearRange = onClearRange,
    onDismiss = onDismiss,
    onPlaybackStarted = onPlaybackStarted,
    isPdfMode = isPdfMode,
    recitersEmptyForRiwaya = recitersEmptyForRiwaya,
    isListeningOtherRiwaya = isListeningOtherRiwaya,
    activeOtherRiwayaName = activeOtherRiwayaName,
    mushafHasOwnReciters = mushafHasOwnReciters,
    onOpenOtherRiwaya = onOpenOtherRiwaya,
    onReturnToMushafReciter = onReturnToMushafReciter,
  )
}

@Composable
private fun ReaderReciterPickerHost(
  audioStateFlow: StateFlow<AudioPlaybackUiState>,
  primaryReciters: List<VerifiedReciter>,
  additionalReciters: List<VerifiedReciter>,
  surahs: List<SurahMeta>,
  isLoading: Boolean,
  errorMessage: String?,
  mode: AudioPickerSheetMode,
  isPdfMode: Boolean,
  reciterSummaries: Map<String, ReciterStorageSummary>,
  isListeningOtherRiwaya: Boolean,
  activeOtherRiwayaName: String?,
  mushafHasOwnReciters: Boolean,
  onOpenOtherRiwaya: () -> Unit,
  onReturnToMushafReciter: () -> Unit,
  onRetryLoad: () -> Unit,
  onSelectReciter: (VerifiedReciter) -> Unit,
  onSelectReciterStyle: (VerifiedReciter, ReciterMoshafStyle) -> Unit,
  onPlayFromAyah: (Int, Int) -> Unit,
  onPlayRange: (RecitationRange) -> Unit,
  onClearRange: () -> Unit,
  onOpenReciterDownloads: ((VerifiedReciter) -> Unit)? = null,
  onDismiss: () -> Unit,
) {
  val audioState by audioStateFlow.collectAsStateWithLifecycle()
  ReciterPickerSheet(
    primaryReciters = primaryReciters,
    additionalReciters = additionalReciters,
    activeReciter = audioState.currentReciter,
    currentSurahId = audioState.currentSurahId,
    activeRange = audioState.activeRange,
    surahs = surahs,
    isLoading = isLoading,
    errorMessage = errorMessage,
    onSelectReciter = onSelectReciter,
    onPlayFromAyah = onPlayFromAyah,
    onPlayRange = onPlayRange,
    onClearRange = onClearRange,
    onDismiss = onDismiss,
    mode = mode,
    isPdfMode = isPdfMode,
    onRetryLoad = onRetryLoad,
    onSelectReciterStyle = onSelectReciterStyle,
    onOpenReciterDownloads = onOpenReciterDownloads,
    reciterSummaries = reciterSummaries,
    isListeningOtherRiwaya = isListeningOtherRiwaya,
    activeOtherRiwayaName = activeOtherRiwayaName,
    mushafHasOwnReciters = mushafHasOwnReciters,
    onOpenOtherRiwaya = onOpenOtherRiwaya,
    onReturnToMushafReciter = onReturnToMushafReciter,
  )
}

@Composable
private fun QabasatTopBar(
  isDarkTheme: Boolean,
  effectiveTwoPageMode: Boolean,
  isCompactWidth: Boolean,
  showPageViewSwitcher: Boolean = true,
  onSelectPageViewMode: (PageViewMode) -> Unit,
  onOpenIndex: () -> Unit,
  onOpenMushafsManager: () -> Unit,
  onAddPageBookmarkNote: () -> Unit,
  onOpenSettings: () -> Unit,
  onOpenTajweedLegend: () -> Unit,
  onToggleTheme: () -> Unit,
  onOpenCredits: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val noopInteraction = remember { MutableInteractionSource() }
  Surface(
    color = MaterialTheme.colorScheme.background,
    tonalElevation = 0.dp,
    modifier = modifier
      .fillMaxWidth()
      .clickable(interactionSource = noopInteraction, indication = null, onClick = {})
      .windowInsetsPadding(WindowInsets.statusBars),
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 6.dp, vertical = 4.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
              .clip(RoundedCornerShape(12.dp))
              .clickable(onClick = onOpenIndex)
              .padding(horizontal = 4.dp, vertical = 4.dp)
              .testTag("app_title_index_button"),
          ) {
            Icon(
              imageVector = Icons.AutoMirrored.Filled.MenuBook,
              contentDescription = "فهرس السور والأجزاء والبحث عن الآيات",
              tint = MaterialTheme.colorScheme.primary,
              modifier = Modifier.size(21.dp),
            )
            Spacer(Modifier.width(4.dp))
            Text(
              text = "قبسات",
              style = MaterialTheme.typography.headlineSmall.copy(fontFamily = AmiriFontFamily),
              color = MaterialTheme.colorScheme.primary,
            )
          }

          Surface(
            shape = RoundedCornerShape(8.dp),
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier
              .minimumInteractiveComponentSize()
              .clip(RoundedCornerShape(8.dp))
              .clickable(onClick = onOpenMushafsManager)
              .testTag("top_bar_mushafs_button"),
          ) {
            Text(
              text = "مصاحف",
              style = MaterialTheme.typography.labelMedium,
              color = MaterialTheme.colorScheme.onPrimary,
              maxLines = 1,
              modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
            )
          }
        }

        if (!isCompactWidth && showPageViewSwitcher) {
          PageViewModeSwitcherPill(
            effectiveTwoPageMode = effectiveTwoPageMode,
            onSelectPageViewMode = onSelectPageViewMode,
          )
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
          IconButton(
            onClick = onAddPageBookmarkNote,
            modifier = Modifier
              .minimumInteractiveComponentSize()
              .size(34.dp)
              .testTag("top_bar_bookmark_note_button"),
          ) {
            Icon(
              imageVector = Icons.Filled.EditNote,
              contentDescription = "حفظ علامة وملاحظة للصفحة",
              tint = MaterialTheme.colorScheme.primary,
              modifier = Modifier.size(20.dp),
            )
          }
          IconButton(
            onClick = onOpenTajweedLegend,
            modifier = Modifier
              .minimumInteractiveComponentSize()
              .size(34.dp)
              .testTag("tajweed_legend_button"),
          ) {
            Icon(
              imageVector = Icons.Filled.ColorLens,
              contentDescription = "دليل الألوان",
              tint = MaterialTheme.colorScheme.secondary,
              modifier = Modifier.size(20.dp),
            )
          }
          IconButton(
            onClick = onToggleTheme,
            modifier = Modifier
              .minimumInteractiveComponentSize()
              .size(36.dp)
              .testTag("toggle_theme_button"),
          ) {
            Icon(
              imageVector = if (isDarkTheme) Icons.Filled.Brightness7 else Icons.Filled.Brightness4,
              contentDescription = "تبديل الوضع الليلي والنهاري",
              tint = MaterialTheme.colorScheme.primary,
              modifier = Modifier.size(20.dp),
            )
          }
          IconButton(
            onClick = onOpenSettings,
            modifier = Modifier
              .minimumInteractiveComponentSize()
              .size(36.dp)
              .testTag("open_settings_button"),
          ) {
            Icon(
              imageVector = Icons.Filled.Settings,
              contentDescription = "الإعدادات",
              tint = MaterialTheme.colorScheme.primary,
              modifier = Modifier.size(20.dp),
            )
          }
          IconButton(
            onClick = onOpenCredits,
            modifier = Modifier
              .minimumInteractiveComponentSize()
              .size(36.dp)
              .testTag("open_credits_button"),
          ) {
            Icon(
              imageVector = Icons.Filled.Info,
              contentDescription = "المصادر والتحقق",
              tint = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.size(20.dp),
            )
          }
        }
      }

      if (isCompactWidth && showPageViewSwitcher) {
        Spacer(Modifier.height(4.dp))
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 2.dp),
          horizontalArrangement = Arrangement.Center,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          PageViewModeSwitcherPill(
            effectiveTwoPageMode = effectiveTwoPageMode,
            onSelectPageViewMode = onSelectPageViewMode,
          )
        }
      }
    }
  }
}

@Composable
private fun PageViewModeSwitcherPill(
  effectiveTwoPageMode: Boolean,
  onSelectPageViewMode: (PageViewMode) -> Unit,
) {
  Surface(
    shape = RoundedCornerShape(18.dp),
    color = MaterialTheme.colorScheme.surfaceVariant,
    modifier = Modifier.padding(horizontal = 2.dp),
  ) {
    Row(
      modifier = Modifier.padding(3.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      EditionPill(
        label = "صفحة واحدة",
        selected = !effectiveTwoPageMode,
        onClick = { onSelectPageViewMode(PageViewMode.SINGLE) },
        testTag = "page_mode_single_button",
      )
      EditionPill(
        label = "صفحتان",
        selected = effectiveTwoPageMode,
        onClick = { onSelectPageViewMode(PageViewMode.TWO_PAGES) },
        testTag = "page_mode_two_button",
      )
    }
  }
}

@Composable
private fun EditionPill(
  label: String,
  selected: Boolean,
  onClick: () -> Unit,
  testTag: String,
) {
  Surface(
    shape = RoundedCornerShape(14.dp),
    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
    modifier = Modifier
      .clip(RoundedCornerShape(14.dp))
      .clickable(onClick = onClick)
      .testTag(testTag),
  ) {
    Text(
      text = label,
      style = MaterialTheme.typography.labelMedium,
      color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
      maxLines = 1,
      modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
    )
  }
}


