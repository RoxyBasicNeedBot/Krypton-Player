package dev.roxy.kryptonplayer.core.model

enum class SkipSegmentType(
    val displayName: String,
    val buttonLabel: String,
    val colorArgb: Long,
) {
    // Sleek monochrome white/silver tones matching Krypton's obsidian UI (no neon pink/rainbow bars)
    INTRO("Intro", "Skip Intro", 0xD9FFFFFF),
    RECAP("Recap", "Skip Recap", 0xB3E5E5EA),
    OUTRO("Outro", "Skip Outro", 0xCCE5E5EA),
    CREDITS("Credits", "Skip Credits", 0xB3D1D1D6),
    PREVIEW("Preview", "Skip Preview", 0x99F2F2F7),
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
