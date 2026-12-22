/*
 * Krypton Player Audio Lab (replacing the legacy Audio & EQ settings screen).
 * Layout & visual craft adapted from Mochy Music v10.4.0 (5812043e), GPL-3.0:
 *   https://github.com/realidkroo/Mochy-Music
 *   - ui/screens/audiolab/AudioLabScreen.kt, AudioFxScreen.kt, equalizer/EqualizerScreen.kt
 *
 * Wired live to Android AudioFX (Equalizer, BassBoost, Virtualizer, LoudnessEnhancer, PresetReverb),
 * LocalPlaybackController.setLoudnessGainMb, real AudioManager output devices, and PlayerPreferences.
 */
package dev.roxy.kryptonplayer.settings.screens.audio

import android.content.Context
import android.media.AudioManager
import android.media.audiofx.PresetReverb
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BluetoothAudio
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Speaker
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.roxy.kryptonplayer.core.ui.R
import dev.roxy.kryptonplayer.core.ui.components.RadioTextButton
import dev.roxy.kryptonplayer.core.ui.components.mochyHighlightTarget
import dev.roxy.kryptonplayer.core.ui.theme.KryptonPlayerTheme
import dev.roxy.kryptonplayer.core.ui.theme.LocalPlaybackController
import dev.roxy.kryptonplayer.settings.composables.OptionsDialog
import dev.roxy.kryptonplayer.settings.utils.LocalesHelper
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin

private enum class AudioLabRoute { HUB, EQUALIZER, FX, PLAYBACK, OUTPUT }

@Composable
fun AudioPreferencesScreen(
    onNavigateUp: () -> Unit,
    viewModel: AudioPreferencesViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    AudioPreferencesContent(
        uiState = uiState,
        onEvent = viewModel::onEvent,
        onNavigateUp = onNavigateUp,
    )
}

@Composable
private fun AudioPreferencesContent(
    uiState: AudioPreferencesUiState,
    onEvent: (AudioPreferencesUiEvent) -> Unit,
    onNavigateUp: () -> Unit,
) {
    val context = LocalContext.current
    val playbackController = LocalPlaybackController.current
    val prefs = uiState.preferences
    val labState by AudioLabEngine.state.collectAsState()
    var route by rememberSaveable { mutableStateOf(AudioLabRoute.HUB) }
    var devices by remember { mutableStateOf(queryConnectedOutputDevices(context)) }
    val languages = remember { listOf(Pair("None", "")) + LocalesHelper.getAvailableLocales() }

    LaunchedEffect(context) {
        AudioLabEngine.init(context)
    }

    // Mirror loudness gain live into the active player controller whenever a video is loaded.
    LaunchedEffect(labState.loudnessEnabled, labState.loudnessGainMb, playbackController) {
        val gainMb = if (labState.loudnessEnabled) labState.loudnessGainMb else 0
        runCatching { playbackController?.setLoudnessGainMb(gainMb) }
    }

    DisposableEffect(context) {
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        val callback = createAudioDeviceChangeCallback {
            devices = queryConnectedOutputDevices(context)
        }
        audioManager?.registerAudioDeviceCallback(callback, null)
        onDispose {
            audioManager?.unregisterAudioDeviceCallback(callback)
        }
    }

    BackHandler(enabled = route != AudioLabRoute.HUB) {
        route = AudioLabRoute.HUB
    }

    AnimatedContent(
        targetState = route,
        transitionSpec = {
            val forward = targetState.ordinal > initialState.ordinal
            val dir = if (forward) 1 else -1
            (fadeIn(tween(220, 40)) + slideInHorizontally(spring(dampingRatio = 0.88f, stiffness = 420f)) { it / 6 * dir }) togetherWith
                (fadeOut(tween(150)) + slideOutHorizontally(tween(180)) { -it / 8 * dir })
        },
        label = "audioLabRoute",
    ) { current ->
        when (current) {
            AudioLabRoute.HUB -> AudioLabHubView(
                labState = labState,
                prefs = prefs,
                devices = devices,
                onBack = onNavigateUp,
                onOpenRoute = { route = it },
            )
            AudioLabRoute.EQUALIZER -> AudioLabEqualizerView(
                labState = labState,
                onBack = { route = AudioLabRoute.HUB },
                onUpdate = { transform -> AudioLabEngine.update(context, transform) },
                onReset = { AudioLabEngine.resetEqualizer(context) },
            )
            AudioLabRoute.FX -> AudioLabFxView(
                labState = labState,
                enableVolumeBoost = prefs.enableVolumeBoost,
                onBack = { route = AudioLabRoute.HUB },
                onUpdate = { transform -> AudioLabEngine.update(context, transform) },
                onToggleVolumeBoost = { onEvent(AudioPreferencesUiEvent.ToggleVolumeBoost) },
            )
            AudioLabRoute.PLAYBACK -> AudioLabPlaybackFocusView(
                uiState = uiState,
                onBack = { route = AudioLabRoute.HUB },
                onEvent = onEvent,
            )
            AudioLabRoute.OUTPUT -> AudioLabOutputPassView(
                labState = labState,
                devices = devices,
                enableVolumeBoost = prefs.enableVolumeBoost,
                onBack = { route = AudioLabRoute.HUB },
                onToggleVolumeBoost = { onEvent(AudioPreferencesUiEvent.ToggleVolumeBoost) },
            )
        }
    }

    uiState.showDialog?.let { showDialog ->
        when (showDialog) {
            AudioPreferenceDialog.AudioLanguageDialog -> {
                OptionsDialog(
                    text = stringResource(id = R.string.preferred_audio_lang),
                    onDismissClick = { onEvent(AudioPreferencesUiEvent.ShowDialog(null)) },
                ) {
                    items(languages) {
                        RadioTextButton(
                            text = it.first,
                            selected = it.second == prefs.preferredAudioLanguage,
                            onClick = {
                                onEvent(AudioPreferencesUiEvent.UpdateAudioLanguage(it.second))
                                onEvent(AudioPreferencesUiEvent.ShowDialog(null))
                            },
                        )
                    }
                }
            }
        }
    }
}

