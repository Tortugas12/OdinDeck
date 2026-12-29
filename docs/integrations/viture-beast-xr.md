# VITURE Beast XR Plugin & External Monitor Setup Guide

Connect **VITURE Beast XR glasses** or any **USB-C / HDMI monitor or TV** to **OdinDeck** (`v2.0.0+`). OdinDeck automatically detects external displays, routes games and emulators onto the big screen, optionally enables **10-Foot Couch Mode TV Scaling**, and pairs with the standalone **VITURE Beast XR Plugin APK** (`dev.odindeck.plugin.viturebeast`) over Android's bound-service AIDL bridge (`dev.odindeck.PLUGIN`) for full XR controls.

---

## How the Pieces Fit Together

- **OdinDeck Core (`dev.odindeck.launcher`):** Watches Android's `DisplayManager` and USB devices (no extra permission needed). When you plug in a USB-C monitor, TV, or VITURE Beast glasses (USB Vendor ID `0x35CA`, Product IDs `0x1201`, `0x1211`, `0x1221`), OdinDeck classifies the display, routes launched games/emulators/Artemis to it, and turns your handheld's built-in screen into either **Pure OLED Black** (tap to wake) or the **Companion Deck**.
- **VITURE Beast XR Plugin (`dev.odindeck.plugin.viturebeast`):** A separate, lightweight companion APK that OdinDeck discovers and binds automatically via `dev.odindeck.PLUGIN` (Protocol v1). Keeping it in a separate APK lets OdinDeck stay 100% GPLv3 open source while supporting proprietary XR hardware controls.
- **Hardware Backing Mode (`ADAPTER_FALLBACK` vs. `VITURE_SDK`):**
  - Out of the box, the plugin runs in **`ADAPTER_FALLBACK`** mode: it detects USB attach/detach of VITURE Beast glasses automatically, tracks all XR state cleanly, drives the **2D / 3D SBS Pre-Launch Popup** (with auto-revert on exit), switches **UltraWide 32:9** Apollo streaming profiles, and exposes all **Quick Console (`Start`) XR Controls** without crashing.
  - To send live low-level hardware commands (electrochromic lens dimming, 3DoF firmware switching, hardware 3D SBS switching, live raw IMU pitch & `X / Y / Z` sensor feed, and hardware-button state sync) directly to the glasses, bundle the official proprietary VITURE XR Glasses C SDK into a local plugin build (see **Optional: Enabling Live VITURE SDK Hardware Control** below).

---

## Before You Start (Checklist)

- **OdinDeck `v2.0.0+`** installed on your handheld (AYN Odin 3 Pro, AYN Thor Pro, or another USB-C DisplayPort Alt-Mode Android handheld).
- **VITURE Beast XR glasses** (or a USB-C / HDMI monitor or TV + USB-C hub/cable that supports video out).
- **The `viture-beast-plugin` APK** (`viture-beast-plugin-release.apk` or `viture-beast-plugin-debug.apk`), built from this repository or downloaded from the GitHub Actions workflow artifact (`odindeck-apk-<run_number>`).
- *(Optional, for UltraWide 32:9 PC streaming)* **PC Streaming** already set up with Apollo/Sunshine and Artemis (configured in **Settings → Streaming**).

---

## Step-by-Step Setup

### Step 1 — Install the VITURE Beast XR Plugin APK
You only need to install the plugin APK once. It has **no home-screen launcher icon**—it runs silently as a background service whenever OdinDeck binds to it.

1. Download or copy `viture-beast-plugin-release.apk` (or `-debug.apk`) onto your handheld.
2. Tap the APK in your file manager and allow **Install unknown apps** if Android prompts you, **or** install it from a computer via ADB:
   ```bash
   adb install -r viture-beast-plugin-release.apk
   ```
3. You do **not** need to open the plugin app manually.

### Step 2 — Verify the Plugin Is Bound Inside OdinDeck
1. Open **OdinDeck** and press **`Start`** to open the Right **Quick Console**.
2. Select **OdinDeck Settings** → **Plugins**.
3. Scroll down to **External APK Plugins (`dev.odindeck.PLUGIN`)**.
4. Tap **Refresh External Plugins** if the plugin does not appear immediately.
5. Confirm **VITURE Beast XR** is listed with its toggle switched **On** and its status line reads:
   `dev.odindeck.plugin.viturebeast • v1.5.0 • Bound`

