package com.example.ui.components

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.database.ContentObserver
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.BatteryAlert
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.Mosque
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Vibration
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedIconButton
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.data.prayer.AdhanAlarmScheduler
import com.example.data.prayer.AdhanAudioChannel
import com.example.data.prayer.AdhanNotificationHelper
import com.example.data.prayer.AdhanRecordingItem
import com.example.data.prayer.AdhanSettingsState
import com.example.data.prayer.AdhanSoundRepository
import com.example.data.prayer.AdhanVolumeController
import com.example.data.prayer.AsrMadhab
import com.example.data.prayer.IqamaConfig
import com.example.data.prayer.KiwifuAdhanParser
import com.example.data.prayer.MuezzinGroup
import com.example.data.prayer.PrayerAlarmConfig
import com.example.data.prayer.PrayerAlarmMode
import com.example.data.prayer.PrayerCalculationMethod
import com.example.data.prayer.PrayerFormatters
import com.example.data.prayer.PrayerHighLatitudeRule
import com.example.data.prayer.PrayerSettingsState
import com.example.data.prayer.PrayerType
import com.example.data.prayer.buildAlarmConfigForMuezzinRecording
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PrayerSoundConfigSheet(
  prayerType: PrayerType,
  currentConfig: PrayerAlarmConfig,
  isTestPlaying: Boolean,
  audioChannel: AdhanAudioChannel = AdhanAudioChannel.MEDIA,
  muezzinNotes: Map<String, String> = emptyMap(),
  recording404Counts: Map<String, Int> = emptyMap(),
  onSaveMuezzinNote: (String, String) -> Unit = { _, _ -> },
  onRecord404Failure: (String) -> Unit = {},
  onClear404Failure: (String) -> Unit = {},
  onOpenMuadhinLibrary: (() -> Unit)? = null,
  onSaveConfig: (PrayerAlarmConfig) -> Unit,
  onApplyToAllPrayers: (PrayerAlarmConfig) -> Unit,
  onApplyMuezzinToAllWithFajr: ((MuezzinGroup, AdhanRecordingItem) -> Unit)? = null,
  onTestAdhanNow: (PrayerAlarmConfig) -> Unit,
  onStopTestAdhan: () -> Unit,
  onOpenDownloadsManager: (() -> Unit)? = null,
  onDismiss: () -> Unit,
) {
  val context = LocalContext.current
  val soundRepository = remember(context) { AdhanSoundRepository(context.applicationContext) }
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  var showMuadhinPicker by remember { mutableStateOf(false) }

  DisposableEffect(context, isTestPlaying, audioChannel) {
    val activity = findAdhanSettingsHostActivity(context)
    if (isTestPlaying && activity != null) {
      val prev = activity.volumeControlStream
      activity.volumeControlStream = AdhanVolumeController.streamTypeFor(audioChannel)
      onDispose {
        activity.volumeControlStream = prev
      }
    } else {
      onDispose {}
    }
  }

  val openDocumentLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.OpenDocument(),
  ) { pickedUri: Uri? ->
    if (pickedUri != null) {
      val displayName = soundRepository.persistReadPermissionAndResolveName(pickedUri)
      onSaveConfig(
        PrayerAlarmConfig(
          mode = PrayerAlarmMode.CUSTOM_URI,
          customUri = pickedUri.toString(),
          customDisplayName = displayName,
        ),
      )
    }
  }

  if (showMuadhinPicker) {
    MuadhinPickerSheet(
      prayerType = prayerType,
      currentConfig = currentConfig,
      muezzinNotes = muezzinNotes,
      recording404Counts = recording404Counts,
      onSaveMuezzinNote = onSaveMuezzinNote,
      onRecord404Failure = onRecord404Failure,
      onClear404Failure = onClear404Failure,
      onSelectForPrayer = { _, group, rec ->
        onSaveConfig(buildAlarmConfigForMuezzinRecording(group, rec))
      },
      onSelectForAllPrayers = { group, rec ->
        if (onApplyMuezzinToAllWithFajr != null) {
          onApplyMuezzinToAllWithFajr(group, rec)
        } else {
          val isCustomFajrOnly = rec.id.startsWith(AdhanSoundRepository.CUSTOM_ADHAN_ID_PREFIX) && rec.isFajr
          if (isCustomFajrOnly) {
            onSaveConfig(buildAlarmConfigForMuezzinRecording(group, rec))
          } else {
            onApplyToAllPrayers(buildAlarmConfigForMuezzinRecording(group, rec))
          }
        }
      },
      onOpenDownloadsManager = onOpenDownloadsManager,
      onDismiss = { showMuadhinPicker = false },
    )
    return
  }

  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = sheetState,
    containerColor = MaterialTheme.colorScheme.surface,
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .verticalScroll(rememberScrollState())
        .padding(horizontal = 16.dp)
        .padding(bottom = 28.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Icon(
          imageVector = if (currentConfig.mode == PrayerAlarmMode.SILENT) {
            Icons.AutoMirrored.Filled.VolumeOff
          } else {
            Icons.AutoMirrored.Filled.VolumeUp
          },
          contentDescription = null,
          tint = MaterialTheme.colorScheme.primary,
          modifier = Modifier.size(24.dp),
        )
        Spacer(Modifier.width(10.dp))
        Column {
          Text(
            text = "تنبيه صلاة ${prayerType.arabicName}",
            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.onSurface,
          )
          Text(
            text = "اختر نغمة التنبيه أو أوقف الصوت لهذه الصلاة",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }

      PrayerAlarmMode.entries.forEach { mode ->
        val selected = currentConfig.mode == mode
        val handleModeTap = {
          when (mode) {
            PrayerAlarmMode.MUEZZIN -> {
              if (currentConfig.muezzinId.isNullOrBlank()) {
                if (onOpenMuadhinLibrary != null) onOpenMuadhinLibrary()
                else showMuadhinPicker = true
              } else {
                onSaveConfig(currentConfig.copy(mode = PrayerAlarmMode.MUEZZIN))
              }
            }
            PrayerAlarmMode.CUSTOM_URI -> {
              if (currentConfig.customUri.isNullOrBlank() || !currentConfig.muezzinId.isNullOrBlank()) {
                openDocumentLauncher.launch(arrayOf("audio/*"))
              } else {
                onSaveConfig(currentConfig.copy(mode = PrayerAlarmMode.CUSTOM_URI))
              }
            }
            else -> onSaveConfig(currentConfig.copy(mode = mode))
          }
        }
        Surface(
          shape = RoundedCornerShape(14.dp),
          color = if (selected) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
          } else {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
          },
          modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable { handleModeTap() }
            .testTag("prayer_sound_mode_${mode.name}"),
        ) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .heightIn(min = 56.dp)
              .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            RadioButton(
              selected = selected,
              onClick = { handleModeTap() },
            )
            Spacer(Modifier.width(6.dp))
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = mode.arabicLabel,
                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface,
              )
              val sub = when {
                mode == PrayerAlarmMode.MUEZZIN &&
                  !currentConfig.muezzinId.isNullOrBlank() &&
                  !currentConfig.customDisplayName.isNullOrBlank() ->
                  "المؤذن المختار: ${currentConfig.customDisplayName}"
                mode == PrayerAlarmMode.CUSTOM_URI &&
                  currentConfig.muezzinId.isNullOrBlank() &&
                  !currentConfig.customDisplayName.isNullOrBlank() ->
                  "الملف المختار: ${currentConfig.customDisplayName}"
                else -> mode.subtitleAr
              }
              Text(
                text = sub,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
              )
            }
          }
        }
      }

      FilledTonalButton(
        onClick = {
          if (onOpenMuadhinLibrary != null) onOpenMuadhinLibrary()
          else showMuadhinPicker = true
        },
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier
          .fillMaxWidth()
          .heightIn(min = 48.dp)
          .testTag("prayer_open_muadhin_library_button"),
      ) {
        Icon(Icons.Filled.Mosque, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(
          if (currentConfig.muezzinId.isNullOrBlank()) {
            "اختيار مؤذن من مكتبة المؤذنين"
          } else {
            "تغيير المؤذن (${currentConfig.customDisplayName ?: "مؤذن"})"
          },
        )
      }

      OutlinedButton(
        onClick = { openDocumentLauncher.launch(arrayOf("audio/*")) },
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier
          .fillMaxWidth()
          .heightIn(min = 48.dp)
          .testTag("prayer_pick_custom_audio_button"),
      ) {
        Icon(Icons.Filled.AudioFile, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(
          text = if (currentConfig.customUri.isNullOrBlank() || !currentConfig.muezzinId.isNullOrBlank()) {
            "اختيار ملف أذان من الجهاز"
          } else {
            "تغيير الملف الصوتي"
          },
        )
      }

      HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))

      if (prayerType != PrayerType.SUNRISE) {
        FilledTonalButton(
          onClick = { onApplyToAllPrayers(currentConfig) },
          shape = RoundedCornerShape(12.dp),
          modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .testTag("prayer_apply_sound_all_button"),
        ) {
          Icon(Icons.Filled.DoneAll, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(Modifier.width(8.dp))
          Text("تطبيق على جميع الصلوات الخمس")
        }
      }

      Button(
        onClick = {
          if (isTestPlaying) {
            onStopTestAdhan()
          } else {
            onTestAdhanNow(currentConfig)
          }
        },
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier
          .fillMaxWidth()
          .heightIn(min = 50.dp)
          .testTag("prayer_test_adhan_button"),
      ) {
        Icon(
          imageVector = if (isTestPlaying) Icons.Filled.Stop else Icons.Filled.PlayArrow,
          contentDescription = null,
          modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.width(8.dp))
        Text(if (isTestPlaying) "إيقاف تجربة الأذان" else "تجربة الأذان الآن (١٠ ثوانٍ)")
      }
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdhanAlarmsManagementSheet(
  adhanSettings: AdhanSettingsState,
  isTestPlaying: Boolean,
  onToggleAlarmsEnabled: (Boolean) -> Unit,
  onTogglePersistentCountdown: (Boolean) -> Unit,
  onSelectPreAdhanMinutes: (Int) -> Unit = {},
  onChangeVolumePercent: (Int) -> Unit = {},
  onSelectAudioChannel: (AdhanAudioChannel) -> Unit = {},
  onToggleMinVolumeGuard: (Boolean) -> Unit = {},
  onToggleVibrate: (Boolean) -> Unit = {},
  onToggleShortAlertOnly: (Boolean) -> Unit = {},
  onSelectBackground: (path: String?, label: String?) -> Unit = { _, _ -> },
  onEditPrayerSound: (PrayerType) -> Unit,
  onOpenMuadhinLibrary: (() -> Unit)? = null,
  onSavePrayerConfig: ((PrayerType, PrayerAlarmConfig) -> Unit)? = null,
  onApplyMuezzinToAllWithFajr: ((MuezzinGroup, AdhanRecordingItem) -> Unit)? = null,
  muezzinNotes: Map<String, String> = emptyMap(),
  recording404Counts: Map<String, Int> = emptyMap(),
  onSaveMuezzinNote: (String, String) -> Unit = { _, _ -> },
  onRecord404Failure: (String) -> Unit = {},
  onClear404Failure: (String) -> Unit = {},
  onUpdateIqamaConfig: (PrayerType, IqamaConfig) -> Unit = { _, _ -> },
  onTestAdhanNow: () -> Unit,
  onStopTestAdhan: () -> Unit,
  onRepostNotification: () -> Unit = {},
  prayerSettings: PrayerSettingsState? = null,
  initialTab: Int = 0,
  onSelectMethod: (PrayerCalculationMethod) -> Unit = {},
  onResetMethodToCountryDefault: () -> Unit = {},
  onSelectMadhab: (AsrMadhab) -> Unit = {},
  onSelectHighLatitudeRule: (PrayerHighLatitudeRule) -> Unit = {},
  onAdjustMinutes: (PrayerType, Int) -> Unit = { _, _ -> },
  onResetAdjustments: () -> Unit = {},
  onOpenDownloadsManager: (() -> Unit)? = null,
  onDismiss: () -> Unit,
) {
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  var selectedTab by remember(initialTab) { mutableIntStateOf(initialTab.coerceIn(0, 1)) }
  var showInternalMuadhinSheet by remember { mutableStateOf(false) }

  if (showInternalMuadhinSheet) {
    val selectedIds = remember(adhanSettings) {
      PrayerType.entries.mapNotNull { t ->
        val cfg = adhanSettings.configFor(t)
        cfg.muezzinGroupId ?: cfg.muezzinId
      }.toSet()
    }
    MuadhinPickerSheet(
      prayerType = null,
      selectedMuezzinIds = selectedIds,
      muezzinNotes = muezzinNotes,
      recording404Counts = recording404Counts,
      onSaveMuezzinNote = onSaveMuezzinNote,
      onRecord404Failure = onRecord404Failure,
      onClear404Failure = onClear404Failure,
      onSelectForPrayer = { targetPrayer, group, rec ->
        onSavePrayerConfig?.invoke(targetPrayer, buildAlarmConfigForMuezzinRecording(group, rec))
      },
      onSelectForAllPrayers = { group, rec ->
        if (onApplyMuezzinToAllWithFajr != null) {
          onApplyMuezzinToAllWithFajr(group, rec)
        } else {
          val isCustomFajrOnly = rec.id.startsWith(AdhanSoundRepository.CUSTOM_ADHAN_ID_PREFIX) && rec.isFajr
          if (isCustomFajrOnly) {
            onSavePrayerConfig?.invoke(PrayerType.FAJR, buildAlarmConfigForMuezzinRecording(group, rec))
          } else {
            for (t in PrayerType.entries) {
              if (t == PrayerType.SUNRISE) continue
              val chosen = KiwifuAdhanParser.selectRecordingForPrayer(group, rec, t)
              onSavePrayerConfig?.invoke(t, buildAlarmConfigForMuezzinRecording(group, chosen))
            }
          }
        }
      },
      onDismiss = { showInternalMuadhinSheet = false },
      onOpenDownloadsManager = onOpenDownloadsManager,
    )
    return
  }

  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = sheetState,
    containerColor = MaterialTheme.colorScheme.surface,
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .verticalScroll(rememberScrollState())
        .padding(horizontal = 16.dp)
        .padding(bottom = 28.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Text(
        text = "المواقيت وتنبيهات الأذان",
        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
        color = MaterialTheme.colorScheme.primary,
      )

      if (prayerSettings != null) {
        PrimaryTabRow(
          selectedTabIndex = selectedTab,
          containerColor = MaterialTheme.colorScheme.surface,
        ) {
          Tab(
            selected = selectedTab == 0,
            onClick = { selectedTab = 0 },
            text = { Text("تنبيهات الأذان", maxLines = 1) },
            modifier = Modifier.testTag("adhan_sheet_tab_alarms"),
          )
          Tab(
            selected = selectedTab == 1,
            onClick = { selectedTab = 1 },
            text = { Text("الحساب والمواقيت", maxLines = 1) },
            modifier = Modifier.testTag("adhan_sheet_tab_calculation"),
          )
        }
      }

      if (prayerSettings != null && selectedTab == 1) {
        PrayerCalculationSettingsContent(
          settings = prayerSettings,
          onSelectMethod = onSelectMethod,
          onResetMethodToCountryDefault = onResetMethodToCountryDefault,
          onSelectMadhab = onSelectMadhab,
          onSelectHighLatitudeRule = onSelectHighLatitudeRule,
          onAdjustMinutes = onAdjustMinutes,
          onResetAdjustments = onResetAdjustments,
        )
      } else {
        AdhanControlsSection(
          adhanSettings = adhanSettings,
          isTestPlaying = isTestPlaying,
          onToggleAlarmsEnabled = onToggleAlarmsEnabled,
          onTogglePersistentCountdown = onTogglePersistentCountdown,
          onSelectPreAdhanMinutes = onSelectPreAdhanMinutes,
          onChangeVolumePercent = onChangeVolumePercent,
          onSelectAudioChannel = onSelectAudioChannel,
          onToggleMinVolumeGuard = onToggleMinVolumeGuard,
          onToggleVibrate = onToggleVibrate,
          onToggleShortAlertOnly = onToggleShortAlertOnly,
          onSelectBackground = onSelectBackground,
          onEditPrayerSound = onEditPrayerSound,
          onOpenMuadhinLibrary = {
            if (onOpenMuadhinLibrary != null) onOpenMuadhinLibrary()
            else showInternalMuadhinSheet = true
          },
          onUpdateIqamaConfig = onUpdateIqamaConfig,
          onTestAdhanNow = onTestAdhanNow,
          onStopTestAdhan = onStopTestAdhan,
          onRepostNotification = onRepostNotification,
          onOpenDownloadsManager = onOpenDownloadsManager,
        )
      }
    }
  }
}

