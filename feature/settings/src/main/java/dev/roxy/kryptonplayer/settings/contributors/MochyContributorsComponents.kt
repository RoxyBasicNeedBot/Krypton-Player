/*
 * Lead Developer, Cool Contributors & Upstream Credits sheet components adapted from
 * Mochy Music v10.4.0 (commit 5812043e), GPL-3.0:
 *   https://github.com/realidkroo/Mochy-Music
 *   - ui/screens/update/AboutSheet.kt (SectionHeader, PersonRow, ArrowBadge, GithubAvatar,
 *     grouped RoundedCornerShape(24.dp) MenuRowSurface cards)
 *
 * Licensed under the GNU General Public License v3.0 (GPL-3.0).
 */
package dev.roxy.kryptonplayer.settings.contributors

import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.airbnb.lottie.compose.LottieConstants
import dev.roxy.kryptonplayer.core.ui.R
import dev.roxy.kryptonplayer.core.ui.components.LottieStickerImage
import dev.roxy.kryptonplayer.core.ui.components.mochyItemPress
import dev.roxy.kryptonplayer.settings.screens.about.KryptonUpstreamCredits
import dev.roxy.kryptonplayer.settings.screens.about.githubAvatarUrl

// Matches Mochy Music v10.4.0 MenuRowSurface (#161619) over pure AMOLED canvas (#000000).
internal val MochyAboutMenuRowSurface = Color(0xFF161619)

internal fun formatContributorCommitCount(count: Int): String =
    when {
        count <= 0 -> "Contributor"
        count == 1 -> "1 commit"
        else -> "$count commits"
    }

internal fun formatContributorsStatusSubtitle(
    snapshot: ContributorsSnapshot,
    isLoading: Boolean,
    nowMs: Long = System.currentTimeMillis(),
): String {
    if (isLoading) return "Refreshing from GitHub…"
    val total = snapshot.contributors.size
    val totalSuffix = when {
        total <= 0 -> ""
        total == 1 -> " · 1 contributor"
        else -> " · $total contributors"
    }
    return when {
        snapshot.source == ContributorsSource.FALLBACK ->
            snapshot.errorMessage ?: "Offline · tap refresh to retry"
        snapshot.source == ContributorsSource.CACHED && !snapshot.errorMessage.isNullOrBlank() ->
            "Cached · ${snapshot.errorMessage}"
        snapshot.lastUpdatedAtMs > 0L -> {
            val ageMs = (nowMs - snapshot.lastUpdatedAtMs).coerceAtLeast(0L)
            val ageLabel = when {
                ageMs < 60_000L -> "Updated just now"
                ageMs < 3_600_000L -> "Updated ${ageMs / 60_000L}m ago"
                ageMs < 86_400_000L -> "Updated ${ageMs / 3_600_000L}h ago"
                else -> "Updated ${ageMs / 86_400_000L}d ago"
            }
            "$ageLabel$totalSuffix"
        }
        else -> "RoxyBasicNeedBot/Krypton-Player$totalSuffix"
    }
}

@Composable
internal fun MochyAboutSectionHeader(
    title: String,
    modifier: Modifier = Modifier,
) {
    Text(
        text = title,
        fontSize = 15.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.3).sp,
        color = Color.White.copy(alpha = 0.55f),
        modifier = modifier.padding(horizontal = 4.dp),
    )
}

@Composable
internal fun MochyAboutGroupedCard(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(MochyAboutMenuRowSurface)
            .padding(vertical = 6.dp),
    ) {
        content()
    }
}

