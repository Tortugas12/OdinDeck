"""Core feature pass: onboarding, service setup, tabs, overlays, search, library, media, settings persistence."""
import time
import odin
from odin import *

LAN = "http://10.0.2.2"


def home():
    for _ in range(6):
        root = ui()
        if find("^All Games$", root) and not find("^Close (Settings|Menu|App Drawer)$|^Settings$.*", root, False) or not root:
            break
        key("BACK")
    key("MODE", wait=1)


def close_all():
    for _ in range(4):
        key("BACK", wait=0.4)


def to_top():
    seen = None
    for _ in range(6):  # a long list needs more than one round of flicks
        root = ui(); box = pane(root); now = [(n.label, n.b) for n in box.walk() if n.label] if box else None
        if not box or now == seen:
            return
        seen = now; x, y = lane(root, box)
        for _ in range(5):
            sh(f"input swipe {x} {y - box.h // 4} {x} {y + box.h // 3} 150")
        time.sleep(0.8)


def enter(root, field, value):
    """Replace what is in a text field."""
    sh("input tap %d %d" % field.c); time.sleep(1.2)
    sh("input keycombination 113 29; input keyevent KEYCODE_DEL")
    old = max((len(n.text) for n in fields(root) if n.b == field.b), default=0)  # Android 10 has no key combinations
    if old:
        sh("input keyevent KEYCODE_MOVE_END" + " KEYCODE_DEL" * old)
    for part in re.findall(".{1,6}", value):  # long strings sent at once can lose characters on a slow emulator
        sh("input text '%s'" % part.replace(" ", "%s")); time.sleep(0.2)
    time.sleep(0.5); sh("input keyevent KEYCODE_ENTER"); time.sleep(0.8)


def type_named(after, name, value):
    """Type into the first field called name that comes after the given text. The two need not fit on one screen."""
    to_top(); passed = False
    for _ in range(60):
        root = ui(); box = pane(root) or root; a = find(after, box); passed = passed or bool(a)
        f = [n for n in fields(root) if any(re.search(name, s, re.I) for k in n.walk() for s in (k.desc, k.text)) and not cut_off(n, box) and n.b[1] > box.b[1] + 2 and (not a or n.c[1] > a.c[1])]
        if passed and f:
            enter(root, f[0], value); return
        if not swipe_up(root, 10):
            break
    raise AssertionError(f"field {name!r} after {after!r} not found; saw {texts()[:40]}")


def type_into(anchor, nth, value):
    """Type into the nth text field after the anchor text; a negative nth counts back from the anchor."""
    to_top()
    for i in range(44):
        if i == 16:
            to_top()  # second pass in smaller steps, for short screens
        root = ui(); a = find(anchor, pane(root) or root)
        if a:
            f = [n for n in fields(root) if (n.c[1] >= a.b[1] if nth >= 0 else n.c[1] < a.b[1])]
            if len(f) > nth if nth >= 0 else len(f) >= -nth:
                enter(root, f[nth], value); return
        if not swipe_up(root, 6 if i < 16 else 12):
            break
    raise AssertionError(f"field {nth} near {anchor!r} not found; saw {texts()[:40]}")


