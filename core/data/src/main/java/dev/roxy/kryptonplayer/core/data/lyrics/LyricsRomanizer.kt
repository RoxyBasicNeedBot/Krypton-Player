// Pure-Kotlin transliteration tables ported & adapted from Mochy Music's LyricsUtils.kt:
// https://github.com/realidkroo/Mochy-Music
// 100% API 24 safe (does NOT use android.icu.text.Transliterator or heavy dictionary JARs).
package dev.roxy.kryptonplayer.core.data.lyrics

object LyricsRomanizer {

    enum class Script {
        LATIN,
        CYRILLIC,
        HANGUL,
        KANA,
        HAN,
        DEVANAGARI,
        GURMUKHI,
        GREEK,
        ARABIC,
        UNKNOWN,
    }

    fun hasHanCharacters(text: String): Boolean =
        text.any { it in '\u4E00'..'\u9FFF' || it in '\u3400'..'\u4DBF' }

    fun hasNonLatinScript(text: String): Boolean =
        text.any { ch ->
            ch in '\u0400'..'\u04FF' || // Cyrillic
                ch in '\uAC00'..'\uD7A3' || // Hangul
                ch in '\u3040'..'\u30FF' || // Hiragana & Katakana
                ch in '\u4E00'..'\u9FFF' || // CJK Unified
                ch in '\u0900'..'\u097F' || // Devanagari
                ch in '\u0A00'..'\u0A7F' || // Gurmukhi
                ch in '\u0370'..'\u03FF' || // Greek
                ch in '\u0600'..'\u06FF' // Arabic / Persian
        }

    /**
     * Offline phonetic romanization for Cyrillic (Russian/Ukrainian/Serbian/Bulgarian/Belarusian),
     * Korean Hangul (with consonant liaison), Japanese Kana, Hindi Devanagari, Punjabi Gurmukhi,
     * Greek, and Arabic/Persian. Returns null when text is already Latin or unchanged.
     */
    fun romanizeOffline(text: String): String? {
        if (text.isBlank() || !hasNonLatinScript(text)) return null
        // Pure/mixed Han characters require dictionary lookup (handled via keyless dt=rm in LyricsTranslator)
        if (hasHanCharacters(text)) return null

        var out = text
        if (out.any { it in '\u0400'..'\u04FF' }) out = romanizeCyrillic(out)
        if (out.any { it in '\uAC00'..'\uD7A3' }) out = romanizeKorean(out)
        if (out.any { it in '\u3040'..'\u30FF' }) out = romanizeKana(out)
        if (out.any { it in '\u0900'..'\u097F' }) out = romanizeDevanagari(out)
        if (out.any { it in '\u0A00'..'\u0A7F' }) out = romanizeGurmukhi(out)
        if (out.any { it in '\u0370'..'\u03FF' }) out = romanizeGreek(out)
        if (out.any { it in '\u0600'..'\u06FF' }) out = romanizeArabic(out)

        val cleaned = out.replace(Regex(" {2,}"), " ").trim()
        return cleaned.takeIf { it.isNotBlank() && !it.equals(text.trim(), ignoreCase = true) }
    }

    /**
     * Best-effort offline Kana-only fallback used when Google `dt=rm` fails on Japanese lines.
     */
    fun romanizeKanaFallback(text: String): String? {
        if (text.none { it in '\u3040'..'\u30FF' }) return null
        return romanizeKana(text).replace(Regex(" {2,}"), " ").trim()
            .takeIf { it.isNotBlank() && !it.equals(text.trim(), ignoreCase = true) }
    }

    // ---- Cyrillic (Mochi Music exact rules: "Ему улыбаются" -> "Yemu ulybayutsya") ----

