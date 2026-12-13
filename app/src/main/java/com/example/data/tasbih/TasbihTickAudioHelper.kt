package com.example.data.tasbih

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import java.util.concurrent.Executors
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.sin

object TasbihTickAudioHelper {
  private const val SAMPLE_RATE_HZ = 22050
  private const val DURATION_MS = 18
  private val executor = Executors.newSingleThreadExecutor { runnable ->
    Thread(runnable, "tasbih-tick-audio").apply { isDaemon = true }
  }

  private val softClickPcm: ShortArray by lazy {
    buildSoftTickPcm(sampleRateHz = SAMPLE_RATE_HZ, durationMs = DURATION_MS, baseFreqHz = 880.0)
  }

  private val targetChimePcm: ShortArray by lazy {
    buildSoftTickPcm(sampleRateHz = SAMPLE_RATE_HZ, durationMs = 45, baseFreqHz = 1174.66)
  }

  fun playSoftTick(isTargetReached: Boolean = false) {
    executor.execute {
      runCatching {
        val samples = if (isTargetReached) targetChimePcm else softClickPcm
        val byteSize = samples.size * 2
        val minBuf = AudioTrack.getMinBufferSize(
          SAMPLE_RATE_HZ,
          AudioFormat.CHANNEL_OUT_MONO,
          AudioFormat.ENCODING_PCM_16BIT,
        )
        if (minBuf <= 0) return@runCatching
        val track = AudioTrack.Builder()
          .setAudioAttributes(
            AudioAttributes.Builder()
              .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
              .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
              .build(),
          )
          .setAudioFormat(
            AudioFormat.Builder()
              .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
              .setSampleRate(SAMPLE_RATE_HZ)
              .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
              .build(),
          )
          .setBufferSizeInBytes(maxOf(minBuf, byteSize))
          .setTransferMode(AudioTrack.MODE_STATIC)
          .build()

        try {
          track.write(samples, 0, samples.size)
          track.play()
          Thread.sleep(if (isTargetReached) 55L else 28L)
          track.stop()
        } finally {
          track.release()
        }
      }
    }
  }

  private fun buildSoftTickPcm(
    sampleRateHz: Int,
    durationMs: Int,
    baseFreqHz: Double,
  ): ShortArray {
    val count = ((sampleRateHz * durationMs) / 1000).coerceAtLeast(1)
    val out = ShortArray(count)
    val amplitude = 0.28 * Short.MAX_VALUE
    for (i in 0 until count) {
      val t = i.toDouble() / sampleRateHz.toDouble()
      val attack = (i.toDouble() / (sampleRateHz * 0.002)).coerceIn(0.0, 1.0)
      val decay = exp(-t * 140.0)
      val tone = sin(2.0 * PI * baseFreqHz * t) + 0.35 * sin(2.0 * PI * (baseFreqHz * 1.5) * t)
      out[i] = (tone * attack * decay * amplitude)
        .roundToInt()
        .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
        .toShort()
    }
    return out
  }
}
