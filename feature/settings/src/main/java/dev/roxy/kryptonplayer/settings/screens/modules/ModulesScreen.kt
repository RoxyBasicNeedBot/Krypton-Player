// Module Manager Hub styled with Mochy Music v10.6.7 (079c5e5d) textures & card choreography, GPL-3.0:
// https://github.com/realidkroo/Mochy-Music
package dev.roxy.kryptonplayer.settings.screens.modules

import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.DrawableRes
import androidx.annotation.RawRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.airbnb.lottie.compose.LottieAnimation
import com.airbnb.lottie.compose.LottieCompositionSpec
import com.airbnb.lottie.compose.LottieConstants
import com.airbnb.lottie.compose.animateLottieCompositionAsState
import com.airbnb.lottie.compose.rememberLottieComposition
import dev.roxy.kryptonplayer.core.data.modules.KryptonActiveLook
import dev.roxy.kryptonplayer.core.data.modules.KryptonModuleCategory
import dev.roxy.kryptonplayer.core.data.modules.KryptonModuleEntry
import dev.roxy.kryptonplayer.core.ui.R as CoreR
import dev.roxy.kryptonplayer.core.ui.components.MochiActionBottomSheet
import dev.roxy.kryptonplayer.core.ui.components.MochiActionSheetHeader
import dev.roxy.kryptonplayer.core.ui.components.MochiActionSheetRow
import dev.roxy.kryptonplayer.core.ui.modules.AgslTranspiler
import dev.roxy.kryptonplayer.core.ui.modules.KryptonModuleBackdropPreview
import dev.roxy.kryptonplayer.feature.settings.R as SettingsR
import dev.roxy.kryptonplayer.settings.composables.MochyGlassCard
import dev.roxy.kryptonplayer.settings.composables.MochyStaggeredReveal
import dev.roxy.kryptonplayer.settings.composables.MochyV10Tokens
import dev.roxy.kryptonplayer.settings.composables.mochyDotGrid
import dev.roxy.kryptonplayer.settings.composables.mochyGiantWordmarkColumn
import dev.roxy.kryptonplayer.settings.composables.mochyTactilePress
import dev.roxy.kryptonplayer.settings.composables.rememberMochyV10Time
import dev.roxy.kryptonplayer.settings.composables.settings.MochySubSettingsScaffold
import java.io.File
import kotlinx.coroutines.launch

private val MascotStickers: List<Pair<Int, String>> = listOf(
    CoreR.raw.zoro_cat to "Krypton Neko",
    CoreR.raw.anim_duck_learn to "Shader Builder",
    CoreR.raw.anim_duck_boost to "Turbo Look",
    CoreR.raw.anim_duck_think to "Pack Inspector",
    CoreR.raw.anim_duck_search to "Module Scout",
)

private val ShelfOrder = listOf(
    KryptonModuleCategory.LOOKS,
    KryptonModuleCategory.SOURCES,
    KryptonModuleCategory.SUBTITLES,
    KryptonModuleCategory.TOOLS,
)

private val ShelfCardBg = Color(0xFF1A1A1D)
private val LooksYellow = Color(0xFFF2D14B)
private val SourcesMint = Color(0xFF6EE7B7)
private val SubtitlesSky = Color(0xFF93C5FD)
private val ToolsViolet = Color(0xFFC4B5FD)

