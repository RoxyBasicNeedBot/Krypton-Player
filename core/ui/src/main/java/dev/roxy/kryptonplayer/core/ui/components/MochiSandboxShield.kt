package dev.roxy.kryptonplayer.core.ui.components

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.roxy.kryptonplayer.core.data.torrent.SandboxPrivacyUiState
import java.util.Locale

private val SandboxSafeFill = Color(0x1F30D158)
private val SandboxSafeAccent = Color(0xFF4CD964)
private val SandboxBetaAmber = Color(0xFFF5E27A)

internal fun defaultSandboxPrivacyUiState(): SandboxPrivacyUiState = SandboxPrivacyUiState(
    sandboxEnabled = true,
    strictAnonymousMode = true,
    includeAdultInSearch = false,
    lastBlockedFilesCount = 0,
    lastBlockedSummary = "",
    sandboxCacheBytes = 0L,
    isolatedProcessVerified = true,
)

/**
 * Mochi-styled monospace pill badge modeled after Mochi's BetaBadge.
 */
@Composable
fun MochiSandboxBadge(
    modifier: Modifier = Modifier,
    text: String = "SANDBOX BETA",
    verified: Boolean = false,
    onClick: (() -> Unit)? = null,
) {
    val accent = if (verified) SandboxSafeAccent else SandboxBetaAmber
    val shape = RoundedCornerShape(6.dp)
    val interactiveModifier = if (onClick != null) {
        modifier
            .clip(shape)
            .bouncyPress()
            .clickable(onClick = onClick)
    } else {
        modifier.clip(shape)
    }

    Box(
        modifier = interactiveModifier
            .background(accent.copy(alpha = 0.12f))
            .border(0.75.dp, accent.copy(alpha = 0.55f), shape)
            .padding(horizontal = 6.dp, vertical = 2.5.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            fontFamily = FontFamily.Monospace,
            fontSize = 8.5.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.45.sp,
            color = accent,
            maxLines = 1,
        )
    }
}

/**
 * Mochi bottom sheet explaining Krypton's on-device Sandbox Shield isolation,
 * P2P peer visibility notice, and interactive privacy/search/cache controls.
 */
