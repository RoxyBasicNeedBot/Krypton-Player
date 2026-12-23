package dev.roxy.kryptonplayer.feature.videopicker.screens.telegram

import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import dev.roxy.kryptonplayer.core.ui.R as UiR
import dev.roxy.kryptonplayer.core.ui.components.HapticCue
import dev.roxy.kryptonplayer.core.ui.components.LocalMochyHaptics
import dev.roxy.kryptonplayer.core.ui.components.LottieStickerImage
import dev.roxy.kryptonplayer.core.ui.components.bouncyPress
import dev.roxy.kryptonplayer.core.ui.theme.JioHotstarFontFamily

internal const val TELEGRAM_BOT_HANDLE = "t.me/kryptonplayerbot"
internal const val TELEGRAM_BOT_URL = "https://t.me/kryptonplayerbot"

private object TgMonochrome {
    val SheetBg = Color(0xFF0E0E11)
    val Card = Color(0xFF17181D)
    val Elevated = Color(0xFF23242B)
    val LightDisc = Color(0xFFE5E5EA)
    val DarkInk = Color(0xFF111114)
    val Hairline = Color.White.copy(alpha = 0.08f)
    val HairlineStrong = Color.White.copy(alpha = 0.14f)
    val Divider = Color.White.copy(alpha = 0.06f)
    val Muted = Color(0xFF8E8E93)
    val Body = Color.White.copy(alpha = 0.80f)
    val Handle = Color.White.copy(alpha = 0.24f)
}