@Composable
fun ModulesScreen(
    onNavigateUp: () -> Unit,
    viewModel: ModulesViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val entries by viewModel.entries.collectAsStateWithLifecycle()
    val activeLook by viewModel.activeLook.collectAsStateWithLifecycle()
    val selectedCategory by viewModel.selectedCategory.collectAsStateWithLifecycle()
    val isImporting by viewModel.isImporting.collectAsStateWithLifecycle()
    val statusMessage by viewModel.statusMessage.collectAsStateWithLifecycle()

    var showAddSheet by remember { mutableStateOf(false) }
    var showUrlSheet by remember { mutableStateOf(false) }
    var showGuideSheet by remember { mutableStateOf(false) }
    var selectedModule by remember { mutableStateOf<KryptonModuleEntry?>(null) }

    val zipPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            viewModel.importFromUri(uri)
        }
    }

    LaunchedEffect(statusMessage) {
        val msg = statusMessage ?: return@LaunchedEffect
        Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
        viewModel.clearStatusMessage()
    }

    val counts = remember(entries) {
        entries.groupingBy { it.category }.eachCount()
    }
    val visibleEntries = remember(entries, selectedCategory) {
        if (selectedCategory == null) entries else entries.filter { it.category == selectedCategory }
    }
    val topLookId = activeLook.moduleId

    MochySubSettingsScaffold(
        title = "Modules",
        onBack = onNavigateUp,
    ) {
        // Textured Mochy-style hero banner with giant scrolling wordmark, dot-grid & animated anime mascot.
        MochyStaggeredReveal(index = 0) {
            ModulesMascotHeroCard(
                activeLook = activeLook,
                enabledCount = entries.count { it.enabled },
                totalCount = entries.size,
            )
        }

        Spacer(Modifier.height(14.dp))

        // Featured wide Add Module card matching Mochy's ModulesScreen layout.
        MochyStaggeredReveal(index = 1) {
            AddModuleWideCard(
                isImporting = isImporting,
                onClick = { showAddSheet = true },
            )
        }

        Spacer(Modifier.height(14.dp))

        // 2x2 textured category shelf grid (Looks, Sources, Subtitles, Tools).
        MochyStaggeredReveal(index = 2) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                ShelfOrder.chunked(2).forEach { pair ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(IntrinsicSize.Min),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        pair.forEach { category ->
                            ModuleShelfTile(
                                category = category,
                                count = counts[category] ?: 0,
                                selected = selectedCategory == category,
                                onClick = { viewModel.selectCategory(category) },
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight(),
                            )
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(20.dp))

        // Section heading + active filter clear pill.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = selectedCategory?.label ?: "Installed & Built-in",
                style = MaterialTheme.typography.titleMedium.copy(
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                ),
                color = MochyV10Tokens.SectionHeadingColor,
            )
            if (selectedCategory != null) {
                Text(
                    text = "Show all",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable { viewModel.selectCategory(null) }
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                )
            } else {
                Text(
                    text = "${visibleEntries.size} module${if (visibleEntries.size == 1) "" else "s"}",
                    fontSize = 12.sp,
                    color = MochyV10Tokens.IdCardMutedText,
                )
            }
        }

        Spacer(Modifier.height(8.dp))

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            visibleEntries.forEachIndexed { idx, entry ->
                MochyStaggeredReveal(index = (idx + 3).coerceAtMost(8)) {
                    ModuleEntryCard(
                        entry = entry,
                        isTopLook = entry.isLookModule && entry.enabled && entry.id == topLookId,
                        onToggle = { enabled -> viewModel.setEnabled(entry.id, enabled) },
                        onClick = { selectedModule = entry },
                    )
                }
            }
        }

        Spacer(Modifier.height(18.dp))

        // Footer pill matching Mochy's ModulesScreen action style.
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(Color(0xFF232327))
                    .border(0.75.dp, Color.White.copy(alpha = 0.08f), CircleShape)
                    .clickable { showAddSheet = true }
                    .padding(horizontal = 18.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    painter = painterResource(SettingsR.drawable.mochy10_add),
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "Add module pack",
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.5.sp,
                    color = Color.White,
                )
            }

            Text(
                text = "How module packs work · Zero-code sandbox",
                fontSize = 12.sp,
                color = MochyV10Tokens.IdCardMutedText,
                modifier = Modifier
                    .clip(CircleShape)
                    .clickable { showGuideSheet = true }
                    .padding(horizontal = 12.dp, vertical = 6.dp),
            )
        }
    }

    if (showAddSheet) {
        MochiActionBottomSheet(onDismissRequest = { showAddSheet = false }) {
            MochiActionSheetHeader(
                title = "Add Module",
                subtitle = "Import .kryptonmodule.zip or .mochyymodule.zip packs",
                leading = {
                    Icon(
                        painter = painterResource(SettingsR.drawable.mochy10_puzzle),
                        contentDescription = null,
                        tint = LooksYellow,
                        modifier = Modifier.size(22.dp),
                    )
                },
            )
            MochiActionSheetRow(
                title = "Add from ZIP file",
                painter = painterResource(SettingsR.drawable.mochy10_add),
                onClick = {
                    showAddSheet = false
                    zipPickerLauncher.launch(arrayOf("application/zip", "application/octet-stream", "*/*"))
                },
            )
            MochiActionSheetRow(
                title = "Install from GitHub or HTTPS link",
                painter = painterResource(SettingsR.drawable.mochy10_link),
                onClick = {
                    showAddSheet = false
                    showUrlSheet = true
                },
            )
            MochiActionSheetRow(
                title = "About module security sandbox",
                painter = painterResource(SettingsR.drawable.mochy10_security),
                onClick = {
                    showAddSheet = false
                    showGuideSheet = true
                },
            )
        }
    }

    if (showUrlSheet) {
        InstallFromUrlSheet(
            onDismiss = { showUrlSheet = false },
            onInstall = { url ->
                showUrlSheet = false
                viewModel.importFromUrl(url)
            },
        )
    }

    if (showGuideSheet) {
        ModuleGuideSheet(onDismiss = { showGuideSheet = false })
    }

    selectedModule?.let { current ->
        val fresh = entries.firstOrNull { it.id == current.id } ?: current
        ModuleDetailSheet(
            entry = fresh,
            isTopLook = fresh.isLookModule && fresh.enabled && fresh.id == topLookId,
            shaderSourceProvider = { path -> viewModel.readShaderSource(fresh, path) },
            onToggle = { enabled -> viewModel.setEnabled(fresh.id, enabled) },
            onRaisePriority = {
                viewModel.raisePriority(fresh.id)
                selectedModule = null
            },
            onRemove = {
                viewModel.remove(fresh.id)
                selectedModule = null
            },
            onDismiss = { selectedModule = null },
        )
    }
}

