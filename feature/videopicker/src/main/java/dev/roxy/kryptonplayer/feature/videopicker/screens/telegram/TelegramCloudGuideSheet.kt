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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.roxy.kryptonplayer.core.ui.components.MochiActionBottomSheet
import dev.roxy.kryptonplayer.core.ui.components.MochiActionSheetHeader
import dev.roxy.kryptonplayer.core.ui.components.MochiTokens
import dev.roxy.kryptonplayer.core.ui.components.bouncyPress
import dev.roxy.kryptonplayer.core.ui.designsystem.NextIcons

internal const val TELEGRAM_BOT_HANDLE = "t.me/kryptonplayerbot"
internal const val TELEGRAM_BOT_URL = "https://t.me/kryptonplayerbot"

/**
 * Collapsible obsidian-glass bottom sheet explaining what Telegram Cloud is,
 * its real capabilities, step-by-step setup, bot commands, privacy notes, and quick fixes.
 */
@Composable
internal fun TelegramCloudGuideSheet(
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val uriHandler = LocalUriHandler.current

    var expandFeatures by rememberSaveable { mutableStateOf(true) }
    var expandHowItWorks by rememberSaveable { mutableStateOf(true) }
    var expandCommands by rememberSaveable { mutableStateOf(false) }
    var expandPrivacy by rememberSaveable { mutableStateOf(false) }
    var expandTips by rememberSaveable { mutableStateOf(false) }

    val copyText: (String, String) -> Unit = { value, label ->
        clipboard.setText(AnnotatedString(value))
        Toast.makeText(context, "$label copied", Toast.LENGTH_SHORT).show()
    }

    val openBot: () -> Unit = {
        try {
            uriHandler.openUri(TELEGRAM_BOT_URL)
        } catch (_: Exception) {
            Toast.makeText(context, "Couldn't open Telegram. Link copied.", Toast.LENGTH_SHORT).show()
            clipboard.setText(AnnotatedString(TELEGRAM_BOT_URL))
        }
    }

    MochiActionBottomSheet(onDismissRequest = onDismiss) {
        MochiActionSheetHeader(
            title = "Telegram Cloud Guide",
            subtitle = "What it does, how linking works & bot commands",
            leading = {
                Icon(
                    painter = painterResource(id = NextIcons.TelegramCloud),
                    contentDescription = null,
                    modifier = Modifier.size(28.dp),
                    tint = Color.Unspecified,
                )
            },
        )

        // Hero summary banner
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = Color.Transparent,
            border = BorderStroke(0.75.dp, Color.White.copy(alpha = 0.14f)),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.linearGradient(
                            colors = listOf(
                                Color(0xFF22252E),
                                Color(0xFF15171D),
                            ),
                        ),
                    )
                    .padding(14.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(30.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.10f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Info,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                    Text(
                        text = "Telegram Cloud turns Telegram into your personal cloud video library. Save or forward videos to the bot, stream them instantly in HD without filling phone storage, or download for offline playback.",
                        style = MaterialTheme.typography.bodySmall,
                        fontSize = 12.5.sp,
                        lineHeight = 18.sp,
                        color = Color.White.copy(alpha = 0.88f),
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(2.dp))

        // 1. Key Features (Collapsible)
        TelegramGuideAccordionCard(
            icon = Icons.Rounded.AutoAwesome,
            title = "What you get with Telegram Cloud",
            subtitle = "5 built-in features unlocked after linking",
            expanded = expandFeatures,
            onToggle = { expandFeatures = !expandFeatures },
        ) {
            GuideFeatureRow(
                icon = Icons.Rounded.PlayCircle,
                title = "Direct HD Streaming",
                description = "Play movies and clips straight from Telegram without waiting for a full download or using phone storage.",
            )
            GuideDivider()
            GuideFeatureRow(
                icon = Icons.Rounded.Download,
                title = "Offline Downloads & Auto-Cache",
                description = "Download files locally with Pause, Resume, and Retry, plus Wi-Fi or mobile data auto-download controls.",
            )
            GuideDivider()
            GuideFeatureRow(
                icon = Icons.Rounded.VideoLibrary,
                title = "Channels, Search & Continue Watching",
                description = "Add Telegram channels to browse videos and posts, sort or filter downloaded files, like favorites, and resume playback.",
            )
            GuideDivider()
            GuideFeatureRow(
                icon = Icons.Rounded.Groups,
                title = "Watch Party & Share Links",
                description = "Host synced watch rooms with a room code or QR scan, or create time-limited share links for any video.",
            )
            GuideDivider()
            GuideFeatureRow(
                icon = Icons.Rounded.Bolt,
                title = "Multi-Account & Vertical Reels",
                description = "Connect and switch between multiple Telegram Cloud accounts and swipe through clips in full-screen Reels mode.",
            )
        }

        // 2. How it works (Collapsible)
        TelegramGuideAccordionCard(
            icon = Icons.Rounded.Lightbulb,
            title = "How it works (Step-by-step)",
            subtitle = "Takes under 30 seconds to link",
            expanded = expandHowItWorks,
            onToggle = { expandHowItWorks = !expandHowItWorks },
        ) {
            GuideTimelineStep(
                number = 1,
                title = "Open the Krypton Player bot",
                detail = "Tap Open Bot below (or visit $TELEGRAM_BOT_HANDLE in Telegram) and tap Start.",
                showConnector = true,
            )
            GuideTimelineStep(
                number = 2,
                title = "Save or forward your videos",
                detail = "Send or forward any video/file directly to the bot. After linking, you can also add Telegram channels inside the app.",
                showConnector = true,
            )
            GuideTimelineStep(
                number = 3,
                title = "Request your linking code",
                detail = "Send /token to the bot to receive your unique code (for example ARCH-XXXX or a bot link).",
                showConnector = true,
            )
            GuideTimelineStep(
                number = 4,
                title = "Paste the code on this screen",
                detail = "Tap Paste in the code box and press Link Account. The app strips /token or link prefixes automatically.",
                showConnector = true,
            )
            GuideTimelineStep(
                number = 5,
                title = "Stream, download & organize",
                detail = "Your Telegram Cloud library syncs right away so you can stream, download, search, or start a Watch Party.",
                showConnector = false,
            )
        }

        // 3. Bot Commands (Collapsible)
        TelegramGuideAccordionCard(
            icon = Icons.Rounded.CheckCircle,
            title = "Bot commands & quick copy",
            subtitle = "Tap any item to copy it to your clipboard",
            expanded = expandCommands,
            onToggle = { expandCommands = !expandCommands },
        ) {
            GuideCopyCommandRow(
                command = "/start",
                description = "Starts the bot and shows the welcome menu.",
                onCopy = { copyText("/start", "/start") },
            )
            GuideDivider()
            GuideCopyCommandRow(
                command = "/token",
                description = "Generates or refreshes your linking code for this app.",
                onCopy = { copyText("/token", "/token") },
            )
            GuideDivider()
            GuideCopyCommandRow(
                command = "/learn",
                description = "Opens the step-by-step usage guide inside Telegram.",
                onCopy = { copyText("/learn", "/learn") },
            )
            GuideDivider()
            GuideCopyCommandRow(
                command = TELEGRAM_BOT_HANDLE,
                description = "Official bot URL — share or open in Telegram.",
                onCopy = { copyText(TELEGRAM_BOT_URL, "Bot URL") },
            )
        }

        // 4. Privacy & Security (Collapsible)
        TelegramGuideAccordionCard(
            icon = Icons.Rounded.Security,
            title = "Privacy & safety",
            subtitle = "Token-only linking — no password or OTP",
            expanded = expandPrivacy,
            onToggle = { expandPrivacy = !expandPrivacy },
        ) {
            GuideFeatureRow(
                icon = Icons.Rounded.Lock,
                title = "No phone number or password asked",
                description = "Linking uses only the code issued by the Telegram bot — you never type your Telegram password or OTP here.",
            )
            GuideDivider()
            GuideFeatureRow(
                icon = Icons.Rounded.CheckCircle,
                title = "Refresh or unlink anytime",
                description = "Send /token to rotate your code, or disconnect and remove accounts anytime from the Account Switcher.",
            )
            GuideDivider()
            GuideFeatureRow(
                icon = Icons.Rounded.Download,
                title = "Files stay in Telegram unless saved",
                description = "Streaming keeps storage usage light. Files are only saved to device storage when you choose to download them.",
            )
        }

        // 5. Quick Fixes (Collapsible)
        TelegramGuideAccordionCard(
            icon = Icons.Rounded.Build,
            title = "Quick tips & troubleshooting",
            subtitle = "Solutions for common linking or playback issues",
            expanded = expandTips,
            onToggle = { expandTips = !expandTips },
        ) {
            GuideTipRow(
                question = "Code says invalid or expired?",
                answer = "Send /token again to @kryptonplayerbot and paste the latest code without extra text.",
            )
            GuideDivider()
            GuideTipRow(
                question = "Stream gives a 403 or authorization error?",
                answer = "Your streaming token may have expired. Request a fresh /token from the bot and reconnect.",
            )
            GuideDivider()
            GuideTipRow(
                question = "Want to connect more than one account?",
                answer = "Once linked, open the Account Switcher inside Telegram Cloud to add or switch between accounts.",
            )
        }

        Spacer(modifier = Modifier.height(6.dp))

        // Bottom CTA row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Button(
                onClick = openBot,
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color.White,
                    contentColor = MochiTokens.SheetBackground,
                ),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                modifier = Modifier
                    .weight(1.2f)
                    .height(46.dp)
                    .bouncyPress(),
            ) {
                Icon(
                    imageVector = Icons.Rounded.OpenInNew,
                    contentDescription = null,
                    modifier = Modifier.size(17.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "Open Bot",
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    softWrap = false,
                )
            }

            FilledTonalButton(
                onClick = onDismiss,
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(0.75.dp, MochiTokens.HairlineBorder),
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = MochiTokens.ElevatedSurface,
                    contentColor = Color.White,
                ),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                modifier = Modifier
                    .weight(0.8f)
                    .height(46.dp)
                    .bouncyPress(),
            ) {
                Text(
                    text = "Got it",
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
    }
}

@Composable
private fun TelegramGuideAccordionCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    expanded: Boolean,
    onToggle: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MochiTokens.CardSurface,
        border = BorderStroke(
            width = 0.75.dp,
            color = if (expanded) Color.White.copy(alpha = 0.16f) else MochiTokens.HairlineBorder,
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
                            if (expanded) Color(0xFFE5E5EA) else Color.White.copy(alpha = 0.08f),
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = if (expanded) Color(0xFF1C1C1E) else Color.White,
                        modifier = Modifier.size(17.dp),
                    )
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(1.dp),
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White,
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        fontSize = 11.5.sp,
                        color = MochiTokens.SubtleText,
                    )
                }

                Icon(
                    imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = if (expanded) "Collapse" else "Expand",
                    tint = Color.White.copy(alpha = 0.72f),
                    modifier = Modifier.size(20.dp),
                )
            }

            AnimatedVisibility(
                visible = expanded,
                enter = fadeIn(tween(180)) + expandVertically(tween(220)),
                exit = fadeOut(tween(140)) + shrinkVertically(tween(180)),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 14.dp, end = 14.dp, bottom = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    HorizontalDivider(color = MochiTokens.HairlineBorder)
                    content()
                }
            }
        }
    }
}

