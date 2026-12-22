#!/usr/bin/env python3
"""
Сваля GTFS разписанията от Националната точка за достъп (НТД, sipbg.gov.bg/bgnap).

Consumption API: https://sipbg.gov.bg/bgnap/consumption/swagger/index.html
  GET /api/v1/datasets                      - всички набори (с превозвача)
  GET /api/v1/datasets/{id}/subsets         - подмножества: gtfs-static, gtfs-realtime, netex, siri...
  GET /api/v1/download/{subset_id}          - последните данни на подмножеството (ZIP за GTFS)
Удостоверяване: заглавки X-API-Key и X-API-Secret (ключ и тайна от профила в портала на НТД).

Употреба:
    NAP_API_KEY=... NAP_API_SECRET=... python3 tools/fetch_nap.py OUT_DIR [--config tools/nap_feeds.json]

Записва OUT_DIR/<име>.zip за всеки избран набор и OUT_DIR/feeds.tsv (файл, име, източник),
който tools/fetch_data.sh подава на gtfs2pack.py.
"""
import argparse
import json
import os
import re
import sys
import time
import urllib.error
import urllib.request
import zipfile

BASE = "https://sipbg.gov.bg/bgnap/consumption/api/v1"


def get(path, key, secret, binary=False, tries=3):
    req = urllib.request.Request(BASE + path, headers={
        "Accept": "application/zip, application/octet-stream, application/json",
        "User-Agent": "bebus-data/1.0",
        **({"X-API-Key": key} if key else {}),
        **({"X-API-Secret": secret} if secret else {}),
    })
    for i in range(tries):
        try:
            with urllib.request.urlopen(req, timeout=120) as r:
                data = r.read()
                return data if binary else json.loads(data.decode("utf-8"))
        except urllib.error.HTTPError as e:
            body = e.read()[:300].decode("utf-8", "replace")
            if e.code in (400, 401, 403, 404) or i == tries - 1:
                raise RuntimeError(f"{path}: HTTP {e.code} {body}") from None
        except (urllib.error.URLError, TimeoutError) as e:
            if i == tries - 1:
                raise RuntimeError(f"{path}: {e}") from None
        time.sleep(3 * (i + 1))


def slug(text):
    s = re.sub(r"[^0-9A-Za-zА-Яа-я]+", "-", text).strip("-").lower()
    return s[:40] or "feed"


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("out_dir")
    ap.add_argument("--config", default=os.path.join(os.path.dirname(os.path.abspath(__file__)), "nap_feeds.json"))
    a = ap.parse_args()
    key, secret = os.environ.get("NAP_API_KEY", ""), os.environ.get("NAP_API_SECRET", "")
    cfg = json.load(open(a.config, encoding="utf-8"))
    include = set(cfg.get("include_ids", []))
    exclude = set(cfg.get("exclude_ids", []))
    pattern = re.compile(cfg["exclude_name_regex"]) if cfg.get("exclude_name_regex") else None
    os.makedirs(a.out_dir, exist_ok=True)

    datasets = get("/datasets", key, secret)
    print(f"НТД: {len(datasets)} набора", file=sys.stderr)
    feeds = []
    for d in datasets:
        name = (d.get("name") or {}).get("bg") or d["id"]
        op = ((d.get("operator") or {}).get("name") or {}).get("bg", "")
        if not d.get("is_active"):
            continue
        if d["id"] in exclude or (d["id"] not in include and pattern and pattern.search(name)):
            print(f"  пропускам: {name} ({op})", file=sys.stderr)
            continue
        try:
            subsets = get(f"/datasets/{d['id']}/subsets", key, secret)
        except RuntimeError as e:
            print(f"  ! {name}: {e}", file=sys.stderr)
            continue
        static = [s for s in subsets if s.get("format") == "gtfs-static"]
        if not static:
            continue
        s = sorted(static, key=lambda x: x.get("created_at", ""))[-1]
        path = os.path.join(a.out_dir, f"{slug(name)}-{d['id'][:8]}.zip")
        try:
            data = get(f"/download/{s['id']}", key, secret, binary=True)
            open(path, "wb").write(data)
            zipfile.ZipFile(path).testzip()
        except (RuntimeError, zipfile.BadZipFile) as e:
            print(f"  ! {name}: {e}", file=sys.stderr)
            continue
        feed = "bdz" if "БДЖ" in name or "175405647" == (d.get("operator") or {}).get("code") else slug(name)
        feeds.append((path, feed, f"НТД: {name} ({op})"))
        print(f"  + {name} ({op}): {len(data) // 1024} KB", file=sys.stderr)

    # БДЖ първи: гарите на БДЖ запазват чистите си имена при съвпадение с автобусни спирки.
    feeds.sort(key=lambda f: f[1] != "bdz")
    with open(os.path.join(a.out_dir, "feeds.tsv"), "w", encoding="utf-8") as f:
        for p, feed, src in feeds:
            f.write(f"{p}\t{feed}\t{src}\n")
    if not any(f[1] == "bdz" for f in feeds):
        sys.exit("Няма GTFS на БДЖ от НТД.")
    print(f"НТД: свалени {len(feeds)} фийда", file=sys.stderr)


if __name__ == "__main__":
    main()
