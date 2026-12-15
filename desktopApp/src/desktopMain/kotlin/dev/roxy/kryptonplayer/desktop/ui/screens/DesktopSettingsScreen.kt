package dev.roxy.kryptonplayer.desktop.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.VerticalScrollbar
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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.roxy.kryptonplayer.core.agni.AgniCoreEngine
import dev.roxy.kryptonplayer.core.model.LoopMode
import dev.roxy.kryptonplayer.core.model.Resume
import dev.roxy.kryptonplayer.desktop.DesktopBuildConfig
import dev.roxy.kryptonplayer.desktop.core.DesktopAnime4KMode
import dev.roxy.kryptonplayer.desktop.core.DesktopAnime4KQuality
import dev.roxy.kryptonplayer.desktop.core.DesktopPaths
import dev.roxy.kryptonplayer.desktop.resources.Res
import dev.roxy.kryptonplayer.desktop.resources.dev_profile
import dev.roxy.kryptonplayer.desktop.resources.img_krypton_mascot
import dev.roxy.kryptonplayer.desktop.resources.logo
import dev.roxy.kryptonplayer.desktop.ui.DesktopGlassCard
import dev.roxy.kryptonplayer.desktop.ui.DesktopLottieSticker
import dev.roxy.kryptonplayer.desktop.ui.DesktopThemePalettes
import dev.roxy.kryptonplayer.desktop.ui.LocalDesktopContainer
import dev.roxy.kryptonplayer.desktop.ui.LocalKeyboardInputGuard
import dev.roxy.kryptonplayer.desktop.ui.MochiPalette
import dev.roxy.kryptonplayer.desktop.ui.MochiPillButton
import dev.roxy.kryptonplayer.desktop.ui.copyTextToClipboard
import dev.roxy.kryptonplayer.desktop.ui.openFileOrDirInExplorer
import dev.roxy.kryptonplayer.desktop.ui.openUrlInBrowser
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.painterResource

enum class DesktopSettingsCategory(
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
) {
    APPEARANCE("Appearance & Liquid Glass", "26 themes, AMOLED pitch black & blur", Icons.Rounded.Palette),
    PLAYBACK("Playback & Anime4K", "Speed, loop, shaders & HUD timeout", Icons.Rounded.PlayCircle),
    STORAGE("Media Folders & Storage", "Windows libraries, %LOCALAPPDATA% & dump logs", Icons.Rounded.Storage),
    SHORTCUTS("Keyboard Shortcuts", "Rebind desktop player controls", Icons.Rounded.Keyboard),
    ABOUT("About & Updates", "Version, Agni native core & GitHub releases", Icons.Rounded.Info),
}

data class DesktopShortcutSpec(
    val actionId: String,
    val label: String,
    val defaultKey: String,
)

object DesktopShortcutCatalog {
    const val PLAY_PAUSE = "PLAY_PAUSE"
    const val SEEK_BACK = "SEEK_BACK"
    const val SEEK_FORWARD = "SEEK_FORWARD"
    const val VOLUME_UP = "VOLUME_UP"
    const val VOLUME_DOWN = "VOLUME_DOWN"
    const val FULLSCREEN = "FULLSCREEN"
    const val MUTE = "MUTE"
    const val STATS_HUD = "STATS_HUD"
    const val SUBTITLES = "SUBTITLES"
    const val ANIME4K = "ANIME4K"

    val entries: List<DesktopShortcutSpec> = listOf(
        DesktopShortcutSpec(PLAY_PAUSE, "Play / Pause", "Space"),
        DesktopShortcutSpec(SEEK_BACK, "Seek Backward", "Left"),
        DesktopShortcutSpec(SEEK_FORWARD, "Seek Forward", "Right"),
        DesktopShortcutSpec(VOLUME_UP, "Volume Up", "Up"),
        DesktopShortcutSpec(VOLUME_DOWN, "Volume Down", "Down"),
        DesktopShortcutSpec(FULLSCREEN, "Toggle Fullscreen", "F"),
        DesktopShortcutSpec(MUTE, "Toggle Mute", "M"),
        DesktopShortcutSpec(STATS_HUD, "Toggle Stats HUD", "I"),
        DesktopShortcutSpec(SUBTITLES, "Subtitles Panel", "S"),
        DesktopShortcutSpec(ANIME4K, "Cycle Anime4K Shader", "A"),
    )

