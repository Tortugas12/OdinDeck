"""Cycle, lifecycle, random-input and environment stress."""
import random
from common import *

SEEDS = [int(s) for s in os.environ.get("SEEDS", "11,22,33").split(",")]
PARTS = os.environ.get("PARTS", "cycles,lifecycle,random").split(",")


def cycles(name, n, step, samples=5, settle=0):
    """Repeat step n times; memory after GC must level off rather than climb."""
    def f():
        before = pid(); step(0); m = [mem()]
        for i in range(1, n + 1):
            step(i)
            if i % max(1, n // samples) == 0:
                time.sleep(settle); m.append(mem()); assert m[-1], f"app died by cycle {i}"
        record("cycle_memory", name=name, cycles=n, samples=m); alive(before)
        pss = [x["pss"] for x in m]; tail = pss[len(pss) // 2:]
        climbing = all(b > a + 1024 for a, b in zip(tail, tail[1:])) and pss[-1] - pss[1] > 15_000
        note = f"PSS MB {[round(p / 1024) for p in pss]}; fds {[x['fds'] for x in m]}; threads {[x['threads'] for x in m]}"
        assert not climbing, "memory still climbing after GC: " + note
        return note
    check("stress." + name, f)


def tabs_step(i):
    sh("input gamepad keyevent KEYCODE_BUTTON_R1"); time.sleep(0.25)


def drawer_step(i):
    b = ("SELECT", "START", "THUMBL", "THUMBR")[i % 4]
    sh(f"input gamepad keyevent KEYCODE_BUTTON_{b}"); time.sleep(0.35); sh("input keyevent KEYCODE_BACK"); time.sleep(0.25)


def return_step(i):
    sh("am start -n com.retroarch.aarch64/audit.stub.StubActivity >/dev/null 2>&1 || am start -a android.settings.SETTINGS >/dev/null"); time.sleep(0.8)
    sh(f"am start -n {ACT} >/dev/null"); time.sleep(0.8)


def rotate():
    before = pid(); sh("settings put system accelerometer_rotation 0")
    for i in range(20):
        sh(f"settings put system user_rotation {i % 4}"); time.sleep(0.7)
    sh("settings put system user_rotation 0"); time.sleep(1); alive(before)


def kill_restore():
    for t in ("All Games", "Videos", "Downloads"):
        tab(t); a = set(texts()); key("HOME", wait=1); sh(f"am kill {PKG}"); time.sleep(1); launch(5)
        b = set(texts()); assert b, f"blank screen after process death on {t}"
        shot("restored-" + t); record("restore", tab=t, kept=round(len(a & b) / max(1, len(a)), 2))
    return "see restore metrics"


def dont_keep():
    sh("settings put global always_finish_activities 1")
    try:
        for t in ("All Games", "Videos"):
            tab(t); return_step(0); time.sleep(2); assert pid() and texts(), f"blank after return on {t}"
    finally:
        sh("settings put global always_finish_activities 0")


def low_memory():
    before = pid()
    for lv in ("RUNNING_MODERATE", "RUNNING_LOW", "RUNNING_CRITICAL"):
        sh(f"am send-trim-memory {PKG} {lv}"); time.sleep(1)
    key("DOWN", "RIGHT"); alive(before); assert texts()


def config_changes():
    before = pid(); bad = []
    for c, u in (("cmd uimode night yes", "cmd uimode night no"), ("settings put system font_scale 1.3", "settings put system font_scale 1.0"),
                 ("wm density 420", "wm density reset"), ("wm size 1600x900", "wm size reset")):
        sh(c); time.sleep(3); shot("config-" + c.replace(" ", "_"))
        if not texts():
            bad.append(c)
        sh(u); time.sleep(2)
    assert not bad, f"blank after {bad}"
    return "process kept" if pid() == before else "process restarted"


def clock():
    before = pid(); now = int(sh("date +%s"))
    sh("settings put global auto_time 0")
    try:
        for d in (400 * 86400, -400 * 86400):
            sh(f"date @{now + d}"); time.sleep(1); key("R1", "L1"); alive(before)
    finally:
        sh("settings put global auto_time 1"); sh(f"date @{int(time.time())}")


def disk_full():
    free = int(sh("df -k /data | tail -1").split()[3])
    sh(f"fallocate -l {(free - 60_000)}K /data/local/tmp/fill", timeout=300)
    try:
        stop(); launch(6); assert texts(), "blank with little storage"
        if find("^Storage Is Full$"):
            shot("disk-full"); return "says that storage is full instead of crashing"
        open_game(installed=False); start_download(6)
        shot("disk-full-download"); return f"screen says: {[t for t in texts() if re.search('space|storage|fail', t, re.I)][:4]}"
    finally:
        sh("rm -f /data/local/tmp/fill")


def permissions():
    ps = re.findall(r"(android\.permission\.\w+): granted=true, flags=\[ USER", sh(f"dumpsys package {PKG}"))
    for p in ps[:8] or ["android.permission.POST_NOTIFICATIONS"]:
        sh(f"pm revoke {PKG} {p}")
    sh(f"appops set {PKG} SYSTEM_ALERT_WINDOW deny"); sh(f"appops set {PKG} WRITE_SETTINGS deny")
    launch(5); assert texts(), "blank after revocation"
    key("START", wait=1.5); shot("quick-console-revoked"); key("BACK")
    return f"revoked {ps[:8]}"


def monkey(seed):
    def f():
        launch(3); n = int(os.environ.get("EVENTS", "20000"))
        o = sh(f"monkey -p {PKG} -s {seed} --throttle 25 --ignore-security-exceptions --pct-syskeys 0 --pct-anyevent 0 -v {n}", timeout=1500)
        (OUT / f"monkey-{seed}.txt").write_text(o[-20000:])
        done = re.search(r"Events injected: (\d+)", o); done = int(done.group(1)) if done else 0
        assert "CRASH" not in o and "NOT RESPONDING" not in o, f"monkey seed {seed} stopped at event {done}: " + o[max(0, o.find('// CRASH')):][:900]
        return f"{done} events"
    return f


def gamepad(seed):
    """Weighted controller mashing in batches, reproducible from the seed."""
    def f():
        rnd = random.Random(seed); launch(3); before = pid(); n = int(os.environ.get("PAD_EVENTS", "20000")); sent = 0
        ks = ["DPAD_UP", "DPAD_DOWN", "DPAD_LEFT", "DPAD_RIGHT"] * 6 + ["BUTTON_A"] * 5 + ["BUTTON_B"] * 4 + [
            "BUTTON_X", "BUTTON_Y", "BUTTON_L1", "BUTTON_R1", "BUTTON_L2", "BUTTON_R2", "BUTTON_THUMBL", "BUTTON_THUMBR", "BUTTON_START", "BUTTON_SELECT"]
        log = open(OUT / f"gamepad-{seed}.txt", "w"); restarts = 0; dumped = False
        while sent < n:
            batch = rnd.choices(ks, k=100); log.write(" ".join(batch) + "\n"); log.flush()
            sh("input gamepad keyevent " + " ".join("KEYCODE_" + k for k in batch), timeout=120); sent += 100
            if PKG not in sh("dumpsys activity activities | grep -m1 topResumedActivity"):
                sh(f"am start -n {ACT} >/dev/null"); time.sleep(0.5)
            if sent % 1000 == 0 and not dumped:
                mb = int((re.findall(r"Java Heap:\s+(\d+)", sh(f"dumpsys meminfo {PKG}")) or [0])[0]) / 1024
                if mb > 110:  # normally below 60: name what holds the memory while the app is still alive
                    import memory
                    dumped = True; record("heap_climbs", seed=seed, events=sent, mb=round(mb)); memory.analyse(f"s{seed}")
            if pid() != before:
                bad = health(); restarts += 1; before = pid() or (launch(3) and pid())
                if bad:
                    raise AssertionError(f"seed {seed} crashed after {sent} events: {bad[0][:1200]}")
        shot(f"gamepad-{seed}-end"); return f"{sent} events, {restarts} process restarts"
    return f


PICKERS = [("Storage & Library", "Select ROM Folder"), ("Storage & Library", "Select BIOS Folder"), ("Storage & Library", "Select Themes Folder"),
           ("System & Device", "Export Settings"), ("System & Device", "Import Settings"), ("Jellyfin Media", "(Pick|Change) Folder")]


def on_top():
    return sh("dumpsys activity activities | grep -m1 topResumedActivity")


def picker_stress(cat, label, turns):
    """Mash A and tap a picker button, from the live Settings panel, then come back at different moments. One picker at a time, no freeze."""
    def f():
        def place():
            settings(cat); to_top()
            for _ in range(14):
                root = ui(); n = find(f"^{label}$", root)
                if n and not cut_off(clickable_for(root, n), pane(root)):
                    return clickable_for(root, n).c
                if not swipe_up(root, 6):
                    break
            raise AssertionError(f"no button {label!r}; saw {texts()[:30]}")

        launch(2); at = place(); before = pid(); health(); adb("logcat", "-b", "main", "-c"); most, froze, slow, seen, placed, theirs = 0, [], [], 0, 0, 0
        for i in range(turns):
            t0 = time.monotonic()
            if i % 5 == 4:  # open and close another panel first, so that a surface is going away while the picker comes up
                close_all(); key("START", wait=.2); key("BACK", wait=.3); at = place(); t0 = time.monotonic()
            burst = f"input tap {at[0]} {at[1]}"
            sh(" & ".join([burst] * 3) + "; wait; input gamepad keyevent " + " ".join(["KEYCODE_BUTTON_A"] * (i % 4 + 1))); time.sleep((.05, .3, .9, 1.6)[i % 4])
            stack = set(re.findall(r"ActivityRecord\{(\w+) \S+ \S*documentsui/", sh("dumpsys activity activities"))); most = max(most, len(stack)); seen += bool(stack)
            for n in range(12):
                if PKG in on_top():
                    break
                sh("input keyevent KEYCODE_BACK"); time.sleep(.35)
            else:
                if "Process: com.google.android.documentsui" in sh("logcat -d -b crash -t 400") and PKG not in on_top():
                    theirs += 1; sh(f"logcat -b crash -c; am start -n {ACT} >/dev/null"); time.sleep(3)  # Android closes the caller too when its own picker crashes
                    assert theirs <= 2, "Android's picker keeps crashing"; at = place(); continue
                shot(f"picker-stuck-{i}"); raise AssertionError(f"turn {i + 1}: cannot get back from {on_top()}")
            took = time.monotonic() - t0
            if took > 12:
                slow.append((i + 1, round(took, 1)))
            if "ANR" in health():
                froze.append(i + 1); (OUT / f"picker-freeze-{i}.txt").write_text(sh("logcat -d -t 600")[-60000:])
            assert pid() == before, f"the app went away at turn {i + 1}; {health()[:1]}"
            time.sleep(.6)
            if i % 5 != 3:
                root = ui(); n = find(f"^{label}$", root)  # Back can also have closed the panel, or a stray tap opened something
                if not n or clickable_for(root, n).c != tuple(at):
                    at = place(); placed += 1
        log = adb("logcat", "-d", "-s", "OdinDeckPicker"); (OUT / f"picker-{label[:12]}.txt".replace(" ", "_").replace("|", "_")).write_text(log)
        count = {e: len(re.findall(rf"event={e} ", log)) for e in ("launch", "result", "debounced", "blocked_not_resumed", "aborted_before_launch", "launch_failed", "resume_reset")}
        note = f"{turns} turns, picker seen {seen} times, most at once {most}, repositioned {placed}; {count}; slow {slow}; Android's picker crashed {theirs} times"
        assert not froze, f"froze at turns {froze}; {note}"; assert most <= 1, "pickers stacked up: " + note
        assert count["launch"] >= turns * .7, "the picker did not open often enough to prove anything: " + note
        assert count["launch"] <= turns * 1.5, "one press opened several pickers: " + note
        assert not count["launch_failed"], note; assert not slow, "Android did not come back in time: " + note
        # After all that the button must still work.
        at = place(); sh("input tap %d %d" % at); time.sleep(4); assert PKG not in on_top(), "the button no longer opens a picker: " + note
        key("BACK", "BACK", wait=1); launch(2); return note
    return f


def popups(turns):
    """Open a pop-up and close it again before its window has settled. The app must not stand still."""
    def f():
        launch(3); before = pid(); health(); adb("logcat", "-c"); log = ""; opened = 0
        k = lambda *n: "input gamepad keyevent " + " ".join("KEYCODE_" + x for x in n)
        closers = [("BUTTON_B",), ("DPAD_DOWN", "BUTTON_A"), ("DPAD_RIGHT", "BUTTON_B"), ("DPAD_DOWN", "DPAD_DOWN", "BUTTON_A")]
        for i in range(turns):
            if i % 20 == 0:
                log += adb("logcat", "-d"); adb("logcat", "-c"); close_all(); key("L3", wait=2)
                sh(k("BUTTON_X")); time.sleep(1.5); opened += bool(find("^(Pin to Home|Unpin from Home)$")); sh(k("BUTTON_B")); time.sleep(.6)
            sh(f"{k('BUTTON_X')}; sleep {(0, .05, .1, .15, .2, .3, .4)[i % 7]}; {k(*closers[i % 4])}"); time.sleep(.45)
            assert pid() == before, f"the app went away at turn {i + 1}; {health()[:1]}"
        log += adb("logcat", "-d"); close_all(); bad = health()
        stalls = re.findall(r"dequeueBuffer failed, error = -110", log); late = [int(n) for n in re.findall(r"Skipped (\d+) frames", log)]
        note = f"{turns} turns, pop-up seen at {opened} of {-(-turns // 20)} checks, {len(stalls)} stalls of 4 s, worst skip {max(late or [0])} frames"
        assert opened >= turns // 40, "the pop-up did not open often enough to prove anything: " + note
        assert not stalls and not bad, note + f"; {bad[:1]}"
        return note
    return f


def popups_early(turns):
    """Close a pop-up, or what lies below it, with keys that arrive before the pop-up's window has the focus."""
    def f():
        launch(3); before = pid(); health(); adb("logcat", "-c"); log = ""; opened = 0
        k = lambda *n: "input gamepad keyevent " + " ".join("KEYCODE_" + x for x in n)
        rows = [("BUTTON_X", "BUTTON_B"), ("BUTTON_X", "BUTTON_B", "BUTTON_B"), ("BUTTON_X", "DPAD_DOWN", "BUTTON_B"), ("BUTTON_X", "BUTTON_A", "BUTTON_B", "BUTTON_B")]
        for i in range(turns):
            if i % 25 == 0:
                log += adb("logcat", "-d"); adb("logcat", "-c"); close_all(); key("L3", wait=2); sh(k("BUTTON_X")); time.sleep(1.5)
                opened += bool(find("^(Pin to Home|Unpin from Home)$")); sh(k("BUTTON_B")); time.sleep(.6); sh(k("BUTTON_B")); time.sleep(.6)
            sh(f"{k('BUTTON_THUMBL')}; sleep .9; {k(*rows[i % 4])}; sleep .5; input keyevent KEYCODE_BACK; sleep .3; input keyevent KEYCODE_BACK; sleep .3")
            if PKG not in on_top():
                sh(f"am start -n {ACT} >/dev/null"); time.sleep(1)
            assert pid() == before, f"the app went away at turn {i + 1}; {health()[:1]}"
        log += adb("logcat", "-d"); close_all(); bad = health(); stalls = len(re.findall(r"dequeueBuffer failed, error = -110", log))
        note = f"{turns} turns, pop-up seen at {opened} of {-(-turns // 25)} checks, {stalls} stalls of 4 s"
        assert opened, "the pop-up never opened: " + note; assert not stalls and not bad, note + f"; {bad[:1]}"; return note
    return f


def main():
    bootstrap()
    if "popups" in PARTS:
        check("stress.popups-early", popups_early(int(os.environ.get("EARLY_TURNS", "400"))))
        check("stress.popups", popups(int(os.environ.get("POPUP_TURNS", "600"))))
    if "cycles" in PARTS:
        cycles("tab-cycles", 700, tabs_step, samples=10, settle=8); close_all()  # the picture and page caches need a few hundred to fill
        cycles("drawer-cycles", 200, drawer_step); close_all()
        cycles("launch-return", 50, return_step)
    if "picker" in PARTS:
        for cat, label in PICKERS:
            check("stress.picker." + label.strip("(").split("|")[0], picker_stress(cat, label, int(os.environ.get("PICKER_TURNS", "40"))))
    if "lifecycle" in PARTS:
        for n, f in (("rotation", rotate), ("process-death", kill_restore), ("dont-keep-activities", dont_keep), ("low-memory", low_memory),
                     ("config-changes", config_changes), ("clock-change", clock), ("disk-full", disk_full), ("disk-full-again", disk_full), ("permissions-revoked", permissions)):
            check("stress." + n, f)
            if not pid():
                launch(5)
    if "random" in PARTS:
        for s in SEEDS:
            check(f"stress.gamepad.{s}", gamepad(s)); check(f"stress.monkey.{s}", monkey(s))


if __name__ == "__main__":
    main()
