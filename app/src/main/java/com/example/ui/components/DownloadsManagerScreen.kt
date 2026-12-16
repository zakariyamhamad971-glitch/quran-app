package com.example.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.example.data.downloads.DownloadNotificationHelper
import com.example.data.downloads.UnifiedDownloadItem
import com.example.data.downloads.UnifiedDownloadStatus
import com.example.data.downloads.UnifiedQueueSummary
import com.example.data.storage.StoragePathSafety
import com.example.ui.theme.AmiriFontFamily

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DownloadsManagerScreen(
  items: List<UnifiedDownloadItem>,
  summary: UnifiedQueueSummary,
  allowMobileDataDownloads: Boolean,
  onToggleAllowMobileData: (Boolean) -> Unit,
  onPauseItem: (String) -> Unit,
  onResumeItem: (String) -> Unit,
  onCancelItem: (String) -> Unit,
  onRetryItem: (String) -> Unit,
  onPauseAll: () -> Unit,
  onResumeAll: () -> Unit,
  onCancelAll: () -> Unit,
  onClearCompleted: () -> Unit,
  onRetryAllFailed: () -> Unit,
  onClose: () -> Unit,
) {
  BackHandler(onBack = onClose)

  CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
    Surface(
      color = MaterialTheme.colorScheme.background,
      modifier = Modifier
        .fillMaxSize()
        .testTag("downloads_manager_screen"),
    ) {
      Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
          Column {
            TopAppBar(
              title = {
                Column {
                  Text(
                    text = "التحميلات",
                    style = MaterialTheme.typography.titleLarge.copy(fontFamily = AmiriFontFamily),
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                  )
                  if (summary.totalCount > 0) {
                    Text(
                      text = "نشط: ${summary.activeCount + summary.queuedCount} • مكتمل: ${summary.completedCount}",
                      style = MaterialTheme.typography.labelSmall,
                      color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                  }
                }
              },
              navigationIcon = {
                IconButton(
                  onClick = onClose,
                  modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("downloads_manager_back_button"),
                ) {
                  Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "رجوع",
                    tint = MaterialTheme.colorScheme.primary,
                  )
                }
              },
              colors = TopAppBarDefaults.topAppBarColors(
                containerColor = MaterialTheme.colorScheme.surface,
              ),
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))
          }
        },
      ) { innerPadding ->
        Box(
          modifier = Modifier
            .fillMaxSize()
            .padding(innerPadding),
          contentAlignment = Alignment.TopCenter,
        ) {
          LazyColumn(
            modifier = Modifier
              .widthIn(max = 720.dp)
              .fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            // Mobile data download switch ("التحميل عبر بيانات الهاتف", default ON)
            item(key = "mobile_data_switch") {
              Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                modifier = Modifier.fillMaxWidth(),
              ) {
                Row(
                  modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                  Column(modifier = Modifier.weight(1f)) {
                    Text(
                      text = "التحميل عبر بيانات الهاتف",
                      style = MaterialTheme.typography.titleSmall,
                      fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                      text = "عند الإيقاف ينتظر الاستئناف التلقائي اتصال واي فاي، مع تنبيه عند تجاوز ٢٠٠ م.ب",
                      style = MaterialTheme.typography.bodySmall,
                      color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                  }
                  Spacer(Modifier.width(10.dp))
                  Switch(
                    checked = allowMobileDataDownloads,
                    onCheckedChange = onToggleAllowMobileData,
                    modifier = Modifier.testTag("allow_mobile_data_switch"),
                  )
                }
              }
            }

            // Summary & global controls card when queue has items
            if (items.isNotEmpty()) {
              item(key = "global_controls_summary") {
                UnifiedSummaryCard(
                  summary = summary,
                  onPauseAll = onPauseAll,
                  onResumeAll = onResumeAll,
                  onCancelAll = onCancelAll,
                  onClearCompleted = onClearCompleted,
                  onRetryAllFailed = onRetryAllFailed,
                )
              }
            }

            // Honest automatic recovery note
            item(key = "recovery_honesty_note") {
              Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.42f),
                modifier = Modifier.fillMaxWidth(),
              ) {
                Row(
                  modifier = Modifier.padding(12.dp),
                  verticalAlignment = Alignment.Top,
                  horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                  Icon(
                    imageVector = Icons.Filled.Info,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp),
                  )
                  Text(
                    text = "تُحفظ التقدمات والأجزاء تلقائياً وتُستكمل بعد انقطاع الإنترنت أو إعادة تشغيل الجهاز أو تحديث التطبيق. يتوقف الاستئناف التلقائي فقط عند إغلاق التطبيق قسراً (Force stop) أو مسح بياناته أو إطفاء الجهاز حتى إعادة الفتح أو التشغيل.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                  )
                }
              }
            }

            if (items.isEmpty()) {
              item(key = "empty_queue_state") {
                Surface(
                  shape = RoundedCornerShape(16.dp),
                  color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                  modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 24.dp),
                ) {
                  Column(
                    modifier = Modifier
                      .fillMaxWidth()
                      .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                  ) {
                    Icon(
                      imageVector = Icons.Filled.CloudDownload,
                      contentDescription = null,
                      tint = MaterialTheme.colorScheme.primary,
                      modifier = Modifier.size(44.dp),
                    )
                    Text(
                      text = "لا توجد تحميلات حالياً",
                      style = MaterialTheme.typography.titleMedium,
                      fontWeight = FontWeight.Bold,
                    )
                    Text(
                      text = "يمكنك تحديد عدة مصاحف أو قراء أو تفاسير أو أصوات مؤذنين وتحميلها معاً من الشاشات المخصصة.",
                      style = MaterialTheme.typography.bodySmall,
                      color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                  }
                }
              }
            } else {
              items(items, key = { it.id }) { item ->
                UnifiedDownloadItemCard(
                  item = item,
                  onPause = { onPauseItem(item.id) },
                  onResume = { onResumeItem(item.id) },
                  onCancel = { onCancelItem(item.id) },
                  onRetry = { onRetryItem(item.id) },
                )
              }
            }
          }
        }
      }
    }
  }
}

