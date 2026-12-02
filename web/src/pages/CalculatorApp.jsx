import React, { useCallback, useEffect, useMemo, useState } from "react";
import { Icon } from "../components/Icons.jsx";
import {
  evaluateExpression,
  formatCalculatorNumber
} from "../calculator/mathEngine.js";
import {
  UNIT_CATEGORIES,
  convertUnitValue,
  searchAllUnits
} from "../calculator/unitConverter.js";
import {
  POPULAR_TIME_ZONES,
  addDateDuration,
  calculateBmi,
  calculateDateDifference,
  formatInTimeZone
} from "../calculator/utilityTools.js";
import {
  appendActivityLog,
  enrollBiometricHistoryUnlock,
  getVaultConfig,
  matchCalculatorTrigger,
  recordIntruderAttempt,
  setupVaultPins,
  unlockVaultViaBiometrics
} from "../crypto/vaultStorage.js";
import { OnboardingWizard } from "../components/OnboardingWizard.jsx";
import { VaultWorkspace } from "./VaultWorkspace.jsx";

const TOOLS = [
  { id: "calculator", label: "Calculator", icon: "calculator" },
  { id: "converter", label: "Unit Converter", icon: "converter" },
  { id: "date", label: "Date Calculator", icon: "calendar" },
  { id: "time", label: "Time Zones", icon: "clock" },
  { id: "bmi", label: "BMI", icon: "bmi" },
  { id: "settings", label: "Settings", icon: "settings" }
];

const CALC_HIST_KEY = "unitcalc_history_v3";
const CALC_PREFS_KEY = "unitcalc_prefs_v3";

function loadJson(key, fallback) {
  try {
    const raw = localStorage.getItem(key);
    return raw ? JSON.parse(raw) : fallback;
  } catch {
    return fallback;
  }
}

