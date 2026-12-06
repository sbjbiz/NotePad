<div align="center">

<img src="docs/icon.svg" width="96" alt="NotePad icon">

# NotePad

**A tiny, private notepad for Android. No internet, no ads, no tracking.**

[![Download](https://img.shields.io/github/v/release/sbjbiz/NotePad?label=download&style=flat-square&color=111111)](https://github.com/sbjbiz/NotePad/releases/latest)
[![Android 10+](https://img.shields.io/badge/Android-10%2B-111111?style=flat-square)](#requirements)
[![Size](https://img.shields.io/badge/size-~85%20KB-111111?style=flat-square)](https://github.com/sbjbiz/NotePad/releases/latest)
[![License](https://img.shields.io/badge/license-GPL--3.0-111111?style=flat-square)](LICENSE)

[Download](#download) · [Features](#features) · [Privacy](#privacy-and-security) · [Requirements](#requirements)

</div>

## Download

Get the latest version from **[Releases](https://github.com/sbjbiz/NotePad/releases/latest)**: download the `.apk` file and open it on your phone.

If Android asks, allow your browser or file manager to install unknown apps. On Samsung phones, Auto Blocker (Settings → Security and privacy) can block the install; turn it off while you install, then turn it back on.

## Features

- Notes save themselves as you type, a second after you stop.
- Search finds text in any note.
- Deleted notes go to a recycle bin, where you can restore them or delete them for good.
- An optional fingerprint, face or PIN lock (Settings → Fingerprint / face lock). Once on, it asks every time NotePad opens.
- The Recents screen shows a blank preview instead of your notes. On Android 10 to 12 this works while the lock is on, and it also blocks screenshots there.
- Your keyboard is asked not to learn words from your notes or searches.
- Tap a web address or email in a note to open it. You can turn this off.
- Four text sizes, from Small to Extra large.
- Export every note to one encrypted backup file and import it on any phone.
- A pure black, monochrome design that suits OLED screens.

The whole app is about 85 KB. It uses no third-party libraries, so there is very little code to trust.

## Privacy and security

NotePad has no Internet permission, so Android doesn't let it connect to anything. The only permission it asks for is the fingerprint and face lock (`USE_BIOMETRIC`). There are no ads, no analytics, no crash reporting and no accounts. Cloud backup and phone-to-phone transfer are both turned off for the app, so your notes leave the phone only when you export them yourself.

Every note is encrypted with AES-256-GCM before it is saved. The encryption key is itself locked by a key in the Android Keystore, which lives in your phone's secure hardware and can't be copied off the device. The code is in [`Crypto.kt`](app/src/main/java/com/sbjbiz/notepad/Crypto.kt).

### The backup password

You make up the backup password yourself. When you tap Export backup in Settings, NotePad asks you to type a password twice, then encrypts the backup file with it. When you import that file, on this phone or a new one, NotePad asks for the same password.

The password is not stored anywhere, and there is no way to reset it. If you forget it, that backup can't be opened, so keep the password somewhere safe.

### Limits

- Only the note text is encrypted. Each note's date, and whether it's in the recycle bin, are stored as plain values so the list can be sorted.
- There is no server and no sync. If you uninstall NotePad or lose your phone, your notes are gone unless you exported a backup.
- Encryption protects notes copied off the phone and backup files. It can't protect them from someone who controls your unlocked phone, so use a screen lock.
- If NotePad ever can't open your notes (for example after a system problem), it offers to restore a backup or start fresh instead of crashing.

## Requirements

- Android 10 or newer
- Any screen lock (fingerprint, face, PIN, pattern or password) for the app lock. Without one, NotePad opens unlocked.
- Face unlock works only on phones whose maker lets apps use it. Fingerprint and PIN work everywhere.

## Build locally (optional)

With the Android SDK and JDK 17 installed:

```
gradle assembleDebug
```

The APK lands in `app/build/outputs/apk/debug/`.

## Contributors

- [sbjbiz](https://github.com/sbjbiz), creator and maintainer
- [Claude](https://claude.ai) by Anthropic, co-author

## License

GPL-3.0, see [LICENSE](LICENSE).
