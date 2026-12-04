# AYN Thor Dual-Screen Companion Setup & Testing Guide

The **Dual-Screen Companion** plugin (`v1.2.0+`) turns the **AYN Thor Pro**'s bottom 3.92" OLED display (`1240×1080 @ 60Hz`)—or another secondary display—into a live, zero-root console companion while automatically yielding the bottom screen whenever you launch dual-screen emulators like Nintendo DS, 3DS, or Wii U.

On single-screen handhelds like the **AYN Odin 3 Pro**, the companion stays idle with zero overhead unless a secondary display is detected (or you activate Companion Deck mode while connected to an external monitor/XR glasses).

---

## How It Works Under the Hood

- **Zero Focus Stealing While Browsing:** While you navigate OdinDeck on the top screen (`BROWSING` mode), OdinDeck renders the bottom screen via a non-focusable `Presentation` window (`FLAG_NOT_FOCUSABLE`) so your D-pad and analog sticks stay locked on the top screen.
- **Persistent In-Game Deck:** When you launch a single-screen game (`IN_GAME` mode), OdinDeck hands off the bottom screen to `SecondaryDisplayActivity` so the companion stays alive while your emulator or Artemis runs on the top screen.
- **4-Card Swipeable In-Game Deck:** Swipe horizontally on the bottom OLED across four dark, OLED-safe cards:
  1. **Artwork:** True-black cover art with optional **OLED Anti-Burn-In Pixel Shift**.
  2. **Telemetry:** Live zero-root device telemetry (battery, temperature, memory) and live RetroArch status.
  3. **RA:** RetroAchievements progress and unearned achievements for the active game.
  4. **Controls:** Touch controls for **RetroArch UDP** (`Save State`, `Load State`, `Slot -/+`, `Fast Forward`, `Screenshot`, `Pause`, `Menu`) and PC streaming quick hotkeys.
- **Automatic Dual-Screen Emulator Yield:** Steps aside automatically for `NDS`, `DS`, `3DS`, `N3DS`, and `WIIU` titles (`Azahar`, `Lime3DS`, `Citra`, `melonDS`, `DraStic`, `Cemu`) plus any custom exclusions you add.

---

## Before You Start (Checklist)

- An **AYN Thor Pro** (or another Android handheld with a secondary display).
- **Dual-Screen Companion** toggled **On** in **Settings → Plugins** (enabled by default).
- *(Optional, for RetroArch in-game controls & live status)* **RetroArch** installed with **Network Commands** enabled on UDP port **`55355`**.
- *(Optional, for PC streaming shell hotkeys on the Controls card)* Root access enabled in [Root & Shizuku Guide](root-and-shizuku.md).

---

## Step-by-Step Setup