def enable(label, notice):
    """Turn a service on, unless it already is."""
    to_top()
    for i in range(30):
        root = ui()
        if find(label, root):
            time.sleep(0.5); swipe_up(root, 12); root = ui()
            for _ in range(6):
                n = find(label, root); again = ui(); m = find(label, again)
                on = clickable_for(again, m) if m else None
                if on and on.checkable and on.checked:  # the notice may just be further down the page
                    time.sleep(3); r = ui(); k = find(label, r); k = clickable_for(r, k) if k else None
                    assert not k or not k.checkable or k.checked, f"{label!r} turned itself off again, with nothing touching it"
                    return
                if not n and not m:  # scrolled past the switch
                    to_top()
                    for _ in range(20):
                        root = ui()
                        if find(label, root) or not swipe_up(root, 6):
                            break
                    continue
                box = pane(again); row = clickable_for(again, m) if m else None
                if m and cut_off(m, box):
                    swipe_up(again, 12)
                elif row and box and row.b[1] <= box.b[1] + 2:  # half under the page header, where a tap hits the header
                    x, y = lane(again, box); sh(f"input swipe {x} {y - box.h // 8} {x} {y + box.h // 8} 400"); time.sleep(0.8)
                elif n and m and n.b == m.b:  # tap only once the list has stopped moving
                    sh("input tap %d %d" % clickable_for(again, m).c); time.sleep(1.5)
                    for _ in range(5):  # a second tap while a slow device still works on the first would undo it
                        r = ui(); k = find(label, r); k = clickable_for(r, k) if k else None
                        if not k or k.checked:
                            break
                        time.sleep(1.5)
                root = ui()
            n = find(label, root); on = clickable_for(root, n) if n else None
            assert on.checked if on and on.checkable else not find(notice, root), f"{label!r} did not turn on"
            return
        if not swipe_up(root):
            break
    raise AssertionError(f"no switch {label!r}; saw {texts()[:40]}")


def settings(cat):
    close_all()
    key("SELECT", wait=1.2)
    root = ui()
    if not find("Close Settings", root):
        raise AssertionError(f"SELECT did not open Settings; saw {texts(root)[:15]}")
    # Search only the category list: page titles and the dimmed tab bar can carry the same words.
    for turn in range(30):
        root = ui(); back = find("Back to Settings categories", root)
        # The screen behind the drawer is still in the tree, so require the list to hold several category names.
        lists = [k for k in root.walk() if k.scrollable and sum(bool(find(f"^{re.escape(c)}$", k)) for c in CATS) >= 3]
        if not lists:
            assert back, f"no settings category list; saw {texts(root)[:20]}"
            sh("input tap %d %d" % clickable_for(root, back).c); time.sleep(1); continue
        box = min(lists, key=lambda k: k.w * k.h); n = find(f"^{re.escape(cat)}$", box)
        if n and dp(n.h) >= 16:  # not a sliver at the edge, whose middle may lie outside the panel
            sh("input tap %d %d" % clickable_for(root, n).c); time.sleep(1.2); return
        x, y = box.c; d = box.h // 4 * (1 if 4 <= turn < 14 else -1)
        sh(f"input swipe {x} {y + d} {x} {y - d} 400"); time.sleep(0.7)
    raise AssertionError(f"category {cat!r} not found")


def wait_text(pat, secs=20):
    end = time.time() + secs
    while time.time() < end:
        n = find(pat)
        if n:
            return n.label
        time.sleep(1)
    raise AssertionError(f"never saw {pat!r} in {secs}s; saw {texts()[:40]}")


# ---------------------------------------------------------------- onboarding
def onboarding():
    seen = []
    for step in range(1, 7):
        root = ui()
        assert find(f"Step {step} of 6", root), f"expected step {step}; saw {texts(root)[:10]}"
        shot(f"onboarding-{step}"); ui_audit(f"onboarding-{step}", root)
        seen.append(focus(root).deep() if focus(root) else "NO FOCUS")
        if step == 3:
            tap("^Back$", exact=False); assert find("Step 2 of 6"), "Back did not return to step 2"
            tap("^Next$")
        tap("^(Next|Start Playing)$", wait=1.5)
    assert not find("Step 6 of 6"), "Start Playing did not finish onboarding"
    return "initial focus per step: " + " / ".join(seen)


def onboarding_kill():
    tap("^Next$"); tap("^Next$"); assert find("Step 3 of 6")
    key("HOME"); time.sleep(1); sh(f"am kill {PKG}"); time.sleep(1); launch()
    m = find(r"Step \d of 6"); assert m, "wizard missing after process death"
    got = m.label
    while not find("Step 1 of 6"):
        tap("^Back$")
    return f"after process death resumed at: {got}"


