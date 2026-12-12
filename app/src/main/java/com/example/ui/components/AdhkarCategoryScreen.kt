package com.example.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.FormatListBulleted
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.adhkar.AdhkarCategory
import com.example.data.adhkar.AdhkarItem
import com.example.ui.theme.AmiriFontFamily
import com.example.ui.theme.QabasatNightGold
import com.example.viewmodel.AdhkarUiState
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdhkarCategoryScreen(
  category: AdhkarCategory,
  uiState: AdhkarUiState,
  initialItemId: String? = null,
  onBack: () -> Unit,
  onOpenSettings: () -> Unit,
  onFontSizeChange: (Float) -> Unit,
  onToggleCategoryFavorite: (String) -> Unit,
  onToggleListViewMode: (Boolean) -> Unit,
  onTapCounter: (item: AdhkarItem, onCompleted: () -> Unit) -> Unit,
  onResetItemCounter: (String) -> Unit,
  onResetCategoryCounters: () -> Unit,
  onSetCustomTarget: (itemId: String, target: Int?) -> Unit,
  onToggleItemFavorite: (String) -> Unit,
  onUpsertUserItem: (existingItemId: String?, textAr: String, targetCount: Int, noteAr: String?) -> Unit,
  onDeleteUserItem: (itemId: String) -> Unit,
) {
  BackHandler(onBack = onBack)
  val context = LocalContext.current
  val haptic = LocalHapticFeedback.current
  val coroutineScope = rememberCoroutineScope()

  val items = category.items
  val isListMode = uiState.settings.isListViewMode
  val isCategoryFav = uiState.persisted.favoriteCategoryIds.contains(category.id)
  val progress = uiState.categoryProgress[category.id]
  val isCategoryCompleted = progress?.isCompleted == true

  val initialIndex = remember(category.id, initialItemId, items.size) {
    if (initialItemId == null || items.isEmpty()) 0
    else items.indexOfFirst { it.id == initialItemId }.coerceAtLeast(0)
  }

  var showTextSizeBar by remember { mutableStateOf(false) }
  var virtueSheetItem by remember { mutableStateOf<AdhkarItem?>(null) }
  var sourceSheetItem by remember { mutableStateOf<AdhkarItem?>(null) }
  var editingTargetItem by remember { mutableStateOf<AdhkarItem?>(null) }
  var showAddUserItemDialog by remember { mutableStateOf(false) }
  var editingUserItem by remember { mutableStateOf<AdhkarItem?>(null) }
  var deletingUserItem by remember { mutableStateOf<AdhkarItem?>(null) }

  CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
    Surface(
      color = MaterialTheme.colorScheme.background,
      modifier = Modifier
        .fillMaxSize()
        .testTag("adhkar_category_screen"),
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
                    text = category.titleAr,
                    style = MaterialTheme.typography.titleMedium.copy(fontFamily = AmiriFontFamily),
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                  Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                  ) {
                    if (category.isUserAdded) {
                      Text(
                        text = "من إضافتك",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.secondary,
                      )
                    }
                    if (isCategoryCompleted) {
                      Text(
                        text = "تم الباب ✓",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                      )
                    } else if (progress != null && progress.totalCountableItems > 0) {
                      Text(
                        text = "${progress.completedItems} / ${progress.totalCountableItems}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                      )
                    }
                  }
                }
              },
              navigationIcon = {
                IconButton(
                  onClick = onBack,
                  modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("adhkar_category_back"),
                ) {
                  Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "رجوع",
                    tint = MaterialTheme.colorScheme.primary,
                  )
                }
              },
              actions = {
                IconButton(
                  onClick = { showTextSizeBar = !showTextSizeBar },
                  modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("adhkar_text_size_toggle"),
                ) {
                  Icon(
                    imageVector = Icons.Filled.TextFields,
                    contentDescription = "حجم الخط",
                    tint = if (showTextSizeBar) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                  )
                }
                IconButton(
                  onClick = { onToggleListViewMode(!isListMode) },
                  modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("adhkar_view_mode_toggle"),
                ) {
                  Icon(
                    imageVector = if (isListMode) Icons.Filled.GridView else Icons.AutoMirrored.Filled.FormatListBulleted,
                    contentDescription = if (isListMode) "عرض بطاقة واحدة" else "عرض القائمة",
                    tint = MaterialTheme.colorScheme.onSurface,
                  )
                }
                IconButton(
                  onClick = { onToggleCategoryFavorite(category.id) },
                  modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("adhkar_category_favorite_toggle"),
                ) {
                  Icon(
                    imageVector = if (isCategoryFav) Icons.Filled.Star else Icons.Outlined.StarBorder,
                    contentDescription = if (isCategoryFav) "إزالة الباب من المفضلة" else "إضافة الباب للمفضلة",
                    tint = if (isCategoryFav) QabasatNightGold else MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
                IconButton(
                  onClick = onOpenSettings,
                  modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("adhkar_category_settings_button"),
                ) {
                  Icon(
                    imageVector = Icons.Filled.Settings,
                    contentDescription = "إعدادات الأذكار",
                    tint = MaterialTheme.colorScheme.onSurface,
                  )
                }
              },
              colors = TopAppBarDefaults.topAppBarColors(
                containerColor = MaterialTheme.colorScheme.surface,
              ),
            )

            AnimatedVisibility(visible = showTextSizeBar) {
              Surface(
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                modifier = Modifier
                  .fillMaxWidth()
                  .testTag("adhkar_inline_text_size_bar"),
              ) {
                Row(
                  modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 6.dp),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                  IconButton(
                    onClick = { onFontSizeChange((uiState.settings.fontSizeSp - 2f).coerceAtLeast(16f)) },
                    modifier = Modifier.minimumInteractiveComponentSize(),
                  ) {
                    Icon(Icons.Filled.Remove, contentDescription = "تصغير الخط")
                  }
                  Slider(
                    value = uiState.settings.fontSizeSp,
                    onValueChange = onFontSizeChange,
                    valueRange = 16f..36f,
                    steps = 9,
                    modifier = Modifier.weight(1f),
                  )
                  IconButton(
                    onClick = { onFontSizeChange((uiState.settings.fontSizeSp + 2f).coerceAtMost(36f)) },
                    modifier = Modifier.minimumInteractiveComponentSize(),
                  ) {
                    Icon(Icons.Filled.Add, contentDescription = "تكبير الخط")
                  }
                  Text(
                    text = "${uiState.settings.fontSizeSp.roundToInt()}",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                  )
                }
              }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
          }
        },
      ) { innerPadding ->
        Box(
          modifier = Modifier
            .fillMaxSize()
            .padding(innerPadding),
          contentAlignment = Alignment.TopCenter,
        ) {
          Column(
            modifier = Modifier
              .widthIn(max = 780.dp)
              .fillMaxSize(),
          ) {
            if (category.isUserAdded) {
              Row(
                modifier = Modifier
                  .fillMaxWidth()
                  .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                FilledTonalButton(
                  onClick = { showAddUserItemDialog = true },
                  modifier = Modifier.testTag("user_adhkar_add_item_button"),
                ) {
                  Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                  Spacer(Modifier.width(6.dp))
                  Text("إضافة ذكر")
                }
                if (items.any { !it.isInfoOnly }) {
                  TextButton(onClick = onResetCategoryCounters) {
                    Icon(Icons.Filled.RestartAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("تصفير الباب")
                  }
                }
              }
            }

            if (items.isEmpty()) {
              Box(
                modifier = Modifier
                  .fillMaxSize()
                  .padding(24.dp),
                contentAlignment = Alignment.Center,
              ) {
                Column(
                  horizontalAlignment = Alignment.CenterHorizontally,
                  verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                  Text(
                    text = if (category.isUserAdded) "لا توجد أذكار في هذا الباب بعد" else "لا توجد عناصر في هذا الباب",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                  if (category.isUserAdded) {
                    Button(onClick = { showAddUserItemDialog = true }) {
                      Icon(Icons.Filled.Add, contentDescription = null)
                      Spacer(Modifier.width(6.dp))
                      Text("أضف أول ذكر")
                    }
                  }
                }
              }
            } else if (!isListMode) {
              val pagerState = rememberPagerState(
                initialPage = initialIndex.coerceIn(0, (items.size - 1).coerceAtLeast(0)),
                pageCount = { items.size },
              )
              LaunchedEffect(category.id, initialItemId) {
                if (initialIndex in items.indices && pagerState.currentPage != initialIndex) {
                  pagerState.scrollToPage(initialIndex)
                }
              }

              Column(
                modifier = Modifier
                  .fillMaxSize()
                  .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
              ) {
                PagerNavigationHeader(
                  currentIndex = pagerState.currentPage,
                  totalCount = items.size,
                  onPrev = {
                    val prev = (pagerState.currentPage - 1).coerceAtLeast(0)
                    coroutineScope.launch { pagerState.animateScrollToPage(prev) }
                  },
                  onNext = {
                    val next = (pagerState.currentPage + 1).coerceAtMost(items.lastIndex)
                    coroutineScope.launch { pagerState.animateScrollToPage(next) }
                  },
                )

                HorizontalPager(
                  state = pagerState,
                  modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .testTag("adhkar_pager"),
                  pageSpacing = 12.dp,
                ) { pageIdx ->
                  val item = items[pageIdx]
                  Column(
                    modifier = Modifier
                      .fillMaxSize()
                      .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                  ) {
                    DhikrCard(
                      item = item,
                      uiState = uiState,
                      cardIndexLabel = "${pageIdx + 1} / ${items.size}",
                      onTapCounter = {
                        if (uiState.settings.hapticOnTap) {
                          haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        }
                        onTapCounter(item) {
                          if (uiState.settings.hapticOnTap) {
                            triggerCompletionVibration(context, haptic)
                          }
                          if (uiState.settings.autoAdvanceOnComplete && pageIdx < items.lastIndex) {
                            coroutineScope.launch {
                              delay(320L)
                              if (pagerState.currentPage == pageIdx) {
                                pagerState.animateScrollToPage(pageIdx + 1)
                              }
                            }
                          }
                        }
                      },
                      onOpenVirtue = if (item.hasVirtue) { { virtueSheetItem = item } } else null,
                      onOpenSource = if (item.hasSourceRef) { { sourceSheetItem = item } } else null,
                      onCopy = { copyDhikrText(context, item.textAr) },
                      onShare = { shareDhikrText(context, category.titleAr, item.textAr) },
                      onToggleFavorite = { onToggleItemFavorite(item.id) },
                      onResetCounter = { onResetItemCounter(item.id) },
                      onEditTarget = { editingTargetItem = item },
                      onEditUserItem = if (item.isUserAdded) { { editingUserItem = item } } else null,
                      onDeleteUserItem = if (item.isUserAdded) { { deletingUserItem = item } } else null,
                    )

                    if (category.notesAr.isNotEmpty() && pageIdx == items.lastIndex) {
                      CategoryNotesCollapsible(notesAr = category.notesAr)
                    }
                    Spacer(Modifier.height(12.dp))
                  }
                }
              }
            } else {
              val listState = rememberLazyListState()
              LaunchedEffect(category.id, initialItemId) {
                if (initialIndex in items.indices && initialIndex > 0) {
                  listState.scrollToItem(initialIndex)
                }
              }

              LazyColumn(
                state = listState,
                modifier = Modifier
                  .fillMaxSize()
                  .padding(horizontal = 14.dp)
                  .testTag("adhkar_list_view"),
                contentPadding = PaddingValues(top = 10.dp, bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
              ) {
                itemsIndexed(
                  items = items,
                  key = { _, item -> item.id },
                ) { idx, item ->
                  DhikrCard(
                    item = item,
                    uiState = uiState,
                    cardIndexLabel = "${idx + 1} / ${items.size}",
                    onTapCounter = {
                      if (uiState.settings.hapticOnTap) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                      }
                      onTapCounter(item) {
                        if (uiState.settings.hapticOnTap) {
                          triggerCompletionVibration(context, haptic)
                        }
                        if (uiState.settings.autoAdvanceOnComplete && idx < items.lastIndex) {
                          coroutineScope.launch {
                            delay(280L)
                            listState.animateScrollToItem(idx + 1)
                          }
                        }
                      }
                    },
                    onOpenVirtue = if (item.hasVirtue) { { virtueSheetItem = item } } else null,
                    onOpenSource = if (item.hasSourceRef) { { sourceSheetItem = item } } else null,
                    onCopy = { copyDhikrText(context, item.textAr) },
                    onShare = { shareDhikrText(context, category.titleAr, item.textAr) },
                    onToggleFavorite = { onToggleItemFavorite(item.id) },
                    onResetCounter = { onResetItemCounter(item.id) },
                    onEditTarget = { editingTargetItem = item },
                    onEditUserItem = if (item.isUserAdded) { { editingUserItem = item } } else null,
                    onDeleteUserItem = if (item.isUserAdded) { { deletingUserItem = item } } else null,
                  )
                }

                if (category.notesAr.isNotEmpty()) {
                  item(key = "category_notes_footer") {
                    CategoryNotesCollapsible(notesAr = category.notesAr)
                  }
                }
              }
            }
          }
        }
      }
    }
  }

  virtueSheetItem?.let { item ->
    AdhkarVirtueBottomSheet(
      item = item,
      showEnglish = uiState.settings.showEnglishAndTransliteration,
      onDismiss = { virtueSheetItem = null },
    )
  }

  sourceSheetItem?.let { item ->
    AdhkarSourceBottomSheet(
      item = item,
      showEnglish = uiState.settings.showEnglishAndTransliteration,
      onDismiss = { sourceSheetItem = null },
    )
  }

  editingTargetItem?.let { targetItem ->
    EditTargetCountDialog(
      item = targetItem,
      currentTarget = uiState.effectiveTargetFor(targetItem),
      isCustomTarget = uiState.isCustomTargetFor(targetItem),
      onSaveTarget = { newVal -> onSetCustomTarget(targetItem.id, newVal) },
      onResetToDefault = { onSetCustomTarget(targetItem.id, null) },
      onDismiss = { editingTargetItem = null },
    )
  }

  if (showAddUserItemDialog) {
    UserAdhkarItemDialog(
      isEditing = false,
      onSave = { text, count, note -> onUpsertUserItem(null, text, count, note) },
      onDismiss = { showAddUserItemDialog = false },
    )
  }

  editingUserItem?.let { item ->
    UserAdhkarItemDialog(
      initialText = item.textAr,
      initialCount = item.count,
      initialNote = item.footnotesAr.firstOrNull().orEmpty(),
      isEditing = true,
      onSave = { text, count, note -> onUpsertUserItem(item.id, text, count, note) },
      onDismiss = { editingUserItem = null },
    )
  }

  deletingUserItem?.let { item ->
    AlertDialog(
      onDismissRequest = { deletingUserItem = null },
      title = { Text("حذف الذكر") },
      text = { Text("هل تريد حذف هذا الذكر من أذكارك؟") },
      confirmButton = {
        TextButton(
          onClick = {
            onDeleteUserItem(item.id)
            deletingUserItem = null
          },
          colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
        ) {
          Text("حذف")
        }
      },
      dismissButton = {
        TextButton(onClick = { deletingUserItem = null }) {
          Text("إلغاء")
        }
      },
    )
  }
}

