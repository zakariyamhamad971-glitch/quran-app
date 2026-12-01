package com.example.data.prayer

import android.content.Context
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import android.provider.OpenableColumns
import com.example.data.quran.CreditSourceInfo
import com.example.data.quran.QuranApiClient
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.net.URLEncoder
import java.security.MessageDigest
import java.text.Collator
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject

data class KiwifuRemoteFile(
  val fileName: String,
  val sizeBytes: Long,
)

data class MuezzinCatalogSnapshot(
  val groups: List<MuezzinGroup>,
  val countries: List<String>,
  val isFromCache: Boolean = false,
  val loadError: String? = null,
)

data class AdhanSoundRegistrySnapshot(
  val version: String,
  val license: String,
  val attribution: String,
  val sounds: List<AdhanSoundRegistryEntry>,
  val isFromCache: Boolean = false,
  val loadError: String? = null,
)

object KiwifuAdhanParser {
  const val JSDELIVR_LISTING_URL =
    "https://data.jsdelivr.com/v1/package/gh/Kiwifu/adhan-mp3@main"
  const val GITHUB_CONTENTS_URL =
    "https://api.github.com/repos/Kiwifu/adhan-mp3/contents/"
  const val CDN_BASE_URL =
    "https://cdn.jsdelivr.net/gh/Kiwifu/adhan-mp3@main/"
  const val RAW_BASE_URL =
    "https://raw.githubusercontent.com/Kiwifu/adhan-mp3/main/"
  const val ATTRIBUTION_TEXT =
    "Adhan recordings: github.com/Kiwifu/adhan-mp3, free for Islamic apps and personal use"

  private val DIACRITICS_REGEX = Regex("[\\u0610-\\u061A\\u064B-\\u065F\\u0670\\u06D6-\\u06ED\\u0640]")
  private val ARABIC_CHAR_REGEX = Regex("[\\u0600-\\u06FF]")
  private val DIGITS_REGEX = Regex("[0-9\\u0660-\\u0669\\u06F0-\\u06F9]+")
  private val PAREN_CONTENT_REGEX = Regex("\\(([^()]+)\\)\\s*$")
  private val RECORDING_NUMBER_REGEX = Regex("(?:^|\\s|_)(\\d{1,3})(?=\\s|_|$)")

  private val ARABIC_IDENTITY_STOP_WORDS = setOf(
    "الشيخ",
    "شيخ",
    "اذان",
    "مؤذن",
    "المؤذن",
    "الموذن",
    "بصوت",
  )

  private val ARABIC_SEARCH_STOP_WORDS = setOf(
    "اذان",
    "الشيخ",
  )

  private val ENGLISH_STOP_WORDS = setOf(
    "adhan",
    "azan",
    "athan",
    "sheikh",
    "shaikh",
    "shiekh",
    "shaykh",
    "muezzin",
    "muadhin",
    "muazzin",
    "fajr",
    "hq",
  )

  // Normalized with normalizeArabicForSearch so ى -> ي and أ/إ/آ -> ا always match
  private val EGYPT_PRIORITY = listOf(
    "مصطفي اسماعيل",
    "محمد صديق المنشاوي",
    "محمود خليل الحصري",
    "محمد محمود الطبلاوي",
    "محمود علي البنا",
    "عبد الباسط عبد الصمد",
    "ابو العينين شعيشع",
    "محمد الشعشاعي",
  )

  private val SAUDI_HARAM_PRIORITY = listOf(
    "عبد الرحمن السديس",
    "ياسر الدوسري",
    "ماهر المعيقلي",
    "علي بن احمد ملا",
    "محمد خليل رمل",
    "فاروق حضراوي",
    "عاصم بخاري",
    "نايف فيده",
    "عبد العزيز السحيم",
  )

  private val FAMOUS_PRIORITY = listOf(
    "نصر الدين طوبار",
    "النقشبندي",
    "مشاري العفاسي",
    "مشاري راشد العفاسي",
    "ناصر القطامي",
  )

  fun encodeFileNameForUrl(fileName: String): String {
    return fileName.split('/').joinToString("/") { segment ->
      URLEncoder.encode(segment, "UTF-8").replace("+", "%20")
    }
  }

  fun deterministicRecordingId(fileName: String): String {
    val digest = MessageDigest.getInstance("SHA-1").digest(fileName.toByteArray(Charsets.UTF_8))
    val shortHex = digest.take(5).joinToString("") { "%02x".format(it) }
    val base = fileName.substringBeforeLast('.')
      .replace(Regex("[^a-zA-Z0-9_-]"), "_")
      .replace(Regex("_+"), "_")
      .trim('_')
      .take(40)
      .ifBlank { "adhan" }
    return "kw_${shortHex}_$base"
  }

  fun normalizeArabicForSearch(raw: String): String {
    if (raw.isBlank()) return ""
    val noMarks = DIACRITICS_REGEX.replace(raw, "")
    val sb = StringBuilder(noMarks.length)
    for (ch in noMarks) {
      val mapped = when (ch) {
        'أ', 'إ', 'آ', 'ٱ' -> 'ا'
        'ى' -> 'ي'
        'ة' -> 'ه'
        'ؤ' -> 'و'
        'ئ' -> 'ي'
        '_', '-', '–', '—' -> ' '
        else -> ch
      }
      sb.append(mapped)
    }
    return sb.toString()
      .lowercase(Locale.ROOT)
      .replace(Regex("\\s+"), " ")
      .trim()
  }

  fun normalizeArabicMuezzinName(raw: String): String {
    val beforeLocation = raw
      .replace("_-_", " - ")
      .substringBefore(" - ")
    val base = normalizeArabicForSearch(DIGITS_REGEX.replace(beforeLocation, " "))
    if (base.isBlank()) return ""
    val tokens = base.split(' ').filter { token ->
      token.isNotBlank() && token !in ARABIC_IDENTITY_STOP_WORDS
    }
    return tokens.joinToString(" ").trim()
  }

  fun normalizeEnglishMuezzinName(raw: String): String {
    val beforeLocation = raw
      .replace('_', ' ')
      .substringBefore(" - ")
      .lowercase(Locale.ROOT)
    val lettersOnly = DIGITS_REGEX.replace(beforeLocation, " ")
      .replace(Regex("[^a-z\\s]"), " ")
      .replace(Regex("\\s+"), " ")
      .trim()
    if (lettersOnly.isBlank()) return ""
    return lettersOnly.split(' ')
      .filter { it.isNotBlank() && it !in ENGLISH_STOP_WORDS }
      .map { token ->
        when (token) {
          "mostafa", "mustafa", "moustafa", "mustapha" -> "mustafa"
          "abdel", "abdul", "abd" -> "abd"
          "mohamed", "muhammad", "mohammad", "mohammed", "muhammed" -> "mohamed"
          "mahmoud", "mahmud" -> "mahmoud"
          "ismail", "ismael", "esmail", "esmael" -> "ismail"
          else -> token
        }
      }
      .joinToString(" ")
      .trim()
  }

  fun parseJsDelivrListingJson(jsonText: String): List<KiwifuRemoteFile> {
    val root = JSONObject(jsonText)
    val filesArray = root.optJSONArray("files") ?: return emptyList()
    val out = mutableListOf<KiwifuRemoteFile>()
    collectJsDelivrFiles(filesArray, prefix = "", out = out)
    return out
  }

  private fun collectJsDelivrFiles(
    array: JSONArray,
    prefix: String,
    out: MutableList<KiwifuRemoteFile>,
  ) {
    for (i in 0 until array.length()) {
      val obj = array.optJSONObject(i) ?: continue
      val type = obj.optString("type", "")
      val name = obj.optString("name", "").trim().trimStart('/')
      if (name.isEmpty()) continue
      val fullPath = if (prefix.isEmpty()) name else "$prefix/$name"
      if (type == "directory") {
        obj.optJSONArray("files")?.let { nested ->
          collectJsDelivrFiles(nested, fullPath, out)
        }
      } else if (name.endsWith(".mp3", ignoreCase = true)) {
        out += KiwifuRemoteFile(
          fileName = fullPath,
          sizeBytes = obj.optLong("size", 0L).coerceAtLeast(0L),
        )
      }
    }
  }

  fun parseGitHubContentsJson(jsonText: String): List<KiwifuRemoteFile> {
    val arr = JSONArray(jsonText)
    val out = ArrayList<KiwifuRemoteFile>(arr.length())
    for (i in 0 until arr.length()) {
      val obj = arr.optJSONObject(i) ?: continue
      val type = obj.optString("type", "file")
      if (type != "file") continue
      val name = obj.optString("name", "").trim()
      if (!name.endsWith(".mp3", ignoreCase = true)) continue
      out += KiwifuRemoteFile(
        fileName = obj.optString("path", name).ifBlank { name },
        sizeBytes = obj.optLong("size", 0L).coerceAtLeast(0L),
      )
    }
    return out
  }

