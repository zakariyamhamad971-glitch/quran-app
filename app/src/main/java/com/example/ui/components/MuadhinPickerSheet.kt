package com.example.ui.components

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.media.AudioManager
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.StickyNote2
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import com.example.data.prayer.AdhanRecordingItem
import com.example.data.prayer.AdhanSoundRepository
import com.example.data.prayer.CustomAdhanEntry
import com.example.data.downloads.AdhanAssetDownloadStore
import com.example.data.downloads.AdhanAssetDownloadWorker
import com.example.data.downloads.AdhanAssetKind
import com.example.data.downloads.UnifiedDownloadKind
import com.example.data.downloads.UnifiedDownloadPayloadCodec
import com.example.data.downloads.UnifiedDownloadQueueStore
import com.example.data.downloads.UnifiedDownloadStatus
import com.example.data.prayer.CustomAdhanScope
import com.example.data.prayer.KiwifuAdhanParser
import com.example.data.prayer.MuezzinGroup
import com.example.data.prayer.PrayerAlarmConfig
import com.example.data.prayer.PrayerFormatters
import com.example.data.prayer.PrayerType
import com.example.ui.theme.AmiriFontFamily
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(UnstableApi::class)
@kotlin.OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MuadhinPickerSheet(
  prayerType: PrayerType? = null,
  currentConfig: PrayerAlarmConfig = PrayerAlarmConfig(),
  selectedMuezzinIds: Set<String> = emptySet(),
  muezzinNotes: Map<String, String> = emptyMap(),
  recording404Counts: Map<String, Int> = emptyMap(),
  onSaveMuezzinNote: (recordingId: String, note: String) -> Unit = { _, _ -> },
  onRecord404Failure: (recordingId: String) -> Unit = {},
  onClear404Failure: (recordingId: String) -> Unit = {},
  onSelectForPrayer: (targetPrayer: PrayerType, group: MuezzinGroup, recording: AdhanRecordingItem) -> Unit,
  onSelectForAllPrayers: (group: MuezzinGroup, recording: AdhanRecordingItem) -> Unit,
  onDismiss: () -> Unit,
  onOpenDownloadsManager: (() -> Unit)? = null,
) {
  var searchQuery by remember { mutableStateOf("") }
  BackHandler(enabled = searchQuery.isNotEmpty()) {
    searchQuery = ""
  }
  BackHandler(enabled = searchQuery.isEmpty(), onBack = onDismiss)

  val context = LocalContext.current
  val appCtx = remember(context) { context.applicationContext }
  val scope = rememberCoroutineScope()
  val soundRepository = remember(appCtx) { AdhanSoundRepository(appCtx) }
  val assetStore = remember(appCtx) { AdhanAssetDownloadStore.getInstance(appCtx) }
  val unifiedStore = remember(appCtx) { UnifiedDownloadQueueStore.getInstance(appCtx) }
  val unifiedItems by unifiedStore.itemsState.collectAsStateWithLifecycle()
  val unifiedAudioById = remember(unifiedItems) {
    unifiedItems
      .filter { it.kind == UnifiedDownloadKind.ADHAN_AUDIO }
      .associateBy { it.id.removePrefix("${UnifiedDownloadKind.ADHAN_AUDIO.key}:") }
  }
  var isSelectionMode by rememberSaveable { mutableStateOf(false) }
  val selectedRecordingIds = remember { mutableStateMapOf<String, Boolean>() }
  val coordinator = rememberUnifiedBatchCoordinator {
    isSelectionMode = false
    selectedRecordingIds.clear()
  }

  var rawKiwifuGroups by remember { mutableStateOf<List<MuezzinGroup>>(emptyList()) }
  var customEntries by remember { mutableStateOf<List<CustomAdhanEntry>>(emptyList()) }
  var countries by remember { mutableStateOf<List<String>>(emptyList()) }
  var isLoadingCatalog by remember { mutableStateOf(true) }
  var statusMessage by remember { mutableStateOf<String?>(null) }

  var selectedCountry by remember { mutableStateOf<String?>(null) }
  var onlyDownloaded by remember { mutableStateOf(false) }

  // Target scope when opened generally (prayerType == null): null = All 5 prayers, else specific PrayerType
  var applyTargetPrayer by remember(prayerType) { mutableStateOf(prayerType) }

  // Expanded muezzin groups (single pane) and inspected group (wide two-pane)
  val expandedGroups = remember { mutableStateMapOf<String, Boolean>() }
  var inspectedGroupId by remember { mutableStateOf<String?>(null) }

  // Download tracking maps
  val downloadProgressMap = remember { mutableStateMapOf<String, Float>() }
  val downloadedMap = remember { mutableStateMapOf<String, Boolean>() }
  var selectingRecordingId by remember { mutableStateOf<String?>(null) }
  var pendingAutoSelect by remember { mutableStateOf<Triple<MuezzinGroup, AdhanRecordingItem, PrayerType?>?>(null) }

  // Personal note editor dialog state
  var noteEditingRecording by remember { mutableStateOf<AdhanRecordingItem?>(null) }
  var noteEditingText by remember { mutableStateOf("") }

  // Custom device adhan picker & edit dialogs ("أذاني")
  var pendingPickedAudioUri by remember { mutableStateOf<Uri?>(null) }
  var showAddCustomDialog by remember { mutableStateOf(false) }
  var addMuezzinName by remember { mutableStateOf("") }
  var addNoteText by remember { mutableStateOf("") }
  var addScope by remember {
    mutableStateOf(
      if (prayerType == PrayerType.FAJR) CustomAdhanScope.FAJR_ONLY else CustomAdhanScope.ALL_PRAYERS,
    )
  }
  var addDialogError by remember { mutableStateOf<String?>(null) }
  var isSavingCustomAdhan by remember { mutableStateOf(false) }

  var renamingCustomEntry by remember { mutableStateOf<CustomAdhanEntry?>(null) }
  var renameMuezzinText by remember { mutableStateOf("") }
  var renameNoteText by remember { mutableStateOf("") }
  var renameScope by remember { mutableStateOf(CustomAdhanScope.ALL_PRAYERS) }
  var renameDialogError by remember { mutableStateOf<String?>(null) }
  var deletingCustomEntry by remember { mutableStateOf<CustomAdhanEntry?>(null) }

  val pickCustomAudioLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.OpenDocument(),
  ) { pickedUri: Uri? ->
    if (pickedUri != null) {
      pendingPickedAudioUri = pickedUri
      addMuezzinName = soundRepository.persistReadPermissionAndResolveName(pickedUri)
        ?.substringBeforeLast('.')
        ?.replace('_', ' ')
        ?.trim()
        .orEmpty()
      addNoteText = ""
      addScope = if (applyTargetPrayer == PrayerType.FAJR) {
        CustomAdhanScope.FAJR_ONLY
      } else {
        CustomAdhanScope.ALL_PRAYERS
      }
      addDialogError = null
      showAddCustomDialog = true
    }
  }

  // Media3 ExoPlayer full-adhan preview state
  var activeRecording by remember { mutableStateOf<AdhanRecordingItem?>(null) }
  var activeGroupName by remember { mutableStateOf("") }
  var isBufferingPreview by remember { mutableStateOf(false) }
  var isPlayingPreview by remember { mutableStateOf(false) }
  var previewPositionMs by remember { mutableIntStateOf(0) }
  var previewDurationMs by remember { mutableIntStateOf(0) }
  var isUserSeeking by remember { mutableStateOf(false) }
  var seekSliderMs by remember { mutableFloatStateOf(0f) }

  val isPreviewActive = activeRecording != null && (isPlayingPreview || isBufferingPreview)
  DisposableEffect(context, isPreviewActive) {
    val hostActivity = findMuadhinHostActivity(context)
    if (isPreviewActive) {
      hostActivity?.volumeControlStream = AudioManager.STREAM_MUSIC
    }
    onDispose {
      hostActivity?.volumeControlStream = AudioManager.USE_DEFAULT_STREAM_TYPE
    }
  }

  // Track queued retry URIs if primary fails
  var pendingFallbackUrls by remember { mutableStateOf<List<String>>(emptyList()) }

  val httpDataSourceFactory = remember {
    DefaultHttpDataSource.Factory()
      .setUserAgent("Qabasat-Android")
      .setAllowCrossProtocolRedirects(true)
      .setConnectTimeoutMs(15_000)
      .setReadTimeoutMs(20_000)
  }

  val exoPlayer = remember(context) {
    ExoPlayer.Builder(context.applicationContext)
      .setMediaSourceFactory(DefaultMediaSourceFactory(httpDataSourceFactory))
      .setAudioAttributes(
        AudioAttributes.Builder()
          .setUsage(C.USAGE_MEDIA)
          .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
          .build(),
        true,
      )
      .build()
  }

  fun stopPreview() {
    runCatching {
      exoPlayer.stop()
      exoPlayer.clearMediaItems()
    }
    pendingFallbackUrls = emptyList()
    activeRecording = null
    activeGroupName = ""
    isBufferingPreview = false
    isPlayingPreview = false
    previewPositionMs = 0
    previewDurationMs = 0
    seekSliderMs = 0f
  }

  fun playMediaUri(uri: Uri) {
    runCatching {
      exoPlayer.setMediaItem(MediaItem.fromUri(uri))
      exoPlayer.prepare()
      exoPlayer.playWhenReady = true
    }.onFailure {
      statusMessage = "تعذر تشغيل المعاينة"
      stopPreview()
    }
  }

  DisposableEffect(exoPlayer) {
    val listener = object : Player.Listener {
      override fun onPlaybackStateChanged(playbackState: Int) {
        when (playbackState) {
          Player.STATE_BUFFERING -> {
            isBufferingPreview = true
          }
          Player.STATE_READY -> {
            isBufferingPreview = false
            previewDurationMs = exoPlayer.duration.coerceAtLeast(0L).toInt()
            isPlayingPreview = exoPlayer.isPlaying
            activeRecording?.id?.let { id ->
              if ((recording404Counts[id] ?: 0) > 0) {
                onClear404Failure(id)
              }
            }
          }
          Player.STATE_ENDED -> {
            isPlayingPreview = false
            isBufferingPreview = false
            exoPlayer.pause()
            exoPlayer.seekTo(0L)
            previewPositionMs = 0
            seekSliderMs = 0f
          }
          Player.STATE_IDLE -> {
            isBufferingPreview = false
            isPlayingPreview = false
          }
        }
      }

      override fun onIsPlayingChanged(isPlaying: Boolean) {
        isPlayingPreview = isPlaying
      }

      override fun onPlayerError(error: PlaybackException) {
        val nextUrls = pendingFallbackUrls
        if (nextUrls.isNotEmpty()) {
          val nextUrl = nextUrls.first()
          pendingFallbackUrls = nextUrls.drop(1)
          isBufferingPreview = true
          playMediaUri(Uri.parse(nextUrl))
          return
        }

        val failedRec = activeRecording
        var cause: Throwable? = error
        var httpCode = -1
        while (cause != null) {
          if (cause is HttpDataSource.InvalidResponseCodeException) {
            httpCode = cause.responseCode
            break
          }
          cause = cause.cause
        }
        if (httpCode == 404 && failedRec != null) {
          onRecord404Failure(failedRec.id)
          statusMessage = "التسجيل غير متاح (404): ${failedRec.fileName}"
        } else {
          statusMessage = if (failedRec != null) {
            "تعذر تحميل أو تشغيل التسجيل: ${failedRec.fileName}"
          } else {
            "تعذر تحميل أو تشغيل هذا التسجيل"
          }
        }
        stopPreview()
      }
    }
    exoPlayer.addListener(listener)
    onDispose {
      exoPlayer.removeListener(listener)
      runCatching { exoPlayer.release() }
    }
  }

  // Poll ExoPlayer position while preview is active
  LaunchedEffect(activeRecording?.id, isPlayingPreview) {
    while (isActive && activeRecording != null) {
      if (!isUserSeeking) {
        val dur = exoPlayer.duration.coerceAtLeast(0L).toInt()
        val pos = exoPlayer.currentPosition.coerceAtLeast(0L).toInt()
        previewDurationMs = dur
        previewPositionMs = pos
        seekSliderMs = pos.toFloat()
      }
      isPlayingPreview = exoPlayer.isPlaying
      delay(250L)
    }
  }

  fun togglePlayRecording(group: MuezzinGroup, recording: AdhanRecordingItem) {
    statusMessage = null
    if (activeRecording?.id == recording.id) {
      if (exoPlayer.isPlaying) {
        exoPlayer.pause()
        isPlayingPreview = false
      } else if (!isBufferingPreview) {
        exoPlayer.play()
        isPlayingPreview = true
      }
      return
    }

    stopPreview()
    activeRecording = recording
    activeGroupName = group.arabicName
    isBufferingPreview = true

    val localFile = soundRepository.getLocalMuezzinAudioFile(recording.id)
    val isCustom = recording.id.startsWith(AdhanSoundRepository.CUSTOM_ADHAN_ID_PREFIX)
    if (isCustom) {
      pendingFallbackUrls = emptyList()
      if (localFile.exists() && localFile.length() > 0L) {
        playMediaUri(Uri.fromFile(localFile))
      } else {
        playMediaUri(Uri.parse(recording.primaryUrl))
      }
    } else if (soundRepository.isMuezzinDownloaded(recording.id)) {
      pendingFallbackUrls = listOf(recording.primaryUrl, recording.fallbackUrl).distinct()
      playMediaUri(Uri.fromFile(localFile))
    } else {
      pendingFallbackUrls = listOf(recording.fallbackUrl).filter { it != recording.primaryUrl }
      playMediaUri(Uri.parse(recording.primaryUrl))
    }
  }

  fun seekPreviewTo(targetMs: Int) {
    if (activeRecording == null) return
    val clamped = targetMs.coerceIn(0, previewDurationMs.coerceAtLeast(0))
    exoPlayer.seekTo(clamped.toLong())
    previewPositionMs = clamped
    seekSliderMs = clamped.toFloat()
  }

  fun syncDownloadedStatusFor(allGroups: List<MuezzinGroup>) {
    scope.launch(Dispatchers.IO) {
      allGroups.forEach { grp ->
        grp.recordings.forEach { rec ->
          downloadedMap[rec.id] = soundRepository.isMuezzinDownloaded(rec.id)
        }
      }
    }
  }

  fun loadCatalog(forceRefresh: Boolean = false) {
    isLoadingCatalog = true
    statusMessage = null
    scope.launch {
      val loadedCustom = soundRepository.loadCustomAdhans()
      customEntries = loadedCustom
      val snapshot = soundRepository.loadMuezzinGroups(forceRefresh = forceRefresh)
      rawKiwifuGroups = snapshot.groups
      countries = snapshot.countries
      statusMessage = snapshot.loadError
      isLoadingCatalog = false
      val (cGroups, mGroups) = soundRepository.mergeCustomAdhansWithGroups(loadedCustom, snapshot.groups)
      syncDownloadedStatusFor(cGroups + mGroups)
    }
  }

  LaunchedEffect(Unit) {
    loadCatalog(forceRefresh = false)
  }

  LaunchedEffect(assetStore) {
    launch {
      assetStore.tasksState.collect { tasks ->
        val activeAudioTasks = tasks.values.filter { it.kind == AdhanAssetKind.ADHAN_AUDIO }
        val activeIds = activeAudioTasks.mapTo(HashSet()) { it.id }
        val staleKeys = downloadProgressMap.keys.filter { it !in activeIds }
        staleKeys.forEach { downloadProgressMap.remove(it) }
        for (task in activeAudioTasks) {
          if (task.errorMessage != null) {
            downloadProgressMap.remove(task.id)
            if (task.errorMessage.contains("404")) {
              onRecord404Failure(task.id)
            }
            statusMessage = "${task.errorMessage} (${task.displayName})"
            if (selectingRecordingId == task.id) {
              selectingRecordingId = null
              pendingAutoSelect = null
            }
          } else {
            val frac = if (task.totalBytes > 0L) {
              (task.downloadedBytes.toFloat() / task.totalBytes.toFloat()).coerceIn(0f, 1f)
            } else {
              -1f
            }
            downloadProgressMap[task.id] = frac
          }
        }
      }
    }
    launch {
      assetStore.completedEvents.collect { ev ->
        if (ev.task.kind == AdhanAssetKind.ADHAN_AUDIO) {
          downloadProgressMap.remove(ev.task.id)
          downloadedMap[ev.task.id] = true
          onClear404Failure(ev.task.id)
          ev.task.parseFajrRecording()?.let { fajrRec ->
            if (soundRepository.isMuezzinDownloaded(fajrRec.id)) {
              downloadedMap[fajrRec.id] = true
              onClear404Failure(fajrRec.id)
            }
          }
          val pending = pendingAutoSelect
          if (pending != null && pending.second.id == ev.task.id) {
            pendingAutoSelect = null
            selectingRecordingId = null
            val target = pending.third
            if (target == null) {
              onSelectForAllPrayers(pending.first, pending.second)
            } else {
              onSelectForPrayer(target, pending.first, pending.second)
            }
            onDismiss()
          }
        }
      }
    }
  }

  fun triggerDownload(recording: AdhanRecordingItem) {
    if (recording.id.startsWith(AdhanSoundRepository.CUSTOM_ADHAN_ID_PREFIX)) return
    if (downloadProgressMap.containsKey(recording.id)) return
    statusMessage = null
    downloadProgressMap[recording.id] = 0f
    assetStore.enqueueAudio(recording = recording)
    AdhanAssetDownloadWorker.enqueue(appCtx)
  }

  fun triggerDelete(recording: AdhanRecordingItem) {
    statusMessage = null
    if (recording.id.startsWith(AdhanSoundRepository.CUSTOM_ADHAN_ID_PREFIX)) {
      deletingCustomEntry = customEntries.firstOrNull { it.id == recording.id }
      return
    }
    if (activeRecording?.id == recording.id) {
      stopPreview()
    }
    assetStore.cancel(recording.id)?.let { removed ->
      AdhanAssetDownloadWorker.cleanupPartFiles(appCtx, removed)
    }
    soundRepository.deleteDownloadedMuezzin(recording.id)
    downloadedMap[recording.id] = false
  }

  fun handleSelectRecording(group: MuezzinGroup, recording: AdhanRecordingItem) {
    if (selectingRecordingId != null) return
    statusMessage = null
    selectingRecordingId = recording.id
    scope.launch {
      val target = applyTargetPrayer
      val isCustom = recording.id.startsWith(AdhanSoundRepository.CUSTOM_ADHAN_ID_PREFIX)
      if (isCustom) {
        if (!soundRepository.isMuezzinDownloaded(recording.id)) {
          selectingRecordingId = null
          statusMessage = "تعذر العثور على ملف الأذان المحلي (${recording.fileName})"
          return@launch
        }
        selectingRecordingId = null
        if (target == null && recording.isFajr) {
          onSelectForPrayer(PrayerType.FAJR, group, recording)
        } else if (target == null) {
          onSelectForAllPrayers(group, recording)
        } else {
          onSelectForPrayer(target, group, recording)
        }
        onDismiss()
        return@launch
      }

      if (!soundRepository.isMuezzinDownloaded(recording.id)) {
        val fajrRec = if (target == null) {
          KiwifuAdhanParser.selectRecordingForPrayer(group, recording, PrayerType.FAJR)
            .takeIf { it.id != recording.id && !soundRepository.isMuezzinDownloaded(it.id) }
        } else {
          null
        }
        downloadProgressMap[recording.id] = 0f
        pendingAutoSelect = Triple(group, recording, target)
        assetStore.enqueueAudio(
          recording = recording,
          fajrRecording = fajrRec,
          autoApply = true,
          targetPrayerName = target?.name,
        )
        AdhanAssetDownloadWorker.enqueue(appCtx)
        return@launch
      }

      if (target == null) {
        val fajrRec = KiwifuAdhanParser.selectRecordingForPrayer(group, recording, PrayerType.FAJR)
        if (fajrRec.id != recording.id && !soundRepository.isMuezzinDownloaded(fajrRec.id)) {
          assetStore.enqueueAudio(recording = fajrRec)
          AdhanAssetDownloadWorker.enqueue(appCtx)
        }
        selectingRecordingId = null
        onSelectForAllPrayers(group, recording)
        onDismiss()
      } else {
        selectingRecordingId = null
        onSelectForPrayer(target, group, recording)
        onDismiss()
      }
    }
  }

  val downloadedStateSnapshot = downloadedMap.toMap()

  val mergedCatalog = remember(customEntries, rawKiwifuGroups) {
    soundRepository.mergeCustomAdhansWithGroups(customEntries, rawKiwifuGroups)
  }
  val customGroups = mergedCatalog.first
  val groups = mergedCatalog.second

  // Filter recordings that had 2+ confirmed 404 failures unless already downloaded locally
  val sanitizedGroups = remember(groups, recording404Counts, downloadedStateSnapshot) {
    groups.mapNotNull { grp ->
      val visibleRecs = grp.recordings.filter { rec ->
        rec.id.startsWith(AdhanSoundRepository.CUSTOM_ADHAN_ID_PREFIX) ||
          downloadedStateSnapshot[rec.id] == true ||
          (recording404Counts[rec.id] ?: 0) < 2
      }
      if (visibleRecs.isEmpty()) {
        null
      } else if (visibleRecs.size == grp.recordings.size) {
        grp
      } else {
        grp.copy(
          hasFajr = visibleRecs.any { it.isFajr },
          hasNonFajr = visibleRecs.any { !it.isFajr },
          recordings = visibleRecs,
        )
      }
    }
  }

  val filteredCustomGroups = remember(customGroups, searchQuery, selectedCountry) {
    if (selectedCountry != null && selectedCountry != "أذاني") {
      emptyList()
    } else {
      KiwifuAdhanParser.searchAndRankGroups(customGroups, searchQuery)
    }
  }

  val filteredGroups = remember(
    sanitizedGroups,
    searchQuery,
    selectedCountry,
    onlyDownloaded,
    downloadedStateSnapshot,
  ) {
    val preFiltered = sanitizedGroups.filter { grp ->
      val matchesCountry = selectedCountry == null || grp.countryAr == selectedCountry
      val matchesDl = !onlyDownloaded || grp.recordings.any { downloadedStateSnapshot[it.id] == true }
      matchesCountry && matchesDl
    }
    KiwifuAdhanParser.searchAndRankGroups(preFiltered, searchQuery)
  }

  val allInspectableGroups = remember(customGroups, sanitizedGroups) {
    customGroups + sanitizedGroups
  }

  val activeConfigIds = remember(currentConfig, selectedMuezzinIds) {
    buildSet {
      currentConfig.muezzinId?.let { add(it) }
      currentConfig.muezzinGroupId?.let { add(it) }
      addAll(selectedMuezzinIds)
    }
  }

  val selectableRecordingPairs = remember(
    filteredGroups,
    downloadedStateSnapshot,
    downloadProgressMap.toMap(),
    unifiedAudioById,
  ) {
    val seen = LinkedHashSet<String>()
    buildList {
      for (grp in filteredGroups) {
        for (rec in grp.recordings) {
          if (rec.id.startsWith(AdhanSoundRepository.CUSTOM_ADHAN_ID_PREFIX)) continue
          if (!seen.add(rec.id)) continue
          val isDl = downloadedStateSnapshot[rec.id] == true
          val isLegacyBusy = downloadProgressMap[rec.id] != null
          val uStatus = unifiedAudioById[rec.id]?.status
          if (!isDl && !isLegacyBusy && (uStatus == null || uStatus == UnifiedDownloadStatus.FAILED)) {
            add(grp to rec)
          }
        }
      }
    }
  }
  val selectableRecordingIdSet = remember(selectableRecordingPairs) {
    selectableRecordingPairs.map { it.second.id }.toSet()
  }
  val selectedRecordingPairs = remember(selectableRecordingPairs, selectedRecordingIds.toMap()) {
    selectableRecordingPairs.filter { selectedRecordingIds[it.second.id] == true }
  }

  val blockerInteraction = remember { MutableInteractionSource() }

  CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
    Scaffold(
      modifier = Modifier
        .fillMaxSize()
        .clickable(
          interactionSource = blockerInteraction,
          indication = null,
          onClick = {},
        )
        .testTag("muadhins_fullscreen_scaffold"),
      containerColor = MaterialTheme.colorScheme.surface,
      contentWindowInsets = WindowInsets(0, 0, 0, 0),
      topBar = {
        TopAppBar(
          modifier = Modifier.windowInsetsPadding(WindowInsets.statusBars),
          colors = TopAppBarDefaults.topAppBarColors(
            containerColor = MaterialTheme.colorScheme.surface,
            titleContentColor = MaterialTheme.colorScheme.primary,
          ),
          navigationIcon = {
            IconButton(
              onClick = {
                if (searchQuery.isNotEmpty()) {
                  searchQuery = ""
                } else {
                  onDismiss()
                }
              },
              modifier = Modifier
                .minimumInteractiveComponentSize()
                .testTag("muadhins_back_button"),
            ) {
              Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = if (searchQuery.isNotEmpty()) "مسح البحث" else "رجوع",
                tint = MaterialTheme.colorScheme.primary,
              )
            }
          },
          title = {
            val countText = if (sanitizedGroups.isNotEmpty()) {
              " (${PrayerFormatters.toArabicIndicDigits(sanitizedGroups.size)})"
            } else {
              ""
            }
            Column {
              Text(
                text = "المؤذنون$countText",
                style = MaterialTheme.typography.titleLarge.copy(
                  fontFamily = AmiriFontFamily,
                  fontWeight = FontWeight.Bold,
                  fontSize = 22.sp,
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
              Text(
                text = if (applyTargetPrayer != null) {
                  "مؤذن صلاة ${applyTargetPrayer?.arabicName} • اضغط مطولاً على التسجيل لإضافة ملاحظة"
                } else {
                  "استمع للأذان كاملاً وحمّله للعمل بدون إنترنت"
                },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
          },
          actions = {
            if (selectableRecordingPairs.isNotEmpty() || isSelectionMode) {
              TextButton(
                onClick = {
                  if (isSelectionMode) {
                    isSelectionMode = false
                    selectedRecordingIds.clear()
                  } else {
                    isSelectionMode = true
                  }
                },
                modifier = Modifier
                  .minimumInteractiveComponentSize()
                  .testTag("muadhins_multi_select_toggle"),
              ) {
                Icon(
                  imageVector = if (isSelectionMode) Icons.Filled.Close else Icons.Filled.SelectAll,
                  contentDescription = null,
                  modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.width(4.dp))
                Text(if (isSelectionMode) "إلغاء" else "تحديد متعدد")
              }
            }
            if (onOpenDownloadsManager != null) {
              TextButton(
                onClick = {
                  onDismiss()
                  onOpenDownloadsManager()
                },
                modifier = Modifier
                  .minimumInteractiveComponentSize()
                  .testTag("muadhins_open_downloads_button"),
              ) {
                Icon(Icons.Filled.CloudDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text("التحميلات")
              }
            }
            IconButton(
              onClick = { loadCatalog(forceRefresh = true) },
              modifier = Modifier
                .minimumInteractiveComponentSize()
                .testTag("muadhins_refresh_button"),
            ) {
              Icon(
                imageVector = Icons.Filled.Refresh,
                contentDescription = "تحديث قائمة المؤذنين",
                tint = MaterialTheme.colorScheme.primary,
              )
            }
          },
        )
      },
    ) { innerPadding ->
      BoxWithConstraints(
        modifier = Modifier
          .fillMaxSize()
          .padding(innerPadding)
          .windowInsetsPadding(WindowInsets.navigationBars)
          .imePadding(),
      ) {
        val isTwoPane = maxWidth >= 700.dp

        Column(
          modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        ) {
          DownloadEnqueuedBanner(
            message = coordinator.enqueuedBannerMessage,
            onOpenDownloadsManager = onOpenDownloadsManager?.let { openFn ->
              {
                onDismiss()
                openFn()
              }
            },
            onDismiss = { coordinator.enqueuedBannerMessage = null },
          )
          if (!statusMessage.isNullOrBlank()) {
            Surface(
              shape = RoundedCornerShape(12.dp),
              color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.78f),
              modifier = Modifier.fillMaxWidth(),
            ) {
              Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                Icon(
                  Icons.Filled.ErrorOutline,
                  contentDescription = null,
                  tint = MaterialTheme.colorScheme.error,
                  modifier = Modifier.size(18.dp),
                )
                Text(
                  text = statusMessage.orEmpty(),
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onErrorContainer,
                  modifier = Modifier.weight(1f),
                )
                IconButton(
                  onClick = { statusMessage = null },
                  modifier = Modifier.size(32.dp),
                ) {
                  Icon(
                    Icons.Filled.Close,
                    contentDescription = "إخفاء التنبيه",
                    tint = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.size(16.dp),
                  )
                }
              }
            }
            Spacer(Modifier.height(8.dp))
          }

          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(bottom = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.Top,
          ) {
            Icon(
              imageVector = Icons.Filled.Info,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.size(16.dp).padding(top = 2.dp),
            )
            Text(
              text = "تستمر تنزيلات أصوات المؤذنين في الخلفية وبعد إغلاق التطبيق. ملاحظة: اختيار «إيقاف إجباري» من إعدادات النظام يوقف التحميل في الخلفية مؤقتاً حتى تفتح التطبيق.",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }

          Box(
            modifier = Modifier
              .weight(1f)
              .fillMaxWidth(),
          ) {
            if (isTwoPane) {
            val combinedVisibleGroups = remember(filteredCustomGroups, filteredGroups) {
              filteredCustomGroups + filteredGroups
            }
            val inspectedGroup = remember(combinedVisibleGroups, inspectedGroupId, activeConfigIds) {
              combinedVisibleGroups.firstOrNull { it.id == inspectedGroupId }
                ?: combinedVisibleGroups.firstOrNull { grp ->
                  activeConfigIds.contains(grp.id) || grp.recordings.any { activeConfigIds.contains(it.id) }
                }
                ?: combinedVisibleGroups.firstOrNull()
            }

            Row(
              modifier = Modifier
                .fillMaxSize(),
              horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
              // Master pane (Search + Filters + "أذاني" + Muezzin list)
              Column(
                modifier = Modifier
                  .weight(0.46f)
                  .fillMaxHeight(),
              ) {
                MuezzinFilterHeader(
                  searchQuery = searchQuery,
                  onSearchQueryChange = { searchQuery = it },
                  applyTargetPrayer = applyTargetPrayer,
                  onSelectTargetPrayer = { applyTargetPrayer = it },
                  totalGroupsCount = sanitizedGroups.size,
                  downloadedCount = downloadedStateSnapshot.values.count { it },
                  countries = countries,
                  selectedCountry = selectedCountry,
                  onlyDownloaded = onlyDownloaded,
                  onSelectAllFilter = {
                    selectedCountry = null
                    onlyDownloaded = false
                  },
                  onToggleDownloadedFilter = { onlyDownloaded = !onlyDownloaded },
                  onSelectCountry = { c ->
                    selectedCountry = if (selectedCountry == c) null else c
                  },
                )
                Spacer(Modifier.height(8.dp))

                MuezzinListEmptyOrContent(
                  isLoadingCatalog = isLoadingCatalog && filteredCustomGroups.isEmpty(),
                  hasAnyGroups = sanitizedGroups.isNotEmpty() || customGroups.isNotEmpty(),
                  onlyDownloaded = onlyDownloaded,
                  filteredGroups = combinedVisibleGroups,
                  onRetry = { loadCatalog(forceRefresh = true) },
                  modifier = Modifier.weight(1f),
                ) {
                  LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(bottom = 16.dp),
                  ) {
                    item(key = "custom_adhans_header") {
                      MyCustomAdhansSectionHeader(
                        count = customEntries.size,
                        onAddCustomAdhan = { pickCustomAudioLauncher.launch(arrayOf("audio/*")) },
                      )
                    }
                    items(filteredCustomGroups, key = { it.id }) { group ->
                      val isGroupSelected = activeConfigIds.contains(group.id) ||
                        group.recordings.any { activeConfigIds.contains(it.id) }
                      val isInspected = inspectedGroup?.id == group.id
                      MuezzinGroupSummaryRow(
                        group = group,
                        isSelected = isGroupSelected,
                        isInspected = isInspected,
                        onClick = { inspectedGroupId = group.id },
                      )
                    }
                    if (filteredGroups.isNotEmpty()) {
                      items(filteredGroups, key = { it.id }) { group ->
                        val isGroupSelected = activeConfigIds.contains(group.id) ||
                          group.recordings.any { activeConfigIds.contains(it.id) }
                        val isInspected = inspectedGroup?.id == group.id
                        MuezzinGroupSummaryRow(
                          group = group,
                          isSelected = isGroupSelected,
                          isInspected = isInspected,
                          onClick = { inspectedGroupId = group.id },
                        )
                      }
                    }
                  }
                }
              }

              VerticalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))

              // Detail pane (Preview bar + Selected muezzin recordings)
              Column(
                modifier = Modifier
                  .weight(0.54f)
                  .fillMaxHeight(),
              ) {
                AnimatedVisibility(visible = activeRecording != null) {
                  val currentRec = activeRecording
                  if (currentRec != null) {
                    PreviewPlayerBar(
                      recording = currentRec,
                      groupName = activeGroupName,
                      isBuffering = isBufferingPreview,
                      isPlaying = isPlayingPreview,
                      positionMs = previewPositionMs,
                      durationMs = previewDurationMs,
                      isUserSeeking = isUserSeeking,
                      seekSliderMs = seekSliderMs,
                      onStartSeek = { valFloat ->
                        isUserSeeking = true
                        seekSliderMs = valFloat
                      },
                      onFinishSeek = {
                        isUserSeeking = false
                        seekPreviewTo(seekSliderMs.toInt())
                      },
                      onSeekDelta = { delta -> seekPreviewTo(previewPositionMs + delta) },
                      onTogglePlayPause = {
                        allInspectableGroups.firstOrNull { g -> g.recordings.any { it.id == currentRec.id } }?.let { grp ->
                          togglePlayRecording(grp, currentRec)
                        }
                      },
                      onStop = { stopPreview() },
                    )
                    Spacer(Modifier.height(10.dp))
                  }
                }

                if (inspectedGroup == null) {
                  Box(
                    modifier = Modifier
                      .fillMaxWidth()
                      .weight(1f),
                    contentAlignment = Alignment.Center,
                  ) {
                    Text(
                      text = "اختر مؤذناً من القائمة لعرض تسجيلاته",
                      style = MaterialTheme.typography.bodyMedium,
                      color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                  }
                } else {
                  val isGroupSelected = activeConfigIds.contains(inspectedGroup.id) ||
                    inspectedGroup.recordings.any { activeConfigIds.contains(it.id) }
                  Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.34f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)),
                    modifier = Modifier.fillMaxWidth(),
                  ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                      Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                      ) {
                        Text(
                          text = inspectedGroup.arabicName,
                          style = MaterialTheme.typography.titleLarge.copy(
                            fontFamily = AmiriFontFamily,
                            fontWeight = FontWeight.Bold,
                          ),
                          color = MaterialTheme.colorScheme.primary,
                          modifier = Modifier.weight(1f, fill = false),
                        )
                        if (isGroupSelected) {
                          Icon(
                            imageVector = Icons.Filled.CheckCircle,
                            contentDescription = "مختار حالياً",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp),
                          )
                        }
                        MuezzinAdhanTypeBadge(inspectedGroup)
                      }
                      Spacer(Modifier.height(4.dp))
                      Text(
                        text = buildMuezzinMetaLine(inspectedGroup),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                      )
                    }
                  }

                  Spacer(Modifier.height(10.dp))

                  LazyColumn(
                    modifier = Modifier
                      .fillMaxWidth()
                      .weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(bottom = 16.dp),
                  ) {
                    items(inspectedGroup.recordings, key = { it.id }) { rec ->
                      val isPlayingThis = activeRecording?.id == rec.id
                      val isDownloaded = downloadedStateSnapshot[rec.id] == true
                      val progress = downloadProgressMap[rec.id]
                      val isCustomEntry = rec.id.startsWith(AdhanSoundRepository.CUSTOM_ADHAN_ID_PREFIX)
                      val unifiedItem = unifiedAudioById[rec.id]
                      val isRecSelectable = !isCustomEntry && selectableRecordingIdSet.contains(rec.id)
                      val isRecChecked = selectedRecordingIds[rec.id] == true
                      RecordingRowItem(
                        recording = rec,
                        isPlayingThis = isPlayingThis,
                        isBuffering = isPlayingThis && isBufferingPreview,
                        isActivelyPlaying = isPlayingThis && isPlayingPreview,
                        isDownloaded = isDownloaded,
                        isDownloading = progress != null,
                        downloadProgress = progress ?: 0f,
                        isSelecting = selectingRecordingId == rec.id,
                        isSelected = activeConfigIds.contains(rec.id),
                        has404Warning = (recording404Counts[rec.id] ?: 0) == 1,
                        personalNote = muezzinNotes[rec.id],
                        isCustomUserEntry = isCustomEntry,
                        unifiedStatus = unifiedItem?.status,
                        unifiedProgressPercent = unifiedItem?.progressPercent ?: 0,
                        isMultiSelectMode = isSelectionMode,
                        isMultiSelected = isRecChecked,
                        isMultiSelectable = isRecSelectable,
                        onToggleMultiSelect = {
                          if (isRecSelectable) selectedRecordingIds[rec.id] = !isRecChecked
                        },
                        onPlay = { togglePlayRecording(inspectedGroup, rec) },
                        onDownload = { triggerDownload(rec) },
                        onDelete = { triggerDelete(rec) },
                        onRenameCustom = {
                          customEntries.firstOrNull { it.id == rec.id }?.let { entry ->
                            renamingCustomEntry = entry
                            renameMuezzinText = entry.muezzinName
                            renameNoteText = entry.note.orEmpty()
                            renameScope = entry.scope
                            renameDialogError = null
                          }
                        },
                        onSelect = { handleSelectRecording(inspectedGroup, rec) },
                        onLongClickNote = {
                          if (rec.id.startsWith(AdhanSoundRepository.CUSTOM_ADHAN_ID_PREFIX)) {
                            customEntries.firstOrNull { it.id == rec.id }?.let { entry ->
                              renamingCustomEntry = entry
                              renameMuezzinText = entry.muezzinName
                              renameNoteText = entry.note.orEmpty()
                              renameScope = entry.scope
                              renameDialogError = null
                            }
                          } else {
                            noteEditingRecording = rec
                            noteEditingText = muezzinNotes[rec.id].orEmpty()
                          }
                        },
                      )
                    }
                  }
                }
              }
            }
          } else {
            // Single-pane layout (compact / medium width) centered cleanly
            Column(
              modifier = Modifier
                .widthIn(max = 720.dp)
                .fillMaxSize()
                .align(Alignment.TopCenter),
            ) {
              MuezzinFilterHeader(
                searchQuery = searchQuery,
                onSearchQueryChange = { searchQuery = it },
                applyTargetPrayer = applyTargetPrayer,
                onSelectTargetPrayer = { applyTargetPrayer = it },
                totalGroupsCount = sanitizedGroups.size,
                downloadedCount = downloadedStateSnapshot.values.count { it },
                countries = countries,
                selectedCountry = selectedCountry,
                onlyDownloaded = onlyDownloaded,
                onSelectAllFilter = {
                  selectedCountry = null
                  onlyDownloaded = false
                },
                onToggleDownloadedFilter = { onlyDownloaded = !onlyDownloaded },
                onSelectCountry = { c ->
                  selectedCountry = if (selectedCountry == c) null else c
                },
              )

              AnimatedVisibility(visible = activeRecording != null) {
                val currentRec = activeRecording
                if (currentRec != null) {
                  Column {
                    Spacer(Modifier.height(8.dp))
                    PreviewPlayerBar(
                      recording = currentRec,
                      groupName = activeGroupName,
                      isBuffering = isBufferingPreview,
                      isPlaying = isPlayingPreview,
                      positionMs = previewPositionMs,
                      durationMs = previewDurationMs,
                      isUserSeeking = isUserSeeking,
                      seekSliderMs = seekSliderMs,
                      onStartSeek = { valFloat ->
                        isUserSeeking = true
                        seekSliderMs = valFloat
                      },
                      onFinishSeek = {
                        isUserSeeking = false
                        seekPreviewTo(seekSliderMs.toInt())
                      },
                      onSeekDelta = { delta -> seekPreviewTo(previewPositionMs + delta) },
                      onTogglePlayPause = {
                        allInspectableGroups.firstOrNull { g -> g.recordings.any { it.id == currentRec.id } }?.let { grp ->
                          togglePlayRecording(grp, currentRec)
                        }
                      },
                      onStop = { stopPreview() },
                    )
                  }
                }
              }

              Spacer(Modifier.height(8.dp))

              LazyColumn(
                modifier = Modifier
                  .fillMaxWidth()
                  .weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 20.dp),
              ) {
                item(key = "custom_adhans_header") {
                  MyCustomAdhansSectionHeader(
                    count = customEntries.size,
                    onAddCustomAdhan = { pickCustomAudioLauncher.launch(arrayOf("audio/*")) },
                  )
                }

                items(filteredCustomGroups, key = { it.id }) { customGroup ->
                  val rec = customGroup.recordings.first()
                  val isPlayingThis = activeRecording?.id == rec.id
                  val isDownloaded = downloadedStateSnapshot[rec.id] == true
                  CustomAdhanGroupCard(
                    group = customGroup,
                    recording = rec,
                    isPlayingThis = isPlayingThis,
                    isBuffering = isPlayingThis && isBufferingPreview,
                    isActivelyPlaying = isPlayingThis && isPlayingPreview,
                    isSelected = activeConfigIds.contains(rec.id) || activeConfigIds.contains(customGroup.id),
                    isSelecting = selectingRecordingId == rec.id,
                    isDownloaded = isDownloaded,
                    onPlay = { togglePlayRecording(customGroup, rec) },
                    onSelect = { handleSelectRecording(customGroup, rec) },
                    onRename = {
                      customEntries.firstOrNull { it.id == rec.id }?.let { entry ->
                        renamingCustomEntry = entry
                        renameMuezzinText = entry.muezzinName
                        renameNoteText = entry.note.orEmpty()
                        renameScope = entry.scope
                        renameDialogError = null
                      }
                    },
                    onDelete = { triggerDelete(rec) },
                  )
                }

                if (isLoadingCatalog) {
                  item(key = "catalog_loading_state") {
                    Column(
                      modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 24.dp),
                      horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                      CircularProgressIndicator(modifier = Modifier.size(34.dp))
                      Spacer(Modifier.height(10.dp))
                      Text(
                        text = "جاري جلب قائمة المؤذنين...",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                      )
                    }
                  }
                } else if (filteredGroups.isEmpty()) {
                  item(key = "catalog_empty_state") {
                    Column(
                      modifier = Modifier
                        .fillMaxWidth()
                        .padding(20.dp),
                      horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                      Text(
                        text = when {
                          onlyDownloaded -> "لا توجد تسجيلات محمّلة بعد"
                          sanitizedGroups.isEmpty() -> "لم تتوفر قائمة المؤذنين حالياً"
                          else -> "لا توجد نتائج مطابقة للبحث"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                      )
                      if (sanitizedGroups.isEmpty() && !onlyDownloaded) {
                        Spacer(Modifier.height(10.dp))
                        OutlinedButton(
                          onClick = { loadCatalog(forceRefresh = true) },
                          modifier = Modifier.heightIn(min = 48.dp),
                        ) {
                          Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                          Spacer(Modifier.width(6.dp))
                          Text("إعادة المحاولة")
                        }
                      }
                    }
                  }
                } else {
                  items(filteredGroups, key = { it.id }) { group ->
                    val isExpanded = expandedGroups[group.id] ?: false
                    val isGroupSelected = activeConfigIds.contains(group.id) ||
                      group.recordings.any { activeConfigIds.contains(it.id) }

                    MuezzinGroupCard(
                      group = group,
                      isExpanded = isExpanded,
                      isSelected = isGroupSelected,
                      activeRecordingId = activeRecording?.id,
                      isBufferingPreview = isBufferingPreview,
                      isPlayingPreview = isPlayingPreview,
                      selectingRecordingId = selectingRecordingId,
                      activeConfigIds = activeConfigIds,
                      downloadedMap = downloadedStateSnapshot,
                      downloadProgressMap = downloadProgressMap.toMap(),
                      unifiedAudioById = unifiedAudioById,
                      isMultiSelectMode = isSelectionMode,
                      selectedRecordingIds = selectedRecordingIds.toMap(),
                      selectableRecordingIdSet = selectableRecordingIdSet,
                      onToggleRecordingMultiSelect = { recId ->
                        if (selectableRecordingIdSet.contains(recId)) {
                          selectedRecordingIds[recId] = !(selectedRecordingIds[recId] == true)
                        }
                      },
                      muezzinNotes = muezzinNotes,
                      recording404Counts = recording404Counts,
                      onToggleExpand = {
                        expandedGroups[group.id] = !isExpanded
                      },
                      onPlayRecording = { rec -> togglePlayRecording(group, rec) },
                      onDownloadRecording = { rec -> triggerDownload(rec) },
                      onDeleteRecording = { rec -> triggerDelete(rec) },
                      onRenameCustomRecording = { rec ->
                        customEntries.firstOrNull { it.id == rec.id }?.let { entry ->
                          renamingCustomEntry = entry
                          renameMuezzinText = entry.muezzinName
                          renameNoteText = entry.note.orEmpty()
                          renameScope = entry.scope
                          renameDialogError = null
                        }
                      },
                      onSelectRecording = { rec -> handleSelectRecording(group, rec) },
                      onLongClickRecording = { rec ->
                        if (rec.id.startsWith(AdhanSoundRepository.CUSTOM_ADHAN_ID_PREFIX)) {
                          customEntries.firstOrNull { it.id == rec.id }?.let { entry ->
                            renamingCustomEntry = entry
                            renameMuezzinText = entry.muezzinName
                            renameNoteText = entry.note.orEmpty()
                            renameScope = entry.scope
                            renameDialogError = null
                          }
                        } else {
                          noteEditingRecording = rec
                          noteEditingText = muezzinNotes[rec.id].orEmpty()
                        }
                      },
                    )
                  }
                }
              }
            }
          }
          }

          if (isSelectionMode) {
            val knownSizes = remember(selectedRecordingPairs) {
              selectedRecordingPairs.map { (_, rec) ->
                rec.sizeBytes.takeIf { it > 0L } ?: -1L
              }
            }
            DownloadSelectionBottomBar(
              selectedCount = selectedRecordingPairs.size,
              allSelectableCount = selectableRecordingPairs.size,
              totalKnownSizes = knownSizes,
              applyNavBarPadding = false,
              onToggleSelectAll = {
                val allSel = selectableRecordingPairs.isNotEmpty() && selectedRecordingPairs.size >= selectableRecordingPairs.size
                if (allSel) {
                  selectedRecordingIds.clear()
                } else {
                  selectableRecordingPairs.forEach { (_, rec) -> selectedRecordingIds[rec.id] = true }
                }
              },
              onClearSelection = {
                isSelectionMode = false
                selectedRecordingIds.clear()
              },
              onConfirmDownload = {
                val batch = selectedRecordingPairs.map { (grp, rec) ->
                  UnifiedDownloadPayloadCodec.buildAdhanAudioItem(rec, grp.arabicName)
                }
                coordinator.submitBatch(batch)
              },
            )
          }
        }
      }
    }
  }

  UnifiedBatchCoordinatorDialogs(
    coordinator = coordinator,
    onOpenDownloadsManager = onOpenDownloadsManager?.let { openFn ->
      {
        onDismiss()
        openFn()
      }
    },
  )

  noteEditingRecording?.let { rec ->
    AlertDialog(
      onDismissRequest = { noteEditingRecording = null },
      title = {
        Text(
          text = "ملاحظة شخصية للتسجيل",
          style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
        )
      },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text(
            text = rec.fileName,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
          )
          OutlinedTextField(
            value = noteEditingText,
            onValueChange = { noteEditingText = it },
            placeholder = { Text("اكتب ملاحظتك (مثلاً: أذان هادئ / ممتاز للفجر)") },
            minLines = 2,
            maxLines = 4,
            modifier = Modifier
              .fillMaxWidth()
              .testTag("muadhin_note_input"),
          )
        }
      },
      confirmButton = {
        TextButton(
          onClick = {
            onSaveMuezzinNote(rec.id, noteEditingText)
            noteEditingRecording = null
          },
          modifier = Modifier.testTag("muadhin_note_save_button"),
        ) {
          Text("حفظ")
        }
      },
      dismissButton = {
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
          if (!muezzinNotes[rec.id].isNullOrBlank()) {
            TextButton(
              onClick = {
                onSaveMuezzinNote(rec.id, "")
                noteEditingRecording = null
              },
            ) {
              Text("حذف الملاحظة", color = MaterialTheme.colorScheme.error)
            }
          }
          TextButton(onClick = { noteEditingRecording = null }) {
            Text("إلغاء")
          }
        }
      },
    )
  }

  if (showAddCustomDialog && pendingPickedAudioUri != null) {
    AlertDialog(
      onDismissRequest = {
        if (!isSavingCustomAdhan) {
          showAddCustomDialog = false
          pendingPickedAudioUri = null
          addDialogError = null
        }
      },
      title = {
        Text(
          text = "إضافة أذان من جهازي",
          style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
        )
      },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
          OutlinedTextField(
            value = addMuezzinName,
            onValueChange = {
              addMuezzinName = it
              addDialogError = null
            },
            label = { Text("اسم المؤذن *") },
            placeholder = { Text("مثال: الشيخ محمد رفعت") },
            singleLine = true,
            modifier = Modifier
              .fillMaxWidth()
              .testTag("custom_adhan_name_input"),
          )
          OutlinedTextField(
            value = addNoteText,
            onValueChange = { addNoteText = it },
            label = { Text("ملاحظة (اختياري)") },
            placeholder = { Text("مثال: نسخة قديمة نقية") },
            singleLine = true,
            modifier = Modifier
              .fillMaxWidth()
              .testTag("custom_adhan_note_input"),
          )
          Text(
            text = "نطاق الأذان",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            CustomAdhanScope.entries.forEach { scopeOpt ->
              FilterChip(
                selected = addScope == scopeOpt,
                onClick = { addScope = scopeOpt },
                label = { Text(scopeOpt.arabicLabel) },
                modifier = Modifier.heightIn(min = 48.dp),
              )
            }
          }
          if (!addDialogError.isNullOrBlank()) {
            Text(
              text = addDialogError.orEmpty(),
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.error,
            )
          }
        }
      },
      confirmButton = {
        Button(
          enabled = !isSavingCustomAdhan,
          onClick = {
            val trimmed = addMuezzinName.trim()
            if (trimmed.isBlank()) {
              addDialogError = "يرجى إدخال اسم المؤذن"
              return@Button
            }
            val uri = pendingPickedAudioUri ?: return@Button
            isSavingCustomAdhan = true
            addDialogError = null
            scope.launch {
              val res = soundRepository.saveCustomAdhanFromUri(
                uri = uri,
                muezzinName = trimmed,
                note = addNoteText.trim().takeIf { it.isNotBlank() },
                scope = addScope,
              )
              isSavingCustomAdhan = false
              res.onSuccess { entry ->
                val loaded = soundRepository.loadCustomAdhans()
                customEntries = loaded
                downloadedMap[entry.id] = true
                showAddCustomDialog = false
                pendingPickedAudioUri = null
              }.onFailure { err ->
                addDialogError = err.message ?: "تعذر حفظ ملف الأذان"
              }
            }
          },
          modifier = Modifier
            .heightIn(min = 48.dp)
            .testTag("custom_adhan_save_button"),
        ) {
          if (isSavingCustomAdhan) {
            CircularProgressIndicator(
              modifier = Modifier.size(16.dp),
              strokeWidth = 2.dp,
              color = MaterialTheme.colorScheme.onPrimary,
            )
            Spacer(Modifier.width(6.dp))
          }
          Text("حفظ")
        }
      },
      dismissButton = {
        TextButton(
          enabled = !isSavingCustomAdhan,
          onClick = {
            showAddCustomDialog = false
            pendingPickedAudioUri = null
            addDialogError = null
          },
        ) {
          Text("إلغاء")
        }
      },
    )
  }

  renamingCustomEntry?.let { entry ->
    AlertDialog(
      onDismissRequest = {
        renamingCustomEntry = null
        renameDialogError = null
      },
      title = {
        Text(
          text = "تعديل بيانات الأذان",
          style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
        )
      },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
          OutlinedTextField(
            value = renameMuezzinText,
            onValueChange = {
              renameMuezzinText = it
              renameDialogError = null
            },
            label = { Text("اسم المؤذن *") },
            singleLine = true,
            modifier = Modifier
              .fillMaxWidth()
              .testTag("custom_adhan_rename_input"),
          )
          OutlinedTextField(
            value = renameNoteText,
            onValueChange = { renameNoteText = it },
            label = { Text("ملاحظة (اختياري)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
          )
          Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            CustomAdhanScope.entries.forEach { scopeOpt ->
              FilterChip(
                selected = renameScope == scopeOpt,
                onClick = { renameScope = scopeOpt },
                label = { Text(scopeOpt.arabicLabel) },
                modifier = Modifier.heightIn(min = 48.dp),
              )
            }
          }
          if (!renameDialogError.isNullOrBlank()) {
            Text(
              text = renameDialogError.orEmpty(),
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.error,
            )
          }
        }
      },
      confirmButton = {
        Button(
          onClick = {
            val trimmed = renameMuezzinText.trim()
            if (trimmed.isBlank()) {
              renameDialogError = "يرجى إدخال اسم المؤذن"
              return@Button
            }
            scope.launch {
              val res = soundRepository.renameCustomAdhan(
                id = entry.id,
                newMuezzinName = trimmed,
                newNote = renameNoteText.trim(),
                newScope = renameScope,
              )
              res.onSuccess {
                customEntries = soundRepository.loadCustomAdhans()
                renamingCustomEntry = null
              }.onFailure { err ->
                renameDialogError = err.message ?: "تعذر تعديل البيانات"
              }
            }
          },
          modifier = Modifier
            .heightIn(min = 48.dp)
            .testTag("custom_adhan_rename_save_button"),
        ) {
          Text("حفظ")
        }
      },
      dismissButton = {
        TextButton(
          onClick = {
            renamingCustomEntry = null
            renameDialogError = null
          },
        ) {
          Text("إلغاء")
        }
      },
    )
  }

  deletingCustomEntry?.let { entry ->
    AlertDialog(
      onDismissRequest = { deletingCustomEntry = null },
      title = {
        Text(
          text = "حذف الأذان المضاف",
          style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
        )
      },
      text = {
        Text("هل تريد حذف «${entry.muezzinName}» من قسم أذاني؟")
      },
      confirmButton = {
        Button(
          colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.error,
          ),
          onClick = {
            if (activeRecording?.id == entry.id) {
              stopPreview()
            }
            scope.launch {
              soundRepository.deleteCustomAdhan(entry.id)
              downloadedMap.remove(entry.id)
              customEntries = soundRepository.loadCustomAdhans()
              deletingCustomEntry = null
            }
          },
          modifier = Modifier
            .heightIn(min = 48.dp)
            .testTag("custom_adhan_delete_confirm_button"),
        ) {
          Text("حذف")
        }
      },
      dismissButton = {
        TextButton(onClick = { deletingCustomEntry = null }) {
          Text("إلغاء")
        }
      },
    )
  }
}

