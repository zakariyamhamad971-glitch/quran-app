package com.example

import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ui.CrashReportActivity
import com.example.ui.ReaderScreen
import com.example.ui.theme.QabasatTheme
import com.example.viewmodel.QabasatViewModel
import com.example.widget.PrayerWidgetUpdater

data class WidgetNavRequest(
  val eventId: Long,
  val openReader: Boolean,
  val isPdf: Boolean = false,
  val mushafId: String? = null,
  val pageIndex: Int = 1,
  val appDestination: String? = null,
  val adhkarCategoryId: String? = null,
  val updateApkPath: String? = null,
)

class MainActivity : ComponentActivity() {
  companion object {
    const val EXTRA_APP_DESTINATION = "extra_app_destination"
    const val EXTRA_ADHKAR_CATEGORY_ID = "extra_adhkar_category_id"
    const val EXTRA_UPDATE_APK_PATH = "extra_update_apk_path"
    const val DEST_KHATMA = "dest_khatma"
    const val DEST_ADHKAR_CATEGORY = "dest_adhkar_category"
    const val DEST_TAFSIR_MANAGER = "dest_tafsir_manager"
    const val DEST_MUSHAFS_MANAGER = "dest_mushafs_manager"
    const val DEST_RECITER_DOWNLOADS = "dest_reciter_downloads"
    const val DEST_APP_UPDATE_INSTALL = "dest_app_update_install"
    const val DEST_ADHAN_SETTINGS = "dest_adhan_settings"
    const val DEST_MUSHAF_SETUP = "dest_mushaf_setup"
    const val DEST_DOWNLOADS_MANAGER = "dest_downloads_manager"
  }

  private val widgetNavRequestState = mutableStateOf<WidgetNavRequest?>(null)
  private var nextWidgetEventId = 1L

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()
    WindowCompat.setDecorFitsSystemWindows(window, false)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
      window.attributes = window.attributes.apply {
        layoutInDisplayCutoutMode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
          WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        } else {
          WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
      }
    }
    applyImmersiveSystemBars()

    if (savedInstanceState == null) {
      handleWidgetIntent(intent)
    }

    val hasPendingCrash = runCatching {
      StartupStabilityManager.consumePendingCrashReport(this)
    }.getOrDefault(false)
    if (hasPendingCrash) {
      runCatching {
        val crashIntent = Intent(this, CrashReportActivity::class.java).apply {
          StartupStabilityManager.readLastCrashReport(this@MainActivity)?.let { report ->
            putExtra(CrashReportActivity.EXTRA_STACK_TRACE, report)
          }
        }
        startActivity(crashIntent)
      }
    }

    setContent {
      val qabasatViewModel: QabasatViewModel = viewModel()
      val themeState by qabasatViewModel.themeStateFlow.collectAsStateWithLifecycle()

      LaunchedEffect(Unit) {
        StartupStabilityManager.markStartupComplete(this@MainActivity)
      }

      CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        QabasatTheme(
          backgroundTheme = themeState.first,
          darkTheme = themeState.second,
        ) {
          ReaderScreen(
            viewModel = qabasatViewModel,
            widgetNavRequest = widgetNavRequestState.value,
            onConsumeWidgetNavRequest = { widgetNavRequestState.value = null },
          )
        }
      }
    }
  }

  override fun onNewIntent(intent: Intent) {
    super.onNewIntent(intent)
    setIntent(intent)
    handleWidgetIntent(intent)
  }

  private fun handleWidgetIntent(intent: Intent?) {
    val parsed = parseWidgetIntent(intent) ?: return
    widgetNavRequestState.value = parsed
  }

  private fun parseWidgetIntent(intent: Intent?): WidgetNavRequest? {
    if (intent == null) return null
    val appDest = intent.getStringExtra(EXTRA_APP_DESTINATION)
    if (!appDest.isNullOrBlank()) {
      return WidgetNavRequest(
        eventId = nextWidgetEventId++,
        openReader = false,
        appDestination = appDest,
        adhkarCategoryId = intent.getStringExtra(EXTRA_ADHKAR_CATEGORY_ID),
        updateApkPath = intent.getStringExtra(EXTRA_UPDATE_APK_PATH),
      )
    }
    val action = intent.action
    val destExtra = intent.getStringExtra(PrayerWidgetUpdater.EXTRA_WIDGET_DESTINATION)
    return when {
      action == PrayerWidgetUpdater.ACTION_WIDGET_OPEN_READER ||
        destExtra == PrayerWidgetUpdater.DEST_OPEN_READER -> {
        WidgetNavRequest(
          eventId = nextWidgetEventId++,
          openReader = true,
          isPdf = intent.getBooleanExtra(PrayerWidgetUpdater.EXTRA_WIDGET_MUSHAF_IS_PDF, false),
          mushafId = intent.getStringExtra(PrayerWidgetUpdater.EXTRA_WIDGET_MUSHAF_ID),
          pageIndex = intent.getIntExtra(PrayerWidgetUpdater.EXTRA_WIDGET_PAGE_INDEX, 1),
        )
      }
      action == PrayerWidgetUpdater.ACTION_WIDGET_OPEN_PRAYERS ||
        destExtra == PrayerWidgetUpdater.DEST_HOME_PRAYERS -> {
        WidgetNavRequest(
          eventId = nextWidgetEventId++,
          openReader = false,
        )
      }
      else -> null
    }
  }

  override fun onResume() {
    super.onResume()
    applyImmersiveSystemBars()
  }

  override fun onWindowFocusChanged(hasFocus: Boolean) {
    super.onWindowFocusChanged(hasFocus)
    if (hasFocus) {
      applyImmersiveSystemBars()
    }
  }

  private fun applyImmersiveSystemBars() {
    val controller = WindowCompat.getInsetsController(window, window.decorView)
    controller.systemBarsBehavior =
      WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
    controller.hide(WindowInsetsCompat.Type.systemBars())
  }
}
