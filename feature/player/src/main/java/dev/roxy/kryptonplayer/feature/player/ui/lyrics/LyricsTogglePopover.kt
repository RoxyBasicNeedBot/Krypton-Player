package dev.roxy.kryptonplayer.feature.player.ui.lyrics

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.roxy.kryptonplayer.core.data.lyrics.LyricsUiState
import dev.roxy.kryptonplayer.core.model.PlayerPreferences
import dev.roxy.kryptonplayer.core.ui.components.MochiSwitch
import dev.roxy.kryptonplayer.core.ui.theme.JioHotstarFontFamily
import dev.roxy.kryptonplayer.feature.player.PlayerViewModel

private val ModuleStatusOn = Color(0xFF30D158)
private val PopoverBg = Color(0xF0131315)
private val PopoverRowBg = Color(0xFF1C1C1F)
private val PopoverBorder = Color.White.copy(alpha = 0.10f)
private val PopoverMuted = Color(0xFF8E8E93)

/**
 * Compact floating Lyrics enable/disable card anchored top-end near the Lyrics button.
 * Styled to match Module Manager's `EnableCard` (`MochiSwitch` with green ON track) so the
 * playing video stays visible instead of opening a blocking full-screen sheet.
 */
@Composable
fun LyricsTogglePopover(
    viewModel: PlayerViewModel,
    preferences: PlayerPreferences,
    videoTitle: String?,
    artist: String?,
    onSearch: (String) -> Unit,
    onRefresh: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val lyricsState by viewModel.lyricsState.collectAsStateWithLifecycle()
    val initialQuery = remember(artist, videoTitle) {
        listOfNotNull(
            artist?.takeIf { it.isNotBlank() },
            videoTitle?.takeIf { it.isNotBlank() },
        ).joinToString(" - ")
    }
    var searchText by remember(initialQuery) { mutableStateOf(initialQuery) }
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val insets = WindowInsets.displayCutout.union(WindowInsets.systemBars).asPaddingValues()

    fun submitSearch() {
        val trimmed = searchText.trim()
        if (trimmed.isEmpty()) return
        focusManager.clearFocus()
        keyboard?.hide()
        onSearch(trimmed)
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .imePadding()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss,
            ),
    ) {
        Column(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(insets)
                .padding(top = 56.dp, end = 16.dp, start = 16.dp, bottom = 12.dp)
                .widthIn(min = 276.dp, max = 336.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(PopoverBg)
                .border(0.8.dp, PopoverBorder, RoundedCornerShape(24.dp))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                )
                .verticalScroll(rememberScrollState())
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // Header + Close
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "In-Video Lyrics",
                        fontFamily = JioHotstarFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp,
                        color = Color.White,
                    )
                    val statusText = when (val state = lyricsState) {
                        is LyricsUiState.Searching -> "Searching…"
                        is LyricsUiState.Available -> if (state.lyrics.isSynced) {
                            "Synced • ${state.lyrics.lines.size} lines"
                        } else {
                            "Unsynced lyrics"
                        }
                        is LyricsUiState.Error -> state.message
                        LyricsUiState.Idle -> if (preferences.lyricsEnabled) "Ready" else "Disabled"
                    }
                    Text(
                        text = statusText,
                        fontFamily = JioHotstarFontFamily,
                        fontSize = 11.sp,
                        color = if (lyricsState is LyricsUiState.Available && preferences.lyricsEnabled) {
                            ModuleStatusOn
                        } else {
                            PopoverMuted
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                        .background(PopoverRowBg)
                        .clickable(onClick = onDismiss),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Close",
                        tint = Color.White.copy(alpha = 0.85f),
                        modifier = Modifier.size(16.dp),
                    )
                }
            }

            // Module-style Enable/Disable Card
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(PopoverRowBg)
                    .clickable {
                        viewModel.updatePlayerPreferences { it.copy(lyricsEnabled = !it.lyricsEnabled) }
                    }
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(24.dp)
                        .clip(CircleShape)
                        .background(
                            if (preferences.lyricsEnabled) ModuleStatusOn else Color.White.copy(alpha = 0.16f),
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    if (preferences.lyricsEnabled) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = null,
                            tint = Color.Black,
                            modifier = Modifier.size(15.dp),
                        )
                    }
                }
                Text(
                    text = if (preferences.lyricsEnabled) "Enabled" else "Enable lyrics",
                    fontFamily = JioHotstarFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 15.sp,
                    color = Color.White,
                    modifier = Modifier.weight(1f),
                )
                MochiSwitch(
                    checked = preferences.lyricsEnabled,
                    onCheckedChange = { enabled ->
                        viewModel.updatePlayerPreferences { it.copy(lyricsEnabled = enabled) }
                    },
                    onTrackColor = ModuleStatusOn,
                )
            }

            // Compact inline search
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(40.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(PopoverRowBg)
                    .padding(horizontal = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Search,
                    contentDescription = null,
                    tint = PopoverMuted,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.width(8.dp))
                Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    if (searchText.isEmpty()) {
                        Text(
                            text = "Song - Artist",
                            fontFamily = JioHotstarFontFamily,
                            fontSize = 12.sp,
                            color = PopoverMuted,
                        )
                    }
                    BasicTextField(
                        value = searchText,
                        onValueChange = { searchText = it },
                        singleLine = true,
                        textStyle = TextStyle(
                            fontFamily = JioHotstarFontFamily,
                            fontSize = 12.sp,
                            color = Color.White,
                        ),
                        cursorBrush = SolidColor(Color.White),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(
                            onSearch = { submitSearch() },
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                if (searchText.isNotBlank()) {
                    Text(
                        text = "Find",
                        fontFamily = JioHotstarFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.sp,
                        color = Color.Black,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(Color.White)
                            .clickable(onClick = ::submitSearch)
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
            }

            // Compact toggles cluster
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(PopoverRowBg)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "Karaoke sweep",
                        fontFamily = JioHotstarFontFamily,
                        fontWeight = FontWeight.Medium,
                        fontSize = 13.sp,
                        color = Color.White.copy(alpha = 0.92f),
                    )
                    MochiSwitch(
                        checked = preferences.lyricsMode != "PLAIN",
                        onCheckedChange = { enabled ->
                            viewModel.updatePlayerPreferences {
                                it.copy(lyricsMode = if (enabled) "ENHANCED" else "PLAIN")
                            }
                        },
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "Inactive line blur",
                        fontFamily = JioHotstarFontFamily,
                        fontWeight = FontWeight.Medium,
                        fontSize = 13.sp,
                        color = Color.White.copy(alpha = 0.92f),
                    )
                    MochiSwitch(
                        checked = preferences.lyricsLineBlur,
                        onCheckedChange = { enabled ->
                            viewModel.updatePlayerPreferences { it.copy(lyricsLineBlur = enabled) }
                        },
                    )
                }
            }

            // Sync offset chips
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(PopoverRowBg)
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "Sync ${preferences.lyricsSyncOffset}ms",
                    fontFamily = JioHotstarFontFamily,
                    fontWeight = FontWeight.Medium,
                    fontSize = 11.sp,
                    color = PopoverMuted,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    PopoverOffsetPill("-250") { viewModel.updateLyricsSyncOffset(-250) }
                    PopoverOffsetPill("-50") { viewModel.updateLyricsSyncOffset(-50) }
                    PopoverOffsetPill("0") { viewModel.resetLyricsSyncOffset() }
                    PopoverOffsetPill("+50") { viewModel.updateLyricsSyncOffset(50) }
                    PopoverOffsetPill("+250") { viewModel.updateLyricsSyncOffset(250) }
                }
            }

            // Refetch button
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(36.dp)
                    .clip(CircleShape)
                    .background(PopoverRowBg)
                    .clickable(onClick = onRefresh),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(14.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "Refetch lyrics",
                    fontFamily = JioHotstarFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 12.sp,
                    color = Color.White,
                )
            }
        }
    }
}

@Composable
private fun PopoverOffsetPill(label: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(7.dp))
            .background(Color(0xFF2A2A30))
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 4.dp),
    ) {
        Text(
            text = label,
            fontFamily = JioHotstarFontFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 10.sp,
            color = Color.White,
        )
    }
}