    private val CYRILLIC_BASE: Map<Char, String> = mapOf(
        'А' to "A", 'Б' to "B", 'В' to "V", 'Г' to "G", 'Ґ' to "G", 'Д' to "D",
        'Ѓ' to "Gj", 'Ђ' to "Dj", 'Е' to "E", 'Ё' to "Yo", 'Є' to "Ye", 'Ж' to "Zh",
        'З' to "Z", 'Ѕ' to "Dz", 'И' to "I", 'І' to "I", 'Ї' to "Yi", 'Й' to "Y",
        'Ј' to "Y", 'К' to "K", 'Л' to "L", 'Љ' to "Ly", 'М' to "M", 'Н' to "N",
        'Њ' to "Ny", 'О' to "O", 'П' to "P", 'Р' to "R", 'С' to "S", 'Т' to "T",
        'Ћ' to "C", 'У' to "U", 'Ў' to "W", 'Ф' to "F", 'Х' to "Kh", 'Ц' to "Ts",
        'Ч' to "Ch", 'Џ' to "Dz", 'Ш' to "Sh", 'Щ' to "Shch", 'Ъ' to "", 'Ы' to "Y",
        'Ь' to "", 'Э' to "E", 'Ю' to "Yu", 'Я' to "Ya", 'Ќ' to "Kj",
        'а' to "a", 'б' to "b", 'в' to "v", 'г' to "g", 'ґ' to "g", 'д' to "d",
        'ѓ' to "gj", 'ђ' to "dj", 'е' to "e", 'ё' to "yo", 'є' to "ye", 'ж' to "zh",
        'з' to "z", 'ѕ' to "dz", 'и' to "i", 'і' to "i", 'ї' to "yi", 'й' to "y",
        'ј' to "y", 'к' to "k", 'л' to "l", 'љ' to "ly", 'м' to "m", 'н' to "n",
        'њ' to "ny", 'о' to "o", 'п' to "p", 'р' to "r", 'с' to "s", 'т' to "t",
        'ћ' to "c", 'у' to "u", 'ў' to "w", 'ф' to "f", 'х' to "kh", 'ц' to "ts",
        'ч' to "ch", 'џ' to "dz", 'ш' to "sh", 'щ' to "shch", 'ъ' to "", 'ы' to "y",
        'ь' to "", 'э' to "e", 'ю' to "yu", 'я' to "ya", 'ќ' to "kj",
    )

    private val UKRAINIAN_SPECIFIC = setOf('Ґ', 'ґ', 'Є', 'є', 'І', 'і', 'Ї', 'ї')
    private val BELARUSIAN_SPECIFIC = setOf('Ў', 'ў')
    private val SERBIAN_SPECIFIC = setOf('Ђ', 'ђ', 'Ј', 'ј', 'Љ', 'љ', 'Њ', 'њ', 'Ћ', 'ћ', 'Џ', 'џ')

    private fun romanizeCyrillic(text: String): String {
        val isUkrainian = text.any { it in UKRAINIAN_SPECIFIC }
        val isBelarusian = !isUkrainian && text.any { it in BELARUSIAN_SPECIFIC }
        val isSerbian = !isUkrainian && !isBelarusian && text.any { it in SERBIAN_SPECIFIC }
        val isRussian = !isUkrainian && !isBelarusian && !isSerbian

        val sb = StringBuilder(text.length * 2)
        var i = 0
        while (i < text.length) {
            val ch = text[i]
            val atWordStart = i == 0 || !text[i - 1].isLetter()
            if (isRussian && i + 2 < text.length && (i + 3 == text.length || !text[i + 3].isLetter())) {
                val tri = text.substring(i, i + 3)
                val genitive = when (tri) {
                    "ого" -> "ovo"
                    "Ого" -> "Ovo"
                    "его" -> "evo"
                    "Его" -> "Evo"
                    else -> null
                }
                if (genitive != null) {
                    sb.append(genitive)
                    i += 3
                    continue
                }
            }
            if (isRussian && atWordStart && (ch == 'е' || ch == 'Е')) {
                sb.append(if (ch == 'е') "ye" else "Ye")
                i++
                continue
            }
            val override = when {
                isUkrainian && ch == 'Г' -> "H"
                isUkrainian && ch == 'г' -> "h"
                isUkrainian && ch == 'И' -> "Y"
                isUkrainian && ch == 'и' -> "y"
                isBelarusian && ch == 'Г' -> "H"
                isBelarusian && ch == 'г' -> "h"
                isSerbian && ch == 'Ж' -> "Ž"
                isSerbian && ch == 'ж' -> "ž"
                isSerbian && ch == 'Ч' -> "Č"
                isSerbian && ch == 'ч' -> "č"
                isSerbian && ch == 'Ш' -> "Š"
                isSerbian && ch == 'ш' -> "š"
                isSerbian && ch == 'Ц' -> "C"
                isSerbian && ch == 'ц' -> "c"
                isSerbian && ch == 'Х' -> "H"
                isSerbian && ch == 'х' -> "h"
                else -> null
            }
            sb.append(override ?: CYRILLIC_BASE[ch] ?: ch)
            i++
        }
        return sb.toString()
    }

    // ---- Korean Hangul (syllable decomposition + consonant liaison) ----

