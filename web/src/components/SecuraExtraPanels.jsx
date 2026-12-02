import React, { useMemo, useState } from "react";
import { Icon } from "./Icons.jsx";
import { generateStrongPassword } from "../crypto/vaultCrypto.js";
import { decryptSecuraContainer, encryptToSecuraV2 } from "../crypto/securaFormat.js";

function shuffleDigits() {
  const arr = ["0", "1", "2", "3", "4", "5", "6", "7", "8", "9"];
  for (let i = arr.length - 1; i > 0; i--) {
    const j = Math.floor(Math.random() * (i + 1));
    [arr[i], arr[j]] = [arr[j], arr[i]];
  }
  return arr;
}

export function RandomizedPinVerifyModal({ title = "Verify Current PIN", subtitle, expectedLen = 4, onVerify, onClose }) {
  const digits = useMemo(() => shuffleDigits(), []);
  const [pin, setPin] = useState("");
  const [err, setErr] = useState("");
  const [busy, setBusy] = useState(false);

  async function submit(val) {
    if (busy || val.length < 4) return;
    setBusy(true);
    setErr("");
    try {
      const msg = await onVerify(val);
      if (msg) {
        setErr(msg);
        setPin("");
      }
    } finally {
      setBusy(false);
    }
  }

  function appendDigit(d) {
    if (busy || pin.length >= 12) return;
    const next = pin + d;
    setPin(next);
    setErr("");
    if (next.length === expectedLen) {
      submit(next);
    }
  }

  const slots = Math.max(expectedLen, Math.min(8, Math.max(4, pin.length + 1)));

  return (
    <div className="modal-backdrop" onClick={onClose}>
      <div className="modal-card" style={{ maxWidth: 420, textAlign: "center" }} onClick={(e) => e.stopPropagation()}>
        <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", marginBottom: 6 }}>
          <span className="pill pill-indigo">2FA Verification</span>
          <button className="icon-btn" onClick={onClose} aria-label="Close">
            <Icon name="close" size={18} />
          </button>
        </div>

        <div style={{ display: "flex", justifyContent: "center", margin: "8px 0" }}>
          <Icon name="locker" size={56} />
        </div>
        <h3 style={{ margin: "6px 0 4px" }}>{title}</h3>
        <p style={{ margin: "0 0 18px", fontSize: 13, color: "var(--text-muted)" }}>
          {subtitle || "Enter your current Vault PIN on the scrambled keypad to continue."}
        </p>

        <div style={{ display: "flex", justifyContent: "center", gap: 10, marginBottom: 12 }}>
          {Array.from({ length: slots }).map((_, idx) => {
            const filled = idx < pin.length;
            return (
              <div
                key={idx}
                style={{
                  width: 38,
                  height: 44,
                  borderRadius: 12,
                  border: `1.5px solid ${filled ? "var(--primary)" : "var(--border)"}`,
                  background: filled ? "var(--primary-soft)" : "var(--surface-alt)",
                  display: "flex",
                  alignItems: "center",
                  justifyContent: "center"
                }}
              >
                {filled && <span style={{ width: 9, height: 9, borderRadius: "50%", background: "var(--primary)" }} />}
              </div>
            );
          })}
        </div>

        {err && <div style={{ color: "var(--danger)", fontSize: 12, fontWeight: 700, marginBottom: 10 }}>{err}</div>}

        <div className="pin-grid-random">
          {digits.slice(0, 9).map((d) => (
            <button key={d} type="button" className="pin-circle-btn" onClick={() => appendDigit(d)}>
              {d}
            </button>
          ))}
          <button
            type="button"
            className="pin-circle-btn"
            style={{ fontSize: 13, color: "var(--primary)", borderColor: "transparent" }}
            disabled={pin.length < 4 || busy}
            onClick={() => submit(pin)}
          >
            Verify
          </button>
          <button type="button" className="pin-circle-btn" onClick={() => appendDigit(digits[9])}>
            {digits[9]}
          </button>
          <button
            type="button"
            className="pin-circle-btn"
            onClick={() => {
              setPin((p) => p.slice(0, -1));
              setErr("");
            }}
            aria-label="Backspace"
          >
            <Icon name="backspace" size={20} />
          </button>
        </div>
      </div>
    </div>
  );
}

