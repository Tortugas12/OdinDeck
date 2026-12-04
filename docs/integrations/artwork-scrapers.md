# Artwork Scrapers Setup & Testing Guide

**OdinDeck** includes an always-on **4-source artwork scraping pipeline** that fetches crisp covers and widescreen hero banners for both local ROMs and synced libraries—working right out of the box with zero API keys via **Libretro Thumbnails**, and scaling up with **SteamGridDB**, **ScreenScraper**, and **IGDB**.

---

## Supported Artwork Sources

| Source | Best For | Account / API Key Needed? |
|---|---|---|
| **Libretro Thumbnails** | Classic retro consoles (NES, SNES, GB/GBA, PS1, N64, Genesis, etc.) | **No** — built-in, zero setup |
| **SteamGridDB** | Crisp modern & retro covers and widescreen hero banners | Free API Key ([steamgriddb.com](https://www.steamgriddb.com/profile/preferences/api)) |
| **ScreenScraper** | Authentic retro box art, wheels, and fanart | Free ScreenScraper account (+ optional Dev ID/Password) |
| **IGDB (Twitch API)** | Broad cross-platform cover art across all console generations | Free Twitch Developer Client ID & Client Secret |

---

## Step-by-Step Setup

Open **Settings → Artwork Scrapers** (`Start` → **OdinDeck Settings** → **Artwork Scrapers**). Enable any combination of the four sources below:

### 1. Libretro Thumbnails (Zero Setup — Recommended Baseline)
- Toggle **Libretro Thumbnails (Built-in, No Key Needed)** **On**. No account or key needed.

### 2. SteamGridDB (Best for Covers & Widescreen Heroes)
1. Sign in to [SteamGridDB](https://www.steamgriddb.com/) (via Steam) and open **Preferences → API** (`https://www.steamgriddb.com/profile/preferences/api`).
2. Generate your personal **API Key** and copy it.
3. In OdinDeck, toggle **SteamGridDB (Covers & Heroes)** **On** and paste the key into **SteamGridDB API Key**.

### 3. ScreenScraper (Best for Classic Retro Box Art)
1. Create a free account at [ScreenScraper.fr](https://www.screenscraper.fr/).
2. In OdinDeck, toggle **ScreenScraper (Retro Box Art & Fanart)** **On**.
3. Enter your **ScreenScraper Username** and **ScreenScraper Password**.
4. *(Optional)* If you have registered developer credentials, also fill in **ScreenScraper Dev ID** and **ScreenScraper Dev Password**.

### 4. IGDB via Twitch Developer API (Optional)
1. Sign in to the [Twitch Developer Console](https://dev.twitch.tv/console/apps) (requires 2FA on your Twitch account).
2. Click **Register Your Application**:
   - **Name:** `OdinDeck`
   - **OAuth Redirect URLs:** `http://localhost`
   - **Category:** `Application Integration`
3. Open your new app → click **Manage** → copy the **Client ID** and generate/copy a **Client Secret**.
4. In OdinDeck, toggle **IGDB (Twitch API Credentials)** **On** and paste **Twitch / IGDB Client ID** and **IGDB Client Secret**.

### 5. Save & Verify All Keys
- Tap **Save & Verify Keys**. OdinDeck stores every key securely in encrypted `SecretStore` and immediately runs a live verification check on every enabled source.

---

## How to Test & Verify It's Working

1. **Test 1 — Live Provider Health Badges:**
   - Tap **Test Connections** in **Settings → Artwork Scrapers**.
   - **Expected result:** Each enabled provider badge at the top turns green/active without authentication errors.
2. **Test 2 — Scrape Missing Artwork:**
   - Scroll to **Library Artwork Scraper** and tap **Scrape Missing Artwork**.
   - **Expected result:** A live progress bar (`Scraping X / Y — <Title>`) appears in Settings and a live `Scraping` pill appears in the top HUD. You can tap **Cancel Scrape** anytime (in Settings or in the **`Start`** Quick Console) to stop safely.
3. **Test 3 — Verify Covers & Hero Banners:**
   - Open **All Games** or any **System** catalog and confirm cover art loads on game tiles and widescreen hero art fills the **Game Details** background.
   - *(Optional)* After adding a new provider like SteamGridDB, use **Re-Scrape Entire Library** to refresh older art.

---

## Troubleshooting

- **SteamGridDB returns `401 Unauthorized`:**
  - Re-copy your API key from SteamGridDB's API Preferences page and make sure no leading/trailing spaces were pasted.
- **ScreenScraper pauses or returns rate-limit / server busy errors:**
  - Free ScreenScraper accounts have daily quotas and can throttle during peak hours. Keep **Libretro Thumbnails** and **SteamGridDB** enabled so OdinDeck falls back seamlessly.
- **IGDB fails to authenticate:**
  - Confirm you pasted the **Client Secret** (not the OAuth redirect URL) and that the secret hasn't been revoked in the Twitch Developer Console.
- **One specific game pulled the wrong cover:**
  - Rename the ROM file to its standard No-Intro / Redump title (without extra tags or typos) and re-scrape, or open **Game Details & Artwork** (`X`) to refresh that game.
