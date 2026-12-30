#!/usr/bin/env python3
"""Wertet die Messprotokolle des EngineVergleichTest aus. Nur Python-Standardbibliothek."""
import csv
import math
import re
import sys
from pathlib import Path

PHASEN = ["globus", "drehen", "brett"]
LAEUFE = ["01-filament", "02-rust", "03-rust", "04-filament"]


def quantil(werte, anteil):
    return sorted(werte)[math.ceil(len(werte) * anteil) - 1]


def integriere(werte, zeiten):
    return sum((b - a) * (x + y) / 2 for a, b, x, y in
               zip(zeiten, zeiten[1:], werte, werte[1:]))


def energie(daten, zeit, lauf):
    strom = [-int(d[1]) / 1000 for d in daten]  # positiver Entladestrom in mA
    mittel = [-int(d[2]) / 1000 for d in daten]
    leistung = [i * int(d[4]) / 1e6 for i, d in zip(strom, daten)]  # mA × mV
    if not all(0 < p < 60 for p in leistung):
        raise ValueError(f"{lauf}: Strommessung prüfen")
    dauer = zeit[-1] - zeit[0]
    mAs = integriere(strom, zeit)
    joule = integriere(leistung, zeit)
    return dict(
        mA=mAs / dauer, V=joule * 1000 / mAs, W=joule / dauer,
        mA_geglaettet=integriere(mittel, zeit) / dauer if all(0 < x < 20000 for x in mittel) else None,
        mAh=mAs / 3600, mWh=joule / 3.6,
        zaehler_mAh=(int(daten[0][3]) - int(daten[-1][3])) / 1000,
        temp_start=int(daten[0][5]) / 10, temp_ende=int(daten[-1][5]) / 10)


def hostdaten(log, phase):
    prefix = f"HOST {phase} "
    zeile, = [s[len(prefix):] for s in log if s.startswith(prefix)]
    meta = dict(item.split("=") for item in zeile.split())
    return {f"host_{k}": float(v) for k, v in meta.items()}


def messung(log, lauf, phase, emulator=False):
    def zeilen(tag):
        prefix = f"AB {tag} {phase} "
        return [s[len(prefix):] for s in log if s.startswith(prefix)]

    kopf, = zeilen("phase")
    meta = dict(item.split("=") for item in kopf.split())
    if meta["focus"] != "true" or (phase != "globus" and meta["moved"] != "true"):
        raise ValueError(f"{lauf}: Fokus oder Eingabe fehlt")
    sekunden = int(meta["elapsed"]) / 1000
    daten = [s.split(",") for s in zeilen("sample")]
    if len(daten) != round(sekunden) + 1 or any(
        d[7] != "0" or d[9:] != ["false", "false"] for d in daten
    ):
        raise ValueError(f"{lauf}: Ladezustand, Energiesparmodus oder Messlücke prüfen")
    zeit = [int(d[0]) / 1000 for d in daten]
    if any(not 0.8 < b - a < 1.2 for a, b in zip(zeit, zeit[1:])):
        raise ValueError(f"{lauf}: Abtastabstand unplausibel")
    if phase == "brett":
        histogramm, = zeilen("surface")
        intervalle = [int(ms) for ms, n in re.findall(r"(\d+)ms=(\d+)", histogramm)
                      for _ in range(int(n))]
        bilder = int(re.search(r"frames=(\d+)", histogramm)[1])
        if abs(bilder - len(intervalle)) > 8:
            raise ValueError("SurfaceFlinger-Histogramm prüfen")
    else:
        intervalle = [int(v) / 1000 for s in zeilen("dt_us") for v in s.split(",")]
        bilder = len(intervalle) + 1
    if not intervalle or not 0.84 < sum(intervalle) / (sekunden * 1000) < 1.08:
        raise ValueError(f"{lauf}: Abdeckung der Bildintervalle prüfen")
    return dict(lauf=lauf, phase=phase, sekunden=sekunden, bilder=bilder,
                fps=bilder / sekunden, p50_ms=quantil(intervalle, .50),
                p95_ms=quantil(intervalle, .95), p99_ms=quantil(intervalle, .99),
                cpu_kerne=int(meta["cpu"]) / int(meta["elapsed"]),
                **(hostdaten(log, phase) if emulator else energie(daten, zeit, lauf)),
                thermisch_max=max(int(d[8]) for d in daten),
                breite=meta["width"], hoehe=meta["height"], hz=round(float(meta["hz"])))


def auswerten(ordner, laeufe, emulator=False):
    ergebnisse = []
    for lauf in laeufe:
        log = (ordner / f"{lauf}.txt").read_text().splitlines()
        if "OK (1 test)" not in log or f"AB app de.teutonstudio.zentralbank.ab{lauf.split('-')[1]}" not in log:
            raise ValueError(f"{lauf}: Test unvollständig oder falsches Paket")
        for phase in PHASEN:
            ergebnisse.append(messung(log, lauf, phase, emulator))
    if len({(e["breite"], e["hoehe"], e["hz"]) for e in ergebnisse}) != 1:
        raise ValueError("Unterschiedliche Displayeinstellungen")
    return ergebnisse


if __name__ == "__main__":
    import argparse
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--emulator", action="store_true", help="Hostdaten statt Akkuwerte auswerten")
    parser.add_argument("ordner", nargs="?", type=Path, default=Path(__file__).parent / "sm-x920")
    parser.add_argument("laeufe", nargs="*")
    args = parser.parse_args()
    werte = auswerten(args.ordner, args.laeufe or LAEUFE, args.emulator)
    writer = csv.DictWriter(sys.stdout, fieldnames=werte[0].keys(), lineterminator="\n")
    writer.writeheader()
    for row in werte:
        writer.writerow({k: round(v, 4) if isinstance(v, float) else v for k, v in row.items()})
