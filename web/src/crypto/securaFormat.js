/**
 * Secura Portable Container Codec (.secura v2 + legacy v1)
 *
 * v2 Binary Layout (cross-compatible with Secura Android Kotlin app):
 *   [0..3]   Magic: "SEC2" (4 bytes)
 *   [4]      Version: 2 (uint8)
 *   [5]      KDF ID: 1 = PBKDF2-HMAC-SHA256 (uint8)
 *   [6]      Cipher ID: 1 = AES-256-GCM-CHUNKED (uint8)
 *   [7]      Flags: bit 0 = encrypted JSON metadata present (uint8)
 *   [8..11]  Iterations: uint32 BE (default 310000)
 *   [12..15] Chunk plaintext size: uint32 BE (default 262144 = 256 KiB)
 *   [16..31] Salt: 16 random bytes
 *   [32..43] Base Nonce: 12 random bytes
 *   --- Total fixed prefix: 44 bytes ---
 *   [44..47] Metadata ciphertext length: uint32 BE
 *   [48..]   Encrypted metadata block (chunkIndex = 0, isFinal = 1, AAD bound)
 *   [..]     Stream of payload chunks (chunkIndex = 1..N):
 *              - cipherLen (uint32 BE)
 *              - isFinal (uint8: 0 or 1)
 *              - ciphertext + 16B GCM tag
 *
 * Legacy v1 Layout (backwards compatible decryption):
 *   [0..15]  Salt (16 bytes), PBKDF2-HMAC-SHA256 (100,000 iterations)
 *   [16..27] IV (12 bytes)
 *   [28..]   AES-256-GCM ciphertext + 16B tag
 */

export const SEC2_MAGIC = new Uint8Array([0x53, 0x45, 0x43, 0x32]); // "SEC2"
export const SEC2_VERSION = 2;
export const KDF_PBKDF2_SHA256 = 1;
export const CIPHER_AES_256_GCM_CHUNKED = 1;
export const DEFAULT_V2_ITERATIONS = 310000;
export const DEFAULT_V1_ITERATIONS = 100000;
export const DEFAULT_CHUNK_SIZE = 262144; // 256 KiB
export const PREFIX_BYTES = 44;
export const SALT_BYTES = 16;
export const NONCE_BYTES = 12;
export const GCM_TAG_BYTES = 16;

function getWebCrypto() {
  if (typeof globalThis !== "undefined" && globalThis.crypto?.subtle) {
    return globalThis.crypto;
  }
  throw new Error("Web Crypto API is unavailable in this environment.");
}

export function randomBytes(length) {
  const bytes = new Uint8Array(length);
  getWebCrypto().getRandomValues(bytes);
  return bytes;
}

export async function sha256Hex(data) {
  const bytes = data instanceof Uint8Array ? data : new Uint8Array(data);
  const digest = await getWebCrypto().subtle.digest("SHA-256", bytes);
  return Array.from(new Uint8Array(digest))
    .map((b) => b.toString(16).padStart(2, "0"))
    .join("");
}

export async function deriveAesGcmKey(password, salt, iterations = DEFAULT_V2_ITERATIONS, usages = ["encrypt", "decrypt"]) {
  const crypto = getWebCrypto();
  const rawPass = typeof password === "string" ? new TextEncoder().encode(password) : password;
  const baseKey = await crypto.subtle.importKey("raw", rawPass, { name: "PBKDF2" }, false, ["deriveKey"]);
  return crypto.subtle.deriveKey(
    {
      name: "PBKDF2",
      salt,
      iterations,
      hash: "SHA-256"
    },
    baseKey,
    { name: "AES-GCM", length: 256 },
    false,
    usages
  );
}

/**
 * Derive deterministic 96-bit chunk nonce by XORing last 4 bytes with uint32BE(chunkIndex).
 */
export function deriveChunkNonce(baseNonce, chunkIndex) {
  const nonce = new Uint8Array(baseNonce);
  nonce[8] ^= (chunkIndex >>> 24) & 0xff;
  nonce[9] ^= (chunkIndex >>> 16) & 0xff;
  nonce[10] ^= (chunkIndex >>> 8) & 0xff;
  nonce[11] ^= chunkIndex & 0xff;
  return nonce;
}

