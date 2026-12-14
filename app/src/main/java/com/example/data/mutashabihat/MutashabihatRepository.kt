package com.example.data.mutashabihat

import android.content.Context
import com.example.data.integrity.VerifiedDiskCache
import com.example.data.quran.ChaptersResponse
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
 * 100% offline word-based Mutashabihat repository.
 * - Quran ayah texts and surah metadata come exclusively from the app's own local verified cache
 *   (`VerifiedDiskCache`), with zero network calls at runtime.
 * - Does not read `phrases.json` or `phrase_verses.json`.
 * - Word & bigram inverted index is built lazily on first use on a background thread and cached
 *   in memory for instant repeated lookups.
 */
class MutashabihatRepository(
  @Suppress("unused") private val context: Context,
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
        val surahs = readCachedSurahs().ifEmpty { fallbackSurahs }
        val allVerses = readAllCachedVerses()

        val index = withContext(Dispatchers.Default) {
          MutashabihatIndex.fromVerses(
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
    private const val TOTAL_MUSHAF_PAGES = 604
    private const val TOTAL_QURAN_AYAHS_ESTIMATE = 6236
  }
}
