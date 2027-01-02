#![cfg(target_os = "android")]

use jni::errors::ThrowRuntimeExAndDefault;
use jni::objects::{JClass, JObject, JString};
use jni::sys::{jboolean, jfloat, jint, jlong, JNI_FALSE, JNI_TRUE};
use jni::{Env, EnvUnowned};
use mystify_audio::eq::{EqConfig, EqEffect};
use mystify_core::actions::{self, PlaylistMetadataUpdate, PlaylistPosition, RootlistPosition};
use mystify_core::cache::AudioCache;
use mystify_core::catalog::{
    self, EntityKind, LibraryKind, Track, COLLECTION_TRACKS_URI,
};
use mystify_core::downloads::{OfflinePlaylist, OfflineManifest};
use mystify_core::friends;
use mystify_core::login::{self, DevicePoll, DEFAULT_SCOPES};
use mystify_core::lyrics;
use mystify_core::releases;
use mystify_core::spclient::{self, AudioQuality};
use mystify_core::{ApiClient, AuthSession, Pathfinder, SpClient};
use mystify_player::{AbRepeat, AbRepeatAction, Player, PlayerCommand, RepeatMode, UpcomingSource};
use serde::Serialize;
use std::collections::HashMap;
use std::ffi::CString;
use std::mem::ManuallyDrop;
use std::path::PathBuf;
use std::sync::atomic::{AtomicBool, Ordering};
use std::sync::{Arc, Mutex, Once, OnceLock};
use std::time::Duration;
use tokio::runtime::Runtime;

const ANDROID_LOG_INFO: std::ffi::c_int = 4;
const ANDROID_LOG_ERROR: std::ffi::c_int = 6;

extern "C" {
    fn __android_log_write(
        prio: std::ffi::c_int,
        tag: *const std::ffi::c_char,
        text: *const std::ffi::c_char,
    ) -> std::ffi::c_int;
}

fn log_info(msg: &str) {
    if let (Ok(tag), Ok(text)) = (CString::new("MystifyRust"), CString::new(msg)) {
        unsafe {
            let _ = __android_log_write(ANDROID_LOG_INFO, tag.as_ptr(), text.as_ptr());
        }
    }
}

fn log_error(msg: &str) {
    if let (Ok(tag), Ok(text)) = (CString::new("MystifyRust"), CString::new(msg)) {
        unsafe {
            let _ = __android_log_write(ANDROID_LOG_ERROR, tag.as_ptr(), text.as_ptr());
        }
    }
}

struct SessionRuntime {
    auth: AuthSession,
    api: ApiClient,
    sp: SpClient,
    pf: Pathfinder,
    player: Player,
}

impl SessionRuntime {
    fn new(auth: AuthSession) -> Self {
        let api = ApiClient::from_session(&auth);
        let sp = SpClient::new(api.clone());
        let pf = Pathfinder::new(api.clone());
        let player = Player::spawn(auth.clone());
        Self {
            auth,
            api,
            sp,
            pf,
            player,
        }
    }
}

#[derive(Clone, Serialize)]
struct DownloadStatus {
    running: bool,
    done: usize,
    total: usize,
    saved: bool,
    waiting_sec: u64,
    error: String,
}

struct AppState {
    rt: Runtime,
    session: Mutex<Option<SessionRuntime>>,
    context_tracks: Mutex<HashMap<String, Vec<Track>>>,
    known_tracks: Mutex<HashMap<String, Track>>,
    downloads: Mutex<HashMap<String, DownloadStatus>>,
    download_cancels: Mutex<HashMap<String, Arc<AtomicBool>>>,
}

static APP: OnceLock<AppState> = OnceLock::new();
static NDK_INIT: Once = Once::new();

fn app() -> Result<&'static AppState, String> {
    APP.get().ok_or_else(|| "MystifyCore not initialized".to_string())
}

fn activate_saved_session(state: &AppState) -> Option<String> {
    let auth = AuthSession::saved()?;
    let username = auth.username();
    let mut slot = state.session.lock().unwrap_or_else(|e| e.into_inner());
    if let Some(old) = slot.take() {
        old.player.stop();
    }
    *slot = Some(SessionRuntime::new(auth));
    username
}

fn current_session(state: &AppState) -> Result<(AuthSession, ApiClient, SpClient, Pathfinder, Player), String> {
    let slot = state.session.lock().unwrap_or_else(|e| e.into_inner());
    let Some(s) = slot.as_ref() else {
        return Err("Not signed in".to_string());
    };
    Ok((s.auth.clone(), s.api.clone(), s.sp.clone(), s.pf.clone(), s.player.clone()))
}

fn current_player(state: &AppState) -> Option<Player> {
    let slot = state.session.lock().unwrap_or_else(|e| e.into_inner());
    slot.as_ref().map(|s| s.player.clone())
}

fn remember_track(state: &AppState, track: &Track) {
    if !track.uri.is_empty() {
        if let Ok(mut known) = state.known_tracks.lock() {
            known.insert(track.uri.clone(), track.clone());
        }
    }
}

fn remember_tracks(state: &AppState, context_uri: Option<&str>, tracks: &[Track]) {
    if let Ok(mut known) = state.known_tracks.lock() {
        for t in tracks {
            if !t.uri.is_empty() {
                known.insert(t.uri.clone(), t.clone());
            }
        }
    }
    if let Some(uri) = context_uri {
        if let Ok(mut ctx) = state.context_tracks.lock() {
            ctx.insert(uri.to_string(), tracks.to_vec());
        }
    }
}

fn err_json(msg: impl Into<String>) -> String {
    serde_json::json!({ "ok": false, "error": msg.into() }).to_string()
}

fn jstr_to_string(s: &JString<'_>) -> String {
    s.to_string()
}

fn out_str<'local>(env: &mut Env<'local>, s: &str) -> jni::errors::Result<JString<'local>> {
    env.new_string(s)
}

#[derive(Serialize)]
struct TrackDto {
    uri: String,
    title: String,
    artist: String,
    album: String,
    art_url: String,
    duration_ms: u64,
    playable: bool,
    explicit: bool,
    color: u32,
    added_at: String,
    playcount: Option<u64>,
    uid: String,
    downloaded: bool,
}

impl TrackDto {
    fn from_track(t: &Track) -> Self {
        let cache = AudioCache::default_dir();
        Self::from_track_uid(t, String::new(), cache.is_pinned(&t.uri))
    }

    fn from_track_uid(t: &Track, uid: String, downloaded: bool) -> Self {
        Self {
            uri: t.uri.clone(),
            title: t.title.clone(),
            artist: t.artist_names.clone(),
            album: t.album.as_ref().map(|a| a.name.clone()).unwrap_or_default(),
            art_url: t.art.pick(300).unwrap_or_default(),
            duration_ms: t.duration_ms,
            playable: t.playable,
            explicit: t.explicit,
            color: t.color.unwrap_or(0),
            added_at: t.added_at.clone(),
            playcount: t.playcount,
            uid,
            downloaded,
        }
    }
}

#[derive(Serialize)]
struct LibraryItemDto {
    uri: String,
    kind: String,
    name: String,
    subtitle: String,
    art_url: String,
    count: Option<u64>,
    color: u32,
    played_at: String,
    added_at: String,
    pinned: bool,
}

#[derive(Serialize)]
struct HomeChipDto {
    id: String,
    label: String,
}

#[derive(Serialize)]
struct HomeCardDto {
    uri: String,
    kind: String,
    title: String,
    subtitle: String,
    art_url: String,
    color: u32,
    round: bool,
    track_uri: String,
}

#[derive(Serialize)]
struct HomeSectionDto {
    title: String,
    subtitle: String,
    cards: Vec<HomeCardDto>,
}

#[derive(Serialize)]
struct QueueItemDto {
    index: usize,
    source: String,
    uri: String,
    title: String,
    artist: String,
    art_url: String,
    duration_ms: u64,
}

#[derive(Serialize)]
struct SyllableDto {
    start_char: usize,
    start_ms: u64,
    end_ms: Option<u64>,
}

#[derive(Serialize)]
struct LyricLineDto {
    start_ms: u64,
    end_ms: Option<u64>,
    words: String,
    syllables: Vec<SyllableDto>,
}

fn map_cards_to_items(cards: &[catalog::Card], kind: &str) -> Vec<LibraryItemDto> {
    cards
        .iter()
        .map(|c| LibraryItemDto {
            uri: c.uri.clone(),
            kind: kind.to_string(),
            name: c.title.clone(),
            subtitle: c.subtitle.clone(),
            art_url: c.art.pick(300).unwrap_or_default(),
            count: None,
            color: c.color.unwrap_or(0),
            played_at: String::new(),
            added_at: String::new(),
            pinned: false,
        })
        .collect()
}

