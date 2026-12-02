import React, { useState } from "react";
import { Icon } from "../components/Icons.jsx";
import { inspectSecuraContainer } from "../crypto/securaFormat.js";

const ROUTES = [
  { path: "/", label: "Overview" },
  { path: "/security", label: "Security & Spec" },
  { path: "/docs", label: "Docs" },
  { path: "/downloads", label: "Downloads" }
];

export function WebsitePages({ route, navigate, theme, setTheme, installPrompt, onTriggerInstall }) {
  return (
    <div className="site-shell">
      <header className="site-header">
        <div className="site-header-inner">
          <a
            href="/"
            className="brand-link"
            onClick={(e) => {
              e.preventDefault();
              navigate("/");
            }}
          >
            <img src="/icons/secura-192.png" alt="Secura logo" width={34} height={34} style={{ borderRadius: 10 }} />
            <span>Secura</span>
            <span className="pill pill-indigo">v3.0</span>
          </a>

          <nav className="site-nav" aria-label="Primary navigation">
            {ROUTES.map((item) => (
              <button
                key={item.path}
                className={`site-nav-btn ${route === item.path ? "active" : ""}`}
                onClick={() => navigate(item.path)}
              >
                {item.label}
              </button>
            ))}
          </nav>

          <div style={{ display: "flex", alignItems: "center", gap: 10 }}>
            <button
              className="icon-btn"
              title={`Theme: ${theme}`}
              aria-label="Toggle theme"
              onClick={() => setTheme(theme === "dark" ? "light" : "dark")}
            >
              <Icon name={theme === "dark" ? "sun" : "moon"} size={18} />
            </button>
            <button className="btn-primary" onClick={() => navigate("/app")}>
              <Icon name="calculator" size={18} />
              Open Calculator Vault
            </button>
          </div>
        </div>
      </header>

      <main className="site-main">
        {route === "/" && <OverviewSection navigate={navigate} />}
        {route === "/security" && <SecuritySection />}
        {route === "/docs" && <DocsSection navigate={navigate} />}
        {route === "/downloads" && (
          <DownloadsSection
            navigate={navigate}
            installPrompt={installPrompt}
            onTriggerInstall={onTriggerInstall}
          />
        )}
      </main>

      <footer className="site-footer">
        <div className="site-footer-inner">
          <div style={{ display: "flex", alignItems: "center", gap: 10 }}>
            <img src="/icons/secura-192.png" alt="" width={22} height={22} style={{ borderRadius: 6 }} />
            <strong>Secura Privacy Ecosystem</strong>
            <span>· 100% Client-Side Zero-Knowledge Cryptography</span>
          </div>
          <div style={{ display: "flex", gap: 16 }}>
            <button className="site-nav-btn" onClick={() => navigate("/security")}>
              .secura v2 Spec
            </button>
            <button className="site-nav-btn" onClick={() => navigate("/docs")}>
              User Guide
            </button>
            <button className="site-nav-btn" onClick={() => navigate("/app")}>
              Launch /app
            </button>
          </div>
        </div>
      </footer>
    </div>
  );
}

