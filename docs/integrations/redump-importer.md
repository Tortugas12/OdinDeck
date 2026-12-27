# Redump Importer Integration Guide

OdinDeck optionally connects to a self-hosted **Redump Importer (`v1.4.1+`)** server so you can browse indexed `.torrent` catalogs in **Discover → ROMs**, track active and queued ROM downloads alongside Movie/TV requests in **Discover → Requests**, monitor active transfers and seeding in **Downloads → qBittorrent**, and manage soft-deleted Trash items inside **Downloads → Trash**.

**Requirement:** **Redump Importer** requires **RomM Server** to be enabled. When neither **RomM + Redump Importer** nor **Jellyfin + Seerr** is enabled and configured, the **Discover** tab stays hidden. When both **RomM** and **Jellyfin** are disabled, the **Downloads** tab stays hidden.

## Setup

1. In your **Redump Importer** web dashboard (`v1.4.1+`), open **API Tokens** and create a personal Bearer token (starts with `ri_`).
2. In OdinDeck, open **Settings → RomM Server** (under **Streaming & Cloud**), make sure **Enable RomM Server** is on, and scroll down to **Redump Importer — ROM Discovery** to toggle **Enable Redump Importer (ROMs)** on (toggling it off later hides Redump Importer non-destructively without erasing your saved URLs or token).
3. Enter your server's LAN address (for example, `http://192.168.1.50:8765`), an optional Tailscale address for remote access, and your Bearer API token.
4. Enable **Trust Self-Signed Local Certificates** only if your LAN server uses a self-signed HTTPS certificate (strictly limited to private LAN/Tailscale hosts).
5. Select **Save & Connect**. OdinDeck verifies the token via `GET /api/auth/me` and stores it in encrypted `SecretStore` (`KEY_REDUMP_IMPORTER_TOKEN`).

> **403 Non-Wipe Guard:** If your account lacks permission for an action (`403 Forbidden`), OdinDeck displays an error banner without clearing your saved token. Credentials are only cleared after a confirmed `401 Unauthorized` from `/api/auth/me`.

## Discover & Downloads Hub Sub-Tabs

Once enabled and connected, Redump Importer integrates across **Discover** and **Downloads** (`L1` / `R1`):

- **Discover → ROMs** — Search across all loaded Redump Importer catalogs with **`Y`** (inline filter bar), a single **`System: All ▾`** button that opens a 4-column stereo-safe system picker grid with game counts, an **`All / # / A–Z`** jump bar, synced top and bottom Prev/Next pagination, and permission-gated **Queue Download**.
- **Discover → Requests** — Displays your currently downloading and queued ROMs (live 3-second polling with **Cancel Priority**) right alongside pending/active **Seerr** movie and TV requests so all requested-but-not-yet-available items live in one place.
- **Downloads → Device Downloads** — Visible whenever RomM or Jellyfin is enabled, and filtered strictly to enabled services (RomM ROMs and/or Jellyfin offline media with pause, resume, cancel, and clear finished).
- **Downloads → qBittorrent** — Live polling while **Downloads** is on screen. Shows active Redump Importer progress bars, download speed, seeds/peers, ETA, **`Importing…`** when a queued game hits 100%, and **`Seeding`** rows with seed time, ratio, and upload speed—merged alongside active **Seerr** movie and TV downloads when Seerr is enabled. Users with `download_games` permission can **Cancel Priority** (preserving mega-torrents) or **Stop Seeding** with confirmation dialogs.
- **Downloads → Trash** — Visible only when your account holds Trash permissions (`restore_trash`, `empty_trash`, `delete_own_items`, `delete_any_items`, or Admin). Supports per-item **Restore** (triggers a best-effort RomM scan on the server) and permission-gated **Empty Trash (Delete Permanently)** with a confirmation dialog.

## XR 3D SBS & Gamepad Compatibility

- **Discover → ROMs** and **Discover → Requests** render inside OdinDeck's dedicated **`SpatialDiscoverStage`** 3D XMB layout in VITURE Beast 3D SBS mode (`3840×1080`).
- Every confirmation dialog and the 4-column System picker grid uses `ConsoleAlertDialog` with `.consoleDialogKeys(...)` so it renders on true 3D planes in VITURE Beast 3D SBS mode and dismisses cleanly on `B` / `Back`.
- Live polling pauses automatically whenever you leave the active tab or background OdinDeck (`repeatOnLifecycle(Lifecycle.State.RESUMED)`).