#[no_mangle]
pub extern "system" fn Java_io_github_angelydapeely56_mystify_android_MystifyCore_nativeInit<'local>(
    mut unowned_env: EnvUnowned<'local>,
    _class: JClass<'local>,
    data_dir: JString<'local>,
    app_context: JObject<'local>,
) {
    let _ = unowned_env
        .with_env(|env| -> jni::errors::Result<()> {
            let dir = jstr_to_string(&data_dir);
            mystify_core::user_data::set_data_dir_override(PathBuf::from(&dir));

            NDK_INIT.call_once(|| {
                if let (Ok(vm), Ok(global_ctx)) = (env.get_java_vm(), env.new_global_ref(&app_context)) {
                    let leaked = ManuallyDrop::new(global_ctx);
                    let vm_ptr = vm.get_raw().cast::<std::ffi::c_void>();
                    let ctx_ptr = leaked.as_raw().cast::<std::ffi::c_void>();
                    unsafe {
                        ndk_context::initialize_android_context(vm_ptr, ctx_ptr);
                    }
                    log_info("Initialized ndk_context for cpal/AAudio");
                } else {
                    log_error("Failed to initialize ndk_context");
                }
            });

            if APP.get().is_none() {
                let rt = tokio::runtime::Builder::new_multi_thread()
                    .worker_threads(2)
                    .enable_all()
                    .build()
                    .expect("tokio runtime");
                let state = AppState {
                    rt,
                    session: Mutex::new(None),
                    context_tracks: Mutex::new(HashMap::new()),
                    known_tracks: Mutex::new(HashMap::new()),
                    downloads: Mutex::new(HashMap::new()),
                    download_cancels: Mutex::new(HashMap::new()),
                };
                if let Some(u) = activate_saved_session(&state) {
                    log_info(&format!("Restored saved session for {u}"));
                } else {
                    log_info("Initialized without saved session");
                }
                let _ = APP.set(state);
            }
            Ok(())
        })
        .resolve::<ThrowRuntimeExAndDefault>();
}

#[no_mangle]
pub extern "system" fn Java_io_github_angelydapeely56_mystify_android_MystifyCore_nativeHasSession<'local>(
    mut unowned_env: EnvUnowned<'local>,
    _class: JClass<'local>,
) -> jboolean {
    let has = unowned_env
        .with_env(|_env| -> jni::errors::Result<bool> {
            let Some(state) = APP.get() else {
                return Ok(false);
            };
            let slot = state.session.lock().unwrap_or_else(|e| e.into_inner());
            Ok(slot.is_some())
        })
        .resolve::<ThrowRuntimeExAndDefault>();
    if has { JNI_TRUE } else { JNI_FALSE }
}

#[no_mangle]
pub extern "system" fn Java_io_github_angelydapeely56_mystify_android_MystifyCore_nativeGetUsername<'local>(
    mut unowned_env: EnvUnowned<'local>,
    _class: JClass<'local>,
) -> JString<'local> {
    unowned_env
        .with_env(|env| -> jni::errors::Result<JString<'local>> {
            let name = APP
                .get()
                .and_then(|s| s.session.lock().ok())
                .and_then(|g| g.as_ref().and_then(|r| r.auth.username()))
                .unwrap_or_default();
            out_str(env, &name)
        })
        .resolve::<ThrowRuntimeExAndDefault>()
}

#[no_mangle]
pub extern "system" fn Java_io_github_angelydapeely56_mystify_android_MystifyCore_nativeLogout<'local>(
    mut unowned_env: EnvUnowned<'local>,
    _class: JClass<'local>,
) {
    let _ = unowned_env
        .with_env(|_env| -> jni::errors::Result<()> {
            if let Some(state) = APP.get() {
                if let Ok(mut slot) = state.session.lock() {
                    if let Some(old) = slot.take() {
                        old.player.stop();
                    }
                }
                if let Ok(mut c) = state.context_tracks.lock() {
                    c.clear();
                }
                if let Ok(mut k) = state.known_tracks.lock() {
                    k.clear();
                }
            }
            let _ = login::logout();
            Ok(())
        })
        .resolve::<ThrowRuntimeExAndDefault>();
}

#[no_mangle]
pub extern "system" fn Java_io_github_angelydapeely56_mystify_android_MystifyCore_nativeStartDeviceLogin<'local>(
    mut unowned_env: EnvUnowned<'local>,
    _class: JClass<'local>,
) -> JString<'local> {
    unowned_env
        .with_env(|env| -> jni::errors::Result<JString<'local>> {
            let res = match app() {
                Ok(state) => match state.rt.block_on(login::start_device_login(DEFAULT_SCOPES)) {
                    Ok(code) => serde_json::json!({
                        "ok": true,
                        "device_code": code.device_code,
                        "user_code": code.user_code,
                        "verification_uri": code.verification_uri,
                        "verification_uri_complete": code.verification_uri_complete,
                        "expires_in": code.expires_in,
                        "interval": code.interval,
                    })
                    .to_string(),
                    Err(e) => {
                        log_error(&format!("start_device_login failed: {e}"));
                        err_json(e.to_string())
                    }
                },
                Err(e) => err_json(e),
            };
            out_str(env, &res)
        })
        .resolve::<ThrowRuntimeExAndDefault>()
}

#[no_mangle]
pub extern "system" fn Java_io_github_angelydapeely56_mystify_android_MystifyCore_nativePollDeviceLogin<'local>(
    mut unowned_env: EnvUnowned<'local>,
    _class: JClass<'local>,
    device_code: JString<'local>,
) -> JString<'local> {
    unowned_env
        .with_env(|env| -> jni::errors::Result<JString<'local>> {
            let code = jstr_to_string(&device_code);
            let res = match app() {
                Ok(state) => match state.rt.block_on(login::poll_device_token(&code)) {
                    Ok(DevicePoll::Pending) => serde_json::json!({ "status": "pending" }).to_string(),
                    Ok(DevicePoll::SlowDown) => serde_json::json!({ "status": "slow_down" }).to_string(),
                    Ok(DevicePoll::Expired) => serde_json::json!({ "status": "expired" }).to_string(),
                    Ok(DevicePoll::Denied) => serde_json::json!({ "status": "denied" }).to_string(),
                    Ok(DevicePoll::Approved(mut session)) => {
                        if let Some(username) = state.rt.block_on(login::fetch_current_username(&session.access_token)) {
                            session.username = Some(username);
                        }
                        if let Err(e) = login::save_stored_session(&session) {
                            log_error(&format!("save_stored_session failed: {e}"));
                            serde_json::json!({ "status": "error", "error": e.to_string() }).to_string()
                        } else {
                            let username = activate_saved_session(state).or(session.username).unwrap_or_default();
                            log_info(&format!("Device login approved for {username}"));
                            serde_json::json!({ "status": "approved", "username": username }).to_string()
                        }
                    }
                    Err(e) => {
                        if login::poll_retryable(&e) {
                            serde_json::json!({ "status": "pending" }).to_string()
                        } else {
                            log_error(&format!("poll_device_token failed: {e}"));
                            serde_json::json!({ "status": "error", "error": e.to_string() }).to_string()
                        }
                    }
                },
                Err(e) => serde_json::json!({ "status": "error", "error": e }).to_string(),
            };
            out_str(env, &res)
        })
        .resolve::<ThrowRuntimeExAndDefault>()
}

#[no_mangle]
pub extern "system" fn Java_io_github_angelydapeely56_mystify_android_MystifyCore_nativeLoadHome<'local>(
    mut unowned_env: EnvUnowned<'local>,
    _class: JClass<'local>,
    facet: JString<'local>,
    time_zone: JString<'local>,
) -> JString<'local> {
    unowned_env
        .with_env(|env| -> jni::errors::Result<JString<'local>> {
            let facet_s = jstr_to_string(&facet);
            let tz_s = jstr_to_string(&time_zone);
            let tz = if tz_s.is_empty() { "UTC" } else { tz_s.as_str() };
            let res = (|| -> Result<String, String> {
                let state = app()?;
                let (_auth, _api, _sp, pf, _player) = current_session(state)?;
                let home = state
                    .rt
                    .block_on(catalog::load_home_tz(&pf, &facet_s, tz))
                    .map_err(|e| e.to_string())?;
                let chips: Vec<HomeChipDto> = home
                    .chips
                    .into_iter()
                    .map(|c| HomeChipDto { id: c.id, label: c.label })
                    .collect();
                let mut sections: Vec<HomeSectionDto> = Vec::new();
                for sec in home.sections {
                    let mut cards: Vec<HomeCardDto> = Vec::new();
                    for c in sec.cards {
                        let kind = match c.kind {
                            EntityKind::Album => "album",
                            EntityKind::Playlist => "playlist",
                            EntityKind::Artist => "artist",
                            EntityKind::Track => "track",
                            EntityKind::Other => continue,
                        };
                        let mut track_uri = String::new();
                        if let Some(t) = &c.track {
                            remember_track(state, t);
                            track_uri = t.uri.clone();
                        } else if c.kind == EntityKind::Track && !c.uri.is_empty() {
                            track_uri = c.uri.clone();
                        }
                        cards.push(HomeCardDto {
                            uri: c.uri,
                            kind: kind.to_string(),
                            title: c.title,
                            subtitle: c.subtitle,
                            art_url: c.art.pick(400).unwrap_or_default(),
                            color: c.color.unwrap_or(0),
                            round: c.round,
                            track_uri,
                        });
                    }
                    if !cards.is_empty() {
                        sections.push(HomeSectionDto {
                            title: sec.title,
                            subtitle: sec.subtitle,
                            cards,
                        });
                    }
                }
                Ok(serde_json::json!({
                    "ok": true,
                    "greeting": home.greeting,
                    "chips": chips,
                    "sections": sections,
                })
                .to_string())
            })()
            .unwrap_or_else(|e| {
                log_error(&format!("load_home failed: {e}"));
                err_json(e)
            });
            out_str(env, &res)
        })
        .resolve::<ThrowRuntimeExAndDefault>()
}