  fun parseListingToGroups(files: List<KiwifuRemoteFile>): List<MuezzinGroup> {
    val mp3Files = files
      .filter { it.fileName.endsWith(".mp3", ignoreCase = true) }
      .distinctBy { it.fileName.lowercase(Locale.ROOT) }
    if (mp3Files.isEmpty()) return emptyList()

    val parsedRecords = mp3Files.map { parseSingleFile(it) }
    val existingNormalizedNames = parsedRecords.mapNotNull { it.normalizedArabicKey }.toSet()

    // Merge files belonging to the exact same normalized muezzinId
    val bucketed = LinkedHashMap<String, MutableList<ParsedFileEntry>>()
    for (parsed in parsedRecords) {
      val groupKey = resolveCanonicalGroupKey(parsed, existingNormalizedNames)
      bucketed.getOrPut(groupKey) { mutableListOf() }.add(parsed)
    }

    val groups = bucketed.entries.map { (groupKey, entries) ->
      val displayArabicName = chooseGroupDisplayName(entries)
      val displayEnglishName = entries
        .map { it.englishMuezzinLabel }
        .firstOrNull { it.isNotBlank() }
        .orEmpty()
      val countryCounts = entries
        .mapNotNull { it.countryAr?.takeIf { c -> c.isNotBlank() } }
        .groupingBy { it }
        .eachCount()
      val groupCountry = countryCounts.maxByOrNull { it.value }?.key ?: "أخرى"
      val groupPlace = entries.firstNotNullOfOrNull { it.placeDetailAr?.takeIf { p -> p != groupCountry } }

      val distinctEntries = entries.distinctBy { it.file.fileName.lowercase(Locale.ROOT) }
      val sortedEntries = distinctEntries.sortedWith(
        compareBy<ParsedFileEntry>(
          { it.recordingNumber ?: Int.MAX_VALUE },
          { if (it.isFajr) 1 else 0 },
          { if (it.isHq) 0 else 1 },
          { it.file.fileName },
        ),
      )

      val recordingItems = sortedEntries.mapIndexed { idx, item ->
        val numLabel = item.recordingNumber ?: (idx + 1)
        val arabicTitleStr = buildList {
          add("تسجيل ${PrayerFormatters.toArabicIndicDigits(numLabel)}")
          if (item.isFajr) add("فجر (الصلاة خير من النوم)")
          if (item.isHq) add("جودة عالية HQ")
          val place = item.placeDetailAr ?: item.countryAr
          if (!place.isNullOrBlank() && place != "أخرى") add(place)
        }.joinToString(" • ")

        val encoded = encodeFileNameForUrl(item.file.fileName)
        val primaryUrl = CDN_BASE_URL + encoded
        val fallbackUrl = RAW_BASE_URL + encoded

        AdhanRecordingItem(
          id = deterministicRecordingId(item.file.fileName),
          fileName = item.file.fileName,
          arabicTitle = arabicTitleStr,
          recordingNumber = numLabel,
          isFajr = item.isFajr,
          isHq = item.isHq,
          countryAr = item.countryAr ?: groupCountry.takeIf { it != "أخرى" },
          placeDetailAr = item.placeDetailAr,
          sizeBytes = item.file.sizeBytes,
          primaryUrl = primaryUrl,
          fallbackUrl = fallbackUrl,
        )
      }

      MuezzinGroup(
        id = groupKey,
        arabicName = displayArabicName,
        englishName = displayEnglishName,
        countryAr = groupCountry,
        placeDetailAr = groupPlace,
        hasFajr = recordingItems.any { it.isFajr },
        hasNonFajr = recordingItems.any { !it.isFajr },
        recordings = recordingItems,
      )
    }

    val arabicCollator = Collator.getInstance(Locale("ar")).apply {
      strength = Collator.PRIMARY
    }

    return groups.sortedWith { a, b ->
      val rankA = priorityRank(a)
      val rankB = priorityRank(b)
      if (rankA != rankB) return@sortedWith rankA.compareTo(rankB)

      if (rankA >= 5_000) {
        val cCmp = arabicCollator.compare(a.countryAr, b.countryAr)
        if (cCmp != 0) return@sortedWith cCmp
      }
      arabicCollator.compare(a.arabicName, b.arabicName)
    }
  }

  private fun priorityRank(group: MuezzinGroup): Int {
    val normName = normalizeArabicMuezzinName(group.arabicName)
    val normTokens = normName.split(' ').filter { it.isNotBlank() }.toSet()
    val normEn = normalizeEnglishMuezzinName(group.englishName)

    if (
      (normTokens.contains("مصطفي") && normTokens.contains("اسماعيل")) ||
      normEn == "mustafa ismail" ||
      normEn.split(' ').containsAll(listOf("mustafa", "ismail"))
    ) {
      return 0
    }

    val egyptIdx = findPriorityIndex(normName, EGYPT_PRIORITY)
    if (egyptIdx >= 0) return egyptIdx // 0..7
    if (group.countryAr == "مصر") return 1_000

    val saudiIdx = findPriorityIndex(normName, SAUDI_HARAM_PRIORITY)
    if (saudiIdx >= 0) return 2_000 + saudiIdx
    if (group.countryAr == "السعودية") return 3_000

    val famousIdx = findPriorityIndex(normName, FAMOUS_PRIORITY)
    if (famousIdx >= 0) return 4_000 + famousIdx

    return 5_000
  }

  private fun findPriorityIndex(normName: String, list: List<String>): Int {
    val nameTokens = normName.split(' ').filter { it.isNotBlank() }.toSet()
    for (i in list.indices) {
      val target = list[i]
      if (normName == target) return i
      val targetTokens = target.split(' ').filter { it.isNotBlank() }
      if (targetTokens.isNotEmpty() && targetTokens.all { token -> token in nameTokens }) return i
    }
    return -1
  }

  private fun chooseGroupDisplayName(entries: List<ParsedFileEntry>): String {
    val arabicNames = entries.mapNotNull { it.arabicMuezzinName?.takeIf { n -> n.isNotBlank() } }
    if (arabicNames.isNotEmpty()) {
      return arabicNames.maxWith(
        compareBy<String>({ it.length }, { entries.count { e -> e.arabicMuezzinName == it } }),
      )
    }
    return entries.first().englishMuezzinLabel
  }

  private fun resolveCanonicalGroupKey(
    parsed: ParsedFileEntry,
    existingNormalizedNames: Set<String>,
  ): String {
    val normAr = parsed.normalizedArabicKey
    if (!normAr.isNullOrBlank()) {
      val tokens = normAr.split(' ').filter { it.isNotBlank() }.toSet()
      if (tokens.contains("مصطفي") && tokens.contains("اسماعيل")) {
        return "ar:مصطفي_اسماعيل"
      }
      if (normAr == "مشاري العفاسي" || normAr == "مشاري راشد العفاسي") {
        return "ar:مشاري_راشد_العفاسي"
      }
      return "ar:${normAr.replace(' ', '_')}"
    }

    val engNorm = normalizeEnglishMuezzinName(parsed.englishMuezzinLabel)
    if (engNorm.split(' ').containsAll(listOf("mustafa", "ismail")) &&
      existingNormalizedNames.any {
        val t = it.split(' ').toSet()
        t.contains("مصطفي") && t.contains("اسماعيل")
      }
    ) {
      return "ar:مصطفي_اسماعيل"
    }
    if (engNorm.contains("ali") && engNorm.contains("mala") &&
      existingNormalizedNames.contains("علي بن احمد ملا")
    ) {
      return "ar:علي_بن_احمد_ملا"
    }
    if ((engNorm.contains("nakshabandi") || engNorm.contains("naqshabandi")) &&
      existingNormalizedNames.any { it.contains("نقشبند") }
    ) {
      val existing = existingNormalizedNames.first { it.contains("نقشبند") }
      return "ar:${existing.replace(' ', '_')}"
    }
    return "en:${engNorm.ifBlank { parsed.englishMuezzinLabel.lowercase(Locale.ROOT) }.replace(' ', '_')}"
  }

  private data class ParsedFileEntry(
    val file: KiwifuRemoteFile,
    val arabicMuezzinName: String?,
    val normalizedArabicKey: String?,
    val englishMuezzinLabel: String,
    val recordingNumber: Int?,
    val isFajr: Boolean,
    val isHq: Boolean,
    val countryAr: String?,
    val placeDetailAr: String?,
  )