    private val HANGUL_CHO = arrayOf(
        "g", "kk", "n", "d", "tt", "r", "m", "b", "pp", "s", "ss", "", "j", "jj", "ch", "k", "t", "p", "h",
    )
    private val HANGUL_JUNG = arrayOf(
        "a", "ae", "ya", "yae", "eo", "e", "yeo", "ye", "o", "wa", "wae", "oe", "yo", "u", "wo", "we", "wi", "yu", "eu", "ui", "i",
    )
    private val HANGUL_JONG = arrayOf(
        "", "k", "kk", "k", "n", "n", "n", "t", "l", "k", "m", "p", "t", "t", "p", "l", "m", "p", "p", "t", "t", "ng", "t", "t", "k", "t", "p", "t",
    )

    private val HANGUL_LIAISON: Map<Pair<Int, Int>, String> = mapOf(
        (1 to 11) to "g", (1 to 2) to "ngn", (1 to 5) to "ngn", (1 to 6) to "ngm", (1 to 18) to "kh",
        (4 to 5) to "ll", (4 to 11) to "n",
        (7 to 11) to "d", (7 to 2) to "nn", (7 to 5) to "nn", (7 to 6) to "nm", (7 to 18) to "th",
        (8 to 11) to "r", (8 to 2) to "ll", (8 to 5) to "ll",
        (16 to 5) to "mn",
        (17 to 11) to "b", (17 to 2) to "mn", (17 to 5) to "mn", (17 to 6) to "mm", (17 to 18) to "ph",
        (19 to 11) to "s", (19 to 2) to "nn", (19 to 6) to "nm", (19 to 18) to "sh",
        (20 to 11) to "ss", (20 to 18) to "th",
        (22 to 11) to "j", (23 to 11) to "ch", (24 to 11) to "k", (25 to 11) to "t", (26 to 11) to "p",
        (27 to 11) to "h", (27 to 0) to "k",
    )

    private fun romanizeKorean(text: String): String {
        val sb = StringBuilder(text.length * 2)
        var prevJong = 0
        for (ch in text) {
            if (ch in '\uAC00'..'\uD7A3') {
                val idx = ch.code - 0xAC00
                val cho = idx / (21 * 28)
                val jung = (idx % (21 * 28)) / 28
                val jong = idx % 28
                if (prevJong != 0) {
                    sb.append(HANGUL_LIAISON[prevJong to cho] ?: HANGUL_JONG[prevJong])
                }
                sb.append(HANGUL_CHO[cho]).append(HANGUL_JUNG[jung])
                prevJong = jong
            } else {
                if (prevJong != 0) {
                    sb.append(HANGUL_JONG[prevJong])
                    prevJong = 0
                }
                sb.append(ch)
            }
        }
        if (prevJong != 0) sb.append(HANGUL_JONG[prevJong])
        return sb.toString()
    }

    // ---- Japanese Kana (Hiragana & Katakana -> Hepburn Romaji) ----