#[no_mangle]
pub extern "system" fn Java_io_github_angelydapeely56_mystify_android_MystifyCore_nativeLoadLibrary<'local>(
    mut unowned_env: EnvUnowned<'local>,
    _class: JClass<'local>,
) -> JString<'local> {
    unowned_env
        .with_env(|env| -> jni::errors::Result<JString<'local>> {
            let res = (|| -> Result<String, String> {
                let state = app()?;
                let (auth, _api, _sp, pf, _player) = current_session(state)?;
                let viewer = auth.username();
                let lib = state
                    .rt
                    .block_on(catalog::load_library_v3(&pf, viewer.as_deref()))
                    .unwrap_or_else(|_| OfflineManifest::load_default().library());
                let mut items: Vec<LibraryItemDto> = Vec::new();
                for item in lib.items {
                    let kind = match item.kind {
                        LibraryKind::LikedSongs => "liked",
                        LibraryKind::Playlist => "playlist",
                        LibraryKind::Album => "album",
                        LibraryKind::Artist => "artist",
                        _ => continue,
                    };
                    let uri = if item.kind == LibraryKind::LikedSongs {
                        COLLECTION_TRACKS_URI.to_string()
                    } else {
                        item.uri
                    };
                    items.push(LibraryItemDto {
                        uri,
                        kind: kind.to_string(),
                        name: item.name,
                        subtitle: item.subtitle,
                        art_url: item.art.pick(300).unwrap_or_default(),
                        count: item.count,
                        color: item.color.unwrap_or(0),
                        played_at: item.played_at,
                        added_at: item.added_at,
                        pinned: item.pinned,
                    });
                }
                Ok(serde_json::json!({ "ok": true, "items": items }).to_string())
            })()
            .unwrap_or_else(|e| {
                log_error(&format!("load_library failed: {e}"));
                err_json(e)
            });
            out_str(env, &res)
        })
        .resolve::<ThrowRuntimeExAndDefault>()
}

#[no_mangle]
pub extern "system" fn Java_io_github_angelydapeely56_mystify_android_MystifyCore_nativeLoadTracks<'local>(
    mut unowned_env: EnvUnowned<'local>,
    _class: JClass<'local>,
    uri: JString<'local>,
) -> JString<'local> {
    unowned_env
        .with_env(|env| -> jni::errors::Result<JString<'local>> {
            let uri_s = jstr_to_string(&uri);
            let res = (|| -> Result<String, String> {
                let state = app()?;
                let (auth, api, sp, pf, _player) = current_session(state)?;
                let viewer = auth.username();

                let (title, subtitle, description, art_url, color, tracks, uids, can_edit) = if uri_s == COLLECTION_TRACKS_URI {
                    let page = match state.rt.block_on(catalog::load_liked_songs_for(&sp, &api, viewer.as_deref())) {
                        Ok(p) => p,
                        Err(e) => OfflineManifest::load_default()
                            .get(&uri_s)
                            .map(|o| o.to_page())
                            .ok_or_else(|| e.to_string())?,
                    };
                    (
                        "Liked Songs".to_string(),
                        format!("{} tracks", page.tracks.len()),
                        String::new(),
                        page.art.pick(400).unwrap_or_default(),
                        0xFF6B4EFFu32,
                        page.tracks,
                        page.uids,
                        false,
                    )
                } else if uri_s.starts_with("spotify:album:") {
                    let page = state
                        .rt
                        .block_on(catalog::load_album(&pf, &uri_s))
                        .map_err(|e| e.to_string())?;
                    let mut tracks = page.tracks;
                    for t in &mut tracks {
                        if t.art.sources.is_empty() {
                            t.art = page.art.clone();
                        }
                        if t.color.is_none() {
                            t.color = page.color;
                        }
                    }
                    (
                        page.title,
                        page.artist_names,
                        String::new(),
                        page.art.pick(400).unwrap_or_default(),
                        page.color.unwrap_or(0),
                        tracks,
                        Vec::new(),
                        false,
                    )
                } else if uri_s.starts_with("spotify:artist:") {
                    let page = state
                        .rt
                        .block_on(catalog::load_artist(&pf, &uri_s))
                        .map_err(|e| e.to_string())?;
                    (
                        page.name,
                        format!("{} monthly listeners", page.monthly_listeners),
                        String::new(),
                        page.art.pick(400).unwrap_or_default(),
                        page.color.unwrap_or(0),
                        page.top_tracks,
                        Vec::new(),
                        false,
                    )
                } else {
                    let page = match state.rt.block_on(catalog::load_playlist_for(&sp, &api, &uri_s, viewer.as_deref())) {
                        Ok(p) => p,
                        Err(e) => OfflineManifest::load_default()
                            .get(&uri_s)
                            .map(|o| o.to_page())
                            .ok_or_else(|| e.to_string())?,
                    };
                    let is_owner = viewer
                        .as_deref()
                        .is_some_and(|v| !v.is_empty() && v.eq_ignore_ascii_case(&page.owner_id));
                    let can_edit = page.collaborative || is_owner || page.owner == "You";
                    (
                        page.title,
                        page.owner,
                        page.description,
                        page.art.pick(400).unwrap_or_default(),
                        page.color.unwrap_or(0),
                        page.tracks,
                        page.uids,
                        can_edit,
                    )
                };

                remember_tracks(state, Some(&uri_s), &tracks);
                let cache = AudioCache::default_dir();
                let dtos: Vec<TrackDto> = tracks
                    .iter()
                    .enumerate()
                    .map(|(i, t)| {
                        TrackDto::from_track_uid(
                            t,
                            uids.get(i).cloned().unwrap_or_default(),
                            cache.is_pinned(&t.uri),
                        )
                    })
                    .collect();
                Ok(serde_json::json!({
                    "ok": true,
                    "uri": uri_s,
                    "title": title,
                    "subtitle": subtitle,
                    "description": description,
                    "art_url": art_url,
                    "color": color,
                    "can_edit": can_edit,
                    "tracks": dtos,
                })
                .to_string())
            })()
            .unwrap_or_else(|e| {
                log_error(&format!("load_tracks({uri_s}) failed: {e}"));
                err_json(e)
            });
            out_str(env, &res)
        })
        .resolve::<ThrowRuntimeExAndDefault>()
}

#[no_mangle]
pub extern "system" fn Java_io_github_angelydapeely56_mystify_android_MystifyCore_nativeLoadArtist<'local>(
    mut unowned_env: EnvUnowned<'local>,
    _class: JClass<'local>,
    uri: JString<'local>,
) -> JString<'local> {
    unowned_env
        .with_env(|env| -> jni::errors::Result<JString<'local>> {
            let uri_s = jstr_to_string(&uri);
            let res = (|| -> Result<String, String> {
                let state = app()?;
                let (_auth, _api, _sp, pf, _player) = current_session(state)?;
                let page = state
                    .rt
                    .block_on(catalog::load_artist(&pf, &uri_s))
                    .map_err(|e| e.to_string())?;
                remember_tracks(state, Some(&uri_s), &page.top_tracks);
                let top_tracks: Vec<TrackDto> = page.top_tracks.iter().map(TrackDto::from_track).collect();
                Ok(serde_json::json!({
                    "ok": true,
                    "uri": page.uri,
                    "name": page.name,
                    "bio": page.bio,
                    "monthly_listeners": page.monthly_listeners,
                    "followers": page.followers,
                    "verified": page.verified,
                    "art_url": page.art.pick(600).unwrap_or_default(),
                    "header_url": page.header_art.pick(900).unwrap_or_default(),
                    "color": page.color.unwrap_or(0),
                    "top_tracks": top_tracks,
                    "albums": map_cards_to_items(&page.albums, "album"),
                    "singles": map_cards_to_items(&page.singles, "album"),
                    "compilations": map_cards_to_items(&page.compilations, "album"),
                    "appears_on": map_cards_to_items(&page.appears_on, "album"),
                })
                .to_string())
            })()
            .unwrap_or_else(|e| {
                log_error(&format!("load_artist({uri_s}) failed: {e}"));
                err_json(e)
            });
            out_str(env, &res)
        })
        .resolve::<ThrowRuntimeExAndDefault>()
}

#[no_mangle]
pub extern "system" fn Java_io_github_angelydapeely56_mystify_android_MystifyCore_nativeSearch<'local>(
    mut unowned_env: EnvUnowned<'local>,
    _class: JClass<'local>,
    query: JString<'local>,
) -> JString<'local> {
    unowned_env
        .with_env(|env| -> jni::errors::Result<JString<'local>> {
            let q = jstr_to_string(&query);
            let res = (|| -> Result<String, String> {
                let state = app()?;
                let (_auth, _api, _sp, pf, _player) = current_session(state)?;
                let data = state
                    .rt
                    .block_on(catalog::load_search(&pf, &q))
                    .map_err(|e| e.to_string())?;
                remember_tracks(state, Some(&format!("search:{q}")), &data.tracks);
                let tracks: Vec<TrackDto> = data.tracks.iter().map(TrackDto::from_track).collect();
                Ok(serde_json::json!({
                    "ok": true,
                    "tracks": tracks,
                    "playlists": map_cards_to_items(&data.playlists, "playlist"),
                    "albums": map_cards_to_items(&data.albums, "album"),
                    "artists": map_cards_to_items(&data.artists, "artist"),
                })
                .to_string())
            })()
            .unwrap_or_else(|e| {
                log_error(&format!("search({q}) failed: {e}"));
                err_json(e)
            });
            out_str(env, &res)
        })
        .resolve::<ThrowRuntimeExAndDefault>()
}

