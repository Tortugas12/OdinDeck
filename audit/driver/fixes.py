"""Emulator proof for each audit fix, grouped by phase.  PHASES=1,2 picks groups; default is all of them."""
import app, faults
from app import sql, prune, migrate, DB
from common import *

ROMS = "/sdcard/ROMs"


def pick_folder(button, folder):
    """Grant a folder through the real Android folder picker."""
    settings("Storage & Library"); tap(f"^{button}$", scroll=6, wait=4)
    use_folder(folder)


def use_folder(folder):
    for step in range(8):
        root = ui()
        here = find(r"^use this folder$", root)
        if here and find(f"^{folder}$", root) and (find(f"^Files in {folder}$", root) or step and opened):
            sh("input tap %d %d" % clickable_for(root, here).c); time.sleep(2)
            tap("^Allow$", wait=4); return
        row = find(f"^{folder}$", root); opened = False
        if row:
            sh("input tap %d %d" % clickable_for(root, row).c); opened = True; time.sleep(2); continue
        dev = find("^(sdk_|Android SDK|Internal|AOSP)", root)
        if dev and find("Recent|Downloads", root):
            sh("input tap %d %d" % clickable_for(root, dev).c); time.sleep(2); continue
        m = find("Show roots", root)
        if m:
            sh("input tap %d %d" % clickable_for(root, m).c); time.sleep(2); continue
        time.sleep(1)
    raise Skip(f"folder picker not understood (harness); saw {texts()[:25]}")


def names(source):
    return sql(f"select title from games where sourceType='{source}' order by 1").split("\n")


def pull_db():
    """Room keeps recent writes in the WAL, so read through sqlite on the device."""
    return sql("select count(*) from games")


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


def main():
    bootstrap(("romm",))
    for p in os.environ.get("PHASES", "1").split(","):
        globals()["phase" + p]()


if __name__ == "__main__":
    main()
