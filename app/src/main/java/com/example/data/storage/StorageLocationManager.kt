package com.example.data.storage

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.os.StatFs
import android.provider.DocumentsContract
import android.system.Os
import androidx.compose.runtime.Immutable
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.Locale
import kotlin.coroutines.coroutineContext

enum class StorageCategory(
  val key: String,
  val titleAr: String,
  val subDirName: String,
) {
  PDF_MUSHAFS("pdf_mushafs", "المصاحف", "pdf_mushafs"),
  RECITERS("reciters", "القراء (الصوتيات)", "audio_cache"),
  TAFSIR("tafsir", "الترجمات والتفاسير", "tafsir_editions"),
  ;

  companion object {
    fun fromKey(key: String?): StorageCategory? = entries.firstOrNull { it.key == key }
  }
}

enum class StorageTargetKind(val key: String) {
  INTERNAL("internal"),
  SD_APP("sd_app"),
  SAF_TREE("saf_tree"),
  ;

  companion object {
    fun fromKey(key: String?): StorageTargetKind =
      entries.firstOrNull { it.key == key } ?: INTERNAL
  }
}

@Immutable
data class StorageTarget(
  val kind: StorageTargetKind = StorageTargetKind.INTERNAL,
  val pathOrUri: String = "",
  val displayLabel: String = "الذاكرة الداخلية",
) {
  val storageId: String
    get() = when (kind) {
      StorageTargetKind.INTERNAL -> "internal"
      StorageTargetKind.SD_APP -> "sd_app:$pathOrUri"
      StorageTargetKind.SAF_TREE -> "saf:$pathOrUri"
    }

  fun toJson(): JSONObject = JSONObject().apply {
    put("kind", kind.key)
    put("pathOrUri", pathOrUri)
    put("displayLabel", displayLabel)
  }

  companion object {
    val INTERNAL_DEFAULT = StorageTarget(
      kind = StorageTargetKind.INTERNAL,
      pathOrUri = "",
      displayLabel = "الذاكرة الداخلية",
    )

    fun fromJson(obj: JSONObject?): StorageTarget {
      if (obj == null) return INTERNAL_DEFAULT
      val kind = StorageTargetKind.fromKey(obj.optString("kind"))
      val pathOrUri = obj.optString("pathOrUri", "")
      val label = obj.optString("displayLabel", "الذاكرة الداخلية")
      if (kind != StorageTargetKind.INTERNAL && pathOrUri.isBlank()) {
        return INTERNAL_DEFAULT
      }
      return StorageTarget(
        kind = kind,
        pathOrUri = pathOrUri,
        displayLabel = label.ifBlank {
          when (kind) {
            StorageTargetKind.INTERNAL -> "الذاكرة الداخلية"
            StorageTargetKind.SD_APP -> "مجلد التطبيق على بطاقة SD"
            StorageTargetKind.SAF_TREE -> "مجلد خارجي (Qabasat)"
          }
        },
      )
    }
  }
}

@Immutable
data class SdVolumeInfo(
  val rootDirPath: String,
  val label: String,
  val freeBytes: Long,
  val totalBytes: Long,
  val isWritable: Boolean,
) {
  fun toTarget(): StorageTarget = StorageTarget(
    kind = StorageTargetKind.SD_APP,
    pathOrUri = rootDirPath,
    displayLabel = label,
  )
}

@Immutable
data class StorageHealthInfo(
  val target: StorageTarget = StorageTarget.INTERNAL_DEFAULT,
  val isAvailable: Boolean = true,
  val isChecking: Boolean = false,
  val freeBytes: Long = -1L,
  val statusMessage: String = "متصل",
)

@Immutable
data class StorageItemLocation(
  val itemKey: String,
  val category: StorageCategory,
  val target: StorageTarget,
  val relativePath: String,
  val safDocumentUri: String? = null,
  val sizeBytes: Long = -1L,
  val checksumSha256: String? = null,
  val lastVerifiedAtMs: Long = 0L,
  val stagingPath: String? = null,
  val transferStatus: TransferStatus = TransferStatus.COMPLETED,
) {
  fun toJson(): JSONObject = JSONObject().apply {
    put("itemKey", itemKey)
    put("category", category.key)
    put("target", target.toJson())
    put("relativePath", relativePath)
    if (!safDocumentUri.isNullOrBlank()) {
      put("safDocumentUri", safDocumentUri)
    }
    if (sizeBytes >= 0L) put("sizeBytes", sizeBytes)
    if (!checksumSha256.isNullOrBlank()) put("checksumSha256", checksumSha256)
    if (lastVerifiedAtMs > 0L) put("lastVerifiedAtMs", lastVerifiedAtMs)
    if (!stagingPath.isNullOrBlank()) put("stagingPath", stagingPath)
    if (transferStatus != TransferStatus.COMPLETED) put("transferStatus", transferStatus.key)
  }

  companion object {
    fun fromJson(obj: JSONObject?): StorageItemLocation? {
      if (obj == null) return null
      val itemKey = obj.optString("itemKey", "")
      val category = StorageCategory.fromKey(obj.optString("category")) ?: return null
      val relativePath = obj.optString("relativePath", "")
      if (itemKey.isBlank() || relativePath.isBlank()) return null
      return StorageItemLocation(
        itemKey = itemKey,
        category = category,
        target = StorageTarget.fromJson(obj.optJSONObject("target")),
        relativePath = relativePath,
        safDocumentUri = obj.optString("safDocumentUri").takeIf { it.isNotBlank() },
        sizeBytes = obj.optLong("sizeBytes", -1L),
        checksumSha256 = obj.optString("checksumSha256").takeIf { it.isNotBlank() },
        lastVerifiedAtMs = obj.optLong("lastVerifiedAtMs", 0L),
        stagingPath = obj.optString("stagingPath").takeIf { it.isNotBlank() },
        transferStatus = if (obj.has("transferStatus")) {
          TransferStatus.fromKey(obj.optString("transferStatus"))
        } else {
          TransferStatus.COMPLETED
        },
      )
    }
  }
}

sealed interface ResolvedStorageFile {
  data class LocalFile(
    val file: File,
    val target: StorageTarget,
  ) : ResolvedStorageFile

  data class SafUri(
    val uri: Uri,
    val target: StorageTarget,
    val displayName: String,
    val sizeBytes: Long,
  ) : ResolvedStorageFile
}

@Immutable
data class MigrationVerifiedItem(
  val itemKey: String,
  val category: StorageCategory,
  val relativePath: String,
  val displayName: String,
  val bytes: Long,
  val sourceFile: File? = null,
  val sourceSafUri: String? = null,
  val sourceTarget: StorageTarget,
  val destinationTarget: StorageTarget,
  val destinationSafUri: String? = null,
)

@Immutable
data class StorageMigrationUiState(
  val isRunning: Boolean = false,
  val currentItemLabel: String = "",
  val completedItems: Int = 0,
  val totalItems: Int = 0,
  val copiedBytes: Long = 0L,
  val totalBytes: Long = 0L,
  val errorMessage: String? = null,
  val pendingDeleteItems: List<MigrationVerifiedItem> = emptyList(),
  val completionMessage: String? = null,
) {
  val percent: Int
    get() = when {
      totalBytes > 0L -> ((copiedBytes * 100L) / totalBytes).toInt().coerceIn(0, 100)
      totalItems > 0 -> ((completedItems * 100L) / totalItems).toInt().coerceIn(0, 100)
      else -> 0
    }
}

@Immutable
data class StorageSettingsUiState(
  val globalTarget: StorageTarget = StorageTarget.INTERNAL_DEFAULT,
  val categoryOverrides: Map<StorageCategory, StorageTarget?> = emptyMap(),
  val allowExternalForTextMushafs: Boolean = false,
  val sdVolumes: List<SdVolumeInfo> = emptyList(),
  val healthByCategory: Map<StorageCategory, StorageHealthInfo> = emptyMap(),
  val globalHealth: StorageHealthInfo = StorageHealthInfo(),
  val unavailableCategories: Set<StorageCategory> = emptySet(),
  val unavailableItemsByCategory: Map<StorageCategory, Set<String>> = emptyMap(),
  val itemLocations: Map<String, StorageItemLocation> = emptyMap(),
  val migration: StorageMigrationUiState = StorageMigrationUiState(),
) {
  fun effectiveTarget(category: StorageCategory): StorageTarget =
    categoryOverrides[category] ?: globalTarget

  fun isCategoryAvailable(category: StorageCategory): Boolean =
    healthByCategory[category]?.isAvailable ?: true
}

class StorageUnavailableException(message: String) : IOException(message)

class InsufficientStorageSpaceException(
  val availableBytes: Long,
  val requiredBytes: Long,
  message: String,
) : IOException(message)

internal object StoragePathSafety {
  private val RISKY_TOKENS = listOf(
    "downloads",
    "download",
    "تنزيلات",
    "التنزيلات",
    "تنزيل",
    ".thumbnails",
    "thumbnails",
    "cache",
    "temp",
    "tmp",
    "trash",
  )

  fun isRiskyFolderSelection(displayNameOrPath: String?, uriString: String? = null): Boolean {
    val combined = buildList {
      if (!displayNameOrPath.isNullOrBlank()) add(displayNameOrPath)
      if (!uriString.isNullOrBlank()) {
        add(uriString)
        runCatching { add(Uri.decode(uriString)) }
      }
    }.joinToString(" ")
    if (combined.isBlank()) return false

    val segments = combined
      .lowercase(Locale.ROOT)
      .split('/', '\\', ':', ' ', '-', '_', '(', ')', '[', ']')
      .map { it.trim() }
      .filter { it.isNotEmpty() }

    return segments.any { seg ->
      RISKY_TOKENS.any { token -> seg == token || seg.contains(token) }
    }
  }