    fun keyFor(actionId: String, customShortcuts: Map<String, String>): String =
        customShortcuts[actionId]?.takeIf { it.isNotBlank() }
            ?: entries.firstOrNull { it.actionId == actionId }?.defaultKey
            ?: ""

    fun formatComposeKey(key: Key): String? = when (key) {
        Key.Spacebar -> "Space"
        Key.DirectionLeft -> "Left"
        Key.DirectionRight -> "Right"
        Key.DirectionUp -> "Up"
        Key.DirectionDown -> "Down"
        Key.Enter -> "Enter"
        Key.Tab -> "Tab"
        Key.A -> "A"
        Key.B -> "B"
        Key.C -> "C"
        Key.D -> "D"
        Key.E -> "E"
        Key.F -> "F"
        Key.G -> "G"
        Key.H -> "H"
        Key.I -> "I"
        Key.J -> "J"
        Key.K -> "K"
        Key.L -> "L"
        Key.M -> "M"
        Key.N -> "N"
        Key.O -> "O"
        Key.P -> "P"
        Key.Q -> "Q"
        Key.R -> "R"
        Key.S -> "S"
        Key.T -> "T"
        Key.U -> "U"
        Key.V -> "V"
        Key.W -> "W"
        Key.X -> "X"
        Key.Y -> "Y"
        Key.Z -> "Z"
        Key.Zero -> "0"
        Key.One -> "1"
        Key.Two -> "2"
        Key.Three -> "3"
        Key.Four -> "4"
        Key.Five -> "5"
        Key.Six -> "6"
        Key.Seven -> "7"
        Key.Eight -> "8"
        Key.Nine -> "9"
        Key.F1 -> "F1"
        Key.F2 -> "F2"
        Key.F3 -> "F3"
        Key.F4 -> "F4"
        Key.F5 -> "F5"
        Key.F6 -> "F6"
        Key.F7 -> "F7"
        Key.F8 -> "F8"
        Key.F9 -> "F9"
        Key.F10 -> "F10"
        Key.F11 -> "F11"
        Key.F12 -> "F12"
        else -> null
    }
}

