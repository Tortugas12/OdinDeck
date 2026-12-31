"""Proof for the fixes of pull request 60 that no other suite covers, and for the PC client selector. PARTS=clients,play,search,trust,labels"""
import faults
from extra import calls, wait_for
from common import *

# In the order the app lists them. The first is installed for every suite, the rest only here.
CLIENTS = [("Artemis", "com.limelight.root.noir"), ("Artemis-Dual-Screen", "com.limelight.root.dualscreen"), ("Artemide", "com.limelight.root.perf"),
           ("Nightjar", "com.butterpollo.client"), ("DELOS", "io.github.meitoncz.delos"), ("Starwire", "com.starwire.root"), ("Moonlight", "com.limelight")]
NEEDS_ID = ("Starwire", "Moonlight")
APKS = os.environ.get("APKS", "apks")


def install(*pkgs):
    for p in pkgs:
        path = f"{APKS}/stubs/{p}.apk" if os.path.exists(f"{APKS}/stubs/{p}.apk") else f"{APKS}/stubs/clients/{p}.apk"
        o = adb("install", "-r", path); assert "Success" in o, f"{p}: {o[-200:]}"


def uninstall(*pkgs):
    for p in pkgs:
        adb("uninstall", p)


def come_back():
    """Leave the app and return, as after installing something."""
    key("HOME", wait=1); sh(f"am start -n {ACT} >/dev/null"); time.sleep(3)


