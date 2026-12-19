package dev.roxy.kryptonplayer.settings.screens.about

import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.OpenInBrowser
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import dev.roxy.kryptonplayer.core.ui.R
import dev.roxy.kryptonplayer.core.ui.components.MochyMotion
import dev.roxy.kryptonplayer.core.ui.components.mochyItemPress
import dev.roxy.kryptonplayer.core.ui.designsystem.NextIcons
import dev.roxy.kryptonplayer.settings.contributors.ContributorUiModel

private const val KRYPTON_GITHUB_URL = "https://github.com/RoxyBasicNeedBot/Krypton-Player"
private const val KRYPTON_ISSUES_URL = "https://github.com/RoxyBasicNeedBot/Krypton-Player/issues"
private const val KRYPTON_TELEGRAM_URL = "https://t.me/KryptonPlayer"

private val GlassCardTop = Color(0xD915171D)
private val GlassCardBottom = Color(0xD90B0C10)
private val GlassPillBg = Color(0xFF171920)
private val GlassPillPressedBg = Color(0xFF232630)
private val GlassHairline = Color.White.copy(alpha = 0.09f)
private val GlassInnerHighlight = Color.White.copy(alpha = 0.10f)
private val IceWhite = Color(0xFFF5F6FA)
private val SilverSecondary = Color(0xFF9EA4B3)
private val SilverMuted = Color(0xFF6B707D)
private val CardCornerRadius = 22.dp

private val OpenSourceCredits = listOf(
    "Next Player" to "Player architecture & Android foundation",
    "Mochy Music" to "Motion grammar & frosted obsidian inspiration",
    "mpv-android" to "Native libmpv video playback & shaders",
    "FFmpeg" to "Multi-format demuxing & software decoding",
    "libass" to "Styled ASS/SSA subtitle rendering",
)