@Composable
private fun GuideFeatureRow(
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
                .clip(RoundedCornerShape(9.dp))
                .background(Color.White.copy(alpha = 0.08f))
                .border(0.5.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(9.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = Color.White.copy(alpha = 0.92f),
                modifier = Modifier.size(15.dp),
            )
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = Color.White,
            )
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                fontSize = 12.sp,
                lineHeight = 16.5.sp,
                color = MochiTokens.SubtleText,
            )
        }
    }
}

@Composable
private fun GuideTimelineStep(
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
                    .background(Color.White.copy(alpha = 0.12f))
                    .border(0.75.dp, Color.White.copy(alpha = 0.24f), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = number.toString(),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                )
            }
            if (showConnector) {
                Box(
                    modifier = Modifier
                        .padding(top = 3.dp)
                        .width(1.dp)
                        .height(22.dp)
                        .background(Color.White.copy(alpha = 0.14f)),
                )
            }
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = Color.White,
            )
            Text(
                text = detail,
                style = MaterialTheme.typography.bodySmall,
                fontSize = 12.sp,
                lineHeight = 16.5.sp,
                color = MochiTokens.SubtleText,
            )
        }
    }
}

@Composable
private fun GuideCopyCommandRow(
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
                .clip(RoundedCornerShape(9.dp))
                .background(MochiTokens.ElevatedSurface)
                .border(0.6.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(9.dp))
                .padding(horizontal = 9.dp, vertical = 5.dp),
        ) {
            Text(
                text = command,
                fontFamily = FontFamily.Monospace,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                maxLines = 1,
            )
        }

        Text(
            text = description,
            style = MaterialTheme.typography.bodySmall,
            fontSize = 11.5.sp,
            lineHeight = 15.5.sp,
            color = MochiTokens.SubtleText,
            modifier = Modifier.weight(1f),
        )

        Box(
            modifier = Modifier
                .size(28.dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.08f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.ContentCopy,
                contentDescription = "Copy $command",
                tint = Color.White.copy(alpha = 0.82f),
                modifier = Modifier.size(14.dp),
            )
        }
    }
}

@Composable
private fun GuideTipRow(
    question: String,
    answer: String,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            text = question,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            color = Color.White,
        )
        Text(
            text = answer,
            style = MaterialTheme.typography.bodySmall,
            fontSize = 12.sp,
            lineHeight = 16.5.sp,
            color = MochiTokens.SubtleText,
        )
    }
}

@Composable
private fun GuideDivider() {
    HorizontalDivider(color = MochiTokens.HairlineBorder.copy(alpha = 0.65f))
}
