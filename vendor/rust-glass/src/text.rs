//! Text layout. Text uses the interface font of the platform, shaped by
//! cosmic-text. Layouts are cached, so laying out the same text every frame
//! is cheap.

use std::collections::HashMap;
use std::hash::{Hash, Hasher};
use std::rc::Rc;

use cosmic_text::{
    Align as CtAlign, Attrs, AttrsList, Buffer, CacheKey, CacheKeyFlags, Family, FontSystem, Metrics, Shaping,
    SwashCache, SwashContent, Weight as CtWeight, Wrap, fontdb,
};

use unicode_segmentation::UnicodeSegmentation;

use crate::geometry::{Vec2, vec2};
use crate::icon::Icon;

pub(crate) const ATLAS_SIZE: u32 = 2048;
/// The glyph atlas grows to this size before it is ever cleared.
pub(crate) const MAX_ATLAS_SIZE: u32 = 4096;
pub(crate) const SPRITE_ATLAS_SIZE: u32 = if cfg!(target_os = "android") { 1024 } else { 512 };

/// Font weight.
#[derive(Clone, Copy, Debug, PartialEq, Eq, Hash, Default)]
pub enum Weight {
    /// 400.
    #[default]
    Regular,
    /// 500.
    Medium,
    /// 600.
    Semibold,
    /// 700.
    Bold,
    /// 900, for very large titles.
    Black,
}

impl Weight {
    fn value(self) -> u16 {
        match self {
            Weight::Regular => 400,
            Weight::Medium => 500,
            Weight::Semibold => 600,
            Weight::Bold => 700,
            Weight::Black => 900,
        }
    }
}

/// Horizontal alignment of wrapped lines.
#[derive(Clone, Copy, Debug, PartialEq, Eq, Hash, Default)]
pub enum TextAlign {
    /// Lines start at the left edge.
    #[default]
    Left,
    /// Lines are centered.
    Center,
    /// Lines end at the right edge.
    Right,
}

/// How text is set: size, weight, font and wrapping.
#[derive(Clone, Copy, Debug, PartialEq)]
pub struct TextStyle {
    /// Font size in points.
    pub size: f32,
    /// Font weight.
    pub weight: Weight,
    /// Use the monospace font.
    pub mono: bool,
    /// Wrap lines at this width in points. `None` keeps one line.
    pub wrap: Option<f32>,
    /// Alignment of wrapped lines.
    pub align: TextAlign,
    /// Distance between lines, as a multiple of the usual one.
    pub leading: f32,
}

impl TextStyle {
    /// Creates a regular, unwrapped style of `size` points.
    pub fn new(size: f32) -> Self {
        Self { size, weight: Weight::Regular, mono: false, wrap: None, align: TextAlign::Left, leading: 1.0 }
    }
    /// Sets the weight.
    pub fn weight(mut self, weight: Weight) -> Self {
        self.weight = weight;
        self
    }
    /// Uses the monospace font.
    pub fn mono(mut self) -> Self {
        self.mono = true;
        self
    }
    /// Wraps lines at `width` points.
    pub fn wrap(mut self, width: f32) -> Self {
        self.wrap = Some(width);
        self
    }
    /// Sets the alignment of wrapped lines.
    pub fn align(mut self, align: TextAlign) -> Self {
        self.align = align;
        self
    }
    /// Moves lines apart by a multiple of their usual distance.
    pub fn leading(mut self, leading: f32) -> Self {
        self.leading = leading;
        self
    }
}

#[derive(Clone, Debug)]
#[cfg_attr(not(target_os = "android"), derive(Copy))]
pub(crate) struct Glyph {
    /// UTF-8 start of the shaped cluster, including preceding source lines.
    pub start: usize,
    /// Pen position in points, relative to the layout origin. `y` is the baseline.
    pub pos: Vec2,
    font: fontdb::ID,
    glyph: u16,
    weight: CtWeight,
    flags: CacheKeyFlags,
    /// Source UTF-8 cluster when the glyph represents an emoji/pictograph, used as a
    /// fallback key for Android's native Skia renderer when swash cannot rasterize COLRv1.
    #[cfg(target_os = "android")]
    emoji: Option<Box<str>>,
}

#[derive(Clone, Debug)]
pub(crate) struct Line {
    pub top: f32,
    pub height: f32,
    /// Byte range in the source text.
    pub start: usize,
    pub end: usize,
    /// (byte offset, x) for every cursor stop on the line, in order.
    pub stops: Vec<(usize, f32)>,
}

/// Text that has been shaped and laid out. Paint it with
/// [`Painter::text`](crate::Painter::text).
#[derive(Clone, Debug)]
pub struct TextLayout {
    /// Size of the laid out text in points.
    pub size: Vec2,
    /// Font size it was laid out at.
    pub font_size: f32,
    pub(crate) glyphs: Vec<Glyph>,
    pub(crate) lines: Vec<Line>,
}

impl TextLayout {
    /// Returns the caret before byte `index` as `(x, top, height)`.
    pub fn caret(&self, index: usize) -> (f32, f32, f32) {
        for (i, l) in self.lines.iter().enumerate() {
            let last = i + 1 == self.lines.len();
            if index <= l.end || last {
                let next_starts_here = !last && self.lines[i + 1].start == index && index == l.end;
                if next_starts_here {
                    continue;
                }
                let x = l.stops.iter().rev().find(|s| s.0 <= index).map_or(0.0, |s| s.1);
                return (x, l.top, l.height);
            }
        }
        (0.0, 0.0, self.font_size * 1.3)
    }

    /// Left and right end of what lies between two bytes, on the line the first of them is on.
    pub fn span(&self, start: usize, end: usize) -> Option<(f32, f32)> {
        let line = self.lines.iter().find(|l| l.start <= start && start < l.end)?;
        let cells = line.stops.windows(2).filter(|c| (start..end).contains(&c[0].0));
        cells.fold(None, |found, c| {
            let (a, b) = found.unwrap_or((f32::MAX, f32::MIN));
            Some((a.min(c[0].1), b.max(c[1].1)))
        })
    }

    /// Returns the byte index closest to `point`.
    pub fn hit(&self, point: Vec2) -> usize {
        let p = point;
        let Some(line) = self.lines.iter().find(|l| p.y < l.top + l.height).or(self.lines.last()) else {
            return 0;
        };
        let mut best = (f32::MAX, line.start);
        for &(i, x) in &line.stops {
            let d = (x - p.x).abs();
            if d < best.0 {
                best = (d, i);
            }
        }
        best.1
    }
}

/// A mask blurred with a Gaussian of `sigma` pixels, and by how many pixels it grew on every side.
fn blurred(data: &[u8], w: usize, h: usize, sigma: f32) -> (Vec<u8>, usize) {
    let pad = (sigma * 2.6).ceil().max(1.0) as usize;
    let kernel: Vec<f32> = (0..=2 * pad).map(|i| (-0.5 * ((i as f32 - pad as f32) / sigma).powi(2)).exp()).collect();
    let sum: f32 = kernel.iter().sum();
    let (wide, tall) = (w + 2 * pad, h + 2 * pad);
    let mut rows = vec![0f32; wide * h];
    for y in 0..h {
        for x in 0..w {
            let v = data[y * w + x] as f32;
            if v > 0.0 {
                for (i, k) in kernel.iter().enumerate() {
                    rows[y * wide + x + i] += v * k / sum;
                }
            }
        }
    }
    let mut out = vec![0f32; wide * tall];
    for y in 0..h {
        for (i, k) in kernel.iter().enumerate() {
            for x in 0..wide {
                out[(y + i) * wide + x] += rows[y * wide + x] * k / sum;
            }
        }
    }
    (out.into_iter().map(|v| v.round().min(255.0) as u8).collect(), pad)
}

/// Where a rasterized glyph lives in its atlas.
#[derive(Clone, Copy, Debug)]
pub(crate) struct AtlasEntry {
    pub uv: [f32; 4],
    pub offset: Vec2,
    pub size: Vec2,
    pub color: bool,
}

pub(crate) struct AtlasUpload {
    pub color: bool,
    pub x: u32,
    pub y: u32,
    pub w: u32,
    pub h: u32,
    pub data: Vec<u8>,
}

struct Shelf {
    size: u32,
    x: u32,
    y: u32,
    row: u32,
}

impl Shelf {
    fn new(size: u32) -> Self {
        Self { size, x: 1, y: 1, row: 0 }
    }
    fn allocate(&mut self, w: u32, h: u32) -> Option<(u32, u32)> {
        if self.x + w + 1 > self.size {
            self.x = 1;
            self.y += self.row + 1;
            self.row = 0;
        }
        if self.y + h + 1 > self.size || w + 2 > self.size {
            return None;
        }
        let at = (self.x, self.y);
        self.x += w + 1;
        self.row = self.row.max(h);
        Some(at)
    }
}

