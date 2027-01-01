package dev.roxy.kryptonplayer.core.model

enum class LyricsProviderOption(
    val id: String,
    val displayName: String,
    val subtitle: String,
) {
    AUTO("AUTO", "Auto", "Best match across enabled sources"),
    BETTER_LYRICS("BETTER_LYRICS", "BetterLyrics", "Apple Music TTML"),
    UNISON("UNISON", "Unison", "Crowdsourced synced lyrics"),
    YOULY_PLUS("YOULY_PLUS", "YouLyPlus", "LyricsPlus v2 servers"),
    LRC_RED("LRC_RED", "lrc.red", "ISRC TTML catalog"),
    LRCLIB("LRCLIB", "LRCLIB", "Open synced & plain library"),
    DEEZER("DEEZER", "Deezer", "Anonymous GraphQL lyrics"),
    NETEASE("NETEASE", "NetEase", "Cloud Music YRC & LRC"),
    QQ_MUSIC("QQ_MUSIC", "QQ Music", "Desktop LRC catalog"),
    KUGOU("KUGOU", "KuGou", "Hash & keyword LRC search"),
    LYRICS_OVH("LYRICS_OVH", "Lyrics.ovh", "Plain lyrics fallback");

    companion object {
        val selectableProviders: List<LyricsProviderOption> = entries.filter { it != AUTO }

        fun fromId(raw: String?): LyricsProviderOption =
            entries.firstOrNull { it.id.equals(raw, ignoreCase = true) } ?: AUTO
    }
}

enum class LyricsSecondaryMode(
    val id: String,
    val displayName: String,
    val shortLabel: String,
) {
    OFF("OFF", "Original only", "Off"),
    ROMANIZE("ROMANIZE", "Romanized", "Romanize"),
    TRANSLATE("TRANSLATE", "Translated", "Translate"),
    BOTH("BOTH", "Romanized + Translated", "Both");

    companion object {
        fun fromId(raw: String?): LyricsSecondaryMode =
            entries.firstOrNull { it.id.equals(raw, ignoreCase = true) } ?: ROMANIZE
    }
}

enum class LyricsInlinePosition(
    val id: String,
    val displayName: String,
) {
    LEFT("LEFT", "Left"),
    CENTER("CENTER", "Center"),
    RIGHT("RIGHT", "Right");

    companion object {
        fun fromId(raw: String?): LyricsInlinePosition =
            entries.firstOrNull { it.id.equals(raw, ignoreCase = true) } ?: LEFT
    }
}

object LyricsConfig {
    const val MIN_OFFSET_MS = -10_000
    const val MAX_OFFSET_MS = 10_000
    const val MIN_INLINE_LINES = 1
    const val MAX_INLINE_LINES = 4
    val INLINE_LINE_CHOICES = listOf(1, 2, 3, 4)

    val TRANSLATION_LANGUAGES: List<Pair<String, String>> = listOf(
        "English" to "en",
        "Hindi (हिंदी)" to "hi",
        "Spanish (Español)" to "es",
        "French (Français)" to "fr",
        "Arabic (العربية)" to "ar",
        "German (Deutsch)" to "de",
        "Russian (Русский)" to "ru",
        "Japanese (日本語)" to "ja",
        "Korean (한국어)" to "ko",
        "Chinese (简体中文)" to "zh-CN",
        "Chinese (繁體中文)" to "zh-TW",
        "Portuguese (Português)" to "pt",
        "Italian (Italiano)" to "it",
        "Turkish (Türkçe)" to "tr",
        "Vietnamese (Tiếng Việt)" to "vi",
        "Indonesian (Bahasa)" to "id",
        "Thai (ไทย)" to "th",
        "Ukrainian (Українська)" to "uk",
        "Polish (Polski)" to "pl",
        "Persian (فارسی)" to "fa",
        "Dutch (Nederlands)" to "nl",
        "Greek (Ελληνικά)" to "el",
        "Hebrew (עברית)" to "iw",
        "Tamil (தமிழ்)" to "ta",
        "Telugu (తెలుగు)" to "te",
        "Bengali (বাংলা)" to "bn",
        "Marathi (मराठी)" to "mr",
        "Urdu (اردو)" to "ur",
    )

    fun languageLabel(code: String): String =
        TRANSLATION_LANGUAGES.firstOrNull { it.second.equals(code, ignoreCase = true) }?.first
            ?: code.uppercase()
}
