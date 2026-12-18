# Redump Importer Integration Guide

OdinDeck optionally connects to a self-hosted **Redump Importer (`v1.4.1+`)** server so you can browse indexed `.torrent` catalogs, queue games to qBittorrent on your server, monitor active transfers and seeding, and manage soft-deleted Trash items directly inside the **Downloads** tab.

When Redump Importer is not configured (server URL left blank), OdinDeck hides the sub-tab bar completely and **Downloads** behaves identically to the standard local RomM download queue.

## Setup

1. In your **Redump Importer** web dashboard (`v1.4.1+`), open **API Tokens** and create a personal Bearer token (starts with `ri_`).
2. In OdinDeck, open **Settings → RomM Server** and scroll to **Redump Importer (Optional)**.
3. Enter your server's LAN address (for example, `http://192.168.1.50:8765`), an optional Tailscale address for remote access, and your Bearer API token.
4. Enable **Trust Self-Signed Local Certificates** only if your LAN server uses a self-signed HTTPS certificate (strictly limited to private LAN/Tailscale hosts).
5. Select **Save & Connect**. OdinDeck verifies the token via `GET /api/auth/me` and stores it in encrypted `SecretStore` (`KEY_REDUMP_IMPORTER_TOKEN`).

> **403 Non-Wipe Guard:** If your account lacks permission for an action (`403 Forbidden`), OdinDeck displays an error banner without clearing your saved token. Credentials are only cleared after a confirmed `401 Unauthorized` from `/api/auth/me`.

## Downloads Hub Sub-Tabs

Once connected, the **Downloads** tab (`L1` / `R1`) displays a controller-friendly sub-tab bar:

- **RomM** *(RomM → Handheld Downloads)* — Always visible. Your existing local handheld download queue (pause, resume, cancel, clear finished).
- **qBittorrent** *(redump-importer • Unraid)* — Live 5-second polling while **Downloads** is on screen. Shows active progress bars, download speed, seeds/peers, ETA, **`Importing…`** when a queued game hits 100%, and **`Seeding`** rows with seed time, ratio, and upload speed. Users with `download_games` permission can **Cancel Priority** (preserving mega-torrents) or **Stop Seeding** with confirmation dialogs.
- **Browse** — Search across all loaded Redump Importer catalogs with an inline search bar, a single **`System: All ▾`** button that opens a 4-column stereo-safe system picker grid with game counts, an **`All / # / A–Z`** jump bar, synced top and bottom Prev/Next pagination, and permission-gated **Queue Download**.
- **Trash** — Visible only when your account holds Trash permissions (`restore_trash`, `empty_trash`, `delete_own_items`, `delete_any_items`, or Admin). Supports per-item **Restore** (triggers a best-effort RomM scan on the server) and permission-gated **Empty Trash (Delete Permanently)** with a confirmation dialog.

## XR 3D SBS & Gamepad Compatibility

- Every confirmation dialog and the 4-column System picker grid uses `ConsoleAlertDialog` with `.consoleDialogKeys(...)` so it renders on true 3D planes in VITURE Beast 3D SBS mode and dismisses cleanly on `B` / `Back`.
- Live polling pauses automatically whenever you leave the **Downloads** tab or background OdinDeck (`repeatOnLifecycle(Lifecycle.State.RESUMED)`).
