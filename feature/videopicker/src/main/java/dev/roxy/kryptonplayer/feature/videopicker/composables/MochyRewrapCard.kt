/*
 * Exact Mochy Music v10.4.0 Rewrap share card & swipeable export sheet adapted for Krypton Player (GPL-3.0):
 *   https://github.com/realidkroo/Mochy-Music
 *   - ui/screens/recap/RewrapCard.kt (494x1030 Frame 409 ratio, diffused dusky-slate gradient,
 *     user avatar & greeting, dynamic stat size, top 3 rows, 107u showcase tiles, peeking pager,
 *     charcoal "export & share" PNG capture)
 *
 * Licensed under the GNU General Public License v3.0 (GPL-3.0).
 */
package dev.roxy.kryptonplayer.feature.videopicker.composables

import android.content.Context
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.core.graphics.ColorUtils
import coil3.compose.AsyncImage
import dev.roxy.kryptonplayer.core.ui.R as CoreUiR
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlin.math.absoluteValue

// Exact Frame 409 proportions normalized to 494 x 1030
private const val RwCardW = 494f
private const val RwCardH = 1030f
private const val RwCardCorner = 32f
private val RwCardSlate = Color(0xFF566A85)
private val RwExportPillColor = Color(0xFF474747)
private const val RwMaxCardLuminance = 0.16
private const val RwStatWidth = 418f
private const val RwStatSize = 76f

internal enum class RewrapCardMode {
    Minutes,
    Videos,
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MochyRewrapCardSheet(
    stats: KryptonRecapStats,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = Color(0xFF101013),
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    ) {
        RewrapCardSheetContent(stats = stats)
    }
}

@Composable
internal fun RewrapCardSheetContent(stats: KryptonRecapStats) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val modes = remember { listOf(RewrapCardMode.Minutes, RewrapCardMode.Videos) }
    val pagerState = rememberPagerState(pageCount = { modes.size })
    val minutesCapture = rememberGraphicsLayer()
    val videosCapture = rememberGraphicsLayer()
    var busy by remember { mutableStateOf(false) }
    var statusText by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(top = 6.dp, bottom = 22.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        AnimatedContent(
            targetState = modes[pagerState.currentPage],
            transitionSpec = {
                (fadeIn(tween(220)) + slideInVertically(tween(220)) { it / 3 }) togetherWith
                    (fadeOut(tween(180)) + slideOutVertically(tween(180)) { -it / 3 })
            },
            label = "rewrapCardModeTitle",
        ) { mode ->
            Text(
                text = if (mode == RewrapCardMode.Minutes) "minutes watched" else "videos watched",
                fontFamily = RewrapInterFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 20.sp,
                letterSpacing = (-0.03).em,
                color = Color.White,
            )
        }

        Spacer(Modifier.height(22.dp))

        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val screenH = LocalConfiguration.current.screenHeightDp.dp
            val maxCardH = (screenH * 0.78f - 148.dp).coerceAtLeast(260.dp)
            val cardWidth = minOf(maxWidth * 0.724f, 304.dp, maxCardH * (RwCardW / RwCardH))
            val horizontalPad = ((maxWidth - cardWidth) / 2f).coerceAtLeast(24.dp)

            HorizontalPager(
                state = pagerState,
                contentPadding = PaddingValues(horizontal = horizontalPad),
                pageSpacing = 14.dp,
                beyondViewportPageCount = 1,
                modifier = Modifier.fillMaxWidth(),
            ) { page ->
                val mode = modes[page]
                val layer = if (page == 0) minutesCapture else videosCapture
                val pageOffset = ((pagerState.currentPage - page) + pagerState.currentPageOffsetFraction)
                    .absoluteValue.coerceIn(0f, 1f)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .graphicsLayer {
                            val s = rwLerp(1f, 0.94f, pageOffset)
                            scaleX = s
                            scaleY = s
                            alpha = rwLerp(1f, 0.72f, pageOffset)
                        },
                ) {
                    RewrapShareCard(
                        stats = stats,
                        mode = mode,
                        modifier = Modifier
                            .fillMaxWidth()
                            .drawWithContent {
                                layer.record { this@drawWithContent.drawContent() }
                                drawLayer(layer)
                            },
                    )
                }
            }
        }

        Spacer(Modifier.height(26.dp))

        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .padding(horizontal = 36.dp)
                .fillMaxWidth()
                .height(50.dp)
                .clip(CircleShape)
                .background(RwExportPillColor)
                .graphicsLayer { alpha = if (busy) 0.55f else 1f }
                .clickable(enabled = !busy) {
                    val activePage = pagerState.currentPage
                    val activeLayer = if (activePage == 0) minutesCapture else videosCapture
                    val suffix = if (activePage == 0) "minutes" else "videos"
                    busy = true
                    statusText = null
                    scope.launch {
                        val saved = try {
                            exportRewrapLayerPng(context, activeLayer, "rewrap-${stats.year}-$suffix-card")
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Throwable) {
                            false
                        }
                        statusText = if (saved) "Saved to gallery" else "Couldn't export right now"
                        busy = false
                    }
                },
        ) {
            Text(
                text = if (busy) "exporting…" else "export & share",
                fontFamily = RewrapInterFamily,
                fontWeight = FontWeight.Medium,
                fontSize = 15.sp,
                letterSpacing = (-0.02).em,
                color = Color.White,
            )
        }

        statusText?.let { msg ->
            Spacer(Modifier.height(10.dp))
            Text(
                text = msg,
                color = Color.White.copy(alpha = 0.6f),
                fontFamily = RewrapInterFamily,
                fontSize = 13.sp,
            )
        }
    }
}

