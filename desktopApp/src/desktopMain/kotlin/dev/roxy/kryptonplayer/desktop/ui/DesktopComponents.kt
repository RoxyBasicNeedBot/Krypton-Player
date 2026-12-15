package dev.roxy.kryptonplayer.desktop.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil3.compose.AsyncImage
import com.kyant.backdrop.backdrops.LayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.colorControls
import com.kyant.backdrop.effects.vibrancy
import dev.roxy.kryptonplayer.desktop.core.DesktopMpvEngine
import dev.roxy.kryptonplayer.desktop.core.DesktopUpdateCheckResult
import dev.roxy.kryptonplayer.desktop.resources.Res
import dev.roxy.kryptonplayer.desktop.resources.ic_nav_home_filled
import dev.roxy.kryptonplayer.desktop.resources.ic_nav_home_outline
import dev.roxy.kryptonplayer.desktop.resources.ic_nav_krypton_filled
import dev.roxy.kryptonplayer.desktop.resources.ic_nav_krypton_outline
import dev.roxy.kryptonplayer.desktop.resources.ic_nav_search_filled
import dev.roxy.kryptonplayer.desktop.resources.ic_nav_search_outline
import dev.roxy.kryptonplayer.desktop.resources.ic_nav_settings_filled
import dev.roxy.kryptonplayer.desktop.resources.ic_nav_settings_outline
import dev.roxy.kryptonplayer.desktop.resources.ic_pause
import dev.roxy.kryptonplayer.desktop.resources.ic_play
import dev.roxy.kryptonplayer.desktop.resources.ic_skip_next
import dev.roxy.kryptonplayer.desktop.resources.ic_skip_prev
import dev.roxy.kryptonplayer.desktop.resources.logo
import io.github.alexzhirkevich.compottie.Compottie
import io.github.alexzhirkevich.compottie.LottieCompositionSpec
import io.github.alexzhirkevich.compottie.animateLottieCompositionAsState
import io.github.alexzhirkevich.compottie.rememberLottieComposition
import io.github.alexzhirkevich.compottie.rememberLottiePainter
import java.awt.Desktop
import java.awt.Toolkit
import java.awt.datatransfer.StringSelection
import java.io.File
import java.net.URI
import java.util.Base64
import java.util.Locale
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.skia.Image as SkiaImage

enum class DesktopDestination(
    val label: String,
    val routeKey: String,
) {
    HOME("Home", "home"),
    EXPLORE("Explore", "explore"),
    CLOUD("Cloud", "cloud"),
    SEARCH("Search", "search"),
    SETTINGS("Settings", "settings"),
}

private val DockShape = RoundedCornerShape(50)
private val DockHighlightLead = spring<Float>(dampingRatio = 0.82f, stiffness = 700f)
private val DockHighlightTrail = spring<Float>(dampingRatio = 0.82f, stiffness = 320f)
private val DockHighlightColor = Color.White.copy(alpha = 0.12f)
private const val DockOutlineWidthPx = 1.5f
private val DockOutlineStroke = Stroke(DockOutlineWidthPx)

private object DesktopNavTransitionState {
    var lastSettledIndex: Int = 0
}

private data class DesktopNavTabSpec(
    val destination: DesktopDestination,
    val unlitDrawable: DrawableResource? = null,
    val litDrawable: DrawableResource? = null,
    val unlitVector: ImageVector? = null,
    val litVector: ImageVector? = null,
    val iconSize: Dp = 21.dp,
)

/**
 * Pure Compose Multiplatform Lottie sticker using Compottie + `Res.readBytes("files/lottie/$assetName")`.
 */