@Composable
private fun MuezzinFilterHeader(
  searchQuery: String,
  onSearchQueryChange: (String) -> Unit,
  applyTargetPrayer: PrayerType?,
  onSelectTargetPrayer: (PrayerType?) -> Unit,
  totalGroupsCount: Int,
  downloadedCount: Int,
  countries: List<String>,
  selectedCountry: String?,
  onlyDownloaded: Boolean,
  onSelectAllFilter: () -> Unit,
  onToggleDownloadedFilter: () -> Unit,
  onSelectCountry: (String) -> Unit,
) {
  Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .horizontalScroll(rememberScrollState()),
      horizontalArrangement = Arrangement.spacedBy(6.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      FilterChip(
        selected = applyTargetPrayer == null,
        onClick = { onSelectTargetPrayer(null) },
        label = { Text("جميع الصلوات") },
        modifier = Modifier.heightIn(min = 48.dp),
      )
      PrayerType.entries.filter { it != PrayerType.SUNRISE }.forEach { pt ->
        FilterChip(
          selected = applyTargetPrayer == pt,
          onClick = { onSelectTargetPrayer(pt) },
          label = { Text(pt.arabicName) },
          modifier = Modifier.heightIn(min = 48.dp),
        )
      }
    }

    OutlinedTextField(
      value = searchQuery,
      onValueChange = onSearchQueryChange,
      placeholder = { Text("ابحث باسم المؤذن (مثل: أذان الشيخ مصطفى إسماعيل)") },
      leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
      trailingIcon = {
        if (searchQuery.isNotEmpty()) {
          IconButton(
            onClick = { onSearchQueryChange("") },
            modifier = Modifier.minimumInteractiveComponentSize(),
          ) {
            Icon(Icons.Filled.Close, contentDescription = "مسح البحث")
          }
        }
      },
      singleLine = true,
      shape = RoundedCornerShape(14.dp),
      modifier = Modifier
        .fillMaxWidth()
        .testTag("muadhin_search_input"),
    )

    Row(
      modifier = Modifier
        .fillMaxWidth()
        .horizontalScroll(rememberScrollState()),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      FilterChip(
        selected = selectedCountry == null && !onlyDownloaded,
        onClick = onSelectAllFilter,
        label = { Text("الكل (${PrayerFormatters.toArabicIndicDigits(totalGroupsCount)})") },
        modifier = Modifier.heightIn(min = 48.dp),
      )
      FilterChip(
        selected = onlyDownloaded,
        onClick = onToggleDownloadedFilter,
        label = { Text("المحفوظة (${PrayerFormatters.toArabicIndicDigits(downloadedCount)})") },
        modifier = Modifier.heightIn(min = 48.dp),
      )
      countries.forEach { country ->
        FilterChip(
          selected = selectedCountry == country,
          onClick = { onSelectCountry(country) },
          label = { Text(country) },
          modifier = Modifier.heightIn(min = 48.dp),
        )
      }
    }
  }
}