// =================================================================================================
// 1. AUDIO LAB HUB (Exact Mochi AudioLabScreen.kt structure)
// =================================================================================================

private fun formatSpeedLabel(speed: Float): String {
    val raw = String.format(Locale.US, "%.2f", speed).trimEnd('0').trimEnd('.')
    return "${raw}x"
}

@Composable
private fun AudioLabHubView(
    labState: AudioLabState,
    prefs: dev.roxy.kryptonplayer.core.model.PlayerPreferences,
    devices: List<ConnectedAudioDevice>,
    onBack: () -> Unit,
    onOpenRoute: (AudioLabRoute) -> Unit,
) {
    val activeFx = AudioLabEngine.activeEffectNames(labState)
    val eqStatus = if (!labState.eqEnabled) {
        "Off"
    } else {
        AudioLabBuiltInPresets.firstOrNull { it.id == labState.eqPresetId }?.name ?: "Custom"
    }
    val fxStatus = when {
        activeFx.isEmpty() && !prefs.enableVolumeBoost -> "All off"
        activeFx.isEmpty() && prefs.enableVolumeBoost -> "Volume Boost"
        activeFx.size <= 2 -> activeFx.joinToString(", ")
        else -> "${activeFx.take(2).joinToString(", ")} and ${activeFx.size - 2} more"
    }
    val speedLabel = formatSpeedLabel(prefs.defaultPlaybackSpeed)
    val playbackStatus = buildString {
        append(if (prefs.requireAudioFocus) "Focus Lock" else "Focus Shared")
        append(" · ")
        append(speedLabel)
    }
    val primaryDevice = devices.firstOrNull { it.kind != AudioOutputKind.SPEAKER } ?: devices.firstOrNull()
    val passStatus = primaryDevice?.name ?: "Built-in Speaker"
    val hasExternalDac = devices.any { it.kind == AudioOutputKind.USB || it.kind == AudioOutputKind.WIRED }

    AudioLabPageScaffold(
        title = LabTitle("Audio", "Lab"),
        subtitle = labState.fxEngineStatus,
        onBack = onBack,
    ) {
        val equalizerCard: @Composable (Modifier) -> Unit = { mod ->
            LabBigHubCard(
                title = "Equalizer",
                status = eqStatus,
                on = labState.eqEnabled,
                onClick = { onOpenRoute(AudioLabRoute.EQUALIZER) },
                modifier = mod,
            ) {
                EqualizerSketch(eqEnabled = labState.eqEnabled, bandsMb = labState.eqBandsMb)
            }
        }
        val fxCard: @Composable (Modifier) -> Unit = { mod ->
            LabBigHubCard(
                title = "Audio Effects",
                status = fxStatus,
                on = activeFx.isNotEmpty() || prefs.enableVolumeBoost,
                onClick = { onOpenRoute(AudioLabRoute.FX) },
                modifier = mod,
            ) {
                FxSketch(active = activeFx.isNotEmpty() || prefs.enableVolumeBoost)
            }
        }
        val playbackCard: @Composable (Modifier) -> Unit = { mod ->
            LabSmallHubCard(
                title = "Playback & Focus",
                status = playbackStatus,
                onClick = { onOpenRoute(AudioLabRoute.PLAYBACK) },
                modifier = mod,
            ) {
                PlaybackFocusSketch(active = prefs.requireAudioFocus)
            }
        }
        val passCard: @Composable (Modifier) -> Unit = { mod ->
            LabSmallHubCard(
                title = "Audio Pass",
                status = passStatus,
                onClick = { onOpenRoute(AudioLabRoute.OUTPUT) },
                modifier = mod,
            ) {
                PassSketch(plugged = hasExternalDac)
            }
        }

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .mochyHighlightTarget("audio_controls", cornerRadius = 26.dp),
        ) {
            if (maxWidth >= 560.dp) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        equalizerCard(Modifier.weight(1f).fillMaxHeight())
                        fxCard(Modifier.weight(1f).fillMaxHeight())
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        playbackCard(Modifier.weight(1f).fillMaxHeight())
                        passCard(Modifier.weight(1f).fillMaxHeight())
                    }
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    equalizerCard(Modifier)
                    fxCard(Modifier)
                    playbackCard(Modifier)
                    passCard(Modifier)
                }
            }
        }
    }
}

