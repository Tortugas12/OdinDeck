# Tailscale VPN Setup & Testing Guide

Pair **OdinDeck** with the official **Tailscale** Android app for automatic **Home LAN ↔ Tailscale** failover across RomM, PC Streaming (Apollo & Playnite Bridge), and USBAnywhere—plus a 1-tap VPN toggle in the Quick Console and an emerald **`TS`** status badge in the top HUD.

---

## What You Need

- A free or paid [Tailscale](https://tailscale.com/) account.
- The official **Tailscale** Android app (`com.tailscale.ipn`) installed from the Google Play Store on your handheld.
- Tailscale installed and signed in to the same tailnet on your **RomM server** and/or **Windows gaming PC**.
- The **Tailscale VPN** plugin enabled in OdinDeck under **Settings → Plugins** (enabled by default).

---

## Step-by-Step Setup

### 1. Sign In to Tailscale on Your Handheld
1. Open the **Tailscale** app on your handheld and sign in to your tailnet.
2. Toggle Tailscale **On** once and accept Android's system **VPN Connection Request** prompt.
3. Note the `100.x.y.z` Tailscale IP (or MagicDNS hostname ending in `.ts.net`) of your RomM server and gaming PC from the Tailscale app or admin console.

### 2. Configure Routing Mode in OdinDeck
1. Open **Settings → Tailscale VPN**.
2. Choose your preferred **Routing Mode**:
   - **Auto (Recommended):** Uses your fast local LAN address while on home Wi-Fi/Ethernet, and automatically prefers your Tailscale address when you are off Wi-Fi or when LAN fails.
   - **Prefer LAN:** Always tries LAN first, falling back to Tailscale only if LAN is unreachable.
   - **Force Tailscale:** Always routes through your Tailscale address first (useful for testing remote access while still at home).

### 3. Add Tailscale Addresses to Your Services
- **RomM:** Open **Settings → RomM Server** and enter your server's Tailscale URL in **Tailscale Address (Optional)** (e.g., `http://100.x.y.z:8080` or `https://server.tailnet.ts.net:8080`).
- **PC Streaming:** Open **Settings → PC Streaming** and verify **PC Tailscale IP or MagicDNS (Optional)** is filled in (Playnite Bridge pairing auto-fills this if Tailscale is running on your PC).

---

## How to Test & Verify It's Working

1. **Test VPN Detection & HUD Badge:**
   - Open **Settings → Tailscale VPN** and tap **Connect Tailscale** (or toggle Tailscale from the Right **Quick Console** via **`Start`**).
   - Confirm **VPN Status** changes to **`Connected (100.x.y.z)`** in green.
   - Return to the main launcher and confirm the emerald **`TS`** badge appears in the top-right HUD.
2. **Test Remote Failover While Still at Home:**
   - In **Settings → Tailscale VPN**, temporarily switch Routing Mode to **Force Tailscale**.
   - Open **Settings → RomM Server** and tap **Test Connection** (and/or **Settings → PC Streaming** → **Test PC Connection**).
   - Confirm both succeed over the Tailscale tunnel.
   - Switch Routing Mode back to **Auto** when finished.
3. **Test Disconnect:**
   - Tap **Disconnect** in **Settings → Tailscale VPN** (or toggle it off in the Quick Console) and confirm the **`TS`** badge disappears from the top HUD.

---

## Troubleshooting

- **"Connect Tailscale" doesn't activate the VPN on Android 15:** Android 15 aggressively stops background apps if they have not been opened recently. Tap **Open Tailscale App**, toggle the VPN on once, and disable battery optimization for Tailscale in Android's App Info settings (**Battery → Unrestricted**).
- **Status says "Installed • Disconnected" even though Tailscale is open:** Make sure the toggle inside the Tailscale app is actually switched on and assigned a `100.64.0.0/10` IP address.
- **Playnite Bridge or RomM times out over Tailscale:** Verify your Windows Firewall rules allow `-Profile Any` (not just Private networks—see the [PC Streaming Guide](pc-streaming.md)) and confirm MagicDNS or the `100.x.y.z` IP is reachable from your handheld.
