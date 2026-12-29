"""Kugelraster für beide Spielwelten und Erdkugel mit Antarktis."""
from collections import defaultdict
import json
import math
import numpy as np
from shapely import contains_xy, prepare
from shapely.geometry import LineString, Polygon, box, shape
from shapely.affinity import translate
from shapely.ops import unary_union
from generiere_erdkarten import COAST_FILE, SOURCE, OUT, OFFSHORE, haversine
from erdkugel import direction, earth_mask


# Stützpunkte im groben R30-Netz. Jeder Punkt bezeichnet das nächstgelegene
# Dreieck, die Inselzentren jeweils einen vollständigen Ring. Die Ufer dürfen
# leicht ausweichen, damit keine Land- oder Wasserverbindung nur eine Ecke teilt.
LAND = {
    'Alaska': [(-162, 67), (-164, 64), (-160, 62)],
    'Florida': [(-85, 26), (-87, 25), (-90, 26)],
    'Mexiko und Mittelamerika': [
        (-102, 22), (-100, 21), (-100, 18), (-97, 17), (-95, 18), (-92, 17),
        (-92, 14), (-90, 13), (-88, 14), (-85, 13), (-85, 10), (-83, 9),
        (-81, 10), (-79, 9), (-79, 6), (-77, 10),
    ],
    'Patagonien': [(-68, -46), (-71, -47), (-65, -47), (-70, -50), (-67, -51), (-64, -50)],
    'Iberien und Pyrenäen': [(-12, 41), (-11, 39), (-9.5, 43), (-6, 42), (-3, 43.5), (-3, 46)],
    'Italien und Ligurien': [(6.3, 42.3), (9.5, 43.2), (12.1, 41.5), (15, 41.9), (17, 39.8)],
    'Griechenland': [(20, 40), (21.7, 37.9), (24.6, 38.1), (25.8, 40.5)],
    'Südindien': [(74, 17), (78, 14), (74, 14), (76, 13)],
    'Malaiische Halbinsel': [(101, 9), (99, 10), (103, 10)],
    'Korea und ostchinesische Küste': [(126, 36), (122, 31), (125, 34), (122, 33)],
}
SEA = {
    'Beringstraße': [(-170, 60), (-170, 63), (-169, 66), (-170, 70)],
    'Westlich von Baffinland': [(-87, 68), (-83, 70), (-93, 68)],
    'Ärmelkanal und Nordsee': [(-8, 49), (-4, 50), (-4, 53), (0, 54), (4, 53), (8, 54), (8, 56)],
    'Dänische Meerengen und Ostsee': [
        (10, 63), (9, 61), (13, 59), (12, 57), (16, 55), (20, 55),
        (18, 60), (22, 58), (23, 54), (28, 54), (29, 56), (27, 58),
    ],
    'Gibraltar': [(-10, 34), (-8, 36), (-5.5, 35.9), (-3, 37), (0, 36), (3, 37), (3, 39)],
    'Bosporus und Schwarzes Meer': [(30, 43), (29, 45), (30, 47), (34, 47), (34, 43), (36, 45)],
    'Rotes Meer und Bab al-Mandab': [
        (35, 22), (38, 22), (33, 20), (39, 20), (41, 20), (34, 18), (37, 18),
        (42, 18), (38, 16), (40, 16), (41, 14), (44, 13), (45, 11),
    ],
    'Persischer Golf und Hormus': [
        (51, 27), (53, 29), (56, 29), (52, 25), (55, 25), (57, 26),
        (56, 22), (59, 22), (60, 26), (61, 24), (63, 23),
    ],
    'Malakka': [(99, 5), (103, 5), (102, 3), (104, 1), (104, -1)],
}
ISLAND_CENTERS = {
    'Großbritannien': [(0, 58)], 'Irland': [(-15, 50)], 'Island': [(-24, 60)],
    'Kuba': [(-78, 19), (-73, 19)], 'Feuerland': [(-68, -60)],
    'Madagaskar': [(48, -21), (52, -19)], 'Sri Lanka': [(80, 4)],
    'Japan': [(138, 36), (143, 38)], 'Taiwan': [(127, 23)], 'Philippinen': [(121, 14)],
    'Sumatra': [(98, 0), (100, -4)], 'Java': [(110, -11)],
    'Neuguinea': [(141, -5), (145, -7), (138, -2)],
    'Tasmanien': [(148, -45)], 'Neuseeland': [(177, -41), (173, -44)],
}


def norm(p):
    length = math.hypot(*p)
    return tuple(x / length for x in p)


