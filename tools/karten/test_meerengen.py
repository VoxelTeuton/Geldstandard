"""Lokale Kantenwege der ausgelieferten Erdkarten, unabhängig vom Küstengenerator."""
from collections import defaultdict
import json
import math
import unittest

import numpy as np
from shapely import LineString, dwithin, points

from generiere_erdkarten import COAST_FILE, FAMILIES, OUT, POLAR_RADIUS, fields, polar_projection, regional_projection
from generiere_kugel import sphere
from kuestenraster import neighbours


PASSAGEN = {
    'Ärmelkanal': [(-10, 49), (-4, 50), (1, 51), (3, 53), (7, 56)],
    'Irische See': [(-8, 50), (-5, 52), (-5, 56), (-10, 58)],
    'Beringstraße': [(-170, 57), (-169, 66), (-170, 73)],
    'Dänemarkstraße': [(-34, 60), (-26, 67), (-10, 73)],
    'Davisstraße': [(-55, 58), (-58, 66), (-62, 73)],
    'Hudsonstraße': [(-57, 60), (-70, 62), (-78, 62), (-83, 59)],
    'Magellanstraße': [(-76, -53), (-69, -53), (-62, -52)],
    'Drakepassage': [(-80, -58), (-65, -58), (-52, -58)],
    'Floridastraße': [(-84, 23), (-81, 24), (-77, 26)],
    'Dänische Meerengen': [(4, 58), (10, 57), (12, 55), (16, 55), (19, 57), (20, 60)],
    'Dardanellen und Bosporus': [(23, 36), (26, 40), (29, 41), (32, 44), (36, 44)],
    'Bab al-Mandab': [(36, 25), (39, 20), (43, 13), (48, 12), (53, 13)],
    'Hormus': [(50, 27), (54, 25), (56, 26), (59, 23), (61, 20)],
    'Malakka': [(95, 7), (99, 5), (101, 3), (104, 1), (107, 3)],
    'Sundastraße': [(103, -8), (106, -6), (108, -4)],
    'Taiwanstraße': [(116, 20), (119, 24), (122, 28)],
    'Koreastraße': [(127, 31), (130, 34), (133, 37), (136, 40)],
    'Torresstraße': [(134, -11), (142, -10), (151, -11)],
    'Bassstraße': [(140, -40), (146, -40), (151, -40)],
    'Mosambik': [(41, -10), (43, -17), (40, -23), (40, -28)],
    'Palkstraße': [(77, 7), (80, 9), (83, 10)],
    'Gibraltar bis Levante': [(-15, 36), (-5.5, 35.9), (3, 38), (11.5, 36.5), (18, 35), (25, 34), (31, 33)],
}
MITTELAMERIKA = [(-102, 25), (-98, 19), (-90, 16), (-84, 10), (-80, 9), (-76, 7)]


def komponenten(felder, nachbarn):
    gruppen = {}
    for start in felder:
        if start in gruppen:
            continue
        offen = [start]
        while offen:
            i = offen.pop()
            if i in felder and i not in gruppen:
                gruppen[i] = start
                offen.extend(nachbarn[i])
    return gruppen


