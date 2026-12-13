package com.example.ui.components

import android.content.Context
import android.provider.Settings
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext

fun shouldReduceAnimations(context: Context): Boolean {
  return runCatching {
    val scale = Settings.Global.getFloat(
      context.contentResolver,
      Settings.Global.ANIMATOR_DURATION_SCALE,
      1.0f,
    )
    scale <= 0f
  }.getOrDefault(false)
}

@Composable
fun rememberShouldReduceAnimations(): Boolean {
  val context = LocalContext.current
  return remember(context) { shouldReduceAnimations(context) }
}

fun qabasatDurationMs(normalMs: Int, reduceAnimations: Boolean): Int {
  return if (reduceAnimations) 0 else normalMs
}

fun qabasatPageEnterTransition(reduceAnimations: Boolean): EnterTransition {
  if (reduceAnimations) return EnterTransition.None
  return slideInHorizontally(
    animationSpec = tween(durationMillis = 300, easing = FastOutSlowInEasing),
    initialOffsetX = { fullWidth -> -fullWidth / 5 },
  ) + fadeIn(
    animationSpec = tween(durationMillis = 280, easing = FastOutSlowInEasing),
  )
}

fun qabasatPageExitTransition(reduceAnimations: Boolean): ExitTransition {
  if (reduceAnimations) return ExitTransition.None
  return slideOutHorizontally(
    animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing),
    targetOffsetX = { fullWidth -> -fullWidth / 6 },
  ) + fadeOut(
    animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
  )
}
