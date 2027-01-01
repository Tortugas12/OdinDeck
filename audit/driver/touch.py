"""Touch-only pass, plus font scale, right-to-left, themes and rotation. Used for phone and tablet profiles."""
from common import *


def tap_tab(name):
    launch(2)
    for _ in range(4):
        if find("Close (Settings|Menu|App Drawer)"):
            sh("input keyevent KEYCODE_BACK"); time.sleep(0.6)
    W, _ = map(int, re.findall(r"(\d+)x(\d+)", sh("wm size"))[-1])
    for i in range(24):  # with large text only two tabs fit beside each other, and one long swipe can pass both
        if [n for n in nodes() if n.text == name and dp(n.b[3]) < 100]:
            break
        half = W * (7, 5, 4)[i % 3] // 40; a, b = W // 2 - half, W // 2 + half; sh(f"input swipe {a} 120 {b} 120 250"); time.sleep(1)
    tap(f"^{name}$", wait=2)


def tab_touch(name, tag):
    def f():
        try:
            tap_tab(name)
        except AssertionError:
            W, _ = map(int, re.findall(r"(\d+)x(\d+)", sh("wm size"))[-1]); sh(f"input swipe {W * 3 // 4} 120 {W // 5} 120 250"); tap(f"^{name}$", wait=2)
        r = ui(); i = ui_audit(f"{tag}-{name}", r); shot(f"{tag}-{name}")
        return f"{len([x for x in i if x[0] == 'small-target'])} small targets, {len([x for x in i if x[0] == 'unlabelled'])} unlabelled"
    return f


def pull_refresh():
    tap_tab("Videos"); time.sleep(2); mock(clear_log=True); W, H = map(int, re.findall(r"(\d+)x(\d+)", sh("wm size"))[-1])
    if H > W and "land" in os.environ.get("PROFILE", ""):
        W, H = H, W
    sh(f"input swipe {W // 2} {H // 3} {W // 2} {H * 5 // 6} 500"); time.sleep(4)
    n = len(mock_log()); assert n, "pull to refresh made no request"; return f"{n} requests"


def drawer_swipe():
    out = []
    for label, pat, dx in (("Settings", "Close Settings", -1), ("Apps", "Close App Drawer", 1), ("Menu", "Close Menu", 1)):
        tap(f"^{label}$", wait=1.5); r = ui(); assert find(pat, r), f"{label} did not open"
        shot("touch-drawer-" + label); ui_audit("touch-drawer-" + label, r)
        out.append(label); tap(pat, wait=1); assert not find(pat), f"{label} close button did nothing"
    return "opened and closed by touch: " + ", ".join(out)


def sweep(tag):
    for t in TABS:
        check(f"{tag}.tab.{t}", tab_touch(t, tag))


def big_text():
    """At 200% text, Home and Downloads must still show every number and button in full."""
    tap_tab("Home"); r = ui(); shot("big-text-home"); low = []
    swipe_up(r); more = ui(); shot("big-text-home-2")  # what does not fit must be readable after a scroll
    for label in ("^Details$", "^Stats$", "^Sync$", "^Total Playtime$", "^Installed$", "^Total Library$", "^Favorites$"):
        n = max((k for k in (find(label, r), find(label, more)) if k), key=lambda k: k.h, default=None)
        if not n or dp(n.h) < 20:
            low.append(label)
    assert not low, f"missing or squashed: {low}"
    dock = [find(f"^{x}$", r) for x in ("Settings", "Apps", "Menu", "Audio")]; assert all(dock), "the dock lost a button"
    tap_tab("Downloads"); r = ui(); shot("big-text-downloads"); W = max(n.b[2] for n in r.walk())
    assert all((n := find(x, r)) and n.b[2] < W - 8 for x in ("^Peak$", "^Free Storage$")), "a number runs off the screen"


def main():
    bootstrap(); sweep("touch")
    check("touch.pull-refresh", pull_refresh); check("touch.drawers", drawer_swipe); check("touch.search", search)
    check("touch.media-detail", media_open)
    for s in ("1.3", "2.0"):
        sh(f"settings put system font_scale {s}"); stop(); launch(5); sweep(f"font{s}")
        if s == "2.0":
            check("fix11.big-text", big_text)
    sh("settings put system font_scale 1.0")
    sh("settings put global debug.force_rtl 1; setprop debug.force_rtl 1; settings put global force_rtl_layout_all_locales 1")
    stop(); launch(5); sweep("rtl"); sh("settings put global debug.force_rtl 0; setprop debug.force_rtl 0"); stop(); launch(5)
    if "phone" in os.environ.get("PROFILE", ""):
        sh("settings put system accelerometer_rotation 0; settings put system user_rotation 1"); time.sleep(3); sweep("rotated")


if __name__ == "__main__":
    main()
