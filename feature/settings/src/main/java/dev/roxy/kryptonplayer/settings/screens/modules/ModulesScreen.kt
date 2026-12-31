// Ported & adapted from Mochy Music v10.6.7 (079c5e5d), GPL-3.0:
// https://github.com/realidkroo/Mochy-Music
//   - ui/screens/settings/modules/ModulesScreen.kt
//   - ui/screens/settings/modules/ModuleParts.kt
//   - ui/screens/settings/modules/FlairRow.kt
//   - ui/component/HubCards.kt & TouchFeedback.kt
//   - ui/tv/TvWelcome.kt (TvMascot idle motion)
package dev.roxy.kryptonplayer.settings.screens.modules

import android.widget.Toast
import androidx.annotation.DrawableRes
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import dev.roxy.kryptonplayer.core.data.modules.KryptonActiveLook
import dev.roxy.kryptonplayer.core.data.modules.KryptonModuleCategory
import dev.roxy.kryptonplayer.core.data.modules.KryptonModuleEntry
import dev.roxy.kryptonplayer.core.data.modules.KryptonModuleOrigin
import dev.roxy.kryptonplayer.core.ui.modules.LocalKryptonActiveLook
import dev.roxy.kryptonplayer.settings.navigation.PendingModuleImport
import dev.roxy.kryptonplayer.core.ui.components.HapticCue
import dev.roxy.kryptonplayer.core.ui.components.LocalMochyHaptics
import dev.roxy.kryptonplayer.core.ui.components.MochiActionBottomSheet
import dev.roxy.kryptonplayer.core.ui.components.MochiActionSheetHeader
import dev.roxy.kryptonplayer.core.ui.components.MochyBetaBadge
import dev.roxy.kryptonplayer.core.ui.theme.JioHotstarFontFamily
import dev.roxy.kryptonplayer.feature.settings.R as SettingsR
import java.io.File
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal val HubTileColor = Color(0xFF1A1A1D)
internal val ModuleRowColor = Color(0xFF131314)
internal val ModuleMutedText = Color(0xFF8A8A8E)
internal val StatusOn = Color(0xFF30D158)
internal val StatusOff = Color(0xFF5C5C63)
internal val LooksYellow = Color(0xFFF2D14B)
internal val RemoveTint = Color(0xFFFF8A80)
internal val RemoveBg = Color(0x33FF453A)

private val HubShelves = listOf(
    KryptonModuleCategory.LOOKS,
    KryptonModuleCategory.SOURCES,
    KryptonModuleCategory.SUBTITLES,
    KryptonModuleCategory.TOOLS,
)

