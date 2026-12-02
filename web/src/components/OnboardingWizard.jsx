import React, { useMemo, useState } from "react";
import { Icon } from "./Icons.jsx";
import { evaluateExpression } from "../calculator/mathEngine.js";
import { evaluatePasswordStrength } from "../crypto/vaultCrypto.js";

/**
 * Serene, minimalist 4-step Light/Dark Onboarding matching Secura's classic locker design:
 * Welcome to Secura -> Important Warning -> Access Key -> Live Trigger Sandbox.
 */
export function OnboardingWizard({ tourOnly = false, onFinishTourOnly = () => {}, onCompleteSetup }) {
  const [step, setStep] = useState(0); // 0..3
  const [realPin, setRealPin] = useState("");
  const [showPin, setShowPin] = useState(false);
  const [showAdvanced, setShowAdvanced] = useState(false);
  const [decoyPin, setDecoyPin] = useState("");
  const [panicPin, setPanicPin] = useState("");

  const [biometricEnabled, setBiometricEnabled] = useState(true);
  const [privacyBlur, setPrivacyBlur] = useState(true);

  const [sandboxExpr, setSandboxExpr] = useState("");
  const [sandboxFeedback, setSandboxFeedback] = useState(
    "Practice calculating (2+2=) or enter your PIN + '=' to arm UnitCalc camouflage."
  );
  const [errorText, setErrorText] = useState("");
  const [saving, setSaving] = useState(false);

  const strength = useMemo(() => evaluatePasswordStrength(realPin), [realPin]);

  function handleNext() {
    if (tourOnly && step >= 1) {
      onFinishTourOnly();
      return;
    }
    if (step === 2) {
      const r = realPin.trim();
      const d = decoyPin.trim();
      const p = panicPin.trim();
      if (r.length < 4) {
        setErrorText("Enter at least 4 digits/characters for your Primary PIN.");
        return;
      }
      if (d && d === r) {
        setErrorText("Decoy PIN must differ from Primary PIN.");
        return;
      }
      if (p && (p === r || p === d)) {
        setErrorText("Panic Wipe PIN must be unique.");
        return;
      }
      setErrorText("");
      setStep(3);
      return;
    }
    setErrorText("");
    setStep((s) => Math.min(3, s + 1));
  }

  async function handleSandboxEquals() {
    const clean = sandboxExpr.trim();
    const target = realPin.trim();
    if (!clean || saving) return;

    if (clean === target) {
      setSaving(true);
      setErrorText("");
      setSandboxFeedback("PIN matched! Arming UnitCalc camouflage...");
      try {
        await onCompleteSetup({
          realPin: target,
          decoyPin: decoyPin.trim(),
          panicPin: panicPin.trim(),
          biometricEnabled,
          privacyBlur,
          autoLockSeconds: 120,
          clipboardClearSeconds: 45
        });
      } catch (err) {
        setErrorText(err.message || "Failed to save setup.");
        setSaving(false);
      }
      return;
    }

    const res = evaluateExpression(clean);
    if (res.ok) {
      const valStr = String(res.value);
      setSandboxFeedback(`Math result: ${valStr}. Now enter your PIN (${"•".repeat(target.length)}) + '='!`);
      setSandboxExpr(valStr);
    } else {
      setSandboxFeedback(`Tap AC and enter your ${target.length}-char PIN + '='.`);
    }
  }

  const sandboxKeys = [
    ["AC", "(", ")", "÷"],
    ["7", "8", "9", "×"],
    ["4", "5", "6", "−"],
    ["1", "2", "3", "+"],
    ["0", ".", "⌫", "="]
  ];

  return (
    <div
      style={{
        minHeight: "100vh",
        background: "var(--bg)",
        color: "var(--text)",
        display: "flex",
        flexDirection: "column",
        alignItems: "center",
        justifyContent: "space-between",
        padding: "20px 24px 28px"
      }}
    >
      <div style={{ width: "100%", maxWidth: 460, height: 42, display: "flex", alignItems: "center" }}>
        {step > 0 && !saving && (
          <button
            className="icon-btn"
            style={{ background: "transparent", border: "none" }}
            onClick={() => {
              setErrorText("");
              setStep((s) => s - 1);
            }}
            aria-label="Back"
          >
            <span style={{ fontSize: 20 }}>←</span>
          </button>
        )}
      </div>

      <div style={{ width: "100%", maxWidth: 460, flex: 1, display: "flex", flexDirection: "column", justifyContent: "center" }}>
        {step === 0 && (
          <div style={{ textAlign: "center", display: "flex", flexDirection: "column", alignItems: "center", gap: 16 }}>
            <Icon name="locker" size={92} />
            <h1 style={{ margin: "10px 0 0", fontSize: 28, fontWeight: 800 }}>Welcome to Secura</h1>
            <h2 style={{ margin: 0, fontSize: 20, fontWeight: 700 }}>The Locker Concept</h2>
            <p style={{ margin: 0, fontSize: 15, color: "var(--text-muted)", lineHeight: 1.6, maxWidth: 340 }}>
              A secure encrypted folder created directly on your device for private files, media, and notes — hidden behind a real calculator.
            </p>
          </div>
        )}

        {step === 1 && (
          <div style={{ textAlign: "center", display: "flex", flexDirection: "column", alignItems: "center", gap: 16 }}>
            <div
              style={{
                width: 108,
                height: 108,
                borderRadius: "50%",
                background: "rgba(245, 158, 11, 0.14)",
                display: "flex",
                alignItems: "center",
                justifyContent: "center",
                color: "#f59e0b"
              }}
            >
              <svg width={52} height={52} viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth={2.2} strokeLinecap="round" strokeLinejoin="round">
                <path d="M10.29 3.86 1.82 18a2 2 0 0 0 1.71 3h16.94a2 2 0 0 0 1.71-3L13.71 3.86a2 2 0 0 0-3.42 0z" />
                <line x1="12" y1="9" x2="12" y2="13" />
                <line x1="12" y1="17" x2="12.01" y2="17" />
              </svg>
            </div>
            <h1 style={{ margin: "10px 0 0", fontSize: 28, fontWeight: 800, color: "#f59e0b" }}>Important Warning</h1>
            <h2 style={{ margin: 0, fontSize: 20, fontWeight: 700 }}>Local Storage Only</h2>
            <p style={{ margin: 0, fontSize: 15, color: "var(--text-muted)", lineHeight: 1.6, maxWidth: 350 }}>
              Files imported into Secura are encrypted locally in your browser sandbox. Clearing site data without exporting leads to permanent loss.
            </p>
          </div>
        )}

        {step === 2 && (
          <div style={{ display: "flex", flexDirection: "column", gap: 14 }}>
            <h1 style={{ margin: 0, fontSize: 26, fontWeight: 800 }}>Set Your Access Key</h1>
            <p style={{ margin: 0, fontSize: 14, color: "var(--text-muted)" }}>
              Type your secret PIN on the calculator and press <code className="mono">=</code> to unlock.
            </p>

            <div className="card" style={{ borderRadius: 22, padding: 18, display: "flex", flexDirection: "column", gap: 12 }}>
              <div style={{ position: "relative" }}>
                <input
                  type={showPin ? "text" : "password"}
                  className="field-input"
                  style={{ borderRadius: 16 }}
                  placeholder="Primary PIN (min 4 chars)..."
                  value={realPin}
                  onChange={(e) => {
                    setRealPin(e.target.value);
                    setErrorText("");
                  }}
                />
                <button
                  type="button"
                  onClick={() => setShowPin(!showPin)}
                  aria-label="Toggle visibility"
                  style={{ position: "absolute", right: 12, top: "50%", transform: "translateY(-50%)", background: "none", border: "none", cursor: "pointer" }}
                >
                  <Icon name={showPin ? "eyeOff" : "eye"} size={18} />
                </button>
              </div>
              {realPin && (
                <div className="entropy-bar" style={{ marginTop: 2 }}>
                  {[1, 2, 3, 4].map((n) => (
                    <div key={n} className="entropy-seg" style={{ background: strength.tier >= n ? strength.color : undefined }} />
                  ))}
                </div>
              )}

              <button
                type="button"
                onClick={() => setShowAdvanced(!showAdvanced)}
                style={{ display: "flex", justifyContent: "space-between", alignItems: "center", background: "none", border: "none", cursor: "pointer", padding: "4px 0", color: "var(--text)", fontWeight: 600, fontSize: 14 }}
              >
                <span>Decoy &amp; Panic Wipe Triggers</span>
                <span>{showAdvanced ? "▲" : "▼"}</span>
              </button>

              {showAdvanced && (
                <div style={{ display: "flex", flexDirection: "column", gap: 8 }}>
                  <input
                    type="password"
                    className="field-input"
                    style={{ borderRadius: 14 }}
                    placeholder="Decoy PIN (optional dummy space)"
                    value={decoyPin}
                    onChange={(e) => setDecoyPin(e.target.value)}
                  />
                  <input
                    type="password"
                    className="field-input"
                    style={{ borderRadius: 14 }}
                    placeholder="Panic Wipe PIN (optional shredder)"
                    value={panicPin}
                    onChange={(e) => setPanicPin(e.target.value)}
                  />
                </div>
              )}
            </div>

            <div className="card" style={{ borderRadius: 22, padding: 18, display: "flex", flexDirection: "column", gap: 12 }}>
              <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center" }}>
                <div>
                  <div style={{ fontWeight: 600, fontSize: 14 }}>History Panel Biometric Unlock</div>
                  <div style={{ fontSize: 11, color: "var(--text-muted)" }}>Subtle fingerprint icon at top-right of History</div>
                </div>
                <button
                  type="button"
                  role="switch"
                  aria-checked={biometricEnabled}
                  className="switch-btn"
                  onClick={() => setBiometricEnabled(!biometricEnabled)}
                >
                  <span className="switch-knob" />
                </button>
              </div>
              <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center" }}>
                <span style={{ fontWeight: 600, fontSize: 14 }}>Privacy Blur Curtain on Tab Switch</span>
                <button
                  type="button"
                  role="switch"
                  aria-checked={privacyBlur}
                  className="switch-btn"
                  onClick={() => setPrivacyBlur(!privacyBlur)}
                >
                  <span className="switch-knob" />
                </button>
              </div>
            </div>

            {errorText && (
              <div style={{ background: "var(--danger-soft)", color: "var(--danger)", padding: "10px 14px", borderRadius: 14, fontSize: 13 }}>
                {errorText}
              </div>
            )}
          </div>
        )}

        {step === 3 && (
          <div style={{ display: "flex", flexDirection: "column", gap: 12 }}>
            <h1 style={{ margin: 0, fontSize: 26, fontWeight: 800 }}>Test Calculator Unlock</h1>
            <div className="pill pill-indigo" style={{ padding: "10px 14px", borderRadius: 16 }}>
              {errorText || sandboxFeedback}
            </div>
            <div className="calc-display" style={{ minHeight: 82, padding: "14px 18px", borderRadius: 22 }}>
              <input
                aria-label="Sandbox calculator display"
                className="calc-expression-input"
                value={sandboxExpr}
                placeholder="0"
                onChange={(e) => setSandboxExpr(e.target.value)}
                onKeyDown={(e) => {
                  if (e.key === "Enter" || e.key === "=") {
                    e.preventDefault();
                    handleSandboxEquals();
                  }
                }}
              />
            </div>
            <div className="calc-keypad" style={{ gap: 8 }}>
              {sandboxKeys.flat().map((key) => (
                <button
                  key={key}
                  type="button"
                  disabled={saving}
                  className={`calc-key ${key === "AC" ? "ac" : key === "=" ? "eq" : ["(", ")", "÷", "×", "−", "+", "⌫"].includes(key) ? "op" : ""}`}
                  style={{ height: 50 }}
                  onClick={() => {
                    if (key === "AC") setSandboxExpr("");
                    else if (key === "⌫") setSandboxExpr((s) => s.slice(0, -1));
                    else if (key === "=") handleSandboxEquals();
                    else setSandboxExpr((s) => s + key);
                  }}
                >
                  {key}
                </button>
              ))}
            </div>
          </div>
        )}
      </div>

      {/* Classic 4 Animated Pill Dots + Full-Width Indigo Button */}
      <div style={{ width: "100%", maxWidth: 460, display: "flex", flexDirection: "column", alignItems: "center", gap: 20, marginTop: 18 }}>
        <div style={{ display: "flex", alignItems: "center", gap: 8 }}>
          {(tourOnly ? [0, 1] : [0, 1, 2, 3]).map((i) => (
            <div
              key={i}
              style={{
                height: 8,
                width: i === step ? 24 : 8,
                borderRadius: 99,
                background: i === step ? "var(--primary)" : "var(--border)",
                transition: "width 0.2s ease, background 0.2s ease"
              }}
            />
          ))}
        </div>

        {step < 3 ? (
          <button
            className="btn-primary"
            style={{ width: "100%", height: 54, borderRadius: 999, fontSize: 15 }}
            onClick={handleNext}
          >
            {step === 0 ? "Next" : step === 1 ? "Get Started" : "Continue"}
          </button>
        ) : (
          <div style={{ fontSize: 13, color: "var(--text-muted)", fontWeight: 500 }}>
            Type your PIN ({realPin.trim().length} digits) and press <code className="mono">=</code> above
          </div>
        )}
      </div>
    </div>
  );
}