class MeerengenTest(unittest.TestCase):
    def pruefe_wege(self, datei, xy, nachbarn, ids, projektion=None, massstab=1, europa=False):
        land = {ids[p['zeile'], p['spalte'], p['haelfte']]
                for feld in datei['landfelder'] for p in [feld['position']]}
        routen = {**PASSAGEN, 'Panama': MITTELAMERIKA}
        if europa:
            routen = {name: PASSAGEN[name] for name in ('Ärmelkanal', 'Irische See', 'Dänische Meerengen',
                                                        'Dardanellen und Bosporus', 'Gibraltar bis Levante')}
        if projektion:
            routen['Adria'] = [(18, 35), (19, 40), (16, 43), (13, 45)]
        for name, route in routen.items():
            with self.subTest(karte=datei['name'], weg=name):
                if projektion:
                    ziele = np.array([projektion(*p) for p in route]) * massstab
                    orte = xy
                    breite = max(1.45, .016 * massstab)
                else:
                    # Lokales Gradnetz, auch beiderseits der Datumsgrenze.
                    def lokal(koordinaten):
                        x, y = koordinaten.T
                        x = (x - route[0][0] + 180) % 360 - 180
                        return np.column_stack((x * math.cos(math.radians(route[len(route)//2][1])), y))

                    orte, ziele = lokal(xy), lokal(np.array(route))
                    breite = 4.7  # etwa eine Dreieckskante des R30-Netzes
                # Nur innerhalb des Korridors laufen. Ein Umweg um die Insel
                # oder der Kontakt über einen einzelnen Eckpunkt zählt nicht.
                # Die Abschnitte zwischen den Wegpunkten sind Geraden. Auf der
                # vergrößerten Europakarte dürfen Schiffe dort um einen Breitengrad
                # plus eine halbe Kante ausweichen. Die Wegpunkte selbst bleiben eng.
                korridor = max(breite, massstab / 33 + .5) if europa else breite
                nah = np.flatnonzero(((orte >= ziele.min(axis=0) - korridor) &
                                      (orte <= ziele.max(axis=0) + korridor)).all(axis=1))
                band = set(nah[dwithin(LineString(ziele), points(orte[nah]), korridor)])
                weg = band & land if name == 'Panama' else band - land
                gruppen = komponenten(weg, nachbarn)
                erreichbar = [{gruppen[i] for i in weg if math.dist(orte[i], ziel) <= breite} for ziel in ziele]
                self.assertTrue(set.intersection(*erreichbar), name)

        # Ein Wasserweg allein reicht nicht, wenn eine ganze Insel verschwunden ist.
        gruppen = komponenten(land, nachbarn)
        if projektion:
            def nahe(x, y, abstand):
                ziel = np.array(projektion(x, y)) * massstab
                return {gruppen[i] for i in land if math.dist(xy[i], ziel) < abstand}

            festland = nahe(2.4, 48.9, .65)
            island = nahe(-19, 65, 1)
            self.assertTrue(festland and island and festland.isdisjoint(island))
            gb = nahe(-3, 54, 1.5) - festland - island
            irland = nahe(-8, 53, 2.6) - festland - island
            self.assertTrue(any(g != i for g in gb for i in irland), datei['name'])
        else:
            radius = datei['hexagon']['radius']
            gb = (0, 56) if radius == 16 else (-3, 54)
            irland = {16: (-15, 53), 32: (-10, 53)}.get(radius, (-8, 53))
            nummern = [gruppen[np.argmin(np.sum((xy - ort)**2, axis=1))]
                       for ort in [gb, irland, (2, 49), (-150, 65), (165, 65)]]
            self.assertEqual(4, len(set(nummern)))
            self.assertEqual(nummern[2], nummern[4])

    def pruefe_flache_karten(self, familie, forward):
        dateien = sorted(OUT.glob(f'{familie}-*.json'))
        self.assertEqual(len(FAMILIES[familie][2]), len(dateien))
        for datei, massstab in zip(dateien, FAMILIES[familie][2]):
            daten = json.loads(datei.read_text())
            raster = list(fields(daten['hexagon']['radius']))
            ids = {(p['zeile'], p['spalte'], p['haelfte']): i for i, (p, _, _) in enumerate(raster)}
            self.pruefe_wege(daten, np.array([p for _, _, p in raster]), neighbours(raster), ids,
                             forward, massstab, europa=familie == 'europa-regional')

    def test_polar(self):
        forward, _ = polar_projection(json.loads(COAST_FILE.read_text()), POLAR_RADIUS)
        self.pruefe_flache_karten('globus', forward)

    def test_europa(self):
        forward, _ = regional_projection(*FAMILIES['europa-regional'][3])
        self.pruefe_flache_karten('europa-regional', forward)

    def test_kugel(self):
        for stufe in range(4, 8):
            with self.subTest(radius=30 << (stufe-4)):
                self.pruefe_kugel(stufe)

    def pruefe_kugel(self, stufe):
        dreiecke, orte = sphere(stufe)
        kanten, nachbarn = defaultdict(list), defaultdict(set)
        for i, (a, b, c) in enumerate(dreiecke):
            for kante in [(a, b), (b, c), (c, a)]:
                kanten[tuple(sorted(kante))].append(i)
        for a, b in kanten.values():
            nachbarn[a].add(b)
            nachbarn[b].add(a)
        pro_flaeche = 4**stufe
        ids = {((stufe-4)*20 + i // pro_flaeche, i % pro_flaeche // 2, ('OBEN', 'UNTEN')[i % 2]): i
               for i in range(len(orte))}
        suffix = '' if stufe == 4 else f'-{30 << (stufe-4)}'
        daten = json.loads((OUT / f'kugel-erde{suffix}.json').read_text())
        self.assertEqual(1 << stufe, daten['hexagon']['radius'])
        self.pruefe_wege(daten, np.array(orte), nachbarn, ids)
