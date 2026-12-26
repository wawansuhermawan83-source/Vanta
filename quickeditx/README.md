# QuickEditX 1.0.7

Professional INI/TXT editor in the VANTA repository, with Shizuku UserService integration.

## Access methods

- SAF for documents whose content provider grants access.
- Open with / Share for content:// and file:// links from file managers.
- Shizuku UserService for raw filesystem paths that the shell UID can access.
- Folder permission probe for the PUBG config directory. It creates, writes, renames, reads back, and deletes a temporary probe file; it does not open or alter UserCustom.ini.
- Confirmed, reversible replacement for the exact PUBG UserCustom.ini path. If the existing 0600 file cannot be read but the parent directory allows entry changes, QuickEditX can rename the intact original to a hidden timestamped backup and install editor text as a new 0660 file with the directory's inherited group. The app verifies the new contents and exposes a Restore original action.
- INI syntax highlighting, Find/Replace, Undo and Redo.
- SAF write backups and read-back verification.

## PUBG locked-file workflow

1. Close PUBG completely before testing or replacing its config.
2. Open QuickEditX 1.0.7 and keep Shizuku / QuickEditX UserService connected.
3. Keep the path set to:
   `/storage/emulated/0/Android/data/com.tencent.igfit/files/UE4Game/ShadowTrackerExtra/ShadowTrackerExtra/Saved/Config/Android/UserCustom.ini`
4. Tap **Test folder**. This is non-destructive. It reports the shell UID/GIDs, target directory owner/group/mode, and the temporary file's synthesized owner/group/mode, and whether the shell process can create/write/rename/delete a temporary file in that exact directory.
5. If the test reports PASS, paste or write the complete INI content into the editor.
6. Tap **Replace locked file** and confirm. The existing unreadable file is preserved intact under a hidden `.quickeditx-original-*.bak` name before the new file is installed. The replacement gets mode 0660 and must inherit both the same owner UID and group GID as the config directory; otherwise QuickEditX refuses the replacement.
7. The app reads the new file back and verifies it. QuickEditX shows **Restore original PUBG config** while the backup exists.

If the probe fails, replacement is refused and the original remains untouched. If the OS denies directory rename, chmod, or file creation, this method cannot work on that device/firmware. It does not elevate UID, bypass SELinux, or grant root. It uses only the directory permissions already effective for Shizuku's shell process.

Important: replacing the locked file does not recover the original file's text. It preserves the original as a restorable file by rename. Provide the full new config content before replacing. Keep PUBG closed during the operation.

## SAF restrictions

Android 11 and later block ACTION_OPEN_DOCUMENT and ACTION_OPEN_DOCUMENT_TREE selection of files/directories under Android/data and Android/obb. SAF does not bypass this. An external file manager must provide a usable document URI and the necessary read/write grant.

## Build

From VANTA root:

    ./gradlew :quickeditx:assembleDebug

APK:

    quickeditx/build/outputs/apk/debug/quickeditx-debug.apk

Workflow: `.github/workflows/quickeditx-apk.yml`

## Package

- Application ID: `com.wawan.quickeditx`
- Version: `1.0.7`
- Minimum Android: 8.0 (API 26)
- Target SDK: 35
- Java/Kotlin target: 17