@Composable
fun SandboxShieldSheet(
    sandboxState: SandboxPrivacyUiState,
    onStrictAnonymousChange: (Boolean) -> Unit,
    onIncludeAdultChange: (Boolean) -> Unit,
    onClearSandboxCache: () -> Long,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val cacheLabel = formatSandboxByteSize(sandboxState.sandboxCacheBytes)

    MochiActionBottomSheet(onDismissRequest = onDismiss) {
        MochiActionSheetHeader(
            title = "Sandbox Shield",
            subtitle = if (sandboxState.isolatedProcessVerified) {
                "Isolated :torrent_sandbox process active"
            } else {
                "On-device payload isolation & P2P privacy"
            },
            leading = {
                Box(
                    modifier = Modifier
                        .size(46.dp)
                        .background(SandboxSafeFill),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Shield,
                        contentDescription = null,
                        tint = SandboxSafeAccent,
                        modifier = Modifier.size(23.dp),
                    )
                }
            },
            titleBadge = {
                MochiSandboxBadge(
                    text = if (sandboxState.isolatedProcessVerified) "ISOLATED" else "SANDBOX BETA",
                    verified = sandboxState.isolatedProcessVerified,
                )
            },
            trailing = {
                IconButton(onClick = onDismiss) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Close Sandbox Shield",
                        tint = MochiTokens.SubtleText,
                    )
                }
            },
        )

        // Green security card modeled after Mochi ScriptWarningSheet
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = SandboxSafeFill,
            border = BorderStroke(0.75.dp, SandboxSafeAccent.copy(alpha = 0.35f)),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.VerifiedUser,
                        contentDescription = null,
                        tint = SandboxSafeAccent,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = "What Krypton Sandboxes",
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                    )
                }

                SandboxBulletRow(
                    text = "Isolated :torrent_sandbox process inspects archives & payloads with zero storage, network, or key access.",
                )
                SandboxBulletRow(
                    text = "Blocks .exe, .apk, .dex, ELF binaries, path traversal, and zip-bombs before extraction.",
                )
                SandboxBulletRow(
                    text = "Confines temporary files to a .nomedia scoped app cache with a 2 GiB auto-LRU limit.",
                )
                SandboxBulletRow(
                    text = "Disables LSD, UPnP, and NAT-PMP LAN leaks, masks peer fingerprint, enforces encrypted P2P, and blocks SSRF trackers.",
                )
            }
        }

        // Peer visibility notice card
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MochiTokens.ElevatedSurface,
            border = BorderStroke(0.6.dp, SandboxBetaAmber.copy(alpha = 0.28f)),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Visibility,
                        contentDescription = null,
                        tint = SandboxBetaAmber,
                        modifier = Modifier.size(17.dp),
                    )
                    Text(
                        text = "Peer Visibility Notice",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White,
                    )
                }
                Text(
                    text = "BitTorrent swarms inherently see your device's public IP unless you route traffic through a system VPN. Torrent Search runs through Cloudflare Edge so your device never contacts indexer websites directly.",
                    fontSize = 11.5.sp,
                    lineHeight = 16.sp,
                    color = MochiTokens.SubtleText,
                )
            }
        }

        if (sandboxState.lastBlockedFilesCount > 0) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = SandboxBetaAmber.copy(alpha = 0.11f),
                border = BorderStroke(0.6.dp, SandboxBetaAmber.copy(alpha = 0.38f)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Block,
                        contentDescription = null,
                        tint = SandboxBetaAmber,
                        modifier = Modifier.size(18.dp),
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Blocked ${sandboxState.lastBlockedFilesCount} unsafe file(s)",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White,
                        )
                        if (sandboxState.lastBlockedSummary.isNotBlank()) {
                            Text(
                                text = sandboxState.lastBlockedSummary,
                                fontSize = 11.sp,
                                color = MochiTokens.SubtleText,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }

        // Interactive toggles card
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MochiTokens.CardSurface,
            border = BorderStroke(0.6.dp, MochiTokens.HairlineBorder),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                SandboxToggleRow(
                    title = "Strict Anonymous Mode",
                    subtitle = "Forces libtorrent anonymous_mode and hides client fingerprint strings",
                    checked = sandboxState.strictAnonymousMode,
                    onCheckedChange = onStrictAnonymousChange,
                )
                HorizontalDivider(
                    color = MochiTokens.HairlineBorder,
                    thickness = 0.6.dp,
                    modifier = Modifier.padding(horizontal = 14.dp),
                )
                SandboxToggleRow(
                    title = "Include 18+ / Adult Sites in Global Search",
                    subtitle = "Enables Adult/XXX indexers (XXXClub, Sukebei, TPB 500) in All & global queries",
                    checked = sandboxState.includeAdultInSearch,
                    onCheckedChange = onIncludeAdultChange,
                )
            }
        }

        // Storage footer row
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MochiTokens.CardSurface,
            border = BorderStroke(0.6.dp, MochiTokens.HairlineBorder),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Sandbox Cache • $cacheLabel",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White,
                    )
                    Text(
                        text = "Scoped .nomedia workspace (2 GiB LRU cap)",
                        fontSize = 11.sp,
                        color = MochiTokens.SubtleText,
                    )
                }

                Surface(
                    onClick = {
                        val freedBytes = onClearSandboxCache()
                        val freedText = if (freedBytes > 0L) {
                            "Cleared ${formatSandboxByteSize(freedBytes)} from sandbox cache"
                        } else {
                            "Sandbox cache is already clean"
                        }
                        Toast.makeText(context, freedText, Toast.LENGTH_SHORT).show()
                    },
                    shape = CircleShape,
                    color = MochiTokens.ElevatedSurface,
                    border = BorderStroke(0.6.dp, MochiTokens.HairlineBorder),
                    modifier = Modifier.bouncyPress(),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteSweep,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(15.dp),
                        )
                        Text(
                            text = "Clear Sandbox Cache",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White,
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(2.dp))
    }
}

@Composable
private fun SandboxBulletRow(text: String) {
    Row(
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(
            imageVector = Icons.Rounded.CheckCircle,
            contentDescription = null,
            tint = SandboxSafeAccent,
            modifier = Modifier
                .padding(top = 2.dp)
                .size(14.dp),
        )
        Text(
            text = text,
            fontSize = 11.5.sp,
            lineHeight = 16.sp,
            color = Color.White.copy(alpha = 0.88f),
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun SandboxToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = title,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = Color.White,
            )
            Text(
                text = subtitle,
                fontSize = 11.sp,
                lineHeight = 15.sp,
                color = MochiTokens.SubtleText,
            )
        }
        Spacer(modifier = Modifier.width(4.dp))
        MochiSwitch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            onTrackColor = SandboxSafeAccent,
        )
    }
}

internal fun formatSandboxByteSize(bytes: Long): String {
    if (bytes <= 0L) return "0 B"
    val units = arrayOf("B", "KB", "MB", "GB", "TB")
    var value = bytes.toDouble()
    var unitIndex = 0
    while (value >= 1024.0 && unitIndex < units.lastIndex) {
        value /= 1024.0
        unitIndex++
    }
    return if (unitIndex == 0) {
        "${bytes} B"
    } else {
        String.format(Locale.US, "%.1f %s", value, units[unitIndex])
    }
}
