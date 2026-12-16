package com.example.ui.components

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.res.ResourcesCompat
import com.example.R
import com.example.data.mutashabihat.AyahWordToken
import com.example.data.mutashabihat.MutashabihatResult
import com.example.data.mutashabihat.MutashabihatUiState
import com.example.data.mutashabihat.SimilarAyahEntry
import com.example.data.prayer.PrayerFormatters
import com.example.ui.theme.AmiriFontFamily
import kotlin.math.abs

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MutashabihatScreen(
  uiState: MutashabihatUiState,
  onBack: () -> Unit,
  onNavigateToAyah: (surahId: Int, ayahNumber: Int, direction: Int) -> Unit,
  onSelectMinWords: (Int) -> Unit,
  onTapWord: (tokenIndex: Int) -> Unit,
  onClearWordSelection: () -> Unit,
  onGoToReaderAyah: (verseKey: String, pageNumber: Int) -> Unit,
  modifier: Modifier = Modifier,
) {
  if (uiState is MutashabihatUiState.Hidden) return

  BackHandler(onBack = onBack)
  val reduceAnimations = rememberShouldReduceAnimations()

  CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
    Scaffold(
      modifier = modifier
        .fillMaxSize()
        .testTag("mutashabihat_screen"),
      containerColor = MaterialTheme.colorScheme.background,
      contentWindowInsets = WindowInsets(0, 0, 0, 0),
      topBar = {
        CenterAlignedTopAppBar(
          title = {
            Text(
              text = "المتشابهات",
              style = MaterialTheme.typography.titleLarge.copy(
                fontFamily = AmiriFontFamily,
                fontWeight = FontWeight.Bold,
              ),
            )
          },
          navigationIcon = {
            IconButton(
              onClick = onBack,
              modifier = Modifier
                .minimumInteractiveComponentSize()
                .testTag("mutashabihat_back_button"),
            ) {
              Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = "رجوع",
                tint = MaterialTheme.colorScheme.primary,
              )
            }
          },
          colors = TopAppBarDefaults.centerAlignedTopAppBarColors(
            containerColor = MaterialTheme.colorScheme.surface,
          ),
        )
      },
    ) { innerPadding ->
      BoxWithConstraints(
        modifier = Modifier
          .fillMaxSize()
          .padding(innerPadding),
        contentAlignment = Alignment.TopCenter,
      ) {
        val isLandscape = maxWidth > maxHeight
        val contentModifier = Modifier
          .widthIn(max = 780.dp)
          .fillMaxSize()

        when (uiState) {
          MutashabihatUiState.Hidden -> Unit

          is MutashabihatUiState.Loading -> {
            Box(
              modifier = contentModifier,
              contentAlignment = Alignment.Center,
            ) {
              Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
              ) {
                CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                Text(
                  text = "جاري تجهيز المتشابهات...",
                  style = MaterialTheme.typography.bodyMedium,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            }
          }

          is MutashabihatUiState.Error -> {
            Box(
              modifier = contentModifier.padding(24.dp),
              contentAlignment = Alignment.Center,
            ) {
              Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.35f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.25f)),
              ) {
                Text(
                  text = uiState.message,
                  style = MaterialTheme.typography.bodyLarge,
                  color = MaterialTheme.colorScheme.onSurface,
                  textAlign = TextAlign.Center,
                  modifier = Modifier.padding(20.dp),
                )
              }
            }
          }

          is MutashabihatUiState.Ready -> {
            MutashabihatReadyBody(
              result = uiState.result,
              navigationDirection = uiState.navigationDirection,
              isLandscape = isLandscape,
              reduceAnimations = reduceAnimations,
              onNavigateToAyah = onNavigateToAyah,
              onSelectMinWords = onSelectMinWords,
              onTapWord = onTapWord,
              onClearWordSelection = onClearWordSelection,
              onGoToReaderAyah = onGoToReaderAyah,
              modifier = contentModifier,
            )
          }
        }
      }
    }
  }
}