@Composable
fun DesktopLottieSticker(
    assetName: String,
    modifier: Modifier = Modifier,
    size: Dp = 80.dp,
    iterations: Int = Compottie.IterateForever,
    speed: Float = 1f,
    isPlaying: Boolean = true,
    contentDescription: String? = null,
) {
    val composition by rememberLottieComposition(assetName) {
        LottieCompositionSpec.JsonString(
            Res.readBytes("files/lottie/$assetName").decodeToString(),
        )
    }
    val progress by animateLottieCompositionAsState(
        composition = composition,
        isPlaying = isPlaying,
        iterations = iterations,
        speed = speed,
    )

    Box(
        modifier = modifier
            .size(size)
            .clipToBounds(),
        contentAlignment = Alignment.Center,
    ) {
        if (composition != null) {
            Image(
                painter = rememberLottiePainter(
                    composition = composition,
                    progress = { if (isPlaying) progress else 0f },
                ),
                contentDescription = contentDescription,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

/**
 * Exact Mochi Obsidian Frosted Chrome Floating Dock replicated from `MochyNavigationDock.kt`
 * with 5 desktop tabs: Home, Explore, Cloud, Search, Settings.
 */
@Composable
fun MochiFloatingNavDock(
    selectedDestination: DesktopDestination,
    onDestinationSelected: (DesktopDestination) -> Unit,
    backdrop: LayerBackdrop? = LocalBackdrop.current,
    modifier: Modifier = Modifier,
) {
    val blurEnabled = LocalLiquidGlassBlurEnabled.current
    val tabs = remember {
        listOf(
            DesktopNavTabSpec(
                destination = DesktopDestination.HOME,
                unlitDrawable = Res.drawable.ic_nav_home_outline,
                litDrawable = Res.drawable.ic_nav_home_filled,
                iconSize = 20.dp,
            ),
            DesktopNavTabSpec(
                destination = DesktopDestination.EXPLORE,
                unlitVector = Icons.Outlined.Explore,
                litVector = Icons.Rounded.Explore,
                iconSize = 22.dp,
            ),
            DesktopNavTabSpec(
                destination = DesktopDestination.CLOUD,
                unlitDrawable = Res.drawable.ic_nav_krypton_outline,
                litDrawable = Res.drawable.ic_nav_krypton_filled,
                iconSize = 21.dp,
            ),
            DesktopNavTabSpec(
                destination = DesktopDestination.SEARCH,
                unlitDrawable = Res.drawable.ic_nav_search_outline,
                litDrawable = Res.drawable.ic_nav_search_filled,
                iconSize = 20.dp,
            ),
            DesktopNavTabSpec(
                destination = DesktopDestination.SETTINGS,
                unlitDrawable = Res.drawable.ic_nav_settings_outline,
                litDrawable = Res.drawable.ic_nav_settings_filled,
                iconSize = 21.dp,
            ),
        )
    }
    val selectedIndex = tabs.indexOfFirst { it.destination == selectedDestination }.coerceAtLeast(0)

    val surfaceModifier = if (backdrop != null && blurEnabled) {
        Modifier.drawBackdrop(
            backdrop = backdrop,
            shape = { DockShape },
            highlight = null,
            shadow = null,
            innerShadow = null,
            effects = {
                runCatching {
                    vibrancy()
                    colorControls(
                        brightness = -0.02f,
                        contrast = 1.02f,
                        saturation = 1.0f,
                    )
                    blur(22.dp.toPx())
                }
            },
            onDrawSurface = {
                drawRect(MochiPalette.DockChrome.copy(alpha = 0.84f))
            },
        )
    } else {
        Modifier.background(MochiPalette.DockChrome.copy(alpha = 0.94f), DockShape)
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 12.dp),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Box(
            modifier = Modifier
                .widthIn(min = 430.dp, max = 560.dp)
                .fillMaxWidth()
                .height(64.dp)
                .shadow(elevation = 16.dp, shape = DockShape)
                .clip(DockShape)
                .then(surfaceModifier)
                .drawWithContent {
                    drawContent()
                    val half = DockOutlineWidthPx / 2f
                    drawRoundRect(
                        color = MochiPalette.DockBorder,
                        topLeft = Offset(half, half),
                        size = Size(
                            width = (size.width - DockOutlineWidthPx).coerceAtLeast(0f),
                            height = (size.height - DockOutlineWidthPx).coerceAtLeast(0f),
                        ),
                        cornerRadius = CornerRadius((size.height / 2f - half).coerceAtLeast(0f)),
                        style = DockOutlineStroke,
                    )
                },
        ) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 6.dp)
                    .mochyDockPillHighlight(
                        selectedIndex = selectedIndex,
                        tabCount = tabs.size,
                    ),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                tabs.forEachIndexed { idx, tab ->
                    MochiDesktopTabSlot(
                        tab = tab,
                        isSelected = idx == selectedIndex,
                        onClick = { onDestinationSelected(tab.destination) },
                    )
                }
            }
        }
    }
}

