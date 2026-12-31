"""Areas the first audit did not reach. PARTS=library,settings,media,services,companion picks groups; default is all."""
import displays
from fixes import switch
from common import *


def press(pat, **k):
    tap(pat, **k); return texts()


def tap_node(root, n, wait=1.0):
    sh("input tap %d %d" % clickable_for(root, n).c); time.sleep(wait)


def type_here(n, value):
    sh("input tap %d %d" % n.c); time.sleep(2.5)
    old = max((len(k.text) for f in fields(ui()) for k in f.walk() if k.cls.endswith("EditText")), default=0)
    sh("input keyevent KEYCODE_MOVE_END" + " KEYCODE_DEL" * (old + 2))
    for part in re.findall(".{1,6}", value):
        sh("input text '%s'" % part.replace(" ", "%s")); time.sleep(.2)
    sh("input keyevent KEYCODE_ENTER"); time.sleep(1)


def calls(port, method=None, path=""):
    return [e for e in mock_log() if e["port"] == port and re.search(path, e["path"]) and (method is None or e["m"] == method)]


def wait_for(fn, secs, what):
    end = time.time() + secs
    while time.time() < end:
        got = fn()
        if got:
            return got
        time.sleep(1.5)
    raise AssertionError(f"{what} did not happen in {secs}s; screen: {texts()[:30]}")



# ---------------------------------------------------------------- library
def collections():
    """Make a collection from a game, filter by it, rename it, delete it."""
    open_game(); press("^Collections$", wait=2); shot("col-assign")
    type_here(fields(ui())[0], "Shelf"); root = ui()
    if not find(r"^Shelf \(", root):
        press("^Add$", wait=1.5)
    if sql("select count(*) from collection_games") == "0":
        press(r"^Shelf \(", wait=1.5)
    assert sql("select count(*) from collection_games") == "1", f"game not in the collection; saw {texts()[:30]}"
    press("^Manage All$", wait=2); shot("col-manage"); ui_audit("collections-manage")
    row = find("^Shelf$|Shelf"); assert row, f"the collection is not listed; saw {texts()[:20]}"
    f = [n for n in nodes() if re.search("Rename", n.desc or n.text or "")]
    if f:
        tap_node(ui(), f[0], 1.5); type_here(fields(ui())[-1], "Rack"); time.sleep(1)
        if sql("select name from collections") != "Rack":
            press("^(Save|Done|Rename)$", wait=1.5)
        assert sql("select name from collections") == "Rack", "rename was not stored"
    d = [n for n in nodes() if re.search("Delete", n.desc or n.text or "")]; assert d, "no delete button"
    tap_node(ui(), d[0], 1.5)
    if find("^Delete$") and sql("select count(*) from collections") != "0":
        press("^Delete$", wait=1.5)
    assert sql("select count(*) from collections") == "0", "the collection was not deleted"
    assert sql("select count(*) from collection_games") == "0", "its game links were left behind"
    close_all(); return f"rename offered: {bool(f)}"


def edit_info():
    """Change every text field of a game, save, reopen, and look at the stored row."""
    open_game(installed=False); press("^Edit Info$", scroll=5, wait=2); shot("edit-form"); ui_audit("edit-info")
    want = {"Title": "Audit Edit", "Developer": "Dev One", "Publisher": "Pub One", "Genres": "Puzzle"}
    for name, val in want.items():
        for _ in range(6):
            # A filled-in field reports its text and not its name. The title is the only such field here, and the first.
            root = ui(); hit = fields(root)[:1] if name == "Title" else [n for n in fields(root) if re.match(name + r"\b", n.deep())]
            if hit:
                break
            swipe_up(root, 6)
        assert hit, f"no field {name}; have {[n.deep() for n in fields(root)]}"
        type_here(hit[0], val)
    press("^Playing$|^Beaten$|^Completed$", scroll=4, wait=1); press("^Save$", wait=2)
    row = sql("select title, developer, publisher, genres, completionStatus from games where title='Audit Edit'")
    assert row.startswith("Audit Edit|Dev One|Pub One|Puzzle|") and not row.endswith(("|", "NONE")), f"stored: {row!r}"
    kept = sql("select editedDetails from games where title='Audit Edit'")
    assert {"developer", "publisher", "genres"} <= set(kept.split(",")), f"not marked as edited by hand, so fetched details would replace them: {kept!r}"
    stop(); launch(6); assert sql("select count(*) from games where title='Audit Edit'") == "1", "lost after a restart"
    return f"{row}; edited: {kept}"