@Composable
private fun PagerNavigationHeader(
  currentIndex: Int,
  totalCount: Int,
  onPrev: () -> Unit,
  onNext: () -> Unit,
) {
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .padding(horizontal = 4.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.SpaceBetween,
  ) {
    IconButton(
      onClick = onPrev,
      enabled = currentIndex > 0,
      modifier = Modifier
        .minimumInteractiveComponentSize()
        .testTag("adhkar_pager_prev"),
    ) {
      Icon(
        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
        contentDescription = "الذكر السابق",
      )
    }

    Column(
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(6.dp),
      modifier = Modifier.weight(1f),
    ) {
      Surface(
        shape = RoundedCornerShape(999.dp),
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
      ) {
        Text(
          text = "${currentIndex + 1} / $totalCount",
          style = MaterialTheme.typography.labelLarge,
          fontWeight = FontWeight.Bold,
          color = MaterialTheme.colorScheme.onPrimaryContainer,
          modifier = Modifier
            .padding(horizontal = 14.dp, vertical = 4.dp)
            .testTag("adhkar_pager_badge"),
        )
      }

      val maxDots = 9
      val startDot = if (totalCount <= maxDots) 0
      else (currentIndex - maxDots / 2).coerceIn(0, totalCount - maxDots)
      val endDot = minOf(totalCount, startDot + maxDots)
      Row(
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        for (dotIdx in startDot until endDot) {
          val active = dotIdx == currentIndex
          Box(
            modifier = Modifier
              .size(if (active) 9.dp else 6.dp)
              .clip(CircleShape)
              .background(
                if (active) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.outline.copy(alpha = 0.45f),
              ),
          )
        }
      }
    }

    IconButton(
      onClick = onNext,
      enabled = currentIndex < totalCount - 1,
      modifier = Modifier
        .minimumInteractiveComponentSize()
        .testTag("adhkar_pager_next"),
    ) {
      Icon(
        imageVector = Icons.AutoMirrored.Filled.ArrowForward,
        contentDescription = "الذكر التالي",
      )
    }
  }
}

