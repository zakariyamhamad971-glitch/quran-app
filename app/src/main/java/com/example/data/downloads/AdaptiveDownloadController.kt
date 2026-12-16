package com.example.data.downloads

import kotlin.math.min

/**
 * Adaptive concurrency & timeout controller:
 * - Default concurrency = 3 parallel downloads
 * - Automatically steps down (3 -> 2 -> 1) and applies gentler timeouts + exponential backoff
 *   when repeated transient network failures / timeouts / 5xx / 429 occur
 * - Automatically steps back up (1 -> 2 -> 3) after consecutive clean completions
 */
class AdaptiveDownloadController(
  initialMaxConcurrency: Int = DEFAULT_MAX_CONCURRENCY,
) {
  companion object {
    const val DEFAULT_MAX_CONCURRENCY = 3
    const val MIN_CONCURRENCY = 1
    const val MAX_CONCURRENCY = 3
    private const val SUCCESS_STREAK_TO_STEP_UP = 3
    private const val FAILURE_STREAK_TO_STEP_DOWN = 2
    private const val BASE_BACKOFF_MS = 1_500L
    private const val MAX_BACKOFF_MS = 30_000L
  }

  private val lock = Any()
  private var maxConcurrency: Int = initialMaxConcurrency.coerceIn(MIN_CONCURRENCY, MAX_CONCURRENCY)
  private var consecutiveFailures: Int = 0
  private var consecutiveSuccesses: Int = 0

  val currentConcurrency: Int
    get() = synchronized(lock) { maxConcurrency }

  val isDegraded: Boolean
    get() = synchronized(lock) { maxConcurrency < DEFAULT_MAX_CONCURRENCY }

  val degradedLevel: Int
    get() = synchronized(lock) { (DEFAULT_MAX_CONCURRENCY - maxConcurrency).coerceAtLeast(0) }

  fun currentBackoffDelayMs(): Long = synchronized(lock) {
    if (consecutiveFailures <= 0) return 0L
    val exp = (consecutiveFailures - 1).coerceIn(0, 5)
    min(MAX_BACKOFF_MS, BASE_BACKOFF_MS * (1L shl exp))
  }

  fun recordSuccess(): Pair<Int, Boolean> = synchronized(lock) {
    consecutiveFailures = 0
    consecutiveSuccesses++
    if (consecutiveSuccesses >= SUCCESS_STREAK_TO_STEP_UP && maxConcurrency < MAX_CONCURRENCY) {
      maxConcurrency++
      consecutiveSuccesses = 0
    }
    maxConcurrency to isDegraded
  }

  fun recordTransientFailure(): Triple<Int, Boolean, Long> = synchronized(lock) {
    consecutiveSuccesses = 0
    consecutiveFailures++
    if (consecutiveFailures >= FAILURE_STREAK_TO_STEP_DOWN && maxConcurrency > MIN_CONCURRENCY) {
      maxConcurrency--
    }
    val backoff = currentBackoffDelayMs()
    Triple(maxConcurrency, isDegraded, backoff)
  }

  fun reset() = synchronized(lock) {
    maxConcurrency = DEFAULT_MAX_CONCURRENCY
    consecutiveFailures = 0
    consecutiveSuccesses = 0
  }
}
