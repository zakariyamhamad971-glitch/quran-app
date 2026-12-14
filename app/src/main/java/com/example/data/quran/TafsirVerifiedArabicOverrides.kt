package com.example.data.quran

import androidx.core.text.BidiFormatter
import androidx.core.text.TextDirectionHeuristicsCompat
import java.util.Locale

/**
 * Exact verified Arabic display names for Tafsir / Irab / Translation resources,
 * keyed by trailing numeric resource ID (from `qul.tarteel.ai/resources/tafsir/<id>`)
 * or by `(normalized source, exact English name, language)` for unnumbered entries.
 *
 * Resources outside these tables keep their exact original source text untouched
 * (with no transliteration and no guessed translation).
 */
object TafsirVerifiedArabicOverrides {

  val VERIFIED_NAMES_BY_RESOURCE_NUMBER: Map<String, String> = mapOf(
    "250" to "السراج في بيان غريب القرآن",
    "251" to "المختصر في التفسير (مركز تفسير للدراسات القرآنية)",
    "308" to "تفسير السعدي (الشيخ عبد الرحمن السعدي)",
    "499" to "تفسير ابن أبي زمنين",
    "507" to "تفسير أبي بكر جابر الجزائري",
    "506" to "إعراب القرآن الكريم (محيي الدين الدرويش)",
    "498" to "تفسير نظم الدرر للبقاعي",
    "453" to "المختصر في تفسير القرآن الكريم – السنهالية",
    "266" to "المختصر في تفسير القرآن الكريم – الإنجليزية (مركز تفسير للدراسات القرآنية)",
    "265" to "المختصر في تفسير القرآن الكريم – اليابانية",
    "262" to "المختصر في تفسير القرآن الكريم – الروسية",
    "267" to "المختصر في تفسير القرآن الكريم – البنغالية",
    "254" to "المختصر في تفسير القرآن الكريم – التاغالوغية",
    "264" to "المختصر في تفسير القرآن الكريم – الصينية",
    "255" to "المختصر في تفسير القرآن الكريم – الآسامية",
    "253" to "المختصر في تفسير القرآن الكريم – الإيطالية",
    "252" to "المختصر في تفسير القرآن الكريم – البوسنية",
    "256" to "المختصر في تفسير القرآن الكريم – الملايالامية",
    "258" to "المختصر في تفسير القرآن الكريم – التركية",
    "257" to "المختصر في تفسير القرآن الكريم – الخميرية",
    "259" to "المختصر في تفسير القرآن الكريم – الفرنسية",
    "261" to "المختصر في تفسير القرآن الكريم – الفيتنامية",
    "263" to "المختصر في تفسير القرآن الكريم – الفارسية",
    "260" to "المختصر في تفسير القرآن الكريم – الإندونيسية",
    "268" to "المختصر في تفسير القرآن الكريم – الإسبانية",
    "541" to "المختصر في تفسير القرآن الكريم – التايلاندية",
    "540" to "المختصر في تفسير القرآن الكريم – التيلوغوية",
    "539" to "المختصر في تفسير القرآن الكريم – الأويغورية",
    "533" to "المختصر في تفسير القرآن الكريم – البشتوية",
    "537" to "المختصر في تفسير القرآن الكريم – الأذرية",
    "534" to "المختصر في تفسير القرآن الكريم – الفولانية",
    "538" to "المختصر في تفسير القرآن الكريم – الأوزبكية",
    "543" to "المختصر في تفسير القرآن الكريم – الصربية",
    "542" to "المختصر في تفسير القرآن الكريم – الكردية",
    "554" to "المختصر في تفسير القرآن الكريم – التاميلية",
    "536" to "المختصر في تفسير القرآن الكريم – القرغيزية",
    "535" to "المختصر في تفسير القرآن الكريم – الهندية",
    "283" to "تفسير السعدي – الألبانية",
    "310" to "تفسير السعدي – الروسية",
    "309" to "تفسير السعدي – الأردية",
    "503" to "تفسير السعدي – الإندونيسية",
    "485" to "تفسير السعدي – الفارسية",
    "484" to "تفسير السعدي – التركية",
    "24" to "تفسير السعدي (تيسير الكريم الرحمن)",
    "36" to "تفسير السعدي – الروسية",
    "307" to "تفسير ابن كثير – الروسية",
    "306" to "تفسير ابن كثير – التركية",
    "35" to "تفسير ابن كثير – الإنجليزية",
    "22" to "تفسير ابن كثير",
    "30" to "تفسير ابن كثير – الأردية",
    "31" to "تفسير ابن كثير – البنغالية",
    "504" to "إعراب الميسر",
    "25" to "التحرير والتنوير (ابن عاشور)",
    "23" to "تفسير القرطبي",
    "27" to "تفسير البغوي",
    "28" to "في ظلال القرآن – الأردية",
    "29" to "بيان القرآن – الأردية",
    "26" to "التفسير الوسيط",
    "34" to "معارف القرآن (مفتي محمد شفيع) – الإنجليزية",
    "38" to "التفسير الميسر",
    "41" to "تفسير الجلالين – الإندونيسية",
    "32" to "أحسن البيان – البنغالية",
    "39" to "تفسير فتح المجيد – البنغالية",
    "33" to "تفسير أبو بكر زكريا – البنغالية",
    "42" to "تذكير القرآن (مولانا وحيد الدين خان) – الإنجليزية",
    "43" to "تذكير القرآن (مولانا وحيد الدين خان) – الأردية",
    "40" to "تفسير ريبار – الكردية",
    "509" to "المحرر الوجيز (ابن عطية)",
    "37" to "تفسير الطبري",
    "511" to "التفسير البسيط (الواحدي)",
    "515" to "إعراب القرآن الكريم (أحمد عبيد الدعاس)",
    "514" to "تفسير النسفي",
    "519" to "الميسر في غريب القرآن",
    "516" to "اللباب في علوم الكتاب (ابن عادل)",
    "523" to "تفسير الجلالين (جلال الدين المحلي وجلال الدين السيوطي)",
    "518" to "تفسير البيضاوي",
    "520" to "الجدول في إعراب القرآن",
    "488" to "تفسير الرازي",
    "573" to "تفسير الجلالين – الإنجليزية",
    "491" to "تفسير ابن جزي",
    "492" to "موسوعة التفسير المأثور",
    "487" to "تحليل كلمات القرآن",
    "486" to "تفسير ابن عثيمين",
    "524" to "محاسن التأويل (القاسمي)",
    "529" to "تفسير السمعاني",
    "526" to "البحر المحيط (أبو حيان)",
    "528" to "تفسير الثعالبي",
    "527" to "تفسير الثعالبي",
    "525" to "أضواء البيان (الشنقيطي)",
    "489" to "الوجيز (الواحدي)",
    "494" to "فتح القدير (الشوكاني)",
    "522" to "النشر في القراءات العشر (ابن الجزري)",
    "496" to "تفسير ابن الجوزي",
    "500" to "تفسير ابن القيم",
    "493" to "الدر المنثور (السيوطي)",
    "508" to "جامع البيان (الإيجي)",
    "513" to "تفسير السمرقندي",
    "502" to "تفسير ابن أبي حاتم",
    "501" to "تفسير الألوسي",
    "505" to "الدر المصون (السمين الحلبي)",
    "517" to "تدبر وعمل",
    "495" to "فتح البيان في مقاصد القرآن (القنوجي)",
    "497" to "تفسير أبي السعود",
    "512" to "تفسير الماوردي",
    "510" to "الكشاف (الزمخشري)",
  )