export function CalculatorApp({ theme, setTheme, navigate, pushToast }) {
  const initialTool = useMemo(() => {
    const params = new URLSearchParams(window.location.search);
    const t = params.get("tool");
    return TOOLS.some((x) => x.id === t) ? t : "calculator";
  }, []);

  const [activeTool, setActiveTool] = useState(initialTool);
  const [drawerOpen, setDrawerOpen] = useState(false);

  // Calculator preferences
  const [prefs, setPrefs] = useState(() =>
    loadJson(CALC_PREFS_KEY, {
      angleMode: "DEG",
      grouping: "western",
      precision: 10,
      showScientific: true,
      showFractions: true
    })
  );

  // Calculator state
  const [expression, setExpression] = useState("");
  const [invSci, setInvSci] = useState(false);
  const [history, setHistory] = useState(() => loadJson(CALC_HIST_KEY, []));
  const [historySearch, setHistorySearch] = useState("");

  // Vault / Stealth state (in-memory only!)
  const [vaultConfig, setVaultConfig] = useState(null);
  const [configLoaded, setConfigLoaded] = useState(false);
  const [unlockedSession, setUnlockedSession] = useState(null); // { mode: "real" | "decoy", key: CryptoKey, pinSecret: string }
  const [replayTourOnly, setReplayTourOnly] = useState(false);
  const [equalsFillState, setEqualsFillState] = useState("idle"); // idle | verifying | wrong
  const [setupOpen, setSetupOpen] = useState(false);
  const [setupPin, setSetupPin] = useState("");
  const [setupDecoyPin, setSetupDecoyPin] = useState("");
  const [setupPanicPin, setSetupPanicPin] = useState("");
  const [aboutTapCount, setAboutTapCount] = useState(0);

  // Persist prefs & history safely
  useEffect(() => {
    try {
      localStorage.setItem(CALC_PREFS_KEY, JSON.stringify(prefs));
    } catch {}
  }, [prefs]);

  useEffect(() => {
    try {
      localStorage.setItem(CALC_HIST_KEY, JSON.stringify(history.slice(0, 60)));
    } catch {}
  }, [history]);

  useEffect(() => {
    getVaultConfig()
      .then((cfg) => {
        setVaultConfig(cfg);
        setConfigLoaded(true);
      })
      .catch(() => {
        setVaultConfig(null);
        setConfigLoaded(true);
      });
  }, []);

  useEffect(() => {
    const root = document.documentElement;
    const accent = vaultConfig?.accentHex || "#575992";
    root.style.setProperty("--primary", accent);
    root.style.setProperty("--primary-soft", `${accent}22`);
    const fontChoice = vaultConfig?.fontChoice || "classic";
    if (fontChoice === "custom" && vaultConfig?.customFontDataUrl && typeof FontFace !== "undefined") {
      const ff = new FontFace("UserCustomFont", `url(${vaultConfig.customFontDataUrl})`);
      ff.load()
        .then((loaded) => {
          document.fonts.add(loaded);
          root.style.setProperty("--brand-font", `"UserCustomFont", "RammettoOne", serif`);
          root.style.setProperty("--ui-font", `"UserCustomFont", "GoogleSansRounded", sans-serif`);
        })
        .catch(() => {});
    } else if (fontChoice === "google_sans") {
      root.style.setProperty("--brand-font", `"GoogleSansRounded", "Inter", sans-serif`);
      root.style.setProperty("--ui-font", `"GoogleSansRounded", "Inter", sans-serif`);
    } else if (fontChoice === "system") {
      root.style.setProperty("--brand-font", `system-ui, -apple-system, sans-serif`);
      root.style.setProperty("--ui-font", `system-ui, -apple-system, sans-serif`);
    } else {
      root.style.setProperty("--brand-font", `"RammettoOne", "Inter", sans-serif`);
      root.style.setProperty("--ui-font", `"GoogleSansRounded", "Inter", sans-serif`);
    }
  }, [vaultConfig?.accentHex, vaultConfig?.fontChoice, vaultConfig?.customFontDataUrl]);

  const liveEval = useMemo(
    () => evaluateExpression(expression, { angleMode: prefs.angleMode, autoCloseParens: true }),
    [expression, prefs.angleMode]
  );

  const lockVault = useCallback(() => {
    setUnlockedSession(null);
    setExpression("");
    setActiveTool("calculator");
  }, []);

  const appendToken = useCallback((token) => {
    setExpression((prev) => {
      if (prev === "Error") return token;
      return prev + token;
    });
  }, []);

  const backspaceToken = useCallback(() => {
    setExpression((prev) => {
      if (!prev) return "";
      const fnMatch = prev.match(/(asinh?|acosh?|atanh?|sinh?|cosh?|tanh?|sqrt\(|cbrt\(|ln\(|log\(|abs\()$/);
      if (fnMatch) return prev.slice(0, -fnMatch[0].length);
      return prev.slice(0, -1);
    });
  }, []);

  const handleEquals = useCallback(async () => {
    const trimmed = expression.trim();
    if (!trimmed) return;

    const pinConfigured = Boolean(vaultConfig?.realVerifier);
    const numericCandidate = pinConfigured && /^\d{4,12}$/.test(trimmed);
    let slowTimer = null;
    if (pinConfigured) {
      slowTimer = setTimeout(() => setEqualsFillState("verifying"), 1000);
    }

    // 1. Check secret Vault / Decoy / Panic trigger first (never record PINs into calc history)
    try {
      const match = await matchCalculatorTrigger(trimmed);
      if (slowTimer) clearTimeout(slowTimer);
      if (match.status === "real" || match.status === "decoy") {
        setEqualsFillState("idle");
        setUnlockedSession({
          mode: match.status,
          key: match.key,
          pinSecret: trimmed
        });
        setVaultConfig(match.config);
        setExpression("");
        if (match.status === "real") {
          appendActivityLog({
            category: "SECURITY",
            title: "Unlocked via Calculator",
            description: "Primary workspace unlocked cleanly."
          }).catch(() => {});
        }
        return;
      }
      if (match.status === "panic") {
        setEqualsFillState("idle");
        setVaultConfig(null);
        setHistory([]);
        try {
          localStorage.removeItem(CALC_HIST_KEY);
        } catch {}
        setExpression("");
        return;
      }
      if (numericCandidate) {
        setEqualsFillState("wrong");
        setTimeout(() => setEqualsFillState("idle"), 550);
        await recordIntruderAttempt(trimmed, "Calculator PIN mismatch");
        await appendActivityLog({
          category: "SECURITY",
          title: "Incorrect Calculator PIN attempt",
          description: "A 4+ digit trigger candidate failed verification.",
          severity: "alert"
        });
      } else {
        setEqualsFillState("idle");
      }
    } catch {
      if (slowTimer) clearTimeout(slowTimer);
      setEqualsFillState("idle");
    }

    // 2. Normal Unitto calculation evaluation
    const res = evaluateExpression(trimmed, { angleMode: prefs.angleMode, autoCloseParens: true });
    if (res.ok) {
      const formatted = formatCalculatorNumber(res.value, {
        grouping: prefs.grouping,
        precision: prefs.precision
      });
      setHistory((prev) => [
        {
          id: `${Date.now()}_${Math.random().toString(36).slice(2, 6)}`,
          expr: trimmed,
          result: String(res.value),
          formatted,
          pinned: false,
          at: new Date().toISOString()
        },
        ...prev.slice(0, 59)
      ]);
      setExpression(String(res.value));
    }
  }, [expression, prefs, vaultConfig]);

  // Physical keyboard support (Unitto hallmark)
  useEffect(() => {
    if (unlockedSession || activeTool !== "calculator" || setupOpen) return;
    const onKeyDown = (e) => {
      if (e.target && ["INPUT", "TEXTAREA", "SELECT"].includes(e.target.tagName) && !e.target.classList.contains("calc-expression-input")) {
        return;
      }
      if (e.key >= "0" && e.key <= "9") {
        e.preventDefault();
        appendToken(e.key);
      } else if (e.key === ".") {
        e.preventDefault();
        appendToken(".");
      } else if (e.key === "+") {
        e.preventDefault();
        appendToken("+");
      } else if (e.key === "-") {
        e.preventDefault();
        appendToken("−");
      } else if (e.key === "*") {
        e.preventDefault();
        appendToken("×");
      } else if (e.key === "/") {
        e.preventDefault();
        appendToken("÷");
      } else if (["^", "%", "(", ")", "!"].includes(e.key)) {
        e.preventDefault();
        appendToken(e.key);
      } else if (e.key === "Enter" || e.key === "=") {
        e.preventDefault();
        handleEquals();
      } else if (e.key === "Backspace") {
        e.preventDefault();
        backspaceToken();
      } else if (e.key === "Escape") {
        e.preventDefault();
        setExpression("");
      }
    };
    window.addEventListener("keydown", onKeyDown);
    return () => window.removeEventListener("keydown", onKeyDown);
  }, [unlockedSession, activeTool, setupOpen, appendToken, backspaceToken, handleEquals]);

  async function handleSaveSetupPins(e) {
    e.preventDefault();
    try {
      const cfg = await setupVaultPins({
        realPin: setupPin.trim(),
        decoyPin: setupDecoyPin.trim(),
        panicPin: setupPanicPin.trim()
      });
      setVaultConfig(cfg);
      setSetupOpen(false);
      setSetupPin("");
      setSetupDecoyPin("");
      setSetupPanicPin("");
      pushToast("Calculator lock configured. Enter PIN + '=' to unlock.", "success");
    } catch (err) {
      pushToast(err.message || "Invalid PIN settings", "error");
    }
  }

  async function handleBiometricUnlock() {
    try {
      const match = await unlockVaultViaBiometrics();
      setUnlockedSession({
        mode: match.status,
        key: match.key,
        pinSecret: match.pinSecret
      });
    } catch (err) {
      pushToast(err.message || "Biometric check failed", "error");
    }
  }

  async function handleCompleteOnboarding(payload) {
    let cfg = await setupVaultPins({
      realPin: payload.realPin,
      decoyPin: payload.decoyPin,
      panicPin: payload.panicPin,
      autoLockSeconds: payload.autoLockSeconds,
      clipboardClearSeconds: payload.clipboardClearSeconds,
      privacyBlur: payload.privacyBlur
    });
    if (payload.biometricEnabled) {
      cfg = (await enrollBiometricHistoryUnlock(payload.realPin)) || cfg;
    }
    setVaultConfig(cfg);
    const match = await matchCalculatorTrigger(payload.realPin);
    if (match.status === "real") {
      setUnlockedSession({ mode: "real", key: match.key, pinSecret: payload.realPin });
    }
    pushToast("Vault armed and camouflaged behind UnitCalc", "success");
  }

  if (!configLoaded) {
    return <div style={{ minHeight: "100vh", background: "var(--bg)" }} />;
  }

  if (!vaultConfig?.realVerifier || replayTourOnly) {
    return (
      <OnboardingWizard
        tourOnly={replayTourOnly && Boolean(vaultConfig?.realVerifier)}
        onFinishTourOnly={() => setReplayTourOnly(false)}
        onCompleteSetup={handleCompleteOnboarding}
      />
    );
  }

  // Render the hidden Secura Vault cleanly in place of UnitCalc when unlocked
  if (unlockedSession) {
    return (
      <VaultWorkspace
        vaultMode={unlockedSession.mode}
        vaultKey={unlockedSession.key}
        vaultPinSecret={unlockedSession.pinSecret}
        vaultConfig={vaultConfig}
        theme={theme}
        setTheme={setTheme}
        onLockVault={lockVault}
        onReplayTour={() => setReplayTourOnly(true)}
        onConfigUpdated={setVaultConfig}
        pushToast={pushToast}
      />
    );
  }

  const vaultInitialized = Boolean(vaultConfig?.realVerifier);
  const currentToolMeta = TOOLS.find((t) => t.id === activeTool) || TOOLS[0];

  return (
    <div className="calc-shell">
      {/* Adaptive Navigation Rail / Drawer (Unitto Style) */}
      <aside className={`calc-rail ${drawerOpen ? "open" : ""}`} aria-label="Calculator tools">
        <div className="calc-rail-brand">
          <img src="/icons/calc-192.png" width={36} height={36} alt="UnitCalc icon" style={{ borderRadius: 10 }} />
          <div>
            <div style={{ fontWeight: 800, fontSize: 16 }}>UnitCalc</div>
            <div style={{ fontSize: 11, color: "var(--text-muted)" }}>Calculator &amp; Units</div>
          </div>
          {drawerOpen && (
            <button
              className="icon-btn calc-mobile-menu-btn"
              style={{ marginLeft: "auto" }}
              onClick={() => setDrawerOpen(false)}
              aria-label="Close drawer"
            >
              <Icon name="close" size={18} />
            </button>
          )}
        </div>

        {TOOLS.map((tool) => (
          <button
            key={tool.id}
            className={`calc-rail-item ${activeTool === tool.id ? "active" : ""}`}
            onClick={() => {
              setActiveTool(tool.id);
              setDrawerOpen(false);
            }}
          >
            <Icon name={tool.icon} size={20} />
            <span>{tool.label}</span>
          </button>
        ))}

        <div style={{ marginTop: "auto", paddingTop: 14, borderTop: "1px solid var(--border)", display: "flex", flexDirection: "column", gap: 6 }}>
          <button
            className="calc-rail-item"
            onClick={() => setTheme(theme === "dark" ? "light" : "dark")}
          >
            <Icon name={theme === "dark" ? "sun" : "moon"} size={18} />
            <span>{theme === "dark" ? "Light Theme" : "Dark Theme"}</span>
          </button>
          {!vaultInitialized && (
            <button
              className="calc-rail-item"
              onClick={() => navigate("/")}
            >
              <Icon name="globe" size={18} />
              <span>Project Overview</span>
            </button>
          )}
        </div>
      </aside>

      {drawerOpen && (
        <div
          onClick={() => setDrawerOpen(false)}
          style={{ position: "fixed", inset: 0, background: "rgba(0,0,0,0.4)", zIndex: 110 }}
        />
      )}

      {/* Main Workspace */}
      <div className="calc-workspace">
        <header className="calc-topbar">
          <div className="calc-topbar-left">
            <button
              className="icon-btn calc-mobile-menu-btn"
              onClick={() => setDrawerOpen(true)}
              aria-label="Open menu"
            >
              <Icon name="menu" size={20} />
            </button>
            <h1 style={{ margin: 0, fontSize: 18, fontWeight: 800 }}>{currentToolMeta.label}</h1>
          </div>

          <div style={{ display: "flex", alignItems: "center", gap: 8 }}>
            {activeTool === "calculator" && (
              <>
                <button
                  className="btn-secondary"
                  style={{ padding: "7px 12px", fontSize: 12 }}
                  onClick={() =>
                    setPrefs((p) => ({ ...p, angleMode: p.angleMode === "DEG" ? "RAD" : "DEG" }))
                  }
                >
                  {prefs.angleMode}
                </button>
                <button
                  className="btn-secondary"
                  style={{ padding: "7px 12px", fontSize: 12 }}
                  onClick={() => setPrefs((p) => ({ ...p, showScientific: !p.showScientific }))}
                >
                  {prefs.showScientific ? "Hide Sci" : "Sci"}
                </button>
              </>
            )}
          </div>
        </header>

        <div className="calc-stage">
          {activeTool === "calculator" && (
            <CalculatorView
              expression={expression}
              setExpression={setExpression}
              liveEval={liveEval}
              prefs={prefs}
              invSci={invSci}
              setInvSci={setInvSci}
              appendToken={appendToken}
              backspaceToken={backspaceToken}
              handleEquals={handleEquals}
              equalsFillState={equalsFillState}
              history={history}
              setHistory={setHistory}
              historySearch={historySearch}
              setHistorySearch={setHistorySearch}
              biometricAvailable={Boolean(vaultConfig?.realVerifier && vaultConfig?.biometricEnabled !== false)}
              onBiometricUnlock={handleBiometricUnlock}
              pushToast={pushToast}
            />
          )}

          {activeTool === "converter" && <UnitConverterView prefs={prefs} />}
          {activeTool === "date" && <DateCalculatorView />}
          {activeTool === "time" && <TimeZoneView />}
          {activeTool === "bmi" && <BmiView />}
          {activeTool === "settings" && (
            <CalculatorSettingsView
              prefs={prefs}
              setPrefs={setPrefs}
              theme={theme}
              setTheme={setTheme}
              vaultInitialized={vaultInitialized}
              onOpenSetup={() => setSetupOpen(true)}
              onAboutTap={() => {
                const next = aboutTapCount + 1;
                setAboutTapCount(next);
                if (next >= 5) {
                  setAboutTapCount(0);
                  setSetupOpen(true);
                }
              }}
            />
          )}
        </div>
      </div>

      {setupOpen && (
        <div className="modal-backdrop" onClick={() => setSetupOpen(false)}>
          <div className="modal-card" style={{ maxWidth: 460 }} onClick={(e) => e.stopPropagation()}>
            <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", marginBottom: 10 }}>
              <h2 style={{ margin: 0, fontSize: 20 }}>Configure Stealth Calculator Trigger</h2>
              <button className="icon-btn" onClick={() => setSetupOpen(false)} aria-label="Close">
                <Icon name="close" size={18} />
              </button>
            </div>
            <p style={{ margin: "0 0 16px", fontSize: 13, color: "var(--text-muted)", lineHeight: 1.55 }}>
              Once saved, all vault references vanish from UnitCalc. Enter any configured PIN on the calculator and press{" "}
              <code className="mono">=</code> to unlock.
            </p>
            <form onSubmit={handleSaveSetupPins} style={{ display: "flex", flexDirection: "column", gap: 12 }}>
              <div>
                <label style={{ fontSize: 12, fontWeight: 700, display: "block", marginBottom: 4 }}>
                  Real Vault PIN (min 4 digits/chars) *
                </label>
                <input
                  type="password"
                  className="field-input"
                  required
                  minLength={4}
                  placeholder="e.g. 7391"
                  value={setupPin}
                  onChange={(e) => setSetupPin(e.target.value)}
                />
              </div>
              <div>
                <label style={{ fontSize: 12, fontWeight: 700, display: "block", marginBottom: 4 }}>
                  Decoy Vault PIN (optional — opens realistic dummy vault)
                </label>
                <input
                  type="password"
                  className="field-input"
                  placeholder="e.g. 1234"
                  value={setupDecoyPin}
                  onChange={(e) => setSetupDecoyPin(e.target.value)}
                />
              </div>
              <div>
                <label style={{ fontSize: 12, fontWeight: 700, display: "block", marginBottom: 4 }}>
                  Panic Wipe PIN (optional — silently shreds local vaults)
                </label>
                <input
                  type="password"
                  className="field-input"
                  placeholder="e.g. 999999"
                  value={setupPanicPin}
                  onChange={(e) => setSetupPanicPin(e.target.value)}
                />
              </div>
              <button type="submit" className="btn-primary" style={{ marginTop: 6 }}>
                Save &amp; Enable Camouflage
              </button>
            </form>
          </div>
        </div>
      )}
    </div>
  );
}

function CalculatorView({
  expression,
  setExpression,
  liveEval,
  prefs,
  invSci,
  setInvSci,
  appendToken,
  backspaceToken,
  handleEquals,
  equalsFillState = "idle",
  history,
  setHistory,
  historySearch,
  setHistorySearch,
  biometricAvailable,
  onBiometricUnlock,
  pushToast
}) {
  const sciKeys = invSci
    ? [
        { label: "INV", action: () => setInvSci(false), active: true },
        { label: "asin", token: "asin(" },
        { label: "acos", token: "acos(" },
        { label: "atan", token: "atan(" },
        { label: "sinh", token: "sinh(" },
        { label: "cosh", token: "cosh(" },
        { label: "tanh", token: "tanh(" },
        { label: "cbrt", token: "cbrt(" },
        { label: "10^x", token: "10^(" },
        { label: "e^x", token: "exp(" },
        { label: "abs", token: "abs(" },
        { label: "n!", token: "!" }
      ]
    : [
        { label: "INV", action: () => setInvSci(true), active: false },
        { label: "sin", token: "sin(" },
        { label: "cos", token: "cos(" },
        { label: "tan", token: "tan(" },
        { label: "ln", token: "ln(" },
        { label: "log", token: "log(" },
        { label: "√", token: "sqrt(" },
        { label: "^", token: "^" },
        { label: "π", token: "π" },
        { label: "e", token: "e" },
        { label: "(", token: "(" },
        { label: ")", token: ")" }
      ];

  const mainKeys = [
    { label: "AC", cls: "ac", onClick: () => setExpression("") },
    {
      label: "( )",
      cls: "fn",
      onClick: () => {
        const opens = (expression.match(/\(/g) || []).length;
        const closes = (expression.match(/\)/g) || []).length;
        appendToken(opens > closes && /[0-9πe)!]$/.test(expression) ? ")" : "(");
      }
    },
    { label: "%", cls: "fn", onClick: () => appendToken("%") },
    { label: "÷", cls: "op", onClick: () => appendToken("÷") },

    { label: "7", cls: "", onClick: () => appendToken("7") },
    { label: "8", cls: "", onClick: () => appendToken("8") },
    { label: "9", cls: "", onClick: () => appendToken("9") },
    { label: "×", cls: "op", onClick: () => appendToken("×") },

    { label: "4", cls: "", onClick: () => appendToken("4") },
    { label: "5", cls: "", onClick: () => appendToken("5") },
    { label: "6", cls: "", onClick: () => appendToken("6") },
    { label: "−", cls: "op", onClick: () => appendToken("−") },

    { label: "1", cls: "", onClick: () => appendToken("1") },
    { label: "2", cls: "", onClick: () => appendToken("2") },
    { label: "3", cls: "", onClick: () => appendToken("3") },
    { label: "+", cls: "op", onClick: () => appendToken("+") },

    { label: "0", cls: "", onClick: () => appendToken("0") },
    { label: ".", cls: "", onClick: () => appendToken(".") },
    { label: "⌫", cls: "fn", onClick: backspaceToken, ariaLabel: "Backspace" },
    {
      label: "=",
      cls: `eq ${equalsFillState === "verifying" ? "verifying" : equalsFillState === "wrong" ? "wrong" : ""}`.trim(),
      onClick: handleEquals
    }
  ];

  const visibleHistory = useMemo(() => {
    const q = historySearch.trim().toLowerCase();
    const list = q
      ? history.filter((h) => h.expr.toLowerCase().includes(q) || h.formatted.toLowerCase().includes(q))
      : history;
    return [...list].sort((a, b) => Number(b.pinned) - Number(a.pinned));
  }, [history, historySearch]);

  return (
    <div className="calc-split">
      <div className="calc-panel">
        <div className="calc-display">
          <input
            aria-label="Calculator expression"
            className="calc-expression-input"
            placeholder="0"
            value={expression}
            onChange={(e) => setExpression(e.target.value)}
          />
          <div className="calc-preview-row">
            {prefs.showFractions && liveEval.ok && liveEval.fraction && (
              <span className="pill pill-indigo">{liveEval.fraction}</span>
            )}
            <div className="calc-preview-value">
              {liveEval.ok
                ? formatCalculatorNumber(liveEval.value, {
                    grouping: prefs.grouping,
                    precision: prefs.precision
                  })
                : expression
                ? liveEval.error
                : ""}
            </div>
          </div>
        </div>

        {prefs.showScientific && (
          <div className="calc-sci-row">
            {sciKeys.map((k) => (
              <button
                key={k.label}
                type="button"
                className={`calc-sci-key ${k.active ? "active" : ""}`}
                onClick={k.action || (() => appendToken(k.token))}
              >
                {k.label}
              </button>
            ))}
          </div>
        )}

        <div className="calc-keypad">
          {mainKeys.map((k) => (
            <button
              key={k.label}
              type="button"
              aria-label={k.ariaLabel || k.label}
              className={`calc-key ${k.cls}`}
              onClick={k.onClick}
            >
              {k.label === "⌫" ? <Icon name="backspace" size={20} /> : k.label}
            </button>
          ))}
        </div>
      </div>

      {/* Unitto History Drawer Card — biometric trigger hidden quietly at top-right */}
      <div className="calc-history-card">
        <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center" }}>
          <div style={{ display: "flex", alignItems: "center", gap: 6, fontWeight: 700, fontSize: 14 }}>
            <Icon name="history" size={18} /> History
          </div>
          <div style={{ display: "flex", alignItems: "center", gap: 4 }}>
            {history.length > 0 && (
              <button
                className="site-nav-btn"
                style={{ padding: "4px 8px", fontSize: 12 }}
                onClick={() => setHistory((prev) => prev.filter((h) => h.pinned))}
              >
                Clear
              </button>
            )}
            {biometricAvailable && (
              <button
                type="button"
                className="icon-btn"
                style={{ width: 28, height: 28, opacity: 0.65 }}
                onClick={onBiometricUnlock}
                aria-label="Sync check"
              >
                <Icon name="fingerprint" size={16} />
              </button>
            )}
          </div>
        </div>

        <input
          type="search"
          className="field-input"
          style={{ padding: "8px 10px", fontSize: 12 }}
          placeholder="Search history..."
          value={historySearch}
          onChange={(e) => setHistorySearch(e.target.value)}
        />

        <div className="calc-history-list">
          {visibleHistory.length === 0 ? (
            <p style={{ fontSize: 12, color: "var(--text-muted)", textAlign: "center", marginTop: 24 }}>
              Evaluated expressions appear here.
            </p>
          ) : (
            visibleHistory.map((item) => (
              <div
                key={item.id}
                className="calc-history-item"
                onClick={() => setExpression(item.expr)}
              >
                <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", marginBottom: 4 }}>
                  <button
                    type="button"
                    aria-label="Pin calculation"
                    style={{ background: "none", border: "none", cursor: "pointer", padding: 2, color: item.pinned ? "var(--primary)" : "var(--text-muted)" }}
                    onClick={(e) => {
                      e.stopPropagation();
                      setHistory((prev) =>
                        prev.map((h) => (h.id === item.id ? { ...h, pinned: !h.pinned } : h))
                      );
                    }}
                  >
                    <Icon name="pin" size={14} />
                  </button>
                  <button
                    type="button"
                    aria-label="Copy result"
                    style={{ background: "none", border: "none", cursor: "pointer", padding: 2, color: "var(--text-muted)" }}
                    onClick={(e) => {
                      e.stopPropagation();
                      navigator.clipboard?.writeText?.(item.result).catch(() => {});
                      pushToast("Result copied", "info");
                    }}
                  >
                    <Icon name="copy" size={14} />
                  </button>
                </div>
                <div style={{ fontSize: 12, color: "var(--text-muted)" }}>{item.expr}</div>
                <div style={{ fontSize: 16, fontWeight: 700 }}>= {item.formatted}</div>
              </div>
            ))
          )}
        </div>
      </div>
    </div>
  );
}

function UnitConverterView({ prefs }) {
  const [categoryId, setCategoryId] = useState("length");
  const [fromId, setFromId] = useState("m");
  const [toId, setToId] = useState("ft");
  const [amountStr, setAmountStr] = useState("1");
  const [unitSearch, setUnitSearch] = useState("");
  const [customRates, setCustomRates] = useState({});

  const category = useMemo(
    () => UNIT_CATEGORIES.find((c) => c.id === categoryId) || UNIT_CATEGORIES[0],
    [categoryId]
  );

  const numericAmount = Number(amountStr);
  const converted = convertUnitValue(categoryId, fromId, toId, numericAmount, customRates);
  const searchHits = useMemo(() => searchAllUnits(unitSearch), [unitSearch]);

  function selectCategory(catId) {
    const cat = UNIT_CATEGORIES.find((c) => c.id === catId);
    if (!cat) return;
    setCategoryId(catId);
    setFromId(cat.units[0].id);
    setToId(cat.units[1]?.id || cat.units[0].id);
  }

  return (
    <div style={{ display: "flex", flexDirection: "column", gap: 16 }}>
      <div className="card" style={{ padding: 18, display: "flex", flexDirection: "column", gap: 14 }}>
        <input
          type="search"
          className="field-input"
          placeholder="Smart search any unit across all categories (e.g. km, PSI, GiB, Rupee, Celsius)..."
          value={unitSearch}
          onChange={(e) => setUnitSearch(e.target.value)}
        />

        {unitSearch && searchHits.length > 0 && (
          <div style={{ display: "flex", gap: 8, flexWrap: "wrap" }}>
            {searchHits.slice(0, 10).map((hit) => (
              <button
                key={`${hit.categoryId}-${hit.unit.id}`}
                className="btn-secondary"
                style={{ padding: "6px 10px", fontSize: 12 }}
                onClick={() => {
                  selectCategory(hit.categoryId);
                  setFromId(hit.unit.id);
                  setUnitSearch("");
                }}
              >
                {hit.unit.name} ({hit.unit.symbol}) · {hit.categoryName}
              </button>
            ))}
          </div>
        )}

        <div style={{ display: "flex", gap: 8, overflowX: "auto", paddingBottom: 4 }}>
          {UNIT_CATEGORIES.map((c) => (
            <button
              key={c.id}
              className={`site-nav-btn ${categoryId === c.id ? "active" : ""}`}
              style={{ whiteSpace: "nowrap" }}
              onClick={() => selectCategory(c.id)}
            >
              {c.name}
            </button>
          ))}
        </div>

        <div className="grid-2" style={{ alignItems: "end" }}>
          <div>
            <label style={{ fontSize: 12, fontWeight: 700, color: "var(--text-muted)" }}>From</label>
            <div style={{ display: "flex", gap: 8, marginTop: 6 }}>
              <input
                type="number"
                className="field-input"
                value={amountStr}
                onChange={(e) => setAmountStr(e.target.value)}
              />
              <select className="field-select" value={fromId} onChange={(e) => setFromId(e.target.value)}>
                {category.units.map((u) => (
                  <option key={u.id} value={u.id}>
                    {u.name} ({u.symbol})
                  </option>
                ))}
              </select>
            </div>
          </div>

          <div>
            <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center" }}>
              <label style={{ fontSize: 12, fontWeight: 700, color: "var(--text-muted)" }}>To</label>
              <button
                className="site-nav-btn"
                style={{ padding: "2px 8px", fontSize: 12 }}
                onClick={() => {
                  setFromId(toId);
                  setToId(fromId);
                }}
              >
                ⇄ Swap
              </button>
            </div>
            <div style={{ display: "flex", gap: 8, marginTop: 6 }}>
              <div className="field-input" style={{ fontWeight: 700, background: "var(--primary-soft)" }}>
                {Number.isFinite(converted)
                  ? formatCalculatorNumber(converted, { grouping: prefs.grouping, precision: 6 })
                  : "—"}
              </div>
              <select className="field-select" value={toId} onChange={(e) => setToId(e.target.value)}>
                {category.units.map((u) => (
                  <option key={u.id} value={u.id}>
                    {u.name} ({u.symbol})
                  </option>
                ))}
              </select>
            </div>
          </div>
        </div>

        {categoryId === "currency" && (
          <div style={{ fontSize: 12, color: "var(--text-muted)", display: "flex", alignItems: "center", gap: 10, flexWrap: "wrap" }}>
            <span>Offline reference exchange rates relative to 1 USD. Override {toId} per USD:</span>
            <input
              type="number"
              step="0.0001"
              className="field-input"
              style={{ maxWidth: 120, padding: "6px 10px" }}
              placeholder={String(category.units.find((u) => u.id === toId)?.ratePerUsd || 1)}
              value={customRates[toId] || ""}
              onChange={(e) =>
                setCustomRates((r) => ({ ...r, [toId]: e.target.value }))
              }
            />
          </div>
        )}
      </div>

      {/* Unitto-style Multi-Unit Live Comparison Grid */}
      <div className="card" style={{ padding: 18 }}>
        <h3 style={{ margin: "0 0 12px", fontSize: 15 }}>All {category.name} Conversions</h3>
        <div className="converter-grid">
          {category.units.map((u) => {
            const val = convertUnitValue(categoryId, fromId, u.id, numericAmount, customRates);
            return (
              <button
                key={u.id}
                type="button"
                className={`converter-tile ${u.id === toId ? "selected" : ""}`}
                onClick={() => setToId(u.id)}
              >
                <span style={{ fontSize: 11, color: "var(--text-muted)", fontWeight: 700 }}>
                  {u.name} ({u.symbol})
                </span>
                <span style={{ fontSize: 16, fontWeight: 700 }}>
                  {Number.isFinite(val)
                    ? formatCalculatorNumber(val, { grouping: prefs.grouping, precision: 6 })
                    : "—"}
                </span>
              </button>
            );
          })}
        </div>
      </div>
    </div>
  );
}

function DateCalculatorView() {
  const todayIso = new Date().toISOString().slice(0, 10);
  const [startDate, setStartDate] = useState(todayIso);
  const [endDate, setEndDate] = useState(todayIso);

  const [baseDate, setBaseDate] = useState(todayIso);
  const [offsetYears, setOffsetYears] = useState(0);
  const [offsetMonths, setOffsetMonths] = useState(0);
  const [offsetDays, setOffsetDays] = useState(30);
  const [subtractMode, setSubtractMode] = useState(false);

  const diff = useMemo(() => calculateDateDifference(startDate, endDate), [startDate, endDate]);
  const shifted = useMemo(
    () =>
      addDateDuration(baseDate, {
        years: offsetYears,
        months: offsetMonths,
        days: offsetDays,
        subtract: subtractMode
      }),
    [baseDate, offsetYears, offsetMonths, offsetDays, subtractMode]
  );

  return (
    <div className="grid-2">
      <div className="card" style={{ display: "flex", flexDirection: "column", gap: 14 }}>
        <h3 style={{ margin: 0 }}>Difference Between Dates</h3>
        <label style={{ fontSize: 13 }}>
          From Date
          <input type="date" className="field-input" style={{ marginTop: 4 }} value={startDate} onChange={(e) => setStartDate(e.target.value)} />
        </label>
        <label style={{ fontSize: 13 }}>
          To Date
          <input type="date" className="field-input" style={{ marginTop: 4 }} value={endDate} onChange={(e) => setEndDate(e.target.value)} />
        </label>
        {diff && (
          <div style={{ background: "var(--surface-alt)", padding: 14, borderRadius: 14 }}>
            <div style={{ fontSize: 20, fontWeight: 800, color: "var(--primary)" }}>
              {diff.years}y {diff.months}m {diff.days}d
            </div>
            <div style={{ fontSize: 13, color: "var(--text-muted)", marginTop: 6 }}>
              {diff.totalDays.toLocaleString()} total days · {diff.weeks} weeks {diff.remDays} days ·{" "}
              {diff.totalHours.toLocaleString()} hours
            </div>
          </div>
        )}
      </div>

      <div className="card" style={{ display: "flex", flexDirection: "column", gap: 14 }}>
        <h3 style={{ margin: 0 }}>Add or Subtract Duration</h3>
        <label style={{ fontSize: 13 }}>
          Start Date
          <input type="date" className="field-input" style={{ marginTop: 4 }} value={baseDate} onChange={(e) => setBaseDate(e.target.value)} />
        </label>
        <div style={{ display: "flex", gap: 8 }}>
          <button className={`site-nav-btn ${!subtractMode ? "active" : ""}`} onClick={() => setSubtractMode(false)}>
            + Add
          </button>
          <button className={`site-nav-btn ${subtractMode ? "active" : ""}`} onClick={() => setSubtractMode(true)}>
            − Subtract
          </button>
        </div>
        <div style={{ display: "grid", gridTemplateColumns: "repeat(3, 1fr)", gap: 8 }}>
          <label style={{ fontSize: 12 }}>
            Years
            <input type="number" className="field-input" value={offsetYears} onChange={(e) => setOffsetYears(e.target.value)} />
          </label>
          <label style={{ fontSize: 12 }}>
            Months
            <input type="number" className="field-input" value={offsetMonths} onChange={(e) => setOffsetMonths(e.target.value)} />
          </label>
          <label style={{ fontSize: 12 }}>
            Days
            <input type="number" className="field-input" value={offsetDays} onChange={(e) => setOffsetDays(e.target.value)} />
          </label>
        </div>
        {shifted && (
          <div style={{ background: "var(--surface-alt)", padding: 14, borderRadius: 14 }}>
            <div style={{ fontSize: 18, fontWeight: 800, color: "var(--primary)" }}>{shifted.formatted}</div>
            <div style={{ fontSize: 12, color: "var(--text-muted)", marginTop: 4 }}>ISO: {shifted.iso}</div>
          </div>
        )}
      </div>
    </div>
  );
}

function TimeZoneView() {
  const [hourOffset, setHourOffset] = useState(0);
  const [selectedZones, setSelectedZones] = useState([
    "Asia/Kolkata",
    "UTC",
    "America/New_York",
    "Europe/London",
    "Asia/Tokyo"
  ]);
  const [customZone, setCustomZone] = useState("America/Los_Angeles");

  const refDate = useMemo(() => new Date(Date.now() + hourOffset * 3600000), [hourOffset]);

  return (
    <div className="card" style={{ display: "flex", flexDirection: "column", gap: 16 }}>
      <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", flexWrap: "wrap", gap: 10 }}>
        <div>
          <h3 style={{ margin: 0 }}>World Time Zone Slider</h3>
          <span style={{ fontSize: 13, color: "var(--text-muted)" }}>
            Shift offset ({hourOffset >= 0 ? `+${hourOffset}` : hourOffset}h from now) to compare zones offline
          </span>
        </div>
        <button className="btn-secondary" style={{ padding: "6px 12px", fontSize: 12 }} onClick={() => setHourOffset(0)}>
          Reset to Now
        </button>
      </div>

      <input
        type="range"
        min={-24}
        max={24}
        step={0.5}
        value={hourOffset}
        onChange={(e) => setHourOffset(Number(e.target.value))}
      />

      <div style={{ display: "flex", gap: 8 }}>
        <select className="field-select" value={customZone} onChange={(e) => setCustomZone(e.target.value)}>
          {POPULAR_TIME_ZONES.map((z) => (
            <option key={z.id} value={z.id}>{z.label}</option>
          ))}
        </select>
        <button
          className="btn-primary"
          onClick={() => {
            if (!selectedZones.includes(customZone)) {
              setSelectedZones([...selectedZones, customZone]);
            }
          }}
        >
          Add Zone
        </button>
      </div>

      <div className="converter-grid">
        {selectedZones.map((tz) => {
          const info = formatInTimeZone(refDate, tz);
          const meta = POPULAR_TIME_ZONES.find((z) => z.id === tz);
          return (
            <div key={tz} className="converter-tile" style={{ cursor: "default" }}>
              <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center" }}>
                <span style={{ fontSize: 12, fontWeight: 700 }}>{meta?.label || tz}</span>
                <button
                  type="button"
                  aria-label="Remove timezone"
                  style={{ background: "none", border: "none", cursor: "pointer", color: "var(--text-muted)" }}
                  onClick={() => setSelectedZones((zs) => zs.filter((x) => x !== tz))}
                >
                  <Icon name="close" size={14} />
                </button>
              </div>
              <div style={{ fontSize: 22, fontWeight: 800, color: "var(--primary)" }}>{info.timeStr}</div>
              <div style={{ fontSize: 12, color: "var(--text-muted)" }}>
                {info.dateStr} · {info.offsetStr}
              </div>
            </div>
          );
        })}
      </div>
    </div>
  );
}

function BmiView() {
  const [system, setSystem] = useState("metric");
  const [heightCm, setHeightCm] = useState(175);
  const [weightKg, setWeightKg] = useState(70);
  const [heightFt, setHeightFt] = useState(5);
  const [heightIn, setHeightIn] = useState(9);
  const [weightLb, setWeightLb] = useState(154);

  const result = useMemo(
    () => calculateBmi({ system, heightCm, weightKg, heightFt, heightIn, weightLb }),
    [system, heightCm, weightKg, heightFt, heightIn, weightLb]
  );

  return (
    <div className="card" style={{ maxWidth: 560, display: "flex", flexDirection: "column", gap: 16 }}>
      <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center" }}>
        <h3 style={{ margin: 0 }}>Body Mass Index (BMI)</h3>
        <div style={{ display: "flex", gap: 6 }}>
          <button className={`site-nav-btn ${system === "metric" ? "active" : ""}`} onClick={() => setSystem("metric")}>
            Metric (cm/kg)
          </button>
          <button className={`site-nav-btn ${system === "imperial" ? "active" : ""}`} onClick={() => setSystem("imperial")}>
            Imperial (ft/lb)
          </button>
        </div>
      </div>

      {system === "metric" ? (
        <div className="grid-2">
          <label style={{ fontSize: 13 }}>
            Height (cm)
            <input type="number" className="field-input" value={heightCm} onChange={(e) => setHeightCm(e.target.value)} />
          </label>
          <label style={{ fontSize: 13 }}>
            Weight (kg)
            <input type="number" className="field-input" value={weightKg} onChange={(e) => setWeightKg(e.target.value)} />
          </label>
        </div>
      ) : (
        <div className="grid-3">
          <label style={{ fontSize: 13 }}>
            Feet
            <input type="number" className="field-input" value={heightFt} onChange={(e) => setHeightFt(e.target.value)} />
          </label>
          <label style={{ fontSize: 13 }}>
            Inches
            <input type="number" className="field-input" value={heightIn} onChange={(e) => setHeightIn(e.target.value)} />
          </label>
          <label style={{ fontSize: 13 }}>
            Weight (lb)
            <input type="number" className="field-input" value={weightLb} onChange={(e) => setWeightLb(e.target.value)} />
          </label>
        </div>
      )}

      {result && (
        <div style={{ background: "var(--surface-alt)", padding: 18, borderRadius: 16 }}>
          <div style={{ fontSize: 38, fontWeight: 800, color: result.color }}>{result.bmi}</div>
          <div style={{ fontSize: 15, fontWeight: 700, color: result.color }}>{result.category}</div>
          <div style={{ fontSize: 13, color: "var(--text-muted)", marginTop: 8 }}>
            Healthy reference range for height:{" "}
            <strong>{system === "metric" ? result.healthyRangeKg : result.healthyRangeLb}</strong>
          </div>
        </div>
      )}
    </div>
  );
}

function CalculatorSettingsView({
  prefs,
  setPrefs,
  theme,
  setTheme,
  vaultInitialized,
  onOpenSetup,
  onAboutTap
}) {
  return (
    <div className="grid-2">
      <div className="card" style={{ display: "flex", flexDirection: "column", gap: 14 }}>
        <h3 style={{ margin: 0 }}>Appearance &amp; Number Formatting</h3>
        <div style={{ display: "flex", gap: 8 }}>
          {["light", "dark", "system"].map((opt) => (
            <button
              key={opt}
              className={`site-nav-btn ${theme === opt ? "active" : ""}`}
              style={{ flex: 1, textTransform: "capitalize" }}
              onClick={() => setTheme(opt)}
            >
              {opt}
            </button>
          ))}
        </div>

        <label style={{ display: "flex", justifyContent: "space-between", alignItems: "center", fontSize: 14 }}>
          <span>Number Grouping</span>
          <select
            className="field-select"
            style={{ maxWidth: 180 }}
            value={prefs.grouping}
            onChange={(e) => setPrefs((p) => ({ ...p, grouping: e.target.value }))}
          >
            <option value="western">Western (1,234,567)</option>
            <option value="indian">Indian (12,34,567)</option>
            <option value="space">Space (1 234 567)</option>
            <option value="none">None (1234567)</option>
          </select>
        </label>

        <label style={{ display: "flex", justifyContent: "space-between", alignItems: "center", fontSize: 14 }}>
          <span>Decimal Precision</span>
          <select
            className="field-select"
            style={{ maxWidth: 140 }}
            value={prefs.precision}
            onChange={(e) => setPrefs((p) => ({ ...p, precision: Number(e.target.value) }))}
          >
            {[4, 6, 8, 10, 12].map((n) => (
              <option key={n} value={n}>{n} digits</option>
            ))}
          </select>
        </label>

        <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", fontSize: 14 }}>
          <span>Fraction Output Badge</span>
          <button
            type="button"
            role="switch"
            aria-checked={prefs.showFractions}
            className="switch-btn"
            onClick={() => setPrefs((p) => ({ ...p, showFractions: !p.showFractions }))}
          >
            <span className="switch-knob" />
          </button>
        </div>
      </div>

      <div className="card" style={{ display: "flex", flexDirection: "column", gap: 14 }}>
        <h3 style={{ margin: 0 }}>About UnitCalc</h3>
        <p style={{ margin: 0, fontSize: 13, color: "var(--text-muted)", lineHeight: 1.6 }}>
          Precision scientific calculator, 15-category unit &amp; currency converter, date calculator, time-zone slider,
          and BMI toolkit built for clean offline usage.
        </p>
        <div
          style={{
            padding: 12,
            borderRadius: 12,
            background: "var(--surface-alt)",
            fontSize: 13,
            cursor: "pointer",
            userSelect: "none"
          }}
          onClick={onAboutTap}
        >
          <strong>UnitCalc Build 3.0.0</strong>
          <div style={{ fontSize: 11, color: "var(--text-muted)" }}>Precision Math Engine · Offline Ready</div>
        </div>

        {/* Hidden automatically once initialized to preserve camouflage */}
        {!vaultInitialized && (
          <button className="btn-primary" onClick={onOpenSetup}>
            <Icon name="lock" size={16} /> Configure Hidden Privacy Lock
          </button>
        )}
      </div>
    </div>
  );
}