### Step 1 — Verify Your Bottom Screen Is Detected
1. Press **`Start`** → **OdinDeck Settings** → **Dual-Screen & XR**.
2. Look at the **Detected Displays** card at the top and tap **Refresh**.
3. On an **AYN Thor Pro**, confirm you see:
   - `#0 ... • MAIN` (your top 6" 1080p 120Hz display)
   - `#<id> ... • 1240x1080 @ 60Hz • BUILTIN_COMPANION` (your bottom 3.92" OLED)
4. Leave **Companion Display Override** set to **`Auto (Built-in Companion)`** unless you want to pin the companion to a specific display ID.

### Step 2 — Configure OLED Protection & Launch Behavior
Still in **Settings → Dual-Screen & XR**, set your preferred toggles:
- **Auto-Launch Companion on Secondary Screen:** Keep **On** so the bottom screen wakes automatically whenever OdinDeck opens.
- **OLED Anti-Burn-In Pixel Shift:** Keep **On** to gently nudge static artwork and HUD elements on the bottom OLED during long sessions.
- **Blackout Bottom Screen When Idle:** Turn **On** if you want the bottom OLED to rest in pure black when idle (you can always toggle blackout manually via **`Start`** → **Blackout Bottom Screen** / **Wake Bottom Screen**).

### Step 3 — Enable RetroArch UDP Controls (Optional)
Follow these exact steps inside **RetroArch** so the bottom-screen **Controls** card and **Telemetry** card can talk to RetroArch locally on `127.0.0.1:55355`:

1. Open **RetroArch** on your handheld.
2. If you don't see **Network** in RetroArch's Settings menu, first go to **Settings → User Interface → Menu Item Visibility → Settings** and turn **Show 'Network'** **On**.
3. Go to **Settings → Network**:
   - Turn **Network Commands** **On**.
   - Confirm **Network Command Port** is **`55355`**.
4. **Important:** Go to **Main Menu → Configuration File → Save Current Configuration** (if you skip this, RetroArch forgets the setting next time it closes).
5. Return to **OdinDeck → Settings → Dual-Screen & XR**, confirm **RetroArch UDP Network Command Port** is **`55355`**, and tap **Save Port**.

### Step 4 — Add Custom Auto-Yield Exclusions (Optional)
OdinDeck already yields the bottom screen automatically for **NDS, DS, 3DS, N3DS, and Wii U** (`org.azahar_emu.azahar`, `io.github.lime3ds.android`, `org.citra.citra_emu`, `org.citra.citra_emu.canary`, `me.magnum.melonds`, `me.magnum.melonds.nightly`, `me.magnum.melonds.dev`, `com.dsemu.drastic`, `info.cemu.cemu`).

If another app or emulator needs the bottom screen for itself:
1. In **Settings → Dual-Screen & XR**, scroll to **Auto-Yield Systems & Packages**.
2. Type the app's Android package name (e.g., `com.example.emu`) or console slug (e.g., `ps2`) into **Add Custom Package or System Slug**.
3. Tap **Add Auto-Yield Exclusion**. To remove it later, tap its **`Remove <entry>`** button below.

---

## How to Test & Verify It's Working

Run these five checks on your **AYN Thor Pro**:

1. **Test 1 — Display Detection:**
   - Open **Settings → Dual-Screen & XR** and tap **Refresh**.
   - **Expected result:** Two displays appear, with the bottom OLED highlighted as **`BUILTIN_COMPANION`**.
2. **Test 2 — Live Browsing Inspector (Zero Focus Loss):**
   - Go to **All Games** or **Systems** on the top screen and move across several game tiles with the D-pad or left stick.
   - **Expected result:** The bottom OLED updates live with each game's cover art, metadata, and playtime while gamepad focus stays solidly on the top screen.
3. **Test 3 — 4-Card In-Game Deck & 1-Tap OLED Blackout:**
   - Launch any single-screen game (for example, GBA, SNES, or PS1).
   - **Expected result:** The bottom screen switches to the **In-Game Deck**. Swipe left/right across **Artwork → Telemetry → RA → Controls**.
   - Return to OdinDeck, press **`Start`** to open the **Quick Console**, and tap **Blackout Bottom Screen**.
   - **Expected result:** The bottom OLED turns completely true-black. Tap **Wake Bottom Screen** to restore it.
4. **Test 4 — RetroArch UDP Controls:**
   - Launch a RetroArch game, then switch briefly to **OdinDeck → Settings → Dual-Screen & XR** (keeping RetroArch open in the background) and tap **Test RetroArch UDP**.
   - **Expected result:** OdinDeck reports a live status reply on `127.0.0.1:55355`. Switch back into your RetroArch game and tap **Pause** or **Save State** on the bottom-screen **Controls** card to confirm it triggers inside the game.
5. **Test 5 — Dual-Screen Auto-Yield:**
   - Launch a Nintendo DS or 3DS game (via melonDS, DraStic, Azahar, or Citra).
   - **Expected result:** OdinDeck's companion yields the bottom screen automatically so the emulator draws its own bottom touch screen with zero overlap.

---

## Troubleshooting

- **Detected Displays says "Only primary display active" on an AYN Thor Pro:**
  - Make sure your bottom screen is enabled in AYN's system display settings, then tap **Refresh**.
  - If the bottom screen shows up under another display role, pick it explicitly under **Companion Display Override**.
- **`Test RetroArch UDP` says "No reply on 127.0.0.1:55355":**
  - RetroArch only listens on UDP `55355` while RetroArch is actively running.
  - Re-open RetroArch → **Settings → Network → Network Commands** (confirm **On**) and **Main Menu → Configuration File → Save Current Configuration**.
  - Confirm both apps use the exact same port number (`55355`).
- **Bottom companion overlaps a dual-screen emulator:**
  - Add that emulator's exact package name (or system slug) under **Auto-Yield Systems & Packages** in **Settings → Dual-Screen & XR**.
- **Using an external USB-C monitor or VITURE Beast glasses too?**
  - See the [VITURE Beast XR & External Monitor Guide](viture-beast-xr.md) for external display routing, Couch Mode TV scaling, and Pure OLED Black vs. Companion Deck settings.
- **Want to turn dual-screen off completely?**
  - Open **Settings → Plugins** and toggle **Dual-Screen Companion** **Off**.
