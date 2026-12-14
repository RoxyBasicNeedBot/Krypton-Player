package dev.roxy.kryptonplayer.core.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BrokenImage
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.Cast
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudQueue
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.OpenInBrowser
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.RocketLaunch
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil3.compose.AsyncImage
import coil3.compose.AsyncImagePainter
import coil3.request.ImageRequest
import coil3.request.crossfade
import dev.roxy.kryptonplayer.core.data.update.ReleaseHighlightItem
import dev.roxy.kryptonplayer.core.data.update.WhatsNewPayload
import dev.roxy.kryptonplayer.core.ui.theme.SystemBarAppearanceEffect
import java.text.SimpleDateFormat
import java.util.Locale
import kotlin.math.PI
import kotlin.math.absoluteValue
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlinx.coroutines.launch

/**
 * UI model for a single highlight card in the post-update "What's New" carousel.
 */
@Immutable
data class WhatsNewHighlightUi(
    val id: String,
    val eyebrow: String,
    val title: String,
    val description: String,
    val imageUrl: String? = null,
    val paletteIndex: Int = 0,
    val iconKey: String = "sparkle",
)

/**
 * UI state driving [WhatsNewUpdateOverlay], decoupled from `:core:data`.
 */
@Immutable
data class WhatsNewScreenState(
    val versionName: String,
    val versionCode: Int,
    val releaseDate: String = "",
    val releaseUrl: String = "",
    val rawMarkdown: String = "",
    val galleryImageUrls: List<String> = emptyList(),
    val highlights: List<WhatsNewHighlightUi> = emptyList(),
    val isLoading: Boolean = false,
)

/**
 * Converts a `:core:data` [ReleaseHighlightItem] into the `:core:ui` carousel model.
 */
fun ReleaseHighlightItem.toUi(): WhatsNewHighlightUi = WhatsNewHighlightUi(
    id = id,
    eyebrow = eyebrow,
    title = title,
    description = description,
    imageUrl = imageUrl,
    paletteIndex = paletteIndex,
    iconKey = iconKey,
)

/**
 * Converts a resolved [WhatsNewPayload] into [WhatsNewScreenState] for [WhatsNewUpdateOverlay].
 */
fun WhatsNewPayload.toScreenState(isLoading: Boolean = false): WhatsNewScreenState = WhatsNewScreenState(
    versionName = versionName,
    versionCode = versionCode,
    releaseDate = releaseDate,
    releaseUrl = releaseUrl,
    rawMarkdown = rawMarkdown,
    galleryImageUrls = galleryImageUrls,
    highlights = highlights.map { it.toUi() },
    isLoading = isLoading,
)

private enum class WhatsNewStage {
    Welcome,
    Carousel,
}

private val NavyButtonInk = Color(0xFF0D2040)
private val SheetDarkSurface = Color(0xFF0E1A30)
private val SheetAccentBlue = Color(0xFF60A5FA)

private val HighlightPalettes: List<List<Color>> = listOf(
    // 0: Coral Red
    listOf(Color(0xFFFF5449), Color(0xFFEE2C31), Color(0xFFB41A21)),
    // 1: Orchid Violet
    listOf(Color(0xFFD369F7), Color(0xFFAC42EA), Color(0xFF7421C8)),
    // 2: Royal Indigo
    listOf(Color(0xFF5B7BFF), Color(0xFF3851E0), Color(0xFF1E2E9E)),
    // 3: Cyan Breeze
    listOf(Color(0xFF2CC7E8), Color(0xFF1891C8), Color(0xFF0E5A8A)),
    // 4: Emerald Mint
    listOf(Color(0xFF2CD492), Color(0xFF159C68), Color(0xFF0D6444)),
    // 5: Warm Amber
    listOf(Color(0xFFFFA53D), Color(0xFFE66E19), Color(0xFFA33D0A)),
)

/**
 * Two-stage full-screen post-update celebration and "What's New" highlight experience.
 */
