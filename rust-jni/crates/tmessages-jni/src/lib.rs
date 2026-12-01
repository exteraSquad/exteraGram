//! # tmessages-jni
//!
//! Rust reimplementation of FenixGram's app-owned JNI layer.
//!
//! This crate replaces native code that used to live in `TMessagesProj/jni`.
//! The first completed module is the contents of `jni.c`: the ten
//! `org.telegram.messenger.Utilities` natives (AES-IGE / CTR / CBC, PBKDF2, and
//! the directory size / cleanup helpers). The exported `Java_*` symbols match
//! the Java `native` declarations exactly, so the Kotlin/Java app is untouched.
//!
//! See `PORTING_STATUS.md` for the module-by-module migration plan and
//! `README.md` for build / integration instructions.

// Style-only lints introduced after the AES module was written; the algorithm
// is byte-for-byte verified against OpenSSL, so leave it untouched.
#![allow(clippy::chunks_exact_to_as_chunks, clippy::manual_is_multiple_of)]

pub mod aes_modes;
pub mod crypto;
pub mod fs_scan;
pub mod jni_exports;
pub mod plugin_hash;
pub mod plugin_meta;

// Re-export the pure helpers for convenient host-side testing and use.
pub use aes_modes::{cbc_decrypt, cbc_encrypt, ctr128, ctr_seek, ige_decrypt, ige_encrypt};
pub use crypto::{hmac_sha512, pbkdf2_hmac_sha512, sha512};
pub use fs_scan::{clear_dir, dir_size, last_usage_file_time};
pub use plugin_hash::{sha256_bytes, sha256_file};
pub use plugin_meta::{parse_file_cached, parse_metadata};
