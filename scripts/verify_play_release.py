#!/usr/bin/env python3
"""Fail-closed Google Play release checks for SoundSticker Pro."""
from __future__ import annotations

import argparse
import re
import shutil
import subprocess
import sys
import tempfile
import zipfile
import xml.etree.ElementTree as ET
from pathlib import Path

ANDROID = "{http://schemas.android.com/apk/res/android}"
EXPECTED_APP_ID = "com.stickerpro"
REQUIRED_TARGET = 37
MAX_VERSION_CODE = 2_100_000_000


def fail(message: str) -> None:
    print(f"PLAY RELEASE CHECK FAILED: {message}", file=sys.stderr)
    raise SystemExit(1)


def require(condition: bool, message: str) -> None:
    if not condition:
        fail(message)


def gradle_value(text: str, key: str, pattern: str) -> str:
    match = re.search(pattern, text, re.MULTILINE)
    require(match is not None, f"Could not read {key} from build.gradle.")
    return match.group(1)


def verify_source() -> dict[str, object]:
    gradle = Path("build.gradle").read_text(encoding="utf-8")
    manifest_path = Path("src/main/AndroidManifest.xml")
    require(manifest_path.is_file(), "AndroidManifest.xml is missing.")
    root = ET.parse(manifest_path).getroot()

    app_id = gradle_value(gradle, "applicationId", r"^\s*applicationId\s+['\"]([^'\"]+)['\"]")
    compile_sdk = int(gradle_value(gradle, "compileSdk", r"^\s*compileSdk\s+(?:\{\s*version\s*=\s*release\()?\s*(\d+)"))
    target_sdk = int(gradle_value(gradle, "targetSdk", r"^\s*targetSdk\s+(\d+)"))
    min_sdk = int(gradle_value(gradle, "minSdk", r"^\s*minSdk\s+(\d+)"))
    version_code = int(gradle_value(gradle, "versionCode", r"^\s*versionCode\s+(\d+)"))
    version_name = gradle_value(gradle, "versionName", r"^\s*versionName\s+['\"]([^'\"]+)['\"]")

    require(app_id == EXPECTED_APP_ID, f"applicationId changed: expected {EXPECTED_APP_ID}, found {app_id}.")
    require(compile_sdk >= REQUIRED_TARGET, f"compileSdk {compile_sdk} is below required API {REQUIRED_TARGET}.")
    require(target_sdk >= REQUIRED_TARGET, f"targetSdk {target_sdk} is below the project's required API {REQUIRED_TARGET}.")
    require(min_sdk >= 1, f"Invalid minSdk {min_sdk}.")
    require(0 < version_code <= MAX_VERSION_CODE, f"versionCode {version_code} is outside the Google Play supported range.")

    permissions = {
        node.get(ANDROID + "name", "")
        for node in root.findall("uses-permission")
    }
    allowed_permissions = {
        "android.permission.INTERNET",
        "android.permission.RECORD_AUDIO",
    }
    unexpected = sorted(permissions - allowed_permissions)
    missing = sorted(allowed_permissions - permissions)
    require(not unexpected, "Unexpected manifest permissions require review: " + ", ".join(unexpected))
    require(not missing, "Expected app permissions missing from manifest: " + ", ".join(missing))

    app = root.find("application")
    require(app is not None, "Manifest application element is missing.")
    require(app.get(ANDROID + "allowBackup") == "false", "allowBackup must remain false.")
    require(app.get(ANDROID + "usesCleartextTraffic") == "false", "Cleartext traffic must remain disabled.")
    require(bool(app.get(ANDROID + "icon")), "Application launcher icon is not declared.")
    require(app.get(ANDROID + "debuggable") != "true", "Release manifest must not be debuggable.")

    activities = app.findall("activity")
    launcher_ok = any(
        activity.get(ANDROID + "exported") == "true"
        and any(
            action.get(ANDROID + "name") == "android.intent.action.MAIN"
            and any(category.get(ANDROID + "name") == "android.intent.category.LAUNCHER"
                    for category in filt.findall("category"))
            for filt in activity.findall("intent-filter")
            for action in filt.findall("action")
        )
        for activity in activities
    )
    require(launcher_ok, "Exported MAIN/LAUNCHER activity is not declared correctly.")

    providers = app.findall("provider")
    sticker_provider_ok = any(
        provider.get(ANDROID + "exported") == "true"
        and provider.get(ANDROID + "readPermission") == "com.whatsapp.sticker.READ"
        and provider.get(ANDROID + "authorities") == "${applicationId}.packs"
        for provider in providers
    )
    require(sticker_provider_ok, "WhatsApp sticker provider export/read-permission contract changed.")

    privacy = Path("PRIVACY_POLICY.md")
    require(privacy.is_file() and privacy.stat().st_size > 100, "App-specific privacy policy file is missing or unexpectedly small.")

    policy = privacy.read_text(encoding="utf-8")
    require(app_id in policy and "Sound Sticker Pro" in policy,
            "Privacy policy must identify the current app name and package.")
    public_policy = Path("docs/index.md")
    require(public_policy.is_file(), "Public privacy policy source missing.")
    public_text = public_policy.read_text(encoding="utf-8")
    require(public_text.startswith("---\n") and public_text.split("---\n", 2)[-1].strip() == policy.strip(),
            "Public privacy policy and repository policy differ.")

    print(f"Source metadata OK: {app_id}; minSdk={min_sdk}; compileSdk={compile_sdk}; targetSdk={target_sdk}; versionCode={version_code}; versionName={version_name}.")
    print("Manifest OK: launcher/provider exports, minimum permissions, backup disabled, cleartext disabled.")
    print("Privacy policy source exists. Play Console privacy URL and Data safety answers still require manual confirmation.")
    return {
        "app_id": app_id,
        "min_sdk": min_sdk,
        "target_sdk": target_sdk,
        "version_code": version_code,
        "version_name": version_name,
    }


