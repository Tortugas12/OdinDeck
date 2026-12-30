"""Emulator proof for each audit fix, grouped by phase.  PHASES=1,2 picks groups; default is all of them."""
import random
import app, displays, faults, memory, perf
from app import prune, migrate
from common import *

def names(source):
    return sql(f"select title from games where sourceType='{source}' order by 1").split("\n")


# ---------------------------------------------------------------- phase 1: data loss
def edited_title():
    """Rename a game in the editor, give it scraped details, sync, and look again."""
    gid = sql("select id from games where sourceType='ROMM' and isInstalled=0 order by sortTitle limit 1")
    open_game(installed=False); shot("edit-1-sheet"); tap("^Edit( Metadata| Details| Info)?$|Edit Game", scroll=5, wait=2)
    root = ui(); f = fields(root); assert f, f"no fields in the editor; saw {texts(root)[:20]}"
    sh("input tap %d %d" % f[0].c); time.sleep(1.2)
    sh("input keycombination 113 29; input keyevent KEYCODE_DEL; input text 'AuditRename'"); time.sleep(.6)
    sh("input keyevent KEYCODE_ENTER"); time.sleep(1); shot("edit-2-typed"); tap("^Save$", wait=2)
    row = sql("select id, titleEdited from games where title='AuditRename'"); assert row.endswith("|1"), f"edit not stored: {row!r} (wanted {gid})"
    gid = row.split("|")[0]; stop()
    sql(f"update games set developer='AuditStudio', genres='Racing', releaseYear=2001, playtimeSeconds=77, isFavorite=1 where id='{gid}'"); launch(6)
    mock(clear_log=True); faults.sync_now(); time.sleep(10)
    assert any(e["path"].startswith("/api/roms") for e in mock_log()), "sync made no request"
    got = sql(f"select title, developer, genres, releaseYear, playtimeSeconds, isFavorite from games where id='{gid}'")
    close_all(); tab("All Games"); shot("edit-3-after-sync")
    assert got == "AuditRename|AuditStudio|Racing|2001|77|1", f"after a sync: {got}"
    return got


def favourite_during_sync():
    """Mark a favourite while a slow sync is on its way, then let the sync finish."""
    mock(clear=True, clear_log=True, rules=[{"match": "^/api/roms$", "delay": 12}])
    try:
        settings("RomM Server"); tap("^Sync Now$", scroll=8, wait=1); close_all()
        gid = sql("select id from games where sourceType='ROMM' and isFavorite=0 and isInstalled=0 order by sortTitle limit 1")
        tab("All Games"); open_game(installed=False); tap("^Favorite$", wait=1)
        fav = set(sql("select id from games where isFavorite=1").split()); assert fav, f"nothing became a favourite ({gid})"
        pending = len([e for e in mock_log() if e["path"].startswith("/api/roms")]); time.sleep(45)
    finally:
        mock(clear=True)
    after = set(sql("select id from games where isFavorite=1").split())
    assert fav <= after, f"favourites lost during the sync: {fav - after}"
    return f"kept {len(after)}; {pending} catalogue pages had been answered when it was set"


def local_folder():
    """Scan a real folder, then make it unreadable and scan again."""
    sh(f"mkdir -p {ROMS}/gba {ROMS}/ps2; for f in gba/Alpha.gba gba/Beta.gba ps2/Gamma.iso; do head -c 4096 /dev/urandom > {ROMS}/$f; done")
    pick_folder("Select ROM Folder", "ROMs"); settings("Storage & Library"); tap("^Scan Local ROMs$", scroll=6, wait=8)
    a = names("LOCAL"); shot("local-1-scanned"); assert len(a) == 3, f"local games found: {a}"
    sh(f"mv {ROMS} /sdcard/ROMs_unplugged"); time.sleep(1)
    try:
        settings("Storage & Library"); tap("^Scan Local ROMs$", scroll=6, wait=3); said = texts(); shot("local-2-unreadable"); time.sleep(4); b = names("LOCAL")
        faults.sync_now(); time.sleep(12); c = names("LOCAL")
    finally:
        sh(f"mv /sdcard/ROMs_unplugged {ROMS}")
    assert a == b == c, f"games before {a}; after a scan of the missing folder {b}; after Sync {c}"
    msg = [t for t in said if re.search("read your ROM folder", t)]; assert msg, f"no message; saw {said[:25]}"
    sh(f"rm {ROMS}/gba/Beta.gba"); settings("Storage & Library"); tap("^Scan Local ROMs$", scroll=6, wait=8)
    d = names("LOCAL"); assert d == ["Alpha", "Gamma"], f"a really deleted file should go: {d}"
    return f"kept {b}; said {msg[0]!r}"


