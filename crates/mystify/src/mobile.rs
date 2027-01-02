//! Spotify-mobile-inspired layout for Android phones and narrow touch screens.
//! Reuses all existing pages, state, themes, audio controls, and overlays from `Desk`
//! while replacing the desktop sidebar rail and floating bar with a full-width mobile
//! top bar, floating Liquid Glass mini-player, floating Liquid Glass bottom navigation
//! dock, full-screen Now Playing view with Liquid Glass controls, and animated bottom
//! sheets for Queue, Lyrics, and Devices.

use super::*;
use crate::menus::Menu;
use crate::shell::SLIDE;
use rust_glass::theme::Surface;
use std::hash::Hash;

const TOP_H: f32 = 54.;
const MINI_H: f32 = 60.;
const NAV_H: f32 = 58.;
const FLOAT_GAP: f32 = 8.;
const SIDE_PAD: f32 = 14.;
const NAV_BOTTOM_PAD: f32 = 4.;
const TAB_TRANSITION_SECS: f64 = 0.24;

#[derive(Clone, Copy, PartialEq, Eq)]
enum MobileTab {
    Home,
    Search,
    Library,
}

impl MobileTab {
    fn index(self) -> usize {
        match self {
            MobileTab::Home => 0,
            MobileTab::Search => 1,
            MobileTab::Library => 2,
        }
    }
}

#[derive(Clone, Copy, Default)]
struct TabAnim {
    initialized: bool,
    last: u8,
    dir: f32,
    at: f64,
}

fn current_tab(route: &Route) -> MobileTab {
    match route {
        Route::Search(_) => MobileTab::Search,
        Route::Library(_) | Route::Files | Route::LikedBy(_) => MobileTab::Library,
        _ => MobileTab::Home,
    }
}

fn safe_insets(ctx: &Context) -> (f32, f32, f32, f32) {
    #[cfg(target_os = "android")]
    {
        let (t, b, l, r) = crate::android::safe_insets(ctx.pixels_per_point);
        (t.max(6.), b.max(6.), l, r)
    }
    #[cfg(not(target_os = "android"))]
    {
        let _ = ctx;
        (8., 8., 0., 0.)
    }
}

fn track_liked(likes: &HashSet<String>, track: &Track) -> bool {
    likes.contains(&track.uri)
}

fn mini_glass_tint(cover: Option<Color>) -> Color {
    let base = if css::light() {
        css::active().panel.unwrap_or(Color::hex(0xf8f7fc))
    } else {
        css::active().bg_top.unwrap_or(Color::hex(0x100f18))
    };
    let blended = match cover {
        Some(c) => base.lerp(c, if css::light() { 0.18 } else { 0.30 }),
        None => base,
    };
    blended.fade(if css::light() { 0.56 } else { 0.44 })
}

fn nav_glass_tint() -> Color {
    if css::light() {
        Color::hex(0xfafafe).fade(0.58)
    } else {
        css::active()
            .bg_bottom
            .unwrap_or(Color::hex(0x0c0b14))
            .fade(0.48)
    }
}

fn library_glass_tint() -> Color {
    if css::light() {
        Color::hex(0xf8f7fc).fade(0.58)
    } else {
        css::active()
            .bg_top
            .unwrap_or(Color::hex(0x0d0c16))
            .fade(0.46)
    }
}

fn sheet_glass_tint() -> Color {
    if css::light() {
        Color::hex(0xf8f7fc).fade(0.72)
    } else {
        css::active()
            .bg_top
            .unwrap_or(Color::hex(0x100e1c))
            .fade(0.58)
    }
}

/// Paints a real `rust-glass` Liquid Glass element with explicit dark/light calibration
/// (avoiding uncalibrated bright-gray fills in dark mode) and a delicate hairline rim.
fn draw_liquid_glass(
    ui: &mut Ui,
    id: Id,
    area: Rect,
    corner: Corner,
    base_mat: Material,
    tint: Option<Color>,
    shadow_boost: f32,
) -> f32 {
    let mut mat = base_mat;
    mat.tint = tint;
    let mut g = Glass::new(area, corner, mat);
    ui.ctx.prepare_glass(id, &mut g, false);
    g.darkness = if css::light() { 0.0 } else { 1.0 };
    if shadow_boost > 0. {
        g.shadow_boost = g.shadow_boost.max(shadow_boost);
    }
    ui.painter().glass(&g);
    let rim = if css::light() {
        Color::white(0.45)
    } else {
        Color::white(0.14)
    };
    ui.painter().stroke(area, corner, 0.7, rim);
    g.darkness
}

/// Interactive circular/pill Liquid Glass button matching `TabBar`'s tactile press-and-hold feel:
/// springs larger under the finger, tracks pointer position for a radial specular glow,
/// boosts glass brightness, and brightens the refractive rim.
fn draw_interactive_glass_button(
    ui: &mut Ui,
    id: Id,
    area: Rect,
    corner: Corner,
    base_mat: Material,
    tint: Option<Color>,
    shadow_boost: f32,
) -> (Response, Rect, f32, f32) {
    let r = ui.interact(id, area, Sense::Click);
    let press = ui
        .ctx
        .animate_bool(id.with("press"), r.held, Tuning::new(0.30, 0.74))
        .clamp(0., 1.25);
    let swell = if ui.ctx.theme.reduce_motion {
        1.0
    } else {
        1.0 + 0.085 * press
    };
    let draw_area = if press > 0.001 && !ui.ctx.theme.reduce_motion {
        area.scale_from_center(swell, swell)
    } else {
        area
    };
    let glow = ui.ctx.animate(
        id.with("glow"),
        r.held as u32 as f32,
        if r.held {
            Tuning::new(0.16, 1.0)
        } else {
            Tuning::new(0.45, 1.0)
        },
    );
    let center = draw_area.center();
    let mut glow_off: Vec2 = ui.ctx.get(id.with("glow-at"));
    if r.held {
        if let Some(p) = r.pointer {
            glow_off = vec2(
                p.x.clamp(draw_area.min.x, draw_area.max.x),
                p.y.clamp(draw_area.min.y, draw_area.max.y),
            ) - center;
            ui.ctx.set(id.with("glow-at"), glow_off);
        }
    }
    let glow_at = center + glow_off;

    let mut mat = base_mat;
    mat.tint = tint;
    let mut g = Glass::new(draw_area, corner, mat);
    ui.ctx.prepare_glass(id.with("glass"), &mut g, true);
    g.darkness = if css::light() { 0.0 } else { 1.0 };
    if shadow_boost > 0. {
        g.shadow_boost = g.shadow_boost.max(shadow_boost + 0.16 * press.clamp(0., 1.));
    }
    let glow_strength = glow * if css::light() { 0.58 } else { 0.34 };
    g = g.glow(glow_at, glow_strength);
    g.brightness = 0.07 * press.clamp(0., 1.);
    ui.painter().glass(&g);

    let p01 = press.clamp(0., 1.);
    let rim = if css::light() {
        Color::white(0.48 + 0.32 * p01)
    } else {
        Color::white(0.16 + 0.30 * p01)
    };
    ui.painter().stroke(draw_area, corner, 0.75 + 0.45 * p01, rim);
    (r, draw_area, g.darkness, p01)
}

fn label_left(ui: &mut Ui, a: Rect, text: &str, size: f32, weight: Weight, color: Color) {
    if text.is_empty() || a.width() < 4. {
        return;
    }
    let style = TextStyle::new(size).weight(weight);
    let s = text.lines().next().unwrap_or("");
    let short = fitted(ui, s, &style, a.width());
    let l = ui.layout_text(short.as_ref().map_or(s, |t| t.as_str()), &style);
    let y = (a.center().y - l.size.y * 0.5).round();
    ui.painter().text(vec2(a.left().round(), y), &l, color);
}

fn mobile_sort_label(sort: LibrarySort) -> &'static str {
    LibrarySort::ALL
        .iter()
        .find(|(s, _)| *s == sort)
        .map_or("Recents", |(_, l)| *l)
}

