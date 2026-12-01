//! Fast file hashing used by the plugin system's signature verification.
//!
//! `SignedArtifact`/`SdkSignature` verify fetched plugin-SDK archives with
//! `SHA-256`, and the analyzer helpers with `SHA-1`. Doing that on the
//! Kotlin/JVM side (`MessageDigest`) is correct but pays JNI + Digest overhead
//! per update. Hashing straight from Rust over a buffered file read avoids the
//! interpreter/bytecode layer. The functions return `None` on any I/O error so
//! the caller keeps the existing JVM implementation as a fallback.

use std::fs::File;
use std::io::Read;
use std::path::Path;

use sha2::{Digest, Sha256};

fn hex(bytes: &[u8]) -> String {
    const HEX: &[u8; 16] = b"0123456789abcdef";
    let mut out = String::with_capacity(bytes.len() * 2);
    for &b in bytes {
        out.push(HEX[(b >> 4) as usize] as char);
        out.push(HEX[(b & 0x0f) as usize] as char);
    }
    out
}

/// SHA-256 of a file as lowercase hex, or `None` on error.
pub fn sha256_file(path: &Path) -> Option<String> {
    let mut file = File::open(path).ok()?;
    let mut hasher = Sha256::new();
    let mut buf = [0u8; 64 * 1024];
    loop {
        let read = file.read(&mut buf).ok()?;
        if read == 0 {
            break;
        }
        hasher.update(&buf[..read]);
    }
    Some(hex(&hasher.finalize()))
}

/// SHA-256 of an in-memory buffer as lowercase hex. Used for small payloads
/// (e.g. verifying an update payload) without a JVM `MessageDigest`.
pub fn sha256_bytes(bytes: &[u8]) -> String {
    hex(&Sha256::digest(bytes))
}