#[derive(Clone, Copy, PartialEq, Eq, Hash)]
enum Key {
    Glyph(CacheKey),
    /// Its light, by the reach in tenths of a pixel.
    Glow(CacheKey, u32),
    Icon(Icon, u32),
    /// Native Android-rendered color emoji keyed by (cluster hash, half-pixel size).
    #[cfg(target_os = "android")]
    Emoji(u64, u32),
}

#[cfg(target_os = "android")]
static ANDROID_EMOJI: std::sync::OnceLock<
    fn(&str, f32) -> Option<(u32, u32, Vec<u8>, f32, f32)>,
> = std::sync::OnceLock::new();

/// Registers the native Android Canvas emoji renderer used when `swash` cannot rasterize
/// a color emoji font (e.g. `COLRv1` `NotoColorEmoji.ttf` on Android 13+ / HyperOS).
#[cfg(target_os = "android")]
pub fn set_android_emoji_renderer(f: fn(&str, f32) -> Option<(u32, u32, Vec<u8>, f32, f32)>) {
    let _ = ANDROID_EMOJI.set(f);
}

/// Lays out text and keeps the fonts. Reach it through
/// [`Context::text`](crate::Context::text).
pub struct TextEngine {
    pub(crate) fonts: FontSystem,
    swash: SwashCache,
    buffer: Buffer,
    /// Layouts by key, with the frame and time they were last used.
    layouts: HashMap<u64, (Rc<TextLayout>, u64, f64)>,
    retention: f64,
    time: f64,
    atlas: HashMap<Key, Option<AtlasEntry>>,
    shelf: Shelf,
    sprite_shelf: Shelf,
    pub(crate) uploads: Vec<AtlasUpload>,
    /// Family name of the interface font. Change it after
    /// [`TextEngine::add_font`] to use your own font.
    pub sans: String,
    /// Family name of the display font for big titles (falls back to `sans`).
    pub title: String,
    /// Family that draws the characters `sans` lacks, for fonts that keep some
    /// scripts in a family of their own. Empty for none.
    pub sans_companion: String,
    /// The same for `title`.
    pub title_companion: String,
    /// Family name of the monospace font.
    pub mono: String,
    frame: u64,
    full: bool,
    ppp: f32,
    /// Width and height of the glyph atlas in pixels.
    pub(crate) atlas_size: u32,
    /// The atlases were emptied since the renderer last uploaded, so what it
    /// shows from the last frame is no longer valid.
    pub(crate) atlas_reset: bool,
    grown: bool,
    pending_system: Option<std::sync::mpsc::Receiver<(fontdb::Database, String, String)>>,
    system_ready: Option<Box<dyn FnOnce() + Send>>,
    system_requested: bool,
    added_fonts: Vec<PendingFont>,
    /// Incremented whenever loaded fonts, locale, or DPI change so callers can invalidate width caches.
    font_revision: u64,
    /// Cached installed-font family fallback for characters that shaped as `.notdef`.
    char_fallback: HashMap<char, Option<String>>,
}

enum PendingFont {
    Raw(Vec<u8>),
    Lazy(Box<dyn FnOnce() -> Vec<u8> + Send>),
}

impl PendingFont {
    fn into_bytes(self) -> Vec<u8> {
        match self {
            Self::Raw(bytes) => bytes,
            Self::Lazy(load) => load(),
        }
    }
}

impl Default for TextEngine {
    fn default() -> Self {
        Self::new()
    }
}

impl TextEngine {
    /// Glyphs wait to be uploaded.
    pub(crate) fn has_news(&self) -> bool {
        self.atlas_reset || !self.uploads.is_empty()
    }

    fn load_system_db() -> (fontdb::Database, String, String) {
        let mut db = fontdb::Database::new();
        #[cfg(target_os = "android")]
        let (sans, mono) = load_android_system_fonts(&mut db);
        #[cfg(not(target_os = "android"))]
        let (sans, mono) = {
            db.load_system_fonts();
            let has =
                |db: &fontdb::Database, name: &str| db.faces().any(|f| f.families.iter().any(|x| x.0 == name));
            let pick =
                |db: &fontdb::Database, names: &[&str]| names.iter().find(|n| has(db, n)).map(|n| n.to_string());
            // The platform's own interface font, so text matches other native apps.
            let sans = pick(
                &db,
                &[
                    "SF Pro Text",
                    ".SF NS",
                    "Inter",
                    "Segoe UI Variable",
                    "Segoe UI",
                    "Cantarell",
                    "Noto Sans",
                    "DejaVu Sans",
                    "Arial",
                ],
            )
            .unwrap_or_else(|| "sans-serif".into());
            let mono = pick(
                &db,
                &["SF Mono", "Cascadia Mono", "Consolas", "JetBrains Mono", "Menlo", "DejaVu Sans Mono"],
            )
            .unwrap_or_else(|| "monospace".into());
            (sans, mono)
        };
        (db, sans, mono)
    }

    fn from_parts(
        db: fontdb::Database,
        sans: String,
        mono: String,
        pending_system: Option<std::sync::mpsc::Receiver<(fontdb::Database, String, String)>>,
    ) -> Self {
        let fonts = make_font_system("en-US".into(), db);
        let buffer = Buffer::new_empty(Metrics::new(16.0, 20.0));
        Self {
            fonts,
            swash: SwashCache::new(),
            buffer,
            layouts: HashMap::new(),
            atlas: HashMap::new(),
            shelf: Shelf::new(ATLAS_SIZE),
            sprite_shelf: Shelf::new(SPRITE_ATLAS_SIZE),
            uploads: Vec::new(),
            title: sans.clone(),
            sans,
            sans_companion: String::new(),
            title_companion: String::new(),
            mono,
            frame: 0,
            full: false,
            ppp: 1.0,
            retention: 15.0,
            time: 0.0,
            atlas_size: ATLAS_SIZE,
            atlas_reset: false,
            grown: false,
            pending_system,
            system_ready: None,
            system_requested: false,
            added_fonts: Vec::new(),
            font_revision: 0,
            char_fallback: HashMap::new(),
        }
    }

    /// Loads the system fonts and picks the interface font of the platform.
    pub fn new() -> Self {
        let (db, sans, mono) = Self::load_system_db();
        let mut engine = Self::from_parts(db, sans, mono, None);
        engine.system_requested = true;
        engine
    }

    /// Starts immediately without scanning system fonts. The background scan only
    /// starts once [`Self::request_system_fonts`] is triggered (missing glyph fallback,
    /// CJK/Indic locale, or missing requested family), saving tens of megabytes of RAM.
    pub(crate) fn new_deferred(on_ready: impl FnOnce() + Send + 'static) -> Self {
        let mut engine = Self::from_parts(fontdb::Database::new(), "sans-serif".into(), "monospace".into(), None);
        engine.system_ready = Some(Box::new(on_ready));
        engine
    }

    /// Triggers background loading of the system font database once, if deferred.
    pub fn request_system_fonts(&mut self) {
        if self.system_requested || self.pending_system.is_some() {
            return;
        }
        let Some(on_ready) = self.system_ready.take() else {
            return;
        };
        self.system_requested = true;
        let (tx, rx) = std::sync::mpsc::channel();
        self.pending_system = Some(rx);
        std::thread::spawn(move || {
            let loaded = Self::load_system_db();
            if tx.send(loaded).is_ok() {
                on_ready();
            }
        });
    }

    fn apply_system_fonts(&mut self, mut db: fontdb::Database, sans: String, mono: String) {
        self.pending_system = None;
        self.system_ready = None;
        self.system_requested = true;
        for font in std::mem::take(&mut self.added_fonts) {
            db.load_font_data(font.into_bytes());
        }
        if self.sans == "sans-serif" {
            self.sans = sans.clone();
        }
        if self.title == "sans-serif" {
            self.title = sans;
        }
        if self.mono == "monospace" {
            self.mono = mono;
        }
        let locale = self.fonts.locale().to_owned();
        self.fonts = make_font_system(locale, db);
        self.layouts.clear();
        self.char_fallback.clear();
        self.font_revision = self.font_revision.wrapping_add(1);
    }

    /// Integrates background-loaded system fonts once ready. Returns `true` if layouts were invalidated.
    pub(crate) fn poll_system_fonts(&mut self) -> bool {
        let arrived = match &self.pending_system {
            Some(rx) => rx.try_recv().ok(),
            None => None,
        };
        let Some((db, sans, mono)) = arrived else {
            return false;
        };
        self.apply_system_fonts(db, sans, mono);
        true
    }