  private data class UnnumberedOverrideKey(
    val sourceKey: String,
    val exactName: String,
    val languageKey: String,
  )

  private val UNNUMBERED_OVERRIDES: Map<UnnumberedOverrideKey, String> = mapOf(
    UnnumberedOverrideKey("quran.com", "Tafsir Fathul Majid", "bengali") to
      "تفسير فتح المجيد (عبد الرحمن بن حسن آل الشيخ) – البنغالية",
    UnnumberedOverrideKey("quran.com", "Tafseer Tanwir al-Miqbas", "arabic") to
      "تنوير المقباس من تفسير ابن عباس",
    UnnumberedOverrideKey("quran.com", "Fi Zilal al-Quran", "urdu") to
      "في ظلال القرآن (سيد قطب) – الأردية",
    UnnumberedOverrideKey("quran.com", "Tafsir Ibn Kathir", "urdu") to
      "تفسير ابن كثير – الأردية",
    UnnumberedOverrideKey("quran.com", "Tafsir Bayan ul Quran", "urdu") to
      "بيان القرآن (د. إسرار أحمد) – الأردية",
    UnnumberedOverrideKey("quran.com", "Tazkirul Quran(Maulana Wahiduddin Khan)", "urdu") to
      "تذكير القرآن (مولانا وحيد الدين خان) – الأردية",
    UnnumberedOverrideKey("quran.com", "Tazkirul Quran(Maulana Wahiduddin Khan)", "english") to
      "تذكير القرآن (مولانا وحيد الدين خان) – الإنجليزية",
    UnnumberedOverrideKey("www.altafsir.com", "Kashf Al-Asrar Tafsir", "english") to
      "تفسير كشف الأسرار",
    UnnumberedOverrideKey("www.altafsir.com", "Al Qushairi Tafsir", "english") to
      "تفسير القشيري",
    UnnumberedOverrideKey("www.altafsir.com", "Kashani Tafsir", "english") to
      "تفسير الكاشاني",
    UnnumberedOverrideKey("www.altafsir.com", "Tafsir al-Tustari", "english") to
      "تفسير التستري",
    UnnumberedOverrideKey("www.altafsir.com", "Asbab Al-Nuzul by Al-Wahidi", "english") to
      "أسباب النزول (الواحدي)",
    UnnumberedOverrideKey("www.altafsir.com", "Tanwîr al-Miqbâs min Tafsîr Ibn ‘Abbâs", "english") to
      "تنوير المقباس من تفسير ابن عباس",
    UnnumberedOverrideKey("www.altafsir.com", "Al-Jalalayn", "english") to
      "تفسير الجلالين",
    UnnumberedOverrideKey("quran-tafsir-jami-wajiz", "Tafsir Al-Jami' Al-Wajiz", "arabic") to
      "التفسير الجامع الوجيز",
  )