@Composable
private fun RowScope.MochiDesktopTabSlot(
    tab: DesktopNavTabSpec,
    isSelected: Boolean,
    onClick: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isHovered by interactionSource.collectIsHoveredAsState()
    val lit by animateFloatAsState(
        targetValue = if (isSelected) 1f else if (isHovered) 0.55f else 0f,
        animationSpec = tween(durationMillis = 180),
        label = "desktopTabLit",
    )
    val labelColor by animateColorAsState(
        targetValue = when {
            isSelected -> Color.White
            isHovered -> Color.White.copy(alpha = 0.85f)
            else -> MochiPalette.OnSurfaceVariant
        },
        animationSpec = tween(durationMillis = 160),
        label = "desktopTabLabelColor",
    )

    Column(
        modifier = Modifier
            .weight(1f)
            .fillMaxHeight()
            .padding(vertical = 7.dp, horizontal = 2.dp)
            .clip(RoundedCornerShape(50))
            .hoverable(interactionSource)
            .pointerHoverIcon(PointerIcon.Hand)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            ),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(contentAlignment = Alignment.Center) {
            if (tab.unlitVector != null && tab.litVector != null) {
                Icon(
                    imageVector = tab.unlitVector,
                    contentDescription = tab.destination.label,
                    tint = Color.White,
                    modifier = Modifier
                        .size(tab.iconSize)
                        .graphicsLayer {
                            alpha = 0.62f * (1f - lit)
                            compositingStrategy = CompositingStrategy.ModulateAlpha
                        },
                )
                Icon(
                    imageVector = tab.litVector,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier
                        .size(tab.iconSize)
                        .graphicsLayer {
                            alpha = lit
                            compositingStrategy = CompositingStrategy.ModulateAlpha
                        },
                )
            } else if (tab.unlitDrawable != null && tab.litDrawable != null) {
                Icon(
                    painter = painterResource(tab.unlitDrawable),
                    contentDescription = tab.destination.label,
                    tint = Color.White,
                    modifier = Modifier
                        .size(tab.iconSize)
                        .graphicsLayer {
                            alpha = 0.62f * (1f - lit)
                            compositingStrategy = CompositingStrategy.ModulateAlpha
                        },
                )
                Icon(
                    painter = painterResource(tab.litDrawable),
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier
                        .size(tab.iconSize)
                        .graphicsLayer {
                            alpha = lit
                            compositingStrategy = CompositingStrategy.ModulateAlpha
                        },
                )
            }
        }
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = tab.destination.label,
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 10.5.sp,
                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
            ),
            color = labelColor,
            maxLines = 1,
        )
    }
}

@Composable
private fun Modifier.mochyDockPillHighlight(
    selectedIndex: Int,
    tabCount: Int,
): Modifier {
    val initialIndex = DesktopNavTransitionState.lastSettledIndex.coerceIn(0, (tabCount - 1).coerceAtLeast(0))
    val start = remember { Animatable(initialIndex.toFloat()) }
    val end = remember { Animatable(initialIndex.toFloat()) }

    LaunchedEffect(selectedIndex) {
        val target = selectedIndex.toFloat()
        DesktopNavTransitionState.lastSettledIndex = selectedIndex
        val movingRight = target > (start.value + end.value) / 2f
        launch { start.animateTo(target, if (movingRight) DockHighlightTrail else DockHighlightLead) }
        end.animateTo(target, if (movingRight) DockHighlightLead else DockHighlightTrail)
    }

    return drawBehind {
        if (tabCount <= 0) return@drawBehind
        val slot = size.width / tabCount
        val halfGap = 2.dp.toPx()
        val inset = 7.dp.toPx()
        val left = (start.value * slot + halfGap).coerceAtLeast(0f)
        val right = ((end.value + 1f) * slot - halfGap).coerceAtMost(size.width)
        val pillWidth = (right - left).coerceAtLeast(0f)
        val pillHeight = (size.height - inset * 2f).coerceAtLeast(0f)
        val radius = CornerRadius(pillHeight / 2f)

        drawRoundRect(
            color = DockHighlightColor,
            topLeft = Offset(left, inset),
            size = Size(pillWidth, pillHeight),
            cornerRadius = radius,
        )
    }
}

/**
 * Krypton Player Desktop MiniPlayer capsule (`72.dp`) with Liquid Glass refraction & amber laser border.
 */