def android_attr(element: ET.Element, name: str) -> str | None:
    return element.get(ANDROID + name)


def verify_native_libraries(bundle: Path, bundle_config_text: str) -> None:
    with zipfile.ZipFile(bundle) as archive:
        so_names = [name for name in archive.namelist()
                    if name.endswith(".so") and "/lib/" in name]
        if not so_names:
            print("Native library audit: no .so libraries in the AAB; this app bundle is Kotlin/Java-only.")
            return

        abis = {name.split("/")[2] for name in so_names if len(name.split("/")) > 3}
        require(bool(abis & {"arm64-v8a", "x86_64", "riscv64"}),
                "AAB contains native libraries but no 64-bit ABI.")
        if "armeabi-v7a" in abis:
            require("arm64-v8a" in abis, "armeabi-v7a native code has no arm64-v8a counterpart.")
        if "x86" in abis:
            require("x86_64" in abis, "x86 native code has no x86_64 counterpart.")

        require("PAGE_ALIGNMENT_16K" in bundle_config_text,
                "Native libraries exist but the AAB bundle config does not declare 16 KB page alignment.")
        readelf = shutil.which("readelf")
        require(readelf is not None, "readelf is required to audit native ELF alignment.")
        with tempfile.TemporaryDirectory(prefix="soundsticker-native-") as temp:
            for name in so_names:
                extracted = Path(temp) / Path(name).name
                extracted.write_bytes(archive.read(name))
                output = subprocess.check_output([readelf, "-lW", str(extracted)], text=True)
                loads = [line.split()[-1] for line in output.splitlines()
                         if line.strip().startswith("LOAD ")]
                require(bool(loads), f"No ELF LOAD segments found in {name}.")
                for alignment in loads:
                    try:
                        value = int(alignment, 16)
                    except ValueError:
                        fail(f"Could not parse ELF alignment {alignment!r} in {name}.")
                    require(value >= 0x4000,
                            f"Native library {name} has LOAD alignment {alignment}, below 16 KB.")
        print(f"Native library audit OK: {len(so_names)} libraries, ABIs={sorted(abis)}, 16 KB ELF alignment.")