  fun extractDisplayLabelFromTreeUri(treeUri: Uri): String {
    val docId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull().orEmpty()
    if (docId.isNotBlank()) {
      val volumePrefix = docId.substringBefore(':', "")
      val rel = docId.substringAfter(':', "").trim('/')
      val rootName = when {
        volumePrefix.equals("primary", ignoreCase = true) -> "الذاكرة الداخلية"
        volumePrefix.isNotBlank() -> "ذاكرة خارجية ($volumePrefix)"
        else -> "مجلد خارجي"
      }
      val folderPart = if (rel.isBlank()) "Qabasat" else "$rel/Qabasat"
      return "$rootName / $folderPart"
    }
    return treeUri.lastPathSegment?.takeIf { it.isNotBlank() } ?: "مجلد خارجي (Qabasat)"
  }

  fun formatBytesArabic(bytes: Long): String {
    if (bytes < 0L) return "غير معروف"
    if (bytes == 0L) return "٠ م.ب"
    val kb = bytes / 1024.0
    val mb = kb / 1024.0
    val gb = mb / 1024.0
    return when {
      gb >= 1.0 -> String.format(Locale.US, "%.2f ج.ب", gb)
      mb >= 1.0 -> String.format(Locale.US, "%.1f م.ب", mb)
      else -> String.format(Locale.US, "%.0f ك.ب", kb.coerceAtLeast(1.0))
    }
  }
}

class StorageLocationManager private constructor(context: Context) {
  private val appContext = context.applicationContext
  private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
  private val safPdfTempDir = File(appContext.cacheDir, "saf_pdf_temp").apply { mkdirs() }

  private val _state = MutableStateFlow(loadInitialState())
  val state: StateFlow<StorageSettingsUiState> = _state.asStateFlow()

  @Volatile
  private var migrationCancelRequested = false

  companion object {
    private const val PREFS_NAME = "qabasat_storage_location_prefs_v1"
    private const val KEY_GLOBAL_TARGET = "global_target_json"
    private const val KEY_OVERRIDE_PREFIX = "override_target_"
    private const val KEY_ALLOW_EXTERNAL_TEXT = "allow_external_text_mushafs"
    private const val KEY_ITEM_LOCATIONS = "item_locations_json"
    private const val KEY_KNOWN_SAF_URIS = "known_saf_targets_json"

    private const val ROOT_FOLDER_NAME = "Qabasat"
    private const val NOMEDIA_FILE_NAME = ".nomedia"
    private const val HEALTH_CHECK_TIMEOUT_MS = 4_500L
    private const val SAF_IO_TIMEOUT_MS = 12_000L
    private const val SAF_PDF_CACHE_MAX_FILES = 3
    private const val SAFETY_HEADROOM_BYTES = 4L * 1024L * 1024L

    // Strictly internal-only directories (never exposed for external storage):
    // muezzins/, custom_adhan/, adhan_bg/, updates/, last_crash.txt
    val EXCLUDED_INTERNAL_ONLY_DIRS = setOf(
      "muezzins",
      "custom_adhan",
      "adhan_bg",
      "updates",
    )

    @Volatile
    private var instance: StorageLocationManager? = null

    fun getInstance(context: Context): StorageLocationManager {
      return instance ?: synchronized(this) {
        instance ?: StorageLocationManager(context).also { instance = it }
      }
    }

    fun buildItemKey(category: StorageCategory, id: String): String = "${category.key}:$id"

    internal fun verifyCopiedFileIntegrity(
      expectedSize: Long,
      actualSize: Long,
      isPdf: Boolean,
      hasPdfMagicHeader: Boolean,
    ): Boolean {
      if (expectedSize <= 0L || actualSize != expectedSize) return false
      if (isPdf && !hasPdfMagicHeader) return false
      return true
    }
  }

  private fun loadInitialState(): StorageSettingsUiState {
    val globalTarget = runCatching {
      val raw = prefs.getString(KEY_GLOBAL_TARGET, null)
      if (raw.isNullOrBlank()) StorageTarget.INTERNAL_DEFAULT
      else StorageTarget.fromJson(JSONObject(raw))
    }.getOrDefault(StorageTarget.INTERNAL_DEFAULT)

    val overrides = mutableMapOf<StorageCategory, StorageTarget?>()
    for (cat in StorageCategory.entries) {
      val raw = prefs.getString("$KEY_OVERRIDE_PREFIX${cat.key}", null)
      overrides[cat] = if (raw.isNullOrBlank()) null else runCatching {
        StorageTarget.fromJson(JSONObject(raw))
      }.getOrNull()
    }

    val allowExternalText = prefs.getBoolean(KEY_ALLOW_EXTERNAL_TEXT, false)
    val itemLocations = loadItemLocationsMap()

    return StorageSettingsUiState(
      globalTarget = globalTarget,
      categoryOverrides = overrides,
      allowExternalForTextMushafs = allowExternalText,
      itemLocations = itemLocations,
    )
  }

  private fun loadItemLocationsMap(): Map<String, StorageItemLocation> {
    val raw = prefs.getString(KEY_ITEM_LOCATIONS, null) ?: return emptyMap()
    return runCatching {
      val arr = JSONArray(raw)
      val out = LinkedHashMap<String, StorageItemLocation>(arr.length())
      for (i in 0 until arr.length()) {
        val loc = StorageItemLocation.fromJson(arr.optJSONObject(i)) ?: continue
        out[loc.itemKey] = loc
      }
      out
    }.getOrDefault(emptyMap())
  }

  @Synchronized
  private fun persistItemLocations(map: Map<String, StorageItemLocation>) {
    val arr = JSONArray()
    for (item in map.values) {
      arr.put(item.toJson())
    }
    prefs.edit().putString(KEY_ITEM_LOCATIONS, arr.toString()).apply()
  }

  @Synchronized
  fun recordItemLocation(
    category: StorageCategory,
    itemId: String,
    target: StorageTarget,
    relativePath: String,
    safDocumentUri: String? = null,
    sizeBytes: Long = -1L,
    checksumSha256: String? = null,
    lastVerifiedAtMs: Long = System.currentTimeMillis(),
    stagingPath: String? = null,
    transferStatus: TransferStatus = TransferStatus.COMPLETED,
  ) {
    val key = buildItemKey(category, itemId)
    val loc = StorageItemLocation(
      itemKey = key,
      category = category,
      target = target,
      relativePath = relativePath,
      safDocumentUri = safDocumentUri,
      sizeBytes = sizeBytes,
      checksumSha256 = checksumSha256,
      lastVerifiedAtMs = lastVerifiedAtMs,
      stagingPath = stagingPath,
      transferStatus = transferStatus,
    )
    val updated = _state.value.itemLocations.toMutableMap().apply {
      put(key, loc)
    }
    persistItemLocations(updated)
    if (target.kind == StorageTargetKind.SAF_TREE) {
      rememberKnownSafTarget(target)
    }
    _state.update { it.copy(itemLocations = updated) }
  }

  @Synchronized
  fun updateItemTransferState(
    itemKey: String,
    transferStatus: TransferStatus,
    safDocumentUri: String? = null,
    clearStagingPath: Boolean = false,
    lastVerifiedAtMs: Long? = null,
  ) {
    val existing = _state.value.itemLocations[itemKey] ?: return
    val updatedLoc = existing.copy(
      transferStatus = transferStatus,
      safDocumentUri = safDocumentUri ?: existing.safDocumentUri,
      stagingPath = if (clearStagingPath) null else existing.stagingPath,
      lastVerifiedAtMs = lastVerifiedAtMs ?: existing.lastVerifiedAtMs,
    )
    val updated = _state.value.itemLocations.toMutableMap().apply {
      put(itemKey, updatedLoc)
    }
    persistItemLocations(updated)
    _state.update { it.copy(itemLocations = updated) }
  }

  fun stagingRootDir(): File =
    File(appContext.filesDir, "qabasat_staging").apply { mkdirs() }

  fun stagingFileFor(category: StorageCategory, relativePath: String): File {
    val cleanRel = relativePath.trimStart('/')
    val f = File(File(stagingRootDir(), category.subDirName), cleanRel)
    f.parentFile?.mkdirs()
    return f
  }

  suspend fun fastLocalCopyFile(
    sourceFile: File,
    destFile: File,
    expectedBytes: Long = sourceFile.length(),
    isCanceled: () -> Boolean = { false },
    onProgress: ((Long, Long) -> Unit)? = null,
  ): Long = withContext(Dispatchers.IO) {
    destFile.parentFile?.mkdirs()
    val partFile = File(destFile.parentFile, "${destFile.name}.part")
    if (partFile.exists()) partFile.delete()
    var lastReportMs = 0L
    var copied = 0L
    try {
      FileInputStream(sourceFile).channel.use { inCh ->
        FileOutputStream(partFile).use { fos ->
          fos.channel.use { outCh ->
            val chunkBytes = 2L * 1024L * 1024L
            while (copied < expectedBytes) {
              if (isCanceled()) throw CancellationException("تم إلغاء النسخ")
              coroutineContext.ensureActive()
              val transferred = inCh.transferTo(copied, minOf(chunkBytes, expectedBytes - copied), outCh)
              if (transferred <= 0L) break
              copied += transferred
              val now = System.currentTimeMillis()
              if (onProgress != null && now - lastReportMs >= 250L) {
                lastReportMs = now
                onProgress(copied, expectedBytes)
              }
            }
            outCh.force(false)
          }
          runCatching { fos.fd.sync() }
        }
      }
      onProgress?.invoke(copied, expectedBytes)
      if (copied != expectedBytes) {
        partFile.delete()
        throw IOException("اكتمل النسخ بشكل غير مكتمل")
      }
      if (destFile.exists()) destFile.delete()
      if (!partFile.renameTo(destFile)) {
        partFile.copyTo(destFile, overwrite = true)
        partFile.delete()
      }
      if (destFile.length() != expectedBytes) {
        destFile.delete()
        throw IOException("تعذر التحقق من حجم الملف المنقول")
      }
      copied
    } catch (e: Throwable) {
      partFile.delete()
      throw e
    }
  }

