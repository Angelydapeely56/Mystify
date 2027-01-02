//! Spotify Canvas metadata + public MP4 download for a track.

use crate::client::ApiClient;
use crate::error::SpotifyError;
use crate::pathfinder::Pathfinder;
use crate::proto::{field_bytes, field_string, first_bytes, first_varint, parse_fields};
use crate::spclient::SpClient;
use serde_json::json;

#[derive(Clone, Debug, Default, PartialEq, Eq)]
pub struct CanvasInfo {
    pub uri: String,
    pub kind: String,
    pub file_id: Option<String>,
    pub url: Option<String>,
}

/// Loads Canvas metadata via the web-player `canvas` query.
pub async fn load_canvas(
    pf: &Pathfinder,
    track_uri: &str,
) -> Result<Option<CanvasInfo>, SpotifyError> {
    let v = pf
        .web("canvas", json!({ "trackUri": track_uri }))
        .await?;
    let Some(c) = v
        .pointer("/data/trackUnion/canvas")
        .filter(|c| !c.is_null())
    else {
        return Ok(None);
    };
    let url = c
        .get("url")
        .and_then(|x| x.as_str())
        .map(str::trim)
        .filter(|s| !s.is_empty())
        .map(String::from);
    Ok(Some(CanvasInfo {
        uri: c.get("uri").and_then(|x| x.as_str()).unwrap_or("").to_string(),
        kind: c.get("type").and_then(|x| x.as_str()).unwrap_or("").to_string(),
        file_id: c
            .get("fileId")
            .and_then(|x| x.as_str())
            .map(String::from),
        url,
    }))
}

/// Loads Canvas metadata via spclient's `canvaz-cache/v0/canvases` protobuf endpoint,
/// including desktop `Client-Token`, `App-Platform`, and `Spotify-App-Version` headers.
pub async fn load_canvas_spclient(
    api: &ApiClient,
    track_uri: &str,
) -> Result<Option<CanvasInfo>, SpotifyError> {
    let mut entity = Vec::new();
    field_string(&mut entity, 1, track_uri);
    let mut body = Vec::new();
    field_bytes(&mut body, 1, &entity);
    let sp = SpClient::new(api.clone());
    let raw = sp.post_canvaz(body).await?;
    parse_canvaz_response(&raw, track_uri)
}

/// Tries Pathfinder's web `canvas` query first, then falls back to spclient's
/// `canvaz-cache/v0/canvases` protobuf endpoint if the GraphQL query fails or returns no URL.
pub async fn load_canvas_with_fallback(
    pf: &Pathfinder,
    api: &ApiClient,
    track_uri: &str,
) -> Result<Option<CanvasInfo>, SpotifyError> {
    load_canvas_with_fallback_diag(pf, api, track_uri)
        .await
        .map(|(info, _)| info)
}

/// Like [`load_canvas_with_fallback`], also returning a compact diagnostic detail string
/// explaining which source succeeded or why both endpoints returned empty.
pub async fn load_canvas_with_fallback_diag(
    pf: &Pathfinder,
    api: &ApiClient,
    track_uri: &str,
) -> Result<(Option<CanvasInfo>, String), SpotifyError> {
    match load_canvas(pf, track_uri).await {
        Ok(Some(info)) if info.url.is_some() => Ok((Some(info), "pathfinder".into())),
        Ok(pf_res) => {
            let pf_note = if pf_res.is_some() { "pathfinder=no_url" } else { "pathfinder=null" };
            match load_canvas_spclient(api, track_uri).await {
                Ok(Some(found)) => Ok((Some(found), format!("spclient ({pf_note})"))),
                Ok(None) => Ok((None, format!("{pf_note}, spclient=empty"))),
                Err(sp_err) => Ok((None, format!("{pf_note}, spclient_err={sp_err}"))),
            }
        }
        Err(graphql_err) => match load_canvas_spclient(api, track_uri).await {
            Ok(Some(found)) => Ok((Some(found), format!("spclient (pathfinder_err={graphql_err})"))),
            Ok(None) => Ok((None, format!("pathfinder_err={graphql_err}, spclient=empty"))),
            Err(_) => Err(graphql_err),
        },
    }
}

fn parse_canvaz_response(raw: &[u8], track_uri: &str) -> Result<Option<CanvasInfo>, SpotifyError> {
    let outer = parse_fields(raw)?;
    let mut fallback: Option<CanvasInfo> = None;
    for entry in outer.into_iter().filter(|f| f.num == 1 && f.wire == 2) {
        let fields = parse_fields(entry.bytes)?;
        let str_field = |num: u32| {
            first_bytes(&fields, num)
                .and_then(|b| std::str::from_utf8(b).ok())
                .map(str::trim)
                .filter(|s| !s.is_empty())
                .map(String::from)
        };
        let url = str_field(2);
        if url.is_none() {
            continue;
        }
        let entity_uri = str_field(5).unwrap_or_default();
        let kind = match first_varint(&fields, 4) {
            Some(0) => "IMAGE",
            Some(1) => "VIDEO",
            Some(2) => "VIDEO_LOOPING",
            Some(3) => "VIDEO_LOOPING_RANDOM",
            Some(4) => "GIF",
            _ => "",
        }
        .to_string();
        let info = CanvasInfo {
            uri: str_field(8).or_else(|| str_field(1)).unwrap_or_default(),
            kind,
            file_id: str_field(3),
            url,
        };
        if entity_uri == track_uri {
            return Ok(Some(info));
        }
        if fallback.is_none() {
            fallback = Some(info);
        }
    }
    Ok(fallback)
}

/// Downloads the public Canvas media (video loop / gif / image) from Spotify's
/// CDN. Video decoding for display is a UI concern.
pub async fn download_canvas(api: &ApiClient, info: &CanvasInfo) -> Result<Vec<u8>, SpotifyError> {
    let url = info.url.as_deref().ok_or_else(|| SpotifyError::Status {
        status: 0,
        body: "canvas metadata has no url".into(),
    })?;
    api.get_public_bytes(url, &[]).await
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::proto::field_varint;

    #[test]
    fn parses_spclient_canvaz_protobuf_response() {
        let mut item = Vec::new();
        field_string(&mut item, 1, "abc123");
        field_string(&mut item, 2, "https://canvaz.scdn.co/upload/artist/video.mp4");
        field_string(&mut item, 3, "file42");
        field_varint(&mut item, 4, 2);
        field_string(&mut item, 5, "spotify:track:target");
        field_string(&mut item, 8, "spotify:canvas:abc123");
        let mut resp = Vec::new();
        field_bytes(&mut resp, 1, &item);

        let parsed = parse_canvaz_response(&resp, "spotify:track:target")
            .unwrap()
            .expect("canvas");
        assert_eq!(parsed.uri, "spotify:canvas:abc123");
        assert_eq!(parsed.kind, "VIDEO_LOOPING");
        assert_eq!(parsed.file_id.as_deref(), Some("file42"));
        assert_eq!(
            parsed.url.as_deref(),
            Some("https://canvaz.scdn.co/upload/artist/video.mp4")
        );
        assert_eq!(parse_canvaz_response(&[], "spotify:track:target").unwrap(), None);
    }
}
