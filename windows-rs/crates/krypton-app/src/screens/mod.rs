pub mod explore;
pub mod home;
pub mod search;
pub mod settings;
pub mod telegram;

use eframe::egui::{self, CornerRadius, Pos2, Rect, RichText, Sense, Stroke, Vec2};
use krypton_core::ResolvedThemeColors;

use crate::state::KryptonAppState;
use crate::theme_ui::to_color32;

pub fn paint_remote_image(
    ui: &mut egui::Ui,
    url: &str,
    size: Vec2,
    radius: u8,
    placeholder_label: &str,
    state: &mut KryptonAppState,
    resolved: &ResolvedThemeColors,
) -> egui::Response {
    let (rect, resp) = ui.allocate_exact_size(size, Sense::click());
    let cr = CornerRadius::same(radius);
    ui.painter().rect_filled(
        rect,
        cr,
        to_color32(resolved.surface_container_high, 255),
    );

    if let Some(tex) = state.textures.get_or_fetch(
        url,
        &state.rt,
        state.net.http_client().clone(),
        &state.ev_tx,
        ui.ctx(),
    ) {
        let sized = egui::load::SizedTexture::new(tex.id(), tex.resolution_vec2());
        egui::Image::from_texture(sized)
            .maintain_aspect_ratio(false)
            .fit_to_exact_size(size)
            .corner_radius(cr)
            .paint_at(ui, rect);
    } else if !placeholder_label.is_empty() {
        ui.painter().text(
            rect.center(),
            egui::Align2::CENTER_CENTER,
            placeholder_label,
            egui::FontId::proportional(11.5),
            to_color32(resolved.on_surface_variant, 210),
        );
    }

    let stroke_col = if resp.hovered() {
        to_color32(resolved.primary, 200)
    } else {
        to_color32(resolved.outline, 75)
    };
    ui.painter()
        .rect_stroke(rect, cr, Stroke::new(1.0, stroke_col), egui::StrokeKind::Inside);

    resp
}

pub fn poster_card_title(ui: &mut egui::Ui, title: &str, width: f32, resolved: &ResolvedThemeColors) {
    ui.add_sized(
        [width, 32.0],
        egui::Label::new(
            RichText::new(title)
                .size(12.5)
                .strong()
                .color(to_color32(resolved.on_surface, 255)),
        )
        .truncate(),
    );
}

pub fn draw_bottom_gradient_scrim(ui: &egui::Ui, rect: Rect) {
    let bottom = Rect::from_min_max(
        Pos2::new(rect.left(), rect.center().y - 16.0),
        rect.max,
    );
    ui.painter().rect_filled(
        bottom,
        CornerRadius::ZERO,
        egui::Color32::from_rgba_unmultiplied(8, 10, 14, 175),
    );
}
