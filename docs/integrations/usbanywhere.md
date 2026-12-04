# USBAnywhere (USB/IP Companion) Setup & Testing Guide

**USBAnywhere** is an optional USB-over-IP integration that forwards a wired USB-C controller (or 2.4 GHz USB wireless dongle) plugged into your handheld straight to your Windows gaming PC over **Home LAN** or **Tailscale**—giving you native PC USB features like full **Steam Input**, gyro, back paddles, or proprietary dongles while streaming via Artemis.

---

## Before You Start (Checklist)

- **Android Handheld** with:
  - [USBAnywhere-Android](https://github.com/oscarlosu-lab/USBAnywhere-Android/releases) installed.
  - A USB-C OTG controller or 2.4 GHz USB dongle plugged into your handheld.
- **Windows Gaming PC** with:
  - A Windows USB/IP client (`usbip-win2` / `usbipd-win`, per USBAnywhere-Android's instructions).
  - Working [PC Streaming](pc-streaming.md) (Apollo/Sunshine + Artemis).
- **USBAnywhere** plugin enabled in OdinDeck (disabled by default — opt-in).

---

## Step-by-Step Setup

### Step 1 — Install & Start USBAnywhere on Your Handheld
1. Download and install the latest APK from [USBAnywhere-Android Releases](https://github.com/oscarlosu-lab/USBAnywhere-Android/releases).
2. Plug your wired USB controller or wireless dongle into your handheld's USB-C port.
3. Open **USBAnywhere**, accept Android's USB permission dialog, and verify your controller appears in the device list.
4. Start the USB/IP server inside USBAnywhere (default USB/IP port is **`3240`**).

### Step 2 — Enable USBAnywhere in OdinDeck
1. Press **`Start`** → **OdinDeck Settings** → **Plugins** and toggle **USBAnywhere** **On** *(or go straight to **Settings → PC Streaming** and toggle **USBAnywhere USB/IP Companion (USB OTG)** **On**)*.
2. Open **Settings → PC Streaming** and check the live endpoints line underneath the toggle:
   - **`USB/IP Endpoints • LAN: <handheld-lan-ip>:3240 • Tailscale: <handheld-ts-ip>:3240`**
3. *(Optional)* Toggle **Auto-Handoff on Artemis Launch** **On** if you run a local HTTP handoff webhook (sends `/do` when Artemis launches and `/undo` when you return). OdinDeck checks loopback (`127.0.0.1`) first, then LAN/Tailscale with a short non-blocking timeout so Artemis never stalls if the webhook isn't running.
4. Once enabled, you can open USBAnywhere anytime from:
   - **Settings → PC Streaming** → **Open USBAnywhere**
   - Right **Quick Console** (`Start`) → **Open USBAnywhere**
   - The **Streaming** tab (when **Streaming Services** is enabled)

### Step 3 — Attach the Forwarded Controller on Your Windows PC
On your Windows PC, open PowerShell / Command Prompt and attach the exported USB device using the LAN IP (at home) or Tailscale IP (remote) displayed in OdinDeck:

```powershell
# Replace <HANDHELD_IP> and <BUS_ID> with the values from your handheld
usbip list -r <HANDHELD_IP>
usbip attach -r <HANDHELD_IP> -b <BUS_ID>
```

---

## How to Test & Verify It's Working

1. **Test 1 — Detection & Live Endpoints in OdinDeck:**
   - Open **Settings → PC Streaming** with **USBAnywhere USB/IP Companion (USB OTG)** turned **On**.
   - **Expected result:** The button reads **`Open USBAnywhere`** (not `Download USBAnywhere APK`), and your handheld's live LAN IP (and Tailscale IP if connected) shows next to `:3240`.
2. **Test 2 — Quick Console Shortcut:**
   - Press **`Start`** to open the **Quick Console**.
   - **Expected result:** **Open USBAnywhere** appears in the drawer and launches the app cleanly.
3. **Test 3 — Native Windows USB Attachment:**
   - Run `usbip list -r <HANDHELD_IP>` on Windows and confirm your controller's Bus ID and name appear.
   - Run `usbip attach -r <HANDHELD_IP> -b <BUS_ID>`, then open **Windows Game Controllers (`joy.cpl`)** or **Steam → Settings → Controller**.
   - **Expected result:** Button presses, analog sticks, and special features (gyro/paddles) register natively as a local USB controller on Windows.
4. **Test 4 — Auto-Handoff Check (If Enabled):**
   - Launch any PC game from OdinDeck and confirm Artemis opens immediately without hanging while your controller attaches.

---

## Troubleshooting

- **Button still says `Download USBAnywhere APK`:**
  - Confirm USBAnywhere-Android is installed on the same Android user profile. Tapping the button opens [USBAnywhere-Android Releases](https://github.com/oscarlosu-lab/USBAnywhere-Android/releases).
- **Windows `usbip list` times out or refuses connection:**
  - Verify USBAnywhere's server is actively running on port `3240`, your handheld screen hasn't put the app to sleep (set USBAnywhere battery usage to **Unrestricted**), and both devices are on the same LAN or Tailscale tailnet.
- **Games receive double button presses in Artemis:**
  - Disable Artemis's built-in virtual gamepad forwarding (or use only the USB-forwarded controller) so your PC doesn't receive both Artemis input and raw USB/IP input at the same time.
