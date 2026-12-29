"""Küsten der tatsächlich ausgelieferten GoT-Spielbretter prüfen."""
from collections import defaultdict
import json
import math
import unittest

from generiere_got import (OUT, POLAR_EXTENT, WORLD, fields, geography, local, polar,
                           polar_parts, sphere)
from kuestenraster import neighbours


def raster(karte):
    radius = karte['hexagon']['radius']
    anchor = lambda x, y: (x, y)
    if karte['hexagon'].get('kugel'):
        faces, geo = sphere()
        adjacent, edges = defaultdict(set), defaultdict(list)
        for i, (a, b, c) in enumerate(faces):
            for edge in [(a, b), (b, c), (c, a)]:
                edges[tuple(sorted(edge))].append(i)
        for a, b in edges.values():
            adjacent[a].add(b)
            adjacent[b].add(a)
        positions = [local(*point) for point in geo]
        ids = {(i // 256, i % 256 // 2, ('OBEN', 'UNTEN')[i % 2]): i for i in range(len(faces))}
    else:
        grid = list(fields(radius))
        adjacent = neighbours(grid)
        if karte['ausrichtung']['modus'] == 'NORDPOL':
            # Im Meer zwischen den Landmassen gibt es keine eindeutige Rückprojektion.
            anchor = lambda x, y: tuple(v * POLAR_EXTENT for v in polar(x, y))
            positions = [(x/radius*POLAR_EXTENT, y/radius*POLAR_EXTENT) for _, _, (x, y) in grid]
        else:
            positions = [WORLD[1](x/radius, y/radius) for _, _, (x, y) in grid]
        ids = {(p['zeile'], p['spalte'], p['haelfte']): i for i, (p, _, _) in enumerate(grid)}
    land = {ids[p['zeile'], p['spalte'], p['haelfte']]: f['gelaende']
            for f in karte['landfelder'] for p in [f['position']]}
    return land, adjacent, positions, anchor


class WeltkarteTest(unittest.TestCase):
    def test_polar_kuesten_bleiben_formtreu_und_getrennt(self):
        coast, _ = geography()
        parts, inverses = polar_parts(coast)
        for i, (name, outline) in enumerate(parts):
            with self.subTest(name=name, index=i):
                self.assertTrue(all(outline.disjoint(other) for _, other in parts[:i]))
                if name == 'Insel':
                    continue
                original = next(rings[0] for group, rings in coast if group == name)
                projected = list(outline.exterior.coords)
                self.assertEqual(len(original), len(projected))
                for source, target in zip(original, projected):
                    self.assertLess(math.dist(source, inverses[i](*target)), 1e-9)
                    for j in (0, len(original)//3, 2*len(original)//3):
                        self.assertAlmostEqual(math.dist(source, original[j]),
                                               math.dist(target, projected[j]) * POLAR_EXTENT)

    def test_kontinente_und_inseln(self):
        for file in sorted(OUT.glob('*got*.json')):
            with self.subTest(file=file.name):
                land, adjacent, positions, anchor = raster(json.loads(file.read_text()))
                components = {}
                for start in land:
                    if start in components:
                        continue
                    todo = [start]
                    while todo:
                        i = todo.pop()
                        if i in land and i not in components:
                            components[i] = start
                            todo.extend(adjacent[i])

                def nearest(x, y):
                    point = anchor(x, y)
                    i = min(land, key=lambda j: math.dist(positions[j], point))
                    self.assertLess(math.dist(positions[i], point), 6)
                    return i

                north = nearest(10, 45)
                self.assertEqual('EIS', land[north])
                self.assertEqual(components[north], components[nearest(20, -8)])
                self.assertEqual(components[nearest(36, 9)], components[nearest(125, -12)])
                # Vier getrennte Kontinente, Ibben und die Sommerinseln.
                anchors = [(14, 24), (36, 9), (67, -50), (129, -46), (48, 35), (12, -24)]
                self.assertEqual(6, len({components[nearest(*p)] for p in anchors}))
