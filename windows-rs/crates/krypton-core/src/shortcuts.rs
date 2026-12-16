use serde::{Deserialize, Serialize};
use std::collections::HashMap;

#[derive(Debug, Clone, Copy, PartialEq, Eq, Hash, Serialize, Deserialize)]
#[serde(rename_all = "snake_case")]
pub enum ShortcutCategory {
    Playback,
    Navigation,
    Audio,
    Subtitles,
    Video,
    Window,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Hash, Serialize, Deserialize)]
#[serde(rename_all = "snake_case")]
pub enum ShortcutAction {
    PlayPause,
    SeekForward,
    SeekBackward,
    VolumeUp,
    VolumeDown,
    ToggleMute,
    ToggleFullscreen,
    ToggleStats,
    CycleSubtitles,
    CycleAnime4k,
    FrameStep,
    FrameBack,
    SpeedUp,
    SpeedDown,
    SpeedReset,
    LoopAb,
    LoopFile,
    NextChapter,
    PrevChapter,
    SubDelayPlus,
    SubDelayMinus,
    AudioDelayPlus,
    AudioDelayMinus,
    Screenshot,
}

impl ShortcutAction {
    pub const fn id(self) -> &'static str {
        match self {
            Self::PlayPause => "play_pause",
            Self::SeekForward => "seek_forward",
            Self::SeekBackward => "seek_backward",
            Self::VolumeUp => "volume_up",
            Self::VolumeDown => "volume_down",
            Self::ToggleMute => "toggle_mute",
            Self::ToggleFullscreen => "toggle_fullscreen",
            Self::ToggleStats => "toggle_stats",
            Self::CycleSubtitles => "cycle_subtitles",
            Self::CycleAnime4k => "cycle_anime4k",
            Self::FrameStep => "frame_step",
            Self::FrameBack => "frame_back",
            Self::SpeedUp => "speed_up",
            Self::SpeedDown => "speed_down",
            Self::SpeedReset => "speed_reset",
            Self::LoopAb => "loop_ab",
            Self::LoopFile => "loop_file",
            Self::NextChapter => "next_chapter",
            Self::PrevChapter => "prev_chapter",
            Self::SubDelayPlus => "sub_delay_plus",
            Self::SubDelayMinus => "sub_delay_minus",
            Self::AudioDelayPlus => "audio_delay_plus",
            Self::AudioDelayMinus => "audio_delay_minus",
            Self::Screenshot => "screenshot",
        }
    }

    /// Legacy Kotlin `DesktopShortcutCatalog` key ID for backward-compatible reading of `library_state.json`.
    pub const fn legacy_desktop_id(self) -> Option<&'static str> {
        match self {
            Self::PlayPause => Some("PLAY_PAUSE"),
            Self::SeekForward => Some("SEEK_FORWARD"),
            Self::SeekBackward => Some("SEEK_BACK"),
            Self::VolumeUp => Some("VOLUME_UP"),
            Self::VolumeDown => Some("VOLUME_DOWN"),
            Self::ToggleMute => Some("MUTE"),
            Self::ToggleFullscreen => Some("FULLSCREEN"),
            Self::ToggleStats => Some("STATS_HUD"),
            Self::CycleSubtitles => Some("SUBTITLES"),
            Self::CycleAnime4k => Some("ANIME4K"),
            _ => None,
        }
    }

    pub fn from_id(raw: &str) -> Option<Self> {
        let trimmed = raw.trim();
        for spec in ShortcutCatalog::entries() {
            if spec.id.eq_ignore_ascii_case(trimmed)
                || spec
                    .action
                    .legacy_desktop_id()
                    .is_some_and(|leg| leg.eq_ignore_ascii_case(trimmed))
            {
                return Some(spec.action);
            }
        }
        None
    }
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub struct ShortcutSpec {
    pub action: ShortcutAction,
    pub id: &'static str,
    pub label: &'static str,
    pub description: &'static str,
    pub category: ShortcutCategory,
    pub default_key: &'static str,
}

/// Normalized keyboard shortcut chord (`Ctrl+Shift+S`, `Space`, `Left`, `Ctrl+=`, etc.).
#[derive(Debug, Clone, PartialEq, Eq, Hash, Serialize, Deserialize)]
pub struct KeyChord {
    pub ctrl: bool,
    pub shift: bool,
    pub alt: bool,
    pub meta: bool,
    pub key: String,
}

