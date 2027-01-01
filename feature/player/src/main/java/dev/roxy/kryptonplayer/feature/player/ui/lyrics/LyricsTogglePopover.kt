package dev.roxy.kryptonplayer.feature.player.ui.lyrics

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.roxy.kryptonplayer.core.data.lyrics.LyricsProbeStatus
import dev.roxy.kryptonplayer.core.data.lyrics.LyricsProviderProbeResult
import dev.roxy.kryptonplayer.core.data.lyrics.LyricsUiState
import dev.roxy.kryptonplayer.core.model.LyricsConfig
import dev.roxy.kryptonplayer.core.model.LyricsInlinePosition
import dev.roxy.kryptonplayer.core.model.LyricsProviderOption
import dev.roxy.kryptonplayer.core.model.LyricsSecondaryMode
import dev.roxy.kryptonplayer.core.model.PlayerPreferences
import dev.roxy.kryptonplayer.core.ui.components.MochiSwitch
import dev.roxy.kryptonplayer.core.ui.theme.JioHotstarFontFamily
import dev.roxy.kryptonplayer.feature.player.PlayerViewModel
import kotlin.math.roundToInt

private val ModuleStatusOn = Color(0xFF30D158)
private val StatusMissing = Color(0xFFFF453A)
private val StatusChecking = Color(0xFFFFD60A)
private val PopoverBg = Color(0xF2121214)
private val PopoverRowBg = Color(0xFF1C1C1F)
private val PopoverChipIdle = Color(0xFF28282E)
private val PopoverBorder = Color.White.copy(alpha = 0.10f)
private val PopoverMuted = Color(0xFF8E8E93)

private enum class PopoverTab(val label: String) {
    LAYOUT("Layout"),
    PROVIDER("Provider"),
    TRANSLATE("Translate"),
    OFFSET("Offset"),
}