    /// Sets the language of the text, like `ja` or `zh-CN`. Chinese and Japanese share characters
    /// that are drawn differently, so it decides which font of the system they come from.
    pub fn set_locale(&mut self, locale: &str) {
        if matches!(locale.split(['-', '_']).next(), Some("hi" | "zh" | "ja" | "ko")) {
            self.request_system_fonts();
        }
        if self.fonts.locale() != locale {
            let empty = make_font_system(String::new(), fontdb::Database::new());
            let (_, db) = std::mem::replace(&mut self.fonts, empty).into_locale_and_db();
            self.fonts = make_font_system(locale.into(), db);
            self.layouts.clear();
            self.char_fallback.clear();
            self.font_revision = self.font_revision.wrapping_add(1);
        }
    }

    /// Adds a font file. Its family becomes available by name.
    pub fn add_font(&mut self, bytes: Vec<u8>) {
        if !self.system_requested {
            self.added_fonts.push(PendingFont::Raw(bytes.clone()));
        }
        self.fonts.db_mut().load_font_data(bytes);
        self.layouts.clear();
        self.char_fallback.clear();
        self.font_revision = self.font_revision.wrapping_add(1);
    }

    /// Queues a companion font to be loaded alongside the deferred system font database
    /// instead of parsing it synchronously before frame 1.
    pub fn add_font_deferred(&mut self, bytes: Vec<u8>) {
        if !self.system_requested {
            self.added_fonts.push(PendingFont::Raw(bytes));
        } else {
            self.add_font(bytes);
        }
    }

    /// Queues a lazily-produced (e.g. compressed) companion font to be loaded only when
    /// system fallback fonts are actually requested.
    pub fn add_font_deferred_fn(&mut self, loader: impl FnOnce() -> Vec<u8> + Send + 'static) {
        if !self.system_requested {
            self.added_fonts.push(PendingFont::Lazy(Box::new(loader)));
        } else {
            self.add_font(loader());
        }
    }

    /// Keeps layouts that are not drawn for at least `keep`. A layout is
    /// dropped only when both this time and 240 frames have passed since it
    /// was last used. The default is 30 seconds.
    pub fn set_retention(&mut self, keep: std::time::Duration) {
        self.retention = keep.as_secs_f64();
    }

    /// Monotonically increasing revision bumped whenever fonts, locale, or scale change.
    pub fn font_revision(&self) -> u64 {
        self.font_revision
    }

    /// Number of laid out texts in the cache.
    pub fn cached_layouts(&self) -> usize {
        self.layouts.len()
    }

    /// Clears stale shaped text layouts when the window is hidden or minimized,
    /// keeping layouts used on the last rendered frame to avoid restore flicker.
    pub fn trim_idle(&mut self) {
        let f = self.frame;
        self.layouts.retain(|_, v| f.saturating_sub(v.1) <= 1);
        self.layouts.shrink_to_fit();
        self.swash = SwashCache::new();
    }

    pub(crate) fn begin_frame(&mut self, ppp: f32, time: f64) {
        self.frame += 1;
        self.time = time;
        if ppp != self.ppp {
            self.ppp = ppp;
            self.layouts.clear();
            self.char_fallback.clear();
            self.font_revision = self.font_revision.wrapping_add(1);
            self.full = true;
        }
        if self.full {
            // Start over with an empty atlas; visible glyphs are rasterized again
            // during this frame.
            self.full = false;
            self.atlas.clear();
            self.swash = SwashCache::new();
            self.shelf = Shelf::new(self.atlas_size);
            self.sprite_shelf = Shelf::new(SPRITE_ATLAS_SIZE);
            self.uploads.clear();
            self.atlas_reset = true;
        }
        if self.frame.is_multiple_of(240) {
            let (f, now, keep) = (self.frame, self.time, self.retention);
            // A budget keeps text that changes all the time, such as a clock,
            // from filling memory while the time limit has not passed.
            let keep = if self.layouts.len() > 4_096 { 0.0 } else { keep };
            self.layouts.retain(|_, v| f - v.1 < 240 || now - v.2 < keep);
            if self.layouts.capacity() > 8_192 && self.layouts.len() < 2_048 {
                self.layouts.shrink_to_fit();
            }
        }
    }

    /// Lays out `text` in `style`. Results are cached.
    pub fn layout(&mut self, text: &str, style: &TextStyle) -> Rc<TextLayout> {
        if self.fonts.db().is_empty() {
            self.request_system_fonts();
            if let Some(rx) = self.pending_system.take() {
                if let Ok((db, sans, mono)) = rx.recv() {
                    self.apply_system_fonts(db, sans, mono);
                }
            }
        }
        let st = style;
        let mut h = std::hash::DefaultHasher::new();
        text.hash(&mut h);
        st.size.to_bits().hash(&mut h);
        st.weight.hash(&mut h);
        st.mono.hash(&mut h);
        st.wrap.map(f32::to_bits).hash(&mut h);
        st.align.hash(&mut h);
        st.leading.to_bits().hash(&mut h);
        let key = h.finish();
        if let Some((l, used, at)) = self.layouts.get_mut(&key) {
            (*used, *at) = (self.frame, self.time);
            return l.clone();
        }
        let l = Rc::new(self.shape(text, st));
        self.layouts.insert(key, (l.clone(), self.frame, self.time));
        l
    }

    fn shape(&mut self, text: &str, st: &TextStyle) -> TextLayout {
        let ppp = self.ppp;
        let px = st.size * ppp;
        let line_h = (px * 1.28 * st.leading).round();
        let display = !st.mono
            && st.size >= 19.0
            && matches!(st.weight, Weight::Bold | Weight::Black)
            && !self.title.is_empty();
        let (family, companion) = if st.mono {
            (self.mono.clone(), String::new())
        } else if display {
            (self.title.clone(), self.title_companion.clone())
        } else {
            (self.sans.clone(), self.sans_companion.clone())
        };
        let mut attrs = Attrs::new().family(Family::Name(&family)).weight(CtWeight(st.weight.value()));
        if display && st.weight == Weight::Black {
            // Spotify's large display headings use tighter tracking.
            attrs = attrs.letter_spacing(-0.04);
        }
        let align = match st.align {
            TextAlign::Left => None,
            TextAlign::Center => Some(CtAlign::Center),
            TextAlign::Right => Some(CtAlign::Right),
        };
        let mut need_system = false;
        if st.mono && !self.system_requested {
            let has_mono = self.fonts.db().faces().any(|f| f.families.iter().any(|x| x.0 == family));
            if !has_mono {
                need_system = true;
            }
        }
        let mut cjk_overrides: HashMap<char, (String, CtWeight)> = HashMap::new();
        #[cfg(target_os = "android")]
        if !text.is_ascii() && self.system_requested && self.pending_system.is_none() {
            for c in text.chars() {
                if (is_cjk_char(c) || is_emoji_char(c)) && !cjk_overrides.contains_key(&c) {
                    if let Some(fam) = self.find_char_fallback(c) {
                        let w = self.resolve_fallback_weight(&fam, attrs.weight);
                        cjk_overrides.insert(c, (fam, w));
                    }
                }
            }
        }
        let b = &mut self.buffer;
        b.set_metrics(Metrics::new(px, line_h));
        // cosmic-text 0.19 drops the first LTR run of an RTL paragraph in its
        // Wrap::None path (e.g. "160 كيلوبت/ث"). Its wrapping path lays out the
        // same runs correctly, and with no width it never wraps.
        b.set_wrap(Wrap::WordOrGlyph);
        b.set_size(st.wrap.map(|w| w * ppp), None);
        b.set_text(text, &attrs, Shaping::Advanced, align);
        let initial_overrides = (!cjk_overrides.is_empty()).then_some(&cjk_overrides);
        if !text.is_ascii() {
            if place_missing(b, &mut self.fonts, &attrs, &family, &companion, initial_overrides) {
                need_system = true;
            }
        }
        b.shape_until_scroll(&mut self.fonts, false);
        if !text.is_ascii() && self.system_requested && self.pending_system.is_none() {
            let mut missing_chars: Vec<char> = Vec::new();
            for run in b.layout_runs() {
                if let Some(line) = b.lines.get(run.line_i) {
                    let lt = line.text();
                    for g in run.glyphs {
                        if g.glyph_id == 0 {
                            if let Some(c) = lt.get(g.start..).and_then(|s| s.chars().next()) {
                                if !c.is_ascii() && !missing_chars.contains(&c) {
                                    missing_chars.push(c);
                                }
                            }
                        }
                    }
                }
            }
            if !missing_chars.is_empty() {
                let mut added = false;
                for c in missing_chars {
                    if !cjk_overrides.contains_key(&c) {
                        if let Some(fam) = self.find_char_fallback(c) {
                            let w = self.resolve_fallback_weight(&fam, attrs.weight);
                            cjk_overrides.insert(c, (fam, w));
                            added = true;
                        }
                    }
                }
                if added {
                    let b = &mut self.buffer;
                    place_missing(b, &mut self.fonts, &attrs, &family, &companion, Some(&cjk_overrides));
                    b.shape_until_scroll(&mut self.fonts, false);
                }
            }
        }
        let b = &mut self.buffer;

        // Byte offset of each source line in the full text.
        let mut line_start = vec![0usize];
        for (i, c) in text.char_indices() {
            if c == '\n' {
                line_start.push(i + 1);
            }
        }
        let mut glyphs = Vec::new();
        let mut lines: Vec<Line> = Vec::new();
        let mut width = 0f32;
        let mut last_line = None;
        for run in b.layout_runs() {
            last_line = Some(run.line_i);
            let base = line_start.get(run.line_i).copied().unwrap_or(0);
            #[cfg(target_os = "android")]
            let line_text = b.lines.get(run.line_i).map(|l| l.text()).unwrap_or("");
            let mut stops: Vec<(usize, f32)> = Vec::with_capacity(run.glyphs.len() + 1);
            let (mut start, mut end) = (usize::MAX, 0);
            for g in run.glyphs {
                #[cfg(target_os = "android")]
                let emoji = line_text
                    .get(g.start..g.end)
                    .filter(|s| s.chars().any(is_emoji_char))
                    .map(Box::<str>::from);
                glyphs.push(Glyph {
                    start: base + g.start,
                    pos: vec2(
                        (g.x + g.font_size * g.x_offset) / ppp,
                        (run.line_y + g.y - g.font_size * g.y_offset) / ppp,
                    ),
                    font: g.font_id,
                    glyph: g.glyph_id,
                    weight: g.font_weight,
                    flags: g.cache_key_flags,
                    #[cfg(target_os = "android")]
                    emoji,
                });
                stops.push((base + g.start, g.x / ppp));
                start = start.min(base + g.start);
                end = end.max(base + g.end);
            }
            let last_x = run.glyphs.last().map_or(0.0, |g| (g.x + g.w) / ppp);
            if start == usize::MAX {
                start = base;
                end = base;
            }
            stops.push((end, last_x));
            // Glyphs of right-to-left text are not ordered left to right, so measure them all.
            let right = run.glyphs.iter().fold(0f32, |m, g| m.max(g.x + g.w)) / ppp;
            let left = run.glyphs.iter().fold(0f32, |m, g| m.min(g.x)) / ppp;
            width = width.max(right - left);
            lines.push(Line { top: run.line_top / ppp, height: run.line_height / ppp, start, end, stops });
        }
        // cosmic-text lays out the empty line after a final newline itself;
        // add it only when it did not.
        if text.ends_with('\n') && last_line.is_none_or(|i| i + 1 < line_start.len()) {
            let top = lines.last().map_or(0.0, |l| l.top + l.height);
            lines.push(Line {
                top,
                height: line_h / ppp,
                start: text.len(),
                end: text.len(),
                stops: vec![(text.len(), 0.0)],
            });
        }
        if lines.is_empty() {
            lines.push(Line { top: 0.0, height: line_h / ppp, start: 0, end: 0, stops: vec![(0, 0.0)] });
        }
        if let (Some(w), true) = (st.wrap, st.align != TextAlign::Left) {
            width = w;
        }
        let height = lines.last().map_or(line_h / ppp, |l| l.top + l.height);
        if need_system {
            self.request_system_fonts();
        }
        TextLayout { size: vec2(width, height), font_size: st.size, glyphs, lines }
    }