impl KeyChord {
    pub fn new(ctrl: bool, shift: bool, alt: bool, meta: bool, key: impl Into<String>) -> Self {
        Self {
            ctrl,
            shift,
            alt,
            meta,
            key: normalize_base_key(&key.into()),
        }
    }

    /// Parses human-readable or GTK-style accelerator chords such as `"Ctrl+Right"`,
    /// `"<Control><Shift>s"`, `"Space"`, `"Ctrl+="`, `"Ctrl+-"`, `"["`, `"."`.
    pub fn parse(raw: &str) -> Option<Self> {
        let mut s = raw.trim().to_string();
        if s.is_empty() {
            return None;
        }

        let mut ctrl = false;
        let mut shift = false;
        let mut alt = false;
        let mut meta = false;

        // Support GTK `<Control><Shift>x` syntax cleanly
        while s.starts_with('<') {
            if let Some(end) = s.find('>') {
                let mod_name = s[1..end].trim().to_ascii_lowercase();
                match mod_name.as_str() {
                    "control" | "ctrl" | "primary" => ctrl = true,
                    "shift" => shift = true,
                    "alt" | "mod1" => alt = true,
                    "meta" | "super" | "win" => meta = true,
                    _ => return None,
                }
                s = s[end + 1..].trim_start().to_string();
            } else {
                break;
            }
        }

        if s.is_empty() {
            return None;
        }

        // Split modifier prefixes with `+`, preserving trailing `+` if the key itself is `+`.
        let mut rest = s.as_str();
        loop {
            let Some(pos) = rest.find('+') else {
                break;
            };
            if pos == 0 {
                // Key itself starts with '+' (e.g. "+")
                break;
            }
            let prefix = rest[..pos].trim().to_ascii_lowercase();
            let tail = &rest[pos + 1..];
            if tail.is_empty() {
                return None;
            }
            match prefix.as_str() {
                "ctrl" | "control" | "primary" => ctrl = true,
                "shift" => shift = true,
                "alt" => alt = true,
                "meta" | "super" | "win" => meta = true,
                _ => break,
            }
            rest = tail;
        }

        let base = normalize_base_key(rest.trim());
        if base.is_empty() {
            return None;
        }

        Some(Self {
            ctrl,
            shift,
            alt,
            meta,
            key: base,
        })
    }

    pub fn format(&self) -> String {
        let mut parts: Vec<&str> = Vec::with_capacity(5);
        if self.ctrl {
            parts.push("Ctrl");
        }
        if self.alt {
            parts.push("Alt");
        }
        if self.shift {
            parts.push("Shift");
        }
        if self.meta {
            parts.push("Meta");
        }
        parts.push(&self.key);
        parts.join("+")
    }

    pub fn matches(&self, other: &Self) -> bool {
        self.ctrl == other.ctrl
            && self.shift == other.shift
            && self.alt == other.alt
            && self.meta == other.meta
            && self.key.eq_ignore_ascii_case(&other.key)
    }
}

fn normalize_base_key(raw: &str) -> String {
    let trimmed = raw.trim();
    match trimmed.to_ascii_lowercase().as_str() {
        " " | "space" | "spacebar" => "Space".to_string(),
        "left" | "arrowleft" | "directionleft" => "Left".to_string(),
        "right" | "arrowright" | "directionright" => "Right".to_string(),
        "up" | "arrowup" | "directionup" => "Up".to_string(),
        "down" | "arrowdown" | "directiondown" => "Down".to_string(),
        "esc" | "escape" => "Escape".to_string(),
        "enter" | "return" => "Enter".to_string(),
        "tab" => "Tab".to_string(),
        "bs" | "backspace" => "Backspace".to_string(),
        "bracketleft" => "[".to_string(),
        "bracketright" => "]".to_string(),
        "period" => ".".to_string(),
        "comma" => ",".to_string(),
        "equal" => "=".to_string(),
        "minus" => "-".to_string(),
        "plus" => "+".to_string(),
        _ if trimmed.len() == 1 => trimmed.to_ascii_uppercase(),
        _ => trimmed.to_string(),
    }
}

pub struct ShortcutCatalog;

