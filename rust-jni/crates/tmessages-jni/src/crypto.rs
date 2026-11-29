//! HMAC-SHA512 and PBKDF2-HMAC-SHA512, matching the OpenSSL call
//! `PKCS5_PBKDF2_HMAC(..., EVP_sha512(), ...)` in the original `jni.c`.
//!
//! Implemented directly on top of `sha2` so the exact behaviour is explicit and
//! testable without pulling in the full `pbkdf2`/`hmac` crate stack.

use sha2::{Digest, Sha512};

const SHA512_OUT: usize = 64;
const SHA512_BLOCK: usize = 128;

/// One-shot SHA-512.
pub fn sha512(data: &[u8]) -> [u8; SHA512_OUT] {
    let mut h = Sha512::new();
    h.update(data);
    let out = h.finalize();
    let mut r = [0u8; SHA512_OUT];
    r.copy_from_slice(&out);
    r
}

/// HMAC-SHA512 (RFC 2104) with the standard 128-byte block size.
pub fn hmac_sha512(key: &[u8], msg: &[u8]) -> [u8; SHA512_OUT] {
    let mut key_block = [0u8; SHA512_BLOCK];
    if key.len() > SHA512_BLOCK {
        key_block[..SHA512_OUT].copy_from_slice(&sha512(key));
    } else {
        key_block[..key.len()].copy_from_slice(key);
    }

    let mut ipad = [0x36u8; SHA512_BLOCK];
    let mut opad = [0x5cu8; SHA512_BLOCK];
    for i in 0..SHA512_BLOCK {
        ipad[i] ^= key_block[i];
        opad[i] ^= key_block[i];
    }

    let mut inner = Sha512::new();
    inner.update(ipad);
    inner.update(msg);
    let inner = inner.finalize();

    let mut outer = Sha512::new();
    outer.update(opad);
    outer.update(inner);
    let out = outer.finalize();

    let mut r = [0u8; SHA512_OUT];
    r.copy_from_slice(&out);
    r
}

/// PBKDF2-HMAC-SHA512 (RFC 8018), producing `dk_len` bytes.
///
/// `iterations` is clamped to at least 1, matching the practical requirement of
/// `PKCS5_PBKDF2_HMAC` (which returns failure for `iter < 1`).
pub fn pbkdf2_hmac_sha512(password: &[u8], salt: &[u8], iterations: u32, dk_len: usize) -> Vec<u8> {
    let iterations = iterations.max(1);
    let mut out = Vec::with_capacity(dk_len);
    let mut block_index: u32 = 1;

    while out.len() < dk_len {
        // INT(i) as a big-endian 4-byte suffix.
        let mut salt_block = Vec::with_capacity(salt.len() + 4);
        salt_block.extend_from_slice(salt);
        salt_block.extend_from_slice(&block_index.to_be_bytes());

        let mut u = hmac_sha512(password, &salt_block);
        let mut t = u;

        for _ in 1..iterations {
            u = hmac_sha512(password, &u);
            for j in 0..SHA512_OUT {
                t[j] ^= u[j];
            }
        }

        out.extend_from_slice(&t);
        block_index = block_index.wrapping_add(1);
    }

    out.truncate(dk_len);
    out
}
