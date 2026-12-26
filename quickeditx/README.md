# QuickEditX

QuickEditX is a dedicated Android INI/TXT editor module inside the VANTA repository. It is a separate application (com.wawan.quickeditx) and does not replace or modify VANTA's existing app module.

## Features in this first integrated build

- Dark, phone-friendly editor UI.
- Open and save text documents through Android Storage Access Framework (SAF).
- Read and write a filesystem path through Shizuku when Android's shell identity has permission.
- INI syntax highlighting for section headers, keys, values and comments.
- Find/replace all, undo and redo.
- Creates a first-save backup beside a Shizuku-edited file as .quickeditx.bak.
- Shizuku connection and permission status.

## Important Android access limitation

Shizuku provides an application with a shell process (commonly UID 2000); it does not grant root. It cannot automatically override Unix file ownership or SELinux policy. If a target file is owned by another app and has mode 0600, Shizuku shell may list its metadata but still receive Permission denied when reading or writing the contents.

QuickEditX reports that access failure instead of changing permissions, taking ownership, or pretending the operation succeeded. Use SAF for documents exposed by a document provider. Some protected Android/data files may remain inaccessible without support from the owning app or a privileged/rooted environment.

## Build

The VANTA repository includes the Gradle wrapper. Build QuickEditX from the repository root:

    ./gradlew :quickeditx:assembleDebug

APK output:

    quickeditx/build/outputs/apk/debug/quickeditx-debug.apk

The GitHub Actions workflow .github/workflows/quickeditx-apk.yml builds and uploads this APK as the QuickEditX-debug-APK artifact on pushes affecting the module, or by manual workflow dispatch.

## Package

- Application ID: com.wawan.quickeditx
- Minimum Android: 8.0 (API 26)
- Target SDK: 35
- Java/Kotlin target: 17
