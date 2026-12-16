package com.example.data.downloads

import com.example.data.audio.ReciterMatchStatus
import com.example.data.audio.VerifiedReciter
import com.example.data.pdf.MUSHAF_BASE_URL
import com.example.data.pdf.PdfMushafEntry
import com.example.data.prayer.AdhanRecordingItem
import com.example.data.prayer.OnlineAdhanBackgroundOption
import com.example.data.quran.InsightSourceType
import com.example.data.quran.MushafItem
import com.example.data.quran.TafsirEditionInfo
import com.example.data.storage.StorageCategory
import com.example.data.storage.StorageTarget
import org.json.JSONArray
import org.json.JSONObject

data class UnifiedAudioSurahPayload(
  val reciterKey: String,
  val reciterName: String,
  val surahId: Int,
  val surahName: String,
  val url: String,
)

object UnifiedDownloadPayloadCodec {

  fun buildTafsirItem(
    edition: TafsirEditionInfo,
    target: StorageTarget,
    forceUpdateAllSurahs: Boolean = false,
  ): UnifiedDownloadItem {
    val payload = JSONObject().apply {
      put("id", edition.id)
      put("providerId", edition.providerId)
      put("slug", edition.slug)
      put("nameAr", edition.nameAr)
      put("authorName", edition.authorName)
      put("languageKey", edition.languageKey)
      put("languageLabelAr", edition.languageLabelAr)
      put("type", edition.type.key)
      put("urlPattern", edition.urlPattern)
      put("version", edition.version)
      put("license", edition.license)
      put("attribution", edition.attribution)
      put("sourceName", edition.sourceName)
      put("originalName", edition.originalName)
      put("forceUpdateAllSurahs", forceUpdateAllSurahs)
    }.toString()
    return UnifiedDownloadItem(
      id = UnifiedDownloadItem.buildId(UnifiedDownloadKind.TAFSIR, edition.id),
      kind = UnifiedDownloadKind.TAFSIR,
      titleAr = edition.nameAr,
      subtitleAr = "${edition.type.labelAr} • ${edition.languageLabelAr}",
      url = edition.urlPattern,
      target = target,
      expectedBytes = -1L,
      totalSubItems = 114,
      payloadJson = payload,
    )
  }

  fun parseTafsirPayload(json: String): Pair<TafsirEditionInfo, Boolean>? {
    if (json.isBlank()) return null
    return runCatching {
      val obj = JSONObject(json)
      val edition = TafsirEditionInfo(
        id = obj.getString("id"),
        providerId = obj.optString("providerId", "spa5k_tafsir_api"),
        slug = obj.getString("slug"),
        nameAr = obj.getString("nameAr"),
        authorName = obj.optString("authorName", ""),
        languageKey = obj.optString("languageKey", "arabic"),
        languageLabelAr = obj.optString("languageLabelAr", "العربية"),
        type = InsightSourceType.fromKey(obj.optString("type", "tafsir")),
        urlPattern = obj.getString("urlPattern"),
        version = obj.optString("version", "1.0.0"),
        license = obj.optString("license", ""),
        attribution = obj.optString("attribution", ""),
        sourceName = obj.optString("sourceName", ""),
        originalName = obj.optString("originalName", obj.getString("nameAr")),
      )
      edition to obj.optBoolean("forceUpdateAllSurahs", false)
    }.getOrNull()
  }

  fun buildReciterItem(
    reciter: VerifiedReciter,
    target: StorageTarget,
  ): UnifiedDownloadItem {
    val surahList = reciter.availableSurahs.sorted()
    val payload = JSONObject().apply {
      put("orderIndex", reciter.orderIndex)
      put("requestedName", reciter.requestedName)
      put("reciterId", reciter.reciterId ?: -1)
      put("displayName", reciter.displayName)
      put("moshafId", reciter.moshafId ?: -1)
      put("moshafName", reciter.moshafName.orEmpty())
      put("serverUrl", reciter.serverUrl.orEmpty())
      put("availableSurahs", JSONArray().apply { surahList.forEach { put(it) } })
      put("riwayaId", reciter.riwayaId ?: -1)
      put("riwayaName", reciter.riwayaName)
    }.toString()
    val riwaya = reciter.riwayaName.ifBlank { "حفص عن عاصم" }
    return UnifiedDownloadItem(
      id = UnifiedDownloadItem.buildId(UnifiedDownloadKind.RECITER, reciter.key),
      kind = UnifiedDownloadKind.RECITER,
      titleAr = reciter.displayName,
      subtitleAr = "قارئ كامل ($riwaya • ${surahList.size} سورة)",
      url = reciter.serverUrl.orEmpty(),
      target = target,
      expectedBytes = -1L,
      totalSubItems = surahList.size,
      payloadJson = payload,
    )
  }

