# RetroAchievements Setup & Testing Guide

Connect your [RetroAchievements](https://retroachievements.org/) account to **OdinDeck** to display earned achievements, completion progress, and hardcore status on game tiles, game details, and the **Stats** dashboard—plus protect Hardcore sessions with **Hardcore Save Guard**.

---

## What You Need

- A free [RetroAchievements](https://retroachievements.org/) account.
- Your **RetroAchievements Username** and **Web API Key** (found on your RetroAchievements web settings page).
- The **RetroAchievements** plugin enabled in OdinDeck under **Settings → Plugins** (enabled by default).
- *(For earning achievements in-game)* Your retro emulators (such as RetroArch, DuckStation, PPSSPP, Dolphin, or NetherSX2) also signed in to RetroAchievements inside their own emulator settings.

---

## Step-by-Step Setup

### 1. Copy Your RetroAchievements Web API Key
1. Sign in to [retroachievements.org](https://retroachievements.org/) in a browser.
2. Open your account **Settings** page (`https://retroachievements.org/settings`).
3. Scroll to the **Keys** section and copy your **Web API Key**.
   - *Keep this key private—OdinDeck stores it locally in Android's encrypted `SecretStore`.*

### 2. Configure RetroAchievements in OdinDeck
1. Press **`Start`** → **OdinDeck Settings** → **RetroAchievements**.
2. Enter your **RetroAchievements Username**.
3. Paste your **Web API Key** into the **Web API Key** field.
4. *(Recommended)* Leave **Hardcore Save Guard** toggled **On** if you play in RetroAchievements Hardcore mode so OdinDeck protects your Hardcore sessions from accidental save-state conflicts.
5. Tap **Save & Verify Keys**.

---

## How to Test & Verify It's Working

1. **Verify Live API Credentials:**
   - Immediately after tapping **Save & Verify Keys** (or tapping **Test Connections**), check the status pill at the top of **Settings → RetroAchievements**.
   - It should turn active/green and show your verified account status (`Configured as <your-username>` / live profile verification).
2. **Verify Per-Game Achievement Progress:**
   - Open the **Game Details** screen for a supported retro game you have played on RetroAchievements (for example, a NES, SNES, GBA, PS1, or PS2 title matched to an RA Game ID via RomM or library sync).
   - Confirm your achievement count, badges, and progress load cleanly.
3. **Verify the Stats Dashboard:**
   - Press **`Start`** to open the Right **Quick Console** and select **Stats & Achievements**.
   - Confirm your RetroAchievements summary appears alongside your playtime statistics.

---

## Troubleshooting

- **"Invalid credentials" or authentication failed:** Double-check that you copied the **Web API Key** (not your password or login token) from `retroachievements.org/settings` and that there are no leading/trailing spaces in your username.
- **Credentials verify, but a game shows no achievements:** Not all ROM hacks, regional dumps, or newer platforms have RetroAchievements sets, and the game must be linked to its RetroAchievements Game ID (automatically provided when synced from RomM).
- **Achievements aren't unlocking while playing:** OdinDeck tracks and displays your RetroAchievements progress, while the **emulator itself** handles in-game unlocking. Open your emulator's settings (e.g., RetroArch → **Settings → Achievements**) and sign in there as well.