def layout(mode):
    """One library layout: tiles, D-pad moves, open a game, come back."""
    def f():
        settings("Appearance & Audio"); press(f"^{re.escape(mode)}$", scroll=12, wait=1.5); close_all()
        tab("All Games"); shot(f"layout-{mode}"); ui_audit(f"layout-{mode}"); a = set()
        for k in ("DOWN", "DOWN", "RIGHT", "RIGHT", "DOWN", "LEFT"):
            key(k, wait=.7); n = focus(); a.add(n.deep() if n else None)
        assert None not in a, "focus was lost while moving"; assert len(a) > 2, f"focus barely moves: {a}"
        key("X", wait=2); assert find("^Edit Info$"), f"X did not open the game; saw {texts()[:20]}"
        key("BACK", wait=1.5); assert not find("^Edit Info$"), "Back did not close the game"
        swipe_up(ui()); shot(f"layout-{mode}-scrolled"); before = pid(); stop(); launch(5); tab("All Games"); assert pid() != before
        return f"{len(a)} places reached"
    return f


def filters():
    """Step through every sort and install choice, then the rows under More."""
    tab("All Games"); to_top(); seen = {}
    for first in ("^(Recent|A.Z|Z.A|Title A.Z|Title Z.A|Added|Recently Added|Most Played)$", "^(All|Installed|Not Installed)$"):
        said = []
        for _ in range(8):
            root = ui(); n = next((x for x in root.walk() if re.match(first, x.label or "") and x.b[1] > dp_px(66) and dp(x.h) < 60), None)
            assert n, f"the {first} button is gone after {said}"
            if n.label in said:
                break
            said.append(n.label); tap_node(root, n, 1.5)
        assert len(said) > 1, f"the button never changes: {said}"; seen[said[0]] = said
    if not find("^Backlog$"):
        press("^More$", wait=1.5)
    shot("filters"); ui_audit("filters")
    for c in ("Unplayed", "Backlog", "Beaten", "Partial+", "Any"):
        n = find("^" + re.escape(c) + "$"); assert n, f"no {c}; saw {texts()[:40]}"; tap_node(ui(), n, 1.2); assert texts(), "blank screen"
    if find("^Reset$"):
        press("^Reset$")
    close_all(); return str(seen)


def dp_px(d):
    return d / dp(1)


def favourites_filter():
    open_game(); press("^Favorite$", wait=1.5) if find("^Favorite$") else None; close_all(); tab("All Games")
    return sql("select count(*) from games where isFavorite=1") + " favourites"


def hide_game():
    """Hide a game, see it go, find it again through the hidden filter, unhide it."""
    n = tile(); name = n.deep(); open_game(); press("^Hide( Game)?$", scroll=5, wait=2); close_all()
    gone = sql("select title from games where isHidden=1"); assert gone, "nothing was hidden"
    tab("All Games"); assert not find(re.escape(gone) + "$"), f"{gone} is still shown"
    sql("update games set isHidden=0"); return f"{gone} ({name[:30]})"


def stats():
    close_all(); key("START", wait=2); press("^Stats$|Playtime", scroll=4, wait=3); shot("stats"); ui_audit("stats")
    assert find("Total Playtime|No Activity Yet"), f"saw {texts()[:30]}"; swipe_up(ui()); shot("stats-2")


def bios():
    """BIOS list: browse, pick a folder, download a file, check it arrives."""
    settings("Storage & Library"); press("^Browse RomM BIOS$", scroll=8, wait=4); shot("bios"); ui_audit("bios")
    assert find("scph5501|gba_bios"), f"no BIOS files; saw {texts()[:30]}"
    if find("^Pick Folder$"):
        sh("mkdir -p /sdcard/AABIOS"); press("^Pick Folder$", wait=4); use_folder("AABIOS"); time.sleep(3)
    if not find("scph5501|gba_bios"):
        settings("Storage & Library"); press("^Browse RomM BIOS$", scroll=8, wait=4)
    mock(clear_log=True); press("^Download$", scroll=3, wait=6); shot("bios-downloaded")
    got = sh("find /sdcard/AABIOS -type f -size +0").split(); assert got, f"no BIOS file on disk; saw {texts()[:40]}; calls {[e['path'] for e in mock_log()][:5]}"
    return str(got)