@Composable
fun ModulesScreen(
    onNavigateUp: () -> Unit,
    onCategoryClick: (String) -> Unit,
    onModuleClick: (String) -> Unit,
    onStoreClick: () -> Unit = {},
    viewModel: ModulesViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val entries by viewModel.entries.collectAsStateWithLifecycle()
    val activeLook by viewModel.activeLook.collectAsStateWithLifecycle()
    val statusMessage by viewModel.statusMessage.collectAsStateWithLifecycle()

    var showFindSheet by remember { mutableStateOf(false) }
    var incomingImportUri by remember { mutableStateOf<android.net.Uri?>(null) }
    var showGuideSheet by remember { mutableStateOf(false) }
    val pendingSharedUri by PendingModuleImport.pendingUri.collectAsStateWithLifecycle()

    LaunchedEffect(pendingSharedUri) {
        if (pendingSharedUri != null) {
            val consumed = PendingModuleImport.consume()
            if (consumed != null) {
                incomingImportUri = consumed
                showFindSheet = true
            }
        }
    }

    LaunchedEffect(statusMessage) {
        val message = statusMessage ?: return@LaunchedEffect
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
        viewModel.clearStatusMessage()
    }

    val counts = remember(entries) {
        entries.groupingBy { it.category }.eachCount()
    }
    val activeLookId = remember(activeLook, entries) {
        activeLook.moduleId
            ?: entries.firstOrNull { it.enabled && it.isLookModule }?.id
    }
    val localLook = LocalKryptonActiveLook.current
    val hubBg = localLook.backgroundColorArgb?.let { Color(it) } ?: Color.Black
    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(hubBg),
    ) {
        val columns = when {
            maxWidth >= 900.dp -> 4
            maxWidth >= 600.dp -> 3
            else -> 2
        }
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .widthIn(max = 1000.dp)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(
                    start = 20.dp,
                    end = 20.dp,
                    top = top + 12.dp,
                    bottom = bottom + 120.dp,
                ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            HubBack(onClick = onNavigateUp)

            Row(
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.padding(top = 10.dp, bottom = 8.dp),
            ) {
                Text(
                    text = "Module\nManager",
                    fontFamily = JioHotstarFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 44.sp,
                    lineHeight = 46.sp,
                    letterSpacing = (-0.03).em,
                    color = Color.White,
                    modifier = Modifier.weight(1f, fill = false),
                )
                MochyBetaBadge(
                    label = "BETA",
                    modifier = Modifier.padding(top = 12.dp),
                )
            }

            WideHubCard(
                title = "Add modules",
                leading = { ModuleBoxMascot() },
                onClick = { showFindSheet = true },
            )

            WideHubCard(
                title = "Module Store",
                subtitle = "Trending, search & Topic #713",
                leading = {
                    Box(
                        modifier = Modifier
                            .size(50.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(Color(0xFF2AABEE).copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            painter = painterResource(SettingsR.drawable.mochy10_telegram),
                            contentDescription = null,
                            tint = Color(0xFF2AABEE),
                            modifier = Modifier.size(26.dp),
                        )
                    }
                },
                trailing = {
                    Icon(
                        painter = painterResource(SettingsR.drawable.mochy10_chevron_right),
                        contentDescription = null,
                        tint = ModuleMutedText,
                        modifier = Modifier.size(20.dp),
                    )
                },
                onClick = onStoreClick,
                minHeight = 76.dp,
            )

            HubShelves.chunked(columns).forEach { row ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Min),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    row.forEach { category ->
                        ShelfTile(
                            category = category,
                            count = counts[category] ?: 0,
                            onClick = { onCategoryClick(category.wire) },
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight(),
                        )
                    }
                    if (row.size < columns) {
                        repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }

            ActiveLookCard(
                activeLook = activeLook,
                onClick = {
                    val targetId = activeLookId
                    if (targetId != null) {
                        onModuleClick(targetId)
                    } else {
                        onCategoryClick(KryptonModuleCategory.LOOKS.wire)
                    }
                },
            )

            Text(
                text = "Module guide",
                fontFamily = JioHotstarFontFamily,
                fontSize = 12.sp,
                color = ModuleMutedText,
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .clip(CircleShape)
                    .clickable { showGuideSheet = true }
                    .padding(10.dp),
            )
        }
    }

    if (showFindSheet) {
        FindModulesSheet(
            viewModel = viewModel,
            initialUri = incomingImportUri,
            onInitialUriConsumed = { incomingImportUri = null },
            onOpenStore = onStoreClick,
            onDismiss = {
                incomingImportUri = null
                showFindSheet = false
            },
            onAdded = { moduleId ->
                incomingImportUri = null
                showFindSheet = false
                onModuleClick(moduleId)
            },
        )
    }

    if (showGuideSheet) {
        ModuleGuideSheet(onDismiss = { showGuideSheet = false })
    }
}

@Composable
private fun HubBack(onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier = Modifier
            .size(40.dp)
            .mochyPressBounce(interaction, pressedScale = 0.92f)
            .clip(CircleShape)
            .background(Color(0xFF1F1F23))
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(SettingsR.drawable.mochy10_arrow_back),
            contentDescription = "Back",
            tint = Color.White,
            modifier = Modifier.size(18.dp),
        )
    }
}

