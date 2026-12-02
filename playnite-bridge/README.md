# OdinDeck Playnite Bridge (`v0.7.0`)

A lightweight **Playnite 10** generic plugin (`net462`, `PlayniteSDK 6.19.0`) that exposes your PC game library to **OdinDeck** over LAN and Tailscale.

## Features

- **UDP LAN Auto-Discovery (Port `47996`)**: Responds to `ODINDECK_DISCOVER_V1` broadcasts with your PC's hostname, LAN IP, Tailscale CGNAT IP (`100.64.0.0/10`), and HTTP port (never broadcasts tokens or secrets).
- **6-Digit Quick Pairing (`POST /api/v1/pair`)**: Time-limited (10 minutes) and rate-limited (5 failed attempts) pairing endpoint that sends your Bearer Token, LAN IP, Tailscale IP, Wake-on-LAN MAC address, and port to OdinDeck in one step.
- **1-Click Windows Firewall Helper**: Opens inbound TCP `47995` and UDP `47996` with **`-Profile Any`** so both Home Wi-Fi and Tailscale virtual adapters work without manual firewall edits.
- **Pure `TcpListener` HTTP/1.1 Server (Port `47995`)**: Requires no Windows HTTP.sys / `netsh urlacl` reservations.
- **Endpoints**:
  - `POST /api/v1/pair` *(unauthenticated, 6-digit code required)*
  - `GET /api/v1/health` *(Bearer token)*
  - `GET /api/v1/games` *(Bearer token)*
  - `GET /api/v1/covers/{gameId}` *(Bearer token)*
  - `POST /api/v1/games/{gameId}/install` *(Bearer token)*
  - `POST /api/v1/games/{gameId}/launch` *(Bearer token)*

---

## Installation

### Option 1 — 1-Click `.pext` Package (Recommended)
1. Download [`../releases/OdinDeckPlayniteBridge-v0.7.0.pext`](../releases/OdinDeckPlayniteBridge-v0.7.0.pext).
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
3. In OdinDeck on your handheld, open **Settings → PC Streaming**:
   - Tap **Discover PC on LAN** (or enter your PC's LAN/Tailscale IP manually).
   - Type the **6-Digit Quick Pairing Code** shown in Playnite and tap **Pair PC**.
   - Optionally enter your **Apollo** Web Admin credentials (port `47990`) and tap **Test PC Connection**.

---

## Building & Packaging from Source

Requires the `.NET SDK` (`net462` reference assemblies are restored automatically via NuGet):

```bash
dotnet build playnite-bridge/OdinDeckPlayniteBridge.csproj -c Release
```

Output binaries are written to `playnite-bridge/bin/Release/` (`OdinDeckPlayniteBridge.dll` and `extension.yaml`). To create a `.pext` installer archive, zip `OdinDeckPlayniteBridge.dll` and `extension.yaml` at the root of the archive and rename the file to `.pext`.
