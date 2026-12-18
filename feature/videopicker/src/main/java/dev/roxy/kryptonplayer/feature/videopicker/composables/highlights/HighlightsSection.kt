package dev.roxy.kryptonplayer.feature.videopicker.composables.highlights

import android.content.Intent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import dev.roxy.kryptonplayer.core.data.repository.HighlightsRepository
import dev.roxy.kryptonplayer.core.model.CelebritySpotlight
import dev.roxy.kryptonplayer.core.model.EntertainmentHighlight
import dev.roxy.kryptonplayer.core.ui.components.MochiActionBottomSheet
import dev.roxy.kryptonplayer.core.ui.components.MochiTokens
import dev.roxy.kryptonplayer.core.ui.components.shimmer
import dev.roxy.kryptonplayer.core.ui.theme.JioHotstarFontFamily
import java.util.Locale

/**
 * Google TV–inspired Highlights & Entertainment Feed styled authentically in
 * Telegram Cloud's monochrome obsidian theme (`MochiTokens`).
 */
@Composable
fun HighlightsSection(
    highlights: List<EntertainmentHighlight>,
    celebrities: List<CelebritySpotlight>,
    modifier: Modifier = Modifier,
    onHighlightClick: ((EntertainmentHighlight) -> Unit)? = null,
    selectedInterests: List<String> = emptyList(),
    onToggleInterest: ((String) -> Unit)? = null,
    onAddCustomInterest: ((String) -> Unit)? = null,
    hideIntroCard: Boolean = false,
    onDismissIntro: (() -> Unit)? = null,
    isRefreshing: Boolean = false,
    onRefreshHighlights: (() -> Unit)? = null,
    onActorClick: ((Int) -> Unit)? = null,
    onTmdbTitleClick: ((Int, Boolean) -> Unit)? = null,
) {
    val context = LocalContext.current
    var fallbackSelectedHighlight by remember { mutableStateOf<EntertainmentHighlight?>(null) }
    var showInterestPickerSheet by remember { mutableStateOf(false) }

    val openHighlightReader: (EntertainmentHighlight) -> Unit = { item ->
        if (onHighlightClick != null) {
            onHighlightClick(item)
        } else {
            fallbackSelectedHighlight = item
        }
    }

    val shareHighlight: (EntertainmentHighlight) -> Unit = { item ->
        val shareText = buildString {
            append(item.title)
            if (item.summary.isNotBlank()) {
                append("\n\n")
                append(item.summary)
            }
            if (!item.articleUrl.isNullOrBlank()) {
                append("\n\n")
                append(item.articleUrl)
            }
        }
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, shareText)
        }
        context.startActivity(Intent.createChooser(intent, "Share Highlight"))
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(Color(0xFF07080A))
            .padding(vertical = 8.dp),
    ) {
        // 1. Dismissible Google TV–style Onboarding Card (Monochrome Mochi Surface)
        AnimatedVisibility(
            visible = !hideIntroCard && onDismissIntro != null,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically(),
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                shape = RoundedCornerShape(18.dp),
                color = MochiTokens.CardSurface,
                border = BorderStroke(0.8.dp, MochiTokens.HairlineBorder),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(30.dp)
                                    .clip(CircleShape)
                                    .background(Color.White.copy(alpha = 0.08f))
                                    .border(0.7.dp, Color.White.copy(alpha = 0.14f), CircleShape),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = HighlightIcons.HighlightsTwinFilled,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(16.dp),
                                )
                            }

                            Box(
                                modifier = Modifier
                                    .size(28.dp)
                                    .clip(CircleShape)
                                    .background(Color.White.copy(alpha = 0.06f))
                                    .clickable { onDismissIntro?.invoke() },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Dismiss intro",
                                    tint = MochiTokens.SubtleText,
                                    modifier = Modifier.size(15.dp),
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        Text(
                            text = "Introducing Highlights",
                            fontFamily = JioHotstarFontFamily,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                        )

                        Spacer(modifier = Modifier.height(4.dp))

                        Text(
                            text = "Personalized entertainment news, critic reviews, and upcoming movies matched to the interests you choose.",
                            fontFamily = JioHotstarFontFamily,
                            fontSize = 12.5.sp,
                            lineHeight = 18.sp,
                            color = MochiTokens.SubtleText,
                        )
                    }
                }
            }
        }

        // 2. Personal Header + Monochrome Refresh Control
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Your entertainment highlights",
                    fontFamily = JioHotstarFontFamily,
                    color = Color.White,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.2).sp,
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = if (selectedInterests.isNotEmpty()) {
                        "Tuned for ${selectedInterests.take(3).joinToString(" • ")}" +
                            if (selectedInterests.size > 3) " +${selectedInterests.size - 3}" else ""
                    } else {
                        "News, reviews & new releases from curated sources"
                    },
                    fontFamily = JioHotstarFontFamily,
                    color = MochiTokens.SubtleText,
                    fontSize = 12.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            if (onRefreshHighlights != null) {
                val infiniteTransition = rememberInfiniteTransition(label = "highlights_refresh")
                val spinAngle by infiniteTransition.animateFloat(
                    initialValue = 0f,
                    targetValue = if (isRefreshing) 360f else 0f,
                    animationSpec = infiniteRepeatable(
                        animation = tween(900, easing = LinearEasing),
                        repeatMode = RepeatMode.Restart,
                    ),
                    label = "highlights_spin",
                )
                Surface(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .clickable(enabled = !isRefreshing) { onRefreshHighlights() },
                    shape = CircleShape,
                    color = MochiTokens.CardSurface,
                    border = BorderStroke(0.8.dp, MochiTokens.HairlineBorder),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "Refresh Highlights",
                            tint = Color.White,
                            modifier = Modifier
                                .size(18.dp)
                                .graphicsLayer { rotationZ = if (isRefreshing) spinAngle else 0f },
                        )
                    }
                }
            }
        }

        // 3. Telegram-Cloud Monochrome FilterChips for Interests & Customization
        if (onToggleInterest != null || onAddCustomInterest != null) {
            val allChipOptions = remember(selectedInterests) {
                (selectedInterests + HighlightsRepository.DEFAULT_INTEREST_SUGGESTIONS)
                    .distinctBy { it.lowercase(Locale.ENGLISH) }
            }

            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (onAddCustomInterest != null) {
                    item(key = "interests_customize") {
                        FilterChip(
                            selected = selectedInterests.isNotEmpty(),
                            onClick = { showInterestPickerSheet = true },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Rounded.Tune,
                                    contentDescription = null,
                                    modifier = Modifier.size(15.dp),
                                    tint = if (selectedInterests.isNotEmpty()) {
                                        MochiTokens.SheetBackground
                                    } else {
                                        Color.White
                                    },
                                )
                            },
                            label = {
                                Text(
                                    text = if (selectedInterests.isEmpty()) {
                                        "Interests"
                                    } else {
                                        "Interests (${selectedInterests.size})"
                                    },
                                    fontFamily = JioHotstarFontFamily,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            },
                            shape = RoundedCornerShape(16.dp),
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = Color.White,
                                selectedLabelColor = MochiTokens.SheetBackground,
                                containerColor = MochiTokens.CardSurface,
                                labelColor = Color.White,
                            ),
                            border = if (selectedInterests.isEmpty()) {
                                BorderStroke(0.75.dp, Color.White.copy(alpha = 0.16f))
                            } else {
                                null
                            },
                        )
                    }
                }

                items(allChipOptions, key = { "chip_${it.lowercase(Locale.ENGLISH)}" }) { topic ->
                    val isSelected = selectedInterests.any { it.equals(topic, ignoreCase = true) }
                    FilterChip(
                        selected = isSelected,
                        onClick = { onToggleInterest?.invoke(topic) },
                        leadingIcon = if (isSelected) {
                            {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = null,
                                    modifier = Modifier.size(14.dp),
                                    tint = MochiTokens.SheetBackground,
                                )
                            }
                        } else null,
                        label = {
                            Text(
                                text = topic,
                                fontFamily = JioHotstarFontFamily,
                                fontSize = 12.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            )
                        },
                        shape = RoundedCornerShape(16.dp),
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = Color.White,
                            selectedLabelColor = MochiTokens.SheetBackground,
                            containerColor = MochiTokens.CardSurface,
                            labelColor = Color.White.copy(alpha = 0.88f),
                        ),
                        border = if (!isSelected) {
                            BorderStroke(0.6.dp, MochiTokens.HairlineBorder)
                        } else null,
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
        }

        // 4. Featured Stars & Creators Row (Clean Monochrome Avatar Rings)
        if (celebrities.isNotEmpty()) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                items(celebrities, key = { "celeb_${it.id}" }) { celeb ->
                    CelebrityStoryItem(
                        celebrity = celeb,
                        onClick = {
                            val actorIdInt = celeb.id.toIntOrNull()
                            if (actorIdInt != null && onActorClick != null) {
                                onActorClick(actorIdInt)
                            } else {
                                val match = highlights.find {
                                    it.actorName?.contains(celeb.name, ignoreCase = true) == true ||
                                        it.title.contains(celeb.name, ignoreCase = true)
                                } ?: highlights.firstOrNull()
                                if (match != null) openHighlightReader(match)
                            }
                        },
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
        }

        // 5. Loading Skeleton while refreshing an empty list
        if (highlights.isEmpty() && isRefreshing) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                repeat(2) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(16f / 9.2f)
                            .clip(RoundedCornerShape(16.dp))
                            .background(MochiTokens.CardSurface)
                            .shimmer(),
                    )
                }
            }
        } else if (highlights.isNotEmpty()) {
            // Google TV Highlights Feed Rhythm:
            // Topic pill -> Clean 16:9 story card -> Source • Time + StackedCards + Share
            // -> Divider -> "Related highlights >" horizontal card -> Divider -> next group
            Column(modifier = Modifier.fillMaxWidth()) {
                var index = 0
                while (index < highlights.size) {
                    val primary = highlights[index]
                    val pairedRelated = highlights.getOrNull(index + 1)

                    key(primary.id, pairedRelated?.id) {
                        GoogleTvHeroStoryBlock(
                            highlight = primary,
                            onOpenReader = { openHighlightReader(primary) },
                            onTopicChipClick = {
                                val linkedId = primary.tmdbId
                                if (linkedId != null && linkedId > 0 && onTmdbTitleClick != null) {
                                    onTmdbTitleClick(linkedId, primary.isTvShow)
                                } else {
                                    openHighlightReader(primary)
                                }
                            },
                            onRelatedClick = { openHighlightReader(primary) },
                            onShareClick = { shareHighlight(primary) },
                        )

                        if (pairedRelated != null) {
                            HorizontalDivider(
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                                thickness = 0.6.dp,
                                color = Color.White.copy(alpha = 0.08f),
                            )

                            // "Related highlights >" section header matching Google TV Screenshot 2
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { openHighlightReader(pairedRelated) }
                                    .padding(horizontal = 16.dp, vertical = 6.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "Related highlights",
                                    fontFamily = JioHotstarFontFamily,
                                    color = Color.White,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                    contentDescription = "View related highlights",
                                    tint = MochiTokens.SubtleText,
                                    modifier = Modifier.size(20.dp),
                                )
                            }

                            Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                                HighlightCompactRowCard(
                                    highlight = pairedRelated,
                                    onClick = { openHighlightReader(pairedRelated) },
                                    onShareClick = { shareHighlight(pairedRelated) },
                                )
                            }
                        }

                        if (index + 2 < highlights.size) {
                            HorizontalDivider(
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                                thickness = 0.6.dp,
                                color = Color.White.copy(alpha = 0.08f),
                            )
                        }
                    }

                    index += 2
                }
            }
        }
    }

    // Interest Studio Bottom Sheet (Telegram Mochi Obsidian Bottom Sheet)
    if (showInterestPickerSheet) {
        HighlightInterestsBottomSheet(
            selectedInterests = selectedInterests,
            onToggleInterest = { onToggleInterest?.invoke(it) },
            onAddCustomInterest = { onAddCustomInterest?.invoke(it) },
            onDismiss = { showInterestPickerSheet = false },
        )
    }

    // Fallback in-app modal when used standalone outside TmdbExploreViewModel
    fallbackSelectedHighlight?.let { item ->
        HighlightDetailModal(
            highlight = item,
            onDismiss = { fallbackSelectedHighlight = null },
            onOpenTmdbTitle = onTmdbTitleClick,
        )
    }
}

