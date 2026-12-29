use std::path::Path;
use std::sync::Arc;

use jni::JNIEnv;
use jni::objects::{JClass, JFloatArray, JString};
use jni::sys::{jint, jlong, jstring};
use tinyasr::{DEFAULT_BEAM, Models, Transcription, Word};

struct FileHandle {
    // Drop `transcription` before `_model` so the borrowed reference stays valid.
    transcription: Transcription<'static>,
    _model: Arc<Models>,
}

fn throw_runtime(env: &mut JNIEnv, message: impl AsRef<str>) {
    let _ = env.throw_new("java/lang/RuntimeException", message.as_ref());
}

fn get_optional_string(env: &mut JNIEnv, s: &JString) -> Option<String> {
    if s.is_null() {
        return None;
    }
    env.get_string(s)
        .ok()
        .map(|js| js.to_string_lossy().into_owned())
        .filter(|val| !val.is_empty())
}

#[cfg(target_os = "android")]
fn pin_to_big_cores() -> usize {
    let mut caps = Vec::new();
    let mut max_cap: i32 = 0;

    for cpu in 0..128 {
        let path = format!("/sys/devices/system/cpu/cpu{cpu}/cpu_capacity");
        let Ok(content) = std::fs::read_to_string(&path) else {
            break;
        };
        let cap = content.trim().parse::<i32>().unwrap_or(0);
        if cap > max_cap {
            max_cap = cap;
        }
        caps.push(cap);
    }

    if max_cap <= 0 || caps.is_empty() {
        return 0;
    }

    unsafe {
        let mut set: libc::cpu_set_t = std::mem::zeroed();
        libc::CPU_ZERO(&mut set);
        let mut big = 0usize;
        for (cpu, &cap) in caps.iter().enumerate() {
            if cap * 10 >= max_cap * 9 {
                libc::CPU_SET(cpu, &mut set);
                big += 1;
            }
        }
        if big > 0 {
            libc::sched_setaffinity(0, std::mem::size_of::<libc::cpu_set_t>(), &set);
        }
        big
    }
}

#[cfg(not(target_os = "android"))]
fn pin_to_big_cores() -> usize {
    0
}

