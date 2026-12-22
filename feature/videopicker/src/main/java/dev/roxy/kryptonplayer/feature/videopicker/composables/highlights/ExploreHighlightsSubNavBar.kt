package dev.roxy.kryptonplayer.feature.videopicker.composables.highlights

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.colorControls
import com.kyant.backdrop.effects.vibrancy
import dev.roxy.kryptonplayer.core.ui.components.MochiTokens
import dev.roxy.kryptonplayer.core.ui.components.press3D
import dev.roxy.kryptonplayer.core.ui.components.pressBounce
import dev.roxy.kryptonplayer.core.ui.components.tvFocusable
import dev.roxy.kryptonplayer.core.ui.liquidglass.PlatformBackdrop
import dev.roxy.kryptonplayer.core.ui.theme.JioHotstarFontFamily
import kotlinx.coroutines.launch

enum class ExploreSubMode {
    EXPLORE,
    HIGHLIGHTS,
    BEST_OF,
}

private val SubNavHeight = 46.dp
private val SubNavShape = RoundedCornerShape(23.dp)
private val SubNavHighlightInset = 4.dp
private val SubNavHighlightGap = 4.dp
private val SubNavLeadSpring = spring<Float>(dampingRatio = 0.84f, stiffness = 680f)
private val SubNavTrailSpring = spring<Float>(dampingRatio = 0.84f, stiffness = 340f)
private val SubNavChromeBase = Color(0xFF101114)
private val SubNavShadow = Shadow(
    radius = 8.dp,
    color = Color.Black.copy(alpha = 0.28f),
    spread = 1.dp,
)

/**
 * Centered curved frosted sub-navigation pill floating directly above [MochyNavigationDock]
 * when on the Explore tab. Matches MochyNavigationDock's frosted obsidian blur/bezel and
 * Telegram Cloud's sliding monochrome indicator capsule.
 */
@Composable
fun ExploreHighlightsSubNavBar(
    selectedMode: ExploreSubMode,
    onModeSelected: (ExploreSubMode) -> Unit,
    modifier: Modifier = Modifier,
    backdrop: PlatformBackdrop? = null,
) {
    val haptic = LocalHapticFeedback.current
    val selectedIndex = when (selectedMode) {
        ExploreSubMode.EXPLORE -> 0
        ExploreSubMode.HIGHLIGHTS -> 1
        ExploreSubMode.BEST_OF -> 2
    }

    val pillGlassModifier = if (backdrop != null) {
        Modifier.drawBackdrop(
            backdrop = backdrop,
            shape = { SubNavShape },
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
                drawRect(SubNavChromeBase.copy(alpha = 0.84f))
            },
        )
    } else {
        Modifier.background(SubNavChromeBase.copy(alpha = 0.93f))
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .widthIn(min = 290.dp, max = 356.dp)
                .height(SubNavHeight)
                .press3D(maxTilt = 3.5f, pressedScale = 0.975f)
                .dropShadow(SubNavShape, SubNavShadow)
                .clip(SubNavShape)
                .then(pillGlassModifier)
                .border(
                    width = 0.85.dp,
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0.24f),
                            Color.White.copy(alpha = 0.08f),
                        ),
                    ),
                    shape = SubNavShape,
                ),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 4.dp)
                    .subNavSlidingHighlight(selectedIndex = selectedIndex, slotCount = 3),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ExploreSubNavSlot(
                    label = "Explore",
                    unlitIcon = Icons.Outlined.Explore,
                    litIcon = Icons.Rounded.Explore,
                    isSelected = selectedIndex == 0,
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onModeSelected(ExploreSubMode.EXPLORE)
                    },
                )

                ExploreSubNavSlot(
                    label = "Highlights",
                    unlitIcon = HighlightIcons.HighlightsTwinOutline,
                    litIcon = HighlightIcons.HighlightsTwinFilled,
                    isSelected = selectedIndex == 1,
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onModeSelected(ExploreSubMode.HIGHLIGHTS)
                    },
                )

                ExploreSubNavSlot(
                    label = "Best Of",
                    unlitIcon = HighlightIcons.BestOfTrophyOutline,
                    litIcon = HighlightIcons.BestOfTrophyFilled,
                    isSelected = selectedIndex == 2,
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onModeSelected(ExploreSubMode.BEST_OF)
                    },
                )
            }
        }
    }
}

