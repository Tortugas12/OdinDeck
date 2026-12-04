# PC Streaming Setup & Testing Guide

Stream your Windows PC game library straight from **OdinDeck** using **Apollo** (or **Sunshine**), **Artemis** (or **Moonlight**), the **OdinDeck Playnite Bridge (`v0.7.0`)**, and **Wake-on-LAN**—including automatic **32:9 UltraWide** profile switching when your **VITURE Beast XR glasses** are connected.

---

## How the Pieces Fit Together

- **Playnite 10 + OdinDeck Playnite Bridge (Windows PC):** Exports your PC games, cover art, and remote install/launch triggers to OdinDeck over LAN or Tailscale (HTTP TCP port `47995`, UDP auto-discovery port `47996`).
- **Apollo / Sunshine (Windows PC):** Captures your PC display and audio and streams it to your handheld (Web Admin HTTPS port `47990`, ServerInfo port `47989`).
- **Artemis / Moonlight (Android Handheld):** Receives the low-latency video stream and sends controller input back to your PC. OdinDeck automatically prioritizes `com.limelight.root.noir`, `com.limelight.noir`, and `com.limelight`.
- **Wake-on-LAN (Optional):** Wakes your sleeping PC with 1 tap from the Right **Quick Console** (`Start`) → **Wake Gaming PC**.

---

## Before You Start (Checklist)

