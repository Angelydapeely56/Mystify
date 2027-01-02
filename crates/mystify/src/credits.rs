use super::*;

#[derive(Clone, Default)]
pub struct Modal {
    pub track: Track,
    pub data: Option<TrackCredits>,
    pub error: bool,
    pub opened: f64,
    pub closing: Option<f64>,
}

impl Desk {
    pub fn open_credits(&mut self, ctx: &mut Context, track: Track) {
        if track.uri.is_empty() {
            return;
        }
        self.v.credits = Some(Modal {
            track: track.clone(),
            opened: ctx.time,
            ..Default::default()
        });
        self.jobs.credits(track.uri.clone());
        ctx.request_repaint();
    }

    pub fn credits_modal(&mut self, ctx: &mut Context) {
        let Some(mut m) = self.v.credits.take() else {
            return;
        };
        let reduce = self.extra.reduce;
        let now = ctx.time;
        let closing = m.closing.is_some();
        let t = if reduce {
            if closing {
                0.
            } else {
                1.
            }
        } else if let Some(closed) = m.closing {
            (1. - stage::phase(now, closed, 0.20)).clamp(0., 1.)
        } else {
            stage::phase(now, m.opened, 0.24)
        };
        if closing && t <= 0.001 {
            return;
        }
        if t < 1. {
            ctx.request_repaint();
        }
        let screen = ctx.screen;
        #[cfg(target_os = "android")]
        let (area, pad, corner) = {
            let (st, sb, sl, sr) = crate::android::safe_insets(ctx.pixels_per_point);
            let top = st.max(12.);
            let bot = sb.max(12.);
            let safe = rect(
                screen.left() + sl,
                screen.top() + top,
                (screen.width() - sl - sr).max(200.),
                (screen.height() - top - bot).max(240.),
            );
            let w = (safe.width() - 28.).clamp(260., 460.);
            let h = (safe.height() - 48.).clamp(280., 620.);
            (Rect::from_center_size(safe.center(), vec2(w, h)), 18., 26.)
        };
        #[cfg(not(target_os = "android"))]
        let (area, pad, corner) = {
            let w = (screen.width() - 80.).clamp(480., 680.);
            let h = (screen.height() - 110.).clamp(420., 640.);
            (Rect::from_center_size(screen.center(), vec2(w, h)), 24., 30.)
        };
        let block = ctx.layer(Id::new("credits-scrim"), Order::Modal);
        ctx.interact(
            Id::new("credits-block"),
            screen,
            screen,
            block,
            Sense::Click,
        );
        {
            let mut p = ctx.painter(block, screen);
            if !reduce && t > 0.01 {
                p.blur(screen, 0., 16. * t);
            }
            p.fill(screen, 0., Color::black(if cfg!(target_os = "android") { 0.56 * t } else { 0.44 * t }));
        }
        let outside = !closing && ctx.pressed_outside(area);
        let escape = ctx.input.take_key(Key::Escape);
        let mut close = outside || escape;
        let mut retry = false;
        let mut open_uri: Option<String> = None;
        let panel_rect = area.scale_from_center(1. - 0.05 * (1. - t), 1. - 0.05 * (1. - t));
        ctx.clear_focus_list();
        Panel::new(("credits-modal", m.opened.to_bits()), panel_rect)
            .presence(t)
            .order(Order::Popup)
            .padding(pad)
            .corner(corner)
            .show(ctx, |ui| {
                ui.opacity = t;
                let full = ui.available();
                let head = row(ui, 38.);
                text(
                    ui,
                    sub(head, 0., 0., head.width() - 48., 38.),
                    tr("Credits"),
                    23.,
                    Weight::Bold,
                    WHITE,
                );
                if icon(
                    ui,
                    "credits-close",
                    sub(head, head.width() - 38., 0., 38., 38.),
                    Icon::Close,
                    tr("Close"),
                    false,
                ) {
                    close = true;
                }
                let title_row = row(ui, 25.);
                text(ui, title_row, item_title(&m.track.uri, &m.track.title), 16., Weight::Semibold, WHITE);
                let artist_row = row(ui, 22.);
                text(
                    ui,
                    artist_row,
                    i18n::label(&m.track.artist_names),
                    13.5,
                    Weight::Regular,
                    MUTED,
                );
                ui.space(5.);
                if !m.track.uri.starts_with("spotify:track:") {
                    let a = row(ui, 72.);
                    center(
                        ui,
                        a,
                        tr("Credits are available for Spotify tracks."),
                        14.,
                        Weight::Regular,
                        MUTED,
                    );
                    return;
                }
                let Some(data) = m.data.as_ref() else {
                    if m.error {
                        let a = row(ui, 56.);
                        center(
                            ui,
                            a,
                            tr("Credits unavailable"),
                            17.,
                            Weight::Semibold,
                            WHITE,
                        );
                        let r = row(ui, 44.);
                        if pill(
                            ui,
                            "credits-retry",
                            Rect::from_center_size(r.center(), vec2(112., 36.)),
                            tr("Retry"),
                            Some(Icon::Repeat),
                            false,
                        ) {
                            retry = true;
                        }
                        ui.space(8.);
                    } else {
                        spinner(ui, full.center() + vec2(0., 40.), 1.);
                    }
                    return;
                };
                if data.groups.is_empty() {
                    let a = row(ui, 72.);
                    center(
                        ui,
                        a,
                        tr("No credits available"),
                        15.,
                        Weight::Regular,
                        MUTED,
                    );
                    return;
                }
                let list_h = if cfg!(target_os = "android") {
                    ui.available_height().max(120.)
                } else {
                    (ui.available_height() - 28.).max(120.)
                };
                ScrollArea::new()
                    .id("credits-list")
                    .height(list_h)
                    .fade(8., 20.)
                    .show(ui, |ui| {
                        ui.spacing = 0.;
                        for (gi, group) in data.groups.iter().enumerate() {
                            ui.space(if gi == 0 { 4. } else { 10. });
                            let gh = row(ui, 24.);
                            text(ui, gh, &group.name, 12.5, Weight::Bold, accent_color());
                            for (pi, person) in group.people.iter().enumerate() {
                                let has_role = !person.role.is_empty();
                                #[cfg(target_os = "android")]
                                let rh = if has_role { 50. } else { 42. };
                                #[cfg(not(target_os = "android"))]
                                let rh = 38.;
                                let b = row(ui, rh);
                                let key = ("credit-row", gi, pi);
                                let clickable = person
                                    .uri
                                    .as_deref()
                                    .is_some_and(|u| u.starts_with("spotify:artist:"));
                                let (r, h) = hit(ui, key, b, &person.name);
                                ui.painter().fill(b, 11., tone(0.075 * h));
                                let name_color = if clickable {
                                    muted_color().lerp(WHITE, h).lerp(accent_color(), h * 0.45)
                                } else {
                                    WHITE
                                };
                                #[cfg(target_os = "android")]
                                {
                                    let inner_w = (b.width() - 20.).max(40.);
                                    if has_role {
                                        text(
                                            ui,
                                            sub(b, 10., 6., inner_w, 20.),
                                            &person.name,
                                            14.5,
                                            Weight::Semibold,
                                            name_color,
                                        );
                                        text(
                                            ui,
                                            sub(b, 10., 26., inner_w, 18.),
                                            &person.role,
                                            12.5,
                                            Weight::Regular,
                                            MUTED,
                                        );
                                    } else {
                                        text(
                                            ui,
                                            sub(b, 10., 0., inner_w, rh),
                                            &person.name,
                                            14.5,
                                            Weight::Semibold,
                                            name_color,
                                        );
                                    }
                                }
                                #[cfg(not(target_os = "android"))]
                                {
                                    text(
                                        ui,
                                        sub(b, 12., 0., b.width() * 0.55, 38.),
                                        &person.name,
                                        14.5,
                                        Weight::Semibold,
                                        name_color,
                                    );
                                    if has_role {
                                        let rr = sub(
                                            b,
                                            b.width() * 0.56,
                                            0.,
                                            b.width() * 0.44 - 12.,
                                            38.,
                                        );
                                        let l = ui.layout_text(
                                            &person.role,
                                            &TextStyle::new(13.5).weight(Weight::Regular),
                                        );
                                        let x = (rr.right() - l.size.x).max(rr.left());
                                        ui.painter().text(
                                            vec2(x, rr.center().y - l.size.y * 0.5),
                                            &l,
                                            MUTED,
                                        );
                                    }
                                }
                                if clickable && r.clicked() {
                                    open_uri = person.uri.clone();
                                }
                            }
                        }
                        if !data.sources.is_empty() {
                            ui.space(10.);
                            let src = tf(
                                "Source: {sources}",
                                &[("sources", &data.sources.join(" · "))],
                            );
                            #[cfg(target_os = "android")]
                            {
                                let l = clamp(
                                    ui,
                                    &src,
                                    12.5,
                                    Weight::Regular,
                                    (ui.available_width() - 4.).max(40.),
                                    3,
                                );
                                let s = row(ui, l.size.y.max(20.));
                                ui.painter().text(s.min, &l, FAINT);
                            }
                            #[cfg(not(target_os = "android"))]
                            {
                                let s = row(ui, 24.);
                                text(ui, s, &src, 12.5, Weight::Regular, FAINT);
                            }
                        }
                    });
            });
        if let Some(uri) = open_uri {
            close = true;
            self.v.expanded = false;
            self.open(ctx, &uri);
        }
        if retry {
            self.jobs.credits(m.track.uri.clone());
            m.data = None;
            m.error = false;
            self.v.credits = Some(m);
            return;
        }
        if close && !closing {
            m.closing = Some(now);
        }
        self.v.credits = Some(m);
    }
}
