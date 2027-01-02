//! Moving backgrounds: a looping video behind the app, and particle effects over whatever is there.
use super::*;
use std::{
    path::{Path, PathBuf},
    process::Command,
    sync::mpsc::{self, Receiver},
};

/// Videos are decoded to this size and stretched to cover the window.
const W: u32 = 1280;
const H: u32 = 720;
const FPS: f64 = 20.;
/// The largest file copied or downloaded.
const MOST: u64 = 500 << 20;
const VIDEOS: [&str; 5] = ["mp4", "m4v", "mov", "wmv", "webm"];
pub const PICKER: &str = "*.png;*.jpg;*.jpeg;*.webp;*.gif;*.mp4;*.m4v;*.mov;*.wmv;*.webm";

fn extension(path: &str) -> String {
    Path::new(path).extension().and_then(|e| e.to_str()).unwrap_or_default().to_ascii_lowercase()
}

pub fn is_video(path: &str) -> bool {
    cfg!(windows) && VIDEOS.contains(&extension(path).as_str())
}

/// Whether a picked file or a typed address has to go through [`import`].
pub fn needs_import(source: &str) -> bool {
    source.starts_with("https://") || extension(source) == "gif" || is_video(source)
}

/// Only these reach yt-dlp, which would otherwise fetch from almost anywhere.
pub fn is_youtube(url: &str) -> bool {
    let Some(rest) = url.strip_prefix("https://") else { return false };
    let host = rest.split(['/', '?', '#']).next().unwrap_or_default();
    matches!(host, "youtube.com" | "www.youtube.com" | "m.youtube.com" | "music.youtube.com" | "youtu.be")
}

fn run(program: &str, args: &[&std::ffi::OsStr]) -> Result<(), &'static str> {
    let mut command = Command::new(program);
    command.args(args);
    #[cfg(windows)]
    std::os::windows::process::CommandExt::creation_flags(&mut command, 0x08000000); // CREATE_NO_WINDOW
    match command.output() {
        Ok(out) if out.status.success() => Ok(()),
        Ok(_) => Err("Couldn't add this video"),
        Err(_) if program == "yt-dlp" => Err("Install yt-dlp to add videos from YouTube"),
        Err(_) => Err("Install ffmpeg to use a GIF"),
    }
}

/// Copies, converts or downloads `source` into our own folder. Takes long, so not for the UI thread.
pub fn import(source: &str, folder: &Path) -> Result<String, &'static str> {
    const FAILED: &str = "Couldn't add this video";
    std::fs::create_dir_all(folder).map_err(|_| FAILED)?;
    let stamp = std::time::SystemTime::now()
        .duration_since(std::time::UNIX_EPOCH)
        .unwrap_or_default()
        .as_nanos();
    let target = |ext: &str| folder.join(format!("bg-{stamp}.{ext}"));
    let path: PathBuf = if source.starts_with("https://") {
        if !is_youtube(source) {
            return Err(FAILED);
        }
        let path = target("mp4");
        // H.264 video without sound: what Windows can always decode.
        run("yt-dlp", &[
            "--no-playlist".as_ref(),
            "--max-filesize".as_ref(),
            "500M".as_ref(),
            "-f".as_ref(),
            "bv*[vcodec^=avc1][height<=1080]/b[vcodec^=avc1][height<=1080]".as_ref(),
            "-o".as_ref(),
            path.as_os_str(),
            "--".as_ref(),
            source.as_ref(),
        ])?;
        path
    } else if std::fs::metadata(source).map_or(true, |m| m.len() == 0 || m.len() > MOST) {
        return Err(FAILED);
    } else if extension(source) == "gif" {
        let path = target("mp4");
        run("ffmpeg", &[
            "-y".as_ref(),
            "-i".as_ref(),
            source.as_ref(),
            "-vf".as_ref(),
            "scale=trunc(iw/2)*2:trunc(ih/2)*2,format=yuv420p".as_ref(),
            path.as_os_str(),
        ])?;
        path
    } else {
        let path = target(&extension(source));
        std::fs::copy(source, &path).map_err(|_| FAILED)?;
        path
    };
    // yt-dlp succeeds without a file when every format is too large.
    path.is_file().then(|| path.to_string_lossy().into_owned()).ok_or(FAILED)
}

