use serde::{Deserialize, Serialize};
use thiserror::Error;

#[derive(Debug, Error)]
pub enum ThemeError {
    #[error("invalid hex color `{0}`")]
    InvalidHexColor(String),
    #[error("invalid theme JSON: {0}")]
    InvalidJson(#[from] serde_json::Error),
}

/// 24-bit RGB color token.
#[derive(Debug, Clone, Copy, PartialEq, Eq, Hash, Serialize, Deserialize)]
pub struct RgbColor {
    pub r: u8,
    pub g: u8,
    pub b: u8,
}

impl RgbColor {
    pub const fn new(r: u8, g: u8, b: u8) -> Self {
        Self { r, g, b }
    }

    /// Creates an `RgbColor` from `0xRRGGBB` or `0xAARRGGBB` (ignoring alpha).
    pub const fn from_u32(rgb: u32) -> Self {
        Self {
            r: ((rgb >> 16) & 0xFF) as u8,
            g: ((rgb >> 8) & 0xFF) as u8,
            b: (rgb & 0xFF) as u8,
        }
    }

    /// Parses `#RGB`, `#RRGGBB`, or `#AARRGGBB`.
    pub fn from_hex(raw: &str) -> Result<Self, ThemeError> {
        let s = raw.trim().strip_prefix('#').unwrap_or_else(|| raw.trim());
        match s.len() {
            3 => {
                let mut bytes = [0u8; 3];
                for (i, ch) in s.chars().enumerate() {
                    let nibble = ch
                        .to_digit(16)
                        .ok_or_else(|| ThemeError::InvalidHexColor(raw.to_string()))?;
                    bytes[i] = ((nibble << 4) | nibble) as u8;
                }
                Ok(Self::new(bytes[0], bytes[1], bytes[2]))
            }
            6 => {
                let val = u32::from_str_radix(s, 16)
                    .map_err(|_| ThemeError::InvalidHexColor(raw.to_string()))?;
                Ok(Self::from_u32(val))
            }
            8 => {
                let val = u32::from_str_radix(s, 16)
                    .map_err(|_| ThemeError::InvalidHexColor(raw.to_string()))?;
                Ok(Self::from_u32(val & 0x00FF_FFFF))
            }
            _ => Err(ThemeError::InvalidHexColor(raw.to_string())),
        }
    }

    pub fn to_hex(self) -> String {
        format!("#{:02X}{:02X}{:02X}", self.r, self.g, self.b)
    }

    pub fn to_hex_argb(self) -> String {
        format!("#FF{:02X}{:02X}{:02X}", self.r, self.g, self.b)
    }

    pub const fn to_rgba_f32(self, alpha: f32) -> [f32; 4] {
        [
            self.r as f32 / 255.0,
            self.g as f32 / 255.0,
            self.b as f32 / 255.0,
            alpha,
        ]
    }

    pub fn blend(self, other: Self, weight_other: f32) -> Self {
        let t = weight_other.clamp(0.0, 1.0);
        let mix = |a: u8, b: u8| -> u8 {
            (a as f32 + (b as f32 - a as f32) * t)
                .round()
                .clamp(0.0, 255.0) as u8
        };
        Self::new(
            mix(self.r, other.r),
            mix(self.g, other.g),
            mix(self.b, other.b),
        )
    }

    pub fn relative_luminance(self) -> f32 {
        fn linear(c: u8) -> f32 {
            let srgb = c as f32 / 255.0;
            if srgb <= 0.03928 {
                srgb / 12.92
            } else {
                ((srgb + 0.055) / 1.055).powf(2.4)
            }
        }
        0.2126 * linear(self.r) + 0.7152 * linear(self.g) + 0.0722 * linear(self.b)
    }