#[no_mangle]
pub extern "system" fn Java_io_github_angelydapeely56_mystify_android_MystifyCore_nativeLoadLyrics<'local>(
    mut unowned_env: EnvUnowned<'local>,
    _class: JClass<'local>,
    track_uri: JString<'local>,
) -> JString<'local> {
    unowned_env
        .with_env(|env| -> jni::errors::Result<JString<'local>> {
            let uri_s = jstr_to_string(&track_uri);
            let res = (|| -> Result<String, String> {
                let state = app()?;
                let (_auth, api, _sp, _pf, _player) = current_session(state)?;
                let hint = state
                    .known_tracks
                    .lock()
                    .ok()
                    .and_then(|g| g.get(&uri_s).cloned());
                let lyr = state
                    .rt
                    .block_on(lyrics::load_lyrics_with_track(&api, &uri_s, hint.as_ref()))
                    .map_err(|e| e.to_string())?;
                let lines: Vec<LyricLineDto> = lyr
                    .lines
                    .into_iter()
                    .map(|l| {
                        let syllables = l
                            .syllables
                            .into_iter()
                            .map(|s| {
                                let start_char = l.words.get(..s.start).map(|p| p.chars().count()).unwrap_or(0);
                                SyllableDto {
                                    start_char,
                                    start_ms: s.start_ms,
                                    end_ms: s.end_ms,
                                }
                            })
                            .collect();
                        LyricLineDto {
                            start_ms: l.start_ms,
                            end_ms: l.end_ms,
                            words: l.words,
                            syllables,
                        }
                    })
                    .collect();
                Ok(serde_json::json!({
                    "ok": true,
                    "sync_type": lyr.sync_type,
                    "provider": lyr.provider_display_name.or(lyr.provider).unwrap_or_default(),
                    "lines": lines,
                })
                .to_string())
            })()
            .unwrap_or_else(|e| {
                log_error(&format!("load_lyrics({uri_s}) failed: {e}"));
                err_json(e)
            });
            out_str(env, &res)
        })
        .resolve::<ThrowRuntimeExAndDefault>()
}

#[no_mangle]
pub extern "system" fn Java_io_github_angelydapeely56_mystify_android_MystifyCore_nativeAreLiked<'local>(
    mut unowned_env: EnvUnowned<'local>,
    _class: JClass<'local>,
    uris_json: JString<'local>,
) -> JString<'local> {
    unowned_env
        .with_env(|env| -> jni::errors::Result<JString<'local>> {
            let raw = jstr_to_string(&uris_json);
            let res = (|| -> Result<String, String> {
                let state = app()?;
                let (_auth, api, _sp, _pf, _player) = current_session(state)?;
                let uris: Vec<String> = serde_json::from_str(&raw).map_err(|e| e.to_string())?;
                let pairs = state
                    .rt
                    .block_on(actions::are_in_library(&api, &uris))
                    .map_err(|e| e.to_string())?;
                let map: HashMap<String, bool> = pairs.into_iter().collect();
                Ok(serde_json::json!({ "ok": true, "map": map }).to_string())
            })()
            .unwrap_or_else(err_json);
            out_str(env, &res)
        })
        .resolve::<ThrowRuntimeExAndDefault>()
}

#[no_mangle]
pub extern "system" fn Java_io_github_angelydapeely56_mystify_android_MystifyCore_nativeSetLiked<'local>(
    mut unowned_env: EnvUnowned<'local>,
    _class: JClass<'local>,
    track_uri: JString<'local>,
    liked: jboolean,
) -> JString<'local> {
    unowned_env
        .with_env(|env| -> jni::errors::Result<JString<'local>> {
            let uri_s = jstr_to_string(&track_uri);
            let want_liked = liked != JNI_FALSE;
            let res = (|| -> Result<String, String> {
                let state = app()?;
                let (_auth, api, _sp, _pf, _player) = current_session(state)?;
                let uris = vec![uri_s];
                let r = if want_liked {
                    state.rt.block_on(actions::like_tracks(&api, &uris))
                } else {
                    state.rt.block_on(actions::unlike_tracks(&api, &uris))
                };
                r.map_err(|e| e.to_string())?;
                Ok(serde_json::json!({ "ok": true, "liked": want_liked }).to_string())
            })()
            .unwrap_or_else(|e| {
                log_error(&format!("set_liked failed: {e}"));
                err_json(e)
            });
            out_str(env, &res)
        })
        .resolve::<ThrowRuntimeExAndDefault>()
}

#[no_mangle]
pub extern "system" fn Java_io_github_angelydapeely56_mystify_android_MystifyCore_nativeAddToPlaylist<'local>(
    mut unowned_env: EnvUnowned<'local>,
    _class: JClass<'local>,
    playlist_uri: JString<'local>,
    track_uri: JString<'local>,
) -> JString<'local> {
    unowned_env
        .with_env(|env| -> jni::errors::Result<JString<'local>> {
            let pl = jstr_to_string(&playlist_uri);
            let tr = jstr_to_string(&track_uri);
            let res = (|| -> Result<String, String> {
                let state = app()?;
                let (_auth, api, _sp, _pf, _player) = current_session(state)?;
                state
                    .rt
                    .block_on(actions::add_to_playlist(&api, &pl, &[tr], PlaylistPosition::Bottom, None))
                    .map_err(|e| e.to_string())?;
                Ok(serde_json::json!({ "ok": true }).to_string())
            })()
            .unwrap_or_else(|e| {
                log_error(&format!("add_to_playlist failed: {e}"));
                err_json(e)
            });
            out_str(env, &res)
        })
        .resolve::<ThrowRuntimeExAndDefault>()
}

#[no_mangle]
pub extern "system" fn Java_io_github_angelydapeely56_mystify_android_MystifyCore_nativeRemoveFromPlaylist<'local>(
    mut unowned_env: EnvUnowned<'local>,
    _class: JClass<'local>,
    playlist_uri: JString<'local>,
    uid: JString<'local>,
) -> JString<'local> {
    unowned_env
        .with_env(|env| -> jni::errors::Result<JString<'local>> {
            let pl = jstr_to_string(&playlist_uri);
            let u = jstr_to_string(&uid);
            let res = (|| -> Result<String, String> {
                let state = app()?;
                let (_auth, api, _sp, _pf, _player) = current_session(state)?;
                state
                    .rt
                    .block_on(actions::remove_from_playlist(&api, &pl, &[u]))
                    .map_err(|e| e.to_string())?;
                Ok(serde_json::json!({ "ok": true }).to_string())
            })()
            .unwrap_or_else(|e| {
                log_error(&format!("remove_from_playlist failed: {e}"));
                err_json(e)
            });
            out_str(env, &res)
        })
        .resolve::<ThrowRuntimeExAndDefault>()
}

#[no_mangle]
pub extern "system" fn Java_io_github_angelydapeely56_mystify_android_MystifyCore_nativeCreatePlaylist<'local>(
    mut unowned_env: EnvUnowned<'local>,
    _class: JClass<'local>,
    name: JString<'local>,
) -> JString<'local> {
    unowned_env
        .with_env(|env| -> jni::errors::Result<JString<'local>> {
            let name_s = jstr_to_string(&name);
            let res = (|| -> Result<String, String> {
                let state = app()?;
                let (auth, api, _sp, _pf, _player) = current_session(state)?;
                let username = auth.username().ok_or_else(|| "Missing username".to_string())?;
                let uri = state
                    .rt
                    .block_on(actions::create_playlist(&api, &username, &name_s, RootlistPosition::Top))
                    .map_err(|e| e.to_string())?;
                Ok(serde_json::json!({ "ok": true, "uri": uri }).to_string())
            })()
            .unwrap_or_else(|e| {
                log_error(&format!("create_playlist failed: {e}"));
                err_json(e)
            });
            out_str(env, &res)
        })
        .resolve::<ThrowRuntimeExAndDefault>()
}

#[no_mangle]
pub extern "system" fn Java_io_github_angelydapeely56_mystify_android_MystifyCore_nativeRenamePlaylist<'local>(
    mut unowned_env: EnvUnowned<'local>,
    _class: JClass<'local>,
    playlist_uri: JString<'local>,
    name: JString<'local>,
    description: JString<'local>,
) -> JString<'local> {
    unowned_env
        .with_env(|env| -> jni::errors::Result<JString<'local>> {
            let pl = jstr_to_string(&playlist_uri);
            let name_s = jstr_to_string(&name);
            let desc_s = jstr_to_string(&description);
            let res = (|| -> Result<String, String> {
                let state = app()?;
                let (_auth, api, _sp, _pf, _player) = current_session(state)?;
                let update = PlaylistMetadataUpdate {
                    name: (!name_s.trim().is_empty()).then_some(name_s.as_str()),
                    description: (!desc_s.is_empty()).then_some(desc_s.as_str()),
                    clear_description: desc_s.is_empty(),
                };
                state
                    .rt
                    .block_on(actions::update_playlist_metadata(&api, &pl, update))
                    .map_err(|e| e.to_string())?;
                Ok(serde_json::json!({ "ok": true }).to_string())
            })()
            .unwrap_or_else(|e| {
                log_error(&format!("rename_playlist failed: {e}"));
                err_json(e)
            });
            out_str(env, &res)
        })
        .resolve::<ThrowRuntimeExAndDefault>()
}