# ---------------------------------------------------------------- services
def romm():
    settings("RomM Server"); enable("Enable RomM Server", "RomM Server is disabled")
    type_into("Download ROMs on Wi-Fi Only", 2, "audit-token")
    type_into("Download ROMs on Wi-Fi Only", 0, f"{LAN}:8080")
    shot("romm-filled"); tap("^Save & Connect$", scroll=6, wait=8)
    seen = {e["path"].split("?")[0] for e in mock_log() if e["port"] == 8080}
    assert "/api/platforms" in seen, f"library sync never requested platforms; app called {sorted(seen)[:8]}"
    return f"{len(seen)} distinct RomM endpoints called"


def redump():
    settings("RomM Server"); enable("Enable Redump", "Redump.* is disabled")
    type_named("Enable Redump", "API Token", "ri_audit")
    type_named("Enable Redump", "LAN Server URL", f"{LAN}:8765")
    shot("redump-filled"); tap("^Save & Test Connection$|^Save & Test", scroll=6, wait=4)
    assert any(e["port"] == 8765 and e["path"] == "/api/auth/me" for e in mock_log()), "no Redump auth call"


def jellyfin():
    settings("Jellyfin Media"); enable("Enable Jellyfin Media", "Jellyfin.* is disabled")
    type_named("Enable Jellyfin Media", "^Password", "wrong"); type_named("Enable Jellyfin Media", "^Username", "audit")
    type_named("Enable Jellyfin Media", "LAN Server URL", f"{LAN}:8096")
    shot("jellyfin-filled"); tap("Sign In with Password", scroll=6, wait=4)
    shot("jellyfin-wrong-password"); msg = [t for t in texts() if re.search("wrong|invalid|incorrect|401|fail|denied|unauth", t, re.I)]
    type_named("Enable Jellyfin Media", "^Password", "audit")
    tap("Sign In with Password", scroll=6, wait=4)
    assert any(e["path"].startswith("/Users/u1/") for e in mock_log()), "signed-in Jellyfin calls never happened"
    return f"wrong password message: {msg[:2] or 'NONE SHOWN'}"


def seerr():
    settings("Jellyfin Media"); enable("Enable Jellyfin Media", "Jellyfin.* is disabled"); enable("Enable Seerr", "Seerr.* is disabled|Seerr is off")
    type_named("Enable Seerr", "API Key", "audit-key")
    type_named("Enable Seerr", "LAN Server URL", f"{LAN}:5055")
    tap("^Save & Test Connection$", scroll=6, wait=4)
    calls = [e for e in mock_log() if e["port"] == 5055]
    assert any(e["auth"] for e in calls), f"no authenticated Seerr call; {calls[:3]}"


def pc():
    settings("Remote Play"); enable("Enable PC Streaming", "PC Streaming is disabled")
    type_named("Enable PC Streaming", "PC LAN IP Address", "10.0.2.2"); tap("Save PC Streaming Settings", scroll=8, wait=2)
    settings("Remote Play"); type_named("Enable PC Streaming", "Playnite Pairing Code", "123456")
    tap("^Pair PC$", scroll=6, wait=5)
    assert any(e["path"] == "/api/v1/pair" and e["status"] == 200 for e in mock_log()), "pairing request never succeeded"


# ---------------------------------------------------------------- navigation
TABS = ["Home", "All Games", "Systems", "Remote Play", "Videos", "Discover", "Downloads"]


def tab(name):
    """Go to a tab in the rotating header, by touch when it is visible, else with R1."""
    close_all(); key("MODE", wait=1); seen = []
    for _ in range(9):
        root = ui(); top = [n for n in root.walk() if dp(n.b[3]) < 66 and n.text]
        hit = next((n for n in top if n.text == name), None)
        if hit:
            sh("input tap %d %d" % clickable_for(root, hit).c); time.sleep(2); return
        seen = [n.text for n in top]; key("R1", wait=1)
    raise AssertionError(f"no tab {name!r}; header shows {seen}")


def tab_check(name):
    def f():
        tab(name)
        root = ui(); ui_audit("tab-" + name, root); shot("tab-" + name)
        f0 = focus(root)
        key("DOWN", wait=0.8); f1 = focus()
        assert f1, "no focused element after pressing D-pad down"
        return f"focus on entry: {f0.deep()[:50] if f0 else 'none'}; after DOWN: {f1.deep()[:50]}"
    return f


