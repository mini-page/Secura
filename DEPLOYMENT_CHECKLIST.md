# Secura Deployment & Release Checklist 🚀

Because Secura v3 is **100% client-side and offline-first**, there is no backend database, Redis, or server hosting required.

---

## 1. Web Ecosystem & Calculator PWA (Vercel / Cloudflare Pages / Netlify)

1. Connect the repository and set **Root Directory** to `web`.
2. Build settings:
   - **Build Command:** `npm run build`
   - **Output Directory:** `dist`
3. Verify `web/vercel.json` contains the SPA rewrite rule (`/(.*) -> /index.html`) so `/app`, `/security`, `/docs`, and `/downloads` resolve directly on refresh.
4. Post-deploy verification:
   - Run `npm test` (verifies `.secura` v2 crypto, PIN verification, and calculator math).
   - Open `/` and confirm zero 404 assets or console errors.
   - Open `/app`, test offline Service Worker reload, test `Setup Lock -> Real PIN -> Vault`, and test `.secura` export/decrypt.

---

## 2. Native Android Release (`android/`)

1. Verify JDK 17 (`JAVA_HOME`) and Android SDK (API 36) are configured.
2. Run full unit tests and build ABI-split APKs:
   ```bash
   cd android
   gradle testDebugUnitTest assembleDebug assembleRelease
   ```
   Outputs per-ABI APKs (`armeabi-v7a`, `arm64-v8a`, `x86`, `x86_64`) plus `universal`. For release signing, configure `android/keystore.properties` or `SECURA_KEYSTORE_*` environment variables (do **not** commit `.jks`, `.keystore`, or `keystore.properties`).
3. Verify on physical device via ADB:
   ```bash
   adb install -r android/app/build/outputs/apk/debug/app-arm64-v8a-debug.apk
   ```
   - Confirm launcher displays **UnitCalc** (zero internet permission in App Info).
   - Confirm `FLAG_SECURE` blocks screenshots inside the Vault while allowing screenshots on the Calculator screen.
   - Verify `.secura` v2 export/import interoperability between Android and Web `/app`.
