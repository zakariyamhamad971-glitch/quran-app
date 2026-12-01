package com.example.data.pdf

import androidx.compose.runtime.Immutable

const val MUSHAF_BASE_URL = "https://raw.githubusercontent.com/zakariyamhamad971-glitch/quran-mushafs/main/"

@Immutable
data class PdfMushafEntry(
  val id: String,
  val order: Int,
  val file: String,
  val thumb: String,
  val titleAr: String,
  val riwayaAr: String,
  val pages: Int,
  val sizeMB: Double,
  val apiRiwayaIds: List<Int>,
  val cropLeftPt: Float = 0f,
  val cropRightPt: Float = 0f,
  val kind: String? = null,
  val parentIds: List<String> = emptyList(),
  val sourceAr: String? = null,
  val creditAr: String? = null,
) {
  val isVariant: Boolean
    get() = kind.equals("variant", ignoreCase = true)

  val isCombined: Boolean
    get() = kind.equals("combined", ignoreCase = true)

  val isExtendedQiraatMushaf: Boolean
    get() = isVariant || isCombined || (id.trim().toIntOrNull()?.let { it >= 21 } == true)
}

@Immutable
data class PdfLineStripFraction(
  val srcTopFraction: Float,
  val srcBottomFraction: Float,
  val minXFraction: Float,
  val maxXFraction: Float,
)

@Immutable
data class PdfPageSegmentation(
  val hasLabelBand: Boolean = false,
  val labelCutFraction: Float = 0f,
  val hasLegendBand: Boolean = false,
  val legendCutFraction: Float = 1f,
  val textMinXFraction: Float = 0f,
  val textMaxXFraction: Float = 1f,
  val textMinYFraction: Float = 0f,
  val textMaxYFraction: Float = 1f,
  val widestLineWidthFraction: Float = 1f,
  val isFewLines: Boolean = false,
  val lines: List<PdfLineStripFraction> = emptyList(),
)

@Immutable
data class PdfMushafTransferState(
  val mushafId: String,
  val isDownloadingOffline: Boolean = false,
  val isStreamingOpen: Boolean = false,
  val progressPercent: Int = 0,
  val downloadedBytes: Long = 0L,
  val totalBytes: Long = 0L,
  val errorMessage: String? = null,
) {
  val isBusy: Boolean get() = isDownloadingOffline || isStreamingOpen
}

enum class ColorSwatchStyle {
  FILLED,
  RING,
}

@Immutable
data class RiwayaColorGuideItem(
  val label: String,
  val colorHex: String,
  val style: ColorSwatchStyle = ColorSwatchStyle.FILLED,
  val descAr: String? = null,
)

@Immutable
data class RiwayaColorGuideSection(
  val id: String,
  val riwayaAr: String,
  val items: List<RiwayaColorGuideItem>,
  val notesAr: List<String> = emptyList(),
  val creditAr: String? = null,
)

@Immutable
data class ColorsGuideData(
  val version: Int = 1,
  val riwayat: List<RiwayaColorGuideSection> = emptyList(),
)

