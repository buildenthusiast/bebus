#!/usr/bin/env python3
"""
GTFS -> компактен офлайн пакет за BE Bus (bebus-data.json.gz).

Употреба:
    python3 tools/gtfs2pack.py FEED.zip OUT.json.gz --feed bdz --source URL [--license CC-BY-4.0]

Може да се подадат няколко фийда (напр. БДЖ + автобуси от НТД):
    python3 tools/gtfs2pack.py bdz.zip buses.zip OUT.json.gz ...
Всеки следващ фийд получава префикс към идентификаторите си, а спирките с едно и също име
и близки координати НЕ се сливат автоматично (различните превозвачи ползват различни спирки).

Формат (v1), всички индекси са 0-базирани:
{
  "v": 1, "generated": "2026-12-10T15:00:00Z", "sources": [{"feed","url","license","agency"}],
  "from": "20261016", "to": "20261114",
  "stops":    [[name, lat, lon], ...],
  "routes":   [[short_name, long_name, route_type, agency_idx], ...],
  "services": [[start, end, "1111100", [добавени дати], [махнати дати]], ...],
  "trips":    [[service_idx, route_idx, train_no, headsign, [stop_idx...], [arr_min...], [dep_min...]], ...]
}
Времената са в минути от полунощ на деня на услугата (може да са над 1440 за нощни влакове).
"""
import argparse
import csv
import datetime as dt
import gzip
import io
import json
import sys
import zipfile


def read_csv(z: zipfile.ZipFile, name: str):
    names = {n.split("/")[-1]: n for n in z.namelist()}
    if name not in names:
        return []
    with z.open(names[name]) as f:
        text = io.TextIOWrapper(f, encoding="utf-8-sig", newline="")
        rows = []
        for r in csv.DictReader(text):
            rows.append({(k or "").strip(): (v or "").strip() for k, v in r.items()})
        return rows


def to_min(t: str):
    if not t:
        return None
    h, m, s = (t.split(":") + ["0", "0"])[:3]
    return int(h) * 60 + int(m) + (1 if int(s) >= 30 else 0)


def nice_name(name: str) -> str:
    # БДЖ понякога пише имената с главни букви: „СОФИЯ“ -> „София“. Смесените оставяме.
    if name.isupper():
        parts = []
        for w in name.split(" "):
            parts.append("-".join(p[:1] + p[1:].lower() for p in w.split("-")))
        return " ".join(parts)
    return name


