/**
 * Encrypted Offline IndexedDB Storage for Secura Vaults.
 * Supports two cryptographically isolated namespaces ("real" vs "decoy"),
 * calculator state/history, stealth settings, and failed unlock attempt audit logs.
 */

import {
  createPinVerifier,
  decryptVaultBytes,
  decryptVaultJson,
  deriveVaultWorkspaceKey,
  encryptVaultBytes,
  encryptVaultJson,
  verifyPinAgainstVerifier
} from "./vaultCrypto.js";
import { bytesToBase64 } from "./vaultCrypto.js";
import { randomBytes, sha256Hex } from "./securaFormat.js";

const DB_NAME = "unitcalc_local_store";
const DB_VERSION = 1;
const STORE_CONFIG = "app_config";
const STORE_ITEMS = "vault_items";
const STORE_INTRUDERS = "intruder_events";

function openDb() {
  return new Promise((resolve, reject) => {
    const req = indexedDB.open(DB_NAME, DB_VERSION);
    req.onupgradeneeded = () => {
      const db = req.result;
      if (!db.objectStoreNames.contains(STORE_CONFIG)) {
        db.createObjectStore(STORE_CONFIG, { keyPath: "id" });
      }
      if (!db.objectStoreNames.contains(STORE_ITEMS)) {
        const items = db.createObjectStore(STORE_ITEMS, { keyPath: "id" });
        items.createIndex("by_vault", "vault", { unique: false });
      }
      if (!db.objectStoreNames.contains(STORE_INTRUDERS)) {
        db.createObjectStore(STORE_INTRUDERS, { keyPath: "id" });
      }
    };
    req.onsuccess = () => resolve(req.result);
    req.onerror = () => reject(req.error);
  });
}

async function idbGet(storeName, key) {
  const db = await openDb();
  return new Promise((resolve, reject) => {
    const tx = db.transaction(storeName, "readonly");
    const req = tx.objectStore(storeName).get(key);
    req.onsuccess = () => resolve(req.result ?? null);
    req.onerror = () => reject(req.error);
  });
}

async function idbPut(storeName, value) {
  const db = await openDb();
  return new Promise((resolve, reject) => {
    const tx = db.transaction(storeName, "readwrite");
    const req = tx.objectStore(storeName).put(value);
    req.onsuccess = () => resolve();
    req.onerror = () => reject(req.error);
  });
}

async function idbDelete(storeName, key) {
  const db = await openDb();
  return new Promise((resolve, reject) => {
    const tx = db.transaction(storeName, "readwrite");
    const req = tx.objectStore(storeName).delete(key);
    req.onsuccess = () => resolve();
    req.onerror = () => reject(req.error);
  });
}

async function idbGetAllByVault(vaultNamespace) {
  const db = await openDb();
  return new Promise((resolve, reject) => {
    const tx = db.transaction(STORE_ITEMS, "readonly");
    const idx = tx.objectStore(STORE_ITEMS).index("by_vault");
    const req = idx.getAll(vaultNamespace);
    req.onsuccess = () => resolve(req.result || []);
    req.onerror = () => reject(req.error);
  });
}

async function idbGetAll(storeName) {
  const db = await openDb();
  return new Promise((resolve, reject) => {
    const tx = db.transaction(storeName, "readonly");
    const req = tx.objectStore(storeName).getAll();
    req.onsuccess = () => resolve(req.result || []);
    req.onerror = () => reject(req.error);
  });
}

async function idbClearVault(vaultNamespace) {
  const items = await idbGetAllByVault(vaultNamespace);
  const db = await openDb();
  return new Promise((resolve, reject) => {
    const tx = db.transaction(STORE_ITEMS, "readwrite");
    const store = tx.objectStore(STORE_ITEMS);
    for (const item of items) {
      store.delete(item.id);
    }
    tx.oncomplete = () => resolve();
    tx.onerror = () => reject(tx.error);
  });
}

export async function getVaultConfig() {
  return idbGet(STORE_CONFIG, "vault_security");
}

export async function isVaultInitialized() {
  const cfg = await getVaultConfig();
  return Boolean(cfg?.realVerifier);
}

/**
 * Initialize or update Real PIN, optional Decoy PIN, and optional Panic Wipe PIN.
 */
