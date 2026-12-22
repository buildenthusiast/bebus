#!/usr/bin/env python3
"""Малък измислен GTFS фийд за проба на конвертора и търсачката (не са реални разписания)."""
import gzip
import json
import os
import subprocess
import sys
import tempfile
import zipfile

FILES = {
    "agency.txt": "agency_id,agency_name,agency_url,agency_timezone\nbdz,БДЖ,https://www.bdz.bg,Europe/Sofia\n",
    "stops.txt": (
        "stop_id,stop_name,stop_lat,stop_lon,location_type,parent_station\n"
        "SOF,СОФИЯ,42.7120,23.3217,1,\n"
        "SOF1,СОФИЯ,42.7120,23.3217,0,SOF\n"
        "PLD,Пловдив,42.1365,24.7420,0,\n"
        "SZR,Стара Загора,42.4180,25.6330,0,\n"
        "BUR,Бургас,42.4920,27.4720,0,\n"
        "GOR,Горна Оряховица,43.1270,25.6900,0,\n"
        "VAR,Варна,43.1980,27.9110,0,\n"
        "KRL,Карлово,42.6400,24.8050,0,\n"
    ),
    "routes.txt": "route_id,agency_id,route_short_name,route_long_name,route_type\nR1,bdz,БВ,София – Бургас,2\nR2,bdz,,Пловдив – Варна,2\n",
    "calendar.txt": (
        "service_id,monday,tuesday,wednesday,thursday,friday,saturday,sunday,start_date,end_date\n"
        "DAILY,1,1,1,1,1,1,1,20261201,20270131\n"
        "WEEKDAY,1,1,1,1,1,0,0,20261201,20270131\n"
    ),
    "calendar_dates.txt": "service_id,date,exception_type\nWEEKDAY,20261225,2\nWEEKDAY,20261226,1\n",
    "trips.txt": (
        "route_id,service_id,trip_id,trip_headsign,trip_short_name\n"
        "R1,DAILY,T8611,Бургас,8611\n"
        "R1,DAILY,T8621,Бургас,8621\n"
        "R2,WEEKDAY,T2612,Варна,2612\n"
        "R1,DAILY,T1621,Бургас,1621\n"
    ),
    "stop_times.txt": (
        "trip_id,arrival_time,departure_time,stop_id,stop_sequence\n"
        "T8611,06:35:00,06:35:00,SOF1,1\nT8611,08:50:00,09:00:00,PLD,2\nT8611,10:40:00,10:42:00,SZR,3\nT8611,13:10:00,13:10:00,BUR,4\n"
        "T8621,15:00:00,15:00:00,SOF1,1\nT8621,17:20:00,17:25:00,PLD,2\nT8621,,,KRL,3\nT8621,19:10:00,19:12:00,SZR,4\nT8621,21:40:00,21:40:00,BUR,5\n"
        "T2612,09:30:00,09:30:00,PLD,1\nT2612,11:00:00,11:05:00,SZR,2\nT2612,13:40:00,13:45:00,GOR,3\nT2612,17:00:00,17:00:00,VAR,4\n"
        "T1621,22:30:00,22:30:00,SOF1,1\nT1621,24:50:00,24:55:00,PLD,2\nT1621,26:30:00,26:31:00,SZR,3\nT1621,28:50:00,28:50:00,BUR,4\n"
    ),
}


def bus_feed(line, stops, times, start="20261201"):
    """Автобусен фийд с една линия: stops = [(id, име, lat, lon)], times = ["HH:MM", ...]."""
    return {
        "agency.txt": f"agency_id,agency_name,agency_url,agency_timezone\nA,Автобуси {line},https://x,Europe/Sofia\n",
        "stops.txt": "stop_id,stop_name,stop_lat,stop_lon\n" + "".join(f"{i},{n},{la},{lo}\n" for i, n, la, lo in stops),
        "routes.txt": f"route_id,agency_id,route_short_name,route_long_name,route_type\nL,A,{line},,3\n",
        "calendar.txt": f"service_id,monday,tuesday,wednesday,thursday,friday,saturday,sunday,start_date,end_date\nS,1,1,1,1,1,1,1,{start},20270131\n",
        "trips.txt": f"route_id,service_id,trip_id,trip_headsign\nL,S,B{line},{stops[-1][1]}\n",
        "stop_times.txt": "trip_id,arrival_time,departure_time,stop_id,stop_sequence\n"
            + "".join(f"B{line},{t}:00,{t}:00,{stops[i][0]},{i + 1}\n" for i, t in enumerate(times)),
    }


BUS1 = bus_feed("040203", [("1", "Пловдив", 42.1400, 24.7500), ("2", "Карлово", 42.6430, 24.8070)], ["10:00", "11:15"])
BUS2 = bus_feed("010003", [("K", "Карлово", 42.6431, 24.8071), ("C", "Калофер", 42.6110, 24.9750)], ["11:30", "12:00"])


def make_zip(path, files=FILES):
    with zipfile.ZipFile(path, "w") as z:
        for n, c in files.items():
            z.writestr(n, c)


def main():
    here = os.path.dirname(os.path.abspath(__file__))
    out_dir = sys.argv[1] if len(sys.argv) > 1 else tempfile.mkdtemp()
    feed = os.path.join(out_dir, "sample.zip")
    out = os.path.join(out_dir, "sample-pack.json.gz")
    make_zip(feed)
    subprocess.run([sys.executable, os.path.join(here, "gtfs2pack.py"), feed, out, "--feed", "bdz",
                    "--source", "test", "--license", "test"], check=True)
    d = json.loads(gzip.open(out).read())
    names = [s[0] for s in d["stops"]]
    assert names.count("София") == 1, names
    assert len(d["trips"]) == 4, len(d["trips"])
    t8621 = next(t for t in d["trips"] if t[2] == "8621")
    assert len(t8621[4]) == 4, "Карлово без време трябва да е пропуснато"
    t2612 = next(t for t in d["trips"] if t[2] == "2612")
    assert t2612[2] == "2612"
    t1621 = next(t for t in d["trips"] if t[2] == "1621")
    assert t1621[5][-1] == 28 * 60 + 50
    assert d["from"] == "20261201" and d["to"] == "20270131"
    wd = d["services"][t2612[0]]
    assert wd[2] == "1111100" and wd[3] == ["20261226"] and wd[4] == ["20261225"]

    # Влак + два автобусни фийда: спирката „Карлово“ на двете линии се слива, а името не се бие с гарата.
    b1, b2 = os.path.join(out_dir, "bus1.zip"), os.path.join(out_dir, "bus2.zip")
    make_zip(b1, BUS1)
    make_zip(b2, BUS2)
    tsv = os.path.join(out_dir, "feeds.tsv")
    with open(tsv, "w", encoding="utf-8") as f:
        f.write(f"{feed}\tbdz\tтест\n{b1}\tbus1\tтест\n{b2}\tbus2\tтест\n")
    out2 = os.path.join(out_dir, "sample-multi-pack.json.gz")
    subprocess.run([sys.executable, os.path.join(here, "gtfs2pack.py"), out2, "--feeds-tsv", tsv], check=True)
    d2 = json.loads(gzip.open(out2).read())
    names2 = [s[0] for s in d2["stops"]]
    assert names2.count("Карлово (автобус)") == 1 and "Калофер" in names2, names2
    assert "Пловдив (автобус)" in names2 and names2.count("Пловдив") == 1, names2
    assert len(d2["sources"]) == 3 and len(d2["trips"]) == 6
    print("OK", out, out2)


if __name__ == "__main__":
    main()
