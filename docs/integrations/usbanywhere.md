# USBAnywhere (USB/IP Companion) Setup & Testing Guide

**USBAnywhere** is an optional USB-over-IP companion integration that lets you forward a wired USB OTG controller plugged into your handheld (or USB dongle) straight to your Windows gaming PC over **LAN** or **Tailscale**—giving you native USB controller features like full **Steam Input**, gyro, back paddles, or proprietary dongles while streaming with Artemis.

---

## What You Need

- **Android Handheld** with:
  - The standalone [USBAnywhere-Android](https://github.com/oscarlosu-lab/USBAnywhere-Android/releases) app installed.
  - A USB-C OTG controller or 2.4 GHz USB receiver connected to your handheld.
- **Windows PC** with:
  - A compatible Windows USB/IP client (such as `usbipd-win` / `usbip-win2` as documented by USBAnywhere-Android).
  - Working [PC Streaming](pc-streaming.md) (Apollo/Sunshine + Artemis).
- The **USBAnywhere** plugin enabled in OdinDeck (disabled by default).

---

## Step-by-Step Setup

### 1. Install & Prepare USBAnywhere on Your Handheld
1. Download and install the latest APK from [USBAnywhere-Android Releases](https://github.com/oscarlosu-lab/USBAnywhere-Android/releases).
2. Plug your USB controller or wireless dongle into your handheld's USB-C port.
3. Open **USBAnywhere**, grant Android's USB device permission prompt, and confirm your controller appears in the device list.
4. Start the USB/IP server in USBAnywhere (default USB/IP port is **`3240`**).

### 2. Enable USBAnywhere in OdinDeck
1. Open **Settings → Plugins** and toggle **USBAnywhere** **On** *(or go directly to **Settings → PC Streaming** and toggle **USBAnywhere USB/IP Companion (USB OTG)** **On**)*.
2. In **Settings → PC Streaming**, review the live endpoints line displayed under the toggle:
   - **`USB/IP Endpoints • LAN: <handheld-lan-ip>:3240 • Tailscale: <handheld-ts-ip>:3240`**
3. *(Optional)* Turn on **Auto-Handoff on Artemis Launch** if you run a local USBAnywhere HTTP handoff webhook (default port configured in OdinDeck; sends `/do` on Artemis launch and `/undo` when returning).
   - OdinDeck tries loopback (`127.0.0.1`) first, then your ordered LAN / Tailscale endpoints using a short non-blocking timeout so Artemis never hangs if the webhook is off.
4. You can now launch USBAnywhere anytime from:
   - **Settings → PC Streaming** → **Open USBAnywhere**
   - Right **Quick Console** (`Start`) → **USBAnywhere** shortcut
   - **Streaming** tab (if **Streaming Services** is enabled)

### 3. Attach the Controller on Your Windows PC
Using your Windows USB/IP client, list and attach the exported USB device using the handheld's LAN IP (at home) or Tailscale IP (away from home) shown in OdinDeck:

```powershell
# Example using usbip on Windows (replace <HANDHELD_IP> and <BUS_ID>)
usbip list -r <HANDHELD_IP>
usbip attach -r <HANDHELD_IP> -b <BUS_ID>
```

---

## How to Test & Verify It's Working

1. **Verify App Detection & Endpoints in OdinDeck:**
   - Open **Settings → PC Streaming** with **USBAnywhere USB/IP Companion (USB OTG)** turned **On**.
   - Confirm the button label reads **`Open USBAnywhere`** (not `Download USBAnywhere APK`) and your handheld's LAN IP (and Tailscale IP if connected) appears next to `:3240`.
2. **Verify Quick Console Shortcut:**
   - Press **`Start`** to open the Right **Quick Console** and confirm the **USBAnywhere** shortcut is visible and opens the app.
3. **Verify USB/IP Attachment on Windows:**
   - Run `usbip list -r <HANDHELD_IP>` on your Windows PC and confirm your controller's Bus ID and device name appear.
   - Attach it and open **Windows Game Controllers (`joy.cpl`)** or **Steam → Settings → Controller** on your PC to confirm button presses register natively.
4. **Verify Auto-Handoff (if enabled):**
   - Launch any PC game from OdinDeck so Artemis opens, and confirm your controller attaches cleanly without blocking the Artemis launch.

---

## Troubleshooting

- **Button still says "Download USBAnywhere APK":** Make sure USBAnywhere-Android is installed on the same Android user profile. Tapping the button opens the official [USBAnywhere-Android Releases](https://github.com/oscarlosu-lab/USBAnywhere-Android/releases) page.
- **Windows `usbip list` times out:** Confirm USBAnywhere's server is actively running on port `3240`, your handheld is not asleep, and both devices are on the same LAN or Tailscale tailnet.
- **Controller double-inputs in Artemis:** When forwarding a controller over USB/IP, disable Artemis's built-in gamepad forwarding (or use the forwarded controller exclusively) so games don't receive duplicate inputs.
