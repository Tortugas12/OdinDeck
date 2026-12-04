# Local ROMs, Emulators, BIOS & Smart Storage Setup Guide

**OdinDeck** works 100% offline with local ROMs stored on your handheld's internal storage or microSD card—no server or root required. It uses Android's least-privilege **Storage Access Framework (SAF)** folder picker to scan your ROMs, auto-detects **21 supported Android emulators**, manages BIOS files, and lets you reclaim storage with **1-tap Smart Storage Offload**.

---

## How Local Storage & Emulators Work

- **Folder-Per-Console Layout:** Put your ROMs inside a single base folder (for example, `ROMS/`) with one subfolder per console named after the system slug (e.g., `ROMS/gba/`, `ROMS/snes/`, `ROMS/ps2/`, `ROMS/gc/`, `ROMS/3ds/`).
- **Automatic Emulator Matching:** OdinDeck ships with a built-in registry (`emulators.json`) covering **21 emulators** across classic and modern consoles. When you launch a game, OdinDeck picks the best installed emulator automatically—and you can override the emulator per console or per individual game anytime.
- **Smart Storage Offload:** For games synced from RomM, **Offload ROM** deletes the local ROM file to free up gigabytes of space while keeping your playtime, favorites, artwork, and saves intact so you can re-download with one tap later.

---

## Supported Emulators (Built-In Auto-Detection)

| Console / Platform | Auto-Detected Emulators | Protected `/Android/data/` Saves? |
|---|---|---|
| **Retro (NES, SNES, GB/GBC/GBA, Genesis, SMS, GG, Sega CD, 32X, Saturn, PCE, Arcade/FBNeo/MAME, Neo Geo, NGP, WonderSwan, Atari)** | RetroArch (`aarch64`, standard, `ra32`) | No |
| **Nintendo 64 (`n64`)** | M64Plus FZ (Pro / Free / Alpha), RetroArch | Yes (M64Plus FZ) |
| **GameCube & Wii (`gc`, `ngc`, `wii`)** | Dolphin (Official, MMJR, Handheld) | Yes |
| **Nintendo DS (`nds`, `ds`)** | melonDS (Release / Nightly / Dev), RetroArch | No |
| **Nintendo 3DS (`3ds`, `n3ds`)** | Azahar, Lime3DS | No |
| **Wii U (`wiiu`)** | Cemu Android | Yes |
| **Nintendo Switch (`switch`, `nsw`)** | Eden, Sudachi | Yes |
| **PlayStation 1 (`psx`, `ps1`)** | DuckStation, RetroArch | Yes (DuckStation) |
| **PlayStation 2 (`ps2`)** | ARMSX2, NetherSX2 | Yes |
| **PlayStation 3 (`ps3`)** | ARMSX3 | No |
| **PSP (`psp`)** | PPSSPP (Gold / Free / Legacy), RetroArch | No |
| **PS Vita (`psvita`, `vita`)** | Vita3K | No |
| **Dreamcast / Naomi / Atomiswave (`dc`, `dreamcast`)** | Flycast, RetroArch | Yes (Flycast) |
| **Original Xbox (`xbox`, `ogxbox`)** | hakuX | No |
| **Xbox 360 (`xbox360`, `x360`)** | XenDroid, XenDroid+, Xenia | No |
| **Local PC Shortcuts (`pc`, `steam`, `windows`)** | GameNative, DroidDeck | No |

> **Need cloud save sync for "Yes" emulators above?** See the [Root & Shizuku Guide](root-and-shizuku.md).

---

## Before You Start (Checklist)

- A base **ROMs folder** on internal storage or your microSD card with console subfolders (e.g., `ROMS/gba`, `ROMS/snes`, `ROMS/psx`, `ROMS/ps2`, `ROMS/gc`, `ROMS/switch`).
- At least one supported emulator installed from Google Play, GitHub, or Obtainium—and **opened once** so the emulator itself has permission to read your ROM folder and (for RetroArch) has downloaded its cores.
- *(Optional)* A **BIOS folder** (for example, `RetroArch/system` or `ROMS/BIOS`) for systems that require firmware (PS1, PS2, Dreamcast, GBA, Sega CD, Saturn, Switch keys, etc.).

---

## Step-by-Step Setup

