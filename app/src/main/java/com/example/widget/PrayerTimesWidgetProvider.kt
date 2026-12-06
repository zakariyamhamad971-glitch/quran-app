package com.example.widget

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.util.SizeF
import android.view.View
import android.widget.RemoteViews
import com.example.MainActivity
import com.example.R
import com.example.StartupStabilityManager
import com.example.data.integrity.VerifiedDiskCache
import com.example.data.pdf.PdfManifestParser
import com.example.data.pdf.PdfMushafEntry
import com.example.data.prayer.PrayerTimesRepository
import com.example.data.prayer.PrayerType
import com.example.data.prefs.ReaderPreferences
import com.example.data.quran.ChaptersResponse
import com.example.data.quran.QuranApiClient
import com.example.data.quran.SurahMeta
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.io.File

object PrayerWidgetUpdater {
  private const val WIDGET_BOUNDARY_REFRESH_RC = 7890
  private const val RC_OPEN_PRAYERS = 9501
  private const val RC_OPEN_LAST_READ = 9502
  private const val RC_OPEN_START_READING = 9503

  const val ACTION_WIDGET_BOUNDARY_REFRESH = "com.example.widget.ACTION_WIDGET_BOUNDARY_REFRESH"
  const val ACTION_WIDGET_OPEN_PRAYERS = "com.example.widget.ACTION_WIDGET_OPEN_PRAYERS"
  const val ACTION_WIDGET_OPEN_READER = "com.example.widget.ACTION_WIDGET_OPEN_READER"

  const val EXTRA_WIDGET_DESTINATION = "extra_widget_destination"
  const val EXTRA_WIDGET_MUSHAF_IS_PDF = "extra_widget_mushaf_is_pdf"
  const val EXTRA_WIDGET_MUSHAF_ID = "extra_widget_mushaf_id"
  const val EXTRA_WIDGET_PAGE_INDEX = "extra_widget_page_index"

  const val DEST_HOME_PRAYERS = "home_prayers"
  const val DEST_OPEN_READER = "open_reader"

  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

  fun hasActiveWidgets(context: Context): Boolean {
    return runCatching {
      val appCtx = context.applicationContext
      val mgr = AppWidgetManager.getInstance(appCtx) ?: return@runCatching false
      val ids = mgr.getAppWidgetIds(ComponentName(appCtx, PrayerTimesWidgetProvider::class.java))
      ids != null && ids.isNotEmpty()
    }.getOrDefault(false)
  }

  fun requestRefresh(context: Context) {
    val appCtx = context.applicationContext
    if (!hasActiveWidgets(appCtx)) {
      cancelInexactBoundaryAlarm(appCtx)
      return
    }
    scope.launch {
      runCatching {
        refreshAllWidgetsSuspend(appCtx)
      }.onFailure { t ->
        if (t is CancellationException) throw t
        runCatching { StartupStabilityManager.recordCrash(appCtx, "widget_refresh", t) }
      }
    }
  }

  internal suspend fun refreshAllWidgetsSuspend(
    context: Context,
    targetWidgetIds: IntArray? = null,
  ) {
    val appCtx = context.applicationContext
    val mgr = AppWidgetManager.getInstance(appCtx) ?: return
    val ids = targetWidgetIds?.takeIf { it.isNotEmpty() }
      ?: mgr.getAppWidgetIds(ComponentName(appCtx, PrayerTimesWidgetProvider::class.java))
    if (ids == null || ids.isEmpty()) {
      cancelInexactBoundaryAlarm(appCtx)
      return
    }

    val prefs = ReaderPreferences(appCtx)
    val prayerPrefs = prefs.readPrayerPreferencesOnce()
    val readerState = prefs.stateFlow.first()
    val pdfManifest = readCachedManifestSafely(appCtx)
    val localPdfIds = scanLocalPdfIdsSafely(appCtx)
    val surahs = readCachedSurahsSafely(appCtx)

    val nowMs = System.currentTimeMillis()
    val prayerState = PrayerWidgetStateResolver.resolvePrayerState(
      prayerPrefs = prayerPrefs,
      nowEpochMs = nowMs,
      repository = PrayerTimesRepository(),
    )
    val lastReadState = PrayerWidgetStateResolver.resolveLastReadState(
      readerState = readerState,
      pdfManifest = pdfManifest,
      localPdfIds = localPdfIds,
      surahs = surahs,
    )

    if (!prayerPrefs.adhanSettings.persistentCountdownEnabled &&
      prayerState is PrayerWidgetPrayerState.Ready
    ) {
      scheduleInexactBoundaryAlarm(appCtx, prayerState.targetEpochMs + 1_000L)
    } else {
      cancelInexactBoundaryAlarm(appCtx)
    }

    for (appWidgetId in ids) {
      runCatching {
        val options = mgr.getAppWidgetOptions(appWidgetId) ?: Bundle.EMPTY
        val remoteViews = buildResponsiveRemoteViews(
          context = appCtx,
          options = options,
          prayerState = prayerState,
          lastReadState = lastReadState,
        )
        mgr.updateAppWidget(appWidgetId, remoteViews)
      }
    }
  }

