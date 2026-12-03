# AYN Thor Dual-Screen Companion Setup & Testing Guide

The **Dual-Screen Companion** plugin (`v1.2.0+`) turns the **AYN Thor Pro**'s bottom 3.92" OLED display (or another attached secondary display) into a live, zero-root console companion while automatically yielding the bottom screen whenever you launch dual-screen emulators like Nintendo DS, 3DS, or Wii U.

On single-screen handhelds like the **AYN Odin 3 Pro**, the companion automatically stays idle with zero overhead unless a secondary display is detected.

---

## What It Does

- **Live Browsing Inspector:** While you browse your library on the top screen, the bottom OLED displays the highlighted game's cover art, system/source details, playtime, favorite status, and touch quick-actions.
- **4-Card Swipeable In-Game Companion Deck:** Once a game is running on the top screen, swipe horizontally across four OLED-friendly cards on the bottom screen:
  1. **Artwork:** Muted true-black cover art with optional **OLED Anti-Burn-In Pixel Shift**.
  2. **Telemetry:** Live zero-root device telemetry (battery, temperature, memory) and live RetroArch session status.
  3. **RA:** RetroAchievements progress and unearned achievements for the current game.
  4. **Controls:** Touch controls for **RetroArch UDP** (`Save State`, `Load State`, `Slot -/+`, `Fast Forward`, `Screenshot`, `Pause`, `Menu`) and PC streaming quick hotkeys.
- **Automatic Dual-Screen Emulator Yield:** Automatically steps aside when launching `NDS`, `DS`, `3DS`, `N3DS`, or `WIIU` titles (Azahar, Lime3DS, Citra, melonDS, DraStic, Cemu) so the emulator can use both screens natively—plus support for custom package or system exclusions.
- **1-Tap OLED Blackout:** Toggle **Blackout Bottom Screen** / **Wake Bottom Screen** anytime from the Right **Quick Console** (`Start`), or enable automatic idle blackout.

---

## What You Need

- An **AYN Thor Pro** (or an Android handheld connected to a secondary display).
- The **Dual-Screen Companion** plugin enabled in OdinDeck under **Settings → Plugins** (enabled by default in `v1.2.0+`).
- *(Optional, for RetroArch in-game controls & live status)* **RetroArch** installed with **Network Commands** enabled on UDP port **`55355`**.

---

## Step-by-Step Setup

### 1. Verify Display Detection in OdinDeck
1. Press **`Start`** → **OdinDeck Settings** → **Dual-Screen Companion**.
2. Check the **Detected Displays** card at the top (tap **Refresh** if you just connected a display).
   - On the **AYN Thor Pro**, you should see Display `#0` (`MAIN`) and your secondary OLED listed as **`BUILTIN_COMPANION`** (e.g., `1240x1080 @ 60Hz`).
3. Leave **Companion Display Override** set to **Auto (Built-in Companion)** unless you want to pin the companion to a specific external display ID.

### 2. Configure OLED Protection & Launch Behavior
In **Settings → Dual-Screen Companion**, set your preferred defaults:
- **Auto-Launch Companion on Secondary Screen:** Keep **On** so the bottom screen wakes automatically with OdinDeck.
- **OLED Anti-Burn-In Pixel Shift:** Keep **On** to subtly shift static artwork and HUD elements on the bottom OLED during long sessions.
- **Blackout Bottom Screen When Idle:** Turn **On** if you want the bottom OLED to go completely true-black when idle.

### 3. Enable RetroArch UDP Controls (Optional)
To use the **Controls** card (Save/Load State, Fast Forward, Screenshot, Pause, Menu) and live RetroArch status on the **Telemetry** card:

1. Open **RetroArch** on your handheld.
2. Go to **Settings → Network** (you may need **Settings → User Interface → Menu Item Visibility → Settings → Show 'Network'** enabled first).
3. Turn **Network Commands** **On** and confirm **Network Command Port** is set to **`55355`** (the default).
4. Return to RetroArch's **Main Menu → Configuration File → Save Current Configuration**.
5. In **OdinDeck → Settings → Dual-Screen Companion**, confirm **RetroArch UDP Network Command Port** matches **`55355`** and tap **Save Port**.

### 4. Add Custom Auto-Yield Exclusions (Optional)
OdinDeck already yields the bottom screen automatically for **NDS, DS, 3DS, N3DS, and Wii U** (Azahar, Lime3DS, Citra, melonDS, DraStic, and Cemu).
- If another app or emulator needs direct control of the bottom screen, enter its Android package name (e.g., `com.example.emu`) or system slug (e.g., `ps2`) under **Auto-Yield Systems & Packages** and tap **Add Auto-Yield Exclusion**.

---

## How to Test & Verify It's Working

Run through these five quick checks on your **AYN Thor Pro**:

1. **Test Display Detection:**
   - Open **Settings → Dual-Screen Companion** and tap **Refresh**.
   - Confirm your bottom screen appears with **`BUILTIN_COMPANION`** highlighted.
2. **Test Live Browsing Inspector:**
   - Return to **All Games** or **Systems** on the top screen and move focus across several games with the D-pad.
   - Confirm the bottom OLED updates live with each game's cover art and details.
3. **Test the 4-Card In-Game Deck & Quick Console Blackout:**
   - Launch any single-screen game (such as GBA, SNES, or PS1).
   - Confirm the bottom screen switches to the **In-Game Deck** and swipe horizontally through **Artwork → Telemetry → RA → Controls**.
   - Press **`Start`** on the launcher to open the Right **Quick Console**, tap **Blackout Bottom Screen**, confirm the bottom OLED turns completely black, and tap **Wake Bottom Screen** to restore it.
4. **Test RetroArch UDP Connection:**
   - While RetroArch is open in the background (or running a game), open **Settings → Dual-Screen Companion** and tap **Test RetroArch UDP**.
   - Confirm OdinDeck receives a live status reply on `127.0.0.1:55355` (rather than `No reply on 127.0.0.1:55355`), then test **Pause** or **Save State** from the **Controls** card during gameplay.
5. **Test Auto-Yield on DS / 3DS / Wii U:**
   - Launch a Nintendo DS or 3DS game (via melonDS, DraStic, Azahar, or Citra).
   - Confirm OdinDeck's companion yields the bottom screen cleanly so the emulator renders its own bottom screen without overlap.

---

## Troubleshooting

- **"Only primary display active" on an AYN Thor Pro:** Tap **Refresh** in **Settings → Dual-Screen Companion** and verify your bottom screen is turned on in AYN's system display settings. If it appears under a different display role, select it explicitly under **Companion Display Override**.
- **`Test RetroArch UDP` says "No reply on 127.0.0.1:55355":** RetroArch only listens on UDP `55355` while RetroArch is actively running and **Settings → Network → Network Commands** is saved **On**. Make sure you saved the RetroArch config and that the port number matches in both apps.
- **Companion overlaps a dual-screen emulator:** Add that emulator's exact package name (or system slug) under **Auto-Yield Systems & Packages** in **Settings → Dual-Screen Companion**.
- **Want to disable dual-screen completely:** Open **Settings → Plugins** and toggle **Dual-Screen Companion** **Off**.
