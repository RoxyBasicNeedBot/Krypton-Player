package dev.roxy.kryptonplayer.feature.videopicker.composables.highlights

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil3.compose.AsyncImage
import dev.roxy.kryptonplayer.core.model.EntertainmentHighlight
import dev.roxy.kryptonplayer.core.model.HighlightReview
import dev.roxy.kryptonplayer.core.ui.components.MochiTokens
import dev.roxy.kryptonplayer.core.ui.theme.JioHotstarFontFamily
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * In-app Cinema Detail Reader for Highlights:
 * Mirrors Google TV's top-left title listing shortcut + share/related top controls
 * inside Telegram Cloud's monochrome obsidian theme (`MochiTokens`).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HighlightDetailModal(
    highlight: EntertainmentHighlight?,
    onDismiss: () -> Unit,
    isLoadingDetails: Boolean = false,
    relatedHighlights: List<EntertainmentHighlight> = emptyList(),
    onSelectRelatedHighlight: ((EntertainmentHighlight) -> Unit)? = null,
    onOpenTmdbTitle: ((Int, Boolean) -> Unit)? = null,
) {
    if (highlight == null) return
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val scrollState = rememberScrollState()
    var heroHeightPx by remember { mutableIntStateOf(0) }
    var relatedSectionY by remember { mutableIntStateOf(0) }

    LaunchedEffect(highlight.id) {
        scrollState.scrollTo(0)
    }

    val shareHighlight = {
        val shareBody = buildString {
            append(highlight.title)
            if (highlight.summary.isNotBlank()) {
                append("\n\n")
                append(highlight.summary)
            }
            if (!highlight.articleUrl.isNullOrBlank()) {
                append("\n\n")
                append(highlight.articleUrl)
            }
        }
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            putExtra(Intent.EXTRA_TEXT, shareBody)
            type = "text/plain"
        }
        context.startActivity(Intent.createChooser(sendIntent, "Share Highlight"))
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = true,
            dismissOnClickOutside = false,
        ),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MochiTokens.SheetBackground)
                .statusBarsPadding()
                .navigationBarsPadding(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(scrollState),
            ) {
                // Hero Artwork (16:9.2 Clean Cinema Backdrop)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(16f / 9.2f)
                        .onGloballyPositioned { coords ->
                            heroHeightPx = coords.size.height
                        },
                ) {
                    HighlightThumbnailImage(
                        primaryUrl = highlight.bannerUrl,
                        fallbackUrl = highlight.fallbackPosterUrl,
                        contentDescription = highlight.title,
                        modifier = Modifier.fillMaxSize(),
                        fallbackIconSize = 44.dp,
                    )

                    // Top & Bottom Scrim into obsidian SheetBackground
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    0.0f to Color(0xBB0D0D10),
                                    0.35f to Color.Transparent,
                                    0.72f to Color.Transparent,
                                    1.0f to MochiTokens.SheetBackground,
                                ),
                            ),
                    )

                    // Google TV–inspired Top Bar: [X] [Title Chip ->] ... [Related] [Share]
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xBF101114))
                                    .border(0.85.dp, Color.White.copy(alpha = 0.20f), CircleShape)
                                    .clickable { onDismiss() },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Close",
                                    tint = Color.White,
                                    modifier = Modifier.size(18.dp),
                                )
                            }

                            val chipText = highlight.topicChip.ifBlank { highlight.category.label }
                            val linkedChipId = highlight.tmdbId
                            val canJumpToListing = linkedChipId != null && linkedChipId > 0 && onOpenTmdbTitle != null
                            Surface(
                                modifier = Modifier
                                    .weight(1f, fill = false)
                                    .then(
                                        if (canJumpToListing && linkedChipId != null) {
                                            Modifier.clickable {
                                                onDismiss()
                                                onOpenTmdbTitle?.invoke(linkedChipId, highlight.isTvShow)
                                            }
                                        } else {
                                            Modifier
                                        }
                                    ),
                                shape = RoundedCornerShape(50),
                                color = Color(0xCC101114),
                                border = BorderStroke(0.85.dp, Color.White.copy(alpha = 0.22f)),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Text(
                                        text = chipText,
                                        fontFamily = JioHotstarFontFamily,
                                        color = Color.White,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    if (canJumpToListing) {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                            contentDescription = "View listing",
                                            tint = Color.White.copy(alpha = 0.85f),
                                            modifier = Modifier.size(15.dp),
                                        )
                                    }
                                }
                            }
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            if (relatedHighlights.isNotEmpty()) {
                                Box(
                                    modifier = Modifier
                                        .size(38.dp)
                                        .clip(CircleShape)
                                        .background(Color(0xBF101114))
                                        .border(0.85.dp, Color.White.copy(alpha = 0.20f), CircleShape)
                                        .clickable {
                                            if (relatedSectionY > 0) {
                                                coroutineScope.launch {
                                                    scrollState.animateScrollTo(relatedSectionY)
                                                }
                                            }
                                        },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = HighlightIcons.StackedCards,
                                        contentDescription = "Jump to Related Highlights",
                                        tint = Color.White,
                                        modifier = Modifier.size(17.dp),
                                    )
                                }
                            }

                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xBF101114))
                                    .border(0.85.dp, Color.White.copy(alpha = 0.20f), CircleShape)
                                    .clickable { shareHighlight() },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Share,
                                    contentDescription = "Share Highlight",
                                    tint = Color.White,
                                    modifier = Modifier.size(17.dp),
                                )
                            }
                        }
                    }
                }

                // Editorial Body
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp),
                ) {
                    // Metadata Pill Row: Category • Source • Time • TMDB Score
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MochiTokens.ElevatedSurface,
                            border = BorderStroke(0.6.dp, MochiTokens.HairlineBorder),
                        ) {
                            Text(
                                text = highlight.category.label,
                                fontFamily = JioHotstarFontFamily,
                                color = Color.White,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                            )
                        }

                        highlight.rating?.takeIf { it > 0f }?.let { score ->
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = Color.White.copy(alpha = 0.12f),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Star,
                                        contentDescription = null,
                                        tint = Color.White,
                                        modifier = Modifier.size(12.dp),
                                    )
                                    Text(
                                        text = String.format(Locale.US, "%.1f", score),
                                        fontFamily = JioHotstarFontFamily,
                                        color = Color.White,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                    )
                                }
                            }
                        }

                        Text(
                            text = "${highlight.sourceName} • ${highlight.formattedTime}",
                            fontFamily = JioHotstarFontFamily,
                            color = MochiTokens.SubtleText,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    Text(
                        text = highlight.title,
                        fontFamily = JioHotstarFontFamily,
                        color = Color.White,
                        fontSize = 21.sp,
                        fontWeight = FontWeight.Bold,
                        lineHeight = 28.sp,
                    )

                    if (isLoadingDetails) {
                        Spacer(modifier = Modifier.height(10.dp))
                        LinearProgressIndicator(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(2.dp)
                                .clip(CircleShape),
                            color = Color.White,
                            trackColor = Color.White.copy(alpha = 0.12f),
                        )
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    // Lead Cast / Spotlight Chip
                    val actor = highlight.actorName
                    if (!actor.isNullOrBlank()) {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp),
                            color = MochiTokens.CardSurface,
                            border = BorderStroke(0.75.dp, MochiTokens.HairlineBorder),
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(44.dp)
                                        .clip(CircleShape)
                                        .border(1.2.dp, Color.White.copy(alpha = 0.35f), CircleShape),
                                ) {
                                    if (!highlight.actorAvatarUrl.isNullOrBlank()) {
                                        AsyncImage(
                                            model = highlight.actorAvatarUrl,
                                            contentDescription = actor,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize(),
                                        )
                                    } else {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .background(MochiTokens.ElevatedSurface),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Text(
                                                text = actor.take(1),
                                                fontFamily = JioHotstarFontFamily,
                                                color = Color.White,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 17.sp,
                                            )
                                        }
                                    }
                                }

                                Spacer(modifier = Modifier.width(12.dp))

                                Column {
                                    Text(
                                        text = actor,
                                        fontFamily = JioHotstarFontFamily,
                                        color = Color.White,
                                        fontSize = 14.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    Text(
                                        text = "Featured Lead & Spotlight",
                                        fontFamily = JioHotstarFontFamily,
                                        color = MochiTokens.SubtleText,
                                        fontSize = 12.sp,
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(16.dp))
                    }

                    // Full Story / Article Content
                    Text(
                        text = highlight.fullStory.ifBlank { highlight.summary },
                        fontFamily = JioHotstarFontFamily,
                        color = Color(0xFFE4E4E7),
                        fontSize = 15.sp,
                        lineHeight = 24.sp,
                        fontWeight = FontWeight.Normal,
                    )

                    // Primary Mochi Frosted Matte Silver & Obsidian Action Pills
                    val linkedTmdbId = highlight.tmdbId?.takeIf { it > 0 }
                    val trailer = highlight.trailerUrl?.trim()?.takeIf { it.startsWith("http") }
                    if ((linkedTmdbId != null && onOpenTmdbTitle != null) || !trailer.isNullOrBlank()) {
                        Spacer(modifier = Modifier.height(20.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            if (linkedTmdbId != null && onOpenTmdbTitle != null) {
                                Surface(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .clip(RoundedCornerShape(24.dp))
                                        .clickable {
                                            onDismiss()
                                            onOpenTmdbTitle(linkedTmdbId, highlight.isTvShow)
                                        },
                                    shape = RoundedCornerShape(24.dp),
                                    color = Color.White,
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxSize(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.Center,
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Movie,
                                            contentDescription = null,
                                            tint = Color(0xFF1F1F23),
                                            modifier = Modifier.size(18.dp),
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = "Full Movie Details",
                                            fontFamily = JioHotstarFontFamily,
                                            color = Color(0xFF1F1F23),
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.Bold,
                                        )
                                    }
                                }
                            }

                            if (!trailer.isNullOrBlank()) {
                                Surface(
                                    modifier = Modifier
                                        .then(if (linkedTmdbId == null) Modifier.weight(1f) else Modifier)
                                        .height(48.dp)
                                        .clip(RoundedCornerShape(24.dp))
                                        .clickable {
                                            runCatching {
                                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(trailer)))
                                            }
                                        },
                                    shape = RoundedCornerShape(24.dp),
                                    color = MochiTokens.ElevatedSurface,
                                    border = BorderStroke(0.85.dp, Color.White.copy(alpha = 0.22f)),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 18.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.Center,
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.PlayArrow,
                                            contentDescription = null,
                                            tint = Color.White,
                                            modifier = Modifier.size(20.dp),
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = "Trailer",
                                            fontFamily = JioHotstarFontFamily,
                                            color = Color.White,
                                            fontSize = 13.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Critic & Audience Reviews Section
                    if (highlight.reviews.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(24.dp))

                        HorizontalDivider(
                            thickness = 0.6.dp,
                            color = Color.White.copy(alpha = 0.09f),
                        )

                        Spacer(modifier = Modifier.height(16.dp))

                        Text(
                            text = "Reviews & Audience Buzz (${highlight.reviews.size})",
                            fontFamily = JioHotstarFontFamily,
                            color = Color.White,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                        )

                        Spacer(modifier = Modifier.height(10.dp))

                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            highlight.reviews.forEach { review ->
                                HighlightReviewCard(review = review)
                            }
                        }
                    }

                    // Tags Strip
                    if (highlight.tags.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(18.dp))

                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            highlight.tags.forEach { tag ->
                                Surface(
                                    shape = RoundedCornerShape(50),
                                    color = MochiTokens.CardSurface,
                                    border = BorderStroke(0.6.dp, MochiTokens.HairlineBorder),
                                ) {
                                    Text(
                                        text = tag,
                                        fontFamily = JioHotstarFontFamily,
                                        color = MochiTokens.SubtleText,
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Medium,
                                        modifier = Modifier.padding(horizontal = 11.dp, vertical = 5.dp),
                                    )
                                }
                            }
                        }
                    }

                    // Subtle optional source link attribution pill
                    if (!highlight.articleUrl.isNullOrBlank()) {
                        Spacer(modifier = Modifier.height(14.dp))
                        Surface(
                            modifier = Modifier.clickable {
                                runCatching {
                                    context.startActivity(
                                        Intent(Intent.ACTION_VIEW, Uri.parse(highlight.articleUrl))
                                    )
                                }
                            },
                            shape = RoundedCornerShape(12.dp),
                            color = Color.Transparent,
                            border = BorderStroke(0.6.dp, MochiTokens.HairlineBorder),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(
                                    text = "Original coverage on ${highlight.sourceName}",
                                    fontFamily = JioHotstarFontFamily,
                                    color = MochiTokens.SubtleText,
                                    fontSize = 12.sp,
                                )
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                                    contentDescription = null,
                                    tint = MochiTokens.SubtleText,
                                    modifier = Modifier.size(14.dp),
                                )
                            }
                        }
                    }

                    // Related Highlights Section (Google TV pattern)
                    if (relatedHighlights.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(24.dp))

                        HorizontalDivider(
                            thickness = 0.6.dp,
                            color = Color.White.copy(alpha = 0.09f),
                            modifier = Modifier.onGloballyPositioned { coords ->
                                relatedSectionY = heroHeightPx + coords.positionInParent().y.toInt()
                            },
                        )

                        Spacer(modifier = Modifier.height(16.dp))

                        Text(
                            text = "Related highlights",
                            fontFamily = JioHotstarFontFamily,
                            color = Color.White,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                        )

                        Spacer(modifier = Modifier.height(10.dp))

                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            relatedHighlights.forEach { related ->
                                HighlightCompactRowCard(
                                    highlight = related,
                                    onClick = { onSelectRelatedHighlight?.invoke(related) },
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(32.dp))
                }
            }
        }
    }
}

@Composable
private fun HighlightReviewCard(review: HighlightReview) {
    var expanded by remember(review.id, review.author) { mutableStateOf(false) }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize()
            .clickable { expanded = !expanded },
        shape = RoundedCornerShape(14.dp),
        color = MochiTokens.CardSurface,
        border = BorderStroke(0.7.dp, MochiTokens.HairlineBorder),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = review.author,
                    fontFamily = JioHotstarFontFamily,
                    color = Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    review.rating?.takeIf { it > 0.0 }?.let { rating ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Star,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(12.dp),
                            )
                            Text(
                                text = String.format(Locale.US, "%.1f/10", rating),
                                fontFamily = JioHotstarFontFamily,
                                color = Color.White,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }

                    if (!review.createdAt.isNullOrBlank()) {
                        Text(
                            text = review.createdAt!!,
                            fontFamily = JioHotstarFontFamily,
                            color = MochiTokens.SubtleText,
                            fontSize = 11.sp,
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            Text(
                text = review.content,
                fontFamily = JioHotstarFontFamily,
                color = Color(0xFFD4D4D8),
                fontSize = 13.sp,
                lineHeight = 19.sp,
                maxLines = if (expanded) Int.MAX_VALUE else 4,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
