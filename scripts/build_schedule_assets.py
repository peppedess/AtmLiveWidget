#!/usr/bin/env python3
"""Dal GTFS del Comune di Milano crea gli orari programmati per fermata.

Uso: build_schedule_assets.py gtfs.zip app/src/main/assets
Output:
  sched/services.tsv  -> AAAAMMGG<TAB>id1,id2,...   (servizi attivi per data)
  sched/<codice>.tsv  -> linea<TAB>destinazione<TAB>servizio<TAB>min1,min2,...
     (minuti dalla mezzanotte del giorno di servizio, possono superare 1440)
  lines.tsv           -> linea<TAB>tipo<TAB>colore<TAB>colore_testo<TAB>nome lungo
  linestops.tsv       -> linea<TAB>destinazione<TAB>codice1,codice2,... (percorso più frequente)
"""
import csv
import io
import os
import sys
import zipfile
from collections import Counter, defaultdict
from datetime import date, timedelta

src, out_dir = sys.argv[1], sys.argv[2]
sched_dir = os.path.join(out_dir, "sched")
os.makedirs(sched_dir, exist_ok=True)


def rows(z, name):
    path = next((n for n in z.namelist() if n.endswith(name)), None)
    if path is None:
        return
    with z.open(path) as f:
        yield from csv.DictReader(io.TextIOWrapper(f, encoding="utf-8-sig"))


def d(s):
    s = s.strip()
    return date(int(s[:4]), int(s[4:6]), int(s[6:8]))


with zipfile.ZipFile(src) as z:
    # Codice fermata (come nell'asset stops.tsv)
    stop_code = {}
    for r in rows(z, "stops.txt"):
        sid = r["stop_id"].strip()
        stop_code[sid] = (r.get("stop_code") or "").strip() or sid

    routes = {}
    line_meta = {}
    for r in rows(z, "routes.txt"):
        short = (r.get("route_short_name") or "").strip() or (r.get("route_long_name") or "").strip()
        rtype = (r.get("route_type") or "3").strip()
        # Le metro hanno lo stesso numero dei tram (es. "1"): le chiamiamo M1, M2, ...
        if rtype == "1" or rtype.startswith("4"):
            if short and not short.upper().startswith("M"):
                short = "M" + short
        routes[r["route_id"].strip()] = short
        if short and short not in line_meta:
            line_meta[short] = (
                rtype,
                (r.get("route_color") or "").strip().upper(),
                (r.get("route_text_color") or "").strip().upper(),
                (r.get("route_long_name") or "").strip().replace("\t", " "),
            )

    service_idx = {}
    trips = {}
    for r in rows(z, "trips.txt"):
        svc = r["service_id"].strip()
        idx = service_idx.setdefault(svc, len(service_idx))
        line = routes.get(r["route_id"].strip(), "?")
        head = (r.get("trip_headsign") or "").strip().replace("\t", " ")
        trips[r["trip_id"].strip()] = (line, head, idx)

    # Servizi attivi per data (calendar + calendar_dates)
    active = defaultdict(set)
    for r in rows(z, "calendar.txt"):
        svc = r["service_id"].strip()
        if svc not in service_idx:
            continue
        days = [r[k].strip() == "1" for k in ("monday", "tuesday", "wednesday", "thursday", "friday", "saturday", "sunday")]
        cur, end = d(r["start_date"]), d(r["end_date"])
        while cur <= end:
            if days[cur.weekday()]:
                active[cur].add(service_idx[svc])
            cur += timedelta(days=1)
    for r in rows(z, "calendar_dates.txt"):
        svc = r["service_id"].strip()
        if svc not in service_idx:
            continue
        day = d(r["date"])
        if r["exception_type"].strip() == "1":
            active[day].add(service_idx[svc])
        else:
            active[day].discard(service_idx[svc])

    # Orari per fermata, raggruppati per linea/destinazione/servizio
    groups = defaultdict(list)
    trip_stops = defaultdict(list)
    n = 0
    for r in rows(z, "stop_times.txt"):
        trip = trips.get(r["trip_id"].strip())
        t = (r.get("departure_time") or r.get("arrival_time") or "").strip()
        if not trip or not t:
            continue
        h, m, *_ = t.split(":")
        code = stop_code.get(r["stop_id"].strip(), r["stop_id"].strip())
        groups[(code, trip)].append(int(h) * 60 + int(m))
        try:
            seq = int(r.get("stop_sequence") or 0)
        except ValueError:
            seq = 0
        trip_stops[r["trip_id"].strip()].append((seq, code))
        n += 1

by_stop = defaultdict(list)
for (code, (line, head, svc)), mins in groups.items():
    by_stop[code].append(f"{line}\t{head}\t{svc}\t{','.join(map(str, sorted(set(mins))))}")

for code, lines in by_stop.items():
    safe = "".join(c for c in code if c.isalnum() or c in "-_")
    if safe:
        with open(os.path.join(sched_dir, f"{safe}.tsv"), "w", encoding="utf-8") as f:
            f.write("\n".join(sorted(lines)) + "\n")

with open(os.path.join(sched_dir, "services.tsv"), "w", encoding="utf-8") as f:
    for day in sorted(active):
        if active[day]:
            f.write(day.strftime("%Y%m%d") + "\t" + ",".join(map(str, sorted(active[day]))) + "\n")

# Percorsi: per ogni linea e destinazione, la sequenza di fermate più frequente
patterns = defaultdict(Counter)
for trip_id, seq in trip_stops.items():
    line, head, _ = trips[trip_id]
    patterns[(line, head)][tuple(c for _, c in sorted(seq))] += 1
with open(os.path.join(out_dir, "linestops.tsv"), "w", encoding="utf-8") as f:
    for (line, head), counter in sorted(patterns.items()):
        best = [c for i, c in enumerate(counter.most_common(1)[0][0]) if i == 0 or c != counter.most_common(1)[0][0][i - 1]]
        f.write(f"{line}\t{head}\t{','.join(best)}\n")
with open(os.path.join(out_dir, "lines.tsv"), "w", encoding="utf-8") as f:
    for line, (rtype, color, text, long_name) in sorted(line_meta.items()):
        f.write(f"{line}\t{rtype}\t{color}\t{text}\t{long_name}\n")
print(f"{len(line_meta)} linee, {len(patterns)} percorsi")

if n < 1000 or not active:
    sys.exit(f"GTFS incompleto: {n} passaggi, {len(active)} date")
total = sum(os.path.getsize(os.path.join(sched_dir, p)) for p in os.listdir(sched_dir))
print(f"{n} passaggi, {len(by_stop)} fermate, {len(service_idx)} servizi, "
      f"date {min(active)}..{max(active)}, {total / 1e6:.1f} MB")
print("Esempio:", next(iter(by_stop.items()), None))