export function PasswordVaultPanel({ passwords, onSavePassword, onDeletePassword, onCopySensitive }) {
  const [query, setQuery] = useState("");
  const [editorOpen, setEditorOpen] = useState(false);
  const [editing, setEditing] = useState(null);
  const [revealed, setRevealed] = useState({});

  const [siteName, setSiteName] = useState("");
  const [url, setUrl] = useState("");
  const [username, setUsername] = useState("");
  const [password, setPassword] = useState("");
  const [category, setCategory] = useState("Personal");
  const [notes, setNotes] = useState("");

  function openNew(item = null) {
    setEditing(item);
    setSiteName(item?.siteName || "");
    setUrl(item?.url || "");
    setUsername(item?.username || "");
    setPassword(item?.password || "");
    setCategory(item?.category || "Personal");
    setNotes(item?.notes || "");
    setEditorOpen(true);
  }

  async function handleSave(e) {
    e.preventDefault();
    if (!siteName.trim() || !password) return;
    await onSavePassword({
      id: editing?.id,
      siteName: siteName.trim(),
      url: url.trim(),
      username: username.trim(),
      password,
      category,
      notes: notes.trim()
    });
    setEditorOpen(false);
  }

  const filtered = useMemo(() => {
    const q = query.trim().toLowerCase();
    if (!q) return passwords;
    return passwords.filter((p) =>
      [p.siteName, p.username, p.url, p.category].some((f) => String(f || "").toLowerCase().includes(q))
    );
  }, [passwords, query]);

  return (
    <div style={{ display: "flex", flexDirection: "column", gap: 14 }}>
      <div style={{ display: "flex", gap: 10, flexWrap: "wrap", alignItems: "center" }}>
        <input
          type="search"
          className="field-input"
          style={{ flex: 1, minWidth: 220, borderRadius: 999 }}
          placeholder="Search websites, usernames, tags..."
          value={query}
          onChange={(e) => setQuery(e.target.value)}
        />
        <button className="btn-primary" style={{ borderRadius: 999 }} onClick={() => openNew()}>
          <Icon name="plus" size={16} /> Add Login
        </button>
      </div>

      {filtered.length === 0 ? (
        <div className="card" style={{ textAlign: "center", padding: 36, borderRadius: 24 }}>
          <h3 style={{ margin: "0 0 6px" }}>No Encrypted Logins Yet</h3>
          <p style={{ margin: "0 0 14px", fontSize: 13, color: "var(--text-muted)" }}>
            Store website URLs, usernames, TOTP hints, and strong passwords locally inside AES-256-GCM storage.
          </p>
          <button className="btn-primary" style={{ borderRadius: 999 }} onClick={() => openNew()}>
            Save First Credential
          </button>
        </div>
      ) : (
        <div className="vault-grid">
          {filtered.map((item) => {
            const isShown = Boolean(revealed[item.id]);
            return (
              <div key={item.id} className="vault-item-card">
                <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", gap: 8 }}>
                  <div>
                    <div style={{ fontWeight: 700, fontSize: 15 }}>{item.siteName}</div>
                    {item.url && <div style={{ fontSize: 11, color: "var(--primary)" }}>{item.url}</div>}
                  </div>
                  <span className="pill pill-indigo">{item.category || "Login"}</span>
                </div>

                <div style={{ fontSize: 13, color: "var(--text-muted)" }}>
                  User: <strong style={{ color: "var(--text)" }}>{item.username || "—"}</strong>
                </div>

                <div className="terminal-box" style={{ padding: "8px 12px", fontSize: 12, display: "flex", justifyContent: "space-between", alignItems: "center" }}>
                  <span>{isShown ? item.password : "••••••••••••"}</span>
                  <button
                    type="button"
                    style={{ background: "none", border: "none", color: "#93c5fd", cursor: "pointer", fontSize: 11, fontWeight: 700 }}
                    onClick={() => setRevealed((r) => ({ ...r, [item.id]: !isShown }))}
                  >
                    {isShown ? "Hide" : "Reveal"}
                  </button>
                </div>

                <div style={{ display: "flex", gap: 6, flexWrap: "wrap", marginTop: "auto" }}>
                  {item.username && (
                    <button className="btn-secondary" style={{ flex: 1, fontSize: 11, padding: "6px 10px" }} onClick={() => onCopySensitive(item.username)}>
                      Copy User
                    </button>
                  )}
                  <button className="btn-primary" style={{ flex: 1, fontSize: 11, padding: "6px 10px" }} onClick={() => onCopySensitive(item.password)}>
                    Copy Pass
                  </button>
                  <button className="btn-secondary" style={{ fontSize: 11, padding: "6px 10px" }} onClick={() => openNew(item)}>
                    Edit
                  </button>
                  <button className="icon-btn" style={{ width: 32, height: 32 }} onClick={() => onDeletePassword(item.id)} aria-label="Delete login">
                    <Icon name="trash" size={14} />
                  </button>
                </div>
              </div>
            );
          })}
        </div>
      )}

      {editorOpen && (
        <div className="modal-backdrop" onClick={() => setEditorOpen(false)}>
          <div className="modal-card" style={{ maxWidth: 480 }} onClick={(e) => e.stopPropagation()}>
            <h3 style={{ marginTop: 0 }}>{editing ? "Edit Saved Login" : "Add Encrypted Login"}</h3>
            <form onSubmit={handleSave} style={{ display: "flex", flexDirection: "column", gap: 10 }}>
              <input className="field-input" required placeholder="Service / Website Name" value={siteName} onChange={(e) => setSiteName(e.target.value)} />
              <input className="field-input" placeholder="URL (e.g. https://github.com)" value={url} onChange={(e) => setUrl(e.target.value)} />
              <input className="field-input" placeholder="Username / Email" value={username} onChange={(e) => setUsername(e.target.value)} />
              <div style={{ display: "flex", gap: 8 }}>
                <input className="field-input" style={{ flex: 1 }} required placeholder="Password" value={password} onChange={(e) => setPassword(e.target.value)} />
                <button type="button" className="btn-secondary" onClick={() => setPassword(generateStrongPassword(20))}>
                  Generate
                </button>
              </div>
              <select className="field-select" value={category} onChange={(e) => setCategory(e.target.value)}>
                {["Personal", "Work", "Banking", "Social", "Dev"].map((c) => (
                  <option key={c} value={c}>{c}</option>
                ))}
              </select>
              <textarea className="field-input" rows={3} placeholder="Recovery hints / Notes" value={notes} onChange={(e) => setNotes(e.target.value)} />
              <div style={{ display: "flex", gap: 10, justifyContent: "flex-end", marginTop: 6 }}>
                <button type="button" className="btn-secondary" onClick={() => setEditorOpen(false)}>Cancel</button>
                <button type="submit" className="btn-primary">Encrypt &amp; Save</button>
              </div>
            </form>
          </div>
        </div>
      )}
    </div>
  );
}

