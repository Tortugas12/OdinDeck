"""Find what makes the Java heap climb during controller use. MODE=hud compares the HUD on and off; MODE=pad replays a seed."""
import random
from common import *

MODE = os.environ.get("MODE", "hud"); SEED = int(os.environ.get("SEEDS", "11"))
KS = ["DPAD_UP", "DPAD_DOWN", "DPAD_LEFT", "DPAD_RIGHT"] * 6 + ["BUTTON_A"] * 5 + ["BUTTON_B"] * 4 + [
    "BUTTON_X", "BUTTON_Y", "BUTTON_L1", "BUTTON_R1", "BUTTON_L2", "BUTTON_R2", "BUTTON_THUMBL", "BUTTON_THUMBR", "BUTTON_START", "BUTTON_SELECT"]
MAT = "https://download.eclipse.org/mat/1.15.0/rcp/MemoryAnalyzer-1.15.0.20231206-linux.gtk.x86_64.zip"


def heap():
    """Java heap in MB after a GC."""
    sh(f"kill -10 {pid()}"); time.sleep(2)
    return round(int((re.findall(r"Java Heap:\s+(\d+)", sh(f"dumpsys meminfo {PKG}")) or [0])[0]) / 1024, 1)


def analyse(tag):
    """Dump the heap and let Eclipse MAT name the biggest holders."""
    adb("shell", f"am dumpheap {PKG} /data/local/tmp/{tag}.hprof", timeout=180); time.sleep(40)
    adb("pull", f"/data/local/tmp/{tag}.hprof", f"/tmp/{tag}-a.hprof", timeout=300)
    script = f"""cd /tmp && ls -l {tag}-a.hprof && hprof-conv {tag}-a.hprof {tag}.hprof
[ -d mat ] || (curl -sSLo mat.zip '{MAT}' && unzip -qo mat.zip)
sed -i 's/-Xmx[0-9]*m/-Xmx6g/' mat/MemoryAnalyzer.ini
timeout 800 ./mat/ParseHeapDump.sh {tag}.hprof org.eclipse.mat.api:suspects org.eclipse.mat.api:top_components 2>&1 | tail -5
for z in {tag}_*.zip; do d=${{z%.zip}}; unzip -qo "$z" -d "$d"; done"""
    r = subprocess.run(["bash", "-c", script], capture_output=True, text=True)
    out = [r.stdout[-2000:], r.stderr[-2000:]]
    for p in sorted(pathlib.Path("/tmp").glob(f"{tag}_*/**/*.html")):
        t = re.sub(r"<(script|style).*?</\1>", "", p.read_text(errors="replace"), flags=re.S)
        t = re.sub(r"\s*\n\s*", "\n", re.sub(r"[ \t]+", " ", re.sub(r"<[^>]+>", "\n", t)))
        out.append(f"##### {p.name}\n{t[:9000]}")
    (OUT / f"mat-{tag}.txt").write_text("\n".join(out)[:900_000])


def retained(tag, *classes):
    """What stays in memory only because of these classes, from a heap dump already in /tmp."""
    q = "\n".join(f"timeout 400 ./mat/ParseHeapDump.sh {tag}-c.hprof '-command=show_retained_set {c}' -format=txt -unzip org.eclipse.mat.api:query 2>&1 | tail -3; "
                  f"for d in {tag}-c_Query*; do [ -e $d ] && mv $d {tag}-set{i}${{d##*Query}}; done" for i, c in enumerate(classes))
    r = subprocess.run(["bash", "-c", f"""cd /tmp && hprof-conv {tag}.hprof {tag}-c.hprof
[ -d mat ] || (curl -sSLo mat.zip '{MAT}' && unzip -qo mat.zip)
sed -i 's/-Xmx[0-9]*m/-Xmx6g/' mat/MemoryAnalyzer.ini
{q}"""], capture_output=True, text=True)
    out = [r.stdout[-3000:], r.stderr[-2000:]] + [f"##### {p}\n{p.read_text(errors='replace')[:9000]}" for p in sorted(pathlib.Path("/tmp").glob(f"{tag}-set*/**/*.txt"))]
    (OUT / f"retained-{tag}.txt").write_text("\n".join(out))


def watch(label, minutes):
    v = [heap()]
    for _ in range(minutes * 2):
        time.sleep(28); v.append(heap())
    record("heap", label=label, mb=v); return v


def hud():
    before = pid(); tab("All Games"); off = watch("hud off", 4)
    key("START", wait=2); tap("Perf.*HUD|HUD", scroll=5, wait=2); shot("hud-toggled"); close_all(); shot("hud-on")
    assert find("°C|°", ui()) or find(r"\d+% ·", ui()), f"HUD not visible; saw {texts()[:30]}"
    on = watch("hud on", 8); on_pad = []
    for _ in range(8):
        sh("input gamepad keyevent " + " ".join(["KEYCODE_DPAD_DOWN", "KEYCODE_DPAD_RIGHT", "KEYCODE_DPAD_UP"] * 20)); on_pad.append(heap())
    record("heap", label="hud on, dpad", mb=on_pad); alive(before)
    if on[-1] - on[0] > 15:
        analyse("hud")
    note = f"MB off {off}; on {on}; on with dpad {on_pad}"
    assert on[-1] - on[0] <= 15, "heap climbs with the HUD on: " + note
    return note


def pad():
    """The same presses as the stress suite, with the heap sampled every 200 events."""
    rnd = random.Random(SEED); before = pid(); v = []; dumped = False; recent = []
    for n in range(120):
        batch = rnd.choices(KS, k=100); recent = (recent + batch)[-400:]
        sh("input gamepad keyevent " + " ".join("KEYCODE_" + k for k in batch), timeout=120)
        if PKG not in sh("dumpsys activity activities | grep -m1 topResumedActivity"):
            sh(f"am start -n {ACT} >/dev/null"); time.sleep(0.5)
        assert pid() == before, f"process died after {n * 100} events, heap {v[-6:]}: {health()[:1]}"
        if n % 2 == 0:
            v.append(heap()); rising = len(v) > 3 and v[-1] > 38 and v[-1] > v[-3] + 3
            if rising or v[-1] > 80:
                shot(f"pad-{n:03d}-{v[-1]:.0f}MB"); record("rising", events=n * 100, mb=v[-1], screen=texts()[:60])
            if v[-1] > 80 and not dumped:
                dumped = True; (OUT / "recent-keys.txt").write_text(" ".join(recent)); analyse(f"pad{SEED}"); before = pid()
                # Which action frees it? Close layers, then change tab, then background the app.
                freed = {}
                for step, act in (("close layers", close_all), ("change tab", lambda: key("R1", "R1")),
                                  ("home and back", lambda: (key("HOME", wait=2), launch(3)))):
                    act(); freed[step] = heap()
                record("freed", before=v[-1], **freed); return f"heap by 200 events {v}; after {freed}"
    record("heap", label=f"pad {SEED}", mb=v); return f"never passed 80 MB: {v}"


if __name__ == "__main__":
    bootstrap(); mock(rules=[{"match": "/content/", "status": 404}])
    check("memory.hud" if MODE == "hud" else f"memory.pad.{SEED}", hud if MODE == "hud" else pad)