@Composable
fun AdhanControlsSection(
  adhanSettings: AdhanSettingsState,
  isTestPlaying: Boolean,
  onToggleAlarmsEnabled: (Boolean) -> Unit,
  onTogglePersistentCountdown: (Boolean) -> Unit,
  onSelectPreAdhanMinutes: (Int) -> Unit = {},
  onChangeVolumePercent: (Int) -> Unit = {},
  onSelectAudioChannel: (AdhanAudioChannel) -> Unit = {},
  onToggleMinVolumeGuard: (Boolean) -> Unit = {},
  onToggleVibrate: (Boolean) -> Unit = {},
  onToggleShortAlertOnly: (Boolean) -> Unit = {},
  onSelectBackground: (path: String?, label: String?) -> Unit = { _, _ -> },
  onEditPrayerSound: (PrayerType) -> Unit,
  onOpenMuadhinLibrary: () -> Unit = {},
  onUpdateIqamaConfig: (PrayerType, IqamaConfig) -> Unit = { _, _ -> },
  onTestAdhanNow: () -> Unit,
  onStopTestAdhan: () -> Unit,
  onRepostNotification: () -> Unit = {},
  onOpenDownloadsManager: (() -> Unit)? = null,
) {
  val context = LocalContext.current
  val soundRepository = remember(context) { AdhanSoundRepository(context.applicationContext) }
  var refreshTick by remember { mutableIntStateOf(0) }
  var volumeTick by remember { mutableIntStateOf(0) }
  var showBgPicker by remember { mutableStateOf(false) }
  var pendingIqamaSoundPrayer by remember { mutableStateOf<PrayerType?>(null) }
  val lifecycleOwner = LocalLifecycleOwner.current

  DisposableEffect(lifecycleOwner) {
    val observer = LifecycleEventObserver { _, event ->
      if (event == Lifecycle.Event.ON_RESUME) {
        refreshTick++
        volumeTick++
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose {
      lifecycleOwner.lifecycle.removeObserver(observer)
    }
  }

  DisposableEffect(context) {
    val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
      override fun onChange(selfChange: Boolean) {
        volumeTick++
      }
    }
    runCatching {
      context.contentResolver.registerContentObserver(
        Settings.System.CONTENT_URI,
        true,
        observer,
      )
    }
    onDispose {
      runCatching { context.contentResolver.unregisterContentObserver(observer) }
    }
  }

  DisposableEffect(context, isTestPlaying, adhanSettings.audioChannel) {
    val activity = findAdhanSettingsHostActivity(context)
    if (isTestPlaying && activity != null) {
      val prev = activity.volumeControlStream
      activity.volumeControlStream = AdhanVolumeController.streamTypeFor(adhanSettings.audioChannel)
      onDispose {
        activity.volumeControlStream = prev
      }
    } else {
      onDispose {}
    }
  }

  val mediaVolumeSnapshot = remember(context, volumeTick) {
    AdhanVolumeController.readStreamVolumeSnapshot(context, AdhanAudioChannel.MEDIA)
  }

  val notifPermissionLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.RequestPermission(),
  ) {
    refreshTick++
  }

  val iqamaAudioLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.OpenDocument(),
  ) { pickedUri: Uri? ->
    val targetPrayer = pendingIqamaSoundPrayer
    pendingIqamaSoundPrayer = null
    if (pickedUri != null && targetPrayer != null) {
      val name = soundRepository.persistReadPermissionAndResolveName(pickedUri)
      val currentIqama = adhanSettings.iqamaFor(targetPrayer)
      onUpdateIqamaConfig(
        targetPrayer,
        currentIqama.copy(
          enabled = true,
          customUri = pickedUri.toString(),
          customDisplayName = name,
        ),
      )
    }
  }

  val statusSnapshot = remember(context, refreshTick) {
    readDeviceAlarmHealth(context)
  }

  Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
    MissingPermissionsCard()

    // Master Adhan Alarms toggle
    Surface(
      shape = RoundedCornerShape(14.dp),
      color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
      modifier = Modifier.fillMaxWidth(),
    ) {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 14.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = "تفعيل منبهات الأذان",
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.onSurface,
          )
          Text(
            text = "جدولة تنبيهات دخول وقت الصلاة دون اتصال (٤٨ ساعة قادمة)",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        Spacer(Modifier.width(8.dp))
        Switch(
          checked = adhanSettings.alarmsEnabled,
          onCheckedChange = onToggleAlarmsEnabled,
          modifier = Modifier.testTag("adhan_master_switch"),
        )
      }
    }

    // Persistent Countdown Notification toggle
    Surface(
      shape = RoundedCornerShape(14.dp),
      color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
      modifier = Modifier.fillMaxWidth(),
    ) {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 14.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = "إشعار المواقيت الدائم",
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.onSurface,
          )
          Text(
            text = "إشعار صامت ومستمر يظهر الصلاة القادمة والعد التنازلي",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        Spacer(Modifier.width(8.dp))
        Switch(
          checked = adhanSettings.persistentCountdownEnabled,
          onCheckedChange = onTogglePersistentCountdown,
          modifier = Modifier.testTag("adhan_persistent_notif_switch"),
        )
      }
    }

    // Diagnostics / Status Block for Persistent Countdown Notification
    val notifPermissionGranted = remember(context, refreshTick) {
      AdhanNotificationHelper.isPermissionGranted(context)
    }
    val countdownChannelEnabled = remember(context, refreshTick) {
      AdhanNotificationHelper.isChannelEnabled(context)
    }
    val lastNotifPostMs = AdhanNotificationHelper.lastPostTimeMs

    Surface(
      shape = RoundedCornerShape(14.dp),
      color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.40f),
      modifier = Modifier.fillMaxWidth(),
    ) {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Text(
          text = "حالة إشعار المواقيت الدائم",
          style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
          color = MaterialTheme.colorScheme.onSurface,
        )

        // Permission status row
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = "إذن الإشعارات:",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
              imageVector = if (notifPermissionGranted) Icons.Default.CheckCircle else Icons.Default.Cancel,
              contentDescription = null,
              tint = if (notifPermissionGranted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
              modifier = Modifier.size(16.dp),
            )
            Spacer(Modifier.width(4.dp))
            Text(
              text = if (notifPermissionGranted) "ممنوح" else "معطّل",
              style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold),
              color = if (notifPermissionGranted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
            )
          }
        }

        // Channel enabled row
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = "قناة الإشعار في النظام:",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
              imageVector = if (countdownChannelEnabled) Icons.Default.CheckCircle else Icons.Default.Cancel,
              contentDescription = null,
              tint = if (countdownChannelEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
              modifier = Modifier.size(16.dp),
            )
            Spacer(Modifier.width(4.dp))
            Text(
              text = if (countdownChannelEnabled) "مفعّلة" else "معطّلة",
              style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold),
              color = if (countdownChannelEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
            )
          }
        }

        // Last post time row
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = "آخر ظهور للإشعار:",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          Text(
            text = if (lastNotifPostMs > 0L) {
              PrayerFormatters.formatTime12hArabic(lastNotifPostMs, java.util.TimeZone.getDefault().id)
            } else {
              "لم يُنشر بعد"
            },
            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
            color = MaterialTheme.colorScheme.onSurface,
          )
        }

        Spacer(Modifier.height(2.dp))

        // Action Buttons: Repost + Open Channel Settings
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          OutlinedButton(
            onClick = {
              onRepostNotification()
              refreshTick++
            },
            modifier = Modifier
              .weight(1f)
              .heightIn(min = 44.dp)
              .testTag("adhan_repost_notification_button"),
            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
          ) {
            Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text("إعادة إظهار الإشعار", style = MaterialTheme.typography.labelMedium)
          }

          if (!countdownChannelEnabled) {
            Button(
              onClick = {
                val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                  Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS).apply {
                    putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                    putExtra(Settings.EXTRA_CHANNEL_ID, AdhanNotificationHelper.CHANNEL_PRAYER_COUNTDOWN)
                  }
                } else {
                  Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                    putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                  }
                }
                context.startActivity(intent)
              },
              modifier = Modifier
                .weight(1f)
                .heightIn(min = 44.dp)
                .testTag("adhan_open_channel_settings_button"),
              colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.error,
              ),
              contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
            ) {
              Text("فتح إعدادات القناة", style = MaterialTheme.typography.labelMedium)
            }
          } else if (!notifPermissionGranted && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Button(
              onClick = {
                notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
              },
              modifier = Modifier
                .weight(1f)
                .heightIn(min = 44.dp)
                .testTag("adhan_grant_notif_permission_button"),
              contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
            ) {
              Text("منح الإذن", style = MaterialTheme.typography.labelMedium)
            }
          }
        }
      }
    }

    // Pre-Adhan Reminder selector
    Surface(
      shape = RoundedCornerShape(14.dp),
      color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.50f),
      modifier = Modifier.fillMaxWidth(),
    ) {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Text(
          text = "تنبيه قبل الأذان",
          style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
          color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
          text = "إشعار تذكيري قبل دخول وقت الصلاة المفعّل منبهها",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        val preOptions = remember { listOf(0, 5, 10, 15, 20, 30) }
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          preOptions.forEach { mins ->
            val label = if (mins == 0) "إيقاف" else "${PrayerFormatters.toArabicIndicDigits(mins)} د"
            FilterChip(
              selected = adhanSettings.preAdhanMinutes == mins,
              onClick = { onSelectPreAdhanMinutes(mins) },
              label = { Text(label) },
              modifier = Modifier
                .heightIn(min = 48.dp)
                .testTag("adhan_pre_alert_$mins"),
            )
          }
        }
      }
    }

    // Adhan Volume slider + Vibrate toggle
    var sliderVolume by remember(adhanSettings.adhanVolumePercent) {
      mutableIntStateOf(adhanSettings.adhanVolumePercent.coerceIn(10, 100))
    }
    Surface(
      shape = RoundedCornerShape(14.dp),
      color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.50f),
      modifier = Modifier.fillMaxWidth(),
    ) {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
              imageVector = Icons.AutoMirrored.Filled.VolumeUp,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.primary,
              modifier = Modifier.size(20.dp),
            )
            Spacer(Modifier.width(8.dp))
            Text(
              text = "مستوى صوت الأذان",
              style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
              color = MaterialTheme.colorScheme.onSurface,
            )
          }
          Text(
            text = "${PrayerFormatters.toArabicIndicDigits(sliderVolume)}٪",
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.primary,
          )
        }
        Slider(
          value = sliderVolume / 100f,
          onValueChange = { fraction ->
            sliderVolume = (fraction * 100f).roundToInt().coerceIn(10, 100)
          },
          onValueChangeFinished = {
            onChangeVolumePercent(sliderVolume)
          },
          valueRange = 0.1f..1.0f,
          modifier = Modifier
            .fillMaxWidth()
            .testTag("adhan_volume_slider"),
        )

        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))

        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
          Text(
            text = "قناة صوت الأذان",
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.onSurface,
          )
          Text(
            text = adhanSettings.audioChannel.subtitleAr,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            FilterChip(
              selected = adhanSettings.audioChannel == AdhanAudioChannel.MEDIA,
              onClick = { onSelectAudioChannel(AdhanAudioChannel.MEDIA) },
              label = { Text("${AdhanAudioChannel.MEDIA.arabicLabel} (افتراضي)") },
              modifier = Modifier
                .weight(1f)
                .heightIn(min = 48.dp)
                .testTag("adhan_channel_media_chip"),
            )
            FilterChip(
              selected = adhanSettings.audioChannel == AdhanAudioChannel.ALARM,
              onClick = { onSelectAudioChannel(AdhanAudioChannel.ALARM) },
              label = { Text(AdhanAudioChannel.ALARM.arabicLabel) },
              modifier = Modifier
                .weight(1f)
                .heightIn(min = 48.dp)
                .testTag("adhan_channel_alarm_chip"),
            )
          }

          if (adhanSettings.audioChannel == AdhanAudioChannel.MEDIA && mediaVolumeSnapshot.isZero) {
            Surface(
              shape = RoundedCornerShape(10.dp),
              color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.72f),
              modifier = Modifier
                .fillMaxWidth()
                .testTag("adhan_media_zero_volume_warning"),
            ) {
              Row(
                modifier = Modifier
                  .fillMaxWidth()
                  .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
              ) {
                Row(
                  modifier = Modifier.weight(1f),
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  Icon(
                    imageVector = Icons.AutoMirrored.Filled.VolumeOff,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(18.dp),
                  )
                  Spacer(Modifier.width(8.dp))
                  Text(
                    text = if (adhanSettings.minVolumeGuardEnabled) {
                      "صوت الوسائط في الجهاز حالياً ٠٪ — سيتم رفعه تلقائياً عند الأذان."
                    } else {
                      "تحذير: صوت الوسائط في الجهاز مكتوم (٠٪) ولن يُسمع الأذان."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                  )
                }
                Spacer(Modifier.width(6.dp))
                TextButton(
                  onClick = {
                    AdhanVolumeController.adjustStreamVolume(
                      context = context,
                      channel = AdhanAudioChannel.MEDIA,
                      direction = AudioManager.ADJUST_RAISE,
                      showUi = true,
                    )
                    volumeTick++
                  },
                  modifier = Modifier.minimumInteractiveComponentSize(),
                ) {
                  Text("رفع")
                }
              }
            }
          }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = "حد أدنى لصوت الأذان",
              style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
              color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
              text = "يرفع صوت القناة تلقائياً إلى ٤٠٪ على الأقل عند بدء الأذان إذا كان مكتوماً",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          Spacer(Modifier.width(8.dp))
          Switch(
            checked = adhanSettings.minVolumeGuardEnabled,
            onCheckedChange = onToggleMinVolumeGuard,
            modifier = Modifier.testTag("adhan_min_volume_guard_switch"),
          )
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.weight(1f),
          ) {
            Icon(
              imageVector = Icons.Filled.Vibration,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.primary,
              modifier = Modifier.size(20.dp),
            )
            Spacer(Modifier.width(8.dp))
            Column {
              Text(
                text = "الاهتزاز مع الأذان",
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurface,
              )
              Text(
                text = "تشغيل نمط اهتزاز هادئ عند بدء الأذان",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }
          Spacer(Modifier.width(8.dp))
          Switch(
            checked = adhanSettings.vibrateOnAdhan,
            onCheckedChange = onToggleVibrate,
            modifier = Modifier.testTag("adhan_vibrate_switch"),
          )
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))

        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
          Text(
            text = "مدة تشغيل الأذان",
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.onSurface,
          )
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            FilterChip(
              selected = !adhanSettings.shortAlertOnly,
              onClick = { onToggleShortAlertOnly(false) },
              label = { Text("أذان كامل") },
              modifier = Modifier
                .weight(1f)
                .heightIn(min = 48.dp)
                .testTag("adhan_length_full_chip"),
            )
            FilterChip(
              selected = adhanSettings.shortAlertOnly,
              onClick = { onToggleShortAlertOnly(true) },
              label = { Text("تنبيه قصير فقط") },
              modifier = Modifier
                .weight(1f)
                .heightIn(min = 48.dp)
                .testTag("adhan_length_short_chip"),
            )
          }
        }
      }
    }

    // Clear Muezzins button in Settings > Adhan
    FilledTonalButton(
      onClick = onOpenMuadhinLibrary,
      shape = RoundedCornerShape(14.dp),
      modifier = Modifier
        .fillMaxWidth()
        .heightIn(min = 52.dp)
        .testTag("adhan_settings_open_muadhins_button"),
    ) {
      Icon(Icons.Filled.Mosque, contentDescription = null, modifier = Modifier.size(20.dp))
      Spacer(Modifier.width(8.dp))
      Text(
        text = "المؤذنون (استماع وتحميل)",
        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
      )
    }

    // Adhan screen background picker row
    Surface(
      shape = RoundedCornerShape(14.dp),
      color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
      modifier = Modifier
        .fillMaxWidth()
        .clip(RoundedCornerShape(14.dp))
        .clickable { showBgPicker = true }
        .testTag("adhan_background_picker_row"),
    ) {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .heightIn(min = 56.dp)
          .padding(horizontal = 14.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = "خلفية شاشة الأذان",
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.onSurface,
          )
          Text(
            text = adhanSettings.backgroundLabel?.takeIf { it.isNotBlank() } ?: "خلفية قبسات الافتراضية",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.primary,
          )
        }
        Spacer(Modifier.width(8.dp))
        Text(
          text = "تغيير",
          style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
          color = MaterialTheme.colorScheme.primary,
        )
      }
    }

    // 10s Test Adhan button
    Button(
      onClick = {
        if (isTestPlaying) onStopTestAdhan() else onTestAdhanNow()
      },
      shape = RoundedCornerShape(12.dp),
      modifier = Modifier
        .fillMaxWidth()
        .heightIn(min = 50.dp)
        .testTag("adhan_settings_test_button"),
    ) {
      Icon(
        imageVector = if (isTestPlaying) Icons.Filled.Stop else Icons.Filled.NotificationsActive,
        contentDescription = null,
        modifier = Modifier.size(20.dp),
      )
      Spacer(Modifier.width(8.dp))
      Text(if (isTestPlaying) "إيقاف التجربة الآن" else "تجربة الأذان الآن")
    }

    // Per-prayer summary rows
    Text(
      text = "صوت التنبيه لكل صلاة",
      style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
      color = MaterialTheme.colorScheme.primary,
    )
    PrayerType.entries.forEach { prayerType ->
      val cfg = adhanSettings.configFor(prayerType)
      val audible = adhanSettings.alarmsEnabled && cfg.mode != PrayerAlarmMode.SILENT
      Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.32f),
        modifier = Modifier
          .fillMaxWidth()
          .clip(RoundedCornerShape(12.dp))
          .clickable { onEditPrayerSound(prayerType) }
          .testTag("adhan_prayer_config_row_${prayerType.key}"),
      ) {
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .padding(horizontal = 12.dp, vertical = 8.dp),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
              imageVector = if (audible) {
                Icons.AutoMirrored.Filled.VolumeUp
              } else {
                Icons.AutoMirrored.Filled.VolumeOff
              },
              contentDescription = null,
              tint = if (audible) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.size(20.dp),
            )
            Spacer(Modifier.width(10.dp))
            Text(
              text = prayerType.arabicName,
              style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
              color = MaterialTheme.colorScheme.onSurface,
            )
          }
          Text(
            text = cfg.summaryLabelAr(),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }
    }

    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))

    // Optional Iqama alerts per prayer (5 fard prayers, no built-in iqama audio)
    Text(
      text = "إقامة الصلاة (اختياري)",
      style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
      color = MaterialTheme.colorScheme.primary,
    )
    Text(
      text = "تنبيه بعد الأذان بالدقائق لكل صلاة، مع إمكانية اختيار ملف صوتي من جهازك",
      style = MaterialTheme.typography.bodySmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    PrayerType.entries.filter { it != PrayerType.SUNRISE }.forEach { prayerType ->
      val iqama = adhanSettings.iqamaFor(prayerType)
      Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.34f),
        modifier = Modifier
          .fillMaxWidth()
          .testTag("adhan_iqama_card_${prayerType.key}"),
      ) {
        Column(
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp),
          verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = "إقامة ${prayerType.arabicName}",
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface,
              )
              Text(
                text = if (iqama.enabled) {
                  "بعد الأذان بـ ${PrayerFormatters.toArabicIndicDigits(iqama.delayMinutes)} دقيقة"
                } else {
                  "متوقفة (الافتراضي ${PrayerFormatters.toArabicIndicDigits(iqama.delayMinutes)} د)"
                },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            Switch(
              checked = iqama.enabled,
              onCheckedChange = { enabled ->
                onUpdateIqamaConfig(prayerType, iqama.copy(enabled = enabled))
              },
              modifier = Modifier.testTag("adhan_iqama_switch_${prayerType.key}"),
            )
          }

          if (iqama.enabled) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Text(
                text = "المدة بعد الأذان:",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
              Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedIconButton(
                  onClick = {
                    val nextDelay = (iqama.delayMinutes - 1).coerceIn(1, 90)
                    onUpdateIqamaConfig(prayerType, iqama.copy(delayMinutes = nextDelay))
                  },
                  enabled = iqama.delayMinutes > 1,
                  modifier = Modifier
                    .size(48.dp)
                    .testTag("adhan_iqama_minus_${prayerType.key}"),
                ) {
                  Icon(
                    imageVector = Icons.Filled.Remove,
                    contentDescription = "إنقاص دقيقة",
                    modifier = Modifier.size(18.dp),
                  )
                }
                Spacer(Modifier.width(6.dp))
                Text(
                  text = "${PrayerFormatters.toArabicIndicDigits(iqama.delayMinutes)} د",
                  style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                  color = MaterialTheme.colorScheme.primary,
                )
                Spacer(Modifier.width(6.dp))
                OutlinedIconButton(
                  onClick = {
                    val nextDelay = (iqama.delayMinutes + 1).coerceIn(1, 90)
                    onUpdateIqamaConfig(prayerType, iqama.copy(delayMinutes = nextDelay))
                  },
                  enabled = iqama.delayMinutes < 90,
                  modifier = Modifier
                    .size(48.dp)
                    .testTag("adhan_iqama_plus_${prayerType.key}"),
                ) {
                  Icon(
                    imageVector = Icons.Filled.Add,
                    contentDescription = "زيادة دقيقة",
                    modifier = Modifier.size(18.dp),
                  )
                }
              }
            }

            Row(
              modifier = Modifier.fillMaxWidth(),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              OutlinedButton(
                onClick = {
                  pendingIqamaSoundPrayer = prayerType
                  iqamaAudioLauncher.launch(arrayOf("audio/*"))
                },
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                  .weight(1f)
                  .heightIn(min = 48.dp)
                  .testTag("adhan_iqama_pick_audio_${prayerType.key}"),
              ) {
                Icon(Icons.Filled.AudioFile, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(
                  text = iqama.customDisplayName?.takeIf { it.isNotBlank() && !iqama.customUri.isNullOrBlank() }
                    ?: "صوت من الجهاز (اختياري)",
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
              }
              if (!iqama.customUri.isNullOrBlank()) {
                Spacer(Modifier.width(6.dp))
                TextButton(
                  onClick = {
                    onUpdateIqamaConfig(
                      prayerType,
                      iqama.copy(customUri = null, customDisplayName = null),
                    )
                  },
                  modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("adhan_iqama_clear_audio_${prayerType.key}"),
                ) {
                  Icon(
                    imageVector = Icons.Filled.DeleteOutline,
                    contentDescription = "إزالة صوت الإقامة",
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(18.dp),
                  )
                }
              }
            }
          }
        }
      }
    }

    // Permissions & Battery Health Card
    DeviceAlarmReadinessCard(
      status = statusSnapshot,
      onRequestNotifications = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
          notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
          openAppNotificationSettings(context)
        }
      },
      onOpenNotificationSettings = { openAppNotificationSettings(context) },
      onOpenExactAlarmSettings = { openExactAlarmSettings(context) },
      onOpenFullScreenIntentSettings = { openFullScreenIntentSettings(context) },
      onOpenBatterySettings = { openBatteryOptimizationSettings(context) },
      onOpenAppDetails = { openAppDetailsSettings(context) },
    )
  }

  if (showBgPicker) {
    AdhanBackgroundPickerSheet(
      currentPath = adhanSettings.backgroundImagePath,
      currentLabel = adhanSettings.backgroundLabel,
      onSelectBackground = onSelectBackground,
      onOpenDownloadsManager = onOpenDownloadsManager,
      onDismiss = { showBgPicker = false },
    )
  }
}