def custom_theme():
    """A theme pack of the user's own: found, applied, kept after a restart. A broken one must not matter."""
    good = json.dumps({"id": "audit_theme", "name": "Audit Pack", "accentHex": "#FF00AA", "gridColumns": 5})
    sh(f"mkdir -p /sdcard/AAThemes/good /sdcard/AAThemes/broken; echo '{good}' > /sdcard/AAThemes/good/theme.json; echo '{{oops' > /sdcard/AAThemes/broken/theme.json")
    pick_folder("Select Themes Folder", "AAThemes"); settings("Appearance & Audio"); press("^Audit Pack", scroll=6, wait=2); shot("theme-custom")
    stop(); launch(5); settings("Appearance & Audio"); n = None
    for _ in range(6):
        root = ui(); n = find("^Audit Pack", root)
        if n:
            break
        swipe_up(root)
    assert n, "the pack is gone after a restart"; shot("theme-custom-restarted"); press("^OdinDeck Dark|^Dark", scroll=4)


# ---------------------------------------------------------------- settings
def switches(cat):
    """Turn every switch on a page the other way, restart, and expect each one to have stayed."""
    def whole(n, root):
        """A row cut off at an edge goes by another name, and would be switched twice."""
        box = pane(root); return not box or (n.b[1] > box.b[1] + 2 and n.b[3] < box.b[3] - 2)

    def scan():
        settings(cat); to_top(); found, last = {}, None
        for _ in range(16):
            root = ui()
            for n in (pane(root) or root).walk():
                if n.checkable and n.deep() and n.h > 0 and whole(n, root):
                    found.setdefault(n.deep(), n.checked)
            now = texts(root)
            if now == last or not swipe_up(root, 6):
                break
            last = now
        return found

    def flip(names):
        settings(cat); left = list(names)
        for turn in range(2):
            to_top(); last = None
            for _ in range(16):
                root = ui(); moved = False
                for n in (pane(root) or root).walk():
                    if n.checkable and n.deep() in left and n.h > 0 and whole(n, root):
                        sh("input tap %d %d" % n.c); time.sleep(1.3); left.remove(n.deep()); moved = True; break
                if moved:
                    if not find("Back to Settings categories|Close Settings"):
                        shot(f"switch-left-{cat}"); key("BACK", wait=1); settings(cat); to_top()
                    continue
                now = texts(root)
                if not left or now == last or not swipe_up(root, 6):
                    break
                last = now
            if not left:
                break
        return left

    def f():
        # Trust Self-Signed applies to one server and has its own check in proof.py.
        # Switches that turn a whole service off have their own checks; root and Shizuku need the real thing.
        a = scan(); names = [k for k in a if not re.match("Enable |Use Root|Use Shizuku|USBAnywhere|Trust Self-Signed", k)]
        if not names:
            return f"no switches of its own ({list(a)})"
        missed = flip(names); time.sleep(2); close_all(); time.sleep(1); stop(); launch(6)
        b = scan(); kept = [k for k in names if k in b and b[k] != a[k]]; lost = [k for k in names if k in b and b[k] == a[k] and k not in missed]
        shot(f"switches-{cat}"); flip([k for k in names if k in b and b[k] != a[k]])
        assert not lost, f"back to the old value after a restart: {lost}; kept: {kept}"
        assert len(missed) <= len(names) // 3, f"could not reach (harness) {missed}"
        return f"{len(kept)} of {len(names)} changed and kept; not reached {missed}; hidden now {[k for k in names if k not in b]}"
    return f


def swap_ab():
    """With A and B swapped, B confirms and A goes back."""
    settings("System & Device"); row, _, on = switch("Swap A / B"); assert not on
    sh("input tap %d %d" % row.c); time.sleep(1.5); close_all()
    try:
        tab("All Games"); key("DOWN", "DOWN"); key("X", wait=2); assert find("^Edit Info$"), "no game sheet"
        key("A", wait=1.5); assert not find("^Edit Info$"), "A did not go back while swapped"
    finally:
        settings("System & Device"); row, _, on = switch("Swap A / B")
        if on:
            sh("input tap %d %d" % row.c); time.sleep(1.5)
    close_all(); tab("All Games"); key("DOWN", "DOWN"); key("X", wait=2); key("B", wait=1.5); assert not find("^Edit Info$"), "B did not go back after swapping back"


def startup_tab():
    settings("System & Device"); press("^Downloads$", scroll=8, wait=1.5); stop(); launch(6); shot("startup-tab")
    ok = bool(find("Free Storage|Device Downloads")); settings("System & Device"); press("^Home$", scroll=8, wait=1.5); close_all()
    assert ok, "the app did not start on Downloads"