#[no_mangle]
pub extern "system" fn Java_io_github_angelydapeely56_mystify_android_MystifyCore_nativeDeletePlaylist<'local>(
    mut unowned_env: EnvUnowned<'local>,
    _class: JClass<'local>,
    playlist_uri: JString<'local>,
) -> JString<'local> {
    unowned_env
        .with_env(|env| -> jni::errors::Result<JString<'local>> {
            let pl = jstr_to_string(&playlist_uri);
            let res = (|| -> Result<String, String> {
                let state = app()?;
                let (auth, api, _sp, _pf, _player) = current_session(state)?;
                let username = auth.username().ok_or_else(|| "Missing username".to_string())?;
                state
                    .rt
                    .block_on(actions::delete_playlist(&api, &username, &pl))
                    .map_err(|e| e.to_string())?;
                Ok(serde_json::json!({ "ok": true }).to_string())
            })()
            .unwrap_or_else(|e| {
                log_error(&format!("delete_playlist failed: {e}"));
                err_json(e)
            });
            out_str(env, &res)
        })
        .resolve::<ThrowRuntimeExAndDefault>()
}

#[no_mangle]
pub extern "system" fn Java_io_github_angelydapeely56_mystify_android_MystifyCore_nativePlayContext<'local>(
    mut unowned_env: EnvUnowned<'local>,
    _class: JClass<'local>,
    context_uri: JString<'local>,
    label: JString<'local>,
    start_index: jint,
    ordered_uris_json: JString<'local>,
) -> JString<'local> {
    unowned_env
        .with_env(|env| -> jni::errors::Result<JString<'local>> {
            let uri_s = jstr_to_string(&context_uri);
            let label_s = jstr_to_string(&label);
            let ordered_raw = jstr_to_string(&ordered_uris_json);
            let res = (|| -> Result<String, String> {
                let state = app()?;
                let player = current_player(state).ok_or_else(|| "Not signed in".to_string())?;
                let original = state
                    .context_tracks
                    .lock()
                    .map_err(|_| "lock poisoned".to_string())?
                    .get(&uri_s)
                    .cloned()
                    .ok_or_else(|| "Context tracks not loaded".to_string())?;
                let ordered_uris: Vec<String> = if ordered_raw.trim().is_empty() {
                    Vec::new()
                } else {
                    serde_json::from_str(&ordered_raw).unwrap_or_default()
                };
                let tracks = if ordered_uris.is_empty() {
                    original
                } else {
                    let mut by_uri: HashMap<String, Vec<Track>> = HashMap::new();
                    for t in original {
                        by_uri.entry(t.uri.clone()).or_default().push(t);
                    }
                    let mut sorted = Vec::with_capacity(ordered_uris.len());
                    for u in ordered_uris {
                        if let Some(bucket) = by_uri.get_mut(&u) {
                            if !bucket.is_empty() {
                                sorted.push(bucket.remove(0));
                            }
                        }
                    }
                    if sorted.is_empty() {
                        return Err("Sorted context is empty".to_string());
                    }
                    sorted
                };
                let start = (start_index.max(0) as usize).min(tracks.len().saturating_sub(1));
                player.play_context(label_s, uri_s, tracks, start);
                Ok(serde_json::json!({ "ok": true }).to_string())
            })()
            .unwrap_or_else(err_json);
            out_str(env, &res)
        })
        .resolve::<ThrowRuntimeExAndDefault>()
}

#[no_mangle]
pub extern "system" fn Java_io_github_angelydapeely56_mystify_android_MystifyCore_nativeLoadFriends<'local>(
    mut unowned_env: EnvUnowned<'local>,
    _class: JClass<'local>,
) -> JString<'local> {
    unowned_env
        .with_env(|env| -> jni::errors::Result<JString<'local>> {
            let res = (|| -> Result<String, String> {
                let state = app()?;
                let (_auth, api, _sp, _pf, _player) = current_session(state)?;
                let list = state
                    .rt
                    .block_on(friends::load_friend_activity(&api))
                    .map_err(|e| e.to_string())?;
                let now_ms = std::time::SystemTime::now()
                    .duration_since(std::time::UNIX_EPOCH)
                    .map_or(0, |d| d.as_millis() as u64);
                let dtos: Vec<serde_json::Value> = list
                    .into_iter()
                    .map(|f| {
                        let listening_now = f.playing || friends::is_listening_now(f.timestamp, now_ms);
                        let age = if f.playing {
                            "now".to_string()
                        } else {
                            friends::format_activity_age(f.timestamp, now_ms)
                        };
                        serde_json::json!({
                            "name": f.user.name,
                            "avatar_url": f.user.image_url,
                            "track_uri": f.track.uri,
                            "track_title": f.track.name,
                            "artist": f.track.artist_name,
                            "art_url": f.track.image_url,
                            "context_name": f.context.name,
                            "context_uri": f.context.uri,
                            "timestamp_ms": f.timestamp,
                            "listening_now": listening_now,
                            "age": age,
                        })
                    })
                    .collect();
                Ok(serde_json::json!({ "ok": true, "friends": dtos }).to_string())
            })()
            .unwrap_or_else(|e| {
                log_error(&format!("load_friends failed: {e}"));
                err_json(e)
            });
            out_str(env, &res)
        })
        .resolve::<ThrowRuntimeExAndDefault>()
}

#[no_mangle]
pub extern "system" fn Java_io_github_angelydapeely56_mystify_android_MystifyCore_nativeLoadNewReleases<'local>(
    mut unowned_env: EnvUnowned<'local>,
    _class: JClass<'local>,
    since_iso: JString<'local>,
) -> JString<'local> {
    unowned_env
        .with_env(|env| -> jni::errors::Result<JString<'local>> {
            let since = jstr_to_string(&since_iso);
            let since_s = if since.is_empty() { "2026-01-01" } else { since.as_str() };
            let res = (|| -> Result<String, String> {
                let state = app()?;
                let (auth, _api, _sp, pf, _player) = current_session(state)?;
                let viewer = auth.username();
                let cards = state
                    .rt
                    .block_on(releases::load_new_releases(&pf, viewer.as_deref(), since_s))
                    .map_err(|e| e.to_string())?;
                let items = map_cards_to_items(&cards, "album");
                Ok(serde_json::json!({ "ok": true, "items": items }).to_string())
            })()
            .unwrap_or_else(|e| {
                log_error(&format!("load_new_releases failed: {e}"));
                err_json(e)
            });
            out_str(env, &res)
        })
        .resolve::<ThrowRuntimeExAndDefault>()
}

#[no_mangle]
pub extern "system" fn Java_io_github_angelydapeely56_mystify_android_MystifyCore_nativePlayTrack<'local>(
    mut unowned_env: EnvUnowned<'local>,
    _class: JClass<'local>,
    track_uri: JString<'local>,
) -> JString<'local> {
    unowned_env
        .with_env(|env| -> jni::errors::Result<JString<'local>> {
            let uri_s = jstr_to_string(&track_uri);
            let res = (|| -> Result<String, String> {
                let state = app()?;
                let (_auth, _api, _sp, pf, player) = current_session(state)?;
                let cached = state
                    .known_tracks
                    .lock()
                    .map_err(|_| "lock poisoned".to_string())?
                    .get(&uri_s)
                    .cloned();
                let track = match cached {
                    Some(t) => t,
                    None => {
                        let fetched = state
                            .rt
                            .block_on(catalog::load_track(&pf, &uri_s))
                            .map_err(|e| e.to_string())?;
                        remember_track(state, &fetched);
                        fetched
                    }
                };
                player.play_track(track);
                Ok(serde_json::json!({ "ok": true }).to_string())
            })()
            .unwrap_or_else(err_json);
            out_str(env, &res)
        })
        .resolve::<ThrowRuntimeExAndDefault>()
}

#[no_mangle]
pub extern "system" fn Java_io_github_angelydapeely56_mystify_android_MystifyCore_nativeQueueTrack<'local>(
    mut unowned_env: EnvUnowned<'local>,
    _class: JClass<'local>,
    track_uri: JString<'local>,
    play_next: jboolean,
) -> JString<'local> {
    unowned_env
        .with_env(|env| -> jni::errors::Result<JString<'local>> {
            let uri_s = jstr_to_string(&track_uri);
            let is_next = play_next != JNI_FALSE;
            let res = (|| -> Result<String, String> {
                let state = app()?;
                let player = current_player(state).ok_or_else(|| "Not signed in".to_string())?;
                let track = state
                    .known_tracks
                    .lock()
                    .map_err(|_| "lock poisoned".to_string())?
                    .get(&uri_s)
                    .cloned()
                    .ok_or_else(|| "Track not found in cache".to_string())?;
                if is_next {
                    player.play_next(track);
                } else {
                    player.add_to_queue(track);
                }
                Ok(serde_json::json!({ "ok": true }).to_string())
            })()
            .unwrap_or_else(err_json);
            out_str(env, &res)
        })
        .resolve::<ThrowRuntimeExAndDefault>()
}

