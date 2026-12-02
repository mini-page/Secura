# Secura Native Android (`UnitCalc`)

Native Kotlin + Jetpack Compose + Material 3 application camouflaged as **UnitCalc**.

## Highlights
- **Zero `INTERNET` Permission:** 100% offline execution.
- **Stealth Calculator Suite:** Scientific expression evaluator (`DEG/RAD`, `INV`, fraction output, Indian/Western/Space grouping, history sheet), 12-category Unit & Currency Converter, Date Calculator, Time Zones, and BMI.
- **Cross-Platform `.secura` v2 Codec:** `SecuraCipher.kt` produces and reads the exact same `.secura` v2 chunked AES-256-GCM containers as the Web PWA.
- **Hardware & Sensor Security:** Android Keystore config sealing, `FLAG_SECURE` screen/recents block inside the Vault, Accelerometer Shake & Face-Down panic lock, Switchable Launcher Icon Aliases (`UnitCalc`, `CalcLite`, `UnitTools`), BiometricPrompt gate, Media3 in-memory `ByteArrayDataSource` video/audio playback, `PdfRenderer` PDF viewer, and optional CameraX silent intruder capture.

## Build & Install
```bash
gradle testDebugUnitTest assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```