    pub fn contrast_foreground(self) -> Self {
        if self.relative_luminance() > 0.38 {
            Self::new(0x0D, 0x0D, 0x10)
        } else {
            Self::new(0xFF, 0xFF, 0xFF)
        }
    }
}

/// Exact Mochi Obsidian + Pitch-Black AMOLED tokens replicated from `DesktopTheme.kt` & `Color.kt`.
pub struct MochiTokens;

impl MochiTokens {
    pub const PITCH_BLACK: RgbColor = RgbColor::from_u32(0x000000);
    pub const CONTAINER_LOW: RgbColor = RgbColor::from_u32(0x0B0B0D);
    pub const CONTAINER: RgbColor = RgbColor::from_u32(0x121215);
    pub const SURFACE_VARIANT: RgbColor = RgbColor::from_u32(0x141519);
    pub const CONTAINER_HIGH: RgbColor = RgbColor::from_u32(0x191A1F);
    pub const CONTAINER_HIGHEST: RgbColor = RgbColor::from_u32(0x23242B);
    pub const ON_SURFACE: RgbColor = RgbColor::from_u32(0xF5F5F7);
    pub const ON_SURFACE_VARIANT: RgbColor = RgbColor::from_u32(0xA1A4AE);
    pub const SEED: RgbColor = RgbColor::from_u32(0xE8EAED);

    pub const DOCK_CHROME: RgbColor = RgbColor::from_u32(0x101114);
    pub const DOCK_BORDER: RgbColor = RgbColor::from_u32(0x2C2F3A);
    pub const DIVIDER: RgbColor = RgbColor::from_u32(0x23252D);

    pub const RATING_GOLD: RgbColor = RgbColor::from_u32(0xFFD700);
    pub const CORAL: RgbColor = RgbColor::from_u32(0xED5564);
    pub const EXPLORE_CANVAS: RgbColor = RgbColor::from_u32(0x07090E);
    pub const CLOUD_CANVAS: RgbColor = RgbColor::from_u32(0x07080A);
    pub const SHEET_BACKGROUND: RgbColor = RgbColor::from_u32(0x0D0D10);
    pub const CARD_SURFACE: RgbColor = RgbColor::from_u32(0x1A1B20);
    pub const ELEVATED_SURFACE: RgbColor = RgbColor::from_u32(0x23242A);

    pub const AMBER_LASER: RgbColor = RgbColor::from_u32(0xFFD54F);
    pub const AMBER_CORE: RgbColor = RgbColor::from_u32(0xFFFBEB);
    pub const AMBER_HALO: RgbColor = RgbColor::from_u32(0xF59E0B);
    pub const EMERALD_HUD: RgbColor = RgbColor::from_u32(0x00E676);
    pub const DESTRUCTIVE_SURFACE: RgbColor = RgbColor::from_u32(0x231619);
    pub const DESTRUCTIVE_ACCENT: RgbColor = RgbColor::from_u32(0xFF7A7A);

    // High-contrast dark surface tokens from `Color.kt`
    pub const HIGH_CONTRAST_SURFACE_VARIANT: RgbColor = RgbColor::from_u32(0x1A1B20);
    pub const HIGH_CONTRAST_CONTAINER_LOW: RgbColor = RgbColor::from_u32(0x121318);
    pub const HIGH_CONTRAST_CONTAINER: RgbColor = RgbColor::from_u32(0x1C1D24);
    pub const HIGH_CONTRAST_CONTAINER_HIGH: RgbColor = RgbColor::from_u32(0x262831);
    pub const HIGH_CONTRAST_CONTAINER_HIGHEST: RgbColor = RgbColor::from_u32(0x32343F);
    pub const HIGH_CONTRAST_OUTLINE: RgbColor = RgbColor::from_u32(0xFFFFFF);
    pub const HIGH_CONTRAST_OUTLINE_VARIANT: RgbColor = RgbColor::from_u32(0xB8BBC4);
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct MochaThemePalette {
    pub id: String,
    pub name: String,
    pub primary: RgbColor,
    pub secondary: RgbColor,
    pub tertiary: RgbColor,
    pub neutral: RgbColor,
}

impl MochaThemePalette {
    pub fn from_seed(id: impl Into<String>, name: impl Into<String>, primary_hex: u32) -> Self {
        let p = RgbColor::from_u32(primary_hex);
        Self {
            id: id.into(),
            name: name.into(),
            primary: p,
            secondary: p,
            tertiary: p,
            neutral: p,
        }
    }
}

/// Static compile-time palette entry for zero-allocation lookup.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub struct StaticPaletteSpec {
    pub id: &'static str,
    pub name: &'static str,
    pub primary: RgbColor,
    pub secondary: RgbColor,
    pub tertiary: RgbColor,
    pub neutral: RgbColor,
}

impl StaticPaletteSpec {
    const fn uniform(id: &'static str, name: &'static str, rgb: u32) -> Self {
        let c = RgbColor::from_u32(rgb);
        Self {
            id,
            name,
            primary: c,
            secondary: c,
            tertiary: c,
            neutral: c,
        }
    }

