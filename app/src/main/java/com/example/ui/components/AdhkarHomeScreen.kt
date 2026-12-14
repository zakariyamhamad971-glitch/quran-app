package com.example.ui.components

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.NightsStay
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RadioButtonChecked
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.adhkar.AdhkarCategory
import com.example.data.adhkar.AdhkarGroup
import com.example.data.adhkar.AdhkarPeriod
import com.example.data.adhkar.CategoryProgressSummary
import com.example.data.prayer.DailyPrayerTimesRecord
import com.example.ui.icons.QabasatIcons
import com.example.ui.theme.AmiriFontFamily
import com.example.ui.theme.QabasatNightGold
import com.example.viewmodel.AdhkarUiState
import com.example.viewmodel.AdhkarViewModel
import com.example.viewmodel.FavoriteDhikrEntry
import kotlinx.coroutines.delay

private enum class AdhkarHubSubPage {
  GROUPS,
  GROUP_CATEGORIES,
  FAVORITES,
  USER_ADHKAR,
}

@Composable
fun AdhkarHomeScreen(
  uiState: AdhkarUiState,
  navState: AdhkarNavState = rememberAdhkarNavState(),
  todayPrayerRecord: DailyPrayerTimesRecord? = null,
  applyBottomNavInsets: Boolean,
  onSearchQueryChanged: (String) -> Unit,
  onRetryLoad: () -> Unit,
  onOpenCategory: (categoryId: String, initialItemId: String?) -> Unit,
  onToggleFavoriteCategory: (String) -> Unit,
  onToggleFavoriteItem: (String) -> Unit,
  onCreateUserCategory: (String) -> Unit,
  onRenameUserCategory: (categoryId: String, newTitle: String) -> Unit,
  onDeleteUserCategory: (AdhkarCategory) -> Unit,
  onOpenSettings: () -> Unit,
  onOpenTasbih: (() -> Unit)? = null,
) {
  var manualPeriodOverride by rememberSaveable { mutableStateOf<AdhkarPeriod?>(null) }

  var nowEpochMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
  LaunchedEffect(Unit) {
    while (true) {
      nowEpochMs = System.currentTimeMillis()
      delay(30_000L)
    }
  }

  var showCreateUserCatDialog by remember { mutableStateOf(false) }
  var renamingUserCategory by remember { mutableStateOf<AdhkarCategory?>(null) }
  var deletingUserCategory by remember { mutableStateOf<AdhkarCategory?>(null) }

  val activeHubRoute = navState.activeHubRoute
  val subPage = when (activeHubRoute) {
    AdhkarRoute.Home -> AdhkarHubSubPage.GROUPS
    is AdhkarRoute.GroupCategories -> AdhkarHubSubPage.GROUP_CATEGORIES
    AdhkarRoute.Favorites -> AdhkarHubSubPage.FAVORITES
    AdhkarRoute.UserAdhkar -> AdhkarHubSubPage.USER_ADHKAR
    is AdhkarRoute.Category -> AdhkarHubSubPage.GROUPS
  }
  val selectedGroupId = (activeHubRoute as? AdhkarRoute.GroupCategories)?.groupId

  BackHandler(enabled = subPage != AdhkarHubSubPage.GROUPS) {
    navState.pop()
  }

  val catalog = uiState.catalog
  val selectedGroup = remember(catalog, selectedGroupId) {
    catalog?.groups?.firstOrNull { it.id == selectedGroupId }
  }
  val autoPeriod = remember(todayPrayerRecord, nowEpochMs) {
    AdhkarViewModel.resolveAutomaticPeriod(todayPrayerRecord, nowEpochMs)
  }

  CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
    Surface(
      color = MaterialTheme.colorScheme.background,
      modifier = Modifier
        .fillMaxSize()
        .testTag("adhkar_home_screen"),
    ) {
      Box(
        modifier = Modifier
          .fillMaxSize()
          .windowInsetsPadding(WindowInsets.statusBars)
          .then(if (applyBottomNavInsets) Modifier.windowInsetsPadding(WindowInsets.navigationBars) else Modifier),
        contentAlignment = Alignment.TopCenter,
      ) {
        Column(
          modifier = Modifier
            .widthIn(max = 780.dp)
            .fillMaxSize(),
        ) {
          AdhkarHubTopBar(
            subPage = subPage,
            group = selectedGroup,
            isRefreshing = uiState.isRefreshing,
            favoritesCount = uiState.favoriteCategories.size + uiState.favoriteItems.size,
            onBackToGroups = { navState.pop() },
            onOpenFavorites = { navState.openFavorites() },
            onOpenUserAdhkar = { navState.openUserAdhkar() },
            onOpenSettings = onOpenSettings,
          )
          HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))

          when (activeHubRoute) {
            AdhkarRoute.Home, is AdhkarRoute.Category -> {
              val homeListState = rememberRestoredLazyListState(
                scrollKey = AdhkarNavState.SCROLL_KEY_HOME,
                navState = navState,
                hasContent = catalog != null && uiState.searchQuery.isBlank(),
              )
              AdhkarGroupsHubContent(
                uiState = uiState,
                listState = homeListState,
                autoPeriod = autoPeriod,
                manualPeriodOverride = manualPeriodOverride,
                hasPrayerTimes = todayPrayerRecord != null,
                onSelectManualPeriod = { chosen ->
                  manualPeriodOverride = if (chosen == autoPeriod) null else chosen
                },
                onSearchQueryChanged = onSearchQueryChanged,
                onRetryLoad = onRetryLoad,
                onOpenGroup = { group -> navState.openGroup(group.id) },
                onOpenCategory = onOpenCategory,
                onOpenFavorites = { navState.openFavorites() },
                onOpenUserAdhkar = { navState.openUserAdhkar() },
                onOpenTasbih = onOpenTasbih,
              )
            }

            is AdhkarRoute.GroupCategories -> {
              val cats = uiState.categoriesForGroup(activeHubRoute.groupId)
              val groupListState = rememberRestoredLazyListState(
                scrollKey = AdhkarNavState.groupScrollKey(activeHubRoute.groupId),
                navState = navState,
                hasContent = catalog != null && cats.isNotEmpty(),
              )
              AdhkarCategoriesListContent(
                categories = cats,
                uiState = uiState,
                listState = groupListState,
                onOpenCategory = { cat -> onOpenCategory(cat.id, null) },
                onToggleFavorite = onToggleFavoriteCategory,
              )
            }

            AdhkarRoute.Favorites -> {
              val favListState = rememberRestoredLazyListState(
                scrollKey = AdhkarNavState.SCROLL_KEY_FAVORITES,
                navState = navState,
                hasContent = uiState.favoriteCategories.isNotEmpty() || uiState.favoriteItems.isNotEmpty(),
              )
              AdhkarFavoritesContent(
                favoriteCategories = uiState.favoriteCategories,
                favoriteItems = uiState.favoriteItems,
                listState = favListState,
                onOpenCategory = { cat -> onOpenCategory(cat.id, null) },
                onOpenItem = { entry -> onOpenCategory(entry.category.id, entry.item.id) },
                onToggleFavoriteCategory = onToggleFavoriteCategory,
                onToggleFavoriteItem = onToggleFavoriteItem,
              )
            }

            AdhkarRoute.UserAdhkar -> {
              val userListState = rememberRestoredLazyListState(
                scrollKey = AdhkarNavState.SCROLL_KEY_USER_ADHKAR,
                navState = navState,
                hasContent = uiState.userCategories.isNotEmpty(),
              )
              UserAdhkarContent(
                userCategories = uiState.userCategories,
                uiState = uiState,
                listState = userListState,
                onCreateCategory = { showCreateUserCatDialog = true },
                onRenameCategory = { cat -> renamingUserCategory = cat },
                onDeleteCategory = { cat -> deletingUserCategory = cat },
                onOpenCategory = { cat -> onOpenCategory(cat.id, null) },
              )
            }
          }
        }
      }
    }
  }

  if (showCreateUserCatDialog) {
    UserAdhkarCategoryDialog(
      isEditing = false,
      onSave = onCreateUserCategory,
      onDismiss = { showCreateUserCatDialog = false },
    )
  }

  renamingUserCategory?.let { cat ->
    UserAdhkarCategoryDialog(
      initialTitle = cat.titleAr,
      isEditing = true,
      onSave = { newTitle -> onRenameUserCategory(cat.id, newTitle) },
      onDismiss = { renamingUserCategory = null },
    )
  }

  deletingUserCategory?.let { cat ->
    AlertDialog(
      onDismissRequest = { deletingUserCategory = null },
      title = { Text("حذف باب «${cat.titleAr}»") },
      text = { Text("سيتم حذف هذا الباب وجميع الأذكار المضافة بداخله.") },
      confirmButton = {
        TextButton(
          onClick = {
            onDeleteUserCategory(cat)
            deletingUserCategory = null
          },
          colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
        ) {
          Text("حذف")
        }
      },
      dismissButton = {
        TextButton(onClick = { deletingUserCategory = null }) {
          Text("إلغاء")
        }
      },
    )
  }
}

