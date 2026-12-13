package com.example.viewmodel

import android.app.Application
import androidx.compose.runtime.Immutable
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.khatma.KhatmaCalculator
import com.example.data.tasbih.TasbihCatalog
import com.example.data.tasbih.TasbihDayBar
import com.example.data.tasbih.TasbihPersistedState
import com.example.data.tasbih.TasbihPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.Calendar

@Immutable
data class TasbihUiState(
  val isLoaded: Boolean = false,
  val selectedPresetIndex: Int = 0,
  val customPhrase: String = "",
  val activePhraseAr: String = TasbihCatalog.presets.first().textAr,
  val count: Int = 0,
  val target: Int = 33,
  val hapticEnabled: Boolean = true,
  val soundEnabled: Boolean = false,
  val keepScreenOn: Boolean = false,
  val todayCount: Int = 0,
  val weeklyTotalCount: Int = 0,
  val sevenDayBars: List<TasbihDayBar> = emptyList(),
  val canUndo: Boolean = false,
  val targetCompletedEventId: Long = 0L,
) {
  val isCustomPhraseSelected: Boolean
    get() = selectedPresetIndex == TasbihPersistedState.CUSTOM_PRESET_INDEX

  val cycleProgressFraction: Float
    get() {
      val safeTarget = target.coerceAtLeast(1)
      if (count <= 0) return 0f
      val rem = count % safeTarget
      return if (rem == 0) 1f else rem.toFloat() / safeTarget.toFloat()
    }

  val completedCycles: Int
    get() = (count / target.coerceAtLeast(1)).coerceAtLeast(0)
}

