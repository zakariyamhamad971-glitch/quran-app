package com.example.data.prayer

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import androidx.compose.runtime.Immutable
import kotlin.math.ceil
import kotlin.math.roundToInt
import org.json.JSONObject

enum class AdhanAudioChannel(val arabicLabel: String, val subtitleAr: String) {
  MEDIA(
    arabicLabel = "الوسائط",
    subtitleAr = "الافتراضي — يتيح التحكم بصوت الأذان من أزرار الصوت أثناء التشغيل",
  ),
  ALARM(
    arabicLabel = "المنبّه",
    subtitleAr = "يعمل عبر قناة المنبّه المستقلة عن صوت الوسائط",
  );

  companion object {
    fun fromKey(raw: String?): AdhanAudioChannel =
      entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: MEDIA
  }
}

@Immutable
data class StreamVolumeSnapshot(
  val currentVolume: Int = 0,
  val maxVolume: Int = 1,
) {
  val percent: Int
    get() = AdhanVolumeController.volumePercent(currentVolume, maxVolume)
  val isZero: Boolean
    get() = currentVolume <= 0
}

object AdhanVolumeController {
  const val MIN_ADHAN_VOLUME_RATIO = 0.40f

  fun streamTypeFor(channel: AdhanAudioChannel): Int = when (channel) {
    AdhanAudioChannel.MEDIA -> AudioManager.STREAM_MUSIC
    AdhanAudioChannel.ALARM -> AudioManager.STREAM_ALARM
  }

  fun audioUsageFor(channel: AdhanAudioChannel): Int = when (channel) {
    AdhanAudioChannel.MEDIA -> AudioAttributes.USAGE_MEDIA
    AdhanAudioChannel.ALARM -> AudioAttributes.USAGE_ALARM
  }

  fun computeMinimumGuardTargetVolume(
    currentVolume: Int,
    maxVolume: Int,
    minRatio: Float = MIN_ADHAN_VOLUME_RATIO,
  ): Int? {
    if (maxVolume <= 0) return null
    val exactPercent = (minRatio * 100f).roundToInt().coerceIn(1, 100)
    val threshold = ceil((maxVolume * exactPercent) / 100.0).toInt().coerceIn(1, maxVolume)
    return if (currentVolume < threshold) threshold else null
  }

  fun volumePercent(currentVolume: Int, maxVolume: Int): Int {
    if (maxVolume <= 0) return 0
    return ((currentVolume.coerceIn(0, maxVolume) * 100f) / maxVolume.toFloat())
      .roundToInt()
      .coerceIn(0, 100)
  }

  fun readStreamVolumeSnapshot(
    context: Context,
    channel: AdhanAudioChannel,
  ): StreamVolumeSnapshot {
    return runCatching {
      val am = context.getSystemService(AudioManager::class.java) ?: return StreamVolumeSnapshot()
      val stream = streamTypeFor(channel)
      val cur = am.getStreamVolume(stream)
      val max = am.getStreamMaxVolume(stream).coerceAtLeast(1)
      StreamVolumeSnapshot(currentVolume = cur, maxVolume = max)
    }.getOrDefault(StreamVolumeSnapshot())
  }

  fun ensureMinimumStreamVolumeIfNeeded(
    context: Context,
    channel: AdhanAudioChannel,
    guardEnabled: Boolean,
  ): Boolean {
    if (!guardEnabled) return false
    return runCatching {
      val am = context.getSystemService(AudioManager::class.java) ?: return@runCatching false
      val stream = streamTypeFor(channel)
      val current = am.getStreamVolume(stream)
      val max = am.getStreamMaxVolume(stream)
      val target = computeMinimumGuardTargetVolume(current, max) ?: return@runCatching false
      am.setStreamVolume(stream, target, 0)
      true
    }.getOrDefault(false)
  }

  fun adjustStreamVolume(
    context: Context,
    channel: AdhanAudioChannel,
    direction: Int,
    showUi: Boolean = false,
  ): Boolean {
    return runCatching {
      val am = context.getSystemService(AudioManager::class.java) ?: return@runCatching false
      val stream = streamTypeFor(channel)
      val flags = if (showUi) AudioManager.FLAG_SHOW_UI else 0
      am.adjustStreamVolume(stream, direction, flags)
      true
    }.getOrDefault(false)
  }
}