  fun parseReciterPayload(json: String): VerifiedReciter? {
    if (json.isBlank()) return null
    return runCatching {
      val obj = JSONObject(json)
      val arr = obj.optJSONArray("availableSurahs") ?: JSONArray()
      val surahs = LinkedHashSet<Int>(arr.length())
      for (i in 0 until arr.length()) {
        val s = arr.optInt(i, -1)
        if (s in 1..114) surahs.add(s)
      }
      val rId = obj.optInt("reciterId", -1).takeIf { it >= 0 }
      val mId = obj.optInt("moshafId", -1).takeIf { it >= 0 }
      val rwId = obj.optInt("riwayaId", -1).takeIf { it >= 0 }
      VerifiedReciter(
        orderIndex = obj.optInt("orderIndex", 0),
        requestedName = obj.optString("requestedName", obj.optString("displayName")),
        reciterId = rId,
        displayName = obj.getString("displayName"),
        moshafId = mId,
        moshafName = obj.optString("moshafName", "").ifBlank { null },
        serverUrl = obj.optString("serverUrl", "").ifBlank { null },
        availableSurahs = surahs,
        status = ReciterMatchStatus.VERIFIED,
        statusNote = "",
        riwayaId = rwId,
        riwayaName = obj.optString("riwayaName", ""),
      )
    }.getOrNull()
  }

  fun buildAudioSurahItem(
    reciter: VerifiedReciter,
    surahId: Int,
    surahName: String,
    url: String,
    target: StorageTarget,
  ): UnifiedDownloadItem {
    val payload = JSONObject().apply {
      put("reciterKey", reciter.key)
      put("reciterName", reciter.displayName)
      put("surahId", surahId)
      put("surahName", surahName)
      put("url", url)
    }.toString()
    val rawKey = "${reciter.key}_${"%03d".format(surahId)}"
    val labelSurah = if (surahName.isNotBlank()) "سورة $surahName" else "سورة $surahId"
    return UnifiedDownloadItem(
      id = UnifiedDownloadItem.buildId(UnifiedDownloadKind.AUDIO_SURAH, rawKey),
      kind = UnifiedDownloadKind.AUDIO_SURAH,
      titleAr = "$labelSurah • ${reciter.displayName}",
      subtitleAr = reciter.riwayaName.ifBlank { "تلاوة صوتية" },
      url = url,
      target = target,
      expectedBytes = -1L,
      totalSubItems = 1,
      payloadJson = payload,
    )
  }

  fun parseAudioSurahPayload(json: String): UnifiedAudioSurahPayload? {
    if (json.isBlank()) return null
    return runCatching {
      val obj = JSONObject(json)
      UnifiedAudioSurahPayload(
        reciterKey = obj.getString("reciterKey"),
        reciterName = obj.optString("reciterName", ""),
        surahId = obj.getInt("surahId"),
        surahName = obj.optString("surahName", ""),
        url = obj.getString("url"),
      )
    }.getOrNull()
  }

  fun buildTextMushafItem(item: MushafItem): UnifiedDownloadItem {
    val payload = JSONObject().apply {
      put("id", item.id)
      put("title", item.title)
    }.toString()
    return UnifiedDownloadItem(
      id = UnifiedDownloadItem.buildId(UnifiedDownloadKind.TEXT_MUSHAF, item.id),
      kind = UnifiedDownloadKind.TEXT_MUSHAF,
      titleAr = item.title,
      subtitleAr = item.subtitle.ifBlank { "مصحف نصي للعمل دون إنترنت" },
      url = "",
      target = StorageTarget.INTERNAL_DEFAULT,
      expectedBytes = -1L,
      totalSubItems = 1211,
      payloadJson = payload,
    )
  }

