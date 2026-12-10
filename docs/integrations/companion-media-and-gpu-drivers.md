# Companion & Single-Screen Media Controls + GPU Driver Manager (`v1.6.0` / `rev_41`)

This guide covers setup, hardware verification (including ADB gamepad-focus auditing), and troubleshooting for OdinDeck's **Media Controls** (Companion Screen, Single-Screen Quick Console, and XR Spatial 3D SBS) and **GPU Driver Manager** (`Settings → Emulators`).

---

## 1. Setup & Installation

### A. Companion & Single-Screen Media Controls (Spotify & Android Media Apps)

1. **Grant Notification Access:**
   - Open the **Media** tab on your Companion screen (or tap **Grant Notification Access** in Quick Console).
   - Tap **Grant Notification Access** and toggle **OdinDeck** ON.
   - **Android 13–15 Sideloaded APK Note:** If the Notification Access toggle is grayed out with *"Restricted setting"*, tap the **App Info (Restricted Settings)** button right beside it, tap the top-right **⋮** menu → **Allow restricted settings**, then return and enable Notification Access.
2. **Customize Pinned Music Apps:**
   - OdinDeck automatically detects installed music/podcast apps (**Spotify**, **YouTube Music**, **Plexamp**, **Apple Music**, **TIDAL**, **Pocket Casts**, **Audible**, **SoundCloud**, **Symfonium**, **Musicolet**, **Poweramp**).
   - Tap **+ Customize Pins** inside the Companion **Media** tab to add or remove any installed app (saved in DataStore).
3. **Single-Screen & XR 3D SBS Headless Play:**
   - When no companion display is attached (or in XR Spatial 3D SBS mode), open **Quick Console (`Start`)** or tap the subtle **`♪` Now Playing pill** in the top HUD / `XrSpatialHudPill`.
   - Tapping **▶** while idle sends `AudioManager.dispatchMediaKeyEvent(KEYCODE_MEDIA_PLAY)` to resume Spotify/your last music app **in the background without opening its window**. If no media session starts within 1.5 seconds (e.g., right after a reboot), a **1-tap app launch** button appears as fallback.

### B. GPU Driver Manager (`Settings → Emulators`)

1. Open **Settings → Emulators → GPU Driver Manager**.
2. **Automatic GPU Detection:** OdinDeck inspects your Vulkan/EGL renderer string at runtime (e.g., `Adreno (TM) 830` on AYN Odin 3 Pro vs. `Adreno (TM) 740` on AYN Thor Pro) and filters releases against `assets/gpu_driver_manifest.json` plus the ETag-cached remote manifest (`docs/gpu_driver_manifest.json`).
3. **GitHub Feeds & Update Checks:** Four community feeds are enabled by default (`K11MCH1/AdrenoToolsDrivers`, `MrPurple666/purple-turnip`, `Weab-chan/freedreno_turnip-CI`, `StevenMXZ/freedreno_turnip-CI`). Tap **GitHub Feeds** to toggle feeds or add any custom `owner/repo`. Background `WorkManager` checks run **Daily on Wi-Fi** using `ETag` / `If-None-Match` (`304 Not Modified` responses consume zero GitHub rate-limit quota) and notify only when a new **Compatible** or **Recommended** driver drops.
4. **Auto-Install vs. Rootless SAF Fallback:**
   - **Root / Shizuku active (e.g., AYN Odin 3 Pro):** Tap **Install to Emulators…** to select installed targets (**Eden**, **Sudachi**, **Citron**, **Yuzu**, **Dolphin**, **Azahar/Lime3DS**, **Vita3K**, **Cemu**). OdinDeck injects the driver and caches a rollback copy in SAF `Drivers/`.
   - **Unrooted devices (e.g., AYN Thor Pro):** OdinDeck automatically saves the `.zip` into your shared SAF `Drivers/` folder and pops a **1-tap emulator handoff** dialog to launch the emulator and pick the `.zip`.

---

## 2. Testing & Verification (Hardware ADB Focus Audit)

Run the bundled cross-platform hardware audit script with your handheld connected over USB or wireless ADB:

- **Linux / macOS / Cloud VM:**
  ```bash
  ./scripts/adb_audit_rev41.sh
  ```
- **Windows PowerShell:**
  ```powershell
  .\scripts\adb_audit_rev41.ps1
  ```

The script:
1. Builds and installs `app-debug.apk` and `app-debug-androidTest.apk`.
2. Runs `Rev41CompanionMediaAndGpuDriverUiTest` on-device (confirming zero focusable nodes in `CompanionMediaTab` and `CompanionMiniPlayerStrip`, plus GPU Driver Manager filter/untagged/dialog states).
3. Verifies `OdinDeckMediaNotificationListener` registration and SurfaceFlinger Vulkan/GLES GPU detection.
4. Injects touch taps on the secondary companion display while sending `KEYCODE_DPAD_RIGHT` to the main screen, failing immediately if `dumpsys window windows` (`mCurrentFocus`) ever shifts to `SecondaryDisplayActivity`.

---

## 3. Troubleshooting

- **Notification Access toggle is grayed out:** Sideloaded APKs on Android 13+ require **App Info → ⋮ → Allow restricted settings** once before Android unlocks Notification Access.
- **Headless ▶ Play doesn't start Spotify after a reboot:** Android clears the last-active media button receiver on reboot until a music app runs once. Tap the automatic **Open Spotify** fallback button that appears after 1.5s; subsequent background resumes will work headlessly.
- **Active emulator shows up in Media controls:** OdinDeck automatically filters out the currently active game/emulator package. If a standalone emulator registers a different service package, tap **Switch Source** to pick Spotify.
- **No drivers appear for my GPU:** Check the GPU Detection Banner at the top of **GPU Driver Manager**. Non-Adreno GPUs (Mali/Immortalis) hide incompatible AdrenoTools builds by default—toggle **Show Untagged / Experimental** to inspect raw releases.
- **GitHub API 403 rate-limit warning:** Wait for the hourly window reset or disable unused feeds; normal refreshes send `If-None-Match` ETags and receive `304 Not Modified` without consuming quota.
