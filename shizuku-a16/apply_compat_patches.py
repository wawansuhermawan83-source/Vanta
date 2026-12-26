#!/usr/bin/env python3
"""Apply reviewed Samsung/Android 17 Shizuku client-handshake fixes.

This script patches the pinned upstream snapshot after it is mirrored into
work-shizuku-17. Each replacement is guarded so an upstream source change
fails loudly instead of silently producing a partially patched APK.
"""
from pathlib import Path
import sys

if len(sys.argv) != 2:
    raise SystemExit("Usage: apply_compat_patches.py <shizuku-source-root>")

root = Path(sys.argv[1]).resolve()

def replace_once(relative_path: str, old: str, new: str) -> None:
    path = root / relative_path
    if not path.is_file():
        raise SystemExit(f"Required source file missing: {relative_path}")
    source = path.read_text(encoding="utf-8")
    count = source.count(old)
    if count != 1:
        raise SystemExit(
            f"Patch precondition failed for {relative_path}: expected 1 match, got {count}"
        )
    path.write_text(source.replace(old, new, 1), encoding="utf-8")
    print(f"Patched {relative_path}")

# 1. Reuse an existing client record for the same UID when Samsung launches
# a secondary process with a different PID. Shizuku permissions are UID-scoped.
replace_once(
    "api/server-shared/src/main/java/rikka/shizuku/server/ClientManager.java",
    """        for (ClientRecord clientRecord : clientRecords) {
            if (clientRecord.pid == pid && clientRecord.uid == uid) {
                return clientRecord;
            }
        }
        return null;
""",
    """        for (ClientRecord clientRecord : clientRecords) {
            if (clientRecord.pid == pid && clientRecord.uid == uid) {
                return clientRecord;
            }
        }
        // Samsung One UI may create transient TileService/worker processes
        // under the same app UID. Reuse the UID-scoped authorization record.
        for (ClientRecord clientRecord : clientRecords) {
            if (clientRecord.uid == uid) {
                return clientRecord;
            }
        }
        return null;
"""
)

# 2. Avoid crashing checkSelfPermission when it is called before attachApplication
# has registered a PID. Also avoid throwing from rationale queries during startup.
replace_once(
    "api/server-shared/src/main/java/rikka/shizuku/server/Service.java",
    """        return clientManager.requireClient(callingUid, callingPid).allowed;
""",
    """        ClientRecord clientRecord = clientManager.findClient(callingUid, callingPid);
        if (clientRecord != null) {
            return clientRecord.allowed;
        }

        ConfigPackageEntry entry = configManager.find(callingUid);
        return entry != null && entry.isAllowed();
"""
)
replace_once(
    "api/server-shared/src/main/java/rikka/shizuku/server/Service.java",
    """        clientManager.requireClient(callingUid, callingPid);

        ConfigPackageEntry entry = configManager.find(callingUid);
""",
    """        // This query can happen before the client's attachApplication handshake.
        // It is read-only and should not throw merely because no PID record exists.
        ConfigPackageEntry entry = configManager.find(callingUid);
"""
)

# 3. Preserve the API v13 flags word in transactRemote if the first transaction
# arrives before a ClientRecord has been attached.
replace_once(
    "api/server-shared/src/main/java/rikka/shizuku/server/Service.java",
    """        if (clientRecord != null && clientRecord.apiVersion >= 13) {
            targetFlags = data.readInt();
        } else {
            targetFlags = flags;
        }
""",
    """        boolean isApi13 = (clientRecord != null && clientRecord.apiVersion >= 13)
                || (clientRecord == null && flags == 0 && data.dataAvail() >= 4);

        if (isApi13) {
            targetFlags = data.readInt();
        } else {
            targetFlags = flags;
        }
"""
)

