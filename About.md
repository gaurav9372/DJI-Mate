# TesserSync

A modernized Android client for wireless media offloading from DJI Osmo cameras — forked from [**Osmosis**](https://github.com/KonradIT/osmosis) by Konrad Iturbe with a focus on smoother performance, cleaner UI, and better usability (primarily tested for **DJI Osmo Action 5 Pro**).

> **No DJI SDK dependencies, no logins, no cloud telemetry, no activation servers.**
> Installs **side-by-side** with the official Osmosis app thanks to a separate `applicationId` (`dev.gaurav9372.tessersync`).

---

## Status & Roadmap

Track current progress, audit findings, and the phased UI/UX redesign plan in [**REVAMP_ROADMAP.md**](REVAMP_ROADMAP.md).

- **Branch:** `main` (fork of `KonradIT/osmosis`, with `upstream` set read-only)
- **Base version:** Osmosis `1.6.1-rc2` (`versionCode 47`)
- **Primary camera:** DJI Osmo Action 5 Pro
- **UI/UX:** Cinema Slate + Action Amber dark-first theme — minimal **Home** screen (animated dot-grid background + feature slider), unified **Find My Device** bottom sheet (Quick Setup + 1-device segmented signal ring / multi-device list), and **Settings** (`General Settings`, `Diagnostic Logs` `.log.gz` share, `About App`, `Supported Devices`, `Contributors & Credits`, `Privacy & Legal`, `Creator`)
- **Upstream protocol roadmap:** [ROADMAP.md](ROADMAP.md)
- **Reverse-engineered DUML protocol docs:** [MEDIA_PROTOCOL.md](MEDIA_PROTOCOL.md)

---

## Core Features (Inherited from Osmosis)

- **Wireless media browsing** with thumbnails straight off the camera (`192.168.2.1`)
- **Low-res streaming preview** — scrub any clip without downloading first
- **In-preview trimming** — set in/out points and download only that slice in original high-res quality
- **Frame grab** — save a paused frame as a full-resolution JPEG straight from the high-res clip
- **Resumable downloads** directly to your phone's gallery via Android `MediaStore`
- **JPEG + DNG sidecar download** support
- **Multi-camera memory** with in-range detection and launcher shortcuts
- **Favorite / delete** media directly on the camera
- **Live camera status** — battery, connection, and SD / internal storage
- **GPS sync** (R-SDK) and **RTMP livestream** support

## Supported Cameras

Works on the same hardware supported by `KonradIT/osmosis` `main`:

- **Verified:** Osmo Action 5 Pro / Xtra Edge Pro, Osmo Action 6, Osmo Action 4, Osmo Nano, Osmo Pocket 3, Osmo Pocket 4 / 4 Pro, DJI Mavic 3 (QuickTransfer)
- **In progress upstream:** Osmo Action 2 / 3, DJI Neo 2, DJI Mini 3
- *(Osmo Action 1 uses a separate protocol on upstream's `support-osmo-action-1` branch.)*

---

## Getting Started

1. Enable **Bluetooth** and **Wi-Fi** on your phone and grant the prompted permissions.
2. Power on your camera, open **TesserSync**, and tap it in the **Cameras** list.
3. Approve the pairing prompt on the camera screen (shown as `OSMO`).
4. Approve the Android **"Join Wi-Fi"** dialog when prompted.
5. Browse, preview, trim, and queue clips — tap **Download** to save them to your gallery.

## Privacy

Talks only to your camera's local access point (`192.168.2.1`). No analytics, no accounts, no cloud, and no unnecessary storage permissions (uses Android `MediaStore` APIs).

---

## Requirements & Build

- **Android 10+** (`minSdk 29`), **Bluetooth LE**
- **Toolchain:** AGP `8.13.2` · Gradle `8.14.5` · Kotlin `1.9.24` · JDK `17–21` · `compileSdk 36` / `targetSdk 36`

Build a debug APK locally:

```powershell
.\gradlew.bat assembleDebug
```

Output: `app/build/outputs/apk/debug/app-debug.apk`

### Keeping in Sync with Upstream

`upstream` (`KonradIT/osmosis`) is configured as read-only (`no_push`):

```powershell
git fetch upstream
git merge upstream/main
```

---

## Credits & License

TesserSync is a fork of [**Osmosis**](https://github.com/KonradIT/osmosis) by **Konrad Iturbe** and builds on the open-source reverse-engineering work documented there (including [dji-remote](https://github.com/dimadesu/dji-remote), [osmo-download](https://github.com/SemiConscious/osmo-download), [DJI-Wifi-Connect](https://github.com/sniffingpickles/DJI-Wifi-Connect), [lib-osmo-ble](https://github.com/yigitkonur/lib-osmo-ble), [dji_protocol](https://github.com/samuelsadok/dji_protocol), [reverse-engineering-dji](https://github.com/xaionaro/reverse-engineering-dji), and DJI's [Osmo-GPS-Controller-Demo](https://github.com/dji-sdk/Osmo-GPS-Controller-Demo)).

Licensed under the [**MIT License**](LICENSE.txt) — `Copyright (c) 2026 Konrad Iturbe`.

## Disclaimer

Independent third-party project — **not affiliated with, authorized, or endorsed by DJI**. "DJI" and "Osmo" are trademarks of their respective owners. Use at your own risk.