export async function setupVaultPins({
  realPin,
  decoyPin = "",
  panicPin = "",
  autoLockSeconds = 120,
  clipboardClearSeconds = 45,
  privacyBlur = true,
  keepExistingDecoy = false,
  keepExistingPanic = false
}) {
  if (!realPin || String(realPin).trim().length < 4) {
    throw new Error("Real Vault PIN must be at least 4 characters or digits.");
  }
  if (decoyPin && decoyPin === realPin) {
    throw new Error("Decoy PIN must differ from Real Vault PIN.");
  }
  if (panicPin && (panicPin === realPin || panicPin === decoyPin)) {
    throw new Error("Panic PIN must be unique.");
  }

  const existing = await getVaultConfig();
  const realVerifier = await createPinVerifier(realPin);
  const decoyVerifier = decoyPin ? await createPinVerifier(decoyPin) : (keepExistingDecoy ? existing?.decoyVerifier || null : null);
  const panicVerifier = panicPin ? await createPinVerifier(panicPin) : (keepExistingPanic ? existing?.panicVerifier || null : null);

  const config = {
    id: "vault_security",
    realVerifier,
    realSaltB64: existing?.realSaltB64 || bytesToBase64(randomBytes(16)),
    decoyVerifier,
    decoySaltB64: existing?.decoySaltB64 || bytesToBase64(randomBytes(16)),
    panicVerifier,
    autoLockSeconds: existing?.autoLockSeconds ?? autoLockSeconds,
    clipboardClearSeconds: existing?.clipboardClearSeconds ?? clipboardClearSeconds,
    privacyBlur: existing?.privacyBlur ?? privacyBlur,
    strictPinVerify: existing?.strictPinVerify ?? true,
    accentHex: existing?.accentHex || "#575992",
    fontChoice: existing?.fontChoice || "classic",
    customFontDataUrl: existing?.customFontDataUrl || null,
    biometricEnabled: existing?.biometricEnabled ?? Boolean(existing?.passkeyIdB64),
    passkeyIdB64: existing?.passkeyIdB64 || null,
    updatedAt: new Date().toISOString()
  };

  await idbPut(STORE_CONFIG, config);

  if (decoyVerifier && decoyPin) {
    await seedDecoySamples(decoyPin, config.decoySaltB64, false);
  }

  return config;
}

export async function seedDecoySamples(decoyPin, explicitSaltB64 = null, force = false) {
  const cfg = await getVaultConfig();
  const saltB64 = explicitSaltB64 || cfg?.decoySaltB64;
  if (!saltB64 || !decoyPin) return false;
  const existingDecoy = await idbGetAllByVault("decoy");
  if (existingDecoy.length === 0 || force) {
    const decoyKey = await deriveVaultWorkspaceKey(decoyPin, saltB64);
    await saveVaultItem("decoy", decoyKey, {
      kind: "note",
      name: "Grocery_and_Errands.md",
      mime: "text/markdown",
      title: "Weekend Grocery & Errands",
      bytes: new TextEncoder().encode(
        "# Weekend List\n- Oat milk & coffee beans\n- Olive oil\n- Pick up dry cleaning before 5 PM\n- Renew library books"
      )
    });
    await saveVaultItem("decoy", decoyKey, {
      kind: "note",
      name: "Study_Schedule.md",
      mime: "text/markdown",
      title: "Semester Reading Notes",
      bytes: new TextEncoder().encode(
        "# Reading Targets\n- Chapter 4: Network Protocols\n- Chapter 7: Distributed Consensus\n- Review linear algebra notes"
      )
    });
    await saveVaultItem("decoy", decoyKey, {
      kind: "csv",
      name: "Monthly_Budget.csv",
      mime: "text/csv",
      title: "Monthly_Budget.csv",
      bytes: new TextEncoder().encode("Category,Budget,Actual\nGroceries,260,242\nTransit,95,88\nCoffee,45,39\nBooks,70,54")
    });
    return true;
  }
  return false;
}

export async function verifyRealPin(candidatePin) {
  const cfg = await getVaultConfig();
  if (!cfg?.realVerifier) return false;
  return verifyPinAgainstVerifier(candidatePin, cfg.realVerifier);
}

export async function updateStealthPreferences(patch) {
  const cfg = await getVaultConfig();
  if (!cfg) return null;
  const next = { ...cfg, ...patch, updatedAt: new Date().toISOString() };
  await idbPut(STORE_CONFIG, next);
  return next;
}

/**
 * Evaluate a calculator expression (e.g. "7391") against configured Real, Decoy, or Panic PINs.
 * Returns { status: "none" | "real" | "decoy" | "panic", key?: CryptoKey, config?: object }
 */
