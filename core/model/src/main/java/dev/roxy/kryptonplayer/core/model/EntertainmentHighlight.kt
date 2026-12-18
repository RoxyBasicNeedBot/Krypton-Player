package dev.roxy.kryptonplayer.core.model

/**
 * Reviewer quote or audience reaction surfaced inside the in-app Highlights reader.
 */
data class HighlightReview(
    val id: String = "",
    val author: String,
    val content: String,
    val rating: Double? = null,
    val createdAt: String? = null,
)

/**
 * Represents an entertainment highlight, movie buzz, review spotlight,
 * or upcoming cinema premiere surfaced inside Krypton Player's Highlights feed.
 */
data class EntertainmentHighlight(
    val id: String,
    val title: String,
    val summary: String,
    val fullStory: String,
    val category: HighlightCategory,
    val bannerUrl: String?,
    val actorName: String? = null,
    val actorAvatarUrl: String? = null,
    val timestamp: Long = System.currentTimeMillis(),
    val formattedTime: String = "Just now",
    val trailerUrl: String? = null,
    val rating: Float? = null,
    val tags: List<String> = emptyList(),
    val viewsCount: String = "",
    val topicChip: String = "",
    val sourceName: String = "Krypton Cinema",
    val articleUrl: String? = null,
    val tmdbId: Int? = null,
    val isTvShow: Boolean = false,
    val fallbackPosterUrl: String? = null,
    val reviews: List<HighlightReview> = emptyList(),
    val matchedInterests: List<String> = emptyList(),
)

enum class HighlightCategory(val label: String, val badgeColorHex: Long) {
    TRENDING("Trending", 0xFFE4E4E7),
    EXCLUSIVE("Exclusive", 0xFFFFFFFF),
    STAR_SPOTLIGHT("Spotlight", 0xFFD4D4D8),
    FIRST_LOOK("First Look", 0xFFF4F4F5),
    BREAKING("Breaking", 0xFFFFFFFF),
    BOX_OFFICE("Box Office", 0xFFE4E4E7),
    REVIEW("Reviews", 0xFFF4F4F5),
}

/**
 * Represents a featured celebrity/actor spotlight in the story circle row.
 */
data class CelebritySpotlight(
    val id: String,
    val name: String,
    val avatarUrl: String?,
    val knownFor: String,
    val latestBuzz: String,
    val isVerified: Boolean = true,
)
