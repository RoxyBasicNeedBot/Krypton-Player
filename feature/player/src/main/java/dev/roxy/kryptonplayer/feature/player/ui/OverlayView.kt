package dev.roxy.kryptonplayer.feature.player.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SliderColors
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.roxy.kryptonplayer.core.ui.components.MochyMotion
import dev.roxy.kryptonplayer.core.ui.components.NextSwitch
import dev.roxy.kryptonplayer.core.ui.designsystem.NextIcons
import dev.roxy.kryptonplayer.core.ui.modules.LocalKryptonActiveLook
import dev.roxy.kryptonplayer.core.ui.theme.JioHotstarFontFamily
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import dev.roxy.kryptonplayer.core.ui.theme.KryptonPlayerTheme
import dev.roxy.kryptonplayer.core.ui.theme.LocalIsDarkTheme

/**
 * Monochrome OLED sheet tokens matching Krypton Settings, Modules & Appearance screens.
 */
internal object FamPlayerMonochrome {
    val Surface1 = Color(0xFF000000)
    val Surface2 = Color(0xFF1C1C1E)
    val Surface3 = Color(0xFF282830)
    val SurfaceElevated = Color(0xFF2C2C2E)
    val Handle = Color(0x33FFFFFF)
    val White = Color(0xFFFFFFFF)
    val Silver = Color(0xFFD6D6DC)
    val Muted = Color(0xFF8E8E93)
    val Disabled = Color(0xFF64646C)
    val InkOnWhite = Color(0xFF0E0E10)
    val IconCircle = Color(0xFFE5E5EA)
    val IconInk = Color(0xFF1C1C1E)
    val BorderSubtle = Color(0x22FFFFFF)
    val BorderActive = Color(0xFFFFFFFF)
}

@Composable
fun BoxScope.OverlayView(
    modifier: Modifier = Modifier,
    show: Boolean,
    title: String,
    onClose: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val configuration = LocalConfiguration.current
    val layoutDirection = LocalLayoutDirection.current
    val isPortrait = configuration.isPortrait
    val activeLook = LocalKryptonActiveLook.current
    val canvasColor = activeLook.backgroundColorArgb?.let { Color(it) } ?: FamPlayerMonochrome.Surface1
    val safeDrawingInsets = WindowInsets.safeDrawing.asPaddingValues()
    val endPadding = safeDrawingInsets.calculateEndPadding(layoutDirection)
    val bottomPadding = if (isPortrait) {
        safeDrawingInsets.calculateBottomPadding()
    } else {
        WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    }

    val sheetShape = if (isPortrait) {
        RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    } else {
        RoundedCornerShape(topStart = 28.dp, bottomStart = 28.dp)
    }

    val monochromeScheme = MaterialTheme.colorScheme.copy(
        primary = FamPlayerMonochrome.White,
        onPrimary = FamPlayerMonochrome.InkOnWhite,
        primaryContainer = FamPlayerMonochrome.White,
        onPrimaryContainer = FamPlayerMonochrome.InkOnWhite,
        secondary = FamPlayerMonochrome.Silver,
        onSecondary = FamPlayerMonochrome.InkOnWhite,
        secondaryContainer = FamPlayerMonochrome.Surface3,
        onSecondaryContainer = FamPlayerMonochrome.White,
        surface = canvasColor,
        onSurface = FamPlayerMonochrome.White,
        surfaceVariant = FamPlayerMonochrome.Surface3,
        onSurfaceVariant = FamPlayerMonochrome.Muted,
        surfaceContainerLow = canvasColor,
        surfaceContainer = FamPlayerMonochrome.Surface2,
        surfaceContainerHigh = FamPlayerMonochrome.Surface3,
        surfaceContainerHighest = FamPlayerMonochrome.SurfaceElevated,
        outline = FamPlayerMonochrome.BorderActive,
        outlineVariant = FamPlayerMonochrome.BorderSubtle,
    )

    AnimatedVisibility(
        modifier = Modifier.align(
            if (isPortrait) Alignment.BottomCenter else Alignment.CenterEnd,
        ),
        visible = show,
        enter = if (isPortrait) {
            slideInVertically(tween(280, easing = MochyMotion.EaseOut)) { it / 2 } +
                fadeIn(tween(220)) +
                scaleIn(initialScale = 0.96f, animationSpec = tween(260, easing = MochyMotion.EaseOut))
        } else {
            slideInHorizontally(tween(280, easing = MochyMotion.EaseOut)) { it / 2 } +
                fadeIn(tween(220)) +
                scaleIn(initialScale = 0.96f, animationSpec = tween(260, easing = MochyMotion.EaseOut))
        },
        exit = if (isPortrait) {
            slideOutVertically(tween(200, easing = MochyMotion.EaseInOut)) { it / 2 } +
                fadeOut(tween(160)) +
                scaleOut(targetScale = 0.97f, animationSpec = tween(180))
        } else {
            slideOutHorizontally(tween(200, easing = MochyMotion.EaseInOut)) { it / 2 } +
                fadeOut(tween(160)) +
                scaleOut(targetScale = 0.97f, animationSpec = tween(180))
        },
    ) {
        Surface(
            shape = sheetShape,
            color = canvasColor.copy(alpha = 0.98f),
            tonalElevation = 0.dp,
            modifier = modifier
                .then(
                    if (isPortrait) {
                        Modifier
                            .fillMaxWidth()
                            .fillMaxHeight(0.86f)
                    } else {
                        Modifier
                            .fillMaxWidth(0.50f)
                            .fillMaxHeight()
                    },
                )
                .border(
                    width = 0.75.dp,
                    color = Color.White.copy(alpha = 0.10f),
                    shape = sheetShape,
                ),
        ) {
            CompositionLocalProvider(LocalIsDarkTheme provides true) {
                MaterialTheme(colorScheme = monochromeScheme) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(end = endPadding, bottom = bottomPadding),
                    ) {
                        // Clean OLED header matching Modules & Settings
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(
                                    top = if (isPortrait) 10.dp else 18.dp,
                                    bottom = 12.dp,
                                    start = 22.dp,
                                    end = 18.dp,
                                ),
                        ) {
                            if (isPortrait) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(bottom = 12.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .width(40.dp)
                                            .height(4.dp)
                                            .clip(CircleShape)
                                            .background(FamPlayerMonochrome.Handle),
                                    )
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = title,
                                    fontFamily = JioHotstarFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 23.sp,
                                    letterSpacing = (-0.5).sp,
                                    color = FamPlayerMonochrome.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                if (onClose != null) {
                                    Box(
                                        modifier = Modifier
                                            .size(36.dp)
                                            .clip(CircleShape)
                                            .background(FamPlayerMonochrome.SurfaceElevated)
                                            .clickable(onClick = onClose),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Close,
                                            contentDescription = "Close",
                                            tint = Color.White,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                }
                            }
                        }
                        content()
                    }
                }
            }
        }
    }
}

