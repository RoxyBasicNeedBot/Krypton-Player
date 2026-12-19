package dev.roxy.kryptonplayer.core.model

enum class SkipSegmentType(
    val displayName: String,
    val buttonLabel: String,
    val colorArgb: Long,
) {
    INTRO("Intro", "Skip Intro", 0xFF2AABEE),
    RECAP("Recap", "Skip Recap", 0xFFF59E0B),
    OUTRO("Outro", "Skip Outro", 0xFFA855F7),
    CREDITS("Credits", "Skip Credits", 0xFFEC4899),
    PREVIEW("Preview", "Skip Preview", 0xFF10B981),
}

enum class IntroSkipProvider(
    val id: String,
    val displayName: String,
) {
    HYBRID("HYBRID", "Hybrid (Best Match)"),
    INTRO_DB("INTRO_DB", "IntroDB"),
    THE_INTRO_DB("THE_INTRO_DB", "TheIntroDB (TIDB)"),
    ANI_SKIP("ANI_SKIP", "AniSkip (Anime)"),
    SKIP_DB("SKIP_DB", "SkipDB");

    companion object {
        fun fromId(raw: String?): IntroSkipProvider {
            return entries.firstOrNull { it.id.equals(raw?.trim(), ignoreCase = true) } ?: HYBRID
        }
    }
}

data class SkipSegment(
    val type: SkipSegmentType,
    val startMs: Long,
    val endMs: Long,
    val provider: IntroSkipProvider,
    val confidence: Double? = null,
) {
    val durationMs: Long get() = (endMs - startMs).coerceAtLeast(0L)
    val uniqueKey: String get() = "${type.name}:${startMs / 1000L}:${endMs / 1000L}"
}