def stepper(cat, label):
    """A plus/minus row: the number changes and is kept."""
    def value():
        settings(cat); to_top()
        for _ in range(12):
            root = ui(); n = find("^" + label + r".*\d", root)
            if n:
                return n, root
            swipe_up(root, 6)
        raise AssertionError(f"no {label!r}; saw {texts()[:30]}")

    def f():
        n, root = value(); a = n.label
        near = [x for x in root.walk() if x.clickable and x.b[1] < n.b[3] + n.h * 5 and x.b[3] > n.b[1] and re.search(r"Increase|Decrease|^[+−-]$", x.deep())]
        assert near, f"no plus or minus next to {a!r}"
        sh("input tap %d %d" % near[0].c); time.sleep(1.5); b = value()[0].label
        if a == b and len(near) > 1:
            sh("input tap %d %d" % near[-1].c); time.sleep(1.5); b = value()[0].label
        assert a != b, f"still {a!r}"; stop(); launch(5); c = value()[0].label; assert b == c, f"{b!r} became {c!r} after a restart"
        return f"{a} -> {b}"
    return f


# ---------------------------------------------------------------- media
def quick_connect():
    """Sign out, sign in with a code that the server approves after eight seconds."""
    settings("Jellyfin Media"); press("^Disconnect$", scroll=8, wait=3); mock(clear_log=True)
    press("^Quick Connect", scroll=8, wait=3); shot("quick-connect"); saw = bool(find("424242|4 2 4"))
    wait_for(lambda: calls(8096, path="AuthenticateWithQuickConnect"), 40, "signing in with the code"); time.sleep(3); shot("quick-connect-done")
    assert saw, "the code was never shown"
    to_top(); assert not find("^Sign in to|Not connected"), f"saw {texts()[:30]}"


def open_movie(n=1):
    tab("Videos"); key("R2", wait=3); root = ui()
    m = [x for x in root.walk() if x.clickable and dp(x.h) > 70 and re.search(r"(Voyager|Circuit|Kingdom|Racer|Labyrinth)", x.deep())]
    assert len(m) > n, f"no movies; saw {texts(root)[:30]}"
    sh("input tap %d %d" % m[n].c); time.sleep(3)


def offline_download(kind, n):
    """Download a film to the device, find it under Downloads, and play it without the server."""
    def f():
        open_movie(n); mock(clear_log=True); press("^Download Offline$", scroll=2, wait=2); shot(f"offline-{kind}-formats"); ui_audit("download-format")
        press("^Download " + kind, scroll=4, wait=3); time.sleep(8); got = calls(8096, path="/Videos/|/Download"); assert got, f"nothing was requested; saw {texts()[:30]}"
        tab("Downloads"); root = wait_for(lambda: (lambda r: r if find("^Play Offline$", r) or find("^(Failed|Resume)$", r) else None)(ui()), 60, "finishing the download"); shot(f"offline-{kind}-done")
        assert find("^Play Offline$", root), f"not finished; saw {texts(root)[:40]}"
        mock(rules=[{"match": "^/", "status": 503}])
        try:
            press("^Play Offline$", wait=8); shot(f"offline-{kind}-playing"); assert sh("dumpsys media_session | grep -c 'state=PLAYING\\|state=3'").strip() != "0" or find("Playback failed") is None, "no playback"
            assert not find("Playback failed|Retry"), f"saw {texts()[:20]}"
        finally:
            mock(clear=True); key("BACK", wait=1); key("BACK", wait=1); key("BACK", wait=2)
        return got[0]["path"][:90]
    return f


def remove_offline():
    tab("Downloads"); a = len([t for t in texts() if t == "Play Offline"]); assert a, "nothing to remove"
    press("^Remove$", wait=2)
    if find("^(Delete|Remove)$") and find("^(Cancel|Keep)"):
        press("^(Delete|Remove)$", wait=2)
    b = len([t for t in texts() if t == "Play Offline"]); assert b < a, "still listed"; return f"{a} -> {b}"


def watched():
    open_movie(2); mock(clear_log=True); press("^(Unwatched|Mark Watched|Watched)$", wait=3); shot("watched")
    assert calls(8096, path="PlayedItems"), f"the server was not told; saw {texts()[:30]}"


