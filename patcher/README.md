# patcher — fake a SIM in an unmodified app (no root on device)

The Shizuku app in `../app` only changes what *our own* app sees. To make a specific
third-party app believe a SIM is inserted, we patch **its** decoded APK so every
`TelephonyManager`/`SubscriptionManager` call site returns a fake value.

## On-device alternative — Kairo Patcher app

The separate **Kairo Patcher** Android app (`../patcher-app/`,
`com.kairo.patcher`) applies the same patching rules on the phone:
decode the target APK with apktool on a PC (step 2 below), copy the decoded
folder to the phone, open Kairo Patcher, pick that folder as input and a
folder as output (or the same folder to patch in place), enter the fake SIM
profile values, and tap **Patch smali**. Then rebuild and sign on a PC
(steps 4–6 below). The Python script remains the source of truth — keep
`SimPatcher.kt`'s spec list in sync with `PATCH_SPECS` here.

## Prerequisites (on your PC)
- `apktool` — https://apktool.org
- `apksigner` (ships with Android build-tools) **or** `uber-apk-signer.jar`
- Python 3 (the script uses only the standard library)

## Steps

```bash
# 1. Pull the installed target APK from your phone
adb pull "$(adb shell pm path com.target.app | head -1 | cut -d: -f2)" target.apk

# 2. Decode
apktool d target.apk -o work

# 3. Patch the smali (uses default_profile.json unless --profile given)
python3 patch_sim.py work --profile default_profile.json
#    dry run first if you like:  python3 patch_sim.py work --dry-run

# 4. Rebuild (unsigned)
apktool b work -o patched-unsigned.apk

# 5. Sign
apksigner sign --ks my.keystore patched-unsigned.apk
#    or: java -jar uber-apk-signer.jar -a patched-unsigned.apk

# 6. Install (uninstall original if signatures differ)
adb uninstall com.target.app
adb install patched-unsigned.apk
```

One-shot decode + patch + build:
```bash
python3 patch_sim.py --apk target.apk --work work --build patched-unsigned.apk
```

## How it works
For every `invoke-virtual` to a patched method that is immediately followed by a
`move-result`, the script deletes both lines and substitutes a constant:

| Original | Patched |
|----------|---------|
| `getSimState()I` | `const/4 vX, 0x5` (SIM_STATE_READY) |
| `hasIccCard()Z` | `const/4 vX, 0x1` (true) |
| `getSimSerialNumber()` | `const-string vX, "<ICCID>"` |
| `getSubscriberId()` | `const-string vX, "<IMSI>"` |
| `getSimOperator()` / `getNetworkOperator()` | `const-string vX, "<MCCMNC>"` |
| `getSimOperatorName()` / `getNetworkOperatorName()` | `const-string vX, "<name>"` |
| `getSimCountryIso()` / `getNetworkCountryIso()` | `const-string vX, "<iso>"` |
| `getLine1Number()` | `const-string vX, "<msisdn>"` |
| `SubscriptionManager.getActiveSubscriptionInfoCount()I` | `const/4 vX, 0x1` |

## Limitations
- Apps that read the SIM from **native (JNI/C++) code** or a **remote backend**
  won't be fooled — patch only the Java/Kotlin layer.
- **Play Integrity / Strong Integrity** or signature-pinned requests may detect the
  modified APK and refuse to run. This is an ongoing cat-and-mouse situation.
- Some apps cache the SIM state at startup; if so, patch the startup path or force
  a re-query. If no call sites are found, the app likely uses a different API
  (e.g. `CarrierConfigManager`, hidden `@hide` methods) — inspect its smali.
- Patch only software you have the right to modify, on devices you own, and respect
  the app's Terms of Service. This is for personal use, testing, and learning.