def bumper_cycle():
    close_all(); key("MODE", wait=1); prev, order = None, []
    for _ in range(8):
        r = ui(); order.append(shot(f"bumper-{len(order)}")); cur = tuple(texts(r))
        assert cur != prev, f"R1 press {len(order)} did not change the screen"
        prev = cur; key("R1", wait=1.5)


def drawer(btn, name, pat):
    def f():
        close_all(); before = focus()
        key(btn, wait=1.5); root = ui()
        assert find(pat, root), f"{btn} did not open {name}; saw {texts(root)[:20]}"
        ui_audit("drawer-" + name, root); shot("drawer-" + name)
        assert focus(root), f"nothing focused inside {name}"
        key("BACK", wait=1); after = ui()
        assert not find(pat, after), f"Back did not close {name}"
        a = focus(after)
        return f"focus before/after: {(before.deep() if before else 'none')[:40]} -> {(a.deep() if a else 'none')[:40]}"
    return f


def dock_tap():
    close_all(); note = []
    for label, pat in (("Settings", "Close Settings"), ("Apps", "Close App Drawer"), ("Menu", "Close Menu")):
        tap(f"^{label}$", wait=1.5); assert find(pat), f"dock {label} did not open its drawer"
        n = find(f"^{label}$"); note.append(label)
        key("BACK", wait=1)
    return "opened " + ", ".join(note)


def search():
    close_all(); key("SEARCH", wait=1.5); root = ui(); shot("search-empty")
    box = "Search games, apps, cloud"
    assert find(box, root) or find("Quick Jumps", root), f"search did not open; saw {texts(root)[:20]}"
    f = focus(root); n = find(box, root)
    if n:
        sh("input tap %d %d" % clickable_for(root, n).c); time.sleep(1.2)
    sh("input text Voyager"); time.sleep(2); root = ui(); shot("search-results"); ui_audit("search", root)
    assert not find("Quick Jumps", root), "typed text did not reach the search box"
    hits = [t for t in texts(root) if "Voyager" in t and t != "Voyager"]
    assert hits and find(r"\d+ results?", root), f"no results for 'Voyager'; saw {texts(root)[:25]}"
    return f"{len(hits)} hits; initial focus {f.deep()[:40] if f else 'none'}"


# ---------------------------------------------------------------- library
def library():
    tab("All Games"); root = ui()
    games = [n for n in root.walk() if n.clickable and re.search(r" \d+(:|$| )", n.deep())]
    assert games, f"no game tiles; saw {texts(root)[:30]}"
    return f"{len(games)} tiles visible"


def tile(rom=True, installed=None):
    """First visible RomM game tile (rom=True) or PC game tile, scrolling if needed."""
    tab("All Games")
    for turn in range(16):
        root = ui(); H = max(n.b[3] for n in root.walk())
        for n in root.walk():
            d = n.deep()
            if n.clickable and dp(n.b[1]) > 66 and dp(n.h) > 70 and n.c[1] < H * .84 and re.search(r" \d+(:|$| )", d) and ("PC " in d) != rom and (
                    installed is None or ("Not Installed" not in d) == installed):
                return n
        if turn == 7:
            to_top()  # the tab remembers how far down it was
        elif not swipe_up(root):
            break
    raise AssertionError(f"no {'RomM' if rom else 'PC'} tile; saw {texts()[:30]}")


def open_game(rom=True, installed=None):
    """Open the game sheet with a long press."""
    n = tile(rom, installed); sh("input swipe %d %d %d %d 900" % (*n.c, *n.c)); time.sleep(2); root = ui()
    assert find("^Favorite$|^Favorited$|^Unfavorite$", root), f"long press did not open the game sheet; saw {texts(root)[:25]}"
    return root


def quick_actions():
    tab("All Games"); key("DOWN", "DOWN"); key("X", wait=1.5); root = ui(); shot("quick-actions"); ui_audit("quick-actions", root)
    want = [w for w in ("Favorite", "Collections", "Edit Info", "Hide") if not find(w, root)]
    assert not want, f"game sheet missing {want}; saw {texts(root)[:25]}"