/**
 * Monochrome OLED frosted-glass Contribution & Open-Source Support section
 * for Krypton Player's Settings Hub, inspired by Mochi Music's 4th-nav warmth
 * and clean pill-action support experience.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ContributionSupportSection(
    appName: String,
    appVersion: String,
    primaryAbi: String,
    contributors: List<ContributorUiModel>,
    isLoadingContributors: Boolean,
    onRefreshContributors: () -> Unit,
    onDiscordClick: () -> Unit,
    onOpenCredits: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    var contributorsExpanded by rememberSaveable { mutableStateOf(false) }

    val openUriSafely: (String) -> Unit = { url ->
        runCatching { uriHandler.openUri(url) }.onFailure {
            Toast.makeText(context, context.getString(R.string.error_opening_link), Toast.LENGTH_SHORT).show()
        }
    }

    val shareApp: () -> Unit = {
        shareKryptonPlayer(context, appName, appVersion)
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = "CONTRIBUTE & SUPPORT",
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.1.sp,
            color = SilverSecondary,
            modifier = Modifier.padding(start = 6.dp, top = 4.dp),
        )

        // Signature Krypton Open-Source Badge Card with subtle glass sheen
        KryptonSupportBadgeCard(
            appName = appName,
            appVersion = appVersion,
            primaryAbi = primaryAbi,
            onStarClick = { openUriSafely(KRYPTON_GITHUB_URL) },
            onIssuesClick = { openUriSafely(KRYPTON_ISSUES_URL) },
            onTelegramClick = { openUriSafely(KRYPTON_TELEGRAM_URL) },
            onDiscordClick = onDiscordClick,
            onShareClick = shareApp,
        )

        // Compact live contributors stack with smooth expand/collapse
        KryptonContributorsCard(
            contributors = contributors,
            isLoading = isLoadingContributors,
            expanded = contributorsExpanded,
            onToggleExpanded = { contributorsExpanded = !contributorsExpanded },
            onRefresh = onRefreshContributors,
            onOpenProfile = openUriSafely,
        )

        // Open-Source Credits card (tapping opens About & Licenses route)
        val creditsInteraction = remember { MutableInteractionSource() }
        val creditsPressed by creditsInteraction.collectIsPressedAsState()
        val creditsBgTop by animateColorAsState(
            targetValue = if (creditsPressed) Color(0xE01C1F27) else GlassCardTop,
            animationSpec = tween(140, easing = MochyMotion.EaseOut),
            label = "credits_card_bg",
        )
        val creditsShape = RoundedCornerShape(CardCornerRadius)

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .mochyItemPress(creditsInteraction, pressedScale = 0.985f)
                .clip(creditsShape)
                .background(
                    Brush.verticalGradient(
                        colors = listOf(creditsBgTop, GlassCardBottom),
                    ),
                )
                .border(0.5.dp, GlassHairline, creditsShape)
                .drawWithCache {
                    val highlightBrush = Brush.horizontalGradient(
                        0f to Color.Transparent,
                        0.5f to GlassInnerHighlight,
                        1f to Color.Transparent,
                    )
                    onDrawBehind {
                        drawRect(
                            brush = highlightBrush,
                            size = size.copy(height = 1.dp.toPx()),
                        )
                    }
                }
                .clickable(
                    interactionSource = creditsInteraction,
                    indication = null,
                    onClick = onOpenCredits,
                )
                .testTag("settings_open_source_credits_card"),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 15.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color.White.copy(alpha = 0.06f))
                            .border(0.5.dp, GlassHairline, RoundedCornerShape(12.dp)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            painter = painterResource(id = R.drawable.mochy_ic_license),
                            contentDescription = null,
                            tint = IceWhite,
                            modifier = Modifier.size(19.dp),
                        )
                    }

                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = "Open-Source Credits",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = IceWhite,
                        )
                        Text(
                            text = "Tap to view full acknowledgements & licenses",
                            style = MaterialTheme.typography.bodySmall,
                            fontSize = 12.sp,
                            color = SilverSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    Icon(
                        painter = painterResource(id = R.drawable.mochy_chevron_right),
                        contentDescription = null,
                        tint = SilverMuted,
                        modifier = Modifier.size(18.dp),
                    )
                }

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                    verticalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    OpenSourceCredits.forEach { (name, _) ->
                        SupportMetaPill(text = name)
                    }
                }

                HorizontalDivider(
                    thickness = 0.5.dp,
                    color = Color.White.copy(alpha = 0.06f),
                )

                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    OpenSourceCredits.forEach { (name, role) ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = name,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = IceWhite.copy(alpha = 0.88f),
                            )
                            Text(
                                text = role,
                                style = MaterialTheme.typography.labelSmall,
                                fontSize = 10.5.sp,
                                color = SilverMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                textAlign = TextAlign.End,
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(start = 12.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun KryptonSupportBadgeCard(
    appName: String,
    appVersion: String,
    primaryAbi: String,
    onStarClick: () -> Unit,
    onIssuesClick: () -> Unit,
    onTelegramClick: () -> Unit,
    onDiscordClick: () -> Unit,
    onShareClick: () -> Unit,
) {
    val cardShape = RoundedCornerShape(CardCornerRadius)
    val shimmerTransition = rememberInfiniteTransition(label = "krypton_support_sheen")
    val sheenOffset by shimmerTransition.animateFloat(
        initialValue = -0.35f,
        targetValue = 1.35f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 4800, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "krypton_sheen_offset",
    )

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(cardShape)
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        Color(0xE0181A22),
                        Color(0xD90E1015),
                        Color(0xE00A0B0E),
                    ),
                ),
            )
            .border(0.5.dp, GlassHairline, cardShape)
            .drawWithCache {
                val topRim = Brush.horizontalGradient(
                    0f to Color.Transparent,
                    0.5f to Color.White.copy(alpha = 0.16f),
                    1f to Color.Transparent,
                )
                onDrawBehind {
                    val width = size.width
                    val centerX = width * sheenOffset
                    val band = width * 0.42f
                    drawRect(
                        brush = Brush.linearGradient(
                            colors = listOf(
                                Color.Transparent,
                                Color.White.copy(alpha = 0.045f),
                                Color.Transparent,
                            ),
                            start = Offset(centerX - band, 0f),
                            end = Offset(centerX + band, size.height * 0.65f),
                        ),
                    )
                    drawRect(
                        brush = topRim,
                        size = size.copy(height = 1.dp.toPx()),
                    )
                }
            }
            .testTag("settings_contribution_badge_card"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Emblem & badge header
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(58.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    Color.White.copy(alpha = 0.11f),
                                    Color.White.copy(alpha = 0.03f),
                                ),
                            ),
                        )
                        .border(0.5.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(18.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_launcher_monochrome),
                        contentDescription = null,
                        tint = IceWhite,
                        modifier = Modifier.size(34.dp),
                    )
                }

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = appName,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.4).sp,
                        color = IceWhite,
                    )

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        SupportMetaPill(text = "Open Source", highlighted = true)
                        SupportMetaPill(text = "Still in Beta")
                        SupportMetaPill(text = "v$appVersion · $primaryAbi")
                    }
                }

                Text(
                    text = "Crafted independently for smooth OLED playback, Telegram Cloud streaming, and zero clutter. Star the repo, report issues, or join the community to help shape what comes next.",
                    style = MaterialTheme.typography.bodySmall,
                    fontSize = 12.5.sp,
                    lineHeight = 18.sp,
                    color = SilverSecondary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
            }

            // Primary & secondary pill actions (2x2 + Share pill)
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    SupportActionPill(
                        label = "Star Repo",
                        iconVector = Icons.Rounded.Star,
                        isPrimary = true,
                        onClick = onStarClick,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("support_pill_github"),
                    )
                    SupportActionPill(
                        label = "Issues & PRs",
                        iconVector = Icons.Rounded.BugReport,
                        onClick = onIssuesClick,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("support_pill_issues"),
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    SupportActionPill(
                        label = "Telegram",
                        iconRes = R.drawable.ic_telegram,
                        onClick = onTelegramClick,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("support_pill_telegram"),
                    )
                    SupportActionPill(
                        label = "Discord RPC",
                        iconRes = NextIcons.Discord,
                        onClick = onDiscordClick,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("support_pill_discord"),
                    )
                }

                SupportActionPill(
                    label = "Share $appName",
                    iconVector = Icons.Rounded.Share,
                    onClick = onShareClick,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("support_pill_share"),
                )
            }
        }
    }
}

@Composable
private fun KryptonContributorsCard(
    contributors: List<ContributorUiModel>,
    isLoading: Boolean,
    expanded: Boolean,
    onToggleExpanded: () -> Unit,
    onRefresh: () -> Unit,
    onOpenProfile: (String) -> Unit,
) {
    val cardShape = RoundedCornerShape(CardCornerRadius)
    val previewAvatars = remember(contributors) { contributors.take(4) }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize(
                animationSpec = spring(dampingRatio = 0.85f, stiffness = 450f),
            )
            .clip(cardShape)
            .background(
                Brush.verticalGradient(colors = listOf(GlassCardTop, GlassCardBottom)),
            )
            .border(0.5.dp, GlassHairline, cardShape),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(onClick = onToggleExpanded),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (previewAvatars.isNotEmpty()) {
                    // Stacked overlapping circular avatars inspired by Mochi Music's credits row
                    Box(
                        modifier = Modifier.width((26 + (previewAvatars.size - 1) * 18).dp),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        previewAvatars.forEachIndexed { idx, contributor ->
                            AsyncImage(
                                model = contributor.avatarUrl,
                                contentDescription = contributor.login,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .offset(x = (idx * 18).dp)
                                    .size(28.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFF1F222A))
                                    .border(1.dp, Color(0xFF0C0D11), CircleShape),
                            )
                        }
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color.White.copy(alpha = 0.06f))
                            .border(0.5.dp, GlassHairline, RoundedCornerShape(10.dp)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            painter = painterResource(id = R.drawable.ic_github),
                            contentDescription = null,
                            tint = IceWhite,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(1.dp),
                ) {
                    Text(
                        text = "Contributors",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = IceWhite,
                    )
                    Text(
                        text = when {
                            isLoading && contributors.isEmpty() -> "Syncing from GitHub…"
                            contributors.isEmpty() -> "RoxyBasicNeedBot/Krypton-Player"
                            else -> "${contributors.size} builders on GitHub"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        fontSize = 11.5.sp,
                        color = SilverSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                if (isLoading) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 1.8.dp,
                        color = IceWhite,
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .size(30.dp)
                            .clip(CircleShape)
                            .clickable(onClick = onRefresh),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "Refresh contributors",
                            tint = SilverSecondary,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }

                Icon(
                    imageVector = if (expanded) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                    contentDescription = if (expanded) "Collapse" else "Expand",
                    tint = SilverMuted,
                    modifier = Modifier.size(18.dp),
                )
            }

            AnimatedVisibility(
                visible = expanded && contributors.isNotEmpty(),
                enter = fadeIn(tween(220, easing = MochyMotion.EaseOut)) +
                    expandVertically(spring(dampingRatio = 0.85f, stiffness = 450f)),
                exit = fadeOut(tween(160)) +
                    shrinkVertically(tween(200, easing = MochyMotion.EaseInOut)),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    HorizontalDivider(
                        thickness = 0.5.dp,
                        color = Color.White.copy(alpha = 0.06f),
                    )
                    contributors.take(10).forEachIndexed { idx, contributor ->
                        val rowInteraction = remember { MutableInteractionSource() }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .mochyItemPress(rowInteraction, pressedScale = 0.985f)
                                .clip(RoundedCornerShape(13.dp))
                                .background(Color.White.copy(alpha = 0.035f))
                                .border(0.5.dp, Color.White.copy(alpha = 0.06f), RoundedCornerShape(13.dp))
                                .clickable(
                                    interactionSource = rowInteraction,
                                    indication = null,
                                    onClick = { onOpenProfile(contributor.profileUrl) },
                                )
                                .padding(horizontal = 11.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            AsyncImage(
                                model = contributor.avatarUrl,
                                contentDescription = "@${contributor.login}",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(32.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFF1F222A))
                                    .border(0.5.dp, GlassHairline, CircleShape),
                            )
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(1.dp),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Text(
                                        text = "@${contributor.login}",
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.SemiBold,
                                        color = IceWhite,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    if (contributor.isLeadDev) {
                                        SupportMetaPill(text = "Lead")
                                    }
                                }
                                Text(
                                    text = "#${idx + 1} · ${contributor.contributions} ${if (contributor.contributions == 1) "commit" else "commits"}",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontSize = 10.5.sp,
                                    color = SilverMuted,
                                )
                            }
                            Icon(
                                imageVector = Icons.Rounded.OpenInBrowser,
                                contentDescription = "Open profile",
                                tint = SilverMuted,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SupportActionPill(
    label: String,
    iconVector: ImageVector? = null,
    @DrawableRes iconRes: Int = 0,
    isPrimary: Boolean = false,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    val containerColor by animateColorAsState(
        targetValue = when {
            isPrimary && isPressed -> Color(0xFFDADCE3)
            isPrimary -> IceWhite
            isPressed -> GlassPillPressedBg
            else -> GlassPillBg
        },
        animationSpec = tween(140, easing = MochyMotion.EaseOut),
        label = "support_pill_bg",
    )
    val contentColor = if (isPrimary) Color(0xFF0A0B0D) else IceWhite
    val borderColor = if (isPrimary) Color.Transparent else GlassHairline

    Surface(
        onClick = onClick,
        interactionSource = interactionSource,
        shape = RoundedCornerShape(14.dp),
        color = containerColor,
        border = if (isPrimary) null else BorderStroke(0.5.dp, borderColor),
        modifier = modifier
            .heightIn(min = 44.dp)
            .mochyItemPress(interactionSource, pressedScale = 0.965f),
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            when {
                iconRes != 0 -> Icon(
                    painter = painterResource(id = iconRes),
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier.size(16.dp),
                )
                iconVector != null -> Icon(
                    imageVector = iconVector,
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier.size(16.dp),
                )
            }
            Spacer(modifier = Modifier.width(7.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = contentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun SupportMetaPill(
    text: String,
    highlighted: Boolean = false,
) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = if (highlighted) Color.White.copy(alpha = 0.12f) else Color.White.copy(alpha = 0.05f),
        border = BorderStroke(
            width = 0.5.dp,
            color = if (highlighted) Color.White.copy(alpha = 0.20f) else Color.White.copy(alpha = 0.08f),
        ),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (highlighted) IceWhite else SilverSecondary,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
        )
    }
}

private fun shareKryptonPlayer(
    context: Context,
    appName: String,
    appVersion: String,
) {
    val shareText = "Check out $appName (v$appVersion) — an open-source OLED video player with Telegram Cloud streaming, libmpv playback, and Discord Rich Presence:\n$KRYPTON_GITHUB_URL"
    val sendIntent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_SUBJECT, appName)
        putExtra(Intent.EXTRA_TEXT, shareText)
    }
    runCatching {
        context.startActivity(
            Intent.createChooser(sendIntent, "Share $appName").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            },
        )
    }.onFailure {
        Toast.makeText(context, context.getString(R.string.error_opening_link), Toast.LENGTH_SHORT).show()
    }
}
