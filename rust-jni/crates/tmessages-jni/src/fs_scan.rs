//! Directory scanning / cleanup helpers, ported from `listdir()`, `getDirSize()`,
//! `clearDir()` and `getLastUsageFileTime()` in the original `jni.c`.
//!
//! The document-type filters intentionally reproduce the original bit of
//! quirky logic (including how the `tgs`/`webm` and `tmp`/`temp`/`preload`
//! extension tests are grouped) so behaviour is identical.

use std::fs;

// Document-type constants from the original source.
pub const DOCTYPE_ALL: i32 = 0;
pub const DOCTYPE_OTHER_THAN_MUSIC: i32 = 1;
pub const DOCTYPE_MUSIC: i32 = 2;
pub const DOCTYPE_EMOJI: i32 = 3;
pub const DOCTYPE_TEMP: i32 = 4;
pub const DOCTYPE_OTHER: i32 = 5;

// scan() modes.
const MODE_SIZE: i32 = 0;
const MODE_CLEAN: i32 = 1;

/// Total size in bytes of the regular files under `path`, honouring the
/// document-type filter and optional recursion.
pub fn dir_size(path: &str, doc_type: i32, subdirs: bool) -> i64 {
    scan(path, MODE_SIZE, doc_type, 0, subdirs)
}

/// Delete regular files older than `time` (unix seconds) under `path`.
pub fn clear_dir(path: &str, doc_type: i32, time: i64, subdirs: bool) {
    let _ = scan(path, MODE_CLEAN, doc_type, time, subdirs);
}

/// Last access time (falling back to modification time) of `path`, in unix
/// seconds. Returns 0 if the path cannot be stat'ed.
pub fn last_usage_file_time(path: &str) -> i64 {
    match fs::metadata(path) {
        Ok(m) => {
            let at = atime_secs(&m);
            if at > 316_000_000 {
                at
            } else {
                mtime_secs(&m)
            }
        }
        Err(_) => 0,
    }
}

fn scan(dir: &str, mode: i32, doc_type: i32, time: i64, subdirs: bool) -> i64 {
    let mut value: i64 = 0;
    let reader = match fs::read_dir(dir) {
        Ok(r) => r,
        Err(_) => return 0,
    };

    for entry in reader.flatten() {
        let name_os = entry.file_name();
        let name = name_os.to_string_lossy();
        let bytes = name.as_bytes();
        let len = bytes.len();

        if bytes.first() == Some(&b'.') {
            continue;
        }

        if doc_type > 0 && len > 4 {
            let is_music = bytes[len - 4] == b'.'
                && (((bytes[len - 3] | 0x20) == b'm'
                    && (bytes[len - 2] | 0x20) == b'p'
                    && bytes[len - 1] == b'3')
                    || ((bytes[len - 3] | 0x20) == b'm'
                        && bytes[len - 2] == b'4'
                        && (bytes[len - 1] | 0x20) == b'a'));

            let is_emoji = (bytes[len - 4] == b'.'
                && (bytes[len - 3] | 0x20) == b't'
                && (bytes[len - 2] | 0x20) == b'g'
                && (bytes[len - 1] | 0x20) == b's')
                || (len > 5
                    && bytes[len - 5] == b'.'
                    && (bytes[len - 4] | 0x20) == b'w'
                    && (bytes[len - 3] | 0x20) == b'e'
                    && (bytes[len - 2] | 0x20) == b'b'
                    && (bytes[len - 1] | 0x20) == b'm');

            let is_temp = (bytes[len - 4] == b'.'
                && (bytes[len - 3] | 0x20) == b't'
                && (bytes[len - 2] | 0x20) == b'm'
                && (bytes[len - 1] | 0x20) == b'p')
                || (len > 5
                    && bytes[len - 5] == b'.'
                    && (bytes[len - 4] | 0x20) == b't'
                    && (bytes[len - 3] | 0x20) == b'e'
                    && (bytes[len - 2] | 0x20) == b'm'
                    && (bytes[len - 1] | 0x20) == b'p')
                || (len > 8
                    && bytes[len - 8] == b'.'
                    && (bytes[len - 7] | 0x20) == b'p'
                    && (bytes[len - 6] | 0x20) == b'r'
                    && (bytes[len - 5] | 0x20) == b'e'
                    && (bytes[len - 4] | 0x20) == b'l'
                    && (bytes[len - 3] | 0x20) == b'o'
                    && (bytes[len - 2] | 0x20) == b'a'
                    && (bytes[len - 1] | 0x20) == b'd');

            let skip = (is_music && doc_type == DOCTYPE_OTHER_THAN_MUSIC)
                || (!is_music && doc_type == DOCTYPE_MUSIC)
                || (is_emoji && doc_type == DOCTYPE_OTHER)
                || (!is_emoji && doc_type == DOCTYPE_EMOJI)
                || (is_temp && doc_type == DOCTYPE_OTHER)
                || (!is_temp && doc_type == DOCTYPE_TEMP);

            if skip {
                continue;
            }
        }

        let full = entry.path();

        // C uses readdir's d_type for the directory test, which does not follow
        // symlinks, so we mirror that with DirEntry::file_type().
        let is_dir_entry = entry.file_type().map(|t| t.is_dir()).unwrap_or(false);

        if is_dir_entry {
            if subdirs {
                if let Some(s) = full.to_str() {
                    value += scan(s, mode, doc_type, time, subdirs);
                }
            }
        } else if mode == MODE_SIZE {
            // stat(2) follows symlinks, so use fs::metadata.
            if let Ok(m) = fs::metadata(&full) {
                value += m.len() as i64;
            }
        } else if mode == MODE_CLEAN {
            if let Ok(m) = fs::metadata(&full) {
                let at = atime_secs(&m);
                let mt = mtime_secs(&m);
                let stale = if at != 0 { at < time } else { mt < time };
                if stale {
                    let _ = fs::remove_file(&full);
                }
            }
        }
    }

    value
}

#[cfg(unix)]
fn atime_secs(m: &fs::Metadata) -> i64 {
    use std::os::unix::fs::MetadataExt;
    m.atime()
}

#[cfg(unix)]
fn mtime_secs(m: &fs::Metadata) -> i64 {
    use std::os::unix::fs::MetadataExt;
    m.mtime()
}

#[cfg(windows)]
fn atime_secs(m: &fs::Metadata) -> i64 {
    use std::os::windows::fs::MetadataExt;
    filetime_to_unix(m.last_access_time())
}

#[cfg(windows)]
fn mtime_secs(m: &fs::Metadata) -> i64 {
    use std::os::windows::fs::MetadataExt;
    filetime_to_unix(m.last_write_time())
}

/// Convert a Windows FILETIME (100ns since 1601-01-01) to unix seconds.
#[cfg(windows)]
fn filetime_to_unix(filetime: u64) -> i64 {
    const FILETIME_UNIX_EPOCH: u64 = 11_644_473_600; // seconds between 1601 and 1970
    (filetime / 10_000_000) as i64 - FILETIME_UNIX_EPOCH as i64
}