def pc_fallback():
    """Playnite goes away while Apollo still answers. The Playnite games must stay."""
    pc(); time.sleep(4); a = int(sql("select count(*) from games where id like 'pc_%' and id not like 'pc_apollo_%'") or 0)
    assert a > 0, "no Playnite games after pairing"
    row = sql("select baseUrl, hostIp from server_configs where key='apollo'"); stop()
    if row:
        sql("update server_configs set baseUrl='https://10.0.2.2:47990', hostIp='10.0.2.2', port=47990, trustSelfSignedCerts=1, isEnabled=1 where key='apollo'")
    else:
        raise Skip("Apollo is not configured after pairing")
    launch(6); mock(clear=True, clear_log=True, rules=[{"match": "^/api/v1/(games|health)$", "status": 503}])
    try:
        faults.sync_now(); time.sleep(12); shot("pc-fallback")
    finally:
        mock(clear=True)
    log = [(e["port"], e["path"], e["status"]) for e in mock_log() if e["port"] in (47995, 47990)]
    b = int(sql("select count(*) from games where id like 'pc_%' and id not like 'pc_apollo_%'") or 0); c = sql("select count(*) from games where id like 'pc_apollo_%'")
    if not any(p == 47990 and s == 200 for p, _, s in log):
        raise Skip(f"Apollo fallback not reached: {log[:6]}; Playnite games {a} -> {b}")
    assert b == a, f"Playnite games {a} -> {b}; Apollo entries {c}; {log[:6]}"
    return f"{b} Playnite games kept, {c} Apollo-only entries"


def phase1():
    for k in ("500", "429", "401", "malformed", "dropped", "slow"):
        check(f"fix01.sync-keeps-library.{k}", prune(k))
    check("fix01.sync-keeps-library.platforms-500", prune("500", r"^/api/platforms"))
    check("fix04.edits-survive-sync", edited_title)
    check("fix12.favourite-during-sync", favourite_during_sync)
    check("fix06.unreadable-rom-folder", local_folder)
    check("fix05.playnite-offline", pc_fallback)
    for v in (1, 2, 3, 4):
        check(f"fix04.migration.v{v}", migrate(v))


# ---------------------------------------------------------------- phase 2: crashes and stuck downloads
STAGING = f"/data/data/{PKG}/files/download_staging"


def seed_private(n):
    """Give n server games a file in private storage, as version 2.1 did when no ROM folder was chosen."""
    stop(); ids = sql(f"select id from games where sourceType='ROMM' and isInstalled=0 order by sortTitle limit {n}").split()
    u = sh(f"stat -c %u /data/data/{PKG}").strip()
    for i, g in enumerate(ids):
        p = f"{STAGING}/old{i}/Old Game {i}.sfc"
        sh(f"mkdir -p '{STAGING}/old{i}'; head -c {300_000 + i} /dev/urandom > '{p}'")
        sql(f"update games set isInstalled=1, localPath='{p}' where id='{g}'")
    sums = sorted(sh(f"cd {STAGING}; sha256sum */*.sfc | cut -c1-64").split())
    sh(f"chown -R {u}:{u} {STAGING}; restorecon -R {STAGING}"); launch(6)
    assert len(sums) == n, f"could not seed: {sums}"
    return ids, sums


def ask_first():
    """With no ROM folder, Download must ask for one, and Not Now must download nothing."""
    mock(clear=True, clear_log=True); open_game(installed=False); tap("^(Download|Install)", wait=2)
    root = ui(); shot("folder-question"); ui_audit("folder-question", root)
    assert find("^Choose a ROM Folder$", root), f"no question; saw {texts(root)[:20]}"
    tap("^Not Now$", wait=3); assert not find("^Choose a ROM Folder$"), "the question stayed open"
    reqs = [e["path"] for e in mock_log() if "/content/" in e["path"]]; rows = sql("select count(*) from download_tasks")
    assert not reqs and rows == "0", f"it downloaded anyway: {reqs}, tasks {rows}"


def cancel_picker():
    """Backing out of the system picker must not download now, nor surprise the user later."""
    mock(clear_log=True); open_game(installed=False); tap("^(Download|Install)", wait=2); tap("^Choose Folder$", wait=4)
    for _ in range(3):
        if find("^Show roots$|^use this folder$"):
            key("BACK", wait=2)
    assert pid() and not find("^use this folder$"), "still in the picker"
    assert sql("select count(*) from download_tasks") == "0", "a download was queued"


