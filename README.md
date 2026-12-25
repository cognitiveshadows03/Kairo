# FakeSIM — make an app believe a SIM is inserted (no root)

A two-part toolkit:

1. **`app/`** — a real, buildable **Shizuku-based Android app** that reads the real
   hidden telephony state, lets you design a *fake SIM profile*, and proves the
   override works *inside its own process* via a `FakeTelephonyManager` wrapper.
2. **`patcher/`** — a **smali patcher** that edits a *target app's* decoded APK so
   its `TelephonyManager` / `SubscriptionManager` call sites return a SIM-ready
   state. **This is the only no-root way to fool an unmodified third-party app.**

---

## Why two parts?

On Android every app gets its telephony state from the **system telephony service**
over Binder. A separate app running as **shell (Shizuku/ADB, uid 2000)** *cannot*
sit in the middle of another app's Binder calls. So:

| Goal | Possible without root? | How |
|------|------------------------|-----|
| Read hidden telephony values | ✅ | Shizuku + hidden-API reflection |
| Fake SIM *inside your own app* | ✅ | `FakeTelephonyManager` override (Part 1) |
| Fake SIM for an *unmodified other app* | ✅ (device-side, no root) | Patch that app's APK (Part 2) |
| Fake SIM system-wide for all apps | ❌ without root | Needs root + LSPosed hooking |

**Bottom line:** Part 1 is the legit utility + proof of concept. Part 2 is what
actually "bypasses the SIM requirement" of your one target app, with no root on the
phone (you only need a PC to patch + sign the APK).

---

## Part 1 — Build the Shizuku app

### Requirements
- Android Studio (Hedgehog / Iguana or newer)
- Android SDK (API 34 platform + build-tools)
- A phone with **Shizuku** installed and running (via Wireless debugging or ADB)

### Steps
1. Open this folder in Android Studio → *File → Open* → select `fakesim/`.
2. Create `local.properties` with your SDK path (copy from `local.properties.template`):
   ```
   sdk.dir=/path/to/Android/Sdk
   ```
3. *File → Sync Project with Gradle Files* (this generates the Gradle wrapper).
4. *Run ▶* on a connected device with Shizuku active.

### Using the app
- **Dashboard**: Shizuku status + permission button; toggle "Fake SIM active";
  "Test fake view" prints what `FakeTelephonyManager` now reports.