### Step 3 — Configure External Display & XR Settings
1. In **OdinDeck Settings**, open **Dual-Screen & XR** from the left rail.
2. Check **Detected Displays** at the top (plug in your glasses or monitor and tap **Refresh**).
   - Your external screen or glasses should appear as **`EXTERNAL_DISPLAY`** alongside `#0` (`MAIN`).
3. Scroll down to the **External Monitor & XR** section and configure these options:
   - **Auto-Route to External Display:** Turn **On** so emulators and Artemis launch directly onto your glasses, monitor, or TV instead of the handheld screen.
   - **10-Foot Couch Mode TV Scaling:** Turn **On** if you also dock to a living-room TV (activates larger TV-friendly UI scaling automatically when a TV/HDMI 4K 16:9 display is detected).
   - **Handheld Screen Mode (external active):** Choose what your handheld's built-in screen shows while a game is running on the external display:
     - **Pure OLED Black** *(recommended for OLED handhelds & battery life — tap the screen anytime to wake/switch)*
     - **Companion Deck** *(shows the 4-card Artwork / Telemetry / RA / Controls deck on your handheld screen)*
   - **UltraWide 32:9 Mode:** Toggle **On** if you want PC streaming via Apollo/Artemis to launch your 32:9 UltraWide Apollo profile when glasses are connected.
   - **Apollo 32:9 App UUID:** Leave blank for **Auto-detect** (OdinDeck automatically looks for an Apollo app whose name contains `32:9`, `ultrawide`, or `viture`), or paste a specific Apollo App UUID manually.
   - **Auto-Transparency (Glance-Down):** Turn **On** if you want the glasses' electrochromic lenses to clear automatically when you look down while in **Anchor (3DoF)** mode. Glance-down pitch evaluation always runs locally inside the plugin service, while the 20 Hz Binder IMU diagnostic stream is gated on only while **Settings → External & XR** is open. Directly below the toggle, OdinDeck displays a live diagnostic readout showing **`Pitch`**, **`center`**, and filtered raw **`X`**, **`Y`**, and **`Z`** accelerometer axes (sampled directly from Beast's raw IMU in the `(Y, Z)` sagittal plane, immune to side-to-side head tilt):
     - **Trigger Pitch:** Choose **`-15°`** (slight nod down), **`-22°`** *(default, balanced)*, or **`-30°`** (deliberate look down). Looking back up by `8°` (hysteresis band) restores your saved dimming level cleanly without flickering.
     - **Debounce:** Choose **`150 ms`** (snappy), **`250 ms`** *(default)*, or **`400 ms`** (ignores quick head bobs).

### Step 4 — Mark Any Extra Games as 3D SBS Capable (Optional)
OdinDeck treats **Nintendo 3DS (`3ds`, `n3ds`)** and **Virtual Boy (`vb`)** games as **3D-capable automatically**.
- To enable the 2D vs. 3D SBS launch popup for any other game (for example, a PC game with ReShade Depth3D or a stereoscopic emulator title):
  1. Highlight the game tile and press **`X`** (or long-press) to open **Quick Actions**.
  2. Toggle **3D SBS Capable** **On**.