@Composable
private fun UnifiedSummaryCard(
  summary: UnifiedQueueSummary,
  onPauseAll: () -> Unit,
  onResumeAll: () -> Unit,
  onCancelAll: () -> Unit,
  onClearCompleted: () -> Unit,
  onRetryAllFailed: () -> Unit,
) {
  Surface(
    shape = RoundedCornerShape(16.dp),
    color = MaterialTheme.colorScheme.surfaceContainerLow,
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.18f)),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(14.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = "تقدم القائمة (${summary.overallPercent}%)",
          style = MaterialTheme.typography.titleSmall,
          fontWeight = FontWeight.Bold,
          color = MaterialTheme.colorScheme.primary,
        )
        val speedStr = DownloadNotificationHelper.formatSpeedArabic(summary.totalSpeedBytesPerSec)
        val concurrencyLabel = if (summary.adaptiveDegraded) {
          "تزامن تكيّفي: ${summary.currentMaxConcurrency}"
        } else {
          "تزامن: ${summary.currentMaxConcurrency}"
        }
        Text(
          text = if (speedStr.isNotEmpty()) "$speedStr • $concurrencyLabel" else concurrencyLabel,
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }

      LinearProgressIndicator(
        progress = { (summary.overallPercent / 100f).coerceIn(0f, 1f) },
        modifier = Modifier
          .fillMaxWidth()
          .height(6.dp)
          .clip(RoundedCornerShape(3.dp)),
      )

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        if (summary.hasRunnableOrWaitingWork) {
          OutlinedButton(
            onClick = onPauseAll,
            modifier = Modifier
              .weight(1f)
              .heightIn(min = 48.dp)
              .testTag("downloads_pause_all_button"),
          ) {
            Icon(Icons.Filled.Pause, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
            Text("إيقاف الكل", maxLines = 1)
          }
        }
        if (summary.pausedCount > 0 || summary.waitingNetworkCount > 0 || summary.waitingWifiCount > 0) {
          Button(
            onClick = onResumeAll,
            modifier = Modifier
              .weight(1f)
              .heightIn(min = 48.dp)
              .testTag("downloads_resume_all_button"),
          ) {
            Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
            Text("استئناف الكل", maxLines = 1)
          }
        }
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        if (summary.hasAnyActiveOrPausedOrWaiting) {
          TextButton(
            onClick = onCancelAll,
            modifier = Modifier
              .weight(1f)
              .heightIn(min = 48.dp)
              .testTag("downloads_cancel_all_button"),
          ) {
            Icon(Icons.Filled.DeleteSweep, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
            Text("إلغاء الكل", color = MaterialTheme.colorScheme.error)
          }
        }
        if (summary.completedCount > 0) {
          TextButton(
            onClick = onClearCompleted,
            modifier = Modifier
              .weight(1f)
              .heightIn(min = 48.dp)
              .testTag("downloads_clear_completed_button"),
          ) {
            Icon(Icons.Filled.CleaningServices, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
            Text("مسح المكتملة")
          }
        }
        if (summary.failedCount > 0) {
          FilledTonalButton(
            onClick = onRetryAllFailed,
            modifier = Modifier
              .weight(1f)
              .heightIn(min = 48.dp)
              .testTag("downloads_retry_failed_button"),
          ) {
            Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
            Text("إعادة الفاشلة")
          }
        }
      }
    }
  }
}