    /// Returns the requested weight if `family` provides it (statically or via a variable `wght` axis),
    /// otherwise the closest static weight so cosmic-text's fallback selector matches `family` directly
    /// instead of skipping it and scanning unrelated fonts.
    fn resolve_fallback_weight(&mut self, family: &str, requested: CtWeight) -> CtWeight {
        let candidate = self
            .fonts
            .db()
            .query(&fontdb::Query {
                families: &[Family::Name(family)],
                weight: requested,
                ..Default::default()
            })
            .and_then(|id| Some((id, self.fonts.db().face(id)?.weight)));
        let Some((id, face_weight)) = candidate else {
            return requested;
        };
        if face_weight == requested {
            return requested;
        }
        if let Some(font) = self.fonts.get_font(id, face_weight) {
            let wght = u32::from_be_bytes(*b"wght");
            if let Some(axis) = font.as_swash().variations().find_by_tag(wght) {
                let req = requested.0 as f32;
                if req >= axis.min_value() && req <= axis.max_value() {
                    return requested;
                }
            }
        }
        face_weight
    }

    /// Finds a curated fallback font family that contains a glyph for `c`, cached across layouts.
    /// Restricting the probe to known fallback families avoids loading hundreds of system fonts at startup.
    fn find_char_fallback(&mut self, c: char) -> Option<String> {
        if let Some(cached) = self.char_fallback.get(&c) {
            return cached.clone();
        }
        let mut found = None;
        let try_family = |fonts: &mut FontSystem, fam: &str, ch: char| -> bool {
            let candidate = fonts
                .db()
                .query(&fontdb::Query {
                    families: &[Family::Name(fam)],
                    ..Default::default()
                })
                .and_then(|id| Some((id, CtWeight(fonts.db().face(id)?.weight.0))));
            if let Some((id, weight)) = candidate {
                if let Some(font) = fonts.get_font(id, weight) {
                    if font.as_swash().charmap().map(ch) != 0 {
                        return true;
                    }
                }
            }
            false
        };

        #[cfg(target_os = "android")]
        {
            let locale = self.fonts.locale().to_owned();
            if is_emoji_char(c) {
                for fam in ["Noto Color Emoji", "Noto Color Emoji Legacy", "Samsung Color Emoji", "Twemoji"] {
                    if try_family(&mut self.fonts, fam, c) {
                        found = Some(fam.to_owned());
                        break;
                    }
                }
                if found.is_none() {
                    let mut emoji_faces = Vec::new();
                    let mut seen = std::collections::HashSet::new();
                    for face in self.fonts.db().faces() {
                        let Some((name, _)) = face.families.first() else { continue };
                        if name.is_empty() || !seen.insert(name.clone()) {
                            continue;
                        }
                        if face.post_script_name.contains("Emoji") || name.contains("Emoji") {
                            emoji_faces.push((face.id, CtWeight(face.weight.0), name.clone()));
                        }
                    }
                    for (id, weight, name) in emoji_faces {
                        if let Some(font) = self.fonts.get_font(id, weight) {
                            if font.as_swash().charmap().map(c) != 0 {
                                found = Some(name);
                                break;
                            }
                        }
                    }
                }
            }
            if found.is_none() {
                if let Some(kind) = cjk_script_kind(c) {
                    for &fam in android_cjk_families(kind, &locale) {
                        if try_family(&mut self.fonts, fam, c) {
                            found = Some(fam.to_owned());
                            break;
                        }
                    }
                }
            }
            if found.is_none() {
                for &fam in ANDROID_FALLBACK_FAMILIES {
                    if try_family(&mut self.fonts, fam, c) {
                        found = Some(fam.to_owned());
                        break;
                    }
                }
            }
            // Last resort for OEM fonts with unexpected family names (e.g. MiSans/ColorOS/OneUI variants).
            // Probe non-emoji faces first so missing text glyphs never resolve to an emoji font if a text font exists.
            if found.is_none() {
                let mut text_faces = Vec::new();
                let mut emoji_faces = Vec::new();
                let mut seen_families = std::collections::HashSet::new();
                for face in self.fonts.db().faces() {
                    let Some((name, _)) = face.families.first() else { continue };
                    if name.is_empty() || !seen_families.insert(name.clone()) {
                        continue;
                    }
                    let entry = (face.id, CtWeight(face.weight.0), name.clone());
                    if face.post_script_name.contains("Emoji") || name.contains("Emoji") {
                        emoji_faces.push(entry);
                    } else {
                        text_faces.push(entry);
                    }
                }
                for (id, weight, name) in text_faces.into_iter().chain(emoji_faces) {
                    if let Some(font) = self.fonts.get_font(id, weight) {
                        if font.as_swash().charmap().map(c) != 0 {
                            found = Some(name);
                            break;
                        }
                    }
                }
            }
        }

        #[cfg(not(target_os = "android"))]
        {
            const SYMBOL_FALLBACKS: &[&str] = &[
                "Segoe UI Emoji",
                "Segoe UI Symbol",
                "Cambria Math",
                "Segoe UI Historic",
                "Apple Color Emoji",
                "Apple Symbols",
                "Noto Color Emoji",
                "Noto Sans Symbols",
                "Noto Sans Symbols 2",
                "Noto Sans Math",
            ];
            for &fam in SYMBOL_FALLBACKS {
                if try_family(&mut self.fonts, fam, c) {
                    found = Some(fam.to_owned());
                    break;
                }
            }
        }

        self.char_fallback.insert(c, found.clone());
        found
    }

