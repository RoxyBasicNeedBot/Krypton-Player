// Ported & adapted from Mochy Music v10.6.7 (079c5e5d), GPL-3.0:
// https://github.com/realidkroo/Mochy-Music
//   - ui/screens/settings/modules/ModuleScreen.kt
//   - ui/screens/settings/modules/ModuleCards.kt
package dev.roxy.kryptonplayer.settings.screens.modules

import android.os.Build
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import dev.roxy.kryptonplayer.core.data.modules.KryptonModuleEntry
import dev.roxy.kryptonplayer.core.data.modules.KryptonModuleOrigin
import dev.roxy.kryptonplayer.core.ui.components.MochiSwitch
import dev.roxy.kryptonplayer.core.ui.modules.KryptonModuleBackdropPreview
import dev.roxy.kryptonplayer.core.ui.theme.JioHotstarFontFamily
import dev.roxy.kryptonplayer.feature.settings.R as SettingsR
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val BannerHeight = 260.dp
private val PageCardColor = Color.White.copy(alpha = 0.10f)
private val PageCardShape = RoundedCornerShape(22.dp)
private val PageSoftText = Color.White.copy(alpha = 0.62f)

@Composable
fun ModuleDetailScreen(
    moduleId: String,
    onNavigateUp: () -> Unit,
    viewModel: ModulesViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val entries by viewModel.entries.collectAsStateWithLifecycle()
    val activeLook by viewModel.activeLook.collectAsStateWithLifecycle()
    val statusMessage by viewModel.statusMessage.collectAsStateWithLifecycle()
    val entry = remember(entries, moduleId) { entries.firstOrNull { it.id == moduleId } }
    var confirmRemove by remember { mutableStateOf(false) }

    LaunchedEffect(statusMessage) {
        val message = statusMessage ?: return@LaunchedEffect
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
        viewModel.clearStatusMessage()
    }

    val accentColor = remember(entry) {
        entry?.let(::moduleAccentColor) ?: Color(0xFF8E8E93)
    }
    val shaderSource by produceState<String?>(initialValue = null, entry?.id, entry?.backdropShaderFile, entry?.glassShaderFile) {
        val current = entry ?: run {
            value = null
            return@produceState
        }
        val path = current.backdropShaderFile ?: current.glassShaderFile
        value = if (path == null) {
            null
        } else {
            withContext(Dispatchers.IO) { viewModel.readShaderSource(current, path) }
        }
    }
    val bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(440.dp)
                .background(
                    Brush.verticalGradient(
                        0f to accentColor.copy(alpha = 0.22f),
                        0.65f to accentColor.copy(alpha = 0.06f),
                        1f to Color.Transparent,
                    ),
                ),
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState()),
        ) {
            if (entry == null) {
                Spacer(Modifier.height(BannerHeight))
                Text(
                    text = "Module not found",
                    fontFamily = JioHotstarFontFamily,
                    fontSize = 15.sp,
                    color = PageSoftText,
                    modifier = Modifier.align(Alignment.CenterHorizontally),
                )
                return@Column
            }

            ModuleBanner(
                bannerPath = entry.bannerPath,
                iconPath = entry.iconPath,
                shaderSource = shaderSource,
                accentColor = accentColor,
            )

            Column(modifier = Modifier.padding(horizontal = 20.dp)) {
                ModuleHeader(entry = entry)

                Spacer(Modifier.height(20.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp)
                        .height(1.dp)
                        .background(Color.White.copy(alpha = 0.22f)),
                )
                Spacer(Modifier.height(20.dp))

                EnableCard(
                    enabled = entry.enabled,
                    onToggle = { enabled -> viewModel.setEnabled(entry.id, enabled) },
                )

                Spacer(Modifier.height(10.dp))

                val coveredByName = remember(entry, activeLook) {
                    val topId = activeLook.moduleId
                    if (entry.isLookModule && entry.enabled && topId != null && topId != entry.id) {
                        activeLook.moduleName ?: "Another look"
                    } else {
                        null
                    }
                }
                InfoCard(
                    entry = entry,
                    coveredByName = coveredByName,
                    onRaise = { viewModel.raisePriority(entry.id) },
                )

                if (!entry.isBuiltIn) {
                    Spacer(Modifier.height(18.dp))
                    RemoveButton(onClick = { confirmRemove = true })
                }

                Spacer(Modifier.height(bottom + 40.dp))
            }
        }

        FloatingBackButton(onClick = onNavigateUp)
    }

    if (confirmRemove && entry != null) {
        RemoveModuleDialog(
            name = entry.name,
            onDismiss = { confirmRemove = false },
            onConfirm = {
                confirmRemove = false
                if (viewModel.remove(entry.id)) {
                    onNavigateUp()
                }
            },
        )
    }
}