  private fun parseSingleFile(file: KiwifuRemoteFile): ParsedFileEntry {
    val baseName = file.fileName.substringAfterLast('/').substringBeforeLast('.')
    val parenMatch = PAREN_CONTENT_REGEX.find(baseName)
    val insideParensRaw = parenMatch?.groupValues?.getOrNull(1).orEmpty()
    val englishRaw = if (parenMatch != null) {
      baseName.removeRange(parenMatch.range)
    } else {
      baseName
    }

    val englishClean = englishRaw
      .replace('_', ' ')
      .replace(Regex("\\s+"), " ")
      .trim()
      .trimEnd('-', ' ')

    val englishBeforeDash = englishClean.substringBefore(" - ").trim()
    val englishAfterDash = englishClean.substringAfter(" - ", "").trim()

    val isHq = Regex("(?i)\\bHQ\\b").containsMatchIn(englishClean)
    val isFajrEnglish = Regex("(?i)\\bFajr\\b").containsMatchIn(englishClean) ||
      englishRaw.contains("_Fajr", ignoreCase = true)

    val recNumber = extractRecordingNumber(englishBeforeDash)
      ?: extractRecordingNumber(englishAfterDash)

    val englishMuezzinLabel = englishBeforeDash
      .replace(Regex("(?i)\\bHQ\\b"), "")
      .replace(Regex("\\b\\d{1,3}\\b$"), "")
      .replace(Regex("\\s+"), " ")
      .trim()
      .ifBlank { englishClean }

    var arabicName: String? = null
    var placeDetailAr: String? = null
    var countryFromArabic: String? = null
    var isFajrArabic = false

    if (insideParensRaw.isNotBlank()) {
      val arabicWithSpaces = insideParensRaw
        .replace("_-_", " - ")
        .replace('_', ' ')
        .replace(Regex("\\s+"), " ")
        .trim()

      if (arabicWithSpaces.contains("الفجر") || arabicWithSpaces.contains("فجر")) {
        isFajrArabic = true
      }

      val dashIdx = arabicWithSpaces.indexOf(" - ")
      if (dashIdx >= 0) {
        val rawLeft = arabicWithSpaces.substring(0, dashIdx).trim()
        val rawRight = arabicWithSpaces.substring(dashIdx + 3).trim()
        arabicName = stripArabicAdhanPrefix(rawLeft)

        val cleanedRight = rawRight
          .removePrefix("فجر ")
          .removePrefix("الفجر ")
          .trim()
        if (cleanedRight.isNotBlank() && cleanedRight != "الفجر" && cleanedRight != "فجر") {
          placeDetailAr = cleanedRight
          countryFromArabic = inferCountryAr(cleanedRight, englishClean)
        } else {
          countryFromArabic = inferCountryAr("", englishClean)
        }
      } else {
        val stripped = stripArabicAdhanPrefix(arabicWithSpaces)
        arabicName = stripped.ifBlank { arabicWithSpaces }
        countryFromArabic = inferCountryAr(arabicWithSpaces, englishClean)
        if (arabicWithSpaces.contains("الحرم المكي")) placeDetailAr = "الحرم المكي"
        else if (arabicWithSpaces.contains("الحرم المدني")) placeDetailAr = "الحرم المدني"
        else if (arabicWithSpaces.contains("الأقصى") || arabicWithSpaces.contains("الاقصى")) {
          placeDetailAr = "المسجد الأقصى"
        }
      }
    }

    val finalCountry = countryFromArabic ?: inferCountryAr("", englishClean)

    return ParsedFileEntry(
      file = file,
      arabicMuezzinName = arabicName?.takeIf { ARABIC_CHAR_REGEX.containsMatchIn(it) },
      normalizedArabicKey = arabicName?.let { normalizeArabicMuezzinName(it) }?.takeIf { it.isNotBlank() },
      englishMuezzinLabel = englishMuezzinLabel,
      recordingNumber = recNumber,
      isFajr = isFajrEnglish || isFajrArabic,
      isHq = isHq,
      countryAr = finalCountry,
      placeDetailAr = placeDetailAr,
    )
  }

  private fun stripArabicAdhanPrefix(raw: String): String {
    var out = raw.trim()
    val prefixes = listOf(
      "اذان الفجر بصوت ",
      "أذان الفجر بصوت ",
      "اذان بصوت ",
      "أذان بصوت ",
      "المؤذن ",
      "مؤذن ",
      "الشيخ ",
      "أذان ",
      "اذان ",
    )
    var changed = true
    while (changed) {
      changed = false
      for (prefix in prefixes) {
        if (out.startsWith(prefix)) {
          out = out.removePrefix(prefix).trim()
          changed = true
          break
        }
      }
    }
    return DIGITS_REGEX.replace(out, " ").replace(Regex("\\s+"), " ").trim()
  }

  private fun extractRecordingNumber(segment: String): Int? {
    if (segment.isBlank()) return null
    val matches = RECORDING_NUMBER_REGEX.findAll(segment).toList()
    return matches.lastOrNull()?.groupValues?.getOrNull(1)?.toIntOrNull()
  }

  private fun inferCountryAr(arabicText: String, englishText: String): String? {
    val normAr = normalizeArabicForSearch(arabicText)
    val lowEn = englishText.lowercase(Locale.ROOT)
    return when {
      normAr.contains("مصر") || normAr.contains("القاهره") || normAr.contains("الرفاعي") ||
        normAr.contains("الازهر") || normAr.contains("طنطا") ||
        lowEn.contains("egypt") || lowEn.contains("cairo") -> "مصر"

      normAr.contains("السعوديه") || normAr.contains("الحرم المكي") || normAr.contains("الحرم المدني") ||
        normAr.contains("الراجحي") || normAr.contains("الرياض") || normAr.contains("مكه") ||
        normAr.contains("المدينه") || normAr.contains("نجران") ||
        lowEn.contains("saudi") || lowEn.contains("makk") || lowEn.contains("mecca") ||
        lowEn.contains("madin") || lowEn.contains("medin") || lowEn.contains("haram") ||
        lowEn.contains("rajehe") -> "السعودية"

      normAr.contains("الكويت") || lowEn.contains("kuwait") -> "الكويت"
      normAr.contains("الامارات") || normAr.contains("دبي") || normAr.contains("عجمان") ||
        lowEn.contains("uae") || lowEn.contains("dubai") || lowEn.contains("ajman") -> "الإمارات"
      normAr.contains("العراق") || normAr.contains("بغداد") || lowEn.contains("iraq") -> "العراق"
      normAr.contains("فلسطين") || normAr.contains("الاقصي") || normAr.contains("القدس") ||
        lowEn.contains("aqsa") || lowEn.contains("palestin") || lowEn.contains("quds") -> "فلسطين"
      normAr.contains("سوريا") || normAr.contains("دمشق") || lowEn.contains("syria") -> "سوريا"
      normAr.contains("الاردن") || normAr.contains("عمان") || lowEn.contains("jordan") -> "الأردن"
      normAr.contains("تركيا") || normAr.contains("اسطنبول") || lowEn.contains("turkey") ||
        lowEn.contains("istanbul") -> "تركيا"
      normAr.contains("المغرب") || lowEn.contains("morocco") -> "المغرب"
      normAr.contains("الجزائر") || lowEn.contains("algeria") -> "الجزائر"
      normAr.contains("تونس") || lowEn.contains("tunisia") -> "تونس"
      normAr.contains("لبنان") || lowEn.contains("lebanon") -> "لبنان"
      normAr.contains("قطر") || lowEn.contains("qatar") -> "قطر"
      normAr.contains("البحرين") || lowEn.contains("bahrain") -> "البحرين"
      normAr.contains("اليمن") || lowEn.contains("yemen") -> "اليمن"
      normAr.contains("السودان") || lowEn.contains("sudan") -> "السودان"
      normAr.contains("باكستان") || lowEn.contains("pakistan") -> "باكستان"
      normAr.contains("اندونيسيا") || lowEn.contains("indonesia") -> "إندونيسيا"
      normAr.contains("ماليزيا") || lowEn.contains("malaysia") -> "ماليزيا"
      normAr.contains("بروناي") || lowEn.contains("brunei") -> "بروناي"
      normAr.contains("البوسنه") || lowEn.contains("bosnia") -> "البوسنة"
      normAr.contains("قطريه") -> "قطر"
      else -> null
    }
  }