  internal fun scheduleInexactBoundaryAlarm(context: Context, triggerMs: Long) {
    runCatching {
      if (triggerMs <= System.currentTimeMillis()) return
      val am = context.getSystemService(AlarmManager::class.java) ?: return
      val pi = buildBoundaryPendingIntent(context, create = true) ?: return
      // Condition: never use exact alarms for the widget; always use inexact setAndAllowWhileIdle.
      am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerMs, pi)
    }
  }

  internal fun cancelInexactBoundaryAlarm(context: Context) {
    runCatching {
      val am = context.getSystemService(AlarmManager::class.java) ?: return
      val existing = buildBoundaryPendingIntent(context, create = false) ?: return
      am.cancel(existing)
      existing.cancel()
    }
  }

  private fun buildBoundaryPendingIntent(context: Context, create: Boolean): PendingIntent? {
    val intent = Intent(context, PrayerTimesWidgetProvider::class.java).apply {
      action = ACTION_WIDGET_BOUNDARY_REFRESH
    }
    val flags = if (create) {
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    } else {
      PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
    }
    return PendingIntent.getBroadcast(context, WIDGET_BOUNDARY_REFRESH_RC, intent, flags)
  }

  private fun buildResponsiveRemoteViews(
    context: Context,
    options: Bundle,
    prayerState: PrayerWidgetPrayerState,
    lastReadState: PrayerWidgetLastReadState,
  ): RemoteViews {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
      @Suppress("DEPRECATION")
      val sizes: ArrayList<SizeF>? = options.getParcelableArrayList(AppWidgetManager.OPTION_APPWIDGET_SIZES)
      if (!sizes.isNullOrEmpty()) {
        val mapping = LinkedHashMap<SizeF, RemoteViews>(sizes.size)
        for (size in sizes) {
          mapping[size] = buildRemoteViewsForBounds(
            context = context,
            minWidthDp = size.width.toInt(),
            minHeightDp = size.height.toInt(),
            prayerState = prayerState,
            lastReadState = lastReadState,
          )
        }
        return RemoteViews(mapping)
      }
    }
    val minW = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 250)
    val minH = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 120)
    return buildRemoteViewsForBounds(
      context = context,
      minWidthDp = minW,
      minHeightDp = minH,
      prayerState = prayerState,
      lastReadState = lastReadState,
    )
  }

  private fun buildRemoteViewsForBounds(
    context: Context,
    minWidthDp: Int,
    minHeightDp: Int,
    prayerState: PrayerWidgetPrayerState,
    lastReadState: PrayerWidgetLastReadState,
  ): RemoteViews {
    val (sizeClass, showGregorian) = PrayerWidgetStateResolver.classifyWidgetSize(minWidthDp, minHeightDp)
    val prayersPi = buildOpenPrayersPendingIntent(context)
    val lastReadPi = buildLastReadPendingIntent(context, lastReadState)

    val layoutId = if (sizeClass == PrayerWidgetSizeClass.SMALL) {
      R.layout.widget_prayer_small
    } else {
      R.layout.widget_prayer_medium
    }

    return RemoteViews(context.packageName, layoutId).apply {
      setOnClickPendingIntent(R.id.widget_prayer_section, prayersPi)

      when (prayerState) {
        is PrayerWidgetPrayerState.Ready -> {
          setViewVisibility(R.id.widget_prayer_ready_group, View.VISIBLE)
          setViewVisibility(R.id.widget_prayer_missing_group, View.GONE)

          setTextViewText(R.id.widget_next_label, prayerState.nextLabel)
          setTextViewText(R.id.widget_prayer_name, prayerState.prayerName)
          setTextViewText(R.id.widget_prayer_time, prayerState.timeText)

          val elapsedBase = SystemClock.elapsedRealtime() + prayerState.remainingMs.coerceAtLeast(0L)
          setChronometer(R.id.widget_countdown_chrono, elapsedBase, "متبقي %s", true)
          if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            setChronometerCountDown(R.id.widget_countdown_chrono, true)
          }

          val iconRes = when (prayerState.prayerType) {
            PrayerType.FAJR -> R.drawable.ic_prayer_dawn
            PrayerType.SUNRISE, PrayerType.DHUHR, PrayerType.ASR -> R.drawable.ic_prayer_sun
            PrayerType.MAGHRIB -> R.drawable.ic_prayer_sunset
            PrayerType.ISHA -> R.drawable.ic_prayer_moon
          }
          setImageViewResource(R.id.widget_prayer_icon, iconRes)

          if (sizeClass == PrayerWidgetSizeClass.MEDIUM) {
            setViewVisibility(R.id.widget_dates_row, View.VISIBLE)
            setTextViewText(R.id.widget_hijri_date, prayerState.hijriDateText)
            if (showGregorian && prayerState.gregorianDateText.isNotBlank()) {
              setViewVisibility(R.id.widget_gregorian_date, View.VISIBLE)
              setTextViewText(R.id.widget_gregorian_date, prayerState.gregorianDateText)
            } else {
              setViewVisibility(R.id.widget_gregorian_date, View.GONE)
            }
          }
        }

        is PrayerWidgetPrayerState.MissingLocation -> {
          setViewVisibility(R.id.widget_prayer_ready_group, View.GONE)
          setViewVisibility(R.id.widget_prayer_missing_group, View.VISIBLE)
          setTextViewText(R.id.widget_missing_location_text, prayerState.message)
          if (sizeClass == PrayerWidgetSizeClass.MEDIUM) {
            setViewVisibility(R.id.widget_dates_row, View.GONE)
          }
        }
      }

      if (sizeClass == PrayerWidgetSizeClass.MEDIUM) {
        setOnClickPendingIntent(R.id.widget_last_read_section, lastReadPi)
        when (lastReadState) {
          is PrayerWidgetLastReadState.Resume -> {
            setTextViewText(R.id.widget_last_read_title, lastReadState.mushafName)
            setTextViewText(R.id.widget_last_read_subtitle, lastReadState.subtitle)
            setViewVisibility(R.id.widget_last_read_subtitle, View.VISIBLE)
          }
          is PrayerWidgetLastReadState.StartReading -> {
            setTextViewText(R.id.widget_last_read_title, lastReadState.label)
            setViewVisibility(R.id.widget_last_read_subtitle, View.GONE)
          }
        }
      }
    }
  }

  private fun buildOpenPrayersPendingIntent(context: Context): PendingIntent {
    val intent = Intent(context, MainActivity::class.java).apply {
      action = ACTION_WIDGET_OPEN_PRAYERS
      putExtra(EXTRA_WIDGET_DESTINATION, DEST_HOME_PRAYERS)
      flags = Intent.FLAG_ACTIVITY_NEW_TASK or
        Intent.FLAG_ACTIVITY_SINGLE_TOP or
        Intent.FLAG_ACTIVITY_CLEAR_TOP
    }
    return PendingIntent.getActivity(
      context,
      RC_OPEN_PRAYERS,
      intent,
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
  }

  private fun buildLastReadPendingIntent(
    context: Context,
    lastReadState: PrayerWidgetLastReadState,
  ): PendingIntent {
    return when (lastReadState) {
      is PrayerWidgetLastReadState.Resume -> {
        val intent = Intent(context, MainActivity::class.java).apply {
          action = ACTION_WIDGET_OPEN_READER
          putExtra(EXTRA_WIDGET_DESTINATION, DEST_OPEN_READER)
          putExtra(EXTRA_WIDGET_MUSHAF_IS_PDF, lastReadState.isPdf)
          putExtra(EXTRA_WIDGET_MUSHAF_ID, lastReadState.mushafId)
          putExtra(EXTRA_WIDGET_PAGE_INDEX, lastReadState.pageIndex)
          flags = Intent.FLAG_ACTIVITY_NEW_TASK or
            Intent.FLAG_ACTIVITY_SINGLE_TOP or
            Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        PendingIntent.getActivity(
          context,
          RC_OPEN_LAST_READ,
          intent,
          PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
      }

      is PrayerWidgetLastReadState.StartReading -> {
        val intent = Intent(context, MainActivity::class.java).apply {
          action = ACTION_WIDGET_OPEN_PRAYERS
          putExtra(EXTRA_WIDGET_DESTINATION, DEST_HOME_PRAYERS)
          flags = Intent.FLAG_ACTIVITY_NEW_TASK or
            Intent.FLAG_ACTIVITY_SINGLE_TOP or
            Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        PendingIntent.getActivity(
          context,
          RC_OPEN_START_READING,
          intent,
          PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
      }
    }
  }

  private fun readCachedManifestSafely(context: Context): List<PdfMushafEntry> {
    return runCatching {
      val manifestFile = File(File(context.filesDir, "pdf_mushafs"), "manifest.json")
      if (!manifestFile.exists() || manifestFile.length() == 0L) return@runCatching emptyList()
      PdfManifestParser.parseManifestJson(manifestFile.readText())
    }.getOrDefault(emptyList())
  }

  private fun scanLocalPdfIdsSafely(context: Context): Set<String> {
    return runCatching {
      val ids = HashSet<String>()
      val dirs = ArrayList<File>().apply {
        add(File(context.filesDir, "pdf_mushafs"))
        add(File(context.cacheDir, "pdf_mushafs"))
      }
      val mgr = com.example.data.storage.StorageLocationManager.getInstance(context)
      mgr.detectRemovableSdVolumes().forEach { vol ->
        dirs.add(File(File(vol.rootDirPath), com.example.data.storage.StorageCategory.PDF_MUSHAFS.subDirName))
      }
      for (dir in dirs) {
        dir.listFiles()?.forEach { f ->
          if (f.isFile && f.name.endsWith(".pdf") && PdfManifestParser.hasPdfMagicHeader(f)) {
            ids += f.name.removeSuffix(".pdf")
          }
        }
      }
      val st = mgr.state.value
      val unavailable = st.unavailableItemsByCategory[com.example.data.storage.StorageCategory.PDF_MUSHAFS].orEmpty()
      for ((key, loc) in st.itemLocations) {
        if (loc.category == com.example.data.storage.StorageCategory.PDF_MUSHAFS &&
          loc.target.kind == com.example.data.storage.StorageTargetKind.SAF_TREE &&
          !unavailable.contains(key)
        ) {
          ids += key.removePrefix("${com.example.data.storage.StorageCategory.PDF_MUSHAFS.key}:")
        }
      }
      ids
    }.getOrDefault(emptySet())
  }

  private suspend fun readCachedSurahsSafely(context: Context): List<SurahMeta> {
    return runCatching {
      val bytes = VerifiedDiskCache(context).readVerifiedBytes("api/chapters_ar.json")
        ?: return@runCatching emptyList()
      val adapter = QuranApiClient.moshi.adapter(ChaptersResponse::class.java)
      val parsed = adapter.fromJson(bytes.decodeToString()) ?: return@runCatching emptyList()
      parsed.chapters.map { dto ->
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
    }.getOrDefault(emptyList())
  }
}

class PrayerTimesWidgetProvider : AppWidgetProvider() {

  override fun onReceive(context: Context, intent: Intent) {
    runCatching {
      super.onReceive(context, intent)
      if (intent.action == PrayerWidgetUpdater.ACTION_WIDGET_BOUNDARY_REFRESH) {
        val pendingResult = goAsync()
        val appCtx = context.applicationContext
        CoroutineScope(Dispatchers.IO).launch {
          try {
            PrayerWidgetUpdater.refreshAllWidgetsSuspend(appCtx)
          } catch (e: CancellationException) {
            throw e
          } catch (t: Throwable) {
            runCatching { StartupStabilityManager.recordCrash(appCtx, "widget_boundary", t) }
          } finally {
            pendingResult.finish()
          }
        }
      }
    }
  }

  override fun onUpdate(
    context: Context,
    appWidgetManager: AppWidgetManager,
    appWidgetIds: IntArray,
  ) {
    runCatching {
      val pendingResult = goAsync()
      val appCtx = context.applicationContext
      CoroutineScope(Dispatchers.IO).launch {
        try {
          PrayerWidgetUpdater.refreshAllWidgetsSuspend(appCtx, appWidgetIds)
        } catch (e: CancellationException) {
          throw e
        } catch (t: Throwable) {
          runCatching { StartupStabilityManager.recordCrash(appCtx, "widget_update", t) }
        } finally {
          pendingResult.finish()
        }
      }
    }
  }

  override fun onAppWidgetOptionsChanged(
    context: Context,
    appWidgetManager: AppWidgetManager,
    appWidgetId: Int,
    newOptions: Bundle,
  ) {
    runCatching {
      val pendingResult = goAsync()
      val appCtx = context.applicationContext
      CoroutineScope(Dispatchers.IO).launch {
        try {
          PrayerWidgetUpdater.refreshAllWidgetsSuspend(appCtx, intArrayOf(appWidgetId))
        } catch (e: CancellationException) {
          throw e
        } catch (t: Throwable) {
          runCatching { StartupStabilityManager.recordCrash(appCtx, "widget_resize", t) }
        } finally {
          pendingResult.finish()
        }
      }
    }
  }

  override fun onEnabled(context: Context) {
    runCatching {
      PrayerWidgetUpdater.requestRefresh(context.applicationContext)
    }
  }

  override fun onDisabled(context: Context) {
    runCatching {
      PrayerWidgetUpdater.cancelInexactBoundaryAlarm(context.applicationContext)
    }
  }
}
