# Streaming Services Hub Setup & Testing Guide

The **Streaming Services Hub** adds a dedicated **Streaming** tab to OdinDeck's top HUD so you can launch your console, cloud, and PC streaming apps from one clean console-style shelf.

---

## Supported Services

OdinDeck automatically detects installed packages (and provides a built-in web fallback for Xbox Cloud):

| Service | Purpose | Detected Android Packages | Web Fallback |
|---|---|---|---|
| **Artemis** | Apollo / Moonlight PC Streaming | `com.limelight.root.noir`, `com.limelight.noir`, `com.limelight.root.noirdebug`, `com.limelight.noirdebug`, `com.limelight` | — |
| **PXPlay** | PS4 / PS5 Remote Play | `psplay.grill.com`, `com.grill.pxplay` | — |
| **XBXPlay** | Xbox Remote Play | `com.grill.xbxplay` | — |
| **Xbox Cloud** | Xbox Cloud Gaming | `com.redphx.betterxcloud`, `io.github.redphx.betterxcloud`, `com.gamepass`, `com.gamepass.beta`, `com.microsoft.xboxone.smartglass` | `https://www.xbox.com/play` |
| **Steam Link** | Valve PC Streaming | `com.valvesoftware.steamlink` | — |
| **USBAnywhere** *(Optional)* | USB-over-IP Controller Bridge | Any `usbanywhere` package | [GitHub Releases](https://github.com/oscarlosu-lab/USBAnywhere-Android/releases) |

> **Note:** Only services that are **enabled** and either **installed** on your handheld or have a **web fallback** (like Xbox Cloud) appear on the **Streaming** tab.

---

## Step-by-Step Setup

1. **Enable the Plugin:**
   - Open **Settings → Plugins** and make sure **Streaming Services** is turned **On** (enabled by default).
   - Turning it off removes the **Streaming** tab from the top HUD cleanly.
2. **Install Your Preferred Apps:**
   - Install the streaming apps you use (for example, Artemis, PXPlay, XBXPlay, Better xCloud, or Steam Link) from the Play Store or GitHub Releases.
   - Sign in and pair each app with your console or PC once inside that app.
3. **Choose Which Services Appear:**
   - Open **Settings → Streaming Services**.
   - Toggle each service **On** or **Off** to control whether it appears in the **Streaming** tab.
   - For any service marked **Install**, tap its action button to jump straight to its store/download page.

---

## How to Test & Verify It's Working

1. **Check Detection Status:**
   - In **Settings → Streaming Services**, confirm every app you installed shows **`Installed`** (or **`Web`** for Xbox Cloud if you use the browser fallback).
2. **Check the Streaming Tab:**
   - Return to the main launcher and press **`L1` / `R1`** to navigate to the **Streaming** tab.
   - Confirm only your enabled services are displayed with crisp icons matching your selected icon pack.
3. **Test Launch & Return:**
   - Highlight a service tile and press **`A`** to launch it.
   - Confirm the app (or `xbox.com/play` in your browser) opens cleanly.
   - Press your handheld's **Home** button and confirm OdinDeck returns immediately in fullscreen immersive mode.

---

## Troubleshooting

- **The Streaming tab isn't visible:** Open **Settings → Plugins** and verify **Streaming Services** is enabled.
- **An installed app still shows "Install":** Make sure you installed one of the supported package IDs listed in the table above (for example, Better xCloud or official PXPlay/XBXPlay/Artemis builds).
- **USBAnywhere doesn't show up:** USBAnywhere is opt-in. Enable **USBAnywhere** under **Settings → Plugins** (or toggle **USBAnywhere USB/IP Companion** inside **Settings → PC Streaming**). See the [USBAnywhere Setup Guide](usbanywhere.md).
