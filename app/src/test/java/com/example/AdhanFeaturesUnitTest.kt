package com.example

import android.media.AudioAttributes
import android.media.AudioManager
import com.example.data.prayer.AdhanAudioChannel
import com.example.data.prayer.AdhanSettingsState
import com.example.data.prayer.AdhanSoundRepository
import com.example.data.prayer.AdhanVolumeController
import com.example.data.prayer.KiwifuAdhanParser
import com.example.data.prayer.KiwifuRemoteFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.RandomAccessFile

class AdhanFeaturesUnitTest {

  @Test
  fun curatedMustafaIsmailRast_isFirst_andPreservesAllExistingMuezzins() {
    val kiwifuFiles = listOf(
      KiwifuRemoteFile("أذان الشيخ مصطفى إسماعيل.mp3", 1_200_000L),
      KiwifuRemoteFile("Adhan Al-Minshawi.mp3", 900_000L),
      KiwifuRemoteFile("Adhan Makkah - Ali Mulla.mp3", 1_500_000L),
    )
    val parsedKiwifu = KiwifuAdhanParser.parseListingToGroups(kiwifuFiles)
    val merged = AdhanSoundRepository.prependCuratedGroups(parsedKiwifu)

    assertEquals(parsedKiwifu.size + 1, merged.size)
    val first = merged.first()
    assertEquals(AdhanSoundRepository.CURATED_MUSTAFA_RAST_GROUP_ID, first.id)
    assertEquals("الشيخ مصطفى إسماعيل – مقام الراست", first.arabicName)
    assertEquals("مقام الراست", first.placeDetailAr)
    assertEquals(1, first.recordings.size)
    assertEquals(
      "https://raw.githubusercontent.com/zakariyamhamad971-glitch/quran-mushafs/main/mustafa_ismail_rast.m4a",
      first.recordings.first().primaryUrl,
    )
    assertEquals("mustafa_ismail_rast.m4a", first.recordings.first().fileName)

    // Existing Kiwifu Mustafa Ismail remains untouched in the list
    assertTrue(merged.drop(1).any { it.arabicName.contains("مصطفى إسماعيل") })
  }

  @Test
  fun curatedMustafaIsmailRast_matchesArabicSearchQueries() {
    val kiwifuFiles = listOf(
      KiwifuRemoteFile("Adhan Makkah - Ali Mulla.mp3", 1_500_000L),
      KiwifuRemoteFile("Adhan Al-Minshawi.mp3", 900_000L),
    )
    val merged = AdhanSoundRepository.prependCuratedGroups(
      KiwifuAdhanParser.parseListingToGroups(kiwifuFiles),
    )

    listOf("مصطفى", "إسماعيل", "راست", "الراست").forEach { query ->
      val results = KiwifuAdhanParser.searchAndRankGroups(merged, query)
      assertTrue("Expected query '$query' to match curated Mustafa Ismail Rast", results.isNotEmpty())
      assertEquals(AdhanSoundRepository.CURATED_MUSTAFA_RAST_GROUP_ID, results.first().id)
    }
  }

  @Test
  fun validateDownloadedAudioFile_validatesM4aFtypHeaderAndSize() {
    val dir = kotlin.io.path.createTempDirectory("qabasat_m4a_test_").toFile()
    try {
      // 1) Valid > 1 MB file with MP4/M4A 'ftyp' header at bytes 4..7
      val validM4a = File(dir, "valid.m4a")
      RandomAccessFile(validM4a, "rw").use { raf ->
        raf.setLength(1_500_000L)
        raf.seek(0L)
        raf.write(byteArrayOf(0x00, 0x00, 0x00, 0x20, 'f'.code.toByte(), 't'.code.toByte(), 'y'.code.toByte(), 'p'.code.toByte()))
      }
      assertNull(AdhanSoundRepository.validateDownloadedAudioFile(validM4a, isM4a = true))

      // 2) Too small file (< 1 MB) -> rejected
      val smallM4a = File(dir, "small.m4a")
      smallM4a.writeBytes(
        byteArrayOf(0x00, 0x00, 0x00, 0x20, 'f'.code.toByte(), 't'.code.toByte(), 'y'.code.toByte(), 'p'.code.toByte()) +
          ByteArray(1024),
      )
      assertNotNull(AdhanSoundRepository.validateDownloadedAudioFile(smallM4a, isM4a = true))

      // 3) Large HTML/corrupted payload without 'ftyp' -> rejected
      val invalidHeaderM4a = File(dir, "corrupt.m4a")
      RandomAccessFile(invalidHeaderM4a, "rw").use { raf ->
        raf.setLength(1_500_000L)
        raf.seek(0L)
        raf.write("<html!!>".toByteArray(Charsets.US_ASCII))
      }
      assertNotNull(AdhanSoundRepository.validateDownloadedAudioFile(invalidHeaderM4a, isM4a = true))
    } finally {
      dir.deleteRecursively()
    }
  }

  @Test
  fun adhanAudioChannel_andMinimumVolumeGuard_defaultsAndCalculationsAreExact() {
    val defaults = AdhanSettingsState()
    assertEquals(AdhanAudioChannel.MEDIA, defaults.audioChannel)
    assertEquals("الوسائط", defaults.audioChannel.arabicLabel)
    assertTrue(defaults.minVolumeGuardEnabled)

    assertEquals(AudioManager.STREAM_MUSIC, AdhanVolumeController.streamTypeFor(AdhanAudioChannel.MEDIA))
    assertEquals(AudioAttributes.USAGE_MEDIA, AdhanVolumeController.audioUsageFor(AdhanAudioChannel.MEDIA))
    assertEquals(AudioManager.STREAM_ALARM, AdhanVolumeController.streamTypeFor(AdhanAudioChannel.ALARM))
    assertEquals(AudioAttributes.USAGE_ALARM, AdhanVolumeController.audioUsageFor(AdhanAudioChannel.ALARM))

    // Minimum 40% target guard: max 15 -> ceil(6.0) = 6; muted/low -> raised to 6, >= 6 -> untouched (null)
    assertEquals(6, AdhanVolumeController.computeMinimumGuardTargetVolume(currentVolume = 0, maxVolume = 15))
    assertEquals(6, AdhanVolumeController.computeMinimumGuardTargetVolume(currentVolume = 5, maxVolume = 15))
    assertNull(AdhanVolumeController.computeMinimumGuardTargetVolume(currentVolume = 6, maxVolume = 15))
    assertNull(AdhanVolumeController.computeMinimumGuardTargetVolume(currentVolume = 15, maxVolume = 15))

    // Percentage formatting accuracy
    assertEquals(0, AdhanVolumeController.volumePercent(0, 15))
    assertEquals(40, AdhanVolumeController.volumePercent(6, 15))
    assertEquals(100, AdhanVolumeController.volumePercent(15, 15))
    assertFalse(AdhanAudioChannel.fromKey("UNKNOWN") == AdhanAudioChannel.ALARM)
    assertEquals(AdhanAudioChannel.ALARM, AdhanAudioChannel.fromKey("ALARM"))
  }
}