@Composable
internal fun MochyAboutPersonRow(
    name: String,
    subtitle: String?,
    avatarUrl: String,
    showArrow: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    @DrawableRes fallbackRes: Int? = null,
    verifiedBadge: Boolean = false,
) {
    val interaction = remember { MutableInteractionSource() }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .mochyItemPress(interaction, pressedScale = 0.98f)
            .fillMaxWidth()
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = 16.dp, vertical = 10.dp),
    ) {
        MochyAboutGithubAvatar(
            name = name,
            url = avatarUrl,
            size = 44.dp,
            fallbackRes = fallbackRes,
        )
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = name,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.4).sp,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (verifiedBadge) {
                    LottieStickerImage(
                        resId = R.raw.anim_verified_badge,
                        size = 15.dp,
                        iterations = LottieConstants.IterateForever,
                        speed = 0.85f,
                        contentDescription = "Verified",
                    )
                }
            }
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    letterSpacing = (-0.2).sp,
                    color = Color.White.copy(alpha = 0.65f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (showArrow) {
            Spacer(Modifier.width(10.dp))
            MochyAboutArrowBadge()
        }
    }
}

@Composable
internal fun MochyAboutArrowBadge() {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(20.dp)
            .clip(CircleShape)
            .background(Color.White.copy(alpha = 0.16f)),
    ) {
        Icon(
            imageVector = Icons.Rounded.ChevronRight,
            contentDescription = null,
            tint = Color.White.copy(alpha = 0.85f),
            modifier = Modifier.size(13.dp),
        )
    }
}

@Composable
internal fun MochyAboutGithubAvatar(
    name: String,
    url: String,
    size: Dp,
    modifier: Modifier = Modifier,
    @DrawableRes fallbackRes: Int? = null,
) {
    val context = LocalContext.current
    val initial = name.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "?"
    val request = remember(url, context) {
        ImageRequest.Builder(context)
            .data(url)
            .crossfade(true)
            .build()
    }
    val fallback = fallbackRes?.let { painterResource(it) }
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(Color(0xFF2B2D35)),
    ) {
        Text(
            text = initial,
            fontSize = (size.value * 0.38f).sp,
            fontWeight = FontWeight.Bold,
            color = Color.White.copy(alpha = 0.78f),
        )
        AsyncImage(
            model = request,
            contentDescription = name,
            placeholder = fallback,
            error = fallback,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
    }
}

/**
 * Shared Mochi v10.4.0 `AboutSheet` style contributors bottom sheet body:
 * separates "Meet the lead dev", "Cool contributors", and "We wouldn't exist without"
 * into clean rounded grouped cards with direct GitHub profile links and live refresh status.
 */