@Composable
private fun AdhkarHubTopBar(
  subPage: AdhkarHubSubPage,
  group: AdhkarGroup?,
  isRefreshing: Boolean,
  favoritesCount: Int,
  onBackToGroups: () -> Unit,
  onOpenFavorites: () -> Unit,
  onOpenUserAdhkar: () -> Unit,
  onOpenSettings: () -> Unit,
) {
  val title = when (subPage) {
    AdhkarHubSubPage.GROUPS -> "الأذكار"
    AdhkarHubSubPage.GROUP_CATEGORIES -> {
      val iconPrefix = group?.icon?.takeIf { it.isNotBlank() }?.let { "$it " }.orEmpty()
      iconPrefix + (group?.titleAr ?: "الأبواب")
    }
    AdhkarHubSubPage.FAVORITES -> "المفضلة"
    AdhkarHubSubPage.USER_ADHKAR -> "أذكاري"
  }

  Row(
    modifier = Modifier
      .fillMaxWidth()
      .padding(horizontal = 14.dp, vertical = 10.dp),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Row(
      verticalAlignment = Alignment.CenterVertically,
      modifier = Modifier.weight(1f),
    ) {
      if (subPage != AdhkarHubSubPage.GROUPS) {
        IconButton(
          onClick = onBackToGroups,
          modifier = Modifier
            .minimumInteractiveComponentSize()
            .testTag("adhkar_subpage_back"),
        ) {
          Icon(
            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
            contentDescription = "رجوع",
            tint = MaterialTheme.colorScheme.primary,
          )
        }
      } else {
        Icon(
          imageVector = QabasatIcons.DuaHandsFilled,
          contentDescription = null,
          tint = MaterialTheme.colorScheme.primary,
          modifier = Modifier
            .size(26.dp)
            .testTag("adhkar_header_icon"),
        )
        Spacer(Modifier.width(8.dp))
      }
      Text(
        text = title,
        style = MaterialTheme.typography.headlineSmall.copy(fontFamily = AmiriFontFamily),
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.primary,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      if (isRefreshing) {
        Spacer(Modifier.width(10.dp))
        CircularProgressIndicator(
          strokeWidth = 2.dp,
          modifier = Modifier.size(16.dp),
        )
      }
    }

    Row(verticalAlignment = Alignment.CenterVertically) {
      IconButton(
        onClick = onOpenFavorites,
        modifier = Modifier
          .minimumInteractiveComponentSize()
          .testTag("adhkar_favorites_shortcut"),
      ) {
        Icon(
          imageVector = if (subPage == AdhkarHubSubPage.FAVORITES) Icons.Filled.Star else Icons.Outlined.StarBorder,
          contentDescription = "المفضلة ($favoritesCount)",
          tint = if (favoritesCount > 0 || subPage == AdhkarHubSubPage.FAVORITES) {
            QabasatNightGold
          } else {
            MaterialTheme.colorScheme.onSurfaceVariant
          },
        )
      }
      IconButton(
        onClick = onOpenUserAdhkar,
        modifier = Modifier
          .minimumInteractiveComponentSize()
          .testTag("adhkar_my_adhkar_shortcut"),
      ) {
        Icon(
          imageVector = Icons.Filled.EditNote,
          contentDescription = "أذكاري",
          tint = if (subPage == AdhkarHubSubPage.USER_ADHKAR) {
            MaterialTheme.colorScheme.primary
          } else {
            MaterialTheme.colorScheme.onSurfaceVariant
          },
        )
      }
      IconButton(
        onClick = onOpenSettings,
        modifier = Modifier
          .minimumInteractiveComponentSize()
          .testTag("adhkar_hub_settings_button"),
      ) {
        Icon(
          imageVector = Icons.Filled.Settings,
          contentDescription = "إعدادات الأذكار",
          tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }
  }
}

@Composable
private fun rememberRestoredLazyListState(
  scrollKey: String,
  navState: AdhkarNavState,
  hasContent: Boolean,
): LazyListState {
  val saved = remember(scrollKey, hasContent) {
    navState.scrollPositionFor(scrollKey)
  }
  val listState = remember(scrollKey, hasContent) {
    LazyListState(
      firstVisibleItemIndex = if (hasContent) saved.index else 0,
      firstVisibleItemScrollOffset = if (hasContent) saved.offset else 0,
    )
  }
  LaunchedEffect(listState, scrollKey, hasContent) {
    if (!hasContent) return@LaunchedEffect
    snapshotFlow { listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset }
      .collect { (idx, off) ->
        navState.updateScrollPosition(scrollKey, idx, off)
      }
  }
  DisposableEffect(listState, scrollKey, hasContent) {
    onDispose {
      if (hasContent) {
        navState.updateScrollPosition(
          scrollKey,
          listState.firstVisibleItemIndex,
          listState.firstVisibleItemScrollOffset,
        )
      }
    }
  }
  return listState
}

@Composable
private fun AdhkarGroupsHubContent(
  uiState: AdhkarUiState,
  listState: LazyListState,
  autoPeriod: AdhkarPeriod,
  manualPeriodOverride: AdhkarPeriod?,
  hasPrayerTimes: Boolean,
  onSelectManualPeriod: (AdhkarPeriod) -> Unit,
  onSearchQueryChanged: (String) -> Unit,
  onRetryLoad: () -> Unit,
  onOpenGroup: (AdhkarGroup) -> Unit,
  onOpenCategory: (categoryId: String, initialItemId: String?) -> Unit,
  onOpenFavorites: () -> Unit,
  onOpenUserAdhkar: () -> Unit,
  onOpenTasbih: (() -> Unit)? = null,
) {
  val catalog = uiState.catalog
  val effectivePeriod = manualPeriodOverride ?: autoPeriod
  val currentPeriodCategory = when (effectivePeriod) {
    AdhkarPeriod.MORNING -> uiState.morningCategory
    AdhkarPeriod.EVENING -> uiState.eveningCategory
  }

  LazyColumn(
    state = listState,
    modifier = Modifier
      .fillMaxSize()
      .testTag("adhkar_groups_list"),
    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    // 1) "Current adhkar" hero card at the top (automatic Fajr..Asr switching + manual toggle)
    if (catalog != null && currentPeriodCategory != null && uiState.searchQuery.isBlank()) {
      item(key = "current_adhkar_card") {
        CurrentAdhkarHeroCard(
          effectivePeriod = effectivePeriod,
          isManualOverride = manualPeriodOverride != null,
          hasPrayerTimes = hasPrayerTimes,
          category = currentPeriodCategory,
          progress = uiState.categoryProgress[currentPeriodCategory.id],
          onOpen = { onOpenCategory(currentPeriodCategory.id, null) },
          onTogglePeriod = { target -> onSelectManualPeriod(target) },
        )
      }
    }

    // 2) Two large pinned cards below it: "Morning Adhkar" and "Evening Adhkar"
    if (catalog != null &&
      (uiState.morningCategory != null || uiState.eveningCategory != null) &&
      uiState.searchQuery.isBlank()
    ) {
      item(key = "pinned_morning_evening_row") {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          uiState.morningCategory?.let { morning ->
            PinnedMorningEveningCard(
              category = morning,
              period = AdhkarPeriod.MORNING,
              progress = uiState.categoryProgress[morning.id],
              onClick = { onOpenCategory(morning.id, null) },
              modifier = Modifier
                .weight(1f)
                .testTag("adhkar_pinned_morning_card"),
            )
          }
          uiState.eveningCategory?.let { evening ->
            PinnedMorningEveningCard(
              category = evening,
              period = AdhkarPeriod.EVENING,
              progress = uiState.categoryProgress[evening.id],
              onClick = { onOpenCategory(evening.id, null) },
              modifier = Modifier
                .weight(1f)
                .testTag("adhkar_pinned_evening_card"),
            )
          }
        }
      }
    }

    if (onOpenTasbih != null && uiState.searchQuery.isBlank()) {
      item(key = "tasbih_shortcut_card") {
        Surface(
          onClick = onOpenTasbih,
          shape = RoundedCornerShape(16.dp),
          color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)),
          modifier = Modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .testTag("adhkar_tasbih_entry"),
        ) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 14.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(12.dp),
              modifier = Modifier.weight(1f),
            ) {
              Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                modifier = Modifier.size(40.dp),
              ) {
                Box(contentAlignment = Alignment.Center) {
                  Icon(
                    imageVector = Icons.Filled.RadioButtonChecked,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp),
                  )
                }
              }
              Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                  text = "المسبحة الإلكترونية",
                  style = MaterialTheme.typography.titleMedium.copy(
                    fontFamily = AmiriFontFamily,
                    fontWeight = FontWeight.Bold,
                  ),
                  color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                  text = "عداد تسبيح بالأهداف والأذكار والإحصائيات",
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            }
            Icon(
              imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
              contentDescription = "فتح المسبحة",
              tint = MaterialTheme.colorScheme.primary,
            )
          }
        }
      }
    }

    // Search box
    item(key = "search_bar") {
      OutlinedTextField(
        value = uiState.searchQuery,
        onValueChange = onSearchQueryChanged,
        placeholder = { Text("ابحث في أبواب الأذكار أو النصوص...") },
        leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
        trailingIcon = {
          if (uiState.searchQuery.isNotEmpty()) {
            IconButton(
              onClick = { onSearchQueryChanged("") },
              modifier = Modifier.minimumInteractiveComponentSize(),
            ) {
              Icon(Icons.Filled.Clear, contentDescription = "مسح البحث")
            }
          }
        },
        singleLine = true,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
          .fillMaxWidth()
          .testTag("adhkar_search_input"),
      )
    }

    // Search results mode
    if (uiState.searchQuery.isNotBlank()) {
      if (uiState.isSearching) {
        item(key = "searching_indicator") {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(16.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("جاري البحث...", style = MaterialTheme.typography.bodyMedium)
          }
        }
      } else if (uiState.searchHits.isEmpty()) {
        item(key = "search_empty") {
          Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Text(
              text = "لا توجد نتائج مطابقة للبحث",
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.padding(18.dp),
            )
          }
        }
      } else {
        items(
          items = uiState.searchHits,
          key = { hit -> "${hit.category.id}_${hit.matchingItem?.id ?: "cat"}" },
        ) { hit ->
          Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)),
            modifier = Modifier
              .fillMaxWidth()
              .clip(RoundedCornerShape(14.dp))
              .clickable {
                onOpenCategory(hit.category.id, hit.matchingItem?.id)
              },
          ) {
            Column(
              modifier = Modifier.padding(14.dp),
              verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Text(
                  text = hit.category.titleAr,
                  style = MaterialTheme.typography.titleSmall,
                  fontWeight = FontWeight.Bold,
                  color = MaterialTheme.colorScheme.primary,
                  modifier = Modifier.weight(1f),
                )
                if (hit.groupTitleAr.isNotBlank()) {
                  Text(
                    text = hit.groupTitleAr,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
              }
              if (hit.matchingItem != null) {
                Text(
                  text = hit.matchingItem.textAr,
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurface,
                  maxLines = 2,
                  overflow = TextOverflow.Ellipsis,
                )
              }
            }
          }
        }
      }
      return@LazyColumn
    }

    // Continue shortcut to last opened category (when distinct from morning/evening or helpful)
    uiState.lastOpenedCategory?.let { lastCat ->
      val lastSummary = uiState.categoryProgress[lastCat.id]
      item(key = "continue_shortcut") {
        Surface(
          shape = RoundedCornerShape(14.dp),
          color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f),
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
          modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable { onOpenCategory(lastCat.id, null) }
            .testTag("adhkar_continue_shortcut"),
        ) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Row(
              modifier = Modifier.weight(1f),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Box(
                modifier = Modifier
                  .size(34.dp)
                  .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f), CircleShape),
                contentAlignment = Alignment.Center,
              ) {
                Icon(
                  imageVector = Icons.Filled.PlayArrow,
                  contentDescription = null,
                  tint = MaterialTheme.colorScheme.primary,
                  modifier = Modifier.size(18.dp),
                )
              }
              Spacer(Modifier.width(10.dp))
              Column {
                Text(
                  text = "متابعة آخر باب",
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.primary,
                  fontWeight = FontWeight.Bold,
                )
                Text(
                  text = lastCat.titleAr,
                  style = MaterialTheme.typography.titleSmall,
                  fontWeight = FontWeight.SemiBold,
                  color = MaterialTheme.colorScheme.onSurface,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
              }
            }
            if (lastSummary != null && lastSummary.totalCountableItems > 0) {
              Text(
                text = "${lastSummary.completedItems}/${lastSummary.totalCountableItems}",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(end = 6.dp),
              )
            }
            Icon(
              imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      }
    }

    // Quick row: Favorites + أذكاري
    item(key = "quick_shortcuts_row") {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        val favTotal = uiState.favoriteCategories.size + uiState.favoriteItems.size
        QuickShortcutTile(
          icon = Icons.Filled.Star,
          title = "المفضلة",
          subtitle = "$favTotal عنصر",
          onClick = onOpenFavorites,
          modifier = Modifier
            .weight(1f)
            .testTag("adhkar_tile_favorites"),
        )
        val userItemsTotal = uiState.userCategories.sumOf { it.items.size }
        QuickShortcutTile(
          icon = Icons.Filled.Bookmark,
          title = "أذكاري",
          subtitle = "${uiState.userCategories.size} أبواب • $userItemsTotal ذكر",
          onClick = onOpenUserAdhkar,
          modifier = Modifier
            .weight(1f)
            .testTag("adhkar_tile_user_adhkar"),
        )
      }
    }

    // Loading / Error / Groups
    if (uiState.isLoading && catalog == null) {
      item(key = "loading_state") {
        Box(
          modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 48.dp),
          contentAlignment = Alignment.Center,
        ) {
          Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            CircularProgressIndicator()
            Text(
              text = "جاري تحميل الأذكار...",
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      }
    } else if (catalog == null && uiState.errorMessage != null) {
      item(key = "error_state") {
        Surface(
          shape = RoundedCornerShape(16.dp),
          color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.35f),
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.4f)),
          modifier = Modifier
            .fillMaxWidth()
            .testTag("adhkar_error_card"),
        ) {
          Column(
            modifier = Modifier
              .fillMaxWidth()
              .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Text(
              text = "اتصل بالإنترنت مرة واحدة لتحميل الأذكار.",
              style = MaterialTheme.typography.titleMedium,
              fontWeight = FontWeight.SemiBold,
              color = MaterialTheme.colorScheme.onSurface,
              textAlign = TextAlign.Center,
            )
            Text(
              text = "Connect to the internet once to download the adhkar.",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(4.dp))
            Button(
              onClick = onRetryLoad,
              modifier = Modifier
                .minimumInteractiveComponentSize()
                .testTag("adhkar_retry_button"),
            ) {
              Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(Modifier.width(8.dp))
              Text("إعادة المحاولة")
            }
          }
        }
      }
    } else if (catalog != null) {
      item(key = "groups_section_header") {
        Text(
          text = "أقسام الأذكار",
          style = MaterialTheme.typography.titleSmall,
          fontWeight = FontWeight.Bold,
          color = MaterialTheme.colorScheme.primary,
          modifier = Modifier.padding(top = 4.dp),
        )
      }

      items(
        items = catalog.groups,
        key = { it.id },
      ) { group ->
        val progress = uiState.groupProgress[group.id]
        val totalItems = progress?.totalAdhkarItems ?: 0
        val completedItems = progress?.completedAdhkarItems ?: 0
        val categoriesCount = progress?.categoriesCount ?: 0

        Surface(
          shape = RoundedCornerShape(16.dp),
          color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.52f),
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)),
          modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable { onOpenGroup(group) }
            .testTag("adhkar_group_${group.id}"),
        ) {
          Column(
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
              ) {
                if (!group.icon.isNullOrBlank()) {
                  Box(
                    modifier = Modifier
                      .size(40.dp)
                      .background(
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                        RoundedCornerShape(12.dp),
                      ),
                    contentAlignment = Alignment.Center,
                  ) {
                    Text(
                      text = group.icon,
                      fontSize = 20.sp,
                    )
                  }
                }
                Column(modifier = Modifier.weight(1f)) {
                  Text(
                    text = group.titleAr,
                    style = MaterialTheme.typography.titleMedium.copy(fontFamily = AmiriFontFamily),
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                  )
                  Spacer(Modifier.height(2.dp))
                  Text(
                    text = "$categoriesCount أبواب • $completedItems / $totalItems مكتمل",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
              }
              Surface(
                shape = RoundedCornerShape(999.dp),
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
              ) {
                Text(
                  text = "$totalItems",
                  style = MaterialTheme.typography.labelLarge,
                  fontWeight = FontWeight.Bold,
                  color = MaterialTheme.colorScheme.onPrimaryContainer,
                  modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                )
              }
            }

            if (totalItems > 0 && completedItems > 0) {
              LinearProgressIndicator(
                progress = { (completedItems.toFloat() / totalItems.toFloat()).coerceIn(0f, 1f) },
                modifier = Modifier
                  .fillMaxWidth()
                  .height(5.dp)
                  .clip(RoundedCornerShape(999.dp)),
              )
            }
          }
        }
      }
    }
  }
}