/**
 * Compact floating Lyrics control popover anchored top-end near the Lyrics button.
 * Styled after Module Manager (`MochiSwitch` green ON track) with Mochi Music-inspired tabs:
 * 1. Layout (Left/Center/Right, 1–4 lines, karaoke sweep, blur, search, refetch)
 * 2. Provider (Auto + 10 keyless providers with live availability probe)
 * 3. Translate (Off / Romanize / Translate / Both + 28 target languages)
 * 4. Offset (±10s pill slider + quick nudge buttons)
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
    val probeResults by viewModel.lyricsProbeResults.collectAsStateWithLifecycle()
    val isProbing by viewModel.isProbingLyricsProviders.collectAsStateWithLifecycle()
    val isTranslating by viewModel.isTranslatingLyrics.collectAsStateWithLifecycle()
    val translationError by viewModel.lyricsTranslationError.collectAsStateWithLifecycle()

    val initialQuery = remember(artist, videoTitle) {
        listOfNotNull(
            artist?.takeIf { it.isNotBlank() },
            videoTitle?.takeIf { it.isNotBlank() },
        ).joinToString(" - ")
    }
    var searchText by remember(initialQuery) { mutableStateOf(initialQuery) }
    var activeTab by rememberSaveable { mutableStateOf(PopoverTab.LAYOUT) }

    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val insets = WindowInsets.displayCutout.union(WindowInsets.systemBars).asPaddingValues()

    fun dismissCleanly() {
        focusManager.clearFocus()
        keyboard?.hide()
        onDismiss()
    }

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
                onClick = ::dismissCleanly,
            ),
    ) {
        Column(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(insets)
                .padding(top = 56.dp, end = 16.dp, start = 16.dp, bottom = 12.dp)
                .widthIn(min = 296.dp, max = 352.dp)
                .heightIn(max = 520.dp)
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
                        is LyricsUiState.Available -> buildString {
                            append(state.lyrics.providerName)
                            append(" • ")
                            append(
                                when (state.lyrics.syncType) {
                                    "WORD" -> "Word synced"
                                    "LINE" -> "Line synced"
                                    else -> "Plain text"
                                },
                            )
                            if (state.lyrics.isSynced) append(" • ${state.lyrics.lines.size}")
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
                        .clickable(onClick = ::dismissCleanly),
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
                    .padding(horizontal = 12.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(22.dp)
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
                            modifier = Modifier.size(14.dp),
                        )
                    }
                }
                Text(
                    text = if (preferences.lyricsEnabled) "Enabled" else "Enable lyrics",
                    fontFamily = JioHotstarFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp,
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

            // 4-tab pill bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(PopoverRowBg)
                    .padding(3.dp),
                horizontalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                PopoverTab.entries.forEach { tab ->
                    val selected = activeTab == tab
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(11.dp))
                            .background(if (selected) Color.White else Color.Transparent)
                            .clickable { activeTab = tab }
                            .padding(vertical = 7.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = tab.label,
                            fontFamily = JioHotstarFontFamily,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            fontSize = 11.sp,
                            color = if (selected) Color.Black else Color.White.copy(alpha = 0.72f),
                            maxLines = 1,
                        )
                    }
                }
            }

            when (activeTab) {
                PopoverTab.LAYOUT -> LayoutTabContent(
                    viewModel = viewModel,
                    preferences = preferences,
                    searchText = searchText,
                    onSearchTextChange = { searchText = it },
                    onSubmitSearch = ::submitSearch,
                    onRefresh = onRefresh,
                )

                PopoverTab.PROVIDER -> ProviderTabContent(
                    preferences = preferences,
                    lyricsState = lyricsState,
                    probeResults = probeResults,
                    isProbing = isProbing,
                    onSelectProvider = { id ->
                        viewModel.selectLyricsProvider(id, videoTitle, artist)
                    },
                    onProbeAll = {
                        viewModel.probeLyricsProviders(videoTitle, artist)
                    },
                )

                PopoverTab.TRANSLATE -> TranslateTabContent(
                    viewModel = viewModel,
                    preferences = preferences,
                    isTranslating = isTranslating,
                    translationError = translationError,
                )

                PopoverTab.OFFSET -> OffsetTabContent(
                    viewModel = viewModel,
                    offsetMs = preferences.lyricsSyncOffset.coerceIn(
                        LyricsConfig.MIN_OFFSET_MS,
                        LyricsConfig.MAX_OFFSET_MS,
                    ),
                )
            }
        }
    }
}

@Composable
private fun LayoutTabContent(
    viewModel: PlayerViewModel,
    preferences: PlayerPreferences,
    searchText: String,
    onSearchTextChange: (String) -> Unit,
    onSubmitSearch: () -> Unit,
    onRefresh: () -> Unit,
) {
    val activePos = LyricsInlinePosition.fromId(preferences.lyricsInlinePosition)
    val activeLines = preferences.lyricsInlineLineCount.coerceIn(
        LyricsConfig.MIN_INLINE_LINES,
        LyricsConfig.MAX_INLINE_LINES,
    )

    // Position selector (Left default / Center / Right)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(PopoverRowBg)
            .padding(11.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = "Side position",
            fontFamily = JioHotstarFontFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 12.sp,
            color = PopoverMuted,
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            LyricsInlinePosition.entries.forEach { pos ->
                val selected = activePos == pos
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (selected) Color.White else PopoverChipIdle)
                        .clickable { viewModel.setLyricsInlinePosition(pos.id) }
                        .padding(vertical = 7.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = pos.displayName,
                        fontFamily = JioHotstarFontFamily,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        fontSize = 12.sp,
                        color = if (selected) Color.Black else Color.White,
                    )
                }
            }
        }

        Spacer(Modifier.height(2.dp))

        Text(
            text = "Visible lines",
            fontFamily = JioHotstarFontFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 12.sp,
            color = PopoverMuted,
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            LyricsConfig.INLINE_LINE_CHOICES.forEach { count ->
                val selected = activeLines == count
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (selected) Color.White else PopoverChipIdle)
                        .clickable { viewModel.setLyricsInlineLineCount(count) }
                        .padding(vertical = 7.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "$count",
                        fontFamily = JioHotstarFontFamily,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        fontSize = 12.sp,
                        color = if (selected) Color.Black else Color.White,
                    )
                }
            }
        }
    }

    // Karaoke sweep + Inactive blur toggles (preserves "V2" mode)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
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
                        val nextMode = when {
                            !enabled -> "PLAIN"
                            it.lyricsMode == "V2" -> "V2"
                            else -> "ENHANCED"
                        }
                        it.copy(lyricsMode = nextMode)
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

    // Manual Search + Refetch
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
                onValueChange = onSearchTextChange,
                singleLine = true,
                textStyle = TextStyle(
                    fontFamily = JioHotstarFontFamily,
                    fontSize = 12.sp,
                    color = Color.White,
                ),
                cursorBrush = SolidColor(Color.White),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { onSubmitSearch() }),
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
                    .clickable(onClick = onSubmitSearch)
                    .padding(horizontal = 10.dp, vertical = 4.dp),
            )
        }
    }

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

@Composable
private fun ProviderTabContent(
    preferences: PlayerPreferences,
    lyricsState: LyricsUiState,
    probeResults: Map<String, LyricsProviderProbeResult>,
    isProbing: Boolean,
    onSelectProvider: (String) -> Unit,
    onProbeAll: () -> Unit,
) {
    val selectedOption = LyricsProviderOption.fromId(preferences.lyricsProvider)
    val inUseProviderId = (lyricsState as? LyricsUiState.Available)?.lyrics?.providerId

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = "Sources (${LyricsProviderOption.selectableProviders.size})",
            fontFamily = JioHotstarFontFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 12.sp,
            color = PopoverMuted,
        )
        Row(
            modifier = Modifier
                .clip(CircleShape)
                .background(PopoverChipIdle)
                .clickable(enabled = !isProbing, onClick = onProbeAll)
                .padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            if (isProbing) {
                CircularProgressIndicator(
                    modifier = Modifier.size(11.dp),
                    strokeWidth = 1.6.dp,
                    color = Color.White,
                )
            } else {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(12.dp),
                )
            }
            Text(
                text = if (isProbing) "Checking…" else "Check all",
                fontFamily = JioHotstarFontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 11.sp,
                color = Color.White,
            )
        }
    }

    // Auto (Best Match) row
    ProviderRowCard(
        title = LyricsProviderOption.AUTO.displayName,
        subtitle = LyricsProviderOption.AUTO.subtitle,
        dotColor = if (selectedOption == LyricsProviderOption.AUTO) ModuleStatusOn else PopoverMuted,
        selected = selectedOption == LyricsProviderOption.AUTO,
        onClick = { onSelectProvider(LyricsProviderOption.AUTO.id) },
    )

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        val sorted = LyricsProviderOption.selectableProviders.sortedByDescending { p ->
            when {
                p.id == inUseProviderId -> 3
                probeResults[p.id]?.status == LyricsProbeStatus.FOUND -> 2
                p == selectedOption -> 1
                else -> 0
            }
        }
        sorted.forEach { provider ->
            val probe = probeResults[provider.id]
            val isInUse = provider.id == inUseProviderId
            val dotColor = when {
                isInUse || probe?.status == LyricsProbeStatus.FOUND -> ModuleStatusOn
                probe?.status == LyricsProbeStatus.CHECKING -> StatusChecking
                probe?.status == LyricsProbeStatus.NOT_FOUND -> StatusMissing
                else -> PopoverMuted.copy(alpha = 0.65f)
            }
            val statusLabel = when {
                isInUse -> buildString {
                    append("In use")
                    val sync = (lyricsState as? LyricsUiState.Available)?.lyrics?.syncType
                    if (!sync.isNullOrBlank()) append(" • ${syncLabel(sync)}")
                }
                probe?.status == LyricsProbeStatus.CHECKING -> "Checking…"
                probe?.status == LyricsProbeStatus.FOUND -> syncLabel(probe.syncType)
                probe?.status == LyricsProbeStatus.NOT_FOUND -> "Not found"
                else -> provider.subtitle
            }
            ProviderRowCard(
                title = provider.displayName,
                subtitle = statusLabel,
                dotColor = dotColor,
                selected = selectedOption == provider || (selectedOption == LyricsProviderOption.AUTO && isInUse),
                onClick = { onSelectProvider(provider.id) },
            )
        }
    }
}

@Composable
private fun ProviderRowCard(
    title: String,
    subtitle: String,
    dotColor: Color,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(13.dp))
            .background(if (selected) Color.White.copy(alpha = 0.13f) else PopoverRowBg)
            .clickable(onClick = onClick)
            .padding(horizontal = 11.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(dotColor),
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontFamily = JioHotstarFontFamily,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                fontSize = 13.sp,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                fontFamily = JioHotstarFontFamily,
                fontSize = 11.sp,
                color = if (dotColor == ModuleStatusOn) ModuleStatusOn.copy(alpha = 0.90f) else PopoverMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (selected) {
            Icon(
                imageVector = Icons.Rounded.Check,
                contentDescription = null,
                tint = ModuleStatusOn,
                modifier = Modifier.size(16.dp),
            )
        }
    }
}

@Composable
private fun TranslateTabContent(
    viewModel: PlayerViewModel,
    preferences: PlayerPreferences,
    isTranslating: Boolean,
    translationError: String?,
) {
    val activeMode = LyricsSecondaryMode.fromId(preferences.lyricsSecondaryMode)
    val activeLang = preferences.lyricsTranslationTargetLang

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(PopoverRowBg)
            .padding(11.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "Mode",
                fontFamily = JioHotstarFontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 12.sp,
                color = PopoverMuted,
            )
            if (isTranslating) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(11.dp),
                        strokeWidth = 1.6.dp,
                        color = ModuleStatusOn,
                    )
                    Text(
                        text = "Processing…",
                        fontFamily = JioHotstarFontFamily,
                        fontSize = 11.sp,
                        color = ModuleStatusOn,
                    )
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            LyricsSecondaryMode.entries.forEach { mode ->
                val selected = activeMode == mode
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (selected) Color.White else PopoverChipIdle)
                        .clickable { viewModel.setLyricsSecondaryMode(mode.id) }
                        .padding(vertical = 7.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = mode.shortLabel,
                        fontFamily = JioHotstarFontFamily,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        fontSize = 10.sp,
                        color = if (selected) Color.Black else Color.White,
                        maxLines = 1,
                    )
                }
            }
        }

        val helperText = when {
            !translationError.isNullOrBlank() -> translationError
            activeMode == LyricsSecondaryMode.ROMANIZE -> "Instant offline transliteration + CJK romaji/pinyin"
            activeMode == LyricsSecondaryMode.TRANSLATE -> "Translating to ${LyricsConfig.languageLabel(activeLang)}"
            activeMode == LyricsSecondaryMode.BOTH -> "Romanized + ${LyricsConfig.languageLabel(activeLang)}"
            else -> "Shows original lyrics only"
        }
        Text(
            text = helperText,
            fontFamily = JioHotstarFontFamily,
            fontSize = 11.sp,
            color = if (!translationError.isNullOrBlank()) StatusMissing else PopoverMuted,
        )

        if (activeMode == LyricsSecondaryMode.ROMANIZE || activeMode == LyricsSecondaryMode.BOTH) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "Romanized as main line",
                    fontFamily = JioHotstarFontFamily,
                    fontWeight = FontWeight.Medium,
                    fontSize = 12.sp,
                    color = Color.White.copy(alpha = 0.90f),
                )
                MochiSwitch(
                    checked = preferences.lyricsRomanizeAsMain,
                    onCheckedChange = { enabled ->
                        viewModel.updatePlayerPreferences { it.copy(lyricsRomanizeAsMain = enabled) }
                    },
                )
            }
        }
    }

    if (activeMode == LyricsSecondaryMode.TRANSLATE || activeMode == LyricsSecondaryMode.BOTH) {
        Text(
            text = "Translate to",
            fontFamily = JioHotstarFontFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 12.sp,
            color = PopoverMuted,
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 200.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(PopoverRowBg)
                .verticalScroll(rememberScrollState())
                .padding(6.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            LyricsConfig.TRANSLATION_LANGUAGES.forEach { (label, code) ->
                val selected = code.equals(activeLang, ignoreCase = true)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (selected) Color.White.copy(alpha = 0.14f) else Color.Transparent)
                        .clickable { viewModel.setLyricsTranslationLanguage(code) }
                        .padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = label,
                        fontFamily = JioHotstarFontFamily,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        fontSize = 12.sp,
                        color = if (selected) Color.White else Color.White.copy(alpha = 0.80f),
                    )
                    if (selected) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = null,
                            tint = ModuleStatusOn,
                            modifier = Modifier.size(15.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun OffsetTabContent(
    viewModel: PlayerViewModel,
    offsetMs: Int,
) {
    val range = (LyricsConfig.MAX_OFFSET_MS - LyricsConfig.MIN_OFFSET_MS).toFloat()
    val fraction = ((offsetMs - LyricsConfig.MIN_OFFSET_MS) / range).coerceIn(0f, 1f)
    var trackWidthPx by remember { mutableStateOf(1f) }

    fun applyFraction(rawFraction: Float) {
        val clamped = rawFraction.coerceIn(0f, 1f)
        val rawMs = LyricsConfig.MIN_OFFSET_MS + clamped * range
        val snapped = ((rawMs / 10f).roundToInt() * 10).coerceIn(
            LyricsConfig.MIN_OFFSET_MS,
            LyricsConfig.MAX_OFFSET_MS,
        )
        viewModel.setLyricsSyncOffsetMs(snapped)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(PopoverRowBg)
            .padding(14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = if (offsetMs > 0) "+$offsetMs" else "$offsetMs",
                fontFamily = JioHotstarFontFamily,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 30.sp,
                color = Color.White,
            )
            Text(
                text = "ms",
                fontFamily = JioHotstarFontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 13.sp,
                color = PopoverMuted,
                modifier = Modifier.padding(bottom = 5.dp),
            )
        }

        // Mochi-style flat pill slider (±10,000ms, center = 0ms)
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(34.dp)
                .onSizeChanged { trackWidthPx = it.width.coerceAtLeast(1).toFloat() }
                .pointerInput(Unit) {
                    detectTapGestures { offset ->
                        applyFraction(offset.x / trackWidthPx)
                    }
                }
                .pointerInput(Unit) {
                    detectHorizontalDragGestures { change, _ ->
                        change.consume()
                        applyFraction(change.position.x / trackWidthPx)
                    }
                },
        ) {
            val trackH = 10.dp.toPx()
            val trackTop = (size.height - trackH) * 0.5f
            val corner = CornerRadius(trackH * 0.5f, trackH * 0.5f)
            drawRoundRect(
                color = PopoverChipIdle,
                topLeft = Offset(0f, trackTop),
                size = Size(size.width, trackH),
                cornerRadius = corner,
            )
            val thumbRadius = 9.dp.toPx()
            val centerX = size.width * 0.5f
            val thumbX = (thumbRadius + (size.width - thumbRadius * 2f) * fraction)
                .coerceIn(thumbRadius, (size.width - thumbRadius).coerceAtLeast(thumbRadius))
            val activeStart = minOf(centerX, thumbX)
            val activeWidth = kotlin.math.abs(thumbX - centerX)
            if (activeWidth > 1f) {
                drawRoundRect(
                    color = Color.White,
                    topLeft = Offset(activeStart, trackTop),
                    size = Size(activeWidth, trackH),
                    cornerRadius = corner,
                )
            }
            // Center tick (0ms)
            drawRect(
                color = Color.White.copy(alpha = 0.40f),
                topLeft = Offset(centerX - 1.dp.toPx(), trackTop - 2.dp.toPx()),
                size = Size(2.dp.toPx(), trackH + 4.dp.toPx()),
            )
            // Thumb
            drawCircle(
                color = Color.White,
                radius = thumbRadius,
                center = Offset(thumbX, size.height * 0.5f),
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "-10s earlier",
                fontFamily = JioHotstarFontFamily,
                fontSize = 10.sp,
                color = PopoverMuted,
            )
            Text(
                text = "+10s later",
                fontFamily = JioHotstarFontFamily,
                fontSize = 10.sp,
                color = PopoverMuted,
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            PopoverOffsetPill("-500", Modifier.weight(1f)) { viewModel.updateLyricsSyncOffset(-500) }
            PopoverOffsetPill("-50", Modifier.weight(1f)) { viewModel.updateLyricsSyncOffset(-50) }
            PopoverOffsetPill("Reset", Modifier.weight(1f), highlight = offsetMs != 0) { viewModel.resetLyricsSyncOffset() }
            PopoverOffsetPill("+50", Modifier.weight(1f)) { viewModel.updateLyricsSyncOffset(50) }
            PopoverOffsetPill("+500", Modifier.weight(1f)) { viewModel.updateLyricsSyncOffset(500) }
        }
    }
}

@Composable
private fun PopoverOffsetPill(
    label: String,
    modifier: Modifier = Modifier,
    highlight: Boolean = false,
    onClick: () -> Unit,
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(9.dp))
            .background(if (highlight) Color.White else PopoverChipIdle)
            .clickable(onClick = onClick)
            .padding(vertical = 7.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            fontFamily = JioHotstarFontFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 11.sp,
            color = if (highlight) Color.Black else Color.White,
        )
    }
}

private fun syncLabel(syncType: String?): String = when (syncType) {
    "WORD" -> "Word synced"
    "LINE" -> "Line synced"
    "PLAIN" -> "Plain"
    else -> "Available"
}