    private val KANA_MAP: Map<String, String> = mapOf(
        "キャ" to "kya", "キュ" to "kyu", "キョ" to "kyo",
        "シャ" to "sha", "シュ" to "shu", "ショ" to "sho",
        "チャ" to "cha", "チュ" to "chu", "チョ" to "cho",
        "ニャ" to "nya", "ニュ" to "nyu", "ニョ" to "nyo",
        "ヒャ" to "hya", "ヒュ" to "hyu", "ヒョ" to "hyo",
        "ミャ" to "mya", "ミュ" to "myu", "ミョ" to "myo",
        "リャ" to "rya", "リュ" to "ryu", "リョ" to "ryo",
        "ギャ" to "gya", "ギュ" to "gyu", "ギョ" to "gyo",
        "ジャ" to "ja", "ジュ" to "ju", "ジョ" to "jo",
        "ヂャ" to "ja", "ヂュ" to "ju", "ヂョ" to "jo",
        "ビャ" to "bya", "ビュ" to "byu", "ビョ" to "byo",
        "ピャ" to "pya", "ピュ" to "pyu", "ピョ" to "pyo",
        "ティ" to "ti", "ディ" to "di", "トゥ" to "tu", "ドゥ" to "du", "テュ" to "tyu", "デュ" to "dyu",
        "ファ" to "fa", "フィ" to "fi", "フェ" to "fe", "フォ" to "fo", "フュ" to "fyu",
        "ウィ" to "wi", "ウェ" to "we", "ウォ" to "wo", "イェ" to "ye",
        "ヴァ" to "va", "ヴィ" to "vi", "ヴェ" to "ve", "ヴォ" to "vo", "ヴュ" to "vyu",
        "シェ" to "she", "ジェ" to "je", "チェ" to "che",
        "ア" to "a", "イ" to "i", "ウ" to "u", "エ" to "e", "オ" to "o",
        "カ" to "ka", "キ" to "ki", "ク" to "ku", "ケ" to "ke", "コ" to "ko",
        "サ" to "sa", "シ" to "shi", "ス" to "su", "セ" to "se", "ソ" to "so",
        "タ" to "ta", "チ" to "chi", "ツ" to "tsu", "テ" to "te", "ト" to "to",
        "ナ" to "na", "ニ" to "ni", "ヌ" to "nu", "ネ" to "ne", "ノ" to "no",
        "ハ" to "ha", "ヒ" to "hi", "フ" to "fu", "ヘ" to "he", "ホ" to "ho",
        "マ" to "ma", "ミ" to "mi", "ム" to "mu", "メ" to "me", "モ" to "mo",
        "ヤ" to "ya", "ユ" to "yu", "ヨ" to "yo",
        "ラ" to "ra", "リ" to "ri", "ル" to "ru", "レ" to "re", "ロ" to "ro",
        "ワ" to "wa", "ヲ" to "o", "ン" to "n",
        "ガ" to "ga", "ギ" to "gi", "グ" to "gu", "ゲ" to "ge", "ゴ" to "go",
        "ザ" to "za", "ジ" to "ji", "ズ" to "zu", "ゼ" to "ze", "ゾ" to "zo",
        "ダ" to "da", "ヂ" to "ji", "ヅ" to "zu", "デ" to "de", "ド" to "do",
        "バ" to "ba", "ビ" to "bi", "ブ" to "bu", "ベ" to "be", "ボ" to "bo",
        "パ" to "pa", "ピ" to "pi", "プ" to "pu", "ペ" to "pe", "ポ" to "po",
        "ヴ" to "vu",
        "ァ" to "a", "ィ" to "i", "ゥ" to "u", "ェ" to "e", "ォ" to "o",
        "ャ" to "ya", "ュ" to "yu", "ョ" to "yo", "ヮ" to "wa",
    )

    private fun romanizeKana(text: String): String {
        val katakana = buildString(text.length) {
            for (ch in text) append(if (ch in '\u3041'..'\u3096') (ch + 0x60) else ch)
        }
        val sb = StringBuilder(katakana.length * 2)
        var i = 0
        while (i < katakana.length) {
            val ch = katakana[i]
            when (ch) {
                'ッ' -> {
                    val next = if (i + 1 < katakana.length) {
                        (if (i + 3 <= katakana.length) KANA_MAP[katakana.substring(i + 1, i + 3)] else null)
                            ?: KANA_MAP[katakana.substring(i + 1, i + 2)]
                    } else null
                    if (!next.isNullOrEmpty()) {
                        val c = if (next.startsWith("ch")) 't' else next.first()
                        if (c !in "aiueon") sb.append(c)
                    }
                    i++
                }
                'ー' -> {
                    sb.lastOrNull()?.takeIf { it in "aiueo" }?.let { sb.append(it) }
                    i++
                }
                else -> {
                    val pair = if (i + 1 < katakana.length) KANA_MAP[katakana.substring(i, i + 2)] else null
                    if (pair != null) {
                        sb.append(pair)
                        i += 2
                    } else {
                        sb.append(KANA_MAP[ch.toString()] ?: ch)
                        i++
                    }
                }
            }
        }
        return sb.toString()
    }

    // ---- Hindi / Devanagari ----

