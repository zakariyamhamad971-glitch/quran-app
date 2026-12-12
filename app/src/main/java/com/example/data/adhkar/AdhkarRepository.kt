package com.example.data.adhkar

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.CacheControl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID
import java.util.concurrent.TimeUnit

object AdhkarJsonParser {
  /**
   * Parses and validates `adhkar.json` (including v3 fields) cleanly without crashing on
   * missing optional fields and without modifying, trimming, or altering any religious text.
   */
  fun parseAndValidateCatalog(rawJson: String): Result<AdhkarCatalog> = runCatching {
    val root = JSONObject(rawJson)
    val version = root.optInt("version", 0)
    require(version >= 1) { "إصدار بيانات الأذكار غير صالح" }

    val source = root.optNonEmpty("source").orEmpty()
    val sourceUrl = root.optNonEmpty("sourceUrl").orEmpty()
    val license = root.optNonEmpty("license").orEmpty()
    val extraSources = parseExtraSources(root.optJSONArray("extraSources"))

    val groupsArr = root.optJSONArray("groups") ?: throw IllegalArgumentException("قائمة مجموعات الأذكار مفقودة")
    require(groupsArr.length() > 0) { "قائمة مجموعات الأذكار فارغة" }
    val groups = ArrayList<AdhkarGroup>(groupsArr.length())
    for (i in 0 until groupsArr.length()) {
      val gObj = groupsArr.optJSONObject(i)
        ?: throw IllegalArgumentException("عنصر مجموعة غير صالح عند الموضع $i")
      val gId = gObj.optString("id", "").trim()
      val gTitle = gObj.optNonEmpty("titleAr").orEmpty()
      require(gId.isNotEmpty() && gTitle.isNotBlank()) { "بيانات المجموعة غير مكتملة عند $i" }
      val gOrder = gObj.optInt("order", i + 1)
      val gIcon = gObj.optNonEmpty("icon")
      groups += AdhkarGroup(
        id = gId,
        titleAr = gTitle,
        order = gOrder,
        icon = gIcon,
      )
    }

    val categoriesArr = root.optJSONArray("categories")
      ?: throw IllegalArgumentException("قائمة أبواب الأذكار مفقودة")
    require(categoriesArr.length() > 0) { "قائمة أبواب الأذكار فارغة" }
    val categories = ArrayList<AdhkarCategory>(categoriesArr.length())
    for (i in 0 until categoriesArr.length()) {
      val cObj = categoriesArr.optJSONObject(i)
        ?: throw IllegalArgumentException("عنصر باب غير صالح عند الموضع $i")
      val cId = cObj.optString("id", "").trim()
      val groupId = cObj.optString("groupId", "").trim()
      val cTitle = cObj.optNonEmpty("titleAr").orEmpty()
      require(cId.isNotEmpty() && groupId.isNotEmpty() && cTitle.isNotBlank()) {
        "بيانات الباب غير مكتملة عند $i"
      }
      val cOrder = cObj.optInt("order", i + 1)
      val cKind = cObj.optNonEmpty("kind") ?: "adhkar"
      val notesAr = readStringArray(cObj.optJSONArray("notesAr"))
      val dataset = cObj.optNonEmpty("dataset")
      val hidden = cObj.optBoolean("hidden", false)
      val replacedBy = readStringArray(cObj.optJSONArray("replacedBy"))

      val itemsArr = cObj.optJSONArray("items") ?: JSONArray()
      val items = ArrayList<AdhkarItem>(itemsArr.length())
      for (j in 0 until itemsArr.length()) {
        val iObj = itemsArr.optJSONObject(j) ?: continue
        val itemId = iObj.optString("id", "").trim()
        val textAr = iObj.optNonEmpty("textAr").orEmpty()
        if (itemId.isEmpty() || textAr.isEmpty()) continue

        val rawItemKind = iObj.optNonEmpty("kind").orEmpty()
        val effectiveKind = when {
          rawItemKind.isNotBlank() -> rawItemKind
          cKind.equals("info", ignoreCase = true) -> "info"
          else -> "adhkar"
        }
        val isInfo = effectiveKind.equals("info", ignoreCase = true)
        val countVal = if (isInfo) 0 else iObj.optInt("count", 1).coerceAtLeast(1)
        val countAuto = iObj.optBoolean("countAuto", true)

        items += AdhkarItem(
          id = itemId,
          textAr = textAr,
          count = countVal,
          countAuto = countAuto,
          countDescAr = iObj.optNonEmpty("countDescAr"),
          countDescEn = iObj.optNonEmpty("countDescEn"),
          countHintAr = iObj.optNonEmpty("countHintAr"),
          countConditionAr = iObj.optNonEmpty("countConditionAr"),
          virtueAr = iObj.optNonEmpty("virtueAr"),
          virtueEn = iObj.optNonEmpty("virtueEn"),
          sourceRefAr = iObj.optNonEmpty("sourceRefAr"),
          sourceRefEn = iObj.optNonEmpty("sourceRefEn"),
          kind = effectiveKind,
          footnotesAr = readStringArray(iObj.optJSONArray("footnotesAr")),
          textEn = iObj.optNonEmpty("textEn"),
          translit = iObj.optNonEmpty("translit"),
          isUserAdded = false,
        )
      }

      categories += AdhkarCategory(
        id = cId,
        groupId = groupId,
        order = cOrder,
        titleAr = cTitle,
        kind = cKind,
        notesAr = notesAr,
        dataset = dataset,
        hidden = hidden,
        replacedBy = replacedBy,
        items = items,
        isUserAdded = false,
      )
    }

    AdhkarCatalog(
      version = version,
      source = source,
      sourceUrl = sourceUrl,
      license = license,
      extraSources = extraSources,
      groups = groups.sortedBy { it.order },
      categories = categories.sortedBy { it.order },
    )
  }

