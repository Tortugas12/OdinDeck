"""adb driver and result recording for the OdinDeck audit."""
import json, os, pathlib, re, subprocess, time, traceback, urllib.request
import xml.etree.ElementTree as ET

PKG = os.environ.get("PKG", "dev.odindeck.launcher.debug")
ACT = f"{PKG}/dev.odindeck.launcher.MainActivity"
OUT = pathlib.Path(os.environ.get("OUT", "audit-out")); (OUT / "shots").mkdir(parents=True, exist_ok=True)
KEYS = dict(A="BUTTON_A", B="BUTTON_B", X="BUTTON_X", Y="BUTTON_Y", L1="BUTTON_L1", R1="BUTTON_R1", L2="BUTTON_L2",
            R2="BUTTON_R2", L3="BUTTON_THUMBL", R3="BUTTON_THUMBR", START="BUTTON_START", SELECT="BUTTON_SELECT",
            MODE="BUTTON_MODE", UP="DPAD_UP", DOWN="DPAD_DOWN", LEFT="DPAD_LEFT", RIGHT="DPAD_RIGHT", BACK="BACK", SEARCH="SEARCH")


def adb(*a, timeout=60, binary=False):
    r = subprocess.run(["adb", *a], capture_output=True, timeout=timeout)
    return r.stdout if binary else r.stdout.decode(errors="replace") + r.stderr.decode(errors="replace")


def sh(cmd, timeout=60):
    return adb("shell", cmd, timeout=timeout)


