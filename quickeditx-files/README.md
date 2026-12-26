# QuickEditX Files

A VANTA-branded build of **Material Files 1.7.5**, with the upstream Shizuku filesystem backend.

## Why this project exists

The 64 KB `com.marc.files` app supplied for investigation is only a shortcut to the device's hidden built-in file manager. It does not implement its own file operations or expose a reusable Shizuku filesystem API.

Material Files is a full open-source file manager. Version 1.7.5 added Shizuku support. Its source includes a Shizuku UserService launcher and a remote Linux filesystem provider that routes directory listing, file reads/writes, copy, move, rename, delete, and file metadata operations through the Shizuku service.

## Upstream and license

- Upstream: https://github.com/zhanghai/MaterialFiles
- Upstream tag: `v1.7.5`
- Pinned upstream commit: `7254ab32c3a84f53f3569f9845bbb8e4b0b16f56`
- Upstream license: GNU GPL version 3 or later (`LICENSE` in the upstream source)
- Original copyright and attribution notices are preserved.
- This fork changes the displayed application name, application ID, version code and version name, and preconfigures the upstream Root access mode to ALWAYS so filesystem operations use the Shizuku backend when available. Existing 1.0.0 installs are migrated to this mode on upgrade.
- QuickEditX Files is an unofficial fork and is not endorsed by the upstream author.

Because this is a GPL-3.0-or-later derivative build, the corresponding upstream source, this branding patch, and the GPL license are made available here.

## Build

GitHub Actions workflow: `.github/workflows/build-quickeditx-files.yml`

The workflow checks out the pinned upstream source, applies `apply_branding.py`, builds the debug APK with the upstream Gradle project, and uploads the APK with the upstream GPL license and build provenance.

Application ID: `com.wawan.quickeditx.files`

## Use with Work Bridge 17 / Shizuku

1. Start Work Bridge 17 using Wireless Debugging.
2. Install QuickEditX Files and open it.
3. Open Settings and Root access mode is preconfigured to **Root access only**. The app automatically chooses Shizuku when Work Bridge 17 is running and authorized; it falls back to the root backend only if root is actually available.
4. Browse to Internal storage → Android → data → `com.tencent.igfit`.
5. When Shizuku asks for access, authorize QuickEditX Files.
6. Test file listing, opening, copy, move, rename, and text editing using a harmless test file first.

The app uses the Shizuku shell UserService (normally UID 2000). It does not become root and cannot bypass a file's owner/mode or SELinux policy. A file with mode `0600` owned by PUBG may still be unreadable to shell. For that case, first confirm whether directory-level rename/replacement is permitted, retain the original as a backup, and only replace it with a complete, verified configuration. Close PUBG before replacing its config.

## Important

- Do not delete or overwrite PUBG's config until a backup exists.
- If the app reports `EACCES` for a specific file, that is an OS-level denial, not a Shizuku connection problem.
- All file actions remain subject to Android's actual filesystem and SELinux permissions.
