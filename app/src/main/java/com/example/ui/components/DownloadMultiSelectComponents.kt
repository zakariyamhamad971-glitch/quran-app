package com.example.ui.components

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.downloads.BatchSpacePlan
import com.example.data.downloads.DownloadPreferences
import com.example.data.downloads.DownloadSpaceAndPolicyPlanner
import com.example.data.downloads.UnifiedDownloadItem
import com.example.data.downloads.UnifiedDownloadPayloadCodec
import com.example.data.downloads.UnifiedDownloadQueueStore
import com.example.data.downloads.UnifiedDownloadWorker
import com.example.data.storage.StorageLocationManager
import com.example.data.storage.StoragePathSafety
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

@Stable
class UnifiedBatchCoordinator(
  private val context: android.content.Context,
  private val scope: CoroutineScope,
  private val onBatchEnqueued: (count: Int) -> Unit,
) {
  private val appContext = context.applicationContext
  private val store = UnifiedDownloadQueueStore.getInstance(appContext)
  private val prefs = DownloadPreferences.getInstance(appContext)
  private val storageManager = StorageLocationManager.getInstance(appContext)

  var pendingSpaceDialogItems by mutableStateOf<Pair<List<UnifiedDownloadItem>, BatchSpacePlan>?>(null)
  var pendingMeteredDialogItems by mutableStateOf<Pair<List<UnifiedDownloadItem>, Boolean>?>(null)
  var showBatteryPrompt by mutableStateOf(false)
  var showSamsungTipInBatteryDialog by mutableStateOf(false)
  var enqueuedBannerMessage by mutableStateOf<String?>(null)

  fun submitBatch(items: List<UnifiedDownloadItem>) {
    if (items.isEmpty()) return
    scope.launch {
      val candidates = items.map { UnifiedDownloadPayloadCodec.candidateFor(it) }
      val decision = DownloadSpaceAndPolicyPlanner.planSpaceAndPolicy(
        context = appContext,
        candidates = candidates,
        storageManager = storageManager,
        downloadPreferences = prefs,
      )
      if (decision.spacePlan.hasInsufficientSpace) {
        pendingSpaceDialogItems = items to decision.spacePlan
        return@launch
      }
      if (decision.requiresMeteredConfirmation) {
        pendingMeteredDialogItems = items to decision.mobileDataDisabledOnCellular
        return@launch
      }
      commitEnqueue(items, wifiOnly = false)
    }
  }

  fun confirmDownloadFittingOnly() {
    val (items, plan) = pendingSpaceDialogItems ?: return
    pendingSpaceDialogItems = null
    val fittingSet = plan.fittingIds.toHashSet()
    val filtered = items.filter { it.id in fittingSet }
    if (filtered.isEmpty()) return
    scope.launch {
      val decision = DownloadSpaceAndPolicyPlanner.planSpaceAndPolicy(
        context = appContext,
        candidates = filtered.map { UnifiedDownloadPayloadCodec.candidateFor(it) },
        storageManager = storageManager,
        downloadPreferences = prefs,
      )
      if (decision.requiresMeteredConfirmation) {
        pendingMeteredDialogItems = filtered to decision.mobileDataDisabledOnCellular
      } else {
        commitEnqueue(filtered, wifiOnly = false)
      }
    }
  }

  fun confirmMeteredChoice(wifiOnly: Boolean) {
    val (items, _) = pendingMeteredDialogItems ?: return
    pendingMeteredDialogItems = null
    commitEnqueue(items, wifiOnly = wifiOnly)
  }

  private fun commitEnqueue(items: List<UnifiedDownloadItem>, wifiOnly: Boolean) {
    store.enqueueBatch(items, wifiOnly = wifiOnly)
    if (wifiOnly) {
      UnifiedDownloadWorker.scheduleIfPending(appContext)
    } else {
      UnifiedDownloadWorker.enqueueImmediateConnected(appContext)
    }
    enqueuedBannerMessage = if (wifiOnly) {
      "تمت إضافة ${items.size} عنصر للتحميل عند الاتصال بواي فاي"
    } else {
      "تمت إضافة ${items.size} عنصر إلى قائمة التحميلات"
    }
    onBatchEnqueued(items.size)
    maybeShowFirstDownloadBatteryPrompt()
  }

  private fun maybeShowFirstDownloadBatteryPrompt() {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return
    if (prefs.isBatteryPromptShown()) return
    val pm = appContext.getSystemService(PowerManager::class.java)
    val ignoring = runCatching { pm?.isIgnoringBatteryOptimizations(appContext.packageName) == true }
      .getOrDefault(true)
    if (ignoring) {
      prefs.markBatteryPromptShown()
      return
    }
    prefs.markBatteryPromptShown()
    val isSamsung = Build.MANUFACTURER.equals("samsung", ignoreCase = true)
    if (isSamsung && !prefs.isSamsungTipShown()) {
      prefs.markSamsungTipShown()
      showSamsungTipInBatteryDialog = true
    } else {
      showSamsungTipInBatteryDialog = false
    }
    showBatteryPrompt = true
  }
}

