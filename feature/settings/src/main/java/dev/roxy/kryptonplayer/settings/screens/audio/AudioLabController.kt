/*
 * Audio Lab presets, persistence, live Android AudioFX processor engine & output device monitor.
 * Adapted for Krypton Player from Mochy Music v10.4.0 (5812043e), GPL-3.0:
 *   https://github.com/realidkroo/Mochy-Music
 */
package dev.roxy.kryptonplayer.settings.screens.audio

import android.content.Context
import android.content.SharedPreferences
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import android.media.audiofx.PresetReverb
import android.media.audiofx.Virtualizer
import android.os.Build
import androidx.compose.runtime.Immutable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray

@Immutable
data class AudioLabEqPreset(
    val id: String,
    val name: String,
    val bandsMb: List<Int>,
)

val AudioLabBandLabels = listOf("60Hz", "230Hz", "910Hz", "3.6kHz", "14kHz")

val AudioLabBuiltInPresets: List<AudioLabEqPreset> = listOf(
    AudioLabEqPreset("flat", "Flat", listOf(0, 0, 0, 0, 0)),
    AudioLabEqPreset("bass", "Bass Boost", listOf(650, 420, 120, 0, 0)),
    AudioLabEqPreset("vocal", "Vocal", listOf(-200, 150, 450, 350, 100)),
    AudioLabEqPreset("cinema", "Cinema 3D", listOf(500, 220, -100, 320, 520)),
    AudioLabEqPreset("rock", "Rock", listOf(450, 220, -120, 260, 460)),
    AudioLabEqPreset("pop", "Pop", listOf(-120, 220, 420, 220, -100)),
    AudioLabEqPreset("electronic", "Electronic", listOf(520, 300, 0, 240, 480)),
    AudioLabEqPreset("night", "Night", listOf(-300, 180, 400, 180, -350)),
)

val AudioLabReverbRooms: List<Pair<Short, String>> = listOf(
    PresetReverb.PRESET_NONE to "Off",
    PresetReverb.PRESET_SMALLROOM to "Small Room",
    PresetReverb.PRESET_MEDIUMROOM to "Medium Room",
    PresetReverb.PRESET_LARGEROOM to "Large Room",
    PresetReverb.PRESET_MEDIUMHALL to "Hall",
    PresetReverb.PRESET_LARGEHALL to "Large Hall",
    PresetReverb.PRESET_PLATE to "Plate",
)

@Immutable
data class AudioLabState(
    val eqEnabled: Boolean = false,
    val eqPresetId: String = "flat",
    val eqBandsMb: List<Int> = listOf(0, 0, 0, 0, 0),
    val loudnessEnabled: Boolean = false,
    val loudnessGainMb: Int = 400,
    val bassBoostEnabled: Boolean = false,
    val bassBoostStrength: Int = 450,
    val virtualizerEnabled: Boolean = false,
    val virtualizerStrength: Int = 400,
    val reverbEnabled: Boolean = false,
    val reverbPreset: Short = PresetReverb.PRESET_MEDIUMROOM,
    val fxEngineStatus: String = "Ready",
)

enum class AudioOutputKind(val label: String) {
    USB("USB DAC"),
    BLUETOOTH("Bluetooth"),
    WIRED("Wired"),
    HDMI("HDMI"),
    SPEAKER("Speaker"),
    OTHER("Output"),
}

@Immutable
data class ConnectedAudioDevice(
    val id: Int,
    val name: String,
    val kind: AudioOutputKind,
    val maxSampleRateHz: Int = 0,
    val maxChannels: Int = 0,
)

/**
 * Persists Audio Lab settings in SharedPreferences and applies live Android AudioFX processors
 * on global output mix (session 0) safely inside guarded calls, while callers also forward
 * loudness gain directly into the active playback controller when a video is playing.
 */
object AudioLabEngine {
    private const val PREFS_NAME = "krypton_audio_lab"
    private const val KEY_EQ_ENABLED = "eq_enabled"
    private const val KEY_EQ_PRESET = "eq_preset_id"
    private const val KEY_EQ_BANDS = "eq_bands_mb"
    private const val KEY_LOUDNESS_ENABLED = "loudness_enabled"
    private const val KEY_LOUDNESS_GAIN = "loudness_gain_mb"
    private const val KEY_BASS_ENABLED = "bass_enabled"
    private const val KEY_BASS_STRENGTH = "bass_strength"
    private const val KEY_VIRT_ENABLED = "virt_enabled"
    private const val KEY_VIRT_STRENGTH = "virt_strength"
    private const val KEY_REVERB_ENABLED = "reverb_enabled"
    private const val KEY_REVERB_PRESET = "reverb_preset"

    private val lock = Any()

    @Volatile
    private var initialized = false
    @Volatile
    private var prefs: SharedPreferences? = null

    private var equalizer: Equalizer? = null
    private var bassBoost: BassBoost? = null
    private var virtualizer: Virtualizer? = null
    private var loudnessEnhancer: LoudnessEnhancer? = null
    private var presetReverb: PresetReverb? = null

