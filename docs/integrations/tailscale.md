# Tailscale VPN Setup & Testing Guide

Pair **OdinDeck** with the official **Tailscale** Android app for automatic **Home LAN ↔ Tailscale** failover across **RomM**, **PC Streaming** (Apollo & Playnite Bridge), and **USBAnywhere**—complete with a 1-tap toggle in the Right **Quick Console** (`Start`) and an emerald **`TS`** badge in the top HUD.

---

## Before You Start (Checklist)

- A free or paid [Tailscale](https://tailscale.com/) account.
- The official **Tailscale** Android app (`com.tailscale.ipn`) installed from Google Play on your handheld.
- Tailscale installed and signed in to the **same tailnet** on your **RomM server** and/or **Windows gaming PC**.
- **Tailscale VPN** toggled **On** in **Settings → Plugins** (enabled by default).

---

## Step-by-Step Setup

### Step 1 — Sign In & Approve VPN Permission on Your Handheld
1. Open the **Tailscale** app on your handheld and sign in to your tailnet.
2. Switch Tailscale **On** once and accept Android's **Connection request** VPN popup.
3. Open **Android Settings → Apps → Tailscale → App battery usage** and set it to **Unrestricted** (especially important on **Android 15** / AYN Odin 3 Pro so Android does not block background VPN toggles).
4. Write down the `100.x.y.z` Tailscale IP (or `.ts.net` MagicDNS hostname) of your RomM server and gaming PC from the Tailscale app.

### Step 2 — Choose Your Routing Mode in OdinDeck
1. Press **`Start`** → **OdinDeck Settings** → **Tailscale VPN**.
2. Under **Connection Routing Mode**, pick the mode that fits your setup:
   - **Auto *(Recommended)*:** Uses your fast local LAN address on home Wi-Fi/Ethernet and automatically switches to Tailscale when you're away from home or if LAN fails.
   - **Prefer LAN:** Always tries LAN first, falling back to Tailscale only if LAN is unreachable.
   - **Force Tailscale:** Always routes through Tailscale first (great for testing remote access while still sitting on your couch at home).

### Step 3 — Add Tailscale Addresses to Your Services
- **RomM:** Open **Settings → RomM Server** → enter your server's Tailscale URL in **Tailscale Address (Optional)** (e.g., `http://100.x.y.z:8080` or `https://server.tailnet.ts.net:8080`) → tap **Save & Connect**.
- **PC Streaming:** Open **Settings → PC Streaming** → confirm **PC Tailscale IP or MagicDNS (Optional)** is filled in (Playnite Bridge pairing fills this automatically when Tailscale is active on your PC) → tap **Save PC Streaming Settings**.

---

## How to Test & Verify It's Working

Run these three checks in order:

1. **Test 1 — Quick Toggle & `TS` HUD Badge:**
   - In **Settings → Tailscale VPN**, tap **Connect Tailscale** (or press **`Start`** → toggle **Tailscale VPN** **On**).
   - **Expected result:** **VPN Status** changes to green **`Connected (100.x.y.z)`**, and an emerald **`TS`** badge appears in the top-right HUD of the main launcher.
2. **Test 2 — Verify Remote Failover While Still at Home:**
   - In **Settings → Tailscale VPN**, temporarily switch **Connection Routing Mode** to **Force Tailscale**.
   - Open **Settings → RomM Server** → tap **Test Connection** (and/or **Settings → PC Streaming** → **Test PC Connection**).
   - **Expected result:** Both succeed cleanly over your Tailscale tunnel. Switch **Connection Routing Mode** back to **Auto** when done.
3. **Test 3 — Clean Disconnect:**
   - Tap **Disconnect** in **Settings → Tailscale VPN** (or toggle it off in the Quick Console).
   - **Expected result:** **VPN Status** returns to `Installed • Disconnected` and the **`TS`** badge disappears from the top HUD.

---

## Troubleshooting

- **"Connect Tailscale" doesn't turn the VPN on (especially on Android 15):**
  - Android 15 restricts background broadcasts to apps that haven't been opened recently or are battery-optimized. Tap **Open Tailscale App**, toggle Tailscale on once, and set Tailscale's **App battery usage** to **Unrestricted**.
- **VPN Status says `Installed • Disconnected` even though the Tailscale app is open:**
  - Confirm the main toggle inside the Tailscale app is switched **On** and displays an active `100.64.0.0/10` IP address.
- **RomM or Playnite Bridge times out over Tailscale:**
  - On Windows, confirm your Playnite Bridge firewall rules use **`-Profile Any`** (see [PC Streaming Guide](pc-streaming.md)).
  - Confirm you can ping or open the `100.x.y.z` IP directly in your handheld's browser (if MagicDNS isn't enabled on your tailnet, use the raw `100.x.y.z` IP instead of `.ts.net`).
