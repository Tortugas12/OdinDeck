"""Two hours of ordinary use on the release build, sampling memory, threads, files and CPU."""
from common import *


def soak():
    before = pid(); end = time.time() + int(os.environ.get("SOAK", "7200")); m = []; i = 0; nxt = 0
    while time.time() < end:
        if time.time() >= nxt:
            t0, w = cpu_ticks(), time.time(); time.sleep(20)
            m.append({**mem(), "idle_cpu": round((cpu_ticks() - t0) / (time.time() - w), 1), "min": round((w - end) / 60 + 120), "round": i})
            record("soak", **m[-1]); nxt = time.time() + 600
        i += 1
        key("R1", wait=0.5); sh("input gamepad keyevent " + " ".join(["KEYCODE_DPAD_DOWN"] * 4 + ["KEYCODE_DPAD_RIGHT"] * 3 + ["KEYCODE_DPAD_UP"] * 4))
        if i % 5 == 0:
            key(("SELECT", "START", "L3", "R3")[i // 5 % 4], wait=1); key("BACK", wait=0.5)
        if i % 12 == 0:
            sh("am start -a android.settings.SETTINGS >/dev/null"); time.sleep(3); sh(f"am start -n {ACT} >/dev/null"); time.sleep(2)
        if i % 40 == 0:
            sh("input keyevent KEYCODE_SLEEP"); time.sleep(15); sh("input keyevent KEYCODE_WAKEUP"); time.sleep(2)
        assert pid() == before, f"process changed in round {i}: {health()[:1]}"
    pss = [round(x["pss"] / 1024) for x in m]; half = pss[len(pss) // 2:]
    note = f"{i} rounds; PSS MB {pss}; threads {[x['threads'] for x in m]}; fds {[x['fds'] for x in m]}; idle CPU% {[x['idle_cpu'] for x in m]}"
    assert not (len(half) > 3 and all(b > a + 1 for a, b in zip(half, half[1:]))), "memory still climbing in the second hour: " + note
    return note


if __name__ == "__main__":
    bootstrap(); mock(rules=[{"match": "/content/", "status": 404}]); check("soak.two-hours", soak)