@Composable
fun DesktopSettingsScreen(
    bottomContentPadding: Dp,
    onCheckForUpdates: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val container = LocalDesktopContainer.current
    val scope = rememberCoroutineScope()
    val appPrefs by container.preferencesStore.appPreferences.collectAsState()
    val playerPrefs by container.preferencesStore.playerPreferences.collectAsState()
    val libraryState by container.preferencesStore.libraryState.collectAsState()
    val mpvSnapshot by container.mpvEngine.snapshot.collectAsState()

    var selectedCategory by rememberSaveable { mutableStateOf(DesktopSettingsCategory.APPEARANCE) }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var rebindingSpec by remember { mutableStateOf<DesktopShortcutSpec?>(null) }

    val contentScroll = rememberScrollState()

    Row(
        modifier = modifier
            .fillMaxSize()
            .background(MochiPalette.PitchBlack)
            .padding(horizontal = 24.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        // Left Category Rail
        Column(
            modifier = Modifier
                .width(276.dp)
                .fillMaxHeight(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // Mochi Settings Hero Card
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MochiPalette.SurfaceVariant,
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.08f)),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(54.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color(0xFF0B0C10))
                            .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(14.dp)),
                        contentAlignment = Alignment.Center,
                    ) {
                        DesktopLottieSticker(assetName = "mochy_settings_roll.json", size = 44.dp)
                    }
                    Column {
                        Text("Settings", style = MaterialTheme.typography.titleLarge, color = Color.White)
                        Text(
                            text = "Krypton v${DesktopBuildConfig.APP_VERSION_NAME}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MochiPalette.OnSurfaceVariant,
                        )
                    }
                }
            }

            DesktopSettingsCategory.entries.forEach { category ->
                val active = selectedCategory == category
                Surface(
                    onClick = { selectedCategory = category },
                    shape = RoundedCornerShape(16.dp),
                    color = if (active) MochiPalette.ContainerHighest else MochiPalette.ContainerLow,
                    border = BorderStroke(
                        width = 1.dp,
                        color = if (active) Color.White.copy(alpha = 0.24f) else Color.White.copy(alpha = 0.06f),
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .pointerHoverIcon(PointerIcon.Hand),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Icon(
                            imageVector = category.icon,
                            contentDescription = null,
                            tint = if (active) Color.White else MochiPalette.OnSurfaceVariant,
                            modifier = Modifier.size(20.dp),
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = category.title,
                                style = MaterialTheme.typography.titleSmall.copy(
                                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                                ),
                                color = if (active) Color.White else MochiPalette.OnSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = category.subtitle,
                                style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                                color = MochiPalette.OnSurfaceVariant.copy(alpha = 0.78f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }

            if (statusMessage != null) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MochiPalette.ContainerHigh,
                    border = BorderStroke(1.dp, MochiPalette.EmeraldHud.copy(alpha = 0.45f)),
                ) {
                    Text(
                        text = statusMessage.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MochiPalette.EmeraldHud,
                        modifier = Modifier.padding(12.dp),
                    )
                }
            }
        }

        // Right Detail Pane
        Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(contentScroll)
                    .padding(end = 14.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                when (selectedCategory) {
                    DesktopSettingsCategory.APPEARANCE -> AppearanceSettingsSection(
                        appPrefs = appPrefs,
                        onSelectPalette = { paletteId ->
                            scope.launch {
                                container.preferencesStore.updateAppPreferences {
                                    it.copy(customThemeValue = paletteId)
                                }
                            }
                        },
                        onUpdateAppPrefs = { transform ->
                            scope.launch { container.preferencesStore.updateAppPreferences(transform) }
                        },
                    )

                    DesktopSettingsCategory.PLAYBACK -> PlaybackSettingsSection(
                        playerPrefs = playerPrefs,
                        mpvSnapshot = mpvSnapshot,
                        onUpdatePlayerPrefs = { transform ->
                            scope.launch { container.preferencesStore.updatePlayerPreferences(transform) }
                        },
                        onSetAnime4K = { mode, quality ->
                            container.mpvEngine.setAnime4KMode(mode, quality)
                        },
                        onSetSpeed = { spd ->
                            container.mpvEngine.setSpeed(spd)
                            scope.launch {
                                container.preferencesStore.updatePlayerPreferences {
                                    it.copy(defaultPlaybackSpeed = spd)
                                }
                            }
                        },
                        onSetLoopMode = { mode ->
                            container.mpvEngine.setRepeatMode(mode)
                            scope.launch {
                                container.preferencesStore.updatePlayerPreferences {
                                    it.copy(loopMode = mode)
                                }
                            }
                        },
                        onSetSkipSilence = { enabled ->
                            container.mpvEngine.setSkipSilence(enabled)
                        },
                    )

                    DesktopSettingsCategory.STORAGE -> StorageSettingsSection(
                        defaultRoots = remember { container.mediaScanner.defaultScanRoots().map { it.absolutePath } },
                        customFolders = libraryState.customFolders,
                        onAddFolder = {
                            scope.launch {
                                val dir = container.mediaScanner.pickFolder()
                                if (dir != null) {
                                    container.preferencesStore.addCustomFolder(dir.absolutePath)
                                    container.mediaScanner.refreshAsync()
                                    statusMessage = "Added folder: ${dir.name}"
                                }
                            }
                        },
                        onRemoveFolder = { path ->
                            scope.launch {
                                container.preferencesStore.removeCustomFolder(path)
                                container.mediaScanner.refreshAsync()
                            }
                        },
                        onRefreshScan = {
                            container.mediaScanner.refreshAsync()
                            statusMessage = "Refreshing local media library..."
                        },
                        onOpenDataFolder = {
                            openFileOrDirInExplorer(DesktopPaths.rootDir)
                        },
                        onExportDumpLog = {
                            val report = container.buildAdvancedDumpReport()
                            copyTextToClipboard(report)
                            val outFile = container.diagnostics.exportDumpReportToLogsDir(
                                playbackState = container.mpvEngine.snapshot.value,
                                tdlibStats = container.tdlibController.diagnostics.value,
                            )
                            statusMessage = "Copied dump report & saved to ${outFile.name}"
                        },
                    )

                    DesktopSettingsCategory.SHORTCUTS -> ShortcutsSettingsSection(
                        customShortcuts = libraryState.customShortcuts,
                        onRebindClick = { spec -> rebindingSpec = spec },
                        onResetDefaults = {
                            scope.launch {
                                DesktopShortcutCatalog.entries.forEach { spec ->
                                    container.preferencesStore.setShortcut(spec.actionId, "")
                                }
                                statusMessage = "Keyboard shortcuts reset to defaults"
                            }
                        },
                    )

                    DesktopSettingsCategory.ABOUT -> AboutSettingsSection(
                        onCheckForUpdates = onCheckForUpdates,
                    )
                }

                Spacer(modifier = Modifier.height(bottomContentPadding))
            }
            VerticalScrollbar(
                adapter = rememberScrollbarAdapter(contentScroll),
                modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight(),
            )
        }
    }

    if (rebindingSpec != null) {
        val target = rebindingSpec!!
        ShortcutCaptureDialog(
            spec = target,
            onKeyCaptured = { keyLabel ->
                rebindingSpec = null
                scope.launch {
                    container.preferencesStore.setShortcut(target.actionId, keyLabel)
                    statusMessage = "Bound ${target.label} to [$keyLabel]"
                }
            },
            onDismiss = { rebindingSpec = null },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AppearanceSettingsSection(
    appPrefs: dev.roxy.kryptonplayer.core.model.ApplicationPreferences,
    onSelectPalette: (String) -> Unit,
    onUpdateAppPrefs: ((dev.roxy.kryptonplayer.core.model.ApplicationPreferences) -> dev.roxy.kryptonplayer.core.model.ApplicationPreferences) -> Unit,
) {
    SettingsCard(title = "Mochi Color Palette (26 Presets)", subtitle = "Live theme accent across controls & MaterialKolor tokens") {
        val activeId = appPrefs.customThemeValue.ifBlank { DesktopThemePalettes.Default.id }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            DesktopThemePalettes.allPalettes.forEach { palette ->
                val selected = activeId == palette.id
                Surface(
                    onClick = { onSelectPalette(palette.id) },
                    shape = RoundedCornerShape(14.dp),
                    color = if (selected) MochiPalette.ContainerHighest else MochiPalette.ContainerLow,
                    border = BorderStroke(
                        width = if (selected) 1.5.dp else 1.dp,
                        color = if (selected) palette.primary else Color.White.copy(alpha = 0.08f),
                    ),
                    modifier = Modifier.pointerHoverIcon(PointerIcon.Hand),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(20.dp)
                                .clip(CircleShape)
                                .background(palette.primary)
                                .border(1.dp, Color.White.copy(alpha = 0.28f), CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (selected) {
                                Icon(Icons.Rounded.Check, contentDescription = null, tint = Color.Black, modifier = Modifier.size(13.dp))
                            }
                        }
                        Text(
                            text = palette.name,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (selected) Color.White else MochiPalette.OnSurfaceVariant,
                        )
                    }
                }
            }
        }
    }

    SettingsCard(title = "Liquid Glass & Surface Styling", subtitle = "Control backdrop refraction, AMOLED pitch black & typography") {
        SettingsSwitchRow(
            title = "Pitch-Black AMOLED Surfaces",
            subtitle = "Enforce #000000 background and Mochi obsidian cards",
            checked = appPrefs.pureBlack,
            onCheckedChange = { v -> onUpdateAppPrefs { it.copy(pureBlack = v) } },
        )
        SettingsSwitchRow(
            title = "High Contrast Dark",
            subtitle = "Increase dynamic tonal contrast across accent pills",
            checked = appPrefs.useHighContrastDarkTheme,
            onCheckedChange = { v -> onUpdateAppPrefs { it.copy(useHighContrastDarkTheme = v) } },
        )
        SettingsSwitchRow(
            title = "Ambient Mesh Glow Background",
            subtitle = "Subtle radial theme glow behind pitch-black panels",
            checked = appPrefs.enableMeshBackground,
            onCheckedChange = { v -> onUpdateAppPrefs { it.copy(enableMeshBackground = v) } },
        )
        SettingsSwitchRow(
            title = "Disable Liquid Glass Blur",
            subtitle = "Use solid frosted obsidian fallback if preferring crisp edges",
            checked = appPrefs.disableBlur,
            onCheckedChange = { v -> onUpdateAppPrefs { it.copy(disableBlur = v) } },
        )
        SettingsSwitchRow(
            title = "Use System Font Instead of Inter",
            subtitle = "Switch between Krypton Inter typeface and Windows Segoe UI",
            checked = appPrefs.useSystemFont,
            onCheckedChange = { v -> onUpdateAppPrefs { it.copy(useSystemFont = v) } },
        )

        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Liquid Glass Blur Radius", style = MaterialTheme.typography.titleSmall, color = Color.White)
                Text("${appPrefs.blurRadius.toInt()} dp", style = MaterialTheme.typography.labelMedium, color = MochiPalette.AmberLaser)
            }
            Slider(
                value = appPrefs.blurRadius.coerceIn(4f, 48f),
                onValueChange = { r -> onUpdateAppPrefs { it.copy(blurRadius = r) } },
                valueRange = 4f..48f,
                colors = SliderDefaults.colors(
                    thumbColor = Color.White,
                    activeTrackColor = Color.White,
                    inactiveTrackColor = Color.White.copy(alpha = 0.16f),
                ),
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PlaybackSettingsSection(
    playerPrefs: dev.roxy.kryptonplayer.core.model.PlayerPreferences,
    mpvSnapshot: dev.roxy.kryptonplayer.desktop.core.DesktopPlaybackSnapshot,
    onUpdatePlayerPrefs: ((dev.roxy.kryptonplayer.core.model.PlayerPreferences) -> dev.roxy.kryptonplayer.core.model.PlayerPreferences) -> Unit,
    onSetAnime4K: (DesktopAnime4KMode, DesktopAnime4KQuality) -> Unit,
    onSetSpeed: (Float) -> Unit,
    onSetLoopMode: (LoopMode) -> Unit,
    onSetSkipSilence: (Boolean) -> Unit,
) {
    SettingsCard(title = "Anime4K & ArtCNN GLSL Shaders", subtitle = "Real-time libmpv upscaling & restoration") {
        Text("Shader Mode", style = MaterialTheme.typography.labelMedium, color = MochiPalette.OnSurfaceVariant)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            DesktopAnime4KMode.entries.forEach { mode ->
                MochiPillButton(
                    text = mode.displayName,
                    selected = mpvSnapshot.anime4kMode == mode,
                    onClick = { onSetAnime4K(mode, mpvSnapshot.anime4kQuality) },
                )
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text("Shader Quality", style = MaterialTheme.typography.labelMedium, color = MochiPalette.OnSurfaceVariant)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DesktopAnime4KQuality.entries.forEach { q ->
                MochiPillButton(
                    text = q.displayName,
                    selected = mpvSnapshot.anime4kQuality == q,
                    onClick = { onSetAnime4K(mpvSnapshot.anime4kMode, q) },
                )
            }
        }
    }

    SettingsCard(title = "Playback Behavior", subtitle = "Speed, looping, resume & audio boost") {
        Text("Default Playback Speed", style = MaterialTheme.typography.labelMedium, color = MochiPalette.OnSurfaceVariant)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f).forEach { spd ->
                MochiPillButton(
                    text = "${spd}x",
                    selected = playerPrefs.defaultPlaybackSpeed == spd,
                    onClick = { onSetSpeed(spd) },
                )
            }
        }

        Spacer(modifier = Modifier.height(6.dp))
        Text("Loop / Repeat Mode", style = MaterialTheme.typography.labelMedium, color = MochiPalette.OnSurfaceVariant)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            LoopMode.entries.forEach { mode ->
                MochiPillButton(
                    text = mode.name,
                    selected = playerPrefs.loopMode == mode,
                    onClick = { onSetLoopMode(mode) },
                )
            }
        }

        SettingsSwitchRow(
            title = "Resume From Last Position",
            subtitle = "Remember timestamp automatically across local and cloud videos",
            checked = playerPrefs.resume == Resume.YES,
            onCheckedChange = { v -> onUpdatePlayerPrefs { it.copy(resume = if (v) Resume.YES else Resume.NO) } },
        )
        SettingsSwitchRow(
            title = "Autoplay Next Item",
            subtitle = "Continue automatically through playlists",
            checked = playerPrefs.autoplay,
            onCheckedChange = { v -> onUpdatePlayerPrefs { it.copy(autoplay = v) } },
        )
        SettingsSwitchRow(
            title = "200% Volume Boost",
            subtitle = "Allow WASAPI software amplification up to 200%",
            checked = playerPrefs.enableVolumeBoost,
            onCheckedChange = { v -> onUpdatePlayerPrefs { it.copy(enableVolumeBoost = v) } },
        )
        SettingsSwitchRow(
            title = "Skip Silence Audio Filter",
            subtitle = "Trim silent pauses during podcasts or lectures",
            checked = mpvSnapshot.skipSilenceEnabled,
            onCheckedChange = onSetSkipSilence,
        )

        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Seek Increment", style = MaterialTheme.typography.titleSmall, color = Color.White)
                Text("${playerPrefs.seekIncrement}s", style = MaterialTheme.typography.labelMedium, color = MochiPalette.AmberLaser)
            }
            Slider(
                value = playerPrefs.seekIncrement.toFloat().coerceIn(5f, 60f),
                onValueChange = { s -> onUpdatePlayerPrefs { it.copy(seekIncrement = s.toInt()) } },
                valueRange = 5f..60f,
                colors = SliderDefaults.colors(
                    thumbColor = Color.White,
                    activeTrackColor = Color.White,
                    inactiveTrackColor = Color.White.copy(alpha = 0.16f),
                ),
            )
        }

        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("HUD Auto-Hide Timeout", style = MaterialTheme.typography.titleSmall, color = Color.White)
                Text("${playerPrefs.controllerAutoHideTimeout}s", style = MaterialTheme.typography.labelMedium, color = MochiPalette.AmberLaser)
            }
            Slider(
                value = playerPrefs.controllerAutoHideTimeout.toFloat().coerceIn(2f, 15f),
                onValueChange = { s -> onUpdatePlayerPrefs { it.copy(controllerAutoHideTimeout = s.toInt()) } },
                valueRange = 2f..15f,
                colors = SliderDefaults.colors(
                    thumbColor = Color.White,
                    activeTrackColor = Color.White,
                    inactiveTrackColor = Color.White.copy(alpha = 0.16f),
                ),
            )
        }
    }
}

