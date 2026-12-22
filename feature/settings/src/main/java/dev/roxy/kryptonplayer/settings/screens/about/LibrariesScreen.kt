/*
 * Open-Source Libraries & Upstream Attribution screen for Krypton Player.
 *
 * Monochrome obsidian collapsing-header layout, live warping search pill,
 * grouped cards, and license dialog adapted from Mochy Music v10.4.0
 * (commit 5812043e), GPL-3.0:
 *   https://github.com/realidkroo/Mochy-Music
 *   - ui/screens/update/AboutSheet.kt (LicenseCard & attribution hierarchy)
 *   - ui/component/SubSettingsScaffold.kt (collapsing header & warping search pill)
 *   - ui/screens/settings/devspace/DevRepoCards.kt (FilterChips)
 *
 * Licensed under the GNU General Public License v3.0 (GPL-3.0).
 */
package dev.roxy.kryptonplayer.settings.screens.about

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mikepenz.aboutlibraries.Libs
import com.mikepenz.aboutlibraries.util.withContext
import dev.roxy.kryptonplayer.core.ui.R
import dev.roxy.kryptonplayer.core.ui.components.HapticCue
import dev.roxy.kryptonplayer.core.ui.components.LocalMochyHaptics
import dev.roxy.kryptonplayer.core.ui.components.mochyItemPress
import dev.roxy.kryptonplayer.core.ui.theme.JioHotstarFontFamily
import dev.roxy.kryptonplayer.feature.settings.R as SettingsR
import dev.roxy.kryptonplayer.settings.composables.settings.MochySubColors
import dev.roxy.kryptonplayer.settings.composables.settings.MochySubSearchBar
import dev.roxy.kryptonplayer.settings.composables.settings.MochySubSettingsScaffold

