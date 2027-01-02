//! The dialogs that ask for something or confirm it.
use super::*;

pub(super) fn sign_out_dialog(
    ctx: &mut Context,
    opened: f64,
    t: f32,
    presence: f32,
    closing: bool,
    escape: bool,
) -> Option<bool> {
    let screen = ctx.screen;
    let max_w = (screen.width() - 24.).max(260.);
    let max_h = (screen.height() - 48.).max(200.);
    let w = max_w.min(506.);
    let narrow = w < 460.;
    let pad = if narrow { 22. } else { 28. };
    let corner = if narrow { 28. } else { 36. };
    let title_size = if narrow { 22. } else { 30. };
    let title_h = if narrow { 30. } else { 38. };
    let btn_h = if narrow { 48. } else { 54. };
    let btn_font = if narrow { 16. } else { 17. };
    let title = tr("Sign out of Mystify?");
    let subtitle = tr("Playback will stop and you’ll be signed out on this device.");
    let inner_w = (w - pad * 2.).max(160.);
    let sub_layout = narrow.then(|| {
        ctx.text.layout(
            subtitle,
            &TextStyle::new(14.)
                .weight(Weight::Medium)
                .wrap(inner_w)
                .align(TextAlign::Center),
        )
    });
    let sub_h = sub_layout.as_ref().map_or(24., |l| l.size.y.max(24.));
    let h = if narrow {
        (pad * 2. + title_h + 6. + sub_h + 20. + btn_h)
            .max(190.)
            .min(max_h)
    } else {
        200_f32.min(max_h)
    };
    let area = Rect::from_center_size(screen.center(), vec2(w, h));
    let layer = ctx.layer(Id::new("sign-out-scrim"), Order::Modal);
    ctx.interact(
        Id::new("sign-out-block"),
        screen,
        screen,
        layer,
        Sense::Click,
    );
    let dismiss = escape || ctx.pressed_outside(area);
    if !ctx.theme.reduce_motion && ctx.quality != Quality::Low && t > 0.01 {
        ctx.painter(layer, screen).blur(screen, 0., 8. * t);
    }
    ctx.painter(layer, screen)
        .fill(screen, 0., Color::black(0.42 * t));
    let offset = 1. - presence;
    let panel = area.scale_from_center(1. - 0.08 * offset, 1. - 0.12 * offset);
    Panel::new("sign-out", panel)
        .order(Order::Popup)
        .presence(presence)
        .corner(corner)
        .padding(pad)
        .show(ctx, |ui| {
            if closing || dismiss {
                freeze_menu(ui);
            }
            let a = ui.available();
            center(
                ui,
                sub(a, 0., 0., a.width(), title_h),
                title,
                title_size,
                Weight::Bold,
                WHITE,
            );
            if let Some(laid) = sub_layout.as_ref() {
                ui.painter().text(
                    vec2(a.center().x - laid.size.x * 0.5, a.top() + title_h + 6.),
                    laid,
                    muted_color(),
                );
            } else {
                center(
                    ui,
                    sub(a, 0., 39., a.width(), 24.),
                    subtitle,
                    14.,
                    Weight::Medium,
                    MUTED,
                );
            }
            let w = (a.width() - 12.) * 0.5;
            let cancel = rect(a.left(), a.bottom() - btn_h, w, btn_h);
            let confirm = cancel.translate(vec2(w + 12., 0.));
            if ui.enabled && ui.ctx.time > opened && !ui.ctx.shows_focus(ui.make_id("sign-out")) {
                ui.ctx.set_focus(Some(ui.make_id("update-secondary")));
            }
            let cancelled = updater::update_secondary(ui, cancel, tr("Cancel"));
            let (r, hover) = hit(ui, "sign-out", confirm, tr("Sign out"));
            let body = confirm.shrink(press(ui, &r) * 1.5);
            let red = Color::hex(0xff485c);
            {
                let mut p = ui.painter();
                p.shadow(body, Corner::Capsule, 15., red.fade(0.2 + 0.12 * hover));
                p.gradient(
                    body,
                    Corner::Capsule,
                    Color::hex(0xf74458).lerp(Color::hex(0xff5869), hover),
                    Color::hex(0xcc1d3d).lerp(Color::hex(0xe82948), hover),
                    vec2(0.12, 1.),
                );
                p.stroke(body, Corner::Capsule, 1., tone(0.22));
            }
            center(ui, body, tr("Sign out"), btn_font, Weight::Bold, Color::WHITE);
            if dismiss || cancelled {
                Some(false)
            } else if r.clicked() {
                Some(true)
            } else {
                None
            }
        })
}