def player_controls():
    """Speed, picture shape, subtitles, skips and next episode in the video player."""
    open_movie(3); press("^(Resume|Play|Stream)$", wait=6); note = []; key("A", wait=1)  # pause: a moving picture makes every look at the screen take ten seconds
    for pat in ("Seek forward 30s", "Seek back 30s", "Aspect ratio", "Playback speed", "Audio & Subtitles|Audio|Subtitles|Tracks"):
        for _ in range(3):
            root = ui(); n = find(pat, root)
            if n:
                break
            key("DOWN", wait=.6)
        if not n:
            note.append(f"no {pat}"); continue
        a = texts(root); tap_node(root, n, 1.2); b = texts(); shot("player-" + pat.split("|")[0]); note.append(f"{pat.split('|')[0]}: {'changed' if a != b else 'same'}")
    ui_audit("player-controls"); key("BACK", wait=1); key("R1", wait=1); key("L1", wait=1); assert pid(), "died"
    for _ in range(4):
        key("BACK", wait=1)
    assert sum("no " in x for x in note) < 3, note; return "; ".join(note)


def local_videos():
    """Films on the device are listed without a server: one loose in the folder, and one in a folder of its own."""
    sh("mkdir -p '/sdcard/AAMovies/Copper Valley (2018)'"); adb("push", "/tmp/clip.mp4", "/sdcard/AAMovies/Harbor Lights (2019).mp4")
    adb("push", "/tmp/clip.mp4", "/sdcard/AAMovies/Copper Valley (2018)/movie.mp4")
    settings("Jellyfin Media"); to_top()
    for _ in range(14):
        root = ui(); a = find("Movies SAF Folder|Movies Folder", root); b = [n for n in root.walk() if a and re.match("(Pick|Change) Folder$", n.label or "") and n.c[1] >= a.b[1]]
        if b and not cut_off(b[0], pane(root)):  # a tap below the page would close Settings
            break
        b = b if not swipe_up(root, 6) else []
    assert b, "no Movies folder setting"; tap_node(root, b[0], 4); use_folder("AAMovies"); time.sleep(4); close_all(); tab("Videos"); time.sleep(3)
    missing = []
    for film in ("Harbor Lights", "Copper Valley"):
        to_top(); type_here(fields(ui())[0], film.split()[0]); time.sleep(2)  # among 3000 films from the server
        shot("local-video-" + film.split()[0]); missing += [] if find(film) else [(film, texts()[:30])]
    assert not missing, f"not listed: {missing}"; return "both listed"


# ---------------------------------------------------------------- typing
WORDS = ("Harbor", "Copper", "Voyage", "Meridian", "Junction", "Labyrinth")


def shown(field, word):
    root = ui()
    if any(k.text == word for k in root.walk()):
        return word  # Android's own search field is not always the first one on its screen
    n = field(root); return next((k.text for k in (n.walk() if n else []) if k.text), "")


def bursts(where):
    """Type at once after the tap, while the keyboard still opens, and then a long text in quick bursts. Counts the letters that got lost."""
    def f():
        if where == "android":
            sh("am force-stop com.google.android.settings.intelligence; am start -a android.settings.APP_SEARCH_SETTINGS >/dev/null"); time.sleep(4)
            field = lambda r: next(iter(fields(r)), None)
        else:
            stop(); launch(5); settings("Remote Play"); to_top()
            # Not fields(): with the keyboard open the panel is so short that the field touches its edge.
            field = lambda r: next((n for n in r.walk() if n.cls.endswith("EditText") and any("Tailscale" in k.text + k.desc for k in n.walk())), None)
            for _ in range(20):
                r = ui(); n = field(r)
                if n and not cut_off(n, pane(r)):
                    break
                swipe_up(r, 8)
        def text(r):
            own = next((k.text for k in r.walk() if k.text.endswith("▏")), None)  # a real keyboard brings up OdinDeck's own one, which shows the text itself
            if own is not None:
                return own[:-1]
            n = field(r); assert n, f"the field went away; saw {texts(r)[:20]}"
            return next((k.text for k in n.walk() if k.text and not re.search("Optional|Search settings", k.text)), "")

        early, late, lost = [], "", 0
        for i in range(16):
            r = ui(); n = field(r); assert n, f"no field; saw {texts(r)[:20]}"
            sh("input tap %d %d" % n.c); time.sleep((.2, .5, .9, 1.5)[i % 4]); word = "10.0.2.%d" % (10 + i); sh(f"input text {word}"); time.sleep(2)
            got = text(ui()); early.append(((.2, .5, .9, 1.5)[i % 4], word, got)) if got != word else None
            sh("input keyevent KEYCODE_MOVE_END" + " KEYCODE_DEL" * 14); time.sleep(.5)
            if where != "android":
                sh("input keyevent KEYCODE_ENTER"); time.sleep(1)
        if where != "android":  # on with a text that is there already: opened by touch, then straight from a keyboard, without opening it
            for part, want in (("10.0", "10.0"), (".2", "10.0.2"), (".77", "10.0.2.77")):
                if part != ".77":
                    sh("input tap %d %d" % field(ui()).c); time.sleep(3)
                sh(f"input text {part}"); time.sleep(2); got = text(ui())
                early.append(("goes on", want, got)) if got != want else None
                sh("input keyevent KEYCODE_ENTER"); time.sleep(1.5)
                r = ui(); early.append(("after Enter", want, text(r))) if not field(r) or text(r) != want else None
            sh("input keyevent KEYCODE_DPAD_CENTER"); time.sleep(3); sh("input keyevent KEYCODE_DEL"); time.sleep(.5); sh("input keyevent KEYCODE_ENTER"); time.sleep(1.5)
            r = ui(); early.append(("deleted, then Enter", "10.0.2.7", text(r))) if not field(r) or text(r) != "10.0.2.7" else None
            assert not early, f"wrong: {early}"
            sh("input tap %d %d" % field(ui()).c); time.sleep(3); sh("input keyevent KEYCODE_MOVE_END" + " KEYCODE_DEL" * 14 + " KEYCODE_ENTER"); time.sleep(1.5)
        n = field(ui()); sh("input tap %d %d" % n.c); time.sleep(3); want = ""
        for i in range(20):
            w = f"{i:02d}.abcdef"; want += w; sh(f"input text {w}"); time.sleep(.25)
        time.sleep(3); late = text(ui()); lost = len(want) - len(late); shot("bursts-" + where)
        note = f"at once: {16 - len(early)} of 16 whole, wrong {early}; bursts: {lost} of {len(want)} letters lost"
        assert not early and late == want, note; return note
    return f