@Composable
internal fun MochyContributorsSheetBody(
    developerName: String,
    snapshot: ContributorsSnapshot,
    isLoading: Boolean,
    onRefresh: () -> Unit,
    onOpenUrl: (String) -> Unit,
    onClose: () -> Unit,
    refreshTestTag: String,
    contributorTagPrefix: String,
    secondaryActionLabel: String? = null,
    onSecondaryAction: (() -> Unit)? = null,
    includeCreditsSection: Boolean = true,
) {
    val contributors = snapshot.contributors
    val leadContributor = remember(contributors) {
        contributors.firstOrNull { it.isLeadDev }
            ?: ContributorUiModel(
                login = GitHubContributorsRepository.LEAD_DEV_LOGIN,
                avatarUrl = githubAvatarUrl(GitHubContributorsRepository.LEAD_DEV_LOGIN),
                profileUrl = "https://github.com/${GitHubContributorsRepository.LEAD_DEV_LOGIN}",
                contributions = 0,
                isLeadDev = true,
            )
    }
    val otherContributors = remember(contributors, leadContributor) {
        contributors
            .filterNot { it.login.equals(leadContributor.login, ignoreCase = true) }
            .sortedByDescending { it.contributions }
    }
    val statusSubtitle = formatContributorsStatusSubtitle(snapshot = snapshot, isLoading = isLoading)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .fillMaxHeight(0.86f)
            .navigationBarsPadding()
            .padding(horizontal = 20.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 6.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Contributors",
                    fontSize = 30.sp,
                    lineHeight = 34.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-1.1).sp,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = statusSubtitle,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    letterSpacing = (-0.2).sp,
                    color = Color.White.copy(alpha = 0.58f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            IconButton(
                onClick = onRefresh,
                enabled = !isLoading,
                modifier = Modifier.testTag(refreshTestTag),
            ) {
                if (isLoading) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = Color.White,
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = "Refresh contributors",
                        tint = Color.White.copy(alpha = 0.85f),
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            contentPadding = PaddingValues(bottom = 14.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            // 1. Meet the lead dev (Mochi v10.4.0 AboutSheet section)
            item(key = "mochy_lead_dev_section") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    MochyAboutSectionHeader(title = "Meet the lead dev")
                    MochyAboutGroupedCard {
                        val leadCommits = if (leadContributor.contributions > 0) {
                            " · ${formatContributorCommitCount(leadContributor.contributions)}"
                        } else {
                            ""
                        }
                        MochyAboutPersonRow(
                            name = developerName,
                            subtitle = "@${leadContributor.login}$leadCommits",
                            avatarUrl = leadContributor.avatarUrl,
                            fallbackRes = R.drawable.dev_profile,
                            verifiedBadge = true,
                            showArrow = true,
                            onClick = { onOpenUrl(leadContributor.profileUrl) },
                            modifier = Modifier.testTag("${contributorTagPrefix}_${leadContributor.login}"),
                        )
                    }
                }
            }

            // 2. Cool contributors (Mochi v10.4.0 AboutSheet section)
            item(key = "mochy_cool_contributors_section") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    MochyAboutSectionHeader(title = "Cool contributors")
                    MochyAboutGroupedCard {
                        when {
                            isLoading && otherContributors.isEmpty() -> {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 14.dp),
                                ) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        strokeWidth = 2.dp,
                                        color = Color.White,
                                    )
                                    Text(
                                        text = "Checking GitHub for contributors…",
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = Color.White.copy(alpha = 0.65f),
                                    )
                                }
                            }
                            otherContributors.isNotEmpty() -> {
                                otherContributors.forEach { contributor ->
                                    MochyAboutPersonRow(
                                        name = contributor.login,
                                        subtitle = formatContributorCommitCount(contributor.contributions),
                                        avatarUrl = contributor.avatarUrl,
                                        showArrow = false,
                                        onClick = { onOpenUrl(contributor.profileUrl) },
                                        modifier = Modifier.testTag("${contributorTagPrefix}_${contributor.login}"),
                                    )
                                }
                            }
                            // If only the lead dev exists on GitHub, show a helpful retryable note.
                            else -> {
                                val emptyInteraction = remember { MutableInteractionSource() }
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable(
                                            interactionSource = emptyInteraction,
                                            indication = null,
                                            onClick = onRefresh,
                                        )
                                        .padding(horizontal = 16.dp, vertical = 14.dp),
                                ) {
                                    Text(
                                        text = snapshot.errorMessage
                                            ?: "No other contributors loaded yet. Tap to retry.",
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = Color.White.copy(alpha = 0.65f),
                                        modifier = Modifier.weight(1f),
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = "Retry",
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 3. We wouldn't exist without (Mochi v10.4.0 BaseCredits section)
            if (includeCreditsSection) {
                item(key = "mochy_credits_section") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        MochyAboutSectionHeader(title = "We wouldn't exist without")
                        MochyAboutGroupedCard {
                            KryptonUpstreamCredits.forEach { credit ->
                                MochyAboutPersonRow(
                                    name = credit.name,
                                    subtitle = credit.subtitle,
                                    avatarUrl = githubAvatarUrl(credit.githubUser),
                                    showArrow = false,
                                    onClick = { onOpenUrl(credit.url) },
                                )
                            }
                        }
                    }
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 6.dp, bottom = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (!secondaryActionLabel.isNullOrBlank() && onSecondaryAction != null) {
                OutlinedButton(
                    onClick = onSecondaryAction,
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(0.75.dp, Color.White.copy(alpha = 0.22f)),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                    modifier = Modifier
                        .weight(1f)
                        .height(46.dp),
                ) {
                    Text(
                        text = secondaryActionLabel,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Button(
                onClick = onClose,
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color.White,
                    contentColor = Color.Black,
                ),
                modifier = Modifier
                    .weight(1f)
                    .height(46.dp),
            ) {
                Text(text = "Done", fontWeight = FontWeight.Bold)
            }
        }
    }
}
