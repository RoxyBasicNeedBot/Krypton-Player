/*
 * Open-Source Libraries & Upstream Attribution screen for Krypton Player.
 *
 * Editorial frosted-glass license layout and filter chips adapted from
 * Mochy Music v10.4.0 (commit 5812043e), GPL-3.0:
 *   https://github.com/realidkroo/Mochy-Music
 *   - ui/screens/update/AboutSheet.kt (LicenseCard & attribution hierarchy)
 *   - ui/screens/settings/devspace/DevRepoCards.kt (FilterChips)
 *
 * Licensed under the GNU General Public License v3.0 (GPL-3.0).
 */
package dev.roxy.kryptonplayer.settings.screens.about

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.OpenInBrowser
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mikepenz.aboutlibraries.Libs
import com.mikepenz.aboutlibraries.util.withContext
import dev.roxy.kryptonplayer.core.ui.R
import dev.roxy.kryptonplayer.core.ui.components.MochiSectionLabel
import dev.roxy.kryptonplayer.core.ui.components.MochiSettingsCard
import dev.roxy.kryptonplayer.core.ui.components.MochiSettingsColors
import dev.roxy.kryptonplayer.core.ui.components.MochyMotion
import dev.roxy.kryptonplayer.core.ui.components.MochyScrollBlurHeader
import dev.roxy.kryptonplayer.core.ui.components.mochyItemPress
import dev.roxy.kryptonplayer.core.ui.components.mochyScrollFadeEdge
import dev.roxy.kryptonplayer.core.ui.liquidglass.layerBackdrop
import dev.roxy.kryptonplayer.core.ui.liquidglass.rememberBackdrop

private enum class LicenseFilter(val label: String) {
    All("All"),
    Apache("Apache-2.0"),
    Mit("MIT"),
    Gpl("GPL"),
    Bsd("BSD"),
    Other("Other"),
    ;

    fun matches(licenseNames: List<String>): Boolean {
        if (this == All) return true
        val lower = licenseNames.map { it.lowercase() }
        return when (this) {
            All -> true
            Apache -> lower.any { "apache" in it }
            Mit -> lower.any { "mit" in it }
            Gpl -> lower.any { "gpl" in it }
            Bsd -> lower.any { "bsd" in it }
            Other -> lower.isEmpty() || lower.none { name ->
                "apache" in name || "mit" in name || "gpl" in name || "bsd" in name
            }
        }
    }
}

@Immutable
private data class LibraryRowUiModel(
    val uniqueId: String,
    val name: String,
    val version: String?,
    val author: String,
    val licenseNames: List<String>,
    val website: String?,
)