@Composable
private fun MutashabihatReadyBody(
  result: MutashabihatResult,
  navigationDirection: Int,
  isLandscape: Boolean,
  reduceAnimations: Boolean,
  onNavigateToAyah: (surahId: Int, ayahNumber: Int, direction: Int) -> Unit,
  onSelectMinWords: (Int) -> Unit,
  onTapWord: (tokenIndex: Int) -> Unit,
  onClearWordSelection: () -> Unit,
  onGoToReaderAyah: (verseKey: String, pageNumber: Int) -> Unit,
  modifier: Modifier = Modifier,
) {
  val density = LocalDensity.current
  val quranFontFamily = rememberMutashabihatQuranFontFamily()
  val swipeThresholdPx = with(density) { 48.dp.toPx() }
  var cumulativeDragPx by remember(result.currentVerseKey) { mutableFloatStateOf(0f) }

  AnimatedContent(
    targetState = result,
    contentKey = { it.currentVerseKey },
    transitionSpec = {
      if (reduceAnimations) {
        EnterTransition.None togetherWith ExitTransition.None
      } else {
        val dir = if (navigationDirection < 0) -1 else 1
        val enter = slideInHorizontally(
          animationSpec = tween(durationMillis = 280, easing = FastOutSlowInEasing),
          initialOffsetX = { fullWidth -> -dir * (fullWidth / 5) },
        ) + fadeIn(animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing))
        val exit = slideOutHorizontally(
          animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing),
          targetOffsetX = { fullWidth -> dir * (fullWidth / 6) },
        ) + fadeOut(animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing))
        enter togetherWith exit
      }
    },
    label = "mutashabihat_ayah_transition",
    modifier = modifier.pointerInput(result.currentVerseKey, result.previousAyah, result.nextAyah) {
      detectHorizontalDragGestures(
        onDragStart = { cumulativeDragPx = 0f },
        onHorizontalDrag = { _, dragAmount -> cumulativeDragPx += dragAmount },
        onDragEnd = {
          val prev = result.previousAyah
          val next = result.nextAyah
          if (cumulativeDragPx > swipeThresholdPx && next != null) {
            onNavigateToAyah(next.surahId, next.ayahNumber, 1)
          } else if (cumulativeDragPx < -swipeThresholdPx && prev != null) {
            onNavigateToAyah(prev.surahId, prev.ayahNumber, -1)
          }
          cumulativeDragPx = 0f
        },
        onDragCancel = { cumulativeDragPx = 0f },
      )
    },
  ) { currentResult ->
    val listState = rememberLazyListState()
    LaunchedEffect(
      currentResult.currentVerseKey,
      currentResult.selectedWordRange,
      currentResult.minConsecutiveWords,
    ) {
      listState.scrollToItem(0)
    }

    Column(
      modifier = Modifier.fillMaxSize(),
    ) {
      CurrentAyahFixedHeader(
        result = currentResult,
        quranFontFamily = quranFontFamily,
        isLandscape = isLandscape,
        onPrevious = {
          currentResult.previousAyah?.let { prev ->
            onNavigateToAyah(prev.surahId, prev.ayahNumber, -1)
          }
        },
        onNext = {
          currentResult.nextAyah?.let { next ->
            onNavigateToAyah(next.surahId, next.ayahNumber, 1)
          }
        },
        onSelectMinWords = onSelectMinWords,
        onTapWord = onTapWord,
        onClearWordSelection = onClearWordSelection,
      )

      HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.18f))

      if (currentResult.similarAyahs.isEmpty()) {
        Box(
          modifier = Modifier
            .weight(1f)
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.navigationBars)
            .padding(24.dp),
          contentAlignment = Alignment.Center,
        ) {
          Surface(
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.2f)),
            modifier = Modifier.testTag("mutashabihat_empty_state"),
          ) {
            Text(
              text = if (currentResult.selectedWordRange != null) {
                "لا توجد آيات تحتوي على العبارة المحددة"
              } else {
                "غير متوفر: لا توجد آيات متشابهة لهذه الآية"
              },
              style = MaterialTheme.typography.titleMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              textAlign = TextAlign.Center,
              modifier = Modifier.padding(horizontal = 24.dp, vertical = 20.dp),
            )
          }
        }
      } else {
        LazyColumn(
          state = listState,
          modifier = Modifier
            .weight(1f)
            .fillMaxWidth()
            .testTag("mutashabihat_list"),
          contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = 12.dp,
            bottom = 24.dp,
          ),
          verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          items(
            items = currentResult.similarAyahs,
            key = { it.verseKey },
          ) { item ->
            SimilarAyahCard(
              item = item,
              quranFontFamily = quranFontFamily,
              onGoToAyah = {
                onGoToReaderAyah(item.verseKey, item.pageNumber)
              },
            )
          }
          item(key = "nav_bar_spacer") {
            Spacer(modifier = Modifier.windowInsetsPadding(WindowInsets.navigationBars))
          }
        }
      }
    }
  }
}

