package com.example.data.downloads

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class NetworkPolicySnapshot(
  val isOnline: Boolean,
  val isUnmeteredWifi: Boolean,
) {
  val isMetered: Boolean get() = isOnline && !isUnmeteredWifi
}

/**
 * Persists user preferences for the unified download manager:
 * - "التحميل عبر بيانات الهاتف" (default ON = true)
 * - one-time battery optimization prompt flag
 * - one-time Samsung background tip flag
 */
class DownloadPreferences(context: Context) {
  private val appContext = context.applicationContext
  private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

  private val _allowMobileDataDownloads = MutableStateFlow(
    prefs.getBoolean(KEY_ALLOW_MOBILE_DATA, true),
  )
  val allowMobileDataDownloads: StateFlow<Boolean> = _allowMobileDataDownloads.asStateFlow()

  fun isMobileDataAllowed(): Boolean = prefs.getBoolean(KEY_ALLOW_MOBILE_DATA, true)

  fun setAllowMobileDataDownloads(allowed: Boolean) {
    prefs.edit().putBoolean(KEY_ALLOW_MOBILE_DATA, allowed).apply()
    _allowMobileDataDownloads.value = allowed
  }

  fun isBatteryPromptShown(): Boolean = prefs.getBoolean(KEY_BATTERY_PROMPT_SHOWN, false)

  fun markBatteryPromptShown() {
    prefs.edit().putBoolean(KEY_BATTERY_PROMPT_SHOWN, true).apply()
  }

  fun isSamsungTipShown(): Boolean = prefs.getBoolean(KEY_SAMSUNG_TIP_SHOWN, false)

  fun markSamsungTipShown() {
    prefs.edit().putBoolean(KEY_SAMSUNG_TIP_SHOWN, true).apply()
  }

  companion object {
    private const val PREFS_NAME = "qabasat_download_prefs"
    private const val KEY_ALLOW_MOBILE_DATA = "allow_mobile_data_downloads"
    private const val KEY_BATTERY_PROMPT_SHOWN = "battery_prompt_shown"
    private const val KEY_SAMSUNG_TIP_SHOWN = "samsung_tip_shown"

    const val METERED_WARNING_THRESHOLD_BYTES = 200L * 1024L * 1024L

    @Volatile
    private var instance: DownloadPreferences? = null

    fun getInstance(context: Context): DownloadPreferences {
      return instance ?: synchronized(this) {
        instance ?: DownloadPreferences(context).also { instance = it }
      }
    }

    fun inspectNetwork(context: Context): NetworkPolicySnapshot {
      val cm = context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        ?: return NetworkPolicySnapshot(isOnline = false, isUnmeteredWifi = false)
      val activeNetwork = cm.activeNetwork ?: return NetworkPolicySnapshot(isOnline = false, isUnmeteredWifi = false)
      val caps = cm.getNetworkCapabilities(activeNetwork)
        ?: return NetworkPolicySnapshot(isOnline = false, isUnmeteredWifi = false)
      val hasInternet = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
      if (!hasInternet) return NetworkPolicySnapshot(isOnline = false, isUnmeteredWifi = false)
      val unmetered = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
      return NetworkPolicySnapshot(isOnline = true, isUnmeteredWifi = unmetered)
    }
  }
}
