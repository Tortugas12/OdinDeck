# Artwork Scrapers Setup & Testing Guide

**OdinDeck** includes a built-in, always-on **4-source artwork scraping pipeline** to fetch crisp square/portrait covers and widescreen hero banners for both local ROMs and synced libraries.

---

## Supported Artwork Sources

| Source | Best For | Account / API Key Required? |
|---|---|---|
| **Libretro Thumbnails** | Classic retro consoles (NES, SNES, GBA, PS1, N64, etc.) | **No** — built-in and ready out of the box |
| **SteamGridDB** | High-res modern & retro covers, square grids, and widescreen hero banners | Free API Key ([steamgriddb.com](https://www.steamgriddb.com/profile/preferences/api)) |
| **ScreenScraper** | Authentic retro box art, wheels, and fanart | Free ScreenScraper account (+ optional Developer ID/Password) |
| **IGDB (Twitch API)** | Broad cross-platform cover art & metadata across all generations | Free Twitch Developer Client ID & Client Secret |

---

## Step-by-Step Setup

Open **Settings → Artwork Scrapers** in OdinDeck. You can enable any combination of the four sources below.

### 1. Libretro Thumbnails (Zero Setup)
- Toggle **Libretro Thumbnails (Built-in, No Key Needed)** **On**. No credentials are required.

### 2. SteamGridDB (Recommended for Covers & Heroes)
1. Sign in to [SteamGridDB](https://www.steamgriddb.com/) (via Steam) and open **Preferences → API** (`https://www.steamgriddb.com/profile/preferences/api`).
2. Generate a personal **API Key** and copy it.
3. In OdinDeck (**Settings → Artwork Scrapers**), toggle **SteamGridDB (Covers & Heroes)** **On** and paste the key into **SteamGridDB API Key**.

### 3. ScreenScraper (Recommended for Retro Box Art)
1. Create a free account at [ScreenScraper.fr](https://www.screenscraper.fr/).
2. In OdinDeck, toggle **ScreenScraper (Retro Box Art & Fanart)** **On**.
3. Enter your ScreenScraper **Username** and **Password**.
4. *(Optional)* If you have registered ScreenScraper developer credentials, enter your **Dev ID** and **Dev Password** as well.

### 4. IGDB via Twitch Developer API (Optional)
1. Sign in to the [Twitch Developer Console](https://dev.twitch.tv/console/apps) (requires 2FA on your Twitch account).
2. Click **Register Your Application**:
   - **Name:** e.g., `OdinDeck`
   - **OAuth Redirect URLs:** `http://localhost`
   - **Category:** `Application Integration`
3. Open the newly created app, click **Manage**, and copy both the **Client ID** and a newly generated **Client Secret**.
4. In OdinDeck, toggle **IGDB (Twitch API Credentials)** **On** and paste your **Client ID** and **Client Secret**.

### 5. Save & Verify
- Tap **Save & Verify Keys** at the bottom of the credential list. OdinDeck stores all keys securely in `SecretStore` and runs a live connection check against every enabled provider.

---

## How to Test & Verify It's Working

1. **Test Provider Badges Live:**
   - Tap **Test Connections** in **Settings → Artwork Scrapers**.
   - Check the provider badges row: each enabled source should turn green/connected without auth errors.
2. **Test a Missing-Artwork Scrape:**
   - Scroll to **Library Artwork Scraper** and tap **Scrape Missing Artwork**.
   - Watch the live progress bar in Settings (or the **`Scraping X/Y`** activity pill in the top HUD).
   - You can tap **Cancel Scrape** anytime (or from the Right **Quick Console** via **`Start`**) to stop safely without corrupting existing art.
3. **Verify Artwork on Tiles & Game Details:**
   - Open **All Games** or any **System** catalog and confirm newly scraped cover art renders on tiles and widescreen hero art appears on the **Game Details** background.
   - To replace older artwork after adding a new provider like SteamGridDB, use **Re-Scrape Entire Library**.

---

## Troubleshooting

- **SteamGridDB returns 401 Unauthorized:** Re-copy the API key from SteamGridDB's API Preferences page and make sure no extra spaces were pasted.
- **ScreenScraper rate-limit or busy error:** Free ScreenScraper accounts have daily scrape quotas and may pause during peak server load. Keep **Libretro Thumbnails** and **SteamGridDB** enabled as automatic fallbacks.
- **IGDB fails to authenticate:** Confirm you entered the **Client Secret** (not the OAuth redirect URL) and that your Twitch app has not had its secret revoked.
- **A specific game got the wrong artwork:** Check that the ROM filename uses a standard No-Intro / Redump title (without extra clutter in the filename) so scrapers match the exact game cleanly.
