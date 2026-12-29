"""Core feature pass: onboarding, service setup, tabs, overlays, search, library, media, settings persistence."""
import sys, time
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


def type_into(label, value):
    tap(label, scroll=6, wait=0.8)
    sh("input keyevent --longpress KEYCODE_MOVE_END"); sh("input text '%s'" % value.replace(" ", "%s"))
    time.sleep(0.4); sh("input keyevent KEYCODE_ENTER"); time.sleep(0.6)


def settings(cat):
    close_all()
    key("SELECT", wait=1.2)
    root = ui()
    if not find("^Settings$", root):
        raise AssertionError(f"SELECT did not open Settings; saw {texts(root)[:15]}")
    tap(f"^{re.escape(cat)}$", scroll=5, wait=1.2)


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
    settings("RomM Server")
    if not find("Server Address or LAN IP"):
        tap("Enable RomM Server")
    type_into("Server Address or LAN IP", f"{LAN}:8080")
    type_into("Client API Token", "audit-token")
    tap("^Save & Connect$", scroll=6, wait=8)
    seen = {e["path"].split("?")[0] for e in mock_log() if e["port"] == 8080}
    assert "/api/platforms" in seen, f"library sync never requested platforms; app called {sorted(seen)[:8]}"
    return f"{len(seen)} distinct RomM endpoints called"


def redump():
    settings("RomM Server")
    tap("Enable Redump Importer", scroll=8)
    type_into("LAN Server URL .*8765", f"{LAN}:8765")
    type_into("API Token .Bearer", "ri_audit")
    tap("^Save & Test Connection$", scroll=6, wait=4)
    assert any(e["port"] == 8765 and e["path"] == "/api/auth/me" for e in mock_log()), "no Redump auth call"
    return wait_text("connected|audit", 10)


def jellyfin():
    settings("Jellyfin Media")
    if not find("LAN Server URL .*8096"):
        tap("Enable Jellyfin Media")
    type_into("LAN Server URL .*8096", f"{LAN}:8096")
    type_into("^Username", "audit"); type_into("^Password", "wrong")
    tap("Sign In with Password", scroll=6, wait=3)
    shot("jellyfin-wrong-password")
    type_into("^Password", "audit")
    tap("Sign In with Password", scroll=6, wait=4)
    assert any(e["path"].startswith("/Users/u1/") for e in mock_log()), "signed-in Jellyfin calls never happened"


def seerr():
    settings("Jellyfin Media")
    tap("Enable Seerr", scroll=10)
    type_into("LAN Server URL .*5055", f"{LAN}:5055")
    type_into("API Key .Seerr", "audit-key")
    tap("^Save & Test Connection$", scroll=6, wait=4)
    assert any(e["port"] == 5055 for e in mock_log()), "no Seerr call"


def pc():
    settings("Remote Play")
    if not find("PC LAN IP Address"):
        tap("Enable PC Streaming", scroll=8)
    type_into("PC LAN IP Address", "10.0.2.2")
    type_into("6-Digit Playnite Pairing Code", "123456")
    tap("^Pair PC$", scroll=6, wait=5)
    assert any(e["path"] == "/api/v1/pair" and e["status"] == 200 for e in mock_log()), "pairing request never succeeded"


# ---------------------------------------------------------------- navigation
TABS = ["Home", "All Games", "Systems", "Streaming", "Media", "Discover", "Downloads"]


def tab(name):
    close_all(); key("MODE", wait=1)
    tap(f"^{name}$", wait=2)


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
    close_all(); key("SEARCH", wait=1.5)
    assert find("Search"), "search did not open"
    shot("search-empty"); f = focus()
    n = find("Search games|Search", ui()); sh("input tap %d %d" % n.c); time.sleep(0.8)
    sh("input text Voyager"); time.sleep(1.5); root = ui(); shot("search-results"); ui_audit("search", root)
    hits = [t for t in texts(root) if "Voyager" in t]
    assert len(hits) > 1, f"no results for 'Voyager'; saw {texts(root)[:20]}"
    return f"{len(hits)} hits; initial focus {f.deep()[:40] if f else 'none'}"


# ---------------------------------------------------------------- library
def library():
    tab("All Games"); root = ui()
    games = [n for n in root.walk() if n.clickable and re.search(r" \d+(:|$| )", n.deep())]
    assert games, f"no game tiles; saw {texts(root)[:30]}"
    return f"{len(games)} tiles visible"


