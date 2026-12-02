# Secura Design Guidelines (Web, Website & Android Material 3) 🎨

Secura v3 unifies a stealth **Unitto-inspired Utility Surface (`UnitCalc`)** with a high-trust **Zero-Knowledge Vault** under one cohesive design language.

---

## 💎 Core Philosophy: "Stealth Outside, Transparency Inside"
- **First-Launch Onboarding (`OnboardingScreen` / `OnboardingWizard`):** Clean 4-page Light/Dark tour (`Welcome to Secura — The Locker Concept` -> `Important Warning: Local Storage Only` -> `Configure Primary/Decoy/Panic PINs` -> `Live Calculator Trigger Sandbox`), replayable anytime from Settings.
- **Surface Camouflage (`/app` & `UnitCalc`):** Uses tactile Unitto-inspired Material 3 geometry (curved display surface, handle pill, borderless scientific row, circular keypad, discreet History top-right biometric button). Once a PIN is configured, `=` gently shows a 1s-delayed subtle fill sweep during slow unlock or a subtle soft-red tint on a wrong PIN attempt.
- **Unlocked Vault (`Home / Vault / Settings` + Direct `+` FAB):** Minimal `"Secura"` brand header, `"Secure Your Life"` hero card, `"RECENT IMPORTS"` + `"X.X MB USED"` badge, 3-tab expanding floating bottom pill navbar (only active tab displays its text label) beside a circular `+` file import button, Folders, Password Manager, Crypto Lab, Scrambled `Verify Current PIN` 2FA keypad, and grouped Appearance/Security/Manage Settings.

---

## 🎨 Color & Typography Tokens

- **Themes & Swatches:** Full **Light**, **Dark**, and **System Auto** modes with 6 selectable accent palettes (`#575992` Indigo, `#00995D` Emerald, `#D81B48` Crimson, `#7C3AED` Violet, `#D97706` Amber, `#0D9488` Teal).
- **Fonts:** Bundled `RammettoOne-Regular` (brand wordmark `"Secura"`), `GoogleSansRounded-Bold` (clean rounded UI), System default, plus user-imported custom `.ttf`/`.otf` fonts.

| Role | Light Value | Dark Value | Usage |
| :--- | :--- | :--- | :--- |
| **Primary (Indigo)** | `#575992` | `#7C7FC2` | Brand accent, `=` button, primary CTAs, active tabs |
| **Tonal Container** | `#E8E9F6` | `#252747` | Calculator operator tiles, active navigation pills |
| **Background** | `#F4F6FA` | `#0E1117` | App canvas & page background |
| **Surface / Card** | `#FFFFFF` | `#161B23` | Elevated cards, keypad base, navigation rail |
| **Surface Alt** | `#EEF1F7` | `#1D232E` | Expression display, input fields, converter tiles |
| **Success (Emerald)** | `#10B981` | `#10B981` | Valid AEAD auth, Fortress passwords, normal BMI |
| **Warning (Amber)** | `#F59E0B` | `#F59E0B` | Fair entropy, clipboard scrub countdown |
| **Danger (Rose)** | `#EF4444` | `#EF4444` | `AC` key, Weak passwords, Panic Lock, Intruder alerts |
| **Terminal BG** | `#111827` | `#111827` | Security Console & `.secura` v2 spec blocks |

---

## 🔠 Typography
- **UI & Keypad:** `Inter` (weights `400–800`, crisp tabular legibility on numbers and operators).
- **Cryptographic Telemetry & Code:** `Space Mono` (hashes, `.secura` byte specs, console logs, encrypted note editor).

---

## 🧩 Layout & Iconography
- **Adaptive Navigation:** Persistent left rail on wide desktop displays; Material `ModalNavigationDrawer` on Android & compact mobile viewports.
- **Custom Stealth Iconography:** Rounded Indigo squircle enclosing 4 Unitto-inspired operator tiles (`+`, `−`, `×`) with an Emerald `#10B981` `=` tile — completely original to Secura/UnitCalc without reusing Unitto's proprietary logo.
- **Motion & Accessibility:** Honors `prefers-reduced-motion`, includes keyboard shortcuts (`0-9`, operators, `Enter`/`=`, `Esc` Panic Lock), and enforces high contrast in both Light and Dark themes.