fn mobile_icon_button(
    ui: &mut Ui,
    key: impl Hash,
    area: Rect,
    icon: Icon,
    icon_size: f32,
    color: Color,
    label: &str,
) -> bool {
    let id = ui.make_id(key);
    let r = ui.interact(id, area, Sense::Click);
    let press = ui
        .ctx
        .animate_bool(id.with("press"), r.held, Tuning::PRESS)
        .clamp(0., 1.);
    let hover = ui
        .ctx
        .animate_bool(id.with("hover"), r.hovered, Tuning::SNAP)
        .clamp(0., 1.);
    let bubble_a = (0.14 * press + 0.08 * hover * (1. - press)).clamp(0., 1.);
    if bubble_a > 0.005 {
        let d = area.width().min(area.height()) * (0.88 + 0.06 * press);
        let bubble = Rect::from_center_size(area.center(), vec2(d, d));
        ui.painter().fill(bubble, Corner::Capsule, tone(bubble_a));
    }
    let scale = if ui.ctx.theme.reduce_motion {
        1.
    } else {
        1. - 0.14 * press
    };
    ui.painter().icon(area.center(), icon_size * scale, icon, color);
    if let Some(n) = ui.access(id, rust_glass::accessibility::Role::Button, area) {
        n.label(label);
    }
    r.clicked()
}

fn route_title(route: &Route) -> &'static str {
    match route {
        Route::Home(_) => tr("Home"),
        Route::Search(_) => tr("Search"),
        Route::Library(u) if u.is_empty() => tr("Your Library"),
        Route::Releases => tr("What’s New"),
        Route::Files => tr("Local Files"),
        Route::Listening => tr("Listening history"),
        Route::Discover => tr("Quick discover"),
        Route::Settings => tr("Settings"),
        Route::Extensions(_) => tr("Extensions"),
        Route::Profile => tr("Profile"),
        Route::Recents(_) => tr("Recently played"),
        Route::LikedBy(_) => tr("Liked Songs"),
        Route::Lyrics(_) => tr("Lyrics"),
        _ => "",
    }
}

/// Computes fade + directional slide entrance when switching between bottom tabs.
fn tab_entrance(ctx: &mut Context, tab: MobileTab) -> (f32, f32) {
    let key = Id::new("mobile-tab-anim");
    let mut anim: TabAnim = ctx.get(key);
    let idx = tab.index() as u8;
    if !anim.initialized {
        anim = TabAnim {
            initialized: true,
            last: idx,
            dir: 1.,
            at: ctx.time - 1.,
        };
        ctx.set(key, anim);
    } else if anim.last != idx {
        anim.dir = if idx >= anim.last { 1. } else { -1. };
        anim.last = idx;
        anim.at = ctx.time;
        ctx.set(key, anim);
    }
    if ctx.theme.reduce_motion {
        return (1., 0.);
    }
    let raw = ((ctx.time - anim.at) / TAB_TRANSITION_SECS).clamp(0., 1.) as f32;
    if raw < 1. {
        ctx.request_repaint();
    }
    let ease = 1. - (1. - raw).powi(3);
    let alpha = 0.35 + 0.65 * ease;
    let slide = (1. - ease) * 18. * anim.dir;
    (alpha, slide)
}

impl Desk {
    /// Full Spotify-mobile-inspired layout for Android.
    pub fn mobile_layout(&mut self, ctx: &mut Context) {
        #[cfg(target_os = "android")]
        {
            if let Some(waker) = ctx.waker() {
                crate::android::set_ui_waker(waker);
            }
            let can_back = self.v.menu.is_some()
                || self.v.save_menu.is_some()
                || self.v.credits.is_some()
                || self.v.pane != Pane::None
                || self.v.expanded
                || self.v.library_search
                || !self.v.past.is_empty()
                || !matches!(self.route, Route::Home(_));
            crate::android::set_can_go_back(can_back);
            if crate::android::take_back_pressed() {
                if self.v.save_menu.is_some() {
                    self.v.save_menu = None;
                } else if let Some(m) = self.v.credits.as_mut() {
                    if m.closing.is_none() {
                        m.closing = Some(ctx.time);
                    }
                } else if self.v.menu.is_some() {
                    self.v.menu = None;
                } else if self.v.pane != Pane::None {
                    self.v.pane = Pane::None;
                } else if self.v.expanded && self.v.stage.mode == 1 {
                    self.v.stage.mode = 0;
                } else if self.v.expanded {
                    self.close_stage();
                } else if self.v.library_search {
                    self.search_library(ctx, false);
                } else if !self.v.past.is_empty() {
                    self.history_back();
                } else if !matches!(self.route, Route::Home(_)) {
                    self.go(Route::home());
                }
                ctx.request_repaint();
            }
        }
        let s = ctx.screen;
        let (safe_top, safe_bottom, safe_left, safe_right) = safe_insets(ctx);
        let avail = rect(
            s.left() + safe_left,
            s.top() + safe_top,
            (s.width() - safe_left - safe_right).max(200.),
            (s.height() - safe_top - safe_bottom).max(240.),
        );

        let active_tab = current_tab(&self.route);
        let (tab_alpha, tab_slide) = tab_entrance(ctx, active_tab);
        let expand = ctx
            .animate_bool(Id::new("mobile-expand"), self.v.expanded, SLIDE)
            .clamp(0., 1.);

        // Keep `rail` off on mobile so Library search filtering and view modes stay active.
        self.v.rail = false;
        if self.v.pane != Pane::None {
            self.v.last_pane = self.v.pane;
        }

        let in_settings = matches!(self.route, Route::Settings);
        let total_w = (avail.width() - SIDE_PAD * 2.).max(180.);
        let profile_size = NAV_H;
        let nav_gap = 10.;
        let nav_rect = rect(
            avail.left() + SIDE_PAD,
            avail.bottom() - NAV_BOTTOM_PAD - NAV_H,
            (total_w - profile_size - nav_gap).max(150.),
            NAV_H,
        );
        let profile_rect = rect(
            nav_rect.right() + nav_gap,
            nav_rect.top(),
            profile_size,
            profile_size,
        );
        let mini_y = if in_settings {
            avail.bottom() - NAV_BOTTOM_PAD - MINI_H
        } else {
            nav_rect.top() - FLOAT_GAP - MINI_H
        };
        let mini_rect = rect(
            avail.left() + SIDE_PAD,
            mini_y,
            total_w,
            MINI_H,
        );
        // Bottom inset cleanly clears floating mini-player (+ floating navbar when shown) + gesture gap.
        let bottom_chrome = (avail.bottom() - mini_rect.top()).max(MINI_H) + 12.;
        #[cfg(target_os = "android")]
        {
            let toast_inset = if expand > 0.5 {
                safe_bottom + 82.
            } else {
                (s.bottom() - mini_rect.top()).max(MINI_H) + 14.
            };
            rust_glass::set_android_toast_bottom_inset(toast_inset);
        }

        let body_area = rect(
            avail.left(),
            avail.top() + TOP_H,
            avail.width(),
            (avail.height() - TOP_H).max(120.),
        );

        // Main page / mobile-native library content.
        if expand < 0.99 {
            if matches!(self.route, Route::Library(_)) {
                let lib_area = rect(
                    body_area.left(),
                    body_area.top() + tab_slide.abs() * 0.2,
                    body_area.width(),
                    (mini_rect.top() - 6. - body_area.top()).max(120.),
                );
                self.mobile_library(ctx, lib_area, tab_alpha);
            } else {
                // Keep 2pt outer inset so pages.rs mobile padding (12pt) totals 14pt cleanly.
                let content_area = rect(
                    body_area.left() + 2.,
                    body_area.top(),
                    (body_area.width() - 4.).max(120.),
                    body_area.height(),
                );
                let search_extra = if matches!(self.route, Route::Search(ref q) if !q.is_empty()) {
                    4.
                } else {
                    0.
                };
                self.content(
                    ctx,
                    content_area,
                    1.0,
                    (search_extra, bottom_chrome + 12.),
                    (12., 34.),
                    tab_alpha,
                    tab_slide,
                );
            }

            // Subtle bottom scrim behind floating Liquid Glass pills & Android gesture bar.
            {
                let scrim_h = (s.bottom() - mini_rect.top() + 24.).max(96.);
                let scrim_rect = rect(s.left(), s.bottom() - scrim_h, s.width(), scrim_h);
                let scrim_layer = ctx.layer(Id::new("mobile-bottom-scrim"), Order::Bar);
                let mut ui = Ui::new(ctx, scrim_layer, Id::new("mobile-bottom-scrim"), scrim_rect);
                let top_c = Color::TRANSPARENT;
                let bot_c = if css::light() {
                    Color::hex(0xf4f3f8).fade(0.55)
                } else {
                    Color::black(0.46)
                };
                ui.painter().gradient(scrim_rect, 0., top_c, bot_c, vec2(0., 1.));
            }

            // Top bar (padded below status bar & camera cutout).
            let top_rect = rect(avail.left(), avail.top(), avail.width(), TOP_H);
            self.mobile_top_bar(ctx, top_rect);

            // Floating Liquid Glass mini-player & (outside Settings) bottom nav dock + profile button.
            self.mobile_mini_player(ctx, mini_rect);
            if !in_settings {
                self.mobile_bottom_nav(ctx, nav_rect, expand);
                self.mobile_profile_button(ctx, profile_rect);
            }
        }

        // Anchor Sort/View menu right-aligned inside mobile screen when Library sort is tapped.
        let saved_edge = self.v.library_edge;
        self.v.library_edge = rect(avail.right() - 216., 0., 0., 0.);
        self.library_menu(ctx);
        self.v.library_edge = saved_edge;

        // Full-screen Now Playing view on `Order::Window` so it always covers main chrome.
        if expand > 0.01 {
            if expand < 0.99 {
                let dim_layer = ctx.layer(Id::new("mobile-np-dim"), Order::Window);
                let mut ui = Ui::new(ctx, dim_layer, Id::new("mobile-np-dim"), s);
                ui.painter().fill(s, 0., Color::black(0.42 * expand));
            }
            let y_off = (1. - expand) * s.height();
            let stage_area = rect(s.left(), s.top() + y_off, s.width(), s.height());
            self.mobile_now_playing(
                ctx,
                stage_area,
                (safe_top, safe_bottom, safe_left, safe_right),
                0.6 + 0.4 * expand,
            );
        }

        // Animated slide-up bottom sheet on `Order::Modal` so it always sits above Now Playing.
        self.mobile_pane_sheet(ctx, avail, safe_bottom);
    }

