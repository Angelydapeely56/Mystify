//! Structured crash reports, runtime diagnostic breadcrumbs, and sanitized error history.
//!
//! Crash reports are written to `<data_dir>/logs/last-crash.log` (plus timestamped copies,
//! keeping the 10 most recent) and summarized in `Settings → System → About → Copy debug info`.
use std::backtrace::Backtrace;
use std::collections::VecDeque;
use std::path::PathBuf;
use std::sync::{Mutex, OnceLock};
use std::time::{Instant, SystemTime, UNIX_EPOCH};

const MAX_EVENTS: usize = 64;
const MAX_ERRORS: usize = 16;
const MAX_CRASH_FILES: usize = 10;

#[derive(Default)]
struct State {
    started: Option<Instant>,
    events: VecDeque<String>,
    errors: VecDeque<String>,
}

fn state() -> &'static Mutex<State> {
    static STATE: OnceLock<Mutex<State>> = OnceLock::new();
    STATE.get_or_init(|| {
        Mutex::new(State {
            started: Some(Instant::now()),
            events: VecDeque::with_capacity(MAX_EVENTS),
            errors: VecDeque::with_capacity(MAX_ERRORS),
        })
    })
}

fn uptime_tag(started: Option<Instant>) -> String {
    let secs = started.map_or(0.0, |s| s.elapsed().as_secs_f32());
    format!("+{secs:.1}s")
}

/// Redacts OS user home paths and OAuth/Spotify tokens so crash logs and copied debug info
/// stay safe to paste into public GitHub issues.
pub fn sanitize(input: &str) -> String {
    let mut out = String::with_capacity(input.len());
    let mut rest = input;
    while !rest.is_empty() {
        let lower = rest.to_ascii_lowercase();
        if let Some(pos) = find_sensitive(&lower) {
            out.push_str(&rest[..pos]);
            let tail = &rest[pos..];
            let tail_lower = &lower[pos..];
            if tail_lower.starts_with("bearer ") {
                out.push_str("Bearer <redacted>");
                let after = &tail[7..];
                let skip = after
                    .find(|c: char| c.is_whitespace() || matches!(c, '"' | '\'' | ',' | ')' | ']'))
                    .unwrap_or(after.len());
                rest = &after[skip..];
            } else if tail_lower.starts_with("c:\\users\\")
                || tail_lower.starts_with("c:/users/")
                || tail_lower.starts_with("/users/")
                || tail_lower.starts_with("/home/")
            {
                let prefix_len = if tail_lower.starts_with("c:") {
                    9
                } else if tail_lower.starts_with("/users/") {
                    7
                } else {
                    6
                };
                out.push_str("<home>/");
                let after_prefix = &tail[prefix_len..];
                let user_end = after_prefix
                    .find(|c: char| matches!(c, '\\' | '/' | ' ' | '\t' | '\n' | '\r' | '"' | '\'' | ',' | ')' | ':'))
                    .unwrap_or(after_prefix.len());
                let after_user = &after_prefix[user_end..];
                rest = after_user.strip_prefix('\\').or_else(|| after_user.strip_prefix('/')).unwrap_or(after_user);
            } else {
                // Token-like `BQ...` prefix.
                out.push_str("<redacted-token>");
                let skip = tail
                    .find(|c: char| c.is_whitespace() || matches!(c, '"' | '\'' | ',' | ')' | ']'))
                    .unwrap_or(tail.len());
                rest = &tail[skip..];
            }
        } else {
            out.push_str(rest);
            break;
        }
    }
    out
}

fn find_sensitive(lower: &str) -> Option<usize> {
    let candidates = [
        lower.find("bearer "),
        lower.find("c:\\users\\"),
        lower.find("c:/users/"),
        lower.find("/users/"),
        lower.find("/home/"),
        find_spotify_token(lower),
    ];
    candidates.into_iter().flatten().min()
}

fn find_spotify_token(lower: &str) -> Option<usize> {
    let bytes = lower.as_bytes();
    let mut i = 0;
    while i + 24 < bytes.len() {
        if bytes[i] == b'b'
            && bytes[i + 1] == b'q'
            && (i == 0 || !bytes[i - 1].is_ascii_alphanumeric())
        {
            let run = bytes[i..]
                .iter()
                .take_while(|b| b.is_ascii_alphanumeric() || matches!(**b, b'-' | b'_'))
                .count();
            if run >= 28 {
                return Some(i);
            }
        }
        i += 1;
    }
    None
}

/// Directory holding `last-crash.log` and rotated crash reports.
pub fn logs_dir() -> PathBuf {
    mystify_core::user_data::data_dir().join("logs")
}

