//! Downloads the current album's animated cover into the cache.
//! Playback is not wired up yet.

use super::cover_cache;
use crate::model::AnimatedCoverQuality;
use std::fs;
use std::path::{Path, PathBuf};
use std::sync::atomic::{AtomicU64, Ordering};
use std::sync::Mutex;
use std::time::{Duration, SystemTime};

const API: &str = "https://artwork.m8tec.top/api/v1/artwork/search";
#[derive(Clone, Copy)]
struct QualityProfile {
    size: u32,
    bitrate: u64,
}

fn quality_profile(quality: AnimatedCoverQuality) -> QualityProfile {
    match quality {
        AnimatedCoverQuality::Low => QualityProfile {
            size: 486,
            bitrate: 750_000,
        },
        AnimatedCoverQuality::Medium => QualityProfile {
            size: 486,
            bitrate: 1_100_000,
        },
        AnimatedCoverQuality::High => QualityProfile {
            size: 768,
            bitrate: 2_100_000,
        },
    }
}

const MAX_VIDEO: usize = 24 * 1024 * 1024;
const BUDGET: u64 = 512 * 1024 * 1024;
/// Short, because a "not found" can be temporary.
const MISSING_TTL: Duration = Duration::from_secs(24 * 60 * 60);
static NEXT_GEN: AtomicU64 = AtomicU64::new(1);
static CURRENT: Mutex<Option<(String, u64, tokio::task::JoinHandle<()>)>> = Mutex::new(None);

pub fn dir() -> PathBuf {
    cover_cache::dir().with_file_name("animated cover")
}

pub fn bytes() -> u64 {
    let Ok(entries) = fs::read_dir(dir()) else { return 0 };
    entries.flatten().filter_map(|e| e.metadata().ok()).map(|m| m.len()).sum()
}

pub fn clear() {
    let Ok(entries) = fs::read_dir(dir()) else { return };
    for entry in entries.flatten() {
        let _ = fs::remove_file(entry.path());
    }
}

pub fn cached_path(album_uri: &str, quality: AnimatedCoverQuality) -> Option<PathBuf> {
    let id = album_uri
        .strip_prefix("spotify:album:")
        .filter(|id| !id.is_empty() && id.bytes().all(|b| b.is_ascii_alphanumeric()))?;
    let base = dir();
    let preferred = base.join(format!("{id}-{}.mp4", quality_profile(quality).size));
    if preferred.is_file() {
        return Some(preferred);
    }
    for q in [
        AnimatedCoverQuality::Medium,
        AnimatedCoverQuality::Low,
        AnimatedCoverQuality::High,
    ] {
        let candidate = base.join(format!("{id}-{}.mp4", quality_profile(q).size));
        if candidate.is_file() {
            return Some(candidate);
        }
    }
    None
}


/// Safe to call every frame: only a new album starts work, and it cancels the old one.
/// Must run inside the tokio runtime.
pub fn request(album_uri: &str, album: &str, artist: &str) {
    request_with_quality(album_uri, album, artist, AnimatedCoverQuality::Medium);
}

pub fn request_with_quality(
    album_uri: &str,
    album: &str,
    artist: &str,
    quality: AnimatedCoverQuality,
) {
    let Some(id) = album_uri
        .strip_prefix("spotify:album:")
        .filter(|id| !id.is_empty() && id.bytes().all(|b| b.is_ascii_alphanumeric()))
    else {
        return;
    };
    let profile = quality_profile(quality);
    let key = format!("{id}@{}", profile.size);
    let Ok(mut current) = CURRENT.lock() else { return };
    if current.as_ref().is_some_and(|(last, _, _)| last == &key) {
        return;
    }
    if let Some((_, _, task)) = current.take() {
        task.abort();
    }
    let generation = NEXT_GEN.fetch_add(1, Ordering::Relaxed);
    let (id, album, artist) = (id.to_owned(), album.to_owned(), artist.to_owned());
    let task = tokio::spawn(async move {
        let status = match fetch(&id, &album, &artist, profile).await {
            Ok(status) => status.to_owned(),
            Err(error) => format!("failed: {error}"),
        };
        let still_current = CURRENT
            .lock()
            .ok()
            .is_some_and(|g| g.as_ref().is_some_and(|(_, gen, _)| *gen == generation));
        if still_current && fs::create_dir_all(dir()).is_ok() {
            let _ = fs::write(
                dir().join("last-status.txt"),
                format!("{artist} - {album}: {status}\n"),
            );
        }
    });
    *current = Some((key, generation, task));
}

