"""Second screens: companion, external monitor/TV, simulated XR and side-by-side."""
from common import *

LAYOUTS = {"companion": "1240x1080/320", "monitor": "1920x1080/240", "xr2d": "1920x1200/240", "sbs1080": "3840x1080/240", "sbs1200": "3840x1200/240",
           "thor3": "1240x1080/320;1920x1080/240"}


def overlay(spec, kind=None):
    sh(f"setprop debug.odindeck.xr_sim_kind '{kind or ''}'")
    sh(f"settings put global overlay_display_devices '{spec or 'null'}'"); time.sleep(4)


def displays():
    return re.findall(r"Display (\d+) \(HWC|uniqueId \"(overlay:\d+)\"", sh("dumpsys display"))


def ids():
    return sorted({int(x) for x in re.findall(r"mDisplayId=(\d+)", sh("dumpsys display"))} - {0})


def shots(name):
    shot(name + "-main")
    # SurfaceFlinger ids differ from logical ids; overlay windows are drawn on display 0, so also capture that.
    for d in re.findall(r"Display (\d+)", sh("dumpsys SurfaceFlinger --display-id")):
        (OUT / "shots" / f"{name}-sf{d}.png").write_bytes(adb("exec-out", "screencap", "-d", d, "-p", binary=True))


def scenario(name, kind=None):
    def f():
        before = pid(); overlay(LAYOUTS[name], kind); shots(f"disp-{name}-{kind}")
        i = ids(); assert i, "overlay display was not created"
        resumed = sh("dumpsys activity activities | grep -E 'Display #|ResumedActivity'")
        for t in ("All Games", "Systems", "Videos"):
            sh("input keyevent KEYCODE_BUTTON_R1"); time.sleep(1.5); shots(f"disp-{name}-{kind}-{t}")
        key("START", wait=1.5); shots(f"disp-{name}-{kind}-console"); t = texts(); key("BACK")
        alive(before); own = [l.strip()[:120] for l in resumed.splitlines() if PKG in l or "Display #" in l]
        return f"displays {i}; {own}; console: {[x for x in t if re.search('display|xr|sbs|screen|companion', x, re.I)][:12]}"
    return f


def hotplug():
    before = pid(); m = [mem()]
    for i in range(50):
        sh("setprop debug.odindeck.xr_sim_kind " + ("viture", "monitor", "tv", "xr")[i % 4])
        sh(f"settings put global overlay_display_devices '{list(LAYOUTS.values())[i % 6]}'"); time.sleep(1.2)
        sh("settings put global overlay_display_devices null"); time.sleep(0.8)
        if i % 10 == 9:
            m.append(mem()); alive(before)
    record("cycle_memory", name="hotplug", cycles=50, samples=m); shot("after-hotplug"); assert texts(), "blank after hotplug"
    return f"PSS MB {[round(x['pss'] / 1024) for x in m]}; activities {[x['activities'] for x in m]}"


def sbs_switch():
    before = pid()
    for i in range(10):
        overlay(LAYOUTS["xr2d"], "viture"); overlay(LAYOUTS["sbs1200" if i % 2 else "sbs1080"], "viture")
    shots("sbs-after-switching"); alive(before)


def main():
    bootstrap()
    for n, k in (("companion", None), ("thor3", "monitor"), ("monitor", "monitor"), ("monitor", "tv"), ("xr2d", "viture"), ("sbs1080", "viture"),
                 ("sbs1200", "viture"), ("xr2d", "xr"), ("sbs1080", "xr")):
        check(f"display.{n}.{k or 'none'}", scenario(n, k)); overlay(None)
    check("display.sbs-switching", sbs_switch); overlay(None)
    check("display.hotplug-50", hotplug); overlay(None)
    check("settings.Dual-Screen", settings_page("Dual-Screen")); check("settings.External & XR", settings_page("External & XR"))


if __name__ == "__main__":
    main()
