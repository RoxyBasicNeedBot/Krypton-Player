use std::path::PathBuf;
use std::sync::{Arc, Mutex};
use std::thread;

use fontdue::{Font, FontSettings};
use image::GenericImageView;
use tiny_skia::{
    Color, FillRule, LineCap, Paint, PathBuilder, Pixmap, PixmapPaint, RadialGradient, Rect,
    SpreadMode, Stroke, Transform,
};

use crate::install::{
    default_install_dir, launch_installed_app, normalize_picked_folder, run_install,
    verify_dir_writable, InstallProgress,
};
use crate::sentry_setup;

const LOGICAL_W: f32 = 580.0;
const LOGICAL_H: f32 = 456.0;

static FONT_REGULAR_BYTES: &[u8] = include_bytes!("../../../assets/fonts/inter_regular.otf");
static FONT_SEMIBOLD_BYTES: &[u8] = include_bytes!("../../../assets/fonts/inter_semibold.otf");
static LOGO_PNG_BYTES: &[u8] = include_bytes!("../../../assets/icons/logo.png");

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
enum SetupPage {
    Welcome,
    Installing,
    Complete,
    Error,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
enum HitTarget {
    None,
    Minimize,
    Close,
    BrowseFolder,
    ToggleAssoc,
    PrimaryCta,
}

#[derive(Debug, Clone, Copy)]
struct LogicalRect {
    x: f32,
    y: f32,
    w: f32,
    h: f32,
}

impl LogicalRect {
    fn contains(self, px: f32, py: f32) -> bool {
        px >= self.x && px <= self.x + self.w && py >= self.y && py <= self.y + self.h
    }
}

struct SharedInstallWorker {
    progress_frac: f32,
    bytes_written: u64,
    total_estimate: u64,
    stage_label: String,
    finished: bool,
    error: Option<String>,
}

struct SetupUiState {
    version: String,
    page: SetupPage,
    install_dir: PathBuf,
    create_assoc: bool,
    hovered: HitTarget,
    pressed: HitTarget,
    focus_index: usize,
    error_message: String,
    worker: Option<Arc<Mutex<SharedInstallWorker>>>,
    font_reg: Font,
    font_bold: Font,
    logo_rgba: Vec<u8>,
    logo_w: u32,
    logo_h: u32,
    dpi: u32,
    bgra_scratch: Vec<u8>,
}

impl SetupUiState {
    fn new(version: String, initial_dir: PathBuf, default_assoc: bool) -> Self {
        let font_reg = Font::from_bytes(FONT_REGULAR_BYTES, FontSettings::default())
            .expect("valid bundled Inter Regular font");
        let font_bold = Font::from_bytes(FONT_SEMIBOLD_BYTES, FontSettings::default())
            .expect("valid bundled Inter SemiBold font");

        let decoded = image::load_from_memory(LOGO_PNG_BYTES).expect("valid logo PNG");
        let (lw, lh) = decoded.dimensions();
        let rgba = decoded.to_rgba8();
        // Premultiply alpha for tiny-skia PixmapPaint
        let mut premul = Vec::with_capacity((lw * lh * 4) as usize);
        for px in rgba.pixels() {
            let a = px[3] as f32 / 255.0;
            premul.push((px[0] as f32 * a) as u8);
            premul.push((px[1] as f32 * a) as u8);
            premul.push((px[2] as f32 * a) as u8);
            premul.push(px[3]);
        }

        Self {
            version,
            page: SetupPage::Welcome,
            install_dir: initial_dir,
            create_assoc: default_assoc,
            hovered: HitTarget::None,
            pressed: HitTarget::None,
            focus_index: 2, // Default keyboard focus on Primary CTA
            error_message: String::new(),
            worker: None,
            font_reg,
            font_bold,
            logo_rgba: premul,
            logo_w: lw,
            logo_h: lh,
            dpi: 96,
            bgra_scratch: Vec::new(),
        }
    }

    fn scale(&self) -> f32 {
        (self.dpi as f32 / 96.0).clamp(1.0, 2.5)
    }

    fn layout_rects(&self) -> (LogicalRect, LogicalRect, LogicalRect, LogicalRect, LogicalRect) {
        let min_btn = LogicalRect { x: LOGICAL_W - 84.0, y: 14.0, w: 30.0, h: 30.0 };
        let close_btn = LogicalRect { x: LOGICAL_W - 44.0, y: 14.0, w: 30.0, h: 30.0 };
        let browse_btn = LogicalRect { x: LOGICAL_W - 126.0, y: 248.0, w: 94.0, h: 36.0 };
        let toggle_rect = LogicalRect { x: 32.0, y: 310.0, w: LOGICAL_W - 64.0, h: 48.0 };
        let cta_btn = LogicalRect { x: 32.0, y: LOGICAL_H - 72.0, w: LOGICAL_W - 64.0, h: 48.0 };
        (min_btn, close_btn, browse_btn, toggle_rect, cta_btn)
    }

    fn hit_test(&self, lx: f32, ly: f32) -> HitTarget {
        let (min_btn, close_btn, browse_btn, toggle_rect, cta_btn) = self.layout_rects();
        if min_btn.contains(lx, ly) {
            return HitTarget::Minimize;
        }
        if close_btn.contains(lx, ly) {
            return if self.page == SetupPage::Installing {
                HitTarget::None
            } else {
                HitTarget::Close
            };
        }
        match self.page {
            SetupPage::Welcome => {
                if browse_btn.contains(lx, ly) {
                    return HitTarget::BrowseFolder;
                }
                if toggle_rect.contains(lx, ly) {
                    return HitTarget::ToggleAssoc;
                }
                if cta_btn.contains(lx, ly) {
                    return HitTarget::PrimaryCta;
                }
            }
            SetupPage::Complete | SetupPage::Error => {
                if cta_btn.contains(lx, ly) {
                    return HitTarget::PrimaryCta;
                }
            }
            SetupPage::Installing => {}
        }
        HitTarget::None
    }