  fun searchScore(group: MuezzinGroup, rawQuery: String): Int {
    val normFull = normalizeArabicForSearch(DIGITS_REGEX.replace(rawQuery, " "))
    if (normFull.isEmpty()) return 0

    val rawTokens = normFull.split(' ').filter { it.isNotBlank() }
    val cleanArTokens = rawTokens.filter { it !in ARABIC_SEARCH_STOP_WORDS }
    val cleanEnTokens = normalizeEnglishMuezzinName(rawQuery)
      .split(' ')
      .filter { it.isNotBlank() }

    // If user typed only "أذان" or "الشيخ", don't filter everything out
    if (cleanArTokens.isEmpty() && cleanEnTokens.isEmpty()) return 3

    val normArName = normalizeArabicMuezzinName(group.arabicName)
    val normPlaceAr = group.placeDetailAr?.let { normalizeArabicForSearch(it) }.orEmpty()
    val normCombinedAr = listOf(normArName, normPlaceAr)
      .filter { it.isNotBlank() }
      .joinToString(" ")
    val normEnName = normalizeEnglishMuezzinName(group.englishName)
    val arWords = normCombinedAr.split(' ').filter { it.isNotBlank() }
    val enWords = normEnName.split(' ').filter { it.isNotBlank() }

    val cleanedArQuery = cleanArTokens.joinToString(" ")
    val cleanedEnQuery = cleanEnTokens.joinToString(" ")

    // Rank 0: exact match
    if ((cleanedArQuery.isNotEmpty() && normArName == cleanedArQuery) ||
      (cleanedEnQuery.isNotEmpty() && normEnName == cleanedEnQuery)
    ) {
      return 0
    }

    // Rank 1: prefix match on full name
    if ((cleanedArQuery.isNotEmpty() && normArName.startsWith(cleanedArQuery)) ||
      (cleanedEnQuery.isNotEmpty() && normEnName.startsWith(cleanedEnQuery))
    ) {
      return 1
    }

    // Check Arabic tokens against Arabic name + place first, or English tokens against English name
    val arMatchesWordPrefix = cleanArTokens.isNotEmpty() && arWords.isNotEmpty() &&
      cleanArTokens.all { q -> arWords.any { w -> w.startsWith(q) } }
    val enMatchesWordPrefix = cleanEnTokens.isNotEmpty() && enWords.isNotEmpty() &&
      cleanEnTokens.all { q -> enWords.any { w -> w.startsWith(q) } }
    if (arMatchesWordPrefix || enMatchesWordPrefix) {
      return 2
    }

    val arMatchesSubstring = cleanArTokens.isNotEmpty() && normCombinedAr.isNotEmpty() &&
      cleanArTokens.all { q -> normCombinedAr.contains(q) }
    val enMatchesSubstring = cleanEnTokens.isNotEmpty() && normEnName.isNotEmpty() &&
      cleanEnTokens.all { q -> normEnName.contains(q) }
    if (arMatchesSubstring || enMatchesSubstring) {
      return 3
    }

    return -1
  }

  fun searchAndRankGroups(groups: List<MuezzinGroup>, rawQuery: String): List<MuezzinGroup> {
    if (rawQuery.isBlank()) return groups
    return groups.mapIndexedNotNull { idx, grp ->
      val score = searchScore(grp, rawQuery)
      if (score >= 0) Triple(score, idx, grp) else null
    }.sortedWith(compareBy<Triple<Int, Int, MuezzinGroup>>({ it.first }, { it.second }))
      .map { it.third }
  }

  fun matchesSearchQuery(group: MuezzinGroup, rawQuery: String): Boolean {
    return searchScore(group, rawQuery) >= 0
  }

  fun selectRecordingForPrayer(
    group: MuezzinGroup,
    preferredRecording: AdhanRecordingItem,
    prayerType: PrayerType,
  ): AdhanRecordingItem {
    if (prayerType == PrayerType.FAJR) {
      return group.recordings.firstOrNull { it.isFajr } ?: preferredRecording
    }
    return preferredRecording
  }
}

class AdhanSoundRepository(private val context: Context) {

  companion object {
    const val CUSTOM_ADHAN_ID_PREFIX = "usr_"
    const val CUSTOM_GROUP_ID_PREFIX = "usr_grp_"
    const val MAX_CUSTOM_ADHAN_BYTES = 15L * 1024L * 1024L

    const val CURATED_MUSTAFA_RAST_GROUP_ID = "curated_mustafa_ismail_rast"
    const val CURATED_MUSTAFA_RAST_RECORDING_ID = "curated_rec_mustafa_ismail_rast"
    const val CURATED_MUSTAFA_RAST_NAME_AR = "الشيخ مصطفى إسماعيل – مقام الراست"
    const val CURATED_MUSTAFA_RAST_NOTE_AR = "مقام الراست"
    const val CURATED_MUSTAFA_RAST_FILE_NAME = "mustafa_ismail_rast.m4a"
    const val CURATED_MUSTAFA_RAST_URL =
      "https://raw.githubusercontent.com/zakariyamhamad971-glitch/quran-mushafs/main/mustafa_ismail_rast.m4a"
    const val CURATED_MUSTAFA_RAST_ESTIMATED_BYTES = 4_823_450L
    const val MIN_CURATED_M4A_BYTES = 1_000_000L

    fun isCuratedM4aRecording(muezzinId: String, fileName: String? = null): Boolean {
      return muezzinId == CURATED_MUSTAFA_RAST_RECORDING_ID ||
        fileName?.endsWith(".m4a", ignoreCase = true) == true
    }

    fun buildCuratedMustafaRastGroup(): MuezzinGroup {
      val rec = AdhanRecordingItem(
        id = CURATED_MUSTAFA_RAST_RECORDING_ID,
        fileName = CURATED_MUSTAFA_RAST_FILE_NAME,
        arabicTitle = "أذان بمقام الراست",
        recordingNumber = 1,
        isFajr = false,
        isHq = true,
        countryAr = "مصر",
        placeDetailAr = CURATED_MUSTAFA_RAST_NOTE_AR,
        sizeBytes = CURATED_MUSTAFA_RAST_ESTIMATED_BYTES,
        primaryUrl = CURATED_MUSTAFA_RAST_URL,
        fallbackUrl = CURATED_MUSTAFA_RAST_URL,
      )
      return MuezzinGroup(
        id = CURATED_MUSTAFA_RAST_GROUP_ID,
        arabicName = CURATED_MUSTAFA_RAST_NAME_AR,
        englishName = "Mustafa Ismail Maqam Rast",
        countryAr = "مصر",
        placeDetailAr = CURATED_MUSTAFA_RAST_NOTE_AR,
        hasFajr = false,
        hasNonFajr = true,
        recordings = listOf(rec),
      )
    }

    fun prependCuratedGroups(groups: List<MuezzinGroup>): List<MuezzinGroup> {
      val curated = buildCuratedMustafaRastGroup()
      val remaining = groups.filterNot { it.id == curated.id }
      return listOf(curated) + remaining
    }

    fun validateDownloadedAudioFile(file: File, isM4a: Boolean): String? {
      if (!file.exists()) return "ملف الصوت غير موجود"
      val size = file.length()
      if (isM4a) {
        if (size <= MIN_CURATED_M4A_BYTES) {
          return "حجم ملف الأذان (.m4a) غير مكتمل"
        }
        val header = ByteArray(8)
        val readCount = runCatching {
          file.inputStream().use { input ->
            var total = 0
            while (total < header.size) {
              val n = input.read(header, total, header.size - total)
              if (n <= 0) break
              total += n
            }
            total
          }
        }.getOrDefault(0)
        val hasFtyp = readCount >= 8 &&
          header[4] == 'f'.code.toByte() &&
          header[5] == 't'.code.toByte() &&
          header[6] == 'y'.code.toByte() &&
          header[7] == 'p'.code.toByte()
        if (!hasFtyp) {
          return "الملف المحمّل ليس بصيغة M4A صالحة"
        }
        return null
      }
      if (size < 4096L) {
        return "حجم ملف الصوت غير مكتمل"
      }
      return null
    }
  }

  private fun muezzinsDir(): File {
    val dir = File(context.filesDir, "muezzins")
    if (!dir.exists()) dir.mkdirs()
    return dir
  }

  private fun customAdhanDir(): File {
    val dir = File(context.filesDir, "custom_adhan")
    if (!dir.exists()) dir.mkdirs()
    return dir
  }

  private fun customAdhanIndexFile(): File = File(customAdhanDir(), "custom_adhan_v1.json")

  fun getCustomAdhanAudioFile(fileName: String): File {
    val safeName = File(fileName).name.replace(Regex("[^a-zA-Z0-9._-]"), "_")
    return File(customAdhanDir(), safeName)
  }

  private fun listingCacheFile(): File = File(muezzinsDir(), "kiwifu_listing_v1.json")

  private fun downloadedMetaFile(): File = File(muezzinsDir(), "downloaded_meta_v1.json")

