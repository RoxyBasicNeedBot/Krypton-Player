use std::path::{Path, PathBuf};

use krypton_core::AppPaths;
pub use krypton_core::{Anime4KQuality, HdrOutputMode, HdrToneMapProfile};
use serde::{Deserialize, Serialize};

/// Anime4K and ArtCNN shader presets matching desktop `DesktopAnime4KMode` parity.
#[derive(Debug, Clone, Copy, PartialEq, Eq, Hash, Serialize, Deserialize, Default)]
#[serde(rename_all = "SCREAMING_SNAKE_CASE")]
pub enum Anime4KMode {
    #[default]
    Off,
    #[serde(alias = "A")]
    ModeA,
    #[serde(alias = "B")]
    ModeB,
    #[serde(alias = "C")]
    ModeC,
    #[serde(alias = "A_PLUS")]
    ModeAPlus,
    #[serde(alias = "B_PLUS")]
    ModeBPlus,
    #[serde(alias = "C_PLUS")]
    ModeCPlus,
    #[serde(rename = "ARTCNN", alias = "ART_CNN")]
    ArtCnn,
}

impl Anime4KMode {
    pub const ALL: &'static [Self] = &[
        Self::Off,
        Self::ModeA,
        Self::ModeB,
        Self::ModeC,
        Self::ModeAPlus,
        Self::ModeBPlus,
        Self::ModeCPlus,
        Self::ArtCnn,
    ];

    pub const fn display_name(self) -> &'static str {
        match self {
            Self::Off => "Off",
            Self::ModeA => "Mode A (Restore + Upscale)",
            Self::ModeB => "Mode B (Soft Restore + Upscale)",
            Self::ModeC => "Mode C (Denoise + Upscale)",
            Self::ModeAPlus => "Mode A+A (Heavy Restore)",
            Self::ModeBPlus => "Mode B+B (Heavy Soft)",
            Self::ModeCPlus => "Mode C+A (Denoise + Restore)",
            Self::ArtCnn => "ArtCNN",
        }
    }

    pub const fn short_name(self) -> &'static str {
        match self {
            Self::Off => "Off",
            Self::ModeA => "A",
            Self::ModeB => "B",
            Self::ModeC => "C",
            Self::ModeAPlus => "A+A",
            Self::ModeBPlus => "B+B",
            Self::ModeCPlus => "C+A",
            Self::ArtCnn => "ArtCNN",
        }
    }

    pub fn next(self) -> Self {
        let idx = Self::ALL.iter().position(|&m| m == self).unwrap_or(0);
        Self::ALL[(idx + 1) % Self::ALL.len()]
    }

    pub fn from_name(name: &str) -> Option<Self> {
        let trimmed = name.trim();
        Self::ALL.iter().copied().find(|m| {
            m.short_name().eq_ignore_ascii_case(trimmed)
                || m.display_name().eq_ignore_ascii_case(trimmed)
                || format!("{m:?}").eq_ignore_ascii_case(trimmed)
        })
    }
}

impl From<krypton_core::Anime4KMode> for Anime4KMode {
    fn from(mode: krypton_core::Anime4KMode) -> Self {
        match mode {
            krypton_core::Anime4KMode::Off => Self::Off,
            krypton_core::Anime4KMode::A => Self::ModeA,
            krypton_core::Anime4KMode::B => Self::ModeB,
            krypton_core::Anime4KMode::C => Self::ModeC,
            krypton_core::Anime4KMode::APlus => Self::ModeAPlus,
            krypton_core::Anime4KMode::BPlus => Self::ModeBPlus,
            krypton_core::Anime4KMode::CPlus => Self::ModeCPlus,
            krypton_core::Anime4KMode::ArtCnn => Self::ArtCnn,
        }
    }
}

impl From<Anime4KMode> for krypton_core::Anime4KMode {
    fn from(mode: Anime4KMode) -> Self {
        match mode {
            Anime4KMode::Off => Self::Off,
            Anime4KMode::ModeA => Self::A,
            Anime4KMode::ModeB => Self::B,
            Anime4KMode::ModeC => Self::C,
            Anime4KMode::ModeAPlus => Self::APlus,
            Anime4KMode::ModeBPlus => Self::BPlus,
            Anime4KMode::ModeCPlus => Self::CPlus,
            Anime4KMode::ArtCnn => Self::ArtCnn,
        }
    }
}

