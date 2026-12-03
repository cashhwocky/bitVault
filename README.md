# bitVault

An encrypted photo, video and file locker for **bitDroid**, behind your fingerprint, face, PIN or password.

Add photos and videos from your gallery (or any file from Files, or "Share to bitVault"). bitVault encrypts them, checks the encrypted copy reads back perfectly, then removes the originals from your gallery (Android asks you to confirm first). Only bitVault can show them after that.

## Features
- **Unlock with** a PIN or password, plus optional fingerprint / face (Class 3 biometrics, Keystore-bound)
- **Photos, Videos, Files** tabs with the bitHome / bitMessages floating slider tab bar: drag the pill or swipe the pages
- Full-screen viewer: swipe between items, double-tap to zoom, encrypted video streams straight from the vault (no decrypted copy on disk)
- **Restore** puts items back in your gallery (`Pictures/bitVault`, `Movies/bitVault`, `Downloads/bitVault`)
- Auto-lock when you leave (right away, 30 s, 1 min, 5 min), wrong-PIN lockout, blocked screenshots and recents preview
- Material You colors, cookie shapes, squishy buttons

## Security
- AES-256-GCM in 256 KiB authenticated chunks (index + last-chunk flag in the AAD)
- A random master key, wrapped by your PIN/password (PBKDF2-HMAC-SHA256, 210k rounds) and optionally by a Keystore key that needs a strong biometric
- Nothing leaves the phone; app backup is disabled

**Uninstalling bitVault, clearing its data, or forgetting your PIN/password erases everything inside.** Restore first.

## Build
`gradle :app:assembleRelease` (Gradle 8.14, JDK 17). Every push to `main` builds an APK; a GitHub release is created when `versionName` changes.

Made by Alex Desrosier