- **Fake Profile**: edit MCC/MNC, operator, IMSI, ICCID, MSISDN, country, etc.
  → **Export JSON** (saved to the app's external files dir) for the patcher.
- **Real Telephony**: reads the *actual* SIM state via hidden `ITelephony` so you
  can see what the target app currently sees.

> Note: `HiddenApiBypass` exempts non-SDK APIs so the hidden `getITelephony()` call
> works on Android 9+. On Android 13+ some hidden reads may be blocked by the
> framework — the public getters still work.

---

## Part 2 — Patch the target app (no root on device)

You need **apktool** + **apksigner** (or `uber-apk-signer.jar`) on your PC.

```bash
# 1. Get the target APK (from your phone):
adb pull $(adb shell pm path com.target.app | head -1 | cut -d: -f2) target.apk

# 2. Decode
apktool d target.apk -o work

# 3. Patch the decoded smali using your exported profile
python3 patcher/patch_sim.py work --profile patcher/default_profile.json

# 4. Rebuild (unsigned)
apktool b work -o patched-unsigned.apk

# 5. Sign
apksigner sign --ks my.keystore patched-unsigned.apk
#    (or: java -jar uber-apk-signer.jar -a patched-unsigned.apk)

# 6. Install (uninstall the original first if signatures differ)
adb uninstall com.target.app
adb install patched-unsigned.apk
```

### What the patcher does
For every `invoke-virtual` to `TelephonyManager`/`SubscriptionManager` in the
target's smali that is followed by a `move-result`, it replaces both lines with a
constant:

| Original call | Patched result |
|---------------|----------------|
| `getSimState()I` | `const/4 vX, 0x5`  (SIM_STATE_READY) |
| `hasIccCard()Z` | `const/4 vX, 0x1`  (true) |
| `getSimSerialNumber()` | `const-string vX, "<ICCID>"` |
| `getSubscriberId()` | `const-string vX, "<IMSI>"` |
| `getSimOperator()` / `getNetworkOperator()` | `const-string vX, "<MCCMNC>"` |
| `getSimOperatorName()` / `getNetworkOperatorName()` | `const-string vX, "<name>"` |
| `getSimCountryIso()` / `getNetworkCountryIso()` | `const-string vX, "<iso>"` |
| `getLine1Number()` | `const-string vX, "<msisdn>"` |
| `SubscriptionManager.getActiveSubscriptionInfoCount()I` | `const/4 vX, 0x1` |

### Limitations / caveats
- Apps that read the SIM from **native code** (JNI) or a **backend** won't be fooled.
- Apps with **Play Integrity / Strong Integrity** or signature-pinned requests may
  detect the modified APK and refuse to run. This is a known cat-and-mouse game.
- Patch only apps **you own or have the right to modify**, on devices you own.
  Respect the target app's Terms of Service. This toolkit is for personal use,
  testing, and learning Android telephony internals — not for circumvention of
  paid services or fraud.

---

## Project layout
```
fakesim/
├── app/                      # Shizuku Android app (Android Studio project)
│   ├── build.gradle.kts
│   └── src/main/
│       ├── AndroidManifest.xml
│       ├── res/values/strings.xml
│       └── kotlin/com/example/fakesim/
│           ├── MainActivity.kt
│           ├── shizuku/ShizukuGate.kt
│           ├── telephony/HiddenTelephony.kt
│           ├── model/FakeSimProfile.kt
│           ├── model/FakeTelephonyManager.kt
│           └── ui/{Dashboard,ProfileEditor,RealTelephony}Screen.kt
├── patcher/
│   ├── patch_sim.py          # smali patcher
│   ├── default_profile.json  # default fake SIM values
│   └── README.md
├── settings.gradle.kts
├── build.gradle.kts
├── gradle.properties
└── local.properties.template
```

---

# FakeSIM — make an app believe a SIM is inserted (no root)

A two-part toolkit:

1. **`app/`** — a real, buildable **Shizuku-based Android app** that reads the real
   hidden telephony state, lets you design a *fake SIM profile*, and proves the
   override works *inside its own process* via a `FakeTelephonyManager` wrapper.
2. **`patcher/`** — a **smali patcher** that edits a *target app's* decoded APK so
   its `TelephonyManager` / `SubscriptionManager` call sites return a SIM-ready
   state. **This is the only no-root way to fool an unmodified third-party app.**

---

## Why two parts?

On Android every app gets its telephony state from the **system telephony service**
over Binder. A separate app running as **shell (Shizuku/ADB, uid 2000)** *cannot*
sit in the middle of another app's Binder calls. So:

| Goal | Possible without root? | How |
|------|------------------------|-----|
| Read hidden telephony values | ✅ | Shizuku + hidden-API reflection |
| Fake SIM *inside your own app* | ✅ | `FakeTelephonyManager` override (Part 1) |
| Fake SIM for an *unmodified other app* | ✅ (device-side, no root) | Patch that app's APK (Part 2) |
| Fake SIM system-wide for all apps | ❌ without root | Needs root + LSPosed hooking |

**Bottom line:** Part 1 is the legit utility + proof of concept. Part 2 is what
actually "bypasses the SIM requirement" of your one target app, with no root on the
phone (you only need a PC to patch + sign the APK).

---

## Part 1 — Build the Shizuku app

### Requirements
- Android Studio (Hedgehog / Iguana or newer)
- Android SDK (API 34 platform + build-tools)
- A phone with **Shizuku** installed and running (via Wireless debugging or ADB)

### Steps
1. Open this folder in Android Studio → *File → Open* → select `fakesim/`.
2. Create `local.properties` with your SDK path (copy from `local.properties.template`):
   ```
   sdk.dir=/path/to/Android/Sdk
   ```
3. *File → Sync Project with Gradle Files* (this generates the Gradle wrapper).
4. *Run ▶* on a connected device with Shizuku active.

### Using the app
- **Dashboard**: Shizuku status + permission button; toggle "Fake SIM active";
  "Test fake view" prints what `FakeTelephonyManager` now reports.
- **Fake Profile**: edit MCC/MNC, operator, IMSI, ICCID, MSISDN, country, etc.
  → **Export JSON** (saved to the app's external files dir) for the patcher.
- **Real Telephony**: reads the *actual* SIM state via hidden `ITelephony` so you
  can see what the target app currently sees.

> Note: `HiddenApiBypass` exempts non-SDK APIs so the hidden `getITelephony()` call
> works on Android 9+. On Android 13+ some hidden reads may be blocked by the
> framework — the public getters still work.

---

## Part 2 — Patch the target app (no root on device)

You need **apktool** + **apksigner** (or `uber-apk-signer.jar`) on your PC.

```bash
# 1. Get the target APK (from your phone):
adb pull $(adb shell pm path com.target.app | head -1 | cut -d: -f2) target.apk

# 2. Decode
apktool d target.apk -o work

# 3. Patch the decoded smali using your exported profile
python3 patcher/patch_sim.py work --profile patcher/default_profile.json

# 4. Rebuild (unsigned)
apktool b work -o patched-unsigned.apk

# 5. Sign
apksigner sign --ks my.keystore patched-unsigned.apk
#    (or: java -jar uber-apk-signer.jar -a patched-unsigned.apk)

# 6. Install (uninstall the original first if signatures differ)
adb uninstall com.target.app
adb install patched-unsigned.apk
```

### What the patcher does
For every `invoke-virtual` to `TelephonyManager`/`SubscriptionManager` in the
target's smali that is followed by a `move-result`, it replaces both lines with a
constant:

| Original call | Patched result |
|---------------|----------------|
| `getSimState()I` | `const/4 vX, 0x5`  (SIM_STATE_READY) |
| `hasIccCard()Z` | `const/4 vX, 0x1`  (true) |
| `getSimSerialNumber()` | `const-string vX, "<ICCID>"` |
| `getSubscriberId()` | `const-string vX, "<IMSI>"` |
| `getSimOperator()` / `getNetworkOperator()` | `const-string vX, "<MCCMNC>"` |
| `getSimOperatorName()` / `getNetworkOperatorName()` | `const-string vX, "<name>"` |
| `getSimCountryIso()` / `getNetworkCountryIso()` | `const-string vX, "<iso>"` |
| `getLine1Number()` | `const-string vX, "<msisdn>"` |
| `SubscriptionManager.getActiveSubscriptionInfoCount()I` | `const/4 vX, 0x1` |

### Limitations / caveats
- Apps that read the SIM from **native code** (JNI) or a **backend** won't be fooled.
- Apps with **Play Integrity / Strong Integrity** or signature-pinned requests may
  detect the modified APK and refuse to run. This is a known cat-and-mouse game.
- Patch only apps **you own or have the right to modify**, on devices you own.
  Respect the target app's Terms of Service. This toolkit is for personal use,
  testing, and learning Android telephony internals — not for circumvention of
  paid services or fraud.

---

## Project layout
```
fakesim/
├── app/                      # Shizuku Android app (Android Studio project)
│   ├── build.gradle.kts
│   └── src/main/
│       ├── AndroidManifest.xml
│       ├── res/values/strings.xml
│       └── kotlin/com/example/fakesim/
│           ├── MainActivity.kt
│           ├── shizuku/ShizukuGate.kt
│           ├── telephony/HiddenTelephony.kt
│           ├── model/FakeSimProfile.kt
│           ├── model/FakeTelephonyManager.kt
│           └── ui/{Dashboard,ProfileEditor,RealTelephony}Screen.kt
├── patcher/
│   ├── patch_sim.py          # smali patcher
│   ├── default_profile.json  # default fake SIM values
│   └── README.md
├── settings.gradle.kts
├── build.gradle.kts
├── gradle.properties
└── local.properties.template
```
