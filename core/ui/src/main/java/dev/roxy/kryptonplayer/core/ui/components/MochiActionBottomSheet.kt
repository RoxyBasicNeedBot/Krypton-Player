@file:OptIn(ExperimentalMaterial3Api::class)

package dev.roxy.kryptonplayer.core.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Shared Mochi monochrome obsidian tokens modeled after Mochi Music sheets & controls. */
object MochiTokens {
    val SheetBackground = Color(0xFF0D0D10)
    val CardSurface = Color(0xFF1A1B20)
    val ElevatedSurface = Color(0xFF23242A)
    val DestructiveSurface = Color(0xFF231619)
    val DestructiveAccent = Color(0xFFFF7A7A)
    val PausedAccent = Color(0xFFFBBF24)
    val HairlineBorder = Color.White.copy(alpha = 0.09f)
    val SubtleText = Color.White.copy(alpha = 0.62f)
    val DragHandle = Color.White.copy(alpha = 0.28f)
}

/**
 * Smooth Mochi-styled ModalBottomSheet with pure obsidian surface, pill drag handle,
 * and scrollable vertical spacing for 3-dot action menus across the app.
 */
@Composable
fun MochiActionBottomSheet(
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    scrollable: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        containerColor = MochiTokens.SheetBackground,
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(top = 10.dp, bottom = 6.dp)
                    .width(36.dp)
                    .height(4.dp)
                    .clip(CircleShape)
                    .background(MochiTokens.DragHandle),
            )
        },
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .then(if (scrollable) Modifier.verticalScroll(rememberScrollState()) else Modifier)
                .navigationBarsPadding()
                .padding(horizontal = 16.dp)
                .padding(top = 4.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            content = content,
        )
    }
}

/** Header row inside [MochiActionBottomSheet] displaying artwork/avatar, title, subtitle, and optional badge or action. */
@Composable
fun MochiActionSheetHeader(
    title: String,
    subtitle: String? = null,
    modifier: Modifier = Modifier,
    leading: (@Composable BoxScope.() -> Unit)? = null,
    titleBadge: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (leading != null) {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(MochiTokens.CardSurface)
                    .border(0.75.dp, MochiTokens.HairlineBorder, RoundedCornerShape(10.dp)),
                contentAlignment = Alignment.Center,
                content = leading,
            )
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                titleBadge?.invoke()
            }
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MochiTokens.SubtleText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        trailing?.invoke()
    }
}

/** 2-column quick-action bento tile (e.g., Play / Watch Party, Refresh / Sort) matching Mochi 3-dot sheets. */
@Composable
fun MochiQuickActionTile(
    label: String,
    icon: ImageVector? = null,
    painter: Painter? = null,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    tint: Color = Color.White,
) {
    val contentAlpha = if (enabled) 1f else 0.4f
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(14.dp),
        color = MochiTokens.CardSurface,
        border = BorderStroke(0.6.dp, MochiTokens.HairlineBorder),
        modifier = modifier
            .heightIn(min = 74.dp)
            .bouncyPress(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = tint.copy(alpha = contentAlpha),
                    modifier = Modifier.size(21.dp),
                )
            } else if (painter != null) {
                Icon(
                    painter = painter,
                    contentDescription = null,
                    tint = tint.copy(alpha = contentAlpha),
                    modifier = Modifier.size(21.dp),
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = Color.White.copy(alpha = contentAlpha),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** Full-width Mochi pill menu item row matching Mochi 3-dot action lists. */
@Composable
fun MochiActionSheetRow(
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    icon: ImageVector? = null,
    painter: Painter? = null,
    enabled: Boolean = true,
    isDestructive: Boolean = false,
    trailing: (@Composable () -> Unit)? = null,
) {
    val contentColor = if (isDestructive) MochiTokens.DestructiveAccent else Color.White
    val containerColor = if (isDestructive) MochiTokens.DestructiveSurface else MochiTokens.CardSurface
    val borderColor = if (isDestructive) MochiTokens.DestructiveAccent.copy(alpha = 0.16f) else MochiTokens.HairlineBorder
    val alphaFactor = if (enabled) 1f else 0.4f

    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(14.dp),
        color = containerColor,
        border = BorderStroke(0.6.dp, borderColor),
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = contentColor.copy(alpha = alphaFactor),
                    modifier = Modifier.size(20.dp),
                )
            } else if (painter != null) {
                Icon(
                    painter = painter,
                    contentDescription = null,
                    tint = contentColor.copy(alpha = alphaFactor),
                    modifier = Modifier.size(20.dp),
                )
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = contentColor.copy(alpha = alphaFactor),
                    fontSize = 15.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MochiTokens.SubtleText.copy(alpha = alphaFactor * 0.85f),
                        fontSize = 11.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            trailing?.invoke()
        }
    }
}

/**
 * Clean static-circle Mochi download / progress control replacing spinning wavy rings.
 * Shows an idle monochrome arrow pill before download, and a crisp thin progress ring
 * with pause/resume control while active.
 */
@Composable
fun MochiDownloadActionControl(
    downloadProgress: Float?,
    isPaused: Boolean,
    onStartDownload: () -> Unit,
    onPauseResume: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 32.dp,
    onCancel: (() -> Unit)? = null,
) {
    if (downloadProgress == null) {
        Box(
            modifier = modifier
                .size(size)
                .clip(CircleShape)
                .background(MochiTokens.ElevatedSurface)
                .border(0.75.dp, Color.White.copy(alpha = 0.14f), CircleShape)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onStartDownload,
                )
                .bouncyPress(),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.ArrowDownward,
                contentDescription = "Download",
                tint = Color.White,
                modifier = Modifier.size(16.dp),
            )
        }
    } else {
        Row(
            modifier = modifier,
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            val resolvedProgress = if (downloadProgress > 0f) downloadProgress.coerceIn(0.02f, 1f) else 0.15f
            val ringTint = if (isPaused) MochiTokens.PausedAccent else Color.White
            Box(
                modifier = Modifier.size(size),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator(
                    progress = { resolvedProgress },
                    modifier = Modifier.fillMaxSize(),
                    strokeWidth = 2.dp,
                    color = ringTint,
                    trackColor = Color.White.copy(alpha = 0.16f),
                    strokeCap = StrokeCap.Round,
                )
                IconButton(
                    onClick = onPauseResume,
                    modifier = Modifier
                        .size(size - 4.dp)
                        .clip(CircleShape)
                        .background(MochiTokens.CardSurface.copy(alpha = 0.92f)),
                ) {
                    Icon(
                        imageVector = if (isPaused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                        contentDescription = if (isPaused) "Resume Download" else "Pause Download",
                        tint = ringTint,
                        modifier = Modifier.size(14.dp),
                    )
                }
            }
            if (onCancel != null) {
                Box(
                    modifier = Modifier
                        .size(size - 4.dp)
                        .clip(CircleShape)
                        .background(MochiTokens.DestructiveSurface.copy(alpha = 0.92f))
                        .border(0.6.dp, MochiTokens.DestructiveAccent.copy(alpha = 0.25f), CircleShape)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = onCancel,
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Cancel Download",
                        tint = MochiTokens.DestructiveAccent,
                        modifier = Modifier.size(13.dp),
                    )
                }
            }
        }
    }
}
