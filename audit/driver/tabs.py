"""Changing tabs with the gamepad while already moving on: a shoulder button, then the D-pad before the slide is over.

A highlight that stays behind on the old tab used to pull the screen back to it. The other suites wait a second after each press and never saw it."""
from common import *

DELAYS = (50, 150, 250, 350, 500, 800)  # ms between the shoulder button and the D-pad


def header(root):
    """The tab names in the header from left to right. The open tab is always the middle one."""
    return [n.text for n in sorted((n for n in root.walk() if n.text in TABS and n.w > 0 and dp(n.b[3]) < 66), key=lambda n: n.b[0])]


def active(root):
    h = header(root); assert len(h) in (3, 5, 7), f"cannot read the header: {h}"
    return h[len(h) // 2]


def press(*names, delay):
    out = sh(f"input gamepad keyevent --delay {delay} " + " ".join("KEYCODE_" + KEYS[n] for n in names))
    assert not out.strip(), f"input refused: {out.strip()[:200]}"


def highlight(root):
    """What has the highlight, if it can be seen: below the header and inside the screen."""
    f = focus(root); wide = max(n.b[2] for n in root.walk())
    return f if f and f.w > 0 and f.h > 0 and dp(f.b[1]) > 40 and 0 <= f.c[0] <= wide else None


def begin():
    close_all(); key("MODE", wait=1.5); key("DOWN", "RIGHT", wait=0.6); at = active(ui()); assert at == "Home", f"at {at}"
    return at


def moves_on(bumper, way):
    """One full round of the tabs per delay."""
    def f():
        at, step, back, lost, n = begin(), 1 if bumper == "R1" else -1, [], [], 0
        for d in DELAYS:
            for _ in TABS:
                want = ring[(ring.index(at) + step) % len(ring)]; press(bumper, way, delay=d); time.sleep(1.2); root = ui(); now = active(root); n += 1
                if now != want:
                    back.append(f"{at} to {want} after {d} ms: ended on {now}")
                    if len(back) <= 3:
                        shot(f"back-{bumper}-{way}-{d}-{want}")
                elif not highlight(root) and not find("^No Active Downloads$", root):  # that page has nothing to select
                    lost.append(f"{want} after {d} ms")
                    if len(lost) <= 3:
                        shot(f"lost-{bumper}-{way}-{d}-{want}")
                at = now
        assert not back and not lost, f"{len(back)} of {n} ended on the wrong tab: {back[:8]}; {len(lost)} without a highlight: {lost[:8]}"
        return f"{n} changes, all stayed and showed a highlight"
    return f


def quick_double(bumper):
    """Two presses during one slide go two tabs on."""
    def f():
        at, step, bad = begin(), 2 if bumper == "R1" else -2, []
        for d in DELAYS:
            for _ in range(3):
                want = ring[(ring.index(at) + step) % len(ring)]; press(bumper, bumper, delay=d); time.sleep(1.4); now = active(ui())
                if now != want:
                    bad.append(f"{at} to {want} with {d} ms: ended on {now}")
                at = now
        assert not bad, f"{len(bad)} of {len(DELAYS) * 3} wrong: {bad[:8]}"
        return f"{len(DELAYS) * 3} double presses"
    return f


def confirm_early():
    """A pressed during the slide must not open what the old tab had highlighted."""
    at = begin()
    for d in (50, 100, 150):
        for _ in range(4):
            want = ring[(ring.index(at) + 1) % len(ring)]; press("R1", "A", delay=d); time.sleep(1.5); root = ui()
            assert len(header(root)) in (3, 5, 7) and active(root) == want and not find("^Close ", root), f"{at} to {want} after {d} ms: {texts(root)[:15]}"
            at = want; key("DOWN", wait=0.5)


def touch():
    """Swiping and tapping a tab still work, also with the D-pad right after."""
    at = begin(); root = ui(); right, bottom = max(n.b[2] for n in root.walk()), max(n.b[3] for n in root.walk()); y = int(bottom * 0.93)
    for step, a, b in ((1, 0.8, 0.2),) * 3 + ((-1, 0.2, 0.8),) * 3:
        want = ring[(ring.index(at) + step) % len(ring)]
        sh(f"input swipe {int(right * a)} {y} {int(right * b)} {y} 180; input gamepad keyevent KEYCODE_DPAD_RIGHT"); time.sleep(1.5); now = active(ui())
        assert now == want, f"swipe from {at} to {want} ended on {now}"; at = now
    for t in ("All Games", "Systems", "All Games", "Home"):
        n = next(n for n in ui().walk() if n.text == t and dp(n.b[3]) < 66); sh("input tap %d %d; input gamepad keyevent KEYCODE_DPAD_DOWN" % n.c); time.sleep(1.5); now = active(ui())
        assert now == t, f"tapped {t}, ended on {now}"


def sub_tabs():
    """The row of sub-tabs belongs to the open tab."""
    at = begin()
    for _ in range(2 * len(ring)):
        press("R1", "RIGHT", delay=250); time.sleep(1.2); root = ui(); at = active(root); row = bool(find("^Device Downloads$", root))
        assert row == (at == "Downloads"), f"on {at}, the Downloads row is {'shown' if row else 'missing'}"


def read_ring():
    """The order of the tabs, one slow step at a time."""
    global ring
    at, ring = begin(), []
    while at not in ring:
        ring.append(at); key("R1", wait=1.5); at = active(ui())
    assert sorted(ring) == sorted(TABS), f"tabs: {ring}"
    return ", ".join(ring)


def main():
    bootstrap(("romm", "jellyfin", "seerr")); check("setup.tab-order", read_ring)
    for bumper, way in (("R1", "RIGHT"), ("R1", "DOWN"), ("L1", "LEFT"), ("L1", "RIGHT")):
        check(f"tabs.{bumper}-then-{way}", moves_on(bumper, way))
    for bumper in ("R1", "L1"):
        check(f"tabs.{bumper}-twice", quick_double(bumper))
    check("tabs.confirm-early", confirm_early); check("tabs.touch", touch); check("tabs.sub-tabs", sub_tabs)


if __name__ == "__main__":
    main()