#[no_mangle]
pub extern "system" fn Java_io_github_angelydapeely56_mystify_android_MystifyCore_nativeGetQueue<'local>(
    mut unowned_env: EnvUnowned<'local>,
    _class: JClass<'local>,
) -> JString<'local> {
    unowned_env
        .with_env(|env| -> jni::errors::Result<JString<'local>> {
            let res = (|| -> Result<String, String> {
                let state = app()?;
                let player = current_player(state).ok_or_else(|| "Not signed in".to_string())?;
                let snap = player.snapshot();
                let items: Vec<QueueItemDto> = snap
                    .upcoming
                    .iter()
                    .enumerate()
                    .map(|(idx, u)| {
                        let source = match u.source {
                            UpcomingSource::UserQueue(_) => "queue",
                            UpcomingSource::Context(_) => "context",
                            UpcomingSource::SmartShuffle(_) => "smart",
                            UpcomingSource::Autoplay(_) => "autoplay",
                        };
                        QueueItemDto {
                            index: idx,
                            source: source.to_string(),
                            uri: u.track.uri.clone(),
                            title: u.track.title.clone(),
                            artist: u.track.artist_names.clone(),
                            art_url: u.track.art.pick(200).unwrap_or_default(),
                            duration_ms: u.track.duration_ms,
                        }
                    })
                    .collect();
                Ok(serde_json::json!({
                    "ok": true,
                    "context_label": snap.context_label,
                    "items": items,
                })
                .to_string())
            })()
            .unwrap_or_else(err_json);
            out_str(env, &res)
        })
        .resolve::<ThrowRuntimeExAndDefault>()
}

#[no_mangle]
pub extern "system" fn Java_io_github_angelydapeely56_mystify_android_MystifyCore_nativePlayUpcoming<'local>(
    mut unowned_env: EnvUnowned<'local>,
    _class: JClass<'local>,
    index: jint,
) {
    let _ = unowned_env
        .with_env(|_env| -> jni::errors::Result<()> {
            if let Some(p) = APP.get().and_then(current_player) {
                if index >= 0 {
                    p.play_upcoming(index as usize);
                }
            }
            Ok(())
        })
        .resolve::<ThrowRuntimeExAndDefault>();
}

#[no_mangle]
pub extern "system" fn Java_io_github_angelydapeely56_mystify_android_MystifyCore_nativeRemoveUpcoming<'local>(
    mut unowned_env: EnvUnowned<'local>,
    _class: JClass<'local>,
    index: jint,
) {
    let _ = unowned_env
        .with_env(|_env| -> jni::errors::Result<()> {
            if let Some(p) = APP.get().and_then(current_player) {
                if index >= 0 {
                    let snap = p.snapshot();
                    if let Some(item) = snap.upcoming.get(index as usize) {
                        p.send(PlayerCommand::RemoveUpcoming(item.source));
                    }
                }
            }
            Ok(())
        })
        .resolve::<ThrowRuntimeExAndDefault>();
}

// === Wave 2: Audio Quality, EQ/Effects/Pitch, Normalization, Transitions, A/B Repeat, Sleep, Offline ===

#[no_mangle]
pub extern "system" fn Java_io_github_angelydapeely56_mystify_android_MystifyCore_nativeSetAudioQuality<'local>(
    mut unowned_env: EnvUnowned<'local>,
    _class: JClass<'local>,
    index: jint,
) {
    let _ = unowned_env
        .with_env(|_env| -> jni::errors::Result<()> {
            let q = AudioQuality::from_index(index.max(0) as usize);
            spclient::set_audio_quality(q);
            log_info(&format!("Audio quality set to {}", q.cache_tag()));
            Ok(())
        })
        .resolve::<ThrowRuntimeExAndDefault>();
}

#[no_mangle]
pub extern "system" fn Java_io_github_angelydapeely56_mystify_android_MystifyCore_nativeSetNormalization<'local>(
    mut unowned_env: EnvUnowned<'local>,
    _class: JClass<'local>,
    enabled: jboolean,
) {
    let _ = unowned_env
        .with_env(|_env| -> jni::errors::Result<()> {
            if let Some(p) = APP.get().and_then(current_player) {
                p.set_level(if enabled != JNI_FALSE { Some(-14.0) } else { None });
            }
            Ok(())
        })
        .resolve::<ThrowRuntimeExAndDefault>();
}

#[no_mangle]
pub extern "system" fn Java_io_github_angelydapeely56_mystify_android_MystifyCore_nativeSetTransitions<'local>(
    mut unowned_env: EnvUnowned<'local>,
    _class: JClass<'local>,
    gapless: jboolean,
    crossfade_ms: jlong,
) {
    let _ = unowned_env
        .with_env(|_env| -> jni::errors::Result<()> {
            if let Some(p) = APP.get().and_then(current_player) {
                p.send(PlayerCommand::SetTransitions {
                    gapless: gapless != JNI_FALSE,
                    crossfade_ms: crossfade_ms.max(0) as u64,
                });
            }
            Ok(())
        })
        .resolve::<ThrowRuntimeExAndDefault>();
}

#[no_mangle]
pub extern "system" fn Java_io_github_angelydapeely56_mystify_android_MystifyCore_nativeSetEq<'local>(
    mut unowned_env: EnvUnowned<'local>,
    _class: JClass<'local>,
    enabled: jboolean,
    gains_json: JString<'local>,
    effect_index: jint,
    pitch_semitones: jfloat,
) {
    let _ = unowned_env
        .with_env(|_env| -> jni::errors::Result<()> {
            if let Some(p) = APP.get().and_then(current_player) {
                let raw = jstr_to_string(&gains_json);
                let vec: Vec<f32> = serde_json::from_str(&raw).unwrap_or_default();
                let mut gains = [0f32; 12];
                for (i, v) in vec.iter().take(12).enumerate() {
                    gains[i] = *v;
                }
                let cfg = EqConfig {
                    enabled: enabled != JNI_FALSE,
                    gains,
                    preamp: None,
                    effect: EqEffect::from_index(effect_index.max(0) as usize),
                    pitch_semitones: pitch_semitones.clamp(-12.0, 12.0),
                    pitch_current_only: false,
                };
                p.equalizer().configure(cfg);
            }
            Ok(())
        })
        .resolve::<ThrowRuntimeExAndDefault>();
}

#[no_mangle]
pub extern "system" fn Java_io_github_angelydapeely56_mystify_android_MystifyCore_nativeSetAbRepeat<'local>(
    mut unowned_env: EnvUnowned<'local>,
    _class: JClass<'local>,
    action: jint,
) {
    let _ = unowned_env
        .with_env(|_env| -> jni::errors::Result<()> {
            if let Some(p) = APP.get().and_then(current_player) {
                let snap = p.snapshot();
                let act = match action {
                    0 => AbRepeatAction::SetStart,
                    1 => AbRepeatAction::SetEnd,
                    _ => AbRepeatAction::Clear,
                };
                p.send(PlayerCommand::SetAbRepeat {
                    generation: snap.playback_generation,
                    action: act,
                });
            }
            Ok(())
        })
        .resolve::<ThrowRuntimeExAndDefault>();
}

#[no_mangle]
pub extern "system" fn Java_io_github_angelydapeely56_mystify_android_MystifyCore_nativeSleepAtEnd<'local>(
    mut unowned_env: EnvUnowned<'local>,
    _class: JClass<'local>,
    enabled: jboolean,
) {
    let _ = unowned_env
        .with_env(|_env| -> jni::errors::Result<()> {
            if let Some(p) = APP.get().and_then(current_player) {
                p.send(PlayerCommand::SleepAtEnd(enabled != JNI_FALSE));
            }
            Ok(())
        })
        .resolve::<ThrowRuntimeExAndDefault>();
}