@Composable
private fun MuezzinListEmptyOrContent(
  isLoadingCatalog: Boolean,
  hasAnyGroups: Boolean,
  onlyDownloaded: Boolean,
  filteredGroups: List<MuezzinGroup>,
  onRetry: () -> Unit,
  modifier: Modifier = Modifier,
  content: @Composable () -> Unit,
) {
  Box(modifier = modifier.fillMaxWidth()) {
    when {
      isLoadingCatalog -> {
        Column(
          modifier = Modifier.align(Alignment.Center),
          horizontalAlignment = Alignment.CenterHorizontally,
        ) {
          CircularProgressIndicator(modifier = Modifier.size(36.dp))
          Spacer(Modifier.height(10.dp))
          Text(
            text = "جاري جلب قائمة المؤذنين...",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }
      filteredGroups.isEmpty() -> {
        Column(
          modifier = Modifier
            .align(Alignment.Center)
            .padding(20.dp),
          horizontalAlignment = Alignment.CenterHorizontally,
        ) {
          Text(
            text = when {
              onlyDownloaded -> "لا توجد تسجيلات محمّلة بعد"
              !hasAnyGroups -> "لم تتوفر قائمة المؤذنين حالياً"
              else -> "لا توجد نتائج مطابقة للبحث"
            },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          if (!hasAnyGroups && !onlyDownloaded) {
            Spacer(Modifier.height(10.dp))
            OutlinedButton(
              onClick = onRetry,
              modifier = Modifier.heightIn(min = 48.dp),
            ) {
              Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(Modifier.width(6.dp))
              Text("إعادة المحاولة")
            }
          }
        }
      }
      else -> content()
    }
  }
}

@Composable
private fun PreviewPlayerBar(
  recording: AdhanRecordingItem,
  groupName: String,
  isBuffering: Boolean,
  isPlaying: Boolean,
  positionMs: Int,
  durationMs: Int,
  isUserSeeking: Boolean,
  seekSliderMs: Float,
  onStartSeek: (Float) -> Unit,
  onFinishSeek: () -> Unit,
  onSeekDelta: (Int) -> Unit,
  onTogglePlayPause: () -> Unit,
  onStop: () -> Unit,
) {
  Surface(
    shape = RoundedCornerShape(16.dp),
    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
    modifier = Modifier
      .fillMaxWidth()
      .testTag("muadhin_preview_player_bar"),
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = groupName,
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.primary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          Text(
            text = "${recording.arabicTitle} — ${recording.fileName}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
        IconButton(
          onClick = onStop,
          modifier = Modifier.size(48.dp),
        ) {
          Icon(Icons.Filled.Stop, contentDescription = "إيقاف المعاينة")
        }
      }

      val dur = durationMs.coerceAtLeast(0)
      val sliderMax = dur.coerceAtLeast(1).toFloat()
      val sliderVal = if (isUserSeeking) {
        seekSliderMs.coerceIn(0f, sliderMax)
      } else {
        positionMs.coerceIn(0, dur).toFloat()
      }

      Slider(
        value = sliderVal,
        onValueChange = onStartSeek,
        onValueChangeFinished = onFinishSeek,
        valueRange = 0f..sliderMax,
        enabled = dur > 0 && !isBuffering,
        modifier = Modifier.fillMaxWidth(),
      )

      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Text(
          text = formatMmSsArabic(positionMs),
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          IconButton(
            onClick = { onSeekDelta(-10_000) },
            enabled = dur > 0 && !isBuffering,
            modifier = Modifier.size(48.dp),
          ) {
            Icon(Icons.Filled.Replay10, contentDescription = "تأخير ١٠ ثوانٍ")
          }
          Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier
              .size(48.dp)
              .clip(CircleShape)
              .clickable(onClick = onTogglePlayPause),
          ) {
            Box(contentAlignment = Alignment.Center) {
              if (isBuffering) {
                CircularProgressIndicator(
                  modifier = Modifier.size(22.dp),
                  strokeWidth = 2.dp,
                  color = MaterialTheme.colorScheme.onPrimary,
                )
              } else {
                Icon(
                  imageVector = if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                  contentDescription = if (isPlaying) "إيقاف مؤقت" else "تشغيل",
                  tint = MaterialTheme.colorScheme.onPrimary,
                )
              }
            }
          }
          IconButton(
            onClick = { onSeekDelta(10_000) },
            enabled = dur > 0 && !isBuffering,
            modifier = Modifier.size(48.dp),
          ) {
            Icon(Icons.Filled.Forward10, contentDescription = "تقديم ١٠ ثوانٍ")
          }
        }
        Text(
          text = formatMmSsArabic(dur),
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }
  }
}

@Composable
private fun MuezzinAdhanTypeBadge(group: MuezzinGroup) {
  val badgeText = when {
    group.hasFajr && group.hasNonFajr -> "فجر وصلوات أخرى"
    group.hasFajr -> "فجر"
    else -> "صلوات أخرى"
  }
  Surface(
    shape = RoundedCornerShape(6.dp),
    color = MaterialTheme.colorScheme.secondaryContainer,
  ) {
    Text(
      text = badgeText,
      style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
      color = MaterialTheme.colorScheme.onSecondaryContainer,
      modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
    )
  }
}

private fun buildMuezzinMetaLine(group: MuezzinGroup): String {
  val count = group.recordings.size
  val countLabel = if (count == 1) {
    "تسجيل واحد"
  } else {
    "${PrayerFormatters.toArabicIndicDigits(count)} تسجيلات"
  }
  return buildList {
    if (group.countryAr.isNotBlank()) add(group.countryAr)
    group.placeDetailAr?.takeIf { it.isNotBlank() && it != group.countryAr }?.let { add(it) }
    add(countLabel)
  }.joinToString(" • ")
}

@Composable
private fun MuezzinGroupSummaryRow(
  group: MuezzinGroup,
  isSelected: Boolean,
  isInspected: Boolean,
  onClick: () -> Unit,
) {
  val cardBg = when {
    isInspected -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.52f)
    isSelected -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.28f)
    else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.34f)
  }
  val border = when {
    isInspected -> BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
    isSelected -> BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.55f))
    else -> BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.16f))
  }

  Surface(
    shape = RoundedCornerShape(14.dp),
    color = cardBg,
    border = border,
    modifier = Modifier
      .fillMaxWidth()
      .clip(RoundedCornerShape(14.dp))
      .clickable(onClick = onClick)
      .testTag("muadhin_group_${group.id}"),
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .heightIn(min = 60.dp)
        .padding(horizontal = 14.dp, vertical = 10.dp),
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        Text(
          text = group.arabicName,
          style = MaterialTheme.typography.titleMedium.copy(
            fontFamily = AmiriFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 18.sp,
          ),
          color = MaterialTheme.colorScheme.onSurface,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.weight(1f, fill = false),
        )
        if (isSelected) {
          Icon(
            imageVector = Icons.Filled.CheckCircle,
            contentDescription = "مختار حالياً",
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(18.dp),
          )
        }
        MuezzinAdhanTypeBadge(group)
      }
      Spacer(Modifier.height(2.dp))
      Text(
        text = buildMuezzinMetaLine(group),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

@Composable
private fun MuezzinGroupCard(
  group: MuezzinGroup,
  isExpanded: Boolean,
  isSelected: Boolean,
  activeRecordingId: String?,
  isBufferingPreview: Boolean,
  isPlayingPreview: Boolean,
  selectingRecordingId: String?,
  activeConfigIds: Set<String>,
  downloadedMap: Map<String, Boolean>,
  downloadProgressMap: Map<String, Float>,
  unifiedAudioById: Map<String, com.example.data.downloads.UnifiedDownloadItem> = emptyMap(),
  isMultiSelectMode: Boolean = false,
  selectedRecordingIds: Map<String, Boolean> = emptyMap(),
  selectableRecordingIdSet: Set<String> = emptySet(),
  onToggleRecordingMultiSelect: (String) -> Unit = {},
  muezzinNotes: Map<String, String>,
  recording404Counts: Map<String, Int>,
  onToggleExpand: () -> Unit,
  onPlayRecording: (AdhanRecordingItem) -> Unit,
  onDownloadRecording: (AdhanRecordingItem) -> Unit,
  onDeleteRecording: (AdhanRecordingItem) -> Unit,
  onRenameCustomRecording: (AdhanRecordingItem) -> Unit = {},
  onSelectRecording: (AdhanRecordingItem) -> Unit,
  onLongClickRecording: (AdhanRecordingItem) -> Unit,
) {
  val cardBg = if (isSelected) {
    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.42f)
  } else {
    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.34f)
  }
  val border = if (isSelected) {
    BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
  } else {
    BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.16f))
  }

  Surface(
    shape = RoundedCornerShape(16.dp),
    color = cardBg,
    border = border,
    modifier = Modifier
      .fillMaxWidth()
      .testTag("muadhin_group_${group.id}"),
  ) {
    Column(modifier = Modifier.fillMaxWidth()) {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .heightIn(min = 60.dp)
          .clickable(onClick = onToggleExpand)
          .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            Text(
              text = group.arabicName,
              style = MaterialTheme.typography.titleMedium.copy(
                fontFamily = AmiriFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 18.sp,
              ),
              color = MaterialTheme.colorScheme.onSurface,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
              modifier = Modifier.weight(1f, fill = false),
            )
            if (isSelected) {
              Icon(
                imageVector = Icons.Filled.CheckCircle,
                contentDescription = "مختار حالياً",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp),
              )
            }
            MuezzinAdhanTypeBadge(group)
          }

          Spacer(Modifier.height(2.dp))

          Text(
            text = buildMuezzinMetaLine(group),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }

        Icon(
          imageVector = if (isExpanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
          contentDescription = if (isExpanded) "طي التسجيلات" else "عرض التسجيلات",
          tint = MaterialTheme.colorScheme.primary,
          modifier = Modifier.size(24.dp),
        )
      }

      AnimatedVisibility(visible = isExpanded) {
        Column(
          modifier = Modifier
            .fillMaxWidth()
            .padding(start = 12.dp, end = 12.dp, bottom = 12.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))
          group.recordings.forEach { rec ->
            val isPlayingThis = activeRecordingId == rec.id
            val isDownloaded = downloadedMap[rec.id] == true
            val progress = downloadProgressMap[rec.id]
            val isCustomEntry = rec.id.startsWith(AdhanSoundRepository.CUSTOM_ADHAN_ID_PREFIX)
            val unifiedItem = unifiedAudioById[rec.id]
            val isRecSelectable = !isCustomEntry && selectableRecordingIdSet.contains(rec.id)
            val isRecChecked = selectedRecordingIds[rec.id] == true
            RecordingRowItem(
              recording = rec,
              isPlayingThis = isPlayingThis,
              isBuffering = isPlayingThis && isBufferingPreview,
              isActivelyPlaying = isPlayingThis && isPlayingPreview,
              isDownloaded = isDownloaded,
              isDownloading = progress != null,
              downloadProgress = progress ?: 0f,
              isSelecting = selectingRecordingId == rec.id,
              isSelected = activeConfigIds.contains(rec.id),
              has404Warning = (recording404Counts[rec.id] ?: 0) == 1,
              personalNote = muezzinNotes[rec.id],
              isCustomUserEntry = isCustomEntry,
              unifiedStatus = unifiedItem?.status,
              unifiedProgressPercent = unifiedItem?.progressPercent ?: 0,
              isMultiSelectMode = isMultiSelectMode,
              isMultiSelected = isRecChecked,
              isMultiSelectable = isRecSelectable,
              onToggleMultiSelect = { onToggleRecordingMultiSelect(rec.id) },
              onPlay = { onPlayRecording(rec) },
              onDownload = { onDownloadRecording(rec) },
              onDelete = { onDeleteRecording(rec) },
              onRenameCustom = { onRenameCustomRecording(rec) },
              onSelect = { onSelectRecording(rec) },
              onLongClickNote = { onLongClickRecording(rec) },
            )
          }
        }
      }
    }
  }
}

