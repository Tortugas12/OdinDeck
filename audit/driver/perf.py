"""Performance on the R8 release build. Rendering is in software here, so frame numbers only compare screens."""
from common import *

N = 10


def cold(label):
    v = []
    for _ in range(N):
        stop(); sh("sync; echo 3 > /proc/sys/vm/drop_caches"); time.sleep(1)
        m = re.search(r"TotalTime: (\d+)", sh(f"am start -W -n {ACT}")); assert m, "no launch time"
        v.append(int(m.group(1))); time.sleep(2)
    s = summary(v); record("cold_start_ms", label=label, runs=v, **s); return s


def warm(label):
    v = []
    for _ in range(N):
        key("HOME", wait=1.5)
        m = re.search(r"TotalTime: (\d+)", sh(f"am start -W -n {ACT}"))
        m and int(m.group(1)) and v.append(int(m.group(1))); time.sleep(1)
    s = summary(v); record("warm_start_ms", label=label, runs=v, **s); return s


def frames(name, act):
    sh(f"dumpsys gfxinfo {PKG} reset"); act(); o = sh(f"dumpsys gfxinfo {PKG}")
    g = lambda p: (re.findall(p, o) or ["0"])[0]
    d = dict(frames=int(g(r"Total frames rendered: (\d+)")), janky=g(r"Janky frames: (\d+)"), p50=g(r"50th percentile: (\d+)"),
             p90=g(r"90th percentile: (\d+)"), p99=g(r"99th percentile: (\d+)"), slow_ui=g(r"Number Slow UI thread: (\d+)"),
             missed_vsync=g(r"Number Missed Vsync: (\d+)"))
    record("frames", screen=name, **d); return d


def idle(name):
    time.sleep(6)
    hz = 100; t0 = cpu_ticks(); w = time.time()
    d = frames(name + " idle 20s", lambda: time.sleep(20))
    cpu = (cpu_ticks() - t0) / hz / (time.time() - w) * 100
    record("idle", screen=name, frames=d["frames"], cpu_pct=round(cpu, 1))
    return f"{d['frames']} frames, {cpu:.1f}% CPU of one core while idle"


def scroll():
    for _ in range(6):
        sh("input swipe 960 850 960 250 200")
    for _ in range(6):
        sh("input swipe 960 250 960 850 200")


def dpad():
    for _ in range(3):
        sh("input gamepad keyevent " + " ".join(["KEYCODE_DPAD_DOWN"] * 12))
        sh("input gamepad keyevent " + " ".join(["KEYCODE_DPAD_RIGHT"] * 6))


def trace(name, act):
    cfg = "sched freq idle am wm gfx view binder_driver dalvik res"
    subprocess.Popen(["adb", "shell", f"perfetto -o /data/misc/perfetto-traces/{name} -t 20s -b 48mb --app {PKG} {cfg}"])
    time.sleep(2); act(); time.sleep(20)
    adb("pull", f"/data/misc/perfetto-traces/{name}", str(OUT / f"{name}.perfetto"), timeout=120)


def idle_after(t):
    """How long a screen keeps drawing after controller use, and what is focused meanwhile."""
    def f():
        tab(t); out = [idle(t + " untouched")]; dpad(); out += [idle(f"{t} after dpad, window {i}") for i in range(2)]
        scroll(); out += [idle(f"{t} after touch, window {i}") for i in range(2)]; scroll(); dpad(); out += [idle(f"{t} after touch+dpad, window {i}") for i in range(6)]
        trace("after-dpad-" + t, lambda: time.sleep(4)); fo = focus(); shot("after-dpad-" + t)
        return f"{[int(o.split()[0]) for o in out]} frames per 20s: untouched, 2 after dpad, 2 after touch, 6 after touch+dpad; focus {fo.deep()[:60] if fo else 'none'}"
    return f


def idle_cause():
    """Is Home still drawing after a minute, with animations off, and is anything visibly changing?"""
    tab("Home"); time.sleep(60); out = [idle("Home after 60s")]
    a, b = (adb("exec-out", "screencap", "-p", binary=True), time.sleep(2) or adb("exec-out", "screencap", "-p", binary=True))
    out.append("screen identical 2s apart" if a == b else "screen changed within 2s")
    sh("settings put global animator_duration_scale 0"); tab("All Games"); tab("Home"); out.append("animations off: " + idle("Home, animations off"))
    sh("settings put global animator_duration_scale 1"); trace("home-idle", lambda: time.sleep(5))
    return "; ".join(out)


def sync_time():
    """Time from connecting to the last library page being fetched."""
    log = [e for e in mock_log() if e["path"].startswith("/api/roms")]
    assert log, "no library requests"
    return f"{len(log)} library requests"


def main():
    size = int(os.environ.get("SIZE", "50"))
    sh("settings put secure immersive_mode_confirmations confirmed")
    launch(8)
    if find("Skip Setup"):
        tap("Skip Setup", wait=2)
    record("memory", label="empty library", **(mem() or {}))
    check("perf.cold-start.empty", cold, "empty")
    check("perf.warm-start.empty", warm, "empty")
    launch(4)
    check("setup.romm", romm); time.sleep(20 + size // 100)
    check("perf.library-sync", sync_time)
    check("setup.jellyfin", jellyfin); check("setup.seerr", seerr); close_all()
    record("memory", label=f"{size} games", **(mem() or {}))
    check(f"perf.cold-start.{size}", cold, f"{size} games")
    check(f"perf.warm-start.{size}", warm, f"{size} games")
    launch(6)
    for t in TABS:
        def f():
            tab(t); d = frames(t + " touch scroll", scroll); e = frames(t + " dpad", dpad); return f"touch {d} / dpad {e}"
        check("perf.frames." + t, f)
        check("perf.idle." + t, lambda: (tab(t), idle(t))[1])
    check("perf.idle-cause", idle_cause)
    for t in ("Home", "Systems"):
        check("perf.idle-after-dpad." + t, idle_after(t))
    check("perf.trace.start", lambda: trace("cold-start", lambda: (stop(), launch(6))))
    check("perf.trace.scroll", lambda: trace("all-games-scroll", lambda: (tab("All Games"), scroll())))
    sh(f"dumpsys batterystats --charged {PKG} > /sdcard/bs.txt"); adb("pull", "/sdcard/bs.txt", str(OUT / "batterystats.txt"))
    json.dump(mock_log(), open(OUT / "mock-log.json", "w"))


if __name__ == "__main__":
    main()