#[no_mangle]
pub extern "system" fn Java_io_github_angelydapeely56_mystify_android_MystifyCore_nativeStartDownloadPlaylist<'local>(
    mut unowned_env: EnvUnowned<'local>,
    _class: JClass<'local>,
    uri: JString<'local>,
) -> JString<'local> {
    unowned_env
        .with_env(|env| -> jni::errors::Result<JString<'local>> {
            let uri_s = jstr_to_string(&uri);
            let res = (|| -> Result<String, String> {
                let state = app()?;
                let (auth, api, sp, pf, _player) = current_session(state)?;
                let viewer = auth.username();

                if let Ok(map) = state.downloads.lock() {
                    if map.get(&uri_s).is_some_and(|d| d.running) {
                        return Ok(serde_json::json!({ "ok": true, "already_running": true }).to_string());
                    }
                }
                let cancel_flag = Arc::new(AtomicBool::new(false));
                if let Ok(mut cancels) = state.download_cancels.lock() {
                    cancels.insert(uri_s.clone(), cancel_flag.clone());
                }
                if let Ok(mut map) = state.downloads.lock() {
                    map.insert(
                        uri_s.clone(),
                        DownloadStatus {
                            running: true,
                            done: 0,
                            total: 0,
                            saved: false,
                            waiting_sec: 0,
                            error: String::new(),
                        },
                    );
                }

                let uri_bg = uri_s.clone();
                state.rt.spawn(async move {
                    let update_status = |uri: &str, f: &dyn Fn(&mut DownloadStatus)| {
                        if let Some(st) = APP.get() {
                            if let Ok(mut m) = st.downloads.lock() {
                                if let Some(s) = m.get_mut(uri) {
                                    f(s);
                                }
                            }
                        }
                    };

                    let page_res = if uri_bg == COLLECTION_TRACKS_URI {
                        catalog::load_liked_songs_for(&sp, &api, viewer.as_deref()).await
                    } else if uri_bg.starts_with("spotify:album:") {
                        catalog::load_album(&pf, &uri_bg).await.map(|a| catalog::PlaylistPage {
                            uri: a.uri,
                            title: a.title,
                            owner: a.artist_names,
                            art: a.art,
                            color: a.color,
                            tracks: a.tracks,
                            ..Default::default()
                        })
                    } else {
                        catalog::load_playlist_for(&sp, &api, &uri_bg, viewer.as_deref()).await
                    };

                    let page = match page_res {
                        Ok(p) => p,
                        Err(e) => {
                            if let Some(st) = APP.get() {
                                if let Ok(mut m) = st.downloads.lock() {
                                    m.insert(
                                        uri_bg.clone(),
                                        DownloadStatus {
                                            running: false,
                                            done: 0,
                                            total: 0,
                                            saved: false,
                                            waiting_sec: 0,
                                            error: e.to_string(),
                                        },
                                    );
                                }
                            }
                            return;
                        }
                    };

                    let cache = AudioCache::default_dir();
                    let spotify_tracks: Vec<&Track> = page
                        .tracks
                        .iter()
                        .filter(|t| t.uri.starts_with("spotify:track:"))
                        .collect();
                    let total = spotify_tracks.len();
                    let mut done = spotify_tracks
                        .iter()
                        .filter(|t| cache.is_pinned(&t.uri))
                        .count();

                    update_status(&uri_bg, &|s| {
                        s.total = total;
                        s.done = done;
                        s.waiting_sec = 0;
                    });

                    // Save manifest right away so any already-pinned tracks stay available offline.
                    {
                        let mut store = OfflineManifest::load_default();
                        store.insert(OfflinePlaylist::from(&page));
                        let _ = store.save_default();
                    }

                    let mut last_err = String::new();
                    let mut fetched_any = false;
                    let mut cancelled = false;

                    for t in spotify_tracks {
                        if cancel_flag.load(Ordering::Relaxed) {
                            cancelled = true;
                            break;
                        }
                        if cache.is_pinned(&t.uri) {
                            continue;
                        }

                        // Polite pacing between network fetches to avoid tripping Spotify PlayPlay 429.
                        if fetched_any {
                            for _ in 0..15 {
                                if cancel_flag.load(Ordering::Relaxed) {
                                    cancelled = true;
                                    break;
                                }
                                tokio::time::sleep(Duration::from_millis(100)).await;
                            }
                            if cancelled {
                                break;
                            }
                        }

                        let mut downloaded_this = false;
                        for attempt in 0..3 {
                            if cancel_flag.load(Ordering::Relaxed) {
                                cancelled = true;
                                break;
                            }
                            if let Some(cd) = sp.license_cooldown_remaining() {
                                let wait_s = cd.as_secs().max(1) + 2;
                                for rem in (1..=wait_s).rev() {
                                    if cancel_flag.load(Ordering::Relaxed) {
                                        cancelled = true;
                                        break;
                                    }
                                    update_status(&uri_bg, &|s| {
                                        s.waiting_sec = rem;
                                    });
                                    tokio::time::sleep(Duration::from_secs(1)).await;
                                }
                                update_status(&uri_bg, &|s| {
                                    s.waiting_sec = 0;
                                });
                                if cancelled {
                                    break;
                                }
                            }

                            match sp.fetch_decrypted_ogg_cached(&t.uri, Some(&cache)).await {
                                Ok((fmt, data)) => {
                                    fetched_any = true;
                                    if let Err(e) = cache.put_pinned(&t.uri, fmt, data.as_slice()) {
                                        last_err = e.to_string();
                                    } else {
                                        downloaded_this = true;
                                        last_err.clear();
                                    }
                                    break;
                                }
                                Err(e) => {
                                    let is_429 = matches!(e, mystify_core::SpotifyError::Status { status: 429, .. })
                                        || e.to_string().contains("429")
                                        || e.to_string().to_lowercase().contains("rate-limit");
                                    last_err = e.to_string();
                                    if is_429 && attempt < 2 {
                                        let wait_s = sp
                                            .license_cooldown_remaining()
                                            .map(|d| d.as_secs().max(1) + 3)
                                            .unwrap_or(48);
                                        for rem in (1..=wait_s).rev() {
                                            if cancel_flag.load(Ordering::Relaxed) {
                                                cancelled = true;
                                                break;
                                            }
                                            update_status(&uri_bg, &|s| {
                                                s.waiting_sec = rem;
                                            });
                                            tokio::time::sleep(Duration::from_secs(1)).await;
                                        }
                                        update_status(&uri_bg, &|s| {
                                            s.waiting_sec = 0;
                                        });
                                        if cancelled {
                                            break;
                                        }
                                    } else {
                                        break;
                                    }
                                }
                            }
                        }

                        if cancelled {
                            break;
                        }
                        if downloaded_this {
                            done += 1;
                            update_status(&uri_bg, &|s| {
                                s.done = done;
                                s.error = String::new();
                            });
                        } else if !last_err.is_empty() {
                            update_status(&uri_bg, &|s| {
                                s.error = last_err.clone();
                            });
                        }
                    }

                    // Keep manifest updated so partial progress stays playable offline.
                    let mut store = OfflineManifest::load_default();
                    store.insert(OfflinePlaylist::from(&page));
                    let _ = store.save_default();

                    let all_done = total > 0 && done >= total;
                    if let Some(st) = APP.get() {
                        if let Ok(mut cancels) = st.download_cancels.lock() {
                            cancels.remove(&uri_bg);
                        }
                        if let Ok(mut m) = st.downloads.lock() {
                            m.insert(
                                uri_bg,
                                DownloadStatus {
                                    running: false,
                                    done,
                                    total,
                                    saved: all_done,
                                    waiting_sec: 0,
                                    error: if cancelled {
                                        String::new()
                                    } else {
                                        last_err
                                    },
                                },
                            );
                        }
                    }
                });

                Ok(serde_json::json!({ "ok": true }).to_string())
            })()
            .unwrap_or_else(err_json);
            out_str(env, &res)
        })
        .resolve::<ThrowRuntimeExAndDefault>()
}

#[no_mangle]
pub extern "system" fn Java_io_github_angelydapeely56_mystify_android_MystifyCore_nativeCancelDownload<'local>(
    mut unowned_env: EnvUnowned<'local>,
    _class: JClass<'local>,
    uri: JString<'local>,
) {
    let _ = unowned_env
        .with_env(|_env| -> jni::errors::Result<()> {
            let uri_s = jstr_to_string(&uri);
            if let Some(st) = APP.get() {
                if let Ok(cancels) = st.download_cancels.lock() {
                    if let Some(flag) = cancels.get(&uri_s) {
                        flag.store(true, Ordering::Relaxed);
                    }
                }
            }
            Ok(())
        })
        .resolve::<ThrowRuntimeExAndDefault>();
}

#[no_mangle]
pub extern "system" fn Java_io_github_angelydapeely56_mystify_android_MystifyCore_nativeGetDownloadStatus<'local>(
    mut unowned_env: EnvUnowned<'local>,
    _class: JClass<'local>,
    uri: JString<'local>,
) -> JString<'local> {
    unowned_env
        .with_env(|env| -> jni::errors::Result<JString<'local>> {
            let uri_s = jstr_to_string(&uri);
            let active = APP
                .get()
                .and_then(|s| s.downloads.lock().ok())
                .and_then(|m| m.get(&uri_s).cloned());

            let status = if let Some(s) = active.as_ref().filter(|s| s.running) {
                s.clone()
            } else {
                // Compute accurate pinned track count from memory or OfflineManifest.
                let cache = AudioCache::default_dir();
                let tracks_opt = APP
                    .get()
                    .and_then(|s| s.context_tracks.lock().ok())
                    .and_then(|m| m.get(&uri_s).cloned())
                    .or_else(|| OfflineManifest::load_default().get(&uri_s).map(|p| p.tracks.clone()));
                let (done, total) = match tracks_opt {
                    Some(tracks) => {
                        let st: Vec<&Track> = tracks
                            .iter()
                            .filter(|t| t.uri.starts_with("spotify:track:"))
                            .collect();
                        let d = st.iter().filter(|t| cache.is_pinned(&t.uri)).count();
                        (d, st.len())
                    }
                    None => (0, 0),
                };
                let all_done = total > 0 && done >= total;
                DownloadStatus {
                    running: false,
                    done,
                    total,
                    saved: all_done,
                    waiting_sec: 0,
                    error: active.map(|a| a.error).unwrap_or_default(),
                }
            };

            let json = serde_json::json!({
                "running": status.running,
                "done": status.done,
                "total": status.total,
                "saved": status.saved,
                "waiting_sec": status.waiting_sec,
                "error": status.error,
            })
            .to_string();
            out_str(env, &json)
        })
        .resolve::<ThrowRuntimeExAndDefault>()
}