@kotlin.OptIn(ExperimentalFoundationApi::class)
@Composable
private fun RecordingRowItem(
  recording: AdhanRecordingItem,
  isPlayingThis: Boolean,
  isBuffering: Boolean,
  isActivelyPlaying: Boolean,
  isDownloaded: Boolean,
  isDownloading: Boolean,
  downloadProgress: Float,
  isSelecting: Boolean,
  isSelected: Boolean,
  has404Warning: Boolean,
  personalNote: String?,
  isCustomUserEntry: Boolean = false,
  unifiedStatus: UnifiedDownloadStatus? = null,
  unifiedProgressPercent: Int = 0,
  isMultiSelectMode: Boolean = false,
  isMultiSelected: Boolean = false,
  isMultiSelectable: Boolean = true,
  onToggleMultiSelect: () -> Unit = {},
  onPlay: () -> Unit,
  onDownload: () -> Unit,
  onDelete: () -> Unit,
  onRenameCustom: () -> Unit = {},
  onSelect: () -> Unit,
  onLongClickNote: () -> Unit,
) {
  Surface(
    shape = RoundedCornerShape(12.dp),
    color = if (isMultiSelectMode && isMultiSelected) {
      MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
    } else if (isSelected) {
      MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
    } else {
      MaterialTheme.colorScheme.surface.copy(alpha = 0.88f)
    },
    border = BorderStroke(
      width = if (isSelected || (isMultiSelectMode && isMultiSelected)) 1.2.dp else 1.dp,
      color = if (isSelected || (isMultiSelectMode && isMultiSelected)) {
        MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)
      } else {
        MaterialTheme.colorScheme.outline.copy(alpha = 0.18f)
      },
    ),
    modifier = Modifier
      .fillMaxWidth()
      .clip(RoundedCornerShape(12.dp))
      .combinedClickable(
        onClick = {
          if (isMultiSelectMode && !isCustomUserEntry && isMultiSelectable) {
            onToggleMultiSelect()
          }
        },
        onLongClick = onLongClickNote,
        onLongClickLabel = if (isCustomUserEntry) "تعديل بيانات الأذان" else "إضافة أو تعديل ملاحظة شخصية",
      )
      .testTag("muadhin_recording_${recording.id}"),
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(10.dp),
      verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        if (isMultiSelectMode && !isCustomUserEntry) {
          Checkbox(
            checked = isMultiSelected,
            onCheckedChange = { if (isMultiSelectable) onToggleMultiSelect() },
            enabled = isMultiSelectable,
            modifier = Modifier
              .minimumInteractiveComponentSize()
              .testTag("muadhin_checkbox_${recording.id}"),
          )
        }
        Surface(
          shape = CircleShape,
          color = if (isPlayingThis) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
          modifier = Modifier
            .size(48.dp)
            .clip(CircleShape)
            .clickable(onClick = onPlay)
            .testTag("muadhin_preview_${recording.id}"),
        ) {
          Box(contentAlignment = Alignment.Center) {
            if (isBuffering) {
              CircularProgressIndicator(
                modifier = Modifier.size(20.dp),
                strokeWidth = 2.dp,
                color = MaterialTheme.colorScheme.onPrimary,
              )
            } else {
              Icon(
                imageVector = if (isActivelyPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                contentDescription = if (isActivelyPlaying) "إيقاف مؤقت" else "تشغيل",
                tint = if (isPlayingThis) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.primary,
              )
            }
          }
        }

        Column(modifier = Modifier.weight(1f)) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            Text(
              text = recording.arabicTitle,
              style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
              color = MaterialTheme.colorScheme.onSurface,
              maxLines = 2,
              overflow = TextOverflow.Ellipsis,
              modifier = Modifier.weight(1f, fill = false),
            )
            if (has404Warning) {
              Surface(
                shape = RoundedCornerShape(6.dp),
                color = MaterialTheme.colorScheme.errorContainer,
              ) {
                Text(
                  text = "غير متاح",
                  style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                  color = MaterialTheme.colorScheme.onErrorContainer,
                  modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                )
              }
            }
          }
          // Exact fileName subtitle for transparent attribution & file identity verification
          Text(
            text = recording.fileName,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          val sizeLabel = formatBytesArabic(recording.sizeBytes)
          if (unifiedStatus != null && !unifiedStatus.isTerminal) {
            Text(
              text = "${unifiedStatus.labelAr} ($unifiedProgressPercent%)",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.primary,
            )
          } else if (unifiedStatus == UnifiedDownloadStatus.FAILED) {
            Text(
              text = "فشل التحميل",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.error,
            )
          } else if (sizeLabel != null) {
            Text(
              text = if (isDownloaded) "محفوظ • $sizeLabel" else "الحجم: $sizeLabel",
              style = MaterialTheme.typography.labelSmall,
              color = if (isDownloaded) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }

        if (isCustomUserEntry) {
          IconButton(
            onClick = onRenameCustom,
            modifier = Modifier
              .size(48.dp)
              .testTag("muadhin_rename_${recording.id}"),
          ) {
            Icon(
              imageVector = Icons.Filled.Edit,
              contentDescription = "تعديل اسم الأذان",
              tint = MaterialTheme.colorScheme.primary,
              modifier = Modifier.size(18.dp),
            )
          }
          IconButton(
            onClick = onDelete,
            modifier = Modifier
              .size(48.dp)
              .testTag("muadhin_delete_custom_${recording.id}"),
          ) {
            Icon(
              imageVector = Icons.Filled.Delete,
              contentDescription = "حذف الأذان المضاف",
              tint = MaterialTheme.colorScheme.error,
              modifier = Modifier.size(18.dp),
            )
          }
        } else if (isDownloaded) {
          Icon(
            imageVector = Icons.Filled.Check,
            contentDescription = "تم التحميل",
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(18.dp),
          )
          IconButton(
            onClick = onDelete,
            modifier = Modifier.size(48.dp),
          ) {
            Icon(
              imageVector = Icons.Filled.Delete,
              contentDescription = "حذف الملف المحفوظ",
              tint = MaterialTheme.colorScheme.outline,
              modifier = Modifier.size(18.dp),
            )
          }
        } else if (!isDownloading) {
          IconButton(
            onClick = onDownload,
            modifier = Modifier
              .size(48.dp)
              .testTag("muadhin_download_${recording.id}"),
          ) {
            Icon(
              imageVector = Icons.Filled.Download,
              contentDescription = "تنزيل التسجيل",
              tint = MaterialTheme.colorScheme.primary,
            )
          }
        }

        Button(
          onClick = onSelect,
          enabled = !isSelecting,
          shape = RoundedCornerShape(10.dp),
          colors = ButtonDefaults.buttonColors(
            containerColor = if (isSelected) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary,
          ),
          modifier = Modifier
            .heightIn(min = 48.dp)
            .testTag("muadhin_select_${recording.id}"),
        ) {
          if (isSelecting) {
            CircularProgressIndicator(
              modifier = Modifier.size(16.dp),
              strokeWidth = 2.dp,
              color = MaterialTheme.colorScheme.onPrimary,
            )
            Spacer(Modifier.width(6.dp))
          }
          Text(
            text = if (isSelected) "مختار" else "اختيار",
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
            maxLines = 1,
          )
        }
      }

      if (!personalNote.isNullOrBlank()) {
        Surface(
          shape = RoundedCornerShape(8.dp),
          color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
          modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onLongClickNote),
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            Icon(
              imageVector = Icons.AutoMirrored.Filled.StickyNote2,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.onSecondaryContainer,
              modifier = Modifier.size(15.dp),
            )
            Text(
              text = personalNote,
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSecondaryContainer,
              maxLines = 2,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }
      }

      if (isDownloading) {
        if (downloadProgress >= 0f) {
          LinearProgressIndicator(
            progress = { downloadProgress.coerceIn(0f, 1f) },
            modifier = Modifier
              .fillMaxWidth()
              .height(5.dp)
              .clip(RoundedCornerShape(3.dp)),
          )
        } else {
          LinearProgressIndicator(
            modifier = Modifier
              .fillMaxWidth()
              .height(5.dp)
              .clip(RoundedCornerShape(3.dp)),
          )
        }
      }
    }
  }
}

