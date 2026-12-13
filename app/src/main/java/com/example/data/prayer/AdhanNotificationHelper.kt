package com.example.data.prayer

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.os.Build
import android.os.SystemClock
import android.text.SpannableString
import android.text.Spanned
import android.text.style.StyleSpan
import android.view.View
import android.widget.RemoteViews
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.ui.AdhanActivity

object AdhanNotificationHelper {
  const val CHANNEL_ADHAN_ALARM = "adhan_alarm_channel"
  const val CHANNEL_PRAYER_COUNTDOWN = "prayer_countdown_channel"
  const val CHANNEL_PRE_ADHAN = "prayer_pre_adhan_channel"
  const val CHANNEL_QABASAT_REMINDERS = "qabasat_reminders_channel"

  const val NOTIFICATION_ID_ADHAN_ALARM = 2001
  const val NOTIFICATION_ID_PRAYER_COUNTDOWN = 2002
  const val NOTIFICATION_ID_PRE_ADHAN = 2003
  const val NOTIFICATION_ID_IQAMA_ALARM = 2004
  const val NOTIFICATION_ID_KHATMA_REMINDER = 2010
  const val NOTIFICATION_ID_ADHKAR_MORNING = 2021
  const val NOTIFICATION_ID_ADHKAR_EVENING = 2022
  const val NOTIFICATION_ID_ADHKAR_AFTER_PRAYER = 2023

  const val EXTRA_PRAYER_KEY = "extra_prayer_key"
  const val EXTRA_DATE_KEY = "extra_date_key"
  const val EXTRA_PRAYER_TIME_TEXT = "extra_prayer_time_text"
  const val EXTRA_LOCATION_NAME = "extra_location_name"
  const val EXTRA_IS_TEST = "extra_is_test"
  const val EXTRA_IS_IQAMA = "extra_is_iqama"
  const val EXTRA_ADHKAR_REMINDER_KIND = "extra_adhkar_reminder_kind"
  private const val NOTIFICATION_ACCENT_COLOR = 0xFF0F6B50.toInt()

  fun ensureChannels(context: Context) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
    val nm = context.getSystemService(NotificationManager::class.java) ?: return

    val alarmChannel = NotificationChannel(
      CHANNEL_ADHAN_ALARM,
      "تنبيهات الأذان",
      NotificationManager.IMPORTANCE_HIGH,
    ).apply {
      description = "تنبيهات دخول وقت الصلاة مع شاشة الأذان"
      // Audio is managed cleanly by AdhanPlaybackService MediaPlayer so stopping works immediately.
      setSound(null, null)
      enableVibration(true)
      setBypassDnd(true)
      lockscreenVisibility = Notification.VISIBILITY_PUBLIC
    }

    val countdownChannel = NotificationChannel(
      CHANNEL_PRAYER_COUNTDOWN,
      context.getString(R.string.prayer_persistent_notif_title),
      NotificationManager.IMPORTANCE_LOW,
    ).apply {
      description = "إشعار دائم يعرض الصلاة القادمة والوقت المتبقي"
      setSound(null, null)
      enableVibration(false)
      setShowBadge(false)
      lockscreenVisibility = Notification.VISIBILITY_PUBLIC
    }

    val preAdhanChannel = NotificationChannel(
      CHANNEL_PRE_ADHAN,
      "تنبيهات ما قبل الأذان",
      NotificationManager.IMPORTANCE_DEFAULT,
    ).apply {
      description = "تنبيه تمهيدي قبل دخول وقت الصلاة"
      lockscreenVisibility = Notification.VISIBILITY_PUBLIC
    }

    val remindersChannel = NotificationChannel(
      CHANNEL_QABASAT_REMINDERS,
      "تذكيرات الورد والأذكار",
      NotificationManager.IMPORTANCE_DEFAULT,
    ).apply {
      description = "تذكيرات الورد اليومي للختمة وأذكار الصباح والمساء وما بعد الصلاة"
      lockscreenVisibility = Notification.VISIBILITY_PUBLIC
    }