@Composable
private fun CurrentAdhkarHeroCard(
  effectivePeriod: AdhkarPeriod,
  isManualOverride: Boolean,
  hasPrayerTimes: Boolean,
  category: AdhkarCategory,
  progress: CategoryProgressSummary?,
  onOpen: () -> Unit,
  onTogglePeriod: (AdhkarPeriod) -> Unit,
) {
  val total = progress?.totalCountableItems ?: category.countableItemsCount
  val done = progress?.completedItems ?: 0
  val isMorning = effectivePeriod == AdhkarPeriod.MORNING
  val fraction = if (total > 0) (done.toFloat() / total.toFloat()).coerceIn(0f, 1f) else 0f

  Surface(
    shape = RoundedCornerShape(20.dp),
    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f),
    border = BorderStroke(1.2.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.48f)),
    modifier = Modifier
      .fillMaxWidth()
      .clip(RoundedCornerShape(20.dp))
      .clickable(onClick = onOpen)
      .testTag("adhkar_current_hero_card"),
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          modifier = Modifier.weight(1f),
        ) {
          Box(
            modifier = Modifier
              .size(38.dp)
              .background(MaterialTheme.colorScheme.primary, CircleShape),
            contentAlignment = Alignment.Center,
          ) {
            Icon(
              imageVector = if (isMorning) Icons.Filled.WbSunny else Icons.Filled.NightsStay,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.onPrimary,
              modifier = Modifier.size(20.dp),
            )
          }
          Column {
            Text(
              text = "أذكار الوقت الحالي",
              style = MaterialTheme.typography.labelMedium,
              color = MaterialTheme.colorScheme.primary,
              fontWeight = FontWeight.Bold,
            )
            Text(
              text = effectivePeriod.badgeAr + if (isManualOverride) " • يدوي" else if (!hasPrayerTimes) " • وقت محلي" else "",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.78f),
            )
          }
        }

        // Small manual switcher pill (does not alter automatic logic)
        Surface(
          shape = RoundedCornerShape(999.dp),
          color = MaterialTheme.colorScheme.surface.copy(alpha = 0.75f),
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)),
        ) {
          Row(
            modifier = Modifier.padding(2.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            PeriodSwitchPill(
              label = "صباح",
              selected = isMorning,
              onClick = { onTogglePeriod(AdhkarPeriod.MORNING) },
              modifier = Modifier.testTag("adhkar_manual_switch_morning"),
            )
            PeriodSwitchPill(
              label = "مساء",
              selected = !isMorning,
              onClick = { onTogglePeriod(AdhkarPeriod.EVENING) },
              modifier = Modifier.testTag("adhkar_manual_switch_evening"),
            )
          }
        }
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = category.titleAr,
            style = MaterialTheme.typography.headlineSmall.copy(fontFamily = AmiriFontFamily),
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onPrimaryContainer,
          )
          Text(
            text = if (progress?.isCompleted == true) {
              "اكتملت أذكار هذا الوقت ($done / $total)"
            } else {
              "$done من $total ذكراً مكتمل"
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f),
          )
        }
        Surface(
          shape = RoundedCornerShape(12.dp),
          color = MaterialTheme.colorScheme.primary,
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text(
              text = "قراءة",
              style = MaterialTheme.typography.labelLarge,
              fontWeight = FontWeight.Bold,
              color = MaterialTheme.colorScheme.onPrimary,
            )
            Spacer(Modifier.width(4.dp))
            Icon(
              imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.onPrimary,
              modifier = Modifier.size(18.dp),
            )
          }
        }
      }

      if (total > 0) {
        LinearProgressIndicator(
          progress = { fraction },
          modifier = Modifier
            .fillMaxWidth()
            .height(6.dp)
            .clip(RoundedCornerShape(999.dp)),
        )
      }
    }
  }
}

