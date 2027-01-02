//! A background that follows the mood of the song: a word made from its tempo and key, and a
//! public domain picture found for that word on Openverse. Off until the listener turns it on.
use super::*;
use std::{
    hash::{DefaultHasher, Hash, Hasher},
    path::PathBuf,
};

/// Pictures kept for each mood, so that the same few are not fetched again and again.
const KEPT: u64 = 5;
/// The largest picture taken.
const MOST: usize = 8 << 20;

/// A key ending in B is major on the Camelot wheel, which sounds brighter.
fn words(bpm: f32, key: &str) -> &'static str {
    match (bpm >= 110., key.ends_with('B')) {
        (true, true) => "festival lights",
        (true, false) => "neon city night",
        (false, true) => "sunrise mountains",
        (false, false) => "rain window night",
    }
}

async fn fetch(words: &str, slot: u64, path: PathBuf) -> Option<String> {
    let http = reqwest::Client::builder()
        .user_agent("Mystify")
        .https_only(true)
        .timeout(Duration::from_secs(20))
        .build()
        .ok()?;
    let found: serde_json::Value = http
        .get("https://api.openverse.org/v1/images/")
        .query(&[("q", words), ("license", "cc0,pdm"), ("aspect_ratio", "wide"), ("size", "large"), ("page_size", "20"), ("mature", "false")])
        .send()
        .await
        .ok()?
        .error_for_status()
        .ok()?
        .json()
        .await
        .ok()?;
    let found = found["results"].as_array()?;
    // Some of them are gone from where they were, so a few are tried.
    for picture in found.iter().skip(slot as usize * 3).chain(found.iter()).take(6) {
        let Some(url) = picture["url"].as_str() else { continue };
        let Ok(mut response) = http.get(url).send().await.and_then(|r| r.error_for_status()) else { continue };
        let mut bytes = Vec::new();
        while let Ok(Some(part)) = response.chunk().await {
            bytes.extend_from_slice(&part);
            if bytes.len() > MOST {
                break;
            }
        }
        if bytes.len() <= MOST && image::load_from_memory(&bytes).is_ok() {
            std::fs::create_dir_all(path.parent()?).ok()?;
            std::fs::write(&path, &bytes).ok()?;
            return Some(path.to_string_lossy().into_owned());
        }
    }
    None
}

impl Desk {
    /// Chooses the picture for the song that plays, once for each song.
    pub fn mood_step(&mut self) {
        if !self.extra.mood_background || cfg!(any(test, feature = "lab")) {
            self.v.mood_picture = None;
            self.v.mood_song.clear();
            return;
        }
        let Some(uri) = self.audio.now_playing.as_ref().map(|t| t.uri.clone()) else { return };
        if uri == self.v.mood_song || self.v.offline {
            return;
        }
        // The tempo comes a moment after the song.
        let Some((bpm, key)) = self.tempo(&uri).map(|t| (t.bpm, t.key.clone())) else { return };
        self.v.mood_song = uri.clone();
        let words = words(bpm, &key);
        let mut hash = DefaultHasher::new();
        uri.hash(&mut hash);
        let slot = hash.finish() % KEPT;
        let path = user_data::data_dir().join("covers").join(format!("mood-{}-{slot}.img", words.replace(' ', "-")));
        if path.is_file() {
            self.v.mood_picture = Some(path.to_string_lossy().into_owned());
            return;
        }
        let jobs = self.jobs.clone();
        tokio::spawn(async move {
            if let Some(path) = fetch(words, slot, path).await {
                jobs.send(worker::Event::MoodPicture(path));
            }
        });
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn fast_and_major_is_the_brightest() {
        assert_eq!(words(128., "8B"), "festival lights");
        assert_eq!(words(80., "8A"), "rain window night");
        assert_eq!(words(80., ""), "rain window night");
    }
}
