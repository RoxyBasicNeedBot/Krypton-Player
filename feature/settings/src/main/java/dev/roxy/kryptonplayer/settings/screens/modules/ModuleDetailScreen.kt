// Ported & adapted from Mochy Music v10.6.7 (079c5e5d), GPL-3.0:
// https://github.com/realidkroo/Mochy-Music
//   - ui/screens/settings/modules/ModuleScreen.kt
//   - ui/screens/settings/modules/ModuleCards.kt
//   - ui/screens/settings/modules/ModuleOptions.kt
package dev.roxy.kryptonplayer.settings.screens.modules

import android.os.Build
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import dev.roxy.kryptonplayer.core.data.modules.KryptonEndpointProbeResult
import dev.roxy.kryptonplayer.core.data.modules.KryptonModuleEntry
import dev.roxy.kryptonplayer.core.data.modules.KryptonModuleOrigin
import dev.roxy.kryptonplayer.core.data.modules.KryptonModuleSetting
import dev.roxy.kryptonplayer.core.data.modules.KryptonModuleSettingKind
import dev.roxy.kryptonplayer.core.data.modules.matchesModuleSettingCondition
import dev.roxy.kryptonplayer.core.ui.components.MochiSwitch
import dev.roxy.kryptonplayer.core.ui.modules.KryptonModuleBackdropPreview
import dev.roxy.kryptonplayer.core.ui.modules.validateAgslShaderCompilation
import dev.roxy.kryptonplayer.core.ui.theme.JioHotstarFontFamily
import dev.roxy.kryptonplayer.feature.settings.R as SettingsR
import java.io.File
import java.text.DateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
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

    val accentColor = remember(entry, activeLook) {
        val e = entry ?: return@remember Color(0xFF8E8E93)
        val lookAccent = activeLook.accentColorArgb
        if (e.enabled && activeLook.moduleId == e.id && lookAccent != null) {
            Color(lookAccent)
        } else {
            moduleAccentColor(e)
        }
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
    val shaderCheck by produceState<Map<String, String?>>(initialValue = emptyMap(), entry?.id, entry?.shaderFiles) {
        val current = entry ?: run {
            value = emptyMap()
            return@produceState
        }
        value = withContext(Dispatchers.IO) {
            current.shaderFiles.associate { path ->
                val name = File(path).name
                val src = viewModel.readShaderSource(current, path)
                val status = if (src == null) {
                    current.shaderValidationErrors[name] ?: "Blocked by sandbox"
                } else {
                    validateAgslShaderCompilation(src)
                }
                name to status
            }
        }
    }
    val bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val globalLook = dev.roxy.kryptonplayer.core.ui.modules.LocalKryptonActiveLook.current
    val detailBg = globalLook.backgroundColorArgb?.let { Color(it) } ?: Color.Black

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(detailBg),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(440.dp)
                .background(
                    Brush.verticalGradient(
                        0f to accentColor.copy(alpha = 0.24f),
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
                    accentColor = accentColor,
                    onToggle = { enabled -> viewModel.setEnabled(entry.id, enabled) },
                )

                if (entry.backdropShaderFiles.size > 1) {
                    Spacer(Modifier.height(10.dp))
                    BackdropShaderPickerCard(
                        entry = entry,
                        shaderSource = shaderSource,
                        accentColor = accentColor,
                        onSelect = { path -> viewModel.selectBackdropShader(entry.id, path) },
                    )
                }

                if (entry.settings.isNotEmpty()) {
                    Spacer(Modifier.height(10.dp))
                    ModuleOptionsCard(
                        entry = entry,
                        accentColor = accentColor,
                        onValueChange = { key, value -> viewModel.setSettingValue(entry.id, key, value) },
                        onReset = { viewModel.resetSettings(entry.id) },
                    )
                }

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
                    shaderCheck = shaderCheck,
                    coveredByName = coveredByName,
                    onProbeEndpoint = { url -> viewModel.probeEndpoint(url) },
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BackdropShaderPickerCard(
    entry: KryptonModuleEntry,
    shaderSource: String?,
    accentColor: Color,
    onSelect: (String) -> Unit,
) {
    PageCard(padding = 16.dp) {
        Text(
            text = "Backdrop shader",
            fontFamily = JioHotstarFontFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 11.sp,
            color = PageSoftText,
        )
        if (!shaderSource.isNullOrBlank()) {
            Spacer(Modifier.height(10.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(92.dp)
                    .clip(RoundedCornerShape(14.dp)),
            ) {
                KryptonModuleBackdropPreview(
                    shaderSource = shaderSource,
                    accentColor = accentColor,
                    animate = true,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            entry.backdropShaderFiles.forEach { path ->
                val selected = entry.backdropShaderFile == path
                val label = remember(path) {
                    File(path).nameWithoutExtension
                        .replace('_', ' ')
                        .replaceFirstChar { it.titlecase(Locale.ROOT) }
                }
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(if (selected) accentColor else Color.White.copy(alpha = 0.12f))
                        .clickable { onSelect(path) }
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                ) {
                    Text(
                        text = label,
                        fontFamily = JioHotstarFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 12.5.sp,
                        color = if (selected) {
                            if (accentColor.luminance() > 0.5f) Color.Black else Color.White
                        } else {
                            Color.White
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun ModuleOptionsCard(
    entry: KryptonModuleEntry,
    accentColor: Color,
    onValueChange: (String, String) -> Unit,
    onReset: () -> Unit,
) {
    val values = remember(entry.settings, entry.settingValues) { entry.effectiveSettingValues() }
    val groups = remember(entry.settings) {
        entry.settings
            .groupBy { it.group?.takeIf { g -> g.isNotBlank() } ?: "Options" }
            .entries
            .toList()
    }
    // Expand the first two sections (e.g. Look + Tab bar) by default; initialize any newly added groups after updates.
    val expandedMap = remember(entry.id) { mutableStateMapOf<String, Boolean>() }
    LaunchedEffect(groups) {
        groups.forEachIndexed { idx, (name, _) ->
            if (name !in expandedMap) {
                expandedMap[name] = idx < 2
            }
        }
    }

    PageCard(padding = 16.dp) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Module options",
                    fontFamily = JioHotstarFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 11.sp,
                    color = PageSoftText,
                )
                Text(
                    text = "${entry.settings.size} customizable controls",
                    fontFamily = JioHotstarFontFamily,
                    fontSize = 12.sp,
                    color = Color.White.copy(alpha = 0.55f),
                )
            }
            if (entry.settingValues.isNotEmpty()) {
                Text(
                    text = "Reset",
                    fontFamily = JioHotstarFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 12.5.sp,
                    color = accentColor,
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable(onClick = onReset)
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                )
            }
        }

        Spacer(Modifier.height(10.dp))

        groups.forEachIndexed { idx, (groupName, settings) ->
            val visibleSettings = settings.filter { setting ->
                matchesModuleSettingCondition(setting.whenCondition, values)
            }
            if (visibleSettings.isEmpty()) return@forEachIndexed
            val isExpanded = expandedMap[groupName] ?: false

            if (idx > 0) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp)
                        .height(0.75.dp)
                        .background(Color.White.copy(alpha = 0.10f)),
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { expandedMap[groupName] = !isExpanded }
                    .padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = groupName,
                    fontFamily = JioHotstarFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                    color = Color.White,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = "${visibleSettings.size}",
                    fontFamily = JioHotstarFontFamily,
                    fontSize = 12.sp,
                    color = PageSoftText,
                )
                Spacer(Modifier.width(4.dp))
                Icon(
                    imageVector = if (isExpanded) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                    contentDescription = null,
                    tint = Color.White.copy(alpha = 0.65f),
                    modifier = Modifier.size(18.dp),
                )
            }

            AnimatedVisibility(visible = isExpanded) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp, bottom = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    visibleSettings.forEach { setting ->
                        ModuleSettingControl(
                            setting = setting,
                            currentValue = values[setting.key] ?: setting.defaultValue,
                            accentColor = accentColor,
                            onValueChange = { next -> onValueChange(setting.key, next) },
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ModuleSettingControl(
    setting: KryptonModuleSetting,
    currentValue: String,
    accentColor: Color,
    onValueChange: (String) -> Unit,
) {
    when (setting.kind) {
        KryptonModuleSettingKind.TOGGLE -> {
            val checked = currentValue.equals("true", true) || currentValue == "1"
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onValueChange((!checked).toString()) },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = setting.label,
                        fontFamily = JioHotstarFontFamily,
                        fontWeight = FontWeight.Medium,
                        fontSize = 14.sp,
                        color = Color.White,
                    )
                    setting.description?.takeIf { it.isNotBlank() }?.let { desc ->
                        Text(
                            text = desc,
                            fontFamily = JioHotstarFontFamily,
                            fontSize = 11.5.sp,
                            color = PageSoftText,
                        )
                    }
                }
                Spacer(Modifier.width(10.dp))
                MochiSwitch(
                    checked = checked,
                    onCheckedChange = { next -> onValueChange(next.toString()) },
                )
            }
        }

        KryptonModuleSettingKind.SELECT -> {
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = setting.label,
                    fontFamily = JioHotstarFontFamily,
                    fontWeight = FontWeight.Medium,
                    fontSize = 14.sp,
                    color = Color.White,
                )
                Spacer(Modifier.height(6.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                    verticalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    setting.options.forEach { opt ->
                        val selected = opt.value == currentValue
                        val swatchColor = remember(opt.value) { parseModuleHexColor(opt.value) }
                        Row(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(
                                    if (selected) Color.White else Color.White.copy(alpha = 0.12f),
                                )
                                .then(
                                    if (selected) {
                                        Modifier
                                    } else {
                                        Modifier.border(
                                            width = 0.75.dp,
                                            color = Color.White.copy(alpha = 0.14f),
                                            shape = CircleShape,
                                        )
                                    },
                                )
                                .clickable { onValueChange(opt.value) }
                                .padding(horizontal = 12.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (swatchColor != null) {
                                Box(
                                    modifier = Modifier
                                        .size(11.dp)
                                        .clip(CircleShape)
                                        .background(swatchColor)
                                        .border(0.75.dp, Color.Black.copy(alpha = 0.25f), CircleShape),
                                )
                                Spacer(Modifier.width(6.dp))
                            }
                            Text(
                                text = opt.label,
                                fontFamily = JioHotstarFontFamily,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 12.sp,
                                color = if (selected) Color.Black else Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }

        KryptonModuleSettingKind.SLIDER -> {
            val minVal = setting.min ?: 0f
            val maxVal = setting.max ?: max(minVal, 1f)
            val safeMax = if (maxVal > minVal) maxVal else minVal + 1f
            val sliderEnabled = maxVal > minVal
            val step = setting.step?.takeIf { it > 0f }
            val latestValue by rememberUpdatedState(currentValue)
            val latestOnChange by rememberUpdatedState(onValueChange)
            var isDragging by remember(setting.key) { mutableStateOf(false) }
            var draft by remember(setting.key) {
                mutableFloatStateOf(currentValue.toFloatOrNull()?.coerceIn(minVal, safeMax) ?: minVal)
            }
            // Sync external resets/updates only when user is not actively dragging.
            LaunchedEffect(currentValue) {
                if (!isDragging) {
                    val incoming = currentValue.toFloatOrNull()?.coerceIn(minVal, safeMax) ?: minVal
                    draft = incoming
                }
            }
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = setting.label,
                        fontFamily = JioHotstarFontFamily,
                        fontWeight = FontWeight.Medium,
                        fontSize = 14.sp,
                        color = Color.White,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = formatSettingNumber(draft, step),
                        fontFamily = JioHotstarFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 12.5.sp,
                        color = accentColor,
                    )
                }
                Slider(
                    value = draft,
                    enabled = sliderEnabled,
                    onValueChange = { raw ->
                        isDragging = true
                        draft = if (step != null) {
                            val snapped = ((raw - minVal) / step).roundToInt() * step + minVal
                            snapped.coerceIn(minVal, safeMax)
                        } else {
                            raw
                        }
                    },
                    onValueChangeFinished = {
                        isDragging = false
                        val formatted = formatSettingNumber(draft, step)
                        if (formatted != latestValue) {
                            latestOnChange(formatted)
                        }
                    },
                    valueRange = minVal..safeMax,
                    colors = SliderDefaults.colors(
                        thumbColor = Color.White,
                        activeTrackColor = accentColor,
                        inactiveTrackColor = Color.White.copy(alpha = 0.22f),
                    ),
                )
            }
        }

        KryptonModuleSettingKind.TEXT -> {
            val latestValue by rememberUpdatedState(currentValue)
            val latestOnChange by rememberUpdatedState(onValueChange)
            var draft by remember(setting.key) { mutableStateOf(currentValue) }
            var dirty by remember(setting.key) { mutableStateOf(false) }
            LaunchedEffect(currentValue) {
                if (!dirty && draft != currentValue) {
                    draft = currentValue
                }
            }
            LaunchedEffect(draft, dirty) {
                if (dirty) {
                    delay(450)
                    dirty = false
                    if (draft != latestValue) {
                        latestOnChange(draft)
                    }
                }
            }
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = setting.label,
                    fontFamily = JioHotstarFontFamily,
                    fontWeight = FontWeight.Medium,
                    fontSize = 14.sp,
                    color = Color.White,
                )
                Spacer(Modifier.height(6.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color.White.copy(alpha = 0.12f))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                ) {
                    BasicTextField(
                        value = draft,
                        onValueChange = {
                            draft = it
                            dirty = true
                        },
                        singleLine = true,
                        textStyle = TextStyle(
                            color = Color.White,
                            fontFamily = JioHotstarFontFamily,
                            fontSize = 13.5.sp,
                        ),
                        cursorBrush = SolidColor(accentColor),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}

private fun formatSettingNumber(value: Float, step: Float?): String {
    if (step != null && step >= 1f) {
        return value.roundToInt().toString()
    }
    val decimals = if (step != null && step > 0f && step < 1f) {
        ceil(-log10(step.toDouble())).toInt().coerceIn(1, 4)
    } else {
        2
    }
    return String.format(Locale.US, "%.${decimals}f", value).trimEnd('0').trimEnd('.')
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
            !shaderSource.isNullOrBlank() && bannerModel == null -> KryptonModuleBackdropPreview(
                shaderSource = shaderSource,
                accentColor = accentColor,
                animate = true,
                modifier = Modifier.fillMaxSize(),
            )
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
    accentColor: Color,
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
                    .background(if (enabled) accentColor else Color.White.copy(alpha = 0.25f)),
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
            )
        }
    }
}

@Composable
private fun InfoCard(
    entry: KryptonModuleEntry,
    shaderCheck: Map<String, String?>,
    coveredByName: String?,
    onProbeEndpoint: suspend (String) -> KryptonEndpointProbeResult,
    onRaise: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val endpoints = entry.endpoints
    var probingUrl by remember(entry.id) { mutableStateOf<String?>(null) }
    var probeResults by remember(entry.id) { mutableStateOf<Map<String, Pair<Boolean, String>>>(emptyMap()) }
    var probeJob by remember(entry.id) { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    androidx.compose.runtime.DisposableEffect(entry.id) {
        onDispose { probeJob?.cancel() }
    }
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
                ?.removeSuffix(".git")
                ?.takeIf { it.isNotBlank() }
                ?: entry.origin.label
            KryptonModuleOrigin.FILE -> entry.origin.label
        }
    }

    PageCard(padding = 18.dp) {
        Text(
            text = "Module info & compatibility",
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
        if (entry.settings.isNotEmpty()) {
            InfoLine("Options", "${entry.settings.size} controls")
        }
        if (entry.shaderFiles.isNotEmpty()) {
            InfoLine("Shaders", "${entry.shaderFiles.size} AGSL")
        }
        if (entry.tabIconPaths.isNotEmpty()) {
            InfoLine("Tab icons", "${entry.tabIconPaths.size} custom")
        }
        if (entry.pageCount > 0) {
            InfoLine("Pages", "${entry.pageCount} declared (theme/options applied)")
        }
        if (entry.resources.isNotEmpty()) {
            InfoLine("Resources", entry.resources.joinToString(", "))
        }
        if (endpoints.isNotEmpty()) {
            Spacer(Modifier.height(6.dp))
            endpoints.forEach { ep ->
                val isProbing = probingUrl == ep
                val status = probeResults[ep]
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color.White.copy(alpha = 0.06f))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = ep.substringAfter("://").substringBefore('/'),
                            fontFamily = JioHotstarFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.5.sp,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.14f))
                                .clickable(enabled = probingUrl == null) {
                                    probeJob?.cancel()
                                    probingUrl = ep
                                    probeJob = scope.launch {
                                        try {
                                            val res = onProbeEndpoint(ep)
                                            val mapped = when (res) {
                                                is KryptonEndpointProbeResult.Ok -> true to "HTTP ${res.code} · ${res.latencyMs} ms"
                                                is KryptonEndpointProbeResult.Failed -> false to res.reason
                                            }
                                            probeResults = probeResults + (ep to mapped)
                                        } finally {
                                            if (probingUrl == ep) probingUrl = null
                                        }
                                    }
                                }
                                .padding(horizontal = 12.dp, vertical = 5.dp),
                        ) {
                            Text(
                                text = if (isProbing) "Testing…" else "Test",
                                fontFamily = JioHotstarFontFamily,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 11.5.sp,
                                color = Color.White,
                            )
                        }
                    }
                    status?.let { (ok, label) ->
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = label,
                            fontFamily = JioHotstarFontFamily,
                            fontSize = 11.sp,
                            color = if (ok) StatusOn else RemoveTint,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }

        if (shaderCheck.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            shaderCheck.forEach { (name, error) ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(vertical = 2.dp),
                ) {
                    ModuleStatusDot(
                        color = if (error == null) StatusOn else RemoveTint,
                        size = 6.dp,
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = if (error == null) "$name — OK" else "$name — $error",
                        fontFamily = JioHotstarFontFamily,
                        fontSize = 12.sp,
                        color = if (error == null) Color.White.copy(alpha = 0.78f) else RemoveTint,
                    )
                }
            }
        }

        if (entry.effectiveSettingValues()["barPlace"] == "hidden") {
            Spacer(Modifier.height(8.dp))
            Text(
                text = "Note: \"Hidden\" bar renders as Compact in Krypton so you can always navigate back.",
                fontFamily = JioHotstarFontFamily,
                fontSize = 11.5.sp,
                color = Color(0xFFFFD54F),
            )
        }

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
