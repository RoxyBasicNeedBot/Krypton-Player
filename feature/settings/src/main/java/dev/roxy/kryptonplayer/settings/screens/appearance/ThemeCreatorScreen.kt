package dev.roxy.kryptonplayer.settings.screens.appearance

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import dev.roxy.kryptonplayer.core.ui.components.launchSafely
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import dev.roxy.kryptonplayer.core.ui.theme.LocalIsDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.ElevatedButton
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.roxy.kryptonplayer.core.data.repository.PreferencesRepository
import dev.roxy.kryptonplayer.core.model.ApplicationPreferences
import dev.roxy.kryptonplayer.core.ui.components.MochiSettingsCard
import dev.roxy.kryptonplayer.core.ui.components.MochiSettingsColors
import dev.roxy.kryptonplayer.core.ui.components.MochiSubScreenTopBar
import dev.roxy.kryptonplayer.core.ui.preview.DayNightPreview
import dev.roxy.kryptonplayer.core.ui.theme.ColorSaver
import dev.roxy.kryptonplayer.core.ui.theme.KryptonPlayerTheme
import dev.roxy.kryptonplayer.core.ui.theme.ThemePalettes
import dev.roxy.kryptonplayer.core.ui.theme.ThemeSeedPalette
import dev.roxy.kryptonplayer.core.ui.theme.ThemeSeedPaletteCodec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

private enum class SeedRole {
    PRIMARY,
    SECONDARY,
    TERTIARY,
    NEUTRAL,
}