    private val DEVANAGARI_VOWELS: Map<Char, String> = mapOf(
        'अ' to "a", 'आ' to "aa", 'इ' to "i", 'ई' to "ee", 'उ' to "u", 'ऊ' to "oo",
        'ऋ' to "ri", 'ए' to "e", 'ऐ' to "ai", 'ओ' to "o", 'औ' to "au",
    )
    private val DEVANAGARI_CONSONANTS: Map<Char, String> = mapOf(
        'क' to "k", 'ख' to "kh", 'ग' to "g", 'घ' to "gh", 'ङ' to "ng",
        'च' to "ch", 'छ' to "chh", 'ज' to "j", 'झ' to "jh", 'ञ' to "ny",
        'ट' to "t", 'ठ' to "th", 'ड' to "d", 'ढ' to "dh", 'ण' to "n",
        'त' to "t", 'थ' to "th", 'द' to "d", 'ध' to "dh", 'न' to "n",
        'प' to "p", 'फ' to "ph", 'ब' to "b", 'भ' to "bh", 'म' to "m",
        'य' to "y", 'र' to "r", 'ल' to "l", 'व' to "v",
        'श' to "sh", 'ष' to "sh", 'स' to "s", 'ह' to "h",
        'क़' to "q", 'ख़' to "kh", 'ग़' to "g", 'ज़' to "z", 'ड़' to "r", 'ढ़' to "rh", 'फ़' to "f", 'य़' to "y",
    )
    private val DEVANAGARI_MATRAS: Map<Char, String> = mapOf(
        'ा' to "aa", 'ि' to "i", 'ी' to "ee", 'ु' to "u", 'ू' to "oo",
        'ृ' to "ri", 'े' to "e", 'ै' to "ai", 'ो' to "o", 'ौ' to "au",
    )

    private fun romanizeDevanagari(text: String): String {
        val sb = StringBuilder(text.length * 2)
        var i = 0
        while (i < text.length) {
            // 3-char conjuncts: क्ष, त्र, ज्ञ, श्र
            if (i + 2 < text.length) {
                val conj = when (text.substring(i, i + 3)) {
                    "क्ष" -> "ksh"
                    "त्र" -> "tr"
                    "ज्ञ" -> "gy"
                    "श्र" -> "shr"
                    else -> null
                }
                if (conj != null) {
                    sb.append(conj)
                    val after = text.getOrNull(i + 3)
                    if (after != null && after != '्' && after !in DEVANAGARI_MATRAS && after !in " \t.,!?;:") {
                        sb.append('a')
                    }
                    i += 3
                    continue
                }
            }
            val ch = text[i]
            val cons = DEVANAGARI_CONSONANTS[ch]
            if (cons != null) {
                // Handle nukta modifier
                val hasNukta = text.getOrNull(i + 1) == '़'
                val base = if (hasNukta) {
                    when (ch) {
                        'क' -> "q"
                        'ख' -> "kh"
                        'ग' -> "g"
                        'ज' -> "z"
                        'ड' -> "r"
                        'ढ' -> "rh"
                        'फ' -> "f"
                        'य' -> "y"
                        else -> cons
                    }
                } else cons
                sb.append(base)
                val nextIdx = if (hasNukta) i + 2 else i + 1
                val nextCh = text.getOrNull(nextIdx)
                when {
                    nextCh == '्' -> i = nextIdx + 1
                    nextCh != null && nextCh in DEVANAGARI_MATRAS -> {
                        sb.append(DEVANAGARI_MATRAS[nextCh])
                        i = nextIdx + 1
                    }
                    nextCh == null || nextCh.isWhitespace() || nextCh in ".,!?;:()[]-" -> {
                        // Schwa deletion at word end
                        i = nextIdx
                    }
                    else -> {
                        sb.append('a')
                        i = nextIdx
                    }
                }
                continue
            }
            when (ch) {
                'ं', 'ँ' -> sb.append('n')
                'ः' -> sb.append('h')
                '्', '़', 'ऽ' -> Unit
                else -> sb.append(DEVANAGARI_VOWELS[ch] ?: ch)
            }
            i++
        }
        return sb.toString()
    }

    // ---- Punjabi / Gurmukhi ----

    private val GURMUKHI_MAP: Map<Char, String> = mapOf(
        'ੳ' to "o", 'ਅ' to "a", 'ੲ' to "e", 'ਸ' to "s", 'ਹ' to "h",
        'ਕ' to "k", 'ਖ' to "kh", 'ਗ' to "g", 'ਘ' to "gh", 'ਙ' to "ng",
        'ਚ' to "ch", 'ਛ' to "chh", 'ਜ' to "j", 'ਝ' to "jh", 'ਞ' to "ny",
        'ਟ' to "t", 'ਠ' to "th", 'ਡ' to "d", 'ਢ' to "dh", 'ਣ' to "n",
        'ਤ' to "t", 'ਥ' to "th", 'ਦ' to "d", 'ਧ' to "dh", 'ਨ' to "n",
        'ਪ' to "p", 'ਫ' to "ph", 'ਬ' to "b", 'ਭ' to "bh", 'ਮ' to "m",
        'ਯ' to "y", 'ਰ' to "r", 'ਲ' to "l", 'ਵ' to "v", 'ੜ' to "r",
        'ਸ਼' to "sh", 'ਖ਼' to "kh", 'ਗ਼' to "g", 'ਜ਼' to "z", 'ਫ਼' to "f", 'ਲ਼' to "l",
        'ਾ' to "aa", 'ਿ' to "i", 'ੀ' to "ee", 'ੁ' to "u", 'ੂ' to "oo",
        'ੇ' to "e", 'ੈ' to "ai", 'ੋ' to "o", 'ੌ' to "au",
        'ੰ' to "n", 'ਂ' to "n", 'ੱ' to "", '੍' to "", '਼' to "",
    )