enum class PrayerAlarmMode(val arabicLabel: String, val subtitleAr: String) {
  SILENT(
    arabicLabel = "صامت",
    subtitleAr = "إيقاف التنبيه الصوتي لهذه الصلاة",
  ),
  SYSTEM_DEFAULT(
    arabicLabel = "نغمة النظام الافتراضية",
    subtitleAr = "استخدام صوت المنبه الافتراضي للجهاز",
  ),
  MUEZZIN(
    arabicLabel = "مؤذن معتمد",
    subtitleAr = "اختيار مؤذن من مكتبة المؤذنين (بث وتنزيل)",
  ),
  CUSTOM_URI(
    arabicLabel = "ملف صوتي من الجهاز",
    subtitleAr = "اختيار ملف أذان أو تنبيه محفوظ على جهازك",
  ),
}

@Immutable
data class PrayerAlarmConfig(
  val mode: PrayerAlarmMode = PrayerAlarmMode.SYSTEM_DEFAULT,
  val customUri: String? = null,
  val customDisplayName: String? = null,
  val muezzinId: String? = null,
  val muezzinGroupId: String? = null,
  val recordingFileName: String? = null,
  val recordingSizeBytes: Long = 0L,
) {
  fun summaryLabelAr(): String = when (mode) {
    PrayerAlarmMode.SILENT -> "صامت"
    PrayerAlarmMode.SYSTEM_DEFAULT -> "نغمة النظام"
    PrayerAlarmMode.MUEZZIN -> customDisplayName?.takeIf { it.isNotBlank() } ?: "مؤذن معتمد"
    PrayerAlarmMode.CUSTOM_URI -> customDisplayName?.takeIf { it.isNotBlank() } ?: "ملف مخصص"
  }
}

@Immutable
data class IqamaConfig(
  val enabled: Boolean = false,
  val delayMinutes: Int = 15,
  val customUri: String? = null,
  val customDisplayName: String? = null,
)