  private fun parseExtraSources(arr: JSONArray?): List<AdhkarExtraSource> {
    if (arr == null || arr.length() == 0) return emptyList()
    val out = ArrayList<AdhkarExtraSource>(arr.length())
    for (i in 0 until arr.length()) {
      val obj = arr.optJSONObject(i) ?: continue
      val id = obj.optNonEmpty("id") ?: "extra_$i"
      val titleAr = obj.optNonEmpty("titleAr") ?: continue
      out += AdhkarExtraSource(
        id = id,
        titleAr = titleAr,
        url = obj.optNonEmpty("url").orEmpty(),
        license = obj.optNonEmpty("license").orEmpty(),
        appliesTo = readStringArray(obj.optJSONArray("appliesTo")),
      )
    }
    return out
  }

  private fun JSONObject.optNonEmpty(key: String): String? {
    if (!has(key) || isNull(key)) return null
    val v = optString(key, "")
    return v.takeIf { it.isNotEmpty() }
  }

  private fun readStringArray(arr: JSONArray?): List<String> {
    if (arr == null || arr.length() == 0) return emptyList()
    val list = ArrayList<String>(arr.length())
    for (i in 0 until arr.length()) {
      if (arr.isNull(i)) continue
      val s = arr.optString(i, "")
      if (s.isNotEmpty()) list += s
    }
    return list
  }

  fun parseUserCategories(rawJson: String): List<AdhkarCategory> {
    val root = JSONObject(rawJson)
    val arr = root.optJSONArray("categories") ?: return emptyList()
    val out = ArrayList<AdhkarCategory>(arr.length())
    for (i in 0 until arr.length()) {
      val cObj = arr.optJSONObject(i) ?: continue
      val id = cObj.optString("id", "").trim()
      val titleAr = cObj.optString("titleAr", "").trim()
      if (id.isEmpty() || titleAr.isEmpty()) continue
      val itemsArr = cObj.optJSONArray("items") ?: JSONArray()
      val items = ArrayList<AdhkarItem>(itemsArr.length())
      for (j in 0 until itemsArr.length()) {
        val iObj = itemsArr.optJSONObject(j) ?: continue
        val itemId = iObj.optString("id", "").trim()
        val textAr = iObj.optString("textAr", "")
        if (itemId.isEmpty() || textAr.isBlank()) continue
        items += AdhkarItem(
          id = itemId,
          textAr = textAr,
          count = iObj.optInt("count", 1).coerceAtLeast(1),
          countAuto = true,
          kind = "adhkar",
          footnotesAr = readStringArray(iObj.optJSONArray("footnotesAr")),
          isUserAdded = true,
        )
      }
      out += AdhkarCategory(
        id = id,
        groupId = USER_GROUP_ID,
        order = cObj.optInt("order", i + 1),
        titleAr = titleAr,
        kind = "adhkar",
        notesAr = emptyList(),
        items = items,
        isUserAdded = true,
      )
    }
    return out
  }