  fun extractResourceNumber(sourceUrl: String?): String? {
    val trimmed = sourceUrl?.trim().orEmpty()
    if (trimmed.isBlank()) return null
    val withoutQueryOrFragment = trimmed
      .substringBefore('?')
      .substringBefore('#')
      .trimEnd('/')
    val candidate = withoutQueryOrFragment.substringAfterLast('/')
    if (candidate.isEmpty() || !candidate.all { it in '0'..'9' }) return null
    return candidate
  }

  private fun normalizeUnnumberedSourceKey(sourceUrl: String?): String {
    val trimmed = sourceUrl?.trim().orEmpty()
    if (trimmed.isBlank()) return ""
    val clean = trimmed
      .substringBefore('?')
      .substringBefore('#')
      .trimEnd('/')
      .removePrefix("https://")
      .removePrefix("http://")
      .lowercase(Locale.ROOT)
    return when {
      clean == "quran.com" -> "quran.com"
      clean == "www.altafsir.com" -> "www.altafsir.com"
      clean == "quran-tafsir-jami-wajiz" || clean.endsWith("/quran-tafsir-jami-wajiz") ->
        "quran-tafsir-jami-wajiz"
      else -> clean
    }
  }

  fun findOverrideName(
    sourceUrl: String?,
    originalName: String = "",
    languageKey: String = "",
  ): String? {
    val id = extractResourceNumber(sourceUrl)
    if (id != null) {
      return VERIFIED_NAMES_BY_RESOURCE_NUMBER[id]
    }
    val sourceKey = normalizeUnnumberedSourceKey(sourceUrl)
    val cleanName = originalName.trim()
    val cleanLang = languageKey.trim().lowercase(Locale.ROOT)
    if (sourceKey.isBlank() || cleanName.isBlank() || cleanLang.isBlank()) return null
    return UNNUMBERED_OVERRIDES[UnnumberedOverrideKey(sourceKey, cleanName, cleanLang)]
  }

  fun wrapBidiForRtlDisplay(raw: String): String {
    if (raw.isBlank()) return raw
    val hasLatinOrUrl = raw.contains("://") || raw.any { it in 'A'..'Z' || it in 'a'..'z' }
    if (!hasLatinOrUrl) return raw
    val heuristic = if (raw.contains("://")) {
      TextDirectionHeuristicsCompat.LTR
    } else {
      TextDirectionHeuristicsCompat.FIRSTSTRONG_LTR
    }
    return BidiFormatter.getInstance(true).unicodeWrap(raw, heuristic)
  }
}
