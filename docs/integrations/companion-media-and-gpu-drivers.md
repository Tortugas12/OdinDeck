# Companion & Single-Screen Media Controls + GPU Driver Manager (`v1.6.1` / `rev_42`)

This guide covers setup, hardware verification (including ADB gamepad-focus auditing), and troubleshooting for OdinDeck's **Media Controls** (Companion Screen, Single-Screen Quick Console, and XR Spatial 3D SBS) and **GPU Driver Manager** (`Settings → Emulators`).

---

## 1. Setup & Installation

### A. Companion & Single-Screen Media Controls (Spotify & Android Media Apps)

1. **Grant Notification Access (Single-Screen or Companion):**
   - **Single-Screen Handhelds (e.g., Odin 3 Pro):** Press **Start** to open **Quick Console**. The compact Media strip appears right below Quick Toggles with **Grant Access** and **App Info** buttons.
   - **Dual-Screen Handhelds (e.g., AYN Thor Pro):** Open the **Media** tab on your Companion screen and tap **Grant Notification Access**.
   - Toggle **OdinDeck** ON, then return to OdinDeck—sessions refresh automatically on resume.
   - **Android 13–15 Sideloaded APK Note:** If the Notification Access toggle is grayed out with *"Restricted setting"*, tap **App Info** right beside **Grant Access**, open the top-right **⋮** menu → **Allow restricted settings**, then return and enable Notification Access.
2. **Show / Hide Quick Console Media Strip:**
   - Enabled by default. To hide it in single-screen Quick Console, go to **Settings → Appearance & Audio → Show Media Strip in Quick Console**.
3. **Single-Screen & XR 3D SBS Headless Play:**
   - Open **Quick Console (`Start`)** or tap the subtle **`♪` Now Playing pill** in the top HUD / `XrSpatialHudPill`.
   - Tapping **Resume** while idle sends `AudioManager.dispatchMediaKeyEvent(KEYCODE_MEDIA_PLAY)` to resume Spotify/your last music app **in the background without opening its window**, or tap your pinned music app button beside it to launch directly.

### B. GPU Driver Manager (`Settings → Emulators`)

1. Open **Settings → Emulators** (emulators are grouped into collapsible console categories, collapsed by default with `X / Y installed` counts) and select **GPU Driver Manager**.
2. **Choose a Shared `Drivers/` Folder (Download-Only & Rootless Fallback):**
   - Tap **Drivers Folder** in the header to grant SAF access to your preferred shared folder (e.g., `Internal Storage/Drivers`).
   - Every driver card offers both **Download** (saves the validated `.zip` directly to your chosen `Drivers/` folder so you can load it in any emulator that doesn't support direct injection) and **Install** (direct multi-target extraction via Root/Shizuku, or automatic SAF handoff on unrooted devices).
3. **GitHub Feeds & Background Update Cadence:**
   - Four community feeds are enabled by default (`K11MCH1/AdrenoToolsDrivers`, `MrPurple666/purple-turnip`, `Weab-chan/freedreno_turnip-CI`, `StevenMXZ/freedreno_turnip-CI`).
   - Tap **GitHub Feeds** to toggle feeds, add custom `owner/repo` feeds, or set the **Update Cadence (`Off` / `Daily` / `Weekly`)**. Background `WorkManager` checks run on Wi-Fi using `ETag` / `If-None-Match` (`304 Not Modified`), notify only when a *new* **Compatible** or **Recommended** release appears, and tapping the notification opens **GPU Driver Manager** directly.
4. **Supported Direct-Inject & Handoff Emulators:**
   - **Switch:** Eden, Sudachi (`.ea` + stable), Citron (`.ea` + stable), Yuzu (`.ea` + stable), Kenji-NX
   - **DS / 3DS:** WatermelonDS (`me.magnum.melondualds`), Azahar / AzaharPlus / Lime3DS
   - **Home & Handheld:** Dolphin (stable / MMJR / Handheld), Cemu, Vita3K (stable / `ikhoeyZX`), aPS3e

---

## 2. Testing & Verification (Hardware ADB Focus Audit)

Run the bundled cross-platform hardware audit script with your handheld connected over USB or wireless ADB:

- **Linux / macOS / Cloud VM:** `./scripts/adb_audit_rev41.sh`
- **Windows PowerShell:** `.\scripts\adb_audit_rev41.ps1`

---

## 3. Troubleshooting

- **Notification Access toggle is grayed out:** Sideloaded APKs on Android 13+ require **App Info → ⋮ → Allow restricted settings** once before Android unlocks Notification Access.
- **Quick Console Media strip is hidden:** Verify **Settings → Appearance & Audio → Show Media Strip in Quick Console** is toggled ON.
- **Downloaded driver `.zip` rejected:** OdinDeck validates that downloaded archives contain `meta.json` or a `.so` driver binary to prevent installing corrupt or HTML rate-limit error downloads.
- **GitHub API 403 rate-limit warning:** Wait for the hourly window reset or disable unused feeds; normal refreshes send `If-None-Match` ETags and receive `304 Not Modified` without consuming quota.
