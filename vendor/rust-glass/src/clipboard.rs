use winit::event_loop::ActiveEventLoop;

#[cfg(target_os = "android")]
static ANDROID_SET: std::sync::OnceLock<fn(&str)> = std::sync::OnceLock::new();
#[cfg(target_os = "android")]
static ANDROID_GET: std::sync::OnceLock<fn() -> Option<String>> = std::sync::OnceLock::new();

/// Registers Android clipboard callbacks backed by `ClipboardManager`.
#[cfg(target_os = "android")]
pub fn set_android_handlers(set: fn(&str), get: fn() -> Option<String>) {
    let _ = ANDROID_SET.set(set);
    let _ = ANDROID_GET.set(get);
}

#[cfg(target_os = "android")]
pub(crate) fn android_get_text() -> Option<String> {
    ANDROID_GET.get().and_then(|f| f())
}

#[cfg(target_os = "android")]
pub(crate) struct Clipboard(String);

#[cfg(target_os = "android")]
impl Clipboard {
    pub fn new(_: &ActiveEventLoop) -> Option<Self> {
        Some(Self(String::new()))
    }

    pub fn set_text(&mut self, text: String) {
        if let Some(f) = ANDROID_SET.get() {
            f(&text);
        }
        self.0 = text;
    }

    pub fn text(&mut self) -> Option<String> {
        if let Some(f) = ANDROID_GET.get() {
            if let Some(t) = f() {
                return Some(t);
            }
        }
        (!self.0.is_empty()).then(|| self.0.clone())
    }
}

#[cfg(not(target_os = "android"))]
pub(crate) enum Clipboard {
    System(arboard::Clipboard),
    #[cfg(target_os = "linux")]
    Wayland(smithay_clipboard::Clipboard),
}

#[cfg(not(target_os = "android"))]
impl Clipboard {
    pub fn new(el: &ActiveEventLoop) -> Option<Self> {
        #[cfg(target_os = "linux")]
        {
            use winit::raw_window_handle::{HasDisplayHandle, RawDisplayHandle};
            if let Ok(RawDisplayHandle::Wayland(h)) = el.display_handle().map(|h| h.as_raw()) {
                return Some(Self::Wayland(unsafe { smithay_clipboard::Clipboard::new(h.display.as_ptr()) }));
            }
        }
        let _ = el;
        arboard::Clipboard::new().ok().map(Self::System)
    }

    pub fn set_text(&mut self, text: String) {
        match self {
            Self::System(c) => {
                let _ = c.set_text(text);
            }
            #[cfg(target_os = "linux")]
            Self::Wayland(c) => c.store(text),
        }
    }

    pub fn text(&mut self) -> Option<String> {
        match self {
            Self::System(c) => c.get_text().ok(),
            #[cfg(target_os = "linux")]
            Self::Wayland(c) => c.load().ok(),
        }
    }
}