def sphere_mesh(level):
    # Reihenfolge ist Teil des Speicherformats, siehe Kugelnetz.kt.
    t = (1 + math.sqrt(5)) / 2
    points = [norm((a, s, 0)) for s in (t, -t) for a in (-1, 1)]
    points += [norm((0, a, s)) for s in (t, -t) for a in (-1, 1)]
    points += [norm((s, 0, a)) for s in (-t, t) for a in (-1, 1)]
    faces = [(0,9,5),(0,5,1),(0,1,7),(0,7,8),(0,8,9),
             (1,5,11),(5,9,4),(9,8,2),(8,7,6),(7,1,10),
             (3,11,4),(3,4,2),(3,2,6),(3,6,10),(3,10,11),
             (4,11,5),(2,4,9),(6,2,8),(10,6,7),(11,10,1)]
    for _ in range(level):
        edges = {}

        def midpoint(a, b):
            key = tuple(sorted((a, b)))
            if key not in edges:
                edges[key] = len(points)
                points.append(norm(tuple(x+y for x, y in zip(points[a], points[b]))))
            return edges[key]

        children = []
        for a,b,c in faces:
            u,v,w = midpoint(a,b), midpoint(b,c), midpoint(c,a)
            children.extend([(a,u,w), (b,v,u), (c,w,v), (u,v,w)])
        faces = children
    return faces, points


def sphere(level=4):
    faces, points = sphere_mesh(level)
    return faces, coordinates(faces, points)


def coordinates(faces, points):
    geo = []
    for face in faces:
        x,y,z = norm(tuple(map(sum, zip(*(points[i] for i in face)))))
        geo.append((math.degrees(math.atan2(x,z)), math.degrees(math.asin(y))))
    return geo


def coasts(faces, geo, coast, open_sea, islands=(), *, land_anchors=(), sea_anchors=(), island_centers=(),
           lakes=(), dateline=False):
    shapes = [Polygon(r[0], r[1:]) for _, r in coast]
    if dateline:
        shapes += [translate(p, xoff=-360) for p in shapes if p.bounds[2] > 180]
    land = unary_union(shapes)
    prepare(land)
    selected = {i for i, p in enumerate(geo) if contains_xy(land, *p)}
    stars = defaultdict(set)
    edges = defaultdict(set)
    for i, (a,b,c) in enumerate(faces):
        for u,v in [(a,b),(b,c),(c,a)]:
            stars[u].add(i)
            edges[tuple(sorted((u,v)))].add(i)
    adjacent = defaultdict(set)
    for a,b in edges.values():
        adjacent[a].add(b)
        adjacent[b].add(a)

    # Kleine Inseln, die zwischen die Zentren fallen, als ganzen Ring erhalten.
    def nearest_ring(point):
        return min(stars.values(), key=lambda star: sum(haversine(geo[i], point) for i in star) / len(star))

    for point in islands:
        selected.update(nearest_ring(point))

    def valid(star):
        part = star & selected
        return (not part or part == star or
                (2 <= len(part) <= len(star)-2 and
                 sum(len(adjacent[i] & (star-part)) for i in part) == 2))

    # Nur zusammenhängende Land- und Wassersektoren mit mindestens zwei Feldern.
    # An unklaren Ecken den kleineren Sektor auffüllen oder entfernen.
    for _ in range(100):
        changed = False
        for star in stars.values():
            if valid(star):
                continue
            if len(star & selected)*2 > len(star):
                selected.update(star)
            else:
                selected.difference_update(star)
            changed = True
        if not changed:
            break
    assert not changed

    # Feine Meerengen erst nach dem Glätten öffnen, sonst schließt die
    # Mehrheitsregel die schmalste Stelle wieder.
    def nearest(point):
        return min(range(len(geo)), key=lambda i: haversine(geo[i], point))

    shore = {nearest(p) for p in land_anchors}
    for point in island_centers:
        shore.update(nearest_ring(point))
    passage = {nearest(p) for p in sea_anchors}
    selected.update(shore)
    selected.difference_update(passage)
    for point in lakes:
        selected.difference_update(nearest_ring(point))
    assert shore <= selected and all(valid(star) for star in stars.values())
    # Offenes Wasser über zusammenhängende Dreieckskanten bestimmen.
    ocean = set()
    queue = [nearest(open_sea)]
    while queue:
        i = queue.pop()
        if i not in selected and i not in ocean:
            ocean.add(i)
            queue.extend(adjacent[i])
    assert passage <= ocean
    return selected, ocean


def vegetation(regions):
    # Die alte Eurasienkarte deckt Sibirien und Südostasien mit Rechtecken ab.
    # Auf der Kugel ergänzen wir die regionalen Wald- und Sumpfgürtel entlang
    # der Taiga, der indonesischen Inseln und der Niederungen am Ob.
    extra = {
        'WALD': [
            ('Sibirische Taiga', 6.1, [(56, 61), (68, 61), (85, 60), (100, 61), (115, 62),
                                       (132, 61), (146, 62), (157, 64)]),
            ('Amur und Küstenwald', 4.3, [(107, 54), (119, 53), (133, 52), (136, 46)]),
            ('Sundainseln', 4.6, [(99, 5), (102, -1), (106, -6), (115, -7)]),
            ('Borneo und Sulawesi', 5.2, [(113, 3), (114, -1), (121, -2)]),
            ('Philippinen', 3.2, [(121, 17), (123, 12), (125, 7)]),
            ('Neuguinea', 4.0, [(132, -2), (141, -5), (150, -8)]),
        ],
        'SUMPF': [
            ('Obniederung', 2.0, [(66, 65), (69, 61), (76, 61), (82, 59)]),
            ('Wassjuganmoore', 1.4, [(75, 58), (80, 57), (83, 56.5)]),
        ],
    }
    return {kind: unary_union([LineString(line).buffer(width)
                               for layer in (regions['terrain'], regions['europagelaende'], extra)
                               for _, width, line in layer[kind]]) for kind in extra}