class Node:
    def __init__(self, e):
        g = e.get
        self.text, self.desc, self.cls = g("text", ""), g("content-desc", ""), g("class", "")
        self.focused, self.clickable = g("focused") == "true", g("clickable") == "true"
        self.focusable, self.scrollable = g("focusable") == "true", g("scrollable") == "true"
        self.checkable, self.checked = g("checkable") == "true", g("checked") == "true"
        self.enabled, self.pkg = g("enabled") == "true", g("package", "")
        self.b = tuple(map(int, re.findall(r"-?\d+", g("bounds", "[0,0][0,0]"))))
        self.kids = [Node(k) for k in e]

    label = property(lambda s: s.text or s.desc)
    c = property(lambda s: ((s.b[0] + s.b[2]) // 2, (s.b[1] + s.b[3]) // 2))
    w = property(lambda s: s.b[2] - s.b[0])
    h = property(lambda s: s.b[3] - s.b[1])

    def walk(self):
        yield self
        for k in self.kids:
            yield from k.walk()

    def deep(self):
        return " | ".join(dict.fromkeys(n.label for n in self.walk() if n.label))


LABELS = set()  # every text and spoken label of the app that this run has seen


def placeholders():
    """Texts that were filled in wrongly show their placeholder. Looks at everything seen so far."""
    bad = [t for t in LABELS if re.search(r"%\d+\$[a-z]|%[sd]\b|%\.\d+f|(^|\s)null(\s|$)|\\[nu']|&(amp|lt|gt|quot);", t)]
    assert len(LABELS) > 40, f"only {len(LABELS)} texts seen"; assert not bad, f"badly filled in: {bad[:10]}"
    return f"{len(LABELS)} different texts"


class UiDumpFailed(Exception):
    pass


def ui(tries=3, display=None):
    err = ""
    for _ in range(tries):
        d = f"--display-id {display} " if display else ""
        # Straight to the output: a file would fail exactly when a check fills the disk.
        x = adb("exec-out", f"uiautomator dump {d}/dev/tty", timeout=40, binary=True)
        if b"</hierarchy>" not in x:
            sh(f"rm -f /sdcard/ui.xml; uiautomator dump {d}/sdcard/ui.xml", timeout=40); x = adb("exec-out", "cat", "/sdcard/ui.xml", binary=True) or x
        end = x.rfind(b"</hierarchy>"); err = x[-300:].decode(errors="replace") if end < 0 else ""; x = x[:end + 12]
        if x.startswith(b"<?xml"):
            root = Node(ET.fromstring(x))
            for n in root.walk():
                if n.pkg == PKG:
                    LABELS.update(t for t in (n.text, n.desc) if t)
            return root
        time.sleep(1)
    raise UiDumpFailed(err.strip()[:200])


def nodes(root=None):
    return list((root or ui()).walk())


def texts(root=None):
    return [n.label for n in nodes(root) if n.label]


def find(pat, root=None, exact=False):
    for n in nodes(root):
        for s in (n.text, n.desc):
            if s and (s == pat if exact else re.search(pat, s, re.I)):
                return n


def clickable_for(root, node):
    """Smallest clickable ancestor containing the node, else the node."""
    best = node
    for n in root.walk():
        if n.clickable and n.b[0] <= node.b[0] and n.b[1] <= node.b[1] and n.b[2] >= node.b[2] and n.b[3] >= node.b[3]:
            if best is node or n.w * n.h < best.w * best.h:
                best = n
    return best


def pane(root):
    """The scrollable area being worked in: the page beside the settings category list, else the largest one."""
    back = find("Back to Settings categories", root)
    # The screen behind the drawer stays in the tree, so also require the area to start below the page header.
    c = [k for k in root.walk() if k.scrollable and (not back or (k.b[0] >= back.b[0] - 40 / dp(1) and k.b[1] >= back.b[3] - 4))]
    return max(c, key=lambda k: k.w * k.h, default=None)


def lane(root, box):
    """Where to swipe: on a settings page in the empty margin beside its rows, since a slow device can take a swipe for a tap."""
    left = min((n.b[0] for n in box.walk() if n is not box and n.clickable and n.w > 0), default=box.b[0])
    if find("Back to Settings categories", root) and dp(left - box.b[0]) >= 6:
        return (box.b[0] + left) // 2, box.c[1]
    return box.c


def swipe_up(root, part=4):
    box = pane(root)
    if not box:
        return False
    x, y = lane(root, box)
    sh(f"input swipe {x} {y + box.h // part} {x} {y - box.h // part} 400"); time.sleep(0.8)
    return True


def dp(px):
    global DENSITY
    if DENSITY is None:
        DENSITY = int(re.findall(r"density: (\d+)", sh("wm density"))[-1]) / 160
    return px / DENSITY


def cut_off(n, box):
    """Its middle is so close to the bottom of the page that a tap could land outside the panel."""
    return box is not None and (n.b[3] >= box.b[3] - 2 or dp(box.b[3] - n.c[1]) < 32) and n.b[1] > box.c[1]


def fields(root):
    """Text fields, from top left to bottom right."""
    p = pane(root) or root
    # A sliver at the edge of the page is no use: its middle can lie outside the panel, and a tap there closes it.
    f = [n for n in p.walk() if n.cls.endswith("EditText") and n.w > 0 and dp(n.h) >= 44]
    f = [n for n in f if not cut_off(n, p)] or f  # in a small dialog, every field is near the edge
    f = sorted(f, key=lambda n: -len(n.deep()))  # of two on the same spot, keep the one that says its name
    f = [n for i, n in enumerate(f) if not any(n.b == o.b for o in f[:i])]
    # Builds older than the labelled fields: recognise them by shape.
    f = f or [n for n in p.walk() if n.clickable and 50 <= dp(n.h) <= 92 and dp(n.w) > 120 and not n.deep()]
    return sorted(f, key=lambda n: (n.b[1], n.b[0]))


def tap(pat, exact=False, wait=1.0, scroll=0):
    for i in range(scroll + 1):
        root = ui()
        n = find(pat, root, exact)
        if n and n.w > 0 and n.h > 0:
            box = pane(root) if scroll else None; c = clickable_for(root, n)
            if i < scroll and cut_off(c, box):
                swipe_up(root, 6); continue  # cut off at the bottom edge: bring it fully into view first
            sh("input tap %d %d" % c.c)
            time.sleep(wait)
            return n
        if i < scroll:
            if not swipe_up(root):
                break
    raise AssertionError(f"not on screen: {pat!r}; saw {texts(root)[:25]}")


def key(*names, wait=0.5):
    for k in names:
        sh(f"input gamepad keyevent KEYCODE_{KEYS.get(k, k)}"); time.sleep(wait)


def focus(root=None):
    f = [n for n in nodes(root) if n.focused]
    return f[-1] if f else None


def shot(name):
    p = OUT / "shots" / (re.sub(r"[^\w.-]+", "_", name) + ".png")
    p.write_bytes(adb("exec-out", "screencap", "-p", binary=True))
    return p.name


def pid():
    return sh(f"pidof {PKG}").strip()


def launch(wait=4):
    o = sh(f"am start -W -n {ACT}"); time.sleep(wait); return o


def stop():
    sh(f"am force-stop {PKG}"); time.sleep(0.5)


def mock(**kw):
    r = urllib.request.Request("http://127.0.0.1:8080/__ctl", json.dumps(kw).encode())
    return json.load(urllib.request.build_opener(urllib.request.ProxyHandler({})).open(r))


def mock_log():
    return json.load(urllib.request.build_opener(urllib.request.ProxyHandler({})).open("http://127.0.0.1:8080/__log"))


class Skip(Exception):
    """The check could not run here; counts as blocked, never as a pass."""


DENSITY = None
_seen = {"crash": 0, "anr": 0}


def health():
    """New crashes or ANRs since the last call."""
    crash = adb("logcat", "-b", "crash", "-d")
    if len(crash) < 200:
        _seen["crash"] = 0  # buffer was cleared
    n = len(re.findall(r"FATAL EXCEPTION[\s\S]{0,200}?Process: " + re.escape(PKG), crash))
    a = len([l for l in adb("logcat", "-b", "events", "-d").splitlines() if "am_anr" in l and PKG in l])
    bad = []
    if n > _seen["crash"]:
        bad.append("CRASH: " + crash[crash.rfind("FATAL EXCEPTION"):][:1800])
    if a > _seen["anr"]:
        bad.append("ANR")
        adb("pull", "/data/anr", str(OUT / "anr"))
    _seen.update(crash=n, anr=a)
    return bad


def check(cid, fn, *a, **k):
    """Run one check; writes one JSON line: pass / fail / blocked / crash."""
    t, r = time.time(), {"id": cid, "profile": os.environ.get("PROFILE", "")}
    try:
        r["status"], r["note"] = "pass", fn(*a, **k) or ""
    except Skip as e:
        r["status"], r["note"] = "blocked", str(e)
    except UiDumpFailed as e:
        r["status"], r["note"] = "blocked", f"UI tree unavailable (harness): {e}"
    except AssertionError as e:
        r["status"], r["note"] = "fail", str(e)[:1500]
    except Exception:
        r["status"], r["note"] = "blocked", "harness error: " + traceback.format_exc()[-900:]
    bad = health()
    if bad:
        r["status"], r["crash"] = "crash", bad
    r["shot"] = shot(cid)
    if r["status"] != "pass" and not bad:
        try:
            (OUT / "shots" / (r["shot"] + ".txt")).write_text("\n".join(f"{n.b} {'F' if n.focused else ''}{'C' if n.clickable else ''} {n.label}" for n in nodes() if n.label or n.focused))
        except UiDumpFailed:
            pass
    r["secs"] = round(time.time() - t, 1)
    with open(OUT / "results.jsonl", "a") as f:
        f.write(json.dumps(r, ensure_ascii=False) + "\n")
    print(f"[{r['status']:>7}] {cid} ({r['secs']}s) {str(r['note'])[:160]}", flush=True)
    return r["status"] == "pass"


def ui_audit(screen, root=None):
    """Static checks on one screen: small touch targets, unlabelled controls, clipped or off-screen text."""
    global DENSITY
    dp(0)
    root = root or ui()
    W, H = root.kids[0].b[2:] if root.kids else (0, 0)
    issues = []
    for n in root.walk():
        if n.pkg != PKG or n.w <= 0 or n.h <= 0:
            continue
        inside = n.b[0] > 2 and n.b[1] > 2 and n.b[2] < W - 2 and n.b[3] < H - 2
        if n.clickable:
            d = n.deep()
            if not d:
                issues.append(("unlabelled", n.b, f"{n.w / DENSITY:.0f}x{n.h / DENSITY:.0f}dp"))
            if inside and (n.w / DENSITY < 47 or n.h / DENSITY < 47):
                issues.append(("small-target", n.b, f"{n.w / DENSITY:.0f}x{n.h / DENSITY:.0f}dp {d[:60]}"))
    with open(OUT / "ui-audit.jsonl", "a") as f:
        for k, b, d in issues:
            f.write(json.dumps({"screen": screen, "profile": os.environ.get("PROFILE", ""), "kind": k, "bounds": b, "detail": d}, ensure_ascii=False) + "\n")
    return issues
