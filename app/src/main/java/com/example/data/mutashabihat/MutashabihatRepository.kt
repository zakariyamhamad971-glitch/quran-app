package com.example.data.mutashabihat

import android.content.Context
import com.example.data.integrity.VerifiedDiskCache
import com.example.data.quran.ChaptersResponse
import com.example.data.quran.CreditSourceInfo
import com.example.data.quran.QuranApiClient
import com.example.data.quran.SurahMeta
import com.example.data.quran.VerseDto
import com.example.data.quran.VersesByPageResponse
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

/**
 * 100% offline Mutashabihat repository.
 * - Bundled QUL Mutashabihat data lives in `assets/mutashabihat/`.
 * - Quran ayah texts and surah metadata come exclusively from the app's own local verified cache
 *   (`VerifiedDiskCache`), with zero network calls at runtime.
 * - Index is built lazily on first use on a background thread and kept in memory afterwards.
 */
class MutashabihatRepository(
  private val context: Context,
  private val diskCache: VerifiedDiskCache,
) {
  private val pageAdapter = QuranApiClient.moshi.adapter(VersesByPageResponse::class.java)
  private val chaptersAdapter = QuranApiClient.moshi.adapter(ChaptersResponse::class.java)
  private val buildMutex = Mutex()

  @Volatile
  private var cachedIndex: MutashabihatIndex? = null

  fun getCachedIndexOrNull(): MutashabihatIndex? = cachedIndex

  suspend fun ensureIndexReady(
    fallbackSurahs: List<SurahMeta> = emptyList(),
  ): Result<MutashabihatIndex> = runCatching {
    cachedIndex?.let { return@runCatching it }

    buildMutex.withLock {
      cachedIndex?.let { return@withLock it }

      withContext(Dispatchers.IO) {
        val phrasesJson = context.assets
          .open(ASSET_PHRASES_PATH)
          .bufferedReader(Charsets.UTF_8)
          .use { it.readText() }
        val phraseVersesJson = context.assets
          .open(ASSET_PHRASE_VERSES_PATH)
          .bufferedReader(Charsets.UTF_8)
          .use { it.readText() }

        val surahs = readCachedSurahs().ifEmpty { fallbackSurahs }
        val allVerses = readAllCachedVerses()

        val index = withContext(Dispatchers.Default) {
          MutashabihatIndex.fromRawJson(
            phrasesJson = phrasesJson,
            phraseVersesJson = phraseVersesJson,
            verses = allVerses,
            surahs = surahs,
          )
        }
        cachedIndex = index
        index
      }
    }
  }

  private suspend fun readCachedSurahs(): List<SurahMeta> {
    val bytes = diskCache.readVerifiedBytes("api/chapters_ar.json") ?: return emptyList()
    val parsed = runCatching { chaptersAdapter.fromJson(bytes.decodeToString()) }.getOrNull()
      ?: return emptyList()
    return parsed.chapters.map { dto ->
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
  }

  private suspend fun readAllCachedVerses(): List<VerseDto> = coroutineScope {
    val pageVerses = arrayOfNulls<List<VerseDto>>(TOTAL_MUSHAF_PAGES)
    val ioSemaphore = Semaphore(8)
    (1..TOTAL_MUSHAF_PAGES).map { pageNum ->
      async(Dispatchers.IO) {
        ioSemaphore.withPermit {
          val bytes = diskCache.readVerifiedBytes("api/page_$pageNum.json") ?: return@withPermit
          val parsed = runCatching { pageAdapter.fromJson(bytes.decodeToString()) }.getOrNull()
          if (parsed != null && parsed.verses.isNotEmpty()) {
            pageVerses[pageNum - 1] = parsed.verses
          }
        }
      }
    }.awaitAll()

    val result = ArrayList<VerseDto>(TOTAL_QURAN_AYAHS_ESTIMATE)
    for (list in pageVerses) {
      if (list != null) {
        result.addAll(list)
      }
    }
    result
  }

  companion object {
    const val ASSET_PHRASES_PATH = "mutashabihat/phrases.json"
    const val ASSET_PHRASE_VERSES_PATH = "mutashabihat/phrase_verses.json"
    private const val TOTAL_MUSHAF_PAGES = 604
    private const val TOTAL_QURAN_AYAHS_ESTIMATE = 6236

    fun creditSourceInfo(): CreditSourceInfo = CreditSourceInfo(
      id = "qul_mutashabihat",
      title = "المتشابهات: Quranic Universal Library (QUL) – Tarteel",
      organization = "Quranic Universal Library (QUL) – Tarteel",
      url = "https://qul.tarteel.ai/resources/mutashabihat/mutashabihat-ul-quran",
      license = "غير مؤكد بعد (لم يُعرض ترخيص مؤكد على صفحة المصدر)",
      usage = "عرض الآيات المتشابهة في مصحف المدينة ومصحف التجويد الملون دون اتصال بالإنترنت",
    )
  }
}