  suspend fun loadMuezzinGroups(forceRefresh: Boolean = false): MuezzinCatalogSnapshot =
    withContext(Dispatchers.IO) {
      val cacheFile = listingCacheFile()
      val cachedFiles = if (!forceRefresh) readCachedListing() else emptyList()
      if (cachedFiles.isNotEmpty() && !isCacheStale(cacheFile)) {
        val groups = prependCuratedGroups(KiwifuAdhanParser.parseListingToGroups(cachedFiles))
        return@withContext MuezzinCatalogSnapshot(
          groups = groups,
          countries = extractOrderedCountries(groups),
          isFromCache = true,
          loadError = null,
        )
      }

      val fetched = runCatching { fetchKiwifuFileListing() }.getOrElse { emptyList() }
      if (fetched.isNotEmpty()) {
        writeCachedListing(fetched)
        val groups = prependCuratedGroups(KiwifuAdhanParser.parseListingToGroups(fetched))
        return@withContext MuezzinCatalogSnapshot(
          groups = groups,
          countries = extractOrderedCountries(groups),
          isFromCache = false,
          loadError = null,
        )
      }

      val staleCached = if (cachedFiles.isNotEmpty()) cachedFiles else readCachedListing()
      if (staleCached.isNotEmpty()) {
        val groups = prependCuratedGroups(KiwifuAdhanParser.parseListingToGroups(staleCached))
        return@withContext MuezzinCatalogSnapshot(
          groups = groups,
          countries = extractOrderedCountries(groups),
          isFromCache = true,
          loadError = "تعذر تحديث القائمة عبر الإنترنت، تم عرض القائمة المحفوظة.",
        )
      }

      val offlineFiles = readDownloadedOfflineFiles()
      val offlineParsed = KiwifuAdhanParser.parseListingToGroups(offlineFiles)
      val offlineGroups = prependCuratedGroups(offlineParsed)
      MuezzinCatalogSnapshot(
        groups = offlineGroups,
        countries = extractOrderedCountries(offlineGroups),
        isFromCache = true,
        loadError = if (offlineParsed.isEmpty() && !isMuezzinDownloaded(CURATED_MUSTAFA_RAST_RECORDING_ID)) {
          "تعذر الاتصال بمستودع Kiwifu/adhan-mp3. تحقق من الشبكة واضغط تحديث."
        } else {
          "تعذر الاتصال بالإنترنت، تم عرض الملفات المحفوظة وإدخال مقام الراست."
        },
      )
    }

  suspend fun loadRegistry(forceRefresh: Boolean = false): AdhanSoundRegistrySnapshot {
    val catalog = loadMuezzinGroups(forceRefresh = forceRefresh)
    val flatEntries = catalog.groups.flatMap { grp ->
      grp.recordings.map { rec ->
        AdhanSoundRegistryEntry(
          id = rec.id,
          nameAr = rec.arabicTitle,
          muezzinAr = grp.arabicName,
          sourceType = "github_kiwifu",
          license = "Free for Islamic apps & personal use",
          attribution = KiwifuAdhanParser.ATTRIBUTION_TEXT,
          audioUrl = rec.primaryUrl,
        )
      }
    }
    return AdhanSoundRegistrySnapshot(
      version = "3.0.0",
      license = "Free for Islamic apps and personal use",
      attribution = KiwifuAdhanParser.ATTRIBUTION_TEXT,
      sounds = flatEntries,
      isFromCache = catalog.isFromCache,
      loadError = catalog.loadError,
    )
  }

  private fun extractOrderedCountries(groups: List<MuezzinGroup>): List<String> {
    val all = groups.map { it.countryAr }.filter { it.isNotBlank() }.distinct()
    val preferred = listOf("مصر", "السعودية")
    val first = preferred.filter { it in all }
    val rest = all.filterNot { it in preferred || it == "أخرى" }.sorted()
    val other = if ("أخرى" in all) listOf("أخرى") else emptyList()
    return first + rest + other
  }

  private fun isCacheStale(file: File): Boolean {
    if (!file.exists()) return true
    val ageMs = System.currentTimeMillis() - file.lastModified()
    return ageMs > 7L * 24L * 60L * 60L * 1000L
  }

  private fun fetchKiwifuFileListing(): List<KiwifuRemoteFile> {
    // 1) Try jsDelivr package listing first
    val jsDelivrFiles = runCatching {
      val req = Request.Builder()
        .url(KiwifuAdhanParser.JSDELIVR_LISTING_URL)
        .header("Accept", "application/json")
        .build()
      QuranApiClient.okHttpClient.newCall(req).execute().use { resp ->
        if (!resp.isSuccessful) return@runCatching emptyList()
        val body = resp.body?.string().orEmpty()
        if (body.isBlank()) emptyList() else KiwifuAdhanParser.parseJsDelivrListingJson(body)
      }
    }.getOrElse { emptyList() }
    if (jsDelivrFiles.isNotEmpty()) return jsDelivrFiles

    // 2) Fall back to GitHub contents API
    val githubFiles = runCatching {
      val req = Request.Builder()
        .url(KiwifuAdhanParser.GITHUB_CONTENTS_URL)
        .header("Accept", "application/vnd.github+json")
        .header("User-Agent", "Qabasat-Android")
        .build()
      QuranApiClient.okHttpClient.newCall(req).execute().use { resp ->
        if (!resp.isSuccessful) return@runCatching emptyList()
        val body = resp.body?.string().orEmpty()
        if (body.isBlank()) emptyList() else KiwifuAdhanParser.parseGitHubContentsJson(body)
      }
    }.getOrElse { emptyList() }

    return githubFiles
  }

  private fun readCachedListing(): List<KiwifuRemoteFile> {
    val file = listingCacheFile()
    if (!file.exists()) return emptyList()
    return runCatching {
      val root = JSONObject(file.readText())
      val arr = root.optJSONArray("files") ?: return emptyList()
      buildList {
        for (i in 0 until arr.length()) {
          val obj = arr.optJSONObject(i) ?: continue
          val name = obj.optString("name", "").trim()
          if (name.endsWith(".mp3", ignoreCase = true)) {
            add(
              KiwifuRemoteFile(
                fileName = name,
                sizeBytes = obj.optLong("size", 0L).coerceAtLeast(0L),
              ),
            )
          }
        }
      }
    }.getOrElse {
      runCatching { file.delete() }
      emptyList()
    }
  }

  private fun writeCachedListing(files: List<KiwifuRemoteFile>) {
    runCatching {
      val arr = JSONArray()
      for (item in files) {
        arr.put(
          JSONObject().apply {
            put("name", item.fileName)
            put("size", item.sizeBytes)
          },
        )
      }
      val root = JSONObject().apply {
        put("source", "Kiwifu/adhan-mp3@main")
        put("cached_at", System.currentTimeMillis())
        put("files", arr)
      }
      listingCacheFile().writeText(root.toString())
    }
  }

  private fun recordDownloadedMeta(recording: AdhanRecordingItem) {
    runCatching {
      val metaFile = downloadedMetaFile()
      val root = if (metaFile.exists()) {
        runCatching { JSONObject(metaFile.readText()) }.getOrElse {
          metaFile.delete()
          JSONObject()
        }
      } else {
        JSONObject()
      }
      root.put(
        recording.id,
        JSONObject().apply {
          put("name", recording.fileName)
          put("size", recording.sizeBytes)
        },
      )
      metaFile.writeText(root.toString())
    }
  }

  private fun readDownloadedOfflineFiles(): List<KiwifuRemoteFile> {
    val dir = muezzinsDir()
    val metaObj = downloadedMetaFile().takeIf { it.exists() }?.let { metaFile ->
      runCatching { JSONObject(metaFile.readText()) }.getOrElse {
        runCatching { metaFile.delete() }
        null
      }
    }
    return dir.listFiles()
      ?.filter { it.isFile && it.extension.equals("mp3", ignoreCase = true) && it.length() > 4096L }
      ?.mapNotNull { file ->
        val id = file.nameWithoutExtension
        val meta = metaObj?.optJSONObject(id)
        val realName = meta?.optString("name", "")?.takeIf { it.isNotBlank() }
        if (realName != null) {
          KiwifuRemoteFile(
            fileName = realName,
            sizeBytes = meta.optLong("size", file.length()).coerceAtLeast(file.length()),
          )
        } else {
          null
        }
      }
      .orEmpty()
  }

  fun persistReadPermissionAndResolveName(uri: Uri): String? {
    runCatching {
      context.contentResolver.takePersistableUriPermission(
        uri,
        Intent.FLAG_GRANT_READ_URI_PERMISSION,
      )
    }
    return queryDisplayName(uri)
  }