@Composable
private fun UnifiedDownloadItemCard(
  item: UnifiedDownloadItem,
  onPause: () -> Unit,
  onResume: () -> Unit,
  onCancel: () -> Unit,
  onRetry: () -> Unit,
) {
  val statusColor = when (item.status) {
    UnifiedDownloadStatus.COMPLETED -> MaterialTheme.colorScheme.primary
    UnifiedDownloadStatus.FAILED -> MaterialTheme.colorScheme.error
    UnifiedDownloadStatus.WAITING_FOR_NETWORK,
    UnifiedDownloadStatus.WAITING_FOR_WIFI -> MaterialTheme.colorScheme.tertiary
    UnifiedDownloadStatus.PAUSED -> MaterialTheme.colorScheme.onSurfaceVariant
    UnifiedDownloadStatus.DOWNLOADING,
    UnifiedDownloadStatus.QUEUED -> MaterialTheme.colorScheme.primary
  }

  Surface(
    shape = RoundedCornerShape(14.dp),
    color = MaterialTheme.colorScheme.surface,
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.16f)),
    modifier = Modifier
      .fillMaxWidth()
      .testTag("unified_download_item_${item.id}"),
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(14.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top,
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = "${item.kind.labelAr}${if (item.subtitleAr.isNotBlank()) " • ${item.subtitleAr}" else ""}",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          Text(
            text = item.titleAr,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
          )
        }
        Spacer(Modifier.width(8.dp))
        Surface(
          shape = RoundedCornerShape(8.dp),
          color = statusColor.copy(alpha = 0.12f),
        ) {
          Text(
            text = item.status.labelAr,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = statusColor,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
          )
        }
      }

      if (item.status != UnifiedDownloadStatus.COMPLETED) {
        if (item.expectedBytes > 0L || item.totalSubItems > 1 || item.status == UnifiedDownloadStatus.DOWNLOADING) {
          LinearProgressIndicator(
            progress = { item.progressFraction },
            modifier = Modifier
              .fillMaxWidth()
              .height(5.dp)
              .clip(RoundedCornerShape(3.dp)),
          )
        }
      }

      val downloadedText = if (item.downloadedBytes > 0L) {
        StoragePathSafety.formatBytesArabic(item.downloadedBytes)
      } else {
        "٠ م.ب"
      }
      val totalText = if (item.expectedBytes > 0L) {
        StoragePathSafety.formatBytesArabic(item.expectedBytes)
      } else {
        "الحجم غير معروف"
      }
      val subText = if (item.totalSubItems > 1) {
        " • ${item.completedSubItems}/${item.totalSubItems}"
      } else {
        ""
      }
      val speedText = if (item.status == UnifiedDownloadStatus.DOWNLOADING) {
        DownloadNotificationHelper.formatSpeedArabic(item.speedBytesPerSec).let {
          if (it.isNotEmpty()) " • $it" else ""
        }
      } else {
        ""
      }

      Text(
        text = "$downloadedText / $totalText (${item.progressPercent}%)$subText$speedText",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )

      if (item.failureReason.isNotBlank() &&
        (item.status == UnifiedDownloadStatus.FAILED ||
          item.status == UnifiedDownloadStatus.WAITING_FOR_NETWORK ||
          item.status == UnifiedDownloadStatus.WAITING_FOR_WIFI)
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          Icon(
            imageVector = if (item.status == UnifiedDownloadStatus.FAILED) Icons.Filled.ErrorOutline else Icons.Filled.WifiOff,
            contentDescription = null,
            tint = statusColor,
            modifier = Modifier.size(16.dp),
          )
          Text(
            text = item.failureReason,
            style = MaterialTheme.typography.labelSmall,
            color = statusColor,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        when (item.status) {
          UnifiedDownloadStatus.DOWNLOADING,
          UnifiedDownloadStatus.QUEUED -> {
            OutlinedButton(
              onClick = onPause,
              modifier = Modifier.heightIn(min = 48.dp),
            ) {
              Icon(Icons.Filled.Pause, contentDescription = null, modifier = Modifier.size(16.dp))
              Spacer(Modifier.width(4.dp))
              Text("إيقاف مؤقت")
            }
            TextButton(
              onClick = onCancel,
              modifier = Modifier.heightIn(min = 48.dp),
            ) {
              Icon(Icons.Filled.Cancel, contentDescription = null, modifier = Modifier.size(16.dp))
              Spacer(Modifier.width(4.dp))
              Text("إلغاء", color = MaterialTheme.colorScheme.error)
            }
          }
          UnifiedDownloadStatus.PAUSED,
          UnifiedDownloadStatus.WAITING_FOR_NETWORK,
          UnifiedDownloadStatus.WAITING_FOR_WIFI -> {
            FilledTonalButton(
              onClick = onResume,
              modifier = Modifier.heightIn(min = 48.dp),
            ) {
              Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
              Spacer(Modifier.width(4.dp))
              Text("استئناف")
            }
            TextButton(
              onClick = onCancel,
              modifier = Modifier.heightIn(min = 48.dp),
            ) {
              Text("إلغاء", color = MaterialTheme.colorScheme.error)
            }
          }
          UnifiedDownloadStatus.FAILED -> {
            FilledTonalButton(
              onClick = onRetry,
              modifier = Modifier.heightIn(min = 48.dp),
            ) {
              Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
              Spacer(Modifier.width(4.dp))
              Text("إعادة المحاولة")
            }
            TextButton(
              onClick = onCancel,
              modifier = Modifier.heightIn(min = 48.dp),
            ) {
              Text("حذف", color = MaterialTheme.colorScheme.error)
            }
          }
          UnifiedDownloadStatus.COMPLETED -> {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
              Icon(
                imageVector = Icons.Filled.CheckCircle,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp),
              )
              Text(
                text = "تم التحميل",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
              )
            }
          }
        }
      }
    }
  }
}
