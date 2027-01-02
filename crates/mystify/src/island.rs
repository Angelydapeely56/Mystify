//! The dock: a pill at the top of the screen with the song that plays. It is a window of its own,
//! drawn off screen and shown with its own transparency, so the app can be anywhere or minimized.
use super::*;
use std::{
    sync::{
        mpsc::{self, Receiver, Sender},
        Mutex, Weak,
    },
    time::Instant,
};

#[derive(Clone, Copy, Debug, PartialEq)]
pub enum Press {
    Previous,
    Toggle,
    Next,
    Open,
    Close,
    /// To this part of the song, from 0 to 1.
    Seek(f32),
    /// Louder by this much, or quieter.
    Volume(f32),
    /// The words were turned on or off.
    Words(bool),
    /// Dragged to this place on the screen.
    Moved(i32, i32),
}

/// What the dock shows, as the app last told it.
#[derive(Clone, Default)]
pub struct Now {
    pub uri: String,
    pub title: String,
    pub artist: String,
    pub playing: bool,
    pub position_ms: u64,
    pub duration_ms: u64,
    /// Addresses of the cover, for the cache on disk.
    pub art: Vec<String>,
    pub lyrics: Option<Arc<Page>>,
    pub offset: i64,
    pub accent: u32,
    pub volume: f32,
    /// Where it was left.
    pub at: Option<(i32, i32)>,
    /// Whether the words are shown beside the controls.
    pub words: bool,
    pub told: Option<Instant>,
}

impl Now {
    /// Where the song is by now.
    fn position(&self) -> u64 {
        let passed = self.told.filter(|_| self.playing).map_or(0, |t| t.elapsed().as_millis() as u64);
        (self.position_ms + passed).min(self.duration_ms)
    }

    /// The lines of the song, and the one that is being sung.
    fn lines(&self) -> Option<(&[lyrics::LyricLine], Option<usize>)> {
        match self.lyrics.as_deref() {
            Some(Page::Lyrics(l)) if !l.lines.is_empty() => {
                let at = self.position().saturating_add_signed(self.offset);
                Some((&l.lines, crate::playback::active_line(l, at)))
            }
            _ => None,
        }
    }
}

/// Closes the dock when dropped.
pub struct Island {
    now: Arc<Mutex<Now>>,
    presses: Receiver<Press>,
    thread: std::thread::JoinHandle<()>,
}

impl Island {
    pub fn start() -> Self {
        let now = Arc::new(Mutex::new(Now::default()));
        let (tx, presses) = mpsc::channel();
        let weak = Arc::downgrade(&now);
        let thread = std::thread::spawn(move || window::run(weak, tx));
        Self { now, presses, thread }
    }
}

