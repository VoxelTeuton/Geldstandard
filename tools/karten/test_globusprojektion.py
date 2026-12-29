"""Geometrische Prüfungen vor der Glättung auf dem Dreiecksraster."""

import json
import math
import unittest

import numpy as np
from shapely import contains_xy, prepare
from shapely.geometry import Polygon
from shapely.ops import unary_union

from generiere_erdkarten import COAST_FILE, POLAR_RADIUS, haversine
from globusprojektion import BOARD_FACTOR, SOUTH, polar_projection


class GlobusprojektionTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        coast = json.loads(COAST_FILE.read_text(encoding='utf-8'))
        cls.projection = polar_projection(coast, POLAR_RADIUS)
        cls.land = unary_union([Polygon(r[0], r[1:]) for _, r in coast])
        prepare(cls.land)

    def test_massstab_laengs_und_quer_zum_kontinent(self):
        forward, _ = self.projection

        def scale(a, b):
            return math.dist(forward(*a), forward(*b)) / haversine(a, b)

        # Je eine Ost-West- und Nord-Süd-Strecke zwischen den Küsten vergleichen.
        for continent, west, east, north, south in [
            ('Nordamerika', (-124, 40), (-74, 40), (-100, 71), (-100, 18)),
            ('Südamerika', (-81, -5), (-35, -5), (-70, 11), (-70, -54)),
            ('Europa', (-9, 42), (40, 42), (21, 69), (21, 36)),
            ('Asien', (40, 50), (140, 50), (100, 76), (100, 10)),
            ('Afrika', (-17, 14), (51, 11), (18, 37), (20, -34)),
            ('Australien', (114, -26), (153, -26), (142, -11), (146, -39)),
        ]:
            with self.subTest(continent=continent):
                self.assertAlmostEqual(scale(north, south) / scale(west, east), 1, delta=.04)

        # Auf derselben Breite bekommt der Südpazifik die zusätzliche Breite.
        self.assertGreater(scale((-150, -26), (-111, -26)), 1.5 * scale((114, -26), (153, -26)))

    def test_oertliche_verzerrung_ueber_land(self):
        # Auch schräge Dehnung erkennen, die sich beim Vergleich ganzer
        # Kontinente herausmitteln kann. Im 2°-Stichprobennetz sollen 95 %
        # der Landpunkte weniger als 10 % Richtungsunterschied aufweisen.
        forward, _ = self.projection
        ratios = []
        for lat in range(-54, 82, 2):
            for lon in range(-180, 180, 2):
                if not contains_xy(self.land, lon, lat):
                    continue
                east = np.subtract(forward(lon+1, lat), forward(lon-1, lat))
                north = np.subtract(forward(lon, lat+1), forward(lon, lat-1))
                ratios.append(np.linalg.cond([east / math.cos(math.radians(lat)), north]))
        self.assertLess(np.percentile(ratios, 95), 1.10)

    def test_rueckprojektion_fuer_gelaende_und_vorkommen(self):
        forward, inverse = self.projection
        for lon in range(-180, 181, 7):
            for lat in range(SOUTH, 90, 3):
                xy = forward(lon, lat)
                self.assertLess(haversine((lon, lat), inverse(*xy)), 1e-6, (lon, lat))
                self.assertLessEqual(math.hypot(*xy), BOARD_FACTOR * POLAR_RADIUS + 1e-12)

        for lat in range(SOUTH, 91):
            self.assertLess(math.dist(forward(-180, lat), forward(180, lat)), 1e-12)
        self.assertEqual(forward(0, 90), (0, 0))


if __name__ == '__main__':
    unittest.main()