- **Windows PC** with:
  - [Playnite 10](https://playnite.link/) installed and populated with your PC games.
  - [Apollo](https://github.com/ClassicOldSong/Apollo) *(recommended — supports virtual displays and 32:9 UltraWide)* or [Sunshine](https://github.com/LizardByte/Sunshine) installed and running.
  - [`releases/OdinDeckPlayniteBridge-v0.7.0.pext`](../../releases/OdinDeckPlayniteBridge-v0.7.0.pext) downloaded from this repo.
- **Android Handheld** with:
  - [Artemis](https://github.com/ClassicOldSong/moonlight-android) (standard or root build) or Moonlight installed and paired **once** with Apollo/Sunshine.
  - **PC Streaming** toggled **On** in **Settings → Plugins** (enabled by default).

---

## Step-by-Step Setup

### Step 1 — Install & Configure Playnite Bridge on Windows
1. Download [`releases/OdinDeckPlayniteBridge-v0.7.0.pext`](../../releases/OdinDeckPlayniteBridge-v0.7.0.pext) on your Windows PC.
2. Double-click the `.pext` file (or drag and drop it onto the Playnite 10 window) and restart Playnite when prompted.
   - *Manual fallback:* Copy `OdinDeckPlayniteBridge.dll` and `extension.yaml` from `releases/playnite-bridge/` into `%APPDATA%\Playnite\Extensions\OdinDeckPlayniteBridge\` and restart Playnite.
3. In Playnite 10, go to **Add-ons → Extension Settings → Generic → OdinDeck Playnite Bridge**.
4. Click **Add Windows Firewall Rule** to open inbound **TCP `47995`** and **UDP `47996`** on **all** network profiles (Home Wi-Fi + Tailscale).
   - *Manual PowerShell alternative (Run as Administrator):*
     ```powershell
     New-NetFirewallRule -DisplayName "OdinDeck Playnite Bridge (TCP)" -Direction Inbound -Protocol TCP -LocalPort 47995 -Action Allow -Profile Any
     New-NetFirewallRule -DisplayName "OdinDeck Playnite Bridge Discovery (UDP)" -Direction Inbound -Protocol UDP -LocalPort 47996 -Action Allow -Profile Any
     ```
5. Keep the **6-Digit Quick Pairing Code** open on screen (codes stay valid for 10 minutes and lock after 5 failed attempts).

### Step 2 — Pair Artemis with Apollo / Sunshine
1. Open **Artemis** (or Moonlight) on your handheld and pair it with your PC once using Apollo/Sunshine's PIN prompt.
2. Confirm Apollo/Sunshine has your **Playnite** or **Steam Big Picture** app entry configured in its Web UI (`https://<pc-ip>:47990`).

### Step 3 — Pair OdinDeck with Your PC
1. On your handheld, press **`Start`** → **OdinDeck Settings** → **PC Streaming**.
2. Tap **Discover PC on LAN**.
   - When your PC appears, tap **`Use <PC-Name> (<LAN-IP>)`** to auto-fill its LAN IP (and Tailscale IP if detected).
   - *Manual option:* If your PC is on a different subnet or over Tailscale, type **PC LAN IP Address** and/or **PC Tailscale IP or MagicDNS (Optional)** manually.
3. Enter the **6-Digit Playnite Pairing Code** from Playnite and tap **Pair PC**.
   - Pairing automatically transfers your **Playnite Bridge Token**, **LAN IP**, **Tailscale IP**, and **PC MAC Address (Wake-on-LAN)** into OdinDeck.
4. *(Recommended)* Fill in **Apollo Username** and **Apollo Password** so OdinDeck can auto-detect your Apollo host UUID and **Steam Big Picture UUID** (as well as any UltraWide 32:9 profile).
5. Tap **Save PC Streaming Settings**.

### Step 4 — Enable Wake-on-LAN (Optional)
1. Confirm **PC MAC Address (Wake-on-LAN)** is filled in (`AA:BB:CC:DD:EE:FF` format; auto-filled during pairing).
2. On Windows, open **Device Manager → Network adapters → [Your Ethernet Adapter] → Properties → Advanced / Power Management** and enable **Wake on Magic Packet** (and ensure Wake-on-LAN / PCIe Power On is enabled in motherboard BIOS/UEFI).

### Step 5 — *(Optional)* UltraWide 32:9 Profile for VITURE Beast XR Glasses
1. In Apollo's Web UI (`https://<pc-ip>:47990`), add an app entry whose name includes `32:9`, `UltraWide`, or `VITURE` (configured for a 32:9 virtual display such as `3840×1080`).
2. In OdinDeck, open **Settings → Dual-Screen & XR**, toggle **UltraWide 32:9 Mode** **On** (or toggle it live from the Quick Console when glasses are connected), and leave **Apollo 32:9 App UUID** blank for auto-detection. See the [VITURE Beast XR Guide](viture-beast-xr.md) for full details.

---

## How to Test & Verify It's Working

Run these four checks in order:

1. **Test 1 — Playnite Bridge & Apollo Connectivity:**
   - In **Settings → PC Streaming**, tap **Test PC Connection**.
   - **Expected result:** Both status pills at the top turn green for **Playnite** and **Apollo**.
2. **Test 2 — PC Library Sync:**
   - Return to **Home** and trigger a sync (or open **Systems → PC Streaming**).
   - **Expected result:** Your Playnite PC games and cover art populate inside the **PC Streaming** system catalog.
3. **Test 3 — 1-Tap PC Game Launch:**
   - Select any installed PC game and press **`A`**.
   - **Expected result:** OdinDeck tells Playnite to launch the game and hands straight off into **Artemis** without manual IP entry.
4. **Test 4 — Wake-on-LAN (If Configured):**
   - Put your PC to sleep, press **`Start`** → **Wake Gaming PC**, and wait 5–10 seconds.
   - **Expected result:** Your PC wakes up and **Test PC Connection** passes.

---

## Troubleshooting

- **"Discover PC on LAN" finds nothing:**
  - Make sure Playnite 10 is open on your PC, both devices are on the same LAN/Wi-Fi subnet (router AP/client isolation disabled), and Windows Firewall allows **UDP `47996`**. You can always type your PC's IP manually and still use the 6-digit pairing code.
- **Playnite connects, but Apollo shows an error:**
  - Verify Apollo/Sunshine is running and check **Apollo Username** / **Apollo Password** (port `47990`). OdinDeck automatically trusts Apollo's local self-signed HTTPS certificate on port `47990`.
- **Artemis doesn't open when launching a PC game:**
  - Confirm Artemis (or Moonlight) is installed and paired with your PC at least once. If you use **Artemis Root**, open it once to grant Magisk Superuser permission.
- **Works at home, times out over Tailscale:**
  - Confirm your Windows Firewall rules were created with **`-Profile Any`** (not `Private` only) and that **PC Tailscale IP or MagicDNS (Optional)** is filled in.
- **Wake-on-LAN doesn't wake the PC:**
  - WoL broadcasts a UDP port `9` magic packet on your local LAN (`255.255.255.255`). It requires a wired Ethernet connection on the PC (most Wi-Fi cards ignore WoL) and only works on the same local network unless sent via a local relay.