/**
 * Pure monochrome obsidian Telegram Cloud guide sheet with a proper 3-zone layout:
 * pinned header, bounded independently scrollable accordion body, and sticky bottom CTAs.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TelegramCloudGuideSheet(
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val uriHandler = LocalUriHandler.current
    val haptics = LocalMochyHaptics.current
    val screenHeightDp = LocalConfiguration.current.screenHeightDp.dp
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scrollState = rememberScrollState()

    var expandSteps by rememberSaveable { mutableStateOf(true) }
    var expandFeatures by rememberSaveable { mutableStateOf(false) }
    var expandCommands by rememberSaveable { mutableStateOf(false) }
    var expandPrivacy by rememberSaveable { mutableStateOf(false) }

    val copyText: (String, String) -> Unit = { value, label ->
        haptics.play(HapticCue.TICK)
        clipboard.setText(AnnotatedString(value))
        Toast.makeText(context, "$label copied", Toast.LENGTH_SHORT).show()
    }

    val openBot: () -> Unit = {
        haptics.play(HapticCue.TAP)
        try {
            uriHandler.openUri(TELEGRAM_BOT_URL)
        } catch (_: Exception) {
            copyText(TELEGRAM_BOT_URL, "Bot URL")
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = TgMonochrome.SheetBg,
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(top = 10.dp, bottom = 4.dp)
                    .width(36.dp)
                    .height(4.dp)
                    .clip(CircleShape)
                    .background(TgMonochrome.Handle),
            )
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = screenHeightDp * 0.78f),
        ) {
            // Zone 1: Pinned monochrome header (never scrolls away)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(TgMonochrome.LightDisc),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = painterResource(id = UiR.drawable.ic_telegram_monochrome),
                        contentDescription = null,
                        tint = TgMonochrome.DarkInk,
                        modifier = Modifier.size(22.dp),
                    )
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(1.dp),
                ) {
                    Text(
                        text = "Telegram Cloud",
                        fontFamily = JioHotstarFontFamily,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.025).em,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "@kryptonplayerbot · Setup & privacy",
                        fontFamily = JioHotstarFontFamily,
                        fontSize = 12.5.sp,
                        color = TgMonochrome.Muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(TgMonochrome.Elevated)
                        .bouncyPress(0.92f)
                        .clickable {
                            haptics.play(HapticCue.TAP)
                            onDismiss()
                        },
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

            HorizontalDivider(thickness = 0.5.dp, color = TgMonochrome.Divider)

            // Zone 2: Bounded independently scrollable accordion body
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .verticalScroll(scrollState)
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = "Turn Telegram into your private cloud video library — stream in HD without filling device storage, or save files offline anytime.",
                    fontFamily = JioHotstarFontFamily,
                    fontSize = 13.5.sp,
                    lineHeight = 19.sp,
                    color = TgMonochrome.Body,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
                )

                // 1. Setup Steps (expanded by default for immediate clarity)
                TgGuideSectionCard(
                    leading = {
                        Icon(
                            painter = painterResource(id = UiR.drawable.token),
                            contentDescription = null,
                            tint = if (expandSteps) TgMonochrome.DarkInk else Color.White,
                            modifier = Modifier.size(16.dp),
                        )
                    },
                    title = "Setup in 30 seconds",
                    subtitle = "4 simple steps with @kryptonplayerbot",
                    expanded = expandSteps,
                    onToggle = {
                        haptics.play(HapticCue.TICK)
                        expandSteps = !expandSteps
                    },
                ) {
                    TgGuideStep(
                        number = 1,
                        title = "Open the bot",
                        detail = "Tap Open Bot below (or search @kryptonplayerbot in Telegram) and tap Start.",
                        showConnector = true,
                    )
                    TgGuideStep(
                        number = 2,
                        title = "Forward any video",
                        detail = "Send or forward videos to the bot, or add channels once linked.",
                        showConnector = true,
                    )
                    TgGuideStep(
                        number = 3,
                        title = "Send /token",
                        detail = "The bot replies with your personal linking code (for example ARCH-XXXX).",
                        showConnector = true,
                    )
                    TgGuideStep(
                        number = 4,
                        title = "Paste & link",
                        detail = "Paste it on the previous screen — prefixes like /token or bot URLs are trimmed automatically.",
                        showConnector = false,
                    )
                }

                // 2. Features
                TgGuideSectionCard(
                    leading = {
                        Icon(
                            painter = painterResource(id = UiR.drawable.ic_telegram_monochrome),
                            contentDescription = null,
                            tint = if (expandFeatures) TgMonochrome.DarkInk else Color.White,
                            modifier = Modifier.size(15.dp),
                        )
                    },
                    title = "What you get",
                    subtitle = "Streaming, downloads, channels & Watch Party",
                    expanded = expandFeatures,
                    onToggle = {
                        haptics.play(HapticCue.TICK)
                        expandFeatures = !expandFeatures
                    },
                ) {
                    TgGuideIconRow(
                        icon = Icons.Rounded.PlayArrow,
                        title = "Direct HD Streaming",
                        description = "Play videos straight from Telegram without waiting for a full download.",
                    )
                    TgGuideDivider()
                    TgGuideIconRow(
                        icon = Icons.Rounded.Download,
                        title = "Offline Downloads",
                        description = "Pause, resume, retry, and control Wi-Fi or mobile auto-caching.",
                    )
                    TgGuideDivider()
                    TgGuideIconRow(
                        icon = Icons.Rounded.VideoLibrary,
                        title = "Channels, Search & Reels",
                        description = "Browse linked channels, sort files, and swipe through clips in Reels mode.",
                    )
                    TgGuideDivider()
                    TgGuideIconRow(
                        icon = Icons.Rounded.Groups,
                        title = "Watch Party & Multi-Account",
                        description = "Watch synced rooms via code or QR scan, and switch between linked accounts.",
                    )
                }

                // 3. Bot Commands
                TgGuideSectionCard(
                    leading = {
                        Icon(
                            imageVector = Icons.Rounded.ContentCopy,
                            contentDescription = null,
                            tint = if (expandCommands) TgMonochrome.DarkInk else Color.White,
                            modifier = Modifier.size(15.dp),
                        )
                    },
                    title = "Bot commands",
                    subtitle = "Tap any row to copy",
                    expanded = expandCommands,
                    onToggle = {
                        haptics.play(HapticCue.TICK)
                        expandCommands = !expandCommands
                    },
                ) {
                    TgGuideCommandRow(
                        command = "/start",
                        description = "Starts the bot and shows the welcome menu.",
                        onCopy = { copyText("/start", "/start") },
                    )
                    TgGuideDivider()
                    TgGuideCommandRow(
                        command = "/token",
                        description = "Generates or rotates your linking code.",
                        onCopy = { copyText("/token", "/token") },
                    )
                    TgGuideDivider()
                    TgGuideCommandRow(
                        command = "/learn",
                        description = "Shows the in-chat guide inside Telegram.",
                        onCopy = { copyText("/learn", "/learn") },
                    )
                    TgGuideDivider()
                    TgGuideCommandRow(
                        command = TELEGRAM_BOT_HANDLE,
                        description = "Official bot link.",
                        onCopy = { copyText(TELEGRAM_BOT_URL, "Bot URL") },
                    )
                }

                // 4. Privacy & Troubleshooting (with authentic monochrome animated shield)
                TgGuideSectionCard(
                    leading = {
                        LottieStickerImage(
                            resId = UiR.raw.anim_telegram_shield,
                            size = 18.dp,
                            isPlaying = true,
                            contentDescription = null,
                        )
                    },
                    title = "Privacy & troubleshooting",
                    subtitle = "Token-only auth · common fixes",
                    expanded = expandPrivacy,
                    onToggle = {
                        haptics.play(HapticCue.TICK)
                        expandPrivacy = !expandPrivacy
                    },
                    invertLeadingWhenExpanded = false,
                ) {
                    TgGuidePainterRow(
                        painter = painterResource(id = UiR.drawable.ic_custom_lock),
                        title = "No password or OTP",
                        description = "You never enter your phone number, 2FA password, or login code here.",
                    )
                    TgGuideDivider()
                    TgGuidePainterRow(
                        painter = painterResource(id = UiR.drawable.ic_custom_shield),
                        title = "Unlink or rotate anytime",
                        description = "Send /token in the bot to issue a fresh code, or remove accounts from the switcher.",
                    )
                    TgGuideDivider()
                    TgGuideTipBlock(
                        question = "Code invalid or 403 playback error?",
                        answer = "Send /token again to @kryptonplayerbot and reconnect with the latest code.",
                    )
                }
            }

            // Zone 3: Pinned bottom action bar (always visible above gesture bar)
            HorizontalDivider(thickness = 0.5.dp, color = TgMonochrome.Divider)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(TgMonochrome.SheetBg)
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Button(
                    onClick = openBot,
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color.White,
                        contentColor = TgMonochrome.DarkInk,
                    ),
                    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 12.dp),
                    modifier = Modifier
                        .weight(1.25f)
                        .height(48.dp)
                        .bouncyPress(0.97f),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.OpenInNew,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Open Bot",
                        fontFamily = JioHotstarFontFamily,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                    )
                }

                FilledTonalButton(
                    onClick = {
                        haptics.play(HapticCue.TAP)
                        onDismiss()
                    },
                    shape = CircleShape,
                    border = BorderStroke(0.6.dp, TgMonochrome.Hairline),
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = TgMonochrome.Elevated,
                        contentColor = Color.White,
                    ),
                    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 12.dp),
                    modifier = Modifier
                        .weight(0.75f)
                        .height(48.dp)
                        .bouncyPress(0.97f),
                ) {
                    Text(
                        text = "Done",
                        fontFamily = JioHotstarFontFamily,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
private fun TgGuideSectionCard(
    leading: @Composable () -> Unit,
    title: String,
    subtitle: String,
    expanded: Boolean,
    onToggle: () -> Unit,
    invertLeadingWhenExpanded: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = TgMonochrome.Card,
        border = BorderStroke(
            width = 0.6.dp,
            color = if (expanded) TgMonochrome.HairlineStrong else TgMonochrome.Hairline,
        ),
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize(animationSpec = tween(220)),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onToggle)
                    .padding(horizontal = 14.dp, vertical = 13.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(
                            if (expanded && invertLeadingWhenExpanded) TgMonochrome.LightDisc
                            else TgMonochrome.Elevated,
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    leading()
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(1.dp),
                ) {
                    Text(
                        text = title,
                        fontFamily = JioHotstarFontFamily,
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White,
                    )
                    Text(
                        text = subtitle,
                        fontFamily = JioHotstarFontFamily,
                        fontSize = 11.5.sp,
                        color = TgMonochrome.Muted,
                    )
                }

                Icon(
                    imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = if (expanded) "Collapse" else "Expand",
                    tint = TgMonochrome.Muted,
                    modifier = Modifier.size(20.dp),
                )
            }

            AnimatedVisibility(
                visible = expanded,
                enter = fadeIn(tween(160)) + expandVertically(tween(200)),
                exit = fadeOut(tween(120)) + shrinkVertically(tween(160)),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 14.dp, end = 14.dp, bottom = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    HorizontalDivider(thickness = 0.5.dp, color = TgMonochrome.Divider)
                    content()
                }
            }
        }
    }
}

@Composable
private fun TgGuideStep(
    number: Int,
    title: String,
    detail: String,
    showConnector: Boolean,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .clip(CircleShape)
                    .background(TgMonochrome.LightDisc),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = number.toString(),
                    fontFamily = JioHotstarFontFamily,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = TgMonochrome.DarkInk,
                )
            }
            if (showConnector) {
                Box(
                    modifier = Modifier
                        .padding(top = 3.dp)
                        .width(1.dp)
                        .height(22.dp)
                        .background(Color.White.copy(alpha = 0.12f)),
                )
            }
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = title,
                fontFamily = JioHotstarFontFamily,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = Color.White,
            )
            Text(
                text = detail,
                fontFamily = JioHotstarFontFamily,
                fontSize = 12.sp,
                lineHeight = 16.5.sp,
                color = TgMonochrome.Muted,
            )
        }
    }
}

@Composable
private fun TgGuideIconRow(
    icon: ImageVector,
    title: String,
    description: String,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(11.dp),
    ) {
        Box(
            modifier = Modifier
                .padding(top = 1.dp)
                .size(28.dp)
                .clip(CircleShape)
                .background(TgMonochrome.Elevated),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = Color.White.copy(alpha = 0.9f),
                modifier = Modifier.size(15.dp),
            )
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = title,
                fontFamily = JioHotstarFontFamily,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = Color.White,
            )
            Text(
                text = description,
                fontFamily = JioHotstarFontFamily,
                fontSize = 12.sp,
                lineHeight = 16.5.sp,
                color = TgMonochrome.Muted,
            )
        }
    }
}

@Composable
private fun TgGuidePainterRow(
    painter: Painter,
    title: String,
    description: String,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(11.dp),
    ) {
        Box(
            modifier = Modifier
                .padding(top = 1.dp)
                .size(28.dp)
                .clip(CircleShape)
                .background(TgMonochrome.Elevated),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painter,
                contentDescription = null,
                tint = Color.White.copy(alpha = 0.9f),
                modifier = Modifier.size(15.dp),
            )
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = title,
                fontFamily = JioHotstarFontFamily,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = Color.White,
            )
            Text(
                text = description,
                fontFamily = JioHotstarFontFamily,
                fontSize = 12.sp,
                lineHeight = 16.5.sp,
                color = TgMonochrome.Muted,
            )
        }
    }
}

@Composable
private fun TgGuideCommandRow(
    command: String,
    description: String,
    onCopy: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onCopy)
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            modifier = Modifier
                .clip(CircleShape)
                .background(TgMonochrome.Elevated)
                .padding(horizontal = 10.dp, vertical = 5.dp),
        ) {
            Text(
                text = command,
                fontFamily = FontFamily.Monospace,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                maxLines = 1,
            )
        }

        Text(
            text = description,
            fontFamily = JioHotstarFontFamily,
            fontSize = 11.5.sp,
            lineHeight = 15.5.sp,
            color = TgMonochrome.Muted,
            modifier = Modifier.weight(1f),
        )

        Icon(
            imageVector = Icons.Rounded.ContentCopy,
            contentDescription = "Copy $command",
            tint = Color.White.copy(alpha = 0.65f),
            modifier = Modifier.size(15.dp),
        )
    }
}

@Composable
private fun TgGuideTipBlock(
    question: String,
    answer: String,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            text = question,
            fontFamily = JioHotstarFontFamily,
            fontSize = 13.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = Color.White,
        )
        Text(
            text = answer,
            fontFamily = JioHotstarFontFamily,
            fontSize = 12.sp,
            lineHeight = 16.5.sp,
            color = TgMonochrome.Muted,
        )
    }
}

@Composable
private fun TgGuideDivider() {
    HorizontalDivider(thickness = 0.5.dp, color = TgMonochrome.Divider)
}
