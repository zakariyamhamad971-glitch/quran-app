package com.example.data.quran

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.Immutable
import androidx.core.text.HtmlCompat
import com.example.data.storage.ResolvedStorageFile
import com.example.data.storage.StorageCategory
import com.example.data.storage.StorageLocationManager
import com.example.data.storage.StorageTarget
import com.example.data.storage.StorageTargetKind
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.util.Locale

enum class InsightSourceType(val key: String, val labelAr: String) {
  TAFSIR("tafsir", "تفسير"),
  TRANSLATION("translation", "ترجمة"),
  IRAB("irab", "إعراب"),
  WORD_MEANINGS("word-meanings", "معاني الكلمات");

  companion object {
    fun fromKey(raw: String?): InsightSourceType {
      val norm = raw?.trim()?.lowercase(Locale.ROOT).orEmpty()
      return entries.firstOrNull { it.key == norm } ?: TAFSIR
    }
  }
}

@Immutable
data class InsightRegistryProvider(
  val id: String,
  val nameAr: String,
  val language: String,
  val type: InsightSourceType,
  val editionsUrl: String,
  val urlPattern: String,
  val version: String,
  val license: String,
  val attribution: String,
)

@Immutable
data class TafsirEditionInfo(
  val id: String,
  val providerId: String,
  val slug: String,
  val nameAr: String,
  val authorName: String,
  val languageKey: String,
  val languageLabelAr: String,
  val type: InsightSourceType,
  val urlPattern: String,
  val version: String,
  val license: String,
  val attribution: String,
  val sourceName: String,
)

@Immutable
data class DownloadedTafsirEdition(
  val editionId: String,
  val providerId: String,
  val slug: String,
  val nameAr: String,
  val authorName: String,
  val languageKey: String,
  val languageLabelAr: String,
  val type: InsightSourceType,
  val version: String,
  val license: String,
  val attribution: String,
  val sourceName: String,
  val completedSurahs: Int,
  val totalSurahs: Int,
  val downloadedBytes: Long,
  val isComplete: Boolean,
)

@Immutable
data class TafsirDownloadState(
  val editionId: String,
  val isDownloading: Boolean = false,
  val isUpdating: Boolean = false,
  val completedSurahs: Int = 0,
  val totalSurahs: Int = 114,
  val downloadedBytes: Long = 0L,
  val errorMessage: String? = null,
) {
  val progressFraction: Float
    get() = if (totalSurahs <= 0) 0f else (completedSurahs.toFloat() / totalSurahs.toFloat()).coerceIn(0f, 1f)
}

@Immutable
data class TafsirCatalogUiState(
  val availableEditions: List<TafsirEditionInfo> = emptyList(),
  val downloadedEditions: List<DownloadedTafsirEdition> = emptyList(),
  val isLoading: Boolean = false,
  val errorMessage: String? = null,
)

