# VITURE Beast XR Plugin & External Monitor Setup Guide

Connect **VITURE Beast XR glasses** or any **USB-C / HDMI monitor or TV** to **OdinDeck** (`v1.3.5+`). OdinDeck automatically detects external displays, routes games and emulators onto the big screen, optionally enables **10-Foot Couch Mode TV Scaling**, and pairs with the standalone **VITURE Beast XR Plugin APK** (`dev.odindeck.plugin.viturebeast`) over Android's bound-service AIDL bridge (`dev.odindeck.PLUGIN`) for full XR controls.

---

## How the Pieces Fit Together

- **OdinDeck Core (`dev.odindeck.launcher`):** Watches Android's `DisplayManager` and USB devices (no extra permission needed). When you plug in a USB-C monitor, TV, or VITURE Beast glasses (USB Vendor ID `0x35CA`, Product IDs `0x1201`, `0x1211`, `0x1221`), OdinDeck classifies the display, routes launched games/emulators/Artemis to it, and turns your handheld's built-in screen into either **Pure OLED Black** (tap to wake) or the **Companion Deck**.
- **VITURE Beast XR Plugin (`dev.odindeck.plugin.viturebeast`):** A separate, lightweight companion APK that OdinDeck discovers and binds automatically via `dev.odindeck.PLUGIN` (Protocol v1). Keeping it in a separate APK lets OdinDeck stay 100% MIT open source while supporting proprietary XR hardware controls.
- **Hardware Backing Mode (`ADAPTER_FALLBACK` vs. `VITURE_SDK`):**
  - Out of the box, the plugin runs in **`ADAPTER_FALLBACK`** mode: it detects USB attach/detach of VITURE Beast glasses automatically, tracks all XR state cleanly, drives the **2D / 3D SBS Pre-Launch Popup** (with auto-revert on exit), switches **UltraWide 32:9** Apollo streaming profiles, and exposes all **Quick Console (`Start`) XR Controls** without crashing.
  - To send live low-level hardware commands (electrochromic lens dimming, 3DoF firmware switching, hardware 3D SBS switching, live IMU pitch sensor feed) directly to the glasses, you can optionally bundle the official proprietary VITURE Android SDK `.aar` into a local plugin build (see **Optional: Enabling Live VITURE SDK Hardware Control** below).

---

## Before You Start (Checklist)

- **OdinDeck `v1.3.0+`** installed on your handheld (AYN Odin 3 Pro, AYN Thor Pro, or another USB-C DisplayPort Alt-Mode Android handheld).
- **VITURE Beast XR glasses** (or a USB-C / HDMI monitor or TV + USB-C hub/cable that supports video out).
- **The `viture-beast-plugin` APK** (`viture-beast-plugin-release.apk` or `viture-beast-plugin-debug.apk`), built from this repository or downloaded from the GitHub Actions workflow artifact (`odindeck-apk-<run_number>`).
- *(Optional, for UltraWide 32:9 PC streaming)* **PC Streaming** already set up with Apollo/Sunshine and Artemis (see [PC Streaming Setup Guide](pc-streaming.md)).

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
   `dev.odindeck.plugin.viturebeast • v1.2.0 • Bound`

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
   - **Auto-Transparency (Glance-Down):** Turn **On** if you want the glasses' electrochromic lenses to switch to transparent automatically when you look down while in **Anchor (3DoF)** mode (a live pitch readout appears directly below the toggle when glasses are connected, automatically falling back from Pose to Raw IMU after 2 seconds on older Beast firmware):
     - **Trigger Pitch:** Choose **`-15°`** (slight nod down), **`-22°`** *(default, balanced)*, or **`-30°`** (deliberate look down). Looking back up by `8°` (hysteresis band) restores your saved dimming level cleanly without flickering.
     - **Debounce:** Choose **`150 ms`** (snappy), **`250 ms`** *(default)*, or **`400 ms`** (ignores quick head bobs).