    pub fn to_owned_palette(&self) -> MochaThemePalette {
        MochaThemePalette {
            id: self.id.to_string(),
            name: self.name.to_string(),
            primary: self.primary,
            secondary: self.secondary,
            tertiary: self.tertiary,
            neutral: self.neutral,
        }
    }
}

/// All 26 Mochi palettes from `DesktopTheme.kt` (`DesktopThemePalettes.allPalettes`).
pub const MOCHI_PALETTES: &[StaticPaletteSpec] = &[
    StaticPaletteSpec {
        id: "default",
        name: "Obsidian Monochrome",
        primary: RgbColor::from_u32(0xE8EAED),
        secondary: RgbColor::from_u32(0xC7C9D1),
        tertiary: RgbColor::from_u32(0xA8C7FA),
        neutral: RgbColor::from_u32(0x16161B),
    },
    StaticPaletteSpec::uniform("coral_red", "Coral Red", 0xED5564),
    StaticPaletteSpec::uniform("ocean_blue", "Ocean Blue", 0x4A90D9),
    StaticPaletteSpec::uniform("arctic_blue", "Arctic Blue", 0x00BFFF),
    StaticPaletteSpec::uniform("midnight_navy", "Midnight Navy", 0x2C3E50),
    StaticPaletteSpec::uniform("sky_blue", "Sky Blue", 0x87CEEB),
    StaticPaletteSpec::uniform("cobalt_blue", "Cobalt Blue", 0x0047AB),
    StaticPaletteSpec::uniform("electric_blue", "Electric Blue", 0x7DF9FF),
    StaticPaletteSpec::uniform("emerald_green", "Emerald Green", 0x2ECC71),
    StaticPaletteSpec::uniform("teal_wave", "Teal Wave", 0x1ABC9C),
    StaticPaletteSpec::uniform("forest_green", "Forest Green", 0x228B22),
    StaticPaletteSpec::uniform("spotify_green", "Spotify Green", 0x1DB954),
    StaticPaletteSpec::uniform("mint_fresh", "Mint Fresh", 0x98FF98),
    StaticPaletteSpec::uniform("sage_green", "Sage Green", 0x9CAF88),
    StaticPaletteSpec::uniform("sunset_orange", "Sunset Orange", 0xE67E22),
    StaticPaletteSpec::uniform("golden_hour", "Golden Hour", 0xF39C12),
    StaticPaletteSpec::uniform("warm_amber", "Warm Amber", 0xFFBF00),
    StaticPaletteSpec::uniform("tangerine_blast", "Tangerine Blast", 0xFF9800),
    StaticPaletteSpec::uniform("peach", "Peach", 0xFFDAB9),
    StaticPaletteSpec::uniform("mango", "Mango", 0xFF8243),
    StaticPaletteSpec::uniform("royal_purple", "Royal Purple", 0x9B59B6),
    StaticPaletteSpec::uniform("lavender_dream", "Lavender Dream", 0xB39DDB),
    StaticPaletteSpec::uniform("youtube_red", "YouTube Red", 0xFF0000),
    StaticPaletteSpec::uniform("cyberpunk", "Cyberpunk", 0xFF00FF),
    StaticPaletteSpec::uniform("synthwave", "Synthwave", 0xFF6EC7),
    StaticPaletteSpec::uniform("charcoal", "Charcoal", 0x36454F),
];

/// Resolves a palette by exact `DesktopTheme.kt` ID or common alias (`obsidian_gold`, `amethyst`,
/// `royal_blue`, `coral`, `orchid`, etc.).
pub fn find_palette_by_id(id: &str) -> Option<MochaThemePalette> {
    let normalized = id.trim().to_ascii_lowercase();
    if normalized.is_empty() {
        return None;
    }
    if let Some(found) = MOCHI_PALETTES.iter().find(|p| p.id == normalized) {
        return Some(found.to_owned_palette());
    }
    let alias_target = match normalized.as_str() {
        "obsidian" | "obsidian_monochrome" => "default",
        "obsidian_gold" | "gold" => "golden_hour",
        "amethyst" | "royal_violet" => "royal_purple",
        "royal_blue" => "cobalt_blue",
        "coral" => "coral_red",
        "orchid" => "lavender_dream",
        "emerald" => "emerald_green",
        "amber" => "warm_amber",
        _ => return None,
    };
    MOCHI_PALETTES
        .iter()
        .find(|p| p.id == alias_target)
        .map(StaticPaletteSpec::to_owned_palette)
}

/// Complete dark / AMOLED / High-Contrast resolved color scheme for the UI shell.
#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ResolvedThemeColors {
    pub palette_id: String,
    pub palette_name: String,
    pub pure_black: bool,
    pub high_contrast: bool,
    pub primary: RgbColor,
    pub on_primary: RgbColor,
    pub primary_container: RgbColor,
    pub on_primary_container: RgbColor,
    pub secondary: RgbColor,
    pub on_secondary: RgbColor,
    pub tertiary: RgbColor,
    pub on_tertiary: RgbColor,
    pub background: RgbColor,
    pub on_background: RgbColor,
    pub surface: RgbColor,
    pub on_surface: RgbColor,
    pub surface_variant: RgbColor,
    pub on_surface_variant: RgbColor,
    pub surface_container_lowest: RgbColor,
    pub surface_container_low: RgbColor,
    pub surface_container: RgbColor,
    pub surface_container_high: RgbColor,
    pub surface_container_highest: RgbColor,
    pub outline: RgbColor,
    pub outline_variant: RgbColor,
    pub dock_chrome: RgbColor,
    pub divider: RgbColor,
    pub error: RgbColor,
    pub on_error: RgbColor,
    pub accent: RgbColor,
}

