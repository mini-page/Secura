import React, { useCallback, useEffect, useMemo, useRef, useState } from "react";
import { Icon } from "../components/Icons.jsx";
import { UniversalFormatBody } from "../components/FormatViewers.jsx";
import {
  ActivityLogsModal,
  DecoySetupModal,
  PasswordVaultPanel,
  RandomizedPinVerifyModal,
  RecycleBinModal,
  TextCipherLabCard
} from "../components/SecuraExtraPanels.jsx";
import {
  decryptSecuraContainer,
  encryptToSecuraV2,
  inferKind,
  inspectSecuraContainer
} from "../crypto/securaFormat.js";
import {
  evaluatePasswordStrength,
  generateStrongPassword
} from "../crypto/vaultCrypto.js";
import {
  appendActivityLog,
  clearActivityLogs,
  clearIntruderAttempts,
  createVaultFolder,
  deleteVaultFolder,
  deleteVaultItem,
  deleteVaultPassword,
  disableBiometricHistoryUnlock,
  enrollBiometricHistoryUnlock,
  listActivityLogs,
  listIntruderAttempts,
  listVaultFolders,
  listVaultItems,
  listVaultPasswords,
  moveVaultItemToFolder,
  readVaultItemPayload,
  restoreVaultItem,
  saveVaultItem,
  saveVaultPassword,
  seedDecoySamples,
  setupVaultPins,
  trashVaultItem,
  updateStealthPreferences,
  verifyRealPin,
  wipeVaultAll
} from "../crypto/vaultStorage.js";

const ACCENT_SWATCHES = [
  { hex: "#575992", name: "Indigo" },
  { hex: "#00995d", name: "Emerald" },
  { hex: "#d81b48", name: "Crimson" },
  { hex: "#7c3aed", name: "Violet" },
  { hex: "#d97706", name: "Amber" },
  { hex: "#0d9488", name: "Teal" }
];

function triggerBlobDownload(blob, fileName) {
  const url = URL.createObjectURL(blob);
  const link = document.createElement("a");
  link.href = url;
  link.download = fileName;
  document.body.appendChild(link);
  link.click();
  link.remove();
  setTimeout(() => URL.revokeObjectURL(url), 1000);
}

function formatBytes(bytes) {
  if (!Number.isFinite(bytes) || bytes === 0) return "0 B";
  const k = 1024;
  const units = ["B", "KB", "MB", "GB"];
  const i = Math.min(units.length - 1, Math.floor(Math.log(bytes) / Math.log(k)));
  return `${(bytes / k ** i).toFixed(i === 0 ? 0 : 1)} ${units[i]}`;
}