impl Desk {
    /// Opens or closes the dock as the setting says, tells it the song and does what was pressed.
    pub fn island_step(&mut self, time: f64) {
        if !cfg!(windows) || cfg!(any(test, feature = "lab")) {
            return;
        }
        if !self.extra.dock {
            self.island = None;
            return;
        }
        // One whose window could not be made, or was lost, is tried again a while later.
        if self.island.as_ref().is_some_and(|i| i.thread.is_finished()) && time % 5. < 0.05 {
            self.island = None;
        }
        if self.island.is_none() {
            self.island = Some(Island::start());
        }
        let presses: Vec<Press> = self.island.as_ref().map_or(Vec::new(), |i| i.presses.try_iter().collect());
        let mut louder = 0.;
        for press in presses {
            let action = match press {
                Press::Previous => crate::mini::MiniAction::Previous,
                Press::Toggle => crate::mini::MiniAction::Toggle,
                Press::Next => crate::mini::MiniAction::Next,
                Press::Seek(part) => crate::mini::MiniAction::Seek((part as f64 * self.audio.duration_ms as f64) as u64),
                Press::Volume(by) => {
                    louder += by;
                    continue;
                }
                Press::Words(on) => {
                    self.extra.dock_words_off = !on;
                    self.save();
                    continue;
                }
                Press::Moved(x, y) => {
                    self.extra.dock_at = Some((x, y));
                    self.save();
                    continue;
                }
                Press::Open => {
                    tray::show();
                    continue;
                }
                Press::Close => {
                    self.extra.dock = false;
                    self.save();
                    self.island = None;
                    return;
                }
            };
            self.mini_action(action, time);
        }
        if louder != 0. {
            self.mini_action(crate::mini::MiniAction::Volume(self.audio.volume + louder), time);
        }
        let now = match self.audio.now_playing.clone() {
            Some(song) => {
                let lyrics = self.lyrics_of(&song);
                Now {
                    uri: song.uri.clone(),
                    title: song.title.clone(),
                    artist: song.artist_names.clone(),
                    playing: self.audio.is_playing(),
                    position_ms: self.audio.position_ms,
                    duration_ms: self.audio.duration_ms,
                    art: song.art.sources.iter().map(|s| s.url.clone()).collect(),
                    lyrics,
                    offset: self.extra.effective_lyric_offset(&song.uri),
                    accent: self.art.color(&song.art).or(song.color).unwrap_or(0xc0adff),
                    volume: self.audio.volume,
                    at: self.extra.dock_at,
                    words: !self.extra.dock_words_off,
                    told: Some(Instant::now()),
                }
            }
            None => Now::default(),
        };
        if let Some(mut shared) = self.island.as_ref().and_then(|i| i.now.lock().ok()) {
            *shared = now;
        }
    }
}

/// Sizes in points.
const CLOSED: (f32, f32) = (116., 38.);
const OPEN: (f32, f32) = (420., 150.);
/// The room for the words of the song, beside the controls.
const SIDE: f32 = 260.;
/// It is drawn a little smaller than the rest of the app.
const SMALL: f32 = 0.82;
const TOP: f32 = 8.;

/// The pill when `open` of the way from closed to its controls, and `wide` of the way on to the
/// words, which come out to the right while the controls stay where they are.
fn pill_at(open: f32, wide: f32) -> Rect {
    let w = CLOSED.0 + (OPEN.0 - CLOSED.0) * open;
    let h = CLOSED.1 + (OPEN.1 - CLOSED.1) * open;
    rect((OPEN.0 - w) / 2., 0., w + SIDE * wide, h)
}

fn corner(open: f32) -> f32 {
    CLOSED.1 / 2. + (32. - CLOSED.1 / 2.) * open
}

#[derive(Clone, Copy, Debug, PartialEq)]
enum Spot {
    Cover,
    Close,
    Lyrics,
    Previous,
    Toggle,
    Next,
    Seek,
}

/// What can be clicked in the open pill.
fn spots(pill: Rect) -> [(Spot, Rect); 7] {
    let (x, y, middle) = (pill.left(), pill.top(), pill.left() + OPEN.0 / 2.);
    [
        (Spot::Cover, rect(x + 16., y + 16., 72., 72.)),
        (Spot::Close, rect(x + OPEN.0 - 40., y + 12., 26., 26.)),
        (Spot::Lyrics, rect(x + 22., y + 96., 34., 34.)),
        (Spot::Previous, rect(middle - 66., y + 95., 36., 36.)),
        (Spot::Toggle, rect(middle - 19., y + 94., 38., 38.)),
        (Spot::Next, rect(middle + 30., y + 95., 36., 36.)),
        (Spot::Seek, rect(x + 26., y + 132., OPEN.0 - 52., 16.)),
    ]
}

/// How much of the pixel at (`x`, `y`) lies in the rounded rectangle, from 0 to 1.
fn coverage(x: f32, y: f32, a: Rect, r: f32) -> f32 {
    let dx = (a.left() + r - x).max(x - (a.right() - r)).max(0.);
    let dy = (a.top() + r - y).max(y - (a.bottom() - r)).max(0.);
    let inside = x >= a.left() && x <= a.right() && y >= a.top() && y <= a.bottom();
    if !inside {
        return 0.;
    }
    (r - (dx * dx + dy * dy).sqrt() + 0.5).clamp(0., 1.)
}

