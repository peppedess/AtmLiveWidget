#!/usr/bin/env python3
"""Estrae le fermate dal GTFS del Comune di Milano in un file compatto per l'app.

Uso: build_stops_asset.py gtfs.zip app/src/main/assets/stops.tsv
Formato output (TSV, senza intestazione): codice, nome, lat, lon
"""
import csv
import io
import sys
import zipfile

src, dst = sys.argv[1], sys.argv[2]
with zipfile.ZipFile(src) as z:
    name = next(n for n in z.namelist() if n.endswith("stops.txt"))
    with z.open(name) as f:
        reader = csv.DictReader(io.TextIOWrapper(f, encoding="utf-8-sig"))
        rows = []
        for r in reader:
            if (r.get("location_type") or "0").strip() not in ("", "0"):
                continue  # salta stazioni/ingressi, tiene le fermate
            code = (r.get("stop_code") or "").strip() or (r.get("stop_id") or "").strip()
            stop_name = (r.get("stop_name") or "").strip().replace("\t", " ")
            try:
                lat = float(r["stop_lat"])
                lon = float(r["stop_lon"])
            except (KeyError, ValueError):
                continue
            if code and stop_name:
                rows.append(f"{code}\t{stop_name}\t{lat:.6f}\t{lon:.6f}")

if len(rows) < 100:
    sys.exit(f"Troppe poche fermate ({len(rows)}): GTFS non valido")
with open(dst, "w", encoding="utf-8") as out:
    out.write("\n".join(rows) + "\n")
print(f"{len(rows)} fermate scritte in {dst}")
print("Esempi:", *rows[:5], sep="\n  ")