@Composable
private fun ModulesMascotHeroCard(
    activeLook: KryptonActiveLook,
    enabledCount: Int,
    totalCount: Int,
) {
    val haptic = LocalHapticFeedback.current
    val time = rememberMochyV10Time(running = true)
    val measurer = rememberTextMeasurer()
    var stickerIndex by remember { mutableIntStateOf(0) }
    val popScale = remember { Animatable(1f) }
    val popRot = remember { Animatable(0f) }

    val (rawRes, stickerLabel) = MascotStickers[stickerIndex % MascotStickers.size]
    val accent = activeLook.accentColorArgb?.let { Color(it) } ?: MaterialTheme.colorScheme.primary
    val shaderEngineLabel = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        "AGSL API 33+"
    } else {
        "Safe Fallback"
    }

    val infiniteTransition = rememberInfiniteTransition(label = "modules_mascot_float")
    val floatY by infiniteTransition.animateFloat(
        initialValue = -4f,
        targetValue = 4f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2600, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "mascot_y",
    )

    LaunchedEffect(stickerIndex) {
        if (stickerIndex > 0) {
            launch {
                popScale.snapTo(0.80f)
                popScale.animateTo(
                    targetValue = 1f,
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioMediumBouncy,
                        stiffness = Spring.StiffnessMedium,
                    ),
                )
            }
            launch {
                val spin = if (stickerIndex % 2 == 0) 9f else -9f
                popRot.animateTo(spin, tween(95))
                popRot.animateTo(0f, spring(dampingRatio = 0.6f, stiffness = 420f))
            }
        }
    }

    val shape = RoundedCornerShape(26.dp)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 158.dp)
            .clip(shape)
            .background(
                Brush.verticalGradient(
                    colors = listOf(Color(0xFF141519), Color(0xFF0C0D10)),
                ),
            )
            .border(0.8.dp, Color(0xFF282B36).copy(alpha = 0.85f), shape)
            // Exact Mochy v10 dot-grid + giant scrolling wordmark textures
            .mochyGiantWordmarkColumn(
                word = "MODULES",
                time = time,
                measurer = measurer,
                color = { Color(0xFF17181E) },
                centerXFraction = 0.82f,
                fontSizeDp = 128.dp,
                speedDpPerSec = 18.dp,
            )
            .mochyDotGrid(
                color = { Color.White },
                alpha = { 0.055f },
                spacing = 16.dp,
                radius = 1.15.dp,
            )
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
            ) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                stickerIndex += 1
            }
            .padding(horizontal = 18.dp, vertical = 16.dp),
    ) {
        // Soft corner glow tinted by active Look accent.
        Box(
            modifier = Modifier
                .matchParentSize()
                .background(
                    Brush.radialGradient(
                        colors = listOf(accent.copy(alpha = 0.14f), Color.Transparent),
                        radius = 480f,
                    ),
                ),
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.08f))
                        .border(0.6.dp, Color.White.copy(alpha = 0.12f), CircleShape)
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF4ADE80)),
                    )
                    Text(
                        text = "$enabledCount/$totalCount active · $shaderEngineLabel",
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color(0xFFE5E7EB),
                    )
                }

                Text(
                    text = activeLook.moduleName ?: "Krypton Obsidian",
                    fontSize = 22.sp,
                    lineHeight = 25.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.025).em,
                    color = Color.White,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )

                Text(
                    text = "Themes, AGSL glass shaders & providers. Tap mascot to switch sticker.",
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    color = MochyV10Tokens.MutedLabelColor,
                    maxLines = 2,
                )
            }

            // Animated anime mascot stage (defaults to R.raw.zoro_cat + sparkle aura).
            Box(
                modifier = Modifier.size(104.dp),
                contentAlignment = Alignment.Center,
            ) {
                LottieStickerLoop(
                    rawRes = CoreR.raw.anim_telegram_sparkles,
                    sizeDp = 104,
                    alpha = 0.55f,
                    speed = 0.85f,
                )
                Box(
                    modifier = Modifier
                        .size(86.dp)
                        .graphicsLayer {
                            translationY = floatY.dp.toPx()
                            scaleX = popScale.value
                            scaleY = popScale.value
                            rotationZ = popRot.value
                        }
                        .clip(RoundedCornerShape(24.dp))
                        .background(Color(0xFF191B21).copy(alpha = 0.90f))
                        .border(0.8.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(24.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    LottieStickerLoop(
                        rawRes = rawRes,
                        sizeDp = 70,
                        speed = 1f,
                    )
                }
                Text(
                    text = stickerLabel,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Medium,
                    color = Color.White.copy(alpha = 0.72f),
                    maxLines = 1,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .clip(CircleShape)
                        .background(Color(0xCC0D0E12))
                        .padding(horizontal = 7.dp, vertical = 2.dp),
                )
            }
        }
    }
}