/// A video that loops. Its reader waits whenever nothing takes frames, and ends with this.
pub struct Video {
    pub path: String,
    frames: Receiver<Arc<Vec<u8>>>,
    texture: Option<ImageId>,
    due: f64,
}

impl Video {
    pub fn open(path: &str) -> Self {
        let (tx, frames) = mpsc::sync_channel(2);
        let from = path.to_owned();
        std::thread::spawn(move || native::play_video(&from, W, H, FPS, tx));
        Self { path: path.to_owned(), frames, texture: None, due: 0. }
    }

    /// Covers the window with the current frame. False until there is one.
    pub fn draw(&mut self, ctx: &mut Context) -> bool {
        let moving = moving(ctx);
        if self.texture.is_none() || (moving && ctx.time >= self.due) {
            if let Ok(frame) = self.frames.try_recv() {
                self.texture = ctx.upload_nv12(self.texture, W, H, frame);
                self.due = ctx.time + 1. / FPS - 0.005;
            }
        }
        if moving || self.texture.is_none() {
            ctx.request_repaint_after(Duration::from_secs_f64(1. / FPS));
        }
        let Some(id) = self.texture else { return false };
        let s = ctx.screen;
        let scale = (s.width() / W as f32).max(s.height() / H as f32);
        let (w, h) = (W as f32 * scale, H as f32 * scale);
        let cover = rect(s.left() + (s.width() - w) / 2., s.top() + (s.height() - h) / 2., w, h);
        ctx.background().video_nv12(cover, id, W, H);
        true
    }

    pub fn close(self, ctx: &mut Context) {
        if let Some(id) = self.texture {
            ctx.remove_image(id);
        }
    }
}

fn moving(ctx: &Context) -> bool {
    // Not only with the focus: the window is also watched from another screen.
    !ctx.theme.reduce_motion && ctx.quality != Quality::Low
}

#[derive(Clone, Copy, Debug, Default, PartialEq, serde::Deserialize)]
#[serde(rename_all = "lowercase")]
pub enum Shape {
    #[default]
    Dot,
    Line,
    Glow,
}

/// One animation. Anyone can add their own as a small JSON file in the effects folder.
#[derive(Clone, Debug, serde::Deserialize)]
#[serde(default)]
pub struct Particles {
    /// `#rrggbb`.
    pub color: String,
    pub count: u32,
    /// In points.
    pub size: f32,
    /// Window heights a second. Less than zero rises.
    pub fall: f32,
    /// How far it swings sideways, in points.
    pub drift: f32,
    pub shape: Shape,
}

impl Default for Particles {
    fn default() -> Self {
        Self { color: "#ffffff".into(), count: 150, size: 4., fall: 0.1, drift: 12., shape: Shape::Dot }
    }
}

impl Particles {
    fn built_in(name: &str) -> Option<Self> {
        let p = |color: &str, count, size, fall, drift, shape| Self { color: color.into(), count, size, fall, drift, shape };
        match name {
            "Rain" => Some(p("#cfe4ff", 320, 1.6, 1.3, 0., Shape::Line)),
            "Snow" => Some(p("#ffffff", 220, 5., 0.08, 14., Shape::Dot)),
            "Fireflies" => Some(p("#ffd873", 70, 4., -0.02, 40., Shape::Glow)),
            _ => None,
        }
    }

    /// A file is someone else's, so its numbers are held to what can be drawn.
    fn parse(text: &str) -> Option<Self> {
        let mut p: Self = serde_json::from_str(text).ok()?;
        let finite = |v: f32, least: f32, most: f32| if v.is_finite() { v.clamp(least, most) } else { least };
        p.count = p.count.min(600);
        p.size = finite(p.size, 0.5, 40.);
        p.fall = finite(p.fall, -3., 3.);
        p.drift = finite(p.drift, 0., 200.);
        Some(p)
    }

