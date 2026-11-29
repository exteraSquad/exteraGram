//! AES block-cipher modes used by the Telegram client, reimplemented on top of
//! RustCrypto's `aes` primitives.
//!
//! These reproduce, byte-for-byte, the semantics of the OpenSSL calls in the
//! original `TMessagesProj/jni/jni.c`:
//!
//!   * `AES_ige_encrypt` with a 32-byte key (AES-256) and a 32-byte IV
//!     (`iv = iv1 || iv2`).
//!   * `AES_ctr128_encrypt` (standard 128-bit big-endian counter).
//!   * The "seekable" CTR used by `aesCtrDecryptionByteArray`, where the low 32
//!     bits of the IV encode the absolute 16-byte block index of the file offset.
//!   * `AES_cbc_encrypt` over whole 16-byte blocks (a trailing partial block is
//!     left untouched, matching the low-level OpenSSL routine).

use aes::cipher::generic_array::GenericArray;
use aes::cipher::{BlockDecrypt, BlockEncrypt, KeyInit};
use aes::Aes256;

/// Error returned when inputs violate the preconditions of the C originals.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum AesModeError {
    /// AES-256 requires a 32-byte key.
    BadKeyLength,
    /// IGE requires a 32-byte IV (`iv1 || iv2`).
    BadIgeIvLength,
    /// CTR requires a 16-byte IV/counter.
    BadCtrIvLength,
    /// CBC requires a 16-byte IV.
    BadCbcIvLength,
    /// IGE operates on a whole number of 16-byte blocks.
    BadBlockLength,
}

impl core::fmt::Display for AesModeError {
    fn fmt(&self, f: &mut core::fmt::Formatter<'_>) -> core::fmt::Result {
        let s = match self {
            AesModeError::BadKeyLength => "AES-256 key must be 32 bytes",
            AesModeError::BadIgeIvLength => "AES-IGE IV must be 32 bytes",
            AesModeError::BadCtrIvLength => "AES-CTR IV must be 16 bytes",
            AesModeError::BadCbcIvLength => "AES-CBC IV must be 16 bytes",
            AesModeError::BadBlockLength => "data length must be a multiple of 16 bytes",
        };
        f.write_str(s)
    }
}

impl std::error::Error for AesModeError {}

#[inline]
fn new_cipher(key: &[u8]) -> Result<Aes256, AesModeError> {
    if key.len() != 32 {
        return Err(AesModeError::BadKeyLength);
    }
    Ok(Aes256::new_from_slice(key).expect("32-byte key is valid for AES-256"))
}

#[inline]
fn encrypt_block(cipher: &Aes256, block: &mut [u8; 16]) {
    let mut g = GenericArray::clone_from_slice(block);
    cipher.encrypt_block(&mut g);
    block.copy_from_slice(&g);
}

#[inline]
fn decrypt_block(cipher: &Aes256, block: &mut [u8; 16]) {
    let mut g = GenericArray::clone_from_slice(block);
    cipher.decrypt_block(&mut g);
    block.copy_from_slice(&g);
}

/// AES-IGE encryption, matching `AES_ige_encrypt(..., AES_ENCRYPT)`.
///
/// `iv` is 32 bytes: the first half seeds `c_{-1}`, the second half `m_{-1}`.
pub fn ige_encrypt(key: &[u8], iv: &[u8], data: &mut [u8]) -> Result<(), AesModeError> {
    let cipher = new_cipher(key)?;
    if iv.len() != 32 {
        return Err(AesModeError::BadIgeIvLength);
    }
    if data.len() % 16 != 0 {
        return Err(AesModeError::BadBlockLength);
    }

    let mut c_prev = [0u8; 16];
    c_prev.copy_from_slice(&iv[0..16]);
    let mut m_prev = [0u8; 16];
    m_prev.copy_from_slice(&iv[16..32]);

    for chunk in data.chunks_exact_mut(16) {
        let mut m = [0u8; 16];
        m.copy_from_slice(chunk);

        let mut x = [0u8; 16];
        for i in 0..16 {
            x[i] = m[i] ^ c_prev[i];
        }
        encrypt_block(&cipher, &mut x);

        let mut c = [0u8; 16];
        for i in 0..16 {
            c[i] = x[i] ^ m_prev[i];
        }
        chunk.copy_from_slice(&c);

        c_prev = c;
        m_prev = m;
    }
    Ok(())
}