export function TextCipherLabCard({ onCopySensitive, pushToast }) {
  const [inputText, setInputText] = useState("");
  const [pass, setPass] = useState("");
  const [outputText, setOutputText] = useState("");

  async function handleEncryptText() {
    if (!inputText || !pass) return;
    const { blob } = await encryptToSecuraV2(
      new TextEncoder().encode(inputText),
      pass,
      { name: "msg.txt", mime: "text/plain", kind: "text" }
    );
    const bytes = new Uint8Array(await blob.arrayBuffer());
    let bin = "";
    for (let i = 0; i < bytes.length; i++) bin += String.fromCharCode(bytes[i]);
    setOutputText("SECURA_MSG:" + btoa(bin));
  }

  async function handleDecryptText() {
    if (!inputText.includes("SECURA_MSG:") || !pass) return;
    try {
      const b64 = inputText.trim().split("SECURA_MSG:")[1];
      const bin = atob(b64);
      const bytes = new Uint8Array(bin.length);
      for (let i = 0; i < bin.length; i++) bytes[i] = bin.charCodeAt(i);
      const res = await decryptSecuraContainer(bytes, pass);
      setOutputText(await res.blob.text());
    } catch {
      pushToast("Invalid password or malformed block", "error");
    }
  }

  return (
    <div className="card" style={{ borderRadius: 24, display: "flex", flexDirection: "column", gap: 10 }}>
      <h3 style={{ margin: 0 }}>Text Cipher Lab</h3>
      <p style={{ margin: 0, fontSize: 13, color: "var(--text-muted)" }}>
        Armored AES-256-GCM message blocks (<code className="mono">SECURA_MSG:...</code>) safe for chat or email.
      </p>
      <textarea className="field-input" rows={3} placeholder="Plain message or SECURA_MSG:... block" value={inputText} onChange={(e) => setInputText(e.target.value)} />
      <input type="password" className="field-input" placeholder="Shared secret password" value={pass} onChange={(e) => setPass(e.target.value)} />
      <div style={{ display: "flex", gap: 8 }}>
        <button className="btn-primary" style={{ flex: 1 }} disabled={!inputText || !pass} onClick={handleEncryptText}>
          Encrypt Block
        </button>
        <button className="btn-secondary" style={{ flex: 1 }} disabled={!inputText.includes("SECURA_MSG:") || !pass} onClick={handleDecryptText}>
          Decrypt Block
        </button>
      </div>
      {outputText && (
        <div className="terminal-box" style={{ fontSize: 11, wordBreak: "break-all", cursor: "pointer" }} onClick={() => onCopySensitive(outputText)}>
          {outputText}
        </div>
      )}
    </div>
  );
}