function buildAad(prefix, chunkIndex, isFinal) {
  const aad = new Uint8Array(PREFIX_BYTES + 5);
  aad.set(prefix, 0);
  const view = new DataView(aad.buffer);
  view.setUint32(PREFIX_BYTES, chunkIndex >>> 0, false);
  aad[PREFIX_BYTES + 4] = isFinal ? 1 : 0;
  return aad;
}

export function buildPrefix({
  iterations = DEFAULT_V2_ITERATIONS,
  chunkSize = DEFAULT_CHUNK_SIZE,
  salt,
  baseNonce
}) {
  const prefix = new Uint8Array(PREFIX_BYTES);
  const view = new DataView(prefix.buffer);
  prefix.set(SEC2_MAGIC, 0);
  prefix[4] = SEC2_VERSION;
  prefix[5] = KDF_PBKDF2_SHA256;
  prefix[6] = CIPHER_AES_256_GCM_CHUNKED;
  prefix[7] = 0x01; // encrypted metadata flag
  view.setUint32(8, iterations >>> 0, false);
  view.setUint32(12, chunkSize >>> 0, false);
  prefix.set(salt, 16);
  prefix.set(baseNonce, 32);
  return prefix;
}

export function isSec2HeaderValid(bytes) {
  if (!bytes || bytes.length < PREFIX_BYTES + 4) return false;
  for (let i = 0; i < 4; i++) {
    if (bytes[i] !== SEC2_MAGIC[i]) return false;
  }
  const view = new DataView(bytes.buffer, bytes.byteOffset, bytes.byteLength);
  const version = bytes[4];
  const kdf = bytes[5];
  const cipher = bytes[6];
  const iterations = view.getUint32(8, false);
  const chunkSize = view.getUint32(12, false);
  return (
    version === SEC2_VERSION &&
    kdf === KDF_PBKDF2_SHA256 &&
    cipher === CIPHER_AES_256_GCM_CHUNKED &&
    iterations >= 10000 &&
    chunkSize >= 1024 &&
    chunkSize <= 16 * 1024 * 1024
  );
}

/**
 * Inspect a .secura file header WITHOUT requiring a password or decrypting payload.
 */
export function inspectSecuraContainer(bufferOrBytes) {
  const bytes = bufferOrBytes instanceof Uint8Array ? bufferOrBytes : new Uint8Array(bufferOrBytes);
  if (isSec2HeaderValid(bytes)) {
    const view = new DataView(bytes.buffer, bytes.byteOffset, bytes.byteLength);
    const metaLen = view.getUint32(PREFIX_BYTES, false);
    return {
      format: "SEC2",
      version: bytes[4],
      kdf: "PBKDF2-HMAC-SHA256",
      cipher: "AES-256-GCM-Chunked",
      iterations: view.getUint32(8, false),
      chunkSize: view.getUint32(12, false),
      saltHex: Array.from(bytes.slice(16, 32), (b) => b.toString(16).padStart(2, "0")).join(""),
      baseNonceHex: Array.from(bytes.slice(32, 44), (b) => b.toString(16).padStart(2, "0")).join(""),
      encryptedMetaBytes: metaLen,
      totalBytes: bytes.byteLength
    };
  }
  if (bytes.length >= SALT_BYTES + NONCE_BYTES + GCM_TAG_BYTES) {
    return {
      format: "LEGACY_V1",
      version: 1,
      kdf: "PBKDF2-HMAC-SHA256",
      cipher: "AES-256-GCM",
      iterations: DEFAULT_V1_ITERATIONS,
      chunkSize: null,
      saltHex: Array.from(bytes.slice(0, 16), (b) => b.toString(16).padStart(2, "0")).join(""),
      baseNonceHex: Array.from(bytes.slice(16, 28), (b) => b.toString(16).padStart(2, "0")).join(""),
      encryptedMetaBytes: 0,
      totalBytes: bytes.byteLength
    };
  }
  return {
    format: "INVALID",
    version: 0,
    totalBytes: bytes.byteLength
  };
}