@Composable
fun rememberUnifiedBatchCoordinator(
  onBatchEnqueued: (count: Int) -> Unit = {},
): UnifiedBatchCoordinator {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  return remember(context, scope) {
    UnifiedBatchCoordinator(context, scope, onBatchEnqueued)
  }
}

@Composable
fun UnifiedBatchCoordinatorDialogs(
  coordinator: UnifiedBatchCoordinator,
  onOpenDownloadsManager: (() -> Unit)? = null,
) {
  val context = LocalContext.current

  coordinator.pendingSpaceDialogItems?.let { (_, plan) ->
    val reqLabel = if (plan.totalKnownRequiredBytes > 0L) {
      StoragePathSafety.formatBytesArabic(plan.totalKnownRequiredBytes)
    } else {
      "غير معروف"
    }
    val freeLabel = if (plan.freeBytes >= 0L && plan.freeBytes != Long.MAX_VALUE) {
      StoragePathSafety.formatBytesArabic(plan.freeBytes)
    } else {
      "غير متاح"
    }
    AlertDialog(
      onDismissRequest = { coordinator.pendingSpaceDialogItems = null },
      icon = {
        Icon(
          Icons.Filled.Storage,
          contentDescription = null,
          tint = MaterialTheme.colorScheme.error,
        )
      },
      title = { Text("مساحة التخزين غير كافية", fontWeight = FontWeight.Bold) },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text(
            plan.errorMessage
              ?: "المساحة المتاحة ($freeLabel) أقل من الحجم المطلوب للعناصر المحددة ($reqLabel).",
          )
          if (plan.fittingIds.isNotEmpty()) {
            Text(
              "يمكن تنزيل ${plan.fittingIds.size} عنصر يكفي في المساحة المتاحة واستبعاد ${plan.exceedingIds.size} عنصر.",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      },
      confirmButton = {
        if (plan.fittingIds.isNotEmpty()) {
          Button(onClick = { coordinator.confirmDownloadFittingOnly() }) {
            Text("تحميل العناصر التي تكفي (${plan.fittingIds.size})")
          }
        }
      },
      dismissButton = {
        TextButton(onClick = { coordinator.pendingSpaceDialogItems = null }) {
          Text("إلغاء")
        }
      },
    )
  }

  coordinator.pendingMeteredDialogItems?.let { (items, mobileDisabled) ->
    val knownSum = items.filter { it.expectedBytes > 0L }.sumOf { it.expectedBytes }
    val sizeLabel = StoragePathSafety.formatBytesArabic(knownSum)
    AlertDialog(
      onDismissRequest = { coordinator.pendingMeteredDialogItems = null },
      icon = {
        Icon(
          Icons.Filled.Wifi,
          contentDescription = null,
          tint = MaterialTheme.colorScheme.primary,
        )
      },
      title = {
        Text(
          text = if (mobileDisabled) "بيانات الهاتف معطلة في التحميلات" else "تنبيه التحميل عبر بيانات الهاتف",
          fontWeight = FontWeight.Bold,
        )
      },
      text = {
        val msg = if (mobileDisabled) {
          "أنت متصل حالياً ببيانات الهاتف، وإعداد «التحميل عبر بيانات الهاتف» مغلق. هل تريد الانتظار حتى الاتصال بشبكة واي فاي أو التحميل الآن؟"
        } else {
          "حجم العناصر المحددة ($sizeLabel) يتجاوز ٢٠٠ م.ب وأنت تستخدم شبكة بيانات الهاتف. كيف تفضل المتابعة؟"
        }
        Text(msg)
      },
      confirmButton = {
        Button(onClick = { coordinator.confirmMeteredChoice(wifiOnly = true) }) {
          Text("عند الاتصال بواي فاي فقط")
        }
      },
      dismissButton = {
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
          TextButton(onClick = { coordinator.pendingMeteredDialogItems = null }) {
            Text("إلغاء")
          }
          OutlinedButton(onClick = { coordinator.confirmMeteredChoice(wifiOnly = false) }) {
            Text("تحميل الآن")
          }
        }
      },
    )
  }

  if (coordinator.showBatteryPrompt) {
    AlertDialog(
      onDismissRequest = { coordinator.showBatteryPrompt = false },
      icon = {
        Icon(
          Icons.Filled.BatteryChargingFull,
          contentDescription = null,
          tint = MaterialTheme.colorScheme.primary,
        )
      },
      title = { Text("استمرار التحميل في الخلفية", fontWeight = FontWeight.Bold) },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text(
            "لضمان استمرار التحميل تلقائياً دون أن يوقفه النظام عند قفل الشاشة، يُنصح باستثناء التطبيق من قيود توفير البطارية.",
          )
          if (coordinator.showSamsungTipInBatteryDialog) {
            Surface(
              shape = RoundedCornerShape(10.dp),
              color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f),
            ) {
              Text(
                text = "في سامسونج: الإعدادات ← البطارية ← حدود استخدام الخلفية ← لا تضع هذا التطبيق في وضع السكون",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.padding(10.dp),
              )
            }
          }
        }
      },
      confirmButton = {
        Button(
          onClick = {
            coordinator.showBatteryPrompt = false
            runCatching {
              val intent = Intent(
                Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                Uri.parse("package:${context.packageName}"),
              )
              context.startActivity(intent)
            }.onFailure {
              runCatching {
                context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
              }
            }
          },
        ) {
          Text("تفعيل الاستثناء")
        }
      },
      dismissButton = {
        TextButton(onClick = { coordinator.showBatteryPrompt = false }) {
          Text("لاحقاً")
        }
      },
    )
  }
}