export async function matchCalculatorTrigger(candidatePin) {
  const cfg = await getVaultConfig();
  if (!cfg?.realVerifier) return { status: "none" };

  if (cfg.panicVerifier && (await verifyPinAgainstVerifier(candidatePin, cfg.panicVerifier))) {
    await wipeVaultAll();
    return { status: "panic" };
  }
  if (await verifyPinAgainstVerifier(candidatePin, cfg.realVerifier)) {
    const key = await deriveVaultWorkspaceKey(candidatePin, cfg.realSaltB64);
    return { status: "real", key, config: cfg };
  }
  if (cfg.decoyVerifier && (await verifyPinAgainstVerifier(candidatePin, cfg.decoyVerifier))) {
    const key = await deriveVaultWorkspaceKey(candidatePin, cfg.decoySaltB64);
    return { status: "decoy", key, config: cfg };
  }
  return { status: "none" };
}

export async function saveVaultItem(
  vaultNamespace,
  cryptoKey,
  { kind, name, mime, title = "", bytes, id = null, folderId = "root", isTrashed = false, trashedAt = "" }
) {
  const rawBytes = bytes instanceof Uint8Array ? bytes : new Uint8Array(bytes);
  const itemId = id || `${Date.now()}_${Math.random().toString(36).slice(2, 9)}`;
  const sha256 = await sha256Hex(rawBytes);
  const meta = {
    name,
    mime,
    kind,
    title: title || name,
    size: rawBytes.byteLength,
    sha256,
    folderId: folderId || "root",
    isTrashed: Boolean(isTrashed),
    trashedAt: trashedAt || "",
    createdAt: new Date().toISOString()
  };

  const encMeta = await encryptVaultJson(cryptoKey, meta);
  const encBody = await encryptVaultBytes(cryptoKey, rawBytes);

  await idbPut(STORE_ITEMS, {
    id: itemId,
    vault: vaultNamespace,
    createdAt: meta.createdAt,
    metaIvB64: encMeta.ivB64,
    metaCipher: encMeta.cipherBuffer,
    bodyIvB64: encBody.ivB64,
    bodyCipher: encBody.cipherBuffer
  });

  return { id: itemId, ...meta };
}

export async function listVaultItems(vaultNamespace, cryptoKey, includeTrashed = false) {
  const records = await idbGetAllByVault(vaultNamespace);
  const items = [];
  for (const rec of records) {
    try {
      const meta = await decryptVaultJson(cryptoKey, rec.metaIvB64, rec.metaCipher);
      const entry = { folderId: "root", isTrashed: false, trashedAt: "", id: rec.id, ...meta };
      if (includeTrashed || !entry.isTrashed) {
        items.push(entry);
      }
    } catch {
      // Skip items encrypted with an older/mismatched key
    }
  }
  return items.sort((a, b) => new Date(b.createdAt) - new Date(a.createdAt));
}

async function patchVaultItemMeta(itemId, cryptoKey, mutator) {
  const rec = await idbGet(STORE_ITEMS, itemId);
  if (!rec) return null;
  const meta = await decryptVaultJson(cryptoKey, rec.metaIvB64, rec.metaCipher);
  const updated = mutator({ folderId: "root", isTrashed: false, trashedAt: "", ...meta });
  const encMeta = await encryptVaultJson(cryptoKey, updated);
  await idbPut(STORE_ITEMS, {
    ...rec,
    metaIvB64: encMeta.ivB64,
    metaCipher: encMeta.cipherBuffer
  });
  return { id: rec.id, ...updated };
}

export async function trashVaultItem(itemId, cryptoKey) {
  return patchVaultItemMeta(itemId, cryptoKey, (m) => ({
    ...m,
    isTrashed: true,
    trashedAt: new Date().toISOString()
  }));
}

export async function restoreVaultItem(itemId, cryptoKey) {
  return patchVaultItemMeta(itemId, cryptoKey, (m) => ({
    ...m,
    isTrashed: false,
    trashedAt: ""
  }));
}

export async function moveVaultItemToFolder(itemId, cryptoKey, folderId = "root") {
  return patchVaultItemMeta(itemId, cryptoKey, (m) => ({
    ...m,
    folderId
  }));
}