    /// Clean edge-to-edge mobile Library UI (no desktop sidebar card border, no
    /// duplicate search button) supporting both root Library and individual folders.
    fn mobile_library(&mut self, ctx: &mut Context, area: Rect, alpha: f32) {
        let route_now = self.route.clone();
        let in_folder = matches!(route_now, Route::Library(ref u) if !u.is_empty());

        let layer = ctx.layer(Id::new("mobile-library"), Order::Content);
        let mut ui = Ui::new(ctx, layer, Id::new("mobile-library"), area);
        ui.opacity = alpha;

        let inner_x = area.left() + SIDE_PAD;
        let inner_w = (area.width() - SIDE_PAD * 2.).max(140.);
        let mut y = area.top() + 8.;

        if !in_folder {
            // Filter chips right under the top bar (Spotify mobile style).
            let kinds_h = self.kinds(&mut ui, rect(inner_x, y, inner_w, 30.));
            y += kinds_h + 6.;

            // Optional inline search field toggled from the top bar Search icon.
            if self.v.library_search {
                let field_w = (inner_w - 38.).max(100.);
                self.library_field(&mut ui, rect(inner_x, y, field_w, 36.));
                let close_btn = Rect::from_center_size(vec2(inner_x + inner_w - 16., y + 18.), vec2(32., 32.));
                if mobile_icon_button(
                    &mut ui,
                    "mobile-lib-filter-close",
                    close_btn,
                    Icon::Close,
                    16.,
                    muted_color(),
                    tr("Close"),
                ) {
                    self.search_library(ui.ctx, false);
                }
                y += 42.;
            }

            // Slim sort / view / create row (no duplicate search icon).
            let bar = rect(inner_x, y, inner_w, 34.);
            let sort_label = tr(mobile_sort_label(self.extra.library_sort));
            let sort_pill_w = (ui.ctx.measure(sort_label, 12.5, Weight::Semibold).x + 30.)
                .min((bar.width() - 96.).max(72.));
            let sort_hit = rect(bar.left(), bar.center().y - 16., sort_pill_w, 32.);
            let sp_id = ui.make_id("mobile-lib-sort-pill");
            let sp_r = ui.interact(sp_id, sort_hit, Sense::Click);
            ui.painter()
                .icon(vec2(sort_hit.left() + 8., sort_hit.center().y), 14., Icon::Sort, muted_color());
            label_left(
                &mut ui,
                rect(sort_hit.left() + 22., sort_hit.top(), (sort_hit.width() - 24.).max(20.), sort_hit.height()),
                sort_label,
                13.,
                Weight::Semibold,
                text_color(),
            );
            if sp_r.clicked() {
                self.v.library_sort = sort_hit;
                ui.ctx.toggle_popup(Self::sort_id());
            }

            let mut rx = bar.right();
            let create_btn = Rect::from_center_size(vec2(rx - 17., bar.center().y), vec2(34., 34.));
            if mobile_icon_button(
                &mut ui,
                "mobile-lib-create",
                create_btn,
                Icon::Plus,
                20.,
                text_color(),
                tr("Create playlist or folder"),
            ) {
                self.popup(ui.ctx, Menu::Create);
            }
            rx -= 38.;

            let is_grid = self.extra.library_view.is_grid();
            let view_btn = Rect::from_center_size(vec2(rx - 17., bar.center().y), vec2(34., 34.));
            if mobile_icon_button(
                &mut ui,
                "mobile-lib-view",
                view_btn,
                if is_grid { Icon::List } else { Icon::Grid },
                18.,
                if is_grid { accent_color() } else { muted_color() },
                if is_grid {
                    tr("Switch to list view")
                } else {
                    tr("Switch to grid view")
                },
            ) {
                self.extra.library_view = self.extra.library_view.toggle_grid();
                self.save();
            }

            y = bar.bottom() + 2.;
        }

        // Edge-to-edge list / grid area.
        let list_area = rect(
            area.left() + 6.,
            y,
            (area.width() - 12.).max(120.),
            (area.bottom() - y).max(80.),
        );

        if in_folder {
            self.ensure(&route_now);
            let Some(items) = self.sorted(2, &route_now, None, None, false, String::new()) else {
                if self.errors.contains_key(&route_now) {
                    ui.in_rect("mobile-folder-err", list_area, |ui| {
                        if state(
                            ui,
                            Icon::Folder,
                            tr("Couldn’t load your library"),
                            "",
                            Some((tr("Try again"), Icon::Repeat)),
                        ) {
                            self.reload(route_now.clone());
                        }
                    });
                } else {
                    spinner(&mut ui, list_area.center(), 1.);
                }
                return;
            };
            if items.is_empty() {
                ui.in_rect("mobile-folder-empty", list_area, |ui| {
                    state(
                        ui,
                        Icon::Folder,
                        tr("This folder is empty"),
                        tr("Move playlists here from their menu"),
                        None,
                    );
                });
                return;
            }
            let view = self.extra.library_view;
            let is_grid = view == LibraryView::Grid;
            ui.in_rect(("mobile-folder-list", route_now.uri()), list_area, |ui| {
                ui.spacing = 0.;
                if is_grid {
                    ScrollArea::new()
                        .id("folder-covers")
                        .content_width((list_area.width() - 16.).max(120.))
                        .fade(8., 20.)
                        .insets(6., 12.)
                        .show(ui, |ui| self.covers(ui, &items, self.look.card));
                } else {
                    let row_h = if cfg!(target_os = "android") {
                        76.
                    } else if css::spotify() {
                        64.
                    } else {
                        58.
                    };
                    ScrollArea::new()
                        .id("folder-items")
                        .fade(8., 20.)
                        .insets(0., 12.)
                        .show_rows(ui, row_h, items.len(), |ui, range| {
                            for n in range {
                                let b = row(ui, row_h).shrink2(vec2(6., 0.));
                                let _ = self.item(ui, b, &items[n], n, crate::library::Shape::Row, 1);
                            }
                        });
                }
            });
        } else {
            self.items(&mut ui, list_area, false);
        }
    }