/// Unified HDR Tone Mapping & Output modes spanning native mpv color output and `hdr-toys` GLSL shaders.
#[derive(Debug, Clone, Copy, PartialEq, Eq, Hash, Serialize, Deserialize, Default)]
#[serde(rename_all = "SCREAMING_SNAKE_CASE")]
pub enum HdrMode {
    #[default]
    Off,
    Linear,
    Pq,
    Hlg,
    #[serde(rename = "BT2020")]
    Bt2020,
    #[serde(rename = "BT2390")]
    Bt2390,
    #[serde(rename = "BT2446A")]
    Bt2446a,
    #[serde(rename = "ST2094_10")]
    St2094_10,
    Reinhard,
}

impl HdrMode {
    pub const ALL: &'static [Self] = &[
        Self::Off,
        Self::Linear,
        Self::Pq,
        Self::Hlg,
        Self::Bt2020,
        Self::Bt2390,
        Self::Bt2446a,
        Self::St2094_10,
        Self::Reinhard,
    ];

    pub const fn display_name(self) -> &'static str {
        match self {
            Self::Off => "Auto / SDR",
            Self::Linear => "HDR Linear",
            Self::Pq => "HDR10 (PQ)",
            Self::Hlg => "HLG",
            Self::Bt2020 => "Wide Gamut (BT.2020)",
            Self::Bt2390 => "BT.2390 (Broadcast HDR)",
            Self::Bt2446a => "BT.2446A (Perceptual)",
            Self::St2094_10 => "SMPTE ST 2094-10 (Dynamic)",
            Self::Reinhard => "Reinhard (Filmic Roll-Off)",
        }
    }

    pub const fn is_hdr_toys_profile(self) -> bool {
        matches!(
            self,
            Self::Bt2390 | Self::Bt2446a | Self::St2094_10 | Self::Reinhard
        )
    }

    pub const fn hdr_toys_relative_paths(self) -> &'static [&'static str] {
        match self {
            Self::Bt2390 => HdrToneMapProfile::Bt2390.shader_relative_paths(),
            Self::Bt2446a => HdrToneMapProfile::Bt2446a.shader_relative_paths(),
            Self::St2094_10 => HdrToneMapProfile::St2094_10.shader_relative_paths(),
            Self::Reinhard => HdrToneMapProfile::Reinhard.shader_relative_paths(),
            _ => &[],
        }
    }

    pub fn from_preferences(output_mode: HdrOutputMode, profile: HdrToneMapProfile) -> Self {
        match profile {
            HdrToneMapProfile::Bt2390 => Self::Bt2390,
            HdrToneMapProfile::Bt2446a => Self::Bt2446a,
            HdrToneMapProfile::St2094_10 => Self::St2094_10,
            HdrToneMapProfile::Reinhard => Self::Reinhard,
            HdrToneMapProfile::Off => match output_mode {
                HdrOutputMode::Off => Self::Off,
                HdrOutputMode::Linear => Self::Linear,
                HdrOutputMode::Pq => Self::Pq,
                HdrOutputMode::Hlg => Self::Hlg,
                HdrOutputMode::Bt2020 => Self::Bt2020,
            },
        }
    }

    pub const fn to_preferences(self) -> (HdrOutputMode, HdrToneMapProfile) {
        match self {
            Self::Off => (HdrOutputMode::Off, HdrToneMapProfile::Off),
            Self::Linear => (HdrOutputMode::Linear, HdrToneMapProfile::Off),
            Self::Pq => (HdrOutputMode::Pq, HdrToneMapProfile::Off),
            Self::Hlg => (HdrOutputMode::Hlg, HdrToneMapProfile::Off),
            Self::Bt2020 => (HdrOutputMode::Bt2020, HdrToneMapProfile::Off),
            Self::Bt2390 => (HdrOutputMode::Off, HdrToneMapProfile::Bt2390),
            Self::Bt2446a => (HdrOutputMode::Off, HdrToneMapProfile::Bt2446a),
            Self::St2094_10 => (HdrOutputMode::Off, HdrToneMapProfile::St2094_10),
            Self::Reinhard => (HdrOutputMode::Off, HdrToneMapProfile::Reinhard),
        }
    }
}

