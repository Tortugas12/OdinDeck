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


def picker_stress():
    """Targeted SAF folder-picker stress check over live Settings panels with rapid A/B/D-pad mashing."""
    cycles_n = int(os.environ.get("PICKER_CYCLES", "100"))
    launch(3)
    before = pid()
    picker_labels = [
        "Pick ROM Folder",
        "Change ROM Folder",
        "Pick BIOS Folder",
        "Change BIOS Folder",
        "Pick Themes Folder",
        "Change Themes Folder",
        "Pick Folder",
        "Change Folder",
    ]
    opened = 0
    for i in range(cycles_n):
        t0 = time.monotonic()
        # Open Settings / toggle overlays to exercise surface attach/detach races
        if i % 5 == 0:
            sh("input gamepad keyevent KEYCODE_BUTTON_START")
            time.sleep(0.15)
            sh("input keyevent KEYCODE_BACK")
            time.sleep(0.15)
        # Try tapping any visible picker trigger and rapidly mash A/B/D-pad
        for lbl in picker_labels:
            node = find(f"^{re.escape(lbl)}$")
            if node:
                tap_node(node)
                opened += 1
                break
        sh("input gamepad keyevent KEYCODE_BUTTON_A KEYCODE_BUTTON_A KEYCODE_DPAD_DOWN KEYCODE_BUTTON_B")
        time.sleep(0.35)
        # Ensure we return to OdinDeck cleanly
        if PKG not in sh("dumpsys activity activities | grep -m1 topResumedActivity"):
            sh("input keyevent KEYCODE_BACK")
            time.sleep(0.25)
            if PKG not in sh("dumpsys activity activities | grep -m1 topResumedActivity"):
                sh(f"am start -n {ACT} >/dev/null")
                time.sleep(0.4)
        elapsed = time.monotonic() - t0
        if elapsed > 5.0:
            (OUT / f"picker-hang-{i}-logcat.txt").write_text(
                sh("logcat -d -t 400 OdinDeckPicker:I AndroidRuntime:E *:W")[-40000:]
            )
            (OUT / f"picker-hang-{i}-sf.txt").write_text(sh("dumpsys SurfaceFlinger --latency")[-20000:])
            (OUT / f"picker-hang-{i}-traces.txt").write_text(sh("ls -lt /data/anr 2>/dev/null || true"))
            raise AssertionError(f"picker_stress hung {elapsed:.1f}s at cycle {i}")
        alive(before)
    shot("picker-stress-end")
    return f"{cycles_n} cycles ({opened} picker triggers), process alive"


def main():
    bootstrap()
    if "cycles" in PARTS:
        cycles("tab-cycles", 200, tabs_step, settle=8); close_all()
        cycles("drawer-cycles", 200, drawer_step); close_all()
        cycles("launch-return", 50, return_step)
    if "picker" in PARTS:
        check("stress.picker-freeze-repro", picker_stress)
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