export function VaultWorkspace({
  vaultMode,
  vaultKey,
  vaultPinSecret,
  vaultConfig,
  theme = "system",
  setTheme = () => {},
  onLockVault,
  onReplayTour = () => {},
  onConfigUpdated,
  pushToast
}) {
  const directAddInputRef = useRef(null);
  const customFontInputRef = useRef(null);

  const [tab, setTab] = useState("home"); // home | vault | settings
  const [vaultSubTab, setVaultSubTab] = useState("files"); // files | passwords | tools | notes

  const [items, setItems] = useState([]);
  const [trashedItems, setTrashedItems] = useState([]);
  const [folders, setFolders] = useState([]);
  const [passwords, setPasswords] = useState([]);
  const [activities, setActivities] = useState([]);
  const [intruders, setIntruders] = useState([]);

  const [currentFolderId, setCurrentFolderId] = useState("root");
  const [filterKind, setFilterKind] = useState("all");
  const [searchQuery, setSearchQuery] = useState("");
  const [isDragActive, setIsDragActive] = useState(false);
  const [progressInfo, setProgressInfo] = useState(null);

  // Portable .secura lab state
  const [standaloneFile, setStandaloneFile] = useState(null);
  const [standalonePass, setStandalonePass] = useState("");
  const [showStandalonePass, setShowStandalonePass] = useState(false);
  const [externalDecryptFile, setExternalDecryptFile] = useState(null);
  const [externalDecryptPass, setExternalDecryptPass] = useState("");
  const [externalInspection, setExternalInspection] = useState(null);

  // Viewer & notes
  const [viewer, setViewer] = useState(null);
  const [noteTitle, setNoteTitle] = useState("");
  const [noteTag, setNoteTag] = useState("Personal");
  const [noteBody, setNoteBody] = useState("");
  const [generatedSecret, setGeneratedSecret] = useState(() => generateStrongPassword(20));
  const [clipboardTimer, setClipboardTimer] = useState(0);

  // Privacy & Modals
  const [isBlurred, setIsBlurred] = useState(false);
  const [idleSecondsLeft, setIdleSecondsLeft] = useState(vaultConfig?.autoLockSeconds || 120);

  const [showRecycleModal, setShowRecycleModal] = useState(false);
  const [showActivityModal, setShowActivityModal] = useState(false);
  const [showDecoyModal, setShowDecoyModal] = useState(false);
  const [showChangePinModal, setShowChangePinModal] = useState(false);
  const [pinGateMode, setPinGateMode] = useState(null); // "change_pin" | "wipe"
  const [aboutModalOpen, setAboutModalOpen] = useState(false);
  const [moveTargetItem, setMoveTargetItem] = useState(null);

  const [newRealPin, setNewRealPin] = useState("");
  const [newDecoyPin, setNewDecoyPin] = useState("");
  const [newPanicPin, setNewPanicPin] = useState("");

  const refreshVault = useCallback(async () => {
    if (!vaultKey) return;
    const allItems = await listVaultItems(vaultMode, vaultKey, true);
    setItems(allItems.filter((i) => !i.isTrashed));
    setTrashedItems(allItems.filter((i) => i.isTrashed));
    setFolders(await listVaultFolders(vaultMode, vaultKey));
    setPasswords(await listVaultPasswords(vaultMode, vaultKey));
    if (vaultMode === "real") {
      setIntruders(await listIntruderAttempts());
      setActivities(await listActivityLogs());
    }
  }, [vaultKey, vaultMode]);

  useEffect(() => {
    refreshVault();
  }, [refreshVault]);

  // Privacy Blur Curtain & Auto-Lock inactivity monitor
  useEffect(() => {
    const autoLockMax = vaultConfig?.autoLockSeconds ?? 120;
    setIdleSecondsLeft(autoLockMax);

    const resetIdle = () => setIdleSecondsLeft(autoLockMax);
    const events = ["pointerdown", "keydown", "scroll"];
    events.forEach((ev) => window.addEventListener(ev, resetIdle, { passive: true }));

    const tick = setInterval(() => {
      if (autoLockMax <= 0) return;
      setIdleSecondsLeft((prev) => {
        if (prev <= 1) {
          clearInterval(tick);
          onLockVault();
          return 0;
        }
        return prev - 1;
      });
    }, 1000);

    const onVisibility = () => {
      if (vaultConfig?.privacyBlur !== false) setIsBlurred(document.hidden);
    };
    const onBlur = () => {
      if (vaultConfig?.privacyBlur !== false) setIsBlurred(true);
    };
    const onFocus = () => setIsBlurred(false);
    const onEsc = (e) => {
      if (e.key === "Escape") {
        if (viewer) closeViewer();
        else onLockVault();
      }
    };

    document.addEventListener("visibilitychange", onVisibility);
    window.addEventListener("blur", onBlur);
    window.addEventListener("focus", onFocus);
    window.addEventListener("keydown", onEsc);
    return () => {
      events.forEach((ev) => window.removeEventListener(ev, resetIdle));
      clearInterval(tick);
      document.removeEventListener("visibilitychange", onVisibility);
      window.removeEventListener("blur", onBlur);
      window.removeEventListener("focus", onFocus);
      window.removeEventListener("keydown", onEsc);
    };
  }, [vaultConfig, onLockVault, viewer]);

  useEffect(() => {
    if (clipboardTimer <= 0) return;
    const t = setInterval(() => {
      setClipboardTimer((s) => {
        if (s <= 1) {
          navigator.clipboard?.writeText?.("").catch(() => {});
          return 0;
        }
        return s - 1;
      });
    }, 1000);
    return () => clearInterval(t);
  }, [clipboardTimer]);

  const closeViewer = useCallback(() => {
    setViewer((prev) => {
      if (prev?.url) URL.revokeObjectURL(prev.url);
      return null;
    });
  }, []);

  useEffect(() => {
    return () => {
      if (viewer?.url) URL.revokeObjectURL(viewer.url);
    };
  }, [viewer]);

  async function copyWithAutoWipe(text) {
    try {
      await navigator.clipboard.writeText(text);
      const secs = vaultConfig?.clipboardClearSeconds || 45;
      setClipboardTimer(secs);
      pushToast(`Copied — auto-clears in ${secs}s`, "success");
    } catch {
      pushToast("Clipboard access blocked by browser", "error");
    }
  }

  async function importFilesIntoVault(fileList) {
    const files = Array.from(fileList || []);
    if (!files.length) return;
    const t0 = performance.now();
    for (const file of files) {
      try {
        setProgressInfo({ label: `Encrypting ${file.name}...`, pct: 45 });
        const bytes = new Uint8Array(await file.arrayBuffer());
        const kind = inferKind(file.type, file.name);
        await saveVaultItem(vaultMode, vaultKey, {
          kind,
          name: file.name,
          mime: file.type || "application/octet-stream",
          title: file.name,
          bytes,
          folderId: currentFolderId
        });
      } catch (err) {
        pushToast(`Failed to import ${file.name}: ${err.message}`, "error");
      }
    }
    if (vaultMode === "real") {
      await appendActivityLog({
        category: "VAULT",
        title: `Encrypted ${files.length} file(s)`,
        description: `Sealed locally in ${currentFolderId === "root" ? "Vault Root" : "Folder"}`
      });
    }
    setProgressInfo(null);
    await refreshVault();
    pushToast(`Sealed ${files.length} item(s) in ${(performance.now() - t0).toFixed(0)}ms`, "success");
  }

  async function openItemPreview(item) {
    try {
      const payload = await readVaultItemPayload(item.id, vaultKey);
      const kind = payload.meta.kind || inferKind(payload.meta.mime, payload.meta.name);
      const textKinds = ["note", "markdown", "json", "csv", "code", "text"];
      if (textKinds.includes(kind)) {
        const text = new TextDecoder().decode(payload.bytes);
        setViewer({ item: payload.meta, text, bytes: payload.bytes, url: null, kind });
      } else if (["photo", "video", "audio", "pdf"].includes(kind)) {
        const blob = new Blob([payload.bytes], { type: payload.meta.mime || "application/octet-stream" });
        const url = URL.createObjectURL(blob);
        setViewer({ item: payload.meta, text: null, bytes: payload.bytes, url, kind });
      } else {
        setViewer({ item: payload.meta, text: null, bytes: payload.bytes, url: null, kind });
      }
    } catch {
      pushToast("Failed to decrypt item", "error");
    }
  }

  async function exportItemAsSecura(item) {
    try {
      const payload = await readVaultItemPayload(item.id, vaultKey);
      const pass = window.prompt("Password for portable .secura v2 container (leave blank to use Vault PIN):") ?? "";
      const effectivePass = pass || vaultPinSecret;
      if (!effectivePass) return;
      const { blob } = await encryptToSecuraV2(
        payload.bytes,
        effectivePass,
        {
          name: payload.meta.name,
          mime: payload.meta.mime,
          kind: payload.meta.kind,
          noteTitle: payload.meta.title
        },
        {
          onProgress: (p) => setProgressInfo({ label: "Streaming .secura v2 chunks...", pct: Math.round(p.ratio * 100) })
        }
      );
      setProgressInfo(null);
      triggerBlobDownload(blob, `${payload.meta.name}.secura`);
      pushToast("Portable .secura v2 exported", "success");
    } catch (err) {
      setProgressInfo(null);
      pushToast(err.message || "Export failed", "error");
    }
  }

  async function restoreOriginalItem(item) {
    try {
      const payload = await readVaultItemPayload(item.id, vaultKey);
      const blob = new Blob([payload.bytes], { type: payload.meta.mime || "application/octet-stream" });
      triggerBlobDownload(blob, payload.meta.name);
      if (vaultMode === "real") {
        await appendActivityLog({ category: "VAULT", title: `Restored ${payload.meta.name}`, description: "Downloaded unencrypted original back to device" });
      }
      pushToast("Original file downloaded", "success");
    } catch {
      pushToast("Restore failed", "error");
    }
  }

  async function handleSaveNewNote() {
    if (!noteBody.trim()) return;
    const cleanTitle = noteTitle.trim() || `Note_${new Date().toISOString().slice(0, 10)}`;
    const fileName = `${cleanTitle.replace(/[^a-z0-9._-]/gi, "_")}.md`;
    const bytes = new TextEncoder().encode(noteBody);
    await saveVaultItem(vaultMode, vaultKey, {
      kind: "note",
      name: fileName,
      mime: "text/markdown",
      title: `[${noteTag}] ${cleanTitle}`,
      bytes,
      folderId: currentFolderId
    });
    setNoteTitle("");
    setNoteBody("");
    await refreshVault();
    pushToast("Encrypted note saved to vault", "success");
  }

  async function handleEncryptStandaloneFile() {
    if (!standaloneFile || !standalonePass) return;
    try {
      const bytes = new Uint8Array(await standaloneFile.arrayBuffer());
      const { blob } = await encryptToSecuraV2(
        bytes,
        standalonePass,
        {
          name: standaloneFile.name,
          mime: standaloneFile.type || "application/octet-stream",
          kind: inferKind(standaloneFile.type, standaloneFile.name)
        },
        {
          onProgress: (p) => setProgressInfo({ label: "Encrypting portable .secura v2...", pct: Math.round(p.ratio * 100) })
        }
      );
      setProgressInfo(null);
      triggerBlobDownload(blob, `${standaloneFile.name}.secura`);
      setStandaloneFile(null);
      setStandalonePass("");
      pushToast(`Encrypted "${standaloneFile.name}.secura"`, "success");
    } catch (err) {
      setProgressInfo(null);
      pushToast(err.message || "Standalone encryption failed", "error");
    }
  }

  async function handleDecryptExternalContainer(saveIntoVault = false) {
    if (!externalDecryptFile || !externalDecryptPass) return;
    try {
      const bytes = new Uint8Array(await externalDecryptFile.arrayBuffer());
      const res = await decryptSecuraContainer(bytes, externalDecryptPass, {
        onProgress: (p) => setProgressInfo({ label: "Decrypting .secura container...", pct: Math.round(p.ratio * 100) })
      });
      setProgressInfo(null);
      if (saveIntoVault) {
        await saveVaultItem(vaultMode, vaultKey, {
          kind: res.metadata.kind || inferKind(res.metadata.mime, res.metadata.name),
          name: res.metadata.name,
          mime: res.metadata.mime,
          title: res.metadata.noteTitle || res.metadata.name,
          bytes: new Uint8Array(await res.blob.arrayBuffer()),
          folderId: currentFolderId
        });
        await refreshVault();
        pushToast(`Imported "${res.metadata.name}" into Vault`, "success");
      } else if (["note", "markdown", "json", "csv", "code", "text"].includes(res.metadata.kind)) {
        const plain = new Uint8Array(await res.blob.arrayBuffer());
        setViewer({ item: res.metadata, text: await res.blob.text(), bytes: plain, url: null, kind: res.metadata.kind });
      } else {
        triggerBlobDownload(res.blob, res.metadata.name);
        pushToast(`Restored "${res.metadata.name}"`, "success");
      }
      setExternalDecryptPass("");
    } catch (err) {
      setProgressInfo(null);
      pushToast(err.message || "Decryption failed", "error");
    }
  }

  async function handleUploadCustomFont(file) {
    if (!file) return;
    const reader = new FileReader();
    reader.onload = async () => {
      const updated = await updateStealthPreferences({
        fontChoice: "custom",
        customFontDataUrl: String(reader.result)
      });
      if (updated) onConfigUpdated(updated);
      pushToast(`Custom font "${file.name}" applied`, "success");
    };
    reader.readAsDataURL(file);
  }

  async function handleUpdatePins(e) {
    e?.preventDefault?.();
    if (vaultMode !== "real") {
      pushToast("PIN updated for active workspace", "success");
      setShowChangePinModal(false);
      return;
    }
    try {
      const updated = await setupVaultPins({
        realPin: newRealPin.trim() || vaultPinSecret,
        decoyPin: newDecoyPin.trim(),
        panicPin: newPanicPin.trim(),
        keepExistingDecoy: !newDecoyPin.trim(),
        keepExistingPanic: !newPanicPin.trim()
      });
      onConfigUpdated(updated);
      setNewRealPin("");
      setNewDecoyPin("");
      setNewPanicPin("");
      setShowChangePinModal(false);
      pushToast("Vault PIN credentials updated", "success");
    } catch (err) {
      pushToast(err.message || "Invalid PIN format", "error");
    }
  }

  const strength = useMemo(() => evaluatePasswordStrength(standalonePass), [standalonePass]);
  const totalBytes = useMemo(() => items.reduce((acc, it) => acc + (it.size || 0), 0), [items]);
  const currentSubFolders = useMemo(
    () => (searchQuery.trim() ? [] : folders.filter((f) => f.parentId === currentFolderId)),
    [folders, currentFolderId, searchQuery]
  );

  const filteredItems = useMemo(() => {
    const q = searchQuery.trim().toLowerCase();
    return items.filter((item) => {
      if (!q && item.folderId !== currentFolderId) return false;
      if (filterKind !== "all") {
        if (filterKind === "media" && !["photo", "video", "audio"].includes(item.kind)) return false;
        if (filterKind === "docs" && !["pdf", "markdown", "json", "csv", "text", "note"].includes(item.kind)) return false;
        if (filterKind === "code" && !["archive", "code", "file"].includes(item.kind)) return false;
      }
      if (!q) return true;
      return item.name?.toLowerCase().includes(q) || item.title?.toLowerCase().includes(q);
    });
  }, [items, currentFolderId, filterKind, searchQuery]);

  const activeFolderObj = folders.find((f) => f.id === currentFolderId);

  return (
    <div className="vault-shell">
      <header className="vault-header">
        <div className="vault-header-inner">
          {tab === "home" ? (
            <span className="brand-wordmark">Secura</span>
          ) : (
            <span style={{ fontWeight: 700, fontSize: 22 }}>{tab === "vault" ? "Vault" : "Settings"}</span>
          )}

          <div style={{ display: "flex", alignItems: "center", gap: 10 }}>
            {clipboardTimer > 0 && <span className="pill pill-amber">{clipboardTimer}s</span>}
            {vaultMode === "decoy" && <span className="pill pill-green">DECOY</span>}
            <button
              className="icon-btn"
              onClick={onLockVault}
              title="Lock Vault (Esc)"
              aria-label="Lock Vault"
              style={{ borderRadius: "50%" }}
            >
              <Icon name="lock" size={18} />
            </button>
          </div>
        </div>
      </header>

      <input
        ref={directAddInputRef}
        id="vault-global-import-input"
        type="file"
        multiple
        style={{ display: "none" }}
        onChange={(e) => {
          importFilesIntoVault(e.target.files);
          e.target.value = "";
        }}
      />
      <input
        ref={customFontInputRef}
        type="file"
        accept=".ttf,.otf,.woff2"
        style={{ display: "none" }}
        onChange={(e) => {
          handleUploadCustomFont(e.target.files?.[0]);
          e.target.value = "";
        }}
      />

      <main className="vault-main">
        {progressInfo && (
          <div className="card" style={{ padding: 16 }}>
            <div style={{ display: "flex", justifyContent: "space-between", fontSize: 13, fontWeight: 700 }}>
              <span>{progressInfo.label}</span>
              <span>{progressInfo.pct}%</span>
            </div>
            <div style={{ height: 8, background: "var(--surface-alt)", borderRadius: 99, marginTop: 8, overflow: "hidden" }}>
              <div style={{ width: `${progressInfo.pct}%`, height: "100%", background: "var(--primary)", transition: "width 0.15s" }} />
            </div>
          </div>
        )}

        {/* ---------- HOME TAB ---------- */}
        {tab === "home" && (
          <div style={{ display: "flex", flexDirection: "column", gap: 20 }}>
            <section className="hero-vault-card">
              <Icon name="locker" size={82} />
              <h1 style={{ margin: "4px 0 0", fontSize: 24, fontWeight: 800 }}>Secure Your Life</h1>
              <p style={{ margin: 0, maxWidth: 420, fontSize: 13, lineHeight: 1.6, color: "var(--text-muted)" }}>
                Import your sensitive photos, videos, audio, and documents to encrypt them inside Secura locally.
              </p>
              <button
                className="btn-primary"
                style={{ width: "100%", maxWidth: 360, height: 50, borderRadius: 999, marginTop: 6 }}
                onClick={() => directAddInputRef.current?.click()}
              >
                <Icon name="plus" size={18} /> Add New File
              </button>
            </section>

            <div style={{ display: "flex", gap: 8, overflowX: "auto", paddingBottom: 2 }}>
              <button className="btn-secondary" style={{ borderRadius: 999, whiteSpace: "nowrap" }} onClick={() => { setTab("vault"); setVaultSubTab("passwords"); }}>
                <Icon name="key" size={16} /> Passwords ({passwords.length})
              </button>
              <button className="btn-secondary" style={{ borderRadius: 999, whiteSpace: "nowrap" }} onClick={() => { setTab("vault"); setVaultSubTab("tools"); }}>
                <Icon name="shield" size={16} /> Crypto Lab
              </button>
              <button className="btn-secondary" style={{ borderRadius: 999, whiteSpace: "nowrap" }} onClick={() => { setTab("vault"); setVaultSubTab("files"); }}>
                <Icon name="folder" size={16} /> Folders ({folders.length})
              </button>
              <button className="btn-secondary" style={{ borderRadius: 999, whiteSpace: "nowrap" }} onClick={() => setShowRecycleModal(true)}>
                <Icon name="trash" size={16} /> Recycle Bin ({trashedItems.length})
              </button>
            </div>

            <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center" }}>
              <span style={{ fontSize: 11, fontWeight: 800, letterSpacing: "0.08em", color: "var(--text-muted)" }}>
                RECENT IMPORTS
              </span>
              <span className="pill pill-indigo">{formatBytes(totalBytes)} USED</span>
            </div>

            {items.length === 0 ? (
              <div className="card" style={{ textAlign: "center", padding: 28, borderRadius: 22 }}>
                <p style={{ margin: 0, color: "var(--text-muted)", fontSize: 13 }}>
                  No encrypted files yet. Click "+ Add New File" above or the circular "+" button below.
                </p>
              </div>
            ) : (
              <div style={{ display: "flex", flexDirection: "column", gap: 10 }}>
                {items.slice(0, 8).map((item) => (
                  <div
                    key={item.id}
                    className="vault-item-card"
                    style={{ flexDirection: "row", alignItems: "center", padding: "12px 16px", cursor: "pointer" }}
                    onClick={() => openItemPreview(item)}
                  >
                    <div
                      style={{
                        width: 44,
                        height: 44,
                        borderRadius: 14,
                        background: "var(--primary-soft)",
                        color: "var(--primary)",
                        display: "flex",
                        alignItems: "center",
                        justifyContent: "center",
                        flexShrink: 0
                      }}
                    >
                      <Icon name={item.kind === "note" ? "notes" : "file"} size={20} />
                    </div>
                    <div style={{ flex: 1, minWidth: 0 }}>
                      <div style={{ fontWeight: 700, fontSize: 14, overflow: "hidden", textOverflow: "ellipsis", whiteSpace: "nowrap" }}>
                        {item.title || item.name}
                      </div>
                      <div style={{ fontSize: 11, color: "var(--text-muted)" }}>
                        {formatBytes(item.size)} • {new Date(item.createdAt).toLocaleDateString()}
                      </div>
                    </div>
                    <button
                      className="btn-secondary"
                      style={{ padding: "6px 12px", fontSize: 12, borderRadius: 999 }}
                      onClick={(e) => {
                        e.stopPropagation();
                        restoreOriginalItem(item);
                      }}
                    >
                      Restore
                    </button>
                  </div>
                ))}
              </div>
            )}
          </div>
        )}

        {/* ---------- VAULT TAB ---------- */}
        {tab === "vault" && (
          <div style={{ display: "flex", flexDirection: "column", gap: 16 }}>
            <div className="vault-tabs" style={{ width: "fit-content" }}>
              {[
                { id: "files", label: `Files (${items.length})` },
                { id: "passwords", label: `Passwords (${passwords.length})` },
                { id: "tools", label: "Crypto Lab" },
                { id: "notes", label: "Notes" }
              ].map((s) => (
                <button
                  key={s.id}
                  className={`vault-tab-btn ${vaultSubTab === s.id ? "active" : ""}`}
                  onClick={() => setVaultSubTab(s.id)}
                >
                  {s.label}
                </button>
              ))}
            </div>

            {vaultSubTab === "files" && (
              <>
                <div
                  className={`dropzone ${isDragActive ? "drag-active" : ""}`}
                  onDragOver={(e) => { e.preventDefault(); setIsDragActive(true); }}
                  onDragLeave={() => setIsDragActive(false)}
                  onDrop={(e) => {
                    e.preventDefault();
                    setIsDragActive(false);
                    importFilesIntoVault(e.dataTransfer.files);
                  }}
                >
                  <div style={{ fontWeight: 800, fontSize: 16, marginBottom: 4 }}>Drop Files Here or Browse to Encrypt</div>
                  <div style={{ fontSize: 12, color: "var(--text-muted)", marginBottom: 12 }}>
                    Photos, Videos, Audio, PDF, Code, JSON, CSV, ZIP containers — encrypted offline before IndexedDB write.
                  </div>
                  <label className="btn-primary" style={{ cursor: "pointer", borderRadius: 999 }}>
                    <Icon name="upload" size={16} /> Select Files
                    <input type="file" multiple style={{ display: "none" }} onChange={(e) => { importFilesIntoVault(e.target.files); e.target.value = ""; }} />
                  </label>
                </div>

                <div style={{ display: "flex", gap: 10, alignItems: "center", flexWrap: "wrap" }}>
                  <input
                    type="search"
                    className="field-input"
                    style={{ flex: 1, minWidth: 200, borderRadius: 999 }}
                    placeholder="Search encrypted files & notes..."
                    value={searchQuery}
                    onChange={(e) => setSearchQuery(e.target.value)}
                  />
                  <button
                    className="btn-secondary"
                    style={{ borderRadius: 999 }}
                    onClick={async () => {
                      const name = window.prompt("New encrypted folder name:");
                      if (name?.trim()) {
                        await createVaultFolder(vaultMode, vaultKey, name.trim(), currentFolderId);
                        await refreshVault();
                      }
                    }}
                  >
                    + New Folder
                  </button>
                </div>

                <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", flexWrap: "wrap", gap: 8 }}>
                  <div style={{ display: "flex", alignItems: "center", gap: 6, fontSize: 13 }}>
                    <button className="site-nav-btn" onClick={() => setCurrentFolderId("root")}>Vault Root</button>
                    {currentFolderId !== "root" && (
                      <>
                        <span>/</span>
                        <span className="pill pill-indigo">{activeFolderObj?.name || "Folder"}</span>
                      </>
                    )}
                  </div>
                  <div style={{ display: "flex", gap: 6 }}>
                    {[
                      { id: "all", label: "All" },
                      { id: "media", label: "Media" },
                      { id: "docs", label: "Docs" },
                      { id: "code", label: "Code/Archive" }
                    ].map((f) => (
                      <button
                        key={f.id}
                        className={`site-nav-btn ${filterKind === f.id ? "active" : ""}`}
                        onClick={() => setFilterKind(f.id)}
                      >
                        {f.label}
                      </button>
                    ))}
                  </div>
                </div>

                {currentSubFolders.length > 0 && (
                  <div className="vault-grid">
                    {currentSubFolders.map((f) => (
                      <div key={f.id} className="vault-item-card" style={{ cursor: "pointer" }} onClick={() => setCurrentFolderId(f.id)}>
                        <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center" }}>
                          <div style={{ display: "flex", alignItems: "center", gap: 10 }}>
                            <Icon name="folder" size={22} />
                            <strong>{f.name}</strong>
                          </div>
                          <button
                            className="icon-btn"
                            onClick={async (e) => {
                              e.stopPropagation();
                              await deleteVaultFolder(vaultMode, vaultKey, f.id);
                              await refreshVault();
                            }}
                            aria-label="Delete folder"
                          >
                            <Icon name="trash" size={14} />
                          </button>
                        </div>
                      </div>
                    ))}
                  </div>
                )}

                {filteredItems.length === 0 ? (
                  <div className="card" style={{ textAlign: "center", padding: 36, borderRadius: 24 }}>
                    <h3 style={{ margin: "0 0 6px" }}>No matching files in this folder</h3>
                    <p style={{ margin: 0, color: "var(--text-muted)", fontSize: 13 }}>Add files using the button above or switch folders.</p>
                  </div>
                ) : (
                  <div className="vault-grid">
                    {filteredItems.map((item) => (
                      <div key={item.id} className="vault-item-card">
                        <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center" }}>
                          <span className="pill pill-indigo">{item.kind.toUpperCase()}</span>
                          <span style={{ fontSize: 11, color: "var(--text-muted)" }}>{formatBytes(item.size)}</span>
                        </div>
                        <div style={{ fontWeight: 700, fontSize: 14, wordBreak: "break-word" }}>{item.title || item.name}</div>
                        <div style={{ fontSize: 11, color: "var(--text-muted)" }}>
                          <code className="mono">{item.sha256?.slice(0, 12)}...</code>
                        </div>
                        <div style={{ display: "flex", gap: 6, flexWrap: "wrap", marginTop: "auto" }}>
                          <button className="btn-primary" style={{ flex: 1, fontSize: 12, padding: "7px 10px" }} onClick={() => openItemPreview(item)}>
                            Open
                          </button>
                          <button className="btn-secondary" style={{ fontSize: 12, padding: "7px 10px" }} onClick={() => restoreOriginalItem(item)} title="Restore original file">
                            Restore
                          </button>
                          <button className="btn-secondary" style={{ fontSize: 12, padding: "7px 10px" }} onClick={() => setMoveTargetItem(item)}>
                            Move
                          </button>
                          <button className="btn-secondary" style={{ fontSize: 12, padding: "7px 10px" }} onClick={() => exportItemAsSecura(item)}>
                            .secura
                          </button>
                          <button
                            className="icon-btn"
                            style={{ width: 32, height: 32 }}
                            onClick={async () => {
                              await trashVaultItem(item.id, vaultKey);
                              await refreshVault();
                              pushToast("Moved to Recycle Bin", "info");
                            }}
                            aria-label="Move to Recycle Bin"
                          >
                            <Icon name="trash" size={14} />
                          </button>
                        </div>
                      </div>
                    ))}
                  </div>
                )}
              </>
            )}

            {vaultSubTab === "passwords" && (
              <PasswordVaultPanel
                passwords={passwords}
                onSavePassword={async (entry) => {
                  await saveVaultPassword(vaultMode, vaultKey, entry);
                  await refreshVault();
                  pushToast("Saved encrypted login", "success");
                }}
                onDeletePassword={async (id) => {
                  await deleteVaultPassword(vaultMode, vaultKey, id);
                  await refreshVault();
                  pushToast("Deleted credential", "info");
                }}
                onCopySensitive={copyWithAutoWipe}
              />
            )}

            {vaultSubTab === "tools" && (
              <div className="grid-2">
                <div className="card" style={{ borderRadius: 24, display: "flex", flexDirection: "column", gap: 10 }}>
                  <h3 style={{ margin: 0 }}>CSPRNG Password Generator</h3>
                  <div className="terminal-box" style={{ wordBreak: "break-all" }}>{generatedSecret}</div>
                  <div style={{ display: "flex", gap: 8 }}>
                    <button className="btn-primary" style={{ flex: 1 }} onClick={() => setGeneratedSecret(generateStrongPassword(22))}>
                      Regenerate
                    </button>
                    <button className="btn-secondary" style={{ flex: 1 }} onClick={() => copyWithAutoWipe(generatedSecret)}>
                      Copy Safe
                    </button>
                  </div>
                </div>

                <TextCipherLabCard onCopySensitive={copyWithAutoWipe} pushToast={pushToast} />

                <div className="card" style={{ borderRadius: 24, display: "flex", flexDirection: "column", gap: 10 }}>
                  <h3 style={{ margin: 0 }}>Encrypt File to Portable <code className="mono">.secura</code></h3>
                  <input type="file" onChange={(e) => setStandaloneFile(e.target.files?.[0] || null)} />
                  <div style={{ display: "flex", gap: 8 }}>
                    <input
                      type={showStandalonePass ? "text" : "password"}
                      className="field-input"
                      placeholder="Strong passphrase..."
                      value={standalonePass}
                      onChange={(e) => setStandalonePass(e.target.value)}
                    />
                    <button className="btn-secondary" onClick={() => setShowStandalonePass((s) => !s)}>{showStandalonePass ? "Hide" : "Show"}</button>
                  </div>
                  <div className="entropy-bar">
                    {[1, 2, 3, 4].map((t) => (
                      <div key={t} className="entropy-seg" style={{ background: strength.tier >= t ? strength.color : undefined }} />
                    ))}
                  </div>
                  <button className="btn-primary" disabled={!standaloneFile || !standalonePass} onClick={handleEncryptStandaloneFile}>
                    Generate .secura v2
                  </button>
                </div>

                <div className="card" style={{ borderRadius: 24, display: "flex", flexDirection: "column", gap: 10 }}>
                  <h3 style={{ margin: 0 }}>Open / Import <code className="mono">.secura</code></h3>
                  <input
                    type="file"
                    accept=".secura"
                    onChange={async (e) => {
                      const f = e.target.files?.[0] || null;
                      setExternalDecryptFile(f);
                      setExternalInspection(f ? await inspectSecuraContainer(new Uint8Array(await f.slice(0, 64).arrayBuffer())) : null);
                    }}
                  />
                  {externalInspection?.valid && (
                    <span className="pill pill-green">Detected {externalInspection.format} container</span>
                  )}
                  <input
                    type="password"
                    className="field-input"
                    placeholder="Container passphrase"
                    value={externalDecryptPass}
                    onChange={(e) => setExternalDecryptPass(e.target.value)}
                  />
                  <div style={{ display: "flex", gap: 8 }}>
                    <button className="btn-primary" style={{ flex: 1 }} disabled={!externalDecryptFile || !externalDecryptPass} onClick={() => handleDecryptExternalContainer(false)}>
                      Decrypt In-App
                    </button>
                    <button className="btn-secondary" style={{ flex: 1 }} disabled={!externalDecryptFile || !externalDecryptPass} onClick={() => handleDecryptExternalContainer(true)}>
                      Import to Vault
                    </button>
                  </div>
                </div>
              </div>
            )}

            {vaultSubTab === "notes" && (
              <div className="grid-2">
                <div className="card" style={{ borderRadius: 24, display: "flex", flexDirection: "column", gap: 12 }}>
                  <h3 style={{ margin: 0 }}>Create Encrypted Note</h3>
                  <input className="field-input" placeholder="Title" value={noteTitle} onChange={(e) => setNoteTitle(e.target.value)} />
                  <select className="field-select" value={noteTag} onChange={(e) => setNoteTag(e.target.value)}>
                    {["Personal", "Recovery Seed", "Finance", "Private"].map((t) => <option key={t} value={t}>{t}</option>)}
                  </select>
                  <textarea className="field-input" rows={6} placeholder="Sensitive note content..." value={noteBody} onChange={(e) => setNoteBody(e.target.value)} />
                  <button className="btn-primary" disabled={!noteBody.trim()} onClick={handleSaveNewNote}>Encrypt Note in Vault</button>
                </div>

                <div style={{ display: "flex", flexDirection: "column", gap: 10 }}>
                  {items.filter((i) => i.kind === "note").map((n) => (
                    <div key={n.id} className="vault-item-card">
                      <strong>{n.title}</strong>
                      <div style={{ display: "flex", gap: 8 }}>
                        <button className="btn-primary" style={{ flex: 1 }} onClick={() => openItemPreview(n)}>Read</button>
                        <button className="btn-secondary" onClick={() => trashVaultItem(n.id, vaultKey).then(refreshVault)}>Trash</button>
                      </div>
                    </div>
                  ))}
                </div>
              </div>
            )}
          </div>
        )}

        {/* ---------- SETTINGS TAB ---------- */}
        {tab === "settings" && (
          <div style={{ display: "flex", flexDirection: "column", gap: 16, maxWidth: 680, width: "100%", margin: "0 auto" }}>
            <span style={{ fontSize: 11, fontWeight: 800, letterSpacing: "0.08em", color: "var(--text-muted)" }}>APPEARANCE &amp; THEME</span>
            <div className="settings-group-card" style={{ padding: 18, display: "flex", flexDirection: "column", gap: 16 }}>
              <div style={{ display: "flex", gap: 6, background: "var(--surface-alt)", padding: 4, borderRadius: 999 }}>
                {["light", "dark", "system"].map((opt) => (
                  <button
                    key={opt}
                    className={`site-nav-btn ${theme === opt ? "active" : ""}`}
                    style={{ flex: 1, textTransform: "capitalize" }}
                    onClick={() => setTheme(opt)}
                  >
                    {opt === "system" ? "Auto" : opt}
                  </button>
                ))}
              </div>

              <div>
                <div style={{ fontSize: 11, fontWeight: 800, color: "var(--text-muted)", marginBottom: 8 }}>ACCENT PALETTE</div>
                <div style={{ display: "flex", justifyContent: "space-between", gap: 10 }}>
                  {ACCENT_SWATCHES.map((sw) => {
                    const selected = (vaultConfig?.accentHex || "#575992") === sw.hex;
                    return (
                      <button
                        key={sw.hex}
                        type="button"
                        className={`swatch-dot ${selected ? "selected" : ""}`}
                        style={{ background: sw.hex }}
                        title={sw.name}
                        onClick={async () => {
                          const updated = await updateStealthPreferences({ accentHex: sw.hex });
                          if (updated) onConfigUpdated(updated);
                        }}
                      >
                        {selected && <Icon name="check" size={16} />}
                      </button>
                    );
                  })}
                </div>
              </div>

              <div>
                <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", marginBottom: 8 }}>
                  <span style={{ fontSize: 11, fontWeight: 800, color: "var(--text-muted)" }}>TYPOGRAPHY</span>
                  <button className="site-nav-btn" style={{ fontSize: 11 }} onClick={() => customFontInputRef.current?.click()}>
                    + Upload .ttf/.otf
                  </button>
                </div>
                <div style={{ display: "flex", gap: 6, flexWrap: "wrap" }}>
                  {[
                    { id: "classic", label: "Rammetto + Sans" },
                    { id: "google_sans", label: "Google Sans" },
                    { id: "system", label: "System" },
                    { id: "custom", label: "Custom Font", disabled: !vaultConfig?.customFontDataUrl }
                  ].map((f) => (
                    <button
                      key={f.id}
                      disabled={f.disabled}
                      className={`site-nav-btn ${(vaultConfig?.fontChoice || "classic") === f.id ? "active" : ""}`}
                      onClick={async () => {
                        const updated = await updateStealthPreferences({ fontChoice: f.id });
                        if (updated) onConfigUpdated(updated);
                      }}
                    >
                      {f.label}
                    </button>
                  ))}
                </div>
              </div>
            </div>

            <span style={{ fontSize: 11, fontWeight: 800, letterSpacing: "0.08em", color: "var(--text-muted)" }}>SECURITY</span>
            <div className="settings-group-card">
              <div className="settings-row-item">
                <div>
                  <div style={{ fontWeight: 700, fontSize: 14 }}>Strict 2FA PIN Verify</div>
                  <div style={{ fontSize: 11, color: "var(--text-muted)" }}>Require scrambled keypad check before PIN edits or reset</div>
                </div>
                <button
                  type="button"
                  role="switch"
                  aria-checked={vaultConfig?.strictPinVerify !== false}
                  className="switch-btn"
                  onClick={async () => {
                    const updated = await updateStealthPreferences({ strictPinVerify: vaultConfig?.strictPinVerify === false });
                    if (updated) onConfigUpdated(updated);
                  }}
                >
                  <span className="switch-knob" />
                </button>
              </div>

              <div className="settings-row-item">
                <div>
                  <div style={{ fontWeight: 700, fontSize: 14 }}>Auto-Lock Grace Window</div>
                  <div style={{ fontSize: 11, color: "var(--text-muted)" }}>Returns to calculator after inactivity</div>
                </div>
                <select
                  className="field-select"
                  style={{ maxWidth: 140 }}
                  value={vaultConfig?.autoLockSeconds ?? 120}
                  onChange={async (e) => {
                    const updated = await updateStealthPreferences({ autoLockSeconds: Number(e.target.value) });
                    if (updated) onConfigUpdated(updated);
                  }}
                >
                  <option value={30}>30 seconds</option>
                  <option value={120}>2 minutes</option>
                  <option value={300}>5 minutes</option>
                  <option value={0}>Disabled</option>
                </select>
              </div>

              {vaultMode === "real" && (
                <div className="settings-row-item">
                  <div>
                    <div style={{ fontWeight: 700, fontSize: 14 }}>History Biometric Unlock</div>
                    <div style={{ fontSize: 11, color: "var(--text-muted)" }}>Discreet biometric trigger in History drawer</div>
                  </div>
                  <button
                    type="button"
                    role="switch"
                    aria-checked={Boolean(vaultConfig?.biometricEnabled)}
                    className="switch-btn"
                    onClick={async () => {
                      const next = !vaultConfig?.biometricEnabled;
                      const updated = next ? await enrollBiometricHistoryUnlock(vaultPinSecret) : await disableBiometricHistoryUnlock();
                      if (updated) onConfigUpdated(updated);
                    }}
                  >
                    <span className="switch-knob" />
                  </button>
                </div>
              )}

              <div className="settings-row-item">
                <div>
                  <div style={{ fontWeight: 700, fontSize: 14 }}>Privacy Blur Curtain</div>
                  <div style={{ fontSize: 11, color: "var(--text-muted)" }}>Masks screen on tab switch or window blur</div>
                </div>
                <button
                  type="button"
                  role="switch"
                  aria-checked={vaultConfig?.privacyBlur !== false}
                  className="switch-btn"
                  onClick={async () => {
                    const updated = await updateStealthPreferences({ privacyBlur: vaultConfig?.privacyBlur === false });
                    if (updated) onConfigUpdated(updated);
                  }}
                >
                  <span className="switch-knob" />
                </button>
              </div>
            </div>

            <span style={{ fontSize: 11, fontWeight: 800, letterSpacing: "0.08em", color: "var(--text-muted)" }}>MANAGE</span>
            <div className="settings-group-card">
              {vaultMode === "real" && (
                <>
                  <button
                    type="button"
                    className="settings-row-item settings-row-clickable"
                    onClick={() => (vaultConfig?.strictPinVerify !== false ? setPinGateMode("change_pin") : setShowChangePinModal(true))}
                  >
                    <div>
                      <div style={{ fontWeight: 700, fontSize: 14 }}>Change Access PIN</div>
                      <div style={{ fontSize: 11, color: "var(--text-muted)" }}>Update primary or Panic Shred PINs</div>
                    </div>
                    <span style={{ opacity: 0.5 }}>›</span>
                  </button>
                  <button type="button" className="settings-row-item settings-row-clickable" onClick={() => setShowDecoyModal(true)}>
                    <div>
                      <div style={{ fontWeight: 700, fontSize: 14 }}>Decoy Space &amp; Samples</div>
                      <div style={{ fontSize: 11, color: "var(--text-muted)" }}>
                        {vaultConfig?.decoyVerifier ? "Active · Seed sample packs or update Decoy PIN" : "Create plausible secondary decoy vault"}
                      </div>
                    </div>
                    <span style={{ opacity: 0.5 }}>›</span>
                  </button>
                </>
              )}
              <button type="button" className="settings-row-item settings-row-clickable" onClick={() => setShowRecycleModal(true)}>
                <div>
                  <div style={{ fontWeight: 700, fontSize: 14 }}>Recycle Bin ({trashedItems.length})</div>
                  <div style={{ fontSize: 11, color: "var(--text-muted)" }}>Restore soft-deleted files or shred forever</div>
                </div>
                <span style={{ opacity: 0.5 }}>›</span>
              </button>
              {vaultMode === "real" && (
                <button type="button" className="settings-row-item settings-row-clickable" onClick={() => setShowActivityModal(true)}>
                  <div>
                    <div style={{ fontWeight: 700, fontSize: 14 }}>Activity &amp; Intruder Logs ({activities.length + intruders.length})</div>
                    <div style={{ fontSize: 11, color: "var(--text-muted)" }}>Human-readable timeline &amp; failed trigger alerts</div>
                  </div>
                  <span style={{ opacity: 0.5 }}>›</span>
                </button>
              )}
              <button type="button" className="settings-row-item settings-row-clickable" onClick={onReplayTour}>
                <div>
                  <div style={{ fontWeight: 700, fontSize: 14 }}>Replay Welcome Tour</div>
                  <div style={{ fontSize: 11, color: "var(--text-muted)" }}>Review Secura locker concept &amp; recovery warning</div>
                </div>
                <span style={{ opacity: 0.5 }}>›</span>
              </button>
              <button type="button" className="settings-row-item settings-row-clickable" onClick={() => setAboutModalOpen(true)}>
                <div>
                  <div style={{ fontWeight: 700, fontSize: 14 }}>About Secura</div>
                  <div style={{ fontSize: 11, color: "var(--text-muted)" }}>v3.0 Zero-Knowledge WebCrypto + IndexedDB Engine</div>
                </div>
                <span style={{ opacity: 0.5 }}>›</span>
              </button>
            </div>

            <span style={{ fontSize: 11, fontWeight: 800, letterSpacing: "0.08em", color: "var(--text-muted)" }}>ACCOUNT</span>
            <div className="settings-group-card">
              <button type="button" className="settings-row-item settings-row-clickable" onClick={onLockVault}>
                <div style={{ fontWeight: 700, fontSize: 14 }}>Lock Vault Now</div>
                <Icon name="lock" size={16} />
              </button>
              {vaultMode === "real" && (
                <button
                  type="button"
                  className="settings-row-item settings-row-clickable"
                  style={{ color: "var(--danger)" }}
                  onClick={() => (vaultConfig?.strictPinVerify !== false ? setPinGateMode("wipe") : setPinGateMode("wipe_confirmed"))}
                >
                  <div style={{ fontWeight: 700, fontSize: 14 }}>Factory Reset App</div>
                  <Icon name="trash" size={16} />
                </button>
              )}
            </div>

            <div style={{ textAlign: "center", fontSize: 10, fontWeight: 800, letterSpacing: "0.1em", color: "var(--text-muted)", paddingBottom: 12 }}>
              SECURA PRIVACY PROTOCOL · v3.0
            </div>
          </div>
        )}
      </main>

      {/* Floating Expanding Pill Nav + Direct '+' FAB */}
      <div className="vault-floating-dock">
        <nav className="vault-floating-nav" aria-label="Vault navigation">
          {[
            { id: "home", label: "Home", icon: "home" },
            { id: "vault", label: "Vault", icon: "lock" },
            { id: "settings", label: "Settings", icon: "settings" }
          ].map((item) => {
            const active = tab === item.id;
            return (
              <button
                key={item.id}
                className={`vault-float-btn ${active ? "active" : ""}`}
                onClick={() => setTab(item.id)}
                aria-label={item.label}
              >
                <Icon name={item.icon} size={18} />
                {active && <span>{item.label}</span>}
              </button>
            );
          })}
        </nav>
        <button
          className="vault-add-fab"
          onClick={() => directAddInputRef.current?.click()}
          title="Add encrypted file"
          aria-label="Add encrypted file"
        >
          <Icon name="plus" size={22} />
        </button>
      </div>

      {/* Viewer & Dialogs */}
      {viewer && (
        <div className="modal-backdrop" onClick={closeViewer}>
          <div className="modal-card" onClick={(e) => e.stopPropagation()}>
            <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", marginBottom: 14 }}>
              <div>
                <h3 style={{ margin: 0 }}>{viewer.item.title || viewer.item.name}</h3>
                <span style={{ fontSize: 12, color: "var(--text-muted)" }}>
                  In-App {viewer.kind.toUpperCase()} Engine · Revokes automatically on close
                </span>
              </div>
              <div style={{ display: "flex", gap: 8 }}>
                {viewer.text !== null && (
                  <button className="btn-secondary" onClick={() => copyWithAutoWipe(viewer.text)}>
                    <Icon name="copy" size={16} /> Copy
                  </button>
                )}
                <button className="icon-btn" onClick={closeViewer} aria-label="Close preview">
                  <Icon name="close" size={18} />
                </button>
              </div>
            </div>
            <UniversalFormatBody viewer={viewer} />
          </div>
        </div>
      )}

      {moveTargetItem && (
        <div className="modal-backdrop" onClick={() => setMoveTargetItem(null)}>
          <div className="modal-card" style={{ maxWidth: 400 }} onClick={(e) => e.stopPropagation()}>
            <h3 style={{ marginTop: 0 }}>Move "{moveTargetItem.title}"</h3>
            <div style={{ display: "flex", flexDirection: "column", gap: 8 }}>
              {[{ id: "root", name: "Vault Root" }, ...folders].map((f) => (
                <button
                  key={f.id}
                  className={`btn-secondary`}
                  style={{ justifyContent: "flex-start" }}
                  onClick={async () => {
                    await moveVaultItemToFolder(moveTargetItem.id, vaultKey, f.id);
                    setMoveTargetItem(null);
                    await refreshVault();
                  }}
                >
                  <Icon name="folder" size={16} /> {f.name}
                </button>
              ))}
            </div>
          </div>
        </div>
      )}

      {showRecycleModal && (
        <RecycleBinModal
          trashedItems={trashedItems}
          onRestore={async (it) => {
            await restoreVaultItem(it.id, vaultKey);
            await refreshVault();
            pushToast(`Restored "${it.title}"`, "success");
          }}
          onShredForever={async (it) => {
            await deleteVaultItem(it.id);
            await refreshVault();
            pushToast("Shredded permanently", "info");
          }}
          onEmptyBin={async () => {
            for (const it of trashedItems) await deleteVaultItem(it.id);
            await refreshVault();
            pushToast("Recycle Bin emptied", "info");
          }}
          onClose={() => setShowRecycleModal(false)}
        />
      )}

      {showActivityModal && (
        <ActivityLogsModal
          activities={activities}
          intruders={intruders}
          vaultMode={vaultMode}
          onClearAll={async () => {
            await clearActivityLogs();
            await clearIntruderAttempts();
            await refreshVault();
          }}
          onClose={() => setShowActivityModal(false)}
        />
      )}

      {showDecoyModal && (
        <DecoySetupModal
          hasDecoy={Boolean(vaultConfig?.decoyVerifier)}
          onSaveDecoyPin={async (dPin) => {
            const updated = await setupVaultPins({
              realPin: vaultPinSecret,
              decoyPin: dPin,
              keepExistingPanic: true
            });
            onConfigUpdated(updated);
          }}
          onSeedSamples={async (dPin) => {
            await seedDecoySamples(dPin, vaultConfig?.decoySaltB64, true);
          }}
          onClose={() => setShowDecoyModal(false)}
        />
      )}

      {pinGateMode && pinGateMode !== "wipe_confirmed" && (
        <RandomizedPinVerifyModal
          title="Verify Current PIN"
          subtitle={pinGateMode === "wipe" ? "Confirm your Vault PIN before erasing all Secura data." : "Confirm your Vault PIN before updating credentials."}
          onClose={() => setPinGateMode(null)}
          onVerify={async (pin) => {
            const ok = await verifyRealPin(pin);
            if (!ok) return "Incorrect PIN. Try again.";
            const target = pinGateMode;
            setPinGateMode(null);
            if (target === "change_pin") setShowChangePinModal(true);
            else if (target === "wipe") setPinGateMode("wipe_confirmed");
            return null;
          }}
        />
      )}

      {pinGateMode === "wipe_confirmed" && (
        <div className="modal-backdrop" onClick={() => setPinGateMode(null)}>
          <div className="modal-card" style={{ maxWidth: 420 }} onClick={(e) => e.stopPropagation()}>
            <h3 style={{ marginTop: 0, color: "var(--danger)" }}>Factory Reset App?</h3>
            <p style={{ fontSize: 13, color: "var(--text-muted)" }}>
              This permanently shreds all encrypted files, passwords, folders, decoy space, and PIN settings.
            </p>
            <div style={{ display: "flex", gap: 10, justifyContent: "flex-end" }}>
              <button className="btn-secondary" onClick={() => setPinGateMode(null)}>Cancel</button>
              <button
                className="btn-danger"
                onClick={async () => {
                  await wipeVaultAll();
                  setPinGateMode(null);
                  onConfigUpdated(null);
                  onLockVault();
                }}
              >
                Shred Everything
              </button>
            </div>
          </div>
        </div>
      )}

      {showChangePinModal && (
        <div className="modal-backdrop" onClick={() => setShowChangePinModal(false)}>
          <div className="modal-card" style={{ maxWidth: 440 }} onClick={(e) => e.stopPropagation()}>
            <h3 style={{ marginTop: 0 }}>Update Vault PINs</h3>
            <form onSubmit={handleUpdatePins} style={{ display: "flex", flexDirection: "column", gap: 10 }}>
              <input type="password" className="field-input" placeholder="New Primary PIN (blank keeps existing)" value={newRealPin} onChange={(e) => setNewRealPin(e.target.value)} />
              <input type="password" className="field-input" placeholder="Decoy PIN (blank keeps existing)" value={newDecoyPin} onChange={(e) => setNewDecoyPin(e.target.value)} />
              <input type="password" className="field-input" placeholder="Panic Wipe PIN (optional)" value={newPanicPin} onChange={(e) => setNewPanicPin(e.target.value)} />
              <div style={{ display: "flex", gap: 10, justifyContent: "flex-end", marginTop: 6 }}>
                <button type="button" className="btn-secondary" onClick={() => setShowChangePinModal(false)}>Cancel</button>
                <button type="submit" className="btn-primary">Save PINs</button>
              </div>
            </form>
          </div>
        </div>
      )}

      {aboutModalOpen && (
        <div className="modal-backdrop" onClick={() => setAboutModalOpen(false)}>
          <div className="modal-card" style={{ maxWidth: 460 }} onClick={(e) => e.stopPropagation()}>
            <h3 style={{ marginTop: 0 }}>Secura Privacy Protocol v3.0</h3>
            <p style={{ fontSize: 13, color: "var(--text-muted)", lineHeight: 1.6 }}>
              Zero-knowledge offline encryption suite camouflaged cleanly as UnitCalc:
              <br />• PBKDF2-HMAC-SHA256 key derivation + AES-256-GCM 256 KiB chunked streaming
              <br />• Universal RAM-only media, PDF, code, JSON, CSV, archive &amp; hex inspection
              <br />• Password Vault, Decoy Vault, Scrambled 2FA Keypad &amp; Intruder Telemetry
            </p>
            <button className="btn-primary" onClick={() => setAboutModalOpen(false)}>Close</button>
          </div>
        </div>
      )}

      {isBlurred && (
        <div className="privacy-curtain" onClick={() => setIsBlurred(false)}>
          <Icon name="shield" size={48} />
          <h2 style={{ margin: 0 }}>Secura Privacy Curtain Active</h2>
          <p style={{ margin: 0, opacity: 0.75, maxWidth: 380 }}>
            Vault contents are obscured while the window is inactive. Click anywhere to resume or press Esc to lock.
          </p>
        </div>
      )}
    </div>
  );
}