def detail():
    root = open_game(); ui_audit("game-detail", root); shot("game-detail")
    assert find("Download|Play|Launch", root), f"no primary action; saw {texts(root)[:25]}"
    seen = texts(root)
    for i in range(3):
        swipe_up(ui()); shot(f"game-detail-{i}")
    return f"{seen[:30]}"


DB, ROMS = f"/data/data/{PKG}/databases/odindeck.db", "/sdcard/AAROMs"  # Android's folder picker reports only its first row to scripts, so this must sort first


def sql(q):
    return sh(f'sqlite3 {DB} "{q}"').strip()


def pick_folder(button, folder):
    """Grant a folder through the real Android folder picker."""
    settings("Storage & Library"); tap(f"^{button}$", scroll=6, wait=4)
    use_folder(folder)


def use_folder(folder):
    opened = False
    for _ in range(10):
        root = ui(); here = find(r"^use this folder$", root); row = find(f"^{folder}$", root)
        if here and (opened or find(f"^Files in {folder}$", root)):
            sh("input tap %d %d" % clickable_for(root, here).c); time.sleep(2)
            tap("^Allow$", wait=4); return
        if row and not opened:
            sh("input tap %d %d" % clickable_for(root, row).c); opened = True; time.sleep(2); continue
        if find("^Can.t use this folder$|^Files on ", root) and not opened:
            swipe_up(root); continue  # the folder is further down the list
        dev = find("^(sdk_|Android SDK|Internal|AOSP)", root); m = find("Show roots", root)
        if dev and find("Recent|Downloads", root):
            sh("input tap %d %d" % clickable_for(root, dev).c)
        elif m:
            sh("input tap %d %d" % clickable_for(root, m).c)
        elif dev and not opened and find("^Files in ", root):  # it opened in the folder picked last time
            sh("input tap %d %d" % clickable_for(root, dev).c)
        time.sleep(2)
    raise Skip(f"folder picker not understood (harness); saw {texts()[:25]}")


def choose_rom_folder():
    """Answer the app's question about where games go."""
    sh(f"mkdir -p {ROMS}"); tap("^Choose Folder$", wait=4); use_folder("AAROMs")


def start_download(wait=5):
    """Press Download, and choose a ROM folder if the app asks for one."""
    tap("^(Download|Install)", wait=2)
    if find("^Choose a ROM Folder$"):
        choose_rom_folder()
    time.sleep(wait)


def wait_download(limit=120):
    end = time.time() + limit
    while time.time() < end:
        s = sql("select status from download_tasks order by createdAt desc limit 1")
        if s == "COMPLETED":
            return
        assert s != "FAILED", "the download failed: " + sql("select errorMessage from download_tasks order by createdAt desc limit 1")
        time.sleep(3)
    raise AssertionError(f"download not finished after {limit}s: {s}")


def download():
    mock(clear_log=True); open_game(installed=False); start_download(6)
    c = [e for e in mock_log() if "/content/" in e["path"]]
    shot("after-download")
    assert c, f"no ROM content request; screen: {texts()[:25]}"
    return f"{c[0]['status']} {c[0]['path'][:80]}"


def play_downloaded():
    """Play a downloaded game and see what the emulator receives."""
    before = pid(); adb("logcat", "-b", "main", "-c"); open_game(installed=True); tap("^Play$", wait=6)
    log = adb("logcat", "-d", "-s", "STUB_LAUNCH"); got = [l for l in log.splitlines() if "STUB_LAUNCH" in l]
    shot("after-play"); assert pid() == before, "the app process died when Play was pressed"
    assert got, f"no emulator was launched; screen {texts()[:20]}"
    return got[-1][:300]