@Immutable
data class AdhanSettingsState(
  val alarmsEnabled: Boolean = true,
  val persistentCountdownEnabled: Boolean = true,
  val preAdhanMinutes: Int = 0,
  val adhanVolumePercent: Int = 100,
  val audioChannel: AdhanAudioChannel = AdhanAudioChannel.MEDIA,
  val minVolumeGuardEnabled: Boolean = true,
  val vibrateOnAdhan: Boolean = true,
  val shortAlertOnly: Boolean = false,
  val backgroundImagePath: String? = null,
  val backgroundLabel: String? = null,
  val perPrayerConfig: Map<PrayerType, PrayerAlarmConfig> = defaultPerPrayerConfig(),
  val iqamaConfigs: Map<PrayerType, IqamaConfig> = defaultIqamaConfigs(),
) {
  fun configFor(type: PrayerType): PrayerAlarmConfig =
    perPrayerConfig[type] ?: defaultConfigFor(type)

  fun iqamaFor(type: PrayerType): IqamaConfig =
    if (type == PrayerType.SUNRISE) IqamaConfig(enabled = false, delayMinutes = 0)
    else iqamaConfigs[type] ?: defaultIqamaFor(type)

  fun withIqamaConfig(type: PrayerType, config: IqamaConfig): AdhanSettingsState {
    if (type == PrayerType.SUNRISE) return this
    val updated = iqamaConfigs.toMutableMap()
    updated[type] = config.copy(delayMinutes = config.delayMinutes.coerceIn(1, 90))
    return copy(iqamaConfigs = updated)
  }

  fun isAudibleFor(type: PrayerType): Boolean {
    if (!alarmsEnabled) return false
    return configFor(type).mode != PrayerAlarmMode.SILENT
  }

  fun withPrayerConfig(type: PrayerType, config: PrayerAlarmConfig): AdhanSettingsState {
    val updated = perPrayerConfig.toMutableMap()
    updated[type] = config
    return copy(perPrayerConfig = updated)
  }

  fun withAllPrayersConfig(config: PrayerAlarmConfig, includeSunrise: Boolean = false): AdhanSettingsState {
    val updated = perPrayerConfig.toMutableMap()
    for (type in PrayerType.entries) {
      if (type == PrayerType.SUNRISE && !includeSunrise) continue
      updated[type] = config
    }
    return copy(perPrayerConfig = updated)
  }

  companion object {
    fun defaultConfigFor(type: PrayerType): PrayerAlarmConfig =
      if (type == PrayerType.SUNRISE) {
        PrayerAlarmConfig(mode = PrayerAlarmMode.SILENT)
      } else {
        PrayerAlarmConfig(mode = PrayerAlarmMode.SYSTEM_DEFAULT)
      }

    fun defaultPerPrayerConfig(): Map<PrayerType, PrayerAlarmConfig> =
      PrayerType.entries.associateWith { defaultConfigFor(it) }

    fun encodeConfigsJson(configs: Map<PrayerType, PrayerAlarmConfig>): String {
      val root = JSONObject()
      for (type in PrayerType.entries) {
        val cfg = configs[type] ?: defaultConfigFor(type)
        root.put(
          type.key,
          JSONObject().apply {
            put("mode", cfg.mode.name)
            if (!cfg.customUri.isNullOrBlank()) put("uri", cfg.customUri)
            if (!cfg.customDisplayName.isNullOrBlank()) put("name", cfg.customDisplayName)
            if (!cfg.muezzinId.isNullOrBlank()) put("muezzin_id", cfg.muezzinId)
            if (!cfg.muezzinGroupId.isNullOrBlank()) put("muezzin_group_id", cfg.muezzinGroupId)
            if (!cfg.recordingFileName.isNullOrBlank()) put("recording_file", cfg.recordingFileName)
            if (cfg.recordingSizeBytes > 0L) put("recording_size", cfg.recordingSizeBytes)
          },
        )
      }
      return root.toString()
    }

    fun decodeConfigsJson(raw: String?): Map<PrayerType, PrayerAlarmConfig> {
      val defaults = defaultPerPrayerConfig().toMutableMap()
      if (raw.isNullOrBlank()) return defaults
      return runCatching {
        val root = JSONObject(raw)
        for (type in PrayerType.entries) {
          val obj = root.optJSONObject(type.key) ?: continue
          val mode = obj.optString("mode", "").let { name ->
            runCatching { PrayerAlarmMode.valueOf(name) }.getOrNull()
          } ?: defaultConfigFor(type).mode
          val uri = obj.optString("uri", "").takeIf { it.isNotBlank() }
          val name = obj.optString("name", "").takeIf { it.isNotBlank() }
          val muezzinId = obj.optString("muezzin_id", "").takeIf { it.isNotBlank() }
          val muezzinGroupId = obj.optString("muezzin_group_id", "").takeIf { it.isNotBlank() }
          val recordingFile = obj.optString("recording_file", "").takeIf { it.isNotBlank() }
          val recordingSize = obj.optLong("recording_size", 0L).coerceAtLeast(0L)
          defaults[type] = PrayerAlarmConfig(
            mode = if (mode == PrayerAlarmMode.CUSTOM_URI && uri == null) {
              PrayerAlarmMode.SYSTEM_DEFAULT
            } else {
              mode
            },
            customUri = uri,
            customDisplayName = name,
            muezzinId = muezzinId,
            muezzinGroupId = muezzinGroupId,
            recordingFileName = recordingFile,
            recordingSizeBytes = recordingSize,
          )
        }
        defaults
      }.getOrDefault(defaultPerPrayerConfig())
    }

    fun defaultIqamaDelayMinutes(type: PrayerType): Int = when (type) {
      PrayerType.FAJR -> 20
      PrayerType.DHUHR -> 15
      PrayerType.ASR -> 15
      PrayerType.MAGHRIB -> 10
      PrayerType.ISHA -> 15
      PrayerType.SUNRISE -> 0
    }

    fun defaultIqamaFor(type: PrayerType): IqamaConfig = IqamaConfig(
      enabled = false,
      delayMinutes = defaultIqamaDelayMinutes(type),
    )

    fun defaultIqamaConfigs(): Map<PrayerType, IqamaConfig> =
      PrayerType.entries.filter { it != PrayerType.SUNRISE }.associateWith { defaultIqamaFor(it) }

    fun encodeIqamaConfigsJson(configs: Map<PrayerType, IqamaConfig>): String {
      val root = JSONObject()
      for (type in PrayerType.entries) {
        if (type == PrayerType.SUNRISE) continue
        val cfg = configs[type] ?: defaultIqamaFor(type)
        root.put(
          type.key,
          JSONObject().apply {
            put("enabled", cfg.enabled)
            put("delay", cfg.delayMinutes.coerceIn(1, 90))
            if (!cfg.customUri.isNullOrBlank()) put("uri", cfg.customUri)
            if (!cfg.customDisplayName.isNullOrBlank()) put("name", cfg.customDisplayName)
          },
        )
      }
      return root.toString()
    }

    fun decodeIqamaConfigsJson(raw: String?): Map<PrayerType, IqamaConfig> {
      val defaults = defaultIqamaConfigs().toMutableMap()
      if (raw.isNullOrBlank()) return defaults
      return runCatching {
        val root = JSONObject(raw)
        for (type in PrayerType.entries) {
          if (type == PrayerType.SUNRISE) continue
          val obj = root.optJSONObject(type.key) ?: continue
          val enabled = obj.optBoolean("enabled", false)
          val delay = obj.optInt("delay", defaultIqamaDelayMinutes(type)).coerceIn(1, 90)
          val uri = obj.optString("uri", "").takeIf { it.isNotBlank() }
          val name = obj.optString("name", "").takeIf { it.isNotBlank() }
          defaults[type] = IqamaConfig(
            enabled = enabled,
            delayMinutes = delay,
            customUri = uri,
            customDisplayName = name,
          )
        }
        defaults
      }.getOrDefault(defaultIqamaConfigs())
    }
  }
}