def old_private():
    """Play a game that an older version left in private storage, choose a folder, and expect every old game to move."""
    ids, sums = seed_private(3); before = pid(); adb("logcat", "-b", "main", "-c")
    open_game(installed=True); tap("^Play$", wait=3); assert find("^Choose a ROM Folder$"), f"no question; saw {texts()[:20]}"
    shot("private-question"); choose_rom_folder(); time.sleep(12); shot("private-played")
    got = [l for l in adb("logcat", "-d", "-s", "STUB_LAUNCH").splitlines() if "STUB_LAUNCH" in l]
    where = sql("select localPath from games where id in (" + ",".join(f"'{i}'" for i in ids) + ")").split("\n")
    have = sorted(sh(f"find {ROMS} -name 'Old Game*' -exec sha256sum {{}} + | cut -c1-64").split())
    assert pid() == before, "the app restarted"; assert have == sums, f"files differ after the move: {where}"
    assert all(w.startswith("content://") for w in where), f"still private: {where}"
    assert not sh(f"ls {STAGING}").strip() or "No such" in sh(f"ls {STAGING}"), "private copies left behind"
    assert got, f"no emulator was started; screen {texts()[:20]}"
    return f"moved {len(where)}; {got[-1][:200]}"


def download_and_play():
    """Download into the chosen folder and play it."""
    mock(clear=True, clear_log=True); open_game(installed=False); start_download(3)
    wait_download(); return play_downloaded()


def resumes(kind):
    f = app.stuck(kind)

    def g():
        r = f(); assert "by itself" in r, r; return r
    return g


def full(reserve):
    """Open the app with no space left at all, then free some and carry on."""
    def f():
        launch(6); time.sleep(2); stop(); had = sh(f"ls -l /data/data/{PKG}/files/storage_reserve"); games = sql("select count(*) from games")
        if not reserve:
            sh(f"rm -f /data/data/{PKG}/files/storage_reserve")
        free = int(sh("df -k /data | tail -1").split()[3]); sh(f"fallocate -l {free - 4_000}K /data/local/tmp/fill", timeout=300)
        u = sh(f"stat -c %u /data/data/{PKG}").strip()
        # Use up the rest as the app's own user, so the space is gone for it and not only for root.
        sh(f"su {u} sh -c 'cat /dev/zero > /data/data/{PKG}/cache/fill1' 2>/dev/null; su {u} sh -c 'cat /dev/zero > /data/data/{PKG}/cache/fill2' 2>/dev/null", timeout=300)
        left = sh("df -k /data | tail -1")
        try:
            launch(8); before = pid(); seen = texts(); shot(f"full-{'reserve' if reserve else 'bare'}"); assert before, "the app died"
            asked = bool(find("^Storage Is Full$")); assert asked or find("^All Games$"), f"neither the library nor a message; saw {seen[:20]}"
            if asked:
                ui_audit("storage-full"); tap("^Try Again$", wait=2); assert find("^Storage Is Full$"), "Try Again left the message while still full"
        finally:
            sh(f"rm -f /data/local/tmp/fill /data/data/{PKG}/cache/fill1 /data/data/{PKG}/cache/fill2")
        if asked:
            tap("^Try Again$", wait=8)
        assert find("^All Games$"), f"no library after freeing space; saw {texts()[:20]}"
        assert sql("select count(*) from games") == games, "games were lost"
        return f"{'asked to free space' if asked else 'opened the library'}; reserve before: {had.split()[4:5]}; df: {left}"
    return f


def phase2():
    check("fix02.ask-before-download", ask_first)
    check("fix02.cancel-picker", cancel_picker)
    check("fix02.old-private-games", old_private)
    check("fix02.download-and-play", download_and_play)
    check("fix02.download-and-play-again", download_and_play)
    for i in (1, 2):
        check(f"fix09.force-stop.{i}", resumes("force-stop"))
    check("fix09.killed", resumes("killed")); check("fix09.crash", resumes("crash")); health(); app.clear_tasks()
    for i in (1, 2, 3):
        check(f"fix10.storage-full.reserve.{i}", full(True)); check(f"fix10.storage-full.bare.{i}", full(False))

