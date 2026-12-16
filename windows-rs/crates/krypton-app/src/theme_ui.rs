use eframe::egui;
use eframe::egui::epaint::text::{FontData, FontDefinitions};
use eframe::egui::{Color32, CornerRadius, FontFamily, Frame, Margin, Stroke, Visuals};
use krypton_core::{resolve_theme, ApplicationPreferences, ResolvedThemeColors, RgbColor};
use std::sync::Arc;

static INTER_REGULAR: &[u8] = include_bytes!("../../../assets/fonts/inter_regular.otf");
static INTER_MEDIUM: &[u8] = include_bytes!("../../../assets/fonts/inter_medium.otf");
static INTER_SEMIBOLD: &[u8] = include_bytes!("../../../assets/fonts/inter_semibold.otf");

pub fn to_color32(c: RgbColor, alpha: u8) -> Color32 {
    Color32::from_rgba_unmultiplied(c.r, c.g, c.b, alpha)
}

pub fn install_fonts(ctx: &egui::Context, use_system_font: bool) {
    let mut defs = FontDefinitions::default();
    if !use_system_font {
        defs.font_data.insert(
            "Inter-Regular".to_owned(),
            Arc::new(FontData::from_static(INTER_REGULAR)),
        );
        defs.font_data.insert(
            "Inter-Medium".to_owned(),
            Arc::new(FontData::from_static(INTER_MEDIUM)),
        );
        defs.font_data.insert(
            "Inter-SemiBold".to_owned(),
            Arc::new(FontData::from_static(INTER_SEMIBOLD)),
        );
        if let Some(prop) = defs.families.get_mut(&FontFamily::Proportional) {
            prop.insert(0, "Inter-Medium".to_owned());
            prop.insert(1, "Inter-Regular".to_owned());
            prop.insert(2, "Inter-SemiBold".to_owned());
        }
    }
    ctx.set_fonts(defs);
}

pub fn apply_theme_visuals(ctx: &egui::Context, prefs: &ApplicationPreferences) -> ResolvedThemeColors {
    let resolved = resolve_theme(
        &prefs.custom_theme_value,
        prefs.pure_black,
        prefs.use_high_contrast_dark_theme,
    );
    let mut visuals = Visuals::dark();

    let bg = to_color32(resolved.background, 255);
    let surf_low = to_color32(resolved.surface_container_low, 255);
    let surf = to_color32(resolved.surface, 255);
    let surf_high = to_color32(resolved.surface_container_high, 255);
    let primary = to_color32(resolved.primary, 255);
    let secondary = to_color32(resolved.secondary, 255);
    let on_surf = to_color32(resolved.on_surface, 255);
    let muted = to_color32(resolved.on_surface_variant, 255);
    let outline = to_color32(resolved.outline, 130);

    visuals.panel_fill = bg;
    visuals.window_fill = surf;
    visuals.extreme_bg_color = bg;
    visuals.faint_bg_color = surf_low;
    visuals.code.bg_color = surf_low;
    visuals.override_text_color = Some(on_surf);
    visuals.hyperlink_color = secondary;
    visuals.selection.bg_fill = to_color32(resolved.primary, 85);
    visuals.selection.stroke = Stroke::new(1.0, primary);
    visuals.window_corner_radius = CornerRadius::same(22);
    visuals.menu_corner_radius = CornerRadius::same(16);
    visuals.window_stroke = Stroke::new(1.0, outline);

    visuals.widgets.noninteractive.bg_fill = surf_low;
    visuals.widgets.noninteractive.weak_bg_fill = surf_low;
    visuals.widgets.noninteractive.fg_stroke = Stroke::new(1.0, muted);
    visuals.widgets.noninteractive.bg_stroke = Stroke::new(1.0, outline);
    visuals.widgets.noninteractive.corner_radius = CornerRadius::same(14);

    visuals.widgets.inactive.bg_fill = surf;
    visuals.widgets.inactive.weak_bg_fill = surf;
    visuals.widgets.inactive.fg_stroke = Stroke::new(1.0, on_surf);
    visuals.widgets.inactive.bg_stroke = Stroke::new(1.0, outline);
    visuals.widgets.inactive.corner_radius = CornerRadius::same(14);

    visuals.widgets.hovered.bg_fill = surf_high;
    visuals.widgets.hovered.weak_bg_fill = surf_high;
    visuals.widgets.hovered.fg_stroke = Stroke::new(1.0, on_surf);
    visuals.widgets.hovered.bg_stroke = Stroke::new(1.2, primary);
    visuals.widgets.hovered.corner_radius = CornerRadius::same(14);

    visuals.widgets.active.bg_fill = to_color32(resolved.primary, 55);
    visuals.widgets.active.weak_bg_fill = to_color32(resolved.primary, 55);
    visuals.widgets.active.fg_stroke = Stroke::new(1.2, primary);
    visuals.widgets.active.bg_stroke = Stroke::new(1.5, primary);
    visuals.widgets.active.corner_radius = CornerRadius::same(14);

    ctx.set_visuals(visuals);
    resolved
}