@Composable
fun DesktopMiniPlayer(
    mpvEngine: DesktopMpvEngine,
    backdrop: LayerBackdrop? = LocalBackdrop.current,
    onOpenPlayer: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val snapshot by mpvEngine.snapshot.collectAsState()
    val currentItem = snapshot.currentItem ?: return
    val capsuleShape = RoundedCornerShape(percent = 50)
    val interactionSource = remember { MutableInteractionSource() }
    val isHovered by interactionSource.collectIsHoveredAsState()

    val hasPrevious = snapshot.playlist.size > 1 && snapshot.currentIndex > 0
    val hasNext = snapshot.playlist.size > 1 && snapshot.currentIndex in 0 until snapshot.playlist.lastIndex

    Box(
        modifier = modifier
            .widthIn(max = 560.dp)
            .fillMaxWidth()
            .height(72.dp)
            .padding(horizontal = 20.dp, vertical = 4.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .shadow(elevation = 14.dp, shape = capsuleShape)
                .desktopLiquidGlass(
                    backdrop = backdrop,
                    shape = capsuleShape,
                    interactive = false,
                    surfaceAlpha = if (isHovered) 0.56f else 0.46f,
                )
                .liquidGlassBorderLaser(
                    laserColor = MochiPalette.AmberLaser,
                    coreColor = MochiPalette.AmberCore,
                    haloColor = MochiPalette.AmberHalo,
                )
                .hoverable(interactionSource)
                .pointerHoverIcon(PointerIcon.Hand)
                .clickable(
                    interactionSource = interactionSource,
                    indication = null,
                    onClick = onOpenPlayer,
                ),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 12.dp, vertical = 6.dp),
            ) {
                // Circular Thumbnail / Buffering Ring
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.size(44.dp),
                ) {
                    if (snapshot.isBuffering || snapshot.isLoading) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(44.dp),
                            color = MochiPalette.AmberLaser,
                            strokeWidth = 2.dp,
                            trackColor = Color.White.copy(alpha = 0.12f),
                        )
                    }
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF1E2026))
                            .border(1.dp, Color.White.copy(alpha = 0.20f), CircleShape),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Movie,
                            contentDescription = null,
                            tint = MochiPalette.AmberLaser,
                            modifier = Modifier.size(19.dp),
                        )
                    }
                }

                Spacer(modifier = Modifier.width(12.dp))

                // Title & Status Subtitle
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.Center,
                ) {
                    val title = prettyMediaTitle(
                        snapshot.currentTitle.ifBlank { currentItem.title.ifBlank { currentItem.uri } },
                    )
                    val subtitle = buildString {
                        if (snapshot.durationMs > 0L) {
                            append(formatDurationMs(snapshot.positionMs))
                            append(" / ")
                            append(formatDurationMs(snapshot.durationMs))
                        } else if (snapshot.isLoading) {
                            append("Loading stream...")
                        } else if (snapshot.loadError != null) {
                            append("libmpv unavailable")
                        } else {
                            append("Ready")
                        }
                        snapshot.videoCodec?.takeIf { it.isNotBlank() }?.let { codec ->
                            append(" • ")
                            append(codec.uppercase(Locale.ROOT))
                        }
                    }

                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.5.sp,
                        ),
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.basicMarquee(),
                    )
                    Spacer(modifier = Modifier.height(1.dp))
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.5.sp),
                        color = Color.White.copy(alpha = 0.65f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Spacer(modifier = Modifier.width(6.dp))

                if (hasPrevious) {
                    IconButton(
                        onClick = { mpvEngine.previous() },
                        modifier = Modifier
                            .size(32.dp)
                            .pointerHoverIcon(PointerIcon.Hand),
                    ) {
                        Icon(
                            painter = painterResource(Res.drawable.ic_skip_prev),
                            contentDescription = "Previous",
                            tint = Color.White.copy(alpha = 0.85f),
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }

                IconButton(
                    onClick = { mpvEngine.togglePlayPause() },
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.12f))
                        .border(1.dp, Color.White.copy(alpha = 0.20f), CircleShape)
                        .pointerHoverIcon(PointerIcon.Hand),
                ) {
                    Icon(
                        painter = painterResource(
                            if (snapshot.isPlaying) Res.drawable.ic_pause else Res.drawable.ic_play,
                        ),
                        contentDescription = if (snapshot.isPlaying) "Pause" else "Play",
                        tint = Color.White,
                        modifier = Modifier.size(18.dp),
                    )
                }

                if (hasNext) {
                    IconButton(
                        onClick = { mpvEngine.next() },
                        modifier = Modifier
                            .size(32.dp)
                            .pointerHoverIcon(PointerIcon.Hand),
                    ) {
                        Icon(
                            painter = painterResource(Res.drawable.ic_skip_next),
                            contentDescription = "Next",
                            tint = Color.White.copy(alpha = 0.85f),
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }

                IconButton(
                    onClick = { mpvEngine.stop(clearPlaylist = true) },
                    modifier = Modifier
                        .size(30.dp)
                        .pointerHoverIcon(PointerIcon.Hand),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Close Mini Player",
                        tint = Color.White.copy(alpha = 0.65f),
                        modifier = Modifier.size(17.dp),
                    )
                }
            }

            // Sleek Continuous Amber Progress Line
            val progressFraction = if (snapshot.durationMs > 0L) {
                (snapshot.positionMs.toFloat() / snapshot.durationMs.toFloat()).coerceIn(0f, 1f)
            } else {
                0f
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.dp)
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = 24.dp)
                    .clip(RoundedCornerShape(1.dp))
                    .background(Color.White.copy(alpha = 0.10f)),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(progressFraction)
                        .background(
                            Brush.horizontalGradient(
                                colors = listOf(MochiPalette.AmberHalo, MochiPalette.AmberLaser),
                            ),
                        ),
                )
            }
        }
    }
}