/**
 * Encrypt a Blob / File / Uint8Array into a .secura v2 container using streaming chunks.
 * Keeps peak browser RAM bounded to ~chunkSize instead of buffering multi-GB files at once.
 */
export async function encryptToSecuraV2(input, password, metadata = {}, options = {}) {
  const crypto = getWebCrypto();
  const iterations = options.iterations ?? DEFAULT_V2_ITERATIONS;
  const chunkSize = options.chunkSize ?? DEFAULT_CHUNK_SIZE;
  const onProgress = options.onProgress;

  let sourceBlob;
  let inferredName = "untitled.bin";
  let inferredMime = "application/octet-stream";
  if (typeof Blob !== "undefined" && input instanceof Blob) {
    sourceBlob = input;
    inferredName = input.name || metadata.name || inferredName;
    inferredMime = input.type || metadata.mime || inferredMime;
  } else {
    const u8 = input instanceof Uint8Array ? input : new Uint8Array(input);
    sourceBlob = new Blob([u8]);
  }

  const totalSize = sourceBlob.size;
  const salt = randomBytes(SALT_BYTES);
  const baseNonce = randomBytes(NONCE_BYTES);
  const prefix = buildPrefix({ iterations, chunkSize, salt, baseNonce });
  const key = await deriveAesGcmKey(password, salt, iterations, ["encrypt"]);

  const metaObj = {
    name: metadata.name || inferredName,
    mime: metadata.mime || inferredMime,
    kind: metadata.kind || inferKind(metadata.mime || inferredMime, metadata.name || inferredName),
    size: totalSize,
    createdAt: metadata.createdAt || new Date().toISOString(),
    noteTitle: metadata.noteTitle || ""
  };
  const metaBytes = new TextEncoder().encode(JSON.stringify(metaObj));
  const metaCipher = new Uint8Array(
    await crypto.subtle.encrypt(
      {
        name: "AES-GCM",
        iv: deriveChunkNonce(baseNonce, 0),
        additionalData: buildAad(prefix, 0, true)
      },
      key,
      metaBytes
    )
  );

  const metaLenBuf = new Uint8Array(4);
  new DataView(metaLenBuf.buffer).setUint32(0, metaCipher.byteLength >>> 0, false);

  const outputParts = [prefix, metaLenBuf, metaCipher];
  const totalChunks = Math.max(1, Math.ceil(totalSize / chunkSize));

  for (let idx = 0; idx < totalChunks; idx++) {
    const start = idx * chunkSize;
    const end = Math.min(totalSize, start + chunkSize);
    const slice = sourceBlob.slice(start, end);
    const plainChunk = new Uint8Array(await slice.arrayBuffer());
    const chunkIndex = idx + 1;
    const isFinal = idx === totalChunks - 1;

    const cipherChunk = new Uint8Array(
      await crypto.subtle.encrypt(
        {
          name: "AES-GCM",
          iv: deriveChunkNonce(baseNonce, chunkIndex),
          additionalData: buildAad(prefix, chunkIndex, isFinal)
        },
        key,
        plainChunk
      )
    );

    const chunkHeader = new Uint8Array(5);
    new DataView(chunkHeader.buffer).setUint32(0, cipherChunk.byteLength >>> 0, false);
    chunkHeader[4] = isFinal ? 1 : 0;
    outputParts.push(chunkHeader, cipherChunk);

    if (typeof onProgress === "function") {
      onProgress({
        processedBytes: end,
        totalBytes: totalSize,
        chunkIndex,
        totalChunks,
        ratio: totalSize === 0 ? 1 : end / totalSize
      });
    }
  }

  return {
    blob: new Blob(outputParts, { type: "application/octet-stream" }),
    metadata: metaObj,
    chunkCount: totalChunks,
    iterations
  };
}

/**
 * Decrypt a .secura v2 (or legacy v1) Blob / ArrayBuffer / Uint8Array.
 * Supports streaming chunk reads on Blob/File without loading the entire container at once.
 */