    fn start_install_worker(&mut self) {
        if let Err(err) = verify_dir_writable(&self.install_dir) {
            sentry_setup::capture_setup_error("precheck_writability", &err);
            self.error_message = format!("{err:#}");
            self.page = SetupPage::Error;
            return;
        }

        let shared = Arc::new(Mutex::new(SharedInstallWorker {
            progress_frac: 0.02,
            bytes_written: 0,
            total_estimate: 1,
            stage_label: "Preparing Krypton Player installation...".to_string(),
            finished: false,
            error: None,
        }));
        self.worker = Some(Arc::clone(&shared));
        self.page = SetupPage::Installing;

        let dir = self.install_dir.clone();
        let create_assoc = self.create_assoc;
        let version = self.version.clone();
        let worker_ref = Arc::clone(&shared);

        thread::spawn(move || {
            let res = run_install(&dir, create_assoc, &version, |p: InstallProgress| {
                if let Ok(mut w) = worker_ref.lock() {
                    let frac = (p.bytes_written as f32 / p.total_bytes_estimate.max(1) as f32)
                        .clamp(0.03, 0.99);
                    w.progress_frac = frac;
                    w.bytes_written = p.bytes_written;
                    w.total_estimate = p.total_bytes_estimate;
                    w.stage_label = p.stage_label;
                }
            });
            if let Ok(mut w) = worker_ref.lock() {
                match res {
                    Ok(()) => {
                        w.progress_frac = 1.0;
                        w.stage_label = "Installed cleanly!".to_string();
                        w.finished = true;
                    }
                    Err(err) => {
                        sentry_setup::capture_setup_error("install_worker", &err);
                        w.error = Some(format!("{err:#}"));
                        w.finished = true;
                    }
                }
            }
        });
    }

    fn poll_worker(&mut self) -> bool {
        if self.page != SetupPage::Installing {
            return false;
        }
        if let Some(ref w_arc) = self.worker {
            if let Ok(w) = w_arc.lock() {
                if w.finished {
                    if let Some(ref err) = w.error {
                        self.error_message = err.clone();
                        self.page = SetupPage::Error;
                    } else {
                        self.page = SetupPage::Complete;
                    }
                    return true;
                }
                return true; // keep repainting progress bar
            }
        }
        false
    }

