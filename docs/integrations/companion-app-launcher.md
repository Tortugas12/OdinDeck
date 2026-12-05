# Companion App Launcher & Floating Return Pill Guide

Launch Android apps like **Spotify**, **Chrome**, or **Discord** directly on your companion screen—whether you are playing on **VITURE Beast XR glasses** (handheld screen `#0`) or an **AYN Thor Pro** (bottom OLED)—while keeping gamepad focus locked on your main screen or running game.

---

## 1. Setup & Installation

The Companion App Launcher is built directly into **OdinDeck `v1.4.0`+** with zero extra APKs required.

### Step 1: Enable the Floating Return Pill (Recommended)
1. Open **Settings → Dual-Screen & XR Display**.
2. Confirm **Companion Floating Return Pill** is toggled **On** (enabled by default).
3. Tap **Grant Overlay Permission** to open Android's **Display over other apps** screen, find **OdinDeck**, and switch **Allow display over other apps** **On**.
4. Return to OdinDeck—the status line now shows **Floating edge pill active over companion apps**.

> **Prefer zero extra permissions?** Leave overlay permission off. OdinDeck automatically falls back to a silent ongoing notification (**Return to OdinDeck Companion**) whenever you launch a companion app—just swipe down the notification shade on the companion screen and tap it to return.

### Step 2: Pin Your Favorite Companion Apps
- Press **`Select`** on the primary screen (or open the primary App Drawer), highlight Spotify, Chrome, or Discord, press **`X`** (or long-press), and choose **Pin to Home**.
- Pinned apps automatically sort to the top of the **Companion App Drawer**, and your last 4 launched companion apps also appear in a 1-tap **Recent** strip at the top.

---

## 2. How to Use It

1. **Find the `Apps` Button (Same Spot Every Time):**
   - **While Browsing (No Game Running):** Tap the **Apps** pill in the bottom-right corner of the Companion Browsing Inspector.
   - **While In-Game:**
     - **Without VITURE Beast:** The **Apps** pill sits in the bottom-right corner of the first card (**Artwork**).
     - **With VITURE Beast Connected:** Page 1 stays your **VITURE Beast** controls by default; swipe once to **Artwork** and tap the **Apps** pill in the exact same bottom-right corner.
2. **Pick an App (Touch-Only):**
   - The **Companion App Drawer** slides up from the bottom. Filter by **All**, **Apps**, **Games**, or **Emulators**, or tap a tile in the **Recent** row.
   - Tap the **`X`** button in the top-right (or tap the dimmed backdrop above the sheet) to close the drawer anytime.
3. **Return to Companion Deck (or Refocus Your Game):**
   - **Floating Edge Pill:** A compact, translucent pill tucks against the right edge of the companion screen (drag it up or down to move it out of the way).
     - Tap **Deck** to snap straight back to the Companion Deck.
     - Tap **Game** (shown during external-display gameplay) to snap gamepad focus right back to your game after typing in Chrome without closing Chrome.
   - **Notification Fallback:** Swipe down on the companion screen and tap **Return to OdinDeck Companion** (or **Refocus Game**).
   - **Home Gesture Safeguard:** While playing on VITURE Beast with a companion app open on your handheld screen, swiping Home once returns you to the Companion Deck **without** closing your game session.

---

## 3. Testing & Verification

1. **VITURE Beast In-Game Multitasking:**
   - Plug in VITURE Beast and launch any emulator or Artemis game.
   - Confirm **VITURE Beast** is the default page on the handheld screen, then swipe to **Artwork** and tap **Apps**.
   - Launch **Spotify** or **Chrome**. Confirm it opens on the handheld screen while the game keeps running on the glasses and responds to gamepad input.
   - Tap **Deck** on the floating edge pill and confirm the Companion Deck returns without ending your game.
2. **AYN Thor Pro Dual-Screen:**
   - Tap **Apps** on the bottom OLED while browsing or playing a non-yielded game.
   - Confirm the app launches on the bottom OLED and tapping **Deck** returns cleanly to the Companion Deck.
3. **Pure OLED Blackout Timeout:**
   - With **Pure OLED Black** active, tap to wake, open the Companion App Drawer, and leave it idle for 30 seconds. Confirm the drawer closes automatically and the screen returns to pure black.
4. **Primary App Drawer Unchanged:**
   - Press **`Select`** on the primary screen and verify apps still open on the primary screen with full controller focus.

---

## 4. Troubleshooting

| Symptom | Cause & Fix |
|---|---|
| **Floating pill doesn't appear over Spotify/Chrome** | Android's **Display over other apps** permission isn't granted yet. Open **Settings → Dual-Screen & XR → Grant Overlay Permission**, or use the ongoing notification fallback. |
| **Gamepad stopped controlling my game after I typed in Chrome** | Tapping a text field in Chrome temporarily moves Android input focus to the handheld screen for typing. Tap **Game** on the floating edge pill (or **Refocus Game** in the notification) to snap controller focus straight back to your game on the glasses. |
| **OdinDeck paused on the glasses when I opened Chrome while browsing** | When no game is running, OdinDeck's external UI is hosted by `MainActivity`. Opening an app on the handheld screen pauses the glasses UI until you tap **Deck** on the floating pill to return. |
| **Can't see an app in the Companion App Drawer** | Hidden apps are excluded from the companion drawer. Open the primary App Drawer (`Select`), toggle **Show Hidden**, and unhide the app. |