@Composable
private fun PeriodSwitchPill(
  label: String,
  selected: Boolean,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Surface(
    shape = RoundedCornerShape(999.dp),
    color = if (selected) MaterialTheme.colorScheme.primary else androidx.compose.ui.graphics.Color.Transparent,
    modifier = modifier
      .clip(RoundedCornerShape(999.dp))
      .clickable(onClick = onClick),
  ) {
    Text(
      text = label,
      style = MaterialTheme.typography.labelMedium,
      fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
      color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
      modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
    )
  }
}

@Composable
private fun PinnedMorningEveningCard(
  category: AdhkarCategory,
  period: AdhkarPeriod,
  progress: CategoryProgressSummary?,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val isMorning = period == AdhkarPeriod.MORNING
  val total = progress?.totalCountableItems ?: category.countableItemsCount
  val done = progress?.completedItems ?: 0
  val isDone = progress?.isCompleted == true

  Surface(
    shape = RoundedCornerShape(16.dp),
    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.62f),
    border = BorderStroke(
      width = 1.dp,
      color = if (isDone) MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)
      else MaterialTheme.colorScheme.outline.copy(alpha = 0.3f),
    ),
    modifier = modifier
      .heightIn(min = 104.dp)
      .clip(RoundedCornerShape(16.dp))
      .clickable(onClick = onClick),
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
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Icon(
          imageVector = if (isMorning) Icons.Filled.WbSunny else Icons.Filled.NightsStay,
          contentDescription = null,
          tint = if (isMorning) QabasatNightGold else MaterialTheme.colorScheme.primary,
          modifier = Modifier.size(22.dp),
        )
        if (isDone) {
          Icon(
            imageVector = Icons.Filled.CheckCircle,
            contentDescription = "مكتمل",
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(18.dp),
          )
        }
      }

      Text(
        text = category.titleAr,
        style = MaterialTheme.typography.titleMedium.copy(fontFamily = AmiriFontFamily),
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.onSurface,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )

      Text(
        text = if (done > 0) "$done / $total مكتمل" else "$total ذكر",
        style = MaterialTheme.typography.labelMedium,
        color = if (done > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
  }
}