/// Resolves active theme colors from `ApplicationPreferences::custom_theme_value`, `pure_black`, and `high_contrast`.
pub fn resolve_theme(
    custom_theme_value: &str,
    pure_black: bool,
    high_contrast: bool,
) -> ResolvedThemeColors {
    let palette = decode_preference_value(custom_theme_value)
        .or_else(|| find_palette_by_id(custom_theme_value))
        .unwrap_or_else(|| MOCHI_PALETTES[0].to_owned_palette());

    let is_default = palette.id == "default";
    let primary = if is_default {
        RgbColor::from_u32(0xFFFFFF)
    } else if high_contrast {
        palette.primary.blend(RgbColor::from_u32(0xFFFFFF), 0.20)
    } else {
        palette.primary
    };
    let on_primary = primary.contrast_foreground();
    let primary_container = if is_default {
        RgbColor::from_u32(0x27282E)
    } else {
        MochiTokens::CONTAINER.blend(palette.primary, 0.24)
    };
    let on_primary_container = RgbColor::from_u32(0xF4F5F8);

    let secondary = if is_default {
        RgbColor::from_u32(0xC7C9D1)
    } else {
        palette.secondary.blend(RgbColor::from_u32(0xC7C9D1), 0.35)
    };
    let tertiary = if is_default {
        RgbColor::from_u32(0xA8C7FA)
    } else {
        palette.tertiary
    };

    let (
        background,
        surface,
        surface_variant,
        container_lowest,
        container_low,
        container,
        container_high,
        container_highest,
        outline,
        outline_variant,
        on_surface,
        on_surface_variant,
    ) = if pure_black && !high_contrast {
        (
            MochiTokens::PITCH_BLACK,
            MochiTokens::PITCH_BLACK,
            MochiTokens::SURFACE_VARIANT,
            MochiTokens::PITCH_BLACK,
            MochiTokens::CONTAINER_LOW,
            MochiTokens::CONTAINER,
            MochiTokens::CONTAINER_HIGH,
            MochiTokens::CONTAINER_HIGHEST,
            RgbColor::from_u32(0x3E4049),
            RgbColor::from_u32(0x1F2128),
            MochiTokens::ON_SURFACE,
            MochiTokens::ON_SURFACE_VARIANT,
        )
    } else if high_contrast {
        let bg = if pure_black {
            MochiTokens::PITCH_BLACK
        } else {
            RgbColor::from_u32(0x0A0A0D)
        };
        (
            bg,
            bg,
            MochiTokens::HIGH_CONTRAST_SURFACE_VARIANT,
            MochiTokens::PITCH_BLACK,
            MochiTokens::HIGH_CONTRAST_CONTAINER_LOW,
            MochiTokens::HIGH_CONTRAST_CONTAINER,
            MochiTokens::HIGH_CONTRAST_CONTAINER_HIGH,
            MochiTokens::HIGH_CONTRAST_CONTAINER_HIGHEST,
            MochiTokens::HIGH_CONTRAST_OUTLINE,
            MochiTokens::HIGH_CONTRAST_OUTLINE_VARIANT,
            RgbColor::from_u32(0xFFFFFF),
            RgbColor::from_u32(0xE0E2EC),
        )
    } else {
        let bg = MochiTokens::CONTAINER_LOW.blend(palette.neutral, 0.08);
        (
            bg,
            bg,
            MochiTokens::SURFACE_VARIANT.blend(palette.neutral, 0.08),
            MochiTokens::PITCH_BLACK,
            MochiTokens::CONTAINER_LOW.blend(palette.neutral, 0.06),
            MochiTokens::CONTAINER.blend(palette.neutral, 0.08),
            MochiTokens::CONTAINER_HIGH.blend(palette.neutral, 0.08),
            MochiTokens::CONTAINER_HIGHEST.blend(palette.neutral, 0.08),
            RgbColor::from_u32(0x464854),
            RgbColor::from_u32(0x272932),
            MochiTokens::ON_SURFACE,
            MochiTokens::ON_SURFACE_VARIANT,
        )
    };

    ResolvedThemeColors {
        palette_id: palette.id.clone(),
        palette_name: palette.name.clone(),
        pure_black,
        high_contrast,
        primary,
        on_primary,
        primary_container,
        on_primary_container,
        secondary,
        on_secondary: secondary.contrast_foreground(),
        tertiary,
        on_tertiary: tertiary.contrast_foreground(),
        background,
        on_background: on_surface,
        surface,
        on_surface,
        surface_variant,
        on_surface_variant,
        surface_container_lowest: container_lowest,
        surface_container_low: container_low,
        surface_container: container,
        surface_container_high: container_high,
        surface_container_highest: container_highest,
        outline,
        outline_variant,
        dock_chrome: MochiTokens::DOCK_CHROME,
        divider: MochiTokens::DIVIDER,
        error: RgbColor::from_u32(0xFFB4AB),
        on_error: RgbColor::from_u32(0x690005),
        accent: palette.primary,
    }
}