/// Records a sanitized diagnostic breadcrumb for crash context.
pub fn record(category: &'static str, detail: impl AsRef<str>) {
    let clean = sanitize(detail.as_ref().trim());
    if clean.is_empty() {
        return;
    }
    let truncated: String = clean.chars().take(180).collect();
    if let Ok(mut s) = state().lock() {
        let entry = format!("[{}] {}: {}", uptime_tag(s.started), category, truncated);
        if s.events.len() >= MAX_EVENTS {
            s.events.pop_front();
        }
        s.events.push_back(entry);
    }
}

/// Records a sanitized runtime error (playback, API, startup, etc.) for debug info and crash logs.
pub fn record_error(category: &'static str, detail: impl AsRef<str>) {
    let clean = sanitize(detail.as_ref().trim());
    if clean.is_empty() {
        return;
    }
    let truncated: String = clean.chars().take(200).collect();
    if let Ok(mut s) = state().lock() {
        let entry = format!("[{}] {}: {}", uptime_tag(s.started), category, truncated);
        if s.errors.back().is_some_and(|last| last.ends_with(&format!("{category}: {truncated}"))) {
            return;
        }
        if s.errors.len() >= MAX_ERRORS {
            s.errors.pop_front();
        }
        s.errors.push_back(entry.clone());
        if s.events.len() >= MAX_EVENTS {
            s.events.pop_front();
        }
        s.events.push_back(format!("ERR {entry}"));
    }
}

/// Returns up to `limit` most recent sanitized runtime errors.
pub fn recent_errors(limit: usize) -> Vec<String> {
    let Ok(s) = state().lock() else { return Vec::new() };
    let skip = s.errors.len().saturating_sub(limit);
    s.errors.iter().skip(skip).cloned().collect()
}

fn utc_stamp() -> (String, String) {
    let secs = SystemTime::now()
        .duration_since(UNIX_EPOCH)
        .map(|d| d.as_secs())
        .unwrap_or(0);
    let iso = crate::session::iso(secs * 1000);
    let file_tag = iso.replace([':', '-'], "").replace('T', "-").trim_end_matches('Z').to_owned();
    (iso, file_tag)
}

fn format_report(
    iso: &str,
    thread_name: &str,
    location: &str,
    message: &str,
    events: &[String],
    errors: &[String],
    backtrace: &str,
) -> String {
    let mut out = String::new();
    out.push_str("=== Mystify Crash Report ===\n");
    out.push_str(&format!("Timestamp (UTC): {iso}\n"));
    out.push_str(&format!("Build: {}\n", crate::debug_info::build()));
    out.push_str(&format!("OS: {} / {}\n", std::env::consts::OS, std::env::consts::ARCH));
    out.push_str(&format!("Thread: {}\n", sanitize(thread_name)));
    out.push_str(&format!("Location: {}\n", sanitize(location)));
    out.push_str(&format!("Message: {}\n", sanitize(message)));
    if !errors.is_empty() {
        out.push_str("\n--- Recent Errors ---\n");
        for e in errors {
            out.push_str(e);
            out.push('\n');
        }
    }
    if !events.is_empty() {
        out.push_str("\n--- Recent Events ---\n");
        for e in events {
            out.push_str(e);
            out.push('\n');
        }
    }
    out.push_str("\n--- Backtrace ---\n");
    out.push_str(&sanitize(backtrace));
    if !out.ends_with('\n') {
        out.push('\n');
    }
    out
}

fn prune_old_crashes(dir: &std::path::Path) {
    let Ok(entries) = std::fs::read_dir(dir) else { return };
    let mut files: Vec<PathBuf> = entries
        .flatten()
        .map(|e| e.path())
        .filter(|p| {
            p.file_name()
                .and_then(|n| n.to_str())
                .is_some_and(|n| n.starts_with("crash-") && n.ends_with(".log"))
        })
        .collect();
    files.sort();
    if files.len() > MAX_CRASH_FILES {
        for old in &files[..files.len() - MAX_CRASH_FILES] {
            let _ = std::fs::remove_file(old);
        }
    }
}

/// Extracts a concise, privacy-safe summary from `last-crash.log` for `Copy debug info`.
pub fn extract_summary(report: &str) -> Option<String> {
    let mut timestamp = None;
    let mut location = None;
    let mut message = None;
    let mut frames = Vec::new();
    let mut in_bt = false;
    for raw in report.lines() {
        let line = raw.trim();
        if let Some(v) = line.strip_prefix("Timestamp (UTC):") {
            timestamp = Some(v.trim().to_owned());
        } else if let Some(v) = line.strip_prefix("Location:") {
            location = Some(sanitize(v.trim()));
        } else if let Some(v) = line.strip_prefix("Message:") {
            message = Some(sanitize(v.trim()));
        } else if line == "--- Backtrace ---" {
            in_bt = true;
        } else if in_bt && frames.len() < 4 {
            if line.contains("mystify") || line.contains("rust_glass") {
                frames.push(sanitize(line));
            }
        }
    }
    let msg = message?;
    let mut parts = Vec::new();
    if let Some(ts) = timestamp {
        parts.push(ts);
    }
    if let Some(loc) = location {
        parts.push(loc);
    }
    parts.push(msg);
    let mut summary = parts.join(" | ");
    if !frames.is_empty() {
        summary.push_str(" | frames: ");
        summary.push_str(&frames.join(" -> "));
    }
    Some(summary)
}