export function RecycleBinModal({ trashedItems, onRestore, onShredForever, onEmptyBin, onClose }) {
  return (
    <div className="modal-backdrop" onClick={onClose}>
      <div className="modal-card" style={{ maxWidth: 560 }} onClick={(e) => e.stopPropagation()}>
        <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", marginBottom: 14 }}>
          <h3 style={{ margin: 0 }}>Recycle Bin ({trashedItems.length})</h3>
          <div style={{ display: "flex", gap: 8 }}>
            {trashedItems.length > 0 && (
              <button className="btn-danger" style={{ padding: "6px 12px", fontSize: 12 }} onClick={onEmptyBin}>
                Empty Bin
              </button>
            )}
            <button className="icon-btn" onClick={onClose} aria-label="Close"><Icon name="close" size={18} /></button>
          </div>
        </div>
        {trashedItems.length === 0 ? (
          <p style={{ color: "var(--text-muted)", textAlign: "center", padding: 24 }}>Recycle Bin is empty.</p>
        ) : (
          <div style={{ display: "flex", flexDirection: "column", gap: 8 }}>
            {trashedItems.map((it) => (
              <div key={it.id} style={{ display: "flex", justifyContent: "space-between", alignItems: "center", padding: "10px 14px", background: "var(--surface-alt)", borderRadius: 14 }}>
                <div style={{ overflow: "hidden" }}>
                  <div style={{ fontWeight: 700, fontSize: 13 }}>{it.title || it.name}</div>
                  <div style={{ fontSize: 11, color: "var(--text-muted)" }}>Recoverable encrypted entry</div>
                </div>
                <div style={{ display: "flex", gap: 8 }}>
                  <button className="btn-secondary" style={{ padding: "6px 12px", fontSize: 12 }} onClick={() => onRestore(it)}>Restore</button>
                  <button className="btn-danger" style={{ padding: "6px 12px", fontSize: 12 }} onClick={() => onShredForever(it)}>Shred</button>
                </div>
              </div>
            ))}
          </div>
        )}
      </div>
    </div>
  );
}

