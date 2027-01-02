//! Android `NativeActivity` entry point, JNI bridge, and logcat integration.

use std::ffi::{CStr, CString};
use std::os::raw::{c_char, c_int};
use std::sync::OnceLock;

use jni::objects::{GlobalRef, JObject, JString, JValue};
use jni::JavaVM;
use rust_glass::winit::platform::android::activity::AndroidApp;

const ANDROID_LOG_DEBUG: c_int = 3;
const ANDROID_LOG_INFO: c_int = 4;
const ANDROID_LOG_WARN: c_int = 5;
const ANDROID_LOG_ERROR: c_int = 6;

unsafe extern "C" {
    fn __android_log_write(prio: c_int, tag: *const c_char, text: *const c_char) -> c_int;
}

static TAG: &CStr = c"Mystify";

fn log_write(prio: c_int, msg: &str) {
    let sanitized = msg.replace('\0', " ");
    if let Ok(c) = CString::new(sanitized) {
        unsafe {
            __android_log_write(prio, TAG.as_ptr(), c.as_ptr());
        }
    }
}

struct JniBridge {
    vm: JavaVM,
    activity: GlobalRef,
}

static BRIDGE: OnceLock<JniBridge> = OnceLock::new();
static DEVICE_MODEL: OnceLock<Option<String>> = OnceLock::new();

fn init_bridge(app: &AndroidApp) {
    let vm_ptr = app.vm_as_ptr().cast();
    let act_ptr = app.activity_as_ptr().cast();
    let Ok(vm) = (unsafe { JavaVM::from_raw(vm_ptr) }) else {
        log_write(ANDROID_LOG_ERROR, "failed to wrap JavaVM");
        return;
    };
    let activity = {
        let Ok(mut env) = vm.attach_current_thread() else {
            log_write(ANDROID_LOG_ERROR, "failed to attach thread for activity ref");
            return;
        };
        let obj = unsafe { JObject::from_raw(act_ptr) };
        if let Ok(cls) = env.get_object_class(&obj) {
            let natives = [
                jni::NativeMethod {
                    name: "nativeCanGoBack".into(),
                    sig: "()Z".into(),
                    fn_ptr: Java_com_mystify_app_MystifyActivity_nativeCanGoBack as *mut std::ffi::c_void,
                },
                jni::NativeMethod {
                    name: "nativeRequestBack".into(),
                    sig: "()V".into(),
                    fn_ptr: Java_com_mystify_app_MystifyActivity_nativeRequestBack as *mut std::ffi::c_void,
                },
            ];
            if let Err(e) = env.register_native_methods(cls, &natives) {
                log_write(ANDROID_LOG_WARN, &format!("register_native_methods failed: {e}"));
            }
        }
        match env.new_global_ref(obj) {
            Ok(g) => g,
            Err(e) => {
                log_write(ANDROID_LOG_ERROR, &format!("new_global_ref failed: {e}"));
                return;
            }
        }
    };
    let _ = BRIDGE.set(JniBridge { vm, activity });
}

fn with_env<R>(f: impl FnOnce(&mut jni::AttachGuard<'_>, &JObject<'_>) -> Option<R>) -> Option<R> {
    let bridge = BRIDGE.get()?;
    let mut env = bridge.vm.attach_current_thread().ok()?;
    let act = bridge.activity.as_obj();
    f(&mut env, act)
}

/// Opens an HTTP/HTTPS URL using Android's browser via `MystifyActivity.openUrl`.
pub fn open_url(url: &str) {
    let ok = with_env(|env, act| {
        let jurl = env.new_string(url).ok()?;
        env.call_method(
            act,
            "openUrl",
            "(Ljava/lang/String;)V",
            &[JValue::Object(&jurl)],
        )
        .ok()?;
        Some(())
    });
    if ok.is_none() {
        log_write(ANDROID_LOG_WARN, &format!("openUrl failed for {url}"));
    }
}

/// Opens Android's native Share sheet (`Intent.ACTION_SEND` chooser) via `MystifyActivity.shareText`.
pub fn share_text(text: &str, subject: Option<&str>) {
    let ok = with_env(|env, act| {
        let jtext = env.new_string(text).ok()?;
        let jsubject: JObject<'_> = match subject {
            Some(s) => env.new_string(s).ok()?.into(),
            None => JObject::null(),
        };
        env.call_method(
            act,
            "shareText",
            "(Ljava/lang/String;Ljava/lang/String;)V",
            &[JValue::Object(&jtext), JValue::Object(&jsubject)],
        )
        .ok()?;
        Some(())
    });
    if ok.is_none() {
        log_write(ANDROID_LOG_WARN, &format!("shareText failed for {text}"));
    }
}