#[cfg(windows)]
mod window {
    use super::*;
    use rust_glass::{app::{App, FrameInfo}, headless::Headless};
    use windows::{
        core::w,
        Win32::{
            Foundation::{COLORREF, POINT, SIZE},
            Graphics::Gdi::*,
            UI::{HiDpi::GetDpiForSystem, Input::KeyboardAndMouse::*, WindowsAndMessaging::*},
        },
    };

    struct Face {
        now: Now,
        open: f32,
        tall: f32,
        time: f32,
        dt: f32,
        cover: Option<ImageId>,
        /// The line the words are scrolled to, which follows the one being sung.
        scroll: f32,
        /// The volume was just changed, and is shown for a moment.
        loud: Option<f32>,
    }

    impl App for Face {
        fn setup(&mut self, ctx: &mut Context) {
            add_fonts(ctx);
            ctx.theme.dark = true;
        }

        fn update(&mut self, ctx: &mut Context, _: &FrameInfo) {
            let all = ctx.screen;
            let dt = self.dt;
            region(ctx, "dock", all, |ui| {
                ui.painter().fill(all, 0., Color::hex(0x08080c));
                let now = &self.now;
                let a = pill_at(self.open, self.tall);
                let accent = Color::hex(now.accent).lerp(Color::WHITE, 0.35);
                let size = 28. + 44. * self.open;
                let art = rect(a.left() + 5. + 11. * self.open, a.top() + 5. + 11. * self.open, size, size);
                let round = size / 2. + (14. - size / 2.) * self.open;
                match self.cover {
                    Some(id) => ui.painter().image(art, round, id, UV, Color::WHITE),
                    None => ui.painter().fill(art, round, accent.fade(0.5)),
                }
                // The volume shows on the cover while it is being changed.
                if let Some(volume) = self.loud {
                    ui.painter().fill(art, round, Color::BLACK.fade(0.62));
                    let size = if self.open > 0.5 { 17. } else { 10. };
                    center(ui, art, &format!("{:.0}", volume * 100.), size, Weight::Bold, WHITE);
                    if self.open > 0.5 {
                        let bar = rect(art.left() + 12., art.bottom() - 14., art.width() - 24., 4.);
                        ui.painter().fill(bar, 2., Color::white(0.25));
                        ui.painter().fill(rect(bar.left(), bar.top(), bar.width() * volume, 4.), 2., accent);
                    }
                }
                // Closed it is the cover and the music, and nothing else.
                let closed = (1. - self.open * 2.5).clamp(0., 1.);
                if closed > 0. {
                    let mut p = ui.painter();
                    for i in 0..5 {
                        let h = if now.playing { 4. + 14. * (self.time * (5. + i as f32) + i as f32 * 1.7).sin().abs() } else { 4. };
                        p.fill(rect(a.right() - 46. + i as f32 * 6.5, a.top() + 19. - h / 2., 3., h), 1.5, accent.fade(closed));
                    }
                }
                let shown = (self.open * 2.5 - 1.5).clamp(0., 1.);
                if shown <= 0. {
                    return;
                }
                let x = art.right() + 14.;
                // The edge of the controls, which the words go on from.
                let edge = a.right() - SIDE * self.tall;
                let w = edge - x - 52.;
                text(ui, rect(x, art.top() + 12., w, 22.), &now.title, 16., Weight::Bold, WHITE.fade(shown));
                text(ui, rect(x, art.top() + 38., w, 18.), &now.artist, 13., Weight::Regular, MUTED.fade(shown));
                let mut p = ui.painter();
                for (spot, r) in spots(a) {
                    let (icon, color) = match spot {
                        Spot::Previous => (Icon::Backward, WHITE),
                        Spot::Toggle if now.playing => (Icon::Pause, WHITE),
                        Spot::Toggle => (Icon::Play, WHITE),
                        Spot::Next => (Icon::Forward, WHITE),
                        Spot::Close => (Icon::Close, MUTED),
                        Spot::Lyrics => (Icon::Lyrics, if self.tall > 0.5 { accent } else { WHITE }),
                        Spot::Cover | Spot::Seek => continue,
                    };
                    p.icon(r.center(), r.width() * 0.55, icon, color.fade(shown));
                }
                if now.duration_ms > 0 {
                    let part = (now.position() as f64 / now.duration_ms as f64) as f32;
                    let line = rect(a.left() + 26., a.top() + 139., edge - a.left() - 52., 3.);
                    p.fill(line, 1.5, Color::white(0.15 * shown));
                    p.fill(rect(line.left(), line.top(), line.width() * part, 3.), 1.5, accent.fade(shown));
                    p.fill(rect(line.left() + line.width() * part - 4., line.top() - 2.5, 8., 8.), 4., WHITE.fade(shown));
                }
                if self.tall <= 0.01 {
                    return;
                }
                let words = rect(edge, a.top() + 10., (a.right() - edge - 16.).max(0.), a.height() - 20.);
                if words.width() < 160. {
                    return;
                }
                p.fill(rect(words.left() - 2., a.top() + 24., 1., a.height() - 48.), 0., Color::white(0.14 * self.tall));
                ui.clip = ui.clip.intersect(words);
                let Some((lines, active)) = now.lines() else {
                    center(ui, words, tr("Lyrics unavailable"), 14., Weight::Semibold, MUTED.fade(self.tall));
                    return;
                };
                // Words without times move with the song.
                let aim = active.map_or((now.position() as f32 / now.duration_ms.max(1) as f32) * lines.len() as f32, |i| i as f32);
                self.scroll += (aim - self.scroll) * (1. - (-dt * 8.).exp());
                const STEP: f32 = 27.;
                for (i, line) in lines.iter().enumerate() {
                    let y = words.center().y - STEP / 2. + (i as f32 - self.scroll) * STEP;
                    if y < words.top() || y + STEP > words.bottom() {
                        continue;
                    }
                    let near = 1. - ((y + STEP / 2. - words.center().y).abs() / (words.height() / 2.)).min(1.);
                    let (size, weight, color) = if active == Some(i) {
                        (14.5, Weight::Bold, accent)
                    } else {
                        (12.5, Weight::Semibold, WHITE.fade(0.25 + 0.45 * near))
                    };
                    center(ui, rect(words.left(), y, words.width(), STEP), line.words.trim(), size, weight, color.fade(self.tall));
                }
            });
        }
    }