// =================================================================================================
// 2. EQUALIZER SUB-PAGE (Graph + 5 Bands + Presets + Reset)
// =================================================================================================

@Composable
private fun AudioLabEqualizerView(
    labState: AudioLabState,
    onBack: () -> Unit,
    onUpdate: ((AudioLabState) -> AudioLabState) -> Unit,
    onReset: () -> Unit,
) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val presetName = if (!labState.eqEnabled) {
        "Bypassed"
    } else {
        AudioLabBuiltInPresets.firstOrNull { it.id == labState.eqPresetId }?.name ?: "Custom curve"
    }
    val dim by animateFloatAsState(if (labState.eqEnabled) 1f else 0.45f, tween(220), label = "eqDim")

    AudioLabPageScaffold(
        title = LabTitle("Equalizer", "", firstSize = 42.sp),
        subtitle = labState.fxEngineStatus,
        onBack = onBack,
    ) {
        LabCard(padding = 10.dp) {
            LabToggleRow(
                title = "Equalizer",
                subtitle = presetName,
                checked = labState.eqEnabled,
                onCheckedChange = { enabled -> onUpdate { it.copy(eqEnabled = enabled) } },
                leadingDot = true,
            )
        }
        Spacer(Modifier.height(14.dp))
        LabSegmented(
            options = listOf("Graph", "Bands"),
            selectedIndex = tab,
            onSelect = { tab = it },
        )
        Spacer(Modifier.height(18.dp))

        Column(Modifier.fillMaxWidth().graphicsLayer { alpha = dim }) {
            LabSectionLabel(
                text = "Presets",
                actions = {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .clickable(onClick = onReset)
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Rounded.RestartAlt, contentDescription = "Reset", tint = Color.White, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Reset", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    }
                },
            )
            LabChips(
                chips = AudioLabBuiltInPresets.map { LabChipItem(it.id, it.name) },
                selectedKey = labState.eqPresetId,
                onSelect = { key ->
                    val preset = AudioLabBuiltInPresets.firstOrNull { it.id == key } ?: return@LabChips
                    onUpdate { it.copy(eqEnabled = true, eqPresetId = preset.id, eqBandsMb = preset.bandsMb) }
                },
            )
            Spacer(Modifier.height(18.dp))

            AnimatedContent(
                targetState = tab,
                transitionSpec = {
                    val dir = if (targetState > initialState) 1 else -1
                    (fadeIn(tween(200)) + slideInHorizontally { it / 8 * dir }) togetherWith fadeOut(tween(120))
                },
                label = "eqViewTab",
            ) { page ->
                if (page == 0) {
                    LabCard(padding = 14.dp) {
                        InteractiveEqCurveGraph(
                            bandsMb = labState.eqBandsMb,
                            enabled = labState.eqEnabled,
                            onBandChange = { index, mb ->
                                onUpdate { s ->
                                    val updated = s.eqBandsMb.toMutableList()
                                    if (index in updated.indices) updated[index] = mb.coerceIn(-1200, 1200)
                                    s.copy(eqEnabled = true, eqPresetId = "custom", eqBandsMb = updated)
                                }
                            },
                        )
                        Spacer(Modifier.height(10.dp))
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            AudioLabBandLabels.forEachIndexed { idx, hz ->
                                val db = (labState.eqBandsMb.getOrNull(idx) ?: 0) / 100f
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text(
                                        text = String.format(Locale.US, "%+.0f", db),
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = LabColors.node(idx),
                                    )
                                    Text(hz, fontSize = 10.sp, color = LabColors.Secondary)
                                }
                            }
                        }
                    }
                } else {
                    LabCard(padding = 14.dp) {
                        LabPanel {
                            AudioLabBandLabels.forEachIndexed { idx, hz ->
                                val db = (labState.eqBandsMb.getOrNull(idx) ?: 0) / 100f
                                LabSlider(
                                    label = hz,
                                    valueText = String.format(Locale.US, "%+.1f dB", db),
                                    value = db,
                                    valueRange = -12f..12f,
                                    onValueChange = { nextDb ->
                                        onUpdate { s ->
                                            val updated = s.eqBandsMb.toMutableList()
                                            if (idx in updated.indices) updated[idx] = (nextDb * 100f).roundToInt()
                                            s.copy(eqEnabled = true, eqPresetId = "custom", eqBandsMb = updated)
                                        }
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun InteractiveEqCurveGraph(
    bandsMb: List<Int>,
    enabled: Boolean,
    onBandChange: (index: Int, millibels: Int) -> Unit,
) {
    fun updateFromOffset(pos: Offset, width: Float, height: Float) {
        if (width <= 0f || height <= 0f) return
        val count = 5
        val nearest = (0 until count).minByOrNull { idx ->
            val nodeX = (idx + 0.5f) / count * width
            abs(pos.x - nodeX)
        } ?: 0
        val pad = 18f
        val norm = ((pos.y - pad) / (height - pad * 2f)).coerceIn(0f, 1f)
        val db = 12f - norm * 24f
        onBandChange(nearest, (db * 100f).roundToInt())
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(210.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(LabColors.Stage)
            .border(1.dp, LabColors.StageLine, RoundedCornerShape(18.dp))
            .pointerInput(Unit) {
                detectTapGestures { offset -> updateFromOffset(offset, size.width.toFloat(), size.height.toFloat()) }
            }
            .pointerInput(Unit) {
                detectDragGestures { change, _ ->
                    change.consume()
                    updateFromOffset(change.position, size.width.toFloat(), size.height.toFloat())
                }
            },
    ) {
        Canvas(Modifier.fillMaxSize().padding(vertical = 12.dp)) {
            val w = size.width
            val h = size.height
            val midY = h / 2f
            listOf(0.15f, 0.5f, 0.85f).forEach { frac ->
                val y = h * frac
                drawLine(
                    color = Color.White.copy(alpha = if (frac == 0.5f) 0.16f else 0.06f),
                    start = Offset(0f, y),
                    end = Offset(w, y),
                    strokeWidth = 1.dp.toPx(),
                )
            }
            val pts = List(5) { idx ->
                val mb = (bandsMb.getOrNull(idx) ?: 0).coerceIn(-1200, 1200)
                val x = (idx + 0.5f) / 5f * w
                val y = midY - (mb / 1200f) * (h * 0.42f)
                Offset(x, y)
            }
            val curve = Path().apply {
                moveTo(0f, pts.first().y)
                for (i in 0 until pts.size - 1) {
                    val p0 = pts[i]
                    val p1 = pts[i + 1]
                    val cx = (p0.x + p1.x) / 2f
                    cubicTo(cx, p0.y, cx, p1.y, p1.x, p1.y)
                }
                lineTo(w, pts.last().y)
            }
            val fill = Path().apply {
                addPath(curve)
                lineTo(w, h)
                lineTo(0f, h)
                close()
            }
            drawPath(
                path = fill,
                brush = Brush.verticalGradient(
                    listOf(
                        Color.White.copy(alpha = if (enabled) 0.16f else 0.05f),
                        Color.Transparent,
                    ),
                ),
            )
            drawPath(
                path = curve,
                color = if (enabled) Color.White else LabColors.Faint,
                style = Stroke(width = 2.6.dp.toPx(), cap = StrokeCap.Round),
            )
            pts.forEachIndexed { idx, pt ->
                val c = if (enabled) LabColors.node(idx) else LabColors.Faint
                drawCircle(c.copy(alpha = 0.28f), radius = 14.dp.toPx(), center = pt)
                drawCircle(LabColors.Stage, radius = 8.dp.toPx(), center = pt)
                drawCircle(c, radius = 6.dp.toPx(), center = pt)
            }
        }
    }
}

// =================================================================================================
// 3. AUDIO FX SUB-PAGE (Loudness, Bass Boost, Spatial/Virtualizer, Reverb)
// =================================================================================================

@Composable
private fun AudioLabFxView(
    labState: AudioLabState,
    enableVolumeBoost: Boolean,
    onBack: () -> Unit,
    onUpdate: ((AudioLabState) -> AudioLabState) -> Unit,
    onToggleVolumeBoost: () -> Unit,
) {
    val active = AudioLabEngine.activeEffectNames(labState)
    AudioLabPageScaffold(
        title = LabTitle("Audio", "FX", firstSize = 40.sp, secondSize = 80.sp, firstDim = true),
        subtitle = if (active.isEmpty()) "All effects bypassed" else "${active.size} active · ${labState.fxEngineStatus}",
        onBack = onBack,
        art = { FxSketch(active = active.isNotEmpty()) },
    ) {
        // Loudness & Software Boost Card
        LabCard(padding = 14.dp) {
            LabStage(height = 128.dp) {
                LabAnimatedBarsStage(
                    active = labState.loudnessEnabled || enableVolumeBoost,
                    intensity = if (labState.loudnessEnabled) labState.loudnessGainMb / 1200f else 0.5f,
                    label = if (labState.loudnessEnabled) "Loudness +${String.format(Locale.US, "%.1f", labState.loudnessGainMb / 100f)} dB" else "Unity Gain",
                    accentColor = Color(0xFF8BE07A),
                )
            }
            Spacer(Modifier.height(10.dp))
            LabToggleRow(
                title = "Loudness Enhancer",
                subtitle = "Real-time gain & punch applied in player + AudioFX",
                checked = labState.loudnessEnabled,
                onCheckedChange = { on -> onUpdate { it.copy(loudnessEnabled = on) } },
            )
            LabCollapsible(labState.loudnessEnabled) {
                Spacer(Modifier.height(8.dp))
                LabChips(
                    chips = listOf(
                        LabChipItem("200", "Gentle"),
                        LabChipItem("400", "Punchy"),
                        LabChipItem("700", "Night"),
                        LabChipItem("1000", "Max"),
                    ),
                    selectedKey = labState.loudnessGainMb.toString(),
                    onSelect = { key ->
                        key.toIntOrNull()?.let { mb -> onUpdate { it.copy(loudnessGainMb = mb) } }
                    },
                )
                Spacer(Modifier.height(10.dp))
                LabPanel {
                    LabSlider(
                        label = "Boost Gain",
                        valueText = "+${String.format(Locale.US, "%.1f dB", labState.loudnessGainMb / 100f)}",
                        value = labState.loudnessGainMb / 100f,
                        valueRange = 0f..12f,
                        onValueChange = { db ->
                            onUpdate { it.copy(loudnessGainMb = ((db * 2f).roundToInt() * 50).coerceIn(0, 1200)) }
                        },
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
            LabToggleRow(
                title = stringResource(R.string.volume_boost),
                subtitle = "Allow player volume slider above 100%",
                checked = enableVolumeBoost,
                onCheckedChange = { onToggleVolumeBoost() },
            )
        }

        Spacer(Modifier.height(14.dp))

        // Bass Boost Card
        LabCard(padding = 14.dp) {
            LabStage(height = 120.dp) {
                BassPulseStage(enabled = labState.bassBoostEnabled, strength = labState.bassBoostStrength / 1000f)
            }
            Spacer(Modifier.height(10.dp))
            LabToggleRow(
                title = "Bass Boost",
                subtitle = "Low-frequency sub-bass reinforcement",
                checked = labState.bassBoostEnabled,
                onCheckedChange = { on -> onUpdate { it.copy(bassBoostEnabled = on) } },
            )
            LabCollapsible(labState.bassBoostEnabled) {
                Spacer(Modifier.height(8.dp))
                LabPanel {
                    LabSlider(
                        label = "Strength",
                        valueText = "${(labState.bassBoostStrength / 10f).roundToInt()}%",
                        value = labState.bassBoostStrength / 1000f,
                        valueRange = 0f..1f,
                        onValueChange = { v -> onUpdate { it.copy(bassBoostStrength = (v * 1000f).roundToInt()) } },
                    )
                }
            }
        }

        Spacer(Modifier.height(14.dp))

        // Spatial / Virtualizer Card
        LabCard(padding = 14.dp) {
            LabStage(height = 120.dp) {
                SpatialWaveStage(enabled = labState.virtualizerEnabled, width = labState.virtualizerStrength / 1000f)
            }
            Spacer(Modifier.height(10.dp))
            LabToggleRow(
                title = "Spatial Audio",
                subtitle = "Stereo widening virtualizer for headphones",
                checked = labState.virtualizerEnabled,
                onCheckedChange = { on -> onUpdate { it.copy(virtualizerEnabled = on) } },
            )
            LabCollapsible(labState.virtualizerEnabled) {
                Spacer(Modifier.height(8.dp))
                LabPanel {
                    LabSlider(
                        label = "Stage Width",
                        valueText = "${(labState.virtualizerStrength / 10f).roundToInt()}%",
                        value = labState.virtualizerStrength / 1000f,
                        valueRange = 0f..1f,
                        onValueChange = { v -> onUpdate { it.copy(virtualizerStrength = (v * 1000f).roundToInt()) } },
                    )
                }
            }
        }

        Spacer(Modifier.height(14.dp))

        // Reverb Stage Card
        LabCard(padding = 14.dp) {
            LabStage(height = 116.dp) {
                LabAnimatedBarsStage(
                    active = labState.reverbEnabled && labState.reverbPreset != PresetReverb.PRESET_NONE,
                    intensity = 0.65f,
                    label = AudioLabReverbRooms.firstOrNull { it.first == labState.reverbPreset }?.second ?: "Room",
                    accentColor = Color(0xFF6BBAF2),
                )
            }
            Spacer(Modifier.height(10.dp))
            LabToggleRow(
                title = "Reverb",
                subtitle = "Acoustic room ambience presets",
                checked = labState.reverbEnabled,
                onCheckedChange = { on -> onUpdate { it.copy(reverbEnabled = on) } },
            )
            LabCollapsible(labState.reverbEnabled) {
                Spacer(Modifier.height(8.dp))
                LabChips(
                    chips = AudioLabReverbRooms.filter { it.first != PresetReverb.PRESET_NONE }.map { (id, name) ->
                        LabChipItem(id.toString(), name)
                    },
                    selectedKey = labState.reverbPreset.toString(),
                    onSelect = { key ->
                        key.toShortOrNull()?.let { preset -> onUpdate { it.copy(reverbPreset = preset) } }
                    },
                )
            }
        }
    }
}

@Composable
private fun BassPulseStage(enabled: Boolean, strength: Float) {
    val transition = rememberInfiniteTransition(label = "bassPulse")
    val pulse by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1400, easing = LinearEasing), RepeatMode.Restart),
        label = "bassPulseVal",
    )
    Canvas(Modifier.fillMaxSize()) {
        val c = Offset(size.width / 2f, size.height / 2f)
        val baseR = size.minDimension * 0.20f
        for (i in 0..2) {
            val t = (pulse + i / 3f) % 1f
            val r = baseR + t * size.minDimension * (0.28f + 0.14f * strength)
            val a = if (enabled) (1f - t) * (0.24f + 0.36f * strength) else 0.08f
            drawCircle(
                color = Color(0xFFF2A46B).copy(alpha = a),
                radius = r,
                center = c,
                style = Stroke(width = 2.dp.toPx()),
            )
        }
        drawCircle(
            color = if (enabled) Color(0xFFF2A46B) else LabColors.Faint,
            radius = baseR * (1f + if (enabled) 0.12f * sin(pulse * 2f * PI.toFloat()) else 0f),
            center = c,
        )
    }
}

@Composable
private fun SpatialWaveStage(enabled: Boolean, width: Float) {
    val transition = rememberInfiniteTransition(label = "spatialWave")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(2200, easing = LinearEasing), RepeatMode.Restart),
        label = "spatialPhase",
    )
    Canvas(Modifier.fillMaxSize()) {
        val cy = size.height / 2f
        val leftX = size.width * (0.36f - 0.12f * width)
        val rightX = size.width * (0.64f + 0.12f * width)
        for (i in 0..2) {
            val t = (phase + i / 3f) % 1f
            val r = 10.dp.toPx() + t * 44.dp.toPx()
            val alpha = if (enabled) (1f - t) * 0.55f else 0.08f
            drawCircle(Color(0xFF6BBAF2).copy(alpha = alpha), r, Offset(leftX, cy), style = Stroke(1.8.dp.toPx()))
            drawCircle(Color(0xFFB98CF2).copy(alpha = alpha), r, Offset(rightX, cy), style = Stroke(1.8.dp.toPx()))
        }
        drawCircle(if (enabled) Color(0xFF6BBAF2) else LabColors.Faint, 6.dp.toPx(), Offset(leftX, cy))
        drawCircle(if (enabled) Color(0xFFB98CF2) else LabColors.Faint, 6.dp.toPx(), Offset(rightX, cy))
    }
}

// =================================================================================================
// 4. PLAYBACK & FOCUS SUB-PAGE
// =================================================================================================

@Composable
private fun AudioLabPlaybackFocusView(
    uiState: AudioPreferencesUiState,
    onBack: () -> Unit,
    onEvent: (AudioPreferencesUiEvent) -> Unit,
) {
    val prefs = uiState.preferences
    val langLabel = LocalesHelper.getLocaleDisplayLanguage(prefs.preferredAudioLanguage)
        .takeIf { it.isNotBlank() } ?: stringResource(R.string.preferred_audio_lang_description)
    val speedOptions = listOf(0.75f, 1.0f, 1.25f, 1.5f, 2.0f)

    AudioLabPageScaffold(
        title = LabTitle("Playback", "Focus", firstDim = true),
        subtitle = "Speed, language & headset safety",
        onBack = onBack,
        art = { PlaybackFocusSketch(active = prefs.requireAudioFocus) },
    ) {
        LabCard(padding = 14.dp) {
            LabSectionLabel(text = "Default Speed")
            LabChips(
                chips = speedOptions.map { LabChipItem(it.toString(), formatSpeedLabel(it)) },
                selectedKey = speedOptions.firstOrNull { abs(it - prefs.defaultPlaybackSpeed) < 0.03f }?.toString(),
                onSelect = { key ->
                    key.toFloatOrNull()?.let { onEvent(AudioPreferencesUiEvent.UpdateDefaultPlaybackSpeed(it)) }
                },
            )
            Spacer(Modifier.height(10.dp))
            LabPanel {
                LabSlider(
                    label = "Playback Speed",
                    valueText = String.format(Locale.US, "%.2fx", prefs.defaultPlaybackSpeed),
                    value = prefs.defaultPlaybackSpeed,
                    valueRange = 0.25f..3.0f,
                    onValueChange = { onEvent(AudioPreferencesUiEvent.UpdateDefaultPlaybackSpeed(it)) },
                )
            }
        }

        Spacer(Modifier.height(14.dp))

        LabCard(padding = 12.dp) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .clickable { onEvent(AudioPreferencesUiEvent.ShowDialog(AudioPreferenceDialog.AudioLanguageDialog)) }
                    .padding(horizontal = 8.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = stringResource(id = R.string.preferred_audio_lang),
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 15.sp,
                        color = Color.White,
                    )
                    Text(
                        text = langLabel,
                        fontSize = 12.sp,
                        color = LabColors.Secondary,
                    )
                }
                Text(
                    text = "Change",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White,
                )
            }
            LabToggleRow(
                title = stringResource(R.string.require_audio_focus),
                subtitle = stringResource(R.string.require_audio_focus_desc),
                checked = prefs.requireAudioFocus,
                onCheckedChange = { onEvent(AudioPreferencesUiEvent.ToggleRequireAudioFocus) },
            )
            LabToggleRow(
                title = stringResource(R.string.pause_on_headset_disconnect),
                subtitle = stringResource(R.string.pause_on_headset_disconnect_desc),
                checked = prefs.pauseOnHeadsetDisconnect,
                onCheckedChange = { onEvent(AudioPreferencesUiEvent.TogglePauseOnHeadsetDisconnect) },
            )
            LabToggleRow(
                title = stringResource(R.string.system_volume_panel),
                subtitle = stringResource(R.string.system_volume_panel_desc),
                checked = prefs.showSystemVolumePanel,
                onCheckedChange = { onEvent(AudioPreferencesUiEvent.ToggleShowSystemVolumePanel) },
            )
        }
    }
}

// =================================================================================================
// 5. AUDIO PASS SUB-PAGE (Live Output Devices & Gain Status)
// =================================================================================================

@Composable
private fun AudioLabOutputPassView(
    labState: AudioLabState,
    devices: List<ConnectedAudioDevice>,
    enableVolumeBoost: Boolean,
    onBack: () -> Unit,
    onToggleVolumeBoost: () -> Unit,
) {
    val hasExternal = devices.any { it.kind != AudioOutputKind.SPEAKER }
    AudioLabPageScaffold(
        title = LabTitle("Audio", "Pass", secondDim = true),
        subtitle = "${devices.size} output${if (devices.size == 1) "" else "s"} detected",
        onBack = onBack,
        art = { PassSketch(plugged = hasExternal) },
    ) {
        LabCard(padding = 14.dp) {
            LabSectionLabel(text = "Connected Outputs")
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (devices.isEmpty()) {
                    Text("No audio outputs reported by Android.", fontSize = 13.sp, color = LabColors.Secondary)
                } else {
                    devices.forEachIndexed { idx, device ->
                        val icon = when (device.kind) {
                            AudioOutputKind.USB -> Icons.Rounded.Usb
                            AudioOutputKind.BLUETOOTH -> Icons.Rounded.BluetoothAudio
                            AudioOutputKind.WIRED -> Icons.Rounded.Headphones
                            AudioOutputKind.HDMI -> Icons.Rounded.Tv
                            AudioOutputKind.SPEAKER, AudioOutputKind.OTHER -> Icons.Rounded.Speaker
                        }
                        val meta = buildList {
                            add(device.kind.label)
                            if (device.maxSampleRateHz > 0) add("${device.maxSampleRateHz / 1000} kHz")
                            if (device.maxChannels > 0) add("${device.maxChannels}ch")
                        }.joinToString(" · ")
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(LabColors.Row)
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(icon, contentDescription = null, tint = if (idx == 0) LabColors.ActiveDot else Color.White, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = device.name,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 14.5.sp,
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = meta.uppercase(),
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 10.sp,
                                    color = LabColors.Secondary,
                                )
                            }
                            if (idx == 0) {
                                Box(Modifier.size(8.dp).clip(CircleShape).background(LabColors.ActiveDot))
                            }
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(14.dp))

        LabCard(padding = 14.dp) {
            LabToggleRow(
                title = "Volume Boost Headroom",
                subtitle = "DSP state: ${labState.fxEngineStatus}",
                checked = enableVolumeBoost,
                onCheckedChange = { onToggleVolumeBoost() },
            )
        }
    }
}

@PreviewLightDark
@Composable
private fun AudioPreferencesScreenPreview() {
    KryptonPlayerTheme {
        AudioPreferencesContent(
            uiState = AudioPreferencesUiState(),
            onNavigateUp = {},
            onEvent = {},
        )
    }
}
