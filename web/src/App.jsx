import React, { useCallback, useEffect, useState } from "react";
import { WebsitePages } from "./pages/WebsitePages.jsx";
import { CalculatorApp } from "./pages/CalculatorApp.jsx";

const THEME_KEY = "secura_theme_v3";

function normalizePath(pathname) {
  if (pathname.startsWith("/app")) return "/app";
  if (pathname === "/security" || pathname === "/docs" || pathname === "/downloads") {
    return pathname;
  }
  return "/";
}

export default function App() {
  const [route, setRoute] = useState(() => normalizePath(window.location.pathname));
  const [theme, setTheme] = useState(() => localStorage.getItem(THEME_KEY) || "system");
  const [toasts, setToasts] = useState([]);
  const [installPrompt, setInstallPrompt] = useState(null);

  const pushToast = useCallback((message, type = "info") => {
    const id = `${Date.now()}_${Math.random().toString(36).slice(2, 7)}`;
    setToasts((list) => [...list, { id, message, type }]);
    setTimeout(() => setToasts((list) => list.filter((t) => t.id !== id)), 3200);
  }, []);

  const navigate = useCallback((nextPath) => {
    const normalized = normalizePath(nextPath);
    if (window.location.pathname !== normalized) {
      window.history.pushState({}, "", normalized);
    }
    setRoute(normalized);
    window.scrollTo({ top: 0, behavior: "smooth" });
  }, []);

  useEffect(() => {
    const onPop = () => setRoute(normalizePath(window.location.pathname));
    window.addEventListener("popstate", onPop);
    return () => window.removeEventListener("popstate", onPop);
  }, []);

  // Theme resolution + live OS dark/light change listener
  useEffect(() => {
    try {
      localStorage.setItem(THEME_KEY, theme);
    } catch {}
    const mq = window.matchMedia("(prefers-color-scheme: dark)");
    const apply = () => {
      const resolved = theme === "system" ? (mq.matches ? "dark" : "light") : theme;
      document.documentElement.dataset.theme = resolved;
    };
    apply();
    mq.addEventListener("change", apply);
    return () => mq.removeEventListener("change", apply);
  }, [theme]);

  // Dynamic camouflage title & favicon switching between Website (/) and Disguised App (/app)
  useEffect(() => {
    const iconLink = document.querySelector("link[rel='icon']");
    if (route === "/app") {
      document.title = "UnitCalc — Calculator & Unit Converter";
      if (iconLink) iconLink.setAttribute("href", "/icons/calc-192.png");
    } else {
      const titles = {
        "/": "Secura — Zero-Knowledge Privacy & Stealth Vault",
        "/security": "Secura — .secura v2 Spec & Threat Model",
        "/docs": "Secura — Documentation & User Manual",
        "/downloads": "Secura — Web PWA & Android Downloads"
      };
      document.title = titles[route] || titles["/"];
      if (iconLink) iconLink.setAttribute("href", "/icons/secura-192.png");
    }
  }, [route]);

  // Capture browser PWA install prompt
  useEffect(() => {
    const onBeforeInstall = (e) => {
      e.preventDefault();
      setInstallPrompt(e);
    };
    window.addEventListener("beforeinstallprompt", onBeforeInstall);
    return () => window.removeEventListener("beforeinstallprompt", onBeforeInstall);
  }, []);

  async function handleTriggerInstall() {
    if (!installPrompt) return;
    installPrompt.prompt();
    await installPrompt.userChoice;
    setInstallPrompt(null);
  }

  return (
    <>
      {route === "/app" ? (
        <CalculatorApp
          theme={theme}
          setTheme={setTheme}
          navigate={navigate}
          pushToast={pushToast}
        />
      ) : (
        <WebsitePages
          route={route}
          navigate={navigate}
          theme={theme}
          setTheme={setTheme}
          installPrompt={installPrompt}
          onTriggerInstall={handleTriggerInstall}
        />
      )}

      <div className="toast-stack" aria-live="polite">
        {toasts.map((t) => (
          <div key={t.id} className={`toast ${t.type}`}>
            {t.message}
          </div>
        ))}
      </div>
    </>
  );
}