@Composable
private fun QuickShortcutTile(
  icon: androidx.compose.ui.graphics.vector.ImageVector,
  title: String,
  subtitle: String,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Surface(
    shape = RoundedCornerShape(14.dp),
    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)),
    modifier = modifier
      .heightIn(min = 56.dp)
      .clip(RoundedCornerShape(14.dp))
      .clickable(onClick = onClick),
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Icon(
        imageVector = icon,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.primary,
        modifier = Modifier.size(20.dp),
      )
      Spacer(Modifier.width(10.dp))
      Column {
        Text(
          text = title,
          style = MaterialTheme.typography.titleSmall,
          fontWeight = FontWeight.Bold,
          color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
          text = subtitle,
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }
  }
}

@Composable
private fun AdhkarCategoriesListContent(
  categories: List<AdhkarCategory>,
  uiState: AdhkarUiState,
  listState: LazyListState,
  onOpenCategory: (AdhkarCategory) -> Unit,
  onToggleFavorite: (String) -> Unit,
) {
  LazyColumn(
    state = listState,
    modifier = Modifier
      .fillMaxSize()
      .testTag("adhkar_categories_list"),
    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
    verticalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    items(
      items = categories,
      key = { it.id },
    ) { cat ->
      val summary = uiState.categoryProgress[cat.id]
      val isFav = uiState.persisted.favoriteCategoryIds.contains(cat.id)
      val isDone = summary?.isCompleted == true

      Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
        border = BorderStroke(
          width = 1.dp,
          color = if (isDone) MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
          else MaterialTheme.colorScheme.outline.copy(alpha = 0.25f),
        ),
        modifier = Modifier
          .fillMaxWidth()
          .clip(RoundedCornerShape(14.dp))
          .clickable { onOpenCategory(cat) }
          .testTag("adhkar_category_row_${cat.id}"),
      ) {
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 12.dp),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = cat.titleAr,
              style = MaterialTheme.typography.titleMedium,
              fontWeight = FontWeight.SemiBold,
              color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(4.dp))
            Row(
              horizontalArrangement = Arrangement.spacedBy(8.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Surface(
                shape = RoundedCornerShape(999.dp),
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
              ) {
                Text(
                  text = "${cat.items.size} عنصر",
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.onPrimaryContainer,
                  modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                )
              }
              if (isDone) {
                Row(
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                  Icon(
                    imageVector = Icons.Filled.CheckCircle,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(14.dp),
                  )
                  Text(
                    text = "تم الباب",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                  )
                }
              } else if (summary != null && summary.totalCountableItems > 0 && summary.completedItems > 0) {
                Text(
                  text = "${summary.completedItems}/${summary.totalCountableItems}",
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.primary,
                )
              }
            }
          }

          IconButton(
            onClick = { onToggleFavorite(cat.id) },
            modifier = Modifier.minimumInteractiveComponentSize(),
          ) {
            Icon(
              imageVector = if (isFav) Icons.Filled.Star else Icons.Outlined.StarBorder,
              contentDescription = if (isFav) "إزالة من المفضلة" else "إضافة للمفضلة",
              tint = if (isFav) QabasatNightGold else MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      }
    }
  }
}

