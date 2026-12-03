# RomM Server Setup & Testing Guide

Connect **OdinDeck** to your self-hosted [RomM](https://github.com/rommapp/romm) server to browse and download your remote ROM library, pull BIOS firmware into the **BIOS** tab, and sync emulator save files over LAN or Tailscale.

---

## What You Need

- A running **RomM** server accessible on your home network (and optionally over [Tailscale](tailscale.md)).
- A **Client API Token** (starts with `rmm_`) **or** an **8-Digit Pairing Code** generated from your RomM web dashboard.
- Your **Base ROM Folder** and **BIOS Folder** selected in OdinDeck under **Settings → Storage & Library**.
- The **RomM Server** plugin enabled under **Settings → Plugins** (enabled by default).

---

## Step-by-Step Setup

### 1. Generate Credentials in RomM
On your PC or phone browser, sign in to your RomM web interface and choose one of these two authentication methods:

- **Option A — 8-Digit Pairing Code (Fastest):**
  Open your RomM user/client pairing dialog and generate a temporary **8-digit pairing code**.
- **Option B — Client API Token (Manual):**
  Open RomM **Settings → API Tokens** (or Client Tokens), create a token for OdinDeck with read/write permissions (including saves/firmware if you use cloud saves and BIOS downloads), and copy the full `rmm_...` token.

### 2. Configure RomM in OdinDeck
1. Press **`Start`** → **OdinDeck Settings** → **RomM Server**.
2. Enter **Server Address or LAN IP** (for example: `http://192.168.1.50:8080` or `https://romm.home.arpa`).
   - If you omit `http://` or `https://`, OdinDeck probes automatically.
3. *(Optional)* Enter **Tailscale Address (Optional)** (for example: `http://100.x.y.z:8080` or `https://unraid.tailnet-name.ts.net:8080`) so OdinDeck seamlessly fails over when you leave home.
4. If your server uses a local self-signed HTTPS certificate, turn on **Trust Self-Signed Local Certificates**.
5. Authenticate using your chosen method:
   - **With Pairing Code:** Type the code into **Or 8-Digit Pairing Code** and select **Pair with Code**.
   - **With API Token:** Paste your token into **Client API Token** and select **Save & Connect**.

### 3. Configure BIOS & Cloud Save Folders (Recommended)
1. Open **Settings → Storage & Library**.
2. Tap **Select ROM Folder** and **Select BIOS Folder** if you have not picked them yet.
3. If your emulator expects all BIOS files in a single flat directory (such as RetroArch's `system` folder), enable **Flat BIOS Folder Layout (no console subfolders)**.
4. If any of your emulators store saves inside protected `/Android/data/` directories, see the [Root & Shizuku Guide](root-and-shizuku.md) to unlock cloud save sync for those folders.

---

## How to Test & Verify It's Working

Run through these four quick checks to confirm every part of the RomM integration works end-to-end:

1. **Verify Authentication & Connection:**
   - In **Settings → RomM Server**, check the status banner at the top. It should show **`Connected as <your-username>`** in green.
   - Tap **Test Connection** to confirm live reachability without errors.
2. **Verify Library Sync:**
   - Tap **Sync Now**. Wait for the top HUD activity pill (`Syncing`) to finish.
   - Open the **Systems** or **All Games** tab and confirm your remote RomM consoles and games appear with cover art.
3. **Verify ROM Download:**
   - Pick a small retro ROM (such as a GB, GBA, or NES game) and select **Download**.
   - Switch to the **Downloads** tab (`L1`/`R1`) and confirm the transfer completes and the game becomes playable locally.
4. **Verify BIOS Tab:**
   - Switch to the **BIOS** tab (or tap **Open BIOS Manager** from **Settings → RomM Server**).
   - Confirm your RomM firmware list loads and try downloading one BIOS file to your configured BIOS folder.

---

## Troubleshooting

- **"403 Forbidden" or missing saves/BIOS:** Your Client API Token may lack firmware or save scopes. OdinDeck preserves your credentials on `403` errors instead of wiping them—recreate the token with full library, firmware, and save permissions and save it again.
- **SSL / Certificate handshake error:** Turn on **Trust Self-Signed Local Certificates** if you use a self-signed cert on LAN, or verify your reverse proxy's certificate chain.
- **BIOS tab is missing from the top bar:** Open **Settings → Plugins** and make sure **RomM Server** is toggled **On**.
- **Works at home, fails away from home:** Add your server's Tailscale IP or MagicDNS address in **Tailscale Address (Optional)** and verify your [Tailscale VPN setup](tailscale.md).