    private val _state = MutableStateFlow(AudioLabState())
    val state: StateFlow<AudioLabState> = _state.asStateFlow()

    fun init(context: Context) {
        val app = context.applicationContext ?: context
        synchronized(lock) {
            if (initialized) return
            initialized = true
            val p = runCatching { app.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE) }.getOrNull()
            prefs = p
            val loaded = if (p != null) readState(p) else AudioLabState()
            _state.value = loaded
            applyToSystemAudioFx(loaded)
        }
    }

    fun update(context: Context, transform: (AudioLabState) -> AudioLabState): AudioLabState {
        init(context)
        return synchronized(lock) {
            val next = transform(_state.value).let { raw ->
                raw.copy(
                    eqBandsMb = raw.eqBandsMb.take(5).let { list ->
                        if (list.size == 5) list else listOf(0, 0, 0, 0, 0)
                    }.map { it.coerceIn(-1200, 1200) },
                    loudnessGainMb = raw.loudnessGainMb.coerceIn(0, 1200),
                    bassBoostStrength = raw.bassBoostStrength.coerceIn(0, 1000),
                    virtualizerStrength = raw.virtualizerStrength.coerceIn(0, 1000),
                )
            }
            val status = applyToSystemAudioFx(next)
            val resolved = next.copy(fxEngineStatus = status)
            _state.value = resolved
            persist(resolved)
            resolved
        }
    }

    fun resetEqualizer(context: Context): AudioLabState = update(context) {
        it.copy(eqPresetId = "flat", eqBandsMb = listOf(0, 0, 0, 0, 0))
    }

    fun activeEffectNames(s: AudioLabState): List<String> = buildList {
        if (s.loudnessEnabled) add("Loudness")
        if (s.bassBoostEnabled) add("Bass Boost")
        if (s.virtualizerEnabled) add("Spatial")
        if (s.reverbEnabled && s.reverbPreset != PresetReverb.PRESET_NONE) add("Reverb")
    }

    private fun readState(p: SharedPreferences): AudioLabState {
        val rawBands = p.getString(KEY_EQ_BANDS, null)
        val bands = runCatching {
            if (rawBands.isNullOrBlank()) null
            else {
                val arr = JSONArray(rawBands)
                if (arr.length() == 5) (0 until 5).map { arr.optInt(it, 0).coerceIn(-1200, 1200) } else null
            }
        }.getOrNull() ?: listOf(0, 0, 0, 0, 0)

        return AudioLabState(
            eqEnabled = p.getBoolean(KEY_EQ_ENABLED, false),
            eqPresetId = p.getString(KEY_EQ_PRESET, "flat") ?: "flat",
            eqBandsMb = bands,
            loudnessEnabled = p.getBoolean(KEY_LOUDNESS_ENABLED, false),
            loudnessGainMb = p.getInt(KEY_LOUDNESS_GAIN, 400).coerceIn(0, 1200),
            bassBoostEnabled = p.getBoolean(KEY_BASS_ENABLED, false),
            bassBoostStrength = p.getInt(KEY_BASS_STRENGTH, 450).coerceIn(0, 1000),
            virtualizerEnabled = p.getBoolean(KEY_VIRT_ENABLED, false),
            virtualizerStrength = p.getInt(KEY_VIRT_STRENGTH, 400).coerceIn(0, 1000),
            reverbEnabled = p.getBoolean(KEY_REVERB_ENABLED, false),
            reverbPreset = p.getInt(KEY_REVERB_PRESET, PresetReverb.PRESET_MEDIUMROOM.toInt()).toShort(),
        )
    }

    private fun persist(s: AudioLabState) {
        val p = prefs ?: return
        runCatching {
            val arr = JSONArray().apply { s.eqBandsMb.forEach { put(it) } }
            p.edit()
                .putBoolean(KEY_EQ_ENABLED, s.eqEnabled)
                .putString(KEY_EQ_PRESET, s.eqPresetId)
                .putString(KEY_EQ_BANDS, arr.toString())
                .putBoolean(KEY_LOUDNESS_ENABLED, s.loudnessEnabled)
                .putInt(KEY_LOUDNESS_GAIN, s.loudnessGainMb)
                .putBoolean(KEY_BASS_ENABLED, s.bassBoostEnabled)
                .putInt(KEY_BASS_STRENGTH, s.bassBoostStrength)
                .putBoolean(KEY_VIRT_ENABLED, s.virtualizerEnabled)
                .putInt(KEY_VIRT_STRENGTH, s.virtualizerStrength)
                .putBoolean(KEY_REVERB_ENABLED, s.reverbEnabled)
                .putInt(KEY_REVERB_PRESET, s.reverbPreset.toInt())
                .apply()
        }
    }

    private fun applyToSystemAudioFx(s: AudioLabState): String {
        val anyRequested = s.eqEnabled || s.loudnessEnabled || s.bassBoostEnabled ||
            s.virtualizerEnabled || (s.reverbEnabled && s.reverbPreset != PresetReverb.PRESET_NONE)
        var attached = 0

        runCatching {
            if (s.eqEnabled) {
                val eq = equalizer ?: Equalizer(0, 0).also { equalizer = it }
                val range = eq.bandLevelRange
                val minMb = range.getOrNull(0)?.toInt() ?: -1500
                val maxMb = range.getOrNull(1)?.toInt() ?: 1500
                val count = eq.numberOfBands.toInt().coerceAtMost(s.eqBandsMb.size)
                for (band in 0 until count) {
                    val level = s.eqBandsMb[band].coerceIn(minMb, maxMb).toShort()
                    eq.setBandLevel(band.toShort(), level)
                }
                eq.enabled = true
                attached++
            } else {
                equalizer?.enabled = false
            }
        }

        runCatching {
            if (s.bassBoostEnabled) {
                val bb = bassBoost ?: BassBoost(0, 0).also { bassBoost = it }
                if (bb.strengthSupported) {
                    bb.setStrength(s.bassBoostStrength.coerceIn(0, 1000).toShort())
                }
                bb.enabled = true
                attached++
            } else {
                bassBoost?.enabled = false
            }
        }

        runCatching {
            if (s.virtualizerEnabled) {
                val v = virtualizer ?: Virtualizer(0, 0).also { virtualizer = it }
                if (v.strengthSupported) {
                    v.setStrength(s.virtualizerStrength.coerceIn(0, 1000).toShort())
                }
                v.enabled = true
                attached++
            } else {
                virtualizer?.enabled = false
            }
        }

        runCatching {
            if (s.loudnessEnabled) {
                val le = loudnessEnhancer ?: LoudnessEnhancer(0).also { loudnessEnhancer = it }
                le.setTargetGain(s.loudnessGainMb.coerceIn(0, 1200))
                le.enabled = true
                attached++
            } else {
                loudnessEnhancer?.enabled = false
            }
        }

        runCatching {
            if (s.reverbEnabled && s.reverbPreset != PresetReverb.PRESET_NONE) {
                val rv = presetReverb ?: PresetReverb(0, 0).also { presetReverb = it }
                rv.preset = s.reverbPreset
                rv.enabled = true
                attached++
            } else {
                presetReverb?.enabled = false
            }
        }

        return when {
            !anyRequested -> "Idle · All FX off"
            attached > 0 -> "Active · Hardware AudioFX ($attached)"
            else -> "Saved · Applied in playback"
        }
    }
}