    fn color(&self) -> Color {
        u32::from_str_radix(self.color.trim_start_matches('#'), 16).map_or(Color::WHITE, Color::hex)
    }
}

pub const BUILT_IN: [&str; 3] = ["Rain", "Snow", "Fireflies"];
const EXAMPLE: &str = "{\n  \"color\": \"#ff8fc7\",\n  \"count\": 120,\n  \"size\": 7,\n  \"fall\": 0.05,\n  \"drift\": 40,\n  \"shape\": \"dot\"\n}\n";

pub fn effects_folder() -> PathBuf {
    mystify_core::user_data::data_dir().join("effects")
}

/// The listener's own animations, by file name. Makes an example the first time.
pub fn own_effects(folder: &Path) -> Vec<(String, Particles)> {
    if !folder.exists() && std::fs::create_dir_all(folder).is_ok() {
        let _ = std::fs::write(folder.join("Petals.json"), EXAMPLE);
    }
    let Ok(entries) = std::fs::read_dir(folder) else { return Vec::new() };
    let mut found: Vec<(String, Particles)> = entries
        .flatten()
        .map(|e| e.path())
        .filter(|p| p.extension().is_some_and(|e| e.eq_ignore_ascii_case("json")))
        .filter(|p| std::fs::metadata(p).is_ok_and(|m| m.len() < 4096))
        .filter_map(|p| {
            let name: String = p.file_stem()?.to_str()?.chars().take(14).collect();
            Some((name, Particles::parse(&std::fs::read_to_string(&p).ok()?)?))
        })
        .filter(|(name, _)| name != "Off" && Particles::built_in(name).is_none())
        .collect();
    found.sort_by(|a, b| a.0.cmp(&b.0));
    found.truncate(12);
    found
}

/// What an animation keeps between frames.
#[derive(Default)]
pub struct EffectState {
    /// Seconds of animation, which runs faster on a beat.
    clock: f64,
    last: f64,
    /// How hard the beat is hitting, from 0 to 1, and the usual loudness of the bass.
    beat: f32,
    bass: f32,
    /// How much rain has gathered, from 0 to 1.
    water: f32,
    surface: Surface,
    /// Full, the water is drunk up through a pipe, which is this far out.
    draining: bool,
    pipe: f32,
    pointer: Option<Vec2>,
    spectrum: Option<mystify_player::Spectrum>,
    pub own: Option<Vec<(String, Particles)>>,
}

impl EffectState {
    /// A beat is bass that is louder than it has been.
    fn hear(&mut self, level: f32, dt: f32) {
        let hit = ((level - self.bass) * 7.).clamp(0., 1.);
        self.bass += (level - self.bass) * (dt * 2.).min(1.);
        self.beat = hit.max(self.beat - dt * 3.).max(0.);
    }
}

/// Points between two columns of water.
const STEP: f32 = 7.;

/// The face of the water: a row of springs, each pulling its neighbours.
#[derive(Default)]
struct Surface {
    height: Vec<f32>,
    speed: Vec<f32>,
    /// Where the pointer stirred the water, and when.
    stirred: Vec<(Vec2, f32)>,
}

impl Surface {
    fn resize(&mut self, width: f32) {
        let columns = (width / STEP).ceil() as usize + 1;
        self.height.resize(columns, 0.);
        self.speed.resize(columns, 0.);
    }

    /// Pushes the water at `x` points from the left, down for more than zero.
    fn poke(&mut self, x: f32, push: f32) {
        let i = (x / STEP).round().max(0.) as usize;
        for (near, part) in [(i.wrapping_sub(2), 0.3), (i.wrapping_sub(1), 0.7), (i, 1.), (i + 1, 0.7), (i + 2, 0.3)] {
            if let Some(v) = self.speed.get_mut(near) {
                *v = (*v - push * part).clamp(-9., 9.);
            }
        }
    }