@HiltViewModel
class ThemeCreatorViewModel @Inject constructor(
    private val preferencesRepository: PreferencesRepository,
) : ViewModel() {
    val applicationPreferences = preferencesRepository.applicationPreferences
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = ApplicationPreferences()
        )

    fun updateCustomTheme(customThemeValue: String) {
        viewModelScope.launch {
            preferencesRepository.updateApplicationPreferences {
                it.copy(
                    customThemeValue = customThemeValue,
                    useDynamicColors = false
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ThemeCreatorScreen(
    onNavigateUp: () -> Unit,
    viewModel: ThemeCreatorViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val preferences by viewModel.applicationPreferences.collectAsState()

    val customThemeValue = preferences.customThemeValue

    val seedFromPrefs = remember(customThemeValue) {
        if (customThemeValue.isNotBlank()) {
            ThemeSeedPaletteCodec.decodeFromPreference(customThemeValue)
                ?: ThemePalettes.findById(customThemeValue)?.toSeedPalette()
                ?: ThemePalettes.Default.toSeedPalette()
        } else {
            ThemePalettes.Default.toSeedPalette()
        }
    }

    var themeName by rememberSaveable(customThemeValue) {
        mutableStateOf(ThemeSeedPaletteCodec.extractNameFromPreference(customThemeValue) ?: "")
    }

    var primary by rememberSaveable(customThemeValue, stateSaver = ColorSaver) { mutableStateOf(seedFromPrefs.primary) }
    var secondary by rememberSaveable(customThemeValue, stateSaver = ColorSaver) { mutableStateOf(seedFromPrefs.secondary) }
    var tertiary by rememberSaveable(customThemeValue, stateSaver = ColorSaver) { mutableStateOf(seedFromPrefs.tertiary) }
    var neutral by rememberSaveable(customThemeValue, stateSaver = ColorSaver) { mutableStateOf(seedFromPrefs.neutral) }

    val currentPalette = ThemeSeedPalette(
        primary = primary,
        secondary = secondary,
        tertiary = tertiary,
        neutral = neutral,
    )

    var activeRole by rememberSaveable { mutableStateOf(SeedRole.PRIMARY) }
    var showImportErrorDialog by rememberSaveable { mutableStateOf(false) }
    var importErrorText by rememberSaveable { mutableStateOf("") }

    fun applyThemeToPrefs() {
        viewModel.updateCustomTheme(
            ThemeSeedPaletteCodec.encodeForPreference(currentPalette, themeName.takeIf { it.isNotBlank() })
        )
        Toast.makeText(context, "Theme Applied Successfully!", Toast.LENGTH_SHORT).show()
    }

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val payload = ThemeSeedPaletteCodec.encodeAsJson(currentPalette, themeName.takeIf { it.isNotBlank() })
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(payload.toByteArray(Charsets.UTF_8))
                        out.flush()
                    } ?: error("No output stream")
                }.isSuccess
            }
            if (ok) {
                Toast.makeText(context, "Theme exported successfully!", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(context, "Theme export failed!", Toast.LENGTH_SHORT).show()
            }
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val text = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }.orEmpty()
                }.getOrNull().orEmpty()
            }
            val importedPalette = ThemeSeedPaletteCodec.decodeFromJson(text)
            if (importedPalette != null) {
                val name = ThemeSeedPaletteCodec.extractNameFromJsonOrNull(text)
                viewModel.updateCustomTheme(ThemeSeedPaletteCodec.encodeForPreference(importedPalette, name))
                Toast.makeText(context, "Theme imported successfully!", Toast.LENGTH_SHORT).show()
            } else {
                importErrorText = text.take(1200)
                showImportErrorDialog = true
            }
        }
    }

    if (showImportErrorDialog) {
        AlertDialog(
            onDismissRequest = { showImportErrorDialog = false },
            containerColor = MochiSettingsColors.CardElevated,
            titleContentColor = MochiSettingsColors.TextPrimary,
            textContentColor = MochiSettingsColors.TextSecondary,
            shape = RoundedCornerShape(22.dp),
            confirmButton = {
                TextButton(onClick = { showImportErrorDialog = false }) {
                    Text(text = "OK", color = MochiSettingsColors.AccentWhite)
                }
            },
            title = { Text(text = "Import Failed") },
            text = {
                Text(
                    text = if (importErrorText.isBlank()) "Invalid theme file format." else importErrorText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MochiSettingsColors.TextSecondary,
                )
            },
        )
    }

    Scaffold(
        containerColor = MochiSettingsColors.Canvas,
        topBar = {
            MochiSubScreenTopBar(
                title = "Theme Creator",
                onNavigateUp = onNavigateUp,
                actions = {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = MochiSettingsColors.CardElevated,
                            border = BorderStroke(0.75.dp, MochiSettingsColors.Border),
                            onClick = {
                                primary = ThemePalettes.Default.primary
                                secondary = ThemePalettes.Default.secondary
                                tertiary = ThemePalettes.Default.tertiary
                                neutral = ThemePalettes.Default.neutral
                                themeName = ""
                            },
                        ) {
                            Text(
                                text = "Reset",
                                modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
                                style = MaterialTheme.typography.labelLarge,
                                color = MochiSettingsColors.TextSecondary,
                            )
                        }
                        Surface(
                            shape = CircleShape,
                            color = MochiSettingsColors.AccentWhite,
                            onClick = { applyThemeToPrefs() },
                        ) {
                            Text(
                                text = "Save",
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                color = MochiSettingsColors.Canvas,
                            )
                        }
                    }
                },
            )
        },
        floatingActionButton = {
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.padding(horizontal = 16.dp),
            ) {
                ExtendedFloatingActionButton(
                    text = { Text("Import") },
                    icon = { Icon(imageVector = Icons.Default.Restore, contentDescription = null) },
                    onClick = { importLauncher.launchSafely(context, arrayOf("application/json", "text/plain", "*/*")) },
                    shape = RoundedCornerShape(16.dp),
                    containerColor = MochiSettingsColors.CardElevated,
                    contentColor = MochiSettingsColors.TextPrimary,
                    modifier = Modifier.border(0.75.dp, MochiSettingsColors.Border, RoundedCornerShape(16.dp)),
                )
                ExtendedFloatingActionButton(
                    onClick = {
                        val safeName = themeName
                            .trim()
                            .ifBlank { "Krypton Player Theme" }
                            .replace(Regex("[^a-zA-Z0-9 _\\-]"), "_")
                            .take(64)
                        exportLauncher.launchSafely(context, "$safeName.json")
                    },
                    text = { Text("Export") },
                    icon = { Icon(imageVector = Icons.Default.Share, contentDescription = null) },
                    shape = RoundedCornerShape(16.dp),
                    containerColor = MochiSettingsColors.AccentWhite,
                    contentColor = MochiSettingsColors.Canvas,
                )
            }
        }
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(paddingValues)
                .verticalScroll(rememberScrollState()),
        ) {
            Spacer(Modifier.height(14.dp))

            ThemeHeroPreview(
                palette = currentPalette,
                modifier = Modifier
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 12.dp),
            )
            ThemeRichPreview(
                palette = currentPalette,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            )

            MochiSettingsCard(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                containerColor = MochiSettingsColors.Card,
                borderColor = MochiSettingsColors.Border,
                cornerRadius = 20.dp,
            ) {
                Column(Modifier.padding(16.dp)) {
                    Text(
                        text = "Theme Metadata",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MochiSettingsColors.TextPrimary,
                    )
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = themeName,
                        onValueChange = { themeName = it.take(48) },
                        label = { Text("Theme Name (Optional)") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        colors = mochiObsidianTextFieldColors(),
                        modifier = Modifier.fillMaxWidth(),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    )
                    Spacer(Modifier.height(12.dp))
                    Button(
                        onClick = { applyThemeToPrefs() },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(46.dp),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MochiSettingsColors.AccentWhite,
                            contentColor = MochiSettingsColors.Canvas,
                        ),
                    ) {
                        Text(text = "Apply Custom Palette", fontWeight = FontWeight.SemiBold)
                    }
                }
            }

            SeedRolePicker(
                activeRole = activeRole,
                palette = currentPalette,
                onRoleChange = { activeRole = it },
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )

            val activeColor by remember(activeRole, primary, secondary, tertiary, neutral) {
                derivedStateOf {
                    when (activeRole) {
                        SeedRole.PRIMARY -> primary
                        SeedRole.SECONDARY -> secondary
                        SeedRole.TERTIARY -> tertiary
                        SeedRole.NEUTRAL -> neutral
                    }
                }
            }

            SeedColorEditor(
                role = activeRole,
                color = activeColor,
                onColorChange = { newColor ->
                    when (activeRole) {
                        SeedRole.PRIMARY -> primary = newColor
                        SeedRole.SECONDARY -> secondary = newColor
                        SeedRole.TERTIARY -> tertiary = newColor
                        SeedRole.NEUTRAL -> neutral = newColor
                    }
                },
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )

            Spacer(Modifier.height(96.dp))
        }
    }
}