@Composable
private fun GoogleTvHeroStoryBlock(
    highlight: EntertainmentHighlight,
    onOpenReader: () -> Unit,
    onTopicChipClick: () -> Unit,
    onRelatedClick: () -> Unit,
    onShareClick: () -> Unit,
) {
    val pillLabel = highlight.topicChip.ifBlank { highlight.category.label }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp)
            .clip(RoundedCornerShape(18.dp))
            .clickable { onOpenReader() }
            .padding(horizontal = 8.dp, vertical = 6.dp),
    ) {
        // Left-aligned Google TV Topic / Movie Pill Chip
        Surface(
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .clickable { onTopicChipClick() },
            shape = RoundedCornerShape(50),
            color = MochiTokens.ElevatedSurface,
            border = BorderStroke(0.75.dp, MochiTokens.HairlineBorder),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Text(
                    text = pillLabel,
                    fontFamily = JioHotstarFontFamily,
                    color = Color.White.copy(alpha = 0.92f),
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if ((highlight.tmdbId ?: 0) > 0) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                        contentDescription = null,
                        tint = MochiTokens.SubtleText,
                        modifier = Modifier.size(14.dp),
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Full-width Clean 16:9 Rounded Thumbnail (No cluttered badges stamped over image)
        Column(modifier = Modifier.fillMaxWidth()) {
            HighlightThumbnailImage(
                primaryUrl = highlight.bannerUrl,
                fallbackUrl = highlight.fallbackPosterUrl,
                contentDescription = highlight.title,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9.2f)
                    .clip(RoundedCornerShape(16.dp))
                    .border(0.7.dp, MochiTokens.HairlineBorder, RoundedCornerShape(16.dp)),
                fallbackIconSize = 36.dp,
            )

            Spacer(modifier = Modifier.height(12.dp))

            // Crisp Google TV–style Headline directly beneath the artwork
            Text(
                text = highlight.title,
                fontFamily = JioHotstarFontFamily,
                color = Color.White,
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold,
                lineHeight = 23.sp,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
        }

        Spacer(modifier = Modifier.height(8.dp))

        // Bottom Publisher • Time + Review indicator on left, Stacked-Cards + Share on right
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = "${highlight.sourceName} • ${highlight.formattedTime}",
                    fontFamily = JioHotstarFontFamily,
                    color = MochiTokens.SubtleText,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Normal,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (highlight.reviews.isNotEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = Color.White.copy(alpha = 0.08f),
                    ) {
                        Text(
                            text = "${highlight.reviews.size} Reviews",
                            fontFamily = JioHotstarFontFamily,
                            color = Color.White.copy(alpha = 0.85f),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .clickable { onRelatedClick() },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = HighlightIcons.StackedCards,
                        contentDescription = "Related highlights",
                        tint = Color.White.copy(alpha = 0.86f),
                        modifier = Modifier.size(18.dp),
                    )
                }

                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .clickable { onShareClick() },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Share,
                        contentDescription = "Share",
                        tint = Color.White.copy(alpha = 0.86f),
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}

/**
 * Story-style circular avatar item for trending stars & creators in monochrome Mochi frame.
 */
@Composable
fun CelebrityStoryItem(
    celebrity: CelebritySpotlight,
    onClick: () -> Unit,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .width(70.dp)
            .clickable { onClick() },
    ) {
        Box(
            modifier = Modifier
                .size(60.dp)
                .clip(CircleShape)
                .border(
                    width = 1.6.dp,
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0.65f),
                            Color.White.copy(alpha = 0.16f),
                        ),
                    ),
                    shape = CircleShape,
                )
                .padding(3.dp),
            contentAlignment = Alignment.Center,
        ) {
            if (!celebrity.avatarUrl.isNullOrBlank()) {
                AsyncImage(
                    model = celebrity.avatarUrl,
                    contentDescription = celebrity.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(CircleShape),
                )
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(CircleShape)
                        .background(MochiTokens.ElevatedSurface),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = celebrity.name.take(1),
                        fontFamily = JioHotstarFontFamily,
                        color = Color.White,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        Text(
            text = celebrity.name,
            fontFamily = JioHotstarFontFamily,
            color = Color.White.copy(alpha = 0.84f),
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * Clean hero highlight card kept public for compatibility alongside the Google TV feed layout.
 */
@Composable
fun HighlightCinemaCard(
    highlight: EntertainmentHighlight,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        modifier = Modifier.width(268.dp),
        shape = RoundedCornerShape(16.dp),
        color = MochiTokens.CardSurface,
        border = BorderStroke(0.8.dp, MochiTokens.HairlineBorder),
    ) {
        Column {
            HighlightThumbnailImage(
                primaryUrl = highlight.bannerUrl,
                fallbackUrl = highlight.fallbackPosterUrl,
                contentDescription = highlight.title,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9.2f),
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
            ) {
                Text(
                    text = highlight.title,
                    fontFamily = JioHotstarFontFamily,
                    color = Color.White,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    lineHeight = 18.sp,
                )

                Spacer(modifier = Modifier.height(6.dp))

                Text(
                    text = "${highlight.sourceName} • ${highlight.formattedTime}",
                    fontFamily = JioHotstarFontFamily,
                    color = MochiTokens.SubtleText,
                    fontSize = 11.sp,
                )
            }
        }
    }
}

/**
 * Horizontal "Related highlights" card matching Google TV Screenshot 2 in Mochi obsidian surface:
 * Headline on the left, compact rounded-square thumbnail on the right, Source • Time + Share at bottom.
 */
@Composable
fun HighlightCompactRowCard(
    highlight: EntertainmentHighlight,
    onClick: () -> Unit,
    onShareClick: (() -> Unit)? = null,
) {
    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MochiTokens.CardSurface,
        border = BorderStroke(0.8.dp, MochiTokens.HairlineBorder),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.Top,
            ) {
                Text(
                    text = highlight.title,
                    fontFamily = JioHotstarFontFamily,
                    color = Color.White,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    lineHeight = 19.sp,
                    modifier = Modifier.weight(1f),
                )

                HighlightThumbnailImage(
                    primaryUrl = highlight.bannerUrl,
                    fallbackUrl = highlight.fallbackPosterUrl,
                    contentDescription = highlight.title,
                    modifier = Modifier
                        .size(72.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .border(0.6.dp, MochiTokens.HairlineBorder, RoundedCornerShape(10.dp)),
                    fallbackIconSize = 20.dp,
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "${highlight.sourceName} • ${highlight.formattedTime}",
                    fontFamily = JioHotstarFontFamily,
                    color = MochiTokens.SubtleText,
                    fontSize = 11.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )

                if (onShareClick != null) {
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .clickable { onShareClick() },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Share,
                            contentDescription = "Share",
                            tint = Color.White.copy(alpha = 0.8f),
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }
        }
    }
}

