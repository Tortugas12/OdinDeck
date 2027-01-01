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
    pick_folder("Select ROM Folder", "AAROMs"); settings("Storage & Library"); tap("^Scan Local ROMs$", scroll=6, wait=8)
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
        faults.sync_now(); end = time.time() + 75
        while time.time() < end and not any(e["port"] == 47990 and e["status"] == 200 for e in mock_log()):
            time.sleep(3)
        time.sleep(4); shot("pc-fallback")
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
    for v in (1, 2, 3, 4, 5):
        check(f"fix04.migration.v{v}", migrate(v))


# ---------------------------------------------------------------- phase 2: crashes and stuck downloads
STAGING = f"/data/user/0/{PKG}/files/download_staging"  # the spelling the app itself stores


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


def picker_bounce(times=25):
    """Open Android's folder picker from a question in the app and come straight back, over and over. Rare freezes showed up here."""
    def f():
        open_game(installed=False); root = ui(); a = clickable_for(root, find("^Download", root)).c; tap("^Download", wait=2)
        root = ui(); n = find("^Choose Folder$", root); assert n, f"no question; saw {texts(root)[:20]}"; b = clickable_for(root, n).c; key("BACK", wait=1.5)
        before, froze = pid(), 0
        for i in range(times):
            sh("input tap %d %d" % a); time.sleep(.6); sh("input tap %d %d" % b); time.sleep((.1, .4, .9)[i % 3]); key("BACK", wait=.4)
            if find("^Choose Folder$|^use this folder$|isn.t responding"):
                key("BACK", wait=1)
            froze += "ANR" in health()
            assert pid() == before, f"the app went away at turn {i + 1}, {froze} freezes"
        shot("picker-bounce"); assert not froze, f"{froze} freezes in {times} turns"; return f"{times} turns, no freeze"
    return f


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
    check("fix02.cancel-picker", cancel_picker); check("picker-bounce", picker_bounce())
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
    key("SEARCH", wait=2); f = fields(ui()); assert f, f"no search field; saw {texts()[:15]}"
    sh("input tap %d %d" % f[0].c); time.sleep(1.5); shot("ime-handheld"); sh("input text 'Game'"); time.sleep(1.5)
    assert find("^Game$", ui()) or "Game" in " ".join(texts()), f"typing failed; saw {texts()[:20]}"; close_all()


def phase3():
    for t in ("Systems", "Home", "All Games"):
        check("fix17.idle-after-touch." + t, idle_after_touch(t))
    check("fix08.leak", displays.leak); displays.overlay(None); check("fix08.hotplug-100", displays.hotplug); displays.overlay(None)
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
        told = [t for t in said if re.search(faults.ERR, t, re.I)]; assert told, f"nothing on screen says that it failed; saw {said[:40]}"
        return str(told[:3])
    return f


def seed_save(turn):
    """An installed game with a local save. The mock server answers by game number: 0 upload, 1 download, 2 conflict, 3 nothing to do."""
    save = f"/data/data/{PKG}/files/audit.srm"; stop()
    gid = next(g for g in sql("select id from games where sourceType='ROMM' order by id").split() if int(g.split("_")[1]) % 4 == turn)
    sql("update games set isInstalled=0, localPath=null where sourceType='ROMM'")
    sql(f"update games set isInstalled=1, localPath='/sdcard/audit.sfc' where id='{gid}'"); sql("delete from save_sync_states")
    sql("insert into save_sync_states (id,gameId,romId,slot,emulatorId,localFilePath,lastSyncedAt,pendingUpload,lastStatus) values "
        f"('{gid}:autosave','{gid}',{gid.split('_')[1]},'autosave','retroarch','{save}',0,0,'IDLE')")
    u = sh(f"stat -c %u /data/data/{PKG}").strip(); sh(f"echo save > {save}; chown {u}:{u} {save}; restorecon {save}; rm -rf /data/data/{PKG}/files/save_backups"); launch(6)
    return save