    fn step(&mut self) {
        let n = self.height.len();
        for i in 0..n {
            let h = self.height[i];
            let left = self.height[i.saturating_sub(1)];
            let right = self.height[(i + 1).min(n - 1)];
            self.speed[i] = (self.speed[i] + 0.22 * (left + right - 2. * h) - 0.012 * h) * 0.982;
        }
        for (h, v) in self.height.iter_mut().zip(&self.speed) {
            *h = (*h + v).clamp(-40., 40.);
        }
    }

    /// How far the face is above its rest at `x`, between the two columns there.
    fn at(&self, x: f32) -> f32 {
        let at = (x / STEP).max(0.);
        let i = at as usize;
        let one = |i: usize| self.height.get(i).or(self.height.last()).copied().unwrap_or(0.);
        one(i) + (one(i + 1) - one(i)) * at.fract()
    }
}

/// A number from 0 to 1 that is always the same for a particle, so that none has to be remembered.
fn chance(particle: u32, which: u32) -> f32 {
    let mut x = particle.wrapping_mul(0x9e37_79b1) ^ which.wrapping_mul(0x85eb_ca6b);
    x = (x ^ (x >> 16)).wrapping_mul(0x7feb_352d);
    (x ^ (x >> 15)) as f32 / u32::MAX as f32
}

/// `floor` is the face of the water: nothing is drawn under it.
fn particles(ctx: &mut Context, look: &Particles, amount: f32, clock: f32, beat: f32, floor: f32) {
    let s = ctx.screen;
    let count = (look.count as f32 * amount) as u32;
    let color = look.color();
    let mut p = ctx.background();
    for i in 0..count {
        let (a, b, c) = (chance(i, 1), chance(i, 2), chance(i, 3));
        // Few are close, many far off, which is what gives rain its depth.
        let near = 0.25 + 0.75 * c * c;
        let y = s.top() + (b + clock * look.fall * (0.45 + 0.55 * near)).rem_euclid(1.) * (s.height() + 90.) - 45.;
        let mut x = s.left() + a * s.width() + (clock * (0.5 + c) + a * 6.28).sin() * look.drift * near;
        let size = look.size * (0.4 + 0.6 * near) * (1. + beat * 0.6);
        match look.shape {
            Shape::Line => {
                let length = size * (13. + beat * 10.) * (0.6 + near);
                // The wind leans every drop the same way.
                let wind = 0.14 + 0.03 * (clock * 0.23).sin();
                x = s.left() + (x - s.left() - (y - s.top()) * wind).rem_euclid(s.width());
                let (top, tip) = (vec2(x, y), vec2(x - length * wind, y + length));
                if tip.y > floor {
                    continue;
                }
                let middle = top + (tip - top) * 0.6;
                p.line(top, middle, size * 0.6, color.fade(0.05 + 0.16 * near));
                p.line(middle, tip, size * 0.85, color.fade(0.14 + 0.42 * near));
            }
            Shape::Dot if y < floor => p.fill(rect(x, y, size, size), size / 2., color.fade(0.25 + 0.5 * near)),
            Shape::Glow if y < floor => {
                let glow = (0.5 + 0.5 * (clock * (0.8 + c) + a * 20.).sin() + beat).min(1.);
                p.shadow(rect(x, y, size, size), size / 2., size * 3., color.fade(0.8 * glow));
                p.fill(rect(x, y, size, size), size / 2., color.fade(0.25 + 0.75 * glow));
            }
            _ => {}
        }
    }
}

