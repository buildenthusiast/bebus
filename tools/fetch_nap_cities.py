#!/usr/bin/env python3
"""
Сваля градския транспорт от НТД (sipbg.gov.bg/bgnap) по име на набора.

Употреба:
    python3 tools/fetch_nap_cities.py OUT_DIR "burgas=(?i)градски транспорт - бургас" ...

За всеки град записва OUT_DIR/<град>.zip от най-новото gtfs-static подмножество на първия
активен набор, чието име съвпада с израза. Град без такъв набор се пропуска с предупреждение.
"""
import os
import re
import sys
import zipfile

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from fetch_nap import get  # noqa: E402


def main():
    out = sys.argv[1]
    wanted = [a.split("=", 1) for a in sys.argv[2:]]
    os.makedirs(out, exist_ok=True)
    key, secret = os.environ.get("NAP_API_KEY", ""), os.environ.get("NAP_API_SECRET", "")
    datasets = [d for d in get("/datasets", key, secret) if d.get("is_active")]
    for city, rx in wanted:
        pattern = re.compile(rx)
        found = False
        for d in datasets:
            name = (d.get("name") or {}).get("bg") or ""
            if not pattern.search(name):
                continue
            try:
                subsets = get(f"/datasets/{d['id']}/subsets", key, secret)
                static = sorted((s for s in subsets if s.get("format") == "gtfs-static"),
                                key=lambda x: x.get("created_at", ""))
                print(f"{city}: „{name}“, подмножества: {sorted({s.get('format') for s in subsets})}", file=sys.stderr)
                if not static:
                    continue
                path = os.path.join(out, f"{city}.zip")
                data = get(f"/download/{static[-1]['id']}", key, secret, binary=True)
                open(path, "wb").write(data)
                if not zipfile.is_zipfile(path):
                    print(f"{city}: не е ZIP, започва с: {data[:300]!r}", file=sys.stderr)
                zipfile.ZipFile(path).testzip()
                print(f"{city}: свален GTFS от НТД ({os.path.getsize(path) // 1024} KB)", file=sys.stderr)
                found = True
                break
            except (RuntimeError, zipfile.BadZipFile) as e:
                print(f"{city}: „{name}“: {e}", file=sys.stderr)
                if os.path.exists(os.path.join(out, f"{city}.zip")):
                    os.remove(os.path.join(out, f"{city}.zip"))
        if not found:
            print(f"::warning::{city}: няма използваем GTFS в НТД", file=sys.stderr)


if __name__ == "__main__":
    main()