@Composable
private fun CurrentAyahFixedHeader(
  result: MutashabihatResult,
  quranFontFamily: FontFamily,
  isLandscape: Boolean,
  onPrevious: () -> Unit,
  onNext: () -> Unit,
  onSelectMinWords: (Int) -> Unit,
  onTapWord: (Int) -> Unit,
  onClearWordSelection: () -> Unit,
) {
  val surahAndAyahLabel = remember(result.surahName, result.ayahNumber) {
    "${result.surahName} • ${PrayerFormatters.toArabicIndicDigits(result.ayahNumber)}"
  }
  val statusText = remember(
    result.similarAyahs.size,
    result.selectedWordRange,
    result.selectedPhraseDisplay,
  ) {
    formatMutashabihatStatusLine(
      similarCount = result.similarAyahs.size,
      selectedPhraseDisplay = result.selectedWordRange?.let { result.selectedPhraseDisplay },
    )
  }

  val highlightBg = MaterialTheme.colorScheme.secondary.copy(alpha = 0.28f)
  val highlightColor = MaterialTheme.colorScheme.primary
  val currentSelectionCharRanges = remember(result.selectedWordRange, result.currentWordTokens) {
    val sel = result.selectedWordRange
    val tokens = result.currentWordTokens
    if (sel == null || tokens.isEmpty()) {
      emptyList()
    } else {
      val from = sel.first.coerceIn(0, tokens.lastIndex)
      val to = sel.last.coerceIn(from, tokens.lastIndex)
      listOf(tokens[from].charRange.first..tokens[to].charRange.last)
    }
  }
  val currentAyahAnnotated = remember(
    result.currentAyahText,
    currentSelectionCharRanges,
    highlightBg,
    highlightColor,
  ) {
    buildMutashabihatHighlightedText(
      text = result.currentAyahText.ifBlank { "نص الآية غير متاح محلياً" },
      ranges = currentSelectionCharRanges,
      highlightBg = highlightBg,
      highlightColor = highlightColor,
    )
  }

  var textLayoutResult by remember(result.currentVerseKey) { mutableStateOf<TextLayoutResult?>(null) }
  val latestTokens by rememberUpdatedState(result.currentWordTokens)
  val latestOnTapWord by rememberUpdatedState(onTapWord)

  Surface(
    color = MaterialTheme.colorScheme.surface,
    tonalElevation = 1.dp,
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 16.dp, vertical = if (isLandscape) 8.dp else 10.dp),
      verticalArrangement = Arrangement.spacedBy(if (isLandscape) 6.dp else 8.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Surface(
          shape = CircleShape,
          color = if (result.previousAyah != null) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
          } else {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
          },
        ) {
          IconButton(
            onClick = onPrevious,
            enabled = result.previousAyah != null,
            modifier = Modifier
              .minimumInteractiveComponentSize()
              .testTag("mutashabihat_prev_ayah"),
          ) {
            Icon(
              imageVector = Icons.Filled.ChevronRight,
              contentDescription = "الآية السابقة",
              tint = if (result.previousAyah != null) {
                MaterialTheme.colorScheme.primary
              } else {
                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
              },
            )
          }
        }

        Column(
          horizontalAlignment = Alignment.CenterHorizontally,
          modifier = Modifier
            .weight(1f)
            .padding(horizontal = 8.dp),
        ) {
          Text(
            text = surahAndAyahLabel,
            style = MaterialTheme.typography.titleMedium.copy(
              fontFamily = AmiriFontFamily,
              fontWeight = FontWeight.Bold,
            ),
            color = MaterialTheme.colorScheme.primary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.testTag("mutashabihat_current_ayah_title"),
          )
        }

        Surface(
          shape = CircleShape,
          color = if (result.nextAyah != null) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
          } else {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
          },
        ) {
          IconButton(
            onClick = onNext,
            enabled = result.nextAyah != null,
            modifier = Modifier
              .minimumInteractiveComponentSize()
              .testTag("mutashabihat_next_ayah"),
          ) {
            Icon(
              imageVector = Icons.Filled.ChevronLeft,
              contentDescription = "الآية التالية",
              tint = if (result.nextAyah != null) {
                MaterialTheme.colorScheme.primary
              } else {
                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
              },
            )
          }
        }
      }

      Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.22f)),
        modifier = Modifier
          .fillMaxWidth()
          .heightIn(max = if (isLandscape) 128.dp else 190.dp),
      ) {
        val textScroll = rememberScrollState()
        Text(
          text = currentAyahAnnotated,
          onTextLayout = { textLayoutResult = it },
          style = MaterialTheme.typography.bodyLarge.copy(
            fontFamily = quranFontFamily,
            fontSize = if (isLandscape) 18.sp else 20.sp,
            lineHeight = if (isLandscape) 40.sp else 44.sp,
          ),
          color = MaterialTheme.colorScheme.onSurface,
          textAlign = TextAlign.Start,
          maxLines = Int.MAX_VALUE,
          overflow = TextOverflow.Visible,
          modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(textScroll)
            .pointerInput(result.currentVerseKey) {
              detectTapGestures { tapOffset ->
                val layout = textLayoutResult ?: return@detectTapGestures
                val tokens = latestTokens
                if (tokens.isEmpty()) return@detectTapGestures
                val charOffset = layout.getOffsetForPosition(tapOffset)
                val tappedIdx = findTappedTokenIndex(charOffset = charOffset, tokens = tokens)
                if (tappedIdx != null) {
                  latestOnTapWord(tappedIdx)
                }
              }
            }
            .padding(horizontal = 14.dp, vertical = 10.dp)
            .testTag("mutashabihat_current_ayah_text"),
        )
      }

      if (result.selectedWordRange == null) {
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          MIN_WORDS_FILTER_OPTIONS.forEach { (minWords, label) ->
            val selected = result.minConsecutiveWords == minWords
            FilterChip(
              selected = selected,
              onClick = { onSelectMinWords(minWords) },
              label = {
                Text(
                  text = label,
                  style = MaterialTheme.typography.labelMedium,
                  maxLines = 1,
                )
              },
              colors = FilterChipDefaults.filterChipColors(
                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                selectedLabelColor = MaterialTheme.colorScheme.primary,
              ),
              modifier = Modifier.testTag("mutashabihat_min_words_$minWords"),
            )
          }
        }
      } else {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = if (result.selectedWordRange.first == result.selectedWordRange.last) {
              "اضغط كلمة أخرى لتحديد نطاق"
            } else {
              "تم تحديد ${PrayerFormatters.toArabicIndicDigits(result.selectedWordRange.last - result.selectedWordRange.first + 1)} كلمات"
            },
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          FilledTonalButton(
            onClick = onClearWordSelection,
            shape = RoundedCornerShape(12.dp),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
            colors = ButtonDefaults.filledTonalButtonColors(
              containerColor = MaterialTheme.colorScheme.secondaryContainer,
              contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
            ),
            modifier = Modifier
              .minimumInteractiveComponentSize()
              .testTag("mutashabihat_clear_selection"),
          ) {
            Icon(
              imageVector = Icons.Filled.Close,
              contentDescription = null,
              modifier = Modifier.size(16.dp),
            )
            Spacer(Modifier.width(4.dp))
            Text(
              text = "إلغاء التحديد",
              style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
            )
          }
        }
      }

      Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (result.similarAyahs.isNotEmpty()) {
          MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
        } else {
          MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
        },
        modifier = Modifier.fillMaxWidth(),
      ) {
        Text(
          text = statusText,
          style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
          color = if (result.similarAyahs.isNotEmpty()) {
            MaterialTheme.colorScheme.primary
          } else {
            MaterialTheme.colorScheme.onSurfaceVariant
          },
          textAlign = TextAlign.Center,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 7.dp)
            .testTag("mutashabihat_status_line"),
        )
      }
    }
  }
}