  fun queryDisplayName(uri: Uri): String? {
    return runCatching {
      context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
        ?.use { cursor ->
          if (cursor.moveToFirst()) {
            val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (idx >= 0) cursor.getString(idx)?.takeIf { it.isNotBlank() } else null
          } else {
            null
          }
        }
    }.getOrNull() ?: uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() }
  }

  private fun queryUriSize(uri: Uri): Long? {
    return runCatching {
      context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)
        ?.use { cursor ->
          if (cursor.moveToFirst()) {
            val idx = cursor.getColumnIndex(OpenableColumns.SIZE)
            if (idx >= 0 && !cursor.isNull(idx)) cursor.getLong(idx) else null
          } else {
            null
          }
        }
    }.getOrNull()
  }

  fun loadCustomAdhansSync(): List<CustomAdhanEntry> {
    val file = customAdhanIndexFile()
    if (!file.exists() || file.length() == 0L) return emptyList()
    return runCatching {
      val root = JSONObject(file.readText(Charsets.UTF_8))
      val arr = root.optJSONArray("entries") ?: return emptyList()
      buildList {
        for (i in 0 until arr.length()) {
          val obj = arr.optJSONObject(i) ?: continue
          val id = obj.optString("id", "").trim()
          val fileName = obj.optString("fileName", "").trim()
          val muezzinName = obj.optString("muezzinName", "").trim()
          if (id.isBlank() || fileName.isBlank() || muezzinName.isBlank()) continue
          val localAudio = getCustomAdhanAudioFile(fileName)
          if (!localAudio.exists() || localAudio.length() <= 0L) continue
          add(
            CustomAdhanEntry(
              id = id,
              fileName = fileName,
              muezzinName = muezzinName,
              note = obj.optString("note", "").trim().takeIf { it.isNotBlank() },
              scope = CustomAdhanScope.fromKey(obj.optString("scope")),
              sizeBytes = obj.optLong("sizeBytes", localAudio.length()).coerceAtLeast(localAudio.length()),
              addedAtMs = obj.optLong("addedAtMs", 0L),
            ),
          )
        }
      }.sortedByDescending { it.addedAtMs }
    }.getOrElse {
      runCatching { file.delete() }
      emptyList()
    }
  }

  suspend fun loadCustomAdhans(): List<CustomAdhanEntry> = withContext(Dispatchers.IO) {
    loadCustomAdhansSync()
  }

  private fun writeCustomAdhansSync(entries: List<CustomAdhanEntry>) {
    val dir = customAdhanDir()
    val arr = JSONArray()
    for (entry in entries) {
      arr.put(
        JSONObject().apply {
          put("id", entry.id)
          put("fileName", entry.fileName)
          put("muezzinName", entry.muezzinName)
          if (!entry.note.isNullOrBlank()) put("note", entry.note)
          put("scope", entry.scope.name)
          put("sizeBytes", entry.sizeBytes)
          put("addedAtMs", entry.addedAtMs)
        },
      )
    }
    val root = JSONObject().apply {
      put("version", 1)
      put("entries", arr)
    }
    val indexFile = customAdhanIndexFile()
    val tmp = File(dir, "custom_adhan_v1.json.tmp")
    tmp.writeText(root.toString(), Charsets.UTF_8)
    if (!tmp.renameTo(indexFile)) {
      indexFile.writeText(root.toString(), Charsets.UTF_8)
      tmp.delete()
    }
  }

  suspend fun saveCustomAdhanFromUri(
    uri: Uri,
    muezzinName: String,
    note: String?,
    scope: CustomAdhanScope,
  ): Result<CustomAdhanEntry> = withContext(Dispatchers.IO) {
    runCatching {
      val reportedSize = queryUriSize(uri)
      if (reportedSize != null && reportedSize > MAX_CUSTOM_ADHAN_BYTES) {
        error("حجم الملف يتجاوز الحد الأقصى (١٥ ميجابايت)")
      }
      val mimeType = runCatching { context.contentResolver.getType(uri) }.getOrNull()
      val originalName = queryDisplayName(uri) ?: "custom_adhan.mp3"
      val stream = context.contentResolver.openInputStream(uri)
        ?: error("تعذر فتح الملف الصوتي المختار")
      stream.use { input ->
        saveCustomAdhanFromStream(
          input = input,
          originalFileName = originalName,
          mimeType = mimeType,
          muezzinName = muezzinName,
          note = note,
          scope = scope,
        ).getOrThrow()
      }
    }
  }

  suspend fun saveCustomAdhanFromStream(
    input: InputStream,
    originalFileName: String,
    mimeType: String?,
    muezzinName: String,
    note: String?,
    scope: CustomAdhanScope,
  ): Result<CustomAdhanEntry> = withContext(Dispatchers.IO) {
    runCatching {
      val trimmedName = muezzinName.trim()
      require(trimmedName.isNotBlank()) { "يرجى إدخال اسم المؤذن" }
      if (!mimeType.isNullOrBlank() && !mimeType.startsWith("audio/", ignoreCase = true) &&
        mimeType != "application/ogg" && mimeType != "application/octet-stream"
      ) {
        error("الملف المختار ليس ملفاً صوتياً صالحاً")
      }

      val now = System.currentTimeMillis()
      val id = "${CUSTOM_ADHAN_ID_PREFIX}${now}_${(0..9999).random()}"
      val ext = originalFileName.substringAfterLast('.', "").lowercase(Locale.ROOT)
        .takeIf { it in setOf("mp3", "m4a", "aac", "ogg", "oga", "wav", "flac", "opus", "3gp", "amr") }
        ?: "mp3"
      val destFileName = "${id}.$ext"
      val destFile = getCustomAdhanAudioFile(destFileName)
      val tmpFile = File(customAdhanDir(), "$destFileName.tmp")

      var totalBytes = 0L
      val headerBuf = ByteArray(16)
      var headerLen = 0
      try {
        FileOutputStream(tmpFile).use { output ->
          val buf = ByteArray(16 * 1024)
          while (true) {
            val read = input.read(buf)
            if (read <= 0) break
            if (headerLen < headerBuf.size) {
              val copyLen = minOf(read, headerBuf.size - headerLen)
              System.arraycopy(buf, 0, headerBuf, headerLen, copyLen)
              headerLen += copyLen
            }
            totalBytes += read
            if (totalBytes > MAX_CUSTOM_ADHAN_BYTES) {
              error("حجم الملف يتجاوز الحد الأقصى (١٥ ميجابايت)")
            }
            output.write(buf, 0, read)
          }
          output.flush()
        }
        if (totalBytes <= 0L) {
          error("الملف الصوتي فارغ")
        }
        if (!hasValidAudioSignature(headerBuf, headerLen, mimeType)) {
          error("الملف المختار تالف أو ليس ملفاً صوتياً صالحاً")
        }
        if (destFile.exists()) destFile.delete()
        check(tmpFile.renameTo(destFile)) { "تعذر حفظ الملف الصوتي على الجهاز" }
      } catch (t: Throwable) {
        tmpFile.delete()
        destFile.delete()
        throw t
      }

      val entry = CustomAdhanEntry(
        id = id,
        fileName = destFileName,
        muezzinName = trimmedName,
        note = note?.trim()?.takeIf { it.isNotBlank() },
        scope = scope,
        sizeBytes = totalBytes,
        addedAtMs = now,
      )
      val current = loadCustomAdhansSync().toMutableList()
      current.add(0, entry)
      writeCustomAdhansSync(current)
      entry
    }
  }

  private fun hasValidAudioSignature(header: ByteArray, len: Int, mimeType: String?): Boolean {
    if (len < 3) return false
    val b0 = header[0].toInt() and 0xFF
    val b1 = header[1].toInt() and 0xFF
    val b2 = header[2].toInt() and 0xFF
    // Reject obvious non-audio text/HTML/JSON/PDF headers
    val headText = String(header, 0, minOf(len, 12), Charsets.US_ASCII).trimStart()
    if (headText.startsWith("<") || headText.startsWith("{") || headText.startsWith("[") || headText.startsWith("%PDF")) {
      return false
    }
    // ID3 tag (MP3)
    if (b0 == 'I'.code && b1 == 'D'.code && b2 == '3'.code) return true
    // MPEG audio / ADTS AAC frame sync (0xFF followed by 0xE0..0xFF)
    if (b0 == 0xFF && (b1 and 0xE0) == 0xE0) return true
    // OggS / FLAC / RIFF WAV / AMR / MP4 ftyp
    if (len >= 4) {
      val b3 = header[3].toInt() and 0xFF
      if (b0 == 'O'.code && b1 == 'g'.code && b2 == 'g'.code && b3 == 'S'.code) return true
      if (b0 == 'f'.code && b1 == 'L'.code && b2 == 'a'.code && b3 == 'C'.code) return true
      if (b0 == 'R'.code && b1 == 'I'.code && b2 == 'F'.code && b3 == 'F'.code) return true
      if (b0 == '#'.code && b1 == '!'.code && b2 == 'A'.code && b3 == 'M'.code) return true
    }
    if (len >= 8 &&
      header[4] == 'f'.code.toByte() &&
      header[5] == 't'.code.toByte() &&
      header[6] == 'y'.code.toByte() &&
      header[7] == 'p'.code.toByte()
    ) {
      return true
    }
    return false
  }

  suspend fun renameCustomAdhan(
    id: String,
    newMuezzinName: String,
    newNote: String? = null,
    newScope: CustomAdhanScope? = null,
  ): Result<CustomAdhanEntry> = withContext(Dispatchers.IO) {
    runCatching {
      val trimmed = newMuezzinName.trim()
      require(trimmed.isNotBlank()) { "يرجى إدخال اسم المؤذن" }
      val current = loadCustomAdhansSync().toMutableList()
      val idx = current.indexOfFirst { it.id == id }
      require(idx >= 0) { "تعذر العثور على ملف الأذان" }
      val existing = current[idx]
      val updated = existing.copy(
        muezzinName = trimmed,
        note = newNote?.trim()?.takeIf { it.isNotBlank() } ?: if (newNote == null) existing.note else null,
        scope = newScope ?: existing.scope,
      )
      current[idx] = updated
      writeCustomAdhansSync(current)
      updated
    }
  }

  suspend fun deleteCustomAdhan(id: String): Boolean = withContext(Dispatchers.IO) {
    val current = loadCustomAdhansSync()
    val target = current.firstOrNull { it.id == id } ?: return@withContext false
    runCatching { getCustomAdhanAudioFile(target.fileName).delete() }
    writeCustomAdhansSync(current.filterNot { it.id == id })
    true
  }

  fun toAdhanRecordingItem(entry: CustomAdhanEntry): AdhanRecordingItem {
    val localFile = getCustomAdhanAudioFile(entry.fileName)
    val fileUri = Uri.fromFile(localFile).toString()
    val scopeBadge = if (entry.scope == CustomAdhanScope.FAJR_ONLY) "الفجر فقط" else "كل الصلوات"
    val title = listOfNotNull(
      "ملف محلي • $scopeBadge",
      entry.note?.takeIf { it.isNotBlank() },
    ).joinToString(" • ")
    return AdhanRecordingItem(
      id = entry.id,
      fileName = entry.fileName,
      arabicTitle = title,
      recordingNumber = null,
      isFajr = entry.scope == CustomAdhanScope.FAJR_ONLY,
      isHq = false,
      countryAr = "أذاني",
      placeDetailAr = entry.note,
      sizeBytes = entry.sizeBytes,
      primaryUrl = fileUri,
      fallbackUrl = fileUri,
    )
  }

  fun mergeCustomAdhansWithGroups(
    customEntries: List<CustomAdhanEntry>,
    kiwifuGroups: List<MuezzinGroup>,
  ): Pair<List<MuezzinGroup>, List<MuezzinGroup>> {
    if (customEntries.isEmpty()) return emptyList<MuezzinGroup>() to kiwifuGroups

    val customGroups = customEntries.map { entry ->
      val rec = toAdhanRecordingItem(entry)
      MuezzinGroup(
        id = "$CUSTOM_GROUP_ID_PREFIX${entry.id}",
        arabicName = entry.muezzinName,
        englishName = "",
        countryAr = "أذاني",
        placeDetailAr = entry.note,
        hasFajr = rec.isFajr,
        hasNonFajr = !rec.isFajr,
        recordings = listOf(rec),
      )
    }

    val attachedByGroupId = LinkedHashMap<String, MutableList<AdhanRecordingItem>>()
    for (entry in customEntries) {
      val normCustomAr = KiwifuAdhanParser.normalizeArabicMuezzinName(entry.muezzinName)
      val normCustomEn = KiwifuAdhanParser.normalizeEnglishMuezzinName(entry.muezzinName)
      val matchGroup = kiwifuGroups.firstOrNull { grp ->
        val grpAr = KiwifuAdhanParser.normalizeArabicMuezzinName(grp.arabicName)
        val grpEn = KiwifuAdhanParser.normalizeEnglishMuezzinName(grp.englishName)
        (normCustomAr.isNotBlank() && grpAr.isNotBlank() && grpAr == normCustomAr) ||
          (normCustomEn.isNotBlank() && grpEn.isNotBlank() && grpEn == normCustomEn)
      }
      if (matchGroup != null) {
        attachedByGroupId.getOrPut(matchGroup.id) { mutableListOf() }.add(toAdhanRecordingItem(entry))
      }
    }

    val mergedKiwifu = if (attachedByGroupId.isEmpty()) {
      kiwifuGroups
    } else {
      kiwifuGroups.map { grp ->
        val extra = attachedByGroupId[grp.id]
        if (extra.isNullOrEmpty()) grp
        else {
          val combined = extra + grp.recordings
          grp.copy(
            hasFajr = combined.any { it.isFajr },
            hasNonFajr = combined.any { !it.isFajr },
            recordings = combined,
          )
        }
      }
    }

    return customGroups to mergedKiwifu
  }

  fun getLocalMuezzinAudioFile(muezzinId: String): File {
    if (muezzinId.startsWith(CUSTOM_ADHAN_ID_PREFIX)) {
      val customMatch = loadCustomAdhansSync().firstOrNull { it.id == muezzinId }
      if (customMatch != null) {
        return getCustomAdhanAudioFile(customMatch.fileName)
      }
    }
    if (muezzinId == CURATED_MUSTAFA_RAST_RECORDING_ID) {
      return File(muezzinsDir(), "$CURATED_MUSTAFA_RAST_RECORDING_ID.m4a")
    }
    val safeId = muezzinId.replace(Regex("[^a-zA-Z0-9_-]"), "_").take(80)
    return File(muezzinsDir(), "$safeId.mp3")
  }

  fun isMuezzinDownloaded(muezzinId: String): Boolean {
    val file = getLocalMuezzinAudioFile(muezzinId)
    return if (muezzinId.startsWith(CUSTOM_ADHAN_ID_PREFIX)) {
      file.exists() && file.length() > 0L
    } else if (isCuratedM4aRecording(muezzinId, file.name)) {
      validateDownloadedAudioFile(file, isM4a = true) == null
    } else {
      file.exists() && file.length() > 4096L
    }
  }

  suspend fun downloadRecording(
    recording: AdhanRecordingItem,
    onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit = { _, _ -> },
  ): Result<File> = withContext(Dispatchers.IO) {
    runCatching {
      val dest = getLocalMuezzinAudioFile(recording.id)
      val isM4a = isCuratedM4aRecording(recording.id, recording.fileName)
      if (dest.exists() &&
        validateDownloadedAudioFile(dest, isM4a = isM4a) == null &&
        (isM4a || recording.sizeBytes <= 0L || dest.length() >= recording.sizeBytes)
      ) {
        recordDownloadedMeta(recording)
        onProgress(dest.length(), dest.length())
        return@runCatching dest
      }

      val partFile = File(dest.parentFile, "${dest.name}.part")
      var lastError: Throwable? = null
      val urls = listOf(recording.primaryUrl, recording.fallbackUrl).distinct()

      for (url in urls) {
        val attempt = runCatching {
          executeResumableDownload(
            url = url,
            partFile = partFile,
            expectedTotal = if (isM4a) 0L else recording.sizeBytes,
            onProgress = onProgress,
          )
          val validationError = validateDownloadedAudioFile(partFile, isM4a = isM4a)
          if (validationError != null) {
            partFile.delete()
            error(validationError)
          }
        }
        if (attempt.isSuccess) {
          if (dest.exists()) dest.delete()
          check(partFile.renameTo(dest)) { "تعذر حفظ ملف الأذان" }
          recordDownloadedMeta(recording)
          return@runCatching dest
        } else {
          lastError = attempt.exceptionOrNull()
        }
      }
      throw lastError ?: IllegalStateException("تعذر تنزيل ملف الأذان")
    }
  }

  private fun executeResumableDownload(
    url: String,
    partFile: File,
    expectedTotal: Long,
    onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit,
  ) {
    val existingBytes = if (partFile.exists()) partFile.length() else 0L
    val shouldResume = existingBytes > 0L && (expectedTotal <= 0L || existingBytes < expectedTotal)

    val reqBuilder = Request.Builder()
      .url(url)
      .header("User-Agent", "Qabasat-Android")
    if (shouldResume) {
      reqBuilder.header("Range", "bytes=$existingBytes-")
    }

    QuranApiClient.okHttpClient.newCall(reqBuilder.build()).execute().use { resp ->
      if (resp.code == 416 && shouldResume) {
        partFile.delete()
        executeResumableDownload(
          url = url,
          partFile = partFile,
          expectedTotal = expectedTotal,
          onProgress = onProgress,
        )
        return
      }
      if (!resp.isSuccessful && resp.code != 206) {
        error("فشل التنزيل (${resp.code})")
      }
      val contentType = resp.header("Content-Type").orEmpty().lowercase(Locale.ROOT)
      if (contentType.contains("text/html") || contentType.contains("application/json")) {
        error("الرابط لا يحتوي على ملف صوتي صالح")
      }
      val body = resp.body ?: error("بيانات الصوت فارغة")
      val isAppend = resp.code == 206 && shouldResume
      val baseOffset = if (isAppend) existingBytes else 0L
      val totalBytes = when {
        expectedTotal > 0L -> expectedTotal
        body.contentLength() > 0L -> baseOffset + body.contentLength()
        else -> 0L
      }

      onProgress(baseOffset, totalBytes)
      body.byteStream().use { input ->
        FileOutputStream(partFile, isAppend).use { output ->
          val buffer = ByteArray(16 * 1024)
          var written = baseOffset
          var read: Int
          while (input.read(buffer).also { read = it } != -1) {
            output.write(buffer, 0, read)
            written += read
            onProgress(written, totalBytes)
          }
          output.flush()
        }
      }
    }
  }

  suspend fun downloadMuezzinAudio(entry: AdhanSoundRegistryEntry): Result<File> {
    val url = entry.audioUrl ?: return Result.failure(IllegalStateException("لا يوجد رابط صوتي"))
    return downloadRecording(
      AdhanRecordingItem(
        id = entry.id,
        fileName = "${entry.id}.mp3",
        arabicTitle = entry.nameAr,
        recordingNumber = null,
        isFajr = entry.nameAr.contains("فجر"),
        isHq = false,
        countryAr = null,
        placeDetailAr = null,
        sizeBytes = 0L,
        primaryUrl = url,
        fallbackUrl = url,
      ),
    )
  }

  fun deleteDownloadedMuezzin(muezzinId: String): Boolean {
    val file = getLocalMuezzinAudioFile(muezzinId)
    val part = File(file.parentFile, "${file.name}.part")
    if (part.exists()) part.delete()
    return if (file.exists()) file.delete() else true
  }

  fun resolvePlayableUri(
    config: PrayerAlarmConfig,
    prayerType: PrayerType? = null,
  ): Uri? {
    if (config.mode == PrayerAlarmMode.SILENT) return null
    if (config.mode == PrayerAlarmMode.MUEZZIN) {
      // 1) If Fajr and we have cached catalog + muezzinGroupId, check if a downloaded Fajr recording exists
      if (prayerType == PrayerType.FAJR && !config.muezzinGroupId.isNullOrBlank()) {
        val cachedFiles = readCachedListing()
        if (cachedFiles.isNotEmpty()) {
          val grp = KiwifuAdhanParser.parseListingToGroups(cachedFiles)
            .firstOrNull { it.id == config.muezzinGroupId }
          val fajrRec = grp?.recordings?.firstOrNull { it.isFajr }
          if (fajrRec != null) {
            val fajrFile = getLocalMuezzinAudioFile(fajrRec.id)
            if (fajrFile.exists() && fajrFile.length() > 4096L) {
              return Uri.fromFile(fajrFile)
            }
          }
        }
      }
      // 2) Configured recording local file
      if (!config.muezzinId.isNullOrBlank()) {
        val localFile = getLocalMuezzinAudioFile(config.muezzinId)
        val isM4a = isCuratedM4aRecording(config.muezzinId, localFile.name)
        val isLocalValid = if (isM4a) {
          validateDownloadedAudioFile(localFile, isM4a = true) == null
        } else {
          localFile.exists() && localFile.length() > 4096L
        }
        if (isLocalValid) {
          return Uri.fromFile(localFile)
        }
      }
      // 3) Remote fallback URL only if local file doesn't exist
      if (!config.customUri.isNullOrBlank() &&
        (config.customUri.startsWith("http://") || config.customUri.startsWith("https://"))
      ) {
        return runCatching { Uri.parse(config.customUri) }.getOrNull()
      }
    }
    if (config.mode == PrayerAlarmMode.CUSTOM_URI && !config.customUri.isNullOrBlank()) {
      val parsed = runCatching { Uri.parse(config.customUri) }.getOrNull()
      if (parsed != null) {
        if (parsed.scheme == "file") {
          val file = parsed.path?.let { File(it) }
          if (file != null && file.exists() && file.length() > 0L) {
            return parsed
          }
        } else if (isUriReadable(parsed)) {
          return parsed
        }
      }
      if (!config.recordingFileName.isNullOrBlank()) {
        val localCustom = getCustomAdhanAudioFile(config.recordingFileName)
        if (localCustom.exists() && localCustom.length() > 0L) {
          return Uri.fromFile(localCustom)
        }
      }
    }
    return resolveSystemDefaultAlarmUri()
  }

  fun resolveSystemDefaultAlarmUri(): Uri? {
    return RingtoneManager.getActualDefaultRingtoneUri(context, RingtoneManager.TYPE_ALARM)
      ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
      ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
      ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
  }

  private fun isUriReadable(uri: Uri): Boolean {
    return runCatching {
      context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { true } ?: false
    }.getOrDefault(false)
  }

  suspend fun loadKiwifuMuezzinNamesForCredits(): List<String> = withContext(Dispatchers.IO) {
    val cached = readCachedListing()
    val files = if (cached.isNotEmpty()) cached else readDownloadedOfflineFiles()
    if (files.isEmpty()) return@withContext emptyList()
    KiwifuAdhanParser.parseListingToGroups(files)
      .map { grp ->
        if (grp.countryAr.isNotBlank() && grp.countryAr != "أخرى") {
          "${grp.arabicName} (${grp.countryAr})"
        } else {
          grp.arabicName
        }
      }
  }

  suspend fun loadAdhanCredits(): List<CreditSourceInfo> {
    val muezzinNames = loadKiwifuMuezzinNamesForCredits()
    val muezzinSummary = if (muezzinNames.isNotEmpty()) {
      "أصوات المؤذنين المتاحة (${PrayerFormatters.toArabicIndicDigits(muezzinNames.size)}): " +
        muezzinNames.joinToString(" • ")
    } else {
      "تُجلب أسماء المؤذنين والتسجيلات مباشرة من المستودع وتُحفظ محلياً."
    }
    return buildList {
      add(
        CreditSourceInfo(
          id = "batoulapps_adhan2",
          title = "مكتبة حساب مواقيت الصلاة (Adhan for Kotlin)",
          organization = "Batoul Apps (batoulapps/adhan-java / adhan2)",
          url = "https://github.com/batoulapps/adhan-java",
          license = "MIT License",
          usage = "حساب مواقيت الصلاة الفلكية محلياً على الجهاز دون إنترنت (نسخة adhan2 0.0.6).",
        ),
      )
      add(
        CreditSourceInfo(
          id = "adhan_sounds_registry",
          title = "مكتبة أصوات المؤذنين",
          organization = KiwifuAdhanParser.ATTRIBUTION_TEXT,
          url = "https://github.com/Kiwifu/adhan-mp3",
          license = "Free for Islamic apps and personal use",
          usage = muezzinSummary,
        ),
      )
      add(
        CreditSourceInfo(
          id = "user_custom_adhan_files",
          title = "أذان من ملفات المستخدم",
          organization = "ملفات صوتية محلية يضيفها المستخدم من جهازه",
          url = "",
          license = "استخدام شخصي على الجهاز",
          usage = "تُحفظ ملفات الأذان المضافة يدوياً في تخزين التطبيق الخاص ضمن قسم «أذاني» وتعمل دون اتصال بالإنترنت.",
        ),
      )
    }
  }

  data class DebugHeadCheckResult(
    val totalFiles: Int,
    val okCount: Int,
    val failed404Files: List<String>,
    val otherFailedFiles: List<String>,
  )

  suspend fun runDebugHeadChecks(): DebugHeadCheckResult = withContext(Dispatchers.IO) {
    val snapshot = loadMuezzinGroups(forceRefresh = false)
    val allRecordings = snapshot.groups.flatMap { it.recordings }
    var okCount = 0
    val failed404 = mutableListOf<String>()
    val otherFailed = mutableListOf<String>()
    for (rec in allRecordings) {
      var recOk = false
      var saw404 = false
      for (url in listOf(rec.primaryUrl, rec.fallbackUrl).distinct()) {
        val code = runCatching {
          val req = Request.Builder()
            .url(url)
            .head()
            .header("User-Agent", "Qabasat-Android")
            .build()
          QuranApiClient.okHttpClient.newCall(req).execute().use { it.code }
        }.getOrDefault(-1)
        if (code in 200..299) {
          recOk = true
          break
        } else if (code == 404) {
          saw404 = true
        }
      }
      if (recOk) {
        okCount++
      } else if (saw404) {
        failed404.add(rec.fileName)
      } else {
        otherFailed.add(rec.fileName)
      }
    }
    DebugHeadCheckResult(
      totalFiles = allRecordings.size,
      okCount = okCount,
      failed404Files = failed404,
      otherFailedFiles = otherFailed,
    )
  }
}