class TafsirRegistryRepository(
  private val context: Context,
  private val scope: CoroutineScope,
  private val storageManager: StorageLocationManager? = StorageLocationManager.getInstance(context),
) {
  companion object {
    private const val REGISTRY_ASSET = "tafsir_registry.json"
    private const val ROOT_DIR = "tafsir_editions"
    private const val META_FILE = "meta.json"
    private const val CATALOG_CACHE_FILE = "editions_catalog_cache.json"
    private const val TOTAL_SURAHS = 114
    private const val CONCURRENT_SURAH_DOWNLOADS = 4

    private val SUP_REGEX = Regex("<sup[^>]*>.*?</sup>", RegexOption.IGNORE_CASE)
    private val NON_FILE_CHARS = Regex("[^a-zA-Z0-9._-]")
    private val ARABIC_DIACRITICS_REGEX = Regex("[\u064B-\u065F\u0670\u06D6-\u06ED]")

    internal fun normalizeSearchText(raw: String): String {
      if (raw.isBlank()) return ""
      val stripped = raw.replace(ARABIC_DIACRITICS_REGEX, "")
      return buildString(stripped.length) {
        for (ch in stripped) {
          val mapped = when (ch) {
            'أ', 'إ', 'آ', 'ٱ' -> 'ا'
            'ى' -> 'ي'
            'ة' -> 'ه'
            'ؤ' -> 'و'
            'ئ' -> 'ي'
            else -> ch.lowercaseChar()
          }
          append(mapped)
        }
      }.trim()
    }

    private fun isIrabEdition(slug: String, name: String): Boolean {
      val s = slug.lowercase(Locale.ROOT)
      val n = normalizeSearchText(name)
      return s.contains("i-rab") ||
        s.contains("irab") ||
        s.contains("eerab") ||
        n.contains("اعراب") ||
        n.contains("الجدول في اعراب")
    }

    private fun languageLabelAr(rawLang: String): String {
      val key = rawLang.trim().lowercase(Locale.ROOT)
      return when (key) {
        "arabic", "ar" -> "العربية"
        "english", "en" -> "الإنجليزية"
        "urdu", "ur" -> "الأردية"
        "bengali", "bn" -> "البنغالية"
        "russian", "ru" -> "الروسية"
        "kurdish", "ku", "sorani", "ckb", "kurmanji" -> "الكردية"
        "indonesian", "id" -> "الإندونيسية"
        "malay", "ms" -> "الماليزية"
        "turkish", "tr" -> "التركية"
        "french", "fr" -> "الفرنسية"
        "spanish", "es" -> "الإسبانية"
        "german", "de" -> "الألمانية"
        "persian", "farsi", "fa" -> "الفارسية"
        "azeri", "azerbaijani", "az" -> "الأذرية"
        "uzbek", "uz" -> "الأوزبكية"
        "bosnian", "bs" -> "البوسنية"
        "albanian", "sq" -> "الألبانية"
        "chinese", "zh" -> "الصينية"
        "hindi", "hi" -> "الهندية"
        "malayalam", "ml" -> "المالايالامية"
        "tamil", "ta" -> "التاميلية"
        "tajik", "tg" -> "الطاجيكية"
        "pashto", "pushto", "ps" -> "البشتوية"
        "sindhi", "sd" -> "السندية"
        "somali", "so" -> "الصومالية"
        "swahili", "sw" -> "السواحيلية"
        "amharic", "am" -> "الأمهرية"
        "italian", "it" -> "الإيطالية"
        "portuguese", "pt" -> "البرتغالية"
        "dutch", "nl" -> "الهولندية"
        "japanese", "ja" -> "اليابانية"
        "korean", "ko" -> "الكورية"
        "thai", "th" -> "التايلاندية"
        "kazakh", "kk" -> "الكازاخية"
        "chechen", "ce" -> "الشيشانية"
        "uyghur", "uighur", "ug" -> "الأويغورية"
        "hausa", "ha" -> "الهوسا"
        "yoruba", "yo" -> "اليوروبا"
        "filipino", "tagalog", "tl", "fil" -> "الفلبينية"
        "divehi", "dhivehi", "dv" -> "المالديفية"
        "marathi", "mr" -> "المراثية"
        "telugu", "te" -> "التيلوغوية"
        "gujarati", "gu" -> "الغوجاراتية"
        "punjabi", "panjabi", "pa" -> "البنجابية"
        "assamese", "as" -> "الآسامية"
        "nepali", "ne" -> "النيبالية"
        "sinhala", "sinhalese", "si" -> "السنهالية"
        "romanian", "ro" -> "الرومانية"
        "polish", "pl" -> "البولندية"
        "swedish", "sv" -> "السويدية"
        "norwegian", "no" -> "النرويجية"
        "danish", "da" -> "الدنماركية"
        "finnish", "fi" -> "الفنلندية"
        "greek", "el" -> "اليونانية"
        "hebrew", "he" -> "العبرية"
        "bulgarian", "bg" -> "البلغارية"
        "ukrainian", "uk" -> "الأوكرانية"
        "czech", "cs" -> "التشيكية"
        "hungarian", "hu" -> "المجرية"
        "vietnamese", "vi" -> "الفيتنامية"
        "tatar", "tt" -> "التترية"
        "kyrgyz", "kirghiz", "ky" -> "القيرغيزية"
        "turkmen", "tk" -> "التركمانية"
        "kannada", "kn" -> "الكانادية"
        "kashmiri", "ks" -> "الكشميرية"
        "oromo", "om" -> "الأورومو"
        "tigrinya", "ti" -> "التغرينية"
        "zulu", "zu" -> "الزولو"
        "afrikaans", "af" -> "الأفريقانية"
        "catalan", "ca" -> "الكتالانية"
        "serbian", "sr" -> "الصربية"
        "croatian", "hr" -> "الكرواتية"
        "other", "multi", "" -> "لغات أخرى"
        else -> "لغة أخرى"
      }
    }

    private fun hasLatinLetters(text: String): Boolean = text.any { it in 'A'..'Z' || it in 'a'..'z' }

    private fun transliterateLatinToArabic(raw: String): String {
      if (raw.isBlank()) return ""
      val lower = raw.trim().lowercase(Locale.ROOT)
      val out = StringBuilder(lower.length)
      var i = 0
      while (i < lower.length) {
        val two = if (i + 1 < lower.length) lower.substring(i, i + 2) else ""
        when (two) {
          "sh" -> { out.append('ش'); i += 2; continue }
          "ch" -> { out.append("تش"); i += 2; continue }
          "th" -> { out.append('ث'); i += 2; continue }
          "kh" -> { out.append('خ'); i += 2; continue }
          "gh" -> { out.append('غ'); i += 2; continue }
          "dh" -> { out.append('ذ'); i += 2; continue }
          "zh" -> { out.append('ج'); i += 2; continue }
          "ph" -> { out.append('ف'); i += 2; continue }
          "oo", "ou" -> { out.append('و'); i += 2; continue }
          "ee", "ea" -> { out.append('ي'); i += 2; continue }
          "ai", "ay" -> { out.append("اي"); i += 2; continue }
          "aa" -> { out.append('ا'); i += 2; continue }
        }
        val mapped = when (val c = lower[i]) {
          'a' -> "ا"
          'b' -> "ب"
          'c' -> "ك"
          'd' -> "د"
          'e' -> "ي"
          'f' -> "ف"
          'g' -> "غ"
          'h' -> "ه"
          'i' -> "ي"
          'j' -> "ج"
          'k' -> "ك"
          'l' -> "ل"
          'm' -> "م"
          'n' -> "ن"
          'o' -> "و"
          'p' -> "ب"
          'q' -> "ق"
          'r' -> "ر"
          's' -> "س"
          't' -> "ت"
          'u' -> "و"
          'v' -> "ف"
          'w' -> "و"
          'x' -> "كس"
          'y' -> "ي"
          'z' -> "ز"
          '-', '_' -> " "
          else -> c.toString()
        }
        out.append(mapped)
        i++
      }
      return out.toString().replace(Regex("\\s+"), " ").trim()
    }

    internal fun localizeAuthorAr(rawAuthor: String): String {
      val trimmed = rawAuthor.trim()
      if (trimmed.isBlank()) return ""
      if (!hasLatinLetters(trimmed)) return trimmed
      val a = trimmed.lowercase(Locale.ROOT)
      return when {
        a.contains("ibn kathir") || a.contains("kathir") -> "الحافظ ابن كثير"
        a.contains("tabari") -> "الإمام الطبري"
        a.contains("saadi") || a.contains("saddi") -> "الشيخ عبد الرحمن السعدي"
        a.contains("baghaw") -> "الإمام البغوي"
        a.contains("qurtubi") -> "الإمام القرطبي"
        a.contains("jalal") || a.contains("suyuti") || a.contains("mahalli") -> "جلال الدين المحلي والسيوطي"
        a.contains("muyassar") || a.contains("fahd") || a.contains("fahad") -> "مجمع الملك فهد"
        a.contains("tantawi") || a.contains("waseet") || a.contains("wasit") -> "د. محمد سيد طنطاوي"
        a.contains("mukhtasar") || a.contains("mokhtasar") -> "مركز تفسير للدراسات القرآنية"
        a.contains("ashour") || a.contains("ashur") -> "الشيخ محمد الطاهر بن عاشور"
        a.contains("abbas") || a.contains("fayruzabadi") -> "منسوب لابن عباس (الفيروزآبادي)"
        a.contains("wahidi") -> "الإمام الواحدي"
        a.contains("tustari") -> "سهل التستري"
        a.contains("kashani") -> "عبد الرزاق القاشاني"
        a.contains("qushayri") -> "أبو القاسم القشيري"
        a.contains("maududi") || a.contains("moududi") -> "أبو الأعلى المودودي"
        a.contains("shafi") -> "المفتي محمد شفيع العثماني"
        a.contains("qutb") -> "سيد قطب"
        a.contains("razee") || a.contains("razi") -> "الإمام فخر الدين الرازي"
        a.contains("zamakhshari") -> "الإمام الزمخشري"
        a.contains("baydawi") || a.contains("baidawi") -> "الإمام البيضاوي"
        a.contains("nasafi") -> "الإمام النسفي"
        a.contains("shawkani") -> "الإمام الشوكاني"
        a.contains("alusi") || a.contains("aloosi") -> "الإمام الآلوسي"
        a.contains("shinqiti") -> "الشيخ محمد الأمين الشنقيطي"
        a.contains("shaaraw") || a.contains("sharawi") -> "الشيخ محمد متولي الشعراوي"
        a.contains("maraghi") -> "الشيخ أحمد مصطفى المراغي"
        a.contains("sahih") || a.contains("saheeh") -> "صحيح إنترناشونال"
        a.contains("yusuf ali") -> "عبد الله يوسف علي"
        a.contains("pickthall") -> "محمد مرمادوك بيكثول"
        a.contains("ghali") -> "د. محمود غالي"
        a.contains("arberry") -> "آرثر آربري"
        a.contains("asad") -> "محمد أسد"
        a.contains("hilali") || a.contains("muhsin khan") -> "د. تقي الدين الهلالي ود. محسن خان"
        a.contains("khattab") -> "د. مصطفى خطاب"
        a.contains("haleem") -> "د. محمد عبد الحليم"
        a.contains("daryabadi") -> "عبد الماجد الدريابادي"
        a.contains("shakir") -> "محمد حبيب شاكر"
        a.contains("sarwar") -> "الشيخ محمد سرور"
        a.contains("wahiduddin") -> "الشيخ وحيد الدين خان"
        a.contains("qaribullah") -> "الشيخ قريب الله"
        a.contains("itani") -> "طلال عيتاني"
        a.contains("hamidullah") -> "د. محمد حميد الله"
        a.contains("garcia") -> "الشيخ عيسى غارسيا"
        a.contains("cortes") -> "خوليو كورتيس"
        a.contains("kuliev") -> "إلمير كولييف"
        a.contains("porokhova") -> "فاليريا بوروخوفا"
        a.contains("krachkovsky") -> "إغناتي كراتشكوفسكي"
        a.contains("osmanov") -> "محمد نوري عثمانوف"
        a.contains("abu adel") -> "أبو عادل"
        a.contains("jalandhry") -> "فتح محمد جالندهري"
        a.contains("junagarhi") -> "الشيخ محمد جوناغري"
        a.contains("ahmad raza") -> "أحمد رضا خان"
        a.contains("israr") -> "د. إسرار أحمد"
        a.contains("zakariya") || a.contains("zakaria") -> "د. أبو بكر زكريا"
        a.contains("mujibur") -> "الشيخ مجيب الرحمن"
        a.contains("salam") -> "الشيخ عبد السلام البتكوي"
        a.contains("shihab") -> "د. قريش شهاب"
        a.contains("diyanet") -> "رئاسة الشؤون الدينية التركية"
        a.contains("yazir") || a.contains("elmalili") -> "حمدي يازير الإلمالي"
        a.contains("makarem") -> "ناصر مكارم الشيرازي"
        a.contains("rowwad") -> "مركز رواد الترجمة"
        a.contains("taqi") || a.contains("usmani") -> "المفتي محمد تقي العثماني"
        a.contains("bubenheim") -> "بوبنهايم وإلياس"
        a.contains("zaidan") -> "د. أمير زيدان"
        a.contains("korkut") -> "بسيم كوركوت"
        a.contains("basmeih") -> "الشيخ عبد الله باسميه"
        a.contains("rehbar") || a.contains("rahebar") -> "محمد رهبري"
        a.contains("tazkirul") -> "وحيد الدين خان"
        else -> transliterateLatinToArabic(trimmed)
      }
    }

    internal fun localizeSourceLabelAr(rawSource: String): String {
      val trimmed = rawSource.trim()
      if (trimmed.isBlank()) return ""
      if (!hasLatinLetters(trimmed)) return trimmed
      val s = trimmed.lowercase(Locale.ROOT)
      return when {
        s.contains("quran.com") -> "موقع القرآن"
        s.contains("spa5k") -> "مكتبة التفاسير المفتوحة"
        s.contains("tanzil") -> "مشروع تنزيل"
        s.contains("king fahd") || s.contains("fahad") -> "مجمع الملك فهد"
        s.contains("quranenc") -> "موسوعة القرآن الكريم"
        else -> localizeAuthorAr(trimmed)
      }
    }

    private fun inferSourceType(slug: String, languageKey: String, name: String): InsightSourceType {
      val s = slug.lowercase(Locale.ROOT)
      val n = name.lowercase(Locale.ROOT)
      val isTafsirHint = s.contains("tafsir") ||
        s.contains("tafisr") ||
        s.contains("mukhtasar") ||
        s.contains("muyassar") ||
        s.contains("jalalayn") ||
        s.contains("kathir") ||
        s.contains("qurtubi") ||
        s.contains("tabari") ||
        s.contains("baghawy") ||
        s.contains("saadi") ||
        s.contains("waseet") ||
        n.contains("تفسير") ||
        n.contains("مختصر") ||
        n.contains("tafsir") ||
        n.contains("tafisr")
      return if (isTafsirHint || languageKey == "arabic") {
        InsightSourceType.TAFSIR
      } else {
        InsightSourceType.TRANSLATION
      }
    }

    fun formatBytesAr(bytes: Long): String {
      if (bytes <= 0L) return "٠ ك.ب"
      val kb = bytes / 1024.0
      val mb = kb / 1024.0
      val formatted = if (mb >= 1.0) {
        String.format(Locale.US, "%.1f م.ب", mb)
      } else {
        String.format(Locale.US, "%.0f ك.ب", kb.coerceAtLeast(1.0))
      }
      return toArabicIndicString(formatted)
    }

    private fun toArabicIndicString(raw: String): String {
      val digits = charArrayOf('٠', '١', '٢', '٣', '٤', '٥', '٦', '٧', '٨', '٩')
      return buildString(raw.length) {
        for (ch in raw) {
          append(if (ch in '0'..'9') digits[ch - '0'] else ch)
        }
      }
    }
  }

  private val baseDir = File(context.filesDir, ROOT_DIR)
  private val catalogMutex = Mutex()
  private val activeJobs = mutableMapOf<String, Job>()

  @Volatile
  private var cachedProviders: List<InsightRegistryProvider>? = null

  private val _catalogState = MutableStateFlow(TafsirCatalogUiState())
  val catalogState: StateFlow<TafsirCatalogUiState> = _catalogState.asStateFlow()

  private val _downloadStates = MutableStateFlow<Map<String, TafsirDownloadState>>(emptyMap())
  val downloadStates: StateFlow<Map<String, TafsirDownloadState>> = _downloadStates.asStateFlow()

  init {
    scope.launch(Dispatchers.IO) {
      refreshLocalDownloadsSnapshot()
    }
  }

  suspend fun loadRegistryProviders(): List<InsightRegistryProvider> {
    cachedProviders?.let { return it }
    return withContext(Dispatchers.IO) {
      cachedProviders?.let { return@withContext it }
      val raw = context.assets.open(REGISTRY_ASSET).bufferedReader().use { it.readText() }
      val root = JSONObject(raw)
      val arr = root.optJSONArray("sources") ?: JSONArray()
      val list = ArrayList<InsightRegistryProvider>(arr.length())
      for (i in 0 until arr.length()) {
        val obj = arr.optJSONObject(i) ?: continue
        val type = InsightSourceType.fromKey(obj.optString("type"))
        list.add(
          InsightRegistryProvider(
            id = obj.optString("id"),
            nameAr = obj.optString("name_ar"),
            language = obj.optString("language"),
            type = type,
            editionsUrl = obj.optString("editions_url"),
            urlPattern = obj.optString("url_pattern"),
            version = obj.optString("version", "1.0.0"),
            license = obj.optString("license"),
            attribution = obj.optString("attribution"),
          ),
        )
      }
      cachedProviders = list
      list
    }
  }

  suspend fun loadCreditsForAbout(): List<CreditSourceInfo> {
    val providers = loadRegistryProviders()
    val downloaded = scanDownloadedEditionsOnDisk()
    val list = ArrayList<CreditSourceInfo>(providers.size + downloaded.size)
    for (p in providers) {
      list.add(
        CreditSourceInfo(
          id = "tafsir_provider_${p.id}",
          title = p.nameAr,
          organization = p.attribution,
          url = p.editionsUrl,
          license = p.license,
          usage = "مصدر بيانات التفاسير والترجمات القابل للتنزيل والاستخدام دون اتصال (${p.version})",
        ),
      )
    }
    for (dl in downloaded) {
      list.add(
        CreditSourceInfo(
          id = "tafsir_edition_${dl.slug}",
          title = "${dl.type.labelAr}: ${dl.nameAr}",
          organization = dl.authorName.ifBlank { dl.attribution },
          url = "https://cdn.jsdelivr.net/gh/spa5k/tafsir_api@main",
          license = dl.license,
          usage = "${dl.attribution} (${dl.languageLabelAr})",
        ),
      )
    }
    return list
  }

  suspend fun ensureCatalogLoaded(forceRefresh: Boolean = false) {
    catalogMutex.withLock {
      val current = _catalogState.value
      val downloaded = withContext(Dispatchers.IO) { scanDownloadedEditionsOnDisk() }
      if (!forceRefresh && current.availableEditions.isNotEmpty()) {
        _catalogState.update { it.copy(downloadedEditions = downloaded, errorMessage = null) }
        return
      }
      if (!forceRefresh) {
        val cached = withContext(Dispatchers.IO) { readCachedCatalogOrNull() }
        if (!cached.isNullOrEmpty()) {
          _catalogState.value = TafsirCatalogUiState(
            availableEditions = cached,
            downloadedEditions = downloaded,
            isLoading = false,
            errorMessage = null,
          )
          return
        }
      }
      _catalogState.update {
        it.copy(
          downloadedEditions = downloaded,
          isLoading = true,
          errorMessage = null,
        )
      }

      val res = withContext(Dispatchers.IO) { fetchCatalogFromNetwork() }
      res.onSuccess { editions ->
        _catalogState.value = TafsirCatalogUiState(
          availableEditions = editions,
          downloadedEditions = scanDownloadedEditionsOnDisk(),
          isLoading = false,
          errorMessage = null,
        )
      }.onFailure { err ->
        val cached = withContext(Dispatchers.IO) { readCachedCatalogOrNull() }.orEmpty()
        _catalogState.update {
          it.copy(
            availableEditions = it.availableEditions.ifEmpty { cached },
            downloadedEditions = downloaded,
            isLoading = false,
            errorMessage = if (cached.isEmpty() && it.availableEditions.isEmpty()) {
              err.message ?: "تعذر تحميل قائمة التفاسير والترجمات"
            } else {
              null
            },
          )
        }
      }
    }
  }

  private suspend fun fetchCatalogFromNetwork(): Result<List<TafsirEditionInfo>> = runCatching {
    val providers = loadRegistryProviders()
    val allEditions = ArrayList<TafsirEditionInfo>()
    for (provider in providers) {
      if (provider.editionsUrl.isBlank()) continue
      val raw = executeGetString(provider.editionsUrl)
      val parsed = parseEditionsJson(raw, provider)
      if (parsed.isNotEmpty()) {
        writeCachedCatalogRaw(raw)
        allEditions.addAll(parsed)
      }
    }
    if (allEditions.isEmpty()) error("قائمة التفاسير فارغة")
    allEditions
  }

  private fun readCachedCatalogOrNull(): List<TafsirEditionInfo>? {
    val cacheFile = File(baseDir, CATALOG_CACHE_FILE)
    if (!cacheFile.exists() || cacheFile.length() == 0L) return null
    return runCatching {
      val providers = kotlinx.coroutines.runBlocking { loadRegistryProviders() }
      val provider = providers.firstOrNull() ?: return null
      val raw = cacheFile.readText(Charsets.UTF_8)
      parseEditionsJson(raw, provider).takeIf { it.isNotEmpty() }
    }.getOrElse {
      runCatching { cacheFile.delete() }
      null
    }
  }

  private fun writeCachedCatalogRaw(raw: String) {
    runCatching {
      if (!baseDir.exists()) baseDir.mkdirs()
      val tmp = File(baseDir, "$CATALOG_CACHE_FILE.tmp")
      tmp.writeText(raw, Charsets.UTF_8)
      tmp.renameTo(File(baseDir, CATALOG_CACHE_FILE))
    }
  }

  private fun getArabicEditionName(
    slug: String,
    rawName: String,
    langKey: String = "",
    author: String = "",
    type: InsightSourceType = InsightSourceType.TAFSIR,
  ): String {
    val s = slug.lowercase(Locale.ROOT)
    val a = author.lowercase(Locale.ROOT)
    val r = rawName.lowercase(Locale.ROOT)
    val langAr = languageLabelAr(langKey)
    val isArabicEdition = langKey == "arabic" || langKey == "ar"
    val langSuffix = if (!isArabicEdition && langAr != "لغات أخرى" && langAr != "لغة أخرى") " ($langAr)" else ""

    return when {
      s.contains("i-rab") || s.contains("irab") || s.contains("eerab") || r.contains("اعراب") || r.contains("إعراب") ->
        "إعراب القرآن الكريم"
      s.contains("ibn-kathir") || s.contains("kathir") || r.contains("kathir") || r.contains("كثير") ->
        "تفسير ابن كثير$langSuffix"
      s.contains("tabari") || r.contains("tabari") || r.contains("الطبري") ->
        "تفسير الطبري$langSuffix"
      s.contains("saadi") || s.contains("saddi") || r.contains("saadi") || r.contains("saddi") || r.contains("السعدي") ->
        "تفسير السعدي$langSuffix"
      s.contains("baghaw") || r.contains("baghaw") || r.contains("البغوي") ->
        "تفسير البغوي$langSuffix"
      s.contains("qurtubi") || r.contains("qurtubi") || r.contains("القرطبي") ->
        "تفسير القرطبي$langSuffix"
      s.contains("jalalayn") || r.contains("jalalayn") || r.contains("الجلالين") ->
        "تفسير الجلالين$langSuffix"
      s.contains("muyassar") || r.contains("muyassar") || r.contains("الميسر") ->
        "التفسير الميسر$langSuffix"
      s.contains("waseet") || s.contains("wasit") || r.contains("waseet") || r.contains("wasit") || r.contains("الوسيط") ->
        "التفسير الوسيط لطنطاوي$langSuffix"
      s.contains("mukhtasar") || s.contains("mokhtasar") || r.contains("mukhtasar") || r.contains("المختصر") ->
        "المختصر في التفسير$langSuffix"
      s.contains("ibn-ashour") || s.contains("tahrir") || r.contains("التحرير والتنوير") ->
        "تفسير التحرير والتنوير لابن عاشور$langSuffix"
      s.contains("tanwir") || s.contains("miqbas") || s.contains("ibn-abbas") ->
        "تنوير المقباس من تفسير ابن عباس$langSuffix"
      s.contains("wahidi") || s.contains("asbab") ->
        "أسباب النزول للواحدي$langSuffix"
      s.contains("tustari") -> "تفسير التستري$langSuffix"
      s.contains("kashani") -> "تفسير القاشاني$langSuffix"
      s.contains("qushayri") -> "لطائف الإشارات للقشيري$langSuffix"
      s.contains("maududi") || s.contains("moududi") || s.contains("tafhim") ->
        "تفهيم القرآن للمودودي$langSuffix"
      s.contains("maarif") || s.contains("maaref") ->
        "معارف القرآن$langSuffix"
      s.contains("zilal") || a.contains("qutb") ->
        "في ظلال القرآن$langSuffix"
      s.contains("razee") || s.contains("razi") ->
        "التفسير الكبير للرازي$langSuffix"
      s.contains("zamakhshari") -> "تفسير الكشاف للزمخشري$langSuffix"
      s.contains("baydawi") || s.contains("baidawi") -> "تفسير البيضاوي$langSuffix"
      s.contains("nasafi") -> "تفسير النسفي$langSuffix"
      s.contains("shawkani") -> "فتح القدير للشوكاني$langSuffix"
      s.contains("alusi") || s.contains("aloosi") -> "روح المعاني للآلوسي$langSuffix"
      s.contains("shinqiti") -> "أضواء البيان للشنقيطي$langSuffix"
      s.contains("shaaraw") || s.contains("sharawi") -> "خواطر الشعراوي$langSuffix"
      s.contains("fathul-majid") || s.contains("fath-ul-majid") ->
        "تفسير فتح المجيد$langSuffix"
      s.contains("tazkirul") -> "تفسير تذكير القرآن$langSuffix"
      s.contains("bayan-ul-quran") || s.contains("israr") -> "تفسير بيان القرآن$langSuffix"
      s.contains("ahsanul") || s.contains("ahsan-ul") -> "تفسير أحسن البيان$langSuffix"
      s.contains("zakariya") || s.contains("zakaria") -> "تفسير أبو بكر زكريا$langSuffix"
      s.contains("mujibur") -> "تفسير مجيب الرحمن$langSuffix"
      s.contains("ishraq") -> "تفسير إشراق المعاني$langSuffix"
      s.contains("rehbar") || s.contains("rahebar") -> "تفسير رهبري$langSuffix"
      s.contains("sahih") || r.contains("sahih") || r.contains("saheeh") -> "ترجمة صحيح إنترناشونال"
      s.contains("yusuf") || a.contains("yusuf") || r.contains("yusuf") -> "ترجمة عبد الله يوسف علي"
      s.contains("pickthall") || a.contains("pickthall") || r.contains("pickthall") -> "ترجمة محمد مرمادوك بيكثول"
      s.contains("ghali") -> "ترجمة د. محمود غالي"
      s.contains("arberry") -> "ترجمة آرثر آربري"
      s.contains("asad") -> "ترجمة محمد أسد"
      s.contains("hilali") || s.contains("khan") -> "ترجمة تقي الدين الهلالي ومحسن خان"
      s.contains("khattab") || s.contains("clear") -> "ترجمة د. مصطفى خطاب"
      s.contains("haleem") -> "ترجمة د. محمد عبد الحليم"
      s.contains("daryabadi") -> "ترجمة عبد الماجد الدريابادي"
      s.contains("shakir") -> "ترجمة محمد حبيب شاكر"
      s.contains("sarwar") -> "ترجمة الشيخ محمد سرور"
      s.contains("wahiduddin") -> "ترجمة وحيد الدين خان"
      s.contains("qaribullah") -> "ترجمة قريب الله"
      s.contains("itani") -> "ترجمة طلال عيتاني"
      s.contains("hamidullah") -> "ترجمة د. محمد حميد الله"
      s.contains("garcia") -> "ترجمة الشيخ عيسى غارسيا"
      s.contains("cortes") -> "ترجمة خوليو كورتيس"
      s.contains("bubenheim") -> "ترجمة بوبنهايم وإلياس"
      s.contains("zaidan") -> "ترجمة د. أمير زيدان"
      s.contains("kuliev") -> "ترجمة إلمير كولييف"
      s.contains("porokhova") -> "ترجمة فاليريا بوروخوفا"
      s.contains("krachkovsky") -> "ترجمة إغناتي كراتشكوفسكي"
      s.contains("osmanov") -> "ترجمة محمد نوري عثمانوف"
      s.contains("abu-adel") -> "ترجمة أبو عادل"
      s.contains("jalandhry") -> "ترجمة فتح محمد جالندهري"
      s.contains("junagarhi") -> "ترجمة محمد جوناغري"
      s.contains("ahmad-raza") || s.contains("kanz") -> "ترجمة أحمد رضا خان (كنز الإيمان)"
      s.contains("mahmudul") -> "ترجمة محمود الحسن الديوبندي"
      s.contains("tahir") -> "ترجمة د. طاهر القادري"
      s.contains("usmani") || s.contains("taqi") -> "ترجمة المفتي محمد تقي العثماني"
      s.contains("shihab") -> "ترجمة د. قريش شهاب"
      s.contains("diyanet") -> "ترجمة رئاسة الشؤون الدينية التركية"
      s.contains("yazir") || s.contains("elmalili") -> "ترجمة حمدي يازير"
      s.contains("ates") -> "ترجمة سليمان آتش"
      s.contains("bulac") -> "ترجمة علي بولاج"
      s.contains("makarem") -> "ترجمة ناصر مكارم الشيرازي"
      s.contains("fooladvand") -> "ترجمة محمد مهدي فولادوند"
      s.contains("ansarian") -> "ترجمة حسين أنصاريان"
      s.contains("ghomshei") -> "ترجمة مهدي إلهي قمشئي"
      s.contains("basmeih") -> "ترجمة الشيخ عبد الله باسميه"
      s.contains("korkut") -> "ترجمة بسيم كوركوت"
      s.contains("mlivo") -> "ترجمة مصطفى مليفو"
      s.contains("fahd") || s.contains("fahad") -> "ترجمة مجمع الملك فهد$langSuffix"
      s.contains("rowwad") -> "ترجمة مركز رواد الترجمة$langSuffix"
      rawName.isNotBlank() && !hasLatinLetters(rawName) ->
        if (!isArabicEdition && !rawName.contains(langAr)) "$rawName$langSuffix" else rawName
      else -> {
        val prefix = when (type) {
          InsightSourceType.TAFSIR -> "تفسير"
          InsightSourceType.IRAB -> "إعراب"
          InsightSourceType.WORD_MEANINGS -> "معاني كلمات"
          InsightSourceType.TRANSLATION -> "ترجمة"
        }
        val arAuthor = localizeAuthorAr(author)
        val arTitle = if (arAuthor.isNotBlank()) arAuthor else transliterateLatinToArabic(rawName)
        if (arTitle.isNotBlank()) {
          "$prefix $arTitle$langSuffix"
        } else {
          "$prefix معاني القرآن$langSuffix"
        }
      }
    }
  }

  internal fun parseEditionsJson(raw: String, provider: InsightRegistryProvider): List<TafsirEditionInfo> {
    val trimmed = raw.trim()
    val arr = when {
      trimmed.startsWith("[") -> JSONArray(trimmed)
      trimmed.startsWith("{") -> {
        val obj = JSONObject(trimmed)
        obj.optJSONArray("editions") ?: obj.optJSONArray("tafsirs") ?: JSONArray()
      }
      else -> JSONArray()
    }
    val out = ArrayList<TafsirEditionInfo>(arr.length())
    for (i in 0 until arr.length()) {
      val obj = arr.optJSONObject(i) ?: continue
      val slug = obj.optString("slug").trim()
      val rawName = obj.optString("name").trim()
      if (slug.isBlank() || rawName.isBlank()) continue
      val isIrab = isIrabEdition(slug, rawName)
      val langRaw = obj.optString("language_name").trim().ifBlank { "other" }
      val langKey = langRaw.lowercase(Locale.ROOT)
      val rawAuthor = obj.optString("author_name").trim()
      val type = if (isIrab) InsightSourceType.IRAB else inferSourceType(slug, langKey, rawName)
      val name = getArabicEditionName(slug, rawName, langKey, rawAuthor, type)
      val authorAr = localizeAuthorAr(rawAuthor)
      val rawSourceName = obj.optString("source").trim()
      val sourceNameAr = localizeSourceLabelAr(rawSourceName)
      out.add(
        TafsirEditionInfo(
          id = slug,
          providerId = provider.id,
          slug = slug,
          nameAr = name,
          authorName = authorAr,
          languageKey = langKey,
          languageLabelAr = languageLabelAr(langKey),
          type = type,
          urlPattern = provider.urlPattern,
          version = provider.version,
          license = provider.license,
          attribution = if (sourceNameAr.isNotBlank()) "${provider.attribution} • $sourceNameAr" else provider.attribution,
          sourceName = sourceNameAr,
        ),
      )
    }
    return out
  }

  suspend fun refreshLocalDownloadsSnapshot() {
    val downloaded = withContext(Dispatchers.IO) { scanDownloadedEditionsOnDisk() }
    _catalogState.update { it.copy(downloadedEditions = downloaded) }
  }

  private fun editionDir(slug: String): File {
    val safeSlug = slug.replace(NON_FILE_CHARS, "_")
    return File(baseDir, safeSlug)
  }

  private suspend fun scanDownloadedEditionsOnDisk(): List<DownloadedTafsirEdition> {
    val bestBySlug = linkedMapOf<String, DownloadedTafsirEdition>()

    fun consider(candidate: DownloadedTafsirEdition) {
      val prev = bestBySlug[candidate.slug]
      if (prev == null ||
        candidate.completedSurahs > prev.completedSurahs ||
        (candidate.completedSurahs == prev.completedSurahs && candidate.downloadedBytes > prev.downloadedBytes)
      ) {
        bestBySlug[candidate.slug] = candidate
      }
    }

    fun scanLocalRoot(rootDir: File) {
      if (!rootDir.exists()) return
      val dirs = rootDir.listFiles { f -> f.isDirectory } ?: return
      for (dir in dirs) {
        val metaFile = File(dir, META_FILE)
        if (!metaFile.exists()) continue
        val meta = runCatching { JSONObject(metaFile.readText(Charsets.UTF_8)) }.getOrNull() ?: continue
        var surahCount = 0
        var totalBytes = 0L
        val files = dir.listFiles() ?: emptyArray()
        for (f in files) {
          if (f.isFile && f.name.startsWith("surah_") && f.name.endsWith(".json") && f.length() > 0L) {
            surahCount++
            totalBytes += f.length()
          }
        }
        if (surahCount == 0) continue
        parseMetaToDownloadedEdition(meta, surahCount, totalBytes)?.let(::consider)
      }
    }

    // 1) Internal + mounted SD volumes
    scanLocalRoot(baseDir)
    storageManager?.detectRemovableSdVolumes()?.forEach { vol ->
      scanLocalRoot(File(vol.rootDirPath, ROOT_DIR))
    }

    // 2) Active / tracked SAF trees
    val mgr = storageManager
    if (mgr != null) {
      val st = mgr.state.value
      val safTargets = buildList {
        val eff = st.effectiveTarget(StorageCategory.TAFSIR)
        if (eff.kind == StorageTargetKind.SAF_TREE) add(eff)
        if (st.globalTarget.kind == StorageTargetKind.SAF_TREE) add(st.globalTarget)
        st.itemLocations.values
          .filter { it.category == StorageCategory.TAFSIR && it.target.kind == StorageTargetKind.SAF_TREE }
          .forEach { add(it.target) }
      }.distinctBy { it.storageId }

      for (target in safTargets) {
        val treeUri = runCatching { Uri.parse(target.pathOrUri) }.getOrNull() ?: continue
        val folders = runCatching { mgr.scanSafTafsirFolders(target) }.getOrDefault(emptyList())
        for ((folderName, folderUri) in folders) {
          val children = mgr.listSafChildrenPublic(treeUri, folderUri)
          val metaEntry = children.firstOrNull { !it.isDirectory && it.name == META_FILE } ?: continue
          val metaRaw = mgr.readSafTextUtf8(metaEntry.uri) ?: continue
          val meta = runCatching { JSONObject(metaRaw) }.getOrNull() ?: continue
          var surahCount = 0
          var totalBytes = 0L
          for (child in children) {
            if (!child.isDirectory && child.name.startsWith("surah_") && child.name.endsWith(".json") && child.sizeBytes > 0L) {
              surahCount++
              totalBytes += child.sizeBytes
            }
          }
          if (surahCount == 0) continue
          parseMetaToDownloadedEdition(meta, surahCount, totalBytes)?.let(::consider)
        }
      }
    }

    return bestBySlug.values.sortedWith(
      compareBy<DownloadedTafsirEdition>(
        { !it.isComplete },
        { if (it.languageKey == "arabic") 0 else 1 },
        { it.nameAr },
      ),
    )
  }

  private fun parseMetaToDownloadedEdition(
    meta: JSONObject,
    surahCount: Int,
    totalBytes: Long,
  ): DownloadedTafsirEdition? {
    val slug = meta.optString("slug").takeIf { it.isNotBlank() } ?: return null
    val editionId = meta.optString("editionId").ifBlank { slug }
    val rawLangKey = meta.optString("languageKey", "arabic").lowercase(Locale.ROOT)
    val rawName = meta.optString("nameAr", slug)
    val rawAuthor = meta.optString("authorName", "")
    val rawSource = meta.optString("sourceName", "")
    val storedType = InsightSourceType.fromKey(meta.optString("type", "tafsir"))
    val resolvedType = if (isIrabEdition(slug, rawName)) InsightSourceType.IRAB else storedType
    val resolvedNameAr = getArabicEditionName(slug, rawName, rawLangKey, rawAuthor, resolvedType)
    val resolvedAuthorAr = localizeAuthorAr(rawAuthor)
    val resolvedSourceAr = localizeSourceLabelAr(rawSource)
    return DownloadedTafsirEdition(
      editionId = editionId,
      providerId = meta.optString("providerId", "spa5k_tafsir_api"),
      slug = slug,
      nameAr = resolvedNameAr,
      authorName = resolvedAuthorAr,
      languageKey = rawLangKey,
      languageLabelAr = languageLabelAr(rawLangKey),
      type = resolvedType,
      version = meta.optString("version", "1.0.0"),
      license = meta.optString("license", ""),
      attribution = meta.optString("attribution", ""),
      sourceName = resolvedSourceAr,
      completedSurahs = surahCount.coerceIn(0, TOTAL_SURAHS),
      totalSurahs = TOTAL_SURAHS,
      downloadedBytes = totalBytes,
      isComplete = surahCount >= TOTAL_SURAHS,
    )
  }

  fun startOrResumeDownload(
    edition: TafsirEditionInfo,
    forceUpdateAllSurahs: Boolean = false,
    targetOverride: StorageTarget? = null,
    onCompleted: (suspend () -> Unit)? = null,
  ) {
    val existing = activeJobs[edition.id]
    if (existing?.isActive == true) return

    val job = scope.launch(Dispatchers.IO) {
      val chosenTarget = targetOverride
        ?: storageManager?.state?.value?.effectiveTarget(StorageCategory.TAFSIR)
        ?: StorageTarget.INTERNAL_DEFAULT

      if (storageManager != null) {
        val spaceCheck = storageManager.ensureFreeSpace(chosenTarget, StorageCategory.TAFSIR, 6L * 1024L * 1024L)
        if (spaceCheck.isFailure) {
          _downloadStates.update { map ->
            map + (
              edition.id to TafsirDownloadState(
                editionId = edition.id,
                isDownloading = false,
                isUpdating = false,
                completedSurahs = 0,
                totalSurahs = TOTAL_SURAHS,
                downloadedBytes = 0L,
                errorMessage = spaceCheck.exceptionOrNull()?.message ?: "الموقع غير متاح أو المساحة غير كافية",
              )
            )
          }
          activeJobs.remove(edition.id)
          return@launch
        }
      }

      val safeSlug = edition.slug.replace(NON_FILE_CHARS, "_")
      val localDir: File? = when (chosenTarget.kind) {
        StorageTargetKind.INTERNAL -> File(baseDir, safeSlug).apply { mkdirs() }
        StorageTargetKind.SD_APP -> {
          val sdRoot = storageManager?.localCategoryDirOrNull(chosenTarget, StorageCategory.TAFSIR)
          if (sdRoot == null) {
            _downloadStates.update { map ->
              map + (
                edition.id to TafsirDownloadState(
                  editionId = edition.id,
                  isDownloading = false,
                  errorMessage = "غير متاح – وصّل الذاكرة أو اختر المجلد من جديد",
                )
              )
            }
            activeJobs.remove(edition.id)
            return@launch
          }
          File(sdRoot, safeSlug).apply { mkdirs() }
        }
        StorageTargetKind.SAF_TREE -> null
      }

      val metaJson = buildEditionMetaJson(edition)
      if (localDir != null) {
        writeEditionMeta(localDir, edition)
        storageManager?.recordItemLocation(
          category = StorageCategory.TAFSIR,
          itemId = "${safeSlug}_meta",
          target = chosenTarget,
          relativePath = "$safeSlug/$META_FILE",
          safDocumentUri = null,
        )
      } else if (storageManager != null) {
        storageManager.writeBytesToTarget(
          bytes = metaJson.toString().toByteArray(Charsets.UTF_8),
          category = StorageCategory.TAFSIR,
          itemId = "${safeSlug}_meta",
          relativePath = "$safeSlug/$META_FILE",
          target = chosenTarget,
          mimeType = "application/json",
        )
      }

      val alreadyDone = HashSet<Int>()
      var currentBytes = 0L
      if (!forceUpdateAllSurahs) {
        if (localDir != null) {
          for (surah in 1..TOTAL_SURAHS) {
            val f = File(localDir, "surah_$surah.json")
            if (f.exists() && f.length() > 2L) {
              alreadyDone.add(surah)
              currentBytes += f.length()
            }
          }
        } else if (storageManager != null) {
          val treeUri = runCatching { Uri.parse(chosenTarget.pathOrUri) }.getOrNull()
          val safFolders = runCatching { storageManager.scanSafTafsirFolders(chosenTarget) }.getOrDefault(emptyList())
          val folderUri = safFolders.firstOrNull { it.first == safeSlug }?.second
          if (treeUri != null && folderUri != null) {
            for (child in storageManager.listSafChildrenPublic(treeUri, folderUri)) {
              if (!child.isDirectory && child.name.startsWith("surah_") && child.name.endsWith(".json") && child.sizeBytes > 2L) {
                val surah = child.name.removePrefix("surah_").removeSuffix(".json").toIntOrNull()
                if (surah != null && surah in 1..TOTAL_SURAHS) {
                  alreadyDone.add(surah)
                  currentBytes += child.sizeBytes
                }
              }
            }
          }
        }
      }

      _downloadStates.update {
        it + (
          edition.id to TafsirDownloadState(
            editionId = edition.id,
            isDownloading = true,
            isUpdating = forceUpdateAllSurahs,
            completedSurahs = alreadyDone.size,
            totalSurahs = TOTAL_SURAHS,
            downloadedBytes = currentBytes,
            errorMessage = null,
          )
        )
      }

      try {
        val pendingSurahs = (1..TOTAL_SURAHS).filter { forceUpdateAllSurahs || !alreadyDone.contains(it) }
        val semaphore = Semaphore(CONCURRENT_SURAH_DOWNLOADS)
        val stateMutex = Mutex()
        var completedCount = alreadyDone.size
        var runningBytes = currentBytes
        var failureError: Throwable? = null

        coroutineScope {
          pendingSurahs.map { surahNum ->
            async(Dispatchers.IO) {
              semaphore.withPermit {
                if (failureError != null) return@withPermit
                val url = edition.urlPattern
                  .replace("{edition}", edition.slug)
                  .replace("{surah}", surahNum.toString())
                try {
                  val payloadBytes = executeGetBytes(url)
                  // Validate format before committing
                  parseSurahTafsirPayload(payloadBytes.decodeToString())
                  if (localDir != null) {
                    val targetFile = File(localDir, "surah_$surahNum.json")
                    val tmpFile = File(localDir, "surah_$surahNum.json.tmp")
                    tmpFile.writeBytes(payloadBytes)
                    if (!tmpFile.renameTo(targetFile)) {
                      payloadBytes.inputStream().use { inp ->
                        targetFile.outputStream().use { out -> inp.copyTo(out) }
                      }
                      tmpFile.delete()
                    }
                    storageManager?.recordItemLocation(
                      category = StorageCategory.TAFSIR,
                      itemId = "${safeSlug}_surah_$surahNum",
                      target = chosenTarget,
                      relativePath = "$safeSlug/surah_$surahNum.json",
                      safDocumentUri = null,
                    )
                  } else if (storageManager != null) {
                    storageManager.writeBytesToTarget(
                      bytes = payloadBytes,
                      category = StorageCategory.TAFSIR,
                      itemId = "${safeSlug}_surah_$surahNum",
                      relativePath = "$safeSlug/surah_$surahNum.json",
                      target = chosenTarget,
                      mimeType = "application/json",
                    ).getOrThrow()
                  }
                  stateMutex.withLock {
                    completedCount++
                    runningBytes += payloadBytes.size.toLong()
                    _downloadStates.update { map ->
                      map + (
                        edition.id to TafsirDownloadState(
                          editionId = edition.id,
                          isDownloading = true,
                          isUpdating = forceUpdateAllSurahs,
                          completedSurahs = completedCount,
                          totalSurahs = TOTAL_SURAHS,
                          downloadedBytes = runningBytes,
                          errorMessage = null,
                        )
                      )
                    }
                  }
                } catch (e: CancellationException) {
                  throw e
                } catch (e: Throwable) {
                  failureError = e
                  throw e
                }
              }
            }
          }.awaitAll()
        }

        _downloadStates.update { map ->
          map + (
            edition.id to TafsirDownloadState(
              editionId = edition.id,
              isDownloading = false,
              isUpdating = false,
              completedSurahs = TOTAL_SURAHS,
              totalSurahs = TOTAL_SURAHS,
              downloadedBytes = runningBytes,
              errorMessage = null,
            )
          )
        }
        refreshLocalDownloadsSnapshot()
        onCompleted?.invoke()
      } catch (e: CancellationException) {
        _downloadStates.update { map -> map - edition.id }
        refreshLocalDownloadsSnapshot()
        throw e
      } catch (e: Throwable) {
        _downloadStates.update { map ->
          val prev = map[edition.id]
          map + (
            edition.id to TafsirDownloadState(
              editionId = edition.id,
              isDownloading = false,
              isUpdating = false,
              completedSurahs = prev?.completedSurahs ?: 0,
              totalSurahs = TOTAL_SURAHS,
              downloadedBytes = prev?.downloadedBytes ?: 0L,
              errorMessage = e.message ?: "تعذر إكمال التحميل، يمكنك الاستكمال لاحقاً",
            )
          )
        }
        refreshLocalDownloadsSnapshot()
      } finally {
        activeJobs.remove(edition.id)
      }
    }
    activeJobs[edition.id] = job
  }

  fun updateDownloadedEdition(
    downloaded: DownloadedTafsirEdition,
    onCompleted: (suspend () -> Unit)? = null,
  ) {
    scope.launch(Dispatchers.IO) {
      val matchingAvailable = _catalogState.value.availableEditions.firstOrNull { it.slug == downloaded.slug }
      val providers = runCatching { loadRegistryProviders() }.getOrDefault(emptyList())
      val provider = providers.firstOrNull { it.id == downloaded.providerId } ?: providers.firstOrNull()
      val edition = matchingAvailable ?: TafsirEditionInfo(
        id = downloaded.editionId,
        providerId = provider?.id ?: downloaded.providerId,
        slug = downloaded.slug,
        nameAr = downloaded.nameAr,
        authorName = downloaded.authorName,
        languageKey = downloaded.languageKey,
        languageLabelAr = downloaded.languageLabelAr,
        type = downloaded.type,
        urlPattern = provider?.urlPattern
          ?: "https://cdn.jsdelivr.net/gh/spa5k/tafsir_api@main/tafsir/{edition}/{surah}.json",
        version = provider?.version ?: downloaded.version,
        license = provider?.license ?: downloaded.license,
        attribution = downloaded.attribution,
        sourceName = downloaded.sourceName,
      )
      startOrResumeDownload(edition, forceUpdateAllSurahs = true, onCompleted = onCompleted)
    }
  }

  fun cancelDownload(editionId: String) {
    activeJobs.remove(editionId)?.cancel()
    _downloadStates.update { it - editionId }
  }

  suspend fun deleteDownloadedEdition(editionId: String) {
    cancelDownload(editionId)
    withContext(Dispatchers.IO) {
      val safeSlug = editionId.replace(NON_FILE_CHARS, "_")
      val dir = editionDir(editionId)
      if (dir.exists()) {
        dir.deleteRecursively()
      }
      if (storageManager != null) {
        storageManager.deleteItemEverywhere(
          category = StorageCategory.TAFSIR,
          itemId = safeSlug,
          relativePathOrDir = safeSlug,
          isDirectory = true,
        )
        val prefix = "tafsir:${safeSlug}_"
        val trackedIds = storageManager.state.value.itemLocations.keys
          .filter { it.startsWith(prefix) }
          .map { it.removePrefix("tafsir:") }
        trackedIds.forEach { storageManager.removeItemLocation(StorageCategory.TAFSIR, it) }
      }
      refreshLocalDownloadsSnapshot()
    }
  }

  private fun buildEditionMetaJson(edition: TafsirEditionInfo): JSONObject = JSONObject().apply {
    put("editionId", edition.id)
    put("providerId", edition.providerId)
    put("slug", edition.slug)
    put("nameAr", edition.nameAr)
    put("authorName", edition.authorName)
    put("languageKey", edition.languageKey)
    put("languageLabelAr", edition.languageLabelAr)
    put("type", edition.type.key)
    put("version", edition.version)
    put("license", edition.license)
    put("attribution", edition.attribution)
    put("sourceName", edition.sourceName)
  }

  private fun writeEditionMeta(dir: File, edition: TafsirEditionInfo) {
    val obj = buildEditionMetaJson(edition)
    val tmp = File(dir, "$META_FILE.tmp")
    tmp.writeText(obj.toString(), Charsets.UTF_8)
    tmp.renameTo(File(dir, META_FILE))
  }

  suspend fun readAyahTextOffline(
    slug: String,
    surahId: Int,
    ayahNumber: Int,
  ): String? = withContext(Dispatchers.IO) {
    val safeSlug = slug.replace(NON_FILE_CHARS, "_")
    val localFile = File(editionDir(slug), "surah_$surahId.json")
    val rawText: String? = when {
      localFile.exists() && localFile.length() > 0L -> runCatching { localFile.readText(Charsets.UTF_8) }.getOrNull()
      storageManager != null -> {
        val resolved = storageManager.findExistingItem(
          category = StorageCategory.TAFSIR,
          itemId = "${safeSlug}_surah_$surahId",
          relativePath = "$safeSlug/surah_$surahId.json",
          validator = { it.exists() && it.length() > 2L },
          safValidator = { _, size -> size > 2L },
        )
        when (resolved) {
          is ResolvedStorageFile.LocalFile -> runCatching { resolved.file.readText(Charsets.UTF_8) }.getOrNull()
          is ResolvedStorageFile.SafUri -> storageManager.readSafTextUtf8(resolved.uri)
          null -> null
        }
      }
      else -> null
    }
    if (rawText.isNullOrBlank()) return@withContext null
    runCatching {
      val map = parseSurahTafsirPayload(rawText)
      cleanHtml(map[ayahNumber].orEmpty()).ifBlank { null }
    }.getOrNull()
  }

  /**
   * Parses BOTH real spa5k/tafsir_api per-surah JSON formats observed in the wild:
   * 1) `{"ayahs": [{"ayah": 1, "surah": 1, "text": "..."}]}`
   * 2) Top-level array `[{"ayah": 1, "surah": 1, "text": "..."}]`
   */
  internal fun parseSurahTafsirPayload(raw: String): Map<Int, String> {
    val trimmed = raw.trim()
    val arr = when {
      trimmed.startsWith("{") -> {
        val obj = JSONObject(trimmed)
        obj.optJSONArray("ayahs") ?: throw IOException("صيغة ملف السورة غير صالحة")
      }
      trimmed.startsWith("[") -> JSONArray(trimmed)
      else -> throw IOException("صيغة ملف التفسير غير معروفة")
    }
    val out = HashMap<Int, String>(arr.length())
    for (i in 0 until arr.length()) {
      val item = arr.optJSONObject(i) ?: continue
      val ayahNum = when {
        item.has("ayah") -> item.optInt("ayah", -1)
        item.has("verse_number") -> item.optInt("verse_number", -1)
        item.has("numberInSurah") -> item.optInt("numberInSurah", -1)
        item.has("verse_key") -> item.optString("verse_key").substringAfter(":").toIntOrNull() ?: -1
        else -> -1
      }
      if (ayahNum <= 0) continue
      val text = item.optString("text", "")
      if (text.isNotBlank()) {
        out[ayahNum] = text
      }
    }
    return out
  }

  private fun executeGetString(url: String): String {
    val req = Request.Builder().url(url).get().build()
    QuranApiClient.okHttpClient.newCall(req).execute().use { resp ->
      if (!resp.isSuccessful) throw IOException("HTTP ${resp.code}")
      return resp.body?.string() ?: throw IOException("استجابة فارغة")
    }
  }

  private fun executeGetBytes(url: String): ByteArray {
    val req = Request.Builder().url(url).get().build()
    QuranApiClient.okHttpClient.newCall(req).execute().use { resp ->
      if (!resp.isSuccessful) throw IOException("HTTP ${resp.code}")
      return resp.body?.bytes() ?: throw IOException("بيانات فارغة")
    }
  }

  private fun cleanHtml(raw: String): String {
    if (raw.isBlank()) return ""
    val withoutSups = raw.replace(SUP_REGEX, "")
    return HtmlCompat.fromHtml(withoutSups, HtmlCompat.FROM_HTML_MODE_COMPACT)
      .toString()
      .trim()
  }
}