@Composable
private fun SimilarAyahCard(
  item: SimilarAyahEntry,
  quranFontFamily: FontFamily,
  onGoToAyah: () -> Unit,
) {
  val highlightBg = MaterialTheme.colorScheme.secondary.copy(alpha = 0.22f)
  val highlightColor = MaterialTheme.colorScheme.primary
  val displayHeader = remember(item.surahName, item.ayahNumber) {
    "${item.surahName} • ${PrayerFormatters.toArabicIndicDigits(item.ayahNumber)}"
  }
  val annotatedText = remember(item.ayahText, item.highlightCharRanges, highlightBg, highlightColor) {
    buildMutashabihatHighlightedText(
      text = item.ayahText.ifBlank { "نص الآية غير متاح محلياً" },
      ranges = item.highlightCharRanges,
      highlightBg = highlightBg,
      highlightColor = highlightColor,
    )
  }

  Card(
    shape = RoundedCornerShape(16.dp),
    colors = CardDefaults.cardColors(
      containerColor = MaterialTheme.colorScheme.surface,
    ),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.22f)),
    elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    modifier = Modifier
      .fillMaxWidth()
      .testTag("mutashabihat_card_${item.verseKey}"),
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 16.dp, vertical = 14.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Text(
        text = displayHeader,
        style = MaterialTheme.typography.titleMedium.copy(
          fontFamily = AmiriFontFamily,
          fontWeight = FontWeight.Bold,
        ),
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.testTag("mutashabihat_card_header_${item.verseKey}"),
      )

      Text(
        text = annotatedText,
        style = MaterialTheme.typography.bodyLarge.copy(
          fontFamily = quranFontFamily,
          fontSize = 20.sp,
          lineHeight = 44.sp,
        ),
        color = MaterialTheme.colorScheme.onSurface,
        textAlign = TextAlign.Start,
        maxLines = Int.MAX_VALUE,
        overflow = TextOverflow.Visible,
        modifier = Modifier
          .fillMaxWidth()
          .testTag("mutashabihat_card_text_${item.verseKey}"),
      )

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.End,
      ) {
        FilledTonalButton(
          onClick = onGoToAyah,
          shape = RoundedCornerShape(12.dp),
          contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
          colors = ButtonDefaults.filledTonalButtonColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f),
            contentColor = MaterialTheme.colorScheme.primary,
          ),
          modifier = Modifier
            .minimumInteractiveComponentSize()
            .testTag("mutashabihat_goto_${item.verseKey}"),
        ) {
          Icon(
            imageVector = Icons.Filled.ChevronLeft,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
          )
          Spacer(Modifier.width(4.dp))
          Text(
            text = "اذهب للآية",
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
          )
        }
      }
    }
  }
}