@Composable
private fun ThemeHeroPreview(
    palette: ThemeSeedPalette,
    modifier: Modifier = Modifier,
) {
    val isDark = LocalIsDarkTheme.current
    val animatedPrimary by animateColorAsState(palette.primary, animationSpec = spring(stiffness = Spring.StiffnessMediumLow), label = "previewPrimary")
    val animatedSecondary by animateColorAsState(palette.secondary, animationSpec = spring(stiffness = Spring.StiffnessMediumLow), label = "previewSecondary")
    val animatedTertiary by animateColorAsState(palette.tertiary, animationSpec = spring(stiffness = Spring.StiffnessMediumLow), label = "previewTertiary")
    val animatedNeutral by animateColorAsState(palette.neutral, animationSpec = spring(stiffness = Spring.StiffnessMediumLow), label = "previewNeutral")

    KryptonPlayerTheme(
        darkTheme = isDark,
        customThemeValue = ThemeSeedPaletteCodec.encodeForPreference(
            ThemeSeedPalette(animatedPrimary, animatedSecondary, animatedTertiary, animatedNeutral),
            "Preview"
        ),
    ) {
        val previewPrimary = MaterialTheme.colorScheme.primary
        val previewOnPrimary = MaterialTheme.colorScheme.onPrimary
        val previewTertiary = MaterialTheme.colorScheme.tertiary

        MochiSettingsCard(
            modifier = modifier,
            containerColor = MochiSettingsColors.Card,
            borderColor = MochiSettingsColors.Border,
            cornerRadius = 24.dp,
        ) {
            Box(Modifier.fillMaxWidth()) {
                val glow = Brush.radialGradient(
                    colors = listOf(
                        previewPrimary.copy(alpha = 0.28f),
                        Color.Transparent,
                    )
                )
                Box(
                    Modifier
                        .matchParentSize()
                        .background(glow)
                )
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = "Dynamic Theme Preview",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MochiSettingsColors.TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "Aesthetically pleasing tones",
                                style = MaterialTheme.typography.bodySmall,
                                color = MochiSettingsColors.TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Surface(
                            color = previewPrimary,
                            shape = CircleShape,
                        ) {
                            Icon(
                                imageVector = Icons.Default.Palette,
                                contentDescription = null,
                                tint = previewOnPrimary,
                                modifier = Modifier
                                    .padding(10.dp)
                                    .size(20.dp),
                            )
                        }
                    }

                    MochiSettingsCard(
                        containerColor = MochiSettingsColors.Row,
                        borderColor = MochiSettingsColors.Border,
                        cornerRadius = 18.dp,
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Box(
                                Modifier
                                    .size(44.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(
                                        Brush.linearGradient(
                                            listOf(previewPrimary, previewTertiary)
                                        )
                                    )
                            )
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = "Now Playing",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MochiSettingsColors.TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = "Krypton Player Premium Experience",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MochiSettingsColors.TextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Surface(
                                shape = CircleShape,
                                color = previewPrimary,
                            ) {
                                Icon(
                                    imageVector = Icons.Default.PlayArrow,
                                    contentDescription = null,
                                    tint = previewOnPrimary,
                                    modifier = Modifier
                                        .padding(8.dp)
                                        .size(20.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ThemeRichPreview(
    palette: ThemeSeedPalette,
    modifier: Modifier = Modifier,
) {
    val systemDark = LocalIsDarkTheme.current
    var isDark by rememberSaveable { mutableStateOf(systemDark) }

    val animatedPrimary by animateColorAsState(palette.primary, animationSpec = spring(stiffness = Spring.StiffnessMediumLow), label = "richPreviewPrimary")
    val animatedSecondary by animateColorAsState(palette.secondary, animationSpec = spring(stiffness = Spring.StiffnessMediumLow), label = "richPreviewSecondary")
    val animatedTertiary by animateColorAsState(palette.tertiary, animationSpec = spring(stiffness = Spring.StiffnessMediumLow), label = "richPreviewTertiary")
    val animatedNeutral by animateColorAsState(palette.neutral, animationSpec = spring(stiffness = Spring.StiffnessMediumLow), label = "richPreviewNeutral")

    val scrollState = rememberScrollState()
    var chipSelected by rememberSaveable { mutableStateOf(true) }
    var switchOn by rememberSaveable { mutableStateOf(true) }
    var checkboxOn by rememberSaveable { mutableStateOf(true) }
    var radioSelected by rememberSaveable { mutableIntStateOf(0) }
    var sliderValue by rememberSaveable { mutableFloatStateOf(0.62f) }
    var query by rememberSaveable { mutableStateOf("Material 3 Expressive") }

    MochiSettingsCard(
        modifier = modifier,
        containerColor = MochiSettingsColors.Card,
        borderColor = MochiSettingsColors.Border,
        cornerRadius = 24.dp,
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "Component Previews",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MochiSettingsColors.TextPrimary,
                    modifier = Modifier.weight(1f),
                )
                Surface(
                    shape = CircleShape,
                    color = MochiSettingsColors.Stage,
                    border = BorderStroke(0.75.dp, MochiSettingsColors.Border),
                ) {
                    Row(
                        modifier = Modifier.padding(4.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        PreviewSegment(
                            selected = !isDark,
                            text = "Light",
                            onClick = { isDark = false },
                        )
                        PreviewSegment(
                            selected = isDark,
                            text = "Dark",
                            onClick = { isDark = true },
                        )
                    }
                }
            }

            HorizontalDivider(
                thickness = 0.6.dp,
                color = MochiSettingsColors.Divider,
            )

            KryptonPlayerTheme(
                darkTheme = isDark,
                customThemeValue = ThemeSeedPaletteCodec.encodeForPreference(
                    ThemeSeedPalette(animatedPrimary, animatedSecondary, animatedTertiary, animatedNeutral),
                    "Preview"
                ),
            ) {
                val sandboxBg = if (isDark) MochiSettingsColors.Stage else MaterialTheme.colorScheme.background
                val glow = Brush.linearGradient(
                    colors = listOf(
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                        MaterialTheme.colorScheme.tertiary.copy(alpha = 0.08f),
                        Color.Transparent,
                    )
                )

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(380.dp)
                        .background(sandboxBg),
                ) {
                    Box(
                        Modifier
                            .matchParentSize()
                            .background(glow)
                    )

                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(scrollState)
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        PreviewComponentGroupCard(isDarkPreview = isDark) {
                            PreviewSectionTitle("Buttons")
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                                Button(
                                    onClick = { },
                                    modifier = Modifier.weight(1f),
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                                ) {
                                    Text("Primary")
                                }
                                ElevatedButton(
                                    onClick = { },
                                    modifier = Modifier.weight(1f),
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                                ) {
                                    Text("Elevated")
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                                OutlinedButton(
                                    onClick = { },
                                    modifier = Modifier.weight(1f),
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                                ) {
                                    Text("Outlined")
                                }
                                TextButton(
                                    onClick = { chipSelected = !chipSelected },
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Text("Toggle")
                                }
                            }
                        }

                        PreviewComponentGroupCard(isDarkPreview = isDark) {
                            PreviewSectionTitle("Chips & TextFields")
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                AssistChip(
                                    onClick = { },
                                    label = { Text("Assist") },
                                    leadingIcon = {
                                        Icon(imageVector = Icons.Default.Tune, contentDescription = null, modifier = Modifier.size(18.dp))
                                    },
                                )
                                FilterChip(
                                    selected = chipSelected,
                                    onClick = { chipSelected = !chipSelected },
                                    label = { Text(if (chipSelected) "Selected" else "Filter") },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = if (chipSelected) Icons.Default.Check else Icons.Default.Tune,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    },
                                )
                            }
                            TextField(
                                value = query,
                                onValueChange = { query = it.take(32) },
                                singleLine = true,
                                trailingIcon = {
                                    if (query.isNotBlank()) {
                                        Icon(
                                            imageVector = Icons.Default.Close,
                                            contentDescription = null,
                                            modifier = Modifier.clickable { query = "" }
                                        )
                                    }
                                },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }

                        PreviewComponentGroupCard(isDarkPreview = isDark) {
                            PreviewSectionTitle("Progress (Expressive)")
                            LinearWavyProgressIndicator(progress = { sliderValue }, modifier = Modifier.fillMaxWidth())
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text("Loading Wavy", style = MaterialTheme.typography.labelLarge)
                                CircularWavyProgressIndicator(modifier = Modifier.size(24.dp))
                            }
                            Slider(
                                value = sliderValue,
                                onValueChange = { sliderValue = it },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }

                        PreviewComponentGroupCard(isDarkPreview = isDark) {
                            PreviewSectionTitle("Toggles")
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text("Switch", style = MaterialTheme.typography.labelLarge)
                                androidx.compose.material3.Switch(
                                    checked = switchOn,
                                    onCheckedChange = { switchOn = it },
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Checkbox(
                                    checked = checkboxOn,
                                    onCheckedChange = { checkboxOn = it },
                                )
                                Text("Checkbox", style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
                                RadioButton(selected = radioSelected == 0, onClick = { radioSelected = 0 })
                                RadioButton(selected = radioSelected == 1, onClick = { radioSelected = 1 })
                            }
                        }

                        Spacer(Modifier.height(6.dp))
                    }
                }
            }
        }
    }
}

/**
 * Container card for live component preview groups inside [ThemeRichPreview].
 */
@Composable
private fun PreviewComponentGroupCard(
    isDarkPreview: Boolean,
    content: @Composable () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = if (isDarkPreview) MochiSettingsColors.Row else MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(
            width = 0.75.dp,
            color = if (isDarkPreview) MochiSettingsColors.Border else MaterialTheme.colorScheme.outlineVariant,
        ),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            content()
        }
    }
}

@Composable
private fun PreviewSegment(
    selected: Boolean,
    text: String,
    onClick: () -> Unit,
) {
    val container = if (selected) MochiSettingsColors.AccentWhite else Color.Transparent
    val content = if (selected) MochiSettingsColors.Canvas else MochiSettingsColors.TextSecondary

    Surface(
        shape = RoundedCornerShape(999.dp),
        color = container,
        contentColor = content,
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .clickable(onClick = onClick),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun PreviewSectionTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurface,
    )
}

@Composable
private fun SeedRolePicker(
    activeRole: SeedRole,
    palette: ThemeSeedPalette,
    onRoleChange: (SeedRole) -> Unit,
    modifier: Modifier = Modifier,
) {
    MochiSettingsCard(
        modifier = modifier,
        containerColor = MochiSettingsColors.Card,
        borderColor = MochiSettingsColors.Border,
        cornerRadius = 20.dp,
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                text = "Seed Colors Roles",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MochiSettingsColors.TextPrimary,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                SeedChip(
                    label = "Primary",
                    swatch = palette.primary,
                    selected = activeRole == SeedRole.PRIMARY,
                    onClick = { onRoleChange(SeedRole.PRIMARY) },
                    modifier = Modifier.weight(1f),
                )
                SeedChip(
                    label = "Secondary",
                    swatch = palette.secondary,
                    selected = activeRole == SeedRole.SECONDARY,
                    onClick = { onRoleChange(SeedRole.SECONDARY) },
                    modifier = Modifier.weight(1f),
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                SeedChip(
                    label = "Tertiary",
                    swatch = palette.tertiary,
                    selected = activeRole == SeedRole.TERTIARY,
                    onClick = { onRoleChange(SeedRole.TERTIARY) },
                    modifier = Modifier.weight(1f),
                )
                SeedChip(
                    label = "Neutral",
                    swatch = palette.neutral,
                    selected = activeRole == SeedRole.NEUTRAL,
                    onClick = { onRoleChange(SeedRole.NEUTRAL) },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun SeedChip(
    label: String,
    swatch: Color,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val container = if (selected) MochiSettingsColors.AccentWhite else MochiSettingsColors.Row
    val content = if (selected) MochiSettingsColors.Canvas else MochiSettingsColors.TextPrimary
    val borderColor = if (selected) Color.Transparent else MochiSettingsColors.Border

    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(999.dp))
            .clickable(onClick = onClick),
        color = container,
        contentColor = content,
        border = BorderStroke(0.75.dp, borderColor),
        shape = RoundedCornerShape(999.dp),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(12.dp)
                    .clip(CircleShape)
                    .background(swatch)
                    .border(
                        width = 0.75.dp,
                        color = if (selected) Color.Black.copy(alpha = 0.25f) else Color.White.copy(alpha = 0.25f),
                        shape = CircleShape,
                    ),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun SeedColorEditor(
    role: SeedRole,
    color: Color,
    onColorChange: (Color) -> Unit,
    modifier: Modifier = Modifier,
) {
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    val roleLabel = when (role) {
        SeedRole.PRIMARY -> "Primary"
        SeedRole.SECONDARY -> "Secondary"
        SeedRole.TERTIARY -> "Tertiary"
        SeedRole.NEUTRAL -> "Neutral"
    }

    val r0 = ((color.toArgb() shr 16) and 0xFF)
    val g0 = ((color.toArgb() shr 8) and 0xFF)
    val b0 = (color.toArgb() and 0xFF)

    var r by rememberSaveable(role.name) { mutableIntStateOf(r0) }
    var g by rememberSaveable(role.name) { mutableIntStateOf(g0) }
    var b by rememberSaveable(role.name) { mutableIntStateOf(b0) }

    LaunchedEffect(role, color.toArgb()) {
        val argb = color.toArgb()
        r = (argb shr 16) and 0xFF
        g = (argb shr 8) and 0xFF
        b = argb and 0xFF
    }

    val hex = remember(color.toArgb()) { String.format("#%08X", color.toArgb()) }
    var hexInput by rememberSaveable(role.name) { mutableStateOf(hex) }
    var hexError by rememberSaveable(role.name) { mutableStateOf(false) }

    LaunchedEffect(hex) {
        if (!hexError) hexInput = hex
    }

    fun commitRgb() {
        hexError = false
        onColorChange(Color((0xFF shl 24) or (r shl 16) or (g shl 8) or b))
    }

    MochiSettingsCard(
        modifier = modifier,
        containerColor = MochiSettingsColors.Card,
        borderColor = MochiSettingsColors.Border,
        cornerRadius = 20.dp,
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text(
                text = "Edit $roleLabel Color",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MochiSettingsColors.TextPrimary,
            )

            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(54.dp)
                        .clip(CircleShape)
                        .background(color)
                        .border(1.dp, MochiSettingsColors.Border, CircleShape)
                )
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(text = "HEX String", style = MaterialTheme.typography.labelMedium, color = MochiSettingsColors.TextSecondary)
                    Text(text = hex, style = MaterialTheme.typography.titleSmall, color = MochiSettingsColors.TextPrimary)
                }
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = MochiSettingsColors.Row,
                    border = BorderStroke(0.75.dp, MochiSettingsColors.Border),
                ) {
                    Row(
                        modifier = Modifier
                            .clickable {
                                clipboard.setText(AnnotatedString(hex))
                                Toast.makeText(context, "Copied!", Toast.LENGTH_SHORT).show()
                            }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Default.Link,
                            contentDescription = null,
                            tint = MochiSettingsColors.TextPrimary,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = "Copy",
                            style = MaterialTheme.typography.labelLarge,
                            color = MochiSettingsColors.TextPrimary,
                        )
                    }
                }
            }

            OutlinedTextField(
                value = hexInput,
                onValueChange = { next ->
                    hexInput = next.take(12)
                    val parsed = runCatching {
                        val normalized = hexInput.trim().let { if (it.startsWith("#")) it else "#$it" }
                        Color(android.graphics.Color.parseColor(normalized))
                    }.getOrNull()
                    if (parsed != null) {
                        hexError = false
                        onColorChange(parsed)
                    } else {
                        hexError = true
                    }
                },
                label = { Text("Enter Hex Color (e.g. #FF00FF)") },
                isError = hexError,
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                colors = mochiObsidianTextFieldColors(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii, imeAction = ImeAction.Done),
                modifier = Modifier.fillMaxWidth(),
            )

            RgbSlider(
                label = "R",
                value = r,
                color = Color(0xFFE53935),
                onValueChange = {
                    r = it
                    commitRgb()
                },
            )
            RgbSlider(
                label = "G",
                value = g,
                color = Color(0xFF43A047),
                onValueChange = {
                    g = it
                    commitRgb()
                },
            )
            RgbSlider(
                label = "B",
                value = b,
                color = Color(0xFF1E88E5),
                onValueChange = {
                    b = it
                    commitRgb()
                },
            )

            PresetSwatches(
                current = color,
                onPick = onColorChange,
            )
        }
    }
}

