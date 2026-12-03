# Root Access & Shizuku Setup & Testing Guide (AYN Odin 3 & AYN Thor)

**OdinDeck works completely without root** for normal ROM browsing, downloading, launching, and PC streaming. However, Android restricts regular apps from reading or writing inside `/Android/data/`, which is where several standalone emulators store their save files.

Enabling **Root (Magisk)** or **Shizuku** unlocks OdinDeck's protected save bridge (`SaveStorageRouter`) so RomM cloud save sync can access locked `/Android/data/` emulator save folders—and lets you run **Artemis Root** (`com.limelight.root.noir`) on rooted devices.

---

## Which Option Should You Choose?

| Option | Works On | Wipes Data? | Survives Reboot? | Best For |
|---|---|---|---|---|
| **Shizuku (Wireless Debugging)** | Unrooted AYN Odin 3 & AYN Thor | No | Re-enable after reboot | Easiest no-root setup if you want to stay completely stock |
| **Magisk Root via O2P Tweaks EZ-Root** | AYN Odin 3 & AYN Thor | No | Yes | Permanent root, automatic Shizuku on boot, protected `/Android/data/` saves, and Artemis Root |

> **Important OTA Warning (Rooted Devices):** Before installing an official AYN system OTA update on a rooted Odin 3 or Thor, **keep the stock partition backup** created by O2P Tweaks and use O2P Tweaks' **Full Unroot** option first so the OTA installs cleanly without verification errors.

---

## Option 1 — No-Root Setup with Shizuku (Wireless Debugging)

Use this method if your **AYN Odin 3** or **AYN Thor** is unrooted and you want to stay stock:

1. **Install Shizuku:** Download and install the latest APK from [RikkaApps/Shizuku Releases](https://github.com/RikkaApps/Shizuku/releases) (or Google Play).
2. **Enable Developer Options & Wireless Debugging:**
   - Open Android **Settings → About handheld/device** and tap **Build number** 7 times.
   - Go to **Settings → System → Developer options** and turn on **Wireless debugging** (must be connected to Wi-Fi).
3. **Pair & Start Shizuku:**
   - Open **Shizuku** → tap **Pairing** → **Developer options** → **Wireless debugging** → **Pair device with pairing code**.
   - Enter the 6-digit pairing code in Shizuku's notification banner.
   - Return to Shizuku and tap **Start**. Confirm the top banner says **`Shizuku is running`**.
4. **Authorize OdinDeck in Shizuku:**
   - Open **OdinDeck → Settings → Storage & Library**.
   - Toggle **Use Shizuku for Protected Game Saves** **On** and approve Shizuku's permission prompt for OdinDeck.

---

## Option 2 — Root Setup on AYN Odin 3 & AYN Thor (O2P Tweaks EZ-Root + Magisk)

Both the **AYN Odin 3** and **AYN Thor** include AYN's built-in **Run script as root** feature, which allows **O2P Tweaks EZ-Root** to install Magisk without wiping your device or unlocking the bootloader manually.

### 1. Back Up First
- Back up important saves and configs before modifying boot partitions.
- When O2P Tweaks creates backup images of your stock boot/`init_boot` partition, **do not delete them**—copy them to your SD card or PC as your recovery/OTA restore backup.

### 2. Root with O2P Tweaks EZ-Root
1. Download and install the latest **O2P Tweaks** APK from [FeralAI/o2ptweaks.app Releases](https://github.com/FeralAI/o2ptweaks.app/releases) (or add the repo in Obtainium).
2. Open **O2P Tweaks** and navigate to **EZRoot**.
3. Follow the official on-screen [O2P Tweaks EZRoot Quick Steps](https://github.com/FeralAI/o2ptweaks.app/blob/main/docs/EZROOT.md):
   - O2P Tweaks uses AYN's built-in **Run script as root** option in AYN Settings to dump, patch with Magisk, and flash your boot partition.
   - Your handheld will reboot automatically during the process (on the AYN Thor, expect two automatic reboots during the final steps).
4. After rebooting, open the **Magisk** app. If Magisk prompts for **Additional Setup** to finish environment configuration, tap **OK** and let the device reboot once more.

### 3. *(Optional)* Auto-Start Shizuku in Root Mode
- If you also use Shizuku-compatible apps alongside root, install [Shizuku](https://github.com/RikkaApps/Shizuku/releases), open it, choose **Start (for rooted devices)**, and grant Magisk Superuser permission. Shizuku will then start automatically on every boot without Wireless Debugging.

### 4. Enable Root Access in OdinDeck
1. Open **OdinDeck → Settings → Storage & Library**.
2. Toggle **Use Root Access for Protected Game Saves** **On**.
3. When the **Magisk Superuser Request** popup appears for `OdinDeck` (`dev.odindeck.launcher`), tap **Grant** (permanently).
4. *(Optional)* If you use **Artemis Root** (`com.limelight.root.noir`) for PC streaming, launch it once and grant its Magisk Superuser prompt as well—OdinDeck automatically prioritizes the root build when installed.

---

## How to Test & Verify Root & Shizuku Are Working

Run both the **device-level** check and the **OdinDeck in-app** check below:

### Test 1 — Verify Root at the Device Level (AYN Odin 3 & AYN Thor)
- **In the Magisk App:**
  1. Open **Magisk**. The top **Magisk** card should display an **Installed** version number (not `N/A`).
  2. Open the **Superuser** tab at the bottom and confirm **OdinDeck** is listed with its toggle switched **On**.
- **Via ADB from a Computer (Optional Definitive Test):**
  Connect your handheld via USB with USB Debugging enabled and run:
  ```bash
  adb shell su -c id
  ```
  **Expected output:**
  ```text
  uid=0(root) gid=0(root) ...
  ```
  If you see `uid=0(root)`, root access is active and healthy on your device.

### Test 2 — Verify Shizuku at the Device Level (If Using Shizuku)
1. Open the **Shizuku** app and confirm the status banner reads **`Shizuku is running`** (with `root` or `adb` shown as the service mode).
2. Tap **Authorized X applications** and confirm **OdinDeck** is toggled **On**.

### Test 3 — Verify Inside OdinDeck (Live Diagnostics)
1. Open **OdinDeck → Settings → Storage & Library**.
2. Look directly underneath the **Use Root Access** and **Use Shizuku** toggles for the live **Save Bridge Mode** diagnostics line:
   - **Root Working:**
     `Save Bridge Mode: ROOT_LIBSU (Root: Ready, Shizuku: Off)` *(or `Shizuku: Ready` if both are enabled; OdinDeck prioritizes Root over Shizuku)*
   - **Shizuku Working (Unrooted):**
     `Save Bridge Mode: SHIZUKU (Root: Off, Shizuku: Ready)`
   - **Not Active Yet:**
     `Save Bridge Mode: LOCKED_UNAVAILABLE (Root: Off, Shizuku: Off)`
3. **End-to-End Save Sync Check (with RomM):**
   - Launch a game whose emulator stores saves in `/Android/data/`, make a quick in-game save, exit back to OdinDeck, and confirm the save uploads to RomM without showing the *"Android/data save directory is locked"* error.

---

## Troubleshooting

- **OdinDeck still shows `Root: Off` after rooting:**
  - Confirm **Use Root Access for Protected Game Saves** is toggled **On** in **Settings → Storage & Library**.
  - Open **Magisk → Superuser** and make sure **OdinDeck** was not accidentally denied. If it was denied, toggle it **On**, force-stop OdinDeck, and reopen it.
- **OdinDeck shows `Shizuku: Off` after rebooting an unrooted device:**
  - Wireless Debugging Shizuku stops on reboot by Android design. Open **Shizuku** and tap **Start** again after rebooting (or use Root mode on a rooted handheld for automatic startup).
- **Can't install an AYN OTA update after rooting:**
  - Do **not** factory reset. Open **O2P Tweaks → EZRoot → Full Unroot** to restore your backed-up stock boot partition, install the OTA update, and then re-run EZ-Root afterward.
- **Need a clean unroot or recovery path on AYN Thor:**
  - Always keep your backed-up stock `init_boot.img` from O2P Tweaks on your PC or cloud storage so you can flash it back anytime if needed.