@Composable
private fun ModuleBanner(
    bannerPath: String?,
    iconPath: String?,
    shaderSource: String?,
    accentColor: Color,
) {
    val context = LocalContext.current
    val bannerModel = remember(bannerPath) { moduleArtModel(bannerPath) }
    val iconModel = remember(iconPath) { moduleArtModel(iconPath) }
    val fade = remember {
        Brush.verticalGradient(
            0f to Color.Black,
            0.55f to Color.Black,
            1f to Color.Transparent,
        )
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(BannerHeight)
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithContent {
                drawContent()
                drawRect(fade, blendMode = BlendMode.DstIn)
            },
    ) {
        when {
            bannerModel != null -> AsyncImage(
                model = ImageRequest.Builder(context)
                    .data(bannerModel)
                    .crossfade(true)
                    .build(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            iconModel != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> AsyncImage(
                model = ImageRequest.Builder(context)
                    .data(iconModel)
                    .crossfade(true)
                    .build(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = 0.55f }
                    .blur(48.dp),
            )
            !shaderSource.isNullOrBlank() -> KryptonModuleBackdropPreview(
                shaderSource = shaderSource,
                accentColor = accentColor,
                animate = true,
                modifier = Modifier.fillMaxSize(),
            )
            else -> Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                accentColor.copy(alpha = 0.28f),
                                accentColor.copy(alpha = 0.08f),
                                Color.Transparent,
                            ),
                        ),
                    ),
            )
        }
    }
}

@Composable
private fun ModuleHeader(entry: KryptonModuleEntry) {
    val flairs = remember(entry) { displayModuleFlairs(entry) }
    Column(modifier = Modifier.pullUp(78.dp)) {
        ModuleLogo(entry = entry, size = 92.dp, cornerRatio = 0.22f)
        Spacer(Modifier.height(18.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = entry.name,
                fontFamily = JioHotstarFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 32.sp,
                letterSpacing = (-1).sp,
                lineHeight = 36.sp,
                color = Color.White,
                modifier = Modifier.weight(1f, fill = false),
            )
            Spacer(Modifier.width(12.dp))
            ModuleStatusDot(
                color = if (entry.enabled) StatusOn else StatusOff,
                size = 18.dp,
            )
        }
        if (flairs.isNotEmpty()) {
            Spacer(Modifier.height(6.dp))
            ModuleFlairRow(flairs = flairs, small = false, wrap = true)
        }
        if (entry.description.isNotBlank()) {
            Spacer(Modifier.height(8.dp))
            Text(
                text = entry.description,
                fontFamily = JioHotstarFontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 15.sp,
                lineHeight = 20.sp,
                color = Color.White.copy(alpha = 0.92f),
            )
        }
    }
}

private fun Modifier.pullUp(by: Dp): Modifier = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints)
    val lift = by.roundToPx()
    layout(placeable.width, (placeable.height - lift).coerceAtLeast(0)) {
        placeable.place(0, -lift)
    }
}

@Composable
private fun FloatingBackButton(onClick: () -> Unit) {
    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier = Modifier
            .padding(top = top + 14.dp, start = 18.dp)
            .size(40.dp)
            .mochyPressBounce(interaction, pressedScale = 0.92f)
            .clip(CircleShape)
            .background(Color.Black.copy(alpha = 0.35f))
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(SettingsR.drawable.mochy10_arrow_back),
            contentDescription = "Back",
            tint = Color.White,
            modifier = Modifier.size(18.dp),
        )
    }
}

