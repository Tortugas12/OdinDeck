# Jellyfin Integration Guide

OdinDeck includes a built-in **Jellyfin** client (`PluginId.JELLYFIN`) for browsing Movies and TV Shows and watching them directly on your handheld or external/XR display via AndroidX Media3 (ExoPlayer), with optional external player handoff (MPV, VLC, Findroid, or the official Jellyfin app).

## Setup

1. Open **Settings → Jellyfin Media** (under **Streaming & Cloud**) and toggle **Enable Jellyfin Media** on. (Optional **Seerr — Movies & TV Discovery** settings also live at the bottom of this page once Jellyfin is enabled.)
2. Enter your Jellyfin server address (for example, `192.168.1.50:8096`, `100.x.x.x:8096` over Tailscale, or `https://jellyfin.example.com`). OdinDeck automatically probes `http://` first for private LAN/Tailscale hosts and `https://` for public domains.
3. Choose a sign-in method:
   - **Quick Connect (Recommended for Gamepad):** Select **Quick Connect** to generate a 6-digit code, then approve it from your Jellyfin web dashboard (**User Menu -> Quick Connect**).
   - **Username & Password:** Sign in directly with your Jellyfin credentials.
4. Access tokens and device IDs are stored in OdinDeck's encrypted `SecretStore`. Self-signed certificate trust defaults to **off** and, when enabled, is restricted strictly to private LAN/Tailscale hosts.

## Browsing & Search

- **Media Tab (`L1` / `R1`):** Browse **Discover** (Continue Watching, Next Up, Recently Added), **Movies**, and **TV Shows** (with Season & Episode drill-down) via `L2` / `R2` sub-tabs. Turning off Jellyfin hides the **Media** tab unless local videos are detected, in which case only the populated local sub-tabs (**Movies** and/or **TV Shows**) remain visible.
- **Home Continue Watching:** Optionally display your active Jellyfin Continue Watching row directly on the OdinDeck Home screen.
- **Global Search (`R2` / `Ctrl+K`):** Search across your Jellyfin Movies and TV Shows alongside games, Android apps, and settings.
- **Seerr / Media Discovery Cross-Link:** Jellyfin items fetch `ProviderIds` (`Tmdb`), allowing **Discover → Movies/TV** (see [seerr.md](seerr.md)) to recognize titles already in your Jellyfin library and jump straight into playback via **Open in Media**, while still letting you request missing episodes for partially available TV seasons.

## Built-In Media3 Player Controls

| Input | Action |
| :--- | :--- |
| **`A` / `DPAD_CENTER`** | Play / Pause (and show HUD) |
| **`DPAD_LEFT` / `DPAD_RIGHT`** | Seek `-10s` / `+30s` |
| **`L1` / `R1`** | Previous / Next Episode |
| **`Y`** | Open Audio & Subtitle Track Picker |
| **`B` / `Back`** | Stop playback, sync resume position to Jellyfin, and return |

OdinDeck attempts **Direct Play** first and automatically falls back to **HLS transcoding** if the server or device requires it. Playback progress is reported to Jellyfin every 10 seconds and on pause/stop so Continue Watching stays synced across all your devices. You can also launch any title in an installed external player from the item detail sheet or player HUD.
