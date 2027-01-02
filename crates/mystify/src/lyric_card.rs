//! A line of a song as a picture to paste anywhere.
use super::*;
use rust_glass::{app::{App, FrameInfo}, headless::Headless};

/// In points. The picture has [`SCALE`] times as many pixels.
const SIZE: (u32, u32) = (540, 540);
const SCALE: u32 = 2;
const PAD: f32 = 44.;

struct Card {
    line: String,
    title: String,
    artist: String,
    color: Color,
}

impl App for Card {
    fn setup(&mut self, ctx: &mut Context) {
        add_fonts(ctx);
        ctx.theme.dark = true;
    }

    fn update(&mut self, ctx: &mut Context, _: &FrameInfo) {
        let all = ctx.screen;
        region(ctx, "lyric-card", all, |ui| {
            let dark = Color::hex(0x0b0b10);
            ui.painter().gradient(all, 0., self.color.lerp(dark, 0.15), dark, vec2(0.25, 1.));
            let a = all.shrink(PAD);
            let w = a.width();
            text(ui, sub(a, 0., 0., w, 22.), "Mystify", 15., Weight::Bold, WHITE);
            let words = clamp(ui, &self.line, 36., Weight::Bold, w, 6);
            ui.painter().text(vec2(a.left(), a.top() + (a.height() - words.size.y) / 2.), &words, WHITE);
            text(ui, sub(a, 0., a.height() - 48., w, 26.), &self.title, 20., Weight::Bold, WHITE);
            text(ui, sub(a, 0., a.height() - 20., w, 20.), &self.artist, 15., Weight::Medium, WHITE.fade(0.7));
        });
    }
}

impl Card {
    fn draw(mut self) -> Result<image::RgbaImage, String> {
        let (w, h) = (SIZE.0 * SCALE, SIZE.1 * SCALE);
        let mut host = Headless::new(w, h, SCALE as f32)?;
        self.setup(&mut host.ctx);
        host.settle(&mut self, 0.5);
        image::RgbaImage::from_raw(w, h, host.pixels()).ok_or_else(|| "an incomplete picture".into())
    }
}

impl Desk {
    pub fn copy_lyric_card(&mut self, line: String) {
        let Some(song) = self.audio.now_playing.clone() else { return };
        let color = self.art.color(&song.art).or(song.color).unwrap_or(0x3b2a6e);
        let card = Card { line, title: song.title.clone(), artist: song.artist_names.clone(), color: stage_color(color) };
        let j = self.jobs.clone();
        tokio::task::spawn_blocking(move || {
            let result = card.draw().and_then(|image| native::copy_image(&image));
            j.send(Event::PictureShared(result.map(|()| None).map_err(|error| {
                eprintln!("lyric card: {error}");
                tr("Couldn't copy the picture")
            })));
        });
    }
}