@Composable
private fun LottieStickerLoop(
    @RawRes rawRes: Int,
    sizeDp: Int,
    alpha: Float = 1f,
    speed: Float = 1f,
) {
    val composition by rememberLottieComposition(LottieCompositionSpec.RawRes(rawRes))
    val progress by animateLottieCompositionAsState(
        composition = composition,
        iterations = LottieConstants.IterateForever,
        speed = speed,
    )
    val comp = composition ?: return
    LottieAnimation(
        composition = comp,
        progress = { progress },
        modifier = Modifier
            .size(sizeDp.dp)
            .graphicsLayer { this.alpha = alpha },
    )
}

@Composable
private fun AddModuleWideCard(
    isImporting: Boolean,
    onClick: () -> Unit,
) {
    MochyGlassCard(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 82.dp),
        cornerRadius = 24.dp,
        elevated = true,
        enable3DTilt = true,
        onClick = if (isImporting) null else onClick,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .mochyDotGrid(
                    color = { Color.White },
                    alpha = { 0.032f },
                    spacing = 15.dp,
                    radius = 1.0.dp,
                )
                .padding(horizontal = 18.dp, vertical = 14.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Box(
                    modifier = Modifier
                        .size(54.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color(0xFF23252D))
                        .border(0.75.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(16.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    if (isImporting) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(22.dp),
                            strokeWidth = 2.dp,
                            color = LooksYellow,
                        )
                    } else {
                        Icon(
                            painter = painterResource(SettingsR.drawable.mochy10_add),
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(26.dp),
                        )
                    }
                }
                Spacer(Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (isImporting) "Importing module..." else "Add module",
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp,
                        letterSpacing = (-0.02).em,
                        color = Color.White,
                    )
                    Text(
                        text = "Import .kryptonmodule.zip, .mochyymodule.zip, or GitHub URL",
                        fontSize = 12.sp,
                        color = MochyV10Tokens.MutedLabelColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Icon(
                    painter = painterResource(SettingsR.drawable.mochy10_chevron_right),
                    contentDescription = null,
                    tint = Color.White.copy(alpha = 0.55f),
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

@Composable
private fun ModuleShelfTile(
    category: KryptonModuleCategory,
    count: Int,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val borderColor by animateColorAsState(
        targetValue = if (selected) category.tint().copy(alpha = 0.65f) else Color(0xFF262933).copy(alpha = 0.72f),
        animationSpec = spring(stiffness = 460f, dampingRatio = 0.85f),
        label = "shelf_border",
    )
    val shape = RoundedCornerShape(22.dp)
    val interaction = remember { MutableInteractionSource() }
    Row(
        modifier = modifier
            .heightIn(min = 78.dp)
            .mochyTactilePress(interaction)
            .clip(shape)
            .background(if (selected) Color(0xFF22242C) else ShelfCardBg)
            .border(if (selected) 1.dp else 0.75.dp, borderColor, shape)
            .mochyDotGrid(
                color = { if (selected) category.tint() else Color.White },
                alpha = { if (selected) 0.055f else 0.024f },
                spacing = 14.dp,
                radius = 0.95.dp,
            )
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painter = painterResource(category.iconRes()),
            contentDescription = null,
            tint = category.tint(),
            modifier = Modifier.size(28.dp),
        )
        Spacer(Modifier.width(12.dp))
        Column {
            Text(
                text = category.label,
                fontWeight = FontWeight.SemiBold,
                fontSize = 15.sp,
                lineHeight = 18.sp,
                color = Color.White,
                maxLines = 1,
            )
            Text(
                text = "$count ${if (count == 1) "item" else "items"}",
                fontSize = 11.5.sp,
                color = Color(0xFF8A8A8E),
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ModuleEntryCard(
    entry: KryptonModuleEntry,
    isTopLook: Boolean,
    onToggle: (Boolean) -> Unit,
    onClick: () -> Unit,
) {
    val context = LocalContext.current
    val accentHexColor = remember(entry.colors.accentHex) {
        entry.colors.accentHex?.trim()?.removePrefix("#")?.let { hex ->
            when (hex.length) {
                6 -> hex.toLongOrNull(16)?.or(0xFF000000L)?.let { Color(it) }
                8 -> hex.toLongOrNull(16)?.let { Color(it) }
                else -> null
            }
        }
    }

    MochyGlassCard(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = 22.dp,
        enable3DTilt = false,
        onClick = onClick,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Module icon (real zip image via Coil 3, or crisp category vector badge).
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0xFF23252D))
                    .border(0.7.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(14.dp)),
                contentAlignment = Alignment.Center,
            ) {
                val iconFile = entry.iconPath?.let { File(it) }?.takeIf { it.isFile }
                if (iconFile != null) {
                    AsyncImage(
                        model = ImageRequest.Builder(context)
                            .data(iconFile)
                            .crossfade(true)
                            .build(),
                        contentDescription = entry.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Icon(
                        painter = painterResource(entry.category.iconRes()),
                        contentDescription = null,
                        tint = accentHexColor ?: entry.category.tint(),
                        modifier = Modifier.size(22.dp),
                    )
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = entry.name,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (isTopLook) {
                        SmallModuleBadge(text = "Active", bg = Color(0xFF1F4D2A), fg = Color(0xFF6EF087))
                    } else if (entry.shaderValidationErrors.isNotEmpty()) {
                        SmallModuleBadge(text = "Shader blocked", bg = Color(0xFF4A2020), fg = Color(0xFFFCA5A5))
                    }
                }
                Text(
                    text = entry.description,
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    color = MochyV10Tokens.MutedLabelColor,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    SmallModuleBadge(
                        text = "${entry.origin.label} · v${entry.version}",
                        bg = Color.White.copy(alpha = 0.08f),
                        fg = Color(0xFFD1D5DB),
                    )
                    entry.flairs.take(2).forEach { flair ->
                        SmallModuleBadge(
                            text = flair,
                            bg = (accentHexColor ?: entry.category.tint()).copy(alpha = 0.14f),
                            fg = accentHexColor ?: entry.category.tint(),
                        )
                    }
                    if (accentHexColor != null) {
                        Box(
                            modifier = Modifier
                                .size(14.dp)
                                .clip(CircleShape)
                                .background(accentHexColor)
                                .border(1.dp, Color.White.copy(alpha = 0.35f), CircleShape),
                        )
                    }
                }
            }

            MochyModuleSwitch(
                checked = entry.enabled,
                onCheckedChange = onToggle,
                activeColor = accentHexColor ?: Color(0xFF30D158),
            )
        }
    }
}

@Composable
private fun SmallModuleBadge(
    text: String,
    bg: Color,
    fg: Color,
) {
    Text(
        text = text,
        fontSize = 10.sp,
        fontWeight = FontWeight.SemiBold,
        color = fg,
        maxLines = 1,
        modifier = Modifier
            .clip(CircleShape)
            .background(bg)
            .padding(horizontal = 7.dp, vertical = 2.dp),
    )
}

@Composable
private fun MochyModuleSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    activeColor: Color = Color(0xFF30D158),
) {
    val thumbBias by animateFloatAsState(
        targetValue = if (checked) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 460f),
        label = "module_switch_bias",
    )
    val trackColor by animateColorAsState(
        targetValue = if (checked) activeColor else Color(0x5C787880),
        animationSpec = tween(160),
        label = "module_switch_track",
    )
    Box(
        modifier = Modifier
            .width(48.dp)
            .height(28.dp)
            .clip(CircleShape)
            .background(trackColor)
            .clickable { onCheckedChange(!checked) }
            .padding(2.5.dp),
    ) {
        Box(
            modifier = Modifier
                .size(23.dp)
                .graphicsLayer {
                    translationX = thumbBias * 20.dp.toPx()
                }
                .clip(CircleShape)
                .background(Color.White),
        )
    }
}

@Composable
private fun InstallFromUrlSheet(
    onDismiss: () -> Unit,
    onInstall: (String) -> Unit,
) {
    var input by remember { mutableStateOf("") }
    MochiActionBottomSheet(onDismissRequest = onDismiss) {
        MochiActionSheetHeader(
            title = "Install from Link",
            subtitle = "Paste a GitHub repo link or direct HTTPS module ZIP URL",
            leading = {
                Icon(
                    painter = painterResource(SettingsR.drawable.mochy10_link),
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(20.dp),
                )
            },
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            OutlinedTextField(
                value = input,
                onValueChange = { input = it },
                placeholder = { Text("https://github.com/realidkroo/pearmochy", color = Color(0xFF7B7E8A)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = Color.White.copy(alpha = 0.55f),
                    unfocusedBorderColor = Color.White.copy(alpha = 0.16f),
                    focusedTextColor = Color.White,
                    unfocusedTextColor = Color.White,
                    focusedContainerColor = Color(0xFF17181E),
                    unfocusedContainerColor = Color(0xFF17181E),
                ),
            )
            Button(
                onClick = { onInstall(input.trim()) },
                enabled = input.trim().startsWith("https://", ignoreCase = true),
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color.White,
                    contentColor = Color.Black,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp),
            ) {
                Text("Download & Verify", fontWeight = FontWeight.SemiBold)
            }
            Spacer(Modifier.height(6.dp))
        }
    }
}

@Composable
private fun ModuleDetailSheet(
    entry: KryptonModuleEntry,
    isTopLook: Boolean,
    shaderSourceProvider: (String) -> String?,
    onToggle: (Boolean) -> Unit,
    onRaisePriority: () -> Unit,
    onRemove: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val accentColor = remember(entry.colors.accentHex) {
        entry.colors.accentHex?.trim()?.removePrefix("#")?.let { hex ->
            when (hex.length) {
                6 -> hex.toLongOrNull(16)?.or(0xFF000000L)?.let { Color(it) }
                8 -> hex.toLongOrNull(16)?.let { Color(it) }
                else -> null
            }
        } ?: Color(0xFF26E6A8)
    }
    val previewShader = remember(entry.id, entry.backdropShaderFile) {
        entry.backdropShaderFile?.let(shaderSourceProvider)
    }
    val glesCompatible = remember(entry.shaderFiles) {
        entry.shaderFiles.count { path ->
            val src = shaderSourceProvider(path)
            src != null && AgslTranspiler.transpile(src) != null
        }
    }

    MochiActionBottomSheet(onDismissRequest = onDismiss) {
        MochiActionSheetHeader(
            title = entry.name,
            subtitle = "v${entry.version} · ${entry.author.ifBlank { entry.origin.label }}",
            leading = {
                Icon(
                    painter = painterResource(entry.category.iconRes()),
                    contentDescription = null,
                    tint = accentColor,
                    modifier = Modifier.size(22.dp),
                )
            },
            trailing = {
                MochyModuleSwitch(
                    checked = entry.enabled,
                    onCheckedChange = onToggle,
                    activeColor = accentColor,
                )
            },
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Live banner or safe shader preview card.
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(126.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .border(0.75.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(18.dp)),
            ) {
                val bannerFile = entry.bannerPath?.let { File(it) }?.takeIf { it.isFile }
                if (bannerFile != null) {
                    AsyncImage(
                        model = ImageRequest.Builder(context)
                            .data(bannerFile)
                            .crossfade(true)
                            .build(),
                        contentDescription = entry.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    KryptonModuleBackdropPreview(
                        shaderSource = previewShader,
                        accentColor = accentColor,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                Text(
                    text = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && previewShader != null) {
                        "Live AGSL Preview"
                    } else {
                        "Android Safe Preview"
                    },
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(10.dp)
                        .clip(CircleShape)
                        .background(Color(0xAA000000))
                        .padding(horizontal = 9.dp, vertical = 4.dp),
                )
            }

            Text(
                text = entry.description,
                fontSize = 13.sp,
                lineHeight = 18.sp,
                color = Color(0xFFD1D5DB),
            )

            // Shader & security check summary card.
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color(0xFF17181E))
                    .border(0.7.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(16.dp))
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Text(
                    text = "Sandbox & Shader Status",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White,
                )
                Text(
                    text = "Execution: Zero-code declarative pack (DEX/APK/JS blocked)",
                    fontSize = 11.5.sp,
                    color = Color(0xFF9CA3AF),
                )
                Text(
                    text = "Shaders: ${entry.shaderFiles.size} found · $glesCompatible GLES-transpilable",
                    fontSize = 11.5.sp,
                    color = Color(0xFF9CA3AF),
                )
                AnimatedVisibility(visible = entry.shaderValidationErrors.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        entry.shaderValidationErrors.forEach { (file, err) ->
                            Text(
                                text = "Blocked $file: $err",
                                fontSize = 11.sp,
                                color = Color(0xFFFCA5A5),
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (entry.isLookModule && !isTopLook) {
                    Button(
                        onClick = onRaisePriority,
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color.White,
                            contentColor = Color.Black,
                        ),
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("Use as Top Look", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    }
                }
                if (!entry.isBuiltIn) {
                    OutlinedButton(
                        onClick = onRemove,
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFFFCA5A5)),
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(
                            painter = painterResource(SettingsR.drawable.mochy10_delete),
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("Remove", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
        }
    }
}

@Composable
private fun ModuleGuideSheet(onDismiss: () -> Unit) {
    MochiActionBottomSheet(onDismissRequest = onDismiss) {
        MochiActionSheetHeader(
            title = "How Modules Work",
            subtitle = "Safe, zero-code packs modeled on Mochy Music",
            leading = {
                Icon(
                    painter = painterResource(SettingsR.drawable.mochy10_security),
                    contentDescription = null,
                    tint = SourcesMint,
                    modifier = Modifier.size(22.dp),
                )
            },
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            GuideRow(
                title = "1. Compatible Formats",
                detail = "Import .kryptonmodule.zip or .mochyymodule.zip (like Pearmochy) from storage or a GitHub release link.",
            )
            GuideRow(
                title = "2. Strict Zero-Code Sandbox",
                detail = "Only manifest.json, images, fonts, and validated .agsl shaders are unpacked. Executable code (.dex, .apk, .so, .js) is always refused.",
            )
            GuideRow(
                title = "3. Android 11–16 Shader Safety",
                detail = "Android 13+ runs guarded AGSL RuntimeShaders. Android 11/12 uses a smooth fallback to avoid Mali-G52 rendering glitches, plus built-in GLSL ES 3.00 transpiler checks.",
            )
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun GuideRow(title: String, detail: String) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(Color(0xFF17181E))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Text(text = title, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
        Text(text = detail, fontSize = 12.sp, lineHeight = 16.sp, color = Color(0xFF9CA3AF))
    }
}

@DrawableRes
private fun KryptonModuleCategory.iconRes(): Int = when (this) {
    KryptonModuleCategory.LOOKS -> SettingsR.drawable.mochy10_sparks
    KryptonModuleCategory.SOURCES -> SettingsR.drawable.mochy10_network_node
    KryptonModuleCategory.SUBTITLES -> SettingsR.drawable.mochy10_translate
    KryptonModuleCategory.TOOLS -> SettingsR.drawable.mochy10_puzzle
}

private fun KryptonModuleCategory.tint(): Color = when (this) {
    KryptonModuleCategory.LOOKS -> LooksYellow
    KryptonModuleCategory.SOURCES -> SourcesMint
    KryptonModuleCategory.SUBTITLES -> SubtitlesSky
    KryptonModuleCategory.TOOLS -> ToolsViolet
}
