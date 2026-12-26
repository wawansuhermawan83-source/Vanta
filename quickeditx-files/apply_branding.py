#!/usr/bin/env python3
"""Apply the QuickEditX Files branding to the pinned Material Files source.

Upstream: zhanghai/MaterialFiles tag v1.7.5
Pinned commit: 7254ab32c3a84f53f3569f9845bbb8e4b0b16f56
License: GPL-3.0-or-later. Original copyright notices are preserved.
"""
from pathlib import Path
import sys

if len(sys.argv) != 2:
    raise SystemExit("Usage: apply_branding.py <material-files-source-root>")

root = Path(sys.argv[1]).resolve()
gradle = root / "app/build.gradle"
strings = root / "app/src/main/res/values/strings.xml"

if not gradle.is_file() or not strings.is_file():
    raise SystemExit("Material Files source tree is incomplete; app/build.gradle or strings.xml missing.")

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

# Keep all original source/package names, copyright notices, Shizuku API constants,
# provider authorities, and service components. Provider authorities are generated
# from applicationId in the upstream manifest/build configuration.
gradle.write_text(g, encoding="utf-8")
strings.write_text(s, encoding="utf-8")

print("QuickEditX Files branding applied.")
print("Application ID: com.wawan.quickeditx.files")
print("Display name: QuickEditX Files")
print("Upstream Shizuku backend: preserved")