private data class DeviceAlarmHealthStatus(
  val notificationsAllowed: Boolean,
  val exactAlarmsAllowed: Boolean,
  val fullScreenIntentAllowed: Boolean,
  val ignoringBatteryOptimizations: Boolean,
)

private fun readDeviceAlarmHealth(context: Context): DeviceAlarmHealthStatus {
  val pm = context.getSystemService(PowerManager::class.java)
  val ignoringBattery = if (pm != null) {
    runCatching { pm.isIgnoringBatteryOptimizations(context.packageName) }.getOrDefault(false)
  } else {
    false
  }
  return DeviceAlarmHealthStatus(
    notificationsAllowed = AdhanNotificationHelper.canPostNotifications(context),
    exactAlarmsAllowed = AdhanAlarmScheduler.canScheduleExactAlarmsCompat(context),
    fullScreenIntentAllowed = AdhanNotificationHelper.canUseFullScreenIntentCompat(context),
    ignoringBatteryOptimizations = ignoringBattery,
  )
}

@Composable
private fun DeviceAlarmReadinessCard(
  status: DeviceAlarmHealthStatus,
  onRequestNotifications: () -> Unit,
  onOpenNotificationSettings: () -> Unit,
  onOpenExactAlarmSettings: () -> Unit,
  onOpenFullScreenIntentSettings: () -> Unit,
  onOpenBatterySettings: () -> Unit,
  onOpenAppDetails: () -> Unit,
) {
  Surface(
    shape = RoundedCornerShape(16.dp),
    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.30f)),
    modifier = Modifier
      .fillMaxWidth()
      .testTag("adhan_device_health_card"),
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(14.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
          imageVector = Icons.Filled.PhoneAndroid,
          contentDescription = null,
          tint = MaterialTheme.colorScheme.primary,
          modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.width(8.dp))
        Text(
          text = "جاهزية المنبهات والبطارية",
          style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
          color = MaterialTheme.colorScheme.primary,
        )
      }

      ReadinessRow(
        icon = Icons.Filled.Notifications,
        title = "إذن الإشعارات",
        ok = status.notificationsAllowed,
        okText = "مفعّل",
        issueText = "مطلوب لإظهار الأذان والإشعار الدائم",
        actionLabel = "تفعيل",
        onAction = {
          if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            onRequestNotifications()
          } else {
            onOpenNotificationSettings()
          }
        },
      )

      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        ReadinessRow(
          icon = Icons.Filled.Alarm,
          title = "المنبهات الدقيقة (Exact Alarms)",
          ok = status.exactAlarmsAllowed,
          okText = "مسموح",
          issueText = "يرجى السماح لضبط الأذان في الدقيقة المحددة",
          actionLabel = "ضبط",
          onAction = onOpenExactAlarmSettings,
        )
      }

      if (Build.VERSION.SDK_INT >= 34) {
        ReadinessRow(
          icon = Icons.Filled.NotificationsActive,
          title = "ظهور الأذان على شاشة القفل",
          ok = status.fullScreenIntentAllowed,
          okText = "مسموح",
          issueText = "اسمح بملء الشاشة لظهور تنبيه الأذان عند القفل",
          actionLabel = "إذن",
          onAction = onOpenFullScreenIntentSettings,
        )
      }

      ReadinessRow(
        icon = Icons.Filled.BatteryAlert,
        title = "استثناء تحسين البطارية",
        ok = status.ignoringBatteryOptimizations,
        okText = "غير مقيّد",
        issueText = "اجعل البطارية «غير مقيدة» لمنع إيقاف المنبه",
        actionLabel = "البطارية",
        onAction = onOpenBatterySettings,
      )

      Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Column(
          modifier = Modifier.padding(10.dp),
          verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          Text(
            text = "تنبيه لأجهزة سامسونج (Galaxy):",
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.primary,
          )
          Text(
            text = "افتح الضبط ← البطارية ← حدود استخدام الخلفية ← التطبيقات غير الموضوعة في السكون، ثم أضف تطبيق «قبسات» لضمان عمل الأذان دائماً.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
          )
          OutlinedButton(
            onClick = onOpenAppDetails,
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier
              .fillMaxWidth()
              .heightIn(min = 48.dp)
              .testTag("adhan_open_app_details_button"),
          ) {
            Text("فتح معلومات التطبيق (البطارية والإشعارات)")
          }
        }
      }
    }
  }
}

