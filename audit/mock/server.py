#!/usr/bin/env python3
"""Fake backends for the OdinDeck emulator audit. All data is made up.

One process serves every service, routed by path, on each service's usual port.
Control:  POST /__ctl {"size": 2000, "rules": [{"match": "regex", "status": 500, "delay": 1.5,
          "drop": true, "truncate": 1000, "garbage": true, "times": 3}], "clear": true, "app_ids": false}
          GET /__log  -> requests seen (method, port, path, status, auth present, body prefix)
"""
import argparse, hashlib, json, os, re, ssl, struct, subprocess, sys, tempfile, threading, time, zlib
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.parse import parse_qs, unquote, urlparse

PORTS = {"romm": 8080, "jellyfin": 8096, "seerr": 5055, "redump": 8765,
         "playnite": 47995, "apollo_info": 47989, "apollo": 47990, "usbanywhere": 3242}
TICKS = 10_000_000
PLATFORMS = [("snes", "Super Nintendo", ".sfc"), ("psx", "PlayStation", ".chd"), ("gba", "Game Boy Advance", ".gba"),
             ("n64", "Nintendo 64", ".z64"), ("ps2", "PlayStation 2", ".iso"), ("nds", "Nintendo DS", ".nds"),
             ("dc", "Dreamcast", ".chd"), ("psp", "PSP", ".iso"), ("genesis", "Sega Genesis", ".md"),
             ("switch", "Nintendo Switch", ".nsp")]
ADJ = "Crystal Iron Neon Silent Lunar Turbo Hidden Golden Frozen Rogue Solar Phantom".split()
NOUN = "Voyager Circuit Kingdom Racer Labyrinth Drifter Arena Garden Outpost Legends Harbor Machine".split()

S = {"size": 50, "rules": [], "requests": {}, "trash": 3, "played": {}, "saves": {}, "qc": {}, "app_ids": True}
LOG, LOCK, MEDIA = [], threading.Lock(), None


def title(i):
    base = f"{ADJ[i % 12]} {NOUN[(i // 12) % 12]} {i}"
    # deliberate layout stressors
    if i % 41 == 7:
        return base + ": The Extraordinarily Long Subtitle of the Definitive Anniversary Collector's Edition"
    if i % 41 == 11:
        return "ゼロの物語 " + base
    if i % 41 == 13:
        return "مغامرة " + base
    if i % 41 == 17:
        return base + " & <Friends> \"100%\" / 🎮"
    return base