/// Writes text to Android's system clipboard via `MystifyActivity.setClipboardText`.
pub fn set_clipboard_text(text: &str) {
    let _ = with_env(|env, act| {
        let jtext = env.new_string(text).ok()?;
        env.call_method(
            act,
            "setClipboardText",
            "(Ljava/lang/String;)V",
            &[JValue::Object(&jtext)],
        )
        .ok()?;
        Some(())
    });
}

/// Reads text from Android's system clipboard via `MystifyActivity.getClipboardText`.
pub fn get_clipboard_text() -> Option<String> {
    with_env(|env, act| {
        let val = env
            .call_method(act, "getClipboardText", "()Ljava/lang/String;", &[])
            .ok()?
            .l()
            .ok()?;
        if val.is_null() {
            return None;
        }
        let jstr = JString::from(val);
        let rust_str: String = env.get_string(&jstr).ok()?.into();
        (!rust_str.is_empty()).then_some(rust_str)
    })
}

/// Returns the Android device model (e.g. `"Pixel 8"`), cached on first lookup.
pub fn device_model() -> Option<String> {
    DEVICE_MODEL
        .get_or_init(|| {
            with_env(|env, act| {
                let val = env
                    .call_method(act, "getDeviceModel", "()Ljava/lang/String;", &[])
                    .ok()?
                    .l()
                    .ok()?;
                if val.is_null() {
                    return None;
                }
                let jstr = JString::from(val);
                let s: String = env.get_string(&jstr).ok()?.into();
                let s = s.trim();
                (!s.is_empty()).then(|| s.to_owned())
            })
        })
        .clone()
}

/// Safe-area insets `(top, bottom, left, right)` in logical points.
/// Cached briefly so polling every UI frame has negligible JNI overhead.
pub fn safe_insets(ppp: f32) -> (f32, f32, f32, f32) {
    use std::sync::Mutex;
    use std::time::{Duration, Instant};

    static CACHE: OnceLock<Mutex<(Instant, [i32; 4])>> = OnceLock::new();
    let cache = CACHE.get_or_init(|| {
        let initial = query_safe_insets_px().unwrap_or([0, 0, 0, 0]);
        Mutex::new((Instant::now(), initial))
    });
    let px = {
        let mut guard = cache.lock().unwrap_or_else(|e| e.into_inner());
        if guard.0.elapsed() >= Duration::from_millis(120) {
            if let Some(fresh) = query_safe_insets_px() {
                guard.1 = fresh;
            }
            guard.0 = Instant::now();
        }
        guard.1
    };
    let s = ppp.max(0.5);
    (px[0] as f32 / s, px[1] as f32 / s, px[2] as f32 / s, px[3] as f32 / s)
}

fn query_safe_insets_px() -> Option<[i32; 4]> {
    with_env(|env, act| {
        let obj = env
            .call_method(act, "getSafeInsets", "()[I", &[])
            .ok()?
            .l()
            .ok()?;
        if obj.is_null() {
            return None;
        }
        let arr: jni::objects::JIntArray<'_> = obj.into();
        let mut buf = [0i32; 4];
        env.get_int_array_region(&arr, 0, &mut buf).ok()?;
        Some(buf)
    })
}

/// Shows or hides the Android soft keyboard.
pub fn set_keyboard_visible(visible: bool) {
    let _ = with_env(|env, act| {
        env.call_method(
            act,
            "setKeyboardVisible",
            "(Z)V",
            &[JValue::Bool(if visible { 1 } else { 0 })],
        )
        .ok()?;
        Some(())
    });
}

static MEDIA_PLAYER: OnceLock<mystify_player::Player> = OnceLock::new();
static MEDIA_DIRECTION: OnceLock<std::sync::Arc<std::sync::atomic::AtomicI8>> = OnceLock::new();