/// mpv color management & tone mapping property set for an active `HdrMode`.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub struct HdrMpvOptions {
    pub target_colorspace_hint: &'static str,
    pub target_trc: &'static str,
    pub target_prim: &'static str,
    pub tone_mapping: &'static str,
    pub hdr_compute_peak: &'static str,
}

/// Resolved GLSL shader chain and mpv color properties ready to apply to libmpv.
#[derive(Debug, Clone, PartialEq, Eq)]
pub struct ShaderChainPlan {
    pub anime4k_paths: Vec<PathBuf>,
    pub hdr_toys_paths: Vec<PathBuf>,
    pub glsl_shaders: Vec<PathBuf>,
    pub hdr_options: HdrMpvOptions,
    pub anime4k_missing: bool,
    pub hdr_toys_missing: bool,
}

impl ShaderChainPlan {
    /// Returns a platform-native `glsl-shaders` option string (`;` on Windows, `:` on Unix).
    pub fn glsl_shaders_option_string(&self) -> String {
        let sep = if cfg!(windows) { ";" } else { ":" };
        self.glsl_shaders
            .iter()
            .map(|p| p.to_string_lossy().into_owned())
            .collect::<Vec<_>>()
            .join(sep)
    }
}

/// Returns the default shader installation directory (`%LOCALAPPDATA%\KryptonPlayer\shaders\`).
pub fn default_shaders_root_dir() -> PathBuf {
    AppPaths::new().shaders
}

/// Returns the exact Anime4K GLSL shader filenames for `mode` x `quality`,
/// matching `DesktopMpvEngine.kt:1216-1272`.
pub fn anime4k_shader_filenames(mode: Anime4KMode, quality: Anime4KQuality) -> Vec<String> {
    if mode == Anime4KMode::Off {
        return Vec::new();
    }

    let q = quality.suffix();
    let mut names = vec!["Anime4K_Clamp_Highlights.glsl".to_string()];

    match mode {
        Anime4KMode::ModeA => {
            names.push(format!("Anime4K_Restore_CNN_{q}.glsl"));
            names.push(format!("Anime4K_Upscale_CNN_x2_{q}.glsl"));
            names.push("Anime4K_AutoDownscalePre_x2.glsl".to_string());
            names.push(format!("Anime4K_Upscale_CNN_x2_{q}.glsl"));
        }
        Anime4KMode::ModeB => {
            names.push(format!("Anime4K_Restore_CNN_Soft_{q}.glsl"));
            names.push(format!("Anime4K_Upscale_CNN_x2_{q}.glsl"));
            names.push("Anime4K_AutoDownscalePre_x2.glsl".to_string());
            names.push(format!("Anime4K_Upscale_CNN_x2_{q}.glsl"));
        }
        Anime4KMode::ModeC => {
            names.push(format!("Anime4K_Upscale_Denoise_CNN_x2_{q}.glsl"));
            names.push("Anime4K_AutoDownscalePre_x2.glsl".to_string());
            names.push(format!("Anime4K_Upscale_CNN_x2_{q}.glsl"));
        }
        Anime4KMode::ModeAPlus => {
            names.push(format!("Anime4K_Restore_CNN_{q}.glsl"));
            names.push(format!("Anime4K_Upscale_CNN_x2_{q}.glsl"));
            names.push("Anime4K_AutoDownscalePre_x2.glsl".to_string());
            names.push(format!("Anime4K_Restore_CNN_{q}.glsl"));
            names.push(format!("Anime4K_Upscale_CNN_x2_{q}.glsl"));
        }
        Anime4KMode::ModeBPlus => {
            names.push(format!("Anime4K_Restore_CNN_Soft_{q}.glsl"));
            names.push(format!("Anime4K_Upscale_CNN_x2_{q}.glsl"));
            names.push("Anime4K_AutoDownscalePre_x2.glsl".to_string());
            names.push(format!("Anime4K_Restore_CNN_Soft_{q}.glsl"));
            names.push(format!("Anime4K_Upscale_CNN_x2_{q}.glsl"));
        }
        Anime4KMode::ModeCPlus => {
            names.push(format!("Anime4K_Upscale_Denoise_CNN_x2_{q}.glsl"));
            names.push("Anime4K_AutoDownscalePre_x2.glsl".to_string());
            names.push(format!("Anime4K_Restore_CNN_{q}.glsl"));
            names.push(format!("Anime4K_Upscale_CNN_x2_{q}.glsl"));
        }
        Anime4KMode::ArtCnn => {
            names.push("Ani4Kv2_ArtCNN_C4F32_i2_CMP.glsl".to_string());
        }
        Anime4KMode::Off => {}
    }

    if quality == Anime4KQuality::Fast {
        names.push("Anime4K_Darken_Fast.glsl".to_string());
        names.push("Anime4K_Thin_Fast.glsl".to_string());
    } else {
        names.push("Anime4K_Darken_HQ.glsl".to_string());
        names.push("Anime4K_Thin_HQ.glsl".to_string());
    }

    names
}