def png(seed, w, h):
    d = hashlib.md5(str(seed).encode()).digest()
    rows = b"".join(b"\0" + bytes((d[0] ^ (y * 255 // h) & 255, d[1], (d[2] + y * 90 // h) & 255)) * w for y in range(h))
    def chunk(t, b):
        return struct.pack(">I", len(b)) + t + b + struct.pack(">I", zlib.crc32(t + b))
    return b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", w, h, 8, 2, 0, 0, 0)) + \
        chunk(b"IDAT", zlib.compress(rows, 1)) + chunk(b"IEND", b"")


def rom_bytes(i):
    return hashlib.sha256(f"rom{i}".encode()).digest() * (32 * 1024 if i % 10 else 512 * 1024)  # 1 MB / 16 MB


def rom(i, base):
    p = i % len(PLATFORMS)
    slug, _, ext = PLATFORMS[p]
    data_len = 32 * (32 * 1024 if i % 10 else 512 * 1024)
    fs = re.sub(r'[<>:"/\\|?*]', "_", title(i)) + ext
    r = {"id": i, "platform_id": p + 1, "platform_slug": slug, "name": title(i), "fs_name": fs,
         "fs_size_bytes": data_len, "summary": ("A made-up game used for testing. " * (1 + i % 12)).strip(),
         "files": [{"id": i * 10, "file_name": fs, "file_size_bytes": data_len}],
         "updated_at": "2026-12-01T00:00:00Z"}
    if i % 7 != 3:  # some games have no artwork
        r["url_cover"] = f"{base}/covers/{i}.png"
    return r


def jf_item(iid):
    kind, _, rest = iid.partition("-")
    n = [int(x) for x in rest.split("-") if x.isdigit()]
    pos = S["played"].get(iid, {})
    ud = {"PlaybackPositionTicks": pos.get("pos", 0), "Played": pos.get("played", False),
          "PlayedPercentage": pos.get("pos", 0) / (60 * TICKS) * 100}
    it = {"Id": iid, "Overview": "Synthetic media item. " * 6, "Genres": ["Drama", "Sci-Fi"], "UserData": ud,
          "ImageTags": {"Primary": "x"}, "BackdropImageTags": ["x"], "ProductionYear": 1980 + n[0] % 45,
          "CommunityRating": 5 + n[0] % 5}
    if kind == "movie":
        it.update(Name=title(n[0]), Type="Movie", RunTimeTicks=60 * TICKS, ProviderIds={"Tmdb": str(1000 + n[0])},
                  MediaSources=[source(iid)])
    elif kind == "series":
        it.update(Name="Series " + title(n[0]), Type="Series", ProviderIds={"Tmdb": str(5000 + n[0])})
    elif kind == "season":
        it.update(Name=f"Season {n[1]}", Type="Season", SeriesId=f"series-{n[0]}", IndexNumber=n[1])
    elif kind == "ep":
        it.update(Name=f"Episode {n[2]}: {title(n[2] + n[0])}", Type="Episode", SeriesId=f"series-{n[0]}",
                  SeriesName="Series " + title(n[0]), SeasonId=f"season-{n[0]}-{n[1]}", ParentIndexNumber=n[1],
                  IndexNumber=n[2], RunTimeTicks=60 * TICKS, MediaSources=[source(iid)])
    return it


def source(iid):
    return {"Id": "src-" + iid, "Container": "mp4", "SupportsDirectPlay": True, "SupportsDirectStream": True,
            "SupportsTranscoding": True, "RunTimeTicks": 60 * TICKS, "Size": os.path.getsize(MEDIA) if MEDIA else 0,
            "MediaStreams": [
                {"Index": 0, "Type": "Video", "Codec": "h264"},
                {"Index": 1, "Type": "Audio", "Codec": "aac", "Language": "eng", "DisplayTitle": "English AAC", "IsDefault": True},
                {"Index": 2, "Type": "Subtitle", "Codec": "srt", "Language": "eng", "DisplayTitle": "English SRT", "IsExternal": True},
                {"Index": 3, "Type": "Subtitle", "Codec": "srt", "Language": "spa", "DisplayTitle": "Spanish SRT", "IsExternal": True}]}


def media_result(i, tv, base):
    st = [1, 2, 3, 4, 5][i % 5]
    r = {"id": (5000 if tv else 1000) + i, "mediaType": "tv" if tv else "movie", "overview": "Synthetic listing. " * 8,
         "posterPath": None if i % 9 == 4 else f"{base}/covers/m{i}.png", "backdropPath": f"{base}/covers/wide{i}.png",
         "voteAverage": 6.5, "genreIds": [18]}
    r["name" if tv else "title"] = title(i)
    r["firstAirDate" if tv else "releaseDate"] = f"{1990 + i % 35}-05-01"
    if st > 1:
        r["mediaInfo"] = {"id": i, "tmdbId": r["id"], "mediaType": r["mediaType"], "status": st}
    return r


def seerr_request(i):
    st = S["requests"].get(i, {}).get("status", [1, 2, 3, 5][i % 4])
    tv = bool(i % 2)
    m = {"id": i, "tmdbId": (5000 if tv else 1000) + i, "mediaType": "tv" if tv else "movie", "status": 3 if st == 2 else 2}
    if st == 2:
        m["downloadStatus"] = [{"title": title(i), "size": 4_000_000_000, "sizeLeft": 1_500_000_000,
                                "status": "downloading", "timeLeft": "00:12:30"}]
    return {"id": i, "status": st, "type": m["mediaType"], "createdAt": "2026-12-20T00:00:00.000Z",
            "updatedAt": "2026-12-21T00:00:00.000Z", "requestedBy": {"id": 1, "displayName": "Test User"}, "media": m}


def catalog_game(i):
    return {"catalog_id": 1, "catalog_name": "Synthetic Catalog", "info_hash": f"{i:040x}", "system_slug": PLATFORMS[i % 10][0],
            "game_group": title(i), "region": ["USA", "Europe", "Japan"][i % 3], "disc_count": 1 + i % 3,
            "total_size": 700_000_000 * (1 + i % 3), "status": ["available", "queued", "downloading", "completed"][i % 4],
            "in_library": i % 5 == 0, "file_indices": [i],
            "discs": [{"file_index": i, "filename": title(i) + ".chd", "clean_title": title(i), "size_bytes": 700_000_000}]}


class H(BaseHTTPRequestHandler):
    protocol_version = "HTTP/1.1"
    status = 0

    def log_message(self, *a):
        pass

    def out(self, code, body=b"", ctype="application/json", extra=None):
        if not isinstance(body, bytes):
            body = json.dumps(body).encode()
        self.status = code
        rule = getattr(self, "rule", None) or {}
        if rule.get("garbage"):
            body = b'{"items": [ this is not json'
        self.send_response(code)
        self.send_header("Content-Type", ctype)
        self.send_header("Content-Length", str(len(body)))
        for k, v in (extra or {}).items():
            self.send_header(k, v)
        self.end_headers()
        if self.command != "HEAD":
            cut = rule.get("truncate")
            if cut is not None and cut < len(body):
                self.wfile.write(body[:cut]); self.wfile.flush(); self.close_connection = True
                self.connection.shutdown(2)
                return
            rate = rule.get("rate")
            if rate:
                for o in range(0, len(body), max(1, rate // 10)):
                    self.wfile.write(body[o:o + max(1, rate // 10)]); time.sleep(0.1)
            else:
                self.wfile.write(body)

    def ranged(self, data, ctype="application/octet-stream"):
        m = re.match(r"bytes=(\d+)-(\d*)", self.headers.get("Range", ""))
        extra = {"Accept-Ranges": "bytes", "ETag": '"%s"' % hashlib.md5(data[:4096]).hexdigest()}
        if not m:
            return self.out(200, data, ctype, extra)
        a, b = int(m[1]), int(m[2]) if m[2] else len(data) - 1
        if a >= len(data):
            return self.out(416, b"", ctype, {"Content-Range": f"bytes */{len(data)}"})
        b = min(b, len(data) - 1)
        extra["Content-Range"] = f"bytes {a}-{b}/{len(data)}"
        self.out(206, data[a:b + 1], ctype, extra)

    def handle_any(self):
        u = urlparse(self.path)
        path, q = unquote(u.path), {k: v[0] for k, v in parse_qs(u.query).items()}
        raw = self.rfile.read(int(self.headers.get("Content-Length") or 0))
        port = self.server.server_address[1]
        self.rule = None
        try:
            if path == "/__ctl":
                return self.control(json.loads(raw or b"{}"))
            if path == "/__log":
                with LOCK:
                    return self.out(200, list(LOG))
            for r in S["rules"]:
                if r.get("times", 1) != 0 and re.search(r["match"], path):
                    if "times" in r:
                        r["times"] -= 1
                    self.rule = r
                    break
            if self.rule:
                time.sleep(self.rule.get("delay", 0))
                if self.rule.get("drop"):
                    self.close_connection = True
                    self.connection.shutdown(2)
                    return
                if self.rule.get("status"):
                    return self.out(self.rule["status"], {"detail": "injected fault"})
            body = json.loads(raw) if raw[:1] in (b"{", b"[") else {}
            self.route(self.command, path, q, body, raw, "http://" + self.headers.get("Host", "10.0.2.2"))
        except (BrokenPipeError, ConnectionResetError):
            self.close_connection = True
        finally:
            if not path.startswith("/__"):
                with LOCK:
                    LOG.append({"t": round(time.time(), 2), "m": self.command, "port": port, "path": self.path[:300],
                                "status": self.status, "auth": bool(self.headers.get("Authorization") or self.headers.get("X-Api-Key")),
                                "range": self.headers.get("Range"), "body": raw[:600].decode("latin1")})
                    del LOG[:-20000]

    do_GET = do_POST = do_DELETE = do_HEAD = do_PUT = handle_any

    def control(self, c):
        with LOCK:
            if c.get("clear"):
                S["rules"] = []
            S["rules"] += c.get("rules", [])
            if "size" in c:
                S["size"] = c["size"]
            if "app_ids" in c:
                S["app_ids"] = c["app_ids"]
            if c.get("clear_log"):
                LOG.clear()
        self.out(200, {"size": S["size"], "rules": S["rules"]})

    def route(self, m, p, q, b, raw, base):
        n, page = S["size"], int(q.get("page", 1))
        g = lambda rx: re.fullmatch(rx, p)
        # ---- images and generic
        if p.startswith("/covers/") or g(r"/Items/.+/Images/.+") or p.startswith("/api/v1/covers/"):
            wide = "wide" in p or "Backdrop" in p
            return self.out(200, png(p, *((1280, 720) if wide else (420, 600))), "image/png")
        # ---- RomM
        if p == "/api/users/me":
            return self.out(200, {"id": 1, "username": "audit", "role": "admin"})
        if p == "/api/client-tokens/exchange":
            return self.out(200, {"raw_token": "audit-token"}) if b.get("code") == "12345678" else self.out(401, {"detail": "bad code"})
        if p == "/api/platforms":
            return self.out(200, [{"id": k + 1, "slug": s, "fs_slug": s, "name": nm, "rom_count": len(range(k, n, 10))}
                                  for k, (s, nm, _) in enumerate(PLATFORMS)])
        if p == "/api/roms":
            ids = [i for i in range(n) if str(i % 10 + 1) == q.get("platform_ids", str(i % 10 + 1))]
            lim, off = int(q.get("limit", 100)), int(q.get("offset", 0))
            return self.out(200, {"items": [rom(i, base) for i in ids[off:off + lim]], "total": len(ids), "limit": lim, "offset": off})
        if x := g(r"/api/roms/(\d+)/content/.+"):
            return self.ranged(rom_bytes(int(x[1])))
        if x := g(r"/api/roms/(\d+)"):
            return self.out(200, rom(int(x[1]), base))
        if p == "/api/devices":
            return self.out(200, {"id": "device-1", "name": b.get("name", "")})
        if p == "/api/sync/negotiate":
            acts = ["upload", "download", "conflict", "noop"]
            return self.out(200, {"session_id": "s1", "decisions": [
                {"rom_id": s["rom_id"], "slot": s.get("slot", "autosave"), "action": acts[s["rom_id"] % 4], "save_id": s["rom_id"]}
                for s in b.get("saves", [])]})
        if p == "/api/saves" and m == "GET":
            r = int(q.get("rom_id", 0))
            return self.out(200, [{"id": r, "rom_id": r, "slot": q.get("slot", "autosave"), "updated_at": "2026-12-01T00:00:00Z"}])
        if p == "/api/saves":
            return self.out(200, {"id": 1, "rom_id": int(q.get("rom_id", 0)), "file_size_bytes": len(raw)})
        if g(r"/api/saves/\d+/content"):
            return self.out(200, b"SAVE" * 2048, "application/octet-stream")
        if g(r"/api/saves/\d+/downloaded") or g(r"/api/sync/sessions/.+/complete"):
            return self.out(200, {})
        if p == "/api/firmware":
            fw = []
            for i, nm in enumerate(["scph5501.bin", "gba_bios.bin", "dc_boot.bin", "bios7.bin"]):
                d = nm.encode() * 1000
                fw.append({"id": i + 1, "file_name": nm, "file_size_bytes": len(d), "md5_hash": hashlib.md5(d).hexdigest(),
                           "is_verified": i % 2 == 0, "platform_id": [2, 3, 7, 6][i], "platform_slug": ["psx", "gba", "dc", "nds"][i]})
            return self.out(200, [f for f in fw if q.get("platform_id") in (None, str(f["platform_id"]))])
        if x := g(r"/api/firmware/\d+/content/(.+)"):
            return self.ranged(x[1].encode() * 1000)
        # ---- Redump Importer
        if p == "/api/health":
            return self.out(200, {"status": "ok", "version": "1.4.1"})
        if p == "/api/auth/me":
            return self.out(200, {"id": 1, "username": "audit", "role": "admin", "permissions": {"download": True, "trash": True}})
        if p == "/api/catalogs":
            return self.out(200, [{"id": k + 1, "name": nm, "system_slug": s, "total_files": n} for k, (s, nm, _) in enumerate(PLATFORMS)])
        if p == "/api/catalog/search":
            ids = [i for i in range(n) if q.get("system", "") in ("", PLATFORMS[i % 10][0]) and q.get("q", "").lower() in title(i).lower()
                   and title(i).upper().startswith(q.get("letter", "").upper().replace("#", ""))]
            sz = int(q.get("page_size", 30))
            return self.out(200, {"items": [catalog_game(i) for i in ids[(page - 1) * sz:page * sz]], "total": len(ids), "page": page,
                                  "page_size": sz, "total_pages": max(1, -(-len(ids) // sz)), "available_regions": ["USA", "Europe", "Japan"]})
        if p == "/api/catalog/live-status":
            return self.out(200, {"torrents": {f"{i:040x}": {"name": title(i), "progress_pct": (time.time() * (i + 1)) % 100,
                                  "download_speed": 5_000_000, "seeds": 9, "peers": 3, "eta_seconds": 600,
                                  "state": ["downloading", "stalledDL", "uploading"][i % 3], "ratio": 0.4} for i in range(min(n, 6))}})
        if p.startswith("/api/catalog/"):
            return self.out(200, {"stopped": True, "cancelled": True})
        if p == "/api/trash":
            if m == "DELETE":
                d, S["trash"] = S["trash"], 0
                return self.out(200, {"deleted": d})
            return self.out(200, [{"id": f"t{i}", "display_name": title(i), "system_slug": "psx", "size_bytes": 700_000_000,
                                   "deleted_at": "2026-12-20T00:00:00Z", "time_remaining": "6 days", "can_restore": i != 1}
                                  for i in range(S["trash"])])
        if g(r"/api/trash/.+/restore"):
            S["trash"] = max(0, S["trash"] - 1)
            return self.out(200, {"romm_scan_status": "queued"})
        # ---- Seerr
        if p == "/api/v1/status":
            return self.out(200, {"version": "2.5.0"})
        if p == "/api/v1/auth/me":
            return self.out(200, {"id": 1, "displayName": "Audit", "permissions": 2})
        if p.startswith("/api/v1/discover/") or p == "/api/v1/search":
            tv, total = "/tv" in p, min(n, 400)
            ids = [i for i in range(total) if q.get("query", "").lower() in title(i).lower()]
            return self.out(200, {"page": page, "totalPages": max(1, -(-len(ids) // 20)), "totalResults": len(ids),
                                  "results": [media_result(i, tv or ("trending" in p or "search" in p) and i % 2 == 1, base)
                                              for i in ids[(page - 1) * 20:page * 20]]})
        if x := g(r"/api/v1/(movie|tv)/(\d+)"):
            tv = x[1] == "tv"
            r = media_result(int(x[2]) % 1000, tv, base) | {"id": int(x[2]), "genres": [{"id": 18, "name": "Drama"}], "runtime": 101}
            if tv:
                r["seasons"] = [{"id": s, "seasonNumber": s, "name": f"Season {s}", "episodeCount": 8} for s in range(1, 9)]
                r["numberOfSeasons"] = 8
            return self.out(200, r)
        if p == "/api/v1/request":
            if m == "POST":
                S["requests"][900] = {"status": 1}
                return self.out(201, seerr_request(900))
            want = {"pending": (1,), "approved": (2,), "processing": (2,), "available": (5,)}.get(q.get("filter"))
            rs = [r for r in map(seerr_request, [*range(min(n, 40)), *([900] if 900 in S["requests"] else [])])
                  if (want is None or r["status"] in want) and r["status"]]
            t, s = int(q.get("take", 30)), int(q.get("skip", 0))
            return self.out(200, {"pageInfo": {"results": len(rs), "pages": max(1, -(-len(rs) // t))}, "results": rs[s:s + t]})
        if x := g(r"/api/v1/request/(\d+)(?:/(approve|decline))?"):
            S["requests"][int(x[1])] = {"status": {"approve": 2, "decline": 3, None: 0}[x[2]]}
            return self.out(204) if m == "DELETE" else self.out(200, seerr_request(int(x[1])))
        # ---- Playnite Bridge
        if p == "/api/v1/pair":
            ok = b.get("code") == "123456"
            return self.out(200 if ok else 403, {"ok": ok, "token": "pc-token" if ok else "", "port": 47995, "lanIp": "10.0.2.2",
                                                 "hostName": "AUDIT-PC", "macAddress": "02:00:00:00:00:01", "error": "" if ok else "Invalid code"})
        if p == "/api/v1/health":
            return self.out(200, {"status": "ok", "playniteVersion": "10.34", "gameCount": min(n, 300)})
        if p == "/api/v1/games":
            return self.out(200, [{"id": f"00000000-0000-0000-0000-{i:012d}", "name": "PC " + title(i), "isInstalled": i % 2 == 0,
                                   "source": ["Steam", "GOG", "Epic"][i % 3], "playtimeSeconds": i * 600, "hasCover": i % 4 != 0,
                                   "controllerSupport": ["FULL", "PARTIAL", "UNKNOWN"][i % 3]} for i in range(min(n, 300))])
        if p.startswith("/api/v1/games/") or p.startswith("/api/v1/input/"):
            return self.out(200, {"ok": True, "message": "ok"})
        # ---- Apollo / USB Anywhere
        if p == "/serverinfo":
            return self.out(200, b'<?xml version="1.0"?><root status_code="200"><hostname>AUDIT-PC</hostname>'
                                 b"<uniqueid>AUDIT0123456789</uniqueid><currentgame>0</currentgame></root>", "application/xml")
        if p == "/api/login":
            return self.out(200, {"status": True}, extra={"Set-Cookie": "auth=audit; Path=/"})
        if p == "/api/apps":
            return self.out(200, {"host_uuid": "AUDIT0123456789", "host_name": "AUDIT-PC",
                                  "apps": [{"uuid": f"APP-{i}", "name": nm} | ({"id": str(i)} if S["app_ids"] else {}) for i, nm in enumerate(["Desktop", "Steam Big Picture", "Playnite"])]})
        # ---- Jellyfin
        user = {"AccessToken": "jf-token", "ServerId": "srv", "User": {"Id": "u1", "Name": "audit"}}
        if p == "/System/Info/Public":
            return self.out(200, {"ServerName": "Audit Jellyfin", "Version": "10.11.0", "Id": "srv"})
        if p == "/Users/AuthenticateByName":
            return self.out(200, user) if b.get("Pw") == "audit" else self.out(401, {})
        if p == "/QuickConnect/Initiate":
            S["qc"] = {"t": time.time()}
            return self.out(200, {"Secret": "sec", "Code": "424242", "Authenticated": False})
        if p == "/QuickConnect/Connect":  # auto-approves after 8 seconds
            return self.out(200, {"Secret": "sec", "Code": "424242", "Authenticated": time.time() - S["qc"].get("t", 1e12) > 8})
        if p == "/Users/AuthenticateWithQuickConnect":
            return self.out(200, user)
        lst = lambda ids, total=None: self.out(200, {"Items": [jf_item(i) for i in ids], "TotalRecordCount": total if total is not None else len(ids)})
        nm, ns = min(n, 3000), min(n, 300) // 3
        if g(r"/Users/\w+/Views"):
            return self.out(200, {"Items": [{"Id": "v1", "Name": "Movies", "Type": "CollectionFolder", "CollectionType": "movies"},
                                            {"Id": "v2", "Name": "Shows", "Type": "CollectionFolder", "CollectionType": "tvshows"}], "TotalRecordCount": 2})
        if g(r"/Users/\w+/Items/Resume"):
            for k in range(min(nm, 4)):
                S["played"].setdefault(f"movie-{k}", {"pos": 20 * TICKS})
            return lst([k for k, v in S["played"].items() if v.get("pos") and not v.get("played")][:int(q.get("Limit", 20))])
        if p == "/Shows/NextUp":
            return lst([f"ep-{s}-1-2" for s in range(min(ns, 8))])
        if g(r"/Users/\w+/Items"):
            t, term = q.get("IncludeItemTypes", ""), q.get("SearchTerm", "").lower()
            ids = ([f"movie-{i}" for i in range(nm)] if "Movie" in t or not t else []) + ([f"series-{i}" for i in range(ns)] if "Series" in t or not t else [])
            if term:
                ids = [i for i in ids if term in jf_item(i)["Name"].lower()]
            a, l = int(q.get("StartIndex", 0)), int(q.get("Limit", 100))
            return lst(ids[a:a + l], len(ids))
        if x := g(r"/Users/\w+/PlayedItems/(.+)"):
            S["played"][x[1]] = {"played": m == "POST", "pos": 0}
            return self.out(200, jf_item(x[1])["UserData"])
        if x := g(r"/Users/\w+/Items/([^/]+)"):
            return self.out(200, jf_item(x[1]))
        if x := g(r"/Shows/series-(\d+)/Seasons"):
            return lst([f"season-{x[1]}-{s}" for s in (1, 2, 3)])
        if x := g(r"/Shows/series-(\d+)/Episodes"):
            seas = [int(q["SeasonId"].split("-")[-1])] if q.get("SeasonId") else [1, 2, 3]
            return lst([f"ep-{x[1]}-{s}-{e}" for s in seas for e in range(1, 9)])
        if x := g(r"/Items/([^/]+)/PlaybackInfo"):
            return self.out(200, {"PlaySessionId": "ps-" + x[1], "MediaSources": [source(x[1])]})
        if x := g(r"/MediaSegments/(.+)"):
            return self.out(200, {"Items": [{"Id": "a", "ItemId": x[1], "Type": "Intro", "StartTicks": 3 * TICKS, "EndTicks": 12 * TICKS},
                                            {"Id": "b", "ItemId": x[1], "Type": "Outro", "StartTicks": 50 * TICKS, "EndTicks": 60 * TICKS}]})
        if p.startswith("/Sessions/Playing"):
            if b.get("ItemId"):
                S["played"][b["ItemId"]] = {"pos": b.get("PositionTicks", 0)}
            return self.out(204)
        if "/Subtitles/" in p:
            cues = "".join(f"{i + 1}\n00:00:{i * 5:02d},000 --> 00:00:{i * 5 + 4:02d},000\nSubtitle line {i + 1}\n\n" for i in range(12))
            return self.out(200, cues.encode(), "application/x-subrip")
        if g(r"/Videos/.+/stream.*") or g(r"/Items/.+/Download"):
            if not MEDIA:
                return self.out(404, {})
            with open(MEDIA, "rb") as f:
                return self.ranged(f.read(), "video/mp4")
        if self.server.server_address[1] == PORTS["usbanywhere"]:
            return self.out(200, {"ok": True})
        self.out(404, {"detail": "mock has no route", "path": p})


class Server(ThreadingHTTPServer):
    daemon_threads = True
    allow_reuse_address = True
    request_queue_size = 256


if __name__ == "__main__":
    a = argparse.ArgumentParser()
    a.add_argument("--size", type=int, default=50)
    a.add_argument("--media")
    a.add_argument("--host", default="127.0.0.1")
    o = a.parse_args()
    S["size"], MEDIA = o.size, o.media
    for name, port in PORTS.items():
        srv = Server((o.host, port), H)
        if name == "apollo":  # Apollo's admin page is HTTPS with a self-signed certificate
            pem = tempfile.mkdtemp() + "/apollo.pem"
            subprocess.run(["openssl", "req", "-x509", "-newkey", "rsa:2048", "-nodes", "-days", "2", "-subj", "/CN=10.0.2.2",
                            "-addext", "subjectAltName=IP:10.0.2.2", "-keyout", pem, "-out", pem + ".crt"], check=True, capture_output=True)
            ctx = ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER); ctx.load_cert_chain(pem + ".crt", pem)
            srv.socket = ctx.wrap_socket(srv.socket, server_side=True, do_handshake_on_connect=False)
        threading.Thread(target=srv.serve_forever, daemon=True).start()
    print("mock ready", PORTS, flush=True)
    threading.Event().wait()