/// Registers the active `Player` so Android MediaSession / lock-screen / headset controls
/// can command playback even while the app is backgrounded.
pub fn register_media_player(
    player: &mystify_player::Player,
    direction: &std::sync::Arc<std::sync::atomic::AtomicI8>,
) {
    let _ = MEDIA_PLAYER.set(player.clone());
    let _ = MEDIA_DIRECTION.set(direction.clone());
}

/// Pushes current track metadata and playback state to `MediaPlaybackService` via JNI.
#[allow(clippy::too_many_arguments)]
pub fn update_media_state(
    title: &str,
    artist: &str,
    album: &str,
    art_url: &str,
    duration_ms: u64,
    position_ms: u64,
    playing: bool,
    buffering: bool,
    has_track: bool,
) {
    let _ = with_env(|env, act| {
        let jtitle = env.new_string(title).ok()?;
        let jartist = env.new_string(artist).ok()?;
        let jalbum = env.new_string(album).ok()?;
        let jart = env.new_string(art_url).ok()?;
        env.call_method(
            act,
            "updateMediaState",
            "(Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;JJZZZ)V",
            &[
                JValue::Object(&jtitle),
                JValue::Object(&jartist),
                JValue::Object(&jalbum),
                JValue::Object(&jart),
                JValue::Long(duration_ms as i64),
                JValue::Long(position_ms as i64),
                JValue::Bool(if playing { 1 } else { 0 }),
                JValue::Bool(if buffering { 1 } else { 0 }),
                JValue::Bool(if has_track { 1 } else { 0 }),
            ],
        )
        .ok()?;
        Some(())
    });
}

/// Native callback invoked by `MediaPlaybackService` when the user taps media controls
/// in the notification shade, HyperOS Control Center, Dynamic Island pill, lock screen, or headset.
#[no_mangle]
pub extern "system" fn Java_com_mystify_app_MediaPlaybackService_nativeOnMediaAction(
    _env: jni::JNIEnv<'_>,
    _class: jni::objects::JClass<'_>,
    action: jni::sys::jint,
    position_ms: jni::sys::jlong,
) {
    let Some(player) = MEDIA_PLAYER.get() else {
        return;
    };
    let dir = MEDIA_DIRECTION.get();
    match action {
        1 => {
            // Play
            let snap = player.snapshot();
            if snap.now_playing.is_some() && !snap.is_playing() && !snap.audio_loading {
                player.toggle_pause();
            }
        }
        2 => {
            // Pause
            let snap = player.snapshot();
            if snap.is_playing() {
                player.toggle_pause();
            }
        }
        3 => {
            // TogglePlayPause
            let snap = player.snapshot();
            if snap.now_playing.is_some() {
                player.toggle_pause();
            }
        }
        4 => {
            // Next
            if let Some(d) = dir {
                d.store(1, std::sync::atomic::Ordering::Relaxed);
            }
            player.next();
        }
        5 => {
            // Previous
            if let Some(d) = dir {
                d.store(-1, std::sync::atomic::Ordering::Relaxed);
            }
            player.previous();
        }
        6 => {
            // SeekTo
            let snap = player.snapshot();
            if !snap.audio_loading {
                let target = (position_ms.max(0) as u64).min(snap.duration_ms.max(0));
                player.seek_ms_guarded(snap.playback_generation, target);
            }
        }
        7 => {
            // Stop
            player.stop();
        }
        _ => {}
    }
}

static BACK_PENDING: std::sync::atomic::AtomicBool = std::sync::atomic::AtomicBool::new(false);
static CAN_GO_BACK: std::sync::atomic::AtomicBool = std::sync::atomic::AtomicBool::new(false);
static UI_WAKER: OnceLock<rust_glass::Waker> = OnceLock::new();

/// Registers the window waker so asynchronous Android callbacks (such as back gestures)
/// immediately schedule a frame even when the UI is idle.
pub fn set_ui_waker(waker: rust_glass::Waker) {
    let _ = UI_WAKER.set(waker);
}

/// Updates whether the Android back gesture should navigate inside Mystify rather than minimize.
pub fn set_can_go_back(can: bool) {
    let prev = CAN_GO_BACK.swap(can, std::sync::atomic::Ordering::AcqRel);
    if prev != can {
        let _ = with_env(|env, act| {
            env.call_method(
                act,
                "setCanGoBack",
                "(Z)V",
                &[JValue::Bool(if can { 1 } else { 0 })],
            )
            .ok()?;
            Some(())
        });
    }
}