function OverviewSection({ navigate }) {
  return (
    <>
      <section className="hero-split">
        <div>
          <span className="pill pill-emerald">Zero Servers · Zero Telemetry · AES-256-GCM</span>
          <h1 className="hero-title">
            Zero-Knowledge Vault.
            <br />
            Camouflaged as a Daily Calculator.
          </h1>
          <p className="hero-subtitle">
            Secura v3 pairs an expressive, Unitto-inspired scientific calculator and unit converter with a
            hardware-grade encrypted vault. Enter ordinary math anytime; enter your secret PIN followed by{" "}
            <code className="mono">=</code> to unlock your real or decoy workspace across Web PWA and Native Android.
          </p>
          <div style={{ display: "flex", gap: 12, flexWrap: "wrap" }}>
            <button className="btn-primary" onClick={() => navigate("/app")}>
              <Icon name="calculator" size={18} />
              Launch Disguised App (/app)
            </button>
            <button className="btn-secondary" onClick={() => navigate("/security")}>
              <Icon name="shield" size={18} />
              Inspect .secura v2 Spec
            </button>
            <button className="btn-secondary" onClick={() => navigate("/downloads")}>
              <Icon name="smartphone" size={18} />
              Get Android & PWA
            </button>
          </div>
        </div>

        <div className="card" style={{ padding: 20, background: "var(--surface)" }}>
          <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", marginBottom: 14 }}>
            <div style={{ display: "flex", alignItems: "center", gap: 10 }}>
              <img src="/icons/calc-192.png" width={36} height={36} alt="UnitCalc disguise icon" style={{ borderRadius: 10 }} />
              <div>
                <div style={{ fontWeight: 800, fontSize: 15 }}>UnitCalc Disguise Layer</div>
                <div style={{ fontSize: 12, color: "var(--text-muted)" }}>Calculator · 15+ Unit Categories · Date · BMI</div>
              </div>
            </div>
            <span className="pill pill-indigo">Stealth Mode</span>
          </div>

          <div className="terminal-box">
            <div>&gt; Input: 245 * sin(30) + 100   =&gt; 222.5</div>
            <div>&gt; Input: [REAL_PIN] =          =&gt; PBKDF2-SHA256 (310,000 iters)</div>
            <div>&gt; Unsealing Real Vault...    [AES-256-GCM OK]</div>
            <div>&gt; Input: [DECOY_PIN] =         =&gt; Opens Independent Decoy Vault</div>
            <div>&gt; Input: [PANIC_PIN] =         =&gt; Scrubs Keys &amp; Resets Display to 0</div>
          </div>

          <div style={{ display: "grid", gridTemplateColumns: "repeat(3, 1fr)", gap: 10, marginTop: 14 }}>
            <div style={{ background: "var(--surface-alt)", padding: 12, borderRadius: 12 }}>
              <div style={{ fontSize: 11, color: "var(--text-muted)", fontWeight: 700 }}>KDF</div>
              <div style={{ fontWeight: 800, fontSize: 13 }}>310k PBKDF2</div>
            </div>
            <div style={{ background: "var(--surface-alt)", padding: 12, borderRadius: 12 }}>
              <div style={{ fontSize: 11, color: "var(--text-muted)", fontWeight: 700 }}>STREAMING</div>
              <div style={{ fontWeight: 800, fontSize: 13 }}>256 KiB Chunks</div>
            </div>
            <div style={{ background: "var(--surface-alt)", padding: 12, borderRadius: 12 }}>
              <div style={{ fontSize: 11, color: "var(--text-muted)", fontWeight: 700 }}>NETWORK</div>
              <div style={{ fontWeight: 800, fontSize: 13, color: "var(--success)" }}>0 Bytes Sent</div>
            </div>
          </div>
        </div>
      </section>

      <section className="grid-3">
        <div className="card">
          <div className="pill pill-indigo" style={{ marginBottom: 12 }}>Camouflage Architecture</div>
          <h3 style={{ margin: "0 0 8px" }}>Authentic Utility First</h3>
          <p style={{ margin: 0, fontSize: 14, color: "var(--text-muted)", lineHeight: 1.6 }}>
            Inspired by the ergonomics of Unitto, <code className="mono">/app</code> and the Android app ship a complete scientific calculator,
            currency &amp; unit converter, date calculator, time-zone slider, and BMI calculator—without storing a single vault hint on screen.
          </p>
        </div>

        <div className="card">
          <div className="pill pill-emerald" style={{ marginBottom: 12 }}>Dual-Key Deniability</div>
          <h3 style={{ margin: "0 0 8px" }}>Real, Decoy &amp; Panic PINs</h3>
          <p style={{ margin: 0, fontSize: 14, color: "var(--text-muted)", lineHeight: 1.6 }}>
            Unlike fake error screens, Secura's Decoy PIN derives an independent cryptographic workspace stocked with
            realistic harmless notes and media. Optional Panic PIN wipes keys and contents silently.
          </p>
        </div>

        <div className="card">
          <div className="pill pill-amber" style={{ marginBottom: 12 }}>Anti-Forensic UX</div>
          <h3 style={{ margin: "0 0 8px" }}>In-Memory Zero-Leak Viewer</h3>
          <p style={{ margin: 0, fontSize: 14, color: "var(--text-muted)", lineHeight: 1.6 }}>
            Inspect photos, videos, audio, PDFs, and Markdown notes directly from AES-256-GCM memory streams—with
            privacy blur curtains, auto-lock timers, clipboard auto-wipe, and Android FLAG_SECURE protection.
          </p>
        </div>
      </section>

      <section className="card">
        <h2 style={{ margin: "0 0 14px" }}>Architecture &amp; Capability Comparison</h2>
        <div style={{ overflowX: "auto" }}>
          <table className="spec-table">
            <thead>
              <tr>
                <th>Capability</th>
                <th>Typical Store Hiders</th>
                <th>Legacy Secura v1/v2</th>
                <th>Secura v3 Ecosystem</th>
              </tr>
            </thead>
            <tbody>
              <tr>
                <td>File Protection</td>
                <td>Filename rename / <code className="mono">.nomedia</code></td>
                <td>Full-buffer AES-GCM (100k KDF)</td>
                <td><strong>Chunked streaming .secura v2 (310k PBKDF2 + AAD)</strong></td>
              </tr>
              <tr>
                <td>Filename &amp; Type Privacy</td>
                <td>Exposed on filesystem</td>
                <td>Exposed on <code className="mono">.secura</code> filename</td>
                <td><strong>Encrypted inside JSON header block</strong></td>
              </tr>
              <tr>
                <td>Plausible Deniability</td>
                <td>Mock alert or single PIN</td>
                <td>Stub state (unwired)</td>
                <td><strong>Independent Dual-Key Decoy Vault + Panic Wipe PIN</strong></td>
              </tr>
              <tr>
                <td>Server Exposure</td>
                <td>Ad SDKs &amp; cloud tracking</td>
                <td>Django/Node metadata + server keys</td>
                <td><strong>100% client-side offline (0 servers, 0 trackers)</strong></td>
              </tr>
              <tr>
                <td>Cross-Platform Parity</td>
                <td>Android only</td>
                <td>Web only (mobile deleted)</td>
                <td><strong>Interoperable Web PWA + Native Android Kotlin Compose</strong></td>
              </tr>
            </tbody>
          </table>
        </div>
      </section>
    </>
  );
}