    private fun romanizeGurmukhi(text: String): String {
        val sb = StringBuilder(text.length * 2)
        var doubleNext = false
        for (ch in text) {
            if (ch == 'ੱ') {
                doubleNext = true
                continue
            }
            val mapped = GURMUKHI_MAP[ch]
            if (mapped != null) {
                if (doubleNext && mapped.isNotEmpty() && mapped.first() !in "aeiou") {
                    sb.append(mapped.first())
                }
                doubleNext = false
                sb.append(mapped)
            } else {
                doubleNext = false
                sb.append(ch)
            }
        }
        return sb.toString()
    }

    // ---- Greek ----

    private val GREEK_MAP: Map<Char, String> = mapOf(
        'Α' to "A", 'Ά' to "A", 'Β' to "V", 'Γ' to "G", 'Δ' to "D", 'Ε' to "E", 'Έ' to "E",
        'Ζ' to "Z", 'Η' to "I", 'Ή' to "I", 'Θ' to "Th", 'Ι' to "I", 'Ί' to "I", 'Κ' to "K",
        'Λ' to "L", 'Μ' to "M", 'Ν' to "N", 'Ξ' to "X", 'Ο' to "O", 'Ό' to "O", 'Π' to "P",
        'Ρ' to "R", 'Σ' to "S", 'Τ' to "T", 'Υ' to "Y", 'Ύ' to "Y", 'Φ' to "F", 'Χ' to "Ch",
        'Ψ' to "Ps", 'Ω' to "O", 'Ώ' to "O",
        'α' to "a", 'ά' to "a", 'β' to "v", 'γ' to "g", 'δ' to "d", 'ε' to "e", 'έ' to "e",
        'ζ' to "z", 'η' to "i", 'ή' to "i", 'θ' to "th", 'ι' to "i", 'ί' to "i", 'κ' to "k",
        'λ' to "l", 'μ' to "m", 'ν' to "n", 'ξ' to "x", 'ο' to "o", 'ό' to "o", 'π' to "p",
        'ρ' to "r", 'σ' to "s", 'ς' to "s", 'τ' to "t", 'υ' to "y", 'ύ' to "y", 'φ' to "f",
        'χ' to "ch", 'ψ' to "ps", 'ω' to "o", 'ώ' to "o",
    )

    private fun romanizeGreek(text: String): String = buildString(text.length * 2) {
        for (ch in text) append(GREEK_MAP[ch] ?: ch)
    }

    // ---- Arabic / Persian ----

    private val ARABIC_MAP: Map<Char, String> = mapOf(
        'ا' to "a", 'أ' to "a", 'إ' to "i", 'آ' to "aa", 'ب' to "b", 'پ' to "p",
        'ت' to "t", 'ث' to "th", 'ج' to "j", 'چ' to "ch", 'ح' to "h", 'خ' to "kh",
        'د' to "d", 'ذ' to "dh", 'ر' to "r", 'ز' to "z", 'ژ' to "zh", 'س' to "s",
        'ش' to "sh", 'ص' to "s", 'ض' to "d", 'ط' to "t", 'ظ' to "z", 'ع' to "'",
        'غ' to "gh", 'ف' to "f", 'ق' to "q", 'ک' to "k", 'ك' to "k", 'گ' to "g",
        'ل' to "l", 'م' to "m", 'ن' to "n", 'و' to "w", 'ه' to "h", 'ة' to "a",
        'ی' to "y", 'ي' to "y", 'ى' to "a", 'ئ' to "y", 'ؤ' to "w", 'ء' to "'",
        'َ' to "a", 'ِ' to "i", 'ُ' to "u", 'ْ' to "", 'ّ' to "", 'ً' to "an", 'ٍ' to "in", 'ٌ' to "un",
    )

    private fun romanizeArabic(text: String): String = buildString(text.length * 2) {
        for (ch in text) append(ARABIC_MAP[ch] ?: ch)
    }
}