/// Consumes a pending Android system back gesture request, if any.
pub fn take_back_pressed() -> bool {
    BACK_PENDING.swap(false, std::sync::atomic::Ordering::AcqRel)
}

#[no_mangle]
pub extern "system" fn Java_com_mystify_app_MystifyActivity_nativeCanGoBack(
    _env: jni::JNIEnv<'_>,
    _class: jni::objects::JClass<'_>,
) -> jni::sys::jboolean {
    if CAN_GO_BACK.load(std::sync::atomic::Ordering::Relaxed) {
        1
    } else {
        0
    }
}

#[no_mangle]
pub extern "system" fn Java_com_mystify_app_MystifyActivity_nativeRequestBack(
    _env: jni::JNIEnv<'_>,
    _class: jni::objects::JClass<'_>,
) {
    BACK_PENDING.store(true, std::sync::atomic::Ordering::Release);
    if let Some(w) = UI_WAKER.get() {
        w.wake();
    }
}

/// Opens Android's built-in Storage Access Framework audio multi-picker (blocking; call on worker thread).
pub fn pick_audio_files() -> Vec<String> {
    with_env(|env, act| {
        let obj = env
            .call_method(act, "pickAudioFiles", "()[Ljava/lang/String;", &[])
            .ok()?
            .l()
            .ok()?;
        if obj.is_null() {
            return Some(Vec::new());
        }
        let arr = jni::objects::JObjectArray::from(obj);
        let len = env.get_array_length(&arr).ok()?;
        let mut out = Vec::with_capacity(len.max(0) as usize);
        for i in 0..len {
            if let Ok(elem) = env.get_object_array_element(&arr, i) {
                if !elem.is_null() {
                    let jstr = JString::from(elem);
                    if let Ok(s) = env.get_string(&jstr) {
                        let s: String = s.into();
                        if !s.is_empty() {
                            out.push(s);
                        }
                    };
                }
            }
        }
        Some(out)
    })
    .unwrap_or_default()
}

/// Opens Android's built-in Storage Access Framework folder picker (blocking; call on worker thread).
pub fn pick_folder() -> Option<String> {
    with_env(|env, act| {
        let obj = env
            .call_method(act, "pickFolder", "()Ljava/lang/String;", &[])
            .ok()?
            .l()
            .ok()?;
        if obj.is_null() {
            return None;
        }
        let jstr = JString::from(obj);
        let s: String = env.get_string(&jstr).ok()?.into();
        (!s.is_empty()).then_some(s)
    })
}

/// Opens Android's built-in Storage Access Framework picker for a writable download folder
/// (returns a persisted `content://` tree URI).
pub fn pick_download_folder() -> Option<String> {
    with_env(|env, act| {
        let obj = env
            .call_method(act, "pickDownloadFolder", "()Ljava/lang/String;", &[])
            .ok()?
            .l()
            .ok()?;
        if obj.is_null() {
            return None;
        }
        let jstr = JString::from(obj);
        let s: String = env.get_string(&jstr).ok()?.into();
        (!s.is_empty()).then_some(s)
    })
}

/// Returns a writable default Music download directory inside app-scoped external storage.
pub fn default_download_dir() -> Option<String> {
    with_env(|env, act| {
        let obj = env
            .call_method(act, "getDefaultDownloadDir", "()Ljava/lang/String;", &[])
            .ok()?
            .l()
            .ok()?;
        if obj.is_null() {
            return None;
        }
        let jstr = JString::from(obj);
        let s: String = env.get_string(&jstr).ok()?.into();
        (!s.is_empty()).then_some(s)
    })
}

/// Copies a local temporary audio file directly into a user-picked SAF tree URI folder.
pub fn save_file_to_tree(
    tree_uri: &str,
    file_name: &str,
    mime_type: &str,
    src_path: &std::path::Path,
) -> Result<(), String> {
    let ok = with_env(|env, act| {
        let jtree = env.new_string(tree_uri).ok()?;
        let jname = env.new_string(file_name).ok()?;
        let jmime = env.new_string(mime_type).ok()?;
        let jsrc = env.new_string(src_path.to_string_lossy()).ok()?;
        env.call_method(
            act,
            "saveFileToTree",
            "(Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;)Z",
            &[
                JValue::Object(&jtree),
                JValue::Object(&jname),
                JValue::Object(&jmime),
                JValue::Object(&jsrc),
            ],
        )
        .ok()?
        .z()
        .ok()
    });
    if ok == Some(true) {
        Ok(())
    } else {
        Err(format!("failed to write {file_name} to selected Android folder"))
    }
}