@Composable
internal fun RewrapShareCard(
    stats: KryptonRecapStats,
    mode: RewrapCardMode = RewrapCardMode.Minutes,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val cover = stats.topVideo?.let {
        it.artworkUri?.takeIf(String::isNotBlank) ?: it.uriString.takeIf(String::isNotBlank) ?: it.path
    }
    val tone by produceState<Color?>(null, cover) {
        val extracted = cover?.let { extractDarkCoverTint(context, it) }
        value = extracted?.let(::rewrapCardTone)
    }
    val base = animateColorAsState(tone ?: RwCardSlate, tween(500), label = "rewrapCardTone")

    val profilePrefs = remember(context) {
        runCatching { context.getSharedPreferences("krypton_profile_prefs", Context.MODE_PRIVATE) }.getOrNull()
    }
    val name = remember(profilePrefs) {
        profilePrefs?.getString("username", null)?.trim().orEmpty()
    }
    val profilePicUri = remember(profilePrefs) {
        profilePrefs?.getString("profile_pic_uri", null)?.trim().orEmpty()
    }

    val totalMinutes = remember(stats.totalWatchMs) { (stats.totalWatchMs / 60_000L).coerceAtLeast(0L) }
    val statValue = remember(totalMinutes, stats.videosWatchedCount, mode) {
        when (mode) {
            RewrapCardMode.Minutes -> rwFormatNumber(totalMinutes)
            RewrapCardMode.Videos -> rwFormatNumber(stats.videosWatchedCount.toLong())
        }
    }

    BoxWithConstraints(modifier = modifier.aspectRatio(RwCardW / RwCardH)) {
        val density = LocalDensity.current
        val scale = constraints.maxWidth / RwCardW
        fun dp(v: Float): Dp = with(density) { (v * scale).toDp() }
        fun sp(v: Float): TextUnit = with(density) { (v * scale).toSp() }
        val cardShape = RoundedCornerShape(dp(RwCardCorner))

        val heading = TextStyle(
            fontFamily = RewrapInterFamily,
            fontWeight = FontWeight.Bold,
            fontSize = sp(27.5f),
            lineHeight = sp(31f),
            letterSpacing = (-0.03).em,
            color = Color.White,
        )
        val line = TextStyle(
            fontFamily = RewrapInterFamily,
            fontWeight = FontWeight.Medium,
            fontSize = sp(18.5f),
            lineHeight = sp(22f),
            letterSpacing = (-0.015).em,
            color = Color.White.copy(alpha = 0.92f),
        )
        val videos = stats.topVideos.take(3)
        val folders = stats.topFolders.take(3)
        val showcase = stats.topVideos.take(3)

        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(cardShape)
                .drawBehind {
                    val mid = base.value
                    val topDusk = rewrapShiftDusk(mid)
                    val topRight = lerp(mid, topDusk, 0.45f)
                    val lowerGlow = lerp(mid, Color.White, 0.05f)
                    drawRect(
                        Brush.verticalGradient(
                            colorStops = arrayOf(
                                0f to topDusk,
                                0.30f to topRight,
                                0.58f to mid,
                                1f to lowerGlow,
                            ),
                        ),
                    )
                    drawRect(
                        Brush.radialGradient(
                            colorStops = arrayOf(
                                0f to lerp(topDusk, Color.Black, 0.22f).copy(alpha = 0.65f),
                                0.55f to topDusk.copy(alpha = 0.22f),
                                1f to Color.Transparent,
                            ),
                            center = Offset(size.width * 0.14f, size.height * 0.06f),
                            radius = size.width * 0.95f,
                        ),
                    )
                    drawRect(
                        Brush.radialGradient(
                            colorStops = arrayOf(
                                0f to lowerGlow.copy(alpha = 0.42f),
                                0.65f to mid.copy(alpha = 0.12f),
                                1f to Color.Transparent,
                            ),
                            center = Offset(size.width * 0.78f, size.height * 0.72f),
                            radius = size.width * 1.15f,
                        ),
                    )
                },
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(start = dp(42f), end = dp(32f), top = dp(50f), bottom = dp(34f)),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Top,
                ) {
                    RewrapCardAvatar(
                        uri = profilePicUri,
                        name = name,
                        size = dp(110f),
                        initialSize = sp(44f),
                    )
                    Spacer(Modifier.width(dp(12f)))
                    Text(
                        text = if (name.isEmpty()) "hi, it's me!" else "hi, it's me, $name!",
                        style = line.copy(
                            fontSize = sp(15.5f),
                            fontWeight = FontWeight.Medium,
                            color = Color.White.copy(alpha = 0.85f),
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = dp(2f)),
                    )
                }

                Spacer(Modifier.height(dp(20f)))

                val statTextSize = rewrapStatSizeFor(statValue)
                Text(
                    text = statValue,
                    style = heading.copy(
                        fontSize = sp(statTextSize),
                        lineHeight = sp(statTextSize * 0.95f),
                        letterSpacing = (-0.04).em,
                    ),
                    maxLines = 1,
                    softWrap = false,
                )
                Spacer(Modifier.height(dp(8f)))
                val periodWord = if (stats.mode == RecapStoryMode.MONTHLY) stats.monthName.lowercase(java.util.Locale.getDefault()) else "this year"
                val subtitleText = when (mode) {
                    RewrapCardMode.Minutes -> if (name.isEmpty()) {
                        "minutes watched $periodWord!"
                    } else {
                        "minutes $name has been watching\nvideos $periodWord!"
                    }
                    RewrapCardMode.Videos -> if (name.isEmpty()) {
                        "videos watched $periodWord!"
                    } else {
                        "videos $name has watched\n$periodWord!"
                    }
                }
                Text(
                    text = subtitleText,
                    style = line.copy(
                        fontSize = sp(15f),
                        fontWeight = FontWeight.Normal,
                        lineHeight = sp(19.5f),
                        color = Color.White.copy(alpha = 0.82f),
                    ),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )

                if (videos.isNotEmpty()) {
                    Spacer(Modifier.height(dp(40f)))
                    Text("MY TOP VIDEOS", style = heading)
                    Spacer(Modifier.height(dp(15f)))
                    videos.forEachIndexed { i, video ->
                        if (i > 0) Spacer(Modifier.height(dp(9f)))
                        val thumb = video.artworkUri?.takeIf(String::isNotBlank) ?: video.uriString.takeIf(String::isNotBlank) ?: video.path
                        RewrapCardRow(
                            picture = thumb,
                            round = false,
                            text = "${i + 1}. ${video.displayName}",
                            style = line,
                            dot = dp(24f),
                            gap = dp(11f),
                            corner = dp(5.5f),
                        )
                    }
                }

                if (folders.isNotEmpty()) {
                    Spacer(Modifier.height(dp(40f)))
                    Text(
                        text = "and also",
                        style = line.copy(
                            fontSize = sp(14.5f),
                            fontWeight = FontWeight.Normal,
                            lineHeight = sp(17f),
                            color = Color.White.copy(alpha = 0.78f),
                        ),
                    )
                    Spacer(Modifier.height(dp(5f)))
                    Text("MY TOP FOLDERS", style = heading)
                    Spacer(Modifier.height(dp(26f)))
                    folders.forEachIndexed { i, folder ->
                        if (i > 0) Spacer(Modifier.height(dp(9f)))
                        val label = "${folder.videoCount} video${if (folder.videoCount == 1) "" else "s"}"
                        RewrapCardRow(
                            picture = folder.coverModel,
                            round = true,
                            text = "${i + 1}. ${folder.name} - $label",
                            style = line,
                            dot = dp(24f),
                            gap = dp(11f),
                            corner = dp(12f),
                            fallbackFolder = true,
                        )
                    }
                }

                if (showcase.isNotEmpty()) {
                    Spacer(Modifier.height(dp(42f)))
                    Text("MOST WATCHED", style = heading)
                    Spacer(Modifier.height(dp(22f)))
                    val blank = remember { ColorPainter(Color(0x30FFFFFF)) }
                    Row(horizontalArrangement = Arrangement.spacedBy(dp(12f))) {
                        showcase.forEach { video ->
                            val thumb = video.artworkUri?.takeIf(String::isNotBlank) ?: video.uriString.takeIf(String::isNotBlank) ?: video.path
                            Column(Modifier.width(dp(107f))) {
                                AsyncImage(
                                    model = thumb,
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    placeholder = blank,
                                    error = blank,
                                    fallback = blank,
                                    modifier = Modifier
                                        .size(dp(107f))
                                        .clip(RoundedCornerShape(dp(16f)))
                                        .background(Color(0x30FFFFFF)),
                                )
                                Spacer(Modifier.height(dp(12f)))
                                Text(
                                    text = video.displayName,
                                    style = line.copy(
                                        fontSize = sp(14f),
                                        fontWeight = FontWeight.Medium,
                                        lineHeight = sp(17f),
                                    ),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (video.formattedDuration.isNotBlank()) {
                                    Spacer(Modifier.height(dp(2f)))
                                    Text(
                                        text = video.formattedDuration,
                                        style = line.copy(
                                            fontSize = sp(12f),
                                            fontWeight = FontWeight.Normal,
                                            lineHeight = sp(15f),
                                            color = Color.White.copy(alpha = 0.70f),
                                        ),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(Modifier.weight(1f))

                Row(
                    modifier = Modifier.align(Alignment.End),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(dp(7f)),
                ) {
                    Icon(
                        painter = painterResource(id = CoreUiR.drawable.ic_launcher_monochrome),
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.62f),
                        modifier = Modifier.size(dp(23f), dp(25f)),
                    )
                    Text(
                        text = (stats.year % 100).toString().padStart(2, '0'),
                        style = heading.copy(
                            fontSize = sp(25f),
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = (-0.03).em,
                            color = Color.White.copy(alpha = 0.62f),
                        ),
                    )
                }
            }
        }
    }
}

@Composable
private fun RewrapCardAvatar(uri: String, name: String, size: Dp, initialSize: TextUnit) {
    val model = remember(uri) {
        uri.takeIf { it.isNotBlank() }?.let { if (it.contains("://")) it else "file://$it" }
    }
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(Color(0xFFD9D9D9)),
    ) {
        if (model != null) {
            AsyncImage(
                model = model,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else if (name.isNotEmpty()) {
            Text(
                text = name.first().uppercase(),
                fontFamily = RewrapInterFamily,
                fontWeight = FontWeight.Bold,
                fontSize = initialSize,
                color = Color(0xFF2C2C2E),
            )
        } else {
            Icon(
                imageVector = Icons.Rounded.Person,
                contentDescription = null,
                tint = Color(0xFF2C2C2E),
                modifier = Modifier.size(size * 0.52f),
            )
        }
    }
}

@Composable
private fun RewrapCardRow(
    picture: String?,
    round: Boolean,
    text: String,
    style: TextStyle,
    dot: Dp,
    gap: Dp,
    corner: Dp,
    fallbackFolder: Boolean = false,
) {
    val shape = if (round) CircleShape else RoundedCornerShape(corner)
    val blank = remember { ColorPainter(Color(0x30FFFFFF)) }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        if (!picture.isNullOrBlank()) {
            AsyncImage(
                model = picture,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                placeholder = blank,
                error = blank,
                fallback = blank,
                modifier = Modifier
                    .size(dot)
                    .clip(shape)
                    .background(Color(0x30FFFFFF)),
            )
        } else if (fallbackFolder) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(dot)
                    .clip(shape)
                    .background(Color(0x30FFFFFF)),
            ) {
                Icon(Icons.Rounded.Folder, contentDescription = null, tint = Color.White, modifier = Modifier.size(dot * 0.6f))
            }
        } else {
            Box(modifier = Modifier.size(dot).clip(shape).background(Color(0x30FFFFFF)))
        }
        Spacer(Modifier.width(gap))
        Text(text, style = style, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

private fun rewrapShiftDusk(base: Color): Color {
    val hsl = FloatArray(3)
    ColorUtils.colorToHSL(base.toArgb(), hsl)
    if (hsl[1] >= 0.08f) {
        hsl[0] = (hsl[0] + 34f) % 360f
        hsl[1] = (hsl[1] * 0.72f).coerceIn(0.10f, 0.36f)
    }
    hsl[2] = (hsl[2] * 0.70f).coerceIn(0.18f, 0.32f)
    return Color(ColorUtils.HSLToColor(hsl))
}

private fun rewrapCardTone(main: Color): Color {
    val hsl = FloatArray(3)
    ColorUtils.colorToHSL(main.toArgb(), hsl)
    if (hsl[1] >= 0.08f) hsl[1] = (hsl[1] * 0.72f).coerceIn(0.16f, 0.42f)
    hsl[2] = 0.44f
    var argb = ColorUtils.HSLToColor(hsl)
    while (ColorUtils.calculateLuminance(argb) > RwMaxCardLuminance && hsl[2] > 0.2f) {
        hsl[2] -= 0.03f
        argb = ColorUtils.HSLToColor(hsl)
    }
    return Color(argb)
}

private fun rewrapStatSizeFor(text: String): Float {
    val digits = text.count { it.isDigit() }
    val widthEm = digits * 0.62f + (text.length - digits) * 0.3f - text.length * 0.045f
    return minOf(RwStatSize, RwStatWidth / widthEm.coerceAtLeast(1f))
}