    /// Rasterize (or fetch) a glyph drawn at pixel position `pos`. Returns the
    /// entry plus the integer pixel origin.
    pub(crate) fn glyph(&mut self, g: &Glyph, px: f32, pos: Vec2) -> Option<(AtlasEntry, Vec2)> {
        let (key, x, y) = CacheKey::new(g.font, g.glyph, px, (pos.x, pos.y), g.weight, g.flags);
        let k = Key::Glyph(key);
        let origin = vec2(x as f32, y as f32);
        if let Some(e) = self.atlas.get(&k) {
            if e.is_some() {
                return e.map(|e| (e, origin));
            }
        }
        #[cfg_attr(not(target_os = "android"), allow(unused_mut))]
        let mut entry = if !self.atlas.contains_key(&k) {
            let raster = self.swash.get_image_uncached(&mut self.fonts, key).and_then(|img| {
                let p = img.placement;
                if p.width == 0 || p.height == 0 {
                    return None;
                }
                let color = matches!(img.content, SwashContent::Color);
                let data = match img.content {
                    SwashContent::SubpixelMask => img.data.as_chunks::<4>().0.iter().map(|c| c[1]).collect(),
                    _ => img.data,
                };
                self.insert(color, p.width, p.height, &data, vec2(p.left as f32, -p.top as f32))
            });
            self.atlas.insert(k, raster);
            raster
        } else {
            None
        };
        #[cfg(target_os = "android")]
        if entry.is_none() {
            if let (Some(emoji), Some(renderer)) = (g.emoji.as_deref(), ANDROID_EMOJI.get()) {
                let mut h = std::hash::DefaultHasher::new();
                emoji.hash(&mut h);
                let ek = Key::Emoji(h.finish(), (px * 2.0).round().max(1.0) as u32);
                if let Some(cached) = self.atlas.get(&ek) {
                    entry = *cached;
                } else {
                    let rendered = renderer(emoji, px).and_then(|(w, h, rgba, left, top)| {
                        if w == 0 || h == 0 || rgba.len() != (w * h * 4) as usize {
                            return None;
                        }
                        self.insert(true, w, h, &rgba, vec2(left, -top))
                    });
                    self.atlas.insert(ek, rendered);
                    entry = rendered;
                }
            }
        }
        entry.map(|e| (e, origin))
    }

    /// The light around a glyph that is `px` tall, reaching `reach` pixels far. It is drawn at half
    /// that size: there is no detail in it.
    pub(crate) fn glow(&mut self, g: &Glyph, px: f32, reach: f32) -> Option<AtlasEntry> {
        let (key, ..) = CacheKey::new(g.font, g.glyph, px * 0.5, (0.0, 0.0), g.weight, g.flags);
        let k = Key::Glow(key, (reach * 10.0) as u32);
        if let Some(e) = self.atlas.get(&k) {
            return *e;
        }
        let entry = self.swash.get_image_uncached(&mut self.fonts, key).and_then(|img| {
            let p = img.placement;
            if p.width == 0 || p.height == 0 || !matches!(img.content, SwashContent::Mask) {
                return None;
            }
            let (data, pad) = blurred(&img.data, p.width as usize, p.height as usize, reach * 0.25);
            let (w, h) = (p.width + 2 * pad as u32, p.height + 2 * pad as u32);
            self.insert(false, w, h, &data, vec2((p.left - pad as i32) as f32, (-p.top - pad as i32) as f32))
        });
        self.atlas.insert(k, entry);
        entry
    }

    /// Icon rasterized at `px` by `px` pixels.
    pub(crate) fn icon(&mut self, icon: Icon, px: u32) -> Option<AtlasEntry> {
        let k = Key::Icon(icon, px);
        if let Some(e) = self.atlas.get(&k) {
            return *e;
        }
        let (data, w, h) = icon.rasterize(px);
        let entry = self.insert(false, w, h, &data, Vec2::ZERO);
        self.atlas.insert(k, entry);
        entry
    }

    fn insert(&mut self, color: bool, w: u32, h: u32, data: &[u8], offset: Vec2) -> Option<AtlasEntry> {
        let mut place = if color { self.sprite_shelf.allocate(w, h) } else { self.shelf.allocate(w, h) };
        if place.is_none() && !color && self.atlas_size < MAX_ATLAS_SIZE {
            self.grow_atlas();
            place = self.shelf.allocate(w, h);
        }
        let size = if color { SPRITE_ATLAS_SIZE } else { self.atlas_size } as f32;
        let Some((x, y)) = place else {
            self.full = true;
            return None;
        };
        // Shelf leaves a one-texel gutter. On a repack the GPU texture still
        // contains the old pixels there. Clear the shared gutter as part of
        // this upload so linear filtering never samples a previous neighbor.
        let channels = if color { 4 } else { 1 };
        let row = w as usize * channels;
        let stride = row + 2 * channels;
        let mut padded = vec![0; stride * (h as usize + 2)];
        for (src, dst) in data.chunks_exact(row).zip(padded[stride..].chunks_exact_mut(stride)) {
            dst[channels..channels + row].copy_from_slice(src);
        }
        self.uploads.push(AtlasUpload {
            color, x: x - 1, y: y - 1, w: w + 2, h: h + 2, data: padded,
        });
        Some(AtlasEntry {
            uv: [x as f32 / size, y as f32 / size, (x + w) as f32 / size, (y + h) as f32 / size],
            offset,
            size: vec2(w as f32, h as f32),
            color,
        })
    }

    /// Doubles the glyph atlas instead of emptying it. Glyphs keep their
    /// pixels in the top left quarter; the renderer copies them over.
    fn grow_atlas(&mut self) {
        self.grown = true;
        self.atlas_size *= 2;
        self.shelf.size = self.atlas_size;
        for e in self.atlas.values_mut().flatten() {
            if !e.color {
                e.uv = e.uv.map(|v| v * 0.5);
            }
        }
    }

    /// The atlas grew during this frame.
    pub(crate) fn take_grown(&mut self) -> bool {
        std::mem::take(&mut self.grown)
    }

    /// The atlas overflowed during this frame; it is rebuilt on the next one.
    pub(crate) fn needs_rebuild(&self) -> bool {
        self.full
    }
}

fn make_font_system(locale: String, db: fontdb::Database) -> FontSystem {
    FontSystem::new_with_locale_and_db(locale, db)
}

#[cfg(any(target_os = "android", test))]
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
enum CjkScript {
    Han,
    Kana,
    Hangul,
}

#[cfg(any(target_os = "android", test))]
fn cjk_script_kind(c: char) -> Option<CjkScript> {
    let u = c as u32;
    match u {
        // Hangul Syllables, Jamo, Compatibility Jamo, Jamo Extended-A/B
        0xAC00..=0xD7AF | 0x1100..=0x11FF | 0x3130..=0x318F | 0xA960..=0xA97F | 0xD7B0..=0xD7FF => {
            Some(CjkScript::Hangul)
        }
        // Hiragana, Katakana, Katakana Phonetic Extensions, Halfwidth Katakana
        0x3040..=0x309F | 0x30A0..=0x30FF | 0x31F0..=0x31FF | 0xFF65..=0xFF9F => Some(CjkScript::Kana),
        // CJK Symbols/Punct, Bopomofo, Ext A, Unified Ideographs, Compatibility, Fullwidth, Ext B..H
        0x3000..=0x303F
        | 0x3100..=0x312F
        | 0x31A0..=0x31BF
        | 0x3400..=0x4DBF
        | 0x4E00..=0x9FFF
        | 0xF900..=0xFAFF
        | 0xFE30..=0xFE4F
        | 0xFF00..=0xFF64
        | 0xFFE0..=0xFFEF
        | 0x20000..=0x2CEAF
        | 0x2CEB0..=0x2EBEF
        | 0x30000..=0x323AF => Some(CjkScript::Han),
        _ => None,
    }
}

#[cfg(any(target_os = "android", test))]
fn is_cjk_char(c: char) -> bool {
    cjk_script_kind(c).is_some()
}

#[cfg(any(target_os = "android", test))]
fn is_emoji_char(c: char) -> bool {
    let u = c as u32;
    matches!(
        u,
        0x203C
            | 0x2049
            | 0x2122
            | 0x2139
            | 0x2194..=0x21AA
            | 0x231A..=0x23FA
            | 0x24C2
            | 0x25AA..=0x27BF
            | 0x2934..=0x2935
            | 0x2B05..=0x2B55
            | 0x3030
            | 0x303D
            | 0x3297
            | 0x3299
            | 0xFE0F
            | 0x200D
            | 0x1F000..=0x1FAFF
            | 0xE0020..=0xE007F
    )
}