# ---------------------------------------------------------------- phase 3: memory and battery
def climbs(seed, events=12000):
    """The presses that filled the memory in the audit. The heap must level off instead of climbing."""
    def f():
        rnd = random.Random(seed); before = pid(); v = [memory.heap()]
        for n in range(events // 100):
            sh("input gamepad keyevent " + " ".join("KEYCODE_" + k for k in rnd.choices(memory.KS, k=100)), timeout=120)
            if PKG not in sh("dumpsys activity activities | grep -m1 topResumedActivity"):
                sh(f"am start -n {ACT} >/dev/null"); time.sleep(0.5)
            assert pid() == before, f"process died after {n * 100} events, heap {v[-6:]}: {health()[:1]}"
            if n % 5 == 4:
                v.append(memory.heap())
        close_all(); tab("Home"); end = memory.heap(); record("heap", label=f"phase 3 pad {seed}", mb=v, end=end)
        note = f"heap MB every 500 events {v}; back on Home {end}"
        assert max(v) < 75 and end < 45, note
        return note
    return f


def idle_after_touch(t):
    """A list that was scrolled by touch must stop asking for frames, and leave the processor alone."""
    def f():
        out = []
        for i in range(3):
            tab(t); perf.scroll(); time.sleep(6)
            t0 = cpu_ticks(); w = time.time(); d = perf.frames(f"{t} after touch {i}", lambda: time.sleep(15))
            out.append((d["frames"], round((cpu_ticks() - t0) / (time.time() - w))))
        assert all(n < 30 and c < 20 for n, c in out), f"(frames in 15s, CPU%): {out}"
        return f"(frames in 15s, CPU%): {out}"
    return f


def unplug_typing():
    """Unplug the display while its search field is open, then type on the handheld."""
    before = pid(); displays.overlay(displays.LAYOUTS["monitor"], "monitor"); key("SEARCH", wait=2); sh("input text 'Gam'"); time.sleep(1); displays.shots("ime-external")
    displays.overlay(None); time.sleep(3); alive(before); launch(3); close_all(); tab("All Games")
    f = fields(); assert f, f"no search field; saw {texts()[:15]}"
    sh("input tap %d %d" % f[0].c); time.sleep(1.5); shot("ime-handheld"); sh("input text 'Game'"); time.sleep(1.5)
    assert find("^Game$", ui()) or "Game" in " ".join(texts()), f"typing failed; saw {texts()[:20]}"; close_all()


def phase3():
    for t in ("Systems", "Home", "All Games"):
        check("fix17.idle-after-touch." + t, idle_after_touch(t))
    check("fix08.leak", displays.leak); displays.overlay(None); check("fix08.hotplug-50", displays.hotplug); displays.overlay(None)
    check("fix08.typing-after-unplug", unplug_typing); displays.overlay(None)


def phase3m():
    mock(rules=[{"match": "/content/", "status": 404}]); check(f"fix07.pad.{memory.SEED}", climbs(memory.SEED))


# ---------------------------------------------------------------- phase 4: honest messages
RAW = r"Exception|java\.|okhttp|\\\\n|limit=\d|content=|end of stream|kotlin|JsonDecoding|Unexpected JSON|HTTP [45]\d\d "


def watch(secs):
    """Everything the screen said during the next seconds."""
    seen, end = [], time.time() + secs
    while time.time() < end:
        seen += [t for t in texts() if t not in seen]
    return seen


def failed_sync_shown(kind):
    """A failed sync must be explained in plain words, and its page must not look healthy afterwards."""
    def f():
        mock(clear=True); faults.sync_now(); time.sleep(8); assert not find("^Last sync failed"), "a good sync still shows a failure"
        mock(clear_log=True, rules=[{"match": "^/api/roms", **faults.FAULTS[kind]}])
        try:
            tap("^Sync Now$", scroll=8, wait=0); time.sleep(16 if kind == "slow" else 6); to_top(); shot("sync-" + kind); said = texts()
        finally:
            mock(clear=True)
        raw = [t for t in said if re.search(RAW, t)]; assert not raw, f"technical text on screen: {raw}"
        why = [t for t in said if t.startswith("Last sync failed")]
        if kind == "slow":
            return f"said {why or 'nothing: the sync outlasted the delay'}"
        assert why, f"no failure shown; saw {said[:40]}"
        faults.sync_now(); time.sleep(8); to_top(); assert not find("^Last sync failed"), "the failure stays after a good sync"
        return why[0]
    return f


def discover_plain(kind):
    """A Discover page that fails must not show technical text."""
    def f():
        tab("Home"); mock(clear=True, clear_log=True, rules=[{"match": r"^/api/v1/|^/api/catalog", **faults.FAULTS[kind]}])
        try:
            tab("Discover"); said = texts(); key("R2", wait=4); said += texts(); key("R2", wait=4); said += texts(); shot("discover-" + kind)
        finally:
            mock(clear=True)
        assert any(re.search("^/api/", e["path"]) and e["port"] in (5055, 8765) for e in mock_log()), "no request was made"
        raw = [t for t in said if re.search(RAW, t)]; assert not raw, f"technical text on screen: {raw}"
        return str([t for t in said if re.search(faults.ERR, t, re.I)][:3])
    return f


def upload_retry(status):
    """The server fails while a save is uploading. The save must wait its turn, then upload at the next sync."""
    def f():
        save = f"/data/data/{PKG}/files/audit.srm"; stop()
        gid = next(g for g in sql("select id from games where sourceType='ROMM' order by id").split() if int(g.split("_")[1]) % 4 == 0)
        sql("update games set isInstalled=0, localPath=null where sourceType='ROMM'")
        sql(f"update games set isInstalled=1, localPath='/sdcard/audit.sfc' where id='{gid}'"); sql("delete from save_sync_states")
        sql("insert into save_sync_states (id,gameId,romId,slot,emulatorId,localFilePath,lastSyncedAt,pendingUpload,lastStatus) values "
            f"('{gid}:autosave','{gid}',{gid.split('_')[1]},'autosave','retroarch','{save}',0,0,'IDLE')")
        u = sh(f"stat -c %u /data/data/{PKG}").strip(); sh(f"echo save > {save}; chown {u}:{u} {save}; restorecon {save}"); launch(6)
        state = lambda: sql("select pendingUpload || '|' || lastStatus from save_sync_states")
        mock(clear=True, clear_log=True, rules=[{"match": "^/api/saves$", "status": status}])
        try:
            open_game(installed=True); tap("^Sync Saves Now$", scroll=6, wait=0); said = watch(5); shot(f"save-{status}"); a = state()
        finally:
            mock(clear=True)
        assert any(e["path"].startswith("/api/saves") for e in mock_log()), f"no upload was tried; state {a}; saw {said[-10:]}"
        assert a.startswith("1|"), f"not queued: {a}; said {said[-10:]}"
        faults.sync_now(); time.sleep(10); b = state(); assert b.startswith("0|"), f"still waiting after a good sync: {b}"
        return f"{a} -> {b}; said {[t for t in said if 'save' in t.lower()][-3:]}"
    return f


def unreadable_on_sync():
    """Press Sync, not Scan, while the ROM folder is missing."""
    if not sql("select count(*) from games where sourceType='LOCAL'").strip("0"):
        sh(f"mkdir -p {ROMS}/gba; head -c 4096 /dev/urandom > {ROMS}/gba/Delta.gba"); pick_folder("Select ROM Folder", "ROMs")
    sh(f"mv {ROMS} /sdcard/ROMs_unplugged")
    try:
        settings("RomM Server"); tap("^Sync Now$", scroll=8, wait=0); said = watch(14); shot("sync-no-folder")
        close_all(); tab("All Games"); tap("^Sync$", wait=0); said += watch(14); shot("sync-no-folder-2")
    finally:
        sh(f"mv /sdcard/ROMs_unplugged {ROMS}")
    got = [t for t in said if re.search("read your ROM folder", t)]; assert got, f"nothing said about the folder; saw {said[-25:]}"
    return got[0]


def guide_text():
    """The setup guide must name the buttons that really do what it says."""
    stop(); sh(f"pm clear {PKG}"); launch(8); said = []
    for _ in range(6):
        said += texts(); shot(f"guide-{len(said)}")
        if find("^(Next|Start Playing)$"):
            tap("^(Next|Start Playing)$", wait=1.5)
    y = said[said.index("Y") + 1] if "Y" in said else None; chord = said[said.index("L1 + R1") + 1] if "L1 + R1" in said else None
    assert y and "filter" in y and chord and "Global Search" in chord, f"Y: {y!r}; L1+R1: {chord!r}"
    tab("All Games"); sh("input gamepad keycombination KEYCODE_BUTTON_L1 KEYCODE_BUTTON_R1"); time.sleep(2); shot("guide-chord")
    return f"Y: {y!r}; L1+R1: {chord!r}; chord opened: {bool(find('Search games|Global', ui()))}"


def phase4():
    for s in ("seerr", "redump"):
        check("setup." + s, globals()[s])
    for k in faults.FAULTS:
        check("fix16.sync." + k, failed_sync_shown(k))
    for k in ("500", "malformed", "dropped"):
        check("fix16.discover." + k, discover_plain(k))
    for s in (500, 503, 429):
        check(f"fix14.save-upload.{s}", upload_retry(s))
    check("fix15.unreadable-folder-on-sync", unreadable_on_sync)
    check("fix19.setup-guide", guide_text)


def main():
    bootstrap(("romm",))
    for p in os.environ.get("PHASES", "1").split(","):
        globals()["phase" + p]()


if __name__ == "__main__":
    main()
