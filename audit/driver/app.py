"""Checks made against the app's own database: sync data loss, stuck downloads, migrations and themes."""
import glob, sqlite3, sys
import faults
from common import *


def counts():
    return dict(l.split("|") for l in sql("select sourceType, count(*) from games group by 1").split("\n") if "|" in l)


def prune(fault, match=r"^/api/roms"):
    """A sync that hits a server fault must keep the library that was already there."""
    def f():
        mock(clear=True); settings("RomM Server"); tap("^Sync Now$", scroll=8, wait=12); a = counts()
        assert int(a.get("ROMM", 0)) > 0, f"no RomM games before the test: {a}"
        mock(clear_log=True, rules=[{"match": match, **faults.FAULTS[fault]}]); before = pid(); said = []
        try:
            tap("^Sync Now$", scroll=8, wait=0)
            for _ in range(16 if fault == "slow" else 9):
                said += [t for t in texts() if re.search(faults.ERR + "|sync(ed| complete)", t, re.I) and t not in said]
            to_top(); said += [t for t in texts() if re.search(faults.ERR, t, re.I) and t not in said]
            shot(f"prune-{fault}"); hits = len([e for e in mock_log() if re.search(match, e["path"])])
        finally:
            mock(clear=True)
        alive(before); b = counts(); record("prune", fault=fault, match=match, before=a, after=b, said=said[:5], hits=hits)
        if not hits:
            raise Skip("the fault was not reached")
        assert int(b.get("ROMM", 0)) >= int(a["ROMM"]), f"games before {a}, after {b}; app said {said[:4]}"
        return f"games kept {b}; app said {said[:4] or 'NOTHING'}"
    return f


def tasks():
    return sql("select status, bytesDownloaded, gameTitle from download_tasks")


def clear_tasks():
    mock(clear=True); stop(); sql("delete from download_tasks"); sh(f"rm -rf /data/data/{PKG}/files/download_staging"); launch(6)


def stuck(kind):
    """Interrupt a download, reopen the app, wait, then press Download again as a user would."""
    def f():
        clear_tasks(); mock(clear_log=True, rules=[{"match": "/content/", "rate": 60_000}])
        open_game(installed=False); start_download(5); a = tasks()
        assert "DOWNLOADING" in a, f"download did not start: {a}"
        if kind == "force-stop":
            stop()
        elif kind == "crash":
            sh(f"am crash {PKG}"); time.sleep(3); health()  # this one is ours
        else:
            sh(f"kill -9 {pid()}"); time.sleep(1)
        mock(clear=True, clear_log=True); launch(6); time.sleep(75); b = tasks()
        if "COMPLETED" not in b:
            print(f"jobs after {kind}:", sh(f"dumpsys jobscheduler {PKG} | grep -vE '^ *$' | head -150"), flush=True)
        tab("Downloads"); shot(f"stuck-{kind}-downloads"); seen = texts()
        if "COMPLETED" in b or not b:
            return f"resumed by itself: {b}"
        open_game(installed=False); start_download(25); c = tasks(); shot(f"stuck-{kind}-pressed")
        reqs = [(e["status"], e["path"][:50]) for e in mock_log() if "/content/" in e["path"]]
        assert "COMPLETED" in c, f"before {a!r}; 75s after reopening {b!r}; after pressing Download again {c!r}; requests {reqs}; Downloads tab {seen[8:30]}"
        return f"needed a second press; {b!r} then {c!r}"
    return f


def migrate(v):
    """Install a database made from the committed version-v schema, open the app, and check that rows survive."""
    def f():
        spec = json.load(open(next(iter(glob.glob(f"android/app/schemas/*/{v}.json")))))["database"]
        path = OUT / f"v{v}.db"; path.unlink(missing_ok=True); c = sqlite3.connect(path)
        for e in spec["entities"]:
            c.execute(e["createSql"].replace("${TABLE_NAME}", e["tableName"]))
            for i in e.get("indices", []):
                c.execute(i["createSql"].replace("${TABLE_NAME}", e["tableName"]))
        for q in spec["setupQueries"]:
            c.execute(q)

        def row(table, **kw):
            fs = next(e for e in spec["entities"] if e["tableName"] == table)["fields"]
            vals = {x["columnName"]: kw.get(x["columnName"], 0 if x["affinity"] in ("INTEGER", "REAL") else "x") for x in fs if x.get("notNull") or x["columnName"] in kw}
            c.execute(f"insert into {table} ({','.join('`' + k + '`' for k in vals)}) values ({','.join('?' * len(vals))})", list(vals.values()))
        c.execute("PRAGMA foreign_keys=OFF")
        plat = next(e for e in spec["entities"] if e["tableName"] == "platforms")["fields"][0]["columnName"]
        row("platforms", **{plat: "gba", "slug": "gba", "name": "Game Boy Advance"})
        for i in range(20):
            row("games", id=f"old{i}", remoteId=str(900 + i), platformId="gba", platformSlug="gba", sourceType="LOCAL", title=f"Kept Game {i}",
                sortTitle=f"kept {i}", fileName=f"kept{i}.gba", controllerSupport="FULL", isFavorite=int(i == 3), playtimeSeconds=3600)
        c.execute(f"PRAGMA user_version={v}"); c.commit(); c.close()
        stop(); sh(f"rm -f {DB}*"); adb("push", str(path), DB); u = sh(f"stat -c %u /data/data/{PKG}").strip()
        sh(f"chown {u}:{u} {DB}; chmod 660 {DB}; restorecon {DB}"); launch(8)
        got = sql("select count(*), sum(isFavorite), sum(playtimeSeconds) from games where id like 'old%'"); ver = sql("PRAGMA user_version")
        assert pid() and got == "20|1|72000", f"v{v}: rows after migration {got!r}, version {ver}"; tab("All Games"); shot(f"migrated-v{v}")
        return f"v{v} -> v{ver}, rows and favourites kept"
    return f


THEMES = ["Dark", "OLED Black", "Dynamic Console", "Synthwave Neon", "Crimson Samurai", "Emerald Deck", "Solar Forge", "Nord Aurora",
          "Famicom Classic", "Obsidian Stealth", "Light"]


def theme(name):
    def f():
        before = pid(); settings("Appearance & Audio"); to_top(); tap(f"^{name}$", scroll=16, wait=2); shot(f"theme-{name}-settings"); close_all()
        for t in ("Home", "All Games", "Systems"):
            tab(t); shot(f"theme-{name}-{t}")
        alive(before)
    return f


def main():
    bootstrap(("romm",))
    for k in ("500", "429", "401", "malformed", "dropped", "slow"):
        check(f"sync-keeps-library.roms.{k}", prune(k))
    check("sync-keeps-library.roms.500-again", prune("500"))
    check("sync-keeps-library.platforms.500", prune("500", r"^/api/platforms"))
    for k in ("killed", "crash", "force-stop"):
        check(f"download-interrupted.{k}", stuck(k)); health()
    check("download-interrupted.force-stop-again", stuck("force-stop")); clear_tasks()
    for t in THEMES:
        check("theme." + t, theme(t))
    for v in (1, 2, 3, 4, 5):
        check(f"migration.v{v}", migrate(v))


if __name__ == "__main__":
    main()