@Composable
fun WhatsNewUpdateOverlay(
    state: WhatsNewScreenState,
    onDismiss: () -> Unit,
    onOpenReleaseUrl: ((String) -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    SystemBarAppearanceEffect(isDark = true)

    var stage by rememberSaveable { mutableStateOf(WhatsNewStage.Welcome) }
    var showReleaseNotesSheet by rememberSaveable { mutableStateOf(false) }
    var lightboxImageUrl by rememberSaveable { mutableStateOf<String?>(null) }

    BackHandler {
        if (stage == WhatsNewStage.Carousel) {
            stage = WhatsNewStage.Welcome
        } else {
            onDismiss()
        }
    }

    val cleanVersion = remember(state.versionName) {
        state.versionName.trim().ifBlank { "${state.versionCode}" }
    }

    val displayHighlights = remember(
        state.highlights,
        cleanVersion,
        state.rawMarkdown,
        state.galleryImageUrls,
    ) {
        if (state.highlights.isNotEmpty()) {
            state.highlights
        } else {
            val fallbackSummary = state.rawMarkdown
                .lineSequence()
                .map { it.trim() }
                .firstOrNull { line ->
                    line.isNotBlank() &&
                        !line.startsWith("#") &&
                        !line.startsWith("![") &&
                        !line.startsWith("<img", ignoreCase = true)
                }
                ?.removePrefix("- ")
                ?.removePrefix("* ")
                ?.replace(Regex("""\*\*(.+?)\*\*"""), "$1")
                ?.takeIf { it.isNotBlank() }
                ?: "Refreshed performance, smoother playback reliability, and polished details across Krypton Player."

            listOf(
                WhatsNewHighlightUi(
                    id = "release_summary",
                    eyebrow = "NEW IN $cleanVersion",
                    title = "Krypton Player $cleanVersion",
                    description = fallbackSummary,
                    imageUrl = state.galleryImageUrls.firstOrNull(),
                    paletteIndex = 0,
                    iconKey = "play",
                ),
            )
        }
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .atmosphericBlueMeshBackdrop(),
    ) {
        val isCompactWidth = maxWidth < 390.dp
        val isCompactHeight = maxHeight < 680.dp
        val isTablet = maxWidth >= 600.dp

        AnimatedContent(
            targetState = stage,
            transitionSpec = {
                val forward = targetState == WhatsNewStage.Carousel
                val slideIn = slideInHorizontally(
                    animationSpec = tween(durationMillis = 340, easing = FastOutSlowInEasing),
                ) { fullWidth -> if (forward) fullWidth / 3 else -fullWidth / 3 }
                val slideOut = slideOutHorizontally(
                    animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing),
                ) { fullWidth -> if (forward) -fullWidth / 3 else fullWidth / 3 }
                (slideIn + fadeIn(tween(320))) togetherWith (slideOut + fadeOut(tween(220)))
            },
            label = "whats_new_stage",
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding(),
        ) { currentStage ->
            when (currentStage) {
                WhatsNewStage.Welcome -> {
                    CelebrationWelcomeStage(
                        versionName = cleanVersion,
                        isCompactWidth = isCompactWidth,
                        isCompactHeight = isCompactHeight,
                        isTablet = isTablet,
                        onLaterClick = onDismiss,
                        onSeeWhatsNewClick = { stage = WhatsNewStage.Carousel },
                    )
                }

                WhatsNewStage.Carousel -> {
                    WhatsNewCarouselStage(
                        versionName = cleanVersion,
                        highlights = displayHighlights,
                        isLoading = state.isLoading && state.highlights.isEmpty(),
                        maxContainerWidth = maxWidth,
                        maxContainerHeight = maxHeight,
                        isCompactWidth = isCompactWidth,
                        isCompactHeight = isCompactHeight,
                        isTablet = isTablet,
                        onOpenReleaseNotes = { showReleaseNotesSheet = true },
                        onImageClick = { url -> lightboxImageUrl = url },
                        onDone = onDismiss,
                    )
                }
            }
        }
    }

    if (showReleaseNotesSheet) {
        WhatsNewReleaseNotesSheet(
            state = state,
            versionLabel = cleanVersion,
            onDismiss = { showReleaseNotesSheet = false },
            onOpenReleaseUrl = onOpenReleaseUrl,
            onImageClick = { url -> lightboxImageUrl = url },
        )
    }

    lightboxImageUrl?.let { url ->
        FullscreenReleaseImageDialog(
            imageUrl = url,
            onDismiss = { lightboxImageUrl = null },
        )
    }
}