@Composable
private fun mochiObsidianTextFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedTextColor = MochiSettingsColors.TextPrimary,
    unfocusedTextColor = MochiSettingsColors.TextPrimary,
    focusedContainerColor = MochiSettingsColors.Stage,
    unfocusedContainerColor = MochiSettingsColors.Stage,
    focusedBorderColor = MochiSettingsColors.AccentWhite,
    unfocusedBorderColor = MochiSettingsColors.Border,
    focusedLabelColor = MochiSettingsColors.TextPrimary,
    unfocusedLabelColor = MochiSettingsColors.TextSecondary,
    cursorColor = MochiSettingsColors.AccentWhite,
)

@Composable
private fun RgbSlider(
    label: String,
    value: Int,
    color: Color = Color.Red,
    onValueChange: (Int) -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = color.copy(alpha = 0.18f),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = color,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            )
        }
        Slider(
            value = value.toFloat(),
            onValueChange = { onValueChange(it.toInt().coerceIn(0, 255)) },
            valueRange = 0f..255f,
            colors = SliderDefaults.colors(
                thumbColor = color,
                activeTrackColor = color,
                inactiveTrackColor = MochiSettingsColors.Row,
            ),
            modifier = Modifier.weight(1f),
        )
        Text(
            text = value.toString(),
            style = MaterialTheme.typography.labelLarge,
            color = MochiSettingsColors.TextPrimary,
            modifier = Modifier.width(44.dp),
        )
    }
}

@Composable
private fun PresetSwatches(
    current: Color,
    onPick: (Color) -> Unit,
) {
    val swatches = remember {
        ThemePalettes.allPalettes
            .map { it.primary }
            .distinctBy { it.toArgb() }
            .take(18)
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            text = "Presets",
            style = MaterialTheme.typography.labelLarge,
            color = MochiSettingsColors.TextSecondary,
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            swatches.forEach { c ->
                val selected = c.toArgb() == current.toArgb()
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(c)
                        .border(
                            width = if (selected) 2.dp else 1.dp,
                            color = if (selected) MochiSettingsColors.AccentWhite else MochiSettingsColors.Border,
                            shape = CircleShape,
                        )
                        .clickable { onPick(c) }
                )
            }
        }
    }
}

@DayNightPreview
@Composable
private fun RgbSliderPreview() {
    KryptonPlayerTheme {
        RgbSlider(
            label = "Red",
            value = 180,
            onValueChange = {},
        )
    }
}