private val HighlightGradients = listOf(
    listOf(Color(0xFFFF5449), Color(0xFFB41A21)),
    listOf(Color(0xFFD369F7), Color(0xFF7421C8)),
    listOf(Color(0xFF5B7BFF), Color(0xFF1E2E9E)),
    listOf(Color(0xFF2CC7E8), Color(0xFF0E5A8A)),
    listOf(Color(0xFF2CD492), Color(0xFF0D6444)),
    listOf(Color(0xFFFFA53D), Color(0xFFA33D0A)),
)

/**
 * GitHub Release & "What's New" overlay modeled after Android `WhatsNewUpdateScreen`.
 */
@Composable
fun DesktopUpdateOverlay(
    result: DesktopUpdateCheckResult,
    onDismiss: (skipThisRelease: Boolean) -> Unit,
    onOpenReleaseUrl: (String) -> Unit,
) {
    var lightboxUrl by remember { mutableStateOf<String?>(null) }
    val scrollState = rememberScrollState()

    Dialog(
        onDismissRequest = { onDismiss(false) },
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .widthIn(min = 520.dp, max = 820.dp)
                .fillMaxWidth(0.78f)
                .heightIn(max = 680.dp),
            shape = RoundedCornerShape(28.dp),
            color = MochiPalette.SheetBackground,
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Image(
                            painter = painterResource(Res.drawable.logo),
                            contentDescription = "Krypton Player",
                            modifier = Modifier
                                .size(48.dp)
                                .clip(RoundedCornerShape(14.dp)),
                        )
                        Column {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    text = if (result.isUpdateAvailable) {
                                        "Update Available"
                                    } else {
                                        "What's New in Krypton"
                                    },
                                    style = MaterialTheme.typography.titleLarge,
                                    color = Color.White,
                                )
                                Surface(
                                    shape = RoundedCornerShape(50),
                                    color = if (result.isUpdateAvailable) {
                                        MochiPalette.AmberHalo.copy(alpha = 0.22f)
                                    } else {
                                        MochiPalette.EmeraldHud.copy(alpha = 0.16f)
                                    },
                                    border = BorderStroke(
                                        1.dp,
                                        if (result.isUpdateAvailable) MochiPalette.AmberLaser else MochiPalette.EmeraldHud,
                                    ),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        Icon(
                                            imageVector = if (result.isUpdateAvailable) {
                                                Icons.Rounded.AutoAwesome
                                            } else {
                                                Icons.Rounded.CheckCircle
                                            },
                                            contentDescription = null,
                                            tint = if (result.isUpdateAvailable) {
                                                MochiPalette.AmberLaser
                                            } else {
                                                MochiPalette.EmeraldHud
                                            },
                                            modifier = Modifier.size(13.dp),
                                        )
                                        Text(
                                            text = result.tagName.ifBlank { "v${result.remoteVersionName}" },
                                            style = MaterialTheme.typography.labelSmall,
                                            color = Color.White,
                                        )
                                    }
                                }
                            }
                            Text(
                                text = "Installed: v${result.currentVersionName} • Latest: v${result.remoteVersionName}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MochiPalette.OnSurfaceVariant,
                            )
                        }
                    }

                    IconButton(
                        onClick = { onDismiss(false) },
                        modifier = Modifier.pointerHoverIcon(PointerIcon.Hand),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Close",
                            tint = Color.White.copy(alpha = 0.7f),
                        )
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(scrollState),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    if (result.highlights.isNotEmpty()) {
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            contentPadding = PaddingValues(vertical = 2.dp),
                        ) {
                            items(result.highlights, key = { it.id }) { highlight ->
                                val colors = HighlightGradients[highlight.paletteIndex % HighlightGradients.size]
                                Surface(
                                    modifier = Modifier.width(290.dp),
                                    shape = RoundedCornerShape(18.dp),
                                    color = MochiPalette.SurfaceVariant,
                                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.10f)),
                                ) {
                                    Column {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .background(Brush.horizontalGradient(colors))
                                                .padding(horizontal = 14.dp, vertical = 10.dp),
                                        ) {
                                            Column {
                                                Text(
                                                    text = highlight.eyebrow,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = Color.White.copy(alpha = 0.88f),
                                                )
                                                Text(
                                                    text = highlight.title,
                                                    style = MaterialTheme.typography.titleSmall.copy(
                                                        fontWeight = FontWeight.SemiBold,
                                                    ),
                                                    color = Color.White,
                                                    maxLines = 2,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                            }
                                        }
                                        Text(
                                            text = highlight.description,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MochiPalette.OnSurfaceVariant,
                                            modifier = Modifier.padding(14.dp),
                                            maxLines = 5,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (result.galleryImageUrls.isNotEmpty()) {
                        Text(
                            text = "RELEASE GALLERY",
                            style = MaterialTheme.typography.labelSmall,
                            color = MochiPalette.OnSurfaceVariant,
                        )
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            items(result.galleryImageUrls) { imgUrl ->
                                Box(
                                    modifier = Modifier
                                        .size(width = 220.dp, height = 132.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(14.dp))
                                        .pointerHoverIcon(PointerIcon.Hand)
                                        .clickable { lightboxUrl = imgUrl },
                                ) {
                                    AsyncImage(
                                        model = imgUrl,
                                        contentDescription = "Release Screenshot",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                }
                            }
                        }
                    }

                    if (result.cleanedChangelog.isNotBlank()) {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MochiPalette.ContainerLow,
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.08f)),
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Text(
                                    text = "CHANGELOG",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MochiPalette.OnSurfaceVariant,
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = result.cleanedChangelog,
                                    style = MaterialTheme.typography.bodySmall.copy(lineHeight = 19.sp),
                                    color = MochiPalette.OnSurface,
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                // Footer Buttons
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (result.isUpdateAvailable) {
                        TextButton(
                            onClick = { onDismiss(true) },
                            modifier = Modifier.pointerHoverIcon(PointerIcon.Hand),
                        ) {
                            Text("Skip This Release", color = MochiPalette.OnSurfaceVariant)
                        }
                    } else {
                        Spacer(modifier = Modifier.width(8.dp))
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedButton(
                            onClick = { onDismiss(false) },
                            shape = RoundedCornerShape(50),
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.18f)),
                            modifier = Modifier.pointerHoverIcon(PointerIcon.Hand),
                        ) {
                            Text("Close", color = Color.White)
                        }
                        val downloadUrl = result.windowsDownloadUrl
                        if (!downloadUrl.isNullOrBlank()) {
                            OutlinedButton(
                                onClick = { onOpenReleaseUrl(downloadUrl) },
                                shape = RoundedCornerShape(50),
                                border = BorderStroke(1.dp, MochiPalette.AmberLaser.copy(alpha = 0.6f)),
                                modifier = Modifier.pointerHoverIcon(PointerIcon.Hand),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Download,
                                    contentDescription = null,
                                    tint = MochiPalette.AmberLaser,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = result.windowsAssetName ?: "Windows Installer",
                                    color = MochiPalette.AmberLaser,
                                )
                            }
                        }
                        Button(
                            onClick = { onOpenReleaseUrl(result.releaseUrl) },
                            shape = RoundedCornerShape(50),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color.White,
                                contentColor = Color(0xFF0D0D10),
                            ),
                            modifier = Modifier.pointerHoverIcon(PointerIcon.Hand),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.OpenInNew,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Open Release Page", fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
    }

    if (lightboxUrl != null) {
        Dialog(onDismissRequest = { lightboxUrl = null }) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MochiPalette.PitchBlack,
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.2f)),
            ) {
                Box(modifier = Modifier.padding(10.dp)) {
                    AsyncImage(
                        model = lightboxUrl,
                        contentDescription = "Release Preview",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 540.dp)
                            .clip(RoundedCornerShape(12.dp)),
                    )
                    IconButton(
                        onClick = { lightboxUrl = null },
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .background(Color.Black.copy(alpha = 0.65f), CircleShape),
                    ) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close preview", tint = Color.White)
                    }
                }
            }
        }
    }
}