fn buttons(ui: &mut Ui, a: Rect, ok: &str, close: &mut bool) -> bool {
    let max_btn = ((a.width() - 12.) * 0.5).max(80.);
    let w = button_width(ui, ok, 14., 32., 114.).min(max_btn);
    let b = rect(a.right() - w, a.bottom() - 39., w, 39.);
    if pill(
        ui,
        "cancel",
        b.translate(vec2(-w - 12., 0.)),
        tr("Cancel"),
        None,
        false,
    ) {
        *close = true
    }
    pill(ui, "confirm", b, ok, None, true)
}

/// Asks before a song goes into a playlist that may have it already.
pub(super) fn add_dialog(
    ui: &mut Ui,
    a: Rect,
    item: &LibraryItem,
    track: &Track,
    status: AddCheck,
    close: &mut bool,
) -> Option<Do> {
    let title = match status {
        AddCheck::Checking => tr("Checking playlist…"),
        AddCheck::Duplicate => tr("Already in this playlist"),
        _ => tr("Couldn’t check every song"),
    };
    heading(ui, title);
    let body = tf("{song} · {playlist}", &[("song", &track.title), ("playlist", &item.name)]);
    para(ui, &ellipsize(&body, 96));
    if status == AddCheck::Checking {
        let w = 114_f32.min(a.width());
        let b = rect(a.right() - w, a.bottom() - 39., w, 39.);
        if pill(ui, "cancel-check", b, tr("Cancel"), None, false) {
            *close = true;
        }
        None
    } else {
        buttons(ui, a, tr("Add anyway"), close)
            .then(|| Do::Change(Change::Add(item.uri.clone(), track.clone(), item.name.clone())))
    }
}

impl Desk {
    pub(super) fn edit_dialog(
        &mut self,
        ui: &mut Ui,
        a: Rect,
        uri: &str,
        name: &mut String,
        desc: &mut String,
        folder: bool,
        close: &mut bool,
    ) -> Option<Do> {
        let create = uri.is_empty();
        heading(
            ui,
            match (create, folder) {
                (true, true) => tr("Create folder"),
                (true, false) => tr("Create playlist"),
                (false, true) => tr("Rename folder"),
                _ => tr("Edit playlist"),
            },
        );
        let r = ui.add(TextEdit::new(name).width(a.width()).hint(tr("Name")));
        if self.v.menu_focus {
            ui.ctx.set_focus(Some(r.id));
            self.v.menu_focus = false;
        }
        if !folder && !create {
            ui.add(
                TextEdit::new(desc)
                    .width(a.width())
                    .rows(3)
                    .hint(tr("Description")),
            );
        }
        let ok = if create { tr("Create") } else { tr("Save") };
        if !buttons(ui, a, ok, close) || name.trim().is_empty() {
            return None;
        }
        Some(Do::Change(if create {
            Change::Create(name.trim().into(), folder)
        } else {
            Change::Edit(uri.into(), name.trim().into(), desc.trim().into())
        }))
    }