@Composable
private fun ModuleBoxMascot() {
    val arrive = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        delay(60)
        arrive.animateTo(
            targetValue = 1f,
            animationSpec = spring(dampingRatio = 0.58f, stiffness = 140f),
        )
    }
    val idle = rememberInfiniteTransition(label = "moduleBoxIdle")
    val bob by idle.animateFloat(
        initialValue = -1f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2600, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "moduleBoxBob",
    )
    val sway by idle.animateFloat(
        initialValue = -1f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3700, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "moduleBoxSway",
    )
    ModuleStickerVideo(
        rawRes = SettingsR.raw.module_mascot_sticker,
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier
            .size(62.dp)
            .graphicsLayer {
                val p = arrive.value
                transformOrigin = TransformOrigin(0.5f, 1f)
                val popScale = 0.82f + 0.18f * p
                scaleX = popScale
                scaleY = popScale
                translationY = (1f - p) * 8.dp.toPx() + bob * 1.8.dp.toPx()
                rotationZ = (1f - p) * -5f + sway * 1.0f
                alpha = p.coerceIn(0f, 1f)
            },
    )
}

@Composable
private fun WideHubCard(
    title: String,
    leading: @Composable () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    minHeight: Dp = 82.dp,
    subtitle: String? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    val interaction = remember { MutableInteractionSource() }
    val localLook = LocalKryptonActiveLook.current
    val cardColor = localLook.surfaceColorArgb?.let { Color(it) } ?: HubTileColor
    val cardCorner = localLook.cardCornerDp?.dp ?: 24.dp
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = minHeight)
            .mochyPressBounce(interaction, pressedScale = 0.97f)
            .clip(RoundedCornerShape(cardCorner))
            .background(cardColor)
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = 18.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier.size(66.dp),
            contentAlignment = Alignment.Center,
        ) {
            leading()
        }
        Spacer(Modifier.width(16.dp))
        Column(modifier = Modifier.weight(1f)) {
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    fontFamily = JioHotstarFontFamily,
                    fontWeight = FontWeight.Medium,
                    fontSize = 12.sp,
                    color = ModuleMutedText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                text = title,
                fontFamily = JioHotstarFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = if (subtitle.isNullOrBlank()) 23.sp else 20.sp,
                letterSpacing = (-0.02).em,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (trailing != null) {
            Spacer(Modifier.width(10.dp))
            trailing()
        }
    }
}

@Composable
private fun ActiveLookCard(
    activeLook: KryptonActiveLook,
    onClick: () -> Unit,
) {
    val accentColor = remember(activeLook.accentColorArgb) {
        activeLook.accentColorArgb?.let { Color(it) } ?: Color(0xFFE5E5EA)
    }
    WideHubCard(
        title = activeLook.moduleName ?: "No active look",
        subtitle = if (activeLook.moduleName != null) "Active look" else "Tap to add or enable",
        minHeight = 76.dp,
        leading = {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(accentColor.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .size(16.dp)
                        .clip(CircleShape)
                        .background(accentColor),
                )
            }
        },
        trailing = {
            Icon(
                painter = painterResource(SettingsR.drawable.mochy10_chevron_right),
                contentDescription = null,
                tint = Color.White.copy(alpha = 0.45f),
                modifier = Modifier.size(18.dp),
            )
        },
        onClick = onClick,
    )
}

@Composable
private fun ShelfTile(
    category: KryptonModuleCategory,
    count: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interaction = remember { MutableInteractionSource() }
    val localLook = LocalKryptonActiveLook.current
    val cardColor = localLook.surfaceColorArgb?.let { Color(it) } ?: HubTileColor
    val cardCorner = localLook.cardCornerDp?.dp ?: 22.dp
    Row(
        modifier = modifier
            .heightIn(min = 78.dp)
            .mochyPressBounce(interaction, pressedScale = 0.97f)
            .clip(RoundedCornerShape(cardCorner))
            .background(cardColor)
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painter = painterResource(categoryIconRes(category)),
            contentDescription = null,
            tint = categoryTint(category),
            modifier = Modifier.size(30.dp),
        )
        Spacer(Modifier.width(12.dp))
        Column {
            Text(
                text = category.label,
                fontFamily = JioHotstarFontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 15.sp,
                lineHeight = 18.sp,
                color = Color.White,
                maxLines = 2,
            )
            Text(
                text = moduleCountLabel(count),
                fontFamily = JioHotstarFontFamily,
                fontSize = 11.sp,
                color = ModuleMutedText,
            )
        }
    }
}