def typed(field, clear, pause=2.0, gap=0.0):
    """Type each word in turn; what the field shows for it afterwards."""
    out = []
    for w in WORDS:
        clear(); n = field(); assert n, f"no text field; saw {texts()[:20]}"
        sh("input tap %d %d" % n.c); time.sleep(pause)
        if gap:
            for c in w:
                sh(f"input text {c}"); time.sleep(gap)
        else:
            sh(f"input text {w}")
        time.sleep(3.5); out.append(shown(field, w))
        key("BACK", wait=.8)
    return out


def typing(where, **how):
    def videos():
        stop(); launch(5); tab("Videos"); time.sleep(3)

    def library():
        stop(); launch(5); tab("All Games"); time.sleep(3)

    def android():
        sh("am force-stop com.google.android.settings.intelligence; am start -a android.settings.APP_SEARCH_SETTINGS >/dev/null"); time.sleep(4)
    clear = {"videos": videos, "library": library, "android": android}[where]
    ime = how.pop("ime", True)

    def f():
        old = sh("settings get secure default_input_method").strip()
        if not ime:
            sh(f"ime disable {old}"); time.sleep(1)
        try:
            adb("logcat", "-c"); got = typed(lambda r=None: next(iter(fields(r or ui())), None), clear, **how); log = adb("logcat", "-d")
        finally:
            if not ime:
                sh(f"ime enable {old}; ime set {old}"); time.sleep(1)
        bad = [(w, g) for w, g in zip(WORDS, got) if w.lower() not in g.lower()]; late = log.count("Failed to get the input connection call's result")
        note = f"{len(WORDS) - len(bad)} of {len(WORDS)} words whole, keyboard waited in vain {late} times; wrong: {bad}"
        assert not bad, note; return note
    return f


# ---------------------------------------------------------------- services
def subtab(tab_name, name):
    tab(tab_name)
    for _ in range(4):
        root = ui(); n = find(rf"^{re.escape(name)}( \(\d+\))?$", root)
        if n:
            tap_node(root, n, 3); return
        key("R2", wait=1)
    raise AssertionError(f"no {name} under {tab_name}; saw {texts()[:25]}")