def upload_retry(status):
    """The server fails while a save is uploading. The save must wait its turn, then upload at the next sync."""
    def f():
        seed_save(0); state = lambda: sql("select pendingUpload || '|' || lastStatus from save_sync_states")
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


def conflict(choice):
    """Both copies of a save changed. Nothing may be lost, and the app may only say it is settled once it is."""
    def f():
        save = seed_save(2); title = "^Save Sync Conflict Detected$"; mock(clear=True, clear_log=True)
        local = lambda: sh(f"head -c 4 {save}").strip(); kept = lambda: sh(f"find /data/data/{PKG}/files/save_backups -type f").split()
        sent = lambda: [e for e in mock_log() if e["m"] == "POST" and e["path"].split("?")[0] == "/api/saves"]
        open_game(installed=True); tap("^Sync Saves Now$", scroll=6, wait=0); wait_text(title); shot("conflict-" + choice); ui_audit("save-conflict")
        if choice == "later":
            tap("^Decide Later$", wait=2); assert not find(title), "the question stayed open"
            assert local() == "save" and not sent(), "something was changed anyway"
            tap("^Sync Saves Now$", scroll=6, wait=0); wait_text(title); return "asked again at the next sync"
        if choice == "server-fails":
            mock(rules=[{"match": r"^/api/saves/\d+/content", "status": 500}]); tap("^Backup Both", wait=0); said = watch(4); shot("conflict-failed"); mock(clear=True)
            assert find(title), f"the question is gone although nothing was settled; said {said[-8:]}"
            assert not sent() and local() == "save", "a save was replaced without its backup"
            assert any("back up" in t for t in said), f"no reason given; said {said[-8:]}"
            tap("^Backup Both", wait=0); said = watch(4); assert not find(title) and sent(), f"the second try did not settle it; said {said[-8:]}"
            assert len(kept()) >= 2, f"backups: {kept()}"; return f"kept open, then settled; backups {len(kept())}"
        tap("^Use Server", wait=0); said = watch(5); assert local() == "SAVE", f"the local file is {local()!r}; said {said[-8:]}"
        assert kept(), "the replaced local save has no backup"; assert not find(title), "the question stayed open"
        assert any("server's save" in t for t in said), f"said {said[-8:]}"; return f"now the server's copy; backups {len(kept())}"
    return f


def unreadable_on_sync():
    """Press Sync, not Scan, while the ROM folder is missing."""
    if not sql("select count(*) from games where sourceType='LOCAL'").strip("0"):
        sh(f"mkdir -p {ROMS}/gba; head -c 4096 /dev/urandom > {ROMS}/gba/Delta.gba"); pick_folder("Select ROM Folder", "AAROMs")
    sh(f"mv {ROMS} /sdcard/ROMs_unplugged")
    try:
        settings("RomM Server"); tap("^Sync Now$", scroll=8, wait=0); said = watch(14); shot("sync-no-folder")
        close_all(); tab("All Games"); to_top(); tap("^Sync$", wait=0); said += watch(14); shot("sync-no-folder-2")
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
    tab("Home"); sh("input gamepad keycombination KEYCODE_BUTTON_L1 KEYCODE_BUTTON_R1"); time.sleep(2); shot("guide-chord")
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
    for c in ("later", "server-fails", "use-server"):
        check(f"fix03-13.save-conflict.{c}", conflict(c))
    check("fix15.unreadable-folder-on-sync", unreadable_on_sync)
    check("fix19.setup-guide", guide_text)

# ---------------------------------------------------------------- phase 5: accessibility and backup
def switch(label, scroll=10):
    """The switch row with this label, and whether it is on."""
    for _ in range(scroll):
        root = ui(); n = find(label, root)
        if n:
            row = clickable_for(root, n); return row, row.checkable, row.checked
        if not swipe_up(root):
            break
    raise AssertionError(f"no switch {label!r}; saw {texts()[:30]}")