@Composable
private fun RowScope.ExploreSubNavSlot(
    label: String,
    unlitIcon: ImageVector,
    litIcon: ImageVector,
    isSelected: Boolean,
    onClick: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val lit by animateFloatAsState(
        targetValue = if (isSelected) 1f else 0f,
        animationSpec = tween(durationMillis = 200),
        label = "subnav_tab_lit",
    )
    val contentColor by animateColorAsState(
        targetValue = if (isSelected) Color.White else MochiTokens.SubtleText,
        animationSpec = spring(stiffness = 520f),
        label = "subnav_tab_color",
    )

    Box(
        modifier = Modifier
            .weight(1f)
            .fillMaxHeight()
            .padding(vertical = SubNavHighlightInset)
            .clip(RoundedCornerShape(19.dp))
            .pressBounce(interactionSource = interactionSource, pressedScale = 0.90f)
            .tvFocusable(shape = RoundedCornerShape(19.dp))
            .semantics {
                selected = isSelected
                contentDescription = label
            }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Tab,
                onClick = onClick,
            )
            .testTag("explore_subnav_${label.lowercase()}"),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = unlitIcon,
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier
                        .size(15.dp)
                        .graphicsLayer {
                            alpha = 0.72f * (1f - lit)
                            compositingStrategy = CompositingStrategy.ModulateAlpha
                        },
                )
                Icon(
                    imageVector = litIcon,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier
                        .size(15.dp)
                        .graphicsLayer {
                            alpha = lit
                            compositingStrategy = CompositingStrategy.ModulateAlpha
                        },
                )
            }
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = label,
                fontFamily = JioHotstarFontFamily,
                fontSize = 11.5.sp,
                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                color = contentColor,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun Modifier.subNavSlidingHighlight(
    selectedIndex: Int,
    slotCount: Int = 3,
): Modifier {
    val start = remember { Animatable(selectedIndex.toFloat()) }
    val end = remember { Animatable(selectedIndex.toFloat()) }

    LaunchedEffect(selectedIndex) {
        val target = selectedIndex.toFloat()
        val movingRight = target > (start.value + end.value) / 2f
        launch { start.animateTo(target, if (movingRight) SubNavTrailSpring else SubNavLeadSpring) }
        end.animateTo(target, if (movingRight) SubNavLeadSpring else SubNavTrailSpring)
    }

    return drawBehind {
        val slot = size.width / slotCount.coerceAtLeast(1).toFloat()
        val inset = SubNavHighlightInset.toPx()
        val halfGap = SubNavHighlightGap.toPx() / 2f
        val left = (start.value * slot + halfGap).coerceAtLeast(0f)
        val right = (end.value * slot + slot - halfGap).coerceAtMost(size.width)
        val pillWidth = (right - left).coerceAtLeast(0f)
        val pillHeight = (size.height - inset * 2f).coerceAtLeast(0f)
        val radius = CornerRadius(pillHeight / 2f)

        drawRoundRect(
            color = Color.White.copy(alpha = 0.14f),
            topLeft = Offset(left, inset),
            size = Size(pillWidth, pillHeight),
            cornerRadius = radius,
        )
        drawRoundRect(
            color = Color.White.copy(alpha = 0.22f),
            topLeft = Offset(left, inset),
            size = Size(pillWidth, pillHeight),
            cornerRadius = radius,
            style = androidx.compose.ui.graphics.drawscope.Stroke(width = 0.7.dp.toPx()),
        )
    }
}