  fun serializeUserCategories(categories: List<AdhkarCategory>): String {
    val root = JSONObject()
    val arr = JSONArray()
    categories.forEachIndexed { idx, cat ->
      val cObj = JSONObject().apply {
        put("id", cat.id)
        put("order", idx + 1)
        put("titleAr", cat.titleAr)
        put(
          "items",
          JSONArray().apply {
            cat.items.forEach { item ->
              put(
                JSONObject().apply {
                  put("id", item.id)
                  put("textAr", item.textAr)
                  put("count", item.count.coerceAtLeast(1))
                  if (item.footnotesAr.isNotEmpty()) {
                    put("footnotesAr", JSONArray(item.footnotesAr))
                  }
                },
              )
            }
          },
        )
      }
      arr.put(cObj)
    }
    root.put("categories", arr)
    return root.toString()
  }

  const val USER_GROUP_ID = "user_adhkar_group"
}

class AdhkarRepository(
  context: Context,
  private val httpClient: OkHttpClient = defaultHttpClient(),
  private val remoteUrl: String = ADHKAR_JSON_URL,
) {
  companion object {
    const val ADHKAR_JSON_URL =
      "https://raw.githubusercontent.com/zakariyamhamad971-glitch/quran-mushafs/main/adhkar.json"

    private fun defaultHttpClient(): OkHttpClient = OkHttpClient.Builder()
      .connectTimeout(20, TimeUnit.SECONDS)
      .readTimeout(35, TimeUnit.SECONDS)
      .writeTimeout(20, TimeUnit.SECONDS)
      .cache(null)
      .build()
  }

  private val cacheDir = File(context.applicationContext.filesDir, "adhkar_cache")
  private val catalogCacheFile = File(cacheDir, "adhkar.json")
  private val userAdhkarFile = File(cacheDir, "user_adhkar.json")

  private val catalogMutex = Mutex()
  private val userMutex = Mutex()

  suspend fun readCachedCatalog(): AdhkarCatalog? = withContext(Dispatchers.IO) {
    catalogMutex.withLock {
      readCachedCatalogLocked()
    }
  }

  private fun readCachedCatalogLocked(): AdhkarCatalog? {
    if (!catalogCacheFile.exists() || catalogCacheFile.length() == 0L) return null
    val raw = runCatching { catalogCacheFile.readText(Charsets.UTF_8) }.getOrNull() ?: return null
    return AdhkarJsonParser.parseAndValidateCatalog(raw).getOrNull()
  }

  /**
   * Downloads `adhkar.json` bypassing HTTP cache and compares top-level `version` with cache.
   * Replaces cache only if `remoteCatalog.version != cached.version` (or cache is missing).
   * If offline/unreachable and valid cache exists, silently falls back to cache.
   */
  suspend fun fetchOrRefreshCatalog(forceUpdate: Boolean = false): Result<AdhkarCatalog> =
    withContext(Dispatchers.IO) {
      val cached = catalogMutex.withLock { readCachedCatalogLocked() }

      val fetchedResult = runCatching {
        val req = Request.Builder()
          .url(remoteUrl)
          .cacheControl(CacheControl.FORCE_NETWORK)
          .header("Cache-Control", "no-cache, no-store, max-age=0")
          .header("Pragma", "no-cache")
          .build()
        httpClient.newCall(req).execute().use { resp ->
          if (!resp.isSuccessful) {
            error("تعذر تحميل الأذكار من الخادم (${resp.code})")
          }
          val bodyText = resp.body?.string() ?: error("ملف الأذكار المستلم فارغ")
          val parsed = AdhkarJsonParser.parseAndValidateCatalog(bodyText).getOrElse {
            error("بيانات الأذكار المستلمة غير صالحة")
          }
          bodyText to parsed
        }
      }

      if (fetchedResult.isSuccess) {
        val (rawJson, remoteCatalog) = fetchedResult.getOrThrow()
        if (cached == null || forceUpdate || remoteCatalog.version != cached.version) {
          catalogMutex.withLock {
            writeAtomically(catalogCacheFile, rawJson)
          }
          return@withContext Result.success(remoteCatalog)
        }
        return@withContext Result.success(cached)
      }

      if (cached != null) {
        return@withContext Result.success(cached)
      }

      Result.failure(
        IllegalStateException("اتصل بالإنترنت مرة واحدة لتحميل الأذكار."),
      )
    }

  suspend fun loadUserCategories(): List<AdhkarCategory> = withContext(Dispatchers.IO) {
    userMutex.withLock {
      loadUserCategoriesLocked()
    }
  }

  private fun loadUserCategoriesLocked(): List<AdhkarCategory> {
    if (!userAdhkarFile.exists() || userAdhkarFile.length() == 0L) return emptyList()
    return runCatching {
      AdhkarJsonParser.parseUserCategories(userAdhkarFile.readText(Charsets.UTF_8))
    }.getOrDefault(emptyList())
  }

  suspend fun createUserCategory(titleAr: String): List<AdhkarCategory> = withContext(Dispatchers.IO) {
    val cleanTitle = titleAr.trim()
    if (cleanTitle.isEmpty()) return@withContext loadUserCategories()
    userMutex.withLock {
      val current = loadUserCategoriesLocked().toMutableList()
      current += AdhkarCategory(
        id = "user_cat_${UUID.randomUUID().toString().take(8)}",
        groupId = AdhkarJsonParser.USER_GROUP_ID,
        order = current.size + 1,
        titleAr = cleanTitle,
        kind = "adhkar",
        notesAr = emptyList(),
        items = emptyList(),
        isUserAdded = true,
      )
      writeAtomically(userAdhkarFile, AdhkarJsonParser.serializeUserCategories(current))
      current
    }
  }

  suspend fun renameUserCategory(categoryId: String, newTitleAr: String): List<AdhkarCategory> =
    withContext(Dispatchers.IO) {
      val cleanTitle = newTitleAr.trim()
      if (cleanTitle.isEmpty()) return@withContext loadUserCategories()
      userMutex.withLock {
        val current = loadUserCategoriesLocked().map { cat ->
          if (cat.id == categoryId) cat.copy(titleAr = cleanTitle) else cat
        }
        writeAtomically(userAdhkarFile, AdhkarJsonParser.serializeUserCategories(current))
        current
      }
    }

  suspend fun deleteUserCategory(categoryId: String): List<AdhkarCategory> = withContext(Dispatchers.IO) {
    userMutex.withLock {
      val current = loadUserCategoriesLocked().filterNot { it.id == categoryId }
      writeAtomically(userAdhkarFile, AdhkarJsonParser.serializeUserCategories(current))
      current
    }
  }

  suspend fun upsertUserItem(
    categoryId: String,
    existingItemId: String?,
    textAr: String,
    targetCount: Int,
    noteAr: String?,
  ): List<AdhkarCategory> = withContext(Dispatchers.IO) {
    val cleanText = textAr.trim()
    if (cleanText.isEmpty()) return@withContext loadUserCategories()
    val safeCount = targetCount.coerceIn(1, 9999)
    val footnotes = noteAr?.trim()?.takeIf { it.isNotEmpty() }?.let { listOf(it) } ?: emptyList()

    userMutex.withLock {
      val current = loadUserCategoriesLocked().map { cat ->
        if (cat.id != categoryId) {
          cat
        } else {
          val updatedItems = if (existingItemId == null) {
            cat.items + AdhkarItem(
              id = "user_item_${UUID.randomUUID().toString().take(8)}",
              textAr = cleanText,
              count = safeCount,
              countAuto = true,
              kind = "adhkar",
              footnotesAr = footnotes,
              isUserAdded = true,
            )
          } else {
            cat.items.map { item ->
              if (item.id == existingItemId) {
                item.copy(
                  textAr = cleanText,
                  count = safeCount,
                  footnotesAr = footnotes,
                )
              } else {
                item
              }
            }
          }
          cat.copy(items = updatedItems)
        }
      }
      writeAtomically(userAdhkarFile, AdhkarJsonParser.serializeUserCategories(current))
      current
    }
  }

  suspend fun deleteUserItem(categoryId: String, itemId: String): List<AdhkarCategory> =
    withContext(Dispatchers.IO) {
      userMutex.withLock {
        val current = loadUserCategoriesLocked().map { cat ->
          if (cat.id != categoryId) {
            cat
          } else {
            cat.copy(items = cat.items.filterNot { it.id == itemId })
          }
        }
        writeAtomically(userAdhkarFile, AdhkarJsonParser.serializeUserCategories(current))
        current
      }
    }

  private fun writeAtomically(target: File, content: String) {
    target.parentFile?.mkdirs()
    val tmp = File(target.parentFile, "${target.name}.tmp")
    tmp.writeText(content, Charsets.UTF_8)
    if (target.exists()) target.delete()
    if (!tmp.renameTo(target)) {
      tmp.copyTo(target, overwrite = true)
      tmp.delete()
    }
  }
}