    fn mobile_top_bar(&mut self, ctx: &mut Context, area: Rect) {
        let fill_rect = rect(
            ctx.screen.left(),
            ctx.screen.top(),
            ctx.screen.width(),
            area.bottom() - ctx.screen.top(),
        );
        let route_now = self.route.clone();
        let display_title = {
            let label = route_title(&route_now);
            if label.is_empty() {
                if let Route::Library(ref uri) = route_now {
                    self.library()
                        .iter()
                        .find(|i| &i.uri == uri)
                        .map(|i| item_title(&i.uri, &i.name).to_owned())
                        .unwrap_or_else(|| tr("Folder").to_owned())
                } else {
                    self.pages
                        .get(&route_now)
                        .and_then(|p| match p.as_ref() {
                            Page::List(l) => Some(l.title.clone()),
                            Page::Artist(a) => Some(a.name.clone()),
                            Page::Track(t) => Some(t.title.clone()),
                            Page::Show(s, _) => Some(s.show.name.clone()),
                            Page::User(u) => Some(u.display_name.clone()),
                            Page::Cards(c) => Some(c.title.clone()),
                            _ => None,
                        })
                        .unwrap_or_default()
                }
            } else {
                label.to_owned()
            }
        };

        let layer = ctx.layer(Id::new("mobile-topbar"), Order::Bar);
        let mut ui = Ui::new(ctx, layer, Id::new("mobile-topbar"), area);

        let bg = if css::light() {
            Color::hex(0xfaf9fc).fade(0.84)
        } else if css::spotify() {
            Color::hex(0x0b0b0e).fade(0.92)
        } else {
            css::active().bg_top.unwrap_or(Color::hex(0x110e1d)).fade(0.78)
        };
        // Extend top bar fill behind status bar / camera cutout for edge-to-edge header.
        ui.painter().fill(fill_rect, 0., bg);
        ui.painter().fill(
            rect(fill_rect.left(), fill_rect.bottom() - 0.75, fill_rect.width(), 0.75),
            0.,
            tone(0.08),
        );

        let x0 = area.left() + SIDE_PAD;
        let x1 = area.right() - SIDE_PAD;
        let cy = area.center().y;

        match route_now {
            Route::Home(_) => {
                // Quick navigation pills start flush left now that the profile avatar
                // lives in the floating Liquid Glass circle beside the bottom navbar.
                let mut px = x0;
                let pills = [
                    ("news", tr("New"), Route::Releases),
                    ("hist", tr("History"), Route::Listening),
                    ("disc", tr("Discover"), Route::Discover),
                ];
                for (id, label, dest) in pills {
                    let w = ui.ctx.measure(label, 12.5, Weight::Semibold).x + 26.;
                    if px + w > x1 {
                        break;
                    }
                    let b = rect(px, cy - 15., w, 30.);
                    if pill(&mut ui, ("mobile-home-pill", id), b, label, None, false) {
                        self.go(dest);
                    }
                    px += w + 8.;
                }
            }
            Route::Search(_) => {
                let sw = (x1 - x0).max(120.);
                let field_rect = rect(x0, cy - 19., sw, 38.);
                ui.in_rect("mobile-search-box", field_rect, |ui| {
                    self.search_box(ui, sw, tr("What do you want to listen to?"));
                });
            }
            Route::Library(ref u) if u.is_empty() => {
                label_left(
                    &mut ui,
                    rect(x0, cy - 14., (x1 - x0 - 92.).max(80.), 28.),
                    tr("Your Library"),
                    21.,
                    Weight::Bold,
                    text_color(),
                );
                let files_btn = Rect::from_center_size(vec2(x1 - 58., cy), vec2(38., 38.));
                if mobile_icon_button(
                    &mut ui,
                    "mobile-lib-files",
                    files_btn,
                    Icon::Folder,
                    20.,
                    muted_color(),
                    tr("Local Files"),
                ) {
                    self.go(Route::Files);
                }
                let search_btn = Rect::from_center_size(vec2(x1 - 18., cy), vec2(38., 38.));
                if mobile_icon_button(
                    &mut ui,
                    "mobile-lib-search",
                    search_btn,
                    Icon::Search,
                    20.,
                    if self.v.library_search {
                        accent_color()
                    } else {
                        text_color()
                    },
                    tr("Search in Library"),
                ) {
                    self.search_library(ui.ctx, !self.v.library_search);
                }
            }
            route => {
                let back_rect = Rect::from_center_size(vec2(x0 + 18., cy), vec2(40., 40.));
                if mobile_icon_button(
                    &mut ui,
                    "mobile-back",
                    back_rect,
                    Icon::ChevronLeft,
                    24.,
                    text_color(),
                    tr("Back"),
                ) {
                    self.history_back();
                }
                let right_btn = Rect::from_center_size(vec2(x1 - 18., cy), vec2(40., 40.));
                let max_tw = (right_btn.left() - back_rect.right() - 12.).max(60.);
                label_left(
                    &mut ui,
                    rect(back_rect.right() + 6., cy - 13., max_tw, 26.),
                    &display_title,
                    16.5,
                    Weight::Bold,
                    text_color(),
                );

                if matches!(route, Route::Settings) {
                    if mobile_icon_button(
                        &mut ui,
                        "mobile-settings-find",
                        right_btn,
                        Icon::Search,
                        20.,
                        muted_color(),
                        tr("Find setting"),
                    ) {
                        self.open_playlist_find(ui.ctx);
                    }
                } else if mobile_icon_button(
                    &mut ui,
                    "mobile-top-devices",
                    right_btn,
                    Icon::Connect,
                    20.,
                    muted_color(),
                    tr("Devices"),
                ) {
                    self.v.pane = Pane::Connect;
                }
            }
        }
    }

    fn mobile_mini_player(&mut self, ctx: &mut Context, area: Rect) {
        let mut open_now_playing = false;
        let song = self.audio.now_playing.clone();
        let cover_col = self.v.dynamic_cover_color;
        let is_playing = self.audio.is_playing();
        let pos_ms = self.audio.position_ms;
        let dur_ms = self.audio.duration_ms.max(1);

        {
            let layer = ctx.layer(Id::new("mobile-mini-player"), Order::Bar);
            let mut ui = Ui::new(ctx, layer, Id::new("mobile-mini-player"), area);

            let open_id = ui.make_id("mobile-mini-open");
            let play_rect =
                Rect::from_center_size(vec2(area.right() - 26., area.center().y), vec2(40., 40.));
            let next_rect = Rect::from_center_size(
                vec2(play_rect.left() - 18., area.center().y),
                vec2(38., 38.),
            );
            let like_rect = Rect::from_center_size(
                vec2(next_rect.left() - 18., area.center().y),
                vec2(38., 38.),
            );
            let open_rect = rect(
                area.left(),
                area.top(),
                (like_rect.left() - area.left()).max(80.),
                area.height(),
            );
            let open_r = ui.interact(open_id, open_rect, Sense::Click);
            let body_press = ui
                .ctx
                .animate_bool(open_id.with("press"), open_r.held, Tuning::PRESS)
                .clamp(0., 1.);
            if open_r.clicked() {
                open_now_playing = true;
            }

            let draw_area = if ui.ctx.theme.reduce_motion {
                area
            } else {
                area.shrink(body_press * 1.4)
            };

            let mat = ui.ctx.theme.regular;
            let dark = draw_liquid_glass(
                &mut ui,
                Id::new("mobile-mini-glass"),
                draw_area,
                Corner::Radius(20.),
                mat,
                Some(mini_glass_tint(cover_col)),
                0.28,
            );
            ui.surface = Surface::Glass { dark };

            let art_rect = rect(draw_area.left() + 10., draw_area.center().y - 21., 42., 42.);

            if let Some(track) = song {
                let liked = track_liked(&self.likes, &track);
                self.cover(&mut ui, art_rect, &track.art, false, Icon::Music);

                let tx = art_rect.right() + 11.;
                let max_tw = (like_rect.left() - tx - 6.).max(40.);
                label_left(
                    &mut ui,
                    rect(tx, draw_area.center().y - 18., max_tw, 19.),
                    &track.title,
                    13.5,
                    Weight::Semibold,
                    text_color(),
                );
                label_left(
                    &mut ui,
                    rect(tx, draw_area.center().y + 1., max_tw, 17.),
                    &track.artist_names,
                    12.,
                    Weight::Regular,
                    muted_color(),
                );

                let like_icon = if liked {
                    Icon::Heart
                } else {
                    Icon::HeartOutline
                };
                let like_col = if liked {
                    if css::spotify() {
                        SPOTIFY_GREEN
                    } else {
                        accent_color()
                    }
                } else {
                    muted_color()
                };
                if mobile_icon_button(
                    &mut ui,
                    "mobile-mini-like",
                    like_rect,
                    like_icon,
                    20.,
                    like_col,
                    tr("Like"),
                ) {
                    self.like(ui.ctx, &track);
                }

                if mobile_icon_button(
                    &mut ui,
                    "mobile-mini-next",
                    next_rect,
                    Icon::SkipForward,
                    20.,
                    text_color(),
                    tr("Next"),
                ) {
                    self.skip(1);
                }

                let play_icon = if is_playing { Icon::Pause } else { Icon::Play };
                if mobile_icon_button(
                    &mut ui,
                    "mobile-mini-play",
                    play_rect,
                    play_icon,
                    22.,
                    text_color(),
                    tr("Play"),
                ) {
                    self.toggle();
                }

                // Crisp progress capsule tucked cleanly along bottom edge.
                let frac = (pos_ms as f32 / dur_ms as f32).clamp(0., 1.);
                let track_bar = rect(
                    draw_area.left() + 16.,
                    draw_area.bottom() - 3.5,
                    (draw_area.width() - 32.).max(20.),
                    2.5,
                );
                ui.painter().fill(track_bar, Corner::Capsule, tone(0.18));
                if frac > 0.002 {
                    let fill_col = if css::spotify() {
                        SPOTIFY_GREEN
                    } else {
                        text_color()
                    };
                    let fill_bar = rect(
                        track_bar.left(),
                        track_bar.top(),
                        track_bar.width() * frac,
                        track_bar.height(),
                    );
                    ui.painter().fill(fill_bar, Corner::Capsule, fill_col);
                }
            } else {
                let mut p = ui.painter();
                p.gradient(
                    art_rect,
                    10.,
                    Color::hex(0x4f3df5),
                    Color::hex(0x9b87ff),
                    vec2(1., 1.),
                );
                p.icon(art_rect.center(), 19., Icon::Heart, Color::WHITE);

                let tx = art_rect.right() + 11.;
                let max_tw = (play_rect.left() - tx - 8.).max(40.);
                label_left(
                    &mut ui,
                    rect(tx, draw_area.center().y - 18., max_tw, 19.),
                    tr("Nothing playing"),
                    13.5,
                    Weight::Semibold,
                    text_color(),
                );
                label_left(
                    &mut ui,
                    rect(tx, draw_area.center().y + 1., max_tw, 17.),
                    tr("Tap play for Liked Songs"),
                    12.,
                    Weight::Regular,
                    muted_color(),
                );

                if mobile_icon_button(
                    &mut ui,
                    "mobile-mini-play-empty",
                    play_rect,
                    Icon::Play,
                    23.,
                    text_color(),
                    tr("Play"),
                ) {
                    self.go(Route::Item(LIKED.into(), 0));
                }
            }
        }

        if open_now_playing {
            self.v.expanded = true;
            self.v.stage.mode = 0;
            ctx.request_repaint();
        }
    }