@Composable
private fun ReadinessRow(
  icon: androidx.compose.ui.graphics.vector.ImageVector,
  title: String,
  ok: Boolean,
  okText: String,
  issueText: String,
  actionLabel: String,
  onAction: () -> Unit,
) {
  Row(
    modifier = Modifier.fillMaxWidth(),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.SpaceBetween,
  ) {
    Row(
      modifier = Modifier.weight(1f),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Icon(
        imageVector = if (ok) Icons.Filled.CheckCircle else Icons.Filled.WarningAmber,
        contentDescription = null,
        tint = if (ok) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
        modifier = Modifier.size(18.dp),
      )
      Spacer(Modifier.width(8.dp))
      Column {
        Text(
          text = title,
          style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
          color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
          text = if (ok) okText else issueText,
          style = MaterialTheme.typography.labelSmall,
          color = if (ok) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }
    if (!ok) {
      Spacer(Modifier.width(8.dp))
      FilledTonalButton(
        onClick = onAction,
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier.heightIn(min = 48.dp),
      ) {
        Text(actionLabel)
      }
    }
  }
}

private fun openAppNotificationSettings(context: Context) {
  val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
    Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
      putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
    }
  } else {
    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
      data = Uri.parse("package:${context.packageName}")
    }
  }
  runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}

private fun openExactAlarmSettings(context: Context) {
  val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
    Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).apply {
      data = Uri.parse("package:${context.packageName}")
    }
  } else {
    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
      data = Uri.parse("package:${context.packageName}")
    }
  }
  runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    .onFailure { openAppDetailsSettings(context) }
}

private fun openFullScreenIntentSettings(context: Context) {
  val intent = if (Build.VERSION.SDK_INT >= 34) {
    Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT).apply {
      data = Uri.parse("package:${context.packageName}")
    }
  } else {
    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
      data = Uri.parse("package:${context.packageName}")
    }
  }
  runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    .onFailure { openAppDetailsSettings(context) }
}

private fun openBatteryOptimizationSettings(context: Context) {
  val intent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
  runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    .onFailure { openAppDetailsSettings(context) }
}

private fun openAppDetailsSettings(context: Context) {
  val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
    data = Uri.parse("package:${context.packageName}")
  }
  runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}

private tailrec fun findAdhanSettingsHostActivity(context: Context): Activity? {
  return when (context) {
    is Activity -> context
    is ContextWrapper -> findAdhanSettingsHostActivity(context.baseContext)
    else -> null
  }
}