  fun buildPdfMushafItem(
    entry: PdfMushafEntry,
    target: StorageTarget,
  ): UnifiedDownloadItem {
    val estBytes = if (entry.sizeMB > 0.0) (entry.sizeMB * 1024.0 * 1024.0).toLong() else -1L
    val payload = JSONObject().apply {
      put("id", entry.id)
      put("order", entry.order)
      put("file", entry.file)
      put("thumb", entry.thumb)
      put("titleAr", entry.titleAr)
      put("riwayaAr", entry.riwayaAr)
      put("pages", entry.pages)
      put("sizeMB", entry.sizeMB)
      put("apiRiwayaIds", JSONArray().apply { entry.apiRiwayaIds.forEach { put(it) } })
      put("cropLeftPt", entry.cropLeftPt.toDouble())
      put("cropRightPt", entry.cropRightPt.toDouble())
      entry.kind?.let { put("kind", it) }
      put("parentIds", JSONArray().apply { entry.parentIds.forEach { put(it) } })
      entry.sourceAr?.let { put("sourceAr", it) }
      entry.creditAr?.let { put("creditAr", it) }
      put("pageNumberOffset", entry.pageNumberOffset)
      put("surahStartPages", JSONArray().apply { entry.surahStartPages.forEach { put(it) } })
    }.toString()
    return UnifiedDownloadItem(
      id = UnifiedDownloadItem.buildId(UnifiedDownloadKind.PDF_MUSHAF, entry.id),
      kind = UnifiedDownloadKind.PDF_MUSHAF,
      titleAr = entry.titleAr,
      subtitleAr = entry.riwayaAr,
      url = "${MUSHAF_BASE_URL}${entry.file}",
      target = target,
      expectedBytes = estBytes,
      totalSubItems = 1,
      payloadJson = payload,
    )
  }

  fun parsePdfMushafPayload(json: String): PdfMushafEntry? {
    if (json.isBlank()) return null
    return runCatching {
      val obj = JSONObject(json)
      val apiIds = mutableListOf<Int>()
      obj.optJSONArray("apiRiwayaIds")?.let { arr ->
        for (i in 0 until arr.length()) apiIds.add(arr.optInt(i))
      }
      val parents = mutableListOf<String>()
      obj.optJSONArray("parentIds")?.let { arr ->
        for (i in 0 until arr.length()) parents.add(arr.optString(i))
      }
      val surahStarts = mutableListOf<Int>()
      obj.optJSONArray("surahStartPages")?.let { arr ->
        for (i in 0 until arr.length()) surahStarts.add(arr.optInt(i))
      }
      PdfMushafEntry(
        id = obj.getString("id"),
        order = obj.optInt("order", 0),
        file = obj.getString("file"),
        thumb = obj.optString("thumb", ""),
        titleAr = obj.getString("titleAr"),
        riwayaAr = obj.optString("riwayaAr", ""),
        pages = obj.optInt("pages", 604),
        sizeMB = obj.optDouble("sizeMB", 0.0),
        apiRiwayaIds = apiIds,
        cropLeftPt = obj.optDouble("cropLeftPt", 0.0).toFloat(),
        cropRightPt = obj.optDouble("cropRightPt", 0.0).toFloat(),
        kind = obj.optString("kind", "").ifBlank { null },
        parentIds = parents,
        sourceAr = obj.optString("sourceAr", "").ifBlank { null },
        creditAr = obj.optString("creditAr", "").ifBlank { null },
        pageNumberOffset = obj.optInt("pageNumberOffset", 0),
        surahStartPages = surahStarts,
      )
    }.getOrNull()
  }

  private fun recordingToJson(rec: AdhanRecordingItem): JSONObject = JSONObject().apply {
    put("id", rec.id)
    put("fileName", rec.fileName)
    put("arabicTitle", rec.arabicTitle)
    rec.recordingNumber?.let { put("recordingNumber", it) }
    put("isFajr", rec.isFajr)
    put("isHq", rec.isHq)
    rec.countryAr?.let { put("countryAr", it) }
    rec.placeDetailAr?.let { put("placeDetailAr", it) }
    put("sizeBytes", rec.sizeBytes)
    put("primaryUrl", rec.primaryUrl)
    put("fallbackUrl", rec.fallbackUrl)
  }

  private fun recordingFromJson(obj: JSONObject?): AdhanRecordingItem? {
    if (obj == null) return null
    val id = obj.optString("id", "").trim()
    val primaryUrl = obj.optString("primaryUrl", "").trim()
    if (id.isEmpty() || primaryUrl.isEmpty()) return null
    return AdhanRecordingItem(
      id = id,
      fileName = obj.optString("fileName", "$id.mp3"),
      arabicTitle = obj.optString("arabicTitle", id),
      recordingNumber = if (obj.has("recordingNumber")) obj.optInt("recordingNumber") else null,
      isFajr = obj.optBoolean("isFajr", false),
      isHq = obj.optBoolean("isHq", false),
      countryAr = obj.optString("countryAr", "").ifBlank { null },
      placeDetailAr = obj.optString("placeDetailAr", "").ifBlank { null },
      sizeBytes = obj.optLong("sizeBytes", -1L),
      primaryUrl = primaryUrl,
      fallbackUrl = obj.optString("fallbackUrl", primaryUrl),
    )
  }

