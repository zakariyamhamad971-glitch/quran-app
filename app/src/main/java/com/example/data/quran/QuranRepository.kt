package com.example.data.quran

import android.content.Context
import android.util.LruCache
import com.example.data.integrity.AssetHashStatus
import com.example.data.integrity.VerifiedDiskCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.json.JSONObject

class QuranRepository(
  private val context: Context,
  val diskCache: VerifiedDiskCache,
  val fontManager: PageFontManager,
) {
  private val chaptersAdapter = QuranApiClient.moshi.adapter(ChaptersResponse::class.java)
  private val juzsAdapter = QuranApiClient.moshi.adapter(JuzsResponse::class.java)
  private val juzVersesAdapter = QuranApiClient.moshi.adapter(VersesByJuzResponse::class.java)
  private val pageAdapter = QuranApiClient.moshi.adapter(VersesByPageResponse::class.java)
  private val verseKeyAdapter = QuranApiClient.moshi.adapter(VerseByKeyResponse::class.java)
  private val alQuranPageAdapter = QuranApiClient.moshi.adapter(AlQuranCloudPageResponse::class.java)

  @Volatile
  private var cachedSurahs: List<SurahMeta>? = null
  @Volatile
  private var cachedJuzs: List<JuzMeta>? = null
  @Volatile
  private var cachedJuzQuarters: List<JuzQuarterMeta>? = null
  @Volatile
  private var cachedBasmalahWords: List<WordDto>? = null
  @Volatile
  private var cachedTajweedLegend: List<TajweedRuleInfo>? = null
  @Volatile
  private var cachedCredits: List<CreditSourceInfo>? = null
  @Volatile
  private var cachedAssetHashes: List<AssetHashStatus>? = null

  companion object {
    const val LAYOUT_CACHE_VERSION = 9
  }

  // Compute each page layout once and keep up to 10 pages (covering +-2 prefetch + 8 bitmap pages)
  private val pageMemoryCache = LruCache<String, MushafPageData>(10)

  fun clearInMemoryPageCache() {
    pageMemoryCache.evictAll()
  }

  suspend fun getSurahs(): Result<List<SurahMeta>> = runCatching {
    cachedSurahs?.let { return@runCatching it }
    withContext(Dispatchers.IO) {
      cachedSurahs?.let { return@withContext it }
      val bytes = diskCache.readVerifiedBytes("api/chapters_ar.json") ?: run {
        val resp = QuranApiClient.quranComApi.getChaptersRaw("ar")
        if (!resp.isSuccessful) error("فشل جلب قائمة السور (${resp.code()})")
        val body = resp.body()?.bytes() ?: error("استجابة فارغة لقائمة السور")
        diskCache.writeVerifiedBytes("api/chapters_ar.json", body)
        body
      }
      val parsed = runCatching { chaptersAdapter.fromJson(bytes.decodeToString()) }.getOrNull()
        ?: run {
          diskCache.deleteFile("api/chapters_ar.json")
          error("تعذر قراءة بيانات السور")
        }
      val list = parsed.chapters.map { dto ->
        SurahMeta(
          id = dto.id,
          nameArabic = dto.name_arabic,
          revelationOrder = dto.revelation_order,
          versesCount = dto.verses_count,
          bismillahPre = dto.bismillah_pre,
          startPage = dto.pages.firstOrNull() ?: 1,
          endPage = dto.pages.lastOrNull() ?: 1,
          makki = dto.revelation_place.equals("makkah", ignoreCase = true),
        )
      }
      cachedSurahs = list
      list
    }
  }

  suspend fun getJuzs(): Result<List<JuzMeta>> = runCatching {
    cachedJuzs?.let { return@runCatching it }

    withContext(Dispatchers.IO) {
      cachedJuzs?.let { return@withContext it }

      val cachedBytes = diskCache.readVerifiedBytes("api/juzs_resolved.json")
      if (cachedBytes != null) {
        val cachedList = runCatching {
          val root = JSONObject(cachedBytes.decodeToString())
          val arr = root.getJSONArray("juzs")
          (0 until arr.length()).map { idx ->
            val obj = arr.getJSONObject(idx)
            JuzMeta(
              juzNumber = obj.getInt("juzNumber"),
              startPage = obj.getInt("startPage"),
              firstSurahId = obj.getInt("firstSurahId"),
              firstAyah = obj.getInt("firstAyah"),
            )
          }
        }.getOrNull()
        if (cachedList != null) {
          cachedJuzs = cachedList
          return@withContext cachedList
        } else {
          diskCache.deleteFile("api/juzs_resolved.json")
        }
      }

      val juzResp = QuranApiClient.quranComApi.getJuzsRaw()
      if (!juzResp.isSuccessful) error("فشل جلب قائمة الأجزاء")
      val juzJson = juzResp.body()?.string() ?: error("بيانات الأجزاء فارغة")
      val juzParsed = juzsAdapter.fromJson(juzJson) ?: error("تعذر قراءة بيانات الأجزاء")

      val uniqueJuz = juzParsed.juzs.distinctBy { it.juz_number }.sortedBy { it.juz_number }
      val resolved = coroutineScope {
        uniqueJuz.map { juzDto ->
          async(Dispatchers.IO) {
            val firstEntry = juzDto.verse_mapping.entries
              .minByOrNull { it.key.toIntOrNull() ?: Int.MAX_VALUE }
            val surahId = firstEntry?.key?.toIntOrNull() ?: 1
            val firstAyah = firstEntry?.value?.substringBefore("-")?.toIntOrNull() ?: 1
            val firstVerseResp = QuranApiClient.quranComApi.getFirstVerseByJuzRaw(juzDto.juz_number)
            val pageNumber = if (firstVerseResp.isSuccessful) {
              val vBytes = firstVerseResp.body()?.string()
              val vParsed = vBytes?.let { pageAdapter.fromJson(it) }
              vParsed?.verses?.firstOrNull()?.page_number ?: 1
            } else {
              1
            }
            JuzMeta(
              juzNumber = juzDto.juz_number,
              startPage = pageNumber,
              firstSurahId = surahId,
              firstAyah = firstAyah,
            )
          }
        }.awaitAll()
      }

      val outRoot = JSONObject().apply {
        val arr = org.json.JSONArray()
        for (item in resolved) {
          arr.put(
            JSONObject().apply {
              put("juzNumber", item.juzNumber)
              put("startPage", item.startPage)
              put("firstSurahId", item.firstSurahId)
              put("firstAyah", item.firstAyah)
            },
          )
        }
        put("juzs", arr)
      }
      diskCache.writeVerifiedBytes("api/juzs_resolved.json", outRoot.toString().encodeToByteArray())
      cachedJuzs = resolved
      resolved
    }
  }

  suspend fun getJuzQuarters(): Result<List<JuzQuarterMeta>> = runCatching {
    cachedJuzQuarters?.let { return@runCatching it }

    withContext(Dispatchers.IO) {
      cachedJuzQuarters?.let { return@withContext it }

      val cachedBytes = diskCache.readVerifiedBytes("api/juz_quarters_v1.json")
      if (cachedBytes != null) {
        val cachedQuarters = runCatching {
          val root = JSONObject(cachedBytes.decodeToString())
          val arr = root.getJSONArray("quarters")
          (0 until arr.length()).map { idx ->
            val obj = arr.getJSONObject(idx)
            JuzQuarterMeta(
              rubNumber = obj.getInt("rubNumber"),
              juzNumber = obj.getInt("juzNumber"),
              hizbNumber = obj.getInt("hizbNumber"),
              quarterInHizb = obj.getInt("quarterInHizb"),
              pageNumber = obj.getInt("pageNumber"),
              surahId = obj.getInt("surahId"),
              ayahNumber = obj.getInt("ayahNumber"),
              openingWords = obj.getString("openingWords"),
            )
          }
        }.getOrNull()
        if (!cachedQuarters.isNullOrEmpty()) {
          cachedJuzQuarters = cachedQuarters
          return@withContext cachedQuarters
        } else {
          diskCache.deleteFile("api/juz_quarters_v1.json")
        }
      }

      val semaphore = Semaphore(6)
      val perJuzQuarters = coroutineScope {
        (1..30).map { juzNum ->
          async(Dispatchers.IO) {
            semaphore.withPermit {
              val allVerses = mutableListOf<VerseDto>()
              var page = 1
              while (true) {
                val resp = QuranApiClient.quranComApi.getJuzVersesWithRubRaw(
                  juz = juzNum,
                  perPage = 1000,
                  page = page,
                )
                if (!resp.isSuccessful) error("فشل جلب أرباع الجزء $juzNum (${resp.code()})")
                val body = resp.body()?.string() ?: error("بيانات أرباع الجزء $juzNum فارغة")
                val parsed = juzVersesAdapter.fromJson(body) ?: error("تعذر قراءة أرباع الجزء $juzNum")
                allVerses.addAll(parsed.verses)
                val next = parsed.pagination?.next_page
                if (next == null || next <= page) break
                page = next
              }

              val seenRubs = LinkedHashMap<Int, VerseDto>()
              for (v in allVerses) {
                val rub = v.rub_el_hizb_number ?: continue
                if (rub !in 1..240) continue
                if (!seenRubs.containsKey(rub)) {
                  seenRubs[rub] = v
                }
              }

              seenRubs.entries
                .sortedBy { it.key }
                .map { (rub, v) ->
                  val keyParts = v.verse_key.split(":")
                  val surahId = keyParts.getOrNull(0)?.toIntOrNull() ?: 1
                  val ayahNum = keyParts.getOrNull(1)?.toIntOrNull() ?: 1
                  val quarterInHizb = (rub - 1) % 4
                  val hizbNum = v.hizb_number.takeIf { it in 1..60 } ?: (((rub - 1) / 4) + 1)
                  JuzQuarterMeta(
                    rubNumber = rub,
                    juzNumber = juzNum,
                    hizbNumber = hizbNum,
                    quarterInHizb = quarterInHizb,
                    pageNumber = v.page_number.coerceIn(1, 604),
                    surahId = surahId,
                    ayahNumber = ayahNum,
                    openingWords = formatQuarterOpeningWords(v.text_uthmani.orEmpty()),
                  )
                }
            }
          }
        }.awaitAll()
      }

      val resolved = perJuzQuarters.flatten().sortedBy { it.rubNumber }
      if (resolved.isEmpty()) error("لم يتم العثور على أرباع الأجزاء")

      val outRoot = JSONObject().apply {
        val arr = org.json.JSONArray()
        for (item in resolved) {
          arr.put(
            JSONObject().apply {
              put("rubNumber", item.rubNumber)
              put("juzNumber", item.juzNumber)
              put("hizbNumber", item.hizbNumber)
              put("quarterInHizb", item.quarterInHizb)
              put("pageNumber", item.pageNumber)
              put("surahId", item.surahId)
              put("ayahNumber", item.ayahNumber)
              put("openingWords", item.openingWords)
            },
          )
        }
        put("quarters", arr)
      }
      diskCache.writeVerifiedBytes("api/juz_quarters_v1.json", outRoot.toString().encodeToByteArray())
      cachedJuzQuarters = resolved
      resolved
    }
  }

  private fun formatQuarterOpeningWords(rawText: String): String {
    val cleaned = rawText
      .replace("\u06DE", "")
      .trim()
      .replace(Regex("\\s+"), " ")
    if (cleaned.isBlank()) return "..."
    val words = cleaned.split(" ").filter { it.isNotBlank() }
    val snippet = words.take(4).joinToString(" ")
    return "$snippet..."
  }

  private suspend fun getBasmalahWords(): List<WordDto> {
    cachedBasmalahWords?.let { return it }
    return withContext(Dispatchers.IO) {
      cachedBasmalahWords?.let { return@withContext it }
      val bytes = diskCache.readVerifiedBytes("api/verse_1_1.json") ?: run {
        val resp = QuranApiClient.quranComApi.getVerseByKeyRaw("1:1")
        if (!resp.isSuccessful) error("فشل جلب البسملة الرسمية (${resp.code()})")
        val body = resp.body()?.bytes() ?: error("بيانات البسملة فارغة")
        diskCache.writeVerifiedBytes("api/verse_1_1.json", body)
        body
      }
      val parsed = runCatching { verseKeyAdapter.fromJson(bytes.decodeToString()) }.getOrNull()
        ?: run {
          diskCache.deleteFile("api/verse_1_1.json")
          error("تعذر قراءة بيانات البسملة")
        }
      cachedBasmalahWords = parsed.verse.words
      parsed.verse.words
    }
  }

  private suspend fun loadRawPageVerses(pageNumber: Int): VersesByPageResponse {
    val pageBytes = diskCache.readVerifiedBytes("api/page_$pageNumber.json") ?: run {
      val resp = QuranApiClient.quranComApi.getVersesByPageRaw(page = pageNumber)
      if (!resp.isSuccessful) error("فشل تحميل الصفحة $pageNumber (${resp.code()})")
      val body = resp.body()?.bytes() ?: error("بيانات الصفحة $pageNumber فارغة")
      diskCache.writeVerifiedBytes("api/page_$pageNumber.json", body)
      body
    }
    return runCatching { pageAdapter.fromJson(pageBytes.decodeToString()) }.getOrNull()
      ?: run {
        diskCache.deleteFile("api/page_$pageNumber.json")
        error("تعذر قراءة الصفحة $pageNumber")
      }
  }

  suspend fun getExistingPageHeaderMeta(pageNumber: Int): PdfPageHeaderMeta? = withContext(Dispatchers.IO) {
    if (pageNumber !in 1..604) return@withContext null

    val versesResp = runCatching {
      val cachedBytes = diskCache.readVerifiedBytes("api/page_$pageNumber.json")
      if (cachedBytes != null) {
        pageAdapter.fromJson(cachedBytes.decodeToString())
      } else {
        loadRawPageVerses(pageNumber)
      }
    }.getOrNull()

    if (versesResp != null && versesResp.verses.isNotEmpty()) {
      val surahIds = versesResp.verses
        .mapNotNull { it.verse_key.substringBefore(":").toIntOrNull() }
        .distinct()
      val firstVerse = versesResp.verses.firstOrNull()
      return@withContext PdfPageHeaderMeta(
        pageNumber = pageNumber,
        surahIds = surahIds,
        juzNumber = firstVerse?.juz_number?.takeIf { it in 1..30 },
        hizbNumber = firstVerse?.hizb_number?.takeIf { it in 1..60 },
      )
    }

    val cachedSurahIds = cachedSurahs
      ?.filter { pageNumber in it.startPage..it.endPage }
      ?.map { it.id }
      .orEmpty()
    if (cachedSurahIds.isNotEmpty()) {
      return@withContext PdfPageHeaderMeta(
        pageNumber = pageNumber,
        surahIds = cachedSurahIds,
        juzNumber = null,
        hizbNumber = null,
      )
    }
    null
  }

  suspend fun getCachedPageVerseEndpoints(pageNumber: Int): Pair<String?, String?> = withContext(Dispatchers.IO) {
    if (pageNumber !in 1..604) return@withContext null to null
    val bytes = diskCache.readVerifiedBytes("api/page_$pageNumber.json") ?: return@withContext null to null
    val parsed = runCatching { pageAdapter.fromJson(bytes.decodeToString()) }.getOrNull()
      ?: return@withContext null to null
    val firstKey = parsed.verses.firstOrNull()?.verse_key
    val lastKey = parsed.verses.lastOrNull()?.verse_key
    firstKey to lastKey
  }

  suspend fun getPage(
    pageNumber: Int,
    edition: MushafEdition = MushafEdition.MADINAH_1421,
    includeTajweedFallback: Boolean = false,
  ): Result<MushafPageData> = runCatching {
    val cacheKey = "v${LAYOUT_CACHE_VERSION}_${edition.name}_${pageNumber}_$includeTajweedFallback"
    pageMemoryCache.get(cacheKey)?.let { return@runCatching it }

    val built = buildPageInternal(
      pageNumber = pageNumber,
      edition = edition,
      includeTajweedFallback = includeTajweedFallback,
    )
    pageMemoryCache.put(cacheKey, built)
    built
  }

  /**
   * Loads and builds a page for background global font sizing without evicting the active
   * reader page LRU cache.
   */
  suspend fun getPageForMeasurement(
    pageNumber: Int,
    edition: MushafEdition = MushafEdition.MADINAH_1421,
    includeTajweedFallback: Boolean = false,
  ): Result<MushafPageData> = runCatching {
    val cacheKey = "v${LAYOUT_CACHE_VERSION}_${edition.name}_${pageNumber}_$includeTajweedFallback"
    pageMemoryCache.get(cacheKey)?.let { return@runCatching it }
    buildPageInternal(
      pageNumber = pageNumber,
      edition = edition,
      includeTajweedFallback = includeTajweedFallback,
    )
  }

  private suspend fun buildPageInternal(
    pageNumber: Int,
    edition: MushafEdition,
    includeTajweedFallback: Boolean,
  ): MushafPageData = withContext(Dispatchers.IO) {
    val surahs = getSurahs().getOrThrow().associateBy { it.id }
    val basmalahWords = getBasmalahWords()
    val qulLines = QulPageLayoutLoader.getPageLines(context, edition, pageNumber)

    val currentVersesResp = loadRawPageVerses(pageNumber)
    val responses = mutableListOf(currentVersesResp)

    val expectedCount = qulLines
      .filter { it.type == "ayah" && it.first != null && it.last != null }
      .let { ayahLines ->
        if (ayahLines.isEmpty()) 0
        else (ayahLines.maxOf { it.last!! } - ayahLines.minOf { it.first!! } + 1)
      }

    if (expectedCount > 0 &&
      MushafPageBuilder.countExpandedWordsForPage(pageNumber, responses) < expectedCount &&
      pageNumber > 1
    ) {
      runCatching { loadRawPageVerses(pageNumber - 1) }.getOrNull()?.let { prevResp ->
        responses.add(0, prevResp)
      }
    }

    if (expectedCount > 0 &&
      MushafPageBuilder.countExpandedWordsForPage(pageNumber, responses) < expectedCount &&
      pageNumber < 604
    ) {
      runCatching { loadRawPageVerses(pageNumber + 1) }.getOrNull()?.let { nextResp ->
        responses.add(nextResp)
      }
    }

    val tajweedTexts = if (includeTajweedFallback) {
      fetchTajweedPageTexts(pageNumber)
    } else {
      emptyMap()
    }

    if (qulLines.isNotEmpty()) {
      MushafPageBuilder.buildPageFromQulLayout(
        pageNumber = pageNumber,
        qulLines = qulLines,
        versesResponses = responses,
        chaptersById = surahs,
        basmalahTokens = basmalahWords,
        tajweedAyahTexts = tajweedTexts,
      )
    } else {
      MushafPageBuilder.buildPage(
        pageNumber = pageNumber,
        versesResponse = currentVersesResp,
        chaptersById = surahs,
        basmalahTokens = basmalahWords,
        tajweedAyahTexts = tajweedTexts,
      )
    }
  }

  internal suspend fun ensurePageJsonCached(pageNumber: Int) = withContext(Dispatchers.IO) {
    if (diskCache.getVerifiedFile("api/page_$pageNumber.json") != null) return@withContext
    val resp = QuranApiClient.quranComApi.getVersesByPageRaw(page = pageNumber)
    if (!resp.isSuccessful) error("فشل تحميل بيانات الصفحة $pageNumber (${resp.code()})")
    val body = resp.body()?.bytes() ?: error("بيانات الصفحة $pageNumber فارغة")
    val parsed = pageAdapter.fromJson(body.decodeToString())
      ?: error("بيانات الصفحة $pageNumber غير صالحة")
    if (parsed.verses.isEmpty()) error("بيانات الصفحة $pageNumber غير مكتملة")
    diskCache.writeVerifiedBytes("api/page_$pageNumber.json", body)
  }

  internal suspend fun ensureBasmalahCached() = withContext(Dispatchers.IO) {
    if (diskCache.getVerifiedFile("api/verse_1_1.json") != null) return@withContext
    val resp = QuranApiClient.quranComApi.getVerseByKeyRaw("1:1")
    if (!resp.isSuccessful) error("فشل جلب البسملة الرسمية (${resp.code()})")
    val body = resp.body()?.bytes() ?: error("بيانات البسملة فارغة")
    val parsed = verseKeyAdapter.fromJson(body.decodeToString())
      ?: error("بيانات البسملة غير صالحة")
    cachedBasmalahWords = parsed.verse.words
    diskCache.writeVerifiedBytes("api/verse_1_1.json", body)
  }

  internal suspend fun ensureTajweedPageFallbackCached(pageNumber: Int) = withContext(Dispatchers.IO) {
    if (diskCache.getVerifiedFile("api/tajweed_page_$pageNumber.json") != null) return@withContext
    val resp = QuranApiClient.alQuranCloudApi.getTajweedPageRaw(pageNumber)
    if (!resp.isSuccessful) error("فشل تحميل بيانات التجويد للصفحة $pageNumber (${resp.code()})")
    val body = resp.body()?.bytes() ?: error("بيانات التجويد للصفحة $pageNumber فارغة")
    val parsed = alQuranPageAdapter.fromJson(body.decodeToString())
      ?: error("بيانات التجويد للصفحة $pageNumber غير صالحة")
    if (parsed.data?.ayahs.isNullOrEmpty()) error("بيانات التجويد للصفحة $pageNumber غير مكتملة")
    diskCache.writeVerifiedBytes("api/tajweed_page_$pageNumber.json", body)
  }

  private suspend fun fetchTajweedPageTexts(pageNumber: Int): Map<String, String> {
    return runCatching {
      val bytes = diskCache.readVerifiedBytes("api/tajweed_page_$pageNumber.json") ?: run {
        val resp = QuranApiClient.alQuranCloudApi.getTajweedPageRaw(pageNumber)
        if (!resp.isSuccessful) return@runCatching emptyMap()
        val body = resp.body()?.bytes() ?: return@runCatching emptyMap()
        diskCache.writeVerifiedBytes("api/tajweed_page_$pageNumber.json", body)
        body
      }
      val parsed = alQuranPageAdapter.fromJson(bytes.decodeToString()) ?: return@runCatching emptyMap()
      val ayahs = parsed.data?.ayahs ?: return@runCatching emptyMap()
      buildMap {
        for (a in ayahs) {
          val sNum = a.surah?.number ?: continue
          put("$sNum:${a.numberInSurah}", a.text)
        }
      }
    }.getOrDefault(emptyMap())
  }

  suspend fun loadTajweedLegend(): List<TajweedRuleInfo> {
    cachedTajweedLegend?.let { return it }
    return withContext(Dispatchers.IO) {
      cachedTajweedLegend?.let { return@withContext it }
      val text = context.assets.open("quran/tajweed_legend.json").bufferedReader().use { it.readText() }
      val root = JSONObject(text)
      val arr = root.getJSONArray("rules")
      val list = (0 until arr.length()).map { i ->
        val o = arr.getJSONObject(i)
        TajweedRuleInfo(
          id = o.getString("id"),
          nameAr = o.getString("nameAr"),
          descriptionAr = o.getString("descriptionAr"),
          colorHex = o.getString("colorHex"),
        )
      }
      cachedTajweedLegend = list
      list
    }
  }

  suspend fun loadCredits(): List<CreditSourceInfo> {
    cachedCredits?.let { return it }
    return withContext(Dispatchers.IO) {
      cachedCredits?.let { return@withContext it }
      val text = context.assets.open("quran/credits.json").bufferedReader().use { it.readText() }
      val root = JSONObject(text)
      val arr = root.getJSONArray("sources")
      val list = (0 until arr.length()).map { i ->
        val o = arr.getJSONObject(i)
        CreditSourceInfo(
          id = o.getString("id"),
          title = o.getString("title"),
          organization = o.getString("organization"),
          url = o.getString("url"),
          license = o.getString("license"),
          usage = o.getString("usage"),
        )
      }
      cachedCredits = list
      list
    }
  }

  suspend fun verifyBundledAssets(): List<AssetHashStatus> {
    cachedAssetHashes?.let { return it }
    return diskCache.verifyBundledAssetsManifest().also { cachedAssetHashes = it }
  }

  suspend fun getVersePageNumber(verseKey: String): Int? = withContext(Dispatchers.IO) {
    val safeKey = verseKey.replace(":", "_")
    val bytes = diskCache.readVerifiedBytes("api/verse_meta_$safeKey.json") ?: run {
      val resp = runCatching { QuranApiClient.quranComApi.getVerseByKeyRaw(verseKey) }.getOrNull()
      val body = if (resp?.isSuccessful == true) resp.body()?.bytes() else null
      if (body != null) diskCache.writeVerifiedBytes("api/verse_meta_$safeKey.json", body)
      body
    } ?: return@withContext null
    val parsed = runCatching { verseKeyAdapter.fromJson(bytes.decodeToString()) }.getOrNull()
    parsed?.verse?.page_number?.takeIf { it in 1..604 }
  }

  suspend fun getExactVerseText(verseKey: String, hintPageNumber: Int? = null): String? = withContext(Dispatchers.IO) {
    loadExactVerseDto(verseKey = verseKey, hintPageNumber = hintPageNumber)?.let(::extractExactUthmaniText)
  }

  suspend fun getLocalCachedExactVerseText(verseKey: String, hintPageNumber: Int? = null): String? =
    withContext(Dispatchers.IO) {
      loadExactVerseDtoFromDiskOnly(verseKey = verseKey, hintPageNumber = hintPageNumber)
        ?.let(::extractExactUthmaniText)
        ?.takeIf { it.isNotBlank() }
    }

  suspend fun getExactVersesForShare(
    orderedVerseKeys: List<String>,
    pageHints: Map<String, Int> = emptyMap(),
  ): Result<Pair<String, String>> = runCatching {
    withContext(Dispatchers.IO) {
      val cleanKeys = orderedVerseKeys.distinct()
      require(cleanKeys.isNotEmpty()) { "لا توجد آيات محددة" }
      val surahsById = getSurahs().getOrDefault(emptyList()).associateBy { it.id }

      val ayahTextParts = ArrayList<String>(cleanKeys.size)
      for (vk in cleanKeys) {
        val parts = vk.split(":")
        val ayahNum = parts.getOrNull(1)?.toIntOrNull() ?: continue
        val dto = loadExactVerseDto(vk, hintPageNumber = pageHints[vk])
          ?: error("تعذر تحميل نص الآية $vk")
        val exactText = extractExactUthmaniText(dto)
        if (exactText.isBlank()) error("النص غير متاح للآية $vk")
        ayahTextParts.add("$exactText ﴿${toArabicIndicDigitsRepo(ayahNum)}﴾")
      }

      val reference = formatAyahSelectionReference(cleanKeys, surahsById)
      val bodyText = "${ayahTextParts.joinToString(" ")}\n\n[$reference]"
      bodyText to reference
    }
  }

  private suspend fun loadExactVerseDtoFromDiskOnly(verseKey: String, hintPageNumber: Int? = null): VerseDto? {
    val parts = verseKey.split(":")
    val surahId = parts.getOrNull(0)?.toIntOrNull()
    val safeKey = verseKey.replace(":", "_")

    // 1. Check hinted page cache first (zero network)
    if (hintPageNumber != null && hintPageNumber in 1..604) {
      diskCache.readVerifiedBytes("api/page_$hintPageNumber.json")?.let { bytes ->
        val found = runCatching { pageAdapter.fromJson(bytes.decodeToString()) }.getOrNull()
          ?.verses?.firstOrNull { it.verse_key == verseKey }
        if (found != null) return found
      }
    }

    // 2. Check cached verse meta
    diskCache.readVerifiedBytes("api/verse_meta_$safeKey.json")?.let { bytes ->
      val parsed = runCatching { verseKeyAdapter.fromJson(bytes.decodeToString()) }.getOrNull()?.verse
      if (parsed != null && !extractExactUthmaniText(parsed).isBlank()) return parsed
    }

    // 3. Scan cached page JSONs for that surah's page span (disk only, avoid network getSurahs)
    if (surahId != null) {
      val pageSpan: IntRange? = cachedSurahs?.firstOrNull { it.id == surahId }?.let { it.startPage..it.endPage }
        ?: diskCache.readVerifiedBytes("api/chapters_ar.json")?.let { bytes ->
          runCatching { chaptersAdapter.fromJson(bytes.decodeToString()) }.getOrNull()
            ?.chapters?.firstOrNull { it.id == surahId }
            ?.let { dto ->
              val start = dto.pages.firstOrNull() ?: 1
              val end = dto.pages.lastOrNull() ?: start
              start..end
            }
        }
      if (pageSpan != null) {
        for (p in pageSpan) {
          val pageBytes = diskCache.readVerifiedBytes("api/page_$p.json") ?: continue
          val found = runCatching { pageAdapter.fromJson(pageBytes.decodeToString()) }.getOrNull()
            ?.verses?.firstOrNull { it.verse_key == verseKey }
          if (found != null) return found
        }
      }
    }
    return null
  }

  private suspend fun loadExactVerseDto(verseKey: String, hintPageNumber: Int? = null): VerseDto? {
    loadExactVerseDtoFromDiskOnly(verseKey = verseKey, hintPageNumber = hintPageNumber)?.let { return it }

    val safeKey = verseKey.replace(":", "_")
    // 4. Fetch individual verse from official Quran.com API and cache it
    val resp = runCatching { QuranApiClient.quranComApi.getVerseByKeyRaw(verseKey) }.getOrNull()
    if (resp?.isSuccessful == true) {
      val body = resp.body()?.bytes()
      if (body != null) {
        diskCache.writeVerifiedBytes("api/verse_meta_$safeKey.json", body)
        return runCatching { verseKeyAdapter.fromJson(body.decodeToString()) }.getOrNull()?.verse
      }
    }
    return null
  }

  private fun extractExactUthmaniText(verse: VerseDto): String {
    val direct = verse.text_uthmani?.trim().orEmpty()
    if (direct.isNotBlank()) return direct
    return verse.words
      .filter { !it.char_type_name.equals("end", ignoreCase = true) }
      .mapNotNull { it.text_uthmani?.trim()?.takeIf { t -> t.isNotBlank() } }
      .joinToString(" ")
  }

  fun formatAyahSelectionReference(
    orderedVerseKeys: List<String>,
    surahsById: Map<Int, SurahMeta>,
  ): String {
    val parsed = orderedVerseKeys.mapNotNull { vk ->
      val p = vk.split(":")
      val s = p.getOrNull(0)?.toIntOrNull() ?: return@mapNotNull null
      val a = p.getOrNull(1)?.toIntOrNull() ?: return@mapNotNull null
      s to a
    }.sortedWith(compareBy({ it.first }, { it.second }))

    if (parsed.isEmpty()) return ""
    val bySurah = LinkedHashMap<Int, MutableList<Int>>()
    for ((s, a) in parsed) {
      val list = bySurah.getOrPut(s) { mutableListOf() }
      if (list.lastOrNull() != a) list.add(a)
    }
    return bySurah.entries.joinToString("، ") { (surahId, ayahs) ->
      val surahName = surahsById[surahId]?.nameArabic?.takeIf { it.isNotBlank() } ?: "$surahId"
      val ranges = ArrayList<String>()
      var start = ayahs.first()
      var prev = start
      for (idx in 1 until ayahs.size) {
        val cur = ayahs[idx]
        if (cur == prev + 1) {
          prev = cur
        } else {
          ranges.add(if (start == prev) "$start" else "$start-$prev")
          start = cur
          prev = cur
        }
      }
      ranges.add(if (start == prev) "$start" else "$start-$prev")
      "سورة $surahName ${ranges.joinToString("، ")}"
    }
  }

  private fun toArabicIndicDigitsRepo(number: Int): String {
    val digits = charArrayOf('٠', '١', '٢', '٣', '٤', '٥', '٦', '٧', '٨', '٩')
    val raw = number.toString()
    return buildString(raw.length) {
      for (ch in raw) {
        append(if (ch in '0'..'9') digits[ch - '0'] else ch)
      }
    }
  }

  private val wordSearchEngine = QuranWordSearchEngine(
    diskCache = diskCache,
    ensurePageCached = ::ensurePageJsonCached,
  )

  suspend fun warmUpWordSearchIndex(): Result<Unit> = runCatching {
    wordSearchEngine.ensureIndexReady()
  }

  suspend fun searchQuranWords(
    query: String,
    isSubstring: Boolean,
  ): Result<QuranWordSearchResult> = runCatching {
    val surahs = getSurahs().getOrDefault(emptyList()).associateBy { it.id }
    wordSearchEngine.search(
      query = query,
      isSubstring = isSubstring,
      surahsById = surahs,
    )
  }
}