def verify_bundle(args: argparse.Namespace, expected: dict[str, object]) -> None:
    bundle = Path(args.bundle)
    apk = Path(args.apk)
    for path in (bundle, apk, Path(args.bundle_manifest), Path(args.bundle_config), Path(args.apk_badging)):
        require(path.is_file() and path.stat().st_size > 0, f"Required release artifact or metadata file missing: {path}")

    require(zipfile.is_zipfile(bundle), "AAB is not a valid ZIP archive.")
    with zipfile.ZipFile(bundle) as archive:
        names = set(archive.namelist())
        for required in ("BundleConfig.pb", "base/manifest/AndroidManifest.xml"):
            require(required in names, f"AAB is missing {required}.")
        require(any(name.startswith("base/dex/") and name.endswith(".dex") for name in names),
                "AAB has no base DEX bytecode.")

    bundle_manifest = ET.parse(args.bundle_manifest).getroot()
    require(bundle_manifest.tag == "manifest", "bundletool did not return a base Android manifest.")
    require(bundle_manifest.get("package") == expected["app_id"],
            "AAB package name differs from build.gradle applicationId.")
    require(android_attr(bundle_manifest, "versionCode") == str(expected["version_code"]),
            "AAB versionCode differs from build.gradle.")
    require(android_attr(bundle_manifest, "versionName") == expected["version_name"],
            "AAB versionName differs from build.gradle.")
    uses_sdk = bundle_manifest.find("uses-sdk")
    require(uses_sdk is not None, "AAB manifest is missing uses-sdk.")
    aab_min = int(android_attr(uses_sdk, "minSdkVersion") or "0")
    aab_target = int(android_attr(uses_sdk, "targetSdkVersion") or "0")
    require(aab_min == expected["min_sdk"], f"AAB minSdk is {aab_min}, expected {expected['min_sdk']}.")
    require(aab_target == expected["target_sdk"], f"AAB targetSdk is {aab_target}, expected {expected['target_sdk']}.")

    badging = Path(args.apk_badging).read_text(encoding="utf-8")
    package_match = re.search(r"package: name='([^']+)' versionCode='(\d+)' versionName='([^']*)'", badging)
    require(package_match is not None, "Could not read APK package/version from aapt badging.")
    require(package_match.group(1) == expected["app_id"], "APK package name differs from applicationId.")
    require(int(package_match.group(2)) == expected["version_code"], "APK versionCode differs from build.gradle.")
    min_sdk_match = re.search(r"^sdkVersion:'(\d+)'$", badging, re.MULTILINE)
    target_sdk_match = re.search(r"^targetSdkVersion:'(\d+)'$", badging, re.MULTILINE)
    require(min_sdk_match is not None and target_sdk_match is not None,
            "Could not read APK minSdk/targetSdk from aapt badging.")
    require(int(min_sdk_match.group(1)) == expected["min_sdk"], "APK minSdk differs from build.gradle.")
    require(int(target_sdk_match.group(1)) == expected["target_sdk"], "APK targetSdk differs from build.gradle.")

    verify_native_libraries(bundle, Path(args.bundle_config).read_text(encoding="utf-8"))
    print(f"AAB/APK metadata OK: package={expected['app_id']}; minSdk={aab_min}; targetSdk={aab_target}; versionCode={expected['version_code']}.")
    print("Bundletool validation, jarsigner, and apksigner are separate mandatory workflow steps.")
    print("IMPORTANT: versionCode must also exceed the highest versionCode already uploaded to this Play Console app.")


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("--source-only", action="store_true")
    parser.add_argument("--bundle")
    parser.add_argument("--apk")
    parser.add_argument("--bundle-manifest")
    parser.add_argument("--bundle-config")
    parser.add_argument("--apk-badging")
    args = parser.parse_args()

    expected = verify_source()
    if not args.source_only:
        require(all((args.bundle, args.apk, args.bundle_manifest, args.bundle_config, args.apk_badging)),
                "Pass all AAB/APK verification arguments or use --source-only.")
        verify_bundle(args, expected)


if __name__ == "__main__":
    main()
