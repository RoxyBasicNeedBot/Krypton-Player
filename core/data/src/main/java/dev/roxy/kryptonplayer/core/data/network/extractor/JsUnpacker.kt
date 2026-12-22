package dev.roxy.kryptonplayer.core.data.network.extractor

/**
 * Pure-Kotlin utilities for deobfuscating common streaming-hoster JavaScript:
 * - Dean Edwards `eval(function(p,a,c,k,e,d){...}(...))` packer (radices 2..62)
 * - Streamtape `robotlink` / `norobotlink` / `ideoolink` string concatenation & `.substring` chains
 * - HTML title / poster metadata extraction & URL cleanup
 */
object JsUnpacker {

    private const val BASE62_ALPHABET = "0123456789abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ"
    private val PACKED_START_REGEX = Regex("""eval\(\s*function\s*\(\s*p\s*,\s*a\s*,\s*c\s*,\s*k\s*,\s*e\s*,\s*[dr]\s*\)""")
    private val PACKED_RETURN_REGEX = Regex("""return\s+p\s*;?\s*\}""")
    private val TITLE_META_REGEX = Regex("""<meta[^>]+property=["']og:title["'][^>]+content=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
    private val TITLE_TAG_REGEX = Regex("""<title[^>]*>([^<]+)</title>""", RegexOption.IGNORE_CASE)
    private val POSTER_META_REGEX = Regex("""<meta[^>]+property=["']og:image["'][^>]+content=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
    private val JW_IMAGE_REGEX = Regex("""["']?image["']?\s*:\s*["'](https?://[^"']+)["']""", RegexOption.IGNORE_CASE)
    private val STREAMTAPE_LINK_VAR_REGEX = Regex(
        """(?:document\.)?getElementById\(\s*['"][^'"]+['"]\s*\)\s*\.innerHTML\s*=\s*([^;\n<]+)""",
        RegexOption.IGNORE_CASE,
    )
    private val STREAMTAPE_DIV_TOKEN_BASE_REGEX = Regex(
        """id=["'](?:no)?robotlink["'][^>]*>([^<]*get_video\?[^<]*token=)[^&<]*""",
        RegexOption.IGNORE_CASE,
    )
    private val STREAMTAPE_INNER_TOKEN_REGEX = Regex(
        """getElementById\(\s*['"](?:no)?robotlink['"]\s*\)\s*\.innerHTML\s*=.*?token=([\w-]+)""",
        RegexOption.IGNORE_CASE,
    )

    /**
     * Finds and unpacks all Dean Edwards packed blocks in [sourceHtml].
     */
    fun unpackAll(sourceHtml: String): List<String> {
        if (!sourceHtml.contains("eval(") || !sourceHtml.contains(".split(")) return emptyList()
        val unpacked = mutableListOf<String>()
        var searchIndex = 0
        while (searchIndex < sourceHtml.length) {
            val startMatch = PACKED_START_REGEX.find(sourceHtml, searchIndex) ?: break
            val returnMatch = PACKED_RETURN_REGEX.find(sourceHtml, startMatch.range.last) ?: break
            val callOpenIdx = sourceHtml.indexOf('(', returnMatch.range.last)
            if (callOpenIdx < 0) break

            val parsed = parsePackerArguments(sourceHtml, callOpenIdx + 1)
            if (parsed != null) {
                decodePackerTuple(parsed.payload, parsed.radix, parsed.count, parsed.symtab)?.let {
                    unpacked.add(it)
                }
                searchIndex = parsed.nextIndex.coerceAtLeast(callOpenIdx + 1)
            } else {
                searchIndex = callOpenIdx + 1
            }
        }
        return unpacked
    }

    fun unpackFirst(sourceHtml: String): String? = unpackAll(sourceHtml).firstOrNull()

    private data class PackerArgs(
        val payload: String,
        val radix: Int,
        val count: Int,
        val symtab: List<String>,
        val nextIndex: Int,
    )

    private fun parsePackerArguments(src: String, startOffset: Int): PackerArgs? {
        var idx = skipWhitespace(src, startOffset)
        val (payload, afterPayload) = readQuotedString(src, idx) ?: return null
        idx = skipWhitespace(src, afterPayload)
        if (idx >= src.length || src[idx] != ',') return null
        idx = skipWhitespace(src, idx + 1)

        val (radix, afterRadix) = readIntToken(src, idx) ?: return null
        idx = skipWhitespace(src, afterRadix)
        if (idx >= src.length || src[idx] != ',') return null
        idx = skipWhitespace(src, idx + 1)

        val (count, afterCount) = readIntToken(src, idx) ?: return null
        idx = skipWhitespace(src, afterCount)
        if (idx >= src.length || src[idx] != ',') return null
        idx = skipWhitespace(src, idx + 1)

        val (symRaw, afterSym) = readQuotedString(src, idx) ?: return null
        val splitIdx = src.indexOf(".split(", afterSym)
        val closeQuoteIdx = if (splitIdx in afterSym..(afterSym + 20)) {
            src.indexOf(')', splitIdx)
        } else {
            afterSym
        }
        val sepMatch = if (splitIdx in afterSym..(afterSym + 20)) {
            val sepQ = readQuotedString(src, skipWhitespace(src, splitIdx + 7))?.first
            sepQ ?: "|"
        } else {
            "|"
        }
        val symtab = symRaw.split(sepMatch)
        return PackerArgs(
            payload = payload,
            radix = radix,
            count = count,
            symtab = symtab,
            nextIndex = if (closeQuoteIdx > afterSym) closeQuoteIdx + 1 else afterSym,
        )
    }

    private fun decodePackerTuple(payload: String, radix: Int, count: Int, symtab: List<String>): String? {
        if (radix < 2 || radix > BASE62_ALPHABET.length || symtab.isEmpty()) return null
        val wordRegex = Regex("""\b[0-9A-Za-z]+\b""")
        return wordRegex.replace(payload) { match ->
            val token = match.value
            val index = parseBase(token, radix)
            if (index != null && index in 0 until count && index < symtab.size && symtab[index].isNotEmpty()) {
                symtab[index]
            } else {
                token
            }
        }
    }

    private fun parseBase(token: String, radix: Int): Int? {
        if (token.isEmpty()) return null
        var acc = 0L
        for (ch in token) {
            val digit = BASE62_ALPHABET.indexOf(ch)
            if (digit < 0 || digit >= radix) return null
            acc = acc * radix + digit
            if (acc > Int.MAX_VALUE) return null
        }
        return acc.toInt()
    }

    /**
     * Evaluates Streamtape's obfuscated JS string expression, e.g.:
     * `document.getElementById('robotlink').innerHTML = '//streamtape.com/get_video?id=' + ('xyzabc').substring(3)`
     * Matches any element ID (following ResolveURL `streamtape.py`) and scans from the last assignment
     * backward so real scripts beat earlier decoy assignments.
     */
    fun extractStreamtapeUrl(html: String, pageOrigin: String = "https://streamtape.com"): String? {
        val evaluatedCandidates = STREAMTAPE_LINK_VAR_REGEX.findAll(html)
            .toList()
            .asReversed()
            .mapNotNull { match ->
                val expr = match.groupValues[1].trim()
                evaluateJsStringExpr(expr)?.takeIf { it.isNotBlank() }
            }
        val preferred = evaluatedCandidates.firstOrNull { "get_video" in it || "token=" in it }
            ?: evaluatedCandidates.firstOrNull { "streamtape" in it || "//" in it }
            ?: extractStreamtapeDivTokenFallback(html)
            ?: return null
        val origin = pageOrigin.trimEnd('/').ifBlank { "https://streamtape.com" }
        val normalized = when {
            preferred.startsWith("//") -> "https:$preferred"
            preferred.startsWith("http://") || preferred.startsWith("https://") -> preferred
            preferred.startsWith("/") -> "$origin$preferred"
            else -> "https://$preferred"
        }
        return if ("&stream=1" in normalized || "?stream=1" in normalized) {
            normalized
        } else if ("?" in normalized) {
            "$normalized&stream=1"
        } else {
            normalized
        }
    }

    private fun extractStreamtapeDivTokenFallback(html: String): String? {
        val base = STREAMTAPE_DIV_TOKEN_BASE_REGEX.findAll(html).lastOrNull()?.groupValues?.getOrNull(1)?.trim()
            ?: return null
        val token = STREAMTAPE_INNER_TOKEN_REGEX.findAll(html).lastOrNull()?.groupValues?.getOrNull(1)?.trim()
            ?: return null
        return "$base$token"
    }

    /**
     * Safe deterministic evaluator for JS string concatenation (`+`), parenthesized expressions,
     * and chained `.substring(a[, b])` / `.slice(a[, b])` calls.
     */
    internal fun evaluateJsStringExpr(rawExpr: String): String? {
        val tokens = splitTopLevelPlus(rawExpr.trim())
        if (tokens.isEmpty()) return null
        val sb = StringBuilder()
        for (term in tokens) {
            val value = evaluateSingleTerm(term.trim()) ?: return null
            sb.append(value)
        }
        return sb.toString()
    }

    private fun evaluateSingleTerm(term: String): String? {
        if (term.isEmpty()) return null
        var work = term.trim()

        // Find base expression (either quoted literal or parenthesized sub-expression) + trailing method chains
        val baseValue: String
        var remainder: String

        if (work.startsWith('(')) {
            val closeIdx = findMatchingParen(work, 0)
            if (closeIdx < 0) return null
            val inner = work.substring(1, closeIdx)
            baseValue = evaluateJsStringExpr(inner) ?: return null
            remainder = work.substring(closeIdx + 1).trim()
        } else if (work.startsWith('\'') || work.startsWith('"')) {
            val (literal, endIdx) = readQuotedString(work, 0) ?: return null
            baseValue = literal
            remainder = work.substring(endIdx).trim()
        } else {
            return null
        }

        var current = baseValue
        while (remainder.isNotEmpty()) {
            if (!remainder.startsWith(".")) return null
            val methodMatch = Regex("""^\.(substring|slice|substr)\(\s*(-?\d+)(?:\s*,\s*(-?\d+))?\s*\)""").find(remainder)
                ?: return null
            val method = methodMatch.groupValues[1]
            val arg1 = methodMatch.groupValues[2].toIntOrNull() ?: return null
            val arg2 = methodMatch.groupValues.getOrNull(3)?.takeIf { it.isNotEmpty() }?.toIntOrNull()

            current = applyJsSliceOrSubstring(current, method, arg1, arg2)
            remainder = remainder.substring(methodMatch.range.last + 1).trim()
        }
        return current
    }

    private fun applyJsSliceOrSubstring(value: String, method: String, startRaw: Int, endRaw: Int?): String {
        val len = value.length
        return when (method) {
            "slice" -> {
                val start = (if (startRaw < 0) len + startRaw else startRaw).coerceIn(0, len)
                val end = if (endRaw == null) len else (if (endRaw < 0) len + endRaw else endRaw).coerceIn(0, len)
                if (start >= end) "" else value.substring(start, end)
            }
            "substr" -> {
                val start = (if (startRaw < 0) len + startRaw else startRaw).coerceIn(0, len)
                val end = if (endRaw == null) len else (start + endRaw.coerceAtLeast(0)).coerceIn(0, len)
                if (start >= end) "" else value.substring(start, end)
            }
            else -> {
                var start = startRaw.coerceIn(0, len)
                var end = (endRaw ?: len).coerceIn(0, len)
                if (start > end) {
                    val tmp = start
                    start = end
                    end = tmp
                }
                value.substring(start, end)
            }
        }
    }

    private fun splitTopLevelPlus(expr: String): List<String> {
        val result = mutableListOf<String>()
        val current = StringBuilder()
        var parenDepth = 0
        var quote: Char? = null
        var i = 0
        while (i < expr.length) {
            val ch = expr[i]
            if (quote != null) {
                current.append(ch)
                if (ch == '\\' && i + 1 < expr.length) {
                    current.append(expr[++i])
                } else if (ch == quote) {
                    quote = null
                }
            } else {
                when (ch) {
                    '\'', '"' -> {
                        quote = ch
                        current.append(ch)
                    }
                    '(' -> {
                        parenDepth++
                        current.append(ch)
                    }
                    ')' -> {
                        parenDepth = (parenDepth - 1).coerceAtLeast(0)
                        current.append(ch)
                    }
                    '+' -> {
                        if (parenDepth == 0) {
                            result.add(current.toString())
                            current.clear()
                        } else {
                            current.append(ch)
                        }
                    }
                    else -> current.append(ch)
                }
            }
            i++
        }
        if (current.isNotEmpty()) result.add(current.toString())
        return result
    }

    private fun findMatchingParen(src: String, openIdx: Int): Int {
        var depth = 0
        var quote: Char? = null
        var i = openIdx
        while (i < src.length) {
            val ch = src[i]
            if (quote != null) {
                if (ch == '\\') {
                    i += 2
                    continue
                }
                if (ch == quote) quote = null
            } else {
                when (ch) {
                    '\'', '"' -> quote = ch
                    '(' -> depth++
                    ')' -> {
                        depth--
                        if (depth == 0) return i
                    }
                }
            }
            i++
        }
        return -1
    }

    private fun skipWhitespace(src: String, start: Int): Int {
        var i = start
        while (i < src.length && src[i].isWhitespace()) i++
        return i
    }

    private fun readIntToken(src: String, start: Int): Pair<Int, Int>? {
        var i = start
        while (i < src.length && src[i].isDigit()) i++
        if (i == start) return null
        val number = src.substring(start, i).toIntOrNull() ?: return null
        return number to i
    }

    private fun readQuotedString(src: String, start: Int): Pair<String, Int>? {
        if (start >= src.length) return null
        val quote = src[start]
        if (quote != '\'' && quote != '"') return null
        val sb = StringBuilder()
        var i = start + 1
        while (i < src.length) {
            val ch = src[i]
            if (ch == '\\' && i + 1 < src.length) {
                val next = src[++i]
                when (next) {
                    'n' -> sb.append('\n')
                    'r' -> sb.append('\r')
                    't' -> sb.append('\t')
                    '\\' -> sb.append('\\')
                    '\'' -> sb.append('\'')
                    '"' -> sb.append('"')
                    '/' -> sb.append('/')
                    else -> {
                        sb.append('\\')
                        sb.append(next)
                    }
                }
            } else if (ch == quote) {
                return sb.toString() to (i + 1)
            } else {
                sb.append(ch)
            }
            i++
        }
        return null
    }

    fun cleanExtractedUrl(raw: String): String {
        return raw.trim()
            .replace("\\/", "/")
            .replace("\\u0026", "&")
            .replace("&amp;", "&")
            .let { if (it.startsWith("//")) "https:$it" else it }
    }

    fun extractHtmlTitle(html: String): String? {
        val raw = TITLE_META_REGEX.find(html)?.groupValues?.getOrNull(1)
            ?: TITLE_TAG_REGEX.find(html)?.groupValues?.getOrNull(1)
            ?: return null
        return raw
            .replace("&amp;", "&")
            .replace("&#039;", "'")
            .replace("&quot;", "\"")
            .replace(Regex("""^(Watch|Stream|Download)\s+""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""\s*[-|]\s*(LuluStream|Streamtape|DoodStream|StreamWish|VidHide|FileMoon|MixDrop|VOE|Vidoza).*$""", RegexOption.IGNORE_CASE), "")
            .trim()
            .takeIf { it.isNotBlank() }
    }

    fun extractHtmlPoster(html: String): String? {
        val raw = POSTER_META_REGEX.find(html)?.groupValues?.getOrNull(1)
            ?: JW_IMAGE_REGEX.find(html)?.groupValues?.getOrNull(1)
            ?: return null
        val cleaned = cleanExtractedUrl(raw)
        return cleaned.takeIf { it.startsWith("http") }
    }

    fun looksLikeCloudflareChallenge(statusCode: Int, html: String): Boolean {
        if (statusCode in listOf(403, 429, 503)) {
            if ("cf-browser-verification" in html ||
                "Just a moment..." in html ||
                "Checking your browser" in html ||
                "challenge-platform" in html ||
                "turnstile" in html
            ) {
                return true
            }
        }
        return "<title>Just a moment...</title>" in html || "cf_chl_opt" in html
    }
}