/// The water that gathers in the window, over everything and not in the way of clicks. It is thin
/// enough to read through, and moves when the pointer goes through it.
fn water(ctx: &mut Context, surface: &mut Surface, level: f32, clock: f32, beat: f32, was: Option<Vec2>, pipe: f32, mouth: Vec2) {
    let s = ctx.screen;
    surface.resize(s.width());
    let deep = level * (s.height() + 16.);
    let rest = s.bottom() - deep;
    if let Some(now) = ctx.input.pointer.filter(|p| p.y > rest - 24.) {
        let moved = was.map_or(0., |w| (now - w).length());
        if moved > 0.5 {
            // Hardest at the face, and still felt far under it.
            let near = (1. - (now.y - rest).abs() / 240.).clamp(0.2, 1.);
            surface.poke(now.x - s.left(), (moved * 0.16 * near).min(6.));
            if now.y > rest && surface.stirred.last().is_none_or(|(at, _)| (*at - now).length() > 14.) {
                surface.stirred.push((now, clock));
            }
        }
    }
    // Drops that land.
    let round = (clock * 9.) as u32;
    for i in 0..3u32 {
        surface.poke(chance(round.wrapping_mul(3) + i, 11) * s.width(), 0.5 + beat * 1.6);
    }
    if pipe > 0.9 {
        surface.poke(mouth.x - s.left(), 1.2);
    }
    surface.step();
    surface.step();

    surface.stirred.retain(|(_, born)| (0. ..1.4).contains(&(clock - born)));
    surface.stirred.drain(..surface.stirred.len().saturating_sub(24));
    let face = |x: f32| {
        let swell = (x * 0.019 + clock * 1.8).sin() * 2.2 + (x * 0.047 - clock * 2.9).sin() * 1.1;
        // The pipe pulls the face down into a funnel around itself.
        let funnel = pipe * 30. * (-((x - mouth.x) / 55.).powi(2)).exp();
        rest + funnel - (surface.at(x - s.left()) + swell * (1. + beat)) * level.min(0.08) * 12.5
    };
    let layer = ctx.layer(Id::new("rain-water"), Order::Popover);
    let mut p = ctx.painter(layer, s);
    let (thin, dense) = (Color::hex(0x5fb4ee), Color::hex(0x0c3f78));
    let mut x = s.left();
    let mut before = vec2(x, face(x));
    // Narrow strips, so that the face looks round without a line drawn along it.
    const STRIP: f32 = 3.;
    while x < s.right() {
        let next = vec2(x + STRIP, face(x + STRIP));
        let top = (before.y + next.y) / 2.;
        let tall = s.bottom() - top;
        if tall > 0. {
            p.gradient(rect(x, top, STRIP, tall), 0., thin.fade(0.15), dense.fade(0.3), vec2(0., 1.));
            p.gradient(rect(x, top, STRIP, tall.min(22.)), 0., Color::hex(0xbfe6ff).fade(0.2), thin.fade(0.), vec2(0., 1.));
        }
        before = next;
        x += STRIP;
    }
    // What the pointer stirs under the face: a widening glow, and bubbles that leave it.
    for (n, (at, born)) in surface.stirred.iter().enumerate() {
        let age = (clock - born) / 1.4;
        let round = 10. + age * 46.;
        let ring = rect(at.x - round, at.y - round, round * 2., round * 2.);
        p.stroke(ring, round, 3. * (1. - age) + 0.5, Color::hex(0xbfe6ff).fade(0.28 * (1. - age)));
        for i in 0..3u32 {
            let seed = n as u32 * 3 + i;
            let x = at.x + (chance(seed, 21) - 0.5) * 30.;
            let y = at.y - age * (30. + 60. * chance(seed, 22));
            let size = 3. + 6. * chance(seed, 23);
            if y > face(x) + size {
                p.fill(rect(x, y, size, size), size / 2., Color::hex(0xd8f0ff).fade(0.45 * (1. - age)));
            }
        }
    }
    // Bubbles rise from the deep.
    for i in 0..28u32 {
        let age = (clock * (0.05 + 0.09 * chance(i, 5)) + chance(i, 6)).fract();
        let x = s.left() + chance(i, 8) * s.width() + (clock * 2. + i as f32).sin() * 5.;
        let y = s.bottom() - age * deep;
        let size = 2.5 + 5. * chance(i, 9);
        if y > face(x) + size {
            p.stroke(rect(x, y, size, size), size / 2., 1., Color::hex(0xd8f0ff).fade(0.4));
        }
    }
    // Spray where drops strike.
    for i in 0..22u32 {
        let age = (clock * 1.7 + chance(i, 7)).fract();
        let round = (clock * 1.7 + chance(i, 7)).floor() as u32;
        let x = s.left() + chance(i, round.wrapping_add(11)) * s.width();
        let y = face(x);
        for side in [-1., 1.] {
            let at = vec2(x + side * age * 9., y - (age * std::f32::consts::PI).sin() * (6. + beat * 8.));
            p.fill(rect(at.x, at.y, 2., 2.), 1., Color::hex(0xe4f5ff).fade(0.8 * (1. - age)));
        }
    }
}

