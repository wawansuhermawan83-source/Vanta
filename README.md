<div align="center">
  <img src="docs/banner.png" alt="VANTA — Android tuning console">
  <h1>VANTA</h1>
  A free, black-and-white tuning console for the Android settings your ROM hides.<br>
  422 snapshot-backed tweaks across 15 categories — 107 performance, 240 OEM-specific — with deep coverage for Samsung, Xiaomi, OPPO, OnePlus, Honor, Transsion and Vivo.
  <br><br>
  <a href="https://github.com/fleurdeur/Vanta/releases"><img src="https://img.shields.io/github/v/release/fleurdeur/Vanta?style=flat-square"></a>
  <a href="https://github.com/fleurdeur/Vanta/releases"><img src="https://img.shields.io/github/downloads/fleurdeur/Vanta/total?style=flat-square"></a>
  <img src="https://img.shields.io/badge/license-MIT-000000?style=flat-square">
  <img src="https://img.shields.io/badge/platform-Android%2010%2B-000000?style=flat-square">
  <img src="https://img.shields.io/badge/price-free-000000?style=flat-square">
  <br><br>
  <a href="https://github.com/fleurdeur/Vanta/releases/latest"><img src="https://img.shields.io/badge/Download-APK-000000?style=for-the-badge&logo=android&logoColor=white" width="220" alt="Download the APK"></a>
  <br><sub>Direct APK from GitHub Releases. No Play Store, no account, no ads.</sub>
</div>

