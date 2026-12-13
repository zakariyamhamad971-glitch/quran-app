package com.example.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject

sealed interface AdhkarRoute {
  data object Home : AdhkarRoute
  data class GroupCategories(val groupId: String) : AdhkarRoute
  data object Favorites : AdhkarRoute
  data object UserAdhkar : AdhkarRoute
  data class Category(
    val categoryId: String,
    val initialItemId: String? = null,
  ) : AdhkarRoute
}

@Immutable
data class AdhkarScrollPosition(
  val index: Int = 0,
  val offset: Int = 0,
)

@Stable
class AdhkarNavState(
  initialBackStack: List<AdhkarRoute> = listOf(AdhkarRoute.Home),
  initialScrollPositions: Map<String, AdhkarScrollPosition> = emptyMap(),
) {
  var backStack: List<AdhkarRoute> by mutableStateOf(normalizeBackStack(initialBackStack))
    private set

  private val scrollPositions = mutableStateMapOf<String, AdhkarScrollPosition>().apply {
    putAll(initialScrollPositions)
  }

  val currentRoute: AdhkarRoute
    get() = backStack.last()

  val canPop: Boolean
    get() = backStack.size > 1

  /**
   * Returns the top non-Category route (used to keep the underlying AdhkarHub state consistent).
   */
  val activeHubRoute: AdhkarRoute
    get() = backStack.lastOrNull { it !is AdhkarRoute.Category } ?: AdhkarRoute.Home

  fun openGroup(groupId: String) {
    if (groupId.isBlank()) return
    val target = AdhkarRoute.GroupCategories(groupId)
    if (currentRoute == target) return
    scrollPositions.remove(groupScrollKey(groupId))
    backStack = listOf(AdhkarRoute.Home, target)
  }

  fun openFavorites() {
    if (currentRoute == AdhkarRoute.Favorites) return
    scrollPositions.remove(SCROLL_KEY_FAVORITES)
    backStack = listOf(AdhkarRoute.Home, AdhkarRoute.Favorites)
  }

  fun openUserAdhkar() {
    if (currentRoute == AdhkarRoute.UserAdhkar) return
    scrollPositions.remove(SCROLL_KEY_USER_ADHKAR)
    backStack = listOf(AdhkarRoute.Home, AdhkarRoute.UserAdhkar)
  }

  fun openCategory(categoryId: String, initialItemId: String? = null) {
    if (categoryId.isBlank()) return
    val top = currentRoute
    val target = AdhkarRoute.Category(categoryId = categoryId, initialItemId = initialItemId)
    if (top == target) return
    // Keep the parent route (Home, GroupCategories, Favorites, or UserAdhkar) intact underneath.
    val base = if (top is AdhkarRoute.Category) backStack.dropLast(1) else backStack
    backStack = normalizeBackStack(base + target)
  }

  fun pop(): Boolean {
    if (backStack.size <= 1) return false
    backStack = backStack.dropLast(1)
    return true
  }

  fun resetToHome() {
    backStack = listOf(AdhkarRoute.Home)
  }

  fun scrollPositionFor(key: String): AdhkarScrollPosition {
    return scrollPositions[key] ?: AdhkarScrollPosition()
  }

  fun updateScrollPosition(key: String, index: Int, offset: Int) {
    val normalized = AdhkarScrollPosition(
      index = index.coerceAtLeast(0),
      offset = offset.coerceAtLeast(0),
    )
    if (scrollPositions[key] != normalized) {
      scrollPositions[key] = normalized
    }
  }

  internal fun serializeState(): String {
    val root = JSONObject()
    val stackArray = JSONArray()
    for (route in backStack) {
      val obj = JSONObject()
      when (route) {
        AdhkarRoute.Home -> obj.put("type", "home")
        is AdhkarRoute.GroupCategories -> {
          obj.put("type", "group")
          obj.put("groupId", route.groupId)
        }
        AdhkarRoute.Favorites -> obj.put("type", "favorites")
        AdhkarRoute.UserAdhkar -> obj.put("type", "user_adhkar")
        is AdhkarRoute.Category -> {
          obj.put("type", "category")
          obj.put("categoryId", route.categoryId)
          if (route.initialItemId != null) {
            obj.put("initialItemId", route.initialItemId)
          }
        }
      }
      stackArray.put(obj)
    }
    root.put("stack", stackArray)

    val scrollObj = JSONObject()
    for ((k, pos) in scrollPositions) {
      scrollObj.put(
        k,
        JSONObject().apply {
          put("i", pos.index)
          put("o", pos.offset)
        },
      )
    }
    root.put("scroll", scrollObj)
    return root.toString()
  }

  companion object {
    const val SCROLL_KEY_HOME = "home"
    const val SCROLL_KEY_FAVORITES = "favorites"
    const val SCROLL_KEY_USER_ADHKAR = "user_adhkar"
    fun groupScrollKey(groupId: String): String = "group:$groupId"

    private fun normalizeBackStack(raw: List<AdhkarRoute>): List<AdhkarRoute> {
      if (raw.isEmpty()) return listOf(AdhkarRoute.Home)
      return if (raw.first() is AdhkarRoute.Home) raw else listOf(AdhkarRoute.Home) + raw
    }

    internal fun restoreState(serialized: String?): AdhkarNavState {
      if (serialized.isNullOrBlank()) return AdhkarNavState()
      return runCatching {
        val root = JSONObject(serialized)
        val stackArray = root.optJSONArray("stack")
        val stack = ArrayList<AdhkarRoute>()
        if (stackArray != null) {
          for (i in 0 until stackArray.length()) {
            val obj = stackArray.optJSONObject(i) ?: continue
            when (obj.optString("type")) {
              "home" -> stack += AdhkarRoute.Home
              "group" -> {
                val gId = obj.optString("groupId", "")
                if (gId.isNotBlank()) stack += AdhkarRoute.GroupCategories(gId)
              }
              "favorites" -> stack += AdhkarRoute.Favorites
              "user_adhkar" -> stack += AdhkarRoute.UserAdhkar
              "category" -> {
                val catId = obj.optString("categoryId", "")
                val itemId = obj.optString("initialItemId", "").takeIf { it.isNotEmpty() }
                if (catId.isNotBlank()) {
                  stack += AdhkarRoute.Category(categoryId = catId, initialItemId = itemId)
                }
              }
            }
          }
        }
        val scrollMap = LinkedHashMap<String, AdhkarScrollPosition>()
        val scrollObj = root.optJSONObject("scroll")
        if (scrollObj != null) {
          val keys = scrollObj.keys()
          while (keys.hasNext()) {
            val k = keys.next()
            val posObj = scrollObj.optJSONObject(k) ?: continue
            scrollMap[k] = AdhkarScrollPosition(
              index = posObj.optInt("i", 0).coerceAtLeast(0),
              offset = posObj.optInt("o", 0).coerceAtLeast(0),
            )
          }
        }
        AdhkarNavState(
          initialBackStack = normalizeBackStack(stack),
          initialScrollPositions = scrollMap,
        )
      }.getOrDefault(AdhkarNavState())
    }

    val Saver: Saver<AdhkarNavState, String> = Saver(
      save = { it.serializeState() },
      restore = { restoreState(it) },
    )
  }
}

@Composable
fun rememberAdhkarNavState(): AdhkarNavState {
  return rememberSaveable(saver = AdhkarNavState.Saver) {
    AdhkarNavState()
  }
}