### Step 5 — Use Quick Console XR Controls Anytime
Whenever your VITURE Beast glasses are plugged in and bound, pressing **`Start`** opens the Right **Quick Console** with a contextual **VITURE Beast Controls** card (hidden automatically when glasses are unplugged):
- **Floating 3DoF:** 1-tap switch between **Anchor** (floating spatial screen pinned in mid-air via Beast native 3DoF) and **0DoF**.
- **3D SBS Depth (`−` / `+`):** Appears whenever **3D SBS** is active; steps OdinDeck's single-tree stereo launcher parallax across **Off / Low / Med / High** with your controller.
- **3DoF Mode:** Cycles through **0DoF → Anchor → Smooth Follow** (all running in Beast Native Mode so Display Size and Distance stay active in every mode; hardware-button mode changes on the glasses also sync back automatically).
- **3D SBS (3840×1080):** Manually toggle Side-by-Side 3D mode on or off.
- **UltraWide 32:9:** Toggle the 32:9 aspect mode and Apollo UltraWide PC streaming profile.
- **Recenter Anchor:** Appears while in **Anchor** mode (also triggered anytime in Anchor mode by pressing **`L3 + R3`** together—even over dialogs, drawers, Settings, or active video playback—so **`Back`** remains a dedicated Back button everywhere). Recenters hardware 3DoF and updates the Auto-Transparency pitch baseline.
- **Auto-Transparency (Glance-Down):** Toggle automatic glance-down electrochromic transparency on or off directly from Quick Console (runs only in **Anchor** mode and adjusts automatically when you recenter).
- **Instant Clear Lenses / Restore Lens Tint:** 1-tap toggle right next to Dimming to clear the electrochromic lenses immediately or restore your saved dimming level.
- **Display Size (`−` / `+`):** Step cleanly through Beast's 5 native virtual screen sizes (**Small**, **Medium**, **Large**, **Extra**, **Ultra**).
- **Distance (`−` / `+`):** Adjust virtual screen depth across Beast's full **`1`–`10`** range.
- **Dimming (`−` / `+`):** Adjust electrochromic lens tint across Beast's **`0`** (clear) to **`8`** (darkest) levels. Shows **`Dimming (Cleared)`** while Instant Clear is active and **`Dimming (Auto-Transparent)`** while Glance-Down Transparency is active.
- **Handheld Screen:** 1-tap live toggle between **`Pure OLED Black`** and **`Companion Deck`** (also shown whenever any standard USB-C/HDMI external monitor or TV is connected).

### Step 6 — Wear Detection Auto-Flip & Auto-2D Game Handoff
- **Auto-Flip to Handheld When Glasses Removed:** Enabled by default under **Settings → Dual-Screen & XR**. When you take your VITURE Beast glasses off while browsing (leaving USB-C connected), OdinDeck waits **1.5 seconds** (ignoring quick nose adjustments) and flips the main launcher onto your handheld screen. Put the glasses back on and OdinDeck returns to the glasses after **400 ms**. Running games are left completely untouched.
- **2D ↔ SBS Game Handoff:** If you browse OdinDeck in **3D SBS**, launching any 2D game automatically switches the glasses back to **2D (1200p)** and restores **3D SBS** when you exit back to OdinDeck. Using the handheld Companion Deck or companion apps mid-game never switches display modes.
- **Wear Detection Requirement:** Hardware wear status uses `VITURE_CALLBACK_ID_WEAR_STATUS` and `xr_device_provider_get_wear_status`, which require **VITURE Beast updated firmware** (via `viture.com/firmware/update`) and **VITURE XR Glasses SDK v2.4.2+ (Oct 28, 2026 or newer)**. On older SDKs/firmware, the plugin compiles and runs safely with Wear Detection marked *Requires Beast firmware & SDK update* in Settings—simply point `vitureSdkDir` at the updated SDK and rebuild `:viture-beast-plugin:assembleDebug`.

---

## Optional: Enabling Live VITURE SDK Hardware Control (Local Build)

Because the official VITURE Android SDK is proprietary, it is **not** committed to this GPLv3 repository. If you have the official VITURE XR Glasses C SDK (`v2.4.3+`) and want direct hardware control instead of `ADAPTER_FALLBACK`:

1. Extract the official **VITURE XR Glasses SDK for Android** (`include/viture_glasses_provider.h` and `android/arm64-v8a/libglasses.so`) to a local folder (kept outside Git).
2. Add `vitureSdkDir=/path/to/VITURE_XR_Glasses_SDK_for_Android` to `local.properties` (gitignored) or pass `-PvitureSdkDir=...` to Gradle.
3. Gradle automatically enables the CMake JNI bridge (`plugins/viture-beast-plugin/src/main/cpp/viture_beast_jni.cpp`) and packages `libglasses.so` into `:viture-beast-plugin`.
4. Rebuild and install `:viture-beast-plugin`:
   ```bash
   ./gradlew :viture-beast-plugin:assembleDebug
   adb install -r plugins/viture-beast-plugin/build/outputs/apk/debug/viture-beast-plugin-debug.apk
   ```

---

## How to Test & Verify It's Working

Run through these seven checks in order:

1. **Test 1 — Plugin Discovery & AIDL Binding (No Glasses Needed Yet):**
   - Open **Settings → Plugins** → **External APK Plugins**.
   - **Expected result:** `VITURE Beast XR` appears with toggle **On** and status **`dev.odindeck.plugin.viturebeast • v1.5.0 • Bound`** (not `Error` or `Disconnected`).
2. **Test 2 — USB & Display Detection:**
   - Plug your VITURE Beast glasses (or USB-C monitor) into your handheld's USB-C port.
   - Open **Settings → Dual-Screen & XR** and tap **Refresh** on **Detected Displays**.
   - **Expected result:** A second display appears with role **`EXTERNAL_DISPLAY`** and the glasses' resolution (e.g., `1920x1080` or `1920x1200`).
3. **Test 3 — Contextual Quick Console XR Card & Hardware Recenter:**
   - With glasses plugged in, press **`Start`** to open the **Quick Console** and switch **3DoF Mode** to **Anchor**.
   - Press **`L3 + R3`** together (clicking both thumbsticks simultaneously).
   - **Expected result:** OdinDeck recenters immediately without opening Apps or Media drawers and displays the **`XR Anchor Recentered`** toast while updating the `center:` value in **Settings → Dual-Screen & XR**. Pressing **`Back`** remains a dedicated Back button.
4. **Test 4 — Auto-Transparency & Live `X / Y / Z` Sensor Readout:**
   - In **Anchor** mode, open **Settings → Dual-Screen & XR** and watch the status line below **Auto-Transparency (Glance-Down)**.
   - **Expected result:** Live `Pitch`, `center`, and `X / Y / Z` values update continuously. Looking down by `22°+` clears the lenses cleanly; tilting your head side-to-side (`X`) does **not** false-trigger; looking back up restores your saved tint.
5. **Test 5 — External Display Game Routing & Handheld Blackout:**
   - With **Auto-Route to External Display** turned **On** and **Handheld Screen Mode** set to **Pure OLED Black**, launch any emulator or game.
   - **Expected result:** The game opens on your glasses/external display while your handheld's built-in screen turns pure OLED black. Tap the black handheld screen once to switch to the **Companion Deck**.
6. **Test 6 — 2D-Default + 3D SBS Pre-Launch Popup & Auto-Revert:**
   - With glasses connected, select a **Nintendo 3DS** game (or any game toggled **3D SBS Capable** via **`X`**) and press **`A`**.
   - **Expected result:** The **Choose Display Mode** dialog appears with **`Launch in 2D (Default)`** focused first. Choosing **3D SBS** switches modes and exiting reverts back to 2D automatically.
7. **Test 7 — UltraWide 32:9 PC Streaming (Optional):**
   - Enable **UltraWide 32:9** in the Quick Console (`Start`) or **Settings → Dual-Screen & XR**, then launch a PC game to confirm Apollo's 32:9 profile launches and standard aspect restores on exit.

---

## Troubleshooting

- **"No external plugin APKs installed" in Settings → Plugins:**
  - Confirm you installed `viture-beast-plugin-*.apk` on the same Android user profile as OdinDeck, then tap **Refresh External Plugins**.
- **Plugin shows `Error: Unsupported protocol version`:**
  - Your OdinDeck APK and VITURE Beast Plugin APK are from mismatched builds. Install both APKs from the same build.
- **Auto-Transparency doesn't trigger when looking down:**
  - Confirm **3DoF Mode** is set to **Anchor** (Auto-Transparency intentionally stays off in `0DoF` and `Smooth Follow`).
  - Open **Settings → Dual-Screen & XR** and check the live `Pitch`, `center`, and `X / Y / Z` readout while looking straight ahead vs. looking down at your handheld. Press **Recenter Anchor** while looking straight ahead to set a fresh baseline, and confirm `Pitch` moves **more negative** than `center` when you look down.
- **`L3 + R3` opens Apps or Media instead of recentering:**
  - Confirm **3DoF Mode** is set to **Anchor** and the glasses are connected. While Anchor is active, `L3` and `R3` fire on release so pressing both together immediately recenters without opening either drawer. Use **`Back`** to navigate back anywhere in OdinDeck.
- **Wear Detection shows `Requires Beast firmware & SDK update`:**
  - Update your VITURE Beast firmware, download VITURE XR Glasses SDK **v2.4.2+**, point `vitureSdkDir` in `local.properties` to it, and rebuild/reinstall `:viture-beast-plugin`.
