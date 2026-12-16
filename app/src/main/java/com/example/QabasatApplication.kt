package com.example

import android.app.Application
import android.content.Context
import android.content.Intent
import com.example.ui.CrashReportActivity

class QabasatApplication : Application() {

  override fun attachBaseContext(base: Context?) {
    super.attachBaseContext(base)
    installUncaughtExceptionHandler()
    val ctx = base ?: this
    runCatching {
      StartupStabilityManager.onApplicationStart(ctx)
    }
  }

  override fun onCreate() {
    installUncaughtExceptionHandler()
    StartupStabilityManager.setStage(this, StartupStabilityManager.STAGE_APPLICATION)
    super.onCreate()
    val appCtx = applicationContext
    Thread {
      runCatching {
        com.example.data.downloads.PersistentDownloadsBootScheduler.reschedulePendingDownloads(appCtx)
        com.example.data.downloads.PersistentDownloadsBootScheduler.registerConnectivityRecoveryCallback(appCtx)
      }
    }.start()
  }

  private fun installUncaughtExceptionHandler() {
    val defaultHandler = Thread.getDefaultUncaughtExceptionHandler()
    Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
      val report = runCatching {
        StartupStabilityManager.recordCrash(
          context = this,
          threadName = thread.name,
          throwable = throwable,
        )
      }.getOrDefault(throwable.stackTraceToString())

      if (!StartupStabilityManager.isCrashReportProcess(this)) {
        runCatching {
          val intent = Intent(this, CrashReportActivity::class.java).apply {
            putExtra(CrashReportActivity.EXTRA_STACK_TRACE, report)
            addFlags(
              Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_CLEAR_TASK or
                Intent.FLAG_ACTIVITY_CLEAR_TOP,
            )
          }
          startActivity(intent)
        }
      }

      try {
        Thread.sleep(250)
      } catch (_: Exception) {}

      if (defaultHandler != null) {
        defaultHandler.uncaughtException(thread, throwable)
      } else {
        android.os.Process.killProcess(android.os.Process.myPid())
        System.exit(10)
      }
    }
  }
}