    pub(super) fn message_dialog(&mut self, ui: &mut Ui, a: Rect, m: &Menu, close: &mut bool) {
        let Message { run, title, from, body, sections, buttons, progress } = m else { return };
        heading(ui, title);
        let mut top = a.top() + 42.;
        if let Some(p) = *progress {
            let p = p.clamp(0., 1.);
            let bar = rect(a.left(), top + 4., a.width(), 8.);
            ui.painter().fill(bar, Corner::Capsule, tone(0.10));
            if p > 0.001 {
                ui.painter().fill(rect(bar.left(), bar.top(), (bar.width() * p).max(8.), bar.height()), Corner::Capsule, accent_color());
            }
            top += 22.;
        }
        let shown = rect(a.left(), top, a.width(), (a.height() - (top - a.top()) - 52.).max(40.));
        ui.in_rect("message", shown, |ui| {
            ScrollArea::new().show(ui, |ui| {
                for line in body.lines() {
                    if line.trim().is_empty() { ui.space(6.) } else { para(ui, line) }
                }
                for sec in sections.iter() {
                    if !sec.heading.is_empty() {
                        ui.space(8.);
                        let r = row(ui, 24.);
                        text(ui, r, &sec.heading, 14.5, Weight::Bold, WHITE);
                    }
                    if !sec.text.is_empty() {
                        for line in sec.text.lines() {
                            if line.trim().is_empty() { ui.space(4.) } else { para(ui, line) }
                        }
                    }
                    for item in &sec.items {
                        let r = row(ui, 22.);
                        text(ui, sub(r, 8., 0., (r.width() - 8.).max(20.), 22.), item, 13., Weight::Regular, MUTED);
                    }
                }
            })
        });
        let close_w = button_width(ui, tr("Close"), 14., 32., 88.);
        let mut widths: Vec<f32> = if run.is_some() {
            buttons
                .iter()
                .rev()
                .take(4)
                .map(|btn| button_width(ui, &btn.label, 13.5, 28., 84.).min(168.))
                .collect()
        } else {
            Vec::new()
        };
        let total_w = close_w + widths.iter().map(|w| w + 8.).sum::<f32>();
        let eff_close_w = if total_w > a.width() && total_w > 0. {
            let scale = (a.width() - (widths.len() as f32) * 8.).max(60.)
                / (close_w + widths.iter().sum::<f32>()).max(1.);
            for w in &mut widths {
                *w = (*w * scale).max(52.);
            }
            (close_w * scale).max(60.).min(a.width())
        } else {
            close_w
        };
        let mut x = a.right();
        let by = a.bottom() - 39.;
        x -= eff_close_w;
        if pill(ui, "close", rect(x, by, eff_close_w, 39.), tr("Close"), None, buttons.is_empty()) {
            *close = true
        }
        if let Some(run_id) = *run {
            for (btn, w) in buttons.iter().rev().take(4).zip(widths) {
                x -= w + 8.;
                let old_enabled = std::mem::replace(&mut ui.enabled, !btn.disabled);
                let clicked = if btn.danger {
                    outline(ui, ("modal-btn", &btn.id), rect(x, by + 2., w, 35.), &btn.label)
                } else {
                    pill(ui, ("modal-btn", &btn.id), rect(x, by, w, 39.), &btn.label, None, btn.primary)
                };
                ui.enabled = old_enabled;
                if clicked {
                    self.extensions.press_modal(run_id, &btn.id);
                }
            }
        }
        let left_w = (x - a.left() - 10.).max(0.);
        if left_w > 30. {
            text(ui, rect(a.left(), by, left_w, 39.), from, 12.5, Weight::Medium, FAINT);
        }
    }

    /// Confirms removing something from the library or clearing the cache.
    pub(super) fn confirm_dialog(&mut self, ui: &mut Ui, a: Rect, m: &Menu, close: &mut bool) -> Option<Do> {
        let (label, body, ok) = match m {
            Delete(u, n) => (
                tr("Remove from library?"),
                if u.contains(":folder:") {
                    tf("Delete “{name}” and all playlists inside this folder?", &[("name", n)])
                } else {
                    tf("Remove “{name}” from your library?", &[("name", n)])
                },
                tr("Delete"),
            ),
            RemoveDownload(_, n) => (
                tr("Remove download?"),
                tf("Remove offline download for “{name}”?", &[("name", n)]),
                tr("Remove"),
            ),
            _ => (
                tr("Clear audio cache?"),
                tr("Downloaded audio will be fetched again as needed. Local files are kept.").into(),
                tr("Clear"),
            ),
        };
        heading(ui, label);
        para(ui, &ellipsize(&body, 120));
        if !buttons(ui, a, ok, close) {
            return None;
        }
        *close = true;
        if let Delete(u, _) = m {
            return Some(Do::Change(Change::Delete(u.clone())));
        }
        if let RemoveDownload(u, _) = m {
            return Some(Do::DownloadRemove(u.clone()));
        }
        self.jobs.cache(true);
        None
    }
}

pub(super) fn profile_disclaimer() -> &'static str {
    tr("By proceeding, you agree to give Spotify access to the image you choose to upload. Please make sure you have the right to upload the image.")
}