@Composable
private fun StorageSettingsSection(
    defaultRoots: List<String>,
    customFolders: List<String>,
    onAddFolder: () -> Unit,
    onRemoveFolder: (String) -> Unit,
    onRefreshScan: () -> Unit,
    onOpenDataFolder: () -> Unit,
    onExportDumpLog: () -> Unit,
) {
    SettingsCard(title = "Windows Media Folders", subtitle = "Folders scanned for videos and companion subtitles") {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            MochiPillButton("Add Windows Folder", icon = Icons.Rounded.CreateNewFolder, selected = true, onClick = onAddFolder)
            MochiPillButton("Refresh Library Scan", icon = Icons.Rounded.Refresh, onClick = onRefreshScan)
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text("Default System Roots", style = MaterialTheme.typography.labelMedium, color = MochiPalette.OnSurfaceVariant)
        defaultRoots.forEach { path ->
            Text("• $path", style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.85f))
        }

        if (customFolders.isNotEmpty()) {
            Spacer(modifier = Modifier.height(6.dp))
            Text("Custom Folders", style = MaterialTheme.typography.labelMedium, color = MochiPalette.OnSurfaceVariant)
            customFolders.forEach { path ->
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MochiPalette.ContainerLow,
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.08f)),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(path, style = MaterialTheme.typography.bodySmall, color = Color.White, modifier = Modifier.weight(1f))
                        IconButton(onClick = { onRemoveFolder(path) }, modifier = Modifier.size(28.dp)) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = "Remove", tint = MochiPalette.DestructiveAccent)
                        }
                    }
                }
            }
        }
    }

    SettingsCard(title = "Store-Safe App Data & Diagnostics", subtitle = "All datastores, TDLib sessions, shaders & logs live in %LOCALAPPDATA%\\KryptonPlayer") {
        Text(
            text = "Root: ${DesktopPaths.rootDir.absolutePath}\nShaders: ${DesktopPaths.shadersDir.absolutePath}\nLogs: ${DesktopPaths.logsDir.absolutePath}",
            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
            color = MochiPalette.OnSurfaceVariant,
        )
        Spacer(modifier = Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            MochiPillButton("Open Data Folder", icon = Icons.Rounded.FolderOpen, onClick = onOpenDataFolder)
            MochiPillButton("Generate & Copy Dump Log", icon = Icons.Rounded.BugReport, onClick = onExportDumpLog)
        }
    }
}

