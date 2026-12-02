# Contributing to Secura

Thank you for contributing to the Secura Zero-Knowledge Ecosystem.

## Repository Layout
- `web/`: Vite + React Ecosystem Website (`/`, `/security`, `/docs`, `/downloads`) and Disguised Calculator/Vault PWA (`/app`)
- `android/`: Native Android Kotlin + Jetpack Compose (`com.secura.unitcalc`)

## Development & Tests

```bash
# Web tests & dev server
cd web
npm install
npm test
npm run dev

# Android unit tests & debug APK
cd android
gradle testDebugUnitTest assembleDebug
```

## Guidelines
- Keep all cryptographic formats byte-for-byte consistent between `web/src/crypto/securaFormat.js` and `android/app/src/main/java/com/secura/unitcalc/crypto/SecuraCipher.kt`.
- Never commit secrets, `.env` files, build outputs (`dist/`, `build/`, `*.apk`), or keystores.
- Add unit tests whenever modifying `.secura` framing, PIN verification, or the recursive-descent math engine.