function SecuritySection() {
  const [inspection, setInspection] = useState(null);
  const [inspectFileName, setInspectFileName] = useState("");

  async function handleInspectFile(file) {
    if (!file) return;
    const head = new Uint8Array(await file.slice(0, 64).arrayBuffer());
    const result = inspectSecuraContainer(head);
    result.totalBytes = file.size;
    setInspectFileName(file.name);
    setInspection(result);
  }

  return (
    <>
      <div className="card">
        <span className="pill pill-indigo">Cryptographic Architecture</span>
        <h1 style={{ margin: "10px 0 12px" }}>The <code className="mono">.secura</code> v2 Portable Container Spec</h1>
        <p style={{ margin: "0 0 18px", color: "var(--text-muted)", lineHeight: 1.65 }}>
          Every exported file or note is wrapped in a self-describing, cross-platform binary envelope. Files encrypted in
          the Web PWA decrypt identically inside the Native Android Kotlin app and vice versa. Legacy v1 files
          (<code className="mono">[16B Salt][12B IV][Ciphertext]</code>) remain readable automatically.
        </p>

        <div className="terminal-box">
          <div>+-----------------------------------------------------------------------------------+</div>
          <div>| [0..3] Magic "SEC2" | [4] Ver=2 | [5] KDF=1 (PBKDF2) | [6] Cipher=1 | [7] Flags   |</div>
          <div>| [8..11] Iterations (uint32 BE, 310000) | [12..15] ChunkSize (uint32 BE, 262144)   |</div>
          <div>| [16..31] 16-Byte CSPRNG Salt           | [32..43] 12-Byte Base Nonce              |</div>
          <div>+-----------------------------------------------------------------------------------+</div>
          <div>| [44..47] MetaLen | Encrypted JSON Header (name, mime, kind, size, createdAt)     |</div>
          <div>| Payload Chunks 1..N: [4B CipherLen][1B isFinal][AES-256-GCM + AAD(prefix||i||end)]|</div>
          <div>+-----------------------------------------------------------------------------------+</div>
        </div>
      </div>

      <div className="grid-2">
        <div className="card">
          <h3 style={{ marginTop: 0 }}>Interactive Container Inspector</h3>
          <p style={{ fontSize: 14, color: "var(--text-muted)", lineHeight: 1.5 }}>
            Inspect any <code className="mono">.secura</code> file locally in your browser without entering a password.
            Verifies container magic, version, KDF parameters, salt, and nonce layout.
          </p>
          <label className="btn-secondary" style={{ cursor: "pointer", marginTop: 8 }}>
            <Icon name="file" size={18} />
            {inspectFileName || "Select .secura Container"}
            <input
              type="file"
              style={{ display: "none" }}
              onChange={(e) => handleInspectFile(e.target.files?.[0])}
            />
          </label>
          {inspection && (
            <div className="terminal-box" style={{ marginTop: 14 }}>
              <div>File: {inspectFileName}</div>
              <div>Format: {inspection.format} (v{inspection.version})</div>
              <div>KDF: {inspection.kdf || "N/A"} ({inspection.iterations || "-"} iters)</div>
              <div>Cipher: {inspection.cipher || "Unknown"}</div>
              <div>Chunk Size: {inspection.chunkSize ? `${inspection.chunkSize} B` : "Single Block"}</div>
              <div>Salt (hex): {inspection.saltHex || "-"}</div>
              <div>Base Nonce (hex): {inspection.baseNonceHex || "-"}</div>
              <div>Total Size: {inspection.totalBytes.toLocaleString()} bytes</div>
            </div>
          )}
        </div>

        <div className="card">
          <h3 style={{ marginTop: 0 }}>Threat Model &amp; Defenses</h3>
          <ul style={{ margin: 0, paddingLeft: 18, lineHeight: 1.75, fontSize: 14, color: "var(--text-muted)" }}>
            <li>
              <strong>Device Inspection / Casual Snooping:</strong> Launching <code className="mono">/app</code> or the
              Android app exposes only a functional calculator and unit converter.
            </li>
            <li>
              <strong>Coercion / Duress Unlock:</strong> Enter your secondary Decoy PIN + <code className="mono">=</code>{" "}
              to open an authentic decoy vault while Real Vault keys remain un-derived.
            </li>
            <li>
              <strong>Chunk Truncation / Reordering:</strong> Every chunk binds{" "}
              <code className="mono">prefix || chunkIndex || isFinal</code> into AES-GCM Additional Authenticated Data (AAD).
            </li>
            <li>
              <strong>Memory &amp; Clipboard Residue:</strong> Keys stay non-extractable in RAM only while unlocked;
              copied secrets schedule automatic clipboard clearing; Android enables <code className="mono">FLAG_SECURE</code>.
            </li>
          </ul>
        </div>
      </div>
    </>
  );
}

