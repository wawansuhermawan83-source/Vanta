# Work Shizuku 17

A rebranded, personal compatibility fork based on the upstream Shizuku source and the Android 17 compatibility work in PR #2721.

## Provenance and licenses

- Upstream source: https://github.com/RikkaApps/Shizuku
- Android 17 compatibility source snapshot: https://github.com/BlueDragon4251/Shizuku/commit/13d96cfd4ec7e07c62c2a6fd27d261c52e0f4198
- Android 17 compatibility PR: https://github.com/RikkaApps/Shizuku/pull/2721
- The upstream Apache-2.0 LICENSE and source copyright headers are retained.
- The vendored `api/` directory is from RikkaApps/Shizuku-API commit `a27f6e4151ba7b39965ca47edb2bf0aeed7102e5`; its MIT LICENSE is retained at `api/LICENSE`.
- Upstream launcher icon artwork is excluded and replaced with an original Work Bridge icon.
- The app display name is changed, but the upstream application ID and Shizuku permission namespace are intentionally preserved for compatibility with standard Shizuku API clients. This fork is not an official RikkaApps release.

## Build

From this directory:

```bash
./gradlew :manager:assembleDebug :manager:assembleRelease
```

GitHub Actions in the parent VANTA repository builds the APKs from this branch.

## Android UID and file-access limits

Wireless-debugging Shizuku runs its service as Android shell (UID 2000), not root. UID 600 is not a standard privileged Android identity and changing a numeric UID in source does not grant the kernel credentials or capabilities to assume it. Android's process UID is assigned by the system; switching identities requires privilege such as root/CAP_SETUID.

A file owned by PUBG's app UID and mode 0600 remains inaccessible to shell. This fork focuses on Android 17 API compatibility and service reliability; it does not and cannot turn a non-root ADB process into the owner of another app's private files. The official Shizuku application ID and permission namespace are retained so standard Shizuku API clients can discover and authorize this manager. It cannot be installed alongside another Shizuku manager using the same application ID; uninstall the other manager before installing this build.

## Device target

Initial validation target: Samsung Galaxy A16 4G (SM-A165F), Android 17 / One UI 9. A successful CI build is not a substitute for an on-device test.


## Samsung / Android 17 client compatibility fixes

This fork includes guarded compatibility fixes for:
- UID-scoped client record lookup across short-lived secondary processes.
- Safe permission/rationale queries before the attach handshake completes.
- API v13 transactRemote parcel alignment when a client record is not yet present.
- Live Android permission/config fallback when attaching a client.
- Preserving authorization entries during transient empty package lookups.

These changes address Shizuku client discovery/authorization and Binder handshake stability. They do not raise the shell UID, bypass SELinux, or grant cross-app private-file ownership.