@Composable
private fun ShortcutsSettingsSection(
    customShortcuts: Map<String, String>,
    onRebindClick: (DesktopShortcutSpec) -> Unit,
    onResetDefaults: () -> Unit,
) {
    SettingsCard(title = "Desktop Player Shortcuts", subtitle = "Click any action below and press a key to customize") {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
        ) {
            OutlinedButton(
                onClick = onResetDefaults,
                shape = RoundedCornerShape(50),
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.2f)),
                modifier = Modifier.pointerHoverIcon(PointerIcon.Hand),
            ) {
                Text("Reset Defaults", color = Color.White, style = MaterialTheme.typography.labelMedium)
            }
        }

        DesktopShortcutCatalog.entries.forEachIndexed { idx, spec ->
            val currentKey = DesktopShortcutCatalog.keyFor(spec.actionId, customShortcuts)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .pointerHoverIcon(PointerIcon.Hand)
                    .clickable { onRebindClick(spec) }
                    .padding(horizontal = 10.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(spec.label, style = MaterialTheme.typography.bodyMedium, color = Color.White)
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MochiPalette.ContainerHighest,
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f)),
                ) {
                    Text(
                        text = currentKey,
                        style = MaterialTheme.typography.labelMedium.copy(fontFamily = FontFamily.Monospace),
                        color = MochiPalette.AmberLaser,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                    )
                }
            }
            if (idx < DesktopShortcutCatalog.entries.lastIndex) {
                HorizontalDivider(color = MochiPalette.Divider)
            }
        }
    }
}

