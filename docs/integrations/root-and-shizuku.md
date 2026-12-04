# Root Access & Shizuku Setup & Testing Guide (AYN Odin 3 & AYN Thor)

**OdinDeck works completely without root** for local ROM browsing, emulator launching, RomM downloads, artwork scraping, and PC streaming.

However, Android blocks normal apps from reading or writing inside `/Android/data/`, which is where several standalone emulators (Dolphin, DuckStation, ARMSX2, NetherSX2, Eden, Sudachi, Flycast, M64Plus FZ, and Cemu) store their save files. Enabling **Root (`libsu` via Magisk / KernelSU / APatch)** or **Shizuku** unlocks OdinDeck's elevated save bridge so RomM cloud save sync can back up and restore saves from those locked folders—and lets you run **Artemis Root** (`com.limelight.root.noir`) on rooted devices.

---

## Which Option Should You Choose?

| Option | Works On | Wipes Data? | Survives Reboot? | Best For |
|---|---|---|---|---|
| **Shizuku (Wireless Debugging)** | Unrooted AYN Odin 3 & AYN Thor | No | Re-start after reboot | Easiest no-root setup if you want to stay 100% stock |
| **Magisk Root via O2P Tweaks EZ-Root** | AYN Odin 3 & AYN Thor | No | Yes | Permanent root, automatic Shizuku on boot, protected `/Android/data/` saves, and Artemis Root |

> **Important OTA Warning (Rooted Devices):** Before installing an official AYN system OTA update on a rooted Odin 3 or Thor, **keep the stock boot/`init_boot` backup** created by O2P Tweaks and run O2P Tweaks' **Full Unroot** first so the OTA installs cleanly without verification errors.

---

## Option 1 — No-Root Setup with Shizuku (Wireless Debugging)

Use this method if your handheld is unrooted and you want to keep stock firmware:

1. **Install Shizuku:**
   - Download and install the latest Shizuku APK from [RikkaApps/Shizuku Releases](https://github.com/RikkaApps/Shizuku/releases) (or Google Play).
2. **Turn On Developer Options & Wireless Debugging:**
   - Open **Android Settings → About handheld/device** and tap **Build number** 7 times until it says *"You are now a developer!"*.
   - Go to **Android Settings → System → Developer options** and turn **Wireless debugging** **On** (you must be connected to Wi-Fi).
3. **Pair & Start Shizuku:**
   - Open **Shizuku** → tap **Pairing** → tap **Developer options** → tap **Wireless debugging** → tap **Pair device with pairing code**.
   - Type the 6-digit pairing code into the Shizuku notification banner.
   - Return to **Shizuku** and tap **Start**. Wait until the top banner reads **`Shizuku is running`**.
4. **Enable & Authorize Shizuku Inside OdinDeck:**
   - Open **OdinDeck → Press `Start` → OdinDeck Settings → Root & Shizuku**.
   - Toggle **Use Shizuku for Protected Game Saves** **On**.
   - Tap **Request Shizuku Permission** and tap **Allow all the time** on Shizuku's permission popup.

---

## Option 2 — Root Setup on AYN Odin 3 & AYN Thor (O2P Tweaks EZ-Root + Magisk)

Both the **AYN Odin 3** and **AYN Thor** include AYN's built-in **Run script as root** feature, which lets **O2P Tweaks EZ-Root** install Magisk without wiping your device or manually unlocking the bootloader.

### Step 1 — Back Up First
- Back up important saves and configs before modifying boot partitions.
- When O2P Tweaks dumps your stock `boot` / `init_boot` image, **copy it to your SD card or PC** and never delete it—that is your safety net for future AYN OTA updates.

### Step 2 — Root with O2P Tweaks EZ-Root
1. Download and install the latest **O2P Tweaks** APK from [FeralAI/o2ptweaks.app Releases](https://github.com/FeralAI/o2ptweaks.app/releases).
2. Open **O2P Tweaks** → **EZRoot** and follow the official [EZRoot Quick Steps](https://github.com/FeralAI/o2ptweaks.app/blob/main/docs/EZROOT.md).
   - Your handheld will reboot automatically during the process (on the **AYN Thor**, expect two automatic reboots during the final steps).
3. After rebooting, open **Magisk**. If Magisk asks for **Additional Setup**, tap **OK** and let the device reboot once more.

### Step 3 — *(Optional)* Auto-Start Shizuku in Root Mode
- If you also use Shizuku-compatible apps alongside root, open **Shizuku**, select **Start (for rooted devices)**, and tap **Grant** on the Magisk Superuser prompt. Shizuku will then start automatically on every boot without Wireless Debugging.

### Step 4 — Enable Root Access Inside OdinDeck
1. Open **OdinDeck → Press `Start` → OdinDeck Settings → Root & Shizuku**.
2. Toggle **Use Root Access (libsu) for Protected Game Saves** **On**.
3. Tap **Test Root Access**.
4. When the **Magisk Superuser Request** popup appears for `OdinDeck` (`dev.odindeck.launcher`), tap **Grant** (permanently).
5. *(Optional)* If you use **Artemis Root** (`com.limelight.root.noir`) for PC streaming, launch Artemis Root once and grant its Magisk Superuser prompt as well—OdinDeck automatically prefers the root build when installed.

---

## How to Test & Verify It's Working

Run both the device-level check and the OdinDeck live diagnostics check:

### Test 1 — Verify at the Device Level
- **If Using Root (Magisk / KernelSU / APatch):**
  1. Open **Magisk** and confirm the top card shows an **Installed** version number (not `N/A`).
  2. Open the **Superuser** tab and confirm **OdinDeck** is toggled **On**.
  3. *(Optional ADB check from a PC)* Run `adb shell su -c id` — expected output starts with `uid=0(root)`.
- **If Using Shizuku:**
  1. Open **Shizuku** and confirm the banner reads **`Shizuku is running`**.
  2. Tap **Authorized X applications** and confirm **OdinDeck** is toggled **On**.

### Test 2 — Verify Inside OdinDeck (`Settings → Root & Shizuku`)
1. Open **OdinDeck → Settings → Root & Shizuku**.
2. Tap **Test Root Access** (or **Request Shizuku Permission** if unrooted).
3. Read the **Active Save Bridge** status card at the top:
   - **Root Working:**
     - `Active Save Bridge: ROOT_LIBSU`
     - `Root (Magisk/KernelSU/APatch): Granted` *(OdinDeck prioritizes Root over Shizuku when both are active)*
   - **Shizuku Working (Unrooted):**
     - `Active Save Bridge: SHIZUKU`
     - `Shizuku Binder: Ready`
   - **Not Active Yet:**
     - `Active Save Bridge: LOCKED_UNAVAILABLE`
     - `Root: Not Granted • Shizuku Binder: Unavailable`

### Test 3 — End-to-End Protected Save Sync Check (with RomM)
1. Launch a game in a `/Android/data/`-locked emulator (such as **Dolphin**, **DuckStation**, **NetherSX2**, or **Eden**).
2. Make a quick in-game save and exit back to OdinDeck.
3. Highlight the game, press **`X`** → **Sync Saves Now**.
4. **Expected result:** The save uploads cleanly to RomM without showing an *"Android/data save directory is locked"* error.

---

## Troubleshooting

- **OdinDeck still says `Root: Not Granted` after rooting:**
  - Confirm **Use Root Access (libsu) for Protected Game Saves** is toggled **On** in **Settings → Root & Shizuku**, then tap **Test Root Access**.
  - Open **Magisk → Superuser** and make sure **OdinDeck** wasn't accidentally denied. If it was, switch it **On**, force-stop OdinDeck, and reopen it.
- **`Shizuku Binder: Unavailable` after rebooting an unrooted device:**
  - Android stops Wireless Debugging Shizuku on every reboot by design. Open **Shizuku** and tap **Start** again after rebooting (make sure Wi-Fi is connected).
- **Can't install an official AYN OTA update after rooting:**
  - Do **not** factory reset. Open **O2P Tweaks → EZRoot → Full Unroot** to restore your backed-up stock boot partition, install the OTA, and re-run EZ-Root afterward.
- **Direct POSIX shows `Restricted`:**
  - This is normal on Android 13–15 when using standard least-privilege SAF storage. As long as **Active Save Bridge** shows **`ROOT_LIBSU`** or **`SHIZUKU`**, protected `/Android/data/` save sync works completely.