fn format_words(words: &[Word]) -> String {
    let mut out = String::new();
    for w in words {
        if w.text.is_empty() {
            continue;
        }
        if w.text == "\n" || w.text == "\n\n" {
            out.push_str(&w.text);
            continue;
        }
        if !out.is_empty() && !out.ends_with('\n') && !w.join {
            out.push(' ');
        }
        out.push_str(&w.text);
    }
    out
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_exteragram_messenger_speech_recognizers_NativeTinyAsr_pinBigCores(
    _env: JNIEnv,
    _class: JClass,
) -> jint {
    pin_to_big_cores() as jint
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_exteragram_messenger_speech_recognizers_NativeTinyAsr_loadModel(
    mut env: JNIEnv,
    _class: JClass,
    model_path: JString,
    vad_path: JString,
    para_path: JString,
    threads: jint,
) -> jlong {
    let Some(asr_path) = get_optional_string(&mut env, &model_path) else {
        throw_runtime(&mut env, "Model path is empty");
        return 0;
    };
    let Some(vad_path) = get_optional_string(&mut env, &vad_path) else {
        throw_runtime(&mut env, "VAD path is empty");
        return 0;
    };

    let mut models = match Models::load_file(Path::new(&asr_path), Path::new(&vad_path)) {
        Ok(m) => m,
        Err(err) => {
            throw_runtime(&mut env, err);
            return 0;
        }
    };

    if let Some(para) = get_optional_string(&mut env, &para_path) {
        let _ = models.set_para_file(Some(Path::new(&para)));
    }

    let big = pin_to_big_cores();
    let thread_count = if threads > 0 {
        threads as usize
    } else if big > 0 {
        big.min(4)
    } else {
        2
    };
    models.set_threads(thread_count);

    Arc::into_raw(Arc::new(models)) as jlong
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_exteragram_messenger_speech_recognizers_NativeTinyAsr_freeModel(
    _env: JNIEnv,
    _class: JClass,
    model_ptr: jlong,
) {
    if model_ptr != 0 {
        unsafe {
            drop(Arc::from_raw(model_ptr as *const Models));
        }
    }
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_exteragram_messenger_speech_recognizers_NativeTinyAsr_startFile(
    mut env: JNIEnv,
    _class: JClass,
    model_ptr: jlong,
    language: JString,
    beam: jint,
) -> jlong {
    if model_ptr == 0 {
        throw_runtime(&mut env, "Model is not loaded");
        return 0;
    }
    let Some(lang) = get_optional_string(&mut env, &language) else {
        throw_runtime(&mut env, "Language is empty");
        return 0;
    };

    let model_arc = unsafe {
        let ptr = model_ptr as *const Models;
        Arc::increment_strong_count(ptr);
        Arc::from_raw(ptr)
    };
    let model_ref: &'static Models = unsafe { &*(Arc::as_ptr(&model_arc)) };
    let beam_width = if beam > 0 { beam as usize } else { DEFAULT_BEAM };

    match Transcription::new(model_ref, &lang, beam_width) {
        Ok(transcription) => Box::into_raw(Box::new(FileHandle {
            transcription,
            _model: model_arc,
        })) as jlong,
        Err(err) => {
            throw_runtime(&mut env, err);
            0
        }
    }
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_exteragram_messenger_speech_recognizers_NativeTinyAsr_pushFileAudio(
    env: JNIEnv,
    _class: JClass,
    file_ptr: jlong,
    pcm: JFloatArray,
    length: jint,
) {
    if file_ptr == 0 || pcm.is_null() || length <= 0 {
        return;
    }
    let len = length as usize;
    let mut buf = vec![0.0f32; len];
    if env.get_float_array_region(&pcm, 0, &mut buf).is_err() {
        return;
    }
    let handle = unsafe { &mut *(file_ptr as *mut FileHandle) };
    handle.transcription.push(&buf);
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_exteragram_messenger_speech_recognizers_NativeTinyAsr_finishFile(
    _env: JNIEnv,
    _class: JClass,
    file_ptr: jlong,
) {
    if file_ptr == 0 {
        return;
    }
    let handle = unsafe { &mut *(file_ptr as *mut FileHandle) };
    handle.transcription.finish();
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_exteragram_messenger_speech_recognizers_NativeTinyAsr_nextFileChunk(
    env: JNIEnv,
    _class: JClass,
    file_ptr: jlong,
) -> jstring {
    if file_ptr == 0 {
        return std::ptr::null_mut();
    }
    let handle = unsafe { &mut *(file_ptr as *mut FileHandle) };
    match handle.transcription.next() {
        Some(words) => {
            let text = format_words(&words);
            match env.new_string(text) {
                Ok(js) => js.into_raw(),
                Err(_) => std::ptr::null_mut(),
            }
        }
        None => std::ptr::null_mut(),
    }
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_exteragram_messenger_speech_recognizers_NativeTinyAsr_freeFile(
    _env: JNIEnv,
    _class: JClass,
    file_ptr: jlong,
) {
    if file_ptr != 0 {
        unsafe {
            drop(Box::from_raw(file_ptr as *mut FileHandle));
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    fn word(text: &str, join: bool) -> Word {
        Word {
            text: text.to_string(),
            start: 0.0,
            end: 0.5,
            join,
        }
    }

    #[test]
    fn formats_standard_and_joined_words() {
        let words = vec![
            word("Hello,", false),
            word("world!", false),
            word("\n\n", true),
            word("你", false),
            word("好", true),
        ];
        assert_eq!(format_words(&words), "Hello, world!\n\n你好");
    }

    #[test]
    fn avoids_spaces_around_newlines() {
        let words = vec![
            word("\n", true),
            word("First", false),
            word("\n\n", true),
            word("Second", false),
        ];
        assert_eq!(format_words(&words), "\nFirst\n\nSecond");
    }
}