    fn render_bgra(&mut self) -> (u32, u32, &[u8]) {
        let s = self.scale();
        let pw = (LOGICAL_W * s).round().max(1.0) as u32;
        let ph = (LOGICAL_H * s).round().max(1.0) as u32;
        let mut pixmap = Pixmap::new(pw, ph).expect("valid setup pixmap");

        // 1. Deep AMOLED Obsidian Canvas (#07070B)
        pixmap.fill(Color::from_rgba8(7, 7, 11, 255));

        // 2. Ambient M3 Expressive Warm Gold + Lavender Radial Glow
        if let Some(shader) = RadialGradient::new(
            tiny_skia::Point::from_xy(88.0 * s, 96.0 * s),
            tiny_skia::Point::from_xy(88.0 * s, 96.0 * s),
            240.0 * s,
            vec![
                tiny_skia::GradientStop::new(0.0, Color::from_rgba8(240, 198, 116, 36)),
                tiny_skia::GradientStop::new(0.55, Color::from_rgba8(208, 188, 255, 18)),
                tiny_skia::GradientStop::new(1.0, Color::from_rgba8(7, 7, 11, 0)),
            ],
            SpreadMode::Pad,
            Transform::identity(),
        ) {
            let mut paint = Paint {
                shader,
                ..Paint::default()
            };
            paint.anti_alias = true;
            if let Some(rect) = Rect::from_xywh(0.0, 0.0, pw as f32, ph as f32) {
                pixmap.fill_rect(rect, &paint, Transform::identity(), None);
            }
        }

        // Subtle outer border
        draw_rounded_stroke(
            &mut pixmap,
            1.0 * s,
            1.0 * s,
            (LOGICAL_W - 2.0) * s,
            (LOGICAL_H - 2.0) * s,
            18.0 * s,
            1.2 * s,
            [52, 46, 70, 220],
        );

        // 3. Header controls (Minimize & Close)
        let (min_btn, close_btn, browse_btn, toggle_rect, cta_btn) = self.layout_rects();
        let min_fill = match (self.hovered, self.pressed) {
            (_, HitTarget::Minimize) => [48, 44, 64, 255],
            (HitTarget::Minimize, _) => [34, 32, 46, 255],
            _ => [20, 20, 28, 255],
        };
        draw_rounded_fill(
            &mut pixmap,
            min_btn.x * s,
            min_btn.y * s,
            min_btn.w * s,
            min_btn.h * s,
            15.0 * s,
            min_fill,
        );
        draw_text(
            &mut pixmap,
            &self.font_bold,
            "–",
            14.0 * s,
            (min_btn.x + 10.5) * s,
            (min_btn.y + 6.5) * s,
            [218, 212, 232],
        );

        let close_disabled = self.page == SetupPage::Installing;
        let close_fill = if close_disabled {
            [18, 18, 24, 160]
        } else {
            match (self.hovered, self.pressed) {
                (_, HitTarget::Close) => [170, 52, 68, 255],
                (HitTarget::Close, _) => [128, 40, 52, 255],
                _ => [20, 20, 28, 255],
            }
        };
        draw_rounded_fill(
            &mut pixmap,
            close_btn.x * s,
            close_btn.y * s,
            close_btn.w * s,
            close_btn.h * s,
            15.0 * s,
            close_fill,
        );
        let close_fg = if close_disabled { [90, 88, 102] } else { [242, 236, 248] };
        draw_text(
            &mut pixmap,
            &self.font_bold,
            "×",
            15.0 * s,
            (close_btn.x + 10.0) * s,
            (close_btn.y + 6.0) * s,
            close_fg,
        );

        // 4. Logo + Brand Header
        draw_rounded_fill(&mut pixmap, 32.0 * s, 54.0 * s, 72.0 * s, 72.0 * s, 22.0 * s, [22, 20, 32, 255]);
        draw_rounded_stroke(&mut pixmap, 32.0 * s, 54.0 * s, 72.0 * s, 72.0 * s, 22.0 * s, 1.2 * s, [240, 198, 116, 130]);
        if let Some(logo_pm) = tiny_skia::PixmapRef::from_bytes(&self.logo_rgba, self.logo_w, self.logo_h) {
            let icon_scale = (52.0 * s) / self.logo_w.max(1) as f32;
            pixmap.draw_pixmap(
                0,
                0,
                logo_pm,
                &PixmapPaint::default(),
                Transform::from_scale(icon_scale, icon_scale)
                    .post_translate(42.0 * s, 64.0 * s),
                None,
            );
        }

        draw_rounded_fill(&mut pixmap, 122.0 * s, 56.0 * s, 148.0 * s, 22.0 * s, 11.0 * s, [30, 25, 45, 255]);
        draw_text(
            &mut pixmap,
            &self.font_bold,
            &format!("RUST ENGINE · v{}", self.version),
            10.5 * s,
            133.0 * s,
            61.5 * s,
            [208, 188, 255],
        );
        draw_text(
            &mut pixmap,
            &self.font_bold,
            "Krypton Player Setup",
            25.0 * s,
            122.0 * s,
            84.0 * s,
            [248, 245, 255],
        );
        draw_text(
            &mut pixmap,
            &self.font_reg,
            "Pure-Black AMOLED · libmpv 4K HDR · Native TDLib Cloud · Sentry Telemetry",
            12.2 * s,
            122.0 * s,
            116.0 * s,
            [168, 162, 186],
        );

        // Info pill strip
        draw_rounded_fill(&mut pixmap, 32.0 * s, 148.0 * s, LOGICAL_W * s - 64.0 * s, 38.0 * s, 16.0 * s, [17, 17, 26, 255]);
        draw_rounded_stroke(&mut pixmap, 32.0 * s, 148.0 * s, LOGICAL_W * s - 64.0 * s, 38.0 * s, 16.0 * s, 1.0 * s, [40, 38, 56, 255]);
        draw_text(
            &mut pixmap,
            &self.font_reg,
            "Per-user x64 install (zero UAC) · Self-contained native binary · ~15x lighter RAM",
            12.0 * s,
            46.0 * s,
            160.5 * s,
            [212, 206, 228],
        );

        // 5. Page Body
        match self.page {
            SetupPage::Welcome => {
                draw_text(
                    &mut pixmap,
                    &self.font_bold,
                    "Install Location",
                    12.5 * s,
                    34.0 * s,
                    210.0 * s,
                    [208, 188, 255],
                );
                // Path container card
                draw_rounded_fill(
                    &mut pixmap,
                    32.0 * s,
                    236.0 * s,
                    (LOGICAL_W - 64.0) * s,
                    58.0 * s,
                    18.0 * s,
                    [17, 17, 25, 255],
                );
                let path_border = if self.focus_index == 0 {
                    [240, 198, 116, 220]
                } else {
                    [44, 42, 62, 255]
                };
                draw_rounded_stroke(
                    &mut pixmap,
                    32.0 * s,
                    236.0 * s,
                    (LOGICAL_W - 64.0) * s,
                    58.0 * s,
                    18.0 * s,
                    1.2 * s,
                    path_border,
                );
                let dir_display = truncate_middle(&self.install_dir.to_string_lossy(), 46);
                draw_text(
                    &mut pixmap,
                    &self.font_reg,
                    &dir_display,
                    13.0 * s,
                    46.0 * s,
                    258.5 * s,
                    [236, 232, 246],
                );

                // Browse pill button
                let browse_fill = match (self.hovered, self.pressed) {
                    (_, HitTarget::BrowseFolder) => [62, 54, 88, 255],
                    (HitTarget::BrowseFolder, _) => [48, 42, 70, 255],
                    _ => [36, 32, 52, 255],
                };
                draw_rounded_fill(
                    &mut pixmap,
                    browse_btn.x * s,
                    browse_btn.y * s,
                    browse_btn.w * s,
                    browse_btn.h * s,
                    18.0 * s,
                    browse_fill,
                );
                draw_text(
                    &mut pixmap,
                    &self.font_bold,
                    "Change",
                    12.5 * s,
                    (browse_btn.x + 22.0) * s,
                    (browse_btn.y + 10.5) * s,
                    [232, 222, 248],
                );

                // Toggle Switch Card
                let t_fill = if self.hovered == HitTarget::ToggleAssoc {
                    [22, 22, 32, 255]
                } else {
                    [16, 16, 24, 255]
                };
                let t_stroke = if self.focus_index == 1 {
                    [240, 198, 116, 220]
                } else {
                    [40, 38, 56, 255]
                };
                draw_rounded_fill(
                    &mut pixmap,
                    toggle_rect.x * s,
                    toggle_rect.y * s,
                    toggle_rect.w * s,
                    toggle_rect.h * s,
                    18.0 * s,
                    t_fill,
                );
                draw_rounded_stroke(
                    &mut pixmap,
                    toggle_rect.x * s,
                    toggle_rect.y * s,
                    toggle_rect.w * s,
                    toggle_rect.h * s,
                    18.0 * s,
                    1.1 * s,
                    t_stroke,
                );
                draw_text(
                    &mut pixmap,
                    &self.font_reg,
                    "Desktop shortcut & 33 media file associations (.mp4, .mkv, .flac, .srt...)",
                    12.5 * s,
                    48.0 * s,
                    327.0 * s,
                    [224, 220, 236],
                );

                // M3 Pill Switch graphic on right of toggle card
                let sw_x = LOGICAL_W - 86.0;
                let sw_y = 322.0;
                let (sw_bg, knob_x, knob_col) = if self.create_assoc {
                    ([208, 188, 255, 255], sw_x + 22.0, [24, 18, 40, 255])
                } else {
                    ([54, 52, 68, 255], sw_x + 4.0, [210, 206, 220, 255])
                };
                draw_rounded_fill(&mut pixmap, sw_x * s, sw_y * s, 42.0 * s, 24.0 * s, 12.0 * s, sw_bg);
                draw_rounded_fill(&mut pixmap, knob_x * s, (sw_y + 4.0) * s, 16.0 * s, 16.0 * s, 8.0 * s, knob_col);

                // Primary CTA Pill
                let cta_fill = match (self.hovered, self.pressed) {
                    (_, HitTarget::PrimaryCta) => [216, 174, 96, 255],
                    (HitTarget::PrimaryCta, _) => [246, 212, 140, 255],
                    _ => [240, 198, 116, 255],
                };
                draw_rounded_fill(
                    &mut pixmap,
                    cta_btn.x * s,
                    cta_btn.y * s,
                    cta_btn.w * s,
                    cta_btn.h * s,
                    24.0 * s,
                    cta_fill,
                );
                draw_text(
                    &mut pixmap,
                    &self.font_bold,
                    "Install Krypton Player",
                    14.5 * s,
                    (cta_btn.x + 200.0) * s,
                    (cta_btn.y + 15.5) * s,
                    [14, 12, 20],
                );
            }
            SetupPage::Installing => {
                let (frac, bytes_written, total_est, stage) = if let Some(ref w) = self.worker {
                    if let Ok(guard) = w.lock() {
                        (
                            guard.progress_frac,
                            guard.bytes_written,
                            guard.total_estimate.max(1),
                            guard.stage_label.clone(),
                        )
                    } else {
                        (0.1, 0, 1, "Installing...".to_string())
                    }
                } else {
                    (0.1, 0, 1, "Installing...".to_string())
                };

                draw_text(
                    &mut pixmap,
                    &self.font_bold,
                    "Installing Krypton Player...",
                    18.0 * s,
                    34.0 * s,
                    224.0 * s,
                    [246, 244, 255],
                );
                draw_text(
                    &mut pixmap,
                    &self.font_reg,
                    &truncate_end(&stage, 62),
                    13.0 * s,
                    34.0 * s,
                    258.0 * s,
                    [184, 178, 204],
                );

                // Track pill
                let bar_w = LOGICAL_W - 68.0;
                draw_rounded_fill(&mut pixmap, 34.0 * s, 294.0 * s, bar_w * s, 14.0 * s, 7.0 * s, [28, 26, 40, 255]);
                let fill_w = (bar_w * frac.clamp(0.03, 1.0)).max(14.0);
                draw_rounded_fill(&mut pixmap, 34.0 * s, 294.0 * s, fill_w * s, 14.0 * s, 7.0 * s, [240, 198, 116, 255]);

                let pct = (frac * 100.0).round() as u32;
                let mb_done = bytes_written as f64 / (1024.0 * 1024.0);
                let mb_est = total_est as f64 / (1024.0 * 1024.0);
                draw_text(
                    &mut pixmap,
                    &self.font_bold,
                    &format!("{pct}% · {mb_done:.1} / {mb_est:.1} MB extracted"),
                    12.5 * s,
                    34.0 * s,
                    320.0 * s,
                    [208, 188, 255],
                );
            }
            SetupPage::Complete => {
                draw_rounded_fill(&mut pixmap, 32.0 * s, 214.0 * s, (LOGICAL_W - 64.0) * s, 128.0 * s, 22.0 * s, [16, 28, 22, 255]);
                draw_rounded_stroke(&mut pixmap, 32.0 * s, 214.0 * s, (LOGICAL_W - 64.0) * s, 128.0 * s, 22.0 * s, 1.2 * s, [155, 227, 191, 130]);
                draw_text(
                    &mut pixmap,
                    &self.font_bold,
                    "Krypton Player is Ready!",
                    20.0 * s,
                    50.0 * s,
                    236.0 * s,
                    [155, 227, 191],
                );
                draw_text(
                    &mut pixmap,
                    &self.font_reg,
                    &format!("Installed cleanly in {}", truncate_middle(&self.install_dir.to_string_lossy(), 44)),
                    12.5 * s,
                    50.0 * s,
                    270.0 * s,
                    [216, 232, 224],
                );
                draw_text(
                    &mut pixmap,
                    &self.font_reg,
                    "GPU OpenGL libmpv + Sentry crash telemetry + Shortcuts registered.",
                    12.0 * s,
                    50.0 * s,
                    296.0 * s,
                    [166, 194, 180],
                );

                let cta_fill = match (self.hovered, self.pressed) {
                    (_, HitTarget::PrimaryCta) => [128, 206, 166, 255],
                    (HitTarget::PrimaryCta, _) => [174, 240, 206, 255],
                    _ => [155, 227, 191, 255],
                };
                draw_rounded_fill(
                    &mut pixmap,
                    cta_btn.x * s,
                    cta_btn.y * s,
                    cta_btn.w * s,
                    cta_btn.h * s,
                    24.0 * s,
                    cta_fill,
                );
                draw_text(
                    &mut pixmap,
                    &self.font_bold,
                    "Launch Krypton Player",
                    14.5 * s,
                    (cta_btn.x + 202.0) * s,
                    (cta_btn.y + 15.5) * s,
                    [10, 20, 14],
                );
            }
            SetupPage::Error => {
                draw_rounded_fill(&mut pixmap, 32.0 * s, 204.0 * s, (LOGICAL_W - 64.0) * s, 156.0 * s, 20.0 * s, [38, 18, 22, 255]);
                draw_rounded_stroke(&mut pixmap, 32.0 * s, 204.0 * s, (LOGICAL_W - 64.0) * s, 156.0 * s, 20.0 * s, 1.2 * s, [242, 132, 148, 170]);
                draw_text(
                    &mut pixmap,
                    &self.font_bold,
                    "Installation Failed",
                    17.0 * s,
                    48.0 * s,
                    222.0 * s,
                    [255, 182, 192],
                );
                // Multi-line wrapped error box so paths/reasons are never clipped silently
                for (idx, line) in wrap_lines(&self.error_message, 62).into_iter().take(5).enumerate() {
                    draw_text(
                        &mut pixmap,
                        &self.font_reg,
                        &line,
                        12.0 * s,
                        48.0 * s,
                        (254.0 + (idx as f32) * 18.0) * s,
                        [240, 214, 220],
                    );
                }

                let cta_fill = match (self.hovered, self.pressed) {
                    (_, HitTarget::PrimaryCta) => [216, 174, 96, 255],
                    (HitTarget::PrimaryCta, _) => [246, 212, 140, 255],
                    _ => [240, 198, 116, 255],
                };
                draw_rounded_fill(
                    &mut pixmap,
                    cta_btn.x * s,
                    cta_btn.y * s,
                    cta_btn.w * s,
                    cta_btn.h * s,
                    24.0 * s,
                    cta_fill,
                );
                draw_text(
                    &mut pixmap,
                    &self.font_bold,
                    "Retry",
                    14.5 * s,
                    (cta_btn.x + 244.0) * s,
                    (cta_btn.y + 15.5) * s,
                    [14, 12, 20],
                );
            }
        }

        // Convert premultiplied RGBA -> BGRA bytes for Win32 SetDIBitsToDevice
        let src = pixmap.data();
        self.bgra_scratch.resize(src.len(), 0);
        for (dst, px) in self.bgra_scratch.chunks_exact_mut(4).zip(src.chunks_exact(4)) {
            dst[0] = px[2];
            dst[1] = px[1];
            dst[2] = px[0];
            dst[3] = px[3];
        }
        (pw, ph, &self.bgra_scratch)
    }
}

fn rounded_rect_path(x: f32, y: f32, w: f32, h: f32, r: f32) -> Option<tiny_skia::Path> {
    let r = r.min(w * 0.5).min(h * 0.5);
    let mut pb = PathBuilder::new();
    pb.move_to(x + r, y);
    pb.line_to(x + w - r, y);
    pb.quad_to(x + w, y, x + w, y + r);
    pb.line_to(x + w, y + h - r);
    pb.quad_to(x + w, y + h, x + w - r, y + h);
    pb.line_to(x + r, y + h);
    pb.quad_to(x, y + h, x, y + h - r);
    pb.line_to(x, y + r);
    pb.quad_to(x, y, x + r, y);
    pb.close();
    pb.finish()
}

fn draw_rounded_fill(pixmap: &mut Pixmap, x: f32, y: f32, w: f32, h: f32, r: f32, rgba: [u8; 4]) {
    if let Some(path) = rounded_rect_path(x, y, w, h, r) {
        let mut paint = Paint::default();
        paint.set_color_rgba8(rgba[0], rgba[1], rgba[2], rgba[3]);
        paint.anti_alias = true;
        pixmap.fill_path(&path, &paint, FillRule::Winding, Transform::identity(), None);
    }
}

fn draw_rounded_stroke(
    pixmap: &mut Pixmap,
    x: f32,
    y: f32,
    w: f32,
    h: f32,
    r: f32,
    stroke_w: f32,
    rgba: [u8; 4],
) {
    if let Some(path) = rounded_rect_path(x, y, w, h, r) {
        let mut paint = Paint::default();
        paint.set_color_rgba8(rgba[0], rgba[1], rgba[2], rgba[3]);
        paint.anti_alias = true;
        let stroke = Stroke {
            width: stroke_w,
            line_cap: LineCap::Round,
            ..Stroke::default()
        };
        pixmap.stroke_path(&path, &paint, &stroke, Transform::identity(), None);
    }
}

fn draw_text(
    pixmap: &mut Pixmap,
    font: &Font,
    text: &str,
    px_size: f32,
    start_x: f32,
    top_y: f32,
    rgb: [u8; 3],
) {
    let pw = pixmap.width() as i32;
    let ph = pixmap.height() as i32;
    let data = pixmap.data_mut();
    let baseline_y = top_y + px_size * 0.85;
    let mut cursor_x = start_x;

    for ch in text.chars() {
        let (metrics, bitmap) = font.rasterize(ch, px_size);
        let gx0 = cursor_x.round() as i32 + metrics.xmin;
        let gy0 = baseline_y.round() as i32 - metrics.height as i32 - metrics.ymin;

        for row in 0..metrics.height {
            let py = gy0 + row as i32;
            if py < 0 || py >= ph {
                continue;
            }
            for col in 0..metrics.width {
                let px = gx0 + col as i32;
                if px < 0 || px >= pw {
                    continue;
                }
                let cov = bitmap[row * metrics.width + col];
                if cov == 0 {
                    continue;
                }
                let idx = ((py * pw + px) * 4) as usize;
                let a = cov as f32 / 255.0;
                let inv = 1.0 - a;
                data[idx] = (rgb[0] as f32 * a + data[idx] as f32 * inv).min(255.0) as u8;
                data[idx + 1] = (rgb[1] as f32 * a + data[idx + 1] as f32 * inv).min(255.0) as u8;
                data[idx + 2] = (rgb[2] as f32 * a + data[idx + 2] as f32 * inv).min(255.0) as u8;
                data[idx + 3] = 255;
            }
        }
        cursor_x += metrics.advance_width;
    }
}

fn truncate_end(s: &str, max_chars: usize) -> String {
    let count = s.chars().count();
    if count <= max_chars {
        s.to_string()
    } else {
        let mut out: String = s.chars().take(max_chars.saturating_sub(3)).collect();
        out.push_str("...");
        out
    }
}

fn truncate_middle(s: &str, max_chars: usize) -> String {
    let chars: Vec<char> = s.chars().collect();
    if chars.len() <= max_chars {
        return s.to_string();
    }
    let keep = max_chars.saturating_sub(3) / 2;
    let head: String = chars[..keep].iter().collect();
    let tail: String = chars[chars.len() - keep..].iter().collect();
    format!("{head}...{tail}")
}

fn wrap_lines(text: &str, max_cols: usize) -> Vec<String> {
    let mut lines = Vec::new();
    for para in text.lines() {
        let mut cur = String::new();
        for word in para.split_whitespace() {
            if cur.is_empty() {
                cur.push_str(word);
            } else if cur.len() + 1 + word.len() <= max_cols {
                cur.push(' ');
                cur.push_str(word);
            } else {
                lines.push(cur);
                cur = word.to_string();
            }
        }
        if !cur.is_empty() {
            lines.push(cur);
        }
    }
    if lines.is_empty() {
        lines.push("Unknown error.".to_string());
    }
    lines
}

#[cfg(windows)]
pub fn run_gui(version: String, initial_dir: PathBuf, default_assoc: bool) -> i32 {
    use std::ffi::c_void;
    use std::os::windows::ffi::OsStrExt;
    use windows_sys::Win32::Foundation::{HWND, LPARAM, LRESULT, POINT, RECT, WPARAM};
    use windows_sys::Win32::Graphics::Dwm::{
        DwmSetWindowAttribute, DWMWA_USE_IMMERSIVE_DARK_MODE, DWMWA_WINDOW_CORNER_PREFERENCE,
    };
    use windows_sys::Win32::Graphics::Gdi::{
        BeginPaint, EndPaint, GetMonitorInfoW, InvalidateRect, MonitorFromWindow, ScreenToClient,
        SetDIBitsToDevice, BITMAPINFO, BITMAPINFOHEADER, BI_RGB, DIB_RGB_COLORS, MONITORINFO,
        MONITOR_DEFAULTTONEAREST, PAINTSTRUCT,
    };
    use windows_sys::Win32::System::LibraryLoader::GetModuleHandleW;
    use windows_sys::Win32::UI::Controls::WM_MOUSELEAVE;
    use windows_sys::Win32::UI::HiDpi::{
        GetDpiForWindow, SetProcessDpiAwarenessContext, DPI_AWARENESS_CONTEXT_PER_MONITOR_AWARE_V2,
    };
    use windows_sys::Win32::UI::Input::KeyboardAndMouse::{
        ReleaseCapture, SetCapture, TrackMouseEvent, TME_LEAVE, TRACKMOUSEEVENT, VK_ESCAPE,
        VK_RETURN, VK_SPACE, VK_TAB,
    };
    use windows_sys::Win32::UI::WindowsAndMessaging::{
        CreateWindowExW, DefWindowProcW, DestroyWindow, DispatchMessageW, GetSystemMetrics,
        GetWindowLongPtrW, KillTimer, LoadCursorW, LoadImageW, MSG, PostQuitMessage,
        RegisterClassExW, SetCursor, SetTimer, SetWindowLongPtrW, SetWindowPos, ShowWindow,
        TranslateMessage, GetMessageW, CS_HREDRAW, CS_VREDRAW, GWLP_USERDATA, HTCAPTION,
        HTCLIENT, IDC_ARROW, IDC_HAND, IMAGE_ICON, LR_SHARED, SC_MINIMIZE, SM_CXICON,
        SM_CXSMICON, SM_CYICON, SM_CYSMICON, SWP_NOACTIVATE, SWP_NOZORDER, SW_SHOW,
        WM_CAPTURECHANGED, WM_CLOSE, WM_DESTROY, WM_DPICHANGED, WM_KEYDOWN, WM_LBUTTONDOWN,
        WM_LBUTTONUP, WM_MOUSEMOVE, WM_NCCREATE, WM_NCHITTEST, WM_PAINT, WM_SETCURSOR,
        WM_SYSCOMMAND, WM_TIMER, WNDCLASSEXW, WS_CLIPCHILDREN, WS_MINIMIZEBOX, WS_POPUP,
    };

    const TIMER_PROGRESS_ID: usize = 1;
    const DWMWCP_ROUND: i32 = 2;

    fn to_w(s: &str) -> Vec<u16> {
        std::ffi::OsStr::new(s).encode_wide().chain(Some(0)).collect()
    }

    fn center_on_monitor(hwnd: HWND, w: i32, h: i32) {
        unsafe {
            let mon = MonitorFromWindow(hwnd, MONITOR_DEFAULTTONEAREST);
            let mut mi: MONITORINFO = std::mem::zeroed();
            mi.cbSize = std::mem::size_of::<MONITORINFO>() as u32;
            if GetMonitorInfoW(mon, &mut mi) != 0 {
                let wr = mi.rcWork;
                let x = wr.left + ((wr.right - wr.left) - w) / 2;
                let y = wr.top + ((wr.bottom - wr.top) - h) / 2;
                SetWindowPos(hwnd, std::ptr::null_mut(), x, y, w, h, SWP_NOZORDER | SWP_NOACTIVATE);
            }
        }
    }

    unsafe fn state_mut<'a>(hwnd: HWND) -> Option<&'a mut SetupUiState> {
        let ptr = GetWindowLongPtrW(hwnd, GWLP_USERDATA) as *mut SetupUiState;
        if ptr.is_null() { None } else { Some(&mut *ptr) }
    }

    unsafe extern "system" fn wnd_proc(
        hwnd: HWND,
        msg: u32,
        wparam: WPARAM,
        lparam: LPARAM,
    ) -> LRESULT {
        match msg {
            WM_NCCREATE => {
                let cs = lparam as *const windows_sys::Win32::UI::WindowsAndMessaging::CREATESTRUCTW;
                if !cs.is_null() {
                    SetWindowLongPtrW(hwnd, GWLP_USERDATA, (*cs).lpCreateParams as isize);
                }
                1
            }
            WM_NCHITTEST => {
                let mut pt = POINT {
                    x: (lparam as i32 as i16) as i32,
                    y: ((lparam >> 16) as i32 as i16) as i32,
                };
                ScreenToClient(hwnd, &mut pt);
                if let Some(st) = state_mut(hwnd) {
                    let s = st.scale();
                    let lx = pt.x as f32 / s;
                    let ly = pt.y as f32 / s;
                    let target = st.hit_test(lx, ly);
                    if target != HitTarget::None {
                        return HTCLIENT as isize;
                    }
                    // Exclude disabled close button from caption dragging!
                    let (_, close_btn, _, _, _) = st.layout_rects();
                    if close_btn.contains(lx, ly) {
                        return HTCLIENT as isize;
                    }
                    if ly < 160.0 {
                        return HTCAPTION as isize;
                    }
                }
                HTCLIENT as isize
            }
            WM_MOUSEMOVE => {
                let x = (lparam as i32 as i16) as f32;
                let y = ((lparam >> 16) as i32 as i16) as f32;
                if let Some(st) = state_mut(hwnd) {
                    let s = st.scale();
                    let new_hover = st.hit_test(x / s, y / s);
                    if new_hover != st.hovered {
                        st.hovered = new_hover;
                        InvalidateRect(hwnd, std::ptr::null(), 0);
                    }
                }
                let mut tme = TRACKMOUSEEVENT {
                    cbSize: std::mem::size_of::<TRACKMOUSEEVENT>() as u32,
                    dwFlags: TME_LEAVE,
                    hwndTrack: hwnd,
                    dwHoverTime: 0,
                };
                TrackMouseEvent(&mut tme);
                0
            }
            WM_MOUSELEAVE => {
                if let Some(st) = state_mut(hwnd) {
                    if st.hovered != HitTarget::None {
                        st.hovered = HitTarget::None;
                        InvalidateRect(hwnd, std::ptr::null(), 0);
                    }
                }
                0
            }
            WM_SETCURSOR => {
                if let Some(st) = state_mut(hwnd) {
                    if st.hovered != HitTarget::None {
                        SetCursor(LoadCursorW(std::ptr::null_mut(), IDC_HAND));
                        return 1;
                    }
                }
                SetCursor(LoadCursorW(std::ptr::null_mut(), IDC_ARROW));
                DefWindowProcW(hwnd, msg, wparam, lparam)
            }
            WM_CAPTURECHANGED => {
                if let Some(st) = state_mut(hwnd) {
                    if st.pressed != HitTarget::None {
                        st.pressed = HitTarget::None;
                        InvalidateRect(hwnd, std::ptr::null(), 0);
                    }
                }
                0
            }
            WM_LBUTTONDOWN => {
                let x = (lparam as i32 as i16) as f32;
                let y = ((lparam >> 16) as i32 as i16) as f32;
                if let Some(st) = state_mut(hwnd) {
                    let s = st.scale();
                    st.pressed = st.hit_test(x / s, y / s);
                    if st.pressed != HitTarget::None {
                        SetCapture(hwnd);
                        InvalidateRect(hwnd, std::ptr::null(), 0);
                    }
                }
                0
            }
            WM_LBUTTONUP => {
                let was_captured = if let Some(st) = state_mut(hwnd) {
                    st.pressed != HitTarget::None
                } else {
                    false
                };
                if was_captured {
                    ReleaseCapture();
                }
                let x = (lparam as i32 as i16) as f32;
                let y = ((lparam >> 16) as i32 as i16) as f32;
                if let Some(st) = state_mut(hwnd) {
                    let s = st.scale();
                    let target = st.hit_test(x / s, y / s);
                    let match_target = if target == st.pressed { target } else { HitTarget::None };
                    st.pressed = HitTarget::None;
                    activate_target(hwnd, st, match_target);
                    InvalidateRect(hwnd, std::ptr::null(), 0);
                }
                0
            }
            WM_KEYDOWN => {
                if let Some(st) = state_mut(hwnd) {
                    let vk = wparam as u16;
                    if vk == VK_TAB && st.page == SetupPage::Welcome {
                        st.focus_index = (st.focus_index + 1) % 3;
                        InvalidateRect(hwnd, std::ptr::null(), 0);
                    } else if (vk == VK_RETURN || vk == VK_SPACE) && st.page != SetupPage::Installing {
                        let tgt = match st.page {
                            SetupPage::Welcome => match st.focus_index {
                                0 => HitTarget::BrowseFolder,
                                1 => HitTarget::ToggleAssoc,
                                _ => HitTarget::PrimaryCta,
                            },
                            SetupPage::Complete | SetupPage::Error => HitTarget::PrimaryCta,
                            SetupPage::Installing => HitTarget::None,
                        };
                        activate_target(hwnd, st, tgt);
                        InvalidateRect(hwnd, std::ptr::null(), 0);
                    } else if vk == VK_ESCAPE && st.page != SetupPage::Installing {
                        DestroyWindow(hwnd);
                    }
                }
                0
            }
            WM_TIMER => {
                if wparam == TIMER_PROGRESS_ID {
                    if let Some(st) = state_mut(hwnd) {
                        if st.poll_worker() {
                            InvalidateRect(hwnd, std::ptr::null(), 0);
                        }
                    }
                }
                0
            }
            WM_DPICHANGED => {
                let new_dpi = (wparam & 0xFFFF) as u32;
                if let Some(st) = state_mut(hwnd) {
                    st.dpi = new_dpi.max(96);
                    let suggested = lparam as *const RECT;
                    if !suggested.is_null() {
                        let s = st.scale();
                        let w = (LOGICAL_W * s).round() as i32;
                        let h = (LOGICAL_H * s).round() as i32;
                        SetWindowPos(
                            hwnd,
                            std::ptr::null_mut(),
                            (*suggested).left,
                            (*suggested).top,
                            w,
                            h,
                            SWP_NOZORDER | SWP_NOACTIVATE,
                        );
                    }
                    InvalidateRect(hwnd, std::ptr::null(), 0);
                }
                0
            }
            WM_PAINT => {
                let mut ps: PAINTSTRUCT = std::mem::zeroed();
                let hdc = BeginPaint(hwnd, &mut ps);
                if let Some(st) = state_mut(hwnd) {
                    let (bw, bh, bgra) = st.render_bgra();
                    let bmi = BITMAPINFO {
                        bmiHeader: BITMAPINFOHEADER {
                            biSize: std::mem::size_of::<BITMAPINFOHEADER>() as u32,
                            biWidth: bw as i32,
                            biHeight: -(bh as i32), // top-down DIB
                            biPlanes: 1,
                            biBitCount: 32,
                            biCompression: BI_RGB,
                            biSizeImage: 0,
                            biXPelsPerMeter: 0,
                            biYPelsPerMeter: 0,
                            biClrUsed: 0,
                            biClrImportant: 0,
                        },
                        bmiColors: [std::mem::zeroed(); 1],
                    };
                    SetDIBitsToDevice(
                        hdc,
                        0,
                        0,
                        bw,
                        bh,
                        0,
                        0,
                        0,
                        bh,
                        bgra.as_ptr() as *const c_void,
                        &bmi,
                        DIB_RGB_COLORS,
                    );
                }
                EndPaint(hwnd, &ps);
                0
            }
            WM_CLOSE => {
                if let Some(st) = state_mut(hwnd) {
                    if st.page == SetupPage::Installing {
                        return 0;
                    }
                }
                DestroyWindow(hwnd);
                0
            }
            WM_DESTROY => {
                KillTimer(hwnd, TIMER_PROGRESS_ID);
                PostQuitMessage(0);
                0
            }
            _ => DefWindowProcW(hwnd, msg, wparam, lparam),
        }
    }

    unsafe fn activate_target(hwnd: HWND, st: &mut SetupUiState, target: HitTarget) {
        match target {
            HitTarget::Minimize => {
                windows_sys::Win32::UI::WindowsAndMessaging::SendMessageW(
                    hwnd,
                    WM_SYSCOMMAND,
                    SC_MINIMIZE as usize,
                    0,
                );
            }
            HitTarget::Close => {
                if st.page != SetupPage::Installing {
                    DestroyWindow(hwnd);
                }
            }
            HitTarget::BrowseFolder => {
                let dlg = rfd::FileDialog::new()
                    .set_title("Choose Krypton Player Install Folder")
                    .set_directory(&st.install_dir);
                if let Some(picked) = dlg.pick_folder() {
                    st.install_dir = normalize_picked_folder(&picked);
                }
            }
            HitTarget::ToggleAssoc => {
                st.create_assoc = !st.create_assoc;
            }
            HitTarget::PrimaryCta => match st.page {
                SetupPage::Welcome | SetupPage::Error => {
                    st.start_install_worker();
                }
                SetupPage::Complete => {
                    match launch_installed_app(&st.install_dir) {
                        Ok(()) => {
                            DestroyWindow(hwnd);
                        }
                        Err(err) => {
                            sentry_setup::capture_setup_error("launch_installed_app", &err);
                            st.error_message = format!("Installed, but launch failed: {err:#}");
                            st.page = SetupPage::Error;
                        }
                    }
                }
                SetupPage::Installing => {}
            },
            HitTarget::None => {}
        }
    }

    unsafe {
        let _ = SetProcessDpiAwarenessContext(DPI_AWARENESS_CONTEXT_PER_MONITOR_AWARE_V2);
        let hinst = GetModuleHandleW(std::ptr::null());
        let cls_name = to_w("KryptonPlayerSetupWindow");

        let big_icon = LoadImageW(
            hinst,
            1usize as *const u16,
            IMAGE_ICON,
            GetSystemMetrics(SM_CXICON),
            GetSystemMetrics(SM_CYICON),
            LR_SHARED,
        );
        let sm_icon = LoadImageW(
            hinst,
            1usize as *const u16,
            IMAGE_ICON,
            GetSystemMetrics(SM_CXSMICON),
            GetSystemMetrics(SM_CYSMICON),
            LR_SHARED,
        );

        let wc = WNDCLASSEXW {
            cbSize: std::mem::size_of::<WNDCLASSEXW>() as u32,
            style: CS_HREDRAW | CS_VREDRAW,
            lpfnWndProc: Some(wnd_proc),
            cbClsExtra: 0,
            cbWndExtra: 0,
            hInstance: hinst,
            hIcon: big_icon,
            hCursor: LoadCursorW(std::ptr::null_mut(), IDC_ARROW),
            hbrBackground: std::ptr::null_mut(),
            lpszMenuName: std::ptr::null(),
            lpszClassName: cls_name.as_ptr(),
            hIconSm: sm_icon,
        };
        RegisterClassExW(&wc);

        let boxed_state = Box::new(SetupUiState::new(version, initial_dir, default_assoc));
        let raw_state = Box::into_raw(boxed_state);
        let title_w = to_w("Krypton Player Setup");

        let hwnd = CreateWindowExW(
            0,
            cls_name.as_ptr(),
            title_w.as_ptr(),
            WS_POPUP | WS_MINIMIZEBOX | WS_CLIPCHILDREN,
            100,
            100,
            LOGICAL_W as i32,
            LOGICAL_H as i32,
            std::ptr::null_mut(),
            std::ptr::null_mut(),
            hinst,
            raw_state as *const c_void,
        );

        if hwnd.is_null() {
            drop(Box::from_raw(raw_state));
            return 1;
        }

        let dark: i32 = 1;
        let _ = DwmSetWindowAttribute(
            hwnd,
            DWMWA_USE_IMMERSIVE_DARK_MODE as u32,
            &dark as *const i32 as *const c_void,
            4,
        );
        let corner: i32 = DWMWCP_ROUND;
        let _ = DwmSetWindowAttribute(
            hwnd,
            DWMWA_WINDOW_CORNER_PREFERENCE as u32,
            &corner as *const i32 as *const c_void,
            4,
        );

        let win_dpi = GetDpiForWindow(hwnd).max(96);
        let st_ref = &mut *raw_state;
        st_ref.dpi = win_dpi;
        let s = st_ref.scale();
        center_on_monitor(hwnd, (LOGICAL_W * s).round() as i32, (LOGICAL_H * s).round() as i32);

        SetTimer(hwnd, TIMER_PROGRESS_ID, 65, None);
        ShowWindow(hwnd, SW_SHOW);

        let mut msg: MSG = std::mem::zeroed();
        while GetMessageW(&mut msg, std::ptr::null_mut(), 0, 0) > 0 {
            TranslateMessage(&msg);
            DispatchMessageW(&msg);
        }

        drop(Box::from_raw(raw_state));
        msg.wParam as i32
    }
}

#[cfg(not(windows))]
pub fn run_gui(_version: String, _initial_dir: PathBuf, _default_assoc: bool) -> i32 {
    eprintln!("krypton-setup GUI is only supported on Windows targets.");
    1
}