export function ActivityLogsModal({ activities, intruders, vaultMode, onClearAll, onClose }) {
  const [filter, setFilter] = useState("ALL");
  const rows = useMemo(() => {
    const merged = [
      ...activities,
      ...intruders.map((e) => ({
        id: e.id,
        timestamp: e.timestamp,
        category: "SECURITY",
        title: e.reason,
        description: `Trigger fingerprint ${e.fingerprint}`,
        severity: "alert"
      }))
    ].sort((a, b) => new Date(b.timestamp) - new Date(a.timestamp));
    return merged.filter((r) => filter === "ALL" || r.category === filter || (filter === "ALERTS" && r.severity === "alert"));
  }, [activities, intruders, filter]);

  return (
    <div className="modal-backdrop" onClick={onClose}>
      <div className="modal-card" style={{ maxWidth: 640 }} onClick={(e) => e.stopPropagation()}>
        <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", marginBottom: 12 }}>
          <h3 style={{ margin: 0 }}>Activity &amp; Security Timeline</h3>
          <div style={{ display: "flex", gap: 8 }}>
            {vaultMode === "real" && rows.length > 0 && (
              <button className="btn-secondary" style={{ padding: "6px 12px", fontSize: 12 }} onClick={onClearAll}>Clear</button>
            )}
            <button className="icon-btn" onClick={onClose}><Icon name="close" size={18} /></button>
          </div>
        </div>
        <div style={{ display: "flex", gap: 6, marginBottom: 12 }}>
          {[
            { id: "ALL", label: "All Events" },
            { id: "ALERTS", label: "Intruder Alerts" },
            { id: "VAULT", label: "Vault Actions" }
          ].map((f) => (
            <button
              key={f.id}
              className={`site-nav-btn ${filter === f.id ? "active" : ""}`}
              style={{ fontSize: 12, padding: "6px 12px" }}
              onClick={() => setFilter(f.id)}
            >
              {f.label}
            </button>
          ))}
        </div>
        {rows.length === 0 ? (
          <p style={{ color: "var(--text-muted)", textAlign: "center", padding: 24 }}>No security events recorded.</p>
        ) : (
          <div style={{ display: "flex", flexDirection: "column", gap: 8 }}>
            {rows.map((ev) => (
              <div
                key={ev.id}
                style={{
                  background: ev.severity === "alert" ? "var(--danger-soft)" : "var(--surface-alt)",
                  color: ev.severity === "alert" ? "var(--danger)" : "var(--text)",
                  padding: "10px 14px",
                  borderRadius: 14
                }}
              >
                <div style={{ display: "flex", justifyContent: "space-between", fontWeight: 700, fontSize: 13 }}>
                  <span>{ev.title}</span>
                  <span style={{ fontSize: 11, opacity: 0.75 }}>{new Date(ev.timestamp).toLocaleString()}</span>
                </div>
                <div style={{ fontSize: 12, opacity: 0.85, marginTop: 2 }}>{ev.description}</div>
              </div>
            ))}
          </div>
        )}
      </div>
    </div>
  );
}

export function DecoySetupModal({ hasDecoy, onSaveDecoyPin, onSeedSamples, onClose }) {
  const [decoyPin, setDecoyPin] = useState("");
  const [msg, setMsg] = useState("");
  const [err, setErr] = useState("");

  async function save(seedExtra = false) {
    setErr("");
    setMsg("");
    if (decoyPin.trim().length < 4) {
      setErr("Decoy PIN must be at least 4 characters.");
      return;
    }
    try {
      await onSaveDecoyPin(decoyPin.trim(), seedExtra);
      if (seedExtra) {
        await onSeedSamples(decoyPin.trim());
        setMsg("Added realistic sample grocery, study & budget files to Decoy space.");
      } else {
        onClose();
      }
    } catch (e) {
      setErr(e.message || "Failed to save Decoy PIN.");
    }
  }

  return (
    <div className="modal-backdrop" onClick={onClose}>
      <div className="modal-card" style={{ maxWidth: 440 }} onClick={(e) => e.stopPropagation()}>
        <h3 style={{ marginTop: 0 }}>Decoy Space Setup</h3>
        <p style={{ fontSize: 13, color: "var(--text-muted)" }}>
          {hasDecoy
            ? "Decoy PIN is configured. Enter your Decoy PIN below to update it or populate extra realistic sample files."
            : "Set a secondary Decoy PIN. Entering Decoy PIN + '=' opens an isolated workspace with harmless notes & spreadsheets."}
        </p>
        <input
          type="password"
          className="field-input"
          placeholder="Decoy PIN (min 4 digits)"
          value={decoyPin}
          onChange={(e) => setDecoyPin(e.target.value)}
        />
        {err && <div style={{ color: "var(--danger)", fontSize: 12, marginTop: 6 }}>{err}</div>}
        {msg && <div style={{ color: "var(--success)", fontSize: 12, marginTop: 6 }}>{msg}</div>}
        <div style={{ display: "flex", gap: 8, marginTop: 14 }}>
          <button className="btn-secondary" style={{ flex: 1 }} onClick={() => save(true)}>Seed Samples</button>
          <button className="btn-primary" style={{ flex: 1 }} onClick={() => save(false)}>Save Decoy</button>
        </div>
      </div>
    </div>
  );
}
