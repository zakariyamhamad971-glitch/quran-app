package com.example.ui.navigation

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Mosque
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Today
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.Mosque
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Today
import com.example.ui.icons.QabasatIcons
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.QabasatDeepGreen
import com.example.ui.theme.QabasatNightGold

enum class AppSection(
  val route: String,
  val labelAr: String,
  val testTag: String,
  val selectedIcon: ImageVector,
  val unselectedIcon: ImageVector,
) {
  PRAYERS(
    route = "prayers",
    labelAr = "المواقيت",
    testTag = "nav_tab_prayers",
    selectedIcon = Icons.Filled.Mosque,
    unselectedIcon = Icons.Outlined.Mosque,
  ),
  YOUR_DAY(
    route = "your_day",
    labelAr = "يومك",
    testTag = "nav_tab_your_day",
    selectedIcon = Icons.Filled.Today,
    unselectedIcon = Icons.Outlined.Today,
  ),
  QURAN(
    route = "quran",
    labelAr = "المصحف",
    testTag = "nav_tab_quran",
    selectedIcon = Icons.AutoMirrored.Filled.MenuBook,
    unselectedIcon = Icons.AutoMirrored.Outlined.MenuBook,
  ),
  QIBLA(
    route = "qibla",
    labelAr = "القبلة",
    testTag = "nav_tab_qibla",
    selectedIcon = Icons.Filled.Explore,
    unselectedIcon = Icons.Outlined.Explore,
  ),
  ADHKAR(
    route = "adhkar",
    labelAr = "الأذكار",
    testTag = "nav_tab_adhkar",
    selectedIcon = QabasatIcons.DuaHandsFilled,
    unselectedIcon = QabasatIcons.DuaHandsOutlined,
  ),
  ALARMS(
    route = "alarms",
    labelAr = "المنبهات",
    testTag = "nav_tab_alarms",
    selectedIcon = Icons.Filled.NotificationsActive,
    unselectedIcon = Icons.Outlined.NotificationsActive,
  ),
  SETTINGS(
    route = "settings",
    labelAr = "الإعدادات",
    testTag = "nav_tab_settings",
    selectedIcon = Icons.Filled.Settings,
    unselectedIcon = Icons.Outlined.Settings,
  ),
}

@Composable
fun QabasatBottomNavigationBar(
  selectedSection: AppSection,
  isDarkSurface: Boolean,
  onSelectSection: (AppSection) -> Unit,
  modifier: Modifier = Modifier,
) {
  val containerColor = if (isDarkSurface) {
    Color(0xFF14181E)
  } else {
    MaterialTheme.colorScheme.surfaceContainer
  }
  val activeContent = if (isDarkSurface) QabasatNightGold else QabasatDeepGreen
  val indicatorColor = if (isDarkSurface) {
    Color(0xFF28303D)
  } else {
    MaterialTheme.colorScheme.primaryContainer
  }
  val inactiveContent = if (isDarkSurface) {
    Color(0xFFA0AAB8)
  } else {
    MaterialTheme.colorScheme.onSurfaceVariant
  }

  CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
    NavigationBar(
      modifier = modifier
        .fillMaxWidth()
        .testTag("qabasat_bottom_nav_bar"),
      containerColor = containerColor,
      tonalElevation = 4.dp,
      windowInsets = WindowInsets.navigationBars,
    ) {
      AppSection.entries.forEach { section ->
        val selected = section == selectedSection
        NavigationBarItem(
          selected = selected,
          onClick = { onSelectSection(section) },
          icon = {
            Icon(
              imageVector = if (selected) section.selectedIcon else section.unselectedIcon,
              contentDescription = section.labelAr,
            )
          },
          label = {
            Text(
              text = section.labelAr,
              style = MaterialTheme.typography.labelSmall.copy(
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                fontSize = 9.5.sp,
              ),
              softWrap = false,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          },
          alwaysShowLabel = true,
          colors = NavigationBarItemDefaults.colors(
            selectedIconColor = activeContent,
            selectedTextColor = activeContent,
            indicatorColor = indicatorColor,
            unselectedIconColor = inactiveContent,
            unselectedTextColor = inactiveContent,
          ),
          modifier = Modifier.testTag(section.testTag),
        )
      }
    }
  }
}

@Composable
fun QabasatSideNavigationRail(
  selectedSection: AppSection,
  isDarkSurface: Boolean,
  onSelectSection: (AppSection) -> Unit,
  modifier: Modifier = Modifier,
) {
  val containerColor = if (isDarkSurface) {
    Color(0xFF14181E)
  } else {
    MaterialTheme.colorScheme.surfaceContainer
  }
  val activeContent = if (isDarkSurface) QabasatNightGold else QabasatDeepGreen
  val indicatorColor = if (isDarkSurface) {
    Color(0xFF28303D)
  } else {
    MaterialTheme.colorScheme.primaryContainer
  }
  val inactiveContent = if (isDarkSurface) {
    Color(0xFFA0AAB8)
  } else {
    MaterialTheme.colorScheme.onSurfaceVariant
  }

  CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
    NavigationRail(
      modifier = modifier
        .fillMaxHeight()
        .windowInsetsPadding(WindowInsets.statusBars)
        .windowInsetsPadding(WindowInsets.navigationBars)
        .testTag("qabasat_side_nav_rail"),
      containerColor = containerColor,
    ) {
      Column(
        modifier = Modifier
          .fillMaxHeight()
          .verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally,
      ) {
        Spacer(Modifier.height(10.dp))
        AppSection.entries.forEach { section ->
          val selected = section == selectedSection
          NavigationRailItem(
            selected = selected,
            onClick = { onSelectSection(section) },
            icon = {
              Icon(
                imageVector = if (selected) section.selectedIcon else section.unselectedIcon,
                contentDescription = section.labelAr,
              )
            },
            label = {
              Text(
                text = section.labelAr,
                style = MaterialTheme.typography.labelSmall.copy(
                  fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            },
            alwaysShowLabel = true,
            colors = NavigationRailItemDefaults.colors(
              selectedIconColor = activeContent,
              selectedTextColor = activeContent,
              indicatorColor = indicatorColor,
              unselectedIconColor = inactiveContent,
              unselectedTextColor = inactiveContent,
            ),
            modifier = Modifier
              .padding(vertical = 2.dp)
              .testTag(section.testTag),
          )
        }
        Spacer(Modifier.height(10.dp))
      }
    }
  }
}
