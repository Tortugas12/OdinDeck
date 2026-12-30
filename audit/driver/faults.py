"""Network and server faults: the app must stay up, say what is wrong, and recover."""
import hashlib, shlex
from common import *

FAULTS = {"500": {"status": 500}, "401": {"status": 401}, "403": {"status": 403}, "408": {"status": 408}, "429": {"status": 429},
          "malformed": {"garbage": True}, "dropped": {"drop": True}, "slow": {"delay": 12}}
ERR = r"error|fail|could not|couldn't|unable|offline|unreachable|retry|sign in|expired|invalid|timed? ?out|unauthor|denied|too many"


def under(fault, match, screen, restart=False):
    """restart: open the app again under the fault, for pages that keep what they already loaded."""
    def f():
        mock(clear=True, clear_log=True); tab("Home")
        mock(rules=[{"match": match, **FAULTS[fault]}])
        try:
            if restart:
                relaunch()
            before = pid()
            screen(); time.sleep(14 if fault == "slow" else 4); root = ui()
            shown = [t for t in texts(root) if re.search(ERR, t, re.I)][:3]
            shot(f"fault-{fault}")
            hits = len([e for e in mock_log() if re.search(match, e["path"])])
            alive(before)
            if not hits:
                raise Skip("app made no matching request, so the fault was not exercised")
            return f"{hits} faulted requests; message: {shown or 'NONE SHOWN'}"
        finally:
            mock(clear=True)
    return f


def sync_now():
    settings("RomM Server"); tap("^Sync Now$", scroll=8, wait=3)


def open_detail():
    open_game(installed=False)


def files():
    return sh("find /sdcard/ /data/data/%s /data/media/0/Android/data/%s -type f -size +500k 2>/dev/null | grep -iv 'cache\\|dex\\|/code\\|media/0/Download/clip'" % (PKG, PKG)).split("\n")


def dl(fault_rule, action):
    """Start a throttled download, disturb it, let it finish, then compare every byte with the server's copy."""
    def f():
        sh(f"rm -rf /data/data/{PKG}/files/download_staging/* {ROMS}/*"); mock(clear=True, clear_log=True); open_detail()
        mock(rules=[{"match": "/content/", **fault_rule}]); start_download(); action(); mock(clear=True)
        end = time.time() + 120; got = None
        while time.time() < end and not got:
            time.sleep(5)
            if sql("select status from download_tasks order by createdAt desc limit 1") != "COMPLETED":
                continue  # the file is written in place, so it can exist before it is whole
            for p in filter(None, map(str.strip, files())):
                if ".part" not in p and re.search(r"\.(chd|zip|iso|bin|sfc|nes|gba|nds|cso|7z|z64|gbc?|md)$", p, re.I):
                    got = p
        reqs = [(e["status"], e["path"][:60]) for e in mock_log() if "/content/" in e["path"]]
        shot("dl-end")
        if not got:
            print("jobs:", sql("select status, bytesDownloaded, errorMessage from download_tasks"), sh(f"dumpsys jobscheduler {PKG} | grep -vE '^ *$' | head -150"), flush=True)
        assert got, f"download never completed; requests {reqs}; files {files()[:6]}; screen {texts()[:20]}"
        path = next(e["path"] for e in mock_log() if "/content/" in e["path"])
        want = hashlib.sha256(urllib.request.build_opener(urllib.request.ProxyHandler({})).open("http://127.0.0.1:8080" + path).read()).hexdigest()
        have = sh("sha256sum " + shlex.quote(got)).split()[0]; sh("rm -f " + shlex.quote(got))
        assert want == have, f"corrupted download {got}; requests {reqs}"
        return f"checksum ok; requests {reqs}"
    return f


def relaunch():
    stop(); launch(6)


def offline():
    sh("svc wifi disable; svc data disable"); time.sleep(4)


def main():
    bootstrap(("romm", "jellyfin", "seerr", "redump"))
    for k in FAULTS:
        check(f"fault.romm-sync.{k}", under(k, r"^/api/(platforms|roms)", sync_now))
        check(f"fault.jellyfin.{k}", under(k, r"^/(Users|Items|Shows)/", lambda: (tab("Videos"), key("R2", "L2")), restart=True))
        check(f"fault.discover.{k}", under(k, r"^/api/v1/|^/api/catalog", lambda: (tab("Discover"), key("R2"))))
    slow = {"rate": 200_000}
    check("download.clean", dl({}, lambda: None))
    check("download.dropped", dl({"truncate": 300_000, "times": 2}, lambda: time.sleep(4)))
    check("download.network-lost", dl(slow, lambda: (offline(), time.sleep(6), sh("svc wifi enable; svc data enable"), time.sleep(8))))
    check("download.server-500", dl({"status": 500, "times": 2}, lambda: time.sleep(6)))

    check("download.app-killed", dl(slow, relaunch))

    def offline_launch():
        offline(); relaunch(); t = texts(); shot("offline-launch"); sh("svc wifi enable; svc data enable"); time.sleep(6)
        assert t, "blank when launched offline"; return f"labels: {t[:12]}"
    check("offline.launch", offline_launch)
    json.dump(mock_log(), open(OUT / "mock-log.json", "w"))


if __name__ == "__main__":
    main()