export async function readVaultItemPayload(itemId, cryptoKey) {
  const rec = await idbGet(STORE_ITEMS, itemId);
  if (!rec) throw new Error("Vault entry not found.");
  const meta = await decryptVaultJson(cryptoKey, rec.metaIvB64, rec.metaCipher);
  const plainBuf = await decryptVaultBytes(cryptoKey, rec.bodyIvB64, rec.bodyCipher);
  return {
    id: rec.id,
    meta,
    bytes: new Uint8Array(plainBuf)
  };
}

export async function deleteVaultItem(itemId) {
  await idbDelete(STORE_ITEMS, itemId);
}

export async function recordIntruderAttempt(candidateText, reason = "Failed vault unlock") {
  const hash = (await sha256Hex(new TextEncoder().encode(String(candidateText || "")))).slice(0, 12);
  const event = {
    id: `${Date.now()}_${Math.random().toString(36).slice(2, 7)}`,
    timestamp: new Date().toISOString(),
    fingerprint: hash,
    reason
  };
  await idbPut(STORE_INTRUDERS, event);
  return event;
}

export async function listIntruderAttempts() {
  const items = await idbGetAll(STORE_INTRUDERS);
  return items.sort((a, b) => new Date(b.timestamp) - new Date(a.timestamp));
}

export async function clearIntruderAttempts() {
  const db = await openDb();
  return new Promise((resolve, reject) => {
    const tx = db.transaction(STORE_INTRUDERS, "readwrite");
    tx.objectStore(STORE_INTRUDERS).clear();
    tx.oncomplete = () => resolve();
    tx.onerror = () => reject(tx.error);
  });
}

export async function enrollBiometricHistoryUnlock(pinSecret) {
  const cfg = await getVaultConfig();
  if (!cfg || !pinSecret) return null;
  let credIdB64 = null;
  if (typeof window !== "undefined" && window.PublicKeyCredential && navigator.credentials?.create) {
    try {
      const challenge = randomBytes(32);
      const userId = randomBytes(16);
      const cred = await navigator.credentials.create({
        publicKey: {
          challenge,
          rp: { name: "UnitCalc" },
          user: { id: userId, name: "unitcalc-local", displayName: "UnitCalc Local" },
          pubKeyCredParams: [{ alg: -7, type: "public-key" }, { alg: -257, type: "public-key" }],
          authenticatorSelection: { authenticatorAttachment: "platform", userVerification: "required" },
          timeout: 30000
        }
      });
      if (cred?.rawId) {
        credIdB64 = bytesToBase64(new Uint8Array(cred.rawId));
      }
    } catch {
      // Fall back to device-wrapped local quick key on insecure origins / unsupported browsers
    }
  }
  const wrapKey = await crypto.subtle.generateKey({ name: "AES-GCM", length: 256 }, false, ["encrypt", "decrypt"]);
  const iv = randomBytes(12);
  const cipher = await crypto.subtle.encrypt(
    { name: "AES-GCM", iv },
    wrapKey,
    new TextEncoder().encode(pinSecret)
  );
  await idbPut(STORE_CONFIG, {
    id: "bio_session",
    credIdB64,
    ivB64: bytesToBase64(iv),
    cipher,
    wrapKey
  });
  return updateStealthPreferences({ biometricEnabled: true });
}

export async function disableBiometricHistoryUnlock() {
  await idbDelete(STORE_CONFIG, "bio_session");
  return updateStealthPreferences({ biometricEnabled: false });
}

export async function unlockVaultViaBiometrics() {
  const cfg = await getVaultConfig();
  const bio = await idbGet(STORE_CONFIG, "bio_session");
  if (!cfg?.biometricEnabled || !bio?.wrapKey) {
    throw new Error("Biometric quick unlock not enrolled.");
  }
  if (bio.credIdB64 && navigator.credentials?.get) {
    const rawIdBytes = Uint8Array.from(atob(bio.credIdB64), (c) => c.charCodeAt(0));
    await navigator.credentials.get({
      publicKey: {
        challenge: randomBytes(32),
        allowCredentials: [{ type: "public-key", id: rawIdBytes }],
        userVerification: "required",
        timeout: 30000
      }
    });
  }
  const iv = Uint8Array.from(atob(bio.ivB64), (c) => c.charCodeAt(0));
  const plainBuf = await crypto.subtle.decrypt({ name: "AES-GCM", iv }, bio.wrapKey, bio.cipher);
  const pinSecret = new TextDecoder().decode(plainBuf);
  const res = await matchCalculatorTrigger(pinSecret);
  if (res.status !== "real") {
    throw new Error("PIN changed; re-enroll biometrics in Settings.");
  }
  return { ...res, pinSecret };
}