# ---------------------------------------------------------------- media
def media_open():
    tab("Videos"); key("R2", wait=2); shot("media-movies"); root = ui(); ui_audit("media-movies", root)
    m = [n for n in root.walk() if n.clickable and re.search(r"(Voyager|Circuit|Kingdom|Racer|Labyrinth)", n.deep())]
    assert m, f"no movies; saw {texts(root)[:30]}"
    sh("input tap %d %d" % m[0].c); time.sleep(3); shot("media-detail"); ui_audit("media-detail")


def playback():
    media_open(); mock(clear_log=True)
    if find("^(Play|Resume|Start Over|Stream)$"):
        tap("^(Resume|Play|Stream)$", wait=8)
    for i in range(3):
        shot(f"player-{i}"); time.sleep(3)
    log = [e["path"] for e in mock_log()]
    assert any("/Videos/" in p for p in log), f"no video stream request; calls {log[:10]}"
    assert any("Sessions/Playing" in p for p in log), "playback never reported to Jellyfin"
    key("A", wait=1); shot("player-paused"); ui_audit("player")
    key("BACK", wait=1); key("BACK", wait=1); key("BACK", wait=4)
    assert any(p.startswith("/Sessions/Playing/Stopped") for p in [e["path"] for e in mock_log()]), "stop was never reported"


# ---------------------------------------------------------------- settings
CATS = ["Storage & Library", "Emulators", "Artwork Scrapers", "RomM Server", "Remote Play", "Jellyfin Media", "Tailscale VPN",
        "RetroAchievements", "Dual-Screen", "External & XR", "Appearance & Audio", "Root & Shizuku", "System & Device", "External Plugins"]


def settings_page(cat):
    def f():
        settings(cat); seen, last = [], None
        for i in range(12):
            root = ui(); shot(f"settings-{cat}-{i}"); ui_audit("settings-" + cat, root)
            t = texts(root); seen += [x for x in t if x not in seen]
            if t == last:
                break
            last = t
            if not swipe_up(root, 3):
                break
        with open(OUT / "settings-inventory.jsonl", "a") as fh:
            fh.write(json.dumps({"category": cat, "texts": seen}, ensure_ascii=False) + "\n")
        return f"{len(seen)} labels"
    return f


def short_screen():
    W, H = map(int, re.findall(r"(\d+)x(\d+)", sh("wm size"))[-1]); real = re.findall(r"density: (\d+)", sh("wm density"))[-1]
    return dp(min(W, H)) < 480 and W > H, real


def zoom(density):
    odin.DENSITY = None; sh(f"wm density {density}"); stop(); launch(8)


def main():
    sh("settings put secure immersive_mode_confirmations confirmed")
    stop(); launch(8)
    check("onboarding.process-death", onboarding_kill)
    if not check("onboarding.walkthrough", onboarding) and find("Skip Setup"):
        tap("Skip Setup", wait=2)
    short, real = short_screen()
    if short:  # a phone on its side shows too little of a form for the script to fill in, so zoom out for this part
        zoom(240)
    for n, f in (("romm", romm), ("redump", redump), ("jellyfin", jellyfin), ("seerr", seerr), ("pc", pc)):
        check("service." + n, f)
    if short:
        zoom(real)
    close_all(); time.sleep(5)
    for t in TABS:
        check("tab." + t, tab_check(t))
    check("nav.bumpers", bumper_cycle)
    for b, n, p in (("SELECT", "Settings", "Close Settings"), ("L3", "Apps", "Close App Drawer"), ("START", "Menu", "Close Menu"),
                    ("R3", "Audio", "Notification access needed|^Open Spotify|^Edit$")):
        check("drawer." + n, drawer(b, n, p))
    check("nav.dock", dock_tap)
    check("search.global", search)
    for n, f in (("library", library), ("quick-actions", quick_actions), ("detail", detail), ("download", download),
                 ("play-downloaded", play_downloaded), ("play-downloaded-again", play_downloaded)):
        check("games." + n, f)
        if not pid():
            launch(6)
    check("media.open", media_open); check("media.playback", playback)
    for c in CATS:
        check("settings." + c, settings_page(c))
    check("text.placeholders", odin.placeholders)
    json.dump(mock_log(), open(OUT / "mock-log.json", "w"))


if __name__ == "__main__":
    main()