private val GroupedCardShape = RoundedCornerShape(28.dp)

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
    val haptics = LocalMochyHaptics.current

    var searchQuery by rememberSaveable { mutableStateOf("") }
    var selectedFilter by rememberSaveable { mutableStateOf(LicenseFilter.All) }
    var selectedLibrary by remember { mutableStateOf<LibraryRowUiModel?>(null) }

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

    selectedLibrary?.let { library ->
        LibraryDetailDialog(
            library = library,
            onOpenWebsite = library.website?.let { url ->
                {
                    selectedLibrary = null
                    uriHandler.openUriOrToast(uri = url, context = context)
                }
            },
            onDismiss = { selectedLibrary = null },
        )
    }

    MochySubSettingsScaffold(
        title = stringResource(id = R.string.libraries),
        onBack = onNavigateUp,
        searchBar = {
            MochySubSearchBar(
                query = searchQuery,
                onQueryChange = { searchQuery = it },
                placeholder = "Search libraries, authors or licenses…",
                modifier = Modifier.testTag("libraries_search_input"),
            )
        },
    ) {
        // Core upstream attribution card (single canonical GPL-3.0 list via KryptonUpstreamCredits)
        LibrariesSectionTitle(text = "Core Projects & Inspiration")
        UpstreamAttributionCard(
            onOpenUrl = { url -> uriHandler.openUriOrToast(url, context) },
        )

        Spacer(modifier = Modifier.height(18.dp))

        // License filter pills & third-party catalog header
        LibrariesSectionTitle(
            text = "Third-Party Dependencies (${filteredLibraries.size})",
        )
        LibraryFilterChips(
            selected = selectedFilter,
            countOf = { filterCounts[it] ?: 0 },
            onSelect = {
                haptics.play(HapticCue.TICK)
                selectedFilter = it
            },
        )
        Spacer(modifier = Modifier.height(12.dp))

        if (filteredLibraries.isEmpty()) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = GroupedCardShape,
                colors = CardDefaults.cardColors(containerColor = MochySubColors.GroupCard),
                elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 22.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    MochyLibraryIconCircle(iconRes = SettingsR.drawable.mochy10_info)
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "No matching libraries",
                            fontFamily = JioHotstarFontFamily,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Medium,
                            color = MochySubColors.Ink,
                        )
                        Text(
                            text = "Try clearing your search or choosing another license filter.",
                            fontFamily = JioHotstarFontFamily,
                            fontSize = 12.sp,
                            color = MochySubColors.Muted,
                        )
                    }
                }
            }
        } else {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = GroupedCardShape,
                colors = CardDefaults.cardColors(containerColor = MochySubColors.GroupCard),
                elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
            ) {
                Column(modifier = Modifier.padding(vertical = 6.dp)) {
                    filteredLibraries.forEachIndexed { index, library ->
                        key(library.uniqueId) {
                            LibraryItemRow(
                                library = library,
                                onClick = {
                                    haptics.play(HapticCue.TAP)
                                    selectedLibrary = library
                                },
                            )
                            if (index < filteredLibraries.lastIndex) {
                                HorizontalDivider(
                                    modifier = Modifier.padding(start = 66.dp, end = 20.dp),
                                    thickness = 0.5.dp,
                                    color = Color.White.copy(alpha = 0.06f),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LibrariesSectionTitle(text: String) {
    Text(
        text = text,
        fontFamily = JioHotstarFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 15.sp,
        color = Color.White,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(start = 4.dp, bottom = 10.dp),
    )
}

@Composable
private fun MochyLibraryIconCircle(
    @DrawableRes iconRes: Int,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .size(32.dp)
            .clip(CircleShape)
            .background(MochySubColors.IconCircle),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(id = iconRes),
            contentDescription = null,
            tint = MochySubColors.IconInk,
            modifier = Modifier.size(16.dp),
        )
    }
}

@Composable
private fun UpstreamAttributionCard(
    onOpenUrl: (String) -> Unit,
) {
    val haptics = LocalMochyHaptics.current
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = GroupedCardShape,
        colors = CardDefaults.cardColors(containerColor = MochySubColors.GroupCard),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
    ) {
        Column(modifier = Modifier.padding(vertical = 6.dp)) {
            KryptonUpstreamCredits.forEachIndexed { index, credit ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 58.dp)
                        .clickable {
                            haptics.play(HapticCue.TAP)
                            onOpenUrl(credit.url)
                        }
                        .padding(horizontal = 20.dp, vertical = 13.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    MochyLibraryIconCircle(iconRes = SettingsR.drawable.mochy10_link)
                    Spacer(modifier = Modifier.width(14.dp))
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
                                fontFamily = JioHotstarFontFamily,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Medium,
                                color = MochySubColors.Ink,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                            Surface(
                                shape = CircleShape,
                                color = MochySubColors.BackCircle,
                            ) {
                                Text(
                                    text = credit.licenseTag,
                                    fontFamily = JioHotstarFontFamily,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MochySubColors.Muted,
                                    maxLines = 1,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                )
                            }
                        }
                        Text(
                            text = credit.subtitle,
                            fontFamily = JioHotstarFontFamily,
                            fontSize = 12.sp,
                            color = MochySubColors.Muted,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Icon(
                        painter = painterResource(id = SettingsR.drawable.mochy10_navigate_next),
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.5f),
                        modifier = Modifier.size(20.dp),
                    )
                }
                if (index < KryptonUpstreamCredits.lastIndex) {
                    HorizontalDivider(
                        modifier = Modifier.padding(start = 66.dp, end = 20.dp),
                        thickness = 0.5.dp,
                        color = Color.White.copy(alpha = 0.06f),
                    )
                }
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
                fontFamily = JioHotstarFontFamily,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = (-0.2).sp,
                color = if (isSelected) Color.Black else Color.White.copy(alpha = 0.88f),
                maxLines = 1,
                modifier = Modifier
                    .mochyItemPress(interaction, pressedScale = 0.94f)
                    .clip(CircleShape)
                    .background(if (isSelected) Color.White else MochySubColors.GroupCard)
                    .clickable(interactionSource = interaction, indication = null) { onSelect(filter) }
                    .padding(horizontal = 14.dp, vertical = 7.dp),
            )
        }
    }
}

@Composable
private fun LibraryItemRow(
    library: LibraryRowUiModel,
    onClick: () -> Unit,
) {
    val iconRes = when {
        library.licenseNames.isNotEmpty() -> SettingsR.drawable.mochy10_license
        library.website != null -> SettingsR.drawable.mochy10_link
        else -> SettingsR.drawable.mochy10_info
    }
    val subtitle = remember(library.author, library.licenseNames) {
        buildList {
            if (library.author.isNotBlank()) add(library.author)
            if (library.licenseNames.isNotEmpty()) add(library.licenseNames.joinToString(" · "))
        }.joinToString(" — ")
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 58.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MochyLibraryIconCircle(iconRes = iconRes)
        Spacer(modifier = Modifier.width(14.dp))
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = library.name,
                    fontFamily = JioHotstarFontFamily,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    color = MochySubColors.Ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                library.version?.takeIf { it.isNotBlank() }?.let { artifactVersion ->
                    Surface(
                        shape = CircleShape,
                        color = MochySubColors.BackCircle,
                    ) {
                        Text(
                            text = artifactVersion,
                            fontFamily = JioHotstarFontFamily,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Medium,
                            color = MochySubColors.Muted,
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                        )
                    }
                }
            }
            if (subtitle.isNotBlank()) {
                Text(
                    text = subtitle,
                    fontFamily = JioHotstarFontFamily,
                    fontSize = 12.sp,
                    color = MochySubColors.Muted,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(modifier = Modifier.width(8.dp))
        Icon(
            painter = painterResource(
                id = if (library.website != null) {
                    SettingsR.drawable.mochy10_navigate_next
                } else {
                    SettingsR.drawable.mochy10_info
                },
            ),
            contentDescription = null,
            tint = Color.White.copy(alpha = if (library.website != null) 0.5f else 0.35f),
            modifier = Modifier.size(if (library.website != null) 20.dp else 16.dp),
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LibraryDetailDialog(
    library: LibraryRowUiModel,
    onOpenWebsite: (() -> Unit)?,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = GroupedCardShape,
        containerColor = MochySubColors.GroupCard,
        icon = {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(MochySubColors.IconCircle),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(
                        id = if (library.licenseNames.isNotEmpty()) {
                            SettingsR.drawable.mochy10_license
                        } else {
                            SettingsR.drawable.mochy10_info
                        },
                    ),
                    contentDescription = null,
                    tint = MochySubColors.IconInk,
                    modifier = Modifier.size(22.dp),
                )
            }
        },
        title = {
            Text(
                text = library.name,
                fontFamily = JioHotstarFontFamily,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = Color.White,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (!library.version.isNullOrBlank()) {
                    Text(
                        text = "Version ${library.version}",
                        fontFamily = JioHotstarFontFamily,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        color = MochySubColors.Muted,
                    )
                }
                if (library.author.isNotBlank()) {
                    Text(
                        text = library.author,
                        fontFamily = JioHotstarFontFamily,
                        fontSize = 13.5.sp,
                        color = MochySubColors.Ink,
                    )
                }
                if (library.licenseNames.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        library.licenseNames.forEach { licenseName ->
                            Surface(
                                shape = CircleShape,
                                color = MochySubColors.BackCircle,
                            ) {
                                Text(
                                    text = licenseName,
                                    fontFamily = JioHotstarFontFamily,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = Color(0xFFE5E5EA),
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                )
                            }
                        }
                    }
                } else {
                    Text(
                        text = "No license metadata listed for this artifact.",
                        fontFamily = JioHotstarFontFamily,
                        fontSize = 12.5.sp,
                        color = MochySubColors.Muted,
                    )
                }
            }
        },
        confirmButton = {
            if (onOpenWebsite != null) {
                Button(
                    onClick = onOpenWebsite,
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color.White,
                        contentColor = Color.Black,
                    ),
                ) {
                    Icon(
                        painter = painterResource(id = SettingsR.drawable.mochy10_link),
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Open Website",
                        fontFamily = JioHotstarFontFamily,
                        fontWeight = FontWeight.Bold,
                    )
                }
            } else {
                Button(
                    onClick = onDismiss,
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color.White,
                        contentColor = Color.Black,
                    ),
                ) {
                    Text(
                        text = "Done",
                        fontFamily = JioHotstarFontFamily,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        },
        dismissButton = if (onOpenWebsite != null) {
            {
                TextButton(onClick = onDismiss) {
                    Text(
                        text = "Close",
                        fontFamily = JioHotstarFontFamily,
                        color = MochySubColors.Muted,
                    )
                }
            }
        } else {
            null
        },
    )
}
