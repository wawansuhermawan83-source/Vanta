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
    ("versionCode 40", "versionCode 1"),
    ("versionName '1.7.5'", "versionName '1.0.0'"),
]
for old, new in replacements:
    count = g.count(old)
    if count != 1:
        raise SystemExit(f"Expected exactly one Gradle marker {old!r}, got {count}.")
    g = g.replace(old, new, 1)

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
