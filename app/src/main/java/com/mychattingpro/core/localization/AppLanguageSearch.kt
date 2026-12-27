package com.mychattingpro.core.localization

import java.text.Normalizer
import java.util.Locale

private fun foldForSearch(input: String): String {
    val lowered = input.trim().lowercase(Locale.ROOT)
    if (lowered.isEmpty()) return ""
    val decomposed = Normalizer.normalize(lowered, Normalizer.Form.NFD)
    val builder = StringBuilder(decomposed.length)
    for (ch in decomposed) {
        val isCombining = Character.getType(ch) == Character.NON_SPACING_MARK.toInt()
        if (!isCombining) {
            builder.append(ch)
        } else if (builder.isNotEmpty() && builder.last() !in 'A'..'Z' && builder.last() !in 'a'..'z') {
            // Keep non-Latin marks (Bengali, Hindi, Arabic, Hebrew, Thai, etc.)
            builder.append(ch)
        }
    }
    return builder.toString()
}

private fun AppLanguage.rawKeywords(): String = when (this) {
    AppLanguage.BENGALI ->
        "bengali bangla bangladesh বাংলা বাংলাদেশ"
    AppLanguage.ENGLISH ->
        "english uk britain usa global ইংরেজি ইংল্যান্ড ব্রিটেন"
    AppLanguage.ARABIC ->
        "arabic saudi arabia আরবি সৌদি আরব"
    AppLanguage.URDU ->
        "urdu pakistan উর্দু পাকিস্তান"
    AppLanguage.CHINESE ->
        "chinese mandarin china চাইনা চীনা চীন"
    AppLanguage.KOREAN ->
        "korean south korea কোরিয়ান সাউথ কোরিয়া দক্ষিণ কোরিয়া"
    AppLanguage.HINDI ->
        "hindi india হিন্দি ভারত ইন্ডিয়া"
    AppLanguage.JAPANESE ->
        "japanese japan জাপানিজ জাপান"
    AppLanguage.VIETNAMESE ->
        "vietnamese vietnam ভিয়েতনামা ভিয়েতনাম ভিয়েতনামি"
    AppLanguage.RUSSIAN ->
        "russian russia রাশিয়ান রাশিয়া"
    AppLanguage.FRENCH ->
        "french france ফ্রান্স ফরাসি"
    AppLanguage.SPANISH_ARGENTINA ->
        "spanish argentina argentine আর্জেন্টাইন আর্জেন্টিনা স্প্যানিশ"
    AppLanguage.PORTUGUESE_BRAZIL ->
        "portuguese brazil brazilian ব্রাজিলিয়ান ব্রাজিল পর্তুগিজ"
    AppLanguage.PORTUGUESE ->
        "portuguese portugal পর্তুগিজ পর্তুগাল"
    AppLanguage.DUTCH ->
        "dutch netherlands holland নেদারল্যান্ড ডাচ হল্যান্ড"
    AppLanguage.GERMAN ->
        "german germany জার্মানি জার্মান"
    AppLanguage.ITALIAN ->
        "italian italy ইতালিয়ান ইতালি"
    AppLanguage.MALAY ->
        "malay malaysia malaysian মালয়েশিয়ান মালয়েশিয়া মালয়"
    AppLanguage.NEPALI ->
        "nepali nepal nepalian নেপালিয়ান নেপাল নেপালি"
    AppLanguage.ARABIC_BAHRAIN ->
        "arabic bahrain বাহরাইন আরবি"
    AppLanguage.MALAY_BRUNEI ->
        "malay brunei ব্রুনাই মালয়"
    AppLanguage.ARABIC_QATAR ->
        "arabic qatar কাতার আরবি"
    AppLanguage.ARABIC_UAE ->
        "arabic uae dubai emirates দুবাই আরব আমিরাত আরবি"
    AppLanguage.ARABIC_KUWAIT ->
        "arabic kuwait কুয়েত আরবি"
    AppLanguage.INDONESIAN ->
        "indonesian indonesia bahasa in ইন্দোনেশিয়ান ইন্দোনেশিয়া"
    AppLanguage.SPANISH_SPAIN ->
        "spanish spain espana স্পেন স্প্যানিশ"
    AppLanguage.CROATIAN ->
        "croatian croatia ক্রোয়েশিয়া ক্রোয়েশিয়ান"
    AppLanguage.POLISH ->
        "polish poland পোল্যান্ড পোলিশ"
    AppLanguage.FINNISH ->
        "finnish finland ফিনল্যান্ড ফিনিশ"
    AppLanguage.ICELANDIC ->
        "icelandic iceland আইসল্যান্ড আইসল্যান্ডিক"
    AppLanguage.IRISH ->
        "irish ireland gaelic আয়ারল্যান্ড আইরিশ"
    AppLanguage.SPANISH_COSTA_RICA ->
        "spanish costa rica কোস্টারিকা কোস্টা রিকা স্প্যানিশ"
    AppLanguage.ENGLISH_AUSTRALIA ->
        "english australia aussie অস্ট্রেলিয়া ইংরেজি"
    AppLanguage.GERMAN_AUSTRIA ->
        "german austria osterreich অস্ট্রিয়া জার্মান"
    AppLanguage.AFRIKAANS ->
        "afrikaans south africa সাউথ আফ্রিকা দক্ষিণ আফ্রিকা আফ্রিকান্স"
    AppLanguage.KOREAN_NORTH ->
        "korean north korea dprk নর্থ কোরিয়া উত্তর কোরিয়া কোরিয়ান"
    AppLanguage.THAI ->
        "thai thailand থাইল্যান্ড থাই"
    AppLanguage.HEBREW ->
        "hebrew israel iw হিব্রু ইসরায়েল"
    AppLanguage.TAMIL ->
        "tamil india sri lanka তামিল"
    AppLanguage.TURKISH ->
        "turkish turkey turkiye তুর্কি তুরস্ক"
    AppLanguage.PERSIAN ->
        "persian farsi iran ফার্সি ইরান পার্সিয়ান"
    AppLanguage.UKRAINIAN ->
        "ukrainian ukraine ইউক্রেনীয় ইউক্রেন"
    AppLanguage.SWEDISH ->
        "swedish sweden সুইডিশ সুইডেন"
    AppLanguage.GREEK ->
        "greek greece গ্রিক গ্রিস"
    AppLanguage.FILIPINO ->
        "filipino tagalog philippines fil ফিলিপিনো ফিলিপাইন তাগালগ"
    AppLanguage.SWAHILI ->
        "swahili kiswahili kenya tanzania সোয়াহিলি কেনিয়া"
    AppLanguage.ROMANIAN ->
        "romanian romania রোমানিয়ান রোমানিয়া"
    AppLanguage.CZECH ->
        "czech czechia czech republic চেক চেকিয়া"
    AppLanguage.HUNGARIAN ->
        "hungarian hungary magyar হাঙ্গেরিয়ান হাঙ্গেরি"
}

/**
 * Checks whether this [AppLanguage] matches a user-entered search query
 * across native name, English name, country, Bengali alias, and BCP-47 code.
 */
fun AppLanguage.matchesSearchQuery(rawQuery: String): Boolean {
    val q = rawQuery.trim()
    if (q.isEmpty()) return true
    val lowerQ = q.lowercase(Locale.ROOT)
    if (nativeLabel.lowercase(Locale.ROOT).contains(lowerQ) ||
        code.lowercase(Locale.ROOT).contains(lowerQ) ||
        speechLocaleTag.lowercase(Locale.ROOT).contains(lowerQ) ||
        rawKeywords().contains(lowerQ)
    ) {
        return true
    }
    val foldedQ = foldForSearch(lowerQ)
    if (foldedQ.isEmpty()) return false
    return foldForSearch(nativeLabel).contains(foldedQ) ||
        foldForSearch(rawKeywords()).contains(foldedQ)
}

fun filterAppLanguages(query: String): List<AppLanguage> {
    if (query.isBlank()) return AppLanguage.entries
    return AppLanguage.entries.filter { it.matchesSearchQuery(query) }
}
