# Secura Security Policy & Cryptographic Specification 🛡️

## 🔐 Zero-Knowledge & Zero-Server Philosophy
Secura v3.0 operates **100% locally** inside the user's browser sandbox (`web/`) and private Android app storage (`android/`). There are no cloud backends, no user accounts, no analytics SDKs, and **no `INTERNET` permission** in the Android manifest.

---

## 🛠️ Cryptographic Standards

| Layer | Web PWA (`web/src/crypto/`) | Native Android (`android/.../crypto/`) |
| :--- | :--- | :--- |
| **Container Encryption** | AES-256-GCM (Web Crypto API `SubtleCrypto`) | `AES/GCM/NoPadding` (256-bit, 128-bit tag) |
| **Container KDF** | PBKDF2-HMAC-SHA256 (`310,000` iterations) | `PBKDF2WithHmacSHA256` (`310,000` iterations) |
| **PIN Verifier KDF** | Salted PBKDF2-HMAC-SHA256 (`150,000` iters) + constant-time compare | Salted `PBKDF2WithHmacSHA256` (`150,000` iters) + `MessageDigest.isEqual` |
| **Local Workspace Sealing** | Non-extractable `CryptoKey` in RAM + AES-GCM records in IndexedDB | Android Keystore (`AndroidKeyStore`) + `SECK` 256 KiB chunked `.secv` files + encrypted `vault_idx_*.enc` index in `filesDir` |
| **CSPRNG** | `crypto.getRandomValues` | `java.security.SecureRandom` |

---

## 📦 `.secura` v2 Binary Container Specification

Both Web and Android read and write identical `.secura` v2 files:

```text
[0..3]    Magic: "SEC2" (0x53 0x45 0x43 0x32)
[4]       Version: 2 (uint8)
[5]       KDF ID: 1 = PBKDF2-HMAC-SHA256 (uint8)
[6]       Cipher ID: 1 = AES-256-GCM-Chunked (uint8)
[7]       Flags: 0x01 = Encrypted JSON metadata present (uint8)
[8..11]   Iterations: uint32 big-endian (default 310000)
[12..15]  Chunk Plaintext Size: uint32 big-endian (default 262144 = 256 KiB)
[16..31]  Salt: 16 random bytes
[32..43]  Base Nonce: 12 random bytes
--- Fixed Prefix: 44 bytes ---
[44..47]  Encrypted Metadata Length (uint32 BE)
[48..]    AES-256-GCM encrypted UTF-8 JSON metadata (name, mime, kind, size, createdAt, noteTitle)
          Nonce = BaseNonce XOR uint32BE(0); AAD = Prefix(44B) || uint32BE(0) || 0x01
[..]      Payload Chunks i = 1..N:
            - cipherLen (uint32 BE)
            - isFinal (uint8: 0x00 or 0x01)
            - AES-256-GCM(key, BaseNonce XOR uint32BE(i), plainChunk, AAD = Prefix || uint32BE(i) || isFinal)
```

### Security Properties of `.secura` v2
1. **No Plaintext Filename Leakage:** Renaming a `.secura` file to `backup.bin` preserves its original name, MIME type, and media/note kind securely inside the authenticated header.
2. **Anti-Truncation & Anti-Reordering:** Binding `chunkIndex` and `isFinal` inside GCM Additional Authenticated Data (AAD) guarantees any dropped, duplicated, or reordered chunk triggers immediate authentication failure.
3. **Bounded Streaming Memory:** Large videos and archives encrypt/decrypt in `256 KiB` chunks rather than loading multi-gigabyte buffers at once.
4. **Legacy v1 Compatibility:** Containers matching `[16B Salt][12B IV][Ciphertext]` (`100,000` PBKDF2 iterations) decrypt automatically.

---

## 🎭 Dual-Key Plausible Deniability & Anti-Forensics

- **Independent Real & Decoy Namespaces:** Entering `[Real PIN]=` derives the Real Workspace Key (`realSalt`); entering `[Decoy PIN]=` derives an independent Decoy Workspace Key (`decoySalt`) backed by realistic harmless notes. Neither vault exposes the existence of the other.
- **Silent Panic Wipe:** Entering `[Panic PIN]=` shreds all local vault files, triggers, and logs, then resets the calculator display to `0`.
- **Android Hardware Defenses:**
  - `FLAG_SECURE` blocks screenshots, screen recording, and Android task-switcher previews whenever the Vault is open.
  - Backgrounding (`ON_STOP`) or shaking/flipping the phone face-down immediately scrubs in-memory state and reverts to the Calculator.
  - Automatic clipboard clearing removes copied secrets after the configured timeout (`45s` default).
  - Optional CameraX front-camera intruder capture stores encrypted snapshots inside the Real Vault after 3 failed numeric PIN attempts.