fun queryConnectedOutputDevices(context: Context): List<ConnectedAudioDevice> {
    val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return emptyList()
    val raw = runCatching { audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS) }.getOrNull().orEmpty()
    return raw.mapNotNull { info ->
        val kind = when (info.type) {
            AudioDeviceInfo.TYPE_USB_DEVICE,
            AudioDeviceInfo.TYPE_USB_ACCESSORY,
            -> AudioOutputKind.USB
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
            AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
            -> AudioOutputKind.BLUETOOTH
            AudioDeviceInfo.TYPE_WIRED_HEADSET,
            AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
            -> AudioOutputKind.WIRED
            AudioDeviceInfo.TYPE_HDMI -> AudioOutputKind.HDMI
            AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> AudioOutputKind.SPEAKER
            else -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && info.type == AudioDeviceInfo.TYPE_USB_HEADSET) {
                    AudioOutputKind.USB
                } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && info.type == AudioDeviceInfo.TYPE_HDMI_ARC) {
                    AudioOutputKind.HDMI
                } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                    (info.type == AudioDeviceInfo.TYPE_BLE_HEADSET || info.type == AudioDeviceInfo.TYPE_BLE_SPEAKER)
                ) {
                    AudioOutputKind.BLUETOOTH
                } else {
                    return@mapNotNull null
                }
            }
        }
        val productName = info.productName?.toString()?.trim().orEmpty()
        val label = when {
            kind == AudioOutputKind.SPEAKER -> "Built-in Speaker"
            productName.isNotBlank() -> productName
            else -> kind.label
        }
        ConnectedAudioDevice(
            id = info.id,
            name = label,
            kind = kind,
            maxSampleRateHz = info.sampleRates.maxOrNull() ?: 0,
            maxChannels = info.channelCounts.maxOrNull() ?: 0,
        )
    }.distinctBy { "${it.kind}_${it.name}" }
        .sortedBy {
            when (it.kind) {
                AudioOutputKind.USB -> 0
                AudioOutputKind.BLUETOOTH -> 1
                AudioOutputKind.WIRED -> 2
                AudioOutputKind.HDMI -> 3
                AudioOutputKind.SPEAKER -> 4
                AudioOutputKind.OTHER -> 5
            }
        }
}

fun createAudioDeviceChangeCallback(onChange: () -> Unit): AudioDeviceCallback =
    object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) = onChange()
        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) = onChange()
    }
