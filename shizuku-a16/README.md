# A16 Bridge — Android 17 compatibility build for Shizuku

This folder contains the reproducible build definition for a **personal test build** of Shizuku with the Android 17 package/user-enumeration fix.

## Why this build exists

Android 17 / API 37 changed the hidden method descriptor for:

`IPackageManager.getInstalledPackages(long, int)`

The return type changed from `ParceledListSlice` to `PackageInfoList`. Shizuku 13.6.0 uses a dependency compiled against the previous return type. The resulting `NoSuchMethodError` was swallowed by a no-throw wrapper, so the manager could display **0 authorized applications** even though previously authorized apps and Binder delivery could still work in some cases.

Android 16/17 also changed the hidden `IUserManager.getUsers` signature. The selected patch handles both changes.

## Source and pinned revision

- Upstream project: https://github.com/RikkaApps/Shizuku
- Fix PR: https://github.com/RikkaApps/Shizuku/pull/2721
- Source fork: https://github.com/BlueDragon4251/Shizuku
- Pinned source commit: `13d96cfd4ec7e07c62c2a6fd27d261c52e0f4198`
- The PR author reports passing reflection regression tests and :manager:assemble on CI. The PR description also reports a Samsung One UI 9 device test where the authorized application list reappeared. This is third-party reported testing, not a test on this Galaxy A16.

The workflow checks out that exact commit with recursive submodules, runs its regression test, then builds Debug and Release APKs. Pinning avoids silently pulling later, unreviewed source changes.

## Build

Run the GitHub Actions workflow named **Build A16 Bridge (Shizuku Android 17 fix)** manually from the Vanta repository. Download the `A16-Bridge-Android17` artifact and inspect its SHA-256 in the workflow log.

## Install warning

This is a personal test build. It uses Shizuku's existing package ID and protocol so existing Shizuku-compatible applications can continue using it. It is signed with the GitHub runner's debug key, not the official Shizuku release key. Android normally will not install it as an update over the official signed app. To test it, you may need to uninstall the official Shizuku app first; that removes the manager app's local settings and requires setting up Wireless debugging again. Do not uninstall the official app until the test APK has successfully built and you are ready to switch.

The build is not published to an app store. Review the upstream README and license before redistributing any build.

## Scope and limits

This targets the Android 17 app-list / user-enumeration problem. It does **not** grant root, bypass SELinux, or change Android's file ownership rules. It cannot make another app's private mode-0600 file readable by shell. It also does not independently patch hidden-API calls made by third-party apps such as App Ops; those apps may need their own Android 17 compatibility updates.