    fn cover(art: &[String]) -> Option<(u32, u32, Vec<u8>)> {
        let bytes = art.iter().find_map(|u| crate::cover_cache::load(u))?;
        let picture = image::load_from_memory(&bytes).ok()?.thumbnail(192, 192).into_rgba8();
        Some((picture.width(), picture.height(), picture.into_raw()))
    }

    /// `cargo test -p mystify dock_looks -- --ignored` with MYSTIFY_DOCK_SHOT set to a folder.
    #[test]
    #[ignore = "needs a GPU; writes pictures and shows the dock for a while"]
    fn dock_looks() {
        let folder = std::path::PathBuf::from(std::env::var("MYSTIFY_DOCK_SHOT").unwrap());
        let now = Now {
            uri: "x".into(),
            title: "Teri Nazron Ke Sadke".into(),
            artist: "Wajhi Farooki, Tarun Sharma".into(),
            playing: true,
            position_ms: 40_000,
            duration_ms: 114_000,
            accent: 0xc0adff,
            ..Default::default()
        };
        let lyrics = lyrics::Lyrics {
            sync_type: "LINE_SYNCED".into(),
            lines: (0..12).map(|i| lyrics::LyricLine { start_ms: i * 8000, words: format!("Line number {i} of the song"), ..Default::default() }).collect(),
            ..Default::default()
        };
        let now = Now { lyrics: Some(Arc::new(Page::Lyrics(lyrics.into()))), ..now };
        for (name, open, tall) in [("closed", 0., 0.), ("open", 1., 0.), ("words", 1., 1.)] {
            let mut host = Headless::new(680, 150, 1.).unwrap();
            let mut face = Face { now: now.clone(), open, tall, time: 1., dt: 1., cover: None, scroll: 5., loud: (name == "open").then_some(0.65) };
            face.setup(&mut host.ctx);
            host.step(&mut face, 0.016, &[]);
            image::save_buffer(folder.join(format!("{name}.png")), &host.pixels(), 680, 150, image::ExtendedColorType::Rgba8).unwrap();
        }
        let island = Island::start();
        *island.now.lock().unwrap() = now;
        std::thread::sleep(Duration::from_secs(12));
    }