const CATALOG_ENTRIES: &[ShortcutSpec] = &[
    ShortcutSpec {
        action: ShortcutAction::PlayPause,
        id: "play_pause",
        label: "Play / Pause",
        description: "Toggle playback between playing and paused",
        category: ShortcutCategory::Playback,
        default_key: "Space",
    },
    ShortcutSpec {
        action: ShortcutAction::SeekForward,
        id: "seek_forward",
        label: "Seek Forward",
        description: "Jump forward by configured seek increment",
        category: ShortcutCategory::Navigation,
        default_key: "Right",
    },
    ShortcutSpec {
        action: ShortcutAction::SeekBackward,
        id: "seek_backward",
        label: "Seek Backward",
        description: "Jump backward by configured seek increment",
        category: ShortcutCategory::Navigation,
        default_key: "Left",
    },
    ShortcutSpec {
        action: ShortcutAction::VolumeUp,
        id: "volume_up",
        label: "Volume Up",
        description: "Increase volume by 5%",
        category: ShortcutCategory::Audio,
        default_key: "Up",
    },
    ShortcutSpec {
        action: ShortcutAction::VolumeDown,
        id: "volume_down",
        label: "Volume Down",
        description: "Decrease volume by 5%",
        category: ShortcutCategory::Audio,
        default_key: "Down",
    },
    ShortcutSpec {
        action: ShortcutAction::ToggleMute,
        id: "toggle_mute",
        label: "Toggle Mute",
        description: "Silence or restore audio output",
        category: ShortcutCategory::Audio,
        default_key: "M",
    },
    ShortcutSpec {
        action: ShortcutAction::ToggleFullscreen,
        id: "toggle_fullscreen",
        label: "Toggle Fullscreen",
        description: "Enter or exit fullscreen playback mode",
        category: ShortcutCategory::Window,
        default_key: "F",
    },
    ShortcutSpec {
        action: ShortcutAction::ToggleStats,
        id: "toggle_stats",
        label: "Toggle Stats HUD",
        description: "Show or hide real-time codec & render statistics",
        category: ShortcutCategory::Video,
        default_key: "I",
    },
    ShortcutSpec {
        action: ShortcutAction::CycleSubtitles,
        id: "cycle_subtitles",
        label: "Cycle Subtitles",
        description: "Cycle through available subtitle tracks or panel",
        category: ShortcutCategory::Subtitles,
        default_key: "S",
    },
    ShortcutSpec {
        action: ShortcutAction::CycleAnime4k,
        id: "cycle_anime4k",
        label: "Cycle Anime4K Shader",
        description: "Cycle Anime4K & ArtCNN GLSL shader presets",
        category: ShortcutCategory::Video,
        default_key: "A",
    },
    ShortcutSpec {
        action: ShortcutAction::FrameStep,
        id: "frame_step",
        label: "Frame Step Forward",
        description: "Advance playback by one video frame",
        category: ShortcutCategory::Navigation,
        default_key: "Ctrl+]",
    },
    ShortcutSpec {
        action: ShortcutAction::FrameBack,
        id: "frame_back",
        label: "Frame Step Backward",
        description: "Step playback backward by one video frame",
        category: ShortcutCategory::Navigation,
        default_key: "Ctrl+[",
    },
    ShortcutSpec {
        action: ShortcutAction::SpeedUp,
        id: "speed_up",
        label: "Speed Up",
        description: "Increase playback speed by 0.1x",
        category: ShortcutCategory::Playback,
        default_key: "]",
    },
    ShortcutSpec {
        action: ShortcutAction::SpeedDown,
        id: "speed_down",
        label: "Speed Down",
        description: "Decrease playback speed by 0.1x",
        category: ShortcutCategory::Playback,
        default_key: "[",
    },
    ShortcutSpec {
        action: ShortcutAction::SpeedReset,
        id: "speed_reset",
        label: "Reset Speed",
        description: "Reset playback speed to 1.0x",
        category: ShortcutCategory::Playback,
        default_key: "Backspace",
    },
    ShortcutSpec {
        action: ShortcutAction::LoopAb,
        id: "loop_ab",
        label: "A-B Loop",
        description: "Set or clear A-B loop segment markers",
        category: ShortcutCategory::Playback,
        default_key: "Ctrl+L",
    },
    ShortcutSpec {
        action: ShortcutAction::LoopFile,
        id: "loop_file",
        label: "Loop Current File",
        description: "Toggle infinite repeat for the active file",
        category: ShortcutCategory::Playback,
        default_key: "Shift+L",
    },
    ShortcutSpec {
        action: ShortcutAction::NextChapter,
        id: "next_chapter",
        label: "Next Chapter",
        description: "Skip to the next media chapter",
        category: ShortcutCategory::Navigation,
        default_key: "Ctrl+Right",
    },
    ShortcutSpec {
        action: ShortcutAction::PrevChapter,
        id: "prev_chapter",
        label: "Previous Chapter",
        description: "Skip to the previous media chapter",
        category: ShortcutCategory::Navigation,
        default_key: "Ctrl+Left",
    },
    ShortcutSpec {
        action: ShortcutAction::SubDelayPlus,
        id: "sub_delay_plus",
        label: "Subtitle Delay +0.1s",
        description: "Delay subtitles by 100ms",
        category: ShortcutCategory::Subtitles,
        default_key: ".",
    },
    ShortcutSpec {
        action: ShortcutAction::SubDelayMinus,
        id: "sub_delay_minus",
        label: "Subtitle Delay -0.1s",
        description: "Advance subtitles by 100ms",
        category: ShortcutCategory::Subtitles,
        default_key: ",",
    },
    ShortcutSpec {
        action: ShortcutAction::AudioDelayPlus,
        id: "audio_delay_plus",
        label: "Audio Delay +0.1s",
        description: "Delay audio track by 100ms",
        category: ShortcutCategory::Audio,
        default_key: "Ctrl+=",
    },
    ShortcutSpec {
        action: ShortcutAction::AudioDelayMinus,
        id: "audio_delay_minus",
        label: "Audio Delay -0.1s",
        description: "Advance audio track by 100ms",
        category: ShortcutCategory::Audio,
        default_key: "Ctrl+-",
    },
    ShortcutSpec {
        action: ShortcutAction::Screenshot,
        id: "screenshot",
        label: "Take Screenshot",
        description: "Capture current video frame with subtitles",
        category: ShortcutCategory::Video,
        default_key: "Shift+S",
    },
];

