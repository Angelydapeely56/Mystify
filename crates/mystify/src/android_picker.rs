//! JNI bridge for Android's Storage Access Framework folder picker.
use jni::{
    objects::{GlobalRef, JObject, JClass, JString},
    JNIEnv, JavaVM,
};
use std::{
    sync::{mpsc, Mutex, OnceLock},
    time::Duration,
};

static VM: OnceLock<JavaVM> = OnceLock::new();
static ACTIVITY: OnceLock<GlobalRef> = OnceLock::new();
static PENDING: OnceLock<Mutex<Option<mpsc::Sender<Option<String>>>>> = OnceLock::new();

pub fn initialize(state: &android_activity::OnCreateState) {
    let vm = match unsafe { JavaVM::from_raw(state.vm_as_ptr().cast()) } {
        Ok(vm) => vm,
        Err(error) => {
            log::error!("Could not initialize Android folder picker JavaVM: {error}");
            return;
        }
    };

    let mut env = match vm.attach_current_thread() {
        Ok(env) => env,
        Err(error) => {
            log::error!("Could not attach Android folder picker thread: {error}");
            return;
        }
    };
    let activity = unsafe { JObject::from_raw(state.activity_as_ptr().cast()) };
    let activity = match env.new_global_ref(activity) {
        Ok(activity) => activity,
        Err(error) => {
            log::error!("Could not retain Android folder picker Activity: {error}");
            return;
        }
    };

    drop(env);
    let _ = VM.set(vm);
    let _ = ACTIVITY.set(activity);
}

fn request_picker() -> Result<(), String> {
    let vm = VM.get().ok_or_else(|| "Android JavaVM is unavailable".to_string())?;
    let activity = ACTIVITY
        .get()
        .ok_or_else(|| "Android Activity is unavailable".to_string())?;
    let mut env = vm.attach_current_thread().map_err(|error| error.to_string())?;
    env.call_method(activity.as_obj(), "requestFolderPicker", "()V", &[])
        .map(|_| ())
        .map_err(|error| error.to_string())
}

pub fn pick_folder() -> Option<String> {
    let (tx, rx) = mpsc::channel();
    let pending = PENDING.get_or_init(|| Mutex::new(None));
    let Ok(mut slot) = pending.lock() else {
        return None;
    };
    *slot = Some(tx);
    drop(slot);

    if let Err(error) = request_picker() {
        log::error!("Could not open Android folder picker: {error}");
        if let Ok(mut slot) = pending.lock() {
            slot.take();
        }
        return None;
    }

    match rx.recv_timeout(Duration::from_secs(600)) {
        Ok(path) => path,
        Err(error) => {
            log::warn!("Android folder picker did not return a result: {error}");
            if let Ok(mut slot) = pending.lock() {
                slot.take();
            }
            None
        }
    }
}

#[no_mangle]
pub extern "system" fn Java_com_mystify_app_MainActivity_onFolderPicked(
    mut env: JNIEnv<'_>,
    _class: JClass<'_>,
    path: JString<'_>,
) {
    let path = env
        .get_string(&path)
        .map(|value| value.to_string_lossy().into_owned())
        .ok()
        .filter(|value| !value.is_empty());
    if let Some(pending) = PENDING.get() {
        if let Ok(mut slot) = pending.lock() {
            if let Some(tx) = slot.take() {
                let _ = tx.send(path);
            }
        }
    }
}