@Composable
private fun AdhkarFavoritesContent(
  favoriteCategories: List<AdhkarCategory>,
  favoriteItems: List<FavoriteDhikrEntry>,
  listState: LazyListState,
  onOpenCategory: (AdhkarCategory) -> Unit,
  onOpenItem: (FavoriteDhikrEntry) -> Unit,
  onToggleFavoriteCategory: (String) -> Unit,
  onToggleFavoriteItem: (String) -> Unit,
) {
  if (favoriteCategories.isEmpty() && favoriteItems.isEmpty()) {
    Box(
      modifier = Modifier
        .fillMaxSize()
        .padding(24.dp),
      contentAlignment = Alignment.Center,
    ) {
      Text(
        text = "لا توجد أذكار أو أبواب في المفضلة بعد",
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
    return
  }

  LazyColumn(
    state = listState,
    modifier = Modifier
      .fillMaxSize()
      .testTag("adhkar_favorites_list"),
    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
    verticalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    if (favoriteCategories.isNotEmpty()) {
      item(key = "fav_cats_header") {
        Text(
          text = "الأبواب المفضلة",
          style = MaterialTheme.typography.titleSmall,
          fontWeight = FontWeight.Bold,
          color = MaterialTheme.colorScheme.primary,
        )
      }
      items(favoriteCategories, key = { "fav_cat_${it.id}" }) { cat ->
        Surface(
          shape = RoundedCornerShape(14.dp),
          color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
          modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable { onOpenCategory(cat) },
        ) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 14.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = cat.titleAr,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
              )
              Text(
                text = "${cat.items.size} عنصر",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            IconButton(
              onClick = { onToggleFavoriteCategory(cat.id) },
              modifier = Modifier.minimumInteractiveComponentSize(),
            ) {
              Icon(
                imageVector = Icons.Filled.Star,
                contentDescription = "إزالة من المفضلة",
                tint = QabasatNightGold,
              )
            }
          }
        }
      }
    }

    if (favoriteItems.isNotEmpty()) {
      item(key = "fav_items_header") {
        Text(
          text = "الأذكار المفضلة",
          style = MaterialTheme.typography.titleSmall,
          fontWeight = FontWeight.Bold,
          color = MaterialTheme.colorScheme.primary,
          modifier = Modifier.padding(top = 6.dp),
        )
      }
      items(favoriteItems, key = { "fav_item_${it.item.id}" }) { entry ->
        Surface(
          shape = RoundedCornerShape(14.dp),
          color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
          modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable { onOpenItem(entry) },
        ) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 14.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top,
          ) {
            Column(
              modifier = Modifier
                .weight(1f)
                .padding(end = 8.dp),
              verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
              Text(
                text = entry.category.titleAr,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Bold,
              )
              Text(
                text = entry.item.textAr,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
              )
            }
            IconButton(
              onClick = { onToggleFavoriteItem(entry.item.id) },
              modifier = Modifier.minimumInteractiveComponentSize(),
            ) {
              Icon(
                imageVector = Icons.Filled.Star,
                contentDescription = "إزالة من المفضلة",
                tint = QabasatNightGold,
              )
            }
          }
        }
      }
    }
  }
}