async fn fetch(
    id: &str,
    album: &str,
    artist: &str,
    profile: QualityProfile,
) -> Result<&'static str, String> {
    let video = dir().join(format!("{id}-{}.mp4", profile.size));
    if video.is_file() {
        if let Ok(file) = fs::File::options().write(true).open(&video) {
            let _ = file.set_modified(SystemTime::now());
        }
        return Ok("already cached");
    }
    let missing = dir().join(format!("{id}.none"));
    let recent = fs::metadata(&missing)
        .and_then(|m| m.modified())
        .ok()
        .and_then(|t| t.elapsed().ok())
        .is_some_and(|age| age < MISSING_TTL);
    if recent {
        return Ok("no animated cover");
    }

    let client = reqwest::Client::builder()
        .connect_timeout(Duration::from_secs(8))
        .timeout(Duration::from_secs(60))
        .user_agent("Mystify")
        .build()
        .map_err(|e| e.to_string())?;
    let query = reqwest::Url::parse_with_params(API, &[("artist", artist), ("album", album)])
        .map_err(|e| e.to_string())?;
    let response = client.get(query).send().await.map_err(|e| e.to_string())?;
    let found = match response.status().as_u16() {
        404 => None,
        200 => {
            let body = response.bytes().await.map_err(|e| e.to_string())?;
            let json: serde_json::Value = serde_json::from_slice(&body).map_err(|e| e.to_string())?;
            // The search is fuzzy, so never keep another album's video.
            let same = json["album"].as_str().is_some_and(|found| base_name(found) == base_name(album));
            json["url"].as_str().filter(|_| same).map(str::to_owned)
        }
        other => return Err(format!("search returned {other}")),
    };
    let Some(master_url) = found else {
        if fs::create_dir_all(dir()).is_ok() {
            let _ = fs::write(&missing, "");
        }
        return Ok("no animated cover");
    };

    let master_url = apple_url(&master_url)?;
    let master = text(&client, master_url.clone()).await?;
    let variant = pick_variant(&master, profile).ok_or("no H.264 variant")?;
    let media_url = apple_url(master_url.join(variant).map_err(|e| e.to_string())?.as_str())?;
    let media = text(&client, media_url.clone()).await?;
    let file = single_file(&media).ok_or("unsupported playlist")?;
    let file_url = apple_url(media_url.join(file).map_err(|e| e.to_string())?.as_str())?;

    let mut response = client
        .get(file_url)
        .send()
        .await
        .and_then(|r| r.error_for_status())
        .map_err(|e| e.to_string())?;
    let mut data = Vec::new();
    while let Some(chunk) = response.chunk().await.map_err(|e| e.to_string())? {
        if data.len() + chunk.len() > MAX_VIDEO {
            return Err("video is too large".into());
        }
        data.extend_from_slice(&chunk);
    }
    if data.get(4..8) != Some(b"ftyp".as_slice()) {
        return Err("not an MP4 file".into());
    }
    store(&video, &data).map_err(|e| e.to_string())?;
    prune(&dir(), BUDGET);
    Ok("downloaded")
}

/// The server is a third party, so only follow HTTPS links to Apple.
fn apple_url(url: &str) -> Result<reqwest::Url, String> {
    reqwest::Url::parse(url)
        .ok()
        .filter(|u| u.scheme() == "https" && u.host_str().is_some_and(|h| h.ends_with(".apple.com")))
        .ok_or_else(|| "unexpected video address".to_owned())
}

async fn text(client: &reqwest::Client, url: reqwest::Url) -> Result<String, String> {
    client
        .get(url)
        .send()
        .await
        .and_then(|r| r.error_for_status())
        .map_err(|e| e.to_string())?
        .text()
        .await
        .map_err(|e| e.to_string())
}

/// "Starboy (Deluxe)" and "Starboy" are the same base name.
fn base_name(name: &str) -> String {
    let end = [" (", " [", " - "]
        .iter()
        .filter_map(|mark| name.find(mark))
        .min()
        .unwrap_or(name.len());
    name[..end].chars().filter(|c| c.is_alphanumeric()).flat_map(char::to_lowercase).collect()
}