### Step 4 — Mark Any Extra Games as 3D SBS Capable (Optional)
OdinDeck treats **Nintendo 3DS (`3ds`, `n3ds`)** and **Virtual Boy (`vb`)** games as **3D-capable automatically**.
- To enable the 2D vs. 3D SBS launch popup for any other game (for example, a PC game with ReShade Depth3D or a stereoscopic emulator title):
  1. Highlight the game tile and press **`X`** (or long-press) to open **Quick Actions**.
  2. Toggle **3D SBS Capable** **On**.

### Step 5 — Use Quick Console XR Controls Anytime
Whenever your VITURE Beast glasses are plugged in and bound, pressing **`Start`** opens the Right **Quick Console** with a contextual **VITURE Beast Controls** card (hidden automatically when glasses are unplugged):
- **3DoF Mode:** Cycles through **0DoF → Anchor → Smooth Follow** (all running in Beast Native Mode so Display Size and Distance stay active in every mode).
- **3D SBS (3840×1080):** Manually toggle Side-by-Side 3D mode on or off.
- **UltraWide 32:9:** Toggle the 32:9 aspect mode and Apollo UltraWide PC streaming profile.
- **Recenter Anchor:** Appears while in **Anchor** mode (also triggered anytime in Anchor mode by pressing the dedicated physical **bottom-right button** below the right joystick on the AYN Odin 3 Pro—its Back function is disabled in OdinDeck so it only recenters Anchor). Recenters hardware 3DoF and updates the Auto-Transparency pitch baseline.
- **Auto-Transparency (Glance-Down):** Toggle automatic glance-down electrochromic transparency on or off directly from Quick Console (runs only in **Anchor** mode and adjusts automatically when you recenter).
- **Instant Clear Lenses / Restore Lens Tint:** 1-tap toggle right next to Dimming to clear the electrochromic lenses immediately or restore your saved dimming level.
- **Display Size (`−` / `+`):** Step cleanly through Beast's 5 native virtual screen sizes (**Small**, **Medium**, **Large**, **Extra**, **Ultra**).
- **Distance (`−` / `+`):** Adjust virtual screen depth across Beast's full **`1`–`10`** range.
- **Dimming (`−` / `+`):** Adjust electrochromic lens tint across Beast's **`0`** (clear) to **`8`** (darkest) levels. Shows **`Dimming (Cleared)`** while Instant Clear is active and **`Dimming (Auto-Transparent)`** while Glance-Down Transparency is active.
- **Handheld Screen:** 1-tap live toggle between **`Pure OLED Black`** and **`Companion Deck`** (also shown whenever any standard USB-C/HDMI external monitor or TV is connected).

---

## Optional: Enabling Live VITURE SDK Hardware Control (Local Build)

Because the official VITURE Android SDK is proprietary, it is **not** committed to this MIT repository. If you have the official VITURE Android SDK `.aar` / `.jar` and want direct hardware control instead of `ADAPTER_FALLBACK`:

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

Run through these six checks in order:

1. **Test 1 — Plugin Discovery & AIDL Binding (No Glasses Needed Yet):**
   - Open **Settings → Plugins** → **External APK Plugins**.
   - **Expected result:** `VITURE Beast XR` appears with toggle **On** and status **`dev.odindeck.plugin.viturebeast • v1.2.0 • Bound`** (not `Error` or `Disconnected`).
2. **Test 2 — USB & Display Detection:**
   - Plug your VITURE Beast glasses (or USB-C monitor) into your handheld's USB-C port.
   - Open **Settings → Dual-Screen & XR** and tap **Refresh** on **Detected Displays**.
   - **Expected result:** A second display appears with role **`EXTERNAL_DISPLAY`** and the glasses' resolution (e.g., `1920x1080` or `1920x1200`).
3. **Test 3 — Contextual Quick Console XR Card:**
   - With glasses plugged in, press **`Start`** to open the **Quick Console**.
   - **Expected result:** The **VITURE Beast Controls** section appears. Tap **3DoF Mode** and verify the label cycles strictly (`0DoF` → `Anchor` → `Smooth Follow`), and tap **`+` / `−`** on Display Size, Distance, and Dimming to confirm values update immediately.
   - Unplug the glasses and press **`Start`** again.
   - **Expected result:** The **VITURE Beast Controls** section disappears cleanly.