/// Reads `<data_dir>/logs/last-crash.log` and returns a concise summary if present.
pub fn last_crash_summary() -> Option<String> {
    let path = logs_dir().join("last-crash.log");
    let text = std::fs::read_to_string(path).ok()?;
    extract_summary(&text)
}

/// Opens the crash/debug logs folder in the OS file manager.
pub fn open_logs_folder() {
    let dir = logs_dir();
    let _ = std::fs::create_dir_all(&dir);
    crate::css::open_folder(&dir.join("last-crash.log"));
}

/// Installs the global panic hook that writes detailed crash reports with backtraces and
/// recent runtime breadcrumbs.
pub fn install() {
    let _ = state();
    let prev = std::panic::take_hook();
    std::panic::set_hook(Box::new(move |info| {
        let message = if let Some(s) = info.payload().downcast_ref::<&str>() {
            (*s).to_owned()
        } else if let Some(s) = info.payload().downcast_ref::<String>() {
            s.clone()
        } else {
            "non-string panic payload".to_owned()
        };
        let location = info
            .location()
            .map(|l| format!("{}:{}:{}", l.file(), l.line(), l.column()))
            .unwrap_or_else(|| "unknown".into());
        let thread = std::thread::current();
        let thread_name = thread.name().unwrap_or("unnamed");
        let bt = Backtrace::force_capture().to_string();
        let (events, errors) = state()
            .lock()
            .map(|s| (s.events.iter().cloned().collect::<Vec<_>>(), s.errors.iter().cloned().collect::<Vec<_>>()))
            .unwrap_or_default();
        let (iso, tag) = utc_stamp();
        let report = format_report(&iso, thread_name, &location, &message, &events, &errors, &bt);

        let dir = logs_dir();
        let last_path = dir.join("last-crash.log");
        if std::fs::create_dir_all(&dir).is_ok() {
            let _ = std::fs::write(&last_path, &report);
            let _ = std::fs::write(dir.join(format!("crash-{tag}.log")), &report);
            prune_old_crashes(&dir);
        }
        eprintln!("{report}");

        #[cfg(all(windows, not(test)))]
        {
            use windows::core::PCWSTR;
            use windows::Win32::UI::WindowsAndMessaging::{MessageBoxW, MB_ICONERROR, MB_OK};
            let body_text = format!(
                "Mystify ran into an unexpected error and had to close.\n\nLocation: {}\nReason: {}\n\nA full crash report was saved to:\n{}\n\nYou can also use Settings → System → About → Copy debug info on next launch to share it in a bug report.",
                sanitize(&location),
                sanitize(&message),
                last_path.display()
            );
            let body: Vec<u16> = body_text.encode_utf16().chain(Some(0)).collect();
            let title: Vec<u16> = "Mystify Crash Report".encode_utf16().chain(Some(0)).collect();
            unsafe {
                MessageBoxW(None, PCWSTR(body.as_ptr()), PCWSTR(title.as_ptr()), MB_OK | MB_ICONERROR);
            }
        }

        prev(info);
    }));
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn sanitize_redacts_home_paths_and_tokens() {
        let raw = r#"panic at C:\Users\Alice\AppData\Local\mystify\file.rs with Bearer BQAbCdEfGhIjKlMnOpQrStUvWxYz123456 and /home/bob/Music/song.flac"#;
        let clean = sanitize(raw);
        assert!(!clean.contains("Alice"), "{clean}");
        assert!(!clean.contains("bob"), "{clean}");
        assert!(!clean.contains("BQAbCdEf"), "{clean}");
        assert!(clean.contains("<home>/AppData"));
        assert!(clean.contains("Bearer <redacted>"));
        assert!(clean.contains("<home>/Music/song.flac"));
    }

    #[test]
    fn crash_report_and_summary_capture_location_message_and_frames() {
        let report = format_report(
            "2026-12-28T09:00:00Z",
            "main",
            r"C:\Users\Dev\repo\crates\mystify\src\pages.rs:2723:41",
            "min > max",
            &["[+3.2s] route: Album".into()],
            &["[+3.0s] playback: http status 429".into()],
            "   0: mystify::pages::artwork_uv\n   1: rust_glass::app::run",
        );
        assert!(!report.contains("Dev"));
        let summary = extract_summary(&report).unwrap();
        assert!(summary.contains("2026-12-28T09:00:00Z"));
        assert!(summary.contains("pages.rs:2723:41"));
        assert!(summary.contains("min > max"));
        assert!(summary.contains("mystify::pages::artwork_uv"));
    }
}