function DocsSection({ navigate }) {
  return (
    <div className="card" style={{ display: "flex", flexDirection: "column", gap: 22 }}>
      <div>
        <span className="pill pill-indigo">Documentation</span>
        <h1 style={{ margin: "10px 0 6px" }}>Quick Start &amp; Operational Manual</h1>
        <p style={{ margin: 0, color: "var(--text-muted)" }}>
          Everything needed to configure stealth PIN triggers, manage dual vaults, and exchange <code className="mono">.secura</code> containers.
        </p>
      </div>

      <div className="grid-2">
        <div style={{ background: "var(--surface-alt)", padding: 18, borderRadius: 16 }}>
          <h3 style={{ marginTop: 0 }}>1. First-Time Stealth Setup</h3>
          <ol style={{ margin: 0, paddingLeft: 18, fontSize: 14, lineHeight: 1.7, color: "var(--text-muted)" }}>
            <li>Open <button className="site-nav-btn" style={{ padding: "2px 6px", color: "var(--primary)" }} onClick={() => navigate("/app")}>/app</button> (or launch the Android <strong>UnitCalc</strong> app).</li>
            <li>Open the top banner or tap <strong>Settings → Privacy Lock Setup</strong> (hidden automatically after setup!).</li>
            <li>Set your <strong>Real Vault PIN</strong> (min 4 digits), an optional <strong>Decoy PIN</strong>, and an optional <strong>Panic Wipe PIN</strong>.</li>
            <li>From then on, type your PIN on the calculator keypad and press <code className="mono">=</code> to unlock silently.</li>
          </ol>
        </div>

        <div style={{ background: "var(--surface-alt)", padding: 18, borderRadius: 16 }}>
          <h3 style={{ marginTop: 0 }}>2. Secret Gesture &amp; Panic Controls</h3>
          <ul style={{ margin: 0, paddingLeft: 18, fontSize: 14, lineHeight: 1.7, color: "var(--text-muted)" }}>
            <li><strong>Re-open Vault PIN Settings later:</strong> Tap <em>UnitCalc v3.0</em> 5 times inside Calculator Settings → About, or manage directly inside your unlocked Real Vault.</li>
            <li><strong>Instant Lock:</strong> Press <code className="mono">Esc</code> or click Lock in the Vault header to scrub RAM keys and reset the calculator to <code className="mono">0</code>.</li>
            <li><strong>Android Shake / Face-Down Lock:</strong> Accelerometer detects vigorous shake or screen-down placement and locks immediately.</li>
          </ul>
        </div>
      </div>

      <div style={{ background: "var(--surface-alt)", padding: 18, borderRadius: 16 }}>
        <h3 style={{ marginTop: 0 }}>3. Physical Keyboard Shortcuts (Web Calculator)</h3>
        <div className="grid-3" style={{ fontSize: 13 }}>
          <div><code className="mono">0-9 .</code> — Digits &amp; decimal</div>
          <div><code className="mono">+ - * / ^ %</code> — Arithmetic operators</div>
          <div><code className="mono">Enter</code> or <code className="mono">=</code> — Evaluate / Check Trigger</div>
          <div><code className="mono">Backspace</code> — Delete token</div>
          <div><code className="mono">Escape</code> — All Clear (AC) / Panic Lock in Vault</div>
          <div><code className="mono">( )</code> — Group expressions</div>
        </div>
      </div>
    </div>
  );
}

