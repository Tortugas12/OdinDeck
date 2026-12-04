# Streaming Services Hub Setup & Testing Guide

The **Streaming Services Hub** adds a dedicated **Streaming** tab to OdinDeck's top HUD so you can launch all of your PC, PlayStation, Xbox, and cloud streaming apps from one clean console shelf.

---

## Supported Services & Package Detection

OdinDeck automatically detects installed Android apps (and provides a built-in web fallback for Xbox Cloud):

| Service | Purpose | Detected Android Packages | Web Fallback |
|---|---|---|---|
| **Artemis** | Apollo / Moonlight PC Streaming | `com.limelight.root.noir`, `com.limelight.noir`, `com.limelight.root.noirdebug`, `com.limelight.noirdebug`, `com.limelight` | — |
| **PXPlay** | PS4 / PS5 Remote Play | `psplay.grill.com`, `com.grill.pxplay` | — |
| **XBXPlay** | Xbox Remote Play | `com.grill.xbxplay` | — |
| **Xbox Cloud** | Xbox Cloud Gaming | `com.redphx.betterxcloud`, `io.github.redphx.betterxcloud`, `com.gamepass`, `com.gamepass.beta`, `com.microsoft.xboxone.smartglass` | `https://www.xbox.com/play` |
| **Steam Link** | Valve PC Streaming | `com.valvesoftware.steamlink` | — |
| **USBAnywhere** *(Optional)* | USB-over-IP Controller Bridge | Any `usbanywhere` package | [GitHub Releases](https://github.com/oscarlosu-lab/USBAnywhere-Android/releases) |

> **Visibility Rule:** Only services that are toggled **On** AND either **Installed** or **Web Ready** (like Xbox Cloud) appear on the **Streaming** tab—keeping your shelf clutter-free.

---

## Before You Start (Checklist)

- **Streaming Services** toggled **On** in **Settings → Plugins** (enabled by default).
- The streaming apps you actually use installed on your handheld and signed in / paired once inside each app.

---

## Step-by-Step Setup

1. **Confirm the Plugin Is Enabled:**
   - Press **`Start`** → **OdinDeck Settings** → **Plugins** and confirm **Streaming Services** is **On**.
   - *(Turning it Off cleanly hides the **Streaming** tab from the top bar.)*
2. **Choose Which Services Appear:**
   - Open **Settings → Streaming Services**.
   - Toggle each service **On** or **Off**.
   - Check the status card underneath each toggle:
     - **`Installed`** + **`Open <Service>`** — Ready to launch immediately.
     - **`Web Ready`** + **`Open Web App`** — Launches `https://www.xbox.com/play` in your browser.
     - **`Not Installed`** + **`Install on Google Play`** — Tap to jump straight to its install page.
3. **Sign In & Pair Each App Once:**
   - Launch each installed app once (for example, pair PXPlay with your PS5, XBXPlay with your Xbox, or Artemis with Apollo) so future launches from OdinDeck jump straight in.

---

## How to Test & Verify It's Working

1. **Test 1 — Detection Check:**
   - In **Settings → Streaming Services**, confirm every streaming app you installed displays a green **`Installed`** pill (or **`Web Ready`** for Xbox Cloud).
2. **Test 2 — Streaming Tab Check:**
   - Exit Settings and press **`L1` / `R1`** to switch to the **Streaming** tab.
   - **Expected result:** Only your enabled & installed/web-ready services appear with icons matching your active System Icon Pack.
3. **Test 3 — Launch & Home Return:**
   - Highlight a service tile and press **`A`**.
   - **Expected result:** The app (or Xbox Cloud web page) launches cleanly. Press your handheld's **Home** button and confirm you return immediately to OdinDeck in fullscreen mode.

---

## Troubleshooting

- **The Streaming tab is missing from the top bar:**
  - Open **Settings → Plugins** and toggle **Streaming Services** **On**.
- **An app I installed still says `Not Installed`:**
  - Verify the installed app matches one of the supported package IDs in the table above (for example, Better xCloud or official PXPlay/XBXPlay/Artemis builds).
- **USBAnywhere is not listed:**
  - USBAnywhere is opt-in. Enable **USBAnywhere** under **Settings → Plugins** (or toggle **USBAnywhere USB/IP Companion (USB OTG)** in **Settings → PC Streaming**). See the [USBAnywhere Setup Guide](usbanywhere.md).