@Composable
private fun Modifier.atmosphericBlueMeshBackdrop(): Modifier {
    val transition = rememberInfiniteTransition(label = "whats_new_mesh")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 12000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "mesh_phase",
    )

    return this.drawBehind {
        val w = size.width
        val h = size.height
        val maxDim = max(w, h)
        val driftX = sin(phase) * w * 0.035f
        val driftY = cos(phase) * h * 0.025f

        drawRect(
            brush = Brush.verticalGradient(
                colorStops = arrayOf(
                    0.00f to Color(0xFF081833),
                    0.24f to Color(0xFF142F62),
                    0.50f to Color(0xFF244DB3),
                    0.74f to Color(0xFF4277E0),
                    0.90f to Color(0xFF7C90AB),
                    1.00f to Color(0xFF93A2B6),
                ),
            ),
        )

        drawRect(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color(0xFF4780EC).copy(alpha = 0.72f),
                    Color(0xFF2C5FD6).copy(alpha = 0.34f),
                    Color.Transparent,
                ),
                center = Offset(w * 0.50f + driftX, h * 0.54f + driftY),
                radius = maxDim * 0.62f,
            ),
        )

        drawRect(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color(0xFF1D47B8).copy(alpha = 0.38f),
                    Color.Transparent,
                ),
                center = Offset(w * 0.18f - driftX * 0.6f, h * 0.30f + driftY * 0.6f),
                radius = maxDim * 0.50f,
            ),
        )

        drawRect(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color(0xFF93A2B6).copy(alpha = 0.38f),
                    Color.Transparent,
                ),
                center = Offset(w * 0.50f, h * 0.98f),
                radius = maxDim * 0.58f,
            ),
        )
    }
}

@Composable
private fun CelebrationWelcomeStage(
    versionName: String,
    isCompactWidth: Boolean,
    isCompactHeight: Boolean,
    isTablet: Boolean,
    onLaterClick: () -> Unit,
    onSeeWhatsNewClick: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = if (isCompactWidth) 18.dp else 28.dp, vertical = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                CalligraphicCelebrationTitle(
                    isCompactWidth = isCompactWidth,
                    isCompactHeight = isCompactHeight,
                    isTablet = isTablet,
                )

                Spacer(modifier = Modifier.height(if (isCompactHeight) 16.dp else 22.dp))

                Surface(
                    shape = RoundedCornerShape(50),
                    color = Color.White.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.28f)),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CheckCircle,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = "Krypton Player $versionName",
                            color = Color.White,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                Spacer(modifier = Modifier.height(if (isCompactHeight) 12.dp else 16.dp))

                Text(
                    text = "Your library, downloads and settings are just as you left them.",
                    color = Color.White.copy(alpha = 0.88f),
                    fontSize = if (isCompactWidth) 14.sp else 15.sp,
                    lineHeight = 21.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .widthIn(max = 330.dp)
                        .padding(horizontal = 8.dp),
                )
            }
        }

        Row(
            modifier = Modifier
                .widthIn(max = 420.dp)
                .fillMaxWidth()
                .padding(
                    start = if (isCompactWidth) 20.dp else 28.dp,
                    end = if (isCompactWidth) 20.dp else 28.dp,
                    top = 8.dp,
                    bottom = if (isCompactHeight) 18.dp else 28.dp,
                ),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FrostedActionPill(
                text = "Later",
                onClick = onLaterClick,
                modifier = Modifier.weight(1f),
            )
            SolidWhiteActionPill(
                onClick = onSeeWhatsNewClick,
                modifier = Modifier.weight(1.25f),
            ) {
                Text(
                    text = "See what's new",
                    color = NavyButtonInk,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun CalligraphicCelebrationTitle(
    isCompactWidth: Boolean,
    isCompactHeight: Boolean,
    isTablet: Boolean,
) {
    val density = LocalDensity.current
    val baseSize = when {
        isTablet -> 68f
        isCompactWidth || isCompactHeight -> 48f
        else -> 58f
    }
    // Cap fontScale gently for decorative hero script so "successfully" stays single-line on 360dp devices
    val scaleFactor = density.fontScale.coerceIn(1f, 1.12f) / density.fontScale.coerceAtLeast(1f)
    val fontSize: TextUnit = (baseSize * scaleFactor).sp
    val strokePx = with(density) { 1.35.dp.toPx() }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy((-8).dp),
    ) {
        CalligraphicLine(text = "updated", fontSize = fontSize, strokePx = strokePx)
        CalligraphicLine(text = "successfully", fontSize = fontSize, strokePx = strokePx)
    }
}

@Composable
private fun CalligraphicLine(
    text: String,
    fontSize: TextUnit,
    strokePx: Float,
) {
    val baseStyle = TextStyle(
        fontFamily = FontFamily.Cursive,
        fontWeight = FontWeight.Bold,
        fontStyle = FontStyle.Italic,
        fontSize = fontSize,
        lineHeight = fontSize * 1.04f,
        textAlign = TextAlign.Center,
    )

    Box(contentAlignment = Alignment.Center) {
        Text(
            text = text,
            maxLines = 1,
            softWrap = false,
            style = baseStyle.copy(
                color = Color.White.copy(alpha = 0.24f),
                shadow = Shadow(
                    color = Color(0xFF9AC6FF).copy(alpha = 0.55f),
                    offset = Offset(0f, 3f),
                    blurRadius = 26f,
                ),
            ),
            modifier = Modifier.clearAndSetSemantics {},
        )
        Text(
            text = text,
            maxLines = 1,
            softWrap = false,
            style = baseStyle.copy(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.96f),
                        Color(0xFFBBD8FF).copy(alpha = 0.55f),
                    ),
                ),
                drawStyle = Stroke(
                    width = strokePx,
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round,
                ),
            ),
            modifier = Modifier.clearAndSetSemantics {},
        )
        Text(
            text = text,
            maxLines = 1,
            softWrap = false,
            style = baseStyle.copy(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.92f),
                        Color(0xFFDCEBFF).copy(alpha = 0.72f),
                        Color(0xFFA8C9FF).copy(alpha = 0.52f),
                    ),
                ),
            ),
        )
    }
}