#[cfg(any(target_os = "android", test))]
const ANDROID_FALLBACK_FAMILIES: &[&str] = &[
    "Noto Sans CJK SC",
    "MiSans",
    "MiSans VF",
    "HarmonyOS Sans SC",
    "Noto Sans CJK TC",
    "Noto Sans CJK HK",
    "Noto Sans CJK JP",
    "Noto Sans CJK KR",
    "Droid Sans Fallback",
    "Noto Color Emoji",
    "Noto Sans Symbols",
    "Noto Sans Symbols 2",
    "Noto Sans Math",
    "Noto Sans Arabic",
    "Noto Sans Devanagari",
    "Noto Sans Bengali",
    "Noto Sans Thai",
    "Noto Sans Hebrew",
    "Noto Sans Tamil",
    "Noto Sans Telugu",
    "Noto Sans Kannada",
    "Noto Sans Malayalam",
    "Noto Sans Gujarati",
    "Noto Sans Gurmukhi",
    "Noto Sans Oriya",
    "Noto Sans Sinhala",
    "Noto Sans Khmer",
    "Noto Sans Lao",
    "Noto Sans Myanmar",
    "Noto Sans Tibetan",
    "Noto Sans Armenian",
    "Noto Sans Georgian",
    "Noto Sans Ethiopic",
    "Roboto",
    "Noto Sans",
];

#[cfg(any(target_os = "android", test))]
fn android_cjk_families(kind: CjkScript, locale: &str) -> &'static [&'static str] {
    match kind {
        CjkScript::Hangul => &[
            "Noto Sans CJK KR",
            "Noto Sans KR",
            "Source Han Sans K",
            "SamsungOneKorean",
            "NanumGothic",
            "MiSans",
            "Droid Sans Fallback",
            "Noto Sans CJK SC",
            "Noto Sans CJK JP",
        ],
        CjkScript::Kana => &[
            "Noto Sans CJK JP",
            "Noto Sans JP",
            "Source Han Sans",
            "MiSans",
            "Droid Sans Fallback",
            "Noto Sans CJK SC",
            "Noto Sans CJK TC",
        ],
        CjkScript::Han => {
            let loc = locale.to_ascii_lowercase();
            if loc.starts_with("zh-hk") || loc.contains("hant-hk") {
                &[
                    "Noto Sans CJK HK",
                    "Noto Sans CJK TC",
                    "Noto Sans TC",
                    "HarmonyOS Sans TC",
                    "Noto Sans CJK SC",
                    "MiSans",
                    "MiSans VF",
                    "Source Han Sans TC",
                    "Noto Sans CJK JP",
                    "Noto Sans CJK KR",
                    "Droid Sans Fallback",
                ]
            } else if loc.starts_with("zh-tw") || loc.contains("hant") {
                &[
                    "Noto Sans CJK TC",
                    "Noto Sans TC",
                    "Noto Sans CJK HK",
                    "HarmonyOS Sans TC",
                    "Noto Sans CJK SC",
                    "MiSans",
                    "MiSans VF",
                    "Source Han Sans TC",
                    "Noto Sans CJK JP",
                    "Noto Sans CJK KR",
                    "Droid Sans Fallback",
                ]
            } else if loc.starts_with("ja") {
                &[
                    "Noto Sans CJK JP",
                    "Noto Sans JP",
                    "Source Han Sans",
                    "Noto Sans CJK SC",
                    "Noto Sans CJK TC",
                    "Noto Sans CJK HK",
                    "Noto Sans CJK KR",
                    "MiSans",
                    "Droid Sans Fallback",
                ]
            } else if loc.starts_with("ko") {
                &[
                    "Noto Sans CJK KR",
                    "Noto Sans KR",
                    "Source Han Sans K",
                    "Noto Sans CJK SC",
                    "Noto Sans CJK TC",
                    "Noto Sans CJK HK",
                    "Noto Sans CJK JP",
                    "MiSans",
                    "Droid Sans Fallback",
                ]
            } else {
                &[
                    "Noto Sans CJK SC",
                    "Noto Sans SC",
                    "MiSans",
                    "MiSans VF",
                    "MiLanPro",
                    "HarmonyOS Sans SC",
                    "HarmonyOS Sans",
                    "OPPO Sans",
                    "OnePlus Sans",
                    "vivo Sans",
                    "Source Han Sans SC",
                    "Source Han Sans",
                    "Noto Sans CJK TC",
                    "Noto Sans CJK HK",
                    "Noto Sans CJK JP",
                    "Noto Sans CJK KR",
                    "Droid Sans Fallback",
                ]
            }
        }
    }
}

#[cfg(any(target_os = "android", test))]
fn is_font_extension(path: &std::path::Path) -> bool {
    path.extension()
        .and_then(|e| e.to_str())
        .is_some_and(|e| {
            e.eq_ignore_ascii_case("ttf")
                || e.eq_ignore_ascii_case("ttc")
                || e.eq_ignore_ascii_case("otf")
                || e.eq_ignore_ascii_case("otc")
        })
}

#[cfg(any(target_os = "android", test))]
fn strip_xml_comments(xml: &str) -> String {
    let mut out = String::with_capacity(xml.len());
    let mut rest = xml;
    while let Some(start) = rest.find("<!--") {
        out.push_str(&rest[..start]);
        let after = &rest[start + 4..];
        let Some(end) = after.find("-->") else {
            return out;
        };
        rest = &after[end + 3..];
    }
    out.push_str(rest);
    out
}

#[cfg(any(target_os = "android", test))]
fn parse_android_font_xml(xml: &str, dirs: &[&str], out: &mut Vec<std::path::PathBuf>) {
    let cleaned = strip_xml_comments(xml);
    let mut rest = cleaned.as_str();
    while let Some(start) = rest.find("<font") {
        let after_tag = &rest[start + 5..];
        let Some(first) = after_tag.as_bytes().first().copied() else { break };
        if !first.is_ascii_whitespace() && first != b'>' {
            rest = after_tag;
            continue;
        }
        let Some(open_end) = after_tag.find('>') else { break };
        let after_open = &after_tag[open_end + 1..];
        if after_tag[..open_end].trim_end().ends_with('/') {
            rest = after_open;
            continue;
        }
        let Some(close) = after_open.find("</font>") else { break };
        let raw = after_open[..close].trim();
        rest = &after_open[close + 7..];
        if raw.is_empty() {
            continue;
        }
        let path = std::path::Path::new(raw);
        if !is_font_extension(path) {
            continue;
        }
        if path.is_absolute() {
            if path.is_file() {
                out.push(path.to_path_buf());
            }
        } else {
            for dir in dirs {
                let candidate = std::path::Path::new(dir).join(raw);
                if candidate.is_file() {
                    out.push(candidate);
                    break;
                }
            }
        }
    }
}