def selector():
    """The selector card: every choice in reading order, and the line below them."""
    settings("Remote Play"); to_top()
    for _ in range(20):
        root = ui(); head = find("^Default PC Streaming Client$", root); foot = find("^Active client:|is no longer installed|^No supported PC streaming client", root)
        if head and foot and foot.b[1] > head.b[1]:
            names = "|".join(re.escape(n) for n, _ in CLIENTS)
            row = [n for n in root.walk() if n.text and head.b[3] <= n.b[1] < foot.b[1] and re.match(rf"(Auto( \(.+\))?|{names})$", n.text)]
            return root, sorted(row, key=lambda n: (n.b[1] // 20, n.b[0])), foot.text
        if not swipe_up(root, 6):
            break
    raise AssertionError(f"no client selector; saw {texts()[:40]}")


def choose(name):
    root, row, _ = selector(); n = next((n for n in row if n.text == name or (name == "Auto" and n.text.startswith("Auto"))), None); assert n, f"no {name}; have {[n.text for n in row]}"
    sh("input tap %d %d" % clickable_for(root, n).c); time.sleep(1.5); return selector()[2]


def start_pc_game(secs=8):
    """Press the stream button of an installed PC game. Returns what reached a client, what was sent to the PC, and what the app said."""
    close_all(); open_game(rom=False, installed=True); mock(clear_log=True); adb("logcat", "-b", "main", "-c"); tap("^Launch via", wait=0); said, end = [], time.time() + secs
    while time.time() < end:
        root = ui(); said += [t for t in texts(root) if t not in said]
        if any(n.pkg not in ("", PKG) and n.text.startswith("STUB") for n in root.walk()):
            break
    got = [l for l in adb("logcat", "-d", "-s", "STUB_LAUNCH").splitlines() if "how=" in l]
    sent = [e["path"] for e in calls(47995, "POST")]; sh(f"am start -n {ACT} >/dev/null"); time.sleep(2); close_all(); return got, sent, said


def setup_pc():
    pc(); stop(); assert sql("select count(*) from server_configs where key='apollo'") == "1", "no Apollo settings after pairing"
    sql("update server_configs set baseUrl='https://10.0.2.2:47990', hostIp='10.0.2.2', port=47990, trustSelfSignedCerts=1, isEnabled=1 where key='apollo'"); launch(6)
    assert int(sql("select count(*) from games where sourceType='PLAYNITE_PC' and isInstalled=1") or 0) > 0, "no PC games"


def only_installed():
    """With one client installed, the selector offers Auto and that client, and nothing else."""
    _, row, foot = selector(); shot("clients-one"); have = [n.text for n in row]
    assert have == ["Auto (Artemis)", "Artemis"], f"offered: {have}"; assert foot == "Active client: Artemis", foot


def all_seven():
    """All seven installed while the app is in the background: they appear on return, in order."""
    install(*[p for _, p in CLIENTS[1:]]); come_back(); _, row, foot = selector(); shot("clients-seven"); ui_audit("client-selector")
    have = [n.text for n in row]; assert have == ["Auto (Artemis)"] + [n for n, _ in CLIENTS], f"offered: {have}"; return foot


def launches(name, pkg):
    """Choose one client: exactly that one starts, with the ids it needs, and the choice survives a restart."""
    def f():
        foot = choose(name); assert foot == f"Active client: {name if name != 'Auto' else 'Artemis'}", foot
        stop(); launch(5); foot = selector()[2]; assert foot.endswith(name if name != "Auto" else "Artemis"), f"after a restart: {foot}"
        got, sent, said = start_pc_game(); shot("client-" + name); assert len(got) == 1, f"{len(got)} starts: {got}; said {said[-8:]}"
        line = got[0]; assert f" pkg={pkg} " in line and " cmp=com.limelight.ShortcutTrampoline" in line, line
        x = dict(re.findall(r"extra\[(\w+)\]=(.*?)(?= extra\[| uriRead|$)", line)); assert x.get("UUID") == "AUDIT0123456789", f"host id: {x}"
        assert re.fullmatch(r"\d+", x.get("AppId", "")), f"AppId must be a number sent as text: {x}"; assert x.get("AppUUID", "").startswith("APP-"), x
        assert sent, "the PC was not told to start the game"; return f"{x}; PC got {sent[:2]}"
    return f


def no_app_id(name):
    """A client that needs a number for the app gets a clear message instead of a wrong start, and the PC is left alone."""
    def f():
        choose(name); mock(app_ids=False)
        try:
            got, sent, said = start_pc_game()
        finally:
            mock(app_ids=True)
        shot("client-no-id"); why = [t for t in said if "numeric AppId" in t]; assert not got, f"started anyway: {got}"
        assert why, f"no reason given; said {said[-10:]}"; assert not sent, f"the PC was still told: {sent}"; return why[0]
    return f


def uuid_is_enough():
    """Artemis does not need the number."""
    choose("Artemis"); mock(app_ids=False)
    try:
        got, _, said = start_pc_game()
    finally:
        mock(app_ids=True)
    assert len(got) == 1 and "extra[AppUUID]=APP-" in got[0] and "extra[AppId]" not in got[0], f"{got}; said {said[-8:]}"


def chosen_goes_away():
    """The chosen client is uninstalled: a warning, a message, and never another client in its place."""
    choose("Nightjar"); uninstall("com.butterpollo.client"); come_back(); _, row, foot = selector(); shot("client-gone")
    assert foot.startswith("Nightjar is no longer installed"), foot; assert "Nightjar" not in [n.text for n in row], "still offered"
    got, sent, said = start_pc_game(); why = [t for t in said if "Nightjar is not installed" in t]
    assert not got, f"another client was started: {got}"; assert why, f"no message; said {said[-10:]}"; assert not sent, f"the PC was told: {sent}"
    foot = choose("Auto"); assert foot == "Active client: Artemis", foot; return why[0]


def shared_debug():
    """One debug build carries the same id for three clients. It must be offered once, as Artemis."""
    uninstall(*[p for _, p in CLIENTS]); install("com.limelight.noirdebug"); come_back(); _, row, foot = selector(); shot("client-debug")
    have = [n.text for n in row]; uninstall("com.limelight.noirdebug"); assert have == ["Auto (Artemis)", "Artemis"], f"offered: {have}; {foot}"


def no_entry_point():
    """A build without the shortcut entry point cannot be started: say so, and leave the PC alone."""
    install("com.limelight.unofficial"); come_back(); foot = choose("Moonlight"); got, sent, said = start_pc_game(); uninstall("com.limelight.unofficial")
    why = [t for t in said if "Could not launch Moonlight" in t]; assert why and not got and not sent, f"started {got}; PC {sent}; {foot}; said {said[-10:]}"; return why[0]


def none_installed():
    come_back(); choose("Auto"); _, row, foot = selector(); shot("client-none"); assert [n.text for n in row] == ["Auto"] and foot.startswith("No supported"), f"{[n.text for n in row]}, {foot}"
    got, sent, said = start_pc_game(); assert any("No supported PC streaming client" in t for t in said) and not got and not sent, f"{got} {sent} {said[-10:]}"
    install(CLIENTS[0][1])


# ---------------------------------------------------------------- the pull request's other points
def offline_play_time():
    """Play without a connection. The time must wait on the device and reach RomM with the next sync."""
    open_game(installed=False); start_download(3); wait_download(); stop(); launch(5); faults.offline(); adb("logcat", "-b", "main", "-c")
    try:
        open_game(installed=True); tap("^Play$", wait=25); got = [l for l in adb("logcat", "-d", "-s", "STUB_LAUNCH").splitlines() if "how=" in l]; assert got, f"no emulator started; saw {texts()[:20]}"
        sh(f"am start -n {ACT} >/dev/null"); row = wait_for(lambda: sql("select romId, durationSeconds from pending_play_sessions"), 60, "keeping the play time")
        stop(); launch(5); assert sql("select romId, durationSeconds from pending_play_sessions") == row, "lost when the app was closed"
    finally:
        sh("svc wifi enable; svc data enable"); time.sleep(10)
    rom, secs = row.split("\n")[0].split("|"); assert int(secs) >= 15, f"played over 20 seconds, stored {secs}"; mock(clear_log=True)
    if sql("select count(*) from pending_play_sessions") != "0":
        faults.sync_now()
    done = wait_for(lambda: [e for e in mock_log() if re.search("sessions/.+/complete", e["path"]) and '"play_sessions":[{' in e["body"].replace(" ", "")], 60, "sending the play time")
    body = json.loads(done[0]["body"]); s = body["play_sessions"]; assert len(s) == 1 and str(s[0]["rom_id"]) == rom, f"sent {s}, stored {row}"
    time.sleep(2); assert sql("select count(*) from pending_play_sessions") == "0", "still waiting after RomM took it"
    n = sum(json.loads(e["body"]).get("play_sessions") not in (None, []) for e in done); assert n == 1, f"sent {n} times"; return str(s[0])


def above_keyboard():
    """With the on-screen keyboard up, at least one search result is whole and above it."""
    sh("settings put secure show_ime_with_hard_keyboard 1"); close_all(); key("SEARCH", wait=2); root = ui(); f = find("^Search games, apps", root); assert f, f"no search field; saw {texts(root)[:20]}"
    sh("input tap %d %d" % clickable_for(root, f).c); time.sleep(2); sh("input text Voyager"); time.sleep(3)
    ime = [tuple(map(int, m)) for m in re.findall(r"type=(?:ITYPE_IME|ime)\b[^\n]*?frame=\[(-?\d+),(-?\d+)\]\[(-?\d+),(-?\d+)\][^\n]*?visible=true", sh("dumpsys window"))]
    ime = [b for b in ime if b[3] > b[1]]; shot("search-keyboard")
    if not ime:
        raise Skip("the on-screen keyboard did not open")
    top = min(b[1] for b in ime); root = ui(); hits = [n for n in root.walk() if n.pkg == PKG and re.search(r"Voyager \d", n.label or "")]; whole = [n for n in hits if n.h > 0 and dp(n.h) >= 12 and n.b[3] <= top]
    close_all(); assert whole, f"keyboard from {top}; results at {[(n.label[:30], n.b) for n in hits][:5]}; saw {texts(root)[:20]}"
    return f"{len(whole)} of {len(hits)} above the keyboard at {top}"


def trust(key_, cat, after, label):
    """The switch counts at once, without Save, and is still so after a restart."""
    def row():
        settings(cat); to_top(); passed = False
        for _ in range(40):
            root = ui(); box = pane(root) or root; a = find(after, box); passed = passed or bool(a)
            n = [n for n in box.walk() if n.checkable and re.search(label, n.deep()) and not cut_off(n, box) and (not a or n.b[1] > a.b[1])]
            if passed and n:
                return n[0]
            if not swipe_up(root, 8):
                break
        raise AssertionError(f"no switch {label!r} after {after!r}; saw {texts()[:30]}")

    def f():
        db = lambda: sql(f"select trustSelfSignedCerts from server_configs where key='{key_}'"); a = db(); assert a in ("0", "1"), f"{key_} is not set up: {a!r}"
        want = str(1 - int(a)); n = row(); assert n.checked == (a == "1"), f"shows {n.checked}, stored {a}"
        sh("input tap %d %d" % n.c); time.sleep(2.5); b = db(); assert b == want, f"stored {b} after switching from {a}"
        stop(); launch(5); n = row(); assert n.checked == (want == "1"), f"after a restart it shows {n.checked}"
        sh("input tap %d %d" % n.c); time.sleep(2.5); assert db() == a, "could not switch it back"; return f"{a} -> {b} -> {a}"
    return f


def stepper_labels():
    """No plus or minus button that only says plus or minus."""
    good, bad = set(), []

    def look(where):
        root = ui()
        for n in root.walk():
            t = n.deep()
            if n.clickable and n.h > 0 and (re.fullmatch(r"[+−–-]", t) or re.fullmatch(r"(Increase|Decrease)\s*", t)):
                bad.append((where, t))
            good.update(re.findall(r"(?:Increase|Decrease) [^|]+", t))
        return root
    for cat in ("Appearance & Audio", "Dual-Screen", "External & XR", "System & Device", "Storage & Library"):
        settings(cat); to_top(); last = None
        for _ in range(12):
            root = look(cat)
            if texts(root) == last or not swipe_up(root, 4):
                break
            last = texts(root)
    close_all(); key("START", wait=2); look("Menu"); swipe_up(ui()); look("Menu"); close_all()
    assert not bad, f"unnamed: {bad}"; assert good, "no stepper found"
    return str(sorted(good))


def main():
    parts = os.environ.get("PARTS", "clients,play,search,trust,labels").split(",")
    if "search" in parts:
        bootstrap(("romm",)); check("proof.search-above-keyboard", above_keyboard)
    else:
        bootstrap(("romm",) + (("jellyfin", "seerr", "redump") if "trust" in parts else ()))
    if "play" in parts:
        check("proof.offline-play-time", offline_play_time)
    if "trust" in parts:
        for k, cat, after, label in (("romm", "RomM Server", "Enable RomM Server", "Trust Self-Signed Local"), ("redump_importer", "RomM Server", "Enable Redump", "Trust Self-Signed LAN"),
                                     ("jellyfin", "Jellyfin Media", "Enable Jellyfin Media", "Trust Self-Signed"), ("seerr", "Jellyfin Media", "Enable Seerr", "Trust Self-Signed")):
            check("proof.trust-without-save." + k, trust(k, cat, after, label))
    if "labels" in parts:
        check("proof.stepper-labels", stepper_labels)
    if "clients" in parts:
        check("setup.pc", setup_pc); check("clients.only-installed", only_installed); check("clients.all-seven", all_seven)
        for n, p in [("Auto", CLIENTS[0][1])] + CLIENTS:
            check("clients.launch." + n, launches(n, p))
        for n in NEEDS_ID:
            check("clients.no-app-id." + n, no_app_id(n))
        check("clients.uuid-is-enough", uuid_is_enough); check("clients.chosen-goes-away", chosen_goes_away)
        check("clients.shared-debug-build", shared_debug); check("clients.no-entry-point", no_entry_point); check("clients.none-installed", none_installed)
    check("text.placeholders", placeholders)


if __name__ == "__main__":
    main()