@Composable
private fun WhatsNewCarouselStage(
    versionName: String,
    highlights: List<WhatsNewHighlightUi>,
    isLoading: Boolean,
    maxContainerWidth: Dp,
    maxContainerHeight: Dp,
    isCompactWidth: Boolean,
    isCompactHeight: Boolean,
    isTablet: Boolean,
    onOpenReleaseNotes: () -> Unit,
    onImageClick: (String) -> Unit,
    onDone: () -> Unit,
) {
    val pagerState = rememberPagerState(pageCount = { highlights.size })
    val scope = rememberCoroutineScope()

    val hasAnyImage = remember(highlights) {
        highlights.any { !it.imageUrl.isNullOrBlank() }
    }

    val horizontalPadding = remember(isTablet, maxContainerWidth) {
        if (isTablet) {
            ((maxContainerWidth - 420.dp) / 2f).coerceAtLeast(32.dp)
        } else {
            32.dp
        }
    }

    val cardHeight = remember(maxContainerHeight, hasAnyImage) {
        if (hasAnyImage) {
            (maxContainerHeight * 0.50f).coerceIn(300.dp, 440.dp)
        } else {
            (maxContainerHeight * 0.44f).coerceIn(265.dp, 356.dp)
        }
    }

    val isLastPage = pagerState.currentPage >= highlights.lastIndex

    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    top = if (isCompactHeight) 14.dp else 28.dp,
                    bottom = if (isCompactHeight) 10.dp else 18.dp,
                    start = 24.dp,
                    end = 24.dp,
                ),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = "What's new in Krypton Player $versionName",
                color = Color.White,
                fontSize = if (isCompactWidth) 19.5.sp else 22.sp,
                lineHeight = 27.sp,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "Swipe through the highlights.",
                color = Color.White.copy(alpha = 0.78f),
                fontSize = 14.5.sp,
                textAlign = TextAlign.Center,
            )
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (isLoading) {
                LoadingHighlightCard(
                    modifier = Modifier
                        .padding(horizontal = horizontalPadding)
                        .fillMaxWidth()
                        .height(cardHeight),
                )
            } else {
                HorizontalPager(
                    state = pagerState,
                    contentPadding = PaddingValues(horizontal = horizontalPadding),
                    pageSpacing = 14.dp,
                    modifier = Modifier.fillMaxWidth(),
                ) { page ->
                    val highlight = highlights[page]
                    val pageOffset = ((pagerState.currentPage - page) + pagerState.currentPageOffsetFraction)
                        .absoluteValue
                        .coerceIn(0f, 1f)

                    HighlightCarouselCard(
                        highlight = highlight,
                        isCompactWidth = isCompactWidth,
                        onImageClick = onImageClick,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(cardHeight)
                            .graphicsLayer {
                                val scale = lerp(1f, 0.94f, pageOffset)
                                scaleX = scale
                                scaleY = scale
                                alpha = lerp(1f, 0.84f, pageOffset)
                            },
                    )
                }

                Spacer(modifier = Modifier.height(if (isCompactHeight) 14.dp else 18.dp))

                Row(
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    highlights.forEachIndexed { index, _ ->
                        val isSelected = pagerState.currentPage == index
                        val dotWidth by animateDpAsState(
                            targetValue = if (isSelected) 20.dp else 6.dp,
                            animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                            label = "pager_dot_w",
                        )
                        val dotAlpha by animateFloatAsState(
                            targetValue = if (isSelected) 1f else 0.36f,
                            animationSpec = tween(220),
                            label = "pager_dot_a",
                        )
                        Box(
                            modifier = Modifier
                                .height(6.dp)
                                .width(dotWidth)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = dotAlpha))
                                .clickable {
                                    scope.launch { pagerState.animateScrollToPage(index) }
                                },
                        )
                    }
                }
            }
        }

        Row(
            modifier = Modifier
                .widthIn(max = 420.dp)
                .fillMaxWidth()
                .padding(
                    start = if (isCompactWidth) 20.dp else 28.dp,
                    end = if (isCompactWidth) 20.dp else 28.dp,
                    top = 8.dp,
                    bottom = if (isCompactHeight) 18.dp else 28.dp,
                ),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FrostedActionPill(
                text = "All release notes",
                onClick = onOpenReleaseNotes,
                modifier = Modifier.weight(1.1f),
            )
            SolidWhiteActionPill(
                onClick = {
                    if (isLastPage) {
                        onDone()
                    } else {
                        scope.launch {
                            pagerState.animateScrollToPage(
                                page = (pagerState.currentPage + 1).coerceAtMost(highlights.lastIndex),
                            )
                        }
                    }
                },
                modifier = Modifier.weight(1f),
            ) {
                AnimatedContent(
                    targetState = isLastPage,
                    transitionSpec = {
                        fadeIn(tween(180)) togetherWith fadeOut(tween(140))
                    },
                    label = "next_done_label",
                ) { done ->
                    Text(
                        text = if (done) "Done" else "Next",
                        color = NavyButtonInk,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun HighlightCarouselCard(
    highlight: WhatsNewHighlightUi,
    isCompactWidth: Boolean,
    onImageClick: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val paletteIndex = ((highlight.paletteIndex % HighlightPalettes.size) + HighlightPalettes.size) % HighlightPalettes.size
    val paletteColors = HighlightPalettes[paletteIndex]
    val imageUrl = highlight.imageUrl?.trim()?.takeIf { it.isNotEmpty() }
    val watermarkIcon = remember(highlight.iconKey) { resolveHighlightIcon(highlight.iconKey) }

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(28.dp),
        color = Color.Transparent,
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.22f)),
        shadowElevation = 10.dp,
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .drawBehind {
                    drawRect(
                        brush = Brush.linearGradient(
                            colors = paletteColors,
                            start = Offset(0f, 0f),
                            end = Offset(size.width * 0.72f, size.height),
                        ),
                    )
                },
        ) {
            Icon(
                imageVector = watermarkIcon,
                contentDescription = null,
                tint = Color.White.copy(alpha = if (imageUrl != null) 0.10f else 0.13f),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .offset(x = 14.dp, y = (-10).dp)
                    .size(if (isCompactWidth) 128.dp else 148.dp),
            )

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(if (isCompactWidth) 20.dp else 24.dp),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                var imageFailed by remember(imageUrl) { mutableStateOf(false) }

                if (imageUrl != null && !imageFailed) {
                    HighlightCardArtworkFrame(
                        imageUrl = imageUrl,
                        contentDescription = highlight.title,
                        onImageClick = { onImageClick(imageUrl) },
                        onLoadFailed = { imageFailed = true },
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .padding(bottom = 14.dp),
                    )
                } else {
                    Spacer(modifier = Modifier.weight(1f))
                }

                Column(modifier = Modifier.fillMaxWidth()) {
                    if (highlight.eyebrow.isNotBlank()) {
                        Text(
                            text = highlight.eyebrow.uppercase(Locale.US),
                            color = Color.White.copy(alpha = 0.78f),
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = 1.1.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                    }

                    Text(
                        text = highlight.title,
                        color = Color.White,
                        fontSize = if (isCompactWidth) 21.sp else 23.sp,
                        lineHeight = if (isCompactWidth) 26.sp else 28.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )

                    if (highlight.description.isNotBlank()) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = if (imageUrl != null && !imageFailed) 88.dp else 138.dp)
                                .verticalScroll(rememberScrollState()),
                        ) {
                            Text(
                                text = highlight.description,
                                color = Color.White.copy(alpha = 0.90f),
                                fontSize = 14.5.sp,
                                lineHeight = 20.sp,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HighlightCardArtworkFrame(
    imageUrl: String,
    contentDescription: String,
    onImageClick: () -> Unit,
    onLoadFailed: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var painterState by remember(imageUrl) {
        mutableStateOf<AsyncImagePainter.State>(AsyncImagePainter.State.Empty)
    }
    val isLoading = painterState is AsyncImagePainter.State.Empty ||
        painterState is AsyncImagePainter.State.Loading

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .background(Color.Black.copy(alpha = 0.18f))
            .border(1.dp, Color.White.copy(alpha = 0.24f), RoundedCornerShape(18.dp))
            .clickable(onClick = onImageClick),
    ) {
        AsyncImage(
            model = ImageRequest.Builder(context)
                .data(imageUrl)
                .crossfade(true)
                .build(),
            contentDescription = contentDescription,
            contentScale = ContentScale.Crop,
            onState = { state ->
                painterState = state
                if (state is AsyncImagePainter.State.Error) {
                    onLoadFailed()
                }
            },
            modifier = Modifier.fillMaxSize(),
        )

        if (isLoading) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .shimmer(
                        shimmerColor = Color.White.copy(alpha = 0.25f),
                        backgroundColor = Color.White.copy(alpha = 0.08f),
                    ),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(22.dp),
                    strokeWidth = 2.dp,
                    color = Color.White.copy(alpha = 0.85f),
                )
            }
        }

        // Subtle bottom scrim so card contrast remains crisp
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(38.dp)
                .background(
                    Brush.verticalGradient(
                        colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.34f)),
                    ),
                ),
        )

        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(8.dp)
                .size(28.dp)
                .clip(CircleShape)
                .background(Color.Black.copy(alpha = 0.42f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.Fullscreen,
                contentDescription = "Expand image",
                tint = Color.White,
                modifier = Modifier.size(16.dp),
            )
        }
    }
}

