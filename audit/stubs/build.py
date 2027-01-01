#!/usr/bin/env python3
"""Build stub APKs for the emulators in assets/emulators.json plus streaming/media apps. Usage: build.py OUT_DIR"""
import json, os, pathlib, subprocess, sys
ROOT = pathlib.Path(__file__).resolve().parents[2]
out = pathlib.Path(sys.argv[1]).resolve(); out.mkdir(parents=True, exist_ok=True)
sdk = pathlib.Path(os.environ["ANDROID_HOME"])
ver = lambda p: [int(x) if x.isdigit() else 0 for x in p.name.replace("android-", "").replace("-", ".").split(".")]
bt = max((sdk / "build-tools").iterdir(), key=ver)
jar = max((p for p in (sdk / "platforms").iterdir() if (p / "android.jar").exists()), key=ver) / "android.jar"
run = lambda *a: subprocess.run([str(x) for x in a], check=True, stdout=subprocess.DEVNULL)
w = out / "work"; w.mkdir(exist_ok=True)
run("javac", "-source", "11", "-target", "11", "-nowarn", "-cp", jar, "-d", w, ROOT / "audit/stubs/src/audit/stub/StubActivity.java")
run(bt / "d8", "--lib", jar, "--min-api", "29", "--output", w, *(w / "audit/stub").glob("*.class"))
ks = out / "stub.jks"
if not ks.exists():
    run("keytool", "-genkeypair", "-keystore", ks, "-storepass", "android", "-alias", "a", "-keyalg", "RSA", "-validity", "3650", "-dname", "CN=stub")
apps = []
for e in json.loads((ROOT / "android/app/src/main/assets/emulators.json").read_text()):
    pkg = e["packageNames"][0]
    acts = [a for a in [e.get("activity"), *(e.get("fallbackActivities") or [])] if a]
    apps.append((pkg, e["displayName"], [pkg + a if a.startswith(".") else a for a in acts], e.get("action")))
TRAMPOLINE = "com.limelight.ShortcutTrampoline"
apps += [("com.limelight.root.noir", "Artemis stub", [TRAMPOLINE], None), ("com.valvesoftware.steamlink", "Steam Link stub", [], None),
         ("com.spotify.music", "Spotify stub", [], None), ("com.audit.plainapp", "Plain App", [], None)]
# PC streaming clients for the client selector checks only, in their own folder: installed everywhere they would change the other suites.
CLIENTS = [("com.limelight.root.dualscreen", "Artemis-Dual-Screen stub"), ("com.limelight.root.perf", "Artemide stub"), ("com.butterpollo.client", "Nightjar stub"),
           ("io.github.meitoncz.delos", "DELOS stub"), ("com.starwire.root", "Starwire stub"), ("com.limelight", "Moonlight stub"), ("com.limelight.noirdebug", "Shared debug stub")]
(out / "clients").mkdir(exist_ok=True)
clients = {p for p, _ in CLIENTS} | {"com.limelight.unofficial"}
apps += [(p, n, [TRAMPOLINE], None) for p, n in CLIENTS] + [("com.limelight.unofficial", "Moonlight without a shortcut entry", [], None)]
for pkg, label, acts, action in apps:
    esc = label.replace("&", "&amp;")
    flt = f'<intent-filter><action android:name="{action}"/><category android:name="android.intent.category.DEFAULT"/></intent-filter>' if action and action != "android.intent.action.MAIN" else ""
    alias = "".join(f'<activity-alias android:name="{a}" android:targetActivity="audit.stub.StubActivity" android:exported="true">{flt}</activity-alias>' for a in dict.fromkeys(acts))
    man = w / "AndroidManifest.xml"
    man.write_text(f'''<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="{pkg}">
<uses-sdk android:minSdkVersion="29" android:targetSdkVersion="34"/>
<application android:label="{esc}" android:resizeableActivity="true"><activity android:name="audit.stub.StubActivity" android:exported="true" android:launchMode="singleTop">
<intent-filter><action android:name="android.intent.action.MAIN"/><category android:name="android.intent.category.LAUNCHER"/></intent-filter></activity>{alias}</application></manifest>''')
    raw, apk = w / "raw.apk", (out / "clients" if pkg in clients else out) / f"{pkg}.apk"
    run(bt / "aapt2", "link", "-I", jar, "--manifest", man, "-o", raw)
    run("zip", "-qj", raw, w / "classes.dex")
    run(bt / "zipalign", "-f", "4", raw, apk)
    run(bt / "apksigner", "sign", "--ks", ks, "--ks-pass", "pass:android", apk)
print(len(apps), "stubs built")