    /// Floating interactive Liquid Glass bottom navigation dock (icon-only: Home, Search, Library).
    /// Sliding lifts a magnifying refractive lens that follows the finger and only
    /// navigates when the finger lifts on a destination.
    fn mobile_bottom_nav(&mut self, ctx: &mut Context, area: Rect, expand: f32) {
        let active = current_tab(&self.route);
        let mut sel = active.index();
        let tabs = [
            (Icon::Home, tr("Home")),
            (Icon::Search, tr("Search")),
            (Icon::Library, tr("Library")),
        ];
        let accent = if css::spotify() {
            text_color()
        } else {
            accent_color()
        };
        let force_dark = if css::light() { Some(false) } else { Some(true) };
        let show_pill = expand < 0.5 && !self.v.expanded;

        if let Some(idx) = rust_glass::widgets::tab_bar::TabBar::new(&mut sel, &tabs).show_in_rect(
            ctx,
            Id::new("mobile-bottom-nav-bar"),
            area,
            Order::Bar,
            true,
            Some(nav_glass_tint()),
            Some(accent),
            show_pill,
            force_dark,
        ) {
            self.v.expanded = false;
            self.v.pane = Pane::None;
            match idx {
                0 => self.go(Route::home()),
                1 => {
                    self.v.focus_search = true;
                    self.go(Route::Search(self.v.query.clone()));
                }
                _ => self.go(Route::library()),
            }
            ctx.request_repaint();
        }
    }

    /// Floating circular Liquid Glass profile avatar button positioned beside the
    /// bottom navigation pill. Tapping navigates to Settings (which hides the navbar).
    fn mobile_profile_button(&mut self, ctx: &mut Context, area: Rect) {
        let profile = self.pages.get(&Route::Profile).and_then(|p| match p.as_ref() {
            Page::Profile(u) => Some(u.clone()),
            _ => None,
        });
        let mut open_settings = false;
        {
            let layer = ctx.layer(Id::new("mobile-profile-btn"), Order::Bar);
            let mut ui = Ui::new(ctx, layer, Id::new("mobile-profile-btn"), area);
            let id = ui.make_id("mobile-bottom-profile");
            let mat = ui.ctx.theme.regular;
            let (r, draw_area, dark, press) = draw_interactive_glass_button(
                &mut ui,
                id,
                area,
                Corner::Capsule,
                mat,
                Some(nav_glass_tint()),
                0.28,
            );
            ui.surface = Surface::Glass { dark };
            let av = draw_area.shrink(4.5 - 0.5 * press);
            if let Some(ref u) = profile {
                if !u.avatar.sources.is_empty() {
                    self.cover(&mut ui, av, &u.avatar, true, Icon::User);
                } else {
                    ui.painter().fill(av, Corner::Capsule, accent_color());
                    let initial = u
                        .display_name
                        .chars()
                        .next()
                        .map(|c| c.to_ascii_uppercase().to_string())
                        .unwrap_or_else(|| "M".into());
                    center(&mut ui, av, &initial, 17., Weight::Bold, ink_color());
                }
            } else {
                ui.painter().fill(av, Corner::Capsule, accent_color());
                center(&mut ui, av, "M", 17., Weight::Bold, ink_color());
            }
            if let Some(n) = ui.access(id, rust_glass::accessibility::Role::Button, area) {
                n.label(tr("Settings"));
            }
            if r.clicked() {
                open_settings = true;
            }
        }
        if open_settings {
            self.v.expanded = false;
            self.v.pane = Pane::None;
            self.go(Route::Settings);
            ctx.request_repaint();
        }
    }