  fun buildAdhanAudioItem(
    recording: AdhanRecordingItem,
    muezzinNameAr: String,
    fajrRecording: AdhanRecordingItem? = null,
  ): UnifiedDownloadItem {
    val payload = JSONObject().apply {
      put("recording", recordingToJson(recording))
      put("muezzinNameAr", muezzinNameAr)
      fajrRecording?.let { put("fajrRecording", recordingToJson(it)) }
    }.toString()
    val knownBytes = recording.sizeBytes.takeIf { it > 0L } ?: -1L
    return UnifiedDownloadItem(
      id = UnifiedDownloadItem.buildId(UnifiedDownloadKind.ADHAN_AUDIO, recording.id),
      kind = UnifiedDownloadKind.ADHAN_AUDIO,
      titleAr = if (muezzinNameAr.isNotBlank()) "$muezzinNameAr • ${recording.arabicTitle}" else recording.arabicTitle,
      subtitleAr = recording.countryAr?.takeIf { it.isNotBlank() } ?: "أذان",
      url = recording.primaryUrl,
      target = StorageTarget.INTERNAL_DEFAULT,
      expectedBytes = knownBytes,
      totalSubItems = 1,
      payloadJson = payload,
    )
  }

  fun parseAdhanAudioPayload(json: String): Pair<AdhanRecordingItem, AdhanRecordingItem?>? {
    if (json.isBlank()) return null
    return runCatching {
      val obj = JSONObject(json)
      val rec = recordingFromJson(obj.optJSONObject("recording")) ?: return null
      val fajr = recordingFromJson(obj.optJSONObject("fajrRecording"))
      rec to fajr
    }.getOrNull()
  }

  fun buildAdhanBackgroundItem(option: OnlineAdhanBackgroundOption): UnifiedDownloadItem {
    val payload = JSONObject().apply {
      put("id", option.id)
      put("titleAr", option.titleAr)
      put("thumbUrl", option.thumbUrl)
      put("fullUrl", option.fullUrl)
      put("attribution", option.attribution)
    }.toString()
    return UnifiedDownloadItem(
      id = UnifiedDownloadItem.buildId(UnifiedDownloadKind.ADHAN_BACKGROUND, option.id),
      kind = UnifiedDownloadKind.ADHAN_BACKGROUND,
      titleAr = option.titleAr,
      subtitleAr = "خلفية شاشة الأذان",
      url = option.thumbUrl.ifBlank { option.fullUrl },
      target = StorageTarget.INTERNAL_DEFAULT,
      expectedBytes = -1L,
      totalSubItems = 1,
      payloadJson = payload,
    )
  }

  fun parseAdhanBackgroundPayload(json: String): OnlineAdhanBackgroundOption? {
    if (json.isBlank()) return null
    return runCatching {
      val obj = JSONObject(json)
      OnlineAdhanBackgroundOption(
        id = obj.getString("id"),
        titleAr = obj.getString("titleAr"),
        thumbUrl = obj.optString("thumbUrl", ""),
        fullUrl = obj.optString("fullUrl", ""),
        attribution = obj.optString("attribution", "Wikimedia Commons"),
      )
    }.getOrNull()
  }

  fun candidateFor(item: UnifiedDownloadItem): PlannedDownloadCandidate {
    val cat = when (item.kind) {
      UnifiedDownloadKind.TAFSIR -> StorageCategory.TAFSIR
      UnifiedDownloadKind.RECITER, UnifiedDownloadKind.AUDIO_SURAH -> StorageCategory.RECITERS
      UnifiedDownloadKind.TEXT_MUSHAF, UnifiedDownloadKind.PDF_MUSHAF -> StorageCategory.PDF_MUSHAFS
      UnifiedDownloadKind.ADHAN_AUDIO, UnifiedDownloadKind.ADHAN_BACKGROUND -> StorageCategory.PDF_MUSHAFS
    }
    return PlannedDownloadCandidate(
      id = item.id,
      titleAr = item.titleAr,
      knownBytes = item.expectedBytes,
      target = item.target,
      category = cat,
    )
  }
}