@Composable
private fun AboutSettingsSection(
    onCheckForUpdates: () -> Unit,
) {
    SettingsCard(title = "Krypton Player Desktop", subtitle = "Mochi Obsidian + Kyant Liquid Glass Edition") {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Image(
                painter = painterResource(Res.drawable.logo),
                contentDescription = "Krypton Logo",
                modifier = Modifier.size(64.dp).clip(RoundedCornerShape(16.dp)),
            )
            Image(
                painter = painterResource(Res.drawable.img_krypton_mascot),
                contentDescription = "Krypton Mascot",
                modifier = Modifier.size(64.dp).clip(RoundedCornerShape(16.dp)),
            )
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "Version ${DesktopBuildConfig.APP_VERSION_NAME} (${DesktopBuildConfig.APP_VERSION_CODE})",
                    style = MaterialTheme.typography.titleMedium,
                    color = Color.White,
                )
                Text(
                    text = "Agni Core v${AgniCoreEngine.version()} • Native Active: ${AgniCoreEngine.isNativeActive()}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MochiPalette.OnSurfaceVariant,
                )
                Text(
                    text = "libmpv JNA Software/D3D11VA + TDLib MTProto",
                    style = MaterialTheme.typography.bodySmall,
                    color = MochiPalette.OnSurfaceVariant,
                )
            }
        }

        Spacer(modifier = Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(
                onClick = onCheckForUpdates,
                shape = RoundedCornerShape(50),
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color.White,
                    contentColor = Color(0xFF0D0D10),
                ),
                modifier = Modifier.pointerHoverIcon(PointerIcon.Hand),
            ) {
                Icon(Icons.Rounded.SystemUpdate, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Check GitHub Updates", fontWeight = FontWeight.SemiBold)
            }
            OutlinedButton(
                onClick = { openUrlInBrowser("https://github.com/RoxyBasicNeedBot/Krypton-Player") },
                shape = RoundedCornerShape(50),
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.22f)),
                modifier = Modifier.pointerHoverIcon(PointerIcon.Hand),
            ) {
                Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("GitHub Repo", color = Color.White)
            }
        }
    }

    DesktopGlassCard(shape = RoundedCornerShape(20.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Image(
                painter = painterResource(Res.drawable.dev_profile),
                contentDescription = "RoxyBasicNeedBot",
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(52.dp)
                    .clip(CircleShape)
                    .border(1.5.dp, Color.White.copy(alpha = 0.2f), CircleShape),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text("Developed by RoxyBasicNeedBot", style = MaterialTheme.typography.titleSmall, color = Color.White)
                Text(
                    text = "Crafted with Compose Multiplatform, Skia & Liquid Glass",
                    style = MaterialTheme.typography.bodySmall,
                    color = MochiPalette.OnSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun SettingsCard(
    title: String,
    subtitle: String,
    content: @Composable () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MochiPalette.SurfaceVariant,
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.08f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Column {
                Text(title, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), color = Color.White)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MochiPalette.OnSurfaceVariant)
            }
            HorizontalDivider(color = MochiPalette.Divider)
            content()
        }
    }
}