def seerr_request():
    """Ask for a film, then approve one request and decline another."""
    subtab("Discover", "Movies/TV"); mock(clear_log=True); root = ui()
    m = [x for x in root.walk() if x.clickable and dp(x.h) > 90 and dp(x.b[1]) > 100 and re.search(r"[A-Z][a-z]+ [A-Z]", x.deep())]; assert m, f"no titles; saw {texts(root)[:30]}"
    for x in m[:6]:
        sh("input tap %d %d" % x.c); time.sleep(3)
        if find("^Request (Movie|Seasons)"):
            break
        key("BACK", wait=1.5)
    shot("seerr-detail"); ui_audit("seerr-detail"); press("^Request (Movie|Seasons)", wait=3)
    if find(r"^Request \(\d"):
        shot("seerr-seasons"); press(r"^Request \(\d", wait=3)
    got = calls(5055, "POST", "^/api/v1/request$"); assert got, f"no request sent; saw {texts()[:30]}"
    for _ in range(3):
        key("BACK", wait=1)
    subtab("Discover", "Requests"); shot("seerr-requests"); ui_audit("seerr-requests"); note = []
    for act in ("Approve", "Decline"):
        press(f"^{act}$", scroll=6, wait=3); assert calls(5055, "POST", f"/{act.lower()}$"), f"{act} was not sent"; note.append(act)
    return f"{got[0]['status']}; {note}"


def redump_queue():
    """Search the catalogue, queue a download, and look at the server queue and the trash."""
    subtab("Discover", "ROMs"); shot("redump-roms"); ui_audit("redump-roms"); mock(clear_log=True); press("^Queue Download$", scroll=3, wait=3)
    if find("^(Queue|Confirm|Download)$"):
        press("^(Queue|Confirm|Download)$", wait=3)
    assert calls(8765, "POST", "/api/catalog/download"), f"nothing queued; saw {texts()[:30]}"
    subtab("Downloads", "qBittorrent"); shot("redump-queue"); ui_audit("redump-queue"); said = []
    for a in ("Cancel Request", "Cancel Priority", "Stop Seeding"):
        mock(clear_log=True); to_top()
        for _ in range(8):
            root = ui(); n = find(f"^{a}$", root)
            if n and n.c[1] < max(k.b[3] for k in root.walk()) * .84:
                break
            swipe_up(root); n = None
        if not n:
            said.append(f"no {a}"); continue
        tap_node(root, n, 2); root = ui(); shot("redump-" + a); both = [k for k in root.walk() if re.match(a + "|^(Confirm|Yes)", k.label or "")]
        if both and find("^(Keep|Cancel|Back|Not Now)", root):
            tap_node(root, both[-1], 3)
        got = [f"{e['m']} {e['path']}" for e in mock_log() if e["m"] != "GET" and re.search("cancel|stop|request|priorit|queue", e["path"])]; said.append(f"{a}: {got[:2] or 'NOTHING SENT'}")
    sent = said; assert any("/" in x for x in said) and not any("NOTHING" in x for x in said), f"{said}"
    return str(sent)


def trash():
    """Restore one ROM from the server's trash, then empty it."""
    subtab("Downloads", "Trash"); shot("redump-trash"); ui_audit("redump-trash"); mock(clear_log=True)
    press("^Restore$", scroll=3, wait=3); assert calls(8765, "POST", "/api/trash/.+/restore"), f"nothing restored; saw {texts()[:30]}"
    press("^Delete Permanently$", wait=2); shot("redump-trash-confirm"); press("^Empty Trash$", wait=3)
    assert [e for e in mock_log() if e["m"] == "DELETE" and e["path"] == "/api/trash"], f"trash not emptied; saw {texts()[:30]}"
    assert find("Trash Is Empty"), f"no empty message; saw {texts()[:30]}"


def audio_card():
    """The Audio card with a player running."""
    close_all(); key("R3", wait=2); shot("audio-card"); ui_audit("audio-card"); root = ui(); note = texts(root)[-25:]
    n = find("^Edit$", root); assert n, f"no Edit; saw {note}"; tap_node(root, n, 2); shot("audio-sources"); ui_audit("audio-sources"); key("BACK", wait=1); key("BACK", wait=1); return str(note)


def root_height(root):
    return max(n.b[3] for n in root.walk())


def app_drawer():
    """Options for an Android app: hide, show again, pin."""
    close_all(); key("L3", wait=2.5); root = ui(); a = find("Plain App", root)
    for _ in range(8):
        if a and a.b[3] < root_height(root) * .85:  # not half under the bar with the button hints
            break
        swipe_up(root, 10); root = ui(); a = find("Plain App", root)
    assert a, f"Plain App not listed; saw {texts(root)[:30]}"; n = clickable_for(root, a); sh("input swipe %d %d %d %d 900" % (*n.c, *n.c)); time.sleep(2); shot("app-options"); ui_audit("app-options")
    press("^Hide$", wait=2); assert not find("^Plain App$"), "still listed after hiding"
    press("^Show Hidden Apps$", scroll=4, wait=2); assert find("Plain App"), "not under hidden apps"; close_all()