    fn mobile_now_playing(
        &mut self,
        ctx: &mut Context,
        area: Rect,
        insets: (f32, f32, f32, f32),
        alpha: f32,
    ) {
        let (safe_top, safe_bottom, safe_left, safe_right) = insets;
        let mut close_stage = false;
        let util_bar;
        let devices_rect;
        let cover_col = self.v.dynamic_cover_color;
        let ctx_label = if self.audio.context_label.is_empty() {
            tr("Now playing").to_owned()
        } else {
            self.audio.context_label.clone()
        };
        let song = self.audio.now_playing.clone();

        {
            let layer = ctx.layer(Id::new("mobile-now-playing"), Order::Window);
            let mut ui = Ui::new(ctx, layer, Id::new("mobile-now-playing"), area);
            ui.opacity = alpha;

            // Swallow pointer taps behind the full-screen player.
            let _ = ui.interact(ui.make_id("mobile-np-backdrop"), area, Sense::Click);

            // Rich gradient from album cover color into deep base.
            let base_dark = if css::light() {
                css::active().bg_bottom.unwrap_or(Color::hex(0xefedf5))
            } else {
                Color::hex(0x09090d)
            };
            let top_col = cover_col
                .map(|c| base_dark.lerp(c, if css::light() { 0.42 } else { 0.72 }))
                .unwrap_or_else(|| {
                    if css::light() {
                        Color::hex(0xe2def2)
                    } else {
                        Color::hex(0x281e46)
                    }
                });
            ui.painter()
                .gradient(area, 0., top_col, base_dark, vec2(0.15, 1.));

            let inner = rect(
                area.left() + safe_left + 18.,
                area.top() + safe_top + 6.,
                (area.width() - safe_left - safe_right - 36.).max(220.),
                (area.height() - safe_top - safe_bottom - 12.).max(300.),
            );

            // Top header: collapse chevron, context subtitle, and top-right Liquid Glass Devices button.
            let head = rect(inner.left(), inner.top(), inner.width(), 46.);
            let close_rect =
                Rect::from_center_size(vec2(head.left() + 18., head.center().y), vec2(42., 42.));
            if mobile_icon_button(
                &mut ui,
                "mobile-np-close",
                close_rect,
                Icon::ChevronDown,
                26.,
                text_color(),
                tr("Close"),
            ) {
                close_stage = true;
            }

            devices_rect =
                Rect::from_center_size(vec2(head.right() - 21., head.center().y), vec2(42., 42.));

            center(
                &mut ui,
                sub(head, 52., 4., head.width() - 104., 16.),
                tr("PLAYING FROM"),
                10.5,
                Weight::Semibold,
                muted_color(),
            );
            center(
                &mut ui,
                sub(head, 52., 20., head.width() - 104., 20.),
                &ctx_label,
                12.5,
                Weight::Bold,
                text_color(),
            );

            let body = rect(
                inner.left(),
                head.bottom() + 6.,
                inner.width(),
                (inner.bottom() - head.bottom() - 6.).max(220.),
            );
            let landscape = body.width() > body.height() * 1.15;

            if landscape {
                let side = (body.height() - 12.).min(body.width() * 0.44).max(160.);
                let art_rect = rect(body.left(), body.center().y - side * 0.5, side, side);
                if self.v.stage.mode == 1 {
                    if let Some(ref track) = song {
                        let lr = art_rect.shrink2(vec2(0., 4.));
                        self.verse(&mut ui, lr, track, self.audio.position_ms, true);
                    }
                } else {
                    self.mobile_np_artwork(&mut ui, art_rect, song.as_ref());
                }
                let right_area = rect(
                    art_rect.right() + 24.,
                    body.top(),
                    (body.right() - art_rect.right() - 24.).max(200.),
                    body.height(),
                );
                util_bar = Some(self.mobile_np_controls(&mut ui, right_area, song.as_ref(), cover_col));
            } else {
                let controls_h = 268.;
                let art_space = (body.height() - controls_h - 14.).max(180.);
                let art_side = body.width().min(art_space).min(380.);
                let art_rect = Rect::from_center_size(
                    vec2(body.center().x, body.top() + art_space * 0.5),
                    vec2(art_side, art_side),
                );
                if self.v.stage.mode == 1 {
                    if let Some(ref track) = song {
                        let lr = rect(body.left(), body.top(), body.width(), art_space);
                        self.verse(&mut ui, lr, track, self.audio.position_ms, true);
                    }
                } else {
                    self.mobile_np_artwork(&mut ui, art_rect, song.as_ref());
                }
                let ctrl_area =
                    rect(body.left(), body.bottom() - controls_h, body.width(), controls_h);
                util_bar = Some(self.mobile_np_controls(&mut ui, ctrl_area, song.as_ref(), cover_col));
            }
        }

        // Floating controls rendered on Order::Popover (strictly ABOVE Order::Window
        // and strictly BELOW Order::Modal) so tapping the Now Playing screen can
        // never bury or hide them.
        if alpha > 0.25 {
            // Individual circular Liquid Glass Devices button in top-right corner.
            let dev_active = self.v.pane == Pane::Connect;
            let mut open_devices = false;
            let dev_tint = if css::light() {
                Color::white(0.45)
            } else {
                Color::hex(0x101018)
                    .lerp(cover_col.unwrap_or(Color::hex(0x181528)), 0.25)
                    .fade(0.38)
            };
            {
                let dlayer = ctx.layer(Id::new("mobile-np-devices-btn"), Order::Popover);
                let mut ui = Ui::new(ctx, dlayer, Id::new("mobile-np-devices-btn"), devices_rect);
                let did = ui.make_id("mobile-np-devices");
                let mat = ui.ctx.theme.regular;
                let (dr, draw_r, dark, press) = draw_interactive_glass_button(
                    &mut ui,
                    did,
                    devices_rect,
                    Corner::Capsule,
                    mat,
                    Some(dev_tint),
                    0.26,
                );
                ui.surface = Surface::Glass { dark };
                let icon_col = if dev_active {
                    if css::spotify() { SPOTIFY_GREEN } else { accent_color() }
                } else {
                    text_color()
                };
                ui.painter().icon(draw_r.center(), 19.5 * (1. + 0.06 * press), Icon::Connect, icon_col);
                if let Some(n) = ui.access(did, rust_glass::accessibility::Role::Button, devices_rect) {
                    n.label(tr("Devices"));
                }
                if dr.clicked() {
                    open_devices = true;
                }
            }
            if open_devices {
                self.v.pane = Pane::Connect;
                ctx.request_repaint();
            }

            // Short centered interactive Liquid Glass bottom utility pill: Lyrics, Equalizer, Queue.
            if let Some((util_row, util_tint)) = util_bar {
                let (mut util_sel, has_active) = if self.v.stage.mode == 1 {
                    (0, true)
                } else if self.v.pane == Pane::Queue {
                    (2, true)
                } else {
                    (0, false)
                };
                let util_tabs = [
                    (Icon::Lyrics, tr("Lyrics")),
                    (Icon::Sliders, tr("Equalizer")),
                    (Icon::MusicQueue, tr("Queue")),
                ];
                let active_col = if css::spotify() {
                    SPOTIFY_GREEN
                } else {
                    accent_color()
                };
                let force_dark = if css::light() { Some(false) } else { Some(true) };
                if let Some(idx) =
                    rust_glass::widgets::tab_bar::TabBar::new(&mut util_sel, &util_tabs).show_in_rect(
                        ctx,
                        Id::new("mobile-np-util-bar"),
                        util_row,
                        Order::Popover,
                        true,
                        Some(util_tint),
                        Some(active_col),
                        has_active,
                        force_dark,
                    )
                {
                    match idx {
                        0 => self.v.stage.mode = if self.v.stage.mode == 1 { 0 } else { 1 },
                        1 => {
                            self.v.expanded = false;
                            self.v.pane = Pane::None;
                            self.go(Route::Settings);
                        }
                        2 => self.v.pane = Pane::Queue,
                        _ => {}
                    }
                    ctx.request_repaint();
                }
            }
        }

        if close_stage {
            self.v.expanded = false;
            ctx.request_repaint();
        }
    }

    fn mobile_np_artwork(&mut self, ui: &mut Ui, art_rect: Rect, song: Option<&Track>) {
        let playing = self.audio.is_playing();
        let art_scale = if ui.ctx.theme.reduce_motion {
            1.
        } else {
            ui.ctx
                .animate(
                    Id::new("mobile-np-art-scale"),
                    if playing { 1.0 } else { 0.90 },
                    Tuning::BOUNCY,
                )
                .clamp(0.84, 1.05)
        };
        let scaled = Rect::from_center_size(art_rect.center(), art_rect.size() * art_scale);
        let shadow_y = 6. + 8. * ((art_scale - 0.90) / 0.10).clamp(0., 1.);
        let shadow_a = 0.22 + 0.18 * ((art_scale - 0.90) / 0.10).clamp(0., 1.);

        if let Some(track) = song {
            ui.painter()
                .fill(scaled.translate(vec2(0., shadow_y)), 16., Color::black(shadow_a));
            self.cover(ui, scaled, &track.art, false, Icon::Music);
            let r = ui.interact(ui.make_id("mobile-np-art-tap"), scaled, Sense::Click);
            if r.clicked() {
                self.v.stage.mode = if self.v.stage.mode == 1 { 0 } else { 1 };
            }
        } else {
            let mut p = ui.painter();
            p.fill(scaled.translate(vec2(0., shadow_y)), 16., Color::black(shadow_a));
            p.gradient(
                scaled,
                16.,
                Color::hex(0x4f3df5),
                Color::hex(0x9b87ff),
                vec2(1., 1.),
            );
            p.icon(scaled.center(), 64. * art_scale, Icon::Music, Color::WHITE.fade(0.9));
        }
    }