private val MIN_WORDS_FILTER_OPTIONS = listOf(
  1 to "كلمة فأكثر",
  2 to "كلمتان فأكثر",
  3 to "٣ كلمات فأكثر",
  4 to "٤ كلمات فأكثر",
  5 to "٥ كلمات فأكثر",
)

internal fun findTappedTokenIndex(
  charOffset: Int,
  tokens: List<AyahWordToken>,
): Int? {
  if (tokens.isEmpty()) return null
  tokens.firstOrNull { charOffset in it.charRange }?.let { return it.index }
  tokens.firstOrNull { (charOffset - 1) in it.charRange }?.let { return it.index }

  var bestIdx: Int? = null
  var bestDist = Int.MAX_VALUE
  for (tok in tokens) {
    val d = when {
      charOffset < tok.charRange.first -> tok.charRange.first - charOffset
      charOffset > tok.charRange.last -> charOffset - tok.charRange.last
      else -> 0
    }
    if (d < bestDist) {
      bestDist = d
      bestIdx = tok.index
    }
  }
  return if (bestDist <= 4) bestIdx else null
}

internal fun formatMutashabihatMenuLabel(count: Int): String {
  return if (count > 0) {
    "المتشابهات • ${PrayerFormatters.toArabicIndicDigits(count)} آية"
  } else {
    "المتشابهات • غير متوفر"
  }
}

internal fun formatMutashabihatStatusLine(
  similarCount: Int,
  selectedPhraseDisplay: String? = null,
): String {
  if (!selectedPhraseDisplay.isNullOrBlank()) {
    return "${PrayerFormatters.toArabicIndicDigits(similarCount)} آية تحتوي على: $selectedPhraseDisplay"
  }
  return if (similarCount > 0) {
    "متوفر: ${PrayerFormatters.toArabicIndicDigits(similarCount)} آية متشابهة"
  } else {
    "غير متوفر: لا توجد آيات متشابهة لهذه الآية"
  }
}

internal fun resolveMutashabihatQuranFontFamily(context: Context): FontFamily {
  val loaded = runCatching { ResourcesCompat.getFont(context, R.font.amiri_quran) }.getOrNull()
  return if (loaded != null) {
    runCatching { FontFamily(Font(R.font.amiri_quran, FontWeight.Normal)) }.getOrDefault(AmiriFontFamily)
  } else {
    AmiriFontFamily
  }
}

@Composable
private fun rememberMutashabihatQuranFontFamily(): FontFamily {
  val context = LocalContext.current
  return remember(context) { resolveMutashabihatQuranFontFamily(context) }
}

internal fun buildMutashabihatHighlightedText(
  text: String,
  ranges: List<IntRange>,
  highlightBg: Color,
  highlightColor: Color,
): AnnotatedString {
  if (text.isEmpty() || ranges.isEmpty()) return AnnotatedString(text)
  return buildAnnotatedString {
    append(text)
    val len = text.length
    for (r in ranges) {
      val start = r.first.coerceIn(0, len - 1)
      val endExclusive = (r.last + 1).coerceIn(start + 1, len)
      // Keep only color/background on whole-word spans (no weight change) so Arabic letter
      // shaping and stacked Quranic marks join seamlessly across highlighted boundaries.
      addStyle(
        style = SpanStyle(
          background = highlightBg,
          color = highlightColor,
        ),
        start = start,
        end = endExclusive,
      )
    }
  }
}