#[cfg(target_os = "android")]
fn load_android_system_fonts(db: &mut fontdb::Database) -> (String, String) {
    use std::collections::HashSet;
    use std::path::{Path, PathBuf};

    const MAX_FONT_FILES: usize = 512;
    const ANDROID_FONT_DIRS: &[&str] = &[
        "/system/fonts",
        "/product/fonts",
        "/system_ext/fonts",
        "/vendor/fonts",
    ];
    const ANDROID_FONT_XMLS: &[&str] = &[
        "/system/etc/font_fallback.xml",
        "/system/etc/fonts.xml",
        "/product/etc/fonts_customization.xml",
        "/system_ext/etc/fonts_customization.xml",
        "/vendor/etc/fonts_customization.xml",
    ];
    const PRIORITY_FILES: &[&str] = &[
        "/system/fonts/NotoSansCJK-Regular.ttc",
        "/system/fonts/NotoSansCJK-Bold.ttc",
        "/system/fonts/NotoSansCJK-Medium.ttc",
        "/system/fonts/NotoSansCJK-Light.ttc",
        "/system/fonts/NotoSerifCJK-Regular.ttc",
        "/system/fonts/NotoSerifCJK-Bold.ttc",
        "/system/fonts/DroidSansFallback.ttf",
        "/system/fonts/DroidSansFallbackFull.ttf",
        "/system/fonts/MiSansVF.ttf",
        "/system/fonts/MiSans-Regular.ttf",
        "/system/fonts/MiSans-Medium.ttf",
        "/system/fonts/MiSans-Demibold.ttf",
        "/system/fonts/MiSans-Bold.ttf",
        "/system/fonts/MiLanProVF.ttf",
        "/system/fonts/HarmonyOS_Sans_SC.ttf",
        "/system/fonts/HarmonyOS_Sans_TC.ttf",
        "/system/fonts/NotoSansSC-Regular.otf",
        "/system/fonts/NotoSansSC-Bold.otf",
        "/system/fonts/NotoSansTC-Regular.otf",
        "/system/fonts/NotoSansJP-Regular.otf",
        "/system/fonts/NotoSansKR-Regular.otf",
        "/system/fonts/NotoColorEmoji.ttf",
        "/system/fonts/NotoColorEmojiLegacy.ttf",
        "/system/fonts/NotoColorEmojiFlags.ttf",
        "/system/fonts/NotoSansSymbols-Regular-Subsetted.ttf",
        "/system/fonts/NotoSansSymbols-Regular-Subsetted2.ttf",
        "/system/fonts/Roboto-Regular.ttf",
        "/system/fonts/Roboto-Medium.ttf",
        "/system/fonts/Roboto-Bold.ttf",
        "/system/fonts/RobotoFlex-Regular.ttf",
        "/system/fonts/DroidSansMono.ttf",
    ];

    let mut seen_files: HashSet<PathBuf> = HashSet::new();
    let mut loaded = 0usize;
    fn try_load(
        db: &mut fontdb::Database,
        path: &Path,
        seen_files: &mut HashSet<PathBuf>,
        loaded: &mut usize,
    ) {
        if *loaded >= MAX_FONT_FILES || !is_font_extension(path) {
            return;
        }
        let key = std::fs::canonicalize(path).unwrap_or_else(|_| path.to_path_buf());
        if !seen_files.insert(key) {
            return;
        }
        if db.load_font_file(path).is_ok() {
            *loaded += 1;
        }
    }

    // 1. Priority CJK, OEM, Emoji, Sans, and Mono paths first so they get loaded even if XML/read_dir misses symlinks.
    for p in PRIORITY_FILES {
        try_load(db, Path::new(p), &mut seen_files, &mut loaded);
    }

    // 2. Paths referenced by Android's font configuration XML files.
    let mut xml_paths = Vec::new();
    for xml_path in ANDROID_FONT_XMLS {
        if let Ok(xml) = std::fs::read_to_string(xml_path) {
            parse_android_font_xml(&xml, ANDROID_FONT_DIRS, &mut xml_paths);
        }
    }
    for p in &xml_paths {
        try_load(db, p, &mut seen_files, &mut loaded);
    }

    // 3. Scan standard Android font directories (depth <= 2) for any remaining vendor/OEM fonts.
    let mut seen_dirs: HashSet<PathBuf> = HashSet::new();
    let mut stack: Vec<(PathBuf, u8)> = ANDROID_FONT_DIRS
        .iter()
        .map(|d| (PathBuf::from(d), 0))
        .collect();
    while let Some((dir, depth)) = stack.pop() {
        if loaded >= MAX_FONT_FILES {
            break;
        }
        let dir_key = std::fs::canonicalize(&dir).unwrap_or_else(|_| dir.clone());
        if !seen_dirs.insert(dir_key) {
            continue;
        }
        let Ok(entries) = std::fs::read_dir(&dir) else { continue };
        for entry in entries.flatten() {
            if loaded >= MAX_FONT_FILES {
                break;
            }
            let path = entry.path();
            let Ok(meta) = std::fs::metadata(&path) else { continue };
            if meta.is_file() {
                try_load(db, &path, &mut seen_files, &mut loaded);
            } else if meta.is_dir() && depth < 2 {
                stack.push((path, depth + 1));
            }
        }
    }

    let has = |db: &fontdb::Database, name: &str| db.faces().any(|f| f.families.iter().any(|x| x.0 == name));
    let pick =
        |db: &fontdb::Database, names: &[&str]| names.iter().find(|n| has(db, n)).map(|n| n.to_string());
    let sans = pick(
        db,
        &[
            "Roboto",
            "Roboto Flex",
            "MiSans",
            "MiSans VF",
            "HarmonyOS Sans",
            "Noto Sans",
            "Droid Sans",
            "DejaVu Sans",
        ],
    )
    .unwrap_or_else(|| "sans-serif".into());
    let mono = pick(
        db,
        &["Droid Sans Mono", "Noto Sans Mono", "Cutive Mono", "Roboto Mono", "DejaVu Sans Mono"],
    )
    .unwrap_or_else(|| "monospace".into());
    if sans != "sans-serif" {
        db.set_sans_serif_family(sans.clone());
    }
    if mono != "monospace" {
        db.set_monospace_family(mono.clone());
    }
    log::info!("android fonts: loaded {loaded} files ({} faces), sans={sans}, mono={mono}", db.faces().count());
    (sans, mono)
}