@Composable
private fun LoadingHighlightCard(modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(28.dp),
        color = Color.Transparent,
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.22f)),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.linearGradient(colors = HighlightPalettes[2]),
                )
                .padding(24.dp),
        ) {
            Column(
                modifier = Modifier.align(Alignment.BottomStart),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    modifier = Modifier
                        .width(120.dp)
                        .height(14.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .shimmer(
                            shimmerColor = Color.White.copy(alpha = 0.30f),
                            backgroundColor = Color.White.copy(alpha = 0.14f),
                        ),
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.78f)
                        .height(24.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .shimmer(
                            shimmerColor = Color.White.copy(alpha = 0.32f),
                            backgroundColor = Color.White.copy(alpha = 0.14f),
                        ),
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.92f)
                        .height(42.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .shimmer(
                            shimmerColor = Color.White.copy(alpha = 0.24f),
                            backgroundColor = Color.White.copy(alpha = 0.12f),
                        ),
                )
            }
        }
    }
}

@Composable
private fun FrostedActionPill(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(50),
        color = Color.White.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.26f)),
        modifier = modifier
            .heightIn(min = 52.dp)
            .tvFocusable(shape = RoundedCornerShape(50)),
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = text,
                color = Color.White,
                fontSize = 14.5.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun SolidWhiteActionPill(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(50),
        color = Color.White,
        shadowElevation = 4.dp,
        modifier = modifier
            .heightIn(min = 52.dp)
            .tvFocusable(shape = RoundedCornerShape(50)),
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            contentAlignment = Alignment.Center,
        ) {
            content()
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun WhatsNewReleaseNotesSheet(
    state: WhatsNewScreenState,
    versionLabel: String,
    onDismiss: () -> Unit,
    onOpenReleaseUrl: ((String) -> Unit)?,
    onImageClick: (String) -> Unit,
) {
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )
    val uriHandler = LocalUriHandler.current
    val context = LocalContext.current

    val formattedDate = remember(state.releaseDate) {
        formatReleaseDate(state.releaseDate)
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = SheetDarkSurface,
        contentColor = Color.White,
        scrimColor = Color.Black.copy(alpha = 0.65f),
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(top = 12.dp, bottom = 6.dp)
                    .width(40.dp)
                    .height(4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(Color.White.copy(alpha = 0.28f)),
            )
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.84f)
                .navigationBarsPadding()
                .padding(horizontal = 20.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp, bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = "Release Notes",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                        )
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = SheetAccentBlue.copy(alpha = 0.18f),
                            border = BorderStroke(1.dp, SheetAccentBlue.copy(alpha = 0.34f)),
                        ) {
                            Text(
                                text = "v$versionLabel",
                                color = Color(0xFF93C5FD),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
                            )
                        }
                    }
                    if (formattedDate.isNotBlank()) {
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = formattedDate,
                            color = Color.White.copy(alpha = 0.58f),
                            fontSize = 12.5.sp,
                        )
                    }
                }

                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.08f)),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Close",
                        tint = Color.White.copy(alpha = 0.82f),
                        modifier = Modifier.size(18.dp),
                    )
                }
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                if (state.galleryImageUrls.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "SCREENSHOTS",
                            color = SheetAccentBlue,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.sp,
                        )
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            items(state.galleryImageUrls, key = { it }) { imageUrl ->
                                Box(
                                    modifier = Modifier
                                        .width(156.dp)
                                        .height(96.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(Color.White.copy(alpha = 0.06f))
                                        .border(
                                            width = 1.dp,
                                            color = Color.White.copy(alpha = 0.16f),
                                            shape = RoundedCornerShape(14.dp),
                                        )
                                        .clickable { onImageClick(imageUrl) },
                                ) {
                                    AsyncImage(
                                        model = ImageRequest.Builder(context)
                                            .data(imageUrl)
                                            .crossfade(true)
                                            .build(),
                                        contentDescription = "Release screenshot",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                }
                            }
                        }
                    }
                }

                if (state.rawMarkdown.isNotBlank()) {
                    CleanMarkdownText(
                        markdown = state.rawMarkdown,
                        accentColor = SheetAccentBlue,
                        onImageClick = onImageClick,
                    )
                } else {
                    Text(
                        text = "No detailed release notes were provided for this version.",
                        color = Color.White.copy(alpha = 0.62f),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(vertical = 8.dp),
                    )
                }

                Spacer(modifier = Modifier.height(6.dp))
            }

            if (state.releaseUrl.isNotBlank()) {
                Spacer(modifier = Modifier.height(10.dp))
                Button(
                    onClick = {
                        if (onOpenReleaseUrl != null) {
                            onOpenReleaseUrl(state.releaseUrl)
                        } else {
                            runCatching { uriHandler.openUri(state.releaseUrl) }
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 16.dp)
                        .heightIn(min = 48.dp),
                    shape = RoundedCornerShape(50),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color.White.copy(alpha = 0.12f),
                        contentColor = Color.White,
                    ),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.OpenInBrowser,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "View on GitHub",
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.5.sp,
                    )
                }
            } else {
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }
}

