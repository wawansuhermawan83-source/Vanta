# QuickEditX 1.0.3

QuickEditX is an Android INI/TXT editor in the VANTA repository.

## Document workflows

- **Android Storage Access Framework (SAF):** open an existing document URI and save it back through the same provider when it grants write access.
- **Open with / Share:** accept document URIs from file managers through ACTION_VIEW, ACTION_EDIT, ACTION_SEND, and ACTION_SEND_MULTIPLE.
- **Save copy / Export:** create a separate text document using Android's Create Document picker.
- **Shizuku UserService:** raw filesystem paths are read or written only when Android actually grants the shell identity access.
- INI highlighting, Find/Replace, Undo and Redo.
- SAF overwrites create a private safety copy inside QuickEditX before writing and verify the result by reading it back.
- Exported copies are also read back and verified before QuickEditX reports success.

## Important Android restriction

The Android system document picker generally blocks direct selection of files and folders inside `Android/data` and `Android/obb`. SAF does not bypass those restrictions.

A PUBG config can be opened by QuickEditX through SAF only when a file manager or document provider that already has legitimate access shares a `content://` URI and grants the required access:
1. In the file manager, choose **Share** or **Open with** for `UserCustom.ini`.
2. Select QuickEditX. The sender must grant QuickEditX read access.
3. Edit the file. Press **Save** only if the provider URI has write access.
4. If the URI is read-only, use **Save copy / Export** to create an editable copy in Documents or Download. The file manager must separately support copying that edited file back into PUBG's folder.

If the file manager cannot read or share the source file, QuickEditX cannot obtain access from the path alone.

Shizuku runs as Android shell, not root. It cannot override another app's file owner, mode 0600, or SELinux policy. QuickEditX does not change ownership, UID, or permissions.

## Build

From VANTA root:

    ./gradlew :quickeditx:assembleDebug

APK:

    quickeditx/build/outputs/apk/debug/quickeditx-debug.apk

Workflow: `.github/workflows/quickeditx-apk.yml`

## Package

- Application ID: `com.wawan.quickeditx`
- Version: `1.0.3`
- Minimum Android: 8.0 (API 26)
- Target SDK: 35
- Java/Kotlin target: 17
