# QuickEditX

QuickEditX is a dedicated Android INI/TXT editor module inside the VANTA repository. It is a separate application (com.wawan.quickeditx) and does not replace the VANTA app.

## Features

- Dark, phone-friendly editor UI.
- Open and save text documents through Android Storage Access Framework (SAF).
- Shizuku permission and connection status.
- Official Shizuku UserService implementation using AIDL; no reflection against Shizuku internals.
- Read and write filesystem paths through UserService when the shell identity has permission.
- INI syntax highlighting for sections, keys, values and comments.
- Find/replace all, undo and redo.
- Creates a first-save backup beside a Shizuku-edited file as .quickeditx.bak.
- Text file size limit: 4 MiB.

## Android access limitation

Shizuku UserService runs with the server identity (normally shell UID 2000 when Shizuku was started by Wireless debugging); it does not grant root. It cannot override Unix file ownership or SELinux policy. A file owned by another app with mode 0600 may be listed but still be unreadable and unwritable by shell.

QuickEditX reports the denied operation instead of changing permissions, taking ownership, or claiming success. Use SAF for files exposed by Android document providers. Some protected Android/data files may remain inaccessible without cooperation from the owning app or a privileged/rooted environment.

## Build

From the VANTA repository root:

    ./gradlew :quickeditx:assembleDebug

APK output:

    quickeditx/build/outputs/apk/debug/quickeditx-debug.apk

GitHub Actions workflow: .github/workflows/quickeditx-apk.yml. It builds and uploads the debug APK artifact on relevant pushes or manual workflow dispatch.

## Package

- Application ID: com.wawan.quickeditx
- Minimum Android: 8.0 (API 26)
- Target SDK: 35
- Java/Kotlin target: 17