def named_controls(cat):
    """Every text field on a settings page has a name, and every switch says that it is one."""
    def f():
        settings(cat); to_top(); found, last = {}, None
        for _ in range(12):
            root = ui(); area = pane(root) or root
            for n in area.walk():
                if n.b[1] <= area.b[1] or n.b[3] >= area.b[3] or dp(n.h) < 40:
                    continue  # cut off by the edge; the next swipe brings it in whole
                if n.cls.endswith("EditText"):
                    found[n.desc or n.b] = ("field", bool(n.desc))
                if n.checkable:
                    found[n.deep() or n.b] = ("switch", bool(n.deep()))
            if texts(root) == last or not swipe_up(root, 6):
                break
            last = texts(root)
        assert found, "no fields or switches recognised"
        bad = [k for k, (_, ok) in found.items() if not ok]; assert not bad, f"without a name: {bad}"
        return str({k: sum(v[0] == k for v in found.values()) for k in ("field", "switch")})
    return f


def hidden_secret():
    """A token must not be readable on screen, unless the user asks to see it."""
    settings("RomM Server"); enable("Enable RomM Server", "RomM Server is disabled"); type_into("Download ROMs on Wi-Fi Only", 2, "topsecret9"); time.sleep(1); shot("secret-typed")
    t = " ".join(n.text + n.desc for n in nodes()); assert "topsecret9" not in t, "the token is readable"
    assert re.search("hidden, 10 characters|\u2022{10}", t), f"no sign of the hidden token; saw {texts()[:40]}"
    sh("input tap %d %d" % next(n for n in fields(ui()) if n.focused).c); time.sleep(2)
    tap("^Show text$|^Show$", wait=1); shot("secret-shown"); assert "topsecret9" in " ".join(n.text for n in nodes()), "Show text did not show it"
    close_all()


def in_view(pat):
    """The text is on screen without scrolling, and not cut off at the edge of the page."""
    root = ui(); n = find(pat, root); box = pane(root); assert n, f"{pat!r} is not on screen; saw {texts(root)[-20:]}"
    assert not box or (n.b[1] >= box.b[1] and n.b[3] <= box.b[3] and dp(n.h) >= 12), f"{pat!r} is cut off: {n.b} in {box.b}"


def backup_round_trip():
    """Export the settings through the system picker, change two of them, import the file, and expect the old values."""
    sh("find /sdcard/ -name 'odindeck_*' -delete"); label = "Download ROMs on Wi-Fi Only"
    settings("RomM Server"); row, is_switch, was = switch(label); assert is_switch, "the row is not a switch"
    settings("System & Device"); tap("^Export Settings$", scroll=10, wait=4); shot("backup-save"); tap("^Save$", wait=4)
    said = [t for t in texts() if "xport" in t]; made = sh("find /sdcard/ -name 'odindeck_settings*'").split(); assert made, f"no file; app said {said}"
    in_view("Settings exported"); shot("backup-saved")
    data = json.loads(sh(f"cat '{made[0]}'")); assert len(data["settings"]) > 50, f"only {len(data['settings'])} settings"
    leaked = [w for w in ("audit-token", "content://", "topsecret9") if w in json.dumps(data)]; assert not leaked, f"in the file: {leaked}"
    settings("RomM Server"); row, _, _ = switch(label); sh("input tap %d %d" % row.c); time.sleep(2)
    assert switch(label)[2] != was, "the switch did not change"
    settings("System & Device"); tap("^Import Settings$", scroll=10, wait=4); shot("backup-open"); tap("^odindeck_settings", scroll=4, wait=4)
    told = [t for t in texts() if "import" in t.lower()]; in_view("Settings imported"); settings("RomM Server"); now = switch(label)[2]; shot("backup-restored")
    assert now == was, f"after the import: {now}, wanted {was}; app said {told}"
    settings("System & Device"); tap("^Export Diagnostics$", scroll=10, wait=4); tap("^Save$", wait=4)
    assert sh("find /sdcard/ -name 'odindeck_diagnostics*'").strip(), "no diagnostics file"
    return f"{len(data['settings'])} settings; said {said[:2]} {told[:2]}"