> **No root required.** VANTA drives an ADB-level shell through [Shizuku](https://shizuku.rikka.app/). Root works too, but it is optional.

---

## Features ✨

- **422 tweaks, 15 categories, 240 OEM-specific.** 107 performance entries, including 53 settings keys, 26 ActivityManager flags and 21 reversible package disables, plus seven OEM families with their own package and settings modules.
- **Snapshot-backed writes.** Every change reads the original value first, writes, then reads it back. If the ROM refuses the write, the snapshot is restored immediately.
- **A visible guard.** Display size, density and refresh-rate changes start a 15-second countdown. Ignore it and the previous state returns automatically, even if you background the app.
- **Crash-safe recovery.** Pending changes are recovered on the next launch and after a reboot, so an interrupted write cannot strand your display settings.
- **One-tap profiles.** Balanced, Performance, Battery, Gaming, Privacy, Low Latency, Thermal Relief, Media and Minimal, each built from reversible steps.
- **App freezer.** Removes OEM bloat for user 0 with `pm disable-user`, then re-enables the exact package. No app data is deleted.
- **Settings database editor.** Scans the real `system`, `secure` and `global` tables with `settings list`, shows the deepest keys on the device with curated explanations where verified and honest "inferred/undocumented" labels where not, edits values with `settings put`/`delete`, reads them back, and snapshots/restores whole tables.
- **Game engine.** Per-app resolution downscale, FPS cap, game mode, renderer backend (`native`, `ANGLE`, `Vulkan`, `OpenGL ES`, `Skia+Vulkan`, `Skia+GL`), global ANGLE override and experimental `game_overlay` flags. Two command paths: `cmd game` and `device_config put game_overlay`, with live read-back and a full reset. Device-wide ROM gaming keys are editable from the same tab.
- **Local brain / future sight.** Scores memory pressure, thermal state, storage, CPU and risky tweaks with an additive, fully explained model. Detects opposing tweaks, ranks opportunities from live telemetry, and projects what a tweak or value change would do — with the formula and a confidence label for every number. Runs entirely on-device.
- **In-app updates.** Checks GitHub Releases, shows the version and size, downloads the signed APK inside the app, verifies the published SHA-256, opens the installer and deletes the downloaded file. No account, no analytics, no background uploads.
- **One-shot maintenance actions.** Boost/cache trim, background kill, thermal-state reset, Doze, idle maintenance, battery-stat reset, AOT/dexopt compilation and radio controls.
- **Live monitor.** Smoothed CPU load with its read-source shown, per-core clocks, RAM, battery and SoC temperature, thermal status, real network throughput from `/proc/net/dev`, refresh rate and resolution. Device info now includes product, board, SoC, bootloader, security patch, Treble/VNDK state, ABIs and panel metrics.
- **Display-aware UI.** Padding, type scale and the eight-tab bar follow the device's width, density and font scale. Panels and controls use a consistent 6 dp radius, tab changes crossfade, buttons press-scale, and toasts/bars slide in and out. The Console signal trace is animated.
- **A real shell.** Auditable commands with Shizuku or root, quick-command chips, copy, clear and `.sh` execution.
- **Original instrument-panel artwork.** Every mark, dial, signal trace and calibration strip is drawn from primitives in Compose Canvas. No stock art, no generated patterns.
- **Pure black by default.** AMOLED-friendly surfaces, hairline rules and a paper theme for daylight.
- **Private by construction.** No INTERNET permission, no accounts, no analytics, no billing, no paid tiers, no ads.

---

## Screenshots

<p align="center">
  <img src="docs/screenshots/01-console.png" width="200" alt="Console">
  <img src="docs/screenshots/02-tune.png" width="200" alt="Tuning catalog">
  <img src="docs/screenshots/03-oneui.png" width="200" alt="Samsung / One UI module">
  <img src="docs/screenshots/04-apps.png" width="200" alt="App freezer">
</p>
<p align="center">
  <img src="docs/screenshots/05-monitor.png" width="200" alt="Live monitor">
  <img src="docs/screenshots/06-shell.png" width="200" alt="Privileged shell">
  <img src="docs/screenshots/07-settings.png" width="200" alt="Settings and safety">
  <img src="docs/screenshots/08-onboarding.png" width="200" alt="Onboarding">
</p>
<p align="center">
  <img src="docs/screenshots/09-database.png" width="200" alt="Settings database editor">
  <img src="docs/screenshots/10-brain.png" width="200" alt="Local analysis brain">
  <img src="docs/screenshots/11-games.png" width="200" alt="Game engine">
</p>

<p align="center"><sub>These are real renders of the shipping Compose UI (Roborazzi + Robolectric), not mockups.</sub></p>

---

## Tweak catalog

| Category | Code | Tweaks |
|---|---:|---:|
| Performance | `P` | 107 |
| Display | `D` | 4 |
| Touch | `T` | 3 |
| Network | `N` | 16 |
| Battery | `B` | 24 |
| Privacy | `V` | 12 |
| System | `S` | 16 |
| Samsung / One UI | `A` | 49 |
| Xiaomi / HyperOS | `X` | 37 |
| OPPO / ColorOS / Realme | `C` | 31 |
| OnePlus / OxygenOS | `Q` | 21 |
| Honor / MagicOS | `H` | 29 |
| Infinix / Tecno / Itel | `I` | 24 |
| Vivo / OriginOS | `Y` | 23 |
| Other OEM (Google, Moto, ASUS, Sony, HMD) | `Z` | 26 |
| **Total** | | **422** |

Each OEM module mixes two kinds of entries:

- **Settings tweaks** for keys the ROM actually exposes, such as Samsung game thermal control, One UI motion gestures, Xiaomi telemetry flags and HyperOS background limits.
- **Package tweaks** that disable a known preinstall for user 0: Bixby, Samsung Members, Game Launcher, MIUI Analytics, MSA, Joyose, HeyTap services, Breeno, Honor Mall, Phone Master, Palm Store, Vivo analytics, Google bloat and more.

A package tweak shows **N/A** when the package is not installed or the device is a different OEM. Nothing is guessed, and nothing is force-installed.

---

## Game engine

The **Games** tab works per package, not per shortcut. It reads `cmd game list-configs`, `cmd game list-modes`, `device_config get game_overlay` and `dumpsys game` before writing anything.

- **Default path** uses `cmd game downscale`, `cmd game set --fps` and `cmd game mode`.
- **Alternative path** writes `device_config put game_overlay <pkg> downscale=…,frame_rate=…,rendering=…,angle=…` for ROMs that reject the game service.
- Renderer choices are Native, ANGLE, Vulkan, OpenGL ES, Skia+Vulkan and Skia+GL. The global ANGLE driver override (`angle_gl_driver_selection_pkgs` / `_values`) is updated alongside it.
- Experimental keys such as `touchRate`, `game_refresh_rate`, `upscale`, `scaling` and `skiavkthreaded` are written only for the selected app and are labelled as vendor-specific.
- ROM settings cover device-wide keys such as `game_driver_fps_limit`, `game_default_frame_rate`, `game_refresh_rate` and `touch_latency`.
- Reset runs `cmd game reset`, disables downscale, deletes the `game_overlay` entry and removes the package from the ANGLE list.

If a ROM does not report a config back after a successful command, VANTA says so explicitly instead of showing a fake ON state.

---

## Safety model

VANTA is a settings tool, not a ROM flasher. It never writes to the bootloader, recovery or system partition.

1. **Preflight.** The tweak checks Android version, OEM and RAM before anything runs.
2. **Snapshot.** Original settings values are stored locally, per tweak.
3. **Write and verify.** The value is written, then read back. A rejected write triggers an automatic rollback.
4. **Guard.** Display, density and refresh changes show a countdown overlay. Timeout restores the previous state.
5. **Recovery.** A pending-change record survives process death and reboot. VANTA finishes or reverses it on launch.
6. **Restore Everything.** Re-enables every disabled package and restores every captured original in one action.

High-risk entries are labelled `HIGH` and require explicit acknowledgement. Thermal warnings are real warnings, not decoration.

---

## Settings database and future sight

The **Database** tab runs `settings list system`, `settings list secure` and `settings list global` through the same Shizuku/root shell as the rest of VANTA. It shows every key the device actually stores, including vendor-specific keys the catalog has never seen.

- Verified keys get a curated description derived from AOSP's `Settings.Global`, `Settings.Secure` and `Settings.System` constants and the platform services that read them.
- Unknown keys are labelled **RAW KEY** and get no invented explanation. Keys whose name matches a known topic are labelled **INFERRED**, and the description says explicitly that the inference comes from the name alone.
- An edit writes with `settings put`, reads the value back, and restores the captured original if the write was rejected. `settings delete` works the same way.
- **Snapshot** saves all three tables locally; **Restore** writes the captured values back and deletes keys added since. Up to three snapshots are kept, newest first.

The **Brain** tab computes a score from memory pressure, thermal status, free storage, CPU load, temperature and the risk of active tweaks. Every deduction is listed. It flags opposing tweaks (for example sticky battery saver versus forcing saver off) and ranks opportunities using live telemetry rather than a static list.

**Future sight** is a set of deterministic projections, not a language model. For a tweak or a value edit, VANTA shows the modelled before/after metric, the formula it used and a confidence label: `HIGH` for values the shell verifies, `ESTIMATE`/`LOW` for model constants, and `NONE` where no defensible number exists. Nothing is sent off-device and no result is fabricated to look impressive.

---

## Privacy

- **One network permission, one purpose.** INTERNET is used only by the opt-in update checker: read the latest GitHub Release and download its APK. There is no telemetry endpoint, no crash reporting and no analytics SDK.
- **No accounts, billing, ads or paid tiers.** No referral links, no gated features, no ad IDs.
- Everything else runs on-device through Shizuku or root. Profiles, snapshots and game configs are local JSON.
- Downloaded update APKs are verified against the SHA-256 in the release notes and deleted automatically.

---

## Install

1. Download `VANTA-1.2.0-release.apk` from [Releases](https://github.com/fleurdeur/Vanta/releases).
2. Allow install from unknown sources and install it.
3. Install **Shizuku** from [GitHub](https://github.com/RikkaApps/Shizuku/releases) or the Play Store.
4. Start Shizuku:
   - **Android 11+:** enable Wireless debugging, pair, then start Shizuku.
   - **Rooted devices:** start Shizuku from its own root option.
5. Open VANTA and grant Shizuku access when prompted.
6. Grant the overlay and notification permissions if you want the HUD and guard countdown.

Minimum: Android 10 (API 29). Target: Android 16 (API 36).

---

## Build from source

Requirements: JDK 17+, Android SDK 36, and a device or emulator for normal use.

```bash
git clone https://github.com/fleurdeur/Vanta.git
cd Vanta
./gradlew assembleDebug
```

The debug APK lands in `app/build/outputs/apk/debug/`.

For a signed release build, create a local `keystore.properties` (never committed):

```properties
storeFile=keystore/vanta-release.jks
storePassword=...
keyAlias=vanta
keyPassword=...
```

Then:

```bash
./gradlew assembleRelease
```

`keystore.properties`, `local.properties`, `*.jks` and all build outputs are ignored by git.

### Screenshots

The screenshots in this README are generated from the real Compose tree by JVM tests, with no emulator or adb:

```bash
./gradlew :app:testDebugUnitTest
```

PNGs are written to `app/build/screenshots/`.

---

## FAQ

#### Is VANTA really free?
Yes. There is no paid tier, no subscription, no ad, no donation gate and no feature locked behind an account. The source is MIT-licensed.

#### Do I need root?
No. Shizuku provides an ADB-level shell on-device. Root is optional and uses the same engine.

#### Why does a tweak show N/A?
Either the package is not installed on your device, or the tweak belongs to another OEM family. VANTA does not pretend a missing package exists.

#### Can this brick my phone?
VANTA only changes settings and disables user-0 packages. It does not touch the bootloader, recovery or system partition. `Restore Everything` reverses every change it made. Still, treat high-risk entries with respect and keep a backup.

#### Why do some tweaks do nothing?
OEM ROMs ignore some AOSP keys. VANTA reads the value back after writing; if the ROM rejected it, the change is rolled back and reported instead of being left in a fake "ON" state.

#### Why does VANTA have INTERNET permission now?
Only for the update checker. It fetches `api.github.com/repos/fleurdeur/Vanta/releases/latest` and the APK asset you choose to download. No device data is attached, there is no analytics or crash endpoint, and every other feature works offline.

#### How do updates work?
Settings › Check for update. If a newer release exists, a dialog shows the version and size. Download & Install fetches the APK, verifies its SHA-256 against the release notes, opens Android's installer and removes the file afterwards. The first install may require allowing unknown-app installation for VANTA.

#### Which devices are covered?
Samsung / One UI, Xiaomi / HyperOS, OPPO / ColorOS / Realme, OnePlus / OxygenOS, Honor / MagicOS, Infinix / Tecno / Itel, Vivo / OriginOS, plus generic Google, Motorola, ASUS, Sony and HMD entries. Core tweaks apply to any Android 10+ device that grants Shizuku access.

---

## Contributing

Issues and pull requests are welcome.

- Keep the black-and-white instrument-panel language. No gradients, no stock art, no generic AI imagery.
- New tweaks must include a real settings key or a real package name, a plain-language risk note, and a reversible path.
- Do not add telemetry, network permissions, accounts or paid features.
- Test on a real ROM when you can. If you cannot, say so in the PR.

---

## Legal disclaimer

VANTA is free software provided **as is**, without warranty of any kind. You are responsible for what you change on your own device. The authors are not liable for data loss, instability, thermal damage or warranty issues caused by misuse.

VANTA is not affiliated with Google, Samsung, Xiaomi, OPPO, OnePlus, Honor, Transsion, Vivo, Motorola, ASUS, Sony or HMD. Package names and trademarks belong to their respective owners and are referenced only to identify preinstalled software.

---

## Credits

- [Shizuku](https://github.com/RikkaApps/Shizuku) by Rikka — on-device ADB shell.
- Android, Jetpack Compose and Material 3.
- [Roborazzi](https://github.com/takahirom/roborazzi) and [Robolectric](https://robolectric.org/) — real JVM screenshots without an emulator.
- [SimpMusic](https://github.com/maxrave-dev/simpmusic) — README layout inspiration.
- Built and committed by **fleurdeur**.
