# Secura Web Ecosystem & UnitCalc PWA (`web/`)

## Overview
- **`/`, `/security`, `/docs`, `/downloads`**: Public Secura Ecosystem Website featuring the interactive `.secura` v2 Container Inspector, threat model, documentation, and PWA/Android install hub.
- **`/app`**: Stealth **UnitCalc** PWA (Scientific Calculator, 15-category Unit & Offline Currency Converter, Date Calculator, Time Zones, BMI) disguising the full **Secura Zero-Knowledge Vault** (IndexedDB AES-256-GCM storage, Dual-Key Real/Decoy/Panic PINs, In-Memory Media Viewer, Live Security Console).

## Commands
```bash
npm install
npm test        # Runs Node crypto & math unit tests (web/tests/)
npm run dev     # Starts Vite dev server on http://localhost:5173
npm run build   # Builds production bundle to dist/
```