  @Synchronized
  fun removeItemLocation(category: StorageCategory, itemId: String) {
    val key = buildItemKey(category, itemId)
    if (!_state.value.itemLocations.containsKey(key)) return
    val updated = _state.value.itemLocations.toMutableMap().apply {
      remove(key)
    }
    persistItemLocations(updated)
    _state.update { it.copy(itemLocations = updated) }
  }

  private fun rememberKnownSafTarget(target: StorageTarget) {
    if (target.kind != StorageTargetKind.SAF_TREE || target.pathOrUri.isBlank()) return
    val existing = loadKnownSafTargets().toMutableList()
    if (existing.none { it.pathOrUri == target.pathOrUri }) {
      existing.add(target)
      val arr = JSONArray()
      existing.forEach { arr.put(it.toJson()) }
      prefs.edit().putString(KEY_KNOWN_SAF_URIS, arr.toString()).apply()
    }
  }

  private fun loadKnownSafTargets(): List<StorageTarget> {
    val raw = prefs.getString(KEY_KNOWN_SAF_URIS, null) ?: return emptyList()
    return runCatching {
      val arr = JSONArray(raw)
      (0 until arr.length()).mapNotNull { i ->
        val t = StorageTarget.fromJson(arr.optJSONObject(i))
        t.takeIf { it.kind == StorageTargetKind.SAF_TREE && it.pathOrUri.isNotBlank() }
      }
    }.getOrDefault(emptyList())
  }

  fun setGlobalTarget(target: StorageTarget) {
    if (target.kind == StorageTargetKind.SAF_TREE) {
      rememberKnownSafTarget(target)
    }
    prefs.edit().putString(KEY_GLOBAL_TARGET, target.toJson().toString()).apply()
    _state.update { it.copy(globalTarget = target) }
  }

  fun setCategoryTarget(category: StorageCategory, target: StorageTarget?) {
    if (target?.kind == StorageTargetKind.SAF_TREE) {
      rememberKnownSafTarget(target)
    }
    val key = "$KEY_OVERRIDE_PREFIX${category.key}"
    if (target == null) {
      prefs.edit().remove(key).apply()
    } else {
      prefs.edit().putString(key, target.toJson().toString()).apply()
    }
    _state.update { st ->
      st.copy(
        categoryOverrides = st.categoryOverrides.toMutableMap().apply {
          this[category] = target
        },
      )
    }
  }

  fun setAllowExternalForTextMushafs(allow: Boolean) {
    prefs.edit().putBoolean(KEY_ALLOW_EXTERNAL_TEXT, allow).apply()
    _state.update { it.copy(allowExternalForTextMushafs = allow) }
  }

  fun takePersistableSafTreePermission(treeUri: Uri): StorageTarget {
    val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
    runCatching {
      appContext.contentResolver.takePersistableUriPermission(treeUri, flags)
    }
    val label = StoragePathSafety.extractDisplayLabelFromTreeUri(treeUri)
    val target = StorageTarget(
      kind = StorageTargetKind.SAF_TREE,
      pathOrUri = treeUri.toString(),
      displayLabel = label,
    )
    rememberKnownSafTarget(target)
    return target
  }

  fun isRiskyFolderUri(treeUri: Uri): Boolean {
    val docId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull()
    val name = queryTreeDisplayName(treeUri)
    return StoragePathSafety.isRiskyFolderSelection(
      displayNameOrPath = listOfNotNull(name, docId).joinToString("/"),
      uriString = treeUri.toString(),
    )
  }