/// Custom theme JSON export schema matching `ThemeExportV1` in `Theme.kt`.
#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ThemeExportV1 {
    #[serde(default = "default_export_version")]
    pub version: u32,
    #[serde(default)]
    pub name: Option<String>,
    pub primary: String,
    pub secondary: String,
    pub tertiary: String,
    pub neutral: String,
}

fn default_export_version() -> u32 {
    1
}

/// Exports a `MochaThemePalette` to pretty-printed `ThemeExportV1` JSON.
pub fn export_theme_json(palette: &MochaThemePalette) -> Result<String, ThemeError> {
    let payload = ThemeExportV1 {
        version: 1,
        name: Some(palette.name.clone()),
        primary: palette.primary.to_hex_argb(),
        secondary: palette.secondary.to_hex_argb(),
        tertiary: palette.tertiary.to_hex_argb(),
        neutral: palette.neutral.to_hex_argb(),
    };
    Ok(serde_json::to_string_pretty(&payload)?)
}

/// Imports a `ThemeExportV1` JSON document into a `MochaThemePalette`.
pub fn import_theme_json(json_str: &str) -> Result<MochaThemePalette, ThemeError> {
    let parsed: ThemeExportV1 = serde_json::from_str(json_str)?;
    let name = parsed
        .name
        .as_deref()
        .map(str::trim)
        .filter(|s| !s.is_empty())
        .unwrap_or("Custom Theme")
        .to_string();
    let id = slugify_theme_name(&name);
    Ok(MochaThemePalette {
        id,
        name,
        primary: RgbColor::from_hex(&parsed.primary)?,
        secondary: RgbColor::from_hex(&parsed.secondary)?,
        tertiary: RgbColor::from_hex(&parsed.tertiary)?,
        neutral: RgbColor::from_hex(&parsed.neutral)?,
    })
}