@Composable
fun MochiPillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    selected: Boolean = false,
    enabled: Boolean = true,
) {
    val bg by animateColorAsState(
        targetValue = if (selected) Color.White else MochiPalette.ContainerHigh,
        animationSpec = tween(150),
        label = "pillBg",
    )
    val fg by animateColorAsState(
        targetValue = if (selected) Color(0xFF0D0D10) else Color.White,
        animationSpec = tween(150),
        label = "pillFg",
    )
    Surface(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.pointerHoverIcon(PointerIcon.Hand),
        shape = RoundedCornerShape(50),
        color = bg,
        border = BorderStroke(1.dp, if (selected) Color.White else Color.White.copy(alpha = 0.12f)),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = fg,
                    modifier = Modifier.size(16.dp),
                )
            }
            Text(
                text = text,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = fg,
                maxLines = 1,
            )
        }
    }
}

@Composable
fun AnimatedHeaderBadge(
    label: String,
    color: Color = MochiPalette.EmeraldHud,
) {
    AnimatedContent(
        targetState = label,
        transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(180)) },
        label = "statusBadge",
    ) { current ->
        Surface(
            shape = RoundedCornerShape(50),
            color = color.copy(alpha = 0.14f),
            border = BorderStroke(1.dp, color.copy(alpha = 0.45f)),
        ) {
            Text(
                text = current,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                color = color,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                maxLines = 1,
            )
        }
    }
}