@Composable
fun LibrariesScreen(
    onNavigateUp: () -> Unit,
) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val listState = rememberLazyListState()
    val backdrop = rememberBackdrop(MochiSettingsColors.Canvas)

    var searchQuery by rememberSaveable { mutableStateOf("") }
    var selectedFilter by rememberSaveable { mutableStateOf(LicenseFilter.All) }

    val scrollFraction by remember {
        derivedStateOf {
            if (listState.firstVisibleItemIndex > 0) {
                1f
            } else {
                (listState.firstVisibleItemScrollOffset / 100f).coerceIn(0f, 1f)
            }
        }
    }

    val allLibraries = remember(context) {
        val libs = Libs.Builder().withContext(context).build()
        libs.libraries.map { library ->
            val author = library.developers.takeIf { it.isNotEmpty() }
                ?.mapNotNull { it.name }
                ?.joinToString(", ")
                ?.takeIf { it.isNotBlank() }
                ?: library.organization?.name
                ?: ""
            LibraryRowUiModel(
                uniqueId = library.uniqueId,
                name = library.name,
                version = library.artifactVersion,
                author = author,
                licenseNames = library.licenses.map { it.name },
                website = library.website?.takeIf { it.isNotBlank() },
            )
        }
    }

    val filterCounts = remember(allLibraries) {
        LicenseFilter.entries.associateWith { filter ->
            allLibraries.count { filter.matches(it.licenseNames) }
        }
    }

    val filteredLibraries = remember(allLibraries, searchQuery, selectedFilter) {
        val q = searchQuery.trim().lowercase()
        allLibraries.filter { entry ->
            val matchesLicense = selectedFilter.matches(entry.licenseNames)
            val matchesQuery = q.isEmpty() ||
                entry.name.lowercase().contains(q) ||
                entry.author.lowercase().contains(q) ||
                entry.licenseNames.any { it.lowercase().contains(q) }
            matchesLicense && matchesQuery
        }
    }

    Scaffold(
        containerColor = MochiSettingsColors.Canvas,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
    ) { _ ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MochiSettingsColors.Canvas),
        ) {
            // Sibling 1: scrollable content captured into backdrop (never self-sampled)
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .layerBackdrop(backdrop)
                    .background(MochiSettingsColors.Canvas),
                contentAlignment = Alignment.TopCenter,
            ) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxSize()
                        .widthIn(max = 640.dp)
                        .mochyScrollFadeEdge(topFadeHeight = 16.dp, bottomFadeHeight = 36.dp),
                    contentPadding = PaddingValues(
                        start = 18.dp,
                        end = 18.dp,
                        top = 74.dp,
                        bottom = 48.dp,
                    ),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    item(key = "libraries_status_spacer") {
                        Spacer(modifier = Modifier.statusBarsPadding())
                    }

                    // Featured upstream attribution (Mochy Music GPL-3.0, Next Player, mpv-android, mpvRx, FFmpeg, libass)
                    item(key = "libraries_upstream_attribution") {
                        Column(
                            modifier = Modifier.mochyStaggeredEntrance(index = 0),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            MochiSectionLabel(text = "Core Projects & Inspiration")
                            UpstreamAttributionBanner(
                                onOpenUrl = { url -> uriHandler.openUriOrToast(url, context) },
                            )
                        }
                    }

                    // Search bar + Mochi DevRepoCards-style license filter pills
                    item(key = "libraries_controls") {
                        Column(
                            modifier = Modifier
                                .padding(top = 8.dp)
                                .mochyStaggeredEntrance(index = 1),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            MochiSectionLabel(
                                text = "Third-Party Dependencies (${filteredLibraries.size})",
                            )
                            LibrarySearchBar(
                                query = searchQuery,
                                onQueryChange = { searchQuery = it },
                                onClear = { searchQuery = "" },
                            )
                            LibraryFilterChips(
                                selected = selectedFilter,
                                countOf = { filterCounts[it] ?: 0 },
                                onSelect = { selectedFilter = it },
                            )
                        }
                    }

                    if (filteredLibraries.isEmpty()) {
                        item(key = "libraries_empty") {
                            MochiSettingsCard(
                                modifier = Modifier.padding(top = 8.dp),
                                containerColor = MochiSettingsColors.Card,
                                borderColor = MochiSettingsColors.Border,
                                cornerRadius = 20.dp,
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 20.dp, vertical = 28.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Text(
                                        text = "No matching libraries",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MochiSettingsColors.TextPrimary,
                                    )
                                    Text(
                                        text = "Try clearing your search or choosing another license filter.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MochiSettingsColors.TextSecondary,
                                    )
                                }
                            }
                        }
                    } else {
                        itemsIndexed(
                            items = filteredLibraries,
                            key = { _, library -> library.uniqueId },
                        ) { index, library ->
                            val websiteUrl = library.website
                            LibraryItemCard(
                                name = library.name,
                                version = library.version,
                                author = library.author,
                                licenseNames = library.licenseNames,
                                hasWebsite = websiteUrl != null,
                                modifier = if (index < 6) {
                                    Modifier.mochyStaggeredEntrance(index = index + 2, stepDelayMs = 28L)
                                } else {
                                    Modifier
                                },
                                onClick = {
                                    if (websiteUrl != null) {
                                        uriHandler.openUriOrToast(uri = websiteUrl, context = context)
                                    }
                                },
                            )
                        }
                    }

                    item(key = "libraries_nav_spacer") {
                        Spacer(modifier = Modifier.navigationBarsPadding())
                    }
                }
            }

            // Sibling 2: collapsing frosted blur header sampling backdrop
            MochyScrollBlurHeader(
                scrollFraction = scrollFraction,
                backdrop = backdrop,
                tintColor = MochiSettingsColors.Canvas,
                modifier = Modifier.align(Alignment.TopCenter),
            ) {
                val easedScroll = MochyMotion.EaseOut.transform(scrollFraction)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 640.dp)
                        .align(Alignment.Center)
                        .height(64.dp)
                        .padding(horizontal = 18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Surface(
                        shape = CircleShape,
                        color = MochiSettingsColors.CardElevated.copy(alpha = 0.92f),
                        border = BorderStroke(0.75.dp, MochiSettingsColors.Border),
                    ) {
                        IconButton(
                            onClick = onNavigateUp,
                            modifier = Modifier.testTag("libraries_back_button"),
                        ) {
                            Icon(
                                painter = painterResource(id = R.drawable.mochy_arrow_back_ios),
                                contentDescription = stringResource(id = R.string.navigate_up),
                                tint = MochiSettingsColors.TextPrimary,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }

                    Text(
                        text = stringResource(id = R.string.libraries),
                        fontSize = (24f - 4f * easedScroll).sp,
                        fontWeight = FontWeight.Bold,
                        color = MochiSettingsColors.TextPrimary,
                        letterSpacing = (-0.4f + 0.15f * easedScroll).sp,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )

                    Surface(
                        shape = CircleShape,
                        color = MochiSettingsColors.Row,
                        border = BorderStroke(0.6.dp, MochiSettingsColors.BorderSubtle),
                    ) {
                        Text(
                            text = "${allLibraries.size}",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MochiSettingsColors.TextSecondary,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun UpstreamAttributionBanner(
    onOpenUrl: (String) -> Unit,
) {
    MochiSettingsCard(
        containerColor = MochiSettingsColors.Card,
        borderColor = MochiSettingsColors.Border,
        cornerRadius = 22.dp,
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            KryptonUpstreamCredits.forEachIndexed { index, credit ->
                val interaction = remember { MutableInteractionSource() }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .mochyItemPress(interaction, pressedScale = 0.985f)
                        .clickable(
                            interactionSource = interaction,
                            indication = null,
                            onClick = { onOpenUrl(credit.url) },
                        )
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    MochyPersonAvatar(
                        name = credit.name,
                        avatarUrl = githubAvatarUrl(credit.githubUser),
                        size = 38.dp,
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                text = credit.name,
                                fontSize = 14.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = MochiSettingsColors.TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = MochiSettingsColors.IconBadge,
                                border = BorderStroke(0.6.dp, MochiSettingsColors.BorderSubtle),
                            ) {
                                Text(
                                    text = credit.licenseTag,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MochiSettingsColors.TextSecondary,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                )
                            }
                        }
                        Text(
                            text = credit.subtitle,
                            fontSize = 11.5.sp,
                            color = MochiSettingsColors.TextSecondary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Icon(
                        imageVector = Icons.Rounded.OpenInBrowser,
                        contentDescription = null,
                        tint = MochiSettingsColors.TextMuted,
                        modifier = Modifier.size(15.dp),
                    )
                }
                if (index < KryptonUpstreamCredits.lastIndex) {
                    HorizontalDivider(
                        modifier = Modifier.padding(start = 64.dp, end = 14.dp),
                        thickness = 0.6.dp,
                        color = MochiSettingsColors.Divider,
                    )
                }
            }
        }
    }
}

@Composable
private fun LibrarySearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    onClear: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .height(46.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(MochiSettingsColors.Card)
            .border(0.75.dp, MochiSettingsColors.Border, RoundedCornerShape(16.dp))
            .padding(horizontal = 14.dp),
    ) {
        Icon(
            imageVector = Icons.Rounded.Search,
            contentDescription = null,
            tint = MochiSettingsColors.TextMuted,
            modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.width(10.dp))
        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (query.isEmpty()) {
                Text(
                    text = "Search libraries, authors or licenses…",
                    fontSize = 14.sp,
                    color = MochiSettingsColors.TextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                cursorBrush = SolidColor(MochiSettingsColors.AccentWhite),
                textStyle = TextStyle(
                    color = MochiSettingsColors.TextPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("libraries_search_input"),
            )
        }
        if (query.isNotEmpty()) {
            IconButton(
                onClick = onClear,
                modifier = Modifier.size(28.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "Clear search",
                    tint = MochiSettingsColors.TextSecondary,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}

@Composable
private fun LibraryFilterChips(
    selected: LicenseFilter,
    countOf: (LicenseFilter) -> Int,
    onSelect: (LicenseFilter) -> Unit,
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
    ) {
        LicenseFilter.entries.forEach { filter ->
            val isSelected = filter == selected
            val count = countOf(filter)
            if (filter != LicenseFilter.All && count == 0) return@forEach
            val interaction = remember { MutableInteractionSource() }
            Text(
                text = if (count > 0) "${filter.label} $count" else filter.label,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = (-0.2).sp,
                color = if (isSelected) MochiSettingsColors.Canvas else MochiSettingsColors.TextPrimary,
                maxLines = 1,
                modifier = Modifier
                    .mochyItemPress(interaction, pressedScale = 0.94f)
                    .clip(CircleShape)
                    .background(if (isSelected) MochiSettingsColors.AccentWhite else MochiSettingsColors.Row)
                    .border(
                        width = 0.6.dp,
                        color = if (isSelected) Color.Transparent else MochiSettingsColors.BorderSubtle,
                        shape = CircleShape,
                    )
                    .clickable(interactionSource = interaction, indication = null) { onSelect(filter) }
                    .padding(horizontal = 13.dp, vertical = 7.dp),
            )
        }
    }
}

/**
 * Cold matte obsidian card presenting a third-party open-source library entry and its licenses.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LibraryItemCard(
    name: String,
    version: String?,
    author: String,
    licenseNames: List<String>,
    hasWebsite: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interaction = remember { MutableInteractionSource() }
    MochiSettingsCard(
        modifier = if (hasWebsite) {
            modifier.mochyItemPress(interaction, pressedScale = 0.985f)
        } else {
            modifier
        },
        containerColor = MochiSettingsColors.Card,
        borderColor = MochiSettingsColors.Border,
        cornerRadius = 18.dp,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(
                    enabled = hasWebsite,
                    interactionSource = interaction,
                    indication = null,
                    onClick = onClick,
                )
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = name,
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                        ),
                        color = MochiSettingsColors.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    version?.takeIf { it.isNotBlank() }?.let { artifactVersion ->
                        Surface(
                            shape = RoundedCornerShape(7.dp),
                            color = MochiSettingsColors.Row,
                            border = BorderStroke(0.6.dp, MochiSettingsColors.BorderSubtle),
                        ) {
                            Text(
                                text = artifactVersion,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Medium,
                                ),
                                color = MochiSettingsColors.TextSecondary,
                                maxLines = 1,
                            )
                        }
                    }
                }

                if (author.isNotBlank()) {
                    Text(
                        text = author,
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp),
                        color = MochiSettingsColors.TextSecondary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                if (licenseNames.isNotEmpty()) {
                    FlowRow(
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.padding(top = 2.dp),
                    ) {
                        licenseNames.forEach { licenseName ->
                            Surface(
                                shape = RoundedCornerShape(7.dp),
                                color = MochiSettingsColors.IconBadge,
                                border = BorderStroke(0.6.dp, MochiSettingsColors.BorderSubtle),
                            ) {
                                Text(
                                    text = licenseName,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontSize = 10.5.sp,
                                        fontWeight = FontWeight.Medium,
                                    ),
                                    color = MochiSettingsColors.TextSecondary,
                                )
                            }
                        }
                    }
                }
            }

            if (hasWebsite) {
                MochyArrowBadge()
            }
        }
    }
}