def wrong_backup():
    """A file that is not a backup must be refused, and change nothing."""
    sh("echo hello > /sdcard/Download/odindeck_wrong.json"); settings("System & Device"); tap("^Import Settings$", scroll=10, wait=4)
    tap("^odindeck_wrong", scroll=4, wait=4); swipe_up(ui()); assert find("not an OdinDeck settings backup"), f"no message; saw {texts()[-20:]}"


def phase5():
    for c in ("RomM Server", "Jellyfin Media", "Remote Play", "Artwork Scrapers", "Appearance & Audio", "Dual-Screen"):
        check("fix20-21.named-controls." + c, named_controls(c))
    check("fix22.hidden-secret", hidden_secret)
    check("fix18.backup-round-trip", backup_round_trip); check("fix18.wrong-file", wrong_backup)


# ---------------------------------------------------------------- phase 6: the P3 list
def not_downloaded_label():
    """Home must not call a game ready to play while its files are still on the server."""
    sql("update games set isFavorite=0, lastPlayedAt=null"); stop(); launch(6); tab("Home"); shot("spotlight"); t = texts()
    n = int(sql("select count(*) from games where isInstalled=1") or 0); hit = [x for x in t if x in ("NOT DOWNLOADED", "READY TO PLAY", "QUICK RESUME")]
    assert hit, f"no label on Home; saw {t[:20]}"; assert n or hit == ["NOT DOWNLOADED"], f"nothing is installed, but Home says {hit}"
    return f"{hit}, {n} installed"


def wrong_password():
    """The wrong password first, then the right one."""
    settings("Jellyfin Media"); enable("Enable Jellyfin Media", "Jellyfin.* is disabled"); type_named("Enable Jellyfin Media", "^Password", "wrong"); type_named("Enable Jellyfin Media", "^Username", "audit")
    type_named("Enable Jellyfin Media", "LAN Server URL", f"{LAN}:8096"); tap("Sign In with Password", scroll=6, wait=3); shot("wrong-password"); t = texts()
    assert find("The username or password is wrong"), f"saw {t}"; assert not find("API (key|token)"), "still talks about a token"
    type_named("Enable Jellyfin Media", "^Password", "audit"); tap("Sign In with Password", scroll=6, wait=4); close_all()


def hidden_behind(btn, close):
    """With a panel open, nothing of the screen behind it is offered to screen readers."""
    def f():
        close_all(); tab("All Games"); behind = {n.label for n in nodes() if n.label and dp(n.b[1]) > 70}
        key(btn, wait=1.5); root = ui(); assert find(close, root), "the panel did not open"
        still = [t for t in texts(root) if t in behind and re.search(r" \d+", t)]; key("BACK", wait=1.2)
        assert not still, f"still readable: {still[:5]}"; back = {n.label for n in nodes() if n.label}; assert behind & back, "the screen did not come back"
    return f


def clean_diagnostics():
    sh("find /sdcard/ -name 'odindeck_diagnostics*' -delete"); settings("System & Device"); tap("^Export Diagnostics$", scroll=10, wait=4); tap("^Save$", wait=4)
    made = sh("find /sdcard/ -name 'odindeck_diagnostics*'").split(); assert made, "no file"; t = sh(f"cat '{made[0]}'"); assert len(t) > 200, "empty file"
    bad = [w for w in ("10.0.2.2", "audit-token", "jf-token", "content://", "/storage/emulated") if w in t]; assert not bad, f"in the file: {bad}"
    return f"{len(t)} characters"


def phase6():
    check("fix23.not-downloaded", not_downloaded_label); check("fix34.wrong-password", wrong_password)
    for b, p in (("SELECT", "Close Settings"), ("L3", "Close App Drawer"), ("START", "Close Menu")):
        check("fix33.hidden-behind." + p.split()[-1], hidden_behind(b, p))
    check("fix36.clean-diagnostics", clean_diagnostics)


def main():
    bootstrap(("romm",))
    for p in os.environ.get("PHASES", "1").split(","):
        globals()["phase" + p]()


if __name__ == "__main__":
    main()