/**
 * Fullscreen pinch-and-double-tap zoomable lightbox for GitHub release images.
 */
@Composable
internal fun FullscreenReleaseImageDialog(
    imageUrl: String,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    var scale by remember(imageUrl) { mutableFloatStateOf(1f) }
    var offset by remember(imageUrl) { mutableStateOf(Offset.Zero) }
    var painterState by remember(imageUrl) {
        mutableStateOf<AsyncImagePainter.State>(AsyncImagePainter.State.Empty)
    }

    val transformableState = rememberTransformableState { _, zoomChange, panChange, _ ->
        val nextScale = (scale * zoomChange).coerceIn(1f, 4f)
        scale = nextScale
        offset = if (nextScale > 1.02f) {
            offset + panChange
        } else {
            Offset.Zero
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.94f))
                .pointerInput(imageUrl) {
                    detectTapGestures(
                        onDoubleTap = {
                            if (scale > 1.25f) {
                                scale = 1f
                                offset = Offset.Zero
                            } else {
                                scale = 2.25f
                            }
                        },
                    )
                },
        ) {
            AsyncImage(
                model = ImageRequest.Builder(context)
                    .data(imageUrl)
                    .crossfade(true)
                    .build(),
                contentDescription = "Release image preview",
                contentScale = ContentScale.Fit,
                onState = { painterState = it },
                modifier = Modifier
                    .fillMaxSize()
                    .transformable(state = transformableState)
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        translationX = offset.x
                        translationY = offset.y
                    },
            )

            when (painterState) {
                is AsyncImagePainter.State.Empty,
                is AsyncImagePainter.State.Loading,
                -> {
                    CircularProgressIndicator(
                        color = Color.White,
                        modifier = Modifier.align(Alignment.Center),
                    )
                }

                is AsyncImagePainter.State.Error -> {
                    Column(
                        modifier = Modifier.align(Alignment.Center),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.BrokenImage,
                            contentDescription = null,
                            tint = Color.White.copy(alpha = 0.65f),
                            modifier = Modifier.size(36.dp),
                        )
                        Text(
                            text = "Unable to load image",
                            color = Color.White.copy(alpha = 0.72f),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }

                is AsyncImagePainter.State.Success -> Unit
            }

            IconButton(
                onClick = onDismiss,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .statusBarsPadding()
                    .padding(16.dp)
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.16f)),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "Close preview",
                    tint = Color.White,
                    modifier = Modifier.size(20.dp),
                )
            }

            Surface(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = 20.dp),
                shape = RoundedCornerShape(50),
                color = Color.White.copy(alpha = 0.12f),
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.18f)),
            ) {
                Text(
                    text = "Pinch or double-tap to zoom",
                    color = Color.White.copy(alpha = 0.80f),
                    fontSize = 12.sp,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                )
            }
        }
    }
}