fun formatDurationMs(ms: Long): String {
    if (ms <= 0L) return "0:00"
    val totalSecs = ms / 1000L
    val hours = totalSecs / 3600L
    val mins = (totalSecs % 3600L) / 60L
    val secs = totalSecs % 60L
    return if (hours > 0L) {
        String.format(Locale.US, "%d:%02d:%02d", hours, mins, secs)
    } else {
        String.format(Locale.US, "%d:%02d", mins, secs)
    }
}

fun formatBytesCompact(bytes: Long): String {
    if (bytes <= 0L) return "0 B"
    val kb = bytes / 1024.0
    val mb = kb / 1024.0
    val gb = mb / 1024.0
    return when {
        gb >= 1.0 -> String.format(Locale.US, "%.2f GB", gb)
        mb >= 1.0 -> String.format(Locale.US, "%.1f MB", mb)
        kb >= 1.0 -> String.format(Locale.US, "%.0f KB", kb)
        else -> "$bytes B"
    }
}

fun prettyMediaTitle(rawName: String): String {
    val withoutExt = rawName.substringBeforeLast('.')
    val cleaned = withoutExt
        .replace('.', ' ')
        .replace('_', ' ')
        .replace(Regex("\\s{2,}"), " ")
        .trim()
    return cleaned.ifBlank { rawName }
}

fun openUrlInBrowser(url: String) {
    runCatching {
        if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
            Desktop.getDesktop().browse(URI(url))
        }
    }
}

fun openFileOrDirInExplorer(file: File) {
    runCatching {
        if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.OPEN)) {
            Desktop.getDesktop().open(file)
        }
    }
}

fun copyTextToClipboard(text: String) {
    runCatching {
        val selection = StringSelection(text)
        Toolkit.getDefaultToolkit().systemClipboard.setContents(selection, selection)
    }
}

fun decodeBase64ImageBitmap(base64: String?): ImageBitmap? {
    if (base64.isNullOrBlank()) return null
    val cleaned = base64.substringAfter("base64,", base64).trim()
    return runCatching {
        val bytes = Base64.getDecoder().decode(cleaned)
        SkiaImage.makeFromEncoded(bytes).toComposeImageBitmap()
    }.getOrNull()
}
