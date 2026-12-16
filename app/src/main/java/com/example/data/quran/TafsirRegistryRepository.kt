package com.example.data.quran

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.Immutable
import androidx.core.text.HtmlCompat
import androidx.work.WorkManager
import com.example.data.downloads.DownloadNotificationHelper
import com.example.data.downloads.TafsirDownloadQueueStore
import com.example.data.downloads.TafsirDownloadTask
import com.example.data.downloads.TafsirDownloadWorker
import com.example.data.storage.ResolvedStorageFile
import com.example.data.storage.SegmentedHttpStatusException
import com.example.data.storage.StorageCategory
import com.example.data.storage.StorageLocationManager
import com.example.data.storage.StorageTarget
import com.example.data.storage.StorageTargetKind
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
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
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.coroutineContext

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
  val originalName: String = nameAr,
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
  val originalName: String = nameAr,
)

@Immutable
data class TafsirDownloadState(
  val editionId: String,
  val isDownloading: Boolean = false,
  val isPaused: Boolean = false,
  val isWaitingForNetwork: Boolean = false,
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
        "malayalam", "ml" -> "الملايالامية"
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
        "tagalog", "tl" -> "التاغالوغية"
        "filipino", "fil" -> "الفلبينية"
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
        "kyrgyz", "kirghiz", "ky" -> "القرغيزية"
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
        "central khmer", "khmer", "km" -> "الخميرية"
        "fulah", "fulani", "ff" -> "الفولانية"
        "other", "multi", "" -> "لغات أخرى"
        else -> resolveLanguageNameViaLocale(key) ?: "لغة أخرى"
      }
    }

    private fun resolveLanguageNameViaLocale(key: String): String? {
      if (key.isBlank()) return null
      val arLocale = Locale.forLanguageTag("ar")
      val direct = Locale.forLanguageTag(key)
      val directDisplay = direct.getDisplayLanguage(arLocale).trim()
      if (directDisplay.isNotBlank() &&
        !directDisplay.equals(key, ignoreCase = true) &&
        directDisplay.any { it in '\u0600'..'\u06FF' }
      ) {
        return directDisplay
      }
      val matched = Locale.getAvailableLocales().firstOrNull { loc ->
        loc.language.equals(key, ignoreCase = true) ||
          loc.getDisplayLanguage(Locale.ENGLISH).equals(key, ignoreCase = true)
      } ?: return null
      val displayAr = matched.getDisplayLanguage(arLocale).trim()
      return displayAr.takeIf {
        it.isNotBlank() &&
          !it.equals(key, ignoreCase = true) &&
          it.any { ch -> ch in '\u0600'..'\u06FF' }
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
    fun cleanupPartFilesForSlug(context: Context, slug: String) {
      val safeSlug = slug.replace(NON_FILE_CHARS, "_")
      val internalDir = File(context.applicationContext.filesDir, "$ROOT_DIR/$safeSlug")
      if (internalDir.exists()) {
        internalDir.listFiles()?.forEach { f ->
          if (f.isFile && (f.name.endsWith(".part") || f.name.endsWith(".tmp"))) {
            f.delete()
          }
        }
      }
      val stagingSub = File(context.applicationContext.filesDir, "qabasat_staging/$ROOT_DIR/$safeSlug")
      if (stagingSub.exists()) {
        stagingSub.deleteRecursively()
      }
    }
  }

  private val baseDir = File(context.filesDir, ROOT_DIR)
  private val catalogMutex = Mutex()
  private val queueStore = TafsirDownloadQueueStore.getInstance(context)
  private val pendingCompletedCallbacks = ConcurrentHashMap<String, suspend () -> Unit>()
  private val eventListenerScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

  @Volatile
  private var cachedProviders: List<InsightRegistryProvider>? = null

  private val _catalogState = MutableStateFlow(TafsirCatalogUiState())
  val catalogState: StateFlow<TafsirCatalogUiState> = _catalogState.asStateFlow()

  val downloadStates: StateFlow<Map<String, TafsirDownloadState>> = queueStore.downloadStates

  init {
    scope.coroutineContext[Job]?.invokeOnCompletion {
      eventListenerScope.cancel()
    }
    scope.launch(Dispatchers.IO) {
      refreshLocalDownloadsSnapshot()
    }
    eventListenerScope.launch {
      queueStore.completedEvents.collect { edition ->
        refreshLocalDownloadsSnapshot()
        pendingCompletedCallbacks.remove(edition.id)?.invoke()
      }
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
      val rawSourceName = obj.optString("source").trim()
      val type = if (isIrab) InsightSourceType.IRAB else inferSourceType(slug, langKey, rawName)
      val displayName = TafsirVerifiedArabicOverrides.findOverrideName(
        sourceUrl = rawSourceName,
        originalName = rawName,
        languageKey = langKey,
      ) ?: rawName
      out.add(
        TafsirEditionInfo(
          id = slug,
          providerId = provider.id,
          slug = slug,
          nameAr = displayName,
          authorName = rawAuthor,
          languageKey = langKey,
          languageLabelAr = languageLabelAr(langKey),
          type = type,
          urlPattern = provider.urlPattern,
          version = provider.version,
          license = provider.license,
          attribution = if (rawSourceName.isNotBlank()) "${provider.attribution} • $rawSourceName" else provider.attribution,
          sourceName = rawSourceName,
          originalName = rawName,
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
    val catalogMatch = (_catalogState.value.availableEditions.takeIf { it.isNotEmpty() } ?: readCachedCatalogOrNull().orEmpty())
      .firstOrNull { it.slug == slug }
    val editionId = meta.optString("editionId").ifBlank { slug }
    val rawLangKey = (catalogMatch?.languageKey ?: meta.optString("languageKey", "arabic")).lowercase(Locale.ROOT)
    val rawOriginalName = catalogMatch?.originalName
      ?: meta.optString("originalName").ifBlank { meta.optString("nameAr", slug) }
    val rawAuthor = catalogMatch?.authorName ?: meta.optString("authorName", "")
    val rawSource = catalogMatch?.sourceName ?: meta.optString("sourceName", "")
    val storedType = InsightSourceType.fromKey(meta.optString("type", "tafsir"))
    val resolvedType = catalogMatch?.type ?: if (isIrabEdition(slug, rawOriginalName)) InsightSourceType.IRAB else storedType
    val resolvedNameAr = catalogMatch?.nameAr
      ?: TafsirVerifiedArabicOverrides.findOverrideName(rawSource, rawOriginalName, rawLangKey)
      ?: rawOriginalName
    return DownloadedTafsirEdition(
      editionId = editionId,
      providerId = meta.optString("providerId", "spa5k_tafsir_api"),
      slug = slug,
      nameAr = resolvedNameAr,
      authorName = rawAuthor,
      languageKey = rawLangKey,
      languageLabelAr = languageLabelAr(rawLangKey),
      type = resolvedType,
      version = meta.optString("version", "1.0.0"),
      license = meta.optString("license", ""),
      attribution = catalogMatch?.attribution ?: meta.optString("attribution", ""),
      sourceName = rawSource,
      completedSurahs = surahCount.coerceIn(0, TOTAL_SURAHS),
      totalSurahs = TOTAL_SURAHS,
      downloadedBytes = totalBytes,
      isComplete = surahCount >= TOTAL_SURAHS,
      originalName = rawOriginalName,
    )
  }

  fun startOrResumeDownload(
    edition: TafsirEditionInfo,
    forceUpdateAllSurahs: Boolean = false,
    targetOverride: StorageTarget? = null,
    onCompleted: (suspend () -> Unit)? = null,
  ) {
    if (onCompleted != null) {
      pendingCompletedCallbacks[edition.id] = onCompleted
    }
    val chosenTarget = targetOverride
      ?: storageManager?.state?.value?.effectiveTarget(StorageCategory.TAFSIR)
      ?: StorageTarget.INTERNAL_DEFAULT

    scope.launch(Dispatchers.IO) {
      val existingTask = queueStore.getTask(edition.id)
      val (doneCount, doneBytes) = if (!forceUpdateAllSurahs) {
        scanExistingSurahsCountAndBytes(edition.slug, chosenTarget)
      } else {
        (existingTask?.updatedSurahs?.size ?: 0) to (existingTask?.downloadedBytes ?: 0L)
      }

      queueStore.enqueueOrResume(
        edition = edition,
        forceUpdateAllSurahs = forceUpdateAllSurahs,
        target = chosenTarget,
        initialCompletedSurahs = doneCount,
        initialDownloadedBytes = doneBytes,
      )
      TafsirDownloadWorker.enqueue(context)
    }
  }

  fun pauseDownload(editionId: String) {
    queueStore.pause(editionId)
    if (!queueStore.hasRunnableTasks()) {
      runCatching { WorkManager.getInstance(context.applicationContext).cancelUniqueWork(TafsirDownloadWorker.UNIQUE_WORK_NAME) }
      DownloadNotificationHelper.cancelTafsirNotification(context)
    }
  }

  fun cancelDownload(editionId: String) {
    val removed = queueStore.cancel(editionId)
    pendingCompletedCallbacks.remove(editionId)
    cleanupPartFilesForSlug(context, removed?.edition?.slug ?: editionId)
    if (!queueStore.hasRunnableTasks()) {
      runCatching { WorkManager.getInstance(context.applicationContext).cancelUniqueWork(TafsirDownloadWorker.UNIQUE_WORK_NAME) }
      DownloadNotificationHelper.cancelTafsirNotification(context)
    }
    scope.launch(Dispatchers.IO) {
      refreshLocalDownloadsSnapshot()
    }
  }

  internal suspend fun executePersistedDownloadTask(
    task: TafsirDownloadTask,
    isStillRunnable: () -> Boolean,
    onProgress: suspend (completedSurahs: Int, downloadedBytes: Long, updatedSurahs: Set<Int>) -> Unit,
    httpClient: OkHttpClient = QuranApiClient.okHttpClient,
  ) = withContext(Dispatchers.IO) {
    val edition = task.edition
    val chosenTarget = task.target

    if (storageManager != null) {
      storageManager.ensureFreeSpace(chosenTarget, StorageCategory.TAFSIR, 6L * 1024L * 1024L).getOrThrow()
    }

    val safeSlug = edition.slug.replace(NON_FILE_CHARS, "_")
    val localDir: File? = when (chosenTarget.kind) {
      StorageTargetKind.INTERNAL -> File(baseDir, safeSlug).apply { mkdirs() }
      StorageTargetKind.SD_APP -> {
        val sdRoot = storageManager?.localCategoryDirOrNull(chosenTarget, StorageCategory.TAFSIR)
          ?: throw IOException("غير متاح – وصّل الذاكرة أو اختر المجلد من جديد")
        File(sdRoot, safeSlug).apply { mkdirs() }
      }
      StorageTargetKind.SAF_TREE -> null
    }
    val partTempDir = localDir ?: File(context.filesDir, "qabasat_staging/$ROOT_DIR/$safeSlug").apply { mkdirs() }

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
    if (task.forceUpdateAllSurahs) {
      alreadyDone.addAll(task.updatedSurahs)
      if (localDir != null) {
        for (surah in alreadyDone) {
          val f = File(localDir, "surah_$surah.json")
          if (f.exists() && f.length() > 2L) currentBytes += f.length()
        }
      } else {
        currentBytes = task.downloadedBytes
      }
    } else {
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

    onProgress(alreadyDone.size, currentBytes, alreadyDone.toSet())
    if (alreadyDone.size >= TOTAL_SURAHS) return@withContext

    val pendingSurahs = (1..TOTAL_SURAHS).filter { !alreadyDone.contains(it) }
    val semaphore = Semaphore(CONCURRENT_SURAH_DOWNLOADS)
    val stateMutex = Mutex()
    val trackedUpdated = HashSet<Int>(alreadyDone)
    var runningBytes = currentBytes

    coroutineScope {
      pendingSurahs.map { surahNum ->
        async(Dispatchers.IO) {
          semaphore.withPermit {
            coroutineContext.ensureActive()
            if (!isStillRunnable()) {
              throw CancellationException("Download paused or canceled")
            }
            val url = edition.urlPattern
              .replace("{edition}", edition.slug)
              .replace("{surah}", surahNum.toString())
            val partFile = File(partTempDir, "surah_$surahNum.json.part")
            val payloadBytes = executeGetBytesWithRange(
              url = url,
              partFile = partFile,
              httpClient = httpClient,
              isStillRunnable = isStillRunnable,
            )
            // Validate JSON before committing
            parseSurahTafsirPayload(payloadBytes.decodeToString())

            if (localDir != null) {
              val targetFile = File(localDir, "surah_$surahNum.json")
              if (targetFile.exists()) targetFile.delete()
              if (!partFile.renameTo(targetFile)) {
                targetFile.writeBytes(payloadBytes)
                partFile.delete()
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
              partFile.delete()
            }

            val progressSnapshot = stateMutex.withLock {
              trackedUpdated.add(surahNum)
              runningBytes += payloadBytes.size.toLong()
              Triple(trackedUpdated.size, runningBytes, if (task.forceUpdateAllSurahs) trackedUpdated.toSet() else emptySet())
            }
            onProgress(progressSnapshot.first, progressSnapshot.second, progressSnapshot.third)
          }
        }
      }.awaitAll()
    }
  }

  private fun scanExistingSurahsCountAndBytes(slug: String, target: StorageTarget): Pair<Int, Long> {
    val safeSlug = slug.replace(NON_FILE_CHARS, "_")
    val localDir: File? = when (target.kind) {
      StorageTargetKind.INTERNAL -> File(baseDir, safeSlug)
      StorageTargetKind.SD_APP -> storageManager?.localCategoryDirOrNull(target, StorageCategory.TAFSIR)?.let { File(it, safeSlug) }
      StorageTargetKind.SAF_TREE -> null
    }
    var count = 0
    var bytes = 0L
    if (localDir != null && localDir.exists()) {
      for (surah in 1..TOTAL_SURAHS) {
        val f = File(localDir, "surah_$surah.json")
        if (f.exists() && f.length() > 2L) {
          count++
          bytes += f.length()
        }
      }
    }
    return count to bytes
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
        originalName = downloaded.originalName,
      )
      startOrResumeDownload(edition, forceUpdateAllSurahs = true, onCompleted = onCompleted)
    }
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
    put("originalName", edition.originalName)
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

  internal fun executeGetBytesWithRange(
    url: String,
    partFile: File,
    httpClient: OkHttpClient = QuranApiClient.okHttpClient,
    isStillRunnable: () -> Boolean = { true },
  ): ByteArray {
    partFile.parentFile?.mkdirs()
    val metaFile = File(partFile.parentFile, "${partFile.name}.meta")
    val savedMeta = if (metaFile.exists() && metaFile.isFile) {
      runCatching { JSONObject(metaFile.readText(Charsets.UTF_8)) }.getOrNull()
    } else {
      null
    }
    if (savedMeta != null && savedMeta.optString("url", "").let { it.isNotBlank() && it != url }) {
      partFile.delete()
      metaFile.delete()
    }
    val existingLen = if (partFile.exists() && partFile.isFile) partFile.length() else 0L
    val prevEtag = savedMeta?.optString("etag", "").orEmpty()
    val prevLastMod = savedMeta?.optString("lastModified", "").orEmpty()
    val validatorToken = prevEtag.takeIf { it.isNotBlank() } ?: prevLastMod.takeIf { it.isNotBlank() }

    val reqBuilder = Request.Builder().url(url).get()
    if (existingLen > 0L) {
      reqBuilder.header("Range", "bytes=$existingLen-")
      validatorToken?.let { reqBuilder.header("If-Range", it) }
    }
    return httpClient.newCall(reqBuilder.build()).execute().use { resp ->
      if (resp.code == 416 && existingLen > 0L) {
        partFile.delete()
        metaFile.delete()
        return@use executeGetBytesWithRange(url, partFile, httpClient, isStillRunnable)
      }
      if (resp.code in listOf(403, 404, 410)) {
        partFile.delete()
        metaFile.delete()
        throw SegmentedHttpStatusException(resp.code, "الملف غير متوفر على الخادم (${resp.code})")
      }
      if (!resp.isSuccessful) {
        throw SegmentedHttpStatusException(resp.code, "HTTP ${resp.code}")
      }
      val remoteEtag = resp.header("ETag").orEmpty().trim()
      val remoteLastMod = resp.header("Last-Modified").orEmpty().trim()
      val validatorOk = when {
        prevEtag.isNotBlank() && remoteEtag.isNotBlank() -> prevEtag == remoteEtag
        prevLastMod.isNotBlank() && remoteLastMod.isNotBlank() -> prevLastMod == remoteLastMod
        else -> true
      }
      val body = resp.body ?: throw IOException("بيانات فارغة")
      val isResuming = resp.code == 206 && existingLen > 0L && validatorOk &&
        resp.header("Content-Range")?.trim()?.startsWith("bytes $existingLen-") == true
      if (!isResuming && partFile.exists()) {
        partFile.delete()
      }
      if (!isResuming || remoteEtag.isNotBlank() || remoteLastMod.isNotBlank()) {
        runCatching {
          metaFile.writeText(
            JSONObject().apply {
              put("url", url)
              put("etag", remoteEtag)
              put("lastModified", remoteLastMod)
            }.toString(),
            Charsets.UTF_8,
          )
        }
      }
      body.byteStream().use { input ->
        FileOutputStream(partFile, isResuming).use { output ->
          val buf = ByteArray(32 * 1024)
          while (true) {
            if (!isStillRunnable()) {
              throw CancellationException("Download paused or canceled")
            }
            val read = input.read(buf)
            if (read <= 0) break
            output.write(buf, 0, read)
          }
          output.flush()
        }
      }
      val bytes = partFile.readBytes()
      metaFile.delete()
      bytes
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