@Composable
private fun PageCard(
    padding: Dp = 16.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(PageCardShape)
            .background(PageCardColor)
            .padding(padding),
        content = content,
    )
}

@Composable
private fun EnableCard(
    enabled: Boolean,
    onToggle: (Boolean) -> Unit,
) {
    PageCard(padding = 14.dp) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onToggle(!enabled) },
        ) {
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = if (enabled) 0.9f else 0.35f)),
                contentAlignment = Alignment.Center,
            ) {
                if (enabled) {
                    Icon(
                        painter = painterResource(SettingsR.drawable.mochy10_check),
                        contentDescription = null,
                        tint = Color.Black,
                        modifier = Modifier.size(15.dp),
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
            Text(
                text = "Enable",
                fontFamily = JioHotstarFontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 15.sp,
                color = Color.White,
                modifier = Modifier.weight(1f),
            )
            MochiSwitch(
                checked = enabled,
                onCheckedChange = onToggle,
                onTrackColor = StatusOn,
            )
        }
    }
}

@Composable
private fun InfoCard(
    entry: KryptonModuleEntry,
    coveredByName: String?,
    onRaise: () -> Unit,
) {
    val addedLabel = remember(entry.addedAt) {
        if (entry.addedAt > 0L) {
            DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(entry.addedAt))
        } else {
            null
        }
    }
    val sourceLabel = remember(entry.origin, entry.sourceUrl) {
        when (entry.origin) {
            KryptonModuleOrigin.BUILT_IN -> "Built-in"
            KryptonModuleOrigin.WEB -> entry.sourceUrl
                ?.substringAfter("://")
                ?.substringBefore('/')
                ?.takeIf { it.isNotBlank() }
                ?: entry.origin.label
            KryptonModuleOrigin.FILE -> entry.origin.label
        }
    }

    PageCard(padding = 18.dp) {
        Text(
            text = "Module info",
            fontFamily = JioHotstarFontFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 11.sp,
            color = PageSoftText,
        )
        Spacer(Modifier.height(6.dp))
        addedLabel?.let { InfoLine("Added", it) }
        InfoLine("Source", sourceLabel)
        InfoLine("Version", entry.version)
        entry.author.takeIf { it.isNotBlank() }?.let { InfoLine("Author", it) }
        InfoLine("Status", if (entry.enabled) "Enabled" else "Disabled")

        if (coveredByName != null) {
            Spacer(Modifier.height(10.dp))
            Text(
                text = "Covered by $coveredByName.",
                fontFamily = JioHotstarFontFamily,
                fontSize = 12.sp,
                lineHeight = 17.sp,
                color = PageSoftText,
            )
            Spacer(Modifier.height(10.dp))
            val raiseInteraction = remember { MutableInteractionSource() }
            Row(
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(46.dp)
                    .mochyPressBounce(raiseInteraction, pressedScale = 0.97f)
                    .clip(CircleShape)
                    .background(Color.White)
                    .clickable(
                        interactionSource = raiseInteraction,
                        indication = null,
                        onClick = onRaise,
                    )
                    .padding(horizontal = 16.dp),
            ) {
                Text(
                    text = "Put this look on top",
                    fontFamily = JioHotstarFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp,
                    color = Color.Black,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun InfoLine(label: String, value: String) {
    Row(modifier = Modifier.padding(vertical = 2.dp)) {
        Text(
            text = "$label ",
            fontFamily = JioHotstarFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 15.sp,
            color = Color.White,
        )
        Text(
            text = value,
            fontFamily = JioHotstarFontFamily,
            fontWeight = FontWeight.Medium,
            fontSize = 15.sp,
            color = Color.White.copy(alpha = 0.8f),
        )
    }
}

@Composable
private fun RemoveButton(onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .mochyPressBounce(interaction, pressedScale = 0.97f)
            .clip(PageCardShape)
            .background(RemoveBg)
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = 18.dp, vertical = 15.dp),
    ) {
        Icon(
            painter = painterResource(SettingsR.drawable.mochy10_delete),
            contentDescription = null,
            tint = RemoveTint,
            modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.width(12.dp))
        Text(
            text = "Remove this module",
            fontFamily = JioHotstarFontFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 15.sp,
            color = RemoveTint,
        )
    }
}