/// Builds full paths inside `<shaders_root>/anime4k/` for the given Anime4K preset.
pub fn anime4k_shader_paths(
    shaders_root: &Path,
    mode: Anime4KMode,
    quality: Anime4KQuality,
) -> Vec<PathBuf> {
    let dir = shaders_root.join("anime4k");
    anime4k_shader_filenames(mode, quality)
        .into_iter()
        .map(|name| dir.join(name))
        .collect()
}

/// Builds full paths inside `<shaders_root>/hdr-toys/` for `hdr-toys`-backed HDR modes.
pub fn hdr_toys_shader_paths(shaders_root: &Path, mode: HdrMode) -> Vec<PathBuf> {
    mode.hdr_toys_relative_paths()
        .iter()
        .map(|rel| join_relative_unix_path(shaders_root, rel))
        .collect()
}

/// Computes mpv `target-trc`, `target-prim`, `tone-mapping`, `hdr-compute-peak`, and `target-colorspace-hint`
/// options for `mode`. When `hdr_toys_shaders_active` is false for a tone-map mode, safely falls back to
/// mpv's built-in tone mapping operator.
pub fn hdr_mpv_options(
    mode: HdrMode,
    gl_pipeline_ready: bool,
    hdr_toys_shaders_active: bool,
) -> HdrMpvOptions {
    let hint = if gl_pipeline_ready { "yes" } else { "no" };

    match mode {
        HdrMode::Off => HdrMpvOptions {
            target_colorspace_hint: "auto",
            target_trc: "auto",
            target_prim: "auto",
            tone_mapping: "auto",
            hdr_compute_peak: "auto",
        },
        HdrMode::Linear => HdrMpvOptions {
            target_colorspace_hint: hint,
            target_trc: "linear",
            target_prim: "bt.2020",
            tone_mapping: "bt.2390",
            hdr_compute_peak: "yes",
        },
        HdrMode::Pq => HdrMpvOptions {
            target_colorspace_hint: hint,
            target_trc: "pq",
            target_prim: "bt.2020",
            tone_mapping: "bt.2390",
            hdr_compute_peak: "yes",
        },
        HdrMode::Hlg => HdrMpvOptions {
            target_colorspace_hint: hint,
            target_trc: "hlg",
            target_prim: "bt.2020",
            tone_mapping: "bt.2390",
            hdr_compute_peak: "yes",
        },
        HdrMode::Bt2020 => HdrMpvOptions {
            target_colorspace_hint: hint,
            target_trc: "auto",
            target_prim: "bt.2020",
            tone_mapping: "bt.2390",
            hdr_compute_peak: "yes",
        },
        HdrMode::Bt2390 | HdrMode::Bt2446a | HdrMode::St2094_10 | HdrMode::Reinhard => {
            if hdr_toys_shaders_active {
                // `hdr-toys` `pq_inv.glsl` hooks `OUTPUT` and expects PQ + BT.2020 untouched by mpv tone-mapping.
                HdrMpvOptions {
                    target_colorspace_hint: "no",
                    target_trc: "pq",
                    target_prim: "bt.2020",
                    tone_mapping: "clip",
                    hdr_compute_peak: "no",
                }
            } else {
                let builtin_tm = match mode {
                    HdrMode::Bt2390 => "bt.2390",
                    HdrMode::Bt2446a => "bt.2446a",
                    HdrMode::St2094_10 => "st2094-10",
                    HdrMode::Reinhard => "reinhard",
                    _ => "auto",
                };
                HdrMpvOptions {
                    target_colorspace_hint: hint,
                    target_trc: "auto",
                    target_prim: "auto",
                    tone_mapping: builtin_tm,
                    hdr_compute_peak: "yes",
                }
            }
        }
    }
}

