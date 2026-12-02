/**
 * Vault authentication, salted PIN verification, password entropy scoring,
 * and memory-keyed AES-256-GCM record encryption for local IndexedDB storage.
 */

import { DEFAULT_V2_ITERATIONS, deriveAesGcmKey, randomBytes } from "./securaFormat.js";

const PIN_KDF_ITERATIONS = 150000;

function getCrypto() {
  if (typeof globalThis !== "undefined" && globalThis.crypto?.subtle) {
    return globalThis.crypto;
  }
  throw new Error("Web Crypto API unavailable.");
}

export function bytesToBase64(bytes) {
  let binary = "";
  const u8 = bytes instanceof Uint8Array ? bytes : new Uint8Array(bytes);
  for (let i = 0; i < u8.length; i++) {
    binary += String.fromCharCode(u8[i]);
  }
  return btoa(binary);
}

export function base64ToBytes(b64) {
  const binary = atob(b64);
  const bytes = new Uint8Array(binary.length);
  for (let i = 0; i < binary.length; i++) {
    bytes[i] = binary.charCodeAt(i);
  }
  return bytes;
}

/**
 * Constant-time equality comparison for equal-length Uint8Arrays.
 */
export function constantTimeEqual(a, b) {
  if (!a || !b || a.length !== b.length) return false;
  let diff = 0;
  for (let i = 0; i < a.length; i++) {
    diff |= a[i] ^ b[i];
  }
  return diff === 0;
}

export async function createPinVerifier(pin) {
  const crypto = getCrypto();
  const salt = randomBytes(16);
  const raw = new TextEncoder().encode(String(pin));
  const key = await crypto.subtle.importKey("raw", raw, { name: "PBKDF2" }, false, ["deriveBits"]);
  const bits = await crypto.subtle.deriveBits(
    {
      name: "PBKDF2",
      salt,
      iterations: PIN_KDF_ITERATIONS,
      hash: "SHA-256"
    },
    key,
    256
  );
  return {
    saltB64: bytesToBase64(salt),
    hashB64: bytesToBase64(new Uint8Array(bits)),
    iterations: PIN_KDF_ITERATIONS
  };
}

export async function verifyPinAgainstVerifier(pin, verifier) {
  if (!verifier?.saltB64 || !verifier?.hashB64) return false;
  const crypto = getCrypto();
  const salt = base64ToBytes(verifier.saltB64);
  const expected = base64ToBytes(verifier.hashB64);
  const raw = new TextEncoder().encode(String(pin));
  const key = await crypto.subtle.importKey("raw", raw, { name: "PBKDF2" }, false, ["deriveBits"]);
  const bits = await crypto.subtle.deriveBits(
    {
      name: "PBKDF2",
      salt,
      iterations: verifier.iterations || PIN_KDF_ITERATIONS,
      hash: "SHA-256"
    },
    key,
    256
  );
  return constantTimeEqual(new Uint8Array(bits), expected);
}

/**
 * Derive a non-extractable in-memory CryptoKey for encrypting local vault IndexedDB records.
 */
export async function deriveVaultWorkspaceKey(secret, vaultSaltB64) {
  const salt = base64ToBytes(vaultSaltB64);
  return deriveAesGcmKey(secret, salt, DEFAULT_V2_ITERATIONS, ["encrypt", "decrypt"]);
}

export async function encryptVaultBytes(cryptoKey, plaintextBytes) {
  const crypto = getCrypto();
  const iv = randomBytes(12);
  const cipher = await crypto.subtle.encrypt({ name: "AES-GCM", iv }, cryptoKey, plaintextBytes);
  return {
    ivB64: bytesToBase64(iv),
    cipherBuffer: cipher
  };
}

export async function decryptVaultBytes(cryptoKey, ivB64, cipherBuffer) {
  const crypto = getCrypto();
  const iv = base64ToBytes(ivB64);
  return crypto.subtle.decrypt({ name: "AES-GCM", iv }, cryptoKey, cipherBuffer);
}

export async function encryptVaultJson(cryptoKey, value) {
  const bytes = new TextEncoder().encode(JSON.stringify(value));
  return encryptVaultBytes(cryptoKey, bytes);
}

export async function decryptVaultJson(cryptoKey, ivB64, cipherBuffer) {
  const plain = await decryptVaultBytes(cryptoKey, ivB64, cipherBuffer);
  return JSON.parse(new TextDecoder().decode(plain));
}

/**
 * Evaluate password / passphrase strength with bit-entropy estimate and 4-tier Secura semantics.
 */
export function evaluatePasswordStrength(password) {
  if (!password) {
    return { tier: 0, label: "Empty", color: "#EF4444", bits: 0, crackEstimate: "Instant", tips: ["Enter a strong passphrase"] };
  }
  let charset = 0;
  if (/[a-z]/.test(password)) charset += 26;
  if (/[A-Z]/.test(password)) charset += 26;
  if (/[0-9]/.test(password)) charset += 10;
  if (/[^a-zA-Z0-9]/.test(password)) charset += 33;

  const uniqueChars = new Set(password).size;
  const effectiveLen = Math.min(password.length, uniqueChars + password.length * 0.45);
  let bits = Math.round(effectiveLen * Math.log2(Math.max(charset, 1)));

  // Penalize simple repeats or common sequential patterns
  if (/^(.)\1+$/.test(password) || /^(0123|1234|abcd|qwerty|password)/i.test(password)) {
    bits = Math.min(bits, 18);
  }

  const tips = [];
  if (password.length < 12) tips.push("Use 12+ characters");
  if (!/[A-Z]/.test(password)) tips.push("Add uppercase");
  if (!/[0-9]/.test(password)) tips.push("Add numbers");
  if (!/[^a-zA-Z0-9]/.test(password)) tips.push("Add symbols");

  if (bits < 36) {
    return { tier: 1, label: "Weak", color: "#EF4444", bits, crackEstimate: "Minutes–Hours", tips };
  }
  if (bits < 56) {
    return { tier: 2, label: "Fair", color: "#F59E0B", bits, crackEstimate: "Days–Months", tips };
  }
  if (bits < 78) {
    return { tier: 3, label: "Strong", color: "#575992", bits, crackEstimate: "Centuries", tips };
  }
  return { tier: 4, label: "Fortress", color: "#10B981", bits, crackEstimate: "Millennia+", tips: tips.length ? tips : ["Excellent entropy"] };
}

export function generateStrongPassword(length = 20) {
  const alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789!@#$%^&*-_=+";
  const rnd = randomBytes(length);
  let out = "";
  for (let i = 0; i < length; i++) {
    out += alphabet[rnd[i] % alphabet.length];
  }
  return out;
}