    fn mobile_np_controls(
        &mut self,
        ui: &mut Ui,
        area: Rect,
        song: Option<&Track>,
        cover_col: Option<Color>,
    ) -> (Rect, Color) {
        // Track title, artist, and like button.
        let info_row = rect(area.left(), area.top() + 6., area.width(), 54.);
        let like_rect = Rect::from_center_size(
            vec2(info_row.right() - 20., info_row.center().y),
            vec2(44., 44.),
        );
        let max_tw = (like_rect.left() - info_row.left() - 8.).max(80.);

        if let Some(track) = song {
            label_left(
                ui,
                rect(info_row.left(), info_row.top() + 2., max_tw, 26.),
                &track.title,
                20.,
                Weight::Bold,
                text_color(),
            );
            let artist_rect = rect(info_row.left(), info_row.top() + 30., max_tw, 22.);
            if !track.artists.is_empty() {
                let prev_exp = self.v.expanded;
                self.artist_line_in(
                    ui,
                    ui.make_id("mobile-np-artist"),
                    artist_rect,
                    track,
                    14.5,
                    Weight::Regular,
                    muted_color(),
                );
                if prev_exp && !self.v.expanded {
                    self.v.pane = Pane::None;
                }
            } else {
                label_left(
                    ui,
                    artist_rect,
                    &track.artist_names,
                    14.5,
                    Weight::Regular,
                    muted_color(),
                );
            }

            let liked = track_liked(&self.likes, track);
            let like_col = if liked {
                if css::spotify() {
                    SPOTIFY_GREEN
                } else {
                    accent_color()
                }
            } else {
                muted_color()
            };
            if mobile_icon_button(
                ui,
                "mobile-np-like",
                like_rect,
                if liked {
                    Icon::Heart
                } else {
                    Icon::HeartOutline
                },
                26.,
                like_col,
                tr("Like"),
            ) {
                self.like(ui.ctx, track);
            }
        } else {
            label_left(
                ui,
                rect(info_row.left(), info_row.top() + 14., max_tw, 26.),
                tr("Nothing playing"),
                20.,
                Weight::Bold,
                text_color(),
            );
        }

        // Scrubbable progress bar with elapsed & total/remaining time.
        let seek_rect = rect(area.left(), info_row.bottom() + 8., area.width(), 34.);
        self.progress(ui, seek_rect);

        // Large Spotify-mobile transport controls with bouncy Play/Pause scale feedback.
        let trans_row = rect(area.left(), seek_rect.bottom() + 12., area.width(), 72.);
        let cy = trans_row.center().y;
        let cx = trans_row.center().x;

        let play_base = Rect::from_center_size(vec2(cx, cy), vec2(66., 66.));
        let play_id = ui.make_id("mobile-np-play");
        let play_r = ui.interact(play_id, play_base, Sense::Click);
        let play_press = ui
            .ctx
            .animate_bool(play_id.with("press"), play_r.held, Tuning::PRESS)
            .clamp(0., 1.);
        let play_scale = if ui.ctx.theme.reduce_motion {
            1.
        } else {
            1. - 0.12 * play_press
        };
        let play_circle = Rect::from_center_size(play_base.center(), play_base.size() * play_scale);
        let play_fill = text_color();
        let play_ink = if css::light() {
            WHITE
        } else {
            Color::hex(0x0b0b10)
        };
        let playing = self.audio.is_playing();
        ui.painter()
            .fill(play_circle.translate(vec2(0., 4.)), Corner::Capsule, Color::black(0.26));
        ui.painter().fill(play_circle, Corner::Capsule, play_fill);
        ui.painter().icon(
            play_circle.center() + vec2(if playing { 0. } else { 2. }, 0.),
            28. * play_scale,
            if playing { Icon::Pause } else { Icon::Play },
            play_ink,
        );
        if play_r.clicked() {
            self.toggle();
        }

        let prev_rect = Rect::from_center_size(vec2(cx - 72., cy), vec2(50., 50.));
        if mobile_icon_button(
            ui,
            "mobile-np-prev",
            prev_rect,
            Icon::SkipBack,
            30.,
            text_color(),
            tr("Previous"),
        ) {
            self.skip(-1);
        }

        let next_rect = Rect::from_center_size(vec2(cx + 72., cy), vec2(50., 50.));
        if mobile_icon_button(
            ui,
            "mobile-np-next",
            next_rect,
            Icon::SkipForward,
            30.,
            text_color(),
            tr("Next"),
        ) {
            self.skip(1);
        }

        let shuf_on = self.audio.shuffle;
        let shuf_col = if shuf_on {
            if css::spotify() {
                SPOTIFY_GREEN
            } else {
                accent_color()
            }
        } else {
            muted_color()
        };
        let shuf_rect = Rect::from_center_size(vec2(area.left() + 22., cy), vec2(46., 46.));
        if mobile_icon_button(
            ui,
            "mobile-np-shuf",
            shuf_rect,
            Icon::Shuffle,
            22.,
            shuf_col,
            tr("Shuffle"),
        ) {
            self.toggle_shuffle_active();
        }
        if shuf_on {
            ui.painter().fill(
                Rect::from_center_size(
                    vec2(shuf_rect.center().x, shuf_rect.bottom() - 4.),
                    vec2(4.5, 4.5),
                ),
                Corner::Capsule,
                shuf_col,
            );
        }

        let rep_on = self.audio.repeat != RepeatMode::Off;
        let rep_icon = if self.audio.repeat == RepeatMode::Track {
            Icon::RepeatOne
        } else {
            Icon::Repeat
        };
        let rep_col = if rep_on {
            if css::spotify() {
                SPOTIFY_GREEN
            } else {
                accent_color()
            }
        } else {
            muted_color()
        };
        let rep_rect = Rect::from_center_size(vec2(area.right() - 22., cy), vec2(46., 46.));
        if mobile_icon_button(
            ui,
            "mobile-np-rep",
            rep_rect,
            rep_icon,
            22.,
            rep_col,
            tr("Repeat"),
        ) {
            self.cycle_repeat_active();
        }
        if rep_on {
            ui.painter().fill(
                Rect::from_center_size(
                    vec2(rep_rect.center().x, rep_rect.bottom() - 4.),
                    vec2(4.5, 4.5),
                ),
                Corner::Capsule,
                rep_col,
            );
        }

        // Short centered floating interactive Liquid Glass utility pill:
        // Lyrics, Equalizer, Queue (drawn on Order::Popover by caller via TabBar::show_in_rect).
        let util_w = (area.width() * 0.58).clamp(178., 224.).min(area.width());
        let util_row = rect(
            area.center().x - util_w * 0.5,
            trans_row.bottom() + 14.,
            util_w,
            48.,
        );
        let util_tint = if css::light() {
            Color::white(0.45)
        } else {
            Color::hex(0x101018)
                .lerp(cover_col.unwrap_or(Color::hex(0x181528)), 0.25)
                .fade(0.38)
        };
        (util_row, util_tint)
    }

    /// Animated Liquid Glass bottom sheet for Queue, Connect, Lyrics, Details, and Friends.
    fn mobile_pane_sheet(&mut self, ctx: &mut Context, avail: Rect, safe_bottom: f32) {
        let open = self.v.pane != Pane::None;
        let sheet_t = ctx
            .animate_bool(Id::new("mobile-sheet-t"), open, SLIDE)
            .clamp(0., 1.);
        if !open && sheet_t <= 0.005 {
            return;
        }

        let layer = ctx.layer(Id::new("mobile-pane-sheet"), Order::Modal);
        let full = ctx.screen;
        let mut ui = Ui::new(ctx, layer, Id::new("mobile-pane-sheet"), full);

        let mut close_sheet = false;
        // Smoothly fade scrim alpha; tap dismisses when open.
        if open {
            let scrim = ui.interact(ui.make_id("mobile-sheet-scrim"), full, Sense::Click);
            ui.painter().fill(full, 0., Color::black(0.58 * sheet_t));
            if scrim.clicked() {
                close_sheet = true;
            }
        } else {
            ui.painter().fill(full, 0., Color::black(0.58 * sheet_t));
        }

        let sheet_h = (avail.height() * 0.78).max(320.);
        let slide_y = (1. - sheet_t) * (sheet_h + safe_bottom + 24.);
        let sheet = rect(
            avail.left(),
            avail.bottom() - sheet_h + slide_y,
            avail.width(),
            sheet_h + safe_bottom,
        );

        let mat = ui.ctx.theme.thick;
        let dark = draw_liquid_glass(
            &mut ui,
            Id::new("mobile-sheet-glass"),
            sheet,
            Corner::Radius(26.),
            mat,
            Some(sheet_glass_tint()),
            0.35,
        );
        ui.surface = Surface::Glass { dark };

        // Drag handle pill + close button.
        let handle = Rect::from_center_size(vec2(sheet.center().x, sheet.top() + 12.), vec2(40., 4.));
        ui.painter().fill(handle, Corner::Capsule, tone(0.30));

        let head = rect(sheet.left() + 16., sheet.top() + 20., sheet.width() - 32., 36.);
        let close_rect =
            Rect::from_center_size(vec2(head.right() - 16., head.center().y), vec2(36., 36.));
        if open
            && mobile_icon_button(
                &mut ui,
                "mobile-sheet-close",
                close_rect,
                Icon::Close,
                20.,
                muted_color(),
                tr("Close"),
            )
        {
            close_sheet = true;
        }

        let inner = rect(
            sheet.left() + 10.,
            head.bottom() + 4.,
            (sheet.width() - 20.).max(160.),
            (sheet_h - 68.).max(160.),
        );
        ui.in_rect("mobile-sheet-body", inner, |ui| {
            ui.enabled &= open && !close_sheet;
            self.side_panel(ui);
        });
        if close_sheet {
            self.v.pane = Pane::None;
        }
    }
}

