package com.example

import android.app.ActivityManager
import android.app.Application
import android.content.Context
import android.os.Build
import android.os.Process
import androidx.annotation.VisibleForTesting
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter

object StartupStabilityManager {
  const val STAGE_APPLICATION = "application"
  const val STAGE_DATASTORE = "datastore"
  const val STAGE_REPOSITORY = "repository"
  const val STAGE_UI = "ui"

  const val CRASH_FILE_NAME = "crash_last.txt"
  private const val PREFS_NAME = "qabasat_startup_stability"
  private const val KEY_STARTUP_STAGE = "startup_stage"
  private const val KEY_STARTUP_IN_PROGRESS = "startup_in_progress"
  private const val KEY_CONSECUTIVE_CRASHES = "consecutive_startup_crashes"
  private const val KEY_CRASH_PENDING = "crash_report_pending"
  private const val KEY_CLEAR_DERIVED_PREFS = "clear_derived_prefs_pending"

  @Volatile
  private var currentStageVolatile: String = STAGE_APPLICATION

  private fun prefs(context: Context) =
    context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

  fun isCrashReportProcess(context: Context): Boolean {
    val processName = resolveCurrentProcessName(context) ?: return false
    return processName.endsWith(":crash")
  }

  private fun resolveCurrentProcessName(context: Context): String? {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
      val name = Application.getProcessName()
      if (!name.isNullOrBlank()) return name
    }
    val cmdline = runCatching {
      File("/proc/self/cmdline").readText(Charsets.UTF_8).trim('\u0000', ' ', '\n')
    }.getOrNull()
    if (!cmdline.isNullOrBlank()) return cmdline
    val myPid = Process.myPid()
    val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
    return am?.runningAppProcesses?.firstOrNull { it.pid == myPid }?.processName
  }

  fun onApplicationStart(context: Context): Boolean {
    if (isCrashReportProcess(context)) return false
    val sp = prefs(context)
    val prevInProgress = sp.getBoolean(KEY_STARTUP_IN_PROGRESS, false)
    val nextConsecutive = if (prevInProgress) {
      sp.getInt(KEY_CONSECUTIVE_CRASHES, 0) + 1
    } else {
      sp.getInt(KEY_CONSECUTIVE_CRASHES, 0)
    }

    currentStageVolatile = STAGE_APPLICATION
    val editor = sp.edit()
      .putBoolean(KEY_STARTUP_IN_PROGRESS, true)
      .putString(KEY_STARTUP_STAGE, STAGE_APPLICATION)
      .putInt(KEY_CONSECUTIVE_CRASHES, nextConsecutive)

    val triggeredRecovery = nextConsecutive >= 2
    if (triggeredRecovery) {
      editor.putBoolean(KEY_CLEAR_DERIVED_PREFS, true)
      editor.putInt(KEY_CONSECUTIVE_CRASHES, 0)
    }
    editor.commit()

    if (triggeredRecovery) {
      performSelectiveStartupRecovery(context)
    }
    return triggeredRecovery
  }

  fun setStage(context: Context, stage: String) {
    if (isCrashReportProcess(context)) return
    currentStageVolatile = stage
    runCatching {
      prefs(context).edit().putString(KEY_STARTUP_STAGE, stage).apply()
    }
  }

  fun getStage(context: Context): String {
    return runCatching {
      prefs(context).getString(KEY_STARTUP_STAGE, currentStageVolatile) ?: currentStageVolatile
    }.getOrDefault(currentStageVolatile)
  }

  fun markStartupComplete(context: Context) {
    if (isCrashReportProcess(context)) return
    currentStageVolatile = STAGE_UI
    runCatching {
      prefs(context).edit()
        .putString(KEY_STARTUP_STAGE, STAGE_UI)
        .putBoolean(KEY_STARTUP_IN_PROGRESS, false)
        .putInt(KEY_CONSECUTIVE_CRASHES, 0)
        .apply()
    }
  }

  fun consumePendingDerivedPrefsClear(context: Context): Boolean {
    val sp = prefs(context)
    val pending = sp.getBoolean(KEY_CLEAR_DERIVED_PREFS, false)
    if (pending) {
      sp.edit().putBoolean(KEY_CLEAR_DERIVED_PREFS, false).commit()
    }
    return pending
  }

  fun consumePendingCrashReport(context: Context): Boolean {
    val sp = prefs(context)
    val pending = sp.getBoolean(KEY_CRASH_PENDING, false)
    if (pending) {
      sp.edit().putBoolean(KEY_CRASH_PENDING, false).commit()
    }
    return pending
  }

  fun recordCrash(context: Context, threadName: String, throwable: Throwable): String {
    val stage = getStage(context)
    val consecutive = runCatching { prefs(context).getInt(KEY_CONSECUTIVE_CRASHES, 0) }.getOrDefault(0)
    val sw = StringWriter()
    val pw = PrintWriter(sw)
    throwable.printStackTrace(pw)
    val fullReport = buildString {
      appendLine("StartupStage: $stage")
      appendLine("Thread: $threadName")
      appendLine("ConsecutiveStartupCrashes: $consecutive")
      appendLine("TimestampMs: ${System.currentTimeMillis()}")
      appendLine("---")
      append(sw.toString())
    }

    runCatching {
      val crashFile = File(context.filesDir, CRASH_FILE_NAME)
      crashFile.writeText(fullReport, Charsets.UTF_8)
    }

    if (!isCrashReportProcess(context)) {
      runCatching {
        prefs(context).edit()
          .putBoolean(KEY_CRASH_PENDING, true)
          .putString(KEY_STARTUP_STAGE, stage)
          .commit()
      }
    }
    return fullReport
  }

  fun readLastCrashReport(context: Context): String? {
    return runCatching {
      val file = File(context.filesDir, CRASH_FILE_NAME)
      if (file.exists() && file.length() > 0L) file.readText(Charsets.UTF_8) else null
    }.getOrNull()
  }

  /**
   * Clears ONLY derived caches (bitmaps, thumbs, layout/API/catalog JSON caches) while strictly
   * preserving downloaded mushaf fonts/PDFs, audio files, custom adhan files, downloaded tafsirs,
   * and user bookmarks.
   */
  @VisibleForTesting
  internal fun performSelectiveStartupRecovery(context: Context) {
    runCatching {
      // 1. Clear temporary cacheDir (page bitmaps, PDF thumbnails, mp3quran JSON caches, temp PDFs)
      context.cacheDir?.listFiles()?.forEach { child ->
        child.deleteRecursively()
      }
    }

    runCatching {
      // 2. Clear derived VerifiedDiskCache API/index JSONs & hashes, keeping fonts/ intact
      val apiDir = File(context.filesDir, "qabasat_verified_cache/api")
      if (apiDir.exists()) {
        apiDir.deleteRecursively()
      }
    }

    runCatching {
      // 3. Clear derived catalog JSON caches (preserving downloaded tafsir surahs, PDFs, muezzin MP3s, custom_adhan)
      File(context.filesDir, "tafsir_editions/editions_catalog_cache.json").delete()
      File(context.filesDir, "pdf_mushafs/manifest.json").delete()
      File(context.filesDir, "pdf_mushafs/colors_guide.json").delete()
      File(context.filesDir, "muezzins/kiwifu_listing_v1.json").delete()
      File(context.filesDir, "muezzins/downloaded_meta_v1.json").delete()
    }
  }
}