@Composable
private fun MyCustomAdhansSectionHeader(
  count: Int,
  onAddCustomAdhan: () -> Unit,
) {
  Surface(
    shape = RoundedCornerShape(16.dp),
    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)),
    modifier = Modifier
      .fillMaxWidth()
      .testTag("muadhin_my_adhans_header"),
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 12.dp, vertical = 10.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.weight(1f),
      ) {
        Icon(
          imageVector = Icons.Filled.AudioFile,
          contentDescription = null,
          tint = MaterialTheme.colorScheme.primary,
          modifier = Modifier.size(22.dp),
        )
        Column {
          val badge = if (count > 0) " (${PrayerFormatters.toArabicIndicDigits(count)})" else ""
          Text(
            text = "أذاني$badge",
            style = MaterialTheme.typography.titleMedium.copy(
              fontFamily = AmiriFontFamily,
              fontWeight = FontWeight.Bold,
              fontSize = 18.sp,
            ),
            color = MaterialTheme.colorScheme.primary,
          )
          Text(
            text = if (count == 0) {
              "أضف ملف أذان صوتي من جهازك باسم المؤذن"
            } else {
              "ملفات الأذان المحلية المضافة من جهازك"
            },
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }

      Spacer(Modifier.width(8.dp))

      FilledTonalButton(
        onClick = onAddCustomAdhan,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier
          .heightIn(min = 48.dp)
          .testTag("muadhin_add_custom_button"),
      ) {
        Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text("إضافة أذان من جهازي", maxLines = 1)
      }
    }
  }
}