# 4. Reuse/initialize ClientRecord correctly and recover the live Android
# permission grant if the persisted config cache has not caught up yet.
replace_once(
    "server/src/main/java/rikka/shizuku/server/ShizukuService.java",
    """        if (clientManager.findClient(callingUid, callingPid) == null) {
            synchronized (this) {
                clientRecord = clientManager.addClient(callingUid, callingPid, application, requestPackageName, apiVersion);
            }
            if (clientRecord == null) {
                LOGGER.w("Add client failed");
                return;
            }
        }
""",
    """        clientRecord = clientManager.findClient(callingUid, callingPid);
        if (clientRecord == null) {
            synchronized (this) {
                clientRecord = clientManager.addClient(callingUid, callingPid, application, requestPackageName, apiVersion);
            }
            if (clientRecord == null) {
                LOGGER.w("Add client failed");
                return;
            }
        }
"""
)
replace_once(
    "server/src/main/java/rikka/shizuku/server/ShizukuService.java",
    """        if (!isManager) {
            reply.putBoolean(BIND_APPLICATION_PERMISSION_GRANTED, Objects.requireNonNull(clientRecord).allowed);
            reply.putBoolean(BIND_APPLICATION_SHOULD_SHOW_REQUEST_PERMISSION_RATIONALE, false);
        } else {
""",
    """        if (!isManager) {
            if (clientRecord == null) {
                LOGGER.w("No client record available for %s uid=%d pid=%d", requestPackageName, callingUid, callingPid);
                return;
            }
            if (!clientRecord.allowed) {
                boolean osPermissionGranted = checkCallingPermission() == PackageManager.PERMISSION_GRANTED;
                boolean configPermissionGranted =
                        (getFlagsForUidInternal(callingUid, ConfigManager.MASK_PERMISSION, true)
                                & ConfigManager.FLAG_ALLOWED) == ConfigManager.FLAG_ALLOWED;
                if (osPermissionGranted || configPermissionGranted) {
                    clientRecord.allowed = true;
                }
            }
            reply.putBoolean(BIND_APPLICATION_PERMISSION_GRANTED, clientRecord.allowed);
            reply.putBoolean(BIND_APPLICATION_SHOULD_SHOW_REQUEST_PERMISSION_RATIONALE, false);
        } else {
"""
)
replace_once(
    "server/src/main/java/rikka/shizuku/server/ShizukuService.java",
    """    @Override
    public boolean checkCallerPermission(String func, int callingUid, int callingPid, @Nullable ClientRecord clientRecord) {
        if (UserHandleCompat.getAppId(callingUid) == managerAppId) {
            return true;
        }
        if (clientRecord == null && checkCallingPermission() == PackageManager.PERMISSION_GRANTED) {
            return true;
        }
        return false;
    }
""",
    """    @Override
    public boolean checkCallerPermission(String func, int callingUid, int callingPid, @Nullable ClientRecord clientRecord) {
        if (UserHandleCompat.getAppId(callingUid) == managerAppId) {
            return true;
        }
        if (clientRecord != null) {
            if (clientRecord.allowed) {
                return true;
            }
            boolean osPermissionGranted = checkCallingPermission() == PackageManager.PERMISSION_GRANTED;
            boolean configPermissionGranted =
                    (getFlagsForUidInternal(callingUid, ConfigManager.MASK_PERMISSION, true)
                            & ConfigManager.FLAG_ALLOWED) == ConfigManager.FLAG_ALLOWED;
            if (osPermissionGranted || configPermissionGranted) {
                clientRecord.allowed = true;
                return true;
            }
            return false;
        }
        return checkCallingPermission() == PackageManager.PERMISSION_GRANTED;
    }
"""
)

# 5. Do not delete saved authorizations solely because a transient package
# lookup returned an empty list. The package may be temporarily hidden/throttled.
replace_once(
    "server/src/main/java/rikka/shizuku/server/ShizukuConfigManager.java",
    """            List<String> packages = PackageManagerApis.getPackagesForUidNoThrow(entry.uid);
            if (packages.isEmpty()) {
                LOGGER.i("remove config for uid %d since it has gone", entry.uid);
                config.packages.remove(entry);
                changed = true;
                continue;
            }
""",
    """            List<String> packages = PackageManagerApis.getPackagesForUidNoThrow(entry.uid);
            if (packages == null || packages.isEmpty()) {
                LOGGER.w("Package lookup returned no packages for uid %d; preserving saved authorization", entry.uid);
                continue;
            }
"""
)

# Record exactly which compatibility changes were applied.
readme = root / "README.md"
if readme.is_file():
    text = readme.read_text(encoding="utf-8")
    marker = "## Samsung / Android 17 client compatibility fixes"
    if marker not in text:
        text += """

## Samsung / Android 17 client compatibility fixes

This fork includes guarded compatibility fixes for:
- UID-scoped client record lookup across short-lived secondary processes.
- Safe permission/rationale queries before the attach handshake completes.
- API v13 transactRemote parcel alignment when a client record is not yet present.
- Live Android permission/config fallback when attaching a client.
- Preserving authorization entries during transient empty package lookups.

These changes address Shizuku client discovery/authorization and Binder handshake stability. They do not raise the shell UID, bypass SELinux, or grant cross-app private-file ownership.
"""
        readme.write_text(text, encoding="utf-8")

print("All Work Bridge Samsung/Android 17 compatibility patches applied.")