@Composable
fun DownloadEnqueuedBanner(
  message: String?,
  onOpenDownloadsManager: (() -> Unit)?,
  onDismiss: () -> Unit,
  modifier: Modifier = Modifier,
) {
  AnimatedVisibility(visible = !message.isNullOrBlank()) {
    Surface(
      shape = RoundedCornerShape(12.dp),
      color = MaterialTheme.colorScheme.primaryContainer,
      border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)),
      modifier = modifier
        .fillMaxWidth()
        .padding(horizontal = 12.dp, vertical = 6.dp)
        .testTag("download_enqueued_banner"),
    ) {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Icon(
          imageVector = Icons.Filled.CheckCircle,
          contentDescription = null,
          tint = MaterialTheme.colorScheme.primary,
          modifier = Modifier.size(20.dp),
        )
        Text(
          text = message.orEmpty(),
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onPrimaryContainer,
          modifier = Modifier.weight(1f),
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
        )
        if (onOpenDownloadsManager != null) {
          TextButton(
            onClick = {
              onDismiss()
              onOpenDownloadsManager()
            },
            modifier = Modifier.testTag("open_downloads_from_banner_button"),
          ) {
            Text("التحميلات", fontWeight = FontWeight.Bold)
          }
        }
        IconButton(
          onClick = onDismiss,
          modifier = Modifier.size(36.dp),
        ) {
          Icon(Icons.Filled.Close, contentDescription = "إغلاق", modifier = Modifier.size(18.dp))
        }
      }
    }
  }
}

@Composable
fun DownloadSelectionBottomBar(
  selectedCount: Int,
  allSelectableCount: Int,
  totalKnownSizes: List<Long>,
  onToggleSelectAll: () -> Unit,
  onClearSelection: () -> Unit,
  onConfirmDownload: () -> Unit,
  modifier: Modifier = Modifier,
  applyNavBarPadding: Boolean = true,
) {
  val sizeLabel = remember(totalKnownSizes) {
    DownloadSpaceAndPolicyPlanner.formatSelectionSizeLabel(totalKnownSizes)
  }
  val allSelected = allSelectableCount > 0 && selectedCount >= allSelectableCount
  Surface(
    color = MaterialTheme.colorScheme.surfaceContainerHigh,
    tonalElevation = 6.dp,
    shadowElevation = 6.dp,
    shape = RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp),
    modifier = modifier
      .fillMaxWidth()
      .then(if (applyNavBarPadding) Modifier.windowInsetsPadding(WindowInsets.navigationBars) else Modifier)
      .testTag("download_selection_bottom_bar"),
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 14.dp, vertical = 10.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          TextButton(
            onClick = onToggleSelectAll,
            enabled = allSelectableCount > 0,
            modifier = Modifier
              .heightIn(min = 48.dp)
              .testTag("multi_select_all_button"),
          ) {
            Icon(
              imageVector = if (allSelected) Icons.Filled.DoneAll else Icons.Filled.SelectAll,
              contentDescription = null,
              modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(4.dp))
            Text(if (allSelected) "إلغاء الكل" else "تحديد الكل")
          }
          if (selectedCount > 0) {
            IconButton(
              onClick = onClearSelection,
              modifier = Modifier.minimumInteractiveComponentSize(),
            ) {
              Icon(Icons.Filled.Close, contentDescription = "إلغاء وضع التحديد")
            }
          }
        }

        Column(horizontalAlignment = Alignment.End) {
          Text(
            text = "المحدد: $selectedCount",
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary,
          )
          Text(
            text = sizeLabel,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }

      Button(
        onClick = onConfirmDownload,
        enabled = selectedCount > 0,
        shape = RoundedCornerShape(12.dp),
        contentPadding = PaddingValues(vertical = 12.dp, horizontal = 16.dp),
        modifier = Modifier
          .fillMaxWidth()
          .heightIn(min = 48.dp)
          .testTag("multi_download_confirm_button"),
      ) {
        Icon(Icons.Filled.CloudDownload, contentDescription = null, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(8.dp))
        Text(
          text = "تحميل المحدد ($selectedCount)",
          style = MaterialTheme.typography.titleSmall,
          fontWeight = FontWeight.Bold,
        )
      }
    }
  }
}