impl Mystify {
    /// Responsive mobile Sign-In, Pairing Code, and Proxy settings screen respecting Android safe insets.
    pub(super) fn mobile_login_screen(&mut self, ctx: &mut Context) {
        use updater::{update_primary, update_secondary};
        let t = if ctx.theme.reduce_motion {
            1.
        } else {
            stage::phase(ctx.time, *self.login_since.get_or_insert(ctx.time), 0.36)
        };
        if t < 1. {
            ctx.request_repaint();
        }
        #[cfg(target_os = "android")]
        let (safe_top, safe_bottom, safe_left, safe_right) =
            crate::android::safe_insets(ctx.pixels_per_point);
        #[cfg(not(target_os = "android"))]
        let (safe_top, safe_bottom, safe_left, safe_right) = (0., 0., 0., 0.);
        let safe_screen = rect(
            ctx.screen.left() + safe_left,
            ctx.screen.top() + safe_top,
            (ctx.screen.width() - safe_left - safe_right).max(260.),
            (ctx.screen.height() - safe_top - safe_bottom).max(300.),
        );
        let desired_h = if self.proxy.is_some() {
            470.
        } else if matches!(self.auth, Auth::Waiting { .. } | Auth::Start(_)) {
            446.
        } else {
            320.
        };
        let panel = welcome_panel_sized("sign", safe_screen, vec2(400., desired_h), t, 0.);
        panel.show(ctx, |ui| {
            let a = ui.available();
            let w = a.width();
            let primary = sub(a, 0., a.height() - 110., w, 50.);
            let secondary = sub(a, 0., a.height() - 50., w, 46.);
            if let Some(form) = &mut self.proxy {
                welcome_header(ui, tr("Proxy settings"), "", t, false);
                text(ui, sub(a, 0., 104., w, 24.), tr("Proxy type"), 14., Weight::Medium, WHITE);
                form.mode(ui, sub(a, 0., 130., w, 34.));
                let typing = form.typing;
                ui.in_rect("proxy", sub(a, 0., 174., w, (a.height() - 294.).max(96.)), |ui| form.fields(ui));
                let applied = ui.add_enabled(form.ready(), |ui| {
                    update_primary(ui, primary, tr("Apply and reconnect"), false, 0., false)
                }) && form.apply(ui.ctx);
                if applied || update_secondary(ui, secondary, tr("Cancel")) || !typing && ui.ctx.input.take_key(Key::Escape) {
                    self.proxy = None
                }
                if applied && !(signed_out().exists() && matches!(self.auth, Auth::Start(_))) {
                    self.connect(self.auth_device && login::load_stored_session().is_none())
                }
                return;
            }
            match &self.auth {
                Auth::Waiting { code, url, base, end } => {
                    welcome_header(ui, tr("Connect Spotify"), tr("Enter this code on the Spotify pairing page."), t, false);
                    let code_box = sub(a, 12., 140., (w - 24.).max(160.), 64.);
                    surface(ui, code_box, 21., 0.25);
                    center(ui, code_box.shrink(8.), code, 32., Weight::Bold, ACCENT);
                    center(ui, sub(a, 0., 214., w, 24.), base, 13.5, Weight::Medium, WHITE);
                    if update_primary(ui, primary, tr("Open in browser"), false, 0., false)
                        && url.starts_with("https://")
                    {
                        ui.ctx.host_commands.push(rust_glass::context::HostCommand::OpenUrl(url.clone()));
                    }
                    let secs = end.saturating_duration_since(Instant::now()).as_secs();
                    center(
                        ui,
                        sub(a, 0., 242., w, 26.),
                        &tf("Waiting for approval  ·  {time}", &[("time", &format!("{}:{:02}", secs / 60, secs % 60))]),
                        13.,
                        Weight::Medium,
                        MUTED,
                    );
                    ui.ctx.request_repaint_after(Duration::from_millis(250));
                    if update_secondary(ui, secondary, tr("Cancel")) || ui.ctx.input.take_key(Key::Escape) {
                        if let Some(task) = self.task.take() {
                            task.abort()
                        }
                        self.rx = mpsc::channel().1;
                        self.auth = Auth::Start(tr("Sign in when you’re ready."));
                    }
                }
                Auth::Start(msg) => {
                    welcome_header(ui, tr("Welcome to Mystify"), msg, t, false);
                    let retry = !signed_out().exists();
                    center(ui, sub(a, 0., 150., w, 30.), tr("Sign in through your browser"), 16.5, Weight::Semibold, WHITE);
                    let style = TextStyle::new(13.)
                        .weight(Weight::Regular)
                        .wrap(w)
                        .align(TextAlign::Center);
                    let l = ui.layout_text(tr("Use a one-time code to link this device to Spotify."), &style);
                    ui.painter().text(vec2(a.left() + (w - l.size.x) * 0.5, a.top() + 184.), &l, muted_color());
                    let slot = if retry { primary } else { sub(a, 0., a.height() - 56., w, 50.) };
                    if update_primary(ui, slot, tr("Sign in with Spotify"), false, 0., false) {
                        self.connect(true)
                    } else if retry && update_secondary(ui, secondary, tr("Retry")) {
                        if self.auth_device || login::load_stored_session().is_none() {
                            self.connect(true)
                        } else {
                            self.connect(false)
                        }
                    }
                }
                _ => {
                    welcome_header(ui, tr("Mystify"), tr("Connecting to Spotify…"), t, true);
                    let sy = (a.height() - 36.).max(150.);
                    ui.in_rect("busy", sub(a, w * 0.5 - 14., sy, 28., 28.), |ui| {
                        ui.spinner();
                    });
                    ui.ctx.request_repaint_after(Duration::from_millis(25));
                }
            }
            if !matches!(self.auth, Auth::Waiting { .. }) {
                let can_offline = !OfflineManifest::load_default().is_empty()
                    || login::load_stored_session().is_some();
                let proxy_label = tr("Proxy settings");
                let proxy_w = ui.ctx.measure(proxy_label, 14., Weight::Semibold).x + 32.;
                let has_retry = matches!(self.auth, Auth::Start(_)) && !signed_out().exists();
                let pill_y = if has_retry { a.height() - 160. } else { a.height() - 110. };
                if can_offline {
                    let off_label = tr("Open offline");
                    let off_w = ui.ctx.measure(off_label, 14., Weight::Semibold).x + 32.;
                    let total_w = proxy_w + 10. + off_w;
                    let start_x = ((w - total_w) * 0.5).max(0.);
                    if pill(ui, "open-offline", sub(a, start_x, pill_y, off_w.min(w), 34.), off_label, None, false) {
                        if let Some(t) = self.task.take() {
                            t.abort();
                        }
                        let session = AuthSession::saved().unwrap_or_else(AuthSession::offline_placeholder);
                        let mut d = Desk::new(session);
                        d.v.monitors = self.monitors.clone();
                        d.v.offline = true;
                        self.desk = Some(d);
                        self.login_since = None;
                        self.proxy = None;
                        self.auth = Auth::Checking;
                        return;
                    }
                    if pill(ui, "proxy-settings", sub(a, start_x + off_w + 10., pill_y, proxy_w.min(w), 34.), proxy_label, None, false) {
                        self.proxy = Some(proxy::Form::default())
                    }
                } else if pill(ui, "proxy-settings", sub(a, (w - proxy_w) * 0.5, pill_y, proxy_w.min(w), 34.), proxy_label, None, false) {
                    self.proxy = Some(proxy::Form::default())
                }
            }
        });
    }
}