const PREFERENCE_PREFIX: &str = "seedPalette:";

/// Encodes a `MochaThemePalette` as a `seedPalette:<url-safe-base64>` preference string
/// compatible with `ThemeSeedPaletteCodec` in Android/Desktop Kotlin.
pub fn encode_preference_value(palette: &MochaThemePalette) -> Result<String, ThemeError> {
    let payload = ThemeExportV1 {
        version: 1,
        name: Some(palette.name.clone()),
        primary: palette.primary.to_hex_argb(),
        secondary: palette.secondary.to_hex_argb(),
        tertiary: palette.tertiary.to_hex_argb(),
        neutral: palette.neutral.to_hex_argb(),
    };
    let json = serde_json::to_string(&payload)?;
    Ok(format!(
        "{PREFERENCE_PREFIX}{}",
        base64_url_encode_no_pad(json.as_bytes())
    ))
}

/// Decodes a `seedPalette:...` preference string back into a `MochaThemePalette`.
pub fn decode_preference_value(value: &str) -> Option<MochaThemePalette> {
    let b64 = value.trim().strip_prefix(PREFERENCE_PREFIX)?;
    let bytes = base64_url_decode(b64)?;
    let json = String::from_utf8(bytes).ok()?;
    import_theme_json(&json).ok()
}

fn slugify_theme_name(name: &str) -> String {
    let slug: String = name
        .chars()
        .map(|c| {
            if c.is_ascii_alphanumeric() {
                c.to_ascii_lowercase()
            } else {
                '_'
            }
        })
        .collect();
    let trimmed = slug.trim_matches('_');
    if trimmed.is_empty() {
        "custom".to_string()
    } else {
        trimmed.to_string()
    }
}

const B64_URL_ALPHABET: &[u8; 64] =
    b"ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_";