/// The pipe that comes down from the profile picture and drinks the water. `out` is how far it has
/// come, from 0 to 1.
fn drink(ctx: &mut Context, from: Rect, mouth: Vec2, out: f32, clock: f32) {
    let s = ctx.screen;
    let layer = ctx.layer(Id::new("rain-pipe"), Order::Popover);
    let mut p = ctx.painter(layer, s);
    let top = vec2(from.center().x, from.bottom());
    let end = top + (mouth - top) * out;
    p.line(top, end, 16., Color::hex(0x8fa9c4).fade(0.95));
    p.line(top, end, 11., Color::hex(0x24415f));
    p.line(top + vec2(-3., 0.), end + vec2(-3., 0.), 2., Color::white(0.35));
    // What it drinks travels up to the picture.
    for i in 0..9 {
        let age = (clock * 1.6 + i as f32 / 9.).fract();
        let at = end + (top - end) * age;
        p.fill(rect(at.x - 3., at.y - 5., 6., 10.), 3., Color::hex(0x7cc8ff).fade(0.9 * out));
    }
    p.fill(rect(end.x - 15., end.y - 4., 30., 11.), 5., Color::hex(0x8fa9c4));
    p.stroke(from.expand(3. + (clock * 6.).sin().abs() * 2.), from.width(), 2., Color::hex(0x7cc8ff).fade(out));
}

impl Desk {
    /// Where a card is drawn: one that the water has reached floats on it.
    pub fn bob(&self, ctx: &Context, b: Rect) -> Rect {
        let effects = &self.v.effects;
        let floor = ctx.screen.bottom() - effects.water * (ctx.screen.height() + 16.);
        let under = ((b.bottom() - floor) / 60.).clamp(0., 1.);
        if effects.water <= 0.002 || under <= 0. {
            return b;
        }
        let clock = effects.clock as f32;
        let by = vec2((clock * 1.1 + b.top() * 0.03).sin() * 3., (clock * 1.9 + b.left() * 0.021).sin() * 6.) * under;
        Rect { min: b.min + by, max: b.max + by }
    }