pub fn m3_card_frame(resolved: &ResolvedThemeColors) -> Frame {
    Frame::new()
        .fill(to_color32(resolved.surface, 238))
        .stroke(Stroke::new(1.0, to_color32(resolved.outline, 90)))
        .corner_radius(CornerRadius::same(20))
        .inner_margin(Margin::same(14))
}

pub fn m3_glass_frame(resolved: &ResolvedThemeColors, alpha: f32) -> Frame {
    let a = (alpha.clamp(0.2, 0.96) * 255.0).round() as u8;
    Frame::new()
        .fill(to_color32(resolved.surface_container_low, a))
        .stroke(Stroke::new(1.1, to_color32(resolved.primary, 75)))
        .corner_radius(CornerRadius::same(24))
        .inner_margin(Margin::symmetric(16, 12))
}

pub fn accent_pill_button(
    ui: &mut egui::Ui,
    label: &str,
    resolved: &ResolvedThemeColors,
) -> egui::Response {
    let btn = egui::Button::new(
        egui::RichText::new(label)
            .color(to_color32(resolved.on_primary, 255))
            .strong(),
    )
    .fill(to_color32(resolved.primary, 255))
    .corner_radius(CornerRadius::same(99));
    ui.add(btn)
}

pub fn tonal_pill_button(
    ui: &mut egui::Ui,
    label: &str,
    active: bool,
    resolved: &ResolvedThemeColors,
) -> egui::Response {
    let (fill, text_col, stroke) = if active {
        (
            to_color32(resolved.primary, 48),
            to_color32(resolved.primary, 255),
            Stroke::new(1.1, to_color32(resolved.primary, 150)),
        )
    } else {
        (
            to_color32(resolved.surface_container_high, 220),
            to_color32(resolved.on_surface, 255),
            Stroke::new(1.0, to_color32(resolved.outline, 80)),
        )
    };
    let btn = egui::Button::new(egui::RichText::new(label).color(text_col))
        .fill(fill)
        .stroke(stroke)
        .corner_radius(CornerRadius::same(99));
    ui.add(btn)
}

pub fn badge_chip(ui: &mut egui::Ui, text: &str, color: Color32, fill: Color32) {
    Frame::new()
        .fill(fill)
        .stroke(Stroke::new(0.8, Color32::from_rgba_unmultiplied(color.r(), color.g(), color.b(), 80)))
        .corner_radius(CornerRadius::same(99))
        .inner_margin(Margin::symmetric(8, 3))
        .show(ui, |ui| {
            ui.label(egui::RichText::new(text).size(11.0).color(color).strong());
        });
}

pub fn format_duration_secs(sec: f64) -> String {
    if !sec.is_finite() || sec <= 0.0 {
        return "0:00".to_string();
    }
    let total = sec.round() as u64;
    let h = total / 3600;
    let m = (total % 3600) / 60;
    let s = total % 60;
    if h > 0 {
        format!("{h}:{m:02}:{s:02}")
    } else {
        format!("{m}:{s:02}")
    }
}

pub fn format_duration_ms(ms: i64) -> String {
    if ms <= 0 {
        return "0:00".to_string();
    }
    format_duration_secs(ms as f64 / 1000.0)
}

pub fn key_name_from_egui(key: egui::Key) -> &'static str {
    match key {
        egui::Key::Space => "Space",
        egui::Key::ArrowLeft => "Left",
        egui::Key::ArrowRight => "Right",
        egui::Key::ArrowUp => "Up",
        egui::Key::ArrowDown => "Down",
        egui::Key::Escape => "Escape",
        egui::Key::Enter => "Enter",
        egui::Key::Tab => "Tab",
        egui::Key::Backspace => "Backspace",
        egui::Key::OpenBracket => "[",
        egui::Key::CloseBracket => "]",
        egui::Key::Period => ".",
        egui::Key::Comma => ",",
        egui::Key::Equals => "=",
        egui::Key::Minus => "-",
        egui::Key::Plus => "+",
        other => other.name(),
    }
}