def generate(level):
    faces, points = sphere_mesh(level)
    geo = coordinates(faces, points)
    coast = json.loads(COAST_FILE.read_text()) + json.loads((SOURCE / 'antarktis.json').read_text())
    physical = {k: shape(v) for k, v in json.loads((SOURCE / 'erdkugel-regionen.json').read_text()).items()}

    def anchors(regions):
        return (point for region in regions.values() for point in region)

    if level == 4:
        land, ocean = coasts(faces, geo, coast, (-150, 0), land_anchors=anchors(LAND),
                             sea_anchors=anchors(SEA), island_centers=anchors(ISLAND_CENTERS),
                             lakes=[(50, 43), (-87, 47)], dateline=True)
        rings = []
    else:
        land, ocean, rings = earth_mask(faces, points, geo, coast, physical['SEEN'], level)
    regions = json.loads((SOURCE / 'erdkarten-regionen.json').read_text())
    regional = vegetation(regions)
    # Kontinentale Umrisse statt der breiten Gebirgsachsen der flachen Karten.
    # Unter den Eisflächen der Antarktis bleiben alle Landfelder vereist.
    zones = [
        ('EIS', physical['EIS'].union(box(-180, -90, 180, -60))),
        ('GEBIRGE', physical['GEBIRGE']),
        ('WUESTE', physical['WUESTE']),
        ('SUMPF', physical['SUMPF'].union(regional['SUMPF'])),
        ('WALD', regional['WALD']),
    ]
    indices = sorted(land)
    lon, lat = np.array(geo)[indices].T
    terrain = dict.fromkeys(indices, 'EBENE')
    for kind, zone in reversed(zones):
        prepare(zone)
        hits = contains_xy(zone, lon, lat)
        terrain.update((indices[i], kind) for i in np.flatnonzero(hits))

    # Bei feinen Netzen die Lehmgrube nahe an Wald und Acker legen, solange
    # die gemeinsame Ecke noch in der zugehörigen Rohstoffregion liegt.
    sites = set()
    for ring in rings:
        types = [terrain.get(i) for i in ring]
        if 'WALD' in types and 'EBENE' in types:
            for i, t in zip(ring, types):
                if t and types.count('WALD') > (t == 'WALD') and types.count('EBENE') > (t == 'EBENE'):
                    sites.add(i)
    centers = np.array([direction(*p) for p in geo])
    candidates = {key: np.array(sorted(group), dtype=int) for key, group in
                  [('land', [i for i in indices if terrain[i] != 'EIS']), ('ocean', ocean), ('sites', sites)]}
    minerals = {}

    def place(art, point, km=0):
        # Größtes Skalarprodukt entspricht dem kürzesten Großkreisabstand.
        score = np.einsum('ij,j->i', centers, direction(*point))
        score[list(minerals)] = -2
        choices = candidates['ocean' if art == 'WASSEROEL' else 'land']
        i = int(choices[score[choices].argmax()])
        if art == 'LEHM' and sites:
            choices = candidates['sites']
            j = int(choices[score[choices].argmax()])
            if j not in minerals and haversine(point, geo[j]) <= km:
                i = j
        minerals[i] = art

    for p in [(-120,39), (-48,-16), (26,-27), (106,54), (122,-29), (23,46)]:
        place('GOLD', p)
    for group in regions['vorkommen'].values():
        for art, _, lon, lat, km in group:
            place(art, (lon, lat), km)
    for group in OFFSHORE.values():
        for p in group:
            place('WASSEROEL', p)

    radius = 30 << (level - 4)
    suffix = '' if level == 4 else f'-{radius}'
    title = 'Kugelglobus – Erde' + ('' if level == 4 else f' · Radius {radius}')
    write_sphere('kugel-erde' + suffix, title, terrain, minerals, level)


def write_sphere(stem, name, terrain, minerals, level=4):
    side = 1 << level
    size = side * side

    def entry(i, key, value):
        pos = dict(zeile=20*(level-4)+i//size, spalte=i%size//2, haelfte=('OBEN','UNTEN')[i%2], kugel=True)
        return json.dumps({'position': pos, key: value}, separators=(',', ':'))

    with (OUT / f'{stem}.json').open('w', encoding='utf-8') as file:
        file.write(f'{{"formatVersion":5,"id":"vorlage-{stem}","name":"{name}",\n')
        file.write(f'"hexagon":{{"radius":{side},"kugel":true}},\n"landfelder":[\n')
        file.write(',\n'.join(entry(i, 'gelaende', terrain[i]) for i in sorted(terrain)))
        file.write('],\n"vorkommen":[\n')
        file.write(',\n'.join(entry(i, 'art', minerals[i]) for i in sorted(minerals)))
        file.write(']}\n')


if __name__ == '__main__':
    for level in range(4, 8):
        generate(level)