    nm.createNotificationChannel(alarmChannel)
    nm.createNotificationChannel(countdownChannel)
    nm.createNotificationChannel(preAdhanChannel)
    nm.createNotificationChannel(remindersChannel)
  }

  fun canPostNotifications(context: Context): Boolean {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
      val granted = ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.POST_NOTIFICATIONS,
      ) == PackageManager.PERMISSION_GRANTED
      if (!granted) return false
    }
    val nm = context.getSystemService(NotificationManager::class.java) ?: return false
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
      nm.areNotificationsEnabled()
    } else {
      true
    }
  }

  fun canUseFullScreenIntentCompat(context: Context): Boolean {
    if (Build.VERSION.SDK_INT < 34) return true
    val nm = context.getSystemService(NotificationManager::class.java) ?: return false
    return runCatching { nm.canUseFullScreenIntent() }.getOrDefault(true)
  }

  fun buildAdhanAlarmNotification(
    context: Context,
    prayerType: PrayerType,
    dateKey: String,
    timeText: String,
    locationName: String,
    isTest: Boolean,
  ): Notification {
    ensureChannels(context)

    val fullScreenIntent = Intent(context, AdhanActivity::class.java).apply {
      flags = Intent.FLAG_ACTIVITY_NEW_TASK or
        Intent.FLAG_ACTIVITY_SINGLE_TOP or
        Intent.FLAG_ACTIVITY_CLEAR_TOP
      putExtra(EXTRA_PRAYER_KEY, prayerType.key)
      putExtra(EXTRA_DATE_KEY, dateKey)
      putExtra(EXTRA_PRAYER_TIME_TEXT, timeText)
      putExtra(EXTRA_LOCATION_NAME, locationName)
      putExtra(EXTRA_IS_TEST, isTest)
    }
    val fullScreenPi = PendingIntent.getActivity(
      context,
      9101,
      fullScreenIntent,
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    val volumeUpPi = actionBroadcastIntent(
      context = context,
      action = AdhanNotificationActionReceiver.ACTION_VOLUME_UP,
      requestCode = 9105,
      prayerKey = prayerType.key,
      dateKey = dateKey,
    )
    val volumeDownPi = actionBroadcastIntent(
      context = context,
      action = AdhanNotificationActionReceiver.ACTION_VOLUME_DOWN,
      requestCode = 9106,
      prayerKey = prayerType.key,
      dateKey = dateKey,
    )
    val dismissPi = actionBroadcastIntent(
      context = context,
      action = AdhanNotificationActionReceiver.ACTION_DISMISS,
      requestCode = 9104,
      prayerKey = prayerType.key,
      dateKey = dateKey,
    )

    val title = if (isTest) {
      "تجربة الأذان الآن — ${prayerType.arabicName}"
    } else {
      "حان الآن موعد صلاة ${prayerType.arabicName}"
    }
    val content = buildString {
      if (timeText.isNotBlank()) append(timeText)
      if (locationName.isNotBlank()) {
        if (isNotEmpty()) append(" • ")
        append(locationName)
      }
      if (isEmpty()) append("حي على الصلاة")
    }

    val builder = NotificationCompat.Builder(context, CHANNEL_ADHAN_ALARM)
      .setSmallIcon(R.drawable.ic_adhan_notification)
      .setColor(NOTIFICATION_ACCENT_COLOR)
      .setSubText(context.getString(R.string.app_name))
      .setContentTitle(title)
      .setContentText(content)
      .setCategory(NotificationCompat.CATEGORY_ALARM)
      .setPriority(NotificationCompat.PRIORITY_MAX)
      .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
      .setOngoing(true)
      .setAutoCancel(false)
      .setContentIntent(fullScreenPi)
      .addAction(0, "رفع الصوت", volumeUpPi)
      .addAction(0, "خفض الصوت", volumeDownPi)
      .addAction(0, "إغلاق", dismissPi)

    if (!isTest) {
      builder.setFullScreenIntent(fullScreenPi, true)
    }

    return builder.build()
  }

  @Volatile
  var lastPostTimeMs: Long = 0L
    private set

  fun isChannelEnabled(context: Context): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return true
    val nm = context.getSystemService(NotificationManager::class.java) ?: return false
    val channel = nm.getNotificationChannel(CHANNEL_PRAYER_COUNTDOWN) ?: return true
    return channel.importance != NotificationManager.IMPORTANCE_NONE
  }

  fun isPermissionGranted(context: Context): Boolean {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
      return ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.POST_NOTIFICATIONS,
      ) == PackageManager.PERMISSION_GRANTED
    }
    return true
  }

  suspend fun buildPersistentCountdownNotification(context: Context): Notification? {
    val prefs = com.example.data.prefs.ReaderPreferences(context.applicationContext)
    val persisted = prefs.readPrayerPreferencesOnce()
    return buildPersistentCountdownNotification(
      context = context,
      settings = persisted.settings,
      adhanSettings = persisted.adhanSettings,
      cachedSchedule = persisted.cachedSchedule,
      repository = PrayerTimesRepository(),
    )
  }

  fun buildPersistentCountdownNotification(
    context: Context,
    settings: PrayerSettingsState,
    adhanSettings: AdhanSettingsState,
    cachedSchedule: CachedPrayerSchedule?,
    repository: PrayerTimesRepository = PrayerTimesRepository(),
  ): Notification? {
    ensureChannels(context)
    val location = settings.location ?: SavedPrayerLocation(
      latitude = 30.0444,
      longitude = 31.2357,
      displayName = "القاهرة",
      countryCode = "EG",
      timeZoneId = java.util.TimeZone.getDefault().id,
      isManual = false,
    )
    if (!adhanSettings.persistentCountdownEnabled || !canPostNotifications(context)) {
      return null
    }

    val nowMs = System.currentTimeMillis()
    val tz = java.util.TimeZone.getTimeZone(location.timeZoneId)
    val todayCal = java.util.Calendar.getInstance(tz).apply { timeInMillis = nowMs }
    val tomorrowCal = (todayCal.clone() as java.util.Calendar).apply { add(java.util.Calendar.DAY_OF_YEAR, 1) }

    val todayKey = PrayerFormatters.calendarDateKey(todayCal)
    val tomorrowKey = PrayerFormatters.calendarDateKey(tomorrowCal)

    val validCache = cachedSchedule?.takeIf { it.cacheKey == settings.cacheKey() }
    val todayRec = validCache?.daysByDateKey?.get(todayKey)
      ?: repository.computeDay(
        location = location,
        method = settings.calculationMethod,
        madhab = settings.asrMadhab,
        highLatitudeRule = settings.highLatitudeRule,
        adjustments = settings.adjustments,
        year = todayCal.get(java.util.Calendar.YEAR),
        month = todayCal.get(java.util.Calendar.MONTH) + 1,
        day = todayCal.get(java.util.Calendar.DAY_OF_MONTH),
      )
    val tomorrowRec = validCache?.daysByDateKey?.get(tomorrowKey)
      ?: repository.computeDay(
        location = location,
        method = settings.calculationMethod,
        madhab = settings.asrMadhab,
        highLatitudeRule = settings.highLatitudeRule,
        adjustments = settings.adjustments,
        year = tomorrowCal.get(java.util.Calendar.YEAR),
        month = tomorrowCal.get(java.util.Calendar.MONTH) + 1,
        day = tomorrowCal.get(java.util.Calendar.DAY_OF_MONTH),
      )

    val nextTarget = repository.resolveNextPrayer(todayRec, tomorrowRec, nowMs) ?: return null

    val formattedTime = PrayerFormatters.formatTime12hArabic(nextTarget.targetEpochMs, location.timeZoneId)
    val tomorrowSuffix = if (nextTarget.isTomorrow) " (غدًا)" else ""
    val title = "${nextTarget.prayerType.arabicName} في $formattedTime$tomorrowSuffix"
    val cityOnly = location.cityOnlyOrNull()
    val remainingMs = (nextTarget.targetEpochMs - nowMs).coerceAtLeast(0L)
    val elapsedBase = SystemClock.elapsedRealtime() + remainingMs

    val timeIconRes = when (nextTarget.prayerType) {
      PrayerType.FAJR -> R.drawable.ic_prayer_dawn
      PrayerType.SUNRISE, PrayerType.DHUHR, PrayerType.ASR -> R.drawable.ic_prayer_sun
      PrayerType.MAGHRIB -> R.drawable.ic_prayer_sunset
      PrayerType.ISHA -> R.drawable.ic_prayer_moon
    }

    val collapsedViews = RemoteViews(context.packageName, R.layout.notification_prayer_collapsed).apply {
      setTextViewText(R.id.notif_next_prayer_title, title)
      setImageViewResource(R.id.notif_time_icon, timeIconRes)
      setChronometer(R.id.notif_countdown_chrono, elapsedBase, null, true)
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
        setChronometerCountDown(R.id.notif_countdown_chrono, true)
      }
    }

    val expandedViews = RemoteViews(context.packageName, R.layout.notification_prayer_expanded).apply {
      setTextViewText(R.id.notif_next_prayer_title, title)
      setImageViewResource(R.id.notif_time_icon, timeIconRes)
      setChronometer(R.id.notif_countdown_chrono, elapsedBase, null, true)
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
        setChronometerCountDown(R.id.notif_countdown_chrono, true)
      }

      val activeRecord = if (nextTarget.isTomorrow) tomorrowRec else todayRec
      val goldColor = ContextCompat.getColor(context.applicationContext, R.color.prayer_notif_gold)
      val primaryColor = ContextCompat.getColor(context.applicationContext, R.color.prayer_notif_text_primary)
      val secondaryColor = ContextCompat.getColor(context.applicationContext, R.color.prayer_notif_text_secondary)
      val fardSlots = listOf(
        Triple(PrayerType.FAJR, R.id.notif_p1_name, R.id.notif_p1_time),
        Triple(PrayerType.DHUHR, R.id.notif_p2_name, R.id.notif_p2_time),
        Triple(PrayerType.ASR, R.id.notif_p3_name, R.id.notif_p3_time),
        Triple(PrayerType.MAGHRIB, R.id.notif_p4_name, R.id.notif_p4_time),
        Triple(PrayerType.ISHA, R.id.notif_p5_name, R.id.notif_p5_time),
      )
      for ((prayer, nameId, timeId) in fardSlots) {
        val prayerTimeText = PrayerFormatters.formatTime12hArabic(
          activeRecord.epochFor(prayer),
          location.timeZoneId,
        )
        val isNext = nextTarget.prayerType == prayer
        if (isNext) {
          val boldName = SpannableString(prayer.arabicName).apply {
            setSpan(StyleSpan(Typeface.BOLD), 0, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
          }
          val boldTime = SpannableString(prayerTimeText).apply {
            setSpan(StyleSpan(Typeface.BOLD), 0, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
          }
          setTextViewText(nameId, boldName)
          setTextViewText(timeId, boldTime)
          setTextColor(nameId, goldColor)
          setTextColor(timeId, goldColor)
        } else {
          setTextViewText(nameId, prayer.arabicName)
          setTextViewText(timeId, prayerTimeText)
          setTextColor(nameId, secondaryColor)
          setTextColor(timeId, primaryColor)
        }
      }
    }

    val openAppIntent = Intent(context, MainActivity::class.java).apply {
      flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
    }
    val contentPi = PendingIntent.getActivity(
      context,
      9201,
      openAppIntent,
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    val deleteIntent = Intent(context, AdhanAlarmReceiver::class.java).apply {
      action = AdhanAlarmReceiver.ACTION_REFRESH_COUNTDOWN
    }
    val deletePi = PendingIntent.getBroadcast(
      context,
      9202,
      deleteIntent,
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    val builder = NotificationCompat.Builder(context, CHANNEL_PRAYER_COUNTDOWN)
      .setSmallIcon(R.drawable.ic_adhan_notification)
      .setColor(NOTIFICATION_ACCENT_COLOR)
      .setColorized(false)
      .setContentTitle(title)
      .setShowWhen(false)
      .setStyle(NotificationCompat.DecoratedCustomViewStyle())
      .setCustomContentView(collapsedViews)
      .setCustomBigContentView(expandedViews)
      .setOngoing(true)
      .setOnlyAlertOnce(true)
      .setSilent(true)
      .setPriority(NotificationCompat.PRIORITY_LOW)
      .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
      .setContentIntent(contentPi)
      .setDeleteIntent(deletePi)

    if (!cityOnly.isNullOrBlank()) {
      builder.setSubText(cityOnly)
    }

    return builder.build().also { latestCountdownNotification = it }
  }

  @Volatile
  internal var latestCountdownNotification: Notification? = null

  fun refreshPersistentCountdownNotification(
    context: Context,
    settings: PrayerSettingsState,
    adhanSettings: AdhanSettingsState,
    cachedSchedule: CachedPrayerSchedule?,
    repository: PrayerTimesRepository = PrayerTimesRepository(),
  ) {
    ensureChannels(context)
    val nm = context.getSystemService(NotificationManager::class.java) ?: return
    if (!adhanSettings.persistentCountdownEnabled || !canPostNotifications(context)) {
      latestCountdownNotification = null
      PrayerCountdownForegroundService.stop(context)
      nm.cancel(NOTIFICATION_ID_PRAYER_COUNTDOWN)
      return
    }

    val notification = buildPersistentCountdownNotification(
      context = context,
      settings = settings,
      adhanSettings = adhanSettings,
      cachedSchedule = cachedSchedule,
      repository = repository,
    )
    if (notification != null) {
      runCatching {
        nm.notify(NOTIFICATION_ID_PRAYER_COUNTDOWN, notification)
      }
      lastPostTimeMs = System.currentTimeMillis()
      PrayerCountdownForegroundService.startOrUpdate(context)
    } else {
      latestCountdownNotification = null
      PrayerCountdownForegroundService.stop(context)
      nm.cancel(NOTIFICATION_ID_PRAYER_COUNTDOWN)
    }
  }

  fun showPreAdhanNotification(
    context: Context,
    prayerType: PrayerType,
    minutesBefore: Int,
    timeText: String,
    locationName: String,
  ) {
    if (!canPostNotifications(context)) return
    ensureChannels(context)
    val nm = context.getSystemService(NotificationManager::class.java) ?: return
    val openAppIntent = Intent(context, MainActivity::class.java).apply {
      flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
    }
    val contentPi = PendingIntent.getActivity(
      context,
      9301,
      openAppIntent,
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
    val title = "اقترب موعد صلاة ${prayerType.arabicName} (بعد ${PrayerFormatters.toArabicIndicDigits(minutesBefore)} د)"
    val body = buildString {
      if (timeText.isNotBlank()) append("الأذان في $timeText")
      if (locationName.isNotBlank()) {
        if (isNotEmpty()) append(" • ")
        append(locationName)
      }
    }
    val notif = NotificationCompat.Builder(context, CHANNEL_PRE_ADHAN)
      .setSmallIcon(R.drawable.ic_adhan_notification)
      .setColor(NOTIFICATION_ACCENT_COLOR)
      .setSubText(context.getString(R.string.app_name))
      .setContentTitle(title)
      .apply { if (body.isNotBlank()) setContentText(body) }
      .setAutoCancel(true)
      .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
      .setContentIntent(contentPi)
      .build()
    runCatching {
      nm.notify(NOTIFICATION_ID_PRE_ADHAN, notif)
    }
  }

  fun showKhatmaReminderNotification(
    context: Context,
    startPage: Int,
    endPage: Int,
  ) {
    if (!canPostNotifications(context)) return
    ensureChannels(context)
    val nm = context.getSystemService(NotificationManager::class.java) ?: return
    val openIntent = Intent(context, MainActivity::class.java).apply {
      flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
      putExtra(MainActivity.EXTRA_APP_DESTINATION, MainActivity.DEST_KHATMA)
    }
    val contentPi = PendingIntent.getActivity(
      context,
      9401,
      openIntent,
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
    val startText = PrayerFormatters.toArabicIndicDigits(startPage)
    val endText = PrayerFormatters.toArabicIndicDigits(endPage)
    val body = if (startPage == endPage) {
      "ورد اليوم: صفحة $startText • اضغط لفتح ختمتي"
    } else {
      "ورد اليوم: من ص $startText إلى ص $endText • اضغط لفتح ختمتي"
    }
    val notif = NotificationCompat.Builder(context, CHANNEL_QABASAT_REMINDERS)
      .setSmallIcon(R.drawable.ic_adhan_notification)
      .setColor(NOTIFICATION_ACCENT_COLOR)
      .setSubText(context.getString(R.string.app_name))
      .setContentTitle("موعد وردك اليومي من القرآن")
      .setContentText(body)
      .setAutoCancel(true)
      .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
      .setContentIntent(contentPi)
      .build()
    runCatching {
      nm.notify(NOTIFICATION_ID_KHATMA_REMINDER, notif)
    }
  }

  fun showAdhkarReminderNotification(
    context: Context,
    reminderType: com.example.data.adhkar.AdhkarReminderType,
    categoryId: String,
    prayerType: PrayerType? = null,
  ) {
    if (!canPostNotifications(context)) return
    ensureChannels(context)
    val nm = context.getSystemService(NotificationManager::class.java) ?: return
    val (notifId, reqCode, title, body) = when (reminderType) {
      com.example.data.adhkar.AdhkarReminderType.MORNING -> listOf(
        NOTIFICATION_ID_ADHKAR_MORNING,
        9411,
        "موعد أذكار الصباح",
        "اضغط لفتح أذكار الصباح وقراءتها",
      )
      com.example.data.adhkar.AdhkarReminderType.EVENING -> listOf(
        NOTIFICATION_ID_ADHKAR_EVENING,
        9412,
        "موعد أذكار المساء",
        "اضغط لفتح أذكار المساء وقراءتها",
      )
      com.example.data.adhkar.AdhkarReminderType.AFTER_PRAYER -> {
        val prayerLabel = prayerType?.arabicName?.let { "صلاة $it" } ?: "الصلاة"
        listOf(
          NOTIFICATION_ID_ADHKAR_AFTER_PRAYER,
          9413,
          "الأذكار بعد السلام من $prayerLabel",
          "اضغط لفتح أذكار ما بعد الصلاة",
        )
      }
    }
    val openIntent = Intent(context, MainActivity::class.java).apply {
      flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
      putExtra(MainActivity.EXTRA_APP_DESTINATION, MainActivity.DEST_ADHKAR_CATEGORY)
      putExtra(MainActivity.EXTRA_ADHKAR_CATEGORY_ID, categoryId)
    }
    val contentPi = PendingIntent.getActivity(
      context,
      reqCode as Int,
      openIntent,
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
    val notif = NotificationCompat.Builder(context, CHANNEL_QABASAT_REMINDERS)
      .setSmallIcon(R.drawable.ic_adhan_notification)
      .setColor(NOTIFICATION_ACCENT_COLOR)
      .setSubText(context.getString(R.string.app_name))
      .setContentTitle(title as String)
      .setContentText(body as String)
      .setAutoCancel(true)
      .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
      .setContentIntent(contentPi)
      .build()
    runCatching {
      nm.notify(notifId as Int, notif)
    }
  }

  fun buildIqamaAlarmNotification(
    context: Context,
    prayerType: PrayerType,
    dateKey: String,
    timeText: String,
    locationName: String,
  ): Notification {
    ensureChannels(context)

    val fullScreenIntent = Intent(context, AdhanActivity::class.java).apply {
      flags = Intent.FLAG_ACTIVITY_NEW_TASK or
        Intent.FLAG_ACTIVITY_SINGLE_TOP or
        Intent.FLAG_ACTIVITY_CLEAR_TOP
      putExtra(EXTRA_PRAYER_KEY, prayerType.key)
      putExtra(EXTRA_DATE_KEY, dateKey)
      putExtra(EXTRA_PRAYER_TIME_TEXT, timeText)
      putExtra(EXTRA_LOCATION_NAME, locationName)
      putExtra(EXTRA_IS_TEST, false)
      putExtra(EXTRA_IS_IQAMA, true)
    }
    val fullScreenPi = PendingIntent.getActivity(
      context,
      9111,
      fullScreenIntent,
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
    val volumeUpPi = actionBroadcastIntent(
      context = context,
      action = AdhanNotificationActionReceiver.ACTION_VOLUME_UP,
      requestCode = 9115,
      prayerKey = prayerType.key,
      dateKey = dateKey,
    )
    val volumeDownPi = actionBroadcastIntent(
      context = context,
      action = AdhanNotificationActionReceiver.ACTION_VOLUME_DOWN,
      requestCode = 9116,
      prayerKey = prayerType.key,
      dateKey = dateKey,
    )
    val dismissPi = actionBroadcastIntent(
      context = context,
      action = AdhanNotificationActionReceiver.ACTION_DISMISS,
      requestCode = 9114,
      prayerKey = prayerType.key,
      dateKey = dateKey,
    )

    val title = "حان الآن وقت إقامة صلاة ${prayerType.arabicName}"
    val content = buildString {
      if (timeText.isNotBlank()) append(timeText)
      if (locationName.isNotBlank()) {
        if (isNotEmpty()) append(" • ")
        append(locationName)
      }
      if (isEmpty()) append("أقم الصلاة")
    }

    return NotificationCompat.Builder(context, CHANNEL_ADHAN_ALARM)
      .setSmallIcon(R.drawable.ic_adhan_notification)
      .setColor(NOTIFICATION_ACCENT_COLOR)
      .setSubText(context.getString(R.string.app_name))
      .setContentTitle(title)
      .setContentText(content)
      .setCategory(NotificationCompat.CATEGORY_ALARM)
      .setPriority(NotificationCompat.PRIORITY_MAX)
      .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
      .setOngoing(true)
      .setAutoCancel(true)
      .setContentIntent(fullScreenPi)
      .setFullScreenIntent(fullScreenPi, true)
      .addAction(0, "رفع الصوت", volumeUpPi)
      .addAction(0, "خفض الصوت", volumeDownPi)
      .addAction(0, "إغلاق", dismissPi)
      .build()
  }

  fun cancelAdhanAlarmNotification(context: Context) {
    val nm = context.getSystemService(NotificationManager::class.java) ?: return
    nm.cancel(NOTIFICATION_ID_ADHAN_ALARM)
  }

  fun cancelIqamaAlarmNotification(context: Context) {
    val nm = context.getSystemService(NotificationManager::class.java) ?: return
    nm.cancel(NOTIFICATION_ID_IQAMA_ALARM)
  }

  private fun actionBroadcastIntent(
    context: Context,
    action: String,
    requestCode: Int,
    prayerKey: String,
    dateKey: String,
  ): PendingIntent {
    val intent = Intent(context, AdhanNotificationActionReceiver::class.java).apply {
      this.action = action
      putExtra(EXTRA_PRAYER_KEY, prayerKey)
      putExtra(EXTRA_DATE_KEY, dateKey)
    }
    return PendingIntent.getBroadcast(
      context,
      requestCode,
      intent,
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
  }
}
