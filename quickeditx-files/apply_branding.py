#!/usr/bin/env python3
"""Create the QuickEditX Files FOSS variant from pinned Material Files source.

Upstream: zhanghai/MaterialFiles tag v1.7.5
Pinned commit: 7254ab32c3a84f53f3569f9845bbb8e4b0b16f56
License: GPL-3.0-or-later. Original copyright notices are preserved.

This applies the upstream NONFREE conditional convention as a FOSS build:
all //#ifdef NONFREE ... //#endif blocks are omitted, and the nonfree Firebase
initializer source directory is excluded. Shizuku code is not inside these blocks.
"""
from pathlib import Path
import shutil
import sys

if len(sys.argv) != 2:
    raise SystemExit("Usage: apply_branding.py <material-files-source-root>")

root = Path(sys.argv[1]).resolve()
gradle = root / "app/build.gradle"
strings = root / "app/src/main/res/values/strings.xml"

if not gradle.is_file() or not strings.is_file():
    raise SystemExit("Material Files source tree is incomplete; app/build.gradle or strings.xml missing.")

# Apply the upstream NONFREE conditional convention before building the FOSS APK.
text_extensions = {".gradle", ".kt", ".java", ".xml", ".pro", ".properties"}
processed = 0
for path in root.joinpath("app").rglob("*"):
    if not path.is_file() or path.suffix not in text_extensions:
        continue
    try:
        source = path.read_text(encoding="utf-8")
    except UnicodeDecodeError:
        continue
    output = []
    in_nonfree = False
    for line in source.splitlines(keepends=True):
        marker = line.strip()
        if marker == "//#ifdef NONFREE":
            if in_nonfree:
                raise SystemExit(f"Nested NONFREE block in {path}")
            in_nonfree = True
            continue
        if marker == "//#endif" and in_nonfree:
            in_nonfree = False
            continue
        if not in_nonfree:
            output.append(line)
    if in_nonfree:
        raise SystemExit(f"Unclosed NONFREE block in {path}")
    updated = "".join(output)
    if updated != source:
        path.write_text(updated, encoding="utf-8")
        processed += 1

# Remove the Firebase-only initializer, which is no longer referenced in FOSS.
nonfree_dir = root / "app/src/main/java/me/zhanghai/android/files/nonfree"
if nonfree_dir.exists():
    shutil.rmtree(nonfree_dir)

g = gradle.read_text(encoding="utf-8")
s = strings.read_text(encoding="utf-8")

replacements = [
    ("applicationId 'me.zhanghai.android.files'", "applicationId 'com.wawan.quickeditx.files'"),
    ("versionCode 40", "versionCode 2"),
    ("versionName '1.7.5'", "versionName '1.0.1'"),
]
for old, new in replacements:
    count = g.count(old)
    if count != 1:
        raise SystemExit(f"Expected exactly one Gradle marker {old!r}, got {count}.")
    g = g.replace(old, new, 1)

# Force elevated filesystem operations by default. Material Files' RootFileService
# selects Shizuku when its binder is available, otherwise the root backend.
prefs = root / "app/src/main/res/values/donottranslate_prefs.xml"
prefs_text = prefs.read_text(encoding="utf-8")
old_default = '<string name="pref_default_value_root_strategy">1</string>'
new_default = '<string name="pref_default_value_root_strategy">2</string>'
if prefs_text.count(old_default) != 1:
    raise SystemExit("Expected exactly one default RootStrategy value of AUTOMATIC (1).")
prefs.write_text(prefs_text.replace(old_default, new_default, 1), encoding="utf-8")

# Existing 1.0.0 installs have a stored preference, so change it once during the
# 1.0.1 upgrade as well as changing the fresh-install default above.
upgrader = root / "app/src/main/java/me/zhanghai/android/files/app/AppUpgrader.kt"
upgrader_text = upgrader.read_text(encoding="utf-8")
import_anchor = "import me.zhanghai.android.files.BuildConfig"
if upgrader_text.count(import_anchor) != 1:
    raise SystemExit("AppUpgrader BuildConfig import marker not found exactly once.")
upgrader_text = upgrader_text.replace(
    import_anchor,
    import_anchor + "\\nimport me.zhanghai.android.files.R",
    1
)
upgrader_anchor = "private const val VERSION_CODE_LATEST = BuildConfig.VERSION_CODE"
if upgrader_text.count(upgrader_anchor) != 1:
    raise SystemExit("AppUpgrader version marker not found exactly once.")
upgrader_text = upgrader_text.replace(
    upgrader_anchor,
    upgrader_anchor + "\nprivate const val VERSION_CODE_QUICKEDITX_FILES_1_0_1 = 2",
    1
)
upgrade_anchor = "    // Continue with new `if`s on lastVersionCode instead of `else if`."
if upgrader_text.count(upgrade_anchor) != 1:
    raise SystemExit("AppUpgrader migration insertion point not found exactly once.")
migration = """    if (lastVersionCode < VERSION_CODE_QUICKEDITX_FILES_1_0_1) {
        val key = application.getString(R.string.pref_key_root_strategy)
        defaultSharedPreferences.edit { putString(key, "2") }
    }
"""
upgrader_text = upgrader_text.replace(upgrade_anchor, migration + upgrade_anchor, 1)
upgrader.write_text(upgrader_text, encoding="utf-8")

old_app = '<string name="app_name">Material Files</string>'
new_app = '<string name="app_name">QuickEditX Files</string>'
if s.count(old_app) != 1:
    raise SystemExit("Expected upstream app_name marker not found exactly once.")
s = s.replace(old_app, new_app, 1)

# Keep upstream namespaces, Shizuku API constants, ShizukuProvider authority
# placeholders, filesystem engine, and all original copyright headers intact.
gradle.write_text(g, encoding="utf-8")
strings.write_text(s, encoding="utf-8")

if "com.google.gms.google-services" in g or "com.google.firebase.crashlytics" in g:
    raise SystemExit("A NONFREE Google/Firebase plugin remains in the FOSS Gradle file.")
if "FirebaseInitializer" in (root / "app/src/main/java/me/zhanghai/android/files/app/AppInitializers.kt").read_text(encoding="utf-8"):
    raise SystemExit("Firebase initializer reference remains after NONFREE preprocessing.")

print(f"FOSS preprocessing completed for {processed} source/build files.")
print("Application ID: com.wawan.quickeditx.files")
print("Display name: QuickEditX Files")
print("Shizuku backend: preserved")
print("Default file access mode: ALWAYS (Shizuku when available)")
print("Existing 1.0.0 installs: migrated to ALWAYS mode")
