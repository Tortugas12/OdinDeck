# OdinDeck Playnite Bridge (`v0.8.0`)

A lightweight **Playnite 10** generic plugin (`net462`, `PlayniteSDK 6.19.0`) that exposes your PC game library and resolution-independent remote mouse/hotkey input to **OdinDeck** over LAN and Tailscale.

## Features

- **UDP LAN Auto-Discovery (Port `47996`)**: Responds to `ODINDECK_DISCOVER_V1` broadcasts with your PC's hostname, LAN IP, Tailscale CGNAT IP (`100.64.0.0/10`), and HTTP port (never broadcasts tokens or secrets).
- **6-Digit Quick Pairing (`POST /api/v1/pair`)**: Time-limited (10 minutes) and rate-limited (5 failed attempts) pairing endpoint that sends your Bearer Token, LAN IP, Tailscale IP, Wake-on-LAN MAC address, and port to OdinDeck in one step.
- **Resolution-Independent Win32 `SendInput` Remote Control (`v0.8.0`)**: Authenticated relative mouse movement, left/right/middle click, and PC hotkeys (`ESC`, `ALT_TAB`, `WIN`, `ENTER`, `F11`, `ALT_F4`) that work at any desktop or ultrawide resolution without Android root (toggleable via **Allow remote trackpad, mouse click & hotkey input**).
- **Hardened Pure `TcpListener` HTTP/1.1 Server (Port `47995`)**: Exact UTF-8 byte `Content-Length` body parsing, 5-second receive/send timeouts, and a `SemaphoreSlim(16)` concurrent-connection cap—no Windows HTTP.sys / `netsh urlacl` reservations needed.
- **Endpoints**:
  - `POST /api/v1/pair` *(unauthenticated, 6-digit code required)*
  - `GET /api/v1/health` *(Bearer token)*
  - `GET /api/v1/games` *(Bearer token)*
  - `GET /api/v1/covers/{gameId}` *(Bearer token)*
  - `POST /api/v1/games/{gameId}/install` *(Bearer token)*
  - `POST /api/v1/games/{gameId}/launch` *(Bearer token)*
  - `POST /api/v1/input/mouse/move` *(Bearer token, `{"dx": int, "dy": int}`)*
  - `POST /api/v1/input/mouse/click` *(Bearer token, `{"button": "left"|"right"|"middle"}`)*
  - `POST /api/v1/input/hotkey` *(Bearer token, `{"hotkey": "ESC"|"ALT_TAB"|"WIN"|"ENTER"|"F11"|"ALT_F4"}`)*

---

## Installation

### Option 1 — 1-Click `.pext` Package (Recommended)
1. Download [`../releases/OdinDeckPlayniteBridge-v0.8.0.pext`](../releases/OdinDeckPlayniteBridge-v0.8.0.pext).
2. Double-click the `.pext` file (or drag-and-drop it onto the Playnite window).
3. Restart Playnite 10 when prompted.

### Option 2 — Manual Folder Install
1. Create `%APPDATA%\Playnite\Extensions\OdinDeckPlayniteBridge\`.
2. Copy `OdinDeckPlayniteBridge.dll` and `extension.yaml` from [`../releases/playnite-bridge/`](../releases/playnite-bridge/) into that folder.
3. Restart Playnite 10.

---

## Setup & Pairing with OdinDeck

1. Open Playnite 10 → **Add-ons → Extension Settings → Generic → OdinDeck Playnite Bridge**.
2. Click **Add Windows Firewall Rule** (or run the PowerShell commands below as Administrator):
   ```powershell
   New-NetFirewallRule -DisplayName "OdinDeck Playnite Bridge (TCP)" -Direction Inbound -Protocol TCP -LocalPort 47995 -Action Allow -Profile Any
   New-NetFirewallRule -DisplayName "OdinDeck Playnite Bridge Discovery (UDP)" -Direction Inbound -Protocol UDP -LocalPort 47996 -Action Allow -Profile Any
   ```
3. In OdinDeck, open **Settings → PC Streaming**, tap **Auto-Discover PC**, enter the 6-digit pairing code shown in Playnite, and tap **Pair**.

---

## Building from Source (Windows)

```powershell
dotnet build playnite-bridge\OdinDeckPlayniteBridge.csproj -c Release
```