private fun resolveHighlightIcon(iconKey: String): ImageVector {
    return when (iconKey.trim().lowercase(Locale.US)) {
        "play", "player", "playback", "video" -> Icons.Rounded.PlayCircle
        "cloud", "telegram", "sync", "drive" -> Icons.Rounded.CloudQueue
        "cast", "tv", "dlna" -> Icons.Rounded.Cast
        "subtitles", "subtitle", "captions", "lyrics" -> Icons.Rounded.Subtitles
        "speed", "performance", "bolt", "fast" -> Icons.Rounded.Speed
        "palette", "design", "theme", "ui" -> Icons.Rounded.Palette
        "verified", "security", "shield", "auth" -> Icons.Rounded.VerifiedUser
        "playlist", "playlists", "group", "groups", "people", "social" -> Icons.Rounded.Groups
        "fix", "bug", "build", "tools" -> Icons.Rounded.Build
        "rocket", "feature", "launch" -> Icons.Rounded.RocketLaunch
        else -> Icons.Rounded.AutoAwesome
    }
}

private fun formatReleaseDate(rawDate: String): String {
    if (rawDate.isBlank()) return ""
    return runCatching {
        if (rawDate.length >= 10) {
            val input = SimpleDateFormat("yyyy-MM-dd", Locale.US)
            val output = SimpleDateFormat("MMMM d, yyyy", Locale.getDefault())
            input.parse(rawDate.substring(0, 10))?.let { output.format(it) } ?: rawDate
        } else {
            rawDate
        }
    }.getOrDefault(rawDate)
}