// ---- Encrypted Folders & Password Manager (stored in STORE_CONFIG) ----

export async function listVaultFolders(vaultNamespace, cryptoKey) {
  const rec = await idbGet(STORE_CONFIG, `folders_${vaultNamespace}`);
  if (!rec) return [];
  try {
    return await decryptVaultJson(cryptoKey, rec.ivB64, rec.cipherBuffer);
  } catch {
    return [];
  }
}

export async function createVaultFolder(vaultNamespace, cryptoKey, name, parentId = "root") {
  const folders = await listVaultFolders(vaultNamespace, cryptoKey);
  const entry = {
    id: `fld_${Date.now()}_${Math.random().toString(36).slice(2, 6)}`,
    name: String(name || "Folder").trim(),
    parentId,
    createdAt: new Date().toISOString()
  };
  const next = [...folders, entry];
  const enc = await encryptVaultJson(cryptoKey, next);
  await idbPut(STORE_CONFIG, { id: `folders_${vaultNamespace}`, ...enc });
  return entry;
}

export async function deleteVaultFolder(vaultNamespace, cryptoKey, folderId) {
  const folders = (await listVaultFolders(vaultNamespace, cryptoKey)).filter((f) => f.id !== folderId);
  const enc = await encryptVaultJson(cryptoKey, folders);
  await idbPut(STORE_CONFIG, { id: `folders_${vaultNamespace}`, ...enc });
  const items = await listVaultItems(vaultNamespace, cryptoKey, true);
  for (const item of items) {
    if (item.folderId === folderId) {
      await moveVaultItemToFolder(item.id, cryptoKey, "root");
    }
  }
}

export async function listVaultPasswords(vaultNamespace, cryptoKey) {
  const rec = await idbGet(STORE_CONFIG, `passwords_${vaultNamespace}`);
  if (!rec) return [];
  try {
    return await decryptVaultJson(cryptoKey, rec.ivB64, rec.cipherBuffer);
  } catch {
    return [];
  }
}

export async function saveVaultPassword(vaultNamespace, cryptoKey, entry) {
  const existing = await listVaultPasswords(vaultNamespace, cryptoKey);
  const item = {
    ...entry,
    id: entry.id || `pw_${Date.now()}_${Math.random().toString(36).slice(2, 6)}`,
    updatedAt: new Date().toISOString()
  };
  const next = [item, ...existing.filter((p) => p.id !== item.id)];
  const enc = await encryptVaultJson(cryptoKey, next);
  await idbPut(STORE_CONFIG, { id: `passwords_${vaultNamespace}`, ...enc });
  return item;
}

export async function deleteVaultPassword(vaultNamespace, cryptoKey, pwId) {
  const next = (await listVaultPasswords(vaultNamespace, cryptoKey)).filter((p) => p.id !== pwId);
  const enc = await encryptVaultJson(cryptoKey, next);
  await idbPut(STORE_CONFIG, { id: `passwords_${vaultNamespace}`, ...enc });
}

export async function appendActivityLog({ category = "VAULT", title, description, severity = "info" }) {
  const rec = await idbGet(STORE_CONFIG, "activity_timeline");
  const list = Array.isArray(rec?.items) ? rec.items : [];
  const next = [
    {
      id: `act_${Date.now()}_${Math.random().toString(36).slice(2, 6)}`,
      timestamp: new Date().toISOString(),
      category,
      title,
      description,
      severity
    },
    ...list
  ].slice(0, 120);
  await idbPut(STORE_CONFIG, { id: "activity_timeline", items: next });
  return next;
}

export async function listActivityLogs() {
  const rec = await idbGet(STORE_CONFIG, "activity_timeline");
  return Array.isArray(rec?.items) ? rec.items : [];
}

export async function clearActivityLogs() {
  await idbDelete(STORE_CONFIG, "activity_timeline");
}

export async function wipeVaultAll() {
  await idbClearVault("real");
  await idbClearVault("decoy");
  await idbDelete(STORE_CONFIG, "vault_security");
  await idbDelete(STORE_CONFIG, "bio_session");
  await idbDelete(STORE_CONFIG, "folders_real");
  await idbDelete(STORE_CONFIG, "folders_decoy");
  await idbDelete(STORE_CONFIG, "passwords_real");
  await idbDelete(STORE_CONFIG, "passwords_decoy");
  await clearActivityLogs();
  await clearIntruderAttempts();
}