fn base64_url_encode_no_pad(input: &[u8]) -> String {
    let mut out = String::with_capacity((input.len() * 4).div_ceil(3));
    for chunk in input.chunks(3) {
        let b0 = chunk[0] as u32;
        let b1 = *chunk.get(1).unwrap_or(&0) as u32;
        let b2 = *chunk.get(2).unwrap_or(&0) as u32;
        let triple = (b0 << 16) | (b1 << 8) | b2;
        out.push(B64_URL_ALPHABET[((triple >> 18) & 0x3F) as usize] as char);
        out.push(B64_URL_ALPHABET[((triple >> 12) & 0x3F) as usize] as char);
        if chunk.len() > 1 {
            out.push(B64_URL_ALPHABET[((triple >> 6) & 0x3F) as usize] as char);
        }
        if chunk.len() > 2 {
            out.push(B64_URL_ALPHABET[(triple & 0x3F) as usize] as char);
        }
    }
    out
}

fn base64_url_decode(input: &str) -> Option<Vec<u8>> {
    let trimmed = input.trim_end_matches('=');
    let mut out = Vec::with_capacity((trimmed.len() * 3) / 4);
    let mut buf: u32 = 0;
    let mut bits: u8 = 0;
    for b in trimmed.bytes() {
        let val = match b {
            b'A'..=b'Z' => b - b'A',
            b'a'..=b'z' => b - b'a' + 26,
            b'0'..=b'9' => b - b'0' + 52,
            b'-' | b'+' => 62,
            b'_' | b'/' => 63,
            _ => return None,
        };
        buf = (buf << 6) | (val as u32);
        bits += 6;
        if bits >= 8 {
            bits -= 8;
            out.push(((buf >> bits) & 0xFF) as u8);
            buf &= if bits == 0 { 0 } else { (1u32 << bits) - 1 };
        }
    }
    Some(out)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn contains_all_26_mochi_palettes_and_aliases() {
        assert_eq!(MOCHI_PALETTES.len(), 26);
        assert_eq!(find_palette_by_id("default").unwrap().name, "Obsidian Monochrome");
        assert_eq!(find_palette_by_id("coral_red").unwrap().primary, RgbColor::from_u32(0xED5564));
        assert_eq!(find_palette_by_id("obsidian_gold").unwrap().id, "golden_hour");
        assert_eq!(find_palette_by_id("amethyst").unwrap().id, "royal_purple");
        assert_eq!(find_palette_by_id("royal_blue").unwrap().id, "cobalt_blue");
        assert_eq!(find_palette_by_id("coral").unwrap().id, "coral_red");
        assert_eq!(find_palette_by_id("orchid").unwrap().id, "lavender_dream");
    }

    #[test]
    fn pure_black_and_high_contrast_resolution() {
        let amoled = resolve_theme("coral_red", true, false);
        assert_eq!(amoled.background, RgbColor::new(0, 0, 0));
        assert_eq!(amoled.surface, RgbColor::new(0, 0, 0));
        assert_eq!(amoled.accent, RgbColor::from_u32(0xED5564));

        let hc = resolve_theme("default", true, true);
        assert_eq!(hc.on_surface, RgbColor::new(255, 255, 255));
        assert_eq!(hc.outline, RgbColor::new(255, 255, 255));
    }

    #[test]
    fn json_and_preference_roundtrip() {
        let palette = MochaThemePalette {
            id: "neon_amber".into(),
            name: "Neon Amber".into(),
            primary: RgbColor::from_u32(0xFFD54F),
            secondary: RgbColor::from_u32(0xF59E0B),
            tertiary: RgbColor::from_u32(0x00E676),
            neutral: RgbColor::from_u32(0x121215),
        };
        let json = export_theme_json(&palette).unwrap();
        let imported = import_theme_json(&json).unwrap();
        assert_eq!(imported, palette);

        let pref = encode_preference_value(&palette).unwrap();
        assert!(pref.starts_with("seedPalette:"));
        let decoded = decode_preference_value(&pref).unwrap();
        assert_eq!(decoded, palette);
    }
}
