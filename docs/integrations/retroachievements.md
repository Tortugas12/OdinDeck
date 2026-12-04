# RetroAchievements Setup & Testing Guide

Connect your [RetroAchievements](https://retroachievements.org/) account to **OdinDeck** to display earned achievements, completion progress, and hardcore badges on game details, the **Stats & Achievements** dashboard, and the **AYN Thor Pro** bottom-screen **RA** card—plus protect Hardcore runs with **Hardcore Save Guard**.

---

## Before You Start (Checklist)

- A free [RetroAchievements](https://retroachievements.org/) account.
- Your **RetroAchievements Username** and **Web API Key** (from your RetroAchievements web settings page).
- **RetroAchievements** toggled **On** in **Settings → Plugins** (enabled by default).
- *(To actually unlock achievements while playing)* Your retro emulators (RetroArch, DuckStation, PPSSPP, Dolphin, NetherSX2, etc.) also signed in to RetroAchievements inside their own settings.

---

## Step-by-Step Setup

### Step 1 — Copy Your Web API Key
1. Sign in to [retroachievements.org](https://retroachievements.org/) in a web browser.
2. Open your account **Settings** (`https://retroachievements.org/settings`).
3. Scroll to **Keys** and copy your **Web API Key** *(not your account password)*.
   - *OdinDeck stores your key locally inside Android's encrypted `SecretStore`.*

### Step 2 — Enter Credentials in OdinDeck
1. Press **`Start`** → **OdinDeck Settings** → **RetroAchievements**.
2. Type your **RetroAchievements Username**.
3. Paste your **Web API Key** into **Web API Key**.
4. Leave **Hardcore Save Guard** toggled **On** *(recommended if you play Hardcore mode so OdinDeck protects your sessions against save-state conflicts)*.
5. Tap **Save & Verify Keys**.

---

## How to Test & Verify It's Working

1. **Test 1 — Live API Verification:**
   - Immediately after tapping **Save & Verify Keys** (or tapping **Test Connections**), check the status pill at the top of **Settings → RetroAchievements**.
   - **Expected result:** The pill turns green and shows your verified account status.
2. **Test 2 — Per-Game Progress Check:**
   - Open **Game Details** (press **`X`** → **Game Details & Artwork**) on a retro title you have played on RetroAchievements (matched to an RA Game ID via RomM or library sync).
   - **Expected result:** Your earned achievement count, icons, and completion progress load cleanly.
3. **Test 3 — Stats Dashboard & Dual-Screen Card:**
   - Press **`Start`** → **Stats & Achievements** and confirm your RetroAchievements summary appears alongside your playtime stats.
   - *(AYN Thor Pro users)* Launch a retro game and swipe to the **RA** card on the bottom OLED to view live earned/unearned achievements.

---

## Troubleshooting

- **Status pill shows authentication failed / invalid credentials:**
  - Make sure you pasted the **Web API Key** from `retroachievements.org/settings` (not your login password) and removed any accidental spaces before or after your username.
- **Account verifies, but a specific game shows no achievements:**
  - Only supported retro consoles and matching ROM hashes (No-Intro / Redump) have RetroAchievements sets, and the title needs an RA Game ID (provided automatically when synced from RomM).
- **Achievements show in OdinDeck, but nothing unlocks while I play:**
  - OdinDeck tracks and displays your progress; the **emulator** unlocks achievements during gameplay. Open your emulator's own settings (e.g., RetroArch → **Settings → Achievements**) and sign in there as well.
