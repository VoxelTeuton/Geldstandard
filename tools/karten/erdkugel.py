"""Küsten auf der Ikosphäre. Alle Entfernungen und Wege laufen über die Kugelnaht hinweg."""
import heapq
import math

import numpy as np
from shapely import contains_xy, prepare
from shapely.geometry import Polygon
from shapely.ops import unary_union

from kuestenraster import CoastRaster


def topology(faces):
    # Die Orientierung der Flächen liefert den Umlaufsinn auch an den Polen.
    next_face = [dict() for _ in range(len(faces)//2 + 2)]
    for i, (a, b, c) in enumerate(faces):
        for u, v in ((a, b), (b, c), (c, a)):
            next_face[u][v] = i
    adjacent = [(next_face[b][a], next_face[c][b], next_face[a][c]) for a, b, c in faces]
    rings = []
    addresses = [[] for _ in faces]
    for v, around in enumerate(next_face):
        ring = []
        i = min(around.values())
        for _ in around:
            addresses[i].append((v, 1 << len(ring)))
            ring.append(i)
            i = adjacent[i][faces[i].index(v)]
        assert i == ring[0] and len(set(ring)) == len(around)
        rings.append(tuple(ring))
    return (rings, addresses), adjacent


def land_share(points, faces, coast, lakes):
    land = unary_union([Polygon(r[0], r[1:]) for _, r in coast]).difference(lakes)
    prepare(land)
    # Sieben Stichproben pro Dreieck vor der Umrechnung in Längen- und Breitengrad.
    # Mittelwerte von Längengraden würden bei ±180° auf den Nullmeridian springen.
    vertices = np.asarray(points)[faces]
    center = vertices.mean(axis=1)
    votes = np.zeros(len(faces), dtype=np.int8)

    def sample(xyz):
        x, y, z = xyz.T
        lon = np.degrees(np.arctan2(x, z))
        lat = np.degrees(np.arctan2(y, np.hypot(x, z)))
        inside = contains_xy(land, lon, lat)
        # Die Naturkonturen Sibiriens reichen über den 180. Meridian hinaus.
        seam = lon < -160
        inside[seam] |= contains_xy(land, lon[seam] + 360, lat[seam])
        votes[:] += inside

    sample(center)
    for vertex in vertices.transpose(1, 0, 2):
        sample(center + .6*(vertex-center))
        sample(center - .4*(vertex-center))
    return votes / 7


def direction(lon, lat):
    x, y = math.radians(lon), math.radians(lat)
    return math.sin(x)*math.cos(y), math.sin(y), math.cos(x)*math.cos(y)


def route(start, end, adjacent, penalty, blocked):
    queue = [(0, start)]
    cost = {start: 0}
    previous = {}
    while queue:
        price, i = heapq.heappop(queue)
        if i == end:
            path = {end}
            while i != start:
                i = previous[i]
                path.add(i)
            return path
        if price > cost[i]:
            continue
        for j in adjacent[i]:
            if j in blocked:
                continue
            new = price + 1 + 8*penalty[j]
            if new < cost.get(j, math.inf):
                cost[j], previous[j] = new, i
                heapq.heappush(queue, (new, j))
    raise ValueError(f'Kein Weg von {start} nach {end}')


LAND_PATHS = [
    [(-150, 65), (-100, 25), (-91, 16), (-84, 10), (-79, 9), (-76, 6), (-64, -25), (-70, -50)],
    [(-3.7, 40.4), (2.4, 48.9), (12, 46), (12.1, 41.5)],
    [(12, 46), (20, 46), (21.7, 37.9)],
    [(10, 61), (22, 68), (33, 65), (37, 56), (20, 46)],
    [(30, 27), (32.6, 30), (35, 31), (39, 37)],
    [(-2, 52), (-2, 55.5), (-4.2, 57)],
]
SEA_PATHS = [
    [(-169, 60), (-169, 66), (-169, 72)],
    [(-7, 49), (1.5, 51), (4, 54), (8, 56), (11, 57), (13, 55), (19, 56), (20, 59)],
    [(-6, 51), (-6, 54), (-7, 56), (-10, 58)],
    [(-15, 36), (-5.5, 35.9), (3, 38), (11.5, 36.6), (18, 35), (30, 35)],
    [(18, 35), (19, 40), (15, 43)],
    [(35, 25), (39, 20), (43, 13), (49, 12)],
    [(51, 26), (56, 26), (60, 23)],
    [(95, 7), (101, 3), (104, 1), (107, 3)],
    [(135, -11), (142, -10), (151, -11)],
    [(-76, -53), (-69, -53), (-63, -52)],
    [(-84, 23), (-81, 24), (-77, 26)],
    [(116, 20), (119, 24), (122, 28)],
    [(127, 31), (130, 34), (133, 37), (139, 42), (142, 46), (146, 48)],
    [(140, -40), (146, -40), (151, -40)],
    [(77, 7), (80, 9), (83, 10)],
    [(-57, 60), (-70, 62), (-78, 62), (-83, 59)],
    [(103, -8), (106, -6), (108, -4)],
]
ISLANDS = [(-3, 54), (-19, 65), (-78, 22), (-69, -54.5), (138, 36),
           (121, 15), (81, 7), (101, 0), (110, -7.5), (145, -6),
           (47, -19), (147, -42), (175, -39), (170, -44)]


def earth_mask(faces, points, geo, coast, lakes, level):
    grid, adjacent = topology(faces)
    share = land_share(points, faces, coast, lakes)
    centers = np.array([direction(*p) for p in geo])

    def nearest(point):
        return int(np.argmax(np.einsum('ij,j->i', centers, direction(*point))))

    # Bei Radius 60 brauchen Irland und Taiwan etwas Platz für den Wasserring.
    islands = [(-10.5, 53), (125, 24)] if level == 5 else [(-8, 53), (121, 24)]
    aegean = [(26 if level == 5 else 23, 36), (26, 40), (29, 41), (34, 44)]
    shore = {nearest(p) for p in ISLANDS + islands}
    water = set()
    for paths, fixed, blocked, penalty in [(SEA_PATHS + [aegean], water, shore, share),
                                            (LAND_PATHS, shore, water, 1-share)]:
        for path in paths:
            targets = [nearest(p) for p in path]
            assert not blocked.intersection(targets), (path, blocked.intersection(targets))
            for a, b in zip(targets, targets[1:]):
                fixed.update(route(a, b, adjacent, penalty, blocked))

    initial = (set(np.flatnonzero(share > .5).tolist()) | shore) - water
    raster = CoastRaster(grid, adjacent, initial, shore | water, lambda i: 0,
                         lambda i: abs(share[i] - .5) + .05)
    land = set(raster.smooth())
    ocean = set()
    todo = [nearest((-150, 0))]
    while todo:
        i = todo.pop()
        if i not in land and i not in ocean:
            ocean.add(i)
            todo.extend(adjacent[i])
    assert water <= ocean, [geo[i] for i in water-ocean][:6]
    return land, ocean, grid[0]