impl Desk {
    pub(super) fn profile_dialog(&mut self, ui: &mut Ui, m: &mut Menu, close: &mut bool) {
        let ProfileEdit { username, name, original, avatar, saving, error } = m else { return };
        let head_row = row(ui, 34.);
        text(
            ui,
            sub(head_row, 0., 0., (head_row.width() - 40.).max(40.), 34.),
            tr("Profile details"),
            20.,
            Weight::Bold,
            WHITE,
        );
        if icon(
            ui,
            "profile-edit-close",
            sub(head_row, head_row.width() - 34., 0., 34., 34.),
            Icon::Close,
            tr("Close"),
            false,
        ) {
            *close = true;
        }
        ui.space(8.);

        let avail_w = ui.available_width();
        let compact = avail_w < 360.;
        let stacked = avail_w < 280.;
        let disc = profile_disclaimer();
        let disc_h = ui
            .layout_text(disc, &TextStyle::new(14.).wrap(avail_w.max(120.)))
            .size
            .y;
        let body_h = if stacked {
            if *error { 214. } else { 188. }
        } else if compact {
            if *error { 128. } else { 112. }
        } else {
            144.
        };
        let needed_h = 10. + body_h + 20. + disc_h;
        let use_scroll = needed_h > ui.available_height() + 2.;

        let mut draw_body = |ui: &mut Ui| {
            let body = row(ui, body_h);
            let (avatar_rect, input_rect, save_rect, error_rect) = if stacked {
                let sz = 80.;
                let av = sub(body, ((body.width() - sz) * 0.5).max(0.), 2., sz, sz);
                let bw = body.width();
                let inp = sub(body, 0., 94., bw, 46.);
                let sw = 92_f32.min(bw);
                let sv = sub(body, bw - sw, 150., sw, 38.);
                let err = sub(body, 0., 192., bw, 22.);
                (av, inp, sv, err)
            } else if compact {
                let sz = 84.;
                let av = sub(body, 0., 6., sz, sz);
                let bx = sz + 14.;
                let bw = (body.width() - bx).max(120.);
                let inp = sub(body, bx, 4., bw, 46.);
                let sw = 92_f32.min(bw);
                let sv = sub(body, bx + bw - sw, 60., sw, 38.);
                let err = sub(body, 0., 106., body.width(), 22.);
                (av, inp, sv, err)
            } else {
                let av = sub(body, 0., 6., 120., 120.);
                let bx = 140.;
                let bw = (body.width() - bx).max(120.);
                let inp = sub(body, bx, 8., bw, 46.);
                let sw = 92.;
                let sv = sub(body, bx + bw - sw, 66., sw, 36.);
                let err = sub(body, bx, 112., bw, 24.);
                (av, inp, sv, err)
            };
            self.cover(ui, avatar_rect, avatar, true, Icon::User);
            let bw = input_rect.width();
            let r = ui.in_rect(("profile-edit-name", username.as_str()), input_rect, |ui| {
                ui.add(TextEdit::new(name).width(bw).hint(tr("Name")))
            });
            if self.v.menu_focus {
                ui.ctx.set_focus(Some(r.id));
                self.v.menu_focus = false;
            }
            let valid = !name.trim().is_empty()
                && name.trim() != original.as_str()
                && !*saving
                && !*close;
            let old = ui.enabled;
            ui.enabled = old && valid;
            let label = if *saving { tr("Saving…") } else { tr("Save") };
            let save = pill(ui, "profile-edit-save", save_rect, label, None, false);
            ui.enabled = old;
            if save && valid {
                *saving = true;
                *error = false;
                self.jobs
                    .set_profile_name(username.clone(), name.trim().to_string());
                ui.ctx.request_repaint();
            }
            if *error {
                text(
                    ui,
                    error_rect,
                    tr("Couldn’t update profile. Try again."),
                    12.5,
                    Weight::Regular,
                    PINK,
                );
            }
            ui.space(10.);
            para(ui, disc);
        };

        if use_scroll {
            ScrollArea::new().show(ui, |ui| draw_body(ui));
        } else {
            draw_body(ui);
        }
    }