  private fun queryTreeDisplayName(treeUri: Uri): String? = runCatching {
    val docId = DocumentsContract.getTreeDocumentId(treeUri)
    val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
    appContext.contentResolver.query(
      docUri,
      arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME),
      null,
      null,
      null,
    )?.use { c ->
      if (c.moveToFirst()) c.getString(0) else null
    }
  }.getOrNull()

  fun detectRemovableSdVolumes(): List<SdVolumeInfo> {
    val dirs = runCatching { ContextCompat.getExternalFilesDirs(appContext, null) }.getOrNull()
      ?: return emptyList()
    if (dirs.size <= 1) return emptyList()
    val out = ArrayList<SdVolumeInfo>()
    // Index 0 is primary shared/emulated storage; indices >= 1 are removable SD cards / secondary volumes.
    for (i in 1 until dirs.size) {
      val dir = dirs[i] ?: continue
      val state = runCatching { Environment.getExternalStorageState(dir) }.getOrNull()
      if (state != Environment.MEDIA_MOUNTED) continue
      val isRemovable = runCatching { Environment.isExternalStorageRemovable(dir) }.getOrDefault(true)
      if (!isRemovable) continue
      runCatching { if (!dir.exists()) dir.mkdirs() }
      val stat = runCatching { StatFs(dir.absolutePath) }.getOrNull()
      val free = stat?.availableBytes ?: -1L
      val total = stat?.totalBytes ?: -1L
      val writable = testLocalDirWritable(dir)
      val sdIdx = out.size + 1
      val label = if (sdIdx == 1) {
        "مجلد التطبيق على بطاقة SD"
      } else {
        "مجلد التطبيق على بطاقة SD ($sdIdx)"
      }
      out.add(
        SdVolumeInfo(
          rootDirPath = dir.absolutePath,
          label = label,
          freeBytes = free,
          totalBytes = total,
          isWritable = writable,
        ),
      )
    }
    return out
  }

  suspend fun refreshHealthAndVolumes(): StorageSettingsUiState = withContext(Dispatchers.IO) {
    val sdVolumes = detectRemovableSdVolumes()
    val snapshot = _state.value

    val globalHealth = checkTargetHealth(snapshot.globalTarget, category = null)
    val categoryHealths = LinkedHashMap<StorageCategory, StorageHealthInfo>()
    val unavailableCats = HashSet<StorageCategory>()

    for (cat in StorageCategory.entries) {
      val target = snapshot.effectiveTarget(cat)
      val health = checkTargetHealth(target, category = cat)
      categoryHealths[cat] = health
      if (!health.isAvailable) {
        unavailableCats.add(cat)
      }
    }

    // Also scan tracked external items to see which specific items are currently unreachable
    val unavailableByCat = HashMap<StorageCategory, MutableSet<String>>()
    val targetAvailCache = HashMap<String, Boolean>()
    for (loc in snapshot.itemLocations.values) {
      if (loc.target.kind == StorageTargetKind.INTERNAL) continue
      val avail = targetAvailCache.getOrPut(loc.target.storageId) {
        checkTargetHealth(loc.target, loc.category).isAvailable
      }
      if (!avail) {
        unavailableByCat.getOrPut(loc.category) { HashSet() }.add(loc.itemKey)
      }
    }

    val next = snapshot.copy(
      sdVolumes = sdVolumes,
      globalHealth = globalHealth,
      healthByCategory = categoryHealths,
      unavailableCategories = unavailableCats,
      unavailableItemsByCategory = unavailableByCat.mapValues { it.value.toSet() },
    )
    _state.value = next
    next
  }

  suspend fun checkTargetHealth(
    target: StorageTarget,
    category: StorageCategory? = null,
  ): StorageHealthInfo = withContext(Dispatchers.IO) {
    val result = withTimeoutOrNull(HEALTH_CHECK_TIMEOUT_MS) {
      when (target.kind) {
        StorageTargetKind.INTERNAL -> {
          val dir = internalCategoryDir(category)
          val ok = testLocalDirWritable(dir)
          val free = queryLocalFreeBytes(dir)
          StorageHealthInfo(
            target = target,
            isAvailable = ok,
            isChecking = false,
            freeBytes = free,
            statusMessage = if (ok) "متصل" else "غير متاح",
          )
        }

        StorageTargetKind.SD_APP -> {
          val base = File(target.pathOrUri)
          val mounted = runCatching {
            Environment.getExternalStorageState(base) == Environment.MEDIA_MOUNTED
          }.getOrDefault(false)
          val catDir = if (category != null) File(base, category.subDirName) else base
          val ok = mounted && testLocalDirWritable(catDir)
          val free = if (ok) queryLocalFreeBytes(catDir) else -1L
          StorageHealthInfo(
            target = target,
            isAvailable = ok,
            isChecking = false,
            freeBytes = free,
            statusMessage = if (ok) "متصل" else "غير متاح – وصّل الذاكرة أو اختر المجلد من جديد",
          )
        }

        StorageTargetKind.SAF_TREE -> {
          val treeUri = runCatching { Uri.parse(target.pathOrUri) }.getOrNull()
          if (treeUri == null) {
            return@withTimeoutOrNull StorageHealthInfo(
              target = target,
              isAvailable = false,
              statusMessage = "غير متاح – وصّل الذاكرة أو اختر المجلد من جديد",
            )
          }
          val hasPerm = appContext.contentResolver.persistedUriPermissions.any {
            it.uri == treeUri && it.isReadPermission && it.isWritePermission
          }
          if (!hasPerm) {
            return@withTimeoutOrNull StorageHealthInfo(
              target = target,
              isAvailable = false,
              statusMessage = "غير متاح – وصّل الذاكرة أو اختر المجلد من جديد",
            )
          }
          val qabasatDirUri = ensureSafQabasatRoot(treeUri)
            ?: return@withTimeoutOrNull StorageHealthInfo(
              target = target,
              isAvailable = false,
              statusMessage = "غير متاح – وصّل الذاكرة أو اختر المجلد من جديد",
            )
          val targetDirUri = if (category != null) {
            ensureSafChildFolder(treeUri, qabasatDirUri, category.subDirName)
          } else {
            qabasatDirUri
          } ?: return@withTimeoutOrNull StorageHealthInfo(
            target = target,
            isAvailable = false,
            statusMessage = "غير متاح – وصّل الذاكرة أو اختر المجلد من جديد",
          )
          val ok = testSafFolderWritable(treeUri, targetDirUri)
          val free = if (ok) querySafFreeBytes(treeUri, targetDirUri) else -1L
          StorageHealthInfo(
            target = target,
            isAvailable = ok,
            isChecking = false,
            freeBytes = free,
            statusMessage = if (ok) "متصل" else "غير متاح – وصّل الذاكرة أو اختر المجلد من جديد",
          )
        }
      }
    }

    result ?: StorageHealthInfo(
      target = target,
      isAvailable = false,
      isChecking = false,
      freeBytes = -1L,
      statusMessage = "غير متاح – انتهت مهلة الوصول للذاكرة",
    )
  }

  fun internalCategoryDir(category: StorageCategory?): File {
    val root = appContext.filesDir
    val dir = if (category != null) File(root, category.subDirName) else root
    if (!dir.exists()) dir.mkdirs()
    return dir
  }

  fun localCategoryDirOrNull(target: StorageTarget, category: StorageCategory): File? {
    return when (target.kind) {
      StorageTargetKind.INTERNAL -> internalCategoryDir(category)
      StorageTargetKind.SD_APP -> {
        val base = File(target.pathOrUri)
        val mounted = runCatching {
          Environment.getExternalStorageState(base) == Environment.MEDIA_MOUNTED
        }.getOrDefault(false)
        if (!mounted) return null
        File(base, category.subDirName).apply { mkdirs() }
      }
      StorageTargetKind.SAF_TREE -> null
    }
  }

  suspend fun ensureFreeSpace(
    target: StorageTarget,
    category: StorageCategory,
    requiredBytes: Long,
  ): Result<Unit> = withContext(Dispatchers.IO) {
    val health = checkTargetHealth(target, category)
    if (!health.isAvailable) {
      return@withContext Result.failure(
        StorageUnavailableException("غير متاح – وصّل الذاكرة أو اختر المجلد من جديد"),
      )
    }
    if (requiredBytes > 0L && health.freeBytes in 0L until (requiredBytes + SAFETY_HEADROOM_BYTES)) {
      val availLabel = StoragePathSafety.formatBytesArabic(health.freeBytes)
      val reqLabel = StoragePathSafety.formatBytesArabic(requiredBytes)
      return@withContext Result.failure(
        InsufficientStorageSpaceException(
          availableBytes = health.freeBytes,
          requiredBytes = requiredBytes,
          message = "لا توجد مساحة كافية في «${target.displayLabel}» (المتاح: $availLabel، المطلوب: $reqLabel)",
        ),
      )
    }
    Result.success(Unit)
  }

  /**
   * Resolves an existing item in any valid location:
   * 1) Internal storage (always checked first/fast so existing downloads never break),
   * 2) Recorded item location in prefs (SD or SAF),
   * 3) Active category target and known SD/SAF targets.
   */
  suspend fun findExistingItem(
    category: StorageCategory,
    itemId: String,
    relativePath: String,
    validator: (File) -> Boolean = { it.exists() && it.length() > 0L },
    safValidator: suspend (Uri, Long) -> Boolean = { _, size -> size > 0L },
  ): ResolvedStorageFile? = withContext(Dispatchers.IO) {
    val cleanRel = relativePath.trimStart('/')

    // 1) Internal filesDir
    val internalFile = File(internalCategoryDir(category), cleanRel)
    if (validator(internalFile)) {
      return@withContext ResolvedStorageFile.LocalFile(internalFile, StorageTarget.INTERNAL_DEFAULT)
    }

    // 2) Recorded location
    val itemKey = buildItemKey(category, itemId)
    val recorded = _state.value.itemLocations[itemKey]
    if (recorded != null) {
      resolveFromTarget(recorded.target, category, cleanRel, recorded.safDocumentUri, validator, safValidator)
        ?.let { return@withContext it }
    }

    // 3) Current effective target & mounted SD volumes & known SAF trees
    val candidates = buildList {
      add(_state.value.effectiveTarget(category))
      add(_state.value.globalTarget)
      detectRemovableSdVolumes().forEach { add(it.toTarget()) }
      addAll(loadKnownSafTargets())
    }.distinctBy { it.storageId }

    for (cand in candidates) {
      if (cand.kind == StorageTargetKind.INTERNAL) continue
      resolveFromTarget(cand, category, cleanRel, null, validator, safValidator)
        ?.let { return@withContext it }
    }
    null
  }

  private suspend fun resolveFromTarget(
    target: StorageTarget,
    category: StorageCategory,
    relativePath: String,
    cachedDocUri: String?,
    validator: (File) -> Boolean,
    safValidator: suspend (Uri, Long) -> Boolean,
  ): ResolvedStorageFile? {
    return when (target.kind) {
      StorageTargetKind.INTERNAL -> {
        val f = File(internalCategoryDir(category), relativePath)
        if (validator(f)) ResolvedStorageFile.LocalFile(f, target) else null
      }
      StorageTargetKind.SD_APP -> {
        val dir = localCategoryDirOrNull(target, category) ?: return null
        val f = File(dir, relativePath)
        if (validator(f)) ResolvedStorageFile.LocalFile(f, target) else null
      }
      StorageTargetKind.SAF_TREE -> {
        withTimeoutOrNull(HEALTH_CHECK_TIMEOUT_MS) {
          val treeUri = runCatching { Uri.parse(target.pathOrUri) }.getOrNull() ?: return@withTimeoutOrNull null
          val cached = cachedDocUri?.let { runCatching { Uri.parse(it) }.getOrNull() }
          if (cached != null) {
            val info = queryDocumentMeta(cached)
            if (info != null && safValidator(cached, info.second)) {
              return@withTimeoutOrNull ResolvedStorageFile.SafUri(
                uri = cached,
                target = target,
                displayName = info.first,
                sizeBytes = info.second,
              )
            }
          }
          val found = findSafFileByRelativePath(treeUri, category, relativePath) ?: return@withTimeoutOrNull null
          if (safValidator(found.first, found.third)) {
            ResolvedStorageFile.SafUri(
              uri = found.first,
              target = target,
              displayName = found.second,
              sizeBytes = found.third,
            )
          } else {
            null
          }
        }
      }
    }
  }

  /**
   * Streams or writes a local temp file directly into a chosen [StorageTarget] cleanly,
   * verifying size & creating `.nomedia` when targeting SAF.
   */
  suspend fun writeFromLocalSourceToTarget(
    sourceFile: File,
    category: StorageCategory,
    itemId: String,
    relativePath: String,
    target: StorageTarget,
    mimeType: String = "application/octet-stream",
    checksumSha256: String? = null,
    onProgress: ((Long, Long) -> Unit)? = null,
  ): Result<ResolvedStorageFile> = withContext(Dispatchers.IO) {
    runCatching {
      val cleanRel = relativePath.trimStart('/')
      val expectedLen = sourceFile.length()
      if (expectedLen <= 0L) throw IOException("الملف المصدر فارغ")

      when (target.kind) {
        StorageTargetKind.INTERNAL, StorageTargetKind.SD_APP -> {
          val rootDir = localCategoryDirOrNull(target, category)
            ?: throw StorageUnavailableException("غير متاح – وصّل الذاكرة أو اختر المجلد من جديد")
          val destFile = File(rootDir, cleanRel)
          fastLocalCopyFile(
            sourceFile = sourceFile,
            destFile = destFile,
            expectedBytes = expectedLen,
            onProgress = onProgress,
          )
          recordItemLocation(
            category = category,
            itemId = itemId,
            target = target,
            relativePath = cleanRel,
            safDocumentUri = null,
            sizeBytes = expectedLen,
            checksumSha256 = checksumSha256,
            lastVerifiedAtMs = System.currentTimeMillis(),
            stagingPath = null,
            transferStatus = TransferStatus.COMPLETED,
          )
          ResolvedStorageFile.LocalFile(destFile, target)
        }

        StorageTargetKind.SAF_TREE -> {
          val treeUri = Uri.parse(target.pathOrUri)
          val docUri = writeStreamToSafTarget(
            treeUri = treeUri,
            category = category,
            relativePath = cleanRel,
            mimeType = mimeType,
            expectedBytes = expectedLen,
            inputProvider = { FileInputStream(sourceFile) },
            onProgress = onProgress,
          )
          recordItemLocation(
            category = category,
            itemId = itemId,
            target = target,
            relativePath = cleanRel,
            safDocumentUri = docUri.toString(),
            sizeBytes = expectedLen,
            checksumSha256 = checksumSha256,
            lastVerifiedAtMs = System.currentTimeMillis(),
            stagingPath = null,
            transferStatus = TransferStatus.COMPLETED,
          )
          ResolvedStorageFile.SafUri(
            uri = docUri,
            target = target,
            displayName = cleanRel.substringAfterLast('/'),
            sizeBytes = expectedLen,
          )
        }
      }
    }
  }

  suspend fun writeBytesToTarget(
    bytes: ByteArray,
    category: StorageCategory,
    itemId: String,
    relativePath: String,
    target: StorageTarget,
    mimeType: String = "application/json",
  ): Result<ResolvedStorageFile> = withContext(Dispatchers.IO) {
    runCatching {
      val cleanRel = relativePath.trimStart('/')
      when (target.kind) {
        StorageTargetKind.INTERNAL, StorageTargetKind.SD_APP -> {
          val rootDir = localCategoryDirOrNull(target, category)
            ?: throw StorageUnavailableException("غير متاح – وصّل الذاكرة أو اختر المجلد من جديد")
          val destFile = File(rootDir, cleanRel)
          destFile.parentFile?.mkdirs()
          val tmp = File(destFile.parentFile, "${destFile.name}.tmp")
          tmp.writeBytes(bytes)
          if (destFile.exists()) destFile.delete()
          if (!tmp.renameTo(destFile)) {
            destFile.writeBytes(bytes)
            tmp.delete()
          }
          recordItemLocation(category, itemId, target, cleanRel, null)
          ResolvedStorageFile.LocalFile(destFile, target)
        }

        StorageTargetKind.SAF_TREE -> {
          val treeUri = Uri.parse(target.pathOrUri)
          val docUri = writeStreamToSafTarget(
            treeUri = treeUri,
            category = category,
            relativePath = cleanRel,
            mimeType = mimeType,
            expectedBytes = bytes.size.toLong(),
            inputProvider = { bytes.inputStream() },
            onProgress = null,
          )
          recordItemLocation(category, itemId, target, cleanRel, docUri.toString())
          ResolvedStorageFile.SafUri(
            uri = docUri,
            target = target,
            displayName = cleanRel.substringAfterLast('/'),
            sizeBytes = bytes.size.toLong(),
          )
        }
      }
    }
  }

  suspend fun deleteItemEverywhere(
    category: StorageCategory,
    itemId: String,
    relativePathOrDir: String,
    isDirectory: Boolean = false,
  ) = withContext(Dispatchers.IO) {
    val cleanRel = relativePathOrDir.trimStart('/')
    val internalEntry = File(internalCategoryDir(category), cleanRel)
    if (isDirectory) internalEntry.deleteRecursively() else internalEntry.delete()

    val itemKey = buildItemKey(category, itemId)
    val recorded = _state.value.itemLocations[itemKey]
    val targets = buildList {
      if (recorded != null) add(recorded.target)
      add(_state.value.effectiveTarget(category))
      detectRemovableSdVolumes().forEach { add(it.toTarget()) }
      addAll(loadKnownSafTargets())
    }.distinctBy { it.storageId }

    for (t in targets) {
      when (t.kind) {
        StorageTargetKind.INTERNAL -> Unit
        StorageTargetKind.SD_APP -> {
          val dir = localCategoryDirOrNull(t, category) ?: continue
          val f = File(dir, cleanRel)
          if (isDirectory) f.deleteRecursively() else f.delete()
        }
        StorageTargetKind.SAF_TREE -> {
          withTimeoutOrNull(HEALTH_CHECK_TIMEOUT_MS) {
            val treeUri = runCatching { Uri.parse(t.pathOrUri) }.getOrNull() ?: return@withTimeoutOrNull
            if (isDirectory) {
              val folderUri = findSafFolderByRelativePath(treeUri, category, cleanRel) ?: return@withTimeoutOrNull
              runCatching { DocumentsContract.deleteDocument(appContext.contentResolver, folderUri) }
            } else {
              val doc = findSafFileByRelativePath(treeUri, category, cleanRel)?.first ?: return@withTimeoutOrNull
              runCatching { DocumentsContract.deleteDocument(appContext.contentResolver, doc) }
            }
          }
        }
      }
    }
    removeItemLocation(category, itemId)
  }

  /**
   * Resolves a SAF PDF Uri into a local readable [File] in bounded `cacheDir/saf_pdf_temp/`
   * only when direct seekable PFD isn't viable, or always returns a verified cached local file
   * for `PdfRenderer` while keeping `cacheDir` bounded to at most 3 temp PDFs.
   */
  suspend fun materializeSafPdfToBoundedCache(
    mushafId: String,
    safUri: Uri,
    expectedSizeBytes: Long,
  ): Result<File> = withContext(Dispatchers.IO) {
    runCatching {
      val cached = File(safPdfTempDir, "$mushafId.pdf")
      if (cached.exists() &&
        cached.length() > 1024L &&
        (expectedSizeBytes <= 0L || cached.length() == expectedSizeBytes) &&
        hasPdfHeader(cached)
      ) {
        cached.setLastModified(System.currentTimeMillis())
        return@runCatching cached
      }
      pruneSafTempCacheLocked(keepId = mushafId)
      val part = File(safPdfTempDir, "$mushafId.pdf.part")
      if (part.exists()) part.delete()

      withTimeout(SAF_IO_TIMEOUT_MS * 10L) {
        appContext.contentResolver.openInputStream(safUri)?.use { input ->
          FileOutputStream(part).use { output ->
            val buf = ByteArray(512 * 1024)
            while (true) {
              coroutineContext.ensureActive()
              val r = input.read(buf)
              if (r <= 0) break
              output.write(buf, 0, r)
            }
            output.flush()
          }
        } ?: throw StorageUnavailableException("غير متاح – وصّل الذاكرة أو اختر المجلد من جديد")
      }
      if (!hasPdfHeader(part)) {
        part.delete()
        throw IOException("ملف المصحف من الذاكرة الخارجية غير صالح")
      }
      if (cached.exists()) cached.delete()
      if (!part.renameTo(cached)) {
        part.copyTo(cached, overwrite = true)
        part.delete()
      }
      cached
    }
  }

  fun cleanupSafPdfTempForMushaf(mushafId: String? = null) {
    runCatching {
      if (mushafId != null) {
        File(safPdfTempDir, "$mushafId.pdf").delete()
        File(safPdfTempDir, "$mushafId.pdf.part").delete()
      } else {
        safPdfTempDir.listFiles()?.forEach { it.delete() }
      }
    }
  }

  private fun pruneSafTempCacheLocked(keepId: String) {
    val existing = safPdfTempDir.listFiles()
      ?.filter { it.isFile && it.name.endsWith(".pdf") && it.nameWithoutExtension != keepId }
      ?.sortedByDescending { it.lastModified() }
      ?: return
    if (existing.size >= SAF_PDF_CACHE_MAX_FILES) {
      existing.drop(SAF_PDF_CACHE_MAX_FILES - 1).forEach { it.delete() }
    }
  }

  suspend fun readSafTextUtf8(uri: Uri): String? = withContext(Dispatchers.IO) {
    withTimeoutOrNull(SAF_IO_TIMEOUT_MS) {
      runCatching {
        appContext.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use {
          it.readText()
        }
      }.getOrNull()
    }
  }

  suspend fun hasSafPdfMagicHeader(uri: Uri): Boolean = withContext(Dispatchers.IO) {
    withTimeoutOrNull(HEALTH_CHECK_TIMEOUT_MS) {
      runCatching {
        appContext.contentResolver.openInputStream(uri)?.use { input ->
          val buf = ByteArray(5)
          val read = input.read(buf)
          read == 5 &&
            buf[0] == '%'.code.toByte() &&
            buf[1] == 'P'.code.toByte() &&
            buf[2] == 'D'.code.toByte() &&
            buf[3] == 'F'.code.toByte() &&
            buf[4] == '-'.code.toByte()
        } ?: false
      }.getOrDefault(false)
    } ?: false
  }

  suspend fun scanSafOfflinePdfIds(target: StorageTarget): Set<String> = withContext(Dispatchers.IO) {
    if (target.kind != StorageTargetKind.SAF_TREE) return@withContext emptySet()
    withTimeoutOrNull(HEALTH_CHECK_TIMEOUT_MS) {
      val treeUri = runCatching { Uri.parse(target.pathOrUri) }.getOrNull() ?: return@withTimeoutOrNull emptySet()
      val folderUri = findSafCategoryFolder(treeUri, StorageCategory.PDF_MUSHAFS) ?: return@withTimeoutOrNull emptySet()
      val ids = HashSet<String>()
      val children = listSafChildren(treeUri, folderUri)
      for (child in children) {
        if (!child.isDirectory && child.name.endsWith(".pdf") && child.sizeBytes > 1024L) {
          ids += child.name.removeSuffix(".pdf")
        }
      }
      ids
    } ?: emptySet()
  }

  suspend fun scanSafAudioFiles(target: StorageTarget): Map<String, List<Pair<Int, Uri>>> = withContext(Dispatchers.IO) {
    if (target.kind != StorageTargetKind.SAF_TREE) return@withContext emptyMap()
    withTimeoutOrNull(HEALTH_CHECK_TIMEOUT_MS) {
      val treeUri = runCatching { Uri.parse(target.pathOrUri) }.getOrNull() ?: return@withTimeoutOrNull emptyMap()
      val rootCatUri = findSafCategoryFolder(treeUri, StorageCategory.RECITERS) ?: return@withTimeoutOrNull emptyMap()
      val result = LinkedHashMap<String, MutableList<Pair<Int, Uri>>>()
      for (reciterDir in listSafChildren(treeUri, rootCatUri)) {
        if (!reciterDir.isDirectory) continue
        val rKey = reciterDir.name
        val surahs = mutableListOf<Pair<Int, Uri>>()
        for (file in listSafChildren(treeUri, reciterDir.uri)) {
          if (!file.isDirectory && file.name.endsWith(".mp3") && file.sizeBytes > 1024L) {
            val surah = file.name.removeSuffix(".mp3").toIntOrNull()
            if (surah != null && surah in 1..114) {
              surahs.add(surah to file.uri)
            }
          }
        }
        if (surahs.isNotEmpty()) {
          result[rKey] = surahs
        }
      }
      result
    } ?: emptyMap()
  }

  suspend fun scanSafTafsirFolders(target: StorageTarget): List<Pair<String, Uri>> = withContext(Dispatchers.IO) {
    if (target.kind != StorageTargetKind.SAF_TREE) return@withContext emptyList()
    withTimeoutOrNull(HEALTH_CHECK_TIMEOUT_MS) {
      val treeUri = runCatching { Uri.parse(target.pathOrUri) }.getOrNull() ?: return@withTimeoutOrNull emptyList()
      val rootCatUri = findSafCategoryFolder(treeUri, StorageCategory.TAFSIR) ?: return@withTimeoutOrNull emptyList()
      listSafChildren(treeUri, rootCatUri)
        .filter { it.isDirectory && it.name.isNotBlank() }
        .map { it.name to it.uri }
    } ?: emptyList()
  }

  fun listSafChildrenPublic(treeUri: Uri, folderUri: Uri): List<SafChildEntry> =
    listSafChildren(treeUri, folderUri)

  // ------------------------------------------------------------------
  // Migration ("نقل المحتوى الموجود"): copy -> verify -> confirm delete
  // ------------------------------------------------------------------

  fun cancelMigration() {
    migrationCancelRequested = true
  }

  fun dismissMigrationStatus() {
    _state.update {
      it.copy(
        migration = StorageMigrationUiState(
          pendingDeleteItems = it.migration.pendingDeleteItems,
        ),
      )
    }
  }

  suspend fun startMigrateExistingContent(destinationTarget: StorageTarget) = withContext(Dispatchers.IO) {
    if (_state.value.migration.isRunning) return@withContext
    migrationCancelRequested = false

    val health = checkTargetHealth(destinationTarget, category = null)
    if (!health.isAvailable) {
      _state.update {
        it.copy(
          migration = StorageMigrationUiState(
            errorMessage = "الموقع المختار غير متاح حالياً – وصّل الذاكرة أو اختر المجلد من جديد",
          ),
        )
      }
      return@withContext
    }

    val candidates = collectMigratableItems(destinationTarget)
    if (candidates.isEmpty()) {
      _state.update {
        it.copy(
          migration = StorageMigrationUiState(
            completionMessage = "جميع الملفات المحملة موجودة بالفعل في الموقع المختار.",
          ),
        )
      }
      return@withContext
    }

    val totalBytes = candidates.sumOf { it.bytes.coerceAtLeast(0L) }
    if (health.freeBytes in 0L until (totalBytes + SAFETY_HEADROOM_BYTES)) {
      val availLabel = StoragePathSafety.formatBytesArabic(health.freeBytes)
      val reqLabel = StoragePathSafety.formatBytesArabic(totalBytes)
      _state.update {
        it.copy(
          migration = StorageMigrationUiState(
            errorMessage = "لا توجد مساحة كافية للنقل (المتاح: $availLabel، المطلوب: $reqLabel)",
          ),
        )
      }
      return@withContext
    }

    val verifiedCopied = ArrayList<MigrationVerifiedItem>(candidates.size)
    var runningBytes = 0L

    _state.update {
      it.copy(
        migration = StorageMigrationUiState(
          isRunning = true,
          currentItemLabel = candidates.first().displayName,
          completedItems = 0,
          totalItems = candidates.size,
          copiedBytes = 0L,
          totalBytes = totalBytes,
        ),
      )
    }

    try {
      for ((idx, item) in candidates.withIndex()) {
        if (migrationCancelRequested) throw CancellationException("تم إلغاء النقل")
        coroutineContext.ensureActive()

        _state.update {
          it.copy(
            migration = it.migration.copy(
              currentItemLabel = item.displayName,
              completedItems = idx,
            ),
          )
        }

        val mime = when {
          item.relativePath.endsWith(".pdf", true) -> "application/pdf"
          item.relativePath.endsWith(".mp3", true) -> "audio/mpeg"
          else -> "application/json"
        }

        var lastMigUiUpdateMs = 0L
        val destResult = copyAndVerifyMigrationItem(
          item = item,
          destinationTarget = destinationTarget,
          mimeType = mime,
          onProgress = { itemCopied ->
            val now = System.currentTimeMillis()
            if (now - lastMigUiUpdateMs >= 250L) {
              lastMigUiUpdateMs = now
              _state.update {
                it.copy(
                  migration = it.migration.copy(
                    copiedBytes = (runningBytes + itemCopied).coerceAtMost(totalBytes),
                  ),
                )
              }
            }
          },
        )

        val verified = destResult.getOrThrow()
        runningBytes += item.bytes.coerceAtLeast(0L)
        verifiedCopied.add(verified)

        recordItemLocation(
          category = verified.category,
          itemId = verified.itemKey.substringAfter(':', verified.itemKey),
          target = destinationTarget,
          relativePath = verified.relativePath,
          safDocumentUri = verified.destinationSafUri,
        )

        _state.update {
          it.copy(
            migration = it.migration.copy(
              completedItems = idx + 1,
              copiedBytes = runningBytes,
            ),
          )
        }
      }

      _state.update {
        it.copy(
          migration = StorageMigrationUiState(
            isRunning = false,
            completedItems = verifiedCopied.size,
            totalItems = verifiedCopied.size,
            copiedBytes = totalBytes,
            totalBytes = totalBytes,
            pendingDeleteItems = verifiedCopied,
            completionMessage = "تم نسخ ${verifiedCopied.size} ملف والتحقق من سلامتها بنجاح.",
          ),
        )
      }
    } catch (cancel: CancellationException) {
      withContext(NonCancellable) {
        _state.update {
          it.copy(
            migration = StorageMigrationUiState(
              isRunning = false,
              errorMessage = "تم إيقاف النقل. لم يتم حذف أي ملفات من المصدر.",
              pendingDeleteItems = verifiedCopied,
            ),
          )
        }
      }
    } catch (t: Throwable) {
      _state.update {
        it.copy(
          migration = StorageMigrationUiState(
            isRunning = false,
            errorMessage = t.message ?: "تعذر إكمال النقل. تم الإبقاء على جميع الملفات الأصلية.",
            pendingDeleteItems = verifiedCopied,
          ),
        )
      }
    }
  }

  suspend fun confirmDeleteMigratedSources() = withContext(Dispatchers.IO) {
    val pending = _state.value.migration.pendingDeleteItems
    var deletedCount = 0
    for (item in pending) {
      runCatching {
        if (item.sourceFile != null && item.sourceFile.exists()) {
          if (item.sourceFile.delete()) deletedCount++
          // Also remove optional .sha256 sidecar for audio if present
          File("${item.sourceFile.absolutePath}.sha256").delete()
        } else if (!item.sourceSafUri.isNullOrBlank()) {
          val uri = Uri.parse(item.sourceSafUri)
          if (DocumentsContract.deleteDocument(appContext.contentResolver, uri)) deletedCount++
        }
      }
    }
    _state.update {
      it.copy(
        migration = StorageMigrationUiState(
          completionMessage = "تم حذف $deletedCount نسخة قديمة بنجاح بعد التحقق.",
        ),
      )
    }
  }

  fun keepMigratedSources() {
    _state.update {
      it.copy(
        migration = StorageMigrationUiState(
          completionMessage = "تم الإبقاء على النسخ القديمة كما هي.",
        ),
      )
    }
  }

  private fun collectMigratableItems(destinationTarget: StorageTarget): List<MigrationVerifiedItem> {
    val items = ArrayList<MigrationVerifiedItem>()
    val seenKeys = HashSet<String>()

    fun addLocalItem(
      category: StorageCategory,
      itemId: String,
      relPath: String,
      file: File,
      sourceTarget: StorageTarget,
      displayName: String,
    ) {
      if (sourceTarget.storageId == destinationTarget.storageId) return
      val key = buildItemKey(category, itemId)
      if (!seenKeys.add(key)) return
      if (!file.exists() || !file.isFile || file.length() <= 0L) return
      items.add(
        MigrationVerifiedItem(
          itemKey = key,
          category = category,
          relativePath = relPath,
          displayName = displayName,
          bytes = file.length(),
          sourceFile = file,
          sourceTarget = sourceTarget,
          destinationTarget = destinationTarget,
        ),
      )
    }

    val localSources = buildList {
      add(StorageTarget.INTERNAL_DEFAULT to appContext.filesDir)
      detectRemovableSdVolumes().forEach { vol ->
        add(vol.toTarget() to File(vol.rootDirPath))
      }
    }

    for ((srcTarget, root) in localSources) {
      // 1. Offline PDF mushafs
      val pdfDir = File(root, StorageCategory.PDF_MUSHAFS.subDirName)
      pdfDir.listFiles()?.forEach { f ->
        if (f.isFile && f.name.endsWith(".pdf") && hasPdfHeader(f)) {
          val id = f.name.removeSuffix(".pdf")
          addLocalItem(
            category = StorageCategory.PDF_MUSHAFS,
            itemId = id,
            relPath = f.name,
            file = f,
            sourceTarget = srcTarget,
            displayName = "مصحف القراءات ($id)",
          )
        }
      }
      // 2. Reciter MP3s
      val audioDir = File(root, StorageCategory.RECITERS.subDirName)
      audioDir.listFiles()?.forEach { recDir ->
        if (recDir.isDirectory) {
          recDir.listFiles()?.forEach { f ->
            if (f.isFile && f.extension == "mp3" && f.length() > 1024L) {
              val rel = "${recDir.name}/${f.name}"
              val id = "${recDir.name}_${f.nameWithoutExtension}"
              addLocalItem(
                category = StorageCategory.RECITERS,
                itemId = id,
                relPath = rel,
                file = f,
                sourceTarget = srcTarget,
                displayName = "تلاوة سورة ${f.nameWithoutExtension}",
              )
            }
          }
        }
      }
      // 3. Tafsir editions
      val tafsirDir = File(root, StorageCategory.TAFSIR.subDirName)
      tafsirDir.listFiles()?.forEach { edDir ->
        if (edDir.isDirectory) {
          edDir.listFiles()?.forEach { f ->
            if (f.isFile && f.extension == "json" && f.length() > 2L) {
              val rel = "${edDir.name}/${f.name}"
              val id = "${edDir.name}_${f.nameWithoutExtension}"
              addLocalItem(
                category = StorageCategory.TAFSIR,
                itemId = id,
                relPath = rel,
                file = f,
                sourceTarget = srcTarget,
                displayName = "تفسير (${edDir.name})",
              )
            }
          }
        }
      }
    }

    // 4. Tracked SAF items in different locations
    for (loc in _state.value.itemLocations.values) {
      if (loc.target.kind != StorageTargetKind.SAF_TREE) continue
      if (loc.target.storageId == destinationTarget.storageId) continue
      if (!seenKeys.add(loc.itemKey)) continue
      val safUri = loc.safDocumentUri?.let { runCatching { Uri.parse(it) }.getOrNull() } ?: continue
      val meta = queryDocumentMeta(safUri) ?: continue
      if (meta.second <= 0L) continue
      items.add(
        MigrationVerifiedItem(
          itemKey = loc.itemKey,
          category = loc.category,
          relativePath = loc.relativePath,
          displayName = meta.first.ifBlank { loc.relativePath },
          bytes = meta.second,
          sourceSafUri = loc.safDocumentUri,
          sourceTarget = loc.target,
          destinationTarget = destinationTarget,
        ),
      )
    }

    return items
  }

  private suspend fun copyAndVerifyMigrationItem(
    item: MigrationVerifiedItem,
    destinationTarget: StorageTarget,
    mimeType: String,
    onProgress: (Long) -> Unit,
  ): Result<MigrationVerifiedItem> = runCatching {
    val isPdf = item.relativePath.endsWith(".pdf", ignoreCase = true)
    val expectedSize = item.bytes
    if (expectedSize <= 0L) throw IOException("حجم الملف المصدر غير صالح")

    val inputOpener: () -> InputStream = {
      val local = item.sourceFile
      if (local != null) {
        FileInputStream(local)
      } else {
        val uri = Uri.parse(item.sourceSafUri!!)
        appContext.contentResolver.openInputStream(uri)
          ?: throw StorageUnavailableException("تعذر فتح الملف من الذاكرة المصدر")
      }
    }

    when (destinationTarget.kind) {
      StorageTargetKind.INTERNAL, StorageTargetKind.SD_APP -> {
        val destRoot = localCategoryDirOrNull(destinationTarget, item.category)
          ?: throw StorageUnavailableException("غير متاح – وصّل الذاكرة أو اختر المجلد من جديد")
        val destFile = File(destRoot, item.relativePath.trimStart('/'))
        destFile.parentFile?.mkdirs()
        val part = File(destFile.parentFile, "${destFile.name}.migpart")
        if (part.exists()) part.delete()

        val localSource = item.sourceFile
        var copied = 0L
        var lastReportMs = 0L
        try {
          if (localSource != null) {
            FileInputStream(localSource).channel.use { inCh ->
              FileOutputStream(part).use { fos ->
                fos.channel.use { outCh ->
                  val chunkBytes = 2L * 1024L * 1024L
                  while (copied < expectedSize) {
                    if (migrationCancelRequested) throw CancellationException("تم إلغاء النقل")
                    coroutineContext.ensureActive()
                    val transferred = inCh.transferTo(copied, minOf(chunkBytes, expectedSize - copied), outCh)
                    if (transferred <= 0L) break
                    copied += transferred
                    val now = System.currentTimeMillis()
                    if (now - lastReportMs >= 250L) {
                      lastReportMs = now
                      onProgress(copied)
                    }
                  }
                  outCh.force(false)
                }
                runCatching { fos.fd.sync() }
              }
            }
          } else {
            inputOpener().use { inp ->
              FileOutputStream(part).use { out ->
                val buf = ByteArray(512 * 1024)
                while (true) {
                  if (migrationCancelRequested) throw CancellationException("تم إلغاء النقل")
                  coroutineContext.ensureActive()
                  val r = inp.read(buf)
                  if (r <= 0) break
                  out.write(buf, 0, r)
                  copied += r
                  val now = System.currentTimeMillis()
                  if (now - lastReportMs >= 250L) {
                    lastReportMs = now
                    onProgress(copied)
                  }
                }
                out.flush()
                runCatching { out.fd.sync() }
              }
            }
          }
          onProgress(copied)
        } catch (e: Throwable) {
          part.delete()
          throw e
        }

        val ok = verifyCopiedFileIntegrity(
          expectedSize = expectedSize,
          actualSize = part.length(),
          isPdf = isPdf,
          hasPdfMagicHeader = !isPdf || hasPdfHeader(part),
        )
        if (!ok) {
          part.delete()
          throw IOException("فشل التحقق من سلامة الملف بعد النسخ (${item.displayName})")
        }
        if (destFile.exists()) destFile.delete()
        if (!part.renameTo(destFile)) {
          part.copyTo(destFile, overwrite = true)
          part.delete()
        }
        item.copy(destinationSafUri = null)
      }

      StorageTargetKind.SAF_TREE -> {
        val treeUri = Uri.parse(destinationTarget.pathOrUri)
        val docUri = writeStreamToSafTarget(
          treeUri = treeUri,
          category = item.category,
          relativePath = item.relativePath.trimStart('/'),
          mimeType = mimeType,
          expectedBytes = expectedSize,
          inputProvider = inputOpener,
          onProgress = { copied, _ ->
            if (migrationCancelRequested) throw CancellationException("تم إلغاء النقل")
            onProgress(copied)
          },
        )
        val meta = queryDocumentMeta(docUri)
        val magicOk = !isPdf || hasSafPdfMagicHeader(docUri)
        val ok = verifyCopiedFileIntegrity(
          expectedSize = expectedSize,
          actualSize = meta?.second ?: -1L,
          isPdf = isPdf,
          hasPdfMagicHeader = magicOk,
        )
        if (!ok) {
          runCatching { DocumentsContract.deleteDocument(appContext.contentResolver, docUri) }
          throw IOException("فشل التحقق من سلامة الملف بعد النسخ (${item.displayName})")
        }
        item.copy(destinationSafUri = docUri.toString())
      }
    }
  }

  // ------------------------------------------------------------------
  // Internal SAF & Filesystem Helpers
  // ------------------------------------------------------------------

  private fun hasPdfHeader(file: File): Boolean {
    if (!file.exists() || !file.isFile || file.length() < 5L) return false
    return runCatching {
      FileInputStream(file).use { input ->
        val buf = ByteArray(5)
        input.read(buf) == 5 &&
          buf[0] == '%'.code.toByte() &&
          buf[1] == 'P'.code.toByte() &&
          buf[2] == 'D'.code.toByte() &&
          buf[3] == 'F'.code.toByte() &&
          buf[4] == '-'.code.toByte()
      }
    }.getOrDefault(false)
  }

  private fun testLocalDirWritable(dir: File): Boolean {
    return runCatching {
      if (!dir.exists() && !dir.mkdirs()) return@runCatching false
      if (!dir.isDirectory) return@runCatching false
      val probe = File(dir, ".qabasat_write_probe")
      FileOutputStream(probe).use { it.write(1) }
      probe.delete()
      true
    }.getOrDefault(false)
  }

  private fun queryLocalFreeBytes(dir: File): Long {
    return runCatching {
      val stat = StatFs(dir.absolutePath)
      if (stat.totalBytes <= 0L) -1L else stat.availableBytes
    }.getOrDefault(-1L)
  }

  private fun querySafFreeBytes(treeUri: Uri, folderUri: Uri): Long {
    // 1) Try statvfs via ParcelFileDescriptor (works reliably for mounted USB/SD/emulated volumes on API 21+)
    val statVfsFree = runCatching {
      appContext.contentResolver.openFileDescriptor(folderUri, "r")?.use { pfd ->
        val st = Os.fstatvfs(pfd.fileDescriptor)
        val avail = st.f_bavail * st.f_frsize
        if (avail > 0L) avail else -1L
      }
    }.getOrNull()
    if (statVfsFree != null && statVfsFree > 0L) return statVfsFree

    // 2) Fallback: query Roots URI for COLUMN_AVAILABLE_BYTES if authority matches
    return runCatching {
      val rootsUri = DocumentsContract.buildRootsUri(treeUri.authority)
      val treeDocId = DocumentsContract.getTreeDocumentId(treeUri)
      appContext.contentResolver.query(
        rootsUri,
        arrayOf(
          DocumentsContract.Root.COLUMN_DOCUMENT_ID,
          DocumentsContract.Root.COLUMN_AVAILABLE_BYTES,
        ),
        null,
        null,
        null,
      )?.use { cursor ->
        while (cursor.moveToNext()) {
          val rootDocId = cursor.getString(0)
          val bytes = if (!cursor.isNull(1)) cursor.getLong(1) else -1L
          if (bytes >= 0L && (treeDocId.startsWith(rootDocId.orEmpty()) || rootDocId == treeDocId)) {
            return@use bytes
          }
        }
        -1L
      } ?: -1L
    }.getOrDefault(-1L)
  }

  private fun testSafFolderWritable(treeUri: Uri, folderUri: Uri): Boolean {
    return runCatching {
      val cr = appContext.contentResolver
      // Verify .nomedia or create/delete tiny probe
      val probeName = ".qabasat_write_probe"
      findSafChild(treeUri, folderUri, probeName)?.let { existing ->
        runCatching { DocumentsContract.deleteDocument(cr, existing.uri) }
      }
      val probeUri = DocumentsContract.createDocument(cr, folderUri, "application/octet-stream", probeName)
        ?: return@runCatching false
      runCatching { DocumentsContract.deleteDocument(cr, probeUri) }
      true
    }.getOrDefault(false)
  }

  data class SafChildEntry(
    val uri: Uri,
    val name: String,
    val isDirectory: Boolean,
    val sizeBytes: Long,
  )

  private fun listSafChildren(treeUri: Uri, parentDocUri: Uri): List<SafChildEntry> {
    val parentId = DocumentsContract.getDocumentId(parentDocUri)
    val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentId)
    val projection = arrayOf(
      DocumentsContract.Document.COLUMN_DOCUMENT_ID,
      DocumentsContract.Document.COLUMN_DISPLAY_NAME,
      DocumentsContract.Document.COLUMN_MIME_TYPE,
      DocumentsContract.Document.COLUMN_SIZE,
    )
    val out = ArrayList<SafChildEntry>()
    runCatching {
      appContext.contentResolver.query(childrenUri, projection, null, null, null)?.use { c ->
        while (c.moveToNext()) {
          val docId = c.getString(0) ?: continue
          val name = c.getString(1) ?: ""
          val mime = c.getString(2) ?: ""
          val size = if (!c.isNull(3)) c.getLong(3) else 0L
          val uri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
          out.add(
            SafChildEntry(
              uri = uri,
              name = name,
              isDirectory = mime == DocumentsContract.Document.MIME_TYPE_DIR,
              sizeBytes = size,
            ),
          )
        }
      }
    }
    return out
  }

  private fun findSafChild(treeUri: Uri, parentDocUri: Uri, name: String): SafChildEntry? {
    return listSafChildren(treeUri, parentDocUri).firstOrNull { it.name == name }
  }

  private fun queryDocumentMeta(docUri: Uri): Pair<String, Long>? = runCatching {
    appContext.contentResolver.query(
      docUri,
      arrayOf(
        DocumentsContract.Document.COLUMN_DISPLAY_NAME,
        DocumentsContract.Document.COLUMN_SIZE,
      ),
      null,
      null,
      null,
    )?.use { c ->
      if (c.moveToFirst()) {
        val name = c.getString(0) ?: ""
        val size = if (!c.isNull(1)) c.getLong(1) else 0L
        name to size
      } else {
        null
      }
    }
  }.getOrNull()

  private fun ensureSafQabasatRoot(treeUri: Uri): Uri? {
    val cr = appContext.contentResolver
    val rootDocId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull() ?: return null
    val rootDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, rootDocId)
    val rootName = queryDocumentMeta(rootDocUri)?.first
    val qabasatUri = if (rootName.equals(ROOT_FOLDER_NAME, ignoreCase = true)) {
      rootDocUri
    } else {
      val existing = findSafChild(treeUri, rootDocUri, ROOT_FOLDER_NAME)
      if (existing != null && existing.isDirectory) {
        existing.uri
      } else {
        runCatching {
          DocumentsContract.createDocument(
            cr,
            rootDocUri,
            DocumentsContract.Document.MIME_TYPE_DIR,
            ROOT_FOLDER_NAME,
          )
        }.getOrNull()
      }
    } ?: return null

    // Create .nomedia once inside Qabasat folder so system media scanners don't index reciter MP3s
    runCatching {
      if (findSafChild(treeUri, qabasatUri, NOMEDIA_FILE_NAME) == null) {
        DocumentsContract.createDocument(cr, qabasatUri, "application/octet-stream", NOMEDIA_FILE_NAME)
      }
    }
    return qabasatUri
  }

  private fun ensureSafChildFolder(treeUri: Uri, parentUri: Uri, name: String): Uri? {
    val existing = findSafChild(treeUri, parentUri, name)
    if (existing != null && existing.isDirectory) return existing.uri
    return runCatching {
      DocumentsContract.createDocument(
        appContext.contentResolver,
        parentUri,
        DocumentsContract.Document.MIME_TYPE_DIR,
        name,
      )
    }.getOrNull()
  }

  private fun findSafCategoryFolder(treeUri: Uri, category: StorageCategory): Uri? {
    val rootDocId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull() ?: return null
    val rootDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, rootDocId)
    val rootName = queryDocumentMeta(rootDocUri)?.first
    val qabasatUri = if (rootName.equals(ROOT_FOLDER_NAME, ignoreCase = true)) {
      rootDocUri
    } else {
      findSafChild(treeUri, rootDocUri, ROOT_FOLDER_NAME)?.takeIf { it.isDirectory }?.uri ?: return null
    }
    return findSafChild(treeUri, qabasatUri, category.subDirName)?.takeIf { it.isDirectory }?.uri
  }

  private fun findSafFolderByRelativePath(
    treeUri: Uri,
    category: StorageCategory,
    relativeDir: String,
  ): Uri? {
    var current = findSafCategoryFolder(treeUri, category) ?: return null
    val segments = relativeDir.trim('/').split('/').filter { it.isNotEmpty() }
    for (seg in segments) {
      val next = findSafChild(treeUri, current, seg)?.takeIf { it.isDirectory } ?: return null
      current = next.uri
    }
    return current
  }

  private fun findSafFileByRelativePath(
    treeUri: Uri,
    category: StorageCategory,
    relativePath: String,
  ): Triple<Uri, String, Long>? {
    var current = findSafCategoryFolder(treeUri, category) ?: return null
    val segments = relativePath.trim('/').split('/').filter { it.isNotEmpty() }
    if (segments.isEmpty()) return null
    for (i in 0 until segments.lastIndex) {
      val next = findSafChild(treeUri, current, segments[i])?.takeIf { it.isDirectory } ?: return null
      current = next.uri
    }
    val entry = findSafChild(treeUri, current, segments.last())?.takeIf { !it.isDirectory } ?: return null
    return Triple(entry.uri, entry.name, entry.sizeBytes)
  }

  private suspend fun writeStreamToSafTarget(
    treeUri: Uri,
    category: StorageCategory,
    relativePath: String,
    mimeType: String,
    expectedBytes: Long,
    inputProvider: () -> InputStream,
    onProgress: ((Long, Long) -> Unit)?,
  ): Uri {
    val cr = appContext.contentResolver
    val qabasatRoot = ensureSafQabasatRoot(treeUri)
      ?: throw StorageUnavailableException("غير متاح – وصّل الذاكرة أو اختر المجلد من جديد")
    var parentUri = ensureSafChildFolder(treeUri, qabasatRoot, category.subDirName)
      ?: throw StorageUnavailableException("تعذر إنشاء مجلد الفئة على الذاكرة الخارجية")

    val segments = relativePath.trim('/').split('/').filter { it.isNotEmpty() }
    if (segments.isEmpty()) throw IOException("مسار ملف غير صالح")
    for (i in 0 until segments.lastIndex) {
      parentUri = ensureSafChildFolder(treeUri, parentUri, segments[i])
        ?: throw StorageUnavailableException("تعذر إنشاء مجلد فرعي على الذاكرة الخارجية")
    }

    val fileName = segments.last()
    val tmpName = "$fileName.part"
    findSafChild(treeUri, parentUri, tmpName)?.let {
      runCatching { DocumentsContract.deleteDocument(cr, it.uri) }
    }

    val tmpUri = DocumentsContract.createDocument(cr, parentUri, mimeType, tmpName)
      ?: throw StorageUnavailableException("تعذر إنشاء الملف في المجلد المختار")

    var copied = 0L
    var lastReportMs = 0L
    try {
      inputProvider().use { inp ->
        (cr.openOutputStream(tmpUri, "wt")
          ?: throw StorageUnavailableException("تعذر الكتابة إلى المجلد المختار")).use { out ->
          val buf = ByteArray(512 * 1024)
          while (true) {
            coroutineContext.ensureActive()
            val r = inp.read(buf)
            if (r <= 0) break
            out.write(buf, 0, r)
            copied += r
            val now = System.currentTimeMillis()
            if (onProgress != null && now - lastReportMs >= 250L) {
              lastReportMs = now
              onProgress.invoke(copied, expectedBytes)
            }
          }
          out.flush()
        }
      }
      onProgress?.invoke(copied, expectedBytes)
      if (expectedBytes > 0L && copied != expectedBytes) {
        throw IOException("حجم الملف المنقول غير مكتمل")
      }
      // Remove previous final file with same name if present, then rename .part -> final
      findSafChild(treeUri, parentUri, fileName)?.let { existing ->
        runCatching { DocumentsContract.deleteDocument(cr, existing.uri) }
      }
      val renamedUri = runCatching {
        DocumentsContract.renameDocument(cr, tmpUri, fileName)
      }.getOrNull()
      if (renamedUri != null) {
        return renamedUri
      }
      // Some SAF document providers forbid renameDocument; fall back to direct create+stream
      runCatching { DocumentsContract.deleteDocument(cr, tmpUri) }
      val directUri = DocumentsContract.createDocument(cr, parentUri, mimeType, fileName)
        ?: throw StorageUnavailableException("تعذر حفظ الملف النهائي في المجلد المختار")
      var copiedDirect = 0L
      inputProvider().use { inp ->
        (cr.openOutputStream(directUri, "wt")
          ?: throw StorageUnavailableException("تعذر الكتابة إلى المجلد المختار")).use { out ->
          val buf = ByteArray(512 * 1024)
          while (true) {
            coroutineContext.ensureActive()
            val r = inp.read(buf)
            if (r <= 0) break
            out.write(buf, 0, r)
            copiedDirect += r
          }
          out.flush()
        }
      }
      if (expectedBytes > 0L && copiedDirect != expectedBytes) {
        runCatching { DocumentsContract.deleteDocument(cr, directUri) }
        throw IOException("حجم الملف المنقول غير مكتمل")
      }
      return directUri
    } catch (e: Throwable) {
      runCatching { DocumentsContract.deleteDocument(cr, tmpUri) }
      throw e
    }
  }
}
