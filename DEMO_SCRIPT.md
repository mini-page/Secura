# Secura v3.0 Official Demo Script 🎬

## Part 1: Ecosystem Website & `.secura` v2 Inspector (`/`)
1. Open `http://localhost:5173/` (or deployed Vercel URL).
2. Highlight the **Secura Ecosystem Landing Page** and navigate to **`/security`**.
3. Drop any `.secura` file into the **Interactive Container Inspector** to display its `SEC2` magic bytes, PBKDF2 `310,000` iteration count, `256 KiB` chunk size, CSPRNG salt, and base nonce—all computed locally with zero password required.

## Part 2: First-Launch Onboarding & Calculator Camouflage (`/app` or Android `UnitCalc`)
1. Open `/app` (or launch **UnitCalc** on Android).
2. Walk through the **4-Step Guided Onboarding Wizard**:
   - Step 1: Zero-Knowledge Overview.
   - Step 2: Configure **Real PIN** (`7391`) + collapsible **Decoy PIN** (`1234`) & **Panic PIN** (`9999`).
   - Step 3: Enable **History Panel Biometric Unlock**, Camera Intruder Selfie, Storage-Hide Originals prompt, and Launcher Icon Disguise (`UnitCalc` / `CalcLite` / `UnitTools`).
   - Step 4: Test inside the **Live Calculator Trigger Sandbox** — type `7391` + `=` to arm the vault and permanently hide onboarding behind UnitCalc.
3. Demonstrate that UnitCalc operates as a genuine scientific calculator & multi-tool (`sin(30)+2(3+4)`, 15-category Unit Converter, Date Calculator, Time Zones, BMI) and point out that all onboarding & lock UI vanishes from the calculator (`History` top-right holds the optional discreet biometric trigger).

## Part 3: Zero-Knowledge Vault, Password Manager & Refreshed UI
1. Type `7391` and press `=` on the calculator keypad (note the subtle 1s fill animation on `=` during KDF unlock, or soft-red flash if a wrong numeric PIN is entered, plus the discreet biometric icon in History top-right).
2. Browse the **"Secure Your Life"** Home screen and the 3-tab expanding floating bottom pill navbar (**Home / Vault / Settings**) paired with the circular `+` quick-import button:
   - Import photos, videos, audio, PDFs, ZIP/DOCX archives, CSV/JSON/Markdown/Code, or binaries and view them **strictly in-app** (plus remove unencrypted Gallery originals on import, or restore originals anytime from inside Vault / Viewer).
   - Organize inside encrypted **Folders**, manage site logins inside the **Passwords** tab, or test **Text Cipher (`SECURA_MSG:`)**, **CSPRNG Generator**, and **Photo EXIF Stripping** in **Tools**.
   - Open **Settings** to customize **Light/Dark/Auto + 6 accent swatches + custom `.ttf` fonts**, inspect readable **Activity & Intruder Selfie Logs**, recover items in **Recycle Bin**, or update PINs behind the **Scrambled `Verify Current PIN` 2FA Keypad**.

## Part 4: Coercion Defense (Decoy & Panic Protocols)
1. Press **Lock** (`Esc` on Web, or shake phone on Android) — vault locks instantly back to `0`.
2. Under simulated duress, enter `1234` + `=` — the customizable **Decoy Vault** opens with seeded sample shopping/study notes & CSVs (plus any harmless files added via **Decoy Setup**), leaving the Real Vault invisible.
3. Demonstrate `9999` + `=` (optional) to silently wipe local keys and reset cleanly to `0`.
