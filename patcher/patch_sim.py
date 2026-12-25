#!/usr/bin/env python3
"""
patch_sim.py — patch a decoded APK's smali so a target app believes a SIM is present.

NO ROOT is required on the device. This rewrites the *target app's* call sites to
android.telephony.TelephonyManager / SubscriptionManager so they return a SIM-ready
state and (optionally) fake identity values.

Workflow (run on your PC):
    1. adb pull $(adb shell pm path com.target.app | head -1 | cut -d: -f2) target.apk
    2. apktool d target.apk -o work
    3. python3 patch_sim.py work --profile default_profile.json
    4. apktool b work -o patched-unsigned.apk
    5. apksigner sign --ks my.keystore patched-unsigned.apk
    6. adb uninstall com.target.app && adb install patched-unsigned.apk

Caveats: apps that read the SIM from native (JNI) code or a backend won't be fooled;
apps with Play Integrity / signature checks may detect the modified APK. Patch only
apps you have the right to modify, on devices you own.
"""

import argparse
import json
import os
import re
import shutil
import subprocess
import sys

# (class, method, params, return, kind, value)
#   kind "int"  -> const/4 (value is a literal like "0x5")
#   kind "str"  -> const-string (value is a key into the profile JSON)
PATCH_SPECS = [
    ("TelephonyManager", "getSimState", "", "I", "int", "0x5"),
    ("TelephonyManager", "hasIccCard", "", "Z", "int", "0x1"),
    ("TelephonyManager", "getSimSerialNumber", "", "Ljava/lang/String;", "str", "simSerialNumber"),
    ("TelephonyManager", "getSubscriberId", "", "Ljava/lang/String;", "str", "subscriberId"),
    ("TelephonyManager", "getSimOperator", "", "Ljava/lang/String;", "str", "mccMnc"),
    ("TelephonyManager", "getSimOperatorName", "", "Ljava/lang/String;", "str", "operatorName"),
    ("TelephonyManager", "getSimCountryIso", "", "Ljava/lang/String;", "str", "simCountryIso"),
    ("TelephonyManager", "getLine1Number", "", "Ljava/lang/String;", "str", "line1Number"),
    ("TelephonyManager", "getNetworkOperator", "", "Ljava/lang/String;", "str", "networkOperator"),
    ("TelephonyManager", "getNetworkOperatorName", "", "Ljava/lang/String;", "str", "networkOperatorName"),
    ("TelephonyManager", "getNetworkCountryIso", "", "Ljava/lang/String;", "str", "networkCountryIso"),
    ("SubscriptionManager", "getActiveSubscriptionInfoCount", "", "I", "int", "0x1"),
]


def escape_smali(s: str) -> str:
    return s.replace("\\", "\\\\").replace('"', '\\"')


def build_pattern(spec):
    cls, method, params, ret, kind, _ = spec
    sig = rf"Landroid/telephony/{cls};->{method}\({re.escape(params)}\)\{ret}"
    if kind == "int":
        move = r"move-result\s+(?P<reg>\w+)"
        template = lambda reg, v: f"    const/4 {reg}, {v}\n"
    else:
        move = r"move-result-object\s+(?P<reg>\w+)"
        template = lambda reg, v: f'    const-string {reg}, "{v}"\n'

    pat = re.compile(
        r"^[ \t]*invoke-virtual(?:/range)?[ \t]+\{[^}]*\},[ \t]*" + sig + r"[ \t]*\n"
        r"(?:^[ \t]*#[^\n]*\n)*"          # optional comment lines between invoke and move-result
        r"^[ \t]*" + move + r"[ \t]*$\n?",
        re.MULTILINE,
    )
    return pat, template


def apply_to_text(text: str, spec, profile) -> tuple[str, int]:
    pat, template = build_pattern(spec)
    count = 0

    def repl(m):
        nonlocal count
        count += 1
        reg = m.group("reg")
        if spec[4] == "int":
            v = spec[5]
        else:
            v = escape_smali(str(profile.get(spec[5], "")))
        return template(reg, v)

    new_text = pat.sub(repl, text)
    return new_text, count


def find_smali_roots(decode_dir: str):
    roots = []
    for name in os.listdir(decode_dir):
        full = os.path.join(decode_dir, name)
        if os.path.isdir(full) and name.startswith("smali"):
            roots.append(full)
    return roots


def iter_smali_files(roots):
    for root in roots:
        for dirpath, _, files in os.walk(root):
            for fn in files:
                if fn.endswith(".smali"):
                    yield os.path.join(dirpath, fn)


def run(cmd):
    print("+", " ".join(cmd))
    subprocess.run(cmd, check=True)


def main():
    script_dir = os.path.dirname(os.path.abspath(__file__))
    default_profile = os.path.join(script_dir, "default_profile.json")

    ap = argparse.ArgumentParser(description="Patch decoded APK smali to fake a SIM.")
    ap.add_argument("dir", nargs="?", help="apktool decode directory (e.g. 'work')")
    ap.add_argument("--profile", default=default_profile, help="Fake SIM profile JSON")
    ap.add_argument("--apk", help="If set, decode this APK into --work first")
    ap.add_argument("--work", default="work", help="Decode working dir (with --apk)")
    ap.add_argument("--build", help="If set, rebuild patched APK to this path after patching")
    ap.add_argument("--dry-run", action="store_true", help="Count patches without writing files")
    args = ap.parse_args()

    if args.apk:
        if not shutil.which("apktool"):
            print("ERROR: apktool not found on PATH. Install it (https://apktool.org).", file=sys.stderr)
            sys.exit(1)
        run(["apktool", "d", args.apk, "-o", args.work, "-f"])
        decode_dir = args.work
    else:
        decode_dir = args.dir
        if not decode_dir:
            ap.error("provide a decode DIR, or use --apk to decode one")

    if not os.path.isdir(decode_dir):
        print(f"ERROR: decode dir not found: {decode_dir}", file=sys.stderr)
        sys.exit(1)

    with open(args.profile, "r", encoding="utf-8") as f:
        profile = json.load(f)
    print(f"Loaded profile: {args.profile}")

    roots = find_smali_roots(decode_dir)
    if not roots:
        print(f"ERROR: no smali/ directories under {decode_dir}", file=sys.stderr)
        sys.exit(1)
    print(f"Smali roots: {roots}")

    totals = {f"{s[0]}.{s[1]}": 0 for s in PATCH_SPECS}

    for path in iter_smali_files(roots):
        with open(path, "r", encoding="utf-8", errors="replace") as f:
            text = f.read()
        original = text
        changed = False
        for spec in PATCH_SPECS:
            key = f"{spec[0]}.{spec[1]}"
            text, c = apply_to_text(text, spec, profile)
            if c:
                totals[key] += c
                changed = True
        if changed and not args.dry_run:
            with open(path, "w", encoding="utf-8") as f:
                f.write(text)

    print("\nPatch summary:")
    for key, c in totals.items():
        if c:
            print(f"  {key}: {c} site(s) patched")
    if not any(totals.values()):
        print("  (no matching call sites found — the app may read the SIM differently)")

    if args.build:
        if not shutil.which("apktool"):
            print("ERROR: apktool not found; cannot build.", file=sys.stderr)
            sys.exit(1)
        run(["apktool", "b", decode_dir, "-o", args.build])
        print(f"\nBuilt (unsigned): {args.build}")
        print("Next: apksigner sign --ks my.keystore " + args.build)


if __name__ == "__main__":
    main()