4. **Test 4 — External Display Game Routing & Handheld Blackout:**
   - With **Auto-Route to External Display** turned **On** and **Handheld Screen Mode** set to **Pure OLED Black**, launch any emulator or game.
   - **Expected result:** The game opens on your glasses/external display while your handheld's built-in screen turns pure OLED black. Tap the black handheld screen once and confirm it switches to the **Companion Deck** (and back again via Quick Console).
5. **Test 5 — 2D-Default + 3D SBS Pre-Launch Popup & Auto-Revert:**
   - With glasses connected, select a **Nintendo 3DS** game (or any game toggled **3D SBS Capable** via **`X`**) and press **`A`**.
   - **Expected result:** The **Choose Display Mode** dialog appears with **`Launch in 2D (Default)`** focused first, **`Launch in 3D SBS (3840×1080)`** below it, and **`Remember choice for this game`** at the bottom.
   - Choose **Launch in 3D SBS (3840×1080)**, then exit the game back to OdinDeck.
   - **Expected result:** Returning to OdinDeck automatically reverts 3D SBS back to 2D so your launcher UI stays sharp and readable.
6. **Test 6 — UltraWide 32:9 PC Streaming (Optional):**
   - Create an Apollo app entry on your PC named something containing `32:9`, `UltraWide`, or `VITURE` (configured for `3840×1080` or `3840×1200`).
   - Enable **UltraWide 32:9** in the Quick Console (`Start`) or **Settings → Dual-Screen & XR**, then launch a PC game.
   - **Expected result:** OdinDeck routes the Artemis launch to your UltraWide Apollo profile automatically and restores standard aspect mode when you exit.

---

## Troubleshooting

- **"No external plugin APKs installed" in Settings → Plugins:**
  - Confirm you installed `viture-beast-plugin-*.apk` on the same Android user profile as OdinDeck, then tap **Refresh External Plugins**.
- **Plugin shows `Error: Unsupported protocol version`:**
  - Your OdinDeck APK and VITURE Beast Plugin APK are from mismatched builds. Install both APKs from the same release or GitHub Actions build.
- **Plugin shows `Bound`, but the Quick Console XR card does not appear when glasses are plugged in:**
  - The Quick Console XR card only renders when the plugin detects an attached USB device matching VITURE Vendor ID `0x35CA` and Product ID `0x1201`, `0x1211`, or `0x1221`.
  - Make sure you are using a **data + video USB-C cable** (charge-only cables do not expose USB devices or DisplayPort Alt-Mode).
  - Verify your glasses' USB VID/PID via `adb shell lsusb` or a USB Device Info app. If a newer VITURE hardware revision uses a different PID, add that PID to `VITURE_PRODUCT_IDS` in `VitureHardwareAdapter.kt` and `UsbDisplayDetector.kt`.
- **Quick Console toggles update on screen, but the glasses' physical lenses/3DoF don't change:**
  - This is expected in default **`ADAPTER_FALLBACK`** mode (no proprietary VITURE SDK `.aar` bundled). Follow **Optional: Enabling Live VITURE SDK Hardware Control** above to bundle the official VITURE Android SDK locally.
- **Games still launch on the handheld screen instead of the external display:**
  - Confirm **Auto-Route to External Display** is turned **On** under **Settings → Dual-Screen & XR**.
  - Check **Detected Displays** to confirm your monitor/glasses are classified as `EXTERNAL_DISPLAY` (not `VIRTUAL_OVERLAY`). Note that a few Android apps ignore Android's `ActivityOptions.setLaunchDisplayId()` and force themselves onto Display `#0`; Android's built-in Desktop Mode / External Display setting in **Android Device Settings** can help for stubborn apps.
- **3D SBS popup never appears for a game:**
  - Only `3ds`, `n3ds`, and `vb` games prompt by default. Press **`X`** on any other game and toggle **3D SBS Capable** **On**.
  - If you previously checked **Remember choice for this game**, OdinDeck skips the dialog automatically for that title.