def quick_actions():
    tab("All Games"); key("DOWN", "DOWN"); key("X", wait=1.2); root = ui(); shot("quick-actions"); ui_audit("quick-actions", root)
    want = [w for w in ("Details", "Favorite", "Backlog", "Collection") if not find(w, root)]
    assert not want, f"quick actions missing {want}; saw {texts(root)[:25]}"


def detail():
    tab("All Games"); key("DOWN", "DOWN"); key("X", wait=1.2); tap("Details", wait=2)
    root = ui(); ui_audit("game-detail", root); shot("game-detail")
    assert find("Download|Play|Launch", root), f"no primary action; saw {texts(root)[:25]}"
    for i in range(6):
        key("DOWN", wait=0.3)
    shot("game-detail-scrolled")


def download():
    mock(clear_log=True)
    tab("All Games"); key("DOWN", "DOWN"); key("X", wait=1.2); tap("Details", wait=2)
    tap("Download", wait=6)
    c = [e for e in mock_log() if "/content/" in e["path"]]
    shot("after-download")
    assert c, f"no ROM content request; screen: {texts()[:25]}"
    return f"{c[0]['status']} {c[0]['path'][:80]}"


# ---------------------------------------------------------------- media
def media_open():
    tab("Media"); key("R2", wait=2); shot("media-movies"); root = ui(); ui_audit("media-movies", root)
    m = [n for n in root.walk() if n.clickable and re.search(r"(Voyager|Circuit|Kingdom|Racer|Labyrinth)", n.deep())]
    assert m, f"no movies; saw {texts(root)[:30]}"
    sh("input tap %d %d" % m[0].c); time.sleep(3); shot("media-detail"); ui_audit("media-detail")


def playback():
    media_open(); mock(clear_log=True)
    if find("^(Play|Resume|Start Over)"):
        tap("^(Play|Resume)", wait=8)
    for i in range(3):
        shot(f"player-{i}"); time.sleep(3)
    log = [e["path"] for e in mock_log()]
    assert any("/Videos/" in p for p in log), f"no video stream request; calls {log[:10]}"
    assert any("Sessions/Playing" in p for p in log), "playback never reported to Jellyfin"
    key("A", wait=1); shot("player-paused"); ui_audit("player")
    key("BACK", wait=1); key("BACK", wait=2)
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
            box = max((k for k in root.walk() if k.scrollable), key=lambda k: k.w * k.h, default=None)
            if not box:
                break
            x, y = box.c; sh(f"input swipe {x} {y + box.h // 3} {x} {y - box.h // 3} 400"); time.sleep(0.8)
        with open(OUT / "settings-inventory.jsonl", "a") as fh:
            fh.write(json.dumps({"category": cat, "texts": seen}, ensure_ascii=False) + "\n")
        return f"{len(seen)} labels"
    return f


def main():
    sh("settings put secure immersive_mode_confirmations confirmed")
    stop(); launch(8)
    check("onboarding.process-death", onboarding_kill)
    if not check("onboarding.walkthrough", onboarding) and find("Skip Setup"):
        tap("Skip Setup", wait=2)
    for n, f in (("romm", romm), ("redump", redump), ("jellyfin", jellyfin), ("seerr", seerr), ("pc", pc)):
        check("service." + n, f)
    close_all(); time.sleep(5)
    for t in TABS:
        check("tab." + t, tab_check(t))
    check("nav.bumpers", bumper_cycle)
    for b, n, p in (("SELECT", "Settings", "Close Settings"), ("L3", "Apps", "Close App Drawer"), ("START", "Menu", "Close Menu"),
                    ("R3", "Audio", "Now Playing|Audio|Notification Access|Media")):
        check("drawer." + n, drawer(b, n, p))
    check("nav.dock", dock_tap)
    check("search.global", search)
    for n, f in (("library", library), ("quick-actions", quick_actions), ("detail", detail), ("download", download)):
        check("games." + n, f)
    check("media.open", media_open); check("media.playback", playback)
    for c in CATS:
        check("settings." + c, settings_page(c))
    json.dump(mock_log(), open(OUT / "mock-log.json", "w"))


if __name__ == "__main__":
    main()