#[no_mangle]
pub extern "system" fn Java_io_github_angelydapeely56_mystify_android_MystifyCore_nativeCheckDownloaded<'local>(
    mut unowned_env: EnvUnowned<'local>,
    _class: JClass<'local>,
    uris_json: JString<'local>,
) -> JString<'local> {
    unowned_env
        .with_env(|env| -> jni::errors::Result<JString<'local>> {
            let raw = jstr_to_string(&uris_json);
            let res = (|| -> Result<String, String> {
                let uris: Vec<String> = serde_json::from_str(&raw).map_err(|e| e.to_string())?;
                let cache = AudioCache::default_dir();
                let mut map = HashMap::with_capacity(uris.len());
                for u in uris {
                    map.insert(u.clone(), cache.is_pinned(&u));
                }
                Ok(serde_json::json!({ "ok": true, "map": map }).to_string())
            })()
            .unwrap_or_else(err_json);
            out_str(env, &res)
        })
        .resolve::<ThrowRuntimeExAndDefault>()
}

#[no_mangle]
pub extern "system" fn Java_io_github_angelydapeely56_mystify_android_MystifyCore_nativeRemoveOfflinePlaylist<'local>(
    mut unowned_env: EnvUnowned<'local>,
    _class: JClass<'local>,
    uri: JString<'local>,
) {
    let _ = unowned_env
        .with_env(|_env| -> jni::errors::Result<()> {
            let uri_s = jstr_to_string(&uri);
            if let Some(st) = APP.get() {
                if let Ok(cancels) = st.download_cancels.lock() {
                    if let Some(flag) = cancels.get(&uri_s) {
                        flag.store(true, Ordering::Relaxed);
                    }
                }
            }
            let cache = AudioCache::default_dir();
            let mut store = OfflineManifest::load_default();
            store.remove_playlist_and_unpin(&uri_s, &cache);
            let _ = store.save_default();
            if let Some(st) = APP.get() {
                if let Ok(mut m) = st.downloads.lock() {
                    m.remove(&uri_s);
                }
            }
            Ok(())
        })
        .resolve::<ThrowRuntimeExAndDefault>();
}

#[no_mangle]
pub extern "system" fn Java_io_github_angelydapeely56_mystify_android_MystifyCore_nativeTogglePause<'local>(
    mut unowned_env: EnvUnowned<'local>,
    _class: JClass<'local>,
) {
    let _ = unowned_env
        .with_env(|_env| -> jni::errors::Result<()> {
            if let Some(p) = APP.get().and_then(current_player) {
                p.toggle_pause();
            }
            Ok(())
        })
        .resolve::<ThrowRuntimeExAndDefault>();
}

#[no_mangle]
pub extern "system" fn Java_io_github_angelydapeely56_mystify_android_MystifyCore_nativeSetPaused<'local>(
    mut unowned_env: EnvUnowned<'local>,
    _class: JClass<'local>,
    paused: jboolean,
) {
    let _ = unowned_env
        .with_env(|_env| -> jni::errors::Result<()> {
            if let Some(p) = APP.get().and_then(current_player) {
                p.send(PlayerCommand::SetPaused(paused != JNI_FALSE));
            }
            Ok(())
        })
        .resolve::<ThrowRuntimeExAndDefault>();
}

#[no_mangle]
pub extern "system" fn Java_io_github_angelydapeely56_mystify_android_MystifyCore_nativeNext<'local>(
    mut unowned_env: EnvUnowned<'local>,
    _class: JClass<'local>,
) {
    let _ = unowned_env
        .with_env(|_env| -> jni::errors::Result<()> {
            if let Some(p) = APP.get().and_then(current_player) {
                p.next();
            }
            Ok(())
        })
        .resolve::<ThrowRuntimeExAndDefault>();
}

#[no_mangle]
pub extern "system" fn Java_io_github_angelydapeely56_mystify_android_MystifyCore_nativePrev<'local>(
    mut unowned_env: EnvUnowned<'local>,
    _class: JClass<'local>,
) {
    let _ = unowned_env
        .with_env(|_env| -> jni::errors::Result<()> {
            if let Some(p) = APP.get().and_then(current_player) {
                p.previous_in_context();
            }
            Ok(())
        })
        .resolve::<ThrowRuntimeExAndDefault>();
}

#[no_mangle]
pub extern "system" fn Java_io_github_angelydapeely56_mystify_android_MystifyCore_nativeSeekMs<'local>(
    mut unowned_env: EnvUnowned<'local>,
    _class: JClass<'local>,
    pos_ms: jlong,
) {
    let _ = unowned_env
        .with_env(|_env| -> jni::errors::Result<()> {
            if let Some(p) = APP.get().and_then(current_player) {
                p.seek_ms(pos_ms.max(0) as u64);
            }
            Ok(())
        })
        .resolve::<ThrowRuntimeExAndDefault>();
}

#[no_mangle]
pub extern "system" fn Java_io_github_angelydapeely56_mystify_android_MystifyCore_nativeSetVolume<'local>(
    mut unowned_env: EnvUnowned<'local>,
    _class: JClass<'local>,
    vol: jfloat,
) {
    let _ = unowned_env
        .with_env(|_env| -> jni::errors::Result<()> {
            if let Some(p) = APP.get().and_then(current_player) {
                p.set_volume(vol.clamp(0.0, 1.0));
            }
            Ok(())
        })
        .resolve::<ThrowRuntimeExAndDefault>();
}

#[no_mangle]
pub extern "system" fn Java_io_github_angelydapeely56_mystify_android_MystifyCore_nativeToggleShuffle<'local>(
    mut unowned_env: EnvUnowned<'local>,
    _class: JClass<'local>,
) {
    let _ = unowned_env
        .with_env(|_env| -> jni::errors::Result<()> {
            if let Some(p) = APP.get().and_then(current_player) {
                p.toggle_shuffle();
            }
            Ok(())
        })
        .resolve::<ThrowRuntimeExAndDefault>();
}

#[no_mangle]
pub extern "system" fn Java_io_github_angelydapeely56_mystify_android_MystifyCore_nativeCycleRepeat<'local>(
    mut unowned_env: EnvUnowned<'local>,
    _class: JClass<'local>,
) {
    let _ = unowned_env
        .with_env(|_env| -> jni::errors::Result<()> {
            if let Some(p) = APP.get().and_then(current_player) {
                p.cycle_repeat();
            }
            Ok(())
        })
        .resolve::<ThrowRuntimeExAndDefault>();
}

#[no_mangle]
pub extern "system" fn Java_io_github_angelydapeely56_mystify_android_MystifyCore_nativeGetPlaybackState<'local>(
    mut unowned_env: EnvUnowned<'local>,
    _class: JClass<'local>,
) -> JString<'local> {
    unowned_env
        .with_env(|env| -> jni::errors::Result<JString<'local>> {
            let json = match APP.get().and_then(current_player) {
                Some(p) => {
                    let s = p.snapshot();
                    let repeat = match s.repeat {
                        RepeatMode::Off => "off",
                        RepeatMode::Context => "context",
                        RepeatMode::Track => "track",
                    };
                    let (ab_state, ab_start, ab_end) = match s.ab_repeat {
                        AbRepeat::Off => ("off", 0u64, 0u64),
                        AbRepeat::Start(a) => ("start", a, 0u64),
                        AbRepeat::Active { start_ms, end_ms } => ("active", start_ms, end_ms),
                    };
                    if let Some(t) = &s.now_playing {
                        let downloaded = AudioCache::default_dir().is_pinned(&t.uri);
                        serde_json::json!({
                            "has_track": true,
                            "uri": t.uri,
                            "title": t.title,
                            "artist": t.artist_names,
                            "album": t.album.as_ref().map(|a| a.name.as_str()).unwrap_or(""),
                            "art_url": t.art.pick(600).unwrap_or_default(),
                            "color": t.color.unwrap_or(0),
                            "format_label": s.format_label,
                            "downloaded": downloaded,
                            "queued_count": s.upcoming.len(),
                            "playing": s.is_playing(),
                            "paused": s.paused,
                            "loading": s.audio_loading,
                            "position_ms": s.position_ms,
                            "duration_ms": s.duration_ms.max(t.duration_ms),
                            "volume": s.volume,
                            "shuffle": s.shuffle,
                            "repeat": repeat,
                            "ab_state": ab_state,
                            "ab_start_ms": ab_start,
                            "ab_end_ms": ab_end,
                            "error": s.error.as_deref().unwrap_or(""),
                        })
                        .to_string()
                    } else {
                        serde_json::json!({
                            "has_track": false,
                            "playing": false,
                            "paused": false,
                            "loading": s.audio_loading,
                            "position_ms": 0,
                            "duration_ms": 0,
                            "volume": s.volume,
                            "shuffle": s.shuffle,
                            "repeat": repeat,
                            "color": 0,
                            "format_label": "",
                            "queued_count": 0,
                            "ab_state": "off",
                            "ab_start_ms": 0,
                            "ab_end_ms": 0,
                            "error": s.error.as_deref().unwrap_or(""),
                        })
                        .to_string()
                    }
                }
                None => serde_json::json!({
                    "has_track": false,
                    "playing": false,
                    "paused": false,
                    "loading": false,
                    "position_ms": 0,
                    "duration_ms": 0,
                    "volume": 0.8,
                    "shuffle": false,
                    "repeat": "off",
                    "color": 0,
                    "format_label": "",
                    "queued_count": 0,
                    "ab_state": "off",
                    "ab_start_ms": 0,
                    "ab_end_ms": 0,
                    "error": "",
                })
                .to_string(),
            };
            out_str(env, &json)
        })
        .resolve::<ThrowRuntimeExAndDefault>()
}