/// AES-IGE decryption, matching `AES_ige_encrypt(..., AES_DECRYPT)`.
pub fn ige_decrypt(key: &[u8], iv: &[u8], data: &mut [u8]) -> Result<(), AesModeError> {
    let cipher = new_cipher(key)?;
    if iv.len() != 32 {
        return Err(AesModeError::BadIgeIvLength);
    }
    if data.len() % 16 != 0 {
        return Err(AesModeError::BadBlockLength);
    }

    let mut c_prev = [0u8; 16];
    c_prev.copy_from_slice(&iv[0..16]);
    let mut m_prev = [0u8; 16];
    m_prev.copy_from_slice(&iv[16..32]);

    for chunk in data.chunks_exact_mut(16) {
        let mut c = [0u8; 16];
        c.copy_from_slice(chunk);

        let mut x = [0u8; 16];
        for i in 0..16 {
            x[i] = c[i] ^ m_prev[i];
        }
        decrypt_block(&cipher, &mut x);

        let mut m = [0u8; 16];
        for i in 0..16 {
            m[i] = x[i] ^ c_prev[i];
        }
        chunk.copy_from_slice(&m);

        c_prev = c;
        m_prev = m;
    }
    Ok(())
}

#[inline]
fn increment_be128(counter: &mut [u8; 16]) {
    for i in (0..16).rev() {
        counter[i] = counter[i].wrapping_add(1);
        if counter[i] != 0 {
            break;
        }
    }
}

/// Standard AES-256-CTR with a 128-bit big-endian counter, matching
/// `AES_ctr128_encrypt` when invoked with `num = 0` and a zeroed `count`.
pub fn ctr128(key: &[u8], iv: &[u8], data: &mut [u8]) -> Result<(), AesModeError> {
    let cipher = new_cipher(key)?;
    if iv.len() != 16 {
        return Err(AesModeError::BadCtrIvLength);
    }

    let mut counter = [0u8; 16];
    counter.copy_from_slice(iv);

    let mut keystream = [0u8; 16];
    let mut pos = 16usize; // force generation before the first byte
    for byte in data.iter_mut() {
        if pos == 16 {
            keystream = counter;
            encrypt_block(&cipher, &mut keystream);
            increment_be128(&mut counter);
            pos = 0;
        }
        *byte ^= keystream[pos];
        pos += 1;
    }
    Ok(())
}

/// "Seekable" CTR used by `aesCtrDecryptionByteArray`.
///
/// The keystream byte for absolute file position `p` is
/// `AES_ECB(iv[0..12] || BE32(p / 16))[p % 16]`. `data` covers absolute
/// positions `file_offset .. file_offset + data.len()`.
pub fn ctr_seek(
    key: &[u8],
    iv: &[u8],
    file_offset: u64,
    data: &mut [u8],
) -> Result<(), AesModeError> {
    let cipher = new_cipher(key)?;
    if iv.len() != 16 {
        return Err(AesModeError::BadCtrIvLength);
    }

    let mut abs = file_offset;
    let mut i = 0usize;
    while i < data.len() {
        let block_index = (abs / 16) as u32;
        let within = (abs % 16) as usize;

        let mut counter = [0u8; 16];
        counter[0..12].copy_from_slice(&iv[0..12]);
        counter[12..16].copy_from_slice(&block_index.to_be_bytes());
        encrypt_block(&cipher, &mut counter);

        let take = core::cmp::min(16 - within, data.len() - i);
        for k in 0..take {
            data[i + k] ^= counter[within + k];
        }
        i += take;
        abs += take as u64;
    }
    Ok(())
}

/// AES-256-CBC encryption over whole 16-byte blocks.
pub fn cbc_encrypt(key: &[u8], iv: &[u8], data: &mut [u8]) -> Result<(), AesModeError> {
    let cipher = new_cipher(key)?;
    if iv.len() != 16 {
        return Err(AesModeError::BadCbcIvLength);
    }

    let mut prev = [0u8; 16];
    prev.copy_from_slice(iv);

    for chunk in data.chunks_exact_mut(16) {
        let mut block = [0u8; 16];
        block.copy_from_slice(chunk);
        for i in 0..16 {
            block[i] ^= prev[i];
        }
        encrypt_block(&cipher, &mut block);
        chunk.copy_from_slice(&block);
        prev = block;
    }
    Ok(())
}

/// AES-256-CBC decryption over whole 16-byte blocks.
pub fn cbc_decrypt(key: &[u8], iv: &[u8], data: &mut [u8]) -> Result<(), AesModeError> {
    let cipher = new_cipher(key)?;
    if iv.len() != 16 {
        return Err(AesModeError::BadCbcIvLength);
    }

    let mut prev = [0u8; 16];
    prev.copy_from_slice(iv);

    for chunk in data.chunks_exact_mut(16) {
        let mut ciphertext = [0u8; 16];
        ciphertext.copy_from_slice(chunk);

        let mut plain = ciphertext;
        decrypt_block(&cipher, &mut plain);
        for i in 0..16 {
            plain[i] ^= prev[i];
        }
        chunk.copy_from_slice(&plain);
        prev = ciphertext;
    }
    Ok(())
}