@Composable
private fun SettingsSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .pointerHoverIcon(PointerIcon.Hand)
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = Color.White)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MochiPalette.OnSurfaceVariant)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = Color(0xFF7B808E),
                uncheckedThumbColor = Color(0xFF8E93A0),
                uncheckedTrackColor = Color.Transparent,
                uncheckedBorderColor = Color(0xFF8E93A0).copy(alpha = 0.45f),
            ),
        )
    }
}

@Composable
private fun ShortcutCaptureDialog(
    spec: DesktopShortcutSpec,
    onKeyCaptured: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val guard = LocalKeyboardInputGuard.current
    val focusRequester = remember { FocusRequester() }

    DisposableEffect(guard) {
        guard.activeInputCount += 1
        onDispose {
            guard.activeInputCount = (guard.activeInputCount - 1).coerceAtLeast(0)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MochiPalette.SheetBackground,
        shape = RoundedCornerShape(22.dp),
        title = { Text("Rebind: ${spec.label}", color = Color.White) },
        text = {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focusRequester)
                    .onPreviewKeyEvent { ev ->
                        if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                        if (ev.key == Key.Escape) {
                            onDismiss()
                            return@onPreviewKeyEvent true
                        }
                        val label = DesktopShortcutCatalog.formatComposeKey(ev.key)
                        if (label != null) {
                            onKeyCaptured(label)
                            true
                        } else {
                            false
                        }
                    },
            ) {
                Text(
                    text = "Press any letter, number, Space, Arrow, or Function key (Esc to cancel).",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MochiPalette.OnSurfaceVariant,
                )
            }
            LaunchedEffect(Unit) {
                focusRequester.requestFocus()
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = MochiPalette.OnSurfaceVariant)
            }
        },
    )
}