    pub fn run(shared: Weak<Mutex<Now>>, presses: Sender<Press>) {
        unsafe {
            let scale = GetDpiForSystem() as f32 / 96. * SMALL;
            let (w, h) = (((OPEN.0 + SIDE) * scale).round() as i32, (OPEN.1 * scale).round() as i32);
            let Ok(mut host) = Headless::software(w as u32, h as u32, scale).or_else(|_| Headless::new(w as u32, h as u32, scale)) else { return };
            let mut x = (GetSystemMetrics(SM_CXSCREEN) - (OPEN.0 * scale) as i32) / 2;
            let mut y = (TOP * scale) as i32;
            // Keeps the controls on a screen, also when the one it was on is gone.
            let within = |x: i32, y: i32| {
                let (left, top) = (GetSystemMetrics(SM_XVIRTUALSCREEN), GetSystemMetrics(SM_YVIRTUALSCREEN));
                let right = left + GetSystemMetrics(SM_CXVIRTUALSCREEN) - (OPEN.0 * scale) as i32;
                let bottom = top + GetSystemMetrics(SM_CYVIRTUALSCREEN) - h;
                (x.clamp(left, right.max(left)), y.clamp(top, bottom.max(top)))
            };
            let (mut placed, mut drag) = (false, None::<(POINT, (i32, i32), bool)>);
            // SS_NOTIFY: without it a static control lets clicks through to what is below.
            let Ok(hwnd) = CreateWindowExW(
                WS_EX_LAYERED | WS_EX_TOPMOST | WS_EX_TOOLWINDOW | WS_EX_NOACTIVATE,
                w!("STATIC"), w!("Mystify dock"), WS_POPUP | WINDOW_STYLE(0x100),
                x, y, w, h, None, None, None, None,
            ) else { return };
            let screen = GetDC(None);
            let memory = CreateCompatibleDC(Some(screen));
            let mut info = BITMAPINFO::default();
            info.bmiHeader = BITMAPINFOHEADER {
                biSize: std::mem::size_of::<BITMAPINFOHEADER>() as u32,
                biWidth: w, biHeight: -h, biPlanes: 1, biBitCount: 32,
                ..Default::default()
            };
            let mut bits = std::ptr::null_mut();
            let Ok(bitmap) = CreateDIBSection(Some(memory), &info, DIB_RGB_COLORS, &mut bits, None, 0) else { return };
            SelectObject(memory, bitmap.into());

            let mut face = Face { now: Now::default(), open: 0., tall: 0., time: 0., dt: 0., cover: None, scroll: 0., loud: None };
            let (mut words, mut volume_at) = (false, None::<(Instant, f32)>);
            face.setup(&mut host.ctx);
            let (mut art, mut raised) = (String::new(), Instant::now());
            let (start, mut last, mut left) = (Instant::now(), Instant::now(), Instant::now());
            // The app holds the only strong reference, so this ends with the setting or the app.
            while let Some(now) = shared.upgrade().and_then(|s| s.lock().ok().map(|n| n.clone())) {
                let (mut clicks, mut wheel) = (Vec::new(), 0.);
                let mut message = MSG::default();
                while PeekMessageW(&mut message, None, 0, 0, PM_REMOVE).as_bool() {
                    match message.message {
                        WM_LBUTTONDOWN => {
                            let (cx, cy) = (message.lParam.0 as i16, (message.lParam.0 >> 16) as i16);
                            let at = vec2(cx as f32 / scale, cy as f32 / scale);
                            // Anywhere but on a button takes hold of it. The cover is both.
                            let button = face.open > 0.8 && spots(pill_at(face.open, face.tall)).iter().any(|(s, r)| *s != Spot::Cover && r.contains(at));
                            let mut cursor = POINT::default();
                            if !button && GetCursorPos(&mut cursor).is_ok() {
                                drag = Some((cursor, (x, y), false));
                            }
                        }
                        WM_LBUTTONUP => {
                            let (cx, cy) = (message.lParam.0 as i16, (message.lParam.0 >> 16) as i16);
                            clicks.push(vec2(cx as f32 / scale, cy as f32 / scale));
                        }
                        WM_MOUSEWHEEL => wheel += ((message.wParam.0 >> 16) as i16) as f32 / 120.,
                        _ => {
                            DispatchMessageW(&message);
                        }
                    }
                }
                if !placed && now.told.is_some() {
                    placed = true;
                    words = now.words;
                    if let Some((px, py)) = now.at {
                        (x, y) = within(px, py);
                        let _ = SetWindowPos(hwnd, None, x, y, 0, 0, SWP_NOSIZE | SWP_NOZORDER | SWP_NOACTIVATE);
                    }
                }
                let visible = !now.title.is_empty();
                // Asked of the system each time, and kept above what else claims the top.
                if visible != IsWindowVisible(hwnd).as_bool() {
                    let _ = ShowWindow(hwnd, if visible { SW_SHOWNOACTIVATE } else { SW_HIDE });
                }
                if visible && raised.elapsed() > Duration::from_secs(1) {
                    raised = Instant::now();
                    let _ = SetWindowPos(hwnd, Some(HWND_TOPMOST), 0, 0, 0, 0, SWP_NOMOVE | SWP_NOSIZE | SWP_NOACTIVATE);
                }
                if !visible {
                    std::thread::sleep(Duration::from_millis(100));
                    continue;
                }
                if now.uri != art {
                    if let Some(old) = face.cover.take() {
                        host.ctx.remove_image(old);
                    }
                    // Not in the cache yet: tried again the next time round.
                    if let Some((cw, ch, rgba)) = cover(&now.art) {
                        face.cover = Some(host.ctx.add_image(cw, ch, rgba));
                        art = now.uri.clone();
                    }
                }
                let mut cursor = POINT::default();
                let _ = GetCursorPos(&mut cursor);
                let mut dragged = false;
                if let Some((from, was, moved)) = &mut drag {
                    let (dx, dy) = (cursor.x - from.x, cursor.y - from.y);
                    *moved |= dx.abs() + dy.abs() > 6;
                    dragged = *moved;
                    if *moved {
                        (x, y) = within(was.0 + dx, was.1 + dy);
                        let _ = SetWindowPos(hwnd, None, x, y, 0, 0, SWP_NOSIZE | SWP_NOZORDER | SWP_NOACTIVATE);
                    }
                    let button = if GetSystemMetrics(SM_SWAPBUTTON) != 0 { VK_RBUTTON } else { VK_LBUTTON };
                    if GetAsyncKeyState(button.0 as i32) >= 0 {
                        if *moved {
                            let _ = presses.send(Press::Moved(x, y));
                            tray::wake();
                        }
                        drag = None;
                    }
                }
                let at = vec2((cursor.x - x) as f32 / scale, (cursor.y - y) as f32 / scale);
                let over = pill_at(face.open, face.tall).contains(at);
                if over {
                    left = Instant::now();
                }
                // Closing waits a moment, so that the edge is not twitchy.
                let wanted = if over || (face.open > 0.5 && left.elapsed() < Duration::from_millis(350)) { 1. } else { 0. };
                let passed = last.elapsed().as_secs_f32().min(0.05);
                last = Instant::now();
                let ease = 1. - (-passed * 14.).exp();
                face.open += (wanted - face.open) * ease;
                if (wanted - face.open).abs() < 0.004 {
                    face.open = wanted;
                }
                let tall = if words && wanted > 0. { 1. } else { 0. };
                face.tall += (tall - face.tall) * ease;
                if (tall - face.tall).abs() < 0.004 {
                    face.tall = tall;
                }
                let mut send = |press| {
                    let _ = presses.send(press);
                    tray::wake();
                };
                if wheel != 0. && over {
                    let from = volume_at.filter(|(t, _)| t.elapsed() < Duration::from_millis(1200)).map_or(now.volume, |(_, v)| v);
                    let to = (from + wheel * 0.05).clamp(0., 1.);
                    send(Press::Volume(to - from));
                    volume_at = Some((Instant::now(), to));
                }
                face.loud = volume_at.filter(|(t, _)| t.elapsed() < Duration::from_millis(1200)).map(|(_, v)| v);
                for click in clicks {
                    // Letting go after a drag is not a click.
                    if dragged || face.open < 0.8 {
                        continue;
                    }
                    let hit = spots(pill_at(face.open, face.tall)).into_iter().find(|(_, r)| r.contains(click));
                    match hit {
                        Some((Spot::Cover, _)) => send(Press::Open),
                        Some((Spot::Close, _)) => send(Press::Close),
                        Some((Spot::Lyrics, _)) => {
                            words = !words;
                            send(Press::Words(words));
                        }
                        Some((Spot::Previous, _)) => send(Press::Previous),
                        Some((Spot::Toggle, _)) => send(Press::Toggle),
                        Some((Spot::Next, _)) => send(Press::Next),
                        Some((Spot::Seek, r)) => send(Press::Seek(((click.x - r.left()) / r.width()).clamp(0., 1.))),
                        None => {}
                    }
                }

                let moving = face.open != wanted || face.tall != tall;
                face.now = now;
                face.dt = passed;
                face.time = start.elapsed().as_secs_f32();
                host.ctx.request_repaint();
                host.step(&mut face, passed as f64, &[]);
                let pixels = host.pixels();
                let out = std::slice::from_raw_parts_mut(bits as *mut u8, (w * h * 4) as usize);
                let mut pill = pill_at(face.open, face.tall);
                pill = rect(pill.left() * scale, pill.top() * scale, pill.width() * scale, pill.height() * scale);
                let round = corner(face.open) * scale;
                for (i, (from, to)) in pixels.chunks_exact(4).zip(out.chunks_exact_mut(4)).enumerate() {
                    let (px, py) = ((i % w as usize) as f32 + 0.5, (i / w as usize) as f32 + 0.5);
                    // Blue first, and colors already multiplied by how much they cover.
                    let a = coverage(px, py, pill, round) * 0.97;
                    to[0] = (from[2] as f32 * a) as u8;
                    to[1] = (from[1] as f32 * a) as u8;
                    to[2] = (from[0] as f32 * a) as u8;
                    to[3] = (255. * a) as u8;
                }
                let blend = BLENDFUNCTION { BlendOp: AC_SRC_OVER as u8, BlendFlags: 0, SourceConstantAlpha: 255, AlphaFormat: AC_SRC_ALPHA as u8 };
                let _ = UpdateLayeredWindow(
                    hwnd, Some(screen), None, Some(&SIZE { cx: w, cy: h }), Some(memory),
                    Some(&POINT::default()), COLORREF(0), Some(&blend), ULW_ALPHA,
                );
                let rest = if moving { 12 } else if face.open > 0. || face.now.playing { 40 } else { 90 };
                std::thread::sleep(Duration::from_millis(rest));
            }
            let _ = DeleteObject(bitmap.into());
            let _ = DeleteDC(memory);
            ReleaseDC(None, screen);
            let _ = DestroyWindow(hwnd);
        }
    }
}

#[cfg(not(windows))]
mod window {
    use super::*;
    pub fn run(_: Weak<Mutex<Now>>, _: Sender<Press>) {}
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn the_pill_is_round_and_holds_its_buttons() {
        let closed = pill_at(0., 0.);
        assert_eq!(coverage(closed.left() + 0.5, closed.top() + 0.5, closed, corner(0.)), 0.);
        assert_eq!(coverage(closed.center().x, closed.center().y, closed, corner(0.)), 1.);
        let open = pill_at(1., 0.);
        assert!(spots(open).iter().all(|(_, r)| open.contains(r.center())));
    }
}
