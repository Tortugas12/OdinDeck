# RomM Server Setup & Testing Guide

Connect **OdinDeck** to your self-hosted [RomM](https://github.com/rommapp/romm) server to browse and download your remote ROM library, pull BIOS firmware into the **BIOS** tab, and sync emulator save files automatically over **Home LAN** or **Tailscale**.

---

## Before You Start (Checklist)

- A running **RomM** server reachable on your home network (and optionally over [Tailscale](tailscale.md)).
- Either an **8-Digit Pairing Code** (fastest) or a **Client API Token** (`rmm_...`) from your RomM web dashboard.
- Your **ROM Folder** and **BIOS Folder** selected in **Settings → Storage & Library** (see [Local ROMs & Emulators Guide](local-roms-and-emulators.md)).
- The **RomM Server** plugin enabled under **Settings → Plugins** (enabled by default; disabling it hides the **BIOS** tab and RomM catalog cleanly without deleting settings).

---

## Step-by-Step Setup

### Step 1 — Generate Credentials in RomM
On your PC or phone browser, sign in to your RomM web dashboard and pick one of these two methods:

- **Option A — 8-Digit Pairing Code (Fastest & Easiest):**
  Open your RomM client/device pairing menu and generate a temporary **8-digit pairing code**.
- **Option B — Client API Token (Manual):**
  Open RomM **Settings → API Tokens** (or Client Tokens), create a token for OdinDeck with **full read/write permissions for ROMs, firmware/BIOS, and saves**, and copy the full `rmm_...` token.

### Step 2 — Connect OdinDeck to RomM
1. Press **`Start`** → **OdinDeck Settings** → **RomM Server**.
2. Enter **Server Address or LAN IP** (for example: `http://192.168.1.50:8080` or `https://romm.home.arpa`).
   - *Tip:* Include the port if your server runs on a custom port like `:8080`. If you leave off `http://` or `https://`, OdinDeck probes automatically.
3. *(Optional, for away-from-home access)* Enter **Tailscale Address (Optional)** (for example: `http://100.x.y.z:8080` or `https://unraid.tailnet-name.ts.net:8080`).
4. If your server uses a local self-signed HTTPS certificate, toggle **Trust Self-Signed Local Certificates** **On**.
5. Authenticate using your chosen method:
   - **With Pairing Code:** Enter the 8 digits in **Or 8-Digit Pairing Code** and tap **Pair with Code**.
   - **With API Token:** Paste your `rmm_...` token in **Client API Token** and tap **Save & Connect**.

### Step 3 — Configure BIOS & Protected Cloud Saves (Recommended)
1. Open **Settings → Storage & Library** and verify both **ROM Folder** and **BIOS Folder** are set.
2. If you use RetroArch (which expects all BIOS files in one flat `system` folder), turn **Flat BIOS Folder Layout (no console subfolders)** **On**.
3. If you want cloud save sync for emulators that store saves inside locked `/Android/data/` directories (Dolphin, DuckStation, NetherSX2, ARMSX2, Eden, Sudachi, Flycast, M64Plus FZ, Cemu), follow the [Root & Shizuku Guide](root-and-shizuku.md).

---

## How to Test & Verify It's Working

Run these four checks in order:

1. **Test 1 — Authentication & Live Reachability:**
   - Look at the status banner at the top of **Settings → RomM Server**.
   - **Expected result:** Green **`Connected as <your-username>`**. Tap **Test Connection** and confirm it succeeds with zero errors.
2. **Test 2 — Library Sync:**
   - Tap **Sync Now** and watch the top HUD **`Syncing`** activity pill until it completes.
   - Open **Systems** or **All Games** (`L1`/`R1`).
   - **Expected result:** Your remote RomM consoles and games appear with cover art and metadata.
3. **Test 3 — ROM Download & Smart Offload:**
   - Pick a small retro ROM (GB, GBA, or NES), press **`A`** (or **`X`** → **Download / Install**), and switch to the **Downloads** tab (`L1`/`R1`).
   - **Expected result:** The download completes, extracts automatically if archived, and the game launches locally.
4. **Test 4 — BIOS Firmware Tab:**
   - Switch to the **BIOS** tab in the top HUD (or tap **Open BIOS Manager** inside **Settings → RomM Server**).
   - **Expected result:** Your RomM firmware list loads and downloading a BIOS file places it cleanly inside your configured BIOS folder.

---

## Troubleshooting

- **"403 Forbidden" when syncing saves or opening BIOS:**
  - Your Client API Token is missing firmware or save permissions. OdinDeck keeps your saved token on `403` errors instead of wiping it—generate a new token in RomM with **library + firmware + saves** scopes, paste it into **Client API Token**, and tap **Save & Connect**.
- **SSL / Certificate handshake error:**
  - Toggle **Trust Self-Signed Local Certificates** **On** for local self-signed HTTPS, or verify your reverse proxy's certificate chain is valid.
- **BIOS tab is missing from the top bar:**
  - Open **Settings → Plugins** and make sure **RomM Server** is toggled **On**.
- **Works at home, fails when away from home:**
  - Make sure **Tailscale Address (Optional)** is filled in under **Settings → RomM Server** and check your [Tailscale VPN Guide](tailscale.md).
- **Downloads fail immediately:**
  - Check **Settings → Storage & Library** to confirm your **ROM Folder** is selected and that your handheld has enough free storage (shown inside the **Quick Console** via **`Start`**).