function DownloadsSection({ navigate, installPrompt, onTriggerInstall }) {
  return (
    <div className="grid-2">
      <div className="card" style={{ display: "flex", flexDirection: "column", gap: 14 }}>
        <div style={{ display: "flex", alignItems: "center", gap: 12 }}>
          <img src="/icons/calc-192.png" width={48} height={48} alt="UnitCalc PWA Icon" style={{ borderRadius: 14 }} />
          <div>
            <h2 style={{ margin: 0 }}>Web &amp; Desktop PWA</h2>
            <span style={{ fontSize: 13, color: "var(--text-muted)" }}>Installs as "UnitCalc" · Works 100% offline</span>
          </div>
        </div>
        <p style={{ margin: 0, fontSize: 14, color: "var(--text-muted)", lineHeight: 1.6 }}>
          Install the Progressive Web App directly from Chrome, Edge, or Safari. Launches straight into{" "}
          <code className="mono">/app</code> with calculator home-screen icons and service-worker offline caching.
        </p>
        <div style={{ display: "flex", gap: 10, flexWrap: "wrap", marginTop: "auto" }}>
          {installPrompt ? (
            <button className="btn-primary" onClick={onTriggerInstall}>
              <Icon name="download" size={18} />
              Install UnitCalc PWA
            </button>
          ) : (
            <button className="btn-primary" onClick={() => navigate("/app")}>
              <Icon name="calculator" size={18} />
              Launch Web App (/app)
            </button>
          )}
        </div>
      </div>

      <div className="card" style={{ display: "flex", flexDirection: "column", gap: 14 }}>
        <div style={{ display: "flex", alignItems: "center", gap: 12 }}>
          <img src="/icons/secura-192.png" width={48} height={48} alt="Android Icon" style={{ borderRadius: 14 }} />
          <div>
            <h2 style={{ margin: 0 }}>Native Android App (Kotlin)</h2>
            <span style={{ fontSize: 13, color: "var(--text-muted)" }}>Jetpack Compose · Material 3 · Biometric + FLAG_SECURE</span>
          </div>
        </div>
        <p style={{ margin: 0, fontSize: 14, color: "var(--text-muted)", lineHeight: 1.6 }}>
          Full native Android Kotlin &amp; Jetpack Compose project under <code className="mono">android/</code> featuring
          Material 3 calculator camouflage, Android Keystore, BiometricPrompt, CameraX intruder alert, Media3 encrypted
          video/audio playback, and shake-to-lock sensors.
        </p>
        <div className="terminal-box">
          <div>cd android</div>
          <div>./gradlew testDebugUnitTest assembleDebug</div>
          <div># APK: android/app/build/outputs/apk/debug/app-debug.apk</div>
        </div>
      </div>
    </div>
  );
}