### Step 1 — Pick Your ROM & BIOS Folders
1. Press **`Start`** → **OdinDeck Settings** → **Storage & Library**.
2. Tap **Select ROM Folder** and navigate to your base ROMs folder in Android's folder picker, then tap **Use this folder → Allow**.
3. Tap **Select BIOS Folder** and pick your BIOS/firmware folder (for RetroArch users, picking your `RetroArch/system` folder is ideal).
4. If your emulator expects all BIOS files loose in one directory (like RetroArch's `system` folder), toggle **Flat BIOS Folder Layout (no console subfolders)** **On**. Leave it **Off** if you want OdinDeck to organize BIOS files into console subfolders.
5. *(Optional)* Tap **Select Themes Folder** if you use custom theme packs.

### Step 2 — Scan Your Local ROMs
1. In **Settings → Storage & Library**, tap **Scan Local ROMs**.
2. Wait a few seconds for the scan to finish. OdinDeck indexes every supported ROM extension, collapses multi-disc sets cleanly, and populates **Systems** and **All Games**.

### Step 3 — Verify Your Installed Emulators
1. In **OdinDeck Settings**, open **Emulators** from the left rail.
2. Check the header summary (`X of 21 supported emulators installed on this device`).
3. Confirm each emulator you installed shows **`Installed`** in green.

### Step 4 — Set Up Per-Console or Per-Game Overrides (Optional)
If you have two emulators for the same system (for example, both **DuckStation** and **RetroArch** for PS1, or both **Eden** and **Sudachi** for Switch):
- **Per-Game Override:** Highlight a game → press **`X`** → **Game Details & Artwork** → choose your preferred emulator (and RetroArch core if applicable) for that specific title.
- **Local PC Shortcut Files (GameNative / DroidDeck):** Place a `.txt` shortcut file inside your `pc` / `steam` ROM folder containing either a numeric Steam App ID (`620`), a `steam://rungameid/620` URI, or `source=STEAM` + `app_id=620` key-value lines. OdinDeck parses it automatically and launches directly into GameNative or DroidDeck.

### Step 5 — Manage Disk Space with Smart Storage Manager
1. Open **Settings → Storage & Library** and scroll down to **Smart Storage Manager**.
2. Review the per-console storage breakdown (`X installed • Y GB`).
3. To free space for any RomM-backed system, tap **Offload ROM** next to that console (or press **`X`** on a single game → **Delete Local ROM**). Your saves, artwork, favorites, and playtime remain preserved.

---

## How to Test & Verify It's Working

1. **Test 1 — Folder Binding:**
   - Open **Settings → Storage & Library** and confirm **ROM Folder:** and **BIOS Folder:** both show your chosen folder names (not `Not selected`).
2. **Test 2 — Local Scan & Systems Tab:**
   - Tap **Scan Local ROMs**, then exit Settings and switch to **Systems** (`L1`/`R1`).
   - **Expected result:** Every console subfolder containing valid ROMs appears as a system tile with its game count.
3. **Test 3 — Game Launch & Return:**
   - Open a console, pick a game, and press **`A`** to launch.
   - **Expected result:** The matching emulator opens directly into the game (no manual file browsing). Press your handheld's **Home** button (or exit the emulator) and confirm you land right back in OdinDeck with playtime tracked.
4. **Test 4 — Smart Storage Breakdown:**
   - Return to **Settings → Storage & Library** → **Smart Storage Manager**.
   - **Expected result:** Your installed consoles appear with accurate game counts and gigabyte totals.

---

## Troubleshooting

- **"Scan Local ROMs" finds 0 games:**
  - Make sure you selected the **parent** `ROMS/` folder (containing subfolders like `gba/`, `snes/`, `ps2/`), not an individual console subfolder directly.
  - Check that your subfolder names match standard console slugs (`nes`, `snes`, `gba`, `n64`, `gc`, `wii`, `nds`, `3ds`, `psx`, `ps2`, `psp`, `dc`, `switch`, etc.).
- **Emulator opens to its main menu instead of booting the ROM:**
  - Open the emulator standalone once and grant it storage/folder permission for your ROM directory.
  - For **RetroArch**, open RetroArch → **Online Updater → Core Downloader** and make sure the core for that console is actually downloaded (e.g., `snes9x`, `mgba`, `mupen64plus_next`, `pcsx_rearmed`, `ppsspp`).
- **Emulator says "Installed" in Android, but "Not Installed" in OdinDeck:**
  - Check the exact package names in **Supported Emulators** above—unofficial forks with custom package IDs can still be used by setting a custom emulator override.
- **Multi-disc PS1/PS2/Dreamcast games show up multiple times:**
  - Use `.m3u` playlist files or keep disc files named consistently (e.g., `Game (Disc 1).chd`, `Game (Disc 2).chd`) so OdinDeck's `MultiDiscManager` groups them into a single clean game tile.
- **Can't pick the root of internal storage or SD card in Android's folder picker:**
  - Android blocks apps from picking the literal root directory (`/storage/emulated/0`). Create a dedicated subfolder such as `ROMS` and select that folder instead.