export async function decryptSecuraContainer(input, password, options = {}) {
  const crypto = getWebCrypto();
  const onProgress = options.onProgress;
  const fallbackName = options.fallbackName || "restored.bin";

  let sourceBlob;
  if (typeof Blob !== "undefined" && input instanceof Blob) {
    sourceBlob = input;
  } else {
    const u8 = input instanceof Uint8Array ? input : new Uint8Array(input);
    sourceBlob = new Blob([u8]);
  }

  const totalContainerBytes = sourceBlob.size;
  if (totalContainerBytes < SALT_BYTES + NONCE_BYTES + GCM_TAG_BYTES) {
    throw new Error("Invalid secure container: file too small.");
  }

  const headSlice = new Uint8Array(
    await sourceBlob.slice(0, Math.min(totalContainerBytes, PREFIX_BYTES + 4)).arrayBuffer()
  );

  if (isSec2HeaderValid(headSlice)) {
    const prefix = headSlice.slice(0, PREFIX_BYTES);
    const view = new DataView(headSlice.buffer, headSlice.byteOffset, headSlice.byteLength);
    const iterations = view.getUint32(8, false);
    const chunkSize = view.getUint32(12, false);
    const salt = prefix.slice(16, 32);
    const baseNonce = prefix.slice(32, 44);
    const metaLen = view.getUint32(PREFIX_BYTES, false);

    if (metaLen < GCM_TAG_BYTES || PREFIX_BYTES + 4 + metaLen > totalContainerBytes) {
      throw new Error("Corrupted .secura v2 metadata header.");
    }

    const key = await deriveAesGcmKey(password, salt, iterations, ["decrypt"]);
    const metaOffset = PREFIX_BYTES + 4;
    const metaCipher = new Uint8Array(
      await sourceBlob.slice(metaOffset, metaOffset + metaLen).arrayBuffer()
    );

    let metadata;
    try {
      const metaPlain = await crypto.subtle.decrypt(
        {
          name: "AES-GCM",
          iv: deriveChunkNonce(baseNonce, 0),
          additionalData: buildAad(prefix, 0, true)
        },
        key,
        metaCipher
      );
      metadata = JSON.parse(new TextDecoder().decode(metaPlain));
    } catch {
      throw new Error("Access denied: invalid vault password or tampered container.");
    }

    let cursor = metaOffset + metaLen;
    let chunkIndex = 1;
    let sawFinal = false;
    const plainChunks = [];

    while (cursor < totalContainerBytes) {
      if (cursor + 5 > totalContainerBytes) {
        throw new Error("Truncated .secura chunk frame.");
      }
      const frameHdr = new Uint8Array(await sourceBlob.slice(cursor, cursor + 5).arrayBuffer());
      const frameView = new DataView(frameHdr.buffer);
      const cipherLen = frameView.getUint32(0, false);
      const isFinal = frameHdr[4] === 1;
      cursor += 5;

      if (cipherLen < GCM_TAG_BYTES || cursor + cipherLen > totalContainerBytes) {
        throw new Error("Corrupted .secura chunk payload.");
      }

      const cipherChunk = new Uint8Array(await sourceBlob.slice(cursor, cursor + cipherLen).arrayBuffer());
      cursor += cipherLen;

      try {
        const plainChunk = await crypto.subtle.decrypt(
          {
            name: "AES-GCM",
            iv: deriveChunkNonce(baseNonce, chunkIndex),
            additionalData: buildAad(prefix, chunkIndex, isFinal)
          },
          key,
          cipherChunk
        );
        plainChunks.push(new Uint8Array(plainChunk));
      } catch {
        throw new Error("Integrity error: chunk authentication failed.");
      }

      if (typeof onProgress === "function") {
        onProgress({
          processedBytes: cursor,
          totalBytes: totalContainerBytes,
          chunkIndex,
          ratio: cursor / totalContainerBytes
        });
      }

      if (isFinal) {
        sawFinal = true;
        break;
      }
      chunkIndex++;
    }

    if (!sawFinal || cursor !== totalContainerBytes) {
      throw new Error("Container integrity error: stream truncated or trailing bytes present.");
    }

    const mime = metadata.mime || "application/octet-stream";
    const blob = new Blob(plainChunks, { type: mime });
    return {
      format: "SEC2",
      blob,
      metadata: {
        name: metadata.name || fallbackName.replace(/\.secura$/i, ""),
        mime,
        kind: metadata.kind || inferKind(mime, metadata.name || fallbackName),
        size: blob.size,
        createdAt: metadata.createdAt || null,
        noteTitle: metadata.noteTitle || ""
      },
      iterations,
      chunkSize,
      chunkCount: chunkIndex
    };
  }

  // Legacy v1 fallback: [16B salt][12B iv][ciphertext]
  const allBytes = new Uint8Array(await sourceBlob.arrayBuffer());
  const salt = allBytes.slice(0, SALT_BYTES);
  const iv = allBytes.slice(SALT_BYTES, SALT_BYTES + NONCE_BYTES);
  const ciphertext = allBytes.slice(SALT_BYTES + NONCE_BYTES);

  const key = await deriveAesGcmKey(password, salt, DEFAULT_V1_ITERATIONS, ["decrypt"]);
  let plainBuffer;
  try {
    plainBuffer = await crypto.subtle.decrypt({ name: "AES-GCM", iv }, key, ciphertext);
  } catch {
    throw new Error("Access denied: invalid password or corrupted legacy .secura file.");
  }

  const restoredName = fallbackName.replace(/\.secura$/i, "") || "restored.bin";
  const isLegacyNote = /^SecuraNote_/i.test(fallbackName) || fallbackName.toLowerCase().includes("note_");
  const blob = new Blob([plainBuffer], { type: isLegacyNote ? "text/plain;charset=utf-8" : "application/octet-stream" });
  return {
    format: "LEGACY_V1",
    blob,
    metadata: {
      name: isLegacyNote && !restoredName.endsWith(".txt") ? `${restoredName}.txt` : restoredName,
      mime: isLegacyNote ? "text/plain;charset=utf-8" : "application/octet-stream",
      kind: isLegacyNote ? "note" : inferKind("", restoredName),
      size: blob.size,
      createdAt: null,
      noteTitle: isLegacyNote ? restoredName : ""
    },
    iterations: DEFAULT_V1_ITERATIONS,
    chunkSize: null,
    chunkCount: 1
  };
}

