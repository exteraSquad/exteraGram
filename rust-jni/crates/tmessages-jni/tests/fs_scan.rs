//! Tests for the directory scan / cleanup helpers.

use std::fs;
use std::path::PathBuf;
use tmessages::fs_scan::{
    clear_dir, dir_size, last_usage_file_time, DOCTYPE_ALL, DOCTYPE_EMOJI, DOCTYPE_MUSIC,
    DOCTYPE_OTHER_THAN_MUSIC,
};

fn unique_dir(tag: &str) -> PathBuf {
    let mut p = std::env::temp_dir();
    let nonce = format!(
        "tmsg_jni_{}_{}_{}",
        tag,
        std::process::id(),
        std::time::SystemTime::now()
            .duration_since(std::time::UNIX_EPOCH)
            .unwrap()
            .as_nanos()
    );
    p.push(nonce);
    fs::create_dir_all(&p).unwrap();
    p
}

#[test]
fn dir_size_sums_files_recursively() {
    let dir = unique_dir("size");
    fs::write(dir.join("a.bin"), vec![0u8; 100]).unwrap();
    fs::write(dir.join("b.bin"), vec![0u8; 250]).unwrap();
    let sub = dir.join("sub");
    fs::create_dir_all(&sub).unwrap();
    fs::write(sub.join("c.bin"), vec![0u8; 50]).unwrap();

    let path = dir.to_str().unwrap();
    assert_eq!(dir_size(path, DOCTYPE_ALL, false), 350);
    assert_eq!(dir_size(path, DOCTYPE_ALL, true), 400);

    fs::remove_dir_all(&dir).ok();
}

#[test]
fn dir_size_respects_music_filter() {
    let dir = unique_dir("music");
    fs::write(dir.join("song.mp3"), vec![0u8; 10]).unwrap();
    fs::write(dir.join("clip.m4a"), vec![0u8; 20]).unwrap();
    fs::write(dir.join("note.txt"), vec![0u8; 5]).unwrap();

    let path = dir.to_str().unwrap();
    // Music only: mp3 + m4a = 30.
    assert_eq!(dir_size(path, DOCTYPE_MUSIC, false), 30);
    // Everything other than music: note.txt = 5.
    assert_eq!(dir_size(path, DOCTYPE_OTHER_THAN_MUSIC, false), 5);

    fs::remove_dir_all(&dir).ok();
}

#[test]
fn dir_size_respects_emoji_filter() {
    let dir = unique_dir("emoji");
    fs::write(dir.join("sticker.tgs"), vec![0u8; 7]).unwrap();
    fs::write(dir.join("anim.webm"), vec![0u8; 11]).unwrap();
    fs::write(dir.join("doc.pdf"), vec![0u8; 3]).unwrap();

    let path = dir.to_str().unwrap();
    // Emoji = tgs + webm = 18.
    assert_eq!(dir_size(path, DOCTYPE_EMOJI, false), 18);

    fs::remove_dir_all(&dir).ok();
}

#[test]
fn clear_dir_removes_when_time_is_far_future() {
    let dir = unique_dir("clear");
    fs::write(dir.join("old1.tmp"), b"x").unwrap();
    fs::write(dir.join("old2.txt"), b"y").unwrap();

    let path = dir.to_str().unwrap();
    // Everything has atime/mtime < i64::MAX, so all should be removed.
    clear_dir(path, DOCTYPE_ALL, i64::MAX, false);
    let remaining: Vec<_> = fs::read_dir(&dir).unwrap().flatten().collect();
    assert!(
        remaining.is_empty(),
        "expected empty dir, found {remaining:?}"
    );

    fs::remove_dir_all(&dir).ok();
}

#[test]
fn clear_dir_keeps_new_when_time_is_zero() {
    let dir = unique_dir("keep");
    fs::write(dir.join("fresh.txt"), b"x").unwrap();

    let path = dir.to_str().unwrap();
    clear_dir(path, DOCTYPE_ALL, 0, false);
    assert_eq!(fs::read_dir(&dir).unwrap().count(), 1);

    fs::remove_dir_all(&dir).ok();
}

#[test]
fn last_usage_file_time_is_positive_for_existing_file() {
    let dir = unique_dir("time");
    let f = dir.join("f.txt");
    fs::write(&f, b"x").unwrap();
    assert!(last_usage_file_time(f.to_str().unwrap()) > 0);
    // Non-existent path returns 0.
    assert_eq!(last_usage_file_time("/this/does/not/exist/xyz"), 0);
    fs::remove_dir_all(&dir).ok();
}

#[test]
fn dotfiles_are_skipped() {
    let dir = unique_dir("dot");
    fs::write(dir.join(".hidden"), vec![0u8; 999]).unwrap();
    fs::write(dir.join("visible.bin"), vec![0u8; 10]).unwrap();
    assert_eq!(dir_size(dir.to_str().unwrap(), DOCTYPE_ALL, false), 10);
    fs::remove_dir_all(&dir).ok();
}