/**
 * Monochrome Mochi bottom sheet allowing users to pick or add custom Highlight interests.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HighlightInterestsBottomSheet(
    selectedInterests: List<String>,
    onToggleInterest: (String) -> Unit,
    onAddCustomInterest: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var customInput by remember { mutableStateOf("") }
    val allInterests = remember(selectedInterests) {
        (selectedInterests + HighlightsRepository.DEFAULT_INTEREST_SUGGESTIONS)
            .distinctBy { it.lowercase(Locale.ENGLISH) }
    }

    val submitCustom = {
        val clean = customInput.trim()
        if (clean.isNotBlank()) {
            onAddCustomInterest(clean)
            customInput = ""
        }
    }

    MochiActionBottomSheet(onDismissRequest = onDismiss) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Tune Your Interests",
                    fontFamily = JioHotstarFontFamily,
                    color = Color.White,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "Select genres or add custom movies, directors, or topics.",
                    fontFamily = JioHotstarFontFamily,
                    color = MochiTokens.SubtleText,
                    fontSize = 12.5.sp,
                )
            }

            Surface(
                modifier = Modifier.clickable { onDismiss() },
                shape = RoundedCornerShape(50),
                color = Color.White,
            ) {
                Text(
                    text = "Done",
                    fontFamily = JioHotstarFontFamily,
                    color = MochiTokens.SheetBackground,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        // Add Custom Interest Input Row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedTextField(
                value = customInput,
                onValueChange = { customInput = it },
                placeholder = {
                    Text(
                        text = "Add actor, franchise, genre (e.g. Nolan, Anime)",
                        color = MochiTokens.SubtleText,
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { submitCustom() }),
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = Color.White.copy(alpha = 0.45f),
                    unfocusedBorderColor = MochiTokens.HairlineBorder,
                    focusedContainerColor = MochiTokens.CardSurface,
                    unfocusedContainerColor = MochiTokens.CardSurface,
                    focusedTextColor = Color.White,
                    unfocusedTextColor = Color.White,
                    cursorColor = Color.White,
                ),
                modifier = Modifier.weight(1f),
            )

            Surface(
                modifier = Modifier
                    .size(50.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .clickable { submitCustom() },
                shape = RoundedCornerShape(14.dp),
                color = if (customInput.isNotBlank()) Color.White else MochiTokens.ElevatedSurface,
                border = BorderStroke(0.7.dp, MochiTokens.HairlineBorder),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = "Add Interest",
                        tint = if (customInput.isNotBlank()) MochiTokens.SheetBackground else Color.White,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            allInterests.forEach { interest ->
                val isSelected = selectedInterests.any { it.equals(interest, ignoreCase = true) }
                FilterChip(
                    selected = isSelected,
                    onClick = { onToggleInterest(interest) },
                    leadingIcon = if (isSelected) {
                        {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = null,
                                modifier = Modifier.size(14.dp),
                                tint = MochiTokens.SheetBackground,
                            )
                        }
                    } else null,
                    label = {
                        Text(
                            text = interest,
                            fontFamily = JioHotstarFontFamily,
                            fontSize = 12.5.sp,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                        )
                    },
                    shape = RoundedCornerShape(16.dp),
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = Color.White,
                        selectedLabelColor = MochiTokens.SheetBackground,
                        containerColor = MochiTokens.CardSurface,
                        labelColor = Color.White,
                    ),
                    border = if (!isSelected) BorderStroke(0.6.dp, MochiTokens.HairlineBorder) else null,
                )
            }
        }
    }
}
