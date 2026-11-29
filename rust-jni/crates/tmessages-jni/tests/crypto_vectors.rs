//! Known-answer tests for the crypto primitives.
//!
//! CTR, CBC and PBKDF2 vectors were produced with OpenSSL 3.5.x as an
//! independent oracle. The IGE vector was produced by `tools/ige_oracle.pl`,
//! which implements IGE step-by-step on top of OpenSSL's AES-256-ECB block
//! primitive (OpenSSL has no IGE mode).

use tmessages::crypto::pbkdf2_hmac_sha512;
use tmessages::{cbc_decrypt, cbc_encrypt, ctr128, ctr_seek, ige_decrypt, ige_encrypt};

const KEY: &str = "000102030405060708090a0b0c0d0e0f101112131415161718191a1b1c1d1e1f";
const IV16: &str = "000102030405060708090a0b0c0d0e0f";
const IV32: &str = "000102030405060708090a0b0c0d0e0ff0e0d0c0b0a090807060504030201000";
const PT: &str = "00112233445566778899aabbccddeeff00112233445566778899aabbccddeeff00112233445566778899aabbccddeeff";

fn h(s: &str) -> Vec<u8> {
    hex::decode(s).unwrap()
}

#[test]
fn ctr_matches_openssl() {
    let key = h(KEY);
    let iv = h(IV16);
    let mut buf = h(PT);
    ctr128(&key, &iv, &mut buf).unwrap();
    assert_eq!(
        hex::encode(&buf),
        "5a7f26644cae17e178b7ff86ce1e486d60e232e687d03e2add8f51eabe38ce301c7455687e90aad33378a11e29cc296d"
    );
}

#[test]
fn cbc_encrypt_matches_openssl() {
    let key = h(KEY);
    let iv = h(IV16);
    let mut buf = h(PT);
    cbc_encrypt(&key, &iv, &mut buf).unwrap();
    assert_eq!(
        hex::encode(&buf),
        "78e16b06817a4453abef8a235fa9fa516aea1e8929f1a7a7eeb3450822e766f88859315bf05f5f9bea6b34ed0e65ef6a"
    );
}

#[test]
fn cbc_decrypt_roundtrips_openssl_ciphertext() {
    let key = h(KEY);
    let iv = h(IV16);
    let mut buf = h("78e16b06817a4453abef8a235fa9fa516aea1e8929f1a7a7eeb3450822e766f88859315bf05f5f9bea6b34ed0e65ef6a");
    cbc_decrypt(&key, &iv, &mut buf).unwrap();
    assert_eq!(hex::encode(&buf), PT);
}

#[test]
fn ige_matches_independent_oracle() {
    let key = h(KEY);
    let iv = h(IV32);
    let mut buf = h(PT);
    ige_encrypt(&key, &iv, &mut buf).unwrap();
    let expected =
        "8801bbc631dad4d3db8fda636f89ea51e72561029d2ad12648f84402895a7afa5652aa144a3f2e4d2acda4a58b3ba965";
    assert_eq!(hex::encode(&buf), expected);

    // And decrypting the oracle ciphertext recovers the plaintext.
    let mut back = h(expected);
    ige_decrypt(&key, &iv, &mut back).unwrap();
    assert_eq!(hex::encode(&back), PT);
}

#[test]
fn ige_roundtrip_various_lengths() {
    let key = h(KEY);
    let iv = h(IV32);
    for blocks in 1..=8usize {
        let mut data: Vec<u8> = (0..blocks * 16).map(|i| (i * 7 + 3) as u8).collect();
        let orig = data.clone();
        ige_encrypt(&key, &iv, &mut data).unwrap();
        assert_ne!(data, orig, "ciphertext should differ");
        ige_decrypt(&key, &iv, &mut data).unwrap();
        assert_eq!(data, orig, "roundtrip must recover plaintext");
    }
}

#[test]
fn ige_rejects_non_block_length() {
    let key = h(KEY);
    let iv = h(IV32);
    let mut data = vec![0u8; 20];
    assert!(ige_encrypt(&key, &iv, &mut data).is_err());
}

#[test]
fn seekable_ctr_agrees_with_standard_ctr() {
    // `aesCtrDecryptionByteArray` overwrites the low 4 bytes of the IV with the
    // absolute 16-byte block index (see the C: ivBuff[12..16] = BE32(o)). It is
    // therefore equivalent to standard 128-bit CTR only when the IV's low 32
    // bits are zero, so that incrementing never carries into byte 11. This test
    // uses such an IV and checks that seeking to any offset reproduces the
    // corresponding tail of the standard CTR stream.
    let key = h(KEY);
    let iv = h("000102030405060708090a0b00000000");
    let pt = h(PT);

    let mut ct = pt.clone();
    ctr128(&key, &iv, &mut ct).unwrap();

    for offset in [0usize, 1, 5, 16, 20, 31, 32, 47] {
        let mut part = ct[offset..].to_vec();
        ctr_seek(&key, &iv, offset as u64, &mut part).unwrap();
        assert_eq!(part, pt[offset..], "offset {offset} mismatch");
    }
}

#[test]
fn pbkdf2_hmac_sha512_matches_openssl() {
    // password="password", salt="NaCl", iterations=80000, dkLen=64 (OpenSSL kdf).
    let out = pbkdf2_hmac_sha512(b"password", b"NaCl", 80_000, 64);
    assert_eq!(
        hex::encode(&out),
        "3e3a45fe5c08f2dde35447d357c72a62577dc23cc911f9d35cefa9aad54afc8f6ecafb5eec27d03070ec4809c7089704c9322712577222b78feb7383b826cc4f"
    );
}

#[test]
fn pbkdf2_short_derivation() {
    // First 32 bytes must be a prefix of a 64-byte derivation.
    let long = pbkdf2_hmac_sha512(b"pw", b"salt", 1000, 64);
    let short = pbkdf2_hmac_sha512(b"pw", b"salt", 1000, 32);
    assert_eq!(&long[..32], &short[..]);
}
