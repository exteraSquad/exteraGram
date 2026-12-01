//! Tests for the Rust SHA-256 helpers used by plugin update verification.

use std::io::Write;

use tmessages::plugin_hash::{sha256_bytes, sha256_file};

#[test]
fn sha256_bytes_matches_known_vector() {
    // FIPS 180-2 test vector for "abc".
    assert_eq!(
        sha256_bytes(b"abc"),
        "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"
    );
}

#[test]
fn sha256_bytes_empty() {
    assert_eq!(
        sha256_bytes(b""),
        "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855"
    );
}

#[test]
fn sha256_file_matches_bytes() {
    let dir = std::env::temp_dir().join("tmessages-jni-hash-test");
    std::fs::create_dir_all(&dir).unwrap();
    let path = dir.join("payload.bin");
    let payload: Vec<u8> = (0..(200 * 1024)).map(|i| (i % 251) as u8).collect();
    {
        let mut file = std::fs::File::create(&path).unwrap();
        file.write_all(&payload).unwrap();
    }
    assert_eq!(
        sha256_file(&path).as_deref(),
        Some(sha256_bytes(&payload).as_str())
    );
    std::fs::remove_file(&path).ok();
}

#[test]
fn sha256_file_missing_returns_none() {
    let missing = std::env::temp_dir().join("tmessages-jni-definitely-missing.bin");
    std::fs::remove_file(&missing).ok();
    assert!(sha256_file(&missing).is_none());
}