impl ShortcutCatalog {
    pub const fn entries() -> &'static [ShortcutSpec] {
        CATALOG_ENTRIES
    }

    pub fn spec(action: ShortcutAction) -> &'static ShortcutSpec {
        CATALOG_ENTRIES
            .iter()
            .find(|s| s.action == action)
            .expect("all ShortcutAction variants are in CATALOG_ENTRIES")
    }

    /// Resolves the effective shortcut string for `action`, honoring custom overrides and legacy IDs.
    pub fn key_for(action: ShortcutAction, custom_shortcuts: &HashMap<String, String>) -> String {
        let spec = Self::spec(action);
        if let Some(custom) = custom_shortcuts.get(spec.id).map(String::as_str) {
            if let Some(chord) = KeyChord::parse(custom) {
                return chord.format();
            }
        }
        if let Some(legacy_id) = action.legacy_desktop_id() {
            if let Some(custom) = custom_shortcuts.get(legacy_id).map(String::as_str) {
                if let Some(chord) = KeyChord::parse(custom) {
                    return chord.format();
                }
            }
        }
        spec.default_key.to_string()
    }

    pub fn chord_for(
        action: ShortcutAction,
        custom_shortcuts: &HashMap<String, String>,
    ) -> KeyChord {
        let raw = Self::key_for(action, custom_shortcuts);
        KeyChord::parse(&raw)
            .unwrap_or_else(|| KeyChord::parse(Self::spec(action).default_key).unwrap())
    }

    /// Matches a `KeyChord` against the effective bindings and returns the matching action.
    pub fn match_chord(
        pressed: &KeyChord,
        custom_shortcuts: &HashMap<String, String>,
    ) -> Option<ShortcutAction> {
        for spec in CATALOG_ENTRIES {
            let effective = Self::chord_for(spec.action, custom_shortcuts);
            if effective.matches(pressed) {
                return Some(spec.action);
            }
        }
        None
    }

    /// Parses a pressed key string and matches it against the catalog.
    pub fn match_key_str(
        pressed: &str,
        custom_shortcuts: &HashMap<String, String>,
    ) -> Option<ShortcutAction> {
        let chord = KeyChord::parse(pressed)?;
        Self::match_chord(&chord, custom_shortcuts)
    }

    /// Checks whether binding `candidate` to `target_action` conflicts with another action.
    pub fn find_conflict(
        target_action: ShortcutAction,
        candidate: &str,
        custom_shortcuts: &HashMap<String, String>,
    ) -> Option<ShortcutAction> {
        let candidate_chord = KeyChord::parse(candidate)?;
        for spec in CATALOG_ENTRIES {
            if spec.action == target_action {
                continue;
            }
            if Self::chord_for(spec.action, custom_shortcuts).matches(&candidate_chord) {
                return Some(spec.action);
            }
        }
        None
    }

    pub fn export_json(
        custom_shortcuts: &HashMap<String, String>,
    ) -> Result<String, serde_json::Error> {
        let mut effective = HashMap::with_capacity(CATALOG_ENTRIES.len());
        for spec in CATALOG_ENTRIES {
            effective.insert(
                spec.id.to_string(),
                Self::key_for(spec.action, custom_shortcuts),
            );
        }
        serde_json::to_string_pretty(&effective)
    }

    pub fn import_json(json_str: &str) -> Result<HashMap<String, String>, serde_json::Error> {
        let raw: HashMap<String, String> = serde_json::from_str(json_str)?;
        let mut cleaned = HashMap::new();
        for (k, v) in raw {
            if let Some(action) = ShortcutAction::from_id(&k) {
                if let Some(chord) = KeyChord::parse(&v) {
                    let formatted = chord.format();
                    if !formatted.eq_ignore_ascii_case(Self::spec(action).default_key) {
                        cleaned.insert(action.id().to_string(), formatted);
                    }
                }
            }
        }
        Ok(cleaned)
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn catalog_covers_all_24_actions_without_default_conflicts() {
        let entries = ShortcutCatalog::entries();
        assert_eq!(entries.len(), 24);
        let empty = HashMap::new();
        for spec in entries {
            assert_eq!(ShortcutAction::from_id(spec.id), Some(spec.action));
            assert_eq!(
                ShortcutCatalog::find_conflict(spec.action, spec.default_key, &empty),
                None,
                "default key {} collided for {}",
                spec.default_key,
                spec.id
            );
        }
    }

    #[test]
    fn key_matching_and_custom_rebind_work() {
        let mut custom = HashMap::new();
        assert_eq!(
            ShortcutCatalog::match_key_str("space", &custom),
            Some(ShortcutAction::PlayPause)
        );
        assert_eq!(
            ShortcutCatalog::match_key_str("Ctrl+]", &custom),
            Some(ShortcutAction::FrameStep)
        );
        assert_eq!(
            ShortcutCatalog::match_key_str("Ctrl+=", &custom),
            Some(ShortcutAction::AudioDelayPlus)
        );
        assert_eq!(
            ShortcutCatalog::match_key_str("Ctrl+-", &custom),
            Some(ShortcutAction::AudioDelayMinus)
        );

        custom.insert("play_pause".to_string(), "k".to_string());
        assert_eq!(
            ShortcutCatalog::match_key_str("K", &custom),
            Some(ShortcutAction::PlayPause)
        );
        assert_eq!(
            ShortcutCatalog::find_conflict(ShortcutAction::ToggleMute, "K", &custom),
            Some(ShortcutAction::PlayPause)
        );

        // Legacy Kotlin ID compatibility
        custom.clear();
        custom.insert("FULLSCREEN".to_string(), "F11".to_string());
        assert_eq!(
            ShortcutCatalog::match_key_str("F11", &custom),
            Some(ShortcutAction::ToggleFullscreen)
        );
    }

    #[test]
    fn import_export_roundtrip_strips_defaults() {
        let mut custom = HashMap::new();
        custom.insert("screenshot".to_string(), "F12".to_string());
        let json = ShortcutCatalog::export_json(&custom).unwrap();
        let imported = ShortcutCatalog::import_json(&json).unwrap();
        assert_eq!(imported.get("screenshot").map(String::as_str), Some("F12"));
        assert!(!imported.contains_key("play_pause"));
    }
}
