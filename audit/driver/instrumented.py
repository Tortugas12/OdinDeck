"""Run the app's own on-device tests."""
from common import *


def run():
    adb("install", "-r", "-g", "apks/app-androidTest.apk", timeout=120)
    inst = re.findall(r"instrumentation:(\S+) \(target=%s\)" % re.escape(PKG), sh("pm list instrumentation"))
    assert inst, "no instrumentation found"
    o = sh(f"am instrument -w {inst[0]}", timeout=900); (OUT / "instrument.txt").write_text(o)
    assert re.search(r"OK \(\d+ tests?\)", o), o[-1500:]
    return re.search(r"OK \(\d+ tests?\)", o).group(0)


if __name__ == "__main__":
    check("androidTest.all", run)