    pub(super) fn import_dialog(&mut self, ui: &mut Ui, m: &mut Menu, close: &mut bool) {
        let ImportModal { items, index } = m else { return };
        let head_row = row(ui, 34.);
        text(
            ui,
            sub(head_row, 0., 0., (head_row.width() - 40.).max(40.), 34.),
            tr("Import to your Library"),
            20.,
            Weight::Bold,
            WHITE,
        );
        if icon(
            ui,
            "import-modal-close",
            sub(head_row, head_row.width() - 34., 0., 34., 34.),
            Icon::Close,
            tr("Close"),
            false,
        ) {
            *close = true;
        }
        ui.space(8.);

        let quota_line = self
            .v
            .import_quota
            .as_ref()
            .map(crate::session::format_import_quota);
        let avail_w = ui.available_width();
        let narrow = avail_w < 480.;

        if items.is_empty() {
            if !narrow {
                let body = row(ui, 232.);
                let left = sub(body, 0., 0., 224., 224.);
                ui.painter().fill(left, 14., tone(0.05));
                let circle = Rect::from_center_size(left.center(), Vec2::splat(88.));
                let acc = accent_color();
                ui.painter().fill(circle, Corner::Capsule, acc.fade(0.14));
                ui.painter().stroke(circle, Corner::Capsule, 2.5, acc);
                ui.painter().icon(left.center(), 38., Icon::Upload, acc);

                let rx = 248.;
                let rw = (body.width() - rx).max(160.);
                text(
                    ui,
                    sub(body, rx, 22., rw, 52.),
                    tr("Add local files to your Library"),
                    19.,
                    Weight::Bold,
                    WHITE,
                );
                let note = clamp(
                    ui,
                    tr("Imported files are private by default, which means they're not visible to others on Spotify. Select up to 10 audio files at a time."),
                    13.,
                    Weight::Regular,
                    rw,
                    4,
                );
                ui.painter().text(vec2(body.min.x + rx, body.min.y + 78.), &note, MUTED);

                if let Some(qtext) = &quota_line {
                    text(
                        ui,
                        sub(body, rx, 148., rw, 22.),
                        qtext,
                        12.5,
                        Weight::Medium,
                        MUTED,
                    );
                }

                let pick_w = button_width(ui, tr("Select files"), 14., 52., 148.);
                if pill(
                    ui,
                    "import-select-files",
                    sub(body, rx, 178., pick_w, 38.),
                    tr("Select files"),
                    Some(Icon::Upload),
                    true,
                ) {
                    self.jobs.pick_import_audio();
                }
            } else {
                ScrollArea::new().show(ui, |ui| {
                    let w = ui.available_width();
                    let hero = row(ui, 104.);
                    ui.painter().fill(hero, 14., tone(0.05));
                    let circle = Rect::from_center_size(hero.center(), Vec2::splat(72.));
                    let acc = accent_color();
                    ui.painter().fill(circle, Corner::Capsule, acc.fade(0.14));
                    ui.painter().stroke(circle, Corner::Capsule, 2.5, acc);
                    ui.painter().icon(hero.center(), 32., Icon::Upload, acc);

                    let heading_layout = clamp(
                        ui,
                        tr("Add local files to your Library"),
                        18.,
                        Weight::Bold,
                        w,
                        2,
                    );
                    let hr = row(ui, heading_layout.size.y.max(24.));
                    ui.painter().text(hr.min, &heading_layout, WHITE);

                    let note = clamp(
                        ui,
                        tr("Imported files are private by default, which means they're not visible to others on Spotify. Select up to 10 audio files at a time."),
                        13.,
                        Weight::Regular,
                        w,
                        5,
                    );
                    let nr = row(ui, note.size.y.max(20.));
                    ui.painter().text(nr.min, &note, MUTED);

                    if let Some(qtext) = &quota_line {
                        let qr = row(ui, 20.);
                        text(ui, qr, qtext, 12.5, Weight::Medium, MUTED);
                    }

                    ui.space(4.);
                    let pick_w = button_width(ui, tr("Select files"), 14., 52., 148.).min(w);
                    let br = row(ui, 40.);
                    let btn = Rect::from_center_size(br.center(), vec2(pick_w, 38.));
                    if pill(
                        ui,
                        "import-select-files",
                        btn,
                        tr("Select files"),
                        Some(Icon::Upload),
                        true,
                    ) {
                        self.jobs.pick_import_audio();
                    }
                });
            }
            return;
        }

        if *index >= items.len() {
            *index = items.len().saturating_sub(1);
        }
        let total = items.len();
        let cur_idx = *index;
        let can_add = total < crate::session::MAX_IMPORT_BATCH;
        let mut remove_current = false;
        let mut remove_photo = false;
        let mut pick_photo = false;
        let mut add_more = false;
        let mut start_import = false;

        if !narrow {
            let body = row(ui, 356.);
            let lw = 200.;
            let left = sub(body, 0., 0., lw, 348.);
            ui.painter().fill(left, 14., tone(0.04));

            // Cover preview + photo controls + item actions + pager on the left.
            let art_r = sub(left, 25., 16., 150., 150.);
            self.cover(ui, art_r, &items[cur_idx].cover_art, false, Icon::Music);

            let photo_btn_w = 150.;
            if pill(
                ui,
                ("import-choose-photo", cur_idx),
                sub(left, 25., 174., photo_btn_w, 30.),
                tr("Choose photo"),
                None,
                false,
            ) {
                pick_photo = true;
            }
            if items[cur_idx].cover_bytes.is_some()
                && pill(
                    ui,
                    ("import-remove-photo", cur_idx),
                    sub(left, 25., 210., photo_btn_w, 28.),
                    tr("Remove photo"),
                    None,
                    false,
                )
            {
                remove_photo = true;
            }

            let action_y = 248.;
            if pill(
                ui,
                ("import-remove-item", cur_idx),
                sub(left, 25., action_y, 72., 30.),
                tr("Remove"),
                None,
                false,
            ) {
                remove_current = true;
            }
            let old_en = ui.enabled;
            ui.enabled = old_en && can_add;
            if pill(
                ui,
                "import-add-more",
                sub(left, 103., action_y, 72., 30.),
                tr("Add"),
                Some(Icon::Plus),
                false,
            ) && can_add
            {
                add_more = true;
            }
            ui.enabled = old_en;

            // Pager: < 1 of N >
            let pager_y = 304.;
            if cur_idx > 0
                && icon(
                    ui,
                    "import-prev",
                    sub(left, 24., pager_y, 28., 28.),
                    Icon::ChevronLeft,
                    tr("Previous"),
                    false,
                )
            {
                *index = cur_idx - 1;
            }
            let page_lbl = format!("{} of {}", cur_idx + 1, total);
            center(
                ui,
                sub(left, 56., pager_y, 88., 28.),
                &page_lbl,
                13.,
                Weight::Semibold,
                WHITE,
            );
            if cur_idx + 1 < total
                && icon(
                    ui,
                    "import-next",
                    sub(left, 148., pager_y, 28., 28.),
                    Icon::ChevronRight,
                    tr("Next"),
                    false,
                )
            {
                *index = cur_idx + 1;
            }

            // Right column: official Spotify fields (Title, Description, Explicit, Import to).
            let rx = lw + 20.;
            let rw = (body.width() - rx).max(200.);
            let item = &mut items[cur_idx];

            text(ui, sub(body, rx, 0., rw, 18.), tr("Title"), 12.5, Weight::Semibold, WHITE);
            self.v.editing |= ui
                .in_rect(("import-title", cur_idx), sub(body, rx, 22., rw, 38.), |ui| {
                    ui.add(TextEdit::new(&mut item.title).width(rw).hint(tr("Title"))).focused
                });

            text(ui, sub(body, rx, 72., rw, 18.), tr("Description"), 12.5, Weight::Semibold, WHITE);
            self.v.editing |= ui
                .in_rect(("import-desc", cur_idx), sub(body, rx, 94., rw, 38.), |ui| {
                    ui.add(
                        TextEdit::new(&mut item.description)
                            .width(rw)
                            .hint(tr("Add a description…")),
                    )
                    .focused
                });

            // Explicit content toggle + subtitle
            text(
                ui,
                sub(body, rx, 148., rw - 60., 20.),
                tr("Contains explicit content"),
                13.5,
                Weight::Semibold,
                WHITE,
            );
            let exp_note = clamp(
                ui,
                tr("This file contains explicit language or mature themes that are not suitable for younger listeners."),
                12.,
                Weight::Regular,
                rw - 64.,
                3,
            );
            ui.painter().text(vec2(body.min.x + rx, body.min.y + 170.), &exp_note, MUTED);
            ui.in_rect(
                ("import-explicit", cur_idx),
                sub(body, rx + rw - 52., 160., 52., 32.),
                |ui| {
                    ui.add(Toggle::new(&mut item.is_explicit).scale(0.86).tint(accent_color()));
                },
            );

            // Destination + quota info + Import button
            text(ui, sub(body, rx, 232., rw, 18.), tr("Import to"), 12.5, Weight::Semibold, WHITE);
            text(ui, sub(body, rx, 254., rw, 20.), tr("Local Files"), 13.5, Weight::Medium, MUTED);
            if let Some(qtext) = &quota_line {
                text(
                    ui,
                    sub(body, rx, 280., rw, 20.),
                    qtext,
                    12.5,
                    Weight::Medium,
                    MUTED,
                );
            }
            let imp_label = if total == 1 {
                tr("Import").to_string()
            } else {
                format!("{} ({total})", tr("Import"))
            };
            let imp_w = button_width(ui, &imp_label, 14., 46., 136.);
            let can_import = !self.v.importing_local && !items.is_empty();
            let old_en = ui.enabled;
            ui.enabled = old_en && can_import;
            if pill(
                ui,
                "import-submit",
                sub(body, rx + rw - imp_w, 308., imp_w, 38.),
                &imp_label,
                Some(Icon::Upload),
                true,
            ) && can_import
            {
                start_import = true;
            }
            ui.enabled = old_en;
        } else {
            ScrollArea::new().show(ui, |ui| {
                let w = ui.available_width();
                let stacked_art = w < 260.;
                let has_cover = items[cur_idx].cover_bytes.is_some();
                let card_h = if stacked_art {
                    if has_cover { 256. } else { 220. }
                } else {
                    158.
                };
                let card = row(ui, card_h);
                ui.painter().fill(card, 14., tone(0.04));

                if stacked_art {
                    let art_sz = 92.;
                    let art_r = sub(card, ((card.width() - art_sz) * 0.5).max(0.), 12., art_sz, art_sz);
                    self.cover(ui, art_r, &items[cur_idx].cover_art, false, Icon::Music);
                    let cw = (card.width() - 24.).max(80.);
                    let mut y = 112.;
                    if pill(
                        ui,
                        ("import-choose-photo", cur_idx),
                        sub(card, 12., y, cw, 30.),
                        tr("Choose photo"),
                        None,
                        false,
                    ) {
                        pick_photo = true;
                    }
                    y += 36.;
                    if has_cover
                        && pill(
                            ui,
                            ("import-remove-photo", cur_idx),
                            sub(card, 12., y, cw, 28.),
                            tr("Remove photo"),
                            None,
                            false,
                        )
                    {
                        remove_photo = true;
                    }
                    if has_cover {
                        y += 34.;
                    }
                    let bw = ((cw - 8.) * 0.5).max(40.);
                    if pill(
                        ui,
                        ("import-remove-item", cur_idx),
                        sub(card, 12., y, bw, 30.),
                        tr("Remove"),
                        None,
                        false,
                    ) {
                        remove_current = true;
                    }
                    let old_en = ui.enabled;
                    ui.enabled = old_en && can_add;
                    if pill(
                        ui,
                        "import-add-more",
                        sub(card, 12. + bw + 8., y, bw, 30.),
                        tr("Add"),
                        Some(Icon::Plus),
                        false,
                    ) && can_add
                    {
                        add_more = true;
                    }
                    ui.enabled = old_en;
                } else {
                    let art_r = sub(card, 12., 12., 92., 92.);
                    self.cover(ui, art_r, &items[cur_idx].cover_art, false, Icon::Music);
                    let cx = 116.;
                    let cw = (card.width() - cx - 12.).max(120.);
                    if pill(
                        ui,
                        ("import-choose-photo", cur_idx),
                        sub(card, cx, 12., cw, 30.),
                        tr("Choose photo"),
                        None,
                        false,
                    ) {
                        pick_photo = true;
                    }
                    let action_y = if has_cover {
                        if pill(
                            ui,
                            ("import-remove-photo", cur_idx),
                            sub(card, cx, 48., cw, 28.),
                            tr("Remove photo"),
                            None,
                            false,
                        ) {
                            remove_photo = true;
                        }
                        82.
                    } else {
                        50.
                    };
                    let bw = ((cw - 8.) * 0.5).max(52.);
                    if pill(
                        ui,
                        ("import-remove-item", cur_idx),
                        sub(card, cx, action_y, bw, 30.),
                        tr("Remove"),
                        None,
                        false,
                    ) {
                        remove_current = true;
                    }
                    let old_en = ui.enabled;
                    ui.enabled = old_en && can_add;
                    if pill(
                        ui,
                        "import-add-more",
                        sub(card, cx + bw + 8., action_y, bw, 30.),
                        tr("Add"),
                        Some(Icon::Plus),
                        false,
                    ) && can_add
                    {
                        add_more = true;
                    }
                    ui.enabled = old_en;
                }

                // Pager centered at the bottom of the card.
                let pager_y = card_h - 38.;
                let mid_x = card.width() * 0.5;
                if cur_idx > 0
                    && icon(
                        ui,
                        "import-prev",
                        sub(card, mid_x - 74., pager_y, 28., 28.),
                        Icon::ChevronLeft,
                        tr("Previous"),
                        false,
                    )
                {
                    *index = cur_idx - 1;
                }
                let page_lbl = format!("{} of {}", cur_idx + 1, total);
                center(
                    ui,
                    sub(card, mid_x - 42., pager_y, 84., 28.),
                    &page_lbl,
                    13.,
                    Weight::Semibold,
                    WHITE,
                );
                if cur_idx + 1 < total
                    && icon(
                        ui,
                        "import-next",
                        sub(card, mid_x + 46., pager_y, 28., 28.),
                        Icon::ChevronRight,
                        tr("Next"),
                        false,
                    )
                {
                    *index = cur_idx + 1;
                }

                // Fields stacked full-width below the card.
                let item = &mut items[cur_idx];
                let lbl_r = row(ui, 18.);
                text(ui, lbl_r, tr("Title"), 12.5, Weight::Semibold, WHITE);
                let title_r = row(ui, 38.);
                self.v.editing |= ui
                    .in_rect(("import-title", cur_idx), title_r, |ui| {
                        ui.add(TextEdit::new(&mut item.title).width(w).hint(tr("Title"))).focused
                    });

                let dlbl_r = row(ui, 18.);
                text(ui, dlbl_r, tr("Description"), 12.5, Weight::Semibold, WHITE);
                let desc_r = row(ui, 38.);
                self.v.editing |= ui
                    .in_rect(("import-desc", cur_idx), desc_r, |ui| {
                        ui.add(
                            TextEdit::new(&mut item.description)
                                .width(w)
                                .hint(tr("Add a description…")),
                        )
                        .focused
                    });

                let exp_w = (w - 64.).max(80.);
                let exp_note = clamp(
                    ui,
                    tr("This file contains explicit language or mature themes that are not suitable for younger listeners."),
                    12.,
                    Weight::Regular,
                    exp_w,
                    4,
                );
                let exp_h = (22. + exp_note.size.y).max(44.);
                let exp_r = row(ui, exp_h);
                text(
                    ui,
                    sub(exp_r, 0., 0., exp_w, 20.),
                    tr("Contains explicit content"),
                    13.5,
                    Weight::Semibold,
                    WHITE,
                );
                ui.painter().text(vec2(exp_r.min.x, exp_r.min.y + 22.), &exp_note, MUTED);
                ui.in_rect(
                    ("import-explicit", cur_idx),
                    sub(exp_r, exp_r.width() - 52., (exp_h - 32.) * 0.5, 52., 32.),
                    |ui| {
                        ui.add(Toggle::new(&mut item.is_explicit).scale(0.86).tint(accent_color()));
                    },
                );

                let dest_r = row(ui, 40.);
                text(ui, sub(dest_r, 0., 0., w, 18.), tr("Import to"), 12.5, Weight::Semibold, WHITE);
                text(ui, sub(dest_r, 0., 20., w, 20.), tr("Local Files"), 13.5, Weight::Medium, MUTED);
                if let Some(qtext) = &quota_line {
                    let qr = row(ui, 20.);
                    text(ui, qr, qtext, 12.5, Weight::Medium, MUTED);
                }
                let imp_label = if total == 1 {
                    tr("Import").to_string()
                } else {
                    format!("{} ({total})", tr("Import"))
                };
                let imp_w = button_width(ui, &imp_label, 14., 46., 136.).min(w);
                let submit_r = row(ui, 40.);
                let can_import = !self.v.importing_local && !items.is_empty();
                let old_en = ui.enabled;
                ui.enabled = old_en && can_import;
                if pill(
                    ui,
                    "import-submit",
                    sub(submit_r, submit_r.width() - imp_w, 0., imp_w, 38.),
                    &imp_label,
                    Some(Icon::Upload),
                    true,
                ) && can_import
                {
                    start_import = true;
                }
                ui.enabled = old_en;
            });
        }

        if remove_photo {
            items[cur_idx].cover_bytes = None;
            items[cur_idx].cover_art = ImageSet::default();
        }
        if pick_photo {
            self.jobs.pick_import_cover(cur_idx);
        }
        if add_more {
            self.jobs.pick_import_audio();
        }
        if remove_current {
            items.remove(cur_idx);
            if *index >= items.len() && !items.is_empty() {
                *index = items.len() - 1;
            }
        }
        if start_import {
            let batch = std::mem::take(items);
            *close = true;
            self.start_import_batch(ui.ctx, batch);
        }
    }
}