    pub fn background_effect(&mut self, ctx: &mut Context) {
        let name = self.extra.background_effect.clone();
        let look = Particles::built_in(&name).or_else(|| {
            self.v.effects.own.get_or_insert_with(|| own_effects(&effects_folder())).iter().find(|(n, _)| *n == name).map(|(_, p)| p.clone())
        });
        let Some(look) = look else {
            self.v.effects.water = 0.;
            return;
        };
        if !moving(ctx) {
            return;
        }
        let pools = name == "Rain" && self.extra.background_effect_water;
        // Water that is pushed about needs more frames to look fluid.
        ctx.request_repaint_after(Duration::from_secs_f64(if pools && ctx.input.focused { 1. / 60. } else { 1. / 30. }));
        let dt = (ctx.time - self.v.effects.last).clamp(0., 0.1);
        self.v.effects.last = ctx.time;
        // Only music that plays on this computer can be heard.
        let listen = self.extra.background_effect_beat && self.audio.is_playing() && self.remote_target().is_none();
        let mut level = [0.];
        if listen {
            let tap = self.v.effects.spectrum.get_or_insert_with(Default::default);
            tap.read(self.player.equalizer(), &[35., 160.], &mut level);
        }
        let effects = &mut self.v.effects;
        effects.hear(level[0], dt as f32);
        let beat = if listen { effects.beat } else { 0. };
        let speed = self.extra.background_effect_speed.clamp(1, 100) as f64 / 50.;
        effects.clock += dt * speed * (1. + 1.5 * beat as f64);
        let amount = self.extra.background_effect_amount.clamp(1, 100) as f32 / 100.;
        if !pools {
            effects.water = 0.;
            particles(ctx, &look, amount, effects.clock as f32, beat, f32::INFINITY);
            return;
        }
        // It fills while a song plays, to the top in about the length of one, and is then drunk up.
        let dt = dt as f32;
        if effects.draining {
            effects.pipe = (effects.pipe + dt / 1.2).min(1.);
            if effects.pipe >= 1. {
                effects.water = (effects.water - dt / 8.).max(0.);
                effects.draining = effects.water > 0.;
            }
        } else {
            effects.pipe = (effects.pipe - dt / 0.8).max(0.);
            if self.audio.is_playing() {
                effects.water = (effects.water + dt * (0.4 + amount * 0.6) / 170.).min(1.);
                effects.draining = effects.water >= 1.;
            } else if self.audio.now_playing.is_none() {
                effects.water = (effects.water - dt / 8.).max(0.);
            }
        }
        let floor = ctx.screen.bottom() - effects.water * (ctx.screen.height() + 16.);
        particles(ctx, &look, amount, effects.clock as f32, beat, floor);
        // The profile picture, or the corner where it would be.
        let picture = Some(self.v.picture).filter(|r| r.width() > 0.).unwrap_or_else(|| rect(ctx.screen.right() - 44., 16., 32., 32.));
        let mouth = vec2(picture.center().x, (floor + 12.).clamp(picture.bottom() + 40., ctx.screen.bottom() - 6.));
        if effects.water > 0.002 {
            let pipe = if effects.draining { effects.pipe } else { 0. };
            water(ctx, &mut effects.surface, effects.water, effects.clock as f32, beat, effects.pointer, pipe, mouth);
        }
        if effects.pipe > 0. {
            drink(ctx, picture, mouth, effects.pipe, effects.clock as f32);
        }
        effects.pointer = ctx.input.pointer;
        let flash = effects.clock as f32 % 11.;
        if flash < 0.08 || (0.2..0.3).contains(&flash) {
            let all = ctx.screen;
            ctx.background().fill(all, 0., Color::hex(0xdbe8ff).fade(0.16));
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn only_youtube_is_downloaded() {
        assert!(is_youtube("https://youtu.be/abc"));
        assert!(is_youtube("https://www.youtube.com/watch?v=abc"));
        assert!(!is_youtube("https://youtube.com.evil.example/a"));
        assert!(!is_youtube("https://user@youtube.com/a"));
        assert!(!is_youtube("http://youtube.com/a"));
        assert!(!is_youtube("--exec=calc"));
    }

    #[test]
    fn pictures_stay_with_the_old_path() {
        assert!(!needs_import("C:/a.png"));
        assert!(needs_import("C:/a.GIF"));
    }

    #[test]
    fn a_shared_effect_cannot_ask_for_too_much() {
        let p = Particles::parse(r##"{"color":"#ff0000","count":99999,"size":1e9,"fall":-50,"shape":"glow"}"##).unwrap();
        assert_eq!((p.count, p.size, p.fall, p.shape), (600, 40., -3., Shape::Glow));
        assert!(Particles::parse("not json").is_none());
        assert!(Particles::parse(EXAMPLE).is_some());
    }

    #[test]
    fn a_push_spreads_and_dies_down() {
        let mut water = Surface::default();
        water.resize(700.);
        water.poke(350., 6.);
        for _ in 0..12 {
            water.step();
        }
        assert!(water.at(390.).abs() > 0.05, "it spread");
        for _ in 0..1500 {
            water.step();
        }
        assert!(water.height.iter().all(|h| h.abs() < 0.05), "it settled");
    }

    #[test]
    fn a_beat_is_a_rise_in_bass() {
        let mut state = EffectState::default();
        for _ in 0..100 {
            state.hear(0.5, 0.05);
        }
        assert!(state.beat < 0.05);
        state.hear(0.8, 0.05);
        assert!(state.beat > 0.9);
    }
}

#[cfg(all(test, windows))]
mod decode_tests {
    use super::*;

    /// Needs ffmpeg to make the clips. A second of video has to loop, so 30 frames take a rewind.
    #[test]
    #[ignore = "needs ffmpeg"]
    fn a_video_loops_and_a_gif_is_converted() {
        let dir = std::env::temp_dir().join(format!("mystify-motion-{}", std::process::id()));
        std::fs::create_dir_all(&dir).unwrap();
        let (mp4, gif) = (dir.join("a.mp4"), dir.join("a.gif"));
        for out in [&mp4, &gif] {
            run("ffmpeg", &["-y".as_ref(), "-f".as_ref(), "lavfi".as_ref(), "-i".as_ref(), "testsrc=d=1:s=640x360:r=25".as_ref(), "-pix_fmt".as_ref(), if out == &mp4 { "yuv420p".as_ref() } else { "rgb8".as_ref() }, out.as_os_str()]).unwrap();
        }
        for source in [&mp4, &gif] {
            let path = import(source.to_str().unwrap(), &dir.join("in")).unwrap();
            let video = Video::open(&path);
            for _ in 0..30 {
                let frame = video.frames.recv_timeout(Duration::from_secs(10)).expect("a frame");
                assert_eq!(frame.len(), (W * H * 3 / 2) as usize);
            }
        }
        std::fs::remove_dir_all(&dir).ok();
    }
}

#[cfg(all(test, windows))]
mod looks {
    use super::*;
    use rust_glass::{app::{App, FrameInfo}, headless::Headless};

    struct Pool(Surface, f32);
    impl App for Pool {
        fn update(&mut self, ctx: &mut Context, _: &FrameInfo) {
            self.1 += 1. / 30.;
            let all = ctx.screen;
            ctx.background().fill(all, 0., Color::hex(0x101522));
            let floor = ctx.screen.bottom() - 0.5 * (ctx.screen.height() + 16.);
            particles(ctx, &Particles::built_in("Rain").unwrap(), 0.6, self.1, 0., floor);
            water(ctx, &mut self.0, 0.5, self.1, 0.3, None, 1., vec2(700., 262.));
            drink(ctx, rect(684., 16., 32., 32.), vec2(700., 262.), 1., self.1);
        }
    }

    /// Writes a picture of the rain and the water to MYSTIFY_DOCK_SHOT.
    #[test]
    #[ignore = "needs a GPU"]
    fn water_looks() {
        let folder = PathBuf::from(std::env::var("MYSTIFY_DOCK_SHOT").unwrap());
        let mut host = Headless::new(800, 500, 1.).unwrap();
        let mut pool = Pool(Surface::default(), 0.);
        for _ in 0..90 {
            host.ctx.request_repaint();
            host.step(&mut pool, 1. / 30., &[]);
        }
        image::save_buffer(folder.join("water.png"), &host.pixels(), 800, 500, image::ExtendedColorType::Rgba8).unwrap();
    }
}

#[cfg(all(test, feature = "lab"))]
impl EffectState {
    /// For the screenshots: as if it had rained this long.
    pub fn flood(&mut self, level: f32) {
        self.water = level;
        self.draining = level >= 1.;
        self.pipe = 0.;
    }
}