/// Builds the combined GLSL shader chain (`anime4k` + `hdr-toys`) and corresponding mpv HDR options.
///
/// When `verify_files_exist` is true, missing shader files cause only that group to be skipped
/// (preventing mpv shader compile errors while keeping `hdr-toys` fallback tone mapping active).
pub fn build_shader_chain_plan(
    shaders_root: &Path,
    anime4k_mode: Anime4KMode,
    anime4k_quality: Anime4KQuality,
    hdr_mode: HdrMode,
    gl_pipeline_ready: bool,
    verify_files_exist: bool,
) -> ShaderChainPlan {
    let raw_anime4k = anime4k_shader_paths(shaders_root, anime4k_mode, anime4k_quality);
    let anime4k_missing =
        verify_files_exist && !raw_anime4k.is_empty() && raw_anime4k.iter().any(|p| !p.is_file());
    let anime4k_paths = if anime4k_missing {
        Vec::new()
    } else {
        raw_anime4k
    };

    let raw_hdr = hdr_toys_shader_paths(shaders_root, hdr_mode);
    let hdr_toys_missing =
        verify_files_exist && !raw_hdr.is_empty() && raw_hdr.iter().any(|p| !p.is_file());
    let hdr_toys_paths = if hdr_toys_missing || (!gl_pipeline_ready && verify_files_exist) {
        Vec::new()
    } else {
        raw_hdr
    };

    let hdr_toys_active = !hdr_toys_paths.is_empty();
    let hdr_options = hdr_mpv_options(hdr_mode, gl_pipeline_ready, hdr_toys_active);

    let mut glsl_shaders = Vec::with_capacity(anime4k_paths.len() + hdr_toys_paths.len());
    glsl_shaders.extend(anime4k_paths.iter().cloned());
    glsl_shaders.extend(hdr_toys_paths.iter().cloned());

    ShaderChainPlan {
        anime4k_paths,
        hdr_toys_paths,
        glsl_shaders,
        hdr_options,
        anime4k_missing,
        hdr_toys_missing,
    }
}

/// Resolves the best available shader root directory, preferring `paths.shaders`
/// (`%LOCALAPPDATA%\KryptonPlayer\shaders\`) and seeding bundled shaders if needed.
pub fn ensure_and_resolve_shaders_root(paths: &AppPaths) -> PathBuf {
    let _ = paths.ensure_bundled_shaders_installed();
    if paths.anime4k_shaders.is_dir() || paths.hdr_toys_shaders.is_dir() {
        return paths.shaders.clone();
    }
    if let Some(bundled) = paths.resolve_bundled_shaders_dir("anime4k") {
        if let Some(parent) = bundled.parent() {
            return parent.to_path_buf();
        }
    }
    paths.shaders.clone()
}