/// The H.264 variant closest to `SIZE`, then to `BITRATE`.
fn pick_variant(master: &str, profile: QualityProfile) -> Option<&str> {
    let mut lines = master.lines();
    let mut best: Option<((u32, u64), &str)> = None;
    while let Some(line) = lines.next() {
        let Some(info) = line.strip_prefix("#EXT-X-STREAM-INF:") else { continue };
        let url = lines.next()?.trim();
        if !info.contains("CODECS=\"avc1") {
            continue;
        }
        let number = |key: &str| {
            let rest = &info[info.find(key)? + key.len()..];
            rest[..rest.find(|c: char| !c.is_ascii_digit()).unwrap_or(rest.len())].parse::<u64>().ok()
        };
        let Some(width) = number("RESOLUTION=") else { continue };
        let bitrate = number("AVERAGE-BANDWIDTH=").unwrap_or(0);
        let score = ((width as u32).abs_diff(profile.size), bitrate.abs_diff(profile.bitrate));
        if best.is_none_or(|(s, _)| score < s) {
            best = Some((score, url));
        }
    }
    best.map(|(_, url)| url)
}

/// The MP4 behind a byte-range playlist. `None` if it is encrypted or split into several files.
fn single_file(media: &str) -> Option<&str> {
    if media.contains("#EXT-X-KEY") {
        return None;
    }
    let map = media.lines().find_map(|l| l.strip_prefix("#EXT-X-MAP:URI=\""))?;
    let file = &map[..map.find('"')?];
    let same = media
        .lines()
        .map(str::trim)
        .filter(|l| !l.is_empty() && !l.starts_with('#'))
        .all(|l| l == file);
    same.then_some(file)
}

/// Write then rename, so a crash never leaves half a video.
fn store(path: &Path, data: &[u8]) -> std::io::Result<()> {
    if let Some(parent) = path.parent() {
        fs::create_dir_all(parent)?;
    }
    let tmp = PathBuf::from(format!("{}.part", path.display()));
    fs::write(&tmp, data)?;
    fs::rename(&tmp, path)
}

/// Deletes the least recently used videos until they fit.
fn prune(dir: &Path, budget: u64) {
    let Ok(entries) = fs::read_dir(dir) else { return };
    let mut videos: Vec<(SystemTime, u64, PathBuf)> = entries
        .flatten()
        .filter(|e| e.path().extension().is_some_and(|x| x == "mp4"))
        .filter_map(|e| {
            let meta = e.metadata().ok()?;
            Some((meta.modified().ok()?, meta.len(), e.path()))
        })
        .collect();
    videos.sort();
    let mut total: u64 = videos.iter().map(|v| v.1).sum();
    for (_, size, path) in videos {
        if total <= budget {
            break;
        }
        if fs::remove_file(path).is_ok() {
            total -= size;
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn picks_the_medium_h264_variant() {
        let line = |codec: &str, average: u32, size: u32, url: &str| {
            format!("#EXT-X-STREAM-INF:AVERAGE-BANDWIDTH={average},BANDWIDTH=1,CODECS=\"{codec}\",RESOLUTION={size}x{size}\n{url}\n")
        };
        let master = [
            line("hvc1.2", 1_100_000, 486, "hevc"),
            line("avc1.64001f", 769_481, 486, "low"),
            line("avc1.64001f", 1_127_221, 486, "medium"),
            line("avc1.64001f", 2_123_379, 768, "high"),
        ]
        .concat();
        assert_eq!(pick_variant(&master, quality_profile(AnimatedCoverQuality::Medium)), Some("medium"));
        assert_eq!(pick_variant(&master, quality_profile(AnimatedCoverQuality::Low)), Some("low"));
        assert_eq!(pick_variant(&master, quality_profile(AnimatedCoverQuality::High)), Some("high"));
    }

    #[test]
    fn reads_the_single_file_and_refuses_encryption() {
        let media = "#EXTM3U\n#EXT-X-MAP:URI=\"a.mp4\",BYTERANGE=\"898@0\"\n#EXTINF:3.7,\n#EXT-X-BYTERANGE:4@898\na.mp4\n";
        assert_eq!(single_file(media), Some("a.mp4"));
        assert_eq!(single_file(&format!("{media}#EXT-X-KEY:METHOD=SAMPLE-AES\n")), None);
    }

    #[test]
    fn album_editions_share_a_base_name() {
        assert_eq!(base_name("Starboy (Deluxe)"), base_name("STARBOY"));
        assert_ne!(base_name("Starboy"), base_name("Dawn FM"));
    }
}