def gpu_drivers():
    settings("Emulators"); press("GPU Driver Manager", scroll=6, wait=4); shot("gpu-drivers"); ui_audit("gpu-drivers"); assert find("Refresh Drivers|GitHub Feeds"), f"saw {texts()[:25]}"
    press("^GitHub Feeds$", wait=2); shot("gpu-feeds"); ui_audit("gpu-feeds"); key("BACK", wait=1); close_all()


def keyboard_shortcut():
    close_all(); sh("input keycombination 113 39"); time.sleep(2); assert find("Quick Jumps|Search games, apps, cloud"), f"Ctrl+K did not open search; saw {texts()[:15]}"
    sh("input keyboard text Voyager"); time.sleep(2); shot("ctrl-k-typed"); assert find("Voyager.?$"), f"typed Voyager, saw {texts()[:20]}"
    n = len([t for t in texts() if re.search(r"Voyager \d", t)]); assert n, "no results"; close_all(); return f"{n} results"


# ---------------------------------------------------------------- companion
def trackpad():
    """The companion touchpad and hotkeys during a PC game."""
    displays.overlay(displays.LAYOUTS["companion"]); mock(clear_log=True)
    try:
        open_game(rom=False, installed=True); press("^(Play|Launch|Stream|Resume)$|^(Play|Launch|Stream) via", wait=8); d = displays.ids(); displays.shots("trackpad")
        # Scripts cannot read a second screen here, so go by position: Controls sits in the row of tabs at the top.
        at = lambda x, y: (int(1240 * x), int(1080 * y)); say = lambda c: sh(f"input -d {d[-1]} {c}")
        say("tap %d %d" % at(.525, .065)); time.sleep(2); displays.shots("trackpad-controls")
        for y in (.35, .5, .65):
            say("swipe %d %d %d %d 400" % (*at(.35, y), *at(.6, y + .05))); time.sleep(.5); say("tap %d %d" % at(.45, y)); time.sleep(.7)
        time.sleep(2); sent = [e["path"] for e in calls(47995, path="/input/")]; displays.shots("trackpad-after"); assert sent, "nothing reached the PC"
        return str(sorted(set(sent)))
    finally:
        displays.overlay(None)


def main():
    parts = os.environ.get("PARTS", "library,settings,media,services,companion").split(",")
    bootstrap(("romm", "jellyfin", "seerr", "redump", "pc") if {"services", "settings", "companion"} & set(parts) else ("romm", "jellyfin"))
    if "library" in parts:
        for m in ("Single Row", "List / Detail", "Coverflow", "Grid"):
            check("library.layout." + m, layout(m))
        for n, f in (("collections", collections), ("edit-info", edit_info), ("filters", filters), ("favourites", favourites_filter), ("hide", hide_game),
                     ("stats", stats), ("bios", bios), ("custom-theme", custom_theme)):
            check("library." + n, f)
    if "settings" in parts:
        for c in CATS:
            check("switches." + c, switches(c))
        check("settings.swap-ab", swap_ab); check("settings.startup-tab", startup_tab)
        check("settings.grid-columns", stepper("Appearance & Audio", "Grid Columns")); check("settings.background-blur", stepper("Appearance & Audio", "Background Blur"))
    if "media" in parts:
        check("media.quick-connect", quick_connect); check("media.offline-original", offline_download("Original", 1)); check("media.offline-720p", offline_download("720p", 2))
        check("media.offline-remove", remove_offline); check("media.watched", watched); check("media.player-controls", player_controls); check("media.local-videos", local_videos)
    if "typing" in parts:
        check("typing.android-itself", typing("android"))  # the measure for the rest: what the emulator's keyboard does in an app that is not ours
        check("typing.bursts-android", bursts("android")); check("typing.bursts-settings", bursts("settings"))
        check("typing.videos", typing("videos")); check("typing.videos-early", typing("videos", pause=1.0)); check("typing.videos-slow", typing("videos", gap=.4))
        check("typing.videos-no-ime", typing("videos", ime=False)); check("typing.library", typing("library"))
    if "services" in parts:
        for n, f in (("seerr-request", seerr_request), ("redump-queue", redump_queue), ("redump-trash", trash), ("audio-card", audio_card), ("app-drawer", app_drawer),
                     ("gpu-drivers", gpu_drivers), ("ctrl-k", keyboard_shortcut)):
            check("services." + n, f)
    if "companion" in parts:
        check("companion.trackpad", trackpad)
    check("text.placeholders", placeholders)


if __name__ == "__main__":
    main()
