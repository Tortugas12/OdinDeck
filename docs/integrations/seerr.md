# Seerr & Media Discovery Integration Guide

OdinDeck connects to a self-hosted **Seerr** (**Jellyseerr** / **Overseerr** API v1) server from inside **Settings → Jellyfin Media**, unlocking **Discover → Movies/TV** (and **Discover → Requests**) alongside **Redump Importer** (`Home → All Games → Systems → Streaming → Media → Discover → Downloads`) and unifying active media and ROM transfers inside **Downloads → qBittorrent**.

**Requirement:** **Seerr** requires **Jellyfin Media** to be enabled. When neither **Jellyfin + Seerr** nor **RomM + Redump Importer** is enabled and configured, the **Discover** tab stays completely hidden.

## Setup

1. In your **Seerr** (Jellyseerr / Overseerr) web dashboard, open **Settings → General** and copy your **API Key**.
2. In OdinDeck, open **Settings → Jellyfin Media** (under **Streaming & Cloud**), make sure **Enable Jellyfin Media** is on, and scroll down to **Seerr — Movies & TV Discovery**.
3. Turn on **Enable Seerr (Movies/TV)** (toggling it off later hides Seerr non-destructively without erasing your saved URLs or API key).
4. Enter your server's **LAN URL** (for example, `http://192.168.1.50:5055`), an optional **Tailscale URL** (for example, `http://100.x.x.x:5055`), and select a **Connection Mode**:
   - **Auto** *(Recommended)* — Automatically probes your LAN and Tailscale endpoints and caches the working route.
   - **LAN** — Forces the local network URL.
   - **Tailscale** — Forces the Tailscale URL.
5. Paste your **API Key** (`X-Api-Key`), optionally enable **Trust Self-Signed Local Certificates** if using self-signed HTTPS on a private LAN/Tailscale host, and select **Save & Test Connection**.
   - OdinDeck verifies access via `GET /api/v1/auth/me` and `GET /api/v1/status` and stores the key in encrypted `SecretStore` (`KEY_SEERR_API_KEY`).

> **403 Non-Wipe Guard:** If an action returns `403 Forbidden` (insufficient Seerr role permissions), OdinDeck shows an error banner without deleting your saved API key. Credentials are only cleared after a confirmed `401 Unauthorized` on `/api/v1/auth/me`.

## Unified Discover Tab

The **Discover** tab (`L1` / `R1`) uses a single-tier sub-tab bar tailored to the services you have enabled:

- **Movies/TV** *(visible when both Jellyfin and Seerr are enabled and Seerr is configured)* — Opens directly onto curated browse shelves (**Trending**, **Popular Movies**, **Popular Series**, **Upcoming**) with **Search** (`Y`) and **Refresh** actions in the header.
  - Pressing **`Y`** opens the inline search and media-type filter bar (**All / Movies / TV**) and switches to a paginated poster grid; pressing **`B`** cleanly closes search and restores focus.
  - Selecting any title opens **`SeerrDetailSheet`** with artwork, ratings, overview, availability status, and actions:
    - **Request Movie** / **Request 4K** for unrequested movies.
    - **Select Seasons & Request** for TV series, including **`PARTIALLY_AVAILABLE`** seasons that are missing episodes.
    - **Open in Media** when the title already exists in your connected **Jellyfin** library (matched automatically via TMDB `ProviderIds` with title/year fallback).
- **ROMs** *(visible when both RomM and Redump Importer are enabled and Redump Importer is configured)* — Migrated from `Downloads → Browse`. Search indexed `.torrent` catalogs with **`Y`**, filter by system via the 4-column system picker, jump via **All / # / A–Z**, and queue games directly to qBittorrent.
- **Requests (`N`)** *(visible whenever either Seerr or Redump Importer is active)* — Unifies all requested-but-not-yet-available items in one view:
  - **ROMs Downloading & Queued** — Live 3-second polling of active and queued Redump Importer ROM downloads with one-click **Cancel Priority**.
  - **Movies & TV Requests** — Defaults to the **`Active`** filter (pending, approved, and processing requests not yet available) with quick filter chips for **Active / All / Pending / Processing / Approved / Available**, plus admin **Approve**, **Decline**, and **Cancel** actions.

## Unified `Downloads → qBittorrent`

Whenever Seerr or Redump Importer is active, **Downloads → qBittorrent** merges live Seerr movie and TV downloads (including partially available seasons downloading missing episodes via Radarr/Sonarr) alongside active Redump Importer ROM transfers and seeding rows.

## Gamepad & XR 3D SBS Support

- **Gamepad Parity:** Full D-pad navigation across shelves, grids, detail sheets, season pickers, and unified requests; **`Y`** opens search/filters; **`B`** dismisses detail sheets, pickers, and overlays cleanly. All status banners auto-clear after **4 seconds** (or immediately via **Dismiss**).
- **XR Spatial 3D SBS (`3840×1080`):** In 3D SBS mode, **Discover** automatically switches to **`SpatialDiscoverStage`**, matching **All Games**, **Systems**, and **Media (Jellyfin)** with a floating 3D XMB poster ribbon for **Movies/TV**, floating 3D XMB list ribbons for **ROMs** and **Requests**, floating `HUD_ANCHOR` sub-tab/action pills, and `SbsDepthPlane.OVERLAY` filter bars and detail sheets.