@Immutable
data class AdhanRecordingItem(
  val id: String,
  val fileName: String,
  val arabicTitle: String,
  val recordingNumber: Int?,
  val isFajr: Boolean,
  val isHq: Boolean,
  val countryAr: String?,
  val placeDetailAr: String?,
  val sizeBytes: Long,
  val primaryUrl: String,
  val fallbackUrl: String,
)

@Immutable
data class MuezzinGroup(
  val id: String,
  val arabicName: String,
  val englishName: String,
  val countryAr: String,
  val placeDetailAr: String?,
  val hasFajr: Boolean,
  val hasNonFajr: Boolean,
  val recordings: List<AdhanRecordingItem>,
)

enum class CustomAdhanScope(val arabicLabel: String) {
  ALL_PRAYERS("كل الصلوات"),
  FAJR_ONLY("الفجر فقط");

  companion object {
    fun fromKey(raw: String?): CustomAdhanScope =
      entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: ALL_PRAYERS
  }
}

@Immutable
data class CustomAdhanEntry(
  val id: String,
  val fileName: String,
  val muezzinName: String,
  val note: String? = null,
  val scope: CustomAdhanScope = CustomAdhanScope.ALL_PRAYERS,
  val sizeBytes: Long = 0L,
  val addedAtMs: Long = 0L,
)

@Immutable
data class AdhanSoundRegistryEntry(
  val id: String,
  val nameAr: String,
  val muezzinAr: String,
  val sourceType: String,
  val license: String,
  val attribution: String,
  val audioUrl: String? = null,
)

@Immutable
data class ScheduledPrayerAlarm(
  val requestCode: Int,
  val dateKey: String,
  val prayerType: PrayerType,
  val triggerEpochMs: Long,
  val config: PrayerAlarmConfig,
)

@Immutable
data class ScheduledIqamaAlarm(
  val requestCode: Int,
  val dateKey: String,
  val prayerType: PrayerType,
  val triggerEpochMs: Long,
  val config: IqamaConfig,
)

fun buildAlarmConfigForMuezzinRecording(
  group: MuezzinGroup,
  recording: AdhanRecordingItem,
): PrayerAlarmConfig {
  val isCustomUserFile = recording.id.startsWith(AdhanSoundRepository.CUSTOM_ADHAN_ID_PREFIX)
  return PrayerAlarmConfig(
    mode = if (isCustomUserFile) PrayerAlarmMode.CUSTOM_URI else PrayerAlarmMode.MUEZZIN,
    muezzinId = recording.id,
    muezzinGroupId = group.id,
    recordingFileName = recording.fileName,
    recordingSizeBytes = recording.sizeBytes,
    customDisplayName = group.arabicName,
    customUri = recording.primaryUrl,
  )
}