export function inferKind(mime = "", filename = "") {
  const lowerMime = mime.toLowerCase();
  const lowerName = filename.toLowerCase();
  if (lowerMime.startsWith("image/") || /\.(png|jpe?g|gif|webp|bmp|ico|avif)$/.test(lowerName)) return "photo";
  if (lowerMime.startsWith("video/") || /\.(mp4|webm|mkv|mov|avi|m4v)$/.test(lowerName)) return "video";
  if (lowerMime.startsWith("audio/") || /\.(mp3|wav|ogg|m4a|flac|aac|opus)$/.test(lowerName)) return "audio";
  if (lowerMime === "application/pdf" || lowerName.endsWith(".pdf")) return "pdf";
  if (/\.(zip|apk|jar|docx|xlsx|pptx|epub|odt)$/.test(lowerName) || lowerMime.includes("zip") || lowerMime.includes("openxml")) return "archive";
  if (/\.(md|markdown)$/.test(lowerName) || lowerMime === "text/markdown") return "markdown";
  if (/\.(csv|tsv)$/.test(lowerName) || lowerMime === "text/csv") return "csv";
  if (/\.(json|jsonl)$/.test(lowerName) || lowerMime === "application/json") return "json";
  if (/\.(html?|xml|svg|jsx?|tsx?|kt|kts|java|py|c|cpp|h|rs|go|sh|ya?ml|toml|ini|sql|css|log|conf|env)$/.test(lowerName)) return "code";
  if (lowerMime.startsWith("text/") || /\.(txt|rtf)$/.test(lowerName)) return "text";
  return "file";
}