@Composable
private fun ModuleGuideSheet(onDismiss: () -> Unit) {
    MochiActionBottomSheet(onDismissRequest = onDismiss) {
        MochiActionSheetHeader(
            title = "Module guide",
            subtitle = "How modules work in Krypton Player",
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            GuideLine("Import modules from a .zip pack, GitHub repo link (including .git), release URL, or manifest.json URL.")
            GuideLine("Open any installed module to customize its options, shaders, and live look settings.")
            GuideLine("Modules are declarative & zero-code — they never run executable code.")
        }
        Spacer(Modifier.height(6.dp))
        SheetGoBackButton(text = "Done", onClick = onDismiss)
    }
}

@Composable
private fun GuideLine(text: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top,
    ) {
        Box(
            modifier = Modifier
                .padding(top = 7.dp)
                .size(5.dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.55f)),
        )
        Spacer(Modifier.width(10.dp))
        Text(
            text = text,
            fontFamily = JioHotstarFontFamily,
            fontSize = 14.sp,
            lineHeight = 20.sp,
            color = Color.White.copy(alpha = 0.85f),
        )
    }
}

@Composable
internal fun Modifier.mochyPressBounce(
    interactionSource: InteractionSource,
    pressedScale: Float = 0.97f,
): Modifier {
    val haptics = LocalMochyHaptics.current
    val scale = remember { Animatable(1f) }
    LaunchedEffect(interactionSource, pressedScale) {
        var pressed = 0
        interactionSource.interactions.collect { interaction ->
            when (interaction) {
                is PressInteraction.Press -> {
                    pressed++
                    haptics.play(HapticCue.TAP)
                    launch {
                        scale.animateTo(
                            targetValue = pressedScale,
                            animationSpec = spring(dampingRatio = 1f, stiffness = 1600f),
                        )
                    }
                }
                is PressInteraction.Release, is PressInteraction.Cancel -> {
                    pressed = (pressed - 1).coerceAtLeast(0)
                    if (pressed == 0) {
                        launch {
                            if (scale.value > pressedScale + 0.03f) {
                                scale.animateTo(pressedScale, tween(70))
                            }
                            scale.animateTo(
                                targetValue = 1f,
                                animationSpec = spring(dampingRatio = 0.38f, stiffness = 520f),
                            )
                        }
                    }
                }
            }
        }
    }
    return graphicsLayer {
        scaleX = scale.value
        scaleY = scale.value
    }
}

@DrawableRes
internal fun categoryIconRes(category: KryptonModuleCategory): Int = when (category) {
    KryptonModuleCategory.LOOKS -> SettingsR.drawable.mochy10_sparks
    KryptonModuleCategory.SOURCES -> SettingsR.drawable.mochy10_network_node
    KryptonModuleCategory.SUBTITLES -> SettingsR.drawable.mochy10_translate
    KryptonModuleCategory.TOOLS -> SettingsR.drawable.mochy10_puzzle
}

internal fun categoryTint(category: KryptonModuleCategory): Color = when (category) {
    KryptonModuleCategory.LOOKS -> LooksYellow
    else -> Color.White
}

internal fun moduleCountLabel(count: Int): String =
    if (count == 1) "1 module" else "$count modules"

internal fun parseModuleHexColor(raw: String?): Color? =
    dev.roxy.kryptonplayer.core.data.modules.parseModuleHexArgb(raw)?.let { Color(it) }