@Composable
internal fun FamMonochromeSectionHeader(
    text: String,
    modifier: Modifier = Modifier,
) {
    Text(
        text = text.uppercase(),
        fontFamily = JioHotstarFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 11.sp,
        letterSpacing = 0.9.sp,
        color = FamPlayerMonochrome.Muted,
        modifier = modifier,
    )
}

@Composable
internal fun FamMonochromePillTabRow(
    tabs: List<Pair<ImageVector, String>>,
    selectedIndex: Int,
    onTabSelected: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = CircleShape,
        color = FamPlayerMonochrome.Surface2,
        border = BorderStroke(1.dp, FamPlayerMonochrome.BorderSubtle),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            tabs.forEachIndexed { index, (icon, label) ->
                val isSelected = selectedIndex == index
                val interactionSource = remember { MutableInteractionSource() }
                val isPressed by interactionSource.collectIsPressedAsState()
                val pressScale by animateFloatAsState(
                    targetValue = if (isPressed) 0.96f else 1f,
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioMediumBouncy,
                        stiffness = Spring.StiffnessMedium,
                    ),
                    label = "tabScale",
                )
                val pillColor by animateColorAsState(
                    targetValue = if (isSelected) FamPlayerMonochrome.White else Color.Transparent,
                    animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                    label = "tabBg",
                )
                val contentColor by animateColorAsState(
                    targetValue = if (isSelected) FamPlayerMonochrome.InkOnWhite else FamPlayerMonochrome.Muted,
                    animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                    label = "tabFg",
                )

                Row(
                    modifier = Modifier
                        .weight(1f)
                        .height(38.dp)
                        .graphicsLayer {
                            scaleX = pressScale
                            scaleY = pressScale
                        }
                        .clip(CircleShape)
                        .background(pillColor)
                        .clickable(
                            interactionSource = interactionSource,
                            indication = null,
                            onClick = { onTabSelected(index) },
                        )
                        .padding(horizontal = 8.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = contentColor,
                        modifier = Modifier.size(15.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = label,
                        fontFamily = JioHotstarFontFamily,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                        fontSize = 12.sp,
                        color = contentColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
internal fun FamMonochromePillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    primary: Boolean = true,
    enabled: Boolean = true,
    compact: Boolean = false,
    leadingIcon: ImageVector? = null,
    trailingIcon: ImageVector? = null,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (isPressed && enabled) 0.96f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "pillBtnScale",
    )

    val containerColor = when {
        !enabled -> FamPlayerMonochrome.Surface2
        primary -> FamPlayerMonochrome.White
        else -> FamPlayerMonochrome.Surface3
    }
    val contentColor = when {
        !enabled -> FamPlayerMonochrome.Disabled
        primary -> FamPlayerMonochrome.InkOnWhite
        else -> FamPlayerMonochrome.White
    }
    val border = if (!primary && enabled) {
        BorderStroke(1.dp, FamPlayerMonochrome.BorderSubtle)
    } else if (!enabled) {
        BorderStroke(1.dp, FamPlayerMonochrome.BorderSubtle.copy(alpha = 0.5f))
    } else {
        null
    }

    Surface(
        modifier = modifier
            .heightIn(min = if (compact) 38.dp else 46.dp)
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            }
            .clip(CircleShape)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled,
                onClick = onClick,
            ),
        shape = CircleShape,
        color = containerColor,
        border = border,
    ) {
        Row(
            modifier = Modifier.padding(
                horizontal = if (compact) 14.dp else 18.dp,
                vertical = if (compact) 8.dp else 11.dp,
            ),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (leadingIcon != null) {
                Icon(
                    imageVector = leadingIcon,
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier.size(if (compact) 15.dp else 17.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
            }
            Text(
                text = text,
                fontFamily = JioHotstarFontFamily,
                fontWeight = if (primary) FontWeight.Bold else FontWeight.SemiBold,
                fontSize = if (compact) 12.sp else 13.sp,
                color = contentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (trailingIcon != null) {
                Spacer(modifier = Modifier.width(6.dp))
                Icon(
                    imageVector = trailingIcon,
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier.size(if (compact) 15.dp else 17.dp),
                )
            }
        }
    }
}

@Composable
internal fun FamMonochromeChip(
    text: String,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    enabled: Boolean = true,
    leadingIcon: ImageVector? = null,
    onClick: (() -> Unit)? = null,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (isPressed && enabled && onClick != null) 0.95f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "chipScale",
    )
    val bgColor by animateColorAsState(
        targetValue = when {
            selected -> FamPlayerMonochrome.White
            else -> FamPlayerMonochrome.Surface3
        },
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "chipBg",
    )
    val fgColor = when {
        !enabled -> FamPlayerMonochrome.Disabled
        selected -> FamPlayerMonochrome.InkOnWhite
        else -> FamPlayerMonochrome.Silver
    }

    Surface(
        modifier = modifier
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            }
            .clip(CircleShape)
            .then(
                if (onClick != null) {
                    Modifier.clickable(
                        interactionSource = interactionSource,
                        indication = null,
                        enabled = enabled,
                        onClick = onClick,
                    )
                } else {
                    Modifier
                },
            ),
        shape = CircleShape,
        color = bgColor,
        border = BorderStroke(
            width = 1.dp,
            color = if (selected) FamPlayerMonochrome.White else FamPlayerMonochrome.BorderSubtle,
        ),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            if (leadingIcon != null) {
                Icon(
                    imageVector = leadingIcon,
                    contentDescription = null,
                    tint = fgColor,
                    modifier = Modifier.size(13.dp),
                )
            }
            Text(
                text = text,
                fontFamily = JioHotstarFontFamily,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                fontSize = 11.sp,
                color = fgColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun FamMonochromeListRow(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    badges: List<String> = emptyList(),
    leadingIcon: ImageVector? = null,
    selected: Boolean = false,
    highlighted: Boolean = false,
    showRadio: Boolean = false,
    enabled: Boolean = true,
    onClick: (() -> Unit)? = null,
    trailingContent: (@Composable () -> Unit)? = null,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (isPressed && enabled && onClick != null) 0.985f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "listRowScale",
    )
    val containerColor by animateColorAsState(
        targetValue = when {
            selected -> FamPlayerMonochrome.Surface3
            highlighted -> FamPlayerMonochrome.SurfaceElevated
            else -> FamPlayerMonochrome.Surface2
        },
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "listRowBg",
    )
    val borderColor by animateColorAsState(
        targetValue = when {
            selected -> FamPlayerMonochrome.BorderActive
            highlighted -> FamPlayerMonochrome.Silver.copy(alpha = 0.45f)
            else -> FamPlayerMonochrome.BorderSubtle
        },
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "listRowBorder",
    )
    val radioInnerSize by animateDpAsState(
        targetValue = if (selected) 10.dp else 0.dp,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "radioInnerSize",
    )

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            }
            .clip(RoundedCornerShape(18.dp))
            .then(
                if (onClick != null) {
                    Modifier.clickable(
                        interactionSource = interactionSource,
                        indication = null,
                        enabled = enabled,
                        onClick = onClick,
                    )
                } else {
                    Modifier
                },
            ),
        shape = RoundedCornerShape(18.dp),
        color = containerColor,
        border = BorderStroke(
            width = if (selected) 1.4.dp else 1.dp,
            color = borderColor,
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (leadingIcon != null) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(
                            if (selected) FamPlayerMonochrome.White else FamPlayerMonochrome.Surface3,
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = leadingIcon,
                        contentDescription = null,
                        tint = if (selected) FamPlayerMonochrome.InkOnWhite else FamPlayerMonochrome.Silver,
                        modifier = Modifier.size(19.dp),
                    )
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = title,
                    fontFamily = JioHotstarFontFamily,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                    fontSize = 14.sp,
                    color = if (enabled) FamPlayerMonochrome.White else FamPlayerMonochrome.Disabled,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        fontFamily = JioHotstarFontFamily,
                        fontWeight = FontWeight.Normal,
                        fontSize = 12.sp,
                        color = FamPlayerMonochrome.Muted,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (badges.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.padding(top = 2.dp),
                    ) {
                        badges.forEach { badge ->
                            Box(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(
                                        if (selected) {
                                            FamPlayerMonochrome.White.copy(alpha = 0.16f)
                                        } else {
                                            FamPlayerMonochrome.SurfaceElevated
                                        },
                                    )
                                    .border(
                                        1.dp,
                                        FamPlayerMonochrome.BorderSubtle,
                                        CircleShape,
                                    )
                                    .padding(horizontal = 8.dp, vertical = 2.dp),
                            ) {
                                Text(
                                    text = badge,
                                    fontFamily = JioHotstarFontFamily,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 10.sp,
                                    color = if (selected) FamPlayerMonochrome.White else FamPlayerMonochrome.Silver,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
            }

            if (trailingContent != null) {
                trailingContent()
            } else if (showRadio) {
                Box(
                    modifier = Modifier
                        .size(22.dp)
                        .clip(CircleShape)
                        .border(
                            width = 1.6.dp,
                            color = if (selected) FamPlayerMonochrome.White else FamPlayerMonochrome.Muted,
                            shape = CircleShape,
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    if (radioInnerSize > 0.dp) {
                        Box(
                            modifier = Modifier
                                .size(radioInnerSize)
                                .clip(CircleShape)
                                .background(FamPlayerMonochrome.White),
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun FamMonochromeToggleRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    leadingIcon: ImageVector? = null,
    enabled: Boolean = true,
) {
    FamMonochromeListRow(
        title = title,
        subtitle = subtitle,
        leadingIcon = leadingIcon,
        selected = false,
        enabled = enabled,
        onClick = { if (enabled) onCheckedChange(!checked) },
        modifier = modifier,
        trailingContent = {
            NextSwitch(
                checked = checked,
                onCheckedChange = onCheckedChange,
                enabled = enabled,
            )
        },
    )
}

@Composable
internal fun FamMonochromeToastBanner(
    message: String?,
    modifier: Modifier = Modifier,
) {
    AnimatedVisibility(
        visible = !message.isNullOrBlank(),
        enter = fadeIn(tween(180)) + slideInVertically(tween(220, easing = MochyMotion.EaseOut)) { it / 2 },
        exit = fadeOut(tween(160)) + slideOutVertically(tween(180)) { it / 2 },
        modifier = modifier,
    ) {
        Surface(
            shape = CircleShape,
            color = FamPlayerMonochrome.SurfaceElevated,
            border = BorderStroke(1.dp, FamPlayerMonochrome.White.copy(alpha = 0.25f)),
            shadowElevation = 6.dp,
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(18.dp)
                        .clip(CircleShape)
                        .background(FamPlayerMonochrome.White),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = NextIcons.Check,
                        contentDescription = null,
                        tint = FamPlayerMonochrome.InkOnWhite,
                        modifier = Modifier.size(12.dp),
                    )
                }
                Text(
                    text = message.orEmpty(),
                    fontFamily = JioHotstarFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 12.sp,
                    color = FamPlayerMonochrome.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
internal fun famMonochromeSliderColors(): SliderColors = SliderDefaults.colors(
    thumbColor = FamPlayerMonochrome.White,
    activeTrackColor = FamPlayerMonochrome.White,
    inactiveTrackColor = FamPlayerMonochrome.Surface3,
    activeTickColor = FamPlayerMonochrome.InkOnWhite,
    inactiveTickColor = FamPlayerMonochrome.Muted,
)

@Preview
@Composable
private fun PreviewOverlayView() {
    KryptonPlayerTheme {
        Box(modifier = Modifier.fillMaxSize()) {
            OverlayView(modifier = Modifier.align(Alignment.BottomCenter), title = "Selector view", show = true) {
                Text("Lorem ipsum dolor sit amet, consectetur adipiscing elit. Lorem ipsum")
            }
        }
    }
}