class Pack:
    def __init__(self):
        self.stops, self.stop_key = [], {}
        self.routes, self.services, self.trips = [], [], []
        self.agencies, self.sources = [], []
        self.names = set()
        self.date_min, self.date_max = None, None

    def _dates(self, *ds):
        for d in ds:
            if not d:
                continue
            self.date_min = d if self.date_min is None or d < self.date_min else self.date_min
            self.date_max = d if self.date_max is None or d > self.date_max else self.date_max

    def add_feed(self, path: str, feed: str, url: str, license_: str):
        z = zipfile.ZipFile(path)
        first = not self.sources
        agencies = read_csv(z, "agency.txt")
        agency_idx = {}
        for a in agencies or [{"agency_id": "", "agency_name": feed}]:
            agency_idx[a.get("agency_id", "")] = len(self.agencies)
            self.agencies.append(a.get("agency_name") or feed)
        default_agency = next(iter(agency_idx.values()))

        # Спирки: перони и входове се събират към гарата (parent_station).
        raw = {s["stop_id"]: s for s in read_csv(z, "stops.txt")}
        stop_map = {}
        for sid, s in raw.items():
            root = s
            seen = 0
            while root.get("parent_station") and root["parent_station"] in raw and seen < 5:
                root = raw[root["parent_station"]]
                seen += 1
            try:
                lat, lon = round(float(root.get("stop_lat") or 0), 5), round(float(root.get("stop_lon") or 0), 5)
            except ValueError:
                lat, lon = 0.0, 0.0
            name = nice_name(root.get("stop_name") or root["stop_id"])
            # Влаковете (първият фийд) пазят своите гари. Автобусните спирки от различни фийдове с едно
            # и също име и място (до ~100 м) се сливат, за да има прекачване между линиите.
            key = (feed, root["stop_id"]) if first else ("bus", name.lower(), round(lat, 3), round(lon, 3))
            if key not in self.stop_key:
                shown = name
                if not first and name.lower() in self.names:
                    shown = f"{name} (автобус)"
                    n = 2
                    while shown.lower() in self.names:
                        shown = f"{name} (автобус {n})"
                        n += 1
                self.names.add(shown.lower())
                self.stop_key[key] = len(self.stops)
                self.stops.append([shown, lat, lon])
            stop_map[sid] = self.stop_key[key]

        route_map = {}
        for r in read_csv(z, "routes.txt"):
            route_map[r["route_id"]] = len(self.routes)
            try:
                rtype = int(r.get("route_type") or 2)
            except ValueError:
                rtype = 2
            self.routes.append([r.get("route_short_name", ""), r.get("route_long_name", ""), rtype,
                                agency_idx.get(r.get("agency_id", ""), default_agency)])

        svc = {}
        for c in read_csv(z, "calendar.txt"):
            days = "".join("1" if c.get(d) == "1" else "0" for d in
                           ("monday", "tuesday", "wednesday", "thursday", "friday", "saturday", "sunday"))
            svc[c["service_id"]] = [c["start_date"], c["end_date"], days, [], []]
            self._dates(c["start_date"], c["end_date"])
        for c in read_csv(z, "calendar_dates.txt"):
            s = svc.setdefault(c["service_id"], ["", "", "0000000", [], []])
            (s[3] if c.get("exception_type") == "1" else s[4]).append(c["date"])
            if c.get("exception_type") == "1":
                self._dates(c["date"])
        svc_map = {}
        for sid, s in svc.items():
            s[3].sort()
            s[4].sort()
            svc_map[sid] = len(self.services)
            self.services.append(s)

        times = {}
        for st in read_csv(z, "stop_times.txt"):
            times.setdefault(st["trip_id"], []).append(st)

        skipped = 0
        for t in read_csv(z, "trips.txt"):
            sts = times.get(t["trip_id"])
            if not sts or t["service_id"] not in svc_map or t["route_id"] not in route_map:
                skipped += 1
                continue
            sts.sort(key=lambda x: int(x.get("stop_sequence") or 0))
            stops, arr, dep = [], [], []
            last = None
            for st in sts:
                a, d = to_min(st.get("arrival_time")), to_min(st.get("departure_time"))
                if a is None and d is None:
                    continue  # междинна точка без време: пропускаме (влаковете не спират там)
                a = d if a is None else a
                d = a if d is None else d
                if st["stop_id"] not in stop_map:
                    continue
                si = stop_map[st["stop_id"]]
                if stops and stops[-1] == si:  # пристигане и заминаване като два реда
                    dep[-1] = d
                    continue
                if last is not None and a < last:
                    a = last
                d = max(d, a)
                stops.append(si)
                arr.append(a)
                dep.append(d)
                last = d
            if len(stops) < 2:
                skipped += 1
                continue
            r = self.routes[route_map[t["route_id"]]]
            number = t.get("trip_short_name") or r[0] or t["trip_id"]
            headsign = t.get("trip_headsign") or self.stops[stops[-1]][0]
            self.trips.append([svc_map[t["service_id"]], route_map[t["route_id"]], number, headsign, stops, arr, dep])

        self.sources.append({"feed": feed, "url": url, "license": license_,
                             "agency": ", ".join(sorted({self.agencies[i] for i in agency_idx.values()}))})
        print(f"{feed}: {len(raw)} спирки -> {len(set(stop_map.values()))} гари, {len(route_map)} линии, "
              f"{len(svc_map)} календара, {len(self.trips)} курса общо, пропуснати {skipped}", file=sys.stderr)

    def keep_days(self, days: int):
        """Оставя само курсовете, които се движат от вчера до след [days] дни (за градските пакети)."""
        today = dt.date.today()
        window = [(today + dt.timedelta(d)) for d in range(-1, days + 1)]

        def runs(s):
            start, end, wd, add, rem = s
            for d in window:
                ds = d.strftime("%Y%m%d")
                if ds in rem:
                    continue
                if ds in add or (start and start <= ds <= end and wd[d.weekday()] == "1"):
                    return True
            return False

        active = [runs(s) for s in self.services]
        before = len(self.trips)
        self.trips = [t for t in self.trips if active[t[0]]]
        print(f"само {days} дни напред: {len(self.trips)} от {before} курса", file=sys.stderr)

    def drop_unused_stops(self):
        used = sorted({s for t in self.trips for s in t[4]})
        remap = {old: new for new, old in enumerate(used)}
        self.stops = [self.stops[i] for i in used]
        for t in self.trips:
            t[4] = [remap[s] for s in t[4]]

    def to_json(self):
        return {
            "v": 1,
            "generated": dt.datetime.now(dt.timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ"),
            "sources": self.sources,
            "agencies": self.agencies,
            "from": self.date_min or "", "to": self.date_max or "",
            "stops": self.stops, "routes": self.routes, "services": self.services, "trips": self.trips,
        }


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("inputs", nargs="+", help="GTFS zip файлове, последният аргумент е изходът")
    ap.add_argument("--feed", action="append", default=[])
    ap.add_argument("--source", action="append", default=[])
    ap.add_argument("--license", action="append", default=[])
    ap.add_argument("--days", type=int, default=0, help="само курсовете за следващите N дни (0 = всички)")
    ap.add_argument("--feeds-tsv", help="файл с редове: zip<TAB>име<TAB>източник (от fetch_nap.py)")
    a = ap.parse_args()
    *feeds, out = a.inputs
    if a.feeds_tsv:
        for line in open(a.feeds_tsv, encoding="utf-8"):
            parts = line.rstrip("\n").split("\t")
            if len(parts) >= 2:
                feeds.append(parts[0])
                a.feed.append(parts[1])
                a.source.append(parts[2] if len(parts) > 2 else "")
                a.license.append(a.license[0] if a.license else "")
    if not feeds:
        ap.error("няма входен фийд")
    p = Pack()
    for i, f in enumerate(feeds):
        if i > 0:
            try:
                p.add_feed(f, (a.feed[i:i + 1] or [f"feed{i}"])[0], (a.source[i:i + 1] or [""])[0],
                           (a.license[i:i + 1] or [""])[0])
            except Exception as e:  # лош автобусен фийд не бива да спира влаковете
                print(f"! пропускам {f}: {e}", file=sys.stderr)
            continue
        p.add_feed(f, (a.feed[i:i + 1] or [f"feed{i}"])[0], (a.source[i:i + 1] or [""])[0],
                   (a.license[i:i + 1] or [""])[0])
    if a.days > 0:
        p.keep_days(a.days)
    p.drop_unused_stops()
    if not p.trips:
        sys.exit("Няма нито един курс в пакета, спирам.")
    data = json.dumps(p.to_json(), ensure_ascii=False, separators=(",", ":")).encode("utf-8")
    with gzip.open(out, "wb", compresslevel=9) as f:
        f.write(data)
    print(f"Готово: {out}, {len(p.stops)} гари, {len(p.trips)} курса, период {p.date_min}–{p.date_max}, "
          f"{len(data) // 1024} KB JSON", file=sys.stderr)


if __name__ == "__main__":
    main()