internal fun moduleAccentColor(entry: KryptonModuleEntry): Color =
    parseModuleHexColor(entry.colors.accentHex)
        ?: when (entry.category) {
            KryptonModuleCategory.LOOKS -> if (entry.isBuiltIn) Color(0xFF8E8E93) else LooksYellow
            else -> Color(0xFF8E8E93)
        }

internal fun moduleArtModel(pathOrUrl: String?): Any? {
    val raw = pathOrUrl?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    return when {
        raw == "res://builtin_subtitle_animation_icon" -> SettingsR.drawable.builtin_subtitle_animation_icon
        raw == "res://builtin_subtitle_animation_banner" -> SettingsR.drawable.builtin_subtitle_animation_banner
        raw.startsWith("https://", ignoreCase = true) -> raw
        else -> {
            val file = File(raw)
            val canonical = runCatching { file.canonicalPath }.getOrNull() ?: return null
            if (canonical.contains("${File.separator}files${File.separator}krypton_modules${File.separator}") && file.isFile) file else null
        }
    }
}

internal fun displayModuleFlairs(entry: KryptonModuleEntry): List<String> = buildList {
    if (entry.origin == KryptonModuleOrigin.BUILT_IN && entry.flairs.none { it.equals("Built-in", ignoreCase = true) }) {
        add("Built-in")
    }
    entry.flairs.forEach { raw ->
        val cleaned = raw.trim()
        if (cleaned.isNotEmpty() && none { it.equals(cleaned, ignoreCase = true) }) {
            add(cleaned)
        }
    }
}.take(4)

@Composable
internal fun ModuleLogo(
    entry: KryptonModuleEntry,
    size: Dp = 56.dp,
    cornerRatio: Float = 0.24f,
) {
    val context = LocalContext.current
    val model = remember(entry.iconPath) { moduleArtModel(entry.iconPath) }
    var loadFailed by remember(model) { mutableStateOf(false) }
    val shape = RoundedCornerShape(size * cornerRatio)

    Box(
        modifier = Modifier
            .size(size)
            .clip(shape)
            .background(Color(0xFF232327)),
        contentAlignment = Alignment.Center,
    ) {
        if (model != null && !loadFailed) {
            AsyncImage(
                model = ImageRequest.Builder(context)
                    .data(model)
                    .crossfade(true)
                    .build(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                onError = { loadFailed = true },
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Icon(
                painter = painterResource(categoryIconRes(entry.category)),
                contentDescription = null,
                tint = parseModuleHexColor(entry.colors.accentHex) ?: categoryTint(entry.category),
                modifier = Modifier.size(size * 0.48f),
            )
        }
    }
}

@Composable
internal fun ModuleStatusDot(
    color: Color,
    size: Dp = 7.dp,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(color),
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ModuleFlairRow(
    flairs: List<String>,
    modifier: Modifier = Modifier,
    small: Boolean = false,
    wrap: Boolean = false,
) {
    if (flairs.isEmpty()) return
    if (wrap) {
        FlowRow(
            modifier = modifier,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            flairs.forEach { flair -> ModuleFlairPill(flair, small = small) }
        }
    } else {
        Row(
            modifier = modifier,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            flairs.forEach { flair -> ModuleFlairPill(flair, small = small) }
        }
    }
}

@Composable
internal fun ModuleFlairPill(
    label: String,
    small: Boolean = false,
) {
    val isGreen = remember(label) {
        when (label.lowercase()) {
            "built-in", "default", "official", "verified" -> true
            else -> false
        }
    }
    val fill = if (isGreen) Color(0xFF1F3B2C) else Color(0xFF2A2A2D)
    val ink = if (isGreen) Color(0xFF69F0AE) else Color(0xFFB8B8BE)
    Text(
        text = label,
        color = ink,
        fontFamily = JioHotstarFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = if (small) 9.sp else 10.sp,
        lineHeight = if (small) 11.sp else 12.sp,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier
            .clip(CircleShape)
            .background(fill)
            .padding(horizontal = if (small) 7.dp else 8.dp, vertical = 2.dp),
    )
}