/// Opens Android's built-in Storage Access Framework image picker (blocking; call on worker thread).
pub fn pick_image() -> Option<String> {
    with_env(|env, act| {
        let obj = env
            .call_method(act, "pickImage", "()Ljava/lang/String;", &[])
            .ok()?
            .l()
            .ok()?;
        if obj.is_null() {
            return None;
        }
        let jstr = JString::from(obj);
        let s: String = env.get_string(&jstr).ok()?.into();
        (!s.is_empty()).then_some(s)
    })
}

/// Renders an emoji/pictograph cluster via Android's native Skia Canvas (`COLRv1`, ZWJ, flags, OEM style).
/// Returns `(width, height, straight_rgba, left, top)`.
pub fn render_emoji(text: &str, px: f32) -> Option<(u32, u32, Vec<u8>, f32, f32)> {
    with_env(|env, act| {
        let jtext = env.new_string(text).ok()?;
        let obj = env
            .call_method(
                act,
                "renderEmoji",
                "(Ljava/lang/String;F)[I",
                &[JValue::Object(&jtext), JValue::Float(px)],
            )
            .ok()?
            .l()
            .ok()?;
        if obj.is_null() {
            return None;
        }
        let jarr = jni::objects::JIntArray::from(obj);
        let len = env.get_array_length(&jarr).ok()? as usize;
        if len < 4 {
            return None;
        }
        let mut raw = vec![0i32; len];
        env.get_int_array_region(&jarr, 0, &mut raw).ok()?;
        let w = raw[0].max(0) as u32;
        let h = raw[1].max(0) as u32;
        let expected = (w as usize).checked_mul(h as usize)?;
        if raw.len() < 4 + expected || w == 0 || h == 0 {
            return None;
        }
        let left = raw[2] as f32;
        let top = raw[3] as f32;
        let mut rgba = Vec::with_capacity(expected * 4);
        for &argb in &raw[4..4 + expected] {
            let a = ((argb >> 24) & 0xFF) as u8;
            let r = ((argb >> 16) & 0xFF) as u8;
            let g = ((argb >> 8) & 0xFF) as u8;
            let b = (argb & 0xFF) as u8;
            rgba.extend_from_slice(&[r, g, b, a]);
        }
        Some((w, h, rgba, left, top))
    })
}

/// Logs a line to Android logcat from Mystify's logger or panic handler.
pub fn log_line(level: log::Level, msg: &str) {
    let prio = match level {
        log::Level::Error => ANDROID_LOG_ERROR,
        log::Level::Warn => ANDROID_LOG_WARN,
        log::Level::Info => ANDROID_LOG_INFO,
        log::Level::Debug | log::Level::Trace => ANDROID_LOG_DEBUG,
    };
    log_write(prio, msg);
}

#[no_mangle]
fn android_main(app: AndroidApp) {
    let prev = std::panic::take_hook();
    std::panic::set_hook(Box::new(move |info| {
        log_write(ANDROID_LOG_ERROR, &format!("PANIC: {info}"));
        prev(info);
    }));
    log_write(ANDROID_LOG_INFO, "Mystify Android starting...");

    if let Some(data_dir) = app.internal_data_path() {
        log_write(
            ANDROID_LOG_INFO,
            &format!("data_dir = {}", data_dir.display()),
        );
        let _ = std::fs::create_dir_all(&data_dir);
        mystify_core::user_data::set_data_dir(data_dir);
    } else {
        log_write(
            ANDROID_LOG_WARN,
            "internal_data_path() returned None; falling back to default",
        );
    }

    init_bridge(&app);
    rust_glass::set_android_url_opener(open_url);
    rust_glass::set_android_ime_handler(set_keyboard_visible);
    rust_glass::set_android_clipboard_handlers(set_clipboard_text, get_clipboard_text);
    rust_glass::set_android_emoji_renderer(render_emoji);

    crate::android_entry(app);
    log_write(ANDROID_LOG_INFO, "Mystify Android exited cleanly");
}