/// Chooses the font of the characters that `family` lacks, before cosmic-text does. It only takes
/// a font of exactly the weight asked for. Few have a medium one, so on Windows medium Cyrillic
/// came from Yu Gothic, where each letter is as wide as a Japanese character.
fn place_missing(
    b: &mut Buffer,
    fonts: &mut FontSystem,
    attrs: &Attrs,
    family: &str,
    companion: &str,
    overrides: Option<&HashMap<char, (String, CtWeight)>>,
) -> bool {
    let face = |fonts: &FontSystem, family: &str, weight: CtWeight| {
        let families = &[Family::Name(family)];
        let id = fonts.db().query(&fontdb::Query { families, weight, ..Default::default() })?;
        Some((id, fonts.db().face(id)?.weight))
    };
    let own_info = face(fonts, family, attrs.weight).and_then(|(id, has)| {
        let weight = match attrs.weight {
            w if w == has => w,
            // A font without a medium weight draws it as regular.
            CtWeight::MEDIUM => CtWeight::NORMAL,
            // A font without a semibold weight draws it as bold.
            CtWeight::SEMIBOLD => has,
            // The system has fonts of the other weights that suit.
            _ => return None,
        };
        fonts.get_font(id, weight).map(|own| (own, weight))
    });
    if own_info.is_none() && overrides.is_none() {
        return true;
    }
    let companion_font = own_info.as_ref().and_then(|(_, weight)| {
        face(fonts, companion, *weight)
            .filter(|(_, has)| *has == *weight)
            .and_then(|(id, _)| fonts.get_font(id, *weight))
    });
    let system_weight = own_info.as_ref().map_or(attrs.weight, |(_, w)| *w);
    let system = attrs.clone().weight(system_weight);
    let beside = system.clone().family(Family::Name(companion));
    let has = |font: &cosmic_text::Font, c: char| font.as_swash().charmap().map(c) != 0;
    let mut needs_system = own_info.is_none();
    for line in &mut b.lines {
        let mut list = AttrsList::new(attrs);
        // By grapheme, so that marks stay in the font of their letter.
        for (at, g) in line.text().grapheme_indices(true) {
            let Some(c) = g.chars().next().filter(|c| !c.is_ascii()) else { continue };
            if let Some((fam, weight)) = overrides.and_then(|m| m.get(&c)) {
                let over = attrs.clone().family(Family::Name(fam)).weight(*weight);
                list.add_span(at..at + g.len(), &over);
                continue;
            }
            let Some((own, _)) = own_info.as_ref() else { continue };
            if has(own, c) {
                continue;
            }
            let by_companion = companion_font.as_ref().is_some_and(|f| has(f, c));
            if !by_companion {
                needs_system = true;
            }
            list.add_span(at..at + g.len(), if by_companion { &beside } else { &system });
        }
        line.set_attrs_list(list);
    }
    needs_system
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn a_blur_spreads_evenly_and_keeps_the_light() {
        let (out, pad) = blurred(&[255; 9], 3, 3, 2.0);
        let side = 3 + 2 * pad;
        assert_eq!(out.len(), side * side);
        let total: u32 = out.iter().map(|v| *v as u32).sum();
        assert!((total as f32 / (9.0 * 255.0) - 1.0).abs() < 0.12, "{total}");
        assert_eq!(out[side * (side / 2)], out[side * (side / 2) + side - 1]);
        assert!(out[side * (side / 2) + side / 2] > out[0]);
    }

    #[test]
    #[ignore = "requires a graphics adapter"]
    fn icon_edges_survive_atlas_reuse() {
        use crate::prelude::*;
        struct Buttons(bool);
        impl App for Buttons {
            fn update(&mut self, ctx: &mut Context, _: &FrameInfo) {
                if self.0 {
                    ctx.text.insert(false, 128, 24, &[255; 128 * 24], Vec2::ZERO);
                    return;
                }
                for (i, glyph) in [Icon::Play, Icon::Pause, Icon::ChevronLeft].into_iter().enumerate() {
                    let at = vec2(20.25 + 40. * i as f32, 20.25);
                    ctx.background().icon(at, 18.7, glyph, Color::WHITE);
                }
            }
        }
        let mut host = crate::headless::Headless::new(120, 40, 1.).unwrap();
        host.ctx.clear_color = Color::black(1.);
        host.step(&mut Buttons(false), 0.016, &[]);
        let clean = host.pixels();
        host.ctx.text.full = true;
        host.step(&mut Buttons(true), 0.016, &[]);
        host.ctx.text.full = true;
        host.step(&mut Buttons(false), 0.016, &[]);
        let changed = host.pixels().iter().zip(&clean).filter(|(a, b)| a != b).count();
        assert_eq!(changed, 0, "neighbor pixels leaked into the filtered icon");
    }

    #[test]
    fn right_to_left_text_has_its_full_width() {
        let mut t = TextEngine::new();
        let one = t.layout("ق", &TextStyle::new(16.0)).size.x;
        let all = t.layout("قوائم التشغيل", &TextStyle::new(16.0)).size.x;
        assert!(all > one * 4.0, "{one} {all}");
    }

    #[test]
    fn right_to_left_text_keeps_its_leading_number() {
        let mut t = TextEngine::new();
        for text in [
            "1,234 متابعون",
            "160 كيلوبت/ث • 0.07 غيغابايت/ساعة",
            "12 نطاقاً",
            "3 ساعات و 12 دقيقة",
            "24 بت/44.1 كيلوهرتز • FLAC",
            "50%–300% · Ctrl + زائد أو ناقص",
            "{count} مستمع شهرياً",
        ] {
            for wrap in [None, Some(120.0)] {
                let mut st = TextStyle::new(16.0);
                st.wrap = wrap;
                let l = t.layout(text, &st);
                let mut drawn: Vec<char> = l
                    .glyphs
                    .iter()
                    .filter_map(|g| text[g.start..].chars().next())
                    .filter(|c| c.is_ascii_digit())
                    .collect();
                let mut expected: Vec<char> = text.chars().filter(|c| c.is_ascii_digit()).collect();
                drawn.sort_unstable();
                expected.sort_unstable();
                assert_eq!(drawn, expected, "{text} (wrap {wrap:?})");
            }
        }
    }

    #[test]
    fn caret_and_hit_agree() {
        let mut t = TextEngine::new();
        let l = t.layout("Hello glass", &TextStyle::new(16.0));
        for i in 0..=11 {
            let (x, top, h) = l.caret(i);
            assert_eq!(l.hit(vec2(x, top + h * 0.5)), i);
        }
    }

    #[test]
    fn a_span_covers_its_bytes_and_stays_on_the_line() {
        let mut t = TextEngine::new();
        let l = t.layout("Hello glass\nab", &TextStyle::new(16.0));
        let (a, b) = l.span(6, 11).unwrap();
        assert_eq!((a, b), (l.caret(6).0, l.lines[0].stops.last().unwrap().1));
        assert_eq!(l.span(6, 14), l.span(6, 11));
        assert_eq!(l.span(12, 13).unwrap().0, 0.0);
        assert_eq!(l.span(14, 15), None);
        // From right to left the first letter is on the right.
        let l = t.layout("שלום", &TextStyle::new(16.0));
        assert!(l.span(0, 2).unwrap().0 > l.span(2, 4).unwrap().0);
    }

    #[test]
    fn multi_line_offsets() {
        let mut t = TextEngine::new();
        let l = t.layout("ab\ncd", &TextStyle::new(16.0));
        assert_eq!(l.lines.len(), 2);
        assert_eq!(l.caret(3).1, l.lines[1].top);
        assert_eq!(l.hit(vec2(0.0, l.lines[1].top + 1.0)), 3);
    }

    #[test]
    fn caret_after_a_final_newline_sits_on_the_next_line() {
        let mut t = TextEngine::new();
        let l = t.layout("ab\n", &TextStyle::new(16.0));
        assert_eq!(l.lines.len(), 2);
        let typed = t.layout("ab\nc", &TextStyle::new(16.0));
        assert_eq!(l.caret(3).1, typed.caret(3).1);
        assert_eq!(l.size.y, typed.size.y);
    }

    #[test]
    fn layout_is_cached() {
        let mut t = TextEngine::new();
        let a = t.layout("same", &TextStyle::new(14.0));
        let b = t.layout("same", &TextStyle::new(14.0));
        assert!(Rc::ptr_eq(&a, &b));
    }

    #[test]
    fn deferred_text_engine_does_not_panic_on_empty_db() {
        let mut t = TextEngine::new_deferred(|| {});
        let l = t.layout("Hello", &TextStyle::new(15.0));
        assert!(l.size.x > 0.0 && l.size.y > 0.0);
    }

    #[test]
    fn trim_idle_clears_cached_layouts() {
        let mut t = TextEngine::new();
        let _ = t.layout("cached", &TextStyle::new(14.0));
        assert_eq!(t.cached_layouts(), 1);
        // Current-frame layout is kept across idle trim to avoid restore flicker.
        t.trim_idle();
        assert_eq!(t.cached_layouts(), 1);
        t.begin_frame(1.0, 1.0);
        t.begin_frame(1.0, 2.0);
        t.trim_idle();
        assert_eq!(t.cached_layouts(), 0);
    }

    #[test]
    fn font_revision_bumps_and_notdef_fallback_finds_installed_symbols() {
        let mut t = TextEngine::new();
        let rev0 = t.font_revision();
        t.set_locale("ja-JP");
        assert!(t.font_revision() > rev0);
        let rev1 = t.font_revision();
        t.begin_frame(1.5, 0.1);
        assert!(t.font_revision() > rev1);

        // If any installed font contains a symbol, shaping must not leave it as .notdef (glyph 0).
        for ch in ['⋆', '♡', '✩', '𝜗', '🫧'] {
            let s = ch.to_string();
            let layout = t.layout(&s, &TextStyle::new(14.0));
            if t.find_char_fallback(ch).is_some() {
                assert!(
                    !layout.glyphs.is_empty() && layout.glyphs.iter().all(|g| g.glyph != 0),
                    "symbol {ch:?} (U+{:04X}) shaped as .notdef despite installed fallback",
                    ch as u32
                );
            }
        }
    }

    #[test]
    fn android_cjk_script_classification_and_locale_order() {
        assert_eq!(cjk_script_kind('中'), Some(CjkScript::Han));
        assert_eq!(cjk_script_kind('龍'), Some(CjkScript::Han));
        assert_eq!(cjk_script_kind('の'), Some(CjkScript::Kana));
        assert_eq!(cjk_script_kind('ア'), Some(CjkScript::Kana));
        assert_eq!(cjk_script_kind('한'), Some(CjkScript::Hangul));
        assert_eq!(cjk_script_kind('A'), None);
        assert_eq!(cjk_script_kind('é'), None);
        assert_eq!(cjk_script_kind('ق'), None);
        assert!(is_cjk_char('歌'));
        assert!(!is_cjk_char('a'));

        assert_eq!(android_cjk_families(CjkScript::Han, "zh")[0], "Noto Sans CJK SC");
        assert_eq!(android_cjk_families(CjkScript::Han, "zh-TW")[0], "Noto Sans CJK TC");
        assert_eq!(android_cjk_families(CjkScript::Han, "zh-HK")[0], "Noto Sans CJK HK");
        assert_eq!(android_cjk_families(CjkScript::Han, "ja")[0], "Noto Sans CJK JP");
        assert_eq!(android_cjk_families(CjkScript::Han, "ko")[0], "Noto Sans CJK KR");
        assert_eq!(android_cjk_families(CjkScript::Kana, "zh")[0], "Noto Sans CJK JP");
        assert_eq!(android_cjk_families(CjkScript::Hangul, "zh")[0], "Noto Sans CJK KR");
        assert!(ANDROID_FALLBACK_FAMILIES.contains(&"MiSans"));
        assert!(ANDROID_FALLBACK_FAMILIES.contains(&"Noto Color Emoji"));
    }

    #[test]
    fn android_font_xml_parser_handles_comments_and_paths() {
        let dir = std::env::temp_dir().join(format!("mystify-font-xml-test-{}", std::process::id()));
        let _ = std::fs::create_dir_all(&dir);
        let cjk = dir.join("NotoSansCJK-Regular.ttc");
        let commented = dir.join("CommentedOut.ttf");
        let abs = dir.join("MiSansVF.ttf");
        let txt = dir.join("notes.txt");
        for p in [&cjk, &commented, &abs, &txt] {
            let _ = std::fs::write(p, b"");
        }
        let xml = format!(
            r#"<fonts version="23">
                <!-- <font weight="400">CommentedOut.ttf</font> -->
                <family lang="zh-Hans">
                    <font weight="400" style="normal" index="2">NotoSansCJK-Regular.ttc</font>
                    <font weight="400" style="normal"/>
                    <font weight="400">notes.txt</font>
                    <font weight="400">{}</font>
                </family>
            </fonts>"#,
            abs.display()
        );
        let dir_s = dir.to_string_lossy().into_owned();
        let mut out = Vec::new();
        parse_android_font_xml(&xml, &[dir_s.as_str()], &mut out);
        let _ = std::fs::remove_dir_all(&dir);
        assert_eq!(out, vec![cjk, abs]);
    }

    #[test]
    fn emoji_char_detection_covers_playlist_emojis() {
        for c in ['🦊', '💿', '🎵', '🎤', '❤', '🔥', '✨', '🎧'] {
            assert!(is_emoji_char(c), "expected emoji detection for {c:?}");
        }
        for c in ['a', 'Z', '0', ' ', '中', 'é'] {
            assert!(!is_emoji_char(c), "did not expect emoji detection for {c:?}");
        }
    }
}
