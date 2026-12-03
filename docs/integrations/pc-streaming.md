# PC Streaming Setup & Testing Guide

Stream your Windows PC game library straight from **OdinDeck** using **Apollo** (or **Sunshine**), **Artemis** (or **Moonlight**), the **OdinDeck Playnite Bridge**, and **Wake-on-LAN**.

---

## How the Pieces Fit Together

- **Playnite 10 + OdinDeck Playnite Bridge (Windows PC):** Exports your PC game library, cover art, and remote launch/install actions to OdinDeck over LAN or Tailscale (HTTP port `47995`, UDP discovery port `47996`).
- **Apollo / Sunshine (Windows PC):** Captures your PC display and audio and streams it to your handheld (Web Admin HTTPS port `47990`, ServerInfo port `47989`).
- **Artemis / Moonlight (Android Handheld):** The streaming client installed on your handheld that receives the video stream and sends controller input back to your PC.
- **Wake-on-LAN (Optional):** Wakes your sleeping gaming PC with 1 tap from the Right **Quick Console** (`Start`).

---

## What You Need

- **Windows PC** with:
  - [Playnite 10](https://playnite.link/) installed and populated with your PC games.
  - [Apollo](https://github.com/ClassicOldSong/Apollo) (recommended) or [Sunshine](https://github.com/LizardByte/Sunshine) installed and running.
  - The **`OdinDeckPlayniteBridge-v0.7.0.pext`** plugin from [`releases/`](../../releases/).
- **Android Handheld** with:
  - [Artemis](https://github.com/ClassicOldSong/moonlight-android) (standard or root build) or Moonlight installed and already paired once with Apollo/Sunshine.
  - The **PC Streaming** plugin enabled in OdinDeck under **Settings → Plugins** (enabled by default).

---

## Step-by-Step Setup

### 1. Install & Configure Playnite Bridge on Windows
1. Download [`releases/OdinDeckPlayniteBridge-v0.7.0.pext`](../../releases/OdinDeckPlayniteBridge-v0.7.0.pext) on your Windows PC.
2. Double-click the `.pext` file (or drag and drop it onto the Playnite 10 window) and restart Playnite when prompted.
   - *Manual alternative:* Copy `OdinDeckPlayniteBridge.dll` and `extension.yaml` from `releases/playnite-bridge/` into `%APPDATA%\Playnite\Extensions\OdinDeckPlayniteBridge\` and restart Playnite.
3. In Playnite 10, open **Add-ons → Extension Settings → Generic → OdinDeck Playnite Bridge**.
4. Click **Add Windows Firewall Rule** to allow inbound **TCP `47995`** and **UDP `47996`** on all network profiles (Home Wi-Fi + Tailscale).
   - *Manual PowerShell alternative (Run as Administrator):*
     ```powershell
     New-NetFirewallRule -DisplayName "OdinDeck Playnite Bridge (TCP)" -Direction Inbound -Protocol TCP -LocalPort 47995 -Action Allow -Profile Any
     New-NetFirewallRule -DisplayName "OdinDeck Playnite Bridge Discovery (UDP)" -Direction Inbound -Protocol UDP -LocalPort 47996 -Action Allow -Profile Any
     ```
5. Keep the **6-Digit Quick Pairing Code** visible on screen (codes stay valid for 10 minutes and lock after 5 failed attempts).

### 2. Pair Artemis with Apollo / Sunshine
1. Open **Artemis** (or Moonlight) on your handheld and pair it with your PC once using Apollo/Sunshine's PIN prompt.
2. Make sure Apollo/Sunshine has your **Playnite** or **Steam Big Picture** app entry configured in its Web UI (`https://<pc-ip>:47990`).

### 3. Pair OdinDeck with Your PC
1. On your handheld, open **Settings → PC Streaming**.
2. Tap **Discover PC on LAN**.
   - When your PC appears, tap **`Use <PC-Name> (<LAN-IP>)`** to auto-fill its address.
   - *(If your PC is on another subnet or over Tailscale, enter **PC LAN IP Address** and/or **PC Tailscale IP or MagicDNS (Optional)** manually.)*
3. Enter the **6-Digit Playnite Pairing Code** shown in Playnite and tap **Pair PC**.
   - Pairing automatically transfers your Bearer Token, LAN IP, Tailscale IP (if detected), port, and Wake-on-LAN MAC address into OdinDeck.
4. *(Recommended)* Enter your **Apollo** Web Admin username and password so OdinDeck can auto-detect your host UUID and app UUIDs (`Steam Big Picture` / `Playnite`).
5. Tap **Save PC Streaming Settings**.

### 4. Enable Wake-on-LAN (Optional)
1. Confirm **PC MAC Address (Wake-on-LAN)** is populated in **Settings → PC Streaming** (auto-filled during pairing, or enter it in `AA:BB:CC:DD:EE:FF` format).
2. On your Windows PC, ensure **Wake on Magic Packet** is enabled in your Ethernet adapter's Device Manager properties and in your motherboard BIOS/UEFI.

---

## How to Test & Verify It's Working

1. **Test Playnite Bridge & Apollo Connectivity:**
   - In **Settings → PC Streaming**, tap **Test PC Connection**.
   - Confirm both status pills at the top turn active/green for **Playnite** and **Apollo**.
2. **Test Library Sync:**
   - Return to **Home** and tap **Sync** (or sync from **Systems → PC Streaming**).
   - Open the **PC Streaming** system folder and verify your Playnite PC games and cover art appear.
3. **Test Game Launch:**
   - Select any installed PC game and press **`A`** to launch.
   - Verify OdinDeck triggers the Playnite launch and hands off directly into **Artemis** without manual IP entry.
4. **Test Wake-on-LAN (if configured):**
   - Put your PC to sleep, press **`Start`** on your handheld to open the **Quick Console**, and tap **Wake Gaming PC**.
   - Confirm your PC wakes up within a few seconds and responds to **Test PC Connection**.

---

## Troubleshooting

- **"Discover PC on LAN" finds nothing:** Make sure Playnite 10 is running, both devices are on the same Wi-Fi/LAN subnet (AP isolation disabled on your router), and Windows Firewall allows **UDP `47996`**. You can always type your PC's IP manually and still use the 6-digit pairing code.
- **Playnite connects, but Apollo shows an error:** Double-check your Apollo Web Admin username/password (port `47990`) and verify Apollo/Sunshine is running. OdinDeck supports self-signed certificates on port `47990` automatically.
- **Artemis doesn't open when launching a game:** Make sure Artemis (or Moonlight) is installed and paired with your PC at least once. OdinDeck automatically prioritizes `com.limelight.root.noir`, `com.limelight.noir`, and `com.limelight`.
- **Wake-on-LAN doesn't wake the PC:** WoL broadcasts UDP port `9` on your local LAN (`255.255.255.255`). It requires Ethernet (most Wi-Fi cards do not support WoL) and does not cross remote networks unless you wake via a local relay.