fn join_relative_unix_path(base: &Path, rel: &str) -> PathBuf {
    let mut path = base.to_path_buf();
    for seg in rel.split('/') {
        if !seg.is_empty() {
            path.push(seg);
        }
    }
    path
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn anime4k_off_returns_empty_chain() {
        for q in [
            Anime4KQuality::Fast,
            Anime4KQuality::Balanced,
            Anime4KQuality::High,
        ] {
            assert!(anime4k_shader_filenames(Anime4KMode::Off, q).is_empty());
        }
    }

    #[test]
    fn anime4k_all_modes_and_qualities_match_desktop_parity() {
        let root = PathBuf::from("/local/KryptonPlayer/shaders");

        let a_fast = anime4k_shader_filenames(Anime4KMode::ModeA, Anime4KQuality::Fast);
        assert_eq!(
            a_fast,
            vec![
                "Anime4K_Clamp_Highlights.glsl",
                "Anime4K_Restore_CNN_S.glsl",
                "Anime4K_Upscale_CNN_x2_S.glsl",
                "Anime4K_AutoDownscalePre_x2.glsl",
                "Anime4K_Upscale_CNN_x2_S.glsl",
                "Anime4K_Darken_Fast.glsl",
                "Anime4K_Thin_Fast.glsl",
            ]
        );

        let b_bal = anime4k_shader_filenames(Anime4KMode::ModeB, Anime4KQuality::Balanced);
        assert_eq!(
            b_bal,
            vec![
                "Anime4K_Clamp_Highlights.glsl",
                "Anime4K_Restore_CNN_Soft_M.glsl",
                "Anime4K_Upscale_CNN_x2_M.glsl",
                "Anime4K_AutoDownscalePre_x2.glsl",
                "Anime4K_Upscale_CNN_x2_M.glsl",
                "Anime4K_Darken_HQ.glsl",
                "Anime4K_Thin_HQ.glsl",
            ]
        );

        let c_high = anime4k_shader_filenames(Anime4KMode::ModeC, Anime4KQuality::High);
        assert_eq!(
            c_high,
            vec![
                "Anime4K_Clamp_Highlights.glsl",
                "Anime4K_Upscale_Denoise_CNN_x2_L.glsl",
                "Anime4K_AutoDownscalePre_x2.glsl",
                "Anime4K_Upscale_CNN_x2_L.glsl",
                "Anime4K_Darken_HQ.glsl",
                "Anime4K_Thin_HQ.glsl",
            ]
        );

        let ap_bal = anime4k_shader_filenames(Anime4KMode::ModeAPlus, Anime4KQuality::Balanced);
        assert_eq!(
            ap_bal,
            vec![
                "Anime4K_Clamp_Highlights.glsl",
                "Anime4K_Restore_CNN_M.glsl",
                "Anime4K_Upscale_CNN_x2_M.glsl",
                "Anime4K_AutoDownscalePre_x2.glsl",
                "Anime4K_Restore_CNN_M.glsl",
                "Anime4K_Upscale_CNN_x2_M.glsl",
                "Anime4K_Darken_HQ.glsl",
                "Anime4K_Thin_HQ.glsl",
            ]
        );

        let bp_high = anime4k_shader_filenames(Anime4KMode::ModeBPlus, Anime4KQuality::High);
        assert_eq!(
            bp_high,
            vec![
                "Anime4K_Clamp_Highlights.glsl",
                "Anime4K_Restore_CNN_Soft_L.glsl",
                "Anime4K_Upscale_CNN_x2_L.glsl",
                "Anime4K_AutoDownscalePre_x2.glsl",
                "Anime4K_Restore_CNN_Soft_L.glsl",
                "Anime4K_Upscale_CNN_x2_L.glsl",
                "Anime4K_Darken_HQ.glsl",
                "Anime4K_Thin_HQ.glsl",
            ]
        );

        let cp_fast = anime4k_shader_filenames(Anime4KMode::ModeCPlus, Anime4KQuality::Fast);
        assert_eq!(
            cp_fast,
            vec![
                "Anime4K_Clamp_Highlights.glsl",
                "Anime4K_Upscale_Denoise_CNN_x2_S.glsl",
                "Anime4K_AutoDownscalePre_x2.glsl",
                "Anime4K_Restore_CNN_S.glsl",
                "Anime4K_Upscale_CNN_x2_S.glsl",
                "Anime4K_Darken_Fast.glsl",
                "Anime4K_Thin_Fast.glsl",
            ]
        );

        let art_hq = anime4k_shader_filenames(Anime4KMode::ArtCnn, Anime4KQuality::High);
        assert_eq!(
            art_hq,
            vec![
                "Anime4K_Clamp_Highlights.glsl",
                "Ani4Kv2_ArtCNN_C4F32_i2_CMP.glsl",
                "Anime4K_Darken_HQ.glsl",
                "Anime4K_Thin_HQ.glsl",
            ]
        );

        let paths = anime4k_shader_paths(&root, Anime4KMode::ArtCnn, Anime4KQuality::Fast);
        assert_eq!(
            paths[1],
            root.join("anime4k").join("Ani4Kv2_ArtCNN_C4F32_i2_CMP.glsl")
        );
        assert_eq!(
            paths[2],
            root.join("anime4k").join("Anime4K_Darken_Fast.glsl")
        );
        assert_eq!(
            paths[3],
            root.join("anime4k").join("Anime4K_Thin_Fast.glsl")
        );
    }

    #[test]
    fn hdr_modes_wire_glsl_chains_and_mpv_options() {
        let root = PathBuf::from("/local/KryptonPlayer/shaders");

        let off_opts = hdr_mpv_options(HdrMode::Off, true, false);
        assert_eq!(off_opts.target_trc, "auto");
        assert_eq!(off_opts.target_prim, "auto");
        assert_eq!(off_opts.tone_mapping, "auto");
        assert!(hdr_toys_shader_paths(&root, HdrMode::Off).is_empty());

        for (mode, trc, prim) in [
            (HdrMode::Linear, "linear", "bt.2020"),
            (HdrMode::Pq, "pq", "bt.2020"),
            (HdrMode::Hlg, "hlg", "bt.2020"),
            (HdrMode::Bt2020, "auto", "bt.2020"),
        ] {
            let opts = hdr_mpv_options(mode, true, false);
            assert_eq!(opts.target_trc, trc);
            assert_eq!(opts.target_prim, prim);
            assert_eq!(opts.tone_mapping, "bt.2390");
            assert_eq!(opts.target_colorspace_hint, "yes");
            assert!(hdr_toys_shader_paths(&root, mode).is_empty());
        }

        for (mode, expected_tm_file, expected_gamut_file, builtin_fallback) in [
            (HdrMode::Bt2390, "bt2390.glsl", "bottosson.glsl", "bt.2390"),
            (HdrMode::Bt2446a, "bt2446a.glsl", "bottosson.glsl", "bt.2446a"),
            (HdrMode::St2094_10, "st2094-10.glsl", "jedypod.glsl", "st2094-10"),
            (HdrMode::Reinhard, "reinhard.glsl", "clip.glsl", "reinhard"),
        ] {
            let plan = build_shader_chain_plan(
                &root,
                Anime4KMode::ModeA,
                Anime4KQuality::Balanced,
                mode,
                true,
                false,
            );
            assert_eq!(plan.anime4k_paths.len(), 7);
            assert_eq!(plan.hdr_toys_paths.len(), 5);
            assert_eq!(plan.glsl_shaders.len(), 12);
            assert_eq!(
                plan.hdr_toys_paths[2],
                root.join("hdr-toys")
                    .join("tone-mapping")
                    .join(expected_tm_file)
            );
            assert_eq!(
                plan.hdr_toys_paths[3],
                root.join("hdr-toys")
                    .join("gamut-mapping")
                    .join(expected_gamut_file)
            );
            assert_eq!(plan.hdr_options.target_trc, "pq");
            assert_eq!(plan.hdr_options.target_prim, "bt.2020");
            assert_eq!(plan.hdr_options.tone_mapping, "clip");

            let fallback_opts = hdr_mpv_options(mode, true, false);
            assert_eq!(fallback_opts.tone_mapping, builtin_fallback);
        }
    }

    #[test]
    fn bundled_shader_assets_exist_for_every_preset() {
        let workspace_assets = Path::new(env!("CARGO_MANIFEST_DIR"))
            .join("..")
            .join("..")
            .join("assets")
            .join("shaders");
        if !workspace_assets.is_dir() {
            return;
        }
        for &mode in Anime4KMode::ALL {
            for q in [
                Anime4KQuality::Fast,
                Anime4KQuality::Balanced,
                Anime4KQuality::High,
            ] {
                for p in anime4k_shader_paths(&workspace_assets, mode, q) {
                    assert!(p.is_file(), "Missing bundled Anime4K shader: {}", p.display());
                }
            }
        }
        for &hdr in HdrMode::ALL {
            for p in hdr_toys_shader_paths(&workspace_assets, hdr) {
                assert!(p.is_file(), "Missing bundled hdr-toys shader: {}", p.display());
            }
        }
    }
}