@Composable
private fun DhikrCard(
  item: AdhkarItem,
  uiState: AdhkarUiState,
  cardIndexLabel: String,
  onTapCounter: () -> Unit,
  onOpenVirtue: (() -> Unit)?,
  onOpenSource: (() -> Unit)?,
  onCopy: () -> Unit,
  onShare: () -> Unit,
  onToggleFavorite: () -> Unit,
  onResetCounter: () -> Unit,
  onEditTarget: () -> Unit,
  onEditUserItem: (() -> Unit)? = null,
  onDeleteUserItem: (() -> Unit)? = null,
) {
  val isFav = uiState.persisted.favoriteItemIds.contains(item.id)
  val isInfo = item.isInfoOnly
  val remaining = uiState.remainingCountFor(item)
  val effectiveTarget = uiState.effectiveTargetFor(item)
  val completedTaps = uiState.completedTapsFor(item.id)
  val isCustomTarget = uiState.isCustomTargetFor(item)
  val isCompleted = uiState.isItemCompleted(item)
  val showEnglishAndTranslit = uiState.settings.showEnglishAndTransliteration
  var menuExpanded by remember { mutableStateOf(false) }

  val cardBorderColor = if (isCompleted) {
    MaterialTheme.colorScheme.primary.copy(alpha = 0.58f)
  } else {
    MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)
  }

  Surface(
    shape = RoundedCornerShape(18.dp),
    color = if (isCompleted) {
      MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.22f)
    } else {
      MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
    },
    border = BorderStroke(1.dp, cardBorderColor),
    modifier = Modifier
      .fillMaxWidth()
      .testTag("dhikr_card_${item.id}"),
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      // Card top metadata + actions row
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Row(
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Surface(
            shape = RoundedCornerShape(8.dp),
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.7f),
          ) {
            Text(
              text = cardIndexLabel,
              style = MaterialTheme.typography.labelMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            )
          }
          if (item.isUserAdded) {
            Surface(
              shape = RoundedCornerShape(8.dp),
              color = MaterialTheme.colorScheme.secondaryContainer,
            ) {
              Text(
                text = "من إضافتك",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
              )
            }
          }
          if (isCompleted) {
            Icon(
              imageVector = Icons.Filled.CheckCircle,
              contentDescription = "تم إكمال الذكر",
              tint = MaterialTheme.colorScheme.primary,
              modifier = Modifier
                .size(20.dp)
                .testTag("dhikr_done_icon_${item.id}"),
            )
          }
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
          IconButton(
            onClick = onToggleFavorite,
            modifier = Modifier
              .minimumInteractiveComponentSize()
              .testTag("dhikr_favorite_${item.id}"),
          ) {
            Icon(
              imageVector = if (isFav) Icons.Filled.Star else Icons.Outlined.StarBorder,
              contentDescription = if (isFav) "إزالة من المفضلة" else "إضافة للمفضلة",
              tint = if (isFav) QabasatNightGold else MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }

          Box {
            IconButton(
              onClick = { menuExpanded = true },
              modifier = Modifier
                .minimumInteractiveComponentSize()
                .testTag("dhikr_menu_${item.id}"),
            ) {
              Icon(
                imageVector = Icons.Filled.MoreVert,
                contentDescription = "المزيد",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            DropdownMenu(
              expanded = menuExpanded,
              onDismissRequest = { menuExpanded = false },
            ) {
              DropdownMenuItem(
                text = { Text("نسخ") },
                leadingIcon = { Icon(Icons.Filled.ContentCopy, contentDescription = null) },
                onClick = {
                  menuExpanded = false
                  onCopy()
                },
              )
              DropdownMenuItem(
                text = { Text("مشاركة") },
                leadingIcon = { Icon(Icons.Filled.Share, contentDescription = null) },
                onClick = {
                  menuExpanded = false
                  onShare()
                },
              )
              DropdownMenuItem(
                text = { Text(if (isFav) "إزالة من المفضلة" else "إضافة للمفضلة") },
                leadingIcon = {
                  Icon(
                    imageVector = if (isFav) Icons.Filled.Star else Icons.Outlined.StarBorder,
                    contentDescription = null,
                  )
                },
                onClick = {
                  menuExpanded = false
                  onToggleFavorite()
                },
              )
              if (!isInfo) {
                DropdownMenuItem(
                  text = { Text("تصفير العدّاد") },
                  leadingIcon = { Icon(Icons.Filled.RestartAlt, contentDescription = null) },
                  onClick = {
                    menuExpanded = false
                    onResetCounter()
                  },
                )
                DropdownMenuItem(
                  text = { Text("تعديل العدد") },
                  leadingIcon = { Icon(Icons.Filled.Edit, contentDescription = null) },
                  onClick = {
                    menuExpanded = false
                    onEditTarget()
                  },
                )
              }
              if (onEditUserItem != null) {
                DropdownMenuItem(
                  text = { Text("تعديل الذكر") },
                  leadingIcon = { Icon(Icons.Filled.Edit, contentDescription = null) },
                  onClick = {
                    menuExpanded = false
                    onEditUserItem()
                  },
                )
              }
              if (onDeleteUserItem != null) {
                DropdownMenuItem(
                  text = { Text("حذف الذكر") },
                  leadingIcon = { Icon(Icons.Filled.DeleteOutline, contentDescription = null) },
                  onClick = {
                    menuExpanded = false
                    onDeleteUserItem()
                  },
                )
              }
            }
          }
        }
      }

      // 1) Arabic text (strictly verbatim from JSON)
      val fontSize = uiState.settings.fontSizeSp.sp
      val lineHeight = (uiState.settings.fontSizeSp * 1.7f).sp
      Text(
        text = item.textAr,
        style = MaterialTheme.typography.bodyLarge.copy(
          fontFamily = AmiriFontFamily,
          fontSize = fontSize,
          lineHeight = lineHeight,
        ),
        color = MaterialTheme.colorScheme.onSurface,
        textAlign = TextAlign.Start,
        modifier = Modifier
          .fillMaxWidth()
          .testTag("dhikr_text_${item.id}"),
      )

      // 2) English translation below textAr, then 3) Transliteration below textEn
      if (showEnglishAndTranslit && (!item.textEn.isNullOrBlank() || !item.translit.isNullOrBlank())) {
        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
          Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            if (!item.textEn.isNullOrBlank()) {
              Text(
                text = item.textEn,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier
                  .fillMaxWidth()
                  .testTag("dhikr_text_en_${item.id}"),
              )
            }
            if (!item.translit.isNullOrBlank()) {
              Text(
                text = item.translit,
                style = MaterialTheme.typography.bodySmall.copy(fontStyle = FontStyle.Italic),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                  .fillMaxWidth()
                  .testTag("dhikr_translit_${item.id}"),
              )
            }
          }
        }
      }

      // Hint and condition notes from JSON
      if (!item.countAuto && !item.countHintAr.isNullOrBlank()) {
        Surface(
          shape = RoundedCornerShape(10.dp),
          color = MaterialTheme.colorScheme.primary.copy(alpha = 0.08f),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Text(
            text = "العدد في النص: ${item.countHintAr}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
          )
        }
      }

      if (!item.countConditionAr.isNullOrBlank()) {
        Text(
          text = item.countConditionAr,
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.secondary,
          modifier = Modifier.fillMaxWidth(),
        )
      }

      if (item.footnotesAr.isNotEmpty()) {
        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
          item.footnotesAr.forEach { fn ->
            Text(
              text = fn,
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.fillMaxWidth(),
            )
          }
        }
      }

      // Virtue & Source buttons (hidden completely if field is missing/empty)
      if (onOpenVirtue != null || onOpenSource != null) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          if (onOpenVirtue != null) {
            OutlinedButton(
              onClick = onOpenVirtue,
              shape = RoundedCornerShape(12.dp),
              modifier = Modifier
                .weight(1f)
                .heightIn(min = 48.dp)
                .testTag("dhikr_virtue_btn_${item.id}"),
            ) {
              Icon(Icons.Filled.Info, contentDescription = null, modifier = Modifier.size(16.dp))
              Spacer(Modifier.width(6.dp))
              Text("الفضل")
            }
          }
          if (onOpenSource != null) {
            OutlinedButton(
              onClick = onOpenSource,
              shape = RoundedCornerShape(12.dp),
              modifier = Modifier
                .weight(1f)
                .heightIn(min = 48.dp)
                .testTag("dhikr_source_btn_${item.id}"),
            ) {
              Icon(Icons.AutoMirrored.Filled.MenuBook, contentDescription = null, modifier = Modifier.size(16.dp))
              Spacer(Modifier.width(6.dp))
              Text("المصدر")
            }
          }
        }
      }

      // Counter + repetition description + reset button (completely omitted for kind == "info")
      if (!isInfo) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          val hasDescAr = !item.countDescAr.isNullOrBlank()
          val hasDescEn = showEnglishAndTranslit && !item.countDescEn.isNullOrBlank()
          if (hasDescAr || hasDescEn) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              if (hasDescAr) {
                Text(
                  text = item.countDescAr!!,
                  style = MaterialTheme.typography.labelLarge,
                  color = MaterialTheme.colorScheme.primary,
                  fontWeight = FontWeight.SemiBold,
                )
              }
              if (hasDescEn) {
                Text(
                  text = item.countDescEn!!,
                  style = MaterialTheme.typography.labelMedium,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            }
          }

          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Button(
              onClick = onTapCounter,
              shape = RoundedCornerShape(14.dp),
              colors = ButtonDefaults.buttonColors(
                containerColor = if (isCompleted) {
                  MaterialTheme.colorScheme.secondaryContainer
                } else {
                  MaterialTheme.colorScheme.primary
                },
                contentColor = if (isCompleted) {
                  MaterialTheme.colorScheme.onSecondaryContainer
                } else {
                  MaterialTheme.colorScheme.onPrimary
                },
              ),
              modifier = Modifier
                .weight(1f)
                .heightIn(min = 54.dp)
                .testTag("dhikr_counter_button_${item.id}"),
            ) {
              if (isCompleted) {
                Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                  text = "تم",
                  style = MaterialTheme.typography.titleMedium,
                  fontWeight = FontWeight.Bold,
                )
              } else {
                Text(
                  text = "$remaining • ${formatRemainingLabel(remaining)}",
                  style = MaterialTheme.typography.titleMedium,
                  fontWeight = FontWeight.Bold,
                )
              }
            }

            OutlinedButton(
              onClick = onResetCounter,
              enabled = completedTaps > 0,
              shape = RoundedCornerShape(14.dp),
              contentPadding = PaddingValues(horizontal = 12.dp),
              modifier = Modifier
                .heightIn(min = 54.dp)
                .testTag("dhikr_reset_btn_${item.id}"),
            ) {
              Icon(
                imageVector = Icons.Filled.RestartAlt,
                contentDescription = "تصفير العدّاد",
                modifier = Modifier.size(20.dp),
              )
            }
          }

          if (isCustomTarget) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.Center,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Surface(
                shape = RoundedCornerShape(999.dp),
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
              ) {
                Text(
                  text = "معدّل ($effectiveTarget)",
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.primary,
                  modifier = Modifier
                    .padding(horizontal = 10.dp, vertical = 2.dp)
                    .testTag("dhikr_custom_target_badge_${item.id}"),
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
private fun CategoryNotesCollapsible(notesAr: List<String>) {
  var expanded by remember { mutableStateOf(false) }

  Surface(
    shape = RoundedCornerShape(14.dp),
    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)),
    modifier = Modifier
      .fillMaxWidth()
      .testTag("adhkar_category_notes_section"),
  ) {
    Column(modifier = Modifier.fillMaxWidth()) {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .heightIn(min = 48.dp)
          .clickable { expanded = !expanded }
          .padding(horizontal = 14.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = "المصادر والحواشي",
          style = MaterialTheme.typography.titleSmall,
          fontWeight = FontWeight.Bold,
          color = MaterialTheme.colorScheme.primary,
        )
        Icon(
          imageVector = if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
          contentDescription = if (expanded) "طي المصادر" else "توسيع المصادر",
          tint = MaterialTheme.colorScheme.primary,
        )
      }

      AnimatedVisibility(visible = expanded) {
        Column(
          modifier = Modifier
            .fillMaxWidth()
            .padding(start = 14.dp, end = 14.dp, bottom = 12.dp),
          verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          notesAr.forEach { note ->
            Text(
              text = note,
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      }
    }
  }
}

private fun formatRemainingLabel(remaining: Int): String {
  return when (remaining) {
    1 -> "مرة واحدة"
    2 -> "مرتان"
    in 3..10 -> "$remaining مرات"
    else -> "$remaining مرة"
  }
}

private fun triggerCompletionVibration(
  context: Context,
  haptic: androidx.compose.ui.hapticfeedback.HapticFeedback,
) {
  haptic.performHapticFeedback(HapticFeedbackType.LongPress)
  runCatching {
    val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
      val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
      vm?.defaultVibrator
    } else {
      @Suppress("DEPRECATION")
      context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
    }
    if (vibrator?.hasVibrator() == true) {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        vibrator.vibrate(VibrationEffect.createOneShot(28L, VibrationEffect.DEFAULT_AMPLITUDE))
      } else {
        @Suppress("DEPRECATION")
        vibrator.vibrate(28L)
      }
    }
  }
}

private fun copyDhikrText(context: Context, text: String) {
  val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
  clipboard?.setPrimaryClip(ClipData.newPlainText("ذكر", text))
  Toast.makeText(context, "تم نسخ الذكر", Toast.LENGTH_SHORT).show()
}

private fun shareDhikrText(context: Context, categoryTitle: String, text: String) {
  val shareIntent = Intent(Intent.ACTION_SEND).apply {
    type = "text/plain"
    putExtra(Intent.EXTRA_SUBJECT, categoryTitle)
    putExtra(Intent.EXTRA_TEXT, "$categoryTitle\n\n$text")
  }
  context.startActivity(Intent.createChooser(shareIntent, "مشاركة الذكر"))
}
