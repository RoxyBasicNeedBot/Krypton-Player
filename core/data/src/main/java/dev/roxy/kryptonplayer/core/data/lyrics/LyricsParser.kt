package dev.roxy.kryptonplayer.core.data.lyrics

import kotlin.math.abs

data class ParsedLyrics(
    val lines: List<LyricsLine>,
    val hasWordTiming: Boolean,
    val hasNativeRomanized: Boolean,
    val hasNativeTranslated: Boolean,
    val plainText: String,
    val sourceCredit: String? = null,
)

object LyricsParser {
    private val TIME_TAG_REGEX = Regex("\\[(\\d{1,3}):(\\d{2})(?:[.:](\\d{1,3}))?\\]")
    private val INLINE_WORD_TAG_REGEX = Regex("<(\\d{1,3}):(\\d{2})(?:[.:](\\d{1,3}))?>")
    private val TTML_P_REGEX = Regex("<p\\b([^>]*)>(.*?)</p>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val TTML_BEGIN_ATTR_REGEX = Regex("begin=[\"']([^\"']+)[\"']", RegexOption.IGNORE_CASE)
    private val TTML_SPAN_REGEX = Regex("<span\\b([^>]*)>(.*?)</span>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val TTML_ROLE_ATTR_REGEX = Regex("role=[\"']([^\"']+)[\"']", RegexOption.IGNORE_CASE)
    private val YRC_LINE_REGEX = Regex("^\\[(\\d+),\\d+\\](.*)$")
    private val YRC_WORD_REGEX = Regex("\\((\\d+),(\\d+),-?\\d+\\)([^()]*?)(?=\\(\\d+,\\d+,-?\\d+\\)|$)")
    private val METADATA_TAG_REGEX = Regex("^\\[(ar|ti|al|by|offset|re|ve|length|tool|id|la|unison):[^\\]]*\\]$", RegexOption.IGNORE_CASE)
    private val UNISON_CREDIT_REGEX = Regex("^\\[unison:([^|\\]]*)\\|([^|\\]]*)\\|([^\\]]*)\\]$", RegexOption.IGNORE_CASE)
    private val CREDIT_LINE_REGEX = Regex("^[^:：]{1,24}[:：].+$")
    private val AGENT_REGEX = Regex("\\{agent:([^}]+)\\}")
    private val BG_REGEX = Regex("^\\{bg\\}")
    private val XML_TAG_REGEX = Regex("<[^>]+>")
    private val HEX_ENTITY_REGEX = Regex("&#x([0-9a-fA-F]+);")
    private val DEC_ENTITY_REGEX = Regex("&#(\\d+);")

    fun parse(content: String): List<LyricsLine> = parseRich(content).lines

    fun parseRich(content: String): ParsedLyrics {
        val unescaped = content
            .trim()
            .removePrefix("\"")
            .removeSuffix("\"")
            .replace("\\r\\n", "\n")
            .replace("\\n", "\n")
            .replace("\\r", "\r")
            .replace("\\t", "\t")
        val decoded = decodeHtmlEntities(unescaped).trim()
        if (decoded.isBlank() || decoded.contains("纯音乐")) {
            return ParsedLyrics(emptyList(), hasWordTiming = false, hasNativeRomanized = false, hasNativeTranslated = false, plainText = "")
        }

        if (decoded.startsWith("<") && (decoded.contains("<tt", ignoreCase = true) || decoded.contains("<p ", ignoreCase = true))) {
            return parseTtmlRich(decoded)
        }

        var credit: String? = null
        val filteredLines = decoded.lineSequence()
            .map { it.trim() }
            .filter { line ->
                if (line.isBlank()) return@filter false
                val unisonMatch = UNISON_CREDIT_REGEX.matchEntire(line)
                if (unisonMatch != null) {
                    val submitter = unisonMatch.groupValues[3].trim()
                    if (submitter.isNotBlank()) credit = "Submitted by $submitter on Unison"
                    return@filter false
                }
                !METADATA_TAG_REGEX.matches(line)
            }
            .toList()

        val isYrc = filteredLines.any { YRC_LINE_REGEX.matches(it) && YRC_WORD_REGEX.containsMatchIn(it) }
        val isRichSync = !isYrc && filteredLines.any { TIME_TAG_REGEX.containsMatchIn(it) && INLINE_WORD_TAG_REGEX.containsMatchIn(it) }

        val rawLines = when {
            isYrc -> parseYrcLines(filteredLines)
            isRichSync -> parseStandardLrcLines(filteredLines, stripInlineTags = true)
            else -> parseStandardLrcLines(filteredLines, stripInlineTags = false)
        }

        val cleaned = withoutCredits(rawLines.sortedBy { it.timeMs })
        val plain = cleaned.joinToString("\n") { it.text }.trim()
        return ParsedLyrics(
            lines = cleaned,
            hasWordTiming = (isYrc || isRichSync) && cleaned.isNotEmpty(),
            hasNativeRomanized = false,
            hasNativeTranslated = false,
            plainText = plain,
            sourceCredit = credit,
        )
    }

    /**
     * Merges secondary LRC tracks (e.g. NetEase `romalrc` and `tlyric`) onto primary lines by nearest timestamp.
     */
    fun mergeSecondaryTracks(
        primary: List<LyricsLine>,
        romalrc: String? = null,
        tlyric: String? = null,
        toleranceMs: Long = 650L,
    ): List<LyricsLine> {
        if (primary.isEmpty()) return primary
        val romaMap = if (!romalrc.isNullOrBlank()) parse(romalrc) else emptyList()
        val transMap = if (!tlyric.isNullOrBlank()) parse(tlyric) else emptyList()
        if (romaMap.isEmpty() && transMap.isEmpty()) return primary

        return primary.map { line ->
            val matchedRoma = line.romanizedText ?: findNearestText(romaMap, line.timeMs, toleranceMs)
                ?.takeUnless { it.equals(line.text, ignoreCase = true) }
            val matchedTrans = line.translatedText ?: findNearestText(transMap, line.timeMs, toleranceMs)
                ?.takeUnless { it.equals(line.text, ignoreCase = true) }
            if (matchedRoma == line.romanizedText && matchedTrans == line.translatedText) {
                line
            } else {
                line.copy(romanizedText = matchedRoma, translatedText = matchedTrans)
            }
        }
    }

    private fun findNearestText(candidates: List<LyricsLine>, targetMs: Long, toleranceMs: Long): String? {
        if (candidates.isEmpty()) return null
        var best: LyricsLine? = null
        var bestDelta = Long.MAX_VALUE
        for (c in candidates) {
            val delta = abs(c.timeMs - targetMs)
            if (delta < bestDelta && delta <= toleranceMs) {
                bestDelta = delta
                best = c
            }
        }
        return best?.text?.takeIf { it.isNotBlank() }
    }

    private fun parseYrcLines(lines: List<String>): List<LyricsLine> {
        val result = mutableListOf<LyricsLine>()
        for (line in lines) {
            val match = YRC_LINE_REGEX.matchEntire(line) ?: continue
            val timeMs = match.groupValues[1].toLongOrNull() ?: continue
            val body = match.groupValues[2]
            val words = YRC_WORD_REGEX.findAll(body).map { it.groupValues[3] }.toList()
            val text = words.joinToString("").trim()
            if (text.isNotBlank() && !text.contains("纯音乐")) {
                result.add(LyricsLine(timeMs = timeMs, text = text))
            }
        }
        return result
    }

    private fun parseStandardLrcLines(lines: List<String>, stripInlineTags: Boolean): List<LyricsLine> {
        val result = mutableListOf<LyricsLine>()
        for (rawLine in lines) {
            val matches = TIME_TAG_REGEX.findAll(rawLine).toList()
            if (matches.isEmpty()) continue
            var text = rawLine.replace(TIME_TAG_REGEX, "")
            if (stripInlineTags) {
                text = text.replace(INLINE_WORD_TAG_REGEX, "")
            }
            text = text.trim()
            if (text.startsWith("<") && text.endsWith(">") && text.contains(":")) continue // BetterLyrics word-timing line
            text = text.replace(AGENT_REGEX, "")
            val isBg = BG_REGEX.containsMatchIn(text)
            if (isBg) text = text.replaceFirst(BG_REGEX, "")
            text = text.replace(Regex("[\\t\\u00A0]+"), " ").replace(Regex(" {2,}"), " ").trim()
            if (text.isBlank()) continue
            for (match in matches) {
                val totalMs = parseTimeComponents(match.groupValues[1], match.groupValues[2], match.groupValues[3])
                result.add(LyricsLine(timeMs = totalMs, text = text, isBackground = isBg))
            }
        }
        return result
    }

    private fun parseTtmlRich(ttml: String): ParsedLyrics {
        val lines = mutableListOf<LyricsLine>()
        var hasWordTiming = false
        var hasRoman = false
        var hasTrans = false

        TTML_P_REGEX.findAll(ttml).forEach { pMatch ->
            val attrs = pMatch.groupValues[1]
            val beginStr = TTML_BEGIN_ATTR_REGEX.find(attrs)?.groupValues?.get(1) ?: return@forEach
            val body = pMatch.groupValues[2]

            var romanText: String? = null
            var transText: String? = null
            val mainBuilder = StringBuilder()
            var spanCount = 0

            val spans = TTML_SPAN_REGEX.findAll(body).toList()
            if (spans.isEmpty()) {
                mainBuilder.append(body)
            } else {
                var cursor = 0
                for (span in spans) {
                    if (span.range.first > cursor) {
                        mainBuilder.append(body.substring(cursor, span.range.first))
                    }
                    val spanAttrs = span.groupValues[1]
                    val role = TTML_ROLE_ATTR_REGEX.find(spanAttrs)?.groupValues?.get(1)?.lowercase()
                    val innerText = cleanXmlText(span.groupValues[2])
                    when (role) {
                        "x-roman" -> {
                            if (innerText.isNotBlank()) {
                                romanText = listOfNotNull(romanText, innerText).joinToString(" ")
                                hasRoman = true
                            }
                        }
                        "x-translation" -> {
                            if (innerText.isNotBlank()) {
                                transText = listOfNotNull(transText, innerText).joinToString(" ")
                                hasTrans = true
                            }
                        }
                        "x-bg" -> {
                            // Keep background text out of main line unless line has nothing else
                            if (innerText.isNotBlank()) {
                                val bgTime = TTML_BEGIN_ATTR_REGEX.find(spanAttrs)?.groupValues?.get(1)
                                    ?.let(::parseTtmlTime) ?: parseTtmlTime(beginStr)
                                lines.add(LyricsLine(timeMs = bgTime, text = innerText, isBackground = true))
                            }
                        }
                        else -> {
                            if (TTML_BEGIN_ATTR_REGEX.containsMatchIn(spanAttrs)) spanCount++
                            mainBuilder.append(span.groupValues[2])
                        }
                    }
                    cursor = span.range.last + 1
                }
                if (cursor < body.length) {
                    mainBuilder.append(body.substring(cursor))
                }
            }
            if (spanCount >= 2) hasWordTiming = true
            val text = cleanXmlText(mainBuilder.toString())
            if (text.isNotBlank()) {
                lines.add(
                    LyricsLine(
                        timeMs = parseTtmlTime(beginStr),
                        text = text,
                        romanizedText = romanText?.takeUnless { it.equals(text, ignoreCase = true) },
                        translatedText = transText?.takeUnless { it.equals(text, ignoreCase = true) },
                    ),
                )
            }
        }

        val sorted = lines.sortedBy { it.timeMs }
        val plain = sorted.filterNot { it.isBackground }.joinToString("\n") { it.text }.trim()
        return ParsedLyrics(
            lines = sorted,
            hasWordTiming = hasWordTiming && sorted.isNotEmpty(),
            hasNativeRomanized = hasRoman,
            hasNativeTranslated = hasTrans,
            plainText = plain,
        )
    }

    private fun withoutCredits(lines: List<LyricsLine>): List<LyricsLine> {
        if (lines.size <= 4) return lines
        var start = 0
        val headLimit = minOf(12, lines.size - 2)
        while (start < headLimit && isCreditLine(lines[start].text)) {
            start++
        }
        var end = lines.size
        val tailLimit = maxOf(start + 2, lines.size - 6)
        while (end > tailLimit && isCreditLine(lines[end - 1].text)) {
            end--
        }
        return if (start == 0 && end == lines.size) lines else lines.subList(start, end)
    }

    private fun isCreditLine(text: String): Boolean {
        val trimmed = text.trim()
        if (!CREDIT_LINE_REGEX.matches(trimmed)) return false
        val colonIdx = trimmed.indexOfFirst { it == ':' || it == '：' }
        if (colonIdx <= 0) return false
        val label = trimmed.substring(0, colonIdx).trim()
        val words = label.split(Regex("\\s+")).filter { it.isNotBlank() }
        return words.size <= 4
    }

    private fun parseTimeComponents(minStr: String, secStr: String, fracStr: String): Long {
        val min = minStr.toLongOrNull() ?: 0L
        val sec = secStr.toLongOrNull() ?: 0L
        val ms = when (fracStr.length) {
            0 -> 0L
            1 -> (fracStr.toLongOrNull() ?: 0L) * 100L
            2 -> (fracStr.toLongOrNull() ?: 0L) * 10L
            else -> fracStr.take(3).toLongOrNull() ?: 0L
        }
        return (min * 60_000L) + (sec * 1_000L) + ms
    }

    private fun parseTtmlTime(timeStr: String): Long {
        val clean = timeStr.trim().removeSuffix("s")
        if (clean.contains(":")) {
            val parts = clean.split(":")
            return when (parts.size) {
                2 -> {
                    val m = parts[0].toLongOrNull() ?: 0L
                    val s = parts[1].toDoubleOrNull() ?: 0.0
                    m * 60_000L + (s * 1000.0).toLong()
                }
                3 -> {
                    val h = parts[0].toLongOrNull() ?: 0L
                    val m = parts[1].toLongOrNull() ?: 0L
                    val s = parts[2].toDoubleOrNull() ?: 0.0
                    h * 3_600_000L + m * 60_000L + (s * 1000.0).toLong()
                }
                else -> 0L
            }
        }
        val sec = clean.toDoubleOrNull() ?: 0.0
        return (sec * 1000.0).toLong()
    }

    private fun cleanXmlText(raw: String): String =
        decodeHtmlEntities(raw.replace(XML_TAG_REGEX, ""))
            .replace(Regex("[\\t\\u00A0]+"), " ")
            .replace(Regex(" {2,}"), " ")
            .trim()

    private fun decodeHtmlEntities(text: String): String =
        text
            .replace(HEX_ENTITY_REGEX) { match ->
                match.groupValues[1].toIntOrNull(16)
                    ?.takeIf { it in 0..0x10FFFF }
                    ?.let { String(Character.toChars(it)) }
                    ?: match.value
            }
            .replace(DEC_ENTITY_REGEX) { match ->
                match.groupValues[1].toIntOrNull()
                    ?.takeIf { it in 0..0x10FFFF }
                    ?.let { String(Character.toChars(it)) }
                    ?: match.value
            }
            .replace("&apos;", "'")
            .replace("&quot;", "\"")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&nbsp;", " ")
            .replace("&amp;", "&")

    fun findCurrentLineIndex(lines: List<LyricsLine>, currentPositionMs: Long, leadMs: Long = 300L): Int {
        if (lines.isEmpty()) return -1
        val target = currentPositionMs + leadMs
        var low = 0
        var high = lines.lastIndex

        while (low <= high) {
            val mid = (low + high).ushr(1)
            val midTime = lines[mid].timeMs
            if (midTime <= target) {
                low = mid + 1
            } else {
                high = mid - 1
            }
        }
        return high.coerceIn(0, lines.lastIndex)
    }
}