- **3D SBS UI appears stretched instead of stereoscopic:**
  - OdinDeck only engages `SbsStereoViewport` once Android reports a double-wide external display (`3840×1080` or `3840×1200`). Toggle **3D SBS** off and back on, or verify your USB-C cable/port supports full DP Alt-Mode bandwidth.
- **Quick Console toggles update on screen, but the glasses' physical lenses/3DoF don't change:**
  - This is expected in default **`ADAPTER_FALLBACK`** mode (no proprietary VITURE SDK bundled). Follow **Optional: Enabling Live VITURE SDK Hardware Control** above.

---

## Automatic 3D SBS Connect Default, Disconnect Grace & Return-to-Mode

- **Dedicated 3D SBS XMB Stages:** In `3840×1080` / `3840×1200` 3D SBS mode, **Home** & **Systems** render on the curved 3D carousel (`XrSpatialCarouselStage`), **All Games** & **System Catalog** render on the 3D XMB ribbon (`XrSpatialXmbStage`), **Media (Jellyfin)** renders on the 3D poster XMB stage (`SpatialMediaStage`), and **Discover (Seerr & Redump Importer)** renders on its dedicated 3D XMB stage (`SpatialDiscoverStage` with floating 3D poster and list ribbons, `HUD_ANCHOR` pills, and `SbsDepthPlane.OVERLAY` filter bars and detail sheets).
- **Connect Default:** Plugging in VITURE Beast XR glasses with **Default to 3D SBS on Glasses Connect** enabled automatically activates **3D SBS (`3840×1080`) + Anchored (`3DoF`)** mode.
- **Zero-Flicker Mode Switches:** Switching `3D SBS` or `UltraWide 32:9` holds the external display session for up to **5 seconds** (3 seconds on physical unplug or temple-button toggles) so the momentary USB-C DisplayPort EDID renegotiation does not flash your handheld screen back to the primary launcher.
- **One-Click Launch & Exact Mode Restore:** Launching any game, emulator, App Drawer app, Media Drawer app, Streaming app, or built-in Jellyfin video automatically exits 3D SBS in a singleton coordinator, launches directly onto the 2D glasses display in one click, and restores the exact display mode (`3D SBS`, `2D`, or `UltraWide 32:9` + `3DoF` mode) you were using when you return to OdinDeck.
- **Monotonic Display-ID Handoff & Anti-Mirroring Watchdog:** Android increments the external display ID (`#1 → #2 → … → #12`) on every 2D ↔ 3D SBS EDID renegotiation or physical replug. OdinDeck now evicts any stale display-bound `ExternalMainActivity` before launching onto the new display ID, guards against Display #0 reparenting, and runs a 700 ms attach watchdog with automatic `ExternalMainPresentation` fallback so Display #0 never mirrors 2D onto SBS glasses.
- **Wear-Sensor & SBS-to-2D Launch Hardening:**
  - **Wear Auto-Flip Default Off + Live-Callback Guard:** `xrWearAutoFlipEnabled` now defaults to `false`, and `viture_beast_jni.cpp` ignores the static initial `xr_device_provider_get_wear_status() == 0` USB-open poll until a live `WEAR_STATUS` hardware callback actually fires—eliminating the 17ms post-launch `ExternalMainActivity` teardown that caused Android to mirror 2D onto `3840×1080` SBS glasses on replug.
  - **Single-Authoritative Pre-Launch SBS → 2D Switch:** `XrSessionController.prepareSbsBeforeLaunch()` triggers whenever the physical external display (`3840×1080`) disagrees with the game's target mode (even if `xrState.isConnected` is stale) and waits strictly for a **new** 2D display ID before calling `startActivity()`. `VitureBeastPluginService.onLifecycleEvent(GAME_LAUNCHED)` no longer calls `hardware.set3dSbs()` asynchronously after launch, preventing mid-launch display disconnects that reparented emulators onto Display #0.
  - **Multi-Display Exit Watcher & Telemetry:** Removed the older Display #0 `MainActivity` resumed heuristic that false-triggered on Android 15 handhelds, verified live display IDs in `resolveGameLaunchDisplayId()`, and added `OdinDeckDisplay` / `OdinDeckXr` logcat telemetry.