@Composable
private fun UserAdhkarContent(
  userCategories: List<AdhkarCategory>,
  uiState: AdhkarUiState,
  listState: LazyListState,
  onCreateCategory: () -> Unit,
  onRenameCategory: (AdhkarCategory) -> Unit,
  onDeleteCategory: (AdhkarCategory) -> Unit,
  onOpenCategory: (AdhkarCategory) -> Unit,
) {
  LazyColumn(
    state = listState,
    modifier = Modifier
      .fillMaxSize()
      .testTag("user_adhkar_list"),
    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
    verticalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    item(key = "user_adhkar_header_btn") {
      Button(
        onClick = onCreateCategory,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier
          .fillMaxWidth()
          .heightIn(min = 48.dp)
          .testTag("user_adhkar_create_category_button"),
      ) {
        Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text("إضافة باب جديد")
      }
    }

    if (userCategories.isEmpty()) {
      item(key = "user_adhkar_empty") {
        Surface(
          shape = RoundedCornerShape(14.dp),
          color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Text(
            text = "أنشئ أبوابك وأذكارك الخاصة هنا لتبقى محفوظة على جهازك فقط.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(18.dp),
          )
        }
      }
    } else {
      items(userCategories, key = { it.id }) { cat ->
        val summary = uiState.categoryProgress[cat.id]
        Surface(
          shape = RoundedCornerShape(14.dp),
          color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
          modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable { onOpenCategory(cat) },
        ) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 14.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Text(
                  text = cat.titleAr,
                  style = MaterialTheme.typography.titleMedium,
                  fontWeight = FontWeight.SemiBold,
                )
                Surface(
                  shape = RoundedCornerShape(6.dp),
                  color = MaterialTheme.colorScheme.secondaryContainer,
                ) {
                  Text(
                    text = "من إضافتك",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                  )
                }
              }
              Spacer(Modifier.height(2.dp))
              Text(
                text = "${cat.items.size} ذكر" + if (summary?.isCompleted == true) " • تم الباب ✓" else "",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            Row {
              IconButton(
                onClick = { onRenameCategory(cat) },
                modifier = Modifier.minimumInteractiveComponentSize(),
              ) {
                Icon(Icons.Filled.Edit, contentDescription = "تعديل اسم الباب")
              }
              IconButton(
                onClick = { onDeleteCategory(cat) },
                modifier = Modifier.minimumInteractiveComponentSize(),
              ) {
                Icon(
                  imageVector = Icons.Filled.DeleteOutline,
                  contentDescription = "حذف الباب",
                  tint = MaterialTheme.colorScheme.error,
                )
              }
            }
          }
        }
      }
    }
  }
}