class TasbihViewModel @JvmOverloads constructor(
  application: Application,
  private val preferences: TasbihPreferences = TasbihPreferences(application),
  private val todayDateProvider: () -> String = { KhatmaCalculator.currentLocalDateKey() },
) : AndroidViewModel(application) {

  private val prefsMutex = Mutex()
  private var latestPersisted = TasbihPersistedState()
  private var hasLocalMutation = false
  private var targetEventSeq = 0L
  private val undoDateKeyStack = ArrayDeque<String>()

  private val _uiState = MutableStateFlow(
    buildUiState(
      persisted = latestPersisted,
      todayKey = todayDateProvider(),
      isLoaded = false,
      canUndo = false,
      targetCompletedEventId = 0L,
    ),
  )
  val uiState: StateFlow<TasbihUiState> = _uiState.asStateFlow()

  init {
    viewModelScope.launch {
      val initial = runCatching {
        prefsMutex.withLock { preferences.stateFlow.first() }
      }.getOrNull()
      if (initial != null && !hasLocalMutation) {
        latestPersisted = initial
      }
      emitCurrentState(isLoaded = true)
    }
  }

  fun refreshTodayStats() {
    emitCurrentState(isLoaded = _uiState.value.isLoaded)
  }

  fun tapIncrement() {
    val todayKey = todayDateProvider()
    val newCount = (latestPersisted.count + 1).coerceAtLeast(1)
    val safeTarget = latestPersisted.target.coerceAtLeast(1)
    val updatedDaily = latestPersisted.dailyCountsByDateKey.toMutableMap().apply {
      put(todayKey, (get(todayKey) ?: 0) + 1)
    }
    if (undoDateKeyStack.size >= MAX_UNDO_HISTORY) {
      undoDateKeyStack.removeFirst()
    }
    undoDateKeyStack.addLast(todayKey)

    if (newCount % safeTarget == 0) {
      targetEventSeq += 1L
    }

    commitMutation(
      latestPersisted.copy(
        count = newCount,
        dailyCountsByDateKey = updatedDaily,
      ),
      todayKey = todayKey,
    )
  }

  fun undoLastTap() {
    if (undoDateKeyStack.isEmpty()) return
    val tapDateKey = undoDateKeyStack.removeLast()
    val todayKey = todayDateProvider()
    val newCount = (latestPersisted.count - 1).coerceAtLeast(0)
    val updatedDaily = latestPersisted.dailyCountsByDateKey.toMutableMap().apply {
      val currentDayVal = get(tapDateKey) ?: 0
      if (currentDayVal <= 1) {
        remove(tapDateKey)
      } else {
        put(tapDateKey, currentDayVal - 1)
      }
    }
    commitMutation(
      latestPersisted.copy(
        count = newCount,
        dailyCountsByDateKey = updatedDaily,
      ),
      todayKey = todayKey,
    )
  }

  fun resetCounter() {
    undoDateKeyStack.clear()
    commitMutation(
      latestPersisted.copy(count = 0),
      todayKey = todayDateProvider(),
    )
  }

  fun selectPreset(index: Int) {
    val safeIndex = index.coerceIn(0, TasbihCatalog.presets.lastIndex)
    commitMutation(
      latestPersisted.copy(selectedPresetIndex = safeIndex),
      todayKey = todayDateProvider(),
    )
  }

  fun selectCustomPhrase(phrase: String) {
    val cleaned = phrase.trim()
    if (cleaned.isBlank()) return
    commitMutation(
      latestPersisted.copy(
        selectedPresetIndex = TasbihPersistedState.CUSTOM_PRESET_INDEX,
        customPhrase = cleaned,
      ),
      todayKey = todayDateProvider(),
    )
  }

  fun setTarget(target: Int) {
    val safeTarget = target.coerceIn(TasbihCatalog.MIN_TARGET, TasbihCatalog.MAX_TARGET)
    commitMutation(
      latestPersisted.copy(target = safeTarget),
      todayKey = todayDateProvider(),
    )
  }

  fun setHapticEnabled(enabled: Boolean) {
    commitMutation(
      latestPersisted.copy(hapticEnabled = enabled),
      todayKey = todayDateProvider(),
    )
  }

  fun setSoundEnabled(enabled: Boolean) {
    commitMutation(
      latestPersisted.copy(soundEnabled = enabled),
      todayKey = todayDateProvider(),
    )
  }

  fun setKeepScreenOn(enabled: Boolean) {
    commitMutation(
      latestPersisted.copy(keepScreenOn = enabled),
      todayKey = todayDateProvider(),
    )
  }

  private fun commitMutation(
    next: TasbihPersistedState,
    todayKey: String,
  ) {
    hasLocalMutation = true
    latestPersisted = next
    emitCurrentState(isLoaded = true, todayKey = todayKey)
    val snapshotToPersist = next
    viewModelScope.launch(Dispatchers.IO) {
      prefsMutex.withLock {
        preferences.saveState(snapshotToPersist)
      }
    }
  }

  private fun emitCurrentState(
    isLoaded: Boolean,
    todayKey: String = todayDateProvider(),
  ) {
    _uiState.value = buildUiState(
      persisted = latestPersisted,
      todayKey = todayKey,
      isLoaded = isLoaded,
      canUndo = undoDateKeyStack.isNotEmpty() && latestPersisted.count > 0,
      targetCompletedEventId = targetEventSeq,
    )
  }

  companion object {
    private const val MAX_UNDO_HISTORY = 250

    private val shortArabicWeekdays = arrayOf(
      "أحد",
      "إثنين",
      "ثلاثاء",
      "أربعاء",
      "خميس",
      "جمعة",
      "سبت",
    )

    internal fun buildSevenDayBars(
      dailyCountsByDateKey: Map<String, Int>,
      todayKey: String,
    ): List<TasbihDayBar> {
      return (-6..0).map { offset ->
        val dateKey = KhatmaCalculator.addDays(todayKey, offset)
        val cal = KhatmaCalculator.parseDateKeyToUtcNoonCal(dateKey)
        val weekdayLabel = if (cal != null) {
          val dowIdx = (cal.get(Calendar.DAY_OF_WEEK) - Calendar.SUNDAY).coerceIn(0, 6)
          shortArabicWeekdays[dowIdx]
        } else {
          dateKey.takeLast(2)
        }
        TasbihDayBar(
          dateKey = dateKey,
          dayShortLabelAr = weekdayLabel,
          count = (dailyCountsByDateKey[dateKey] ?: 0).coerceAtLeast(0),
          isToday = offset == 0,
        )
      }
    }

    internal fun buildUiState(
      persisted: TasbihPersistedState,
      todayKey: String,
      isLoaded: Boolean,
      canUndo: Boolean,
      targetCompletedEventId: Long,
    ): TasbihUiState {
      val bars = buildSevenDayBars(persisted.dailyCountsByDateKey, todayKey)
      val todayCount = (persisted.dailyCountsByDateKey[todayKey] ?: 0).coerceAtLeast(0)
      return TasbihUiState(
        isLoaded = isLoaded,
        selectedPresetIndex = persisted.selectedPresetIndex,
        customPhrase = persisted.customPhrase,
        activePhraseAr = persisted.activePhraseAr,
        count = persisted.count,
        target = persisted.target,
        hapticEnabled = persisted.hapticEnabled,
        soundEnabled = persisted.soundEnabled,
        keepScreenOn = persisted.keepScreenOn,
        todayCount = todayCount,
        weeklyTotalCount = bars.sumOf { it.count },
        sevenDayBars = bars,
        canUndo = canUndo,
        targetCompletedEventId = targetCompletedEventId,
      )
    }
  }
}
