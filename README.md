# Secura v3.0 (`UnitCalc`) 🛡️

**Zero-Knowledge Encrypted Vault & Privacy Sandbox — Camouflaged as an Expressive Scientific Calculator & Unit Converter.**

Secura v3 rebuilds the entire ecosystem around **100% client-side, zero-telemetry cryptography** across **Web PWA** (`web/`) and **Native Android Kotlin / Jetpack Compose** (`android/`), paired with a dedicated **Secura Ecosystem Website** (`/`).

---

## ✨ What’s New in v3.0

- **Unitto-Inspired Calculator Camouflage (`/app` & Native Android `UnitCalc`):**
  - Full scientific expression evaluator (`sin`, `cos`, `tan`, `asin/acos/atan`, `sinh/cosh/tanh`, `ln`, `log`, `√`, `^`, `n!`, `%`, `π`, `e`, `DEG/RAD`, fractional output badge, Indian/Western/Space number grouping, physical keyboard shortcuts, pinnable history).
  - **15-Category Unit & Offline Currency Converter** (Length, Mass, Temperature, Area, Volume, Speed, Data Storage SI/IEC, Time, Pressure, Energy, Fuel Economy, Currency with custom rates) + smart global search.
  - **Date Calculator**, **World Time Zone Slider**, and **BMI Calculator**.
  - Styled strictly in Secura's Indigo (`#575992`) Material 3 design language with original calculator icons (zero visible vault clues once configured).
- **Cross-Platform `.secura` v2 Streaming Container:**
  - Chunked **AES-256-GCM** (`256 KiB` chunks) with **PBKDF2-HMAC-SHA256** (`310,000` iterations) and per-chunk **AAD** (`prefix || chunkIndex || isFinal`) preventing chunk reordering and truncation.
  - Encrypted JSON metadata header (`name`, `mime`, `kind`, `size`, `createdAt`, `noteTitle`) so renaming `.secura` files never loses original filenames or file types.
  - **100% Backwards Compatible** with legacy `.secura` v1 containers and **byte-for-byte interoperable** between the Web PWA and Native Android app.
- **True Dual-Key Plausible Deniability & Anti-Forensics:**
  - **Primary PIN + `=`** unlocks the **Real Vault**.
  - **Decoy PIN + `=`** derives a completely independent **Decoy Vault** populated with realistic harmless notes and items.
  - **Panic PIN + `=`** silently shreds local vaults and resets the calculator display to `0`.
  - **Discrete Biometric & Subtle Feedback:** When opted in, a subtle fingerprint trigger appears exclusively in the **top-right corner of the History panel**. If PIN verification takes >= 1 second, the `=` button gently animates a subtle bottom-to-top fill sweep, or flashes a brief soft-red tint when a configured PIN mismatches.
  - **Universal In-App Format Engines & Security Suite (AstraCrypt-Inspired):** Imported multimedia and documents stay encrypted locally, can optionally remove original unencrypted Gallery/storage copies via Android SAF / `MediaStore.createDeleteRequest`, restore cleanly back to device storage anytime, and organize inside **hierarchical encrypted folders** + a recoverable **Recycle Bin**. Includes an encrypted **Password Manager**, **CSPRNG Generator**, **Text Cipher (`SECURA_MSG:`) Lab**, and **Photo EXIF Metadata Stripper**.
  - **Secura Refreshed UI, Custom Typography & Decoy Customization:** Features `RammettoOne` display branding + `GoogleSansRounded` UI typography (plus System or user-uploaded `.ttf`/`.otf` custom fonts), `Light / Dark / Auto` themes, 6 accent color swatches, a 3-tab expanding floating pill navbar (`Home`, `Vault`, `Settings`) with a dedicated direct `+` FAB, a **Scrambled 0-9 `Verify Current PIN` 2FA Gate**, readable **Activity & Intruder Selfie Timeline Logs**, and customizable **Decoy Space sample packs**.

---

## 🏗️ Ecosystem Structure

```text
Secura/
├── web/                  Ecosystem Website (/ , /security, /docs, /downloads)
│                         & Disguised UnitCalc + Vault PWA (/app)
├── android/              Native Android Kotlin + Jetpack Compose app
├── README.md             Ecosystem overview & quick start
├── SECURITY.md           .secura v2 specification & threat model
├── DESIGN_GUIDELINES.md  Secura Indigo & Material 3 design system
├── DEMO_SCRIPT.md        Step-by-step demonstration script
├── DEPLOYMENT_CHECKLIST.md Static PWA & Android APK release checklist
└── CONTRIBUTING.md       Setup, testing & contribution guide
```

> **Zero-Server Architecture:** Legacy Django and Node server prototypes were retired in v3.0 so zero files, passwords, keys, metadata, or telemetry ever leave your device.

---

## 🚀 Quick Start

### 1. Web Ecosystem & Calculator PWA (`web/`)
```bash
cd web
npm install
npm test
npm run dev
```
- **Ecosystem Website:** `http://localhost:5173/` (`/`, `/security`, `/docs`, `/downloads`)
- **Disguised Calculator & Vault App:** `http://localhost:5173/app`

### 2. Native Android App (`android/`)
Requires Android SDK (API 36) and JDK 17.
```bash
cd android
gradle testDebugUnitTest assembleDebug assembleRelease
# Or use Android Studio / Gradle wrapper
```
Install directly on a connected device via ADB (per-ABI or universal split APK):
```bash
adb install -r android/app/build/outputs/apk/debug/app-arm64-v8a-debug.apk
# Or: android/app/build/outputs/apk/debug/app-universal-debug.apk
```

---

## 📚 Documentation & Attribution

- Security Specification & Threat Model: [SECURITY.md](SECURITY.md)
- Visual & Interaction System: [DESIGN_GUIDELINES.md](DESIGN_GUIDELINES.md)
- Live Demo Walkthrough: [DEMO_SCRIPT.md](DEMO_SCRIPT.md)
- Deployment Checklist: [DEPLOYMENT_CHECKLIST.md](DEPLOYMENT_CHECKLIST.md)
- **UX & Architecture Inspiration:** Calculator workflows draw inspiration from [sadellie/unitto](https://github.com/sadellie/unitto) (GPL-3.0), and streaming encrypted vault concepts draw inspiration from [gromif/AstraCrypt](https://github.com/gromif/AstraCrypt), independently implemented using Secura's original icons, code, and Material 3 Indigo design language.

## 📄 License

MIT. See [LICENSE](LICENSE).
