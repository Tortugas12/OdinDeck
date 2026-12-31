"""Shared setup and measurement helpers for the non-core suites."""
import statistics
from core import *


def bootstrap(services=("romm", "jellyfin")):
    """Skip onboarding and connect mock services. Raises if the app cannot be set up."""
    sh("settings put secure immersive_mode_confirmations confirmed")
    stop(); launch(8)
    if find("Skip Setup"):
        tap("Skip Setup", wait=2)
    short, real = short_screen()
    if short:
        zoom(240)
    for s in services:
        check("setup." + s, globals()[s])
    if short:
        zoom(real)
    close_all(); time.sleep(6)


def mem():
    """Post-GC memory: PSS in KB, plus threads, open files, views and activities."""
    p = pid()
    if not p:
        return None
    sh(f"kill -10 {p}"); time.sleep(2)  # SIGUSR1 asks ART for a GC (needs adb root)
    o = sh(f"dumpsys meminfo {PKG}")
    g = lambda pat: int((re.findall(pat, o) or [0])[0])
    return {"pss": g(r"TOTAL PSS:\s+(\d+)"), "java": g(r"Java Heap:\s+(\d+)"), "native": g(r"Native Heap:\s+(\d+)"),
            "graphics": g(r"Graphics:\s+(\d+)"), "views": g(r"Views:\s+(\d+)"), "activities": g(r"Activities:\s+(\d+)"),
            "threads": int(sh(f"ls /proc/{p}/task | wc -l").strip() or 0), "fds": int(sh(f"ls /proc/{p}/fd | wc -l").strip() or 0), "pid": p}


def cpu_ticks():
    f = sh(f"cat /proc/{pid()}/stat").rsplit(")", 1)[-1].split()
    return int(f[11]) + int(f[12])


def record(metric, **kw):
    with open(OUT / "metrics.jsonl", "a") as f:
        f.write(json.dumps({"metric": metric, "profile": os.environ.get("PROFILE", ""), **kw}) + "\n")


def summary(v):
    v = sorted(v)
    return {"n": len(v), "median": statistics.median(v), "p90": v[min(len(v) - 1, int(len(v) * .9))], "min": v[0], "max": v[-1]}


def alive(before):
    now = pid()
    assert now, "app process is gone"
    assert now == before, f"app process restarted ({before} -> {now})"