@Composable
private fun CustomAdhanGroupCard(
  group: MuezzinGroup,
  recording: AdhanRecordingItem,
  isPlayingThis: Boolean,
  isBuffering: Boolean,
  isActivelyPlaying: Boolean,
  isSelected: Boolean,
  isSelecting: Boolean,
  isDownloaded: Boolean,
  onPlay: () -> Unit,
  onSelect: () -> Unit,
  onRename: () -> Unit,
  onDelete: () -> Unit,
) {
  Surface(
    shape = RoundedCornerShape(16.dp),
    color = if (isSelected) {
      MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
    } else {
      MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
    },
    border = if (isSelected) {
      BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
    } else {
      BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))
    },
    modifier = Modifier
      .fillMaxWidth()
      .testTag("muadhin_custom_card_${recording.id}"),
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(12.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        Text(
          text = group.arabicName,
          style = MaterialTheme.typography.titleMedium.copy(
            fontFamily = AmiriFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 18.sp,
          ),
          color = MaterialTheme.colorScheme.onSurface,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.weight(1f, fill = false),
        )
        Surface(
          shape = RoundedCornerShape(6.dp),
          color = MaterialTheme.colorScheme.secondaryContainer,
        ) {
          Text(
            text = if (recording.isFajr) "الفجر فقط" else "كل الصلوات",
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.onSecondaryContainer,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
          )
        }
      }

      RecordingRowItem(
        recording = recording,
        isPlayingThis = isPlayingThis,
        isBuffering = isBuffering,
        isActivelyPlaying = isActivelyPlaying,
        isDownloaded = isDownloaded,
        isDownloading = false,
        downloadProgress = 0f,
        isSelecting = isSelecting,
        isSelected = isSelected,
        has404Warning = false,
        personalNote = group.placeDetailAr,
        isCustomUserEntry = true,
        onPlay = onPlay,
        onDownload = {},
        onDelete = onDelete,
        onRenameCustom = onRename,
        onSelect = onSelect,
        onLongClickNote = onRename,
      )
    }
  }
}

private fun formatMmSsArabic(ms: Int): String {
  val totalSec = (ms / 1000).coerceAtLeast(0)
  val mins = totalSec / 60
  val secs = totalSec % 60
  val raw = String.format(Locale.US, "%d:%02d", mins, secs)
  return PrayerFormatters.toArabicIndicDigits(raw)
}

private fun formatBytesArabic(bytes: Long): String? {
  if (bytes <= 0L) return null
  return if (bytes >= 1024L * 1024L) {
    val mb = bytes / (1024.0 * 1024.0)
    "${PrayerFormatters.toArabicIndicDigits(String.format(Locale.US, "%.1f", mb))} م.ب"
  } else {
    val kb = (bytes / 1024L).coerceAtLeast(1L)
    "${PrayerFormatters.toArabicIndicDigits(kb.toString())} ك.ب"
  }
}

private fun findMuadhinHostActivity(context: Context): Activity? {
  var cur: Context? = context
  while (cur is ContextWrapper) {
    if (cur is Activity) return cur
    cur = cur.baseContext
  }
  return null
}
